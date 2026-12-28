package app.miralauncher.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.Choice
import app.miralauncher.ui.ChoiceList
import app.miralauncher.ui.TextField
import app.miralauncher.ui.dp

object Pickers {
    fun swatch(c: Context, color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(c.dp(1), Color.GRAY); setSize(c.dp(28), c.dp(28)) }

    /** ARGB sliders plus a hex field. A color that need not be set, which is 0 then, starts as what it is by itself, [auto]. */
    fun color(c: Context, title: String, set: Int, auto: Int? = null, reset: (() -> Unit)? = null, done: (Int) -> Unit) {
        val start = if (set == 0 && auto != null) auto else set
        var color = start
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(24), c.dp(12), c.dp(24), 0) }
        val show = View(c); val hex = TextField(c).apply { setSingleLine() }
        var busy = false
        val bars = listOf(c.str(R.string.opacity) to 24, c.str(R.string.red) to 16, c.str(R.string.green) to 8, c.str(R.string.blue) to 0).map { (n, shift) ->
            box.addView(TextView(c).apply { text = n })
            shift to SeekBar(c).apply { max = 255; contentDescription = n }.also(box::addView)
        }
        fun sync(text: Boolean) {
            busy = true
            show.background = swatch(c, color); bars.forEach { (s, b) -> b.progress = color ushr s and 255 }
            if (text) hex.setText("#%08X".format(color))
            busy = false
        }
        for ((s, b) in bars) b.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(x: SeekBar, v: Int, user: Boolean) { if (user && !busy) {
                // Nobody chooses the red of something that cannot be seen.
                if (s != 24 && Color.alpha(color) == 0) color = color or (255 shl 24)
                color = color and (255 shl s).inv() or (v shl s); sync(true)
            } }
            override fun onStartTrackingTouch(x: SeekBar) = Unit
            override fun onStopTrackingTouch(x: SeekBar) = Unit
        })
        hex.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable) { if (!busy && Regex("#?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})").matches(s)) { color = Color.parseColor("#" + s.toString().removePrefix("#")); sync(false) } }
        })
        box.addView(hex); box.addView(show, 0, LinearLayout.LayoutParams(c.dp(48), c.dp(48)))
        sync(true)
        Question(c).setTitle(title).setView(box).setPositiveButton(android.R.string.ok) { _, _ -> if (color != start) done(color) }.setNegativeButton(android.R.string.cancel, null)
            .apply { if (auto != null) setNeutralButton(R.string.color_automatic) { _, _ -> reset?.invoke() ?: done(0) } }.show()
    }

    /** Checklist of every installed app; [done] receives the ticked keys. [original] lists apps by their own names. */
    fun apps(c: Context, title: String, on: Collection<String>, original: Boolean = false, done: (Set<String>) -> Unit) {
        val order = java.text.Collator.getInstance()
        fun name(e: app.miralauncher.apps.AppEntry) = if (original) e.original else e.label
        val all = App.of(c).apps.all.let { l -> if (original) l.sortedWith { a, b -> order.compare(a.original, b.original) } else l }
        val ctx = Question(c).context // The dialog's own colours, not those of the page.
        val of = all.associateBy { e -> Choice(if (e.profile > 0) c.str(R.string.work_suffix, name(e)) else name(e), words = listOf(e.label, e.original), picture = { App.of(c).icons.of(e) }) }
        val ticked = of.filterValues { it.key in on }.keys.toMutableSet()
        Question(c).setTitle(title).setView(ChoiceList(ctx, of.keys.toList(), c.str(R.string.search_apps), ticked))
            .setPositiveButton(android.R.string.ok) { _, _ -> done(ticked.map { of.getValue(it).key }.toSet()) }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
