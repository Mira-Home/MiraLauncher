package app.miralauncher.settings

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Outline
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import app.miralauncher.ui.dp
import java.util.concurrent.LinkedBlockingDeque
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A phone with a wallpaper, something that may move on it, and what lies above that. Its pictures are made elsewhere and come when they are ready. */
@SuppressLint("ViewConstructor")
internal class Phone(c: Context) : FrameLayout(c) {
    private val paper = picture(); private val over = picture().apply { scaleType = ImageView.ScaleType.FIT_XY }
    private var live: View? = null; private var shown: Any? = null
    /** Which one it is, and what it was last made from. */
    var at = -1; var made: Any? = null
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }; internal var empty = false; private set
    private val sign = context.getDrawable(app.miralauncher.R.drawable.ic_plus)!!.mutate().apply { setTint(-1) }
    init {
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, v.width * ROUND) }
        clipToOutline = true; setWillNotDraw(false); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    private fun picture() = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }.also { addView(it, LayoutParams(-1, -1)) }

    /** One with nothing on it yet, where something can be added. */
    fun hollow() { clear(); empty = true; clipToOutline = false; invalidate() }
    fun clear() { paper.setImageDrawable(null); over.setImageDrawable(null); move(null, null); empty = false; clipToOutline = true; made = null }
    fun paper(b: Bitmap?) = paper.setImageBitmap(b)
    fun over(b: Bitmap?) = over.setImageBitmap(b)
    /** What moves between the two, and [what] it is: the same goes on. */
    fun move(what: Any?, make: ((Context) -> View)?) {
        if (what == shown) return; shown = what; live?.let(::removeView); live = make?.invoke(context)?.also { addView(it, 1, LayoutParams(-1, -1)) }
    }
    val moves get() = live != null

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c); val d = dp(1).toFloat(); val r = width * ROUND
        if (!empty) { edge.pathEffect = null; edge.color = 0x38FFFFFF; edge.strokeWidth = 2 * d; c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, edge); return }
        edge.pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f); edge.color = 0xB0FFFFFF.toInt(); edge.strokeWidth = 2 * d; c.drawRoundRect(d, d, width - d, height - d, r, r, edge)
        val s = dp(24); sign.setBounds(width / 2 - s, height / 2 - s, width / 2 + s, height / 2 + s); sign.draw(c)
    }
    private companion object { const val ROUND = .085f }
}

/**
 * Phones side by side, the chosen one in the middle and its neighbours a little behind it. They follow the finger and the arrow keys. Only those
 * that can be seen are there.
 */
@SuppressLint("ViewConstructor")
internal class Turntable(c: Context, /** How many times as high as wide they are. */ private val tall: Float) : ViewGroup(c) {
    var count = 0; private set
    /** Puts what belongs on the phone that is to be number [Phone.at]. Called whenever that may have changed. */
    var fill: (Phone) -> Unit = {}
    /** Told when another one comes to the middle, even if only on the way, and when one has come to rest there. */
    var passes: (Int) -> Unit = {}; var rests: (Int) -> Unit = {}
    var tapped: () -> Unit = {}
    private var place = 0f; var chosen = 0; private set
    private val phones = ArrayList<Phone>(); private var run: ValueAnimator? = null
    /** Where it is, or is on its way to. */
    private var bound = 0
    val busy get() = held || run?.isRunning == true
    private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL
    init { isFocusable = true; clipChildren = false; clipToPadding = false }

    /** Another number of them, or others. [to] is in the middle then. */
    fun show(n: Int, to: Int) { run?.cancel(); count = n; chosen = to.coerceIn(0, maxOf(0, n - 1)); bound = chosen; place = chosen.toFloat(); put(); anew() }
    /** They stay, but what is on them may be another. */
    fun anew() = phones.forEach(fill)
    fun middle() = phones.firstOrNull { it.at == chosen }

    private var w = 0; private var h = 0
    override fun onSizeChanged(nw: Int, nh: Int, ow: Int, oh: Int) { h = minOf(nh.toFloat() - dp(12), nw * .66f * tall).toInt().coerceAtLeast(1); w = (h / tall).toInt().coerceAtLeast(1); phones.toList().forEach(::drop); put(); if (count > 0) rests(chosen) }
    override fun onMeasure(ws: Int, hs: Int) { setMeasuredDimension(MeasureSpec.getSize(ws), getDefaultSize(suggestedMinimumHeight, hs)); for (v in phones) measure(v) }
    private fun measure(v: View) = v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = phones.forEach(::lay)
    private fun lay(v: View) { val x = (width - w) / 2; val y = (height - h) / 2; v.layout(x, y, x + w, y + h) }
    private fun drop(p: Phone) { phones -= p; p.at = -1; p.clear(); removeViewInLayout(p) }
    private val step get() = w * 1.03f

    private fun put() {
        if (width == 0 || count == 0) return; val reach = ((width + w) / 2f / step).coerceIn(1f, 3f)
        val from = ceil(place - reach).toInt().coerceAtLeast(0); val to = floor(place + reach).toInt().coerceAtMost(count - 1)
        val spare = ArrayList(phones.filter { it.at !in from..to })
        for (i in from..to) { if (phones.any { it.at == i }) continue
            val p = spare.removeLastOrNull()?.also { it.clear() } ?: Phone(context).also { phones += it; addViewInLayout(it, -1, LayoutParams(w, h), true) }; p.at = i; measure(p); lay(p); fill(p) }
        spare.forEach(::drop)
        for (p in phones) { val d = p.at - place; val a = abs(d); p.translationX = d * step * if (rtl) -1 else 1; val s = 1 - a.coerceAtMost(1f) * .1f; p.scaleX = s; p.scaleY = s; p.alpha = 1 - a.coerceAtMost(1f) * .35f; p.translationZ = -a }
        invalidate(); val now = place.roundToInt().coerceIn(0, count - 1); if (now != chosen) { chosen = now; passes(now) }
    }

