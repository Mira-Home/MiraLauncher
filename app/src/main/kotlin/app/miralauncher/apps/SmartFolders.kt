package app.miralauncher.apps

import android.content.pm.ApplicationInfo
import app.miralauncher.App
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType

/** Sorts apps into ordinary drawer folders by the category each app gives itself. What the user has already filed stays where it is. */
object SmartFolders {
    private fun title(app: App, e: AppEntry): String? = e.info.applicationInfo.category.takeIf { it != ApplicationInfo.CATEGORY_UNDEFINED }?.let { ApplicationInfo.getCategoryTitle(app, it)?.toString() }

    private fun filed(app: App): Set<String> = app.store.groups.filter { it.type != GroupType.ALL_APPS }.flatMap { it.apps }.mapNotNull { app.apps.find(it)?.key }.toSet()

    /** Files all [apps] that are in no folder yet. A category needs two apps to be worth a folder of its own. */
    fun fill(app: App, apps: List<AppEntry> = app.apps.visible()): Int {
        val filed = filed(app); var n = 0
        for ((name, all) in apps.filter { it.key !in filed }.groupBy { title(app, it) }) {
            name ?: continue
            val old = app.store.groups.firstOrNull { it.type == GroupType.FOLDER && it.title.equals(name, true) }
            if (old == null && all.size < 2) continue
            val g = old ?: Group(0, name, GroupType.FOLDER, (app.store.groups.maxOfOrNull { it.order } ?: 0) + 1, hideFromAll = true)
            g.apps = g.apps + all.map { it.key }; app.store.save(g); n += all.size
        }
        return n
    }

    /** After an install: joins the folder of its category, if there is one, or starts one with an earlier app. */
    fun file(app: App, e: AppEntry) { fill(app, app.apps.visible().filter { it.key == e.key || title(app, it) == title(app, e) }) }
}
