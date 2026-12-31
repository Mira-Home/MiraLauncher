package app.miralauncher.settings

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.PageEffects
import app.miralauncher.ui.PageIndicator
import app.miralauncher.ui.Tabs
import app.miralauncher.ui.dp
import app.miralauncher.ui.folderPose
import app.miralauncher.ui.rtl
import kotlin.math.hypot

/** A small phone with the user's own icons, on which one of the animations plays over and over. That says more than its name. */
@SuppressLint("ViewConstructor")
internal class Motion(c: Context, private val kind: Kind, private val name: String) : ViewGroup(c) {
    enum class Kind { PAGES, DRAWER, FOLDER, APP }

    private val app = App.of(c); private val look = Look(c, app.prefs)
    private val icons = app.sampleApps().map { small(app.icons.of(it)) }
    private val rtlSign = if (resources.configuration.layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1

    /** What lies on the wallpaper, and what comes to lie on that. */
    private val under = Part(HOME); private val over = Part(when (kind) { Kind.PAGES -> NEXT; Kind.DRAWER -> DRAWER; Kind.FOLDER -> FOLDER; Kind.APP -> WINDOW })
    private var clock: ValueAnimator? = null

    init {
        minimumWidth = dp(76); minimumHeight = dp(133); addView(under); addView(over); setWillNotDraw(false)
        clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(11).toFloat()) }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t; under.layout(0, 0, w, h)
        if (kind == Kind.FOLDER) over.layout(w / 8, h * 3 / 10, w - w / 8, h * 7 / 10) else over.layout(0, 0, w, h)
        show(at)
    }

    private val sky = Paint()
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { sky.shader = LinearGradient(0f, 0f, w * .4f, h.toFloat(), 0xFF3B4371.toInt(), 0xFF8A6F9E.toInt(), Shader.TileMode.CLAMP) }
    override fun onDraw(c: Canvas) = c.drawPaint(sky)

    // ---- Time -------------------------------------------------------------------------------------------------------

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        clock = play(2, ::show)
    }
    override fun onDetachedFromWindow() { clock?.cancel(); clock = null; super.onDetachedFromWindow() }

    private var at = 0f
    /** Puts everything where it is at a time, counted in rounds. Pages take turns, so for them a second round differs from the first. */
    fun show(time: Float) {
        at = time; if (width == 0) return
        val now = time % 1; val t = ((now - START) / (END - START)).coerceIn(0f, 1f); val gone = ((now - BACK) / (1 - BACK)).coerceIn(0f, 1f)
        when (kind) {
            Kind.PAGES -> { val p = SOFT.getInterpolation(t); val (a, b) = if (time % 2 < 1) under to over else over to under; page(a, -p); page(b, 1 - p) }
            Kind.DRAWER -> { over.alpha = 1f; drawer(t); if (gone > 0) over.alpha = 1 - gone }
            Kind.FOLDER -> folder(if (gone > 0) 1 - gone else t)
            Kind.APP -> { under.scaleY = 1f; under.alpha = 1f; over.alpha = 1f; window(t); if (gone > 0) { under.scaleY = 1f; under.alpha = 1f; over.alpha = 1 - gone } }
        }
    }

    /** From afar everything would look flat, and this phone is much smaller than a real one. */
    private fun near(v: View) { v.cameraDistance = resources.displayMetrics.run { density * 9000 * width / minOf(widthPixels, heightPixels) } }

    private fun page(v: View, d: Float) { val on = d > -1 && d < 1; v.visibility = if (on) VISIBLE else INVISIBLE; if (on) { PageEffects.apply(name, v, rtlSign * d, width.toFloat()); near(v) } }

    private fun drawer(t: Float) {
        val e = if (name == "SLIDE") QUICK.getInterpolation(t) else EVEN.getInterpolation(t); over.visibility = if (if (name == "NONE") t >= .5f else t > 0) VISIBLE else INVISIBLE
        when (name) {
            "SLIDE" -> { over.translationY = height * .5f * (1 - e); over.alpha = e }
            "FADE" -> over.alpha = e
            "ZOOM" -> { over.alpha = e; over.scaleX = .85f + .15f * e; over.scaleY = over.scaleX }
            "CIRCLE" -> over.cut = if (t < 1) Path().apply { addCircle(width / 2f, height.toFloat(), hypot(width.toFloat(), height.toFloat()) * e, Path.Direction.CW) } else null
        }
    }

    private fun folder(t: Float) {
        val going = t < 1 && at % 1 > BACK; val from = under.spot(OPENED); val px = from.centerX() - over.left; val py = from.centerY() - over.top
        val e = if (going) t else (if (name == "POP") OVER else SOFT).getInterpolation(t)
        over.visibility = if (if (name == "NONE") t >= .5f && !going else t > 0) VISIBLE else INVISIBLE
        over.alpha = if (name == "FADE" || name == "SLIDE") e.coerceIn(0f, 1f) else (e * 3).coerceIn(0f, 1f)
        folderPose(name, over, e, px, py, from.width() / over.width, 0f, height * .16f); if (name == "FLIP") near(over)
        if (name == "CIRCLE") over.cut = if (e >= 1) null else Path().apply {
            addCircle(px, py, hypot(maxOf(px, over.width - px), maxOf(py, over.height - py)) * e.coerceAtLeast(0f), Path.Direction.CW)
        }
    }

    /** Android draws these, all but the first of them as it is told. */
    private fun window(t: Float) {
        val e = EVEN.getInterpolation(t); val from = under.spot(OPENED); val w = width.toFloat(); val h = height.toFloat()
        over.visibility = if (when (name) { "SYSTEM" -> false; "NONE" -> t >= .5f; else -> t > 0 }) VISIBLE else INVISIBLE
        fun part(r: RectF) = if (t >= 1) null else Path().apply { addRect(r.left * (1 - e), r.top * (1 - e), r.right + (w - r.right) * e, r.bottom + (h - r.bottom) * e, Path.Direction.CW) }
        when (name) {
            "SLIDE_LEFT" -> over.translationX = w * (1 - e)
            "SLIDE_UP" -> over.translationY = h * (1 - e)
            "FADE" -> { over.alpha = e; under.alpha = 1 - e }
            "REVEAL" -> over.cut = part(from)
            "CIRCLE" -> over.cut = part(RectF(from.centerX(), from.centerY(), from.centerX(), from.centerY()))
            "SCALE" -> { over.pivotX = 0f; over.pivotY = 0f; over.translationX = from.left * (1 - e); over.translationY = from.top * (1 - e); over.scaleX = (from.width() + (w - from.width()) * e) / w; over.scaleY = (from.height() + (h - from.height()) * e) / h; over.alpha = (2 * t).coerceAtMost(1f) }
            // As the screens of old: one closes to a line, and out of that comes the next.
            "BLINK" -> { under.scaleY = (1 - 3 * t).coerceAtLeast(0f); over.scaleY = EVEN.getInterpolation(((t - 1 / 3f) * 1.5f).coerceIn(0f, 1f)) }
        }
    }

    /** One that is drawn once and then only moved. */
    private inner class Part(private val what: Int) : View(context) {
        /** All of it that is to be seen, if that is not everything. */
        var cut: Path? = null; set(v) { if (v != null || field != null) { field = v; invalidate() } }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val cell get() = this@Motion.width / 3f; private val side get() = small(1f)
        private fun small(k: Float) = this@Motion.width * .22f * k

        /** Where the icon at a place on the home screen is. */
        fun spot(i: Int): RectF { val x = cell * (i % 3 + .5f); val y = this@Motion.height * .16f + (i / 3) * cell * 1.15f; return RectF(x - side / 2, y - side / 2, x + side / 2, y + side / 2) }

        private fun Canvas.icon(i: Int, r: RectF) { if (icons.isNotEmpty()) drawBitmap(icons[i % icons.size], null, r, paint) }
        private fun Canvas.bar(l: Float, t: Float, r: Float, b: Float, color: Int, round: Float) { paint.color = color; drawRoundRect(l, t, r, b, round, round, paint); paint.color = -1 }

        private fun Canvas.folder(r: RectF) {
            val s = r.width(); bar(r.left, r.top, r.right, r.bottom, 0x8CFFFFFF.toInt(), s * .3f)
            for (i in 0..3) { val x = r.left + s * (.14f + .4f * (i % 2)); val y = r.top + s * (.14f + .4f * (i / 2)); icon(i, RectF(x, y, x + s * .32f, y + s * .32f)) }
        }

        override fun draw(c: Canvas) { val p = cut; if (p == null) super.draw(c) else { c.save(); c.clipPath(p); super.draw(c); c.restore() } }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val gap = w * .08f
            when (what) {
                HOME -> { for (i in 0..8) if (kind == Kind.FOLDER && i == OPENED) c.folder(spot(i)) else c.icon(i, spot(i)); dock(c) }
                NEXT -> { c.bar(gap, h * .07f, w - gap, h * .29f, 0xD9FFFFFF.toInt(), w * .08f); for (i in 3..8) c.icon(i + 4, spot(i)); dock(c) }
                DRAWER -> {
                    val ground = ColorUtils.setAlphaComponent(look.drawer, maxOf(android.graphics.Color.alpha(look.drawer), 225)); c.drawColor(ground)
                    val ink = if (ColorUtils.calculateLuminance(ground) > .4) 0x33000000 else 0x4DFFFFFF; c.bar(gap, h * .05f, w - gap, h * .13f, ink, h)
                    val s = w * .16f; for (i in 0..19) { val x = w / 4 * (i % 4 + .5f); val y = h * .24f + (i / 4) * h * .16f; c.icon(i, RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2)) }
                }
                FOLDER -> {
                    val ground = ColorUtils.setAlphaComponent(look.folder, maxOf(android.graphics.Color.alpha(look.folder), 235)); c.bar(0f, 0f, w, h, ground, w * .14f)
                    val s = w * .24f; for (i in 0..5) { val x = w / 3 * (i % 3 + .5f); val y = h * (if (i < 3) .3f else .7f); c.icon(i, RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2)) }
                }
                else -> { // the app whose icon it came from
                    c.drawColor(0xFFF7F5F2.toInt()); c.bar(0f, 0f, w, h * .16f, 0xFFE08A3C.toInt(), 0f)
                    for (i in 0..4) c.bar(gap, h * (.26f + i * .13f), w * (if (i % 2 == 0) .86f else .64f), h * (.32f + i * .13f), 0x33000000, h)
                }
            }
        }
        /** The dock moves with the page here, as there is not much else to see on so small a phone. */
        private fun dock(c: Canvas) { val r = spot(0); for (i in 0..2) c.icon(i + 1, RectF(r).apply { offset(cell * i, this@Motion.height * .7f) }) }
    }

    companion object {
        /** So many rounds, over and over. Whoever has animations turned off sees where it would be on its way. */
        internal fun play(rounds: Int, show: (Float) -> Unit): ValueAnimator? {
            if (!ValueAnimator.areAnimatorsEnabled()) { show(START + (END - START) * .3f); return null }
            return ValueAnimator.ofFloat(0f, rounds.toFloat()).apply { duration = rounds * ROUND; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); addUpdateListener { show(it.animatedValue as Float) }; start() }
        }
        private const val HOME = 0; private const val NEXT = 1; private const val DRAWER = 2; private const val FOLDER = 3; private const val WINDOW = 4
        /** The icon that things come out of. */
        private const val OPENED = 5
        /** How long a round takes, and when in it things move: slower than on the real screen, as it is so small. */
        private const val ROUND = 2400L; const val START = .25f; const val END = .55f; const val BACK = .92f
        internal val SOFT: Interpolator = DecelerateInterpolator(1.8f); private val QUICK: Interpolator = DecelerateInterpolator(2f); private val EVEN: Interpolator = AccelerateDecelerateInterpolator(); private val OVER: Interpolator = OvershootInterpolator(2.2f)
    }
}

