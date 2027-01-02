package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.backup.ThemeFile
import app.miralauncher.icons.Depth
import app.miralauncher.icons.Fit
import app.miralauncher.icons.IconShapes
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Where a picture is placed behind the frame that it is for: the shape of an [icon], or the screen. */
@SuppressLint("ViewConstructor")
class FitPage(c: Context, private val fit: Fit, private val icon: Boolean, private val words: Int = R.string.use_icon, private val use: () -> Unit) : LinearLayout(c) {
    private val app = App.of(c)
    private val ink = c.colorOf(android.R.attr.textColorPrimary); private val dim = c.colorOf(android.R.attr.textColorSecondary); private val accent = c.colorOf(androidx.appcompat.R.attr.colorAccent)
    private val usual = app.prefs.shape(P.iconShape)
    private var shape = usual
    private val stage = FitView(c, fit, if (icon) shape else null) { show() }.apply { id = R.id.fit_stage }
    private val slider = SeekBar(c).apply { id = R.id.fit_zoom; max = STEPS; contentDescription = c.str(R.string.fit_zoom) }
    private val samples = ArrayList<ImageView>()
    /** Lying down, with the picture beside everything else. */
    private val low = resources.configuration.run { screenHeightDp < 480 && screenWidthDp > screenHeightDp }
    private var turn = 0

