package app.miralauncher.icons

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What a [Face] can be of. [looks]: the backgrounds it can have. */
enum class FaceKind(@StringRes val title: Int, @StringRes val about: Int, val looks: List<Look>) {
    CALENDAR(R.string.face_calendar, R.string.face_calendar_about, listOf(Look.PLAIN, Look.SHADE, Look.BAND, Look.RINGS, Look.FLIP, Look.MONTH, Look.GRID)),
    CLOCK(R.string.face_clock, R.string.face_clock_about, listOf(Look.PLAIN, Look.SHADE, Look.DIAL)),
    DIGITAL(R.string.face_digital, R.string.face_digital_about, listOf(Look.PLAIN, Look.SHADE, Look.FLIP, Look.SEGMENTS)),
    WEATHER(R.string.weather, R.string.face_weather_about, listOf(Look.SCENE, Look.SKY, Look.PLAIN, Look.SHADE));

    /** [two]: it has a second colour. */
    enum class Look(@StringRes val title: Int, val two: Boolean = false) {
        PLAIN(R.string.face_plain), SHADE(R.string.face_shade, true), BAND(R.string.face_band, true), RINGS(R.string.face_rings, true), FLIP(R.string.face_flip, true), MONTH(R.string.face_month_sheet), GRID(R.string.face_grid),
        DIAL(R.string.face_dial, true), SEGMENTS(R.string.face_segments), SCENE(R.string.face_scene), SKY(R.string.face_sky);
        /** What is behind it comes from the weather. */
        val ofSky get() = this == SCENE || this == SKY
    }
}

/**
 * A moving icon the way the user has made it. All of it fits into a line of text, which is kept in place of a picture. A colour of 0 is chosen by what
 * it is seen on.
 */
data class Face(val kind: FaceKind, val look: FaceKind.Look, val back: Int, val second: Int = 0, val ink: Int = 0, val accent: Int = 0, val shown: Set<String> = emptySet(), /** Of a clock: what is around its dial. Of a digital one: how hours are counted. */ val way: String = "") {
    override fun toString() = listOf("mine", kind, look, hex(back), hex(second), hex(ink), hex(accent), shown.sorted().joinToString(","), way).joinToString("|")

    /** Whether there is a colon between its hours and minutes, which could flash. */
    val colon get() = kind == FaceKind.DIGITAL && look != FaceKind.Look.FLIP && STACKED !in shown

    fun moving(c: Context): Moving = if (kind == FaceKind.WEATHER) WeatherIcons.of(c, this) else timed(toString(), false) { way == "24" || way != "12" && DateFormat.is24HourFormat(c) }
    /** [follow]: with a hand for the seconds if the setting for all clocks says so. [all]: whether hours are counted up to 24. */
    private fun timed(name: String, follow: Boolean, all: () -> Boolean) = Moving(name, kind != FaceKind.CALENDAR, false, kind == FaceKind.CLOCK && (follow || SECONDS in shown) || colon && BLINK in shown, sure = !follow, blinks = colon) { t, seconds -> draw(t, seconds, all()) }

    // All of it is drawn on 108 by 108 units, of which the middle 72 are seen, and in a round icon only a circle of those.
    private val behind get() = if (look.two && look != FaceKind.Look.SHADE) other else back
    private val other: Int get() = if (second != 0) second else when (look) {
        FaceKind.Look.SHADE -> if (ColorUtils.calculateLuminance(back) < .03) ColorUtils.blendARGB(back, Color.WHITE, .2f) else ColorUtils.blendARGB(back, Color.BLACK, .28f)
        FaceKind.Look.FLIP -> if (bright(back)) 0xFF2B2F3A.toInt() else if (ColorUtils.calculateLuminance(back) < .06) ColorUtils.blendARGB(back, Color.WHITE, .16f) else ColorUtils.blendARGB(back, Color.BLACK, .5f)
        else -> if (look == FaceKind.Look.DIAL && bright(back)) INK else PAPER
    }
    /** What words and hands are drawn in. */
    val words get() = if (ink != 0) ink else if (look.ofSky) Color.WHITE else if (look == FaceKind.Look.SEGMENTS && ColorUtils.calculateContrast(MINT, back or Color.BLACK) > 4.5) MINT else on(behind)
    /** What stands out: the day of the week, or the hand for the seconds. */
    private val strong: Int get() = when {
        accent != 0 -> accent
        kind == FaceKind.CALENDAR && FloatArray(3).also { ColorUtils.colorToHSL(behind, it) }.let { it[1] > .3f && it[2] in .15f..<.9f } -> words
        else -> RED.firstOrNull { ColorUtils.calculateContrast(it, behind) >= 2.9 } ?: words
    }

