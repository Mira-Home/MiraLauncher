package app.miralauncher.settings

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.miralauncher.ui.DrawerEntry
import app.miralauncher.ui.Tabs
import app.miralauncher.App
import app.miralauncher.backup.ThemeFile
import app.miralauncher.R
import app.miralauncher.apps.AppEntry
import app.miralauncher.model.Box
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.Dress
import app.miralauncher.ui.FolderLook
import app.miralauncher.ui.FolderShape
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.Band
import app.miralauncher.ui.BandGround
import app.miralauncher.ui.dp

/** A widget as many apps make them, in this [style], on the wallpaper. */
@android.annotation.SuppressLint("SetTextI18n")
internal fun widgetTile(c: Context, style: String): View {
    fun say(words: String, size: Float, color: Long) = android.widget.TextView(c).apply { text = words; textSize = size; setTextColor(color.toInt()); includeFontPadding = false; maxLines = 1 }
    val now = java.time.LocalTime.of(10, 9).format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
    val made = LinearLayout(c).apply {
        id = android.R.id.background; orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; background = Look.rounded(0xFFF3F5FA.toInt(), c.dp(14).toFloat()); setPadding(c.dp(12), c.dp(8), c.dp(12), c.dp(8))
        addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; addView(say(now, 18f, 0xFF1D2433), LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.widget.ImageView(c).apply { setImageDrawable(Sky()) }, LinearLayout.LayoutParams(c.dp(26), c.dp(26)))
        })
        addView(say(java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")), 11f, 0xFF6A7285), LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(2) })
        addView(View(c).apply { background = Look.rounded(0xFF3B7DE0.toInt(), c.dp(4).toFloat()) }, LinearLayout.LayoutParams(c.dp(56), c.dp(8)).apply { topMargin = c.dp(8) })
    }
    val app = App.of(c); val dress = Dress.of(c, Look(c, app.prefs), style)
    val host = object : android.widget.FrameLayout(c) { override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); dress?.over(this) } }
    host.addView(made, android.widget.FrameLayout.LayoutParams(-1, -1))
    return Hole(c).apply { calm = true; radius = c.dp(12).toFloat(); minimumWidth = c.dp(140); minimumHeight = c.dp(96); setPadding(c.dp(8), c.dp(8), c.dp(8), c.dp(8)); addView(host, LinearLayout.LayoutParams(-1, -1)) }
}

