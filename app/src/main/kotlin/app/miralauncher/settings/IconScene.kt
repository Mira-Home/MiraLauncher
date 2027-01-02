package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import app.miralauncher.App
import app.miralauncher.icons.Studio
import app.miralauncher.ui.dp

/** Some of the user's apps on their wallpaper, or what an icon is made of, one layer above the other. */
@SuppressLint("ViewConstructor")
internal class IconScene(c: Context, private val bits: Bits) : View(c) {
    private val app = App.of(c)
    var icons = arrayOfNulls<Bitmap>(0); var names = emptyList<String>()
    /** From the back to the front, with the shape below all of them. */
    var parts: Map<Studio.Part, Bitmap> = emptyMap(); var shape = Path(); var size = 1f
    var layers = false; set(v) { field = v; invalidate() }
    /** The one that is being worked on: 0 is the shape, and then those of [parts]. */
    var chosen = -1; set(v) { field = v; invalidate() }
    private var wall: Bitmap? = null; private var hazy: Bitmap? = null; private var haze = -1f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val at = RectF(); private val frame = Path()
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), 0xA0000000.toInt()) }

    /** How many rows there is room for. */
    val rows get() = ((height - dp(FOOT) - dp(8)) / dp(ROW)).coerceIn(1, 2)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); hang() }
    /** The wallpaper, as far as Mira knows it. */
    fun hang() {
        if (width == 0 || height == 0) return; val p = Paper.now; val b = p?.picture; hazy = null
        wall = createBitmap(width, height).also { o -> val c = Canvas(o)
            if (b != null) { val s = maxOf(width / b.width.toFloat(), height / b.height.toFloat()); paint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(s, s); postTranslate((width - b.width * s) / 2, (height - b.height * s) / 2) }) } }
            else { val k = p?.colours?.takeIf { it.isNotEmpty() } ?: intArrayOf(0xFF1A1A40.toInt(), 0xFF3A2360.toInt()); paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), if (k.size > 1) k else intArrayOf(k[0], k[0]), null, Shader.TileMode.CLAMP) }
            c.drawPaint(paint); paint.shader = null }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val r = dp(24).toFloat(); frame.rewind(); frame.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, Path.Direction.CW); c.save(); c.clipPath(frame)
        wall?.let { c.drawBitmap(it, 0f, 0f, null) }; if (layers) { c.drawColor(0x66101018); stack(c) } else apps(c, height - dp(FOOT), rows, dp(56)); c.restore()
    }

    private fun apps(c: Canvas, room: Int, rows: Int, large: Int, named: Boolean = true, across: Int = 4, width: Int = this.width) {
        val w = (width - 2 * dp(12)) / across.toFloat(); val h = if (named) dp(ROW) else room; val top = (room - rows * h) / 2f; words.textSize = resources.displayMetrics.scaledDensity * 12
        for (i in 0 until minOf(rows * across, icons.size)) {
            val k = if (layoutDirection == LAYOUT_DIRECTION_RTL) across - 1 - i % across else i % across; val x = dp(12) + w * (k + .5f); val y = top + h * (i / across) + (if (named) dp(6) else (room - large) / 2); at.set(x - large / 2, y, x + large / 2, y + large)
            icons[i]?.let { b -> glass(c, b); c.drawBitmap(b, null, at, paint) }
            if (named) names.getOrNull(i)?.let { c.drawText(TextUtils.ellipsize(it, words, w - dp(6), TextUtils.TruncateAt.END).toString(), x, at.bottom + dp(4) - words.ascent(), words) }
        }
    }

    /** What is behind an icon of glass is out of focus and larger there, as on the home screen. */
    private fun glass(c: Canvas, b: Bitmap) {
        if (Build.VERSION.SDK_INT < 33 || Paper.now?.picture == null) return; val g = app.icons.pane(b) ?: return; val from = wall ?: return; val s = at.width() / b.width
        val far = g.pane.blur; if (hazy == null || haze != far) { haze = far; val k = 1 + 5 * far; hazy = from.scale((width / k).toInt().coerceAtLeast(2), (height / k).toInt().coerceAtLeast(2)).let { if (far < .05f) it else it.scale((it.width / 1.6f).toInt().coerceAtLeast(2), (it.height / 1.6f).toInt().coerceAtLeast(2)) } }
        val soft = hazy!!; c.save(); c.clipPath(Path().also { g.shape.transform(Matrix().apply { setScale(s, s); postTranslate(at.left, at.top) }, it) }); val more = 1 + .22f * g.pane.bend
        c.scale(more, more, at.centerX(), at.centerY()); c.drawBitmap(soft, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint); c.restore()
    }

    /** Without room for a row of icons above the names of the layers, those begin at the top, and fewer icons lie beside them. */
    private val low get() = height < dp(FOOT + 64 + 6 * 37)
    /** Where the names of the layers begin, and how far each is from the next. */
    val above get() = dp(if (low) 12 else 72)
    val step get() = ((height - dp(FOOT) - above) / 6).coerceAtMost(dp(37))
    /** What nothing is chosen for. It is only hinted at, rather than hiding what is below it. */
    var empty = emptySet<Studio.Part>()

    /** All layers lie flat, and the one that is worked on has a line around it. */
    private fun stack(c: Canvas) {
        val beside = low && columned; val top = dp(if (beside) 52 else 64)
        if (beside) { val part = width * .56f; c.save(); if (layoutDirection == LAYOUT_DIRECTION_RTL) c.translate(width - part, 0f); apps(c, top, 1, dp(36), named = false, across = 3, width = part.toInt()); c.restore() } else apps(c, top, 1, dp(40), named = false, across = 5)
        val room = height - dp(FOOT) - top; val wide = minOf(width * (if (columned) .5f else .7f), room * .72f); val high = wide * .58f; val apart = ((room - high) / 5.2f).coerceAtMost(high * .5f); val end = layoutDirection == LAYOUT_DIRECTION_RTL
        val x = if (!columned) width / 2f else if (end) width - dp(14) - wide / 2 else dp(14) + wide / 2; val low = height - dp(FOOT) - high / 2 - dp(2)
        for (i in 0..5) {
            val y = low - i * apart; val w = if (i == 0) size else parts[Studio.Part.entries[i - 1]]?.width?.toFloat() ?: continue
            val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, w, 0f, w), 0, floatArrayOf(x, y - high / 2, x + wide / 2, y, x, y + high / 2, x - wide / 2, y), 0, 4) }
            c.save(); c.concat(m)
            if (i == 0) { paint.style = Paint.Style.STROKE; paint.strokeWidth = w / 45; paint.color = Color.WHITE; c.drawPath(shape, paint); paint.style = Paint.Style.FILL; paint.color = 0x30FFFFFF; c.drawPath(shape, paint); paint.color = Color.BLACK }
            else if (Studio.Part.entries[i - 1] in empty) { paint.color = 0x24FFFFFF; val s = w / size; c.scale(s, s); c.drawPath(shape, paint); c.scale(1 / s, 1 / s); paint.color = Color.BLACK }
            else c.drawBitmap(parts.getValue(Studio.Part.entries[i - 1]), 0f, 0f, paint)
            if (i == chosen) { val s = w / size; c.scale(s, s); paint.style = Paint.Style.STROKE; paint.strokeWidth = size / 30; paint.color = bits.accent; c.drawPath(shape, paint); paint.style = Paint.Style.FILL; paint.color = Color.BLACK }
            c.restore()
        }
    }
    /** Whether there is room for the names of the layers beside them. */
    val columned get() = height >= dp(FOOT + 12 + 6 * 24)

    companion object { const val FOOT = 68; private const val ROW = 94 }
}
