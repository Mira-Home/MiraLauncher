package app.miralauncher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/** Icons and a frame made to show what the ways of framing icons do. Drawn here, so that they are nobody else's. */
internal object Examples {
    private const val N = 192
    private fun icon(c: Context, f: Canvas.(Paint) -> Unit): Drawable = BitmapDrawable(c.resources, Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888).also { Canvas(it).f(Paint(Paint.ANTI_ALIAS_FLAG)) })

    /** A landscape that fills its square. Its boat is near the edge, so it shows how much of an icon is left. */
    fun scene(c: Context) = icon(c) { p ->
        p.shader = LinearGradient(0f, 0f, 0f, 120f, 0xFF5B4BB5.toInt(), 0xFFFF9E6B.toInt(), Shader.TileMode.CLAMP); drawRect(0f, 0f, 192f, 124f, p); p.shader = null
        p.color = 0xFFFFE9A8.toInt(); drawCircle(128f, 62f, 26f, p)
        p.color = 0xFF3D3478.toInt(); drawPath(Path().apply { moveTo(0f, 124f); lineTo(0f, 84f); lineTo(38f, 46f); lineTo(84f, 124f); close() }, p)
        p.color = 0xFF2A7F9E.toInt(); drawRect(0f, 124f, 192f, 192f, p)
        p.color = Color.WHITE; drawPath(Path().apply { moveTo(46f, 100f); lineTo(46f, 150f); lineTo(16f, 150f); close(); moveTo(52f, 88f); lineTo(52f, 150f); lineTo(88f, 150f); close() }, p)
        p.color = 0xFFB3402E.toInt(); drawPath(Path().apply { moveTo(12f, 156f); lineTo(94f, 156f); lineTo(80f, 174f); lineTo(26f, 174f); close() }, p)
    }

    /** A square with a border of its own, as games have. */
    fun block(c: Context) = icon(c) { p ->
        drawColor(0xFF123B2A.toInt()); p.color = 0xFF39C46E.toInt(); drawRect(14f, 14f, 178f, 178f, p)
        p.color = 0xFF123B2A.toInt(); drawRect(46f, 56f, 78f, 88f, p); drawRect(114f, 56f, 146f, 88f, p); drawRect(46f, 116f, 146f, 142f, p)
    }

    /** Stands in for a pack with frames: light and round, with a border. */
    fun pack(c: Context): IconPack = object : IconPack(c.packageName, c.resources) {
        override val hasMask get() = true
        override var scale = .6f
        override fun back(seed: Int): Drawable = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFE9E4DA.toInt()); setStroke(6, 0xFFB9AE98.toInt()); setSize(N, N) }
    }
}
