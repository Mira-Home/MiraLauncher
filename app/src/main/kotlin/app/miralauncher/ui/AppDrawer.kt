package app.miralauncher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.hypot
import app.miralauncher.R
import app.miralauncher.apps.AppEntry
import app.miralauncher.model.Group
import app.miralauncher.model.GroupTree
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.shownGroups
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.Shades
import app.miralauncher.str

/** Whether the screen is wider than high. */
val Context.wide get() = resources.displayMetrics.run { widthPixels > heightPixels }

/** How many apps stand in a row, in the drawer and wherever apps are found, which has its own number for a phone on its side. */
fun Prefs.drawerColumns(c: Context) = this[if (c.wide) P.drawerColsLand else P.drawerCols]

/** All apps, in tabs. Each tab is a vertical grid, a list, or a set of horizontal pages. */
@SuppressLint("ViewConstructor")
class AppDrawer(private val l: LauncherActivity) : FrameLayout(l) {
    private sealed class Entry { class A(val app: AppEntry) : Entry(); class F(val group: Group) : Entry()
        /** Not installed: offers to install it. */
        class M(val key: String) : Entry()
        class S(val shortcut: Launchable.Shortcut) : Entry() }
    private class Tab(val title: String, val entries: List<Entry>, val group: Group? = null, val widgets: Boolean = false)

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
    private var speed: VelocityTracker? = null
    private var shown = 1f
    private var opening = false
    private var settling: ValueAnimator? = null
    private val slop = ViewConfiguration.get(l).scaledTouchSlop
    private var atTop = false

    init { visibility = GONE; isClickable = true; addView(column) }

    val isOpen get() = visibility == VISIBLE && !closing
    private var closing = false

    fun invalidateContent() { built = false; if (isOpen) build() }

    /** What is listed here with its names, and the icons that there are for it. */
    private fun listed(all: List<Tab>): List<Any> = listOf<Any>(l.app.icons.stock) + all.map { t -> Triple(t.title, t.widgets, t.entries.map { when (it) { is Entry.A -> it.app.key to it.app.label; is Entry.F -> it.group.ref to it.group.title; is Entry.M -> it.key; is Entry.S -> it.shortcut } }) }
    private var listedNow = emptyList<Any>()
    /** After a change to what there is, and not to what it looks like. What is listed here is mostly still the same then, and stays as it is. */
    fun changed() {
        if (!built) return
        if (listed(tabs()) != listedNow) return invalidateContent()
        // Folders in it may have got something else inside. Lines that have just scrolled off would come back as they were.
        for (v in (0 until pager.childCount).map(pager::getChildAt) + results) (v as? RecyclerView)?.run { setItemViewCacheSize(0); setItemViewCacheSize(2) }
    }

    /** Contents of a tab or folder in order, with folders at any depth. Folders with nothing to show are left out. */
    private fun contents(g: Group, tree: GroupTree): List<Entry> = named(g, tree).map { it.second }
    /** The same with what [g] calls each of them. */
    private fun named(g: Group, tree: GroupTree): List<Pair<String, Entry>> = g.apps.mapNotNull { k ->
        val id = Group.refId(k)
        (if (id != null) tree[id]?.takeIf { f -> tree.appsIn(f.id).any(::here) }?.let { Entry.F(it) }
        else l.app.apps.find(k)?.let(Entry::A) ?: if (l.app.apps.offers(k)) Entry.M(k) else null)?.let { k to it }
    }.distinctBy { (_, it) -> when (it) { is Entry.A -> it.app.key; is Entry.M -> it.key.substringBefore('/'); is Entry.F, is Entry.S -> it } }
        .let { all -> if (g.sorted) all.sortedWith(compareBy<Pair<String, Entry>> { it.second !is Entry.F && prefs[P.drawerFoldersFirst] }.thenBy(l.app.apps.byName) { name(it.second) }) else all }

    /** Hiding an app takes it out of the main list. In folders and tabs it was put on purpose, so there it stays. */
    private fun here(key: String) = l.app.apps.find(key) != null || l.app.apps.offers(key)

