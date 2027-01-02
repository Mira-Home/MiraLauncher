package app.miralauncher.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.Pane
import app.miralauncher.icons.Through
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Prefs
import java.util.Calendar
import kotlin.math.roundToInt

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).roundToInt()
fun View.dp(v: Number): Int = context.dp(v)

/** Languages such as Arabic and Hebrew run from right to left, and so do pages and grids. */
val View.rtl: Boolean get() = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

/** Resolved label and icon settings for one surface. */
class CellStyle(context: Context, p: Prefs, c: P.Cell, private val onBackground: Int? = null, /** For one that stands out from the rest, and always has its name. */ big: Boolean = false, /** Whether the background is the one the user set, not one for the night or from the wallpaper. */ asSet: Boolean = false,
                /** The colour behind it if that is the wallpaper, of which no more is known than its main colour. Null if not even that is. */ paper: Int? = null, /** Whether it has its name even if the others do not. */ named: Boolean = false) {
    val iconSize = context.dp((if (big) 60 else 48) * p[if (p[c.matchDesktop]) P.desktopCell.iconScale else c.iconScale] / 100f)
    val label = big || named || p[c.label]
    /** How fast things move, in percent. 0 is not at all. */
    val speed = p[P.animSpeed]
    val textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, p[c.labelSize] * if (big) 1.4f else 1f, context.resources.displayMetrics)
    val shadow = p[c.labelShadow]
    val singleLine = p[c.singleLine]
    val font: Typeface = if (big) Typeface.DEFAULT else Fonts.of(context, p[c.labelFont])
    /**
     * On a night-mode surface the chosen colour may be unreadable; then black or white is used instead.
     * Who chose both colours gets them, unless the names would as good as vanish, as they can after an import.
     * As long as nobody has chosen one for the names, they get what reads best.
     */
    val color = p[c.labelColor].let { chosen ->
        val bg = ColorUtils.setAlphaComponent(onBackground ?: return@let if (paper == null) chosen else Look.readable(chosen, paper, shadow), 255); val other = Look.textOn(bg)
        fun reads(ink: Int) = ColorUtils.calculateContrast(ColorUtils.setAlphaComponent(ink, 255), bg)
        val needs = if (!p.has(c.labelColor)) reads(other) else if (asSet) 1.3 else 3.0
        if (reads(chosen) < needs) other else chosen
    }

    /** Whether Mira has chosen the colour because the user's cannot be read on this wallpaper. That may be light in one place and dark in another, so names have a glow then. */
    val glow = onBackground == null && color != p[c.labelColor]

    /** What makes clear glass dark enough for white on it. */
    val shade = Look.shade(onBackground ?: paper ?: Color.BLACK)

    /** A folder icon's background, nudged if it would otherwise vanish into the surface behind it. */
    fun folderColor(chosen: Int): Int {
        val bg = ColorUtils.setAlphaComponent(onBackground ?: return chosen, 255)
        val seen = ColorUtils.compositeColors(chosen, bg)
        return if (ColorUtils.calculateContrast(seen, bg) >= 1.15) chosen else ColorUtils.blendARGB(seen, Look.textOn(bg), .1f)
    }
}

/** Colours after night mode has been applied. [dark]: as if it were on now, or were not. [wall]: the main colour of another wallpaper than the present one. */
class Look(private val c: Context, private val p: Prefs, dark: Boolean? = null, private val wall: Int? = null) {
    val night: Boolean = dark ?: isNight(p)

    /** The colour that surfaces are to take on, if there is one: the wallpaper's main one, or one that the user has chosen. */
    private val tint: Int? = if (p[P.oneColor] != 0) p[P.oneColor] or Color.BLACK else if (p[P.wallpaperColors]) wall ?: Wall.instead ?: wallpaperTint(c) else null

    /** The setting that a surface has its colour from now: the one for the day, or the one for the night. */
    fun source(name: String): Pref<Int> = DAY.getValue(name).let { day ->
        // These two have always kept their colour at night, unless one is set for it.
        if (!night || (if (name in STEADY) p[atNight(name)] == 0 else target(name) !in p[P.nightTargets])) day else atNight(name)
    }

    /** What its colours come from, apart from the settings. */
    val sign get() = listOf(night, tint, paper)

