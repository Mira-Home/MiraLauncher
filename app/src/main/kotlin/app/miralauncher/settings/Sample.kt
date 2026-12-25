package app.miralauncher.settings

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.apps.AppEntry
import app.miralauncher.model.Box
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.FolderLook
import app.miralauncher.ui.FolderShape
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** What samples show: apps that are used often, and others. */
internal fun App.sampleApps() = (apps.frequent(4) + apps.visible()).distinctBy { it.key }.take(9)

/** A folder in this [shape] with this [preview], to choose from. It lies on something that it stands out from, as on most wallpapers. */
internal fun folderTile(c: Context, preview: String, shape: String) = App.of(c).let { app -> val p = app.prefs; val look = Look(c, p); val s = look.desktop(c); IconView(c, s).apply {
    alone = true; isClickable = false; isFocusable = false; folder = app.sampleApps().map(app.icons::of).take(FolderShape.room(preview))
    val color = s.folderColor(if (p[P.folderMatch]) look.folder else look.folderIcon)
    val grounds = listOf(0xFF6B7488, 0xFF232936, 0xFFDCE1EA).map { it.toInt() }; fun seen(on: Int) = ColorUtils.calculateContrast(ColorUtils.compositeColors(color, on), on)
    setTag(R.id.tile_ground, grounds.firstOrNull { seen(it) >= 1.5 } ?: grounds.maxBy(::seen))
    folderLook = FolderLook(preview, shape, color, p[P.folderIconOutline], p[P.glass])
} }

/** Part of the home screen, dock, drawer or a folder, over the real wallpaper, drawn by what draws the real ones. It follows every change at once. With [look], half of it are icons that an icon pack does not cover. With [older], all of it are older icons: those of apps that are here, and at least one example. */
class Sample(c: Context, private val cell: P.Cell, private val look: Boolean = false, private val older: Boolean = false) : Preference(c), SharedPreferences.OnSharedPreferenceChangeListener {
    private val app = App.of(c)
    private val apps = app.sampleApps()
    private val name = app.store.groups.firstOrNull { it.type == GroupType.FOLDER }?.title
        ?: app.store.items.firstOrNull { it.type == ItemType.FOLDER && it.title.isNotEmpty() }?.title ?: c.str(R.string.folder_word).replaceFirstChar(Char::uppercase)
    private var hole: Hole? = null; private var bare = last[older]?.takeIf { (look || older) && it.first == app.prefs[P.iconPack] }?.second.orEmpty(); private var barePack: String? = if (bare.isEmpty()) null else last[older]?.first

    init { layoutResource = R.layout.sample; isSelectable = false }

