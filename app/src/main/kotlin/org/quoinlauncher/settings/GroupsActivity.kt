package org.quoinlauncher.settings

import android.os.Bundle
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import org.quoinlauncher.App
import org.quoinlauncher.R
import org.quoinlauncher.count
import org.quoinlauncher.model.Group
import org.quoinlauncher.model.GroupTree
import org.quoinlauncher.model.GroupType
import org.quoinlauncher.str
import org.quoinlauncher.ui.dp

/** Editor for drawer tabs and drawer folders. */
class GroupsActivity : AppCompatActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fitSystemBars(findViewById(android.R.id.content))
        if (state == null) supportFragmentManager.beginTransaction().replace(android.R.id.content, GroupList()).commit()
    }

    override fun onStop() { App.of(this).changed(); super.onStop() }

    companion object { const val EXTRA_GROUP = "group" }
}

class GroupList : PreferenceFragmentCompat() {
    private val store get() = App.of(requireContext()).store

    override fun onCreatePreferences(state: Bundle?, root: String?) {
        reload()
        val id = requireActivity().intent.getLongExtra(GroupsActivity.EXTRA_GROUP, -1)
        if (state == null) store.groups.firstOrNull { it.id == id }?.let(::edit)
    }

    private fun reload() {
        val c = requireContext()
        val s = preferenceManager.createPreferenceScreen(c); preferenceScreen = s
        fun row(to: androidx.preference.PreferenceGroup, name: String, about: String?, f: () -> Unit) = to.addPreference(Preference(c).apply { title = name; summary = about; isIconSpaceReserved = false; setOnPreferenceClickListener { f(); true } })
        for ((type, name) in listOf(GroupType.TAB to str(R.string.tabs), GroupType.FOLDER to str(R.string.folders))) {
            val cat = PreferenceCategory(c).apply { title = name; isIconSpaceReserved = false }; s.addPreference(cat)
            store.groups.filter { it.type == type || type == GroupType.TAB && it.type == GroupType.ALL_APPS }.forEach { g ->
                val inside = store.groups.filter { it.type == GroupType.FOLDER && g.ref in it.apps }.joinToString { it.title }
                val n = g.subfolders.size
                row(cat, g.title, if (g.type == GroupType.ALL_APPS) str(R.string.all_apps) else listOfNotNull(count(R.plurals.n_apps, g.apps.size - n), if (n > 0) count(R.plurals.n_folders, n) else null, if (inside.isEmpty()) null else str(R.string.inside_folders, inside)).joinToString(" · ")) { edit(g) }
            }
            row(cat, if (type == GroupType.TAB) str(R.string.add_tab) else str(R.string.add_folder), null) {
                edit(Group(0, "", type, (store.groups.maxOfOrNull { it.order } ?: 0) + 1, hideFromAll = type == GroupType.FOLDER))
            }
        }
    }

    private fun edit(g: Group) {
        val c = requireContext()
        val name = EditText(c).apply { setText(g.title); hint = str(R.string.name_hint); setSingleLine() }
        val hide = CheckBox(c).apply { text = str(R.string.hide_from_main); isChecked = g.hideFromAll }
        var apps = g.apps
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(22), c.dp(8), c.dp(22), 0); addView(name) }
        if (g.type != GroupType.ALL_APPS) {
            fun chosen(folders: Boolean) = apps.count { (Group.refId(it) != null) == folders }
            box.addView(android.widget.Button(c).apply { text = c.str(R.string.choose_apps_n, chosen(false)); isAllCaps = false
                // Folders, and apps that are not installed right now, are not in the checklist and must survive it.
                setOnClickListener { Pickers.apps(c, str(R.string.choose_apps), apps) { picked ->
                    val listed = App.of(c).apps.all.map { it.key }.toSet()
                    apps = apps.filter { it !in listed || it in picked } + picked.filter { it !in apps }; text = c.str(R.string.choose_apps_n, chosen(false))
                } } })
            val tree = GroupTree(store.groups)
            val able = store.groups.filter { it.type == GroupType.FOLDER && it !== g && (g.id == 0L || !tree.wouldLoop(g.id, it.id)) }
            box.addView(android.widget.Button(c).apply { text = c.str(R.string.choose_folders_n, chosen(true)); isAllCaps = false; isEnabled = able.isNotEmpty()
                setOnClickListener {
                    val on = BooleanArray(able.size) { able[it].ref in apps }
                    AlertDialog.Builder(c).setTitle(str(R.string.folders_inside)).setMultiChoiceItems(able.map { it.title }.toTypedArray(), on) { _, i, v -> on[i] = v }
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            able.forEachIndexed { i, f -> apps = if (!on[i]) apps - f.ref else if (f.ref in apps) apps else apps + f.ref }
                            text = c.str(R.string.choose_folders_n, chosen(true))
                        }.setNegativeButton(android.R.string.cancel, null).show()
                } })
            box.addView(hide)
        }
        fun swap(d: Int) {
            val same = store.groups.filter { (it.type == GroupType.FOLDER) == (g.type == GroupType.FOLDER) }
            val o = same.getOrNull(same.indexOf(g) + d) ?: return
            // Imported groups can share an order value, so renumber before swapping.
            store.groups.toList().forEachIndexed { i, x -> x.order = i }
            val t = g.order; g.order = o.order; o.order = t; store.groups.toList().forEach(store::save); reload()
        }
        val b = AlertDialog.Builder(c).setTitle(if (g.id == 0L) str(R.string.new_group) else g.title).setView(box).setPositiveButton(str(R.string.save)) { _, _ ->
            g.title = name.text.toString().trim().ifEmpty { str(R.string.unnamed) }; g.apps = apps; g.hideFromAll = hide.isChecked && g.type != GroupType.ALL_APPS; store.save(g); reload()
        }
        if (g.id != 0L) {
            b.setNeutralButton(str(R.string.move_earlier)) { _, _ -> swap(-1) }
            if (g.type != GroupType.ALL_APPS) b.setNegativeButton(str(R.string.delete)) { _, _ -> store.delete(g); reload() }
        }
        b.show()
    }
}
