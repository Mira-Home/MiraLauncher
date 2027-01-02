package app.miralauncher.backup

import android.graphics.*
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Draws the wallpapers of Mira's own themes, in any size. A place counts from 0 to 1 both ways, a length in widths of a phone. The same one comes out the same each time. */
internal class Scene private constructor(private val b: Bitmap, private val w: Float, private val h: Float, /** Without what [app.miralauncher.alive.Scenery] draws anew each time. */ private val moving: Boolean = false) {
    constructor(b: Bitmap, moving: Boolean = false) : this(b, b.width.toFloat(), b.height.toFloat(), moving)
    private val c = Canvas(b)
    /** The width of a phone, on a screen that is wider too. */
    private val u = unit(w, h)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private fun Long.c() = toInt()
    private fun Int.at(alpha: Float) = ColorUtils.setAlphaComponent(this, (255 * alpha.coerceIn(0f, 1f)).toInt())
    private fun plain(color: Int) { p.shader = null; p.maskFilter = null; p.xfermode = null; p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT; p.color = color }
    private fun line(color: Int, wide: Float) { plain(color); p.style = Paint.Style.STROKE; p.strokeWidth = wide * u; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND }

    /** From top to bottom, or as far as [to]. */
    private fun sky(vararg at: Pair<Float, Long>, from: Float = 0f, to: Float = 1f) {
        plain(-1); p.shader = LinearGradient(0f, from * h, 0f, to * h, at.map { it.second.c() }.toIntArray(), at.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP); c.drawRect(0f, from * h, w, h, p); p.shader = null
    }
    private fun glow(x: Float, y: Float, r: Float, color: Long, add: Boolean = false) {
        plain(-1); val k = color.c(); if (add) p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        p.shader = RadialGradient(x * w, y * h, r * u, intArrayOf(k, ColorUtils.setAlphaComponent(k, Color.alpha(k) * 2 / 5), k and 0xFFFFFF), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x * w, y * h, r * u, p); plain(-1)
    }
    private fun disc(x: Float, y: Float, r: Float, color: Long) { plain(color.c()); c.drawCircle(x * w, y * h, r * u, p) }

