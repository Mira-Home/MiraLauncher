package app.miralauncher.settings

import android.content.Intent
import android.content.pm.PackageManager
import app.miralauncher.LongScreenshots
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
import app.miralauncher.backup.*
import app.miralauncher.model.*
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.dp

/** Shows what a backup contains and applies only the parts the user keeps ticked. */
class ImportActivity : AppCompatActivity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) load(it) else if (!shown) finish() }
    private lateinit var box: LinearLayout
    private var shown = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); showWallpaper()
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(16)) }
        setContentView(ScrollView(this).apply { addView(box) })
        fitSystemBars(findViewById(android.R.id.content))
        val u = intent.data
        if (intent.getBooleanExtra(EXTRA_UNDO, false)) { text(str(R.string.undo_title), 20f); text(str(R.string.undo_text)); undoButton() }
        else if (intent.getBooleanExtra(EXTRA_LAUNCHERS, false)) launchers()
        else if (intent.hasExtra(EXTRA_THEME)) { val f = intent.getStringExtra(EXTRA_THEME)!!; Themes(App.of(this)).all()[f]?.let { theme(it, f) } ?: finish() }
        else if (intent.hasExtra(EXTRA_READY)) Themes(App.of(this)).ready().getOrNull(intent.getStringExtra(EXTRA_READY)!!.toIntOrNull() ?: -1)?.let { theme(it, null, false) } ?: finish()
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
        all.forEach { x -> button(x.label) { load(::preview) { LauncherSource.read(this, x) } } }
        button(str(R.string.use_backup_instead)) { choose() }
    }

    private fun load(uri: Uri) = load(::show) {
        val bytes = (contentResolver.openInputStream(uri) ?: throw BackupException(str(R.string.file_not_opened))).use { with(NovaReader) { it.readLimited(this@ImportActivity) } }
        if (ThemeFile.looksLike(bytes)) ThemeFile.read(this, bytes) else MiraBackup.readAny(this, bytes.inputStream())
    }
    private fun show(x: Any) { if (x is Theme) theme(x, null) else preview(x as ImportResult) }

    private fun <T> load(show: (T) -> Unit, read: () -> T) {
        shown = true
        box.removeAllViews(); text(str(R.string.reading))
        thread {
            val r = try {
                Result.success(read())
            } catch (e: IOException) { Result.failure(e) } catch (e: SecurityException) { Result.failure(e) }
            runOnUiThread { if (!isDestroyed) r.fold(show) { e -> box.removeAllViews(); text(if (e is BackupException) e.message!! else str(R.string.file_not_read)); button(str(R.string.choose_other_file)) { choose() } } }
        }
    }

    // ---- Themes ---------------------------------------------------------------------------------------------------

    private var exported: Theme? = null
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val t = exported
        if (uri != null && t != null) try { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(ThemeFile.write(t)) }; toast(str(R.string.theme_saved)) } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()

    /** What a theme looks like and what it changes. [file] is set for one that is kept already, and [keep] is off for Mira's own. */
    private fun theme(t: Theme, file: String?, keep: Boolean = true) {
        shown = true; title = str(R.string.page_themes)
        val themes = Themes(App.of(this))
        box.removeAllViews()
        text(t.name.ifEmpty { str(R.string.unnamed_theme) }, 22f); if (t.author.isNotEmpty()) text(str(R.string.theme_by, t.author), 14f)
        val picture = android.widget.ImageView(this).apply { id = R.id.theme_picture; contentDescription = str(R.string.theme_preview) }
        box.addView(Hole(this).apply { addView(picture, LinearLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(dp(200), dp(360)).apply { topMargin = dp(10); bottomMargin = dp(10); gravity = android.view.Gravity.CENTER_HORIZONTAL })
        text(str(R.string.theme_changes), 14f)
        // A look that the user keeps is put on as it is, unless they say otherwise. One from elsewhere leaves their shapes alone.
        val mine = themes.takes(t).associateWith { p -> CheckBox(this).apply {
            id = if (p === P.iconShape) R.id.theme_own_icon_shape else R.id.theme_own_folder_shape
            text = str(if (p === P.iconShape) R.string.theme_own_icon_shape else R.string.theme_own_folder_shape); isChecked = file == null; box.addView(this)
        } }
        fun fitted() = themes.with(t, mine.filterValues { it.isChecked }.keys.toList())
        fun draw() = picture.setImageBitmap(ThemePicture.draw(this, fitted(), dp(200), dp(360), clear = true))
        mine.values.forEach { it.setOnCheckedChangeListener { _, _ -> draw() } }; draw()
        val app = App.of(this)
        val picked = app.store.items.any { it.customIcon } || app.store.overrides.any { (k, o) -> o.icon != null && '/' in k }
        val restyle = if (!picked || (t.settings[P.iconStyle.key] ?: "NORMAL") == "NORMAL") null else CheckBox(this).apply { id = R.id.theme_own_icons; text = str(R.string.style_own_icons); isChecked = app.prefs[P.styleOwnIcons] }.also(box::addView)
        val saveFirst = CheckBox(this).apply { id = R.id.theme_save_first; text = str(R.string.save_look_first) }.also(box::addView)
        val wall = if (t.wallpaper == null) null else CheckBox(this).apply { id = R.id.theme_wallpaper; text = str(R.string.theme_wallpaper); isChecked = true }.also(box::addView)
        if (wall != null) text(str(R.string.theme_wallpaper_about), 13f)
        if (t.unknown.isNotEmpty()) { text(str(R.string.theme_unknown), 13f); text(t.unknown.joinToString("\n") { "     $it" }, 12f) }
        button(str(R.string.theme_apply)) {
            try {
                if (saveFirst.isChecked) themes.keep(ThemeFile.current(app, str(R.string.look_before, t.name.ifEmpty { str(R.string.unnamed_theme) }, java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))))
                if (keep && file == null) themes.keep(t); restyle?.let { app.prefs[P.styleOwnIcons] = it.isChecked }; themes.apply(fitted())
            } catch (e: IOException) { text(str(R.string.import_stopped, e.message.orEmpty())); return@button }
            val set = t.wallpaper.takeIf { wall?.isChecked == true }
            box.removeAllViews(); text(str(R.string.theme_applied), 20f)
            button(str(R.string.go_home)) { startActivity(Intent(this, LauncherActivity::class.java)); finish() }
            button(str(R.string.undo_theme)) { themes.undo(); finish() }
            if (set != null) thread {
                val ok = try { android.app.WallpaperManager.getInstance(this).setStream(set.inputStream(), null, true, android.app.WallpaperManager.FLAG_SYSTEM); true } catch (_: IOException) { false } catch (_: SecurityException) { false }
                if (!ok) runOnUiThread { if (!isDestroyed) toast(str(R.string.theme_wallpaper_failed)) }
            }
        }
        if (keep && file == null) button(str(R.string.theme_keep)) { try { themes.keep(t); finish() } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) } }
        if (file != null) {
            button(str(R.string.theme_export)) { exported = t; export.launch(t.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "theme" } + ".miratheme") }
            button(str(R.string.theme_delete)) { themes.drop(file); finish() }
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
        val told = namesFor(s)
        if (told.isNotEmpty()) {
            button(count(R.plurals.import_names_only, told.size)) { told.forEach(app.store::setOverride); done(count(R.plurals.import_names_done, told.size)) }
            text(str(R.string.import_names_about), 13f)
        }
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
            READS.filter { (k, v) -> app.prefs[k] && checkSelfPermission(v) != PackageManager.PERMISSION_GRANTED }.values.let { if (it.isNotEmpty()) reads.launch(it.toTypedArray()) }
            done(str(R.string.import_done))
        }
        undoButton()
    }

    /** Names and icons that the backup knows, of apps Mira already shows as missing, but knows less about. */
    private fun namesFor(s: Snapshot): List<AppOverride> {
        val app = App.of(this)
        val shown = (app.store.groups.flatMap { it.apps }.filter { Group.refId(it) == null } +
            app.store.items.mapNotNull { i -> (i.target as? Launchable.App)?.takeIf { it.profile <= 0 }?.let { "${it.component.flattenToString()}#-1" } })
            .filter { app.apps.find(it) == null }.map { AppOverride.memory(it.substringBefore('/')) }.toSet()
        return s.overrides.filter { it.key in shown }.mapNotNull { o ->
            val now = app.store.overrides[o.key]
            AppOverride(o.key, o.title ?: now?.title, o.icon ?: now?.icon).takeIf { it.title != now?.title || it.icon != null && now?.icon == null }
        }
    }

    /** Apps in drawer tabs and folders that this phone does not offer, with the reason. Those simply not installed come last. */
    private fun lostInGroups(groups: List<Group>, name: (String) -> String): String {
        val apps = App.of(this).apps
        val names = mapOf(AppRepo.Missing.ARCHIVED to R.string.missing_archived, AppRepo.Missing.DISABLED to R.string.missing_disabled, AppRepo.Missing.NO_ICON to R.string.missing_no_icon, AppRepo.Missing.NOT_INSTALLED to R.string.missing_not_installed)
        val where = LinkedHashMap<String, LinkedHashSet<String>>()
        for (g in groups) for (k in g.apps) if (Group.refId(k) == null && apps.find(k) == null) where.getOrPut(k.substringBefore('/')) { LinkedHashSet() } += g.title
        val why = where.keys.groupBy(apps::whyMissing)
        return names.entries.filter { it.key in why }.joinToString("\n\n") { (w, t) -> str(t) + "\n" + why.getValue(w).joinToString("\n") { "•  ${name(it)} (${where.getValue(it).joinToString()})" } }
    }

    /** Searching contacts or events was on in the backup, but only this phone's owner can allow it. */
    private val reads = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { r -> for ((k, v) in READS) if (r[v] == false) App.of(this).prefs[k] = false }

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
        /** What the search may read, if the user allows it. */
        private val READS = mapOf(P.searchContacts to android.Manifest.permission.READ_CONTACTS, P.searchCalendar to android.Manifest.permission.READ_CALENDAR)
        private const val UNDO = "before-import.mirabackup"
        const val EXTRA_UNDO = "undo"
        const val EXTRA_LAUNCHERS = "launchers"
        const val EXTRA_THEME = "theme"
        const val EXTRA_READY = "ready_theme"
        fun canUndo(c: android.content.Context) = File(c.filesDir, UNDO).exists()
    }
}
