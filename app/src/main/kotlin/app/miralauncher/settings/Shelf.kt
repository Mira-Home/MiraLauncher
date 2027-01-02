package app.miralauncher.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.alive.LiveTile
import app.miralauncher.backup.ThemeSet
import app.miralauncher.count
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp
import java.lang.ref.SoftReference
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Small screens with their names below: themes, variants of one, or wallpapers. */
object Shelf {
    /** Those with the same [key] look the same. */
    class Entry(val name: String, val key: Any, val inUse: Boolean = false, val kind: Int = R.id.theme_card, /** Not on the main thread. Null for a place where something can be added. */ val draw: ((Int, Int) -> Bitmap)?, val open: () -> Unit)

    /** One of them on its own, with a picture of [w] by [tall]. */
    fun card(c: Context, e: Entry, w: Int, tall: Int) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; id = e.kind
        addView(Hole(context).apply { part = null; addView(ImageView(context).apply { show(e, w, tall) }, LinearLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(w, tall))
        addView(TextView(context).apply { text = e.name; textSize = 14f; setTextColor(context.colorOf(android.R.attr.textColorPrimary)); gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(7) })
        isClickable = true; setOnClickListener { e.open() }; mark(e)
    }
    /** Shows whether it is in use. */
    private fun View.mark(e: Entry) {
        isSelected = e.inUse; val h = (this as ViewGroup).getChildAt(0) as? Hole ?: return
        if (e.inUse) h.ring(dp(3), context.colorOf(androidx.appcompat.R.attr.colorAccent)) else h.ring(dp(1), context.colorOf(android.R.attr.textColorPrimary) and 0x22FFFFFF)
    }

    /** One that was drawn before is there at once. The page does not wait for the others, as a wallpaper takes a moment to paint. */
    fun ImageView.show(e: Entry, w: Int, tall: Int) {
        val key = listOf(w, tall, e.key); keep = true; tag = key; drawn[key]?.get()?.let { return setImageBitmap(it) }
        val c = context.applicationContext
        painter.execute(Job(this) {
            // Nobody waits for the pictures of a page that is closed by now. What they are of may be gone as well, such as a photo that was just removed.
            if (abandoned) return@Job
            val b = drawn[key]?.get() ?: try { e.draw!!(w, tall) } catch (_: OutOfMemoryError) { return@Job } catch (_: RuntimeException) { return@Job } catch (_: java.io.IOException) { return@Job }.also { if (keep) drawn[key] = SoftReference(it) }
            main.post { if (tag != key) return@post; setImageBitmap(b); if (Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0) { alpha = 0f; animate().alpha(1f).setDuration(150).start() } } })
    }

    /** One of the looks of a theme. */
    fun variant(c: Context, s: ThemeSet, look: Int, chosen: Boolean, dark: Boolean?, open: () -> Unit) = s.looks[look].let { t -> Entry(name(c, s, look), ThemePicture.sameness(c, t, dark), inUse = chosen, kind = R.id.theme_variant, draw = { w, h -> ThemePicture.draw(c.applicationContext, t, w, h, clear = true, dark = dark) }, open = open) }
    fun name(c: Context, s: ThemeSet, look: Int) = s.looks[look].variantName.ifEmpty { if (look == 0) c.str(R.string.variant_first) else c.str(R.string.unnamed_theme) }
    private val painter = Job.painter(LinkedBlockingQueue()); private val main = Handler(Looper.getMainLooper())
    /** Too many of them are never all gone at once, as some of those are on the page now. The one that was not looked at for longest goes. */
    private val drawn: MutableMap<Any, SoftReference<Bitmap>> = java.util.Collections.synchronizedMap(object : LinkedHashMap<Any, SoftReference<Bitmap>>(64, .75f, true) { override fun removeEldestEntry(e: Map.Entry<Any, SoftReference<Bitmap>>) = size > MOST })
    /** Whether anyone may still look at them. */
    @Volatile private var keep = false
    /** A page is closed: what was still to be painted for it is not, and does not hold on to it until its turn comes. */
    fun closed() = Job.forget(painter)
    internal val kept get() = drawn.size
    /**
     * Android itself only lets go of them once memory is short, and together they take as much as a quarter of all that Mira needs. So they are gone a while
     * after the user has left. Someone who only has a look at the home screen finds them there at once.
     */
    fun left() { main.removeCallbacks(gone); main.postDelayed(gone, STAY) }
    fun entered() = main.removeCallbacks(gone)
    private val gone = Runnable { keep = false; drawn.clear(); LiveTile.forget() }
    internal const val STAY = 60_000L; internal const val MOST = 90
}

/** One of a few to choose from, side by side. Nothing happens on a tap on the one that is [on] already. */
fun chip(c: Context, name: Int, words: String, on: Boolean, act: () -> Unit) = TextView(c).apply {
    val primary = c.colorOf(android.R.attr.textColorPrimary); val accent = c.colorOf(androidx.appcompat.R.attr.colorAccent)
    id = name; text = words; textSize = 14f; gravity = Gravity.CENTER; minHeight = c.dp(40); minWidth = c.dp(48); maxLines = 2; isSelected = on
    setPadding(c.dp(14), c.dp(4), c.dp(14), c.dp(4)); always(if (on) Look.textOn(accent) else primary)
    background = if (on) Look.rounded(accent, c.dp(20).toFloat()) else Look.pressable(0, c.dp(20).toFloat()).apply { (getDrawable(0) as GradientDrawable).setStroke(c.dp(1), primary and 0x60FFFFFF) }
    setOnClickListener { if (!on) act() }
}

/** Views in lines, as many next to each other as there is room for. */
class Lines(c: Context, /** Each line in the middle, rather than from the start. */ private val middle: Boolean = false) : ViewGroup(c) {
    private val gap = dp(8); private val at = ArrayList<android.graphics.Point>()
    override fun onMeasure(wide: Int, high: Int) {
        val w = MeasureSpec.getSize(wide); var x = 0; var y = 0; var line = 0; at.clear()
        fun center() { if (middle) at.filter { it.y == y }.let { l -> l.forEach { it.x += (w - (x - gap)) / 2 } } }
        for (i in 0 until childCount) {
            val v = getChildAt(i); val own = v.layoutParams.width; v.measure(MeasureSpec.makeMeasureSpec(if (own > 0) minOf(own, w) else w, if (own > 0) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + v.measuredWidth > w) { center(); x = 0; y += line + gap; line = 0 }
            at += android.graphics.Point(x, y); x += v.measuredWidth + gap; line = maxOf(line, v.measuredHeight)
        }
        center(); setMeasuredDimension(w, y + line + paddingBottom)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) { val v = getChildAt(i); val p = at[i]; val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - p.x - v.measuredWidth else p.x; v.layout(x, p.y, x + v.measuredWidth, p.y + v.measuredHeight) }
    }
}

/** An icon pack to choose, with what it makes of some of the user's own apps, over their wallpaper. */
class PackRow(c: Context, private val pack: String, name: String, chosen: Boolean, choose: () -> Unit) : Preference(c) {
    private val app = App.of(c)
    private val apps = app.apps.visible().let { all -> (app.apps.frequent(5) + all).distinctBy { it.key }.take(5) }
    private var icons: List<Bitmap>? = null
    private var asked = false
    private var hole: Hole? = null; private var line: TextView? = null
    var chosen = chosen; set(v) { field = v; mark() }

