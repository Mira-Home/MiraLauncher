package app.miralauncher.settings

import android.annotation.SuppressLint
import android.app.WallpaperColors
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.TextField
import app.miralauncher.ui.Wall
import app.miralauncher.ui.dp
import kotlin.math.roundToInt

/**
 * Asks for a color: mixed on a square, a bar for the hue and one for the opacity, or picked from colors that go together, are on the wallpaper or are already used.
 * One that need not be set, which is 0 then, starts as what it is by itself, [auto].
 */
@SuppressLint("SetTextI18n")
internal class ColorPicker(private val c: Context, title: String, set: Int, auto: Int?, reset: (() -> Unit)?, done: (Int) -> Unit) {
    private val start = if (set == 0 && auto != null) auto else set
    private var color = start
    /** Kept by themselves: gray has no hue and black no saturation, yet neither should jump away while someone is choosing. */
    private val hsv = FloatArray(3)
    private var busy = false
    private val ink = c.colorOf(android.R.attr.textColorPrimary)
    private val ground = c.screen?.shades?.bar?.ground ?: c.colorOf(android.R.attr.colorBackgroundFloating)
    private val sheet = ColorUtils.setAlphaComponent(ink, 0x12)

    private val square = Square()
    private val hue = Bar(R.string.hue, 360) { w -> LinearGradient(0f, 0f, w, 0f, IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f % 360, 1f, 1f)) }, null, Shader.TileMode.CLAMP) }
    private val opacity = Bar(R.string.opacity, 255) { w -> LinearGradient(0f, 0f, w, 0f, color and 0xFFFFFF, color or (255 shl 24), Shader.TileMode.CLAMP) }
    private val hex = TextField(c).apply { id = R.id.color_hex; setSingleLine(); textSize = 16f; background = null; setPaddingRelative(c.dp(10), 0, c.dp(4), 0); minHeight = c.dp(48); textDirection = View.TEXT_DIRECTION_LTR; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
    private val patch = View(c).apply { background = Patch(c, c.dp(7).toFloat()) }
    private val presets = Presets()

    init {
        val low = c.resources.configuration.run { screenHeightDp < 480 && screenWidthDp > screenHeightDp }
        val field = android.widget.FrameLayout(c).apply { addView(square); addView(presets.view) }
        val halves = listOf(R.string.color_custom to R.id.color_custom, R.string.color_presets to R.id.color_presets).map { (name, of) -> TextView(c).apply { id = of; text = c.str(name); textSize = 15f; gravity = Gravity.CENTER; minHeight = c.dp(48); setPadding(c.dp(8), c.dp(4), c.dp(8), c.dp(4)); typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) } }
        // Large text on a narrow screen: what does not fit next to the rest gets a line of its own.
        val across = c.resources.displayMetrics.widthPixels - c.dp(48 + 40); val room = if (low) across / 2 else across; val buttons = c.dp(2 * 58)
        val crowded = hex.paint.measureText("#FFCCDD00") + c.dp(12 + 28 + 14) + buttons > room; val need = halves.maxOf { v -> v.text.split(' ').maxOf { v.paint.measureText(it) } } + c.dp(28)
        val split = need > (across - c.dp(58)) / 2
        val tabs = LinearLayout(c).apply { background = Look.rounded(sheet, c.dp(14).toFloat()); if (split && need > across / 2) orientation = LinearLayout.VERTICAL }
        val keys = LinearLayout(c).apply { gravity = Gravity.END; addView(button(R.drawable.ic_copy, R.string.color_copy, R.id.color_copy) { copy() }, small()); addView(button(R.drawable.ic_paste, R.string.color_paste, R.id.color_paste) { paste() }, small()) }
        val code = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; if (crowded) orientation = LinearLayout.VERTICAL
            addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL; background = Look.rounded(sheet, c.dp(14).toFloat()); setPaddingRelative(c.dp(12), 0, 0, 0); layoutDirection = View.LAYOUT_DIRECTION_LTR // as the code itself, in every language
                addView(patch, LinearLayout.LayoutParams(c.dp(28), c.dp(28))); addView(hex, LinearLayout.LayoutParams(0, -2, 1f))
            }, if (crowded) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))
            addView(keys, LinearLayout.LayoutParams(if (crowded) -1 else -2, -2).apply { if (crowded) topMargin = c.dp(8) })
        }
        val bars = listOf(hue, opacity); val names = bars.map { it.label }
        val controls = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; addView(code); val wide = names.maxOf { it.measure(0, 0); it.measuredWidth }; val above = wide > room * .4f
            for (b in bars) addView(LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; if (above) { orientation = LinearLayout.VERTICAL; gravity = Gravity.START }; addView(b.label, LinearLayout.LayoutParams(if (above) -1 else wide, -2)); addView(b.bar, if (above) LinearLayout.LayoutParams(-1, c.dp(48)) else LinearLayout.LayoutParams(0, c.dp(48), 1f)) }.also { b.row = it }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(6) })
        }
        val body = LinearLayout(c).apply {
            orientation = if (low) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL; val high = if (low) c.dp(168) else c.dp(200)
            addView(field, if (low) LinearLayout.LayoutParams(0, high, 1f).apply { marginEnd = c.dp(16) } else LinearLayout.LayoutParams(-1, high).apply { bottomMargin = c.dp(12) })
            addView(controls, if (low) LinearLayout.LayoutParams(0, -2, 1.15f) else LinearLayout.LayoutParams(-1, -2))
        }
        val tick = button(R.drawable.ic_tick, android.R.string.ok, R.id.color_done) {}.apply { background = pressable(ink); imageTintList = ColorStateList.valueOf(ground) }
        val all = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setPadding(c.dp(24), c.dp(12), c.dp(24), c.dp(if (auto != null) 0 else 20))
            addView(LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; if (split) { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }; addView(tabs, if (split) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f)); addView(tick, small().apply { if (split) topMargin = c.dp(8) }) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = c.dp(14) })
            addView(body)
        }
        fun turn(to: Int) {
            halves.forEachIndexed { i, v -> val on = i == to; v.isSelected = on; v.background = pressable(if (on) ink else 0); v.always(if (on) ground else ink) }
            square.visibility = if (to == 0) View.VISIBLE else View.INVISIBLE; presets.view.visibility = if (to == 1) View.VISIBLE else View.GONE; hue.row.visibility = if (to == 0) View.VISIBLE else View.GONE
            if (to == 1) presets.show()
        }
        halves.forEachIndexed { i, v -> tabs.addView(v, if (tabs.orientation == LinearLayout.VERTICAL) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -1, 1f)); v.setOnClickListener { turn(i) } }

        hue.moved = { hsv[0] = it.toFloat().coerceAtMost(359.9f); if (hsv[1] == 0f && hsv[2] == 0f) { hsv[1] = 1f; hsv[2] = 1f }; mixed() }
        opacity.moved = { take(ColorUtils.setAlphaComponent(color, it), hue = false) }
        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun afterTextChanged(s: Editable) { if (!busy) read(s)?.takeIf { it != color }?.let { take(it, text = false) } }
        })
        take(start); turn(0)
        val b = Question(c).setTitle(title).setView(ScrollView(c).apply { isFillViewport = true; addView(all) })
        if (auto != null) b.setNeutralButton(R.string.color_automatic) { _, _ -> reset?.invoke() ?: done(0) }
        val d: AlertDialog = b.show(); tick.setOnClickListener { d.dismiss(); if (color != start) done(color) }
        // Its field would otherwise bring up the keyboard before anyone has asked for it.
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
    }

    private fun small() = LinearLayout.LayoutParams(c.dp(48), c.dp(48)).apply { marginStart = c.dp(10) }
    private fun pressable(color: Int) = Look.pressable(color, c.dp(14).toFloat())
    private fun button(icon: Int, name: Int, of: Int, f: () -> Unit) = ImageView(c).apply {
        id = of; setImageResource(icon); scaleType = ImageView.ScaleType.CENTER; imageTintList = ColorStateList.valueOf(ink); background = pressable(sheet); contentDescription = c.getString(name); tooltipText = contentDescription; setOnClickListener { f() }
    }

    /** What the square and the hue say. Nobody mixes something that cannot be seen, so that is given its full strength. */
    private fun mixed() = take(Color.HSVToColor(Color.alpha(color).let { if (it == 0) 255 else it }, hsv), hue = false)
    private fun take(to: Int, hue: Boolean = true, text: Boolean = true) {
        color = to; busy = true
        if (hue) { val was = hsv.copyOf(); Color.colorToHSV(to, hsv); if (hsv[1] == 0f) hsv[0] = was[0]; if (hsv[2] == 0f) hsv[1] = was[1] }
        this.hue.at(hsv[0].roundToInt(), Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))); opacity.at(Color.alpha(to), to)
        square.invalidate(); square.tell(); (patch.background as Patch).color = to; presets.mark()
        if (text) hex.setText("#%08X".format(to))
        busy = false
    }

    private fun read(s: CharSequence?): Int? {
        val h = s?.trim()?.toString()?.removePrefix("#")?.takeIf { Regex("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}").matches(it) } ?: return null
        return Color.parseColor("#$h")
    }
    private val board get() = c.getSystemService(ClipboardManager::class.java)
    private fun copy() {
        board.setPrimaryClip(ClipData.newPlainText(c.str(R.string.colour), "#%08X".format(color)))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(c, R.string.copied, Toast.LENGTH_SHORT).show() // newer ones say so themselves
    }
    private fun paste() { read(board.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c))?.let { take(it) } ?: Toast.makeText(c, R.string.color_paste_none, Toast.LENGTH_SHORT).show() }

    /** How strong a color is from side to side, and how bright from bottom to top. */
    private inner class Square : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val round = c.dp(14).toFloat()
        private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL
        init {
            id = R.id.color_square; isFocusable = true
            accessibilityDelegate = object : AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); ways.forEachIndexed { i, (name, _, _) -> n.addAction(AccessibilityNodeInfo.AccessibilityAction(IDS[i], name)) } }
                override fun performAccessibilityAction(v: View, action: Int, a: android.os.Bundle?): Boolean { val (_, x, y) = ways.getOrNull(IDS.indexOf(action)) ?: return super.performAccessibilityAction(v, action, a); nudge(x, y); return true }
            }
        }
        private val ways = listOf(R.string.saturation, R.string.brightness).flatMapIndexed { i, n -> listOf("+" to .1f, "−" to -.1f).map { (sign, by) -> Triple("${c.str(n)} $sign", if (i == 0) by else 0f, if (i == 1) by else 0f) } }
        fun tell() { contentDescription = "${c.str(R.string.saturation)} ${(hsv[1] * 100).roundToInt()}%, ${c.str(R.string.brightness)} ${(hsv[2] * 100).roundToInt()}%" }
        private fun nudge(x: Float, y: Float) { hsv[1] = (hsv[1] + x).coerceIn(0f, 1f); hsv[2] = (hsv[2] + y).coerceIn(0f, 1f); mixed() }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val pure = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
            paint.style = Paint.Style.FILL
            for (s in listOf(LinearGradient(if (rtl) w else 0f, 0f, if (rtl) 0f else w, 0f, Color.WHITE, pure, Shader.TileMode.CLAMP), LinearGradient(0f, 0f, 0f, h, 0, Color.BLACK, Shader.TileMode.CLAMP))) { paint.shader = s; canvas.drawRoundRect(0f, 0f, w, h, round, round, paint) }
            // The ring stays whole at the edges.
            val r = c.dp(13).toFloat(); val x = ((if (rtl) 1 - hsv[1] else hsv[1]) * w).coerceIn(r, maxOf(r, w - r)); val y = ((1 - hsv[2]) * h).coerceIn(r, maxOf(r, h - r))
            paint.shader = null; paint.color = 0x40000000; canvas.drawCircle(x, y, r + c.dp(1), paint); paint.color = Color.WHITE; canvas.drawCircle(x, y, r, paint); paint.color = Color.HSVToColor(hsv); canvas.drawCircle(x, y, r - c.dp(3), paint)
        }

        @SuppressLint("ClickableViewAccessibility") // There is nothing to click: it is dragged, and has keys and actions for whoever cannot.
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
            if (e.actionMasked in setOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) { val x = (e.x / width).coerceIn(0f, 1f); hsv[1] = if (rtl) 1 - x else x; hsv[2] = 1 - (e.y / height).coerceIn(0f, 1f); mixed() }
            return true
        }
        override fun onKeyDown(code: Int, e: KeyEvent?): Boolean {
            val on = if (rtl) -.05f else .05f
            when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> nudge(-on, 0f); KeyEvent.KEYCODE_DPAD_RIGHT -> nudge(on, 0f); KeyEvent.KEYCODE_DPAD_UP -> if (hsv[2] == 1f) return false else nudge(0f, .05f); KeyEvent.KEYCODE_DPAD_DOWN -> if (hsv[2] == 0f) return false else nudge(0f, -.05f); else -> return super.onKeyDown(code, e) }
            return true
        }
    }

    /** One of the bars, with a round handle in the color it stands for. */
    private inner class Bar(name: Int, most: Int, private val colors: (Float) -> Shader) {
        var moved: (Int) -> Unit = {}
        lateinit var row: View
        private val knob = Knob(c); private val r = c.dp(14)
        val label = TextView(c).apply { text = c.str(name); textSize = 14f; setTextColor(c.colorOf(android.R.attr.textColorSecondary)); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; setPaddingRelative(0, 0, c.dp(12), 0) }
        val bar = SeekBar(c).apply {
            setTag(R.id.shaded, true) // It has colors of its own.
            max = most; contentDescription = c.str(name); splitTrack = false; thumbTintList = null; background = null; progressDrawable = Track(c) { colors(it) }; thumb = knob; thumbOffset = r; setPadding(r, 0, r, 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { if (user && !busy) moved(v) }
                override fun onStartTrackingTouch(s: SeekBar) = Unit
                override fun onStopTrackingTouch(s: SeekBar) = Unit
            })
        }
        fun at(v: Int, color: Int) { if (bar.progress != v) bar.progress = v; knob.color = color; bar.progressDrawable.invalidateSelf(); bar.invalidate() }
    }

    /** Colors to choose from. They keep how opaque the color is that they take the place of. */
    private inner class Presets {
        private val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val view = ScrollView(c).apply { id = R.id.color_list; addView(box); setOnTouchListener { v, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent.requestDisallowInterceptTouchEvent(true); false } }
        private val dots = ArrayList<Pair<Int, ImageView>>()

        fun show() {
            if (box.childCount > 0) return
            val used = used(App.of(c)); val wall = wallpaper(c)
            for ((name, all) in listOf(R.string.colors_used to used, R.string.wallpaper_colours to wall, R.string.colors_basic to BASIC)) if (all.isNotEmpty()) {
                box.addView(TextView(c).apply { text = c.str(name); textSize = 13f; setTextColor(c.colorOf(android.R.attr.textColorSecondary)); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; setPadding(c.dp(4), if (box.childCount > 0) c.dp(10) else 0, c.dp(4), c.dp(2)) })
                for (line in all.chunked(COLS)) box.addView(LinearLayout(c).apply { for (i in 0 until COLS) addView(line.getOrNull(i)?.let(::dot) ?: View(c), LinearLayout.LayoutParams(0, c.dp(44), 1f)) })
            }
            mark()
        }
        private fun dot(to: Int) = ImageView(c).apply {
            background = Dot(c, to); scaleType = ImageView.ScaleType.CENTER; imageTintList = ColorStateList.valueOf(Look.textOn(to)); contentDescription = "#%06X".format(to and 0xFFFFFF)
            setOnClickListener { take(ColorUtils.setAlphaComponent(to, Color.alpha(color).let { if (it == 0) 255 else it })) }; dots += to to this
        }
        fun mark() = dots.forEach { (to, v) -> val on = (to xor color) and 0xFFFFFF == 0 && Color.alpha(color) > 0; if (v.isSelected != on || v.drawable == null) { v.isSelected = on; v.setImageResource(if (on) R.drawable.ic_tick else R.drawable.ic_blank) } }
    }

    companion object {
        private const val COLS = 6
        private val IDS = intArrayOf(R.id.color_more, R.id.color_less, R.id.color_lighter, R.id.color_darker)

        /** What the user has already chosen for other things, to have it again. */
        internal fun used(app: App): List<Int> = (listOf(P.drawerColor, P.dockColor, P.folderBackground, P.popupColor, P.indicatorColor, P.badgeColor, P.badgeText, P.iconTile, P.iconGlyph, P.fillColor, P.nightColor) + P.nightOwn.values)
            .map { app.prefs[it] }.filter { Color.alpha(it) > 0 }.map { it or (255 shl 24) }.distinct().take(2 * COLS)

        /** From the wallpaper: Android's own shades of it, or what it is mostly made of. */
        internal fun wallpaper(c: Context): List<Int> = if (Build.VERSION.SDK_INT >= 31) listOf(android.R.color.system_accent1_200, android.R.color.system_accent1_400, android.R.color.system_accent1_600, android.R.color.system_accent2_300, android.R.color.system_accent2_600, android.R.color.system_accent2_800,
            android.R.color.system_accent3_200, android.R.color.system_accent3_400, android.R.color.system_accent3_600, android.R.color.system_neutral1_100, android.R.color.system_neutral1_500, android.R.color.system_neutral1_900).map(c::getColor).distinct()
        else if (Build.VERSION.SDK_INT >= 27) Wall.colors(c)?.let { w: WallpaperColors -> listOfNotNull(w.primaryColor, w.secondaryColor, w.tertiaryColor).map { it.toArgb() or (255 shl 24) }.flatMap { listOf(it, ColorUtils.blendARGB(it, Color.WHITE, .55f)) }.distinct() }.orEmpty()
        else emptyList()

        /** Ten hues, each pale, soft, strong, deep and dark, below white to black. */
        internal val BASIC: List<Int> = (listOf(1f, .85f, .65f, .42f, .2f, 0f).map { Color.HSVToColor(floatArrayOf(0f, 0f, it)) } +
            listOf(.18f to 1f, .45f to .97f, .72f to .9f, .82f to .68f, .7f to .38f).flatMap { (s, v) -> listOf(4f, 28f, 48f, 90f, 145f, 175f, 200f, 220f, 250f, 275f, 310f, 340f).map { Color.HSVToColor(floatArrayOf(it, s, v)) } })
    }
}

