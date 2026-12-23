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

    /** The picture on see-through glass: white on smoky glass, or [colored], in its own colours on glass tinted like the tile it had. */
    fun glass(icon: Bitmap, back: Bitmap?, mono: Bitmap?, shape: Path, colored: Boolean): Bitmap {
        val w = icon.width; val h = icon.height; val px = pixels(icon)
        val brought = if (colored) null else mono?.let(::pixels)
        val x = if (brought != null) Parts(FloatArray(px.size) { Color.alpha(brought[it]) / 255f }, 0, false) else parts(px, back?.let(::pixels), w)
        val front = createBitmap(w, h)
        front.setPixels(IntArray(px.size) { i ->
            if (colored) ColorUtils.setAlphaComponent(px[i], ((if (x.photo) .82f else 1f) * 255 * x.part[i]).toInt())
            else ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, 0xFFDCDDE1.toInt(), i / w / h.toFloat()), (255 * x.part[i] * if (x.photo) light(px[i]) else 1f).toInt())
        }, 0, w, 0, 0, w, h)
        val tint = if (colored) x.tile ?: Color.WHITE else 0xFF6E7076.toInt()
        val out = within(icon, shape) { c ->
            val p = Paint()
            val pale = colored && ColorUtils.calculateLuminance(tint) > .6
            if (!colored) p.shader = LinearGradient(0f, 0f, w * .3f, h.toFloat(), 0xB0707278.toInt(), 0x90585A60.toInt(), Shader.TileMode.CLAMP)
            // Thinner towards the bottom right. A coloured one is denser, or what is white on it would be hard to see.
            else p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), ColorUtils.setAlphaComponent(tint, if (pale) 0x9E else 0xC4), ColorUtils.setAlphaComponent(tint, if (pale) 0x5C else 0x8C), Shader.TileMode.CLAMP)
            if (!colored || !x.photo) c.drawPaint(p)
            p.shader = LinearGradient(0f, 0f, 0f, h * .55f, if (colored) 0x3DFFFFFF else 0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); c.drawPaint(p)
            settle(c, x) {
                if (!colored) { // lifts it off the glass
                    val at = IntArray(2); val shade = front.extractAlpha(Paint().apply { maskFilter = android.graphics.BlurMaskFilter(w * .02f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, at)
                    c.drawBitmap(shade, at[0].toFloat(), at[1] + w * .012f, Paint().apply { color = 0x4D000000 })
                }
                c.drawBitmap(front, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
        rim(Canvas(out), shape, RectF(0f, 0f, w.toFloat(), h.toFloat()))
        return out
    }

    /** The bright edge of a piece of glass, with light from the top left. */
    fun rim(c: Canvas, shape: Path, b: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = b.width() * .016f }
        p.shader = LinearGradient(b.left, b.top, b.right, b.bottom, intArrayOf(0xC4FFFFFF.toInt(), 0x47FFFFFF, 0x47FFFFFF, 0x8AFFFFFF.toInt()), floatArrayOf(.1f, .42f, .6f, .92f), Shader.TileMode.CLAMP)
        c.drawPath(shape, p)
    }

    private fun within(like: Bitmap, shape: Path, content: (Canvas) -> Unit): Bitmap {
        val layer = createBitmap(like.width, like.height).also { content(Canvas(it)) }
        return createBitmap(like.width, like.height).also { b ->
            val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawPath(shape, p); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); c.drawBitmap(layer, 0f, 0f, p)
        }
    }
}
