package app.miralauncher.model

import app.miralauncher.App

/** The groups that the drawer shows. With tabs switched off, a tab neither shows nor hides anything. */
fun App.shownGroups() = if (prefs[P.drawerTabs]) store.groups else store.groups.filter { it.type != GroupType.TAB }

/** Whether the main list of the drawer shows this folder. */
fun App.inMain(g: Group) = GroupTree(shownGroups()).top(prefs[P.drawerKeep], prefs[P.drawerAway], prefs[P.drawerHide]).any { it.id == g.id }

/** Shows a folder in the main list, wherever else it may be, or hides it from there. */
fun App.putInMain(g: Group, on: Boolean) {
    prefs[P.drawerHide] = if (on) prefs[P.drawerHide] - g.ref else prefs[P.drawerHide] + g.ref
    prefs[P.drawerKeep] = if (on && store.groups.any { it.type != GroupType.ALL_APPS && (it.type == GroupType.FOLDER || it.hideFromAll) && g.ref in it.apps }) prefs[P.drawerKeep] + g.ref else prefs[P.drawerKeep] - g.ref
    if (on) prefs[P.drawerAway] = prefs[P.drawerAway] - g.ref
}

/** A folder that is gone leaves nothing behind for a later one that happens to get its number. */
fun App.forgetPlace(g: Group) = listOf(P.drawerHide, P.drawerKeep, P.drawerAway).forEach { prefs[it] = prefs[it] - g.ref }
