package app.miralauncher.backup

import android.content.Context
import android.graphics.Color
import app.miralauncher.icons.Studio
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Shapes
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * What the settings of a look are called in a theme file: names in groups, which stay the same whatever Mira itself calls them. Others write
 * such files too, so nothing in here may be renamed or taken away: see docs/THEME_FORMAT.md.
 */
object ThemeWords {
    /** How a value is written. AUTO is a colour that Mira finds by itself if there is none, TIME one of the day, NAMES the names of other settings. */
    enum class Kind { COLOR, AUTO, TIME, PLAIN, NAMES }
    class Word(val group: String, val name: String, val pref: Pref<*>, val kind: Kind) { val full get() = "$group.$name" }

    /** In a group of its own way: an object with the package and the name of the pack, or "none". */
    const val PACK = "pack"

    private class Group(val name: String) {
        val words = ArrayList<Word>()
        infix fun String.to(p: Pref<*>) { words += Word(name, this, p, Kind.PLAIN) }
        fun color(name: String, p: Pref<Int>) { words += Word(this.name, name, p, Kind.COLOR) }
        fun auto(name: String, p: Pref<Int>) { words += Word(this.name, name, p, Kind.AUTO) }
        fun time(name: String, p: Pref<Int>) { words += Word(this.name, name, p, Kind.TIME) }
        fun names(name: String, p: Pref<Set<String>>) { words += Word(this.name, name, p, Kind.NAMES) }
        fun cell(c: P.Cell) {
            "iconSize" to c.iconScale; "iconSizeAsHome" to c.matchDesktop
            "labels" to c.label; "labelSize" to c.labelSize; color("labelColor", c.labelColor); "labelShadow" to c.labelShadow; "labelFont" to c.labelFont; "labelOneLine" to c.singleLine
        }
        fun dials(m: Map<String, Pref<Int>>) = m.forEach { (shape, p) -> "shape${camel(shape)}" to p }
        /** What its glass is like. [name]: of what, if that is not the whole group. */
        fun glass(g: P.GlassOf, name: String = "") {
            fun n(s: String) = if (name.isEmpty()) s.replaceFirstChar(Char::lowercase) else name + s
            n("Glass") to g.kind; n("GlassClear") to g.clear; n("GlassBlur") to g.blur; n("GlassBend") to g.bend; n("GlassShine") to g.shine
        }
        fun border(b: P.BorderOf) { "border" to b.width; auto("borderColor", b.color) }
        fun shaping(s: P.Shaping) { "flowerPetals" to s.counts.getValue("FLOWER"); "starPoints" to s.counts.getValue("STAR"); "starDepth" to s.depth; "polygonSides" to s.counts.getValue("POLYGON"); "vesselBars" to s.counts.getValue("VESSEL"); "teardropPoint" to s.tip; "pebble" to s.pebble; "shapeTurn" to s.turn }
    }
    /** Words that say more than Mira's own, and are the same as those of the groups. */
    private val plainer = mapOf("POPUP" to "menus", "FOLDER" to "folders", "COUNT" to "number", "DYNAMIC" to "icon", "RADIAL_5" to "ring-5", "RADIAL_9" to "ring-9")
    private val clear = plainer.entries.associate { it.value to it.key }
    private fun group(name: String, fill: Group.() -> Unit) = Group(name).apply(fill).words
    private fun camel(s: String) = s.split('_').joinToString("") { it.lowercase(Locale.ROOT).replaceFirstChar { c -> c.titlecase(Locale.ROOT) } }