    /** A soft line from side to side, around the height [y]. */
    private fun swell(seed: Int, y: Float, rise: Float, turns: Float = 1f): (Float) -> Float {
        val r = Random(seed); val a = FloatArray(3) { r.nextFloat() * 2 * PI.toFloat() }; val wide = w / u
        return { x -> y + rise * u / h * (.6f * sin(a[0] + turns * 4.2f * x * wide) + .3f * sin(a[1] + turns * 8.7f * x * wide) + .1f * sin(a[2] + turns * 17f * x * wide)) }
    }
    /** Mountains worn round by time, one peak beside the other. */
    private fun peaks(seed: Int, y: Float, rise: Float): (Float) -> Float {
        val r = Random(seed); val a = List(7) { Triple(r.nextFloat() * 6.28f, .5f + .6f * r.nextFloat(), (it + 1f).pow(-1.2f)) }; val wide = w / u
        return { x -> y + rise * .5f * u * 2 / h * a.withIndex().sumOf { (i, f) -> (f.third * sin(f.first + 6.28f * (i + 1) * f.second * x * wide)).toDouble() }.toFloat() * .5f }
    }
    /** A rough one, as mountains have. */
    private fun crags(seed: Int, y: Float, rise: Float): (Float) -> Float {
        val r = Random(seed); var a = floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()); var by = .5f
        repeat(6) { val n = FloatArray(a.size * 2 - 1); for (i in n.indices) n[i] = if (i % 2 == 0) a[i / 2] else (a[i / 2] + a[i / 2 + 1]) / 2 + (r.nextFloat() - .5f) * by; a = n; by *= .55f }
        return { x -> val t = x.coerceIn(0f, 1f) * (a.size - 1); val i = t.toInt().coerceAtMost(a.size - 2); y - rise * u / h * (a[i] + (a[i + 1] - a[i]) * (t - i) - .5f) }
    }
    private fun below(top: (Float) -> Float): Path = Path().apply { moveTo(0f, top(0f) * h); val n = 220; for (i in 1..n) lineTo(w * i / n, top(i / n.toFloat()) * h); lineTo(w, h); lineTo(0f, h); close() }
    /** Land below a line, of one colour, or from one at the line to another at the height [end]. */
    private fun land(top: (Float) -> Float, color: Long, deep: Long = color, end: Float = 1f): Path {
        val a = below(top); val high = (0..40).minOf { top(it / 40f) }; plain(-1)
        p.shader = LinearGradient(0f, high * h, 0f, end * h, color.c(), deep.c(), Shader.TileMode.CLAMP); c.drawPath(a, p); p.shader = null; return a
    }
    private inline fun within(a: Path, f: () -> Unit) { c.save(); c.clipPath(a); f(); c.restore() }

    private fun stars(seed: Int, n: Int, down: Float, color: Int = -1) {
        val r = Random(seed); val many = (n * w / u).toInt()
        repeat(many) { val y = r.nextFloat(); val s = r.nextFloat().pow(5); plain(color.at((.18f + .7f * r.nextFloat()) * (1 - y * .7f))); c.drawCircle(r.nextFloat() * w, y * down * h, (.0012f + .0032f * s) * u, p) }
    }

    fun paint(name: String) { when (name) {
        Wallpapers.GLASS -> glass(); Wallpapers.INK -> ink(); Wallpapers.MIRA -> mira(); Wallpapers.AURORA -> aurora(); Wallpapers.DUNE -> dune(); Wallpapers.FOREST -> forest()
        Wallpapers.BLOSSOM -> blossom(); Wallpapers.LAGOON -> lagoon(); Wallpapers.NEON -> neon(); Wallpapers.BLUEPRINT -> blueprint(); Wallpapers.RETRO -> retro(); Wallpapers.RIDGE -> ridge(); else -> chalk()
    } }

    // ---- The first ones ----

    private fun slope(vararg colors: Long) { plain(-1); p.shader = LinearGradient(0f, 0f, w * .4f, h, colors.map { it.c() }.toIntArray(), null, Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null }
    private fun hill(y: Float, rise: Float, color: Long) {
        plain(color.c()); c.drawPath(Path().apply { moveTo(0f, y * h); cubicTo(w * .3f, (y - rise) * h, w * .65f, (y + rise) * h, w, (y - rise * .5f) * h); lineTo(w, h); lineTo(0f, h); close() }, p)
    }
    /** As [glow], but fainter from the middle on, in lengths that go by the larger side. */
    private fun shine(x: Float, y: Float, r: Float, color: Long) {
        val k = color.c(); plain(-1); p.shader = RadialGradient(x * w, y * h, r * maxOf(w, h / 2), intArrayOf(k, ColorUtils.setAlphaComponent(k, Color.alpha(k) / 3), k and 0xFFFFFF), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x * w, y * h, r * maxOf(w, h / 2), p); p.shader = null
    }
    /** A broad fold of light: brightest along its crest, and fading out [deep] below it. The crest is [lean] higher at the right than at the left. */
    private fun fold(y: Float, lean: Float, rise: Float, phase: Float, turns: Float, deep: Float, color: Long) {
        val crest = { x: Float -> y - lean * (x - .5f) + rise * (.7f * sin(phase + turns * x) + .3f * sin(phase * 2.3f + turns * 2.1f * x)) }; val k = color.c(); val n = 160
        // A net of triangles, as the light has to follow the crest. Its upper edge is a little too high, and cut off smoothly.
        // Android 8 and 9 read as many colours as there are numbers in [at], twice what they use, and end the app if there are fewer.
        val at = FloatArray((n + 1) * 8); val tint = IntArray(at.size); val net = ShortArray(n * 18); var o = 0
        for (i in 0..n) { val x = i / n.toFloat(); for ((r, d) in listOf(-.01f, 0f, .35f, 1f).withIndex()) { val v = i * 4 + r; at[v * 2] = x * w; at[v * 2 + 1] = (crest(x) + d * deep) * h; tint[v] = k.at(Color.alpha(k) / 255f * floatArrayOf(1f, 1f, .38f, 0f)[r]) } }
        for (i in 0 until n) for (r in 0..2) { val a = i * 4 + r; for (v in intArrayOf(a, a + 1, a + 4, a + 1, a + 4, a + 5)) net[o++] = v.toShort() }
        val a = below(crest); plain(-1); within(a) { c.drawVertices(Canvas.VertexMode.TRIANGLES, at.size, at, 0, null, 0, tint, 0, net, 0, net.size, p) }
        plain((-1).at(.2f)); p.style = Paint.Style.STROKE; p.strokeWidth = u * .0025f; c.drawPath(Path().apply { moveTo(0f, crest(0f) * h); for (i in 1..n) lineTo(w * i / n, crest(i / n.toFloat()) * h) }, p); p.style = Paint.Style.FILL
    }
    /** Something for glass to bend: lines and changes of colour, but nothing busy. */
    private fun glass() {
        slope(0xFF1B2450, 0xFF4A3478, 0xFFB8607E)
        shine(.1f, .2f, .9f, 0xB02E8BC0); shine(1f, .42f, .85f, 0xA0E07A5F); shine(.2f, .78f, .9f, 0x906C4AB6); shine(.85f, .95f, .7f, 0xA0F2B880)
        fold(.16f, .3f, .05f, .4f, 3.2f, .34f, 0x7A54B4E6); fold(.36f, .42f, .06f, 2.1f, 2.7f, .36f, 0x6E7F7BE8); fold(.55f, .34f, .07f, 3.7f, 3.4f, .34f, 0x78E98AA0)
        fold(.72f, .4f, .05f, 5.2f, 2.9f, .36f, 0x80A468D8); fold(.9f, .3f, .06f, .9f, 3.1f, .36f, 0x90F4B187)
    }
    private fun ink() {
        slope(0xFF14161C, 0xFF0B0C0F); hill(.72f, .1f, 0xFF101218); hill(.84f, .07f, 0xFF15181F); if (!moving) shine(.76f, .2f, .5f, 0x30E9E6DF); if (!moving) shine(.76f, .2f, .05f, 0xE0E9E6DF)
    }

    // ---- Chalk: white cliffs over a quiet sea ----

    private fun cliff(seed: Int, from: Float, high: Float, foot: Float, white: Long, shade: Long, grass: Long) {
        val r = Random(seed); val crest = swell(seed, 0f, .12f * high, 1.5f); val end = foot * h
        /** Steep at its end, then rolling along at much the same height. */
        fun top(x: Float): Float { val t = ((x - from) / .055f).coerceIn(0f, 1f); return (foot - high * (t.pow(.6f) * .74f + .26f * ((x - from) / (1 - from)).coerceIn(0f, 1f)) * u / h + crest(x) * t).coerceAtMost(foot) }
        val a = Path().apply { moveTo(from * w, end); for (i in 0..160) { val x = from + (1.02f - from) * i / 160; lineTo(x * w, top(x) * h) }; lineTo(w * 1.02f, end); close() }
        plain(-1); p.shader = LinearGradient(0f, end - high * u, 0f, end, white.c(), shade.c(), Shader.TileMode.CLAMP); c.drawPath(a, p); p.shader = null
        within(a) {
            // The face has folds, darker on the side away from the light.
            var x = from
            while (x < 1) { val wide = .03f + .07f * r.nextFloat(); val t = top(x) * h; val lean = (r.nextFloat() - .3f) * .05f
                plain(-1); p.shader = LinearGradient(x * w, 0f, (x + wide) * w, 0f, shade.c().at(.55f + .3f * r.nextFloat()), shade.c().at(0f), Shader.TileMode.CLAMP)
                c.drawPath(Path().apply { moveTo(x * w, t); lineTo((x + wide) * w, t); lineTo((x + wide + lean) * w, end); lineTo((x + lean) * w, end); close() }, p); p.shader = null; x += wide * (.8f + .5f * r.nextFloat()) }
            // Flint lies in lines.
            for (i in 1..5) { line(shade.c().at(.35f), .0022f); c.drawPath(Path().apply { var on = false; for (k in 0..80) { val q = from + (1 - from) * k / 80; val y = foot - (foot - top(q)) * (1 - i / 6.2f) + .002f * sin(k * .6f + i); if (r.nextFloat() < .22f) on = false; if (on) lineTo(q * w, y * h) else moveTo(q * w, y * h); on = true } }, p) }
            line(grass.c(), .014f); c.drawPath(Path().apply { val a0 = from + .05f; for (i in 0..160) { val q = a0 + (1.02f - a0) * i / 160; if (i == 0) moveTo(q * w, top(q) * h) else lineTo(q * w, top(q) * h) } }, p)
        }
    }
    private fun chalk() {
        sky(0f to 0xFFF4F1EA, .4f to 0xFFF0EEE8, .66f to 0xFFE6EAEA); glow(.26f, .2f, .75f, 0xC0FFFFFF); disc(.26f, .2f, .085f, 0xFFFFFFFF)
        sky(0f to 0xFFD3DEE0, .35f to 0xFFC2D1D5, 1f to 0xFFAFC2C8, from = .64f)
        cliff(5, .3f, .13f, .648f, 0xFFEDEEEA, 0xFFD6DAD7, 0xFFCDD3BF); cliff(7, .5f, .26f, .667f, 0xFFF6F5F0, 0xFFD9DAD4, 0xFFC5CFB2); cliff(9, .74f, .46f, .705f, 0xFFFDFCF8, 0xFFDEDCD3, 0xFFB9C7A2)
        if (!moving) { val r = Random(3); repeat(46) { val y = .66f + .34f * r.nextFloat().pow(.8f); val x = r.nextFloat(); val l = .03f + .16f * r.nextFloat() * (y - .5f) * 2; line((-1).at(.16f + .3f * r.nextFloat()), .0025f + .004f * (y - .64f)); c.drawLine((x - l) * w, y * h, (x + l) * w, y * h, p) } }
        // The beach is chalk as well.
        val shore = shore(w, h); if (!moving) line(0xB3FFFFFF.c(), .02f); if (!moving) c.drawPath(Path().apply { for (i in 0..120) { val x = i / 120f; val y = (shore(x) - .012f) * h; if (i == 0) moveTo(0f, y) else lineTo(x * w, y) } }, p)
        land(shore, 0xFFE9E5DB, 0xFFDDD7CA)
    }

    // ---- Mira: the star, where it stands in the Whale ----

    private fun mira() {
        sky(0f to 0xFF070B1C, .35f to 0xFF101A3A, .7f to 0xFF1D2A54, 1f to 0xFF2C3768)
        // The Milky Way, and what it is made of.
        c.save(); c.rotate(-32f, w * .5f, h * .5f); val r = Random(8)
        for (i in 0..16) { val x = -.3f + 1.6f * i / 16; glow(x, .7f + .02f * sin(i * 1.7f), .34f + .2f * r.nextFloat(), if (i % 3 == 0) 0x247A6CC8 else 0x1C5E86D8, add = true) }
        repeat((900 * w / u).toInt()) { val x = -.4f + 1.8f * r.nextFloat(); val y = .7f + (r.nextFloat() + r.nextFloat() + r.nextFloat() - 1.5f) * .22f * u * 2 / h; plain((-1).at(.08f + .4f * r.nextFloat())); c.drawCircle(x * w, y * h, .0011f * u * (1 + r.nextFloat()), p) }
        c.restore(); stars(21, 260, 1f)
        // Right ascension in hours, declination in degrees. East is to the left, as it is in the sky.
        val at = mapOf("a" to (3.04f to 4.1f), "l" to (2.99f to 8.9f), "m" to (2.75f to 10.1f), "x" to (2.47f to 8.5f), "g" to (2.72f to 3.2f), "d" to (2.66f to .3f), "o" to (2.32f to -3f), "z" to (1.86f to -10.3f), "t" to (1.73f to -15.9f), "h" to (1.4f to -8.2f), "e" to (1.14f to -10.2f), "b" to (.73f to -18f), "i" to (.32f to -8.8f))
        val s = .0215f * u; fun x(k: String) = w * .5f - (at.getValue(k).first - 1.68f) * 15 * s
        fun y(k: String) = h * .235f - at.getValue(k).second * s
        line(0xFF9DB2EE.c().at(.34f), .0026f); for (k in listOf("al", "lm", "mx", "xg", "ga", "gd", "do", "oz", "zh", "he", "ei", "eb", "bt", "tz")) c.drawLine(x(k.take(1)), y(k.take(1)), x(k.drop(1)), y(k.drop(1)), p)
        for ((k, _) in at) if (k != "o") { val big = if (k in "ab") 1.5f else 1f; glow(x(k) / w, y(k) / h, .03f * big, 0x90C6D4FF, add = true); plain(0xFFEFF3FF.c()); c.drawCircle(x(k), y(k), .0062f * big * u, p) }
        if (!moving) mira(w, h).let { star(it.first, it.second, u) }
        land(swell(31, .9f, .07f, .7f), 0xFF141B38, 0xFF0B1024); land(swell(44, .955f, .05f, .9f), 0xFF0C1228, 0xFF070B1A)
    }

    /** Mira itself, in the middle of its glow. [u]: the width of a phone. */
    fun star(x: Float, y: Float, u: Float) {
        fun light(r: Float, color: Int) { plain(-1); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN); p.shader = RadialGradient(x, y, r * u, intArrayOf(color, ColorUtils.setAlphaComponent(color, Color.alpha(color) * 2 / 5), color and 0xFFFFFF), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r * u, p); p.xfermode = null }
        light(.5f, 0x55FF9A4A); light(.17f, 0xC0FFB35C.c())
        plain(-1); for ((turn, long) in listOf(0f to .15f, 90f to .15f, 45f to .06f, 135f to .06f)) { c.save(); c.rotate(turn, x, y); p.shader = LinearGradient(x - long * u, 0f, x + long * u, 0f, intArrayOf(0x00FFD9A0, 0xFFFFE8C4.c(), 0x00FFD9A0), null, Shader.TileMode.CLAMP)
            c.drawPath(Path().apply { moveTo(x - long * u, y); lineTo(x, y - .0055f * u); lineTo(x + long * u, y); lineTo(x, y + .0055f * u); close() }, p); c.restore() }
        plain(0xFFFFDCA4.c()); c.drawCircle(x, y, .021f * u, p); plain(0xFFFFF6E6.c()); c.drawCircle(x, y, .013f * u, p)
    }

    // ---- Aurora ----

    /**
     * A ribbon of light that hangs in the sky: sharp and bright along its lower edge, and fading into another colour far above it. It winds towards the viewer and away again,
     * and where it turns, more of it lies behind each other. That is where it is brightest. All its rays lean towards one point high above.
     */
    private fun ribbon(seed: Int, y: Float, fall: Float, tall: Float, winds: Float, low: Long, mid: Long, high: Long, strong: Float) {
        val r = Random(seed); val f = FloatArray(7) { r.nextFloat() * 6.28f }; val wide = w / u; val n = (420 * wide).toInt(); val each = u / 75
        plain(-1); p.style = Paint.Style.STROKE; p.strokeWidth = each; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        for (i in -40..n + 40) { val t = i / n.toFloat() * wide
            val x = t * u + u * winds * (.12f * sin(f[0] + t * 7.4f) + .05f * sin(f[1] + t * 17f)); val foot = y * h + u * (fall * (t - wide / 2) + .1f * sin(f[2] + t * 3.1f) + winds * (.045f * cos(f[0] + t * 7.4f) + .018f * cos(f[1] + t * 17f)))
            val ray = .62f + .22f * sin(f[3] + t * 47f + 2 * sin(f[4] + t * 9f)) + .16f * sin(f[5] + t * 121f); // The more they lie behind each other, the fainter each of them is, or a turn would be a white pillar.
            val apart = abs(1 + winds * (.89f * cos(f[0] + t * 7.4f) + .85f * cos(f[1] + t * 17f))).coerceIn(.16f, 1f).pow(.8f)
            val on = strong * ray * apart * (.62f + .38f * sin(f[6] + t * 2.6f)); val up = tall * u * (.55f + .6f * ray)
            val top = foot - up; val lean = (x - w * .56f) * -.16f * up / u
            p.shader = LinearGradient(x, foot + .012f * u, x + lean, top, intArrayOf(low.c().at(0f), low.c().at(on), mid.c().at(on * .62f), high.c().at(on * .55f), high.c().at(0f)), floatArrayOf(0f, .045f, .27f, .6f, 1f), Shader.TileMode.CLAMP)
            c.drawLine(x, foot + .012f * u, x + lean, top, p) }
        plain(-1)
    }
    private fun aurora() {
        sky(0f to 0xFF040716, .35f to 0xFF081430, .74f to 0xFF0F3546); if (!moving) stars(4, 330, .7f)
        glow(.3f, .3f, .85f, 0x3020C890, add = true); glow(.85f, .12f, .8f, 0x38703BD0, add = true); glow(.6f, .68f, .7f, 0x3428D0A0, add = true)
        ribbon(21, .6f, -.05f, .5f, .7f, 0xFF2BE0A0, 0xFF1FA8A0, 0xFF3A5CC8, .14f); ribbon(9, .42f, .3f, 1.15f, 1f, 0xFF4DFFB0, 0xFF1FDB8E, 0xFF9A3FF0, .3f)
        val shore = .8f; val far = crags(27, .755f, .2f); val snow = land(far, 0xFF9CC3CC, 0xFF1D4753, shore)
        // What is turned away from the light is the same range again, a little further along.
        within(snow) { for ((k, on) in listOf(.018f to .5f, .036f to .4f, .06f to .35f)) { plain(0xFF0E2E3C.c().at(on)); c.drawPath(below { far(it - k) + k * .4f }, p) } }
        lake(shore); land(swell(31, .955f, .05f, .8f), 0xFF061019, 0xFF03070D); trees(5, .97f, .16f, 0xFF040B12, 30, .05f)
    }
    /** Below the height [y], still water shows what is above it. */
    private fun lake(y: Float) {
        val top = (y * h).toInt(); val deep = b.height - top; val much = minOf(top, deep * 5 / 2)
        val seen = Bitmap.createBitmap(b, 0, top - much, b.width, much, Matrix().apply { setScale(.5f, -.5f) }, true)
        c.drawBitmap(seen, null, RectF(0f, top.toFloat(), w, h), Paint(Paint.FILTER_BITMAP_FLAG)); seen.recycle()
        plain(-1); p.shader = LinearGradient(0f, y * h, 0f, h, 0x66061420, 0xC0040B14.c(), Shader.TileMode.CLAMP); c.drawRect(0f, y * h, w, h, p)
        val r = Random(3); repeat((70 * w / u).toInt()) { val t = r.nextFloat(); val yy = y + (1 - y) * t; val x = r.nextFloat() * w; val long = (.03f + .16f * r.nextFloat()) * (.4f + t) * u
            line(0xFFA8FFE0.c().at(.05f + .1f * r.nextFloat()), .0016f + .002f * t); c.drawLine(x, yy * h, x + long, yy * h, p) }
        line(0xFFB8FFE8.c().at(.28f), .002f); c.drawLine(0f, y * h, w, y * h, p); plain(-1)
    }

    // ---- Forest ----

    private fun tree(x: Float, foot: Float, tall: Float, r: Random) {
        val a = Path(); val n = 9; val wide = tall * (.17f + .05f * r.nextFloat()); a.moveTo(x, foot - tall)
        fun side(d: Int) = (1..n).map { i -> val t = i / n.toFloat(); val y = foot - tall * (1 - t * .95f); val s = wide * t.pow(.85f) * (.8f + .4f * r.nextFloat()); Triple(x + d * s, y, x + d * s * .42f) }
        for ((far, y, near) in side(1)) { a.lineTo(far, y); a.lineTo(near, y - tall * .018f) }
        a.lineTo(x, foot); for ((far, y, near) in side(-1).reversed()) { a.lineTo(near, y - tall * .018f); a.lineTo(far, y) }; a.close(); c.drawPath(a, p)
    }
    private fun trees(seed: Int, y: Float, tall: Float, color: Long, n: Int, rise: Float = .05f) {
        val r = Random(seed); val top = swell(seed, y, rise, .9f); land({ top(it) - .004f }, color); plain(color.c()); val many = (n * w / u).toInt()
        for (i in 0..many) { val x = (i + r.nextFloat() - .5f) / many; tree(x * w, (top(x) + .02f) * h, tall * u * (.55f + .75f * r.nextFloat()), r) }
    }
    private fun forest() {
        sky(0f to 0xFF4E8172, .3f to 0xFF7DAB95, .6f to 0xFF6C9C89); glow(.68f, .17f, .8f, 0x80FFEFB8); disc(.68f, .17f, .07f, 0xF0FFF6D8)
        land(crags(3, .36f, .2f), 0xFF6E9F8B, 0xFF649582); val r = listOf(Triple(.45f, .1f, 0xFF568875), Triple(.54f, .15f, 0xFF437462), Triple(.64f, .21f, 0xFF305E4E), Triple(.76f, .29f, 0xFF1F4639), Triple(.9f, .4f, 0xFF112D24))
        r.forEachIndexed { i, (y, tall, color) -> trees(11 + i, y, tall, color, 40 - 5 * i, .07f)
            // Mist lies between them.
            if (i < 4) { plain(-1); p.shader = LinearGradient(0f, (y - .01f) * h, 0f, (y + .13f) * h, 0x00A9CFBB, 0xFFA9CFBB.c().at(.36f - .07f * i), Shader.TileMode.CLAMP); c.drawRect(0f, (y - .01f) * h, w, h, p); p.shader = null } }
    }

    // ---- Dune ----

    private fun dune() {
        sky(0f to 0xFFEFAE6C, .28f to 0xFFED975F, .52f to 0xFFDE7050); glow(.3f, .3f, .95f, 0x60FFDFA0); disc(.3f, .3f, .13f, 0xFFFFF1D0)
        for ((n, d) in DUNES.withIndex()) {
            fun top(x: Float) = dune(n, x, w, h)
            val a = land(::top, d.lit, d.lower, d.y + .2f)
            // Away from the sun, down a line that swings to and fro.
            within(a) { plain(-1); p.shader = LinearGradient(0f, top(d.crest) * h, 0f, (d.y + .26f) * h, d.dark.c(), d.dark.c().at(.35f), Shader.TileMode.CLAMP)
                val x = d.crest * w; val y = top(d.crest) * h; c.drawPath(Path().apply { moveTo(x, y - 2); cubicTo(x + .1f * u, y + .16f * u, x - .22f * u, y + .24f * u, x - .06f * u, y + .5f * u); cubicTo(x + .05f * u, y + .7f * u, x - .1f * u, y + .8f * u, x, y + u); lineTo(w, y + u); lineTo(w, y - .1f * u); close() }, p); p.shader = null
                for (i in 1..9) { line(d.dark.c().at(.1f), .003f); val k = i * .035f; c.drawPath(Path().apply { for (q in 0..60) { val t = q / 60f; val yy = (top(t) + k * u / h * (1 + .1f * i) + .0025f * sin(t * 26f + i * .9f)) * h; if (q == 0) moveTo(0f, yy) else lineTo(t * w, yy) } }, p) } }
        }
    }

    // ---- Blossom ----

    private fun flower(x: Float, y: Float, s: Float, turn: Float, pale: Float, edge: Long = 0xFFF7A8C4) {
        c.save(); c.translate(x, y); c.rotate(turn); val rim = ColorUtils.blendARGB(edge.c(), Color.WHITE, pale); val mid = ColorUtils.blendARGB(0xFFFFF3F6.c(), rim, .15f)
        val a = Path().apply { moveTo(0f, 0f); cubicTo(-s * .62f, -s * .3f, -s * .5f, -s * .95f, -s * .12f, -s); lineTo(0f, -s * .88f); lineTo(s * .12f, -s); cubicTo(s * .5f, -s * .95f, s * .62f, -s * .3f, 0f, 0f); close() }
        repeat(5) { plain(-1); p.shader = RadialGradient(0f, 0f, s, mid, rim, Shader.TileMode.CLAMP); c.drawPath(a, p); p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = s * .03f; p.color = 0x22B0386A; c.drawPath(a, p); c.rotate(72f) }
        plain(0xFFD9577F.c()); c.drawCircle(0f, 0f, s * .12f, p); p.style = Paint.Style.STROKE; p.strokeWidth = s * .03f
        repeat(10) { c.drawLine(0f, 0f, 0f, -s * .4f, p); p.style = Paint.Style.FILL; p.color = 0xFFF6C458.c(); c.drawCircle(0f, -s * .42f, s * .045f, p); p.style = Paint.Style.STROKE; p.color = 0xFFD9577F.c(); c.rotate(36f) }
        c.restore()
    }
    private fun blossom() {
        sky(0f to 0xFFFDEAF0, .45f to 0xFFFBD9E4, 1f to 0xFFF2BFD2); glow(.2f, .55f, .9f, 0xA0FFFFFF); glow(.95f, .85f, .8f, 0x80E99ABB)
        val r = Random(19); repeat(26) { glow(r.nextFloat(), r.nextFloat(), .03f + .07f * r.nextFloat(), 0x40FFFFFF) }
        val buds = ArrayList<Triple<Float, Float, Float>>()
        /** A branch grows, getting thinner, and sends out others. */
        fun grow(x0: Float, y0: Float, a0: Float, long: Float, thick: Float, depth: Int) {
            var x = x0; var y = y0; var a = a0; val n = 14
            for (i in 0 until n) { val t = i / n.toFloat(); val nx = x + cos(a) * long / n; val ny = y + sin(a) * long / n; line(ColorUtils.blendARGB(0xFF5A3036.c(), 0xFF8A5058.c(), depth / 3f), thick * (1 - t * .75f)); c.drawLine(x, y, nx, ny, p); x = nx; y = ny; a += (r.nextFloat() - .5f) * .3f
                if (depth < 3 && i > 2 && r.nextFloat() < .24f) grow(x, y, a + (if (r.nextBoolean()) 1 else -1) * (.5f + .5f * r.nextFloat()), long * (.32f + .22f * r.nextFloat()), thick * .5f * (1 - t * .6f), depth + 1)
                if (i > 3 && r.nextFloat() < .1f + .1f * depth) buds += Triple(x + (r.nextFloat() - .5f) * .1f * u, y + (r.nextFloat() - .5f) * .1f * u, .024f + .046f * r.nextFloat()) }
            buds += Triple(x, y, .04f + .02f * r.nextFloat())
        }
        grow(w * 1.03f, h * .035f, 2.75f, u * 1.05f, .03f, 0); grow(w * 1.04f, h * .16f, 2.95f, u * .62f, .017f, 1); grow(-.03f * w, h * 1.0f, -.42f, u * .7f, .02f, 1)
        for ((x, y, s) in buds) flower(x, y, s * u, r.nextFloat() * 72, .55f * r.nextFloat())
        if (!moving) repeat((34 * w / u).toInt()) { c.save(); c.translate(r.nextFloat() * w, (.12f + .85f * r.nextFloat()) * h); c.rotate(r.nextFloat() * 360); val s = (.012f + .016f * r.nextFloat()) * u; c.scale(1f, .45f + .5f * r.nextFloat()); plain((if (r.nextBoolean()) 0xFFF7A8C4 else 0xFFFFF4F7).c().at(.55f + .4f * r.nextFloat()))
            c.drawPath(Path().apply { moveTo(0f, s); cubicTo(-s, s * .4f, -s * .8f, -s, -s * .15f, -s); lineTo(0f, -s * .8f); lineTo(s * .15f, -s); cubicTo(s * .8f, -s, s, s * .4f, 0f, s); close() }, p); c.restore() }
    }

    // ---- Lagoon: a beach from above ----

    private fun lagoon() {
        sky(0f to 0xFF0A6A8A, .38f to 0xFF138FA3, .66f to 0xFF2FB0B0, .84f to 0xFF7AD6CA); val r = Random(6)
        // Light on the ground, through the waves.
        c.save(); c.clipRect(0f, 0f, w, h * .87f); val g = .115f * u; val cols = (w / g).toInt() + 3; val rows = (h * .87f / g).toInt() + 3
        val at = Array(rows) { y -> Array(cols) { x -> PointF((x - 1 + .5f * (y % 2) + (r.nextFloat() - .5f) * .75f) * g, (y - 1 + (r.nextFloat() - .5f) * .75f) * g) } }
        for (y in 0 until rows - 1) for (x in 0 until cols - 1) { val a = at[y][x]; for (b in listOf(at[y][x + 1], at[y + 1][x])) { val m = PointF((a.x + b.x) / 2 + (r.nextFloat() - .5f) * g * .5f, (a.y + b.y) / 2 + (r.nextFloat() - .5f) * g * .5f); val on = .06f + .14f * (a.y / h / .87f).coerceIn(0f, 1f)
            line((-1).at(on * .5f), .014f); val q = Path().apply { moveTo(a.x, a.y); quadTo(m.x, m.y, b.x, b.y) }; c.drawPath(q, p); line((-1).at(on * .85f), .003f); c.drawPath(q, p) } }
        c.restore()
        val shore = swell(4, .855f, .07f, .62f); land({ shore(it) + .012f }, 0xFFD8B98A, 0xFFF1DDB8, .95f)
        /** Foam is a line with holes in it. */
        fun foam(by: Float, wide: Float, on: Float, seed: Int) { val z = Random(seed); val wob = swell(seed, 0f, .016f, 4f); line((-1).at(on), wide); c.drawPath(Path().apply { for (i in 0..160) { val x = i / 160f; val y = (shore(x) + by + wob(x)) * h; if (i == 0) moveTo(0f, y) else lineTo(x * w, y) } }, p)
            repeat((150 * w / u).toInt()) { val x = z.nextFloat(); plain((-1).at(on * (.4f + .6f * z.nextFloat()))); c.drawCircle(x * w, (shore(x) + by + wob(x)) * h + (z.nextFloat() - .65f) * .1f * u, (.0025f + .009f * z.nextFloat().pow(3)) * u, p) } }
        foam(-.055f, .012f, .4f, 2); foam(-.026f, .02f, .55f, 3); foam(.002f, .036f, .95f, 4)
        repeat((420 * w / u).toInt()) { val x = r.nextFloat(); val y = shore(x) + .04f + (1 - shore(x)) * r.nextFloat(); plain((if (r.nextBoolean()) 0xFFB98F5C else 0xFFFFF6E2).c().at(.25f + .3f * r.nextFloat())); c.drawCircle(x * w, y * h, (.001f + .0016f * r.nextFloat()) * u, p) }
        // Palm leaves reach in from the corner, and their shadow lies on the sand.
        for ((dx, dy, color) in listOf(Triple(-.045f, .035f, 0x3A6B4A22L), Triple(0f, 0f, 0L))) for ((k, l) in listOf(3.45f to .56f, 3.95f to .44f, 3.05f to .46f).withIndex()) {
            val sx = w * 1.04f + dx * u; val sy = h * 1.0f + dy * u; val a = l.first; val long = l.second * u; val bend = .32f
            fun on(t: Float) = PointF(sx + cos(a + bend * t * t) * long * t, sy + sin(a + bend * t * t) * long * t)
            for (i in 3..30) { val t = i / 31f; val q = on(t); val dir = a + bend * t * t * 1.6f; val leaf = long * .34f * sin(PI.toFloat() * (t * .86f + .1f)); for (s in intArrayOf(-1, 1)) { val e = dir + s * (1.12f - .5f * t); val ex = q.x + cos(e) * leaf; val ey = q.y + sin(e) * leaf; val nx = -sin(e) * .0075f * u; val ny = cos(e) * .0075f * u
                plain(if (color != 0L) color.c() else ColorUtils.blendARGB(0xFF1E6B4B.c(), 0xFF4FA86A.c(), (if (s > 0) .55f else .1f) + .08f * k)); c.drawPath(Path().apply { moveTo(q.x, q.y); quadTo((q.x + ex) / 2 + nx, (q.y + ey) / 2 + ny, ex, ey); quadTo((q.x + ex) / 2 - nx, (q.y + ey) / 2 - ny, q.x, q.y) }, p) } }
            if (color == 0L) { line(0xFF9CCB7A.c(), .005f); c.drawPath(Path().apply { moveTo(sx, sy); for (i in 1..20) on(i / 20.5f).let { lineTo(it.x, it.y) } }, p) } }
    }

    // ---- Neon ----

    private fun neon() {
        val y = HORIZON; sky(0f to 0xFF0B0418, .3f to 0xFF240A48, .52f to 0xFF6A1470, .6f to 0xFFD0307E, to = 1f); stars(12, 170, .45f)
        glow(.5f, .43f, .85f, 0x70FF3D9A, add = true); val r = .31f * u; val cy = .43f * h
        c.save(); val holes = Path().apply { for (i in 0..6) { val t = cy - r * .12f + i * r * .175f; addRect(0f, t, w, t + r * (.022f + .016f * i), Path.Direction.CW) } }; c.clipOutPath(holes)
        plain(-1); p.shader = LinearGradient(0f, cy - r, 0f, cy + r, intArrayOf(0xFFFFE66D.c(), 0xFFFF9A4D.c(), 0xFFFF3D8B.c(), 0xFFC02CC8.c()), null, Shader.TileMode.CLAMP); c.drawCircle(w / 2, cy, r, p); c.restore(); p.shader = null
        val back = crags(23, y - .035f, .2f); val a = land(back, 0xFF2A0D52, 0xFF14062C, y); within(a) { line(0xFFFF4FD0.c().at(.75f), .006f); c.drawPath(Path().apply { for (i in 0..160) { val x = i / 160f; if (i == 0) moveTo(0f, back(0f) * h) else lineTo(x * w, back(x) * h) } }, p) }
        plain(-1); p.shader = LinearGradient(0f, y * h, 0f, h, 0xFF2B0B55.c(), 0xFF090214.c(), Shader.TileMode.CLAMP); c.drawRect(0f, y * h, w, h, p); p.shader = null
        c.save(); c.clipRect(0f, y * h, w, h)
        for ((wide, on) in listOf(.012f to .12f, .0032f to .85f)) { val k = 0xFF2DE2F0.c()
            if (!moving) for (i in 0..13) { val t = (i / 13f).pow(2.3f); line(k.at(on * (.35f + .65f * t.pow(.4f))), wide * (.5f + .8f * t)); c.drawLine(0f, (y + (1 - y) * t) * h, w, (y + (1 - y) * t) * h, p) }
            for (i in -16..16) { line(k.at(on * .75f), wide * .8f); val f = i / 16f; c.drawLine(w / 2 + f * u * .95f, y * h, w / 2 + f * u * 5.2f, h, p) } }
        c.restore(); glow(.5f, y, .5f, 0x66FF6FC0, add = true); line(0xFFFFB3E6.c(), .004f); c.drawLine(0f, y * h, w, y * h, p)
    }

    // ---- Blueprint ----

    private fun blueprint() {
        sky(0f to 0xFF1D4F9A, .5f to 0xFF184689, 1f to 0xFF123A76); glow(.3f, .25f, 1.1f, 0x303E7FD6); val g = u / 24
        val left = (w / 2) % (g * 4); for (i in -4..(w / g).toInt() + 4) { line((-1).at(if (i % 4 == 0) .16f else .06f), .0016f); val x = left + i * g; c.drawLine(x, 0f, x, h, p) }
        for (i in 0..(h / g).toInt()) { line((-1).at(if (i % 4 == 0) .16f else .06f), .0016f); c.drawLine(0f, i * g, w, i * g, p) }
        fun pen(on: Float, wide: Float = .0034f, vararg dash: Float) { line((-1).at(on), wide); p.pathEffect = if (dash.isEmpty()) null else DashPathEffect(dash.map { it * u }.toFloatArray(), 0f) }
        val cx = w / 2; val cy = h * .3f; val r = .27f * u
        if (!moving) for (l in plan(w, h)) { if (l.fill > 0) { plain((-1).at(l.fill)); c.drawPath(l.path, p) }; pen(l.on, l.wide); c.drawPath(l.path, p) }
        pen(.45f, .0022f, .03f, .012f, .006f, .012f); c.drawLine(cx - r * 1.5f, cy, cx + r * 1.5f, cy, p); c.drawLine(cx, cy - r * 1.5f, cx, cy + r * 1.5f, p); for (s in intArrayOf(-1, 1)) c.drawLine(cx - r * .95f, cy - s * r * .95f, cx + r * .95f, cy + s * r * .95f, p)
        // How wide and how high, between arrows.
        fun arrow(x1: Float, y1: Float, x2: Float, y2: Float) { pen(.6f, .0024f); c.drawLine(x1, y1, x2, y2, p); val d = .016f * u; val across = y1 == y2; for ((x, y, s) in listOf(Triple(x1, y1, 1), Triple(x2, y2, -1))) if (across) { c.drawLine(x, y, x + s * d, y - d * .4f, p); c.drawLine(x, y, x + s * d, y + d * .4f, p) } else { c.drawLine(x, y, x - d * .4f, y + s * d, p); c.drawLine(x, y, x + d * .4f, y + s * d, p) } }
        arrow(cx - r, cy + r * 1.62f, cx + r, cy + r * 1.62f); arrow(cx + r * 1.6f, cy - r, cx + r * 1.6f, cy + r); pen(.3f, .002f); for (s in intArrayOf(-1, 1)) { c.drawLine(cx + s * r, cy + r * .1f, cx + s * r, cy + r * 1.7f, p); c.drawLine(cx + r * .1f, cy + s * r, cx + r * 1.68f, cy + s * r, p) }
        // Further down, the same from the side, faint enough to have icons on it.
        val by = h * .86f; pen(.24f, .0028f); for (i in 0..2) c.drawPath(Path().apply { val k = r * (1.55f - i * .42f); moveTo(cx - k, by); quadTo(cx, by - r * (1.1f - .25f * i), cx + k, by) }, p); c.drawLine(cx - r * 1.7f, by, cx + r * 1.7f, by, p); p.pathEffect = null
    }

    // ---- Retro ----

    private fun retro() {
        plain(0xFFF6E9CF.c()); c.drawPaint(p); glow(.2f, .1f, 1.2f, 0x60FFF8E6)
        if (moving) return // All of it does, and lies below the grain.
        bands(c, w, h, p) { 0f }; disc(.17f, .1f, .1f, 0xFFE4683F); grain(c, w, h, (1500 * w / u).toInt(), u)
    }

    // ---- Ridge: one range behind the other, after sunset ----

    private fun ridge() {
        sky(0f to 0xFF26224E, .35f to 0xFF965278, .55f to 0xFFF6966E, .7f to 0xFFFFCE96, 1f to 0xFFFFCE96); glow(.69f, .51f, .62f, 0x70FFD9A0, add = true)
        for (i in RIDGES.indices) ridge(c, i, w, h, p, slopes(w, h)[i])
    }

    companion object {
        fun unit(w: Float, h: Float) = maxOf(minOf(w, h * .56f), w * .5f)
        /** Where the star Mira is on its wallpaper: at 2.32 hours and three degrees south. */
        fun mira(w: Float, h: Float) = (.0215f * unit(w, h)).let { s -> w * .5f - (2.32f - 1.68f) * 15 * s to h * .235f + 3 * s }
        /** How far down the ground of [neon] begins. */
        const val HORIZON = .6f

        /** The edge of the beach of [chalk]. */
        fun shore(w: Float, h: Float): (Float) -> Float = Scene(createBitmap(1, 1), w, h).swell(12, .93f, .05f, .8f)

        internal class Dune(val seed: Int, val y: Float, val rise: Float, val lit: Long, val lower: Long, val dark: Long, val crest: Float)
        /** From the furthest to the nearest. */
        internal val DUNES = listOf(Dune(2, .5f, .1f, 0xFFE08A5C, 0xFFD27850, 0xFFC0684A, .7f), Dune(5, .59f, .17f, 0xFFDB7B4C, 0xFFC4623C, 0xFFA04A34, .34f), Dune(8, .72f, .2f, 0xFFCB6238, 0xFFAE4A2C, 0xFF7F3226, .74f), Dune(14, .87f, .18f, 0xFFB04A2B, 0xFF8E3823, 0xFF5E231D, .3f))
        /** How far down the top of the dune [n] is at [x]. */
        fun dune(n: Int, x: Float, w: Float, h: Float) = DUNES[n].let { d -> d.y - d.rise * unit(w, h) / h * (1 - abs(x - d.crest) / (if (x < d.crest) .75f else .6f)).coerceAtLeast(-.35f).let { if (it > 0) it.pow(1.35f) else it * .55f } }

        /** A line of the drawing on [blueprint]: how bright it is, and how wide in widths of a phone. */
        class Line(val path: Path, val on: Float, val wide: Float, val fill: Float = 0f)
        /** A star, as an engineer would draw it: with compasses. In the order in which it is drawn. */
        fun plan(w: Float, h: Float): List<Line> {
            val u = unit(w, h); val cx = w / 2; val cy = h * .3f; val r = .27f * u
            fun ring(q: Float) = Path().apply { addCircle(cx, cy, q, Path.Direction.CW) }
            fun ray(n: Int, first: Double, far: Float, near: Float) = Path().apply { for (i in 0 until n * 2) { val a = first + PI * i / n; val q = if (i % 2 == 0) far else near; val x = cx + (q * cos(a)).toFloat(); val y = cy + (q * sin(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
            val marks = Path().apply { for (i in 0 until 72) { val a = i * PI / 36; val q = r * if (i % 6 == 0) 1.24f else 1.2f; moveTo(cx + (r * 1.16f * cos(a)).toFloat(), cy + (r * 1.16f * sin(a)).toFloat()); lineTo(cx + (q * cos(a)).toFloat(), cy + (q * sin(a)).toFloat()) } }
            return listOf(Line(ring(r), .75f, .0034f), Line(ring(r * 1.16f), .4f, .0024f), Line(marks, .5f, .002f), Line(ring(r * .42f), .4f, .0024f), Line(ring(r * .16f), .4f, .0024f), Line(ray(4, PI / 4, r * .74f, r * .3f), .55f, .0028f), Line(ray(4, -PI / 2, r, r * .2f), .95f, .0046f, fill = .07f))
        }

        private val HUES = longArrayOf(0xFFE4683F, 0xFFEF9145, 0xFFF4BC52, 0xFFF3DB98, 0xFF63A89C)
        /** The bands of [retro]. [off]: by how much of its width each of them is further out than it would be. Each lies on what is left of the one outside it, so there is no gap. */
        fun bands(c: Canvas, w: Float, h: Float, p: Paint, off: (Int) -> Float) {
            val u = unit(w, h); val d = .078f * u; p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.BUTT; p.strokeJoin = Paint.Join.ROUND
            fun bow(cx: Float, cy: Float, r: Float, up: Boolean, first: Int) { val path = Path()
                for ((i, k) in HUES.withIndex()) { val out = r + (HUES.size - 1 - i) * d + d / 2 + d * off(first + i); val into = r + (HUES.size - 2 - i) * d + d / 2 + d * (if (i == HUES.size - 1) off(first + HUES.size) else off(first + i + 1))
                    p.color = k.toInt(); p.strokeWidth = out - into + 1; val q = (out + into) / 2; path.rewind()
                    if (up) { path.moveTo(cx + q, -d); path.lineTo(cx + q, cy); path.arcTo(RectF(cx - q, cy - q, cx + q, cy + q), 0f, 90f); path.lineTo(-d, cy + q) }
                    else { path.moveTo(w + d, cy - q); path.lineTo(cx, cy - q); path.arcTo(RectF(cx - q, cy - q, cx + q, cy + q), 270f, -90f); path.lineTo(cx - q, h + d) }
                    c.drawPath(path, p) } }
            bow(w * .36f, h * .2f, .16f * u, true, 0); bow(w * .86f, h * .95f, .06f * u, false, 9); p.style = Paint.Style.FILL
        }
        /** As paper has it. */
        fun grain(c: Canvas, w: Float, h: Float, n: Int, u: Float) { val p = Paint(Paint.ANTI_ALIAS_FLAG); val r = Random(2); repeat(n) { p.color = ColorUtils.setAlphaComponent(if (r.nextBoolean()) 0xFF7A3B2A.toInt() else -1, (255 * (.05f + .06f * r.nextFloat())).toInt()); c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, .0016f * u, p) } }

        internal class Ridge(val y: Float, val rise: Float, val seed: Int, val color: Long, val deep: Long)
        internal val RIDGES = listOf(Ridge(.555f, .1f, 8, 0xFFAA6882, 0xFFC47A98), Ridge(.632f, .11f, 4, 0xFF784A70, 0xFF925C86), Ridge(.726f, .12f, 5, 0xFF4A325A, 0xFF644470), Ridge(.838f, .11f, 6, 0xFF221A36, 0xFF3C2C4C))
        /** Everything below the tops of each. */
        fun slopes(w: Float, h: Float): List<Path> { val s = Scene(createBitmap(1, 1), w, h); return RIDGES.map { s.below(s.peaks(it.seed, it.y, it.rise)) } }
        fun ridge(c: Canvas, i: Int, w: Float, h: Float, p: Paint, slope: Path) {
            val d = RIDGES[i]; p.style = Paint.Style.FILL; p.color = -1; p.shader = LinearGradient(0f, (d.y - d.rise / 2) * h, 0f, (d.y + .24f) * h, d.color.toInt(), d.deep.toInt(), Shader.TileMode.CLAMP); c.drawPath(slope, p); p.shader = null
        }
    }
}
