package app.miralauncher.weather

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import app.miralauncher.online.Degrees
import java.util.Locale
import kotlin.math.abs

/**
 * Where something is on a widget: the [nth] with this [name] in the app that made it, or else by its way down from the top. [part]: which of
 * several numbers in one text. By that it is found again once the widget has changed.
 */
data class Spot(val name: String, val nth: Int, val path: String, val part: Int = 0) {
    fun write() = "$name|$nth|$path|$part"
    companion object { fun read(s: String): Spot? = s.split('|').takeIf { it.size == 4 }?.let { (name, n, path, p) -> Spot(name, n.toIntOrNull() ?: return null, path, p.toIntOrNull() ?: return null) } }
}

/** Finds temperatures and pictures on the widgets of other apps, which are made of plain views that anybody can look at who shows them. */
object WidgetReader {
    /**
     * A number that may be a temperature. It is sure to be one if it comes with a sign for [degrees]. [unit]: null if the widget does not say.
     * [size]: how large it is written.
     */
    class Number(val spot: Spot, val exact: Double, val unit: Degrees?, val degrees: Boolean, val text: String, val size: Float) {
        /** As it is on the widget, or in another unit. If the widget does not say which one it has, it most likely has that of the phone. */
        fun text(c: Context, to: Degrees? = null): String {
            val from = unit ?: Degrees.ofPhone(); val x = if (to == null || to == from) exact else to.from(from.celsius(exact))
            return c.getString((to ?: unit ?: Degrees.CELSIUS).written, Math.round(x).toInt())
        }
    }
    /** [likely]: its name does not speak against it. */
    class Picture(val spot: Spot, val view: ImageView) { val likely get() = !OTHER.containsMatchIn(spot.name) }
    /** Buttons, and signs for just the wind and such. */
    private val OTHER = Regex("(?i)btn|button|refresh|reload|update|sync|setting|config|gear|locat|gps|menu|arrow|wind(?!ow)|humid|pressure|sunrise|sunset|background")

    /** How the units are written after a number, in all languages of Android. The Latin letters may be small if there is a sign for degrees. */
    private val UNITS = mapOf(
        Degrees.CELSIUS to "C Celsius С م مئوية ሴ চেঃ 𞤅 से ಸೆ സെ ସେ செ సెల్సి ຊີ සෙල් अंसे سيلسيس", Degrees.FAHRENHEIT to "F Fahrenheit Ф ف فهرنهايت ፋ ফা 𞤊 फ़ेरन फेरन फॅ फा फ ফাঃ فارن ಫ್ಯಾ ഫാ ଫା ஃபா ఫా ຟ ෆැර",
        Degrees.KELVIN to "K Kelvin К كلفن ኬ কেলভিন 𞤑 Կ ಕೆ கெல் కె 克耳文 කෙල් කෙ के ڪيلونز").flatMap { (u, all) -> all.split(' ').map { it to u } }.toMap()
    /** Words for degrees that some languages have in place of the sign. */
    private const val DEGREE = "gradë|ອົງສາ|درجة|ڊگريز?"
    private const val NUMBER = "([0-9]{1,3})(?:[.,٫]([0-9]{1,2}))?"
    private const val WORD = "\\p{L}[\\p{L}\\p{M}\\u200D]*"
    /** 23°, -3 °C, 73F, 21.5°, 294 K, 270°K, and with a word or a short form of it in between. A dash between two numbers is not a minus. */
    private val DEGREES = Regex("((?<![0-9°CF] ?)- ?)?(?<![0-9.,٫])$NUMBER(?: ?°( ?)($WORD)?(?! ?[0-9]{1,2} ?['′’])| ?(?:(?:st\\.|د|($DEGREE)) ($WORD)|($DEGREE)(?!\\p{L})|($WORD)))")
    /** Some languages have all of it before the number. */
    private val BEFORE = Regex("(?:($WORD)?°($WORD)?|($WORD)\\.?)(?: ʻe)? ?(- ?)?$NUMBER°?")
    private val ALONE = Regex("(- ?)?$NUMBER")
    private val ONLY_SIGN = Regex("°? ?($WORD)?\\.?")
    /** Where a place is or the wind comes from, such as 52°N. */
    private val COMPASS = Regex("[NESWO]{1,3}")
    /** Marks for the direction of writing, which cannot be seen. */
    private val MARKS = Regex("[\\u200E\\u200F\\u061C\\u202A-\\u202E\\u2066-\\u2069]")

