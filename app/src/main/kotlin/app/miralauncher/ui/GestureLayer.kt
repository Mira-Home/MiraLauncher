package app.miralauncher.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import app.miralauncher.model.Gesture
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Watches every touch on the home screen and recognises gestures; anything else passes through untouched. */
class GestureLayer(context: Context) : FrameLayout(context) {
    var onGesture: ((Gesture) -> Unit)? = null
    var onLongPress: (() -> Unit)? = null
    /** A tap on nothing. The second one of a double tap counts only if that is not a gesture here. */
    var onTap: ((MotionEvent) -> Unit)? = null
    /** Only gestures with something assigned take the touch away from the views below. */
    var isAssigned: (Gesture) -> Boolean = { true }

    /** Whether a sideways swipe has no page to turn to, so that it can be a gesture. */
    var atEdge: (forward: Boolean) -> Boolean = { false }

    /** Something that moves with the finger from the start of an upward swipe, in place of [Gesture.SWIPE_UP]. */
    var follower: Follower? = null
    interface Follower { fun begin(): Boolean; fun move(up: Float); fun end(upSpeed: Float, cancelled: Boolean) }

    /** Set by a child on ACTION_DOWN: the finger is on an icon or widget, or a child handles vertical movement itself. */
    var onItem = false
    var claimUp = false
    var claimDown = false

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val handler = Handler(Looper.getMainLooper())
    private var x0 = 0f
    private var y0 = 0f
    private var moved = false
    private var taken = false
    private var multi = false
    private var following = false
    private var speed: VelocityTracker? = null
    private var second = false
    private var lastTap = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var span0 = 0f
    private var angle0 = 0.0
    private val x2 = FloatArray(2)
    private val y2 = FloatArray(2)
    private val longPress = Runnable { if (!onItem && !moved && !multi) { take(); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLongPress?.invoke() } }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { speed?.recycle(); speed = VelocityTracker.obtain() }
        speed?.addMovement(e)
        if (following) { if (track(e)) return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x; y0 = e.y; moved = false; taken = false; multi = false; following = false
                onItem = false; claimUp = false; claimDown = false
                second = e.eventTime - lastTap < ViewConfiguration.getDoubleTapTimeout() && hypot(e.x - lastX, e.y - lastY) < slop * 6
                handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2 && !taken) {
                multi = true; stopTimer(); cancelChildren(e)
                span0 = span(e); angle0 = angle(e); for (i in 0..1) { x2[i] = e.getX(i); y2[i] = e.getY(i) }
            }
            MotionEvent.ACTION_MOVE -> moving(e)
            MotionEvent.ACTION_UP -> {
                // A quick flick on a busy device may lift off far from the last position reported.
                if (e.pointerCount == 1 && !multi) moving(e)
                if (following) { track(e); return true }
                stopTimer()
                if (!moved && !taken && !multi && !onItem) {
                    if (!second || !isAssigned(Gesture.DOUBLE_TAP)) onTap?.invoke(e)
                    if (second) { lastTap = 0; fire(Gesture.DOUBLE_TAP) } else { lastTap = e.eventTime; lastX = e.x; lastY = e.y }
                } else lastTap = 0
            }
            MotionEvent.ACTION_CANCEL -> { stopTimer(); lastTap = 0 }
        }
        if (!taken && !multi) super.dispatchTouchEvent(e)
        return true
    }

    private fun moving(e: MotionEvent) {
        if (taken) return
        if (multi) { if (e.pointerCount >= 2) twoFingers(e) } else {
            val dx = e.x - x0; val dy = e.y - y0
            if (!moved && hypot(dx, dy) > slop) { moved = true; stopTimer() }
            if (moved && dy < -slop && -dy > 1.6f * abs(dx) && !claimUp && !(second && isAssigned(Gesture.DOUBLE_TAP_SWIPE_UP)) && follower?.begin() == true) {
                feel(true); take(); following = true; follower?.move(-dy - slop)
            } else if (abs(dy) > dp(40) && abs(dy) > 1.6f * abs(dx)) vertical(dy)
            else if (abs(dx) > dp(40) && abs(dx) > 1.6f * abs(dy) && atEdge((dx < 0) != rtl)) fire(if (dx < 0) Gesture.SWIPE_LEFT else Gesture.SWIPE_RIGHT)
        }
    }

    /** Returns false when a second finger lands early on, and the swipe turns out to be a two-finger gesture. */
    private fun track(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> if (y0 - e.y < dp(60)) { following = false; taken = false; follower?.end(0f, true); return false }
            MotionEvent.ACTION_MOVE -> follower?.move(y0 - e.y - slop)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                following = false; lastTap = 0
                val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                if (!cancelled) follower?.move(y0 - e.y - slop)
                var v = speed?.run { computeCurrentVelocity(1000); -yVelocity } ?: 0f
                // Too few samples to measure a very quick flick: use its average speed.
                val ms = e.eventTime - e.downTime
                if (v == 0f && ms in 1..300) v = (y0 - e.y) * 1000 / ms
                follower?.end(v, cancelled)
            }
        }
        return true
    }

    private fun vertical(dy: Float) {
        val up = dy < 0
        if (if (up) claimUp else claimDown) return
        val g = when {
            second && up -> Gesture.DOUBLE_TAP_SWIPE_UP
            second -> Gesture.DOUBLE_TAP_SWIPE_DOWN
            up -> Gesture.SWIPE_UP
            else -> Gesture.SWIPE_DOWN
        }
        // An unassigned double-tap swipe behaves like the plain swipe.
        val does = if (isAssigned(g)) g else if (up) Gesture.SWIPE_UP else Gesture.SWIPE_DOWN
        if (isAssigned(does)) feel(up)
        fire(does)
    }

    /** Which swipes can be felt: see [app.miralauncher.model.P.swipeVibrate]. */
    var vibrates = emptySet<String>()
    private fun feel(up: Boolean) { if ((if (up) "UP" else "DOWN") in vibrates) performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.GESTURE_START else android.view.HapticFeedbackConstants.VIRTUAL_KEY) }

    private fun twoFingers(e: MotionEvent) {
        val ratio = span(e) / span0.coerceAtLeast(1f)
        var turn = angle(e) - angle0
        if (turn > 180) turn -= 360 else if (turn < -180) turn += 360
        val dy0 = e.getY(0) - y2[0]; val dy1 = e.getY(1) - y2[1]
        val dy = (dy0 + dy1) / 2
        val dx = (e.getX(0) - x2[0] + e.getX(1) - x2[1]) / 2
        // Both fingers must travel together; otherwise turning one around the other looks like a swipe.
        val together = dy0 * dy1 > 0 && minOf(abs(dy0), abs(dy1)) > abs(dy) / 2
        when {
            abs(turn) > 30 -> fire(if (turn > 0) Gesture.ROTATE_CW else Gesture.ROTATE_CCW)
            ratio > 1.4f -> fire(Gesture.PINCH_OUT)
            ratio < .7f -> fire(Gesture.PINCH_IN)
            together && abs(dy) > dp(56) && abs(dy) > abs(dx) -> fire(if (dy < 0) Gesture.TWO_FINGER_UP else Gesture.TWO_FINGER_DOWN)
        }
    }

    private fun fire(g: Gesture) { if (isAssigned(g)) { take(); onGesture?.invoke(g) } }

    private fun take() {
        if (taken) return
        val t = android.os.SystemClock.uptimeMillis()
        cancelChildren(MotionEvent.obtain(t, t, MotionEvent.ACTION_CANCEL, x0, y0, 0))
        taken = true
    }

    private fun cancelChildren(e: MotionEvent) {
        val c = MotionEvent.obtain(e.downTime, e.eventTime, MotionEvent.ACTION_CANCEL, x0, y0, 0)
        super.dispatchTouchEvent(c); c.recycle()
    }

    private fun stopTimer() = handler.removeCallbacks(longPress)

    private fun span(e: MotionEvent) = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
    private fun angle(e: MotionEvent) = Math.toDegrees(atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble()))

    companion object {
        fun of(v: View): GestureLayer? {
            var p = v.parent
            while (p != null) { if (p is GestureLayer) return p; p = p.parent }
            return null
        }
    }
}
