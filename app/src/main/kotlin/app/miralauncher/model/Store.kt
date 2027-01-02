package app.miralauncher.model

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.miralauncher.R
import app.miralauncher.str
import java.io.IOException
import kotlin.math.ceil

/** In-memory launcher state, written through to SQLite. Main thread only. */
class Store(private val context: Context, name: String? = "mira.db") {
    private val helper = object : SQLiteOpenHelper(context, name, null, 5) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE items (id INTEGER PRIMARY KEY, type TEXT NOT NULL, container INTEGER NOT NULL, screen INTEGER NOT NULL, " +
                    "x REAL NOT NULL, y REAL NOT NULL, w REAL NOT NULL, h REAL NOT NULL, rank INTEGER NOT NULL, title TEXT NOT NULL, " +
                    "customTitle INTEGER NOT NULL, target TEXT, icon BLOB, customIcon INTEGER NOT NULL, swipeUp TEXT, swipeDown TEXT, " +
                    "swipeToOpen INTEGER NOT NULL, widgetId INTEGER NOT NULL, provider TEXT, profile INTEGER NOT NULL, link INTEGER NOT NULL, side TEXT, look TEXT, sorted INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL("CREATE TABLE groups (id INTEGER PRIMARY KEY, title TEXT NOT NULL, type TEXT NOT NULL, ord INTEGER NOT NULL, hideFromAll INTEGER NOT NULL, apps TEXT NOT NULL, icon BLOB, sorted INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE hidden (app TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE overrides (app TEXT PRIMARY KEY, title TEXT, icon BLOB)")
            db.execSQL("CREATE TABLE usage (app TEXT PRIMARY KEY, count INTEGER NOT NULL, last INTEGER NOT NULL)")
        }

        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
            if (old < 2) db.execSQL("ALTER TABLE groups ADD COLUMN icon BLOB")
            if (old < 3) db.execSQL("ALTER TABLE items ADD COLUMN side TEXT")
            if (old < 4) db.execSQL("ALTER TABLE items ADD COLUMN look TEXT")
            if (old < 5) for (t in listOf("items", "groups")) db.execSQL("ALTER TABLE $t ADD COLUMN sorted INTEGER NOT NULL DEFAULT 0")
        }
    }
    private val db get() = helper.writableDatabase

    class Usage(var count: Int, var last: Long)

    val items = ArrayList<Item>()
    val groups = ArrayList<Group>()
    val hidden = HashSet<String>()
    /** Also read while icons are drawn, away from the main thread. */
    val overrides = java.util.concurrent.ConcurrentHashMap<String, AppOverride>()
    /** Called after every change to the layout. */
    var onEdit: () -> Unit = {}
    val usage = HashMap<String, Usage>()

    init { load() }

    /** A place that can be shown. Files from elsewhere can say anything. */
    private fun sane(s: Seat): Seat {
        fun n(v: Float, least: Float) = if (v.isFinite()) v.coerceIn(least, 100f) else least
        return Seat(s.screen.coerceIn(0, MAX_PAGES - 1), n(s.x, 0f), n(s.y, 0f), n(s.w, .5f), n(s.h, .5f))
    }

    /** Leaves nothing that is nowhere, and no folder that contains itself, which would have no end when it is drawn. */
    private fun repair() {
        val home = items.filter { it.type == ItemType.FOLDER && it.link == 0L }.mapTo(HashSet()) { it.id }; val drawer = groups.mapTo(HashSet()) { -it.id }
        items.filter { it.container > 0 && it.container !in home }.forEach { it.container = Box.DESKTOP; save(it) }
        // Restoring only part of a backup can leave links to folders that no longer exist.
        items.filter { it.link > 0 && it.link !in home || it.link < 0 && it.link !in drawer }.forEach(::delete)
        for (f in items.filter { it.type == ItemType.FOLDER && it.container > 0 }) if (parent(f)?.let { wouldLoop(f, it) } == true) { if (f.link != 0L) delete(f) else { f.container = Box.DESKTOP; save(f) } }
        if (GroupTree.repair(groups) > 0) groups.toList().forEach(::save)
    }

