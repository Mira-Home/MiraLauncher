package app.miralauncher.alive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import app.miralauncher.backup.Scene
import app.miralauncher.backup.Wallpapers
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * One of Mira's own wallpapers, moving. The picture is painted once, without what moves by itself. For each moment, it is laid on a net whose knots
 * sway, and the rest is drawn on top. So a frame is little work, and all of it follows from the time alone.
 */
class Scenery(private val name: String, private val w: Int, private val h: Int) {
    private val u = Scene.unit(w.toFloat(), h.toFloat())
    /** How far things sway, all in all: less where there is little height for it. */
    private val reach = u * minOf(1f, h / (u * 2))
    /** By how much the picture is larger than the screen on each side. Were it held at the edges instead, all that comes near them would get a corner. */
    private val more = ceil(reach * (ROOM[name] ?: 0f)).toInt()
    private val base = createBitmap(w + 2 * more, h + 2 * more).also { Scene(it, moving = true).paint(name) }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** For the picture itself, of which nothing may be seen through. */
    private val whole = Paint(Paint.FILTER_BITMAP_FLAG)
    private val add = PorterDuffXfermode(PorterDuff.Mode.SCREEN)

    /** Draws the moment [t], in seconds since it began. */
    fun draw(c: Canvas, t: Float) {
        if (more > 0) net(c, t) else c.drawBitmap(base, 0f, 0f, null)
        when (name) {
            Wallpapers.MIRA -> { stars(c, t); star(c, t) }; Wallpapers.AURORA -> { water(c, t); stars(c, t) }; Wallpapers.FOREST -> { mist(c, t); flies(c, t) }
            Wallpapers.BLOSSOM -> petals(c, t); Wallpapers.NEON -> { stars(c, t); grid(c, t) }
        }
    }

    // ---- The net ----

    /** A small picture needs fewer knots for them to be equally close. */
    private val across = if (w < SMALL) ACROSS / 3 else ACROSS; private val down = if (w < SMALL) DOWN / 3 else DOWN

    /** Where the knots are, line by line. They lie so close that nothing seems to have corners. */
    internal val points = FloatArray((across + 1) * (down + 1) * 2); private var tied = Float.NaN
    private fun net(c: Canvas, t: Float) {
        // It may be drawn more than once, for the glass that lies on it.
        if (t != tied) { tied = t; var i = 0
            for (y in 0..down) for (x in 0..across) { val fx = x / across.toFloat(); val fy = y / down.toFloat(); sway(fx, fy, t); points[i++] = fx * base.width - more + dx * reach; points[i++] = fy * base.height - more + dy * reach } }
        c.drawBitmapMesh(base, across, down, points, 0, null, 0, whole)
    }
    private var dx = 0f; private var dy = 0f
    /** How far the point [x], [y] of the picture is from its place, in widths of a phone. At the edges, that is less than [ROOM], or there would be nothing behind it. */
    private fun sway(x: Float, y: Float, t: Float) {
        when (name) {
            Wallpapers.GLASS -> { dx = .03f * sin(y * 5f + t * .31f); dy = .055f * sin(x * 3.4f + t * .23f + y * 2f) + .02f * sin(x * 7f - t * .37f) }
            // The light hangs in the sky, down to the mountains.
            Wallpapers.AURORA -> { val sky = 1 - rise(.5f, .66f, y); if (sky == 0f) { dx = 0f; dy = 0f; return }
                dx = sky * (.045f * sin(x * 5f + t * .34f + y * 1.5f) + .02f * sin(x * 11f - t * .52f)); dy = sky * .025f * sin(x * 4f - t * .27f) }
            // The further from the beach, the larger.
            else -> { val on = 1 - rise(.62f, .8f, y); if (on == 0f) { dx = 0f; dy = 0f; return }
                dx = on * (.02f * sin(y * 14f + t * .8f) + .009f * sin(x * 13f + y * 21f - t * 1.25f)); dy = on * (.017f * sin(x * 9f - t * .7f) + .009f * sin(x * 17f + y * 8f + t * 1.1f)) }
        }
    }

