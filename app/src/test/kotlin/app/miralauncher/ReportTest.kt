package app.miralauncher

import android.content.ComponentName
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.picture
import app.miralauncher.model.*
import app.miralauncher.settings.SettingsScreen
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Fills Mira with made-up private things and looks for them in the report. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportTest {
    /** Written so that it passes for one of Mira's own words, too. */
    private val secret = "ZEBRA"

    @Suppress("UNCHECKED_CAST")
    private fun fill() {
        for (x in P.all) when (x.default) { is String -> app.prefs[x as Pref<String>] = secret; is Set<*> -> app.prefs[x as Pref<Set<String>>] = setOf(secret) }
        // Settings with fixed words can only hold those.
        app.prefs[P.iconShape] = "SQUIRCLE"
        val c = ComponentName("zebra.app", "zebra.app.Main"); val t = Launchable.App(c, -1)
        val f = Item(type = ItemType.FOLDER, title = secret, x = 1f); app.store.save(f)
        app.store.save(Item(target = t, title = secret, swipeUp = t, container = f.id)); app.store.save(Item(type = ItemType.WIDGET, provider = c, y = 2f))
        app.store.save(Group(1, secret, GroupType.FOLDER, 1, apps = listOf("zebra.app/zebra.app.Main#-1", Group.ref(2)))); app.store.save(Group(2, secret, GroupType.FOLDER, 2, apps = listOf(Group.ref(3)))); app.store.save(Group(3, secret, GroupType.FOLDER, 3))
        app.store.hidden += "zebra.app/zebra.app.Main#-1"
    }

    @Test fun slowReturnsAreKeptWithWhatHeldThemUp() {
        Report.forget()
        val now = android.os.SystemClock.uptimeMillis(); fun wait(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        fun slow() = Report.write(app).substringAfter("When coming home was slow\n").substringBefore("\n\n").lines()
        Report.cameHome(now); val before = slow()
        wait(1000); val began = android.os.SystemClock.uptimeMillis(); wait(400); Report.took("Building the home screen", began); Report.cameHome(android.os.SystemClock.uptimeMillis())
        assertTrue("held up by something before: ${slow()}", slow().last().endsWith(": 400 ms, Building the home screen 400 ms"))
        wait(1000); val n = slow(); Report.cameHome(android.os.SystemClock.uptimeMillis() - 50); assertEquals("a quick one is not noted", n, slow()); assertNotEquals(before, n)
    }

    /** Android may end Mira without a crash. Only what it says about that tells why. */
    @Config(minSdk = 30)
    @Test fun whatAndroidSaysAboutAnEndIsKept() {
        fun end(reason: Int, words: String?, on: Boolean, rss: Long) = shadowOf(app.getSystemService(android.app.ActivityManager::class.java)).addApplicationExitInfo(
            org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setProcessName("app.miralauncher").setPid(7).setReason(reason).setDescription(words).setImportance(if (on) 100 else 400).setRss(rss).setTimestamp(1_700_000_000_000).build())
        end(android.app.ApplicationExitInfo.REASON_CRASH, "could not open $secret", true, 0); end(android.app.ApplicationExitInfo.REASON_OTHER, "stop zebra.app due to zebra.app/.Main", false, 300 shl 10); end(android.app.ApplicationExitInfo.REASON_OTHER, "MemoryLimiter:AnonSwap 5120", true, 5000L shl 10)
        val r = Report.write(app); val last = r.substringAfter("The last times that Mira ended\n").substringBefore("\n\n").lines().map { it.trim() }; assertEquals(3, last.size)
        assertTrue("$last", last.any { it.endsWith("went over Android's limit for memory, on the screen, 5000 MB in memory, Android says: MemoryLimiter:AnonSwap 5120") })
        assertTrue("$last", last.any { it.endsWith("other reason 13, not on the screen, 300 MB in memory, Android says: stop another app due to another app") })
        assertTrue("$last", last.any { it.endsWith("crashed, on the screen") }); assertFalse(r, secret in r || "zebra" in r)
    }

    @Test fun waitingIsNotStarting() {
        fun last() = Report.write(app).substringAfter("How long things took\n").substringBefore("\n\n").lines().last().trim()
        fun now() = android.os.SystemClock.uptimeMillis()
        last() // reads all apps
        shadowOf(android.os.Looper.getMainLooper()).idleFor(20_000, java.util.concurrent.TimeUnit.MILLISECONDS); val at = now()
        Report.started(at - 200, at - 100, at - 500); assertEquals("Starting, until something shows 500 ms", last())
        Report.started(at - 13_000, at - 100, at - 13_500); assertEquals("Starting, until something shows, with Mira there already 100 ms", last()); Report.forget()
    }

    @Test fun nothingPrivateGetsIn() {
        fill(); File(app.filesDir, "crashes.txt").delete()
        Report.keep(app, IllegalStateException("could not open $secret at https://zebra.example", java.io.IOException("/sdcard/$secret.txt")))
        // Text in settings that are not known to hold fixed words must not show. Neither must names anywhere else.
        app.prefs[P.iconPack] = "some.pack"
        val r = Report.write(app); val words = r.lines().filter { it.trim().endsWith(": $secret") || it.trim().endsWith(": [$secret]") }
        val known = Regex("settings_colors|effect|scroll|indicator|placement|logo|buttons|action|corners|style|bar|position|places|sort|animation|preview|shape|clock|orientation|night|items|provider|tab|badge|corner|gesture|pull|mode|vibrate|icon_frames|icon_fill_border|icon_fill_grain|icon_fill_paper|feed_parts|feed_theme|studio_|glass")
        assertTrue("$words", words.all { l -> known.containsMatchIn(l) })
        assertFalse(r, secret.lowercase() in (r.lines() - words.toSet()).joinToString("\n").lowercase())
        for (x in listOf(P.cards, P.iconPack, P.fillNot, P.searchProviderUrl, P.searchOwn, P.searchOff, P.searchOrder, P.feed, P.unmapped, P.drawerKeep, P.drawerAway, P.drawerDismissed, P.cardMediaSkip, P.packShape, P.desktopCell.labelFont)) {
            assertTrue(x.key, r.lines().none { it.trim().startsWith("${x.key}: ") && !it.substringAfter(": ").matches(Regex("set(, \\d+)?")) })
        }
        // An app in place of an action of Mira's own.
        app.prefs[P.gestures.getValue(Gesture.HOME)] = Launchable.App(ComponentName("zebra.app", "zebra.app.Main"), -1).toString(); app.prefs[P.searchBarAction] = "zebra.app/zebra.app.Main"
        assertTrue("gesture_home: set" in Report.write(app)); assertTrue("search_bar_action: set" in Report.write(app))
    }

    @Test fun whenMemoryRunsOutItSaysHowMuchThereWas() {
        File(app.filesDir, "crashes.txt").delete(); Report.keep(app, OutOfMemoryError("Failed to allocate a 32 byte allocation with 1024 free bytes"))
        val r = Report.write(app).substringAfter("\nCrashes\n"); assertTrue(r, Regex("OutOfMemoryError, \\d+ of \\d+ MB in use\n\\s+Failed to allocate a 32 byte").containsMatchIn(r)); File(app.filesDir, "crashes.txt").delete()
    }

    @Test fun whatHelpsIsThere() {
        fill(); File(app.filesDir, "crashes.txt").delete()
        app.prefs[P.desktopCols] = 7; app.prefs[P.dockColor] = 0x33ABCDEF
        repeat(7) { Report.keep(app, IllegalStateException("x", java.io.IOException("y"))) }
        val r = Report.write(app)
        for (s in listOf("Navigation: ", "Memory: ", "Live wallpaper: no", "Battery saver: no", "contacts: no", "drawer_keep_in_main: set, 1", "Apps: ", "desktop_cols: 7", "dock_background: #33ABCDEF", "icon_shape: SQUIRCLE", "Levels of folders: 3", "Widgets: 1", "Hidden apps: 1", "caused by java.io.IOException", "app.miralauncher.ReportTest.whatHelpsIsThere:")) assertTrue("$s in $r", s in r)
        assertEquals("only the last few", 5, Regex("^  \\d{4}-", RegexOption.MULTILINE).findAll(r.substringAfter("\nCrashes\n")).count())
        assertFalse("settings as they came are left out", "desktop_rows" in r)
    }

    /** Most trouble with icons depends on the pack, so it is always there. */
    @Test fun theIconPackIsNamed() {
        assertTrue("Icon pack: none" in Report.write(app)); assertEquals("None", Report.form(app).getQueryParameter("icons"))
        app.prefs[P.iconPack] = app.packageName; app.prefs[P.iconFrames] = "PACK"
        TestPhone.settle(); app.icons.refresh(); val r = Report.write(app)
        assertTrue(r, "Icon pack: ${app.packageName} ${Report.version(app)}" in r); assertTrue(r, "Its frames: 0 of 0 found, no mask, nothing on top, scale 1.0" in r); assertTrue(r, "icon_frames: PACK" in r)
        assertTrue(Report.form(app).getQueryParameter("icons")!!.startsWith(app.packageName))
        app.prefs[P.iconPack] = "gone.pack"; assertTrue("Icon pack: gone.pack, not installed" in Report.write(app))
    }

    @Test fun thePageShowsAllOfIt() {
        app.prefs[P.desktopCols] = 7
        val i = android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "report")
        androidx.test.core.app.ActivityScenario.launch<SettingsScreen>(i).use { s -> s.onActivity { a ->
            shadowOf(android.os.Looper.getMainLooper()).idle(); a.picture("page-report")
            val f = a.supportFragmentManager.findFragmentById(android.R.id.content) as androidx.preference.PreferenceFragmentCompat; val screen = f.preferenceScreen
            val all = (0 until screen.preferenceCount).map(screen::getPreference); val text = (all.last() as androidx.preference.PreferenceGroup).getPreference(0).summary.toString()
            assertTrue(text, "desktop_cols: 7" in text)
            fun all(v: android.view.View): List<android.view.View> = listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
            val shown = all(a.window.decorView).filterIsInstance<android.widget.TextView>().single { it.text.toString() == text }
            assertEquals("not cut off", shown.lineCount, shown.maxLines.coerceAtMost(shown.lineCount))
            while (shadowOf(a).nextStartedActivity != null) Unit
            all.first().performClick()
            val u = shadowOf(a).nextStartedActivity.data!!; assertEquals("bug.yml", u.getQueryParameter("template")); assertFalse("the report stays here", "desktop_cols" in u.toString())
            assertEquals(text, a.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
        } }
    }

    @Test fun itsButtonsDoWhatTheySay() {
        val board = app.getSystemService(android.content.ClipboardManager::class.java); val file = File(app.cacheDir, "report.txt").apply { delete() }
        androidx.test.core.app.ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "report")).use { it.onActivity { a ->
            fun tap(id: Int) { TestPhone.settle(); (a.supportFragmentManager.fragments.last() as androidx.preference.PreferenceFragmentCompat).preferenceScreen.let { g -> (0 until g.preferenceCount).map(g::getPreference).first { it.title == a.getString(id) }.performClick() }; TestPhone.settle() }
            fun copied() = board.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().also { board.setPrimaryClip(android.content.ClipData.newPlainText("", "")) }
            fun whole(s: String) = s.contains("When coming home was slow") && s.contains("Android")
            tap(R.string.report_copy); copied().let { assertTrue(it, whole(it)) }; assertNull("it opens nothing", shadowOf(a).nextStartedActivity)
            tap(R.string.report_open); copied().let { assertTrue(it, whole(it)) }; assertEquals("github.com", shadowOf(a).nextStartedActivity.data?.host)
            tap(R.string.report_save); val asked = shadowOf(a).nextStartedActivityForResult.intent; assertEquals("Mira report.txt", asked.getStringExtra(android.content.Intent.EXTRA_TITLE)); assertEquals("", copied())
            shadowOf(a).receiveResult(asked, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(file))); TestPhone.settle(); assertTrue(whole(file.readText()))
        } }
    }

    /** The form is opened with answers by the names of its fields. */
    @Test fun theFormHasTheFields() {
        val form = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, ".github/ISSUE_TEMPLATE/bug.yml") }.first { it.exists() }.readText()
        for (q in Report.form(app).queryParameterNames - "template") assertTrue(q, "id: $q\n" in form)
    }
}
