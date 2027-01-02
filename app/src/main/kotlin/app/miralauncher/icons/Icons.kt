package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.miralauncher.model.Prefs
import app.miralauncher.settings.Paper
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.apps.AppEntry
import app.miralauncher.model.Action
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Support
import app.miralauncher.online.Weather
import app.miralauncher.ui.Wall
import app.miralauncher.ui.Look
import app.miralauncher.ui.sign
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Produces the final square bitmap for anything with an icon, and caches it. For use on the main thread. After a change, the icons
 * of apps are drawn ahead of time on others, so that they are there when they are needed.
 */
class Icons(private val app: App) {
    companion object {
        fun png(b: Bitmap): ByteArray = java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

        /** The margin left on each side of an icon, as a part of its size. It is what other launchers leave, so an icon scale means the same here. */
        const val MARGIN = 1 / 15f
        /** So many icons at most are drawn ahead, to go easy on memory. */
        private const val MOST = 400
        /** What [style] calls Android's themed icons. */
        private const val THEMED = "THEMED"
        /** Those that the user designs: see [Studio]. */
        const val STUDIO = "STUDIO"
        /** How much weaker the faintest parts of a picture are on a themed icon that Mira makes. */
        const val SHADED = .7f
        /** How much of an icon, from its middle to its edge, may be shaded. */
        private const val RIM = .035f
        /** How long to look for an example among the apps, in milliseconds. */
        private const val LOOK = 150
        /** Every value of [P.iconFrames], the one that takes long being the second. */
        private val WAYS = listOf("FILL", "CONTINUE", "MATCH", "NONE", "PACK")
        /** Those that need no frame of a pack, as the icon shape can stand in for it. */
        val SHAPED = WAYS.take(3)
        /** For so many milliseconds, or until there are so many, icons are looked for that differ in at least so many of 100 points. */
        private const val SEARCH = 2000
        private const val ENOUGH = 6
        private const val APART = 8
        /** So many pictures at most wait to be written, as each takes memory. */
        private const val WAIT = 12
        /** So many pictures of each kind are kept. */
        private const val KEPT = 600
        private val WORKERS = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 3)
        private val workers = Executors.newFixedThreadPool(WORKERS) { r -> Thread({ android.os.Process.setThreadPriority(5); r.run() }, "icons").apply { isDaemon = true } }
        /** For pictures in the settings, which someone is waiting for. They are not to queue behind the icons of all apps. */
        private val soon = Executors.newFixedThreadPool(WORKERS) { r -> Thread({ android.os.Process.setThreadPriority(1); r.run() }, "examples").apply { isDaemon = true } }
    }

    val size = (app.resources.displayMetrics.density * 72).toInt()
    /** Replaced rather than emptied, so that whatever is still being drawn the old way ends up in the old one. */
    @Volatile private var cache = ConcurrentHashMap<String, Bitmap>()
    /** Another number means that there may be other icons now. */
    @Volatile var stock = 0; private set
    @Volatile private var pack: IconPack? = null
    /** A pack read ahead of time, by its name. */
    private var next: Pair<String, IconPack?>? = null
    /** Told when icons look different from before. */
    val watchers = LinkedHashSet<() -> Unit>()
    private var stamp: List<Any> = emptyList()

    /** The icon pack with its version and its frames, for the problem report. Null without one. */
    fun aboutPack(): List<String>? = prefs[P.iconPack].takeIf { it.isNotEmpty() }?.let { name ->
        val version = try { app.packageManager.getPackageInfo(name, 0).versionName.orEmpty() } catch (_: android.content.pm.PackageManager.NameNotFoundException) { return listOf("Icon pack: $name, not installed") }
        listOf("Icon pack: $name $version", "Its frames: ${pack?.takeIf { it.pkg == name }?.frames ?: "not read"}",
            "Apps it has icons for: ${pack?.let { x -> app.apps.all.count { x.has(it.component, app.apps.alone(it)) } } ?: 0} of ${app.apps.all.size}")
    }

    /** How the phone hands out icons, for the problem report. All of them should come in layers, but for those of older apps. */
    fun aboutPhone(): List<String> {
        val all = app.apps.all.take(24); val given = all.map { try { it.info.getIcon(0) } catch (_: RuntimeException) { null } }; val pictures = all.filterIndexed { i, _ -> given[i] !is AdaptiveIconDrawable }
        val one = if (Build.VERSION.SDK_INT >= 33) ", ${given.count { (it as? AdaptiveIconDrawable)?.monochrome != null }} of them for themed icons too" else ""
        return listOf("App icons, of ${all.size}: ${all.size - pictures.size} come in layers$one, ${pictures.size} as pictures, of which ${pictures.count { layers.of(it) != null }} have layers in the app",
            "Mira's own icon: ${if (!layers.baked) "in layers" else "as a picture, its shape ${if (layers.outline == null) "is not known" else "was found"}"}")
    }

    /** Drops everything if a setting that affects icons has changed. */
    fun refresh() {
        val p = prefs
        val name = p[P.iconPack]
        if (stamp.firstOrNull() != name) { val n = next; pack = if (name.isEmpty()) null else if (n?.first == name) n.second else IconPack.load(app, name) }
        next = null
        measure()
        val now = listOf<Any>(p[P.iconPack], p.shape(P.iconShape), p[P.missingShape], p[P.iconShadow], p[P.roundLegacy], p[P.reshapeLegacy], p[P.maskUnthemed], p[P.iconFrames], p[P.fillSize], p[P.fillBorder], p[P.fillGrain], p[P.fillPaper], p[P.fillColor], p[P.normalizeIcons], p[P.monochrome], p[P.themeAll], if (style() == THEMED) tones() else 0, p[P.iconStyle], p[P.styleOwnIcons], p[P.iconTile], p[P.iconGlyph], p[P.iconManyTiles], P.iconTiles.map { p[it] }, P.studio.map { p[it] }, if (papered(p)) Paper.now?.id ?: 0 else 0, p[P.clockSeconds],
            night())
        if (now == stamp) return
        stamp = now
        seconds() // Otherwise the hands would learn of it only from the first clock that is ready again.
        forgetAll()
        watchers.toList().forEach { it() }
    }

    // ---- Icons that are continued past their edges ----

    /** Takes long, so it is done once for each icon, on its own, and kept. Until then the icon is there as it would be without. */
    private fun one() = Executors.newSingleThreadExecutor(::slowly)
    private fun slowly(r: Runnable) = Thread({ android.os.Process.setThreadPriority(9); r.run() }, "fill").apply { isDaemon = true }
    private val filler = java.util.concurrent.ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, java.util.concurrent.LinkedBlockingQueue(), ::slowly)
    /** For the page where the user tries things out, so that it does not wait for all the others. */
    private val trier by lazy(::one)
    /** The apps whose icon is still to be worked out, and for which [era]. */
    private val waiting = ConcurrentHashMap<String, Int>()
    /** Goes up whenever all icons are to look different. Whatever still waits to be worked out for the one before is of no use to anyone. */
    @Volatile private var era = 0
    private val filled by lazy { Kept(java.io.File(app.cacheDir, "fill"), size, KEPT) }
    /** Pictures that became others while the home screen was not in front. */
    val late = HashSet<Bitmap>()

    private fun options() = prefs.let { p -> ContentFill.Options(p[P.fillSize] / 100f, p[P.fillBorder], when (p[P.fillGrain]) { "NONE" -> 0f; "LIGHT" -> .5f; else -> 1f }, if (p[P.fillPaper] == "COLOR") p[P.fillColor] else null) }

    /** What a filled picture depends on, as its name. */
    private fun nameOf(px: IntArray, hole: ContentFill.Hole, o: ContentFill.Options): String {
        val all = java.nio.ByteBuffer.allocate(8 * px.size); all.asIntBuffer().put(px); all.position(4 * px.size); all.asFloatBuffer().put(hole.cover)
        return Kept.name { update(all.array()); update("${ContentFill.VERSION} $o ${hole.at}".toByteArray()) }
    }

    private fun kept(name: String): IntArray? = filled[name]?.let { b -> IntArray(size * size).also { b.getPixels(it, 0, size, 0, 0, size, size) } }
    private fun keep(name: String, px: IntArray) { filled[name] = createBitmap(size, size).apply { setPixels(px, 0, size, 0, 0, size, size) } }

    /** The inside of a frame with [raw] continued in it. Null if that has yet to be worked out, unless it is to be done [now]. */
    private fun continued(raw: Drawable, flat: Bitmap, frame: Frame.Filled, now: ((Long) -> Unit)?): IntArray? {
        val px = IntArray(size * size).also { flat.getPixels(it, 0, size, 0, 0, size, size) }
        val hole = ContentFill.Hole(size, android.graphics.RectF(frame.inside), frame.cover); val o = options(); val name = nameOf(px, hole, o)
        kept(name)?.let { return it }
        if (now == null) return null
        val t = android.os.SystemClock.elapsedRealtime(); return ContentFill.fill(px, hole, o) { c -> raw.fit(c) }.also { keep(name, it); now(android.os.SystemClock.elapsedRealtime() - t) }
    }

    /**
     * Has the icon of the app [key] continued by [work] and then drawn again. What waits here holds no pictures of its own: with many apps those would
     * fill the memory. For the same reason all of it is dropped once icons look different, such as at each step of a slider.
     */
    private fun later(key: String, work: () -> Unit) {
        val mine = era; if (waiting.put(key, mine) == mine) return
        filler.execute {
            val done = try { (mine == era && prefs[P.iconFrames] == "CONTINUE").also { if (it) work() } } catch (x: RuntimeException) { android.util.Log.w("Mira", "The icon of $key cannot be continued", x); false } catch (_: OutOfMemoryError) { false }
            waiting.remove(key, mine); if (done) again(key)
        }
    }

    /** Draws the icon of an app anew into the picture that everything shows already. */
    private fun again(key: String, tries: Int = 3) {
        val into = cache; val e = app.apps[key] ?: return
        // The first picture may be on its way still.
        if (!into.containsKey(key)) { if (tries > 0) main.postDelayed({ filler.execute { again(key, tries - 1) } }, 500); return }
        val b = make(e)
        main.post { into[key]?.takeIf { it.isMutable && cache[key] === it }?.let { old -> Canvas(old).run { drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR); drawBitmap(b, 0f, 0f, null) }; if (movers.isEmpty()) late += old; movers.toList().forEach { it(setOf(old)) } } }
    }

    /** Whether the pack has an icon for this app, which the user has not replaced. */
    fun covered(e: AppEntry) = app.store.overrides[e.key]?.icon == null && !OwnIcon.chosen(e.component) && pack?.has(e.component, app.apps.alone(e)) == true

    /** Whether the icon of this app is one that can be continued: an older one, which is a single picture, that the pack has none for. */
    fun continues(e: AppEntry): Boolean = prefs[P.iconFrames] == "CONTINUE" && matched(pack) && app.store.overrides[e.key]?.icon == null && older(e)
    /** Whether icons that [pack] has nothing for are made to match the others. Without a pack, that is only about older ones. */
    private fun matched(pack: IconPack?) = prefs[if (pack == null) P.reshapeLegacy else P.maskUnthemed]
    private fun older(e: AppEntry) = pack?.icon(e.component, app.apps.alone(e)) == null && moving(e, pack) == null && layers.icon(e).let { it != null && it !is AdaptiveIconDrawable }

    /** Up to [most] of [apps] that the icon pack has none for, those with an older icon first: their icons show what is done with such. Found in the background. */
    fun uncovered(apps: List<AppEntry>, most: Int, show: (List<AppEntry>, Int) -> Unit) = trier.execute {
        val pack = pack; val old = ArrayList<AppEntry>(); val others = ArrayList<AppEntry>()
        for (e in apps) try {
            if (old.size == most) break
            if (app.store.overrides[e.key]?.icon == null && !OwnIcon.chosen(e.component) && pack?.icon(e.component, app.apps.alone(e)) == null && moving(e, pack) == null) (if (older(e)) old else others) += e
        } catch (_: RuntimeException) { } catch (_: OutOfMemoryError) { break }
        val found = (old + others).take(most); main.post { show(found, old.size) }
    }

    /** Up to [most] of [apps] with an older icon that neither the icon pack nor the user has replaced. Found in the background. */
    fun older(apps: List<AppEntry>, most: Int, show: (List<AppEntry>) -> Unit) = uncovered(apps, most) { l, old -> show(l.take(old)) }

    /** What becomes of one of the older icons drawn as [Examples], as if an app had it. If that takes long, [later] is told once it is there. */
    fun example(i: Int, later: (Bitmap) -> Unit = {}): Bitmap {
        val into = cache; val pack = pack; val way = prefs[P.iconFrames]; val key = "example#$i"; into["$key done"]?.let { return it }
        fun draw(now: Boolean) = shaded(framed(pack, Examples.older(app, i, prefs[P.roundLegacy]), i, "example".takeIf { now }, way, now = if (now) { _ -> } else null))
        if (way == "CONTINUE" && matched(pack)) soon.execute { if (cache === into) try { val b = into.getOrPut("$key done") { draw(true) }; main.post { if (cache === into) later(b) } } catch (x: RuntimeException) { android.util.Log.w("Mira", "An example cannot be continued", x) } catch (_: OutOfMemoryError) { } }
        return into.getOrPut(key) { draw(false) }
    }

    /** Whether the pack has something to put around icons. Without that, all [ways] to do so but one are the same. */
    val framesInPack get() = pack?.hasMask != false
    /** The values of [P.iconFrames] that make a difference with this pack. */
    val ways get() = if (framesInPack) WAYS else SHAPED

    /** An icon that looks different in each way to make it match the pack: that of an [app], or an example. */
    class Telling(val app: AppEntry?, private val seen: Map<String, Bitmap>, /** Without any of them. */ private val bare: Bitmap) { fun icon(way: String?) = if (way == null) bare else seen[way] ?: seen.getValue(WAYS[0]) }

    /** Finds [most] of these in the background: those of the [apps] that differ the most, and examples if there are too few. */
    fun telling(apps: List<AppEntry>, most: Int, show: (List<Telling>) -> Unit) = soon.execute {
        val pack = pack ?: return@execute; val found = ArrayList<Pair<Telling, Int>>(); val end = android.os.SystemClock.uptimeMillis() + SEARCH
        /** With how much of it is different between the two ways that are the most alike. */
        fun look(e: AppEntry?, seed: Int, least: Int, make: () -> Drawable?): Pair<Telling, Int>? = try {
            val seen = LinkedHashMap<String, Bitmap>(); var differ = 100; fun done(b: Bitmap) = if (e == null) shaded(b) else finish(e, b)
            for (w in ways.sortedBy { it == "CONTINUE" }) {
                if (differ < least) break
                val b = done(framed(pack, make() ?: break, seed, "example", w, true) { }); differ = minOf(differ, seen.values.minOfOrNull { apart(it, b) } ?: 100); seen[w] = b
            }
            if (differ < least || seen.size < 2) null else Telling(e, seen, done(shape(make()!!))) to differ
        } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
        val not = prefs[P.fillNot]
        for (e in apps) {
            if (found.size == ENOUGH || android.os.SystemClock.uptimeMillis() > end) break
            val bare = try { e.key !in not && app.store.overrides[e.key]?.icon == null && !OwnIcon.chosen(e.component) && pack.icon(e.component, app.apps.alone(e)) == null && moving(e, pack) == null } catch (_: RuntimeException) { false }
            if (bare) look(e, e.key.hashCode(), APART) { unpacked(e) }?.let { found += it }
        }
        if (found.size < most) found += (0..3).mapNotNull { i -> look(null, i, 0) { Examples.older(app, i, prefs[P.roundLegacy]) }?.let { (t, n) -> t to n - 100 } }
        val best = found.sortedByDescending { it.second }.take(most).map { it.first }; main.post { show(best) }
    }
    /** How many of 100 points of these are of another colour. */
    private fun apart(a: Bitmap, b: Bitmap): Int {
        val n = a.width; val x = IntArray(n); val y = IntArray(n); var all = 0; var other = 0
        for (r in 0 until n step 3) { a.getPixels(x, 0, n, 0, r, n, 1); b.getPixels(y, 0, n, 0, r, n, 1); for (i in 0 until n step 3) { all++; if ((0..24 step 8).any { kotlin.math.abs((x[i] ushr it and 255) - (y[i] ushr it and 255)) > 24 }) other++ } }
        return other * 100 / all
    }
    /** What an app shows if the pack has nothing for it. */
    /**
     * The layers that [flat], the icon of [e], is made of, if it is as its app or the icon pack gives it. Comes to [done] on the main thread, with null for all
     * others: a finished picture has nothing that could move, and nor has one that was made over in a style.
     */
    fun depth(e: AppEntry, flat: Bitmap, /** The icon that the user chose for it in this place. */ own: ByteArray? = null, done: (Depth?) -> Unit) = soon.execute { val d = try { depth(e, flat, own) } catch (_: RuntimeException) { null }; main.post { done(d) } } // Whatever is wrong with another app's files.
    internal fun depth(e: AppEntry, flat: Bitmap, own: ByteArray? = null): Depth? {
        (own ?: app.store.overrides[e.key]?.icon)?.let { b ->
            if (!plainOwn || e.profile > 0 || flat.width != size || !Fit.hasEdge(b)) return null
            val inner = size * (1 - 2 * MARGIN); val i = (size - inner) / 2
            return BitmapFactory.decodeByteArray(b, 0, b.size)?.let { Depth.of(it, null, IconShapes.path(prefs.shape(P.iconShape), inner).apply { offset(i, i) }, android.graphics.RectF(i, i, i + inner, i + inner), flat) }
        }
        if (style() != "NORMAL" || e.profile > 0 || flat.width != size || moving(e, pack) != null) return null
        val packed = pack?.icon(e.component, app.apps.alone(e)); val d = (packed ?: if (OwnIcon.chosen(e.component)) layers.icon(e) else unpacked(e)) as? AdaptiveIconDrawable ?: return null
        val front = d.foreground ?: return null; val inner = size * (1 - 2 * MARGIN); val at: android.graphics.RectF; val path: android.graphics.Path
        if (packed != null) {
            val w = size * normalize(d); at = android.graphics.RectF((size - w) / 2, (size - w) / 2, (size + w) / 2, (size + w) / 2)
            d.setBounds(0, 0, size, size); path = android.graphics.Path(d.iconMask).apply { transform(android.graphics.Matrix().apply { setScale(w / size, w / size); postTranslate(at.left, at.top) }) }
        } else { val i = (size - inner) / 2; at = android.graphics.RectF(i, i, i + inner, i + inner); path = IconShapes.path(prefs.shape(P.iconShape), inner).apply { offset(i, i) } }
        val w = (at.width() * Depth.WIDE).toInt()
        fun layer(x: Drawable, room: Float = 1f) = createBitmap(w, w).also { x.setBounds(0, 0, w, w); x.draw(Canvas(it).apply { scale(room, room, w / 2f, w / 2f) }) }
        return Depth.of(d.background?.let { layer(it) } ?: createBitmap(w, w), layer(front, if (packed != null) 1f else IconShapes.room(prefs.shape(P.iconShape))), path, at, flat)
    }

    /** Whether pictures that the user chose stay as they are. */
    val plainOwn get() = style() == "NORMAL" || !prefs[P.styleOwnIcons]

    private fun unpacked(e: AppEntry) = (if (prefs[P.roundLegacy]) round(e) else null) ?: raw(e)

    /**
     * Examples of each of the [ways] to make icons match the pack: two older icons made for this, as most of today's look the same in any
     * way, and one of the [apps] that has an older one, or else Mira's own.
     */
    fun eachWay(apps: List<AppEntry>, ways: List<String>, /** In the icon shape, if there is no pack, rather than in a frame made up for it. */ shaped: Boolean = false, show: (String, List<Bitmap>) -> Unit) = uncovered(apps, 1) { l, old -> trier.execute {
        val pack = pack ?: if (shaped) null else Examples.pack(app)
        // Made anew each time: drawing one leaves its layers where they were last.
        fun icons() = listOfNotNull(Examples.scene(app), Examples.block(app), (if (old > 0) l.firstOrNull()?.let(::raw) else null) ?: if (pack == null) Examples.older(app, 0, false) else layers.own())
        // The one that takes long comes last.
        for (w in ways.sortedBy { it == "CONTINUE" }) { val all = icons().mapIndexedNotNull { i, d -> try { framed(pack, d, i, "example", w) { } } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null } }; main.post { show(w, all) } }
    } }

    private val asked = AtomicInteger()
    /** Draws the own icons of [apps] in the frame of the pack with what is set now, one after the other, and then so many of the [examples]. Each comes to [show] on the main thread, with how many milliseconds it took if it was worked out, and in the end null. */
    fun tryOut(apps: List<AppEntry>, examples: Int = 0, show: (AppEntry?, Bitmap?, Long) -> Unit) {
        val turn = asked.incrementAndGet()
        trier.execute {
            val pack = pack
            for (e in apps + List(examples) { it }) {
                if (turn != asked.get()) break
                try { var ms = -1L
                    val b = shaded(styled(if (e is AppEntry) themed(pack, raw(e)!!, e.key.hashCode(), e.key) { ms = it } else themed(pack, Examples.older(app, e as Int, false), e, "example") { ms = it })); main.post { if (turn == asked.get()) show(e as? AppEntry, b, ms) }
                } catch (x: RuntimeException) { android.util.Log.w("Mira", "The icon of ${(e as? AppEntry)?.key} cannot be continued", x) } catch (_: OutOfMemoryError) { break }
            }
            main.post { if (turn == asked.get()) show(null, null, -1) }
        }
    }

    // ---- Icons that show the date or the time ----

    /** [at]: the time it is being drawn for. [shown]: the one that can be seen on it, which is the same once that is done. */
    private inner class Alive(/** The name that its picture has in the cache. */ val key: String, val moving: Moving, val at: Any, val make: (Moving, LocalDateTime) -> Bitmap, var shown: Any = at, /** The same with its hand for the seconds, which is drawn apart from it. */ val whole: Moving? = null) {
        /** What it will look like, for as long as it does not yet. */
        @Volatile var drawn: Bitmap? = null
        /** Its colon for then. Where that is depends on the time beside it. */
        @Volatile var colon: Mark? = null
        fun draw(t: LocalDateTime) { colon = null; drawn = try { if (whole?.blinks == true && hand(whole)) both(t).let { (b, m) -> colon = m; b } else make(moving, t) } catch (_: RuntimeException) { null } } // Whatever is wrong with another app's files.
        /** All but the colon, and that. */
        fun both(t: LocalDateTime): Pair<Bitmap, Mark?> { val first = IconStyle.Findings(); val b = IconStyle.alike(first) { make(moving, t) }; return b to Colon.find(b, IconStyle.alike(first) { make(whole!!, t.withSecond(0)) }) }
    }
    /** By the very picture that each is about, and for as long as that is around. An app that once had a clock may have another icon now, which is not to become one. */
    private val alive: MutableMap<Bitmap, Alive> = java.util.Collections.synchronizedMap(java.util.WeakHashMap())
    /** Those of them that are in use and that [which] says yes to. */
    private inline fun living(which: (Bitmap, Alive) -> Boolean = { _, _ -> true }): Map<Bitmap, Alive> {
        turning.tidy(); signs.size; panes.size // These, too, let go of what belongs to pictures that are gone only when asked for something.
        var all: HashMap<Bitmap, Alive>? = null
        synchronized(alive) { for ((b, a) in alive) if (cache[a.key] === b && which(b, a)) (all ?: HashMap<Bitmap, Alive>().also { all = it })[b] = a }
        return all.orEmpty()
    }
    /** Told which pictures show something else now. They are the same objects as before. */
    val movers = LinkedHashSet<(Set<Bitmap>) -> Unit>()
    private var day = LocalDate.now()

    /** [sign]: what is laid on it in the end. */
    @androidx.annotation.VisibleForTesting internal fun follow(key: String, m: Moving, sign: (() -> Bitmap)? = null, make: (Moving, LocalDateTime) -> Bitmap): Bitmap {
        val t = LocalDateTime.now(); val calm = if (m.ticks) m.calm(true) else m; if (m.ticks && m.sure) sure = true; seconds(); val on = m.ticks && seconds(m)
        val a = Alive(key, calm, calm.moment(t), make, whole = m.takeIf { it.ticks })
        return make(calm, t).let { if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true) }.also { alive[it] = a; if (m.ticks) { signs[it] = sign ?: { null }; if (on) seek(it, a) } }
    }

    /** The hands for the seconds. */
    val turning: Seconds = Seconds(::seconds)
    private val signs: MutableMap<Bitmap, () -> Bitmap?> = java.util.Collections.synchronizedMap(java.util.WeakHashMap())
    /** Finds the hand of the clock [b]. If that is not something that can be turned, all of the clock has to be drawn once a second. */
    private fun seek(b: Bitmap, a: Alive) { val mine = era; workers.execute {
        if (mine != era) return@execute // Nobody sees that one any more.
        if (a.whole!!.blinks) { try {
            val t = LocalDateTime.now(); val m = a.both(t).second ?: return@execute
            // If a minute has passed since, it has been drawn anew with its colon.
            main.post { if (alive[b]?.shown == a.moving.moment(t)) { turning[b] = m; movers.toList().forEach { it(setOf(b)) } } }
        } catch (_: RuntimeException) { } catch (_: OutOfMemoryError) { }; return@execute }
        val six = LocalDate.of(2026, 1, 1).atTime(6, 0); val whole = a.whole!!; val first = IconStyle.Findings()
        fun make(m: Moving, second: Int) = IconStyle.alike(first) { a.make(m, six.withSecond(second)) }
        try {
            val hand = Hand.find(make(a.moving, 0), make(whole, Hand.AT), make(whole, Hand.AGAIN), make(whole, Hand.ASKEW), signs[b]?.invoke()) ?: return@execute
            main.post { turning[b] = hand; movers.toList().forEach { it(setOf(b)) } }
        } catch (x: IllegalArgumentException) {
            android.util.Log.i("Mira", "The clock of ${a.key} is drawn anew each second: ${x.message}")
            val few = first.lasting(); main.post { alive[b]?.let { x -> if (x.whole != null) alive[b] = Alive(x.key, whole, x.at, { m, t -> IconStyle.alike(few) { x.make(m, t) } }, x.shown) } }
        } catch (_: RuntimeException) { } catch (_: OutOfMemoryError) { } // Whatever is wrong with another app's files, it is a clock without that hand.
    } }
    /** Clocks get that hand now, or lose it. */
    private fun turned() {
        // The rest of a clock may look different with it, such as the hand for the minutes.
        for ((b, a) in living { _, a -> a.whole != null }) { alive[b] = Alive(a.key, a.moving, LocalDateTime.MIN, a.make, a.shown, a.whole); if (!hand(a.whole!!)) turning.drop(b) else if (turning.shown && turning[b] == null && !a.whole.blinks) seek(b, a) }
        tick(); val all = living().keys; movers.toList().forEach { it(all) }
    }

    /** Whether clocks have a hand for the seconds. It moves only while it can be seen, but still takes some power. */
    fun seconds(): Boolean {
        val may = !app.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode; val all = may && prefs[P.clockSeconds]; val some = all || may && sure
        if (turning.shown != some) { turning.shown = some; if (living { _, a -> a.whole != null }.isNotEmpty()) main.post(::turned) }
        return all
    }
    /** Whether there is a clock for which the user has chosen to have that hand, whatever the others have. */
    @Volatile private var sure = false
    /** The same for [m], for which the user may have chosen something else than for all clocks. */
    fun seconds(m: Moving): Boolean = seconds() || m.sure && !app.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
    /** The same without asking the phone. */
    private fun hand(m: Moving) = turning.shown && (m.sure || prefs[P.clockSeconds])
    /** The clocks that have to be drawn anew once a second. All others have a hand that is turned: see [turning]. */
    fun ticking(): Set<Bitmap> { seconds(); return if (!turning.shown) emptySet() else living { _, a -> a.moving.ticks && hand(a.moving) }.keys }

    private val onWeather: () -> Unit = { tick() }

    /** Those that show an earlier time or date than it is [now], such as a clock that nobody could see for a while. */
    fun behind(now: LocalDateTime = LocalDateTime.now()): Set<Bitmap> = living { _, a -> late(a, now) }.keys
    private fun late(a: Alive, now: LocalDateTime) = !a.moving.ofWeather && before(a.shown, a.moving.moment(now, hand(a.moving)))
    private fun before(a: Any, b: Any) = if (b is LocalDateTime) (a as LocalDateTime) < b else (a as LocalDate) < b as LocalDate

    /** Has clocks and calendars show what they should [now]. Nothing else is touched, and drawing is done elsewhere. [only]: just these. */
    fun tick(now: LocalDateTime = LocalDateTime.now(), only: Set<Bitmap>? = null) {
        if (only == null && movers.isNotEmpty() && living { _, a -> a.moving.ofWeather }.isNotEmpty()) Weather.at(app, true, onWeather)
        // An app that is not installed may show a date as well.
        if (day != now.toLocalDate()) { day = now.toLocalDate(); cache.keys.removeAll { "/missing#" in it } }
        seconds(); val due = living { b, a -> (only == null || b in only) && a.at != a.moving.moment(now, hand(a.moving)) }
        if (due.isEmpty()) return
        val next = due.mapValues { (_, a) -> Alive(a.key, a.moving, a.moving.moment(now, hand(a.moving)), a.make, a.shown, a.whole) }; alive += next
        workers.execute { next.values.forEach { it.draw(now) }; main.post { show(next) } }
    }

    /**
     * For [seen], which are in the next frame. One that is a step behind moves on as always, but one that has stood still for longer would be seen
     * to jump, so it is put right here and now. Mostly it has been drawn by then: see [tick].
     */
    fun catchUp(seen: Set<Bitmap>, now: LocalDateTime = LocalDateTime.now()) {
        val a = now.minusSeconds(1); val due = living { b, x -> b in seen && late(x, a) }
        if (due.isNotEmpty()) show(due.mapValues { (b, x) ->
            if (x.drawn != null && !before(x.at, x.moving.moment(a, hand(x.moving)))) x
            else Alive(x.key, x.moving, x.moving.moment(now, hand(x.moving)), x.make, x.shown, x.whole).also { it.draw(now); alive[b] = it }
        })
        tick(now, seen)
    }

    private fun show(all: Map<Bitmap, Alive>) {
        val moved = HashSet<Bitmap>()
        // One that took long may have been overtaken.
        for ((old, a) in all) if (alive[old] === a) {
            a.shown = a.at; val b = a.drawn ?: continue; a.drawn = null; if (a.whole?.blinks == true) a.colon?.let { turning[old] = it } ?: turning.drop(old)
            Canvas(old).run { drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR); drawBitmap(b, 0f, 0f, null) }; moved += old
        }
        if (moved.isNotEmpty()) movers.toList().forEach { it(moved) }
    }

    /** One of these in the look of the others. [style] is off for those that stay as the user picked them. */
    @androidx.annotation.VisibleForTesting internal fun picture(m: Moving, t: LocalDateTime, style: Boolean, cut: String = prefs.shape(P.iconShape)): Bitmap? = IconStyle.clock(m.clock) { m.draw(t, seconds(m))?.let { d -> if (m.packed) draw { c -> d.fit(c, normalize(d)) }.let { if (style) styled(it) else it } else if (style) shape(d) else plain(d, cut) } }

    /** An icon for where a plain picture is shown, such as in a list. If it is a clock, its hand for the seconds moves there too. */
    fun image(b: Bitmap): Drawable = turning.Picture(app.resources, b)

    /** One of these as it is now, the way it looks if the user picks it. */
    fun now(m: Moving): Bitmap? = try { picture(m, LocalDateTime.now(), false) } catch (_: RuntimeException) { null }

    /** Reads the chosen pack without holding anything up, and then goes over to it. Large ones take a while. */
    fun changePack(updated: Boolean = false) {
        val name = prefs[P.iconPack]
        reading = true
        workers.execute {
            val read = name.takeIf { it.isNotEmpty() }?.let { IconPack.load(app, it) }
            main.post { if (prefs[P.iconPack] == name) { reading = false; next = name to read; if (updated) stamp = emptyList(); refresh() } }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val begin = Runnable(::ahead)
    /** Those for which all icons have been drawn ahead. */
    private var done: Any? = null
    /** Whether the icons of all apps in sight are there. */
    val ready get() = done === cache && !reading
    private var reading = false

    /** Draws the icons of all apps that can be seen: first those on the home screen, then the drawer's. */
    private fun ahead() {
        due = false
        val into = cache
        val s = app.store; val a = app.apps
        val apps = (s.items.mapNotNull { (it.target as? Launchable.App)?.let(a::find) } + a.visible() + s.groups.flatMap { it.apps }.mapNotNull(a::find)).distinctBy { it.key }.take(if (app.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice) MOST / 5 else MOST)
        val at = AtomicInteger(); val left = AtomicInteger(WORKERS)
        repeat(WORKERS) {
            workers.execute {
                while (cache === into) {
                    val e = apps.getOrNull(at.getAndIncrement()) ?: break
                    if (!into.containsKey(e.key)) try { val b = make(e); if (cache === into) into.putIfAbsent(e.key, b) } catch (_: RuntimeException) { } catch (_: OutOfMemoryError) { break } // It is tried again when needed.
                }
                if (left.decrementAndGet() == 0) main.post { done = into }
            }
        }
    }

    /** The way in which outlines are measured. One that was found in another way is measured again. */
    private val MEASURED = "b"
    /** Finds the outline of the pack's icons, if something is to match it, once for each version of a pack. */
    private fun measure(always: Boolean = false) {
        val p = prefs; val pack = pack
        if (!always && p[P.iconShape] != "PACK" && p[P.folderIconShape] != "PACK") return
        val which = if (pack == null) "" else "${pack.pkg} ${try { app.packageManager.getPackageInfo(pack.pkg, 0).lastUpdateTime } catch (_: android.content.pm.PackageManager.NameNotFoundException) { 0 }} $MEASURED"
        if (p[P.packShape].substringBefore('\n') == which && p[P.packShape].isNotEmpty()) return
        p[P.packShape] = "$which\n" + pack?.let { x -> IconShapes.shared(x.some(24).map { d -> draw { c -> d.fit(c) } }) }.orEmpty()
    }

    /** An app in each of these [shapes], one after another, on the main thread. The names are looked up late, as the outline of the pack may have to be found first. */
    fun inShapes(apps: List<AppEntry>, shapes: List<() -> String>, pack: Boolean, each: (Int, Bitmap) -> Unit) = soon.execute {
        if (pack) measure(true)
        val d = adaptable(apps)
        shapes.forEachIndexed { i, s -> val b = try { shape(d, s()) } catch (_: RuntimeException) { return@forEachIndexed }; main.post { each(i, b) } }
    }

    /** The same app in each of these [styles]. */
    fun inStyles(apps: List<AppEntry>, styles: List<String>, each: (Int, Bitmap) -> Unit) = soon.execute {
        val e = suited(apps)?.first
        styles.forEachIndexed { i, s ->
            tried.set(s); val b = try { shaded(if (e != null) render(e) else shape(layers.own())) } catch (_: RuntimeException) { null } finally { tried.remove() }
            if (b != null) main.post { each(i, b) }
        }
    }
    /** The same app made to each of these [designs]. */
    fun inDesigns(apps: List<AppEntry>, all: List<Studio.Design>, each: (Int, Bitmap) -> Unit) = soon.execute {
        val e = suited(apps)?.first
        share(all.size) { i -> val d = all[i]
            tried.set("$STUDIO try"); designs.set(d); val b = try { shaded(if (e != null) render(e) else shape(layers.own())) } catch (_: RuntimeException) { null } finally { tried.remove(); designs.remove() }
            if (b != null) main.post { each(i, b) }
        }
    }
    /** Each of these [apps] as it would be with the settings [p]. None are drawn any more once [old] says so, and [each] gets what there is on the main thread. */
    fun under(p: Prefs, apps: List<AppEntry>, old: () -> Boolean, end: () -> Unit = {}, each: (Int, Bitmap) -> Unit) = share(apps.size, end) { i ->
        if (!old()) {
            seen.set(p); val b = try { render(apps[i]).let { b -> shaded(b).also { s -> panes[b]?.let { panes[s] = it } } } } catch (_: RuntimeException) { null } finally { seen.remove() }
            if (b != null) main.post { if (!old()) each(i, b) }
        }
    }
    /** Does [work] for each of so many things, several at a time but those in front first. [end] is told on the main thread. */
    private fun share(all: Int, end: () -> Unit = {}, work: (Int) -> Unit) {
        val at = AtomicInteger(); val left = AtomicInteger(WORKERS)
        repeat(WORKERS) { soon.execute { try { while (true) { val i = at.getAndIncrement(); if (i >= all) break; work(i) } } finally { if (left.decrementAndGet() == 0) main.post(end) } } }
    }
    /** What an icon is made of with the settings [p], from the back to the front: see [Studio.Part]. */
    fun inParts(p: Prefs, apps: List<AppEntry>, old: () -> Boolean, done: (Map<Studio.Part, Bitmap>) -> Unit) = soon.execute {
        if (old()) return@execute; val e = suited(apps)?.first; val d = Studio.design { p[it] }; val all = HashMap<Studio.Part, Bitmap>(); seen.set(p); tried.set("$STUDIO part")
        try { for (x in Studio.Part.entries) { designs.set(d.copy(only = x)); all[x] = if (e != null) render(e) else shape(layers.own()) } } catch (_: RuntimeException) { return@execute } finally { seen.remove(); tried.remove(); designs.remove() }
        main.post { if (!old()) done(all) }
    }
    /** The settings that count for what is drawn on this thread, if those are not the ones in use. */
    private val seen = ThreadLocal<Prefs>()
    private val prefs get() = seen.get() ?: app.prefs

    /** The style that an example being drawn on this thread is to have, whatever is set. */
    private val tried = ThreadLocal<String>()

    /** An icon that can take on any shape: best the first with a background that is easily seen on light and dark. */
    internal fun adaptable(apps: List<AppEntry>): AdaptiveIconDrawable = suited(apps)?.second ?: layers.own()
    private fun suited(apps: List<AppEntry>): Pair<AppEntry, AdaptiveIconDrawable>? {
        var any: Pair<AppEntry, AdaptiveIconDrawable>? = null
        val end = android.os.SystemClock.uptimeMillis() + LOOK
        for (e in apps) {
            if (android.os.SystemClock.uptimeMillis() > end) break
            val d = try { layers.icon(e) } catch (_: RuntimeException) { null } as? AdaptiveIconDrawable ?: continue
            val ground = d.background ?: continue
            val c = createBitmap(1, 1).also { b -> ground.setBounds(-1, -1, 2, 2); ground.draw(Canvas(b)) }.getPixel(0, 0)
            if (Color.alpha(c) == 255 && androidx.core.graphics.ColorUtils.calculateLuminance(c) in .11.. .57) return e to d
            if (any == null) any = e to d
        }
        return any
    }

    internal val layers = Layers(app)
    init { IconShapes.phone = { layers.outline } }

    /** Whether anything is done with icons that takes their layers. If not, a phone's own pictures of them stay as they are. */
    private fun apart() = prefs.let { p -> pack != null || p[P.iconShape] != "DEFAULT" || p[P.iconStyle] != "NORMAL" || p[P.monochrome] }

    private fun raw(e: AppEntry): Drawable? = if (apart()) layers.icon(e) else e.info.getIcon(0)

    internal fun flat(d: Drawable) = draw { c -> d.fit(c) }

    private fun night() = "DRAWER_ICON" in prefs[P.nightTargets] && Look(app, prefs).night

    fun forget(pkg: String?) = start(if (pkg == null) emptyMap() else cache.filterKeys { !it.startsWith("$pkg/") })
    fun forgetAll() { era++; filler.queue.clear(); waiting.clear(); start(emptyMap()) }
    /** Waits a moment, as changes often come one after another. */
    private fun start(with: Map<String, Bitmap>) { stock++; cache = ConcurrentHashMap(with); due = true; main.removeCallbacks(begin); main.postDelayed(begin, if (held) PATIENCE else 150) }
    /** Whether the icons of all apps are still to be drawn. */
    private var due = false
    /** While somebody tries out one look after another, those of all apps wait until that rests for a while, rather than being drawn anew for each and holding up what is on the screen. */
    var held = false; set(v) { if (field == v) return; field = v; if (!v && due) { main.removeCallbacks(begin); main.post(begin) } }
    private val PATIENCE = 4000L

    /** Whatever is wrong with the files of another app or an icon pack, the home screen has to come up. */
    fun of(e: AppEntry): Bitmap = cache.getOrPut(e.key) { try { make(e) } catch (x: RuntimeException) { android.util.Log.w("Mira", "The icon of ${e.key} cannot be drawn", x); shape(app.packageManager.defaultActivityIcon) } }

    private fun make(e: AppEntry): Bitmap {
        val own = app.store.overrides[e.key]?.icon
        val chosen = own?.let { Moving.read(app, it) }
        if (chosen != null) return follow(e.key, chosen, sign(e)) { x, t -> finish(e, picture(x, t, prefs[P.styleOwnIcons]) ?: render(e)) }
        own?.let(::stored)?.let { return finish(e, it) }
        val m = moving(e, pack) ?: return finish(e, try { lasting.set(true); render(e) } finally { lasting.remove() })
        return follow(e.key, m, sign(e)) { x, t -> finish(e, render(e, m = x, t = t)) }
    }

    private fun moving(e: AppEntry, pack: IconPack?): Moving? = if (OwnIcon.chosen(e.component)) null else app.apps.alone(e).let { alone -> pack?.moving(e.component, alone) ?: if (pack?.has(e.component, alone) == true) null else Moving.ofApp(app, e.component) }

    /** What tells work apps apart, alone. */
    private fun sign(e: AppEntry): (() -> Bitmap)? = if (e.profile <= 0) null else { { marked(e, createBitmap(size, size)) } }
    private fun marked(e: AppEntry, b: Bitmap) = draw { c -> app.packageManager.getUserBadgedIcon(android.graphics.drawable.BitmapDrawable(app.resources, b), e.info.user).run { setBounds(0, 0, size, size); draw(c) } }

    private fun finish(e: AppEntry, icon: Bitmap): Bitmap {
        val base = shaded(icon); val pane = panes[icon]
        // Work-profile marking is the system's job, so it looks the same as everywhere else on the device.
        return (if (e.profile <= 0) base else marked(e, base)).also { if (pane != null) panes[it] = pane }
    }

    /** The icon over a soft shadow of itself, if wanted. */
    private fun shaded(b: Bitmap): Bitmap {
        if (!prefs[P.iconShadow]) return b
        val at = IntArray(2)
        val shadow = b.extractAlpha(Paint().apply { maskFilter = android.graphics.BlurMaskFilter(size * .035f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, at)
        return draw { c -> c.drawBitmap(shadow, at[0].toFloat(), at[1] + size * .025f, Paint().apply { color = 0x73000000 }); c.drawBitmap(b, 0f, 0f, null) }
    }

    /** The round picture some apps brought for Android 7.1. It is named only in the app's own manifest. */
    private fun round(e: AppEntry): Drawable? = try {
        val r = app.packageManager.getResourcesForApplication(e.info.applicationInfo)
        r.assets.openXmlResourceParser("AndroidManifest.xml").use { x ->
            var id = 0
            while (id == 0 && x.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) if (x.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && x.name == "application")
                { id = x.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "roundIcon", 0); break }
            // A newer kind of icon fits any shape already.
            if (id == 0) null else androidx.core.content.res.ResourcesCompat.getDrawable(r, id, null).takeIf { it !is AdaptiveIconDrawable && Layers.read(r, id) == null }
        }
    } catch (_: Exception) { null } // Whatever is wrong with another app's files, its usual icon will do.

    /** What [name], or no pack if that is empty, makes of these apps. Comes to [done] on the main thread. */
    fun sample(name: String, apps: List<AppEntry>, done: (List<Bitmap>) -> Unit) = soon.execute {
        val read = if (name.isEmpty()) null else pack?.takeIf { it.pkg == name } ?: IconPack.load(app, name)
        val all = apps.map { try { shaded(render(it, read)) } catch (_: RuntimeException) { of(it) } } // Whatever is wrong with a pack, it can still be left alone.
        main.post { done(all) }
    }

    /** How many have been drawn so far to show what a setting does, for tests: what is there already must not be drawn again. */
    @get:androidx.annotation.VisibleForTesting internal val drawn = AtomicInteger()
    private fun render(e: AppEntry, pack: IconPack? = this.pack, /** Without the hand for the seconds, as that would stand still on something that is drawn once. */ m: Moving? = moving(e, pack)?.calm(), t: LocalDateTime = LocalDateTime.now(), fill: Boolean = e.key !in prefs[P.fillNot]): Bitmap {
        if (seen.get() != null || tried.get() != null || designs.get() != null) drawn.incrementAndGet()
        // Somebody picked this one for Mira, so it is not replaced by one from the pack.
        if (OwnIcon.chosen(e.component)) layers.icon(e)?.let { d -> return if (prefs[P.styleOwnIcons]) shape(d) else plain(d) }
        if (m?.packed == true) picture(m, t, true)?.let { return it }
        pack?.icon(e.component, app.apps.alone(e))?.let { return styled(draw { c -> it.fit(c, normalize(it)) }) }
        val raw = m?.takeIf { !it.packed }?.draw(t, seconds()) ?: unpacked(e) ?: app.packageManager.defaultActivityIcon
        return framed(pack, raw, e, fill = fill)
    }

    /** The icon of an app that the pack has none for. */
    internal fun framed(pack: IconPack?, raw: Drawable, e: AppEntry, way: String = prefs[P.iconFrames], fill: Boolean = e.key !in prefs[P.fillNot]): Bitmap =
        framed(pack, raw, e.key.hashCode(), e.key.takeIf { way == "CONTINUE" && fill && moving(e, pack) == null }, way)

    /** [now]: a continued icon is worked out at once. */
    private fun framed(pack: IconPack?, raw: Drawable, seed: Int, key: String?, way: String, on: Boolean = matched(pack), now: ((Long) -> Unit)? = null): Bitmap {
        if (pack?.hasMask != true && !shaped(pack, raw, way) || !on || way == "NONE" && (raw is AdaptiveIconDrawable || prefs[P.reshapeLegacy] && filled(draw { c -> raw.fit(c) }) != null)) return shape(raw)
        return styled(themed(pack, raw, seed, key.takeIf { way == "CONTINUE" }, way, now))
    }

    /** Whether an icon is put into the user's own icon shape by [way], as there is no frame at all. Those in layers have that shape already, and next to a pack they can have the size of the others. */
    private fun shaped(pack: IconPack?, raw: Drawable, way: String) = if (raw !is AdaptiveIconDrawable) way == "CONTINUE" || way == "MATCH" else pack != null && way == "CONTINUE" && prefs[P.iconStyle] == "NORMAL" && !prefs[P.monochrome]
    /** Stands in for the frame that a pack does not have: what its mask leaves of an icon, or else the user's icon shape. */
    private fun bare(pack: IconPack?): Bitmap {
        pack?.mask()?.let { m ->
            val left = draw { c -> c.drawColor(Color.WHITE); c.drawBitmap(draw { x -> m.fit(x) }, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }) }
            if (Frame.read(IntArray(size * size).also { left.getPixels(it, 0, size, 0, 0, size, size) }, size) != null) return left
        }
        val inset = (size * MARGIN).toInt()
        return clip(IconShapes.path(prefs.shape(P.iconShape), (size - 2 * inset).toFloat()).apply { offset(inset.toFloat(), inset.toFloat()) }) { it.drawColor(Color.WHITE) }
    }

    fun of(item: Item): Bitmap {
        if (item.customIcon) item.icon?.let(::stored)?.let { return it }
        val t = item.target
        if (t is Launchable.App) {
            app.apps.find(t)?.let { return of(it) }
            return away(item, t, app.store.overrides["${t.component.flattenToString()}#${t.profile}"]?.icon)
        }
        return of(t) ?: item.icon?.let(::decode) ?: shape(app.packageManager.defaultActivityIcon)
    }

    /** What the icon pack has for an app that need not be here. */
    fun ofPack(name: String): Bitmap? = cache["pack#$name"] ?: pack?.icon(android.content.ComponentName(name, "any"), true)?.let { d -> shaded(styled(draw { c -> d.fit(c, normalize(d)) })) }?.also { cache["pack#$name"] = it }

    /** Not installed: the icon that the user chose, or the one remembered in the backup, so that the slot stays recognisable. */
    private fun away(item: Item, t: Launchable.App, own: ByteArray?): Bitmap = own?.let(::remembered) ?: item.icon?.let(::remembered) ?: missing(t, item.title)

    /** Stands in for an app that is not installed: its icon from the icon pack, or from the backup it came with, or the first letter of its name. */
    private fun missing(t: Launchable.App, title: String): Bitmap = cache.getOrPut("${t.component.packageName}/missing#$title") {
        pack?.icon(t.component, true)?.let { return@getOrPut standIn(draw { c -> it.fit(c, normalize(it)) }) }
        app.store.overrides[AppOverride.memory(t.component.packageName)]?.icon?.let(::remembered)?.let { return@getOrPut it }
        styled(clip(missingShape()) { c ->
            c.drawColor(Color.HSVToColor(floatArrayOf(Math.floorMod(t.component.packageName.hashCode(), 360).toFloat(), .45f, .55f)))
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = size * .46f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
            val name = title.ifBlank { app.store.nameOf(t.component.packageName) }
            c.drawText(name.substring(0, name.offsetByCodePoints(0, 1)).uppercase(), size / 2f, (size - p.ascent() - p.descent()) / 2, p)
        }, at = missingShape())
    }

    fun of(t: Launchable?): Bitmap? = when (t) {
        is Launchable.App -> app.apps.find(t)?.let(::of)
        is Launchable.Shortcut -> cache.getOrPut("${t.pkg}/${t.id}#s${t.profile}") {
            val s = app.apps.shortcuts(t.pkg, t.profile, listOf(t.id)).firstOrNull()
            val d = s?.let { app.apps.launcherApps.getShortcutIconDrawable(it, 0) }
            if (d != null) shaded(shape(d, whole = true)) else return app.apps.all.firstOrNull { it.component.packageName == t.pkg }?.let(::of)
        }
        is Launchable.Do -> if (t.action == Action.APP_DRAWER) cache.getOrPut("action#drawer") { shape(ContextCompat.getDrawable(app, if (night()) R.drawable.ic_drawer_night else R.drawable.ic_drawer)!!) } else signed(t.action.sign)
        is Launchable.Launch -> t.intent.resolveActivityInfo(app.packageManager, 0)?.let { i -> cache.getOrPut("${i.packageName}/${i.name}#opens") { of(i) } }
        null -> null
    }

    fun of(d: Drawable?): Bitmap = shape(d ?: app.packageManager.defaultActivityIcon)
    /** A photo of somebody, like the ones that apps have on their shortcuts. */
    fun photo(b: Bitmap): Bitmap = minOf(b.width, b.height).let { n -> Bitmap.createBitmap(b, (b.width - n) / 2, (b.height - n) / 2, n, n) }.let { shaded(shape(AdaptiveIconDrawable(null, android.graphics.drawable.InsetDrawable(android.graphics.drawable.BitmapDrawable(app.resources, it), .165f)))) }
    fun of(i: android.content.pm.ActivityInfo): Bitmap = of(if (apart()) layers.icon(i) else i.loadIcon(app.packageManager))

    /** One of Mira's drawings as an icon, in the colours that the icon of the app drawer has. A logo has a [color] of its own, as long as that can be seen. */
    fun signed(@androidx.annotation.DrawableRes id: Int, color: Int = 0): Bitmap = cache.getOrPut("sign#$id") {
        fun drawing(color: Int) = android.graphics.drawable.InsetDrawable(ContextCompat.getDrawable(app, id)!!.mutate().apply { setTint(color) }, .31f)
        val paper = if (night()) 0xFF2A2E3D.toInt() else 0xFFF2F2F2.toInt(); val ground = ColorDrawable(paper)
        val ink = drawing(if (color != 0 && ColorUtils.calculateContrast(color, paper) >= 2) color else if (night()) 0xFFDDE3F7.toInt() else 0xFF3A4672.toInt())
        shape(if (Build.VERSION.SDK_INT >= 33) AdaptiveIconDrawable(ground, ink, drawing(-1)) else AdaptiveIconDrawable(ground, ink))
    }

    /** A stored icon, made to match the others. One that is a tile, with rounded corners or without, takes on the icon shape. */
    private fun stored(b: ByteArray): Bitmap? = stored(b, cache)
    private fun stored(b: ByteArray, into: ConcurrentHashMap<String, Bitmap>): Bitmap? = into["stored#${b.contentHashCode()}"] ?: (if (Moving.isOne(b)) stand(b) else unstyled(b, prefs.shape(P.iconShape))?.let { if (prefs[P.styleOwnIcons]) styled(it) else it })?.also { into["stored#${b.contentHashCode()}"] = it }

    private fun stand(b: ByteArray): Bitmap? = Moving.read(app, b)?.let { m ->
        if (picture(m, LocalDateTime.now(), false) == null) return null
        follow("stored#${b.contentHashCode()}", m) { x, t -> picture(x, t, prefs[P.styleOwnIcons]) ?: throw IllegalStateException(m.name) }
    }

    /** The same in any shape, before it takes on a style. */
    fun unstyled(b: ByteArray, shape: String): Bitmap? = Moving.read(app, b)?.let { picture(it, LocalDateTime.now(), false, shape) } ?: decode(b)?.let { raw ->
        val d = android.graphics.drawable.BitmapDrawable(app.resources, raw)
        val e = 1 + minOf(raw.width, raw.height) / 100
        val full = listOf(e to e, raw.width - 1 - e to e, e to raw.height - 1 - e, raw.width - 1 - e to raw.height - 1 - e)
            .all { (x, y) -> x in 0 until raw.width && y in 0 until raw.height && Color.alpha(raw.getPixel(x, y)) > 250 }
        val inset = (size * MARGIN).toInt(); val inner = size - 2 * inset; val path = IconShapes.path(shape, inner.toFloat()).apply { offset(inset.toFloat(), inset.toFloat()) }
        if (full || Fit.isOne(b)) return clip(path) { c -> d.fit(c, inner / size.toFloat()) }
        // Such as one from Nova, which had cut it to the shape chosen there. Next to an icon pack it may well be one of the pack's, and those stay as they are.
        val tile = if (shape != "DEFAULT" && prefs[P.reshapeLegacy] && prefs[P.iconPack].isEmpty()) flat(d).let { b -> filled(b)?.let { b to it } } else null
        if (tile != null) clip(path) { c -> c.spread(tile.first, tile.second, android.graphics.Rect(inset, inset, inset + inner, inset + inner)) } else draw { c -> d.fit(c, normalize(d)) }
    }

    /** The same while it is still being changed, in any shape. Nothing of it is kept. */
    fun trial(b: ByteArray, shape: String): Bitmap? = unstyled(b, shape)?.let { if (prefs[P.styleOwnIcons]) styled(it, name = shape) else it }

    /** How an icon that was just picked is going to look. */
    fun picked(b: ByteArray): Bitmap? = stored(b)

    /** The same for an app that is going to have it everywhere, or its usual one if [own] is null. [fill]: whether that one may be continued past its edges. */
    fun picked(item: Item, t: Launchable.App, own: ByteArray?, fill: Boolean): Bitmap {
        val e = app.apps.find(t) ?: return away(item, t, own)
        return try { finish(e, own?.let(::stored) ?: render(e, fill = fill)) } catch (_: RuntimeException) { of(e) }
    }

    /** The icon that a backup holds for an app that is not here. */
    private fun remembered(b: ByteArray): Bitmap? = cache["remembered#${b.contentHashCode()}"] ?: decode(b)?.let { raw ->
        val d = android.graphics.drawable.BitmapDrawable(app.resources, raw); standIn(draw { c -> d.fit(c, normalize(d)) })
    }?.also { cache["remembered#${b.contentHashCode()}"] = it }

    /** A shape that tells apps that are not installed from the rest. */
    private fun missingShape(): android.graphics.Path {
        val p = prefs; val inset = size * MARGIN; val usual = p.shape(P.iconShape)
        val name = p.shape(P.missingShape).let { if (it == usual && p[P.missingShape] != "SAME" && it == P.missingShape.default) "OCTAGON" else it }
        return IconShapes.path(name, size - 2 * inset).apply { offset(inset, inset) }
    }

    /** The icon of an app that is not installed, whatever its outline, in the shape for those. */
    private fun standIn(b: Bitmap): Bitmap {
        if (prefs[P.missingShape] == "SAME") return styled(b)
        val px = IntArray(size * size).also { b.getPixels(it, 0, size, 0, 0, size, size) }
        val shape = missingShape(); val all = android.graphics.Rect(0, 0, size, size); val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        return styled(clip(shape) { c ->
            // One with a tile of its own fills the shape: larger copies below cover what its own outline leaves open.
            if (px.count { Color.alpha(it) > 200 } > .5f * px.size) for (more in listOf(.3f, .2f, .1f, 0f)) { val o = (size * more).toInt(); c.drawBitmap(b, all, android.graphics.Rect(-o, -o, size + o, size + o), paint) }
            else { c.drawColor(backgroundFor(b)); val o = size * 17 / 100; c.drawBitmap(b, all, android.graphics.Rect(o, o, size - o, size - o), paint) }
        }, at = shape, name = "missing " + prefs[P.missingShape])
    }

    private fun decode(b: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(b, 0, b.size)?.let { x ->
        // What is around it is only there to move by.
        if (Fit.hasEdge(b)) (x.width / Depth.WIDE).toInt().let { n -> Bitmap.createBitmap(x, (x.width - n) / 2, (x.height - n) / 2, n, n) } else x
    }

    private inline fun draw(f: (Canvas) -> Unit): Bitmap = createBitmap(size, size).also { f(Canvas(it)) }

    private fun Drawable.fit(c: Canvas, scale: Float = 1f) {
        val iw = intrinsicWidth.coerceAtLeast(1); val ih = intrinsicHeight.coerceAtLeast(1)
        val s = size * scale / maxOf(iw, ih)
        val w = (iw * s).toInt(); val h = (ih * s).toInt()
        val x = (size - w) / 2; val y = (size - h) / 2
        setBounds(x, y, x + w, y + h); draw(c)
    }

    /** Whether icons are made of the wallpaper, and so change with it. */
    private fun papered(p: Prefs) = p[P.iconStyle] == STUDIO && p[P.studioTexture] == "WALLPAPER"
    /** The one that is tried on this thread, if that is not what is set. */
    private val designs = ThreadLocal<Studio.Design>()
    private val design get() = designs.get()

    /** The style that icons have now. Android's own themed icons are one like the others. */
    private fun style() = tried.get() ?: prefs.let { p -> if (p[P.iconStyle] == "NORMAL" && p[P.monochrome] && Support.themedIcons) THEMED else p[P.iconStyle] }

    /** The tile and the picture on it of a themed icon: in the colours that Android draws from the wallpaper, and that its own launcher takes for this. */
    internal fun tones(dark: Boolean = Look(app, prefs).night): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT < 31) (if (dark) 0xFF2A3354.toInt() to 0xFFDDE3F7.toInt() else 0xFFDDE3F7.toInt() to 0xFF2A3354.toInt())
        else if (dark) app.getColor(android.R.color.system_accent2_800) to app.getColor(android.R.color.system_accent1_200)
        else app.getColor(android.R.color.system_accent1_100) to app.getColor(android.R.color.system_accent1_700)

    /** The icon in the chosen style. [layers] are what the app made it of, if that is known, and [glyph] the one-colour picture that some apps bring. */
    private fun styled(b: Bitmap, layers: IconStyle.Layers? = null, glyph: Bitmap? = null, at: android.graphics.Path? = null, name: String = prefs.shape(P.iconShape)): Bitmap {
        val p = prefs
        val style = style()
        if (style == "NORMAL" || style == THEMED && glyph == null && !p[P.themeAll]) return b
        val inset = size * MARGIN
        val path = at ?: IconShapes.path(name, size - 2 * inset).apply { offset(inset, inset) }
        val colors = when (style) { THEMED -> tones(); "GLYPH" -> IconStyle.same("colours") { IconStyle.flat(b, { p[it] }, p[P.iconManyTiles]) }; else -> null }
        if (style.startsWith(STUDIO)) {
            val look = (design?.takeIf { style != STUDIO } ?: Studio.design { p[it] }).let { d -> if (d.tile == "NONE") d.copy(behind = Wall.main(app)) else d }; val paper = if (look.texture == "WALLPAPER") Paper.now else null
            return once(b, layers, glyph, path, "$look ${paper?.id}") { IconStyle.studio(b, layers, glyph, path, look, paper?.picture) }.also { if (Studio.glassy(look)) panes[it] = Piece(name, path, Studio.clear(look), look.pane) }
        }
        return once(b, layers, glyph, path, "$style $colors") {
            if (colors != null) IconStyle.glyph(b, layers, glyph, path, colors.first, colors.second, SHADED, flat = style == "GLYPH") else IconStyle.glass(b, layers, glyph, path, style)
        }.also { if (colors == null) panes[it] = Piece(name, path, style == "LIQUID") }
    }

    private val styles by lazy { Kept(java.io.File(app.cacheDir, "styles"), size, KEPT) }
    /** Set while the icon of an app is drawn that stays as it is, unlike a clock. */
    private val lasting = ThreadLocal<Boolean>()
    /** Whatever Mira draws may look different after an update. */
    private val updated by lazy { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }

    /** What [make] makes of all this, or what it did before. Finding out what is the picture on an icon and what its tile takes much longer than reading it. */
    private fun once(b: Bitmap, layers: IconStyle.Layers?, glyph: Bitmap?, shape: android.graphics.Path, how: String, make: () -> Bitmap): Bitmap {
        if (lasting.get() != true) return make()
        val name = with(Kept) { name { update("$updated $how".toByteArray()); add(shape.approximate(.5f)); for (x in listOf(b, layers?.back, layers?.front, glyph)) add(x) } }
        return styles[name] ?: make().also { keep(name, it) }
    }

    private val writer by lazy(::one)
    private val waits = java.util.concurrent.Semaphore(WAIT)
    /** Writing one takes a while. The main thread never waits for that: if there are too many, this one is kept another time. */
    private fun keep(name: String, b: Bitmap) {
        if (android.os.Looper.myLooper() == main.looper) { if (!waits.tryAcquire()) return } else waits.acquire()
        // A copy, as the picture itself may be drawn over once more.
        val copy = (try { b.copy(Bitmap.Config.ARGB_8888, false) } catch (_: OutOfMemoryError) { null }) ?: return waits.release()
        writer.execute { try { styles[name] = copy } finally { waits.release() } }
    }
    /** Waits until all are written, for tests. */
    @androidx.annotation.VisibleForTesting internal fun written() { waits.acquire(WAIT); waits.release(WAIT) }

    /** The piece of glass that an icon is on. [name] is the same for all in the same shape. [clear]: with white on it, and nothing but what is behind it for that to stand out from. */
    class Piece(val name: String, val shape: android.graphics.Path, val clear: Boolean, val pane: Pane = Pane.USUAL)
    private val panes: MutableMap<Bitmap, Piece> = java.util.Collections.synchronizedMap(java.util.WeakHashMap())
    fun pane(b: Bitmap): Piece? = panes[b]

    private val covers = android.util.LruCache<String, Bitmap>(4)
    /**
     * The shape of [pane] as a picture to be drawn in any colour, for an icon of [w] by [h]. All icons in that shape share it. Android would work out the edge
     * of a shape anew for each icon and each frame, which took longer than everything else in the app drawer together.
     */
    fun cover(pane: Piece, w: Int, h: Int): Bitmap = "${pane.name} $w $h".let { key ->
        covers[key] ?: createBitmap(w, h, Bitmap.Config.ALPHA_8).also { Canvas(it).drawPath(pane.shape, Paint(Paint.ANTI_ALIAS_FLAG)); it.setHasMipMap(true); covers.put(key, it) }
    }

    /** [whole]: see [plain]. */
    private fun shape(d: Drawable, cut: String = prefs.shape(P.iconShape), whole: Boolean = false): Bitmap {
        val style = style()
        if (style == "NORMAL" || d !is AdaptiveIconDrawable) return styled(plain(d, cut, whole))
        val inset = (size * MARGIN).toInt(); val inner = size - 2 * inset; val bleed = inner / 4
        // Layers are 108 units wide of which the middle 72 are visible.
        fun layer(x: Drawable, room: Float = 1f) = draw { c -> c.scale(room, room, size / 2f, size / 2f); x.setBounds(inset - bleed, inset - bleed, inset + inner + bleed, inset + inner + bleed); x.draw(c) }
        val room = IconShapes.room(cut)
        val glyph = if (Build.VERSION.SDK_INT >= 33 && style != "GLASS_COLOR") d.monochrome?.let { layer(it.mutate(), room) } else null
        return styled(plain(d, cut), d.background?.let { IconStyle.Layers(layer(it), d.foreground?.let { layer(it, room) }) }, glyph, IconShapes.path(cut, size - 2 * size * MARGIN).apply { offset(size * MARGIN, size * MARGIN) }, cut)
    }

    /** In the shape alone, without a style. [whole]: a round picture fills all of it as well, rather than being framed. Many apps cut the photos on their shortcuts to a circle. */
    internal fun plain(d: Drawable, cut: String = prefs.shape(P.iconShape), whole: Boolean = false): Bitmap {
        val p = prefs
        val inset = (size * MARGIN).toInt()
        val inner = size - 2 * inset
        val path = IconShapes.path(cut, inner.toFloat()).apply { offset(inset.toFloat(), inset.toFloat()) }
        if (d is AdaptiveIconDrawable) {
            return clip(path) { c ->
                // Layers are 108 units wide of which the middle 72 are visible.
                val bleed = inner / 4
                val b = intArrayOf(inset - bleed, inset - bleed, inset + inner + bleed, inset + inner + bleed)
                d.background?.let { l -> l.setBounds(b[0], b[1], b[2], b[3]); l.draw(c) }
                val room = IconShapes.room(cut); c.scale(room, room, size / 2f, size / 2f); d.foreground?.let { l -> l.setBounds(b[0], b[1], b[2], b[3]); l.draw(c) }
            }
        }
        if (!p[P.reshapeLegacy] || d is LayerDrawable && p[P.iconShape] == "DEFAULT") return draw { c -> d.fit(c, normalize(d)) }
        val flat = draw { c -> d.fit(c) }
        // One that is a filled square already takes on the whole shape, rather than being framed.
        filled(flat)?.let { from -> return clip(path) { c -> c.spread(flat, from, android.graphics.Rect(inset, inset, inset + inner, inset + inner)) } }
        val tile = android.graphics.Rect(inset, inset, inset + inner, inset + inner)
        if (whole) round(flat)?.let { from ->
            // On one colour, that goes on past the edge. A photo is enlarged until it reaches the corners.
            val far = if (even(flat, from)) 1f else path.approximate(.5f).let { p -> (0 until p.size / 3).maxOf { kotlin.math.hypot(p[3 * it + 1] - size / 2f, p[3 * it + 2] - size / 2f) } } / (inner / 2f)
            val s = inner * far.coerceAtLeast(1f) / from.width()
            return clip(path) { c -> c.spread(tile) { x -> x.translate(inner / 2f, inner / 2f); x.scale(s, s); x.translate(-from.centerX(), -from.centerY()); d.fit(x) } }
        }
        return clip(path) { c ->
            c.drawColor(backgroundFor(flat))
            d.fit(c, .68f * normalize(d))
        }
    }

    /** Anti-aliased clip: draw the content, then keep only what is under the shape. */
    private fun clip(path: android.graphics.Path, content: (Canvas) -> Unit): Bitmap = draw { c ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val layer = createBitmap(size, size).also { content(Canvas(it)) }
        c.drawPath(path, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        c.drawBitmap(layer, 0f, 0f, paint)
    }

    /** Draws the part [from] of a picture all over [to]. Its corners, if they are open, take on the colours next to them. Any other colour would show as a rim. */
    private fun Canvas.spread(b: Bitmap, from: android.graphics.Rect, to: android.graphics.Rect) = spread(to) { it.drawBitmap(b, from, android.graphics.Rect(0, 0, to.width(), to.height()), Paint(Paint.FILTER_BITMAP_FLAG)) }
    private fun Canvas.spread(to: android.graphics.Rect, content: (Canvas) -> Unit) {
        val w = to.width(); val h = to.height()
        val whole = createBitmap(w, h).also { content(Canvas(it)) }
        val px = IntArray(w * h).also { whole.getPixels(it, 0, w, 0, 0, w, h) }
        if (px.any { Color.alpha(it) < 250 }) whole.setPixels(continued(px, w, h), 0, w, 0, 0, w, h)
        drawBitmap(whole, to.left.toFloat(), to.top.toFloat(), null)
    }

    /** Continues a picture from its middle outwards, beginning a little inside its edge, which is often shaded. */
    private fun continued(px: IntArray, w: Int, h: Int): IntArray {
        val cx = w / 2f; val cy = h / 2f; val steps = 360; val far = kotlin.math.hypot(cx, cy)
        fun at(d: Float, a: Double): Int { val x = (cx + d * kotlin.math.cos(a)).toInt(); val y = (cy + d * kotlin.math.sin(a)).toInt(); return if (x in 0 until w && y in 0 until h) px[y * w + x] else 0 }
        val reach = FloatArray(steps) { i -> val a = i * 2 * Math.PI / steps; var d = far; while (d > 0 && Color.alpha(at(d, a)) <= 200) d -= .5f; (d - maxOf(2f, d * RIM)).coerceAtLeast(0f) }
        val near = reach.min(); val out = px.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x + .5f - cx; val dy = y + .5f - cy; val d = kotlin.math.hypot(dx, dy); if (d <= near) continue
            val a = kotlin.math.atan2(dy, dx).toDouble().let { if (it < 0) it + 2 * Math.PI else it }; val t = (a / (2 * Math.PI) * steps).toFloat(); val i = t.toInt()
            val r = reach[i % steps] + (reach[(i + 1) % steps] - reach[i % steps]) * (t - i)
            if (d > r) out[y * w + x] = at(r, a)
        }
        return out
    }

    /** Where the picture is, if it is a square, with or without rounded corners, that has hardly any gaps. */
    private fun filled(b: Bitmap): android.graphics.Rect? {
        val r = android.graphics.Rect(size, size, 0, 0); var n = 0
        val row = IntArray(size)
        for (y in 0 until size) { b.getPixels(row, 0, size, 0, y, size, 1); for (x in 0 until size) if (Color.alpha(row[x]) > 200) { n++; r.union(x, y, x + 1, y + 1) } }
        if (n == 0 || r.width() < size / 2 || minOf(r.width(), r.height()) < .94f * maxOf(r.width(), r.height())) return null
        // A circle covers 79 % of its square, and would leave the corners of most shapes empty. The very round squares of Samsung cover 86 %.
        return r.takeIf { n >= .83f * r.width() * r.height() }
    }

    /** Where the picture is, if it is a full circle and nothing else. */
    private fun round(b: Bitmap): android.graphics.RectF? {
        val px = IntArray(size * size).also { b.getPixels(it, 0, size, 0, 0, size, size) }; val r = android.graphics.Rect(size, size, 0, 0)
        for (y in 0 until size) for (x in 0 until size) if (Color.alpha(px[y * size + x]) > 128) r.union(x, y, x + 1, y + 1)
        if (r.width() < size / 3 || minOf(r.width(), r.height()) < .97f * maxOf(r.width(), r.height())) return null
        val f = android.graphics.RectF(r); val half = (r.width() + r.height()) / 4f; val rim = maxOf(1.5f, half * .02f); var wrong = 0
        for (y in r.top until r.bottom) for (x in r.left until r.right) { val far = kotlin.math.hypot(x + .5f - f.centerX(), y + .5f - f.centerY()) - half; if (kotlin.math.abs(far) > rim && (Color.alpha(px[y * size + x]) > 200) != (far < 0)) wrong++ }
        return f.takeIf { wrong < .005f * r.width() * r.height() }
    }

    /** Whether the circle at [r] is of one colour all around. */
    private fun even(b: Bitmap, r: android.graphics.RectF): Boolean {
        val all = listOf(.86f, .94f).flatMap { far -> (0 until 60).map { i -> val a = i * 2 * Math.PI / 60; b.getPixel((r.centerX() + far * r.width() / 2 * kotlin.math.cos(a)).toInt(), (r.centerY() + far * r.height() / 2 * kotlin.math.sin(a)).toInt()) } }
        val usual = listOf(16, 8, 0).map { c -> all.map { it ushr c and 255 }.sorted()[all.size / 2] }
        return all.count { p -> listOf(16, 8, 0).withIndex().all { (i, c) -> kotlin.math.abs((p ushr c and 255) - usual[i]) < 20 } } >= .95f * all.size
    }

    /** Pale tint of the icon's average colour, so a reshaped legacy icon still reads clearly. */
    private fun backgroundFor(b: Bitmap): Int {
        var r = 0L; var g = 0L; var bl = 0L; var n = 0
        val all = IntArray(size * size).also { b.getPixels(it, 0, size, 0, 0, size, size) }
        for (y in 0 until size step 6) for (x in 0 until size step 6) {
            val px = all[y * size + x]
            if (Color.alpha(px) > 128) { r += Color.red(px); g += Color.green(px); bl += Color.blue(px); n++ }
        }
        if (n == 0) return Color.WHITE
        return ColorUtils.blendARGB(Color.rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt()), Color.WHITE, .82f)
    }

    /** Icons with a wide transparent border are enlarged, and those with none reduced, so all icons look about the same size. */
    private fun normalize(d: Drawable): Float {
        if (!prefs[P.normalizeIcons]) return 1f
        val b = draw { c -> d.fit(c) }
        var min = size; var max = 0
        val all = IntArray(size * size).also { b.getPixels(it, 0, size, 0, 0, size, size) }
        for (y in 0 until size step 3) for (x in 0 until size step 3) if (Color.alpha(all[y * size + x]) > 40) {
            min = minOf(min, x, y); max = maxOf(max, x, y)
        }
        val used = (max - min).toFloat() / size
        return if (used <= .1f) 1f else ((1 - 2 * MARGIN) / used).coerceIn(.8f, 1.3f)
    }

    /** [go]: the app whose icon is to be continued, if it is. [now]: work that out at once, and tell how long it took. */
    private fun themed(pack: IconPack?, raw: Drawable, seed: Int, go: String? = null, way: String = prefs[P.iconFrames], now: ((Long) -> Unit)? = null): Bitmap = draw { c ->
        fun pixels(m: Bitmap) = IntArray(size * size).also { m.getPixels(it, 0, size, 0, 0, size, size) }
        fun picture(px: IntArray) = createBitmap(size, size).apply { setPixels(px, 0, size, 0, 0, size, size) }
        val back = pack?.back(seed)?.let { b -> draw { x -> b.fit(x) } }
        val kind = way; var hollow = false; val own = pack?.hasMask != true
        val frame = if (kind == "PACK") null else back?.let { Frame.read(pixels(it), size) }
            // A mere outline, behind the icon or on top of it.
            ?: Frame.closed(pixels(draw { x -> back?.let { x.drawBitmap(it, 0f, 0f, null) }; pack?.upon()?.fit(x) }), size)?.let { Frame.read(it, size) }?.also { hollow = true }
            ?: if (back == null && (kind == "CONTINUE" || own && kind == "MATCH")) Frame.read(pixels(bare(pack)), size) else null
        val ground = (raw as? AdaptiveIconDrawable)?.background
        val fill = frame != null && (kind == "FILL" || kind == "CONTINUE")
        val flat = if (fill && ground == null) draw { x -> raw.fit(x) } else null; val whole = flat?.let(::filled)
        val more = if (go == null || frame == null || flat == null || prefs[P.fillPaper] == "PACK" && !ContentFill.hasGround(pixels(flat), size)) null
            else continued(raw, flat, frame, now).also { if (it == null) later(go) { themed(pack, raw, seed, go, way) { } } }
        // An outline has no colour of its own to show where an icon has gaps.
        val paper by lazy { backgroundFor(flat ?: draw { x -> raw.fit(x) }) }
        fun under(x: Canvas) { if (hollow) x.drawColor(paper) }
        if (frame != null && more != null) c.drawBitmap(picture(frame.fill(more)), 0f, 0f, null)
        else if (frame != null && flat != null && whole != null) {
            // An older icon that is a full square is enlarged until it covers the frame, which then cuts its corners.
            val r = frame.inside; val k = minOf(whole.width() / r.width().toFloat(), whole.height() / r.height().toFloat()); val w = (whole.width() - r.width() * k).toInt() / 2; val h = (whole.height() - r.height() * k).toInt() / 2; whole.inset(w, h)
            c.drawBitmap(picture(frame.fill(pixels(draw { x -> under(x); x.spread(flat, whole, frame.inside) }))), 0f, 0f, null)
        } else if (frame != null && ground != null && fill) {
            // An icon in layers is larger than what is seen of it, so it can fill the frame to its border.
            val r = frame.inside; val part = (if (go == null) .25f else (1.5f * prefs[P.fillSize] / 100 - 1) / 2).coerceAtLeast(0f); val w = r.width(); val h = r.height()
            // Never squashed: in a frame that is not as wide as high it covers the longer side, unless that would cut too much of it away on the other.
            val whole = minOf(maxOf(w, h).toFloat(), minOf(w, h) / .7f).coerceAtLeast(maxOf(w, h) / (1 + 2 * part)); val wide = whole * (1 + 2 * part)
            // Its middle stays that of the frame, even where this lies between two points.
            val x = ((r.left + r.right - wide) / 2).toInt(); val y = ((r.top + r.bottom - wide) / 2).toInt()
            fun layer(d: Drawable) = draw { c -> d.setBounds(x, y, r.left + r.right - x, r.top + r.bottom - y); d.draw(c) }
            c.drawBitmap(picture(frame.fill(pixels(draw { x -> under(x); x.drawBitmap(layer(ground), 0f, 0f, null) }))), 0f, 0f, null)
            raw.foreground?.let { f ->
                val px = pixels(layer(f))
                for (i in px.indices) if (frame.cover[i] < 1) px[i] = ColorUtils.setAlphaComponent(px[i], (Color.alpha(px[i]) * frame.cover[i]).toInt())
                c.drawBitmap(picture(px), 0f, 0f, null)
            }
        } else {
            val tone = if (frame == null) null else Frame.edge(pixels(draw { x -> raw.fit(x) }), size) ?: if (hollow || own) paper else null
            (if (frame != null && tone != null) picture(frame.recolour(tone)) else back)?.let { c.drawBitmap(it, 0f, 0f, null) }
            val layer = createBitmap(size, size)
            Canvas(layer).let { l ->
                // In the icon shape, it is as large as it would be if nothing were chosen: small enough for its corners to lie within any shape.
                raw.fit(l, if (pack == null || own) .68f * normalize(raw) else pack.scale)
                pack?.mask()?.let { m -> // opaque mask pixels cut the icon away
                    val mb = draw { x -> m.fit(x) }
                    l.drawBitmap(mb, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
                }
            }
            c.drawBitmap(layer, 0f, 0f, null)
        }
        pack?.upon()?.fit(c)
    }
}
