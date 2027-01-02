package app.miralauncher.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.icons.Face
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.Moving
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.model.P
import app.miralauncher.online.Degrees
import app.miralauncher.online.Weather
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.SkySign
import app.miralauncher.ui.dp
import app.miralauncher.weather.WeatherFrom
import java.time.LocalDateTime

/** Where a calendar, a clock or the weather is made the way the user wants it. What is changed is seen at once, in the icon at the top and in all that could be chosen next. */
@SuppressLint("ViewConstructor")
class MovingPage(c: Context, begin: Face, private val use: (Moving) -> Unit) : LinearLayout(c) {
    var face = begin; private set
    private val icons = App.of(c).icons
    private val ink = c.colorOf(android.R.attr.textColorPrimary); private val dim = c.colorOf(android.R.attr.textColorSecondary); private val accent = c.colorOf(androidx.appcompat.R.attr.colorAccent)
    /** A pale icon would be lost on a pale page. */
    private val panel = ColorUtils.setAlphaComponent(ink, 0x17)
    private val large = ImageView(c).apply { id = R.id.face_preview; contentDescription = c.str(begin.kind.title) }
    private val rows = LinearLayout(c).apply { orientation = VERTICAL; setPadding(0, 0, 0, c.dp(16)) }
    /** What each part does to be as [face] is now. */
    private val parts = ArrayList<() -> Unit>()
    /** Pictures that are drawn anew with each change, and what of. */
    private val pictures = ArrayList<Pair<ImageView, () -> Moving>>()
    private var turn = 0

    init {
        val low = resources.configuration.run { screenHeightDp < 480 && screenWidthDp > screenHeightDp }
        orientation = if (low) HORIZONTAL else VERTICAL
        val done = c.pill(c.str(R.string.use_icon), main = true) { use(face.moving(context)) }.apply { id = R.id.face_use }
        val top = LinearLayout(c).apply {
            orientation = VERTICAL; gravity = Gravity.CENTER; setPadding(c.dp(16), c.dp(20), c.dp(16), c.dp(16)); background = Look.rounded(panel, c.dp(24).toFloat()); addView(large, LayoutParams(c.dp(104), c.dp(104)))
            if (begin.kind == FaceKind.WEATHER && WeatherFrom.chosen(c).let { it == null || it == WeatherFrom.ONLINE }) addView(TextView(c).apply { text = c.str(R.string.weather_source); textSize = 12f; setTextColor(dim); gravity = Gravity.CENTER; setPadding(0, c.dp(10), 0, 0) })
        }
        val list = ScrollView(c).apply { id = R.id.face_settings; isFillViewport = true; addView(rows) }
        if (low) {
            addView(LinearLayout(c).apply { orientation = VERTICAL; gravity = Gravity.CENTER; addView(top, LayoutParams(-1, -2).apply { setMargins(c.dp(16), c.dp(8), c.dp(16), c.dp(12)) }); addView(done, LayoutParams(-2, -2)) }, LayoutParams(0, -1, .7f)); addView(list, LayoutParams(0, -1, 1f))
        } else { addView(top, LayoutParams(-1, -2).apply { setMargins(c.dp(16), c.dp(16), c.dp(16), c.dp(4)) }); addView(list, LayoutParams(-1, 0, 1f)); addView(done, LayoutParams(-1, -2).apply { setMargins(c.dp(20), c.dp(8), c.dp(20), c.dp(12)) }) }
        fill(); show()
    }

