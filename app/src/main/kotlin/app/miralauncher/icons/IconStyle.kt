package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlin.math.abs

/** Redraws finished icons in another style. To do so it first tells the picture on an icon from the plain tile behind it. */
object IconStyle {
    /** The picture on an icon: how much of each point belongs to it, and the colour of the tile, or null if it has none. */
    private class Parts(val part: FloatArray, val tile: Int?, val photo: Boolean)

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    private fun apart(a: Int, b: Int) = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
    private fun mean(of: List<Int>) = Color.rgb(of.sumOf { Color.red(it) } / of.size, of.sumOf { Color.green(it) } / of.size, of.sumOf { Color.blue(it) } / of.size)

    private fun parts(px: IntArray, back: IntArray?, w: Int): Parts {
        val h = px.size / w
        val solid = px.count { Color.alpha(it) > 200 }
        // Just inside the edge, all the way round, there is only tile, if there is a tile.
        val edge = ArrayList<Int>()
        for (y in 0 until h step 2) {
            val from = (0 until w).firstOrNull { Color.alpha(px[y * w + it]) > 200 } ?: continue
            val to = (w - 1 downTo 0).first { Color.alpha(px[y * w + it]) > 200 }
            if (to - from > w / 12) { edge += px[y * w + from + w / 40]; edge += px[y * w + to - w / 40] }
        }
        val rim = if (edge.isEmpty()) Color.WHITE else mean(edge)
        val even = edge.isNotEmpty() && edge.count { apart(it, rim) < 48 } > .8f * edge.size
        val own = back != null && back.count { Color.alpha(it) > 200 } > .5f * back.size
        if (!own && solid < .5f * px.size) return Parts(FloatArray(px.size) { Color.alpha(px[it]) / 255f }, null, false)
        if (!own && !even) return photo(px, rim)
        val off = IntArray(px.size) { i -> if (Color.alpha(px[i]) < 128) 0 else apart(px[i], if (own && Color.alpha(back[i]) > 200) back[i] else rim) }
        val clear = off.filter { it > 24 }.sorted()
        // Hardly anything stands out: the whole icon is the picture.
        if (clear.size < .015f * px.size) return photo(px, rim)
        val full = (clear[clear.size / 2] * .6f).coerceAtLeast(40f)
        val tile = if (own) mean(back.toList().filterIndexed { i, c -> i % 13 == 0 && Color.alpha(c) > 200 }.ifEmpty { listOf(rim) }) else rim
        return Parts(FloatArray(px.size) { ((off[it] - 10) / full).coerceIn(0f, 1f) * Color.alpha(px[it]) / 255f }, tile, false)
    }

    private fun photo(px: IntArray, rim: Int) = Parts(FloatArray(px.size) { Color.alpha(px[it]) / 255f }, rim, true)

    /** Everything in one colour on a plain tile. [mono] is the one-colour picture that some apps bring for this. */
    fun glyph(icon: Bitmap, back: Bitmap?, mono: Bitmap?, shape: Path, tile: Int, ink: Int): Bitmap {
        val w = icon.width
        var found: Parts? = null
        val amount = if (mono != null) pixels(mono).let { p -> FloatArray(p.size) { Color.alpha(p[it]) / 255f } } else {
            val px = pixels(icon); val x = parts(px, back?.let(::pixels), w); found = x
            // A photo keeps its light and dark.
            if (!x.photo) x.part else FloatArray(px.size) { (if (ColorUtils.calculateLuminance(ink or Color.BLACK) > .5) light(px[it]) else 1 - light(px[it])) * x.part[it] }
        }
        val front = createBitmap(w, icon.height)
        front.setPixels(IntArray(amount.size) { ColorUtils.setAlphaComponent(ink, (Color.alpha(ink) * amount[it]).toInt()) }, 0, w, 0, 0, w, icon.height)
        return within(icon, shape) { c -> c.drawColor(tile); settle(c, found) { c.drawBitmap(front, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) } }
    }