    val all: List<Word> = group("home") {
        cell(P.desktopCell); "pageDots" to P.indicator; color("pageDotsColor", P.indicatorColor)
        color("searchBarColor", P.searchBarColor); "searchBarRadius" to P.searchBarRadius; "searchBarOutline" to P.searchBarOutline; "searchBarShadow" to P.searchBarShadow; "searchBarOneColor" to P.searchBarPlain; glass(P.glassOf.getValue("SEARCH_BAR"), "searchBar")
    } + group("dock") {
        cell(P.dockCell); color("color", P.dockColor); "radius" to P.dockRadius; "corners" to P.dockCorners; "shadow" to P.dockShadow; glass(P.glassOf.getValue("DOCK")); border(P.borders.getValue("DOCK"))
    } + group("drawer") {
        cell(P.drawerCell); color("color", P.drawerColor); "card" to P.drawerCards; "cardForEach" to P.drawerCardEach; color("cardColor", P.drawerCardColor)
        auto("searchColor", P.drawerSearchColor); "searchRadius" to P.drawerSearchRadius; "searchOutline" to P.drawerSearchOutline; "searchShadow" to P.drawerSearchShadow; "searchOneColor" to P.drawerSearchPlain; auto("feedColor", P.feedColor); "tabs" to P.drawerTabStyle; glass(P.glassOf.getValue("DRAWER"))
    } + group("folders") {
        cell(P.folderCell); "preview" to P.folderPreview; "shape" to P.folderIconShape; dials(P.folderDials); shaping(P.folderShaping); color("iconColor", P.folderIconColor); "iconLikeWindow" to P.folderMatch; "iconOutline" to P.folderIconOutline; "iconOutlineWidth" to P.folderIconLine; auto("iconOutlineColor", P.folderIconLineColor); glass(P.glassOf.getValue("FOLDER_ICON"), "icon"); "iconKeepsInside" to P.folderInside
        color("color", P.folderBackground); "radius" to P.folderRadius; "shadow" to P.folderShadow; "onCard" to P.folderCard; "edges" to P.folderEdge; auto("edgeColor", P.folderEdgeColor); glass(P.glassOf.getValue("FOLDER")); border(P.borders.getValue("FOLDER"))
        "style" to P.folderStyle; "opening" to P.folderAnimation; "openingTime" to P.folderAnimationMs; "name" to P.folderTitle; "nameAt" to P.folderTitleAt; "grayBehind" to P.folderGrey
    } + group("icons") {
        PACK to P.iconPack; "style" to P.iconStyle; "themed" to P.monochrome; "themeEveryApp" to P.themeAll
        color("tile", P.iconTile); color("glyph", P.iconGlyph); "manyTiles" to P.iconManyTiles; P.iconTiles.forEachIndexed { i, p -> color("tile${i + 1}", p) }
        "shape" to P.iconShape; dials(P.iconDials); shaping(P.iconShaping); listOf("TopLeft", "TopRight", "BottomRight", "BottomLeft").forEachIndexed { i, n -> "corner$n" to P.corners[i]; "corner${n}Size" to P.cornerSizes[i] }; "missingShape" to P.missingShape
        "shadow" to P.iconShadow; "preferRound" to P.roundLegacy; "reshape" to P.reshapeLegacy; "sameSize" to P.normalizeIcons
        "maskOthers" to P.maskUnthemed; "frames" to P.iconFrames; "fillSize" to P.fillSize; "fillBorder" to P.fillBorder; "fillGrain" to P.fillGrain; "fillBehind" to P.fillPaper; color("fillColor", P.fillColor); "opening" to P.appAnimation
    } + group("iconStudio") {
        "background" to P.studioTile; "glass" to P.studioGlass; "glassOpacity" to P.studioDense; "glassBlur" to P.studioBlur; "glassBend" to P.studioBend; "glassShine" to P.studioShine; "symbol" to P.studioInk; "outline" to P.studioLines; "outlineWidth" to P.studioLine; "symbolSize" to P.studioSize; "relief" to P.studioRelief; "reliefDepth" to P.studioDepth
        "edge" to P.studioEdge; "edgeWidth" to P.studioEdgeWidth; auto("edgeColor", P.studioEdgeColor); "texture" to P.studioTexture; "textureOn" to P.studioTextureOn; "textureSize" to P.studioGrain; "textureStrength" to P.studioStrength
        "filter" to P.studioFilter; "filterOn" to P.studioFilterOn; "filterStrength" to P.studioMuch
    } + group("widgets") {
        "style" to P.widgetStyle; "radius" to P.widgetRadius; auto("color", P.cardColor); glass(P.glassOf.getValue("CARD")); border(P.borders.getValue("CARD"))
    } + group("menus") {
        color("color", P.popupColor); "radius" to P.popupRadius; glass(P.glassOf.getValue("POPUP")); border(P.borders.getValue("POPUP"))
    } + group("search") {
        color("color", P.searchColor); color("darkColor", P.searchNightColor); "radius" to P.searchRadius; "window" to P.searchWindow; glass(P.glassOf.getValue("SEARCH"))
    } + group("badges") {
        "style" to P.badgeStyle; "position" to P.badgePosition; "size" to P.badgeSize; "radius" to P.badgeRadius; "outline" to P.badgeOutline
        color("color", P.badgeColor); "colorOfIcon" to P.badgeAutoColor; auto("textColor", P.badgeText); auto("outlineColor", P.badgeLine); "outlineWidth" to P.badgeLineWidth
    } + group("dark") {
        "mode" to P.nightMode; time("from", P.nightStart); time("to", P.nightEnd); "appliesTo" to P.nightTargets; color("color", P.nightColor); "black" to P.nightBlack; names("blackExcept", P.blackExcept)
        auto("feed", P.feedColorDark); for ((k, p) in P.nightOwn) auto(plainer[k] ?: camel(k).replaceFirstChar { it.lowercase(Locale.ROOT) }, p)
    } + group("all") {
        "glass" to P.glass; "glassKind" to P.glassAll.kind; "glassClear" to P.glassAll.clear; "glassBlur" to P.glassAll.blur; "glassBend" to P.glassAll.bend; "glassShine" to P.glassAll.shine; auto("oneColor", P.oneColor); "wallpaperColors" to P.wallpaperColors; names("wallpaperColorsExcept", P.wallpaperExcept)
    }

