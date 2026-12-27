package app.miralauncher.ui

import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.view.setPadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.str
import java.util.concurrent.Executors

/**
 * Widgets, one row per app. An app opens to show what it has, with a picture of each. The home screen and the cards both choose from it.
 * [now] is the one in use, which is seen without scrolling for it, and [opened] the app that is open from the start. [none] is for having none.
 */
@SuppressLint("ViewConstructor", "NotifyDataSetChanged")
class WidgetList(
    private val c: Context, bg: Int, all: List<WidgetChoice>, private val now: ComponentName? = null, opened: String? = now?.packageName,
    private val none: (() -> Unit)? = null, private val held: ((WidgetChoice, View) -> Unit)? = null, private val chosen: (WidgetChoice) -> Unit,
) : RecyclerView(c) {
    private val app = App.of(c)
    private val fg = Look.textOn(bg); private val tone = Look.tone(bg)
    private class Source(val pkg: String, val name: String, val widgets: List<WidgetChoice>)
    private val apps = all.groupBy { it.pkg ?: c.packageName }.map { (p, w) -> Source(p, w.first().app, w) }.sortedBy { it.pkg != opened }
    private var open: Source? = apps.firstOrNull { it.pkg == opened }
    private val nothing = Source("", c.str(R.string.none), emptyList())
    /** An app's row, or a widget of the app that is open. */
    private var rows: List<Any> = unfolded()
    private var query = ""

    /** Shows what has [q] in the app's or the widget's name, already opened. An empty text brings back the whole list. */
    fun filter(q: String) {
        query = q.trim(); open = null; arrange(); scrollToPosition(0)
    }

    private fun unfolded() = (if (none == null) emptyList() else listOf<Any>(nothing)) + apps.flatMap { a -> if (a === open) listOf<Any>(a) + a.widgets else listOf(a) }
    private fun arrange() {
        rows = if (query.isEmpty()) unfolded()
            else apps.flatMap { a -> (if (a.name.contains(query, true)) a.widgets else a.widgets.filter { it.label.contains(query, true) }).let { if (it.isEmpty()) emptyList() else listOf<Any>(a) + it } }
        adapter!!.notifyDataSetChanged()
    }

    private class Head(val box: LinearLayout, val icon: ImageView, val name: TextView, val count: TextView, val arrow: TextView) : ViewHolder(box)
    private class Card(val box: LinearLayout, val preview: FrameLayout, val name: TextView, val size: TextView) : ViewHolder(box)

    init {
        setPadding(dp(12), dp(4), dp(12), dp(24)); clipToPadding = false; itemAnimator = null
        layoutManager = LinearLayoutManager(c)
        adapter = object : Adapter<ViewHolder>() {
            override fun getItemCount() = rows.size
            override fun getItemViewType(i: Int) = if (rows[i] is Source) 0 else 1
            override fun onCreateViewHolder(p: ViewGroup, t: Int) = if (t == 0) head() else card()
            override fun onBindViewHolder(h: ViewHolder, i: Int) { if (h is Head) bind(h, rows[i] as Source) else bind(h as Card, rows[i] as WidgetChoice) }
        }
    }

    private fun text(size: Float, faint: Boolean = false) = TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; textSize = size; setTextColor(fg); alpha = if (faint) .7f else 1f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private fun row(vertical: Boolean) = LinearLayout(c).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(4) }
    }

    private fun head(): Head {
        val icon = ImageView(c); val name = text(16f); val count = text(13f, true); val arrow = text(18f, true)
        val box = row(false).apply {
            gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(dp(12), dp(10), dp(16), dp(10)); background = Look.pressable(tone and 0x12FFFFFF, dp(14).toFloat())
            addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(count) }, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14); marginEnd = dp(8) })
            addView(arrow)
        }
        return Head(box, icon, name, count, arrow)
    }

    private fun bind(h: Head, s: Source) {
        // Rows are used again, so that each has to say all of this.
        val off = s === nothing; for (v in listOf(h.count, h.arrow)) v.visibility = if (off) GONE else VISIBLE
        h.icon.background = if (off) Look.rounded(fg and 0x1FFFFFFF, dp(20).toFloat()) else null; h.icon.setPadding(if (off) dp(9) else 0); h.icon.imageTintList = if (off) ColorStateList.valueOf(fg) else null
        if (off) { h.name.text = s.name; h.box.contentDescription = s.name; h.box.isSelected = false; h.icon.setImageResource(R.drawable.ic_none); return h.box.setOnClickListener { none?.invoke() } }
        val shown = s === open || query.isNotEmpty()
        h.name.text = s.name; h.count.text = s.widgets.count { it.asked != null }.let { n -> listOf(R.plurals.n_widgets to s.widgets.size - n, R.plurals.n_shortcuts to n) }.filter { it.second > 0 }.joinToString(" · ") { (words, n) -> c.count(words, n) }; h.arrow.text = if (shown) "▴" else "▾"
        h.box.contentDescription = "${s.name}, ${h.count.text}"; h.box.isSelected = shown
        h.icon.setImageBitmap(ofApp(s.pkg))
        h.box.setOnClickListener {
            if (query.isNotEmpty()) return@setOnClickListener
            open = if (shown) null else s
            arrange()
            if (open != null) (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(rows.indexOf(s), 0)
        }
    }

    private fun card(): Card {
        val preview = object : FrameLayout(c) { override fun onInterceptTouchEvent(e: MotionEvent) = true } // a preview is only to look at
        val name = text(14f).apply { textAlignment = TEXT_ALIGNMENT_CENTER; setPadding(0, dp(8), 0, 0) }; val size = text(12f, true).apply { textAlignment = TEXT_ALIGNMENT_CENTER }
        val box = row(true).apply {
            gravity = Gravity.CENTER; setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(preview, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)); addView(name); addView(size)
        }
        return Card(box, preview, name, size)
    }

    private fun ofApp(pkg: String) = app.apps.all.firstOrNull { it.component.packageName == pkg }?.let(app.icons::of)
        ?: app.icons.of(try { c.packageManager.getApplicationIcon(pkg) } catch (_: android.content.pm.PackageManager.NameNotFoundException) { null })

    private fun bind(h: Card, w: WidgetChoice) {
        h.name.text = w.label; h.size.text = if (w.asked != null) c.str(R.string.shortcut) else c.str(R.string.widget_cells, w.cols, w.rows)
        h.box.contentDescription = "${w.label}, ${h.size.text}"
        val used = now != null && w.info?.provider == now; h.box.isSelected = used; h.box.background = Look.pressable(fg and if (used) 0x2EFFFFFF else 0x0AFFFFFF, dp(14).toFloat())
        h.box.setOnClickListener { chosen(w) }
        if (held != null) h.box.setOnLongClickListener { held.invoke(w, h.box); true }
        h.preview.removeAllViews(); h.preview.tag = w
        if (w.maker != null) return loader.execute {
            val d = try { w.maker.loadIcon(c.packageManager) } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            main.post { if (h.preview.tag === w) h.preview.addView(ImageView(c).apply { setImageBitmap(app.icons.of(d)) }, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)) }
        }
        if (w.sign != 0) return h.preview.addView(ImageView(c).apply { setImageResource(w.sign); setColorFilter(fg); setPadding(dp(14), dp(14), dp(14), dp(14)); background = Look.rounded(fg and 0x1FFFFFFF, dp(28).toFloat()) }, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        if (w.info == null) return picture(h.preview, android.graphics.drawable.BitmapDrawable(resources, ofApp(c.packageName)))
        live(w.info)?.let { v ->
            val p = app.prefs; val m = resources.displayMetrics
            val cw = m.widthPixels / app.store.cols(p); val ch = m.heightPixels * 3 / 4 / app.store.rows(p)
            h.preview.addView(Scaled(c, v, w.cols * cw, w.rows * ch), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            return
        }
        // Pictures come from other apps and can be large, so they are read away from the main thread.
        loader.execute {
            val d: Drawable? = try { w.info.loadPreviewImage(c, 0) ?: w.info.loadIcon(c, 0) } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            main.post { if (h.preview.tag === w && d != null) picture(h.preview, d) }
        }
    }

    private fun picture(box: FrameLayout, d: Drawable) = box.addView(ImageView(c).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER; adjustViewBounds = true; maxHeight = dp(MAX_HEIGHT); setImageDrawable(d)
    }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

    /** The widget drawn with sample contents, if its app offers that (Android 12 and later). */
    @Suppress("TooGenericExceptionCaught") // the layout is another app's, and can fail in any way
    private fun live(info: AppWidgetProviderInfo): View? {
        if (Build.VERSION.SDK_INT < 31) return null
        return try {
            val made = if (Build.VERSION.SDK_INT >= 35) Widgets.madePreview(c, info) else null
            val views = made ?: if (info.previewLayout != 0) RemoteViews(info.provider.packageName, info.previewLayout) else return null
            views.apply(c.applicationContext, widgetFrame(c.applicationContext, info))
        } catch (_: Exception) { null }
    }

    /** Lays [child] out at the size it would have on the home screen, then shrinks it to fit. */
    private class Scaled(c: Context, private val child: View, private val w: Int, private val h: Int) : ViewGroup(c) {
        private var scale = 1f
        init { addView(child) }
        override fun onMeasure(ws: Int, hs: Int) {
            val room = MeasureSpec.getSize(ws)
            child.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
            scale = minOf(1f, room / w.toFloat(), dp(MAX_HEIGHT) / h.toFloat())
            setMeasuredDimension(room, (h * scale).toInt())
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            child.pivotX = 0f; child.pivotY = 0f; child.scaleX = scale; child.scaleY = scale
            val x = ((width - w * scale) / 2).toInt(); child.layout(x, 0, x + w, h)
        }
    }

    internal companion object {
        private const val MAX_HEIGHT = 170
        val loader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
    }
}