    private val black = night && p[P.nightBlack]
    /** Whether it could be black, as dark mode is, if no colour were chosen for it. A search bar that is only an outline or only words stays that. */
    fun couldBeBlack(name: String) = black && blackens(name) { p[it] } && (name != "SEARCH_BAR" || Color.alpha(set(name)) > 0)
    fun isBlack(name: String) = couldBeBlack(name) && atNight(name).key !in p[P.blackExcept]

    /** Whether the wallpaper has a colour for it. Not every phone tells one. */
    fun couldFollow(name: String) = tint != null && canFollow(name)

    /** Whether it has the wallpaper's colour, of whatever setting it would be. */
    fun follows(name: String): Boolean = if (isBlack(name)) false else if (name == "DRAWER_CARD" && plain) follows("DRAWER") else couldFollow(name) && source(name).let { if (it in P.nightOwn.values && p[it] == 0) P.nightColor else it }.key !in p[P.wallpaperExcept]

    /** What its setting says, before the wallpaper has a say. A setting for the night may have none. */
    fun set(name: String): Int = p[source(name)].let { if (it == 0 && source(name) in P.nightOwn.values) atNight(name) { x -> p[x] } else it }

    /** The glass that a part is made of, one of [P.PANES], or null if it is none. */
    fun pane(name: String): Pane? = panes.getOrPut(name) { listOf(glassOf(p, name)) }[0]
    private val panes = HashMap<String, List<Pane?>>()
    /** In glass, a part has the colour of that. What has none of its own is not there, unless it was made glass by itself. */
    private fun glazed(name: String, color: Int) = pane(name).let { g -> if (g == null || black && color == Color.BLACK || Color.alpha(color) == 0 && p[P.glassOf.getValue(name).kind] == "SAME") color else g.tint(color) }