/** The sun behind a cloud, as in the widgets of many weather apps. */
private class Sky : android.graphics.drawable.Drawable() {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: android.graphics.Canvas) {
        val x = bounds.left.toFloat(); val y = bounds.top.toFloat(); val w = bounds.width().toFloat(); fun ball(cx: Float, cy: Float, r: Float) = c.drawCircle(x + w * cx, y + w * cy, w * r, p)
        p.color = 0xFFF2AE3A.toInt(); ball(.63f, .36f, .27f); p.color = 0xFF9FB0C8.toInt(); ball(.4f, .56f, .21f); ball(.66f, .66f, .17f); c.drawRoundRect(x + w * .08f, y + w * .56f, x + w * .86f, y + w * .86f, w * .15f, w * .15f, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** What samples show: apps that are used often, and others. */
internal fun App.sampleApps() = (apps.frequent(4) + apps.visible()).distinctBy { it.key }.take(9)

/** A folder in this [shape] with this [preview], to choose from. It lies on something that it stands out from, as on most wallpapers. */
internal fun folderTile(c: Context, preview: String, shape: String) = App.of(c).let { app -> val p = app.prefs; val look = Look(c, p); val s = look.desktop(c); IconView(c, s).apply {
    alone = true; isClickable = false; isFocusable = false; folder = app.sampleApps().map(app.icons::of).take(FolderShape.room(preview))
    val color = s.folderColor(if (p[P.folderMatch]) look.folder else look.folderIcon)
    val grounds = listOf(0xFF6B7488, 0xFF232936, 0xFFDCE1EA).map { it.toInt() }; fun seen(on: Int) = ColorUtils.calculateContrast(ColorUtils.compositeColors(color, on), on)
    setTag(R.id.tile_ground, grounds.firstOrNull { seen(it) >= 1.5 } ?: grounds.maxBy(::seen))
    folderLook = look.folder(p, s, preview, shape)
} }

/** A drawer folder with these [apps], in the size that an icon to be edited has, or its [own] icon. */
internal fun folderPicture(c: Context, apps: List<String>, own: ByteArray?): Bitmap {
    val app = App.of(c); own?.let(app.icons::picked)?.let { return it }
    val look = Look(c, app.prefs); val s = look.desktop(c); val v = IconView(c, s); val n = c.dp(200)
    v.alone = true; v.folder = apps.mapNotNull(app.apps::find).take(FolderShape.room(app.prefs[P.folderPreview])).map(app.icons::of)
    // Its background may let so much through that it would not be seen in a window.
    v.folderLook = look.folder(app.prefs, s).run { colored(ColorUtils.compositeColors(color, 0xFF6B7488.toInt())) }
    v.layout(0, 0, n, n); val b = v.iconBounds()
    return createBitmap(b.width().toInt().coerceAtLeast(1), b.height().toInt().coerceAtLeast(1)).also { Canvas(it).apply { translate(-b.left, -b.top) }.let(v::draw) }
}

/**
 * What something looks like with what is set now, over the real wallpaper, drawn by what draws the real one. It follows every change at once.
 * Only what is in it has to be said: that is asked for again whenever it could be different.
 */
abstract class Sample(c: Context) : Hole(c), SharedPreferences.OnSharedPreferenceChangeListener {
    protected val app = App.of(c)
    private val again: () -> Unit = { fill() }
    private val moved: (Set<Bitmap>) -> Unit = { app.icons.late += it; fill() }
    init { id = R.id.sample; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); app.prefs.sp.registerOnSharedPreferenceChangeListener(this); app.icons.watchers += again; app.icons.movers += moved; fill() }
    override fun onDetachedFromWindow() { app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this); app.icons.watchers -= again; app.icons.movers -= moved; super.onDetachedFromWindow() }
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) = fill()
    protected abstract fun fill()
}

/** The whole look as it is now, on two small phones: the home screen on one, the app drawer on the other, with the user's own apps. If there is a dark mode, it can be seen by day and in the dark. */
@android.annotation.SuppressLint("ViewConstructor")
class LookSample(c: Context) : Sample(c) {
    private val apps get() = (app.apps.frequent(16) + app.apps.visible()).distinctBy { it.key }.take(20)
    private var dark: Boolean? = null
    private val soon = android.os.Handler(android.os.Looper.getMainLooper()); private val all = Runnable { draw() }
    init { part = null; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO; orientation = VERTICAL }
    // A look is put together from many settings, which may all change at once.
    override fun fill() { soon.removeCallbacks(all); if (childCount == 0) draw() else soon.postDelayed(all, 60) }
    override fun onDetachedFromWindow() { soon.removeCallbacks(all); super.onDetachedFromWindow() }
    override fun onInterceptTouchEvent(e: android.view.MotionEvent) = false

