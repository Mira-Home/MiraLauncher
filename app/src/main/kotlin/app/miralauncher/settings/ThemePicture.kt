package app.miralauncher.settings

import android.content.Context
import android.graphics.*
import android.os.Build
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.miralauncher.icons.Studio
import app.miralauncher.App
import app.miralauncher.backup.Theme
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.icons.Glass
import app.miralauncher.icons.IconShapes
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.Icons
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Prefs
import app.miralauncher.model.Support
import app.miralauncher.ui.Look

/** A small home screen in the colours and shapes of a theme: search bar, icons, a folder and the dock. */
object ThemePicture {
    private val APPS = intArrayOf(0xFFE4572E.toInt(), 0xFF2E86AB.toInt(), 0xFFF2B134.toInt(), 0xFF4CB963.toInt(), 0xFF8E5BD0.toInt(), 0xFFFFFFFF.toInt(), 0xFF22577A.toInt())

    /** Two that have this in common look the same, for a theme and the settings that it leaves to the user. */
    fun sameness(c: Context, t: Theme, dark: Boolean? = null): Any {
        val app = App.of(c); val all = Themes(app); val n = all.isDark(t, dark); val h = t.half(n); val now = Prefs(c, all.then(t, n)); val uses = listOf(P.iconShape, P.folderIconShape, P.nightMode, P.glass, P.iconStyle, P.monochrome, P.iconTile, P.iconGlyph, P.iconManyTiles, P.searchBarColor, P.searchBarRadius, P.folderIconColor, P.drawerColor, P.dockColor, P.dockRadius, P.nightColor, P.nightTargets, P.nightBlack, P.blackExcept) + P.nightOwn.values + P.iconTiles
        return listOf(h.painted, h.wallpaper?.contentHashCode(), n) + uses.map { now[it] }
    }

    /** The wallpaper of this look at this size, if it has one. */
    fun paper(t: Theme, w: Int, h: Int): Bitmap? = t.painted?.let { Wallpapers.paint(it, w, h) } ?: t.wallpaper?.let { Wallpapers.fit(it, w, h) }
    /** Its main colour, as Android would tell it. */
    fun main(t: Theme): Int? = if (Build.VERSION.SDK_INT < 27) null else paper(t, 108, 192)?.let { android.app.WallpaperColors.fromBitmap(it).primaryColor.toArgb() }

