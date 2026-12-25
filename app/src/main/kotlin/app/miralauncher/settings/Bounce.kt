package app.miralauncher.settings

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.widget.EdgeEffect
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.exp

/**
 * What a list does when it is pulled past its end: its rows move a little and spring back. Android 12 and newer stretch the picture of
 * the list instead. Nobody is told how far, so whatever lies behind it, such as the wallpaper in a [Hole], would stay where it was.
 */
class Bounce private constructor(private val list: RecyclerView) : RecyclerView.EdgeEffectFactory(), RecyclerView.OnChildAttachStateChangeListener {
    /** How far the rows are from their place, in pixels. */
    private var off = 0f; set(v) { field = v; for (i in 0 until list.childCount) list.getChildAt(i).translationY = v }

    override fun onChildViewAttachedToWindow(v: View) { v.translationY = off }
    override fun onChildViewDetachedFromWindow(v: View) { v.translationY = 0f }

    override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
        if (direction == DIRECTION_TOP || direction == DIRECTION_BOTTOM) Edge(if (direction == DIRECTION_TOP) 1 else -1) else super.createEdgeEffect(view, direction)

    private inner class Edge(private val way: Int) : EdgeEffect(list.context) {
        /** How far the finger has pulled, as part of the height of the list. */
        private var pulled = 0f
        private var back: ValueAnimator? = null

        // The further it goes, the harder it gets.
        private fun moveTo(d: Float) { pulled = d; off = way * list.height * MOST * (1 - exp(-d * 2)) }
        private fun stop() { val b = back; back = null; b?.cancel() }
        private fun home(vararg by: Float) { stop(); back = ValueAnimator.ofFloat(*by).apply { duration = 260; interpolator = android.view.animation.DecelerateInterpolator(); addUpdateListener { moveTo(it.animatedValue as Float) }
            // Where the user has turned animations off, it ends without ever getting anywhere.
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { if (back === a) { back = null; moveTo(0f) } } })
        }; back?.start() }

        override fun onPullDistance(by: Float, at: Float): Float { stop(); val was = pulled; moveTo((was + by).coerceAtLeast(0f)); return pulled - was }
        override fun onPull(by: Float) { onPullDistance(by, .5f) }
        override fun onPull(by: Float, at: Float) { onPullDistance(by, at) }
        override fun getDistance() = pulled
        override fun onRelease() { if (pulled > 0 && back?.isRunning != true) home(pulled, 0f) }
        override fun onAbsorb(speed: Int) = home(pulled, pulled + (abs(speed) / 30000f).coerceAtMost(.25f), 0f)
        override fun finish() { stop(); moveTo(0f) }
        override fun isFinished() = pulled == 0f && back?.isRunning != true
        override fun draw(c: Canvas) = false
    }

    companion object {
        private const val MOST = .18f

        /**
         * The lines between the rows are drawn by the list. When rows are moved, by this or by an animation, Android moves their finished
         * pictures without asking the list to draw again, and the lines would stay behind.
         */
        private fun follow(list: RecyclerView) {
            var was = 0f
            val look = android.view.ViewTreeObserver.OnPreDrawListener {
                var now = 0f; for (i in 0 until list.childCount) now = now * 31 + list.getChildAt(i).translationY
                if (now != was) { was = now; list.invalidate() }; true
            }
            list.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(look)
                override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnPreDrawListener(look)
            })
            if (list.isAttachedToWindow) list.viewTreeObserver.addOnPreDrawListener(look)
        }

        fun on(list: RecyclerView) { follow(list); if (Build.VERSION.SDK_INT >= 31) Bounce(list).let { list.edgeEffectFactory = it; list.addOnChildAttachStateChangeListener(it) } }
    }
}
