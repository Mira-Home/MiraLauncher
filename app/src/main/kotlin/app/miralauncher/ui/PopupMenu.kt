package app.miralauncher.ui

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.icons.IconStyle
import app.miralauncher.model.P
import app.miralauncher.model.Support
import app.miralauncher.str
import kotlin.math.ceil

/**
 * One entry. With a [symbol] it is a button in the strip at the top, unless it is to be a [line] all the same. Without one it always is.
 * [drag] is called when the entry is held or its handle touched, and starts dragging what it stands for.
 */
class MenuRow(val label: String, val icon: Bitmap? = null, val symbol: Int = 0, val drag: ((View) -> Unit)? = null, val line: Boolean = false, val act: () -> Unit)

/**
 * What the menu of an app can offer, in the order in which it does. The [title] is for where it is chosen, away from any app.
 * What is a [line] is needed less often than what is in the strip, or cannot be said in a word.
 */
enum class MenuEntry(@StringRes val label: Int, @DrawableRes val symbol: Int, @StringRes val title: Int = label, val line: Boolean = false, val home: Boolean = true, val drawer: Boolean = true) {
    NOTIFICATIONS(R.string.notifications, R.drawable.ic_bell),
    SHORTCUTS(R.string.app_shortcuts, R.drawable.ic_shortcut),
    EDIT(R.string.edit, R.drawable.ic_edit),
    REMOVE(R.string.remove, R.drawable.ic_remove, drawer = false),
    HIDE(R.string.menu_hide, R.drawable.ic_hide, home = false),
    WIDGETS(R.string.menu_widgets, R.drawable.ic_widgets),
    INFO(R.string.menu_info, R.drawable.ic_info, R.string.menu_app_info),
    STORE(R.string.app_store, R.drawable.ic_store),
    RELAUNCH(R.string.relaunch, R.drawable.ic_restart, line = true),
    CLOSE(R.string.close_app, R.drawable.ic_close_app, line = true),
    SAVE(R.string.save_apk, R.drawable.ic_save, line = true),
    UNINSTALL(R.string.menu_uninstall, R.drawable.ic_uninstall);

    fun isIn(drawer: Boolean) = if (drawer) this.drawer else home

    companion object { /** Those that this version of Android allows. */ val here get() = entries.filter { it != CLOSE || Support.closeApps } }
}