    fun draw(c: Context, t: Theme, w: Int, h: Int, /** Without a wallpaper of its own, leaves the background open. */ clear: Boolean = false,
        /** Off if the user does not want the theme's wallpaper. */ hang: Boolean = true, /** Icons that the user has chosen, which come first. */ own: List<ByteArray> = emptyList(), restyle: Boolean = false, /** As it is in the dark, or by day. Null: as it would be now. */ dark: Boolean? = null, /** Without the wallpaper itself, for a picture that lies on it. */ bare: Boolean = false, /** Only one icon, as large as it can be seen on a small picture. */ one: Boolean = false): Bitmap {
        val app = App.of(c); val all = Themes(app); val night = all.isDark(t, dark); val now = Prefs(c, all.then(t, night))
        fun <T : Any> get(p: Pref<T>): T = now[p]
        fun shape(p: Pref<String>): String = get(p).let { if (it == "PACK" || it == "CUSTOM") "DEFAULT" else it }
        fun color(p: Pref<Int>, own: String) = if (!night) get(p) else if (get(P.nightBlack) && Look.blackens(own, ::get) && P.nightOwn.getValue(own).key !in get(P.blackExcept)) Color.BLACK else get(P.nightOwn.getValue(own)).takeIf { it != 0 } ?: Look.atNight(own, ::get)
        val glass = get(P.glass); val style = get(P.iconStyle)
        val tones = if (style == "NORMAL" && get(P.monochrome) && Support.themedIcons) app.icons.tones(night) else null
        val out = createBitmap(w, h); val v = Canvas(out); val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); val u = w / 100f
        val picture = if (hang) paper(t.half(night), w, h) else null
        if (bare) { } else if (picture != null) {
            val s = maxOf(w / picture.width.toFloat(), h / picture.height.toFloat()); val pw = picture.width * s; val ph = picture.height * s
            v.drawBitmap(picture, null, RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), paint)
        } else if (!clear) {
            paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF31456F.toInt(), 0xFF6B6FA8.toInt(), 0xFFC98B8B.toInt()), null, Shader.TileMode.CLAMP); v.drawPaint(paint); paint.shader = null
        }
        fun panel(r: RectF, color: Int, radius: Float) {
            paint.color = color; v.drawRoundRect(r, radius, radius, paint)
            if (glass && Color.alpha(color) > 0) Glass.Frame(FloatArray(4) { radius }, 17 * u / 54).draw(v, r)
        }
        val size = (17 * u).toInt().coerceAtLeast(8)
        val chosen = own.mapNotNull { app.icons.unstyled(it, shape(P.iconShape)) }
        fun icon(i: Int, x: Float, y: Float, s: Int = size, theirs: Bitmap? = null) {
            val b = createBitmap(s, s); val m = s * Icons.MARGIN; val path = IconShapes.path(shape(P.iconShape), s - 2 * m).apply { offset(m, m) }
            val tile = APPS[i % APPS.size]
            Canvas(b).run {
                if (theirs != null) { drawBitmap(theirs, null, RectF(0f, 0f, s.toFloat(), s.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)); return@run }
                val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = tile; drawPath(path, p)
                p.color = if (tile == Color.WHITE) 0xFFE4572E.toInt() else Color.WHITE; val f = s / 100f
                when (i % 3) { 0 -> drawCircle(50 * f, 50 * f, 19 * f, p); 1 -> drawRoundRect(31 * f, 34 * f, 69 * f, 66 * f, 8 * f, 8 * f, p); else -> drawPath(Path().apply { moveTo(40 * f, 30 * f); lineTo(70 * f, 50 * f); lineTo(40 * f, 70 * f); close() }, p) }
            }
            val done = if (theirs != null && !restyle) b else when (style) { "LIQUID", "GLASS", "GLASS_COLOR" -> IconStyle.glass(b, null, null, path, style); Icons.STUDIO -> IconStyle.studio(b, null, null, path, Studio.design { now[it] }, picture)
                "GLYPH" -> IconStyle.flat(b, { get(it) }, get(P.iconManyTiles)).let { (t, i) -> IconStyle.glyph(b, null, null, path, t, i, Icons.SHADED, flat = true) }
                else -> tones?.let { (t, i) -> IconStyle.glyph(b, null, null, path, t, i, Icons.SHADED) } ?: b }
            v.drawBitmap(done, x, y, null)
        }
        if (one) { val s = (50 * u).toInt().coerceAtLeast(8); icon(0, (w - s) / 2f, (h - s) / 2f, s); return out }
        val gap = (w - 4 * size - 12 * u) / 3
        fun x(i: Int) = 6 * u + i * (size + gap)
        val bar = color(P.searchBarColor, "SEARCH_BAR")
        panel(RectF(6 * u, h * .1f, w - 6 * u, h * .1f + 13 * u), bar, minOf(6.5f, get(P.searchBarRadius) / 4f) * u)
        paint.color = ColorUtils.setAlphaComponent(Look.textOn(bar), 150); v.drawRoundRect(12 * u, h * .1f + 5 * u, 38 * u, h * .1f + 8 * u, 2 * u, 2 * u, paint)
        val y = h * .36f
        for (i in 0..2) icon(i, x(i), y, theirs = chosen.getOrNull(i))
        // A folder.
        val m = size * Icons.MARGIN
        if (shape(P.folderIconShape) != "NONE") {
            val path = IconShapes.path(shape(P.folderIconShape), size - 2 * m).apply { offset(x(3) + m, y + m) }
            paint.color = color(P.folderIconColor, "FOLDER_ICON"); v.drawPath(path, paint); if (glass) Glass.edge(v, path, RectF(x(3), y, x(3) + size, y + size), size.toFloat())
        }
        val small = size * 3 / 10
        for (i in 0..3) icon(i + 3, x(3) + size * (if (i % 2 == 0) .19f else .51f), y + size * (if (i < 2) .19f else .51f), small.coerceAtLeast(4))
        // The drawer peeks out where the page would be empty, so that its colour can be seen.
        val drawer = color(P.drawerColor, "DRAWER")
        panel(RectF(6 * u, h * .55f, w - 6 * u, h * .75f), drawer, 5 * u)
        paint.color = ColorUtils.setAlphaComponent(Look.textOn(drawer), 190); for (i in 0..1) v.drawRoundRect(12 * u, h * (.6f + .06f * i), (70 - 22 * i) * u, h * (.6f + .06f * i) + 3 * u, 2 * u, 2 * u, paint)
        panel(RectF(3 * u, h * .82f, w - 3 * u, h * .82f + size + 6 * u), color(P.dockColor, "DOCK"), get(P.dockRadius) / 4f * u)
        for (i in 0..3) icon(i + 3, x(i), h * .82f + 3 * u)
        return out
    }
}
