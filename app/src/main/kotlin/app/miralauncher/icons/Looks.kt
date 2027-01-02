package app.miralauncher.icons

import androidx.annotation.StringRes
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Prefs

/** Designs to start from in the icon studio. Whatever a look does not say is as it would be without any. */
enum class Looks(@StringRes val title: Int, private vararg val set: Pair<Pref<*>, Any>) {
    NEON(R.string.look_neon, P.studioTile to "DEEP", P.studioInk to "MAIN", P.studioRelief to "GLOW", P.studioDepth to 35, P.studioEdge to "GLOW", P.studioEdgeWidth to 4),
    TUBES(R.string.look_tubes, P.studioTile to "NONE", P.studioInk to "MAIN", P.studioLines to true, P.studioLine to 6, P.studioRelief to "GLOW", P.studioDepth to 45),
    INK(R.string.look_ink, P.studioTile to "NONE", P.studioInk to "COLOR", P.iconGlyph to WHITE),
    CLEAR(R.string.icon_style_liquid, P.studioTile to "COLOR", P.iconTile to WHITE, P.studioGlass to true, P.studioSize to 125, P.studioDense to 15, P.studioInk to "COLOR", P.iconGlyph to WHITE),
    COLORED(R.string.icon_style_glass_color, P.studioTile to "SAME", P.studioGlass to true, P.studioSize to 125, P.studioDense to 65, P.studioInk to "OWN"),
    SMOKY(R.string.icon_style_glass, P.studioTile to "COLOR", P.iconTile to 0xFF5E6066.toInt(), P.studioGlass to true, P.studioSize to 125, P.studioDense to 65, P.studioInk to "COLOR", P.iconGlyph to WHITE),
    LINES(R.string.look_lines, P.studioTile to "MANY", P.studioInk to "COLOR", P.iconGlyph to 0xFF1B1C1E.toInt(), P.studioLines to true, P.studioSize to 115, *P.iconTiles.zip(listOf(0xFFF2B8A8, 0xFFF3D3A2, 0xFFE4E3B0, 0xFFA5D8AE, 0xFFA4C3D8, 0xFFC9BFDD).map { it.toInt() }).toTypedArray()),
    PASTEL(R.string.look_pastel, P.studioTile to "COLOR", P.iconTile to 0xFF2B2B30.toInt(), P.studioInk to "OWN", P.studioSize to 115, P.studioFilter to "PASTEL", P.studioFilterOn to "SYMBOL"),
    LEATHER(R.string.look_leather, P.studioTile to "COLOR", P.iconTile to 0xFFB06A3A.toInt(), P.studioInk to "TILE", P.studioRelief to "CARVED", P.studioDepth to 70, P.studioSize to 115, P.studioTexture to "LEATHER"),
    WOOD(R.string.look_wood, P.studioTile to "COLOR", P.iconTile to 0xFFC79257.toInt(), P.studioInk to "COLOR", P.iconGlyph to 0xFF4A2B15.toInt(), P.studioRelief to "CARVED", P.studioDepth to 45, P.studioTexture to "WOOD", P.studioStrength to 70),
    STONE(R.string.look_stone, P.studioTile to "COLOR", P.iconTile to 0xFFDDD8CF.toInt(), P.studioInk to "TILE", P.studioRelief to "RAISED", P.studioDepth to 60, P.studioSize to 115, P.studioTexture to "STONE", P.studioStrength to 45, P.studioEdge to "LINE", P.studioEdgeWidth to 4, P.studioEdgeColor to 0xFF8F887C.toInt()),
    METAL(R.string.look_metal, P.studioTile to "COLOR", P.iconTile to 0xFF9AA1A9.toInt(), P.studioInk to "TILE", P.studioRelief to "RAISED", P.studioDepth to 50, P.studioSize to 115, P.studioTexture to "METAL"),
    PAPER(R.string.look_paper, P.studioTile to "PALE", P.studioInk to "MAIN", P.studioRelief to "RAISED", P.studioDepth to 20, P.studioSize to 115, P.studioTexture to "PAPER", P.studioStrength to 80),
    VINTAGE(R.string.look_vintage, P.studioTile to "KEEP", P.studioFilter to "VINTAGE", P.studioTexture to "PAPER", P.studioStrength to 45),
    WALLPAPER(R.string.look_wallpaper, P.studioTile to "COLOR", P.iconTile to 0xFFEDE9E1.toInt(), P.studioInk to "COLOR", P.iconGlyph to 0xFF6A6258.toInt(), P.studioRelief to "RAISED", P.studioDepth to 60, P.studioSize to 115, P.studioTexture to "WALLPAPER", P.studioTextureOn to "SYMBOL", P.studioStrength to 85, P.studioEdge to "LINE");

