package app.miralauncher.settings

import android.Manifest
import app.miralauncher.LongScreenshots
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.*
import java.io.IOException
import java.time.LocalDate
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.Report
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.count
import app.miralauncher.icons.IconPack
import app.miralauncher.model.*
import app.miralauncher.online.Net
import app.miralauncher.online.Online
import app.miralauncher.online.SiteIcon
import app.miralauncher.online.Suggest
import app.miralauncher.online.Place
import app.miralauncher.apps.SmartFolders
import app.miralauncher.service.ActionService
import app.miralauncher.service.Clock
import app.miralauncher.service.BadgeService
import app.miralauncher.str
import app.miralauncher.ui.dp
import app.miralauncher.ui.Actions
import app.miralauncher.ui.Feed
import androidx.core.widget.doAfterTextChanged
import app.miralauncher.ui.privateKeyboard
import app.miralauncher.ui.Look
import app.miralauncher.ui.OwnFeed

/** Pads content clear of the system bars, which apps now draw behind. */
fun AppCompatActivity.fitSystemBars(v: View) {
    // From Android 15 the page itself shows behind the status bar, so a light page needs dark status icons.
    val night = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
    if (android.os.Build.VERSION.SDK_INT >= 35) androidx.core.view.WindowInsetsControllerCompat(window, v).isAppearanceLightStatusBars = !night
    ViewCompat.setOnApplyWindowInsetsListener(v) { x, i ->
        val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()); x.setPadding(b.left, b.top, b.right, b.bottom); WindowInsetsCompat.CONSUMED
    }
}

class SettingsActivity : AppCompatActivity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); showWallpaper()
        fitSystemBars(findViewById(android.R.id.content))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (state == null) {
            val id = intent.getStringExtra(EXTRA_PAGE)?.takeIf { it in Page.TITLES }; val at = intent.getIntExtra(EXTRA_AT, -1)
            fun page(id: String?) = Page().apply { arguments = Bundle().apply { putString("page", id); putInt("at", at) } }
            // Back from a preview, the way out is through the list of pages again.
            supportFragmentManager.beginTransaction().replace(android.R.id.content, page(if (at < 0) id else null)).commit()
            if (at >= 0 && id != null) supportFragmentManager.beginTransaction().replace(android.R.id.content, page(id)).addToBackStack(id).commit()
        }
        supportFragmentManager.addOnBackStackChangedListener { retitle() }
    }

    private val page get() = supportFragmentManager.findFragmentById(android.R.id.content) as? Page

    override fun onCreateOptionsMenu(m: android.view.Menu): Boolean {
        val id = page?.arguments?.getString("page")
        if (id != null && id in Page.SHOWN) m.add(R.string.full_preview).setIcon(R.drawable.ic_eye).setIconTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT)
            .setOnMenuItemClickListener {
                val at = (page?.listView?.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)?.findFirstVisibleItemPosition() ?: 0
                startActivity(Intent(this, app.miralauncher.ui.LauncherActivity::class.java).putExtra(app.miralauncher.ui.LauncherActivity.EXTRA_PREVIEW, id).putExtra(app.miralauncher.ui.LauncherActivity.EXTRA_AT, at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); true
            }
        return true
    }

    override fun onResume() { super.onResume(); retitle() }

    companion object {
        const val EXTRA_PAGE = "app.miralauncher.PAGE"
        /** Coming back from a preview: how far the page was scrolled. */
        const val EXTRA_AT = "app.miralauncher.AT"
    }

    fun retitle() {
        invalidateOptionsMenu()
        val s = supportFragmentManager.findFragmentById(android.R.id.content)?.arguments?.getString("page")
        val i = s?.takeIf { it.startsWith(Page.CARD) }?.removePrefix(Page.CARD)?.toInt()
        title = if (i != null) Card.read(App.of(this).prefs[P.cards]).getOrNull(i)?.title?.ifEmpty { null } ?: str(R.string.card_n, i + 1) else getString(Page.TITLES[s] ?: R.string.settings_name)
    }

    override fun onOptionsItemSelected(i: MenuItem): Boolean {
        if (i.itemId == android.R.id.home) { onBackPressedDispatcher.onBackPressed(); return true }
        return super.onOptionsItemSelected(i)
    }
}

/** Android otherwise cuts a text off after ten lines. */
private class LongText(c: android.content.Context) : Preference(c) {
    override fun onBindViewHolder(h: PreferenceViewHolder) { super.onBindViewHolder(h); (h.findViewById(android.R.id.summary) as? android.widget.TextView)?.run { maxLines = Int.MAX_VALUE; setTextIsSelectable(true) } }
}

/** A line to read, not to tap. The one of this phone's version stands out. */
private class VersionLine(c: android.content.Context, private val here: Boolean) : Preference(c) {
    init { isSelectable = false; isIconSpaceReserved = false }
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val accent = context.getColor(R.color.card_accent)
        (h.findViewById(android.R.id.icon) as? android.widget.ImageView)?.run { imageTintList = if (summary == context.str(R.string.works_here)) android.content.res.ColorStateList.valueOf(accent) else (h.findViewById(android.R.id.summary) as android.widget.TextView).textColors }
        h.itemView.background = if (here) android.graphics.drawable.InsetDrawable(Look.rounded(accent and 0x26FFFFFF, context.dp(16).toFloat()), context.dp(8), 0, context.dp(8), 0) else null
        (h.findViewById(android.R.id.title) as? android.widget.TextView)?.run { typeface = if (here) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT; isSingleLine = false }
        (h.findViewById(android.R.id.summary) as? android.widget.TextView)?.maxLines = Int.MAX_VALUE
    }
}

/** Shows its value with the unit behind it, and has buttons for a single step, which a finger on a slider rarely hits. */
private class Slider(c: android.content.Context, private val unit: String) : SeekBarPreference(c) {
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val bar = h.findViewById(androidx.preference.R.id.seekbar) ?: return
        val row = bar.parent as android.widget.LinearLayout
        if (row.findViewWithTag<View>(TAG) == null) {
            row.addView(step(R.drawable.ic_minus), row.indexOfChild(bar)); row.addView(step(R.drawable.ic_plus), row.indexOfChild(bar) + 1)
        }
        val at = row.indexOfChild(bar)
        fun set(v: View, by: Int, about: Int) {
            v.contentDescription = context.str(about, title.toString())
            v.setOnClickListener { value = (value + by).coerceIn(min, max) }
        }
        set(row.getChildAt(at - 1), -seekBarIncrement, R.string.less); set(row.getChildAt(at + 1), seekBarIncrement, R.string.more_of)
        // The value is set again on every move, by code that cannot be changed from here. A filter sees all of them.
        val v = h.findViewById(androidx.preference.R.id.seekbar_value) as? android.widget.TextView ?: return
        v.filters = if (unit.isEmpty()) emptyArray() else arrayOf(android.text.InputFilter { s, a, b, _, _, _ -> s.subSequence(a, b).toString().let { if (it.isEmpty() || it.endsWith(unit)) null else if (unit == "%") it + unit else "$it $unit" } })
        v.text = value.toString()
        v.background = android.util.TypedValue().also { context.theme.resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, it, true) }.resourceId.let(context::getDrawable)
        v.setOnClickListener { type() }
    }

    /** An exact value, typed. */
    private fun type() {
        val field = android.widget.EditText(context).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(value.toString()); selectAll(); gravity = android.view.Gravity.CENTER }
        val box = android.widget.FrameLayout(context).apply { setPadding(context.dp(24), context.dp(8), context.dp(24), 0); addView(field) }
        val d = AlertDialog.Builder(context).setTitle(context.str(R.string.value_between, title.toString(), min, max)).setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ -> field.text.toString().toIntOrNull()?.let { value = it.coerceIn(min, max) } }.setNegativeButton(android.R.string.cancel, null).create()
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show(); field.requestFocus()
    }

    private fun step(icon: Int) = android.widget.ImageView(context).apply {
        tag = TAG; setImageResource(icon); scaleType = android.widget.ImageView.ScaleType.CENTER
        val out = android.util.TypedValue(); context.theme.resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, out, true); setBackgroundResource(out.resourceId)
        layoutParams = android.widget.LinearLayout.LayoutParams(context.dp(40), context.dp(48))
    }

    private companion object { const val TAG = "step" }
}

