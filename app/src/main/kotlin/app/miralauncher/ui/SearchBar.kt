package app.miralauncher.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.model.Action
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.str
import app.miralauncher.weather.WeatherFrom

/** The search bar on the home screen: a logo, the words, and buttons. One that [stands] beside the dock has no room for words. */
@SuppressLint("ViewConstructor")
class SearchBar(l: LauncherActivity, stands: Boolean = false) : BarWithButtons(l, l.app.prefs[P.searchBarButtons], Look.textOn(l.look.seen(l.look.searchBar)), stands, l.app.prefs[P.searchBarPlain]) {
    init {
        val p = l.app.prefs; val bg = l.look.searchBar
        orientation = if (stands) VERTICAL else HORIZONTAL; gravity = if (stands) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL; isClickable = true; contentDescription = str(R.string.search)
        val radius = dp(p[P.searchBarRadius]).toFloat()
        dress(android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 40)), l.look.panel("SEARCH_BAR", bg, radius, l.look.pane("SEARCH_BAR")?.takeIf { Backdrop.shows(bg) }?.let(l.app.backdrop::wallpaper)), Look.rounded(Color.WHITE, radius)), radius, p[P.searchBarOutline], p[P.searchBarShadow])
        setOnClickListener { l.actions.open(Launchable.parse(p[P.searchBarAction]) ?: Launchable.Do(Action.APP_SEARCH)) }
        val logo = when (p[P.searchBarLogo]) { "SEARCH" -> R.drawable.ic_search; "MIRA" -> R.drawable.ic_fg; else -> if (stands) R.drawable.ic_search else 0 }
        if (logo != 0) addView(ImageView(l).apply { setImageResource(logo); if (plain || logo == R.drawable.ic_search) setColorFilter(ink) }, LayoutParams(dp(24), dp(24)).apply { if (stands) topMargin = dp(16) else marginStart = dp(16) })
        if (stands) addView(View(l), LayoutParams(1, 0, 1f)) else addView(TextView(l).apply { text = str(R.string.search); textSize = 16f; setTextColor(ink); setPaddingRelative(dp(if (logo == 0) 20 else 12), 0, dp(8), 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addButtons()
        // Only the main colour of the wallpaper is known, and the bar may lie on another part of it. So the words bring something along to stand out from.
        if (Look.seeThrough(bg)) glow(this)
    }

    private fun glow(v: View) { if (v is TextView) v.setShadowLayer(dp(3).toFloat(), 0f, 0f, ColorUtils.setAlphaComponent(Look.textOn(ink), 200)) else if (v is ViewGroup) for (i in 0 until v.childCount) glow(v.getChildAt(i)) }
}

/** A bar with what the user wants at its end: the date, the weather and buttons. */
@SuppressLint("ViewConstructor")
open class BarWithButtons(protected val l: LauncherActivity, private val on: Set<String>, protected val ink: Int, protected val stands: Boolean = false, /** Nothing keeps colours of its own. */ protected val plain: Boolean = false) : LinearLayout(l) {
    /** [outline] is a line around it, in the colour of the words. */
    fun dress(ground: android.graphics.drawable.Drawable, radius: Float, outline: Boolean, shadow: Boolean) {
        background = ground
        if (outline) foreground = Look.rounded(Color.TRANSPARENT, radius).apply { setStroke(dp(1), ColorUtils.setAlphaComponent(ink, 110)) }
        shade = if (shadow) radius else null
    }
    /** How round the shadow is, if there is one. */
    private var shade: Float? = null
    private var shadow: Shade? = null
    override fun onAttachedToWindow() {
        super.onAttachedToWindow(); if (weather != null) { l.app.weatherWidget.watchers += onWeather; weatherNow() }; val r = shade ?: return
        // The page that it is on or the whole home screen or drawer, as what is closer ends right beside it.
        generateSequence(parent as? ViewGroup) { it.parent as? ViewGroup }.firstOrNull { it is CellLayout || it is GestureLayer || it.parent is AppDrawer }?.let { shadow = Shade(this, it, r).apply { show() } }
    }
    override fun onDetachedFromWindow() { shadow?.remove(); shadow = null; l.app.weatherWidget.watchers -= onWeather; super.onDetachedFromWindow() }

    fun addButtons() {
        val p = l.app.prefs; val date = "DATE" in on && !stands
        if (date) addView(TextClock(l).apply {
            val pattern = BarDate.pattern(l, p[P.dateFormat])
            format12Hour = pattern; format24Hour = pattern; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPaddingRelative(0, 0, dp(12), 0)
            setOnClickListener { l.actions.calendar() }
        })
        if ("WEATHER" in on && WeatherFrom.ready(l) != null) {
            val w = LinearLayout(l).apply {
                orientation = this@BarWithButtons.orientation; gravity = Gravity.CENTER; visibility = GONE; if (stands) setPadding(0, dp(8), 0, dp(8)) else setPadding(dp(8), 0, dp(8), 0)
                addView(ImageView(l), LayoutParams(dp(22), dp(22))); addView(TextView(l).apply { textSize = 14f; setTextColor(ink); maxLines = 1; if (!stands) setPaddingRelative(dp(4), 0, 0, 0) })
                setOnClickListener { l.actions.weather() }; setOnLongClickListener { this@BarWithButtons.performLongClick() }
            }
            weather = w; addView(w); weatherNow()
        }
        fun button(key: String, icon: Int, name: Int, act: () -> Unit) { if (key in on) add(ImageView(l).apply { setImageResource(icon); setColorFilter(ink) }, str(name), act) }
        button("VOICE", R.drawable.ic_mic, R.string.action_voice_search) { l.actions.run(Launchable.Do(Action.VOICE_SEARCH)) }
        button("ASSISTANT", R.drawable.ic_assistant, R.string.action_assistant) { l.actions.run(Launchable.Do(Action.ASSISTANT)) }
        if ("GOOGLE" in on) l.app.apps.all.firstOrNull { it.component.packageName == GOOGLE }?.let { g -> add(ImageView(l).apply { setImageBitmap(l.app.icons.of(g)); if (plain) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }, g.label) { l.actions.open(g.target) } }
        button("STORE", R.drawable.ic_store, R.string.app_store) { l.actions.openStore() }
        button("DRAWER", R.drawable.ic_page_drawer, R.string.action_app_drawer) { l.openDrawer() }
        if (on.any { it != "DATE" }) if (stands) setPadding(0, 0, 0, dp(6)) else setPaddingRelative(0, 0, dp(6), 0)
    }

    private var weather: LinearLayout? = null
    private val onWeather = ::weatherNow
    private var seen = false
    /** Fetches something new only while the bar can be seen. */
    override fun onVisibilityAggregated(visible: Boolean) { super.onVisibilityAggregated(visible); seen = visible; if (visible) weatherNow() }
    private fun weatherNow() {
        val v = weather ?: return; val w = WeatherFrom.glance(l, seen, ink, onWeather)
        v.visibility = if (w == null) GONE else VISIBLE; if (w == null) return
        v.getChildAt(0).run { visibility = if (w.sign == null) GONE else VISIBLE; (this as ImageView).setImageDrawable(w.sign) }
        (v.getChildAt(1) as TextView).text = w.text; v.contentDescription = w.said
    }

    private fun add(v: ImageView, name: String, act: () -> Unit) {
        v.setPadding(dp(9), dp(9), dp(9), dp(9)); v.contentDescription = name; v.background = Look.pressable(Color.TRANSPARENT, dp(21).toFloat()); v.setOnClickListener { act() }
        // Holding a button does what holding the bar does.
        v.setOnLongClickListener { performLongClick() }
        addView(v, LayoutParams(dp(42), dp(42)))
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) GestureLayer.of(this)?.onItem = true
        return false
    }

    private companion object { const val GOOGLE = "com.google.android.googlequicksearchbox" }
}

/** The ways to write the date in a search bar. */
object BarDate {
    val ALL = listOf("EEEMMMd", "MMMd", "MMMMd", "EEEEMMMMd", "EEEd", "EEEE", "Md", "yMMMd")
    fun pattern(c: android.content.Context, letters: String): String = DateFormat.getBestDateTimePattern(c.resources.configuration.locales[0], letters)
}
