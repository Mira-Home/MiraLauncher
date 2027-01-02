package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.miralauncher.App
import app.miralauncher.icons.Moving
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.FastScroller
import app.miralauncher.ui.Look
import app.miralauncher.ui.Match
import app.miralauncher.ui.dp
import java.text.Collator
import java.util.concurrent.Executors

/** An icon to choose. It is found by its [name] and by [words]. */
class IconChoice(val name: String, val words: List<String> = emptyList(), /** Says so if it is an icon that shows the date or the time. */ val moving: (() -> Moving?)? = null, /** If that is known already, it moves while it is looked at. */ val alive: Moving? = null, val load: () -> Bitmap?) {
    /** What it showed when it was last drawn. */
    internal var shown: Any? = null
    /** The letter it is listed under. Digits and signs share one place. */
    val section: String = Match.fold(name.trim()).take(1).uppercase().takeIf { it.isNotEmpty() && it[0].isLetter() } ?: OTHER
    /** The same once more, for another place in the list. */
    fun again() = IconChoice(name, words, moving, alive, load)
    companion object { const val OTHER = "#" }
}

/** Calls [f] as each second begins, from [go] to [go]. */
class Beat(private val f: () -> Unit) : Runnable {
    fun go(on: Boolean) { IconGrid.main.removeCallbacks(this); if (on) IconGrid.main.postDelayed(this, next()) }
    private fun next() = 1000 - System.currentTimeMillis() % 1000
    override fun run() { f(); IconGrid.main.postDelayed(this, next()) }
}

/** Some icons of a pack that come before all others, under a heading of their own: those for one app, which are [large], or others that may suit it. */
class Made(val title: String, val icons: List<IconChoice>, val large: Boolean = true)

/**
 * Icons by letter. The letter of what is on top stays there while its icons scroll by, and the bar at the side goes through the letters.
 * With [slow], icons are read away from the main thread. Those [made] for the app that this is about come first.
 */
@SuppressLint("ViewConstructor", "NotifyDataSetChanged")
class IconGrid(context: Context, choices: List<IconChoice>, private val slow: Boolean, private val made: List<Made> = emptyList(), private val pick: (IconChoice) -> Unit) : FrameLayout(context) {
    private val all: List<IconChoice>
    /** An icon that is not under its letter, but under [title]. */
    private class Early(val title: String, val icon: IconChoice)
    /** A heading, large icons that were [Made], an [Early] one, or an [IconChoice]. */
    private var rows: List<Any>
    private val back: Int
    private val fore: Int
    private val high = dp(36)
    private val side = dp(28)
    private val list = RecyclerView(context)
    private val top: TextView
    private val nothing: TextView
    private val seen = LruCache<IconChoice, Bitmap>(150)

