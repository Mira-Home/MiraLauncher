package app.miralauncher.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.createBitmap
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.alive.LiveTile
import app.miralauncher.alive.Scenery
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeSet
import app.miralauncher.backup.Themes
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp
import java.io.IOException

/** Themes: those that the user keeps, and then Mira's own. */
internal class PickTheme(a: PickActivity) : Counter(a) {
    override val title = R.string.page_themes; override val all = R.string.themes_all; override val mine = R.string.themes_mine; override val ready = R.string.themes_ready; override val adds = R.string.theme_new
    private val app = App.of(a); private val themes = Themes(app); private val picked get() = a.picked; private val hangs = Paper.settable(a)
    private var worn: Pair<ThemeSet, Int>? = null

    override fun offers(): List<Offer> {
        val own = themes.all().values.toList(); val ready = themes.ready(); worn = (own + ready).firstNotNullOfOrNull { t -> themes.wears(t)?.let { t to it } }
        if (picked.leave == null) picked.leave = worn?.let { (t, i) -> themes.again(t, i).leave }.orEmpty()
        return (own.map { it to true } + ready.map { it to false }).map { (t, mine) -> Offer(t.file ?: t.id, t.name.ifEmpty { app.str(R.string.unnamed_theme) }, mine, worn?.first === t, t) }
    }
    private fun set(o: Offer) = o.thing as ThemeSet
    private fun look(o: Offer) = (picked.looks[o.key] ?: worn?.takeIf { o.inUse }?.second ?: 0).coerceIn(set(o).looks.indices)
    private fun theme(o: Offer) = set(o).looks[look(o)]
    private fun choice(o: Offer): Choice {
        val s = set(o); val i = look(o); val t = s.looks[i]; val leave = picked.leave.orEmpty(); val hung = picked.wallpaper && hangs && t.hasWallpaper
        // One that is in use goes on with what the user has chosen for it. One that they keep is put on as it is, and one of Mira's leaves their own shapes and icon pack alone.
        val was = if (o.inUse) themes.again(s, i) else null
        return Choice(s, i, keep = false, mine = was?.mine ?: if (s.file == null) themes.takes(t) else emptyList(), wallpaper = hung, moves = was?.takeIf { it.wallpaper }?.moves ?: true, dark = dark(t), leave = leave)
    }
    private fun dark(t: Theme) = picked.dark.takeIf { themes.changes(t) }

    override fun sameness(o: Offer): Any { val c = choice(o); return listOf(ThemePicture.sameness(app, themes.with(c.theme, c.mine, c.leave), c.dark), c.wallpaper, if (c.wallpaper) null else Paper.now?.id) }
    override fun picture(o: Offer, w: Int, h: Int, small: Boolean): Pair<Bitmap?, Bitmap?> {
        val c = choice(o); val t = themes.with(c.theme, c.mine, c.leave); val night = themes.isDark(c.theme, c.dark)
        val paper = (if (c.wallpaper) ThemePicture.paper(t.half(night), w, h) else null) ?: createBitmap(w, h).also { android.graphics.Canvas(it).drawPaint(Paper.paint(w, h, null, 0f)) }
        return paper to ThemePicture.draw(app, t, w, h, clear = true, hang = c.wallpaper, dark = c.dark, bare = true)
    }
    override fun moves(o: Offer): Pair<Any, (Context) -> View>? {
        val c = choice(o); val p = c.theme.half(themes.isDark(c.theme, c.dark)).painted
        return if (c.wallpaper && c.theme.moves && p != null && p in Scenery.ALL && Alive.works(a)) p to { x -> LiveTile(x, p) } else null
    }
    override fun accent(o: Offer): Int {
        val c = choice(o); val t = themes.with(c.theme, c.mine, c.leave); val night = themes.isDark(t, c.dark)
        return Shades.of(app, Prefs(app, themes.then(t, night)), night, if (c.wallpaper) ThemePicture.main(t.half(night)) else null)?.page?.accent ?: Shades.ORANGE
    }

