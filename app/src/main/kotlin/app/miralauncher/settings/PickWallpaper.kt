package app.miralauncher.settings

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.createBitmap
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.alive.Film
import app.miralauncher.alive.LiveTile
import app.miralauncher.alive.LiveView
import app.miralauncher.alive.Scenery
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/** Wallpapers: what the user has brought along, those of their themes, and Mira's own. */
internal class PickWallpaper(a: PickActivity) : Counter(a) {
    override val title = R.string.menu_wallpaper; override val all = R.string.wallpapers_all; override val mine = R.string.wallpapers_mine; override val ready = R.string.wallpapers_ready; override val adds = R.string.wallpaper_add_own
    private val app = App.of(a); private val themes = Themes(app); private val picked get() = a.picked; private val works = Alive.works(a)
    /** One that Mira paints, and one that belongs to a theme of the user. */
    private class Painted(val name: String); private class Hung(val bytes: ByteArray)
    private var used: String? = null

    override fun offers(): List<Offer> {
        val live = works && Film.on(a); used = if (live) Film.now(a).let { w -> w.painted?.let { MIRA + it } ?: (FILM + w.file!!.name) } else Paper.of(a)
        val files = (Mine.all(a).map { Triple(PHOTO + it.file.name, it as Any, it.file.name.substringBefore('_')) } + (if (works) Film.all(a) else emptyList()).map { Triple(FILM + it.name, it as Any, it.name.filter(Char::isDigit)) }).sortedByDescending { it.third.toLongOrNull() ?: 0 }
        fun offer(key: String, name: String, mine: Boolean, thing: Any) = Offer(key, name, mine, key == used, thing)
        return listOf(Offer("plus", a.str(R.string.wallpaper_add_own), true, false, null)) +
            files.map { (k, x, _) -> offer(k, a.str(if (x is File) R.string.wallpaper_my_video else R.string.wallpaper_my_photo), true, x) } +
            // Two looks can share one.
            themes.all().values.flatMap { it.looks }.flatMap { listOfNotNull(it, it.dark) }.filter { it.wallpaper != null }.distinctBy { it.wallpaper.contentHashCode() }.map { t -> offer(THEME + t.wallpaper.contentHashCode(), t.name.ifEmpty { a.str(R.string.unnamed_theme) }, true, Hung(t.wallpaper!!)) } +
            themes.ready().flatMap { it.looks }.flatMap { listOfNotNull(it, it.dark) }.filter { it.painted != null }.distinctBy { it.painted }.map { t -> offer(MIRA + t.painted, t.name, false, Painted(t.painted!!)) }
    }
    private fun can(o: Offer) = works && (o.thing as? Painted)?.name in Scenery.ALL
    private fun film(o: Offer) = if (o.thing is File) Film.What(null, o.thing) else if (can(o) && o.key !in picked.still) Film.What((o.thing as Painted).name, null) else null