/** An icon for one of the small phones. In steps, as one large step would leave out much of the picture. */
private fun View.small(b: Bitmap): Bitmap {
    val want = dp(24); var x = b; while (x.width >= 2 * want) x = createBitmap(x.width / 2, x.height / 2).also { to -> Canvas(to).drawBitmap(x, null, RectF(0f, 0f, to.width.toFloat(), to.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)) }
    return x
}

/** The lower end of a home screen on which pages are turned, with a page indicator as large as the real one. */
@SuppressLint("ViewConstructor")
internal class Turning(c: Context, private val style: String, color: Int) : View(c) {
    private val app = App.of(c); private val icons = app.sampleApps().map { small(app.icons.of(it)) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }; private val sky = Paint()
    private var clock: ValueAnimator? = null

    init {
        // Two fit next to each other in a question, however narrow the screen.
        minimumWidth = dp(((resources.configuration.screenWidthDp * .84f - 32) / 2 - 16).coerceIn(76f, 120f)); minimumHeight = dp(88)
        clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(11).toFloat()) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); clock = Motion.play(2 * (PAGES - 1), ::show) }
    override fun onDetachedFromWindow() { clock?.cancel(); clock = null; super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { sky.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF4A4C7B.toInt(), 0xFF8A6F9E.toInt(), Shader.TileMode.CLAMP) }

    private var pos = 0f
    /** Turns a page each round, to the last one and back again. */
    fun show(time: Float) {
        val t = Motion.SOFT.getInterpolation(((time % 1 - Motion.START) / (Motion.END - Motion.START)).coerceIn(0f, 1f)); val at = time.toInt() % (2 * (PAGES - 1)) + t
        pos = if (at <= PAGES - 1) at else 2 * (PAGES - 1) - at; invalidate()
    }

    override fun onDraw(c: Canvas) {
        c.drawPaint(sky); val w = width.toFloat(); val s = minOf(dp(26).toFloat(), w * .22f)
        fun row(first: Int, left: Float, y: Float) { if (icons.isNotEmpty()) for (i in 0..2) { val x = left + w * (i + .5f) / 3; c.drawBitmap(icons[(first + i) % icons.size], null, RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2), paint) } }
        for (i in 0 until PAGES) { val d = i - pos; if (d > -1 && d < 1) row(3 * i + 3, if (rtl) -d * w else d * w, height * .24f) }
        row(0, 0f, height * .78f); PageIndicator.draw(c, this, style, mark, PAGES, pos, height * .51f)
    }

    private companion object { const val PAGES = 3 }
}

