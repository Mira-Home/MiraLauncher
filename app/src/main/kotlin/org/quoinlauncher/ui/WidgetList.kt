package org.quoinlauncher.ui

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.quoinlauncher.R
import org.quoinlauncher.model.Item
import org.quoinlauncher.model.ItemType
import org.quoinlauncher.str
import java.util.concurrent.Executors

/** The drawer's widgets tab: tap to add to the current page, or hold and drag to a place of your choice. */
@SuppressLint("ViewConstructor")
class WidgetList(private val l: LauncherActivity, bg: Int) : RecyclerView(l) {
    private val fg = Look.textOn(bg)
    private val all = l.widgets.available()

    private class Row(val box: LinearLayout, val app: TextView, val image: ImageView, val name: TextView) : ViewHolder(box)

    init {
        setPadding(dp(16), dp(4), dp(16), dp(24)); clipToPadding = false
        layoutManager = LinearLayoutManager(l)
        adapter = object : Adapter<ViewHolder>() {
            override fun getItemCount() = all.size
            override fun onCreateViewHolder(p: ViewGroup, t: Int): ViewHolder {
                val app = TextView(l).apply { textSize = 14f; setTextColor(fg); alpha = .7f; setPadding(0, dp(14), 0, dp(2)) }
                val image = ImageView(l).apply { scaleType = ImageView.ScaleType.FIT_CENTER; adjustViewBounds = true; maxHeight = dp(130) }
                val name = TextView(l).apply { textSize = 13f; setTextColor(fg); gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(6), 0, 0) }
                val card = LinearLayout(l).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(12), dp(12), dp(12), dp(10))
                    background = Look.pressable(fg and 0x12FFFFFF, dp(14).toFloat())
                    addView(image, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)); addView(name)
                }
                val box = LinearLayout(l).apply {
                    orientation = LinearLayout.VERTICAL; layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                    addView(app); addView(card, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
                }
                return Row(box, app, image, name)
            }

            override fun onBindViewHolder(h: ViewHolder, i: Int) {
                h as Row
                val w = all[i]
                h.app.text = w.app; h.app.visibility = if (i > 0 && all[i - 1].app == w.app) GONE else VISIBLE
                h.name.text = l.str(R.string.widget_size, w.label, w.cols, w.rows)
                h.image.setImageDrawable(null); h.image.tag = w
                h.box.contentDescription = "${w.app}, ${h.name.text}"
                load(h.image, w)
                val card = h.box.getChildAt(1)
                card.setOnClickListener { l.closeDrawer(); l.widgets.add(w) }
                card.setOnLongClickListener {
                    // The search bar is Quoin's own, so there is no provider to connect to.
                    val item = Item(type = if (w.info == null) ItemType.SEARCH_BAR else ItemType.WIDGET, container = 0, w = w.cols.toFloat(), h = w.rows.toFloat(), provider = w.info?.provider)
                    l.beginPress(item, card, true); true
                }
            }
        }
    }

    /** Previews come from other apps and can be large, so they are read away from the main thread. */
    private fun load(v: ImageView, w: WidgetChoice) {
        val info = w.info ?: return v.setImageBitmap(l.app.icons.of(l.applicationInfo.loadIcon(l.packageManager)))
        loader.execute {
            val d: Drawable? = try {
                info.loadPreviewImage(l, 0) ?: info.loadIcon(l, 0)
            } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            main.post { if (v.tag === w) v.setImageDrawable(d) }
        }
    }

    private companion object {
        val loader = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
    }
}
