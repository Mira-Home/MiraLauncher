package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.str

/**
 * One entry. With a [symbol] it is a button in the strip at the top, otherwise a line of its own.
 * [drag] is called when the entry is held or its handle touched, and starts dragging what it stands for.
 */
class MenuRow(val label: String, val icon: Bitmap? = null, val symbol: Int = 0, val drag: ((View) -> Unit)? = null, val act: () -> Unit)

/**
 * Long-press menu: what can be done with the icon as a strip of buttons, and what the app itself offers below. It points at
 * what it belongs to. It lives in the launcher window so a drag can continue underneath it.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility", "RtlHardcoded")
class PopupMenu(private val l: LauncherActivity, rows: List<MenuRow>, private val x0: Int, private val top: Int, private val bottom: Int) : FrameLayout(l) {
    private val bg = l.look.popup
    private val ink = Look.textOn(bg)
    /** One or two buttons and nothing else would be a tiny menu: those get lines of their own instead. */
    private val lines = rows.size <= 2
    private val strip = if (lines) emptyList() else rows.filter { it.symbol != 0 }
    private val stripColor = if (strip.size < rows.size) ColorUtils.blendARGB(bg, ink, .07f) else bg
    private val beak = dp(8)
    private var below = false
    private var beakX = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val card = ScrollView(l).apply { foreground = Look.rounded(0, dp(l.app.prefs[P.popupRadius]).toFloat()).apply { setStroke(dp(1), ColorUtils.setAlphaComponent(ink, 38)) } // a shadow alone does not show on a dark background
        background = l.look.panel(bg, dp(l.app.prefs[P.popupRadius]).toFloat()); elevation = dp(10).toFloat(); clipToOutline = true; isVerticalScrollBarEnabled = false }

    init {
        setWillNotDraw(false); clipChildren = false; clipToPadding = false
        val col = LinearLayout(l).apply { orientation = LinearLayout.VERTICAL }
        val names = strip.map { row -> NameText(l, 11f).apply { text = row.label; setTextColor(ink); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(1), dp(3), dp(1), 0) } }
        // As wide as the names need, and longer ones get more of it.
        val needs = names.map { maxOf(it.need(), dp(60)) }
        val width = minOf(maxOf(dp(230), needs.sum() + dp(8)), resources.displayMetrics.widthPixels - l.insets.left - l.insets.right - dp(16))
        if (strip.isNotEmpty()) col.addView(LinearLayout(l).apply {
            setBackgroundColor(stripColor); setPadding(dp(4), 0, dp(4), 0)
            strip.forEachIndexed { i, row -> addView(LinearLayout(l).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Look.pressable(stripColor, dp(8).toFloat())
                addView(ImageView(l).apply { setImageResource(row.symbol); imageTintList = ColorStateList.valueOf(ink) }, LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(names[i], LinearLayout.LayoutParams(-1, -2))
                setOnClickListener { l.closePopup(); row.act() }
            }, LinearLayout.LayoutParams(needs[i], dp(62), 1f)) }
        }, LinearLayout.LayoutParams(width, -2))
        for (row in rows) if (row !in strip) col.addView(LinearLayout(l).apply {
            gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(dp(14), 0, dp(6), 0); background = Look.pressable(bg, 0f)
            val icon = ImageView(l).apply { setImageBitmap(row.icon) }
            if (row.symbol != 0) { icon.setImageResource(row.symbol); icon.imageTintList = ColorStateList.valueOf(ink); addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) }) }
            else if (row.icon != null) addView(icon, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(12) })
            addView(TextView(l).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = row.label; textSize = 15f; setTextColor(ink); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            row.drag?.let { drag ->
                addView(ImageView(l).apply {
                    setImageResource(R.drawable.ic_handle); imageTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 110)); setPadding(dp(12), dp(12), dp(12), dp(12)); contentDescription = l.str(R.string.drag_to_home)
                    setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) drag(icon); false }
                }, LinearLayout.LayoutParams(dp(44), dp(46)))
                setOnLongClickListener { drag(icon); true }
            }
            setOnClickListener { l.closePopup(); row.act() }
        }, LinearLayout.LayoutParams(width, dp(48)))
        card.addView(col)
    }

    /** Above the icon if it fits there, otherwise below it. */
    fun show(root: ViewGroup, insets: Rect) {
        card.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val w = card.measuredWidth
        val room = root.height - insets.top - insets.bottom - dp(16) - beak
        val h = minOf(card.measuredHeight, room)
        val left = (x0 - w / 2).coerceIn(insets.left + dp(8), maxOf(insets.left + dp(8), root.width - insets.right - w - dp(8)))
        val above = top - h - beak - dp(2) >= insets.top + dp(8)
        below = !above && bottom + dp(2) + beak + h <= root.height - insets.bottom - dp(8)
        val corner = dp(l.app.prefs[P.popupRadius]) + beak
        beakX = (x0 - left).toFloat().coerceIn(minOf(corner, w / 2).toFloat(), maxOf(w - corner, w / 2).toFloat())
        paint.color = if (below && strip.isNotEmpty()) stripColor else bg
        addView(card, LayoutParams(w, h).apply { topMargin = beak; bottomMargin = beak })
        // Placed from the left, whichever way the language runs: x counts from there.
        root.addView(this, LayoutParams(w, h + 2 * beak, Gravity.TOP or Gravity.LEFT))
        x = left.toFloat()
        y = (when { above -> top - h - 2 * beak - dp(2); below -> bottom + dp(2); else -> { beakX = -1f; insets.top + dp(8) } }).toFloat()
        val ms = l.look.ms(140)
        if (ms > 0) {
            pivotX = maxOf(beakX, 0f); pivotY = if (below) 0f else h + 2f * beak
            alpha = 0f; scaleX = .85f; scaleY = .85f; animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ms).start()
        }
    }

    override fun onDraw(c: Canvas) {
        if (beakX < 0) return
        val b = beak.toFloat(); val base = if (below) b + 1 else height - b - 1; val tip = if (below) 0f else height.toFloat()
        c.drawPath(Path().apply { moveTo(beakX - b, base); lineTo(beakX, tip); lineTo(beakX + b, base); close() }, paint)
    }
}
