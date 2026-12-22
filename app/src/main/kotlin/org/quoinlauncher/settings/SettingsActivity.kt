package org.quoinlauncher.settings

import android.Manifest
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
import org.quoinlauncher.App
import org.quoinlauncher.R
import org.quoinlauncher.backup.QuoinBackup
import org.quoinlauncher.icons.IconPack
import org.quoinlauncher.model.*
import org.quoinlauncher.service.ActionService
import org.quoinlauncher.service.BadgeService
import org.quoinlauncher.ui.Actions
import java.io.IOException
import java.time.LocalDate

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
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fitSystemBars(findViewById(android.R.id.content))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (state == null) supportFragmentManager.beginTransaction().replace(android.R.id.content, Page()).commit()
        supportFragmentManager.addOnBackStackChangedListener { retitle() }
    }

    override fun onResume() { super.onResume(); retitle() }
    override fun onStop() { App.of(this).changed(); super.onStop() }

    private fun retitle() {
        val s = supportFragmentManager.findFragmentById(android.R.id.content)?.arguments?.getString("page")
        title = Page.TITLES[s] ?: getString(R.string.settings_name)
    }

    override fun onOptionsItemSelected(i: MenuItem): Boolean {
        if (i.itemId == android.R.id.home) { onBackPressedDispatcher.onBackPressed(); return true }
        return super.onOptionsItemSelected(i)
    }
}

