package app.miralauncher.backup

import android.content.ContentResolver
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import androidx.core.graphics.createBitmap
import app.miralauncher.icons.Pictures
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/** The wallpapers of Mira's own themes, painted in any size, and pictures that the user gives to theirs. */
object Wallpapers {
    const val GLASS = "GLASS"; const val INK = "INK"; const val CHALK = "CHALK"; const val MIRA = "MIRA"; const val AURORA = "AURORA"; const val DUNE = "DUNE"; const val FOREST = "FOREST"
    const val BLOSSOM = "BLOSSOM"; const val LAGOON = "LAGOON"; const val NEON = "NEON"; const val BLUEPRINT = "BLUEPRINT"; const val RETRO = "RETRO"; const val RIDGE = "RIDGE"

    val names = setOf(GLASS, INK, CHALK, MIRA, AURORA, DUNE, FOREST, BLOSSOM, LAGOON, NEON, BLUEPRINT, RETRO, RIDGE)

    fun paint(name: String, w: Int, h: Int): Bitmap = createBitmap(w, h).also { Scene(it).paint(name) }

    /** In the size of this phone's screen, held upright. */
    fun forScreen(c: Context, name: String): Bitmap = upright(c).let { (w, h) -> paint(name, w, h) }
    fun upright(c: Context): Pair<Int, Int> = c.resources.displayMetrics.run { minOf(widthPixels, heightPixels) to maxOf(widthPixels, heightPixels) }

    /** A picture from the user, no larger than a wallpaper needs to be. */
    fun read(from: ContentResolver, uri: Uri, tall: Int): ByteArray {
        return file(Pictures.read(from, uri) { w, h -> drawable(w, h, h / tall) }, Bitmap.CompressFormat.JPEG, 92)
    }

    /** A photo to choose a part of, still sharp on a screen of [w] by [h] when it is made somewhat larger. */
    fun photo(from: ContentResolver, uri: Uri, w: Int, h: Int): Bitmap = Pictures.read(from, uri) { pw, ph -> skip(pw, ph, w, h) }
    /** The same for a picture that is here already. */
    fun photo(picture: ByteArray, w: Int, h: Int): Bitmap = Pictures.older({ picture.inputStream() }) { pw, ph -> skip(pw, ph, w, h, exact = false) }

    /** Large enough for a screen of [w] by [h], whatever a theme brings. Null if it is no picture. */
    fun fit(picture: ByteArray, w: Int, h: Int): Bitmap? = try { photo(picture, w, h) } catch (_: IOException) { null } catch (_: OutOfMemoryError) { null }

    /** The middle of it, filling a small screen. */
    fun small(picture: ByteArray, w: Int, h: Int): Bitmap = photo(picture, w, h).let { b ->
        val s = maxOf(w / b.width.toFloat(), h / b.height.toFloat()); val x = b.width * s; val y = b.height * s
        createBitmap(w, h).also { Canvas(it).drawBitmap(b, null, RectF((w - x) / 2, (h - y) / 2, (w + x) / 2, (h + y) / 2), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    /** How many points to pass over for each that is read. Android draws no more than 100 MB. [exact]: before Android 9, only powers of two count. */
    internal fun skip(pw: Int, ph: Int, w: Int, h: Int, exact: Boolean = Build.VERSION.SDK_INT >= 28): Int {
        val n = minOf(pw * 2 / (w * 3), ph * 2 / (h * 3)).coerceAtLeast(1)
        return drawable(pw, ph, n, exact)
    }
    private fun drawable(pw: Int, ph: Int, least: Int, exact: Boolean = Build.VERSION.SDK_INT >= 28): Int {
        var n = least.coerceAtLeast(1); if (!exact) n = n.takeHighestOneBit(); while ((pw / n).toLong() * (ph / n) > MOST) n += if (exact) 1 else n
        return n
    }
    private const val MOST = 24_000_000L

    /**
     * Which part of a photo of [w] by [h] becomes the wallpaper so that [seen] is what shows of it. A wallpaper that moves along with the
     * pages needs more at its sides: [at] tells how far it has moved where it is looked at, from 0 to 1, or is null for one that stays.
     * [shape]: how many times as long as wide the screen is. Sideways, only the middle of its height is seen.
     */
    fun part(w: Int, h: Int, seen: RectF, at: Float?, shape: Float): Rect {
        var up = seen.height() / 2
        if (seen.width() > seen.height()) up = minOf(seen.centerY(), h - seen.centerY(), seen.width() * shape / 2).coerceAtLeast(up)
        var left = seen.left; var right = seen.right
        // One that is taller than what is seen now fits the width of the screen, so nothing at its sides would ever be seen.
        if (at != null && up == seen.height() / 2) {
            val more = minOf(seen.width(), if (at > 0) seen.left / at else Float.MAX_VALUE, if (at < 1) (w - seen.right) / (1 - at) else Float.MAX_VALUE).coerceAtLeast(0f)
            left -= more * at; right += more * (1 - at)
        }
        return Rect(left.roundToInt().coerceIn(0, w - 1), (seen.centerY() - up).roundToInt().coerceIn(0, h - 1), right.roundToInt().coerceIn(1, w), (seen.centerY() + up).roundToInt().coerceIn(1, h))
    }

    /** That part as a file, no higher than [tall]. */
    fun cut(b: Bitmap, part: Rect, tall: Int): ByteArray {
        val s = minOf(1f, tall / part.height().toFloat())
        val out = createBitmap((part.width() * s).roundToInt().coerceAtLeast(1), (part.height() * s).roundToInt().coerceAtLeast(1))
        Canvas(out).drawBitmap(b, part, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        return file(out, Bitmap.CompressFormat.JPEG, 95)
    }

    fun file(b: Bitmap, kind: Bitmap.CompressFormat, quality: Int): ByteArray = ByteArrayOutputStream().also { b.compress(kind, quality, it) }.toByteArray()
}
