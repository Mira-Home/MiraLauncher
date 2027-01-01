package app.miralauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SeekBarPreference
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.P
import app.miralauncher.settings.Page
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.ref.WeakReference
import java.util.Random
import java.util.concurrent.TimeUnit

/**
 * Someone plays with the settings: each slider is dragged from one end to the other, and looks are changed in quick succession. What that sets off must
 * not pile up in memory while it goes on, and has to be gone once it is over.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-560dpi", shadows = [MemoryTest.Busy::class])
class MemoryTest {
    /** Every app has an older icon, a picture of its own on which there is a lot to see. Those take the most work. */
    @org.robolectric.annotation.Implements(android.content.pm.LauncherActivityInfo::class) class Busy {
        @org.robolectric.annotation.RealObject lateinit var real: android.content.pm.LauncherActivityInfo
        @org.robolectric.annotation.Implementation fun getIcon(density: Int): Drawable {
            val dice = Random(real.componentName.hashCode().toLong()); val p = Paint(Paint.ANTI_ALIAS_FLAG); val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            fun color() = dice.nextInt() or (255 shl 24)
            c.drawColor(color()); repeat(60) { p.color = color(); c.drawCircle(dice.nextInt(192).toFloat(), dice.nextInt(192).toFloat(), 4f + dice.nextInt(20), p) }
            return BitmapDrawable(RuntimeEnvironment.getApplication().resources, b)
        }
    }

    private fun collect() = repeat(3) { Runtime.getRuntime().gc(); Thread.sleep(40) }
    /** What is in use, in MB. */
    private fun used(): Int { collect(); return Runtime.getRuntime().run { (totalMemory() - freeMemory() shr 20).toInt() } }
    /** Pictures keep their points outside of the memory that [used] sees, so they are counted. */
    private fun pictures(): Int {
        collect(); val beans = Class.forName("java.lang.management.ManagementFactory").getMethod("getPlatformMBeanServer").invoke(null)!!; val name = Class.forName("javax.management.ObjectName")
        val said = Class.forName("javax.management.MBeanServer").getMethod("invoke", name, String::class.java, Array<Any>::class.java, Array<String>::class.java)
            .invoke(beans, name.getConstructor(String::class.java).newInstance("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram", arrayOf<Any?>(null), arrayOf("[Ljava.lang.String;")) as String
        return said.lines().filter { it.trim().split(Regex("\\s+")).getOrNull(3) == "android.graphics.Bitmap" }.sumOf { it.trim().split(Regex("\\s+"))[1].toInt() }
    }
    private fun moment() = shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS)
    /** Until nothing is being drawn any more. */
    private fun rest() { var last = -1; var same = 0; val end = System.currentTimeMillis() + 60_000; while (same < 4 && System.currentTimeMillis() < end) { settle(); Thread.sleep(150); val n = Thread.getAllStackTraces().count { (t, s) -> t.name in setOf("icons", "examples", "fill") && s.none { it.methodName == "getTask" } }; same = if (n == 0 && last == 0) same + 1 else 0; last = n } }

    private fun PreferenceGroup.all(): List<Preference> = (0 until preferenceCount).map(::getPreference).flatMap { if (it is PreferenceGroup) it.all() else listOf(it) }
    private fun SettingsScreen.sliders() = supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().flatMap { it.preferenceScreen?.all().orEmpty() }.filterIsInstance<SeekBarPreference>().filter { it.isVisible && it.isEnabled }

    private fun phone(apps: Int) {
        TestPhone.install(*(1..apps).map { "t.a$it" to "App $it" }.toTypedArray())
        app.prefs[P.iconFrames] = "CONTINUE"; app.prefs[P.iconShape] = "TEARDROP"
    }

    @Test fun slidersLeaveNothingBehind() {
        phone(40); val gone = ArrayList<Pair<String, WeakReference<Activity>>>(); val most = ArrayList<Pair<Int, String>>(); var moved = 0
        for (page in Page.TITLES.keys) ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s ->
            var n = 0; s.onActivity { moment(); gone += page to WeakReference(it); n = it.sliders().size }
            if (n > 0) {
                val before = used(); for (i in 0 until n) { for (k in 0..STEPS) s.onActivity { a -> a.sliders().getOrNull(i)?.run { value = min + (max - min) * k / STEPS }; moment(); app.apps.all.forEach(app.icons::of) }; moved++ }
                most += used() - before to page
            }
        }
        val worst = most.sortedByDescending { it.first }.take(5); println("Sliders: $moved, MB while they were dragged: $worst")
        assertTrue("sliders were found: $moved", moved > 30); assertTrue("MB that piled up: $worst", worst.first().first < PILE)
        rest(); collect(); val left = gone.filter { it.second.get() != null }.map { it.first }; assertTrue("closed, but still in memory: $left", left.size < 2) // Android itself may hold on to the last one.
    }

    @Test fun looksLeaveNothingBehind() {
        phone(12)
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            l.openDrawer(); settle(); val looks = listOf(P.iconShape to listOf("CIRCLE", "SQUARE", "FLOWER", "TEARDROP"), P.iconStyle to listOf("GLASS", "GLYPH", "LIQUID", "STUDIO", "NORMAL"), P.iconFrames to listOf("FILL", "MATCH", "CONTINUE"))
            fun round() { for ((p, all) in looks) for (x in all) { app.prefs[p] = x; moment(); app.apps.all.forEach(app.icons::of) } }
            // The first time, things are made that stay for good.
            round(); rest(); val before = used(); val seen = pictures(); round(); val during = used(); rest(); val after = used(); val now = pictures()
            println("Looks: $before, $during and then $after MB, $seen and then $now pictures")
            assertTrue("MB that piled up: $before, $during", during - before < PILE); assertTrue("MB that stayed: $before, $after", after - before < 10); assertTrue("pictures that stayed: $seen, $now", now - seen < app.apps.all.size / 2)
        } }
    }

    private companion object {
        /** So many times each slider moves. */
        const val STEPS = 8
        /** So many MB may wait at a time. */
        const val PILE = 60
    }
}