    init { layoutResource = R.layout.shelf; title = name; setOnPreferenceClickListener { choose(); true } }

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val box = h.itemView as ViewGroup; box.removeAllViews()
        box.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, context.dp(6), 0, context.dp(8))
            addView(TextView(context).apply {
                line = this; text = title; textSize = 16f; setPaddingRelative(context.dp(2), 0, 0, context.dp(6))
            })
            addView(Hole(context).apply {
                hole = this; calm = true; gravity = Gravity.CENTER; setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }, LinearLayout.LayoutParams(-1, -2))
        })
        fill(); mark()
        // Large packs take a while to read, so only those that are looked at are, and not while the page waits.
        if (!asked) { asked = true; app.icons.sample(pack, apps) { icons = it; fill() } }
    }

    private fun mark() = marked(chosen, hole, line, R.string.theme_in_use)
    private fun fill() {
        val to = hole ?: return; val s = Look(context, app.prefs).desktop(context); to.removeAllViews()
        apps.forEachIndexed { i, e -> to.addView(IconView(context, s).apply { label = e.label; icon = icons?.getOrNull(i) }, LinearLayout.LayoutParams(0, -2, 1f)) }
    }
}

/** Shows whether a row is the chosen one. The row itself stays, so that nothing flickers. */
private fun Preference.marked(chosen: Boolean, hole: Hole?, line: TextView?, word: Int) {
    val accent = context.colorOf(androidx.appcompat.R.attr.colorAccent)
    hole?.run { if (chosen) ring(context.dp(3), accent) else foreground = null }
    line?.run { setTextColor(if (chosen) accent else context.colorOf(android.R.attr.textColorPrimary)); contentDescription = if (chosen) "$title, ${context.str(word)}" else null }
}

