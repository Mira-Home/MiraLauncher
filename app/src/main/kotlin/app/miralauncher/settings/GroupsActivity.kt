package app.miralauncher.settings

import android.app.Activity
import android.app.Dialog
import android.content.Context
import app.miralauncher.LongScreenshots
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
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
import app.miralauncher.ui.EditCard
import app.miralauncher.ui.GroupPicker
import app.miralauncher.ui.Undo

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
    private val undo by lazy { activity?.let(::Undo) }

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
            if (type == GroupType.TAB) {
                val on = App.of(c).prefs[P.drawerTabs]
                cat.addPreference(SwitchPreferenceCompat(c).apply { title = str(R.string.show_tabs); isPersistent = false; isChecked = on; setIcon(R.drawable.ic_tab); isIconSpaceReserved = true; setOnPreferenceChangeListener { _, v -> App.of(c).prefs[P.drawerTabs] = v as Boolean; view?.post(::reload); true } })
                if (!on) continue
            }
            val all = GroupPicker.sorted(store.groups)
            all.filter { (it.type == GroupType.FOLDER) == (type == GroupType.FOLDER) }.forEach { g ->
                val inside = all.filter { it.type == GroupType.FOLDER && g.ref in it.apps }.joinToString { it.title }
                val n = g.subfolders.size; val called = GroupPicker.name(c, g); val told = called != g.title // its name says where it is
                row(cat, called, if (g.type == GroupType.ALL_APPS) str(R.string.all_apps) else listOfNotNull(count(R.plurals.n_apps, g.apps.size - n), if (n > 0) count(R.plurals.n_folders, n) else null, if (inside.isEmpty() || told) null else str(R.string.inside_folders, inside), if (!told && g.type == GroupType.FOLDER && g.ref in App.of(c).prefs[P.drawerHide]) str(R.string.not_in_main) else null).joinToString(" · "), GroupPicker.icon(g)) { edit(g) }
            }
            row(cat, if (type == GroupType.TAB) str(R.string.add_tab) else str(R.string.add_folder), null, R.drawable.ic_plus) {
                edit(Group(0, "", type, (store.groups.maxOfOrNull { it.order } ?: 0) + 1, hideFromAll = type == GroupType.FOLDER))
            }
        }
    }

    /** Where the icon goes that the picker comes back with. */
    private var pendingIcon: ((ByteArray?) -> Unit)? = null
    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> pendingIcon?.let { f -> pendingIcon = null; if (r.resultCode == Activity.RESULT_OK) f(r.data?.getByteArrayExtra(PickerActivity.RESULT_ICON)) } }

    private fun edit(g: Group) {
        val c = ctx; val app = App.of(c); val new = g.id == 0L; val folder = g.type == GroupType.FOLDER
        val b = Question(c); val e = EditCard(b.context, c.screen?.shades?.bar?.ground ?: b.context.colorOf(android.R.attr.colorBackgroundFloating))
        var apps = g.apps; var icon = g.icon; var hides = g.hideFromAll; val was = new || app.inMain(g); var main = was; var sorted = g.sorted
        e.look = { if (folder) folderPicture(c, if (sorted) apps.sortedWith(compareBy(app.apps.byName) { app.apps.find(it)?.label.orEmpty() }) else apps, icon) else null }
        fun changeIcon() { pendingIcon = { icon = it; e.show() }; if (isAdded && !isStateSaved) pick.launch(PickerActivity.icon(c, now = icon)) }
        val name = e.head(g.title, null, R.string.name_hint, ::changeIcon)
        if (folder) e.row(R.drawable.ic_picture, str(R.string.change_icon)) { changeIcon() }
        if (g.type != GroupType.ALL_APPS) {
            fun chosen(folders: Boolean) = apps.count { (Group.refId(it) != null) == folders }
            fun apps() = count(R.plurals.n_apps, chosen(false))
            fun folders() = count(R.plurals.n_folders, chosen(true))
            // Folders, and apps that are not installed right now, are not in the checklist and must survive it.
            e.row(R.drawable.ic_page_drawer, str(R.string.choose_apps), apps()) { v -> Pickers.apps(c, str(R.string.choose_apps), apps) { picked ->
                val listed = app.apps.all.map { it.key }.toSet()
                apps = apps.filter { it !in listed || it in picked } + picked.filter { it !in apps }; v.text = apps(); e.show()
            } }
            val tree = GroupTree(store.groups)
            val able = store.groups.filter { it.type == GroupType.FOLDER && it !== g && (new || !tree.wouldLoop(g.id, it.id)) }
            if (able.isNotEmpty()) e.row(R.drawable.ic_folders, str(R.string.folders_inside), folders()) { v ->
                val (list, result) = GroupPicker.list(c, able) { it.ref in apps }
                Question(c).setTitle(str(R.string.folders_inside)).setView(list).setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok) { _, _ ->
                    for ((f, on) in result()) apps = if (!on) apps - f.ref else if (f.ref in apps) apps else apps + f.ref
                    v.text = folders(); e.show()
                }.show()
            }
            e.apart()
            if (folder) e.switch(str(R.string.show_in_main), main, R.id.in_main) { main = it }
            e.switch(str(R.string.hide_from_main), hides) { hides = it }
            if (folder) e.switch(str(R.string.sort_by_name), sorted) { sorted = it; e.show() }
        }
        // As the drawer has them, which is not how folders are listed here.
        val same = store.groups.filter { (it.type == GroupType.FOLDER) == folder }
        fun swap(d: Int) {
            val o = same.getOrNull(same.indexOf(g) + d) ?: return
            // Imported groups can share an order value, so renumber before swapping.
            store.groups.toList().forEachIndexed { i, x -> x.order = i }
            val t = g.order; g.order = o.order; o.order = t; store.groups.toList().forEach(store::save); reload()
            if (folder) Toast.makeText(c, "${str(R.string.action_app_drawer)}: ${g.title}, ${o.title}", Toast.LENGTH_SHORT).show()
        }
        var d: Dialog? = null
        // Folders among the apps go by name.
        if (!new && same.first() !== g && (!folder || app.prefs.let { p -> p[P.drawerFoldersFirst] || p[P.drawerSort] != "NAME" })) { e.apart(); e.row(R.drawable.ic_swipe_up, str(R.string.move_earlier)) { d?.dismiss(); swap(-1) } }
        b.setView(e.view).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.save)) { _, _ ->
            g.title = name.text.toString().trim().ifEmpty { str(R.string.unnamed) }; g.apps = apps; g.icon = icon; g.hideFromAll = hides && g.type != GroupType.ALL_APPS; g.sorted = sorted; store.save(g)
            if (new) app.forgetPlace(g)
            if (folder && main != was) app.putInMain(g, main)
            reload()
        }
        if (!new && g.type != GroupType.ALL_APPS) b.setNeutralButton(str(R.string.delete)) { _, _ ->
            // Whatever else shows this folder lets go of it as well, so all of that comes back together.
            val before = store.snapshot(app.prefs); app.forgetPlace(g); store.delete(g); reload()
            undo?.offer(str(R.string.removed_x, g.title)) { store.apply(before, app.prefs, layout = true, drawer = true, settings = false); reload() }
        }
        d = b.show().also { it.window?.setTitle(if (new) str(if (folder) R.string.add_folder else R.string.add_tab) else str(R.string.edit)) } // It is read out, though not shown.
    }
}
