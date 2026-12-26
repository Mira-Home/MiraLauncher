package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.MenuEntry
import app.miralauncher.ui.MenuRow
import app.miralauncher.ui.NameText
import app.miralauncher.ui.PopupMenu
import app.miralauncher.ui.dp
import kotlin.math.min

/** The long-press menu above an app, with everything it can have now: on the home screen, or in the [drawer]. */
@SuppressLint("ViewConstructor")
class MenuSample(c: Context) : Sample(c) {
    var drawer = false; set(v) { if (field != v) { field = v; fill() } }
    /** An app that has shortcuts of its own, if Mira may see them: only the home app may. */
    private val shown = app.sampleApps().let { all -> all.asSequence().map { it to app.apps.shortcuts(it.component.packageName, it.profile).take(2) }.firstOrNull { it.second.size == 2 } ?: all.firstOrNull()?.let { it to emptyList() } }

    /** Only so that there is a handle, as there is where icons can be moved. */
    private val held: (View) -> Unit = {}

    override fun fill() {
        val p = app.prefs; val look = Look(context, p); val s = if (drawer) look.drawerCell(context) else look.desktop(context)
        removeAllViews(); over = if (drawer) look.patch(look.drawer, look.drawer, radius) else null; part = .3f
        val rows = rows(); val stage = Stage(context)
        if (rows.isNotEmpty()) stage.addView(PopupMenu(context, look, if (drawer) look.seen(look.drawer) else null, rows, resources.displayMetrics.widthPixels - dp(16)) {}.still())
        stage.addView(IconView(context, s).apply { alone = true; icon = shown?.first?.let(app.icons::of) ?: app.icons.example(0) }, LayoutParams(s.iconSize, s.iconSize))
        addView(stage, LayoutParams(-1, -1))
    }

    private fun rows(): List<MenuRow> {
        val p = app.prefs; val on = p[if (drawer) P.popupItemsDrawer else P.popupItems]
        return MenuEntry.here.filter { it.isIn(drawer) && it.name in on }.flatMap { e ->
            when (e) {
                MenuEntry.NOTIFICATIONS -> listOf(MenuRow(str(R.string.sample_notice)) {})
                MenuEntry.SHORTCUTS -> if (p[P.popupGroup]) listOf(MenuRow(context.count(R.plurals.n_shortcuts, 2)) {}) else List(2) { i ->
                    val own = shown?.second?.getOrNull(i)?.let { x -> Launchable.Shortcut(x.`package`, x.id, shown.first.profile, (x.shortLabel ?: x.id).toString()) }
                    MenuRow(own?.label ?: str(R.string.example), own?.let(app.icons::of) ?: app.icons.example(i), drag = held.takeIf { !p[P.desktopLock] }) {}
                }
                else -> listOf(MenuRow(str(e.label), symbol = e.symbol, line = e.line) {})
            }
        }
    }

    /** The app is partly below the edge, so that the menu has the more room. If that is still too little, all of it is shown smaller. */
    private class Stage(c: Context) : ViewGroup(c) {
        init { clipChildren = false }
        override fun onMeasure(w: Int, h: Int) {
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
            fun just(x: Int) = MeasureSpec.makeMeasureSpec(x, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) getChildAt(i).let { v -> v.measure(just(v.layoutParams.width), just(v.layoutParams.height)) }
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val wide = r - l; val high = b - t; val icon = getChildAt(childCount - 1) ?: return; val top = high - icon.measuredHeight * 5 / 8
            icon.layout((wide - icon.measuredWidth) / 2, top, (wide + icon.measuredWidth) / 2, top + icon.measuredHeight)
            if (childCount > 1) getChildAt(0).run {
                val x = (wide - measuredWidth) / 2; val y = top - dp(2) - measuredHeight; layout(x, y, x + measuredWidth, y + measuredHeight)
                pivotX = measuredWidth / 2f; pivotY = measuredHeight.toFloat()
                scaleX = min(1f, min((wide - dp(20)) / measuredWidth.toFloat(), (top - dp(6)) / measuredHeight.toFloat())); scaleY = scaleX
            }
        }
    }
}