    fun go(to: Int, quick: Boolean = false) {
        run?.cancel(); val end = to.coerceIn(0, maxOf(0, count - 1)).toFloat(); bound = end.toInt()
        if (quick || !ValueAnimator.areAnimatorsEnabled() || end == place) { place = end; put(); return rests(chosen) }
        // From far away, it does not pass all that lie between.
        if (abs(end - place) > 3) { place = end - if (end > place) 2f else -2f; put() }
        run = ValueAnimator.ofFloat(place, end).apply { duration = 320; interpolator = DecelerateInterpolator(1.8f); addUpdateListener { place = it.animatedValue as Float; put() }
            addListener(object : android.animation.AnimatorListenerAdapter() { var off = false; override fun onAnimationCancel(a: android.animation.Animator) { off = true }; override fun onAnimationEnd(a: android.animation.Animator) { run = null; if (!off) rests(chosen) } }); start() }
    }
    override fun onDetachedFromWindow() { run?.cancel(); super.onDetachedFromWindow() }

    private var held = false; /** Which one it began with. */ private var from = 0; private var x0 = 0f; private var y0 = 0f; private var last = 0f; private var drags = false; /** Whether it was on its way when touched, and where to. */ private var ran = false; private var aim = 0; private var speed: VelocityTracker? = null
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    override fun onInterceptTouchEvent(e: MotionEvent) = true
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (count == 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { from = chosen; aim = bound; ran = run?.isRunning == true; drags = ran; run?.cancel(); held = true; x0 = e.x; y0 = e.y; last = e.x; speed = VelocityTracker.obtain(); if (drags) parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                if (!drags && abs(e.x - x0) > slop && abs(e.x - x0) > abs(e.y - y0)) { drags = true; last = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
                if (drags) { val by = (last - e.x) / step * if (rtl) -1 else 1; last = e.x; val out = place < 0 || place > count - 1; place = (place + if (out) by / 3 else by).coerceIn(-.4f, count - .6f); put() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                speed?.addMovement(e); speed?.computeCurrentVelocity(1000); val v = (speed?.xVelocity ?: 0f) / step * if (rtl) 1 else -1; speed?.recycle(); speed = null; held = false
                // A quick tap while it is still moving is a tap as well.
                val still = ran && abs(e.x - x0) <= slop && abs(e.y - y0) <= slop
                if (still) { val off = ((e.x - width / 2f) / step * if (rtl) -1 else 1).roundToInt(); go(aim + if (e.actionMasked == MotionEvent.ACTION_UP) off else 0) }
                else if (drags) { val to = place + (v * .08f).coerceIn(-3f, 3f); go(if (to.roundToInt() == from && abs(v) > 1.2f) from + if (v > 0) 1 else -1 else to.roundToInt()) }
                else if (e.actionMasked == MotionEvent.ACTION_UP) { val off = (e.x - width / 2f) / step * if (rtl) -1 else 1; if (abs(off) < .5f) performClick() else go(chosen + off.roundToInt()) }
                return true
            }
        }
        speed?.addMovement(e); return true
    }
    override fun performClick(): Boolean { super.performClick(); tapped(); return true }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val by = when (code) { KeyEvent.KEYCODE_DPAD_RIGHT -> 1; KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE -> return performClick(); else -> return super.onKeyDown(code, e) } * if (rtl) -1 else 1
        // At the end, the key leads to what is next to this.
        if (bound + by !in 0 until count) return super.onKeyDown(code, e); go(bound + by); return true
    }
    override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(n); n.isClickable = true; n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK); n.isScrollable = count > 1
        if (chosen < count - 1) n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); if (chosen > 0) n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }
    override fun performAccessibilityAction(a: Int, x: Bundle?): Boolean = when (a) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> bound < count - 1 && true.also { go(bound + 1) }; AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> bound > 0 && true.also { go(bound - 1) }
        else -> super.performAccessibilityAction(a, x)
    }

    companion object {
        /** What was asked for last comes first: that is what is looked at. The thread goes when there is nothing to do. */
        private val painter = Job.painter(object : LinkedBlockingDeque<Runnable>() { override fun offer(r: Runnable) = offerFirst(r) })
        /** A page is closed, see [Shelf.closed]. */
        fun closed() = Job.forget(painter)
        private val main = Handler(Looper.getMainLooper())
        /** Makes something on the same thread, and then hands it over on the main one. */
        fun <T> later(of: View, make: () -> T, then: (T) -> Unit) = painter.execute(Job(of) { val x = try { make() } catch (_: OutOfMemoryError) { return@Job } catch (_: RuntimeException) { return@Job } catch (_: java.io.IOException) { return@Job }; main.post { then(x) } })
        /** Paints for [p], unless that is made from something else by then. */
        fun paint(p: Phone, made: Any, make: () -> Pair<Bitmap?, Bitmap?>) {
            if (p.made == made) return; if (p.empty) p.clear(); p.made = made
            painter.execute(Job(p) {
                if (p.made != made || p.abandoned) return@Job
                val (a, b) = try { make() } catch (_: OutOfMemoryError) { return@Job } catch (_: RuntimeException) { return@Job } catch (_: java.io.IOException) { return@Job }
                main.post { if (p.made == made) { if (a != null) p.paper(a); p.over(b) } }
            })
        }
    }
}
