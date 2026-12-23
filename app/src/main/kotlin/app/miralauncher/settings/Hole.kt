package app.miralauncher.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.LinearLayout
import app.miralauncher.ui.dp

/** Has the wallpaper drawn behind this window, where a [Hole] lets it through. */
fun Activity.showWallpaper() { window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER); window.setFormat(PixelFormat.TRANSLUCENT) }

/** A hole in the page through which the wallpaper shows. Apps may not read it, but they may let it be seen. */
class Hole @JvmOverloads constructor(c: Context, attrs: AttributeSet? = null) : LinearLayout(c, attrs) {
    var radius = c.dp(18).toFloat()
    /** Lies over the wallpaper, behind what is in here. */
    var over: Drawable? = null; set(v) { field = v; invalidate() }
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val standIn = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A4668.toInt() }
    private val seen = (generateSequence(c) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is Activity } as? Activity)
        ?.let { it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER != 0 } ?: false

    init {
        setWillNotDraw(false); clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, radius); o.alpha = 0f } }
    }

    override fun onDraw(c: Canvas) {
        // A picture of the page has no wallpaper behind it.
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, if (seen && c.isHardwareAccelerated) clear else standIn)
        over?.run { setBounds(0, 0, width, height); draw(c) }
    }
}
