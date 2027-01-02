package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.TextView
import androidx.core.graphics.ColorUtils

/** How the tabs of the drawer show which of them is open, by the value of [app.miralauncher.model.P.drawerTabStyle]. */
object Tabs {
    val STYLES = listOf("PLAIN", "CLASSIC", "LINE", "BUBBLE", "OUTLINE", "DOT")
    private fun pill(style: String) = style == "BUBBLE" || style == "OUTLINE"

    /** What marks the open one: something behind its name. */
    private class Mark(c: Context, private val style: String, private val accent: Int, private val dp: Float, private val glass: Drawable?) : Drawable() {
        var on = false; set(v) { if (field != v) { field = v; invalidateSelf() } }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        private val side = c.dp(SIDE).toFloat(); private val edge = c.dp(EDGE).toFloat()
        override fun draw(c: Canvas) {
            if (!on) return
            val l = bounds.left.toFloat(); val r = bounds.right.toFloat(); val t = bounds.top.toFloat(); val b = bounds.bottom.toFloat(); val mid = (l + r) / 2
            when (style) {
                "CLASSIC" -> c.drawRect(l, b - 3 * dp, r, b, paint)
                "LINE" -> c.drawRoundRect(mid - 11 * dp, b - 8 * dp, mid + 11 * dp, b - 5 * dp, 1.5f * dp, 1.5f * dp, paint)
                "DOT" -> c.drawCircle(mid, b - 6.5f * dp, 2.5f * dp, paint)
                "BUBBLE" -> { val round = (b - t) / 2 - edge
                    if (glass != null) { glass.setBounds((l + side).toInt(), (t + edge).toInt(), (r - side).toInt(), (b - edge).toInt()); glass.draw(c) } else c.drawRoundRect(l + side, t + edge, r - side, b - edge, round, round, paint) }
                "OUTLINE" -> { val w = 1.5f * dp; paint.style = Paint.Style.STROKE; paint.strokeWidth = w; val round = (b - t) / 2 - edge - w / 2; c.drawRoundRect(l + side + w / 2, t + edge + w / 2, r - side - w / 2, b - edge - w / 2, round, round, paint) }
            }
        }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** One of the tabs of the drawer whose ground is [bg]. */
    @SuppressLint("ViewConstructor", "AppCompatCustomView")
    class Tab(c: Context, title: String, private val style: String, bg: Int, /** What marks it. */ val accent: Int, look: Look) : TextView(c) {
        private val ink = Look.textOn(bg)
        /** A bubble of glass has what is behind it in it, and so the same words on it as there are beside it. */
        private val glass = if (style == "BUBBLE" && look.glassy(GLASS, "DRAWER")) look.panel("DRAWER", if (ink == Color.WHITE) GLASS else 0x99FFFFFF.toInt(), c.dp(22 - EDGE).toFloat()) else null
        /** Small words need more than the edge of a button does: white is hard to read on Mira's own orange. */
        private val inside = Look.textOn(accent).let { if (ColorUtils.calculateContrast(it, accent or Color.BLACK) >= 3) it else Look.textOn(Color.WHITE) }
        private val mark = Mark(c, style, accent, resources.displayMetrics.density, glass)
        init {
            text = title; textSize = 14f; isAllCaps = style == "CLASSIC"; gravity = Gravity.CENTER; maxLines = 1
            val press = Look.pressable(Color.TRANSPARENT, if (pill(style)) c.dp(22 - EDGE).toFloat() else 0f)
            background = LayerDrawable(arrayOf(mark, if (pill(style)) InsetDrawable(press, c.dp(SIDE), c.dp(EDGE), c.dp(SIDE), c.dp(EDGE)) else press)); isNow(false)
            // After that, as a background brings its own.
            val side = c.dp(18); setPadding(side, 0, side, 0)
        }
        fun isNow(on: Boolean) {
            mark.on = on; isSelected = on; paint.isFakeBoldText = on; alpha = if (on) 1f else .55f
            setTextColor(if (on && style == "BUBBLE" && glass == null) inside else ink); invalidate()
        }
    }
    private const val SIDE = 4
    private const val EDGE = 6
    private const val GLASS = 0x3CFFFFFF
}
