package app.miralauncher.backup

import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.core.graphics.ColorUtils
import app.miralauncher.model.P
import app.miralauncher.ui.Look

/**
 * Nova keeps one set of colours for the day and one for the night. Many of them are no colours but places in a palette that is made from
 * the wallpaper, or from a colour of the user's: [seed], if the file says which.
 */
internal class NovaColors(private val c: Context, private val seed: Int? = null, private val system: Boolean = true) {
    /** [follows] the palette, and so changes with the wallpaper. */
    data class Shade(val color: Int, val follows: Boolean = false)

    /** Twelve tones for each of the five families, counted through: 0 to 11 are the first one's, from white to black. */
    @android.annotation.SuppressLint("ResourceType") // Android has them in this order for good
    fun palette(n: Int): Int? {
        if (n !in 0 until TONES.size * STRONG.size) return null
        val tone = TONES[n % TONES.size]; val family = n / TONES.size
        if (Build.VERSION.SDK_INT >= 31 && system) return c.getColor(android.R.color.system_accent1_0 + SYSTEM[family] * STEPS + (n % TONES.size).let { if (it == 0) 0 else it + 1 })
        val hsl = FloatArray(3); ColorUtils.colorToHSL(seed ?: Look.wallpaperTint(c) ?: PLAIN, hsl)
        return ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1] * STRONG[family], tone / 100f))
    }

    /** As the settings file has it: a colour, or one from the palette, with a sign in the first byte that tells which. */
    fun read(v: Long): Shade? = when ((v ushr 56).toInt()) {
        0, AUTOMATIC -> if (v == 0L || v > 0xFFFFFF) Shade(v.toInt()) else null
        PALETTE -> palette((v and 0xFFFFFF).toInt())?.let { Shade(ColorUtils.setAlphaComponent(it, (v ushr 24 and 0xFF).toInt()), true) }
        else -> null
    }

    /** As the readable export has it. A menu can take its colour from the icon it belongs to; the palette's tone comes closest to that. */
    fun read(text: String, alpha: Int): Shade? = Regex("#([0-9a-fA-F]{6})").matchEntire(text)?.let { Shade(it.groupValues[1].toInt(16)) }.or { Regex("(?:icon)?[pP]alette:(\\d{1,3})").matchEntire(text)?.let { palette(it.groupValues[1].toInt()) }?.let { Shade(it, true) } }
        ?.let { it.copy(color = ColorUtils.setAlphaComponent(it.color, alpha.coerceIn(0, 255))) }
    private inline fun <T> T?.or(other: () -> T?) = this ?: other()

    /** `{0:background:text:…}:{…}`, a block for each place. */
    fun scheme(s: String): Map<String, Shade> = parts(s).mapIndexedNotNull { i, b -> val place = PLACES[i] ?: return@mapIndexedNotNull null; parts(inside(b)).getOrNull(1)?.toLongOrNull()?.let(::read)?.let { place to it } }.toMap()

    companion object {
        const val PALETTE = 1
        private const val AUTOMATIC = 5
        /** Steps from one family of Android's to the next, and the order they come in there: grey ones first. */
        private const val STEPS = 13
        private val SYSTEM = listOf(0, 1, 2, -2, -1)
        private val TONES = listOf(100, 95, 90, 80, 70, 60, 50, 40, 30, 20, 10, 0)
        private val STRONG = listOf(1f, .4f, .6f, .08f, .15f)
        private const val PLAIN = 0xFF4F6AA8.toInt()
        private val PLACES = mapOf(2 to "DRAWER", 3 to "DOCK", 4 to "FOLDER", 5 to "SEARCH_BAR", 6 to "DRAWER_SEARCH", 7 to "SEARCH", 8 to "POPUP", 9 to "FOLDER_ICON")
        private val DAY = mapOf("DRAWER" to P.drawerColor, "DOCK" to P.dockColor, "FOLDER" to P.folderBackground, "SEARCH_BAR" to P.searchBarColor, "DRAWER_SEARCH" to P.drawerSearchColor,
            "SEARCH" to P.searchColor, "POPUP" to P.popupColor, "FOLDER_ICON" to P.folderIconColor)
        /** What Mira tints when it follows the wallpaper. */
        private val TINTED = listOf("DRAWER", "FOLDER", "SEARCH_BAR", "POPUP")

        /** Splits at the colons, but not at those within braces. */
        fun parts(s: String): List<String> {
            val out = ArrayList<String>(); var deep = 0; var from = 0
            for ((i, x) in s.withIndex()) when (x) { '{' -> deep++; '}' -> deep--; ':' -> if (deep == 0) { out += s.substring(from, i); from = i + 1 } }
            return out + s.substring(from)
        }
        fun inside(s: String) = s.removeSurrounding("{", "}")

        fun put(day: Map<String, Shade>, night: Map<String, Shade>, out: MutableMap<String, Any>) {
            for ((k, p) in DAY) day[k]?.let { out[p.key] = it.color }
            for ((k, p) in P.nightOwn) night[k]?.let { out[p.key] = set(it.color) }
            night["SEARCH"]?.let { out[P.searchNightColor.key] = it.color }
            (night["FOLDER"] ?: night["DRAWER"])?.let { out[P.nightColor.key] = ColorUtils.setAlphaComponent(it.color, 255) }
            // What is not of one's own choice is dark everywhere, as it was.
            if (night.isNotEmpty()) { out[P.nightTargets.key] = P.nightTargets.default; out[P.nightBlack.key] = false }
            if (TINTED.all { day[it]?.follows == true }) { out[P.wallpaperColors.key] = true; out[P.wallpaperExcept.key] = emptySet<String>() }
        }
        /** For a colour of the night, 0 means that there is none. Seen through entirely is something else. */
        fun set(color: Int) = if (Color.alpha(color) == 0) 0x00010101 else color
    }
}
