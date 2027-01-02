package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.TextField
import app.miralauncher.ui.dp

/** Asks for an exact number. */
internal fun typed(c: Context, title: String, low: Int, high: Int, now: Int, done: (Int) -> Unit) {
    val field = TextField(c).apply { id = R.id.bench_number; inputType = InputType.TYPE_CLASS_NUMBER; setText(now.toString()); selectAll(); gravity = Gravity.CENTER }
    val box = FrameLayout(c).apply { setPadding(c.dp(24), c.dp(8), c.dp(24), 0); addView(field) }
    val d = Question(c).setTitle(c.str(R.string.value_between, title, low, high)).setView(box)
        .setPositiveButton(android.R.string.ok) { _, _ -> field.text.toString().toIntOrNull()?.let { done(it.coerceIn(low, high)) } }.setNegativeButton(android.R.string.cancel, null).create()
    d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    d.show(); field.requestFocus()
}

/** One of several of which one is chosen, as a screen reader tells it. */
internal class OneOf(private val on: Boolean) : View.AccessibilityDelegate() {
    @Suppress("DEPRECATION") override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = RadioButton::class.java.name; n.isCheckable = true; n.isChecked = on }
}

/** The controls of the studios. All of them lie on [GROUND], and what is chosen has the [accent]. */
internal class Bits(private val c: Context, var accent: Int) {
    private fun dp(n: Int) = c.dp(n)
    fun words(size: Float, color: Int = Color.WHITE) = TextView(c).apply { textSize = size; always(color); gravity = Gravity.CENTER }

    /** [on]: whether it is the chosen one. A [toggle] stands by itself, and the others take turns. */
    class Pill(val name: String, val on: Boolean, val id: Int = View.NO_ID, val toggle: Boolean = false, val act: () -> Unit)
    fun pills(all: List<Pill>): View = Lines(c, middle = true).apply {
        for (p in all) addView(words(14f, if (p.on) Look.textOn(accent) else Color.WHITE).apply {
            id = p.id; text = p.name; minHeight = dp(44); setPadding(dp(18), dp(6), dp(18), dp(6)); isSelected = p.on; background = Look.pressable(if (p.on) accent else SOFT, dp(22).toFloat())
            accessibilityDelegate = OneOf(p.on); setOnClickListener { if (p.toggle || !p.on) p.act() }
        }, LinearLayout.LayoutParams(-2, -2))
    }

