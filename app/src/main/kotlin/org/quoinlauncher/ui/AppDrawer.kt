package org.quoinlauncher.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.hypot
import org.quoinlauncher.R
import org.quoinlauncher.apps.AppEntry
import org.quoinlauncher.model.Group
import org.quoinlauncher.model.GroupTree
import org.quoinlauncher.model.GroupType
import org.quoinlauncher.model.Item
import org.quoinlauncher.model.ItemType
import org.quoinlauncher.model.P
import org.quoinlauncher.str

/** All apps, in tabs. Each tab is a vertical grid, a list, or a set of horizontal pages. */
@SuppressLint("ViewConstructor")
class AppDrawer(private val l: LauncherActivity) : FrameLayout(l) {
    private sealed class Entry { class A(val app: AppEntry) : Entry(); class F(val group: Group) : Entry() }
    private class Tab(val title: String, val entries: List<Entry>)

    private val prefs = l.app.prefs
    private var pager = PagedView(l)
    private var tabStrip: LinearLayout? = null
    private var firstPageOfTab = listOf<Int>()
    private var search: EditText? = null
    private val column = LinearLayout(l).apply { orientation = LinearLayout.VERTICAL }
    private var built = false
    private var y0 = 0f
    private var x0 = 0f
    private var taken = false
    private var atTop = false

    init { visibility = GONE; isClickable = true; addView(column) }

    val isOpen get() = visibility == VISIBLE && !closing
    private var closing = false

    fun invalidateContent() { built = false; if (isOpen) build() }

    /** Contents of a tab or folder in order, with folders at any depth. Folders with nothing to show are left out. */
    private fun contents(g: Group, tree: GroupTree): List<Entry> = g.apps.mapNotNull { k ->
        val id = Group.refId(k)
        if (id != null) tree[id]?.takeIf { f -> tree.appsIn(f.id).any(::shown) }?.let { Entry.F(it) }
        else if (shown(k)) Entry.A(l.app.apps[k]!!) else null
    }

    private fun shown(key: String) = key !in l.app.store.hidden && l.app.apps[key] != null

    /** The same contents as items, for a folder window. */
    fun itemsIn(g: Group): List<Item> = contents(g, GroupTree(l.app.store.groups)).map { e ->
        when (e) { is Entry.A -> appItem(e.app); is Entry.F -> groupItem(e.group) }
    }

    fun groupItem(g: Group) = Item(type = ItemType.FOLDER, title = g.title, container = 0, link = -g.id)
    private fun appItem(a: AppEntry) = Item(target = a.target, title = a.label, container = 0, profile = a.profile)

    private fun tabs(): List<Tab> {
        val store = l.app.store
        val tree = GroupTree(store.groups)
        val hiddenFromAll = store.groups.filter { it.hideFromAll }.flatMap { tree.appsIn(it.id) }.toSet()
        var main = l.app.apps.visible().filter { it.key !in hiddenFromAll }
        when (prefs[P.drawerSort]) {
            "USAGE" -> main = main.sortedByDescending { store.usage[it.key]?.count ?: 0 }
            "INSTALL" -> main = main.sortedByDescending { it.installed }
        }
        val folders: List<Entry> = tree.top().filter { f -> tree.appsIn(f.id).any(::shown) }.map { Entry.F(it) }
        val apps: List<Entry> = main.map { Entry.A(it) }
        val all = if (prefs[P.drawerFoldersFirst]) folders + apps
            else (folders + apps).sortedWith { a, b -> String.CASE_INSENSITIVE_ORDER.compare(name(a), name(b)) }
        val tabs = store.groups.filter { it.type != GroupType.FOLDER }.map { g ->
            if (g.type == GroupType.ALL_APPS) Tab(g.title, all) else Tab(g.title, contents(g, tree).sortedWith(compareBy({ it is Entry.A && prefs[P.drawerFoldersFirst] }, { name(it).lowercase() })))
        }
        val main0 = if (store.groups.any { it.type == GroupType.ALL_APPS }) emptyList() else listOf(Tab(str(R.string.apps), all))
        return (main0 + tabs).let { if (prefs[P.drawerTabs]) it else listOf(Tab(str(R.string.apps), all)) }
    }

    private fun name(e: Entry) = when (e) { is Entry.A -> e.app.label; is Entry.F -> e.group.title }

