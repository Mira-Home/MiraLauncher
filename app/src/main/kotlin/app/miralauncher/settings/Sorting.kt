package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp
import kotlin.math.abs

/** Things that the user puts in order, each on a [SortRow]. [moved] gets their ids in the new one. */
class Sorting(private val moved: (List<String>) -> Unit) {
    val rows = ArrayList<SortRow>()
    fun moved() = moved(rows.map { it.id })
    /** Only the places of the two are other ones then: what is above and below all of them stays there. */
    fun move(from: SortRow, to: Int) {
        val at = rows.map { it.order }; rows.remove(from); rows.add(to, from); rows.forEachIndexed { i, x -> x.order = at[i] }
    }
}

/**
 * One of them: a handle to drag it by, its picture, its name and whether it is used. Without [on] that is not up to the user.
 * What has a [delete] can be swiped away.
 */
@SuppressLint("ViewConstructor")
class SortRow(c: Context, val id: String, private val all: Sorting, name: String, about: String?, private val picture: (ImageView) -> Unit, private var on: Boolean?, private val turn: (Boolean) -> Unit, val delete: (() -> Unit)? = null, private val open: (() -> Unit)? = null) : Preference(c) {
    init { layoutResource = R.layout.sample; title = name; summary = about; all.rows += this }
    val sorting get() = all
    private var mark: CheckBox? = null

    @SuppressLint("ClickableViewAccessibility") // The handle has no click of its own. Without a finger, the row can be moved by what TalkBack offers for it.
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h); val c = context; val box = h.itemView as ViewGroup; box.removeAllViews(); box.setTag(R.id.sort_row, this)
        box.background = Look.pressable(Color.TRANSPARENT, 0f); box.setOnClickListener { open?.invoke() ?: toggle() }
        val ink = c.colorOf(android.R.attr.textColorPrimary); val faint = c.colorOf(android.R.attr.textColorSecondary)
        box.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = c.dp(60)
            addView(ImageView(c).apply {
                id = R.id.sort_handle; setImageResource(R.drawable.ic_handle); imageTintList = android.content.res.ColorStateList.valueOf(faint); scaleType = ImageView.ScaleType.CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setOnTouchListener { v, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) { generateSequence(v.parent) { it.parent }.firstOrNull { it is RecyclerView }?.let { l -> ((l as View).getTag(R.id.sort_row) as? Sorter)?.startDrag((l as RecyclerView).findContainingViewHolder(v)!!) } }; true }
            }, LinearLayout.LayoutParams(c.dp(48), c.dp(56)))
            addView(ImageView(c).apply { picture(this); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(c.dp(36), c.dp(36)).apply { marginEnd = c.dp(14) })
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, c.dp(8), 0, c.dp(8))
                addView(TextView(c).apply { text = title; textSize = 16f; setTextColor(ink); textAlignment = View.TEXT_ALIGNMENT_VIEW_START })
                summary?.takeIf { it.isNotEmpty() }?.let { s -> addView(TextView(c).apply { text = s; textSize = 14f; setTextColor(faint); textAlignment = View.TEXT_ALIGNMENT_VIEW_START }) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(FrameLayout(c).apply {
                val v = this@SortRow.on ?: return@apply
                // What opens something has its box as a place of its own to touch.
                val b = AppCompatCheckBox(c).apply { isChecked = v; isClickable = false; isFocusable = false; background = null; minWidth = 0; minimumWidth = 0; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; mark = b
                addView(b, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); id = R.id.sort_mark
                if (open == null) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO else { background = Look.pressable(0, c.dp(28).toFloat()); setOnClickListener { toggle() } }
                contentDescription = title; ticks(this) { b.isChecked }
            }, LinearLayout.LayoutParams(c.dp(56), c.dp(56)).apply { marginEnd = c.dp(4) })
        }, FrameLayout.LayoutParams(-1, -2))
        if (open == null) ticks(box) { on == true } else ViewCompat.setAccessibilityDelegate(box, null)
        // For whoever cannot drag.
        val at = all.rows.indexOf(this)
        for (x in listOf(R.id.sort_up, R.id.sort_down, R.id.sort_delete)) ViewCompat.removeAccessibilityAction(box, x)
        fun offer(name: Int, f: () -> Unit) = ViewCompat.addAccessibilityAction(box, c.str(name)) { _, _ -> f(); true }
        if (at > 0) offer(R.string.move_earlier) { all.move(this, all.rows.indexOf(this) - 1); all.moved() }
        if (at < all.rows.size - 1) offer(R.string.move_later) { all.move(this, all.rows.indexOf(this) + 1); all.moved() }
        delete?.let { offer(R.string.delete, it) }
    }
    private fun toggle() { val v = !(on ?: return); on = v; mark?.isChecked = v; turn(v) }
    private fun ticks(v: View, now: () -> Boolean) = ViewCompat.setAccessibilityDelegate(v, object : androidx.core.view.AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(v: View, n: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(v, n); n.className = CheckBox::class.java.name; n.isCheckable = true
            n.setChecked(if (now()) androidx.core.view.accessibility.AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE else androidx.core.view.accessibility.AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE)
        }
    })
}

