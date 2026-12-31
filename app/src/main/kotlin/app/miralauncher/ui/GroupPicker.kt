package app.miralauncher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.P
import app.miralauncher.model.inMain
import app.miralauncher.settings.colorOf
import app.miralauncher.str
import java.text.Collator

/** A checklist of drawer tabs and folders. Tabs come first, then folders by name; an icon tells them apart. */
object GroupPicker {
    /** Fewer are found at a glance. */
    private const val SEARCH_FROM = 8

    fun sorted(groups: List<Group>): List<Group> {
        val names = Collator.getInstance()
        val (folders, tabs) = groups.partition { it.type == GroupType.FOLDER }
        return tabs.sortedBy { it.order } + folders.sortedWith { a, b -> names.compare(a.title, b.title) }
    }

    fun icon(g: Group, tabs: Boolean = true) = if (g.type == GroupType.FOLDER) R.drawable.ic_folder else if (tabs) R.drawable.ic_tab else R.drawable.ic_page_drawer

    /** What a list calls [g]. If other folders have the same name and it is not on the main list, that says where it is. */
    fun name(c: Context, g: Group): String {
        val app = App.of(c); val all = app.store.groups
        if (g.type != GroupType.FOLDER || g.id == 0L || all.none { it !== g && it.id != g.id && it.type == GroupType.FOLDER && it.title.equals(g.title, true) } || app.inMain(g)) return g.title
        val at = sorted(all).filter { it.type != GroupType.ALL_APPS && g.ref in it.apps }.map { it.title }.distinct()
        return c.str(R.string.name_at, g.title, if (at.isEmpty()) c.str(R.string.not_in_main) else at.joinToString())
    }

    /**
     * The list for a dialog, and what tells which groups are ticked in it. After a tap, [then] gets the group, whether it is ticked now,
     * and a way to tick others along with it. [make] asks the user for a new group, which the list then has, ticked. It is up to the caller to save it.
     */
    fun list(c: Context, groups: List<Group>, then: ((Group, Boolean, List<Group>, (Group, Boolean) -> Unit) -> Unit)? = null, make: (((Group) -> Unit) -> Unit)? = null, ticked: (Group) -> Boolean): Pair<View, () -> List<Pair<Group, Boolean>>> {
        val tabs = App.of(c).prefs[P.drawerTabs] // without any, the main list is no tab either
        class Line(val g: Group, var on: Boolean, val name: String)
        val all = sorted(groups).mapTo(ArrayList()) { Line(it, ticked(it), name(c, it)) }
        val shown = all.toMutableList()
        val list = FadingList(c).apply {
            id = R.id.group_list; divider = null; setPadding(0, c.dp(10), 0, 0); clipToPadding = false; choiceMode = ListView.CHOICE_MODE_MULTIPLE
            adapter = object : ArrayAdapter<Any>(c, android.R.layout.simple_list_item_multiple_choice, shown as List<Any>) {
                override fun getItem(i: Int): Any = shown[i].g
                override fun getView(i: Int, old: View?, parent: ViewGroup): View = (super.getView(i, old, parent) as CheckedTextView).apply {
                    val x = shown[i]; text = x.name; dress(this, icon(x.g, tabs)); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END; setCheckMarkDrawable(R.drawable.ic_check)
                    // The icon is not read out, so say what a tab is.
                    contentDescription = if (x.g.type == GroupType.FOLDER || !tabs) x.name else c.getString(R.string.tab_suffix, x.name)
                }
            }
        }
        fun ticks() = shown.forEachIndexed { i, x -> list.setItemChecked(i, x.on) }
        fun tell(x: Line) = then?.invoke(x.g, x.on, all.filter { it.on }.map { it.g }) { g, v -> all.firstOrNull { it.g === g }?.let { o -> o.on = v; shown.indexOf(o).let { k -> if (k >= 0) list.setItemChecked(k, v) } } }
        ticks()
        list.setOnItemClickListener { _, _, i, _ -> val x = shown[i]; x.on = list.isItemChecked(i); tell(x) }
        val result = { all.map { it.g to it.on } }
        if (all.size < SEARCH_FROM && make == null) return list to result
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; isFocusableInTouchMode = true } // so that the keyboard waits for a tap
        fun high() = minOf(all.size * c.dp(58) + c.dp(10), c.resources.displayMetrics.heightPixels / 2)
        val field = if (all.size < SEARCH_FROM) null else searchField(c, c.str(R.string.search)) { q ->
            shown.clear(); shown += if (q.isBlank()) all else all.filter { Match.score(it.name, q) > 0 }
            (list.adapter as ArrayAdapter<*>).notifyDataSetChanged(); ticks()
        }.also { box.addView(it, LinearLayout.LayoutParams(-1, c.dp(48)).apply { setMargins(c.dp(16), c.dp(12), c.dp(16), 0) }) }
        if (make != null) box.addView(TextView(c).apply {
            id = R.id.group_new; text = c.str(if (tabs) R.string.new_folder_or_tab else R.string.add_folder); setTextColor(c.colorOf(android.R.attr.textColorPrimary)); gravity = Gravity.CENTER_VERTICAL; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; dress(this, R.drawable.ic_plus)
            background = Look.pressable(0, 0f)
            setOnClickListener { make { g ->
                val x = Line(g, true, g.title); all += x; sorted(all.map { it.g }).let { o -> all.sortBy { l -> o.indexOfFirst { it === l.g } } }
                field?.setText(""); shown.clear(); shown += all; (list.adapter as ArrayAdapter<*>).notifyDataSetChanged(); ticks(); tell(x)
                list.layoutParams = list.layoutParams.apply { height = high() }; list.post { list.setSelection(shown.indexOf(x)) }
            } }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(8) })
        box.addView(list, LinearLayout.LayoutParams(-1, high()))
        return box to result
    }

    /** A line of the list, with its icon on a pale round tile, as in the settings. */
    private fun dress(v: TextView, icon: Int) = v.run {
        val c = context; textSize = 16f; compoundDrawablePadding = c.dp(14); setPaddingRelative(c.dp(20), 0, c.dp(20), 0); minHeight = c.dp(58)
        val pic = c.getDrawable(icon)!!.mutate().apply { setTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(currentTextColor, 0xB3))) }
        val tile = LayerDrawable(arrayOf(Look.rounded(ColorUtils.setAlphaComponent(currentTextColor, 0x14), c.dp(20).toFloat()), pic)).apply { setLayerSize(0, c.dp(38), c.dp(38)); setLayerInset(1, c.dp(7), c.dp(7), c.dp(7), c.dp(7)) }
        setCompoundDrawablesRelativeWithIntrinsicBounds(tile, null, null, null)
    }
}
