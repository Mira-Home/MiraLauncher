package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import app.miralauncher.R
import app.miralauncher.settings.Shelf.show
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** A small picture with round corners, a line around it, and a tick if it is the one in use. Without anything to show, a place to add something. */
private class Thumb(c: Context, private val round: Float) : FrameLayout(c) {
    private val picture = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, round) } }
    private val tick = ImageView(c).apply { setImageResource(R.drawable.ic_tick); scaleType = ImageView.ScaleType.FIT_CENTER }
    init { addView(picture, LayoutParams(-1, -1)); val s = dp(22); addView(tick, LayoutParams(s, s, Gravity.TOP or Gravity.END).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) }); tick.setPadding(dp(3), dp(3), dp(3), dp(3)) }
    private var key: Any? = null
    fun set(e: Shelf.Entry, w: Int, h: Int, /** Of the tick. Null: without one. */ accent: Int?) {
        tick.visibility = if (e.inUse && accent != null) VISIBLE else GONE; if (accent != null) { tick.background = Look.rounded(accent, dp(11).toFloat()); tick.imageTintList = ColorStateList.valueOf(Look.textOn(accent)) }
        if (e.draw == null) { key = null; picture.setImageResource(R.drawable.ic_plus); picture.scaleType = ImageView.ScaleType.CENTER; picture.imageTintList = ColorStateList.valueOf(Color.WHITE) }
        else if (key != e.key) { key = e.key; picture.setImageDrawable(null); picture.imageTintList = null; picture.scaleType = ImageView.ScaleType.CENTER_CROP; picture.show(e, w, h) }
    }
    fun ring(wide: Int, color: Int, dashed: Boolean) { foreground = line(wide, color, round, if (dashed) dp(6).toFloat() else 0f) }
}
private fun line(wide: Int, color: Int, round: Float, dash: Float = 0f) = GradientDrawable().apply { cornerRadius = round; setStroke(wide, color, dash, dash * 2 / 3) }

/** All there are, small and side by side. The chosen one stands out and comes to the middle. */
@SuppressLint("ViewConstructor")
internal class Strip(c: Context, private val tap: (Int) -> Unit) : RecyclerView(c) {
    private var all: List<Shelf.Entry> = emptyList(); private var chosen = -1; private val w = dp(48); private val h = dp(72)
    private class Held(val box: FrameLayout, val thumb: Thumb) : ViewHolder(box)
    init {
        id = R.id.pick_strip; layoutManager = LinearLayoutManager(c, HORIZONTAL, false); itemAnimator = null; clipToPadding = false; setPadding(dp(19), 0, dp(19), 0); setHasFixedSize(false)
        adapter = object : Adapter<Held>() {
            override fun getItemCount() = all.size
            override fun onCreateViewHolder(p: ViewGroup, t: Int): Held { val x = Thumb(context, dp(14).toFloat()); return Held(FrameLayout(context).apply { layoutParams = LayoutParams(w + dp(10), h + dp(10)); addView(x, FrameLayout.LayoutParams(w, h, Gravity.CENTER)) }, x) }
            override fun onBindViewHolder(x: Held, i: Int) { val e = all[i]; val on = i == chosen
                x.thumb.set(e, w, h, null); x.thumb.ring(dp(if (e.draw == null) 2 else 1), if (e.draw == null) 0xBFFFFFFF.toInt() else 0x30FFFFFF, e.draw == null); x.box.foreground = if (on) line(dp(3), Color.WHITE, dp(19).toFloat()) else null
                x.box.contentDescription = listOfNotNull(e.name, context.str(R.string.theme_in_use).takeIf { e.inUse }).joinToString(", "); x.box.isSelected = on; x.box.setOnClickListener { tap(x.bindingAdapterPosition.takeIf { it >= 0 } ?: i) } }
        }
    }
    @SuppressLint("NotifyDataSetChanged") fun show(l: List<Shelf.Entry>, at: Int) { all = l; chosen = at; adapter!!.notifyDataSetChanged(); post { center(at, false) } }
    fun choose(i: Int) { if (i == chosen) return; val was = chosen; chosen = i; for (x in listOf(was, i)) if (x in all.indices) adapter!!.notifyItemChanged(x, Unit); center(i, true) }
    private fun center(i: Int, slow: Boolean) {
        if (i !in all.indices) return; val m = layoutManager as LinearLayoutManager
        if (!slow || width == 0) return m.scrollToPositionWithOffset(i, (width - w - dp(10)) / 2 - paddingLeft)
        m.startSmoothScroll(object : LinearSmoothScroller(context) { override fun calculateDtToFit(a: Int, b: Int, from: Int, to: Int, snap: Int) = from + (to - from) / 2 - (a + (b - a) / 2) }.apply { targetPosition = i })
    }
    // What is below it can be scrolled up and down with a finger on this, and this from side to side.
    override fun onSizeChanged(nw: Int, nh: Int, ow: Int, oh: Int) { super.onSizeChanged(nw, nh, ow, oh); if (nw != ow) post { center(chosen, false) } }
}

