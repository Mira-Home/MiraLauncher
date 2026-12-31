package app.miralauncher.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.str

/** What the menu beside the tabs or the search bar of the app drawer can have. */
enum class DrawerEntry(@StringRes val label: Int, @DrawableRes val symbol: Int, val act: (LauncherActivity) -> Unit) {
    DRAWER(R.string.drawer_settings, R.drawable.ic_page_drawer, { it.openSettings("drawer") }),
    GROUPS(R.string.tabs_and_folders, R.drawable.ic_folders, { it.startActivity(android.content.Intent(it, GroupsActivity::class.java)) }),
    SETTINGS(R.string.menu_settings, R.drawable.ic_settings, { it.openSettings(null) }),
    NEW(R.string.new_folder_or_tab, R.drawable.ic_plus, { it.addGroup() }),
    HIDDEN(R.string.hidden_apps, R.drawable.ic_hide, { l -> l.startActivity(android.content.Intent(l, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "drawer").putExtra(SettingsScreen.EXTRA_FIND, l.str(R.string.hidden_apps))) }),
    SEARCH(R.string.search, R.drawable.ic_search, { it.openSearch() }),
    STORE(R.string.app_store, R.drawable.ic_store, { it.actions.openStore() });

    /** What it is called now: without tabs, there is only a folder to make. */
    @StringRes fun called(p: Prefs) = if (this == NEW && !p[P.drawerTabs]) R.string.add_folder else label

    companion object {
        /** All of them in the order of the user, and whether each is used. Those that this order does not know yet are not. */
        fun all(p: Prefs): List<Pair<DrawerEntry, Boolean>> {
            val set = p[P.drawerEntries].split(' ').mapNotNull { s -> entries.firstOrNull { it.name == s.removePrefix("-") }?.let { it to !s.startsWith("-") } }.distinctBy { it.first }
            return set + (entries - set.map { it.first }.toSet()).map { it to false }
        }
        fun used(p: Prefs) = all(p).filter { it.second }.map { it.first }
        fun write(all: List<Pair<DrawerEntry, Boolean>>) = all.joinToString(" ") { (e, on) -> if (on) e.name else "-" + e.name }
    }
}