    val byKey = all.associateBy { it.pref.key }
    /** How things move and where they open is the user's own choice. It only changes with a theme that says something about it. */
    val habits = setOf<Pref<*>>(P.folderStyle, P.folderAnimation, P.folderAnimationMs, P.folderTitle, P.folderTitleAt, P.folderGrey, P.appAnimation, P.searchWindow).map { it.key }.toSet()

    private val spots = listOf("TOP_LEFT", "TOP_RIGHT", "BOTTOM_RIGHT", "BOTTOM_LEFT")
    /** What there is to choose from. Anything else is a slip, or something that only a newer Mira has. */
    private val choices: Map<Pref<*>, List<String>> = mapOf<Pref<*>, List<String>>(
        P.indicator to listOf("DOTS", "CIRCLE", "LINE", "NONE"), P.dockCorners to spots, P.drawerTabStyle to app.miralauncher.ui.Tabs.STYLES,
        P.folderPreview to listOf("GRID", "GRID_9", "STACK", "FAN", "LINE", "RADIAL_5", "RADIAL_9", "FIRST", "NONE"), P.folderIconShape to Shapes.names + "NONE",
        P.iconStyle to listOf("NORMAL", "GLYPH", "LIQUID", "GLASS_COLOR", "GLASS", "STUDIO"), P.iconShape to Shapes.names, P.missingShape to Shapes.names + "SAME",
        P.iconFrames to listOf("FILL", "CONTINUE", "MATCH", "NONE", "PACK"), P.fillBorder to listOf("KEEP", "REMOVE", "CONTINUE"), P.fillGrain to listOf("NONE", "LIGHT", "FULL"), P.fillPaper to listOf("PALE", "PACK", "COLOR"),
        P.studioTile to Studio.TILES, P.studioInk to Studio.INKS, P.studioRelief to Studio.RELIEFS, P.studioEdge to Studio.EDGES, P.studioTexture to Studio.TEXTURES, P.studioTextureOn to Studio.PLACES, P.studioFilter to Studio.FILTERS, P.studioFilterOn to Studio.PLACES,
        P.widgetStyle to listOf("OWN", "THEME", "GLASS", "GLASS_COLOR"), P.badgeStyle to listOf("OFF", "COUNT", "DOT", "DYNAMIC"), P.badgePosition to spots,
        P.nightMode to listOf("OFF", "ALWAYS", "SYSTEM", "TIME", "SUN"), P.nightTargets to listOf("SEARCH_BAR", "DRAWER", "DRAWER_ICON", "FOLDER", "SEARCH", "POPUP"),
    ) + P.corners.map { it to Shapes.corners } + P.glassOf.values.map { it.kind to listOf("SAME", "NONE", "CLEAR", "SMOKY", "COLOR") } + mapOf<Pref<*>, List<String>>(
        P.glassAll.kind to listOf("CLEAR", "SMOKY", "COLOR"), P.folderStyle to listOf("WINDOW", "IMMERSIVE", "SPLIT"), P.folderTitleAt to listOf("TOP", "BOTTOM"),
        P.folderAnimation to listOf("ZOOM", "POP", "CIRCLE", "FADE", "SLIDE", "UNFOLD", "FLIP", "NONE"), P.appAnimation to listOf("SYSTEM", "REVEAL", "SCALE", "CIRCLE", "SLIDE_UP", "SLIDE_LEFT", "BLINK", "FADE", "NONE"))
    /** The same as they are written in a theme. */
    fun choices(w: Word): List<String>? = choices[w.pref]?.map(::low)
    private val byName = all.associateBy { it.full }

    // ---- Writing --------------------------------------------------------------------------------------------------

