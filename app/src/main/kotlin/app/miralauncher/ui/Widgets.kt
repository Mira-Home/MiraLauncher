package app.miralauncher.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.TextView
import android.widget.Toast
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import app.miralauncher.icons.Pane
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.Box
import app.miralauncher.model.Grid
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.model.Launchable
import app.miralauncher.model.Prefs

/** Where the sizes in a widget's layout are to be looked up: only its app knows them. Null if that is not there any more. */
@androidx.annotation.RequiresApi(31)
internal fun theirs(c: Context, info: AppWidgetProviderInfo): Context? = try {
    info.activityInfo.applicationInfo?.let(c.packageManager::getResourcesForApplication)?.let { r ->
        val look = r.newTheme().apply { applyStyle(android.R.style.Theme_DeviceDefault_Light_DarkActionBar, true) }
        object : android.content.ContextWrapper(c) { override fun getResources() = r; override fun getAssets() = r.assets; override fun getTheme() = look }
    }
} catch (_: android.content.pm.PackageManager.NameNotFoundException) { null }

/** What a widget of [info] is made in when it is only looked at. */
@androidx.annotation.RequiresApi(31)
internal fun widgetFrame(c: Context, info: AppWidgetProviderInfo): android.widget.FrameLayout {
    val theirs = theirs(c, info) ?: c
    return object : android.widget.FrameLayout(c) { override fun generateLayoutParams(a: android.util.AttributeSet) = LayoutParams(theirs, a) }
}

/**
 * A widget. Android 12 itself, but not 12L or any other version, looks for the size of its outermost view in Mira instead of its app. It finds none,
 * and shows "Couldn't add widget" from the second time on that the widget is made: at first, the layout for waiting puts that right by chance.
 */
internal open class WidgetView(c: Context) : AppWidgetHostView(c) {
    private var whose: AppWidgetProviderInfo? = null
    private var theirs: Context? = null
    override fun generateLayoutParams(a: android.util.AttributeSet): LayoutParams {
        if (android.os.Build.VERSION.SDK_INT != 31) return super.generateLayoutParams(a)
        val i = appWidgetInfo; if (i !== whose) { whose = i; theirs = i?.let { theirs(context, it) } }
        return theirs?.let { LayoutParams(it, a) } ?: super.generateLayoutParams(a)
    }
}

/** A widget that can be added, or a shortcut that [maker] or Mira itself makes when [asked]. Without any of these it is Mira's search bar. */
class WidgetChoice(
    val info: AppWidgetProviderInfo?, val app: String, val label: String, val cols: Int, val rows: Int, val maker: android.content.pm.ActivityInfo? = null,
    val asked: Intent? = maker?.let { Makers.ask(ComponentName(it.packageName, it.name)) }, /** The drawing of one of Mira's own. */ val sign: Int = 0,
) {
    val pkg get() = info?.provider?.packageName ?: maker?.packageName
    /** What is dragged to a page. */
    fun item() = asked?.let { Item(target = Launchable.Launch(it, label), title = label, container = 0) }
        ?: Item(type = if (info == null) ItemType.SEARCH_BAR else ItemType.WIDGET, container = 0, w = cols.toFloat(), h = rows.toFloat(), provider = info?.provider)
}

/**
 * Hosts app widgets, and walks new or imported ones through Android's permission and setup screens.
 * Widgets are built with the application's context: an AppCompat activity swaps in its own image and text views, which
 * Android does not let widgets control, and then all there is to see is "Couldn't add widget".
 */
