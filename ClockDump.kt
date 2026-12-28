package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.miralauncher.icons.Moving
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDateTime

/** Takes the clock of this phone apart, so that its layers can be tried out elsewhere. */
@RunWith(AndroidJUnit4::class)
class ClockDump {
    @Test fun layers() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext; val dir = File(c.filesDir, "pictures").apply { mkdirs() }
        val clocks = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }.mapNotNull { a -> Moving.ofApp(c, a)?.takeIf { it.ticks } }
        fun save(d: Drawable?, name: String) { d ?: return; val b = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 432, 432); d.draw(Canvas(b)); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        File(dir, "clocks.txt").writeText(clocks.joinToString("\n") { it.name } + "\ndensity ${c.resources.displayMetrics.densityDpi} size ${App.of(c).icons.size}")
        for ((n, m) in clocks.withIndex()) for ((time, at) in listOf("six" to LocalDateTime.of(2026, 1, 1, 6, 0), "ten" to LocalDateTime.of(2026, 1, 1, 10, 8))) for (s in listOf(-1, 0, 8, 15, 22, 30, 38, 45, 55)) {
            val d = (if (s < 0) m.calm(true).draw(at, true) else m.draw(at.withSecond(s), true)) as? AdaptiveIconDrawable ?: continue; val name = "clock$n-$time-$s"
            save(d.background, "$name-back"); save(d.foreground, "$name-front"); if (android.os.Build.VERSION.SDK_INT >= 33) save(d.monochrome, "$name-mono")
        }
    }
}