    /** The same contents as items, for a folder window. */
    fun itemsIn(g: Group): List<Item> = namedIn(g).map { it.second }
    fun namedIn(g: Group): List<Pair<String, Item>> = named(g, GroupTree(l.app.store.groups)).map { (k, e) ->
        k to when (e) { is Entry.A -> appItem(e.app); is Entry.F -> groupItem(e.group); is Entry.M -> missingItem(e.key); is Entry.S -> shortcutItem(e.shortcut) }
    }

    fun groupItem(g: Group) = Item(type = ItemType.FOLDER, title = g.title, container = 0, link = -g.id)
    private fun missingItem(key: String) = Launchable.App(android.content.ComponentName.unflattenFromString(key.substringBefore('#'))!!, -1).let { t -> Item(target = t, title = missingName(key), container = 0) }
    private fun missingName(key: String) = l.app.store.overrides[key]?.title ?: l.app.store.nameOf(key.substringBefore('/'))
    private fun shortcutItem(s: Launchable.Shortcut) = Item(target = s, title = s.label, customTitle = true, container = 0)
    private fun appItem(a: AppEntry) = Item(target = a.target, title = a.label, container = 0, profile = a.profile)

    private fun tabs(): List<Tab> {
        val store = l.app.store
        val tree = GroupTree(l.app.shownGroups()); val byName = l.app.apps.byName
        val hiddenFromAll = tree.hiddenFromMain().mapNotNull { l.app.apps.find(it)?.key }.toSet() - prefs[P.drawerKeep]
        var main = l.app.apps.visible().filter { it.key !in hiddenFromAll }
        when (prefs[P.drawerSort]) {
            "USAGE" -> main = main.sortedByDescending { store.usage[it.key]?.count ?: 0 }
            "INSTALL" -> main = main.sortedByDescending { it.installed }
        }
        // Work apps get a tab of their own, unless there are no tabs to put them in.
        val work = if (prefs[P.drawerWorkTab] && prefs[P.drawerTabs]) main.map { it.profile }.distinct().filter(l.app.apps::isWork).let { w -> main.filter { it.profile in w } } else emptyList()
        main = main - work.toSet()
        val folders: List<Entry> = tree.top(prefs[P.drawerKeep], prefs[P.drawerAway], prefs[P.drawerHide]).filter { f -> tree.appsIn(f.id).any(::here) }.map { Entry.F(it) }
        val apps: List<Entry> = main.map { Entry.A(it) }
        // Folders are neither installed nor used themselves, so among apps they only have a place by name.
        val all = if (prefs[P.drawerFoldersFirst] || prefs[P.drawerSort] != "NAME") folders + apps else (folders + apps).sortedWith { a, b -> byName.compare(name(a), name(b)) }
        val tabs = store.groups.filter { it.type != GroupType.FOLDER }.map { g ->
            if (g.type == GroupType.ALL_APPS) Tab(g.title, all, g) else Tab(g.title, contents(g, tree).sortedWith(compareBy<Entry> { it !is Entry.F && prefs[P.drawerFoldersFirst] }.thenBy(byName) { name(it) }), g)
        }
        val main0 = if (store.groups.any { it.type == GroupType.ALL_APPS }) emptyList() else listOf(Tab(str(R.string.apps), all))
        val widgets = if (prefs[P.drawerWidgets]) listOf(Tab(str(R.string.menu_widgets), emptyList(), widgets = true)) else emptyList()
        val workTab = if (work.isNotEmpty()) listOf(Tab(str(R.string.work), work.map { Entry.A(it) })) else emptyList()
        return (main0 + tabs + workTab + widgets).let { if (prefs[P.drawerTabs]) it else listOf(Tab(str(R.string.apps), all)) }
    }

    private fun name(e: Entry) = when (e) { is Entry.A -> e.app.label; is Entry.F -> e.group.title; is Entry.M -> missingName(e.key); is Entry.S -> e.shortcut.label }