    private fun build() {
        built = true
        column.removeAllViews()
        val bg = l.look.drawer
        setBackgroundColor(bg)
        val tabs = tabs()
        val land = resources.displayMetrics.run { widthPixels > heightPixels }
        val cols = prefs[if (land) P.drawerColsLand else P.drawerCols]; val rows = prefs[if (land) P.drawerRowsLand else P.drawerRows]
        val style = l.look.drawerCell(l)
        val pad = dp(prefs[P.drawerPadW])

        pager = PagedView(l).apply {
            effect = prefs[P.drawerEffect]; infinite = prefs[P.drawerInfinite]; durationMs = l.look.ms(300, prefs[P.scrollSpeed])
            onPage = { highlight() }
        }
        val firsts = ArrayList<Int>()
        for (t in tabs) {
            firsts += pager.childCount
            if (prefs[P.drawerStyle] == "HORIZONTAL") {
                for (chunk in t.entries.chunked(cols * rows).ifEmpty { listOf(emptyList()) }) pager.addView(CellLayout(l, cols, rows).apply {
                    setPadding(pad, 0, pad, 0)
                    chunk.forEachIndexed { i, e -> put(view(e, style, false), (i % cols).toFloat(), (i / cols).toFloat(), 1f, 1f) }
                })
            } else pager.addView(scroller(t.entries, cols, style, pad, bg, t === tabs.first()))
        }
        firstPageOfTab = firsts

        val holder = FrameLayout(l).apply {
            if (prefs[P.drawerCards]) { background = Look.rounded(l.look.drawerCard, dp(12).toFloat()); clipToOutline = true }
            addView(pager)
        }
        val gap = if (prefs[P.drawerCards]) dp(8) else 0
        column.addView(holder, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(gap, gap, gap, gap) })
        val strip = if (tabs.size > 1) strip(tabs, bg) else null
        tabStrip = strip
        if (strip != null) column.addView(HorizontalScrollView(l).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true; addView(strip) }, if (prefs[P.drawerTabPosition] == "TOP") 0 else -1)
        search = null
        if (prefs[P.drawerSearch] != "NONE") {
            val s = searchField(bg); search = s
            column.addView(s, if (prefs[P.drawerSearch] == "TOP") 0 else -1, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(46)).apply { setMargins(dp(12), dp(8), dp(12), dp(4)) })
        }
        pager.jumpTo(0)
    }

    private fun strip(tabs: List<Tab>, bg: Int) = LinearLayout(l).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        tabs.forEachIndexed { i, t ->
            addView(TextView(l).apply {
                text = t.title; textSize = 14f; gravity = Gravity.CENTER; setPadding(dp(18), 0, dp(18), 0)
                setTextColor(Look.textOn(bg)); background = Look.pressable(Color.TRANSPARENT, 0f); setOnClickListener { pager.goTo(firstPageOfTab[i]) }
            }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)))
        }
    }

    private fun highlight() {
        val strip = tabStrip ?: return
        val now = firstPageOfTab.indexOfLast { it <= pager.page }
        for (i in 0 until strip.childCount) (strip.getChildAt(i) as TextView).run {
            alpha = if (i == now) 1f else .55f; paint.isFakeBoldText = i == now; isSelected = i == now; invalidate()
        }
    }

    private fun searchField(bg: Int) = EditText(l).apply {
        hint = str(R.string.search_apps); setSingleLine(); textSize = 15f; setPadding(dp(18), 0, dp(18), 0)
        val fg = Look.textOn(bg); setTextColor(fg); setHintTextColor(fg and 0x99FFFFFF.toInt())
        background = Look.rounded(fg and 0x14FFFFFF, dp(23).toFloat())
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
        setOnEditorActionListener { _, _, _ -> matches(text.toString()).firstOrNull()?.let { l.actions.open(it.target) } ?: l.actions.webSearch(text.toString()); true }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = filter(s.toString())
        })
    }

    private fun matches(q: String) = Match.apps(l.app.apps.visible(), q)
    private var results: RecyclerView? = null

    private fun filter(q: String) {
        val holder = pager.parent as FrameLayout
        results?.let(holder::removeView); results = null
        pager.visibility = if (q.isBlank()) VISIBLE else INVISIBLE
        if (q.isNotBlank()) results = scroller(matches(q).map { Entry.A(it) }, prefs[P.drawerCols], l.look.drawerCell(l), dp(prefs[P.drawerPadW]), l.look.drawer, false).also(holder::addView)
    }

    private fun view(e: Entry, style: CellStyle, horizontal: Boolean): IconView = when (e) {
        is Entry.A -> l.iconFor(appItem(e.app), style, horizontal)
        is Entry.F -> l.groupIcon(e.group, style, horizontal)
    }

    private class Holder(val box: FrameLayout) : RecyclerView.ViewHolder(box)

    private fun scroller(entries: List<Entry>, cols: Int, style: CellStyle, pad: Int, bg: Int, main: Boolean): RecyclerView {
        val list = prefs[P.drawerStyle] == "LIST"
        val frequent = if (main && prefs[P.drawerFrequent]) l.app.apps.frequent(if (list) 5 else cols).map { Entry.A(it) } else emptyList()
        val data: List<Entry> = frequent + entries
        val n = if (list) 1 else cols
        return RecyclerView(l).apply {
            setPadding(pad, dp(4), pad, dp(24)); clipToPadding = false; isVerticalScrollBarEnabled = false
            layoutManager = GridLayoutManager(l, n).apply {
                // Keep the frequently used row on a line of its own.
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(i: Int) = if (!list && frequent.isNotEmpty() && i == frequent.size - 1) n - (frequent.size - 1) % n else 1
                }
            }
            adapter = object : RecyclerView.Adapter<Holder>() {
                override fun getItemCount() = data.size
                override fun onCreateViewHolder(p: ViewGroup, t: Int) = Holder(FrameLayout(l).apply { layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) })
                override fun onBindViewHolder(h: Holder, i: Int) {
                    h.box.removeAllViews()
                    val single = !list && frequent.isNotEmpty() && i == frequent.size - 1
                    h.box.addView(view(data[i], style, list), LayoutParams(if (single) (this@apply.width - 2 * pad) / n else LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                }
            }
            if (prefs[P.drawerFastScroll] && prefs[P.drawerSort] == "NAME") addItemDecoration(FastScroller(this, Look.textOn(bg)) { i -> name(data[i]) })
        }
    }

    fun open(anchor: View?) {
        l.app.icons.refresh()
        if (!built) build() else if (!prefs[P.drawerKeepPosition]) {
            pager.jumpTo(0)
            for (i in 0 until pager.childCount) (pager.getChildAt(i) as? RecyclerView)?.scrollToPosition(0)
        }
        search?.setText("")
        closing = false
        animate().cancel(); visibility = VISIBLE; alpha = 1f; translationY = 0f; scaleX = 1f; scaleY = 1f
        val ms = l.look.ms(260)
        if (ms > 0) when (prefs[P.drawerAnimation]) {
            "SLIDE" -> { translationY = l.root.height * .5f; alpha = 0f; animate().translationY(0f).alpha(1f).setDuration(ms).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start() }
            "FADE" -> { alpha = 0f; animate().alpha(1f).setDuration(ms).start() }
            "ZOOM" -> { alpha = 0f; scaleX = .85f; scaleY = .85f; animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ms).start() }
            "CIRCLE" -> post {
                if (!isAttachedToWindow) return@post
                val a = anchor?.let(l::boundsInRoot)
                val x = a?.centerX() ?: (width / 2); val y = a?.centerY() ?: height
                ViewAnimationUtils.createCircularReveal(this, x, y, 0f, hypot(width.toFloat(), height.toFloat())).setDuration(ms * 3 / 2).start()
            }
        }
        if (prefs[P.drawerPersistentSearch]) search?.let { it.requestFocus(); l.showKeyboard(it) }
    }

    fun close(animate: Boolean = true) {
        if (!isOpen) return
        closing = true
        l.hideKeyboard()
        val ms = if (animate) l.look.ms(180) else 0
        val end = { visibility = GONE; closing = false; translationY = 0f; alpha = 1f }
        if (ms == 0L || prefs[P.drawerAnimation] == "NONE") end()
        else animate().alpha(0f).translationY(if (prefs[P.drawerAnimation] == "SLIDE") height * .4f else 0f).setDuration(ms).withEndAction(end).start()
    }

    /** Pulling down closes the drawer, once its list cannot scroll up any further. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x; y0 = e.y; taken = false
                val page = results ?: pager.getChildAt(pager.page)
                atTop = page == null || !page.canScrollVertically(-1)
                if (e.x > width - dp(28) && prefs[P.drawerFastScroll]) atTop = false
            }
            MotionEvent.ACTION_MOVE -> if (!taken && atTop && e.y - y0 > dp(70) && e.y - y0 > 2 * abs(e.x - x0) && !l.isDragging) {
                taken = true
                val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                super.dispatchTouchEvent(c); c.recycle()
                close()
            }
        }
        return if (taken) true else super.dispatchTouchEvent(e)
    }
}
