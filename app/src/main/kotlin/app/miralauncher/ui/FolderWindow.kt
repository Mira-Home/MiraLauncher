package app.miralauncher.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.miralauncher.R
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.str

/** An open folder, from the home screen or the drawer. */
@SuppressLint("ViewConstructor")
class FolderWindow(
    private val l: LauncherActivity, title: String, items: List<Item>, val folder: Item?, anchor: View?, private val onRename: ((String) -> Unit)?, private val more: (View) -> Unit, private val was: FolderWindow? = null,
) : FrameLayout(l) {
    private val prefs = l.app.prefs
    private val look = l.look
    private val immersive = prefs[P.folderStyle] == "IMMERSIVE"
    val panel = LinearLayout(l)
    private val views = ArrayList<Pair<Item, View>>()
    private var perPage = 1
    private lateinit var body: View
    private var closing = false

    init {
        isClickable = true
        setOnClickListener { l.closeFolders() }
        val cols = prefs[P.folderCols]
        val w = resources.displayMetrics.widthPixels; val h = resources.displayMetrics.heightPixels
        val cell = look.folderCell(l)
        val cellW = minOf((w - dp(56)) / cols, maxOf(dp(84), cell.iconSize + dp(12)))
        val probe = IconView(l, cell).apply { label = "x"; measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED) }
        val cellH = minOf(probe.measuredHeight, (h * 2 / 3) / prefs[P.folderRows])
        // Few items make a small square. Many get more rows than chosen as long as they fit on the screen, rather than a second page.
        val shownCols = if (immersive) cols else minOf(cols, maxOf(FolderShape.side(items.size), 2))
        val rows = maxOf(prefs[P.folderRows], minOf((items.size + shownCols - 1) / shownCols, (h * 3 / 4) / cellH))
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
            body = ScrollView(l).apply { isVerticalScrollBarEnabled = r > rows; addView(grid(items, r), ViewGroup.LayoutParams(gridW, cellH * r)) }
            body.layoutParams = LinearLayout.LayoutParams(gridW, cellH * minOf(r, rows))
        }

        panel.orientation = LinearLayout.VERTICAL
        panel.gravity = Gravity.CENTER_HORIZONTAL
        panel.isClickable = true
        panel.setPadding(dp(12), dp(12), dp(12), dp(12))
        if (immersive) setBackgroundColor(look.folder) else { panel.background = look.panel(look.folder, dp(prefs[P.folderRadius]).toFloat()); if (prefs[P.folderShadow]) panel.elevation = dp(8).toFloat() }
        var heading: View? = null; var headingSize: LinearLayout.LayoutParams? = null
        if (prefs[P.folderTitle]) {
        val name = EditText(l).apply {
            setText(title); hint = str(R.string.unnamed_folder); setSingleLine(); gravity = Gravity.CENTER; background = null; textSize = 17f
            setTextColor(Look.textOn(look.folder)); setHintTextColor(Look.textOn(look.folder) and 0x80FFFFFF.toInt())
            isEnabled = onRename != null; imeOptions = EditorInfo.IME_ACTION_DONE
            setOnFocusChangeListener { _, f -> if (!f && text.toString() != title) onRename?.invoke(text.toString()) }
            setOnEditorActionListener { v, _, _ -> v.clearFocus(); l.hideKeyboard(); true }
        }
            // The icons decide how wide the window is. A long name moves to the side and gets smaller first, and only then makes it wider.
            val side = dp(40)
            name.setPadding(0, name.paddingTop, 0, name.paddingBottom)
            fun needs() = name.paint.measureText(title).toInt() + dp(4)
            val middle = needs() + 2 * side <= gridW
            if (!middle) for (size in listOf(16f, 15f, 14f, 13f)) if (needs() + side + dp(8) > gridW) name.textSize = size
            val wide = if (middle) gridW else (needs() + side + dp(8)).coerceIn(gridW, maxOf(gridW, w - dp(40)))
            heading = LinearLayout(l).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(View(l), LinearLayout.LayoutParams(if (middle) side else dp(8), 1))
                addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(android.widget.ImageView(l).apply {
                    id = R.id.folder_menu; setImageResource(R.drawable.ic_more); setColorFilter(Look.textOn(look.folder)); scaleType = android.widget.ImageView.ScaleType.CENTER
                    contentDescription = str(R.string.more); background = Look.pressable(Color.TRANSPARENT, dp(20).toFloat()); setOnClickListener { more(it) }
                }, LinearLayout.LayoutParams(side, dp(44)))
            }
            headingSize = LinearLayout.LayoutParams(wide, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val above = prefs[P.folderTitleAt] == "TOP"
        if (above) heading?.let { panel.addView(it, headingSize) }
        panel.addView(body)
        (body as? PagedView)?.let { p ->
            val dots = PageIndicator(l, "DOTS", Look.textOn(look.folder), p); p.onScroll = { dots.invalidate() }
            panel.addView(dots, LinearLayout.LayoutParams(gridW, dp(16)))
        }
        if (!above) heading?.let { panel.addView(it, headingSize) }
        panel.isFocusableInTouchMode = true

        addView(panel, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        if (!immersive) post { place(anchor) }
        if (was == null) animateIn(anchor)
        else post { panel.x = was.panel.x; panel.y = was.panel.y; (body as? PagedView)?.jumpTo((was.body as? PagedView)?.page ?: 0); body.scrollY = was.body.scrollY }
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

    private fun animateIn(anchor: View?) {
        val ms = look.ms(220)
        val style = prefs[P.folderAnimation]
        if (ms == 0L || style == "NONE") return
        alpha = 0f
        post {
            if (style == "CIRCLE" && isAttachedToWindow) {
                alpha = 1f
                val a = anchor?.takeIf { it.isAttachedToWindow }?.let(l::boundsInRoot)
                val target = if (immersive) this else panel
                val cx = (a?.centerX() ?: (width / 2)) - if (immersive) 0 else panel.x.toInt()
                val cy = (a?.centerY() ?: (height / 2)) - if (immersive) 0 else panel.y.toInt()
                android.view.ViewAnimationUtils.createCircularReveal(target, cx, cy, 0f, Math.hypot(width.toDouble(), height.toDouble()).toFloat()).setDuration(ms * 3 / 2).start()
            } else {
                animate().alpha(1f).setDuration(ms).start()
                if (style == "ZOOM") { panel.scaleX = .7f; panel.scaleY = .7f; panel.animate().scaleX(1f).scaleY(1f).setDuration(ms).start() }
            }
        }
    }

    fun dismiss(done: () -> Unit) {
        if (closing) return
        closing = true
        panel.requestFocus() // commits a pending rename
        val ms = if (prefs[P.folderAnimation] == "NONE") 0 else look.ms(140)
        if (ms == 0L) done() else animate().alpha(0f).setDuration(ms).withEndAction(done).start()
    }

    /** What is under the middle of an icon at root coordinates, if anything. */
    fun itemAt(x: Float, y: Float): Item? = views.firstOrNull { (_, v) -> v.isShown && l.boundsInRoot(v).apply { inset(width() / 5, height() / 5) }.contains(x.toInt(), y.toInt()) }?.first

    /** Index at which something dropped at root coordinates should be inserted, or null if outside the panel. */
    fun indexAt(x: Float, y: Float, moving: Item): Int? {
        if (!l.boundsInRoot(panel).contains(x.toInt(), y.toInt())) return null
        val others = views.filter { it.first !== moving }
        val near = others.filter { it.second.isShown }.minByOrNull { (_, v) -> home(v).let { b -> Math.hypot((b.centerX() - x).toDouble(), (b.centerY() - y).toDouble()) } } ?: return others.size
        val i = others.indexOf(near)
        return if (x > home(near.second).centerX() != rtl) i + 1 else i
    }

    /** Where an icon belongs, even while it is moved aside. */
    private fun home(v: View) = l.boundsInRoot(v).apply { offset(-v.translationX.toInt(), -v.translationY.toInt()) }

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
            v.animate().translationX(dx * cell.cellW * if (rtl) -1 else 1).translationY(dy * cell.cellH).setDuration(ms).start()
        }
    }
}