    /** The second colour and that of what stands out, as they are seen. */
    val seconds get() = other
    val stands get() = if (accent == 0 && kind == FaceKind.CALENDAR && (look == FaceKind.Look.BAND || look == FaceKind.Look.RINGS)) on(back) else if (accent == 0 && kind == FaceKind.DIGITAL) (if (look == FaceKind.Look.FLIP) on(back) else words) else strong

    private fun draw(t: LocalDateTime, seconds: Tick, all: Boolean): Drawable {
        val l = Locale.getDefault()
        fun front(words: Int, strong: Int, one: Boolean) = Moving.Sketch { c, p -> Pen(c, p, l).run { when (kind) {
            FaceKind.CALENDAR -> sheet(t.toLocalDate(), words, strong, one); FaceKind.CLOCK -> hands(t, words, strong, seconds); else -> numbers(t, words, all, one, seconds == Tick.NONE || seconds == Tick.DRAWN && t.second % 2 == 0)
        } } }
        return Moving.layered(ground(), front(words, strong, false), front(-1, -1, true))
    }

    /** What is behind it, where that is not from the weather. */
    internal fun ground(): Drawable = when (look) {
        FaceKind.Look.SHADE -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(back, other))
        FaceKind.Look.BAND, FaceKind.Look.RINGS -> Moving.Sketch { c, p -> c.drawColor(other); p.color = back; c.drawRect(0f, 0f, 108f, band, p); p.color = 0x22000000; c.drawRect(0f, band, 108f, band + 1.2f, p); if (look == FaceKind.Look.RINGS) rings(c, p) }
        FaceKind.Look.FLIP -> Moving.Sketch { c, p -> c.drawColor(back); for (r in cards()) { p.color = 0x30000000; c.drawRoundRect(r.left, r.top + 1.5f, r.right, r.bottom + 1.5f, 5f, 5f, p); p.color = other; c.drawRoundRect(r, 5f, 5f, p) } }
        FaceKind.Look.GRID -> Moving.Sketch { c, p -> c.drawColor(back); p.color = ColorUtils.setAlphaComponent(on(back), 0x24); p.strokeWidth = .8f; var i = 0f; while (i <= 108) { c.drawLine(i, 0f, i, 108f, p); c.drawLine(0f, i, 108f, i, p); i += 9 } }
        FaceKind.Look.DIAL -> Moving.Sketch { c, p -> c.drawColor(back); p.color = 0x30000000; c.drawCircle(54f, 55f, 31.5f, p); p.color = other; c.drawCircle(54f, 54f, 31f, p) }
        else -> ColorDrawable(back)
    }

    // ---- Calendars ----

    private fun has(x: String) = x in shown
    /** How far down the coloured part of a sheet goes: less if there are no words in it. */
    private val band get() = if (shown.size < 2) 36f else if (look == FaceKind.Look.RINGS) 47f else 44f
    private fun rings(c: Canvas, p: Paint) = (if (shown.size < 2) 23f else 21f).let { y -> for (x in listOf(42f, 54f, 66f)) { p.color = 0x59000000; c.drawCircle(x, y + 7, 2.7f, p); p.color = 0xFFE9EBEF.toInt(); c.drawRoundRect(x - 1.4f, y - 3, x + 1.4f, y + 7, 1.4f, 1.4f, p) } }
    private fun cards(): List<RectF> = if (kind == FaceKind.CALENDAR) listOf(RectF(28f, 27f, 80f, 81f)) else when {
        has(STACKED) -> if (has(DATE)) listOf(RectF(33f, 25f, 75f, 46f), RectF(33f, 49f, 75f, 70f)) else listOf(RectF(32f, 27f, 76f, 52.5f), RectF(32f, 55.5f, 76f, 81f))
        else -> (if (has(DATE)) 32f to 63f else 37f to 71f).let { (a, b) -> listOf(RectF(24f, a, 52.5f, b), RectF(55.5f, a, 84f, b)) }
    }

    private fun Pen.sheet(d: LocalDate, ink: Int, strong: Int, one: Boolean) {
        val day = if (has(DAY)) d.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, l).uppercase(l) else null; val month = if (has(MONTH)) d.month.getDisplayName(TextStyle.SHORT_STANDALONE, l).uppercase(l) else null; val date = if (has(DATE)) String.format(l, "%d", d.dayOfMonth) else null
        when (look) {
            FaceKind.Look.BAND, FaceKind.Look.RINGS -> {
                val head = if (shown.size < 2) null else day ?: month; val rest = listOfNotNull(date, month.takeIf { it != head }, day.takeIf { it != head })
                if (head != null) put(listOf(Line(head, if (look == FaceKind.Look.RINGS) 12f else 14f, if (one) ink else if (accent != 0) accent else on(back))), if (look == FaceKind.Look.RINGS) 31f else 24f, band, 36f)
                put(rest.map { Line(it, if (it == date) (if (rest.size > 1) 27f else if (head == null) 42f else 36f) else if (date == null) 20f else 11f, ink) }, band + 2, if (rest.size > 1) 87f else 86f, 46f, 4f)
            }
            FaceKind.Look.MONTH -> { put(listOfNotNull((day ?: month)?.let { Line(listOfNotNull(day, month).joinToString(" "), if (date == null) 17f else 11f, strong) }, date?.let { Line(it, 27f, ink) }), 23f, 61f, 48f, 4f); dots(d, ink, strong) }
            else -> {
                val many = listOfNotNull(day, date, month).size; val small = if (date == null) (if (many == 1) 24f else 20f) else if (many > 2) 12f else 14f; val room = if (look == FaceKind.Look.FLIP) 44f else 54f
                put(listOfNotNull(day?.let { Line(it, small, strong) }, date?.let { Line(it, if (many == 1) 50f else if (many == 2) 40f else 31f, ink) }, month?.let { Line(it, small, if (day == null) strong else ink) }), 18f, 90f, room)
                if (look == FaceKind.Look.FLIP && !one && date != null) fold(cards()[0])
            }
        }
    }
    /** All days of the month, and where in it this one is. */
    private fun Pen.dots(d: LocalDate, ink: Int, strong: Int) {
        val first = d.withDayOfMonth(1); val skip = (first.dayOfWeek.value - WeekFields.of(l).firstDayOfWeek.value + 7) % 7; val rows = (skip + d.lengthOfMonth() + 6) / 7; val gap = if (rows > 5) 3.9f else 4.6f
        val back = android.text.TextUtils.getLayoutDirectionFromLocale(l) == android.view.View.LAYOUT_DIRECTION_RTL
        for (i in 0 until d.lengthOfMonth()) { val at = (skip + i) % 7; val x = 54 + (if (back) 3 - at else at - 3) * 6f; val now = i + 1 == d.dayOfMonth; p.color = if (now) strong else ColorUtils.setAlphaComponent(ink, 0x73); c.drawCircle(x, 63.5f + (skip + i) / 7 * gap, if (now) 2.7f else 1.5f, p) }
    }
    /** The line across a card where it turns over. */
    private fun Pen.fold(r: RectF) { p.color = if (bright(other)) 0x40000000 else 0x8C000000.toInt(); c.drawRect(r.left, r.centerY() - .6f, r.right, r.centerY() + .6f, p) }

    // ---- Clocks ----

    private fun Pen.hands(t: LocalDateTime, ink: Int, strong: Int, seconds: Tick) {
        p.strokeCap = Paint.Cap.ROUND
        fun ray(turn: Float, from: Float, to: Float, wide: Float, color: Int) {
            val a = turn * 2 * PI - PI / 2; p.strokeWidth = wide; p.color = color
            c.drawLine(54 + (from * cos(a)).toFloat(), 54 + (from * sin(a)).toFloat(), 54 + (to * cos(a)).toFloat(), 54 + (to * sin(a)).toFloat(), p)
        }
        val faint = ink and 0xFFFFFF or (0x80 shl 24)
        if (way != "NONE") for (i in 0 until 12) if (way == "NUMBERS" && i % 3 == 0) { val a = i * PI / 6 - PI / 2; put(listOf(Line(String.format(l, "%d", if (i == 0) 12 else i), 11f, ink)), 54 + 24.5f * sin(a).toFloat() - 6, 54 + 24.5f * sin(a).toFloat() + 6, 20f, x = 54 + 24.5f * cos(a).toFloat()) }
            else ray(i / 12f, if (i % 3 == 0) 24f else 26f, 28f, if (i % 3 == 0) 2.6f else 1.6f, faint)
        val long = if (way == "NUMBERS") 19f else 22f
        ray((t.hour % 12 + t.minute / 60f) / 12, 0f, if (way == "NUMBERS") 12f else 14f, 4.4f, ink); ray(t.minute / 60f, 0f, long, 3f, if (seconds != Tick.NONE) ink else strong)
        p.color = ink; c.drawCircle(54f, 54f, 3f, p)
        // Starts a little behind the middle, as on a real clock.
        if (seconds == Tick.DRAWN) { ray(t.second / 60f, -6f, long + 3, 1.5f, strong); p.color = strong; c.drawCircle(54f, 54f, 1.8f, p) }
    }

    private fun Pen.numbers(t: LocalDateTime, ink: Int, all: Boolean, one: Boolean, /** Whether the colon is there. */ colon: Boolean) {
        val hour = if (all) t.hour else (t.hour + 11) % 12 + 1; val h = String.format(if (look == FaceKind.Look.SEGMENTS) Locale.ROOT else l, if (all) "%02d" else "%d", hour); val m = String.format(if (look == FaceKind.Look.SEGMENTS) Locale.ROOT else l, "%02d", t.minute)
        val date = has(DATE); val stacked = has(STACKED)
        when (look) {
            FaceKind.Look.FLIP -> cards().forEachIndexed { i, r -> put(listOf(Line(if (i == 0) h else m, if (stacked) r.height() * 1.05f else 25f, ink)), r.top, r.bottom, r.width() - 5, x = r.centerX()); if (!one) fold(r) }
            FaceKind.Look.SEGMENTS -> if (stacked) { val high = if (date) 20f else 25f; lit(h, 54f, if (date) 25f else 27f, high, ink); lit(m, 54f, if (date) 49f else 56f, high, ink) } else lit("$h:$m", 54f, if (date) 37f else 44.5f, 19f, ink, colon)
            else -> if (stacked) put(listOf(Line(h, if (date) 29f else 36f, ink), Line(m, if (date) 29f else 36f, ink)), if (date) 22f else 18f, if (date) 72f else 90f, 50f) else put(listOf(Line("$h:$m", 30f, ink)), if (date) 34f else 18f, if (date) 64f else 90f, 60f, without = if (colon) null else h.length)
        }
        // The order of a day and its number is another in each language.
        if (date) put(listOf(Line(android.icu.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "EEEd"), l).format(java.util.Date.from(t.atZone(java.time.ZoneId.systemDefault()).toInstant())), 10.5f, if (one) ink else if (accent != 0) accent else if (look == FaceKind.Look.FLIP) on(back) else ink)), if (stacked) 74f else 67f, if (stacked) 84f else 77f, if (stacked) 38f else 48f)
    }
    /** Digits of seven bars each, of which those that are off can just be made out. */
    private fun Pen.lit(s: String, mid: Float, top: Float, high: Float, ink: Int, colon: Boolean = true) {
        val wide = high * .5f; val gap = high * .17f; fun size(ch: Char) = if (ch == ':') high * .1f else wide
        var x = mid - (s.map(::size).sum() + gap * (s.length - 1)) / 2; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = high * .115f; val off = ColorUtils.setAlphaComponent(ink, if (ink == -1) 0 else 0x1C); val e = high * .1f; val half = top + high / 2
        for (ch in s) {
            if (ch == ':') { p.color = if (colon) ink else off; for (y in listOf(.32f, .68f)) c.drawCircle(x + size(ch) / 2, top + high * y, high * .065f, p) }
            else { val on = BARS[ch - '0']; val r = x + wide
                val bars = listOf(floatArrayOf(x + e, top, r - e, top), floatArrayOf(r, top + e, r, half - e), floatArrayOf(r, half + e, r, top + high - e), floatArrayOf(x + e, top + high, r - e, top + high), floatArrayOf(x, half + e, x, top + high - e), floatArrayOf(x, top + e, x, half - e), floatArrayOf(x + e, half, r - e, half))
                bars.forEachIndexed { i, b -> p.color = if (on shr i and 1 == 1) ink else off; c.drawLines(b, p) } }
            x += size(ch) + gap
        }
    }

    internal class Line(val text: String, val size: Float, val color: Int)
    internal class Pen(val c: Canvas, val p: Paint, val l: Locale) {
        /** Lines below each other, with the same space above and below all of them. */
        fun put(lines: List<Line>, top: Float, bottom: Float, wide: Float, gap: Float = 5f, x: Float = 54f, /** Which letter is left out, while all others stay where they are. */ without: Int? = null) {
            p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            val sizes = lines.map { p.textSize = it.size; val w = p.measureText(it.text); if (w > wide) it.size * wide / w else it.size }
            // Capital letters and digits are as high as this part of their size.
            var y = (top + bottom - sizes.sumOf { it * HIGH.toDouble() }.toFloat() - gap * (lines.size - 1)) / 2
            lines.zip(sizes) { a, s -> p.textSize = s; p.color = a.color; y += s * HIGH; if (without == null) c.drawText(a.text, x, y, p) else {
                val left = x - p.measureText(a.text) / 2; p.textAlign = Paint.Align.LEFT; c.drawText(a.text, 0, without, left, y, p); c.drawText(a.text, without + 1, a.text.length, left + p.measureText(a.text, 0, without + 1), y, p); p.textAlign = Paint.Align.CENTER }
                y += gap }
        }
    }

    companion object {
        const val DAY = "DAY"; const val DATE = "DATE"; const val MONTH = "MONTH"; const val SECONDS = "SECONDS"; const val BLINK = "BLINK"; const val STACKED = "STACKED"; const val TEMPERATURE = "TEMPERATURE"; const val SIGN = "SIGN"
        private const val HIGH = .72f; private const val MINT = 0xFF8CF5C0.toInt()
        internal const val PAPER = 0xFFFAFAF7.toInt(); internal const val INK = 0xFF23262E.toInt(); internal const val HEAD = 0xFFE0483A.toInt()
        private val RED = listOf(0xFFE5533D.toInt(), 0xFFFF7A63.toInt(), 0xFFFFD257.toInt())
        /** Which bars each digit is made of: from the top clockwise, then the one in the middle. */
        private val BARS = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F)
        private fun hex(c: Int) = if (c == 0) "" else "%08X".format(Locale.ROOT, c)
        private fun bright(c: Int) = ColorUtils.calculateLuminance(c or Color.BLACK) > .4
        /** White or nearly black, whichever can be read on [c]. */
        internal fun on(c: Int) = if (ColorUtils.calculateContrast(Color.WHITE, c or Color.BLACK) >= 2.9) Color.WHITE else INK

        fun read(s: String): Face? = s.split('|').takeIf { it.size >= 9 && it[0] == "mine" }?.let { a ->
            val kind = FaceKind.entries.firstOrNull { it.name == a[1] } ?: return null; val look = kind.looks.firstOrNull { it.name == a[2] } ?: return null
            fun color(i: Int) = a[i].toLongOrNull(16)?.toInt() ?: 0
            Face(kind, look, color(3).let { if (it == 0) PAPER else it }, color(4), color(5), color(6), a[7].split(',').filter(String::isNotEmpty).toSet(), a[8])
        }
        /** What one of the usual ones would be if the user had made it. */
        fun like(name: String, seconds: Boolean): Face? = read(name) ?: name.split('|').let { a -> when {
            a[0] == "own" -> OWN[a.getOrNull(1)]?.let { if (seconds && it.kind == FaceKind.CLOCK) it.copy(shown = it.shown + SECONDS) else it }
            a[0] == "weather" && a.size == 2 -> Face(FaceKind.WEATHER, if (a[1] == "sky") FaceKind.Look.SKY else if (a[1] == "dark") FaceKind.Look.SHADE else FaceKind.Look.PLAIN, if (a[1] == "dark") Moving.DARK[0] else PAPER, if (a[1] == "dark") Moving.DARK[1] else 0, shown = setOf(TEMPERATURE, SIGN))
            else -> null
        } }

        private val sheet = setOf(DAY, DATE); private val two = setOf(TEMPERATURE, SIGN)
        /** One of those that Mira came with before they could be changed. */
        fun own(kind: String): Moving = OWN.getValue(kind).timed("own|$kind", true) { false }
        internal val OWN = mapOf(
            "calendar-light" to Face(FaceKind.CALENDAR, FaceKind.Look.PLAIN, PAPER, shown = sheet), "calendar-dark" to Face(FaceKind.CALENDAR, FaceKind.Look.SHADE, Moving.DARK[0], Moving.DARK[1], shown = sheet), "calendar-blue" to Face(FaceKind.CALENDAR, FaceKind.Look.PLAIN, 0xFF3568D4.toInt(), shown = sheet),
            "clock-light" to Face(FaceKind.CLOCK, FaceKind.Look.PLAIN, PAPER), "clock-dark" to Face(FaceKind.CLOCK, FaceKind.Look.SHADE, Moving.DARK[0], Moving.DARK[1]))
        /** Some to begin with. */
        fun ready(k: FaceKind): List<Face> = when (k) {
            FaceKind.CALENDAR -> listOf(OWN.getValue("calendar-light"), OWN.getValue("calendar-dark"), OWN.getValue("calendar-blue"), Face(k, FaceKind.Look.BAND, HEAD, shown = sheet), Face(k, FaceKind.Look.RINGS, 0xFF1F8A8A.toInt(), shown = sheet), Face(k, FaceKind.Look.FLIP, 0xFFF0B429.toInt(), shown = sheet),
                Face(k, FaceKind.Look.MONTH, 0xFF5B3FA8.toInt(), accent = 0xFFFFD257.toInt(), shown = sheet), Face(k, FaceKind.Look.GRID, 0xFFFFF4CF.toInt(), shown = setOf(DATE, MONTH)))
            FaceKind.CLOCK -> listOf(OWN.getValue("clock-light"), OWN.getValue("clock-dark"), Face(k, FaceKind.Look.DIAL, 0xFF2F5FC4.toInt(), way = "NUMBERS"), Face(k, FaceKind.Look.DIAL, 0xFFD9A441.toInt(), 0xFF1E2A26.toInt()), Face(k, FaceKind.Look.SHADE, 0xFFFF8A5C.toInt(), 0xFFC4407A.toInt(), way = "NONE"), Face(k, FaceKind.Look.PLAIN, 0xFFCDE7DB.toInt(), way = "NUMBERS")).map { it.copy(shown = it.shown + SECONDS) }
            FaceKind.DIGITAL -> listOf(Face(k, FaceKind.Look.PLAIN, PAPER, shown = setOf(STACKED)), Face(k, FaceKind.Look.SHADE, Moving.DARK[0], Moving.DARK[1], shown = setOf(DATE)), Face(k, FaceKind.Look.FLIP, 0xFFE8E3D8.toInt(), shown = setOf(STACKED)), Face(k, FaceKind.Look.FLIP, 0xFF1C1F26.toInt(), shown = setOf(DATE)),
                Face(k, FaceKind.Look.SEGMENTS, 0xFF10231C.toInt(), shown = setOf(DATE)), Face(k, FaceKind.Look.SEGMENTS, 0xFFC5D3B4.toInt(), shown = setOf(STACKED)), Face(k, FaceKind.Look.SHADE, 0xFF4B6CF0.toInt(), 0xFF8A3FC9.toInt(), shown = setOf(STACKED)))
            FaceKind.WEATHER -> listOf(Face(k, FaceKind.Look.SCENE, PAPER, shown = setOf(TEMPERATURE)), Face(k, FaceKind.Look.SKY, PAPER, shown = two), Face(k, FaceKind.Look.PLAIN, PAPER, shown = two), Face(k, FaceKind.Look.SHADE, Moving.DARK[0], Moving.DARK[1], shown = two), Face(k, FaceKind.Look.PLAIN, 0xFFF0B429.toInt(), shown = setOf(TEMPERATURE)))
        }
        /** For the background, or for words. */
        val COLORS = listOf(PAPER, 0xFFFFF4CF, 0xFFFFD6DE, 0xFFCDE7DB, 0xFFCFE3FA, 0xFFF0B429, 0xFFF07F2E, 0xFFE0483A, 0xFFD13C78, 0xFF8A3FC9, 0xFF5B3FA8, 0xFF3568D4, 0xFF2A93D5, 0xFF1F8A8A, 0xFF3C9A4E, 0xFF8A6A4F, 0xFF6B7482, 0xFF2B2F3A, 0xFF000000).map { it.toInt() }
    }
}
