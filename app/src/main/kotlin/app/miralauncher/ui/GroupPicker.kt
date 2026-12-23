package app.miralauncher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.ListView
import app.miralauncher.R
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import java.text.Collator

/** A checklist of drawer tabs and folders. Tabs come first, then folders by name; an icon tells them apart. */
object GroupPicker {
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
    fun list(c: Context, groups: List<Group>, then: ((Group, Boolean, List<Group>, (Group, Boolean) -> Unit) -> Unit)? = null, ticked: (Group) -> Boolean): Pair<ListView, () -> List<Pair<Group, Boolean>>> {
        val all = sorted(groups)
        val on = BooleanArray(all.size) { ticked(all[it]) }
        val list = ListView(c).apply {
            id = R.id.group_list; divider = null; setPadding(0, c.dp(10), 0, 0); clipToPadding = false; choiceMode = ListView.CHOICE_MODE_MULTIPLE
            adapter = object : ArrayAdapter<Group>(c, android.R.layout.simple_list_item_multiple_choice, all) {
                override fun getView(i: Int, old: View?, parent: ViewGroup): View = (super.getView(i, old, parent) as CheckedTextView).apply {
                    val g = all[i]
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
                on[i] = isItemChecked(i)
                then?.invoke(all[i], on[i], all.filterIndexed { n, _ -> on[n] }) { g, v -> all.indexOf(g).let { n -> on[n] = v; setItemChecked(n, v) } }
            }
        }
        return list to { all.mapIndexed { i, g -> g to on[i] } }
    }
}