    private fun surface(name: String) = ground(name).let { if (name in P.PANES) glazed(name, it) else it }
    private fun ground(name: String): Int {
        if (isBlack(name)) return Color.BLACK
        val base = set(name); if (tint == null || !follows(name)) return base
        val dark = textOn(base) == Color.WHITE
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(tint, if (dark) 0xFF0E0F12.toInt() else Color.WHITE, if (dark) .8f else .84f), Color.alpha(base))
    }

    /** Whether anything is made of glass. */
    val glass = P.PANES.any { glassOf(p, it) != null }
    val drawer = surface("DRAWER")
    /** Whether cards have no colour of their own at night. Then they are a little lighter than what they lie on, whatever that is. */
    private val plain get() = source("DRAWER_CARD") in P.nightOwn.values && p[source("DRAWER_CARD")] == 0
    val drawerCard = if (plain && !isBlack("DRAWER_CARD")) ColorUtils.blendARGB(ColorUtils.setAlphaComponent(drawer, Color.alpha(p[atNight("DRAWER")].takeIf { it != 0 } ?: p[P.drawerCardColor])), Color.WHITE, .08f) else surface("DRAWER_CARD")
    val folder = surface("FOLDER")
    /** Themes choose the folders' colour so that names on it can be read. Where that is as good as nothing, the menus' takes its place. */
    val card = glazed("CARD", p[P.cardColor].takeIf { it != 0 } ?: ground("FOLDER").takeIf { Color.alpha(it) > 40 } ?: ground("POPUP"))
    val popup = surface("POPUP")
    /** Mira's own page beside the home screen. */
    val feed = p[if (night && "DRAWER" in p[P.nightTargets]) P.feedColorDark else P.feedColor].takeIf { it != 0 && !isBlack("DRAWER") } ?: drawer
    val searchBar = surface("SEARCH_BAR")
    val dock = glazed("DOCK", set("DOCK"))
    val folderIcon = glazed("FOLDER_ICON", set("FOLDER_ICON"))
    val drawerSearch = if (isBlack("DRAWER_SEARCH")) Color.BLACK else p[source("DRAWER_SEARCH")].takeIf { it != 0 }
    val search = surface("SEARCH")

    /** What it looks like now. */
    fun of(name: String): Int = when (name) {
        "DRAWER" -> drawer; "DRAWER_CARD" -> drawerCard; "DRAWER_SEARCH" -> drawerSearch ?: field(drawer); "FOLDER" -> folder; "POPUP" -> popup
        "SEARCH_BAR" -> searchBar; "SEARCH" -> search; "DOCK" -> dock; "NIGHT" -> surface(name); else -> folderIcon
    }

    /** Black on black is told apart by a thin line around it. */
    private fun lined(d: GradientDrawable, color: Int) = d.apply { if (black && color == Color.BLACK) setStroke(c.dp(1), LINE) }
    /** Something that is set off from the [ground] it is on: by a [shade], or by a line where that is black. */
    fun patch(ground: Int, shade: Int, radius: Float) = if (black && ground == Color.BLACK) lined(rounded(ground, radius), ground) else rounded(shade, radius)
    /** Glass has a sheen, which black has not. */
    fun glassy(color: Int, name: String = "FOLDER") = pane(name) != null && Color.alpha(color) > 0 && !(black && color == Color.BLACK)
    /**
     * What colour a thick piece of glass has that is meant to be of [color], such as a menu, with that [behind] it as [seen] takes it. Light glass has
     * dark words on it. In front of something dark it would have to be so much brighter than that that nothing of glass is left of it. So it is dark
     * there, and can stay as clear as the rest. Glass that is meant to be dark never becomes light: that would
     * dazzle at night. A colour that is as good as opaque stays what it is, unless told that it is [clear].
     */
    fun thick(color: Int, behind: Int? = null, name: String = "FOLDER", clear: Boolean = glassy(color, name) && Color.alpha(color) < 0xF0): Int {
        if (!clear || textOn(color) == Color.WHITE) return color
        val there = behind ?: wall ?: Wall.main(c) ?: return color
        return if (ColorUtils.calculateLuminance(there or Color.BLACK) > DUSK) color else ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color or Color.BLACK, 0xFF0E0F12.toInt(), .88f), Color.alpha(color))
    }
    /** Folders that are as black as their window would not be seen on a black wallpaper. */
    val folderLine = p[P.folderIconOutline] || p[P.folderMatch] && isBlack("FOLDER")

    /** What the icon of a folder looks like, on what the names of [s] lie on. */
    fun folder(p: Prefs, s: CellStyle, preview: String = p[P.folderPreview], shape: String = p.shape(P.folderIconShape)) =
        FolderLook(preview, shape, s.folderColor(if (p[P.folderMatch]) folder else folderIcon), folderLine, pane("FOLDER_ICON"), p[P.folderIconLine] / 100f, p[P.folderInside], p[P.folderIconLineColor].takeIf { it != 0 } ?: FolderLook.OUTLINE)

    /** A card in the app drawer, for one app or for all of them. */
    fun card(c: Context) = lined(rounded(drawerCard, c.dp(12).toFloat()), drawerCard)

    /** The background of a panel, with these corners as [GradientDrawable.setCornerRadii] takes them. [through] and [thin] are for glass: see [IconStyle.Panel]. */
    fun panel(name: String, color: Int, radii: FloatArray, through: Through? = null, thin: Float = 1f): Drawable =
        bordered(name, color, radii, if (!glassy(color, name)) lined(GradientDrawable().apply { setColor(color); cornerRadii = radii }, color) else IconStyle.Panel(color, radii, c.dp(54).toFloat(), through = through, thin = thin, shine = pane(name)!!.shine))
    fun panel(name: String, color: Int, radius: Float, through: Through? = null, thin: Float = 1f) = panel(name, color, FloatArray(8) { radius }, through, thin)

    /** The line around a part, as wide as it is and in its colour, or null if it has none. */
    fun border(name: String, color: Int): Pair<Int, Int>? = P.borders[name]?.takeIf { p[it.width] > 0 }?.let { b -> c.dp(p[b.width]) to (p[b.color].takeIf { it != 0 } ?: ColorUtils.setAlphaComponent(textOn(seen(color)), 110)) }
    /** [d], which has this [color] and these corners, with the line around it that the part has. */
    fun bordered(name: String, color: Int, radii: FloatArray, d: Drawable): Drawable {
        val (w, line) = border(name, color) ?: return d
        return android.graphics.drawable.LayerDrawable(arrayOf(d, GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadii = radii; setStroke(w, line) }))
    }

    /** The dock's background. One that stands at the side has its corners turned along with it. */
    fun dockPanel(at: DockSide = DockSide.BOTTOM, through: Through? = null): Drawable {
        val r = c.dp(p[P.dockRadius]).toFloat(); val on = p[P.dockCorners]
        val upright = listOf("TOP_LEFT", "TOP_RIGHT", "BOTTOM_RIGHT", "BOTTOM_LEFT"); val by = when (at) { DockSide.BOTTOM -> 0; DockSide.RIGHT -> 1; DockSide.LEFT -> 3 }
        return panel("DOCK", dock, upright.indices.map { upright[(it + by) % 4] }.flatMap { k -> List(2) { if (k in on) r else 0f } }.toFloatArray(), through)
    }

    /** This colour as it is seen. If what lies [behind] it shows through, that counts too: unless told otherwise, the main colour of the wallpaper. */
    fun seen(color: Int, behind: Int? = null): Int = if (!seeThrough(color)) color else ColorUtils.compositeColors(color, ColorUtils.setAlphaComponent(behind ?: wall ?: Wall.main(c) ?: 0xFF3A4668.toInt(), 255))
    /** What is written in all the colours that may be see-through. */
    fun inks(c: Context) = listOf(drawer, thick(folder), thick(popup, name = "POPUP"), search, searchBar).map { textOn(seen(it)) } + drawerCell(c).color + folderCell(c).color + dock(c).color + desktop(c).color + dots

    /** The main colour of the wallpaper, if that is known. */
    private val paper get() = wall ?: Wall.main(c)
    fun desktop(c: Context) = CellStyle(c, p, P.desktopCell, paper = paper)
    fun dock(c: Context) = CellStyle(c, p, P.dockCell, if (seeThrough(dock)) null else dock, asSet = dock == p[P.dockColor], paper = paper?.let { seen(dock) })
    /** The dots that tell the pages. */
    val dots get() = p[P.indicatorColor].let { ink -> paper?.let { readable(ink, it, true) } ?: ink }
    fun drawerCell(c: Context, onCard: Boolean = p[P.drawerCards]) = CellStyle(c, p, P.drawerCell, seen(drawer).let { if (onCard) seen(drawerCard, it) else it }, asSet = if (onCard) drawerCard == p[P.drawerCardColor] else drawer == p[P.drawerColor] && !p[P.drawerCards])
    fun folderCell(c: Context, behind: Int? = null) = thick(folder, behind).let { CellStyle(c, p, P.folderCell, seen(it, behind), asSet = it == p[P.folderBackground]) }

    /** Animation length scaled by the user's speed setting. 0 % means no animation. */
    fun ms(base: Int, speed: Int = p[P.animSpeed]): Long = if (speed <= 0) 0 else (base * 100L / speed)

    companion object {
        /** The glass that a part, one of [P.PANES], is made of as [p] has it. */
        fun glassOf(p: Prefs, name: String): Pane? {
            val own = P.glassOf.getValue(name); val all = P.glassAll; val kind = p[own.kind].let { if (it != "SAME") it else if (p[P.glass]) p[all.kind] else "NONE" }; if (kind == "NONE") return null
            fun at(x: (P.GlassOf) -> Pref<Int>) = p[x(own)].let { if (it >= 0) it else p[x(all)] }
            return Pane(kind, at { it.clear }.takeIf { it >= 0 }?.div(100f), at { it.blur } / 50f, at { it.bend } / 50f, at { it.shine } / 50f)
        }
        /** Whether dark mode is on. */
        fun isNight(p: Prefs) = when (p[P.nightMode]) {
            "ALWAYS" -> true
            "SYSTEM" -> systemNight()
            "SUN" -> Sun.isDown()
            "TIME" -> Calendar.getInstance().run { get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) }.let { now ->
                val s = p[P.nightStart]; val e = p[P.nightEnd]
                if (s <= e) now in s until e else now >= s || now < e
            }
            else -> false
        }
        /** Each surface that dark mode can change, with its setting for the day and the one for the night. */
        val pairs: List<Pair<Pref<Int>, Pref<Int>>> get() = (P.nightOwn.keys + "SEARCH").map { DAY.getValue(it) to atNight(it) }

        private val DAY = mapOf("DOCK" to P.dockColor, "SEARCH_BAR" to P.searchBarColor, "DRAWER" to P.drawerColor, "DRAWER_CARD" to P.drawerCardColor, "DRAWER_SEARCH" to P.drawerSearchColor, "FOLDER_ICON" to P.folderIconColor, "FOLDER" to P.folderBackground, "POPUP" to P.popupColor, "SEARCH" to P.searchColor, "NIGHT" to P.nightColor)
        private val STEADY = setOf("DOCK", "FOLDER_ICON")
        private const val LINE = 0x40FFFFFF
        /** Up to this, white words need less of a change to what is behind glass than dark ones do. */
        private const val DUSK = .25
        /** What dark mode has to apply to for this to be dark. */
        private fun target(name: String) = if (name.startsWith("DRAWER")) "DRAWER" else name
        /** Whether dark mode makes this black. */
        fun blackens(name: String, get: (Pref<Set<String>>) -> Set<String>) = name !in STEADY && (name == "NIGHT" || target(name) in get(P.nightTargets))

        /** Whether the wallpaper may give it a colour. */
        fun canFollow(name: String) = name !in STEADY && name != "DRAWER_SEARCH"
        /** The setting for the night. "NIGHT" is the one for all that have none. */
        fun atNight(name: String): Pref<Int> = if (name == "NIGHT") P.nightColor else if (name == "SEARCH") P.searchNightColor else P.nightOwn.getValue(name)
        /** What a surface has at night if no colour is set for it alone. The dock and folder icons keep their own. */
        fun atNight(target: String, get: (Pref<Int>) -> Int): Int = when (target) {
            "DRAWER_SEARCH" -> field(get(P.nightOwn.getValue("DRAWER")).takeIf { it != 0 } ?: atNight("DRAWER", get))
            "DRAWER_CARD" -> (get(P.nightOwn.getValue("DRAWER")).takeIf { it != 0 } ?: ColorUtils.setAlphaComponent(get(P.nightColor), Color.alpha(get(P.drawerCardColor)))).let { ColorUtils.blendARGB(it, Color.WHITE, .08f) }
            "DOCK", "FOLDER_ICON" -> get(DAY.getValue(target))
            else -> ColorUtils.setAlphaComponent(get(P.nightColor), Color.alpha(get(DAY.getValue(target))))
        }
        /** A search field without a colour of its own, as it looks on this ground. */
        fun field(ground: Int) = ColorUtils.compositeColors(tone(ground) and 0x14FFFFFF, ColorUtils.setAlphaComponent(ground, 255))

        /** Not from the screen that asks: the settings may be dark or light by themselves. */
        fun systemNight() = android.content.res.Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        fun seeThrough(color: Int) = Color.alpha(color) <= 170

        fun wallpaperTint(c: Context): Int? = when {
            android.os.Build.VERSION.SDK_INT >= 31 -> c.getColor(android.R.color.system_accent1_500)
            android.os.Build.VERSION.SDK_INT >= 27 -> android.app.WallpaperManager.getInstance(c).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
            else -> null
        }

        /** What to lay over [ground] for white to be seen there. Nothing if it is anyway. */
        fun shade(ground: Int): Int {
            fun reads(c: Int) = ColorUtils.calculateContrast(Color.WHITE, c or Color.BLACK)
            if (reads(ground) >= 2.2) return Color.TRANSPARENT
            val dark = ColorUtils.blendARGB(tone(ground), 0xFF1A1E28.toInt(), .5f) // With a hint of the same hue, as if that shone through.
            return (1..42).map { ColorUtils.setAlphaComponent(dark, it * 6) }.firstOrNull { reads(ColorUtils.compositeColors(it, ground or Color.BLACK)) >= 2.9 } ?: ColorUtils.setAlphaComponent(dark, 252)
        }

        fun textOn(bg: Int): Int = if (ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(bg, 255)) > .35) 0xFF202124.toInt() else Color.WHITE

        /**
         * [ink], or black or white if that cannot be read on a wallpaper of the colour [paper]. Themes and people choose colours for one wallpaper and then
         * have another. As that is not everywhere the same, and may be paler just where the dots are, only what would as good as vanish is changed. Light words that have a [shadow] stand out by that.
         */
        fun readable(ink: Int, paper: Int, shadow: Boolean): Int {
            fun reads(x: Int) = ColorUtils.calculateContrast(ColorUtils.setAlphaComponent(x, 255), ColorUtils.setAlphaComponent(paper, 255))
            val other = textOn(paper)
            return if (reads(ink) < (if (shadow && textOn(ink) != Color.WHITE) 1.8 else 2.0) && reads(other) > reads(ink) + .5) other else ink
        }


        /** What to darken a pale ground with, or to lighten a dark one: near black or white if it is grey, or else of its hue, as plain grey on a coloured ground looks dull. */
        fun tone(ground: Int): Int {
            val hsl = FloatArray(3); ColorUtils.colorToHSL(ground or Color.BLACK, hsl); val dark = textOn(ground) == Color.WHITE
            // How much colour there is in it. The saturation alone is as high for a white that is hardly tinted.
            val much = (maxOf(Color.red(ground), Color.green(ground), Color.blue(ground)) - minOf(Color.red(ground), Color.green(ground), Color.blue(ground))) / 255f
            val k = (much * 10).coerceAtMost(1f)
            return if (much < .02f) textOn(ground) else ColorUtils.HSLToColor(floatArrayOf(hsl[0], .9f * k, if (dark) .9f - .2f * k else .17f + .22f * k))
        }

        fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
        fun pressable(color: Int, radius: Float) =
            RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(textOn(color), 40)), rounded(color, radius), rounded(Color.WHITE, radius))
    }
}