    private fun load() {
        // What is on the screen stays there, as it is still the same thing.
        val have = items.associateBy { it.id }
        turned = false; items.clear(); groups.clear(); hidden.clear(); overrides.clear(); usage.clear()
        db.query("items", null, null, null, null, null, null).use { c ->
            while (c.moveToNext()) items += Item(
                id = c.long("id"), type = ItemType.valueOf(c.str("type")!!), container = c.long("container"),
                screen = c.int("screen"), x = c.float("x"), y = c.float("y"), w = c.float("w"), h = c.float("h"),
                rank = c.int("rank"), title = c.str("title")!!, customTitle = c.int("customTitle") != 0,
                target = Launchable.parse(c.str("target")), icon = c.getBlob(c.getColumnIndexOrThrow("icon")),
                customIcon = c.int("customIcon") != 0, swipeUp = Launchable.parse(c.str("swipeUp")),
                swipeDown = Launchable.parse(c.str("swipeDown")), swipeToOpen = c.int("swipeToOpen") != 0,
                widgetId = c.int("widgetId"), provider = c.str("provider")?.let(ComponentName::unflattenFromString),
                profile = c.long("profile"), link = c.long("link"), look = c.str("look"), side = Seat.read(c.str("side"))?.let(::sane), sorted = c.int("sorted") != 0,
            ).let { i -> have[i.id]?.apply { become(i) } ?: i }.apply { seat = sane(seat) }
        }
        db.query("groups", null, null, null, null, null, "ord").use { c ->
            while (c.moveToNext()) groups += Group(
                c.long("id"), c.str("title")!!, GroupType.valueOf(c.str("type")!!), c.int("ord"), c.int("hideFromAll") != 0,
                c.str("apps")!!.split('\n').filter(String::isNotEmpty), c.getBlob(c.getColumnIndexOrThrow("icon")), c.int("sorted") != 0,
            )
        }
        db.query("hidden", null, null, null, null, null, null).use { c -> while (c.moveToNext()) hidden += c.getString(0) }
        db.query("overrides", null, null, null, null, null, null).use { c ->
            while (c.moveToNext()) c.getString(0).let { overrides[it] = AppOverride(it, c.getString(1), c.getBlob(2)) }
        }
        db.query("usage", null, null, null, null, null, null).use { c ->
            while (c.moveToNext()) usage[c.getString(0)] = Usage(c.getInt(1), c.getLong(2))
        }
        repair()
    }

    /** Things are in their places for landscape, which has a grid of its own. On disk and in backups, the upright ones come first all the same. */
    var turned = false; private set
    private var grid: Prefs? = null
    fun cols(p: Prefs, side: Boolean = turned) = if (side) p[P.sideCols].takeIf { it > 0 } ?: roomy(p) else p[P.desktopCols]
    fun rows(p: Prefs, side: Boolean = turned) = if (side) p[P.sideRows].takeIf { it > 0 } ?: SIDE_ROWS else p[P.desktopRows]
    /** Columns that give a page as many cells as it has upright. */
    fun roomy(p: Prefs) = ((p[P.desktopCols] * p[P.desktopRows] + SIDE_ROWS - 1) / SIDE_ROWS).coerceIn(7, 12)
    /** With fewer cells in landscape, there can be more pages. */
    fun pages(p: Prefs) = maxOf(1, p[P.pageCount], (inBox(Box.DESKTOP).maxOfOrNull { it.screen } ?: 0) + 1)

    /** Puts everything in its place for the way the phone is held now. What has none yet gets one near where it was. True if anything changed. */
    fun turn(on: Boolean, p: Prefs): Boolean {
        grid = p
        if (on == turned) return false
        val all = inBox(Box.DESKTOP); val new = all.filter { it.side == null }
        turned = on
        for (i in all) { val now = i.seat; i.side?.let { i.seat = it }; i.side = now }
        val there = all.filter { it.side != null && new.none { n -> n === it } }.toMutableList()
        for (i in new.sortedWith(compareBy({ -it.w * it.h }, { it.screen }, { it.y }, { it.x }))) { i.seat = other(i.seat, on, p) { page -> there.filter { it.screen == page } }; there += i; save(i) }
        return true
    }