class Widgets(private val l: LauncherActivity) {
    private val manager: AppWidgetManager = AppWidgetManager.getInstance(l)
    private val host = object : AppWidgetHost(l.applicationContext, HOST_ID) {
        override fun onCreateView(c: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = HostView(context, dark)
    }
    /** Whether Mira is dark, if the rest of the phone is the other way round. */
    private val dark get() = l.look.night.takeIf { it != Look.systemNight() }
    /** Widgets are dark when Mira is, and light when it is not. Android 16 is the first to go by the launcher here. Before, they only follow the phone. */
    private val context: Context get() = l.applicationContext.let { c -> val night = dark; if (night == null) c else c.createConfigurationContext(Configuration().apply { uiMode = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO }) }
    private val views = HashMap<Int, HostView>()
    private var fresh: Item? = null

    /**
     * Android hands over all that widgets changed meanwhile in one parcel. If that is too large, it is lost, though later changes do
     * arrive. So then every widget is made anew, which fetches what each one shows by itself.
     */
    fun start() { try { host.startListening() } catch (e: RuntimeException) { android.util.Log.w("Mira", "Widgets are fetched one by one", e); views.clear(); round++; l.rebuild() } }
    /** How often all of them were made anew. */
    private var round = 0
    fun stop() = host.stopListening()

    /** A live widget, or a placeholder to tap when an imported one still needs connecting. */
    fun viewFor(item: Item): View {
        val info = if (item.widgetId >= 0) manager.getAppWidgetInfo(item.widgetId) else null
        if (info == null) return placeholder(item)
        // On a card of Mira's page it goes with that. The user may have a look for this one alone.
        val dress = if (item.container == 0L) null else Dress.of(l, l.look, item.look ?: l.app.prefs[P.widgetStyle]) { ink -> l.app.backdrop.words(ink, Dress.READS, l.look.pane("CARD") ?: Pane.USUAL) }
        // It is easier to get one anew than to take off everything that another look has changed.
        if (views[item.widgetId]?.let { it.dress?.key != dress?.key || it.dark != dark } == true) views.remove(item.widgetId)
        val v = views.getOrPut(item.widgetId) { host.createView(context, item.widgetId, info) as HostView }
        v.dress = dress
        (v.parent as? ViewGroup)?.removeView(v)
        val r = l.dp(l.app.prefs[P.widgetRadius]).toFloat()
        v.clipToOutline = r > 0
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(v.paddingLeft, v.paddingTop, v.width - v.paddingRight, v.height - v.paddingBottom, r)
        }
        v.onLong = { l.beginPress(item, v, false) }
        return v
    }

    /** Widgets on cards, and where to tell their number. They are not among the things on the home screen. */
    private val onCards = java.util.IdentityHashMap<Item, (Int) -> Unit>()

    /** The widget [provider] on a card. [told] gets its number once Android has allowed it, or -1 if the user backed out. */
    fun onCard(provider: String, id: Int, told: (Int) -> Unit): View {
        val item = Item(type = ItemType.WIDGET, provider = ComponentName.unflattenFromString(provider), widgetId = id, container = 0)
        val v = viewFor(item)
        if (v is HostView) v.onLong = null else { onCards[item] = told; v.setOnLongClickListener(null); v.isLongClickable = false }
        return v
    }