/** The drawer with two tabs in this [style], going from one to the other. [at]: where they are, which takes the whole of it to show. */
@SuppressLint("ViewConstructor")
internal class Tabbing(c: Context, private val style: String, private val at: String? = null) : View(c) {
    private val app = App.of(c); private val icons = app.sampleApps().map { small(app.icons.of(it)) }; private val look = Look(c, app.prefs); private val ground = look.seen(look.drawer)
    private val tabs = listOf(R.string.apps, R.string.menu_widgets).map { Tabs.Tab(c, c.str(it), style, ground, Shades.accent(c, ground), look) }
    private val strip = android.widget.LinearLayout(c).apply { layoutDirection = resources.configuration.layoutDirection; tabs.forEach { addView(it, android.widget.LinearLayout.LayoutParams(-2, dp(44))) } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private var clock: ValueAnimator? = null; private val low = (at ?: app.prefs[P.drawerTabPosition]) != "TOP"; private val rows = if (at == null) 1 else 3
    init {
        minimumWidth = dp(((resources.configuration.screenWidthDp * .84f - 32) / 2 - 16).coerceIn(76f, 132f)); minimumHeight = dp(if (at == null) 80 else 148); show(0f)
        clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(12).toFloat()) }
        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED).let { strip.measure(it, it) }; strip.layout(0, 0, strip.measuredWidth, strip.measuredHeight)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); clock = Motion.play(2, ::show) }
    override fun onDetachedFromWindow() { clock?.cancel(); clock = null; super.onDetachedFromWindow() }

    private var pos = 0f
    fun show(time: Float) {
        val t = Motion.SOFT.getInterpolation(((time % 1 - Motion.START) / (Motion.END - Motion.START)).coerceIn(0f, 1f)); pos = if (time.toInt() % 2 == 0) t else 1 - t
        tabs.forEachIndexed { i, v -> v.isNow(i == if (pos < .5f) 0 else 1) }; invalidate()
    }
    override fun onDraw(c: Canvas) {
        c.drawColor(ground); val w = width.toFloat(); val h = height.toFloat(); val k = minOf(.82f, w * .94f / strip.width); val high = strip.height * k; val s = minOf(dp(24).toFloat(), w * .2f)
        for (page in 0..1) { val d = page - pos; if (icons.isNotEmpty() && d > -1 && d < 1) for (n in 0 until 3 * rows) {
            val x = (if (layoutDirection == LAYOUT_DIRECTION_RTL) -d else d) * w + w * (n % 3 + .5f) / 3; val y = (if (low) 0f else high) + (h - high) * (n / 3 + .5f) / rows
            c.drawBitmap(icons[(3 * page + n) % icons.size], null, RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2), paint) } }
        c.save(); c.translate((w - strip.width * k) / 2, if (low) h - high else 0f); c.scale(k, k); strip.draw(c); c.restore()
    }
}

