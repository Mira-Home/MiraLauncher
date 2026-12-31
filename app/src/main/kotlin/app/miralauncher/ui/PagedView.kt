package app.miralauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** Horizontal pager. Each child is one full-size page, positioned by a [PageEffects] effect. */
class PagedView(context: Context) : ViewGroup(context) {
    var infinite = false
    var effect = "SIMPLE"
    var durationMs = 300L
    var onScroll: ((Float) -> Unit)? = null
    var onPage: ((Int) -> Unit)? = null
    var locked = false
    /** What lies before the first page, if anything. */
    var edge: Edge? = null

    /** What a swipe turns as long as there is only one page here, such as the home screen beside a dock that stands at the side. */
    var instead: PagedView? = null
    private inline fun passed(e: MotionEvent, to: PagedView.(MotionEvent) -> Boolean): Boolean? {
        val o = instead?.takeIf { childCount < 2 } ?: return null
        val a = IntArray(2).also(::getLocationInWindow); val b = IntArray(2).also(o::getLocationInWindow)
        return MotionEvent.obtain(e).run { offsetLocation((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat()); o.to(this).also { recycle() } }
    }

    /** The same from the very side of the screen on any page. */
    var edgeAnywhere = false
    private var rim = false

    /** Something outside this view that a swipe past the first page pulls in. */
    interface Edge { val ready: Boolean; fun start(); fun scroll(progress: Float); fun end() }

    /** The pages that belong together with one, if a swipe is not to leave them. Something else, such as a tap on a tab, still can. */
    var together: ((Int) -> IntRange)? = null
    private var kept: IntRange? = null
    /** Whether a swipe is one even if there is no other page to go to. It would be a tap on whatever is as wide as the page otherwise, such as an app in a list. */
    var holds = false
    private val round get() = infinite && count > 1
    private val first get() = kept?.first ?: 0
    private val count get() = kept?.run { last - first + 1 } ?: childCount
    private val last get() = first + count - 1

    var position = 0f; private set
    val page: Int get() = if (childCount == 0) 0 else first + Math.floorMod(target.roundToInt() - first, count)
    private var target = 0f
    private var anim: ValueAnimator? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity * 4
    private var downX = 0f
    private var downY = 0f
    private var startPos = 0f
    private var dragging = false
    private var refused = false
    private var onEdge = false
    private val dir = if (rtl) -1 else 1
    private var velocity: VelocityTracker? = null

    init { clipChildren = false; clipToPadding = false }

    fun jumpTo(p: Int) {
        anim?.cancel(); kept = null
        target = p.coerceIn(0, maxOf(0, childCount - 1)).toFloat(); keep()
        move(target); onPage?.invoke(page)
    }

    fun goTo(p: Int) {
        if (childCount == 0) return
        if (kept?.contains(p) == false) { val at = page; anim?.cancel(); kept = null; position = at.toFloat() }
        var t = p.toFloat()
        // Go the short way round.
        t = if (round) position + wrap(t - position, count) else t.coerceIn(first.toFloat(), last.toFloat())
        settle(t)
    }
    private fun keep() { kept = if (childCount == 0) null else together?.invoke(page) }

    private fun turn(by: Int) { if (childCount > 0) goTo(if (round) first + Math.floorMod(page + by - first, count) else (page + by).coerceIn(first, last)) }
    fun next() = turn(1)
    fun previous() = turn(-1)

    private fun settle(to: Float) {
        anim?.cancel()
        target = to
        onPage?.invoke(page)
        if (durationMs == 0L || !isAttachedToWindow) { finish(); return }
        var cancelled = false
        anim = ValueAnimator.ofFloat(position, to).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { move(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (!cancelled) finish() }
            })
            start()
        }
    }

    private fun finish() { target = page.toFloat(); keep(); move(target) }

    private fun move(p: Float) { position = p; place(); onScroll?.invoke(p) }

    private fun wrap(d: Float, n: Int): Float = d - n * floor(d / n + .5f)

    private fun place() {
        val n = count
        for (i in 0 until childCount) {
            var d = i - position; val v = getChildAt(i); val mine = kept?.contains(i) != false
            if (round && mine) d = wrap(d, n)
            val show = mine && abs(d) < .999f
            v.visibility = if (show) View.VISIBLE else View.INVISIBLE
            if (show) PageEffects.apply(effect, v, dir * d, width.toFloat())
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, w), getDefaultSize(suggestedMinimumHeight, h))
        val cw = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
    }

    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).layout(0, 0, r - l, b - t)
        if (childCount > 0 && target > childCount - 1 && !infinite) { target = childCount - 1f; position = target }
        place()
    }

    /** Uses screen positions: while the feed slides in, this view slides away under the finger. */
    private fun track(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle(); velocity = VelocityTracker.obtain().also { it.clear() }
                downX = e.rawX; downY = e.rawY; dragging = false; refused = locked || count < 2 && edge?.ready != true && !holds || together != null && kept == null // on its way to another tab
                if (anim?.isRunning == true && !refused) { anim?.cancel(); dragging = true }
                startPos = position
                rim = edgeAnywhere && edge?.ready == true && (if (rtl) width - e.x else e.x) < resources.displayMetrics.density * 24
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX; val dy = e.rawY - downY
                if (!dragging && !refused) {
                    if (abs(dy) > slop && abs(dy) > abs(dx)) refused = true
                    else if (abs(dx) > slop) {
                        // Keep all travel beyond the slop: a quick flick may arrive as only one or two events.
                        dragging = true; downX += if (dx > 0) slop else -slop; startPos = position
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                if (dragging) follow(e.rawX)
            }
        }
        MotionEvent.obtain(e).let { m -> m.setLocation(e.rawX, e.rawY); velocity?.addMovement(m); m.recycle() }
        return dragging
    }

    private fun follow(x: Float) {
        var p = startPos - dir * (x - downX) / width
        val e = edge
        val pulled = if (rim) startPos - p else -p
        if ((rim || !round) && e != null && (onEdge || pulled > 0 && e.ready)) {
            if (!onEdge) { onEdge = true; e.start() }
            e.scroll(pulled.coerceIn(0f, 1f))
            p = if (rim) startPos else maxOf(0f, p)
        }
        if (!round) { // resist past either end
            val min = first.toFloat(); val max = last.toFloat()
            if (p < min) p = min + (p - min) * .25f else if (p > max) p = max + (p - max) * .25f
        }
        move(p)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = passed(e) { onInterceptTouchEvent(it) } ?: track(e)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        passed(e) { onTouchEvent(it) }?.let { return it }
        track(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (dragging) {
                if (e.actionMasked == MotionEvent.ACTION_UP) follow(e.rawX)
                if (onEdge) { onEdge = false; edge?.end() }
                var v = velocity?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                // Too few samples to measure a very quick flick: use its average speed.
                val ms = e.eventTime - e.downTime
                if (v == 0f && ms in 1..300) v = (e.rawX - downX) * 1000 / ms
                v *= dir
                val base = startPos.roundToInt()
                var t = when {
                    e.actionMasked == MotionEvent.ACTION_CANCEL -> position.roundToInt()
                    v < -minFling -> if (position > base) base + 1 else base
                    v > minFling -> if (position < base) base - 1 else base
                    else -> position.roundToInt()
                }
                if (!round) t = t.coerceIn(first, last)
                settle(t.toFloat())
            }
            dragging = false
            velocity?.recycle(); velocity = null
        }
        return true
    }
}

