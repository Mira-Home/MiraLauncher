package app.miralauncher.ui

import android.app.WallpaperColors
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.util.LruCache
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import app.miralauncher.App
import app.miralauncher.icons.Cast
import app.miralauncher.icons.Glass
import app.miralauncher.icons.Pane
import app.miralauncher.alive.Film
import app.miralauncher.alive.Mirror
import app.miralauncher.alive.MovingPaper
import app.miralauncher.icons.Through
import app.miralauncher.settings.Paper
import java.util.WeakHashMap
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Glass bends what is behind it, above all along its rounded rim. This lays the wallpaper under a piece of glass the way it is seen through it.
 *
 * Android draws the wallpaper behind the window of an app and does not let the app look at it. So this takes the copy that Mira may have (see
 * [Paper]), and works out where on the screen Android has it. Programs for the graphics chip, which do the bending, came with Android 13. Where one
 * of these is missing, glass is simply clear.
 */
class Backdrop(private val app: App) {
    /** The wallpaper, and the same out of focus: a little, and so far that nothing in it draws the eye away from words. */
    private class Seen(val id: Int, /** What it was made from. */ val from: Bitmap, /** Taken of the screen, so all that Android does to the wallpaper there is already in it. */ val taken: Boolean, /** A live wallpaper keeps its size. Android only has a picture step back. */ val stays: Boolean, val sharp: Bitmap, val soft: Bitmap, val far: Bitmap, /** How wide the screen was. On its side, the picture is larger, and so is all that is out of focus. */ val wide: Int) { /** Whether it only counts as dark once it is dimmed. */ val sways = sharp.config != Bitmap.Config.HARDWARE && sways(sharp); /** Whether Android has found it to be neither light nor dark. */ var neither = false }
    private var seen: Seen? = null; private var working: Pair<Bitmap, Int>? = null
    /** Mira's own live wallpaper as it is at this moment, while that is the present one. */
    private var live: Seen? = null
    /** Whether glass wants to know how that moves, and whether it has yet to look at the frame before. */
    @Volatile var watches = false; private set
    @Volatile var busy = false; private set
    private val main by lazy { Handler(app.mainLooper) }

    /** The next frame of it, or of what stands in for it on a [stage]. Told by the thread that draws it. */
    internal fun watch(s: Mirror.Shot, stage: Boolean = false) { busy = true; main.post { busy = false
        if (!watches || stage && asked == null) return@post
        val now = Seen(-1, s.sharp, taken = false, stays = true, s.sharp, s.soft, s.far, wide()); if (stage) instead = now else live = now
        if (stage || instead == null) moving() } }
    /** Only what can be seen has to be drawn again: this happens many times a second. */
    private fun moving() { split?.invalidate(); if (!away) for (v in glasses.keys) if (v.isAttachedToWindow && v.isShown && near(spot(v), v)) v.invalidate() }

    /** What draws the wallpaper itself at the moment, in two halves. */
    internal var split: View? = null

    /** How far the wallpaper has moved along with the pages, from 0 at its left to 1 at its right. */
    var moved = .5f
    /** How far it has stepped back, as [WallpaperZoom.amount]. */
    var back = 0f
    /** While something else than the wallpaper is behind the icons. */
    var away = false; set(v) { if (field != v) { field = v; all() } }

    /** While the home screen is grey or out of focus behind something. The wallpaper itself is not, so the real one has to be seen there. */
    var dull = false; set(v) { if (field != v) { field = v; all() } }

    /** What stays as it is even then. */
    var kept: View? = null