    private fun draw() {
        val p = app.prefs; val both = p[P.nightMode] != "OFF"; val night = if (both) dark ?: Look.isNight(p) else null; val look = Look(context, p, dark = night); removeAllViews(); val pad = dp(10); setPadding(pad, pad, pad, pad)
        addView(LinearLayout(context).apply { gravity = Gravity.CENTER; clipChildren = false
            for ((i, v) in listOf(home(look), drawer(look)).withIndex()) addView(Phone(context, v), LayoutParams(-2, -1).apply { if (i > 0) marginStart = context.dp(16) }) }, LayoutParams(-1, 0, 1f))
        if (both) addView(LinearLayout(context).apply { gravity = Gravity.CENTER
            for ((name, on) in listOf(R.string.light_mode to false, R.string.page_night to true)) addView(android.widget.TextView(context).apply {
                text = context.str(name); textSize = 13f; gravity = Gravity.CENTER; isSelected = on == night; setTextColor(if (isSelected) 0xFF1B1C1E.toInt() else android.graphics.Color.WHITE); setPadding(dp(16), 0, dp(16), 0); minHeight = dp(32); minWidth = dp(72)
                background = Look.pressable(if (isSelected) 0xE6FFFFFF.toInt() else 0x66000000, dp(16).toFloat()); contentDescription = text; setOnClickListener { dark = on; draw() }
            }, LayoutParams(-2, -2).apply { marginStart = context.dp(4); marginEnd = context.dp(4) })
        }, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
    }

    private fun icon(e: AppEntry, s: CellStyle) = IconView(context, s).apply { label = e.label; icon = app.icons.of(e) }
    private fun row(all: List<View>) = LinearLayout(context).apply { clipChildren = false; for (v in all + List(4 - all.size) { View(context) }) addView(v, LayoutParams(0, -2, 1f)) }
    private fun home(look: Look) = LinearLayout(context).apply {
        val p = app.prefs; val s = look.desktop(context); val l = apps; orientation = VERTICAL; clipChildren = false; setPadding(dp(12), dp(28), dp(12), 0)
        addView(View(context).apply { background = look.panel("SEARCH_BAR", look.searchBar, dp(p[P.searchBarRadius]).coerceAtMost(dp(24)).toFloat()); if (p[P.searchBarOutline]) foreground = Look.rounded(0, dp(p[P.searchBarRadius]).coerceAtMost(dp(24)).toFloat()).apply { setStroke(dp(1), ColorUtils.setAlphaComponent(Look.textOn(look.seen(look.searchBar)), 110)) } }, LayoutParams(-1, dp(48)).apply { bottomMargin = context.dp(28) })
        val folder = IconView(context, s).apply { label = context.str(R.string.folder_word).replaceFirstChar(Char::uppercase); folder = l.takeLast(9).map(app.icons::of).take(FolderShape.room(p[P.folderPreview])); folderLook = look.folder(p, s) }
        addView(row(l.take(4).map { icon(it, s) }), LayoutParams(-1, -2)); addView(row(l.drop(4).take(3).map { icon(it, s) } + folder), LayoutParams(-1, -2).apply { topMargin = context.dp(14) })
        // A folder that is open, with its window.
        val f = look.folderCell(context); val window = LinearLayout(context).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(16), dp(8), dp(16)); background = look.panel("FOLDER", look.thick(look.folder), dp(p[P.folderRadius]).toFloat()); l.takeLast(3).forEach { addView(icon(it, f), LayoutParams(0, -2, 1f)) } }
        addView(window, LayoutParams(-1, -2).apply { topMargin = context.dp(20) }); addView(View(context), LayoutParams(1, 0, 1f))
        addView(android.widget.ImageView(context).apply { setImageDrawable(Dots(p[P.indicator], look.dots)) }, LayoutParams(-1, dp(18)).apply { bottomMargin = context.dp(6) })
        val d = look.dock(context); addView(LinearLayout(context).apply { gravity = Gravity.CENTER; background = look.dockPanel(); setPadding(0, dp(10), 0, dp(10)); l.drop(7).take(4).forEach { addView(icon(it, d), LayoutParams(0, -2, 1f)) } }, LayoutParams(-1, -2).apply { val w = if (p[P.dockRadius] > 0) 0 else -context.dp(12); marginStart = w; marginEnd = w; bottomMargin = if (p[P.dockRadius] > 0) context.dp(12) else 0 })
    }
    private fun drawer(look: Look) = LinearLayout(context).apply {
        val p = app.prefs; val s = look.drawerCell(context); val bg = look.seen(look.drawer); orientation = VERTICAL; clipChildren = false; setPadding(dp(12), dp(28), dp(12), 0); background = look.patch(look.drawer, look.drawer, 0f)
        if (p[P.drawerSearch] != "NONE") addView(View(context).apply { val r = dp(p[P.drawerSearchRadius]).coerceAtMost(dp(23)).toFloat(); background = look.drawerSearch?.let { look.panel("DRAWER", it, r) } ?: Look.rounded(Look.tone(bg) and 0x14FFFFFF, r) }, LayoutParams(-1, dp(46)).apply { bottomMargin = context.dp(20) })
        addView(LinearLayout(context).apply { orientation = VERTICAL; clipChildren = false; if (p[P.drawerCards]) background = look.card(context)
            for ((i, line) in apps.chunked(4).withIndex()) addView(row(line.map { icon(it, s) }), LayoutParams(-1, -2).apply { if (i > 0) topMargin = context.dp(14) }) }, LayoutParams(-1, -2))
    }

    /** Three pages, of which the first is seen. */
    private class Dots(private val kind: String, private val ink: Int) : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: android.graphics.Canvas) { if (kind == "NONE") return; val h = bounds.height().toFloat(); val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
            for (i in 0..2) { p.color = if (i == 0) ink else ColorUtils.setAlphaComponent(ink, 110); p.style = if (kind == "CIRCLE" && i > 0) android.graphics.Paint.Style.STROKE else android.graphics.Paint.Style.FILL; p.strokeWidth = h * .08f
                val at = x + (i - 1) * h * if (kind == "LINE") 1.6f else .95f; if (kind == "LINE") c.drawRoundRect(at - h * .8f, y - h * .09f, at + h * .8f, y + h * .09f, h, h, p) else c.drawCircle(at, y, h * .2f, p) } }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    /** Shows a whole screen in small. */
    private class Phone(c: Context, v: View) : ViewGroup(c) {
        init { addView(v); clipToOutline = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; foreground = android.graphics.drawable.GradientDrawable().apply { cornerRadius = c.dp(14).toFloat(); setStroke(c.dp(1), 0x59FFFFFF) }
            outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, v.dp(14).toFloat()) } }
        override fun onMeasure(w: Int, h: Int) { val high = MeasureSpec.getSize(h); val wide = high * WIDE / HIGH; setMeasuredDimension(wide, high); getChildAt(0).measure(MeasureSpec.makeMeasureSpec(dp(WIDE), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(HIGH), MeasureSpec.EXACTLY)) }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = getChildAt(0).run { layout(0, 0, measuredWidth, measuredHeight); pivotX = 0f; pivotY = 0f; scaleX = (r - l) / measuredWidth.toFloat(); scaleY = scaleX }
        override fun onInterceptTouchEvent(e: android.view.MotionEvent) = true
        private companion object { const val WIDE = 360; const val HIGH = 720 }
    }
    internal companion object { val painter: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "look").apply { isDaemon = true } } }
}