    init {
        orientation = if (low) HORIZONTAL else VERTICAL
        stage.minimumHeight = c.dp(if (low) 0 else 220)
        val rows = LinearLayout(c).apply { orientation = VERTICAL; setPadding(0, c.dp(4), 0, c.dp(4)) }
        rows.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(c.dp(20), 0, c.dp(20), 0)
            fun sign(size: Int) = addView(ImageView(c).apply { setImageResource(R.drawable.ic_picture); imageTintList = ColorStateList.valueOf(dim); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(c.dp(size), c.dp(size)))
            sign(18); addView(slider, LayoutParams(0, c.dp(48), 1f)); sign(28)
        }, LayoutParams(-1, -2))
        if (icon) { looks(rows); edge(rows) } else screens(rows)
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, n: Int, byUser: Boolean) { if (byUser) { fit.zoom(fit.least * (fit.most / fit.least).pow(n / STEPS.toFloat())); stage.invalidate(); show() } }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        val done = c.pill(c.str(words), main = true) { isEnabled = false; use() }.apply { id = R.id.fit_use }
        if (low) {
            addView(stage, LayoutParams(0, -1, 1f))
            addView(LinearLayout(c).apply { orientation = VERTICAL; addView(ScrollView(c).apply { addView(rows) }, LayoutParams(-1, 0, 1f)); addView(done, LayoutParams(-1, -2).apply { setMargins(c.dp(20), c.dp(8), c.dp(20), c.dp(12)) }) }, LayoutParams(0, -1, 1f))
        } else {
            addView(ScrollView(c).apply { isFillViewport = true; addView(LinearLayout(c).apply { orientation = VERTICAL; addView(stage, LayoutParams(-1, 0, 1f)); addView(rows, LayoutParams(-1, -2)) }) }, LayoutParams(-1, 0, 1f))
            addView(done, LayoutParams(-1, -2).apply { setMargins(c.dp(20), c.dp(8), c.dp(20), c.dp(12)) })
        }
        show()
    }

    fun menu(m: Menu, tint: Int) {
        for ((name, sign, act) in listOf(Triple(R.string.fit_turn, R.drawable.ic_turn, { fit.turn() }), Triple(R.string.fit_reset, R.drawable.ic_restart, { fit.reset() })))
            m.add(name).setIcon(context.getDrawable(sign)!!.mutate().apply { setTint(tint) }).setOnMenuItemClickListener { act(); stage.invalidate(); show(); true }.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
    }

    /** Follows what was changed, wherever that was. */
    private fun show() {
        slider.progress = (ln(fit.size / fit.least) / ln(fit.most / fit.least) * STEPS).roundToInt()
        if (samples.isEmpty()) return
        // The way it will really look, with the style that icons have.
        val mine = ++turn; val f = fit.now(); val cut = shape
        IconGrid.loader.execute { if (turn != mine) return@execute; val b = app.icons.trial(icon(f), cut) ?: return@execute; IconGrid.main.post { if (turn == mine) samples.forEach { it.setImageBitmap(b) } } }
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); turn++ }

    private fun looks(rows: LinearLayout) {
        val seen = LinearLayout(context).apply { gravity = Gravity.CENTER
            for ((size, name) in listOf(56 to R.string.page_home, 40 to R.string.action_app_drawer)) addView(LinearLayout(context).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                addView(ImageView(context).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }.also(samples::add), LayoutParams(context.dp(size), context.dp(size)))
                addView(small(name).apply { maxLines = 2 }, LayoutParams(-2, -2))
            }, LayoutParams(0, -1, 1f))
        }
        val shapes = LinearLayout(context).apply { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            val all = (listOf(usual to R.string.shape_default) + SHAPES.filter { it.first != usual }).take(5).map { (s, n) -> s to (SHAPES.firstOrNull { it.first == s }?.second ?: n) }; val dots = ArrayList<Pair<View, String>>()
            fun mark() = dots.forEach { (v, s) -> val on = s == shape; v.background = Dotted(context, s, if (on) accent else dim, on); v.isSelected = on; v.accessibilityDelegate = Radio(on) }
            addView(LinearLayout(context).apply { for ((s, n) in all) addView(View(context).apply { contentDescription = context.str(n); setOnClickListener { shape = s; stage.shape = s; mark(); show() } }.also { dots += it to s }, LayoutParams(context.dp(46), context.dp(48))) }, LayoutParams(-2, -2))
            mark(); addView(small(R.string.fit_shapes), LayoutParams(-2, -2))
        }
        val side = !low && resources.configuration.screenWidthDp >= 480
        rows.addView(LinearLayout(context).apply {
            orientation = if (side) HORIZONTAL else VERTICAL; gravity = Gravity.CENTER; setPadding(context.dp(16), context.dp(4), context.dp(16), 0)
            addView(seen, if (side) LayoutParams(0, -2, 1f) else LayoutParams(-1, -2)); addView(shapes, LayoutParams(-2, -2).apply { if (!side) topMargin = context.dp(6) })
        }, LayoutParams(-1, -2))
    }
    private fun small(name: Int) = TextView(context).apply { text = context.str(name); textSize = 12f; setTextColor(dim); gravity = Gravity.CENTER; setPadding(context.dp(2), context.dp(4), context.dp(2), 0) }

    /** One that may end within its frame has nothing around it that could move. */
    private fun edge(rows: LinearLayout) {
        if (fit.open) return
        val can = app.icons.plainOwn; if (!can) fit.deep = false
        rows.addView(SwitchCompat(context).apply {
            id = R.id.fit_edge; text = context.str(R.string.fit_edge); textSize = 16f; setTextColor(ink); minHeight = context.dp(48); setPaddingRelative(context.dp(20), context.dp(6), context.dp(20), 0); textAlignment = TEXT_ALIGNMENT_VIEW_START; isChecked = fit.deep; isEnabled = can; alpha = if (can) 1f else .5f
            setOnCheckedChangeListener { _, on -> fit.deep = on; stage.invalidate(); show() }
        }, LayoutParams(-1, -2))
        rows.addView(TextView(context).apply { text = context.str(if (can) R.string.fit_edge_about else R.string.fit_edge_not); textSize = 13f; setTextColor(dim); textAlignment = TEXT_ALIGNMENT_VIEW_START; setPaddingRelative(context.dp(20), 0, context.dp(84), context.dp(4)) }, LayoutParams(-1, -2))
    }

    /** What lies over the photo, on the home screen and on the lock screen. */
    private fun screens(rows: LinearLayout) {
        val all = listOf(R.string.page_home to false, R.string.wallpaper_lock to true).map { (n, lock) -> TextView(context).apply {
            text = context.str(n); textSize = 14f; gravity = Gravity.CENTER; minimumHeight = context.dp(48); setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
        } to lock }
        fun mark() = all.forEach { (v, lock) -> val on = stage.lock == lock; v.isSelected = on; v.setTextColor(if (on) Look.textOn(accent) else ink); v.background = Look.pressable(if (on) accent else 0, context.dp(24).toFloat()); v.accessibilityDelegate = Radio(on) }
        for ((v, lock) in all) v.setOnClickListener { stage.lock = lock; mark() }
        // The one with the longer word gets more room, or that would be broken apart. Where there is not enough for both, they are below each other.
        val need = all.map { (v, _) -> v.text.split(' ').maxOf { v.paint.measureText(it) } + v.paddingLeft + v.paddingRight + context.dp(4) }; val room = context.dp(resources.configuration.screenWidthDp) / (if (low) 2 else 1) - context.dp(40)
        mark(); rows.addView(LinearLayout(context).apply {
            background = Look.rounded(ColorUtils.setAlphaComponent(ink, 0x17), context.dp(24).toFloat()); isBaselineAligned = false; orientation = if (need.sum() > room) VERTICAL else HORIZONTAL
            all.forEachIndexed { i, (v, _) -> addView(v, if (orientation == VERTICAL) LayoutParams(-1, -2) else LayoutParams(0, -1, need[i])) }
        }, LayoutParams(-1, -2).apply { setMargins(context.dp(20), context.dp(4), context.dp(20), context.dp(4)) })
    }

    private class Radio(private val on: Boolean) : AccessibilityDelegate() {
        @Suppress("DEPRECATION") override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = RadioButton::class.java.name; n.isCheckable = true; n.isChecked = on }
    }
    /** A small sign in the shape that it stands for. */
    private class Dotted(private val c: Context, private val shape: String, private val color: Int, private val full: Boolean) : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = this@Dotted.color; style = if (full) Paint.Style.FILL else Paint.Style.STROKE; strokeWidth = c.dp(2).toFloat() }
        override fun draw(v: Canvas) { val s = c.dp(28).toFloat(); v.drawPath(IconShapes.path(shape, s).apply { offset(bounds.exactCenterX() - s / 2, bounds.exactCenterY() - s / 2) }, p) }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: android.graphics.ColorFilter?) { p.colorFilter = f }
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val STEPS = 1000
        private val SHAPES = listOf("CIRCLE" to R.string.shape_circle, "SQUIRCLE" to R.string.shape_squircle, "ROUNDED" to R.string.shape_rounded, "TEARDROP" to R.string.shape_teardrop, "SQUARE" to R.string.shape_square)
        /** What is in the frame. A logo that nobody has touched is made as large as the other icons by itself. */
        fun icon(f: Fit) = if (f.changed || !f.open) f.icon() else whole(f.picture)
        /** A picture that is used as it is, no larger than an icon needs to be. */
        fun whole(b: Bitmap): ByteArray {
            val s = minOf(Fit.ICON.toFloat() / maxOf(b.width, b.height), 1f); val small = b.scale(maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()))
            return java.io.ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
    }
}

