package app.miralauncher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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

    /** A bell with nothing around it, which has an outline of its own. */
    private fun bell(c: Context) = icon(c) { p -> bell(p) }
    private fun Canvas.bell(p: Paint) {
        p.color = 0xFFC98A12.toInt(); drawCircle(96f, 160f, 18f, p); drawCircle(96f, 24f, 14f, p)
        p.color = 0xFFF6B52E.toInt(); drawPath(Path().apply { moveTo(96f, 22f); cubicTo(146f, 22f, 150f, 66f, 152f, 98f); cubicTo(153f, 122f, 164f, 132f, 178f, 148f); lineTo(14f, 148f); cubicTo(28f, 132f, 39f, 122f, 40f, 98f); cubicTo(42f, 66f, 46f, 22f, 96f, 22f); close() }, p)
        p.color = 0xFFFFD983.toInt(); drawPath(Path().apply { moveTo(84f, 40f); cubicTo(62f, 48f, 60f, 74f, 58f, 104f); lineTo(70f, 104f); cubicTo(71f, 78f, 72f, 56f, 84f, 40f); close() }, p)
    }

    /** A sheet of paper, a little taller than it is wide. */
    private fun note(c: Context) = icon(c) { p -> note(p) }
    private fun Canvas.note(p: Paint) {
        p.color = 0xFF2F80C8.toInt(); drawRoundRect(30f, 10f, 162f, 182f, 16f, 16f, p); p.color = 0xFFF4F8FC.toInt(); drawRoundRect(42f, 38f, 150f, 170f, 6f, 6f, p)
        p.color = 0xFF9DB6CC.toInt(); for (y in listOf(64f, 92f, 120f)) drawRoundRect(56f, y, if (y > 100) 108f else 136f, y + 10, 5f, 5f, p)
    }

    /** Icons as apps had them before Android 8, each with an outline of its own. Some apps brought a [round] one as well. */
    fun older(c: Context, i: Int, round: Boolean): Drawable {
        val usual = when (i) { 0 -> bell(c); 1 -> scene(c); 2 -> note(c); else -> block(c) }
        if (!round) return usual
        return icon(c) { p ->
            val disc = Path().apply { addCircle(96f, 96f, 92f, Path.Direction.CW) }
            when (i) {
                0, 2 -> { p.color = if (i == 0) 0xFF3B4A9C.toInt() else 0xFFFFC94D.toInt(); drawPath(disc, p); scale(.6f, .6f, 96f, 96f); if (i == 0) bell(p) else note(p) }
                else -> { drawPath(disc, p); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); drawBitmap((usual as BitmapDrawable).bitmap, 0f, 0f, p) }
            }
        }
    }

    /** Stands in for a pack with frames: light and round, with a border. */
    fun pack(c: Context): IconPack = object : IconPack(c.packageName, c.resources) {
        override val hasMask get() = true
        override var scale = .6f
        override fun back(seed: Int): Drawable = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFE9E4DA.toInt()); setStroke(6, 0xFFB9AE98.toInt()); setSize(N, N) }
    }
}