/** Something that is painted by hand and has a color. */
internal abstract class Painted : Drawable() {
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    /** The pattern that shows through whatever is not opaque. */
    protected fun Canvas.checkers(r: RectF, round: Float, d: Float) {
        save(); clipPath(android.graphics.Path().apply { addRoundRect(r, round, round, android.graphics.Path.Direction.CW) })
        paint.shader = null; paint.color = Color.WHITE; drawRect(r, paint); paint.color = 0xFFC9CDD4.toInt()
        var y = 0; while (r.top + y * d < r.bottom) { var x = y % 2; while (r.left + x * d < r.right) { drawRect(r.left + x * d, r.top + y * d, r.left + (x + 1) * d, r.top + (y + 1) * d, paint); x += 2 }; y++ }
        restore()
    }
}

private class Track(private val c: Context, private val colors: (Float) -> Shader) : Painted() {
    override fun draw(canvas: Canvas) {
        val half = c.dp(9).toFloat(); val r = RectF(bounds.left - half, bounds.exactCenterY() - half, bounds.right + half, bounds.exactCenterY() + half)
        canvas.checkers(r, half, half / 1.5f); paint.color = Color.BLACK; paint.shader = colors(bounds.width().toFloat().coerceAtLeast(1f)); canvas.drawRoundRect(r, half, half, paint); paint.shader = null
    }
}

