package app.miralauncher.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.LinearLayout
import app.miralauncher.ui.dp

/** Has the wallpaper drawn behind this window, where a [Hole] lets it through. */
fun Activity.showWallpaper() {
    window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER); window.setFormat(PixelFormat.TRANSLUCENT)
    val color = (this as? ShadedActivity)?.shades?.let { android.graphics.drawable.ColorDrawable(it.page.ground) } ?: obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).run { getDrawable(0).also { recycle() } } ?: return
    val page = PageWithHoles(color); window.setBackgroundDrawable(page)
    window.decorView.viewTreeObserver.addOnPreDrawListener { page.follow(); true }
}

/** Gives the page another colour. Its holes stay. */
internal fun android.view.Window.ground(color: Int) { val d = android.graphics.drawable.ColorDrawable(color); (decorView.background as? PageWithHoles)?.let { it.color = d } ?: setBackgroundDrawable(d) }

/**
 * The background of a page, left open wherever there is a [Hole]. It is this that has to be open: a hole cut into what lies above does
 * nothing as soon as Android draws that on its own, as it does with a list that stretches when it is scrolled past its end.
 */
private class PageWithHoles(color: Drawable) : Drawable() {
    var color = color; set(v) { field = v; invalidateSelf() }
    val holes = LinkedHashSet<Hole>()
    private var open = emptyList<Triple<Rect, Rect, Float>>()

    /** Notes where the holes are now. */
    fun follow() {
        val now = holes.filter { it.isShown && it.open }.mapNotNull { h ->
            val seen = Rect(); if (!h.getGlobalVisibleRect(seen)) return@mapNotNull null
            val at = IntArray(2).also(h::getLocationInWindow)
            Triple(Rect(at[0], at[1], at[0] + h.width, at[1] + h.height), seen, h.radius)
        }
        if (now != open) { open = now; invalidateSelf() }
    }

    override fun draw(c: Canvas) {
        c.save()
        for ((whole, seen, r) in open) c.clipOutPath(Path().apply { addRoundRect(RectF(whole), r, r, Path.Direction.CW); op(Path().apply { addRect(RectF(seen), Path.Direction.CW) }, Path.Op.INTERSECT) })
        color.bounds = bounds; color.draw(c)
        c.restore()
    }
    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A piece of the wallpaper: the right one if Mira has the picture (see [Paper]), and otherwise a hole in the page through which it shows. Apps may not read it, but they may let it be seen. */
open class Hole @JvmOverloads constructor(c: Context, attrs: AttributeSet? = null) : LinearLayout(c, attrs) {
    var radius = c.dp(18).toFloat()
    /** Lies over the wallpaper, behind what is in here. */
    var over: Drawable? = null; set(v) { field = v; invalidate() }
    /** Only the colours of a wallpaper that Mira does not have: for small pictures below each other, which are to be compared. */
    var calm = false
    /** Which part of the wallpaper's height belongs here: 0 is the top, 1 the bottom. Null: all of it, made as small as this is. */
    var part: Float? = .3f; set(v) { field = v; paint = null; invalidate() }
    private var paint: Paint? = null
    val open get() = page != null && !calm && Paper.now?.picture == null
    private val page = (generateSequence(c) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is Activity } as? Activity)?.window?.decorView?.background as? PageWithHoles

    init {
        setWillNotDraw(false); clipToOutline = true; descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, radius); o.alpha = 0f } }
    }

    /** A line of [wide] along the edge. It goes on outside of that, where it is cut off together with what is in here: else some of that would be seen around its corners. */
    fun ring(wide: Int, color: Int) { foreground = InsetDrawable(GradientDrawable().apply { cornerRadius = radius; setStroke(2 * wide, color) }, -wide) }

    /** What is in here is only a picture: a tap on it is one on the row that it belongs to. */
    override fun onInterceptTouchEvent(e: MotionEvent) = true
    override fun onAttachedToWindow() { super.onAttachedToWindow(); page?.holes?.add(this); Paper.look(context) { paint = null; invalidate() } }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); paint = null }
    override fun onDetachedFromWindow() { page?.holes?.remove(this); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        // A picture of the page has no wallpaper behind it.
        if (!open || !c.isHardwareAccelerated) {
            val screen = part?.let { rootView.width to rootView.height }
            c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint ?: Paper.paint(width, height, screen, part ?: 0f).also { paint = it })
        }
        over?.run { setBounds(0, 0, width, height); draw(c) }
    }
}
