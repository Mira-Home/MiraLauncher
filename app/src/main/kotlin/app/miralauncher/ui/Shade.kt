package app.miralauncher.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.graphics.createBitmap
import kotlin.math.ceil

/**
 * A shadow that falls only beside a view with round corners. The one that Android draws also lies beneath the view, where it shows through
 * whatever is not solid, and it ends where the parent does. So [host] draws this one, which has room for it and moves along with the view.
 */
class Shade(private val of: View, private val host: ViewGroup, private val radius: Float) : Drawable(), ViewTreeObserver.OnPreDrawListener {
    private val depth = of.context.dp(4).toFloat()
    /** How far it reaches. */
    private val far = ceil(depth * 2.5f).toInt()
    private val paint = Paint().apply { color = 0x66000000 }
    private val at = Rect()
    private var cast: Bitmap? = null

    fun show() {
        host.setWillNotDraw(false) // or it leaves this out when it is drawn into a picture
        host.overlay.add(this); of.viewTreeObserver.addOnPreDrawListener(this)
    }
    fun remove() { host.overlay.remove(this); of.viewTreeObserver.removeOnPreDrawListener(this) }

    override fun onPreDraw(): Boolean {
        if (of.isShown && of.width > 0) { at.set(0, 0, of.width, of.height); host.offsetDescendantRectToMyCoords(of, at); at.inset(-far, -far) } else at.setEmpty()
        if (at != bounds) { invalidateSelf(); bounds = at; invalidateSelf() }
        return true
    }

    override fun draw(c: Canvas) {
        val b = bounds; if (b.isEmpty) return
        val m = cast?.takeIf { it.width == b.width() && it.height == b.height() } ?: made(b.width(), b.height()).also { cast = it }
        c.drawBitmap(m, b.left.toFloat(), b.top.toFloat(), paint)
    }

    private fun made(w: Int, h: Int) = createBitmap(w, h, Bitmap.Config.ALPHA_8).also { b ->
        val shape = RectF(far.toFloat(), far.toFloat(), (w - far).toFloat(), (h - far).toFloat()); val r = minOf(radius, shape.width() / 2, shape.height() / 2)
        Canvas(b).run {
            save(); translate(0f, depth * .4f); drawRoundRect(shape, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(depth, BlurMaskFilter.Blur.NORMAL) }); restore()
            drawRoundRect(shape, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        }
    }

    override fun setAlpha(a: Int) { paint.alpha = a * 0x66 / 255; invalidateSelf() }
    override fun setColorFilter(f: ColorFilter?) { paint.colorFilter = f }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
