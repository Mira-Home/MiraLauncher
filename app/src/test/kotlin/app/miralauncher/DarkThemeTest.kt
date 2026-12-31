package app.miralauncher

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Color
import app.miralauncher.TestPhone.settle
import androidx.core.graphics.ColorUtils
import app.miralauncher.backup.Choice
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.Pack
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.ThemeSet
import app.miralauncher.backup.Themes
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.settings.Paper
import app.miralauncher.settings.Shades
import app.miralauncher.ui.Look
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.Calendar

/** Themes that are something else in the dark, and Mira going from one to the other. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkThemeTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())
    private val p get() = app.prefs
    private val themes get() = Themes(app)
    private fun read(s: String) = ThemeFile.read(app, s.toByteArray())
    private fun png(c: Int) = ByteArrayOutputStream().also { Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    private fun keep(t: ThemeSet): ThemeSet { val f = themes.keep(t); return themes.all().getValue(f) }
    private fun rgb(s: String) = Color.parseColor(s)

    /** Dark mode by the clock works on every version of Android, and here it can be told what time it is: always the dark part, or never. */
    private fun night(on: Boolean) {
        val now = Calendar.getInstance().run { get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) }; val from = (now + (if (on) 1380 else 60)) % 1440
        p[P.nightStart] = from; p[P.nightEnd] = (from + 240) % 1440; settle()
        assertEquals(on, Look.isNight(p))
    }
    private val sample = """{"format":2,"id":"t.sun","name":"Sun","palette":{"paper":"#FFF4D6","ink":"#33260A"},
        "look":{"drawer":{"color":"${'$'}paper","labelColor":"${'$'}ink"},"icons":{"style":"glyph","glyph":"${'$'}ink","shape":"circle"},"dock":{"radius":10},"dark":{"mode":"time","color":"#202020"}},
        "inDark":{"palette":{"paper":"#10141F","ink":"#FFE9A8"},"look":{"icons":{"shape":"hexagon"},"badges":{"color":"#FF0000"}},"wallpaper":"mira:aurora"},
        "variants":[{"name":"Red","look":{"icons":{"glyph":"#FF0000"}}},{"name":"Square","look":{"icons":{"shape":"square"}},"inDark":{"palette":{"paper":"#000000"}}},{"name":"Day only","inDark":"none"}]}"""

    @Test fun whatIsDifferentIsRead() {
        val t = read(sample); assertEquals("${t.looks.map { it.unknown }}", emptyList<String>(), t.looks.flatMap { it.unknown }); val (sun, red, square, day) = t.looks
        assertEquals(rgb("#FFF4D6"), sun.settings[P.drawerColor.key]); assertEquals("only in the dark", null, sun.settings[P.badgeColor.key]); assertNull(sun.wallpaper); assertNull(sun.painted)
        val d = sun.dark!!; assertEquals("AURORA", d.painted); assertEquals("HEXAGON", d.settings[P.iconShape.key]); assertEquals("as by day", 10, d.settings[P.dockRadius.key]); assertEquals(rgb("#FFE9A8"), d.settings[P.iconGlyph.key]); assertEquals("TIME", d.settings[P.nightMode.key])
        assertEquals("a surface whose colour is another one is seen in that", rgb("#10141F"), d.settings[P.nightOwn.getValue("DRAWER").key]); assertEquals("the others have what dark mode has for them", null, d.settings[P.nightOwn.getValue("POPUP").key])
        assertEquals("the theme's own come on top of the variant's", rgb("#FFE9A8"), red.dark!!.settings[P.drawerCell.labelColor.key]); assertEquals("HEXAGON", red.dark.settings[P.iconShape.key]); assertEquals(rgb("#FF0000"), red.dark.settings[P.iconGlyph.key])
        assertEquals("SQUARE", square.dark!!.settings[P.iconShape.key]); assertEquals(Color.BLACK, square.dark.settings[P.drawerColor.key]); assertEquals("instead of what the theme has for the dark", rgb("#33260A"), square.dark.settings[P.iconGlyph.key]); assertNull(square.dark.painted); assertNull(day.dark)
        // Told by name, dark mode's own colour counts.
        read("""{"look":{"drawer":{"color":"#FFFFFF"}},"inDark":{"look":{"drawer":{"color":"#222222"},"dark":{"drawer":"#333333","mode":"always"}},"wallpaper":"gone.jpg","colour":1}}""").first.let { x ->
            assertEquals(rgb("#333333"), x.dark!!.settings[P.nightOwn.getValue("DRAWER").key]); assertNull("when it is dark is not up to what it is then", x.dark.settings[P.nightMode.key]); assertEquals(listOf("inDark.colour", "inDark: dark.mode", "inDark.wallpaper: gone.jpg"), x.unknown)
        }
        assertNull("nothing is different", read("""{"look":{"dock":{"radius":3}},"inDark":{"look":{"dock":{"radius":3}}}}""").first.dark)
    }

    private fun same(a: Theme, b: Theme, what: String) { assertEquals(what, a.settings, b.settings); assertEquals(what, a.painted, b.painted); assertTrue(what, a.wallpaper contentEquals b.wallpaper) }

    @Test fun itIsWrittenAsItWas() {
        val t = read(sample); val again = ThemeFile.read(app, ThemeFile.write(t)); for ((a, b) in t.looks zip again.looks) { same(a, b, a.variantName); if (a.dark == null) assertNull(b.dark) else same(a.dark, b.dark!!, a.variantName) }
        // One put together from settings, with pictures, colours of dark mode that differ from the day's, and some that do not.
        val own = P.nightOwn; val day = mapOf(P.drawerColor.key to rgb("#FFFFFF"), P.folderBackground.key to rgb("#EEEEEE"), P.dockColor.key to 0, own.getValue("DRAWER").key to rgb("#111111"), own.getValue("FOLDER").key to 0, P.dockRadius.key to 4, P.nightMode.key to "TIME")
        val dark = day + mapOf(P.drawerColor.key to rgb("#0000FF"), P.folderBackground.key to rgb("#00FF00"), own.getValue("FOLDER").key to rgb("#00FF00"), P.dockColor.key to rgb("#123456"), own.getValue("DOCK").key to rgb("#654321"), P.dockRadius.key to 5)
        val x = Theme("X", "", day, png(Color.WHITE), dark = Theme("X", "", dark, png(Color.BLACK))); val set = ThemeFile.of(app, x, "x")
        val back = ThemeFile.read(app, ThemeFile.write(set)); assertEquals(2, back.pictures.size); same(back.first.dark!!, x.dark!!, "in the dark"); assertFalse("no more than needed is written", "folders\":" in "${set.doc.getJSONObject("inDark").getJSONObject("look").getJSONObject("dark")}")
        val both = ThemeFile.read(app, ThemeFile.write(ThemeFile.add(app, t, x, "X"))); both.looks.last().let { same(it.dark!!, Theme("", "", t.first.settings.filterKeys { k -> k !in dark } + dark + mapOf(P.nightMode.key to "TIME"), x.dark.wallpaper), "as a variant") }
        ThemeFile.add(app, t, Theme("Y", "", day, null), "Y").looks.last().let { assertNull("the theme's own dark side is not for this one", it.dark) }
        // Without the first, the next takes its place with all it has.
        val less = ThemeFile.read(app, ThemeFile.write(ThemeFile.drop(app, t, 0))); for ((a, b) in t.looks.drop(1) zip less.looks) { assertEquals(a.settings, b.settings); assertEquals(a.dark?.settings, b.dark?.settings); assertEquals(a.dark?.painted, b.dark?.painted) }
        ThemeFile.hang(app, set, 0, null, dark = true).let { assertNull(it.first.dark!!.wallpaper); assertNotNull(it.first.wallpaper); assertEquals(1, it.pictures.size) }
    }

    @Test fun miraChangesOverByItself() {
        p[P.dockRadius] = 77; p[P.badgeColor] = Color.GREEN; night(false); val t = read(sample); themes.use(Choice(t)); night(false)
        fun seen() = Look(app, p).drawer
        assertEquals("CIRCLE", p[P.iconShape]); assertEquals(Color.GREEN, p[P.badgeColor]); assertEquals(rgb("#FFF4D6"), seen())
        night(true); assertEquals("HEXAGON", p[P.iconShape]); assertEquals(Color.RED, p[P.badgeColor]); assertEquals(rgb("#10141F"), seen()); assertEquals(10, p[P.dockRadius]); assertEquals(0, themes.wears(t))
        // What the user changes holds for the half it was changed in, or for both if they have it in common.
        p[P.iconGlyph] = Color.BLUE; p[P.dockRadius] = 20; night(false); assertEquals(rgb("#33260A"), p[P.iconGlyph]); assertEquals(20, p[P.dockRadius]); assertEquals("CIRCLE", p[P.iconShape]); assertEquals(Color.GREEN, p[P.badgeColor])
        p[P.badgeColor] = Color.CYAN; night(true); assertEquals(Color.BLUE, p[P.iconGlyph]); assertEquals(20, p[P.dockRadius]); assertEquals(Color.RED, p[P.badgeColor])
        // Back to what was there before. What the user has chosen since stays.
        themes.undo(); settle(); assertEquals(P.iconShape.default, p[P.iconShape]); assertEquals(Color.CYAN, p[P.badgeColor]); assertEquals(Color.BLUE, p[P.iconGlyph]); assertEquals(20, p[P.dockRadius])
        night(false); assertEquals("no more of it", Color.BLUE, p[P.iconGlyph]); assertEquals(P.iconShape.default, p[P.iconShape])
    }

    @Test fun itStartsWithTheRightHalf() {
        val t = read(sample.replace("\"mode\":\"time\",", "")); p[P.nightMode] = "TIME"; night(true); themes.use(Choice(t)); assertEquals("HEXAGON", p[P.iconShape])
        p[P.nightMode] = "OFF"; settle(); assertEquals("dark mode was turned off", "CIRCLE", p[P.iconShape]); p[P.nightMode] = "ALWAYS"; settle(); assertEquals("HEXAGON", p[P.iconShape])
        themes.use(Choice(t, 3)); settle(); assertEquals("a variant that has nothing for the dark", "CIRCLE", p[P.iconShape]); p[P.nightMode] = "OFF"; settle(); assertEquals("CIRCLE", p[P.iconShape])
    }

    @Test fun tryingOnShowsTheHalfThatIsAsked() {
        p[P.nightMode] = "TIME"; night(false); val t = read(sample); themes.tryOn(Choice(t, dark = true)); settle(); assertEquals("HEXAGON", p[P.iconShape]); assertTrue(Look.isNight(p)); assertEquals(rgb("#10141F"), Look(app, p).drawer)
        themes.endTrial(); settle(); assertEquals(P.iconShape.default, p[P.iconShape]); assertFalse(Look.isNight(p)); assertEquals("TIME", p[P.nightMode])
        // The theme that is on waits until that is over.
        themes.use(Choice(t)); night(false); themes.tryOn(Choice(t, 3, dark = true)); settle(); assertTrue(Look.isNight(p)); assertEquals("CIRCLE", p[P.iconShape]); themes.endTrial(); settle(); assertEquals("CIRCLE", p[P.iconShape]); night(true); assertEquals("HEXAGON", p[P.iconShape])
    }

    /** What hangs, rather than Mira's copy: the wallpapers in these tests are all told to be number 1 when they are set. */
    private fun hung(): Bitmap? = org.robolectric.Shadows.shadowOf(WallpaperManager.getInstance(app)).getBitmap(WallpaperManager.FLAG_SYSTEM)
    private fun wait(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!f()) { if (System.currentTimeMillis() > end) fail(what); Thread.sleep(20); settle() } }

    @Test fun theWallpaperGoesAlong() {
        assumeTrue(Paper.settable(app)); p[P.nightMode] = "TIME"; night(false)
        val t = ThemeFile.of(app, Theme("W", "", mapOf(P.dockRadius.key to 4), png(Color.YELLOW), dark = Theme("W", "", mapOf(P.dockRadius.key to 5), png(Color.BLUE))), "w")
        themes.use(Choice(t, wallpaper = true)); assertTrue(themes.hang(t.first)); if (hung() == null) return // this version of Android in the tests has no wallpaper
        assertEquals(Color.YELLOW, hung()!!.getPixel(5, 5)); night(true); assertEquals(5, p[P.dockRadius]); wait("the other wallpaper") { hung()?.getPixel(5, 5) == Color.BLUE }
        wait("noted") { app.filesDir.resolve("theme-halves/halves.json").let { it.exists() && JSONObject(it.readText()).optInt("hung") == Paper.present(app) } }
        night(false); wait("and back") { hung()?.getPixel(5, 5) == Color.YELLOW }
        // The user hangs another one. From then on that is their business.
        Thread.sleep(100); assertTrue(Paper.hang(app, png(Color.RED))); night(true); Thread.sleep(300); settle(); assertEquals(Color.RED, hung()!!.getPixel(5, 5)); assertEquals(5, p[P.dockRadius])
    }

    @Test fun aLookWithTwoHalvesIsSavedWhole() {
        p[P.nightMode] = "TIME"; night(false); val t = read(sample); themes.use(Choice(t))
        for (on in listOf(false, true)) { night(on); val now = themes.current("Mine", null); assertEquals("CIRCLE", now.settings[P.iconShape.key]); assertEquals("HEXAGON", now.dark!!.settings[P.iconShape.key]); assertEquals(P.badgeColor.default, now.settings[P.badgeColor.key]); assertEquals(Color.RED, now.dark.settings[P.badgeColor.key])
            val kept = keep(ThemeFile.of(app, now, "mine")).first; assertEquals(now.dark.settings.filterKeys { it in ThemeFile.keys }, kept.dark!!.settings) }
        // With their wallpapers, if those are wanted.
        themes.current("Mine", byteArrayOf(1)).let { assertEquals("AURORA", it.half(false).run { painted ?: "AURORA" }); assertNotNull(it.wallpaper ?: it.painted ?: it.dark!!.wallpaper) }
        themes.undo(); assertNull(themes.current("Mine", null).dark)
    }

    /** Somebody has set up Mira for the day and saved that, and then for the night. */
    @Test fun aLookBecomesTheDarkOne() {
        p[P.nightMode] = "OFF"; p[P.drawerColor] = Color.WHITE; p[P.iconShape] = "CIRCLE"; var t = keep(ThemeFile.of(app, themes.current("Two", png(Color.YELLOW)), "two"))
        p[P.drawerColor] = rgb("#101010"); p[P.popupColor] = rgb("#202020"); p[P.iconShape] = "SQUARE"; t = keep(ThemeFile.dim(app, t, themes.current("", png(Color.BLUE))))
        assertEquals("CIRCLE", t.first.settings[P.iconShape.key]); val d = t.first.dark!!; assertEquals("SQUARE", d.settings[P.iconShape.key]); assertEquals(2, t.pictures.size)
        assertEquals("otherwise it would never be seen", if (android.os.Build.VERSION.SDK_INT >= 29) "SYSTEM" else "TIME", t.first.settings[P.nightMode.key])
        themes.use(Choice(t)); p[P.nightMode] = "ALWAYS"; settle(); Look(app, p).run { assertEquals(rgb("#101010"), drawer); assertEquals(rgb("#202020"), popup); assertTrue(night) }; assertEquals("SQUARE", p[P.iconShape]); p[P.nightMode] = "OFF"; settle(); assertEquals(Color.WHITE, Look(app, p).drawer)
        // From dark mode, with its own colours.
        themes.undo(); p[P.nightMode] = "ALWAYS"; p[P.drawerColor] = Color.WHITE; p[P.nightColor] = rgb("#330000"); p[P.nightOwn.getValue("FOLDER")] = rgb("#440000"); settle(); val was = Look(app, p).run { listOf(drawer, folder, popup, searchBar, dock, folderIcon, search) }
        t = ThemeFile.dim(app, t, themes.current("", null)); themes.use(Choice(t)); p[P.nightMode] = "ALWAYS"; settle(); assertEquals(was, Look(app, p).run { listOf(drawer, folder, popup, searchBar, dock, folderIcon, search) })
    }

    @Test fun eachHalfCanWaitForItsPack() {
        p[P.nightMode] = "TIME"; night(false); p[P.iconPack] = "my.pack"; val t = read("""{"id":"p","look":{"icons":{"pack":"day.pack"}},"inDark":{"look":{"icons":{"pack":"night.pack"}}}}"""); assertEquals("night.pack", t.first.dark!!.pack!!.pkg)
        fun install(pkg: String) { val i = android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = pkg } } }
            org.robolectric.Shadows.shadowOf(app.packageManager).run { installPackage(android.content.pm.PackageInfo().apply { packageName = pkg; applicationInfo = i.activityInfo.applicationInfo }); @Suppress("DEPRECATION") addResolveInfoForIntent(android.content.Intent("org.adw.launcher.THEMES"), i) } }
        assertEquals("day.pack", themes.missing(t.first)!!.pkg); themes.use(Choice(t)); assertEquals("theirs, for now", "my.pack", p[P.iconPack]); night(true); assertEquals("my.pack", p[P.iconPack])
        install("night.pack"); themes.arrived(); settle(); assertEquals("night.pack", p[P.iconPack]); night(false); assertEquals("not the one for the dark", "my.pack", p[P.iconPack]); night(true); assertEquals("night.pack", p[P.iconPack])
        install("day.pack"); themes.arrived(); settle(); assertEquals("not its turn", "night.pack", p[P.iconPack]); night(false); assertEquals("day.pack", p[P.iconPack]); themes.undo(); assertEquals("my.pack", p[P.iconPack])
    }

    @Test fun aBackupKnowsBothHalves() {
        p[P.nightMode] = "TIME"; night(true); val t = read(sample); themes.use(Choice(t)); night(true); p[P.iconGlyph] = Color.BLUE
        val file = ByteArrayOutputStream().also { MiraBackup.write(app.store.snapshot(p), it, MiraBackup.Part.ALL, themes.files(), themes.state()) }.toByteArray()
        themes.undo(); p[P.iconShape] = "FLOWER"; val r = MiraBackup.readAny(app, file.inputStream()); app.store.apply(r.snapshot, p, layout = true, drawer = true, settings = true); themes.restore(r.worn); settle()
        assertEquals("HEXAGON", p[P.iconShape]); assertEquals(0, themes.wears(t)); night(false); assertEquals("CIRCLE", p[P.iconShape]); assertEquals(rgb("#33260A"), p[P.iconGlyph]); night(true); assertEquals(Color.BLUE, p[P.iconGlyph])
        // Without a theme in the backup, none is on.
        themes.restore(emptyMap()); assertNull(themes.worn); assertFalse(themes.canUndo); night(false); assertEquals("HEXAGON", p[P.iconShape])
    }

    /** A theme's own page shows the settings as they will be, so they have to be that afterwards. */
    @Test fun thePageShowsWhatTheSettingsWillBe() {
        val all = themes.ready() + read(sample); val seen = HashSet<Shades?>()
        for (mode in listOf("THEME", "WALLPAPER", "MIRA")) for (t in all) for (i in t.looks.indices) for (on in listOf(false, true)) {
            p.putAll(mapOf(P.settingsColors.key to mode, P.nightMode.key to "TIME", P.drawerColor.key to rgb("#FFEEDD")), clearFirst = true); night(on); val l = t.looks[i]
            val here = Shades.of(app, Prefs(app, themes.then(l)), themes.isDark(l)); themes.use(Choice(t, i, keep = false)); assertEquals("${t.name} ${l.variantName} $mode $on", Shades.of(app), here); if (mode == "THEME") seen += here; themes.undo()
        }
        assertTrue("they do not all look the same: ${seen.size}", seen.size > 10)
    }

    /** The settings are as light or dark as the look is. Another colour for the app drawer does not turn all of them around, nor does one that can be seen through. */
    @Test fun theDrawersColourAloneDoesNotTurnTheSettings() {
        fun check(name: String) {
            val at = Look(app, p).source("DRAWER"); val was = p[at]; val before = Shades.of(app)?.page ?: return
            for (c in listOf(0xFFFFFFFF, 0xF5FFFFFF, 0xFFF3E5AB, 0xFF101010, 0x80FFFFFF, 0x80000000, 0x30FFFFFF, 0x01000000, 0x00FFFFFF, 0x00000000)) {
                p[at] = c.toInt(); val now = Shades.of(app)!!; val what = "$name with ${"%08X".format(c)}"
                // Where a setting for the night has nothing in it, it stands for the usual colour.
                assertEquals("$what: the page", before.dark, now.page.dark); assertEquals("$what: the bar", before.dark, now.bar.dark)
                if (c ushr 24 == 0L && c != 0L) assertTrue("$what: about as before", ColorUtils.calculateContrast(before.ground, now.page.ground) < 1.2)
                val even = ColorUtils.calculateContrast(now.page.text, if (before.dark) Color.WHITE else Color.BLACK); assertTrue("$what: words as clear as they can be: $even", even < 4)
            }
            p[at] = was
        }
        for (t in themes.ready()) for (i in t.looks.indices) for (on in listOf(false, true)) {
            p.putAll(mapOf(P.nightMode.key to "TIME"), clearFirst = true); night(on); themes.use(Choice(t, i, keep = false)); check("${t.name} ${t.looks[i].variantName} $on"); themes.undo()
        }
        p.putAll(mapOf(P.nightMode.key to "TIME"), clearFirst = true); night(true); assertTrue("dark mode as Mira comes", Shades.of(app)!!.page.dark); check("Mira at night")
        // A look that is dark in all but its drawer.
        night(false); for (x in listOf(P.searchColor, P.folderBackground, P.popupColor)) p[x] = 0xFF1A2447.toInt(); p[P.drawerColor] = 0x00FFFFFF; assertTrue(Shades.of(app)!!.page.dark); check("dark by hand")
    }
}