    private fun fill() {
        val k = face.kind
        pictures += large to { if (k == FaceKind.WEATHER && WeatherFrom.ready(context) == null) sample(SkySign.PARTLY, true) else face.moving(context) }
        heading(R.string.studio_start); grid(Face.ready(k).mapIndexed { i, f -> Option(null, "${context.str(R.string.studio_start)} ${i + 1}", { f }) { it == f } }, 64) { it() }
        heading(R.string.background)
        grid(k.looks.map { l -> Option(context.str(l.title), context.str(l.title), { on(l) }) { it.look == l } }) { it() }
        val colors = heading(R.string.face_color, small = true); val dots = dots(); parts += { val on = !face.look.ofSky; colors.isVisible = on; dots.isVisible = on }
        color(R.string.face_second, { face.look.two }, { face.second }, { it.seconds }) { face.copy(second = it) }
        if (k == FaceKind.WEATHER) { val name = heading(R.string.face_weathers); val all = weathers(); parts += { val on = face.look.ofSky || Face.SIGN in face.shown; name.isVisible = on; all.isVisible = on } }
        if (k == FaceKind.CLOCK) { heading(R.string.face_around); grid(listOf("" to R.string.face_lines, "NUMBERS" to R.string.face_numbers, "NONE" to R.string.none).map { (w, n) -> Option(context.str(n), context.str(n), { face.copy(way = w) }) { it.way == w } }) { it() } }
        heading(R.string.face_shows)
        when (k) {
            FaceKind.CALENDAR -> { switch(Face.DAY, R.string.face_day, true); switch(Face.DATE, R.string.date, true); switch(Face.MONTH, R.string.face_month, true) }
            FaceKind.CLOCK -> switch(Face.SECONDS, R.string.face_seconds, about = R.string.clock_seconds_about)
            FaceKind.DIGITAL -> { switch(Face.DATE, R.string.date); switch(Face.STACKED, R.string.face_stacked); switch(Face.BLINK, R.string.face_blink, about = R.string.face_blink_about) }
            FaceKind.WEATHER -> { switch(Face.TEMPERATURE, R.string.temperature, true); switch(Face.SIGN, R.string.face_sign, true) }
        }
        if (k == FaceKind.DIGITAL) { heading(R.string.face_hours); grid(listOf("" to R.string.face_hours_phone, "12" to R.string.face_hours_12, "24" to R.string.face_hours_24).map { (w, n) -> Option(context.str(n), context.str(n), { face.copy(way = w) }, afternoon = true) { it.way == w } }) { it() } }
        heading(R.string.face_colors)
        color(R.string.face_ink, { true }, { face.ink }, { it.words }) { face.copy(ink = it) }
        if (k != FaceKind.WEATHER) color(if (k == FaceKind.CLOCK) R.string.face_seconds_color else R.string.face_accent, { k != FaceKind.DIGITAL || Face.DATE in face.shown }, { face.accent }, { it.stands }) { face.copy(accent = it) }
    }

    /** The same with another background. Its second colour was for the one before. */
    private fun on(l: FaceKind.Look) = if (l == face.look) face else face.copy(look = l, second = 0, /* A white head on white paper would not be seen. */ back = if (face.back == Face.PAPER && (l == FaceKind.Look.BAND || l == FaceKind.Look.RINGS)) Face.HEAD else face.back).let { if (l != FaceKind.Look.SCENE && it.kind == FaceKind.WEATHER && it.shown.isEmpty()) it.copy(shown = setOf(Face.SIGN)) else it }
    private fun set(f: Face) { if (f != face) { face = f; show() } }

    private fun show() { parts.forEach { it() }; draw(pictures) }
    private fun draw(all: List<Pair<ImageView, () -> Moving>>) {
        val mine = ++turn; val made = all.filter { it.first.isShownHere() }.map { (v, of) -> v to of() }
        IconGrid.loader.execute { for ((v, m) in made) { if (turn != mine) return@execute; val b = icons.now(m) ?: continue; IconGrid.main.post { if (turn == mine) v.setImageBitmap(b) } } }
    }
    private fun View.isShownHere(): Boolean { var v: View = this; while (v !== this@MovingPage) { if (v.visibility != VISIBLE) return false; v = v.parent as? View ?: return true }; return true }

