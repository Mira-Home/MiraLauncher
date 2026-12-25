package app.miralauncher.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toBitmap
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.icons.Icons
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.settings.PickerActivity
import app.miralauncher.str
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Screens of other apps that make a shortcut when asked, such as to a contact, a route or a setting. */
object Makers {
    /** What Mira makes itself: an icon for one of its own actions, or for a screen inside an app. */
    enum class Own(@StringRes val label: Int, @DrawableRes val sign: Int, private val mode: String) {
        ACTION(R.string.own_action, R.drawable.ic_page_gestures, PickerActivity.ACTION), SCREEN(R.string.own_screen, R.drawable.ic_box, PickerActivity.SCREEN);
        fun ask(c: Context): Intent = Makers.ask(ComponentName(c, PickerActivity::class.java)).putExtra(PickerActivity.EXTRA_MODE, mode).putExtra(PickerActivity.EXTRA_TITLE, c.str(label))
        internal fun fits(i: Intent) = i.getStringExtra(PickerActivity.EXTRA_MODE) == mode
    }

    private fun ask() = Intent(Intent.ACTION_CREATE_SHORTCUT)
    fun ask(m: ComponentName): Intent = ask().setComponent(m)

    /** Those of every app, or of [pkg] alone. */
    fun all(c: Context, pkg: String? = null): List<ResolveInfo> = c.packageManager.queryIntentActivities(ask().setPackage(pkg), 0).filter { it.activityInfo.exported }
    fun name(r: ResolveInfo) = ComponentName(r.activityInfo.packageName, r.activityInfo.name)

    /** What to ask for something dropped on a page that still has to be made, or null. It can come from a backup, so that nothing else in it is passed on. */
    fun of(c: Context, i: Item): Intent? {
        val q = (i.target as? Launchable.Launch)?.intent?.takeIf { it.action == Intent.ACTION_CREATE_SHORTCUT } ?: return null; val m = q.component ?: return null
        return if (m.packageName != c.packageName) ask(m) else Own.entries.firstOrNull { it.fits(q) }?.ask(c)
    }

    @VisibleForTesting val reader: ExecutorService = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** Turns what such a screen has answered into a shortcut, or null if there is nothing in it. Its picture can take a moment, so that [then] comes later. */
    fun made(app: App, answer: Intent?, /** Whether Mira itself was asked. */ own: Boolean = false, then: (Item?) -> Unit) {
        if (own) return then(Launchable.parse(answer?.getStringExtra(PickerActivity.RESULT_TARGET))?.let { Item(target = it, title = PickerActivity.describe(app, it)) })
        reader.execute { val item = read(app, answer); main.post { then(item) } }
    }

    /** Newer apps have Android pin a shortcut, older ones send all of it along. */
    @Suppress("DEPRECATION", "TooGenericExceptionCaught") // the answer is another app's, and can be wrong in any way
    @WorkerThread private fun read(app: App, answer: Intent?): Item? = try {
        val intent = answer?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java) }
        if (intent != null) {
            val name = answer.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)?.ifBlank { null } ?: app.str(R.string.shortcut)
            val picture = IntentCompat.getParcelableExtra(answer, Intent.EXTRA_SHORTCUT_ICON, Bitmap::class.java) ?: IntentCompat.getParcelableExtra(answer, Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource::class.java)?.let { r ->
                val from = app.packageManager.getResourcesForApplication(r.packageName); from.getIdentifier(r.resourceName, null, null).takeIf { it != 0 }?.let { id -> from.getDrawable(id, null)?.toBitmap(app.icons.size, app.icons.size) }
            }
            Item(target = Launchable.Launch(intent, name), title = name, icon = picture?.let(Icons::png), customIcon = picture != null)
        } else app.apps.launcherApps.getPinItemRequest(answer)?.takeIf { it.isValid }?.let { r ->
            r.shortcutInfo?.takeIf { r.accept() }?.let { s -> (s.shortLabel ?: s.id).toString().let { Item(target = Launchable.Shortcut(s.`package`, s.id, app.apps.profileOf(s.userHandle), it), title = it) } }
        }
    } catch (e: Exception) { android.util.Log.w("Mira", "An app sent a shortcut that cannot be read", e); null }
}
