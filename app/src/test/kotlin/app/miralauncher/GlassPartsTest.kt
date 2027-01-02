package app.miralauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.icons.Pane
import app.miralauncher.model.P
import app.miralauncher.ui.Dress
import app.miralauncher.ui.Look
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Each part of the home screen can have glass and a border of its own. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class GlassPartsTest {
    private val app get() = App.of(org.robolectric.RuntimeEnvironment.getApplication())
    @Before fun day() { app.prefs[P.nightMode] = "OFF" }
    private fun look() = Look(app, app.prefs, wall = 0xFF8899AA.toInt())
    private fun of(name: String) = P.glassOf.getValue(name)
    private fun drawn(d: Drawable, w: Int = 200, h: Int = 120) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, w, h); d.draw(Canvas(it)) }

    @Test fun withoutAnythingSetAllIsAsItWas() {
        assertFalse(look().glass); for (n in P.PANES) assertNull(n, look().pane(n))
        app.prefs[P.glass] = true; assertTrue(look().glass); for (n in P.PANES) assertEquals(n, Pane.USUAL, look().pane(n))
        app.prefs[P.folderBackground] = 0x80336699.toInt(); assertEquals("glass has the colour that is set", 0x80336699.toInt(), look().folder); assertEquals("the dock has none", 0, Color.alpha(look().dock))
    }

    @Test fun oneAloneIsGlass() {
        app.prefs[of("DOCK").kind] = "CLEAR"; val l = look(); assertTrue(l.glass); assertNull(l.pane("FOLDER")); assertNotNull(l.pane("DOCK"))
        assertEquals("it is there now, and white", 0xFFFFFF, l.dock and 0xFFFFFF); assertTrue(Color.alpha(l.dock) in 30..80)
        app.prefs[P.glass] = true; app.prefs[of("DOCK").kind] = "NONE"; assertNull(look().pane("DOCK")); assertNotNull(look().pane("FOLDER"))
    }

    @Test fun eachHasWhatItSaysAndTheRestFromAll() {
        app.prefs[P.glass] = true; app.prefs[P.glassAll.kind] = "SMOKY"; app.prefs[P.glassAll.blur] = 80; app.prefs[P.glassAll.clear] = 40; app.prefs[of("POPUP").blur] = 0; app.prefs[of("POPUP").clear] = 90
        assertEquals(Pane("SMOKY", .4f, 1.6f), look().pane("FOLDER")); assertEquals(Pane("SMOKY", .9f, 0f), look().pane("POPUP"))
        assertTrue("less is seen through it", Color.alpha(look().folder) > Color.alpha(look().popup)); assertEquals("smoke is dark", Color.WHITE, Look.textOn(look().folder))
        // Something that is black on purpose is no glass.
        app.prefs[P.nightMode] = "ALWAYS"; app.prefs[P.nightBlack] = true; assertEquals(Color.BLACK, look().popup); assertFalse(look().glassy(look().popup, "POPUP"))
    }

    @Test fun shineIsLight() {
        app.prefs[P.glass] = true; app.prefs[P.folderBackground] = 0xFF000000.toInt()
        fun light() = drawn(look().run { panel("FOLDER", folder, 30f) }).let { b -> (0 until b.height).sumOf { y -> Color.green(b.getPixel(b.width / 2, y)) } }
        val all = listOf(0, 25, 50, 75, 100).map { app.prefs[of("FOLDER").shine] = it; light() }
        assertEquals("none at all", 0, all[0]); assertEquals("$all", all.sorted().distinct(), all)
    }

    @Test fun aBorderGoesAround() {
        fun at(x: Int, y: Int) = drawn(look().panel("POPUP", 0xFFFFFFFF.toInt(), 0f)).getPixel(x, y)
        assertEquals(Color.WHITE, at(0, 60)); app.prefs[P.borders.getValue("POPUP").width] = 3; app.prefs[P.borders.getValue("POPUP").color] = Color.RED
        assertEquals(Color.RED, at(1, 60)); assertEquals(Color.RED, at(198, 60)); assertEquals(Color.RED, at(100, 1)); assertEquals(Color.WHITE, at(100, 60))
        assertNull("others have none", look().border("DOCK", 0)); app.prefs[P.borders.getValue("POPUP").color] = 0; assertTrue("it suits", Look.textOn(Color.WHITE) and 0xFFFFFF == look().border("POPUP", Color.WHITE)!!.second and 0xFFFFFF)
    }

    @Test fun cardsCanHaveTheirOwnColour() {
        fun on() = Dress.of(app, look(), Dress.THEME)!!.ground
        app.prefs[P.folderBackground] = 0xFF224466.toInt(); assertEquals(0xFF224466.toInt(), on()); app.prefs[P.cardColor] = 0xFF884422.toInt(); assertEquals(0xFF884422.toInt(), on())
    }

    @Test fun themesSayHowButLeaveHabitsAlone() {
        app.prefs[P.folderStyle] = "SPLIT"; app.prefs[P.appAnimation] = "CIRCLE"
        val doc = JSONObject("""{"format":2,"id":"a.b","name":"T","everythingElse":"default","look":{"menus":{"glass":"smoky","glassBlur":10,"border":2,"borderColor":"#FF0000"},"folders":{"nameAt":"top"}}}""")
        val t = ThemeFile.parse(app, doc, emptyMap()).looks[0]; assertEquals("SMOKY", t.settings[of("POPUP").kind.key]); assertEquals(Color.RED, t.settings[P.borders.getValue("POPUP").color.key])
        Themes(app).apply(t); assertEquals("TOP", app.prefs[P.folderTitleAt]); assertEquals("as the user has it", "SPLIT", app.prefs[P.folderStyle]); assertEquals("CIRCLE", app.prefs[P.appAnimation]); assertEquals(Pane("SMOKY", null, .2f), look().pane("POPUP"))
        Themes(app).undo(); assertEquals("BOTTOM", app.prefs[P.folderTitleAt])
        // And what the user has is part of a theme made of it.
        assertEquals("SPLIT", ThemeFile.current(app, "x").settings[P.folderStyle.key]); app.prefs[P.folderStyle] = "WINDOW"; val t2 = ThemeFile.current(app, "x")
        assertEquals("chosen on purpose, if it is the usual one", "WINDOW", t2.settings[P.folderStyle.key]); app.prefs[P.folderStyle] = "SPLIT"; Themes(app).apply(ThemeFile.parse(app, ThemeFile.of(t2, "x").doc, emptyMap()).looks[0]); assertEquals("WINDOW", app.prefs[P.folderStyle])
        app.prefs.sp.edit().remove(P.folderStyle.key).apply(); assertNull("never chosen", ThemeFile.current(app, "x").settings[P.folderStyle.key])
    }
}