/** Page transitions. [d] is the page's offset from the centre, from -1 (left) to 1 (right). */
object PageEffects {
    fun apply(name: String, v: View, d: Float, w: Float) {
        v.translationX = d * w; v.translationY = 0f; v.translationZ = 0f
        v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
        v.rotation = 0f; v.rotationX = 0f; v.rotationY = 0f
        v.pivotX = w / 2; v.pivotY = v.height / 2f
        if (d == 0f) return
        v.cameraDistance = v.resources.displayMetrics.density * 9000
        val a = abs(d)
        when (name) {
            "CUBE" -> { v.pivotX = if (d < 0) w else 0f; v.rotationY = 90 * d }
            "CARD_STACK" -> if (d > 0) { v.translationX = 0f; v.scaleX = 1 - .25f * a; v.scaleY = v.scaleX; v.alpha = 1 - a; v.translationZ = -1f }
            "TABLET" -> { v.pivotX = if (d < 0) w else 0f; v.rotationY = -30 * d }
            "ACCORDION" -> { v.pivotX = if (d < 0) w else 0f; v.scaleX = 1 - a }
            "FLIP" -> { v.translationX = 0f; v.rotationY = 180 * d; v.alpha = if (a < .5f) 1f else 0f }
            "FLIP_VERTICAL" -> { v.translationX = 0f; v.rotationX = -180 * d; v.alpha = if (a < .5f) 1f else 0f }
            // One page comes towards you and is gone, while the next one arrives from behind it.
            "IN_AND_OUT" -> { v.translationX = 0f; v.scaleX = if (d < 0) 1 + a else 1 - .5f * a; v.scaleY = v.scaleX; v.alpha = (1 - 1.6f * a).coerceAtLeast(0f); v.translationZ = if (d < 0) 1f else 0f }
            "WIPE" -> if (d > 0) v.translationZ = 1f else { v.translationX = 0f; v.alpha = 1 - a }
            "THROW" -> { v.rotation = 35 * d; v.translationY = -v.height * .18f * sin(a * PI / 2).toFloat(); v.scaleX = 1 - .3f * a; v.scaleY = v.scaleX }
            "ZOOM" -> { v.scaleX = 1 - .4f * a; v.scaleY = v.scaleX; v.alpha = 1 - .6f * a }
            "REVOLVING_DOOR" -> { v.pivotX = if (d < 0) 0f else w; v.rotationY = -80 * d; v.alpha = 1 - a }
            "FADE" -> { v.translationX = 0f; v.alpha = (1 - 2 * a).coerceAtLeast(0f) }
        }
    }
}
