package app.miralauncher

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.model.Gesture
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.PagedView
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Feeds exact touch sequences to the home screen's gesture and paging views. */
@RunWith(RobolectricTestRunner::class)
class GestureTest {
    private val got = mutableListOf<Gesture>()
    private var longPresses = 0
    private lateinit var layer: GestureLayer
    private lateinit var pager: PagedView
    private var down = 0L
    private var gap = 500L

    @Before fun setUp() {
        val c = RuntimeEnvironment.getApplication()
        pager = PagedView(c).apply { durationMs = 0; repeat(3) { addView(View(c)) } }
        layer = GestureLayer(c).apply { onGesture = { got += it }; onLongPress = { longPresses++ }; addView(pager) }
        val exact = { n: Int -> View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY) }
        layer.measure(exact(1000), exact(2000)); layer.layout(0, 0, 1000, 2000)
    }

    private fun pause(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun send(action: Int, vararg at: Pair<Float, Float>) {
        if (action == MotionEvent.ACTION_DOWN) down = SystemClock.uptimeMillis()
        val ids = Array(at.size) { i -> PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val xy = Array(at.size) { i -> PointerCoords().apply { x = at[i].first; y = at[i].second; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.size, ids, xy, 0, 0, 1f, 1f, 0, 0, 0, 0)
        layer.dispatchTouchEvent(e); e.recycle()
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, steps: Int = 8, stepMs: Long = 15) {
        pause(gap) // fingers never land at the exact moment the last one lifted
        send(MotionEvent.ACTION_DOWN, x1 to y1)
        for (i in 1..steps) { pause(stepMs); send(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * i / steps to y1 + (y2 - y1) * i / steps) }
        send(MotionEvent.ACTION_UP, x2 to y2)
    }

    private fun tap() { send(MotionEvent.ACTION_DOWN, 500f to 900f); pause(30); send(MotionEvent.ACTION_UP, 500f to 900f) }

    private fun two(a1: Pair<Float, Float>, b1: Pair<Float, Float>, a2: Pair<Float, Float>, b2: Pair<Float, Float>) {
        send(MotionEvent.ACTION_DOWN, a1)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), a1, b1)
        for (i in 1..10) {
            pause(15); val t = i / 10f
            fun mix(p: Pair<Float, Float>, q: Pair<Float, Float>) = p.first + (q.first - p.first) * t to p.second + (q.second - p.second) * t
            send(MotionEvent.ACTION_MOVE, mix(a1, a2), mix(b1, b2))
        }
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), a2, b2)
        send(MotionEvent.ACTION_UP, a2)
    }

    @Test fun sidewaysOnlyWhereThereIsNoPage() {
        layer.atEdge = { forward -> forward && pager.page == 2 }
        swipe(800f, 900f, 200f, 900f); assertEquals(emptyList<Gesture>(), got); assertEquals(1, pager.page)
        pager.jumpTo(2); swipe(800f, 900f, 200f, 900f); assertEquals(listOf(Gesture.SWIPE_LEFT), got)
        got.clear(); swipe(200f, 900f, 800f, 900f); assertEquals(emptyList<Gesture>(), got); assertEquals(1, pager.page)
    }

    /** Up and down each on their own, and only if there is something to do. */
    @Test fun swipesCanBeFelt() {
        fun felt(y1: Float, y2: Float): Boolean { layer.performHapticFeedback(-7); swipe(500f, y1, 500f, y2); return shadowOf(layer).lastHapticFeedbackPerformed() != -7 }
        assertEquals(listOf(false, false), listOf(felt(1500f, 700f), felt(500f, 1300f)))
        layer.vibrates = setOf("UP"); assertEquals(listOf(true, false), listOf(felt(1500f, 700f), felt(500f, 1300f)))
        layer.vibrates = setOf("UP", "DOWN"); assertEquals(listOf(true, true), listOf(felt(1500f, 700f), felt(500f, 1300f)))
        layer.isAssigned = { it != Gesture.SWIPE_UP }; assertEquals("nothing to do", false, felt(1500f, 700f))
    }

    @Test fun swipesUpAndDown() {
        swipe(500f, 1500f, 500f, 700f); swipe(500f, 500f, 500f, 1400f)
        assertEquals(listOf(Gesture.SWIPE_UP, Gesture.SWIPE_DOWN), got)
    }

    @Test fun doubleTapNeedsTwoQuickTaps() {
        tap(); pause(1000); tap(); pause(1000)
        assertEquals(emptyList<Gesture>(), got)
        tap(); pause(80); tap()
        assertEquals(listOf(Gesture.DOUBLE_TAP), got)
    }

    @Test fun doubleTapThenSwipe() {
        gap = 80
        tap(); swipe(500f, 900f, 500f, 300f)
        pause(500); tap(); swipe(500f, 900f, 500f, 1500f)
        assertEquals(listOf(Gesture.DOUBLE_TAP_SWIPE_UP, Gesture.DOUBLE_TAP_SWIPE_DOWN), got)
    }

    @Test fun unassignedDoubleTapSwipeActsAsASwipe() {
        layer.isAssigned = { it == Gesture.SWIPE_UP }
        gap = 80
        tap(); swipe(500f, 900f, 500f, 300f)
        assertEquals(listOf(Gesture.SWIPE_UP), got)
    }

    @Test fun twoFingerGestures() {
        two(300f to 1500f, 700f to 1500f, 300f to 800f, 700f to 800f)
        two(300f to 500f, 700f to 500f, 300f to 1200f, 700f to 1200f)
        two(200f to 1000f, 800f to 1000f, 450f to 1000f, 550f to 1000f)
        two(450f to 1000f, 550f to 1000f, 200f to 1000f, 800f to 1000f)
        // Screen y grows downwards, so the right finger moving down turns clockwise.
        two(500f to 1000f, 800f to 1000f, 500f to 1000f, 700f to 1220f)
        two(500f to 1000f, 800f to 1000f, 500f to 1000f, 700f to 780f)
        assertEquals(listOf(Gesture.TWO_FINGER_UP, Gesture.TWO_FINGER_DOWN, Gesture.PINCH_IN, Gesture.PINCH_OUT, Gesture.ROTATE_CW, Gesture.ROTATE_CCW), got)
    }

    @Test fun longPressOnEmptySpace() {
        send(MotionEvent.ACTION_DOWN, 500f to 900f); pause(1500); send(MotionEvent.ACTION_UP, 500f to 900f)
        assertEquals(1, longPresses); assertEquals(emptyList<Gesture>(), got)
    }

    @Test fun pagesFollowSlowAndQuickSwipes() {
        swipe(900f, 900f, 200f, 900f, steps = 20, stepMs = 30); assertEquals(1, pager.page)
        swipe(900f, 900f, 200f, 900f, steps = 1, stepMs = 60); assertEquals("one-event flick", 2, pager.page)
        swipe(200f, 900f, 900f, 900f, steps = 2, stepMs = 40); assertEquals(1, pager.page)
        swipe(500f, 900f, 400f, 900f, steps = 20, stepMs = 60); assertEquals("a slow nudge springs back", 1, pager.page)
        assertEquals(emptyList<Gesture>(), got)
    }

    private class Record : GestureLayer.Follower {
        val seen = mutableListOf<String>(); var last = 0f; var speed = 0f; var allow = true
        override fun begin(): Boolean { if (allow) seen += "begin"; return allow }
        override fun move(up: Float) { last = up; if (seen.last() != "move") seen += "move" }
        override fun end(upSpeed: Float, cancelled: Boolean) { speed = upSpeed; seen += if (cancelled) "cancel" else "end" }
    }

    @Test fun theDrawerFollowsAnUpwardSwipe() {
        val f = Record(); layer.follower = f
        swipe(500f, 1500f, 500f, 700f)
        assertEquals(listOf("begin", "move", "end"), f.seen); assertEquals("in place of the gesture", emptyList<Gesture>(), got)
        assertTrue("finger travel was ${f.last}", f.last in 700f..800f); assertTrue("upwards is positive: ${f.speed}", f.speed > 1000)
        f.seen.clear(); swipe(500f, 500f, 500f, 1400f)
        assertEquals("down is still a gesture", listOf(Gesture.SWIPE_DOWN), got); assertEquals(emptyList<String>(), f.seen)
        f.allow = false; swipe(500f, 1500f, 500f, 700f)
        assertEquals("up is a gesture when nothing follows", Gesture.SWIPE_UP, got.last())
        got.clear(); f.allow = true; swipe(900f, 900f, 200f, 850f)
        assertEquals("sideways still turns the page", 1, pager.page); assertEquals(emptyList<String>(), f.seen)
    }

    @Test fun aFlickReportedAsOnlyItsEndsStillOpensTheDrawer() {
        val f = Record(); layer.follower = f
        send(MotionEvent.ACTION_DOWN, 500f to 1500f); pause(120); send(MotionEvent.ACTION_UP, 500f to 900f)
        assertEquals(listOf("begin", "move", "end"), f.seen); assertTrue("${f.last}", f.last > 500); assertTrue("${f.speed}", f.speed > 1000)
        f.allow = false
        pause(gap); send(MotionEvent.ACTION_DOWN, 500f to 1500f); pause(120); send(MotionEvent.ACTION_UP, 500f to 900f)
        assertEquals("and works as a plain gesture", listOf(Gesture.SWIPE_UP), got)
    }

    @Test fun aSecondFingerTurnsAFollowIntoATwoFingerSwipe() {
        val f = Record(); layer.follower = f
        send(MotionEvent.ACTION_DOWN, 300f to 1500f); pause(15)
        send(MotionEvent.ACTION_MOVE, 300f to 1470f); pause(15)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 300f to 1470f, 700f to 1470f)
        for (i in 1..10) { pause(15); send(MotionEvent.ACTION_MOVE, 300f to 1470f - 60 * i, 700f to 1470f - 60 * i) }
        send(MotionEvent.ACTION_UP, 300f to 870f)
        assertEquals("cancel", f.seen.last()); assertEquals(listOf(Gesture.TWO_FINGER_UP), got)
    }

    @Test fun pagesRunBackwardsInRightToLeftLanguages() {
        RuntimeEnvironment.setQualifiers("+ar"); setUp()
        swipe(200f, 900f, 900f, 900f); assertEquals(1, pager.page)
        assertEquals("and it fills the screen", 0f, pager.getChildAt(1).translationX, .5f)
        swipe(200f, 900f, 900f, 900f); assertEquals(2, pager.page)
        swipe(900f, 900f, 200f, 900f); assertEquals(1, pager.page)
    }

    @Test fun swipingPastTheFirstPagePullsInTheFeed() {
        val seen = mutableListOf<String>(); var most = 0f
        val edge = object : PagedView.Edge {
            override var ready = false
            override fun start() { seen += "start" }
            override fun scroll(progress: Float) { most = maxOf(most, progress) }
            override fun end() { seen += "end" }
        }
        pager.edge = edge
        swipe(200f, 900f, 900f, 900f); assertEquals("not connected", emptyList<String>(), seen)
        edge.ready = true
        swipe(200f, 900f, 900f, 900f); assertEquals(listOf("start", "end"), seen); assertEquals(0, pager.page); assertTrue("$most", most in .6f..1f)
        swipe(900f, 900f, 200f, 900f); assertEquals("only at the first page", 1, pager.page); assertEquals(2, seen.size)
        swipe(200f, 900f, 900f, 900f); assertEquals(0, pager.page); assertEquals(2, seen.size)
    }

    @Test fun theFeedFollowsSteadilyWhileTheHomeScreenSlidesAway() {
        val seen = mutableListOf<Float>()
        pager.edge = object : PagedView.Edge {
            override val ready = true
            override fun start() {}
            override fun scroll(progress: Float) { seen += progress; pager.translationX = progress * pager.width }
            override fun end() {}
        }
        swipe(200f, 900f, 900f, 900f)
        assertTrue("$seen", seen.size > 3); assertEquals("never jumps back", seen.sorted(), seen)
    }

    @Test fun pagesStopAtTheEndsUnlessInfinite() {
        swipe(200f, 900f, 900f, 900f); assertEquals(0, pager.page)
        pager.infinite = true
        swipe(200f, 900f, 900f, 900f); assertEquals(2, pager.page)
        swipe(900f, 900f, 200f, 900f); assertEquals(0, pager.page)
    }

    @Test fun theFeedCanBePulledInFromAnyPage() {
        var pulled = 0f; var ended = 0
        pager.edge = object : PagedView.Edge { override val ready = true; override fun start() = Unit; override fun scroll(progress: Float) { pulled = progress }; override fun end() { ended++ } }
        pager.jumpTo(1); swipe(10f, 900f, 700f, 900f); assertEquals("an ordinary swipe turns the page", 0, pager.page); assertEquals(0, ended)
        pager.edgeAnywhere = true; pager.jumpTo(1); swipe(10f, 900f, 700f, 900f)
        assertEquals("the page stays", 1, pager.page); assertEquals(1, ended); assertTrue("$pulled", pulled > .5f)
        swipe(300f, 900f, 900f, 900f); assertEquals("from the middle it still turns the page", 0, pager.page)
    }
}
