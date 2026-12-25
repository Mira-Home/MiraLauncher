package app.miralauncher.backup

import android.content.ContentResolver
import android.graphics.*
import android.net.Uri
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream

/** The wallpapers of Mira's own themes, painted in any size, and pictures that the user gives to theirs. */
object Wallpapers {
    const val GLASS = "GLASS"; const val INK = "INK"; const val CHALK = "CHALK"; const val MIRA = "MIRA"; const val AURORA = "AURORA"; const val DUNE = "DUNE"; const val FOREST = "FOREST"
    const val BLOSSOM = "BLOSSOM"; const val LAGOON = "LAGOON"; const val NEON = "NEON"; const val BLUEPRINT = "BLUEPRINT"; const val RETRO = "RETRO"

    fun paint(name: String, w: Int, h: Int): Bitmap = createBitmap(w, h).also { Scene(it).paint(name) }

    /** A picture from the user, no larger than a wallpaper needs to be. */
    fun read(from: ContentResolver, uri: Uri, tall: Int): ByteArray {
        val b = app.miralauncher.icons.Pictures.read(from, uri) { _, h -> h / tall }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    }
}