    init {
        val c = Collator.getInstance()
        all = choices.map { it to c.getCollationKey(it.name) }.sortedWith(
            compareBy<Pair<IconChoice, java.text.CollationKey>> { it.first.section != IconChoice.OTHER }.thenComparing({ it.first.section }, c).thenBy { it.second }).map { it.first }
        rows = byLetter()
        val a = context.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground)); val page = (context as? ShadedActivity)?.shades?.page
        back = page?.ground ?: a.getColor(0, 0xFFFFFFFF.toInt()); a.recycle(); fore = page?.text ?: Look.textOn(back)

        val columns = maxOf(3, (resources.configuration.screenWidthDp - 40) / 78)
        list.layoutManager = GridLayoutManager(context, columns).apply { spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(i: Int) = rows.getOrNull(i).let { if (it is IconChoice || it is Early) 1 else columns } } }
        list.setPaddingRelative(dp(12), 0, side, dp(24)); list.clipToPadding = false; list.itemAnimator = null
        list.adapter = Icons()
        // An icon goes below the letter that stays on top. A letter takes its place.
        list.addItemDecoration(FastScroller(list, page?.accent ?: context.colorOf(androidx.appcompat.R.attr.colorAccent), 2, { i -> if (rows[i] is String) 0 else high }, { if (rows.firstOrNull() is String) high else 0 }) { i -> section(i)?.takeIf { s -> made.none { it.title == s } }.orEmpty() })
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() { override fun onScrolled(r: RecyclerView, x: Int, y: Int) = follow() })
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        top = letter().apply { setBackgroundColor(back); setPaddingRelative(dp(12) + paddingStart, 0, side, 0); isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; id = R.id.icon_letter }
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, high))
        nothing = TextView(context).apply { text = str(R.string.no_icons_found); textSize = 16f; setTextColor(fore); alpha = .7f; visibility = GONE }
        addView(nothing, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(48) })
    }

    private fun byLetter(): List<Any> = made.flatMap { m -> listOf<Any>(m.title) + if (m.large) listOf(m) else m.icons.map { Early(m.title, it) } } + all.groupBy { it.section }.flatMap { (s, icons) -> listOf<Any>(s) + icons }
    private fun section(i: Int) = when (val r = rows.getOrNull(i)) { is String -> r; is Made -> r.title; is Early -> r.title; is IconChoice -> r.section; else -> null }

    /** Shows only what has [q] in its name, best match first. An empty text brings back the letters. */
    fun filter(q: String) {
        rows = if (q.isBlank()) byLetter() else all.map { c -> c to maxOf(Match.score(c.name, q), c.words.maxOfOrNull { Match.score(it, q) } ?: 0) }
            .filter { it.second >= 60 }.sortedByDescending { it.second }.map { it.first }
        list.adapter!!.notifyDataSetChanged(); list.scrollToPosition(0)
        nothing.visibility = if (rows.isEmpty()) VISIBLE else GONE
        follow()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); follow() }

    /** Shows the letter of the first row, which the next letter pushes away. */
    private fun follow() {
        val letters = rows.firstOrNull() is String
        top.visibility = if (letters) VISIBLE else INVISIBLE
        if (!letters) return
        val first = (list.layoutManager as GridLayoutManager).findFirstVisibleItemPosition()
        section(maxOf(first, 0))?.let { if (top.text != it) top.text = it }
        val next = (0 until list.childCount).map(list::getChildAt).filter { it is TextView && it.top in 1 until high }.minOfOrNull { it.top }
        top.translationY = if (next == null) 0f else (next - high).toFloat()
    }

    private val beat = Beat { list.icons().forEach { v -> val r = v.tag as IconChoice; if (r.alive != null && r.shown != moment(r)) read(v, r) } }
    private fun ViewGroup.icons(): List<ImageView> = (0 until childCount).map(::getChildAt).flatMap { if (it is ImageView && it.tag is IconChoice) listOf(it) else if (it is ViewGroup) it.icons() else emptyList() }
    private fun moment(r: IconChoice) = r.alive!!.moment(java.time.LocalDateTime.now(), App.of(context).icons.seconds(r.alive))
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); beat.go(v == VISIBLE && (all.any { it.alive != null } || made.any { m -> m.icons.any { it.alive != null } })) }

    private fun letter() = TextView(context).apply {
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(fore); gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(dp(10), 0, 0, 0)
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private class Cell(val box: LinearLayout, val icon: ImageView, val name: TextView) : RecyclerView.ViewHolder(box)
    private class Letter(val text: TextView) : RecyclerView.ViewHolder(text)
    private class First(val box: Lines) : RecyclerView.ViewHolder(box)

    private fun cell(size: Int): Cell {
        val icon = ImageView(context)
        val name = TextView(context).apply { textSize = if (size > SIZE) 12f else 11f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setTextColor(fore); alpha = .75f }
        return Cell(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(8), dp(4), dp(8)); background = Look.pressable(0, dp(12).toFloat())
            layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            addView(icon, LinearLayout.LayoutParams(dp(size), dp(size)))
            addView(name, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        }, icon, name)
    }
    private fun Cell.show(r: IconChoice) {
        name.text = r.name; box.contentDescription = r.name; box.setOnClickListener { pick(r) }; icon.tag = r
        val known = seen[r] ?: if (slow) null else r.load()
        icon.setImageBitmap(known); if (known == null && slow) read(icon, r)
    }
    private fun read(v: ImageView, r: IconChoice) {
        r.alive?.let { r.shown = moment(r) }
        loader.execute {
            if (v.tag !== r) return@execute // scrolled past already
            val b = r.load() ?: return@execute
            main.post { seen.put(r, b); if (v.tag === r) v.setImageBitmap(b) }
        }
    }

    private inner class Icons : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun getItemViewType(i: Int) = when (rows[i]) { is String -> 0; is Made -> 2; else -> 1 }
        override fun onCreateViewHolder(p: ViewGroup, type: Int): RecyclerView.ViewHolder {
            if (type == 0) return Letter(letter().apply { layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, high) })
            if (type == 2) return First(Lines(context).apply { layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); id = R.id.icons_made; setPadding(0, 0, 0, dp(8)) })
            return cell(SIZE)
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            when (val r = rows[i]) {
                is String -> (h as Letter).text.text = r
                is IconChoice -> (h as Cell).show(r)
                is Early -> (h as Cell).show(r.icon)
                is Made -> (h as First).box.run { removeAllViews(); for (x in r.icons) cell(LARGE).let { addView(it.box, LayoutParams(dp(LARGE + 24), LayoutParams.WRAP_CONTENT)); it.show(x) } }
            }
        }
    }

    companion object {
        private const val SIZE = 52; private const val LARGE = 72
        internal val loader = Executors.newSingleThreadExecutor()
        internal val main = Handler(Looper.getMainLooper())
    }
}