/** The picture of [fit], pale around the frame and as it is within. It follows one finger or two, and the arrow keys. [moved] is told. */
@SuppressLint("ViewConstructor")
class FitView(c: Context, private val fit: Fit, shape: String?, private val moved: () -> Unit) : View(c) {
    /** That of the icon, or null if the frame is the screen. */
    var shape = shape; set(v) { field = v; frame(); invalidate() }
    var lock = false; set(v) { field = v; invalidate() }
    /** No larger than a phone can draw at once. */
    private val shown = maxOf(fit.picture.width, fit.picture.height).let { n -> if (n <= LARGEST) fit.picture else fit.picture.scale((fit.picture.width * LARGEST / n).coerceAtLeast(1), (fit.picture.height * LARGEST / n).coerceAtLeast(1)) }.also { it.setHasMipMap(true) }
    private val at = RectF(); private val path = Path(); private var home: Bitmap? = null; private var turn = 0
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init { isFocusable = true; contentDescription = c.str(if (shape == null) R.string.wallpaper_move else R.string.fit_move) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); frame() }
    private fun frame() {
        if (width == 0 || height == 0) return; val gap = context.dp(14) * 2f
        val w = if (shape != null) (minOf(width, height) - gap) / Depth.WIDE else minOf((height - gap) / fit.tall, width * .7f); val h = w * fit.tall
        at.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2); path.rewind()
        shape.let { s -> if (s != null) path.addPath(IconShapes.path(s, w), at.left, at.top) else path.addRoundRect(at, w * .11f, w * .11f, Path.Direction.CW) }
        if (shape == null) { val mine = ++turn; val a = App.of(context); IconGrid.loader.execute {
            val b = try { ThemePicture.draw(a, ThemeFile.current(a, ""), w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1), clear = true, hang = false) } catch (_: RuntimeException) { null } ?: return@execute
            IconGrid.main.post { if (turn == mine) { home = b; invalidate() } }
        } }
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); turn++ }

    override fun onDraw(c: Canvas) {
        val m = fit.place(at.width(), at.centerX(), at.centerY(), shown.width / fit.picture.width.toFloat()); c.save(); c.clipRect(0, 0, width, height)
        paint.alpha = 92; c.drawBitmap(shown, m, paint); paint.alpha = 255
        c.save(); c.clipPath(path); c.drawColor(0x22808080); c.drawBitmap(shown, m, paint)
        if (shape == null) if (lock) LockFace.draw(context, c, at) else home?.let { c.drawBitmap(it, null, at, paint) }
        c.restore(); outline(c, 3f) { c.drawPath(path, line) }
        // So far do the layers of an icon reach.
        if (shape != null && !fit.open) { val more = at.width() * (Depth.WIDE - 1) / 2; val d = context.dp(1).toFloat(); line.pathEffect = DashPathEffect(floatArrayOf(7 * d, 5 * d), 0f)
            outline(c, 2f) { c.drawRoundRect(at.left - more, at.top - more, at.right + more, at.bottom + more, 8 * d, 8 * d, line) }; line.pathEffect = null }
        c.restore()
    }
    /** In white, with a dark rim that shows on white pictures and pages. */
    private inline fun outline(c: Canvas, wide: Float, draw: () -> Unit) { val d = resources.displayMetrics.density; line.color = 0x66000000; line.strokeWidth = (wide + 1.5f) * d; draw(); line.color = -1; line.strokeWidth = wide * d; draw() }

    private fun told() { invalidate(); moved() }
    private val larger = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { fit.zoom(fit.size * d.scaleFactor, (d.focusX - at.centerX()) / at.width(), (d.focusY - at.centerY()) / at.width()); told(); return true }
    })
    private val drag = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { fit.move(-dx / at.width(), -dy / at.width()); told(); return true }
    }).apply { setIsLongpressEnabled(false) }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { parent?.requestDisallowInterceptTouchEvent(true); larger.onTouchEvent(e); drag.onTouchEvent(e); return true }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val (x, y) = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0; KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0; KeyEvent.KEYCODE_DPAD_UP -> 0 to -1; KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1; else -> return super.onKeyDown(code, e) }
        // Where it can go no further, the key leads to what is next to this.
        val was = fit.x to fit.y; fit.move(x * .05f, y * .05f); if (was == fit.x to fit.y) return super.onKeyDown(code, e); told(); return true
    }

    private companion object { const val LARGEST = 2048 }
}

/** The time and the day as most lock screens have them. */
internal object LockFace {
    fun draw(x: Context, c: Canvas, at: RectF) {
        val u = at.width() / 100; val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textAlign = Paint.Align.CENTER; setShadowLayer(4 * u, 0f, u, 0x73000000) }; val now = java.util.Date()
        words.textSize = 26 * u; c.drawText(android.text.format.DateFormat.getTimeFormat(x).format(now).filter { it.isDigit() || it in ":." }, at.centerX(), at.top + 46 * u, words)
        words.textSize = 6.4f * u; val day = android.text.format.DateUtils.formatDateTime(x, now.time, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY or android.text.format.DateUtils.FORMAT_NO_YEAR); c.drawText(day, at.centerX(), at.top + 56 * u, words)
    }
}
