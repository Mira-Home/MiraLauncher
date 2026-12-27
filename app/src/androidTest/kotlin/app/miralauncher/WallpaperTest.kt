package app.miralauncher

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.miralauncher.backup.Wallpapers
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** Mira's own wallpapers, painted by each version of Android itself: the simulated ones on a computer all share one newer way of drawing. */
@RunWith(AndroidJUnit4::class)
class WallpaperTest {
    @Test fun everyVersionPaintsThem() {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "pictures").apply { mkdirs() }
        for (name in Wallpapers.names) {
            val b = Wallpapers.paint(name, 360, 800); File(dir, "wallpaper-${name.lowercase()}.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            assertTrue("$name covers the screen", listOf(0 to 0, 359 to 0, 180 to 400, 0 to 799, 359 to 799).all { (x, y) -> Color.alpha(b.getPixel(x, y)) == 255 })
        }
        // The folds of light in this one are painted in a way that versions differ in.
        val glass = Wallpapers.paint(Wallpapers.GLASS, 360, 800)
        for ((at, color) in listOf((180 to 60) to 0x293E70, (180 to 200) to 0x4D6C9B, (60 to 330) to 0x495E98, (300 to 330) to 0x8D5A76, (60 to 560) to 0x8F5B9D, (300 to 500) to 0x9A5FA7, (180 to 760) to 0xD08D8B)) {
            val seen = glass.getPixel(at.first, at.second); assertTrue("$at is %06X and should be %06X".format(seen and 0xFFFFFF, color), listOf(16, 8, 0).all { abs((seen shr it and 255) - (color shr it and 255)) <= 10 })
        }
    }
}
