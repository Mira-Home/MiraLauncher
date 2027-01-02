package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale

/** What may become the wallpaper, as it would look: it fills the screen. Which part of it that takes can be changed. */
@SuppressLint("ViewConstructor")
class PaperView(c: Context, val picture: Bitmap, /** The part that is on the screen at first, if it is not the middle. */ private var first: RectF? = null) : View(c) {
    private val wide = picture.width.toFloat(); private val tall = picture.height.toFloat()
    /** The point of the picture in the middle of the screen, and how large the picture is drawn. */
    private var x = wide / 2; private var y = tall / 2; private var size = 0f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var drawn: Bitmap? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** The part of the picture that is on the screen. */
    val seen: RectF get() { val w = width / size / 2; val h = height / size / 2; return RectF(x - w, y - h, x + w, y + h) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); if (w > 0 && h > 0) { first?.let { x = it.centerX(); y = it.centerY(); size = maxOf(w / it.width(), h / it.height()); first = null }; keepIn() } }

    /** Never so small or so far to a side that the picture would end within the screen. */
    private fun keepIn() {
        val least = maxOf(width / wide, height / tall); size = size.coerceIn(least, least * MOST)
        fun at(v: Float, half: Float, all: Float) = if (half * 2 >= all) all / 2 else v.coerceIn(half, all - half)
        x = at(x, width / size / 2, wide); y = at(y, height / size / 2, tall); invalidate()
    }

    /** The part that is on the screen, just large enough to tell its colours. */
    fun small(): Bitmap? = if (width == 0 || height == 0) null else small(picture, seen)
    /** Told when the fingers have let go. */
    var rested: (() -> Unit)? = null

    /** Follows a finger. */
    fun move(dx: Float, dy: Float) { x -= dx / size; y -= dy / size; keepIn() }

    /** What is under the fingers stays there. */
    fun zoom(by: Float, fx: Float, fy: Float) {
        val px = x + (fx - width / 2f) / size; val py = y + (fy - height / 2f) / size
        size *= by; val least = maxOf(width / wide, height / tall); size = size.coerceIn(least, least * MOST)
        x = px - (fx - width / 2f) / size; y = py - (fy - height / 2f) / size; keepIn()
    }

    override fun onDraw(c: Canvas) {
        // A phone can only draw pictures up to some size.
        val most = minOf(c.maximumBitmapWidth, c.maximumBitmapHeight); val long = maxOf(picture.width, picture.height)
        val b = drawn ?: (if (long <= most) picture else (most / long.toFloat()).let { picture.scale((wide * it).toInt().coerceAtLeast(1), (tall * it).toInt().coerceAtLeast(1)) }).also { drawn = it }
        val left = width / 2f - x * size; val top = height / 2f - y * size
        c.drawBitmap(b, null, RectF(left, top, left + wide * size, top + tall * size), paint)
    }

    /** Lies above the icons and moves the picture behind them. */
    @SuppressLint("ViewConstructor")
    class Handle(c: Context, private val of: PaperView) : View(c) {
        private val larger = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean { of.zoom(d.scaleFactor, d.focusX, d.focusY); return true }
        })
        private val drag = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { of.move(-dx, -dy); return true }
        }).apply { setIsLongpressEnabled(false) }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean { larger.onTouchEvent(e); drag.onTouchEvent(e); if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) of.rested?.invoke(); return true }
    }

    companion object {
        private const val MOST = app.miralauncher.icons.Fit.MOST
        /** The middle of a picture, as much of it as a screen of this size shows. */
        fun small(p: Bitmap, w: Int, h: Int): Bitmap { val k = maxOf(w / p.width.toFloat(), h / p.height.toFloat()); val x = w / k / 2; val y = h / k / 2; return small(p, RectF(p.width / 2f - x, p.height / 2f - y, p.width / 2f + x, p.height / 2f + y)) }
        private fun small(p: Bitmap, part: RectF): Bitmap {
            val k = 150 / maxOf(part.width(), part.height()); val b = createBitmap((part.width() * k).toInt().coerceAtLeast(1), (part.height() * k).toInt().coerceAtLeast(1))
            Canvas(b).drawBitmap(p, null, RectF(-part.left * k, -part.top * k, (p.width - part.left) * k, (p.height - part.top) * k), Paint(Paint.FILTER_BITMAP_FLAG)); return b
        }
    }
}
