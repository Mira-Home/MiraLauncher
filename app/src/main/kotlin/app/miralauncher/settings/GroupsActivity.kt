package app.miralauncher.settings

import android.content.Context
import app.miralauncher.LongScreenshots
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Toast
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.model.Group
import app.miralauncher.model.GroupTree
import app.miralauncher.model.GroupType
import app.miralauncher.model.P
import app.miralauncher.model.forgetPlace
import app.miralauncher.model.inMain
import app.miralauncher.model.putInMain
import app.miralauncher.str
import app.miralauncher.ui.GroupPicker
import app.miralauncher.ui.TextField
import app.miralauncher.ui.dp

/** Editor for drawer tabs and drawer folders. */
class GroupsActivity : ShadedActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fitSystemBars(findViewById(android.R.id.content))
        if (state == null) supportFragmentManager.beginTransaction().replace(android.R.id.content, GroupList()).commit()
    }


    companion object { const val EXTRA_GROUP = "group" }
}

class GroupList : PreferenceFragmentCompat() {
    /** Kept for good, as in [Page]. */
    private lateinit var ctx: Context
    override fun onAttach(c: Context) { ctx = c; super.onAttach(c) }
    private fun str(@StringRes id: Int, vararg a: Any) = ctx.str(id, *a)
    private fun count(@PluralsRes id: Int, n: Int) = ctx.count(id, n)
    private val store get() = App.of(ctx).store

    override fun onCreatePreferences(state: Bundle?, root: String?) {
        reload()
        val id = requireActivity().intent.getLongExtra(GroupsActivity.EXTRA_GROUP, -1)
        if (state == null) store.groups.firstOrNull { it.id == id }?.let(::edit)
    }

    override fun onViewCreated(view: View, state: Bundle?) { super.onViewCreated(view, state); listView.itemAnimator = calm() }

    private fun reload() {
        if (!isAdded) return
        val c = ctx
        val s = emptied()
        fun row(to: androidx.preference.PreferenceGroup, name: String, about: String?, picture: Int, f: () -> Unit) = to.addPreference(Preference(c).apply { title = name; summary = about; setIcon(picture); isIconSpaceReserved = true; setOnPreferenceClickListener { if (this@GroupList.isAdded) f(); true } })
        for ((type, name) in listOf(GroupType.TAB to str(R.string.tabs), GroupType.FOLDER to str(R.string.folders))) {
            val cat = PreferenceCategory(c).apply { title = name; isIconSpaceReserved = false }; s.addPreference(cat)
            val all = GroupPicker.sorted(store.groups)
            all.filter { (it.type == GroupType.FOLDER) == (type == GroupType.FOLDER) }.forEach { g ->
                val inside = all.filter { it.type == GroupType.FOLDER && g.ref in it.apps }.joinToString { it.title }
                val n = g.subfolders.size
                row(cat, g.title, if (g.type == GroupType.ALL_APPS) str(R.string.all_apps) else listOfNotNull(count(R.plurals.n_apps, g.apps.size - n), if (n > 0) count(R.plurals.n_folders, n) else null, if (inside.isEmpty()) null else str(R.string.inside_folders, inside), if (g.type == GroupType.FOLDER && g.ref in App.of(c).prefs[P.drawerHide]) str(R.string.not_in_main) else null).joinToString(" · "), GroupPicker.icon(g)) { edit(g) }
            }
            row(cat, if (type == GroupType.TAB) str(R.string.add_tab) else str(R.string.add_folder), null, R.drawable.ic_plus) {
                edit(Group(0, "", type, (store.groups.maxOfOrNull { it.order } ?: 0) + 1, hideFromAll = type == GroupType.FOLDER))
            }
        }
    }

    private fun edit(g: Group) {
        val c = ctx
        val name = TextField(c).apply { setText(g.title); hint = str(R.string.name_hint); setSingleLine() }
        val hide = CheckBox(c).apply { text = str(R.string.hide_from_main); isChecked = g.hideFromAll }
        val main = CheckBox(c).apply { id = R.id.in_main; text = str(R.string.show_in_main); isChecked = g.id == 0L || App.of(c).inMain(g) }; val was = main.isChecked
        var apps = g.apps
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(22), c.dp(8), c.dp(22), 0); addView(name) }
        if (g.type != GroupType.ALL_APPS) {
            fun chosen(folders: Boolean) = apps.count { (Group.refId(it) != null) == folders }
            box.addView(c.pill(c.str(R.string.choose_apps_n, chosen(false))) {}.apply {
                // Folders, and apps that are not installed right now, are not in the checklist and must survive it.
                setOnClickListener { Pickers.apps(c, str(R.string.choose_apps), apps) { picked ->
                    val listed = App.of(c).apps.all.map { it.key }.toSet()
                    apps = apps.filter { it !in listed || it in picked } + picked.filter { it !in apps }; text = c.str(R.string.choose_apps_n, chosen(false))
                } } })
            val tree = GroupTree(store.groups)
            val able = store.groups.filter { it.type == GroupType.FOLDER && it !== g && (g.id == 0L || !tree.wouldLoop(g.id, it.id)) }
            box.addView(c.pill(c.str(R.string.choose_folders_n, chosen(true))) {}.apply { isEnabled = able.isNotEmpty()
                setOnClickListener {
                    val (list, result) = GroupPicker.list(c, able) { it.ref in apps }
                    Question(c).setTitle(str(R.string.folders_inside)).setView(list).setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok) { _, _ ->
                        for ((f, on) in result()) apps = if (!on) apps - f.ref else if (f.ref in apps) apps else apps + f.ref
                        text = c.str(R.string.choose_folders_n, chosen(true))
                    }.show()
                } })
            box.addView(hide); if (g.type == GroupType.FOLDER) box.addView(main)
        }
        // As the drawer has them, which is not how folders are listed here.
        val same = store.groups.filter { (it.type == GroupType.FOLDER) == (g.type == GroupType.FOLDER) }
        fun swap(d: Int) {
            val o = same.getOrNull(same.indexOf(g) + d) ?: return
            // Imported groups can share an order value, so renumber before swapping.
            store.groups.toList().forEachIndexed { i, x -> x.order = i }
            val t = g.order; g.order = o.order; o.order = t; store.groups.toList().forEach(store::save); reload()
            if (g.type == GroupType.FOLDER) Toast.makeText(c, "${str(R.string.action_app_drawer)}: ${g.title}, ${o.title}", Toast.LENGTH_SHORT).show()
        }
        val b = Question(c).setTitle(if (g.id == 0L) str(R.string.new_group) else g.title).setView(box).setPositiveButton(str(R.string.save)) { _, _ ->
            g.title = name.text.toString().trim().ifEmpty { str(R.string.unnamed) }; g.apps = apps; g.hideFromAll = hide.isChecked && g.type != GroupType.ALL_APPS; val new = g.id == 0L; store.save(g)
            if (new) App.of(c).forgetPlace(g)
            if (g.type == GroupType.FOLDER && main.isChecked != was) App.of(c).putInMain(g, main.isChecked)
            reload()
        }
        if (g.id != 0L) {
            // Folders among the apps go by name.
            val apart = App.of(c).prefs.let { p -> p[P.drawerFoldersFirst] || p[P.drawerSort] != "NAME" }
            if (same.first() !== g && (apart || g.type != GroupType.FOLDER)) b.setNeutralButton(str(R.string.move_earlier)) { _, _ -> swap(-1) }
            if (g.type != GroupType.ALL_APPS) b.setNegativeButton(str(R.string.delete)) { _, _ -> App.of(c).forgetPlace(g); store.delete(g); reload() }
        }
        b.show()
    }
}
