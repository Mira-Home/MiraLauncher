package app.miralauncher.backup

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import app.miralauncher.R
import app.miralauncher.model.Box
import app.miralauncher.str

/**
 * Reads the layout straight out of another installed launcher. Launchers descended from Android's own, Nova included,
 * keep it behind a content provider with the tables found in backups. Whether we may read it is up to that launcher.
 */
object LauncherSource {
    private const val NOVA = "com.teslacoilsw.launcher"
    private val TABLES = listOf("workspaceScreens", "drawer_groups", "appgroups", "allapps", "customIcons")

    class Launcher(val pkg: String, val label: String)

    fun installed(c: Context): List<Launcher> = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
        .filter { it.priority >= 0 } // Android's own stand-in for the first moments after a restart is below that
        .map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }.filter { it.packageName != c.packageName }
        .map { Launcher(it.packageName, it.loadLabel(c.packageManager).toString()) }.sortedWith(compareBy(java.text.Collator.getInstance()) { it.label })

    /** Throws [BackupException] with a reason to show when the launcher does not share its layout. */
    fun read(c: Context, from: Launcher): ImportResult {
        val refused = c.str(R.string.launcher_refused, from.label)
        val providers = c.packageManager.getPackageInfo(from.pkg, PackageManager.GET_PROVIDERS).providers.orEmpty().filter { it.exported && it.authority != null }
        val authorities = providers.flatMap { it.authority.split(';') }.sortedByDescending { it.endsWith("settings") }
        for (a in authorities) {
            val favorites = table(c, a, "favorites", needs = setOf("container", "itemtype")) ?: continue
            if (favorites.isEmpty()) continue
            val tables = HashMap<String, List<Row>>()
            tables["favorites"] = if (from.pkg.startsWith(NOVA)) favorites else favorites.map(::dock)
            for (t in TABLES) table(c, a, t)?.let { tables[t.lowercase()] = it }
            return NovaMapper.map(c, NovaRaw(tables, emptyMap()))
        }
        throw BackupException(refused)
    }

    /** Android's own launcher stores a dock icon's position as its screen. Nova uses the screen for dock pages. */
    internal fun dock(r: Row): Row = if (r.long("container") != Box.DOCK) r else r.with("screen" to "0", "cellx" to (r.str("screen") ?: r.str("cellX")), "celly" to "0")

    /** Null if the table is missing, refused, or not what its name suggests. */
    private fun table(c: Context, authority: String, name: String, needs: Set<String> = emptySet()): List<Row>? = try {
        c.contentResolver.query(Uri.parse("content://$authority/$name"), null, null, null, null)?.use { q ->
            val names = q.columnNames.map { it.lowercase() }
            if (!names.containsAll(needs)) null else buildList {
                while (q.moveToNext()) add(Row(names.indices.associate { i ->
                    names[i] to when (q.getType(i)) { Cursor.FIELD_TYPE_NULL -> null; Cursor.FIELD_TYPE_BLOB -> q.getBlob(i); else -> q.getString(i) }
                }))
            }
        }
    } catch (_: RuntimeException) { null } // another app's code: it may refuse, or fail in any way it likes
}
