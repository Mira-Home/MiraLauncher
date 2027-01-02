package app.miralauncher.ui

import androidx.core.animation.doOnEnd
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import androidx.core.view.doOnPreDraw
import app.miralauncher.icons.Pane
import app.miralauncher.icons.Glass
import app.miralauncher.apps.AppEntry
import app.miralauncher.icons.Depth
import app.miralauncher.icons.Sway
import app.miralauncher.App
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import app.miralauncher.icons.IconShapes
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.Seat
import kotlin.math.abs

class BadgeLook(val style: String, val position: String, val scale: Float, val color: Int, /** 1 is a circle, 0 a square. */ val round: Float = 1f, val outline: Boolean = false, /** For numbers and plain icons. */ val text: Int = Look.textOn(color), val line: Int = text, /** How thick the outline is: 1 is a thin line. */ val thick: Float = 1f) {
    companion object {
        /** As the user wants them, on an app with this [icon]. */
        fun of(p: Prefs, icon: Bitmap?): BadgeLook {
            val color = (if (p[P.badgeAutoColor]) icon?.let(::dominant) else null) ?: p[P.badgeColor]; val on = Look.textOn(color)
            return BadgeLook(p[P.badgeStyle], p[P.badgePosition], p[P.badgeSize] / 100f, color, p[P.badgeRadius] / 100f, p[P.badgeOutline], p[P.badgeText].takeIf { it != 0 } ?: on, p[P.badgeLine].takeIf { it != 0 } ?: on, p[P.badgeLineWidth] / 100f)
        }

        /** The most saturated colour of the icon, for a badge that matches it. */
        private fun dominant(b: Bitmap): Int? {
            val hsv = FloatArray(3); var best: Int? = null; var score = .35f
            for (y in b.height / 8 until b.height step b.height / 8) for (x in b.width / 8 until b.width step b.width / 8) {
                val c = b.getPixel(x, y)
                if (Color.alpha(c) < 200) continue
                Color.colorToHSV(c, hsv)
                if (hsv[1] * hsv[2] > score) { score = hsv[1] * hsv[2]; best = c }
            }
            return best
        }
    }
}
class FolderLook(val preview: String, val shape: String, val color: Int, val outline: Boolean = false, val glass: Pane? = null, /** How thick the outline is: 1 is a thin line. */ private val line: Float = 1f, /** Whether its shape cuts off what is in it. */ val keeps: Boolean = true, /** The color of the outline. */ val edge: Int = OUTLINE) {
    /**
     * That of a folder in the preview of this one: the same, but it has to stand out from it. A colour that lets something through does, as there is
     * twice as much of it. An outline that is made as small as the folder would hardly be seen.
     */
    val inner by lazy {
        val same = glass != null || Color.alpha(color) < 230 || outline && ColorUtils.calculateContrast(ColorUtils.compositeColors(edge, color or Color.BLACK), color or Color.BLACK) > 1.3
        FolderLook(preview, shape, if (same) color else ColorUtils.blendARGB(color, Look.textOn(color), .14f), outline, glass, line * 2, keeps, edge)
    }
    fun colored(color: Int) = FolderLook(preview, shape, color, outline, glass, line, keeps, edge)
    fun line(c: Context) = c.dp(1) * line
    companion object { const val OUTLINE = 0x80FFFFFF.toInt() }
}