    /** The place on the grid for landscape, or the upright one, that is most like [s] on the other: as far across and down the page. */
    private fun other(s: Seat, side: Boolean, p: Prefs, on: (Int) -> List<Item>): Seat {
        val cols = cols(p, side); val rows = rows(p, side); val fromCols = cols(p, !side); val fromRows = rows(p, !side)
        val w = if (s.w >= fromCols) cols.toFloat() else minOf(s.w, cols.toFloat()); val h = minOf(s.h, rows.toFloat())
        fun across(at: Float, size: Float, from: Int, to: Int, now: Float) = if (from - size <= 0) 0f else at / (from - size) * (to - now)
        var page = s.screen; var near = true
        while (true) {
            Grid.nearest(on(page), w, h, cols, rows, if (near) across(s.x, s.w, fromCols, cols, w) else 0f, if (near) across(s.y, s.h, fromRows, rows, h) else 0f, if (p[P.subgrid]) .5f else 1f)
                ?.let { return Seat(page, it.first, it.second, w, h) }
            page++; near = false
        }
    }

    fun inBox(container: Long, screen: Int? = null) =
        items.filter { it.container == container && (screen == null || it.screen == screen) }

    /** The folder that owns the contents shown by [folder]. A link to a drawer folder is its own owner. */
    fun owner(folder: Item): Item = if (folder.link > 0) items.firstOrNull { it.id == folder.link } ?: folder else folder

    fun folderItems(folder: Item) = if (folder.link < 0) emptyList() else inBox(owner(folder).id).sortedBy { it.rank }

    private fun links(folder: Item) = items.filter { it.link == folder.id }

    fun save(item: Item) {
        if (item.id == 0L) item.id = (items.maxOfOrNull { it.id } ?: 0) + 1
        if (items.none { it === item }) items += item
        // A place for the other way round belongs to things on a page. What is new in landscape gets its upright place at once.
        if (item.container != Box.DESKTOP) item.side = null
        else if (turned && item.side == null) item.side = other(item.seat, false, grid!!) { page -> inBox(Box.DESKTOP).filter { it !== item && it.side?.screen == page }.map { i -> i.copy().apply { seat = i.side!! } } }
        db.insertWithOnConflict("items", null, values(item), SQLiteDatabase.CONFLICT_REPLACE)
        onEdit()
    }

    fun delete(item: Item) {
        if (item.type == ItemType.FOLDER && item.link == 0L) {
            // Still shown elsewhere: another place takes over the contents. Otherwise they go too.
            // A link inside the folder itself disappears with it, so it cannot take over.
            val heir = links(item).firstOrNull { l -> !isInside(l, item) }
            if (heir != null) {
                heir.link = 0; heir.title = item.title; heir.customTitle = item.customTitle; heir.icon = item.icon; heir.customIcon = item.customIcon
                heir.swipeUp = item.swipeUp; heir.swipeDown = item.swipeDown; heir.swipeToOpen = item.swipeToOpen; heir.sorted = item.sorted
                inBox(item.id).forEach { it.container = heir.id; save(it) }
                links(item).forEach { it.link = heir.id; save(it) }
                save(heir)
            } else {
                inBox(item.id).forEach(::delete)
                links(item).forEach(::delete)
            }
        }
        items.removeAll { it === item }
        db.delete("items", "id=?", arrayOf(item.id.toString()))
        onEdit()
    }

    /** Puts [item] on the first page from [from] onwards that has room, adding a page if they are all full. */
    fun place(item: Item, p: Prefs, from: Int = 0) {
        item.w = minOf(item.w, cols(p).toFloat()); item.h = minOf(item.h, rows(p).toFloat())
        var page = from
        while (true) {
            val at = Grid.nearest(inBox(Box.DESKTOP, page), item.w, item.h, cols(p), rows(p))
            if (at != null) { item.container = Box.DESKTOP; item.screen = page; item.x = at.first; item.y = at.second; break }
            page++
        }
        if (page >= p[P.pageCount] && !turned) p[P.pageCount] = page + 1
        save(item)
    }

