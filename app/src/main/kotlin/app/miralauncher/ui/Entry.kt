package app.miralauncher.ui

import android.app.Activity
import app.miralauncher.LongScreenshots
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.*
import app.miralauncher.str

/** Lets other apps ask to pin a shortcut or a widget. The user confirms, and it lands on the first free space. */
class PinActivity : Activity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    private val app by lazy { App.of(this) }
    private var request: LauncherApps.PinItemRequest? = null
    private var widgetId = -1

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val r = app.apps.launcherApps.getPinItemRequest(intent)
        request = r
        val s = r?.shortcutInfo; val w = r?.getAppWidgetProviderInfo(this)
        if (state != null) widgetId = state.getInt("widget", -1)
        if (r == null || !r.isValid) return finish()
        if (widgetId >= 0) return // waiting for Android's permission dialog
        when {
            s != null -> ask((s.shortLabel ?: s.id).toString()) { label ->
                if (r.accept()) add(Item(title = label, target = Launchable.Shortcut(s.`package`, s.id, app.apps.profileOf(s.userHandle), label)))
                finish()
            }
            w != null -> ask(w.loadLabel(packageManager)) { addWidget(w) }
            else -> finish()
        }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("widget", widgetId) }

    private fun ask(label: String, yes: (String) -> Unit) {
        var agreed = false
        AlertDialog.Builder(this).setTitle(str(R.string.pin_title)).setMessage(label)
            .setPositiveButton(str(R.string.add)) { _, _ -> agreed = true; yes(label) }
            .setNegativeButton(android.R.string.cancel, null).setOnDismissListener { if (!agreed) finish() }.show()
    }

    private fun add(item: Item) { app.store.place(item, app.prefs); app.changed() }

    private fun addWidget(w: AppWidgetProviderInfo) {
        widgetId = AppWidgetHost(applicationContext, Widgets.HOST_ID).allocateAppWidgetId()
        if (AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, w.profile, w.provider, null)) accept(w)
        else try { @Suppress("DEPRECATION") startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, w.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, w.profile), 1) }
        catch (_: android.content.ActivityNotFoundException) { refuse() } catch (_: SecurityException) { refuse() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val w = request?.getAppWidgetProviderInfo(this)
        if (result == RESULT_OK && w != null) accept(w) else refuse()
    }

    /** The id goes back to the app that asked, which sets the widget up itself. */
    private fun accept(w: AppWidgetProviderInfo) {
        if (request?.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId) }) != true) return refuse()
        val (cols, rows) = Widgets.span(this, w, app.prefs)
        add(Item(type = ItemType.WIDGET, provider = w.provider, widgetId = widgetId, w = cols.toFloat(), h = rows.toFloat()))
        finish()
    }

    private fun refuse() { AppWidgetHost(applicationContext, Widgets.HOST_ID).deleteAppWidgetId(widgetId); finish() }
}

/**
 * Automation: `am start -a app.miralauncher.ACTION --es action APP_DRAWER [--ei page 2]`.
 * Off by default, as any installed app can send this. Only built-in actions are accepted.
 */
class AutomationActivity : Activity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val a = Action.entries.find { it.name == intent.getStringExtra("action") }
        if (App.of(this).prefs[P.automation] && a != null) startActivity(
            Intent(this, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_TARGET, Launchable.Do(a, intent.getIntExtra("page", 0)).serialize())
        )
        finish()
    }
}
