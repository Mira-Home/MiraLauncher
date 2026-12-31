package app.miralauncher.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import app.miralauncher.R
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.service.BadgeService
import app.miralauncher.str
import kotlin.math.abs

/** The page before the first home page. */
interface FeedPage : PagedView.Edge {
    /** 0 while away, 1 when it fills the screen. */
    val progress: Float
    fun attach() = Unit
    fun retry() = Unit
    fun onStart() = Unit
    fun onResume() = Unit
    fun onPause() = Unit
    fun onStop() = Unit
    fun destroy()
    fun open()
    /** Returns false if it was not showing. */
    fun close(): Boolean
    /** The same for all of it, if there is another page behind this one. */
    fun shut(): Boolean = close()
}

/** Mira's own such page: the time, cards, notifications and the apps used most, or those of them that the user wants. All of it comes from the phone itself. */
@SuppressLint("ViewConstructor")
class OwnFeed(private val l: LauncherActivity, /** The feed of another app, one more swipe away. */ next: String, private val onProgress: (Float) -> Unit) : FrameLayout(l), FeedPage {
    private val over = l.app.prefs[P.feedOver]
    private var further = 0f
    private val next = if (next.isEmpty()) null else Feed(l, next) { x -> further = x; place() }
    override var progress = 0f; private set
    override val ready = true
    private var anim: ValueAnimator? = null
    private var from = 0f
    private val slop = ViewConfiguration.get(l).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var drags = false
    private var pulls = false
    /** Whether it has been open all the way since it came. */
    private var there = false
    private var speed: VelocityTracker? = null
    private val dir get() = if (rtl) -1 else 1

    init { visibility = GONE; isClickable = true; l.root.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }

