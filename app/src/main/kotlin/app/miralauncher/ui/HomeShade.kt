package app.miralauncher.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** Drawn over the wallpaper and behind the icons: black system bars, and a shadow at the top and bottom that helps them stand out. */
class HomeShade(private val insets: Rect, private val top: Boolean, private val bottom: Boolean, private val shadow: Int) : Drawable() {
    private val paint = Paint()

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        fun fade(from: Float, to: Float) {
            paint.shader = LinearGradient(0f, from, 0f, to, 0x66000000, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(0f, minOf(from, to), w, maxOf(from, to), paint)
            paint.shader = null
        }
        if (shadow > 0) { fade(0f, shadow.toFloat()); fade(h, h - shadow) }
        paint.color = Color.BLACK
        if (top) c.drawRect(0f, 0f, w, insets.top.toFloat(), paint)
        if (bottom) {
            c.drawRect(0f, h - insets.bottom, w, h, paint)
            // In landscape the bar can be at the side.
            c.drawRect(0f, 0f, insets.left.toFloat(), h, paint); c.drawRect(w - insets.right, 0f, w, h, paint)
        }
    }

    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