/**
 * Long-press menu: what can be done with the icon as a strip of buttons, and what the app itself offers below. It points at
 * what it belongs to. It lives in the launcher window so a drag can continue underneath it.
 * [ground] is the colour of what it lies on, and [room] how wide it may get at most.
 *
 * One of glass is a thick piece of it that grows out of what was held, without a line around it.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility", "RtlHardcoded")
class PopupMenu(c: Context, private val look: Look, private val ground: Int?, rows: List<MenuRow>, room: Int, private val close: () -> Unit) : FrameLayout(c) {
    private val bg = look.thick(look.popup, ground, "POPUP")
    private val ink = Look.textOn(look.seen(bg, ground))
    private val glassy = look.glassy(bg, "POPUP")
    /** What the words are on: the background as it is seen. */
    private val seen = (if (glassy) (c as? LauncherActivity)?.app?.backdrop?.through(look.seen(Color.TRANSPARENT, ground), ink, READS) else null)
        ?.let { ColorUtils.compositeColors(ColorUtils.setAlphaComponent(bg, (Color.alpha(bg) * THIN).toInt()), it) } ?: look.seen(bg, ground)
    /** One or two buttons and nothing else would be a tiny menu: those get lines of their own instead. */
    private val strip = if (rows.size <= 2) emptyList() else rows.filter { it.symbol != 0 && !it.line }
    /** Lies over the background, which may be glass. */
    private val tint = if (strip.size < rows.size && !glassy) ColorUtils.setAlphaComponent(ink, 18) else Color.TRANSPARENT
    private val beak = dp(8)
    private var below = false
    private var beakX = 0f
    /** How far the sides of the arrow of a piece of glass reach out where they join the rest: such a piece has no sharp corners. */
    private val flare = if (glassy) dp(3).toFloat() else 0f
    private val radius = dp(App.of(c).prefs[P.popupRadius])
    private val round = radius.toFloat()
    /** The menu and its arrow, in one piece: with one background, one line around it and one shadow. */
    private val shape = Path()
    private val border = look.border("POPUP", bg)
    /** Where the line runs: half its width inside the edge. Cutting a wider one off with a clip leaves steps on Android 13 and newer. */
    private val line = Path()
    private val body = RectF()
    private var glass: Drawable? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val card = ScrollView(c).apply { outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, round) }; clipToOutline = true; isVerticalScrollBarEnabled = false }

    init {
        setWillNotDraw(false)
        // The shadow is that of the whole, not of a part in it, where it would be cut off at the edge.
        elevation = dp(if (glassy) 20 else 10).toFloat()
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) {
            if (Build.VERSION.SDK_INT >= 30) o.setPath(shape) else o.setRoundRect(body.left.toInt(), body.top.toInt(), body.right.toInt(), body.bottom.toInt(), round)
            o.alpha = Color.alpha(bg) / 255f
        } }
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; if (glassy) setPadding(0, dp(MARGIN), 0, dp(MARGIN)) }
        /** Between what the app itself offers and what can be done with it. */
        fun part() = col.addView(View(c).apply { setBackgroundColor(ColorUtils.setAlphaComponent(ink, 34)) }, LinearLayout.LayoutParams(-1, maxOf(1, dp(1) / 2)).apply { marginStart = dp(18); marginEnd = dp(18); topMargin = dp(PARTING / 2); bottomMargin = dp(PARTING / 2) })
        val names = strip.map { row -> NameText(c, 11f).apply { text = row.label; setTextColor(ink); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(1), dp(if (glassy) 5 else 3), dp(1), 0) } }
        // As wide as the names need, and longer ones get more of it.
        val needs = names.map { maxOf(it.need(), dp(60)) }
        // On a narrow screen or in large letters they may not fit next to each other, and would get too small to read. Then they stand in two lines.
        val less = maxOf(needs.sum() + dp(if (glassy) 16 else 8) - room, 0) / strip.size.coerceAtLeast(1)
        val parts = strip.indices.chunked(if (names.indices.any { names[it].need() > (needs[it] - less) * 1.08f }) (strip.size + 1) / 2 else strip.size.coerceAtLeast(1))
        // In two lines of as many, each stands right below another one, if there is room for that.
        val columns = parts.takeIf { p -> p.size > 1 && p.all { it.size == p[0].size } }?.let { p -> p[0].indices.map { k -> p.maxOf { needs[it[k]] } } }?.takeIf { it.sum() + dp(if (glassy) 16 else 8) <= room }
        fun wide(i: Int) = columns?.let { it[i % it.size] } ?: needs[i]
        // The names of shortcuts get the room they need too, but not every long message, which would make it as wide as the screen.
        val words = TextView(c).apply { textSize = if (glassy) 16f else 15f }.paint
        val most = (dp(280) * resources.configuration.fontScale.coerceAtLeast(1f)).toInt()
        val rowNeeds = rows.filter { it !in strip }.maxOfOrNull { r ->
            val need = ceil(words.measureText(r.label)).toInt() + dp(2) + (if (r.symbol != 0 || r.icon != null) dp(40) else 0) + if (r.drag != null) dp(64) else dp(28)
            if (r.symbol != 0) need else minOf(need, most) // what has a symbol is Mira's own, and no message
        } ?: 0
        val width = minOf(maxOf(dp(230), (parts.maxOfOrNull { p -> p.sumOf(::wide) } ?: 0) + dp(if (glassy) 16 else 8), rowNeeds), room)
        for (part in parts) col.addView(LinearLayout(c).apply {
            setBackgroundColor(tint); dp(if (glassy) 8 else 4).let { setPadding(it, 0, it, 0) }
            for (i in part) { val row = strip[i]; addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Look.pressable(ColorUtils.setAlphaComponent(bg, 0), dp(8).toFloat())
                addView(ImageView(c).apply { setImageResource(row.symbol); imageTintList = ColorStateList.valueOf(ink) }, LinearLayout.LayoutParams(dp(if (glassy) 24 else 22), dp(if (glassy) 24 else 22)))
                addView(names[i], LinearLayout.LayoutParams(-1, -2))
                setOnClickListener { close(); row.act() }
            }, LinearLayout.LayoutParams(wide(i), dp(62), 1f)) }
        }, LinearLayout.LayoutParams(width, -2))
        val rest = rows.filter { it !in strip }; if (glassy && strip.isNotEmpty() && rest.isNotEmpty()) part()
        for ((i, row) in rest.withIndex()) {
          if (glassy && i > 0 && (row.symbol == 0) != (rest[i - 1].symbol == 0)) part()
          // On a narrow screen or in large letters, what Mira itself offers may need a second line.
          val ink = ink; val own = row.symbol != 0; val high = dp(if (glassy) LINE else 48)
          col.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = high; setPaddingRelative(dp(if (glassy) 12 else 14), 0, dp(if (row.drag != null) 6 else 14), 0)
            background = Look.pressable(ColorUtils.setAlphaComponent(bg, 0), if (glassy) maxOf(round - dp(INSET), dp(8).toFloat()) else 0f)
            val icon = ImageView(c).apply { setImageDrawable(row.icon?.let(App.of(c).icons::image)) }
            if (row.symbol != 0) { icon.setImageResource(row.symbol); icon.imageTintList = ColorStateList.valueOf(ink); if (glassy) icon.setPadding(dp(2), dp(2), dp(2), dp(2)); addView(icon, LinearLayout.LayoutParams(dp(if (glassy) 26 else 24), dp(if (glassy) 26 else 24)).apply { marginEnd = dp(if (glassy) 12 else 16) }) }
            else if (row.icon != null) addView(icon, LinearLayout.LayoutParams(dp(if (glassy) 26 else 28), dp(if (glassy) 26 else 28)).apply { marginEnd = dp(12) })
            addView(TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = row.label; textSize = if (glassy) 16f else 15f; setTextColor(ink); maxLines = if (own) 2 else 1; if (own) setPadding(0, dp(6), 0, dp(6)); ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            row.drag?.let { drag ->
                addView(ImageView(c).apply {
                    setImageResource(R.drawable.ic_handle); imageTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 110)); setPadding(dp(12), dp(12), dp(12), dp(12)); contentDescription = c.str(R.string.drag_to_home)
                    setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) drag(icon); false }
                }, LinearLayout.LayoutParams(dp(44), dp(46)))
                setOnLongClickListener { drag(icon); true }
            }
            setOnClickListener { close(); row.act() }
          }, if (glassy) LinearLayout.LayoutParams(width - 2 * dp(INSET), if (own) -2 else high).apply { marginStart = dp(INSET); marginEnd = dp(INSET) } else LinearLayout.LayoutParams(width, if (own) -2 else high))
        }
        card.addView(col)
    }

    /** Whether there was no room for it beside what it belongs to, and it lies on that. */
    var covers = false; private set

    /** Above the icon if it fits there, otherwise below it. The icon has its middle at [x0], and goes from [top] to [bottom]. */
    fun show(root: ViewGroup, insets: Rect, x0: Int, top: Int, bottom: Int) {
        card.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val w = card.measuredWidth
        val room = root.height - insets.top - insets.bottom - dp(16) - beak
        val h = minOf(card.measuredHeight, room)
        // What is held for one of glass gets a little larger.
        val gap = dp(if (glassy) 4 else 2)
        val left = (x0 - w / 2).coerceIn(insets.left + dp(8), maxOf(insets.left + dp(8), root.width - insets.right - w - dp(8)))
        val above = top - h - beak - gap >= insets.top + dp(8)
        below = !above && bottom + gap + beak + h <= root.height - insets.bottom - dp(8)
        val corner = radius + beak + flare.toInt()
        beakX = (x0 - left).toFloat().coerceIn(minOf(corner, w / 2).toFloat(), maxOf(w - corner, w / 2).toFloat())
        hold(w, h)
        // Placed from the left, whichever way the language runs: x counts from there.
        root.addView(this, LayoutParams(w, h + 2 * beak, Gravity.TOP or Gravity.LEFT))
        x = left.toFloat()
        y = (when { above -> top - h - 2 * beak - gap; below -> bottom + gap; else -> { beakX = -1f; covers = true; insets.top + dp(8) } }).toFloat()
        draft(w, h)
        if (glassy) {
            // Out of the middle of what was held, wherever that is from here.
            pivotX = x0 - x; pivotY = (top + bottom) / 2f - y; val ms = look.ms(340)
            if (ms > 0) {
                alpha = 0f; scaleX = .15f; scaleY = .15f; card.alpha = 0f
                animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(.9f)).setDuration(ms).start()
                ObjectAnimator.ofFloat(this, View.ALPHA, 1f).setDuration(ms / 4).start(); card.animate().alpha(1f).setStartDelay(ms / 5).setDuration(ms / 3).start()
            }
            return
        }
        val ms = look.ms(140)
        if (ms > 0) {
            pivotX = maxOf(beakX, 0f); pivotY = if (below) 0f else h + 2f * beak
            alpha = 0f; scaleX = .85f; scaleY = .85f; animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ms).start()
        }
    }

    /** Whether it is on its way out, and no longer there to be touched. */
    private var gone = false
    /** Goes back into what it came from, then calls [done]. */
    fun leave(done: () -> Unit) {
        val ms = if (glassy) look.ms(170) else 0; gone = true
        if (ms <= 0) return done()
        card.animate().alpha(0f).setStartDelay(0).setDuration(ms / 2).start()
        animate().scaleX(.3f).scaleY(.3f).alpha(0f).setInterpolator(AccelerateInterpolator()).setDuration(ms).withEndAction(done).start()
    }
    override fun dispatchTouchEvent(e: MotionEvent) = !gone && super.dispatchTouchEvent(e)

    /** Only to look at, above the middle of an icon. */
    fun still() = apply {
        card.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED); val w = card.measuredWidth; val h = card.measuredHeight
        beakX = w / 2f; layoutParams = LayoutParams(w, h + 2 * beak); hold(w, h); draft(w, h)
    }

    private fun hold(w: Int, h: Int) = addView(card, LayoutParams(w, h).apply { topMargin = beak; bottomMargin = beak })

    private fun draft(w: Int, h: Int) {
        val b = beak.toFloat()
        body.set(0f, b, w.toFloat(), b + h)
        for ((p, d) in listOf(shape to 0f, line to (border?.first ?: dp(1)) / 2f)) {
            val r = maxOf(round - d, 0f)
            p.reset(); p.addRoundRect(RectF(body).apply { inset(d, d) }, r, r, Path.Direction.CW)
            if (beakX >= 0) p.op(arrow(h, d), Path.Op.UNION)
        }
        // Up to where the light of the edge reaches, and as far to the sides as the arrow makes a difference.
        val arrow = if (glassy && beakX >= 0) (beak + flare + dp(3)).let { x -> (if (below) 0f to b + dp(12) else h + b - dp(12) to h + 2 * b).let { (y0, y1) -> RectF((beakX - x).toInt().toFloat(), y0, (beakX + x).toInt().toFloat(), y1) } } else null
        glass = if (glassy) IconStyle.Panel(bg, FloatArray(8) { round }, dp(54).toFloat(), shape, (context as? LauncherActivity)?.let { it.app.backdrop.parts(it, ink, READS, look.pane("POPUP")!!, arrow?.let { Backdrop.Arrow(beakX, if (below) 0f else h + 2 * b, b, !below) }) }, THIN, look.pane("POPUP")!!.shine).apply {
            part = body; this.arrow = arrow; view = this@PopupMenu; setBounds(0, 0, w, h + 2 * beak) } else null
    }

    /** The arrow, with a slightly rounded tip. It reaches a little into the menu, so that the two join without a seam. */
    private fun arrow(h: Int, inset: Float) = Path().apply {
        val b = beak.toFloat(); val out = if (below) 1 else -1; val tip = (if (below) 0f else h + 2 * b) + out * inset * 1.414f; val base = tip + out * (b + 2); val r = b * if (glassy) .4f else .3f
        fun tip() { lineTo(beakX - r, tip + out * r); quadTo(beakX, tip - out * r * .4f, beakX + r, tip + out * r) }
        if (flare == 0f) { moveTo(beakX - b - 2, base); tip(); lineTo(beakX + b + 2, base) } else {
            val side = tip + out * b; val on = side - out * flare * .7f; val x = b - flare * .7f
            moveTo(beakX - b - flare, base); lineTo(beakX - b - flare, side); quadTo(beakX - b, side, beakX - x, on); tip(); lineTo(beakX + x, on); quadTo(beakX + b, side, beakX + b + flare, side); lineTo(beakX + b + flare, base)
        }
        close()
    }

    override fun onDraw(c: Canvas) {
        paint.style = Paint.Style.FILL
        val g = glass
        if (g != null) g.draw(c) else { paint.color = bg; c.drawPath(shape, paint) }
        // Under the strip of buttons, the arrow continues that.
        if (below && beakX >= 0 && strip.isNotEmpty()) { paint.color = tint; c.save(); c.clipRect(0f, 0f, width.toFloat(), beak.toFloat()); c.drawPath(shape, paint); c.restore() }
    }

    /** The line goes on top of everything, and all the way around: a shadow alone does not show on a dark background. */
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c); if (glassy && border == null) return
        paint.style = Paint.Style.STROKE; paint.strokeWidth = (border?.first ?: dp(1)).toFloat(); paint.color = border?.second ?: ColorUtils.setAlphaComponent(ink, 38)
        c.drawPath(line, paint)
    }

    private companion object {
        /** How much the words on glass stand out from it at least. */
        const val READS = 5.5f
        /** How much of its own colour the glass has if it can show what is behind it. */
        const val THIN = .12f
        /** In dp, for a menu of glass: how tall a line is, what is above everything and below it, how far lines are from its sides, and what parts two groups. */
        const val LINE = 46; const val MARGIN = 8; const val INSET = 6; const val PARTING = 12
    }
}
