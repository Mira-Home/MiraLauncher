package app.miralauncher.settings

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.preference.ListPreference
import app.miralauncher.R
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** A choice between things that are easier to see than to describe: its question shows a picture of each. [pictures] makes one for each value, which can say with [R.id.tile_ground] what it is to lie on, and may ask for more height than usual. */
@SuppressLint("ViewConstructor")
class Tiles(c: Context, private val pictures: (List<String>) -> List<View>) : ListPreference(c) {
    private var open: Dialog? = null
    /** The one that asks for more, so that it does something even if it is chosen already. */
    var asks: String? = null
    override fun onDetached() { open?.dismiss(); open = null; super.onDetached() }
    @Suppress("DEPRECATION") private fun setChecked(n: AccessibilityNodeInfo, on: Boolean) { n.isChecked = on }

    override fun onClick() {
        val c = context; val values = entryValues.map { it.toString() }; val all = pictures(values)
        val ink = c.screen?.shades?.bar ?: Ink(c.colorOf(android.R.attr.colorBackground), c.colorOf(android.R.attr.textColorPrimary), c.colorOf(androidx.appcompat.R.attr.colorAccent))
        val round = c.dp(16).toFloat(); val ground = ColorUtils.blendARGB(ink.ground, ink.text, .1f); val rows = Rows(c, all.any { it.minimumHeight > c.dp(100) || it.minimumWidth > c.dp(80) })
        values.forEachIndexed { i, id ->
            val on = id == value; val words = entries[i]
            rows.addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; tag = id; isSelected = on; contentDescription = words; setPadding(c.dp(4), c.dp(6), c.dp(4), c.dp(6))
                background = Look.pressable(0, round)
                addView(LinearLayout(c).apply {
                    gravity = Gravity.CENTER; background = Look.rounded(all[i].getTag(R.id.tile_ground) as? Int ?: ground, round).apply { if (on) setStroke(c.dp(3), ink.accent) }
                    addView(all[i].apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(all[i].minimumWidth.takeIf { it > 0 } ?: c.dp(56), all[i].minimumHeight.takeIf { it > 0 } ?: c.dp(56)))
                }, LinearLayout.LayoutParams(-1, maxOf(c.dp(80), all[i].minimumHeight + c.dp(16))))
                addView(TextView(c).apply { text = words; textSize = 13f; gravity = Gravity.CENTER; setTextColor(if (on) ink.accent else ink.text); setPadding(0, c.dp(4), 0, 0); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-1, -2))
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = RadioButton::class.java.name; n.isCheckable = true; setChecked(n, on) }
                }
                setOnClickListener { open?.dismiss(); if ((id != value || id == asks) && callChangeListener(id)) value = id }
            })
        }
        val scroll = Shelf(c, rows).apply { setPadding(c.dp(16), c.dp(12), c.dp(16), 0); clipToPadding = false; scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY }
        open?.dismiss()
        open = Question(c).setTitle(dialogTitle).setView(scroll).setNegativeButton(android.R.string.cancel, null).setOnDismissListener { open = null }.show()
        // What is chosen now may be further down.
        scroll.post { rows.findViewWithTag<View>(value)?.let { v -> scroll.scrollTo(0, (v.bottom - scroll.height + scroll.paddingTop + v.height / 2).coerceAtLeast(0)) } }
    }

    /** If there is more below, it ends in the middle of a row, so that nobody takes it for all there is. */
    @SuppressLint("ViewConstructor")
    private class Shelf(c: Context, private val rows: Rows) : ScrollView(c) {
        init { addView(rows) }
        // As with [app.miralauncher.ui.FadingList].
        override fun isPaddingOffsetRequired() = true
        override fun getTopPaddingOffset() = -paddingTop
        override fun getBottomPaddingOffset() = paddingBottom
        override fun onMeasure(wide: Int, high: Int) {
            super.onMeasure(wide, high); val room = measuredHeight - paddingTop
            if (rows.measuredHeight > room) rows.cut(room)?.let { setMeasuredDimension(measuredWidth, paddingTop + it) }
        }
    }

    /** As many in a row as fit, but at least three, or two if they are [large]. */
    @SuppressLint("ViewConstructor")
    private class Rows(c: Context, private val large: Boolean) : ViewGroup(c) {
        private var columns = 3; private var tall = IntArray(0)
        override fun onMeasure(wide: Int, high: Int) {
            val w = MeasureSpec.getSize(wide); columns = if (large) maxOf(2, w / dp(128)) else maxOf(3, w / dp(96)); val each = MeasureSpec.makeMeasureSpec(w / columns, MeasureSpec.EXACTLY)
            tall = IntArray((childCount + columns - 1) / columns)
            for (i in 0 until childCount) getChildAt(i).run { measure(each, MeasureSpec.UNSPECIFIED); tall[i / columns] = maxOf(tall[i / columns], measuredHeight) }
            setMeasuredDimension(w, tall.sum())
        }
        /** How high it can be for the last row in it to be cut in half. */
        fun cut(room: Int): Int? { var top = 0; var best: Int? = null; for ((i, h) in tall.withIndex()) { val y = top + h / 2; if (i > 0 && y <= room) best = y; top += h }; return best }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            var y = 0
            for (i in 0 until childCount) {
                val v = getChildAt(i); if (i > 0 && i % columns == 0) y += tall[i / columns - 1]
                val x = (i % columns) * v.measuredWidth; val at = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - v.measuredWidth else x
                v.layout(at, y, at + v.measuredWidth, y + v.measuredHeight)
            }
        }
    }
}
