package app.miralauncher.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import app.miralauncher.App
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.Box
import app.miralauncher.model.P
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Photos that the user has made wallpapers of, for the next time. Each is kept whole, with the part of it that they chose in the name of its file: what
 * moves along with the pages needs more than that. They are on this phone only, and in no backup, being large.
 */
object Mine {
    class Photo(val file: File) {
        /** What is seen of it, in points of the picture. */
        val seen: RectF? = file.name.removeSuffix(KIND).split('_').drop(1).mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 4 }?.let { (l, t, r, b) -> RectF(l, t, r, b) }
        override fun equals(other: Any?) = other is Photo && other.file == file
        override fun hashCode() = file.hashCode()
    }
    private const val KIND = ".jpg"; private const val GONE = ".gone"
    private fun folder(c: Context) = File(c.noBackupFilesDir, "photos").apply { mkdirs() }

    /** The newest first. */
    fun all(c: Context): List<Photo> = folder(c).listFiles()?.filter { it.name.endsWith(KIND) }.orEmpty().sortedByDescending { it.name }.map(::Photo)
    /** Not for the main thread. */
    fun add(c: Context, b: Bitmap, seen: RectF): Photo {
        val to = folder(c); val at = generateSequence(System.currentTimeMillis()) { it + 1 }.first { n -> to.listFiles().orEmpty().none { it.name.startsWith("$n") } }
        val f = File(to, listOf(at, seen.left.roundToInt(), seen.top.roundToInt(), seen.right.roundToInt(), seen.bottom.roundToInt()).joinToString("_") + KIND); val new = File(f.path + ".new")
        new.writeBytes(Wallpapers.file(b, Bitmap.CompressFormat.JPEG, 94)); if (!new.renameTo(f)) throw IOException(f.name); return Photo(f)
    }
    /** It can come [back] until the next [tidy]. */
    fun drop(p: Photo) { p.file.renameTo(File(p.file.path + GONE)) }
    fun back(p: Photo) { File(p.file.path + GONE).renameTo(p.file) }
    fun tidy(c: Context) { folder(c).listFiles()?.filter { !it.name.endsWith(KIND) }?.forEach { it.delete() } }

    /** By way of an open file, which stays readable when the user removes the photo meanwhile. */
    private fun read(f: File, o: android.graphics.BitmapFactory.Options? = null) = f.inputStream().buffered().use { android.graphics.BitmapFactory.decodeStream(it, null, o) }

    /** To look at, [w] by [h]. Not for the main thread. */
    fun small(p: Photo, w: Int, h: Int): Bitmap {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; read(p.file, o)
        val s = p.seen ?: RectF(0f, 0f, o.outWidth.toFloat(), o.outHeight.toFloat()); var n = 1; while (s.width() / (n * 2) >= w) n *= 2
        val b = read(p.file, android.graphics.BitmapFactory.Options().apply { inSampleSize = n }) ?: throw IOException(p.file.name)
        val k = b.width / o.outWidth.toFloat(); val part = RectF(s.left * k, s.top * k, s.right * k, s.bottom * k); val scale = maxOf(w / part.width(), h / part.height())
        return androidx.core.graphics.createBitmap(w, h).also { to -> android.graphics.Canvas(to).run { translate(w / 2f - part.centerX() * scale, h / 2f - part.centerY() * scale); scale(scale, scale); drawBitmap(b, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) } }
    }
    fun trial(p: Photo) = Paper.Trial(read(p.file) ?: throw IOException(p.file.name), true, p.seen, key = PickWallpaper.PHOTO + p.file.name)

    /** Makes the chosen part of [t] the wallpaper, as seen on the page where the home screen begins. Not for the main thread. */
    fun hang(c: Context, t: Paper.Trial, where: Int): Boolean {
        val (w, h) = Wallpapers.upright(c); val b = t.picture; val shape = h / w.toFloat()
        val seen = t.seen ?: minOf(b.width.toFloat(), b.height / shape).let { x -> RectF((b.width - x) / 2, (b.height - x * shape) / 2, (b.width + x) / 2, (b.height + x * shape) / 2) }
        val app = App.of(c); val p = app.prefs; val pages = maxOf(p[P.pageCount], (app.store.inBox(Box.DESKTOP).maxOfOrNull { it.screen } ?: 0) + 1); val rtl = c.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val at = if (pages < 2 || p[P.wallpaperScroll] == "OFF") null else (p[P.defaultPage] / (pages - 1f)).coerceIn(0f, 1f).let { if ((p[P.wallpaperScroll] == "REVERSE") != rtl) 1 - it else it }
        return hang(c, t, seen, at, shape, h, where)
    }
    /** [at]: how far the wallpaper has moved where [seen] was looked at, if it moves. */
    fun hang(c: Context, t: Paper.Trial, seen: RectF, at: Float?, shape: Float, tall: Int, where: Int): Boolean {
        val home = android.app.WallpaperManager.FLAG_SYSTEM; val lock = android.app.WallpaperManager.FLAG_LOCK; val b = t.picture
        return try { if (!t.loose) Paper.hang(c, b, where) else {
            // Only the home screen moves its wallpaper along with the pages.
            val still = Wallpapers.part(b.width, b.height, seen, null, shape); val moving = Wallpapers.part(b.width, b.height, seen, at, shape)
            if (where and home == 0 || still == moving) Paper.hang(c, Wallpapers.cut(b, still, tall), where)
            else (where and lock == 0 || Paper.hang(c, Wallpapers.cut(b, still, tall), lock)) and Paper.hang(c, Wallpapers.cut(b, moving, tall), home)
        } } catch (_: RuntimeException) { false } catch (_: OutOfMemoryError) { false }
    }
}
