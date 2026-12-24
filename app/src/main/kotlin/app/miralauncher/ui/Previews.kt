package app.miralauncher.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.createBitmap
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.model.Box
import app.miralauncher.model.P
import app.miralauncher.str

/** Overview of all home pages: jump, reorder, add, remove, and choose the default. */
@SuppressLint("ViewConstructor")
class Previews(private val l: LauncherActivity) : ScrollView(l) {
    private val grid = GridLayout(l)
    private val prefs = l.app.prefs

    init { setBackgroundColor(0xB3000000.toInt()); isFillViewport = true; addView(grid); setOnClickListener { l.closePreviews() }; grid.setOnClickListener { l.closePreviews() } }

    fun fill() {
        grid.removeAllViews()
        val n = l.workspace.childCount
        val cols = if (n > 6) 3 else 2
        grid.columnCount = cols
        val w = (l.root.width - l.insets.left - l.insets.right - dp(16)) / cols - dp(12)
        val h = (w * l.workspace.height.toFloat() / maxOf(1, l.workspace.width)).toInt()
        grid.setPadding(dp(8), dp(16), dp(8), dp(16))
        for (i in 0..n) grid.addView(if (i < n) page(i, w, h, n) else add(w, h), GridLayout.LayoutParams().apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
    }

    private fun page(i: Int, w: Int, h: Int, n: Int) = LinearLayout(l).apply {
        orientation = LinearLayout.VERTICAL
        addView(object : View(l) {
            val shot = l.workspace.getChildAt(i).let { v -> createBitmap(w, h).also { b -> if (v.width > 0) Canvas(b).run { scale(w / v.width.toFloat(), h / v.height.toFloat()); v.draw(this) } } }
            override fun onDraw(c: Canvas) = c.drawBitmap(shot, 0f, 0f, null)
        }.apply {
            contentDescription = str(R.string.page_n, i + 1)
            background = Look.rounded(0x33FFFFFF, dp(10).toFloat()); setOnClickListener { l.closePreviews(); l.workspace.goTo(i) }
        }, LinearLayout.LayoutParams(w, h))
        addView(LinearLayout(l).apply {
            fun b(s: String, what: String, on: Boolean, f: () -> Unit) = addView(TextView(l).apply {
                text = s; contentDescription = what; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); alpha = if (on) 1f else .3f
                isEnabled = on; background = Look.pressable(Color.TRANSPARENT, 0f); setOnClickListener { f() }
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            b(if (rtl) "▶" else "◀", str(R.string.move_page_left), i > 0) { move(i, i - 1) }
            b(if (prefs[P.defaultPage] == i) "★" else "☆", str(R.string.make_default_page), true) { prefs[P.defaultPage] = i; fill() }
            b("✕", str(R.string.remove_page), n > 1) { remove(i) }
            b(if (rtl) "◀" else "▶", str(R.string.move_page_right), i < n - 1) { move(i, i + 1) }
        }, LinearLayout.LayoutParams(w, dp(44)))
    }

    private fun add(w: Int, h: Int) = TextView(l).apply {
        text = "+"; contentDescription = str(R.string.add_page); textSize = 40f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); background = Look.pressable(0x33FFFFFF, dp(10).toFloat())
        width = w; height = h
        setOnClickListener { prefs[P.pageCount] = l.app.store.pages(prefs) + 1; reload() }
    }

    private fun reload() { l.rebuild(); grid.post { fill() } }

    private fun move(a: Int, b: Int) {
        val pa = l.app.store.inBox(Box.DESKTOP, a); val pb = l.app.store.inBox(Box.DESKTOP, b)
        val s = l.app.store; s.inBox(Box.DESKTOP).forEach { i -> i.side?.let { o -> i.side = if (o.screen == a) o.on(b) else if (o.screen == b) o.on(a) else o; s.save(i) } }
        pa.forEach { it.screen = b; l.app.store.save(it) }; pb.forEach { it.screen = a; l.app.store.save(it) }
        when (prefs[P.defaultPage]) { a -> prefs[P.defaultPage] = b; b -> prefs[P.defaultPage] = a }
        reload()
    }

    private fun remove(i: Int) {
        val items = l.app.store.inBox(Box.DESKTOP, i)
        fun go() {
            items.forEach(l::removeItem)
            val rest = l.app.store.inBox(Box.DESKTOP)
            if (rest.none { it.side?.screen == i }) rest.forEach { x -> x.side?.let { o -> if (o.screen > i) { x.side = o.on(o.screen - 1); l.app.store.save(x) } } }
            l.app.store.inBox(Box.DESKTOP).filter { it.screen > i }.forEach { it.screen--; l.app.store.save(it) }
            prefs[P.pageCount] = maxOf(1, prefs[P.pageCount] - 1)
            if (prefs[P.defaultPage] > i || prefs[P.defaultPage] >= prefs[P.pageCount]) prefs[P.defaultPage] = maxOf(0, prefs[P.defaultPage] - 1)
            reload()
        }
        if (items.isEmpty()) go() else Card(l).setMessage(l.count(R.plurals.remove_page_question, items.size))
            .setPositiveButton(str(R.string.remove)) { _, _ -> go() }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
