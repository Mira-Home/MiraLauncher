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
import app.miralauncher.backup.Theme
import app.miralauncher.str
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp
import java.lang.ref.SoftReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Themes or wallpapers side by side, each a small screen with its name below. */
class Shelf(c: Context, private val all: List<Entry>) : Preference(c) {
    /** Those with the same [key] look the same. [about] is said below the name, and stands out if this is the one [inUse]. */
    class Entry(val name: String, val key: Any, val about: String? = null, val inUse: Boolean = false, /** Not on the main thread. */ val draw: (Int, Int) -> Bitmap, val open: () -> Unit)
    init { layoutResource = R.layout.shelf; isSelectable = false }

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val box = h.itemView as ViewGroup; box.removeAllViews()
        val room = context.resources.configuration.screenWidthDp - 32; val n = (room / 108).coerceIn(2, 6); val gap = 12
        val w = context.dp((room - gap * (n - 1)) / n.toFloat()); val tall = w * 16 / 9
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }; box.addView(column)
        for (row in all.chunked(n)) column.addView(LinearLayout(context).apply {
            row.forEachIndexed { i, e -> addView(card(e, w, tall), LinearLayout.LayoutParams(w, -2).apply { if (i > 0) marginStart = context.dp(gap) }) }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dp(14) })
    }

    private fun card(e: Entry, w: Int, tall: Int) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; id = R.id.theme_card
        val accent = context.colorOf(androidx.appcompat.R.attr.colorAccent)
        addView(Hole(context).apply {
            part = null; addView(ImageView(context).apply { show(e, w, tall) }, LinearLayout.LayoutParams(-1, -1))
            foreground = GradientDrawable().apply { cornerRadius = radius; if (e.inUse) setStroke(context.dp(3), accent) else setStroke(context.dp(1), context.colorOf(android.R.attr.textColorPrimary) and 0x22FFFFFF) }
        }, LinearLayout.LayoutParams(w, tall))
        fun line(s: String, size: Float, color: Int, most: Int = 1) = addView(TextView(context).apply { text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER; maxLines = most; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(if (size > 13) 7 else 0) })
        line(e.name, 14f, context.colorOf(android.R.attr.textColorPrimary), 2)
        if (e.about != null) line(e.about, 12f, if (e.inUse) accent else context.colorOf(android.R.attr.textColorSecondary))
        isClickable = true; setOnClickListener { e.open() }
    }

    /** One that was drawn before is there at once. The page does not wait for the others, as a wallpaper takes a moment to paint. */
    private fun ImageView.show(e: Entry, w: Int, tall: Int) {
        val key = listOf(w, tall, e.key); drawn[key]?.get()?.let { return setImageBitmap(it) }
        val c = context.applicationContext
        painter.execute { val b = drawn[key]?.get() ?: e.draw(w, tall).also { if (drawn.size > 60) drawn.clear(); drawn[key] = SoftReference(it) }
            main.post { setImageBitmap(b); if (Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0) { alpha = 0f; animate().alpha(1f).setDuration(150).start() } } }
    }

    companion object {
        fun theme(c: Context, t: Theme, worn: Boolean, open: () -> Unit) = Entry(t.name.ifEmpty { c.str(R.string.unnamed_theme) }, ThemePicture.sameness(c, t),
            if (worn) c.str(R.string.theme_in_use) else if (t.author.isNotEmpty()) c.str(R.string.theme_by, t.author) else null, worn, { w, h -> ThemePicture.draw(c.applicationContext, t, w, h, clear = true) }, open)
        private val painter = Executors.newSingleThreadExecutor(); private val main = Handler(Looper.getMainLooper())
        private val drawn = ConcurrentHashMap<Any, SoftReference<Bitmap>>()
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
    hole?.run { foreground = if (chosen) GradientDrawable().apply { cornerRadius = radius; setStroke(context.dp(3), accent) } else null }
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

/** Some of the user's icons, continued with what is set now, and how long that takes on this phone. Those that need it most come first: older ones, then others that the pack does not cover, then any. */
@android.annotation.SuppressLint("ViewConstructor")
class FillSample(c: Context) : LinearLayout(c), android.content.SharedPreferences.OnSharedPreferenceChangeListener {
    private val app = App.of(c)
    private val apps = app.apps.visible().let { all -> (app.apps.frequent(8) + all).distinctBy { it.key } }
    private var chosen: List<app.miralauncher.apps.AppEntry>? = null; private var older = 0; private var here = false
    /** What the icons were made with, as it takes a while to make them. */
    private var with: List<Any?>? = null
    private fun set() = app.prefs.sp.all.filterKeys { it.startsWith("icon_") }.toSortedMap().toList()
    private val icons = LinkedHashMap<app.miralauncher.apps.AppEntry, Bitmap>(); private val times = ArrayList<Long>(); private var ended = false
    private val hole = Hole(c).apply { gravity = Gravity.CENTER; minimumHeight = dp(96); setPadding(dp(8), dp(8), dp(8), dp(8)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
    private val line = TextView(c).apply { id = R.id.fill_time; textSize = 13f; setTextColor(c.colorOf(android.R.attr.textColorSecondary)); setPadding(dp(2), dp(8), dp(2), 0) }

    init { orientation = VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(12)); addView(hole, LayoutParams(-1, -2)); addView(line) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); here = true; app.prefs.sp.registerOnSharedPreferenceChangeListener(this); if (!ended || with != set()) work() else fill() }
    override fun onDetachedFromWindow() { app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this); later.removeCallbacks(start); app.icons.tryOut(emptyList()) { _, _, _ -> }; here = false; super.onDetachedFromWindow() }
    /** The line has room for all it may say from the start. What is below would move otherwise, as soon as the icons are there. */
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight - line.paddingLeft - line.paddingRight
        if (room > 0) listOf(took(88.88), context.str(R.string.fill_kept), context.str(R.string.fill_no_icons)).maxOf { android.text.StaticLayout.Builder.obtain(it, 0, it.length, line.paint, room).build().lineCount }.let { if (line.minLines != it) line.minLines = it }
        super.onMeasure(w, h)
    }
    private fun took(s: Double) = context.str(R.string.fill_time, java.text.NumberFormat.getInstance().apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }.format(s))
    // A slider says so with every step.
    override fun onSharedPreferenceChanged(sp: android.content.SharedPreferences?, key: String?) { if (key?.startsWith("icon_fill_") == true) { later.removeCallbacks(start); later.postDelayed(start, 250) } }
    private val later = android.os.Handler(android.os.Looper.getMainLooper())
    private val start = Runnable { work() }

    private fun work() {
        val apps = chosen ?: return app.icons.uncovered(apps, SHOWN) { l, n -> chosen = (l + (this.apps - l.toSet())).take(SHOWN); older = n; if (here) work() }
        ended = false; times.clear(); with = set()
        // Those from before stay until their turn comes, so that nothing flickers.
        app.icons.tryOut(apps) { e, b, ms -> if (e == null || b == null) ended = true else { icons[e] = b; if (ms >= 0) times += ms }; fill() }
        fill()
    }

    private fun fill() {
        val s = Look(context, app.prefs).desktop(context); hole.removeAllViews()
        // As many places as there may be icons, so that they do not move about.
        val all = icons.entries.toList()
        for (i in 0 until if (ended) maxOf(1, all.size) else SHOWN) hole.addView(IconView(context, s).apply { label = all.getOrNull(i)?.key?.label.orEmpty(); icon = all.getOrNull(i)?.value }, LinearLayout.LayoutParams(0, -2, 1f))
        line.text = when {
            ended && older == 0 -> context.str(R.string.fill_no_icons)
            times.isNotEmpty() -> took(times.average() / 1000)
            else -> context.str(R.string.fill_kept).takeIf { ended }.orEmpty()
        }
    }
    private companion object { const val SHOWN = 5 }
}