/** A phone on its side with the dock at one of its edges. */
@SuppressLint("ViewConstructor")
internal class OnItsSide(c: Context, private val dock: String) : View(c) {
    private val app = App.of(c); private val icons = app.sampleApps().map(app.icons::of); private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    init { minimumWidth = dp(72); minimumHeight = dp(40); clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(7).toFloat()) } }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val deep = h * .27f; val s = h * .17f
        paint.shader = LinearGradient(0f, 0f, w, h * .6f, 0xFF3B4371.toInt(), 0xFF8A6F9E.toInt(), Shader.TileMode.CLAMP); c.drawPaint(paint); paint.shader = null
        val bar = when (dock) { "LEFT" -> RectF(0f, 0f, deep, h); "BOTTOM" -> RectF(0f, h - deep, w, h); else -> RectF(w - deep, 0f, w, h) }
        paint.color = 0x59FFFFFF; c.drawRect(bar, paint); paint.color = -1; var n = 0
        /** So many in an area, evenly spread. */
        fun lay(r: RectF, cols: Int, rows: Int) { if (icons.isNotEmpty()) for (y in 0 until rows) for (x in 0 until cols) { val cx = r.left + r.width() * (x + .5f) / cols; val cy = r.top + r.height() * (y + .5f) / rows; c.drawBitmap(icons[n++ % icons.size], null, RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2), paint) } }
        if (bar.height() == h) { lay(bar, 1, 4); lay(RectF(if (dock == "LEFT") deep else 0f, 0f, if (dock == "LEFT") w else w - deep, h).apply { inset(w * .03f, h * .06f) }, 5, 3) }
        else { lay(bar, 6, 1); lay(RectF(0f, 0f, w, h - deep).apply { inset(w * .03f, h * .05f) }, 6, 2) }
    }
}