    /**
     * The tab someone is in, how far down, and what they typed. The drawer can be built anew while it is open, when the phone is turned
     * or an app is updated, and then all of it has to be as it was.
     */
    private inner class Place {
        private val at = firstPageOfTab.indexOfLast { it <= pager.page }
        private val tab = tabsNow.getOrNull(at)
        private val list = pager.getChildAt(pager.page)
        private val typed = search?.text?.toString().orEmpty(); private val caret = search?.selectionEnd ?: 0
        private val typing = search?.hasFocus() == true
        private val keys = typing && ViewCompat.getRootWindowInsets(this@AppDrawer)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        private val entry = when (list) {
            is RecyclerView -> (list.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition() ?: 0
            is CellLayout -> (pager.page - firstPageOfTab[at]) * list.cols * list.rows
            else -> 0
        }.coerceAtLeast(0)
        private val above = (list as? RecyclerView)?.let { l -> l.layoutManager?.findViewByPosition(entry)?.let { it.top - l.paddingTop } } ?: 0

        fun back() {
            val i = tabsNow.indexOfFirst { it.group?.id == tab?.group?.id && it.widgets == tab?.widgets && it.title == tab.title }
            if (i >= 0) {
                val first = firstPageOfTab[i]; val pages = (firstPageOfTab.getOrNull(i + 1) ?: pager.childCount) - first
                pager.jumpTo(first + ((pager.getChildAt(first) as? CellLayout)?.let { entry / (it.cols * it.rows) } ?: 0).coerceIn(0, maxOf(0, pages - 1)))
                ((pager.getChildAt(first) as? RecyclerView)?.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(entry, above)
            }
            val s = search ?: return
            if (typed.isNotEmpty()) { s.setText(typed); s.setSelection(caret.coerceIn(0, s.length())) }
            if (typing) s.requestFocus()
            if (keys) l.showKeyboard(s)
        }
    }

    /** All apps lie on one card, or each on its own. */
    private val oneCard get() = prefs[P.drawerCards] && !prefs[P.drawerCardEach]
    private val ownCards get() = prefs[P.drawerCards] && prefs[P.drawerCardEach]
    /** What is behind the apps: the drawer, or the one card on it. */
    private val ground get() = l.look.seen(l.look.drawer).let { if (oneCard) l.look.seen(l.look.drawerCard, it) else it }
    /** The space around a card that holds one app. */
    private val around get() = if (ownCards) dp(4) else 0
    private fun IconView.onCard() = apply { if (ownCards) background = l.look.card(l) }

    private fun build() {
        val place = if (isOpen) Place() else null
        built = true
        column.removeAllViews()
        val bg = l.look.seen(l.look.drawer)
        setBackgroundColor(l.look.drawer)
        val tabs = tabs(); tabsNow = tabs; listedNow = listed(tabs)
        val cols = prefs.drawerColumns(l); val rows = prefs[if (l.wide) P.drawerRowsLand else P.drawerRows]
        val style = l.look.drawerCell(l)
        val pad = dp(prefs[P.drawerPadW])

        pager = PagedView(l).apply {
            effect = prefs[P.drawerEffect]; infinite = prefs[P.drawerInfinite]; durationMs = l.look.ms(300, prefs[P.scrollSpeed])
            onPage = { highlight() }
        }
        val firsts = ArrayList<Int>()
        pager.holds = true; if (prefs[P.drawerIsolate] && tabs.size > 1) pager.together = { p -> firsts.indexOfLast { it <= p }.let { i -> firsts[i]..(firsts.getOrNull(i + 1) ?: pager.childCount) - 1 } }
        for (t in tabs) {
            firsts += pager.childCount
            if (t.widgets) pager.addView(homeWidgets(l, ground)) else if (prefs[P.drawerStyle] == "HORIZONTAL") {
                for (chunk in t.entries.chunked(cols * rows).ifEmpty { listOf(emptyList()) }) pager.addView(CellLayout(l, cols, rows).apply {
                    setPadding(pad, around, pad, around)
                    chunk.forEachIndexed { i, e -> put(FrameLayout(l).apply { clipChildren = false; addView(view(e, style, false), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { setMargins(around, around, around, around) }) }, (i % cols).toFloat(), (i / cols).toFloat(), 1f, 1f) }
                })
            } else pager.addView(scroller(t.entries, cols, style, pad, t === tabs.first()))
        }
        firstPageOfTab = firsts

        val holder = FrameLayout(l).apply {
            if (oneCard) { background = l.look.card(l); clipToOutline = true }
            addView(pager)
        }
        if ("DRAWER" in prefs[P.cardPlaces]) column.addView(CardsView(l, bg))
        val gap = if (oneCard) dp(8) else 0
        column.addView(holder, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(gap, gap, gap, gap) })
        val strip = if (tabs.size > 1) strip(tabs, bg) else null
        tabStrip = strip
        val searching = prefs[P.drawerSearch] != "NONE"
        val top = if (searching) prefs[P.drawerSearch] == "TOP" else prefs[P.drawerTabPosition] == "TOP"
        if (strip != null) {
            val scroll = HorizontalScrollView(l).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true; addView(strip) }
            column.addView(if (searching) scroll else withButtons(scroll, bg), if (prefs[P.drawerTabPosition] == "TOP") 0 else -1)
        } else if (!searching && prefs[P.drawerMenu].isNotEmpty()) column.addView(withButtons(View(l), bg), if (top) 0 else -1)
        search = null
        if (searching) {
            val s = searchField(bg); search = s
            column.addView(withButtons(searchBar(s, bg), bg), if (top) 0 else -1, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(46)).apply { setMargins(dp(12), dp(8), dp(12), dp(4)) })
        }
        pager.jumpTo(0)
        place?.back()
    }

    private fun strip(tabs: List<Tab>, bg: Int) = LinearLayout(l).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        tabs.forEachIndexed { i, t ->
            addView(Tabs.Tab(l, t.title, prefs[P.drawerTabStyle], bg, Shades.accent(l, bg), l.look).apply {
                setOnClickListener { pager.goTo(firstPageOfTab[i]) }
                setOnLongClickListener { v ->
                    val b = l.boundsInRoot(v)
                    l.menu(listOfNotNull(
                        t.group?.let { g -> MenuRow(str(R.string.edit_tab), symbol = R.drawable.ic_edit, line = true) { l.editGroup(g) } },
                        MenuRow(str(R.string.tabs_and_folders), symbol = DrawerEntry.GROUPS.symbol, line = true) { l.startActivity(Intent(l, GroupsActivity::class.java)) },
                        MenuRow(str(R.string.drawer_settings), symbol = DrawerEntry.DRAWER.symbol, line = true) { l.openSettings("drawer") },
                    ), b.centerX(), b.top, b.bottom)
                    true
                }
            }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)))
        }
    }

    /** [main] with the buttons chosen in settings after it. */
    private fun withButtons(main: View, bg: Int): View {
        val on = prefs[P.drawerMenu].let { if (DrawerEntry.used(prefs).isEmpty()) it - "MENU" else it }
        if (on.isEmpty()) return main
        return LinearLayout(l).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(main, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            fun button(key: String, icon: Int, name: Int, act: (View) -> Unit) {
                if (key in on) addView(ImageView(l).apply {
                    setImageResource(icon); setColorFilter(Look.textOn(bg)); scaleType = ImageView.ScaleType.CENTER; contentDescription = str(name)
                    background = Look.pressable(Color.TRANSPARENT, dp(22).toFloat()); setOnClickListener(act)
                }, LinearLayout.LayoutParams(dp(44), dp(44)))
            }
            button("SEARCH", R.drawable.ic_search, R.string.search) { l.openSearch() }
            button("STORE", R.drawable.ic_store, R.string.app_store) { l.actions.openStore() }
            button("MENU", R.drawable.ic_more, R.string.more) { v ->
                val b = l.boundsInRoot(v)
                l.menu(DrawerEntry.used(prefs).map { x -> MenuRow(str(x.called(prefs)), symbol = x.symbol, line = true) { x.act(l) } }, b.centerX(), b.top, b.bottom)
            }
        }
    }

    private var tabsNow = emptyList<Tab>()
    /** Whether the main list is in view, not some other tab. */
    val inMain get() = tabsNow.getOrNull(firstPageOfTab.indexOfLast { it <= pager.page })?.let { t -> !t.widgets && if (t.group != null) t.group.type == GroupType.ALL_APPS else t.title == str(R.string.apps) } ?: false

    private fun highlight() {
        val strip = tabStrip ?: return
        val now = firstPageOfTab.indexOfLast { it <= pager.page }
        for (i in 0 until strip.childCount) (strip.getChildAt(i) as Tabs.Tab).isNow(i == now)
        // With more tabs than fit, keep the current one in sight.
        val at = strip.getChildAt(now) ?: return
        (strip.parent as? HorizontalScrollView)?.let { it.smoothScrollTo((at.left + at.right - it.width) / 2, 0) }
    }

    /** What is written in the search field, on its own colour or on the drawer's. */
    private fun searchInk(bg: Int) = Look.textOn(l.look.drawerSearch?.let { androidx.core.graphics.ColorUtils.compositeColors(it, androidx.core.graphics.ColorUtils.setAlphaComponent(bg, 255)) } ?: bg)
    private fun searchBar(field: EditText, bg: Int) = searchInk(bg).let { fg -> BarWithButtons(l, prefs[P.drawerSearchButtons], fg, plain = prefs[P.drawerSearchPlain]).apply {
        gravity = Gravity.CENTER_VERTICAL; val r = dp(prefs[P.drawerSearchRadius]).toFloat()
        dress(l.look.drawerSearch?.let { l.look.panel("DRAWER", it, r) } ?: Look.rounded(Look.tone(bg) and 0x14FFFFFF, r), r, prefs[P.drawerSearchOutline], prefs[P.drawerSearchShadow])
        addView(field, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)); addButtons()
    } }

    private fun searchField(bg: Int) = TextField(l).apply {
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        hint = str(R.string.search_apps); setSingleLine(); textSize = 15f; setPadding(dp(18), 0, dp(18), 0)
        val fg = searchInk(bg); setTextColor(fg); setHintTextColor(fg and 0x99FFFFFF.toInt())
        background = null
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO or searchKeyboard(prefs)
        setOnEditorActionListener { _, _, _ -> matches(text.toString()).firstOrNull()?.let { l.actions.open(it.target) } ?: l.actions.webSearch(text.toString()); true }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = filter(s.toString())
        })
    }

    private fun matches(q: String) = l.app.apps.matching(q)
    private var results: RecyclerView? = null

    /** Drawer folders whose name matches. Folders with nothing to show are left out, as in the drawer itself. */
    fun folders(q: String): List<Group> = GroupTree(l.app.store.groups).let { tree ->
        l.app.store.groups.filter { g -> g.type == GroupType.FOLDER && tree.appsIn(g.id).any(::here) }
    }.map { it to Match.score(it.title, q) }.filter { it.second >= 60 }.sortedByDescending { it.second }.map { it.first }

    private fun filter(q: String) {
        val holder = pager.parent as FrameLayout
        results?.let(holder::removeView); results = null
        pager.visibility = if (q.isBlank()) VISIBLE else INVISIBLE
        if (q.isNotBlank()) results = scroller(folders(q).map { Entry.F(it) } + matches(q).map { Entry.A(it) }, prefs.drawerColumns(l), l.look.drawerCell(l), dp(prefs[P.drawerPadW]), false, searching = true).also(holder::addView)
    }

    private fun view(e: Entry, style: CellStyle, horizontal: Boolean): IconView = when (e) {
        is Entry.A -> l.iconFor(appItem(e.app), style, horizontal)
        is Entry.F -> l.groupIcon(e.group, style, horizontal)
        is Entry.M -> l.iconFor(missingItem(e.key), style, horizontal)
        is Entry.S -> l.iconFor(shortcutItem(e.shortcut), style, horizontal)
    }.onCard()

    private class Holder(val box: FrameLayout) : RecyclerView.ViewHolder(box)

    private fun scroller(entries: List<Entry>, cols: Int, style: CellStyle, pad: Int, main: Boolean, searching: Boolean = false): RecyclerView {
        val m = around
        val list = prefs[P.drawerStyle] == "LIST"
        val frequent = if (main && prefs[P.drawerFrequent]) l.app.apps.frequent(if (list) 5 else cols).map { Entry.A(it) } else emptyList()
        val shortcuts = if (main && prefs[P.drawerShortcuts]) l.app.apps.frequentShortcuts(if (list) 5 else cols).map { Entry.S(it) } else emptyList()
        val data: List<Entry> = frequent + shortcuts + entries
        // The last entry of each row of its own, and how many are in that row.
        val ends = HashMap<Int, Int>().apply { if (frequent.isNotEmpty()) put(frequent.size - 1, frequent.size); if (shortcuts.isNotEmpty()) put(frequent.size + shortcuts.size - 1, shortcuts.size) }
        val n = if (list) 1 else cols
        val rows = if (list) data.size else ends.size + (entries.size + n - 1) / n
        return AppList(l, rows, IconView(l, style, list).run { measure(0, 0); measuredHeight } + 2 * m, if (list) 0 else dp(8)).apply {
            setPadding(pad, dp(4), pad, dp(24)); clipToPadding = false; isVerticalScrollBarEnabled = false
            layoutManager = GridLayoutManager(l, n).apply {
                // Keep the frequently used ones on lines of their own.
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(i: Int) = if (list) 1 else ends[i]?.let { n - (it - 1) % n } ?: 1
                }
            }
            adapter = object : RecyclerView.Adapter<Holder>() {
                override fun getItemCount() = data.size
                override fun onCreateViewHolder(p: ViewGroup, t: Int) = Holder(AppList.Row(this@apply).apply { layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) })
                override fun onBindViewHolder(h: Holder, i: Int) {
                    h.box.removeAllViews()
                    val single = !list && i in ends
                    h.box.addView(view(data[i], style, list).apply { if (searching) (data[i] as? Entry.A)?.let { label = it.app.inSearch(prefs) } }, LayoutParams(if (single) (this@apply.width - 2 * pad) / n - 2 * m else LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(m, m, m, m) })
                }
            }
            if (prefs[P.drawerFastScroll] && prefs[P.drawerSort] == "NAME") addItemDecoration(FastScroller(this, Shades.accent(l, ground)) { i -> name(data[i]) })
        }
    }

    /** Builds the drawer ahead of time, so that opening it does not stutter. */
    fun prepare() {
        if (built) return
        l.app.icons.refresh(); build()
        // Fill the first rows too, once their icons are drawn.
        val w = l.root.width; val h = l.root.height
        if (w > 0 && h > 0 && visibility == GONE) {
            measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)); layout(0, 0, w, h)
        }
    }

    private fun ready() {
        l.app.icons.refresh()
        if (!built) build() else if (!prefs[P.drawerKeepPosition]) {
            pager.jumpTo(0)
            for (i in 0 until pager.childCount) (pager.getChildAt(i) as? RecyclerView)?.scrollToPosition(0)
        }
        search?.setText("")
        closing = false; settling?.cancel(); shown = 1f
        animate().cancel(); visibility = VISIBLE; alpha = 1f; translationY = 0f; scaleX = 1f; scaleY = 1f
    }

    fun open(anchor: View?) {
        ready()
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
        focusSearch()
    }

    private fun focusSearch() {
        if (prefs[P.drawerPersistentSearch]) search?.let { it.requestFocus(); l.showKeyboard(it) }
    }

    fun close(animate: Boolean = true) {
        if (!isOpen) return
        closing = true
        l.hideKeyboard()
        val ms = if (animate) l.look.ms(180) else 0
        settling?.cancel()
        val end = { visibility = GONE; closing = false; translationY = 0f; alpha = 1f; scaleX = 1f; scaleY = 1f }
        if (ms == 0L || prefs[P.drawerAnimation] == "NONE") end()
        else animate().alpha(0f).translationY(if (prefs[P.drawerAnimation] == "SLIDE") height * .4f else 0f).setDuration(ms).withEndAction(end).start()
    }

    // ---- Following the finger ---------------------------------------------------------------------------------------

    /** Circle and None have no half-way state worth holding, so with those the drawer opens once the swipe is clear. */
    val follows get() = prefs[P.drawerFollow] && l.look.ms(100) > 0 && prefs[P.drawerAnimation] in setOf("SLIDE", "FADE", "ZOOM")
    /** Whether it also goes down with the finger, rather than stay where it is and search. */
    private val pulls get() = follows && prefs[P.drawerPull] != "SEARCH"
    private val travel get() = l.root.height * if (prefs[P.drawerAnimation] == "SLIDE") 1f else .5f

    fun beginFollow() { ready(); opening = true; reveal(0f) }

    /** Shows the drawer after the finger has moved [up] pixels from where it is closed. */
    fun follow(up: Float) = reveal(up / travel)

    private fun reveal(p: Float) {
        shown = p.coerceIn(0f, 1f)
        when (prefs[P.drawerAnimation]) {
            "SLIDE" -> translationY = (1 - shown) * l.root.height
            "ZOOM" -> { alpha = shown; scaleX = .85f + .15f * shown; scaleY = scaleX }
            else -> alpha = shown
        }
        l.showHome(1 - shown)
    }

    /** Carries on where the finger let go, to whichever end it was heading for. [upSpeed] is in pixels per second. */
    fun settle(upSpeed: Float, cancelled: Boolean = false) {
        val fast = ViewConfiguration.get(l).scaledMinimumFlingVelocity * 6
        val open = !cancelled && if (abs(upSpeed) > fast) upSpeed > 0 else shown > if (opening) .25f else .8f
        closing = !open
        if (!open) l.hideKeyboard()
        val to = if (open) 1f else 0f
        settling?.cancel()
        settling = ValueAnimator.ofFloat(shown, to).apply {
            duration = maxOf(60, (l.look.ms(280) * abs(to - shown)).toLong()); interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { reveal(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var stopped = false
                override fun onAnimationCancel(a: Animator) { stopped = true }
                override fun onAnimationEnd(a: Animator) {
                    if (stopped) return
                    if (open) focusSearch() else { visibility = GONE; closing = false; translationY = 0f; alpha = 1f; scaleX = 1f; scaleY = 1f }
                    l.drawerSettled()
                }
            })
            start()
        }
    }

    /** Pulling down closes the drawer, once its list cannot scroll up any further. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        // Screen positions, because the drawer itself moves under the finger.
        val dx = e.rawX - x0; val dy = e.rawY - y0
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.rawX; y0 = e.rawY; taken = false
                speed?.recycle(); speed = VelocityTracker.obtain()
                val page = results ?: pager.getChildAt(pager.page)
                atTop = page == null || !page.canScrollVertically(-1)
                if ((if (rtl) width - e.x else e.x) > width - dp(28) && prefs[P.drawerFastScroll]) atTop = false
            }
            MotionEvent.ACTION_MOVE -> if (!taken && atTop && prefs[P.drawerPull] == "SEARCH") {
                if (dy > dp(64) && dy > 2 * abs(dx) && !l.isDragging) {
                    taken = true; closing = false
                    val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(c); c.recycle()
                    search?.let { it.requestFocus(); l.showKeyboard(it) } ?: l.openSearch()
                }
            } else if (!taken && atTop && dy > (if (follows) slop * 2 else dp(70)) && dy > 2 * abs(dx) && !l.isDragging) {
                taken = true
                val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                super.dispatchTouchEvent(c); c.recycle()
                if (follows) { settling?.cancel(); opening = false; y0 = e.rawY } else l.closeDrawer()
            } else if (taken && pulls && !closing) reveal(1 - dy / travel)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (taken && pulls && !closing) {
                track(e)
                if (e.actionMasked == MotionEvent.ACTION_UP) reveal(1 - dy / travel)
                val v = speed?.run { computeCurrentVelocity(1000); -yVelocity } ?: 0f
                val ms = e.eventTime - e.downTime
                settle(if (v == 0f && ms in 1..300) -dy * 1000 / ms else v)
            }
        }
        track(e)
        return if (taken) true else super.dispatchTouchEvent(e)
    }

    private fun track(e: MotionEvent) { val m = MotionEvent.obtain(e); m.setLocation(e.rawX, e.rawY); speed?.addMovement(m); m.recycle() }
}
