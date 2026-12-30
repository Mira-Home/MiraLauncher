package app.miralauncher.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.miralauncher.R
import app.miralauncher.settings.always
import app.miralauncher.str

/** Says at the bottom of the screen what has just been done, with a button that takes it back. */
fun undoBar(c: Context, words: String, back: () -> Unit): View = LinearLayout(c).apply {
    id = R.id.undo_bar; gravity = Gravity.CENTER_VERTICAL; setPaddingRelative(c.dp(20), 0, c.dp(8), 0); elevation = c.dp(6).toFloat(); isClickable = true; minimumHeight = c.dp(52)
    background = Look.rounded(0xFF323232.toInt(), c.dp(12).toFloat())
    addView(TextView(c).apply { text = words; always(Color.WHITE); textSize = if (words.length > 24) 14f else 15f; setPadding(0, c.dp(8), 0, c.dp(8)); textAlignment = View.TEXT_ALIGNMENT_VIEW_START }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    addView(TextView(c).apply {
        text = c.str(R.string.undo); always(0xFFFFCC80.toInt()); textSize = 15f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
        setPadding(c.dp(16), 0, c.dp(16), 0); background = Look.pressable(0xFF323232.toInt(), c.dp(8).toFloat()); setOnClickListener { back() }
    }, LinearLayout.LayoutParams(WRAP_CONTENT, c.dp(48)))
}

/** How long there is to think about it. */
const val UNDO_TIME = 6000L

/** The same on a screen of the settings. One at a time. */
class Undo(private val a: Activity) {
    private val root get() = a.findViewById<FrameLayout>(android.R.id.content)
    private var bar: View? = null
    private val end = Runnable { end() }

    fun offer(words: String, back: () -> Unit) {
        end(); bar = undoBar(a, words) { end(); back() }.also { root.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply { a.dp(16).let { m -> setMargins(m, 0, m, m) } }) }
        root.postDelayed(end, UNDO_TIME)
    }
    fun end() { root.removeCallbacks(end); bar?.let(root::removeView); bar = null }
}
