package app.miralauncher.backup

import android.content.Context
import app.miralauncher.R
import app.miralauncher.str
import org.json.JSONObject

/** Mira's own themes. They are written in the same format as anybody else's: see assets/themes. */
internal object Ready {
    private val names = linkedMapOf("glass" to R.string.theme_glass, "ink" to R.string.theme_ink, "chalk" to R.string.theme_chalk, "mira" to R.string.theme_mira, "aurora" to R.string.theme_aurora, "dune" to R.string.theme_dune, "ridge" to R.string.theme_ridge,
        "forest" to R.string.theme_forest, "blossom" to R.string.theme_blossom, "lagoon" to R.string.theme_lagoon, "neon" to R.string.theme_neon, "blueprint" to R.string.theme_blueprint, "retro" to R.string.theme_retro)
    private val variants = mapOf("Cyan" to R.string.variant_cyan, "Yellow" to R.string.variant_yellow, "Pink" to R.string.variant_pink, "Green" to R.string.variant_green)

    fun all(c: Context): List<ThemeSet> = names.map { (file, name) ->
        val o = JSONObject(c.assets.open("themes/$file.json").use { String(it.readBytes()) }).put("name", c.str(name))
        // Everyone reads these in their own language.
        fun word(o: JSONObject, key: String) { variants[o.optString(key)]?.let { o.put(key, c.str(it)) } }
        word(o, "variant"); o.optJSONArray("variants")?.let { a -> for (i in 0 until a.length()) word(a.getJSONObject(i), "name") }
        ThemeFile.parse(c, o, emptyMap(), own = true)
    }
}
