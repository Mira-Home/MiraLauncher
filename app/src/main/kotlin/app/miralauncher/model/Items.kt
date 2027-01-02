package app.miralauncher.model

import android.content.ComponentName

enum class ItemType { ITEM, FOLDER, WIDGET, SEARCH_BAR }

/** Containers. Positive values are the id of the folder an item sits in. */
object Box {
    const val DESKTOP = -100L
    const val DOCK = -101L
    /** Contents of drawer group g live in container -200 - g. */
    fun group(id: Long) = -200L - id
    fun groupId(container: Long): Long? = if (container <= -200) -200 - container else null
}

/** A place on a page. */
class Seat(val screen: Int, val x: Float, val y: Float, val w: Float, val h: Float) {
    fun on(page: Int) = Seat(page, x, y, w, h)
    override fun toString() = "$screen,$x,$y,$w,$h"

    companion object {
        fun read(s: String?): Seat? = s?.split(",")?.takeIf { it.size == 5 }?.let { f ->
            val n = f.drop(1).mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
            if (n.size == 4) f[0].toIntOrNull()?.let { Seat(it, n[0], n[1], n[2], n[3]) } else null
        }
    }
}

/** One thing placed on the desktop, dock, or in a folder. Coordinates may be fractional (subgrid). */
data class Item(
    var id: Long = 0,
    var type: ItemType = ItemType.ITEM,
    var container: Long = Box.DESKTOP,
    var screen: Int = 0,
    var x: Float = 0f,
    var y: Float = 0f,
    var w: Float = 1f,
    var h: Float = 1f,
    var rank: Int = 0,
    var title: String = "",
    var customTitle: Boolean = false,
    var target: Launchable? = null,
    var icon: ByteArray? = null,
    /** True if [icon] was chosen by the user, rather than being a fallback for a missing app. */
    var customIcon: Boolean = false,
    var swipeUp: Launchable? = null,
    var swipeDown: Launchable? = null,
    /** For folders: tap opens the first app, swipe opens the folder. */
    var swipeToOpen: Boolean = false,
    var widgetId: Int = -1,
    var provider: ComponentName? = null,
    var profile: Long = -1,
    /**
     * For folders: where the contents really live, which lets one folder appear in any number of places.
     * 0 is this item itself, a positive value the id of another home folder, a negative value drawer group -link.
     */
    var link: Long = 0,
    /** For widgets: what this one looks like, as [P.widgetStyle] has it for all. Null for the same as those. */
    var look: String? = null,
    /** Its place on the page while the phone is held the other way, if landscape has a grid of its own. */
    var side: Seat? = null,
    /** For folders: what is in it goes by name. The order it was put in by hand is kept for when that is turned off. */
    var sorted: Boolean = false,
) {
    /** Is as [o] from now on, and yet the same thing. */
    fun become(o: Item) {
        type = o.type; container = o.container; screen = o.screen; x = o.x; y = o.y; w = o.w; h = o.h; rank = o.rank; title = o.title
        customTitle = o.customTitle; target = o.target; icon = o.icon; customIcon = o.customIcon; swipeUp = o.swipeUp
        swipeDown = o.swipeDown; swipeToOpen = o.swipeToOpen; widgetId = o.widgetId; provider = o.provider; profile = o.profile
        link = o.link; look = o.look; side = o.side; sorted = o.sorted
    }

    /** What it takes up on the page now. Setting it moves it there. */
    var seat: Seat
        get() = Seat(screen, x, y, w, h)
        set(s) { screen = s.screen; x = s.x; y = s.y; w = s.w; h = s.h }

    fun overlaps(ox: Float, oy: Float, ow: Float, oh: Float) =
        x < ox + ow - EPS && ox < x + w - EPS && y < oy + oh - EPS && oy < y + h - EPS

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)

    private companion object { const val EPS = 0.01f }
}

enum class GroupType { ALL_APPS, TAB, FOLDER }

/**
 * A drawer tab or drawer folder. [apps] lists its contents in order: `component#profile` keys for apps,
 * and `folder:<id>` for folders inside it. Any app or folder may be in any number of groups.
 */
