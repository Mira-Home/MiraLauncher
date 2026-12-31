package app.miralauncher.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.Choice
import app.miralauncher.ui.ChoiceList
import app.miralauncher.ui.dp

object Pickers {
    fun swatch(c: Context, color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(c.dp(1), Color.GRAY); setSize(c.dp(28), c.dp(28)) }

    /** See [ColorPicker]. */
    fun color(c: Context, title: String, set: Int, auto: Int? = null, reset: (() -> Unit)? = null, done: (Int) -> Unit) { ColorPicker(c, title, set, auto, reset, done) }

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
