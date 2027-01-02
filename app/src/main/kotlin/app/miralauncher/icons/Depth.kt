package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

/**
 * An icon in the two layers it is made of, for as long as they move against each other. Each is half as wide again as what is seen of it, and that is
 * what they can move by. At rest every icon is one flat picture, so this is only there for the one under the finger.
 * [shape] is what of them is seen, within an icon of [size], and [at] the square that it fills.
 */
class Depth(private val back: Bitmap, /** Null if it is one picture, which moves behind the shape as if that were a window. */ private val front: Bitmap?, private val shape: Path, private val at: RectF, private val size: Int) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val behind = BitmapShader(back, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val before = (if (android.os.Build.VERSION.SDK_INT >= 31) Shader.TileMode.DECAL else Shader.TileMode.CLAMP).let { t -> front?.let { BitmapShader(it, t, t) } }
    private val m = Matrix()

    /** Over the flat icon, which is at [b]. [x] and [y] tell how far the front is from its place, and [swell] how much it stands out, each from -1 to 1. */
    fun draw(c: Canvas, b: RectF, x: Float, y: Float, swell: Float, alpha: Int = 255) {
        c.save(); c.translate(b.left, b.top); c.scale(b.width() / size, b.height() / size); paint.alpha = alpha
        if (front == null || before == null) layer(c, behind, back, -x * FRONT, -y * FRONT, 1 + swell * SWELL / 2)
        else { layer(c, behind, back, -x * BACK, -y * BACK, 1 + swell * BEHIND); layer(c, before, front, x * FRONT, y * FRONT, 1 + swell * SWELL) }
        c.restore()
    }

    private fun layer(c: Canvas, s: BitmapShader, b: Bitmap, x: Float, y: Float, k: Float) {
        val w = at.width() * WIDE * k; m.setScale(w / b.width, w / b.height); m.postTranslate(at.centerX() - w / 2 + x * at.width(), at.centerY() - w / 2 + y * at.width())
        s.setLocalMatrix(m); paint.shader = s; c.drawPath(shape, paint)
    }

    companion object {
        /** How much wider a layer is than what is seen of it: 108 units against 72. */
        const val WIDE = 1.5f
        /** How far each layer moves at most, and how much larger it gets, as a part of the icon. Even together that is less than a layer has to spare. */
        private const val FRONT = .11f; private const val BACK = .05f; private const val SWELL = .16f; private const val BEHIND = .04f
        /** So much may a colour differ, of 255, between the layers on top of each other and the icon that they are to stand for. */
        private const val SAME = 5f

        /** [front] over [back], if that is what [flat] shows and if nothing would come to light that is never meant to be seen. */
        fun of(back: Bitmap, front: Bitmap?, shape: Path, at: RectF, flat: Bitmap): Depth? {
            if (front != null && !covers(front)) return null
            val d = Depth(back, front, shape, at, flat.width); val w = flat.width; val whole = flat.copy(Bitmap.Config.ARGB_8888, true)
            d.draw(Canvas(whole), RectF(0f, 0f, w.toFloat(), w.toFloat()), 0f, 0f, 0f)
            val a = IntArray(w * w); val b = IntArray(w * w); flat.getPixels(a, 0, w, 0, 0, w, w); whole.getPixels(b, 0, w, 0, 0, w, w)
            var off = 0L; var n = 0; for (i in a.indices) if (Color.alpha(a[i]) > 200) { off += abs(Color.red(a[i]) - Color.red(b[i])) + abs(Color.green(a[i]) - Color.green(b[i])) + abs(Color.blue(a[i]) - Color.blue(b[i])); n += 3 }
            return d.takeIf { n > 0 && off.toFloat() / n < SAME }
        }

        /** Some apps have a picture in front that ends just where the icon does. There would be a gap beside it once it moves. And where nothing is in front, nothing can move. */
        private fun covers(front: Bitmap): Boolean {
            val w = front.width; val px = IntArray(w * w); front.getPixels(px, 0, w, 0, 0, w, w); val edge = w / 6
            fun solid(x: Int, y: Int) = Color.alpha(px[y.coerceIn(0, w - 1) * w + x.coerceIn(0, w - 1)]) > 128
            var ends = 0; val out = w / 12
            for (i in edge until w - edge) for ((x, y, way) in listOf(Triple(i, edge + 2, 0 to -1), Triple(i, w - edge - 3, 0 to 1), Triple(edge + 2, i, -1 to 0), Triple(w - edge - 3, i, 1 to 0)))
                if (solid(x, y) && !solid(x + way.first * out, y + way.second * out)) ends++
            return ends < (w - 2 * edge) / 5 && (0 until w * w step 7).any { Color.alpha(px[it]) > 128 }
        }
    }
}

/**
 * Lets the layers of an icon lag behind a finger and swing back, and its front stand out while it is held. [see] is drawn anew for as long as anything
 * moves. Once all is still [rest] is told, and nothing is left of this.
 */
class Sway(private val see: View, val depth: Depth, private val rest: () -> Unit = {}) {
    private class Spring(private val stiff: Float, private val calm: Float) {
        var at = 0f; var speed = 0f; var to = 0f
        fun step(s: Float) { speed += ((to - at) * stiff - speed * calm) * s; at += speed * s }
        val still get() = abs(at - to) < .004f && abs(speed) < .04f
    }
    private val x = Spring(210f, 13f); private val y = Spring(210f, 13f); private val out = Spring(320f, 15f)
    private var last = 0L; private var runs = false; private var done = false
    /** While something is held it may be still for a while and go on then. */
    var held = false; set(v) { field = v; go() }
    val moves get() = !x.still || !y.still || !out.still

    /** The finger has moved so far, in sizes of the icon. */
    fun push(dx: Float, dy: Float) {
        x.speed -= dx * PUSH; y.speed -= dy * PUSH
        hypot(x.speed, y.speed).let { v -> if (v > FAST) { x.speed *= FAST / v; y.speed *= FAST / v } }
        go()
    }
    fun swell(on: Boolean) { out.to = if (on) 1f else 0f; go() }
    /** Goes on from where [other] was, which was seen somewhere else. */
    fun from(other: Sway) { x.at = other.x.at; x.speed = other.x.speed; y.at = other.y.at; y.speed = other.y.speed; out.at = other.out.at; out.speed = other.out.speed; go() }
    /** What is let go lands with a little bump. */
    fun land() { out.speed += 7f; go() }

    fun draw(c: Canvas, b: RectF, alpha: Int) = depth.draw(c, b, x.at.coerceIn(-1f, 1f), y.at.coerceIn(-1f, 1f), out.at.coerceIn(-1f, 1.2f), alpha)

    private fun go() { if (!runs && !done) { runs = true; last = 0; Choreographer.getInstance().postFrameCallback(step) } }
    private val step: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(at: Long) {
            val now = at / 1_000_000; var left = if (last == 0L) 16f else (now - last).toFloat().coerceIn(0f, 64f); last = now
            while (left > 0) { val s = minOf(left, 4f) / 1000; x.step(s); y.step(s); out.step(s); left -= 4f }
            see.invalidate()
            if (moves && see.isAttachedToWindow) { Choreographer.getInstance().postFrameCallback(this); return }
            runs = false; if (!held && out.to == 0f || !see.isAttachedToWindow) { done = true; rest() }
        }
    }
    private companion object { const val PUSH = 18f; const val FAST = 16f }
}