    private val all by lazy { set.toMap() }
    /** What it says. */
    val settings: Map<Pref<*>, Any> get() = all
    fun design() = Studio.design { all[it] ?: it.default }
    companion object {
        /** Some design or other, of things that go together. */
        fun surprise(prefs: Prefs, r: kotlin.random.Random = kotlin.random.Random) = prefs.putAll((mix(r) + (P.iconShape to app.miralauncher.settings.Palette.SHAPES.random(r))).mapKeys { it.key.key }, clearFirst = false)
        /** [bare]: whether symbols may lie right on what is behind them. Those that suit the wallpaper might not be seen in the app drawer. */
        fun mix(r: kotlin.random.Random, bare: Boolean = true, hue: Float = r.nextFloat() * 360): Map<Pref<*>, Any> {
            fun color(s: Float, l: Float) = androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hue, s, l))
            val p = HashMap<Pref<*>, Any>(); for (x in P.studio) p[x] = x.default
            val tile = (if (bare) Studio.TILES else Studio.TILES - "NONE").random(r); p[P.studioTile] = tile; val dark = r.nextBoolean(); p[P.iconTile] = color(.2f + r.nextFloat() * .5f, if (dark) .16f else .84f); p[P.iconGlyph] = if (tile == "NONE") WHITE else color(.5f, if (dark) .88f else .16f)
            if (tile != "KEEP") {
                val relief = Studio.RELIEFS.random(r); p[P.studioRelief] = relief; p[P.studioDepth] = r.nextInt(25, 75); p[P.studioInk] = (if (relief == "RAISED" || relief == "CARVED") Studio.INKS.filter { it != "TILE" || tile != "NONE" } else Studio.INKS - "TILE").random(r)
                p[P.studioLines] = r.nextInt(3) == 0 && p[P.studioInk] != "TILE"; p[P.studioSize] = r.nextInt(18, 25) * 5
            }
            if (r.nextInt(2) == 0) { p[P.studioTexture] = (Studio.TEXTURES - "NONE" - "WALLPAPER").random(r); p[P.studioStrength] = r.nextInt(6, 15) * 5 }
            if (r.nextInt(3) == 0) p[P.studioFilter] = (Studio.FILTERS - "NONE").random(r)
            if (tile != "NONE") p[P.studioEdge] = Studio.EDGES.random(r)
            if (tile != "KEEP" && tile != "NONE" && r.nextInt(3) == 0) { p[P.studioGlass] = true; p[P.studioDense] = r.nextInt(3, 15) * 5 }
            return p
        }
    }
    /** Whether icons are made to this one now. Colors that it does not say, and that nothing of it has, do not matter. */
    fun on(p: Prefs) = (P.studio.associateWith { it.default } + all).all { (x, v) -> p[x] == v }
    /** Takes this one. Colours that it has nothing to say about stay. */
    fun put(p: Prefs) { p.putAll((P.studio.associateWith { it.default } + all).mapKeys { it.key.key }, clearFirst = false) }
}
private const val WHITE = 0xFFFFFFFF.toInt()
