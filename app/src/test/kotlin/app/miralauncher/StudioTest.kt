package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.backup.ThemeFile
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Looks
import app.miralauncher.icons.Studio
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import kotlin.math.abs

/** Icons and looks of the user's own design. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class StudioTest {
    private val app get() = TestPhone.app
    private val w = 144
    private val shape = Path().apply { addRoundRect(RectF(10f, 10f, 134f, 134f), 34f, 34f, Path.Direction.CW) }
    /** A white ring with a black dot in it, on a tile. */
    private fun icon(tile: Int = 0xFF2060D0.toInt(), ink: Int = Color.WHITE) = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).run { val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = tile; drawPath(shape, p); p.color = ink; drawRect(47f, 47f, 97f, 97f, p) } }
    private fun make(change: Studio.Design.() -> Studio.Design, icon: Bitmap = icon(), paper: Bitmap? = null) = IconStyle.studio(icon, null, null, shape, Studio.design { it.default }.change(), paper)
    private fun Bitmap.near(x: Int, y: Int, c: Int, by: Int = 12) { val g = getPixel(x, y); assertTrue("$x, $y: %08X, not %08X".format(g, c), listOf(24, 16, 8, 0).all { abs((g ushr it and 255) - (c ushr it and 255)) <= by }) }
    private val red = 0xFFC03030.toInt(); private val pale = 0xFFF0F0E0.toInt()

    @Test fun aTileAndASymbolInTheColorsThatAreSet() = make({ copy(tileColor = red, inkColor = pale) }).run { near(72, 72, pale); near(72, 20, red); assertEquals("nothing outside of the shape", 0, Color.alpha(getPixel(2, 2))) }
    @Test fun withoutATileThereIsOnlyTheSymbolAndItIsLarger() = make({ copy(tile = "NONE", inkColor = pale) }).run { near(72, 72, pale); near(30, 30, pale); assertEquals(0, Color.alpha(getPixel(12, 72))) }
    @Test fun theTileCanHaveTheColorOfTheIcon() { make({ copy(tile = "OWN") }).near(72, 20, 0xFF2060D0.toInt()); val deep = make({ copy(tile = "DEEP", ink = "MAIN") }); assertTrue(ColorUtils.calculateLuminance(deep.getPixel(72, 20)) < .05); assertTrue("it can be read", ColorUtils.calculateContrast(deep.getPixel(72, 72), deep.getPixel(72, 20)) >= 3.4)
        assertTrue(ColorUtils.calculateLuminance(make({ copy(tile = "PALE") }).getPixel(72, 20)) > .6) }
    /** White on a tile that is white now would be gone. */
    @Test fun aSymbolIsNeverLostOnItsNewTile() { for ((tile, ink) in listOf(Color.WHITE to Color.WHITE, Color.BLACK to 0xFF050505.toInt(), 0xFF2B2B30.toInt() to Color.BLACK)) { val b = make({ copy(tileColor = tile, ink = "OWN") }, icon(ink = ink)); assertTrue("%08X on %08X".format(b.getPixel(72, 72), tile), ColorUtils.calculateContrast(b.getPixel(72, 72), b.getPixel(72, 20)) > 1.5) } }
    @Test fun whatIsLikeTheTileCanStillBeSeen() { for (r in listOf("FLAT", "GLOW")) for (t in listOf(Color.WHITE, Color.BLACK, 0xFF808080.toInt())) make({ copy(tileColor = t, ink = "TILE", relief = r) }).let { assertTrue("$r %08X".format(t), ColorUtils.calculateContrast(it.getPixel(72, 72), it.getPixel(72, 20)) > 1.25) } }
    @Test fun outlinesAreEmptyInside() = make({ copy(tileColor = red, inkColor = pale, lines = true) }).run { near(72, 72, red); assertTrue((30 until 72).any { ColorUtils.calculateLuminance(getPixel(it, 72)) > .6 }) }
    @Test fun lightComesFromTheTopLeft() { fun lit(r: String) = make({ copy(tileColor = 0xFF808080.toInt(), ink = "TILE", relief = r, depth = 60) }).let { b -> fun l(x: Int) = (x - 3..x + 3).map { Color.green(b.getPixel(it, it)) }.average()
        val first = (20..70).first { abs(Color.green(b.getPixel(it, it)) - 128) > 14 } + 3; l(first) to l(143 - first) }
        lit("RAISED").let { (a, b) -> assertTrue("$a $b", a > b + 20) }; lit("CARVED").let { (a, b) -> assertTrue("$a $b", a < b - 20) } }
    @Test fun anEdgeStaysWithinTheShapeAndHasNoOtherColor() { val b = make({ copy(tileColor = Color.WHITE, inkColor = Color.WHITE, edge = "LINE", edgeWidth = 8, edgeColor = red) }); b.near(72, 12, red); assertEquals(0, Color.alpha(b.getPixel(72, 8))); for (x in 0 until w) for (y in 0 until w) b.getPixel(x, y).let { if (Color.alpha(it) == 255) assertTrue("%08X".format(it), Color.red(it) >= 0xBE) } }
    @Test fun aGlowReachesOutOfTheShape() = make({ copy(edge = "GLOW", edgeColor = red) }).run { assertTrue(Color.alpha(getPixel(72, 7)) > 10); assertTrue("but not so that it is cut off at the end of the picture", Color.alpha(getPixel(72, 0)) <= 3) }

    /** None of them may make icons darker or lighter as a whole, or tell the same icon apart from one time to the next. */
    @Test fun texturesAreFineAndEven() { val paper = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF20A040.toInt()) }
        for (t in Studio.TEXTURES) for (grain in listOf(0, 50, 100)) { fun one() = make({ copy(tileColor = 0xFF808080.toInt(), inkColor = 0xFF808080.toInt(), texture = t, strength = 100, grain = grain) }, paper = paper)
            val b = one(); val l = (20..124 step 2).flatMap { x -> (20..124 step 2).map { y -> Color.green(b.getPixel(x, y)) } }; val mean = l.average(); val rough = l.map { abs(it - mean) }.average()
            when (t) { "NONE" -> assertEquals(0.0, rough, .1); "WALLPAPER" -> b.near(72, 72, 0xFF20A040.toInt()); else -> { assertTrue("$t $grain: $mean", mean in 100.0..152.0); assertTrue("$t $grain: $rough", rough > 2.5) } }; assertTrue(b.sameAs(one())) } }
    @Test fun aTextureCanBeOnOneOfThemOnly() { fun rough(b: Bitmap, ys: IntRange) = ys.flatMap { y -> (60..84).map { Color.green(b.getPixel(it, y)) } }.let { l -> l.max() - l.min() }
        make({ copy(tileColor = 0xFF808080.toInt(), inkColor = 0xFFB0B0B0.toInt(), texture = "LEATHER", textureOn = "TILE") }).let { assertTrue(rough(it, 16..30) > 8); assertEquals(0, rough(it, 62..82)) }; make({ copy(tileColor = 0xFF808080.toInt(), inkColor = 0xFFB0B0B0.toInt(), texture = "LEATHER", textureOn = "SYMBOL") }).let { assertEquals(0, rough(it, 16..30)); assertTrue(rough(it, 62..82) > 8) } }
    @Test fun filters() { val c = 0xFF2060D0.toInt(); fun f(n: String, x: Int = c) = Studio.filtered(x, n, 1f)
        val m = f("MONO"); assertTrue(Color.red(m) == Color.green(m) && Color.green(m) == Color.blue(m)); assertEquals(Color.BLACK, f("INVERT", Color.WHITE)); assertEquals(Color.WHITE, f("INVERT", Color.BLACK)); assertTrue(ColorUtils.calculateLuminance(f("PASTEL")) > ColorUtils.calculateLuminance(c) + .2)
        for (n in Studio.FILTERS) { assertEquals("none of it", c, Studio.filtered(c, n, 0f)); assertEquals(0x55, Color.alpha(Studio.filtered(0x552060D0, n, 1f))); if (n != "INVERT") { assertTrue("$n keeps white pale", ColorUtils.calculateLuminance(f(n, Color.WHITE)) > .75); assertTrue("$n keeps black dark", ColorUtils.calculateLuminance(f(n, Color.BLACK)) < .06) } } }
    @Test fun theWholeIconStays() { val b = make({ copy(tile = "KEEP") }); val i = icon(); for (x in 20..124 step 8) for (y in 20..124 step 8) assertEquals(i.getPixel(x, y), b.getPixel(x, y)); assertNotEquals(i.getPixel(72, 20), make({ copy(tile = "KEEP", filter = "MONO") }).getPixel(72, 20)) }
    /** Whatever icon and whatever comes together, something comes out, and never an error. */
    @Test fun anythingGoes() { val r = kotlin.random.Random(7); val icons = listOf(icon(), icon(Color.WHITE, 0xFF204080.toInt()), icon(Color.TRANSPARENT), icon(red, red), Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888))
        repeat(60) { Looks.surprise(app.prefs, r); val d = Studio.design { app.prefs[it] }; for ((n, i) in icons.withIndex()) IconStyle.studio(i, null, null, shape, d).let { if (n < 3) assertTrue("$d", (0 until w step 4).any { x -> (0 until w step 4).any { y -> Color.alpha(it.getPixel(x, y)) > 100 } }) } } }

    private fun page(id: String, f: (SettingsScreen) -> Unit) { ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, id)).use { s -> s.onActivity { settle(); f(it) } } }
    private fun dialog() = ShadowDialog.getLatestDialog().window!!.decorView
    private fun wait(v: View) { for (i in 1..100) { settle(); if (v.all().filterIsInstance<android.widget.ImageView>().filter { it.isShown }.all { it.drawable != null }) return; Thread.sleep(20) } }

    @Test fun lookingAtTheStudioChangesNothing() { val was = app.prefs.snapshot(); page("icons_studio") { a -> a.picture("studio-off"); assertTrue("Start from" in a.texts()); assertFalse("Texture" in a.texts()) }; assertEquals(was, app.prefs.snapshot()) }
    /** Glass lets the wallpaper through by as much as it says, and is seen through on the home screen as the glass styles are. */
    @Test fun aBackgroundCanBeGlass() {
        fun at(dense: Int) = Color.alpha(make({ copy(tileColor = Color.WHITE, glass = true, dense = dense) }).getPixel(72, 26))
        val all = listOf(10, 40, 90).map(::at); assertEquals(all.sorted(), all); assertTrue("$all", all[0] < 90 && all[2] > 200)
        TestPhone.install("t.a" to "Mail"); val e = app.apps.visible().first { it.label == "Mail" }; app.prefs[P.iconStyle] = Icons.STUDIO
        for ((look, clear) in listOf(Looks.CLEAR to true, Looks.COLORED to false, Looks.SMOKY to false)) { look.put(app.prefs); val pane = app.icons.pane(app.icons.of(e)); assertEquals(look.name, clear, pane?.clear); assertTrue(look.on(app.prefs)) }
        Looks.LEATHER.put(app.prefs); assertEquals(null, app.icons.pane(app.icons.of(e)))
    }
    /** The preview above the studio has real apps in the design, and changes with it. */
    @Test fun thePreviewFollowsTheDesign() { TestPhone.install("t.a" to "Mail", "t.b" to "Maps", "t.c" to "Notes", "t.d" to "Music"); Looks.LEATHER.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; page("icons_studio") { a ->
        fun icons() = a.findViewById<View>(R.id.sample).all().filterIsInstance<IconView>().filter { it.isShown }.mapNotNull { it.icon }
        fun until(what: String, f: () -> Boolean) { for (i in 1..100) { settle(); if (f()) return; Thread.sleep(20) }; throw AssertionError(what) }
        until("four icons: ${icons().size}") { icons().size >= 4 }; val was = icons(); a.picture("studio-preview")
        a.press("Start from"); wait(dialog()); dialog().all().first { it.contentDescription == "Neon sign" }.performClick(); until("other icons") { icons().size >= 4 && icons().zip(was).all { (x, y) -> !x.sameAs(y) } }; a.picture("studio-preview-neon")
    } }
    @Test fun aDesignToStartFromIsTakenAndCanBeChanged() { app.prefs[P.monochrome] = true; page("icons_studio") { a ->
        a.press("Start from"); wait(dialog()); dialog().picture("studio-start"); dialog().all().first { it.contentDescription == "Leather" }.performClick(); settle(); settle(); val p = app.prefs; assertEquals(Icons.STUDIO, p[P.iconStyle]); assertFalse(p[P.monochrome]); assertEquals("LEATHER", p[P.studioTexture]); assertEquals("CARVED", p[P.studioRelief]); a.picture("studio-leather")
        assertTrue("it says which one: ${a.texts()}", "Leather" in a.texts()); a.press("Surprise me"); settle(); a.picture("studio-surprise"); assertEquals(Icons.STUDIO, p[P.iconStyle])
    } }
    @Test fun everyChoiceHasItsPicture() { Looks.STONE.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; page("icons_studio") { a -> val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first(); var n = 0
        val f = a.supportFragmentManager.fragments.last() as androidx.preference.PreferenceFragmentCompat; fun all(g: androidx.preference.PreferenceGroup): List<androidx.preference.Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is androidx.preference.PreferenceGroup) all(it) else listOf(it) }
        for (x in all(f.preferenceScreen).filterIsInstance<app.miralauncher.settings.Tiles>()) { x.performClick(); wait(dialog()); val d = dialog(); d.picture("studio-choice-${n++}"); assertTrue("${x.title}", d.all().filterIsInstance<android.widget.ImageView>().filter { it.isShown }.let { l -> l.size > 1 && l.all { it.drawable != null } }); ShadowDialog.getLatestDialog().dismiss(); settle() }
        assertTrue("$n", n >= 7); var k = 0; do { a.picture("studio-page-${k++}"); val more = list.canScrollVertically(1); list.scrollBy(0, list.height * 3 / 4); settle() } while (more)
    } }

    @Test fun aThemeBringsTheDesign() { Looks.NEON.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; app.prefs[P.oneColor] = 0xFF8040C0.toInt(); val file = ThemeFile.write(ThemeFile.of(app, ThemeFile.current(app, "Mine"), "mine")); val was = Studio.design { app.prefs[it] }; app.prefs.sp.edit().clear().commit()
        val t = ThemeFile.read(app, file).looks[0]; assertEquals(Icons.STUDIO, t.settings[P.iconStyle.key]); assertEquals(was, Studio.design { t.settings[it.key] ?: it.default }); assertEquals(0xFF8040C0.toInt(), t.settings[P.oneColor.key]) }

    @Test fun oneColorIsInEverySurface() { val p = app.prefs; p[P.oneColor] = 0xFFD02020.toInt(); for (night in listOf(false, true)) { val l = Look(app, p, night); for (c in listOf(l.drawer, l.folder, l.popup, l.search)) assertTrue("$night %08X".format(c), Color.red(c) > Color.blue(c) + 12 && Color.red(c) > Color.green(c) + 12) }
        p[P.drawerColor] = 0xFF102040.toInt(); p[P.wallpaperExcept] += P.drawerColor.key; assertEquals("one that is chosen stays", 0xFF102040.toInt(), Look(app, p, false).drawer) }
    @Test fun theThemeStudioShowsWhatItDoes() { app.prefs[P.nightMode] = "SYSTEM"; page("themes_studio") { a -> wait(a.findViewById(R.id.sample)); a.picture("theme-studio"); assertTrue(a.texts().containsAll(listOf("Wallpaper", "One color for everything"))); app.prefs[P.oneColor] = 0xFF2E8B57.toInt(); app.prefs[P.iconStyle] = Icons.STUDIO; Looks.INK.put(app.prefs); settle(); Thread.sleep(300); settle(); a.picture("theme-studio-2") } }
}
