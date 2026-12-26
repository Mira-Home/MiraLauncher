package app.miralauncher.weather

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
    /** A number that may be a temperature. It is sure to be one if it comes with a sign for [degrees]. [size]: how large it is written. */
    class Number(val spot: Spot, val value: Int, val kelvin: Boolean, val degrees: Boolean, val text: String, val size: Float)
    /** [likely]: its name does not speak against it. */
    class Picture(val spot: Spot, val view: ImageView) { val likely get() = !OTHER.containsMatchIn(spot.name) }
    /** Buttons, and signs for just the wind and such. */
    private val OTHER = Regex("(?i)btn|button|refresh|reload|update|sync|setting|config|gear|locat|gps|menu|arrow|wind(?!ow)|humid|pressure|sunrise|sunset|background")

    private const val SIGN = "[°º˚]\\s?[CFcf]?(?!\\p{L})|℃|℉"
    /** 23°, -3 °C, 73F, 21.5℃, 294 K. A dash between two numbers is not a minus. */
    private val DEGREES = Regex("((?<![\\p{Nd}°º˚CF℃℉]\\s?)[-−–]\\s?)?(?<![\\p{Nd}.,٫])(\\p{Nd}{1,3})(?:[.,٫](\\p{Nd}{1,2}))?(?:\\s?($SIGN)|([CF])(?!\\p{L})|\\s?(K)(?!\\p{L}))")
    private val ALONE = Regex("([-−–]\\s?)?(\\p{Nd}{1,3})(?:[.,٫](\\p{Nd}{1,2}))?")
    private val ONLY_SIGN = Regex("\\s?(?:$SIGN|K|C|F)")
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
        return texts.flatMapIndexed { i, (x, s, text) ->
            val sure = DEGREES.findAll(text).mapIndexedNotNull { n, m ->
                val k = m.groupValues[6].isNotEmpty(); val value = number(m) ?: return@mapIndexedNotNull null
                if (value !in if (k) 150..350 else -99..150) null else Number(s.copy(part = n), value, k, true, text, x.textSize)
            }.toList()
            if (sure.isNotEmpty()) sure
            // Some write the sign for degrees by itself, smaller than the number.
            else ALONE.matchEntire(text)?.let { m -> val sign = texts.getOrNull(i + 1)?.third?.takeIf { ONLY_SIGN.matches(it) }
                number(m)?.takeIf { it in if (sign == "K") 150..350 else -99..150 }?.let { listOf(Number(s, it, sign == "K", sign != null, text, x.textSize)) } }.orEmpty()
        }
    }

    /** With the digits of any language, and rounded as everywhere in Mira. */
    private fun number(m: MatchResult): Int? {
        fun digits(s: String) = s.map { Character.digit(it, 10) }.joinToString("")
        val x = "${digits(m.groupValues[2])}.${digits(m.groupValues[3]).ifEmpty { "0" }}".toDoubleOrNull() ?: return null
        return Math.round(if (m.groupValues[1].isEmpty()) x else -x).toInt()
    }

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
