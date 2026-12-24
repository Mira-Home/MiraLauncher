package app.miralauncher.settings

import android.content.Context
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
        val row = LinearLayout(context).apply { isBaselineAligned = false }; val round = context.dp(20).toFloat()
        entries.forEachIndexed { i, words ->
            val id = entryValues[i].toString(); val on = id == value
            row.addView(NameText(context, 14f).apply {
                text = words; isSelected = on; tag = id; maxLines = 2; minHeight = context.dp(48); setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
                background = Look.pressable(if (on) accent else ColorUtils.setAlphaComponent(ink, 0x14), round); setTextColor(if (on) Look.textOn(accent) else ink)
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = RadioButton::class.java.name; n.isCheckable = true; setChecked(n, on) }
                }
                if (quiet) contentDescription = "$name: $words"
                setOnClickListener { if (id != value && callChangeListener(id)) { value = id; notifyChanged() } }
            }, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i > 0) marginStart = context.dp(6) })
        }
        all.addView(row, LinearLayout.LayoutParams(-1, -2)); box.addView(all)
    }
}