    /** A clock goes on while it is looked at. */
    private var seen: Any? = null
    private val beat = Beat { val m = face.moving(context); val now = m.moment(LocalDateTime.now(), icons.seconds(m)); if (now != seen) { if (seen != null) tick(); seen = now } }
    private fun tick() { val mine = turn; val m = pictures[0].second(); IconGrid.loader.execute { val b: Bitmap = icons.now(m) ?: return@execute; IconGrid.main.post { if (turn == mine) large.setImageBitmap(b) } } }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); beat.go(v == VISIBLE) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); beat.go(false); turn++ }

    // ---- What the page is made of ----

    private fun heading(name: Int, small: Boolean = false) = TextView(context).apply {
        text = context.str(name); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; textSize = if (small) 16f else 14f; setTextColor(if (small) ink else accent); if (!small) { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); ViewCompat.setAccessibilityHeading(this, true) }
        setPaddingRelative(context.dp(20), context.dp(if (small) 10 else 20), context.dp(20), context.dp(8))
    }.also(rows::addView)

    /** [says] is read out. [make]: what is chosen by it. [afternoon]: shown as it is then, as the hours before noon look the same either way. */
    private class Option(val name: String?, val says: String, val make: () -> Face, val afternoon: Boolean = false, val on: (Face) -> Boolean)

    private fun grid(all: List<Option>, wide: Int = 84, size: Int = 56, pick: (() -> Unit) -> Unit) {
        val box = Wrap(context, context.dp(wide + 6), context.dp(6)).apply { setPadding(context.dp(12), 0, context.dp(12), 0) }; rows.addView(box, LayoutParams(-1, -2))
        for (o in all) {
            val picture = ImageView(context); val cell = cell(picture, o.name, o.says, size)
            pictures += picture to { o.make().let { f -> if (f.kind == FaceKind.WEATHER) WeatherIcons.sample(context, f, weather(SkySign.PARTLY, true)) else if (o.afternoon) f.moving(context).still(AFTERNOON) else /* Only the large one flashes. */ f.moving(context).let { m -> if (m.blinks) m.calm() else m } } }
            cell.setOnClickListener { pick { set(o.make()) } }; parts += { mark(cell, o.on(face)) }; box.addView(cell)
        }
    }
    private fun cell(picture: ImageView, name: String?, says: String, size: Int) = LinearLayout(context).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(context.dp(2), context.dp(8), context.dp(2), context.dp(8)); contentDescription = says; addView(picture, LayoutParams(context.dp(size), context.dp(size)))
        if (name != null) addView(TextView(context).apply { text = name; textSize = 12f; setTextColor(dim); gravity = Gravity.CENTER; maxLines = 3; setPadding(0, context.dp(6), 0, 0) }, LayoutParams(-1, -2))
    }
    private fun mark(v: View, on: Boolean) {
        v.isSelected = on; val round = context.dp(14).toFloat()
        v.background = if (on) GradientDrawable().apply { cornerRadius = round; setStroke(context.dp(2), accent); setColor(panel) } else Look.pressable(panel, round)
        v.accessibilityDelegate = Radio(on)
    }
    private class Radio(private val on: Boolean) : AccessibilityDelegate() {
        @Suppress("DEPRECATION") override fun onInitializeAccessibilityNodeInfo(v: View, n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, n); n.className = RadioButton::class.java.name; n.isCheckable = true; n.isChecked = on }
    }

    private fun weather(code: Int, day: Boolean) = Degrees.of(App.of(context).prefs).let { Weather(if (it == Degrees.KELVIN) 294 else if (it == Degrees.FAHRENHEIT) 70 else 21, code, day, emptyList(), it) }
    private fun sample(code: Int, day: Boolean) = WeatherIcons.sample(context, face, weather(code, day))
    private fun weathers(): View {
        val box = Wrap(context, context.dp(82), context.dp(6)).apply { setPadding(context.dp(12), 0, context.dp(12), 0) }; rows.addView(box, LayoutParams(-1, -2))
        for ((name, code, day) in listOf(Triple(R.string.sky_clear, 0, true), Triple(R.string.face_night, 0, false), Triple(R.string.sky_clouds, 3, true), Triple(R.string.sky_fog, 45, true), Triple(R.string.sky_rain, 63, true), Triple(R.string.sky_snow, 73, true), Triple(R.string.sky_storm, 95, true))) {
            val v = ImageView(context); pictures += v to { sample(code, day) }; box.addView(cell(v, context.str(name), context.str(name), 48).apply { background = Look.rounded(panel, context.dp(14).toFloat()) })
        }
        return box
    }

    private fun dots(): View {
        val box = Wrap(context, context.dp(48)).apply { setPadding(context.dp(16), 0, context.dp(16), 0) }; rows.addView(box, LayoutParams(-1, -2))
        fun dot(says: String) = ImageView(context).apply { minimumHeight = context.dp(48); minimumWidth = context.dp(48); scaleType = ImageView.ScaleType.CENTER; contentDescription = says }
        for (to in Face.COLORS) dot("#%06X".format(java.util.Locale.ROOT, to and 0xFFFFFF)).let { v -> v.background = Dot(context, to); v.imageTintList = android.content.res.ColorStateList.valueOf(Face.on(to)); v.setOnClickListener { set(face.copy(back = to)) }; box.addView(v)
            parts += { val on = face.back == to; v.isSelected = on; v.setImageResource(if (on) R.drawable.ic_tick else R.drawable.ic_blank); v.accessibilityDelegate = Radio(on) } }
        val own = dot(context.str(R.string.color_custom)); box.addView(own); own.setOnClickListener { Pickers.color(context, context.str(R.string.face_color), face.back) { set(face.copy(back = it or (0xFF shl 24))) } }
        parts += { val on = face.back !in Face.COLORS; own.background = Dot(context, if (on) face.back else ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, 0x22), context.ground())); own.imageTintList = android.content.res.ColorStateList.valueOf(if (on) Face.on(face.back) else ink); own.setImageResource(if (on) R.drawable.ic_tick else R.drawable.ic_plus); own.isSelected = on; own.accessibilityDelegate = Radio(on) }
        return box
    }

    /** A colour that is chosen by itself until the user does. */
    private fun color(name: Int, there: () -> Boolean, get: () -> Int, auto: (Face) -> Int, make: (Int) -> Face) {
        val value = TextView(context).apply { textSize = 13f; setTextColor(dim); textAlignment = View.TEXT_ALIGNMENT_VIEW_START }; val patch = View(context)
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = context.dp(60); setPaddingRelative(context.dp(20), context.dp(8), context.dp(24), context.dp(8)); background = Look.pressable(0, 0f)
            addView(LinearLayout(context).apply { orientation = VERTICAL; addView(TextView(context).apply { text = context.str(name); textSize = 16f; setTextColor(ink); textAlignment = View.TEXT_ALIGNMENT_VIEW_START }); addView(value) }, LayoutParams(0, -2, 1f))
            addView(patch, LayoutParams(context.dp(32), context.dp(32)).apply { marginStart = context.dp(16) })
            setOnClickListener { Pickers.color(context, context.str(name), get(), auto(make(0)), reset = { set(make(0)) }) { set(make(it or (0xFF shl 24))) } }
        }
        rows.addView(row, LayoutParams(-1, -2))
        parts += { row.isVisible = there(); val c = get(); value.text = if (c == 0) context.str(R.string.color_automatic) else "#%06X".format(java.util.Locale.ROOT, c and 0xFFFFFF); patch.background = Pickers.swatch(context, if (c == 0) auto(face) else c) }
    }

    /** [some]: at least one of these stays on, or there would be nothing to see. */
    private fun switch(what: String, name: Int, some: Boolean = false, about: Int = 0) {
        val s = SwitchCompat(context).apply { text = context.str(name); textSize = 16f; setTextColor(ink); minHeight = context.dp(56); setPaddingRelative(context.dp(20), 0, context.dp(20), 0); background = Look.pressable(0, 0f); textAlignment = View.TEXT_ALIGNMENT_VIEW_START }
        rows.addView(s, LayoutParams(-1, -2)); var busy = false
        s.setOnCheckedChangeListener { _, on -> if (!busy) set(face.copy(shown = if (on) face.shown + what else face.shown - what)) }
        val more = if (about == 0) null else TextView(context).apply { text = context.str(about); textSize = 13f; setTextColor(dim); textAlignment = View.TEXT_ALIGNMENT_VIEW_START; setPaddingRelative(context.dp(20), 0, context.dp(80), context.dp(8)) }.also(rows::addView)
        parts += {
            val scene = face.look == FaceKind.Look.SCENE; val on = what in face.shown; busy = true; s.isChecked = on; busy = false
            s.isVisible = !(scene && what == Face.SIGN); s.isEnabled = (scene || !some || !on || face.shown.size > 1) && (what != Face.BLINK || face.colon); s.alpha = if (s.isEnabled) 1f else .5f
            if (what == Face.BLINK) more?.text = context.str(if (face.colon) about else R.string.face_blink_not)
        }
    }

    /** Things of the same width, as many in a row as there is room for. */
    private class Wrap(c: Context, private val least: Int, private val gap: Int = 0) : ViewGroup(c) {
        private var columns = 1
        private fun tall(row: Int) = (row * columns until minOf(childCount, (row + 1) * columns)).maxOf { getChildAt(it).measuredHeight }
        /** What the longest word in any of them needs, so that none is broken apart. */
        private fun word(): Int = (0 until childCount).maxOfOrNull { i -> (getChildAt(i) as? ViewGroup)?.let { b -> (0 until b.childCount).maxOf { j -> (b.getChildAt(j) as? TextView)?.let { t -> t.text.split(' ').maxOf { kotlin.math.ceil(t.paint.measureText(it)).toInt() } + b.paddingLeft + b.paddingRight + gap + 2 } ?: 0 } } ?: 0 } ?: 0
        private fun count() = (childCount + columns - 1) / columns
        override fun onMeasure(wide: Int, high: Int) {
            val w = MeasureSpec.getSize(wide) - paddingLeft - paddingRight; columns = maxOf(1, w / maxOf(least, word()))
            for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w / columns - gap, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
            setMeasuredDimension(MeasureSpec.getSize(wide), (0 until count()).sumOf { tall(it) + gap } + paddingTop + paddingBottom)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            var y = paddingTop; val each = (width - paddingLeft - paddingRight) / columns
            for (row in 0 until count()) { val h = tall(row); for (i in row * columns until minOf(childCount, (row + 1) * columns)) {
                val x = (i % columns) * each; val left = paddingLeft + if (layoutDirection == LAYOUT_DIRECTION_RTL) width - paddingLeft - paddingRight - x - each else x; val v = getChildAt(i); v.layout(left + gap / 2, y, left + each - gap / 2, y + h) }; y += h + gap }
        }
    }

    private companion object { val AFTERNOON: LocalDateTime = LocalDateTime.of(2026, 1, 1, 21, 41) }
}
