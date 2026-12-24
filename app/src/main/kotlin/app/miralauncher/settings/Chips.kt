package app.miralauncher.settings

import android.content.Context
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.preference.ListPreference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.R
import app.miralauncher.ui.Look
import app.miralauncher.ui.NameText
import app.miralauncher.ui.dp

/** A few short choices side by side. */
class Chips(c: Context, /** Without a name of its own, if the heading above says it. */ private val quiet: Boolean = false) : ListPreference(c) {
    init { layoutResource = R.layout.shelf; isSelectable = false }
    override fun onClick() = Unit
    @Suppress("DEPRECATION") private fun setChecked(n: AccessibilityNodeInfo, on: Boolean) { n.isChecked = on }

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val box = h.itemView as ViewGroup; box.removeAllViews()
        val ink = context.colorOf(android.R.attr.textColorPrimary); val accent = context.colorOf(androidx.appcompat.R.attr.colorAccent); val name = title
        val all = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, context.dp(4), 0, context.dp(8)) }
        if (!quiet) all.addView(TextView(context).apply { text = name; textSize = 16f; setTextColor(ink); setPadding(0, 0, 0, context.dp(8)) })
        val row = Rows(context); val round = context.dp(20).toFloat()
        entries.forEachIndexed { i, words ->
            val id = entryValues[i].toString(); val on = id == value
            row.addView(NameText(context, SIZE).apply {
                text = words; isSelected = on; tag = id; maxLines = 2; minHeight = context.dp(48); setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
                background = Look.pressable(if (on) accent else ColorUtils.setAlphaComponent(ink, 0x14), round); setTextColor(if (on) Look.textOn(accent) else ink)
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = RadioButton::class.java.name; n.isCheckable = true; setChecked(n, on) }
                }
                if (quiet) contentDescription = "$name: $words"
                setOnClickListener { if (id != value && callChangeListener(id)) { value = id; notifyChanged() } }
            })
        }
        all.addView(row, LinearLayout.LayoutParams(-1, -2)); box.addView(all)
    }

    /** All in one row where the names fit at their full size, otherwise in two rows, otherwise below each other. */
    private class Rows(c: Context) : ViewGroup(c) {
        private val gap = c.dp(6); private var columns = 1; private var tall = 0
        private fun rows() = (childCount + columns - 1) / columns
        private fun wide(w: Int, inRow: Int) = (w - gap * (inRow - 1)) / inRow
        private fun inRow(r: Int) = minOf(columns, childCount - r * columns)

        private fun fits(v: TextView, w: Int): Boolean {
            val room = w - v.paddingLeft - v.paddingRight
            val p = TextPaint(v.paint).apply { textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SIZE, resources.displayMetrics) }
            return room > 0 && v.text.split(' ').all { p.measureText(it) <= room } && StaticLayout.Builder.obtain(v.text, 0, v.text.length, p, room).build().lineCount <= 2
        }

        override fun onMeasure(wide: Int, high: Int) {
            val w = MeasureSpec.getSize(wide); val all = (0 until childCount).map { getChildAt(it) as TextView }
            columns = listOf(childCount, (childCount + 1) / 2).firstOrNull { n -> n > 0 && all.all { fits(it, wide(w, n)) } } ?: 1
            fun each(height: Int) = all.forEachIndexed { i, v -> v.measure(MeasureSpec.makeMeasureSpec(wide(w, inRow(i / columns)), MeasureSpec.EXACTLY), height) }
            each(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); tall = all.maxOfOrNull { it.measuredHeight } ?: 0
            each(MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY))
            setMeasuredDimension(w, rows() * tall + (rows() - 1).coerceAtLeast(0) * gap)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            for (i in 0 until childCount) {
                val v = getChildAt(i); val x = (i % columns) * (v.measuredWidth + gap); val y = i / columns * (tall + gap)
                val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - v.measuredWidth else x
                v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight)
            }
        }
    }

    private companion object { const val SIZE = 14f }
}