/** One settings screen. Keys and defaults come from [P], so a screen only has to say how each setting is presented. */
class Page : PreferenceFragmentCompat() {
    /** Kept for good: an answer to a question can arrive just after this page has closed, and still has to be written down. */
    private lateinit var ctx: android.content.Context
    override fun onAttach(c: android.content.Context) { ctx = c; super.onAttach(c) }
    private fun str(@androidx.annotation.StringRes id: Int, vararg a: Any) = ctx.str(id, *a)
    private fun count(@androidx.annotation.PluralsRes id: Int, n: Int) = ctx.count(id, n)
    private val app get() = App.of(ctx)
    private val p get() = app.prefs
    private lateinit var target: PreferenceGroup

    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { MiraBackup.write(app.store.snapshot(p), it) }
            toast(str(R.string.backup_saved))
        } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    private val saveReport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Report.write(app, reportPack).toByteArray()) }; toast(str(R.string.report_saved))
        } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    private val contacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) { p[P.searchContacts] = false; reload() } }
    private val calendar = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) { p[P.searchCalendar] = false; reload() } }
    private var pendingGesture: Pref<String>? = null
    /** The card, and the place on it, that the picker was opened for: -1 is the card itself. */
    private var pendingCard: IntArray? = null
    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val g = pendingGesture
        pendingIcon?.let { f -> pendingIcon = null; if (r.resultCode == android.app.Activity.RESULT_OK) f(r.data?.getByteArrayExtra(PickerActivity.RESULT_ICON)); return@registerForActivityResult }
        pendingCard?.let { (i, slot) ->
            pendingCard = null
            val all = Card.read(p[P.cards]); val c = all.getOrNull(i)
            if (r.resultCode == android.app.Activity.RESULT_OK && c != null) {
                val t = Launchable.parse(r.data?.getStringExtra(PickerActivity.RESULT_TARGET))
                save(all, i, if (slot < 0) c.copy(main = t) else c.copy(buttons = c.buttons.toMutableList().apply { if (slot < size) removeAt(slot); t?.let { add(minOf(slot, size), it) } }))
            }
            return@registerForActivityResult
        }
        if (r.resultCode == android.app.Activity.RESULT_OK && g != null) { p[g] = r.data?.getStringExtra(PickerActivity.RESULT_TARGET).orEmpty(); reload() }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("gesture", pendingGesture?.key); o.putIntArray("card", pendingCard) }

    override fun onCreatePreferences(state: Bundle?, root: String?) {
        pendingGesture = @Suppress("UNCHECKED_CAST") (state?.getString("gesture")?.let(P::byKey) as Pref<String>?)
        pendingCard = state?.getIntArray("card")
        preferenceManager.sharedPreferencesName = Prefs.FILE
        reload()
    }

    private fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    private fun reload() {
        if (!isAdded) return // closed meanwhile
        if (query.isNotEmpty()) return results(query)
        // A new list starts at the top, but the user is where they were.
        val at = if (view == null || found) null else (listView.layoutManager as androidx.recyclerview.widget.LinearLayoutManager).let { m -> m.findFirstVisibleItemPosition().takeIf { it >= 0 }?.let { n -> Triple(m, n, m.findViewByPosition(n)!!.top - listView.paddingTop) } }
        found = false
        val screen = preferenceManager.createPreferenceScreen(ctx)
        preferenceScreen = screen
        target = screen
        build(arguments?.getString("page")); builtWith = shows()
        at?.let { (m, n, top) -> listView.post { if (view != null) m.scrollToPositionWithOffset(n, top) } }
    }
    /** Whether the list holds results of a search. */
    private var found = false

    private fun build(page: String?) {
        if (page?.startsWith(CARD) == true) return card(page.removePrefix(CARD).toInt())
        when (page) {
            null -> menu()
            "home" -> home(); "dock" -> dock(); "drawer" -> drawer(); "folders" -> folders(); "look" -> look(); "themes" -> themes(); "night" -> night()
            "gestures" -> gestures(); "search" -> search(); "badges" -> badges(); "cards" -> cards(); "packs" -> packs()
            "setup_icons" -> setupIcons(); "setup_search" -> setupSearch(); "setup_drawer" -> setupDrawer(); "permissions", "setup_permissions" -> permissions(); "backup" -> backup(); "report" -> report(); "about" -> about(); "versions" -> versions()
        }
    }

    // ---- Building blocks ------------------------------------------------------------------------------------------

    private fun <T : Preference> T.add(name: String, about: String? = null, setup: T.() -> Unit = {}): T {
        title = name; summary = about ?: summary; isIconSpaceReserved = false; isSingleLineTitle = false
        setup(); target.addPreference(this); return this
    }

    private fun section(name: String, body: () -> Unit) {
        val before = target
        val c = PreferenceCategory(ctx).add(name)
        target = c; body(); target = before
    }

    private fun link(name: String, about: String? = null, f: () -> Unit) = Preference(ctx).add(name, about) { setOnPreferenceClickListener { if (isAdded && !isStateSaved) f(); true } }
    private fun switch(x: Pref<Boolean>, name: String, about: String? = null, f: ((Boolean) -> Unit)? = null) =
        SwitchPreferenceCompat(ctx).add(name, about) { key = x.key; setDefaultValue(x.default); if (f != null) setOnPreferenceChangeListener { _, v -> f(v as Boolean); true } }

    private fun slider(x: Pref<Int>, name: String, lo: Int, hi: Int, unit: String = "", step: Int = 1) = Slider(ctx, unit).add(name) {
        key = x.key; setDefaultValue(x.default); min = lo; max = hi; seekBarIncrement = step; showSeekBarValue = true; updatesContinuously = true
    }

    private fun choice(x: Pref<String>, name: String, options: Map<String, String>, f: (() -> Unit)? = null) = ListPreference(ctx).add(name) {
        // A backup from a newer device can hold a choice that this one does not have.
        if (p[x] !in options && x.default in options) p[x] = x.default
        key = x.key; setDefaultValue(x.default); dialogTitle = name
        entryValues = options.keys.toTypedArray(); entries = options.values.toTypedArray(); summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        if (f != null) setOnPreferenceChangeListener { _, _ -> view?.post { if (isAdded) f() }; true }
    }

    private fun names(m: Map<String, Int>) = m.mapValues { str(it.value) }

    private fun many(x: Pref<Set<String>>, name: String, options: Map<String, String>) = MultiSelectListPreference(ctx).add(name) {
        key = x.key; setDefaultValue(x.default); dialogTitle = name; entryValues = options.keys.toTypedArray(); entries = options.values.toTypedArray()
        summaryProvider = Preference.SummaryProvider<MultiSelectListPreference> { m -> options.filterKeys { it in m.values }.values.joinToString().ifEmpty { str(R.string.none) } }
    }

    private fun color(x: Pref<Int>, name: String) = Preference(ctx).add(name, "#%08X".format(p[x])) {
        icon = Pickers.swatch(ctx, p[x]); isIconSpaceReserved = true
        setOnPreferenceClickListener { Pickers.color(ctx, name, p[x]) { c -> p[x] = c; summary = "#%08X".format(c); icon = Pickers.swatch(ctx, c) }; true }
    }

    /** For a colour that need not be set: says so, rather than showing one that cannot be seen. */
    private fun Preference.clear(x: Pref<Int>) { if (p[x] == 0) summary = str(R.string.color_automatic) }

    /** Something to open: an action, an app or a shortcut. */
    private fun open(x: Pref<String>, name: String) = link(name, PickerActivity.describe(ctx, Launchable.parse(p[x]))) {
        pendingGesture = x; pick.launch(PickerActivity.target(ctx, name, p[x]))
    }

    private fun note(text: String) = Preference(ctx).add("") { title = null; summary = text; isSelectable = false }

    private fun page(id: String, about: String) = link(str(TITLES.getValue(id)), about) { go(id) }.apply { setIcon(ICONS.getValue(id)); isIconSpaceReserved = true }
    private fun go(id: String, find: String? = null) = parentFragmentManager.beginTransaction().replace(android.R.id.content, Page().apply { arguments = Bundle().apply { putString("page", id); putString("find", find) } }).addToBackStack(id).commit()

    // ---- Finding a setting ----------------------------------------------------------------------------------------

    private class Found(val page: String, val section: String?, val name: String, val about: String?)

    /** Every setting there is, found by building each page without showing it. */
    private val everything by lazy {
        val before = target
        TITLES.keys.flatMap { id ->
            val screen = preferenceManager.createPreferenceScreen(ctx)
            target = screen; build(id)
            fun walk(g: PreferenceGroup, section: String?): List<Found> = (0 until g.preferenceCount).map(g::getPreference).flatMap { x ->
                if (x is PreferenceGroup) walk(x, x.title?.toString()) else listOfNotNull(x.title?.toString()?.takeIf { it.isNotBlank() }?.let { Found(id, section, it, x.takeIf { it.summaryProvider == null }?.summary?.toString()) })
            }
            walk(screen, null)
        }.also { target = before }
    }

    /** The search field above the list of sections. It keeps its text while a page found with it is open. */
    private var query = ""

    override fun onCreateView(inflater: android.view.LayoutInflater, box: android.view.ViewGroup?, state: Bundle?): View {
        val list = super.onCreateView(inflater, box, state)
        if (arguments?.getString("page") != null) return list
        val c = ctx
        return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL; isFocusableInTouchMode = true // so that the keyboard stays away until it is wanted
            addView(android.widget.EditText(c).apply {
                id = R.id.settings_search; hint = str(R.string.search_settings); setSingleLine(); textSize = 16f; setPadding(c.dp(16), 0, c.dp(16), 0); compoundDrawablePadding = c.dp(12)
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_page_search, 0, 0, 0)
                background = Look.rounded(currentTextColor and 0x14FFFFFF, c.dp(24).toFloat()); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or privateKeyboard(p)
                setText(query)
                doAfterTextChanged { t -> val q = t.toString().trim(); if (q != query) { query = q; if (isAdded) results(q) } }
            }, android.widget.LinearLayout.LayoutParams(-1, c.dp(48)).apply { setMargins(c.dp(16), c.dp(14), c.dp(16), c.dp(6)) })
            addView(list, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    private fun results(q: String) {
        if (q.isEmpty()) return reload()
        val words = q.lowercase().split(' ').filter { it.isNotEmpty() }
        fun score(f: Found): Int? {
            val name = f.name.lowercase(); val all = listOfNotNull(name, f.section, f.about, str(TITLES.getValue(f.page))).joinToString(" ").lowercase()
            return if (words.any { it !in all }) null else if (name.startsWith(q.lowercase())) 0 else if (words.all { it in name }) 1 else 2
        }
        val hits = everything.mapNotNull { f -> score(f)?.let { it to f } }.sortedBy { it.first }.map { it.second }
        found = true; target = preferenceManager.createPreferenceScreen(ctx).also { preferenceScreen = it }
        for (f in hits.take(40)) link(f.name, listOfNotNull(str(TITLES.getValue(f.page)), f.section).joinToString(" › ")) { go(f.page, f.name) }.apply { setIcon(ICONS.getValue(f.page)); isIconSpaceReserved = true }
        if (hits.isEmpty()) note(str(R.string.no_settings_found))
    }

    /** Coming from a search: brings the setting into view. */
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        if (state != null) return
        arguments?.getInt("at")?.takeIf { it > 0 }?.let { n -> view.post { if (this.view != null) listView.scrollToPosition(n) } }
        val name = arguments?.getString("find") ?: return
        fun find(g: PreferenceGroup): Preference? = (0 until g.preferenceCount).map(g::getPreference).firstNotNullOfOrNull { if (it is PreferenceGroup) find(it) else it.takeIf { it.title?.toString() == name } }
        find(preferenceScreen)?.let(::scrollToPreference)
    }

    private fun sample(c: P.Cell) { Sample(ctx, c).also { target.addPreference(it) } }

    private fun cell(title: String, c: P.Cell) = section(title) {
        if (c !== P.desktopCell) switch(c.matchDesktop, str(R.string.match_home_size))
        slider(c.iconScale, str(R.string.icon_size), 40, 220, str(R.string.percent), 5)
        switch(c.label, str(R.string.show_labels)); slider(c.labelSize, str(R.string.label_size), 8, 24, "sp"); color(c.labelColor, str(R.string.label_color))
        switch(c.labelShadow, str(R.string.label_shadow)); switch(c.singleLine, str(R.string.label_one_line))
        choice(c.labelFont, str(R.string.label_font), mapOf("sans-serif-condensed" to str(R.string.font_condensed), "sans-serif" to str(R.string.font_normal), "sans-serif-light" to str(R.string.font_light), "sans-serif-medium" to str(R.string.font_medium), "sans-serif-black" to str(R.string.font_black), "serif" to str(R.string.font_serif), "monospace" to str(R.string.font_monospace), "casual" to str(R.string.font_casual)))
    }

    // ---- Screens --------------------------------------------------------------------------------------------------

    private fun menu() {
        val home = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        if (home != ctx.packageName) link(str(R.string.set_default), str(R.string.set_default_about)) { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        page("home", str(R.string.page_home_about)); page("dock", str(R.string.page_dock_about)); page("drawer", str(R.string.page_drawer_about))
        page("folders", str(R.string.page_folders_about)); page("look", str(R.string.page_look_about)); page("themes", str(R.string.page_themes_about)); page("night", str(R.string.page_night_about))
        page("gestures", str(R.string.page_gestures_about)); page("search", str(R.string.page_search_about)); page("badges", str(R.string.page_badges_about)); page("cards", str(R.string.page_cards_about))
        page("permissions", str(R.string.page_permissions_about)); page("backup", str(R.string.page_backup_about)); page("report", str(R.string.page_report_about)); page("about", str(R.string.page_about_about))
    }

    private fun home() {
        sample(P.desktopCell)
        section(str(R.string.grid)) {
            slider(P.desktopRows, str(R.string.rows), 2, 16); slider(P.desktopCols, str(R.string.columns), 2, 12)
            switch(P.subgrid, str(R.string.half_cell), str(R.string.half_cell_about))
            slider(P.desktopPadW, str(R.string.side_padding), 0, 48, "dp"); slider(P.desktopPadH, str(R.string.vertical_padding_home), 0, 48, "dp")
            switch(P.overlapWidgets, str(R.string.widget_overlap)); slider(P.widgetRadius, str(R.string.widget_radius), 0, 32, "dp"); switch(P.desktopLock, str(R.string.menu_lock), str(R.string.lock_about))
            switch(P.autoAddApps, str(R.string.auto_add)); switch(P.undoBar, str(R.string.undo_bar), str(R.string.undo_bar_about))
            switch(P.edgeShadow, str(R.string.edge_shadow), str(R.string.edge_shadow_about))
        }
        cell(str(R.string.icons_and_labels), P.desktopCell)
        section(str(R.string.feed)) { choice(P.feed, str(R.string.feed_from), mapOf("" to str(R.string.none), OwnFeed.ID to str(R.string.feed_own)) + Feed.providers(ctx)); switch(P.feedAnywhere, str(R.string.feed_anywhere), str(R.string.feed_anywhere_about)); note(str(R.string.feed_about)) }
        section(str(R.string.search_bar)) {
            choice(P.searchBar, str(R.string.placement), mapOf("WIDGET" to str(R.string.placement_widget), "TOP" to str(R.string.placement_top), "DOCK_ABOVE" to str(R.string.placement_above), "DOCK_BELOW" to str(R.string.placement_below), "NONE" to str(R.string.none)))
            color(P.searchBarColor, str(R.string.colour)); slider(P.searchBarRadius, str(R.string.corner_radius), 0, 28, "dp")
            switch(P.searchBarOutline, str(R.string.outline)); switch(P.searchBarShadow, str(R.string.shadow))
            choice(P.searchBarLogo, str(R.string.logo), mapOf("NONE" to str(R.string.none), "SEARCH" to str(R.string.logo_glass), "MIRA" to str(R.string.app_name)))
            many(P.searchBarButtons, str(R.string.bar_buttons), mapOf("DATE" to str(R.string.date), "VOICE" to str(R.string.action_voice_search), "ASSISTANT" to str(R.string.action_assistant), "GOOGLE" to "Google", "STORE" to str(R.string.app_store), "DRAWER" to str(R.string.action_app_drawer)))
            open(P.searchBarAction, str(R.string.bar_opens))
        }
        section(str(R.string.scrolling)) {
            choice(P.scrollEffect, str(R.string.scroll_effect), names(EFFECTS)); switch(P.infiniteScroll, str(R.string.infinite_scroll))
            choice(P.wallpaperScroll, str(R.string.wallpaper_scrolling), mapOf("ON" to str(R.string.on), "OFF" to str(R.string.off), "REVERSE" to str(R.string.reverse)))
            choice(P.indicator, str(R.string.page_indicator), mapOf("DOTS" to str(R.string.indicator_dots), "CIRCLE" to str(R.string.indicator_circles), "LINE" to str(R.string.line), "NONE" to str(R.string.none))); color(P.indicatorColor, str(R.string.indicator_color))
        }
    }

    private fun dock() {
        sample(P.dockCell)
        switch(P.dockEnabled, str(R.string.show_dock)); slider(P.dockCols, str(R.string.icons_per_page), 2, 12); slider(P.dockPages, str(R.string.pages), 1, 5); switch(P.dockInfinite, str(R.string.infinite_scroll))
        switch(P.dockOverlay, str(R.string.dock_overlay), str(R.string.dock_overlay_about)); switch(P.dockAutoClose, str(R.string.dock_auto_close)); switch(P.dockKeepPage, str(R.string.remember_position))
        section(str(R.string.background)) { color(P.dockColor, str(R.string.colour)); slider(P.dockRadius, str(R.string.corner_radius), 0, 48, "dp"); many(P.dockCorners, str(R.string.rounded_corners), names(CORNERS)); switch(P.dockBehindBar, str(R.string.dock_behind_bar)); switch(P.dockShadow, str(R.string.shadow)); slider(P.dockPadW, str(R.string.side_padding), 0, 48, "dp"); slider(P.dockPadH, str(R.string.vertical_padding), 0, 32, "dp") }
        cell(str(R.string.icons_and_labels), P.dockCell)
    }

    private fun drawer() {
        sample(P.drawerCell)
        section(str(R.string.apps)) {
            link(str(R.string.tabs_and_folders), str(R.string.tabs_and_folders_about)) { startActivity(Intent(ctx, GroupsActivity::class.java)) }
            link(str(R.string.hidden_apps), count(R.plurals.n_hidden, app.store.hidden.size)) {
                Pickers.apps(ctx, str(R.string.hide_apps), app.store.hidden, original = true) { chosen -> app.apps.all.forEach { app.store.setHidden(it.key, it.key in chosen) }; reload() }
            }
            switch(P.drawerTabs, str(R.string.show_tabs)); switch(P.drawerWorkTab, str(R.string.work_tab), str(R.string.work_tab_about)); switch(P.drawerWidgets, str(R.string.widgets_tab), str(R.string.widgets_tab_about)); choice(P.drawerTabStyle, str(R.string.tab_style), mapOf("PLAIN" to str(R.string.tab_plain), "CLASSIC" to str(R.string.tab_classic))); choice(P.drawerTabPosition, str(R.string.tab_position), mapOf("TOP" to str(R.string.top), "BOTTOM" to str(R.string.bottom)))
            switch(P.drawerMissing, str(R.string.missing_apps), str(R.string.missing_apps_about))
            choice(P.missingShape, str(R.string.missing_shape), mapOf("SAME" to str(R.string.missing_shape_same)) + shapes())
            switch(P.drawerSmart, str(R.string.smart_folders), str(R.string.smart_folders_about)) { if (it) toast(count(R.plurals.n_sorted, SmartFolders.fill(app))) }
            switch(P.drawerFrequent, str(R.string.frequent_row)); switch(P.drawerShortcuts, str(R.string.shortcuts_row)); switch(P.drawerFoldersFirst, str(R.string.folders_first))
            choice(P.drawerSort, str(R.string.order), mapOf("NAME" to str(R.string.order_name), "USAGE" to str(R.string.order_used), "INSTALL" to str(R.string.order_newest)))
        }
        section(str(R.string.layout)) {
            choice(P.drawerStyle, str(R.string.style), mapOf("VERTICAL" to str(R.string.style_vertical), "HORIZONTAL" to str(R.string.style_horizontal), "LIST" to str(R.string.style_list)))
            slider(P.drawerCols, str(R.string.columns), 2, 12); slider(P.drawerRows, str(R.string.rows_horizontal), 2, 14)
            slider(P.drawerColsLand, str(R.string.columns_landscape), 2, 16); slider(P.drawerRowsLand, str(R.string.rows_landscape), 1, 10)
            slider(P.drawerPadW, str(R.string.side_padding), 0, 48, "dp"); color(P.drawerColor, str(R.string.background)); color(P.drawerSearchColor, str(R.string.search_field)).clear(P.drawerSearchColor); switch(P.drawerCards, str(R.string.card_background)); color(P.drawerCardColor, str(R.string.card_color))
        }
        section(str(R.string.search_and_scrolling)) {
            choice(P.drawerSearch, str(R.string.search_bar), mapOf("TOP" to str(R.string.top), "BOTTOM" to str(R.string.bottom), "NONE" to str(R.string.none))); switch(P.drawerPersistentSearch, str(R.string.open_keyboard))
            switch(P.drawerFastScroll, str(R.string.fast_scrollbar)); choice(P.drawerEffect, str(R.string.scroll_effect), names(EFFECTS)); switch(P.drawerInfinite, str(R.string.infinite_scroll))
            choice(P.drawerAnimation, str(R.string.opening_animation), mapOf("SLIDE" to str(R.string.anim_slide), "FADE" to str(R.string.anim_fade), "ZOOM" to str(R.string.anim_zoom), "CIRCLE" to str(R.string.anim_circle), "NONE" to str(R.string.none)))
            choice(P.drawerPull, str(R.string.pull_down), mapOf("CLOSE" to str(R.string.pull_close), "SEARCH" to str(R.string.pull_search)))
            switch(P.drawerFollow, str(R.string.drawer_follow), str(R.string.drawer_follow_about))
            many(P.drawerMenu, str(R.string.drawer_buttons), mapOf("SEARCH" to str(R.string.search), "STORE" to str(R.string.app_store), "MENU" to str(R.string.menu)))
            switch(P.drawerKeepPosition, str(R.string.remember_position)); switch(P.drawerCloseOnLaunch, str(R.string.close_after_open))
        }
        cell(str(R.string.icons_and_labels), P.drawerCell)
    }

    private fun folders() {
        sample(P.folderCell)
        section(str(R.string.icon)) {
            choice(P.folderPreview, str(R.string.preview), mapOf("GRID" to str(R.string.preview_grid), "GRID_9" to str(R.string.preview_small_grid), "STACK" to str(R.string.preview_stack), "FAN" to str(R.string.preview_fan), "LINE" to str(R.string.line), "RADIAL_5" to str(R.string.preview_ring), "RADIAL_9" to str(R.string.preview_large_ring), "FIRST" to str(R.string.preview_first), "NONE" to str(R.string.nothing)))
            choice(P.folderIconShape, str(R.string.background_shape), mapOf("NONE" to str(R.string.none)) + shapes()) { app.icons.refresh(); reload() }; dial(P.folderIconShape, P.folderDials); switch(P.folderMatch, str(R.string.match_window)); color(P.folderIconColor, str(R.string.background_color)); switch(P.folderIconOutline, str(R.string.outline))
        }
        section(str(R.string.window)) {
            choice(P.folderStyle, str(R.string.style), mapOf("WINDOW" to str(R.string.window), "IMMERSIVE" to str(R.string.full_screen))); color(P.folderBackground, str(R.string.background)); slider(P.folderRadius, str(R.string.corner_radius), 0, 48, "dp")
            switch(P.folderShadow, str(R.string.shadow)); switch(P.folderGrey, str(R.string.grey_behind)); switch(P.folderTitle, str(R.string.show_name)) { view?.post(::reload) }
            if (p[P.folderTitle]) choice(P.folderTitleAt, str(R.string.name_position), mapOf("TOP" to str(R.string.top), "BOTTOM" to str(R.string.bottom)))
            slider(P.folderCols, str(R.string.columns), 2, 9); slider(P.folderRows, str(R.string.rows_at_least), 1, 9)
            choice(P.folderScroll, str(R.string.scrolling), mapOf("VERTICAL" to str(R.string.vertical), "HORIZONTAL" to str(R.string.style_horizontal)))
            choice(P.folderAnimation, str(R.string.folder_animation), mapOf("ZOOM" to str(R.string.anim_grow), "POP" to str(R.string.anim_pop), "CIRCLE" to str(R.string.anim_circle), "FADE" to str(R.string.anim_fade), "SLIDE" to str(R.string.anim_slide_up),
                "UNFOLD" to str(R.string.anim_unfold), "FLIP" to str(R.string.anim_flip), "NONE" to str(R.string.none))) { view?.post(::reload) }
            if (p[P.folderAnimation] != "NONE") slider(P.folderAnimationMs, str(R.string.folder_animation_ms), 100, 1000, "ms", 20)
        }
        cell(str(R.string.icons_and_labels), P.folderCell)
    }

    private fun look() {
        sample(P.desktopCell)
        section(str(R.string.icons)) {
            link(str(R.string.icon_pack), IconPack.installed(ctx)[p[P.iconPack]] ?: str(R.string.none)) { go("packs") }; switch(P.maskUnthemed, str(R.string.style_uncovered)); if (p[P.iconPack].isNotEmpty() && p[P.maskUnthemed]) choice(P.iconFrames, str(R.string.icon_frames), mapOf("FILL" to str(R.string.frame_fill), "NONE" to str(R.string.frame_none), "PACK" to str(R.string.frame_pack)))
            choice(P.iconShape, str(R.string.icon_shape), shapes()) { app.icons.refresh(); if (p[P.iconShape] == "PACK" && p.shape(P.iconShape) == "DEFAULT") toast(str(R.string.pack_no_shape)); reload() }
            dial(P.iconShape, P.iconDials)
            if (p[P.iconShape] == "CUSTOM" || p[P.folderIconShape] == "CUSTOM") P.corners.zip(CORNERS.values).forEach { (c, name) -> choice(c, str(name), names(KINDS)) }
            switch(P.iconShadow, str(R.string.icon_shadow)); switch(P.reshapeLegacy, str(R.string.reshape_older)); switch(P.roundLegacy, str(R.string.prefer_round)); switch(P.normalizeIcons, str(R.string.even_sizes))
            choice(P.iconStyle, str(R.string.icon_style), mapOf("NORMAL" to str(R.string.icon_style_normal), "GLYPH" to str(R.string.icon_style_glyph), "LIQUID" to str(R.string.icon_style_liquid), "GLASS_COLOR" to str(R.string.icon_style_glass_color), "GLASS" to str(R.string.icon_style_glass))) { reload() }
            if (p[P.iconStyle] != "NORMAL") switch(P.styleOwnIcons, str(R.string.style_own_icons), str(R.string.style_own_icons_about))
            if (p[P.iconStyle] == "GLYPH") { color(P.iconTile, str(R.string.icon_tile)); color(P.iconGlyph, str(R.string.icon_glyph)) }
            if (Support.themedIcons && p[P.iconStyle] == "NORMAL") switch(P.monochrome, str(R.string.themed_icons), str(R.string.themed_icons_about))
        }
        section(str(R.string.screen)) {
            switch(P.glass, str(R.string.glass), str(R.string.glass_about))
            if (Support.wallpaperColors) switch(P.wallpaperColors, str(R.string.wallpaper_colors), str(R.string.wallpaper_colors_about))
            switch(P.statusBarClear, str(R.string.clear_status_bar), str(R.string.clear_bar_about)); switch(P.navBarClear, str(R.string.clear_nav_bar), str(R.string.clear_bar_about))
            switch(P.hideStatusBar, str(R.string.hide_status_bar)); choice(P.statusDarkIcons, str(R.string.dark_status_icons), (if (Support.wallpaperContrast) mapOf("AUTO" to str(R.string.automatic)) else emptyMap()) + mapOf("ON" to str(R.string.on), "OFF" to str(R.string.off))); switch(P.hideNavBar, str(R.string.hide_nav_bar))
            choice(P.hideClock, str(R.string.clock), mapOf("SHOW" to str(R.string.clock_show), "HOME" to str(R.string.clock_home), "ALWAYS" to str(R.string.clock_hide))) {
                Clock.update(ctx, false)
                if (p[P.hideClock] != "SHOW" && !Clock.allowed(ctx)) clockCommand()
            }
            choice(P.orientation, str(R.string.orientation), mapOf("NOSENSOR" to str(R.string.device_default), "SENSOR" to str(R.string.auto_rotate), "PORTRAIT" to str(R.string.portrait), "LANDSCAPE" to str(R.string.landscape)))
        }
        section(str(R.string.animation)) {
            slider(P.scrollSpeed, str(R.string.scroll_speed), 0, 300, str(R.string.percent), 10).summary = str(R.string.zero_is_instant); slider(P.animSpeed, str(R.string.animation_speed), 0, 300, str(R.string.percent), 10).summary = str(R.string.zero_is_instant)
            choice(P.appAnimation, str(R.string.app_animation), mapOf("SYSTEM" to str(R.string.anim_system), "REVEAL" to str(R.string.anim_reveal), "SCALE" to str(R.string.anim_scale), "SLIDE_UP" to str(R.string.anim_slide_up), "SLIDE_LEFT" to str(R.string.anim_slide_left), "CIRCLE" to str(R.string.anim_circle), "BLINK" to str(R.string.anim_blink), "FADE" to str(R.string.anim_fade), "NONE" to str(R.string.none)))
            switch(P.iconBounce, str(R.string.icon_bounce)); switch(P.wiggle, str(R.string.wiggle))
        }
        section(str(R.string.long_press_menu)) {
            many(P.popupItems, str(R.string.entries), mapOf("NOTIFICATIONS" to str(R.string.notifications), "SHORTCUTS" to str(R.string.app_shortcuts), "WIDGETS" to str(R.string.menu_widgets), "EDIT" to str(R.string.edit), "REMOVE" to str(R.string.remove), "INFO" to str(R.string.menu_app_info), "UNINSTALL" to str(R.string.menu_uninstall), "STORE" to str(R.string.app_store), "RELAUNCH" to str(R.string.relaunch), "CLOSE" to str(R.string.close_app), "SAVE" to str(R.string.save_apk)).filterKeys { it != "CLOSE" || Support.closeApps })
            switch(P.popupGroup, str(R.string.group_shortcuts))
            color(P.popupColor, str(R.string.background)); slider(P.popupRadius, str(R.string.corner_radius), 0, 32, "dp")
        }
    }

    private fun packs() = (mapOf("" to str(R.string.none)) + IconPack.installed(ctx)).forEach { (pkg, name) ->
        target.addPreference(PackRow(ctx, pkg, name, pkg == p[P.iconPack]) { p[P.iconPack] = pkg; reload() })
    }

    /** Everything about themes is on this page. */
    private fun themes() {
        val all = Themes(app); val worn = all.worn; val c = ctx
        fun shelf(title: Int, list: List<Triple<Theme, String, String>>) = section(str(title)) {
            target.addPreference(ThemeShelf(c, list.map { (t, extra, value) -> ThemeShelf.Entry(t, t.name == worn) { startActivity(Intent(c, ImportActivity::class.java).putExtra(extra, value)) } }))
        }
        if (all.canUndo) link(str(R.string.undo_theme), str(R.string.undo_theme_about)) { all.undo(); reload() }
        link(str(R.string.save_look), str(R.string.save_look_about)) {
            val field = android.widget.EditText(c).apply { id = R.id.theme_name; setSingleLine(); hint = str(R.string.theme_name) }
            val box = android.widget.FrameLayout(c).apply { setPadding(c.dp(24), c.dp(8), c.dp(24), 0); addView(field) }
            AlertDialog.Builder(c).setTitle(str(R.string.save_look)).setView(box).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(str(R.string.save)) { _, _ ->
                    try { all.keep(ThemeFile.current(app, field.text.toString().trim().ifEmpty { str(R.string.my_theme, LocalDate.now().toString()) })); reload() } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
                }.show()
        }
        link(str(R.string.import_theme), str(R.string.import_theme_about)) { startActivity(Intent(c, ImportActivity::class.java)) }
        val mine = all.all()
        if (mine.isNotEmpty()) shelf(R.string.themes_mine, mine.map { (file, t) -> Triple(t, ImportActivity.EXTRA_THEME, file) })
        shelf(R.string.themes_ready, all.ready().mapIndexed { i, t -> Triple(t, ImportActivity.EXTRA_READY, i.toString()) })
    }

    /** What this page was built from, as far as that can change elsewhere: in Android's settings, or on a page that was opened from here. */
    private fun shows(): List<Any?> = Access.state(ctx) + when (arguments?.getString("page")) {
        "look" -> listOf(p[P.iconPack])
        "cards" -> listOf(p[P.cards], p[P.cardMediaSkip])
        "themes" -> listOf(p.snapshot(), Themes(app).run { listOf(worn, kept()) })
        else -> emptyList()
    }
    private var builtWith = emptyList<Any?>()
    override fun onResume() { super.onResume(); if (builtWith != shows()) reload() }

    private fun night() {
        choice(P.nightMode, str(R.string.page_night), nights())
        fun time(x: Pref<Int>, name: String) = link(name, "%02d:%02d".format(p[x] / 60, p[x] % 60)) {
            android.app.TimePickerDialog(ctx, { _, h, m -> p[x] = h * 60 + m; reload() }, p[x] / 60, p[x] % 60, true).show()
        }
        time(P.nightStart, str(R.string.starts)); time(P.nightEnd, str(R.string.ends)); color(P.nightColor, str(R.string.background_color)); color(P.searchNightColor, str(R.string.search_background))
        many(P.nightTargets, str(R.string.applies_to), mapOf("SEARCH_BAR" to str(R.string.search_bar), "DRAWER" to str(R.string.action_app_drawer), "DRAWER_ICON" to str(R.string.drawer_icon), "FOLDER" to str(R.string.folders), "SEARCH" to str(R.string.search), "POPUP" to str(R.string.menus)))
        section(str(R.string.night_colors)) {
            note(str(R.string.night_colors_about))
            val names = mapOf("DOCK" to R.string.page_dock, "SEARCH_BAR" to R.string.search_bar, "DRAWER" to R.string.action_app_drawer, "DRAWER_SEARCH" to R.string.drawer_search_field, "FOLDER_ICON" to R.string.folder_icons, "FOLDER" to R.string.folders, "POPUP" to R.string.long_press_menu)
            P.nightOwn.forEach { (k, x) -> color(x, str(names.getValue(k))).clear(x) }
        }
    }

    private fun gestures() {
        if (ActionService.instance == null) link(str(R.string.enable_actions), str(R.string.enable_actions_about)) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        fun row(g: Gesture) = open(P.gestures.getValue(g), str(g.label))
        section(str(R.string.buttons)) { row(Gesture.HOME); switch(P.homeOnlyOnDefault, str(R.string.home_only_default)); row(Gesture.LONG_MENU) }
        section(str(R.string.gestures)) { note(str(R.string.sideways_about)); Gesture.entries.filter { it != Gesture.HOME && it != Gesture.LONG_MENU }.forEach(::row) }
    }

    private fun search() {
        choice(P.searchProvider, str(R.string.action_web_search), Actions.PROVIDERS.mapValues { it.value.first.ifEmpty { str(R.string.provider_system) } } + Actions.quickly(ctx) + Engine.all(p).associate { it.key to it.name } + ("CUSTOM" to str(R.string.custom_address))) { reload() }
        if (p[P.searchProvider] == "CUSTOM") EditTextPreference(ctx).add(str(R.string.custom_address)) { key = P.searchProviderUrl.key; setDefaultValue(P.searchProviderUrl.default); summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, v -> (v.toString().startsWith("https://") && "%s" in v.toString()).also { if (!it) toast(str(R.string.custom_address_error, "%s")) } } }
        suggestions()
        switch(P.searchContacts, str(R.string.include_contacts), str(R.string.include_contacts_about)) { if (it) contacts.launch(Manifest.permission.READ_CONTACTS) }
        switch(P.searchCalendar, str(R.string.include_calendar), str(R.string.include_calendar_about)) { if (it) calendar.launch(Manifest.permission.READ_CALENDAR) }
        switch(P.searchHidden, str(R.string.search_hidden), str(R.string.search_hidden_about)); switch(P.searchOriginal, str(R.string.search_original), str(R.string.search_original_about)); switch(P.searchShortcuts, str(R.string.include_shortcuts)); switch(P.searchPhone, str(R.string.include_phone), str(R.string.include_phone_about)); switch(P.searchCalculator, str(R.string.work_out_sums)); switch(P.searchUnits, str(R.string.convert_units), str(R.string.convert_units_about))
        many(P.searchMore, str(R.string.more_providers), mapOf("STORE" to str(R.string.app_store)) + Actions.quickly(ctx) + Actions.MORE.mapValues { it.value.first })
        switch(P.searchOneRow, str(R.string.one_row)); switch(P.searchPrivate, str(R.string.private_keyboard), str(R.string.private_keyboard_about))
        color(P.searchColor, str(R.string.background)); color(P.searchNightColor, str(R.string.background_night)).summary = str(R.string.background_night_about)
        switch(P.searchWindow, str(R.string.search_window)); switch(P.searchCards, str(R.string.search_cards)); switch(P.searchParcels, str(R.string.parcels), str(R.string.parcels_about))
        link(str(R.string.own_providers), Engine.all(p).joinToString { it.name }.ifEmpty { str(R.string.own_providers_about) }) { ownProviders() }
        choice(P.searchTab, str(R.string.before_typing), mapOf("FREQUENT" to str(R.string.frequent_apps), "RECENT" to str(R.string.action_recent_apps), "NEW" to str(R.string.new_apps), "NONE" to str(R.string.nothing)))
    }

    /** Offered for the engine chosen for the web, if it has suggestions. Every engine needs a yes of its own. */
    private fun suggestions() {
        val at = Engine.of(p, p[P.searchProvider])?.suggest ?: Suggest.ADDRESSES[p[P.searchProvider]].orEmpty(); val host = Suggest.host(at)
        if (host.isEmpty()) return
        val on = Online.SUGGEST.allowed(ctx, host)
        link(str(R.string.suggestions), if (on) str(R.string.suggestions_on, host) else str(R.string.off)) {
            if (on) { Online.SUGGEST.allow(ctx, false, host); reload() }
            else AlertDialog.Builder(ctx).setTitle(str(R.string.suggestions)).setMessage(str(R.string.suggestions_tells, host)).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(str(R.string.go_online)) { _, _ -> Online.SUGGEST.allow(ctx, true, host); reload() }.show()
        }
    }

    /** Search engines that the user added: tap one to change it. */
    private fun ownProviders() {
        val c = ctx; val all = Engine.all(p)
        if (all.isEmpty()) return editEngine(null)
        AlertDialog.Builder(c).setTitle(str(R.string.own_providers)).setItems(all.map { it.name }.toTypedArray()) { _, i -> editEngine(all[i]) }
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.add)) { _, _ -> editEngine(null) }.show()
    }

    /** Where the icon goes that the picker comes back with. */
    private var pendingIcon: ((ByteArray?) -> Unit)? = null
    private fun editEngine(old: Engine?) {
        val c = ctx; var icon = old?.icon
        val name = android.widget.EditText(c).apply { id = R.id.engine_name; hint = str(R.string.name_hint); setSingleLine(); setText(old?.name.orEmpty()) }
        val url = android.widget.EditText(c).apply { id = R.id.engine_url; setText(old?.url ?: "https://"); setSingleLine(); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI }
        val more = android.widget.EditText(c).apply { id = R.id.engine_suggest; hint = str(R.string.suggest_address); setText(old?.suggest.orEmpty()); setSingleLine(); inputType = url.inputType }
        val picture = android.widget.ImageView(c).apply { id = R.id.engine_icon; contentDescription = str(R.string.change_icon); setPadding(c.dp(6), c.dp(6), c.dp(6), c.dp(6)); setBackgroundResource(android.util.TypedValue().also { c.theme.resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, it, true) }.resourceId) }
        fun show() { icon?.let(app.icons::picked).let { b -> if (b != null) { picture.setImageBitmap(b); picture.imageTintList = null } else { picture.setImageResource(R.drawable.ic_globe); picture.imageTintList = name.textColors } } }
        show()
        fun choose() { pendingIcon = { b -> icon = b; show() }; pick.launch(Intent(c, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.ICON)) }
        picture.setOnClickListener {
            val host = url.text.toString().trim().takeIf { it.startsWith("https://") }?.let(Suggest::host)?.takeIf { '.' in it } ?: return@setOnClickListener choose()
            AlertDialog.Builder(c).setTitle(str(R.string.change_icon)).setMessage(str(R.string.site_icon_tells, host)).setNegativeButton(str(R.string.choose_icon)) { _, _ -> choose() }
                .setPositiveButton(str(R.string.site_icon)) { _, _ -> SiteIcon.get(c.applicationContext, host) { b -> if (isAdded) { if (b == null) toast(str(R.string.no_site_icon)) else { icon = b; show() } } } }.show()
        }
        val top = android.widget.LinearLayout(c).apply { gravity = android.view.Gravity.CENTER_VERTICAL; addView(picture, android.widget.LinearLayout.LayoutParams(c.dp(48), c.dp(48)).apply { marginEnd = c.dp(8) }); addView(name, android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        val box = android.widget.LinearLayout(c).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(c.dp(22), c.dp(8), c.dp(22), 0); addView(top); addView(url); addView(more) }
        val b = AlertDialog.Builder(c).setTitle(old?.name ?: str(R.string.new_engine)).setMessage(str(R.string.own_provider_help, "%s")).setView(box).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.save), null)
        if (old != null) b.setNeutralButton(str(R.string.remove)) { _, _ -> Engine.change(p, old, null); reload() }
        val d = b.show()
        // Stays open if something is wrong, so that nothing has to be typed again.
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().replace('\t', ' ').trim(); val u = url.text.toString().trim(); val s = more.text.toString().trim()
            if (!Engine.fits(n, u) || s.isNotEmpty() && !Engine.fits(n, s)) toast(str(R.string.custom_address_error, "%s")) else { Engine.change(p, old, Engine(n, u, icon, s)); d.dismiss(); reload() }
        }
    }

    private fun save(all: List<Card>, i: Int, c: Card) { p[P.cards] = Card.write(all.toMutableList().apply { this[i] = c }); reload() }

    private fun cards() {
        many(P.cardPlaces, str(R.string.card_places), mapOf("DRAWER" to str(R.string.action_app_drawer), "SEARCH" to str(R.string.search)))
        note(str(R.string.cards_note))
        section(str(R.string.own_cards)) {
            val all = Card.read(p[P.cards]); val c = ctx
            // A line for each. What it consists of is on its own page.
            all.forEachIndexed { i, x -> link(x.title.ifEmpty { str(R.string.card_n, i + 1) }, if (x.main == null) whenShown(x) else str(R.string.card_line, PickerActivity.describe(c, x.main), whenShown(x))) { go("$CARD$i") }.apply {
                x.main?.let(app.icons::of).let { if (it == null) setIcon(R.drawable.ic_page_cards) else icon = android.graphics.drawable.BitmapDrawable(resources, it) }; isIconSpaceReserved = true
            } }
            link(str(R.string.new_card), str(R.string.new_card_about)) { p[P.cards] = Card.write(all + Card()); go("$CARD${all.size}") }
        }
        online()
        section(str(R.string.media_controls)) {
            if (!BadgeService.enabled(ctx)) link(str(R.string.allow_notifications), str(R.string.media_needs)) { ask(Access.NOTIFICATIONS) }
            switch(P.cardMedia, str(R.string.media_card), str(R.string.media_card_about)); switch(P.cardMediaCompact, str(R.string.compact))
            many(P.cardMediaButtons, str(R.string.more_buttons), mapOf("SHARE" to str(R.string.share), "SEARCH" to str(R.string.search)))
            link(str(R.string.media_skip), app.apps.all.filter { it.key in p[P.cardMediaSkip] }.joinToString { it.label }.ifEmpty { str(R.string.none) }) { Pickers.apps(ctx, str(R.string.media_skip), p[P.cardMediaSkip]) { p[P.cardMediaSkip] = it; reload() } }
        }
    }

    private fun clock(m: Int): String = android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, m / 60); set(java.util.Calendar.MINUTE, m % 60) }.time)
    /** What Mira goes online for. Nothing leaves the phone before the user has read what that would be and said yes. */
    private fun online() = section(str(R.string.online_cards)) {
        note(str(R.string.online_about))
        fun one(what: Online, name: Int, tells: Int, x: Pref<String>) {
            val at = Place.read(p[x]); val on = what.allowed(ctx)
            link(str(name), if (on) at?.name ?: str(R.string.choose_place) else str(R.string.off)) {
                if (!on) AlertDialog.Builder(ctx).setTitle(str(name)).setMessage(str(tells)).setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(str(R.string.go_online)) { _, _ -> what.allow(ctx, true); reload(); if (at == null) place(what, x) }.show()
                else AlertDialog.Builder(ctx).setTitle(str(name)).setItems(arrayOf(str(R.string.choose_place), str(R.string.stay_offline))) { _, k -> if (k == 0) place(what, x) else { what.allow(ctx, false); p[x] = ""; reload() } }.show()
            }
        }
        one(Online.WEATHER, R.string.weather, R.string.weather_tells, P.weatherPlace)
        if (Online.WEATHER.allowed(ctx)) switch(P.weatherFahrenheit, str(R.string.fahrenheit))
        one(Online.MAP, R.string.map, R.string.map_tells, P.mapPlace)
    }

    /** Asks for a place by name, and which of those found is meant. */
    private fun place(what: Online, x: Pref<String>) {
        val field = android.widget.EditText(ctx).apply { hint = str(R.string.place_hint); setSingleLine() }
        AlertDialog.Builder(ctx).setTitle(str(R.string.choose_place)).setView(field).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.search)) { _, _ ->
            val name = field.text.toString().trim(); val c = ctx.applicationContext
            if (name.length > 1) Place.find(c, what, name) { all ->
                if (!isAdded || isStateSaved) Unit
                else if (all.isNullOrEmpty()) toast(str(if (all == null) R.string.no_answer else R.string.no_place))
                else AlertDialog.Builder(ctx).setTitle(str(R.string.place_source)).setItems(all.map { it.name }.toTypedArray()) { _, k -> Net.forget(c, what); p[x] = all[k].write(); reload() }.show()
            }
        }.show()
    }

    private val cardTimes by lazy { linkedMapOf(Card.ALWAYS to str(R.string.card_always), Card.HOURS to str(R.string.card_hours), Card.HEADPHONES to str(R.string.card_headphones), Card.CHARGING to str(R.string.card_charging)) }
    private fun whenShown(x: Card) = if (x.shown == Card.HOURS) str(R.string.card_between, clock(x.from), clock(x.to)) else cardTimes[x.shown].orEmpty()

    /** One card, on a page of its own. */
    private fun card(i: Int) {
        val all = Card.read(p[P.cards]); val card = all.getOrNull(i) ?: return; val c = ctx
        fun choose(slot: Int) { pendingCard = intArrayOf(i, slot); pick.launch(Intent(c, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.TARGET)) }
        link(str(R.string.name_hint), card.title.ifEmpty { str(R.string.none) }) {
            val field = android.widget.EditText(c).apply { setText(card.title); setSingleLine() }
            AlertDialog.Builder(c).setTitle(str(R.string.name_hint)).setView(android.widget.FrameLayout(c).apply { setPadding(c.dp(22), c.dp(8), c.dp(22), 0); addView(field) }).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ -> save(all, i, card.copy(title = field.text.toString().trim())); (activity as? SettingsActivity)?.retitle() }.show()
        }
        link(str(R.string.card_shown), whenShown(card)) {
            AlertDialog.Builder(c).setTitle(str(R.string.card_shown)).setItems(cardTimes.values.toTypedArray()) { _, k ->
                val kind = cardTimes.keys.elementAt(k)
                if (kind != Card.HOURS) save(all, i, card.copy(shown = kind)) else {
                    val h24 = android.text.format.DateFormat.is24HourFormat(c)
                    fun ask(title: Int, m: Int, then: (Int) -> Unit) = if (!isAdded) Unit else android.app.TimePickerDialog(c, { _, h, min -> then(h * 60 + min) }, m / 60, m % 60, h24).apply { setTitle(str(title)) }.show()
                    ask(R.string.from, card.from) { a -> ask(R.string.until, card.to) { b -> save(all, i, card.copy(shown = kind, from = a, to = b)) } }
                }
            }.show()
        }
        link(str(R.string.card_opens), PickerActivity.describe(c, card.main)) { choose(-1) }
        section(str(R.string.card_buttons)) {
            card.buttons.forEachIndexed { n, b -> link(str(R.string.button_n, n + 1), PickerActivity.describe(c, b)) { choose(n) } }
            if (card.buttons.size < Card.MAX_BUTTONS) link(str(R.string.add_button)) { choose(card.buttons.size) }
        }
        link(str(R.string.remove_card)) { p[P.cards] = Card.write(all.filterIndexed { n, _ -> n != i }); parentFragmentManager.popBackStack() }
    }

    // The steps of the first setup: the same settings as elsewhere, only fewer.

    /** Adjusts the chosen shape, if it is one that can be. */
    private fun dial(shape: Pref<String>, all: Map<String, Pref<Int>>) {
        val d = Shapes.dials[p[shape]] ?: return
        slider(all.getValue(p[shape]), str(when (p[shape]) { "SQUIRCLE" -> R.string.roundness; "FLOWER" -> R.string.petals; "CYLINDER" -> R.string.curve; else -> R.string.corner_size }), d.low, d.high, str(R.string.percent))
    }

    private fun shapes() = names(if (p[P.iconPack].isEmpty()) SHAPES - "PACK" else SHAPES)

    private fun nights() = mapOf("OFF" to str(R.string.off), "ALWAYS" to str(R.string.always_on)) + (if (Support.systemNight) mapOf("SYSTEM" to str(R.string.follow_system)) else emptyMap()) + mapOf("TIME" to str(R.string.on_schedule))

    private fun setupIcons() {
        sample(P.desktopCell)
        choice(P.iconShape, str(R.string.icon_shape), shapes() - "CUSTOM") { app.icons.refresh(); reload() }; dial(P.iconShape, P.iconDials); slider(P.desktopCell.iconScale, str(R.string.icon_size), 40, 220, str(R.string.percent), 5)
        switch(P.desktopCell.label, str(R.string.show_labels)); switch(P.iconShadow, str(R.string.icon_shadow))
        choice(P.nightMode, str(R.string.page_night), nights())
    }

    private fun setupSearch() {
        choice(P.searchBar, str(R.string.search_bar), mapOf("WIDGET" to str(R.string.setup_bar_page), "TOP" to str(R.string.placement_top), "DOCK_ABOVE" to str(R.string.placement_above), "DOCK_BELOW" to str(R.string.placement_below)))
        choice(P.searchProvider, str(R.string.action_web_search), Actions.PROVIDERS.mapValues { it.value.first.ifEmpty { str(R.string.provider_system) } } + Actions.quickly(ctx))
        switch(P.searchCards, str(R.string.search_cards)); switch(P.searchContacts, str(R.string.include_contacts), str(R.string.include_contacts_about)) { if (it) contacts.launch(Manifest.permission.READ_CONTACTS) }
    }

    private fun setupDrawer() {
        sample(P.drawerCell)
        choice(P.drawerStyle, str(R.string.style), mapOf("VERTICAL" to str(R.string.style_vertical), "HORIZONTAL" to str(R.string.style_horizontal), "LIST" to str(R.string.style_list)))
        slider(P.drawerCols, str(R.string.columns), 2, 12); color(P.drawerColor, str(R.string.background))
        switch(P.drawerSmart, str(R.string.smart_folders), str(R.string.smart_folders_about)) { if (it) toast(count(R.plurals.n_sorted, SmartFolders.fill(app))) }
        switch(P.drawerFrequent, str(R.string.frequent_row))
    }

    // ---- Permissions ----------------------------------------------------------------------------------------------

    /** Each permission with what it is for, and whether Mira has it. */
    private fun permissions() {
        note(str(R.string.permissions_about))
        for (a in Access.entries) {
            val on = a.allowed(ctx)
            link(str(a.label), str(if (on) R.string.access_on else R.string.access_off, str(a.why))) { ask(a) }.apply { setIcon(if (on) R.drawable.ic_check_on else R.drawable.ic_check_off); isIconSpaceReserved = true }
            // Without a style, there is nothing to see on the icons.
            if (a == Access.NOTIFICATIONS && on) badgeStyle(str(R.string.page_badges)).isIconSpaceReserved = true
        }
        // Since Android 13, apps installed from a file are refused these two at first.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !(BadgeService.enabled(ctx) && ActionService.enabled(ctx))) link(str(R.string.restricted), str(R.string.restricted_about)) { settings(Access.appInfo(ctx)) }.isIconSpaceReserved = true
        section(str(R.string.access_given)) { val has = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty(); for ((p, why) in Access.GIVEN) if (p.any { it in has }) note(str(why)) }
        section(str(R.string.access_never)) { note(str(R.string.access_never_about)) }
    }

    /** Opens the first of these that this phone has. */
    private fun settings(vararg pages: Intent) { for (i in pages) try { return startActivity(i) } catch (_: android.content.ActivityNotFoundException) { } catch (_: SecurityException) { } }

    private var asked: Access? = null
    private var explained = false
    private val answer = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val a = asked ?: return@registerForActivityResult
        if (ok) a.turnsOn?.let { p[it] = true }
        // After two refusals, Android answers by itself, without showing a question.
        else if (!explained && !shouldShowRequestPermissionRationale(a.permission!!)) AlertDialog.Builder(ctx).setTitle(str(a.label)).setMessage(str(R.string.access_refused))
            .setPositiveButton(str(R.string.open_settings)) { _, _ -> if (isAdded) settings(Access.appInfo(ctx)) }.setNegativeButton(android.R.string.cancel, null).show()
        reload()
    }
    private fun ask(a: Access) = when {
        a == Access.HOME -> settings(Intent(Settings.ACTION_HOME_SETTINGS))
        a == Access.NOTIFICATIONS -> settings(*Access.notifications(ctx).toTypedArray())
        a == Access.ACTIONS -> settings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        a == Access.CLOCK -> clockCommand()
        a.allowed(ctx) -> settings(Access.appInfo(ctx))
        else -> { asked = a; explained = shouldShowRequestPermissionRationale(a.permission!!); answer.launch(a.permission) }
    }

    private fun clockCommand() = AlertDialog.Builder(ctx).setTitle(str(R.string.clock)).setMessage(str(R.string.clock_permission, Clock.command(ctx)))
        .setNeutralButton(str(R.string.copy_text)) { _, _ -> ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("adb", Clock.command(ctx))) }
        .setPositiveButton(android.R.string.ok, null).show()

    private fun badgeStyle(name: String) = choice(P.badgeStyle, name, mapOf("OFF" to str(R.string.off), "COUNT" to str(R.string.badge_number), "DOT" to str(R.string.badge_dot), "DYNAMIC" to str(R.string.badge_icon)))

    private fun badges() {
        if (!BadgeService.enabled(ctx)) link(str(R.string.allow_notifications), str(R.string.allow_notifications_about)) { ask(Access.NOTIFICATIONS) }
        badgeStyle(str(R.string.style))
        choice(P.badgePosition, str(R.string.position), mapOf("TOP_RIGHT" to str(R.string.top_right), "TOP_LEFT" to str(R.string.top_left), "BOTTOM_RIGHT" to str(R.string.bottom_right), "BOTTOM_LEFT" to str(R.string.bottom_left)))
        slider(P.badgeSize, str(R.string.size), 50, 200, str(R.string.percent), 10); switch(P.badgeAutoColor, str(R.string.match_icon)); color(P.badgeColor, str(R.string.colour)); switch(P.badgeOngoing, str(R.string.count_ongoing))
    }

    private fun backup() {
        link(str(R.string.back_up), str(R.string.back_up_about)) { save.launch("mira-${LocalDate.now()}.mirabackup") }
        link(str(R.string.restore), str(R.string.restore_about)) { startActivity(Intent(ctx, ImportActivity::class.java)) }
        link(str(R.string.import_launcher), str(R.string.import_launcher_about)) { startActivity(Intent(ctx, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_LAUNCHERS, true)) }
        if (ImportActivity.canUndo(ctx)) link(str(R.string.undo_import), str(R.string.undo_import_about)) { startActivity(Intent(ctx, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_UNDO, true)) }
        val left = p[P.unmapped]
        if (left.isNotEmpty()) link(str(R.string.not_carried), count(R.plurals.n_from_last_import, left.lines().size)) { AlertDialog.Builder(ctx).setTitle(str(R.string.not_carried_title)).setMessage(left)
            .setNeutralButton(str(R.string.copy_text)) { _, _ ->
                ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.not_carried), left))
                if (android.os.Build.VERSION.SDK_INT < 33) toast(str(R.string.copied)) // newer versions say so themselves
            }.setPositiveButton(android.R.string.ok, null).show() }
        link(str(R.string.reset_settings), str(R.string.reset_settings_about)) {
            AlertDialog.Builder(ctx).setMessage(str(R.string.reset_question))
                .setPositiveButton(str(R.string.reset)) { _, _ -> val keep = p.snapshot().filterKeys { it in Store.LAYOUT_KEYS }; p.putAll(keep + (P.onboarded.key to true), clearFirst = true); toast(str(R.string.settings_reset)) }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    private var reportPack = false
    /** Shows all of it before any of it goes anywhere. */
    private fun report() {
        val c = ctx; val text = Report.write(app, reportPack)
        fun copy() = c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.page_report), text))
        link(str(R.string.report_open), str(R.string.report_open_about)) {
            copy()
            try { startActivity(Intent(Intent.ACTION_VIEW, Report.form(c))) } catch (_: android.content.ActivityNotFoundException) { toast(str(R.string.no_browser)) }
        }
        link(str(R.string.report_copy)) { copy(); toast(str(R.string.copied)) }
        link(str(R.string.report_save)) { saveReport.launch("Mira report.txt") }
        if (p[P.iconPack].isNotEmpty()) SwitchPreferenceCompat(c).add(str(R.string.report_pack), str(R.string.report_pack_about)) {
            isPersistent = false; isChecked = reportPack; setOnPreferenceChangeListener { _, v -> reportPack = v as Boolean; view?.post(::reload); true }
        }
        section(str(R.string.report_all)) { LongText(c).add(str(R.string.report_none_of), text) { isSelectable = false } }
    }

    private fun about() {
        link(str(R.string.version, ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()), str(R.string.about_text)) {}
        link(str(R.string.page_versions), str(R.string.page_versions_about)) { go("versions") }
        link(str(R.string.setup_again), str(R.string.setup_again_about)) { startActivity(Intent(ctx, SetupActivity::class.java)) }
        switch(P.automation, str(R.string.allow_automation), str(R.string.allow_automation_about, "app.miralauncher.ACTION"))
        link(str(R.string.action_restart)) { app.icons.forgetAll(); app.apps.reload(); app.changed(); toast(str(R.string.restarted)) }
    }

    /** What depends on the Android version: first on this phone, then version by version. */
    private fun versions() {
        val here = android.os.Build.VERSION.SDK_INT; val all = Support.limits
        section(str(R.string.android_n_here, Support.version(here))) {
            note(str(R.string.versions_count, all.count { it.works() }.toString(), all.size.toString()))
            for (x in all.sortedBy { it.works() }) {
                val limit = if (here < x.since) str(R.string.needs_android, Support.version(x.since)) else str(R.string.up_to_android, Support.version(x.until))
                VersionLine(ctx, false).add(str(x.name), if (x.works()) str(R.string.works_here) else listOfNotNull(limit, x.without.takeIf { it != 0 }?.let { str(it) }).joinToString(" ")) {
                    setIcon(if (x.works()) R.drawable.ic_tick else R.drawable.ic_none); isIconSpaceReserved = true
                }
            }
            note(str(R.string.version_makers))
        }
        section(str(R.string.every_version)) {
            for (v in (Support.versions.keys + here).sortedDescending()) {
                fun names(l: List<Support.Limit>) = l.joinToString(" · ") { str(it.name) }
                val new = all.filter { it.since == v && v > Support.OLDEST }; val gone = all.filter { it.until == v - 1 }
                val lines = listOfNotNull(str(R.string.version_oldest).takeIf { v == Support.OLDEST }, new.takeIf { it.isNotEmpty() }?.let { str(R.string.version_new, names(it)) }, gone.takeIf { it.isNotEmpty() }?.let { str(R.string.version_gone, names(it)) })
                VersionLine(ctx, v == here).add(str(if (v == here) R.string.android_n_here else R.string.android_n, Support.version(v)), lines.joinToString("\n").ifEmpty { str(R.string.version_same) }) {}
            }
        }
    }

    companion object {
        /** Followed by its number: the page of one card. */
        const val CARD = "card:"
        /** Pages about something that can be seen on the home screen or in the drawer. */
        val SHOWN = setOf("home", "dock", "drawer", "folders", "look", "packs", "themes", "night", "gestures", "search", "badges", "cards")
        val TITLES = mapOf(
            "home" to R.string.page_home, "dock" to R.string.page_dock, "drawer" to R.string.action_app_drawer, "folders" to R.string.folders, "look" to R.string.page_look, "themes" to R.string.page_themes, "night" to R.string.page_night,
            "gestures" to R.string.page_gestures, "search" to R.string.search, "badges" to R.string.page_badges, "cards" to R.string.page_cards, "packs" to R.string.icon_pack, "permissions" to R.string.page_permissions, "backup" to R.string.page_backup, "report" to R.string.page_report, "about" to R.string.page_about, "versions" to R.string.page_versions,
        )
        private val ICONS = mapOf("packs" to R.drawable.ic_page_look, 
            "home" to R.drawable.ic_page_home, "dock" to R.drawable.ic_page_dock, "drawer" to R.drawable.ic_page_drawer, "folders" to R.drawable.ic_page_folders, "look" to R.drawable.ic_page_look, "themes" to R.drawable.ic_page_themes, "night" to R.drawable.ic_page_night,
            "gestures" to R.drawable.ic_page_gestures, "search" to R.drawable.ic_page_search, "badges" to R.drawable.ic_page_badges, "cards" to R.drawable.ic_page_cards, "permissions" to R.drawable.ic_page_permissions, "backup" to R.drawable.ic_page_backup, "report" to R.drawable.ic_page_report, "about" to R.drawable.ic_page_about, "versions" to R.drawable.ic_info,
        )
        private val EFFECTS = Effects.names.zip(listOf(R.string.effect_simple, R.string.effect_cube, R.string.effect_card_stack, R.string.effect_tablet, R.string.effect_accordion, R.string.effect_flip, R.string.effect_wipe, R.string.effect_throw, R.string.effect_zoom, R.string.effect_revolving_door, R.string.effect_fade)).toMap()
        private val SHAPES = Shapes.names.zip(listOf(R.string.shape_default, R.string.shape_circle, R.string.shape_squircle, R.string.shape_rounded, R.string.shape_square, R.string.shape_teardrop, R.string.shape_cylinder, R.string.shape_hexagon, R.string.shape_octagon, R.string.shape_pentagon, R.string.shape_heptagon, R.string.shape_hexagon_tall, R.string.shape_flower, R.string.shape_pebble, R.string.shape_vessel, R.string.shape_crop, R.string.shape_custom, R.string.shape_pack)).toMap()
        private val CORNERS = linkedMapOf("TOP_LEFT" to R.string.top_left, "TOP_RIGHT" to R.string.top_right, "BOTTOM_RIGHT" to R.string.bottom_right, "BOTTOM_LEFT" to R.string.bottom_left)
        private val KINDS = Shapes.corners.zip(listOf(R.string.shape_circle, R.string.shape_squircle, R.string.shape_rounded, R.string.shape_square, R.string.shape_cut)).toMap()
    }
}
