package app.miralauncher.ui

import androidx.core.animation.doOnEnd
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.doOnPreDraw
import app.miralauncher.icons.Pane
import app.miralauncher.R
import app.miralauncher.model.Group
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.str

/** An open folder, from the home screen or the drawer. */
@SuppressLint("ViewConstructor")
class FolderWindow(
    private val l: LauncherActivity, title: String, items: List<Item>, val folder: Item?, anchor: View?, private val onRename: ((String) -> Unit)?, private val more: (View) -> Unit, private val was: FolderWindow? = null,
    /** The drawer folder that this is, and what that calls each of the [items]. */ val group: Group? = null, val keys: List<String> = emptyList(),
) : FrameLayout(l) {
    private val prefs = l.app.prefs
    private val look = l.look
    private val immersive = prefs[P.folderStyle] == "IMMERSIVE"
    /** It lies between two halves of the screen, and where that comes apart. A folder in another one takes its place there. */
    private val split = prefs[P.folderStyle] == "SPLIT"
    internal var rift: Rift? = null; private set
    private var band: Band? = null
    /** It fills the screen, but what is in it lies on a card. */
    private val card = immersive && prefs[P.folderCard]
    val panel = LinearLayout(l)
    private val views = ArrayList<Pair<Item, View>>()
    private var perPage = 1
    /** What is in it and how that looks: when it was opened, and now. */
    var shows: List<Any?>? = null
    var shown: (() -> List<Any?>)? = null
    /** Opens the same folder again after everything was laid out anew, in place of the window it had if that is given. */
    var again: ((FolderWindow?) -> Unit)? = null
    private val body: View
    private var closing = false
    /** 0 is closed, 1 is open. */
    private var open = 1f

    init {
        isClickable = true
        clipToPadding = false // or the shadow of a folder that reaches the bars ends in a straight line there
        setOnClickListener { l.closeFolders() }
        val cols = prefs[P.folderCols]
        // What the bars and a camera leave of the screen. On its side, a phone can have them left and right.
        val w = resources.displayMetrics.widthPixels - l.insets.left - l.insets.right; val h = resources.displayMetrics.heightPixels - l.insets.top - l.insets.bottom
        val ground = l.ground(); val cell = look.folderCell(l, ground); val color = look.thick(look.folder, ground); val ink = Look.textOn(look.seen(color, ground))
        val cellW = if (split) (w - dp(24)) / cols else minOf((w - dp(56)) / cols, maxOf(dp(84), cell.iconSize + dp(12)))
        val probe = IconView(l, cell).apply { label = "x"; measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED) }
        val cellH = minOf(probe.measuredHeight, (h * 2 / 3) / prefs[P.folderRows])
        // Few items make a small square. Many get more rows than chosen as long as they fit on the screen, rather than a second page.
        val fits = maxOf(1, minOf(h * 3 / 4, h - dp(100)) / cellH)
        // On its side, a phone has room beside rather than below.
        val most = if (w > h && items.size > cols * fits) minOf((items.size + fits - 1) / fits, (w - dp(if (split) 24 else 56)) / cellW).coerceAtLeast(cols) else cols
        val shownCols = if (immersive || split || most > cols) most else FolderShape.columns(items.size, cols)
        val rows = maxOf(prefs[P.folderRows], minOf((items.size + shownCols - 1) / shownCols, fits))
        val pages = maxOf(1, (items.size + shownCols * rows - 1) / (shownCols * rows))
        val horizontal = prefs[P.folderScroll] == "HORIZONTAL" && pages > 1

        fun grid(list: List<Item>, r: Int) = CellLayout(l, shownCols, r).apply {
            list.forEachIndexed { i, item -> val v = l.iconFor(item, cell); views += item to v; put(v, (i % shownCols).toFloat(), (i / shownCols).toFloat(), 1f, 1f) }
        }
        val gridW = cellW * shownCols
        perPage = if (horizontal) shownCols * rows else Int.MAX_VALUE
        if (horizontal) {
            body = PagedView(l).apply { durationMs = look.ms(300, prefs[P.scrollSpeed]); items.chunked(shownCols * rows).forEach { addView(grid(it, rows)) } }
            body.layoutParams = LinearLayout.LayoutParams(gridW, cellH * rows)
        } else {
            val r = maxOf(1, (items.size + shownCols - 1) / shownCols)
            body = ScrollView(l).apply { isVerticalScrollBarEnabled = r > rows; addView(grid(items, r).apply { minimumHeight = cellH * r }, ViewGroup.LayoutParams(gridW, cellH * r)) }
            body.layoutParams = LinearLayout.LayoutParams(gridW, cellH * minOf(r, rows))
        }

        panel.orientation = LinearLayout.VERTICAL
        panel.gravity = Gravity.CENTER_HORIZONTAL
        panel.isClickable = true
        panel.setPadding(dp(12), dp(12), dp(12), dp(12))
        if (split) { band = Band(l, prefs, color, ink); rift = was?.rift ?: l.rift ?: Rift.of(anchor?.takeIf { it.isAttachedToWindow }?.let(l::boundsInRoot), l.insets.top, l.insets.top + h, dp(4)) }
        else if (card) setBackgroundColor(0x66000000); if (split) Unit else if (immersive && !card) setBackgroundColor(color) else { panel.background = look.panel("FOLDER", color, dp(prefs[P.folderRadius]).toFloat(), l.app.backdrop.parts(l, ink, 5f, look.pane("FOLDER") ?: Pane.USUAL), .15f); if (look.glassy(color)) panel.elevation = dp(20).toFloat() else if (prefs[P.folderShadow]) panel.elevation = dp(8).toFloat() }
        var heading: View? = null; var headingSize: LinearLayout.LayoutParams? = null
        if (prefs[P.folderTitle]) {
        val name = TextField(l).apply {
            setText(title); hint = str(R.string.unnamed_folder); setSingleLine(); gravity = if (split) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER; background = null; textSize = 17f; if (split) typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(ink); setHintTextColor(ink and 0x80FFFFFF.toInt())
            isEnabled = onRename != null; imeOptions = EditorInfo.IME_ACTION_DONE
            setOnFocusChangeListener { _, f -> if (!f && text.toString() != title) onRename?.invoke(text.toString()) }
            setOnEditorActionListener { v, _, _ -> v.clearFocus(); l.hideKeyboard(); true }
        }
            // The icons decide how wide the window is. A long name moves to the side and gets smaller first, and only then makes it wider.
            val side = dp(40)
            name.setPadding(0, name.paddingTop, 0, name.paddingBottom)
            fun needs() = name.paint.measureText(title).toInt() + dp(4)
            val middle = !split && needs() + 2 * side <= gridW
            if (!middle) for (size in listOf(16f, 15f, 14f, 13f)) if (needs() + side + dp(8) > gridW) name.textSize = size
            val wide = if (middle) gridW else (needs() + side + dp(8)).coerceIn(gridW, maxOf(gridW, w - dp(40)))
            heading = LinearLayout(l).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(View(l), LinearLayout.LayoutParams(if (middle) side else dp(8), 1))
                addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(android.widget.ImageView(l).apply {
                    id = R.id.folder_menu; setImageResource(R.drawable.ic_more); setColorFilter(ink); scaleType = android.widget.ImageView.ScaleType.CENTER
                    contentDescription = str(R.string.more); background = Look.pressable(Color.TRANSPARENT, dp(20).toFloat()); setOnClickListener { more(it) }
                }, LinearLayout.LayoutParams(side, dp(44)))
            }
            headingSize = LinearLayout.LayoutParams(wide, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val above = prefs[P.folderTitleAt] == "TOP"
        if (above) heading?.let { panel.addView(it, headingSize) }
        panel.addView(body)
        (body as? PagedView)?.let { p ->
            val dots = PageIndicator(l, "DOTS", ink, p); p.onScroll = { dots.invalidate() }
            panel.addView(dots, LinearLayout.LayoutParams(gridW, dp(16)))
        }
        if (!above) heading?.let { panel.addView(it, headingSize) }
        panel.isFocusableInTouchMode = true

        if (split) addView(panel, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)) else addView(panel, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (immersive && prefs[P.folderLow]) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER).apply { if (immersive && prefs[P.folderLow]) bottomMargin = dp(32) })
        if (!immersive && !split && was == null) post { place(anchor) }
        if (was == null) animateIn(anchor)
        // Before it is drawn for the first time, or it would be seen somewhere else for a moment.
        else doOnPreDraw { if (!split) { panel.x = was.panel.x; panel.y = was.panel.y }; (body as? PagedView)?.jumpTo((was.body as? PagedView)?.page ?: 0); body.scrollY = was.body.scrollY }
    }

    /** Centre over the folder icon, but keep the whole panel on screen. */
    private fun place(anchor: View?) {
        if (anchor == null || !anchor.isAttachedToWindow) return
        val a = l.boundsInRoot(anchor)
        val area = Rect(paddingLeft + dp(8), paddingTop + dp(8), width - paddingRight - dp(8), height - paddingBottom - dp(8))
        val x = (a.centerX() - panel.width / 2).coerceIn(area.left, maxOf(area.left, area.right - panel.width))
        val y = (a.centerY() - panel.height / 2).coerceIn(area.top, maxOf(area.top, area.bottom - panel.height))
        panel.x = x.toFloat(); panel.y = y.toFloat()
    }

    private var moving: android.animation.Animator? = null
    /** Where the window grows from and goes back to, and the size of the icon there, in this view. */
    private var from: Rect? = null
    private var rest = 0f

    private fun animateIn(anchor: View?) {
        if (style == "NONE" || look.ms(1) == 0L) return
        if (split) open = 0f else alpha = 0f
        post {
            if (!isAttachedToWindow || closing) return@post
            from = anchor?.takeIf { it.isAttachedToWindow }?.let(l::boundsInRoot); rest = panel.translationY
            if (!split) pose(0f); run(1f, prefs[P.folderAnimationMs]) {}
        }
    }

    private val style get() = if (split) "SPLIT" else prefs[P.folderAnimation]

    /** Puts the window at a point between closed and open. */
    private fun pose(t: Float) {
        open = t; if (split) { part(); return }
        if (style == "CIRCLE") invalidate()
        alpha = if (style == "FADE" || style == "SLIDE") t.coerceIn(0f, 1f) else (t * 3).coerceIn(0f, 1f)
        val px = (from?.centerX()?.toFloat() ?: (width / 2f)) - panel.x; val py = (from?.centerY()?.toFloat() ?: (height / 2f)) - panel.y
        folderPose(style, panel, t, px, py, (from?.width() ?: 0) / panel.width.coerceAtLeast(1).toFloat(), rest, dp(120).toFloat())
    }

    /** The circle of the window that shows while it opens from the icon. */
    override fun draw(c: android.graphics.Canvas) {
        if (split) { c.save(); c.clipRect(0f, 0f, width.toFloat(), height.toFloat()); super.draw(c); c.restore(); return }
        if (style != "CIRCLE" || open >= 1f) { super.draw(c); return }
        val r = if (immersive) Rect(0, 0, width, height) else Rect(panel.x.toInt(), panel.y.toInt(), panel.x.toInt() + panel.width, panel.y.toInt() + panel.height)
        val cx = from?.exactCenterX() ?: r.exactCenterX(); val cy = from?.exactCenterY() ?: r.exactCenterY()
        // To the farthest corner and no farther, or most of the time would pass with nothing to see.
        val far = Math.hypot(maxOf(cx - r.left, r.right - cx).toDouble(), maxOf(cy - r.top, r.bottom - cy).toDouble()).toFloat()
        c.save(); c.clipPath(android.graphics.Path().apply { addCircle(cx, cy, far * open.coerceAtLeast(0f), android.graphics.Path.Direction.CW) }); super.draw(c); c.restore()
    }

    // ---- Between two halves of the screen ----

    /** How far apart they are for the folder that this one is in, and for this one when it is open. */
    private val outer: Pair<Float, Float> = (if (split) l.apart() else null) ?: (0f to 0f)
    private var full = 0f to 0f
    private fun now(): Pair<Float, Float> = open.coerceIn(0f, 1f).let { t -> outer.first + (full.first - outer.first) * t to outer.second + (full.second - outer.second) * t }
    internal val apart get() = if (split) full else null

    override fun setPadding(l: Int, t: Int, r: Int, b: Int) = if (!split) super.setPadding(l, t, r, b) else { super.setPadding(0, t, 0, b); panel.setPadding(l + dp(12), dp(14), r + dp(12), dp(12)) } // the same side in every language
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b); val s = rift ?: return
        full = s.apart(panel.height, paddingTop, height - paddingBottom); panel.y = s.cut - full.first; part()
    }
    /** Moves the halves to where they are now. */
    private fun part() {
        val s = rift ?: return; if (!isAttachedToWindow) return; val (up, down) = now(); l.root.split(this, s.cut, up, down)
        // Out of a folder in another one, that comes into view again. Otherwise what is in it is only uncovered.
        if (closing && outer != 0f to 0f) alpha = open.coerceIn(0f, 1f); invalidate()
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); if (split) l.root.whole(this) }

    private val dusk = android.graphics.Paint().apply { color = 0x38000000 }
    override fun dispatchDraw(c: android.graphics.Canvas) {
        val s = rift; val b = band; if (s == null || b == null) return super.dispatchDraw(c)
        val (up, down) = now(); val top = s.cut - up; val bottom = s.cut + down; val w = width.toFloat(); val out = if (outer != 0f to 0f) 1f else open.coerceIn(0f, 1f)
        dusk.alpha = (0x38 * out).toInt(); c.drawRect(0f, 0f, w, top, dusk); c.drawRect(0f, bottom, w, height.toFloat(), dusk)
        b.draw(c, w, top, bottom, s.tip, s.below, (out * 3).coerceAtMost(1f))
        c.save(); c.clipRect(0f, top, w, bottom); super.dispatchDraw(c); c.restore()
    }

    private fun run(to: Float, ms: Int, done: () -> Unit) {
        moving?.let { it.removeAllListeners(); it.cancel() }
        val time = look.ms(ms)
        val a = android.animation.ValueAnimator.ofFloat(open, to).apply { addUpdateListener { pose(it.animatedValue as Float) } }
        a.duration = time
        a.interpolator = when { to == 0f -> android.view.animation.AccelerateInterpolator(1.3f); style == "POP" -> android.view.animation.OvershootInterpolator(2.2f); else -> android.view.animation.DecelerateInterpolator(1.8f) }
        a.doOnEnd { if (moving === a) moving = null; if (to == 0f) alpha = 0f; done() }
        moving = a; a.start()
    }

    fun dismiss(done: () -> Unit) {
        if (closing) return
        closing = true
        panel.requestFocus() // commits a pending rename
        if (style == "NONE" || look.ms(1) == 0L || !isAttachedToWindow) done()
        else { if (moving == null) rest = panel.translationY; run(0f, prefs[P.folderAnimationMs] * 3 / 4, done) }
    }

    /** What is under the middle of an icon at root coordinates, if anything. */
    fun itemAt(x: Float, y: Float): Item? = views.firstOrNull { (_, v) -> v.isShown && l.boundsInRoot(v).apply { inset(width() / 5, height() / 5) }.contains(x.toInt(), y.toInt()) }?.first

    fun viewOf(item: Item): IconView? = views.firstOrNull { it.first === item }?.second as? IconView
    /** How many things are in here besides [moving]. */
    fun besides(moving: Item) = views.count { it.first !== moving }

    /** What the drawer folder calls [item], if that is one of those in here. */
    fun keyOf(item: Item): String? = keys.getOrNull(views.indexOfFirst { it.first === item })

    /** Which way to go on from root coordinates at the edge of what can be seen of a long folder: -1 back, 1 on. 0 if they are not there, or there is nothing more. */
    fun rollAt(x: Float, y: Float): Int {
        val b = l.boundsInRoot(body); val p = l.boundsInRoot(panel); if (!p.contains(x.toInt(), y.toInt())) return 0
        if (body is PagedView) return (if (x < b.left + dp(16)) -1 else if (x > b.right - dp(16)) 1 else 0).let { if (rtl) -it else it }.takeIf { body.page + it in 0 until body.childCount } ?: 0
        return (if (y < b.top + dp(28)) -1 else if (y > b.bottom - dp(28)) 1 else 0).takeIf { it != 0 && body.canScrollVertically(it) } ?: 0
    }
    val turnsPages get() = body is PagedView
    fun roll(way: Int) { if (body is PagedView) { if (way > 0) body.next() else body.previous() } else body.scrollBy(0, way * dp(5)) }

    /** Index at which something dropped at root coordinates should be inserted, or null if outside the panel. */
    fun indexAt(x: Float, y: Float, moving: Item): Int? {
        // Leaving a drawer folder closes the drawer as well, so that takes a little more than a finger that slips over the border.
        if (!l.boundsInRoot(panel).apply { if (group != null) inset(-dp(20), -dp(20)) }.contains(x.toInt(), y.toInt())) return null
        val others = views.filter { it.first !== moving }
        val near = others.filter { it.second.isShown }.minByOrNull { (_, v) -> home(v).let { b -> Math.hypot((b.centerX() - x).toDouble(), (b.centerY() - y).toDouble()) } } ?: return others.size
        val i = others.indexOf(near)
        return if (x > home(near.second).centerX() != rtl) i + 1 else i
    }

    /** Where an icon belongs, even while it is moved aside. */
    private fun home(v: View) = l.boundsInRoot(v).apply { offset(-v.translationX.toInt(), -v.translationY.toInt()) }

    /** Whether what is in here goes by name, so that nothing has to make way. */
    val sorted get() = (group?.sorted ?: folder?.sorted) == true

    /** Where each icon is on its way to. */
    private val bound = HashMap<View, Pair<Float, Float>>()

    /** Opens a gap for [moving] at the index [gap], or closes it when that is null. */
    fun makeWay(gap: Int?, moving: Item, ms: Long) {
        // Without the moving item, the rest close up; the gap then pushes those after it back by one.
        val order = views.filter { it.first !== moving }.map { it.second }
        order.forEachIndexed { k, v ->
            val p = v.layoutParams as CellLayout.Params; val cell = v.parent as CellLayout
            val now = views.indexOfFirst { it.second === v }
            val slot = if (gap == null) now else if (k >= gap) k + 1 else k
            // An icon that would change page stays where it is until the drop.
            val same = slot / perPage == now / perPage && (slot % perPage) / cell.cols < cell.rows
            val dx = if (same) (slot % perPage) % cell.cols - p.x else 0f; val dy = if (same) (slot % perPage) / cell.cols - p.y else 0f
            val to = dx * cell.cellW * (if (rtl) -1 else 1) to dy * cell.cellH
            // This is asked for with every move of the finger. Starting over each time, an icon would not get anywhere until the finger rests.
            if (bound.put(v, to) ?: (0f to 0f) != to) v.animate().translationX(to.first).translationY(to.second).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).setDuration(ms).start()
        }
    }
}

