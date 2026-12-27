package app.miralauncher.icons

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.settings.SettingsScreen

/**
 * The icons that Mira itself can have. Android lets an app switch between icons that it came with, and no others: each of these is an [entry] of its own
 * in the manifest, which opens the settings, and one of them is on. A picture of the user's own is kept like that of any other app, so only Mira shows it.
 */
enum class OwnIcon(private val entry: String, @StringRes val title: Int, @DrawableRes private val file: Int) {
    MIRA("settings.SettingsActivity", R.string.theme_mira, R.mipmap.ic_launcher), INK("icon.Ink", R.string.theme_ink, R.mipmap.ic_launcher_ink), CHALK("icon.Chalk", R.string.theme_chalk, R.mipmap.ic_launcher_chalk),
    AURORA("icon.Aurora", R.string.theme_aurora, R.mipmap.ic_launcher_aurora), DUNE("icon.Dune", R.string.theme_dune, R.mipmap.ic_launcher_dune), FOREST("icon.Forest", R.string.theme_forest, R.mipmap.ic_launcher_forest),
    BLOSSOM("icon.Blossom", R.string.theme_blossom, R.mipmap.ic_launcher_blossom), LAGOON("icon.Lagoon", R.string.theme_lagoon, R.mipmap.ic_launcher_lagoon), NEON("icon.Neon", R.string.theme_neon, R.mipmap.ic_launcher_neon),
    BLUEPRINT("icon.Blueprint", R.string.theme_blueprint, R.mipmap.ic_launcher_blueprint), RETRO("icon.Retro", R.string.theme_retro, R.mipmap.ic_launcher_retro);

    fun component(c: Context) = ComponentName(c.packageName, "$HOME.$entry")
    /** As the list of apps calls it. */
    fun key(c: Context) = "${component(c).flattenToString()}#-1"
    fun picture(c: Context): Drawable? = Layers.read(c.resources, file) ?: ResourcesCompat.getDrawable(c.resources, file, null)

    companion object {
        private const val HOME = "app.miralauncher"
        fun wanted(p: Prefs) = entries.firstOrNull { it.name == p[P.ownIcon] } ?: MIRA
        /** Whether this is Mira with an icon other than its first one, which somebody then chose for it. */
        fun chosen(c: ComponentName) = c.className.startsWith("$HOME.icon.") && entries.any { it != MIRA && c.className == "$HOME.${it.entry}" }

        /** Gives Mira the icon it is to have. False if it has it already. [screen] is what the user looks at, if that belongs to the settings. */
        fun wear(app: App, screen: Activity? = null): Boolean {
            val to = wanted(app.prefs); if (to == app.ownIcon) return false
            val pm = app.packageManager
            fun on(i: OwnIcon) = pm.getComponentEnabledSetting(i.component(app)).let { it == COMPONENT_ENABLED_STATE_ENABLED || it == COMPONENT_ENABLED_STATE_DEFAULT && i == MIRA }
            fun turn(i: OwnIcon, on: Boolean) = pm.setComponentEnabledSetting(i.component(app), if (on) COMPONENT_ENABLED_STATE_ENABLED else COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            val others = entries.filter { it != to && on(it) }; app.ownIcon = to
            if (others.isEmpty() && on(to)) return false
            turn(to, true)
            if (screen != null) keep(screen, others.map { it.component(app) }, to.component(app))
            others.forEach { turn(it, false) }
            app.apps.again(app.packageName); return true
        }

        /**
         * From Android 10 on, whatever was opened with an icon is closed when that icon is turned off, even while the user looks at it. Opening it with
         * the new icon makes it belong to that one, and leaves the [screen] itself as it is, unless something else is below it.
         */
        private fun keep(screen: Activity, old: List<ComponentName>, new: ComponentName) {
            @Suppress("DEPRECATION") val task = screen.getSystemService(ActivityManager::class.java).appTasks.firstNotNullOfOrNull { t -> try { t.taskInfo?.takeIf { it.id == screen.taskId } } catch (_: IllegalArgumentException) { null } } // one that has just been closed
            if (task?.baseIntent?.component !in old) return
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            screen.startActivity(if (screen.isTaskRoot) i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) else i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra(SettingsScreen.EXTRA_PAGE, "icons"))
        }
    }
}
