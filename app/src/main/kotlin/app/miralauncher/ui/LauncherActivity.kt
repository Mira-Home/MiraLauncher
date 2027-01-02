package app.miralauncher.ui

import android.annotation.SuppressLint
import app.miralauncher.LongScreenshots
import android.app.WallpaperManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs
import kotlin.math.hypot
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.Report
import app.miralauncher.apps.AppEntry
import app.miralauncher.apps.SmartFolders
import app.miralauncher.icons.Icons
import app.miralauncher.icons.OwnIcon
import app.miralauncher.icons.Sway
import app.miralauncher.model.*
import app.miralauncher.service.BadgeService
import app.miralauncher.service.Updated
import app.miralauncher.service.Clock
import app.miralauncher.service.Tongue
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.Mine
import app.miralauncher.settings.Paper
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.SetupActivity
import app.miralauncher.count
import app.miralauncher.alive.MovingPaper
import app.miralauncher.alive.Film
import app.miralauncher.alive.LiveView
import app.miralauncher.alive.Scenery
import app.miralauncher.settings.Alive
import app.miralauncher.str
import app.miralauncher.weather.WeatherFrom

class LauncherActivity : AppCompatActivity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    val app by lazy { App.of(this) }
    val actions by lazy { Actions(this) }
    val widgets by lazy { Widgets(this) }
    lateinit var look: Look; private set
    lateinit var root: DragRoot; private set
    lateinit var workspace: PagedView; private set
    private lateinit var home: GestureLayer
    private lateinit var column: LinearLayout
    private lateinit var dock: PagedView
    /** What stands at one side while a phone is on its side: the dock, and a search bar beside it. */
    private var strip: LinearLayout? = null
    /** A phone on its side has room beside the page rather than below it. */
    private val aside get() = resources.configuration.run { screenWidthDp > screenHeightDp && smallestScreenWidthDp < 600 }
    /** Where the dock is, the way the phone is held now. */
    private val dockAt get() = if (!aside) DockSide.BOTTOM else DockSide.entries.firstOrNull { it.name == app.prefs[P.dockSide] } ?: DockSide.RIGHT
    private lateinit var indicator: PageIndicator
    private lateinit var drawer: AppDrawer
    /** Open folders, innermost last. */
    private val folders = ArrayList<FolderWindow>()
    private val folder get() = folders.lastOrNull()
    private var popup: PopupMenu? = null
    var search: SearchOverlay? = null; private set
    private var previews: Previews? = null
    private var editor: HomeEditor? = null
    private var widgetPanel: WidgetPanel? = null
    private var resize: ResizeFrame? = null
    private var feed: FeedPage? = null
    /** What the bars and a camera take from each side. */
    var insets = Rect(); private set
    /** A phone that is on its side for a while, rather than always. */
    val sideways get() = resources.configuration.run { screenWidthDp > screenHeightDp && smallestScreenWidthDp < 600 } && app.prefs[P.orientation] != "LANDSCAPE"
    private var dirty = false
    private var inFront = false
    private var madeAt = 0L
    /** All icons on the screen, for their badges and moving pictures. */
    private val iconViews = LinkedHashMap<IconView, Item>()
    private val heard: () -> Unit = { runOnUiThread { bindBadges() } }
    private val added: (AppEntry) -> Unit = ::newApp
    /** Something was changed on another screen, such as in settings: get ready behind it, so that coming home takes no time. */
    private val onEdit: () -> Unit = { if (!inFront) { edited = true; soon() } }
    private fun soon() { dirty = true; root.removeCallbacks(behind); root.postDelayed(behind, 500) }
    /** What is out of date was changed by the user, and not just an app that was updated. */
    private var edited = false
    /** Coming home must not wait for an app that was updated a moment ago: first the home screen as it was, then as it is. */
    private val catchUp: Runnable = Runnable { if (dirty && inFront && !isDestroyed) { if (root.touched) root.postDelayed(this.catchUp, 200) else refresh() } }
    private val behind: Runnable = Runnable {
        if (!dirty || inFront || isDestroyed || lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@Runnable
        // Another feed app is connected to only when the home screen is there to show it.
        if (!app.icons.ready) root.postDelayed(this.behind, 200) else if (app.prefs[P.feed] == feedApp) rebuild()
    }
    /** The drawer comes last: once its icons are drawn, and when there is nothing else to do. */
    private val prepare: Runnable = Runnable {
        if (isDestroyed) return@Runnable
        if (!app.icons.ready) root.postDelayed(this.prepare, 100) else android.os.Looper.myQueue().addIdleHandler { if (!isDestroyed) drawer.prepare(); false }
    }
    private val onAppChanged: () -> Unit = { if (inFront && !root.touched) refresh() else { dirty = true; if (!inFront) soon() } } // apps are often updated while another is in use

    /**
     * The languages that Mira has now, if this screen has others. If Mira's language is changed just as it starts, or while it is not running,
     * Android leaves the home screen with the old one: it knew that from before, and only tells the rest of Mira. That can happen since Android 13.
     */
    private fun languages(c: android.content.Context) = if (android.os.Build.VERSION.SDK_INT < 33) null else (Tongue.instead ?: (c.applicationContext as? App)?.languages)?.takeIf { it.isNotEmpty() && it != c.resources.configuration.locales.toLanguageTags() }
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        languages(base)?.let { l -> applyOverrideConfiguration(android.content.res.Configuration().apply { setLocales(android.os.LocaleList.forLanguageTags(l)) }) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val made = android.os.SystemClock.uptimeMillis(); madeAt = made; if (started) window.decorView.post { Report.took("Making the home screen anew", made) }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        look = Look(this, app.prefs)
        root = DragRoot(); root.clipChildren = false; root.viewTreeObserver.addOnPreDrawListener { upToDate(); true }
        home = GestureLayer(this)
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        home.addView(column)
        root.addView(home)
        drawer = AppDrawer(this)
        root.addView(drawer)
        setContentView(root)

        home.isAssigned = { app.prefs[P.gestures.getValue(it)].isNotEmpty() || it == Gesture.SWIPE_UP && dockWaits || it == Gesture.SWIPE_DOWN && dockOut }
        home.onGesture = { if (it == Gesture.SWIPE_UP && dockWaits) showDock(true) else if (it == Gesture.SWIPE_DOWN && dockOut) showDock(false) else gesture(it) }
        home.atEdge = { forward -> !workspace.infinite && if (forward) workspace.page == workspace.childCount - 1 else workspace.page == 0 && feed == null }
        home.onLongPress = ::homeMenu
        // Live wallpapers with buttons, such as those made with KLWP, learn of a tap only from the launcher.
        home.onTap = { e -> root.windowToken?.let { WallpaperManager.getInstance(this).sendWallpaperCommand(it, WallpaperManager.COMMAND_TAP, e.rawX.toInt(), e.rawY.toInt(), 0, null) } }
        home.follower = object : GestureLayer.Follower {
            override fun begin(): Boolean {
                if (dockWaits || !drawer.follows || Launchable.parse(app.prefs[P.gestures.getValue(Gesture.SWIPE_UP)]) != Launchable.Do(Action.APP_DRAWER)) return false
                closeFolders(); closePopup(); inset(drawer); drawer.beginFollow()
                return true
            }
            override fun move(up: Float) = drawer.follow(up)
            override fun end(upSpeed: Float, cancelled: Boolean) = drawer.settle(upSpeed, cancelled)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, i ->
            // The bars are only gone for a moment.
            if (shot.busy) return@setOnApplyWindowInsetsListener i
            val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = i.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = b.bottom + raisedButtons(i)
            insets = Rect(b.left, b.top, b.right, bottom)
            home.setPadding(b.left, b.top, b.right, bottom); dockBackground()
            shade()
            (listOfNotNull(drawer, search, previews, widgetPanel, editor) + folders).forEach { inset(it, ime.bottom) }
            i
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { if (wayBack == null || layers() > layersThen) closeTop() else wayBack!!.performClick() } })
        app.listeners += onAppChanged; app.editListeners += onEdit; app.backdrop.follow(root)
        Wall.tells(this); if (android.os.Build.VERSION.SDK_INT >= 27) WallpaperManager.getInstance(this).addOnColorsChangedListener(onWallpaper!!, android.os.Handler(mainLooper))
        app.apps.onInstalled = added
        BadgeService.onChange = heard
        rebuild()
        workspace.jumpTo(app.prefs[P.defaultPage])
        if (!app.prefs[P.onboarded]) firstRun() else if (state == null) intent.getStringExtra(EXTRA_PREVIEW)?.let { page -> root.post { preview(page, intent.getIntExtra(EXTRA_AT, 0)) } }
    }

    /**
     * The home screen is what everything else lies on, so nothing may close it. Without one, Android 12 and 13 lose track of what is on top
     * once the settings close too, and crash Mira when the next screen opens.
     */
    override fun finish() {}

    private fun shade() {
        val p = app.prefs
        home.background = if (p[P.statusBarClear] && p[P.navBarClear] && !p[P.edgeShadow]) null
            else HomeShade(insets, !p[P.statusBarClear], !p[P.navBarClear], if (p[P.edgeShadow]) dp(120) else 0)
    }

    private fun inset(v: View, ime: Int = 0) = v.setPadding(insets.left, insets.top, insets.right, maxOf(insets.bottom, ime))

    override fun onStart() {
        val began = android.os.SystemClock.uptimeMillis()
        super.onStart(); MovingPaper.behind(this, true); widgets.start(); if (WeatherFrom.chosen(this) == WeatherFrom.WIDGET) app.weatherWidget.look(this); feed?.onStart()
        // Only Android itself can send any of these.
        registerReceiver(time, android.content.IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED) })
        app.icons.movers += onMoved; app.icons.tick(); root.removeCallbacks(second); second.run(); if (app.icons.late.isNotEmpty()) { onMoved(app.icons.late); app.icons.late.clear() }
        seenFirst = android.view.ViewTreeObserver.OnPreDrawListener {
            notSeen()
            // It is there once it is drawn, which takes longest after a while away.
            if (android.os.Build.VERSION.SDK_INT >= 29 && root.isHardwareAccelerated) root.viewTreeObserver.registerFrameCommitCallback { root.post { Report.cameHome(began) } } else Report.cameHome(began)
            true
        }.also(root.viewTreeObserver::addOnPreDrawListener)
    }
    /** Waits for the first frame after coming home. The screen may go off before there is one. */
    private var seenFirst: android.view.ViewTreeObserver.OnPreDrawListener? = null
    private fun notSeen() { seenFirst?.let(root.viewTreeObserver::removeOnPreDrawListener); seenFirst = null }

    /** The width, height and density that everything was last laid out for. */
    private var builtFor = Triple(0, 0, 0)
    private fun sizes() = resources.configuration.run { Triple(screenWidthDp, screenHeightDp, densityDpi) }
    private val resized = Runnable { if (!isDestroyed && sizes() != builtFor) {
        // A photo is not chosen anew just because the phone was turned.
        val paper = Paper.trying.takeIf { stage is PaperView && wayBox?.visibility == View.VISIBLE }; endPreview(); relay()
        if (paper != null) { Paper.trying = paper; preview(PAPER, lookedFrom) }
    } }
    /** How far down the settings were scrolled when the look at a wallpaper began. */
    private var lookedFrom = 0

    /** Lays everything out for another size. A folder, the drawer or a search that is open stays open. */
    private fun relay() {
        ground = emptyList()
        val again = folders.map { it.again }.takeIf { f -> f.all { it != null } }.orEmpty()
        val drawn = drawer.isOpen; val text = search?.field?.text?.toString(); val fromFolder = again.isNotEmpty()
        closePopup(); closeResize(); closePreviews(); closeEditor(); closeWidgets(); showDock(false); feed?.shut(); closeSearch(slowly = false)
        rebuild()
        if (drawn) fadeHome(false)
        if (text != null) openSearch(text)
        if (fromFolder) root.post { if (!isDestroyed && folders.isEmpty()) again.forEach { it!!(null) } }
    }

    /** Coming from an app on its side, the screen may turn twice before it rests. Only where it ends up counts, which often is where it was. */
    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        root.removeCallbacks(resized); root.postDelayed(resized, 120)
    }

    private val bends get() = look.glass || splitting && (0 until root.childCount).any { root.getChildAt(it) is FolderWindow } || Dress.glassy(app.prefs[P.widgetStyle]) || app.store.items.any { Dress.glassy(it.look) } || app.prefs[P.iconStyle] in setOf("LIQUID", "GLASS", "GLASS_COLOR") || app.prefs[P.iconStyle] == Icons.STUDIO && app.prefs[P.studioGlass]
    /** Glass needs to know the wallpaper that is behind it. */
    internal fun bend() { if (splitting) Paper.look(this) {}; app.backdrop.refresh(bends) { if (inFront) shot.take() } }
    /** Takes a picture of the wallpaper where there is no other way to know it. */
    private val shot = WallpaperShot(this)
    /** Whether nothing but the home screen is there to be seen, and nobody is touching it. */
    internal val alone get() = inFront && hasWindowFocus() && layers() == 0 && wayBack == null && held == null && !root.touched && !dirty && root.height > 0 && app.backdrop.back == 0f && !root.isLayoutRequested
    internal val wallpaperMoves get() = movedTo(0f) != null
    internal fun scrollWallpaper() = scrollWallpaper(workspace.position)
    /** Everything that is written on a see-through colour may have to change along with the wallpaper. */
    internal fun wallpaperIs(now: android.app.WallpaperColors?) {
        val before = look.inks(this); Wall.are(now); if (inFront) applyBars(); bend()
        if (app.prefs[P.iconStyle] == Icons.STUDIO && app.prefs[P.studioTile] == "NONE") app.icons.refresh() // They are as light or dark as it takes to be seen on it.
        if (look.inks(this) != before) onAppChanged()
    }
    private val onWallpaper = if (android.os.Build.VERSION.SDK_INT < 27) null else WallpaperManager.OnColorsChangedListener { now, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) wallpaperIs(now) }
    /** Once a minute, and only while the home screen is there to be seen. */
    private val time = object : android.content.BroadcastReceiver() { override fun onReceive(c: android.content.Context, i: Intent) { app.turn(); app.icons.tick() } }
    /** The window where a name and an icon are changed, while it is open. */
    private var editing: EditCard? = null
    /** The card on top of all others. */
    var card: android.app.Dialog? = null
    /** Something has changed. The home screen is behind a card that is still open, so it follows when that has gone. */
    private fun later() { if (card?.isShowing == true) dirty = true else rebuild() }
    private val onMoved: (Set<Bitmap>) -> Unit = { which ->
        fun look(v: View) {
            if (v is IconView) v.moved(which)
            else if (v is android.widget.ImageView) { if ((v.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap in which) v.invalidate() }
            else if (v is ViewGroup) for (i in 0 until v.childCount) look(v.getChildAt(i))
        }
        look(root); editing?.show()
    }
    /** Once a second, for clocks on the screen right now that have to be drawn anew for it. Most only have a hand turned, which goes on by itself. */
    private val second: Runnable = object : Runnable {
        override fun run() {
            val all = app.icons.ticking()
            if (all.isNotEmpty()) clocksSeen(all).let { if (it.isNotEmpty()) app.icons.tick(only = it) }
            root.postDelayed(this, 1000 - System.currentTimeMillis() % 1000)
        }
    }
    /** A clock that nobody sees stands still. Whatever brings it back, such as the drawer, a folder, another page or coming home: it is right from the first frame on. */
    private fun upToDate() { app.icons.turning.look(); val all = app.icons.behind(); if (all.isNotEmpty()) clocksSeen(all).let { if (it.isNotEmpty()) app.icons.catchUp(it) } }
    /** Which of [all] are on the screen. */
    internal fun clocksSeen(all: Set<Bitmap>): Set<Bitmap> {
        val seen = HashSet<Bitmap>(); val r = Rect()
        fun look(v: View) {
            if (v.visibility != View.VISIBLE || v.alpha == 0f) return
            if (v is IconView) { val own = v.shown(all); if (own.isNotEmpty() && v.getGlobalVisibleRect(r)) seen += own }
            else if (v is android.widget.ImageView) (v.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let { if (it in all && v.getGlobalVisibleRect(r)) seen += it }
            else if (v is ViewGroup) for (i in 0 until v.childCount) look(v.getChildAt(i))
        }
        look(root); return seen
    }
    override fun onStop() { MovingPaper.behind(this, false); notSeen(); unregisterReceiver(time); root.removeCallbacks(second); app.icons.movers -= onMoved; endPreview(); endUndo(); if (app.prefs[P.dockAutoClose]) showDock(false); widgets.stop(); app.weatherWidget.leave(this); feed?.onStop(); super.onStop() }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow(); feed?.attach()
        // Android moves the wallpaper only when told, and could still have it where the screen before this one was.
        scrollWallpaper(workspace.position)
    }
    override fun onResume() {
        super.onResume()
        // Once is enough for each: starting anew is no use if that does not help.
        languages(this).let { l -> if (l != null && l != toldOf) { toldOf = l; recreate() } else if (l == null) toldOf = null }
        inFront = true; app.turn(); Themes(app).answered({ inFront }, ::hung)
        // Only one home screen hears of new apps and of badges. Another one, there for a moment, may have taken this one's place.
        app.apps.onInstalled = added
        if (BadgeService.onChange !== heard) { BadgeService.onChange = heard; BadgeService.deaf++; bindBadges() }
        BadgeService.look(this)
        val night = look.night
        // Not before coming home: a slider passes through smaller grids on its way.
        val gathered = !Themes(app).onTrial && (turnGrid() or app.store.gather(app.prefs))
        if (gathered || dirty && edited || Look(this, app.prefs).night != night) rebuild() else if (dirty) root.postDelayed(catchUp, 100)
        applyBars(); bend()
        feed?.onResume()
        // There may be a backup from which Mira is to have another icon.
        android.os.Looper.myQueue().addIdleHandler { if (!isDestroyed) OwnIcon.wear(app); false }
    }

    override fun onPause() {
        inFront = false; shot.stop()
        Clock.update(this, false)
        feed?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        // Each gives its place back to the one below.
        while (true) { val d = card?.takeIf { it.isShowing } ?: break; d.dismiss(); if (card === d) break }
        feed?.destroy()
        Wall.leaves(this); if (android.os.Build.VERSION.SDK_INT >= 27) WallpaperManager.getInstance(this).removeOnColorsChangedListener(onWallpaper!!)
        root.removeCallbacks(resized)
        app.listeners -= onAppChanged; app.editListeners -= onEdit; root.removeCallbacks(behind); root.removeCallbacks(catchUp); root.removeCallbacks(prepare)
        // The next home screen may be there already.
        if (app.apps.onInstalled === added) app.apps.onInstalled = null
        if (BadgeService.onChange === heard) BadgeService.onChange = null
        super.onDestroy()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i); shot.stop()
        i.getStringExtra(EXTRA_TARGET)?.let { actions.open(Launchable.parse(it)); return }
        i.getStringExtra(EXTRA_PREVIEW)?.let { page -> return preview(page, i.getIntExtra(EXTRA_AT, 0)) }
        if (i.action != Intent.ACTION_MAIN || i.hasExtra(Updated.EXTRA_BACK)) return
        endPreview()
        val wasFront = inFront || hasWindowFocus()
        if (closeAll()) return // Home leaves nested folders in one press; Back steps out one at a time.
        val atDefault = workspace.page == app.prefs[P.defaultPage]
        if (!atDefault) goHomePage()
        if (!app.prefs[P.dockKeepPage]) dock.jumpTo(0)
        // Pressing Home while already home is its own gesture.
        if (wasFront && (atDefault || !app.prefs[P.homeOnlyOnDefault])) gesture(Gesture.HOME)
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_MENU) { if (e.eventTime - e.downTime > 400) gesture(Gesture.LONG_MENU) else homeMenu(); return true }
        return super.onKeyUp(code, e)
    }

    private fun gesture(g: Gesture) = actions.open(Launchable.parse(app.prefs[P.gestures.getValue(g)]))

    /** How many things lie on top of the home screen. */
    private fun layers() = folders.size + listOf(popup != null, resize != null, search != null, previews != null, editor != null, widgetPanel != null, drawer.isOpen, dockOut).count { it }

    /** Closes whatever is topmost. Returns false when only the home screen is showing. */
    private fun closeTop(): Boolean {
        when {
            popup != null -> closePopup()
            resize != null -> closeResize()
            folder != null -> closeFolder()
            search != null -> closeSearch()
            previews != null -> closePreviews()
            editor != null -> closeEditor()
            widgetPanel != null -> closeWidgets()
            drawer.isOpen -> closeDrawer()
            dockOut -> showDock(false)
            else -> return feed?.close() == true
        }
        return true
    }

    /**
     * Closes everything, each thing once. Not to be done by calling [closeTop] until nothing is left: some things slide away first, and
     * nothing on the screen moves before this is done. Returns false when only the home screen was showing.
     */
    private fun closeAll(): Boolean {
        var any = false
        fun close(open: Boolean, how: () -> Unit) { if (open) { how(); any = true } }
        close(popup != null, ::closePopup); close(resize != null, ::closeResize); close(folder != null, ::closeFolders); close(search != null) { closeSearch() }
        close(previews != null, ::closePreviews); close(editor != null, ::closeEditor); close(widgetPanel != null, ::closeWidgets)
        close(drawer.isOpen, ::closeDrawer); close(dockOut) { showDock(false) }
        return feed?.shut() == true || any
    }

    // ---- Building -------------------------------------------------------------------------------------------------

    /** Landscape can have a grid of its own, with places of its own. */
    private fun turnGrid(): Boolean {
        val p = app.prefs; val wide = resources.configuration.run { screenWidthDp > screenHeightDp }
        return app.store.turn(wide && p[P.sideGrid], p).also { if (it && !Themes(app).onTrial) app.store.gather(p) }
    }

    /** After a change that was not made here, such as an app that was updated: folders that are open stay open. */
    private fun refresh() = rebuild(folders.toList())

    /** All that the home screen was built from, apart from what lies on it. */
    private var ground = emptyList<Any?>()
    private fun groundNow(): List<Any?> = app.prefs.let { p ->
        listOf(p.snapshot() - BESIDES, sizes(), resources.configuration.fontScale, resources.configuration.layoutDirection, look.sign, app.store.turned, app.store.cols(p), app.store.rows(p), dockAt, WeatherFrom.ready(this) != null)
    }
    /** What can be seen of something on a page or in the dock. For as long as this stays the same, so does its view. What is in a folder is drawn anew by itself. */
    private fun sight(i: Item): List<Any?> {
        val t = i.target; val o = app.store.owner(i)
        return listOf(i, i.type) + when (i.type) {
            ItemType.WIDGET -> widgets.sight(i)
            ItemType.SEARCH_BAR -> emptyList()
            ItemType.FOLDER -> listOf(nameOf(i).ifEmpty { contentsOf(i).map(::nameOf) }, ownIcon(i), o.swipeToOpen, o.swipeUp, o.swipeDown)
            ItemType.ITEM -> listOf(nameOf(i), app.icons.of(i), t, t is Launchable.App && app.apps.find(t) == null, offered(i), i.swipeUp, i.swipeDown)
        }
    }

    /** One of the pages, without anything on it. */
    private fun page() = app.prefs.let { p -> CellLayout(this, app.store.cols(p), app.store.rows(p)).apply { setPadding(dp(p[P.desktopPadW]), dp(p[P.desktopPadH]), dp(p[P.desktopPadW]), dp(p[P.desktopPadH])) } }
    private fun onPage(n: Int) = app.store.inBox(Box.DESKTOP, n)
    private fun inDock(n: Int) = app.store.inBox(Box.DOCK, n).filter { it.x < app.prefs[P.dockCols] }

    /**
     * Brings [cell] to where it has just these [items]. Whatever is on it already stays, and goes to its new place from wherever it is seen now.
     * [dropped] is there at once: it was in the user's hand.
     */
    private fun fill(cell: CellLayout, items: List<Item>, dropped: Item?, view: (Item) -> View) {
        val have = HashMap<Item, View>(); val sights = items.associateWith(::sight)
        for (v in (0 until cell.childCount).map(cell::getChildAt)) { val i = (v.layoutParams as CellLayout.Params).item; if (i != null && i in sights && i !in have && i !in app.store.left && shownAs[v] == sights[i]) have[i] = v else cell.removeView(v) }
        val dock = cell.parent === this.dock
        for (i in items) {
            val to = if (dock) Seat(0, i.x, 0f, 1f, 1f) else i.seat
            have[i]?.let { v -> cell.move(v, to, if (i === dropped) 0 else look.ms(150)) } ?: view(i).let { v -> shownAs[v] = sights.getValue(i); have[i] = v; cell.put(v, to.x, to.y, to.w, to.h, i) }
        }
        // Where things overlap, the last one lies on top.
        if ((0 until cell.childCount).any { cell.getChildAt(it) !== have[items[it]] }) items.forEach { cell.bringChildToFront(have[it]) }
        cell.unmark()
    }
    private val shownAs = java.util.WeakHashMap<View, List<Any?>>()
    private fun fill(dropped: Item? = null) {
        val dockStyle = look.dock(this); val clear = Color.alpha(look.dock) == 0
        for (n in 0 until workspace.childCount) fill(workspace.getChildAt(n) as CellLayout, onPage(n), dropped, ::viewFor)
        for (n in 0 until dock.childCount) fill(dock.getChildAt(n) as CellLayout, inDock(n), dropped) { iconFor(it, dockStyle).apply { if (clear) this.clear = app.backdrop } }
        app.store.left.clear()
    }

    /** Only puts right what is different on the pages, in the dock, in the drawer and in open folders. Nothing else moves, blinks or loses its place. */
    private fun update(dropped: Item?) {
        useFeed(app.prefs[P.feed])
        val n = app.store.pages(app.prefs); val at = workspace.page
        while (workspace.childCount < n) workspace.addView(page())
        while (workspace.childCount > n) workspace.removeViewAt(workspace.childCount - 1)
        if (at >= n) workspace.jumpTo(n - 1) else indicator.invalidate()
        fill(dropped)
        for ((v, _) in iconViews.toList()) v.refill?.let { v.folder = it() }
        bindBadges(); drawer.changed()
    }
    /** Folders that are open get what is in them now, if they are to [keep]. All others are gone. */
    private fun reopen(keep: List<FolderWindow>) {
        val old = folders.filter { it !in keep || it.shows == null || it.shows != it.shown?.invoke() }
        val all = folders.toList(); folders.clear()
        // They lie on each other in this order, so those above one that is new are new as well.
        val from = all.indexOfFirst { it in old }.let { if (it < 0) all.size else it }; folders += all.take(from); if (from == all.size) return greyBehind()
        for (f in all.drop(from)) if (f in keep) f.again?.takeIf { if (f.group != null) app.store.groups.any { it.id == f.group.id } else f.folder == null || app.store.items.any { it.id == f.folder.id } }?.invoke(f)
        all.drop(from).forEach(root::removeView); greyBehind()
    }

    /**
     * Shows everything as it is now. Most of the time that is one icon more or less, and all the rest stays untouched. Only if something has changed
     * that concerns all of it, such as the theme, the grid or the size of the screen, is it built anew. Folders in [keep] stay open.
     * [dropped] has just been let go of.
     */
    fun rebuild(keep: List<FolderWindow> = emptyList(), dropped: Item? = null) {
        val began = android.os.SystemClock.uptimeMillis()
        if (inFront || !::workspace.isInitialized) turnGrid()
        dirty = false; edited = false; builtFor = sizes()
        val p = app.prefs
        app.icons.refresh()
        val was = if (::workspace.isInitialized) ground else emptyList()
        look = Look(this, p); ground = groundNow()
        if (ground == was) {
            update(dropped); reopen(keep); closeResize(); applyBars()
            if (inFront && bends != app.backdrop.watches) bend()
            root.removeCallbacks(prepare); root.post(prepare)
            Report.took("Updating the home screen", began); return
        }
        requestedOrientation = when (p[P.orientation]) {
            "SENSOR" -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            "PORTRAIT" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "LANDSCAPE" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_NOSENSOR
        }
        val page = if (::workspace.isInitialized) workspace.page else p[P.defaultPage]
        if (::workspace.isInitialized) for (i in 0 until workspace.childCount) (workspace.getChildAt(i) as ViewGroup).removeAllViews()
        val dockPage = if (::dock.isInitialized && p[P.dockKeepPage]) dock.page else 0
        val out = dockOut
        if (::dock.isInitialized) (dock.parent as? ViewGroup)?.removeView(dock)
        strip?.let(home::removeView); strip = null; val at = dockAt; val stands = at.stands
        column.removeAllViews()

        val scroll = look.ms(320, p[P.scrollSpeed])
        workspace = PagedView(this).apply { effect = p[P.scrollEffect]; infinite = p[P.infiniteScroll] && p[P.feed].isEmpty(); durationMs = scroll }
        home.vibrates = p[P.swipeVibrate]; useFeed(p[P.feed]); workspace.edgeAnywhere = p[P.feedAnywhere]
        repeat(app.store.pages(p)) { workspace.addView(page()) }
        indicator = PageIndicator(this, p[P.indicator], look.dots, workspace)
        workspace.onPage = { clock() }
        workspace.onScroll = { indicator.invalidate(); scrollWallpaper(it) }

        dock = PagedView(this).apply { infinite = p[P.dockInfinite]; durationMs = scroll; if (stands) instead = workspace }
        val dockStyle = look.dock(this)
        repeat(p[P.dockPages]) { dock.addView(CellLayout(this, p[P.dockCols], 1, at)) }
        fill()
        dock.jumpTo(dockPage)

        val bar = LinearLayout.LayoutParams(MATCH, dp(48)).apply { setMargins(dp(16), dp(4), dp(16), dp(4)) }
        if (p[P.searchBar] == "TOP") column.addView(searchBar(true), bar)
        column.addView(workspace, LinearLayout.LayoutParams(MATCH, 0, 1f))
        column.addView(indicator, LinearLayout.LayoutParams(MATCH, dp(if (p[P.indicator] == "NONE") 0 else 16)))
        if (p[P.swipeArrow] && !stands) column.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_up); setColorFilter(look.dots); contentDescription = str(R.string.action_app_drawer); setOnClickListener { openDrawer() }
        }, LinearLayout.LayoutParams(dp(48), dp(20)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        if (p[P.searchBar] == "DOCK_ABOVE" && !stands) column.addView(searchBar(true), bar)
        val bars = listOf("DOCK_ABOVE", "DOCK_BELOW").associateWith { if (stands && p[P.searchBar] == it) SearchBar(this, stands = true).also(::ownMenu) else null }
        val high = LinearLayout.LayoutParams(dp(48), MATCH).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) }
        // Its parts are in the same order whichever way the language runs, as its place is.
        val s = if (stands) LinearLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR } else null
        val edge = if (at == DockSide.LEFT) Gravity.LEFT else Gravity.RIGHT // the same side in every language
        /** From the page outwards. */
        fun LinearLayout.next(v: View, lp: LinearLayout.LayoutParams) = addView(v, if (at == DockSide.LEFT) 0 else childCount, lp)
        bars["DOCK_ABOVE"]?.let { s!!.next(it, high) }
        if (p[P.dockEnabled]) {
            val probe = IconView(this, dockStyle).apply { label = "x"; measure(0, 0) }
            val h = probe.measuredHeight + 2 * dp(p[P.dockPadH]); val side = dp(p[P.dockPadW])
            if (stands) dock.layoutDirection = resources.configuration.layoutDirection
            if (s != null && !p[P.dockOverlay]) s.next(dock, LinearLayout.LayoutParams(h, MATCH).apply { setMargins(0, side, 0, side) })
            else if (stands) {
                home.addView(dock, FrameLayout.LayoutParams(h, MATCH, edge).apply { setMargins(0, side, 0, side) })
                dock.visibility = if (out) View.VISIBLE else View.GONE
            } else if (p[P.dockOverlay]) {
                home.addView(dock, FrameLayout.LayoutParams(MATCH, h, Gravity.BOTTOM).apply { setMargins(side, 0, side, 0) })
                dock.visibility = if (out) View.VISIBLE else View.GONE
            } else column.addView(dock, LinearLayout.LayoutParams(MATCH, h).apply { setMargins(side, 0, side, 0) })
        }
        bars["DOCK_BELOW"]?.let { s!!.next(it, high) }
        val wide = if (s == null || s.childCount == 0) 0 else { s.measure(0, View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels, View.MeasureSpec.EXACTLY)); s.measuredWidth }
        if (wide > 0) { strip = s; home.addView(s, 1, FrameLayout.LayoutParams(wide, MATCH, edge)) }
        (column.layoutParams as FrameLayout.LayoutParams).run { if (at == DockSide.LEFT) setMargins(wide, 0, 0, 0) else setMargins(0, 0, wide, 0) } // the same side in every language
        column.requestLayout()
        dockBackground()
        if (p[P.searchBar] == "DOCK_BELOW" && !stands) column.addView(searchBar(true), bar)
        workspace.jumpTo(page)
        bindBadges()
        drawer.invalidateContent()
        reopen(keep); closeResize()
        applyBars(); shade()
        // The look of a widget can be changed right here.
        if (inFront && bends != app.backdrop.watches) bend()
        root.removeCallbacks(prepare); root.post(prepare)
        Report.took("Building the home screen", began)
        if (!started) { started = true; val at = madeAt; root.post { Report.started(app.ready, at) } }
    }

    private fun viewFor(item: Item): View = when (item.type) {
        ItemType.WIDGET -> widgets.viewFor(item)
        ItemType.SEARCH_BAR -> object : FrameLayout(this) {
            /** Cells are short in landscape; the bar shrinks rather than spill over the row below. */
            override fun onMeasure(w: Int, h: Int) { getChildAt(0).layoutParams.height = minOf(dp(50), MeasureSpec.getSize(h) - dp(4)); super.onMeasure(w, h) }
        }.apply {
            val bar = searchBar()
            bar.setOnLongClickListener { beginPress(item, this, false); true }
            addView(bar, FrameLayout.LayoutParams(MATCH, dp(50), Gravity.CENTER).apply { setMargins(dp(8), 0, dp(8), 0) })
        }
        else -> iconFor(item, look.desktop(this)).apply { clear = app.backdrop }
    }

    /** [fixed] is for a bar that is not an item on a page, and so has no menu of its own. */
    private fun searchBar(fixed: Boolean = false): View = SearchBar(this).apply {
        if (fixed) ownMenu(this)
    }
    private fun ownMenu(bar: View) = bar.setOnLongClickListener { v -> boundsInRoot(v).let { b -> menu(barRows(), b.centerX(), b.top, b.bottom, v) }; true }

    private fun barRows() = listOf(
        MenuRow(str(R.string.paste)) { openSearch(getSystemService(android.content.ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()) },
        MenuRow(str(R.string.search_bar_settings)) { openSettings("home") },
    )

    // ---- Dock -------------------------------------------------------------------------------------------------------

    private val dockSlides get() = app.prefs[P.dockEnabled] && app.prefs[P.dockOverlay]
    /** The dock is one that slides in over the page, and is out of sight or in sight. */
    private val dockWaits get() = dockSlides && !dockShown
    private val dockOut get() = ::dock.isInitialized && dockSlides && dockShown
    /** What the dock is on its way to. It is still visible while it slides away. */
    private var dockShown = false

    private fun showDock(show: Boolean) {
        if (!dockSlides || show == dockOut) return
        dockShown = show
        // Out of sight it is behind the edge it belongs to.
        val ms = look.ms(200); val at = dockAt; val wide = dock.width.coerceAtLeast(dp(96)); val x = when (at) { DockSide.RIGHT -> wide + insets.right; DockSide.LEFT -> -wide - insets.left; DockSide.BOTTOM -> 0 }.toFloat()
        val y = if (at.stands) 0f else (dock.height.coerceAtLeast(dp(96)) + insets.bottom).toFloat()
        dock.animate().cancel()
        if (show) { dock.visibility = View.VISIBLE; dock.translationX = if (ms > 0) x else 0f; dock.translationY = if (ms > 0) y else 0f; dock.animate().translationX(0f).translationY(0f).setDuration(ms).withEndAction(null).start() }
        else if (ms == 0L) dock.visibility = View.GONE else dock.animate().translationX(x).translationY(y).setDuration(ms).withEndAction { dock.visibility = View.GONE }.start()
    }

    private fun dockBackground() {
        if (!::dock.isInitialized) return
        val p = app.prefs; val at = dockAt; val back = look.dockPanel(at, look.pane("DOCK")?.takeIf { Backdrop.shows(look.dock) }?.let(app.backdrop::wallpaper))
        // The dock ends before the navigation bar, its background need not. Without space at its ends, it reaches the edges of the screen there too.
        val on = p[P.dockBehindBar] && p[P.searchBar] != "DOCK_BELOW"; val whole = on && p[P.dockPadW] == 0
        val l = if (if (at.stands) on && at == DockSide.LEFT else whole) insets.left else 0; val r = if (if (at.stands) on && at == DockSide.RIGHT else whole) insets.right else 0
        val t = if (at.stands && whole) insets.top else 0; val b = if (if (at.stands) whole else on) insets.bottom else 0; val further = l + t + r + b > 0
        dock.background = if (further) android.graphics.drawable.InsetDrawable(back, -l, -t, -r, -b) else back
        dock.elevation = if (p[P.dockShadow]) dp(6).toFloat() else 0f
        for (v in listOfNotNull(home, column, strip)) { v.clipChildren = !further; v.clipToPadding = !further }
    }

    /** The name that an app, shortcut or folder shows. */
    private fun nameOf(item: Item) = app.nameOf(item)

    /** Builds the view for an app, shortcut or folder, with its click, swipe and long-press behaviour. */
    fun iconFor(item: Item, style: CellStyle, horizontal: Boolean = false): IconView {
        val p = app.prefs
        val v = IconView(this, style, horizontal)
        val t = item.target
        val entry = (t as? Launchable.App)?.let(app.apps::find)
        val owner = app.store.owner(item)
        v.label = nameOf(item)
        if (item.type == ItemType.FOLDER) {
            if (v.label.isEmpty()) v.contentDescription = str(R.string.folder_with, contentsOf(item).joinToString { nameOf(it).ifEmpty { str(R.string.folder_word) } })
            val folderLook = look.folder(p, style)
            v.folderLook = folderLook; v.refill = { val inside = HashSet<Bitmap>(); preview(item, folderLook, style, 3, inside).also { v.inside = inside } }; v.folder = v.refill!!()
            v.icon = ownIcon(item)
            v.setOnClickListener {
                val first = contentsOf(item).firstOrNull { it.type == ItemType.ITEM }
                if (owner.swipeToOpen && first != null) actions.open(first.target, v) else openFolder(item, v)
            }
            if (owner.swipeToOpen) v.onSwipeUp = { openFolder(item, v) }
        } else {
            v.icon = app.icons.of(item)
            v.faded = t is Launchable.App && entry == null
            if (offered(item)) v.contentDescription = str(R.string.not_installed_suffix, item.title)
            v.setOnClickListener {
                if (offered(item)) { actions.install((t as Launchable.App).component.packageName); return@setOnClickListener }
                // Mira was ended before the other app had answered.
                if (Makers.of(this, item) != null) return@setOnClickListener widgets.make(item)
                actions.open(t, v)
                if (item.container == 0L && p[P.drawerCloseOnLaunch] && t !is Launchable.Do) root.postDelayed({ closeFolders(); drawer.close(false); closeSearch(); fadeHome(false) }, 400)
            }
        }
        app.store.left.remove(item)?.let { (folder, rank) -> comesOut(v, folder, rank, style) }
        owner.swipeUp?.let { s -> v.onSwipeUp = { actions.open(s, v) } }
        owner.swipeDown?.let { s -> v.onSwipeDown = { actions.open(s, v) } }
        v.setOnLongClickListener { beginPress(item, v, item.container == 0L); true }
        v.bounces = p[P.iconBounce]; if (p[P.iconPulse] && look.ms(100) > 0) { v.pulses = entry; v.own = item.icon.takeIf { item.customIcon } }
        // Only for as long as it is on the screen. A list throws icons away that have scrolled off, or brings them back as they were, and
        // notifications may have come or gone meanwhile.
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) { iconViews[v] = item; if (app.prefs[P.badgeStyle] != "OFF") badge(item, v) }
            override fun onViewDetachedFromWindow(x: View) { iconViews -= v }
        })
        return v
    }

    /** [v] was the last thing in [folder], which is gone now. It was one of two there, and comes from that place. */
    private fun comesOut(v: IconView, folder: Item, rank: Int, style: CellStyle) {
        val l = look.folder(app.prefs, style); val own = folder.icon?.takeIf { folder.customIcon }?.let(app.icons::picked)
        val spots = if (own == null && l.preview in listOf("GRID", "GRID_9", "RADIAL_5", "RADIAL_9")) FolderShape.spots(l.preview, 2, v.icon?.let(v::square) == true) else emptyList()
        v.leave(IconView(this, style).apply { alone = true; folderLook = l; this.folder = emptyList(); icon = own }, spots.getOrNull(rank.coerceIn(0, 1)) ?: FolderShape.Spot(.5f, .5f, .5f), look.ms(450))
    }

    private fun bindBadges() {
        if (app.prefs[P.badgeStyle] != "OFF") iconViews.forEach { (v, i) -> val was = v.badge; badge(i, v); if (BadgeService.again && v.badge != was) BadgeService.wrong++; v.invalidate() }
    }

    private fun badge(item: Item, v: IconView) {
        val p = app.prefs
        fun of(t: Launchable?) = (t as? Launchable.App)?.let { BadgeService.badges["${it.component.packageName}#${it.profile}"] }
        fun inside(i: Item): List<Launchable> = if (i.type == ItemType.FOLDER) contentsOf(i).flatMap(::inside) else listOfNotNull(i.target)
        val b = inside(item).distinct().mapNotNull(::of)
        v.badge = b.sumOf { it.count }
        val look = BadgeLook.of(p, if (v.badge > 0) v.icon else null); v.badgeLook = look
        // The small icon of a notification is white, whatever it is to lie on.
        v.badgeIcon = if (p[P.badgeStyle] == "DYNAMIC") b.firstOrNull()?.run { icon?.loadDrawable(this@LauncherActivity)?.apply { if (plain) mutate().setTint(look.text) } } else null
    }

    // ---- Overlays -------------------------------------------------------------------------------------------------

    fun openDrawer(anchor: View? = null) {
        if (drawer.isOpen) return
        closeFolders(); closePopup()
        inset(drawer); drawer.open(anchor); fadeHome(false); BadgeService.look(this)
    }

    /** The home screen is hidden behind an open drawer or search, so a translucent background shows only the wallpaper. */
    private fun fadeHome(show: Boolean) {
        home.animate().alpha(if (show || !drawer.isOpen && search == null && previews == null && widgetPanel == null) 1f else 0f).setDuration(look.ms(180)).start()
        applyBars(); blurBehind(); zoomWallpaper()
    }

    val zoom = WallpaperZoom(this)
    private fun zoomWallpaper() = zoom.glide(if (drawer.isOpen || editor != null || previews != null || widgetPanel != null) 1f else 0f)

    /** Used while the drawer follows a finger: the home screen fades out as it comes in. */
    fun showHome(amount: Float) { home.animate().cancel(); home.alpha = amount; zoom.set(1 - amount) }
    fun drawerSettled() { fadeHome(!drawer.isOpen); if (!drawer.isOpen && dirty) rebuild() }
    fun closeDrawer() { drawer.close(); fadeHome(true) }

    fun openSettings(page: String?) = startActivity(Intent(this, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page))

    private var feedApp = ""
    private var feedIs = ""
    /** Connects to the app that draws the page before the first one, if one is chosen. */
    private fun useFeed(pkg: String) {
        val p = app.prefs; val next = p[P.feedNext].takeIf { pkg == OwnFeed.ID }.orEmpty(); val over = p[P.feedOver]; val how = "$pkg $next $over"
        if (how != feedIs) {
            feed?.destroy(); feedApp = pkg; feedIs = how; home.translationX = 0f
            val slide = { x: Float -> if (!over) home.translationX = x * root.width * if (root.rtl) -1 else 1 }
            feed = if (pkg.isEmpty()) null else (if (pkg == OwnFeed.ID) OwnFeed(this, next, slide) else Feed(this, pkg, slide)).also {
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) it.onStart()
                if (inFront) it.onResume()
            }
            if (feed == null) home.translationX = 0f
        } else feed?.retry()
        workspace.edge = feed
    }
    fun openFeed() { feed?.takeIf { it.ready }?.open() ?: toast(str(R.string.no_feed)) }

    /** What the drawer finds by name, for the search screen. */
    fun drawerFolders(q: String): List<Item> = drawer.folders(q).map(drawer::groupItem)

    /** [was] is the same folder's window from before a redraw; the new one takes its place without a flicker. */
    fun openFolder(item: Item, anchor: View?, was: FolderWindow? = null) {
        if (item.link < 0) { groupOf(item)?.let { openGroup(it, anchor) }; return }
        val o = app.store.owner(item)
        val f = FolderWindow(this, o.title, app.inside(o), o, anchor, { name -> o.title = name; o.customTitle = true; app.store.save(o); dirty = true }, { v ->
            val locked = app.prefs[P.desktopLock]
            folderMenu(v, if (locked) null else ({ editItem(o) }), if (locked) null else ({ linkFolder(o) }))
        }, was)
        f.again = { was -> openFolder(app.store.items.firstOrNull { it.id == item.id } ?: item, iconViews.entries.firstOrNull { (v, i) -> i.id == item.id && item.id != 0L && v.isShown }?.key, was) }
        f.shown = { app.store.owner(o).let { o -> listOf(o.title, app.inside(o).map(::sight)) } }; f.shows = f.shown!!()
        showFolder(f)
    }

    fun openGroup(g: Group, anchor: View?, was: FolderWindow? = null) {
        val inside = drawer.namedIn(g)
        showFolder(FolderWindow(this, g.title, inside.map { it.second }, null, anchor, null, { v ->
            val locked = app.prefs[P.desktopLock]
            folderMenu(v, if (locked) null else ({ editFolder(g) }), if (locked) null else ({ nestGroup(g) }))
        }, was, g, inside.map { it.first }).also { it.again = { was -> openGroup(app.store.groups.firstOrNull { x -> x.id == g.id } ?: g, null, was) }
            // What stands for an app in there is made each time.
            it.shown = { app.store.groups.firstOrNull { x -> x.id == g.id }?.let { g -> listOf(g.title, drawer.namedIn(g).map { (k, i) -> k to sight(i).drop(1) }) } ?: emptyList() }; it.shows = it.shown!!()
        })
    }

    private fun folderMenu(v: View, edit: (() -> Unit)?, places: (() -> Unit)?) {
        val b = boundsInRoot(v)
        menu(listOfNotNull(
            edit?.let { MenuRow(str(R.string.edit_folder)) { it() } },
            places?.let { MenuRow(str(R.string.show_in_folders)) { it() } },
            MenuRow(str(R.string.folder_settings)) { openSettings("folders") },
        ), b.centerX(), b.top, b.bottom)
    }

    /** Icon of a drawer folder, at any depth. */
    fun groupIcon(g: Group, style: CellStyle, horizontal: Boolean = false): IconView =
        iconFor(drawer.groupItem(g), style, horizontal)

    private fun groupOf(item: Item): Group? = if (item.link < 0) app.store.groups.firstOrNull { it.id == -item.link } else null

    /** The icon the user chose for a folder, if any. */
    private fun ownIcon(folder: Item, own: ByteArray? = app.store.owner(folder).takeIf { it.customIcon }?.icon): Bitmap? = (groupOf(folder)?.icon ?: own)?.let(app.icons::picked)

    /** What a folder shows, wherever its contents are kept. */
    private fun contentsOf(folder: Item): List<Item> = groupOf(folder)?.let(drawer::itemsIn) ?: app.inside(folder)

    /** An app in a drawer folder or tab that is not installed, but can be. */
    private fun offered(item: Item) = item.container == 0L && (item.target as? Launchable.App)?.let { app.apps.find(it) == null && app.apps.offers(keyOf(it)) } == true
    private fun keyOf(t: Launchable.App) = "${t.component.flattenToString()}#${t.profile}"

    /** What search calls an app. */
    fun nameInSearch(item: Item) = (item.target as? Launchable.App)?.let(app.apps::find)?.inSearch(app.prefs)

    /** Folder previews show apps first, then folders, then what is not installed. */
    private fun previewRank(item: Item) = if (item.type == ItemType.FOLDER) 1 else if (offered(item)) 2 else 0

    /** Small pictures of the first things in a folder that looks like this. One in it looks the same and shows its own contents, down to [depth] levels. All of that is added to [inside]. */
    private fun preview(folder: Item, look: FolderLook, style: CellStyle, depth: Int, inside: MutableSet<Bitmap>): List<Bitmap> = if (depth == 0) emptyList() else
        contentsOf(folder).let { all -> FolderShape.pick(all, FolderShape.room(look.preview), app.prefs[P.folderCols].let { if (app.prefs[P.folderStyle] != "WINDOW") it else FolderShape.columns(all.size, it) }, ::previewRank) }.map { x ->
            if (x.type != ItemType.FOLDER) app.icons.of(app.store.owner(x))
            else ownIcon(x) ?: createBitmap(app.icons.size, app.icons.size).also { b ->
                IconView(this, style).run { alone = true; this.folder = preview(x, look.inner, style, depth - 1, inside).also { inside += it }; folderLook = look.inner; layout(0, 0, b.width, b.height); draw(Canvas(b)) }
            }
        }

    private fun showFolder(f: FolderWindow) { folders += f; inset(f); root.addView(f, FrameLayout.LayoutParams(MATCH, MATCH)); showInnermost() }

    /** Only the innermost folder shows. Going back brings the one it is in into view again. */
    private fun showInnermost() { folders.forEachIndexed { i, f -> f.visibility = if (i == folders.lastIndex) View.VISIBLE else View.INVISIBLE }; greyBehind(); blurBehind(); if (splitting && folders.isNotEmpty() && inFront && bends != app.backdrop.watches) bend() }

    /** How far each view is out of focus. [DragRoot] draws it so. */
    private val blurred = java.util.WeakHashMap<View, Float>()
    /** Behind glass, things are out of focus. Android has offered this since version 12. */
    private fun blurBehind() {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val pane = look.pane("FOLDER"); val on = pane != null && folders.isNotEmpty() && !splitting; val back = if (held != null) focus else 0f
        for (i in 0 until root.childCount) root.getChildAt(i).let { v ->
            val r = dp(14) * maxOf(if (on && (v === home || v === drawer)) pane!!.blur else 0f, if (v is PopupMenu || v is Held) 0f else back)
            if ((blurred[v] ?: 0f) != r) { blurred[v] = r; layer(v); root.invalidate() }
        }
        window.setBackgroundBlurRadius((dp(28) * if (on) pane!!.blur else (if (search != null) look.pane("SEARCH") else if (drawer.isOpen) look.pane("DRAWER") else null)?.blur ?: back).toInt())
    }

    /** What lies behind an open folder loses its colours, so that the folder stands out. */
    private fun greyBehind() {
        val grey = folders.isNotEmpty() && app.prefs[P.folderGrey]
        app.backdrop.dull = grey || look.pane("FOLDER") != null && folders.isNotEmpty() && !splitting || held != null
        for (v in listOf(home, drawer)) { if (grey) greyed += v else greyed -= v; layer(v) }
    }
    /** Out of focus, the two halves would not be seen as such. */
    private val splitting get() = app.prefs[P.folderStyle] == "SPLIT"
    /** Where the screen is apart for the folder that is open now. */
    internal val rift get() = folders.lastOrNull()?.rift
    internal fun apart() = folders.lastOrNull()?.apart
    private val greyed = HashSet<View>()
    private val layers = java.util.WeakHashMap<View, Int>()
    /**
     * What is out of focus or without colours is drawn once, in full, and kept like that while it is. How far it is out of focus may then change with every
     * frame, and it may be seen in several places. Drawn small right away, its shadows would come out too large, as Android knows only one size for them.
     */
    private fun layer(v: View) {
        val how = if (v in greyed) 2 else if ((blurred[v] ?: 0f) > 0) 1 else 0; v.setTag(R.id.out_of_focus, (blurred[v] ?: 0f) > 0)
        if (how != (layers.put(v, how) ?: 0)) v.setLayerType(if (how > 0) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE,
            if (how == 2) Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(.12f) }) } else null)
    }
    private fun dropBehind() { folders.dropLast(1).forEach { folders -= it; root.removeView(it) } }

    /** Closes the innermost open folder. */
    fun closeFolder() {
        val f = folder ?: return
        folders -= f; hideKeyboard(); showInnermost()
        f.dismiss { root.removeView(f); if (splitting && inFront && bends != app.backdrop.watches) bend(); if (dirty && folders.isEmpty()) rebuild() }
    }

    fun closeFolders() { dropBehind(); closeFolder() }

    fun openSearch(text: String? = null) {
        if (search != null) return
        search = SearchOverlay(this).also { inset(it); root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)); it.field.requestFocus(); showKeyboard(it.field); text?.let { t -> it.field.setText(t); it.field.setSelection(it.field.length()) } }
        search?.arrive()
        if (app.prefs[P.searchWindow]) applyBars() else fadeHome(false)
    }

    /** Without [slowly] it is gone at once, as when something is dragged out of it. */
    fun closeSearch(slowly: Boolean = true) { search?.let { search = null; hideKeyboard(); if (slowly) it.leave { root.removeView(it) } else root.removeView(it); fadeHome(!drawer.isOpen) } }

    fun openPreviews() {
        if (previews != null) return
        previews = Previews(this).also { inset(it); root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)); it.fill() }
        fadeHome(false)
    }

    fun closePreviews() { previews?.let { previews = null; root.removeView(it); fadeHome(true) } }
    /** All widgets, or with [pkg] those of one app. */
    fun openWidgets(pkg: String? = null) {
        if (widgetPanel != null) return
        closeDrawer()
        val bg = androidx.core.graphics.ColorUtils.setAlphaComponent(look.drawer, maxOf(Color.alpha(look.drawer), 0xEB))
        widgetPanel = WidgetPanel(this, bg, homeWidgets(this, bg, pkg), search = pkg == null).also { inset(it); root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
        fadeHome(false)
    }

    fun closeWidgets() { widgetPanel?.let { widgetPanel = null; hideKeyboard(); root.removeView(it); fadeHome(true) } }
    /** [now]: without anything still on its way out, as when a drag begins. */
    fun closePopup(now: Boolean = false) {
        val p = popup ?: return; popup = null
        if (now) root.removeView(p) else p.leave { root.removeView(p) }
        if (held != null) focusTo(0f, now)
    }

    /** While a menu of glass is open, everything steps back behind it, except [v], which it belongs to. */
    @androidx.annotation.RequiresApi(31) private inner class Held(val v: View) : View(this@LauncherActivity) {
        private val at = boundsInRoot(v)
        init { outlineProvider = null; elevation = dp(19).toFloat(); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; v.transitionAlpha = 0f }
        private var out = true
        /** Among the others again, where it was. */
        fun putBack() { out = false; v.transitionAlpha = 1f }
        fun letGo() { putBack(); root.removeView(this) }
        override fun onDraw(c: Canvas) {
            c.drawColor((0x24 * focus).toInt() shl 24); if (!out) return
            c.save(); c.translate(at.left.toFloat(), at.top.toFloat())
            if (v is IconView) { val b = v.iconBounds(); val k = 1 + .06f * focus; c.scale(k, k, b.centerX(), b.centerY()); v.drawAtRest(c, this) } else v.draw(c)
            c.restore()
        }
    }
    private var held: Held? = null
    /** How far everything else has stepped back, up to 1. */
    private var focus = 0f
    private var focusing: android.animation.ValueAnimator? = null

    private fun hold(v: View) {
        if (android.os.Build.VERSION.SDK_INT < 31 || !look.glassy(look.popup, "POPUP")) return
        held?.letGo(); held = Held(v).also { root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
        app.backdrop.kept = v; greyBehind(); focusTo(1f, false)
    }
    private fun focusTo(to: Float, now: Boolean) {
        val before = focusing; focusing = null; before?.cancel()
        fun at(x: Float) { focus = x; blurBehind(); held?.invalidate() }
        fun done() { at(to); if (to == 0f && android.os.Build.VERSION.SDK_INT >= 31) { held?.letGo(); held = null; app.backdrop.kept = null; greyBehind() } }
        val ms = if (now) 0 else look.ms(if (to > 0) 260 else 170); if (ms <= 0) return done()
        focusing = android.animation.ValueAnimator.ofFloat(focus, to).apply {
            duration = ms; addUpdateListener { if (focusing === this) at(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { if (focusing === a) { focusing = null; done() } } }); start()
        }
    }
    fun closeResize() { resize?.let(root::removeView); resize = null }
    fun goHomePage() = workspace.goTo(app.prefs[P.defaultPage])

    /** A menu for what has its middle at [x], and goes from [top] to [bottom]. [of]: what was held for it, if it was not a button for a menu. */
    fun menu(rows: List<MenuRow>, x: Int, top: Int, bottom: Int, of: View? = null) {
        closePopup(); of?.let(::hold)
        popup = PopupMenu(this, look, ground(), rows, resources.displayMetrics.widthPixels - insets.left - insets.right - dp(16)) { closePopup() }.also { it.show(root, insets, x, top, bottom); if (it.covers && android.os.Build.VERSION.SDK_INT >= 31) held?.putBack() }
    }

    /** Holding an empty spot: the page steps back, with everything for the home screen as a whole around it. */
    private fun homeMenu() {
        if (editor != null || drawer.isOpen || search != null || previews != null || widgetPanel != null) return
        closePopup(); closeResize()
        // One that has not quite gone yet comes back from where it is.
        val before = leaving?.also { it.stop(); root.removeView(it) }; leaving = null
        editor = HomeEditor(this, home, before?.back ?: 0f).also { inset(it); root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
        zoomWallpaper()
    }

    fun closeEditor() { editor?.let { editor = null; leaving = it; it.leave { root.removeView(it); if (leaving === it) leaving = null }; zoomWallpaper() } }
    /** One that is still on its way out. */
    private var leaving: HomeEditor? = null

    fun editGroup(g: Group) = startActivity(Intent(this, GroupsActivity::class.java).putExtra(GroupsActivity.EXTRA_GROUP, g.id))

    // ---- Long press, editing, drag and drop -----------------------------------------------------------------------

    val isDragging get() = root.dragging

    /** Long press: shows the menu, and arms a drag that starts if the finger then moves. */
    fun beginPress(item: Item, v: View, fromDrawer: Boolean) {
        val locked = app.prefs[P.desktopLock]
        val b = boundsInRoot(v).let { r -> if (v is IconView) v.iconBounds().let { Rect(r.left + it.left.toInt(), r.top + it.top.toInt(), r.left + it.right.toInt(), r.top + it.bottom.toInt()) } else r }
        val show = app.prefs[if (fromDrawer) P.popupItemsDrawer else P.popupItems]
        val t = item.target
        val rows = ArrayList<MenuRow>()
        val offers = ArrayList<MenuRow>()
        fun offer(e: MenuEntry, act: () -> Unit) { rows += MenuRow(str(e.label), symbol = e.symbol, line = e.line, act = act) }
        if (offered(item)) {
            val pkg = (t as Launchable.App).component.packageName
            rows += MenuRow(str(R.string.install), symbol = R.drawable.ic_store) { actions.install(pkg) }
            if (!locked) offer(MenuEntry.EDIT) { editApp(item) }
            offer(MenuEntry.REMOVE) { app.apps.dismiss(pkg, true); rebuild() }
            return menu(rows, b.centerX(), b.top, b.bottom, v)
        }
        if ("SHORTCUTS" in show && t is Launchable.App) app.apps.shortcuts(t.component.packageName, t.profile).take(5).forEach { s ->
            val target = Launchable.Shortcut(s.`package`, s.id, t.profile, (s.shortLabel ?: s.id).toString())
            offers += MenuRow(target.label, app.icons.of(target), drag = if (locked) null else { v -> root.arm(Item(target = target, title = target.label), v, true) }) { actions.open(target) }
        }
        if (app.prefs[P.popupGroup] && offers.size > 1) rows += MenuRow(count(R.plurals.n_shortcuts, offers.size)) { menu(offers, b.centerX(), b.top, b.bottom, v) } else rows += offers
        if (t is Launchable.App && "NOTIFICATIONS" in show) BadgeService.notices["${t.component.packageName}#${t.profile}"].orEmpty().take(3).forEach { n -> rows.add(0, MenuRow(n.text) { actions.openNotice(n) }) }
        if (item.type == ItemType.SEARCH_BAR) rows += barRows()
        val group = groupOf(item)
        if (group != null) {
            if (!locked) offer(MenuEntry.EDIT) { editFolder(group) }
            // Inside a folder or on another tab it would be unclear where it is hidden from.
            if (fromDrawer && "HIDE" in show && folders.isEmpty() && drawer.inMain) offer(MenuEntry.HIDE) { hideFolder(group) }
        }
        if (group == null && !locked && "EDIT" in show && item.type != ItemType.WIDGET && item.type != ItemType.SEARCH_BAR) offer(MenuEntry.EDIT) { if (fromDrawer && t is Launchable.App) editApp(item) else editItem(item) }
        if (!locked && !fromDrawer && (item.type == ItemType.WIDGET || item.type == ItemType.SEARCH_BAR)) rows += MenuRow(str(R.string.menu_resize), symbol = R.drawable.ic_resize) {
            closeResize()
            (v.parent as? CellLayout)?.let { c -> resize = ResizeFrame(this, item, c, v).also { root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) } }
        }
        if (!locked && !fromDrawer && item.type == ItemType.WIDGET && item.widgetId >= 0) rows += MenuRow(str(R.string.menu_widget_style), symbol = R.drawable.ic_page_themes) {
            val all = listOf(null to R.string.widget_style_same, Dress.OWN to R.string.widget_style_own, Dress.THEME to R.string.widget_style_theme, Dress.GLASS to R.string.icon_style_liquid, Dress.GLASS_COLOR to R.string.icon_style_glass_color)
            menu(all.map { (s, name) -> MenuRow(if (s == null) str(name, str(all.firstOrNull { it.first == app.prefs[P.widgetStyle] }?.second ?: R.string.widget_style_own)) else str(name), symbol = if (item.look == s) R.drawable.ic_tick else R.drawable.ic_blank, line = true) { item.look = s; app.store.save(item); rebuild() } }, b.centerX(), b.top, b.bottom, v)
        }
        if (!locked && !fromDrawer && item.type == ItemType.WIDGET && widgets.settable(item)) rows += MenuRow(str(R.string.settings), symbol = R.drawable.ic_settings) { widgets.settings(item) }
        if (!locked && !fromDrawer && "REMOVE" in show) offer(MenuEntry.REMOVE) { removeItem(item); refresh() }
        if (fromDrawer && "HIDE" in show && t is Launchable.App) offer(MenuEntry.HIDE) { app.apps.find(t)?.let { app.store.setHidden(it.key, true); app.changed(); toast(str(R.string.app_hidden)) } }
        if (!locked && t is Launchable.App && "WIDGETS" in show && widgets.has(t.component.packageName)) offer(MenuEntry.WIDGETS) { closeFolders(); openWidgets(t.component.packageName) }
        if (t is Launchable.App && "INFO" in show) offer(MenuEntry.INFO) { actions.appInfo(t) }
        if (t is Launchable.App && "STORE" in show) offer(MenuEntry.STORE) { actions.install(t.component.packageName) }
        if (t is Launchable.App && "RELAUNCH" in show && t.profile <= 0) offer(MenuEntry.RELAUNCH) { actions.relaunch(t) }
        if (t is Launchable.App && "CLOSE" in show && Support.closeApps && t.profile <= 0) offer(MenuEntry.CLOSE) { actions.close(t) }
        if (t is Launchable.App && "SAVE" in show) offer(MenuEntry.SAVE) { actions.saveApk(t) }
        if (t is Launchable.App && "UNINSTALL" in show) offer(MenuEntry.UNINSTALL) { actions.uninstall(t) }
        if (rows.isNotEmpty()) menu(rows, b.centerX(), b.top, b.bottom, v)
        if (!locked) root.arm(item, v, fromDrawer)
    }

    /** Takes a folder off the main list of the drawer. */
    private fun hideFolder(g: Group) {
        endUndo()
        val before = listOf(P.drawerHide, P.drawerKeep, P.drawerAway).map { it to app.prefs[it] }
        app.putInMain(g, false); rebuild()
        if (app.prefs[P.undoBar]) offerUndo(str(R.string.folder_hidden), { before.forEach { (p, v) -> app.prefs[p] = v } }) {} else toast(str(R.string.folder_hidden))
    }

    fun removeItem(item: Item) {
        endUndo()
        val before = app.store.snapshot(app.prefs).items
        val parent = app.store.parent(item)
        app.store.delete(item)
        parent?.let(app.store::tidyFolder)
        // Android forgets a widget's setup once its ID is given back, so that waits until undoing is no longer possible.
        val forget = { forget(listOf(item)) }
        if (app.prefs[P.undoBar]) offerUndo(str(R.string.removed), { putBack(before) }, forget) else forget()
    }
    private fun forget(gone: List<Item>) = gone.filter { g -> g.type == ItemType.WIDGET && app.store.items.none { it.widgetId == g.widgetId } }.forEach(widgets::delete)
    private fun putBack(before: List<Item>) = app.store.apply(Snapshot(before, app.store.groups.toList(), emptySet(), emptyList(), emptyMap()), app.prefs, layout = true, drawer = false, settings = false)

    /** Takes a page away, with everything on it. */
    fun removePage(n: Int) {
        endUndo()
        val s = app.store; val p = app.prefs; val before = s.snapshot(p).items; val was = listOf(P.pageCount, P.defaultPage).map { it to p[it] }
        val gone = s.inBox(Box.DESKTOP, n)
        gone.forEach(s::delete)
        val rest = s.inBox(Box.DESKTOP)
        if (rest.none { it.side?.screen == n }) rest.forEach { x -> x.side?.let { o -> if (o.screen > n) { x.side = o.on(o.screen - 1); s.save(x) } } }
        rest.filter { it.screen > n }.forEach { it.screen--; s.save(it) }
        p[P.pageCount] = maxOf(1, p[P.pageCount] - 1)
        if (p[P.defaultPage] > n || p[P.defaultPage] >= p[P.pageCount]) p[P.defaultPage] = maxOf(0, p[P.defaultPage] - 1)
        val forget = { forget(gone) }
        if (p[P.undoBar] && gone.isNotEmpty()) offerUndo(str(R.string.removed), { was.forEach { (k, v) -> p[k] = v }; putBack(before) }, forget) else forget()
    }

    /** While the settings show what they have changed: the button that leads back to them. */
    private var wayBack: View? = null
    /** How many there were when a preview began. What was opened since then is closed before that ends. */
    private var layersThen = 0

    /** Shows what the settings page [page] is about. [at] is how far that page was scrolled. */
    private fun preview(page: String, at: Int) {
        val paper = Paper.trying.takeIf { page == PAPER }; val tried = Themes.trying.takeIf { page == TRIAL }; lookedFrom = at
        endPreview(); closeAll()
        val w = root.width.coerceAtLeast(1); val h = root.height.coerceAtLeast(1)
        val hangs = tried?.takeIf { it.wallpaper }?.run { theme.half(Themes(app).isDark(theme, dark)) }
        val instead = paper?.picture ?: hangs?.let { t -> t.painted?.let { Wallpapers.paint(it, w, h) } ?: t.wallpaper?.let { Wallpapers.fit(it, w, h) } }
        if (instead != null) standIn(PaperView.small(instead, w, h))
        if (dirty) rebuild()
        val place = page.substringBefore('_')
        when (place) {
            "drawer" -> openDrawer()
            "folders" -> app.store.items.firstOrNull { it.type == ItemType.FOLDER && it.container == Box.DESKTOP || it.type == ItemType.FOLDER && it.container == Box.DOCK }?.let { openFolder(it, null) } ?: openDrawer()
            "search" -> openSearch()
            "dock" -> showDock(true)
            // Wherever there are any.
            "cards" -> app.prefs.run { if ("DRAWER" in get(P.cardPlaces)) openDrawer() else if ("SEARCH" in get(P.cardPlaces)) openSearch() else if (get(P.feed) == OwnFeed.ID && "CARDS" in get(P.feedParts)) openFeed() }
        }
        layersThen = layers()
        // Where it is least in the way.
        val below = drawer.isOpen || place == "folders"
        fun pill(words: Int, name: Int, color: Int, act: () -> Unit) = TextView(this).apply {
            id = name; text = str(words); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(22), 0, dp(22), 0); elevation = dp(24).toFloat()
            background = Look.pressable(color, dp(24).toFloat()); setOnClickListener { act() }
        }
        val back = pill(if (at == ELSEWHERE) android.R.string.cancel else R.string.back_to_settings, R.id.way_back, 0xF0232D4D.toInt()) {
            endPreview(); if (at == ELSEWHERE) return@pill
            val to = Intent(this, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, if (page == TRIAL) "looks" else page).putExtra(SettingsScreen.EXTRA_AT, maxOf(at, 0))
            if (tried == null || at == PICKER) startActivity(to) else startActivities(arrayOf(to.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), Intent(this, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_TRIED, true)))
        }
        wayBack = back
        val on = if (tried != null) pill(R.string.theme_apply, R.id.way_on, 0xF0C06A2B.toInt()) { endPreview(); wear(tried) } else if (paper != null) pill(R.string.wallpaper_set, R.id.way_on, 0xF0C06A2B.toInt()) { if (paper.live != null) alive(paper.live) else askWhere(paper) } else null
        wayBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false; clipToPadding = false
            // Next to each other and equally high. Where they do not fit like that, they share the width and take a second line, and below each other where that is not enough.
            val gap = dp(8); val room = root.width - insets.left - insets.right - dp(24); val both = listOfNotNull(back, on)
            val full = both.size > 1 && both.sumOf { it.measure(0, 0); it.measuredWidth } + gap > room; if (full) for (v in both) v.setPadding(dp(14), dp(7), dp(14), dp(7))
            val half = View.MeasureSpec.makeMeasureSpec((room - gap) / 2, View.MeasureSpec.EXACTLY)
            val stacked = full && both.any { v -> v.measure(half, 0); v.lineCount > 2 || v.text.split(' ').any { v.paint.measureText(it) > v.measuredWidth - v.paddingLeft - v.paddingRight } }
            addView(LinearLayout(context).apply {
                orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; isBaselineAligned = false; clipChildren = false; clipToPadding = false
                both.forEachIndexed { i, v ->
                    v.minHeight = dp(48)
                    addView(v, if (stacked) LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = gap } else LinearLayout.LayoutParams(if (full) 0 else -2, -1, if (full) 1f else 0f).apply { if (i > 0) marginStart = gap })
                }
            }, LinearLayout.LayoutParams(if (full && !stacked) room else -2, -2).apply { if (stacked) { marginStart = dp(12); marginEnd = dp(12) } })
            if (paper?.loose == true) addView(TextView(context).apply { text = str(R.string.wallpaper_move); textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)); background = Look.rounded(0xB0101624.toInt(), dp(18).toFloat()); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10); marginStart = dp(16); marginEnd = dp(16) })
        }
        if (paper != null) {
            app.backdrop.away = true; val v = PaperView(this, paper.picture, paper.seen); stage = v; v.rested = { v.small()?.let(::standIn) }; root.addView(v, 0, FrameLayout.LayoutParams(MATCH, MATCH))
            if (paper.live != null) film = LiveView(this, paper.live, app.backdrop).also { root.addView(it, 1, FrameLayout.LayoutParams(MATCH, MATCH)) }
            if (paper.loose) handle = PaperView.Handle(this, v).apply { contentDescription = str(R.string.wallpaper_move) }.also { root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
        }
        if (tried != null && hangs != null) stage = FrameLayout(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(android.widget.ImageView(context).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; setImageBitmap(instead) }, FrameLayout.LayoutParams(MATCH, MATCH))
            // It moves as it is going to. The real one stays what it is until the user has decided.
            if (tried.moves && tried.theme.moves && hangs.painted in Scenery.ALL && Alive.works(context)) addView(LiveView(context, Film.What(hangs.painted, null), app.backdrop), FrameLayout.LayoutParams(MATCH, MATCH))
        }.also { root.addView(it, 0, FrameLayout.LayoutParams(MATCH, MATCH)); app.backdrop.stand(instead) }
        root.addView(wayBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or if (below) Gravity.BOTTOM else Gravity.TOP).apply { topMargin = insets.top + dp(12); bottomMargin = insets.bottom + dp(12) })
    }
    /** What is written over the wallpaper has to be readable on what stands in for it as well. */
    private fun standIn(p: Bitmap?) {
        val before = look.inks(this); if (!Wall.stands(p)) return
        if (inFront) applyBars()
        if (app.prefs[P.wallpaperColors] || look.inks(this) != before) onAppChanged()
    }
    /** Holds the buttons shown during a preview. */
    private var wayBox: View? = null
    /** Stands in for the wallpaper of a theme that is being tried on: apps cannot bring the real one back. */
    private var stage: View? = null
    /** What moves on that. */
    private var film: View? = null
    /** Android asks once whether Mira may be the live wallpaper. From then on, another one is there at once. */
    private fun alive(w: Film.What) { Film.choose(this, w); endPreview(); if (Film.on(this)) return toast(str(R.string.wallpaper_done)); try { startActivity(Film.ask(this)) } catch (_: android.content.ActivityNotFoundException) { hung(false) } catch (_: SecurityException) { hung(false) } }
    /** Lies above the icons while the photo behind them can be moved. */
    private var handle: View? = null

    /** The user has seen the wallpaper behind their icons and wants it: but where? */
    private fun askWhere(paper: Paper.Trial) {
        val ways = listOf(R.string.page_home to WallpaperManager.FLAG_SYSTEM, R.string.wallpaper_lock to WallpaperManager.FLAG_LOCK, R.string.wallpaper_both to (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK))
        Card(this).setTitle(str(R.string.wallpaper_set)).setItems(ways.map { str(it.first) }.toTypedArray()) { _, i -> hang(paper, ways[i].second) }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun hang(paper: Paper.Trial, where: Int) {
        val v = stage as? PaperView ?: return; wayBox?.visibility = View.INVISIBLE; handle?.visibility = View.INVISIBLE
        val seen = v.seen; val at = movedTo(workspace.position); val shape = maxOf(v.width, v.height) / minOf(v.width, v.height).toFloat(); val tall = Wallpapers.upright(this).second
        kotlin.concurrent.thread(name = "wallpaper") {
            val done = Mine.hang(app, paper, seen, at, shape, tall, where); if (done && where and WallpaperManager.FLAG_SYSTEM != 0 && paper.key != null) Paper.call(app, paper.key)
            android.os.Handler(mainLooper).post {
                Toast.makeText(app, app.str(if (done) R.string.wallpaper_done else R.string.theme_wallpaper_failed), Toast.LENGTH_SHORT).show()
                if (isDestroyed || stage !== v) return@post
                if (!done) { wayBox?.visibility = View.VISIBLE; handle?.visibility = View.VISIBLE; return@post }
                // Android takes a moment to change what is behind.
                v.animate().alpha(0f).setStartDelay(look.ms(400)).setDuration(look.ms(300)).withEndAction { if (stage === v) endPreview() }
            }
        }
    }

    private fun wear(c: Choice) {
        val themes = Themes(app)
        try { themes.use(c) } catch (e: java.io.IOException) { return toast(str(R.string.import_stopped, e.message.orEmpty())) }
        toast(str(R.string.theme_applied)); Themes.trying = null
        if (c.wallpaper) themes.hang(c, ::startActivity, ::hung)
    }
    private fun hung(ok: Boolean) { if (!ok && !isDestroyed) toast(str(R.string.theme_wallpaper_failed)) }
    private fun endPreview() {
        if (wayBack == null) return
        app.backdrop.away = false; app.backdrop.stand(null)
        root.removeView(wayBox); stage?.let(root::removeView); film?.let(root::removeView); film = null; handle?.let(root::removeView); wayBack = null; wayBox = null; stage = null; handle = null; Paper.trying = null
        // The end of a theme's trial makes everything anew by itself.
        val themes = Themes(app); if (themes.onTrial) Wall.stands(null) else standIn(null)
        themes.endTrial()
    }

    private var undoBar: View? = null
    private var afterUndo: (() -> Unit)? = null
    private val undoTimeout = Runnable { endUndo() }

    private fun offerUndo(words: String, back: () -> Unit, done: () -> Unit) {
        afterUndo = done
        undoBar = undoBar(this, words) { back(); endUndo(); refresh(); previews?.let { v -> v.post(v::fill) }
        }.also { root.addView(it, FrameLayout.LayoutParams(MATCH, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply { setMargins(insets.left + dp(16), 0, insets.right + dp(16), insets.bottom + dp(16)) }) }
        root.postDelayed(undoTimeout, UNDO_TIME)
    }

    private fun endUndo() {
        root.removeCallbacks(undoTimeout)
        undoBar?.let(root::removeView); undoBar = null
        afterUndo?.let { afterUndo = null; it() }
    }

    private fun editItem(shown: Item) = app.store.owner(shown).let { item -> val now = nameOf(item); var icon = item.icon; var own = item.customIcon; val group = groupOf(item); var sorted = group?.sorted ?: item.sorted; editor(now.ifEmpty { str(R.string.edit) }, item.type == ItemType.FOLDER, item,
        look = { if (item.type == ItemType.FOLDER) pictureOf(item, ownIcon(item, icon.takeIf { own })) else app.icons.of(item.copy(icon = icon, customIcon = own)) },
        name = { n -> if (n.isEmpty()) { item.customTitle = false } else if (n != now) { item.title = n; item.customTitle = true } }, icon = { b -> icon = b; own = b != null },
        groups = if (item.type == ItemType.FOLDER) ({ linkFolder(item) }) else (item.target as? Launchable.App)?.takeIf { app.apps.find(it) != null }?.let { t -> { chooseGroups(t) } }, sort = if (item.type == ItemType.FOLDER) sorted to { on -> sorted = on } else null, pkg = (item.target as? Launchable.App)?.let(app.apps::find)?.component?.packageName,
        original = (item.target as? Launchable.App)?.let { app.apps.find(it)?.original ?: app.store.nameOf(it.component.packageName) },
        of = item.target.let { t -> when (t) { is Launchable.App -> t.component; is Launchable.Shortcut -> android.content.ComponentName(t.pkg, t.activity?.takeIf { it.isNotEmpty() } ?: PickerActivity.ANY); is Launchable.Launch -> t.intent.component ?: t.intent.`package`?.let { android.content.ComponentName(it, PickerActivity.ANY) }; else -> null } }, had = icon.takeIf { own }) {
        item.icon = icon; item.customIcon = own; if (group == null) item.sorted = sorted else if (group.sorted != sorted) { group.sorted = sorted; app.store.save(group) }; app.store.save(item); refresh()
    } }

    /** The same for a drawer folder. Its apps, its place in the list and the like have a page of their own. */
    private fun editFolder(g: Group) {
        val item = drawer.groupItem(g); var title = g.title; var icon = g.icon; var sorted = g.sorted
        editor(g.title, false, null, look = { pictureOf(item, icon?.let(app.icons::picked)) }, name = { n -> if (n.isNotEmpty()) title = n }, icon = { icon = it }, groups = { nestGroup(g) }, sort = sorted to { on -> sorted = on }, inside = { editGroup(g) }, had = icon) {
            g.title = title; g.icon = icon; g.sorted = sorted; app.store.save(g); refresh()
        }
    }

    /** A folder as it looks on the home screen, with an icon of its [own] or a preview of what is in it. */
    private fun pictureOf(folder: Item, own: Bitmap?): Bitmap {
        val v = iconFor(folder, look.desktop(this)); v.badge = 0; v.icon = own
        // Its own background may let so much through that it would not be seen in a window.
        v.folderLook = v.folderLook?.run { colored(androidx.core.graphics.ColorUtils.compositeColors(color, 0xFF6B7488.toInt())) }
        val n = dp(200); val exact = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        v.measure(exact, exact); v.layout(0, 0, n, n)
        val b = v.iconBounds()
        return createBitmap(b.width().toInt().coerceAtLeast(1), b.height().toInt().coerceAtLeast(1)).also { Canvas(it).apply { translate(-b.left, -b.top) }.let(v::draw) }
    }

    private fun choose(title: String, names: List<String>, on: BooleanArray, empty: String, done: () -> Unit) {
        val b = Card(this).setTitle(title)
        if (names.isEmpty()) b.setMessage(empty).setPositiveButton(android.R.string.ok, null).show()
        else {
            val all = names.map { Choice(it, sign = R.drawable.ic_folder) }; val ticked = all.filterIndexed { i, _ -> on[i] }.toMutableSet()
            b.setView(ChoiceList(b.context, all, str(R.string.search), ticked)).setPositiveButton(str(R.string.done)) { _, _ -> all.forEachIndexed { i, x -> on[i] = x in ticked }; done(); later() }.setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    /** Puts one home folder inside any number of others. Its contents stay shared between all of them. */
    private fun linkFolder(item: Item) {
        val s = app.store; val o = s.owner(item)
        fun into(f: Item) = s.placesOf(o).filter { it.container == f.id }
        val able = s.items.filter { it.type == ItemType.FOLDER && it.link == 0L && it !== o && !s.wouldLoop(o, it) }
        val on = BooleanArray(able.size) { into(able[it]).isNotEmpty() }
        choose(str(R.string.show_folder_in, o.title.ifEmpty { str(R.string.folder_word) }), able.map { it.title.ifEmpty { str(R.string.unnamed_folder) } }, on, str(R.string.no_folders_home)) {
            able.forEachIndexed { i, f ->
                val there = into(f)
                // Two choices made together can form a loop that neither would alone, so check again.
                if (on[i] && there.isEmpty() && !s.wouldLoop(o, f)) file(Item(type = ItemType.FOLDER, title = o.title, link = o.id), f)
                else if (!on[i]) there.forEach { x -> if (s.placesOf(x).size > 1) s.delete(x) else toast(str(R.string.only_place)) }
            }
        }
    }

    /** The same for a drawer folder, which may also be shown in tabs. */
    private fun nestGroup(g: Group) {
        val s = app.store
        val able = app.shownGroups().filter { it.type != GroupType.ALL_APPS && !GroupTree(s.groups).wouldLoop(it.id, g.id) }
        val b = Card(this).setTitle(str(R.string.show_folder_in, g.title))
        val main = s.groups.firstOrNull { it.type == GroupType.ALL_APPS } ?: Group(-1, str(R.string.apps), GroupType.ALL_APPS, Int.MIN_VALUE)
        fun holds(p: Group) = p !== main && (p.type == GroupType.FOLDER || p.hideFromAll)
        val inMain = app.inMain(g)
        // Going into a folder takes it off the main list, where it can be put back.
        val (list, result) = GroupPicker.list(b.context, listOf(main) + able, then = { p, on, ticked, tick ->
            if (holds(p) && (on || ticked.none(::holds))) tick(main, !on)
        }, make = ::newGroup) { if (it === main) inMain else g.ref in it.apps }
        b.setView(list).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.done)) { _, _ ->
            val ticks = result(); ticks.forEach { (p, _) -> if (p.id == 0L) { s.save(p); app.forgetPlace(p) } }
            for ((p, on) in ticks) if (p !== main) {
                // Two choices made together can form a loop that neither would alone, so check again.
                if (on && g.ref !in p.apps && !GroupTree(s.groups).wouldLoop(p.id, g.id)) { p.apps += g.ref; s.save(p) }
                else if (!on && g.ref in p.apps) { p.apps -= g.ref; s.save(p) }
            }
            val show = ticks.first { it.first === main }.second
            if (show) app.prefs[P.drawerHide] = app.prefs[P.drawerHide] - g.ref
            if (!show && inMain && app.shownGroups().none { g.ref in it.apps }) toast(str(R.string.only_place))
            val keep = app.prefs[P.drawerKeep]; val away = app.prefs[P.drawerAway]
            app.prefs[P.drawerKeep] = if (show && s.groups.any { holds(it) && g.ref in it.apps }) keep + g.ref else keep - g.ref
            app.prefs[P.drawerAway] = if (show) away - g.ref else away + g.ref
            later()
        }.show()
    }

    /** Changes made in the drawer apply to the app everywhere. */
    private fun editApp(item: Item) {
        val t = item.target as? Launchable.App ?: return
        val e = app.apps.find(t); val key = e?.key ?: keyOf(t)
        var title = app.store.overrides[key]?.title; var icon = app.store.overrides[key]?.icon
        val own = e?.original ?: app.store.nameOf(t.component.packageName)
        val wentOn = key !in app.prefs[P.fillNot]; var goesOn = wentOn
        val more: ((EditCard) -> Unit)? = if (e != null && app.icons.continues(e)) { c -> c.switch(str(R.string.fill), wentOn) { goesOn = it; c.show() } } else null
        editor(e?.label ?: item.title, false, null, look = { app.icons.picked(item, t, icon, goesOn) }, name = { n -> title = n.takeIf { it.isNotEmpty() && it != own } }, icon = { icon = it }, groups = { chooseGroups(t) }, pkg = e?.component?.packageName, original = own, of = t.component, more = more, had = icon) {
            if (goesOn != wentOn) app.prefs[P.fillNot] = app.prefs[P.fillNot].let { if (goesOn) it - key else it + key }
            app.store.setOverride(AppOverride(key, title, icon)); app.icons.forget(t.component.packageName); app.apps.renamed(key); rebuild()
        }
    }

    private fun editor(title: String, isFolder: Boolean, item: Item?, look: () -> Bitmap?, name: (String) -> Unit, icon: (ByteArray?) -> Unit, groups: (() -> Unit)? = null, /** Whether a folder goes by name, and what changes that. */ sort: Pair<Boolean, (Boolean) -> Unit>? = null, pkg: String? = null, original: String? = null, /** The app that it is about, or that it belongs to. */ of: android.content.ComponentName? = null, inside: (() -> Unit)? = null, more: ((EditCard) -> Unit)? = null, /** The icon the user has chosen before, if any. */ had: ByteArray? = null, save: () -> Unit) {
        var chosen = had
        val card = Card(this); val e = EditCard(card); e.look = look
        fun changeIcon() = startForResult(PickerActivity.icon(this, of, chosen)) { c, d ->
            // The weather may not be known yet. Once it is, the icon in the window changes along with the others.
            if (c == RESULT_OK) { chosen = d?.getByteArrayExtra(PickerActivity.RESULT_ICON); icon(chosen); e.show(); app.icons.tick() }
        }
        val field = e.head(title.takeIf { item == null || item.title.isNotEmpty() }.orEmpty(), original, change = ::changeIcon)
        e.row(R.drawable.ic_picture, str(R.string.change_icon)) { changeIcon() }
        groups?.let { g -> e.row(R.drawable.ic_folders, str(if (app.prefs[P.drawerTabs]) R.string.menu_folders_and_tabs else R.string.folders)) { g() } }
        var dialog: android.app.Dialog? = null
        // That page changes the same folder, so what was entered here is kept first.
        inside?.let { open -> e.row(R.drawable.ic_page_drawer, str(R.string.folder_contents)) { (dialog as? android.app.AlertDialog)?.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.performClick(); open() } }
        pkg?.let { n -> e.row(R.drawable.ic_bell, str(R.string.notification_settings)) { actions.notificationSettings(n) } }
        more?.invoke(e)
        var up = item?.swipeUp; var down = item?.swipeDown; var toOpen = item?.swipeToOpen ?: false
        if (item != null) {
            fun pick(title: Int, now: Launchable?, set: (Launchable?) -> Unit, value: TextView) =
                startForResult(PickerActivity.target(this, str(title), now?.serialize())) { c, d ->
                    if (c == RESULT_OK) Launchable.parse(d?.getStringExtra(PickerActivity.RESULT_TARGET)).let { set(it); value.text = PickerActivity.describe(this, it) }
                }
            e.apart()
            e.row(R.drawable.ic_swipe_up, str(R.string.gesture_swipe_up), PickerActivity.describe(this, up)) { v -> pick(R.string.gesture_swipe_up, up, { up = it }, v) }
            e.row(R.drawable.ic_swipe_down, str(R.string.gesture_swipe_down), PickerActivity.describe(this, down)) { v -> pick(R.string.gesture_swipe_down, down, { down = it }, v) }
            if (isFolder) e.switch(str(R.string.folder_tap_first), toOpen) { toOpen = it }
        } else if (sort != null) e.apart()
        sort?.let { (on, set) -> e.switch(str(R.string.sort_by_name), on, set = set) }
        card.setView(e.view).setPositiveButton(str(R.string.done)) { _, _ ->
            name(field.text.toString().trim())
            item?.let { it.swipeUp = up; it.swipeDown = down; it.swipeToOpen = toOpen }
            save()
        }.setNegativeButton(android.R.string.cancel, null).show().also { d -> dialog = d; editing = e; d.setOnDismissListener { if (editing === e) editing = null; root.post { if (dirty && inFront && this.card?.isShowing != true) rebuild() } } }.window?.setTitle(str(R.string.edit)) // It is read out, though not shown.
    }

    class Spot(val layout: CellLayout, val container: Long, val screen: Int)

    private fun spotAt(x: Float, y: Float): Spot? {
        fun hit(v: View) = v.isAttachedToWindow && boundsInRoot(v).contains(x.toInt(), y.toInt())
        return when {
            dock.isShown && hit(dock) -> (dock.getChildAt(dock.page) as? CellLayout)?.let { Spot(it, Box.DOCK, dock.page) }
            hit(workspace) -> (workspace.getChildAt(workspace.page) as? CellLayout)?.let { Spot(it, Box.DESKTOP, workspace.page) }
            else -> null
        }
    }

    /** Something that is held over the drawer folders that are open: the one it comes from, and what that calls it. */
    class Taken(val from: Long, val key: String)

    /** Puts what was [taken] from a drawer folder where the finger is in the one that is open now, or into a folder in there. */
    private fun sort(taken: Taken, item: Item, x: Float, y: Float) {
        val s = app.store; val f = folder ?: return; val to = s.groups.firstOrNull { it.id == f.group?.id } ?: return; val from = s.groups.firstOrNull { it.id == taken.from } ?: return
        val key = taken.key; val id = Group.refId(key); val tree = GroupTree(s.groups); val hit = root.into
        // Two apps become a folder in this one. The main list goes on as it was.
        if (hit != null && hit.type != ItemType.FOLDER) {
            val with = f.keyOf(hit) ?: return
            val n = Group(0, str(R.string.unnamed_folder), GroupType.FOLDER, (s.groups.maxOfOrNull { it.order } ?: 0) + 1, hideFromAll = to.hideFromAll, apps = listOf(with, key)); s.save(n); app.forgetPlace(n)
            if (from !== to) { from.apps -= key; s.save(from) }
            to.apps = (to.apps - key).map { if (it == with) n.ref else it }; s.save(to); return
        }
        val sub = hit?.let(::groupOf)
        val end = sub ?: to
        if (sub != null) { if (key !in sub.apps) sub.apps += key }
        else {
            val at = f.indexAt(x, y, item) ?: return; if (id != null && from !== to && tree.wouldLoop(to.id, id)) return
            to.apps = if (to.sorted) (to.apps + key).distinct() else Group.arranged(to.apps, (f.keys - key).toMutableList().apply { add(at.coerceAtMost(size), key) })
        }
        if (from !== end) { from.apps -= key; s.save(from) }
        s.save(end)
    }

    /** A new folder in the place of [hit], which is now in it. */
    private fun folderWith(hit: Item) = Item(type = ItemType.FOLDER, container = hit.container, screen = hit.screen, x = hit.x, y = hit.y, side = hit.side, rank = hit.rank).also { n ->
        app.store.save(n); hit.container = n.id; hit.rank = 0; app.store.save(hit)
    }

    /** Whether [hit], which is in the folder [f], can take [item] in, or become a folder with it. Of only two apps in a folder, that would just be the same folder again. */
    private fun takes(f: FolderWindow, hit: Item, item: Item): Boolean {
        val taken = root.taken
        if (taken != null) {
            val id = Group.refId(taken.key)
            return if (hit.type == ItemType.FOLDER) groupOf(hit)?.let { id == null || !GroupTree(app.store.groups).wouldLoop(it.id, id) } == true else id == null && !offered(hit) && f.besides(item) > 1
        }
        if (item.type != ItemType.ITEM && item.type != ItemType.FOLDER) return false
        return if (hit.type == ItemType.FOLDER) hit.link >= 0 && !app.store.wouldLoop(item, hit) else item.type == ItemType.ITEM && hit.type == ItemType.ITEM && f.besides(item) > 1
    }

    /** Places [item] at a drop point. Returns false if there is no room. */
    private fun drop(item: Item, x: Float, y: Float): Boolean {
        val s = app.store
        root.taken?.let { sort(it, item, x, y); return true }
        folder?.let { f ->
            val into = f.folder ?: return@let
            val i = f.indexAt(x, y, item) ?: return@let
            if (item.type == ItemType.WIDGET || item.type == ItemType.SEARCH_BAR || s.wouldLoop(item, into)) return false
            val old = s.parent(item)
            val sub = root.into
            if (sub != null) file(item, if (sub.type == ItemType.FOLDER) sub else folderWith(sub))
            else if (into.sorted) { if (old !== into) file(item, into) }
            else {
                item.container = into.id; item.screen = 0
                val order = s.folderItems(into).filter { it !== item }.toMutableList().apply { add(i.coerceAtMost(size), item) }
                order.forEachIndexed { n, it -> it.rank = n; s.save(it) }
            }
            if (old != null && old !== s.parent(item)) s.tidyFolder(old)
            return true
        }
        val spot = spotAt(x, y) ?: return false
        val old = s.parent(item)
        val hit = folderTarget(spot, item, x, y)
        if (hit != null) {
            val f = if (hit.type == ItemType.FOLDER) hit else folderWith(hit)
            file(item, f)
            if (old != null && old !== f) s.tidyFolder(old)
            return true
        }
        val plan = plan(spot, item, x, y) ?: return false
        plan.moves.forEach { (i, to) -> i.x = to.first; i.y = to.second; s.save(i) }
        item.container = spot.container; item.screen = spot.screen; item.x = plan.x; item.y = plan.y
        s.save(item)
        old?.let(s::tidyFolder)
        return true
    }

    /** Where something would land, and what has to move aside for it. */
    class Plan(val x: Float, val y: Float, val moves: Map<Item, Pair<Float, Float>>)

    private fun refuses(spot: Spot, item: Item) = spot.container == Box.DOCK && (item.w > 1 || item.h > 1 || item.type == ItemType.WIDGET || item.type == ItemType.SEARCH_BAR)
    private fun at(spot: Spot, x: Float, y: Float) = boundsInRoot(spot.layout).let { spot.layout.at(x - it.left, y - it.top) }
    private fun others(spot: Spot, item: Item) = app.store.inBox(spot.container, spot.screen).filter { it !== item }

    /** The icon or folder that [item] would be filed with: the finger is on its middle, and it can take the item. */
    private fun folderTarget(spot: Spot, item: Item, x: Float, y: Float): Item? {
        if (item.type != ItemType.ITEM && item.type != ItemType.FOLDER || refuses(spot, item) || root.madeRoomAt(spot, x, y)) return null
        val (px, py) = at(spot, x, y)
        return others(spot, item).firstOrNull { it.type != ItemType.WIDGET && it.type != ItemType.SEARCH_BAR && abs(px - it.x - it.w / 2) < .3f && abs(py - it.y - it.h / 2) < .3f }
            // A folder dropped on another folder goes inside it.
            ?.takeIf { hit -> (item.type == ItemType.ITEM || hit.type == ItemType.FOLDER) && hit.link >= 0 && !app.store.wouldLoop(item, hit) }
    }

    private fun plan(spot: Spot, item: Item, x: Float, y: Float): Plan? {
        if (refuses(spot, item)) return null
        val c = spot.layout; val dockDrop = spot.container == Box.DOCK
        val (px, py) = at(spot, x, y)
        val step = if (app.prefs[P.subgrid] && !dockDrop) .5f else 1f
        fun snap(v: Float, most: Float) = (Math.round(v / step) * step).coerceIn(0f, maxOf(0f, most))
        val tx = snap(px - item.w / 2, c.cols - item.w); val ty = if (dockDrop) 0f else snap(py - item.h / 2, c.rows - item.h)
        if (item.w > c.cols || item.h > c.rows) return null
        if (app.prefs[P.overlapWidgets] && !dockDrop) return Plan(tx, ty, emptyMap())
        val here = others(spot, item)
        Grid.makeRoom(here, tx, ty, item.w, item.h, c.cols, c.rows, step)?.let { return Plan(tx, ty, it) }
        return Grid.nearest(here, item.w, item.h, c.cols, c.rows, tx, ty, step)?.let { Plan(it.first, it.second, emptyMap()) }
    }

    /** Adds [item] at the end of folder [into]. */
    private fun file(item: Item, into: Item) {
        item.rank = app.store.folderItems(into).filter { it !== item }.size; item.container = app.store.owner(into).id; item.screen = 0
        app.store.save(item)
    }

    /** Asks what a new folder or tab of the drawer is called. It is not saved here. */
    fun addGroup() = newGroup { app.store.save(it); app.forgetPlace(it); later() }
    private fun newGroup(then: (Group) -> Unit) {
        val card = Card(this); val e = EditCard(card); var type = GroupType.FOLDER
        val field = e.head("", null, R.string.name_hint) {}
        val tabs = app.prefs[P.drawerTabs]
        val kinds = listOf(GroupType.FOLDER, GroupType.TAB); if (tabs) e.oneOf(listOf(R.drawable.ic_folder to str(R.string.a_folder), R.drawable.ic_tab to str(R.string.a_tab)), 0) { type = kinds[it] }
        card.setView(e.view).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.add)) { _, _ ->
            then(Group(0, field.text.toString().trim().ifEmpty { str(R.string.unnamed) }, type, (app.store.groups.maxOfOrNull { it.order } ?: 0) + 1, hideFromAll = type == GroupType.FOLDER))
        }.show().window?.setTitle(str(if (tabs) R.string.new_folder_or_tab else R.string.add_folder))
    }

    /** An app can be in any number of drawer folders and tabs at once. */
    private fun chooseGroups(t: Launchable.App) {
        val s = app.store; val here = app.apps.find(t); val key = here?.key ?: keyOf(t)
        // A group may know the app by an activity it no longer has.
        fun same(k: String) = k == key || Group.refId(k) == null && here != null && app.apps.find(k) === here
        fun hides(g: Group) = g.type != GroupType.ALL_APPS && g.hideFromAll
        val main = s.groups.firstOrNull { it.type == GroupType.ALL_APPS } ?: Group(-1, str(R.string.apps), GroupType.ALL_APPS, Int.MIN_VALUE)
        val tabs = app.prefs[P.drawerTabs]; val others = app.shownGroups().filter { it.type != GroupType.ALL_APPS }
        val groups = (if (here != null) listOf(main) else emptyList()) + others
        val inMain = key !in s.hidden && (key in app.prefs[P.drawerKeep] || others.none { hides(it) && it.apps.any(::same) })
        val b = Card(this).setTitle(str(if (tabs) R.string.menu_folders_and_tabs else R.string.folders)).setNeutralButton(str(R.string.manage)) { _, _ -> startActivity(Intent(this, GroupsActivity::class.java)) }
        // A folder that hides its apps from the main list takes the tick off there too, where it can be put back.
        val (list, result) = GroupPicker.list(b.context, groups, then = { g, on, ticked, tick ->
            if (here != null && hides(g) && (on || ticked.none(::hides))) tick(main, !on)
        }, make = ::newGroup) { if (it === main) inMain else it.apps.any(::same) }
        b.setView(list).setPositiveButton(str(R.string.done)) { _, _ ->
            val ticks = result(); ticks.forEach { (g, _) -> if (g.id == 0L) { s.save(g); app.forgetPlace(g) } }
            for ((g, on) in ticks) if (g !== main && on != g.apps.any(::same)) { g.apps = if (on) g.apps + key else g.apps.filterNot(::same); s.save(g) }
            ticks.firstOrNull { it.first === main }?.second?.let { show ->
                val held = ticks.any { (g, on) -> on && hides(g) }
                if (show || !held) s.setHidden(key, !show)
                app.prefs[P.drawerKeep] = if (show && held) app.prefs[P.drawerKeep] + key else app.prefs[P.drawerKeep] - key
            }
            later()
        }.show()
    }

    private fun newApp(e: AppEntry) {
        val p = app.prefs; val s = app.store
        if (p[P.drawerSmart]) { SmartFolders.file(app, e); app.changed() }
        if (!p[P.autoAddApps] || s.items.any { (it.target as? Launchable.App)?.component == e.component }) return
        addToHome(Item(target = e.target, title = e.label, profile = e.profile))
    }

    private fun addToHome(item: Item) { app.store.place(item, app.prefs, app.prefs[P.defaultPage]); app.changed() }

    /** Topmost view. Once a drag is armed it takes over the touch from the views below. */
    @SuppressLint("ViewConstructor")
    inner class DragRoot : FrameLayout(this@LauncherActivity) {
        /** Draws what lies behind [v] the way it is seen now, which may be grey, out of focus or fading. [size]: how large that is worked out. */
        fun behind(v: View, c: Canvas, size: Float) {
            val top = generateSequence(v) { it.parent as? View }.firstOrNull { it.parent === this } ?: return
            again = size; try { for (i in 0 until indexOfChild(top)) getChildAt(i).let { if (it.visibility == VISIBLE && it.alpha > 0) drawChild(c, it, drawingTime) } } finally { again = 0f }
        }
        /** While it draws what is seen through glass, rather than the screen itself: how large. Otherwise 0. */
        private var again = 0f

        /** The folder that has the screen come apart, where, and how far its halves have moved up and down. */
        private var splits: FolderWindow? = null; private var cut = 0f; private var up = 0f; private var down = 0f
        internal fun split(f: FolderWindow, cut: Int, up: Float, down: Float) { splits = f; app.backdrop.split = this; this.cut = cut.toFloat(); this.up = up; this.down = down; invalidate() }
        internal fun whole(f: FolderWindow) { if (splits === f) { splits = null; app.backdrop.split = null; up = 0f; down = 0f; invalidate() } }
        /** Draws [what] in two halves, as far apart as they are. */
        private fun halves(c: Canvas, what: () -> Unit) {
            val w = width.toFloat(); val h = height.toFloat()
            c.save(); c.clipRect(0f, 0f, w, cut - up); c.translate(0f, -up); what(); c.restore()
            c.save(); c.clipRect(0f, cut + down, w, h); c.translate(0f, down); what(); c.restore()
        }
        override fun dispatchDraw(c: Canvas) {
            // The wallpaper comes apart too if it is known. Otherwise only what lies on it does, as Android draws it behind this window.
            if (splits != null && up + down > 0) halves(c) { app.backdrop.paint(c, this) }
            super.dispatchDraw(c)
        }
        override fun drawChild(c: Canvas, v: View, time: Long): Boolean {
            val f = splits; if (f == null || up + down == 0f || v is FolderWindow || indexOfChild(v) > indexOfChild(f)) return one(c, v, time)
            var more = false; halves(c) { more = one(c, v, time) or more }; return more
        }
        private fun one(c: Canvas, v: View, time: Long): Boolean = (if (android.os.Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated) soft(v, c, time) else null) ?: super.drawChild(c, v, time)

        /** A view out of focus, on the screen and as seen through glass: how far it is, and how large it is drawn. */
        @androidx.annotation.RequiresApi(31) private inner class Soft { val node = android.graphics.RenderNode("soft"); var r = 0f; var k = 0f }
        private val softs = java.util.WeakHashMap<View, Array<Any?>>()
        /**
         * Draws [v] out of focus, or gives null if it is not. The further it is, the fewer points of the screen are needed for that, so it is worked out small
         * and drawn large. As an effect of the view itself, Android would work out all points, and once more for each piece of glass it is behind, at every frame.
         */
        @androidx.annotation.RequiresApi(31) private fun soft(v: View, c: Canvas, time: Long): Boolean? {
            val r = blurred[v] ?: 0f; if (r <= .5f) return null
            val k = Backdrop.fewer(r).let { if (again > 0) minOf(it, again) else it }; val at = if (again > 0) 1 else 0
            val s = softs.getOrPut(v) { arrayOfNulls(2) }.let { a -> a[at] ?: Soft().also { a[at] = it } } as Soft; val w = kotlin.math.ceil(width * k).toInt(); val h = kotlin.math.ceil(height * k).toInt()
            s.node.setPosition(0, 0, w, h); val to = s.node.beginRecording(w, h)
            val more = try { to.scale(k, k); super.drawChild(to, v, time) } finally { s.node.endRecording() }
            // With the same effect as before, Android does not work it out again if nothing else has changed.
            if (s.r != r || s.k != k) { s.r = r; s.k = k; s.node.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(r * k, r * k, android.graphics.Shader.TileMode.CLAMP)) }
            c.save(); c.scale(1 / k, 1 / k); c.drawRenderNode(s.node); c.restore(); return more
        }

        var lastX = 0f; private set
        var lastY = 0f; private set
        var dragging = false; private set
        private var item: Item? = null
        private var source: View? = null
        private var isNew = false
        /** Set for as long as something from a drawer folder stays in there, or in one around it. */
        var taken: Taken? = null; private set
        private var downX = 0f
        private var downY = 0f
        private var wiggle: android.animation.ValueAnimator? = null
        private var armedX = 0f
        private var armedY = 0f
        private var shadow: ImageView? = null
        /** The layers of what is held, which lag behind the finger. */
        private var sway: Sway? = null; internal val sways get() = sway != null
        private var swayX = 0f
        private var swayY = 0f
        private fun sways(i: Item, v: IconView, at: View) {
            val e = (i.target as? Launchable.App)?.let(app.apps::find) ?: return; val icon = v.icon ?: return
            swayX = lastX; swayY = lastY
            if (app.prefs[P.iconParallax] && look.ms(100) > 0) app.icons.depth(e, icon, i.icon.takeIf { i.customIcon }) { d -> if (d != null && shadow === at) { sway = Sway(at, d).also { it.held = true }; at.invalidate() } }
        }
        /** It goes on swinging where it was put. */
        private fun lands(i: Item, from: Sway) {
            val v = iconViews.entries.firstOrNull { (v, x) -> v.isShown && (x === i || x.id == i.id && i.id != 0L) }?.key ?: return
            var mine: Sway? = null; v.sway = Sway(v, from.depth) { if (v.sway === mine) v.sway = null }.also { mine = it; it.from(from); it.land() }
        }
        private var bar: LinearLayout? = null
        private var swallow = false
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val edge = Runnable { edgeFlip() }
        private var edgeSide = 0

        /** What the page under the finger is showing: where the drop would land, and which icons have moved aside. */
        private var plan: Plan? = null
        private var planOn: Spot? = null
        private var made = false
        private var restX = 0f
        private var restY = 0f
        private val makeRoom = Runnable { val p = plan; if (p != null) { made = p.moves.isNotEmpty(); show(p.moves) } }
        private fun mark() = plan?.let { p -> item?.let { RectF(p.x, p.y, p.x + it.w, p.y + it.h) } }
        private fun show(moves: Map<Item, Pair<Float, Float>>) { planOn?.layout?.preview(moves, mark(), look.ms(180)) }

        /** True while icons have moved out of this cell, so the finger is on the gap and not on what used to be there. */
        fun madeRoomAt(spot: Spot, x: Float, y: Float) = made && planOn?.layout === spot.layout && item?.let { i -> plan(spot, i, x, y) }?.let { it.x == plan?.x && it.y == plan?.y } == true

        /** What would take in the thing that is held if it were let go now: a folder, or an app that becomes one with it. */
        var into: Item? = null; private set
        private var aimed: IconView? = null
        private fun aim(at: Item?, v: IconView?) {
            if (at != null || into != null) { near = null; removeCallbacks(rest) }
            if (at === into && v === aimed) return
            val shape = app.prefs.shape(P.folderIconShape); aimed?.open(false, shape, look.ms(140)); into = at; aimed = v; v?.open(true, shape, look.ms(160))
            shadow?.animate()?.scaleX(lift * if (at != null) .6f else 1f)?.scaleY(lift * if (at != null) .6f else 1f)?.setDuration(look.ms(140))?.start()
            if (at != null) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        /** The app in a folder that the finger has come to, and what happens if it stays there. */
        private var near: Item? = null
        private val rest = Runnable { val n = near; if (dragging && n != null) aim(n, folder?.viewOf(n)) }
        /** How large what is held is drawn. */
        private var lift = 1f

        private fun hover(x: Float, y: Float) {
            val i = item ?: return
            val f = folder
            if (f != null && (f.folder != null || taken != null)) {
                val over = f.itemAt(x, y)?.takeIf { it !== i && takes(f, it, i) }
                if (over?.type == ItemType.FOLDER) aim(over, f.viewOf(over))
                else if (over == null || over !== into) {
                    aim(null, null)
                    // Passing over an app sorts. Only once the finger stays on one, the two are to become a folder.
                    if (over !== near) { near = over; removeCallbacks(rest); if (over != null) postDelayed(rest, 400) }
                }
                // What the finger is on stays there.
                if (over == null) f.makeWay(if (f.sorted) null else f.indexAt(x, y, i), i, look.ms(180))
                return leave()
            }
            val spot = if (bar?.let { boundsInRoot(it).contains(x.toInt(), y.toInt()) } == true) null else spotAt(x, y)
            val hit = spot?.let { folderTarget(it, i, x, y) }
            aim(hit, hit?.let { h -> spot.layout.let { c -> (0 until c.childCount).map(c::getChildAt) }.firstOrNull { (it.layoutParams as CellLayout.Params).item === h } as? IconView })
            val next = spot?.takeIf { hit == null }?.let { plan(it, i, x, y) }
            if (spot == null || next == null) return leave()
            if (planOn?.layout === spot.layout && plan?.x == next.x && plan?.y == next.y) {
                // Still on its way, perhaps to the middle of the icon to make a folder: start waiting again.
                if (!made && next.moves.isNotEmpty() && hypot(x - restX, y - restY) > slop / 2f) { restX = x; restY = y; removeCallbacks(makeRoom); postDelayed(makeRoom, 220) }
                return
            }
            leave()
            plan = next; planOn = spot; restX = x; restY = y
            show(emptyMap())
            // Only once the finger rests there, so that icons do not scatter as it passes over them.
            if (next.moves.isNotEmpty()) postDelayed(makeRoom, 220)
        }

        private fun leave() {
            removeCallbacks(makeRoom)
            plan = null; made = false
            show(emptyMap()); planOn = null
        }

        /** A finger is down. Redrawing now would take away the icon it holds, so that waits until it lifts. */
        var touched = false
            private set

        fun arm(i: Item, v: View, fromDrawer: Boolean) { item = i; source = v; isNew = fromDrawer; armedX = lastX; armedY = lastY }

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            // Whatever the finger is about to bring up: its clocks are drawn by then.
            if (e.actionMasked == MotionEvent.ACTION_DOWN) app.icons.behind().let { if (it.isNotEmpty()) app.icons.tick(only = it) }
            lastX = e.x; lastY = e.y
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { shot.stop(); touched = true; downX = e.x; downY = e.y }
            else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                touched = false
                // A tap beside a dock that slid in sends it away again.
                if (dockOut && item == null && hypot(e.x - downX, e.y - downY) < slop && !boundsInRoot(dock).contains(e.x.toInt(), e.y.toInt())) post { showDock(false) }
                // After what the finger did has been dealt with.
                if (dirty) post { if (dirty && inFront && !touched && folders.isEmpty() && !drawer.isOpen) rebuild() }
            }
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                swallow = false
                popup?.let { if (!boundsInRoot(it).contains(e.x.toInt(), e.y.toInt())) { closePopup(); swallow = true } }
            }
            if (swallow) return true
            if (item == null) return super.dispatchTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && hypot(e.x - armedX, e.y - armedY) > slop * 1.5f) start(e)
                    if (dragging) moved(e.x, e.y)
                }
                MotionEvent.ACTION_UP -> if (dragging) finish(e.x, e.y) else { cancelBelow(e); reset() }
                MotionEvent.ACTION_CANCEL -> { cancelBelow(e); reset(); rebuild() }
            }
            return true
        }

        private fun cancelBelow(e: MotionEvent) { val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }; super.dispatchTouchEvent(c); c.recycle() }

        private fun start(e: MotionEvent) {
            val i = item ?: return; val v = source ?: return
            cancelBelow(e); closePopup(now = true); dragging = true
            taken = if (isNew) folder?.let { f -> f.keyOf(i)?.let { Taken(f.group!!.id, it) } } else null; val goes = isNew && taken == null
            if (goes) goHome()
            val b = createBitmap(maxOf(1, v.width), maxOf(1, v.height)).also { Canvas(it).let { c -> if (v is IconView) v.drawAtRest(c) else v.draw(c) } }
            shadow = object : androidx.appcompat.widget.AppCompatImageView(context) {
                override fun onDraw(c: Canvas) { val s = sway; if (s != null && v is IconView) v.drawAtRest(c, layers = s) else super.onDraw(c) }
            }.apply {
                setImageBitmap(b); alpha = .85f; elevation = dp(20).toFloat()
                // As large as it will be on the home screen, and lifted a little towards the finger.
                lift = 1f; if (v is IconView) { lift = if (goes) lifted(v) else LIFT; scaleX = lift; scaleY = lift }
            }.also { addView(it, LayoutParams(b.width, b.height, Gravity.TOP or Gravity.LEFT)) }
            if (v is IconView) sways(i, v, shadow!!)
            v.alpha = if (goes) .25f else 0f
            if (taken == null) wiggles()
            if (!app.prefs[P.dropTargets]) return
            val rows = ArrayList<Pair<String, (Item) -> Unit>>()
            rows += (if (isNew) str(R.string.cancel_drag) else str(R.string.remove)) to { x -> if (!isNew) removeItem(x) }
            (i.target as? Launchable.App)?.let { t -> rows += str(R.string.drag_info) to { actions.appInfo(t) }; rows += str(R.string.menu_uninstall) to { actions.uninstall(t) } }
            // With the phone on its side it would cover the first row and the end of the dock, where things can be dropped too.
            val low = aside; val at = dockAt; val taken = strip?.width ?: if (dockSlides && at.stands) dock.width else 0
            val before = if (at == DockSide.LEFT) insets.left + taken else 0; val after = if (at == DockSide.RIGHT) insets.right + taken else 0
            bar = LinearLayout(context).apply {
                setPadding(if (before > 0) 0 else insets.left, if (low) 0 else insets.top, if (after > 0) 0 else insets.right, 0) // the same side in every language
                setBackgroundColor(if (root.taken != null) 0xF2000000.toInt() else 0x99000000.toInt()) /* The drawer stays, and its tabs are not to be read through this. */; elevation = dp(12).toFloat()
                rows.forEach { (s, act) -> addView(TextView(context).apply { text = s; tag = act; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f }, LinearLayout.LayoutParams(0, if (low) maxOf(insets.top + dp(16), dp(40)) else dp(56), 1f)) }
            }.also { addView(it, LayoutParams(width - before - after, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT).apply { leftMargin = before }) } // the same side in every language
        }

        private fun wiggles() {
            if (app.prefs[P.wiggle] && look.ms(100) > 0) wiggle = android.animation.ValueAnimator.ofFloat(-1f, 1f).apply {
                duration = 130; repeatCount = android.animation.ValueAnimator.INFINITE; repeatMode = android.animation.ValueAnimator.REVERSE
                addUpdateListener { a -> eachIcon { n, icon -> icon.rotation = (a.animatedValue as Float) * if (n % 2 == 0) 1.8f else -1.8f } }; start()
            }
        }

        /** What is held is on its way to the home screen, so all that covers that closes. */
        private fun goHome() { item = item?.copy(id = 0); closeSearch(false); closeWidgets(); drawer.close(); fadeHome(true); if (folder?.folder == null) closeFolders() }
        /** How large something from the drawer is drawn while it is held, for it to be as large as on the home screen. */
        private fun lifted(v: IconView) = LIFT * look.desktop(context).iconSize / v.iconBounds().width()

        /** Goes on through a long folder while the finger is at its edge. */
        private var rolling = false
        private val roll: Runnable = Runnable {
            rolling = false; val f = folder ?: return@Runnable; val way = if (dragging) f.rollAt(lastX, lastY) else 0
            if (way != 0) { f.roll(way); hover(lastX, lastY); rolls(f, 900) }
        }
        private fun rolls(f: FolderWindow, wait: Long) { if (rolling || f.rollAt(lastX, lastY) == 0) return; rolling = true; if (f.turnsPages) postDelayed(roll, wait) else postOnAnimation(roll) }

        private fun moved(x: Float, y: Float) {
            shadow?.let { it.x = x - it.layoutParams.width / 2f; it.y = y - it.layoutParams.height / 2f }
            sway?.push((x - swayX) / look.desktop(context).iconSize, (y - swayY) / look.desktop(context).iconSize); swayX = x; swayY = y
            bar?.let { b -> for (i in 0 until b.childCount) b.getChildAt(i).run { setBackgroundColor(if (boundsInRoot(this).contains(x.toInt(), y.toInt())) 0xCCB3261E.toInt() else 0) } }
            // Leaving an open folder closes it, so the item can go anywhere on the home screen.
            folder?.let { if ((it.folder != null || taken != null) && it.indexAt(x, y, item!!) == null) closeFolder() }
            if (taken != null && folder?.group == null) {
                taken = null; goHome(); wiggles(); bar?.setBackgroundColor(0x99000000.toInt())
                (source as? IconView)?.let(::lifted)?.let { s -> lift = s; shadow?.animate()?.scaleX(s)?.scaleY(s)?.setDuration(look.ms(150)) }
            }
            folder?.let { rolls(it, 550) }
            val near = when (dockAt) { DockSide.RIGHT -> x > width - insets.right - dp(24); DockSide.LEFT -> x < insets.left + dp(24); DockSide.BOTTOM -> y > height - insets.bottom - dp(24) }
            fun left() = boundsInRoot(dock).let { d -> when (dockAt) { DockSide.RIGHT -> x < d.left - dp(96); DockSide.LEFT -> x > d.right + dp(96); DockSide.BOTTOM -> y < d.top - dp(96) } }
            if (dockWaits && near) showDock(true) else if (dockOut && left()) showDock(false)
            hover(x, y)
            // Beside the dock the page ends where that begins.
            val s = strip?.let(::boundsInRoot); val from = if (s != null && dockAt == DockSide.LEFT) s.right.toFloat() else 0f; val end = if (s != null && dockAt == DockSide.RIGHT) s.left.toFloat() else width.toFloat()
            val side = (if (folder != null) 0 else if (x in from..(if (from > 0) from else insets.left.toFloat()) + dp(22)) -1 else if (x in end - dp(22)..end) 1 else 0) * if (rtl) -1 else 1
            if (side != edgeSide) { edgeSide = side; removeCallbacks(edge); if (side != 0) postDelayed(edge, 550) }
        }

        private fun edgeFlip() {
            if (!dragging || edgeSide == 0) return
            if (edgeSide > 0 && workspace.page == workspace.childCount - 1 && !workspace.infinite) {
                // Past the last page: offer an empty one, unless the last page is already empty.
                if (app.store.inBox(Box.DESKTOP, workspace.page).any { it !== item }) {
                    if (!app.store.turned) app.prefs[P.pageCount] = workspace.childCount + 1
                    workspace.addView(CellLayout(context, app.store.cols(app.prefs), app.store.rows(app.prefs)).apply { (workspace.getChildAt(0)).let { setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, it.paddingBottom) } })
                    post { workspace.next() }
                }
            } else if (edgeSide > 0) workspace.next() else workspace.previous()
            postDelayed(edge, 900)
        }

        private fun finish(x: Float, y: Float) {
            val i = item!!
            val zone = bar?.let { b -> (0 until b.childCount).map(b::getChildAt).firstOrNull { boundsInRoot(it).contains(x.toInt(), y.toInt()) } }
            @Suppress("UNCHECKED_CAST")
            if (zone != null) (zone.tag as (Item) -> Unit)(i)
            else if (!drop(i, x, y)) toast(str(R.string.no_room))
            val open = if (zone == null || taken != null) folders.filter { it.folder != null || taken != null } else emptyList()
            val connect = i.takeIf { zone == null && isNew && (it.type == ItemType.WIDGET || Makers.of(context, it) != null) && it.id != 0L }
            val swung = sway; reset()
            // Sorting a folder usually takes more than one move, so it stays open.
            rebuild(open, i); if (swung != null) lands(i, swung)
            connect?.let { if (it.type == ItemType.WIDGET) widgets.connect(it) else widgets.make(it) }
        }

        private fun eachIcon(f: (Int, View) -> Unit) { for (pages in listOf(workspace, dock)) (pages.getChildAt(pages.page) as? ViewGroup)?.let { c -> for (i in 0 until c.childCount) (c.getChildAt(i) as? IconView)?.let { f(i, it) } } }

        private fun reset() {
            wiggle?.cancel(); wiggle = null; if (dragging) eachIcon { _, v -> v.rotation = 0f }
            removeCallbacks(edge); edgeSide = 0; leave(); removeCallbacks(roll); rolling = false; aim(null, null); near = null; removeCallbacks(rest); taken = null
            sway = null; shadow?.let(::removeView); shadow = null; bar?.let(::removeView); bar = null
            source?.alpha = 1f; source = null; item = null; dragging = false
        }
    }

    // ---- System bars, wallpaper and helpers -----------------------------------------------------------------------

    private fun cover(): Int? = if (drawer.isOpen || widgetPanel != null) look.drawer else if (feed is OwnFeed && feed!!.progress > .5f) look.feed else null
    /** What a menu, a folder or the search that opens now lies on, as [Look.seen] takes it: null is the wallpaper. */
    fun ground(): Int? = if (search != null) look.seen(look.search, cover()?.let(look::seen)) else cover()?.let(look::seen).let { if (folders.isEmpty()) it else look.seen(look.thick(look.folder, it), it) }
    fun applyBars() {
        val p = app.prefs
        val c = WindowInsetsControllerCompat(window, root)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        fun bar(hide: Boolean, type: Int) = if (hide) c.hide(type) else c.show(type)
        bar(p[P.hideStatusBar], WindowInsetsCompat.Type.statusBars()); bar(p[P.hideNavBar], WindowInsetsCompat.Type.navigationBars())
        val covering = if (search != null && !p[P.searchWindow]) look.search else cover()
        val dark = when {
            covering != null && Color.alpha(covering) > 127 -> Look.textOn(look.seen(covering)) != Color.WHITE
            p[P.statusDarkIcons] == "ON" -> true
            p[P.statusDarkIcons] == "OFF" || android.os.Build.VERSION.SDK_INT < 31 -> false
            else -> (Wall.colors(this)?.colorHints ?: 0) and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        }
        // Android would otherwise put a grey strip behind the three buttons.
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        c.isAppearanceLightStatusBars = dark; c.isAppearanceLightNavigationBars = dark
        clock()
    }
    private fun clock() { if (inFront) Clock.update(this, true, drawer.isOpen, workspace.page == app.prefs[P.defaultPage]) }

    /** How far the wallpaper has moved at this page, from 0 at its left to 1 at its right, or null if it stays where it is. */
    private fun movedTo(pos: Float): Float? {
        val n = workspace.childCount; if (n < 2 || app.prefs[P.wallpaperScroll] == "OFF") return null
        val f = (pos / (n - 1)).coerceIn(0f, 1f); return if ((app.prefs[P.wallpaperScroll] == "REVERSE") != root.rtl) 1 - f else f
    }
    private fun scrollWallpaper(pos: Float) {
        val token = window.decorView.windowToken ?: return
        val n = workspace.childCount
        val m = WallpaperManager.getInstance(this); app.backdrop.moved = movedTo(pos) ?: .5f
        m.setWallpaperOffsetSteps(if (n > 1) 1f / (n - 1) else 1f, 0f)
        m.setWallpaperOffsets(token, movedTo(pos) ?: .5f, .5f)
    }

    fun boundsInRoot(v: View): Rect {
        val a = IntArray(2); val r = IntArray(2)
        v.getLocationInWindow(a); root.getLocationInWindow(r)
        return Rect(a[0] - r[0], a[1] - r[1], a[0] - r[0] + v.width, a[1] - r[1] + v.height)
    }

    fun showKeyboard(v: View) { v.post { getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) } }
    fun hideKeyboard() { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0) }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private val results = HashMap<Int, (Int, Intent?) -> Unit>()
    private var nextCode = 100
    fun resultFor(code: Int, f: (Int, Intent?) -> Unit) { results[code] = f }
    @Suppress("DEPRECATION")
    fun startForResult(i: Intent, f: (Int, Intent?) -> Unit) { val c = nextCode++; results[c] = f; startActivityForResult(i, c) }
    @Deprecated("Deprecated in Java") @Suppress("DEPRECATION")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) { super.onActivityResult(code, result, data); results.remove(code)?.invoke(result, data) }

    private fun firstRun() {
        app.prefs[P.onboarded] = true
        val dockApps = listOf(Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")), null,
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")), Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
        dockApps.forEachIndexed { i, intent ->
            val t: Launchable = if (intent == null) Launchable.Do(Action.APP_DRAWER) else {
                val pkg = intent.resolveActivity(packageManager)?.packageName ?: return@forEachIndexed
                app.apps.all.firstOrNull { it.component.packageName == pkg }?.target ?: return@forEachIndexed
            }
            app.store.save(Item(container = Box.DOCK, x = i.toFloat(), target = t, title = if (intent == null) str(R.string.apps) else ""))
        }
        app.store.save(Item(type = ItemType.SEARCH_BAR, w = app.prefs[P.desktopCols].toFloat()))
        rebuild()
        startActivity(Intent(this, SetupActivity::class.java))
    }

    companion object {
        /** Settings that only say what there is to see, which is looked at anyway. */
        private val BESIDES = setOf(P.pageCount.key, P.defaultPage.key, P.drawerKeep.key, P.drawerAway.key, P.drawerHide.key, P.fillNot.key)
        /** How much larger an icon is while it is dragged. */
        const val LIFT = 1.1f
        /** Whether this process has shown a home screen yet. */
        private var started = false
        /** The languages for which the home screen last started anew. */
        private var toldOf: String? = null
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val EXTRA_TARGET = "app.miralauncher.TARGET"
        /** The "page" to preview while a theme is being tried on. */
        const val TRIAL = "trial"
        /** The page of settings for wallpapers, and a look at one of them. */
        const val PAPER = "wallpaper"
        /** Instead of how far the settings were scrolled: the picture came from another app. */
        const val ELSEWHERE = -1
        /** A theme that is being tried on comes straight from among the others, rather than from its own page. */
        const val PICKER = -2
        const val EXTRA_PREVIEW = "app.miralauncher.PREVIEW"
        const val EXTRA_AT = "app.miralauncher.AT"
    }
}