    /** A number from [low] to [high] that a finger can move, and that can be typed by a tap on it. [move] is told on the way, and whether that is over. */
    class Level(val name: String, val now: Int, val low: Int, val high: Int, val unit: String = "%", val step: Int = 1, val id: Int = View.NO_ID, val move: (Int, Boolean) -> Unit)
    private fun level(l: Level): View {
        val value = words(14f).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; minHeight = dp(40); minWidth = dp(48); background = Look.pressable(0, dp(10).toFloat()); setPadding(dp(6), 0, dp(6), 0) }
        fun say(n: Int) { value.text = if (l.unit.length > 1) "$n ${l.unit}" else "$n${l.unit}"; value.contentDescription = c.str(R.string.bench_type, l.name, value.text) }
        val bar = SeekBar(c).apply {
            id = l.id; max = (l.high - l.low) / l.step; progress = (l.now - l.low) / l.step; contentDescription = l.name; minimumHeight = dp(36)
            progressTintList = ColorStateList.valueOf(accent); thumbTintList = ColorStateList.valueOf(accent); progressBackgroundTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var held = false
                override fun onProgressChanged(s: SeekBar, n: Int, user: Boolean) { if (!user) return; val v = l.low + n * l.step; say(v); l.move(v, !held) } // the keys and a screen reader do not hold it
                override fun onStartTrackingTouch(s: SeekBar) { held = true }
                override fun onStopTrackingTouch(s: SeekBar) { held = false; l.move(l.low + s.progress * l.step, true) }
            })
        }
        say(l.now); value.setOnClickListener { typed(c, l.name, l.low, l.high, l.low + bar.progress * l.step) { l.move(it, true) } }
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(dp(12), 0, dp(6), 0)
                addView(words(14f, DIM).apply { text = l.name; gravity = Gravity.CENTER_VERTICAL or Gravity.START; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f)); addView(value, LinearLayout.LayoutParams(-2, -2)) }, LinearLayout.LayoutParams(-1, -2))
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
    }
    /** Two next to each other. A last one without another beside it is as wide as both. */
    fun levels(all: List<Level>): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        for (two in all.chunked(2)) addView(LinearLayout(c).apply { gravity = Gravity.BOTTOM; for (l in two) addView(level(l), LinearLayout.LayoutParams(0, -2, 1f)) }, LinearLayout.LayoutParams(-1, -2))
    }

    /** Colors to tap, and a plus for any other. [now] is among them even if it is none of these. With [auto], the first one leaves it to Mira. */
    fun colors(name: String, now: Int, auto: Int? = null, all: List<Int> = COLORS, take: (Int) -> Unit): View = Lines(c, middle = true).apply {
        val shown = (if (now == 0 && auto != null || now in all) emptyList() else listOf(now)) + all
        fun dot(color: Int, half: Boolean, on: Boolean, words: String, act: () -> Unit) = addView(View(c).apply { minimumWidth = dp(44); minimumHeight = dp(44); background = Dot(color, half, on, accent, dp(1).toFloat()); contentDescription = words; isSelected = on; accessibilityDelegate = OneOf(on); setOnClickListener { act() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
        if (auto != null) dot(auto, true, now == 0, c.str(R.string.automatic)) { take(0) }
        for (x in shown) dot(x, false, x == now, "#%06X".format(x and 0xFFFFFF)) { take(x) }
        addView(ImageView(c).apply { setImageResource(R.drawable.ic_plus); imageTintList = ColorStateList.valueOf(Color.WHITE); scaleType = ImageView.ScaleType.CENTER_INSIDE; setPadding(dp(12), dp(12), dp(12), dp(12)); contentDescription = c.str(R.string.bench_color_more); background = Look.pressable(SOFT, dp(22).toFloat())
            setOnClickListener { Pickers.color(c, name, now, auto, if (auto == null) null else ({ take(0) })) { take(it) } } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    }

    /** One of several pictures with its name below. */
    class Tile(val name: String, val on: Boolean, val picture: Drawable?, val act: () -> Unit)
    /** As many in a row as there should be, but fewer where their names would not fit. [put] gets the place for each picture. */
    fun tiles(all: List<Tile>, columns: Int, size: Int = 52, named: Boolean = true, least: Int = if (named) 68 else 44, put: (Int, ImageView) -> Unit = { _, _ -> }): View = Grid(c, columns, maxOf(dp(least), if (!named) 0 else words(12f).paint.let { p -> all.maxOf { t -> t.name.split(' ', '\n').maxOf(p::measureText) } }.toInt() + dp(9))).apply {
        for ((i, t) in all.withIndex()) addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; isSelected = t.on; contentDescription = t.name; accessibilityDelegate = OneOf(t.on); setPadding(dp(3), dp(6), dp(3), dp(6))
            background = Look.pressable(if (t.on) ColorUtils.setAlphaComponent(accent, 0x38) else 0, dp(14).toFloat()).apply { if (t.on) (getDrawable(0) as GradientDrawable).setStroke(dp(2), accent) }
            addView(ImageView(c).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; setImageDrawable(t.picture); put(i, this) }, LinearLayout.LayoutParams(dp(size), dp(size)))
            if (named) addView(words(12f).apply { text = t.name; maxLines = 4; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(4), 0, 0); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-1, -2))
            setOnClickListener { t.act() }
        })
    }

    fun round(@DrawableRes sign: Int, @StringRes name: Int, ground: Int = 0, act: () -> Unit) = ImageView(c).apply {
        setImageResource(sign); imageTintList = ColorStateList.valueOf(Color.WHITE); scaleType = ImageView.ScaleType.CENTER; contentDescription = c.str(name); androidx.appcompat.widget.TooltipCompat.setTooltipText(this, c.str(name)); background = Look.pressable(ground, dp(24).toFloat()); setOnClickListener { act() }
    }

    companion object {
        const val GROUND = 0xFF2A2533.toInt(); const val SOFT = 0xFF453F4E.toInt(); const val DIM = 0xFFC9C6D0.toInt()
        val COLORS = listOf(0xFF26325C, 0xFFFFFFFF, 0xFF16181D, 0xFFE5542D, 0xFFF0A52C, 0xFF43A860, 0xFF2B87B8, 0xFFFF5FC4).map { it.toInt() }
    }

    private class Dot(private val color: Int, private val half: Boolean, private val on: Boolean, private val accent: Int, private val d: Float) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(v: Canvas) {
            val x = bounds.exactCenterX(); val y = bounds.exactCenterY(); val r = 15 * d; p.style = Paint.Style.FILL; p.color = color or Color.BLACK; v.drawCircle(x, y, r, p)
            if (half) { p.color = if (Look.textOn(color) == Color.WHITE) Color.WHITE else 0xFF16181D.toInt(); v.save(); v.rotate(-45f, x, y); v.drawArc(x - r, y - r, x + r, y + r, 180f, 180f, true, p); v.restore() }
            p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = 0x80FFFFFF.toInt(); v.drawCircle(x, y, r, p); if (on) { p.strokeWidth = 2.5f * d; p.color = accent; v.drawCircle(x, y, 19 * d, p) }
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}

/** Equal columns, each row as high as the highest in it. Never more than [most], and none narrower than [least]. */
@SuppressLint("ViewConstructor")
internal class Grid(c: Context, private val most: Int, private val least: Int) : android.view.ViewGroup(c) {
    private var n = most; private var tall = IntArray(0)
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); n = (w / least).coerceIn(1, most); tall = IntArray((childCount + n - 1) / n)
        for (i in 0 until childCount) getChildAt(i).run { measure(MeasureSpec.makeMeasureSpec(w / n, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED); tall[i / n] = maxOf(tall[i / n], measuredHeight) }
        setMeasuredDimension(w, tall.sum())
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = width / n; val side = if (childCount < n) (width - w * childCount) / 2 else (width - w * n) / 2; val k = minOf(n, childCount); var y = 0
        for (i in 0 until childCount) { if (i > 0 && i % n == 0) y += tall[i / n - 1]; val x = side + (if (layoutDirection == LAYOUT_DIRECTION_RTL) k - 1 - i % n else i % n) * w; getChildAt(i).layout(x, y, x + w, y + tall[i / n]) }
    }
}