/** All there are, larger and below each other, in groups with a heading. */
@SuppressLint("ViewConstructor")
internal class Shelves(c: Context, groups: List<Pair<String, List<Shelf.Entry>>>, private val accent: Int) : RecyclerView(c) {
    private val rows: List<Any> = groups.filter { it.second.isNotEmpty() }.flatMap { (t, l) -> listOf<Any>(t) + l }
    private class Title(val words: TextView) : ViewHolder(words)
    private class Card(val box: LinearLayout, val thumb: Thumb, val name: TextView) : ViewHolder(box)
    private var n = 2; private var w = 0; private val tall get() = w * 196 / 107
    init {
        id = R.id.pick_all; clipToPadding = false; setPadding(dp(18), 0, dp(18), dp(16)); setHasFixedSize(true); itemAnimator = null
        val g = GridLayoutManager(c, 2); layoutManager = g; g.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(i: Int) = if (rows[i] is String) n else 1 }
        adapter = object : Adapter<ViewHolder>() {
            override fun getItemCount() = rows.size
            override fun getItemViewType(i: Int) = if (rows[i] is String) 0 else 1
            override fun onCreateViewHolder(p: ViewGroup, t: Int): ViewHolder {
                if (t == 0) return Title(TextView(context).apply { layoutParams = LayoutParams(-1, -2); textSize = 14f; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); always(accent); textAlignment = TEXT_ALIGNMENT_VIEW_START; setPadding(dp(6), dp(14), dp(6), dp(8)); androidx.core.view.ViewCompat.setAccessibilityHeading(this, true) })
                val x = Thumb(context, dp(18).toFloat()); val name = TextView(context).apply { textSize = 13f; always(Color.WHITE); gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(6), 0, 0) }
                return Card(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutParams = LayoutParams(-1, -2); setPadding(0, 0, 0, dp(6)); addView(FrameLayout(context).apply { addView(x, FrameLayout.LayoutParams(-1, tall).apply { val m = dp(5); setMargins(m, m, m, m) }) }, LinearLayout.LayoutParams(-1, -2)); addView(name, LinearLayout.LayoutParams(-1, -2)) }, x, name)
            }
            override fun onBindViewHolder(x: ViewHolder, i: Int) { val r = rows[i]
                if (x is Title) { x.words.text = r as String; return }
                x as Card; val e = r as Shelf.Entry; x.thumb.layoutParams.height = tall; x.thumb.set(e, w, tall, accent); x.thumb.ring(dp(if (e.draw == null) 2 else 1), if (e.draw == null) 0xBFFFFFFF.toInt() else 0x3DFFFFFF, e.draw == null); (x.thumb.parent as View).foreground = if (e.inUse) line(dp(5) / 2, accent, dp(23).toFloat()) else null
                x.name.text = e.name; x.box.isSelected = e.inUse; x.box.contentDescription = listOfNotNull(e.name, context.str(R.string.theme_in_use).takeIf { e.inUse }).joinToString(", "); x.box.id = if (e.draw == null) R.id.theme_add else R.id.theme_card; x.box.setOnClickListener { e.open() } }
        }
    }
    override fun onMeasure(ws: Int, hs: Int) {
        val room = MeasureSpec.getSize(ws) - paddingLeft - paddingRight; n = (room / dp(116)).coerceIn(2, 7); w = room / n - dp(10)
        (layoutManager as GridLayoutManager).let { if (it.spanCount != n) it.spanCount = n }; super.onMeasure(ws, hs)
    }
}
