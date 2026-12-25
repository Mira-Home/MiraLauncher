package app.miralauncher.settings

import android.app.Activity
import app.miralauncher.LongScreenshots
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SearchView
import java.io.ByteArrayOutputStream
import java.io.IOException
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.apps.Names
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.Moving
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.icons.WeatherPack
import app.miralauncher.model.Action
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.online.Online
import app.miralauncher.model.Support
import app.miralauncher.str
import app.miralauncher.ui.Choice
import app.miralauncher.ui.ChoiceList
import app.miralauncher.ui.dp
import app.miralauncher.ui.privateKeyboard

/** Chooses either something to open (action, app or shortcut) or an icon. */
class PickerActivity : ShadedActivity() {
    private val app by lazy { App.of(this) }

    private val image = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) try {
            val b = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, i, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSampleSize(maxOf(1, maxOf(i.size.width, i.size.height) / 512))
            } else contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } ?: throw IOException("not an image")
            finishIcon(b)
        } catch (_: IOException) { android.widget.Toast.makeText(this, str(R.string.image_unreadable), android.widget.Toast.LENGTH_SHORT).show() }
    }

    @Suppress("DEPRECATION")
    private val shortcut = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val i = r.data?.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT)
        if (r.resultCode == RESULT_OK && i != null) done(Launchable.Launch(i, r.data?.getStringExtra(Intent.EXTRA_SHORTCUT_NAME) ?: str(R.string.shortcut)))
        else if (r.resultCode == RESULT_OK) app.apps.launcherApps.getPinItemRequest(r.data)?.let { q ->
            q.shortcutInfo?.let { s -> if (q.isValid && q.accept()) done(Launchable.Shortcut(s.`package`, s.id, app.apps.profileOf(s.userHandle), (s.shortLabel ?: s.id).toString())) }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fitSystemBars(findViewById(android.R.id.content))
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (shown?.clear() == true) return; icons = null; invalidateOptionsMenu(); before.removeLastOrNull()?.invoke() ?: finish() }
        })
        if (intent.getStringExtra(EXTRA_MODE) == ICON) iconSources() else targets()
    }

    private var shown: ChoiceList? = null
    /** Leads back from a list to the one before it. */
    private val before = ArrayDeque<() -> Unit>()

    private fun list(all: List<Choice>, hint: String = str(R.string.search)) = ChoiceList(this, all, hint).also { shown = it; setContentView(it) }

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
        Choice(name, section, sign(a), chosen = now, opens = a == Action.GO_TO_PAGE) { if (a == Action.GO_TO_PAGE) pageNumber() else done(Launchable.Do(a)) }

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
        for ((section, actions) in Support.actions.groupBy { part(it) }.toSortedMap()) for (a in actions)
            if (a != (now as? Launchable.Do)?.action) all += action(a, str(a.label), str(PARTS[section]), false)
        val list = list(all + appChoices(now, true).filterNot { it.chosen }, str(R.string.search_actions))
        // Asking every app for its shortcuts takes a moment.
        IconGrid.loader.execute { val more = try { shortcutChoices(now, true).filterNot { it.chosen } } catch (_: RuntimeException) { emptyList() }; IconGrid.main.post { list.more(more) } }
    }

    private fun pageNumber() {
        val f = android.widget.EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; hint = str(R.string.page_number) }
        Question(this).setView(f).setPositiveButton(android.R.string.ok) { _, _ -> done(Launchable.Do(Action.GO_TO_PAGE, f.text.toString().toIntOrNull() ?: 0)) }.show()
    }

    private fun shortcuts(now: Launchable?) {
        title(str(R.string.choose_shortcut))
        val makers = packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0).sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        list(makers.map { m ->
            Choice(str(R.string.with_ellipsis, m.loadLabel(packageManager)), str(R.string.shortcuts_to_make), opens = true, picture = { app.icons.of(m.loadIcon(packageManager)) }) {
                try { shortcut.launch(Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(m.activityInfo.packageName, m.activityInfo.name)) }
                catch (_: SecurityException) { android.widget.Toast.makeText(this, str(R.string.app_disallows), android.widget.Toast.LENGTH_SHORT).show() }
                catch (_: android.content.ActivityNotFoundException) { }
            }
        } + shortcutChoices(now, false).map { c -> Choice(c.name, str(R.string.shortcuts_ready), about = c.about, words = c.words, chosen = c.chosen, picture = c.picture, act = c.act) }, str(R.string.search_shortcuts))
    }

    private fun done(t: Launchable?) { setResult(RESULT_OK, Intent().putExtra(RESULT_TARGET, t?.serialize().orEmpty())); finish() }

    private fun iconSources() {
        title = str(R.string.choose_icon); before.clear()
        val packs = IconPack.installed(this).entries.toList()
        list(listOf(
            Choice(str(R.string.default_icon), sign = R.drawable.ic_restart) { setResult(RESULT_OK, Intent()); finish() },
            Choice(str(R.string.image_from_device), sign = R.drawable.ic_picture) { image.ask(this, "image/*") },
            Choice(str(R.string.icon_of_app), sign = R.drawable.ic_page_drawer, opens = true) {
                before += ::iconSources; title = str(R.string.icon_of_app); grid(app.apps.all.map { a -> IconChoice(a.label, listOf(a.original), { Moving.ofApp(this, a.component) }) { app.icons.of(a) } }, false)
            },
            Choice(str(R.string.moving_icons), sign = R.drawable.ic_clock, about = str(R.string.moving_icons_about), opens = true) { before += ::iconSources; moving(packs.map { it.toPair() }) },
        ) + packs.map { (pkg, name) -> Choice(name, str(R.string.icon_packs), opens = true, picture = { app.icons.of(packageManager.getApplicationIcon(pkg)) }) { before += ::iconSources; pack(pkg, name) } })
    }

    /** Calendars, clocks and the weather, for any app. */
    private fun moving(packs: List<Pair<String, String>>) {
        title = str(R.string.moving_icons)
        fun choice(name: String, section: String, m: Moving) = Choice(name, section, picture = { m.bytes().let { app.icons.unstyled(it, app.prefs.shape(P.iconShape)) } }) { finishIcon(m) }
        val own = Moving.OWN.map { (k, n) -> choice(str(n), "", Moving.own(k)) }; val list = list(own + WeatherIcons.OWN.map { (k, n) -> weather(str(n), "", k, null) })
        // Icon packs can be large.
        IconGrid.loader.execute {
            val more = packs.flatMap { (pkg, name) -> IconPack.load(this, pkg)?.allMoving().orEmpty().map { (n, m) -> choice(Names.ofIcon(n) ?: n.trim('_'), name, m) } } +
                WeatherPack.installed(this).flatMap { (pkg, name) -> listOf(weather(str(R.string.weather), name, "sky", pkg), weather(str(R.string.weather_icon_alone), name, WeatherIcons.ALONE, pkg)) }
            IconGrid.main.post { if (!isDestroyed) list.more(more) }
        }
    }

    /** One that shows the weather, which has to be allowed first. */
    private fun weather(name: String, section: String, ground: String, pack: String?) = Choice(name, section, about = if (pack == null) str(R.string.weather_source) else null, picture = { WeatherIcons.of(this, ground, pack)?.bytes()?.let { app.icons.unstyled(it, app.prefs.shape(P.iconShape)) } }) {
        GoOnline.ask(this, Online.WEATHER, R.string.weather, R.string.weather_tells, P.weatherPlace, { !isDestroyed && !isFinishing }) { WeatherIcons.of(this, ground, pack)?.let(::finishIcon) }
    }

    private fun pack(pkg: String, name: String) {
        title = name; shown = null
        setContentView(android.widget.FrameLayout(this).apply { addView(android.widget.ProgressBar(context), android.widget.FrameLayout.LayoutParams(dp(48), dp(48), android.view.Gravity.CENTER)) })
        val here = app.apps.all.associate { it.component.packageName to it.original }
        // Large packs have thousands of icons.
        IconGrid.loader.execute {
            val found = IconPack.load(this, pkg)?.let { choices(it, here) }.orEmpty()
            IconGrid.main.post { if (!isDestroyed && title == name) grid(found, true) }
        }
    }

    private fun bitmap(d: android.graphics.drawable.Drawable): Bitmap {
        val s = app.icons.size
        return androidx.core.graphics.createBitmap(s, s).also { d.setBounds(0, 0, s, s); d.draw(android.graphics.Canvas(it)) }
    }

    private var icons: IconGrid? = null

    private fun grid(choices: List<IconChoice>, slow: Boolean) {
        icons = IconGrid(this, choices, slow) { c -> c.moving?.invoke()?.let(::finishIcon) ?: c.load()?.let(::finishIcon) }
        shown = null; setContentView(icons); invalidateOptionsMenu()
    }

    /** Named after the app it is for, if that is here. Otherwise the picture's own name says more than the package. */
    private fun choices(pack: IconPack, here: Map<String, String>): List<IconChoice> {
        val users = pack.users()
        return pack.names().map { n ->
            val pkgs = users[n].orEmpty(); val mine = pkgs.mapNotNull(here::get).distinct(); val own = Names.ofIcon(n)
            IconChoice(mine.singleOrNull() ?: own ?: pkgs.firstOrNull()?.let(Names::guess) ?: n, mine + listOfNotNull(own, n)) { pack.drawable(n)?.let(::bitmap) }
        }
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        val grid = icons ?: return false
        val field = SearchView(supportActionBar?.themedContext ?: this).apply {
            queryHint = str(R.string.search_icons); maxWidth = Int.MAX_VALUE
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or privateKeyboard(this@PickerActivity.app.prefs)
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
    private fun finishIcon(b: Bitmap) {
        val s = minOf(192f / maxOf(b.width, b.height), 1f)
        val small = Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true)
        val o = ByteArrayOutputStream(); small.compress(Bitmap.CompressFormat.PNG, 100, o)
        setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_ICON, o.toByteArray())); finish()
    }

    companion object {
        const val EXTRA_MODE = "mode"; const val TARGET = "target"; const val ICON = "icon"
        /** What the choice is for, and what is set now. */
        const val EXTRA_TITLE = "title"; const val EXTRA_NOW = "now"
        fun target(c: Context, title: String, now: String?) = Intent(c, PickerActivity::class.java).putExtra(EXTRA_MODE, TARGET).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_NOW, now.orEmpty())
        private val PARTS = listOf(R.string.search, R.string.page_home, R.string.actions_phone)
        private fun part(a: Action) = when (a) {
            Action.APP_DRAWER, Action.APP_SEARCH, Action.WEB_SEARCH, Action.VOICE_SEARCH, Action.ASSISTANT -> 0
            Action.EXPAND_NOTIFICATIONS, Action.EXPAND_QUICK_SETTINGS, Action.LOCK_SCREEN, Action.RECENT_APPS, Action.PREVIOUS_APP, Action.POWER_MENU, Action.SCREENSHOT -> 2
            else -> 1
        }
        private fun sign(a: Action) = when (a) {
            Action.APP_DRAWER -> R.drawable.ic_page_drawer; Action.APP_SEARCH -> R.drawable.ic_search; Action.WEB_SEARCH -> R.drawable.ic_globe
            Action.VOICE_SEARCH -> R.drawable.ic_mic; Action.ASSISTANT -> R.drawable.ic_assistant
            Action.EXPAND_NOTIFICATIONS -> R.drawable.ic_bell; Action.EXPAND_QUICK_SETTINGS -> R.drawable.ic_sliders; Action.LOCK_SCREEN -> R.drawable.ic_lock
            Action.RECENT_APPS -> R.drawable.ic_recents; Action.PREVIOUS_APP -> R.drawable.ic_back; Action.POWER_MENU -> R.drawable.ic_power; Action.SCREENSHOT -> R.drawable.ic_screenshot
            Action.SHOW_PREVIEWS -> R.drawable.ic_pages; Action.DEFAULT_PAGE -> R.drawable.ic_page_home; Action.NEXT_PAGE -> R.drawable.ic_chevron; Action.PREVIOUS_PAGE -> R.drawable.ic_left
            Action.GO_TO_PAGE -> R.drawable.ic_hash; Action.FEED -> R.drawable.ic_page_cards; Action.TOGGLE_DOCK -> R.drawable.ic_page_dock; Action.TOGGLE_STATUS_BAR -> R.drawable.ic_topbar
            Action.TOGGLE_NIGHT_MODE -> R.drawable.ic_page_night; Action.TOGGLE_LOCK -> R.drawable.ic_unlock; Action.WIDGETS -> R.drawable.ic_widgets; Action.WALLPAPER -> R.drawable.ic_wallpaper
            Action.SETTINGS -> R.drawable.ic_settings; Action.RESTART -> R.drawable.ic_restart
        }
        const val RESULT_TARGET = "target"; const val RESULT_ICON = "icon"

        fun describe(c: Context, t: Launchable?): String = when (t) {
            null -> c.str(R.string.none)
            is Launchable.Do -> if (t.action == Action.GO_TO_PAGE && t.arg > 0) c.str(R.string.action_go_to_page_n, t.arg) else c.str(t.action.label)
            is Launchable.App -> App.of(c).apps.find(t)?.label ?: c.str(R.string.not_installed_suffix, App.of(c).store.nameOf(t.component.packageName))
            is Launchable.Shortcut -> t.label
            is Launchable.Launch -> t.label.ifEmpty { c.str(R.string.shortcut) }
        }
    }
}