/** Draws an app, shortcut or folder: icon, label and badge. */
@SuppressLint("ViewConstructor")
class IconView(context: Context, val style: CellStyle, private val horizontal: Boolean = false) : View(context) {
    var icon: Bitmap? = null; set(v) { field = v; invalidate() }
    var label: String = ""; set(v) { field = v; contentDescription = v; text = null; long = null; invalidate(); together() }
    var faded = false
    /** Only the icon, as large as there is room for. */
    var alone = false
    /** When set, this is a folder and these are its first icons. */
    var folder: List<Bitmap>? = null; set(v) { field = v; art = null; invalidate() }
    /** Fetches [folder] anew, as folders inside of it are drawn once for all. */
    var refill: (() -> List<Bitmap>)? = null
    /** All that can be seen on those folders inside. */
    var inside: Set<Bitmap> = emptySet()
    /** Some pictures show something else now, such as a later time. Nothing is done where they cannot be seen. */
    fun moved(which: Set<Bitmap>) {
        if (icon != null) { if (icon in which) invalidate() }
        else if (which.any { it in inside }) refill?.let { folder = it() }
        else if (folder.orEmpty().any { it in which }) { art = null; invalidate() }
    }
    /** Which of [all] can be seen on it. */
    fun shown(all: Set<Bitmap>): Set<Bitmap> = icon?.let { if (it in all) setOf(it) else emptySet() } ?: folder.orEmpty().filterTo(HashSet()) { it in all }
    var folderLook: FolderLook? = null; set(v) { field = v; art = null; invalidate() }
    /** The arranged icons of a folder, before they are cut to its shape. */
    private var art: Bitmap? = null
    var badge: Int = 0
    var badgeIcon: Drawable? = null
    var badgeLook: BadgeLook? = null
    var onSwipeUp: (() -> Unit)? = null
    var onSwipeDown: (() -> Unit)? = null
    /** Springs back after a tap, rather than only shrinking while held. */
    var bounces = false
    /** How far the icon has moved in the direction of a swipe on it. */
    private var nudge = 0f
    private var press = 1f
    private var pressing: android.animation.ValueAnimator? = null

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isPressed != pressed) { pressed = isPressed; pulse() }
        val to = if (isPressed) (if (bounces) .84f else .92f) else 1f
        if (!bounces) { press = to; invalidate(); return }
        if (pressing?.isRunning == true && target == to || press == to) return
        target = to; pressing?.cancel()
        pressing = android.animation.ValueAnimator.ofFloat(press, to).apply {
            duration = if (isPressed) 110 else 360
            interpolator = if (isPressed) android.view.animation.DecelerateInterpolator() else android.view.animation.OvershootInterpolator(3.2f)
            addUpdateListener { press = it.animatedValue as Float; invalidate() }; start()
        }
    }
    private var target = 1f

    /** The app that this is the icon of, if its layers are to stand out from each other while it is held. */
    var pulses: AppEntry? = null
    /** The icon that the user chose for it here alone. */
    var own: ByteArray? = null
    private var pressed = false
    /** Its layers while they move. */
    var sway: Sway? = null; set(v) { field = v; invalidate() }
    private fun pulse() {
        val e = pulses ?: return; val i = icon ?: return
        if (!pressed) { sway?.run { held = false; swell(false) }; return }
        fun up(d: Depth) { var mine: Sway? = null; sway = Sway(this, d) { if (sway === mine) sway = null }.also { mine = it; it.held = pressed; if (pressed) it.swell(true) else it.land() } }
        sway?.let { it.held = true; it.swell(true); return }
        App.of(context).icons.depth(e, i, own) { d -> if (d != null && icon === i && sway == null && isAttachedToWindow) up(d) }
    }

    /** Draws it as it is when nothing touches it, even if it still springs back from a finger. Without its name, which would cover other names. [on]: what shows it for now, or null if that is a picture, on which a clock's hand for the seconds would stand still. */
    fun drawAtRest(c: Canvas, on: View? = null, /** Its layers, if they move there. */ layers: Sway? = null) { val p = press; given = layers; val n = nudge; press = 1f; nudge = 0f; unnamed = true; host = on; draw(c); press = p; nudge = n; unnamed = false; host = this; given = null }
    private var given: Sway? = null
    private var unnamed = false
    private var host: View? = this
    /** The hand for the seconds of a clock, which goes on by itself. */
    private fun hand(i: Bitmap, c: Canvas, b: RectF) { host?.let { App.of(context).icons.turning.draw(it, i, c, b, paint) } }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) App.of(context).icons.turning.look() }

    /** The folder that this takes the place of, as it looked, where in it this was, and how far it has come from there. */
    private var before: IconView? = null
    private var spot = FolderShape.Spot(.5f, .5f, .5f)
    var out = 1f; private set
    /** Grows out of [folder], of which it was the last thing, while that opens up and fades. */
    fun leave(folder: IconView, from: FolderShape.Spot, ms: Long) {
        if (ms <= 0) return
        before = folder; spot = from; out = 0f
        // The first frame can take long after everything was laid out anew, and would swallow most of it.
        doOnPreDraw { post { android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms; interpolator = android.view.animation.PathInterpolator(.35f, 0f, .2f, 1f)
            addUpdateListener { out = it.animatedValue as Float; invalidate() }; doOnEnd { out = 1f; before = null; invalidate() }; start()
        } } }
    }
    private fun drawBefore(c: Canvas, b: RectF) {
        val f = before ?: return; val n = b.width().toInt().coerceAtLeast(1); if (f.width != n) f.layout(0, 0, n, n)
        val fade = 1 - (out * 1.25f).coerceAtMost(1f); if (fade <= 0) return; val k = 1 + .18f * out; val m = b.width() * .1f
        c.save(); c.scale(k, k, b.centerX(), b.centerY()); c.saveLayerAlpha(b.left - m, b.top - m, b.right + m, b.bottom + m, (255 * fade).toInt())
        c.translate(b.left, b.top); f.drawAtRest(c); c.restore(); c.restore()
    }

    /** How far it has opened up for something that is held over it, from 0 to 1. */
    var open = 0f; private set
    private var opening: android.animation.ValueAnimator? = null
    private var ring = "CIRCLE"
    /** Shows that what is held over this would be put into it, or into a folder of this [shape] with it. */
    fun open(on: Boolean, shape: String, ms: Long) {
        ring = if (shape == "NONE") "CIRCLE" else shape; opening?.cancel()
        opening = android.animation.ValueAnimator.ofFloat(open, if (on) 1f else 0f).apply { duration = ms; interpolator = android.view.animation.DecelerateInterpolator(); addUpdateListener { open = it.animatedValue as Float; invalidate() }; start() }
    }
    /** In the colour of the names, as that is one that can be seen here. */
    private fun drawRing(c: Canvas, b: RectF) {
        val w = dp(5) / 2f; val cx = b.centerX(); val cy = b.centerY()
        val r = (b.width() * (.46f + .13f * open)).coerceAtMost(minOf(minOf(cx, width - cx), minOf(cy, height - cy)) - w / 2).coerceAtLeast(1f)
        val path = IconShapes.path(ring, 2 * r).apply { offset(cx - r, cy - r) }; val a = Color.alpha(style.color) * open
        rim.style = Paint.Style.FILL; rim.color = ColorUtils.setAlphaComponent(style.color, (a * .3f).toInt()); c.drawPath(path, rim)
        rim.style = Paint.Style.STROKE; rim.strokeWidth = w; rim.color = ColorUtils.setAlphaComponent(style.color, a.toInt()); c.drawPath(path, rim)
    }
    private val rim by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).also {
        it.textSize = style.textPx; it.color = style.color; it.typeface = style.font
        if (style.glow) it.setShadowLayer(dp(3).toFloat(), 0f, 0f, ColorUtils.setAlphaComponent(Look.textOn(style.color), 200))
        else if (style.shadow) it.setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), 0xB0000000.toInt())
    }
    private var text: StaticLayout? = null
    /** Whether its name takes two lines, if it may. */
    private var long: Boolean? = null
    private val box = RectF()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
    private var downY = 0f
    private var downX = 0f
    private var swiped = false

    init { isClickable = true; isFocusable = true }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) { text = null; long = null; together() }
    override fun onDetachedFromWindow() { together(); super.onDetachedFromWindow() }

    /** Those beside it may be of another size now: see [lines]. */
    private fun together() { if (width > 0 && style.label && !style.singleLine && !roomy) (parent as? android.view.ViewGroup)?.let { g -> for (i in 0 until g.childCount) g.getChildAt(i).let { if (it is IconView) it.invalidate() } } }

    /** Whether the name is beside the icon: in a list, or where a cell is low and wide, as with the phone on its side. Below it, it would leave a tiny icon. */
    private val beside get() = !alone && (horizontal || style.label && width >= style.iconSize + dp(64) && height - textPaint.fontSpacing - dp(6) < style.iconSize * .75f)

    private var textLines = 0
    private fun layoutText(w: Int, lines: Int): StaticLayout = text?.takeIf { it.width == w && textLines == lines } ?: StaticLayout.Builder.obtain(label, 0, label.length, textPaint, w)
        .setAlignment(if (beside) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_CENTER)
        .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build().also { text = it; textLines = lines }

    /** How high that many lines of a name are, with the space above them. */
    private fun high(lines: Int) = textPaint.fontMetricsInt.run { descent - ascent } * lines + dp(4)
    private val full get() = minOf(style.iconSize, width - dp(2))
    /** Whether an icon of full size and two lines fit, whoever needs them. */
    private val roomy get() = height - high(2) - dp(2) >= full

    /**
     * How many lines a name may have. None of this may depend on the name alone, or icons next to each other would be at different heights.
     * Where two lines cost some of the icons' size, all have smaller ones as soon as one of the names is that long.
     */
    private fun lines(): Int = when {
        style.singleLine -> 1; roomy -> 2; height - high(2) - dp(2) < full * .5f -> 1
        else -> if ((parent as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).any { (g.getChildAt(it) as? IconView)?.isLong() == true } } ?: isLong()) 2 else 1
    }
    private fun isLong(): Boolean = long ?: (style.label && !style.singleLine && !alone && width > 0 && layoutText(maxOf(1, width - dp(4)), 2).lineCount > 1).also { long = it }

    override fun onMeasure(w: Int, h: Int) {
        val lines = if (style.singleLine) 1 else 2
        val want = if (horizontal) style.iconSize + dp(12) else style.iconSize + dp(20) + if (style.label) (textPaint.fontSpacing * lines).toInt() else 0
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, w), resolveSize(want, h))
    }

    /** Whether there is room for the name. Where the icon would be tiny because of it, as with large text on a low screen, the icon alone says more. */
    private fun named() = !alone && style.label && (beside || height - high(1) - dp(2) >= full * .5f)

    /** Where the icon is drawn; used to anchor popups and launch animations. */
    fun iconBounds(): RectF {
        if (alone) { val s = minOf(width, height).toFloat(); return box.apply { set((width - s) / 2, (height - s) / 2, (width + s) / 2, (height + s) / 2) } }
        if (beside) {
            val s = minOf(style.iconSize, height - if (horizontal) dp(4) else minOf(dp(8), height / 8)).toFloat()
            val x = if (rtl) width - dp(12) - s else dp(12).toFloat()
            return box.apply { set(x, (height - s) / 2, x + s, (height + s) / 2) }
        }
        // An icon without a name leaves room for one, to be level with those beside it.
        val lines = if (named()) lines() else 0; val th = if (lines == 0) 0 else high(if (roomy) 1 else lines)
        val s = minOf(full, height - th - dp(2)).coerceAtLeast(1).toFloat()
        // With one line it is in the middle, and a second one goes on below. All move up a little if there would be no room for that.
        val top = ((height - th - s) / 2).let { if (lines == 2) minOf(it, maxOf(height - high(2) - s, 0f)) else it }
        return box.apply { set((width - s) / 2, top, (width + s) / 2, top + s) }
    }

    override fun onDraw(c: Canvas) {
        val b = iconBounds()
        c.save(); c.translate(0f, nudge)
        if (open > 0) drawRing(c, b)
        // An app gets smaller, as it is in a folder. A folder only makes room for the ring.
        val k = press * (1 - open * if (folder == null) .34f else .06f)
        if (out < 1) drawBefore(c, b)
        c.save(); c.scale(k, k, b.centerX(), b.centerY())
        if (out < 1) {
            val size = spot.size + (1 - spot.size) * out; val s = b.width()
            c.translate(b.left + s * (spot.x + (.5f - spot.x) * out - size / 2), b.top + s * (spot.y + (.5f - spot.y) * out - size / 2)); c.scale(size, size); c.translate(-b.left, -b.top)
        }
        paint.alpha = if (faded) 110 else 255
        val f = folder
        if (f != null) drawFolder(c, b, f) else icon?.let { i -> if (!faded) clear?.let { under(it, i, c, b) }; shade(i, c, b, style.shade); c.drawBitmap(i, null, b, paint); (if (unnamed) given else sway)?.draw(c, b, paint.alpha) ?: hand(i, c, b) }
        c.restore()
        drawBadge(c, b); c.restore()
        if (named() && label.isNotEmpty() && !unnamed) {
            if (out < 1) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * out).toInt()) else c.save()
            if (beside) {
                val gap = dp(if (horizontal) 16 else 8); val l = layoutText(maxOf(1, (width - b.width() - dp(24) - gap).toInt()), 1)
                c.translate(if (rtl) dp(12).toFloat() else b.right + gap, (height - l.height) / 2f); l.draw(c)
            } else { c.translate(dp(2).toFloat(), b.bottom + dp(4)); layoutText(maxOf(1, width - dp(4)), lines()).draw(c) }
            c.restore()
        }
    }

    /** What bends the wallpaper under it if it is of glass and lies right on that. */
    var clear: Backdrop? = null
    /** An icon of glass lets through what is under it. That is seen through a rounded piece of glass, in the shape of the icon. */
    private fun under(d: Backdrop, i: Bitmap, c: Canvas, b: RectF) {
        val pane = App.of(context).icons.pane(i) ?: return
        d.under(c, this, b, at(pane, i, b), pane.name, pane.pane)
    }
    private fun at(pane: app.miralauncher.icons.Icons.Piece, i: Bitmap, b: RectF) = (b.width() / i.width).let { k -> android.graphics.Path(pane.shape).apply { transform(android.graphics.Matrix().apply { setScale(k, k); postTranslate(b.left, b.top) }) } }
    /** Clear glass has white on it, which would be as good as gone where it lies on something pale. */
    private fun shade(i: Bitmap, c: Canvas, b: RectF, color: Int) {
        if (color == Color.TRANSPARENT) return
        val pane = App.of(context).icons.pane(i)?.takeIf { it.clear } ?: return
        darker.color = color; darker.alpha = Color.alpha(color) * paint.alpha / 255; c.drawBitmap(App.of(context).icons.cover(pane, i.width, i.height), null, b, darker)
    }
    private val darker = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun drawFolder(c: Canvas, b: RectF, icons: List<Bitmap>) {
        icon?.let { c.drawBitmap(it, null, b, paint); return hand(it, c, b) }
        val look = folderLook ?: return
        val s = b.width()
        val clocks = App.of(context).icons.turning.let { t -> icons.any { t[it] != null } }
        if (look.shape == "NONE") { drawPreview(c, b, icons, look); if (clocks) drawPreview(c, b, icons, look, hands = true); return }
        run {
            paint.color = look.color
            // The same small margin that app icons have, so that folders are no larger than apps.
            val m = s * app.miralauncher.icons.Icons.MARGIN
            val path = IconShapes.path(look.shape, s - 2 * m).apply { offset(b.left + m, b.top + m) }
            if (look.glass != null && Backdrop.shows(look.color)) clear?.under(c, this, b, path, look.shape, look.glass)
            c.drawPath(path, paint)
            paint.color = Color.BLACK // The background may let the wallpaper through, but the apps on it are solid.
            val n = s.toInt()
            if (n <= 0) return
            val art = art?.takeIf { it.width == n } ?: createBitmap(n, n).also { drawPreview(Canvas(it), RectF(0f, 0f, n.toFloat(), n.toFloat()), icons, look); art = it }
            fun apps() { paint.color = Color.BLACK; if (look.keeps) {
                // The shape is a mask: nothing inside may stick out. Drawn as a filled path, whose edge is smooth, unlike that of a clipped canvas.
                paint.shader = android.graphics.BitmapShader(art, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(b.left, b.top) }) }
                c.drawPath(path, paint); paint.shader = null
            } else c.drawBitmap(art, b.left, b.top, paint); if (clocks) drawPreview(c, b, icons, look, hands = true) }
            if (look.keeps) apps()
            look.glass?.let { g -> Glass.lit(g.shine) { Glass.edge(c, path, b, s, it) } }
            if (look.outline) {
                // A thicker one goes further in, so that the folder does not grow.
                val w = look.line(context); val more = (w - dp(1)).coerceAtLeast(0f) / 2
                paint.style = Paint.Style.STROKE; paint.strokeWidth = w; paint.color = look.edge
                c.drawPath(if (more == 0f) path else IconShapes.path(look.shape, s - 2 * m - 2 * more).apply { offset(b.left + m + more, b.top + m + more) }, paint); paint.style = Paint.Style.FILL
            }
            if (!look.keeps) apps()
            paint.color = Color.BLACK
        }
    }

    /** [hands]: only those for the seconds, on what is there already. */
    private fun drawPreview(c: Canvas, b: RectF, icons: List<Bitmap>, look: FolderLook, hands: Boolean = false) {
        val s = b.width(); val shade = if (look.shape != "NONE" && Color.alpha(look.color) > 127) Look.shade(look.color) else style.shade
        fun put(i: Int, cx: Float, cy: Float, size: Float) {
            val r = RectF(b.left + s * (cx - size / 2), b.top + s * (cy - size / 2), b.left + s * (cx + size / 2), b.top + s * (cy + size / 2))
            icons.getOrNull(i)?.let { if (hands) return hand(it, c, r); shade(it, c, r, shade); c.drawBitmap(it, null, r, paint) }
        }
        when (look.preview) {
            "GRID", "GRID_9", "RADIAL_5", "RADIAL_9" -> FolderShape.spots(look.preview, minOf(icons.size, FolderShape.room(look.preview)), icons.any(::square)).forEachIndexed { i, p -> put(i, p.x, p.y, p.size) }
            "LINE" -> for (i in 0 until 3) put(i, .24f + .26f * i, .5f, .23f)
            // Here one lies on the other, so only the first is seen in full.
            "STACK" -> for (i in (if (hands) 0 else minOf(icons.size, 3) - 1) downTo 0) put(i, .5f, .6f - .1f * i, .62f - .1f * i)
            "FAN" -> for (i in (if (hands) 0 else minOf(icons.size, 3) - 1) downTo 0) {
                c.save(); c.rotate((i - 1) * 24f, b.centerX(), b.bottom); put(i, .5f, .48f, .46f); c.restore()
            }
            "FIRST" -> put(0, .5f, .5f, if (look.shape == "NONE") 1f else .7f)
        }
    }

    /** True for an icon that reaches further into its corners than a round one does. */
    fun square(b: Bitmap) = (minOf(b.width, b.height) * .153f).toInt().let { b.width > 0 && Color.alpha(b.getPixel(it, it)) > 128 }

    /** How far in from the corner of its square an icon begins there, as a part of its size, and what that was found out for. */
    private var gap = 0f
    private var gapOf: List<Any?>? = null

    /** Goes in from a corner until it meets the icon. A round one begins further in than a square one, and a badge should sit on its edge. */
    private fun gap(left: Boolean, top: Boolean): Float {
        val look = folderLook
        if (folder != null && icon == null && look?.shape == "NONE") return 0f
        val now = listOf(icon ?: look?.shape, left, top)
        if (now == gapOf) return gap
        val seen = icon ?: createBitmap(64, 64).also { p -> val m = 64 * app.miralauncher.icons.Icons.MARGIN; Canvas(p).drawPath(IconShapes.path(look?.shape ?: return 0f, 64 - 2 * m).apply { offset(m, m) }, Paint()) }
        val n = minOf(seen.width, seen.height)
        val at = (0 until n / 4).firstOrNull { k -> Color.alpha(seen.getPixel(if (left) k else seen.width - 1 - k, if (top) k else seen.height - 1 - k)) > 128 } ?: (n / 4)
        gapOf = now; gap = at / n.toFloat()
        return gap
    }

    private fun drawBadge(c: Canvas, b: RectF) {
        val l = badgeLook ?: return
        if (badge <= 0 || l.style == "OFF") return
        val r = dp(if (l.style == "DOT") 6 else 9) * l.scale
        val left = l.position.endsWith("LEFT"); val top = l.position.startsWith("TOP")
        // A thicker outline goes further out, as the number needs its room.
        val w = dp(1) * l.scale * l.thick; val out = if (l.outline) r + (w - dp(1) * l.scale).coerceAtLeast(0f) else r
        val d = maxOf(out * .7f, gap(left, top) * b.width())
        val cx = if (left) b.left + d else b.right - d
        val cy = if (top) b.top + d else b.bottom - d
        paint.color = l.color
        c.drawRoundRect(cx - r, cy - r, cx + r, cy + r, r * l.round, r * l.round, paint)
        if (l.outline) {
            paint.color = l.line
            val at = out - w / 2; val s = paint.style; paint.style = Paint.Style.STROKE; paint.strokeWidth = w
            c.drawRoundRect(cx - at, cy - at, cx + at, cy + at, at * l.round, at * l.round, paint); paint.style = s
        }
        val i = badgeIcon
        if (l.style == "DYNAMIC" && i != null) {
            val s = (r * .72f).toInt()
            i.setBounds((cx - s).toInt(), (cy - s).toInt(), (cx + s).toInt(), (cy + s).toInt()); i.draw(c)
        } else if (l.style != "DOT") {
            paint.color = l.text; paint.textAlign = Paint.Align.CENTER; paint.textSize = r * 1.2f; paint.isFakeBoldText = true
            c.drawText(if (badge > 99) "99+" else badge.toString(), cx, cy + r * .42f, paint)
        }
        paint.color = Color.BLACK
    }

    /** The icon goes along with the swipe and springs back. What it does starts as it turns round. */
    private fun hop(way: Int, act: () -> Unit) {
        if (style.speed <= 0) { act(); return }
        fun ms(base: Long) = base * 100 / style.speed
        android.animation.ValueAnimator.ofFloat(0f, way * style.iconSize * .24f).apply {
            duration = ms(110); interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { nudge = it.animatedValue as Float; invalidate() }
            doOnEnd {
                android.animation.ValueAnimator.ofFloat(nudge, 0f).apply {
                    duration = ms(320); interpolator = android.view.animation.OvershootInterpolator(2.4f)
                    addUpdateListener { nudge = it.animatedValue as Float; invalidate() }; start()
                }
                act()
            }
            start()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; swiped = false
                GestureLayer.of(this)?.let { it.onItem = true; it.claimUp = onSwipeUp != null; it.claimDown = onSwipeDown != null }
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - downY
                val act = if (dy < 0) onSwipeUp else onSwipeDown
                if (!swiped && act != null && abs(dy) > slop && abs(dy) > abs(e.x - downX)) {
                    swiped = true; cancelLongPress(); isPressed = false; hop(if (dy < 0) -1 else 1, act)
                }
            }
        }
        if (swiped) return true
        return super.onTouchEvent(e)
    }
}