    /** A picture that had no tile gets one here, and so needs room around it. */
    private inline fun settle(c: Canvas, x: Parts?, draw: () -> Unit) {
        c.save(); if (x != null && x.tile == null) c.scale(.68f, .68f, c.width / 2f, c.height / 2f)
        draw(); c.restore()
    }

    private fun light(c: Int) = (.3f * Color.red(c) + .59f * Color.green(c) + .11f * Color.blue(c)) / 255f

    /**
     * The picture on see-through glass. LIQUID: white on clear glass that catches the light at its edge.
     * GLASS_COLOR: in its own colours on glass tinted like the tile it had. GLASS: white on smoky glass.
     */
    fun glass(icon: Bitmap, back: Bitmap?, mono: Bitmap?, shape: Path, kind: String): Bitmap {
        val w = icon.width; val h = icon.height; val px = pixels(icon)
        val colored = kind == "GLASS_COLOR"; val smoky = kind == "GLASS"
        val brought = if (colored) null else mono?.let(::pixels)
        val x = if (brought != null) Parts(FloatArray(px.size) { Color.alpha(brought[it]) / 255f }, 0, false) else parts(px, back?.let(::pixels), w)
        val front = createBitmap(w, h)
        front.setPixels(IntArray(px.size) { i ->
            if (colored) ColorUtils.setAlphaComponent(px[i], ((if (x.photo) .82f else 1f) * 255 * x.part[i]).toInt())
            else ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, 0xFFDCDDE1.toInt(), i / w / h.toFloat()), (255 * x.part[i] * if (x.photo) light(px[i]) else 1f).toInt())
        }, 0, w, 0, 0, w, h)
        val tint = if (colored) x.tile ?: Color.WHITE else Color.WHITE
        val out = within(icon, shape) { c ->
            val p = Paint()
            val pale = colored && ColorUtils.calculateLuminance(tint) > .6
            fun wash(x1: Float, y1: Float, a: Int, b: Int) { p.shader = LinearGradient(0f, 0f, x1, y1, a, b, Shader.TileMode.CLAMP); c.drawPaint(p) }
            when {
                smoky -> { wash(w * .3f, h.toFloat(), 0xB0707278.toInt(), 0x90585A60.toInt()); wash(0f, h * .55f, 0x1FFFFFFF, 0x00FFFFFF) }
                // A breath of grey first, so that white on it can be read over a bright wallpaper too.
                !colored -> { c.drawColor(0x291A1E28); wash(w * .5f, h.toFloat(), 0x40FFFFFF, 0x0FFFFFFF) }
                // Thinner towards the bottom right. A coloured one is denser, or what is white on it would be hard to see.
                !x.photo -> wash(w.toFloat(), h.toFloat(), ColorUtils.setAlphaComponent(tint, if (pale) 0x9E else 0xC4), ColorUtils.setAlphaComponent(tint, if (pale) 0x5C else 0x8C))
            }
            settle(c, x) {
                // A soft shadow lifts it off the glass.
                val at = IntArray(2); val shade = front.extractAlpha(Paint().apply { maskFilter = android.graphics.BlurMaskFilter(w * .02f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, at)
                c.drawBitmap(shade, at[0].toFloat(), at[1] + w * .012f, Paint().apply { color = if (colored) 0x26000000 else 0x4D000000 })
                c.drawBitmap(front, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            if (!smoky) edge(c, shape, RectF(0f, 0f, w.toFloat(), h.toFloat()), w.toFloat())
        }
        if (smoky) rim(Canvas(out), shape, RectF(0f, 0f, w.toFloat(), h.toFloat()))
        return out
    }

    /** The bright edge of a piece of smoky glass, with light from the top left. */
    private fun rim(c: Canvas, shape: Path, b: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = b.width() * .016f }
        p.shader = LinearGradient(b.left, b.top, b.right, b.bottom, intArrayOf(0xC4FFFFFF.toInt(), 0x47FFFFFF, 0x47FFFFFF, 0x8AFFFFFF.toInt()), floatArrayOf(.1f, .42f, .6f, .92f), Shader.TileMode.CLAMP)
        c.drawPath(shape, p)
    }

    /**
     * What makes a flat shape look like a thick, rounded piece of glass: light gathers along the inside of its edge, a faint dark line
     * gives the edge its depth, and two highlights lie across from each other. [size] is that of an icon with an edge as thick as wanted.
     */
    fun edge(c: Canvas, shape: Path, b: RectF, size: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Cut off with a drawing rather than a clip, which would leave steps.
        c.saveLayer(b, null)
        // Half of each line falls outside and is cut off. Several on top of each other fade inwards.
        for (k in 16 downTo 1) { p.color = 0x07FFFFFF; p.strokeWidth = size * (.03f + .16f * (k / 16f) * (k / 16f)); c.drawPath(shape, p) }
        for (k in 3 downTo 1) { p.color = 0x09000000; p.strokeWidth = size * (.036f + .012f * k); c.drawPath(shape, p) }
        // Clockwise: brightest at the top left, then at the bottom right. Where such a circle of colours closes, graphics chips can get a dot
        // wrong. So each half of the edge has a circle of its own, which closes on the other side.
        p.color = Color.BLACK; p.strokeWidth = size * .036f; val middle = kotlin.math.round(b.centerX())
        for (left in listOf(true, false)) {
            val strong = if (left) intArrayOf(0x4D, 0xD9, 0x38, 0x4D, 0xFF, 0x66, 0x4D) else intArrayOf(0x4D, 0xFF, 0x66, 0x4D, 0xD9, 0x38, 0x4D)
            p.shader = android.graphics.SweepGradient(b.centerX(), b.centerY(), IntArray(7) { Color.argb(strong[it], 255, 255, 255) }, floatArrayOf(0f, .125f, .27f, .5f, .625f, .77f, 1f))
                .apply { if (!left) setLocalMatrix(android.graphics.Matrix().apply { setRotate(180f, b.centerX(), b.centerY()) }) }
            c.save(); if (left) c.clipRect(b.left, b.top, middle, b.bottom) else c.clipRect(middle, b.top, b.right, b.bottom); c.drawPath(shape, p); c.restore()
        }
        // A layer that keeps only what lies under the shape. Clearing all that is outside of it, in one go, left steps on newer versions.
        p.reset(); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        c.saveLayer(b, p); p.reset(); p.isAntiAlias = true; c.drawPath(shape, p); c.restore()
        c.restore()
    }

    /** A panel of glass, with rounded corners or in a [shape] of its own. */
    class Panel(private val color: Int, private val radii: FloatArray, private val size: Float, private val shape: Path? = null) : android.graphics.drawable.Drawable() {
        private val path = Path(); private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = this@Panel.color }; private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onBoundsChange(b: android.graphics.Rect) {
            if (shape != null) path.set(shape) else { path.reset(); path.addRoundRect(RectF(b), radii, Path.Direction.CW) }
            sheen.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.left + b.width() * .4f, b.bottom.toFloat(), 0x30FFFFFF, 0x05FFFFFF, Shader.TileMode.CLAMP)
        }
        override fun draw(c: Canvas) { c.drawPath(path, fill); c.drawPath(path, sheen); edge(c, path, RectF(bounds), size) }
        /** Lets the panel cast a shadow in its own shape. */
        override fun getOutline(o: android.graphics.Outline) {
            val r = radii.max(); if (radii.all { it == r }) o.setRoundRect(bounds, r) else o.setRect(bounds)
            o.alpha = 0f // what is behind shows through, so no hard shadow under it
        }
        override fun setAlpha(a: Int) { fill.alpha = Color.alpha(color) * a / 255; sheen.alpha = a; invalidateSelf() }
        override fun setColorFilter(f: android.graphics.ColorFilter?) { fill.colorFilter = f }
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun within(like: Bitmap, shape: Path, content: (Canvas) -> Unit): Bitmap {
        val layer = createBitmap(like.width, like.height).also { content(Canvas(it)) }
        return createBitmap(like.width, like.height).also { b ->
            val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawPath(shape, p); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); c.drawBitmap(layer, 0f, 0f, p)
        }
    }
}
