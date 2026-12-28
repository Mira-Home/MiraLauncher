package app.miralauncher

import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import app.miralauncher.TestPhone.install
import app.miralauncher.icons.Icons
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLauncherApps
import kotlin.math.abs

/** Has a picture for each shortcut. */
@Implements(LauncherApps::class)
class PicturedShortcuts : ShadowLauncherApps() {
    @Implementation fun getShortcutIconDrawable(s: ShortcutInfo, density: Int): Drawable? = pictures[s.id]
    companion object { val pictures = HashMap<String, Drawable>() }
}

/** Many apps cut the photos and signs on their shortcuts to a circle. On a tile of another shape these fill it as well, with no frame around them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "xhdpi")
class RoundPictureTest {
    private val app get() = TestPhone.app
    private fun save(b: Bitmap, name: String) { System.getenv("PICTURES")?.let { java.io.File(it, "round-$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun near(a: Int, b: Int) = Color.alpha(a) > 250 && listOf(16, 8, 0).all { abs((a shr it and 255) - (b shr it and 255)) < 26 }

    /** A circle [part] as wide as the picture. */
    private fun disc(part: Float, paint: Canvas.(Paint) -> Unit): Drawable = BitmapDrawable(app.resources, Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also { b ->
        val whole = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also { Canvas(it).paint(Paint(Paint.ANTI_ALIAS_FLAG)) }
        Canvas(b).drawCircle(100f, 100f, 100 * part, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.BitmapShader(whole, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP) })
    })
    private val sky = 0xFF2F6FB5.toInt(); private val grass = 0xFF3C7A35.toInt(); private val green = 0xFF4CAF50.toInt()
    private fun photo(part: Float = 1f) = disc(part) { p -> drawColor(sky); p.color = grass; drawRect(0f, 110f, 200f, 200f, p); p.color = 0xFFF0C020.toInt(); drawCircle(100f, 80f, 26f, p) }
    private fun plus(part: Float = 1f) = disc(part) { p -> drawColor(green); p.color = -1; p.strokeWidth = 10f; drawLine(70f, 100f, 130f, 100f, p); drawLine(100f, 70f, 100f, 130f, p) }

    @Test fun theyFillAnyShape() {
        val shapes = listOf("SQUIRCLE", "SQUARE", "CIRCLE", "TEARDROP", "HEXAGON", "ROUNDED")
        for (part in listOf(1f, .8f)) for (shape in shapes) {
            val a = app.icons.plain(photo(part), shape, whole = true); val b = app.icons.plain(plus(part), shape, whole = true); save(a, "photo-$shape-$part"); save(b, "plus-$shape-$part"); val n = a.width
            // All that is seen is sky, grass, sun and what lies between them, and on the other green and white. The frame was a pale tint of these.
            val upper = listOf(.16f, .5f, .84f).map { a.getPixel((n * it).toInt(), (n * .15f).toInt()) }.filter { Color.alpha(it) > 250 }; assertTrue("$shape $part: ${upper.map(Integer::toHexString)}", upper.isNotEmpty() && upper.all { near(it, sky) })
            val lower = listOf(.16f, .5f, .84f).map { a.getPixel((n * it).toInt(), (n * .85f).toInt()) }.filter { Color.alpha(it) > 250 }; assertTrue("$shape $part: ${lower.map(Integer::toHexString)}", lower.isNotEmpty() && lower.all { near(it, grass) })
            for (y in 0 until n step 3) for (x in 0 until n step 3) b.getPixel(x, y).let { c -> if (Color.alpha(c) > 250) assertTrue("$shape $part at $x $y: ${Integer.toHexString(c)}", Color.green(c) >= 170 && abs(Color.red(c) - Color.blue(c)) < 12) }
            assertTrue("the sign stays in the middle", near(b.getPixel(n / 2, n / 2), -1)); assertTrue("and as large as it was in the circle", near(b.getPixel((n * .7f).toInt(), n / 2), green))
        }
        // In a circle nothing has to be cut off.
        app.icons.plain(photo(), "CIRCLE", whole = true).let { b -> val n = b.width; assertTrue(near(b.getPixel(n / 2, (n * .4f).toInt()), 0xFFF0C020.toInt())); assertTrue("not enlarged", near(b.getPixel(n / 2, (n * .22f).toInt()), sky)) }
    }

    /** What has an outline of its own is no circle, and keeps the tile that lets it be seen. The icons of apps stay as they are as well. */
    @Test fun nothingElseChanges() {
        fun same(a: Bitmap, b: Bitmap) = a.sameAs(b)
        val star = BitmapDrawable(app.resources, Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawPath(Path().apply { for (i in 0 until 10) { val r = if (i % 2 == 0) 98.0 else 42.0; val a = i * Math.PI / 5; val x = (100 + r * Math.sin(a)).toFloat(); val y = (100 - r * Math.cos(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green }) })
        val ring = BitmapDrawable(app.resources, Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawCircle(100f, 100f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green; style = Paint.Style.STROKE; strokeWidth = 24f }) })
        val badged = BitmapDrawable(app.resources, (photo(.9f) as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888, true).also { b -> Canvas(b).drawCircle(172f, 172f, 26f, Paint().apply { color = Color.RED }) })
        for ((name, d) in listOf("star" to star, "ring" to ring, "one with a sign on it" to badged)) assertTrue(name, same(app.icons.plain(d, "SQUIRCLE", whole = true), app.icons.plain(d, "SQUIRCLE")))
        assertFalse("the icon of an app", same(app.icons.plain(photo(), "SQUIRCLE"), app.icons.plain(photo(), "SQUIRCLE", whole = true)))
        app.prefs[P.reshapeLegacy] = false; assertTrue("nothing is to be reshaped", same(app.icons.plain(photo(), "SQUIRCLE", whole = true), app.icons.plain(photo(), "SQUIRCLE")))
    }

    @Test @Config(sdk = [36], shadows = [PicturedShortcuts::class]) fun shortcutsAreLikeThat() {
        install("t.phone" to "Phone"); app.prefs[P.iconShape] = "SQUIRCLE"
        shadowOf(app.getSystemService(LauncherApps::class.java)).run { setHasShortcutHostPermission(true); for (id in listOf("kim", "new")) addDynamicShortcut(ShortcutInfo.Builder(app.createPackageContext("t.phone", 0), id).setShortLabel(id).setIntent(Intent(Intent.ACTION_VIEW)).build()) }
        PicturedShortcuts.pictures["kim"] = photo(.8f); PicturedShortcuts.pictures["new"] = plus(.8f)
        fun edge(id: String): Int = app.icons.of(Launchable.Shortcut("t.phone", id, -1L, id))!!.let { b -> save(b, "shortcut-$id"); b.getPixel(b.width / 2, b.height / 10) }
        assertTrue(Integer.toHexString(edge("kim")), near(edge("kim"), sky)); assertTrue(Integer.toHexString(edge("new")), near(edge("new"), green))
        for (style in listOf("GLYPH", "LIQUID", "GLASS", "GLASS_COLOR")) { app.prefs[P.iconStyle] = style; app.icons.refresh(); for (id in listOf("kim", "new")) app.icons.of(Launchable.Shortcut("t.phone", id, -1L, id))!!.let { save(it, "shortcut-$id-$style") } }
    }
}