    /** All that can be seen, from the top to the bottom. */
    private fun walk(v: View, path: String, names: HashMap<String, Int>, f: (View, Spot) -> Unit) {
        if (v.visibility != View.VISIBLE || v.alpha == 0f) return
        val name = if (v.id == View.NO_ID) "" else try { v.resources.getResourceEntryName(v.id) } catch (_: Resources.NotFoundException) { "" }
        val nth = if (name.isEmpty()) 0 else names.merge(name, 1, Int::plus)!! - 1
        f(v, Spot(name, nth, path))
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), "$path.$i", names, f)
    }

    fun numbers(v: View): List<Number> {
        val texts = ArrayList<Triple<TextView, Spot, String>>()
        walk(v, "", HashMap()) { x, s -> if (x is TextView && x !is TextClock && x !is Chronometer) x.text?.replace(MARKS, "")?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }?.let { texts += Triple(x, s, it) } }
        val all = texts.flatMapIndexed { i, (x, s, text) ->
            val t = plain(text); val next = texts.getOrNull(i + 1)?.third?.let(::plain)
            fun one(n: Int, m: List<String>, unit: Degrees?, sure: Boolean) = Number(s.copy(part = n), "${m[1]}.${m[2].ifEmpty { "0" }}".toDouble().let { if (m[0].isEmpty()) it else -it }, unit, sure, text, x.textSize)
            val sure = DEGREES.findAll(t).mapNotNull { m ->
                val g = m.groupValues; val inWords = (g[6] + g[8]).isNotEmpty(); val word = g[7] + g[9]
                if (word.isEmpty() && !inWords) {
                    if (g[4].isEmpty() && COMPASS.matches(g[5])) return@mapNotNull null
                    val before = t.take(m.range.first).trimEnd(' ', '.').takeLastWhile { it.isLetter() || it.category in MARKED }
                    m to (unit(g[5], true) ?: if (g[5].isEmpty()) unit(before, true) else null)
                } else {
                    // Without anything for degrees, "5 K" is something else.
                    val unit = unit(word, false); if (inWords || unit != null && (unit != Degrees.KELVIN || g[2].length == 3)) m to unit else null
                }
            }.toList().mapIndexed { n, (m, unit) -> one(n, m.groupValues.drop(1), unit, true) }
            if (sure.isNotEmpty()) return@flatMapIndexed sure
            BEFORE.matchEntire(t)?.let { m ->
                val (a, b, alone) = m.destructured; val said = a + b; val unit = if (said == "S") Degrees.CELSIUS else unit(said + alone, true)
                if (if (alone.isEmpty()) unit != null || said.isEmpty() else unit == Degrees.KELVIN && m.groupValues[5].length == 3) return@flatMapIndexed listOf(one(0, m.groupValues.drop(4), unit, true))
            }
            // Some write the sign for degrees by itself, smaller than the number.
            ALONE.matchEntire(t)?.let { m -> val sign = next?.let(ONLY_SIGN::matchEntire)?.takeIf { next.isNotEmpty() }; val unit = sign?.let { unit(it.groupValues[1], '°' in next) }
                listOf(one(0, m.groupValues.drop(1), unit, unit != null || sign != null && '°' in next)) }.orEmpty()
        }
        // One that does not say is in the same unit as the others.
        val said = (all.mapNotNull { it.unit } + texts.mapNotNull { (_, _, t) -> plain(t).takeIf { '°' in it }?.let(ONLY_SIGN::matchEntire)?.let { unit(it.groupValues[1], true) } }).distinct().singleOrNull()
        return all.map { n -> (n.unit ?: said ?: Degrees.KELVIN.takeIf { n.degrees && n.exact in 180.0..340.0 })?.let { Number(n.spot, n.exact, it, n.degrees, n.text, n.size) } ?: n }
    }

    private fun unit(word: String, sign: Boolean) = UNITS[if (sign && word.length == 1) word.uppercase(Locale.ROOT) else word]
    private val MARKED = listOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)

    /** With the digits of any language, and what looks the same written the same. */
    private fun plain(s: String): String = buildString {
        s.codePoints().forEach { c -> when {
            Character.isDigit(c) -> append(Character.digit(c, 10)); Character.isWhitespace(c) || Character.isSpaceChar(c) -> append(' ')
            c == '−'.code || c == '–'.code -> append('-'); c == 'º'.code || c == '˚'.code -> append('°'); c == '℃'.code -> append("°C"); c == '℉'.code -> append("°F"); c == 0x212A -> append('K')
            else -> appendCodePoint(c)
        } }
    }.replace(Regex(" {2,}"), " ").trim()

    /** What may be a sign for the weather: about as wide as it is high, and neither a dot nor what other things lie on. */
    fun pictures(v: View): List<Picture> {
        val all = ArrayList<Picture>(); val small = 14 * v.resources.displayMetrics.density
        walk(v, "", HashMap()) { x, s -> if (x is ImageView && x.drawable != null && minOf(x.width, x.height) >= small && x.width <= v.width * .55f && x.width in x.height / 2..x.height * 2 && !plate(x)) all += Picture(s, x) }
        return all
    }

    /** Whether it is just a ground for something: filled up to near its corners, all in one colour or slowly going over into another. */
    private fun plate(v: ImageView): Boolean {
        val n = 24; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        try { v.draw(Canvas(b).apply { scale(n / v.width.toFloat(), n / v.height.toFloat()) }) } catch (_: IllegalArgumentException) { return false } // only screens can show this one
        val all = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }; b.recycle()
        fun near(a: Int, b: Int) = listOf(24, 16, 8, 0).all { abs((a ushr it and 255) - (b ushr it and 255)) < 20 }
        val inside = n / 8 until n - n / 8; val ends = listOf(inside.first, inside.last)
        return ends.all { y -> ends.all { x -> Color.alpha(all[y * n + x]) > 8 } } && inside.all { y -> inside.all { x -> val c = all[y * n + x]; (x == inside.last || near(c, all[y * n + x + 1])) && (y == inside.last || near(c, all[(y + 1) * n + x])) } }
    }

    /** The one that was at [spot] before the widget changed. */
    fun <T> List<T>.again(spot: Spot, of: (T) -> Spot): T? =
        firstOrNull { of(it) == spot } ?: (if (spot.name.isEmpty()) null else firstOrNull { of(it).run { name == spot.name && nth == spot.nth && part == spot.part } }) ?: firstOrNull { of(it).run { path == spot.path && part == spot.part } } ?: singleOrNull()
}
