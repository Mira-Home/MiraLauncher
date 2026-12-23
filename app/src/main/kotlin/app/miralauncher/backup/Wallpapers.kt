package app.miralauncher.backup

import android.content.ContentResolver
import android.graphics.*
import android.net.Uri
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.IOException

/** The wallpapers of Mira's own themes, painted in any size, and pictures that the user gives to theirs. */
object Wallpapers {
    const val GLASS = "GLASS"; const val INK = "INK"; const val CHALK = "CHALK"

    fun paint(name: String, w: Int, h: Int): Bitmap = createBitmap(w, h).also { b ->
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG); val wf = w.toFloat(); val hf = h.toFloat(); val u = maxOf(wf, hf / 2)
        fun base(vararg colors: Int) { p.shader = LinearGradient(0f, 0f, wf * .4f, hf, colors, null, Shader.TileMode.CLAMP); c.drawPaint(p) }
        fun glow(x: Float, y: Float, r: Float, color: Int) {
            p.shader = RadialGradient(x * wf, y * hf, r * u, intArrayOf(color, ColorUtils.setAlphaComponent(color, Color.alpha(color) / 3), color and 0xFFFFFF), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawPaint(p)
        }
        fun hill(y: Float, rise: Float, color: Int) {
            p.shader = null; p.color = color
            c.drawPath(Path().apply { moveTo(0f, y * hf); cubicTo(wf * .3f, (y - rise) * hf, wf * .65f, (y + rise) * hf, wf, (y - rise * .5f) * hf); lineTo(wf, hf); lineTo(0f, hf); close() }, p)
        }
        when (name) {
            GLASS -> {
                base(0xFF1B2450.toInt(), 0xFF4A3478.toInt(), 0xFFB8607E.toInt())
                glow(.1f, .2f, .9f, 0xB02E8BC0.toInt()); glow(1f, .42f, .85f, 0xA0E07A5F.toInt()); glow(.2f, .78f, .9f, 0x906C4AB6.toInt()); glow(.85f, .95f, .7f, 0xA0F2B880.toInt())
            }
            INK -> { base(0xFF14161C.toInt(), 0xFF0B0C0F.toInt()); hill(.72f, .1f, 0xFF101218.toInt()); hill(.84f, .07f, 0xFF15181F.toInt()); glow(.76f, .2f, .5f, 0x30E9E6DF); glow(.76f, .2f, .05f, 0xE0E9E6DF.toInt()) }
            else -> { base(0xFFF7F5F0.toInt(), 0xFFE9E4DA.toInt()); glow(.24f, .22f, .5f, 0xB0FFFFFF.toInt()); hill(.68f, .1f, 0xFFE3DDD1.toInt()); hill(.8f, .07f, 0xFFD9D2C4.toInt()); hill(.91f, .05f, 0xFFCFC7B7.toInt()) }
        }
    }

    /** A picture from the user, no larger than a wallpaper needs to be. */
    fun read(from: ContentResolver, uri: Uri, tall: Int): ByteArray {
        val b = try {
            // This one also turns photos the right way up.
            if (android.os.Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(from, uri)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; if (i.size.height > tall) d.setTargetSampleSize(i.size.height / tall) }
            else {
                fun <T> open(f: (java.io.InputStream) -> T): T = (from.openInputStream(uri) ?: throw IOException()).use(f)
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; open { BitmapFactory.decodeStream(it, null, o) }
                o.inSampleSize = maxOf(1, o.outHeight / tall); o.inJustDecodeBounds = false; open { BitmapFactory.decodeStream(it, null, o) } ?: throw IOException()
            }
        } catch (e: SecurityException) { throw IOException(e) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    }
}
