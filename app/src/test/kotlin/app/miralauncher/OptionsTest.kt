package app.miralauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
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
import app.miralauncher.backup.MiraBackup
import app.miralauncher.model.*
import app.miralauncher.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** Options that came with moving over everything from Nova: each changes what it says, and nothing else. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class OptionsTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private fun LauncherActivity.icon(name: String) = shown().filterIsInstance<IconView>().last { it.label == name }
    private fun home(name: String, pkg: String) { app.store.items.toList().forEach(app.store::delete); app.store.save(Item(title = name, customTitle = true, target = Launchable.App(ComponentName(pkg, "$pkg.Main"), -1), x = 1f, y = 3f)); app.changed(); settle() }

    @Test fun theMenusOnTheHomeScreenAndInTheDrawerAreTheirOwn() {
        install("t.a" to "Alpha"); p[P.popupItems] = setOf("REMOVE", "STORE"); p[P.popupItemsDrawer] = setOf("INFO", "HIDE")
        launcher { a ->
            home("Alpha", "t.a"); a.icon("Alpha").performLongClick(); settle(); val t = a.texts()
            for (x in listOf(R.string.remove, R.string.app_store)) assertTrue("$t", a.getString(x) in t); for (x in listOf(R.string.menu_info, R.string.menu_hide)) assertFalse("$t", a.getString(x) in t)
            a.onBackPressedDispatcher.onBackPressed(); settle(); a.openDrawer(); settle(); a.icon("Alpha").performLongClick(); settle(); val d = a.texts(); a.picture("menu-in-drawer")
            for (x in listOf(R.string.menu_info, R.string.menu_hide)) assertTrue("$d", a.getString(x) in d); for (x in listOf(R.string.remove, R.string.app_store)) assertFalse("$d", a.getString(x) in d)
        }
    }

    /** There was one list for both. Whoever had changed it keeps what is in it, after an update as after restoring an old backup. */
    @Test fun oneListBecomesTwo() {
        assertEquals("nothing changed, nothing to do", false, Prefs(app).sp.contains(P.popupItemsDrawer.key))
        p.sp.edit().putStringSet(P.popupItems.key, setOf("INFO", "REMOVE")).commit(); assertEquals(setOf("INFO", "HIDE"), Prefs(app)[P.popupItemsDrawer])
        p.putAll(mapOf(P.popupItems.key to setOf("STORE", "REMOVE")), clearFirst = true); assertEquals(setOf("STORE", "HIDE"), p[P.popupItemsDrawer])
        p.putAll(mapOf(P.popupItems.key to setOf("STORE"), P.popupItemsDrawer.key to setOf("INFO")), clearFirst = true); assertEquals("a newer backup has both", setOf("INFO"), p[P.popupItemsDrawer])
    }

    @Test fun targetsWhileDraggingCanBeOff() {
        install("t.a" to "Alpha")
        for (on in listOf(true, false)) { p[P.dropTargets] = on; launcher { a ->
            home("Alpha", "t.a"); val v = a.icon("Alpha"); val at = IntArray(2).also(v::getLocationInWindow); val root = a.window.decorView; val began = android.os.SystemClock.uptimeMillis()
            fun touch(action: Int, dy: Float) { MotionEvent.obtain(began, android.os.SystemClock.uptimeMillis(), action, at[0] + v.width / 2f, at[1] + v.height / 3f + dy, 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; root.dispatchTouchEvent(it); it.recycle() } }
            touch(MotionEvent.ACTION_DOWN, 0f); settle(); touch(MotionEvent.ACTION_MOVE, 60f); touch(MotionEvent.ACTION_MOVE, 320f); settle(); assertTrue(a.isDragging); a.picture("drag-$on")
            assertEquals(on, a.getString(R.string.menu_uninstall) in a.texts())
            touch(MotionEvent.ACTION_UP, 320f); settle(); assertFalse(a.isDragging); assertEquals("it still moves", true, app.store.items.single().y > 3f)
        } }
    }

    @Test fun theDrawersSearchBarHasALookOfItsOwn() {
        install("t.a" to "Alpha", "t.b" to "Beta")
        fun bar(a: LauncherActivity): BarWithButtons { a.openDrawer(); settle(); return a.shown().filterIsInstance<BarWithButtons>().single { it !is SearchBar } }
        launcher { a -> val b = bar(a); assertNull(b.foreground); assertEquals(0f, b.elevation); assertEquals("only the field", 1, b.childCount) }
        p[P.drawerSearchOutline] = true; p[P.drawerSearchShadow] = true; p[P.drawerSearchRadius] = 4; p[P.drawerSearchButtons] = setOf("DATE", "VOICE", "WEATHER"); p[P.drawerSearchColor] = 0xFF204060.toInt()
        launcher { a ->
            val b = bar(a); a.picture("drawer-search"); assertNotNull(b.foreground); assertEquals("its shadow is not Android's, which lies beneath it too: see ShadeTest", 0f, b.elevation)
            assertTrue(a.shown().any { it.contentDescription == a.getString(R.string.action_voice_search) }); assertEquals("no weather without a yes", 3, b.childCount)
            val f = b.all().filterIsInstance<EditText>().single(); assertEquals("readable on its own colour", Color.WHITE, f.currentTextColor); assertTrue("room to type", f.width > b.width / 3)
            f.setText("bet"); settle(); assertEquals(listOf("Beta"), a.shown().filterIsInstance<IconView>().map { it.label })
        }
    }

    @Test fun searchesAreRememberedOnlyIfWanted() {
        install("t.a" to "Alpha")
        fun search(a: LauncherActivity, q: String) { a.openSearch(q); settle(); a.actions.webSearch(q); settle(); a.closeSearch(); settle() }
        launcher { a -> search(a, "cats"); assertEquals(emptyList<String>(), Searches.all(app)) }
        p[P.searchHistory] = true
        launcher { a ->
            for (q in listOf("cats", "dogs", "Cats ")) search(a, q); assertEquals("newest first, each once", listOf("Cats", "dogs"), Searches.all(app))
            a.openSearch("alph"); settle(); a.icon("Alpha").performClick(); settle(); assertEquals("not what only led to an app", 2, Searches.all(app).size); a.closeSearch(); settle()
            a.openSearch(); settle(); a.picture("recent-searches"); assertTrue(a.getString(R.string.recent_searches) in a.texts()); a.press("dogs"); assertEquals("dogs", a.shown().filterIsInstance<EditText>().last().text.toString())
            a.closeSearch(); settle(); a.openSearch(); settle(); a.press(R.string.forget_searches); assertEquals(emptyList<String>(), Searches.all(app)); assertFalse(a.getString(R.string.recent_searches) in a.texts())
        }
        Searches.add(app, "secret thing"); val out = ByteArrayOutputStream(); MiraBackup.write(app.store.snapshot(p), out)
        assertFalse(java.util.zip.ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence(z::getNextEntry).any { "secret thing" in z.readBytes().decodeToString() } }); assertFalse("secret thing" in Report.write(app))
        repeat(20) { Searches.add(app, "words $it") }; assertEquals(8, Searches.all(app).size); assertEquals("words 19", Searches.all(app).first())
    }

    @Test fun badgesCanBeSquareAndHaveAnOutline() {
        val size = 200; val red = 0xFFFF0000.toInt(); val ink = Look.textOn(red)
        fun draw(round: Float, outline: Boolean): Bitmap {
            val v = IconView(app, CellStyle(app, p, P.desktopCell)); v.folder = emptyList(); v.folderLook = FolderLook("GRID", "CIRCLE", Color.BLUE); v.badge = 1; v.badgeLook = BadgeLook("DOT", "TOP_RIGHT", 2f, red, round, outline)
            v.measure(makeMeasureSpec(size, EXACTLY), makeMeasureSpec(size, EXACTLY)); v.layout(0, 0, size, size)
            return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        }
        fun Bitmap.count(c: Int) = (0 until size).sumOf { x -> (0 until size).count { getPixel(x, it) == c } }
        val circle = draw(1f, false).count(red); val square = draw(0f, false).count(red); assertTrue("$circle of $square", circle in square * 7 / 10..square * 85 / 100); assertTrue(draw(.5f, false).count(red) in circle + 1 until square)
        assertEquals(0, draw(1f, false).count(ink)); assertTrue(draw(1f, true).count(ink) > 5)
    }

    @Test fun outlinesAreAsThickAsTheUserWants() {
        val n = 300; val ink = Color.GREEN
        fun view(fill: IconView.() -> Unit): Bitmap { val v = IconView(app, CellStyle(app, p, P.desktopCell)).apply { alone = true; fill(); layout(0, 0, n, n) }; return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
        fun Bitmap.count(is_: (Int) -> Boolean) = (0 until n).sumOf { x -> (0 until n).count { is_(getPixel(x, it)) } }
        fun Bitmap.wide() = (0 until n).count { x -> (0 until n).any { Color.alpha(getPixel(x, it)) > 0 } }
        // A badge: twice the outline is twice as much of its colour, and the number keeps its room.
        val badges = listOf(1f, 2f, 3f).map { t -> view { folder = emptyList(); folderLook = FolderLook("GRID", "CIRCLE", Color.BLUE); badge = 8; badgeLook = BadgeLook("NUMERIC", "TOP_RIGHT", 3f, Color.RED, 1f, true, Color.WHITE, ink, t) } }
        val lines = badges.map { b -> b.count { it == ink } }; assertTrue("$lines", lines[1] > lines[0] * 1.7 && lines[2] > lines[1] * 1.3)
        assertEquals("as much room for the number", badges[0].count { it == Color.RED }.toFloat(), badges[2].count { it == Color.RED }.toFloat(), 60f)
        // A folder does not grow with its outline.
        val folders = listOf(1f, 4f).map { t -> view { folder = emptyList(); folderLook = FolderLook("GRID", "SQUIRCLE", Color.BLUE, true, line = t) } }
        val (thin, thick) = folders.map { b -> b.count { Color.alpha(it) == 255 && it != Color.BLUE } }; assertTrue("$thin $thick", thick > thin * 2); assertEquals(folders[0].wide().toFloat(), folders[1].wide().toFloat(), 1f)
        // Both are what the settings say.
        p[P.badgeLineWidth] = 250; assertEquals(2.5f, BadgeLook.of(p, null).thick); p[P.folderIconLine] = 200; p[P.folderInside] = false
        Look(app, p).run { folder(p, desktop(app)) }.let { assertEquals(app.dp(1) * 2f, it.line(app)); assertFalse(it.keeps); assertFalse(it.inner.keeps); assertFalse(it.colored(Color.RED).keeps) }
    }

    @Test fun iconsMayReachOverTheBorderOfTheirFolder() {
        val n = 300; val red = Bitmap.createBitmap(90, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        fun draw(keeps: Boolean): Bitmap { val v = IconView(app, CellStyle(app, p, P.desktopCell)).apply { alone = true; folder = List(9) { red }; folderLook = FolderLook("GRID", "HEXAGON", Color.BLUE, true, keeps = keeps); layout(0, 0, n, n) }
            return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)); System.getenv("PICTURES")?.let { d -> java.io.File(d, "folder-keeps-$keeps.png").outputStream().use { o -> it.compress(Bitmap.CompressFormat.PNG, 100, o) } } } }
        fun Bitmap.red() = (0 until n).sumOf { x -> (0 until n).count { getPixel(x, it) == Color.RED } }
        val cut = draw(true).red(); val whole = draw(false).red(); assertTrue("$cut of $whole", whole > cut * 1.05)
    }
}