    /** The lake below the mountains, up to the trees in front. Its waves are so small that they need lines of their own. */
    private val lake by lazy { val from = (base.height * LAKE).toInt(); Bitmap.createBitmap(base, 0, from, base.width, (base.height * (SHORE - LAKE)).toInt()) }
    private val lines by lazy { FloatArray((lake.height / FINE + 1) * 4) }
    private fun water(c: Canvas, t: Float) {
        val n = lines.size / 4 - 1; val from = (base.height * LAKE).toInt()
        for (i in 0..n) { val y = from + lake.height * i / n.toFloat(); val f = y / base.height; val on = rise(LAKE, .84f, f) * (1 - rise(.85f, SHORE, f)); val x = on * .008f * reach * sin(f * 260f + t * 1.6f) - more
            lines[4 * i] = x; lines[4 * i + 2] = x + base.width; lines[4 * i + 1] = y - more; lines[4 * i + 3] = y - more }
        c.drawBitmapMesh(lake, 1, n, lines, 0, null, 0, whole)
    }

    // ---- What moves by itself ----

    private class Spark(val x: Float, val y: Float, val size: Float, val at: Float, val pace: Float)
    private fun some(seed: Int, n: Int) = Random(seed).let { r -> List((n * w / u).toInt()) { Spark(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.28f, .6f + .8f * r.nextFloat()) } }

    private val lights by lazy { some(12, if (name == Wallpapers.AURORA) 130 else 70) }
    /** Stars that twinkle, each in its own time. */
    private fun stars(c: Canvas, t: Float) {
        val down = when (name) { Wallpapers.MIRA -> .8f; Wallpapers.AURORA -> .62f; else -> .4f }; p.shader = null; p.xfermode = null; p.style = Paint.Style.FILL
        for (s in lights) { val on = (.5f + .5f * sin(s.at + t * s.pace * 1.3f)).pow(2) * (1 - rise(down * .7f, down, s.y * down)); if (on < .03f) continue
            p.color = Color.argb((235 * on).toInt(), 255, 255, 255); c.drawCircle(s.x * w, s.y * down * h, u * (.0014f + .0028f * s.size.pow(4)), p) }
    }

    private val mira by lazy { val r = u * .5f; createBitmap((2 * r).toInt(), (2 * r).toInt()).also { b -> Scene(b).star(r, r, u) } }
    /** The star that Mira is named after fades and comes back. In the sky that takes eleven months. */
    private fun star(c: Canvas, t: Float) {
        val on = (.5f + .5f * cos(t * 2 * PI.toFloat() / FADES)).pow(1.6f); val (x, y) = Scene.mira(w.toFloat(), h.toFloat()); val r = u * .5f * (.62f + .38f * on)
        p.shader = null; p.xfermode = add; p.color = Color.argb((255 * (.13f + .87f * on)).toInt(), 255, 255, 255); c.drawBitmap(mira, null, RectF(x - r, y - r, x + r, y + r), p); p.xfermode = null
    }

    /** A soft spot of light. */
    private val glow by lazy { createBitmap(64, 64).also { b -> Canvas(b).drawPaint(Paint().apply { shader = RadialGradient(32f, 32f, 32f, intArrayOf(-1, 0x66FFFFFF, 0x00FFFFFF), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP) }) } }
    private fun spot(c: Canvas, x: Float, y: Float, rx: Float, ry: Float, color: Int, on: Float) {
        p.shader = null; p.colorFilter = tints.getOrPut(color) { android.graphics.PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }; p.alpha = (255 * on.coerceIn(0f, 1f)).toInt()
        c.drawBitmap(glow, null, RectF(x - rx, y - ry, x + rx, y + ry), p); p.colorFilter = null
    }
    private val tints = HashMap<Int, android.graphics.ColorFilter>()

