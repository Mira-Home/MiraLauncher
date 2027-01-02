package app.miralauncher.settings

import android.content.Context
import android.net.Uri
import android.view.View
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.alive.Film
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.TextField
import app.miralauncher.ui.dp
import java.io.IOException
import java.time.LocalDate

/** Makes a theme of what the home screen looks like now. */
object SaveLook {
    /** Not one of the looks, but what the first is in the dark. */
    private const val DIM = -1

    /** [saved]: there is another theme now. [picture]: that theme, and which look of it, still needs a picture of the wallpaper, which only the user can choose. Asks what the look that the user has now is to be called, and whether it is a theme of its own or a variant of one that they have. */
    fun ask(c: Context, saved: () -> Unit, picture: (String, Int) -> Unit) {
        val app = App.of(c); val p = app.prefs; val all = Themes(app)
        fun str(id: Int, vararg a: Any) = c.str(id, *a)
        val mine = all.all().values.toList()
        val field = TextField(c).apply { id = R.id.theme_name; setSingleLine(); hint = str(R.string.theme_name) }
        val moving = Film.shown(c); val paper = Paper.copy(c); val still = Paper.still(c)
        val wall = android.widget.CheckBox(c).apply { id = R.id.theme_wallpaper; text = str(R.string.save_wallpaper); isChecked = true }
        val warn = android.widget.TextView(c).apply { text = str(R.string.save_replaces); textSize = 13f; visibility = View.GONE; setPadding(c.dp(4), 0, c.dp(4), c.dp(6)) }
        // First a theme of its own, then a variant of each that there is, then the dark half of each.
        val kinds = android.widget.RadioGroup(c).apply { setPadding(0, c.dp(4), 0, c.dp(4)) }
        val ways = (listOf(str(R.string.save_as_new)) + listOf(R.string.save_as_variant, R.string.save_as_dark).flatMap { w -> mine.map { str(w, it.name.ifEmpty { str(R.string.unnamed_theme) }) } })
            .map { words -> android.widget.RadioButton(c).apply { id = View.generateViewId(); text = words }.also { kinds.addView(it, -1, -2) } }
        ways.first().isChecked = true
        fun way() = ways.indexOfFirst { it.isChecked }
        fun name() = field.text.toString().trim()
        /** For the dark, a look needs no name. */
        fun dim() = way() > mine.size
        fun to() = (way() - 1).let { if (it < 0) null else mine[it % mine.size] }
        fun look() {
            val again = to() == null && mine.any { it.name == name() && name().isNotEmpty() }; val dark = dim() && to()!!.first.dark != null
            warn.visibility = if (again || dark) View.VISIBLE else View.GONE; if (dark) warn.text = str(R.string.save_replaces_dark) else warn.text = str(R.string.save_replaces); field.visibility = if (dim()) View.GONE else View.VISIBLE
        }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = look()
        }); kinds.setOnCheckedChangeListener { _, _ -> look() }
        val box = android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL; setPadding(c.dp(24), c.dp(8), c.dp(24), 0); addView(field)
            if (mine.isNotEmpty()) addView(kinds); addView(warn)
            // One that moves is an app, not a picture, unless it is one of Mira's.
            if (still || moving != null) addView(wall)
            if (still && paper == null) addView(android.widget.TextView(c).apply { text = str(R.string.save_wallpaper_choose); textSize = 13f; wall.setOnCheckedChangeListener { _, on -> visibility = if (on) View.VISIBLE else View.GONE } })
        }
        Question(c).setTitle(str(R.string.save_look)).setView(android.widget.ScrollView(c).apply { addView(box) }).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(str(R.string.save)) { _, _ ->
                try {
                    val with = (still || moving != null) && wall.isChecked; val set = to()
                    val t = all.current(name().ifEmpty { str(R.string.my_theme, LocalDate.now().toString()) }, paper.takeIf { with }, moving.takeIf { with }); val dim = dim()
                    val file = if (set == null) all.keep(t) else all.keep(if (dim) ThemeFile.dim(c, set, t.half(Look.isNight(p))) else ThemeFile.add(c, set, t, t.name)); saved()
                    if (with && paper == null && moving == null) picture(file, if (dim) DIM else set?.looks?.size ?: 0)
                } catch (e: IOException) { android.widget.Toast.makeText(app, str(R.string.backup_failed, e.message.orEmpty()), android.widget.Toast.LENGTH_LONG).show() }
            }.show()
    }

    /** Gives look number [look] of the theme in [file] the picture at [uri]. [done] is told what went wrong, if anything. */
    fun hang(app: App, uri: Uri, file: String, look: Int, done: (String?) -> Unit) { kotlin.concurrent.thread {
        val failed = try {
            val b = Wallpapers.read(app.contentResolver, uri, app.resources.displayMetrics.run { maxOf(widthPixels, heightPixels) })
            Themes(app).run { all()[file]?.let { keep(ThemeFile.hang(app, it, if (look == DIM) 0 else look.coerceAtMost(it.looks.size - 1), b, dark = look == DIM)) } }; try { Paper.adopt(app, b) } catch (_: RuntimeException) { }; null
        } catch (e: IOException) { e.message.orEmpty() } catch (e: RuntimeException) { e.message.orEmpty() }
        android.os.Handler(app.mainLooper).post { done(failed) }
    } }
}