    /**
     * Gives up empty columns ([across]) or rows of a page that reaches further than [room], so that all on it keeps its order. What takes up more
     * than all the room gets smaller by them. True if anything moved.
     */
    private fun closeUp(page: Int, across: Boolean, room: Int): Boolean {
        val all = inBox(Box.DESKTOP, page); var moved = false
        fun from(i: Item) = if (across) i.x else i.y
        fun size(i: Item) = if (across) i.w else i.h
        fun end(i: Item) = from(i) + size(i)
        while (all.any { end(it) > room + .01f }) {
            // The last empty one, so that as little as possible moves.
            val gap = (all.maxOf { ceil(end(it) - .01f) }.toInt() - 1 downTo 0).firstOrNull { n -> all.none { size(it) <= room && from(it) < n + .99f && end(it) > n + .01f } } ?: break
            for (i in all.filter { end(it) > gap + .01f }) {
                if (from(i) > gap + .99f) { if (across) i.x -= 1 else i.y -= 1 } else if (across) i.w -= 1 else i.h -= 1
                save(i)
            }
            moved = true
        }
        return moved
    }

    /**
     * Brings back what a smaller grid or dock left outside, where it could be neither seen nor reached. Empty rows and columns go first. What then
     * still does not fit moves to the nearest free place on its page, or else on a later one. True if anything had to move.
     */
    fun gather(p: Prefs): Boolean {
        val cols = cols(p); val rows = rows(p); val step = if (p[P.subgrid]) .5f else 1f
        val closed = items.filter { it.container == Box.DESKTOP }.map { it.screen }.distinct().map { closeUp(it, true, cols) or closeUp(it, false, rows) }.any { it }
        fun out(i: Item) = when (i.container) {
            Box.DESKTOP -> i.x + i.w > cols + .01f || i.y + i.h > rows + .01f
            Box.DOCK -> i.x >= p[P.dockCols] || i.screen >= p[P.dockPages]
            else -> false
        }
        val outside = items.filter(::out)
        // Until it has its new place, one of them must not stand in the way of another.
        val kept = items.filter { i -> outside.none { it === i } }.toMutableList()
        // Whoever finds the place just inside empty takes it, before another has to look further.
        fun beside(i: Item) = kept.none { it.container == i.container && it.screen == i.screen && it.overlaps(minOf(i.x, cols - i.w), minOf(i.y, rows - i.h), i.w, i.h) }
        val lost = outside.sortedWith(compareBy({ -it.w * it.h }, { !beside(it) }, { it.screen }, { it.y }, { it.x }))
        fun on(box: Long, page: Int) = kept.filter { it.container == box && it.screen == page }
        for (i in lost) {
            if (i.container == Box.DOCK) (0 until p[P.dockPages]).firstNotNullOfOrNull { s -> Grid.nearest(on(Box.DOCK, s), 1f, 1f, p[P.dockCols], 1, i.x)?.let { s to it } }
                ?.let { (s, at) -> i.screen = s; i.x = at.first; i.y = 0f; kept += i; save(i) }
            if (i in kept) continue
            i.w = minOf(i.w, cols.toFloat()); i.h = minOf(i.h, rows.toFloat())
            var page = if (i.container == Box.DOCK) 0 else i.screen; var near = i.container == Box.DESKTOP
            while (true) {
                val at = Grid.nearest(on(Box.DESKTOP, page), i.w, i.h, cols, rows, if (near) minOf(i.x, cols - i.w) else 0f, if (near) minOf(i.y, rows - i.h) else 0f, step)
                if (at != null) { i.container = Box.DESKTOP; i.screen = page; i.x = at.first; i.y = at.second; break }
                page++; near = false
            }
            if (page >= p[P.pageCount] && !turned) p[P.pageCount] = page + 1
            kept += i; save(i)
        }
        return closed || lost.isNotEmpty()
    }

    /** The folder [item] sits in, or null when it is directly on the desktop or dock. */
    fun parent(item: Item): Item? = items.firstOrNull { it.type == ItemType.FOLDER && it.id == item.container }