    /** What it is like depends on the colours of what lies on it, too. */
    private val look by lazy { ThemePicture.sameness(app, ThemeFile.current(app, "")) }
    override fun sameness(o: Offer): Any = listOf(o.key, picked.lock, look)
    override fun alike(o: Offer): Any = o.key
    private fun paper(o: Offer, w: Int, h: Int): Bitmap = when (val x = o.thing) { is Painted -> Wallpapers.paint(x.name, w, h); is Hung -> Wallpapers.small(x.bytes, w, h); is Mine.Photo -> Mine.small(x, w, h); else -> Wallpapers.small(Film.still(x as File).readBytes(), w, h) }
    override fun picture(o: Offer, w: Int, h: Int, small: Boolean): Pair<Bitmap?, Bitmap?> = paper(o, w, h) to
        // The small ones are about the wallpaper alone.
        (if (small) null else if (picked.lock) createBitmap(w, h).also { LockFace.draw(app, android.graphics.Canvas(it), android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat())) } else ThemePicture.draw(app, ThemeFile.current(app, ""), w, h, clear = true, hang = false, bare = true))
    override fun moves(o: Offer): Pair<Any, (Context) -> View>? = film(o)?.let { w -> w to { x -> if (w.painted != null) LiveTile(x, w.painted) else LiveView(x, w) } }
    override fun tiny(o: Offer, w: Int, h: Int) = paper(o, w, h) to null
    override fun side(o: Offer) = ways(o)?.let(a::wide) ?: 0
    private val tone by lazy { Shades.of(app)?.page?.accent ?: Shades.ORANGE }
    override fun accent(o: Offer) = tone

    override fun line(o: Offer, to: FrameLayout) {
        fun put(v: View) = to.addView(v, FrameLayout.LayoutParams(-2, -1, Gravity.START))
        fun words() = a.words(14f).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; maxLines = 2 }
        // The switch comes first, and the word after it.
        if (can(o)) put(SwitchCompat(a).apply { id = R.id.pick_moves; layoutDirection = if (a.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL; text = a.str(R.string.wallpaper_animate); textSize = 14f; always(-1); switchPadding = a.dp(10); isChecked = o.key !in picked.still; setOnCheckedChangeListener { _, on -> if (on) picked.still -= o.key else picked.still += o.key; a.turned() } })
        else if ((o.thing is Mine.Photo || o.thing is File) && o.key != used) put(words().apply { id = R.id.pick_remove; text = a.str(R.string.remove); val s = a.dp(20); setCompoundDrawablesRelative(androidx.core.content.ContextCompat.getDrawable(a, R.drawable.ic_bin)!!.mutate().apply { setTint(-1); setBounds(0, 0, s, s) }, null, null, null); compoundDrawablePadding = a.dp(8); setPaddingRelative(0, 0, a.dp(12), 0); background = Look.pressable(0, a.dp(12).toFloat()); setOnClickListener { remove(o) } })
        else put(words().apply { id = R.id.pick_line; text = a.str(if (o.thing == null) R.string.wallpaper_add_about else if (o.key == used) R.string.theme_in_use else R.string.wallpaper_still); always(0xC8FFFFFF.toInt()) })
    }
    private fun remove(o: Offer) {
        val x = o.thing; val at = a.at; val back: () -> Unit
        if (x is Mine.Photo) { Mine.drop(x); back = { Mine.back(x) } } else { Film.drop(x as File); back = { Film.back(x) } }
        a.renew("", at); a.undo.offer(a.str(R.string.removed_x, o.name)) { back(); a.renew(o.key) }
    }

    override fun ways(o: Offer): Ways? = if (o.thing == null) null else Ways(Triple(R.id.pick_home, R.drawable.ic_page_home, R.string.page_home), Triple(R.id.pick_lock, R.drawable.ic_lock, R.string.wallpaper_lock), picked.lock, R.string.look_home to R.string.look_lock) { picked.lock = it; a.changed() }
    override val said = listOf(R.string.wallpaper_set, R.string.wallpaper_choose)
    override fun words(o: Offer) = (if (o.thing == null) R.string.wallpaper_choose else R.string.wallpaper_set) to true

    override fun use(o: Offer) {
        // Android's own screen asks where one that moves is to go.
        film(o)?.let { w -> Film.choose(a, w); if (Film.on(a)) { a.toast(R.string.wallpaper_done); a.renew() } else a.start(Film.ask(a)); return }
        val home = WallpaperManager.FLAG_SYSTEM; val lock = WallpaperManager.FLAG_LOCK; val ways = listOf(R.string.page_home to home, R.string.wallpaper_lock to lock, R.string.wallpaper_both to (home or lock))
        Question(a).setTitle(a.str(R.string.wallpaper_where)).setItems(ways.map { a.str(it.first) }.toTypedArray()) { _, i -> hang(o, ways[i].second) }.setNegativeButton(android.R.string.cancel, null).show()
    }
    private fun hang(o: Offer, where: Int) {
        if (a.reading) return; a.reading = true
        thread(name = "wallpaper") {
            val ok = try { val t = trial(o); Mine.hang(app, t, where).also { if (it && where and WallpaperManager.FLAG_SYSTEM != 0) Paper.call(app, o.key) } } catch (_: IOException) { false } catch (_: RuntimeException) { false } catch (_: OutOfMemoryError) { false }
            a.runOnUiThread { a.reading = false; a.toast(if (ok) R.string.wallpaper_done else R.string.theme_wallpaper_failed); if (ok && !a.isDestroyed) a.renew() }
        }
    }
    /** As large as the screen needs it. Not for the main thread. */
    private fun trial(o: Offer): Paper.Trial = when (val x = o.thing) {
        is Painted -> Paper.Trial(Wallpapers.forScreen(app, x.name), false, live = film(o), key = o.key)
        is Hung -> Wallpapers.upright(app).let { (w, h) -> Paper.Trial(Wallpapers.photo(x.bytes, w, h), true, key = o.key) }
        is Mine.Photo -> Mine.trial(x)
        else -> Paper.Trial(android.graphics.BitmapFactory.decodeFile(Film.still(x as File).path) ?: throw IOException(x.name), false, live = film(o), key = o.key)
    }
    /** Reads or paints, which takes a moment. */
    private fun get(make: () -> Paper.Trial, then: (Paper.Trial) -> Unit) {
        if (a.reading) return; a.reading = true
        thread(name = "wallpaper") {
            val t = try { make() } catch (_: IOException) { null } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            a.runOnUiThread { a.reading = false; if (a.isDestroyed) return@runOnUiThread; if (t == null) a.toast(R.string.file_not_read) else then(t) }
        }
    }
    /** On the real home screen, behind the user's icons. */
    override fun open(o: Offer) = get({ trial(o) }) { t -> Paper.trying = t
        a.startActivity(Intent(a, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER).putExtra(LauncherActivity.EXTRA_AT, 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); a.finishAffinity() }

    // ---- Adding one ----

    private val videos = if (Build.VERSION.SDK_INT >= 28) arrayOf("video/*", "image/gif", "image/webp") else arrayOf("video/*")
    override fun add() {
        val ways = listOfNotNull(R.string.wallpaper_photo to { a.photo.ask(a, "image/*"); Unit }, if (works) (if (Build.VERSION.SDK_INT >= 28) R.string.wallpaper_film else R.string.wallpaper_video) to { a.film.ask(a, videos); Unit } else null, if (apps().isNotEmpty()) R.string.wallpaper_from_app to ::from else null)
        Question(a).setTitle(a.str(R.string.wallpaper_add)).setItems(ways.map { a.str(it.first) }.toTypedArray()) { _, i -> ways[i].second() }.setNegativeButton(android.R.string.cancel, null).show()
    }
    override fun menu(m: Menu, o: Offer?) { m.add(R.string.wallpaper_add).setIcon(R.drawable.ic_plus).setIconTintList(android.content.res.ColorStateList.valueOf(-1)).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS).setOnMenuItemClickListener { add(); true } }

    fun photo(uri: Uri) = get({ Wallpapers.upright(app).let { (w, h) -> Paper.Trial(Wallpapers.photo(app.contentResolver, uri, w, h), true) } }) { FitActivity.start(a, it, FitActivity.MINE) }
    fun film(uri: Uri) {
        if (a.reading) return; a.reading = true; a.toast(R.string.wallpaper_film_copies)
        thread(name = "wallpaper") {
            val (f, why) = try { Film.take(app, uri) to 0 } catch (_: Film.Large) { null to R.string.wallpaper_film_large } catch (_: Film.Still) { null to R.string.wallpaper_film_still } catch (_: IOException) { null to R.string.file_not_read } catch (_: RuntimeException) { null to R.string.file_not_read } catch (_: OutOfMemoryError) { null to R.string.file_not_read }
            a.runOnUiThread { a.reading = false; if (f == null) a.toast(why) else if (a.isDestroyed) PickActivity.want = FILM + f.name else a.renew(FILM + f.name) }
        }
    }

    private class Other(val name: String, val open: Intent, val icon: android.graphics.drawable.Drawable)
    private fun apps(): List<Other> {
        val pm = a.packageManager
        fun apps(what: String) = pm.queryIntentActivities(Intent(what), 0).filter { it.activityInfo.packageName != a.packageName && it.activityInfo.exported }.map { what to it }
        // Those that move have a list of their own, which on some phones belongs to an app that has the others too.
        val all = apps(Intent.ACTION_SET_WALLPAPER).let { l -> l + apps(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).filter { x -> l.none { it.second.activityInfo.packageName == x.second.activityInfo.packageName } } }
        // Once each: some apps have several ways in with the same name, and some phones have the same one twice, from Android and from Google.
        return all.map { (what, x) -> Triple(what, x, x.loadLabel(pm).toString()) }.distinctBy { (_, x, name) -> x.activityInfo.packageName to name }.distinctBy { (_, x, name) -> x.activityInfo.name to name }
            .sortedBy { it.third.lowercase() }.map { (what, x, name) -> Other(name, Intent(what).setClassName(x.activityInfo.packageName, x.activityInfo.name), x.loadIcon(pm)) }
    }
    private fun from() {
        val all = apps(); val ink = a.shades!!.bar.text
        val rows = object : ArrayAdapter<Other>(a, 0, all) { override fun getView(i: Int, old: View?, p: ViewGroup): View = (old as? TextView ?: TextView(a).apply { textSize = 16f; gravity = Gravity.CENTER_VERTICAL; minHeight = a.dp(56); setPadding(a.dp(24), a.dp(6), a.dp(24), a.dp(6)); compoundDrawablePadding = a.dp(16); always(ink); textAlignment = View.TEXT_ALIGNMENT_VIEW_START }).apply { val s = a.dp(36); text = all[i].name; setCompoundDrawablesRelative(all[i].icon.apply { setBounds(0, 0, s, s) }, null, null, null) } }
        Question(a).setTitle(a.str(R.string.wallpaper_from_app)).setAdapter(rows) { _, i -> a.start(all[i].open) }.setNegativeButton(android.R.string.cancel, null).show()
    }
    /** What other apps have that moves. */
    override fun others(): Pair<Int, List<Shelf.Entry>> { val now = Alive.now(a); return R.string.wallpaper_live to Alive.all(a).map { x -> Shelf.Entry(x.name, "live" to x.what, inUse = x.what == now, draw = { w, h -> Alive.picture(app, x, w, h) }) { a.start(Alive.set(x.what)) } } }

    companion object { const val MIRA = "mira:"; const val PHOTO = "photo:"; const val FILM = "film:"; const val THEME = "theme:" }
}
