package app.miralauncher.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.graphics.ColorUtils
import java.io.File
import kotlin.concurrent.thread

/**
 * What previews have behind them. Since Android 13 an app may only read the wallpaper with access to all files, which Mira does not ask
 * for. But it can keep a copy of one it has set itself, and ask for the main colours of any other.
 */
object Paper {
    private const val HOME = WallpaperManager.FLAG_SYSTEM
    private const val PLAIN = 0xFF3A4668.toInt()

    /** The wallpaper with this number: its picture, if Mira has that, and its colours from top to bottom. */
    class Look(val id: Int, val picture: Bitmap?, val colours: IntArray)
    @Volatile var now: Look? = null; private set
    private val waiting = ArrayList<() -> Unit>(); private var busy = false

    private fun folder(c: Context) = File(c.noBackupFilesDir, "wallpaper").apply { mkdirs() }

    /** Keeps the picture that has just become wallpaper number [id], in place of the one before. Not for the main thread. */
    fun keep(c: Context, id: Int, picture: ByteArray) {
        val to = folder(c); to.listFiles()?.forEach { it.delete() }
        // Zero: Android did not take it.
        if (id > 0) try { File(to, "new").let { it.writeBytes(picture); it.renameTo(File(to, "$id")) } } catch (_: java.io.IOException) { }
    }

    /** Finds out about the wallpaper, unless it is known, and then runs [then] on the main thread. */
    fun look(context: Context, then: () -> Unit) {
        waiting += then; if (busy) return; busy = true
        val c = context.applicationContext; val main = Handler(Looper.getMainLooper())
        thread(name = "wallpaper") {
            val found = try { read(c) } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            main.post { busy = false; if (found != null) now = found; waiting.toList().also { waiting.clear() }.forEach { it() } }
        }
    }

    private fun read(c: Context): Look {
        val m = WallpaperManager.getInstance(c); val id = if (m.wallpaperInfo != null) -1 else m.getWallpaperId(HOME)
        val f = File(folder(c), "$id").takeIf { id > 0 && it.exists() }
        now?.let { if (it.id == id && id > 0 && (it.picture != null) == (f != null)) return it }
        val picture = f?.let {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(it.path, o)
            val need = c.resources.displayMetrics.widthPixels; var n = 1; while (minOf(o.outWidth, o.outHeight) / (n * 2) >= need) n *= 2
            BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = n })
        }
        val (a, b) = if (Build.VERSION.SDK_INT < 27) PLAIN to PLAIN else m.getWallpaperColors(HOME)?.let { w -> w.primaryColor.toArgb().let { it to (w.secondaryColor?.toArgb() ?: it) } } ?: (PLAIN to PLAIN)
        // Only a hint of a second colour, so that icons in front stay easy to compare.
        return Look(id, picture, intArrayOf(a, ColorUtils.blendARGB(a, b, .45f)))
    }

    /**
     * Fills [w] by [h] pixels. [screen]: the size of the whole screen in the same measure, or null for one that is as wide as this.
     * [at]: which part of its height is shown, from 0 at the top to 1 at the bottom.
     */
    fun paint(w: Int, h: Int, screen: Pair<Int, Int>?, at: Float): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); val l = now; val b = l?.picture
        if (b == null) { val c = l?.colours ?: intArrayOf(PLAIN, PLAIN); p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), c, null, Shader.TileMode.CLAMP); return p }
        val sw = screen?.first ?: w; val sh = (screen?.second ?: 0).coerceAtLeast(h)
        // As Android hangs it: large enough for the screen, and in the middle.
        val s = maxOf(sw / b.width.toFloat(), sh / b.height.toFloat())
        p.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(s, s); postTranslate((w - b.width * s) / 2, -(b.height * s - sh) / 2 - (sh - h) * at) }) }
        return p
    }
}
