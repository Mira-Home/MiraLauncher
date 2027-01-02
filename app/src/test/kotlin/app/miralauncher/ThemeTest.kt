package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.once
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.BackupException
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.ui.FastScroller
import app.miralauncher.ui.LauncherActivity
import androidx.core.graphics.createBitmap
import app.miralauncher.icons.IconShapes
import app.miralauncher.icons.IconStyle
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Shapes
import app.miralauncher.settings.Shelf
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.ThemePicture
import app.miralauncher.settings.Paper
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.Look
import app.miralauncher.ui.SearchOverlay
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/** All themes in here are made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())
    private val p get() = app.prefs

    private fun png(color: Int) = ByteArrayOutputStream().also { o -> Bitmap.createBitmap(40, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    private fun nova(json: String, picture: ByteArray? = png(0xFF203050.toInt())) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z ->
        z.putNextEntry(ZipEntry("theme.json")); z.write(json.toByteArray()); z.closeEntry()
        if (picture != null) { z.putNextEntry(ZipEntry("w.png")); z.write(picture); z.closeEntry() }
    } }.toByteArray()

    private val icy = """{"formatVersion":1,"id":"x","name":"Icy","author":"Tester","color":{"seed":"#3366CC","surfaces":{"dock":{"bg":"#22FFFFFF"},"drawer":{"bg":"#B0EEEEFF","fg":"#101820"},"drawerSearchBar":{"bg":"#30FFFFFF"},
        "desktopFolderIcon":{"bg":"#44FFFFFF"},"numericBadge":{"bg":"#112233","fg":"#FFEECC"},"novaSettings":{"bg":"#FFFFFF"}},"darkSurfaces":{"dock":{"bg":"#55101010"},"drawer":{"bg":"#C0101418"}}},
        "icons":{"type":"glass"},"shape":"squircle","surfaceStyle":"glass","wallpaper":{"file":"w.png"}}"""
    private val coal = """{"formatVersion":1,"name":"Coal","mode":"dark","color":{"surfaces":{"drawer":{"bg":"#050505","fg":"#EEEEEE"},"popupMenu":{"bg":"#131313"},"searchWindow":{"bg":"#060606"}}},"icons":{"type":"glyph","tile":"#050505","glyph":"#EEEEEE"},"font":"serif","shape":"blob"}"""

    @Test fun aNovaThemeIsRead() {
        val t = ThemeFile.read(app, nova(icy)).first
        assertEquals("Icy", t.name); assertEquals("Tester", t.author); assertNotNull(t.wallpaper)
        assertEquals("what Mira does not have is listed", listOf("color.novaSettings"), t.unknown)
        Themes(app).apply(t)
        assertEquals("GLASS", p[P.iconStyle]); assertTrue(p[P.glass]); assertEquals("SQUIRCLE", p[P.iconShape])
        assertEquals(0x22FFFFFF, p[P.dockColor]); assertEquals(0xB0EEEEFF.toInt(), p[P.drawerColor]); assertEquals(0xFF101820.toInt(), p[P.drawerCell.labelColor]); assertEquals(0x30FFFFFF, p[P.drawerSearchColor])
        assertEquals(0xFF112233.toInt(), p[P.badgeColor]); assertFalse(p[P.badgeAutoColor]); assertEquals(0xFFFFEECC.toInt(), p[P.badgeText])
        assertEquals("a theme for both leaves the user's choice", P.nightMode.default, p[P.nightMode])
        p[P.nightMode] = "OFF"; Look(app, p).run { assertEquals(0xB0EEEEFF.toInt(), drawer); assertEquals(0x22FFFFFF, dock); assertEquals(0x30FFFFFF, drawerSearch); assertTrue("tinted", Color.blue(folder) > Color.red(folder)) }
        p[P.nightMode] = "ALWAYS"; Look(app, p).run { assertEquals(0xC0101418.toInt(), drawer); assertEquals(0x55101010, dock); assertNull(drawerSearch); assertTrue("no colour of its own, so a dark one", Color.red(folderIcon) < 90); assertTrue("dark, tinted", Color.red(folder) < 60 && Color.blue(folder) > Color.red(folder)) }
    }

    @Test fun aDarkThemeIsDarkInItsOwnColours() {
        val t = ThemeFile.read(app, nova(coal, null)).first; assertNull(t.wallpaper); assertEquals(listOf("font", "shape: blob"), t.unknown.sorted())
        Themes(app).apply(t)
        assertEquals("ALWAYS", p[P.nightMode]); assertEquals("GLYPH", p[P.iconStyle]); assertEquals(0xFFEEEEEE.toInt(), p[P.iconGlyph])
        Look(app, p).run { assertTrue(night); assertEquals(0xFF050505.toInt(), drawer); assertEquals(0xFF131313.toInt(), popup); assertEquals(0xFF060606.toInt(), search) }
    }

    @Test fun damagedThemesAreRefused() {
        assertFalse(ThemeFile.looksLike("no".toByteArray())); assertFalse(ThemeFile.looksLike(ByteArray(9) { if (it == 0) 'P'.code.toByte() else 'K'.code.toByte() }))
        for (bad in listOf("{", """{"color":{"seed":"blue-ish"}}""", """{"formatVersion":2}"""))
            try { ThemeFile.read(app, nova(bad)); fail(bad) } catch (_: BackupException) { }
        // Nor is one made for that able to stop Mira.
        for (bad in listOf("{\"look\":" + "[".repeat(300_000), "{\"look\":" + "{\"a\":".repeat(100_000))) try { ThemeFile.read(app, bad.toByteArray()); fail("deep") } catch (_: BackupException) { }
        val long = "very \\\"long\\\", ".repeat(20_000); assertEquals("a long text is just that", long.replace("\\", ""), ThemeFile.read(app, "{\"id\":\"x\",\"name\":\"X\",\"about\":\"$long\",\"look\":{},}".toByteArray()).doc.getString("about"))
        assertEquals("a picture that is missing is no reason to fail", null, ThemeFile.read(app, nova(icy, null)).first.wallpaper)
    }

    @Test fun oneThemeAfterAnotherAndBack() {
        val themes = Themes(app); val own = p.snapshot()
        p[P.iconShape] = "CIRCLE"; p[P.dockRadius] = 7
        themes.apply(ThemeFile.read(app, nova(icy)).first); assertEquals("Icy", themes.worn)
        p[P.dockColor] = 0x11223344 // since chosen by the user
        themes.apply(ThemeFile.read(app, nova(coal, null)).first); assertEquals("Coal", themes.worn)
        assertEquals("the shape came from the theme before", "CIRCLE", p[P.iconShape]); assertFalse(p[P.glass]); assertEquals(0x11223344, p[P.dockColor])
        themes.undo(); assertNull(themes.worn); assertFalse(themes.canUndo)
        assertEquals(own + mapOf(P.iconShape.key to "CIRCLE", P.dockRadius.key to 7, P.dockColor.key to 0x11223344), p.snapshot() - P.packShape.key)
    }

    @Test fun aLookIsKeptAndShared() {
        p[P.drawerColor] = 0xFF102030.toInt(); p[P.dockCorners] = setOf("TOP_LEFT"); p[P.desktopRows] = 9; p[P.searchContacts] = true
        val themes = Themes(app); themes.keep(ThemeFile.current(app, "Mine")); themes.keep(ThemeFile.current(app, "Mine"))
        val (file, set) = themes.all().entries.single(); val t = set.first; assertEquals("saved twice", "2", set.version)
        assertEquals("Mine", t.name); assertEquals(0xFF102030.toInt(), t.settings[P.drawerColor.key]); assertEquals(setOf("TOP_LEFT"), t.settings[P.dockCorners.key])
        assertFalse("the layout is no part of it", P.desktopRows.key in t.settings)
        val shared = ThemeFile.read(app, ThemeFile.write(ThemeFile.of(t.copy(wallpaper = png(Color.RED)), "x"))).first; assertEquals(t.settings.toSortedMap(), shared.settings.toSortedMap()); assertNotNull(shared.wallpaper)
        themes.drop(file); assertTrue(themes.all().isEmpty())
        for (r in themes.ready().flatMap { it.looks }) { assertEquals(r.name, emptyList<String>(), r.unknown); assertTrue(r.name, ThemeFile.keys.containsAll(r.settings.keys)); for ((k, v) in r.settings) assertEquals("$k in ${r.name}", P.byKey(k)!!.default is Set<*>, v is Set<*>) }
    }

    /** Themes bring their own dark colours, which nobody would see under black. */
    @Test fun pureBlackIsPartOfALook() {
        val themes = Themes(app); val green = 0xFF103020.toInt(); fun seen() = Look(app, p).run { listOf(drawer, folder, popup, search) }
        val black = List(4) { Color.BLACK }
        p[P.nightMode] = "ALWAYS"; val before = ThemeFile.of(ThemeFile.current(app, "Before").run { Theme(name, author, settings - P.nightBlack.key - P.blackExcept.key, null) }, "b"); val was = seen()
        p[P.nightBlack] = true; assertEquals(black, seen())
        p[P.folderBackground] = green; p[P.nightOwn.getValue("FOLDER")] = green; p[P.blackExcept] = setOf(P.nightOwn.getValue("FOLDER").key); val mixed = seen(); assertEquals(listOf(Color.BLACK, green, Color.BLACK, Color.BLACK), mixed)
        val mine = ThemeFile.read(app, ThemeFile.write(ThemeFile.of(ThemeFile.current(app, "Mine"), "m"))).first
        themes.apply(ThemeFile.read(app, nova(coal, null)).first); assertEquals("Coal", 0xFF050505.toInt(), Look(app, p).drawer); themes.undo(); assertEquals("and back", mixed, seen())
        themes.apply(themes.ready().map { it.first }.first { it.settings[P.nightMode.key] == "ALWAYS" }); assertFalse(Color.BLACK == Look(app, p).folder); themes.undo(); assertEquals("and back", mixed, seen())
        themes.apply(ThemeFile.read(app, ThemeFile.write(before)).first); assertFalse(p[P.nightBlack]); assertEquals("one from before there was this", was, seen())
        themes.apply(mine); assertEquals(mixed, seen())
    }

    /** White on red, a multicoloured picture on white, a picture with no tile, and a photo. */
    private fun icons(n: Int): List<Bitmap> {
        fun make(f: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { f(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG)) }
        val s = n.toFloat(); val round = IconShapes.path("CIRCLE", s * 13 / 15).apply { offset(s / 15, s / 15) }
        return listOf(
            make { c, q -> q.color = 0xFFD32F2F.toInt(); c.drawPath(round, q); q.color = Color.WHITE; c.drawRect(s * .35f, s * .35f, s * .65f, s * .65f, q) },
            make { c, q -> q.color = Color.WHITE; c.drawPath(round, q); q.color = 0xFF1A73E8.toInt(); c.drawCircle(s * .4f, s * .5f, s * .14f, q); q.color = 0xFFFBBC04.toInt(); c.drawCircle(s * .62f, s * .5f, s * .14f, q) },
            make { c, q -> q.color = 0xFF00897B.toInt(); c.drawPath(Path().apply { moveTo(s * .5f, s * .1f); lineTo(s * .85f, s * .85f); lineTo(s * .15f, s * .85f); close() }, q) },
            make { c, q -> for (y in 0 until n) for (x in 0 until n) { q.color = Color.rgb(x * 255 / n, y * 255 / n, (x * y) % 255); c.drawPoint(x + .5f, y + .5f, q) } },
        )
    }

    @Test fun iconsTakeOnTheStyle() {
        val n = 216; val shape = IconShapes.path("SQUIRCLE", n * 13 / 15f).apply { offset(n / 15f, n / 15f) }; val tile = 0xFFF0EEE8.toInt(); val ink = 0xFF202020.toInt()
        val glyph = icons(n).map { IconStyle.glyph(it, null, null, shape, tile, ink) }; val glass = icons(n).map { IconStyle.glass(it, null, null, shape, "GLASS_COLOR") }; val liquid = icons(n).map { IconStyle.glass(it, null, null, shape, "LIQUID") }; val clear = icons(n).map { IconStyle.glass(it, null, null, shape, "GLASS") }
        System.getenv("PICTURES")?.let { d ->
            val b = Bitmap.createBitmap(n * 4, n * 5, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            c.drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, n * 4f, n * 4f, intArrayOf(0xFF3355CC.toInt(), 0xFF22998F.toInt(), 0xFFCC5577.toInt()), null, android.graphics.Shader.TileMode.CLAMP) })
            listOf(icons(n), glyph, liquid, glass, clear).forEachIndexed { y, r -> r.forEachIndexed { x, i -> c.drawBitmap(i, x * n.toFloat(), y * n.toFloat(), null) } }
            File(d, "icon-styles.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val mid = n / 2; val side = n * 3 / 20
        assertEquals("the white square", ink, glyph[0].getPixel(mid, mid)); assertEquals("the red tile is gone", tile, glyph[0].getPixel(side, mid))
        assertEquals(ink, glyph[1].getPixel(n * 2 / 5, mid)); assertEquals(tile, glyph[1].getPixel(mid, n / 4)); assertEquals(ink, glyph[2].getPixel(mid, mid)); assertEquals("a picture without a tile gets room", tile, glyph[2].getPixel(mid, n / 5)); assertEquals(tile, glyph[2].getPixel(side, mid))
        assertTrue("a photo keeps its shades", glyph[3].getPixel(mid, n / 5) != glyph[3].getPixel(mid, n * 4 / 5))
        val see = Color.alpha(glass[0].getPixel(side + 6, mid)); assertTrue("see-through, $see", see in 90..225); assertTrue("still red", glass[0].getPixel(side + 6, mid).let { Color.red(it) > Color.blue(it) + 60 })
        assertTrue("the picture is solid", Color.alpha(glass[0].getPixel(mid, mid)) > 250); assertTrue(Color.alpha(glass[1].getPixel(n * 2 / 5, mid)) > 250)
        for (i in listOf(0, 1)) { val a = clear[i].getPixel(side + 6, mid); assertTrue("smoky, whatever the tile was", Color.alpha(a) in 90..225 && abs(Color.red(a) - Color.blue(a)) < 24) }
        assertTrue("white, as was the coloured picture", Color.red(clear[1].getPixel(n * 2 / 5, mid)) > 215 && Color.blue(clear[1].getPixel(n * 2 / 5, mid)) > 215)
        assertTrue("see-through, with a white picture", Color.alpha(liquid[0].getPixel(side + 12, mid)) < 150 && Color.red(liquid[0].getPixel(mid, mid)) > 215)
        for (i in glyph + liquid + glass + clear) assertEquals("nothing outside the shape", 0, i.getPixel(1, 1))
    }

    /** Tiles as makers draw them: from one colour to another, with a bright line round the edge, and with a stripe at one side. The picture is a white disc. */
    @Test fun aDrawingThatGoesBeyondTheEdgeIsNotAPhoto() {
        // A puzzle: lines from edge to edge, two shaded squares at the edge and some figures. No side of it is plain.
        val n = 216; val s = n.toFloat(); val shape = IconShapes.path("SQUIRCLE", s); val at = s / 3
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); val q = Paint(Paint.ANTI_ALIAS_FLAG); c.clipPath(shape); c.drawColor(0xFFF4F4F4.toInt())
            q.color = 0xFFB8B8B8.toInt(); c.drawRect(0f, 0f, at, at, q); c.drawRect(at, 2 * at, 2 * at, s, q)
            q.color = 0xFF505050.toInt(); for (k in 1..2) { c.drawRect(k * at - 3, 0f, k * at + 3, s, q); c.drawRect(0f, k * at - 3, s, k * at + 3, q) }
            q.textSize = 54f; q.textAlign = Paint.Align.CENTER; for ((t, x, y) in listOf(Triple("5", .5f, .5f), Triple("8", 2.5f, 1.5f), Triple("2", 1.5f, 2.5f))) c.drawText(t, x * at, y * at + 20, q)
        }
        for ((tile, ink) in listOf(0xFF2A2E3C to 0xFFBFC8EC, 0xFFE8EEFF to 0xFF203060).map { it.first.toInt() to it.second.toInt() }) {
            val g = IconStyle.glyph(b, null, null, shape, tile, ink, .7f)
            System.getenv("PICTURES")?.let { d -> File(d, "icon-puzzle-${"%08X".format(tile)}.png").outputStream().use { g.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            // Plain right up to the lines.
            for (y in 78..138 step 6) for (x in 78..138 step 6) assertEquals("plain at $x, $y", tile, g.getPixel(x, y))
            for (p in 40..180 step 10) if (p !in 66..78 && p !in 138..150) { assertEquals("the line down at $p", ink, g.getPixel(72, p)); assertEquals("the line across at $p", ink, g.getPixel(p, 144)) }
            fun much(x: Int, y: Int) = (Color.red(g.getPixel(x, y)) - Color.red(tile)) / (Color.red(ink) - Color.red(tile)).toFloat()
            for ((x, y) in listOf(60 to 60, 62 to 40, 82 to 156, 134 to 200, 134 to 156)) assertTrue("shaded at $x, $y: ${much(x, y)}", much(x, y) in .2f.. .6f)
        }
    }

    @Test fun onlyThePictureIsLeftOfAnIcon() {
        val n = 200; val s = n.toFloat(); val shape = IconShapes.path("SQUIRCLE", s); val tile = 0xFF102040.toInt(); val ink = 0xFFE0E8FF.toInt()
        fun icon(stripe: Boolean = false, band: Boolean = false, line: Boolean = false) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); val q = Paint(Paint.ANTI_ALIAS_FLAG); c.clipPath(shape)
            c.drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 0f, s, 0xFF00E676.toInt(), 0xFF00A020.toInt(), android.graphics.Shader.TileMode.CLAMP) })
            q.color = 0xFF006010.toInt(); if (stripe) c.drawRect(s * .86f, 0f, s, s, q); if (band) c.drawRect(0f, 0f, s, s * .12f, q)
            q.color = Color.WHITE; c.drawCircle(s / 2, s / 2, s * .2f, q)
            if (line) { q.style = Paint.Style.STROKE; q.strokeWidth = s * .04f; q.color = 0xFFB0FFC0.toInt(); c.drawPath(shape, q) }
        }
        fun one(b: Bitmap) = IconStyle.glyph(b, null, null, shape, tile, ink, .7f)
        for ((name, b) in mapOf("plain" to icon(), "stripe" to icon(stripe = true), "band" to icon(band = true), "line" to icon(line = true))) {
            val g = one(b); assertEquals("$name: the disc", ink, g.getPixel(n / 2, n / 2))
            // All round the disc, and up to the edge where there is nothing else.
            for ((x, y) in listOf(100 to 45, 100 to 155, 45 to 100, 155 to 100, 60 to 50, 60 to 150, 14 to 100, 100 to 186)) assertEquals("$name at $x, $y", tile, g.getPixel(x, y))
        }
        val line = one(icon(line = true)); for ((x, y) in listOf(2 to 100, 197 to 100, 100 to 2, 100 to 197)) assertEquals("no line at $x, $y", tile, line.getPixel(x, y))
        assertNotEquals("a stripe is a piece of the picture", tile, one(icon(stripe = true)).getPixel(185, 100)); assertNotEquals("so is a band", tile, one(icon(band = true)).getPixel(100, 10))
        // An index at the side in three greens much like the tile, as address books have, and a soft shadow under the disc.
        val b = icon(); val c = Canvas(b); val q = Paint(); c.clipPath(shape)
        for ((k, green) in listOf(0xFF15D000, 0xFF0AAF08, 0xFF0D8C06).withIndex()) { q.color = green.toInt(); c.drawRect(s * .85f, s * k / 3, s, s * (k + 1) / 3, q) }
        q.shader = android.graphics.RadialGradient(100f, 100f, 64f, intArrayOf(0x40000000, 0x40000000, 0), floatArrayOf(0f, .62f, 1f), android.graphics.Shader.TileMode.CLAMP); c.drawCircle(100f, 100f, 64f, q)
        q.shader = null; q.color = Color.WHITE; q.isAntiAlias = true; c.drawCircle(100f, 100f, 40f, q)
        val index = one(b); fun strong(x: Int, y: Int) = (Color.red(index.getPixel(x, y)) - Color.red(tile)) / (Color.red(ink) - Color.red(tile)).toFloat()
        System.getenv("PICTURES")?.let { d -> File(d, "icon-index.png").outputStream().use { index.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // Even along each row, and from row to row only as much as the tile changes, up to where the next one begins.
        for (y in 20..180) { val row = (174..184).map { strong(it, y) }; assertTrue("even at $y: $row", row.max() - row.min() < .02f); assertTrue("seen at $y: $row", row[5] in .25f.. .6f)
            if (y % 67 in 4..62) assertTrue("no line at $y", abs(strong(180, y) - strong(180, y + 1)) < .02f) else assertTrue("no gap at $y", strong(180, y) > minOf(strong(180, y - 4), strong(180, y + 4)) - .02f) }
        assertTrue("each by itself", abs(strong(182, 40) - strong(182, 100)) > .03f && abs(strong(182, 100) - strong(182, 160)) > .03f)
        for ((x, y) in listOf(160 to 40, 160 to 100, 160 to 160, 100 to 170)) assertEquals("$x, $y", tile, index.getPixel(x, y))
        assertTrue("hardly any shadow: ${strong(100, 148)}", strong(100, 148) < .2f); assertEquals(ink, index.getPixel(100, 100))
    }

    /** In "One colour", a picture is flat, unless nobody could tell what it is then. */
    @Test fun aPictureIsFlatWherePossible() {
        val n = 200; val s = n.toFloat(); val shape = IconShapes.path("SQUIRCLE", s); val tile = Color.BLACK; val ink = Color.WHITE
        fun icon(vararg layers: Long) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); val q = Paint(); c.clipPath(shape); c.drawColor(0xFF6090FF.toInt())
            val tall = 100f / layers.size; layers.forEachIndexed { i, x -> q.color = x.toInt(); c.drawRect(50f, 50 + i * tall, 150f, 50 + (i + 1) * tall, q) }
        }
        fun tones(b: Bitmap, flat: Boolean) = IconStyle.glyph(b, null, null, shape, tile, ink, .7f, flat).let { g -> (55..145 step 2).map { Color.red(g.getPixel(100, it)) }.groupingBy { it }.eachCount().filterValues { it > 3 }.keys }
        val burger = icon(0xFFF2A03D, 0xFFB03020, 0xFF7BC043, 0xFF5A2E1A, 0xFFF2A03D); assertTrue("its layers can be told apart: ${tones(burger, true)}", tones(burger, true).size >= 3); assertEquals("as they are in themed icons", tones(burger, false), tones(burger, true))
        val shield = icon(0xFFFFFFFF, 0xFFE8EEF8); assertEquals("flat", setOf(255), tones(shield, true)); assertTrue("unlike a themed icon: ${tones(shield, false)}", tones(shield, false) != setOf(255))
    }

    /** Apps give their icon as something behind and something in front of it, but which of the two is the picture is up to them. */
    @Test fun aSceneIsNoTile() {
        val n = 200; val shape = IconShapes.path("SQUIRCLE", n.toFloat()); val tile = Color.BLACK; val ink = Color.WHITE
        fun layer(f: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { f(Canvas(it), Paint()) }
        fun icon(vararg of: Bitmap) = layer { c, _ -> c.clipPath(shape); of.forEach { c.drawBitmap(it, 0f, 0f, null) } }
        // Hills, a road and a car, and the "2" of the second part.
        val scene = layer { c, q -> c.drawColor(0xFF58C8F0.toInt()); for (x in 0..9) { q.color = if (x % 2 == 0) 0xFF3C8A30.toInt() else 0xFFE8D060.toInt(); c.drawRect(x * 20f, 60f + x % 3 * 15, x * 20f + 20, 200f, q) }
            q.color = 0xFFD02020.toInt(); c.drawRect(50f, 90f, 150f, 140f, q); q.color = 0xFF202020.toInt(); c.drawCircle(70f, 140f, 16f, q); c.drawCircle(130f, 140f, 16f, q) }
        val word = layer { c, q -> q.color = 0xFFFFC020.toInt(); c.drawRect(130f, 130f, 160f, 175f, q) }
        val plain = layer { c, _ -> c.drawColor(Color.WHITE) }; val disc = layer { c, q -> q.color = 0xFF2060E0.toInt(); c.drawCircle(100f, 100f, 45f, q) }
        fun one(back: Bitmap, front: Bitmap, known: Boolean = true) = IconStyle.glyph(icon(back, front), if (known) IconStyle.Layers(back, front) else null, null, shape, tile, ink, .7f)
        fun differ(b: Bitmap) = (30..170 step 4).flatMap { y -> (30..170 step 4).map { Color.red(b.getPixel(it, y)) } }.toSet().size
        assertTrue("the scene behind is all there: ${differ(one(scene, word))}", differ(one(scene, word)) > 20 && one(scene, word).sameAs(one(scene, word, known = false)))
        assertTrue("so is one in front of something nobody sees", one(plain, scene).sameAs(one(plain, scene, known = false)))
        val g = one(plain, disc); assertEquals("a tile is a tile", tile, g.getPixel(100, 30)); assertEquals("with a picture on it", ink, g.getPixel(100, 100))
        // Such as a pattern that hardly shows, or colours that go from the middle outwards.
        val soft = layer { c, q -> q.shader = android.graphics.RadialGradient(60f, 40f, 190f, 0xFFFFE070.toInt(), 0xFFE04060.toInt(), android.graphics.Shader.TileMode.CLAMP); c.drawPaint(q); q.shader = null; q.color = 0x18FFFFFF; for (x in 0..9) c.drawRect(x * 20f, 0f, x * 20f + 10, 200f, q) }
        val h = one(soft, disc); for ((x, y) in listOf(100 to 30, 30 to 100, 170 to 100, 100 to 170)) assertEquals("nothing at $x, $y", tile, h.getPixel(x, y))
        assertTrue("glass too", IconStyle.glass(icon(scene, word), IconStyle.Layers(scene, word), null, shape, "GLASS").sameAs(IconStyle.glass(icon(scene, word), null, null, shape, "GLASS")))
    }

    /** A lens, a face or a smile on a tile keeps its light and dark, whichever way round the tile is. */
    @Test fun nothingLooksLikeANegative() {
        val n = 200; val shape = IconShapes.path("SQUIRCLE", n.toFloat()); val both = listOf(0xFF102040.toInt() to 0xFFE0E8FF.toInt(), 0xFFE0E8FF.toInt() to 0xFF102040.toInt())
        fun icon(tile: Int, f: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.clipPath(shape); c.drawColor(tile); f(c, Paint(Paint.ANTI_ALIAS_FLAG)) }
        val lens = icon(0xFFD0D2D6.toInt()) { c, q ->
            for (k in 0..11) { q.color = Color.rgb(20 + k % 4 * 26, 24 + k % 3 * 18, 34 + k % 5 * 28); c.drawCircle(100f, 100f, 74f - 5 * k, q) }
            q.color = 0xFFD0D2D6.toInt(); c.drawCircle(80f, 80f, 11f, q) // a reflection as bright as the tile
        }
        for ((tile, ink) in both) {
            val g = IconStyle.glyph(lens, null, null, shape, tile, ink, .7f); fun light(x: Int, y: Int) = Color.green(g.getPixel(x, y))
            val body = (30..170 step 3).filter { it !in 60..100 }.map { light(it, 100) }.average()
            assertTrue("the reflection is the brightest: ${light(80, 80)}, $body", light(80, 80) > body + 40); assertNotEquals("the lens can be told from the tile", tile, g.getPixel(100, 170))
        }
        // Green on white: the dark smile stands out from the tile as much as the face does.
        val smile = icon(Color.WHITE) { c, q -> q.color = 0xFF50C878.toInt(); c.drawCircle(100f, 100f, 60f, q); q.color = 0xFF101010.toInt(); c.drawRect(70f, 115f, 130f, 125f, q); c.drawCircle(80f, 85f, 8f, q); c.drawCircle(120f, 85f, 8f, q) }
        for ((tile, ink) in both) {
            val g = IconStyle.glyph(smile, null, null, shape, tile, ink, .7f); fun much(x: Int, y: Int) = (Color.green(g.getPixel(x, y)) - Color.green(tile)) / (Color.green(ink) - Color.green(tile)).toFloat()
            assertTrue("the face is seen first: ${much(100, 60)}", much(100, 60) > .9f); assertTrue("and its smile too: ${much(100, 120)}", much(100, 120) < .6f && much(80, 85) < .6f)
        }
    }

    /** All of it in white, a camera would be a disc and a burger a cloud. What is no more than a symbol is white, whatever colour it had. */
    @Test fun glassShowsWhatIsInThePicture() {
        val n = 200; val shape = IconShapes.path("SQUIRCLE", n.toFloat())
        fun icon(tile: Int, f: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.clipPath(shape); c.drawColor(tile); f(c, Paint(Paint.ANTI_ALIAS_FLAG)) }
        fun seen(b: Bitmap, kind: String): (Int, Int) -> Int { val g = icon(Color.BLACK) { c, _ -> c.drawBitmap(IconStyle.glass(b, null, null, shape, kind), 0f, 0f, null) }; return { x, y -> Color.green(g.getPixel(x, y)) } }
        val lens = icon(0xFFB8B9BD.toInt()) { c, q ->
            for (k in 0..11) { q.color = Color.rgb(20 + k % 4 * 26, 24 + k % 3 * 18, 34 + k % 5 * 28); c.drawCircle(100f, 100f, 74f - 5 * k, q) }
            q.color = 0xFFF0C8A0.toInt(); c.drawCircle(114f, 114f, 12f, q); q.color = 0xFFC8DCFF.toInt(); c.drawCircle(80f, 80f, 10f, q)
        }
        val burger = icon(0xFF7090F0.toInt()) { c, q -> for ((y, color) in listOf(60f to 0xFFE09030, 82f to 0xFF58B030, 96f to 0xFFD83828, 110f to 0xFF603010, 126f to 0xFFE8A040)) { q.color = color.toInt(); c.drawRect(50f, y, 150f, y + 16, q) } }
        val hat = icon(0xFF5B8BDB.toInt()) { c, q -> q.color = 0xFFFBD84B.toInt(); c.drawCircle(100f, 100f, 50f, q) }
        val dull = icon(0xFF707070.toInt()) { c, q -> for (x in 0..9) for (y in 0..9) { val l = 80 + (x * 7 + y * 3) % 10 * 8; q.color = Color.rgb(l, l, l); c.drawRect(x * 20f, y * 20f, x * 20f + 20, y * 20f + 20, q) } }
        for (kind in listOf("LIQUID", "GLASS")) {
            val a = seen(lens, kind); val shine = minOf(a(114, 114), a(80, 80)); val body = (30..170 step 3).filter { it !in 60..130 }.map { a(it, 100) }.average()
            assertTrue("$kind: the light on the lens stands out: $shine, $body", shine > body + 60)
            val b = seen(burger, kind); val layers = listOf(68, 90, 104, 118, 134).map { b(100, it) }; assertTrue("$kind: its layers can be told: $layers", layers.max() - layers.min() > 90 && layers.zipWithNext().count { (x, y) -> kotlin.math.abs(x - y) > 15 } >= 3)
            assertTrue("$kind: a symbol is white: ${seen(hat, kind)(100, 100)}", seen(hat, kind)(100, 100) > 225)
            val d = seen(dull, kind); val all = (30..170 step 20).flatMap { y -> (30..170 step 20).map { d(it, y) } }; assertTrue("$kind: ${all.min()} to ${all.max()}", all.max() - all.min() > 85)
        }
    }

    private fun save(name: String, b: Bitmap) { System.getenv("PICTURES")?.let { d -> File(d, "icon-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun Bitmap.map(f: (Int) -> Int) = copy(Bitmap.Config.ARGB_8888, true).also { b -> for (y in 0 until height) for (x in 0 until width) b.setPixel(x, y, f(getPixel(x, y))) }

    /** Where something ends sharply, what is beside it stays as even as it was, whichever way round the tile is. It used to glow there. */
    @Test fun nothingGlowsAlongAnEdge() {
        val n = 200; val shape = IconShapes.path("SQUIRCLE", n.toFloat()); val q = Paint(); val edge = 110
        // A face of many tones, with a dark coat, on a sky that hardly changes: no drawing in a few colours, and no tile.
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        for (y in 0 until n) { q.color = Color.rgb(150 + y / 10, 180 + y / 20, 226); c.drawRect(0f, y.toFloat(), n.toFloat(), y + 1f, q) }
        for (x in 0..8) for (y in 0..19) { val l = 30 + (x * 7 + y * 5) % 9 * 4; q.color = Color.rgb(l + 20, l, l + 8); c.drawRect(edge + x * 10f, y * 10f, edge + x * 10f + 10, y * 10f + 10, q) }
        for ((tile, ink) in listOf(0xFFD8648F.toInt() to Color.WHITE, 0xFF102040.toInt() to 0xFFA6FFD9.toInt(), 0xFFDCEBDA.toInt() to 0xFF1F4436.toInt())) {
            val g = IconStyle.glyph(b, null, null, shape, tile, ink, .7f); save("edge-${"%08X".format(tile)}", g)
            fun light(x: Int, y: Int) = ColorUtils.calculateLuminance(g.getPixel(x, y)).toFloat()
            val range = abs(ColorUtils.calculateLuminance(tile) - ColorUtils.calculateLuminance(ink)).toFloat()
            for (y in listOf(60, 100, 140)) { val row = (50 until edge - 2).map { light(it, y) }; assertTrue("${Integer.toHexString(tile)}, row $y: ${row.min()} to ${row.max()} of $range", row.max() - row.min() < .06f * range); assertTrue("the coat is another tone", abs(light(80, y) - light(edge + 15, y)) > .2f * range) }
        }
    }

    /** A grid in a few flat colours is a drawing, also if the app only has it small, so that it is soft once it is enlarged. */
    @Test fun aGridIsADrawingHoweverSoft() {
        fun grid(n: Int) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); val s = n.toFloat(); val q = Paint(Paint.ANTI_ALIAS_FLAG); c.drawColor(0xFFF4F4F4.toInt()); q.color = 0xFFB4B4B4.toInt(); c.drawRect(0f, 0f, s / 3, s / 3, q); c.drawRect(s / 3, s * 2 / 3, s * 2 / 3, s, q)
            q.color = 0xFF505050.toInt(); for (k in 1..2) { c.drawRect(s * k / 3 - s * .02f, 0f, s * k / 3 + s * .02f, s, q); c.drawRect(0f, s * k / 3 - s * .02f, s, s * k / 3 + s * .02f, q) }
            q.style = Paint.Style.STROKE; q.strokeWidth = s * .035f; c.drawCircle(s * .84f, s / 2, s * .08f, q); c.drawCircle(s * .16f, s * .16f, s * .08f, q); c.drawLine(s / 2, s * .75f, s / 2, s * .92f, q)
        }
        val n = 180; val shape = IconShapes.path("SQUIRCLE", n.toFloat())
        fun cut(small: Bitmap) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.clipPath(shape); c.drawBitmap(small, null, android.graphics.Rect(0, 0, n, n), Paint(Paint.FILTER_BITMAP_FLAG)) }
        for (size in listOf(180, 96, 72, 48)) for ((tile, ink) in listOf(0xFFD8648F.toInt() to Color.WHITE, 0xFF102040.toInt() to 0xFFA6FFD9.toInt(), 0xFFDCEBDA.toInt() to 0xFF1F4436.toInt())) {
            val g = IconStyle.glyph(cut(grid(size)), null, null, shape, tile, ink, .7f); save("grid-$size-${"%08X".format(tile)}", g)
            for (y in 72..108 step 4) for (x in 72..108 step 4) assertEquals("$size: plain at $x, $y", tile, g.getPixel(x, y))
            for ((x, y) in listOf(60 to 90, 90 to 60)) assertTrue("$size: the line at $x, $y", listOf(16, 8, 0).all { abs((ink shr it and 255) - (g.getPixel(x, y) shr it and 255)) < 6 })
        }
    }

    /**
     * The white and the grey squares of a grid both reach the edge. Depending on where it is cut off, the edge alone could pass for a tile that goes from white
     * to grey. Hardly anything in it has such a colour, and it was taken for a photo: pale with dark lines in one icon shape, and dark with pale lines in another.
     */
    @Test fun aGridIsADrawingWhereverItIsCut() {
        val n = 180; val tile = 0xFFD8648F.toInt()
        for (name in listOf("SQUIRCLE", "ROUNDED", "PEBBLE", "CIRCLE", "FLOWER")) for (white in listOf(0xFFF5F5F5.toInt(), Color.WHITE)) for (zoom in listOf(1f, 1.04f, 1.08f)) for (aside in listOf(-4f, 0f, 2f)) {
            val shape = IconShapes.path(name, n.toFloat()); val s = n * zoom; val l = (n - s) / 2 + aside; val t = (n - s) / 2; val q = Paint(Paint.ANTI_ALIAS_FLAG); val b = createBitmap(n, n); val c = Canvas(b); c.clipPath(shape); c.drawColor(white)
            fun box(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawRect(l + s * x1, t + s * y1, l + s * x2, t + s * y2, q)
            q.color = 0xFFB7B7B7.toInt(); box(0f, 0f, 1 / 3f, 1 / 3f); box(1 / 3f, 2 / 3f, 2 / 3f, 1f)
            q.color = 0xFF505050.toInt(); for (k in 1..2) { box(k / 3f - .01f, 0f, k / 3f + .01f, 1f); box(0f, k / 3f - .01f, 1f, k / 3f + .01f) }; box(.47f, .74f, .53f, .93f); box(.8f, .42f, .86f, .58f); box(.14f, .08f, .2f, .25f)
            val what = "$name, ${Integer.toHexString(white)}, $zoom, $aside"; val g = IconStyle.glyph(b, null, null, shape, tile, Color.WHITE, .7f, flat = true); val glass = IconStyle.glass(b, null, null, shape, "LIQUID")
            fun at(b: Bitmap, x: Float, y: Float) = b.getPixel((l + s * x).toInt(), (t + s * y).toInt())
            for ((x, y) in listOf(.5f to .5f, .5f to .2f, .2f to .5f)) { assertEquals("$what: the square at $x, $y", tile, at(g, x, y)); assertTrue("$what: glass at $x, $y", Color.alpha(at(glass, x, y)) < 110) }
            for ((x, y) in listOf(1 / 3f to .5f, .5f to 1 / 3f)) { assertTrue("$what: the line at $x, $y", Color.green(at(g, x, y)) > 240); assertTrue("$what: the line on glass at $x, $y", Color.alpha(at(glass, x, y)) > 220) }
            // A grey square is between the two, and what is written in it can be read.
            val grey = Color.green(at(g, .4f, .85f)); assertTrue("$what: grey is $grey", grey in 130..225); assertTrue("$what: the digit in it", Color.green(at(g, .5f, .85f)) > grey + 25)
        }
    }

    /** What a digit cuts off from its square at the edge of the icon has the tone of that square, not that of the digit. */
    @Test fun aCutOffDigitCanStillBeRead() {
        val n = 252; val shape = IconShapes.path("CIRCLE", n.toFloat()); val q = Paint(Paint.ANTI_ALIAS_FLAG); val b = createBitmap(n, n); val c = Canvas(b); c.clipPath(shape); c.drawColor(Color.WHITE)
        q.color = 0xFFB7B7B7.toInt(); c.drawRect(0f, 0f, 84f, 84f, q); c.drawRect(84f, 168f, 168f, 252f, q)
        q.color = 0xFF505050.toInt(); for (k in 1..2) { c.drawRect(84f * k - 2, 0f, 84f * k + 2, 252f, q); c.drawRect(0f, 84f * k - 2, 252f, 84f * k + 2, q) }; c.drawRect(26f, 20f, 42f, 84f, q)
        val g = IconStyle.glyph(b, null, null, shape, 0xFFD8648F.toInt(), Color.WHITE, .7f, flat = true); save("cut-off", g)
        val beside = Color.green(g.getPixel(18, 76)); val digit = Color.green(g.getPixel(34, 70)); val square = Color.green(g.getPixel(62, 60))
        assertTrue("beside it $beside, itself $digit, its square $square", digit > 240 && abs(beside - square) < 12 && beside < digit - 25)
    }

    /** An icon without layers in a slim shape covers less than half of the square around it. That made it a symbol without a tile, all in one colour. */
    @Test fun aWholeIconIsNoSymbolInAnyShape() {
        val n = 180; val tile = 0xFFD8648F.toInt(); val names = Shapes.names - setOf("DEFAULT", "CUSTOM", "PACK"); assertTrue("$names", "FLOWER" in names && "SQUIRCLE" in names)
        for (name in names) {
            val inset = n / 15f; val shape = IconShapes.path(name, n - 2 * inset).apply { offset(inset, inset) }; val q = Paint()
            val b = createBitmap(n, n); val c = Canvas(b); c.clipPath(shape)
            for (x in 0..17) for (y in 0..17) { q.color = Color.HSVToColor(floatArrayOf((x * 37 + y * 53) % 360f, .5f, .3f + (x * 5 + y * 3) % 8 * .09f)); c.drawRect(x * 10f, y * 10f, x * 10f + 10, y * 10f + 10, q) }
            for ((how, g) in listOf("glyph" to IconStyle.glyph(b, null, null, shape, tile, Color.WHITE, .7f, flat = true), "glass" to IconStyle.glass(b, null, null, shape, "LIQUID"))) {
                val tones = (4..13).flatMap { x -> (4..13).map { y -> g.getPixel(x * 10 + 5, y * 10 + 5).let { if (how == "glass") Color.alpha(it) else Color.green(it) } / 12 } }.toSet()
                assertTrue("$name, $how: only ${tones.size} tones", tones.size > 5)
            }
            // One that has no tile gets one, whatever the shape, and is in one colour on it.
            val loose = createBitmap(n, n); q.color = 0xFF2060D0.toInt(); Canvas(loose).apply { drawRect(80f, 40f, 100f, 140f, q); drawRect(40f, 80f, 140f, 100f, q) }
            val g = IconStyle.glyph(loose, null, null, shape, tile, Color.WHITE, .7f, flat = true)
            assertEquals("$name: the symbol", Color.WHITE, g.getPixel(90, 90)); assertEquals("$name: beside it", tile, g.getPixel(76, 76)); assertEquals("$name: it is smaller", tile, g.getPixel(90, 53))
        }
    }

    /** White is what this has most of, but it is a face in the middle, and no tile: that would reach the edge. */
    @Test fun theLargestThingInAPictureIsNoTile() {
        val n = 200; val shape = IconShapes.path("CIRCLE", n.toFloat()); val q = Paint(Paint.ANTI_ALIAS_FLAG); val b = createBitmap(n, n); val c = Canvas(b); c.clipPath(shape)
        c.drawColor(0xFF10D0F8.toInt()); q.color = 0xFF041410.toInt(); c.drawCircle(100f, 100f, 88f, q); q.color = Color.WHITE; c.drawCircle(100f, 100f, 76f, q); q.color = 0xFF041410.toInt(); c.drawCircle(72f, 100f, 14f, q); c.drawCircle(128f, 100f, 14f, q)
        val g = IconStyle.glyph(b, null, null, shape, 0xFFD8648F.toInt(), Color.WHITE, .7f, flat = true); save("face", g)
        assertTrue("the face ${Color.green(g.getPixel(100, 60))}, an eye ${Color.green(g.getPixel(72, 100))}", Color.green(g.getPixel(100, 60)) > Color.green(g.getPixel(72, 100)) + 60)
    }

    /** The board of a game: its edge is as even as that of a tile, but hardly any of it can be seen between the fields. */
    @Test fun aPictureThatFillsTheIconKeepsItsLightAndDark() {
        val n = 200; val shape = IconShapes.path("SQUIRCLE", n.toFloat()); val q = Paint()
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFFBBADA0.toInt())
        for (x in 0..3) for (y in 0..3) { val l = 9f + x * 46; val t = 9f + y * 46; q.color = if ((x + y) % 2 == 0) 0xFFF2744E.toInt() else 0xFFEEE4DA.toInt(); c.drawRect(l, t, l + 44, t + 44, q)
            q.color = if ((x + y) % 2 == 0) Color.WHITE else 0xFF6E655C.toInt(); c.drawRect(l + 15, t + 15, l + 30, t + 30, q) }
        val orange = 62 to 62; val white = 77 to 77; val pale = 108 to 62; val brown = 123 to 77
        for ((tile, ink) in listOf(0xFF102040.toInt() to 0xFFE0E8FF.toInt(), 0xFFE0E8FF.toInt() to 0xFF102040.toInt())) {
            val g = IconStyle.glyph(b, null, null, shape, tile, ink, .7f); fun light(at: Pair<Int, Int>) = Color.green(g.getPixel(at.first, at.second))
            assertTrue("white on orange: ${light(white)}, ${light(orange)}", light(white) > light(orange) + 60); assertTrue("brown on pale: ${light(brown)}, ${light(pale)}", light(pale) > light(brown) + 60)
        }
        // On a dark tile it is dark, on a pale one it is pale, whatever it was itself.
        for ((name, x) in listOf("the board" to b, "a bright one" to b.map { ColorUtils.blendARGB(it, Color.WHITE, .5f) }, "a dark one" to b.map { ColorUtils.blendARGB(it, Color.BLACK, .5f) })) {
            fun mean(tile: Int, ink: Int) = IconStyle.glyph(x, null, null, shape, tile, ink, .7f).let { g -> (30..170 step 4).flatMap { u -> (30..170 step 4).map { v -> Color.green(g.getPixel(u, v)) } }.average() }
            val dark = mean(Color.BLACK, Color.WHITE); val pale = mean(Color.WHITE, Color.BLACK); assertTrue("$name: $dark, $pale", dark < 105 && pale > 150)
        }
        // A dull one, all of it between two greys, uses more of what there is between the two colours.
        val dull = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { d -> for (y in 0 until n) for (x in 0 until n) d.setPixel(x, y, (100 + (x / 20 * 7 + y / 20 * 3) % 10 * 5).let { Color.rgb(it, it, it) }) }
        val g = IconStyle.glyph(dull, null, null, shape, Color.BLACK, Color.WHITE, .7f); val all = (30..170 step 5).flatMap { y -> (30..170 step 5).map { Color.red(g.getPixel(it, y)) } }
        assertTrue("${all.min()} to ${all.max()}", all.max() - all.min() in 80..180)
    }

    @Test fun everythingIsInSettings() {
        val f = File(app.cacheDir, "icy.novatheme").apply { writeBytes(nova(icy)) }
        fun texts(a: android.app.Activity) = a.window.decorView.all().filter { it.isShown }.mapNotNull { (it as? TextView)?.text?.toString() }
        fun press(a: android.app.Activity, s: Int) = a.window.decorView.all().first { (it as? TextView)?.text == a.getString(s) }.performClick()
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).setData(android.net.Uri.fromFile(f))).use { s -> s.once(R.id.theme_wallpaper) { a ->
            a.picture("theme-preview")
            val shown = (a.findViewById<android.widget.ImageView>(R.id.theme_picture).drawable as android.graphics.drawable.BitmapDrawable).bitmap
            // The middle of the first icon: a white dot, at full strength.
            assertTrue(Color.red(shown.getPixel(shown.width * 145 / 1000, shown.height * 405 / 1000)) > 200)
            assertTrue("${texts(a)}", "Icy" in texts(a)); assertTrue("the wallpaper is asked about", a.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked)
            assertEquals("nothing changes before it is used", "NORMAL", p[P.iconStyle])
            a.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked = false; press(a, R.string.theme_apply); settle()
            assertEquals("GLASS", p[P.iconStyle])
        } }
        ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls = false)).use { PickTest.Page(it).run { rest(); a.picture("page-themes"); assertEquals("Icy", name); assertTrue("${texts()}", a.getString(R.string.theme_in_use) in texts()); assertTrue(a.getString(R.string.undo_theme) in menu()) } }
    }

    @Test fun ownShapesAndIconsCanStay() {
        val themes = Themes(app); val glass = themes.ready().first().first
        assertTrue("nothing of the user's to keep", themes.takes(glass).isEmpty())
        p[P.folderIconShape] = "HEXAGON"; assertEquals(listOf(P.folderIconShape), themes.takes(glass))
        themes.apply(themes.with(glass, listOf(P.folderIconShape)))
        assertEquals("HEXAGON", p[P.folderIconShape]); assertEquals("SQUIRCLE", p[P.iconShape])
        themes.apply(glass); assertEquals("SQUIRCLE", p[P.folderIconShape])
        assertEquals("still known while another theme is on", listOf(P.folderIconShape), themes.takes(glass))
        themes.undo(); assertEquals("HEXAGON", p[P.folderIconShape])
        val item = Item(title = "A", customIcon = true, icon = png(Color.RED)); app.store.save(item)
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_READY, "0")).use { s -> s.onActivity { a ->
            settle(); a.picture("theme-options")
            assertNull(a.findViewById(R.id.theme_own_icon_shape)); assertTrue(a.findViewById<CheckBox>(R.id.theme_own_folder_shape).isChecked)
            a.findViewById<CheckBox>(R.id.theme_own_icons).run { assertTrue(isChecked); isChecked = false }
            a.findViewById<CheckBox>(R.id.theme_save_first).isChecked = true
            a.window.decorView.all().first { (it as? TextView)?.text == a.getString(R.string.theme_apply) }.performClick(); settle()
        } }
        assertEquals("the look from before is saved", "NORMAL", themes.all().values.single().first.settings[P.iconStyle.key])
        assertEquals("HEXAGON", p[P.folderIconShape]); assertEquals("LIQUID", p[P.iconStyle])
        app.icons.refresh(); val b = app.icons.of(item); assertEquals("as it was picked", Color.RED, b.getPixel(b.width / 2, b.height / 2))
        p[P.styleOwnIcons] = true; app.icons.refresh(); assertNotEquals(Color.RED, app.icons.of(item).let { it.getPixel(it.width * 3 / 20 + 12, it.height / 2) })
    }

    /** What else can be done with a theme is in the menu at the top. */
    private fun ImportActivity.menu(): List<Int> { val m = org.robolectric.fakes.RoboMenu(this); onCreateOptionsMenu(m); return (0 until m.size()).map { i -> WORDS.first { getString(it) == "${m.getItem(i).title}" } } }
    private fun ImportActivity.menu(words: Int) { val m = org.robolectric.fakes.RoboMenu(this); onCreateOptionsMenu(m); (0 until m.size()).map(m::getItem).first { it.title == getString(words) }.let { (it as org.robolectric.fakes.RoboMenuItem).click() }; settle() }
    private val WORDS = listOf(R.string.theme_details, R.string.variant_rename, R.string.variant_delete, R.string.theme_change_wallpaper, R.string.theme_add_wallpaper, R.string.theme_remove_wallpaper, R.string.theme_copy, R.string.share, R.string.theme_export, R.string.theme_delete)

    private fun middle(b: Bitmap, icon: Int) = b.getPixel(b.width * (145 + 236 * icon) / 1000, b.height * 405 / 1000)

    @Test fun thePictureShowsWhatIsTicked() {
        app.store.save(Item(title = "A", customIcon = true, icon = png(Color.RED))); p[P.styleOwnIcons] = false
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_READY, "0")).use { s -> s.onActivity { a ->
            settle(); fun shown() = (a.findViewById<android.widget.ImageView>(R.id.theme_picture).drawable as android.graphics.drawable.BitmapDrawable).bitmap
            assertEquals("the icon that the user chose", Color.RED, middle(shown(), 0)); a.picture("theme-own-off")
            a.findViewById<CheckBox>(R.id.theme_own_icons).isChecked = true; assertNotEquals("in the theme's style", Color.RED, middle(shown(), 0)); a.picture("theme-own-on")
            assertEquals("its wallpaper", 255, Color.alpha(shown().getPixel(2, 2)))
            a.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked = false; assertEquals("the user's shows through", 0, shown().getPixel(2, 2))
        } }
    }

    @Test fun aThemeCanBeTriedOn() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        TestPhone.install("t.a" to "One"); p[P.onboarded] = true; p[P.drawerColor] = 0xFF123456.toInt(); p[P.styleOwnIcons] = false
        val themes = Themes(app); val before = p.snapshot(); val ready = themes.ready().first()
        app.store.save(Item(title = "A", customIcon = true, icon = png(Color.RED)))
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_READY, "0")).use { s -> s.onActivity { a ->
            settle(); a.findViewById<CheckBox>(R.id.theme_own_icons).isChecked = true; a.findViewById<CheckBox>(R.id.theme_save_first).isChecked = true
            a.findViewById<android.view.View>(R.id.theme_try).performClick(); settle()
            assertEquals("LIQUID", p[P.iconStyle]); assertTrue(p[P.styleOwnIcons]); assertNull("not put on yet", themes.worn); assertTrue("nothing saved yet", themes.all().isEmpty())
        } }
        val go = Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.TRIAL)
        ActivityScenario.launch<LauncherActivity>(go).use { s -> s.onActivity { a ->
            settle(); a.picture("theme-trial"); a.findViewById<android.view.View>(R.id.way_back).performClick(); settle()
            assertEquals("all as it was", before, p.snapshot()); assertNull(a.findViewById(R.id.way_back))
            val back = org.robolectric.Shadows.shadowOf(a).let { x -> generateSequence { x.nextStartedActivity }.toList() }
            assertTrue("$back", back.any { it.hasExtra(ImportActivity.EXTRA_TRIED) })
        } }
        // The page comes back with everything as it was ticked.
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_TRIED, true)).use { s -> s.onActivity { a ->
            settle(); assertTrue(a.findViewById<CheckBox>(R.id.theme_own_icons).isChecked); assertTrue(a.findViewById<CheckBox>(R.id.theme_save_first).isChecked)
            a.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked = false; a.findViewById<android.view.View>(R.id.theme_try).performClick(); settle()
        } }
        ActivityScenario.launch<LauncherActivity>(go).use { s -> s.onActivity { a ->
            settle(); a.findViewById<android.view.View>(R.id.way_on).performClick(); settle()
            assertEquals(ready.name, themes.worn); assertEquals("LIQUID", p[P.iconStyle]); assertEquals("the look from before the trial", 0xFF123456.toInt(), themes.all().values.single().first.settings[P.drawerColor.key])
        } }
        themes.undo(); assertEquals(0xFF123456.toInt(), p[P.drawerColor])
        // Ended in the middle of it: the next start puts everything back.
        val now = p.snapshot(); themes.tryOn(Choice(ready)); assertNotEquals(now, p.snapshot()); Themes(app).endTrial(); assertEquals(now, p.snapshot())
    }

    /** A grey picture of any size, written line by line. */
    private fun large(w: Int, h: Int) = ByteArrayOutputStream().also { o ->
        val d = java.io.DataOutputStream(o); d.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        fun part(name: String, b: ByteArray) { val all = name.toByteArray() + b; d.writeInt(b.size); d.write(all); d.writeInt(java.util.zip.CRC32().apply { update(all) }.value.toInt()) }
        part("IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(8).array())
        part("IDAT", ByteArrayOutputStream().also { z -> java.util.zip.DeflaterOutputStream(z).use { val line = ByteArray(w + 1) { i -> if (i == 0) 0 else 0x60 }; repeat(h) { _ -> it.write(line) } } }.toByteArray()); part("IEND", ByteArray(0))
    }.toByteArray()

    /** Someone can put a photo of any size into a theme. Android stops an app that draws more than 100 MB. */
    @Test fun aThemeMayHaveAHugePhoto() {
        TestPhone.install("t.a" to "One"); p[P.onboarded] = true
        for ((w, h) in listOf(7000 to 6000, 30000 to 1200)) {
            val t = Theme("Huge", "", mapOf(P.iconShape.key to "HEXAGON"), large(w, h)); assertEquals(w to h, android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeByteArray(t.wallpaper!!, 0, t.wallpaper!!.size, this) }.let { it.outWidth to it.outHeight })
            val themes = Themes(app); val c = Choice(ThemeFile.of(t, "huge"), wallpaper = true); Themes.trying = c; themes.tryOn(c)
            ActivityScenario.launch<LauncherActivity>(Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.TRIAL)).use { s -> s.onActivity { a ->
                settle(); val shown = a.window.decorView.all().filterIsInstance<android.widget.ImageView>().mapNotNull { (it.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap }.maxBy { it.byteCount }
                assertTrue("${shown.width}×${shown.height}", shown.width >= 640 && shown.height >= 300 && shown.byteCount < 100_000_000); assertEquals(0xFF606060.toInt(), shown.getPixel(5, 5))
            } }
            themes.endTrial(); Themes.trying = null; val small = ThemePicture.paper(t, 108, 192)!!; assertTrue("${small.width}×${small.height}", small.height >= 192 && small.byteCount < 100_000_000)
        }
    }

    /** Opens the question that saves the look, and answers it. */
    private fun saveLook(name: String, check: (android.view.View) -> Unit) = ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls = false)).use { s -> PickTest.Page(s).run { rest(); menu(R.string.save_this_look)
        val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        d.findViewById<android.widget.EditText>(R.id.theme_name)!!.setText(name); check(d.window!!.decorView); d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle()
    } }

    @Test fun theLookIsSavedWithItsWallpaper() {
        val themes = Themes(app); val bytes = png(Color.GREEN); val hint = app.getString(R.string.save_wallpaper_choose)
        fun texts(v: android.view.View): List<String> = v.all().filterIsInstance<TextView>().filter { it.isShown }.map { "${it.text}" }
        // Another app has set it: the user is asked for its picture, and the theme is there even without.
        saveLook("Chosen") { v -> assertTrue(hint in texts(v)); assertTrue(v.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked) }
        assertEquals(Intent.ACTION_GET_CONTENT, org.robolectric.Shadows.shadowOf(app).nextStartedActivity.let { i -> generateSequence(i) { org.robolectric.Shadows.shadowOf(app).nextStartedActivity }.last().action })
        assertNull(themes.all().values.single { it.name == "Chosen" }.first.wallpaper)
        // Mira has set it, so it has the picture.
        assertTrue(themes.hang(Theme("x", "", emptyMap(), bytes)))
        org.junit.Assume.assumeTrue(android.app.WallpaperManager.getInstance(app).getWallpaperId(android.app.WallpaperManager.FLAG_SYSTEM) > 0)
        saveLook("Known") { v -> assertFalse(hint in texts(v)) }; assertArrayEquals(bytes, themes.all().values.single { it.name == "Known" }.first.wallpaper)
        saveLook("Bare") { v -> v.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked = false }; assertNull(themes.all().values.single { it.name == "Bare" }.first.wallpaper)
        themes.use(Choice(themes.ready()[0], saveFirst = true)); assertArrayEquals("the look from before too", bytes, themes.all().values.single { it.name !in listOf("Chosen", "Known", "Bare") }.first.wallpaper)
    }

    /** Some devices have no wallpaper at all. */
    @Test fun aThemeOnADeviceWithoutWallpaper() {
        val themes = Themes(app); val t = Theme("Green", "", emptyMap(), png(Color.GREEN)); themes.keep(t)
        fun offered(): Boolean { var there = false; ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_THEME, themes.all().keys.first())).use { s -> s.onActivity { settle(); there = it.findViewById<android.view.View>(R.id.theme_wallpaper) != null } }; return there }
        assertTrue(offered())
        org.robolectric.Shadows.shadowOf(android.app.WallpaperManager.getInstance(app)).setIsWallpaperSupported(false)
        assertFalse(offered()); assertFalse(themes.hang(t)); assertNull(Paper.copy(app)); assertFalse(Paper.still(app))
    }

    @Test fun wallpapersOfThemes() {
        for (t in Themes(app).ready().flatMap { it.looks }.distinctBy { it.painted }) { assertTrue(t.name, t.hasWallpaper); val b = Wallpapers.paint(t.painted!!, 270, 600)
            System.getenv("PICTURES")?.let { d -> File(d, "wallpaper-${t.painted}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            assertTrue("covers everything", listOf(0 to 0, 269 to 0, 0 to 599, 269 to 599, 135 to 300).all { (x, y) -> Color.alpha(b.getPixel(x, y)) == 255 }) }
        // One's own can be given a picture, and keeps it in a file.
        val themes = Themes(app); themes.keep(ThemeFile.current(app, "Mine")); val f = File(app.cacheDir, "w.png").apply { writeBytes(png(Color.GREEN)) }
        val bytes = Wallpapers.read(app.contentResolver, android.net.Uri.fromFile(f), 45)
        themes.keep(ThemeFile.hang(app, themes.all().values.single(), 0, bytes)); val t = themes.all().values.single()
        assertArrayEquals(bytes, t.first.wallpaper); assertArrayEquals(bytes, ThemeFile.read(app, ThemeFile.write(t)).first.wallpaper)
        val o = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size); assertEquals("no larger than needed", 45, o.height)
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_THEME, themes.all().keys.single())).use { s -> s.onActivity { a ->
            settle(); a.menu(R.string.theme_remove_wallpaper); assertNull(themes.all().values.single().first.wallpaper); val menu = a.menu().map(a::getString); assertTrue("$menu", a.getString(R.string.theme_add_wallpaper) in menu && a.getString(R.string.theme_remove_wallpaper) !in menu)
        } }
    }

    /** In each of Mira's own themes, what is written can be read where it is written, and tiles stand out from what they lie on. */
    @Test fun everyThemeCanBeRead() {
        val faults = ArrayList<String>()
        for (t in Themes(app).ready().flatMap { it.looks }) { val s = t.settings; fun <T : Any> get(p: Pref<T>): T { @Suppress("UNCHECKED_CAST") return (s[p.key] ?: p.default) as T }
            if (get(P.glass)) continue // there a panel takes on what is behind it
            val night = get(P.nightMode) == "ALWAYS"; fun ground(p: Pref<Int>, own: String) = if (night) get(P.nightOwn.getValue(own)).takeIf { it != 0 } ?: get(P.nightColor) else get(p)
            fun need(what: String, a: Int, b: Int, least: Double) { val c = androidx.core.graphics.ColorUtils.calculateContrast(a, b or Color.BLACK); if (c < least) faults += "${t.name} ${t.variantName}: $what, $c" }
            val drawer = ground(P.drawerColor, "DRAWER"); val folder = ground(P.folderBackground, "FOLDER"); assertEquals("nothing shines through", 255, Color.alpha(drawer) and Color.alpha(folder) and Color.alpha(get(P.searchBarColor)))
            need("names in the drawer", get(P.drawerCell.labelColor), drawer, 6.0); need("names in folders", get(P.folderCell.labelColor), folder, 6.0)
            if (get(P.iconStyle) == "GLYPH" && !get(P.iconManyTiles)) { need("symbols", get(P.iconGlyph), get(P.iconTile), 3.0); need("tiles in the drawer", get(P.iconTile), drawer, 1.1); need("tiles in folders", get(P.iconTile), folder, 1.08); need("tiles in a folder's icon", get(P.iconTile), get(P.folderIconColor), 1.08) }
            if (get(P.iconManyTiles)) for (x in P.iconTiles) { val c = get(x); need("symbols on one of the tiles", IconStyle.inkOn(c, get(P.iconGlyph)), c, 2.8); need("one of the tiles in the drawer", c, drawer, 1.5); need("one of the tiles in folders", c, folder, 1.3) }
            // On the wallpaper, where names usually are. White ones have a shadow to stand out from.
            val b = Wallpapers.paint(t.painted!!, 270, 600); val ink = get(P.desktopCell.labelColor); val soft = get(P.desktopCell.labelShadow)
            fun part(rows: IntRange, color: Int) = rows.step(4).flatMap { y -> (12..257 step 5).map { x -> androidx.core.graphics.ColorUtils.calculateContrast(color, b.getPixel(x, y)) } }.sorted()
            part(90..500, ink).let { if (it[it.size / 10] < (if (soft) 1.4 else 3.0)) faults += "${t.name}: names on the wallpaper, ${it[it.size / 10]}" }
            part(505..540, get(P.indicatorColor)).let { if (it[it.size / 10] < 1.6) faults += "${t.name}: dots that tell the pages, ${it[it.size / 10]}" }
        }
        assertEquals(emptyList<String>(), faults)
    }

    /** With several colours for the tiles, an icon gets the one it is closest to: red stays red. One without colour gets none of the loud ones. */
    @Test fun iconsGetTheTileClosestToThem() {
        val all = P.iconTiles.map { it.default }; val (coral, orange, mustard, teal, blue, brown) = all.take(5) + listOf(all[5])
        fun icon(tile: Long, sign: Long) = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { b -> val p = Paint(Paint.ANTI_ALIAS_FLAG); Canvas(b).run { p.color = tile.toInt(); drawCircle(48f, 48f, 44f, p); p.color = sign.toInt(); drawRect(34f, 34f, 62f, 62f, p) } }
        fun got(tile: Long, sign: Long = 0xFFFFFFFF) = IconStyle.closest(icon(tile, sign), all)
        assertEquals("red", coral, got(0xFFE53935)); assertEquals("pink", coral, got(0xFFE91E63)); assertEquals("orange", orange, got(0xFFFF9030)); assertEquals("yellow", mustard, got(0xFFFFD54F, 0xFF303030))
        assertEquals("green", teal, got(0xFF34A853)); assertEquals("blue", blue, got(0xFF1A73E8)); assertEquals("dark blue", blue, got(0xFF1A237E))
        assertEquals("the sign counts on a white tile", blue, got(0xFFFFFFFF, 0xFF1A73E8)); assertEquals("red on white", coral, got(0xFFFFFFFF, 0xFFE53935))
        for (grey in listOf(0xFF101010, 0xFF5B6472, 0xFF9E9E9E, 0xFFF4F4F4)) assertTrue("no loud one for grey", got(grey, 0xFFFFFFFF) !in listOf(coral, orange)); assertEquals("black", brown, got(0xFF101010, 0xFF303030))
        // What is drawn on them can be seen, whatever colour was set for it.
        for (ink in listOf(Color.WHITE, Color.BLACK, 0xFFFFF4DC.toInt(), coral)) for (t in all + listOf(Color.WHITE, Color.BLACK, 0xFF808080.toInt())) assertTrue(ColorUtils.calculateContrast(IconStyle.inkOn(t, ink), t) >= 2.8)
    }

    /** The colours can be set on the page for icons, and icons follow at once. */
    @Test fun severalTilesCanBeSet() {
        TestPhone.install("t.a" to "A"); app.prefs[P.iconStyle] = "GLYPH"; val icon = app.icons; val a = app.apps.all.first(); settle()
        fun tile() = icon.of(a).let { b -> b.getPixel(b.width / 2, (b.height * .12f).toInt()) }
        app.prefs[P.iconTile] = Color.BLUE; settle(); assertEquals(Color.BLUE, tile())
        app.prefs[P.iconManyTiles] = true; settle(); assertTrue("one of them", tile() in P.iconTiles.map { it.default })
        for (x in P.iconTiles) app.prefs[x] = Color.MAGENTA; settle(); assertEquals(Color.MAGENTA, tile())
        app.prefs[P.iconManyTiles] = false; settle(); assertEquals(Color.BLUE, tile())
    }

    /** The pictures of the themes come one after the other, and are there at once the next time. */
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h3000dp") fun themesAreShownOnceTheyAreDrawn() {
        fun open(f: (List<ImageView>) -> Unit) = ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls = false)).use { s -> PickTest.Page(s).run { settle(); menu(R.string.see_all)
            f(a.window.decorView.all().filter { c -> c.id == R.id.theme_card && c.all().any { it is ImageView } }.map { c -> c.all().filterIsInstance<ImageView>().first() }); TestPhone.run { a.picture("themes-page") } } }
        val n = Themes(app).ready().size; assertTrue(n > 3)
        // Someone has looked at many others before, so there is room for only some of these beside them.
        for (i in 0 until Shelf.MOST - n) Shelf.run { ImageView(app).show(Shelf.Entry("$i", "other $i", draw = { _, _ -> createBitmap(2, 2) }) {}, 2, 2) }
        val until = System.currentTimeMillis() + 20_000; while (Shelf.kept < Shelf.MOST - n && System.currentTimeMillis() < until) { Thread.sleep(10); settle() }
        open { all -> assertEquals(n, all.size); val end = System.currentTimeMillis() + 20_000; while (all.any { it.drawable == null } && System.currentTimeMillis() < end) { Thread.sleep(30); settle() }
            val looks = all.map { v -> (v.drawable as android.graphics.drawable.BitmapDrawable).bitmap.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList() } }; assertEquals("each has its own", n, looks.toSet().size) }
        open { all -> assertTrue("there at once", all.all { it.drawable != null }) }
    }

    /** A page that is drawn anew right after it opens jumps before the user's eyes. */
    @Test fun pagesAreDrawnOnceUnlessSomethingChanged() {
        for (page in listOf("badges", "themes", "icons", "home")) ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s ->
            fun list(a: SettingsScreen) = (a.supportFragmentManager.fragments.first() as androidx.preference.PreferenceFragmentCompat).preferenceScreen
            var first: Any? = null
            s.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); s.onActivity { first = list(it) }
            s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); s.onActivity { settle(); assertSame(page, first, list(it)) }
        }
    }
    private operator fun <T> List<T>.component6() = this[5]

    /** So was the line in the drawer, and the grabber with its letter was only ever black or white. */
    @Test fun theDrawerHasTheAccentOfTheTheme() {
        p[P.onboarded] = true; p[P.drawerTabs] = true; p[P.drawerTabStyle] = "CLASSIC"; p[P.drawerStyle] = "VERTICAL"; repeat(60) { TestPhone.install("t.n$it" to "${'A' + it % 26} app $it") }
        app.store.save(Group(0, "Games", GroupType.TAB, 2, apps = listOf("t.n1/t.n1.Main#0")))
        fun accent(name: String): Int { var c = 0; ActivityScenario.launch(LauncherActivity::class.java).use { it.onActivity { a -> a.openDrawer(); settle()
            val rv = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first { v -> v.isShown && v.itemDecorationCount > 0 }; val s = rv.getItemDecorationAt(0) as FastScroller; c = s.color
            fun touch(what: Int, y: Float) = android.view.MotionEvent.obtain(0, 0, what, rv.width - 4f, y, 0)
            s.onInterceptTouchEvent(rv, touch(android.view.MotionEvent.ACTION_DOWN, rv.height / 3f)); settle(); a.picture("drawer-accent-$name"); val root = a.window.decorView; val b = createBitmap(root.width, root.height).also { root.draw(android.graphics.Canvas(it)) }; val k = rv.resources.displayMetrics.density
            val at = IntArray(2).also(rv::getLocationInWindow); val x = at[0] + rv.width - (76 * k).toInt(); val y = at[1] + rv.height / 3
            assertTrue("$name: the letter lies on it, ${Integer.toHexString(b.getPixel(x, y))} for ${Integer.toHexString(c)}", (0..16 step 8).all { i -> kotlin.math.abs((b.getPixel(x, y) shr i and 255) - (c shr i and 255)) < 40 })
            s.onTouchEvent(rv, touch(android.view.MotionEvent.ACTION_UP, rv.height / 3f))
            assertEquals("$name: the line under the tab", c, a.window.decorView.all().filterIsInstance<app.miralauncher.ui.Tabs.Tab>().first { v -> v.isSelected }.let { v -> val t = createBitmap(v.width, v.height).also { o -> v.draw(android.graphics.Canvas(o)) }; t.getPixel(v.width / 2, v.height - 1) })
        } }; return c }
        val own = accent("mira"); assertEquals("the orange of Mira itself", 0xFFE08A3C.toInt(), own)
        val seen = listOf("Glass", "Aurora", "Neon", "Lagoon").map { n -> Themes(app).apply(Themes(app).ready().first { t -> t.name == n }.first); p[P.drawerTabs] = true; p[P.drawerTabStyle] = "CLASSIC"; p[P.drawerStyle] = "VERTICAL"; accent(n) }
        assertEquals("$seen", 5, (seen + own).toSet().size)
    }

    /** The line under a tab and the cursor were orange in every theme. */
    @Test fun searchHasTheAccentOfTheTheme() {
        p[P.onboarded] = true
        fun accent(name: String): Int { var c = 0; ActivityScenario.launch(LauncherActivity::class.java).use { it.onActivity { a -> a.openSearch(); settle(); a.picture("search-accent-$name")
            val o = a.window.decorView.all().filterIsInstance<SearchOverlay>().last(); c = o.accent; if (android.os.Build.VERSION.SDK_INT >= 29) assertNotNull(o.field.textCursorDrawable) } }; return c }
        val own = accent("mira"); assertEquals("the orange of Mira itself", 0xFFE08A3C.toInt(), own)
        val seen = listOf("Aurora", "Neon", "Lagoon").map { n -> Themes(app).apply(Themes(app).ready().first { t -> t.name == n }.first); accent(n) }
        assertEquals("$seen", 4, (seen + own).toSet().size)
        p[P.settingsColors] = "MIRA"; assertEquals("only the settings keep Mira's own colours", seen.last(), accent("settings"))
    }
}
