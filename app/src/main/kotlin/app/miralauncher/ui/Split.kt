package app.miralauncher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.view.View
import androidx.core.graphics.ColorUtils
import app.miralauncher.icons.Textures
import app.miralauncher.model.P
import app.miralauncher.model.Prefs

/**
 * Where a folder that opens between two halves of the screen comes apart: along [cut], next to the row that the folder is in. An arrow points from
 * there to its icon in the middle of [tip]. The icon is above the cut, or else, as in the dock, [below] it.
 */
internal class Rift(val cut: Int, val tip: Float?, val below: Boolean) {
    /** How far the upper half moves up and the lower one down, for a folder that is [tall] and has the room from [top] to [bottom]. */
    fun apart(tall: Int, top: Int, bottom: Int): Pair<Float, Float> {
        // What is below goes first, so that the row with the icon stays where it is as long as there is room.
        val up = (if (below) tall else cut + tall - bottom).coerceIn(0, maxOf(0, minOf(tall, cut - top)))
        return up.toFloat() to (tall - up).toFloat()
    }

    companion object {
        /** For an icon at [at], or a folder that is opened from nowhere in particular if that is null. [near]: how close to an icon the cut may be. */
        fun of(at: Rect?, top: Int, bottom: Int, near: Int): Rift = when {
            at == null -> Rift((top + bottom) / 2, null, false)
            // Nothing but the bars is below the dock.
            bottom - at.bottom < at.height() * 3 / 4 -> Rift((at.top - near).coerceAtLeast(top), at.exactCenterX(), true)
            else -> Rift((at.bottom + near).coerceAtMost(bottom), at.exactCenterX(), false)
        }
    }
}

/** The band across the screen that such a folder is: its colour, what it seems to be made of, and its edges. */
internal class Band(private val c: Context, p: Prefs, private val color: Int, private val ink: Int, stuffed: String = p[P.folderTexture]) {
    private val lines = p[P.folderEdge]; private val deep = p[P.folderShadow]
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = c.dp(1).toFloat(); color = p[P.folderEdgeColor].takeIf { it != 0 } ?: ColorUtils.setAlphaComponent(ink, 90) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = this@Band.color }
    private val stuff = cloth(c, stuffed, p[P.folderTextureStrength], color)?.let { BitmapShader(it, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR) }
    private val shade = Paint(); private val shape = Path(); private val edge = Path(); private val put = Matrix()

    /** Draws it from [top] to [bottom], [w] wide. [tip]: where its arrow is, which points down if [below]. [grown]: how much of that has come out. */
    fun draw(c: Canvas, w: Float, top: Float, bottom: Float, tip: Float?, below: Boolean, grown: Float) {
        if (bottom <= top) return
        val a = this.c.dp(11) * grown; val out = this.c.dp(2).toFloat(); fun side(to: Path, y: Float, way: Int) { to.lineTo(tip!! - a, y); to.lineTo(tip, y + way * a); to.lineTo(tip + a, y) }
        edge.reset(); edge.moveTo(-out, top); if (tip != null && !below) side(edge, top, -1); edge.lineTo(w + out, top)
        shape.reset(); shape.addPath(edge); shape.lineTo(w + out, bottom)
        edge.moveTo(-out, bottom); if (tip != null && below) side(edge, bottom, 1); edge.lineTo(w + out, bottom)
        if (tip != null && below) { shape.lineTo(tip + a, bottom); shape.lineTo(tip, bottom + a); shape.lineTo(tip - a, bottom) }; shape.lineTo(-out, bottom); shape.close()
        // What it is made of stays in place while the halves move away from it.
        fill.shader = stuff?.also { put.setTranslate(0f, top); it.setLocalMatrix(put) }; c.drawPath(shape, fill)
        if (deep) { c.save(); c.clipPath(shape); val d = this.c.dp(9).toFloat()
            for ((y, way) in listOf(top to 1, bottom to -1)) { shade.shader = LinearGradient(0f, y, 0f, y + way * d, 0x50000000, 0, Shader.TileMode.CLAMP); c.drawRect(0f, minOf(y, y + way * d), w, maxOf(y, y + way * d), shade) }
            c.restore() }
        if (lines) c.drawPath(edge, line)
    }

    companion object {
        val TEXTURES = listOf("NONE", "PAPER", "LEATHER", "FABRIC", "WOOD", "METAL", "STONE")
        private const val SIDE = 320
        private val made = android.util.LruCache<String, Bitmap>(3)
        /** A piece of [color] in this material. It is laid side by side with its mirror image, so that no border shows. */
        private fun cloth(c: Context, name: String, strength: Int, color: Int): Bitmap? {
            if (name !in TEXTURES || name == "NONE" || strength == 0 || Color.alpha(color) == 0) return null
            val s = minOf(SIDE, c.dp(160)); val key = "$name $strength $color $s"; made[key]?.let { return it }
            val t = Textures.of(name, s, 50, null) ?: return null; val px = IntArray(s * s) { t.on(color, it, strength / 100f) }
            return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE }.also { made.put(key, it) }
        }
    }
}

/** The same behind something small, such as an example of it. */
internal class BandGround(private val band: Band) : android.graphics.drawable.Drawable() {
    override fun draw(c: Canvas) = bounds.let { b -> c.save(); c.clipRect(b); c.translate(b.left.toFloat(), b.top.toFloat()); band.draw(c, b.width().toFloat(), 1f, b.height() - 1f, null, false, 0f); c.restore() }
    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: android.graphics.ColorFilter?) = Unit
    @Deprecated("Android no longer asks") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** To choose a material by: a folder between two halves of a screen, made of it. */
internal class BandPicture(c: Context, p: Prefs, name: String) : View(c) {
    init { minimumWidth = dp(76); minimumHeight = dp(76); clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, v.dp(11).toFloat()) } }
    private val color = Look(c, p).let { it.thick(it.folder) }
    private val band = Band(c, p, color, Look.textOn(color), name)
    override fun onDraw(c: Canvas) { c.drawColor(0xFF3B4371.toInt()); band.draw(c, width.toFloat(), height * .24f, height * .84f, width * .3f, false, .7f) }
}