/**
 * Puts a folder's window at a point between closed (0) and open (1). Its icon is at [px], [py], seen from the window, and as wide as this
 * [part] of it. [rest]: how far down the window is once it is open. [far]: how far it comes from if it slides. The settings show it like this too.
 */
internal fun folderPose(style: String, panel: View, t: Float, px: Float, py: Float, part: Float, rest: Float, far: Float) {
    val shut = 1 - t; val w = panel.width.toFloat(); val h = panel.height.toFloat()
    when (style) {
        "ZOOM" -> { panel.pivotX = px.coerceIn(0f, w); panel.pivotY = py.coerceIn(0f, h); panel.scaleX = 1 - shut * (1 - part.coerceIn(.2f, .6f)); panel.scaleY = panel.scaleX }
        "POP" -> { panel.pivotX = w / 2; panel.pivotY = h / 2; panel.scaleX = 1 - shut * .45f; panel.scaleY = panel.scaleX }
        "SLIDE" -> panel.translationY = rest + shut * far
        "UNFOLD" -> { panel.pivotX = w / 2; panel.pivotY = py.coerceIn(0f, h); panel.scaleY = t.coerceAtLeast(0f) }
        "FLIP" -> { panel.cameraDistance = 9000 * panel.resources.displayMetrics.density; panel.pivotX = w / 2; panel.pivotY = h / 2; panel.rotationY = shut * 90 }
    }
}
