package app.miralauncher.backup

import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.str

/** Mira's own themes. */
internal object Ready {
    private fun Long.c() = toInt()
    private fun night(vararg c: Pair<String, Int>) = c.associate { (k, v) -> P.nightOwn.getValue(k).key to v }

    /**
     * A look of few colours, the same by day and by night. [paper] is behind everything that fills the screen, [card] is what lies on it, [dim] a field to write in,
     * [ink] what is written on these, and [home] what is written on the wallpaper. Icons are drawn in [glyph] on a [tile]. [pouch] is what folders are made of, and [dots] tell the pages.
     */
    private fun coat(dark: Boolean, paper: Long, card: Long, dim: Long, ink: Long, home: Long = ink, tile: Long = card, glyph: Long = ink, pouch: Long = dim, window: Long = card, dock: Long = 0, badge: Long = glyph, dots: Long = home, vararg more: Pair<Pref<*>, Any>): Map<String, Any> {
        val onDark = androidx.core.graphics.ColorUtils.calculateLuminance(home.c()) > .5
        return mapOf(P.nightMode.key to if (dark) "ALWAYS" else "OFF", P.iconStyle.key to "GLYPH", P.iconTile.key to tile.c(), P.iconGlyph.key to glyph.c(), P.iconManyTiles.key to false, P.glass.key to false, P.wallpaperColors.key to false, P.nightBlack.key to false,
            P.desktopCell.labelColor.key to home.c(), P.desktopCell.labelShadow.key to onDark, P.dockCell.labelColor.key to home.c(), P.dockCell.labelShadow.key to onDark, P.indicatorColor.key to dots.c(),
            P.dockColor.key to dock.c(), P.searchBarColor.key to card.c(), P.drawerColor.key to paper.c(), P.drawerSearchColor.key to dim.c(), P.drawerCell.labelColor.key to ink.c(), P.folderCell.labelColor.key to ink.c(),
            P.folderIconColor.key to pouch.c(), P.folderBackground.key to window.c(), P.popupColor.key to card.c(), P.searchColor.key to paper.c(), P.searchNightColor.key to paper.c(), P.nightColor.key to paper.c(), P.badgeColor.key to badge.c(), P.badgeAutoColor.key to false, P.badgeText.key to 0, P.badgeLine.key to 0) +
            P.nightOwn.values.associate { it.key to 0 } + (if (dark) night("SEARCH_BAR" to card.c(), "FOLDER" to window.c(), "POPUP" to card.c(), "DRAWER_SEARCH" to dim.c()) else emptyMap()) + more.associate { it.first.key to it.second }
    }
    private fun shape(s: String) = arrayOf<Pair<Pref<*>, Any>>(P.iconShape to s, P.folderIconShape to s)
    /** Panels of glass by day and by night. */
    private fun glass(style: String, shape: String, day: LongArray, night: LongArray, mode: String?) = mapOf(P.iconStyle.key to style, P.glass.key to true, P.iconShape.key to shape, P.folderIconShape.key to shape, P.wallpaperColors.key to false, P.nightBlack.key to false,
        P.dockColor.key to day[0].c(), P.dockRadius.key to 28, P.dockCorners.key to P.dockCorners.default, P.searchBarColor.key to day[1].c(), P.drawerColor.key to day[2].c(), P.drawerSearchColor.key to day[3].c(),
        P.folderIconColor.key to day[4].c(), P.folderBackground.key to day[5].c(), P.popupColor.key to day[6].c(), P.searchColor.key to day[7].c(), P.searchNightColor.key to night[7].c()) +
        night("DOCK" to night[0].c(), "SEARCH_BAR" to night[1].c(), "DRAWER" to night[2].c(), "DRAWER_SEARCH" to night[3].c(), "FOLDER_ICON" to night[4].c(), "FOLDER" to night[5].c(), "POPUP" to night[6].c()) + (if (mode == null) emptyMap() else mapOf(P.nightMode.key to mode))

    private fun neon(ink: Long, tile: Long, glyph: Long) = coat(true, 0xFF0E061D, 0xFF1D0F3A, 0xFF2C1754, ink, tile = tile, glyph = glyph, pouch = 0xFF5A1C7A, badge = 0xFFFF3D9A, more = shape("CROP") + arrayOf(P.searchBarOutline to true, P.drawerSearchOutline to true))