/** The tabs of a studio, between what is seen and what can be set. The open one runs into the panel below. */
@SuppressLint("ViewConstructor")
internal class TabBar(c: Context, private val bits: Bits, private val names: List<String>, private val pick: (Int) -> Unit) : HorizontalScrollView(c) {
    class One(val box: LinearLayout, val picture: ImageView, val name: TextView, val dot: View)
    val all = names.mapIndexed { i, n ->
        val picture = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER }; val dot = View(c).apply { visibility = INVISIBLE }
        val name = bits.words(12f).apply { text = n; isSingleLine = true }
        One(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; contentDescription = n; setPadding(dp(5), dp(6), dp(5), dp(6)); setOnClickListener { pick(i) }
            addView(FrameLayout(c).apply { addView(picture, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER)); addView(dot, FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP or Gravity.END)) }, LinearLayout.LayoutParams(dp(36), dp(28)))
            addView(name, LinearLayout.LayoutParams(-2, -2))
        }, picture, name, dot)
    }
    init {
        isFillViewport = true; isHorizontalScrollBarEnabled = false
        addView(LinearLayout(c).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), 0, dp(4), 0); for (t in all) addView(t.box, LinearLayout.LayoutParams(-2, -1)) })
    }
    /** All of them are to be seen at once, so where the letters are wide, there is less space around them, and in the end they are a little smaller. */
    override fun onMeasure(w: Int, h: Int) {
        val row = getChildAt(0) as LinearLayout; val room = MeasureSpec.getSize(w) - row.paddingLeft - row.paddingRight
        for ((size, pad) in listOf(12f to 5, 12f to 3, 12f to 1, 11f to 1, 10f to 1)) {
            if (all[0].name.textSize != sp(size) || all[0].box.paddingLeft != dp(pad)) for (t in all) { t.name.textSize = size; t.box.setPadding(dp(pad), dp(6), dp(pad), dp(6)) }
            if (all.sumOf { t -> maxOf(dp(36), kotlin.math.ceil(t.name.paint.measureText(t.name.text.toString())).toInt()) + 2 * dp(pad) } <= room) break
        }
        super.onMeasure(w, h)
    }
    private fun sp(x: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, x, resources.displayMetrics)
    fun choose(at: Int) {
        val r = dp(14).toFloat()
        all.forEachIndexed { i, t -> val on = i == at; t.box.isSelected = on; t.name.always(if (on) bits.accent else Color.WHITE); t.dot.background = Look.rounded(bits.accent, r)
            t.box.background = GradientDrawable().apply { setColor(if (on) Bits.GROUND else 0); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            t.box.accessibilityDelegate = object : AccessibilityDelegate() { override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.isSelected = on; androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(n).roleDescription = context.str(R.string.bench_tab) } } }
        post { all[at].box.let { b -> if (b.left < scrollX || b.right > scrollX + width) smoothScrollTo(b.left - dp(24), 0) } }
    }
    fun changed(at: Int, yes: Boolean) { all[at].dot.visibility = if (yes) VISIBLE else INVISIBLE }
}
