package app.miralauncher

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Looks
import app.miralauncher.model.P
import app.miralauncher.settings.IconScene
import app.miralauncher.settings.IconStudio
import app.miralauncher.settings.Page
import app.miralauncher.settings.Past
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page on which icons are designed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class BenchTest {
    private val app get() = TestPhone.app
    private fun phone() = TestPhone.install("t.a" to "Mail", "t.b" to "Maps", "t.c" to "Notes", "t.d" to "Music", "t.e" to "Camera", "t.f" to "Clock", "t.g" to "Files", "t.h" to "Phone", "t.i" to "Books")
    private fun open(tab: Int = 0, f: (IconStudio) -> Unit) { phone(); ActivityScenario.launch<IconStudio>(IconStudio.intent(app, tab)).use { s -> s.onActivity { a -> ready(a); f(a) } } }
    private fun scene(a: IconStudio) = a.findViewById<IconScene>(R.id.bench_scene)
    /** Once everything that was asked for is drawn. */
    private fun ready(a: IconStudio) { val end = System.currentTimeMillis() + 15_000; settle(); repeat(4) { Thread.sleep(40); settle() }
        while (System.currentTimeMillis() < end && (scene(a).icons.any { it == null } || scene(a).parts.isEmpty() || tiles(a).any { t -> t.all().filterIsInstance<android.widget.ImageView>().any { it.drawable == null } })) { Thread.sleep(30); settle() } }
    private fun tiles(a: IconStudio) = a.findViewById<View>(R.id.bench_panel).all().filter { it is LinearLayout && it.isClickable }.toList()
    private fun tap(a: IconStudio, name: String) { val v = a.window.decorView.all().firstOrNull { it.isShown && it.isClickable && (it.contentDescription?.toString() == name || it.contentDescription == null && (it as? TextView)?.text?.toString() == name) }
        assertTrue("$name is there: ${a.window.decorView.all().filter { it.isClickable }.mapNotNull { it.contentDescription ?: (it as? TextView)?.text }.toList()}", v != null); v!!.performClick(); ready(a) }
    private fun tab(a: IconStudio, i: Int) { (a.findViewById<ViewGroup>(R.id.bench_tabs).getChildAt(0) as ViewGroup).getChildAt(i).performClick(); ready(a) }
    private fun look(b: Bitmap?) = b!!.let { IntArray(it.width * it.height).also { o -> b.getPixels(o, 0, b.width, 0, 0, b.width, b.height) }.toList() }
    private fun slide(a: IconStudio, name: String, to: Int, over: Boolean = true) { val s = a.window.decorView.all().filterIsInstance<SeekBar>().first { it.contentDescription == name }
        val l = SeekBar::class.java.getDeclaredField("mOnSeekBarChangeListener").apply { isAccessible = true }[s] as SeekBar.OnSeekBarChangeListener; l.onStartTrackingTouch(s); s.progress = to; l.onProgressChanged(s, to, true); if (over) l.onStopTrackingTouch(s); ready(a) }

    @Test fun everyTabInPictures() {
        Looks.LEATHER.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO
        open { a -> for (i in 0..6) { tab(a, i); a.picture("bench-$i") }; tab(a, 1); tap(a, "Layers"); a.picture("bench-layers"); tap(a, "Customize"); a.picture("bench-corners"); tab(a, 2); tap(a, "Glass"); a.picture("bench-glass") }
    }

    /** On every version of Android, also those where tests cannot bring apps of their own. */
    @Test fun everyTabWorksOnEveryVersion() { ActivityScenario.launch<IconStudio>(IconStudio.intent(app)).use { s -> s.onActivity { a -> ready(a); tap(a, "Wood"); assertTrue(Looks.WOOD.on(app.prefs)); val wood = scene(a).parts.mapValues { look(it.value) }
        for ((i, name) in listOf("Star", "Glass", "Leather", "Main color", "Line", "Sunset").withIndex()) { tab(a, i + 1); tap(a, name); val bar = a.findViewById<View>(R.id.bench_panel).all().filterIsInstance<SeekBar>().first(); slide(a, bar.contentDescription.toString(), bar.max / 3); assertTrue("$name is marked as changed", a.findViewById<View>(R.id.bench_reset) != null) }
        tap(a, "Layers"); a.picture("bench-all-${android.os.Build.VERSION.SDK_INT}"); assertEquals("STAR", app.prefs[P.iconShape]); assertEquals(Triple("LEATHER", "LINE", "SUNSET"), Triple(app.prefs[P.studioTexture], app.prefs[P.studioEdge], app.prefs[P.studioFilter])); assertTrue(app.prefs[P.studioGlass])
        for ((part, was) in wood) assertNotEquals("$part", was, look(scene(a).parts[part])) } } }

    private class Bars(val a: IconStudio) { init { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(a.window.decorView, androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars(), androidx.core.graphics.Insets.of(0, a.dp(36), 0, a.dp(40))).build()); settle(); settle() } }
    /** A phone whose bars leave less, and whose letters are wider. What a taller one shows is there as well. */
    @Config(qualifiers = "w359dp-h802dp-xxhdpi")
    @Test fun everythingIsThereBetweenTheBarsOfAPhone() = open { a ->
        Bars(a); tap(a, "Wood"); tap(a, "Layers"); a.picture("bench-bars"); val s = scene(a); assertTrue("${s.height}", s.height < a.dp(320)); val box = android.graphics.Rect(); s.getGlobalVisibleRect(box)
        val foot = android.graphics.Rect().also { a.findViewById<View>(R.id.bench_compare).getGlobalVisibleRect(it) }; var under = box.top
        for (id in listOf(R.id.bench_layer_6, R.id.bench_layer_5, R.id.bench_layer_4, R.id.bench_layer_3, R.id.bench_layer_2, R.id.bench_layer_1)) { val v = a.findViewById<TextView>(id); val at = android.graphics.Rect(); assertTrue("${v?.text}", v != null && v.isShown && v.getGlobalVisibleRect(at)); assertEquals("all of it", v!!.height, at.height())
            assertTrue("${v.text} is below the one before", at.top >= under); assertTrue("${v.text} is high enough", v.height >= a.dp(24)); under = at.bottom }
        assertTrue("above the buttons", under <= foot.top); val tabs = a.findViewById<ViewGroup>(R.id.bench_tabs); assertTrue("all tabs at once: ${tabs.getChildAt(0).width} in ${tabs.width}", tabs.getChildAt(0).width <= tabs.width)
        assertTrue("what was changed can be taken back where it was chosen", a.findViewById<View>(R.id.bench_reset) != null); tap(a, "Reset"); assertEquals("NORMAL", app.prefs[P.iconStyle])
    }

    /** What can be chosen stays where it is under the finger, and there is no empty room above it for something that may come. */
    @Test fun nothingMovesWhenSomethingIsChosen() = open { a -> for ((i, name) in listOf("Wood", "Star", "Glass", "Leather", "Main color", "Line", "Sunset").withIndex()) { tab(a, i)
        fun top(): Int { val at = IntArray(2); tiles(a).first().getLocationInWindow(at); return at[1] }
        val was = top(); val tabs = a.findViewById<View>(R.id.bench_tabs).let { v -> IntArray(2).also(v::getLocationInWindow)[1] + v.height }; assertTrue("$name: ${was - tabs}", was - tabs in 0..a.dp(24))
        tap(a, name); assertEquals(name, was, top()); assertTrue("$name can be taken back", a.findViewById<View>(R.id.bench_reset) != null) } }

    private fun drawn(f: () -> Unit): Int { val n = app.icons.drawn.get(); f(); return app.icons.drawn.get() - n }
    /** Right in the end is not enough: what is there already is not drawn once more on the way. */
    @Test fun onlyWhatChangesIsDrawn() { Looks.WOOD.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; open { a ->
        for (i in 1..6) tab(a, i) // each has pictures of its own, once
        for (i in 0..6) assertEquals("tab $i, seen before", 0, drawn { tab(a, i) })
        tab(a, 4); assertEquals("under the finger, only the eight in the preview", 8, drawn { slide(a, "Size", 40, over = false); ready(a) })
        assertEquals("once it is set, the layers and the four to choose from, but not the preview again", 5 + 4, drawn { slide(a, "Size", 40); ready(a) })
        tap(a, "Layers"); assertEquals("they are known", 0, drawn { tap(a, "Icons"); tap(a, "Layers") })
    } }

    /** Everything else waits for a pause, so that it does not hold up what the user looks at, and is there once they leave. */
    @Test fun allOtherIconsWaitUntilTheUserRests() { phone(); app.icons.refresh(); ActivityScenario.launch<IconStudio>(IconStudio.intent(app, 5)).use { s ->
        s.onActivity { a -> ready(a); tap(a, "Line"); tap(a, "Glow"); tap(a, "Line"); assertTrue(app.icons.held); assertFalse("still to be drawn", app.icons.ready) }
        s.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); val end = System.currentTimeMillis() + 15_000; while (!app.icons.ready && System.currentTimeMillis() < end) { Thread.sleep(20); settle() }; assertTrue(app.icons.ready); assertFalse(app.icons.held)
    } }

    /** Somebody who only looks around keeps the icons they have. */
    @Test fun lookingChangesNothing() { val was = app.prefs.snapshot(); open { a -> for (i in 0..6) tab(a, i); tap(a, "Layers") }; assertEquals(was, app.prefs.snapshot()) }

    @Test fun whatIsChosenIsWhatIconsLookLike() = open { a ->
        val first = look(scene(a).icons[0]); tap(a, "Wood"); assertEquals(Icons.STUDIO, app.prefs[P.iconStyle]); assertTrue(Looks.WOOD.on(app.prefs)); val wood = look(scene(a).icons[0]); assertNotEquals(first, wood)
        tab(a, 5); tap(a, "Glow"); assertEquals("GLOW", app.prefs[P.studioEdge]); assertNotEquals(wood, look(scene(a).icons[0])); a.findViewById<View>(R.id.bench_undo).performClick(); ready(a); assertEquals("NONE", app.prefs[P.studioEdge]); assertEquals(wood, look(scene(a).icons[0]))
        a.findViewById<View>(R.id.bench_redo).performClick(); ready(a); assertEquals("GLOW", app.prefs[P.studioEdge]); tap(a, "Reset"); assertEquals("NONE", app.prefs[P.studioEdge]); assertEquals("only this tab", "WOOD", app.prefs[P.studioTexture])
        tab(a, 0); tap(a, "As the apps"); assertEquals("NORMAL", app.prefs[P.iconStyle]); assertEquals(first, look(scene(a).icons[0]))
    }

    /** The icon as its app has it is what a first change begins with. */
    @Test fun aFirstChangeAddsToTheIconAsItIs() = open(5) { a -> tap(a, "Line"); assertEquals("KEEP", app.prefs[P.studioTile]); assertEquals("LINE", app.prefs[P.studioEdge]); tab(a, 4); tap(a, "Carved in"); assertEquals("there is a symbol now", "SAME", app.prefs[P.studioTile]); assertEquals("CARVED", app.prefs[P.studioRelief]) }

    /** Under the finger it is only shown. When it is let go, it is set, and that is one step. */
    @Test fun aSliderIsSeenOnTheWayAndIsOneStep() { Looks.WOOD.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; open(4) { a ->
        val was = look(scene(a).icons[0]); val size = app.prefs[P.studioSize]; slide(a, "Size", 0, over = false); assertEquals(size, app.prefs[P.studioSize]); val small = look(scene(a).icons[0]); assertNotEquals(was, small); assertFalse(Past.of(app).canUndo)
        slide(a, "Size", 0); assertEquals(50, app.prefs[P.studioSize]); assertEquals(small, look(scene(a).icons[0])); Past.of(app).undo(); ready(a); assertEquals(size, app.prefs[P.studioSize]); assertFalse(Past.of(app).canUndo)
    } }

    @Test fun shapesCanBeMadeOver() = open(1) { a ->
        tap(a, "Star"); assertEquals("STAR", app.prefs[P.iconShape]); slide(a, "Points", 4); assertEquals("STAR;n=7", app.prefs.shape(P.iconShape)); tap(a, "Square"); assertEquals("ROUNDED", app.prefs[P.iconShape])
        tap(a, "Customize"); tap(a, "Top-right corner"); tap(a, "Cut off"); assertEquals("CUT", app.prefs[P.corners[1]]); assertEquals("ROUNDED", app.prefs[P.corners[0]]); slide(a, "Corner size", 75); assertEquals(listOf(0, 80, 0, 0), P.cornerSizes.map { app.prefs[it] })
        tap(a, "All corners"); tap(a, "Curved inward"); assertEquals(setOf("SCOOP"), P.corners.map { app.prefs[it] }.toSet())
    }
    /** An octagon is a polygon with eight sides here, and stays one if that is changed. */
    @Test fun olderShapesGoOnFromWhatTheyAre() { app.prefs[P.iconShape] = "OCTAGON"; open(1) { a -> assertEquals("nothing is set by looking", "OCTAGON", app.prefs[P.iconShape]); slide(a, "Sides", 6); assertEquals("POLYGON", app.prefs[P.iconShape]); assertEquals("POLYGON;n=9;turn=23", app.prefs.shape(P.iconShape)) } }

    /** Settings search leads to the tab that has it, and the old way in leads here. */
    @Test fun theSettingsLeadHere() { phone(); val shadow = org.robolectric.Shadows.shadowOf(app)
        ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "icons")).use { s -> s.onActivity { a -> settle(); while (shadow.nextStartedActivity != null) { }; a.press("Icon studio"); settle(); assertEquals(IconStudio::class.java.name, shadow.nextStartedActivity.component!!.className) } }
        assertEquals(3, Page.apart(app, "icons_studio", "Texture").getIntExtra("tab", -1)); assertEquals(0, Page.apart(app, "icons_studio").getIntExtra("tab", -1)) }
    /** Themed icons are a way of their own, and a design takes their place. */
    @Test fun aDesignTakesThePlaceOfThemedIcons() { app.prefs[P.monochrome] = true; open { a -> tap(a, "Leather"); assertFalse(app.prefs[P.monochrome]); assertEquals(Icons.STUDIO, app.prefs[P.iconStyle]); tap(a, "Surprise me"); assertEquals(Icons.STUDIO, app.prefs[P.iconStyle]); a.findViewById<View>(R.id.bench_undo).performClick(); ready(a); assertTrue(Looks.LEATHER.on(app.prefs)) } }
    @Test fun turningThePhoneKeepsThePlace() { phone(); ActivityScenario.launch<IconStudio>(IconStudio.intent(app, 3)).use { s -> s.onActivity { a -> ready(a); tab(a, 5); tap(a, "Line"); tap(a, "Layers") }; s.recreate(); s.onActivity { a -> ready(a); assertTrue(scene(a).layers); assertEquals("Line", tiles(a).first { it.isSelected }.contentDescription); assertTrue(a.findViewById<View>(R.id.bench_undo).isEnabled); assertTrue("it is still known what was changed", a.findViewById<View>(R.id.bench_reset) != null) } } }

    @Test fun numbersCanBeTyped() { Looks.WOOD.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; open(4) { a ->
        tap(a, "Size: ${app.prefs[P.studioSize]}%. Type a number"); val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog; d.findViewById<TextView>(R.id.bench_number)!!.text = "133"; d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); ready(a); assertEquals(133, app.prefs[P.studioSize]) } }

    /** Held down, it shows what icons looked like when the user came here. */
    @Test fun comparing() = open { a -> val first = look(scene(a).icons[0]); tap(a, "Wood"); val now = look(scene(a).icons[0]); val v = a.findViewById<View>(R.id.bench_compare)
        fun touch(what: Int) { val e = android.view.MotionEvent.obtain(0, 0, what, 5f, 5f, 0); v.dispatchTouchEvent(e); e.recycle(); ready(a) }
        touch(android.view.MotionEvent.ACTION_DOWN); assertEquals(first, look(scene(a).icons[0])); touch(android.view.MotionEvent.ACTION_UP); assertEquals(now, look(scene(a).icons[0])); assertTrue(Looks.WOOD.on(app.prefs)) }

    @Test @Config(qualifiers = "w720dp-h360dp-land-xhdpi") fun inLandscape() = open(2) { a -> tap(a, "One color"); a.picture("bench-land"); tap(a, "Layers"); assertEquals("One color", tiles(a).first { it.isSelected }.contentDescription) }
    @Test @Config(qualifiers = "ar-ldrtl-w320dp-h640dp-mdpi") fun fromRightToLeftOnASmallPhone() = open(4) { a -> a.picture("bench-small"); tab(a, 1); a.picture("bench-small-shape") }
}
