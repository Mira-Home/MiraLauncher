package app.miralauncher.model

/** Names of page transition effects; drawn by ui.PageEffects. */
object Effects {
    val names = listOf("SIMPLE", "CUBE", "CARD_STACK", "TABLET", "ACCORDION", "FLIP", "WIPE", "THROW", "ZOOM", "REVOLVING_DOOR", "FADE", "FLIP_VERTICAL", "IN_AND_OUT")
}

/** What can be adjusted about a shape: in percent, from [low] to [high]. */
class Dial(val usual: Int, val low: Int, val high: Int)

/** Names of icon shapes; drawn by icons.IconShapes. */
object Shapes {
    val names = listOf("DEFAULT", "CIRCLE", "SQUIRCLE", "ROUNDED", "SQUARE", "TEARDROP", "CYLINDER", "HEXAGON", "OCTAGON", "PENTAGON", "HEPTAGON", "HEXAGON_TALL", "POLYGON", "STAR", "FLOWER", "PEBBLE", "VESSEL", "CROP", "CUSTOM", "PACK")
    /** Shapes that can be adjusted. One that is not set as usual carries its setting in its name, as in `ROUNDED:30`. */
    val dials = mapOf("SQUIRCLE" to Dial(44, 0, 100), "ROUNDED" to Dial(22, 0, 50), "TEARDROP" to Dial(12, 0, 50), "CYLINDER" to Dial(20, 5, 50),
        "HEXAGON" to Dial(0, 0, 50), "OCTAGON" to Dial(0, 0, 50), "PENTAGON" to Dial(0, 0, 50), "HEPTAGON" to Dial(0, 0, 50), "HEXAGON_TALL" to Dial(0, 0, 50),
        "FLOWER" to Dial(10, 2, 30), "STAR" to Dial(8, 0, 50), "POLYGON" to Dial(0, 0, 50), "CROP" to Dial(16, 4, 40), "CUSTOM" to Dial(44, 10, 100))
    /** Of how many parts a shape is: petals, points, sides or bars. */
    val counts = mapOf("FLOWER" to Dial(4, 3, 12), "STAR" to Dial(5, 3, 12), "POLYGON" to Dial(6, 3, 12), "VESSEL" to Dial(3, 2, 6))
    /** Those that look different when they are turned. The teardrop has its point in one of the corners instead. */
    val turns = setOf("SQUIRCLE", "ROUNDED", "SQUARE", "CYLINDER", "HEXAGON", "OCTAGON", "PENTAGON", "HEPTAGON", "HEXAGON_TALL", "FLOWER", "STAR", "POLYGON", "PEBBLE", "VESSEL", "CROP", "CUSTOM")
    /** What each corner of the custom shape can be. */
    val corners = listOf("CIRCLE", "SQUIRCLE", "ROUNDED", "SQUARE", "CUT", "SCOOP")
}
