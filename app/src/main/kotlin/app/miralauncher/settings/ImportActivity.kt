package app.miralauncher.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.apps.AppRepo
import app.miralauncher.backup.BackupException
import app.miralauncher.backup.ImportResult
import app.miralauncher.backup.LauncherSource
import app.miralauncher.backup.MiraBackup
import app.miralauncher.count
import app.miralauncher.model.*
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.dp

/** Shows what a backup contains and applies only the parts the user keeps ticked. */
class ImportActivity : AppCompatActivity() {
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) load(it) else if (!shown) finish() }
    private lateinit var box: LinearLayout
    private var shown = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(16)) }
        setContentView(ScrollView(this).apply { addView(box) })
        fitSystemBars(findViewById(android.R.id.content))
        val u = intent.data
        if (intent.getBooleanExtra(EXTRA_UNDO, false)) { text(str(R.string.undo_title), 20f); text(str(R.string.undo_text)); undoButton() }
        else if (intent.getBooleanExtra(EXTRA_LAUNCHERS, false)) launchers()
        else if (u != null) load(u) else if (state == null) choose()
        else button(str(R.string.choose_file)) { choose() }
    }

    // Any type: file managers rarely know what a .novabackup is.
    private fun choose() = open.launch(arrayOf("*/*"))

    private fun text(s: String, size: Float = 15f) = box.addView(TextView(this).apply { text = s; textSize = size; setPadding(0, dp(6), 0, dp(6)) })
    private fun button(s: String, f: () -> Unit) = box.addView(Button(this).apply { text = s; isAllCaps = false; setOnClickListener { f() } })

    private fun launchers() {
        text(str(R.string.import_launcher), 20f); text(str(R.string.import_launcher_text))
        val all = LauncherSource.installed(this)
        if (all.isEmpty()) text(str(R.string.no_launchers))
        all.forEach { x -> button(x.label) { load { LauncherSource.read(this, x) } } }
        button(str(R.string.use_backup_instead)) { choose() }
    }

    private fun load(uri: Uri) = load { MiraBackup.readAny(this, contentResolver.openInputStream(uri) ?: throw BackupException(str(R.string.file_not_opened))) }

    private fun load(read: () -> ImportResult) {
        shown = true
        box.removeAllViews(); text(str(R.string.reading))
        thread {
            val r = try {
                Result.success(read())
            } catch (e: IOException) { Result.failure(e) } catch (e: SecurityException) { Result.failure(e) }
            runOnUiThread { if (!isDestroyed) r.fold(::preview) { e -> box.removeAllViews(); text(if (e is BackupException) e.message!! else str(R.string.file_not_read)); button(str(R.string.choose_other_file)) { choose() } } }
        }
    }

    private fun preview(r: ImportResult) {
        val app = App.of(this); val s = r.snapshot
        box.removeAllViews()
        text(str(R.string.ready), 20f)
        val home = s.items.size; val folders = s.items.count { it.type == ItemType.FOLDER }
        val named = s.overrides.filter { it.remembered }.associate { it.key to it.title }
        fun name(pkg: String) = named[AppOverride.memory(pkg)] ?: pkg
        val missing = s.items.mapNotNull { it.target as? Launchable.App }.filter { app.apps.find(it) == null }.map { it.component.packageName }.distinct().map(::name)
        fun tick(label: String, on: Boolean) = CheckBox(this).apply { text = label; isChecked = on; visibility = if (on) View.VISIBLE else View.GONE }.also(box::addView)
        val layout = tick(str(R.string.import_layout, count(R.plurals.n_items, home), count(R.plurals.n_folders, folders)), r.hasLayout)
        val drawer = tick(str(R.string.import_drawer, count(R.plurals.n_groups, s.groups.size), count(R.plurals.n_hidden_apps, s.hidden.size)), r.hasDrawer)
        val icons = tick(count(R.plurals.n_import_icons, s.overrides.count { it.icon != null && !it.remembered }), s.overrides.any { it.icon != null })
        val settings = tick(count(R.plurals.n_import_settings, s.prefs.keys.count { it != P.unmapped.key }), r.hasSettings)
        if (missing.isNotEmpty()) text(count(R.plurals.n_missing, missing.size) + "\n" + missing.joinToString("\n") { "•  $it" }, 13f)
        val lost = lostInGroups(s.groups, ::name)
        if (lost.isNotEmpty()) {
            text(str(R.string.missing_in_folders) + "\n" + lost, 13f)
            button(str(R.string.copy_text)) { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.missing_in_folders), lost)) }
        }
        r.notes.forEach { text("•  $it", 13f) }
        if (r.unmapped.isNotEmpty()) text(r.unmapped.keys.joinToString("\n") { "     $it" }, 12f)
        text(str(R.string.import_replaces), 13f)
        button(str(R.string.import_button)) {
            val undo = File(filesDir, UNDO)
            try { undo.outputStream().use { MiraBackup.write(app.store.snapshot(app.prefs), it) } } catch (e: IOException) { text(str(R.string.import_stopped, e.message.orEmpty())); return@button }
            val gone = setOf(AppRepo.Missing.NOT_INSTALLED, AppRepo.Missing.ARCHIVED)
            val known = s.overrides.filter { !it.remembered || app.apps.whyMissing(it.key.drop(1)) in gone }
            val keep = if (icons.isChecked) known else known.filter { it.title != null }.map { AppOverride(it.key, it.title, null) }
            try {
                val prefs = if (r.partial && settings.isChecked) app.prefs.snapshot() + s.prefs else s.prefs
                app.store.apply(Snapshot(s.items, s.groups, s.hidden, keep, prefs), app.prefs, layout.isChecked, drawer.isChecked, settings.isChecked)
            } catch (e: android.database.SQLException) { text(str(R.string.import_failed, e.message.orEmpty())); return@button }
            if (app.prefs[P.searchContacts] && checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) contacts.launch(android.Manifest.permission.READ_CONTACTS)
            done(str(R.string.import_done))
        }
        undoButton()
    }

    /** Apps in drawer tabs and folders that this phone does not offer, with the reason. Those simply not installed come last. */
    private fun lostInGroups(groups: List<app.miralauncher.model.Group>, name: (String) -> String): String {
        val apps = App.of(this).apps
        val names = mapOf(AppRepo.Missing.ARCHIVED to R.string.missing_archived, AppRepo.Missing.DISABLED to R.string.missing_disabled, AppRepo.Missing.NO_ICON to R.string.missing_no_icon, AppRepo.Missing.NOT_INSTALLED to R.string.missing_not_installed)
        val where = LinkedHashMap<String, LinkedHashSet<String>>()
        for (g in groups) for (k in g.apps) if (app.miralauncher.model.Group.refId(k) == null && apps.find(k) == null) where.getOrPut(k.substringBefore('/')) { LinkedHashSet() } += g.title
        val why = where.keys.groupBy(apps::whyMissing)
        return names.entries.filter { it.key in why }.joinToString("\n\n") { (w, t) -> str(t) + "\n" + why.getValue(w).joinToString("\n") { "•  ${name(it)} (${where.getValue(it).joinToString()})" } }
    }

    /** Searching contacts was on in the backup, but only this phone's owner can allow it. */
    private val contacts = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok -> if (!ok) App.of(this).prefs[P.searchContacts] = false }

    private fun undoButton() {
        val f = File(filesDir, UNDO)
        if (f.exists()) button(str(R.string.undo_button)) {
            try {
                val app = App.of(this)
                app.store.apply(MiraBackup.readAny(this, f.inputStream()).snapshot, app.prefs, layout = true, drawer = true, settings = true)
                done(str(R.string.undo_done))
            } catch (e: IOException) { text(str(R.string.undo_failed, e.message.orEmpty())) }
        }
    }

    private fun done(s: String) {
        val app = App.of(this)
        app.icons.forgetAll(); app.apps.reload(); app.changed()
        box.removeAllViews(); text(s, 20f)
        button(str(R.string.go_home)) { startActivity(Intent(this, LauncherActivity::class.java)); finish() }
        undoButton()
    }

    companion object {
        private const val UNDO = "before-import.mirabackup"
        const val EXTRA_UNDO = "undo"
        const val EXTRA_LAUNCHERS = "launchers"
        fun canUndo(c: android.content.Context) = File(c.filesDir, UNDO).exists()
    }
}
