package app.miralauncher

import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.Choice
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.P
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.Mine
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.Shelf
import java.io.FileNotFoundException
import app.miralauncher.ui.LauncherActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.fakes.RoboMenu
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowDialog

/** Choosing a theme or a wallpaper: one phone after the other, or all of them at once. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h800dp-xhdpi")
class PickTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())
    private val p get() = app.prefs
    private val themes get() = Themes(app)
    @After fun close() = ShadowDialog.reset()

    internal class Page(val of: ActivityScenario<PickActivity>) {
        val a: PickActivity get() { lateinit var x: PickActivity; of.onActivity { x = it }; return x }
        fun <T : View> v(id: Int): T = a.findViewById(id)!!
        val name get() = v<TextView>(R.id.pick_name).text.toString()
        val use get() = v<TextView>(R.id.pick_use)
        val table get() = v<View>(R.id.pick_table)
        fun rest() { for (i in 0 until 400) { settle(); if (a.window.decorView.all().none { it is ImageView && it.isShown && it.drawable == null && it.width > 60 && (it.parent as? View)?.alpha != 0f && it.parent.parent === table }) break; Thread.sleep(20) }; Thread.sleep(300); settle() }
        /** With the keys, until it is there. */
        fun to(words: String) { for (d in listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT)) for (i in 0 until 40) { if (name == words) return; if (!table.onKeyDown(d, KeyEvent(KeyEvent.ACTION_DOWN, d))) break; settle() }; assertEquals(words, name) }
        fun menu(): List<String> { val m = RoboMenu(a); a.onCreateOptionsMenu(m); return (0 until m.size()).map { "${m.getItem(it).title}" } }
        fun menu(words: Int) { val m = RoboMenu(a); a.onCreateOptionsMenu(m); (0 until m.size()).map(m::getItem).first { "${it.title}" == a.getString(words) }.let { (it as RoboMenuItem).click() }; settle() }
        val ask get() = ShadowDialog.getLatestDialog() as AlertDialog
        fun pick(i: Int) { shadowOf(ask.listView).performItemClick(i); settle() }
        fun asked() = ask.listView.run { (0 until adapter.count).map { adapter.getItem(it).toString() } }
        /** All at once: whether it is in use, and its name. */
        fun cards(): List<Pair<Boolean, String>> { val l = v<androidx.recyclerview.widget.RecyclerView>(R.id.pick_all)
            return (0 until l.adapter!!.itemCount).mapNotNull { n -> l.scrollToPosition(n); settle(); l.findViewHolderForAdapterPosition(n)!!.itemView.takeIf { it.id == R.id.theme_card || it.id == R.id.theme_add }?.let { c -> c.isSelected to c.all().filterIsInstance<TextView>().last().text.toString() } } }
        fun swipe(by: Float) { val t = android.os.SystemClock.uptimeMillis(); val w = table.width; val y = table.height / 2f
            for (k in 0..8) MotionEvent.obtain(t, t + k * 16, if (k == 0) MotionEvent.ACTION_DOWN else if (k == 8) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE, w / 2f + by * w * minOf(k, 7) / 7, y, 0).let { table.dispatchTouchEvent(it); it.recycle() }; settle() }
        fun texts() = a.window.decorView.all().filter { it.isShown }.mapNotNull { (it as? TextView)?.text?.toString() }
    }
    private fun open(walls: Boolean, f: Page.() -> Unit) = ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls)).use { s -> Page(s).run { rest(); f() } }
    private fun s(id: Int) = app.getString(id)
    private fun photo(c: Int) = Bitmap.createBitmap(300, 600, Bitmap.Config.ARGB_8888).also { it.eraseColor(c); for (x in 0 until 300) for (y in 300 until 600) it.setPixel(x, y, Color.rgb(x * 255 / 300, 120, y * 255 / 600)) }

    @Test fun lookAtIt() {
        Mine.add(app, photo(Color.CYAN), android.graphics.RectF(0f, 0f, 276f, 600f)); themes.keep(ThemeFile.current(app, "My own"))
        open(false) { a.picture("pick-theme"); to(s(R.string.theme_neon)); rest(); a.picture("pick-neon"); to(s(R.string.theme_ridge)); rest(); a.picture("pick-ridge"); menu(R.string.see_all); rest(); a.picture("pick-all") }
        open(true) { a.picture("pick-walls"); to(s(R.string.theme_ridge)); rest(); a.picture("pick-wall-ridge"); v<View>(R.id.pick_lock).performClick(); rest(); a.picture("pick-wall-lock"); to(s(R.string.wallpaper_add_own)); rest(); a.picture("pick-plus"); to(s(R.string.wallpaper_my_photo)); rest(); a.picture("pick-photo"); menu(R.string.see_all); rest(); a.picture("pick-walls-all") }
    }
    @Test @Config(qualifiers = "w800dp-h392dp-land-xhdpi") fun lookLying() = open(false) { to(s(R.string.theme_neon)); rest(); a.picture("pick-land") }
    @Test @Config(qualifiers = "ar-w320dp-h600dp-xhdpi") fun lookSmall() = open(false) { to(s(R.string.theme_neon)); rest(); a.picture("pick-ar") }

    private val own get() = themes.ready().map { it.name }

    /** Keys and taps that come faster than it moves all count, and one that is pressed a moment after the other does not stop it on the way. */
    @Test fun nothingIsTooQuickForIt() = open(false) {
        fun key(k: Int) = table.onKeyDown(k, KeyEvent(KeyEvent.ACTION_DOWN, k))
        fun wait(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
        fun tap(part: Float) { val t = android.os.SystemClock.uptimeMillis(); for (k in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t + 10, k, table.width * part, table.height / 2f, 0).let { table.dispatchTouchEvent(it); it.recycle() } }
        val names = List(5) { i -> if (i > 0) { key(KeyEvent.KEYCODE_DPAD_RIGHT); settle() }; name }; assertEquals(5, names.toSet().size)
        // It only takes its time with animations on, which the simulated phone does not begin with.
        fun speed(x: Float) = org.robolectric.util.ReflectionHelpers.callStaticMethod<Any?>(android.animation.ValueAnimator::class.java, "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, x))
        val was = org.robolectric.util.ReflectionHelpers.callStaticMethod<Float>(android.animation.ValueAnimator::class.java, "getDurationScale"); speed(1f)
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        try {
        // One wait is one picture here, however long it is.
        fun arrive() = repeat(30) { wait(20) }
        repeat(4) { key(KeyEvent.KEYCODE_DPAD_LEFT); wait(20) }; arrive(); assertEquals("four keys at once", names[0], name)
        repeat(3) { tap(.96f); wait(20) }; arrive(); assertEquals("three taps at once", names[3], name)
        tap(.04f); wait(20); tap(.5f); arrive(); assertEquals("a tap in the middle lets it arrive", names[2], name); assertTrue("and opens nothing", !a.isFinishing)
        } finally { org.robolectric.shadows.ShadowChoreographer.setPaused(false); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(1)); speed(was) }
    }

    @Test fun swipesLeadFromOneToTheNext() = open(false) {
        assertEquals(own[0], name); swipe(-.5f); assertEquals(own[1], name); swipe(-.5f); assertEquals(own[2], name); swipe(.5f); assertEquals(own[1], name); swipe(.03f); assertEquals("not far enough", own[1], name)
        swipe(.5f); swipe(.5f); assertEquals("there is none before", own[0], name)
        val chosen = v<androidx.recyclerview.widget.RecyclerView>(R.id.pick_strip).let { l -> (0 until l.childCount).map(l::getChildAt).filter { it.isSelected } }; assertEquals("the small one is marked", 1, chosen.size)
    }
    @Test @Config(qualifiers = "ar-w392dp-h800dp-xhdpi") fun swipesAreTheOtherWayRoundInArabic() = open(false) { assertEquals(own[0], name); swipe(-.5f); assertEquals(own[0], name); swipe(.5f); assertEquals(own[1], name) }

    @Test fun aThemeIsPutOn() = open(false) {
        to(s(R.string.theme_ridge)); assertEquals(s(R.string.theme_apply), use.text.toString()); val before = p[P.iconStyle]; use.performClick(); rest(); val ridge = themes.ready().first { it.id == "mira.ridge" }
        assertEquals("GLYPH", p[P.iconStyle]); assertEquals(0, themes.wears(ridge)); assertEquals(s(R.string.theme_in_use), use.text.toString()); assertFalse(use.isEnabled); assertEquals(s(R.string.theme_ridge), name)
        menu(R.string.see_all); assertEquals(listOf(s(R.string.theme_ridge)), cards().filter { it.first }.map { it.second }); a.onBackPressedDispatcher.onBackPressed(); settle()
        assertTrue(s(R.string.undo_theme) in menu()); menu(R.string.undo_theme); assertEquals(before, p[P.iconStyle]); assertTrue(use.isEnabled)
    }

    /** What is left out of a theme keeps what the user had. */
    @Test fun partsCanBeLeftOut() { p[P.iconShape] = "HEXAGON"; p[P.drawerColor] = 0xFF102030.toInt()
        open(false) { to(s(R.string.theme_ridge)); v<View>(R.id.pick_parts).performClick(); settle(); ask.window!!.decorView.picture("pick-parts"); assertEquals(listOf(R.string.colours, R.string.icons, R.string.menu_wallpaper).map(::s), asked())
            pick(1); ask.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); rest(); use.performClick(); rest()
            assertEquals("HEXAGON", p[P.iconShape]); assertEquals("NORMAL", p[P.iconStyle]); assertEquals(0x3A2547, p[P.drawerColor] and 0xFFFFFF); assertFalse(use.isEnabled)
            v<View>(R.id.pick_parts).performClick(); settle(); pick(0); ask.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); rest(); assertTrue("that is another choice", use.isEnabled); use.performClick(); rest(); assertEquals("HEXAGON", p[P.iconShape]) }
        assertEquals(setOf(Choice.COLORS, Choice.ICONS), themes.again(themes.ready().first { it.id == "mira.ridge" }, 0).leave) }

    /** Only themes that are not the same in the dark have the two ways. */
    @Test fun lightAndDarkAreShown() {
        // Before Android 10 a phone has no dark mode to follow, so there it takes a theme that goes by the time.
        p[P.nightMode] = "TIME"; themes.keep(ThemeFile.current(app, "Both")); p[P.nightMode] = P.nightMode.default; open(false) {
        to(s(R.string.theme_neon)); assertNull(a.findViewById(R.id.theme_night)); to(own[0]); to(themes.ready().firstOrNull { themes.changes(it.first) }?.name ?: "Both")
        v<View>(R.id.theme_night).performClick(); settle(); assertTrue(v<View>(R.id.theme_night).isSelected); rest(); a.picture("pick-night"); v<View>(R.id.theme_day).performClick(); settle(); assertTrue(v<View>(R.id.theme_day).isSelected); assertEquals("only looked at", "OFF", p[P.nightMode].let { if (it == P.nightMode.default) "OFF" else it })
    } }

    @Test fun aThemeIsTriedOnTheHomeScreen() { p[P.onboarded] = true
        open(false) { to(s(R.string.theme_ridge)); table.performClick(); val i = shadowOf(a).nextStartedActivity; assertEquals(LauncherActivity.TRIAL, i.getStringExtra(LauncherActivity.EXTRA_PREVIEW)); assertTrue(a.isFinishing)
            ActivityScenario.launch<LauncherActivity>(i).use { s -> s.onActivity { l -> settle(); l.findViewById<View>(R.id.way_back).performClick(); settle(); val to = shadowOf(l).nextStartedActivity; assertEquals("looks", to.getStringExtra(SettingsScreen.EXTRA_PAGE)); assertNull("not by way of the page of the theme", shadowOf(l).nextStartedActivity)
                val c = org.robolectric.Robolectric.buildActivity(SettingsScreen::class.java, to).setup(); settle(); assertEquals(PickActivity::class.java.name, generateSequence { shadowOf(c.get()).nextStartedActivity }.last().component!!.className); c.close() } } }
        ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls = false, back = true)).use { s -> Page(s).run { rest(); assertEquals("the same one again", s(R.string.theme_ridge), name) } } }

    /** The photo the user has placed is the next to be seen, can be put on, and can be taken away again with a way back. */
    @Test fun ownPhotosStay() { val b = Mine.add(app, photo(Color.CYAN), android.graphics.RectF(0f, 0f, 276f, 600f)); PickActivity.want = "photo:" + b.file.name
        open(true) { val mine = s(R.string.wallpaper_my_photo); assertEquals(mine, name); to(s(R.string.theme_neon)); to(mine)
            v<View>(R.id.pick_remove).performClick(); settle(); assertNotEquals(mine, name); assertEquals("$name", emptyList<Mine.Photo>(), Mine.all(app)); assertTrue("${texts()}", s(R.string.undo) in texts())
            a.window.decorView.all().first { (it as? TextView)?.text?.toString() == s(R.string.undo) }.performClick(); settle(); assertEquals(mine, name); assertEquals(1, Mine.all(app).size)
            use.performClick(); settle(); pick(0); for (i in 0 until 200) { settle(); if (s(R.string.theme_in_use) in texts()) break; Thread.sleep(25) }
            assertTrue("${texts()}", s(R.string.theme_in_use) in texts()); assertNull("one that is in use is not taken away", a.findViewById(R.id.pick_remove)) }
        open(true) { assertEquals("it is in the middle the next time", s(R.string.wallpaper_my_photo), name) } }

    /** Its picture may still have to be made when a photo is removed, or when the page is closed. Neither may end Mira, nor is anything made for a closed page. */
    @Test fun aPictureOfSomethingGoneIsLeftOut() { val before = Thread.getDefaultUncaughtExceptionHandler(); var fell: Throwable? = null; Thread.setDefaultUncaughtExceptionHandler { _, e -> fell = e }
        try { var made = 0; fun entry(n: String, f: () -> Unit) = Shelf.Entry(n, "gone $n", draw = { w, h -> f(); made++; Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }) { }
            lateinit var v: ImageView; open(true) { v = ImageView(a); Shelf.run { v.show(entry("photo") { throw FileNotFoundException() }, 10, 10); v.show(entry("next") { }, 10, 10) }; for (i in 1..200) { settle(); if (v.drawable != null) break; Thread.sleep(10) }; assertEquals("the next one is made", 1, made) }
            Shelf.run { v.show(entry("closed") { }, 10, 10) }; Thread.sleep(300); assertEquals("nobody sees it", 1, made); assertNull("$fell", fell)
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) } }

    @Test fun itIsTheSameAfterTurningThePhone() = open(true) { to(s(R.string.theme_ridge)); v<View>(R.id.pick_lock).performClick(); settle(); of.recreate(); rest(); assertEquals(s(R.string.theme_ridge), name); assertTrue(v<View>(R.id.pick_lock).isSelected); menu(R.string.see_all); of.recreate(); rest(); assertTrue(cards().size > 5) }
}
