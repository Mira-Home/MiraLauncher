package app.miralauncher.settings

import android.app.Activity
import app.miralauncher.LongScreenshots
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.widget.SearchView
import app.miralauncher.ui.TextField
import java.io.IOException
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.apps.Names
import app.miralauncher.icons.Face
import app.miralauncher.icons.Fit
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.Moving
import app.miralauncher.icons.Pictures
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.icons.WeatherPack
import app.miralauncher.model.Action
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.weather.WeatherFrom
import app.miralauncher.model.Support
import app.miralauncher.str
import app.miralauncher.ui.Choice
import app.miralauncher.ui.ChoiceList
import app.miralauncher.ui.Makers
import app.miralauncher.ui.Match
import app.miralauncher.ui.WidgetList
import app.miralauncher.ui.WidgetPanel
import app.miralauncher.ui.Widgets
import app.miralauncher.ui.dp
import app.miralauncher.ui.searchKeyboard
import app.miralauncher.ui.sign

/** Chooses either something to open (action, app or shortcut) or an icon. */
class PickerActivity : ShadedActivity() {
    private val app by lazy { App.of(this) }
    /** The picture that is being placed in the icon shape. */
    private val held by viewModels<Fitting>()
    private var fitting: FitPage? = null

    private val image = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        // A large picture takes its time, and the phone may be turned meanwhile.
        val held = held; val files = contentResolver; val to = android.os.Handler(android.os.Looper.getMainLooper())
        kotlin.concurrent.thread(name = "picture") {
            val f = try { Fit(Pictures.read(files, uri) { w, h -> maxOf(w, h) / 1024 }) } catch (_: IOException) { null }
            to.post { held.fit = f; held.come?.invoke() }
        }
    }

    @Suppress("DEPRECATION")
    private val weather = WeatherSetup(this) { takeIf { !isDestroyed && !isFinishing } }
    private val shortcut = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) Makers.made(app, r.data) { made -> if (!isDestroyed) made?.target?.let(::done) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fitSystemBars(findViewById(android.R.id.content)); supportActionBar?.setDisplayHomeAsUpEnabled(true)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (shown?.clear() == true || widgets?.clear() == true) return; icons = null; making = null; fitting = null; held.fit = null; invalidateOptionsMenu(); before.removeLastOrNull()?.invoke() ?: finish() }
        })
        held.come = { if (held.fit == null) android.widget.Toast.makeText(this, str(R.string.image_unreadable), android.widget.Toast.LENGTH_SHORT).show() else { before.clear(); before += ::iconSources; fit() } }
        when (intent.getStringExtra(EXTRA_MODE)) { ICON -> { iconSources(); state?.getString(FACE)?.let(Face::read)?.let { f -> before += ::iconSources; before += ::moving; face(f) }; if (held.fit != null) { before += ::iconSources; fit() } }; ACTION -> actions(); SCREEN -> screens(); WIDGET -> widgets(); else -> targets() }
    }

    override fun onOptionsItemSelected(i: android.view.MenuItem) = if (i.itemId == android.R.id.home) true.also { onBackPressedDispatcher.onBackPressed() } else super.onOptionsItemSelected(i)

    /** A moving icon that is being made, which is not lost when the phone is turned. */
    private var making: MovingPage? = null
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); making?.let { out.putString(FACE, it.face.toString()) } }

    private var shown: ChoiceList? = null
    /** Leads back from a list to the one before it. */
    private val before = ArrayDeque<() -> Unit>()

    private fun list(all: List<Choice>, hint: String = str(R.string.search)) = ChoiceList(this, all, hint).also { shown = it; making = null; fitting = null; setContentView(it) }

    private fun title(section: String?) { title = intent.getStringExtra(EXTRA_TITLE) ?: str(R.string.choose_action); supportActionBar?.subtitle = section }

    private fun appChoices(now: Launchable?, deep: Boolean) = app.apps.all.map { a ->
        Choice(if (a.profile > 0) str(R.string.work_suffix, a.label) else a.label, words = listOf(a.original), about = if (deep) str(R.string.app_word) else null, chosen = now == a.target, deep = deep, picture = { app.icons.of(a) }) { done(a.target) }
    }

    private fun shortcutChoices(now: Launchable?, deep: Boolean): List<Choice> {
        val from = app.apps.all.associate { it.component.packageName to it.label }
        return app.apps.launcherApps.profiles.flatMap { u -> app.apps.profileOf(u).let { p -> app.apps.shortcuts(null, p).map { Launchable.Shortcut(it.`package`, it.id, p, (it.shortLabel ?: it.id).toString()) } } }.map { t ->
            Choice(t.label, about = from[t.pkg] ?: t.pkg, words = listOfNotNull(from[t.pkg]), chosen = now is Launchable.Shortcut && now.pkg == t.pkg && now.id == t.id, deep = deep, picture = { app.icons.of(t) }) { done(t) }
        }
    }

    private fun action(a: Action, name: String, section: String, now: Boolean) =
        Choice(name, section, a.sign, chosen = now, opens = a == Action.GO_TO_PAGE) { if (a == Action.GO_TO_PAGE) pageNumber() else done(Launchable.Do(a)) }

    private fun targets() {
        title(null); before.clear()
        val now = Launchable.parse(intent.getStringExtra(EXTRA_NOW)); val any = intent.hasExtra(EXTRA_NOW)
        val all = ArrayList<Choice>()
        // What is set now is seen without scrolling for it.
        if (now is Launchable.Do) all += action(now.action, describe(this, now), "", true)
        else if (now != null) all += Choice(describe(this, now), chosen = true, picture = { app.icons.of(now) }) { done(now) }
        all += Choice(str(R.string.none), sign = R.drawable.ic_none, chosen = any && now == null) { done(null) }
        all += Choice(str(R.string.open_app), sign = R.drawable.ic_page_drawer, opens = true) { before += ::targets; title(str(R.string.choose_app)); list(appChoices(now, false), str(R.string.search_apps)) }
        all += Choice(str(R.string.open_shortcut), sign = R.drawable.ic_share, opens = true) { before += ::targets; shortcuts(now) }
        all += ownActions((now as? Launchable.Do)?.action)
        val list = list(all + appChoices(now, true).filterNot { it.chosen }, str(R.string.search_actions))
        // Asking every app for its shortcuts takes a moment.
        IconGrid.loader.execute { val more = try { shortcutChoices(now, true).filterNot { it.chosen } } catch (_: RuntimeException) { emptyList() }; IconGrid.main.post { list.more(more) } }
    }

    private fun ownActions(but: Action? = null) = Support.actions.groupBy { part(it) }.toSortedMap().flatMap { (section, l) -> (l - setOfNotNull(but)).map { action(it, str(it.label), str(PARTS[section]), false) } }
    /** Only what Mira itself can do, for an icon of its own. */
    private fun actions() { title(null); list(ownActions()) }

    /** The apps whose screens can be opened. Those of a work profile open only as a whole. */
    private fun screens() {
        title(str(R.string.choose_app))
        list(app.apps.all.filter { it.profile <= 0 && it.component.packageName != packageName }.distinctBy { it.component.packageName }.map { a ->
            Choice(a.label, words = listOf(a.original), opens = true, picture = { app.icons.of(a) }) { before += ::screens; screensOf(a.component.packageName, a.label) }
        }, str(R.string.search_apps))
    }

    /** The screens of an app that it lets others open. Large apps have hundreds, and their names take a moment. */
    private fun screensOf(pkg: String, name: String) {
        title(name); list(emptyList()); val here = shown; val pm = packageManager
        IconGrid.loader.execute {
            val found = try {
                pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_ACTIVITIES).activities.orEmpty()
                    .filter { it.exported && (it.permission == null || checkSelfPermission(it.permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) }.map { it to it.loadLabel(pm).toString() }
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) { emptyList() } catch (_: RuntimeException) { emptyList() }
            val all = found.sortedWith(compareBy(java.text.Collator.getInstance(), Pair<android.content.pm.ActivityInfo, String>::second).thenBy { it.first.name }).map { (i, label) ->
                val own = i.name.substringAfterLast('.')
                Choice(label, about = own, words = listOf(own), picture = { app.icons.of(i) }) { done(Launchable.Launch(Intent(Intent.ACTION_MAIN).setClassName(pkg, i.name), label)) }
            }
            IconGrid.main.post { if (!isDestroyed && shown === here) list(all, str(R.string.search)) }
        }
    }

    private var widgets: WidgetPanel? = null
    /** The list that the home screen has too, but only of widgets. */
    private fun widgets() {
        title = str(R.string.menu_widgets); val now = intent.getStringExtra(EXTRA_NOW)?.let(android.content.ComponentName::unflattenFromString)
        val bg = shades?.page?.ground ?: android.util.TypedValue().let { theme.resolveAttribute(android.R.attr.colorBackground, it, true); it.data }
        fun done(w: String) { setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_WIDGET, w)); finish() }
        val list = WidgetList(this, bg, Widgets.offers(this), now, none = if (now == null) null else { -> done("") }) { w -> done(w.info!!.provider.flattenToString()) }
        widgets = WidgetPanel(this, bg, list, words = false).also(::setContentView)
    }

    private fun pageNumber() {
        val f = TextField(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; hint = str(R.string.page_number) }
        Question(this).setView(f).setPositiveButton(android.R.string.ok) { _, _ -> done(Launchable.Do(Action.GO_TO_PAGE, f.text.toString().toIntOrNull() ?: 0)) }.show()
    }

    private fun shortcuts(now: Launchable?) {
        title(str(R.string.choose_shortcut))
        val makers = Makers.all(this).map { it to it.loadLabel(packageManager).toString() }.sortedWith(compareBy(java.text.Collator.getInstance()) { it.second })
        val screens = Choice(str(Makers.Own.SCREEN.label), sign = Makers.Own.SCREEN.sign, opens = true) { before += { shortcuts(now) }; screens() }
        val list = list(listOf(screens) + makers.map { (m, name) ->
            Choice(str(R.string.with_ellipsis, name), str(R.string.shortcuts_to_make), opens = true, picture = { app.icons.of(m.loadIcon(packageManager)) }) {
                try { shortcut.launch(Makers.ask(Makers.name(m))) }
                catch (_: SecurityException) { android.widget.Toast.makeText(this, str(R.string.app_disallows), android.widget.Toast.LENGTH_SHORT).show() }
                catch (_: android.content.ActivityNotFoundException) { }
            }
        }, str(R.string.search_shortcuts))
        IconGrid.loader.execute {
            val more = try { shortcutChoices(now, false) } catch (_: RuntimeException) { emptyList() }.map { c -> Choice(c.name, str(R.string.shortcuts_ready), about = c.about, words = c.words, chosen = c.chosen, picture = c.picture, act = c.act) }
            IconGrid.main.post { if (!isDestroyed) list.more(more) }
        }
    }

    private fun done(t: Launchable?) { setResult(RESULT_OK, Intent().putExtra(RESULT_TARGET, t?.serialize().orEmpty())); finish() }

    private fun iconSources() {
        title = str(R.string.choose_icon); before.clear()
        val packs = IconPack.installed(this).entries.toList()
        // The one that is there now, if it can be changed.
        val now = intent.getByteArrayExtra(EXTRA_NOW)?.let { Moving.read(this, it) }?.let { m -> Face.like(m.name, app.prefs[P.clockSeconds]) }
        list(listOfNotNull(
            now?.let { f -> Choice(str(R.string.face_edit), picture = { f.moving(this).bytes().let { app.icons.unstyled(it, app.prefs.shape(P.iconShape)) } }, alive = { f.moving(this).let { it.moment(java.time.LocalDateTime.now(), app.icons.seconds(it)) } }, opens = true) { before += ::iconSources; face(f) } },
            Choice(str(R.string.default_icon), sign = R.drawable.ic_restart) { setResult(RESULT_OK, Intent()); finish() },
            Choice(str(R.string.image_from_device), sign = R.drawable.ic_picture) { image.ask(this, "image/*") },
            Choice(str(R.string.icon_of_app), sign = R.drawable.ic_page_drawer, opens = true) {
                before += ::iconSources; title = str(R.string.icon_of_app); grid(app.apps.all.map { a -> IconChoice(a.label, listOf(a.original), { Moving.ofApp(this, a.component) }) { app.icons.of(a) } }, false)
            },
            Choice(str(R.string.moving_icons), sign = R.drawable.ic_clock, about = str(R.string.moving_icons_about), opens = true) { before += ::iconSources; moving() },
        ) + packs.map { (pkg, name) -> Choice(name, str(R.string.icon_packs), opens = true, picture = { app.icons.of(packageManager.getApplicationIcon(pkg)) }) { before += ::iconSources; pack(pkg, name) } })
    }

    /** Calendars, clocks and the weather, for any app. */
    private fun moving() {
        title = str(R.string.moving_icons); val packs = IconPack.installed(this).entries.toList()
        fun choice(name: String, section: String, m: Moving, about: String? = null, opens: Boolean = false, act: () -> Unit = { finishIcon(m) }) = Choice(name, section, about = about, opens = opens, alive = { m.moment(java.time.LocalDateTime.now(), app.icons.seconds(m)) }, picture = { m.bytes().let { app.icons.unstyled(it, app.prefs.shape(P.iconShape)) } }, act = act)
        val own = FaceKind.entries.map { k -> val f = Face.ready(k)[if (k == FaceKind.CALENDAR) 3 else 0]; choice(str(k.title), "", f.moving(this), str(k.about), true) { before += ::moving; face(Face.ready(k)[0]) } }
        val on = app.prefs[P.clockSeconds]
        val hand = Choice(str(R.string.clock_seconds), sign = R.drawable.ic_clock, about = str(if (on) R.string.on else R.string.off)) { app.prefs[P.clockSeconds] = !on; app.icons.refresh(); moving() }
        val list = list(own + hand)
        // Icon packs can be large.
        IconGrid.loader.execute {
            val more = packs.flatMap { (pkg, name) -> IconPack.load(this, pkg)?.allMoving().orEmpty().map { (n, m) -> choice(Names.ofIcon(n) ?: n.trim('_'), name, m) } } +
                WeatherPack.installed(this).flatMap { (pkg, name) -> listOf(weather(str(R.string.weather), name, "sky", pkg), weather(str(R.string.weather_icon_alone), name, WeatherIcons.ALONE, pkg)) }
            IconGrid.main.post { if (!isDestroyed && shown === list) list.more(more) }
        }
    }

    /** Where the user makes one of their own, beginning with [f]. */
    private fun face(f: Face) {
        title = str(f.kind.title); shown = null
        making = MovingPage(this, f) { m -> if (m.ofWeather) sky { finishIcon(m) } else finishIcon(m) }.also(::setContentView)
    }

    /** One that shows the weather with the pictures of [pack]. */
    private fun weather(name: String, section: String, ground: String, pack: String) = Choice(name, section, picture = { WeatherIcons.of(this, ground, pack)?.bytes()?.let { app.icons.unstyled(it, app.prefs.shape(P.iconShape)) } }) { sky { WeatherIcons.of(this, ground, pack)?.let(::finishIcon) } }

    /** Goes on with [done] once it is known where the weather comes from, which has to be allowed first. */
    private fun sky(done: () -> Unit) {
        // A widget tells how warm it is, but not whether it rains.
        if (WeatherFrom.sky(this)) done()
        else Question(this).setTitle(str(R.string.weather_from)).setItems(arrayOf(str(R.string.from_online), str(R.string.from_breezy))) { _, i -> if (i == 0) weather.online(done = done) else weather.breezy(done) }.show()
    }

    private fun pack(pkg: String, name: String) {
        title = name; shown = null
        setContentView(android.widget.FrameLayout(this).apply { addView(android.widget.ProgressBar(context), android.widget.FrameLayout.LayoutParams(dp(48), dp(48), android.view.Gravity.CENTER)) })
        val here = app.apps.all.associate { it.component.packageName to it.original }
        // Large packs have thousands of icons.
        IconGrid.loader.execute {
            val p = IconPack.load(this, pkg); val named = p?.let { choices(it, here) }.orEmpty(); val found = named.values.toList(); val first = p?.let { made(it, named) }.orEmpty()
            IconGrid.main.post { if (!isDestroyed && title == name) grid(found, true, first) }
        }
    }

    private fun bitmap(d: android.graphics.drawable.Drawable): Bitmap {
        val s = app.icons.size
        return androidx.core.graphics.createBitmap(s, s).also { d.setBounds(0, 0, s, s); d.draw(android.graphics.Canvas(it)) }
    }

    private var icons: IconGrid? = null

    private fun grid(choices: List<IconChoice>, slow: Boolean, made: List<Made> = emptyList()) {
        icons = IconGrid(this, choices, slow, made) { c -> c.moving?.invoke()?.let(::finishIcon) ?: c.load()?.let(::finishIcon) }
        shown = null; setContentView(icons); invalidateOptionsMenu()
    }

    /** All icons by the names of their files. Each is called after the app it is for, if that is here. Otherwise the picture's own name says more than the package. */
    internal fun choices(pack: IconPack, here: Map<String, String>): Map<String, IconChoice> {
        val users = pack.users()
        return pack.every().associate { (n, m) ->
            val pkgs = users[n].orEmpty(); val mine = pkgs.mapNotNull(here::get).distinct(); val own = Names.ofIcon(n)
            n to icon(n, mine.singleOrNull() ?: own ?: pkgs.firstOrNull()?.let(Names::guess) ?: n.trim('_'), mine + listOfNotNull(own, n), m, pack)
        }
    }
    private fun icon(n: String, name: String, words: List<String>, m: Moving?, pack: IconPack) = IconChoice(name, words, m?.let { { it } }, m) { if (m != null) app.icons.now(m) else pack.drawable(n)?.let(::bitmap) }

    /** The icons that [pack] has for the app that this is about, called what they are in [named], the list of all its icons. Then some for apps whose names have that of this one in them. */
    internal fun made(pack: IconPack, named: Map<String, IconChoice>): List<Made> {
        val c = intent.getStringExtra(EXTRA_APP)?.let(android.content.ComponentName::unflattenFromString) ?: return emptyList()
        val same = app.apps.all.filter { it.component.packageName == c.packageName }; val e = same.firstOrNull { it.component == c } ?: same.singleOrNull()
        val label = e?.label ?: app.store.nameOf(c.packageName)
        // An app that a shortcut belongs to counts as a whole.
        val own = pack.made(e?.component ?: c, e == null || app.apps.alone(e)); val all = own.map { (n, m) -> icon(n, named[n]?.name?.takeIf { it != n.trim('_') } ?: Names.ofIcon(n) ?: label, emptyList(), m, pack) }
        val names = setOfNotNull(label, e?.original); val taken = own.map { it.first }.toSet()
        val near = named.filter { (n, i) -> n !in taken && names.any { Match.holds(i.name, it) } }.values.sortedWith(compareBy<IconChoice> { it.name.length }.thenBy { it.name }).take(SIMILAR).map { it.again() }
        return listOf(Made(str(R.string.made_for, label), all), Made(str(R.string.similar_names), near, large = false)).filter { it.icons.isNotEmpty() }
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        fitting?.let { it.menu(menu, shades?.bar?.text ?: -1); return true }
        val grid = icons ?: return false
        val field = SearchView(supportActionBar?.themedContext ?: this).apply {
            queryHint = str(R.string.search_icons); maxWidth = Int.MAX_VALUE
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or searchKeyboard(this@PickerActivity.app.prefs)
            setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(q: String) = false.also { clearFocus() }
                override fun onQueryTextChange(q: String) = true.also { grid.filter(q) }
            })
        }
        val item = menu.add(R.string.search_icons)
        item.setIcon(getDrawable(R.drawable.ic_search)!!.mutate().apply { setTint(shades?.bar?.text ?: -1) }).setActionView(field)
            .setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS or android.view.MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW)
        // Back closes the search first, whichever way this Android passes it on.
        val back = object : androidx.activity.OnBackPressedCallback(false) { override fun handleOnBackPressed() { item.collapseActionView() } }
        onBackPressedDispatcher.addCallback(this, back)
        item.setOnActionExpandListener(object : android.view.MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(i: android.view.MenuItem) = true.also { back.isEnabled = true }
            override fun onMenuItemActionCollapse(i: android.view.MenuItem) = true.also { back.isEnabled = false }
        })
        return true
    }

    /** Kept small, as it is passed between activities and stored in the layout database. */
    private fun finishIcon(m: Moving) { setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_ICON, m.bytes())); finish() }
    private fun finishIcon(b: Bitmap) = finishIcon(FitPage.whole(b))
    private fun finishIcon(b: ByteArray) { setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_ICON, b)); finish() }
    private fun fit() {
        val f = held.fit ?: return; title = str(R.string.fit_picture); supportActionBar?.subtitle = null; shown = null
        fitting = FitPage(this, f, true) { finishIcon(FitPage.icon(f)) }.also(::setContentView); invalidateOptionsMenu()
    }

    companion object {
        /** How many icons with similar names are shown at most. */
        private const val SIMILAR = 8
        const val EXTRA_MODE = "mode"; const val TARGET = "target"; const val ICON = "icon"; const val ACTION = "action"; const val SCREEN = "screen"; const val WIDGET = "widget"
        /** What the choice is for, and what is set now. */
        const val EXTRA_TITLE = "title"; const val EXTRA_NOW = "now"
        /** The app that an icon is for, if it is for one. */
        const val EXTRA_APP = "app"
        /** In the place of an activity that nobody knows. */
        const val ANY = "any"
        private const val FACE = "face"
        /** [now]: the one that the user has chosen before. */
        fun icon(c: Context, of: android.content.ComponentName? = null, now: ByteArray? = null): Intent = Intent(c, PickerActivity::class.java).putExtra(EXTRA_MODE, ICON).apply { if (of != null) putExtra(EXTRA_APP, of.flattenToString()); if (now != null && Moving.isOne(now)) putExtra(EXTRA_NOW, now) }
        fun target(c: Context, title: String, now: String?) = Intent(c, PickerActivity::class.java).putExtra(EXTRA_MODE, TARGET).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_NOW, now.orEmpty())
        private val PARTS = listOf(R.string.search, R.string.page_home, R.string.actions_phone)
        private fun part(a: Action) = when (a) {
            Action.APP_DRAWER, Action.APP_SEARCH, Action.WEB_SEARCH, Action.VOICE_SEARCH, Action.ASSISTANT -> 0
            Action.EXPAND_NOTIFICATIONS, Action.EXPAND_QUICK_SETTINGS, Action.LOCK_SCREEN, Action.RECENT_APPS, Action.PREVIOUS_APP, Action.POWER_MENU, Action.SCREENSHOT -> 2
            else -> 1
        }
        const val RESULT_TARGET = "target"; const val RESULT_ICON = "icon"; const val RESULT_WIDGET = "widget"

        fun describe(c: Context, t: Launchable?): String = when (t) {
            null -> c.str(R.string.none)
            is Launchable.Do -> if (t.action == Action.GO_TO_PAGE && t.arg > 0) c.str(R.string.action_go_to_page_n, t.arg) else c.str(t.action.label)
            is Launchable.App -> App.of(c).apps.find(t)?.label ?: c.str(R.string.not_installed_suffix, App.of(c).store.nameOf(t.component.packageName))
            is Launchable.Shortcut -> t.label
            is Launchable.Launch -> t.label.ifEmpty { c.str(R.string.shortcut) }
        }
    }
}
