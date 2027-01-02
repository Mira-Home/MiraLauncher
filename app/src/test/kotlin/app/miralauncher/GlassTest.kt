package app.miralauncher

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColor
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.test.core.app.ApplicationProvider
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.*
import app.miralauncher.TestPhone.all
import app.miralauncher.ui.FolderShape
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.Dress
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.dp
import app.miralauncher.ui.FolderLook
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.MenuEntry
import app.miralauncher.ui.MenuRow
import app.miralauncher.ui.PopupMenu
import app.miralauncher.settings.Paper
import app.miralauncher.settings.SettingsScreen
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Glass as a graphics chip draws it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xxhdpi", sdk = [36])
class GlassTest {
    private val app = ApplicationProvider.getApplicationContext<App>()

    /** [v] over [paper], in the way that a phone does it. Drawing into a picture in memory leaves out what only a graphics chip can do. */
    private fun chip(v: View, paper: Bitmap): Bitmap {
        val w = v.width; val h = v.height; val node = RenderNode("all").apply { setPosition(0, 0, w, h) }
        node.beginRecording(w, h).let { c -> c.drawBitmap(paper, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)); v.draw(c) }; node.endRecording()
        return ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1).use { reader ->
            HardwareRenderer().run { setLightSourceGeometry(w / 2f, 0f, 1200f, 1600f); setLightSourceAlpha(.039f, .19f); setSurface(reader.surface); setContentRoot(node); createRenderRequest().setWaitForPresent(true).syncAndDraw(); destroy() }
            reader.acquireNextImage().use { i -> val p = i.planes[0]; val b = createBitmap(p.rowStride / p.pixelStride, h); b.copyPixelsFromBuffer(p.buffer); Bitmap.createBitmap(b, 0, 0, w, h) }
        }
    }
    private fun Bitmap.save(name: String) { System.getenv("PICTURES")?.let { File(it, "$name.png").outputStream().use { o -> compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun until(what: String, done: () -> Boolean) { for (i in 0 until 200) { settle(); if (done()) return; Thread.sleep(20) }; fail("waited for $what in vain") }

    /** The next test has another wallpaper of the same number. */
    @org.junit.After fun rest() = Paper::class.java.getDeclaredField("now").run { isAccessible = true; set(null, null) }

    /** What was still being found out when an app came to its end is never told. The next one has to look for itself. */
    @Test fun aLookThatWasCutOffHoldsNobodyUp() {
        Paper.look(object : android.content.ContextWrapper(app) { override fun getApplicationContext() = this }) { fail("told") }
        for (i in 0 until 200) if (Thread.getAllStackTraces().keys.any { it.name == "wallpaper" }) Thread.sleep(20)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper().queue).reset()
        var done = 0; Paper.look(app) { done++ }; Paper.look(app) { done++ }; until("both looks") { done == 2 }
    }

    private fun furnish() {
        TestPhone.install("t.clock" to "Clock", "t.mail" to "Mail", "t.maps" to "Maps", "t.music" to "Music", "t.notes" to "Notes", "t.photos" to "Photos", "t.phone" to "Phone")
        val t = Themes(app); t.use(Choice(t.ready().first { it.id == "mira.glass" })); val all = app.apps.all.filter { it.component.packageName.startsWith("t.") }
        fun icon(i: Int, box: Long, x: Int = i % 4, y: Int = 0) = app.store.save(Item(title = all[i].label, target = Launchable.App(all[i].component), x = x.toFloat(), y = y.toFloat(), container = box))
        app.prefs[P.desktopCols] = 4; app.prefs[P.dockCols] = 4
        for (i in 0..6) icon(i, Box.DESKTOP, y = 2 + i / 4); for (i in 0..3) icon(i + 2, Box.DOCK, i)
        val f = Item(type = ItemType.FOLDER, title = "Media", customTitle = true, x = 3f, y = 3f, container = Box.DESKTOP); app.store.save(f); for (i in 0..3) icon(i, f.id)
        app.store.save(Item(type = ItemType.SEARCH_BAR, x = 0f, y = 0f, w = 4f, h = 1f, container = Box.DESKTOP))
    }

    @Test fun glassBendsTheWallpaper() {
        furnish()
        launcher { l ->
            fun grid(w: Int, h: Int) = createBitmap(w, h).also { b -> val c = Canvas(b); c.drawColor(0xFFE8D9C0.toInt()); val p = android.graphics.Paint().apply { strokeWidth = w / 180f }
                for (i in 0..60) { p.color = if (i % 3 == 0) 0xFF1F3A5F.toInt() else 0xFFC0392B.toInt(); c.drawLine(i * w / 18f, 0f, i * w / 18f, h.toFloat(), p); p.color = if (i % 3 == 0) 0xFF1F3A5F.toInt() else 0xFF2E86AB.toInt(); c.drawLine(0f, i * w / 18f, w.toFloat(), i * w / 18f, p) } }
            val w = l.root.width; val h = l.root.height
            for ((name, paper) in listOf("grid" to grid(w, h)) + listOf(Wallpapers.LAGOON, Wallpapers.AURORA, Wallpapers.GLASS, Wallpapers.DUNE).map { it.lowercase() to Wallpapers.paint(it, w, h) }) {
                app.backdrop.stand(null); val plain = chip(l.root, paper); app.backdrop.stand(paper); var bent = chip(l.root, paper)
                until("the glass") { bent = chip(l.root, paper); !bent.sameAs(plain) }
                plain.save("lens-$name-plain"); bent.save("lens-$name")
            }
        }
    }

    /** Android clears away views that are no longer shown whenever it likes. The last one can go just after it was counted. */
    @Test fun glassThatIsGoneIsLeftAlone() { launcher { l ->
        val b = (l.application as App).backdrop; val f = b.javaClass.getDeclaredField("glasses").apply { isAccessible = true }; val before = f.get(b)
        f.set(b, object : java.util.WeakHashMap<View, FloatArray>() { override val keys get() = object : AbstractMutableSet<View>() { override val size = 1; override fun add(element: View) = false; override fun iterator() = mutableSetOf<View>().iterator() } })
        try { b.dull = !b.dull; b.dull = !b.dull } finally { f.set(b, before) }
    } }

    /** A folder and a menu lie above icons: those are seen through them too, bent and out of focus. */
    @Test fun whatLiesAboveIconsBendsThemToo() {
        furnish()
        launcher { l ->
            val w = l.root.width; val h = l.root.height; val paper = Wallpapers.paint(Wallpapers.LAGOON, w, h); app.backdrop.stand(paper); settle()
            fun icon(name: String) = l.root.all().filterIsInstance<IconView>().first { it.isShown && it.label == name }
            fun look(name: String, part: () -> View) {
                app.backdrop.away = true; val plain = chip(l.root, paper); app.backdrop.away = false; var bent = plain
                until("the glass of the $name") { bent = chip(l.root, paper); !bent.sameAs(plain) }
                plain.save("lens-$name-plain"); bent.save("lens-$name")
                val at = IntArray(2); part().let { v -> v.getLocationInWindow(at); var differ = 0; for (y in 0 until v.height step 4) for (x in 0 until v.width step 4) if (bent.getPixel(at[0] + x, at[1] + y) != plain.getPixel(at[0] + x, at[1] + y)) differ++; assertTrue("$name: $differ", differ > v.width * v.height / 32) }
            }
            icon("Media").performClick(); settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            // The wallpaper keeps its colours behind an open folder, and so it does in what is of glass.
            chip(l.root, paper).let { b -> val at = IntArray(2); icon("Clock").let { v -> v.getLocationInWindow(at); val c = b.getPixel(at[0] + v.width / 2, at[1] + v.height / 3); assertTrue("%08X".format(c), Color.blue(c) > Color.red(c) + 25) } }
            look("folder") { l.root.all().filterIsInstance<FolderWindow>().last().panel }
            l.closeFolders(); settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            icon("Notes").performLongClick(); settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            look("menu") { l.root.all().filterIsInstance<PopupMenu>().single() }
        }
    }

    /** Android shows the middle of an upright wallpaper on a phone on its side, and that is what the glass there bends. */
    @Test fun glassKnowsTheWallpaperOnASideToo() {
        org.robolectric.RuntimeEnvironment.setQualifiers("w800dp-h360dp-land-xhdpi"); furnish()
        launcher { l ->
            val w = l.root.width; val h = l.root.height; assertTrue(w > h); val paper = Wallpapers.paint(Wallpapers.LAGOON, h, w); assertTrue(Paper.hang(app, paper))
            val high = h * h / w; val seen = Bitmap.createBitmap(paper, 0, (w - high) / 2, h, high).scale(w, h)
            // The middle of the screen is the middle of the picture, and the screen is as wide as that.
            val at = app.backdrop.apply { back = 1f }.place(w, h, h, w)!!; assertEquals(h / 2f, w / 2f * at[0] + at[1], .5f); assertEquals(w / 2f, h / 2f * at[0] + at[2], .5f); assertEquals(h.toFloat(), w * at[0], .5f); app.backdrop.back = 0f
            l.wallpaperIs(android.app.WallpaperColors.fromBitmap(seen)); settle()
            l.root.all().filterIsInstance<IconView>().first { it.isShown && it.label == "Notes" }.performLongClick(); settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            val menu = l.root.all().filterIsInstance<PopupMenu>().single(); val on = IntArray(2).also(menu::getLocationInWindow)
            app.backdrop.away = true; val plain = chip(l.root, seen); app.backdrop.away = false; var bent = plain
            until("the glass") { bent = chip(l.root, seen); !bent.sameAs(plain) }; plain.save("side-menu-plain"); bent.save("side-menu")
            var differ = 0; for (y in 0 until menu.height step 4) for (x in 0 until menu.width step 4) if (bent.getPixel(on[0] + x, on[1] + y) != plain.getPixel(on[0] + x, on[1] + y)) differ++
            assertTrue("$differ", differ > menu.width * menu.height / 32)
        }
    }

    /** What is held for its menu stays as it is, everything else steps back, and all of it comes back afterwards. */
    @Test fun aMenuOfGlassComesOutOfWhatIsHeld() {
        furnish(); val icons = app.icons
        launcher { l ->
            val w = l.root.width; val h = l.root.height; fun wait() { settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); settle() }
            fun icon(name: String) = l.root.all().filterIsInstance<IconView>().first { it.isShown && it.label == name }
            fun menus() = l.root.all().filterIsInstance<PopupMenu>()
            fun words(m: PopupMenu) = m.all().filterIsInstance<android.widget.TextView>().filter { it.isShown }
            icon("Notes").performLongClick(); wait(); var m = menus().single(); val held = icon("Notes")
            assertEquals("it is drawn above the rest", 0f, held.transitionAlpha, 0f); assertEquals("the others are where they were", 1f, icon("Mail").transitionAlpha, 0f)
            words(m).let { t -> assertTrue(t.size >= 4); assertEquals("side by side", 1, t.map { v -> IntArray(2).also(v::getLocationInWindow)[1] }.distinct().size)
                assertTrue("all of each name", t.all { v -> v.layout.getEllipsisCount(0) == 0 }) }
            l.closePopup(); wait(); assertTrue(menus().isEmpty()); assertEquals(1f, held.transitionAlpha, 0f)
            // One opened while the other is still on its way out.
            icon("Phone").performLongClick(); wait(); l.closePopup(); icon("Mail").performLongClick(); wait(); assertEquals(1, menus().size); assertEquals(1f, icon("Phone").transitionAlpha, 0f); assertEquals(0f, icon("Mail").transitionAlpha, 0f)
            l.closePopup(now = true); assertTrue(menus().isEmpty()); assertEquals(1f, icon("Mail").transitionAlpha, 0f)
            fun rows(n: Int) = List(n) { i -> MenuRow(listOf("New message", "New private tab", "Scan", "Search")[i % 4], icon = icons.of(l.app.store.items.first { it.title == listOf("Mail", "Maps", "Clock", "Music")[i % 4] }), drag = {}) {} } +
                MenuEntry.entries.filter { it.name in setOf("EDIT", "REMOVE", "INFO", "UNINSTALL") }.map { e -> MenuRow(app.getString(e.label), symbol = e.symbol) {} }
            fun open(name: String, n: Int) { val v = icon(name); val b = l.boundsInRoot(v); val i = v.iconBounds(); l.menu(rows(n), b.left + i.centerX().toInt(), b.top + i.top.toInt(), b.top + i.bottom.toInt(), v); wait() }
            fun on(b: Bitmap) { l.wallpaperIs(android.app.WallpaperColors.fromBitmap(b)); app.backdrop.stand(b); app.backdrop.away = true; val plain = chip(l.root, b); app.backdrop.away = false; until("the glass") { !chip(l.root, b).sameAs(plain) } }
            for ((paper, night) in listOf(Wallpapers.LAGOON to false, Wallpapers.GLASS to false, Wallpapers.AURORA to true, Wallpapers.RETRO to false)) {
                app.prefs[P.nightMode] = if (night) "ALWAYS" else "NEVER"; app.changed(); wait(); val b = Wallpapers.paint(paper, w, h); on(b)
                icon("Media").performClick(); wait(); chip(l.root, b); wait(); chip(l.root, b).save("folder-glass-${paper.lowercase()}"); l.closeFolders(); wait(); open("Phone", 2); fun ink(name: Int) = l.root.all().filterIsInstance<android.widget.TextView>().single { it.text.toString() == app.getString(name) }.currentTextColor
                assertEquals("no colour of its own", ink(R.string.menu_info), ink(R.string.menu_uninstall))
                // Glass that is meant to be light is that only where it is light behind it.
                val dark = l.root.all().filterIsInstance<android.widget.TextView>().single { it.text.toString() == app.getString(R.string.menu_info) }.currentTextColor != Color.WHITE; assertEquals(paper, paper == Wallpapers.RETRO, dark); chip(l.root, b).save("menu-glass-${paper.lowercase()}"); l.closePopup(now = true); settle()
            }
            // Too many for the room there is: what can be done with the app moves together at the top.
            val b = Wallpapers.paint(Wallpapers.GLASS, w, h); on(b); wait(); open("Phone", 9); m = menus().single(); assertTrue("${m.height}", m.height < h); assertTrue(words(m).size > 9)
            assertEquals("nothing shines through it", 1f, icon("Phone").transitionAlpha, 0f); chip(l.root, b).save("menu-glass-many"); l.closePopup(now = true); settle()
            icon("Media").performClick(); wait(); l.root.all().filterIsInstance<FolderWindow>().last().all().filterIsInstance<IconView>().first { it.label == "Maps" }.performLongClick(); wait(); chip(l.root, b).save("menu-glass-folder"); l.closePopup(now = true); l.closeFolders(); wait()
            l.openDrawer(); wait(); chip(l.root, b); wait(); chip(l.root, b).save("drawer-glass"); l.root.all().filterIsInstance<AppDrawer>().single().all().filterIsInstance<IconView>().first { it.isShown && it.label == "Photos" }.performLongClick(); wait(); chip(l.root, b).save("menu-glass-drawer")
        }
    }

    /** What is smaller than the screen goes out of focus beyond its own edges, too, such as the buttons that are there while a setting is looked at. */
    @Test fun nothingBehindAMenuIsCutOff() {
        furnish()
        launcher { l ->
            fun wait() { settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); settle() }
            LauncherActivity::class.java.getDeclaredMethod("preview", String::class.java, Int::class.java).run { isAccessible = true; invoke(l, "home", 0) }; wait()
            val b = createBitmap(l.root.width, l.root.height).apply { eraseColor(0xFFE8E2D0.toInt()) }; val at = l.boundsInRoot(l.findViewById(R.id.way_back))
            fun steps(p: Bitmap, edge: Int) = (edge - l.dp(10)..edge + l.dp(10)).maxOf { y -> val x = at.centerX(); kotlin.math.abs(Color.red(p.getPixel(x, y)) - Color.red(p.getPixel(x, y + 1))) }
            val sharp = chip(l.root, b); assertTrue("it has an edge", steps(sharp, at.bottom) > 60); l.root.all().filterIsInstance<IconView>().first { it.isShown && it.label == "Notes" }.performLongClick(); wait(); chip(l.root, b); wait()
            val p = chip(l.root, b); p.save("menu-glass-buttons")
            // What is out of focus is drawn small, but shadows would not get any smaller with it: this one was four times as large.
            fun red(d: Int) = Color.red(p.getPixel(at.centerX(), at.bottom + d))
            val halo = (l.dp(60)..l.dp(130)).maxOf { d -> kotlin.math.abs(red(d) - red(l.dp(220))) }; assertTrue("the shadow is no larger: $halo", halo <= 1)
            for (edge in listOf(at.top, at.bottom)) assertTrue("at $edge of $at: ${steps(p, edge)}", steps(p, edge) < 16)
        }
    }

    /** The buttons are side by side in every language, with all of their names. Where they need a second line, they stand right below each other. */
    @Test fun theMenusButtonsAreSideBySideInEveryLanguage() {
        furnish(); app.prefs[P.nightMode] = "ALWAYS"
        launcher { l ->
            val b = Wallpapers.paint(Wallpapers.GLASS, l.root.width, l.root.height); l.wallpaperIs(android.app.WallpaperColors.fromBitmap(b)); settle()
            val v = l.root.all().filterIsInstance<IconView>().first { it.isShown && it.label == "Notes" }; val r = l.boundsInRoot(v); val few = setOf(MenuEntry.EDIT, MenuEntry.REMOVE, MenuEntry.WIDGETS, MenuEntry.INFO, MenuEntry.UNINSTALL)
            for (lang in app.assets.locales.map(java.util.Locale::forLanguageTag).filter { it.language.isNotEmpty() }.distinct() + java.util.Locale.ENGLISH) for (set in listOf(few, few + MenuEntry.STORE)) {
                val c = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply { setLocale(lang) })
                val names = MenuEntry.entries.filter { it in set }.map { c.getString(it.label) }; l.menu(MenuEntry.entries.filter { it in set }.mapIndexed { i, e -> MenuRow(names[i], symbol = e.symbol, line = e.line) {} }, r.centerX(), r.top, r.bottom, v); settle()
                val m = l.root.all().filterIsInstance<PopupMenu>().single(); val all = m.all().filterIsInstance<android.widget.TextView>().toList(); val at = all.map { t -> IntArray(2).also(t::getLocationInWindow).let { it[0] + t.width / 2 to it[1] } }
                assertEquals("$lang", names, all.map { "${it.text}" }); assertTrue("$lang: all of each name", all.all { it.layout.getEllipsisCount(0) == 0 }); assertTrue("$lang: on the screen", m.x >= 0 && m.x + m.width <= l.root.width)
                val lines = at.groupBy({ it.second }, { it.first }).values.toList(); assertTrue("$lang: $lines", lines.size <= 2); if (lines.size == 2 && lines[0].size == lines[1].size) lines[0].zip(lines[1]).forEach { (x, y) -> assertEquals("$lang: $lines", x.toFloat(), y.toFloat(), 2f) }
                if (lang.language == "de" && set.size > 5) { settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); chip(l.root, b).save("row-de") }; l.closePopup(now = true); settle()
            }
        }
    }

    /** The arrow is one piece with the menu: it points at the middle of what is held, light runs around it, and there is no line between the two. */
    @Test fun theArrowOfAMenuIsOnePieceWithIt() {
        furnish(); app.prefs[P.nightMode] = "ALWAYS"
        launcher { l ->
            fun wait() { settle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); settle() }
            for (paper in listOf(Wallpapers.GLASS, Wallpapers.RETRO)) {
                app.prefs[P.nightMode] = if (paper == Wallpapers.RETRO) "NEVER" else "ALWAYS"; app.changed(); wait()
                val b = Wallpapers.paint(paper, l.root.width, l.root.height); l.wallpaperIs(android.app.WallpaperColors.fromBitmap(b)); app.backdrop.stand(b); wait(); Thread.sleep(200); wait()
                val v = l.root.all().filterIsInstance<IconView>().first { it.isShown && it.label == "Phone" }; val r = l.boundsInRoot(v); val i = v.iconBounds()
                val rows = MenuEntry.entries.filter { it.name in setOf("EDIT", "REMOVE", "INFO", "UNINSTALL") }.map { e -> MenuRow(app.getString(e.label), symbol = e.symbol) {} }; val x = r.left + i.centerX().toInt()
                for (below in listOf(false, true)) {
                    val y = r.top + i.top.toInt(); l.menu(rows, x, if (below) l.dp(20) else y, if (below) l.dp(80) else y + i.height().toInt(), v); wait(); chip(l.root, b); wait(); val p = chip(l.root, b); p.save("arrow-${paper.lowercase()}-$below")
                    val m = l.root.all().filterIsInstance<PopupMenu>().single(); assertEquals("above the middle of it", x.toFloat(), m.x + m.width / 2f, 2f)
                    val beak = l.dp(8); val side = (m.y + if (below) beak else m.height - beak).toInt(); val out = if (below) -1 else 1
                    fun light(x: Int, y: Int) = p.getPixel(x, y).let { Color.red(it) + Color.green(it) + Color.blue(it) } / 3f
                    fun line(x: Int, y: Int) = (-3..3).maxOf { light(x, y + it) } - light(x, y - out * l.dp(4))
                    assertTrue("light on the rim beside it", line(x + l.dp(40), side) > 25); assertTrue("and on its tip", line(x, side + out * l.dp(6)) > 15)
                    assertTrue("none in between: ${line(x, side)}", line(x, side) < 10)
                    // Over several rows, as what is out of focus has some grain.
                    val across = (x - l.dp(3)..x + l.dp(3)).map { i -> (-l.dp(2)..l.dp(2)).map { light(i, side + it) }.average() }; val step = across.zipWithNext { a, b -> abs(a - b) }.max(); assertTrue("no crease: $step", step < 2); l.closePopup(now = true); wait()
                }
            }
        }
    }

    /** Light glass is dark in front of something dark. Nothing else changes: neither glass that is dark, nor what is no glass, nor what cannot be seen through. */
    @Test fun lightGlassIsDarkInFrontOfSomethingDark() {
        val p = app.prefs; fun look(glass: Boolean) = Look(app, p.also { it[P.glass] = glass }, dark = false, wall = 0xFF3A2A60.toInt())
        val light = 0x9EF4F6FA.toInt(); val dark = 0x991B1F28.toInt(); val solid = 0xFFF4F6FA.toInt(); val pale = 0xFFE8E2D0.toInt()
        val l = look(true); val now = l.thick(light); assertEquals(Color.WHITE, Look.textOn(now)); assertEquals("as clear as it was", Color.alpha(light), Color.alpha(now)); assertTrue("%08X".format(now), ColorUtils.calculateLuminance(now or Color.BLACK) < .05)
        assertEquals("what lies behind it counts, not the wallpaper", light, l.thick(light, pale)); assertEquals(dark, l.thick(dark)); assertEquals("never too bright at night", dark, l.thick(dark, pale)); assertEquals(solid, l.thick(solid)); assertEquals("folders as Mira has them at first go with its menus", P.folderBackground.default, l.thick(P.folderBackground.default))
        assertEquals("unless it is seen through all the same", Color.WHITE, Look.textOn(l.thick(solid, clear = true)))
        p[P.folderBackground] = light; assertEquals("names in a folder go by it", Color.WHITE, look(true).folderCell(app).color); assertNotEquals(Color.WHITE, look(true).folderCell(app, pale).color)
        assertEquals("without glass", light, look(false).thick(light))
    }

    /** In front of something nearly black, white words can be read on light glass as well, and yet it is no different there. */
    @Test fun glassIsNoLighterTheDarkerItsWallpaperIs() {
        app.prefs[P.glass] = true; val light = 0x59F4F6FA; app.prefs[P.folderBackground] = light
        for (paper in listOf(0xFF3A2A60, 0xFF0A0F2A, 0xFF070713, 0xFF000000).map { it.toInt() }) {
            val l = Look(app, app.prefs, dark = false, wall = paper); val name = "%08X".format(paper); assertTrue(name, ColorUtils.calculateLuminance(l.thick(light) or Color.BLACK) < .05)
            for (style in listOf(Dress.THEME, Dress.GLASS)) Dress.of(app, l, style)!!.ground.let { on -> assertTrue("$name, $style: a widget on %08X".format(on), ColorUtils.calculateLuminance(on or Color.BLACK) < .08) }
        }
    }

    /** What Android calls the main colour of a wallpaper can be that of a small part. How light or dark all of it is counts for what is written on it. */
    @Test fun aSmallBrightSpotDoesNotMakeAWallpaperLight() {
        app.prefs[P.glass] = true; val light = 0x9EF4F6FA.toInt(); val moon = 0xFFE4E8F2.toInt(); val night = 0xFF101420.toInt(); val dusk = 0xFFD8DCE6.toInt()
        launcher { l ->
            fun ink(main: Int, hints: Int): Int { l.wallpaperIs(android.app.WallpaperColors(Color.valueOf(main), null, null, hints)); return Look(app, app.prefs, dark = false).run { Look.textOn(seen(thick(light))) } }
            val dark = android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME; val bright = android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT
            assertNotEquals("a light one", Color.WHITE, ink(moon, 0)); assertEquals("the moon in a black sky", Color.WHITE, ink(moon, dark))
            assertEquals("found to be neither for once", Color.WHITE, ink(dusk, 0)); assertNotEquals("another one", Color.WHITE, ink(0xFFF4E0C0.toInt(), 0))
            assertEquals("a dark one", Color.WHITE, ink(night, 0)); assertNotEquals("a black drawing on white", Color.WHITE, ink(night, bright))
        }
    }

    /** Whoever has a wallpaper from elsewhere learns how to get glass that bends it. */
    @Test fun theSettingsTellHowToBendTheWallpaper() {
        val words = app.getString(R.string.glass_paper); val m = android.app.WallpaperManager.getInstance(app); m.setBitmap(createBitmap(90, 200))
        fun shown(): Boolean { var there = false; androidx.test.core.app.ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "themes")).use { s ->
            val id = Paper.present(app)!!; s.onActivity { a -> until("the wallpaper, and not what was known of it before") { Paper.now?.let { it.id == id && (it.picture == null) == Paper.unseen(app, false) } == true }; settle(); val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first()
                (list.adapter as androidx.preference.PreferenceGroupAdapter).run { there = (0 until itemCount).any { getItem(it)?.title == words } } } }; return there }
        app.prefs[P.glass] = false; assertFalse("without glass", shown()); app.prefs[P.glass] = true; assertTrue("not known", shown())
        val paper = Wallpapers.paint(Wallpapers.LAGOON, 90, 200); m.setBitmap(paper); Paper.keep(app, Paper.present(app)!!, Wallpapers.file(paper, Bitmap.CompressFormat.PNG, 100)); assertFalse("known", shown())
    }

    /** From Android 15 on, a wallpaper that is neither light nor dark is dimmed a little. What is seen through glass has to be as dark. */
    @Test fun glassIsAsDarkAsTheWallpaperBehindIt() {
        furnish()
        launcher { l ->
            val w = l.root.width; val h = l.root.height; val paper = createBitmap(w, h).apply { eraseColor(0xFFC8C8C8.toInt()) }; assertTrue(Paper.hang(app, paper))
            fun hints(k: Int) { l.wallpaperIs(android.app.WallpaperColors(Color.valueOf(0xFFC8C8C8.toInt()), null, null, k)); settle() }
            val bar = l.root.all().first { it is app.miralauncher.ui.SearchBar && it.isShown }; val at = IntArray(2).also(bar::getLocationOnScreen)
            fun through() = chip(l.root, paper).getPixel(at[0] + bar.width * 3 / 4, at[1] + bar.height / 2).let(Color::red)
            app.backdrop.away = true; hints(android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT); val clear = through(); app.backdrop.away = false
            assertEquals(0f, app.backdrop.dim, 0f); var light = through(); until("the glass") { light = through(); light != clear || Paper.now != null }
            hints(0); assertEquals(.05f, app.backdrop.dim, .001f); until("dimmed glass") { through() < light }
            val lost = light - through(); assertTrue("$light became ${light - lost}", lost in 3..11)
            hints(android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME); assertEquals(0f, app.backdrop.dim, 0f)
        }
    }

    /** Newer versions of Android go by how a wallpaper looks while it is dimmed. One that is only dark then is dimmed and not dimmed by turns, and what Android says about it always comes before it does something else. */
    @Test fun aWallpaperOnTheEdgeOfDarkIsAsAndroidShowsIt() {
        furnish(); val dark = android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME
        launcher { l ->
            fun hints(k: Int): Float { l.wallpaperIs(android.app.WallpaperColors(Color.GRAY.toColor(), null, null, k)); settle(); return app.backdrop.dim }
            fun hang(b: Bitmap) {
                // Without a phone, each new wallpaper is said to be the first, so its copy has to be put where it belongs.
                assertTrue(Paper.hang(app, b)); val id = Paper.present(app)!!; Paper.keep(app, id, Wallpapers.file(b, Bitmap.CompressFormat.PNG, 100)); hints(0)
                until("the wallpaper") { Paper.now?.run { this.id == id && picture != null } == true }; Thread.sleep(300); settle()
            }
            fun plain(c: Long) = createBitmap(l.root.width, l.root.height).apply { eraseColor(c.toInt()) }
            hang(plain(0xFF9A9A9A)); assertEquals("as long as Android looks at the picture as such", .05f, hints(0), .001f)
            // From here on this phone is known to be one that does so. The second is only just light enough, and not if it is made smaller in another way than Android's.
            for (b in listOf(plain(0xFF9A9A9A), createBitmap(320, 640).apply { setPixels(IntArray(320 * 640) { Color.rgb(255 * (it % 320) / 320, 255 * (it / 320) / 640, 128) }, 0, 320, 0, 0, 320, 640) })) {
                hang(b); assertEquals("found dark, so it is dimmed now", .05f, hints(dark), .001f); assertEquals("found not to be, so it is not", 0f, hints(0), 0f); assertEquals(.05f, hints(dark), .001f)
            }
            // All others are what Android says.
            for (c in listOf(0xFF707070, 0xFFB0B0B0)) { hang(plain(c)); assertEquals(.05f, hints(0), .001f); assertEquals(0f, hints(dark), 0f); assertEquals(.05f, hints(0), .001f) }
        }
    }

    /** What Android says can still be about the wallpaper before. That is no reason to take this phone for one that dims by turns. */
    @Test fun whatWasSaidAboutTheWallpaperBeforeDoesNotCount() {
        furnish(); val dark = android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME
        launcher { l ->
            fun hints(k: Int): Float { l.wallpaperIs(android.app.WallpaperColors(Color.GRAY.toColor(), null, null, k)); settle(); return app.backdrop.dim }
            hints(dark); val b = createBitmap(l.root.width, l.root.height).apply { eraseColor(0xFF9A9A9A.toInt()) }; assertTrue(Paper.hang(app, b)); val id = Paper.present(app)!!; Paper.keep(app, id, Wallpapers.file(b, Bitmap.CompressFormat.PNG, 100)); hints(dark)
            until("the wallpaper") { Paper.now?.run { this.id == id && picture != null } == true }; Thread.sleep(300); settle(); hints(dark)
            assertEquals("found to be neither, so it is dimmed", .05f, hints(0), .001f); assertEquals(.05f, hints(0), .001f)
        }
    }

    /** Android starts the home screen anew when the wallpaper's colours change. It is on its first page then, and the wallpaper has to go along. */
    @Test fun theWallpaperGoesAlongWhenTheHomeScreenStartsAnew() {
        TestPhone.install("t.a" to "Phone"); app.prefs[P.onboarded] = true; app.prefs[P.pageCount] = 3
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { l -> settle(); assertEquals(0f, app.backdrop.moved, 0f); l.workspace.jumpTo(2); assertEquals(1f, app.backdrop.moved, 0f) }
            s.recreate(); s.onActivity { l -> settle(); assertEquals(0, l.workspace.page); assertEquals(0f, app.backdrop.moved, 0f) }
        }
    }

    /** Glass can come and go while the home screen stays in front, as with the look of a single widget. */
    @Test fun itLooksAtTheWallpaperAsSoonAsThereIsGlass() = TestPhone.launcher { l ->
        val p = app.prefs; p[P.glass] = false; p[P.iconStyle] = "NORMAL"; p[P.widgetStyle] = "OWN"; app.changed(); settle(); assertFalse(app.backdrop.watches)
        val w = Item(type = ItemType.WIDGET, w = 2f, h = 2f, look = "GLASS"); app.store.save(w); app.changed(); settle(); assertTrue(l.lifecycle.currentState.toString(), app.backdrop.watches)
        app.store.delete(w); app.changed(); settle(); assertFalse(app.backdrop.watches)
    }

    /** On whatever wallpaper, what is written on a menu stands out from every part of the glass, and the glass still has the colour of what is behind it. */
    @Test fun wordsOnThickGlassCanBeRead() {
        TestPhone.install("t.a" to "Phone")
        TestPhone.launcher { l ->
            app.prefs[P.glass] = true; app.changed(); settle(); val w = l.root.width; val h = l.root.height
            val all = listOf(0xFF000000, 0xFF101840, 0xFF0B5D3B, 0xFFB03020, 0xFF808080, 0xFFF0A010, 0xFF20C0E0, 0xFFFFFFFF).map { it.toInt() }
            val b = createBitmap(w, h).also { o -> val c = Canvas(o); val p = Paint(); for ((i, k) in all.withIndex()) { p.color = k; c.drawRect(0f, h * i / 8f, w.toFloat(), h * (i + 1) / 8f, p) } }
            app.backdrop.stand(b)
            for ((color, ink) in listOf(0xE0F4F6FA to 0xFF202124, 0xE61B1F28 to 0xFFFFFFFF).map { it.first.toInt() to it.second.toInt() }) {
                val v = View(l).apply { background = l.look.panel("FOLDER", color, l.dp(26).toFloat(), app.backdrop.parts(l, ink, 5.5f), .12f) }
                l.root.addView(v, android.widget.FrameLayout.LayoutParams(w, h)); settle(); app.backdrop.away = true; val plain = chip(l.root, b); app.backdrop.away = false; until("the glass") { !chip(l.root, b).sameAs(plain) }
                val now = chip(l.root, b); now.save("words-${"%08X".format(ink)}"); l.root.removeView(v)
                for ((i, k) in all.withIndex()) {
                    val at = now[w / 2, h * i / 8 + h / 16]; val name = "%08X on %08X: %08X".format(ink, k, at); assertTrue(name, ColorUtils.calculateContrast(ink, at) >= 5.4)
                    val y = ColorUtils.calculateLuminance(k); if (ink != Color.WHITE && y > .4) assertEquals("$name: light enough, so it stays as it is", y, ColorUtils.calculateLuminance(at), .13)
                    val was = FloatArray(3); val then = FloatArray(3); Color.colorToHSV(k, was); Color.colorToHSV(at, then)
                    if (was[1] > .6f) { val apart = kotlin.math.abs(was[0] - then[0]).let { minOf(it, 360 - it) }; assertTrue("$name: the same hue, not $apart apart", apart < 25); assertTrue("$name: not pale", then[1] > .08f) }
                }
            }
        }
    }

    /** White on clear glass, on a white drawer: what the icons show was as good as gone. */
    @Test fun clearGlassIsDarkerWhereWhatIsBehindItIsPale() {
        val p = app.prefs; p[P.iconStyle] = "LIQUID"; p[P.styleOwnIcons] = true; val q = Paint(Paint.ANTI_ALIAS_FLAG)
        val icon = app.icons.picked(createBitmap(200, 200).also { b -> Canvas(b).run { drawColor(0xFF2060C0.toInt()); q.color = Color.WHITE; drawCircle(100f, 100f, 40f, q) } }.let { b -> java.io.ByteArrayOutputStream().also { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray() })!!
        assertTrue("clear glass", app.icons.pane(icon)!!.clear)
        fun drawn(ground: Int, folder: Boolean = false): Bitmap {
            val v = IconView(app, CellStyle(app, p, P.drawerCell, ground)).apply { if (folder) { this.folder = listOf(icon); folderLook = FolderLook("GRID", "NONE", Color.TRANSPARENT) } else this.icon = icon }
            v.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 300, 300)
            return createBitmap(300, 300).also { b -> val c = Canvas(b); c.drawColor(ground); v.draw(c) }
        }
        /** The white circle, and the glass beside it. */
        fun stands(b: Bitmap, folder: Boolean): Double {
            val size = app.dp(48).toFloat(); val at = if (folder) FolderShape.spots("GRID", 1, true).single() else FolderShape.Spot(.5f, .5f, 1f)
            val x = 150 + size * (at.x - .5f); val y = 149 + size * (at.y - .5f); val far = size * at.size * .31f
            return ColorUtils.calculateContrast(b[x.toInt(), y.toInt()] or Color.BLACK, b[(x + far).toInt(), y.toInt()] or Color.BLACK)
        }
        val was = p[P.drawerCell.label]; p[P.drawerCell.label] = false
        try {
            for (ground in listOf(0xFFF7F7F7, 0xFFFFFFFF, 0xFFF2E6CF, 0xFFCFE3F5, 0xFF101114, 0xFF3A6EA5)) for (folder in listOf(false, true)) {
                val b = drawn(ground.toInt(), folder); val name = java.lang.Long.toHexString(ground); b.save("clear-$name-$folder"); assertTrue("on $name, in a folder $folder: ${stands(b, folder)}", stands(b, folder) >= 2.4)
            }
            assertEquals("nothing over what is dark", Color.TRANSPARENT, CellStyle(app, p, P.drawerCell, 0xFF3A6EA5.toInt()).shade)
        } finally { p[P.drawerCell.label] = was }
    }
}