@SuppressLint("ViewConstructor")
class PageIndicator(private val l: LauncherActivity, private val style: String, color: Int, private val pager: PagedView) : View(l) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    override fun onDraw(c: Canvas) {
        val n = pager.childCount
        draw(c, this, style, paint, n, if (pager.infinite) Math.floorMod((pager.position * 1000).toInt(), n.coerceAtLeast(1) * 1000) / 1000f else pager.position.coerceIn(0f, maxOf(n - 1f, 0f)), height / 2f)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (pager.childCount < 2) return false
        if (e.actionMasked == MotionEvent.ACTION_UP) pager.goTo(((if (rtl) width - e.x else e.x) / width * pager.childCount).toInt().coerceIn(0, pager.childCount - 1))
        return true
    }

    companion object {
        /** On [v], as wide as that is, at the height [cy]: page [pos] of [n], where the pages may be on their way. */
        fun draw(c: Canvas, v: View, style: String, paint: Paint, n: Int, pos: Float, cy: Float): Unit = v.run {
            if (n < 2 || style == "NONE") return
            val was = c.save(); if (rtl) c.scale(-1f, 1f, width / 2f, cy)
            if (style == "LINE") {
                val w = width / n.toFloat(); val t = dp(2).toFloat()
                paint.alpha = 220; c.drawRect(pos * w, cy - t / 2, (pos + 1) * w, cy + t / 2, paint)
            } else for (i in 0 until n) {
                val near = maxOf(0f, 1 - abs(i - pos))
                if (style == "CIRCLE") {
                    val x = width / 2f + (i - (n - 1) / 2f) * dp(16); val r = dp(3.5f).toFloat()
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.2f).toFloat(); paint.alpha = 220; c.drawCircle(x, cy, r, paint)
                    paint.style = Paint.Style.FILL; paint.alpha = (220 * near).toInt(); c.drawCircle(x, cy, r, paint)
                    continue
                }
                paint.alpha = (110 + 145 * near).toInt()
                c.drawCircle(width / 2f + (i - (n - 1) / 2f) * dp(14), cy, dp(2.5f + 1.2f * near).toFloat(), paint)
            }
            c.restoreToCount(was)
        }
    }
}
