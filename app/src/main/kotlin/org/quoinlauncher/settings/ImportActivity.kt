package org.quoinlauncher.settings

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
import org.quoinlauncher.App
import org.quoinlauncher.backup.ImportResult
import org.quoinlauncher.backup.QuoinBackup
import org.quoinlauncher.model.*
import org.quoinlauncher.ui.LauncherActivity
import org.quoinlauncher.ui.dp
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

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
        if (intent.getBooleanExtra(EXTRA_UNDO, false)) { text("Undo an import", 20f); text("This replaces your home screen, app drawer and settings with the ones you had before the last import."); undoButton() }
        else if (u != null) load(u) else if (state == null) choose()
        else button("Choose a file") { choose() }
    }

    // Any type: file managers rarely know what a .novabackup is.
    private fun choose() = open.launch(arrayOf("*/*"))

    private fun text(s: String, size: Float = 15f) = box.addView(TextView(this).apply { text = s; textSize = size; setPadding(0, dp(6), 0, dp(6)) })
    private fun button(s: String, f: () -> Unit) = box.addView(Button(this).apply { text = s; isAllCaps = false; setOnClickListener { f() } })

    private fun load(uri: Uri) {
        shown = true
        box.removeAllViews(); text("Reading backup…")
        thread {
            val r = try {
                Result.success(QuoinBackup.readAny(this, contentResolver.openInputStream(uri) ?: throw IOException("The file could not be opened.")))
            } catch (e: IOException) { Result.failure(e) } catch (e: SecurityException) { Result.failure(e) }
            runOnUiThread { if (!isDestroyed) r.fold(::preview) { e -> box.removeAllViews(); text(e.message ?: "The file could not be read."); button("Choose another file") { choose() } } }
        }
    }

    private fun preview(r: ImportResult) {
        val app = App.of(this); val s = r.snapshot
        box.removeAllViews()
        text("Ready to import", 20f)
        val home = s.items.size; val folders = s.items.count { it.type == ItemType.FOLDER }
        val missing = s.items.mapNotNull { it.target as? Launchable.App }.filter { app.apps.find(it) == null }.map { it.component.packageName }.distinct()
        fun tick(label: String, on: Boolean) = CheckBox(this).apply { text = label; isChecked = on; visibility = if (on) View.VISIBLE else View.GONE }.also(box::addView)
        val layout = tick("Home screen and dock: $home items, $folders folders", r.hasLayout)
        val drawer = tick("App drawer: ${s.groups.size} groups, ${s.hidden.size} hidden apps", r.hasLayout)
        val icons = tick("Icons saved in the backup: ${s.overrides.count { it.icon != null }} apps", s.overrides.any { it.icon != null })
        val settings = tick("Settings: ${s.prefs.keys.count { it != P.unmapped.key }}", r.hasSettings)
        if (missing.isNotEmpty()) text("${missing.size} app(s) are not installed. Their icons stay in place, faded, and tapping one opens the store:\n" + missing.joinToString("\n") { "•  $it" }, 13f)
        r.notes.forEach { text("•  $it", 13f) }
        if (r.unmapped.isNotEmpty()) text(r.unmapped.keys.joinToString("\n") { "     $it" }, 12f)
        text("This replaces the parts ticked above. Your current setup is saved first, and can be brought back from Backup and import.", 13f)
        button("Import") {
            val undo = File(filesDir, UNDO)
            try { undo.outputStream().use { QuoinBackup.write(app.store.snapshot(app.prefs), it) } } catch (e: IOException) { text("Stopped: your current setup could not be saved (${e.message})."); return@button }
            val keep = if (icons.isChecked) s.overrides else s.overrides.filter { it.title != null }.map { AppOverride(it.key, it.title, null) }
            try {
                app.store.apply(Snapshot(s.items, s.groups, s.hidden, keep, s.prefs), app.prefs, layout.isChecked, drawer.isChecked, settings.isChecked)
            } catch (e: android.database.SQLException) { text("The import failed and nothing was changed: ${e.message}"); return@button }
            done("Import complete")
        }
        undoButton()
    }

    private fun undoButton() {
        val f = File(filesDir, UNDO)
        if (f.exists()) button("Bring back the setup from before my last import") {
            try {
                val app = App.of(this)
                app.store.apply(QuoinBackup.readAny(this, f.inputStream()).snapshot, app.prefs, layout = true, drawer = true, settings = true)
                done("Previous setup restored. Widgets need to be reconnected.")
            } catch (e: IOException) { text("Could not restore: ${e.message}") }
        }
    }

    private fun done(s: String) {
        val app = App.of(this)
        app.icons.forgetAll(); app.apps.reload(); app.changed()
        box.removeAllViews(); text(s, 20f)
        button("Go to home screen") { startActivity(Intent(this, LauncherActivity::class.java)); finish() }
        undoButton()
    }

    companion object {
        private const val UNDO = "before-import.quoinbackup"
        const val EXTRA_UNDO = "undo"
        fun canUndo(c: android.content.Context) = File(c.filesDir, UNDO).exists()
    }
}
