package app.miralauncher.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Looks
import app.miralauncher.icons.Studio
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Prefs
import app.miralauncher.model.Shapes
import app.miralauncher.ui.dp

/** Colours that go together, all made from one. [second] and [third]: how far the others are from it on the circle of hues. */
enum class Palette(@StringRes val title: Int, private val second: Float, private val third: Float, private val strong: Float = 1f, private val dark: Boolean = false) {
    SHADES(R.string.palette_shades, 0f, 0f), NEIGHBORS(R.string.palette_neighbors, 32f, -32f), CONTRAST(R.string.palette_contrast, 180f, 180f), THREE(R.string.palette_three, 120f, 240f), SOFT(R.string.palette_soft, 24f, 200f, .45f), DEEP(R.string.palette_deep, 30f, 190f, 1f, true);

    private fun hsl(h: Float, s: Float, l: Float) = ColorUtils.HSLToColor(floatArrayOf(((h % 360) + 360) % 360, s.coerceIn(0f, 1f), l))
    /** The main colour, the two others, the ground and the words on it. */
    fun colors(from: Int): IntArray {
        val o = FloatArray(3).also { ColorUtils.colorToHSL(from or Color.BLACK, it) }; val h = o[0]; val s = (if (o[1] < .08f) o[1] else o[1].coerceIn(.35f, .85f)) * strong
        return intArrayOf(hsl(h, s, if (dark) .62f else .5f), hsl(h + second, s, if (dark) .62f else .55f), hsl(h + third, s, if (dark) .62f else .5f), hsl(h, s * .95f, if (dark) .13f else .91f), hsl(h, s * .7f, if (dark) .92f else .15f))
    }
    /** What each setting becomes. How see-through something is stays as it was, and so does the dock if it cannot be seen. */
    fun of(from: Int, get: (Pref<Int>) -> Int): Map<Pref<*>, Any> {
        val (main, two, three, paper, ink) = colors(from).toList(); val o = FloatArray(3).also { ColorUtils.colorToHSL(main, it) }; val q = FloatArray(3).also { ColorUtils.colorToHSL(two, it) }; val s = o[1]
        val card = hsl(o[0], s * .9f, if (dark) .2f else .97f); val out = LinkedHashMap<Pref<*>, Any>(); fun set(p: Pref<Int>, c: Int) { out[p] = ColorUtils.setAlphaComponent(c, Color.alpha(get(p))) }
        set(P.drawerColor, paper); set(P.drawerCardColor, card); set(P.searchColor, paper); set(P.popupColor, card); set(P.searchBarColor, card); set(P.dockColor, hsl(o[0], s * .9f, if (dark) .18f else .82f)); set(P.folderBackground, hsl(q[0], q[1] * .9f, if (dark) .18f else .87f)); set(P.folderIconColor, hsl(q[0], q[1], if (dark) .36f else .74f))
        set(P.nightColor, hsl(o[0], s * .45f, .1f)); set(P.searchNightColor, hsl(o[0], s * .45f, .12f)); for (n in P.nightOwn.values) out[n] = 0
        for (c in listOf(P.drawerCell, P.folderCell)) out[c.labelColor] = ink
        out[P.badgeColor] = if (this == SHADES) hsl(o[0], s, .42f) else hsl(FloatArray(3).also { ColorUtils.colorToHSL(three, it) }[0], (s * 1.2f).coerceAtMost(.85f), .45f)
        out[P.iconTile] = hsl(q[0], q[1] * .8f, if (dark) .22f else .86f); out[P.iconGlyph] = hsl(o[0], s, if (dark) .84f else .27f)
        P.iconTiles.forEachIndexed { i, p -> val at = i / 5f; val h = when (this) { SHADES -> o[0]; NEIGHBORS, SOFT -> o[0] - 40 + 80 * at; else -> if (i % 2 == 0) o[0] else q[0] }; out[p] = hsl(h, s * .85f, if (dark) .2f + .16f * at else .88f - .2f * at) }
        out[P.oneColor] = 0; out[P.drawerSearchColor] = 0; out[P.wallpaperColors] = false; out[P.wallpaperExcept] = emptySet<String>()
        return out
    }
    fun on(p: Prefs, from: Int) = of(from) { p[it] }.all { (x, v) -> p[x] == v }
    fun put(p: Prefs, from: Int) { p.putAll(of(from) { p[it] }.mapKeys { it.key.key }, clearFirst = false) }

