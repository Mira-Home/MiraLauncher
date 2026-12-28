package app.miralauncher.ui

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.InsetDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.doAfterTextChanged
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.str

/** A question on the home screen, in the colours of its menus. */
class Card(l: LauncherActivity) : AlertDialog.Builder(ContextThemeWrapper(l, if (Look.textOn(l.look.popup) == Color.WHITE) R.style.Theme_Mira_Card_Night else R.style.Theme_Mira_Card)) {
    /** Glass menus let a lot through, which would make longer text hard to read. */
    val color = ColorUtils.setAlphaComponent(l.look.popup, maxOf(Color.alpha(l.look.popup), 0xF4))
    private val panel = l.look.panel(color, l.dp(26).toFloat())

    override fun create(): AlertDialog = super.create().also { d -> d.window?.setBackgroundDrawable(InsetDrawable(panel, context.dp(20), context.dp(16), context.dp(20), context.dp(16))) }
}

/** What an icon's editor shows: its picture and name, and below them a line for each thing that can be changed. */
class EditCard(card: Card) {
    private val c = card.context
    private val ink = Look.textOn(card.color)
    private val faint = ColorUtils.setAlphaComponent(ink, 0xA0)
    private val tile = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, 0x12), ColorUtils.setAlphaComponent(card.color, 255))
    private val accent = android.util.TypedValue().also { c.theme.resolveAttribute(android.R.attr.colorAccent, it, true) }.data
    private val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(20), c.dp(22), c.dp(20), c.dp(4)) }
    private val rows = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = Look.rounded(tile, c.dp(18).toFloat()); clipToOutline = true }
    val view: View = ScrollView(c).apply { addView(box); isVerticalScrollBarEnabled = false }
    /** The icon, if there is one to show. */
    private var picture: ImageView? = null
    /** The icon as it is going to look with everything that has been chosen here so far. */
    var look: () -> Bitmap? = { null }
    fun show() { picture?.setImageDrawable(App.of(c).icons.image(look() ?: return)) }

    /** The icon, which can be tapped, next to the name. While that is empty, [original] is offered. */
    fun head(name: String, original: String?, change: () -> Unit): EditText {
        val field = TextField(c).apply {
            id = R.id.edit_name; background = Look.rounded(tile, c.dp(14).toFloat()); setPadding(c.dp(14), c.dp(12), c.dp(14), c.dp(12)); textSize = 17f; setTextColor(ink); setHintTextColor(faint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; hint = c.str(R.string.label_hint); setText(name)
        }
        val offer = TextView(c).apply {
            id = R.id.edit_original; text = c.str(R.string.use_name, original.orEmpty()); textSize = 14f; setTextColor(accent); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL
            minHeight = c.dp(40); setPadding(c.dp(14), 0, c.dp(14), 0); background = Look.pressable(ColorUtils.setAlphaComponent(accent, 0x22), c.dp(20).toFloat())
            setOnClickListener { field.setText(original); field.setSelection(field.length()) }
        }
        fun offer() { offer.visibility = if (!original.isNullOrBlank() && field.text.isBlank()) View.VISIBLE else View.GONE }
        field.doAfterTextChanged { offer() }; offer()
        box.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            look()?.let { icon -> addView(FrameLayout(c).apply {
                id = R.id.edit_icon; contentDescription = c.str(R.string.change_icon); foreground = Look.pressable(0, c.dp(18).toFloat()); setOnClickListener { change() }
                picture = ImageView(c).apply { setImageDrawable(App.of(c).icons.image(icon)) }.also { addView(it, FrameLayout.LayoutParams(c.dp(68), c.dp(68), Gravity.CENTER)) }
                // The pencil tells that it can be tapped.
                addView(ImageView(c).apply { setImageResource(R.drawable.ic_edit); imageTintList = ColorStateList.valueOf(Look.textOn(accent)); setPadding(c.dp(5), c.dp(5), c.dp(5), c.dp(5))
                    background = Look.rounded(accent, c.dp(12).toFloat()) }, FrameLayout.LayoutParams(c.dp(24), c.dp(24), Gravity.BOTTOM or Gravity.END))
            }, LinearLayout.LayoutParams(c.dp(76), c.dp(76)).apply { marginEnd = c.dp(14) }) }
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; addView(field, LinearLayout.LayoutParams(-1, -2))
                addView(offer, LinearLayout.LayoutParams(-2, -2).apply { topMargin = c.dp(8) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        box.addView(rows, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(18) })
        return field
    }

    private fun line(): LinearLayout {
        if (rows.childCount > 0) rows.addView(View(c).apply { setBackgroundColor(ColorUtils.setAlphaComponent(ink, 0x14)) }, LinearLayout.LayoutParams(-1, c.dp(1)).apply { marginStart = c.dp(52) })
        return LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = c.dp(54); setPaddingRelative(c.dp(16), c.dp(8), c.dp(12), c.dp(8)); rows.addView(this, LinearLayout.LayoutParams(-1, -2)) }
    }
    private fun words(s: String) = TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = s; textSize = 16f; setTextColor(ink) }

    /** A line that opens something. [act] gets the view that holds its value. */
    fun row(icon: Int, label: String, value: String? = null, act: (TextView) -> Unit) {
        val shown = TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = value; textSize = 14f; setTextColor(faint); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; visibility = if (value == null) View.GONE else View.VISIBLE }
        line().apply {
            background = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 40)), null, Look.rounded(Color.WHITE, 0f)); setOnClickListener { act(shown) }
            addView(ImageView(c).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(faint) }, LinearLayout.LayoutParams(c.dp(22), c.dp(22)).apply { marginEnd = c.dp(14) })
            addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(words(label)); addView(shown) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ImageView(c).apply { setImageResource(R.drawable.ic_chevron); imageTintList = ColorStateList.valueOf(faint) }, LinearLayout.LayoutParams(c.dp(20), c.dp(20)))
        }
    }

    @Suppress("UseSwitchCompatOrMaterialCode") // The dialog has the system's theme, not the one that asks for.
    fun switch(label: String, on: Boolean, set: (Boolean) -> Unit) = line().addView(
        Switch(c).apply { text = label; textSize = 16f; setTextColor(ink); isChecked = on; setOnCheckedChangeListener { _, v -> set(v) } }, LinearLayout.LayoutParams(-1, -2))
}
