package org.quoinlauncher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import org.quoinlauncher.App
import org.quoinlauncher.R
import org.quoinlauncher.model.*
import org.quoinlauncher.str

/** Lets other apps ask to pin a shortcut. The user confirms, and it lands on the first free cell. */
class PinActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val app = App.of(this)
        val req = app.apps.launcherApps.getPinItemRequest(intent)
        val s = req?.shortcutInfo
        if (req == null || !req.isValid || s == null || req.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            if (req?.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET) android.widget.Toast.makeText(this, "Add this widget from the home screen's Widgets menu.", android.widget.Toast.LENGTH_LONG).show()
            finish(); return
        }
        val label = (s.shortLabel ?: s.id).toString()
        AlertDialog.Builder(this).setTitle(str(R.string.pin_title)).setMessage(label)
            .setPositiveButton(str(R.string.add)) { _, _ ->
                if (req.accept()) {
                    val p = app.prefs; val item = Item(title = label, target = Launchable.Shortcut(s.`package`, s.id, app.apps.profileOf(s.userHandle), label))
                    for (page in 0..p[P.pageCount]) {
                        val at = Grid.nearest(app.store.inBox(Box.DESKTOP, page), 1f, 1f, p[P.desktopCols], p[P.desktopRows]) ?: continue
                        if (page >= p[P.pageCount]) p[P.pageCount] = page + 1
                        item.screen = page; item.x = at.first; item.y = at.second
                        app.store.save(item); app.changed(); break
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null).setOnDismissListener { finish() }.show()
    }
}

/**
 * Automation: `am start -a org.quoinlauncher.ACTION --es action APP_DRAWER [--ei page 2]`.
 * Off by default, as any installed app can send this. Only built-in actions are accepted.
 */
class AutomationActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val a = Action.entries.find { it.name == intent.getStringExtra("action") }
        if (App.of(this).prefs[P.automation] && a != null) startActivity(
            Intent(this, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_TARGET, Launchable.Do(a, intent.getIntExtra("page", 0)).serialize())
        )
        finish()
    }
}