/** A way to make icons match the pack, shown with icons that it does not cover. */
class WayRow(c: Context, name: String, chosen: Boolean, choose: () -> Unit) : Preference(c) {
    private var hole: Hole? = null; private var line: TextView? = null
    var chosen = chosen; set(v) { field = v; mark() }
    var icons: List<Bitmap> = emptyList(); set(v) { field = v; fill() }
    init { layoutResource = R.layout.shelf; title = name; setOnPreferenceClickListener { choose(); true } }

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val box = h.itemView as ViewGroup; box.removeAllViews()
        box.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, context.dp(4), 0, context.dp(6)); minimumHeight = context.dp(68)
            addView(Hole(context).apply {
                hole = this; calm = true; gravity = Gravity.CENTER; setPadding(context.dp(6), context.dp(6), context.dp(6), context.dp(6)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }, LinearLayout.LayoutParams(context.dp(144), context.dp(56)))
            addView(TextView(context).apply {
                line = this; text = title; textSize = 16f; setPaddingRelative(context.dp(14), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        fill(); mark()
    }
    private fun mark() = marked(chosen, hole, line, R.string.chosen)
    private fun fill() { val to = hole ?: return; to.removeAllViews(); for (b in icons) to.addView(ImageView(context).apply { setImageBitmap(b) }, LinearLayout.LayoutParams(context.dp(44), context.dp(44))) }
}

/** A row that is this view, with what it shows and how far it has got. It keeps it while the list is built anew, or the row is out of sight. */
class ViewRow(c: Context, private val view: View) : Preference(c) {
    init { layoutResource = R.layout.sample; isSelectable = false }
    override fun onBindViewHolder(h: PreferenceViewHolder) { super.onBindViewHolder(h); val box = h.itemView as ViewGroup; if (view.parent !== box) { box.removeAllViews(); (view.parent as? ViewGroup)?.removeView(view); box.addView(view) } }
}

/** Some of the user's icons, continued with what is set now, and how long that takes on this phone. Those that need it most come first: older ones, then others that the pack does not cover, then any. Without a pack, only older ones are continued, so the rest are examples. */
@android.annotation.SuppressLint("ViewConstructor")
class FillSample(c: Context) : LinearLayout(c), android.content.SharedPreferences.OnSharedPreferenceChangeListener {
    private val app = App.of(c)
    private val apps = app.apps.visible().let { all -> (app.apps.frequent(8) + all).distinctBy { it.key } }
    private val alone = app.prefs[P.iconPack].isEmpty(); private val none = c.str(if (alone) R.string.fill_no_legacy else R.string.fill_no_icons)
    private var chosen: List<app.miralauncher.apps.AppEntry>? = null; private var older = 0; private var here = false
    /** What the icons were made with, as it takes a while to make them. */
    private var with: List<Any?>? = null
    private fun set() = app.prefs.sp.all.filterKeys { it.startsWith("icon_") }.toSortedMap().toList()
    /** By app, or else by the number of the example. */
    private val icons = LinkedHashMap<Any, Bitmap>(); private val times = ArrayList<Long>(); private var ended = false
    private val hole = Hole(c).apply { gravity = Gravity.CENTER; minimumHeight = dp(96); setPadding(dp(8), dp(8), dp(8), dp(8)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
    private val line = TextView(c).apply { id = R.id.fill_time; textSize = 13f; setTextColor(c.colorOf(android.R.attr.textColorSecondary)); setPadding(dp(2), dp(8), dp(2), 0) }

    init { orientation = VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(12)); addView(hole, LayoutParams(-1, -2)); addView(line) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); here = true; app.prefs.sp.registerOnSharedPreferenceChangeListener(this); if (!ended || with != set()) work() else fill() }
    override fun onDetachedFromWindow() { app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this); later.removeCallbacks(start); app.icons.tryOut(emptyList()) { _, _, _ -> }; here = false; super.onDetachedFromWindow() }
    /** The line has room for all it may say from the start. What is below would move otherwise, as soon as the icons are there. */
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight - line.paddingLeft - line.paddingRight
        if (room > 0) listOf(took(88.88), context.str(R.string.fill_kept), none).maxOf { android.text.StaticLayout.Builder.obtain(it, 0, it.length, line.paint, room).build().lineCount }.let { if (line.minLines != it) line.minLines = it }
        super.onMeasure(w, h)
    }
    private fun took(s: Double) = context.str(R.string.fill_time, java.text.NumberFormat.getInstance().apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }.format(s))
    // A slider says so with every step.
    override fun onSharedPreferenceChanged(sp: android.content.SharedPreferences?, key: String?) { if (key?.startsWith("icon_fill_") == true) { later.removeCallbacks(start); later.postDelayed(start, 250) } }
    private val later = android.os.Handler(android.os.Looper.getMainLooper())
    private val start = Runnable { work() }

    private fun work() {
        val apps = chosen ?: return app.icons.uncovered(apps, SHOWN) { l, n -> chosen = if (alone) l.take(n) else (l + (this.apps - l.toSet())).take(SHOWN); older = n; if (here) work() }
        ended = false; times.clear(); with = set()
        // Those from before stay until their turn comes, so that nothing flickers.
        var n = 0
        app.icons.tryOut(apps, if (alone) minOf(4, SHOWN - apps.size) else 0) { e, b, ms -> if (b == null) ended = true else { icons[e ?: n++] = b; if (ms >= 0) times += ms }; fill() }
        fill()
    }

    private fun fill() {
        val s = Look(context, app.prefs).desktop(context); hole.removeAllViews()
        // As many places as there may be icons, so that they do not move about.
        val all = icons.entries.toList()
        for (i in 0 until if (ended) maxOf(1, all.size) else SHOWN) hole.addView(IconView(context, s).apply { label = all.getOrNull(i)?.key?.let { k -> (k as? app.miralauncher.apps.AppEntry)?.label ?: context.str(R.string.example) }.orEmpty(); icon = all.getOrNull(i)?.value }, LinearLayout.LayoutParams(0, -2, 1f))
        line.text = when {
            ended && older == 0 -> none
            times.isNotEmpty() -> took(times.average() / 1000)
            else -> context.str(R.string.fill_kept).takeIf { ended }.orEmpty()
        }
    }
    private companion object { const val SHOWN = 5 }
}

/** Something to paint for [of], on a thread that goes when there is nothing to do. */
internal class Job(private val of: View?, private val act: Job.() -> Unit) : Runnable {
    override fun run() = act()
    companion object {
        fun painter(line: java.util.concurrent.BlockingQueue<Runnable>) = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, line) { Thread(it, "pictures") }.apply { allowCoreThreadTimeOut(true) }
        /** Those for pages that are closed are not needed any more. */
        fun forget(p: ThreadPoolExecutor) { p.queue.removeIf { (it as? Job)?.of?.abandoned == true } }
    }
}

/** Whether the page that this was on is closed for good. */
internal val View.abandoned: Boolean get() = (generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.firstOrNull { it is android.app.Activity } as? android.app.Activity)?.isDestroyed == true