    /** [settings] as a look in groups. A colour that is in the [palette] is called by its name there. */
    fun write(settings: Map<String, Any>, palette: Map<String, Int> = emptyMap(), /** What the icon pack is called, for people who do not have it. */ pack: Pack? = null): JSONObject = JSONObject().apply {
        val names = palette.entries.reversed().associate { it.value to it.key }
        for (w in all) {
            val v = settings[w.pref.key] ?: continue
            val to = optJSONObject(w.group) ?: JSONObject().also { put(w.group, it) }
            to.put(w.name, if (w.pref === P.iconPack) written(v.toString(), pack) else (if (w.kind == Kind.COLOR || w.kind == Kind.AUTO) names[v]?.let { "$$it" } else null) ?: written(w, v))
        }
    }

    /** The colours that a look has in several places, by what they are mostly for, so that each has to be changed in one place only. */
    fun palette(settings: Map<String, Any>): Map<String, Int> {
        val used = all.filter { it.kind == Kind.COLOR || it.kind == Kind.AUTO }.mapNotNull { settings[it.pref.key] as? Int }.groupingBy { it }.eachCount()
        val out = LinkedHashMap<String, Int>()
        for ((name, places) in ROLES) for (p in places) { val c = settings[p.key] as? Int ?: continue; if (Color.alpha(c) > 0 && (used[c] ?: 0) > 1 && c !in out.values) { out[name] = c; break } }
        return out
    }
    private val ROLES: List<Pair<String, List<Pref<Int>>>> = listOf(
        "paper" to listOf(P.drawerColor, P.nightColor, P.searchColor), "card" to listOf(P.searchBarColor, P.popupColor), "window" to listOf(P.folderBackground), "field" to listOf(P.drawerSearchColor),
        "ink" to listOf(P.drawerCell.labelColor, P.folderCell.labelColor), "homeInk" to listOf(P.desktopCell.labelColor, P.dockCell.labelColor), "tile" to listOf(P.iconTile), "glyph" to listOf(P.iconGlyph),
        "folder" to listOf(P.folderIconColor), "badge" to listOf(P.badgeColor), "dots" to listOf(P.indicatorColor), "dock" to listOf(P.dockColor),
    )
    private fun written(pkg: String, pack: Pack?): Any = if (pkg.isEmpty()) NONE else JSONObject().put("package", pkg).apply { pack?.takeIf { it.pkg == pkg && it.name != pkg }?.let { put("name", it.name) } }
    private fun written(w: Word, v: Any): Any = when {
        w.kind == Kind.COLOR || w.kind == Kind.AUTO -> if (w.kind == Kind.AUTO && v == 0) "auto" else hex(v as Int)
        w.kind == Kind.TIME -> (v as Int).let { "%02d:%02d".format(Locale.ROOT, it / 60, it % 60) }
        w.kind == Kind.NAMES -> JSONArray((v as Set<*>).map { byKey[it]?.full ?: it }.sortedBy { "$it" })
        v is Set<*> -> JSONArray(v.map { low("$it") }.sorted())
        v is String && w.shouts -> low(v)
        else -> v
    }
    fun hex(c: Int) = if (Color.alpha(c) == 255) "#%06X".format(Locale.ROOT, c and 0xFFFFFF) else "#%08X".format(Locale.ROOT, c)

    /** Mira's own words are in capitals. A font is called as Android calls it, and a shape of the user's own is a formula. */
    private val Word.shouts get() = (pref.default as? String)?.let { d -> d.isNotEmpty() && d.none { it.isLowerCase() } } == true
    private val PLAIN = Regex("[A-Z][A-Z0-9_]*")
    private fun low(s: String) = plainer[s] ?: if (PLAIN.matches(s)) s.lowercase(Locale.ROOT).replace('_', '-') else s
    fun high(s: String) = clear[s] ?: s.uppercase(Locale.ROOT).replace('-', '_').takeIf(PLAIN::matches) ?: s

    // ---- Reading --------------------------------------------------------------------------------------------------

    /** The settings in [look], by Mira's own names. Whatever cannot be used goes to [unknown], so that the user hears of it. */
    fun read(look: JSONObject, palette: Map<String, Int>, unknown: MutableCollection<String>): Map<String, Any> {
        val out = HashMap<String, Any>()
        for (g in look.keys()) {
            val group = look.optJSONObject(g); if (group == null) { unknown += g; continue }
            for (n in group.keys()) {
                val w = byName["$g.$n"]; val said = group.get(n)
                if (w == null) { unknown += like("$g.$n", byName.keys); continue }
                val v = if (w.pref === P.iconPack) pack(said)?.pkg else value(w, said, palette)
                if (v != null) out[w.pref.key] = v else unknown += "$g.$n: " + (choices(w)?.let { like("$said", it) } ?: "$said")
            }
        }
        return out
    }