/** An entry of that menu, with a box for each place where it can be. Without an entry it is the line above them, which says which box is which and whose menu is shown. */
class EntryRow(c: Context, private val entry: MenuEntry?, private val sample: MenuSample?, private val picked: () -> Unit) : Preference(c) {
    private val app = App.of(c)
    init { layoutResource = R.layout.sample; isSelectable = false; title = entry?.let { c.str(it.title) } }

    override fun onBindViewHolder(h: PreferenceViewHolder) { super.onBindViewHolder(h); (h.itemView as ViewGroup).run { removeAllViews(); addView(line(), FrameLayout.LayoutParams(-1, -2)) } }

    fun line(): View {
        // With little room, or large letters, the names need what the symbols would take.
        val c = context; val large = c.resources.configuration.fontScale; val tight = c.resources.configuration.screenWidthDp / large < 320; val column = c.dp(if (tight) (large * 64).coerceIn(72f, 100f) else 76)
        return LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(c.dp(16), 0, c.dp(4), 0); minimumHeight = c.dp(if (entry == null) 40 else 48)
            if (entry != null) {
                if (!tight) addView(ImageView(c).apply { setImageResource(entry.symbol); imageTintList = android.content.res.ColorStateList.valueOf(c.colorOf(android.R.attr.textColorSecondary)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(c.dp(24), c.dp(24)).apply { marginEnd = c.dp(20) })
                addView(NameText(c, 16f, wrap = true).apply { text = title; maxLines = 3; gravity = Gravity.START or Gravity.CENTER_VERTICAL; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; setTextColor(c.colorOf(android.R.attr.textColorPrimary)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(0, -2, 1f))
            } else addView(View(c), LinearLayout.LayoutParams(0, 1, 1f))
            for (drawer in listOf(false, true)) addView(if (entry == null) heading(drawer) else if (entry.isIn(drawer)) tick(entry, drawer) else View(c), LinearLayout.LayoutParams(column, if (entry == null) -2 else c.dp(48)))
        }
    }

    private fun place(drawer: Boolean) = context.str(if (drawer) R.string.action_app_drawer else R.string.page_home)

    private fun heading(drawer: Boolean) = NameText(context, 12f).apply {
        text = context.str(if (drawer) R.string.column_drawer else R.string.column_home); maxLines = 3; setPadding(dp(1), dp(6), dp(1), dp(6)); val on = sample != null && sample.drawer == drawer
        setTextColor(context.colorOf(if (on) androidx.appcompat.R.attr.colorAccent else android.R.attr.textColorSecondary)); if (on) setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = Look.pressable(0, dp(8).toFloat()); setOnClickListener { show(drawer) }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** As wide as its column and as high as its line, so that it is easily touched. */
    private fun tick(e: MenuEntry, drawer: Boolean) = FrameLayout(context).apply {
        val set = if (drawer) P.popupItemsDrawer else P.popupItems
        val box = AppCompatCheckBox(context).apply { isClickable = false; isFocusable = false; background = null; minWidth = 0; minimumWidth = 0; isChecked = e.name in app.prefs[set]; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); background = Look.pressable(0, dp(8).toFloat())
        id = if (drawer) R.id.entry_drawer else R.id.entry_home; contentDescription = context.str(R.string.name_and_value, place(drawer), title.toString())
        ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfoCompat) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = CheckBox::class.java.name; n.isCheckable = true; n.setChecked(if (box.isChecked) AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE else AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE) }
        })
        setOnClickListener { box.isChecked = !box.isChecked; app.prefs[set] = if (box.isChecked) app.prefs[set] + e.name else app.prefs[set] - e.name; show(drawer) }
    }

    /** What is chosen for the one place is shown in the menu of that one. */
    private fun show(drawer: Boolean) { if (sample != null && sample.drawer != drawer) { sample.drawer = drawer; picked() } }
}
