package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.widget.doAfterTextChanged
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.settings.Beat
import app.miralauncher.settings.colorOf
import app.miralauncher.str
import java.util.concurrent.Executors

/** Something to choose. It is found by its [name] and by [words]. [deep] ones are too many to list and turn up only in a search. */
class Choice(
    val name: String, val section: String = "", /** A drawing in one colour. */ val sign: Int = 0, val about: String? = null, val words: List<String> = emptyList(),
    val chosen: Boolean = false, val opens: Boolean = false, val deep: Boolean = false, /** Tells what the picture shows now, for one that moves. */ val alive: (() -> Any)? = null, /** Read away from the main thread. */ val picture: (() -> Bitmap?)? = null, val act: () -> Unit = {},
) { internal var seen: Bitmap? = null; internal var shown: Any? = null }

/** The field above a list that can be searched. */
fun searchField(c: Context, hint: String, changed: (String) -> Unit) = EditText(c).apply {
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    id = R.id.choice_search; this.hint = hint; textSize = 16f; isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    imeOptions = EditorInfo.IME_ACTION_SEARCH or searchKeyboard(App.of(c).prefs)
    val ink = currentTextColor; val faint = ColorUtils.setAlphaComponent(ink, 0x99); setHintTextColor(faint)
    background = Look.rounded(ColorUtils.setAlphaComponent(ink, 0x12), c.dp(24).toFloat()); setPaddingRelative(c.dp(16), 0, c.dp(16), 0); compoundDrawablePadding = c.dp(12); minHeight = c.dp(48)
    setCompoundDrawablesRelative(c.getDrawable(R.drawable.ic_search)!!.mutate().apply { setTint(faint); setBounds(0, 0, c.dp(20), c.dp(20)) }, null, null, null)
    doAfterTextChanged { changed(it.toString()) }
}

/** A list that fades at its very ends, where there is more. Android fades where the padding ends, although the lines go on over that. */
open class FadingList(c: Context) : ListView(c) {
    override fun isPaddingOffsetRequired() = true
    override fun getTopPaddingOffset() = -paddingTop
    override fun getBottomPaddingOffset() = paddingBottom
}

/** Things to choose from under their headings, with a search once there are [enough]. Given [ticked], any number of them can be chosen. */
@SuppressLint("ViewConstructor")
class ChoiceList(c: Context, private var all: List<Choice>, hint: String, private val ticked: MutableSet<Choice>? = null, enough: Int = 8) : LinearLayout(c) {
    private var query = ""
    /** Headings are plain text. */
    private var rows: List<Any> = emptyList()
    private val ink: Int
    private val faint: Int
    private val accent: Int
    private val nothing: TextView
    private val lines = Lines()
    val list: ListView = FadingList(c)
    private val field = if (all.size >= enough) searchField(c, hint) { query = it.trim(); fill(); list.setSelection(0) } else null

    init {
        orientation = VERTICAL
        ink = c.colorOf(android.R.attr.textColorPrimary); faint = ColorUtils.setAlphaComponent(ink, 0x99); accent = c.colorOf(android.R.attr.colorAccent)
        // Otherwise the keyboard would be there from the start.
        isFocusableInTouchMode = true
        field?.let { addView(it, LayoutParams(-1, c.dp(48)).apply { setMargins(c.dp(16), c.dp(12), c.dp(16), c.dp(4)) }) }
        nothing = TextView(c).apply { text = c.str(R.string.nothing_found); textSize = 16f; setTextColor(faint); gravity = Gravity.CENTER; setPadding(0, c.dp(40), 0, c.dp(40)); visibility = GONE }
        addView(nothing, LayoutParams(-1, -2))
        list.apply { divider = null; clipToPadding = false; setPadding(0, c.dp(4), 0, c.dp(12)); adapter = lines; selector = android.graphics.drawable.ColorDrawable(0) }
        addView(list, LayoutParams(-1, 0, 1f)); fill()
        list.setOnItemClickListener { _, _, i, _ ->
            val x = rows[i] as? Choice ?: return@setOnItemClickListener
            if (ticked != null) { if (!ticked.remove(x)) ticked += x; lines.notifyDataSetChanged() } else x.act()
        }
    }

