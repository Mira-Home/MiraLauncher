package app.miralauncher.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.InsetDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.doAfterTextChanged
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.settings.colorOf
import app.miralauncher.settings.screen
import app.miralauncher.str

/** A question on the home screen, in the colours of its menus. */
class Card(private val l: LauncherActivity) : AlertDialog.Builder(ContextThemeWrapper(l, if (Look.textOn(l.look.popup) == Color.WHITE) R.style.Theme_Mira_Card_Night else R.style.Theme_Mira_Card)) {
    /** Glass menus let a lot through, which would make longer text hard to read. */
    val color = ColorUtils.setAlphaComponent(l.look.popup, maxOf(Color.alpha(l.look.popup), 0xF4))
    private val panel = l.look.panel("POPUP", color, l.dp(26).toFloat())

    override fun create(): AlertDialog = super.create().also { d -> d.window?.setBackgroundDrawable(InsetDrawable(panel, context.dp(20), context.dp(16), context.dp(20), context.dp(16))) }

    /** What a button does can take a while. It begins once the card has gone, which is at once. */
    private fun after(f: DialogInterface.OnClickListener?) = f?.let { DialogInterface.OnClickListener { d, which -> main.post { it.onClick(d, which) } } }
    override fun setPositiveButton(t: Int, f: DialogInterface.OnClickListener?): AlertDialog.Builder = super.setPositiveButton(t, after(f))
    override fun setPositiveButton(t: CharSequence?, f: DialogInterface.OnClickListener?): AlertDialog.Builder = super.setPositiveButton(t, after(f))

    /**
     * On another card, this one takes its place, and gives it back when it goes. Only the lower one darkens what is behind them: Android has one
     * shade for all windows, which would jump from one card to the other.
     */
    override fun show(): AlertDialog {
        val below = l.card?.takeIf { it.isShowing }; val d = create(); if (below != null) d.window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        d.show(); l.card = d; below?.fade(0f)
        d.window?.decorView?.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { if (l.card === d) l.card = below; below?.takeIf { it.isShowing }?.fade(1f) }
        })
        return d
    }
    private fun Dialog.fade(to: Float) { val v = window?.decorView ?: return; val ms = l.look.ms(TURN); v.animate().cancel(); if (ms == 0L) v.alpha = to else v.animate().alpha(to).setDuration(ms).start() }

    private companion object { val main = Handler(Looper.getMainLooper()); /** As long as Android takes for a window. */ const val TURN = 180 }
}

