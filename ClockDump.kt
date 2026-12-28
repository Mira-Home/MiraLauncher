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
        val all = StringBuilder()
        fun tell(d: Drawable?, name: String, depth: Int = 0) {
            all.append("  ".repeat(depth) + name + " " + (d?.javaClass?.simpleName ?: "none"))
            if (d is android.graphics.drawable.RotateDrawable) all.append(" from ${d.fromDegrees} to ${d.toDegrees} pivot ${d.pivotX} ${d.pivotY}")
            if (d != null) all.append(" level ${d.level} size ${d.intrinsicWidth}x${d.intrinsicHeight}"); all.append("\n")
            if (d is android.graphics.drawable.LayerDrawable) for (i in 0 until d.numberOfLayers) { tell(d.getDrawable(i), "$name.$i id ${d.getId(i).let { id -> if (id > 0) runCatching { now!!.getResourceEntryName(id) }.getOrDefault("?") else "-" }}", depth + 1); if (depth == 0) save(d.getDrawable(i), name + "-$i") }
            else if (d is android.graphics.drawable.DrawableWrapper) tell(d.drawable, "in", depth + 1)
        }
        for (m in clocks) { val pkg = m.name.substringAfter('|').substringBefore('/'); val a = c.packageManager.getApplicationInfo(pkg, android.content.pm.PackageManager.GET_META_DATA); val r = c.packageManager.getResourcesForApplication(a); now = r
            all.append(m.name + " " + c.packageManager.getPackageInfo(pkg, 0).versionName + "\n"); for (k in a.metaData.keySet()) all.append("  $k = ${@Suppress("DEPRECATION") a.metaData.get(k)}\n")
            val d = r.getDrawable(a.metaData.getInt("com.android.launcher3.LEVEL_PER_TICK_ICON_ROUND"), null) as AdaptiveIconDrawable; tell(d.background, "back"); tell(d.foreground, "front"); if (android.os.Build.VERSION.SDK_INT >= 33) tell(d.monochrome, "mono") }
        File(dir, "layers.txt").writeText(all.toString())
    }
    private var now: android.content.res.Resources? = null
}
