package app.miralauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import app.miralauncher.icons.IconPack
import app.miralauncher.model.P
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