    /** How much of its light Android takes from the wallpaper, from 0 to 1. Mira's copy has all of it. */
    var dim = 0f; private set(v) { if (field != v) { field = v; all() } }
    /** From Android 15 on, that is a little if the wallpaper suits neither dark text nor a dark theme. If something else dims it further, as at bedtime, apps are not told. */
    private fun dimmed(): Float {
        if (Build.VERSION.SDK_INT < 35) return 0f
        val hints = Wall.own(app)?.colorHints ?: return 0f; val neither = hints and (WallpaperColors.HINT_SUPPORTS_DARK_TEXT or WallpaperColors.HINT_SUPPORTS_DARK_THEME) == 0
        // Android may work out what the wallpaper suits from how it is dimmed at that moment. It dims it, finds it dark, stops, finds that it is
        // not dark after all, and so on, one step whenever it looks. For such a picture, what it says last is what it has not done yet.
        // That a phone does so shows when it finds the same picture dark that was not. The answer may still be about the wallpaper before, though.
        val s = seen; if (s?.sways == true) { if (neither) s.neither = true else if (s.neither && Paper.present(app) == s.id) asDimmed = true; if (asDimmed || Build.VERSION.SDK_INT >= 37) return if (neither) 0f else DIM }
        return if (neither) DIM else 0f
    }
    /** Whether this phone is known to do that. Android has a switch for it that apps cannot see. It is on in Android 17. In 15 and 16 it was off at first. */
    private var asDimmed = false
    private fun tone(s: Seen): ColorFilter? = if (s === instead || s.taken) null else shade(dim)
    private fun shade(dim: Float): ColorFilter? = if (dim == 0f) null else (255 * (1 - dim)).roundToInt().let { LightingColorFilter(Color.rgb(it, it, it), 0) }

    /** Another picture that is shown in place of the wallpaper for now. It fills the screen, and stays where it is. */
    fun stand(p: Bitmap?) {
        if (Build.VERSION.SDK_INT < 33 || p == null && asked == null) return
        instead = null; asked = p; all(); if (p == null) return
        val main = Handler(app.mainLooper); thread(name = "glass") { val s = seen(-1, p, taken = false, stays = false); main.post { if (asked === p && s != null) { instead = s; all() } } }
    }
    private var instead: Seen? = null; private var asked: Bitmap? = null

    /** Everything that lies on the wallpaper, and where it was when it was drawn. */
    private val glasses = WeakHashMap<View, FloatArray>()
    /** One by one, not as a list: Android can clear away what is no longer shown at any moment, also between counting them and taking the first. */
    private fun all() { for (v in glasses.keys) v.invalidate() }

    /** Finds out whether there is a copy of the present wallpaper. [on]: whether any glass needs it. If so, [looked] is told once that is known. */
    fun refresh(on: Boolean, looked: () -> Unit = {}) {
        if (Build.VERSION.SDK_INT < 33) return
        if (on != watches) { watches = on; if (on) MovingPaper.again() else live = null }
        if (!on) { if (seen != null) { seen = null; all() }; return }
        dim = dimmed()
        Paper.look(app) {
            if (live != null && !Film.on(app)) { live = null; all() }
            val now = Paper.now; val p = now?.picture; val job = p?.let { it to wide() }
            if (p == null) { if (seen != null) { seen = null; all() } } else if (seen?.let { it.from to it.wide } != job && working != job) {
                working = job; val main = Handler(app.mainLooper)
                thread(name = "glass") { val s = seen(now.id, p, now.seen != null, now.alive); main.post { if (working == job) { working = null; seen = s; dim = dimmed(); all() } } }
            }
            looked()
        }
    }

    private fun wide() = app.resources.displayMetrics.widthPixels
    private fun seen(id: Int, p: Bitmap, taken: Boolean, stays: Boolean) = try { soften(p, SMALLER, SOFT).let { Seen(id, p, taken, stays, p, it, soften(it, 2, FAR), wide()) } } catch (_: OutOfMemoryError) { null }

