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
import app.miralauncher.backup.Wallpapers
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
    /** The app that is looking just now. What another one had not finished when it ended does not count. */
    private var busy: Context? = null; private val later = ArrayList<() -> Unit>()

    private fun folder(c: Context) = File(c.noBackupFilesDir, "wallpaper").apply { mkdirs() }

    /** Keeps the picture that has just become wallpaper number [id], in place of the one before. Not for the main thread. */
    fun keep(c: Context, id: Int, picture: ByteArray) {
        val to = folder(c); to.listFiles()?.forEach { it.delete() }
        // Zero: Android did not take it.
        if (id > 0) try { File(to, "new").let { it.writeBytes(picture); it.renameTo(File(to, "$id")) } } catch (_: java.io.IOException) { }
    }

    /** What is being looked at behind the icons before it becomes the wallpaper. [loose]: a photo, of which a part can be chosen. */
    class Trial(val picture: Bitmap, val loose: Boolean)
    var trying: Trial? = null

    /** Makes this the wallpaper [where]: `FLAG_SYSTEM` is the home screen, `FLAG_LOCK` the lock screen. Not for the main thread. */
    fun hang(c: Context, picture: ByteArray, where: Int = HOME): Boolean = hang(c, picture, where) { picture }
    /** One that Mira has painted loses nothing on the way. The copy need not be as large. */
    fun hang(c: Context, painted: Bitmap, where: Int = HOME): Boolean = hang(c, Wallpapers.file(painted, Bitmap.CompressFormat.PNG, 100), where) { Wallpapers.file(painted, Bitmap.CompressFormat.JPEG, 92) }
    private fun hang(c: Context, picture: ByteArray, where: Int, copy: () -> ByteArray): Boolean = try {
        if (!settable(c)) false else {
            val id = WallpaperManager.getInstance(c).setStream(picture.inputStream(), null, true, where)
            if (id > 0 && where and HOME != 0) keep(c, id, copy())
            id > 0
        }
    } catch (_: java.io.IOException) { false } catch (_: SecurityException) { false }

    /** The picture that is the wallpaper now, if Mira has it. */
    fun copy(c: Context): ByteArray? = try { present(c)?.let { File(folder(c), "$it") }?.takeIf { it.exists() }?.readBytes() } catch (_: java.io.IOException) { null }

    /** Some devices have no wallpaper, and some owners do not let it be changed. Android answers questions about one that is not there with a crash. */
    fun has(c: Context) = WallpaperManager.getInstance(c).isWallpaperSupported
    fun settable(c: Context) = has(c) && WallpaperManager.getInstance(c).isSetWallpaperAllowed

    /** The number of the wallpaper, or null for one that moves or that cannot be told apart. */
    fun present(c: Context): Int? = WallpaperManager.getInstance(c).let { m -> if (!has(c) || m.wallpaperInfo != null) null else m.getWallpaperId(HOME).takeIf { it > 0 } }

    /** Whether there is a wallpaper that is a picture. */
    fun still(c: Context) = has(c) && WallpaperManager.getInstance(c).wallpaperInfo == null

    /** The user says that this is the present wallpaper. Its colours tell whether that can be, and then previews can show it. Not for the main thread. */
    fun adopt(c: Context, picture: ByteArray) {
        if (Build.VERSION.SDK_INT < 27) return; val id = present(c) ?: return
        val there = WallpaperManager.getInstance(c).getWallpaperColors(HOME)?.primaryColor?.toArgb() ?: return
        val small = BitmapFactory.decodeByteArray(picture, 0, picture.size, BitmapFactory.Options().apply { inSampleSize = 8 }) ?: return
        val own = android.app.WallpaperColors.fromBitmap(small).run { listOfNotNull(primaryColor, secondaryColor, tertiaryColor) }.map { it.toArgb() }
        if (own.any { alike(it, there) }) keep(c, id, picture)
    }
    private fun alike(a: Int, b: Int) = listOf(16, 8, 0).all { kotlin.math.abs((a shr it and 255) - (b shr it and 255)) <= 24 }

    /** Finds out about the wallpaper, unless it is known, and then runs [then] on the main thread. */
    fun look(context: Context, then: () -> Unit) {
        // The wallpaper may have changed since that began, so whoever asks now needs another look.
        val c = context.applicationContext; if (busy === c) { later += then; return }; busy = c; later.clear(); val main = Handler(Looper.getMainLooper())
        thread(name = "wallpaper") {
            val found = try { read(c) } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            main.post {
                if (busy !== c) return@post; busy = null; if (found != null) now = found; val more = later.toList(); later.clear()
                if (more.isNotEmpty()) look(c) { more.forEach { it() } }
                then()
            }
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