/** Lets the rows of a [Sorting] be dragged within it and swiped out of it. */
class Sorter private constructor(private val list: RecyclerView, private val how: How) : ItemTouchHelper(how) {
    private class How(private val list: RecyclerView) : ItemTouchHelper.Callback() {
        private fun row(h: RecyclerView.ViewHolder) = h.itemView.getTag(R.id.sort_row) as? SortRow
        /** The list is told a moment later that two rows have changed places. Until then it would change them back. */
        private var waits = false
        private var order: List<String>? = null
        private val bin = ContextCompat.getDrawable(list.context, R.drawable.ic_uninstall)!!.mutate().apply { setTint(Color.WHITE) }
        private val red = Paint().apply { color = 0xFFB3261E.toInt() }

        override fun getMovementFlags(l: RecyclerView, h: RecyclerView.ViewHolder) = row(h)?.let { makeMovementFlags(UP or DOWN, if (it.delete != null) LEFT or RIGHT else 0) } ?: 0
        /** Half over another is enough. Otherwise a row would have to be dragged beyond the first place to get there. */
        override fun chooseDropTarget(h: RecyclerView.ViewHolder, over: MutableList<RecyclerView.ViewHolder>, x: Int, y: Int): RecyclerView.ViewHolder? {
            val v = h.itemView; fun mid(o: RecyclerView.ViewHolder) = (o.itemView.top + o.itemView.bottom) / 2
            return if (y < v.top) over.filter { it.itemView.top < v.top && y < mid(it) }.minByOrNull(::mid) else over.filter { it.itemView.top > v.top && y + v.height > mid(it) }.maxByOrNull(::mid)
        }
        override fun canDropOver(l: RecyclerView, h: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder) = row(h)?.sorting.let { it != null && it === row(to)?.sorting }

        override fun onMove(l: RecyclerView, h: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
            val a = row(h) ?: return false; val b = row(to) ?: return false; if (waits) return false
            waits = true; a.sorting.move(a, a.sorting.rows.indexOf(b)); list.post { waits = false }
            list.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); return true
        }
        override fun onSelectedChanged(h: RecyclerView.ViewHolder?, state: Int) {
            super.onSelectedChanged(h, state); val s = h?.let(::row) ?: return
            if (state == ACTION_STATE_DRAG) { order = s.sorting.rows.map { it.id }; h.itemView.background = Look.rounded(list.context.colorOf(android.R.attr.colorBackground), 0f); h.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
        }
        override fun clearView(l: RecyclerView, h: RecyclerView.ViewHolder) {
            super.clearView(l, h); val s = row(h) ?: return; val was = order ?: return
            order = null; h.itemView.background = Look.pressable(Color.TRANSPARENT, 0f); if (s.sorting.rows.map { it.id } != was) s.sorting.moved()
        }
        override fun onSwiped(h: RecyclerView.ViewHolder, way: Int) { row(h)?.delete?.invoke() }

        override fun onChildDraw(c: Canvas, l: RecyclerView, h: RecyclerView.ViewHolder, x: Float, y: Float, state: Int, touched: Boolean) {
            if (state == ACTION_STATE_SWIPE && x != 0f) h.itemView.let { v ->
                val t = v.top.toFloat(); val b = v.bottom.toFloat(); val s = l.dp(24); val gap = l.dp(20); val mid = (v.top + v.bottom) / 2; val left = if (x > 0) v.left + gap else v.right - gap - s
                c.save(); if (x > 0) c.clipRect(v.left.toFloat(), t, v.left + x, b) else c.clipRect(v.right + x, t, v.right.toFloat(), b)
                c.drawRect(v.left.toFloat(), t, v.right.toFloat(), b, red); if (abs(x) > gap) { bin.setBounds(left, mid - s / 2, left + s, mid + s / 2); bin.draw(c) }; c.restore()
            }
            super.onChildDraw(c, l, h, x, y, state, touched)
        }
        private fun View.dp(n: Int) = context.dp(n)
    }

    companion object { fun on(list: RecyclerView) = Sorter(list, How(list)).also { it.attachToRecyclerView(list); list.setTag(R.id.sort_row, it) } }
}