    private val insects by lazy { some(5, 26) }
    private fun flies(c: Canvas, t: Float) {
        for (s in insects) { val x = s.x + .05f * sin(s.at + t * .21f * s.pace) + .02f * sin(s.at * 3 + t * .7f); val y = .62f + .33f * s.y + .018f * sin(s.at * 2 + t * .33f * s.pace)
            val on = (.5f + .5f * sin(s.at * 5 + t * .9f * s.pace)).pow(3); if (on < .03f) continue
            val r = u * (.016f + .014f * s.size); spot(c, x * w, y * h, r, r, 0xFFFFF0A0.toInt(), on * .75f); spot(c, x * w, y * h, r * .3f, r * .3f, 0xFFFFFFE8.toInt(), on) }
    }
    private val clouds by lazy { some(7, 7) }
    private fun mist(c: Canvas, t: Float) { for (s in clouds) { val x = (s.x + t * .006f * s.pace) % 1f * 1.9f - .45f; spot(c, x * w, (.5f + .34f * s.y) * h, u * (.4f + .25f * s.size), u * (.05f + .05f * s.size), 0xFFC4E2D2.toInt(), .34f) } }

    private val leaves by lazy { some(19, 30) }
    private val petal = Path().apply { moveTo(0f, 1f); cubicTo(-1f, .4f, -.8f, -1f, -.15f, -1f); lineTo(0f, -.8f); lineTo(.15f, -1f); cubicTo(.8f, -1f, 1f, .4f, 0f, 1f); close() }
    /** They fall at their own pace, turn, and let the air carry them to and fro. */
    private fun petals(c: Canvas, t: Float) {
        p.shader = null; p.style = Paint.Style.FILL
        for (s in leaves) { val y = (s.y + t * .035f * s.pace) % 1f * 1.12f - .06f; val x = s.x + .07f * sin(s.at + t * .45f * s.pace) - .05f * y; val r = (.012f + .016f * s.size) * u
            c.save(); c.translate(x * w, y * h); c.rotate(57.3f * s.at + t * 24 * (s.pace - 1)); c.scale(r, r * (.25f + .65f * kotlin.math.abs(sin(s.at + t * .8f * s.pace))))
            p.color = if (s.at > 3.14f) 0xE6F9B9CF.toInt() else 0xE6FFE3EC.toInt(); c.drawPath(petal, p); c.restore() }
    }

    /** The lines on the ground come nearer. */
    private fun grid(c: Canvas, t: Float) {
        val y = Scene.HORIZON; val on = t * .45f % 1f; p.shader = null; p.style = Paint.Style.STROKE
        for ((wide, strong) in GRID) for (i in 0..13) { val k = ((i + on) / 13f).pow(2.3f); if (k > 1.02f) continue
            p.color = Color.argb((255 * strong * (.35f + .65f * k.pow(.4f)) * minOf(1f, i + on)).toInt(), 0x2D, 0xE2, 0xF0); p.strokeWidth = wide * u * (.5f + .8f * k); c.drawLine(0f, (y + (1 - y) * k) * h, w.toFloat(), (y + (1 - y) * k) * h, p) }
        p.style = Paint.Style.FILL
    }

    companion object {
        /** Those that have something to move, in the order of the themes. */
        val ALL = listOf(Wallpapers.GLASS, Wallpapers.MIRA, Wallpapers.AURORA, Wallpapers.FOREST, Wallpapers.BLOSSOM, Wallpapers.LAGOON, Wallpapers.NEON)
        internal const val ACROSS = 60; internal const val DOWN = 100
        /** Less wide than this, in points, is small. */
        private const val SMALL = 400
        /** For those that sway: how far at most, in widths of a phone. */
        private val ROOM = mapOf(Wallpapers.GLASS to .076f, Wallpapers.AURORA to .066f, Wallpapers.LAGOON to .03f)
        /** Where the lake of the aurora begins and ends, and how many points of the screen are between two of its lines. */
        private const val LAKE = .8f; private const val SHORE = .88f; private const val FINE = 3
        /** Seconds until Mira's star is back. */
        private const val FADES = 14f
        private val GRID = listOf(.012f to .12f, .0032f to .85f)
        /** From 0 at [from] to 1 at [to], without a corner. */
        private fun rise(from: Float, to: Float, x: Float) = ((x - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
}