data class Group(
    var id: Long,
    var title: String,
    var type: GroupType,
    var order: Int = 0,
    var hideFromAll: Boolean = false,
    var apps: List<String> = emptyList(),
    /** What the user chose to see in place of a preview of what is inside. */
    var icon: ByteArray? = null,
    /** For folders, as [Item.sorted]. */
    var sorted: Boolean = false,
) {
    val ref get() = ref(id)
    val subfolders get() = apps.mapNotNull(::refId)

    companion object {
        private const val PREFIX = "folder:"
        fun ref(id: Long) = "$PREFIX$id"
        fun refId(s: String): Long? = if (s.startsWith(PREFIX)) s.removePrefix(PREFIX).toLongOrNull() else null
        /** [apps] with those that are [shown] in this order. All others, such as an app that is not installed right now, keep their places. */
        fun arranged(apps: List<String>, shown: List<String>): List<String> { val all = (apps + shown).distinct(); val set = shown.toSet(); val next = shown.distinct().iterator(); return all.map { if (it in set) next.next() else it } }
    }
}

/** Questions about how drawer groups nest. Every walk here ends even if the data contains a loop. */
class GroupTree(groups: Collection<Group>) {
    private val byId = groups.associateBy { it.id }
    operator fun get(id: Long) = byId[id]

    /** [id] and every folder below it. */
    fun below(id: Long): Set<Long> {
        val seen = LinkedHashSet<Long>()
        fun walk(i: Long) { if (seen.add(i)) byId[i]?.subfolders?.forEach(::walk) }
        walk(id)
        return seen
    }

    /** True if putting [child] inside [parent] would make a folder contain itself. */
    fun wouldLoop(parent: Long, child: Long) = parent in below(child)

    /**
     * Folders that sit in no other folder, nor in a tab that hides its contents from the rest, and so belong at the top level of the drawer.
     * Those in [keep] are there anyway, and those in [away] are not, as long as they can be found somewhere else. Those in [hide] never are.
     */
    fun top(keep: Set<String> = emptySet(), away: Set<String> = emptySet(), hide: Set<String> = emptySet()): List<Group> {
        val held = byId.values.flatMap { it.subfolders }.toSet()
        val inside = byId.values.filter { it.type == GroupType.FOLDER || it.hideFromAll }.flatMap { it.subfolders }.toSet()
        return byId.values.filter { it.type == GroupType.FOLDER && it.ref !in hide && (it.ref in keep || it.id !in inside && !(it.ref in away && it.id in held)) }.sortedBy { it.order }
    }

    /**
     * Apps left out of the main list because a folder or tab holds them. Each group decides for its own apps only: a folder that
     * keeps them in the list may well sit inside one that does not.
     */
    fun hiddenFromMain(): Set<String> = byId.values.filter { it.hideFromAll }.flatMap { it.apps }.filter { Group.refId(it) == null }.toSet()

    /** Every app in [id] at any depth, once each. */
    fun appsIn(id: Long): List<String> = below(id).flatMap { byId[it]?.apps.orEmpty() }.filter { Group.refId(it) == null }.distinct()

    companion object {
        /** Drops references to missing folders and breaks loops, so that no folder can become unreachable. */
        fun repair(groups: List<Group>): Int {
            val ids = groups.filter { it.type == GroupType.FOLDER }.map { it.id }.toSet()
            var dropped = 0
            for (g in groups) for (r in g.apps) {
                val child = Group.refId(r) ?: continue
                if (child !in ids || GroupTree(groups).wouldLoop(g.id, child)) { g.apps = g.apps - r; dropped++ }
            }
            return dropped
        }
    }
}

/** User overrides for an app everywhere it is shown. */
data class AppOverride(val key: String, val title: String?, val icon: ByteArray?) {
    /** Not a choice of the user's, but what a backup knew about an app that is not installed. Gives way to the app itself. */
    val remembered get() = key.startsWith("?")
    companion object { fun memory(pkg: String) = "?$pkg" }
}