/** Holds one thing in its own size: in the middle, or at the bottom if it is [low]. If that is too much for the room there is, all of it is shown smaller. */
private class Fit(c: Context, v: View, private val low: Boolean) : ViewGroup(c) {
    init { addView(v); clipChildren = false }
    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h)); getChildAt(0).measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)) }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = getChildAt(0).run {
        val room = b - t; val y = if (low) room - measuredHeight else (room - measuredHeight) / 2; layout(0, y, measuredWidth, y + measuredHeight)
        pivotX = measuredWidth / 2f; pivotY = if (low) measuredHeight.toFloat() else measuredHeight / 2f; scaleX = minOf(1f, room / measuredHeight.coerceAtLeast(1).toFloat()); scaleY = scaleX
    }
}

/**
 * Part of the home screen, dock, drawer or a folder. With [look], half of it are icons that an icon pack does not cover. With [older], all of it are older icons:
 * those of apps that are here, and examples. With [ways], all but one look different in each way to make icons match the pack.
 */
class CellSample(c: Context, private val cell: P.Cell, private val look: Boolean = false, private val older: Boolean = false, private val ways: Boolean = false, private val rows: Int = 1) : Sample(c) {
    private val apps = app.sampleApps()
    private val name = app.store.groups.firstOrNull { it.type == GroupType.FOLDER }?.title
        ?: app.store.items.firstOrNull { it.type == ItemType.FOLDER && it.title.isNotEmpty() }?.title ?: c.str(R.string.folder_word).replaceFirstChar(Char::uppercase)
    private var bare = last[older]?.takeIf { (look || older) && it.first == app.prefs[P.iconPack] && it.second.all { e -> app.apps[e.key] === e } }?.second.orEmpty(); private var barePack: String? = if (bare.isEmpty()) null else last[older]?.first

