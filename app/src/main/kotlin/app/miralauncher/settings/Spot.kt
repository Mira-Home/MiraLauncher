package app.miralauncher.settings

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.widget.AppCompatRadioButton
import androidx.preference.ListPreference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.ui.BadgeLook
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** At which corner badges are, chosen around an app that has one. What draws the real ones draws this one too, so that it follows whatever else is chosen for them. */
class Spot(c: Context) : ListPreference(c), SharedPreferences.OnSharedPreferenceChangeListener {
    private val app = App.of(c); private var around: Around? = null
    private val again: () -> Unit = { around?.show(sample()) }; private val moved: (Set<Bitmap>) -> Unit = { app.icons.late += it; again() }
    init { layoutResource = R.layout.shelf; isSelectable = false }

    override fun onClick() = Unit
    override fun onAttached() { super.onAttached(); app.prefs.sp.registerOnSharedPreferenceChangeListener(this); app.icons.watchers += again; app.icons.movers += moved }
    override fun onDetached() { app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this); app.icons.watchers -= again; app.icons.movers -= moved; around = null; super.onDetached() }
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) = again()

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val box = h.itemView as ViewGroup; box.removeAllViews(); val name = title
        val corners = Around(context).apply { show(sample()) }; around = corners; val all = ArrayList<RadioButton>()
        // In the order in which they are read, from the top.
        for (id in listOf("TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT")) all += AppCompatRadioButton(context).apply {
            tag = id; contentDescription = entries[entryValues.indexOf(id)]; isChecked = id == value; minWidth = 0; minHeight = 0; minimumWidth = 0; minimumHeight = 0
            // The button itself is at the outer end, whichever way the language is read.
            gravity = if (id.startsWith("TOP")) Gravity.TOP else Gravity.BOTTOM; layoutDirection = if (id.endsWith("LEFT")) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
            setOnClickListener { if (id != value && callChangeListener(id)) value = id; all.forEach { it.isChecked = it.tag == value } }
        }
        all.forEach(corners::addView)
        box.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, context.dp(4), 0, context.dp(8))
            addView(TextView(context).apply { text = name; textSize = 16f; setTextColor(context.colorOf(android.R.attr.textColorPrimary)); setPadding(0, 0, 0, context.dp(8)) })
            addView(corners, LinearLayout.LayoutParams(-1, -2))
        })
    }

    private fun sample(): IconView { val p = app.prefs; val s = Look(context, p).desktop(context); return IconView(context, s).apply {
        alone = true; isClickable = false; isFocusable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        icon = app.sampleApps().firstOrNull()?.let(app.icons::of) ?: app.icons.example(0); val look = BadgeLook.of(p, icon); badge = 3; badgeLook = look
        if (look.style == "DYNAMIC") badgeIcon = context.getDrawable(R.drawable.ic_bell)?.mutate()?.apply { setTint(look.text) }
        // Larger than on the home screen, all in proportion.
        scaleX = context.dp(ICON) / s.iconSize.toFloat(); scaleY = scaleX
    } }

    /** The app in the middle, and at each of its corners a button that can be touched as far as to the middle of the app. */
    private class Around(c: Context) : ViewGroup(c) {
        init { clipChildren = false }
        fun show(v: IconView) { if (getChildAt(0) is IconView) removeViewAt(0); addView(v, 0) }

        override fun onMeasure(w: Int, h: Int) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(HIGH)); fun just(x: Int) = MeasureSpec.makeMeasureSpec(x, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) getChildAt(i).let { v -> if (v is IconView) v.measure(just(v.style.iconSize), just(v.style.iconSize)) else v.measure(just(dp(WIDE / 2)), just(dp(HIGH / 2))) }
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val mid = (r - l) / 2; val high = (b - t) / 2
            for (i in 0 until childCount) getChildAt(i).run {
                val id = tag as? String; val x = if (id == null) mid - measuredWidth / 2 else if (id.endsWith("LEFT")) mid - measuredWidth else mid; val y = if (id == null) high - measuredHeight / 2 else if (id.startsWith("TOP")) 0 else high
                layout(x, y, x + measuredWidth, y + measuredHeight)
            }
        }
    }

    private companion object { /** In dp. */ const val WIDE = 164; const val HIGH = 132; const val ICON = 88 }
}