/** What an icon's editor shows: its picture and name, and below them a line for each thing that can be changed. [ground] is the colour it lies on. */
class EditCard(private val c: Context, ground: Int) {
    constructor(card: Card) : this(card.context, card.color)
    private val ink = Look.textOn(ground)
    private val faint = ColorUtils.setAlphaComponent(ink, 0xA0)
    private val tile = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, 0x12), ColorUtils.setAlphaComponent(ground, 255))
    private val accent = c.colorOf(android.R.attr.colorAccent)
    private val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(20), c.dp(22), c.dp(20), c.dp(4)) }
    private fun sheet() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = Look.rounded(tile, c.dp(18).toFloat()); clipToOutline = true }
    private var rows = sheet()
    val view: View = ScrollView(c).apply { addView(box); isVerticalScrollBarEnabled = false }
    /** The icon, if there is one to show. */
    private var picture: ImageView? = null
    /** The icon as it is going to look with everything that has been chosen here so far. */
    var look: () -> Bitmap? = { null }
    fun show() { picture?.setImageDrawable(App.of(c).icons.image(look() ?: return)) }

    /** The icon, which can be tapped, next to the name. While that is empty, [original] is offered. */
    fun head(name: String, original: String?, hint: Int = R.string.label_hint, change: () -> Unit): EditText {
        val field = TextField(c).apply {
            id = R.id.edit_name; background = Look.rounded(tile, c.dp(14).toFloat()); setPadding(c.dp(14), c.dp(12), c.dp(14), c.dp(12)); textSize = 17f; setTextColor(ink); setHintTextColor(faint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; this.hint = c.str(hint); setText(name)
        }
        val offer = TextView(c).apply {
            id = R.id.edit_original; text = c.str(R.string.use_name, original.orEmpty()); textSize = 14f; setTextColor(accent); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL
            minHeight = c.dp(40); setPadding(c.dp(14), 0, c.dp(14), 0); background = Look.pressable(ColorUtils.setAlphaComponent(accent, 0x22), c.dp(20).toFloat())
            setOnClickListener { field.setText(original); field.setSelection(field.length()) }
        }
        fun offer() { offer.visibility = if (!original.isNullOrBlank() && field.text.isBlank()) View.VISIBLE else View.GONE }
        field.doAfterTextChanged { offer() }; offer()
        beside(change, LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; addView(field, LinearLayout.LayoutParams(-1, -2))
            addView(offer, LinearLayout.LayoutParams(-2, -2).apply { topMargin = c.dp(8) })
        })
        return field
    }
    /** The same for something whose name is what it is. */
    fun head(name: String, change: () -> Unit) = beside(change, TextView(c).apply { text = name; textSize = 20f; setTextColor(ink); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; androidx.core.view.ViewCompat.setAccessibilityHeading(this, true) })

    private fun beside(change: () -> Unit, v: View) = box.addView(LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        look()?.let { icon -> addView(FrameLayout(c).apply {
            id = R.id.edit_icon; contentDescription = c.str(R.string.change_icon); foreground = Look.pressable(0, c.dp(18).toFloat()); setOnClickListener { change() }
            picture = ImageView(c).apply { setImageDrawable(App.of(c).icons.image(icon)) }.also { addView(it, FrameLayout.LayoutParams(c.dp(68), c.dp(68), Gravity.CENTER)) }
            // The pencil tells that it can be tapped.
            addView(ImageView(c).apply { setImageResource(R.drawable.ic_edit); imageTintList = ColorStateList.valueOf(Look.textOn(accent)); setPadding(c.dp(5), c.dp(5), c.dp(5), c.dp(5))
                background = Look.rounded(accent, c.dp(12).toFloat()) }, FrameLayout.LayoutParams(c.dp(24), c.dp(24), Gravity.BOTTOM or Gravity.END))
        }, LinearLayout.LayoutParams(c.dp(76), c.dp(76)).apply { marginEnd = c.dp(14) }) }
        addView(v, LinearLayout.LayoutParams(0, -2, 1f))
    })

    /** What comes from now on is of another kind, and on a sheet of its own. */
    fun apart() { if (rows.childCount > 0) rows = sheet() }

    /** [signed]: whether it begins with a sign, so that what is between it and the one above begins at the words of both. */
    private fun line(signed: Boolean = false): LinearLayout {
        if (rows.parent == null) box.addView(rows, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(if (box.childCount == 0) 0 else if (box.childCount == 1) 18 else 12) })
        if (rows.childCount > 0) rows.addView(View(c).apply { setBackgroundColor(ColorUtils.setAlphaComponent(ink, 0x14)) }, LinearLayout.LayoutParams(-1, c.dp(1)).apply { marginStart = c.dp(if (signed) 52 else 16) })
        return LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = c.dp(54); setPaddingRelative(c.dp(16), c.dp(8), c.dp(12), c.dp(8)); rows.addView(this, LinearLayout.LayoutParams(-1, -2)) }
    }
    private fun named(s: String) = TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = s; textSize = 16f; setTextColor(ink) }

    /** A line to type something into, below what it is. [example] shows while it is empty. What is [secret] shows as dots, and goes as soon as something else is put there. */
    fun field(label: String, now: String, example: String, id: Int, secret: Boolean = false): EditText {
        val v = TextField(c).apply {
            this.id = id; setText(now); hint = example; textSize = 15f; setTextColor(ink); setHintTextColor(faint); background = null; setPadding(0, c.dp(4), 0, c.dp(4)); setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI; if (secret) { typeface = android.graphics.Typeface.DEFAULT; setSelectAllOnFocus(true) }
        }
        line().addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(c).apply { text = label; textSize = 13f; setTextColor(accent); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; labelFor = id }); addView(v, LinearLayout.LayoutParams(-1, -2))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        return v
    }
    /** Something to know about the sheet above it. */
    fun words(s: String) = box.addView(TextView(c).apply { text = s; textSize = 13f; setTextColor(faint); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; setPadding(c.dp(16), c.dp(8), c.dp(16), 0) })

    /** A line that opens something. [act] gets the view that holds its value. */
    fun row(icon: Int, label: String, value: String? = null, act: (TextView) -> Unit) {
        val shown = TextView(c).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = value; textSize = 14f; setTextColor(faint); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; visibility = if (value == null) View.GONE else View.VISIBLE }
        line(true).apply {
            background = pressed(); setOnClickListener { act(shown) }; addView(sign(icon))
            addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(named(label)); addView(shown) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ImageView(c).apply { setImageResource(R.drawable.ic_chevron); imageTintList = ColorStateList.valueOf(faint) }, LinearLayout.LayoutParams(c.dp(20), c.dp(20)))
        }
    }

    /** A line that does something at once. */
    fun button(icon: Int, label: String, id: Int, act: () -> Unit) = line(true).run {
        this.id = id; background = pressed(); setOnClickListener { act() }; addView(sign(icon).apply { imageTintList = ColorStateList.valueOf(accent) })
        addView(named(label).apply { setTextColor(accent) }, LinearLayout.LayoutParams(0, -2, 1f))
        accessibilityDelegate = object : View.AccessibilityDelegate() { override fun onInitializeAccessibilityNodeInfo(v: View, n: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = android.widget.Button::class.java.name } }
    }

    @Suppress("UseSwitchCompatOrMaterialCode") // On the home screen the dialog has the system's theme, not the one that asks for.
    fun switch(label: String, on: Boolean, id: Int = View.NO_ID, set: (Boolean) -> Unit) = line().addView(
        (if (c.screen != null) SwitchCompat(c) else Switch(c)).apply { this.id = id; text = label; textSize = 16f; setTextColor(ink); isChecked = on; setOnCheckedChangeListener { _, v -> set(v) } }, LinearLayout.LayoutParams(-1, -2))

    /** Lines of which one is ticked. */
    fun oneOf(options: List<Pair<Int, String>>, at: Int, set: (Int) -> Unit) {
        val ticks = ArrayList<ImageView>(); val lines = ArrayList<View>()
        fun tick(i: Int) = ticks.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.INVISIBLE; lines[k].isSelected = k == i }
        options.forEachIndexed { i, (icon, label) -> lines += line(true).apply {
            background = pressed(); setOnClickListener { tick(i); set(i) }; addView(sign(icon)); addView(named(label), LinearLayout.LayoutParams(0, -2, 1f))
            addView(ImageView(c).apply { setImageResource(R.drawable.ic_tick); imageTintList = ColorStateList.valueOf(accent); ticks += this }, LinearLayout.LayoutParams(c.dp(22), c.dp(22)))
        } }
        tick(at)
    }
    private fun pressed() = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 40)), null, Look.rounded(Color.WHITE, 0f))
    private fun sign(icon: Int) = ImageView(c).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(faint); layoutParams = LinearLayout.LayoutParams(c.dp(22), c.dp(22)).apply { marginEnd = c.dp(14) } }
}