/** A complete, self-contained launcher state: what backup, restore and import all exchange. */
class Snapshot(
    val items: List<Item>,
    val groups: List<Group>,
    val hidden: Set<String>,
    val overrides: List<AppOverride>,
    val prefs: Map<String, Any>,
) {
    fun with(prefs: Map<String, Any>) = Snapshot(items, groups, hidden, overrides, prefs)
}

/** Free-cell search shared by drag and drop, the widget picker and the importer. */
object Grid {
    fun isFree(items: Collection<Item>, x: Float, y: Float, w: Float, h: Float, cols: Int, rows: Int, ignore: Item? = null) =
        x >= 0 && y >= 0 && x + w <= cols + 0.01f && y + h <= rows + 0.01f &&
            items.none { it !== ignore && it.overlaps(x, y, w, h) }

    /**
     * New places for the items in the way of something at ([x], [y]): empty if nothing is, null if they cannot all fit.
     * Items are pushed in whichever direction moves them least; failing that, each takes the nearest free space.
     */
    fun makeRoom(items: Collection<Item>, x: Float, y: Float, w: Float, h: Float, cols: Int, rows: Int, step: Float = 1f): Map<Item, Pair<Float, Float>>? {
        if (x < 0 || y < 0 || x + w > cols + 0.01f || y + h > rows + 0.01f) return null
        if (items.none { it.overlaps(x, y, w, h) }) return emptyMap()

        fun push(dx: Int, dy: Int): Map<Item, Pair<Float, Float>>? {
            val at = HashMap<Item, Pair<Float, Float>>()
            fun shove(by: Item?, bx: Float, by0: Float, bw: Float, bh: Float): Boolean = items.all { i ->
                val (ix, iy) = at[i] ?: (i.x to i.y)
                if (i === by || !i.copy(x = ix, y = iy).overlaps(bx, by0, bw, bh)) return@all true
                val nx = when { dx > 0 -> bx + bw; dx < 0 -> bx - i.w; else -> ix }
                val ny = when { dy > 0 -> by0 + bh; dy < 0 -> by0 - i.h; else -> iy }
                if (nx < 0 || ny < 0 || nx + i.w > cols + 0.01f || ny + i.h > rows + 0.01f) return@all false
                at[i] = nx to ny
                shove(i, nx, ny, i.w, i.h)
            }
            return at.takeIf { shove(null, x, y, w, h) }
        }

        val pushed = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).mapNotNull { (dx, dy) -> push(dx, dy) }
            .minByOrNull { m -> m.entries.sumOf { (i, p) -> (1 + kotlin.math.abs(p.first - i.x) + kotlin.math.abs(p.second - i.y)).toDouble() * i.w * i.h } }
        if (pushed != null) return pushed

        val (out, stay) = items.partition { it.overlaps(x, y, w, h) }
        val solid = (stay + Item(x = x, y = y, w = w, h = h)).toMutableList()
        return out.sortedByDescending { it.w * it.h }.associateWith { i ->
            val p = nearest(solid, i.w, i.h, cols, rows, i.x, i.y, step) ?: return null
            solid += i.copy(x = p.first, y = p.second)
            p
        }
    }

    /** Nearest free top-left cell to ([nx], [ny]), or null when the page is full. */
    fun nearest(
        items: Collection<Item>, w: Float, h: Float, cols: Int, rows: Int,
        nx: Float = 0f, ny: Float = 0f, step: Float = 1f, ignore: Item? = null,
    ): Pair<Float, Float>? {
        var best: Pair<Float, Float>? = null
        var bestD = Float.MAX_VALUE
        var y = 0f
        while (y + h <= rows + 0.01f) {
            var x = 0f
            while (x + w <= cols + 0.01f) {
                val d = (x - nx) * (x - nx) + (y - ny) * (y - ny)
                if (d < bestD && isFree(items, x, y, w, h, cols, rows, ignore)) { best = x to y; bestD = d }
                x += step
            }
            y += step
        }
        return best
    }
}