    private val beat = Beat { (0 until list.childCount).map(list::getChildAt).forEach { (it as? Line)?.move() } }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); beat.go(v == VISIBLE) }

    /** More that took a while to find. */
    fun more(found: List<Choice>) { all = all + found; if (query.isNotEmpty() || found.any { !it.deep }) fill() }
    /** Ends a search. False if there was none. */
    fun clear(): Boolean = query.isNotEmpty().also { if (it) field?.setText("") }

    private fun fill() {
        val found = if (query.isEmpty()) all.filterNot { it.deep } else all.map { x -> x to (x.words + x.name).maxOf { Match.score(it, query) } }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
        // The headings stay in their order, so that a search sorts only what is below each.
        rows = if (query.isEmpty()) found.groupBy { it.section }.flatMap { (s, l) -> (if (s.isEmpty()) emptyList() else listOf<Any>(s)) + l } else found
        nothing.visibility = if (rows.isEmpty()) VISIBLE else GONE; list.visibility = if (rows.isEmpty()) GONE else VISIBLE
        lines.notifyDataSetChanged()
    }

    /** In a dialog as high as it needs to be, and it stays that high while a search shortens the list. */
    override fun onMeasure(w: Int, h: Int) {
        if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) return super.onMeasure(w, h)
        val shown = all.count { !it.deep } * context.dp(56) + context.dp(if (field == null) 20 else 84)
        val room = if (MeasureSpec.getMode(h) == MeasureSpec.AT_MOST) MeasureSpec.getSize(h) else resources.displayMetrics.heightPixels * 2 / 3
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(minOf(shown, room), MeasureSpec.EXACTLY))
    }

    private inner class Lines : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int): Any = rows[i].let { (it as? Choice)?.name ?: it }
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (rows[i] is Choice) 0 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = rows[i] is Choice
        override fun getView(i: Int, old: View?, parent: ViewGroup): View = when (val x = rows[i]) {
            is Choice -> (old as? Line ?: Line()).apply { show(x) }
            else -> (old as? TextView ?: TextView(context).apply {
                textSize = 14f; setTextColor(accent); typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); setPaddingRelative(context.dp(20), context.dp(18), context.dp(20), context.dp(6)); ViewCompat.setAccessibilityHeading(this, true)
            }).apply { text = x as String }
        }
    }

    private inner class Line : LinearLayout(context) {
        private val sign = ImageView(context)
        private val name = TextView(context).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; textSize = 16f; setTextColor(ink); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        private val about = TextView(context).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; textSize = 13f; setTextColor(faint); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private val end = ImageView(context)
        private val box = CheckBox(context).apply { isClickable = false; isFocusable = false; background = null; setButtonDrawable(R.drawable.ic_check) }
        private var of: Choice? = null

        init {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = context.dp(56); setPaddingRelative(context.dp(20), context.dp(6), context.dp(20), context.dp(6))
            background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 40)), null, Look.rounded(-1, 0f))
            addView(sign, LayoutParams(context.dp(40), context.dp(40)).apply { marginEnd = context.dp(16) })
            addView(LinearLayout(context).apply { orientation = VERTICAL; addView(name); addView(about) }, LayoutParams(0, -2, 1f))
            addView(end, LayoutParams(context.dp(22), context.dp(22)).apply { marginStart = context.dp(12) }); addView(box)
        }

        fun show(x: Choice) {
            of = x; name.text = Match.bold(x.name, query); about.text = x.about; about.visibility = if (x.about == null) GONE else VISIBLE
            sign.visibility = if (x.sign == 0 && x.picture == null) GONE else VISIBLE; sign.setImageDrawable(null)
            if (x.sign != 0) {
                sign.setImageResource(x.sign); sign.imageTintList = ColorStateList.valueOf(if (x.chosen) accent else ink and 0xB3FFFFFF.toInt()); sign.background = Look.rounded(ColorUtils.setAlphaComponent(if (x.chosen) accent else ink, 0x18), context.dp(20).toFloat())
                val p = context.dp(9); sign.setPadding(p, p, p, p)
            } else { sign.background = null; sign.imageTintList = null; sign.setPadding(0, 0, 0, 0); x.picture?.let { read(x, it) } }
            name.setTextColor(if (x.chosen) accent else ink)
            end.visibility = if (ticked == null && (x.chosen || x.opens)) VISIBLE else GONE
            end.setImageResource(if (x.chosen) R.drawable.ic_check_on else R.drawable.ic_chevron); end.imageTintList = if (x.chosen) null else ColorStateList.valueOf(faint)
            box.visibility = if (ticked == null) GONE else VISIBLE; box.isChecked = ticked?.contains(x) == true
            isSelected = x.chosen // read out
        }

        fun move() { val x = of ?: return; val now = x.alive?.invoke() ?: return; if (now != x.shown) { x.seen = null; x.picture?.let { read(x, it) } } }

        private fun read(x: Choice, load: () -> Bitmap?) {
            x.seen?.let { return sign.setImageBitmap(it) }
            x.shown = x.alive?.invoke()
            loader.execute { val b = try { load() } catch (_: RuntimeException) { null }; main.post { x.seen = b; if (of === x) sign.setImageBitmap(b) } }
        }
    }

    private companion object { val loader = Executors.newSingleThreadExecutor(); val main = Handler(Looper.getMainLooper()) }
}