    /** What the app [pkg] is called, if it is there. It may have given up the widget since. */
    private fun appName(pkg: String): String = try { l.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() } } catch (_: PackageManager.NameNotFoundException) { pkg }

    /** What decides how [item] looks, for as long as the look of everything else stays the same. The app of a widget may have gone, or come back. */
    fun sight(item: Item): List<Any?> = (if (item.widgetId >= 0) manager.getAppWidgetInfo(item.widgetId) else null).let { info ->
        listOf(round, dark, item.widgetId, item.look, info?.provider, if (info == null) manager.installedProviders.any { it.provider == item.provider } else null)
    }

    private fun placeholder(item: Item): View {
        val info = manager.installedProviders.firstOrNull { it.provider == item.provider }
        return TextView(l).apply {
            text = info?.loadLabel(l.packageManager)?.let { l.str(R.string.tap_to_connect, it) } ?: l.str(R.string.widget_missing, appName(item.provider?.packageName.orEmpty()))
            gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 13f; background = Look.pressable(0x66000000, dp(14).toFloat())
            setOnClickListener { if (info != null) bind(item, info) else l.actions.open(Launchable.App(item.provider!!, item.profile)) }
            setOnLongClickListener { l.beginPress(item, this, false); true }
            setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) GestureLayer.of(this)?.onItem = true; false }
        }
    }

    private fun bind(item: Item, info: AppWidgetProviderInfo) {
        val id = host.allocateAppWidgetId()
        item.widgetId = id
        if (manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) configure(item, info)
        else try { l.startForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)) { code, _ ->
            if (code == Activity.RESULT_OK) configure(item, info) else cancel(item)
        } } catch (_: ActivityNotFoundException) { cancel(item) } catch (_: SecurityException) { cancel(item) }
    }

    private fun configure(item: Item, info: AppWidgetProviderInfo) {
        if (info.configure == null) return finish(item)
        try {
            l.resultFor(CONFIGURE) { code, _ -> if (code == Activity.RESULT_OK) finish(item) else cancel(item) }
            host.startAppWidgetConfigureActivityForResult(l, item.widgetId, 0, CONFIGURE, opens())
        } catch (_: ActivityNotFoundException) { finish(item) } catch (_: SecurityException) { finish(item) }
    }

    /** Whether the settings of this widget can be opened again at any time. Its app says so, which it can since Android 9. For all others they are only there while it is placed. */
    fun settable(item: Item): Boolean = android.os.Build.VERSION.SDK_INT >= 28 && item.widgetId >= 0 &&
        manager.getAppWidgetInfo(item.widgetId)?.let { it.configure != null && it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0 } == true
    /** Opens them. Whatever comes of it, the widget stays where it is. */
    fun settings(item: Item) = try { host.startAppWidgetConfigureActivityForResult(l, item.widgetId, 0, SETTINGS, opens()) } catch (_: ActivityNotFoundException) { gone() } catch (_: SecurityException) { gone() }
    private fun gone() = Toast.makeText(l, l.str(R.string.no_app_opens), Toast.LENGTH_SHORT).show()

    private fun finish(item: Item) { onCards.remove(item)?.let { return it(item.widgetId) }; fresh = null; l.app.store.save(item); l.rebuild() }

    /** The user backed out: a new widget disappears, an imported one goes back to being a placeholder. */
    private fun cancel(item: Item) {
        host.deleteAppWidgetId(item.widgetId); item.widgetId = -1
        onCards[item]?.let { return it(-1) }
        if (item === fresh) { fresh = null; l.app.store.delete(item) }
        l.rebuild()
    }

    fun delete(item: Item) { if (item.widgetId >= 0) { host.deleteAppWidgetId(item.widgetId); views.remove(item.widgetId) } }

    fun has(pkg: String) = manager.installedProviders.any { it.provider.packageName == pkg && offered(it) } || Makers.all(l, pkg).isNotEmpty()

    /** Every widget on offer, by app, with Mira's own things and the shortcuts that apps can make. */
    fun available(): List<WidgetChoice> {
        val pm = l.packageManager; val name = names(l)
        val own = Makers.Own.entries.map { WidgetChoice(null, l.str(R.string.app_name), l.str(it.label), 1, 1, asked = it.ask(l), sign = it.sign) }
        return (own + WidgetChoice(null, l.str(R.string.app_name), l.str(R.string.search_bar), l.app.store.cols(l.app.prefs), 1) + offers(l, ::span) + Makers.all(l).map { WidgetChoice(null, name(it.activityInfo.packageName), it.loadLabel(pm).toString(), 1, 1, it.activityInfo) }).inOrder(l)
    }

    fun add(w: WidgetChoice) {
        if (w.asked != null) make(w.item())
        else if (w.info == null) { l.app.store.save(place(Item(type = ItemType.SEARCH_BAR), w.cols, w.rows)); l.rebuild() }
        else bind(place(Item(type = ItemType.WIDGET, provider = w.info.provider), w.cols, w.rows), w.info)
    }

    /** Has a shortcut made, usually by another app, in the place of [item], which goes if the user backs out. One that is not on a page yet gets a place then. */
    fun make(item: Item) {
        val placed = item.id != 0L
        fun back() { if (placed) { val f = l.app.store.parent(item); l.app.store.delete(item); f?.let(l.app.store::tidyFolder); if (!l.isDestroyed) l.rebuild() } }
        try {
            val q = Makers.of(l, item) ?: return
            l.startForResult(q) { code, answer ->
                if (code != Activity.RESULT_OK) back() else Makers.made(l.app, answer, q.component?.packageName == l.packageName) { made ->
                    if (made == null) return@made back()
                    item.target = made.target; item.title = made.title; item.icon = made.icon; item.customIcon = made.customIcon
                    l.app.store.save(if (placed) item else place(item.copy(container = Box.DESKTOP), 1, 1)); if (!l.isDestroyed) l.rebuild()
                }
            }
        } catch (_: ActivityNotFoundException) { back() } catch (_: SecurityException) { back() }
    }

    /** Connects a widget that was just dropped on a page. It is taken away again if the user backs out. */
    fun connect(item: Item) { manager.installedProviders.firstOrNull { it.provider == item.provider }?.let { fresh = item; bind(item, it) } }

    /** First free space on the current page, else on a new page. */
    private fun place(item: Item, w: Int, h: Int): Item {
        val p = l.app.prefs; val cols = l.app.store.cols(p); val rows = l.app.store.rows(p)
        item.w = minOf(w, cols).toFloat(); item.h = minOf(h, rows).toFloat()
        var page = l.workspace.page
        var at = Grid.nearest(l.app.store.inBox(Box.DESKTOP, page), item.w, item.h, cols, rows)
        if (at == null) { page = l.app.store.pages(p); if (!l.app.store.turned) p[P.pageCount] = page + 1; at = 0f to 0f; Toast.makeText(l, l.str(R.string.added_new_page), Toast.LENGTH_SHORT).show() }
        item.screen = page; item.x = at.first; item.y = at.second
        return item
    }

    private fun span(i: AppWidgetProviderInfo): Pair<Int, Int> {
        val c = l.workspace.getChildAt(0) as? CellLayout ?: return 2 to 2
        if (c.width == 0) return 2 to 2
        if (l.sideways && !l.app.store.turned) return span(l, i, l.app.prefs)
        return ceil(i.minWidth / c.cellW).toInt().coerceIn(1, c.cols) to ceil(i.minHeight / c.cellH).toInt().coerceIn(1, c.rows)
    }

    /** Tells the widget how large it is, so that it can choose a suitable layout. */
    private inner class HostView(c: Context, val dark: Boolean?) : WidgetView(c) {
        var onLong: (() -> Unit)? = null
        private val slop = ViewConfiguration.get(c).scaledTouchSlop
        private var x0 = 0f
        private var y0 = 0f
        /** What makes it go with the theme, if anything does. */
        var dress: Dress? = null; set(d) { if (field?.key == d?.key) return; field = d; stale = true; if (android.os.Build.VERSION.SDK_INT >= 31) d?.palette?.let(::setColorResources) }
        private var stale = true
        /** The app may have changed anything since. */
        private val before = android.view.ViewTreeObserver.OnPreDrawListener { if (stale) { dress?.over(this); stale = false }; true }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnPreDrawListener(before) }
        override fun onDetachedFromWindow() { viewTreeObserver.removeOnPreDrawListener(before); super.onDetachedFromWindow() }
        override fun onDescendantInvalidated(child: View, target: View) {
            // Glass is drawn again whenever it moves. The app has not changed anything then.
            if ((target as? android.widget.ImageView)?.drawable !is Dress.Piece) stale = true
            super.onDescendantInvalidated(child, target)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { stale = true; super.onLayout(changed, l, t, r, b) }
        private val timer = Runnable { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLong?.invoke() }

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = e.x; y0 = e.y
                    GestureLayer.of(this)?.let { it.onItem = true; if (scrolls(this)) { it.claimUp = true; it.claimDown = true } }
                    postDelayed(timer, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> if (hypot(e.x - x0, e.y - y0) > slop) removeCallbacks(timer)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(timer)
            }
            super.dispatchTouchEvent(e)
            return true
        }

        private fun scrolls(v: View): Boolean = v.canScrollVertically(1) || v.canScrollVertically(-1) || v is ViewGroup && (0 until v.childCount).any { scrolls(v.getChildAt(it)) }

        @Suppress("DEPRECATION")
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            val d = resources.displayMetrics.density
            if (w > 0 && h > 0) post { updateAppWidgetSize(Bundle(), (w / d).toInt(), (h / d).toInt(), (w / d).toInt(), (h / d).toInt()) }
        }
    }

    companion object {
        /** Some widgets are meant to be added only from within their app, and say so. */
        private fun offered(i: AppWidgetProviderInfo) = i.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
            (android.os.Build.VERSION.SDK_INT < 28 || i.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0)

        /** What apps are called. Each is asked for once. */
        private fun names(c: Context): (String) -> String {
            val pm = c.packageManager; val known = HashMap<String, String>()
            return { pkg -> known.getOrPut(pkg) { try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: android.content.pm.PackageManager.NameNotFoundException) { pkg } } }
        }
        private fun List<WidgetChoice>.inOrder(c: Context) = App.of(c).apps.byName.let { o -> sortedWith(compareBy(o, WidgetChoice::app).thenBy(o, WidgetChoice::label)) }

        /** The widgets of the apps on this phone, and nothing else. [size]: how many cells one takes. */
        fun offers(c: Context, size: (AppWidgetProviderInfo) -> Pair<Int, Int> = { span(c, it, App.of(c).prefs) }): List<WidgetChoice> {
            val name = names(c)
            return AppWidgetManager.getInstance(c).installedProviders.filter(::offered).map { i -> val (w, h) = size(i); WidgetChoice(i, name(i.provider.packageName), i.loadLabel(c.packageManager), w, h) }.inOrder(c)
        }

        /** A preview the app has drawn for this very phone, if any. */
        @androidx.annotation.RequiresApi(35)
        fun madePreview(c: Context, i: AppWidgetProviderInfo): android.widget.RemoteViews? =
            if (i.generatedPreviewCategories and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN == 0) null
            else AppWidgetManager.getInstance(c).getWidgetPreview(i.provider, i.profile, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)

        /** Gives back every widget number but [kept], so that apps no longer update widgets that nobody can see. */
        fun forget(c: Context, kept: Set<Int>) = AppWidgetHost(c.applicationContext, HOST_ID).run {
            val all: IntArray? = appWidgetIds // none at all on some phones without widgets
            all?.filter { it !in kept }?.forEach(::deleteAppWidgetId); Unit
        }
        const val HOST_ID = 0x0B7A
        /** Rough size in cells, for when no home page is on screen to measure. */
        fun span(c: Context, i: AppWidgetProviderInfo, p: Prefs): Pair<Int, Int> {
            val m = c.resources.displayMetrics
            // A phone is on its side for a while only, and what has room there may not have it upright.
            val s = App.of(c).store; val cols = s.cols(p); val rows = s.rows(p)
            val phone = !s.turned && c.resources.configuration.smallestScreenWidthDp < 600 && p[P.orientation] != "LANDSCAPE"
            val wide = if (phone) minOf(m.widthPixels, m.heightPixels) else m.widthPixels; val high = if (phone) maxOf(m.widthPixels, m.heightPixels) else m.heightPixels
            return ceil(i.minWidth * cols / wide.toFloat()).toInt().coerceIn(1, cols) to
                ceil(i.minHeight * rows / (high * .75f)).toInt().coerceIn(1, rows)
        }
        const val CONFIGURE = 41; const val SETTINGS = 42
    }
}

