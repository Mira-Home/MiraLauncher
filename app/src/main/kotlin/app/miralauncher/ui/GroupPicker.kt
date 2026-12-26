package app.miralauncher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.LinearLayout
import android.widget.ListView
import app.miralauncher.R
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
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

    fun icon(g: Group) = if (g.type == GroupType.FOLDER) R.drawable.ic_folder else R.drawable.ic_tab

    /**
     * The list for a dialog, and what tells which groups are ticked in it. After a tap, [then] gets the group, whether it is ticked now,
     * and a way to tick others along with it.
     */
    fun list(c: Context, groups: List<Group>, then: ((Group, Boolean, List<Group>, (Group, Boolean) -> Unit) -> Unit)? = null, ticked: (Group) -> Boolean): Pair<View, () -> List<Pair<Group, Boolean>>> {
        val all = sorted(groups)
        val on = BooleanArray(all.size) { ticked(all[it]) }
        val shown = all.toMutableList()
        val list = FadingList(c).apply {
            id = R.id.group_list; divider = null; setPadding(0, c.dp(10), 0, 0); clipToPadding = false; choiceMode = ListView.CHOICE_MODE_MULTIPLE
            adapter = object : ArrayAdapter<Group>(c, android.R.layout.simple_list_item_multiple_choice, shown) {
                override fun getView(i: Int, old: View?, parent: ViewGroup): View = (super.getView(i, old, parent) as CheckedTextView).apply {
                    val g = shown[i]
                    text = g.title; textSize = 16f; compoundDrawablePadding = c.dp(14); setPaddingRelative(c.dp(20), 0, c.dp(20), 0); minHeight = c.dp(58); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END
                    setCheckMarkDrawable(R.drawable.ic_check)
                    val pic = c.getDrawable(icon(g))!!.mutate().apply { setTintList(ColorStateList.valueOf(currentTextColor and 0xB3FFFFFF.toInt())) }
                    // On a pale round tile, as in the settings.
                    val tile = LayerDrawable(arrayOf(Look.rounded(currentTextColor and 0x14FFFFFF, c.dp(20).toFloat()), pic)).apply { setLayerSize(0, c.dp(38), c.dp(38)); setLayerInset(1, c.dp(7), c.dp(7), c.dp(7), c.dp(7)) }
                    setCompoundDrawablesRelativeWithIntrinsicBounds(tile, null, null, null)
                    // The icon is not read out, so say what a tab is.
                    contentDescription = if (g.type == GroupType.FOLDER) g.title else c.getString(R.string.tab_suffix, g.title)
                }
            }
            all.indices.forEach { setItemChecked(it, on[it]) }
            setOnItemClickListener { _, _, i, _ ->
                val n = all.indexOf(shown[i]); on[n] = isItemChecked(i)
                then?.invoke(all[n], on[n], all.filterIndexed { k, _ -> on[k] }) { g, v -> on[all.indexOf(g)] = v; shown.indexOf(g).let { k -> if (k >= 0) setItemChecked(k, v) } }
            }
        }
        val view = if (all.size < SEARCH_FROM) list else LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; isFocusableInTouchMode = true // so that the keyboard waits for a tap
            addView(searchField(c, c.str(R.string.search)) { q ->
                shown.clear(); shown += if (q.isBlank()) all else all.filter { Match.score(it.title, q) > 0 }
                (list.adapter as ArrayAdapter<*>).notifyDataSetChanged(); shown.forEachIndexed { i, g -> list.setItemChecked(i, on[all.indexOf(g)]) }
            }, LinearLayout.LayoutParams(-1, c.dp(48)).apply { setMargins(c.dp(16), c.dp(12), c.dp(16), 0) })
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f).apply { height = minOf(all.size * c.dp(58) + c.dp(10), resources.displayMetrics.heightPixels / 2); weight = 0f })
        }
        return view to { all.mapIndexed { i, g -> g to on[i] } }
    }
}
