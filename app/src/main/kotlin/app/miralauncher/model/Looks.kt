package app.miralauncher.model

/** Names of page transition effects; drawn by ui.PageEffects. */
object Effects {
    val names = listOf("SIMPLE", "CUBE", "CARD_STACK", "TABLET", "ACCORDION", "FLIP", "WIPE", "THROW", "ZOOM", "REVOLVING_DOOR", "FADE")
}

/** Names of icon shapes; drawn by icons.IconShapes. */
object Shapes {
    val names = listOf("DEFAULT", "CIRCLE", "SQUIRCLE", "ROUNDED", "SQUARE", "TEARDROP", "CYLINDER", "HEXAGON", "OCTAGON", "PENTAGON", "HEPTAGON", "HEXAGON_TALL", "FLOWER", "PEBBLE", "VESSEL", "CROP", "CUSTOM")
    /** What each corner of the custom shape can be. */
    val corners = listOf("CIRCLE", "SQUIRCLE", "ROUNDED", "SQUARE", "CUT")
}