/** Frame with four handles around a widget. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ResizeFrame(private val l: LauncherActivity, private val item: Item, private val cell: CellLayout, private val view: View) : View(l) {
    private val accent = app.miralauncher.settings.Shades.accent(l, l.look.seen(Color.TRANSPARENT))
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat() }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val r = RectF(l.boundsInRoot(view))
    private var edge = -1

    override fun onDraw(c: Canvas) {
        c.drawRoundRect(r, dp(8).toFloat(), dp(8).toFloat(), line)
        for ((x, y) in handles()) c.drawCircle(x, y, dp(7).toFloat(), dot)
    }

    private fun handles() = listOf(r.left to r.centerY(), r.centerX() to r.top, r.right to r.centerY(), r.centerX() to r.bottom)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                edge = handles().indexOfFirst { (x, y) -> hypot(e.x - x, e.y - y) < dp(32) }
                if (edge < 0) { l.closeResize(); return true }
            }
            MotionEvent.ACTION_MOVE -> {
                val min = dp(24)
                when (edge) {
                    0 -> r.left = minOf(e.x, r.right - min); 1 -> r.top = minOf(e.y, r.bottom - min)
                    2 -> r.right = maxOf(e.x, r.left + min); 3 -> r.bottom = maxOf(e.y, r.top + min)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> snap()
        }
        return true
    }

    private fun snap() {
        val p = l.app.prefs
        val step = if (p[P.subgrid]) .5f else 1f
        val o = l.boundsInRoot(cell)
        fun g(v: Float) = (v / step).roundToInt() * step
        val a = g(cell.columnAt(r.left - o.left)); val b = g(cell.columnAt(r.right - o.left))
        val x = minOf(a, b).coerceAtLeast(0f); val y = g(cell.rowAt(r.top - o.top)).coerceAtLeast(0f)
        val w = (maxOf(a, b).coerceAtMost(cell.cols.toFloat()) - x).coerceAtLeast(step)
        val h = (g(cell.rowAt(r.bottom - o.top)).coerceAtMost(cell.rows.toFloat()) - y).coerceAtLeast(step)
        val others = if (p[P.overlapWidgets]) emptyList() else l.app.store.inBox(item.container, item.screen)
        if (Grid.isFree(others, x, y, w, h, cell.cols, cell.rows, item)) {
            item.x = x; item.y = y; item.w = w; item.h = h; l.app.store.save(item)
            (view.layoutParams as CellLayout.Params).let { it.x = x; it.y = y; it.w = w; it.h = h }
            cell.requestLayout()
        }
        post { r.set(l.boundsInRoot(view)); invalidate() }
        edge = -1
    }
}