    override fun line(o: Offer, to: FrameLayout) {
        val t = theme(o); val s = set(o)
        val first = if (o.inUse && look(o) == worn?.second) a.str(R.string.theme_in_use) else if (s.looks.size > 1) Shelf.name(a, s, look(o)) else if (o.mine) t.author.takeIf { it.isNotEmpty() }?.let { a.str(R.string.theme_by, it) } ?: a.str(R.string.theme_mine) else null
        val modes = a.str(if (themes.changes(t)) R.string.theme_both else if (themes.isDark(t)) R.string.theme_dark else R.string.theme_light)
        to.addView(a.words(13f).apply { id = R.id.pick_line; gravity = Gravity.TOP or Gravity.START; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = listOfNotNull(first, modes).joinToString(" · "); maxLines = 2; always(0xC8FFFFFF.toInt()) }, FrameLayout.LayoutParams(-1, -1))
    }

    override fun tiny(o: Offer, w: Int, h: Int): Pair<Bitmap?, Bitmap?> { val c = choice(o); val t = themes.with(c.theme, c.mine, c.leave); return picture(o, w, h, true).first to ThemePicture.draw(app, t, w, h, clear = true, dark = c.dark, bare = true, one = true) }

    override fun side(o: Offer): Int { val n = set(o).looks.size; return (if (n > 1) n * a.dp(44) else 0) + (ways(o)?.let(a::wide) ?: 0) }
    /** What tells the variants from each other best. */
    private fun colours(s: ThemeSet): List<Int> {
        val all = s.looks.map { t -> Prefs(app, themes.then(t, themes.isDark(t, dark(t)))) }; fun <T : Any> of(x: app.miralauncher.model.Pref<T>, y: (T) -> Int) = all.map { p -> y(p[x]) or 0xFF000000.toInt() }
        val flat = all.all { it[P.iconStyle] == "GLYPH" }
        return (if (flat) listOf(P.iconGlyph, P.iconTile) else emptyList()).plus(listOf(P.drawerColor, P.folderIconColor, P.dockColor, P.searchBarColor)).map { x -> of(x) { it } }.maxBy { it.distinct().size }
    }
    /** One dot for each variant. */
    override fun choices(o: Offer, to: FrameLayout) {
        val s = set(o); if (s.looks.size < 2) return; val now = look(o); val shades = colours(s)
        val row = LinearLayout(a); var at: View? = null
        for (i in s.looks.indices) row.addView(ImageView(a).apply {
            id = R.id.theme_variant; val on = i == now; fun dot(c: Int, size: Int, line: Int = 0) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); val d = a.dp(size); setSize(d, d); if (line != 0) setStroke(a.dp(2), line) }
            setImageDrawable(android.graphics.drawable.LayerDrawable(arrayOf(dot(0, 38, if (on) Color.WHITE else 0), dot(shades[i], 28))).apply { val d = a.dp(5); setLayerInset(1, d, d, d, d) })
            scaleType = ImageView.ScaleType.CENTER; contentDescription = Shelf.name(a, s, i); isSelected = on; background = Look.pressable(0, a.dp(24).toFloat())
            setOnClickListener { if (!on) { picked.looks[o.key] = i; a.changed() } }; if (on) at = this
        }, LinearLayout.LayoutParams(a.dp(44), a.dp(48)))
        // More than there is room for can be scrolled, and the chosen one is in view.
        to.addView(HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(row); post { at?.let { v -> scrollTo(v.left - (width - v.width) / 2, 0) } } }, FrameLayout.LayoutParams(-2, -1, Gravity.START))
    }

    override fun ways(o: Offer): Ways? { val t = theme(o); if (!themes.changes(t)) return null
        return Ways(Triple(R.id.theme_day, R.drawable.ic_sun, R.string.light_mode), Triple(R.id.theme_night, R.drawable.ic_page_night, R.string.page_night), themes.isDark(t, picked.dark)) { picked.dark = it; a.changed() } }

    override fun more() = a.round(R.drawable.ic_sliders, R.string.theme_parts, PickActivity.SOFT, Color.WHITE) { a.chosen?.let(::parts) }.apply { id = R.id.pick_parts }
    private fun parts(o: Offer) {
        val has = hangs && theme(o).hasWallpaper; val names = listOfNotNull(R.string.colours, R.string.icons, R.string.menu_wallpaper.takeIf { has }); val leave = picked.leave.orEmpty()
        val on = booleanArrayOf(Choice.COLORS !in leave, Choice.ICONS !in leave, picked.wallpaper)
        Question(a).setTitle(a.str(R.string.theme_parts)).setMultiChoiceItems(names.map { a.str(it) }.toTypedArray(), on.copyOf(names.size)) { _, i, yes -> on[i] = yes }.setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> picked.leave = setOfNotNull(Choice.COLORS.takeIf { !on[0] }, Choice.ICONS.takeIf { !on[1] }); if (has) picked.wallpaper = on[2]; a.changed() }.show()
    }

    override val said = listOf(R.string.theme_apply, R.string.theme_in_use)
    override fun words(o: Offer): Pair<Int, Boolean> {
        val same = o.inUse && look(o) == worn?.second && picked.leave.orEmpty() == themes.again(set(o), look(o)).leave
        return if (same) R.string.theme_in_use to false else R.string.theme_apply to (picked.leave.orEmpty().size < Choice.PARTS.size || picked.wallpaper && hangs && theme(o).hasWallpaper)
    }
    override fun use(o: Offer) {
        val c = choice(o)
        try { themes.use(c) } catch (e: IOException) { return a.toast(a.str(R.string.import_stopped, e.message.orEmpty())) }
        a.toast(R.string.theme_applied); a.renew(o.key); a.invalidateOptionsMenu()
        if (c.wallpaper && !(o.inUse && !themes.again(c.set, c.look).wallpaper)) themes.hang(c, a::start, a::hung)
    }
    /** On the real home screen. */
    override fun open(o: Offer) {
        val c = choice(o); Themes.trying = c; themes.tryOn(c)
        a.startActivity(Intent(a, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.TRIAL).putExtra(LauncherActivity.EXTRA_AT, LauncherActivity.PICKER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); a.finishAffinity()
    }

    override fun add() { val ways = listOf(R.string.save_this_look to ::save, R.string.theme_studio to ::studio, R.string.import_theme to ::import)
        Question(a).setTitle(a.str(R.string.theme_new)).setItems(ways.map { a.str(it.first) }.toTypedArray()) { _, i -> ways[i].second() }.setNegativeButton(android.R.string.cancel, null).show() }
    private fun save() = SaveLook.ask(a, { PickActivity.want = themes.all().keys.maxOrNull(); a.renew(PickActivity.want); PickActivity.want = null }) { file, look -> waits = file to look; a.photo.ask(a, "image/*") }
    private fun studio() = a.start(Intent(a, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "themes_studio"))
    private fun import() = a.start(Intent(a, ImportActivity::class.java))
    /** The picture of the present wallpaper, for the theme that was just saved. */
    fun picture(uri: Uri) { val (file, look) = waits ?: return; waits = null; SaveLook.hang(app, uri, file, look) { failed -> if (failed != null) a.toast(app.str(R.string.backup_failed, failed)); if (!a.isDestroyed) a.renew() } }

    override fun menu(m: Menu, o: Offer?) {
        m.add(R.string.theme_options).setOnMenuItemClickListener { a.chosen?.let(::details); true }
        for ((name, act) in listOf(R.string.save_this_look to ::save, R.string.theme_studio to ::studio, R.string.import_theme to ::import)) m.add(name).setOnMenuItemClickListener { act(); true }
        if (themes.canUndo) m.add(R.string.undo_theme).setOnMenuItemClickListener { themes.undo(); a.renew(); a.invalidateOptionsMenu(); true }
    }
    /** All else that can be done with it, on a page of its own. */
    private fun details(o: Offer) { val s = set(o); val i = look(o); ImportActivity.comes(a, s, i)
        a.start(Intent(a, ImportActivity::class.java).apply { if (s.file != null) putExtra(ImportActivity.EXTRA_THEME, s.file) else putExtra(ImportActivity.EXTRA_READY, themes.ready().indexOfFirst { it.id == s.id }.toString()) }.putExtra(ImportActivity.EXTRA_LOOK, i)) }

    private companion object { /** Kept while the user chooses a picture, as the page may start anew meanwhile. */ var waits: Pair<String, Int>? = null }
}
