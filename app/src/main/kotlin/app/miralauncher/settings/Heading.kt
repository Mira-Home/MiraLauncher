package app.miralauncher.settings

import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import app.miralauncher.ui.dp

/** The title in the bar of [page]. A long one goes over two smaller lines rather than losing its end. */
internal class Heading(private val page: AppCompatActivity) {
    private var view: TextView? = null; private var usual = 0f
    private fun bar(v: View): Toolbar? = v as? Toolbar ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { bar(g.getChildAt(it)) } }
    private fun find() = view ?: bar(page.window.decorView)?.let { b -> (0 until b.childCount).firstNotNullOfOrNull { b.getChildAt(it) as? TextView } }?.also { view = it; usual = it.textSize }

    /** Another title may need less room than the one before it. */
    fun anew() { view?.takeIf { it.maxLines != 1 || it.textSize != usual }?.run { isSingleLine = true; setTextSize(TypedValue.COMPLEX_UNIT_PX, usual) } }

    /** False if it had to change, so that what was about to be drawn is measured again. */
    fun fits(): Boolean {
        val t = find() ?: return true; val l = t.layout ?: return true
        if (t.maxLines != 1 || (0 until l.lineCount).none { l.getEllipsisCount(it) > 0 }) return true
        val room = t.width - t.totalPaddingLeft - t.totalPaddingRight; if (room <= 0) return true
        fun wide(words: String, size: Float) = TextPaint(t.paint).apply { textSize = size }.measureText(words)
        // Above a second line, there is no room for two of these.
        if (page.supportActionBar?.subtitle != null) { val size = maxOf(usual * room / wide(t.text.toString(), usual) * .98f, usual * .6f); if (size >= t.textSize) return true
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size); return false }
        val size = minOf(usual * .8f, page.dp(19).toFloat())
        // One long word, as in German or Dutch, cannot go over two lines, so it gets smaller still.
        val longest = t.text.split(' ').maxOf { wide(it, size) }
        t.isSingleLine = false; t.maxLines = 2; t.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (longest > room) maxOf(size * room / longest * .98f, size * .6f) else size); return false
    }
}
