package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView

/**
 * The drawer's scrolling list of [rows] rows, each [rowHeight] high. If all of them nearly fit, they do: the space below the last one goes,
 * and each row gives up to [give] pixels of the space around its icon, rather than leaving a page that scrolls by a sliver.
 */
@SuppressLint("ViewConstructor")
class AppList(context: Context, private val rows: Int, private val rowHeight: Int, private val give: Int) : RecyclerView(context) {
    private val below = dp(24)
    private var each = rowHeight

    init { overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS }

    override fun onMeasure(ws: Int, hs: Int) {
        val room = MeasureSpec.getSize(hs) - paddingTop
        val fits = rows > 0 && room >= rows * (rowHeight - give)
        val h = if (fits) minOf(rowHeight, room / rows) else rowHeight
        val gap = if (fits) (room - rows * h).coerceIn(0, below) else below
        if (gap != paddingBottom) setPadding(paddingLeft, paddingTop, paddingRight, gap)
        if (h != each) {
            each = h
            for (i in 0 until childCount) getChildAt(i).requestLayout()
            setItemViewCacheSize(0); setItemViewCacheSize(2) // those waiting off screen still have the old height
        }
        super.onMeasure(ws, hs)
    }

    /** One place in the grid. */
    class Row(private val list: AppList) : FrameLayout(list.context) {
        override fun onMeasure(ws: Int, hs: Int) = super.onMeasure(ws, MeasureSpec.makeMeasureSpec(list.each, MeasureSpec.EXACTLY))
    }
}