private class Knob(private val c: Context) : Painted() {
    var color = 0; set(v) { field = v; invalidateSelf() }
    override fun getIntrinsicWidth() = c.dp(28)
    override fun getIntrinsicHeight() = c.dp(28)
    override fun draw(canvas: Canvas) {
        val x = bounds.exactCenterX(); val y = bounds.exactCenterY(); val r = c.dp(13).toFloat(); val inner = r - c.dp(3)
        paint.shader = null; paint.color = 0x40000000; canvas.drawCircle(x, y, r + c.dp(1), paint); paint.color = Color.WHITE; canvas.drawCircle(x, y, r, paint)
        canvas.checkers(RectF(x - inner, y - inner, x + inner, y + inner), inner, inner / 2); paint.color = color; canvas.drawCircle(x, y, inner, paint)
    }
}

/** A color as it is, on the pattern if something shows through. */
private class Patch(private val c: Context, private val round: Float) : Painted() {
    var color = 0; set(v) { field = v; invalidateSelf() }
    override fun draw(canvas: Canvas) {
        val r = RectF(bounds); canvas.checkers(r, round, c.dp(7).toFloat()); paint.color = color; canvas.drawRoundRect(r, round, round, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = c.dp(1).toFloat(); paint.color = 0x33808080; r.inset(paint.strokeWidth / 2, paint.strokeWidth / 2); canvas.drawRoundRect(r, round, round, paint); paint.style = Paint.Style.FILL
    }
}

internal class Dot(private val c: Context, private val color: Int) : Painted() {
    override fun draw(canvas: Canvas) {
        val r = c.dp(17).toFloat(); val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
        paint.color = color; canvas.drawCircle(x, y, r, paint); paint.style = Paint.Style.STROKE; paint.strokeWidth = c.dp(1).toFloat(); paint.color = 0x4D808080; canvas.drawCircle(x, y, r - paint.strokeWidth / 2, paint); paint.style = Paint.Style.FILL
    }
}
