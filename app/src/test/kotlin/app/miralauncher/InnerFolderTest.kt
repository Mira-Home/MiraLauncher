package app.miralauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.FolderShape
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** A folder in the preview of another looks like any folder, only smaller. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class InnerFolderTest {
    private val app get() = TestPhone.app
    private val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.MAGENTA, Color.CYAN, 0xFFFF8800.toInt(), 0xFF8800FF.toInt(), Color.WHITE)
    private fun app(n: Int, into: Long, at: Int) = Item(title = "App $n", customTitle = true, customIcon = true, icon = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(colors[n % 9]) }.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), target = Launchable.App(ComponentName("a.b$n", "a.b.C"), -1), container = into, rank = at).also(app.store::save)
    private fun folder(name: String, into: Long = 0, at: Int = 0) = Item(type = ItemType.FOLDER, title = name, x = 1f, y = 1f, container = into, rank = at).also(app.store::save)
    private fun IconView.drawn(n: Int): Bitmap { alone = true; layout(0, 0, n, n); return createBitmap(n, n).also { drawAtRest(Canvas(it)) } }
    /** How much of two pictures is not the same, from 0 to 1. */
    private fun differs(a: Bitmap, b: Bitmap): Float { var n = 0; for (y in 0 until a.height) for (x in 0 until a.width) { val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (listOf(0, 8, 16, 24).any { abs((p ushr it and 255) - (q ushr it and 255)) > 70 }) n++ }; return n / (a.width * a.height).toFloat() }

    /** A folder with four apps, in one with another app, and that one's style. */
    private fun inside(f: (LauncherActivity, Item, Item, CellStyle) -> Unit) = TestPhone.launcher { a ->
        app.store.items.toList().forEach(app.store::delete)
        val out = folder("Self improvement"); app(7, out.id, 1); val inner = folder("Survival", out.id, 0); for (i in 0..3) app(i, inner.id, i)
        f(a, out, inner, Look(a, app.prefs).desktop(a))
    }

    @Test fun itHasTheShapeAndTheStyleOfTheFolder() = inside { a, out, inner, s ->
        val p = app.prefs; p[P.folderIconColor] = 0xFF303540.toInt(); p[P.folderIconOutline] = true; app.changed(); settle()
        for (shape in listOf("CIRCLE", "HEXAGON", "SQUARE", "SQUIRCLE", "FLOWER", "NONE")) for (preview in listOf("GRID", "GRID_9", "RADIAL_5", "RADIAL_9", "LINE", "STACK", "FAN")) {
            p[P.folderIconShape] = shape; p[P.folderPreview] = preview
            val small = a.iconFor(out, s).folder!!; assertEquals(2, small.size); val n = 64
            val itself = a.iconFor(inner, s).drawn(small[0].width)
            // Its outline is thicker, or it would be lost.
            val d = differs(small[0].scale(n, n), itself.scale(n, n)); assertTrue("$shape, $preview: $d", d < .06f)
        }
    }

    @Test fun itStandsOutFromTheFolderAroundIt() = inside { a, out, _, s ->
        val p = app.prefs; p[P.folderIconShape] = "CIRCLE"; p[P.folderPreview] = "RADIAL_9"
        for (color in listOf(0xFF303540, 0xCCFFFFFF, 0xFFFFFFFF, 0xFF000000, 0x80202020)) for ((outline, glass) in listOf(false to false, true to false, false to true)) {
            p[P.folderIconColor] = color.toInt(); p[P.folderIconOutline] = outline; p[P.glass] = glass; app.changed(); settle()
            val b = a.iconFor(out, s).drawn(256); val c = createBitmap(256, 256).also { x -> Canvas(x).run { drawColor(0xFF6B7488.toInt()); drawBitmap(b, 0f, 0f, null) } }
            // The one inside is on the left, and the app on the right. Above them there is only the folder around them.
            val spot = FolderShape.spots("RADIAL_9", 2, false)[0]; val half = spot.size / 2
            val at = RectF(256 * (spot.x - half), 256 * (spot.y - half), 256 * (spot.x + half), 256 * (spot.y + half)); val around = c.getPixel(128, 48); var seen = 0
            for (y in at.top.toInt()..at.centerY().toInt()) for (x in at.left.toInt()..at.right.toInt()) { val q = c.getPixel(x, y); val d = maxOf(abs(Color.red(q) - Color.red(around)), abs(Color.green(q) - Color.green(around)), abs(Color.blue(q) - Color.blue(around))); if (d in 6..90) seen++ }
            assertTrue("%08X, outline %s, glass %s: %d".format(color, outline, glass, seen), seen > 60)
        }
    }

    @Test fun aFolderInAFolderInAFolderIsStillThere() = inside { a, out, inner, s ->
        app.prefs[P.folderPreview] = "GRID"; app.prefs[P.folderIconShape] = "CIRCLE"; val deep = folder("Knots", inner.id, 9); app.store.delete(app.store.folderItems(inner).first { it.type == ItemType.ITEM }); app(5, deep.id, 0)
        val b = a.iconFor(out, s).folder!![0]; var cyan = 0
        for (y in 0 until b.height) for (x in 0 until b.width) if (b.getPixel(x, y) == colors[5]) cyan++
        assertTrue("$cyan", cyan > 4)
    }
}