    override fun onAttachedToWindow() { super.onAttachedToWindow(); seek() }
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) { super.onSharedPreferenceChanged(sp, key); if (key == P.iconPack.key) seek() }
    private fun seek() {
        val pack = app.prefs[P.iconPack]; if (!look && !older && !ways || pack == barePack) return
        val all = (app.apps.frequent(8) + app.apps.visible()).distinctBy { it.key }; fun found(l: List<AppEntry>) { if (barePack == pack) { bare = l; last[older] = pack to l; fill() } }
        barePack = pack; bare = emptyList()
        if (ways) { val now = kind(); app.icons.telling(all, 3) { l -> if (kind() == now) { told = now to l; fill() } } }
        else if (older) app.icons.older(all, 3, ::found) else if (pack.isNotEmpty()) app.icons.uncovered(all, 2) { l, _ -> found(l) }
    }
    /** Found last, so that a page which is built anew shows the same at once. Not if one of them is gone or has changed since. */
    private companion object { val last = HashMap<Boolean, Pair<String, List<AppEntry>>>(); var told: Pair<List<Any>, List<app.miralauncher.icons.Icons.Telling>>? = null }
    /** All that decides what those look like which are found for [ways]. */
    private fun kind() = app.prefs.let { p -> listOf(p[P.iconPack], app.icons.ways, p[P.iconStyle], P.studio.map { p[it] }, p[P.iconTile], p[P.iconGlyph], p[P.monochrome], p.shape(P.iconShape), p[P.iconShadow], p[P.fillSize], p[P.fillBorder]) }

    private fun icon(e: AppEntry, s: CellStyle) = IconView(context, s).apply { label = e.label; icon = app.icons.of(e) }
    private fun folder(title: String, icons: List<Bitmap>, s: CellStyle, look: Look) = app.prefs.let { p -> IconView(context, s).apply {
        label = title; folder = icons.take(FolderShape.room(p[P.folderPreview]))
        folderLook = look.folder(p, s)
    } }

    /** The user's own icon at a place, or null if there is nothing that can be shown here. */
    private fun own(i: Item, s: CellStyle, look: Look): IconView? {
        val o = app.store.owner(i)
        if (i.type == ItemType.FOLDER && i.link >= 0) return folder(o.title, app.inside(o).filter { it.type == ItemType.ITEM }.map(app.icons::of), s, look).apply { if (o.customIcon) icon = app.icons.of(o) }
        if (i.type != ItemType.ITEM) return null
        val e = (i.target as? Launchable.App)?.let(app.apps::find)
        return IconView(context, s).apply { label = if (i.customTitle) i.title else e?.label ?: i.title; icon = app.icons.of(i) }
    }

    private fun LinearLayout.cells(all: List<View?>, gap: Int = 0) = all.forEach { v -> addView(v ?: View(context), LinearLayout.LayoutParams(0, if (v == null) 1 else -2, 1f).apply { setMargins(gap, 0, gap, 0) }) }

    override fun fill() {
        val p = app.prefs; val look = Look(context, p); val pad = dp(12)
        removeAllViews(); setPadding(pad, pad, pad, pad); over = null; part = if (cell === P.dockCell) 1f else .3f
        val all = LinearLayout(context).apply { gravity = Gravity.CENTER; clipChildren = false }; addView(Fit(context, all, cell === P.dockCell), LinearLayout.LayoutParams(-1, -1))
        with(all) { when {
            cell === P.dockCell -> {
                val s = look.dock(context); val cols = p[P.dockCols]
                val mine = app.store.inBox(Box.DOCK, 0).filter { it.x < cols }.associateBy { it.x.toInt() }
                val dock = LinearLayout(context).apply {
                    id = R.id.sample_dock; gravity = Gravity.CENTER; background = look.dockPanel(); elevation = if (p[P.dockShadow]) context.dp(6).toFloat() else 0f
                    setPadding(0, context.dp(p[P.dockPadH]), 0, context.dp(p[P.dockPadH]))
                    cells(if (mine.isEmpty()) apps.take(minOf(cols, 5)).map { icon(it, s) } else List(cols) { x -> mine[x]?.let { own(it, s, look) } })
                }
                // As on the home screen, it lies at the bottom.
                val side = context.dp(p[P.dockPadW])
                this@CellSample.setPadding(0, 0, 0, 0)
                addView(dock, LinearLayout.LayoutParams(-1, -2).apply { setMargins(side, 0, side, 0) })
            }
            cell === P.drawerCell -> {
                val s = look.drawerCell(context); val each = p[P.drawerCards] && p[P.drawerCardEach]
                over = look.patch(look.drawer, look.drawer, radius)
                orientation = LinearLayout.VERTICAL
                // As the drawer puts them together: tabs next to the apps, the search bar beyond them, and the buttons at the end of whichever is there.
                val names = tabNames(); val bg = look.seen(look.drawer); val searching = p[P.drawerSearch] != "NONE"
                val strip = if (names.size > 1) tabs(names, bg, look) else null; val bar = if (searching) searchField(look) else null
                val main = LinearLayout(context).apply {
                    id = R.id.sample_drawer; orientation = VERTICAL; gravity = Gravity.CENTER; if (p[P.drawerCards] && !each) background = look.card(context)
                    // With neither of them there is room for another line.
                    for (line in apps.take(if (strip == null && bar == null) 8 else 4).chunked(4)) addView(LinearLayout(context).apply { clipChildren = false; cells(line.map { e -> icon(e, s).apply { if (each) background = look.card(context) } } + List(if (apps.size > 4) 4 - line.size else 0) { null }, if (each) context.dp(4) else 0) })
                }
                addView(main, LinearLayout.LayoutParams(-1, -2))
                val ends = p[P.drawerMenu].isNotEmpty()
                if (strip != null) addView(if (searching) strip else withButtons(strip, bg), if (p[P.drawerTabPosition] == "TOP") 0 else -1, LinearLayout.LayoutParams(-1, context.dp(44)))
                else if (!searching && ends) addView(withButtons(View(context), bg), if (p[P.drawerTabPosition] == "TOP") 0 else -1, LinearLayout.LayoutParams(-1, context.dp(44)))
                if (bar != null) (p[P.drawerSearch] == "TOP").let { top -> addView(withButtons(bar, bg), if (top) 0 else -1, LinearLayout.LayoutParams(-1, context.dp(46)).apply { if (top) bottomMargin = context.dp(6) else topMargin = context.dp(6) }) }
            }
            cell === P.folderCell -> {
                // One that is closed, next to the window it opens.
                val s = look.folderCell(context)
                addView(folder(name, apps.map(app.icons::of), look.desktop(context), look).apply { id = R.id.sample_folder }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER; setPadding(context.dp(6), pad, context.dp(6), pad); val color = look.thick(look.folder); val split = p[P.folderStyle] == "SPLIT"
                    background = if (split) BandGround(Band(context, p, color, Look.textOn(color))) else look.panel("FOLDER", color, context.dp(p[P.folderRadius]).toFloat())
                    elevation = if (p[P.folderShadow] && !split) context.dp(6).toFloat() else 0f; cells(apps.take(3).map { icon(it, s) })
                }, LinearLayout.LayoutParams(0, -2, 2.6f).apply { marginStart = context.dp(6) })
            }
            older -> { val s = look.desktop(context); cells(bare.map { icon(it, s) } + List(4 - bare.size) { i -> IconView(context, s).apply { label = context.str(R.string.example); icon = app.icons.example(i) { b -> icon = b } } }) }
            ways -> {
                val s = look.desktop(context); val seen = told?.takeIf { it.first == kind() }?.second.orEmpty()
                // One that the pack does cover, to compare them with.
                val mine = app.store.inBox(Box.DESKTOP, p[P.defaultPage]).sortedWith(compareBy({ it.y }, { it.x })).mapNotNull { (it.target as? Launchable.App)?.let(app.apps::find) }
                cells(listOf((mine + apps + app.apps.visible()).firstOrNull(app.icons::covered)?.let { icon(it, s) }) + List(3) { i -> seen.getOrNull(i)?.let { t -> IconView(context, s).apply { label = t.app?.label ?: context.str(R.string.example); icon = t.icon(p[P.iconFrames].takeIf { p[P.maskUnthemed] }) } } })
            }
            else -> {
                val s = look.desktop(context)
                val mine = app.store.inBox(Box.DESKTOP, p[P.defaultPage]).sortedWith(compareBy({ it.y }, { it.x })).filter { i -> bare.none { it.key == (i.target as? Launchable.App)?.let(app.apps::find)?.key } }.mapNotNull { own(it, s, look) }.take(4 * rows - bare.size)
                val row = mine + ((if (rows > 1) (app.apps.frequent(8) + app.apps.visible()).distinctBy { it.key } else apps) - bare.toSet()).take(4 * rows - bare.size - mine.size).map { icon(it, s) } + bare.map { icon(it, s) }
                if (rows == 1) cells(row) else { orientation = LinearLayout.VERTICAL; row.chunked(4).forEachIndexed { i, l -> addView(LinearLayout(context).apply { clipChildren = false; cells(l + List(4 - l.size) { null }) }, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = context.dp(8) }) } }
            }
        } }
    }

    /** The tabs that the drawer has now. */
    private fun tabNames(): List<String> {
        val p = app.prefs; if (!p[P.drawerTabs]) return emptyList()
        val own = app.store.groups.filter { it.type != GroupType.FOLDER }; val main = if (own.any { it.type == GroupType.ALL_APPS }) emptyList() else listOf(context.str(R.string.apps))
        return main + own.map { it.title } + (if (p[P.drawerWorkTab] && app.apps.visible().any { app.apps.isWork(it.profile) }) listOf(context.str(R.string.work)) else emptyList()) + if (p[P.drawerWidgets]) listOf(context.str(R.string.menu_widgets)) else emptyList()
    }
    private fun tabs(names: List<String>, bg: Int, look: Look) = android.widget.HorizontalScrollView(context).apply {
        id = R.id.sample_tabs; isHorizontalScrollBarEnabled = false; isFillViewport = true
        addView(LinearLayout(context).apply { gravity = Gravity.CENTER_HORIZONTAL; names.forEachIndexed { i, n -> addView(Tabs.Tab(context, n, app.prefs[P.drawerTabStyle], bg, Shades.accent(context, bg), look).apply { isNow(i == 0) }, LinearLayout.LayoutParams(-2, -1)) } })
    }
    private fun withButtons(main: View, bg: Int): View {
        val on = app.prefs[P.drawerMenu].let { if (DrawerEntry.used(app.prefs).isEmpty()) it - "MENU" else it }; if (on.isEmpty()) return main
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; addView(main, LinearLayout.LayoutParams(0, -1, 1f)); symbols(mapOf("SEARCH" to R.drawable.ic_search, "STORE" to R.drawable.ic_store, "MENU" to R.drawable.ic_more).filterKeys { it in on }, Look.textOn(bg), 44)
        }
    }
    private fun LinearLayout.symbols(all: Map<String, Int>, ink: Int, wide: Int) = all.values.forEach { icon -> addView(android.widget.ImageView(context).apply { setImageResource(icon); setColorFilter(ink); scaleType = android.widget.ImageView.ScaleType.CENTER }, LinearLayout.LayoutParams(context.dp(wide), -1)) }

    /** As in the drawer, on the colour that shows behind it there. */
    private fun searchField(look: Look) = LinearLayout(context).apply {
        val p = app.prefs; val r = dp(p[P.drawerSearchRadius]).toFloat(); val bg = look.seen(look.drawer); val ink = Look.textOn(look.drawerSearch?.let { ColorUtils.compositeColors(it, ColorUtils.setAlphaComponent(bg, 255)) } ?: bg)
        id = R.id.sample_search; gravity = Gravity.CENTER_VERTICAL
        addView(android.widget.TextView(context).apply { text = context.str(R.string.search_apps); textSize = 15f; setTextColor(ink and 0x99FFFFFF.toInt()); gravity = Gravity.CENTER_VERTICAL or Gravity.START; textAlignment = TEXT_ALIGNMENT_VIEW_START; setPadding(dp(18), 0, dp(18), 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -1, 1f))
        symbols(mapOf("VOICE" to R.drawable.ic_mic, "ASSISTANT" to R.drawable.ic_assistant, "STORE" to R.drawable.ic_store).filterKeys { it in p[P.drawerSearchButtons] }, ink, 38)
        background = look.drawerSearch?.let { look.panel("DRAWER", it, r) } ?: Look.rounded(Look.tone(bg) and 0x14FFFFFF, r); if (p[P.drawerSearchOutline]) foreground = Look.rounded(android.graphics.Color.TRANSPARENT, r).apply { setStroke(dp(1), ColorUtils.setAlphaComponent(ink, 110)) }
        if (p[P.drawerSearchShadow]) elevation = context.dp(3).toFloat()
    }
}