    /**
     * What a theme says about itself, such as its name: a text, or one for each language. Of those, the one for the phone's language, or else English,
     * or else the first.
     */
    fun text(c: Context, o: JSONObject, key: String): String {
        val all = o.optJSONObject(key) ?: return o.optString(key); val by = all.keys().asSequence().associateBy { it.replace('_', '-').lowercase(Locale.ROOT) }; val wanted = c.resources.configuration.locales
        val names = (0 until wanted.size()).map(wanted::get).flatMap { l -> listOf(l.toLanguageTag(), "${l.toLanguageTag().split('-').first()}-${l.country}", "${l.toLanguageTag().split('-').first()}-${l.script}", l.toLanguageTag().split('-').first()) } + "en"
        return (names.firstNotNullOfOrNull { by[it.lowercase(Locale.ROOT)] } ?: all.keys().asSequence().firstOrNull())?.let(all::optString).orEmpty()
    }
    /** The same on every phone. */
    fun plain(o: JSONObject, key: String): String = o.optJSONObject(key)?.let { all -> all.optString("en").ifEmpty { all.keys().asSequence().firstOrNull()?.let(all::optString).orEmpty() } } ?: o.optString(key)
    /** Another text there. If it is the one that is shown already, those in other languages stay, too. */
    fun say(c: Context, o: JSONObject, key: String, new: String) { if (new != text(c, o, key)) o.put(key, new) }

    /** [s], and what was probably meant by it if that is only a letter or two away. */
    fun like(s: String, known: Collection<String>): String {
        fun far(a: String, b: String): Int {
            var row = IntArray(b.length + 1) { it }
            for (i in 1..a.length) { val next = IntArray(b.length + 1); next[0] = i; for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1].equals(b[j - 1], true)) 0 else 1); row = next }
            return row[b.length]
        }
        if (s.length > 60) return s
        return known.map { it to far(s, it) }.minByOrNull { it.second }?.takeIf { it.second <= 2 && it.second < it.first.length / 2 }?.let { "$s (${it.first}?)" } ?: s
    }

    /** Which icon pack is meant. One without a package is none. */
    fun pack(v: Any?): Pack? = when (v) {
        NONE -> Pack("", "")
        is String -> v.takeIf(PACKAGE::matches)?.let { Pack(it, it) }
        is JSONObject -> v.optString("package").takeIf(PACKAGE::matches)?.let { Pack(it, v.optString("name").ifEmpty { it }) }
        else -> null
    }
    private const val NONE = "none"
    private val PACKAGE = Regex("[a-zA-Z]\\w*(\\.\\w+)+")

    private fun value(w: Word, v: Any, palette: Map<String, Int>): Any? = when {
        w.kind == Kind.COLOR || w.kind == Kind.AUTO -> if (w.kind == Kind.AUTO && v == "auto") 0 else color("$v", palette)
        w.kind == Kind.TIME -> CLOCK.matchEntire("$v")?.destructured?.let { (h, m) -> h.toInt() * 60 + m.toInt() }
        w.kind == Kind.NAMES -> (v as? JSONArray)?.texts()?.mapNotNull { byName[it]?.pref?.key }?.toSet()
        w.pref.default is Set<*> -> (v as? JSONArray)?.texts()?.map(::high)?.toSet()?.takeIf { s -> choices[w.pref]?.containsAll(s) != false }
        w.pref.default is String -> (v as? String)?.let { if (w.shouts) high(it) else it }?.takeIf { s -> choices[w.pref]?.contains(s) != false }
        w.pref.default is Boolean -> v as? Boolean
        else -> (v as? Number)?.toInt()
    }
    private fun JSONArray.texts() = (0 until length()).map { "${get(it)}" }
    private val CLOCK = Regex("([01]\\d|2[0-3]):([0-5]\\d)")
    private val HEX = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")
    private val NAMED = Regex("\\$([\\w-]+)(?: (\\d{1,3})%)?")

    /** `#RRGGBB`, `#AARRGGBB`, or a colour of the palette, as in `$paper` or, for one that lets something through, `$paper 60%`. */
    fun color(s: String, palette: Map<String, Int> = emptyMap()): Int? = if (HEX.matches(s)) Color.parseColor(s) else NAMED.matchEntire(s)?.destructured?.let { (name, share) ->
        palette[name]?.let { c -> if (share.isEmpty()) c else (Color.alpha(c) * share.toInt().coerceAtMost(100) / 100 shl 24) or (c and 0xFFFFFF) }
    }
}

/** An icon pack that a theme is made for. Without a package: none, whatever the user has. */
class Pack(val pkg: String, val name: String)
