package app.miralauncher.settings

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.GroupType
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.str
import app.miralauncher.ui.FolderLook
import app.miralauncher.ui.FolderShape
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** A row of apps drawn the way the settings on this page have them, which follows every change at once. */
class Sample(c: Context, private val cell: P.Cell, private val back: Pref<Int>?) : Preference(c), SharedPreferences.OnSharedPreferenceChangeListener {
    private val app = App.of(c)
    private val apps = app.apps.visible().let { all -> (app.apps.frequent(4) + all).distinctBy { it.key }.take(9) }
    private val name = app.store.groups.firstOrNull { it.type == GroupType.FOLDER }?.title
        ?: app.store.items.firstOrNull { it.type == ItemType.FOLDER && it.title.isNotEmpty() }?.title ?: c.str(R.string.folder_word).replaceFirstChar(Char::uppercase)

    init { layoutResource = R.layout.sample; isSelectable = false }

    override fun onAttached() { super.onAttached(); app.prefs.sp.registerOnSharedPreferenceChangeListener(this); app.icons.watchers += again }
    override fun onDetached() { app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this); app.icons.watchers -= again; super.onDetached() }
    private val again: () -> Unit = { notifyChanged() }
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) = notifyChanged()

    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val p = app.prefs
        // What lies behind the icons is the wallpaper, which apps may not read. This stands in for it.
        val behind = 0xFF3A4668.toInt()
        val bg = back?.let { ColorUtils.compositeColors(p[it], behind) } ?: behind
        val frame = h.itemView as FrameLayout
        val row = frame.findViewById<LinearLayout>(R.id.sample)
        row.removeAllViews()
        // On the page about folders: one that is closed on the home screen, next to the window it opens.
        val folders = cell === P.folderCell
        row.background = Look.rounded(if (folders) behind else bg, context.dp(16).toFloat())
        val into = if (!folders) row else {
            val look = Look(context, p); val style = look.desktop(context)
            row.addView(IconView(context, style).apply {
                id = R.id.sample_folder; label = name; folder = apps.take(FolderShape.room(p[P.folderPreview])).map(app.icons::of)
                folderLook = FolderLook(p[P.folderPreview], p.shape(P.folderIconShape), style.folderColor(if (p[P.folderMatch]) look.folder else look.folderIcon), p[P.folderIconOutline], p[P.glass])
            }, LinearLayout.LayoutParams(0, style.iconSize + context.dp(44), 1f))
            LinearLayout(context).apply { gravity = Gravity.CENTER; setPadding(context.dp(6), context.dp(12), context.dp(6), context.dp(12)); background = look.panel(p[P.folderBackground], context.dp(p[P.folderRadius]).toFloat()) }
                .also { row.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2.6f).apply { marginStart = context.dp(6) }) }
        }
        val scale = p[if (p[cell.matchDesktop]) P.desktopCell.iconScale else cell.iconScale] / 100f
        val size = context.dp((48 * scale).toInt()).coerceAtMost(context.dp(76))
        for (e in apps.take(if (folders) 3 else 4)) into.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(ImageView(context).apply { setImageBitmap(app.icons.of(e)) }, LinearLayout.LayoutParams(size, size))
            if (p[cell.label]) addView(TextView(context).apply {
                text = e.label; textSize = p[cell.labelSize].toFloat(); setTextColor(p[cell.labelColor]); typeface = android.graphics.Typeface.create(p[cell.labelFont], android.graphics.Typeface.NORMAL)
                gravity = Gravity.CENTER; maxLines = if (p[cell.singleLine]) 1 else 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(context.dp(2), context.dp(4), context.dp(2), 0)
                if (p[cell.labelShadow]) setShadowLayer(4f, 0f, 1f, Color.BLACK)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        h.itemView.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
}