/** The edge of the screen that the dock is at, in every language the same. */
enum class DockSide { BOTTOM, RIGHT, LEFT; val stands get() = this != BOTTOM }

/**
 * Grid of cells. Children may sit at fractional positions. One that stands [at] a side is on end, as a row is when the phone is turned: at the
 * right its first column is at the bottom and its first row at the left, and at the left it is the other way round. Everything outside still
 * counts in columns and rows.
 */
class CellLayout(context: Context, val cols: Int, val rows: Int, private val at: DockSide = DockSide.BOTTOM) : ViewGroup(context) {
    class Params(var x: Float, var y: Float, var w: Float, var h: Float, val item: Item?) : LayoutParams(MATCH_PARENT, MATCH_PARENT)

    private val stands get() = at.stands
    private var mark: RectF? = null
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x4DFFFFFF }

    init { clipChildren = false; clipToPadding = false; setWillNotDraw(false) }

    val cellW get() = (width - paddingLeft - paddingRight) / (if (stands) rows else cols).toFloat()
    val cellH get() = (height - paddingTop - paddingBottom) / (if (stands) cols else rows).toFloat()

    fun put(v: View, x: Float, y: Float, w: Float, h: Float, item: Item? = null) { v.translationX = 0f; v.translationY = 0f; addView(v, Params(x, y, w, h, item)) }

    /** The column under a position in this view, counted from the side where reading starts. */
    fun columnAt(px: Float): Float = ((px - paddingLeft) / cellW).let { if (rtl) cols - it else it }
    fun rowAt(py: Float): Float = (py - paddingTop) / cellH

    /** The column and row under a position in this view. */
    fun at(px: Float, py: Float): Pair<Float, Float> = when (at) {
        DockSide.RIGHT -> cols - rowAt(py) to (px - paddingLeft) / cellW
        DockSide.LEFT -> rowAt(py) to rows - (px - paddingLeft) / cellW
        DockSide.BOTTOM -> columnAt(px) to rowAt(py)
    }

    /** Where a part of the grid is in this view. */
    private fun place(x: Float, y: Float, w: Float, h: Float) = when (at) {
        DockSide.RIGHT -> RectF(y, cols - x - w, y + h, cols - x)
        DockSide.LEFT -> RectF(rows - y - h, x, rows - y, x + w)
        DockSide.BOTTOM -> (if (rtl) cols - x - w else x).let { RectF(it, y, it + w, y + h) }
    }

    /** Brings [v] to where it belongs now, from wherever it is seen. */
    fun move(v: View, to: Seat, ms: Long) {
        val p = v.layoutParams as Params; val was = place(p.x, p.y, p.w, p.h); val now = place(to.x, to.y, to.w, to.h)
        val tx = v.translationX + (was.left - now.left) * cellW; val ty = v.translationY + (was.top - now.top) * cellH
        if (was != now) { p.x = to.x; p.y = to.y; p.w = to.w; p.h = to.h; v.requestLayout() }
        v.animate().cancel()
        if (ms == 0L || abs(tx) < 1 && abs(ty) < 1) { v.translationX = 0f; v.translationY = 0f; return }
        v.translationX = tx; v.translationY = ty; v.animate().translationX(0f).translationY(0f).setDuration(ms).start()
    }
    fun unmark() { if (mark != null) { mark = null; invalidate() } }

    /** Slides icons to where they would go, without changing anything yet, and outlines where a drop would land. */
    fun preview(moves: Map<Item, Pair<Float, Float>>, target: RectF?, ms: Long) {
        for (i in 0 until childCount) getChildAt(i).let { v ->
            val p = v.layoutParams as Params
            val to = moves[p.item]
            val now = place(p.x, p.y, p.w, p.h); val then = if (to == null) now else place(to.first, to.second, p.w, p.h)
            val tx = (then.left - now.left) * cellW; val ty = (then.top - now.top) * cellH
            v.animate().translationX(tx).translationY(ty).setDuration(ms).start()
        }
        if (mark != target) { mark = target; invalidate() }
    }

    override fun onDraw(c: Canvas) {
        val m = mark?.let { place(it.left, it.top, it.width(), it.height()) } ?: return
        val x = paddingLeft + m.left * cellW; val y = paddingTop + m.top * cellH
        c.drawRoundRect(x + dp(4), y + dp(4), x + m.width() * cellW - dp(4), y + m.height() * cellH - dp(4), dp(14).toFloat(), dp(14).toFloat(), markPaint)
    }

    override fun onMeasure(ws: Int, hs: Int) {
        // In something that scrolls, it is as high as it was asked to be, not as what shows of it.
        setMeasuredDimension(MeasureSpec.getSize(ws), if (MeasureSpec.getMode(hs) == MeasureSpec.UNSPECIFIED && minimumHeight > 0) minimumHeight else MeasureSpec.getSize(hs))
        val cw = (measuredWidth - paddingLeft - paddingRight) / (if (stands) rows else cols).toFloat()
        val ch = (measuredHeight - paddingTop - paddingBottom) / (if (stands) cols else rows).toFloat()
        for (i in 0 until childCount) getChildAt(i).let { v ->
            val p = (v.layoutParams as Params).let { place(it.x, it.y, it.w, it.h) }
            v.measure(MeasureSpec.makeMeasureSpec(maxOf(1, (p.width() * cw).toInt()), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(maxOf(1, (p.height() * ch).toInt()), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).let { v ->
            val p = (v.layoutParams as Params).let { place(it.x, it.y, it.w, it.h) }
            val x = (paddingLeft + p.left * cellW).toInt(); val y = (paddingTop + p.top * cellH).toInt()
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
        }
    }
}
