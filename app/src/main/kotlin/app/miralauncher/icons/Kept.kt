package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.Adler32
import java.util.zip.CRC32

/**
 * Pictures that take long to work out, kept for the next start. Each has a name that says what it was made of, so none can be out of date.
 * The [most] that are used stay. Android deletes them itself when room runs out.
 */
internal class Kept(private val dir: File, private val size: Int, private val most: Int) {
    operator fun get(name: String): Bitmap? {
        val f = File(dir, name); if (!f.exists()) return null
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inMutable = true })?.takeIf { it.width == size && it.height == size } ?: return null
        f.setLastModified(System.currentTimeMillis()); return b
    }

    operator fun set(name: String, b: Bitmap) {
        val png = Icons.png(b)
        synchronized(this) {
            try {
                dir.mkdirs(); val f = File(dir, "$name.new"); f.writeBytes(png); f.renameTo(File(dir, name))
                // What nobody has looked at for the longest goes first.
                dir.listFiles()?.takeIf { it.size > most }?.sortedBy { it.lastModified() }?.take(most / 5)?.forEach { it.delete() }
            } catch (_: IOException) { } // With no room left, it is worked out again next time.
        }
    }

    companion object {
        /** A name for whatever is made of all this. */
        fun name(from: MessageDigest.() -> Unit): String = MessageDigest.getInstance("SHA-256").apply(from).digest().joinToString("") { "%02x".format(it) }
        /** Two sums over all of [b]. They take a fraction of the time that the digest itself would, and that both are the same for two pictures does not happen by chance. */
        fun MessageDigest.add(b: Bitmap?) {
            if (b == null) return update(0)
            val n = b.byteCount; val all = room.get()?.takeIf { it.size >= n } ?: ByteArray(n).also(room::set); b.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(all, 0, n))
            val sums = java.nio.ByteBuffer.allocate(24).putInt(b.width).putInt(b.height); for (sum in listOf(CRC32(), Adler32())) sums.putLong(sum.apply { update(all, 0, n) }.value); update(sums.array())
        }
        private val room = ThreadLocal<ByteArray>()
        fun MessageDigest.add(x: FloatArray) = update(java.nio.ByteBuffer.allocate(4 * x.size).also { it.asFloatBuffer().put(x) }.array())
    }
}