    fun all(app: App): List<Theme> {
        val clear = longArrayOf(0x24FFFFFF, 0x2EFFFFFF, 0xC9EFF2F8, 0x59FFFFFF, 0x2EFFFFFF, 0x9EF4F6FA, 0xE0F4F6FA, 0xE0EFF2F8); val smoke = longArrayOf(0x3D141820, 0x47141820, 0xCC14171E, 0x33FFFFFF, 0x3D141820, 0x991B1F28, 0xE61B1F28, 0xE614171E)
        val polar = longArrayOf(0x590B2C38, 0x590B2C38, 0xD9071A22, 0x33A8FFE0, 0x4D6CF0C0, 0xF90C2833, 0xFB102E39, 0xEB071A22)
        val list = listOf(
            Triple(R.string.theme_glass, Wallpapers.GLASS, glass("LIQUID", "SQUIRCLE", clear, smoke, null)),
            Triple(R.string.theme_ink, Wallpapers.INK, coat(true, 0xFF0B0C0F, 0xFF1A1C21, 0xFF24272E, 0xFFE9E6DF, window = 0xFF24272E)),
            Triple(R.string.theme_chalk, Wallpapers.CHALK, coat(false, 0xFFEFEDE6, 0xFFFFFFFF, 0xFFDEDAD0, 0xFF2B2E33, pouch = 0xFFB9C6CA, window = 0xFFE9E6DD, badge = 0xFF5F7F8C, more = arrayOf(P.iconShadow to true))),
            Triple(R.string.theme_mira, Wallpapers.MIRA, coat(true, 0xFF0C1228, 0xFF1A2447, 0xFF243059, 0xFFE8ECFA, tile = 0xFF27356B, glyph = 0xFFFFCF8A, pouch = 0xFF43528F, badge = 0xFFFF9F52, more = shape("SQUIRCLE"))),
            Triple(R.string.theme_aurora, Wallpapers.AURORA, glass("GLYPH", "CIRCLE", polar, polar, "ALWAYS") + mapOf(P.iconTile.key to 0xC00F3643.c(), P.iconGlyph.key to 0xFFA6FFD9.c(), P.iconManyTiles.key to false, P.nightColor.key to 0xFF071A22.c(), P.drawerCell.labelColor.key to 0xFFE6FFF6.c(), P.folderCell.labelColor.key to 0xFFE6FFF6.c(), P.badgeColor.key to 0xFF3BE8A4.c(), P.badgeAutoColor.key to false)),
            Triple(R.string.theme_dune, Wallpapers.DUNE, coat(false, 0xFFF4DFC0, 0xFFFFF6E8, 0xFFE8C99E, 0xFF57261A, home = 0xFFFFF4E2, tile = 0xFFFFF6E8, glyph = 0xFFA3452A, pouch = 0xFFF3C38E, window = 0xFFF1D8B4, badge = 0xFF7F3226, more = shape("CYLINDER"))),
            Triple(R.string.theme_forest, Wallpapers.FOREST, coat(true, 0xFF10271F, 0xFF1C3A30, 0xFF2A4C40, 0xFFE4F0E2, home = 0xFFFFFFFF, tile = 0xFFDCEBDA, glyph = 0xFF1F4436, pouch = 0xFF8FB59F, window = 0xFF1C3A30, badge = 0xFFE8A948, more = shape("PEBBLE"))),
            Triple(R.string.theme_blossom, Wallpapers.BLOSSOM, coat(false, 0xFFFCE7EE, 0xFFFFF8FA, 0xFFF6CDDB, 0xFF5E2A42, tile = 0xFFD8648F, glyph = 0xFFFFFFFF, pouch = 0xFFFFF2F6, window = 0xFFFBDDE7, badge = 0xFFD9577F, more = shape("FLOWER"))),
            Triple(R.string.theme_lagoon, Wallpapers.LAGOON, coat(false, 0xFFDDF1EE, 0xFFFFFFFF, 0xFFBFE3DD, 0xFF0D4A58, home = 0xFFFFFFFF, tile = 0xFFFFFFFF, glyph = 0xFF0C7F92, pouch = 0xFFFFE3A8, window = 0xFFCFEBE6, dots = 0xFF0D4A58, badge = 0xFFFF7A59, more = shape("CIRCLE"))),
            Triple(R.string.theme_neon, Wallpapers.NEON, neon(0xFFF6E3FF, tile = 0xFF371A70, glyph = 0xFF3DEBFA)),
            Triple(R.string.theme_neon_yellow, Wallpapers.NEON, neon(0xFF7DF3FF, tile = 0xFF371A70, glyph = 0xFFFFE14A)),
            Triple(R.string.theme_blueprint, Wallpapers.BLUEPRINT, coat(true, 0xFF123A76, 0xFF1C4C93, 0xFF2A5CA6, 0xFFEFF5FF, tile = 0xFF2458A6, glyph = 0xFFFFFFFF, pouch = 0xFF1A4486, badge = 0xFFFFD166, more = shape("SQUARE") +
                listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell).flatMap { listOf(it.labelFont to "monospace" as Any, it.labelSize to 11) } + arrayOf(P.folderIconOutline to true, P.searchBarOutline to true, P.searchBarRadius to 2, P.drawerSearchRadius to 2, P.folderRadius to 4, P.popupRadius to 4, P.searchRadius to 4))),
            Triple(R.string.theme_retro, Wallpapers.RETRO, coat(false, 0xFFF8ECD4, 0xFFFFF8E8, 0xFFEFD9B0, 0xFF4A2419, pouch = 0xFF3E8E86, window = 0xFFF3E0BC, badge = 0xFFD2552F, more = shape("ROUNDED")) + mapOf(P.iconManyTiles.key to true, P.iconGlyph.key to 0xFFFFF4DC.c()) + P.iconTiles.associate { it.key to it.default }),
        )
        return list.map { (name, painted, look) -> Theme(app.str(name), "", look, painted = painted) }
    }
}
