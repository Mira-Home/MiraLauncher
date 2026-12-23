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
class IconChoice(val name: String, val words: List<String> = emptyList(), /** Says so if it is an icon that shows the date or the time. */ val moving: (() -> Moving?)? = null, val load: () -> Bitmap?) {
    /** The letter it is listed under. Digits and signs share one place. */
    val section: String = Match.fold(name.trim()).take(1).uppercase().takeIf { it.isNotEmpty() && it[0].isLetter() } ?: OTHER
    companion object { const val OTHER = "#" }
}

/**
 * Icons by letter. The letter of what is on top stays there while its icons scroll by, and the bar at the side goes through the letters.
 * With [slow], icons are read away from the main thread.
 */
@SuppressLint("ViewConstructor", "NotifyDataSetChanged")
class IconGrid(context: Context, choices: List<IconChoice>, private val slow: Boolean, private val pick: (IconChoice) -> Unit) : FrameLayout(context) {
    private val all: List<IconChoice>
    /** A letter, or an [IconChoice]. */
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
        val a = context.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground))
        back = a.getColor(0, 0xFFFFFFFF.toInt()); a.recycle(); fore = Look.textOn(back)

        val columns = maxOf(3, (resources.configuration.screenWidthDp - 40) / 78)
        list.layoutManager = GridLayoutManager(context, columns).apply { spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(i: Int) = if (rows.getOrNull(i) is String) columns else 1 } }
        list.setPaddingRelative(dp(12), 0, side, dp(24)); list.clipToPadding = false; list.itemAnimator = null
        list.adapter = Icons()
        // An icon goes below the letter that stays on top. A letter takes its place.
        list.addItemDecoration(FastScroller(list, fore, 2, { i -> if (rows[i] is String) 0 else high }) { i -> section(i).orEmpty() })
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() { override fun onScrolled(r: RecyclerView, x: Int, y: Int) = follow() })
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        top = letter().apply { setBackgroundColor(back); isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; id = R.id.icon_letter }
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, high).apply { marginStart = dp(12); marginEnd = side })
        nothing = TextView(context).apply { text = str(R.string.no_icons_found); textSize = 16f; setTextColor(fore); alpha = .7f; visibility = GONE }
        addView(nothing, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(48) })
    }

    private fun byLetter(): List<Any> = all.groupBy { it.section }.flatMap { (s, icons) -> listOf<Any>(s) + icons }
    private fun section(i: Int) = when (val r = rows.getOrNull(i)) { is String -> r; is IconChoice -> r.section; else -> null }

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

    private fun letter() = TextView(context).apply {
        textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(fore); gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(dp(10), 0, 0, 0)
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private class Cell(val box: LinearLayout, val icon: ImageView, val name: TextView) : RecyclerView.ViewHolder(box)
    private class Letter(val text: TextView) : RecyclerView.ViewHolder(text)

    private inner class Icons : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun getItemViewType(i: Int) = if (rows[i] is String) 0 else 1
        override fun onCreateViewHolder(p: ViewGroup, type: Int): RecyclerView.ViewHolder {
            if (type == 0) return Letter(letter().apply { layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, high) })
            val icon = ImageView(context)
            val name = TextView(context).apply { textSize = 11f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setTextColor(fore); alpha = .75f }
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(8), dp(4), dp(8)); background = Look.pressable(0, dp(12).toFloat())
                layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(name, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            }
            return Cell(box, icon, name)
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val r = rows[i]
            if (h is Letter) { h.text.text = r as String; return }
            h as Cell; r as IconChoice
            h.name.text = r.name; h.box.contentDescription = r.name; h.box.setOnClickListener { pick(r) }
            h.icon.tag = r
            val known = seen[r] ?: if (slow) null else r.load()
            h.icon.setImageBitmap(known)
            if (known == null && slow) loader.execute {
                if (h.icon.tag !== r) return@execute // scrolled past already
                val b = r.load() ?: return@execute
                main.post { seen.put(r, b); if (h.icon.tag === r) h.icon.setImageBitmap(b) }
            }
        }
    }

    companion object {
        internal val loader = Executors.newSingleThreadExecutor()
        internal val main = Handler(Looper.getMainLooper())
    }
}
