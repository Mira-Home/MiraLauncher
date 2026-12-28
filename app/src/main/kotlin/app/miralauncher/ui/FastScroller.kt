package app.miralauncher.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Draggable scrollbar with a letter bubble, [thick] times as wide as usual. [offsetAt] is how far from the top a row belongs. */
class FastScroller(private val rv: RecyclerView, internal val color: Int, private val thick: Int = 1, private val offsetAt: (Int) -> Int = { 0 }, /** How much at the top is covered by something else. */ private val head: () -> Int = { 0 }, private val nameAt: (Int) -> String) : RecyclerView.ItemDecoration(), RecyclerView.OnItemTouchListener {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var active = false
    private var y = 0f
    private var letter = ""

    init { rv.addOnItemTouchListener(this) }

    override fun onDrawOver(c: Canvas, p: RecyclerView, s: RecyclerView.State) {
        val range = p.computeVerticalScrollRange(); val extent = p.computeVerticalScrollExtent()
        val h = p.height.toFloat(); val thumb = p.dp(44).toFloat()
        if (range <= extent || h <= thumb) return
        val w = p.dp(if (active) 6 else 3).toFloat() * thick
        val from = head().toFloat(); val top = if (active) (y - thumb / 2).coerceIn(from, maxOf(from, h - thumb)) else from + (h - from - thumb) * p.computeVerticalScrollOffset() / (range - extent)
        paint.color = color; paint.alpha = if (active) 230 else 140
        val left = if (p.rtl) p.dp(3).toFloat() else p.width - w - p.dp(3)
        c.drawRoundRect(left, top, left + w, top + thumb, w, w, paint)
        if (active && letter.isNotEmpty()) {
            val r = p.dp(28).toFloat(); val cx = if (p.rtl) p.dp(56).toFloat() else p.width - p.dp(56).toFloat(); val cy = (top + thumb / 2).coerceIn(r, maxOf(r, h - r))
            paint.alpha = 230; c.drawCircle(cx, cy, r, paint)
            paint.color = Look.textOn(color); paint.textAlign = Paint.Align.CENTER; paint.textSize = r
            c.drawText(letter, cx, cy + r * .36f, paint)
        }
    }

    override fun onInterceptTouchEvent(p: RecyclerView, e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && (if (p.rtl) p.width - e.x else e.x) > p.width - p.dp(24) && p.computeVerticalScrollRange() > p.height) {
            active = true; p.parent.requestDisallowInterceptTouchEvent(true); scroll(e.y); return true
        }
        return active
    }

    override fun onTouchEvent(p: RecyclerView, e: MotionEvent) {
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { active = false; p.invalidate() } else scroll(e.y)
    }

    override fun onRequestDisallowInterceptTouchEvent(d: Boolean) = Unit

    private fun scroll(to: Float) {
        y = to
        val n = rv.adapter?.itemCount ?: return
        if (n == 0) return
        val i = ((to - head()) / (rv.height - head()) * n).toInt().coerceIn(0, n - 1)
        (rv.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(i, offsetAt(i))
        letter = nameAt(i).trim().take(1).uppercase()
        rv.invalidate()
    }
}