    /** The picture out of focus by [much], in dp, and [less] times as small: each point is the mean of those around it. */
    private fun soften(p: Bitmap, less: Int, much: Float): Bitmap {
        val w = max(1, p.width / less); val h = max(1, p.height / less); val px = IntArray(w * h); p.scale(w, h).copy(Bitmap.Config.ARGB_8888, false).getPixels(px, 0, w, 0, 0, w, h)
        val r = max(1, (app.resources.displayMetrics.density * much / less * p.width / app.resources.displayMetrics.widthPixels).toInt()); val out = IntArray(w * h)
        // Three times in a row comes close to what a lens does.
        repeat(3) { mean(px, out, w, h, r); mean(out, px, h, w, r) }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
    /** The mean along each line, turned by a quarter so that the next time does the other direction. */
    private fun mean(from: IntArray, to: IntArray, w: Int, h: Int, r: Int) {
        val n = 2 * r + 1
        for (y in 0 until h) {
            var a = 0; var b = 0; var g = 0; fun at(x: Int) = from[y * w + x.coerceIn(0, w - 1)]
            for (x in -r..r) at(x).let { a += it shr 16 and 255; g += it shr 8 and 255; b += it and 255 }
            for (x in 0 until w) {
                to[x * h + y] = 0xFF000000.toInt() or (a / n shl 16) or (g / n shl 8) or (b / n)
                val i = at(x + r + 1); val o = at(x - r); a += (i shr 16 and 255) - (o shr 16 and 255); g += (i shr 8 and 255) - (o shr 8 and 255); b += (i and 255) - (o and 255)
            }
        }
    }

    // ---- Where it is ------------------------------------------------------------------------------------------------

    /**
     * Where on the picture a point of the screen is: that times the first number, plus the second and the third. Android has the picture fill the
     * screen, moves it along with the pages if it is wider, shows the middle of it if it is higher, as on a phone on its side, and then makes
     * the whole a little larger around the middle, which it takes back as the wallpaper steps back. A picture [taken] of the screen is already
     * that large. It is as high as the screen was, and says nothing about how the wallpaper lies there after the phone was turned.
     */
    fun place(w: Int, h: Int, pw: Int, ph: Int, taken: Boolean = false, stays: Boolean = false): FloatArray? {
        if (w <= 0 || h <= 0 || taken && ph != h) return null
        val s = max(w / pw.toFloat(), h / ph.toFloat()); val x0 = -(pw * s - w) * if (asked != null) .5f else moved; val y0 = -(ph * s - h) / 2
        val z = if (asked != null || stays) 1f else (LARGEST + (1 - LARGEST) * back) / if (taken) LARGEST else 1f
        return floatArrayOf(1 / (z * s), (w / 2f * (1 - 1 / z) - x0) / s, (h / 2f * (1 - 1 / z) - y0) / s)
    }

    private val at = IntArray(2)
    /** Where [v] is on the screen, and how much larger than usual. */
    private fun spot(v: View): FloatArray {
        v.getLocationOnScreen(at); var k = v.scaleX; var p = v.parent; while (p is View) { k *= (p as View).scaleX; p = p.parent }
        return floatArrayOf(at[0].toFloat(), at[1].toFloat(), k, moved, back)
    }
    private fun near(s: FloatArray, v: View) = v.resources.displayMetrics.widthPixels.let { s[0] < it * 1.1f && s[0] + v.width * s[2] > -it * .1f }

    /** What lies on glass has to be drawn anew when it or the wallpaper has moved. */
    fun follow(root: View) = root.viewTreeObserver.addOnPreDrawListener {
        if (seen != null || live != null || instead != null) for ((v, was) in glasses.entries) if (v.isAttachedToWindow) { val now = spot(v); if (!now.contentEquals(was) && near(now, v)) v.invalidate() }
        true
    }

    /** What a panel of [parts] looks like where [behind] is behind it, or null if it cannot show that. */
    fun through(behind: Int, ink: Int, reads: Float): Int? {
        if (seen == null && live == null && instead == null) return null
        val (dark, bound) = bound(ink, reads); val y = ColorUtils.calculateLuminance(behind or Color.BLACK).toFloat(); val to = if (dark) minOf(sqrt(sqrt(y * y * y * y + bound * bound * bound * bound)), 1f) else y / sqrt(1 + y * y / (bound * bound))
        return ColorUtils.XYZToColor(95.047 * to, 100.0 * to, 108.883 * to)
    }
    /** Whether what is written in [ink] is dark, and how bright the glass is at least then, or else at most. */
    private fun bound(ink: Int, reads: Float): Pair<Boolean, Float> {
        val l = ColorUtils.calculateLuminance(ink or Color.BLACK).toFloat() + .05f; val dark = l < .3f
        return dark to ((if (dark) l * reads else l / reads) - .05f).coerceIn(.02f, .96f)
    }

    private val matrix = android.graphics.Matrix(); private val plain = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    /** Draws the wallpaper itself as it is seen on the screen that [v] fills. Whether it is known, and could be. */
    fun paint(c: Canvas, v: View): Boolean {
        val still = Paper.now?.takeIf { asked == null && !it.alive }; val s = instead ?: live; val b = s?.sharp ?: still?.picture ?: return false; if (b.isRecycled) return false
        v.getLocationOnScreen(at); val (w, h) = v.rootView.let { it.width to it.height }; val p = place(w, h, b.width, b.height, still?.seen != null && s == null, s?.stays == true) ?: return false
        matrix.setScale(1 / p[0], 1 / p[0]); matrix.postTranslate(-p[1] / p[0] - at[0], -p[2] / p[0] - at[1])
        plain.colorFilter = if (still?.seen != null && s == null) null else s?.let(::tone) ?: shade(dimmed()); c.drawBitmap(b, matrix, plain); return true
    }

    // ---- Drawing it -------------------------------------------------------------------------------------------------

    /** What is seen through a panel that lies right on the wallpaper. */
    fun wallpaper(pane: Pane = Pane.USUAL): Through = { c, v, b, round, _ -> under(c, v, b, round, pane) }
    /** And through one that lies above other parts of the home screen. What is written on it in [ink] stands out from all of it by at least [reads]. */
    fun parts(l: LauncherActivity, ink: Int, reads: Float, pane: Pane = Pane.USUAL, arrow: Arrow? = null): Through = { c, v, b, round, shape -> over(c, v, b, round, shape, l.root, ink, reads, arrow, pane) }
    /** An arrow with its tip at ([x], [y]), which is [tall] and as wide on either side. It points down, or else up. */
    class Arrow(val x: Float, val y: Float, val tall: Float, val down: Boolean)

    /**
     * And through one that lies on the wallpaper and has a lot written on it, such as a widget. It is like the one above, but as nothing else is behind
     * it, it can use the pictures there are. This way it costs next to nothing, however many there are.
     */
    fun words(ink: Int, reads: Float, pane: Pane = Pane.USUAL): Through = { c, v, b, round, _ -> under(c, v, b, round, pane, bound(ink, reads)) }

    /** Draws what is seen through a panel that is part of [v], at [b] there, with these corners as [Glass.Frame] takes them. Whether it could. */
    fun under(c: Canvas, v: View, b: RectF, round: FloatArray, pane: Pane = Pane.USUAL, words: Pair<Boolean, Float>? = null): Boolean {
        val (s, at) = ready(c, v) ?: return false; if (Build.VERSION.SDK_INT < 33 || dull && v !== kept && words == null) return false
        return (if (words == null) programs!!.panel else programs!!.words).draw(s, tone(s), at, v.dp(if (words == null) 16 else 22).toFloat(), v.dp(if (words == null) 30 else 48) * pane.bend, pane.blur) { p ->
            if (words != null) { setFloatUniform("dark", if (words.first) 1f else 0f); setFloatUniform("bound", words.second); setFloatUniform("only", 0f) }
            setFloatUniform("box", b.left, b.top, b.right, b.bottom); setFloatUniform("corners", round); val r = round.max()
            if (round.all { it == r }) c.drawRoundRect(b, r, r, p) else c.drawPath(Path().apply { addRoundRect(b, FloatArray(8) { round[it / 2] }, Path.Direction.CW) }, p)
        }
    }

    /** The same for something small in a shape of its own, which [key] tells from others. */
    fun under(c: Canvas, v: View, b: RectF, shape: Path, key: Any, pane: Pane = Pane.USUAL): Boolean {
        val (s, at) = ready(c, v) ?: return false; if (Build.VERSION.SDK_INT < 33 || dull && v !== kept) return false
        val f = fields.get(key) ?: field(shape, b).also { fields.put(key, it) }
        return programs!!.small.draw(s, tone(s), at, b.width() * .21f, b.width() * .39f * pane.bend, pane.blur) { p ->
            setFloatUniform("box", b.left, b.top, b.right, b.bottom); setInputBuffer("field", BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }); c.drawPath(shape, p)
        }
    }