/** A name below a symbol. If the user's text size is so large that a word would not fit, the text gets smaller rather than being cut or broken within the word.
 * Japanese and Chinese have no spaces between words. A name in them is kept on one line, unless it is said to [wrap]. */
@android.annotation.SuppressLint("ViewConstructor", "AppCompatCustomView")
class NameText(c: Context, private val sp: Float, private val wrap: Boolean = false) : android.widget.TextView(c) {
    init { textSize = sp; gravity = android.view.Gravity.CENTER }
    /** Its longest word, or all of it on a single line, at full size. A little to spare, as widths do not grow evenly with the size. */
    private fun widest(): Float {
        val p = android.text.TextPaint(paint).apply { textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics) }
        val all = text.toString(); val words = if (maxLines == 1) listOf(all) else all.split(' ').flatMap(::words)
        // Without spaces between them, words also have to share the lines there are.
        val share = if (maxLines > 1 && ' ' !in all && words.size > 1) p.measureText(all) * 1.2f / maxLines else 0f
        return maxOf(words.maxOf { p.measureText(it) }, share) * 1.05f + 1
    }
    private fun words(s: String): List<String> {
        if (!wrap || s.none { Character.isIdeographic(it.code) || it in '\u3040'..'\u30ff' }) return listOf(s)
        val b = java.text.BreakIterator.getWordInstance().apply { setText(s) }
        return generateSequence(b.first()) { b.next().takeIf { n -> n != java.text.BreakIterator.DONE } }.zipWithNext().map { (from, to) -> s.substring(from, to) }.toList()
    }
    /** How wide it has to be to keep its full size. */
    fun need() = kotlin.math.ceil(widest()).toInt() + paddingLeft + paddingRight
    override fun onMeasure(w: Int, h: Int) {
        if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
            val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight; val full = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
            val widest = widest()
            val fits = if (widest > room && room > 0) maxOf(full * room / widest, dp(8).toFloat()) else full
            if (fits != textSize) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, fits)
        }
        super.onMeasure(w, h)
    }
}

/**
 * How far the navigation buttons stick out above the room that Android says they take. Over a home app, the taskbar of large screens
 * (since Android 12L) lifts them by 36 dp to be level with the dock of Android's own launcher, but still reports the lower place.
 * It is told by its height of 56 dp: the plain bar has 48. Without buttons nothing at the bottom can be tapped, so nothing is in the way.
 */
fun Context.raisedButtons(i: androidx.core.view.WindowInsetsCompat): Int {
    val bar = i.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom; val taps = i.getInsets(androidx.core.view.WindowInsetsCompat.Type.tappableElement()).bottom
    return if (android.os.Build.VERSION.SDK_INT >= 32 && resources.configuration.smallestScreenWidthDp >= 600 && taps > 0 && bar >= dp(56)) dp(36) else 0
}