    private fun isInside(x: Item, folder: Item): Boolean = generateSequence(parent(x), ::parent).take(items.size + 1).any { it === folder }

    /** True if putting [item] in [into] would make a folder contain itself, directly or through a link. */
    fun wouldLoop(item: Item, into: Item): Boolean {
        if (item.type != ItemType.FOLDER) return false
        val goal = owner(into).id
        val seen = HashSet<Long>()
        fun reaches(f: Item): Boolean = owner(f).let { o -> o.id == goal || seen.add(o.id) && folderItems(o).any { it.type == ItemType.FOLDER && reaches(it) } }
        return reaches(item)
    }

    /** The home folders that show [folder], whether as the original or a link. */
    fun placesOf(folder: Item): List<Item> = owner(folder).let { o -> items.filter { it === o || it.link == o.id } }

    /** What took the place of a folder that it was the last one in, with that folder and where it was in there. Only until it is shown. */
    val left = HashMap<Item, Pair<Item, Int>>()

    /** Renumbers folder contents, and dissolves a home folder left with fewer than two items. */
    fun tidyFolder(folder: Item) {
        if (folder.link != 0L || links(folder).isNotEmpty()) return
        val inside = folderItems(folder)
        if (inside.size > 1) {
            inside.forEachIndexed { i, it -> if (it.rank != i) { it.rank = i; save(it) } }
            return
        }
        inside.firstOrNull()?.let {
            left[it] = folder to it.rank
            it.container = folder.container; it.screen = folder.screen; it.x = folder.x; it.y = folder.y; it.rank = folder.rank; it.side = folder.side
            save(it)
        }
        delete(folder)
    }

    fun save(group: Group) {
        if (group.id == 0L) group.id = (groups.maxOfOrNull { it.id } ?: 0) + 1
        if (groups.none { it === group }) groups += group
        groups.sortBy { it.order }
        db.insertWithOnConflict("groups", null, values(group), SQLiteDatabase.CONFLICT_REPLACE)
        onEdit()
    }

    fun delete(group: Group) {
        groups.removeAll { it === group }
        val links = items.filter { it.link == -group.id }; val around = links.mapNotNull(::parent)
        links.forEach(::delete); around.forEach { f -> if (items.any { it === f }) tidyFolder(f) }
        groups.filter { group.ref in it.apps }.forEach { it.apps = it.apps - group.ref; save(it) }
        db.delete("groups", "id=?", arrayOf(group.id.toString()))
        onEdit()
    }

    fun setHidden(app: String, hide: Boolean) {
        if (hide) {
            hidden += app
            db.insertWithOnConflict("hidden", null, ContentValues().apply { put("app", app) }, SQLiteDatabase.CONFLICT_REPLACE)
        } else {
            hidden -= app
            db.delete("hidden", "app=?", arrayOf(app))
        }
        onEdit()
    }

    /** What to call an app that is not installed: its name in the backup it came from, or the best guess. */
    fun nameOf(pkg: String): String = overrides[AppOverride.memory(pkg)]?.title ?: app.miralauncher.apps.Names.guess(pkg)

    fun setOverride(o: AppOverride) {
        if (o.title == null && o.icon == null) {
            overrides -= o.key
            db.delete("overrides", "app=?", arrayOf(o.key))
        } else {
            overrides[o.key] = o
            db.insertWithOnConflict("overrides", null, values(o), SQLiteDatabase.CONFLICT_REPLACE)
        }
        onEdit()
    }

    /** An icon that came with a shortcut, such as a picture of whom to call, is not one that the user has chosen. */
    private fun chosen(i: Item) = i.customIcon && i.icon != null && (i.type == ItemType.FOLDER || i.target is Launchable.App || i.target is Launchable.Shortcut)
    private val AppOverride.chosen get() = icon != null && !remembered
    /** Whether anything has an icon of the user's choice. */
    val ownIcons get() = items.any(::chosen) || groups.any { it.icon != null } || overrides.values.any { it.chosen }

