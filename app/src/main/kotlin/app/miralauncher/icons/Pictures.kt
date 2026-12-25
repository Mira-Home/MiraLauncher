package app.miralauncher.icons

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.IOException
import java.io.InputStream

/** Pictures that the user picks in another app. They can be photos too large to read as they are. */
object Pictures {
    /** The picture the right way up. [skip] tells from its width and height how many of its points to pass over for each that is read. */
    fun read(from: ContentResolver, uri: Uri, skip: (Int, Int) -> Int): Bitmap = try {
        if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(from, uri)) { d, i, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSampleSize(maxOf(1, skip(i.size.width, i.size.height)))
        } else older({ from.openInputStream(uri) }, skip)
    } catch (e: SecurityException) { throw IOException(e) }

    /** Before Android 9. Cameras lay every photo on its side and note how to turn it, which has to be done by hand there. */
    internal fun older(open: () -> InputStream?, skip: (Int, Int) -> Int): Bitmap {
        fun <T> with(f: (InputStream) -> T): T = (open() ?: throw IOException("nothing there")).use(f)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; with { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw IOException("not a picture")
        o.inSampleSize = maxOf(1, skip(o.outWidth, o.outHeight)); o.inJustDecodeBounds = false
        val b = with { BitmapFactory.decodeStream(it, null, o) } ?: throw IOException("not a picture")
        // Only some kinds of files can say so, and with others Android answers with an exception.
        val turn = when (try { with { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) } } catch (_: IOException) { 0 }) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> return b
        }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { setRotate(turn) }, true)
    }
}