    private fun build() {
        removeAllViews()
        val bg = l.look.seen(l.look.feed); val fg = Look.textOn(bg); val p = l.app.prefs
        setBackgroundColor(if (over) bg else l.look.feed)
        ViewCompat.getRootWindowInsets(l.root)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())?.let { setPadding(it.left, it.top, it.right, it.bottom) }
        val column = LinearLayout(l).apply { orientation = LinearLayout.VERTICAL }; val parts = p[P.feedParts]
        fun clock(pattern12: String, pattern24: String, size: Float, top: Int) = column.addView(TextClock(l).apply {
            format12Hour = pattern12; format24Hour = pattern24; setTextColor(fg); setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setPadding(dp(24), dp(top), dp(24), 0)
        })
        val date = DateFormat.getBestDateTimePattern(resources.configuration.locales[0], "EEEEMMMMd")
        if ("CLOCK" in parts) { clock("h:mm", "H:mm", 52f, 24); clock(date, date, 18f, 0) }
        if ("SEARCH" in parts) column.addView(SearchBar(l), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)).apply { setMargins(dp(16), dp(16), dp(16), 0) })
        val cards = if ("CARDS" in parts) CardsView(l, bg) else null
        if (cards != null) column.addView(cards, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        fun heading(s: String) = TextView(l).apply { text = s; textSize = 13f; setTextColor(fg); alpha = .7f; setPadding(dp(24), dp(16), dp(24), dp(4)) }.also(column::addView)
        val cols = p.drawerColumns(l); val apps = if ("APPS" in parts) l.app.apps.frequent(cols * p[P.feedAppRows]) else emptyList()
        fun icons(name: Int, all: List<Item>) {
            if (all.isEmpty()) return
            heading(str(name)); val style = CellStyle(l, p, P.drawerCell, bg)
            for (line in all.chunked(cols)) column.addView(LinearLayout(l).apply {
                weightSum = cols.toFloat(); setPadding(dp(8), 0, dp(8), 0)
                for (i in line) addView(l.iconFor(i, style), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            })
        }
        icons(R.string.frequent_apps, apps.map { Item(target = it.target, title = it.label, container = 0, profile = it.profile) })
        val shortcuts = if ("SHORTCUTS" in parts) l.app.apps.frequentShortcuts(cols * p[P.feedShortcutRows]) else emptyList()
        icons(R.string.shortcuts_row, shortcuts.map { Item(target = it, title = it.label, container = 0, profile = it.profile) })
        val notices = if ("NOTICES" in parts) BadgeService.notices.entries.flatMap { (k, v) -> v.map { k to it } } else emptyList()
        if (notices.isNotEmpty()) {
            heading(str(R.string.notifications))
            for ((app, n) in notices.take(12)) column.addView(TextView(l).apply {
                text = n.text; textSize = 15f; setTextColor(fg); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(52); setPadding(dp(24), dp(6), dp(24), dp(6)); compoundDrawablePadding = dp(14)
                l.app.apps.all.firstOrNull { "${it.component.packageName}#${it.profile}" == app }?.let { e -> setCompoundDrawablesRelative(l.app.icons.image(l.app.icons.of(e)).apply { setBounds(0, 0, dp(30), dp(30)) }, null, null, null) }
                background = Look.pressable(android.graphics.Color.TRANSPARENT, 0f); setOnClickListener { l.actions.openNotice(n) }
            })
        }
        if ("APPS" in parts && apps.isEmpty() && shortcuts.isEmpty() && notices.isEmpty()) heading(str(R.string.nothing_opened))
        // An empty page would look broken. Instead, it leads to where it can be filled.
        if (column.childCount == (if (cards == null) 0 else 1)) heading(str(R.string.feed_shows)).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48); background = Look.pressable(android.graphics.Color.TRANSPARENT, 0f); setOnClickListener { l.openSettings("home_feed") }
            // Cards come and go, such as when music starts.
            if (cards != null) {
                fun fit() { isVisible = cards.childCount == 0 }
                fit(); cards.setOnHierarchyChangeListener(object : OnHierarchyChangeListener { override fun onChildViewAdded(a: View?, b: View?) = fit(); override fun onChildViewRemoved(a: View?, b: View?) = fit() })
            }
        }
        addView(ScrollView(l).apply { addView(column) })
    }

    private fun show(to: Float) {
        progress = to.coerceIn(0f, 1f)
        if (progress > 0 && visibility != VISIBLE) { build(); visibility = VISIBLE } else if (progress == 0f && visibility != GONE) { visibility = GONE; removeAllViews() }
        if (progress == 0f) there = false
        place(); onProgress(progress)
    }
    private fun place() { translationX = (progress - 1 + if (over) 0f else further) * l.root.width * dir }
    private fun arrived() { if (progress == 1f && !there) { there = true; if (l.app.prefs[P.feedKeyboard]) l.openSearch() } }

    private fun settle(to: Float) {
        anim?.cancel()
        val ms = l.look.ms(260)
        if (ms == 0L) { show(to); l.applyBars(); arrived(); return }
        anim = ValueAnimator.ofFloat(progress, to).apply {
            duration = ms; interpolator = android.view.animation.DecelerateInterpolator(1.6f); addUpdateListener { show(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { l.applyBars(); arrived() } }); start()
        }
    }

    override fun start() { anim?.cancel(); from = progress }
    override fun scroll(progress: Float) = show(progress)
    override fun end() = settle(if (progress > .25f) 1f else 0f)
    override fun open() = settle(1f)
    override fun close(): Boolean { if (next?.close() == true) return true; if (progress <= 0f) return false; settle(0f); return true }
    override fun shut(): Boolean { val any = next?.close() == true; if (progress > 0f) settle(0f) else return any; return true }
    override fun attach() { next?.attach() }
    override fun retry() { next?.retry() }
    override fun onStart() { next?.onStart() }
    override fun onResume() { next?.onResume() }
    override fun onPause() { next?.onPause() }
    override fun onStop() { next?.onStop(); if (progress > 0) { anim?.cancel(); show(0f) } }
    override fun destroy() { next?.destroy(); anim?.cancel(); show(0f); (parent as? ViewGroup)?.removeView(this) }

    /** A swipe back the way it came pushes it away again. */
    private fun track(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; drags = false; pulls = false; speed?.recycle(); speed = VelocityTracker.obtain() }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.rawX - downX) * dir
                if (!drags && !pulls && dx > slop && dx > abs(e.rawY - downY) && progress == 1f && next?.ready == true) { pulls = true; parent?.requestDisallowInterceptTouchEvent(true); next.start() }
                if (pulls) next?.scroll((dx / width).coerceIn(0f, 1f))
                if (!drags && !pulls && dx < -slop && abs(dx) > abs(e.rawY - downY)) { drags = true; anim?.cancel(); parent?.requestDisallowInterceptTouchEvent(true) }
                if (drags) show(1 + dx / width)
            }
        }
        MotionEvent.obtain(e).let { m -> m.setLocation(e.rawX, e.rawY); speed?.addMovement(m); m.recycle() }
        return drags || pulls
    }
    override fun onInterceptTouchEvent(e: MotionEvent) = track(e)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        track(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            val v = (speed?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f) * dir
            if (drags) settle(if (v < -dp(300) || v < dp(300) && progress < .6f) 0f else 1f)
            if (pulls) next?.end()
            drags = false; pulls = false; speed?.recycle(); speed = null
        }
        return true
    }

    companion object { const val ID = "MIRA" }
}
