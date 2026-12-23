package app.miralauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.IconShapes
import app.miralauncher.model.P
import app.miralauncher.model.Shapes
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())

    private fun pack(items: String) = IconPack(app.packageName, app.resources).apply {
        parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources>$items</resources>".reader()) })
    }
    private fun item(c: String, icon: String) = "<item component=\"ComponentInfo{$c}\" drawable=\"$icon\" />"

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
            assertTrue("$name: more of it leaves less of the square: $sizes", sizes[0] > sizes[1] + 100)
        }
        System.getenv("PICTURES")?.let { File(it, "dials.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        app.prefs[P.iconShape] = "ROUNDED"; app.prefs[P.iconDials.getValue("ROUNDED")] = 40; app.prefs[P.folderIconShape] = "ROUNDED"
        assertEquals("ROUNDED:40", app.prefs.shape(P.iconShape)); assertEquals("folders have their own", "ROUNDED", app.prefs.shape(P.folderIconShape))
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