/** One settings screen. Keys and defaults come from [P], so a screen only has to say how each setting is presented. */
class Page : PreferenceFragmentCompat() {
    private val app get() = App.of(requireContext())
    private val p get() = app.prefs
    private lateinit var target: PreferenceGroup

    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) try {
            requireContext().contentResolver.openOutputStream(uri, "wt")!!.use { QuoinBackup.write(app.store.snapshot(p), it) }
            toast("Backup saved")
        } catch (e: IOException) { toast("Could not save: ${e.message}") }
    }
    private val contacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) { p[P.searchContacts] = false; reload() } }
    private var pendingGesture: Gesture? = null
    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val g = pendingGesture
        if (r.resultCode == android.app.Activity.RESULT_OK && g != null) { p[P.gestures.getValue(g)] = r.data?.getStringExtra(PickerActivity.RESULT_TARGET).orEmpty(); reload() }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("gesture", pendingGesture?.name) }

    override fun onCreatePreferences(state: Bundle?, root: String?) {
        pendingGesture = state?.getString("gesture")?.let(Gesture::valueOf)
        preferenceManager.sharedPreferencesName = Prefs.FILE
        reload()
    }

    private fun toast(s: String) = Toast.makeText(requireContext(), s, Toast.LENGTH_LONG).show()

    private fun reload() {
        val screen = preferenceManager.createPreferenceScreen(requireContext())
        preferenceScreen = screen
        target = screen
        when (arguments?.getString("page")) {
            null -> menu()
            "home" -> home(); "dock" -> dock(); "drawer" -> drawer(); "folders" -> folders(); "look" -> look(); "night" -> night()
            "gestures" -> gestures(); "search" -> search(); "badges" -> badges(); "backup" -> backup(); "about" -> about()
        }
    }

    // ---- Building blocks ------------------------------------------------------------------------------------------

    private fun <T : Preference> T.add(name: String, about: String? = null, setup: T.() -> Unit = {}): T {
        title = name; summary = about ?: summary; isIconSpaceReserved = false; isSingleLineTitle = false
        setup(); target.addPreference(this); return this
    }

    private fun section(name: String, body: () -> Unit) {
        val before = target
        val c = PreferenceCategory(requireContext()).add(name)
        target = c; body(); target = before
    }

    private fun link(name: String, about: String? = null, f: () -> Unit) = Preference(requireContext()).add(name, about) { setOnPreferenceClickListener { f(); true } }
    private fun switch(x: Pref<Boolean>, name: String, about: String? = null, f: ((Boolean) -> Unit)? = null) =
        SwitchPreferenceCompat(requireContext()).add(name, about) { key = x.key; setDefaultValue(x.default); if (f != null) setOnPreferenceChangeListener { _, v -> f(v as Boolean); true } }

    private fun slider(x: Pref<Int>, name: String, lo: Int, hi: Int, unit: String = "", step: Int = 1) = SeekBarPreference(requireContext()).add(name) {
        key = x.key; setDefaultValue(x.default); min = lo; max = hi; seekBarIncrement = step; showSeekBarValue = true; updatesContinuously = true
        summary = if (unit.isEmpty()) null else unit
    }

    private fun choice(x: Pref<String>, name: String, options: Map<String, String>, f: (() -> Unit)? = null) = ListPreference(requireContext()).add(name) {
        key = x.key; setDefaultValue(x.default); dialogTitle = name
        entryValues = options.keys.toTypedArray(); entries = options.values.toTypedArray(); summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        if (f != null) setOnPreferenceChangeListener { _, _ -> view?.post { f() }; true }
    }

    private fun names(l: List<String>) = l.associateWith { it.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase) }

    private fun many(x: Pref<Set<String>>, name: String, options: Map<String, String>) = MultiSelectListPreference(requireContext()).add(name) {
        key = x.key; setDefaultValue(x.default); dialogTitle = name; entryValues = options.keys.toTypedArray(); entries = options.values.toTypedArray()
        summaryProvider = Preference.SummaryProvider<MultiSelectListPreference> { m -> options.filterKeys { it in m.values }.values.joinToString().ifEmpty { "None" } }
    }

    private fun color(x: Pref<Int>, name: String) = Preference(requireContext()).add(name, "#%08X".format(p[x])) {
        icon = Pickers.swatch(requireContext(), p[x]); isIconSpaceReserved = true
        setOnPreferenceClickListener { Pickers.color(requireContext(), name, p[x]) { c -> p[x] = c; summary = "#%08X".format(c); icon = Pickers.swatch(requireContext(), c) }; true }
    }

    private fun page(id: String, about: String) = link(TITLES.getValue(id), about) { go(id) }
    private fun go(id: String) = parentFragmentManager.beginTransaction().replace(android.R.id.content, Page().apply { arguments = Bundle().apply { putString("page", id) } }).addToBackStack(id).commit()

    private fun cell(title: String, c: P.Cell) = section(title) {
        slider(c.iconScale, "Icon size", 40, 220, "percent", 5)
        switch(c.label, "Show labels"); slider(c.labelSize, "Label size", 8, 24, "sp"); color(c.labelColor, "Label colour")
        switch(c.labelShadow, "Label shadow"); switch(c.singleLine, "Keep labels on one line")
        choice(c.labelFont, "Label font", mapOf("sans-serif-condensed" to "Condensed", "sans-serif" to "Normal", "sans-serif-light" to "Light", "sans-serif-medium" to "Medium", "sans-serif-black" to "Black", "serif" to "Serif", "monospace" to "Monospace", "casual" to "Casual"))
    }

    // ---- Screens --------------------------------------------------------------------------------------------------

    private fun menu() {
        val home = requireContext().packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        if (home != requireContext().packageName) link("Set as default home app", "Quoin is not your home app yet") { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        page("home", "Grid, icons, scrolling, search bar"); page("dock", "Icons, pages, background"); page("drawer", "Layout, tabs, folders, hidden apps")
        page("folders", "Preview, window, layout"); page("look", "Icon packs, shapes, bars, animation"); page("night", "Schedule and what turns dark")
        page("gestures", "Swipes, pinches, taps and buttons"); page("search", "Web, contacts, sums"); page("badges", "Notification counts on icons")
        page("backup", "Save, restore, import from Nova"); page("about", "Licence and automation")
    }

    private fun home() {
        section("Grid") {
            slider(P.desktopRows, "Rows", 2, 16); slider(P.desktopCols, "Columns", 2, 12)
            switch(P.subgrid, "Half-cell positioning", "Place icons and widgets between grid cells")
            slider(P.desktopPadW, "Side padding", 0, 48, "dp"); slider(P.desktopPadH, "Top and bottom padding", 0, 48, "dp")
            switch(P.overlapWidgets, "Let widgets overlap"); switch(P.desktopLock, "Lock desktop", "Prevent changes to the layout")
            switch(P.autoAddApps, "Add new apps to the home screen")
        }
        cell("Icons and labels", P.desktopCell)
        section("Search bar") {
            choice(P.searchBar, "Placement", mapOf("WIDGET" to "Only as a widget", "DOCK_ABOVE" to "Above dock", "DOCK_BELOW" to "Below dock", "NONE" to "None"))
            color(P.searchBarColor, "Colour"); slider(P.searchBarRadius, "Corner radius", 0, 28, "dp")
        }
        section("Scrolling") {
            choice(P.scrollEffect, "Scroll effect", names(Effects.names)); switch(P.infiniteScroll, "Infinite scroll")
            choice(P.wallpaperScroll, "Wallpaper scrolling", mapOf("ON" to "On", "OFF" to "Off", "REVERSE" to "Reverse"))
            choice(P.indicator, "Page indicator", mapOf("DOTS" to "Dots", "LINE" to "Line", "NONE" to "None")); color(P.indicatorColor, "Indicator colour")
        }
    }

    private fun dock() {
        switch(P.dockEnabled, "Show dock"); slider(P.dockCols, "Icons per page", 2, 12); slider(P.dockPages, "Pages", 1, 5); switch(P.dockInfinite, "Infinite scroll")
        switch(P.dockSwipeDrawer, "Home gestures work on the dock", "Lets a swipe up from the dock open the app drawer")
        section("Background") { color(P.dockColor, "Colour"); slider(P.dockRadius, "Corner radius", 0, 48, "dp"); slider(P.dockPadW, "Side padding", 0, 48, "dp"); slider(P.dockPadH, "Vertical padding", 0, 32, "dp") }
        cell("Icons and labels", P.dockCell)
    }

    private fun drawer() {
        section("Apps") {
            link("Tabs and folders", "Create groups and choose their apps") { startActivity(Intent(requireContext(), GroupsActivity::class.java)) }
            link("Hidden apps", "${app.store.hidden.size} hidden") {
                Pickers.apps(requireContext(), "Hide apps", app.store.hidden) { chosen -> app.apps.all.forEach { app.store.setHidden(it.key, it.key in chosen) }; reload() }
            }
            switch(P.drawerTabs, "Show tabs"); choice(P.drawerTabPosition, "Tab position", mapOf("TOP" to "Top", "BOTTOM" to "Bottom"))
            switch(P.drawerFrequent, "Row of frequently used apps"); switch(P.drawerFoldersFirst, "Folders before apps")
            choice(P.drawerSort, "Order", mapOf("NAME" to "Name", "USAGE" to "Most used", "INSTALL" to "Newest first"))
        }
        section("Layout") {
            choice(P.drawerStyle, "Style", mapOf("VERTICAL" to "Vertical grid", "HORIZONTAL" to "Horizontal pages", "LIST" to "List"))
            slider(P.drawerCols, "Columns", 2, 12); slider(P.drawerRows, "Rows (horizontal pages)", 2, 14)
            slider(P.drawerColsLand, "Columns in landscape", 2, 16); slider(P.drawerRowsLand, "Rows in landscape", 1, 10)
            slider(P.drawerPadW, "Side padding", 0, 48, "dp"); color(P.drawerColor, "Background"); switch(P.drawerCards, "Card background"); color(P.drawerCardColor, "Card colour")
        }
        section("Search and scrolling") {
            choice(P.drawerSearch, "Search bar", mapOf("TOP" to "Top", "BOTTOM" to "Bottom", "NONE" to "None")); switch(P.drawerPersistentSearch, "Open keyboard straight away")
            switch(P.drawerFastScroll, "Fast scrollbar"); choice(P.drawerEffect, "Scroll effect", names(Effects.names)); switch(P.drawerInfinite, "Infinite scroll")
            choice(P.drawerAnimation, "Opening animation", mapOf("SLIDE" to "Slide", "FADE" to "Fade", "ZOOM" to "Zoom", "CIRCLE" to "Circle", "NONE" to "None"))
            switch(P.drawerKeepPosition, "Remember position"); switch(P.drawerCloseOnLaunch, "Close after opening an app")
        }
        cell("Icons and labels", P.drawerCell)
    }

    private fun folders() {
        section("Icon") {
            choice(P.folderPreview, "Preview", mapOf("GRID" to "Grid", "GRID_9" to "Small grid", "STACK" to "Stack", "FAN" to "Fan", "LINE" to "Line", "RADIAL_5" to "Ring", "RADIAL_9" to "Large ring", "FIRST" to "First app", "NONE" to "Nothing"))
            choice(P.folderIconShape, "Background shape", mapOf("NONE" to "None") + names(Shapes.names)); color(P.folderIconColor, "Background colour")
        }
        section("Window") {
            choice(P.folderStyle, "Style", mapOf("WINDOW" to "Window", "IMMERSIVE" to "Full screen")); color(P.folderBackground, "Background"); slider(P.folderRadius, "Corner radius", 0, 48, "dp")
            switch(P.folderTitle, "Show name"); slider(P.folderCols, "Columns", 2, 9); slider(P.folderRows, "Rows", 1, 9)
            choice(P.folderScroll, "Scrolling", mapOf("VERTICAL" to "Vertical", "HORIZONTAL" to "Horizontal pages"))
            choice(P.folderAnimation, "Opening animation", mapOf("ZOOM" to "Zoom", "CIRCLE" to "Circle", "FADE" to "Fade", "NONE" to "None"))
        }
        cell("Icons and labels", P.folderCell)
    }

    private fun look() {
        section("Icons") {
            choice(P.iconPack, "Icon pack", mapOf("" to "None") + IconPack.installed(requireContext())); switch(P.maskUnthemed, "Style icons the pack does not cover")
            choice(P.iconShape, "Icon shape", names(Shapes.names)); switch(P.reshapeLegacy, "Reshape older icons"); switch(P.normalizeIcons, "Even out icon sizes")
            if (android.os.Build.VERSION.SDK_INT >= 33) switch(P.monochrome, "Themed icons", "Single-colour icons, where an app provides one")
        }
        section("Screen") {
            switch(P.hideStatusBar, "Hide notification bar"); choice(P.statusDarkIcons, "Dark notification bar icons", mapOf("AUTO" to "Automatic", "ON" to "On", "OFF" to "Off")); switch(P.hideNavBar, "Hide navigation bar")
            choice(P.orientation, "Orientation", mapOf("NOSENSOR" to "Device default", "SENSOR" to "Auto-rotate", "PORTRAIT" to "Portrait", "LANDSCAPE" to "Landscape"))
        }
        section("Animation") {
            slider(P.scrollSpeed, "Scroll speed", 0, 300, "percent; 0 is instant", 10); slider(P.animSpeed, "Animation speed", 0, 300, "percent; 0 is instant", 10)
            choice(P.appAnimation, "App opening animation", mapOf("SYSTEM" to "System", "REVEAL" to "Reveal", "SCALE" to "Scale", "SLIDE_UP" to "Slide up", "FADE" to "Fade", "NONE" to "None"))
        }
        section("Long-press menu") {
            many(P.popupItems, "Entries", mapOf("SHORTCUTS" to "App shortcuts", "EDIT" to "Edit", "REMOVE" to "Remove", "INFO" to "App info", "UNINSTALL" to "Uninstall"))
            color(P.popupColor, "Background"); slider(P.popupRadius, "Corner radius", 0, 32, "dp")
        }
    }

    private fun night() {
        choice(P.nightMode, "Night mode", mapOf("OFF" to "Off", "ALWAYS" to "Always on", "SYSTEM" to "Follow system", "TIME" to "On a schedule"))
        fun time(x: Pref<Int>, name: String) = link(name, "%02d:%02d".format(p[x] / 60, p[x] % 60)) {
            android.app.TimePickerDialog(requireContext(), { _, h, m -> p[x] = h * 60 + m; reload() }, p[x] / 60, p[x] % 60, true).show()
        }
        time(P.nightStart, "Starts"); time(P.nightEnd, "Ends"); color(P.nightColor, "Background colour")
        many(P.nightTargets, "Applies to", mapOf("SEARCH_BAR" to "Search bar", "DRAWER" to "App drawer", "FOLDER" to "Folders", "SEARCH" to "Search", "POPUP" to "Menus"))
    }

    private fun gestures() {
        if (ActionService.instance == null) link("Turn on gesture actions", "Needed only to lock the screen, open recent apps, take a screenshot or open the power menu") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        fun row(g: Gesture) = link(g.label, PickerActivity.describe(requireContext(), Launchable.parse(p[P.gestures.getValue(g)]))) {
            pendingGesture = g; pick.launch(Intent(requireContext(), PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.TARGET))
        }
        section("Buttons") { row(Gesture.HOME); switch(P.homeOnlyOnDefault, "Home action only on the default page"); row(Gesture.LONG_MENU) }
        section("Gestures") { Gesture.entries.filter { it != Gesture.HOME && it != Gesture.LONG_MENU }.forEach(::row) }
    }

    private fun search() {
        choice(P.searchProvider, "Web search", Actions.PROVIDERS.mapValues { it.value.first } + ("CUSTOM" to "Custom address"))
        EditTextPreference(requireContext()).add("Custom address") { key = P.searchProviderUrl.key; setDefaultValue(P.searchProviderUrl.default); summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, v -> (v.toString().startsWith("https://") && "%s" in v.toString()).also { if (!it) toast("Use an https:// address containing %s") } } }
        switch(P.searchContacts, "Include contacts", "Looked up on this device only") { if (it) contacts.launch(Manifest.permission.READ_CONTACTS) }
        switch(P.searchShortcuts, "Include app shortcuts"); switch(P.searchCalculator, "Work out sums")
        choice(P.searchTab, "Before typing, show", mapOf("FREQUENT" to "Frequent apps", "RECENT" to "Recent apps", "NEW" to "New apps", "NONE" to "Nothing"))
    }

    private fun badges() {
        if (!BadgeService.enabled(requireContext())) link("Allow notification access", "Needed to count notifications") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        choice(P.badgeStyle, "Style", mapOf("OFF" to "Off", "COUNT" to "Number", "DOT" to "Dot", "DYNAMIC" to "Notification icon"))
        choice(P.badgePosition, "Position", mapOf("TOP_RIGHT" to "Top right", "TOP_LEFT" to "Top left", "BOTTOM_RIGHT" to "Bottom right", "BOTTOM_LEFT" to "Bottom left"))
        slider(P.badgeSize, "Size", 50, 200, "percent", 10); switch(P.badgeAutoColor, "Match the app icon"); color(P.badgeColor, "Colour"); switch(P.badgeOngoing, "Count ongoing notifications")
    }

    private fun backup() {
        link("Back up", "Save layout, drawer, icons and settings to a file") { save.launch("quoin-${LocalDate.now()}.quoinbackup") }
        link("Restore or import", "Quoin backups, Nova .novabackup files, or Nova's settings and layout files") { startActivity(Intent(requireContext(), ImportActivity::class.java)) }
        if (ImportActivity.canUndo(requireContext())) link("Undo last import", "Bring back the setup you had before it") { startActivity(Intent(requireContext(), ImportActivity::class.java).putExtra(ImportActivity.EXTRA_UNDO, true)) }
        val left = p[P.unmapped]
        if (left.isNotEmpty()) link("Nova settings not carried over", "${left.lines().size} from your last import") { AlertDialog.Builder(requireContext()).setTitle("Not carried over").setMessage(left).setPositiveButton(android.R.string.ok, null).show() }
        link("Reset settings", "Keeps your home screen and drawer groups") {
            AlertDialog.Builder(requireContext()).setMessage("Reset every setting to its default? Back up first if you may want them again.")
                .setPositiveButton("Reset") { _, _ -> val keep = p.snapshot().filterKeys { it in Store.LAYOUT_KEYS }; p.putAll(keep + (P.onboarded.key to true), clearFirst = true); toast("Settings reset") }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    private fun about() {
        link("Quoin Launcher ${requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName}", "Free software under the GNU GPL v3. No ads, no tracking, no internet permission. Not affiliated with Nova Launcher.") {}
        switch(P.automation, "Allow automation apps", "Lets apps such as Tasker run launcher actions with org.quoinlauncher.ACTION")
        link("Restart launcher") { app.icons.forgetAll(); app.apps.reload(); app.changed(); toast("Restarted") }
    }

    companion object {
        val TITLES = mapOf(
            "home" to "Home screen", "dock" to "Dock", "drawer" to "App drawer", "folders" to "Folders", "look" to "Look and feel", "night" to "Night mode",
            "gestures" to "Gestures and inputs", "search" to "Search", "badges" to "Notification badges", "backup" to "Backup and import", "about" to "About and advanced",
        )
    }
}