    override fun onAttached() { super.onAttached(); app.prefs.sp.registerOnSharedPreferenceChangeListener(this); app.icons.watchers += again; app.icons.movers += moved; seek() }
    override fun onDetached() { app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this); app.icons.watchers -= again; app.icons.movers -= moved; hole = null; super.onDetached() }
    private val moved: (Set<android.graphics.Bitmap>) -> Unit = { app.icons.late += it; again() }
    private val again: () -> Unit = { hole?.let(::fill) }
    private fun seek() {
        val pack = app.prefs[P.iconPack]; if (!look && !older || pack == barePack) return
        val all = (app.apps.frequent(8) + app.apps.visible()).distinctBy { it.key }; fun found(l: List<AppEntry>) { if (barePack == pack) { bare = l; last[older] = pack to l; again() } }
        barePack = pack; bare = emptyList(); if (older) app.icons.older(all, 3, ::found) else if (pack.isNotEmpty()) app.icons.uncovered(all, 2) { l, _ -> found(l) }
    }
    /** Found last, so that a page which is built anew shows the same at once. */
    private companion object { val last = HashMap<Boolean, Pair<String, List<AppEntry>>>() }
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) = again()

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        h.itemView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        hole = (h.itemView as FrameLayout).findViewById<Hole>(R.id.sample).also(::fill)
    }

    private fun icon(e: AppEntry, s: CellStyle) = IconView(context, s).apply { label = e.label; icon = app.icons.of(e) }
    private fun folder(title: String, icons: List<android.graphics.Bitmap>, s: CellStyle, look: Look) = app.prefs.let { p -> IconView(context, s).apply {
        label = title; folder = icons.take(FolderShape.room(p[P.folderPreview]))
        folderLook = FolderLook(p[P.folderPreview], p.shape(P.folderIconShape), s.folderColor(if (p[P.folderMatch]) look.folder else look.folderIcon), p[P.folderIconOutline], p[P.glass])
    } }

    /** The user's own icon at a place, or null if there is nothing that can be shown here. */
    private fun own(i: Item, s: CellStyle, look: Look): IconView? {
        val o = app.store.owner(i)
        if (i.type == ItemType.FOLDER && i.link >= 0) return folder(o.title, app.store.folderItems(o).filter { it.type == ItemType.ITEM }.map(app.icons::of), s, look).apply { if (o.customIcon) icon = app.icons.of(o) }
        if (i.type != ItemType.ITEM) return null
        val e = (i.target as? Launchable.App)?.let(app.apps::find)
        return IconView(context, s).apply { label = if (i.customTitle) i.title else e?.label ?: i.title; icon = app.icons.of(i) }
    }

    private fun LinearLayout.cells(all: List<View?>, gap: Int = 0) = all.forEach { v -> addView(v ?: View(context), LinearLayout.LayoutParams(0, if (v == null) 1 else -2, 1f).apply { setMargins(gap, 0, gap, 0) }) }

    private fun fill(to: Hole) {
        val p = app.prefs; val look = Look(context, p); val pad = context.dp(12)
        to.removeAllViews(); to.gravity = Gravity.CENTER; to.minimumHeight = context.dp(116); to.setPadding(pad, pad, pad, pad); to.over = null; to.part = if (cell === P.dockCell) 1f else .3f
        when {
            cell === P.dockCell -> {
                val s = look.dock(context); val cols = p[P.dockCols]
                val mine = app.store.inBox(Box.DOCK, 0).filter { it.x < cols }.associateBy { it.x.toInt() }
                val dock = LinearLayout(context).apply {
                    id = R.id.sample_dock; gravity = Gravity.CENTER; background = look.dockPanel(); elevation = if (p[P.dockShadow]) context.dp(6).toFloat() else 0f
                    setPadding(0, context.dp(p[P.dockPadH]), 0, context.dp(p[P.dockPadH]))
                    cells(if (mine.isEmpty()) apps.take(minOf(cols, 5)).map { icon(it, s) } else List(cols) { x -> mine[x]?.let { own(it, s, look) } })
                }
                // As on the home screen, it lies at the bottom.
                val side = context.dp(p[P.dockPadW])
                to.setPadding(0, context.dp(36), 0, 0); to.gravity = Gravity.BOTTOM
                to.addView(dock, LinearLayout.LayoutParams(-1, -2).apply { setMargins(side, 0, side, 0) })
            }
            cell === P.drawerCell -> {
                val s = look.drawerCell(context); val each = p[P.drawerCards] && p[P.drawerCardEach]
                to.over = android.graphics.drawable.ColorDrawable(look.drawer)
                to.addView(LinearLayout(context).apply {
                    id = R.id.sample_drawer; gravity = Gravity.CENTER; if (p[P.drawerCards] && !each) background = look.card(context)
                    cells(apps.take(4).map { e -> icon(e, s).apply { if (each) background = look.card(context) } }, if (each) context.dp(4) else 0)
                }, LinearLayout.LayoutParams(-1, -2))
            }
            cell === P.folderCell -> {
                // One that is closed, next to the window it opens.
                val s = look.folderCell(context)
                to.addView(folder(name, apps.map(app.icons::of), look.desktop(context), look).apply { id = R.id.sample_folder }, LinearLayout.LayoutParams(0, -2, 1f))
                to.addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER; setPadding(context.dp(6), pad, context.dp(6), pad); background = look.panel(look.folder, context.dp(p[P.folderRadius]).toFloat())
                    elevation = if (p[P.folderShadow]) context.dp(6).toFloat() else 0f; cells(apps.take(3).map { icon(it, s) })
                }, LinearLayout.LayoutParams(0, -2, 2.6f).apply { marginStart = context.dp(6) })
            }
            older -> { val s = look.desktop(context); to.cells(bare.map { icon(it, s) } + List(4 - bare.size) { i -> IconView(context, s).apply { label = context.str(R.string.example); icon = app.icons.example(i) } }) }
            else -> {
                val s = look.desktop(context)
                val mine = app.store.inBox(Box.DESKTOP, p[P.defaultPage]).sortedWith(compareBy({ it.y }, { it.x })).filter { i -> bare.none { it.key == (i.target as? Launchable.App)?.let(app.apps::find)?.key } }.mapNotNull { own(it, s, look) }.take(4 - bare.size)
                to.cells(mine + (apps - bare.toSet()).take(4 - bare.size - mine.size).map { icon(it, s) } + bare.map { icon(it, s) })
            }
        }
    }
}
