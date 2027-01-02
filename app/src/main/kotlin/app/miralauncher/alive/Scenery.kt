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
            Wallpapers.INK -> lamp(c, t); Wallpapers.CHALK -> { sky(c, t); sea(c, t) }; Wallpapers.DUNE -> wind(c, t); Wallpapers.BLUEPRINT -> pen(c, t); Wallpapers.RETRO -> bands(c, t); Wallpapers.RIDGE -> haze(c, t)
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

    // ---- Ink, Chalk, Dune, Blueprint, Retro and Ridge ----

    /** As [Scene] paints it, but around the middle of nothing, to be put anywhere. */
    private fun shine(r: Float) = RadialGradient(0f, 0f, r, intArrayOf(0xFFE9E6DF.toInt(), 0x55E9E6DF, 0x00E9E6DF), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    private val wideShine by lazy { shine(.5f * maxOf(w, h / 2)) }; private val smallShine by lazy { shine(.05f * maxOf(w, h / 2)) }
    /** The light glides through the dark, slowly enough to be overlooked. */
    private fun lamp(c: Canvas, t: Float) {
        val x = (.76f - .3f * (1 - cos(t * .11f))) * w; val y = (.2f + .07f * sin(t * .17f)) * h; val m = maxOf(w, h / 2); p.style = Paint.Style.FILL; p.xfermode = null
        c.save(); c.translate(x, y); p.color = -1; p.alpha = (0x30 * (1 + .25f * sin(t * .4f))).toInt(); p.shader = wideShine; c.drawCircle(0f, 0f, .5f * m, p); p.alpha = 0xE0; p.shader = smallShine; c.drawCircle(0f, 0f, .05f * m, p); c.restore(); p.shader = null; p.alpha = 255
    }

    private val fair by lazy { some(23, 9) }
    /** Clouds so thin that they are little more than a change of the light. */
    private fun sky(c: Canvas, t: Float) { for (s in fair) { val x = (s.x + t * .008f * s.pace) % 1f * 1.9f - .45f; val y = .06f + .42f * s.y; val r = .22f + .2f * s.size
        spot(c, x * w, y * h + u * .03f, u * r, u * r * .24f, 0xFFB9C9CF.toInt(), .3f); spot(c, x * w, y * h, u * r * .9f, u * r * .22f, -1, .85f) } }
    private val glints by lazy { some(3, 60) }
    private val edge by lazy { Scene.shore(w.toFloat(), h.toFloat()).let { f -> FloatArray(81) { f(it / 80f) } } }; private val foam = Path()
    /** Light on the water, and waves that run up the beach and back. */
    private fun sea(c: Canvas, t: Float) {
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        for (s in glints) { val y = .67f + .23f * s.y.pow(.8f); val l = .03f + .16f * s.size * (y - .5f) * 2; val x = s.x + .03f * sin(s.at + t * .3f * s.pace); val on = .5f + .5f * sin(s.at * 3 + t * .8f * s.pace)
            p.color = Color.argb((255 * (.05f + .42f * on)).toInt(), 255, 255, 255); p.strokeWidth = u * (.0025f + .004f * (y - .64f)); c.drawLine((x - l) * w, y * h, (x + l) * w, y * h, p) }
        // One wave comes while the last one goes.
        for (k in 0..1) { val f = (t / 7f + k * .5f) % 1f; val out = .05f * (1 - f).pow(2); foam.rewind()
            for (i in edge.indices) { val y = (edge[i] - .006f - out - .003f * sin(i * .33f + t * .5f + k * 3)) * h; if (i == 0) foam.moveTo(0f, y) else foam.lineTo(i * w / 80f, y) }
            p.color = Color.argb((190 * rise(0f, .35f, f) * (1 - rise(.75f, 1f, f))).toInt(), 255, 255, 255); p.strokeWidth = u * (.008f + .012f * f); c.drawPath(foam, p) }
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }

    private val sand by lazy { some(31, 90) }
    /** It blows off the tops of the dunes, and along the nearest ones as a veil. */
    private fun wind(c: Canvas, t: Float) {
        for (s in clouds) { val x = (s.x + t * .016f * s.pace) % 1f * 1.9f - .45f; spot(c, x * w, (.55f + .4f * s.y) * h, u * (.38f + .25f * s.size), u * (.035f + .035f * s.size), 0xFFFFC890.toInt(), .26f) }
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        for (s in sand) { val n = (s.at * 7).toInt() % 4; val near = .5f + n * .22f; val f = (s.y + t * .09f * s.pace) % 1f; val x = s.x * 1.1f - .1f + .3f * f; val gust = .55f + .45f * sin(t * .35f + s.x * 4)
            val y = Scene.dune(n, x, w.toFloat(), h.toFloat()) * h - u * near * (.004f + .06f * s.size * f + .006f * sin(s.at + t * 1.4f)); val on = rise(0f, .2f, f) * (1 - rise(.45f, 1f, f)) * gust
            p.color = Color.argb((210 * on).toInt(), 0xFF, 0xE2, 0xB8); p.strokeWidth = u * .0026f * near * 1.4f; val l = u * near * (.012f + .03f * s.size); c.drawLine(x * w - l, y + l * .12f, x * w, y, p) }
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }

    private class Stroke(val line: Scene.Companion.Line, val parts: List<android.graphics.PathMeasure>, val long: Float)
    private val plan by lazy { Scene.plan(w.toFloat(), h.toFloat()).map { l -> val m = android.graphics.PathMeasure(l.path, false); val all = ArrayList<android.graphics.PathMeasure>()
        // The marks are many short lines, which appear together.
        if (l.path.let { m.nextContour() }) Stroke(l, emptyList(), 0f) else { all += android.graphics.PathMeasure(l.path, false); Stroke(l, all, all[0].length) } } }
    private val part = Path(); private val tip = FloatArray(2)
    /** The star is drawn, stands there for a while, and fades for the next one. */
    private fun pen(c: Canvas, t: Float) {
        // It begins as the finished drawing that people know.
        val at = (t + ROUND - 9) % ROUND; val fade = 1 - rise(ROUND - 3, ROUND, at); val x = at / DRAWN * plan.size; p.shader = null; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        for ((i, s) in plan.withIndex()) { val f = rise(0f, 1f, x - i); if (f <= 0) continue; val l = s.line; val on = l.on * fade
            if (l.fill > 0) { p.style = Paint.Style.FILL; p.color = Color.argb((255 * l.fill * fade * f).toInt(), 255, 255, 255); c.drawPath(l.path, p) }
            p.style = Paint.Style.STROKE; p.strokeWidth = l.wide * u; p.color = Color.argb((255 * on * if (s.parts.isEmpty()) f else 1f).toInt(), 255, 255, 255)
            if (f >= 1 || s.parts.isEmpty()) { c.drawPath(l.path, p); continue }
            part.rewind(); s.parts[0].getSegment(0f, s.long * f, part, true); c.drawPath(part, p)
            s.parts[0].getPosTan(s.long * f, tip, null); p.style = Paint.Style.FILL; spot(c, tip[0], tip[1], u * .035f, u * .035f, -1, .8f) }
        // A light runs along one line after the other while there is nothing left to draw.
        p.style = Paint.Style.FILL; val lines = plan.filter { it.parts.isNotEmpty() }
        if (at > DRAWN && lines.isNotEmpty()) { val n = (at - DRAWN) / 2.5f; val s = lines[n.toInt() % lines.size]; val f = n % 1; s.parts[0].getPosTan(s.long * f, tip, null); spot(c, tip[0], tip[1], u * .045f, u * .045f, -1, .85f * sin(f * 3.1416f) * fade) }
        p.strokeCap = Paint.Cap.BUTT; p.alpha = 255
    }

    /** A piece of paper that is laid over the picture again and again. */
    private val paper by lazy { val a = (u * .5f).toInt().coerceAtLeast(1); val b = createBitmap(a, a); Scene.grain(Canvas(b), a.toFloat(), a.toFloat(), (1500 * .25f * u / h * 1f).toInt(), u); Paint().apply { shader = android.graphics.BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) } }
    /** They grow wider and narrower, one after the other, as if something ran along below them. */
    private fun bands(c: Canvas, t: Float) {
        p.xfermode = null; Scene.bands(c, w.toFloat(), h.toFloat(), p) { .26f * sin(t * .5f - it * .9f) * rise(0f, 6f, t) }
        p.style = Paint.Style.FILL; p.color = 0xFFE4683F.toInt(); val (x, y) = .17f * w + .012f * u * sin(t * .23f) to .1f * h + .02f * u * sin(t * .31f); c.drawCircle(x, y, u * (.1f + .004f * sin(t * .5f)), p); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paper)
    }

    private val slopes by lazy { Scene.slopes(w.toFloat(), h.toFloat()) }; private val banks by lazy { some(41, 5).let { a -> List(3) { k -> a.map { s -> Spark((s.x + k * .37f) % 1f, s.y, s.size, s.at, s.pace * (.7f + .35f * k)) } } } }
    /** It hangs between the ranges, and the nearer one always hides what is behind it. */
    private fun haze(c: Canvas, t: Float) {
        for (k in 0..2) { val d = Scene.RIDGES[k + 1]
            for (s in banks[k]) { val x = (s.x + t * .02f * s.pace) % 1f * 1.9f - .45f; spot(c, x * w, (d.y - .012f + .03f * s.y) * h, u * (.42f + .3f * s.size), u * (.05f + .035f * s.size), HAZE[k], .42f + .1f * sin(s.at + t * .6f)) }
            p.xfermode = null; for (i in k + 1..3) if (i == k + 1) Scene.ridge(c, i, w.toFloat(), h.toFloat(), p, slopes[i]) }
    }

    companion object {
        /** Seconds until the star on Blueprint is drawn, and until it begins anew. */
        private const val DRAWN = 12f; private const val ROUND = 36f
        private val HAZE = intArrayOf(0xFFFFC7A6.toInt(), 0xFFE0A0B4.toInt(), 0xFF9C78A6.toInt())
        /** Mira's own, in the order of the themes. All of them have something to move. */
        val ALL = listOf(Wallpapers.GLASS, Wallpapers.INK, Wallpapers.CHALK, Wallpapers.MIRA, Wallpapers.AURORA, Wallpapers.DUNE, Wallpapers.RIDGE, Wallpapers.FOREST, Wallpapers.BLOSSOM, Wallpapers.LAGOON, Wallpapers.NEON, Wallpapers.BLUEPRINT, Wallpapers.RETRO)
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