    /** Its colours, next to each other. */
    class Swatch(c: Context, private val colors: IntArray) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG); init { minimumWidth = dp(76); minimumHeight = dp(64) }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = dp(10).toFloat(); paint.color = colors[3]; c.drawRoundRect(RectF(0f, 0f, w, h), r, r, paint)
            for (i in 0..2) { paint.color = colors[i]; c.drawCircle(w * (.22f + .28f * i), h * .4f, w * .115f, paint) }
            paint.color = colors[4]; c.drawRoundRect(RectF(w * .12f, h * .72f, w * .62f, h * .8f), h * .04f, h * .04f, paint)
        }
    }

    companion object {
        /** The panels that have round corners. */
        /** What has round corners, and how round each can be at most: a bar is a half circle at its ends long before a window is. */
        val CORNERS = mapOf(P.folderRadius to 48, P.dockRadius to 48, P.popupRadius to 32, P.searchRadius to 40, P.searchBarRadius to 28, P.drawerSearchRadius to 28)
        fun corners(p: Prefs, r: Int) { p.putAll(CORNERS.entries.associate { (x, most) -> x.key to minOf(r, most) }, clearFirst = false) }

        /** A new look of things that go together. What is no matter of taste stays: the wallpaper, the icon pack, sizes, dark mode, and what is shown at all. [wall]: the main colour of the wallpaper, which it goes with half of the time. */
        fun surprise(p: Prefs, wall: Int?, r: kotlin.random.Random = kotlin.random.Random) {
            val from = if (wall != null && r.nextInt(2) == 0) wall else ColorUtils.HSLToColor(floatArrayOf(r.nextFloat() * 360, .4f + r.nextFloat() * .4f, .5f))
            val glass = r.nextInt(3) == 0; val dock = r.nextBoolean(); val out = HashMap<String, Any>(); fun <T : Any> set(x: Pref<T>, v: T) { out[x.key] = v }
            val clear = mapOf(P.drawerColor to if (glass) 0xD8 else 0xF8, P.folderBackground to if (glass) 0xA0 else 0xF8, P.popupColor to if (glass) 0xB0 else 0xFF, P.searchBarColor to if (glass) 0x90 else 0xF2, P.dockColor to if (!dock) 0 else if (glass) 0x70 else 0xE6, P.folderIconColor to if (glass) 0x90 else 0xE0)
            val palette = entries.random(r); for ((x, v) in palette.of(from) { x -> clear[x]?.shl(24) ?: 0xFF000000.toInt() }) out[x.key] = v
            set(P.glass, glass); val corner = listOf(6, 14, 20, 28, 36).random(r); for ((x, most) in CORNERS) set(x, minOf(corner, most))
            val shape = SHAPES.random(r); set(P.iconShape, shape); set(P.folderIconShape, if (r.nextInt(3) == 0) "CIRCLE" else shape); set(P.folderPreview, listOf("GRID", "GRID", "GRID_9", "STACK", "FAN", "RADIAL_5").random(r))
            set(P.indicator, listOf("DOTS", "CIRCLE", "LINE").random(r)); val font = listOf("sans-serif-condensed", "sans-serif", "sans-serif-light", "sans-serif-medium").random(r); for (c in listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell)) set(c.labelFont, font)
            val kind = r.nextInt(4); set(P.monochrome, false); set(P.iconStyle, when (kind) { 0 -> "NORMAL"; 1 -> "GLYPH"; else -> Icons.STUDIO }); set(P.iconManyTiles, kind == 1 && r.nextBoolean())
            if (kind > 1) for ((x, v) in Looks.mix(r, bare = false, hue = FloatArray(3).also { ColorUtils.colorToHSL(palette.colors(from)[r.nextInt(2)], it) }[0])) out[x.key] = v
            p.putAll(out, clearFirst = false)
        }
        /** Those that suit any icon. */
        val SHAPES = listOf("CIRCLE", "SQUIRCLE", "SQUIRCLE", "ROUNDED", "SQUARE", "TEARDROP", "CYLINDER", "HEXAGON", "OCTAGON", "FLOWER", "PEBBLE", "VESSEL").filter { it in Shapes.names }
    }
}
