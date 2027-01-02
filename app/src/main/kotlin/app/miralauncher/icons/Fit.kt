package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * Which part of [picture] is in a frame that stays where it is while the picture is moved, zoomed and turned behind it. The frame is [tall] times as high as it is
 * wide, and everything here is measured in its width.
 */
class Fit(val picture: Bitmap, val tall: Float = 1f) {
    /** One with see-through parts, such as a logo, may end within the frame. All others fill it. */
    val open = picture.hasAlpha() && clear(picture)
    /** How far the middle of the picture is from that of the frame. */
    var x = 0f; private set
    var y = 0f; private set
    /** How wide one point of the picture is. */
    var size = 0f; private set
    /** Quarters of a turn to the right. */
    var turn = 0; private set
    /** Whether the picture goes on past the frame by as much as an icon in layers does, so that there is something to move by. */
    var deep = false; set(v) { val all = size <= least * 1.001f; field = v && !open; if (all) size = 0f; keepIn() }

    private val wide get() = (if (turn % 2 == 0) picture.width else picture.height).toFloat()
    private val high get() = (if (turn % 2 == 0) picture.height else picture.width).toFloat()
    private val reach get() = if (deep) Depth.WIDE else 1f
    val least get() = if (open) minOf(1 / wide, tall / high) else maxOf(reach / wide, reach * tall / high)
    val most get() = (if (open) least else maxOf(1 / wide, tall / high)) * MOST

    init { keepIn() }

    private fun keepIn() {
        size = size.coerceIn(least, most)
        // A smaller one stays within the frame, and a larger one covers it.
        fun within(v: Float, all: Float, frame: Float) = (abs(all - frame) / 2).let { v.coerceIn(-it, it) }
        x = within(x, wide * size, if (open) 1f else reach); y = within(y, high * size, if (open) tall else reach * tall)
    }

    fun move(dx: Float, dy: Float) { x += dx; y += dy; keepIn() }
    /** What is at [fx] and [fy], as seen from the middle of the frame, stays there. */
    fun zoom(to: Float, fx: Float = 0f, fy: Float = 0f) { val s = to.coerceIn(least, most) / size; x = fx + (x - fx) * s; y = fy + (y - fy) * s; size *= s; keepIn() }
    fun turn() { val was = x; turn = (turn + 1) % 4; x = -y; y = was; keepIn() }
    fun reset() { x = 0f; y = 0f; turn = 0; size = 0f; keepIn() }
    val changed get() = turn != 0 || deep || abs(x) > .001f || abs(y) > .001f || size > least * 1.001f
    /** The same picture as it is placed now, for another thread. */
    fun now() = Fit(picture, tall).also { it.turn = turn; it.deep = deep; it.size = size; it.x = x; it.y = y }

    /** Where the picture is if the middle of the frame is at [cx] and [cy] and it is [frame] wide. [shown]: a copy of the picture so many times as large. */
    fun place(frame: Float, cx: Float, cy: Float, shown: Float = 1f) = Matrix().apply {
        setTranslate(-picture.width * shown / 2, -picture.height * shown / 2); postRotate(turn * 90f); val s = size * frame / shown; postScale(s, s); postTranslate(cx + x * frame, cy + y * frame)
    }

    /** What is in the frame, [w] points wide. With [deep], so is what is around it, and the picture is larger by that. */
    fun cut(w: Int): Bitmap {
        val all = (w * reach).toInt(); val b = createBitmap(all * FINE, (all * tall).toInt() * FINE); picture.setHasMipMap(true)
        Canvas(b).drawBitmap(picture, place((w * FINE).toFloat(), b.width / 2f, b.height / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
        // Half by half, or thin lines would break up.
        return b.scale(b.width / 2, b.height / 2).let { it.scale(it.width / 2, it.height / 2) }
    }

    /** As the icon that the user picks: small, as it goes from one page to another and is kept with the layout. */
    fun icon(): ByteArray = ByteArrayOutputStream().also { cut(ICON).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().let { it + if (deep) EDGE else FITS }

    /** The picture turned the right way, and the part of it that is in the frame. */
    fun turned(): Pair<Bitmap, RectF> {
        val b = if (turn == 0) picture else Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { setRotate(turn * 90f) }, true)
        val cx = wide / 2 - x / size; val cy = high / 2 - y / size; val w = .5f / size; val h = .5f * tall / size
        return b to RectF(cx - w, cy - h, cx + w, cy + h)
    }

    companion object {
        const val MOST = 4f; private const val FINE = 4
        const val ICON = 192
        /** Come after the end of a picture that was placed here: one with an edge to move by, and one that is the frame alone. Whatever else reads the picture does not look there. */
        private val EDGE = "mira-edge".toByteArray(); private val FITS = "mira-fits".toByteArray()
        private fun ends(b: ByteArray, with: ByteArray) = b.size > with.size && with.indices.all { b[b.size - with.size + it] == with[it] }
        fun hasEdge(b: ByteArray) = ends(b, EDGE)
        /** Whether it goes into the icon shape as it is. */
        fun isOne(b: ByteArray) = ends(b, FITS) || hasEdge(b)

        private fun clear(b: Bitmap): Boolean { val n = 24; for (i in 0 until n) for (j in 0 until n) if (b.getPixel(i * (b.width - 1) / (n - 1), j * (b.height - 1) / (n - 1)) ushr 24 < 250) return true; return false }
    }
}