    /** Everything gets its usual icon again. What comes back undoes that. */
    fun resetIcons(): () -> Unit {
        val i = items.filter(::chosen).map { it to it.icon }; val g = groups.filter { it.icon != null }.map { it to it.icon }; val o = overrides.values.filter { it.chosen }
        i.forEach { (x, _) -> x.icon = null; x.customIcon = false; save(x) }; g.forEach { (x, _) -> x.icon = null; save(x) }; o.forEach { setOverride(it.copy(icon = null)) }
        return {
            i.forEach { (x, b) -> if (items.any { it === x }) { x.icon = b; x.customIcon = true; save(x) } }; g.forEach { (x, b) -> if (groups.any { it === x }) { x.icon = b; save(x) } }
            o.forEach { setOverride(it.copy(title = overrides[it.key]?.title ?: it.title)) }
        }
    }

    /** What was kept for the start screens [from] now belongs to [to]. What the user has chosen for that one already comes first. */
    fun move(from: List<String>, to: String) {
        db.beginTransaction()
        try {
            val old = from.mapNotNull { overrides[it] }; val now = overrides[to]
            if (old.isNotEmpty()) {
                from.forEach { setOverride(AppOverride(it, null, null)) }
                if (now == null) setOverride(AppOverride(to, old.firstNotNullOfOrNull { it.title }, old.firstNotNullOfOrNull { it.icon }))
            }
            if (from.any(hidden::contains)) { from.forEach { setHidden(it, false) }; setHidden(to, true) }
            val used = from.mapNotNull { usage.remove(it) }
            if (used.isNotEmpty()) {
                val all = used + listOfNotNull(usage[to])
                from.forEach { db.delete("usage", "app=?", arrayOf(it)) }
                keep(to, Usage(all.sumOf { it.count }, all.maxOf { it.last }))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun recordLaunch(app: String) {
        val u = usage.getOrPut(app) { Usage(0, 0) }
        u.count++; u.last = System.currentTimeMillis(); keep(app, u)
    }
    private fun keep(app: String, u: Usage) {
        usage[app] = u
        db.insertWithOnConflict("usage", null, ContentValues().apply {
            put("app", app); put("count", u.count); put("last", u.last)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** The numbers of all widgets, on the home screen and on cards. */
    fun widgetIds(prefs: Prefs): Set<Int> = (items.filter { it.type == ItemType.WIDGET }.map { it.widgetId } + Card.read(prefs[P.cards]).map { it.widgetId }).filterTo(HashSet()) { it >= 0 }

    fun snapshot(prefs: Prefs) =
        Snapshot(items.map { i -> i.copy().apply { if (turned && container == Box.DESKTOP) side?.let { up -> side = seat; seat = up } } }, groups.map { it.copy() }, hidden.toSet(), overrides.values.toList(), prefs.snapshot())

    /** Replaces the chosen parts, or none of them if any cannot be stored: then there is an [IOException] or an [android.database.SQLException]. */
    fun apply(s: Snapshot, prefs: Prefs, layout: Boolean, drawer: Boolean, settings: Boolean) {
        val was = snapshot(prefs)
        if (replace(s, prefs, layout, drawer, settings)) { prefs[P.onboarded] = true; return }
        // Mira would go on with the new settings, and have the old ones again after a restart.
        replace(was, prefs, layout = true, drawer = true, settings = true)
        throw IOException(context.str(R.string.error_not_stored))
    }
    /** Returns whether the settings could be stored. */
    private fun replace(s: Snapshot, prefs: Prefs, layout: Boolean, drawer: Boolean, settings: Boolean): Boolean {
        val d = db
        // Numbers of drawer folders say nothing between two phones: a link to one that is another folder there would show the wrong apps.
        val mine = groups.associateBy { it.id }; val theirs = s.groups.associateBy { it.id }
        val astray = if (layout == drawer) emptySet() else (mine.keys + theirs.keys).filterTo(HashSet()) { val a = mine[it]; val b = theirs[it]; a == null || b == null || a.title != b.title && a.apps.none(b.apps::contains) }
        turned = false // as a backup has it; what is here now is read again below
        try {
            d.beginTransaction()
            try {
                if (layout) {
                    d.delete("items", null, null)
                    s.items.filter { -it.link !in astray }.forEach { i -> d.insertOrThrow("items", null, values(i.copy(side = i.side?.let(::sane)).apply { seat = sane(seat) })) }
                }
                if (drawer) {
                    if (!layout) astray.forEach { d.delete("items", "link=?", arrayOf((-it).toString())) }
                    listOf("groups", "hidden", "overrides").forEach { d.delete(it, null, null) }
                    s.groups.forEach { d.insertOrThrow("groups", null, values(it)) }
                    s.hidden.forEach { d.insertOrThrow("hidden", null, ContentValues().apply { put("app", it) }) }
                    s.overrides.forEach { d.insertOrThrow("overrides", null, values(it)) }
                }
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
        } finally {
            load()
        }
        // The grid belongs to the layout: without it, imported items could sit outside the page.
        val chosen = if (settings) s.prefs.filterKeys { layout || it !in LAYOUT_KEYS } else if (layout) s.prefs.filterKeys { it in LAYOUT_KEYS } else emptyMap()
        // Settings that come without a layout leave the grid of the one that stays.
        val grid = if (settings && !layout) prefs.snapshot().filterKeys { it in LAYOUT_KEYS } else emptyMap()
        // Which folders the main list shows is about the folders, and means nothing to others that happen to have the same numbers.
        val now = prefs.snapshot(); val from = if (drawer) s.prefs else now
        val places = DRAWER_KEYS.associateWith { from[it] ?: emptySet<String>() }
        val new = grid + chosen + places
        val stored = !settings && new.all { (k, v) -> v == (now[k] ?: emptySet<String>()) } || prefs.putAll(new, clearFirst = settings)
        onEdit()
        return stored
    }

    fun close() = helper.close()

    private fun values(i: Item) = ContentValues().apply {
        val swap = turned && i.container == Box.DESKTOP; val s = if (swap) i.side!! else i.seat
        put("id", i.id); put("type", i.type.name); put("container", i.container); put("screen", s.screen)
        put("x", s.x); put("y", s.y); put("w", s.w); put("h", s.h); put("side", (if (swap) i.seat else i.side)?.toString()); put("rank", i.rank); put("title", i.title)
        put("customTitle", i.customTitle); put("target", i.target?.serialize()); put("icon", i.icon); put("customIcon", i.customIcon)
        put("swipeUp", i.swipeUp?.serialize()); put("swipeDown", i.swipeDown?.serialize()); put("swipeToOpen", i.swipeToOpen)
        put("widgetId", i.widgetId); put("provider", i.provider?.flattenToString()); put("profile", i.profile); put("link", i.link); put("look", i.look); put("sorted", i.sorted)
    }

    private fun values(g: Group) = ContentValues().apply {
        put("id", g.id); put("title", g.title); put("type", g.type.name); put("ord", g.order)
        put("hideFromAll", g.hideFromAll); put("apps", g.apps.joinToString("\n")); put("icon", g.icon); put("sorted", g.sorted)
    }

    private fun values(o: AppOverride) = ContentValues().apply { put("app", o.key); put("title", o.title); put("icon", o.icon) }

    companion object {
        const val SIDE_ROWS = 4
        /** Far more than anyone can use, but few enough to be drawn. */
        const val MAX_PAGES = 100
        val DRAWER_KEYS = setOf(P.drawerHide.key, P.drawerKeep.key, P.drawerAway.key)
        val LAYOUT_KEYS = setOf(
            P.desktopRows, P.desktopCols, P.sideGrid, P.sideRows, P.sideCols, P.subgrid, P.pageCount, P.defaultPage, P.dockCols, P.dockPages, P.dockEnabled,
        ).map { it.key }.toSet()

        private fun Cursor.idx(n: String) = getColumnIndexOrThrow(n)
        private fun Cursor.str(n: String): String? = getString(idx(n))
        private fun Cursor.int(n: String) = getInt(idx(n))
        private fun Cursor.long(n: String) = getLong(idx(n))
        private fun Cursor.float(n: String) = getFloat(idx(n))
    }
}
