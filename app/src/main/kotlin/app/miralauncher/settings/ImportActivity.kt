package app.miralauncher.settings

import android.content.Intent
import android.content.pm.PackageManager
import app.miralauncher.LongScreenshots
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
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
import app.miralauncher.overwrite
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Widgets
import app.miralauncher.ui.dp

/** Shows what a backup contains and applies only the parts the user keeps ticked. */
class ImportActivity : ShadedActivity() {
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) load(it) else if (!shown) finish() }
    private val other = registerForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) load(it) else if (!shown) finish() }
    private lateinit var box: LinearLayout
    private var shown = false
    /** The file on the screen and what has been done with it: new settings can bring new colours, and with them this screen starts anew. */
    private var from: Uri? = null
    private var said: String? = null
    private var worn = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); showWallpaper()
        from = state?.let { androidx.core.os.BundleCompat.getParcelable(it, "from", Uri::class.java) } ?: intent.data
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(16)) }
        setContentView(ScrollView(this).apply { addView(box); overScrollMode = android.view.View.OVER_SCROLL_NEVER })
        fitSystemBars(findViewById(android.R.id.content))
        val u = from; decorated = state?.getString("decorated"); val s = state?.getString("said")
        if (s != null) finished(s) else if (state?.getBoolean("worn") == true) dressed()
        else if (intent.getBooleanExtra(EXTRA_UNDO, false)) { text(str(R.string.undo_title), 20f); text(str(R.string.undo_text)); undoButton() }
        else if (u == null && intent.getBooleanExtra(EXTRA_LAUNCHERS, false)) launchers()
        else if (intent.hasExtra(EXTRA_TRIED)) Themes.trying.let { c -> if (c != null) theme(c.theme, c.file, c.keep, c) else finish() }
        else if (intent.hasExtra(EXTRA_THEME)) { val f = intent.getStringExtra(EXTRA_THEME)!!; Themes(App.of(this)).all()[f]?.let { theme(it, f) } ?: finish() }
        else if (intent.hasExtra(EXTRA_READY)) Themes(App.of(this)).ready().getOrNull(intent.getStringExtra(EXTRA_READY)!!.toIntOrNull() ?: -1)?.let { theme(it, null, false) } ?: finish()
        else if (u != null) load(u) else if (state != null || !choose()) button(str(R.string.choose_file), true) { choose() }
    }

    // Any type: file managers rarely know what a .novabackup is.
    private fun choose(): Boolean = try { open.launch(arrayOf("*/*")); true }
        // Without Android's own file picker, a file manager may still do it the older way.
        catch (_: android.content.ActivityNotFoundException) { other.ask(this, "*/*") } catch (_: SecurityException) { other.ask(this, "*/*") }

    private fun text(s: String, size: Float = 15f) = box.addView(TextView(this).apply { text = s; textSize = size; setPadding(0, dp(6), 0, dp(6)) })
    /** [main] for the one thing that most people come to this page for. */
    private fun button(s: String, main: Boolean = false, f: () -> Unit) = box.addView(pill(s, main) { f() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5); bottomMargin = dp(5) })

    private fun launchers() {
        text(str(R.string.import_launcher), 20f); text(str(R.string.import_launcher_text))
        val all = LauncherSource.installed(this)
        if (all.isEmpty()) text(str(R.string.no_launchers))
        all.forEach { x -> button(x.label) { load(::preview) { LauncherSource.read(this, x) } } }
        button(str(R.string.use_backup_instead)) { choose() }
    }

    private fun load(uri: Uri) = load(::show) {
        from = uri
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
        if (uri != null && t != null) try { contentResolver.overwrite(uri) { it.write(ThemeFile.write(t)) }; toast(str(R.string.theme_saved)) } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()

    /** The kept theme that a picture is being chosen for. */
    private var decorated: String? = null
    private val image = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val file = decorated; val t = file?.let { Themes(App.of(this)).all()[it] }
        if (uri != null && t != null) load<Theme>({ theme(it, file) }) {
            t.copy(wallpaper = Wallpapers.read(contentResolver, uri, resources.displayMetrics.run { maxOf(widthPixels, heightPixels) })).also(Themes(App.of(this))::keep)
        }
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("decorated", decorated); o.putParcelable("from", from); o.putString("said", said); o.putBoolean("worn", worn) }

    /** What a theme looks like and what it changes. [file] is set for one that is kept already, and [keep] is off for Mira's own. [was] is what was ticked before. */
    private fun theme(t: Theme, file: String?, keep: Boolean = true, was: Choice? = null) {
        shown = true; title = str(R.string.page_themes)
        val app = App.of(this); val themes = Themes(app)
        box.removeAllViews()
        text(t.name.ifEmpty { str(R.string.unnamed_theme) }, 22f); if (t.author.isNotEmpty()) text(str(R.string.theme_by, t.author), 14f)
        val picture = android.widget.ImageView(this).apply { id = R.id.theme_picture; contentDescription = str(R.string.theme_preview) }
        box.addView(Hole(this).apply { part = null; addView(picture, LinearLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(dp(200), dp(360)).apply { topMargin = dp(10); bottomMargin = dp(10); gravity = android.view.Gravity.CENTER_HORIZONTAL })
        val tryIt = pill(str(R.string.theme_try)) {}.apply { id = R.id.theme_try }
        box.addView(tryIt, LinearLayout.LayoutParams(-2, -2).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        text(str(R.string.theme_changes), 14f)
        fun tick(name: Int, words: Int, on: Boolean) = CheckBox(this).apply { id = name; text = str(words); isChecked = on }.also(box::addView)
        // A look that the user keeps is put on as it is, unless they say otherwise. One from elsewhere leaves their shapes alone.
        val mine = themes.takes(t).associateWith { p -> tick(if (p === P.iconShape) R.id.theme_own_icon_shape else R.id.theme_own_folder_shape, if (p === P.iconShape) R.string.theme_own_icon_shape else R.string.theme_own_folder_shape, if (was != null) p in was.mine else file == null) }
        val picked = (app.store.items.filter { it.customIcon }.mapNotNull { it.icon } + app.store.overrides.filter { '/' in it.key }.mapNotNull { it.value.icon }).distinctBy { it.contentHashCode() }
        val restyle = if (picked.isEmpty() || (t.settings[P.iconStyle.key] ?: "NORMAL") == "NORMAL" && !(Support.themedIcons && t.settings[P.monochrome.key] == true)) null else tick(R.id.theme_own_icons, R.string.style_own_icons, was?.restyle ?: app.prefs[P.styleOwnIcons])
        val wall = if (!t.hasWallpaper || !Paper.settable(this)) null else tick(R.id.theme_wallpaper, R.string.theme_wallpaper, was?.wallpaper ?: true)
        if (wall != null) text(str(R.string.theme_wallpaper_about), 13f)
        val saveFirst = tick(R.id.theme_save_first, R.string.save_look_first, was?.saveFirst == true)
        fun choice() = Choice(t, file, keep, mine.filterValues { it.isChecked }.keys.toList(), restyle?.isChecked, saveFirst.isChecked, wall?.isChecked == true)
        fun draw() = choice().let { c -> picture.setImageBitmap(ThemePicture.draw(this, themes.with(t, c.mine), dp(200), dp(360), clear = true, hang = c.wallpaper, own = picked.take(3), restyle = c.restyle == true)) }
        (mine.values + listOfNotNull(restyle, wall)).forEach { it.setOnCheckedChangeListener { _, _ -> draw() } }; draw()
        tryIt.setOnClickListener {
            Themes.trying = choice(); themes.tryOn(choice())
            // The way back opens this page anew, on top of the settings.
            startActivity(Intent(this, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.TRIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finishAffinity()
        }
        if (t.unknown.isNotEmpty()) { text(str(R.string.theme_unknown), 13f); text(t.unknown.joinToString("\n") { "     $it" }, 12f) }
        button(str(R.string.theme_apply), true) {
            val c = choice()
            try { themes.use(c) } catch (e: IOException) { text(str(R.string.import_stopped, e.message.orEmpty())); return@button }
            dressed()
            if (c.wallpaper) thread { if (!themes.hang(t)) runOnUiThread { if (!isDestroyed) toast(str(R.string.theme_wallpaper_failed)) } }
        }
        if (keep && file == null) button(str(R.string.theme_keep)) { try { themes.keep(t); finish() } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) } }
        if (file != null) {
            button(str(if (t.hasWallpaper) R.string.theme_change_wallpaper else R.string.theme_add_wallpaper)) { decorated = file; image.ask(this, "image/*") }
            if (t.hasWallpaper) button(str(R.string.theme_remove_wallpaper)) { val bare = t.copy(wallpaper = null); try { themes.keep(bare); theme(bare, file, was = choice()) } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) } }
            button(str(R.string.theme_export)) { exported = t; export.ask(this, t.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "theme" } + ".miratheme") }
            button(str(R.string.theme_delete)) { themes.drop(file); finish() }
        }
    }

    private fun dressed() {
        worn = true; shown = true; title = str(R.string.page_themes)
        box.removeAllViews(); text(str(R.string.theme_applied), 20f)
        button(str(R.string.go_home), true) { startActivity(Intent(this, LauncherActivity::class.java)); finish() }
        button(str(R.string.undo_theme)) { Themes(App.of(this)).undo(); finish() }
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
        button(str(R.string.import_button), true) {
            val undo = File(filesDir, UNDO)
            // Widgets that only the import before this one could still have brought back.
            Widgets.forget(this, app.store.widgetIds(app.prefs))
            try { undo.outputStream().use { MiraBackup.write(app.store.snapshot(app.prefs), it, here = true) } } catch (e: IOException) { text(str(R.string.import_stopped, e.message.orEmpty())); return@button }
            val gone = setOf(AppRepo.Missing.NOT_INSTALLED, AppRepo.Missing.ARCHIVED)
            val known = s.overrides.filter { !it.remembered || app.apps.whyMissing(it.key.drop(1)) in gone }
            val keep = if (icons.isChecked) known else known.filter { it.title != null }.map { AppOverride(it.key, it.title, null) }
            try {
                val prefs = if (r.partial && settings.isChecked) app.prefs.snapshot() + s.prefs else s.prefs
                app.store.apply(Snapshot(s.items, s.groups, s.hidden, keep, prefs), app.prefs, layout.isChecked, drawer.isChecked, settings.isChecked)
                if (icons.isChecked && !drawer.isChecked) known.filter { it.icon != null }.forEach { app.store.setOverride(AppOverride(it.key, app.store.overrides[it.key]?.title ?: it.title, it.icon)) }
                if (settings.isChecked) try { Themes(app).add(r.themes) } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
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
                app.store.apply(MiraBackup.readAny(this, f.inputStream(), here = true).snapshot, app.prefs, layout = true, drawer = true, settings = true)
                done(str(R.string.undo_done))
            } catch (e: IOException) { text(str(R.string.undo_failed, e.message.orEmpty())) }
        }
    }

    private fun done(s: String) {
        val app = App.of(this)
        app.icons.forgetAll(); app.apps.reload(); app.changed(); finished(s)
    }

    private fun finished(s: String) {
        said = s; shown = true
        box.removeAllViews(); text(s, 20f)
        setResult(RESULT_OK)
        if (intent.getBooleanExtra(EXTRA_SETUP, false)) button(str(R.string.next), true) { finish() } else button(str(R.string.go_home), true) { startActivity(Intent(this, LauncherActivity::class.java)); finish() }
        undoButton()
    }

    companion object {
        /** Opened by the setup, which goes on afterwards. */
        const val EXTRA_SETUP = "app.miralauncher.SETUP"
        /** What the search may read, if the user allows it. */
        private val READS = mapOf(P.searchContacts to android.Manifest.permission.READ_CONTACTS, P.searchCalendar to android.Manifest.permission.READ_CALENDAR)
        private const val UNDO = "before-import.mirabackup"
        const val EXTRA_UNDO = "undo"
        const val EXTRA_LAUNCHERS = "launchers"
        const val EXTRA_THEME = "theme"
        /** Back from trying a theme on. */
        const val EXTRA_TRIED = "tried_theme"
        const val EXTRA_READY = "ready_theme"
        fun canUndo(c: android.content.Context) = File(c.filesDir, UNDO).exists()
    }
}
