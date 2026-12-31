package app.miralauncher

import app.miralauncher.icons.Icons
import app.miralauncher.icons.Moving
import app.miralauncher.ui.NameText
import app.miralauncher.ui.raisedButtons
import android.content.Intent
import android.Manifest
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.provider.Settings
import android.view.View
import android.widget.EditText
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.TestPhone.until
import app.miralauncher.apps.SmartFolders
import app.miralauncher.icons.IconShapes
import app.miralauncher.model.*
import app.miralauncher.service.Clock
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.Actions
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.OwnFeed
import app.miralauncher.ui.BadgeLook
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.FolderLook
import app.miralauncher.ui.HomeEditor
import app.miralauncher.service.BadgeService
import app.miralauncher.ui.Parcels
import app.miralauncher.ui.SearchBar
import app.miralauncher.ui.SearchOverlay
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/** Smaller features that Nova has too. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class FeatureTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private fun app(n: Int, box: Long = Box.DESKTOP) = app.store.save(Item(title = "App $n", customTitle = true, target = Launchable.App(android.content.ComponentName("t.a$n", "t.a$n.Main"), -1), container = box, x = n.toFloat(), y = if (box == Box.DESKTOP) 2f else 0f))
    private fun phone() { install("t.a0" to "Zero", "t.a1" to "One", "t.a2" to "Two", "t.a3" to "Three"); for (i in 0..3) { app(i); app(i, Box.DOCK) } }

    @Test fun parcelNumbers() {
        for ((n, who) in listOf("1Z999AA10123456784" to "UPS", "1Z 999 AA1 01 2345 6784" to "UPS", "RA123456785GB" to "17TRACK", "986578788855" to "FedEx", "9205590164917312751089" to "USPS")) assertEquals(n, who, Parcels.find(n)?.first)
        for (n in listOf("1Z999AA10123456785", "RA123456789GB", "123456789013", "0412345678", "1234567890123456", "firefox", "")) assertNull(n, Parcels.find(n))
    }

    @Test fun everyCornerCanDiffer() {
        val r = RectF()
        fun path(s: String) = IconShapes.path(s, 100f)
        path("CORNERS=CIRCLE,SQUARE,CUT,SQUIRCLE").computeBounds(r, true)
        assertEquals(0f, r.left, 1f); assertEquals(0f, r.top, 1f); assertEquals(100f, r.right, 1f); assertEquals(100f, r.bottom, 1f)
        fun covers(x: Float, y: Float) = Path().apply { addRect(x, y, x + 1, y + 1, Path.Direction.CW); op(path("CORNERS=CIRCLE,SQUARE,CUT,SQUARE"), Path.Op.INTERSECT) }.isEmpty.not()
        assertFalse("round at the top left", covers(6f, 6f)); assertTrue("square at the top right", covers(93f, 6f)); assertFalse("cut at the bottom right", covers(93f, 93f)); assertTrue("square at the bottom left", covers(6f, 93f))
        p[P.iconShape] = "CUSTOM"; p[P.corners[1]] = "CUT"
        assertEquals("CORNERS=ROUNDED,CUT,ROUNDED,ROUNDED", p.shape(P.iconShape))
    }

    @Test fun searchHasAColourOfItsOwnAtNight() {
        p[P.searchColor] = 0xFFFFEEDD.toInt()
        assertEquals(0xFFFFEEDD.toInt(), Look(app, p).search)
        p[P.nightMode] = "ALWAYS"; assertEquals(P.searchNightColor.default, Look(app, p).search); assertEquals(Color.WHITE, Look.textOn(P.searchNightColor.default))
        p[P.searchNightColor] = 0xFF102030.toInt(); assertEquals(0xFF102030.toInt(), Look(app, p).search)
        p[P.nightTargets] = p[P.nightTargets] - "SEARCH"; assertEquals(0xFFFFEEDD.toInt(), Look(app, p).search)
    }

    @Test fun aDockThatSlidesIn() {
        phone(); p[P.dockOverlay] = true; p[P.dockColor] = 0xCC203040.toInt(); p[P.dockRadius] = 24; p[P.dockCorners] = setOf("TOP_LEFT", "TOP_RIGHT")
        launcher { a ->
            val home = a.window.decorView.all().filterIsInstance<GestureLayer>().first()
            fun icons() = a.shown().filterIsInstance<IconView>().size
            assertEquals("only the page", 4, icons())
            assertTrue(home.isAssigned(Gesture.SWIPE_UP)); home.onGesture!!(Gesture.SWIPE_UP); settle(); a.picture("dock-overlay")
            assertEquals("the dock too", 8, icons())
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); assertEquals(4, icons())
        }
    }

    /** Things that slide away are not gone at once. Home and a preview must not wait for them: nothing moves until they are done. */
    @Test fun homeClosesWhatSlidesAway() {
        phone(); p[P.dockOverlay] = true; p[P.feed] = OwnFeed.ID
        launcher { a ->
            fun come(i: android.content.Intent) { android.app.Instrumentation().callActivityOnNewIntent(a, i) }
            val homeKey = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
            fun preview(page: String) = android.content.Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, page)
            fun icons() = a.shown().filterIsInstance<IconView>().size
            val home = a.window.decorView.all().filterIsInstance<GestureLayer>().first(); val feed = a.window.decorView.all().filterIsInstance<OwnFeed>().single()
            home.onGesture!!(Gesture.SWIPE_UP); settle(); assertEquals("the dock is out", 8, icons())
            come(homeKey); settle(); assertEquals("and away", 4, icons())
            home.onGesture!!(Gesture.SWIPE_UP); come(preview("dock")); settle(); assertEquals("put away and shown again at once", 8, icons())
            come(homeKey); settle(); assertEquals(4, icons())
            feed.open(); settle(); assertEquals(1f, feed.progress)
            come(homeKey); settle(); assertEquals("the feed is gone", 0f, feed.progress)
            feed.open(); settle(); come(preview("home")); settle(); assertEquals(0f, feed.progress)
        }
    }

    /** While a look is tried on, Back first closes what was opened there. Only then does it lead back to the settings. */
    @Test fun backInAPreviewClosesWhatIsOpenFirst() {
        phone(); p[P.onboarded] = true
        for (page in listOf("home", "drawer")) androidx.test.core.app.ActivityScenario.launch<LauncherActivity>(android.content.Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, page)).use { s -> s.onActivity { a ->
            settle(); val drawer = a.window.decorView.all().filterIsInstance<app.miralauncher.ui.AppDrawer>().single()
            fun back() { a.onBackPressedDispatcher.onBackPressed(); settle() }
            fun pill() = a.findViewById<android.view.View>(R.id.way_back)
            assertNotNull(page, pill()); assertEquals(page, page == "drawer", drawer.isOpen)
            if (page == "home") { a.window.decorView.all().filterIsInstance<GestureLayer>().first().onGesture!!(Gesture.SWIPE_UP); settle(); assertTrue(drawer.isOpen); back(); assertFalse("closed", drawer.isOpen); assertNotNull("still trying", pill()); assertNull(org.robolectric.Shadows.shadowOf(a).nextStartedActivity) }
            back(); assertNull("$page: done", pill()); assertEquals(page, org.robolectric.Shadows.shadowOf(a).nextStartedActivity.getStringExtra(SettingsScreen.EXTRA_PAGE))
        } }
    }

    /** A badge touches what it belongs to, whatever shape that has, and is never cut off. */
    @Test fun badgesSitOnTheEdge() {
        val size = 200; val dot = 0xFFFF0000.toInt()
        for (shape in listOf("CIRCLE", "SQUARE", "SQUIRCLE")) for (at in listOf("TOP_RIGHT", "TOP_LEFT", "BOTTOM_RIGHT", "BOTTOM_LEFT")) {
            fun draw(n: Int): android.graphics.Bitmap {
                val v = IconView(app, CellStyle(app, p, P.desktopCell)); v.folder = emptyList(); v.folderLook = FolderLook("GRID", shape, Color.BLUE); v.badge = n; v.badgeLook = BadgeLook("DOT", at, 1f, dot)
                v.measure(android.view.View.MeasureSpec.makeMeasureSpec(size, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(size, android.view.View.MeasureSpec.EXACTLY)); v.layout(0, 0, size, size)
                return android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
            }
            val bare = draw(0); val b = draw(1); var on = 0; var all = 0
            for (x in 0 until size) for (y in 0 until size) if (b.getPixel(x, y) == dot) { all++; if (Color.alpha(bare.getPixel(x, y)) > 128) on++ }
            assertTrue("$shape $at: $on of $all", all > 300 && on > all * .3)
        }
    }

    /** Whatever notifications do, the thread that answers the Home button only hears of it when a badge changes. */
    @Test fun notificationsAreCountedElsewhere() {
        val s = org.robolectric.Robolectric.setupService(BadgeService::class.java); val shadow = shadowOf(s)
        // Android hands over the order of the notifications before anything else; the simulated Android 8 and 9 leave it out.
        if (android.os.Build.VERSION.SDK_INT <= 28) {
            val c = Class.forName("android.service.notification.NotificationRankingUpdate"); val made = c.constructors.first { it.parameterCount > 1 }
            val none = made.parameterTypes.map { t -> when (t) { android.os.Bundle::class.java -> android.os.Bundle(); IntArray::class.java -> IntArray(0); else -> emptyArray<String>() } }
            org.robolectric.util.ReflectionHelpers.setField(s.currentRanking, "mRankingUpdate", made.newInstance(*none.toTypedArray()))
        }
        fun post(id: Int, text: String) = shadow.addActiveNotification("t.a", id, android.app.Notification.Builder(app, "c").setSmallIcon(R.drawable.ic_bell).setContentTitle(text).build())
        var heard = 0; BadgeService.onChange = { assertSame(android.os.Looper.getMainLooper(), android.os.Looper.myLooper()); heard++ }
        val worker = org.robolectric.util.ReflectionHelpers.callInstanceMethod<android.os.Handler>(BadgeService.Companion, "getWorker")
        fun count() { s.onNotificationPosted(null); assertEquals("not at once, and not here", true, worker.looper != android.os.Looper.getMainLooper()); shadowOf(worker.looper).idleFor(java.time.Duration.ofMillis(200)); settle() }
        s.onListenerConnected(); post(1, "One"); count(); assertEquals(1, BadgeService.badges["t.a#-1"]?.count); val n = heard
        count(); count(); assertEquals("nothing new", n, heard)
        post(2, "Two"); count(); assertEquals(2, BadgeService.badges["t.a#-1"]?.count); assertEquals(n + 1, heard); assertEquals(listOf("One", "Two"), BadgeService.notices["t.a#-1"]!!.map { it.text }.sorted())
        s.onListenerDisconnected(); assertTrue(BadgeService.badges.isEmpty()); BadgeService.onChange = null
    }

    /** The frame around the page grows and shrinks together with the page. */
    @Test fun theFrameMovesWithThePage() {
        phone()
        launcher { a ->
            // Otherwise the simulated phone goes straight to the end of what moves.
            org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
            org.robolectric.util.ReflectionHelpers.callStaticMethod<Any?>(android.animation.ValueAnimator::class.java, "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Float::class.java, 1f))
            val home = a.window.decorView.all().filterIsInstance<GestureLayer>().first()
            fun editor() = a.window.decorView.all().filterIsInstance<HomeEditor>().singleOrNull()
            fun wait(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
            fun rest() = repeat(60) { wait(16) } // frame by frame
            fun buttons() = editor()!!.getChildAt(0).alpha
            fun halfway() { var n = 0; while (editor()?.getChildAt(0)?.alpha.let { it == null || it <= .3f || it >= .7f } && n++ < 60) wait(16) }
            home.onLongPress!!(); halfway(); val s = home.scaleX
            assertTrue("on its way: $s ${buttons()}", s < 1f && buttons() > 0f && buttons() < 1f); a.picture("page-half")
            rest(); assertTrue(home.scaleX < s); assertEquals(1f, buttons()); a.picture("page-back")
            a.closeEditor(); halfway(); assertTrue("goes the same way out", home.scaleX < 1f && buttons() < 1f)
            home.onLongPress!!(); assertNotNull("held again before it was gone", editor()); rest(); assertEquals(1f, buttons())
            a.closeEditor(); rest(); assertNull(editor()); assertEquals(1f, home.scaleX); assertEquals(0f, home.translationY)
        }
    }

    @Test fun theSearchBarHasButtons() {
        phone(); p[P.searchBar] = "TOP"; p[P.searchBarLogo] = "SEARCH"; p[P.searchBarOutline] = true; p[P.searchBarShadow] = true; p[P.searchBarButtons] = setOf("DATE", "VOICE", "ASSISTANT", "STORE", "DRAWER"); p[P.iconShadow] = true; p[P.dockColor] = 0x66FFFFFF
        launcher { a ->
            val bar = a.shown().filterIsInstance<SearchBar>().single(); a.picture("search-bar")
            bar.performLongClick(); settle(); assertTrue(a.getString(R.string.paste) in a.texts()); a.closePopup()
            p[P.searchBarAction] = "action:APP_DRAWER"; bar.performClick(); settle(); assertTrue("${a.texts()}", "One" in a.shown().filterIsInstance<IconView>().map { it.label })
        }
    }

    /** With glass switched on, whatever is painted over the window in its own colour would show as a block. */
    @Test fun searchInAWindowOfGlass() {
        phone(); p[P.searchWindow] = true; p[P.glass] = true; p[P.nightMode] = "ALWAYS"; p[P.searchNightColor] = 0xFF000000.toInt(); p[P.searchTab] = "FREQUENT"
        repeat(3) { i -> app.store.recordLaunch(key("t.a$i")) }
        launcher { a ->
            a.openSearch(); settle(); a.picture("search-glass"); val end = a.findViewById<View>(R.id.search_end)
            assertEquals(a.getString(R.string.app_store), end.contentDescription); assertNull(a.findViewById(R.id.search_best))
            // Nothing touches the edges or the round corners of the window.
            val d = a.resources.displayMetrics.density; val glass = a.window.decorView.all().filterIsInstance<SearchOverlay>().single().getChildAt(0)
            fun at(v: View) = IntArray(2).also { v.getLocationInWindow(it) }
            val icons = glass.all().filterIsInstance<IconView>().toList(); assertTrue(icons.isNotEmpty())
            for (i in icons) { assertTrue("side", at(i)[0] - at(glass)[0] >= 12 * d - 1); assertTrue("bottom", at(glass)[1] + glass.height - at(i)[1] - i.height >= 14 * d - 1) }
            val field = a.shown().filterIsInstance<EditText>().first(); field.setText("one"); settle(); a.picture("search-glass-typed")
            val best = a.findViewById<View>(R.id.search_best); val icon = best.all().filterIsInstance<IconView>().single(); assertEquals("One", icon.label)
            assertEquals("found once", 1, a.shown().filterIsInstance<IconView>().count { it.label == "One" && it.isShown && generateSequence(it.parent) { x -> x.parent }.any { x -> x is SearchOverlay } }.coerceAtMost(9))
            end.performClick(); settle(); assertEquals("", field.text.toString()); assertNull(a.findViewById(R.id.search_best))
        }
    }

    /** Another app that finds shortcuts. It gives no results back, but takes what was typed. */
    @Test fun quickSearchTakesOver() {
        p[P.searchProvider] = Actions.QUICK; p[P.searchMore] = setOf(Actions.QUICK); install("t.a1" to "One")
        launcher { a ->
            assertFalse("not offered without the app", Actions.quick(a)); a.actions.webSearch("fam"); assertEquals("duckduckgo.com", shadowOf(a).nextStartedActivity.data!!.host)
            install("t.a1" to "One", Actions.QUICK_APP to "Quick Search"); a.actions.webSearch("fam")
            shadowOf(a).nextStartedActivity.let { assertEquals(Intent.ACTION_SEARCH, it.action); assertEquals(Actions.QUICK_APP, it.`package`); assertEquals("fam", it.getStringExtra("query")) }
            a.actions.webSearch(""); assertEquals("com.tk.quicksearch.action.OPEN_OVERLAY", shadowOf(a).nextStartedActivity.action)
        }
    }

    /** Search comes in and goes out little by little, with a window and without, unless animations are off. */
    @Test fun searchComesAndGoesSmoothly() {
        phone()
        launcher { a ->
            for (window in listOf(true, false)) for (speed in listOf(100, 0)) {
                p[P.searchWindow] = window; p[P.animSpeed] = speed; val name = "window $window, speed $speed"
                fun all() = a.window.decorView.all().filterIsInstance<SearchOverlay>()
                fun pass(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(android.os.Looper.getMainLooper()).idleFor(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
                org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
                org.robolectric.util.ReflectionHelpers.callStaticMethod<Any?>(android.animation.ValueAnimator::class.java, "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Float::class.java, 1f))
                a.openSearch(); val s = all().single(); assertEquals("nothing flashes up first", if (speed > 0) 0f else 1f, s.alpha); pass(80)
                if (speed > 0) { assertTrue("$name ${s.alpha}", s.alpha > 0f && s.alpha < 1f); a.picture("search-coming-$window") } else assertEquals(name, 1f, s.alpha)
                pass(700); assertEquals(name, 1f, s.alpha); assertEquals(name, 0f, (s.getChildAt(0)).translationY)
                a.closeSearch()
                if (speed > 0) {
                    pass(60); assertTrue("$name ${s.alpha}", s.alpha > 0f && s.alpha < 1f)
                    val now = android.os.SystemClock.uptimeMillis(); assertFalse("no longer in the way", s.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, 50f, 50f, 0)))
                    a.openSearch(); pass(700); assertEquals("opened again on its way out", 1, all().size); assertNotSame(s, all().single()); a.closeSearch(); pass(700)
                }
                assertEquals(name, 0, all().size)
                a.openSearch(); settle(); a.closeSearch(false); assertEquals("at once for something dragged", 0, all().size)
            }
        }
    }

    /** Enter opens what is shown first, so a far-fetched match must not get in the way of the web. */
    @Test fun nothingFarFetched() {
        install("t.a0" to "GoneMAD Music Player Unlocker", "t.a1" to "Tauon Music Remote", "t.a2" to "Firefox"); p[P.searchWindow] = true; p[P.nightMode] = "ALWAYS"; p[P.searchNightColor] = 0xFF000000.toInt()
        launcher { a ->
            a.openSearch("Nemo"); settle(); a.picture("search-nemo"); assertNull(a.findViewById(R.id.search_best))
            val store = a.shown().single { it.contentDescription?.startsWith("Search App store") == true }
            store.performClick(); shadowOf(a).nextStartedActivity.let { assertEquals(Intent.ACTION_VIEW, it.action); assertEquals("market://search?q=Nemo", it.dataString) }
            store.performLongClick(); shadowOf(a).nextStartedActivity.let { assertEquals("asks which store", Intent.ACTION_CHOOSER, it.action); assertEquals("market://search?q=Nemo", @Suppress("DEPRECATION") it.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.dataString) }
            val field = a.shown().filterIsInstance<EditText>().first(); field.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); assertEquals("duckduckgo.com", shadowOf(a).nextStartedActivity.data!!.host)
            field.setText("frefox"); settle(); a.picture("search-slip"); assertNotNull(a.findViewById(R.id.search_best))
            field.setText("70F"); settle(); a.picture("search-answer")
        }
    }

    @Test fun thePhonesSettingsAreFound() {
        phone(); install("t.a1" to "One", "t.set" to "Settings"); val pm = shadowOf(app.packageManager)
        val page = android.content.pm.ActivityInfo().apply { packageName = "t.set"; name = "t.set.Main"; exported = true; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "t.set" } }
        for (x in listOf(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS, android.provider.Settings.ACTION_SETTINGS, android.provider.Settings.ACTION_NFC_SETTINGS)) @Suppress("DEPRECATION") pm.addResolveInfoForIntent(Intent(x), android.content.pm.ResolveInfo().apply { activityInfo = page })
        pm.setSystemFeature("android.hardware.bluetooth", true); pm.setSystemFeature("android.hardware.nfc", false)
        launcher { a ->
            a.openSearch("bt"); settle(); a.picture("search-bt"); a.press("Bluetooth"); assertEquals(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(a).nextStartedActivity.action)
            a.closeSearch(); settle(); a.openSearch("nfc"); settle(); assertFalse("the phone has none", "NFC" in a.texts()); a.closeSearch(); settle()
            a.openSearch("vpn"); settle(); assertFalse("the phone has no such page", "VPN" in a.texts()); a.closeSearch(); settle()
            p[P.searchPhone] = false; a.openSearch("bt"); settle(); assertFalse("Bluetooth" in a.texts())
        }
    }

    /** One of an app's own shortcuts is as easy to make out and to hit as the app. */
    @Test fun shortcutsInSearchAreAsLargeAsApps() {
        phone(); install("t.a1" to "One"); val la = shadowOf(app.getSystemService(android.content.pm.LauncherApps::class.java)); la.setHasShortcutHostPermission(true)
        la.addDynamicShortcut(android.content.pm.ShortcutInfo.Builder(app.createPackageContext("t.a1", 0), "chat").setShortLabel("Family chat").setIntent(Intent(Intent.ACTION_VIEW)).build())
        launcher { a ->
            a.openSearch("family"); a.until("Family chat"); a.picture("search-shortcut")
            val icon = a.shown().filterIsInstance<android.widget.ImageView>().first { i -> (i.parent as View).all().any { (it as? android.widget.TextView)?.text?.toString() == "Family chat" } }
            assertTrue(icon.width >= 46 * a.resources.displayMetrics.density - 1)
        }
    }

    /** Live wallpapers with buttons learn of a tap only from the launcher. */
    @Test fun aTapOnNothingReachesTheWallpaper() {
        phone(); launcher { a ->
            settle(); val home = a.window.decorView.all().filterIsInstance<GestureLayer>().first(); var taps = 0
            val tell = home.onTap!!; home.onTap = { taps++; tell(it) }
            fun touch(what: Int, y: Float) = android.view.MotionEvent.obtain(100, 110, what, home.width / 2f, y, 0).let { home.dispatchTouchEvent(it); it.recycle() }
            touch(0, home.height * .75f); touch(1, home.height * .75f); assertEquals(1, taps)
            touch(0, home.height * .75f); touch(2, home.height * .75f - 300); touch(1, home.height * .75f - 300); assertEquals("a swipe is none", 1, taps)
        }
    }

    /** Results of one kind share a card, and all words begin at the same place. */
    @Test fun searchResultsAreInLine() {
        phone(); p[P.searchWindow] = true; p[P.searchCards] = true; p[P.nightMode] = "ALWAYS"; install("t.set" to "Settings"); val pm = shadowOf(app.packageManager)
        val page = android.content.pm.ActivityInfo().apply { packageName = "t.set"; name = "t.set.Main"; exported = true; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "t.set" } }
        for (x in listOf(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS, Intent.ACTION_POWER_USAGE_SUMMARY, android.provider.Settings.ACTION_SETTINGS)) @Suppress("DEPRECATION") pm.addResolveInfoForIntent(Intent(x), android.content.pm.ResolveInfo().apply { activityInfo = page })
        launcher { a ->
            a.openSearch("batt"); settle(); a.picture("search-cards")
            fun word(s: String) = a.shown().filterIsInstance<android.widget.TextView>().first { it.text.toString() == s }
            fun left(v: View) = IntArray(2).also(v::getLocationOnScreen)[0]
            val two = listOf("Battery", "Battery saver").map(::word); val web = word("Search “batt”")
            assertEquals("in line", setOf(left(two[0])), (two + web).map(::left).toSet())
            fun card(v: View) = generateSequence(v) { it.parent as? View }.first { it.clipToOutline }
            assertSame("one card for one kind", card(two[0]), card(two[1])); assertNotSame(card(two[0]), card(web))
            a.shown().filterIsInstance<EditText>().first().setText(""); settle(); a.picture("search-idle")
            assertTrue("ask which store", a.findViewById<View>(R.id.search_end).performLongClick()); assertEquals(Intent.ACTION_CHOOSER, shadowOf(a).nextStartedActivity.action)
        }
    }

    @Test fun ownSearchEngines() {
        val red = ByteArrayOutputStream().also { o -> android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
        phone(); p[P.searchOwn] = setOf("Old one\thttps://old.example/?q=%s"); val old = Engine.all(p).single(); assertNull("as they were kept so far", old.icon)
        val new = Engine("Kagi", "https://kagi.example/search?q=%s", red); p[P.searchProvider] = old.key; Engine.change(p, old, new)
        assertEquals("still the one for the web", new.key, p[P.searchProvider]); assertArrayEquals(red, Engine.all(p).single().icon)
        Engine.change(p, null, Engine("My wiki", "https://wiki.example/?s=%s"))
        launcher { a ->
            a.openSearch("a b"); settle(); a.picture("search-own"); assertTrue("Kagi" in a.texts() && a.window.decorView.all().any { (it as? IconView)?.label == "My wiki" }); a.press("Search “a b”")
            assertEquals("https://kagi.example/search?q=a%20b", generateSequence { shadowOf(a).nextStartedActivity }.last().dataString)
        }
        Engine.change(p, new, null); assertEquals("gone, so back to the usual", P.searchProvider.default, p[P.searchProvider])
    }

    @Test fun searchInAWindowWithCards() {
        phone(); p[P.searchWindow] = true; p[P.searchCards] = true; p[P.nightMode] = "ALWAYS"; p[P.searchOwn] = setOf("My wiki\thttps://wiki.example/?s=%s")
        launcher { a ->
            a.openSearch("one"); settle(); a.picture("search-window")
            a.window.decorView.all().first { (it as? IconView)?.label == "My wiki" }.performClick()
            assertEquals("https://wiki.example/?s=one", generateSequence { shadowOf(a).nextStartedActivity }.last().dataString)
            a.shown().filterIsInstance<EditText>().first().setText("1Z999AA10123456784"); settle(); assertTrue(a.getString(R.string.track_parcel, "UPS") in a.texts())
        }
    }

    @Test fun anOpenFolderTakesColourFromWhatIsBehind() {
        phone(); app.store.save(Group(1, "Folder", GroupType.FOLDER, 1, apps = listOf(key("t.a0"), key("t.a1"))))
        launcher { a ->
            val home = a.window.decorView.all().filterIsInstance<GestureLayer>().first()
            assertEquals(View.LAYER_TYPE_NONE, home.layerType)
            a.openGroup(app.store.groups.first(), null); settle(); assertEquals(View.LAYER_TYPE_HARDWARE, home.layerType)
            a.closeFolder(); settle(); assertEquals(View.LAYER_TYPE_NONE, home.layerType)
        }
    }

    @Test fun appsSortThemselves() {
        install("t.g1" to "Chess", "t.g2" to "Go", category = ApplicationInfo.CATEGORY_GAME); install("t.n" to "Paper", category = ApplicationInfo.CATEGORY_NEWS); install("t.x" to "Other")
        assertEquals(2, SmartFolders.fill(app))
        val games = app.store.groups.single(); assertEquals(setOf(key("t.g1"), key("t.g2")), games.apps.toSet()); assertEquals("nothing left to do", 0, SmartFolders.fill(app))
        install("t.g3" to "Draughts", category = ApplicationInfo.CATEGORY_GAME); SmartFolders.file(app, app.apps[key("t.g3")]!!)
        assertTrue(key("t.g3") in app.store.groups.single().apps)
    }

    @Test fun savedApps() {
        val dir = File(app.cacheDir, "apk").apply { mkdirs() }
        val a = File(dir, "base.apk").apply { writeText("base") }; val b = File(dir, "split.apk").apply { writeText("split") }
        fun saved(vararg f: File) = ByteArrayOutputStream().also { Actions.copyApk(f.toList(), it) }.toByteArray()
        assertEquals("base", String(saved(a)))
        ZipInputStream(ByteArrayInputStream(saved(a, b))).use { z -> assertEquals(listOf("base.apk", "split.apk"), generateSequence { z.nextEntry }.map { it.name }.toList()) }
    }

    @Test fun theClockGoesAndComesBack() {
        fun list() = Settings.Secure.getString(app.contentResolver, "icon_blacklist").orEmpty()
        Settings.Secure.putString(app.contentResolver, "icon_blacklist", "nfc"); p[P.hideClock] = "HOME"
        Clock.update(app, true); assertEquals("not allowed yet", "nfc", list())
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        Clock.update(app, true); assertEquals("nfc,clock", list()); Clock.update(app, false); assertEquals("nfc", list())
        p[P.hideClock] = "ALWAYS"; Clock.update(app, false); assertEquals("nfc,clock", list()); p[P.hideClock] = "SHOW"; Clock.update(app, true); assertEquals("nfc", list())
    }

    /** Only on the home screen, only on its default page, or in the app drawer too. */
    @Test fun theClockGoesOnlyWhereItIsMeantTo() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        fun gone() = "clock" in Settings.Secure.getString(app.contentResolver, "icon_blacklist").orEmpty()
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS); p[P.pageCount] = 2; p[P.defaultPage] = 0
        for ((how, main, other, drawer) in listOf(listOf("PAGE", true, false, false), listOf("DESK", true, true, false), listOf("HOME", true, true, true), listOf("SHOW", false, false, false))) {
            p[P.hideClock] = how as String
            launcher { a -> settle(); assertEquals("$how, default page", main, gone())
                a.openDrawer(); settle(); assertEquals("$how, drawer", drawer, gone()); a.closeDrawer(); settle(); assertEquals("$how, back", main, gone())
                a.workspace.goTo(1); settle(); assertEquals("$how, second page", other, gone()); a.goHomePage(); settle(); assertEquals("$how, home again", main, gone()) }
        }
    }

    @Test fun ownIconsCanAllBeReset() {
        install("t.a" to "A", "t.b" to "B"); val png = Icons.png(android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)); val s = app.store
        assertFalse(s.ownIcons); val one = Item(target = Launchable.parse("app:${key("t.a")}")!!, title = "A", icon = png, customIcon = true).also(s::save)
        val call = Item(target = Launchable.Launch(Intent("x"), "Call"), title = "Call", icon = png, customIcon = true, x = 1f).also(s::save)
        val tab = Group(0, "Games", GroupType.FOLDER, icon = png).also(s::save); s.setOverride(AppOverride(key("t.b"), "Bee", png)); s.setOverride(AppOverride(AppOverride.memory("t.gone"), "Gone", png))
        assertTrue(s.ownIcons); val back = s.resetIcons(); assertFalse(s.ownIcons)
        assertFalse(one.customIcon); assertTrue("it came with the shortcut", call.customIcon); assertNull(tab.icon); assertEquals("its name stays", "Bee", s.overrides[key("t.b")]!!.title); assertNotNull(s.overrides[AppOverride.memory("t.gone")]!!.icon)
        back(); assertTrue(one.customIcon && one.icon != null && tab.icon != null && s.overrides[key("t.b")]!!.icon != null)
    }

    /** As long as nobody has chosen what the status bar leaves out, Android leaves out the signs for a locked rotation and for headphones. */
    @Test fun theClockTakesNothingElseAlong() {
        fun list(): String? = Settings.Secure.getString(app.contentResolver, "icon_blacklist")
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS); p[P.hideClock] = "HOME"; assertNull(list())
        Clock.update(app, true); assertEquals("rotate,headset,clock", list()); Clock.update(app, false); assertNull("as if nothing had been", list())
        // All shown, as somebody chose in Android's own settings.
        Settings.Secure.putString(app.contentResolver, "icon_blacklist", ""); Clock.update(app, true); assertEquals(",clock", list()); Clock.update(app, false); assertEquals("", list())
        // Left by an older Mira.
        Settings.Secure.putString(app.contentResolver, "icon_blacklist", "clock"); p[P.clockHidden] = true; Clock.update(app, false); assertNull(list())
    }

    @Test fun shortcutsUsedOften() {
        install("t.chat" to "Chat")
        val s = Launchable.Shortcut("t.chat", "ann", -1, "Ann"); app.store.recordLaunch(s.serialize()); app.store.recordLaunch(Launchable.Shortcut("t.gone", "x", -1, "X").serialize()); app.store.recordLaunch(key("t.chat"))
        assertEquals(listOf(s), app.apps.frequentShortcuts(5)); assertEquals(listOf("Chat"), app.apps.frequent(5).map { it.label })
        p[P.drawerShortcuts] = true; p[P.drawerFrequent] = true
        launcher { a -> a.openDrawer(); settle(); a.picture("frequent"); assertEquals(1, a.shown().filterIsInstance<IconView>().count { it.label == "Ann" }) }
    }

    @Test fun theDocsListTheSameVersionLimitsAsMira() {
        val rows = java.io.File("../docs/ANDROID_VERSIONS.md").readLines().filter { it.startsWith("| ") && "| Android " in it }.map { it.substringAfterLast("| Android ").substringBefore(' ').trimEnd('.') }
        assertEquals(Support.limits.map { if (it.since > Support.OLDEST) Support.version(it.since) else Support.version(it.until) }.sorted(), rows.sorted())
    }

    @Test fun namesBelowSymbolsShrinkRatherThanBreak() {
        val c = org.robolectric.RuntimeEnvironment.getApplication()
        fun shown(name: String, lines: Int, room: Int) = NameText(c, 40f).apply { text = name; maxLines = lines; measure(android.view.View.MeasureSpec.makeMeasureSpec(room, android.view.View.MeasureSpec.AT_MOST), 0); layout(0, 0, measuredWidth, measuredHeight) }
        val one = shown("Wallpaper", 2, 90); assertEquals("whole", 1, one.lineCount); val two = shown("Lock desktop", 2, 90); assertEquals("broken between words", listOf(0, 5), (0 until two.lineCount).map { two.layout.getLineStart(it) })
        assertEquals("not cut", 0, shown("Uninstall", 1, 90).layout.getEllipsisCount(0)); assertEquals("no smaller than need be", shown("Edit", 1, 900).textSize, shown("Info", 2, 900).textSize, 0f)
    }

    @Test fun aLowCellKeepsTheIconRatherThanTheName() {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as App
        val style = CellStyle(app, app.prefs, P.desktopCell); assertTrue("names are on", style.label)
        fun icon(h: Int) = IconView(app, style).apply { label = "Chrome"; layout(0, 0, 400, h) }.iconBounds().height().toFloat()
        val full = icon(600); assertEquals("room for all", style.iconSize.toFloat(), full, 2f)
        for (h in style.iconSize / 2 + 4..600) assertTrue("tiny at $h: ${icon(h)}", icon(h) >= full * .45f)
    }

    @Test fun theDockStaysClearOfRaisedButtons() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 32)
        val app = org.robolectric.RuntimeEnvironment.getApplication(); val d = app.resources.displayMetrics.density
        fun lift(bar: Int, taps: Int): Int {
            val t = androidx.core.view.WindowInsetsCompat.Type::class.java; fun of(n: String) = t.getMethod(n).invoke(null) as Int
            fun low(v: Int) = androidx.core.graphics.Insets.of(0, 0, 0, Math.round(v * d))
            return Math.round(app.raisedButtons(androidx.core.view.WindowInsetsCompat.Builder().setInsets(of("navigationBars"), low(bar)).setInsets(of("tappableElement"), low(taps)).build()) / d)
        }
        assertEquals("phone", 0, lift(56, 56))
        org.robolectric.RuntimeEnvironment.setQualifiers("+sw800dp")
        assertEquals("tablet", 36, lift(56, 56)); assertEquals("gestures", 0, lift(56, 0)); assertEquals("plain bar", 0, lift(48, 48))
    }

    @Test fun darkMovingIconsStandOutFromADarkDrawer() {
        for (kind in listOf("calendar-dark", "clock-dark")) {
            val b = android.graphics.Bitmap.createBitmap(216, 216, android.graphics.Bitmap.Config.ARGB_8888)
            val d = Moving.own(kind).draw(java.time.LocalDateTime.of(2026, 12, 24, 2, 31)) as android.graphics.drawable.AdaptiveIconDrawable
            android.graphics.Canvas(b).let { c -> for (l in listOf(d.background, d.foreground)) { l.setBounds(0, 0, 216, 216); l.draw(c) } }
            fun contrast(y: Int, with: Int) = androidx.core.graphics.ColorUtils.calculateContrast(with, b.getPixel(108, y).let { it or (0xFF shl 24) })
            for (y in listOf(38, 176)) { // Just inside the top and the bottom edge of what is seen.
                assertTrue("$kind vanishes at $y: ${contrast(y, 0xFF16161F.toInt())}", contrast(y, 0xFF16161F.toInt()) > 1.35); assertTrue("$kind at $y hides its text", contrast(y, Color.WHITE) > 7)
            }
        }
    }

    @Test fun aChosenLabelColorIsKept() {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as App; val p = app.prefs; val green = 0x8020C040.toInt()
        fun drawer() = Look(app, p).drawerCell(app).color
        p[P.nightMode] = "OFF"; p[P.drawerColor] = Color.WHITE; p[P.drawerCell.labelColor] = green; assertEquals("as chosen", green, drawer())
        p[P.folderBackground] = Color.WHITE; p[P.folderCell.labelColor] = green; assertEquals("in folders too", green, Look(app, p).folderCell(app).color)
        p[P.drawerCell.labelColor] = Color.WHITE; assertTrue("white on white cannot be read", drawer() != Color.WHITE)
        p[P.drawerCell.labelColor] = 0xFF202124.toInt(); p[P.nightMode] = "ALWAYS"; assertTrue("dark on a night background", androidx.core.graphics.ColorUtils.calculateLuminance(drawer()) > .5)
    }

    @Test fun namesNobodyHasChosenAColorForCanBeRead() {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as App; val p = app.prefs; p[P.nightMode] = "OFF"
        for (h in 0 until 360 step 30) for (l in listOf(.1f, .3f, .5f, .6f, .8f)) {
            val back = androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(h.toFloat(), .7f, l)); p[P.folderBackground] = back; p[P.drawerColor] = back
            for ((where, ink) in listOf("folder" to Look(app, p).folderCell(app).color, "drawer" to Look(app, p).drawerCell(app).color))
                androidx.core.graphics.ColorUtils.calculateContrast(ink, back).let { assertTrue("$where: ${Integer.toHexString(ink)} on ${Integer.toHexString(back)}: $it", it >= 3.8) }
        }
        val red = 0xFFCC3333.toInt(); p[P.folderBackground] = red; assertEquals(Color.WHITE, Look(app, p).folderCell(app).color)
        p[P.folderCell.labelColor] = 0xFF202124.toInt(); assertEquals("chosen, and can be read", 0xFF202124.toInt(), Look(app, p).folderCell(app).color)
    }
}