/** What the home screen offers: more than widgets, to tap or to drag into place. With [only] it is what one app has. */
fun homeWidgets(l: LauncherActivity, bg: Int, only: String? = null) = WidgetList(l, bg, l.widgets.available().filter { only == null || (it.pkg ?: l.packageName) == only }, opened = only,
    held = { w, v -> l.beginPress(w.item(), v, true) }) { w -> l.closeWidgets(); l.closeDrawer(); l.widgets.add(w) }

/** The list with a search above it, and with [words] a heading and what to do. */
@SuppressLint("ViewConstructor")
class WidgetPanel(c: Context, bg: Int, list: WidgetList, words: Boolean = true, search: Boolean = true) : LinearLayout(c) {
    private val fg = Look.textOn(bg); private val tone = Look.tone(bg)
    private val field = if (!search) null else android.widget.EditText(c).apply {
        id = R.id.choice_search; textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        hint = c.str(R.string.search_widgets); contentDescription = hint; setSingleLine(); textSize = 15f; setPadding(dp(18), 0, dp(18), 0)
        setTextColor(fg); setHintTextColor(fg and 0x99FFFFFF.toInt()); background = Look(context, app.miralauncher.App.of(context).prefs).patch(bg, tone and 0x14FFFFFF, dp(22).toFloat())
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or searchKeyboard(App.of(c).prefs)
        doAfterTextChanged { list.filter(it.toString()) }
    }
    init {
        orientation = VERTICAL; isClickable = true; setBackgroundColor(bg)
        // Otherwise the keyboard would be there from the start.
        isFocusableInTouchMode = true
        fun say(what: Int, size: Float) = TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = c.str(what); textSize = size; setTextColor(fg) }
        if (words) {
            addView(say(R.string.menu_widgets, 22f).apply { setPadding(dp(24), dp(16), dp(24), dp(2)) })
            addView(say(R.string.widgets_about, 13f).apply { alpha = .7f; setPadding(dp(24), 0, dp(24), dp(8)) })
        }
        field?.let { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)).apply { setMargins(dp(16), dp(if (words) 4 else 12), dp(16), dp(8)) }) }
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    /** Ends a search. False if there was none. */
    fun clear() = (!field?.text.isNullOrEmpty()).also { if (it) field?.setText("") }
}
