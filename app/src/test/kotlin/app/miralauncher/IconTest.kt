package app.miralauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.widget.TextView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.apps.Names
import app.miralauncher.icons.Frame
import app.miralauncher.icons.Glass
import app.miralauncher.icons.IconPack
import app.miralauncher.settings.Made
import app.miralauncher.icons.IconShapes
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Kept
import app.miralauncher.icons.Layers
import app.miralauncher.icons.Moving
import app.miralauncher.icons.Tick
import app.miralauncher.icons.Pictures
import app.miralauncher.model.AppOverride
import app.miralauncher.model.P
import app.miralauncher.model.Shapes
import app.miralauncher.settings.IconChoice
import app.miralauncher.settings.IconGrid
import app.miralauncher.ui.Match
import app.miralauncher.settings.PickerActivity
import org.junit.Assert.*
import org.junit.Test
import androidx.core.graphics.ColorUtils
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconTest {
    /** The light on the edge of a bar is worked out for its corners, and stretched between them: no step where these meet, and the brightest is what faces the light. */
    @Test fun theEdgeOfGlassIsLitByWhereItFaces() {
        for (w in listOf(288, 287, 97)) for (from in listOf(0f, .5f)) for (any in listOf(false, true)) {
            val h = 50; val b = android.graphics.Bitmap.createBitmap(w + 2, h, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF102010.toInt()) }
            val box = android.graphics.RectF(from, 0f, from + w, h.toFloat()); val c = android.graphics.Canvas(b)
            if (any) Glass.edge(c, android.graphics.Path().apply { addRoundRect(box, 25f, 25f, android.graphics.Path.Direction.CW) }, box, 54f) else Glass.Frame(FloatArray(4) { 25f }, 1f).draw(c, box)
            fun light(x: Int, y: Int) = android.graphics.Color.green(b.getPixel(x, y))
            val name = "$w from $from, ${if (any) "any shape" else "bar"}"
            for (y in listOf(0, 1, h - 2, h - 1)) for (x in 27 until w - 28) assertTrue("$name: $x, $y: ${light(x, y)}, ${light(x + 1, y)}", kotlin.math.abs(light(x, y) - light(x + 1, y)) < 12)
            val top = light(w / 2, 0); val bottom = light(w / 2, h - 1); assertTrue("$name: above $top, below $bottom", top > bottom + 15 && bottom > 0x20 + 40)
            // Up and to the left is where the light comes from. Up and to the right, the edge faces across it.
            fun side(right: Boolean) = (7..11).maxOf { y -> (0 until 12).maxOf { x -> light(if (right) w - x else x + 1, y) } }
            assertTrue("$name: left ${side(false)}, right ${side(true)}", side(false) > side(true) + 40)
            assertEquals("$name: nothing in the middle", 0x20, light(w / 2, h / 2))
        }
    }

    private val app get() = App.of(RuntimeEnvironment.getApplication())

    private fun pack(items: String) = IconPack(app.packageName, app.resources).apply {
        parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources>$items</resources>".reader()) })
    }
    private fun item(c: String, icon: String) = "<item component=\"ComponentInfo{$c}\" drawable=\"$icon\" />"

    /** Android on some phones, such as those of Honor, hands out every app's icon as a finished picture, even to the app itself. This one makes them round. */
    @org.robolectric.annotation.Implements(android.content.res.Resources::class) class Baking : org.robolectric.shadows.ShadowResources() {
        @org.robolectric.annotation.RealObject private lateinit var real: android.content.res.Resources
        @org.robolectric.annotation.Implementation fun getDrawableForDensity(id: Int, density: Int, theme: android.content.res.Resources.Theme?): Drawable? {
            fun <T> t(c: Class<T>, v: T?) = org.robolectric.util.ReflectionHelpers.ClassParameter.from(c, v)
            val d: Drawable? = org.robolectric.shadow.api.Shadow.directlyOn(real, android.content.res.Resources::class.java, "getDrawableForDensity", t(Int::class.javaPrimitiveType!!, id), t(Int::class.javaPrimitiveType!!, density), t(android.content.res.Resources.Theme::class.java, theme))
            if (d !is android.graphics.drawable.AdaptiveIconDrawable || real.getResourceTypeName(id) != "mipmap") return d
            val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.clipPath(IconShapes.path("CIRCLE", 120f))
            for (l in listOf(d.background, d.foreground)) { l.setBounds(-30, -30, 150, 150); l.draw(c) }
            return android.graphics.drawable.BitmapDrawable(real, b)
        }
    }
    private fun corner(b: Bitmap): Int = b.getPixel(b.width / 9, b.height / 9)

    @Config(shadows = [Baking::class]) @Test fun iconsAreReadInLayersWhereThePhoneOnlyHasPictures() {
        val icons = app.icons; val asked = androidx.core.content.res.ResourcesCompat.getDrawable(app.resources, R.mipmap.ic_launcher, null)
        assertTrue("the phone hands out a picture", asked is android.graphics.drawable.BitmapDrawable); assertTrue(icons.layers.baked)
        val read = Layers.read(app.resources, R.mipmap.ic_launcher); assertNotNull(read); assertNotNull(read!!.background); assertNotNull(read.foreground)
        assertNull("a drawing is no icon in layers", Layers.read(app.resources, R.drawable.ic_fg))
        app.prefs[P.iconShape] = "SQUARE"; val full = corner(icons.of(read)); assertEquals("Mira's own colour reaches the corner, with no frame around a picture", 255, full ushr 24)
        assertTrue("dark, not a pale frame: ${Integer.toHexString(full)}", androidx.core.graphics.ColorUtils.calculateLuminance(full) < .1)
        assertEquals("the icon for the pictures of the shapes", full, corner(icons.of(icons.adaptable(emptyList()))))
        // What the phone does itself is its own shape, whatever it says about that.
        app.prefs[P.iconShape] = "DEFAULT"; assertEquals("round", 0, corner(icons.of(read)) ushr 24)
    }

    @Config(shadows = [Baking::class]) @Test fun appsTakeOnAnyShapeWhereThePhoneOnlyHasPictures() {
        TestPhone.install("t.a" to "Aa"); val app = TestPhone.app; val e = app.apps.all.single { it.component.packageName == "t.a" }
        e.info.activityInfo.run { icon = R.mipmap.ic_launcher; applicationInfo.packageName = app.packageName }
        assertTrue(e.info.getIcon(0) is android.graphics.drawable.BitmapDrawable)
        val told = app.icons.aboutPhone().toString(); assertTrue(told, "of 1: 0 come in layers" in told && "1 as pictures, of which 1 have layers in the app" in told && "Mira's own icon: as a picture, its shape was found" in told)
        fun shown(shape: String): Bitmap { app.prefs[P.iconShape] = shape; app.icons.forgetAll(); return app.icons.of(e) }
        assertTrue("not a pale frame", corner(shown("SQUARE")).let { it ushr 24 == 255 && androidx.core.graphics.ColorUtils.calculateLuminance(it) < .1 })
        assertEquals("round", 0, corner(shown("DEFAULT")) ushr 24); assertEquals("round", 0, corner(shown("CIRCLE")) ushr 24)
        if (android.os.Build.VERSION.SDK_INT >= 33) { app.prefs[P.monochrome] = true; val b = shown("SQUARE"); assertTrue("in one colour", androidx.core.graphics.ColorUtils.calculateLuminance(corner(b)) > .5) }
        app.prefs[P.monochrome] = false; assertEquals(corner(shown("SQUARE")), corner(app.icons.of(e.info.activityInfo)))
        app.prefs[P.iconFrames] = "CONTINUE"; app.prefs[P.maskUnthemed] = true
        app.icons.let { i -> i.javaClass.getDeclaredField("pack").apply { isAccessible = true }.set(i, pack("")) }; assertFalse("it is no older icon", app.icons.continues(e))
    }

    /** Apps that bring a picture for it, apps that do not, icons that the user has chosen and those that move. */
    @Config(minSdk = 33) @Test fun everyIconCanBeThemed() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc", "t.d" to "Dd"); val app = TestPhone.app; val p = app.prefs
        fun one(l: String) = app.apps.all.single { it.label == l }
        one("Aa").info.activityInfo.icon = R.mipmap.ic_launcher; one("Aa").info.activityInfo.applicationInfo.packageName = app.packageName
        val red = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(Color.RED); c.drawCircle(96f, 96f, 40f, Paint().apply { color = Color.WHITE }) }
        app.store.setOverride(AppOverride(one("Cc").key, null, java.io.ByteArrayOutputStream().also { red.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()))
        app.store.setOverride(AppOverride(one("Dd").key, null, Moving.own("calendar-blue").bytes()))
        p[P.iconShape] = "SQUARE"; p[P.nightMode] = "ALWAYS"
        fun tiles(): Map<String, Int> { app.icons.refresh(); app.icons.forgetAll(); return listOf("Aa", "Bb", "Cc", "Dd").associateWith { corner(app.icons.of(one(it))) } }
        val usual = tiles(); assertEquals(Color.RED, usual["Cc"])
        p[P.monochrome] = true; val (tile, ink) = app.icons.tones(); val all = tiles()
        assertEquals("all have the same tile", setOf(tile), all.values.toSet())
        val c = app.icons.of(one("Cc")); assertEquals("the disc", ink, c.getPixel(c.width / 2, c.height / 2))
        p[P.styleOwnIcons] = false; tiles().let { assertEquals("as it was chosen", Color.RED, it["Cc"]); assertEquals(usual["Dd"], it["Dd"]); assertEquals(tile, it["Aa"]); assertEquals(tile, it["Bb"]) }
        p[P.styleOwnIcons] = true; p[P.themeAll] = false; tiles().let { assertEquals("brings one", tile, it["Aa"]); assertEquals("does not", usual["Bb"], it["Bb"]); assertEquals(Color.RED, it["Cc"]); assertEquals("Mira's own bring one", tile, it["Dd"]) }
        p[P.themeAll] = true; p[P.nightMode] = "NEVER"; assertNotEquals("light by day", tile, tiles()["Bb"]); assertEquals(app.icons.tones().first, tiles()["Bb"])
    }

    /** This phone steps in only when a launcher asks for the icon of an app. What Mira finds among its own files is as it should be. Each takes a while. */
    @org.robolectric.annotation.Implements(android.content.pm.LauncherActivityInfo::class) class Flattening {
        @org.robolectric.annotation.Implementation fun getIcon(density: Int): Drawable {
            asked++; android.os.SystemClock.sleep(30)
            val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); Canvas(b).drawPath(IconShapes.path("CIRCLE", 120f), Paint().apply { color = Color.GREEN })
            return BitmapDrawable(RuntimeEnvironment.getApplication().resources, b)
        }
        companion object { var asked = 0 }
    }

    @Config(shadows = [Flattening::class]) @Test fun eachAppIsLookedAtByItself() {
        TestPhone.install("t.a" to "Aa", "t.old" to "Old"); val app = TestPhone.app; val (e, old) = listOf("t.a", "t.old").map { p -> app.apps.all.single { it.component.packageName == p } }
        e.info.activityInfo.run { icon = R.mipmap.ic_launcher; applicationInfo.packageName = app.packageName }
        assertTrue(androidx.core.content.res.ResourcesCompat.getDrawable(app.resources, R.mipmap.ic_launcher, null) is android.graphics.drawable.AdaptiveIconDrawable); assertTrue(e.info.getIcon(0) is BitmapDrawable)
        app.prefs[P.iconShape] = "SQUARE"; app.icons.forgetAll()
        assertTrue("not the green picture", corner(app.icons.of(e)).let { it ushr 24 == 255 && ColorUtils.calculateLuminance(it) < .1 }); assertEquals("has nothing else", Color.GREEN, app.icons.of(old).let { it.getPixel(it.width / 2, it.height / 2) })
        val told = app.icons.aboutPhone().toString(); assertTrue(told, "of 2: 0 come in layers" in told && "2 as pictures, of which 1 have layers in the app" in told)
    }

    /** Someone is waiting for the pictures of the shapes. */
    @Config(shadows = [Flattening::class]) @Test fun anExampleIsFoundSoon() {
        TestPhone.install(*(0 until 100).map { "t.a$it" to "App $it" }.toTypedArray()); val app = TestPhone.app; val icons = app.icons
        Flattening.asked = 0; assertNotNull(icons.adaptable(app.apps.all.toList())); assertTrue("asked for ${Flattening.asked}", Flattening.asked < 10)
        // Nor does it wait for the icons of all apps, which are drawn anew after each change.
        val go = java.util.concurrent.CountDownLatch(1); val drawing = Icons.Companion::class.java.enclosingClass!!.getDeclaredField("workers").apply { isAccessible = true }.get(null) as java.util.concurrent.ExecutorService
        repeat(8) { drawing.execute { go.await() } }
        try {
            var got = 0; icons.inShapes(app.apps.all.toList(), listOf({ "CIRCLE" }, { "SQUARE" }), false) { _, _ -> got++ }
            val end = System.currentTimeMillis() + 5000; while (got < 2 && System.currentTimeMillis() < end) { settle(); Thread.sleep(5) }
            assertEquals(2, got)
        } finally { go.countDown() }
    }

    /** Nova keeps the icons chosen there as pictures, cut to the shape it had at the time. */
    @Test fun chosenIconsFollowTheShape() {
        fun cut(shape: String) = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawPath(IconShapes.path(shape, 150f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3568D4.toInt() }) }
        fun shown(b: Bitmap, shape: String): Bitmap { app.prefs[P.iconShape] = shape; return app.icons.unstyled(Icons.png(b), app.prefs.shape(P.iconShape))!! }
        fun blue(b: Bitmap) = corner(b).let { c -> intArrayOf(255 - (c ushr 24), Color.red(c) - 0x35, Color.green(c) - 0x68, Color.blue(c) - 0xD4).all { d -> kotlin.math.abs(d) < 3 } }
        fun Bitmap.side() = getPixel(width / 11, height / 4) ushr 24 // Outside a hexagon with its sides at the left and right cut off, inside a square.
        val tile = cut("SQUIRCLE")
        assertEquals("inside the squircle", 255, shown(tile, "SQUIRCLE").side()); assertEquals("cut to the hexagon", 0, shown(tile, "HEXAGON").side())
        assertTrue("reaches the corner of a square: ${Integer.toHexString(corner(shown(tile, "SQUARE")))}", blue(shown(tile, "SQUARE")))
        assertEquals("no shape was chosen", 255, shown(tile, "DEFAULT").side())
        for (round in listOf("SQUIRCLE:62", "SQUIRCLE:70")) { // The squares of Samsung are rounder yet.
            val b = cut(round); val n = (0 until 150).sumOf { y -> (0 until 150).count { x -> b.getPixel(x, y) ushr 24 > 200 } } / 22500f; assertTrue("$round covers $n", n in .85f.. .89f)
            assertEquals("cut to the hexagon", 0, shown(b, "HEXAGON").side()); assertTrue("$round reaches the corner of a square: ${Integer.toHexString(corner(shown(b, "SQUARE")))}", blue(shown(b, "SQUARE")))
        }
        val rim = cut("SQUIRCLE:70").also { b -> Canvas(b).drawPath(IconShapes.path("SQUIRCLE:70", 150f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x60000000; style = Paint.Style.STROKE; strokeWidth = 3f }) }
        shown(rim, "SQUARE").let { b -> val m = b.width / 10; for (i in m until b.width - m) b.getPixel(i, i).let { c -> assertTrue("the old edge shows at $i: ${Integer.toHexString(c)}", kotlin.math.abs(Color.blue(c) - 0xD4) < 6) } }
        assertEquals("a picture with an outline of its own keeps it", 0, corner(shown(cut("CIRCLE"), "SQUARE")) ushr 24)
        app.prefs[P.iconPack] = "some.pack"; assertEquals("next to the icons of a pack", 255, shown(tile, "HEXAGON").side())
        app.prefs[P.iconPack] = ""; app.prefs[P.reshapeLegacy] = false; assertEquals("nothing is to be reshaped", 255, shown(tile, "HEXAGON").side())
    }

    /** The shapes are shown with an icon that can take them, not with a frame around a picture. */
    @Test fun theShapesAreShownWithAnIconThatTakesThem() {
        TestPhone.install("t.a" to "Aa")
        val d = TestPhone.app.icons.adaptable(TestPhone.app.apps.all.toList()); assertTrue("$d", d is android.graphics.drawable.AdaptiveIconDrawable)
        val got = HashMap<Int, android.graphics.Bitmap>()
        TestPhone.app.icons.inShapes(TestPhone.app.apps.all.toList(), listOf({ "CIRCLE" }, { "SQUARE" }), false) { k, b -> got[k] = b }
        val end = System.currentTimeMillis() + 5000; while (got.size < 2 && System.currentTimeMillis() < end) TestPhone.run { settle() }
        fun corner(b: android.graphics.Bitmap) = b.getPixel(b.width / 9, b.height / 9) ushr 24
        assertEquals("round", 0, corner(got.getValue(0))); assertEquals("reaches the corner of a square", 255, corner(got.getValue(1)))
    }

    /** Whatever is wrong with an icon, the home screen has to come up. */
    @Test fun aBrokenIconHurtsNobody() {
        TestPhone.install("t.bad" to "Bad"); val app = TestPhone.app; val e = app.apps.all.single { it.component.packageName == "t.bad" }
        val pack = object : IconPack("t.pack", app.resources) { override val hasMask get() = true; override fun back(seed: Int): Drawable = throw IllegalArgumentException("a picture that cannot be drawn") }; app.prefs[P.maskUnthemed] = true
        app.icons.let { i -> i.javaClass.getDeclaredField("pack").apply { isAccessible = true }.set(i, pack); i.forget("t.bad"); assertEquals(i.size, i.of(e).width) }
    }

    @Test fun aListThatBreaksOffIsGoodUpToThere() {
        val p = IconPack(app.packageName, app.resources); fun read(s: String) = p.parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(s.reader()) })
        assertThrows(org.xmlpull.v1.XmlPullParserException::class.java) { read("<resources><item component=") }
        read("<resources>" + item("t.a/t.a.Main", "ic_lock") + "<item></resources>"); assertNotNull(p.icon(ComponentName("t.a", "t.a.Main"), true))
    }

    @Test fun aLargePhotoIsReadSmall() {
        val b = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(4000, 1000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        fun read(open: () -> java.io.InputStream?) = Pictures.older(open) { w, h -> maxOf(w, h) / 512 }
        assertTrue(read { b.inputStream() }.width in 512..1024)
        for (bad in listOf<() -> java.io.InputStream?>({ null }, { "text".byteInputStream() })) assertThrows(java.io.IOException::class.java) { read(bad) }
    }

    /** A camera lays a photo on its side and notes how to turn it. */
    @Test fun aPhotoStandsUpright() {
        val flat = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        fun note(way: Int) = "Exif\u0000\u0000MM\u0000*\u0000\u0000\u0000\b\u0000\u0001".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(1, 0x12, 0, 3, 0, 0, 0, 1, 0, way.toByte(), 0, 0, 0, 0, 0, 0)
        fun photo(way: Int) = note(way).let { n -> flat.copyOf(2) + byteArrayOf(-1, 0xE1.toByte(), 0, (n.size + 2).toByte()) + n + flat.drop(2) + ByteArray(5000) } // Android 8 does not look at files smaller than that
        for ((way, size) in listOf(1 to (80 to 40), 6 to (40 to 80), 3 to (80 to 40), 8 to (40 to 80))) assertEquals("$way", size, Pictures.older({ photo(way).inputStream() }) { _, _ -> 1 }.run { width to height })
    }

    @Test fun aRenamedStartScreenKeepsItsIcon() {
        val p = pack(item("t.chat/t.chat.Old", "ic_lock") + item("t.two/t.two.A", "ic_lock") + item("t.two/t.two.B", "ic_search") + item("t.two/t.two.C", "ic_search"))
        fun look(d: Drawable) = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).let { b -> d.setBounds(0, 0, 48, 48); d.draw(Canvas(b)); IntArray(48 * 48).also { b.getPixels(it, 0, 48, 0, 0, 48, 48) }.toList() }
        fun state(c: String, alone: Boolean) = p.icon(ComponentName.unflattenFromString(c)!!, alone)?.let(::look)
        val lock = look(p.drawable("ic_lock")!!); val glass = look(p.drawable("ic_search")!!)
        assertNotEquals(lock, glass)
        assertEquals(lock, state("t.chat/t.chat.Old", true)); assertEquals("renamed", lock, state("t.chat/t.chat.New", true))
        assertNull("an app with several icons must match exactly", state("t.chat/t.chat.New", false))
        assertEquals("an exact match comes first", lock, state("t.two/t.two.A", true)); assertEquals("the usual one", glass, state("t.two/t.two.New", true))
        assertNull("another app", state("t.cha/t.cha.Old", true))
    }

    /** A pack's light blue frame around a dark blue icon turns dark blue, and keeps its grey border. */
    @Test fun aFrameTakesOnTheColourOfItsIcon() {
        val n = 144; val navy = 0xFF1C2340.toInt(); val sky = 0xFF41BFFF.toInt(); val grey = 0xFF3E4444.toInt()
        fun pic(f: (Canvas, android.graphics.Paint) -> Unit) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { f(Canvas(it), android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)) }
        fun Bitmap.px() = IntArray(n * n).also { getPixels(it, 0, n, 0, 0, n, n) }
        fun near(a: Int, b: Int) = listOf<(Int) -> Int>(android.graphics.Color::red, android.graphics.Color::green, android.graphics.Color::blue).all { kotlin.math.abs(it(a) - it(b)) < 12 }
        val icon = pic { c, p -> p.color = navy; c.drawRoundRect(0f, 0f, 144f, 144f, 24f, 24f, p); p.color = 0xFFFFE3C7.toInt(); c.drawCircle(90f, 50f, 24f, p) }
        val frame = pic { c, p -> p.color = grey; c.drawRoundRect(6f, 6f, 138f, 138f, 44f, 44f, p); p.color = sky; c.drawRoundRect(13f, 13f, 131f, 131f, 38f, 38f, p) }
        val tone = Frame.edge(icon.px(), n)!!; assertTrue(near(navy, tone))
        val px = Frame.read(frame.px(), n)!!.recolour(tone)
        assertTrue("inside", near(navy, px[72 * n + 20])); assertTrue("border", near(grey, px[72 * n + 9])); assertEquals("outside", 0, px[0])
        assertTrue("no light blue left", px.none { android.graphics.Color.alpha(it) > 200 && android.graphics.Color.blue(it) > 120 })
        System.getenv("PICTURES")?.let { dir ->
            val after = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888); val all = Bitmap.createBitmap(2 * n + 20, n, Bitmap.Config.ARGB_8888)
            Canvas(all).run { for ((i, f) in listOf(frame, after).withIndex()) { val x = i * (n + 20f); drawBitmap(f, x, 0f, null); drawBitmap(icon, null, android.graphics.RectF(x + 23, 23f, x + 121, 121f), null) } }
            java.io.File(dir, "frame.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val several = pic { c, p -> p.color = 0xFFF08010.toInt(); c.drawRect(0f, 0f, 144f, 90f, p); p.color = Color.BLACK; c.drawRect(0f, 90f, 144f, 144f, p); p.color = Color.WHITE; c.drawCircle(72f, 72f, 50f, p) }
        assertTrue("one of its colours, not the muddy mean of them", near(0xFFF08010.toInt(), Frame.edge(several.px(), n)!!))
        assertNull("nothing but a sign has no colour to match", Frame.edge(pic { c, p -> p.color = navy; p.strokeWidth = 12f; c.drawLine(20f, 20f, 124f, 124f, p); c.drawLine(20f, 124f, 124f, 20f, p) }.px(), n))
        assertNull("nor can a mere outline be filled", Frame.read(pic { c, p -> p.color = sky; p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 8f; c.drawCircle(72f, 72f, 60f, p) }.px(), n))
        // A star with a border, filled with one colour: all of the first colour goes, and the border stays, in its notches too.
        val points = android.graphics.Path().apply { for (i in 0 until 10) { val q = if (i % 2 == 0) 62.0 else 35.0; val a = Math.PI * (i / 5.0 - .5); val x = (72 + q * Math.cos(a)).toFloat(); val y = (72 + q * Math.sin(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
        val star = pic { c, p -> p.color = grey; p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = 10f; c.drawPath(points, p); p.style = Paint.Style.FILL; p.color = sky; c.drawPath(points, p) }.px()
        val filled = Frame.read(star, n)!!.fill(IntArray(n * n) { navy })
        assertTrue("no light blue left", filled.none { Color.alpha(it) > 200 && near(sky, it) }); assertTrue(near(navy, filled[72 * n + 72]))
        val border = star.indices.filter { near(grey, star[it]) && Color.alpha(star[it]) == 255 }; assertTrue("${border.count { !near(grey, filled[it]) }} of ${border.size}", border.all { near(grey, filled[it]) })
        // Filled by an icon of two halves, on a frame that is lighter at the top.
        val lit = Frame.read(pic { c, p -> c.drawBitmap(frame, 0f, 0f, null); p.color = 0xFF55C8FF.toInt(); c.drawRect(40f, 20f, 104f, 40f, p) }.px(), n)!!
        val red = 0xFFB02020.toInt(); val done = lit.fill(IntArray(n * n) { if (it % n < 72) navy else red })
        assertTrue(near(navy, done[100 * n + 30])); assertTrue(near(red, done[100 * n + 110])); assertTrue("border", near(grey, done[72 * n + 9])); assertEquals("outside", 0, done[0])
        assertTrue("still lighter there", android.graphics.Color.red(done[30 * n + 90]) > android.graphics.Color.red(done[100 * n + 90]))
        assertTrue("to its border", lit.inside.let { it.left in 12..14 && it.right in 130..132 }); assertEquals(0f, lit.cover[72 * n + 9], .02f); assertEquals(1f, lit.cover[72 * n + 72])
    }

    /** With a pack that has nothing but a frame, on Mira's own icon. */
    @Test fun framesAreFilledUnlessTheUserWantsOthers() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!
        var icon: Drawable = app.getDrawable(R.mipmap.ic_launcher)!!; assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
        val p = object : IconPack(app.packageName, app.resources) { override fun back(seed: Int): Drawable = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF41BFFF.toInt()); cornerRadius = 22f; setStroke(4, 0xFF3E4444.toInt()); setSize(144, 144) } }.apply { parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources><iconback img1=\"x\"/><scale factor=\"0.7\"/></resources>".reader()) }) }
        fun blue(kind: String, what: String = ""): Int { app.prefs[P.iconFrames] = kind; val b = app.icons.framed(p, icon, e); System.getenv("PICTURES")?.let { d -> java.io.File(d, "frame-$kind$what.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }; return px.count { android.graphics.Color.blue(it) > 200 && android.graphics.Color.red(it) < 120 } * 100 / px.size }
        assertEquals(0, blue("FILL")); assertEquals(0, blue("NONE")); assertTrue("as the pack has it", blue("PACK") > 5)
        // Older icons, which are pictures: full squares of many colours, with sharp and with round corners.
        for (round in listOf(0f, 30f)) {
            val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = android.graphics.LinearGradient(0f, 0f, 192f, 192f, intArrayOf(0xFF101850.toInt(), 0xFFC01010.toInt(), 0xFFF0E020.toInt()), null, android.graphics.Shader.TileMode.CLAMP); Canvas(b).drawRoundRect(0f, 0f, 192f, 192f, round, round, paint)
            paint.shader = null; paint.color = Color.WHITE; Canvas(b).drawCircle(96f, 96f, 50f, paint)
            icon = BitmapDrawable(app.resources, b)
            val kind = if (round == 0f) "sharp" else "round"
            assertEquals(kind, 0, blue("FILL", kind)); assertEquals(kind, 0, blue("NONE", kind)); assertEquals(kind, 0, blue("MATCH", kind)); assertTrue(kind, blue("PACK", kind) > 5)
        }
    }

    /** A pack whose frame is only a ring, behind the icon or on top of it: the wallpaper showed between the two. */
    @Test fun aRingIsFilledToo() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!; val grey = 0xFF46464A.toInt()
        fun ring(alpha: Int = 255) = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 44f; setStroke(8, ColorUtils.setAlphaComponent(grey, alpha)); setSize(144, 144) }
        fun pack(back: Drawable?, upon: Drawable?) = object : IconPack(app.packageName, app.resources) { override fun back(seed: Int) = back; override fun upon() = upon }
            .apply { parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources><iconback img1=\"x\"/><scale factor=\"0.7\"/></resources>".reader()) }) }
        fun pic(f: (Canvas, Paint) -> Unit) = BitmapDrawable(app.resources, Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also { f(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG)) })
        val broom = pic { c, p -> p.color = 0xFFA5BFC0.toInt(); c.drawRoundRect(0f, 0f, 192f, 192f, 26f, 26f, p); p.color = 0xFFF5D030.toInt(); c.drawCircle(90f, 110f, 40f, p) }
        val sign = pic { c, p -> p.color = 0xFF2050C0.toInt(); p.strokeWidth = 20f; c.drawLine(30f, 30f, 162f, 162f, p); c.drawLine(30f, 162f, 162f, 30f, p) }
        val icons = mapOf("broom" to broom, "sign" to sign, "layers" to app.getDrawable(R.mipmap.ic_launcher)!!); val shown = ArrayList<Bitmap>()
        for ((where, p) in mapOf("behind" to pack(ring(), null), "on top" to pack(null, ring()), "faint" to pack(null, ring(150)))) for ((name, icon) in icons) {
            fun gaps(kind: String): Int { app.prefs[P.iconFrames] = kind; val b = app.icons.framed(p, icon, e).also { shown += it }; val n = b.width; val px = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }
                assertEquals("$where $name $kind: outside", 0, Color.alpha(px[0]))
                return (n / 10 until n * 9 / 10).count { x -> Color.alpha(px[n / 2 * n + x]) < if (where == "faint") 140 else 250 } }
            for (kind in listOf("FILL", "MATCH")) assertEquals("$where $name $kind", 0, gaps(kind))
            assertTrue("$where $name: as the pack has it", gaps("PACK") > 5)
        }
        System.getenv("PICTURES")?.let { d -> val n = shown[0].width; val all = Bitmap.createBitmap(9 * n, 3 * n, Bitmap.Config.ARGB_8888); Canvas(all).run { drawColor(0xFF101C60.toInt()); shown.forEachIndexed { i, b -> drawBitmap(b, i % 9f * n, i / 9f.toInt() * n.toFloat(), null) } }; File(d, "rings.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // Something in the middle, or a gap in the line, and it is not a ring.
        fun closed(f: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also { f(Canvas(it), Paint().apply { style = Paint.Style.STROKE; strokeWidth = 8f }) }.let { b -> Frame.closed(IntArray(144 * 144).also { b.getPixels(it, 0, 144, 0, 0, 144, 144) }, 144) }
        assertNull("open", closed { c, p -> c.drawArc(12f, 12f, 132f, 132f, 0f, 340f, false, p) }); assertNull("nothing at all", closed { _, _ -> }); assertNull("small", closed { c, p -> c.drawCircle(72f, 72f, 20f, p) })
    }

    /** Only the stripe of its most common colour was taken for the inside of such a frame, and the icon was squashed into that. */
    @Test fun aFrameWithAGradientIsFilledToItsBorder() {
        val n = 189; val grey = 0xFF3E4444.toInt(); val navy = 0xFF1C2340.toInt(); val blue = 0xFF4A80F2.toInt(); val purple = 0xFF3E2499.toInt()
        // What fills a frame is as much as 30 lighter or darker where that is.
        fun near(a: Int, b: Int) = listOf<(Int) -> Int>(Color::red, Color::green, Color::blue).all { kotlin.math.abs(it(a) - it(b)) < 33 }
        val ways = mapOf("down" to android.graphics.LinearGradient(0f, 0f, 0f, 189f, blue, purple, android.graphics.Shader.TileMode.CLAMP),
            "askew" to android.graphics.LinearGradient(20f, 20f, 170f, 170f, intArrayOf(0xFFFFC040.toInt(), 0xFFE03050.toInt(), 0xFF8030C0.toInt()), null, android.graphics.Shader.TileMode.CLAMP),
            "round" to android.graphics.RadialGradient(94f, 94f, 95f, 0xFF80E0FF.toInt(), 0xFF1060A0.toInt(), android.graphics.Shader.TileMode.CLAMP))
        for ((name, way) in ways) for (border in listOf(0f, 9f)) {
            val what = "$name, border $border"; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = grey; Canvas(b).drawCircle(94.5f, 94.5f, 88f, paint); paint.color = Color.WHITE; paint.shader = way; Canvas(b).drawCircle(94.5f, 94.5f, 88f - border, paint)
            val px = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }; val f = Frame.read(px, n)!!; val edge = (94.5f - 88 + border).toInt()
            assertTrue("$what: ${f.inside}", f.inside.let { it.left in edge - 1..edge + 3 && it.top in edge - 1..edge + 3 && it.right in n - edge - 3..n - edge + 1 && it.bottom in n - edge - 3..n - edge + 1 })
            for ((how, done) in mapOf("filled" to f.fill(IntArray(n * n) { navy }), "in its colour" to f.recolour(navy))) {
                fun far(i: Int) = kotlin.math.hypot(i % n - 94f, i / n - 94f)
                val left = done.indices.count { far(it) < 85 - border && !near(done[it], navy) }; assertTrue("$what, $how: $left points of the gradient are left", left == 0)
                if (border > 0) assertTrue("$what, $how: the border stays", done.indices.none { far(it) in 82f..85f && !near(done[it], grey) })
                assertEquals("$what, $how: nothing outside", 0, done[0])
            }
            if (name == "down") f.fill(IntArray(n * n) { 0xFF808080.toInt() }).let { assertTrue("$what: still lighter at the top", Color.red(it[30 * n + 94]) > Color.red(it[158 * n + 94]) + 8) }
        }
    }

    @Test fun noFrameSquashesAnIcon() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!; val red = 0xFFE02020.toInt()
        fun disc(d: Float, under: Int?) = object : Drawable() {
            override fun draw(c: Canvas) { val b = bounds; under?.let(c::drawColor); c.drawOval(b.exactCenterX() - b.width() * d, b.exactCenterY() - b.height() * d, b.exactCenterX() + b.width() * d, b.exactCenterY() + b.height() * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = red }) }
            override fun setAlpha(a: Int) = Unit; override fun setColorFilter(f: android.graphics.ColorFilter?) = Unit; @Deprecated("Deprecated in Java") override fun getOpacity() = -3
        }
        val old = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).run { drawColor(Color.WHITE); drawCircle(96f, 96f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = red }) } }
        for ((name, icon) in mapOf("in layers" to android.graphics.drawable.AdaptiveIconDrawable(android.graphics.drawable.ColorDrawable(Color.WHITE), disc(.17f, null)), "a picture" to BitmapDrawable(app.resources, old))) for ((w, h) in listOf(132f to 132f, 132f to 100f, 90f to 132f)) {
            val back = BitmapDrawable(app.resources, Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also { Canvas(it).drawRoundRect(72 - w / 2, 72 - h / 2, 72 + w / 2, 72 + h / 2, 12f, 12f, Paint().apply { color = 0xFF41BFFF.toInt() }) })
            val p = object : IconPack(app.packageName, app.resources) { override val hasMask get() = true; override fun back(seed: Int): Drawable = back }; app.prefs[P.iconFrames] = "FILL"
            val b = app.icons.framed(p, icon, e); val n = b.width; val px = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }; val at = px.indices.filter { Color.alpha(px[it]) > 200 && Color.red(px[it]) > 180 && Color.green(px[it]) < 90 }
            val wide = at.maxOf { it % n } - at.minOf { it % n }; val high = at.maxOf { it / n } - at.minOf { it / n }
            assertTrue("$name, $w by $h: a disc of $wide by $high", kotlin.math.abs(wide - high) <= 2 && wide > n * .25f)
            assertEquals("$name, $w by $h: all of it is filled", 0, px.count { Color.alpha(it) > 200 && Color.blue(it) > 200 && Color.red(it) < 120 })
        }
    }

    @Test fun framesThatThePackDoesNotHaveAreLeftOut() {
        val p = pack("<iconback img1=\"gone\" img2=\"ic_lock\" img3=\"gone_too\"/>")
        for (seed in -4..4) assertNotNull("$seed", p.back(seed))
        assertNull(pack("<iconback img1=\"gone\"/>").back(1))
    }

    /** Some apps bring a filled square for themed icons, or nothing at all. The icon itself has more to say then. */
    @Test fun aPictureInOneColourThatSaysNothingIsLeftOut() {
        val n = 200; val shape = IconShapes.path("SQUARE", n.toFloat()); fun made(f: (Canvas) -> Unit) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { f(Canvas(it)) }
        fun bar(c: Canvas, color: Int, how: android.graphics.PorterDuff.Mode? = null) = c.drawRect(40f, 85f, 160f, 115f, Paint().apply { this.color = color; how?.let { xfermode = android.graphics.PorterDuffXfermode(it) } })
        val icon = made { it.drawColor(0xFF30A020.toInt()); bar(it, Color.WHITE) }; val layers = IconStyle.Layers(made { it.drawColor(0xFF30A020.toInt()) }, made { bar(it, Color.WHITE) })
        val full = made { it.drawColor(Color.BLACK) }; val inset = made { it.drawRect(12f, 12f, 188f, 188f, Paint()) }; val half = made { it.drawColor(0x80000000.toInt()) }; val none = made { }
        val cut = made { it.drawColor(Color.BLACK); bar(it, 0, android.graphics.PorterDuff.Mode.CLEAR) }; val dot = made { it.drawCircle(100f, 50f, 20f, Paint()) }
        for (style in listOf("LIQUID", "GLASS", "GLYPH")) {
            /** Whether the ink is on the bar, beside it, and where the dot is. */
            fun ink(mono: Bitmap?): List<Boolean> {
                val b = if (style == "GLYPH") IconStyle.glyph(icon, layers, mono, shape, Color.BLACK, Color.WHITE) else made { it.drawColor(Color.BLACK); it.drawBitmap(IconStyle.glass(icon, layers, mono, shape, style), 0f, 0f, null) }
                return listOf(100 to 100, 100 to 150, 100 to 50).map { (x, y) -> Color.green(b.getPixel(x, y)) > 190 }
            }
            assertEquals("$style, without one", listOf(true, false, false), ink(null))
            for ((what, mono) in listOf("a filled one" to full, "a smaller square" to inset, "half see-through" to half, "an empty one" to none)) assertEquals("$style, $what", listOf(true, false, false), ink(mono))
            assertEquals("$style, with the bar cut out", listOf(false, true, true), ink(cut)); assertEquals("$style, with a symbol of its own", listOf(false, false, true), ink(dot))
        }
    }

    @Test fun iconsAreChosenByLetter() {
        val names = listOf("Älpha", "alarm", "2048", "Browser", "zebra") + ('B'..'M').flatMap { c -> (10..29).map { "$c icon $it" } }
        app.prefs[P.drawerColor] = 0xFF123A2C.toInt()
        var picked = ""; val opened = org.robolectric.Robolectric.buildActivity(PickerActivity::class.java, android.content.Intent().putExtra(PickerActivity.EXTRA_MODE, PickerActivity.ICON)).setup(); val a = opened.get()
        val g = IconGrid(a, names.map { n -> IconChoice(n, listOf("word-$n")) { Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(n.hashCode() or 0xFF000000.toInt()) } } }, false) { picked = it.name }
        a.setContentView(g); settle()
        val list = g.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().single(); val top = g.findViewById<TextView>(R.id.icon_letter)
        fun shown() = list.all().filterIsInstance<TextView>().map { it.text.toString() }
        assertEquals("signs, then letters whatever their marks", listOf("#", "2048", "A", "alarm", "Älpha", "B", "B icon 10"), shown().take(7)); assertEquals("#", top.text)
        a.picture("icons")
        assertEquals("from side to side", g.width, top.width); assertEquals("in the colour of the page", a.shades!!.page.ground, (top.background as android.graphics.drawable.ColorDrawable).color)
        assertEquals("above the others", list.all().first { it is TextView && it.text == "A" }.let { it.left + it.paddingLeft + list.left }, top.left + top.paddingLeft); assertEquals(a.shades!!.page.text, top.currentTextColor)
        val h = top.height
        list.scrollBy(0, 1); g.layout(g.left, g.top, g.right, g.bottom); assertEquals("#", top.text); assertEquals(0f, top.translationY)
        // Up to where the next letter touches the one on top, and then a little further.
        val next = (0 until list.childCount).map(list::getChildAt).first { it is TextView && it.text == "A" }
        list.scrollBy(0, next.top - h / 2); assertEquals("pushed away", (h / 2 - h).toFloat(), top.translationY, 1f); assertEquals("#", top.text)
        list.scrollBy(0, h / 2 + 1); assertEquals("A", top.text); assertEquals(0f, top.translationY)
        // Along the bar at the side.
        val t = android.os.SystemClock.uptimeMillis(); fun touch(action: Int, part: Float) = android.view.MotionEvent.obtain(t, t, action, list.width - 4f, list.height * part, 0).let { list.dispatchTouchEvent(it); it.recycle(); settle() }
        touch(android.view.MotionEvent.ACTION_DOWN, .1f); touch(android.view.MotionEvent.ACTION_MOVE, .5f); a.picture("icons-bar"); val middle = top.text.toString(); assertTrue(middle, middle in "F".."I")
        touch(android.view.MotionEvent.ACTION_MOVE, .999f); assertEquals("Z", shown().last { it.length == 1 }); touch(android.view.MotionEvent.ACTION_UP, .999f)
        g.filter("alp"); settle(); assertEquals(listOf("Älpha"), shown()); assertFalse(top.isShown)
        g.filter("word-zeb"); settle(); assertEquals("by its other names", listOf("zebra"), shown()); list.getChildAt(0).performClick(); assertEquals("zebra", picked)
        g.filter("qqq"); settle(); assertTrue(g.all().any { it is TextView && it.isShown && it.text == a.getString(R.string.no_icons_found) })
        g.filter(""); settle(); assertEquals("#", top.text); opened.close()
    }

    /** A pack that has [all] of these pictures, each in a colour of its own. */
    private fun drawn(items: String, vararg all: String) = object : IconPack(app.packageName, app.resources) {
        override fun names() = all.toList()
        override fun id(name: String) = all.indexOf(name) + 1
        override fun drawable(name: String): Drawable? = if (name in all) android.graphics.drawable.ColorDrawable(name.hashCode() or 0xFF000000.toInt()) else null
    }.apply { parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources>$items</resources>".reader()) }) }

    @Test fun aPackTellsWhatItHasForAnApp() {
        val days = (1..31).map { "cal_$it" }.toTypedArray()
        val p = drawn(item("t.mail/t.mail.New", "mail") + item("t.mail/t.mail.Old", "envelope") + item("t.go/t.go.A", "mail_go") + item("t.two/t.two.A", "mail_3") + item("t.x/t.x.A", "missing") + item("t.watch/t.watch.A", "watch_1") + item("t.cal/t.cal.A", "cal_31") +
            "<calendar component=\"ComponentInfo{t.cal/t.cal.A}\" prefix=\"cal_\"/><dynamic-clock drawable=\"watch_1\" hourLayerIndex=\"1\" minuteLayerIndex=\"2\" secondLayerIndex=\"3\"/>",
            "mail_alt", "mail", "envelope", "mail_2", "mail_3", "mail_go", "mailbox", "email", "mail_100", "watch", "watch_1", "watch_12", "watch12", *days)
        fun of(c: String, alone: Boolean = true) = p.made(android.content.ComponentName.unflattenFromString(c)!!, alone).map { (n, m) -> if (m != null) "$n moves" else n }
        assertEquals("its own first, then others of that name, and none that are for another app", listOf("mail", "envelope", "mail_2", "mail_alt"), of("t.mail/.New"))
        assertEquals("an app with two entries has two icons", listOf("envelope"), of("t.mail/.Old", alone = false)); assertEquals("a shortcut belongs to the app as a whole", listOf("envelope", "mail", "mail_2", "mail_alt"), of("t.mail/any").sorted())
        assertEquals("clocks move", listOf("watch_1 moves", "watch", "watch12", "watch_12"), of("t.watch/.A")); assertEquals("a calendar is there once", listOf("cal_ moves"), of("t.cal/.A"))
        assertEquals("a picture that the pack lacks", emptyList<String>(), of("t.x/.A")); assertEquals(emptyList<String>(), of("t.none/.A"))
        val all = p.every(); assertEquals(setOf("watch_1", "cal_"), all.filter { it.second != null }.map { it.first }.toSet()); assertTrue(all.map { it.first }.containsAll(listOf("mail", "cal_7")))
    }

    /** What a pack has for the app comes first and is larger, and all of it is in its usual place as well. What moves does so while it is looked at. */
    @Test @Config(qualifiers = "w360dp-h1000dp") fun iconsForTheAppComeFirst() {
        val opened = org.robolectric.Robolectric.buildActivity(PickerActivity::class.java, PickerActivity.icon(app)).setup(); opened.use { val a = opened.get(); app.prefs[P.clockSeconds] = true; var picked = ""
        val clock = Moving("t", true, true, true) { t, s -> android.graphics.drawable.ColorDrawable(if (s == Tick.DRAWN) Color.rgb(t.second * 4, 90, 90) else Color.RED) }
        fun still(n: String) = IconChoice(n) { Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(n.hashCode() or 0xFF000000.toInt()) } }
        fun moving() = IconChoice("Watch", alive = clock) { app.icons.now(clock) }
        val g = IconGrid(a, listOf(still("Alarm"), still("Bank"), still("Mail"), moving()), true, listOf(Made("Made for Watch", listOf(moving(), still("Watch 2"))))) { picked = it.name }
        a.setContentView(g); fun wait(f: () -> Boolean) { for (i in 0 until 100) { settle(); if (f()) return; Thread.sleep(20) }; fail("nothing came") }
        fun icons() = g.all().filterIsInstance<android.widget.ImageView>().filter { it.tag is IconChoice }
        fun all(name: String) = icons().filter { (it.tag as IconChoice).name == name }
        wait { icons().size == 6 && icons().all { (it.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap != null } }; a.picture("icons-made")
        val texts = g.all().filterIsInstance<TextView>().filter { it.isShown }.map { "${it.text}" }; assertEquals("Made for Watch", texts.first()); assertEquals(2, texts.count { it == "Watch" })
        val (large, usual) = all("Watch"); assertTrue("${large.height} and ${usual.height}", large.height in usual.height * 5 / 4..usual.height * 3 / 2); assertTrue(IntArray(2).also(large::getLocationInWindow)[1] < IntArray(2).also(all("Alarm")[0]::getLocationInWindow)[1])
        // Second by second, in both places.
        fun colour(v: android.widget.ImageView) = (v.drawable as android.graphics.drawable.BitmapDrawable).bitmap.let { it.getPixel(it.width / 2, it.height / 2) }
        val before = listOf(large, usual).map(::colour); val mail = colour(all("Mail")[0]); wait { colour(large) != before[0] && colour(usual) != before[1] }; assertEquals("the others stay", mail, colour(all("Mail")[0]))
        (large.parent as android.view.View).performClick(); assertEquals("Watch", picked)
        g.filter("mai"); settle(); assertEquals("a search finds each once", listOf("Mail"), icons().filter { it.isShown }.map { (it.tag as IconChoice).name }); g.filter(""); settle(); assertEquals(2, all("Watch").size) }
    }

    /** At the top, an icon is called what it is in the list below. What the pack has for the app itself is before those for apps with similar names. */
    @Test @Config(qualifiers = "w360dp-h1000dp") fun similarNamesComeAfterTheAppItself() {
        TestPhone.install("t.sky" to "Weather"); app.prefs[P.drawerColor] = 0xFF123A2C.toInt(); val sky = android.content.ComponentName("t.sky", "t.sky.Main")
        val names = arrayOf("ic_0303", "ic_0303_2", "ic_0304", "ic_0305", "breezy_weather", "feather", "maps")
        fun pack(own: String) = drawn(own + item("t.x/t.x.A", "ic_0304") + item("t.y/t.y.A", "ic_0305"), *names)
        val opened = org.robolectric.Robolectric.buildActivity(PickerActivity::class.java, PickerActivity.icon(app, sky)).setup(); val a = opened.get()
        fun made(p: IconPack) = a.choices(p, mapOf("t.sky" to "Weather", "t.x" to "Today Weather", "t.y" to "Weathering Heights")).let { named -> named to a.made(p, named) }
        val (named, first) = made(pack(item("t.sky/t.sky.Main", "ic_0303"))); assertEquals("Weather", named.getValue("ic_0303").name)
        assertEquals(listOf("Made for Weather" to listOf("Weather", "Weather"), "Similar names" to listOf("Today Weather", "Breezy weather")), first.map { m -> m.title to m.icons.map { it.name } })
        assertEquals("nothing for the app itself", listOf("Similar names"), made(pack("")).second.map { it.title })
        var picked = ""; val g = IconGrid(a, named.values.toList(), false, first) { picked = it.name }; a.setContentView(g); settle(); a.picture("icons-similar")
        val shown = g.all().filterIsInstance<TextView>().filter { it.isShown && it.id != R.id.icon_letter }.map { "${it.text}" }
        assertEquals(listOf("Made for Weather", "Weather", "Weather", "Similar names", "Today Weather", "Breezy weather"), shown.take(6))
        fun icon(n: String) = g.all().filterIsInstance<android.widget.ImageView>().first { (it.tag as? IconChoice)?.name == n }
        assertTrue("larger", icon("Weather").height > icon("Today Weather").height * 5 / 4); (icon("Today Weather").parent as android.view.View).performClick(); assertEquals("Today Weather", picked); opened.close()
    }

    @Test fun namesAreSimilarWordByWord() {
        for ((name, of) in listOf("Today Weather" to "Weather", "YouTube Music" to "YouTube", "Météo France" to "meteo", "今日天气" to "天气")) assertTrue("$name, $of", Match.holds(name, of))
        for ((name, of) in listOf("Weather" to "Today Weather", "Weathering" to "Weather", "Maps" to "", "Mega Man X" to "X")) assertFalse("$name, $of", Match.holds(name, of))
    }

    @Test fun picturesHaveReadableNames() {
        for ((f, n) in listOf("google_maps" to "Google maps", "ic_firefox" to "Firefox", "_1password" to "1password", "com_whatsapp" to "Whatsapp", "icon_48213" to null, "x" to null)) assertEquals(f, n, Names.ofIcon(f))
        assertEquals(mapOf("ic_lock" to setOf("t.a", "t.b"), "ic_search" to setOf("t.a")), pack(item("t.a/t.a.A", "ic_lock") + item("t.b/t.b.A", "ic_lock") + item("t.a/t.a.B", "ic_search")).users())
    }

    @Test fun shapesCanBeAdjusted() {
        val names = Shapes.dials.keys.toList(); val sheet = Bitmap.createBitmap(110 * names.size, 330, Bitmap.Config.ARGB_8888); val c = Canvas(sheet).apply { drawColor(-1) }
        fun area(shape: String) = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).let { b -> Canvas(b).drawPath(IconShapes.path(shape, 100f), Paint()); IntArray(10000).also { b.getPixels(it, 0, 100, 0, 0, 100, 100) }.count { Color.alpha(it) > 0 } }
        for ((n, name) in names.withIndex()) {
            val d = Shapes.dials.getValue(name)
            app.prefs[P.iconShape] = name
            val usual = app.prefs.shape(P.iconShape); assertFalse("$name says nothing extra as usual", ':' in usual)
            assertEquals("$name: its usual setting looks the same as none", area(usual).toFloat(), area("$usual:${d.usual}").toFloat(), 30f)
            val sizes = listOf(d.low, d.high).mapIndexed { row, v ->
                app.prefs[P.iconDials.getValue(name)] = v; val s = app.prefs.shape(P.iconShape)
                c.drawPath(IconShapes.path(s, 100f).apply { offset(110f * n + 5, 110f * row * 2 + 5) }, Paint(Paint.ANTI_ALIAS_FLAG)); area(s)
            }
            c.drawPath(IconShapes.path(usual, 100f).apply { offset(110f * n + 5, 115f) }, Paint(Paint.ANTI_ALIAS_FLAG))
            // Those with a number of points are made to fill their square again once they are rounded, so they only look different.
            if (name == "STAR" || name == "POLYGON") assertTrue("$name: ${apart("$name:${d.low}", "$name:${d.high}")}", apart("$name:${d.low}", "$name:${d.high}") > 100)
            else assertTrue("$name: more of it leaves less of the square: $sizes", sizes[0] > sizes[1] + 100)
        }
        System.getenv("PICTURES")?.let { File(it, "dials.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        app.prefs[P.iconShape] = "ROUNDED"; app.prefs[P.iconDials.getValue("ROUNDED")] = 40; app.prefs[P.folderIconShape] = "ROUNDED"
        assertEquals("ROUNDED:40", app.prefs.shape(P.iconShape)); assertEquals("folders have their own", "ROUNDED", app.prefs.shape(P.folderIconShape))
    }

    /** As a picture of 100 by 100: whether each point is in the shape. */
    private fun inside(shape: String) = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).let { b -> Canvas(b).drawPath(IconShapes.path(shape, 100f), Paint(Paint.ANTI_ALIAS_FLAG)); IntArray(10000).also { b.getPixels(it, 0, 100, 0, 0, 100, 100) }.map { Color.alpha(it) > 127 } }
    /** How many points are only in one of them. */
    private fun apart(a: String, b: String) = inside(a).zip(inside(b)).count { (x, y) -> x != y }

    @Test fun shapesCanBeMadeOver() {
        val more = listOf("STAR", "STAR;n=3", "STAR;n=12;deep=20", "STAR;deep=75", "STAR:50;n=8", "POLYGON", "POLYGON;n=3", "POLYGON;n=4", "POLYGON:30;n=3;turn=180", "POLYGON;n=12", "FLOWER;n=3", "FLOWER;n=5", "FLOWER:30;n=8", "FLOWER:12;n=12;turn=10",
            "VESSEL;n=2", "VESSEL;n=4", "VESSEL;n=6", "VESSEL;turn=90", "TEARDROP;tip=0", "TEARDROP;tip=1", "TEARDROP;tip=3", "PEBBLE", "PEBBLE;stone=10", "PEBBLE;stone=40", "PEBBLE;stone=75", "PEBBLE;stone=100", "SQUARE;turn=45", "ROUNDED;turn=30", "CYLINDER;turn=45", "CROP;turn=20",
            "CORNERS=SCOOP,SCOOP,SCOOP,SCOOP", "CORNERS=SCOOP*100,CUT*55,SQUIRCLE*60,CIRCLE*40", "CORNERS=ROUNDED*100,SQUARE,ROUNDED*100,SQUARE;turn=45")
        val sheet = Bitmap.createBitmap(1100, 330, Bitmap.Config.ARGB_8888); val c = Canvas(sheet).apply { drawColor(-1) }
        for ((i, s) in more.withIndex()) {
            val p = IconShapes.path(s, 100f); val at = p.approximate(.05f).let { a -> val x = a.indices.filter { it % 3 == 1 }.map { a[it] }; val y = a.indices.filter { it % 3 == 2 }.map { a[it] }; RectF(x.min(), y.min(), x.max(), y.max()) } // not the bounds, which count points that only bend the line
             c.drawPath(android.graphics.Path(p).apply { offset(i % 11 * 100f, i / 11 * 110f) }, Paint(Paint.ANTI_ALIAS_FLAG))
            assertTrue("$s stays in its square: $at", at.left > -.6f && at.top > -.6f && at.right < 100.6f && at.bottom < 100.6f)
            assertTrue("$s is as large as it can be: $at", maxOf(at.width(), at.height()) > 84)
            assertTrue("$s is around the middle", inside(s)[50 * 100 + 50])
        }
        System.getenv("PICTURES")?.let { File(it, "shapes-more.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        // What was there before looks as it always did, however it is written.
        for ((a, b) in listOf("POLYGON" to "HEXAGON_TALL", "FLOWER;n=4" to "FLOWER", "VESSEL;n=3" to "VESSEL", "TEARDROP;tip=2" to "TEARDROP", "PEBBLE;stone=0" to "PEBBLE", "SQUARE;turn=0" to "SQUARE", "SQUARE;turn=90" to "SQUARE", "CORNERS=CIRCLE*100,CIRCLE,CIRCLE,CIRCLE" to "CIRCLE")) assertTrue("$a, $b: ${apart(a, b)}", apart(a, b) <= 20)
        for (v in 0..95 step 5) { val n = apart("PEBBLE;stone=$v", "PEBBLE;stone=${v + 5}"); assertTrue("one pebble turns into the next: $v, $n", n in 1..1500) }
    }

    @Test fun whatIsSetMakesTheShape() {
        fun now() = app.prefs.shape(P.iconShape)
        val s = P.iconShaping
        app.prefs[P.iconShape] = "STAR"; assertEquals("STAR", now()); app.prefs[s.counts.getValue("STAR")] = 7; app.prefs[s.depth] = 60; app.prefs[s.turn] = 20; app.prefs[P.iconDials.getValue("STAR")] = 0; assertEquals("STAR:0;n=7;deep=60;turn=20", now())
        app.prefs[P.folderIconShape] = "STAR"; assertEquals("folders have their own", "STAR", app.prefs.shape(P.folderIconShape))
        app.prefs[P.iconShape] = "CIRCLE"; assertEquals("nothing to turn", "CIRCLE", now()); app.prefs[P.iconShape] = "TEARDROP"; app.prefs[s.tip] = 0; assertEquals("TEARDROP;tip=0", now())
        app.prefs[P.iconShape] = "CUSTOM"; app.prefs[s.turn] = 0; app.prefs[P.corners[1]] = "SCOOP"; app.prefs[P.cornerSizes[1]] = 80; assertEquals("CORNERS=ROUNDED,SCOOP*80,ROUNDED,ROUNDED", now())
    }

    @Test fun theShapeOfThePackIsFound() {
        fun icon(shape: String, n: Int) = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawPath(IconShapes.path(shape, 116f + n % 3 * 4).apply { offset(12f, 10f) }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF336699.toInt() + n }) }
        fun mask(name: String) = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).let { b -> Canvas(b).drawPath(IconShapes.path(name, 100f), Paint()); IntArray(10000).also { b.getPixels(it, 0, 100, 0, 0, 100, 100) }.map { Color.alpha(it) > 0 } }
        for (shape in listOf("CIRCLE", "SQUIRCLE", "ROUNDED", "SQUARE", "TEARDROP", "HEXAGON")) {
            // A few odd ones out must not spoil it.
            val found = IconShapes.shared((0..9).map { icon(shape, it) } + listOf(icon("PENTAGON", 0), icon("CYLINDER", 1)))
            assertNotNull(shape, found)
            val wrong = mask(shape).zip(mask(found!!)).count { (a, b) -> a != b }
            assertTrue("$shape: $wrong of 10000 differ", wrong < 250)
        }
        assertNull("no two alike", IconShapes.shared(listOf("CIRCLE", "SQUARE", "PENTAGON", "CYLINDER", "TEARDROP", "HEXAGON").mapIndexed { i, s -> icon(s, i) }))
        app.prefs[P.iconShape] = "PACK"; assertEquals("without a pack", "DEFAULT", app.prefs.shape(P.iconShape))
        app.prefs[P.packShape] = "some.pack 1\nOUTLINE=1.000"; assertEquals("OUTLINE=1.000", app.prefs.shape(P.iconShape))
    }

    /** A pack's icons are made of pixels, but a folder in their shape is as smooth as in any other. */
    @Test fun theShapeOfThePackIsSmooth() {
        val n = 300; val sheet = Bitmap.createBitmap(5 * n, 2 * n, Bitmap.Config.ARGB_8888); val c = Canvas(sheet).apply { drawColor(Color.WHITE) }
        for ((k, shape) in listOf("CIRCLE", "SQUIRCLE", "ROUNDED", "TEARDROP", "HEXAGON").withIndex()) {
            val icons = (0..9).map { i -> Bitmap.createBitmap(168, 168, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawPath(IconShapes.path(shape, 145.6f).apply { offset(11.2f, 11.2f) }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF336699.toInt() + i }) } }
            fun edge(name: String) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawPath(IconShapes.path(name, n - 20f).apply { offset(10f, 10f) }, Paint(Paint.ANTI_ALIAS_FLAG)) }
            val real = edge(shape); val found = edge(IconShapes.shared(icons)!!); c.drawBitmap(real, k * n.toFloat(), 0f, null); c.drawBitmap(found, k * n.toFloat(), n.toFloat(), null)
            // By how many pixels the edge is off, all the way round.
            val off = (0 until n).sumOf { y -> (0 until n).sumOf { x -> kotlin.math.abs(Color.alpha(real.getPixel(x, y)) - Color.alpha(found.getPixel(x, y))) } } / 255f / (4 * n)
            assertTrue("$shape: $off", off < .3f)
        }
        System.getenv("PICTURES")?.let { File(it, "pack-shapes.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }

    /** A shape that follows the pack needs one. Without it, there is again what the user had before. */
    @Test fun withoutAPackTheShapeIsWhatItWasBefore() {
        val p = app.prefs; p[P.iconPack] = app.packageName; p[P.iconShape] = "HEXAGON"; p[P.iconShape] = "PACK"; p[P.iconShape] = "PACK"; p[P.folderIconShape] = "PACK"
        settle(); p[P.iconPack] = ""; settle(); assertEquals("HEXAGON", p[P.iconShape]); assertEquals("never set", P.folderIconShape.default, p[P.folderIconShape])
        p[P.iconPack] = app.packageName; settle(); p[P.iconShape] = "SQUARE"; p[P.iconPack] = ""; settle(); assertEquals("one of its own stays", "SQUARE", p[P.iconShape])
    }

    /** Working out what is the picture on an icon takes long, so it is done once, and not each time Mira starts. */
    @Test fun aStyledIconIsKeptForTheNextStart() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!; val dir = File(app.cacheDir, "styles"); val p = app.prefs; p[P.iconShadow] = false
        fun files() = dir.listFiles().orEmpty().toList()
        fun started() = Icons(app).apply { refresh() }.let { i -> i.of(e).let { b -> b to i.pane(b) }.also { i.written() } }
        p[P.iconStyle] = "NORMAL"; started(); assertEquals("nothing to work out", 0, files().size)
        p[P.iconStyle] = "LIQUID"; val (first, pane) = started(); val f = files().single(); assertNotNull(pane)
        fun marked(b: Bitmap) = b.getPixel(b.width / 2, b.height / 2) == Color.MAGENTA
        fun mark(f: File) = f.outputStream().use { Bitmap.createBitmap(first.width, first.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // As it was, but for what is lost when a see-through colour is written down.
        val (again, pane2) = started(); assertEquals(pane!!.name to true, pane2!!.name to pane2.clear); assertTrue(again.isMutable)
        for (ground in listOf(Color.BLACK, Color.WHITE)) { fun on(b: Bitmap) = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { o -> Canvas(o).run { drawColor(ground); drawBitmap(b, 0f, 0f, null) } }
            val x = on(first); val y = on(again); for (i in 0 until x.width * x.height) { val c = x.getPixel(i % x.width, i / x.width); val d = y.getPixel(i % x.width, i / x.width); assertTrue(maxOf(kotlin.math.abs(Color.red(c) - Color.red(d)), kotlin.math.abs(Color.green(c) - Color.green(d)), kotlin.math.abs(Color.blue(c) - Color.blue(d))) <= 2) } }
        mark(f); assertTrue("read rather than worked out", marked(started().first)); assertEquals(1, files().size)
        // Whatever changes what it looks like leads to another one.
        val ways = listOf<() -> Unit>({ p[P.iconShape] = "CIRCLE" }, { p[P.iconStyle] = "GLASS" }, { p[P.iconStyle] = "GLYPH" }, { p[P.iconGlyph] = Color.RED }, { p[P.iconTile] = Color.YELLOW })
        for ((i, way) in ways.withIndex()) { way(); assertFalse("change $i", marked(started().first)); files().forEach(::mark); assertTrue("change $i is kept too", marked(started().first)) }
        // A broken file is as good as none.
        p[P.iconStyle] = "LIQUID"; val one = started().first; files().forEach { it.writeText("no picture") }; val new = started().first; assertTrue(marked(one)); assertFalse(marked(new)); assertTrue(files().any { it.length() > 100 })
        // A clock changes all the time.
        app.store.setOverride(AppOverride(e.key, null, Moving.own("clock-light").bytes())); p[P.styleOwnIcons] = true; val before = files().toSet(); started(); assertEquals(before, files().toSet())
    }

    /** They must not fill the phone. */
    @Test fun onlySoManyPicturesAreKept() {
        val dir = File(app.cacheDir, "some"); val kept = Kept(dir, 4, 10); val b = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888); val now = System.currentTimeMillis()
        for (i in 0 until 10) { kept["$i"] = b; File(dir, "$i").setLastModified(now - 100_000 + i * 1000) }
        assertNotNull("in use again", kept["0"]); kept["new"] = b
        assertEquals("the ones not looked at for the longest are gone", (listOf("0", "new") + (3..9).map { "$it" }).toSet(), dir.list()!!.toSet()); assertNull(kept["1"])
        kept["0"] = Bitmap.createBitmap(5, 5, Bitmap.Config.ARGB_8888); assertNull("of another size", kept["0"])
    }

    /** An icon that is a dark rounded square already must stay dark up to its edge, whatever its shape becomes. */
    @Test fun reshapingLeavesNoRim() {
        for (shape in listOf("SQUIRCLE", "ROUNDED", "SQUARE", "CIRCLE")) for (radius in listOf(30f, 60f)) {
            app.prefs[P.iconShape] = shape; app.prefs[P.reshapeLegacy] = true; app.icons.refresh()
            val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
            Canvas(b).drawRoundRect(8f, 8f, 184f, 184f, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101010.toInt() })
            val out = app.icons.of(BitmapDrawable(app.resources, b))
            System.getenv("PICTURES")?.let { d -> File(d, "rim-$shape-${radius.toInt()}.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            assertTrue("drawn at all", Color.alpha(out.getPixel(out.width / 2, out.height / 2)) == 255)
            var pale = 0
            for (y in 0 until out.height) for (x in 0 until out.width) out.getPixel(x, y).let { if (Color.alpha(it) > 100 && Color.red(it) > 60) pale++ }
            assertEquals("$shape, corners of $radius", 0, pale)
        }
    }
}
