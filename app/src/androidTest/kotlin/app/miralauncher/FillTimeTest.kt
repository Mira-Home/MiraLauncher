package app.miralauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.miralauncher.icons.ContentFill
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** How long it takes to continue an icon, at the sizes that icons have on phones with coarse to very fine screens. The numbers are kept with the pictures of each run. */
@RunWith(AndroidJUnit4::class)
class FillTimeTest {
    /** Busy up to its edge, which is what takes longest: grain everywhere and a line across. With [border], one of its own as well. */
    private fun icon(n: Int, border: Boolean) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
        val r = java.util.Random(7); val px = IntArray(n * n) { i -> val y = i / n; val k = r.nextInt(50); if (y > n * .7f) Color.rgb(20 + k, 30 + k, 60 + k) else Color.rgb(180 + k, 90 + k, 20 + k) }
        b.setPixels(px, 0, n, 0, 0, n, n); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2050C0.toInt(); strokeWidth = n * .12f }
        c.drawLine(n / 2f, n / 2f, n.toFloat(), n * .1f, p)
        if (border) { p.style = Paint.Style.STROKE; p.strokeWidth = n * .05f; p.color = Color.WHITE; c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), p) }
    }

    @Test fun times() {
        val out = StringBuilder("Android ${android.os.Build.VERSION.SDK_INT}, ${android.os.Build.SUPPORTED_ABIS.first()}, ${Runtime.getRuntime().availableProcessors()} cores\n")
        // As much plain arithmetic as takes about a second on a fast computer, to compare one device with another.
        var x = 1f; val t0 = SystemClock.elapsedRealtimeNanos(); for (i in 0 until 200_000_000) x = x * .999f + i % 7; out.append("yardstick ${(SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000} ms ($x)\n".replace(Regex(" \\(.*\\)"), ""))
        for (n in listOf(108, 144, 216, 252, 288)) for (border in listOf(false, true)) {
            val b = icon(n, border); val px = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }; val e = n * .06f
            val hole = ContentFill.Hole(n, RectF(e, e, n - e, n - e), FloatArray(n * n) { i -> val d = 4; val u = (i % n - n / 2f) / (n / 2 - e); val v = (i / n - n / 2f) / (n / 2 - e); var s = 1f; var w = 1f; repeat(d) { s *= u; w *= v }; if (s + w < 1) 1f else 0f })
            val all = List(6) { val t = SystemClock.elapsedRealtimeNanos(); val r = ContentFill.fill(px, hole, ContentFill.Options()) { c -> c.drawBitmap(b, 0f, 0f, null) }; assertTrue(r.size == n * n); (SystemClock.elapsedRealtimeNanos() - t) / 1_000_000 }
            // The very first time is before Android has compiled anything, as on a new installation.
            out.append("$n px${if (border) " with a border" else ""}: first ${all.first()} ms, then ${all.drop(1).sorted()[2]} ms\n")
        }
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "pictures").apply { mkdirs() }; File(dir, "fill-times.txt").writeText(out.toString()); android.util.Log.i("FillTime", out.toString())
    }
}
