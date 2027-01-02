package app.miralauncher.settings

import android.content.Intent
import android.content.pm.PackageManager
import app.miralauncher.LongScreenshots
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import app.miralauncher.ui.Fonts
import app.miralauncher.ui.TextField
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

    /** A theme on this page: which of its looks, by day or in the dark, and what is ticked. */
    private class Shown(val set: ThemeSet, val look: Int, val dark: Boolean?, val ticked: () -> Choice?, val shades: Shades?)
    private var page: Shown? = null; private lateinit var scroll: ScrollView

    // A theme's own page has its colours, as all settings would have with it.
    override fun colours(c: android.content.Context): Shades? {
        page?.run { return worn(c, set.looks[look], dark, ticked()) }
        next?.run { return first.shades }
        return soon.also { soon = null }.let { if (it != null) it.shades else super.colours(c) }
    }
    /** Told right before the next one of these is made, as this one is replaced by it. */
    override fun onDestroy() { if (isChangingConfigurations) page?.let { p -> val c = p.ticked(); next = Shown(p.set, p.look, p.dark, { c }, p.shades) to scroll.scrollY }; super.onDestroy() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); showWallpaper(); val again = next; next = null
        from = state?.let { androidx.core.os.BundleCompat.getParcelable(it, "from", Uri::class.java) } ?: intent.data
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(16)) }
        scroll = ScrollView(this).apply { addView(box); overScrollMode = android.view.View.OVER_SCROLL_NEVER }; setContentView(scroll)
        fitSystemBars(findViewById(android.R.id.content))
        look = state?.getInt("look") ?: intent.getIntExtra(EXTRA_LOOK, 0)
        val u = from; decorated = state?.getString("decorated"); decoratedDark = state?.getBoolean("decorated_dark") == true; val s = state?.getString("said")
        if (again != null) again.let { (p, y) -> theme(p.set, p.look, p.ticked(), p.dark); scroll.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener { override fun onGlobalLayout() { scroll.viewTreeObserver.removeOnGlobalLayoutListener(this); scroll.scrollTo(0, y) } }) }
        else if (state != null && undoing != null) { undoing = this; reading() } else if (s != null) finished(s) else if (state?.getBoolean("worn") == true) dressed()
        else if (intent.getBooleanExtra(EXTRA_UNDO, false)) { text(str(R.string.undo_title), 20f); text(str(R.string.undo_text)); undoButton() }
        else if (u == null && intent.getBooleanExtra(EXTRA_LAUNCHERS, false)) launchers()
        else if (intent.hasExtra(EXTRA_TRIED)) Themes.trying.let { c -> if (c != null) theme(c.set, state?.getInt("look") ?: c.look, c, c.dark) else finish() }
        else if (intent.hasExtra(EXTRA_THEME)) { val f = intent.getStringExtra(EXTRA_THEME)!!; Themes(App.of(this)).all()[f]?.let { theme(it, look) } ?: finish() }
        else if (intent.hasExtra(EXTRA_READY)) Themes(App.of(this)).ready().getOrNull(intent.getStringExtra(EXTRA_READY)!!.toIntOrNull() ?: -1)?.let { theme(it, look) } ?: finish()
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
    private fun show(x: Any) { if (x is ThemeSet) theme(x, look) else preview(x as ImportResult) }

    private fun <T> load(show: (T) -> Unit, read: () -> T) {
        reading()
        thread {
            val r = try {
                Result.success(read())
            } catch (e: IOException) { Result.failure(e) } catch (e: SecurityException) { Result.failure(e) } catch (e: OutOfMemoryError) { Result.failure(BackupException(str(R.string.error_too_large), e)) }
            catch (e: StackOverflowError) { Result.failure(BackupException(str(R.string.error_not_nova), e)) }
            runOnUiThread { if (!isDestroyed) r.fold(show) { e -> box.removeAllViews(); text(if (e is BackupException) e.message!! else str(R.string.file_not_read)); button(str(R.string.choose_other_file)) { choose() } } }
        }
    }

    // ---- Themes ---------------------------------------------------------------------------------------------------

    private var exported: ThemeSet? = null
    /** Which of the looks of the theme is being looked at. */
    private var look = 0
    /** What else can be done with it, by what that is called. */
    private var more: List<Pair<Int, () -> Unit>> = emptyList(); set(v) { field = v; invalidateOptionsMenu() }
    override fun onCreateOptionsMenu(m: android.view.Menu): Boolean { more.forEachIndexed { i, (words, act) -> m.add(0, i + 1, i, words).setOnMenuItemClickListener { act(); true } }; return true }
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val t = exported
        if (uri != null && t != null) try { contentResolver.overwrite(uri) { it.write(ThemeFile.write(t)) }; toast(str(R.string.theme_saved)) } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()

    /** The kept theme that a picture is being chosen for. */
    private var decorated: String? = null; private var decoratedDark = false
    private val image = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val file = decorated; val t = file?.let { Themes(App.of(this)).all()[it] }
        val half = page?.dark; val dark = decoratedDark
        if (uri != null && t != null) load<ThemeSet>({ theme(it, look, dark = half) }) {
            ThemeFile.hang(this, t, look.coerceAtMost(t.looks.size - 1), Wallpapers.read(contentResolver, uri, resources.displayMetrics.run { maxOf(widthPixels, heightPixels) }), dark).also(Themes(App.of(this))::keep)
        }
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("decorated", decorated); o.putBoolean("decorated_dark", decoratedDark); o.putInt("look", look); o.putParcelable("from", from); o.putString("said", said); o.putBoolean("worn", worn) }

    /** What a theme looks like and what it changes: its look number [at], out of those it has. [was] is what was ticked before. */
    private fun theme(given: ThemeSet, at: Int = 0, was: Choice? = null, /** What it is in the dark, or by day. Null: whatever it would be now. */ dark: Boolean? = null) {
        shown = true; title = str(R.string.page_themes)
        val themes = Themes(App.of(this))
        // A file of a theme that the user keeps already, or of another state of that.
        val mine = if (given.file != null || given.own) null else themes.all().values.firstOrNull { it.id == given.id && given.id.isNotEmpty() }
        val set = mine?.takeIf { it.doc.toString() == given.doc.toString() } ?: given; val other = mine.takeIf { set === given }
        look = at.coerceIn(set.looks.indices)
        val colours = worn(this, set.looks[look], dark, was); page = Shown(set, look, dark, { was }, colours); if (!wear(colours)) return
        box.removeAllViews(); OneLook(set, other, dark, was, colours).show()
    }

    /** The page of the look of [set] that is being looked at. [other]: what the user keeps of the same theme, if that is not just this. For the rest see [theme]. */
    private inner class OneLook(private val set: ThemeSet, private val other: ThemeSet?, private val dark: Boolean?, private val was: Choice?, private val colours: Shades?) {
        private val a = this@ImportActivity; private val app = App.of(a); private val themes = Themes(app)
        private val t = set.looks[look]; private val file = set.file; private val keep = !set.own; private val night = themes.isDark(t, dark)
        private val name = set.name.ifEmpty { str(R.string.unnamed_theme) }
        private val picture = android.widget.ImageView(a).apply { id = R.id.theme_picture; contentDescription = str(R.string.theme_preview) }

        // What can be ticked. Null: this look has nothing of the kind.
        private var stays: Map<Pref<String>, CheckBox> = emptyMap()
        private var restyle: CheckBox? = null; private var widgets: CheckBox? = null; private var wall: CheckBox? = null; private var moves: CheckBox? = null
        private lateinit var saveFirst: CheckBox
        /** Icons that the user has chosen by hand. */
        private val picked = (app.store.items.filter { it.customIcon }.mapNotNull { it.icon } + app.store.overrides.filter { '/' in it.key }.mapNotNull { it.value.icon }).distinctBy { it.contentHashCode() }
        private fun choice() = Choice(set, look, keep && other == null, stays.filterValues { it.isChecked }.keys.toList() + listOfNotNull(P.widgetStyle.takeIf { widgets?.isChecked == false }), restyle?.isChecked, saveFirst.isChecked, wall?.isChecked == true, moves?.isChecked ?: was?.moves ?: true, dark)

        fun show() {
            head(); dayOrNight()
            box.addView(Hole(a).apply { part = null; addView(picture, LinearLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(dp(200), dp(360)).apply { topMargin = dp(10); bottomMargin = dp(10); gravity = android.view.Gravity.CENTER_HORIZONTAL })
            val variants = if (set.looks.size > 1) Lines(a).also { box.addView(it, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }) } else null
            box.addView(pill(str(R.string.theme_try)) { tryOn() }.apply { id = R.id.theme_try }, LinearLayout.LayoutParams(-2, -2).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
            text(str(R.string.theme_changes), 14f); pack(); ticks()
            page = Shown(set, look, dark, ::choice, colours); draw()
            variants?.let(::fill)
            if (t.unknown.isNotEmpty()) { text(str(R.string.theme_unknown), 13f); text(t.unknown.joinToString("\n") { "     $it" }, 12f) }
            button(str(R.string.theme_apply), true) { use() }
            if (other != null) replaces(other) else if (keep && file == null) button(str(R.string.theme_keep)) { attempt { themes.keep(set); finish() } }
            more = options()
        }

        private fun head() {
            text(t.name.ifEmpty { str(R.string.unnamed_theme) }, 22f)
            listOfNotNull(t.author.takeIf { it.isNotEmpty() }?.let { str(R.string.theme_by, it) }, if (set.own || set.doc.optString("version").isEmpty()) null else str(R.string.theme_version, set.version)).joinToString(" · ").let { if (it.isNotEmpty()) text(it, 14f) }
            ThemeWords.text(a, set.doc, "about").let { if (it.isNotEmpty()) text(it, 14f) }
        }

        /** Whatever goes with dark mode can be seen both ways. */
        private fun dayOrNight() {
            if (themes.changes(t)) box.addView(Lines(a, middle = true).apply {
                for ((name, words, on) in listOf(Triple(R.id.theme_day, R.string.light_mode, !night), Triple(R.id.theme_night, R.string.page_night, night))) addView(chip(context, name, str(words), on) { theme(set, look, page?.ticked?.invoke(), name == R.id.theme_night) })
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        /** The icon pack that this look is made for. */
        private fun pack() {
            val lacks = themes.missing(t)
            if (lacks != null) {
                text(str(R.string.theme_pack_missing, lacks.name), 14f)
                button(str(R.string.theme_pack_get)) { waits = { if (themes.missing(t) == null) { waits = null; theme(set, look, choice(), dark) } }; get(lacks.pkg) }
            } else if (t.pack != null) text(str(R.string.name_and_value, str(R.string.icon_pack), t.pack.name), 14f)
        }

        private fun tick(name: Int, words: Int, on: Boolean) = CheckBox(a).apply { id = name; text = str(words); isChecked = on }.also(box::addView)
        private fun ticks() {
            // A look that the user keeps is put on as it is, unless they say otherwise. One from elsewhere leaves what they have chosen alone.
            stays = themes.takes(t).associateWith { p ->
                val (name, words) = when { p === P.iconShape -> R.id.theme_own_icon_shape to R.string.theme_own_icon_shape; p === P.iconPack -> R.id.theme_own_pack to R.string.theme_own_pack; else -> R.id.theme_own_folder_shape to R.string.theme_own_folder_shape }
                tick(name, words, if (was != null) p in was.mine else file == null)
            }
            val styled = (t.settings[P.iconStyle.key] ?: "NORMAL") != "NORMAL" || Support.themedIcons && t.settings[P.monochrome.key] == true
            if (picked.isNotEmpty() && styled) restyle = tick(R.id.theme_own_icons, R.string.style_own_icons, was?.restyle ?: app.prefs[P.styleOwnIcons])
            if (themes.dresses(t)) widgets = tick(R.id.theme_widgets, R.string.theme_widgets, was == null || P.widgetStyle !in was.mine)
            if (t.hasWallpaper && Paper.settable(a)) wallpaper()
            saveFirst = tick(R.id.theme_save_first, R.string.save_look_first, was?.saveFirst == true)
            (stays.values + listOfNotNull(restyle)).forEach { it.setOnCheckedChangeListener { _, _ -> draw() } }
        }
        private fun wallpaper() {
            val wall = tick(R.id.theme_wallpaper, R.string.theme_wallpaper, was?.wallpaper ?: true).also { wall = it }; val first = box.childCount
            if (t.moves && Alive.works(a)) { moves = tick(R.id.theme_moves, R.string.theme_moves, was?.moves ?: true); text(str(R.string.theme_moves_about), 13f) }
            val moving = (first until box.childCount).map(box::getChildAt)
            fun still() = moving.forEach { it.visibility = if (wall.isChecked) View.VISIBLE else View.GONE }
            still(); text(str(R.string.theme_wallpaper_about), 13f)
            // Some colours come from the wallpaper.
            wall.setOnCheckedChangeListener { _, _ -> still(); if (worn(a, t, dark, choice()) == shades) draw() else theme(set, look, choice(), dark) }
        }

        private fun draw() = choice().let { c -> picture.setImageBitmap(ThemePicture.draw(a, themes.with(t, c.mine), dp(200), dp(360), clear = true, hang = c.wallpaper, own = picked.take(3), restyle = c.restyle == true, dark = dark)) }

        /** Shows all looks of the theme in [row]. What is ticked for one of them holds for the others, except where they have nothing of the kind. */
        private fun fill(row: ViewGroup) {
            // Names have as much room in large letters.
            val grown = (android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics) / dp(14)).coerceIn(1f, 2f); val wide = (72 * grown).toInt()
            fun go(i: Int) { if (i != look) theme(set, i, choice().let { c -> Choice(set, i, c.keep, c.mine, c.restyle, c.saveFirst, wall?.isChecked ?: true, c.moves) }, dark) }
            for (i in set.looks.indices) row.addView(Shelf.card(a, Shelf.variant(a, set, i, i == look, dark) { go(i) }, dp(wide), dp(wide * 16 / 9)), ViewGroup.LayoutParams(dp(wide), -2))
        }

        private fun tryOn() {
            Themes.trying = choice(); themes.tryOn(choice())
            // The way back opens this page anew, on top of the settings.
            startActivity(Intent(a, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.TRIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finishAffinity()
        }
        private fun use() {
            val c = choice()
            try { themes.use(c) } catch (e: IOException) { text(str(R.string.import_stopped, e.message.orEmpty())); return }
            dressed()
            if (c.wallpaper) themes.hang(c, ::startActivity, ::hung)
        }

        // ---- What the user keeps
        private fun kept(new: ThemeSet) = themes.keep(new).let { themes.all().getValue(it) }
        private fun attempt(f: () -> Unit) = try { f() } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
        /** Keeps [new] in the place of this one and goes on with it. */
        private fun change(new: ThemeSet, to: Int = look) = attempt { val c = choice(); theme(kept(new), to, Choice(new, to.coerceAtMost(new.looks.size - 1), c.keep, c.mine, c.restyle, c.saveFirst, c.wallpaper || !t.hasWallpaper, c.moves), dark) }
        /** Offers to put this in the place of [other]. */
        private fun replaces(other: ThemeSet) {
            text(str(R.string.theme_have, other.version, set.version))
            button(str(if (ThemeFile.later(set.version, other.version)) R.string.theme_update else R.string.theme_replace)) { attempt {
                val worn = themes.wears(other); val new = ThemeFile.update(a, other, set); val now = kept(ThemeSet(new.doc, new.pictures, new.looks, other.file))
                // One that is in use changes at once.
                if (worn != null) themes.again(now, maxOf(0, now.looks.indexOfFirst { it.variant == other.looks[worn].variant })).let { c -> themes.use(c); if (c.wallpaper) themes.hang(c, ::startActivity) {} }
                toast(str(R.string.theme_replaced)); finish()
            } }
        }

        /** What is in the menu: first what changes a theme that the user keeps, then what makes another of it. */
        private fun options(): List<Pair<Int, () -> Unit>> = (if (file != null) changes(file) else emptyList()) + (if (keep && file == null) emptyList() else copies()) +
            (if (file != null) listOf(R.string.theme_delete to { themes.drop(file); finish() }) else emptyList())
        private fun changes(file: String): List<Pair<Int, () -> Unit>> {
            val several = set.looks.size > 1; val hangs = t.half(night).run { wallpaper != null || painted != null }; val inDark = night && t.dark != null
            return listOfNotNull(
                R.string.theme_details to { ask(R.string.theme_details, listOf(Triple(R.id.theme_name, R.string.theme_name, set.name), Triple(R.id.theme_author, R.string.theme_author, set.author), Triple(R.id.theme_version, R.string.theme_version_name, set.version))) { (n, by, v) -> change(ThemeFile.details(a, set, n.ifEmpty { set.name }, by, v.ifEmpty { set.version })) } },
                if (!several) null else R.string.variant_rename to { ask(R.string.variant_rename, listOf(Triple(R.id.theme_name, R.string.theme_name, Shelf.name(a, set, look)))) { (n) -> if (n.isNotEmpty()) change(ThemeFile.call(a, set, look, n)) } },
                if (!several) null else R.string.variant_delete to { change(ThemeFile.drop(a, set, look), maxOf(0, look - 1)) },
                (if (hangs) R.string.theme_change_wallpaper else R.string.theme_add_wallpaper) to { decorated = file; decoratedDark = inDark; image.ask(a, "image/*") },
                if (!hangs) null else R.string.theme_remove_wallpaper to { change(ThemeFile.hang(a, set, look, null, inDark)) },
            )
        }
        private fun copies(): List<Pair<Int, () -> Unit>> = listOf(
            R.string.theme_copy to { attempt { val twin = ThemeFile.twin(a, set, str(R.string.theme_copy_name, name), themes.newId()); theme(kept(twin), look) } },
            R.string.share to { attempt { share() } },
            R.string.theme_export to { exported = set; export.ask(a, fileName(name)) },
        )
        private fun share() {
            val to = File(cacheDir, "shared"); to.deleteRecursively(); to.mkdirs(); val f = File(to, fileName(name)); f.writeBytes(ThemeFile.write(set))
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(a, "$packageName.files", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        }
    }
    /** What to look at anew once the user is back from the app store. */
    private var waits: (() -> Unit)? = null
    override fun onResume() { super.onResume(); waits?.invoke(); Themes(App.of(this)).answered({ lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }, ::hung) }
    private fun hung(ok: Boolean) { if (!ok && !isDestroyed) toast(str(R.string.theme_wallpaper_failed)) }
    private fun get(pkg: String) {
        for (at in listOf("market://details?id=", "https://play.google.com/store/apps/details?id=")) try { return startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(at + pkg))) } catch (_: android.content.ActivityNotFoundException) { } catch (_: SecurityException) { }
        toast(str(R.string.no_app_opens))
    }
    private fun fileName(name: String) = name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "theme" } + ".miratheme"

    /** Asks for a line of text for each of [fields]: the name of the view, what it is for, and what is in there now. */
    private fun ask(title: Int, fields: List<Triple<Int, Int, String>>, done: (List<String>) -> Unit) {
        val views = fields.map { (name, _, now) -> TextField(this).apply { id = name; setSingleLine(); setText(now) } }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0)
            views.forEachIndexed { i, v -> if (views.size > 1) addView(TextView(context).apply { text = str(fields[i].second); textSize = 13f; labelFor = v.id; setPaddingRelative(dp(4), dp(8), 0, 0) }) else v.hint = str(fields[i].second); addView(v) }
        }
        Question(this).setTitle(str(title)).setView(ScrollView(this).apply { addView(list) }).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.save)) { _, _ -> done(views.map { it.text.toString().trim() }) }.show()
    }

    /** What comes now is no page of a theme, and has the colours of all settings again. */
    private fun leave() { if (page == null) return; page = null; wear(colours(this)) }

    private fun dressed() {
        worn = true; shown = true; title = str(R.string.page_themes); more = emptyList(); leave()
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
            try { undo.outputStream().use { MiraBackup.write(app.store.snapshot(app.prefs), it, worn = Themes(app).state(), here = true) } } catch (e: IOException) { text(str(R.string.import_stopped, e.message.orEmpty())); return@button }
            val gone = setOf(AppRepo.Missing.NOT_INSTALLED, AppRepo.Missing.ARCHIVED)
            val known = s.overrides.filter { !it.remembered || app.apps.whyMissing(it.key.drop(1)) in gone }
            val keep = if (icons.isChecked) known else known.filter { it.title != null }.map { AppOverride(it.key, it.title, null) }
            try {
                val prefs = if (r.partial && settings.isChecked) app.prefs.snapshot() + s.prefs else s.prefs
                app.store.apply(Snapshot(s.items, s.groups, s.hidden, keep, prefs), app.prefs, layout.isChecked, drawer.isChecked, settings.isChecked)
                if (icons.isChecked && !drawer.isChecked) known.filter { it.icon != null }.forEach { app.store.setOverride(AppOverride(it.key, app.store.overrides[it.key]?.title ?: it.title, it.icon)) }
                // A theme that was in use has gone along with the settings, unless the backup brings one.
                if (settings.isChecked) try { r.fonts.forEach { (name, body) -> Fonts.put(app, name, body) }; Themes(app).add(r.themes); if (!r.partial) Themes(app).restore(r.worn) } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
            } catch (e: android.database.SQLException) { text(str(R.string.import_failed, e.message.orEmpty())); return@button }
            catch (e: IOException) { text(str(R.string.import_failed, e.message.orEmpty())); return@button }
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
            undoing = this; reading(); val app = App.of(this)
            thread {
                val r = try { Result.success(MiraBackup.readAny(app, f.inputStream(), here = true)) } catch (e: IOException) { Result.failure(e) }
                android.os.Handler(app.mainLooper).post {
                    val said = try { goBack(app, r.getOrThrow()); str(R.string.undo_done) } catch (e: IOException) { str(R.string.undo_failed, e.message.orEmpty()) }
                    undoing?.takeIf { !it.isDestroyed }?.finished(said); undoing = null
                }
            }
        }
    }
    private fun reading() { shown = true; box.removeAllViews(); text(str(R.string.reading)) }

    private fun done(s: String) { refresh(App.of(this)); finished(s) }

    private fun finished(s: String) {
        said = s; shown = true
        box.removeAllViews(); text(s, 20f)
        setResult(RESULT_OK)
        if (intent.getBooleanExtra(EXTRA_SETUP, false)) button(str(R.string.next), true) { finish() } else button(str(R.string.go_home), true) { startActivity(Intent(this, LauncherActivity::class.java)); finish() }
        undoButton()
    }

    companion object {
        /** The page that shows how undoing went. That goes on if the screen starts anew meanwhile, or if it is left. */
        private var undoing: ImportActivity? = null
        private fun goBack(app: App, to: ImportResult) { app.store.apply(to.snapshot, app.prefs, layout = true, drawer = true, settings = true); try { Themes(app).restore(to.worn) } finally { refresh(app) } }
        private fun refresh(app: App) { app.icons.forgetAll(); app.apps.reload(); app.changed() }

        /** The page that is made anew, and how far down it was. */
        private var next: Pair<Shown, Int>? = null
        /** The colours of the page that is about to open: a screen has to know them earlier than what it is asked to show. */
        private var soon: Soon? = null
        private class Soon(val shades: Shades?)
        fun comes(c: android.content.Context, t: ThemeSet, look: Int) { soon = Soon(worn(c, t.looks[look], null, null)) }
        /** The colours of the settings with [t] on. */
        private fun worn(c: android.content.Context, t: Theme, dark: Boolean?, ticked: Choice?): Shades? {
            val themes = Themes(App.of(c)); val night = themes.isDark(t, dark); val hangs = ticked?.wallpaper ?: Paper.settable(c)
            return Shades.of(c, Prefs(c, themes.then(t, night)), night, if (hangs) ThemePicture.main(t.half(night)) else null)
        }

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
        /** Which of the looks of the theme. */
        const val EXTRA_LOOK = "theme_look"
        fun canUndo(c: android.content.Context) = File(c.filesDir, UNDO).exists()
    }
}