    /** The same for a picture made of glass. */
    fun under(c: Canvas, v: View, b: RectF, cast: Cast): Boolean {
        val (s, at) = ready(c, v) ?: return false; if (Build.VERSION.SDK_INT < 33 || dull && v !== kept) return false
        return programs!!.small.draw(s, tone(s), at, b.width() * .21f, b.width() * .39f, 1f) { p ->
            setFloatUniform("box", b.left, b.top, b.right, b.bottom); setInputBuffer("field", BitmapShader(cast.field, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
            c.saveLayer(b, null); c.drawRect(b, p); c.drawBitmap(cast.mask, null, b, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); c.restore()
        }
    }

    /**
     * What is seen through something thicker that lies above other things in [root]: the wallpaper with those on it, out of focus.
     * [shape] is what it is cut to, [round] how round the corners of [b] are, as [Glass.Frame] takes them.
     *
     * Paint laid on top would make everything pale. So this makes it only as bright, or as dark, as the words in [ink] need, and all colours stay what
     * they are. Towards the rim, where there are no words, the glass gets clearer and bends more.
     */
    private fun over(c: Canvas, v: View, b: RectF, round: FloatArray, shape: Path, root: LauncherActivity.DragRoot, ink: Int, reads: Float, arrow: Arrow?, pane: Pane): Boolean {
        val (s, at) = ready(c, v) ?: return false; if (Build.VERSION.SDK_INT < 33) return false; val wall = if (pane.blur < .5f) s.sharp else s.soft
        val k = fewer(RIM * pane.blur * v.resources.displayMetrics.density); val m = v.dp(24); val w = ceil((v.width + 2 * m) * k).toInt(); val h = ceil((v.height + 2 * m) * k).toInt(); val me = spot(v); val its = IntArray(2).also(root::getLocationOnScreen)
        val own = layers.getOrPut(v) { Layers() } as Layers; val layer = own.all; layer.setPosition(0, 0, w, h); val to = layer.beginRecording(w, h)
        try {
            to.scale(k, k); to.translate(m.toFloat(), m.toFloat())
            to.drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = tone(s); shader = BitmapShader(wall, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR; setLocalMatrix(android.graphics.Matrix().apply {
                setScale(s.sharp.width / wall.width.toFloat(), s.sharp.height / wall.height.toFloat()); postTranslate(-at[1], -at[2]); postScale(1 / at[0], 1 / at[0]) }) } })
            to.scale(1 / me[2], 1 / me[2]); to.translate(its[0] - me[0], its[1] - me[1]); root.behind(v, to, k)
        } finally { layer.endRecording() }
        val thick = programs!!.thick; bound(ink, reads).let { (dark, bound) -> thick.setFloatUniform("dark", if (dark) 1f else 0f); thick.setFloatUniform("bound", bound) }
        c.save(); c.clipPath(shape); c.translate(-m.toFloat(), -m.toFloat())
        // At an arrow, the rim turns within a few points of the screen, so there it is drawn twice as finely.
        for ((node, blur, rim) in listOf(Triple(own.middle, 13f, 0f), Triple(own.rim, RIM, 1f))) {
            val f = if (rim > 0 && arrow != null) minOf(2 * k, 1f) else k; val nw = ceil(w * f / k).toInt(); val nh = ceil(h * f / k).toInt()
            node.setPosition(0, 0, nw, nh); node.beginRecording(nw, nh).run { scale(f / k, f / k); drawRenderNode(layer) }; node.endRecording(); val r = (blur * pane.blur * f * v.resources.displayMetrics.density).coerceAtLeast(.1f)
            thick.setFloatUniform("only", rim); thick.setFloatUniform("box", (b.left + m) * f, (b.top + m) * f, (b.right + m) * f, (b.bottom + m) * f); thick.setFloatUniform("corners", FloatArray(4) { round[it] * f }); thick.setFloatUniform("rim", v.dp(22) * f); thick.setFloatUniform("depth", v.dp(48) * f * pane.bend)
            thick.setFloatUniform("arrow", ((arrow?.x ?: 0f) + m) * f, ((arrow?.y ?: 0f) + m) * f, (arrow?.tall ?: 0f) * f, if (arrow?.down == true) 1f else -1f)
            node.setRenderEffect(RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(thick, "content"), RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)))
            c.save(); c.scale(1 / f, 1 / f); c.drawRenderNode(node); c.restore()
        }
        c.restore(); return true
    }
    /** Those things drawn once more, and what the middle and the rim of the glass make of them. */
    @RequiresApi(29) private class Layers { val all = RenderNode("behind"); val middle = RenderNode("middle"); val rim = RenderNode("rim") }
    /** For each piece of glass above others. */
    private val layers = WeakHashMap<View, Any>()

    private fun ready(c: Canvas, v: View): Pair<Seen, FloatArray>? {
        if (Build.VERSION.SDK_INT < 33) return null
        // Remembered even if there is nothing to be seen yet, to be told as soon as there is.
        val now = spot(v); glasses[v] = now; val s = instead ?: (live ?: seen)?.takeIf { asked == null } ?: return null; if (away || !c.isHardwareAccelerated) return null
        // What is drawn may be in the middle of a wallpaper that reaches under the bars at the edges, so this takes the whole screen.
        val (w, h) = v.rootView.let { it.width to it.height }; val p = place(w, h, s.sharp.width, s.sharp.height, s.taken, s.stays) ?: return null
        return s to floatArrayOf(p[0] * now[2], now[0] * p[0] + p[1], now[1] * p[0] + p[2])
    }

    /** The programs for the graphics chip: for panels on the wallpaper, for small things of any shape, for panels with a lot written on them, and for those above other things. */
    @RequiresApi(33) private class Programs { val panel = Lens(BOX); val small = Lens(SHAPE); val words = Lens(THICK + BOX.replace("seen(", "thick("), far = true); val thick = RuntimeShader(CONTENT + BEND + THICK + BOX.replace("seen(", "pointed(").let { POINTED + it }) }
    private val programs by lazy { if (Build.VERSION.SDK_INT >= 33) Programs() else null }

    @RequiresApi(33) private class Lens(code: String, private val far: Boolean = false) {
        private val program = RuntimeShader((if (far) PAPER.replace("max(much,", "max(much * .45,") else PAPER) + BEND + code); private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private var of: Seen? = null
        fun draw(s: Seen, tone: ColorFilter?, at: FloatArray, rim: Float, depth: Float, blur: Float, how: RuntimeShader.(Paint) -> Unit): Boolean {
            if (of !== s) {
                fun input(b: Bitmap) = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
                val soft = if (far) s.far else s.soft
                // Behind words even the rim is a little out of focus: borders of the wallpaper that are bent there would look like stains.
                program.setInputShader("sharp", if (far) input(s.soft).apply { setLocalMatrix(android.graphics.Matrix().apply { setScale(s.sharp.width / s.soft.width.toFloat(), s.sharp.height / s.soft.height.toFloat()) }) } else input(s.sharp)); program.setInputShader("soft", input(soft)); program.setInputShader("veil", input(s.far)); program.setFloatUniform("less", s.far.width / s.sharp.width.toFloat(), s.far.height / s.sharp.height.toFloat()); program.setFloatUniform("smaller", soft.width / s.sharp.width.toFloat(), soft.height / s.sharp.height.toFloat()); of = s
            }
            program.setFloatUniform("place", at); program.setFloatUniform("rim", rim); program.setFloatUniform("depth", depth)
            // Less than usual: some of it as it is. More: some of it as seen from a little further on either side, where it is furthest out of focus.
            program.setFloatUniform("keen", (1 - blur).coerceAtLeast(0f)); program.setFloatUniform("haze", (blur - 1).coerceAtLeast(0f)); program.setFloatUniform("apart", (if (far) 12f else 3f) * android.content.res.Resources.getSystem().displayMetrics.density * at[0])
            paint.shader = program; paint.colorFilter = tone; program.how(paint); return true
        }
    }

    private val fields = LruCache<Any, Bitmap>(8)
    /** Which way is out, and how deep inside a point is, as a picture for the graphics chip. */
    private fun field(shape: Path, b: RectF): Bitmap {
        val n = FIELD; val f = Glass.field(Path(shape).apply { offset(-b.left, -b.top); transform(android.graphics.Matrix().apply { setScale(n / b.width(), n / b.height()) }) }, n, n)
        fun part(x: Float) = (x * 255).toInt().coerceIn(0, 255)
        return Bitmap.createBitmap(IntArray(n * n) { i -> Color.rgb(part(f.outX[i] / 2 + .5f), part(f.outY[i] / 2 + .5f), part((f.depth[i] / n + EDGE) / DEEP)) }, n, n, Bitmap.Config.ARGB_8888)
    }

    companion object {
        /** Whether enough of what is behind glass of this [color] is seen for it to matter how. */
        fun shows(color: Int) = Color.alpha(color) in 1..0xB0
        /** How far out of focus the rim of a panel is, in dp. */ private const val RIM = 8f
        /** How large something has to be worked out that is [r] points of the screen out of focus. All of them would show nothing more, and take many times as long. */
        fun fewer(r: Float) = if (r >= 14) .25f else if (r >= 5) .5f else 1f
        /** For a wallpaper that is this large. It is out of focus by as much as [soften] does it: three times the mean of so many points is this wide a blur. */
        @RequiresApi(33) internal fun mirror(b: Backdrop, w: Int, h: Int): Mirror = b.app.resources.displayMetrics.density.let { Mirror(w, h, SOFT * it * BLUR, FAR * it * BLUR) }
        private const val BLUR = 1.7f
        private const val SMALLER = 4; /** How far out of focus, in dp. */ private const val SOFT = 2.5f; private const val FAR = 11f
        private const val FIELD = Cast.FIELD; private const val DEEP = Cast.DEEP; private const val EDGE = Cast.EDGE
        /** How much larger than the screen Android has the wallpaper at rest. Phones may have a number of their own. */
        private val LARGEST by lazy { number("config_wallpaperMaxScale", 1f) }
        /** How much Android dims a wallpaper that it dims. The same goes for this. */
        private val DIM by lazy { number("config_wallpaperDimAmount", 0f).coerceIn(0f, 1f) }
        /** Whether this only counts as dark once it is dimmed. Android goes by the light of all of it, on average, and picks single points for that. */
        private fun sways(p: Bitmap): Boolean {
            val k = sqrt(SAMPLE.toDouble() * SAMPLE / (p.width.toDouble() * p.height)).coerceAtMost(1.0); val small = p.scale((p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), filter = false)
            val all = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }; val veil = Color.argb((255 * DIM).toInt(), 0, 0, 0)
            return all.sumOf(ColorUtils::calculateLuminance) / all.size >= DARK && all.sumOf { ColorUtils.calculateLuminance(ColorUtils.compositeColors(veil, it)) } / all.size < DARK
        }
        private const val SAMPLE = 112; private const val DARK = .3f
        private fun number(name: String, otherwise: Float): Float {
            @Suppress("DiscouragedApi") val id = Resources.getSystem().getIdentifier(name, "dimen", "android")
            return try { if (id != 0 && Build.VERSION.SDK_INT >= 29) Resources.getSystem().getFloat(id) else otherwise } catch (_: Resources.NotFoundException) { otherwise }
        }

        private const val BOX = """
            uniform float4 box; uniform float4 corners;
            half4 main(float2 p) {
                float2 h = (box.zw - box.xy) * .5; float2 q = p - (box.xy + box.zw) * .5; float least = min(h.x, h.y);
                float r = min(q.y < 0. ? (q.x < 0. ? corners.x : corners.y) : (q.x < 0. ? corners.w : corners.z), least);
                float2 a = abs(q) - h + r; float d = r - length(max(a, 0.)) - min(max(a.x, a.y), 0.);
                // Rounder than the outline itself, so that there is no crease where two sides meet.
                float2 b = max(abs(q) - h + min(max(r, rim * 1.2), least), 0.); float l = length(b);
                return seen(p, l > .001 ? b / l * sign(q) : float2(0.), d);
            }
        """
        /** The same with an arrow on one side, which is one piece with the rest: there is no rim between them. */
        private const val POINTED = """
            uniform float4 arrow;
            half4 pointed(float2 p, float2 way, float d) {
                if (arrow.z <= 0.) return thick(p, way, d);
                float2 t = float2(p.x - arrow.x, (arrow.y - p.y) * arrow.w); float e = min((t.y - abs(t.x)) * .7071, arrow.z * 2.25 - t.y); float k = arrow.z * .5;
                float much = clamp(.5 + .5 * (e - d) / k, 0., 1.); float2 side = normalize(float2(clamp(t.x / max(t.y * .6, 1.), -1., 1.), arrow.w));
                return thick(p, mix(way, side, much), mix(d, e, much) + k * much * (1. - much));
            }
        """
        private const val SHAPE = """
            uniform float4 box; uniform shader field;
            half4 main(float2 p) {
                float2 size = box.zw - box.xy; half4 f = field.eval((p - box.xy) / size * $FIELD.);
                float2 way = float2(f.rg) * 2. - 1.;
                return seen(p, way / max(length(way), .2), (float(f.b) * $DEEP - $EDGE) * size.x);
            }
        """
        /** What is behind a point of the glass. [much]: how much in focus. */
        private const val PAPER = """
            uniform shader sharp; uniform shader soft; uniform shader veil; uniform float2 smaller; uniform float2 less; uniform float3 place; uniform float keen; uniform float haze; uniform float apart;
            half3 behind(float2 p, half much) {
                float2 at = p * place.x + place.yz; half3 blurred = soft.eval(at * smaller).rgb;
                if (haze > 0.) {
                    float2 a = float2(apart, apart); float2 b = float2(apart, -apart);
                    blurred = mix(blurred, (veil.eval((at + a) * less).rgb + veil.eval((at - a) * less).rgb + veil.eval((at + b) * less).rgb + veil.eval((at - b) * less).rgb) * .25, half(haze));
                }
                half clear = max(much, half(keen)); return clear > 0. ? mix(blurred, sharp.eval(at).rgb, clear) : blurred;
            }
        """
        private const val CONTENT = """
            uniform shader content;
            half3 behind(float2 p, half much) { return content.eval(p).rgb; }
        """
        /**
         * What is seen, as bright or as dark as words need it: [bound] is how bright it is at least under [dark] ones, or else at most. What is far
         * enough from that changes little, and all of it keeps its hue. [only] the rim is drawn over the rest, which is further out of focus.
         */
        private const val THICK = """
            uniform float dark; uniform float bound; uniform float only;
            half4 thick(float2 p, float2 way, float d) {
                float u = 1. - clamp(d / rim, 0., 1.); float part = only > .5 ? smoothstep(.12, .7, u) : 1.; if (part <= 0.) return half4(0.);
                float3 c = float3(seen(p, way, d).rgb); c *= c; float y = dot(c, float3(.2126, .7152, .0722));
                float to = dark > .5 ? min(sqrt(sqrt(y * y * y * y + bound * bound * bound * bound)), 1.) : y / sqrt(1. + y * y / (bound * bound));
                // The rim is clear.
                to = mix(to, y, .55 * u * u) * (1. - dark * pow(u, 6.) * (.2 + .16 * dot(way, float2(.45, .9))));
                float3 o = to + (c - y) * clamp(to / max(y, .001), .7, 1.3);
                float most = max(o.r, max(o.g, o.b)); float least = min(o.r, min(o.g, o.b)); float fit = 1.;
                if (most > 1.) fit = (1. - to) / (most - to); if (least < 0.) fit = min(fit, to / (to - least));
                return half4(half3(sqrt(clamp(to + (o - to) * fit, 0., 1.))), 1.) * half(part);
            }
        """
        /** Light that goes in at the rim is bent as by a rounded piece of glass that is [depth] thick, each colour a little differently. */
        private const val BEND = """
            uniform float rim; uniform float depth;
            half4 seen(float2 p, float2 way, float d) {
                float u = 1. - clamp(d / rim, .002, 1.); half3 c;
                if (u > 0.) {
                    float h = pow(max(1. - u * u * u * u, 1e-4), .25); float k = u * u * u / max(h * h * h, 1.25e-4);
                    float r = k / sqrt(1. + k * k) / 1.5; float t = r / sqrt(1. - r * r);
                    float2 s = way * depth * (.35 + .65 * h) * (k - t) / (1. + k * t); half m = half(min(u * 1.6, .9) * (1. - .7 * smoothstep(.8, 1., u)));
                    c = half3(behind(p - s * .95, m).r, behind(p - s, m).g, behind(p - s * 1.05, m).b);
                } else c = behind(p, 0.);
                half g = dot(c, half3(.3, .59, .11)); return half4(clamp(g + (c - g) * 1.2, 0., 1.), 1.);
            }
        """
    }
}
