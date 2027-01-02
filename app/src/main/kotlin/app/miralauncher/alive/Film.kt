package app.miralauncher.alive

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import app.miralauncher.backup.Wallpapers
import app.miralauncher.settings.Alive
import java.io.File
import java.io.IOException

/**
 * What Mira's own live wallpaper shows: one of the painted ones, moving, or a video, GIF or WebP that the user chose. Mira keeps a copy of that, as it is
 * played whenever the home screen is there to be seen, and the app it came from may be gone by then. It is not in backups, being large.
 */
object Film {
    /** [painted] by Mira, or the [file] of the user. */
    data class What(val painted: String?, val file: File?)

    private fun folder(c: Context) = File(c.noBackupFilesDir, "alive").apply { mkdirs() }
    private fun word(c: Context) = File(folder(c), "now")

    /** What is shown, or would be if Mira's live wallpaper were on. */
    fun now(c: Context): What {
        val s = try { word(c).takeIf { it.exists() }?.readText().orEmpty() } catch (_: IOException) { "" }
        all(c).firstOrNull { it.name == s }?.let { return What(null, it) }
        return What(s.takeIf { it in Scenery.ALL } ?: Wallpapers.MIRA, null)
    }
    /** Those of the user, the newest first. */
    fun all(c: Context): List<File> = folder(c).listFiles()?.filter { it.name.startsWith(NAME) && !it.name.endsWith(STILL) && !it.name.endsWith(NEW) && !it.name.endsWith(GONE) }.orEmpty().sortedByDescending { it.name }
    /** Takes one of them out of the list. It can come [back] until the next [tidy]. */
    fun drop(f: File) { for (x in listOf(f, still(f))) x.renameTo(File(x.path + GONE)) }
    fun back(f: File) { for (x in listOf(f, still(f))) File(x.path + GONE).renameTo(x) }
    fun tidy(c: Context) { folder(c).listFiles()?.filter { it.name.endsWith(GONE) }?.forEach { it.delete() } }
    /** What it begins with, for a small picture of it, for its colours, and to show while nothing is to move. */
    fun still(f: File) = File(f.path + STILL)
    /** Whether [f] is a video. Otherwise it is a picture that moves. */
    fun runs(f: File) = f.name.contains(VIDEO)

    private fun part(c: Context) = ComponentName(c, MovingPaper::class.java)
    /** Whether Mira's live wallpaper is the present one. */
    fun on(c: Context) = Alive.now(c) == part(c)
    /** Which of the painted ones moves behind the icons now, if any. */
    fun shown(c: Context) = if (on(c)) now(c).painted else null
    /** Android's own screen, where the user turns on Mira's live wallpaper. That is only needed once. */
    fun ask(c: Context) = Alive.set(part(c))

    fun choose(c: Context, w: What) { word(c).writeText(w.painted ?: w.file!!.name); MovingPaper.changed() }

    /** Why a file is no moving wallpaper. */
    class Still : IOException()
    class Large : IOException()

    /** Keeps a copy of what is at [uri], and says where. Not for the main thread. */
    fun take(c: Context, uri: Uri): File {
        val type = c.contentResolver.getType(uri).orEmpty(); val video = type.startsWith("video/"); if (!video && Build.VERSION.SDK_INT < 28) throw Still()
        val to = folder(c); val f = File(to, NAME + System.currentTimeMillis() + (if (video) VIDEO else "")); val new = File(f.path + NEW)
        try {
            val room = to.usableSpace - SPARE; var all = 0L
            (c.contentResolver.openInputStream(uri) ?: throw IOException()).use { from -> new.outputStream().use { o -> val b = ByteArray(1 shl 16); while (true) { val n = from.read(b); if (n < 0) break; all += n; if (all > MOST || all > room) throw Large(); o.write(b, 0, n) } } }
            val (_, tall) = Wallpapers.upright(c); val first = first(new, video, tall) ?: throw Still()
            still(f).writeBytes(Wallpapers.file(first, Bitmap.CompressFormat.JPEG, 92)); if (!new.renameTo(f)) throw IOException()
        } catch (e: Throwable) { new.delete(); still(f).delete(); throw e }
        return f
    }

    private fun first(f: File, video: Boolean, tall: Int): Bitmap? = if (video) MediaMetadataRetriever().let { r ->
        try { r.setDataSource(f.path); if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, tall, tall) else r.getFrameAtTime(0) } catch (_: RuntimeException) { null } finally { r.release() }
    } else if (Build.VERSION.SDK_INT >= 28 && ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) is AnimatedImageDrawable) BitmapFactory.decodeFile(f.path) else null

    private const val NAME = "film"; private const val VIDEO = ".v"; private const val STILL = ".still"; private const val NEW = ".new"; private const val GONE = ".gone"
    /** In bytes. */
    private const val MOST = 300L shl 20; private const val SPARE = 100L shl 20
}
