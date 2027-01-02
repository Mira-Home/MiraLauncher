package app.miralauncher.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.dp

/** An entry for something that is not quite finished, which a small bubble next to its name tells. The list gives rows of another class none of its views. */
internal class BetaRow(c: Context) : Preference(c) {
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h); val t = h.findViewById(android.R.id.title) as? TextView ?: return; val word = context.str(R.string.beta)
        t.setCompoundDrawablesRelative(null, null, Bubble(t, word), null); t.compoundDrawablePadding = t.dp(8); t.contentDescription = context.str(R.string.name_and_value, t.text, word)
    }

    private class Bubble(of: TextView, private val word: String) : Drawable() {
        private val ink = of.context.colorOf(androidx.appcompat.R.attr.colorAccent)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, of.resources.displayMetrics); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
        init { val m = p.fontMetricsInt; setBounds(0, 0, (p.measureText(word) + of.dp(14)).toInt(), m.descent - m.ascent + of.dp(5)) }
        override fun draw(c: Canvas) {
            val b = bounds; val r = b.height() / 2f; p.color = ColorUtils.setAlphaComponent(ink, 0x2A); c.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, p)
            p.color = ink; c.drawText(word, b.exactCenterX(), b.exactCenterY() - (p.ascent() + p.descent()) / 2, p)
        }
        override fun getIntrinsicWidth() = bounds.width()
        override fun getIntrinsicHeight() = bounds.height()
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: android.graphics.ColorFilter?) = Unit
        @Deprecated("Android no longer asks") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
