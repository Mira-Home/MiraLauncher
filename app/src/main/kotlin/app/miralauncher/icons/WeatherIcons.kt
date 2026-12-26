package app.miralauncher.icons

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.content.res.ResourcesCompat
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.online.Weather
import app.miralauncher.online.Weather.Sky
import app.miralauncher.ui.SkySign
import app.miralauncher.weather.WeatherFrom
import app.miralauncher.weather.WeatherWidget
import org.xmlpull.v1.XmlPullParser

/** Pictures of the weather from another app: icon packs for Breezy Weather, for Geometric Weather that it grew out of, or for Chronus. */
@SuppressLint("DiscouragedApi")
class WeatherPack internal constructor(private val pkg: String, private val res: Resources, /** Named by words, rather than by the numbers that Yahoo once gave the weather. */ private val words: Boolean, private val names: Map<String, String> = emptyMap()) {
    /** The picture for the weather with this [code], or the closest that the pack has. */
    fun sign(code: Int, day: Boolean): Drawable? = (if (words) worded(code).map { "weather_${it}_${if (day) "day" else "night"}" } else numbered(code, day).map { "weather_$it" } + "weather_na").firstNotNullOfOrNull(::picture)

    private fun picture(name: String): Drawable? = res.getIdentifier(names[name] ?: name, "drawable", pkg).let { id ->
        if (id == 0) null else try { ResourcesCompat.getDrawable(res, id, null) } catch (_: Resources.NotFoundException) { null }
    }

    companion object {
        /** What the packs of each app are found by. Whatever else they say about themselves begins with the same words. */
        private val ACTIONS = listOf("org.breezyweather.", "wangdaye.com.geometricweather.")
        private const val CHRONUS = "com.dvtonder.chronus.ICON_PACK"

        private fun worded(code: Int) = when (code) {
            0, 1 -> listOf("clear"); 2 -> listOf("partly_cloudy", "cloudy"); 45, 48 -> listOf("fog", "haze", "cloudy")
            56, 57, 66, 67 -> listOf("sleet", "rain"); in 95..99 -> listOf("thunderstorm", "thunder", "rain")
            else -> when (Weather.sky(code)) { Sky.SNOW -> listOf("snow"); Sky.RAIN -> listOf("rain"); else -> listOf("cloudy") }
        }

        private fun numbered(code: Int, day: Boolean): List<Int> {
            val clear = if (day) 32 else 31; val fair = if (day) 34 else 33; val partly = if (day) 30 else 29; val mostly = if (day) 28 else 27
            return when (code) {
                0 -> listOf(clear, fair); 1 -> listOf(fair, clear); 2 -> listOf(partly, mostly, 26); 45, 48 -> listOf(20, 21, 26)
                51, 53, 55 -> listOf(9, 11, 12); 56, 57, 66, 67 -> listOf(10, 18, 5, 12); 71, 77, 85 -> listOf(14, 13, 16); 75, 86 -> listOf(41, 43, 16)
                95 -> listOf(4, 3); 96, 99 -> listOf(3, 4)
                else -> when (Weather.sky(code)) { Sky.SNOW -> listOf(16, 14); Sky.RAIN -> listOf(12, 11); else -> listOf(26, mostly) }
            }
        }

        /** The packs that are here, by package. */
        fun installed(c: Context): Map<String, String> = (ACTIONS.map { Intent("${it}ICON_PROVIDER") } + Intent(Intent.ACTION_MAIN).addCategory(CHRONUS))
            .flatMap { c.packageManager.queryIntentActivities(it, 0) }.associate { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(c.packageManager).toString() }

        fun load(c: Context, pkg: String): WeatherPack? = try {
            val res = c.packageManager.getResourcesForApplication(pkg); val said = c.packageManager.getApplicationInfo(pkg, PackageManager.GET_META_DATA).metaData
            val words = ACTIONS.any { c.packageManager.queryIntentActivities(Intent("${it}ICON_PROVIDER").setPackage(pkg), 0).isNotEmpty() }
            val list = ACTIONS.firstNotNullOfOrNull { a -> said?.getInt("${a}DRAWABLE_FILTER", 0)?.takeIf { it != 0 } }
            WeatherPack(pkg, res, words, if (list == null) emptyMap() else renamed(res, list))
        } catch (_: PackageManager.NameNotFoundException) { null }

        /** Packs may call their pictures something else, and then have a list of what each stands for. */
        private fun renamed(res: Resources, list: Int): Map<String, String> {
            val all = HashMap<String, String>()
            try { res.getXml(list).use { x ->
                while (x.next() != XmlPullParser.END_DOCUMENT) if (x.eventType == XmlPullParser.START_TAG && x.name == "item") x.getAttributeValue(null, "name")?.let { n -> x.getAttributeValue(null, "value")?.let { all[n] = it } }
            } } catch (_: Exception) { } // Whatever is wrong with another app's files, the usual names may do.
            return all
        }
    }
}

/** Icons that show the weather at the place the user has chosen, as far as it is known, or what a weather widget shows. Some sun and some clouds stand for weather that is not known. */
object WeatherIcons {
    /** Mira's own, by the ground they are on. */
    val OWN = mapOf("sky" to R.string.weather_icon_sky, "light" to R.string.weather_icon_light, "dark" to R.string.weather_icon_dark)
    /** For the picture of a pack with nothing behind it. */
    const val ALONE = "alone"

    fun of(c: Context, ground: String, from: String?): Moving? {
        if (ground !in OWN && (ground != ALONE || from == null)) return null
        val pack = from?.let { WeatherPack.load(c, it) ?: return null }
        fun now() = Weather.at(c, false) { }
        fun widget() = if (WeatherFrom.ready(c) == WeatherFrom.WIDGET) App.of(c).weatherWidget else null
        return Moving(listOfNotNull("weather", ground, from).joinToString("|"), false, ground == ALONE, false, { widget()?.moment?.let { listOf(it, light(java.time.LocalTime.now())) } ?: now()?.run { listOf(this.now, code, day, if (day || sky != Sky.CLEAR) 0 else java.time.LocalDate.now()) } ?: "" }) { t, _ ->
            val w = now(); val sign = pack?.sign(w?.code ?: SkySign.PARTLY, w?.day ?: true)
            // Only its own picture can say what the weather is on a widget.
            if (ground == ALONE) widget()?.glance(null)?.sign ?: sign else tile(c, ground, w, sign, widget()?.takeIf { it.moment != null }, t)
        }
    }

    /** A widget does not say whether it is day. */
    private fun light(t: java.time.LocalTime) = t.hour in 6..18
    private fun colors(w: Weather?, day: Boolean): IntArray = if (!day) intArrayOf(0xFF1B2447.toInt(), 0xFF3D4A7C.toInt()) else when (w?.sky) {
        null, Sky.CLEAR -> intArrayOf(0xFF2F7DE1.toInt(), 0xFF6DB3F2.toInt()); Sky.CLOUDS -> if (w.code == SkySign.PARTLY) intArrayOf(0xFF3F82CF.toInt(), 0xFF86B4DE.toInt()) else intArrayOf(0xFF5E7389.toInt(), 0xFF93A5B5.toInt())
        Sky.FOG -> intArrayOf(0xFF75808A.toInt(), 0xFFA0A9B0.toInt()); Sky.RAIN -> intArrayOf(0xFF3B5876.toInt(), 0xFF6C8AA8.toInt())
        Sky.SNOW -> intArrayOf(0xFF5B86AE.toInt(), 0xFF9DBDD6.toInt()); Sky.STORM -> intArrayOf(0xFF343A56.toInt(), 0xFF5D6485.toInt())
    }

    private fun tile(c: Context, ground: String, w: Weather?, sign: Drawable?, widget: WeatherWidget?, t: java.time.LocalDateTime): Drawable {
        val ink = if (ground == "light") 0xFF23262E.toInt() else 0xFFFFFFFF.toInt(); val sun = if (ground == "light") 0xFFF0A020.toInt() else 0xFFFFD257.toInt()
        val back = when (ground) { "light" -> ColorDrawable(0xFFFAFAF7.toInt()); "dark" -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, Moving.DARK); else -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors(w, w?.day ?: (widget == null || light(t.toLocalTime())))) }
        fun front(ink: Int, sun: Int, cloud: Int, moon: Int) = Moving.Sketch { s, p ->
            val shown = widget?.glance(ink); val text = shown?.text ?: w?.text(c)
            // With no temperature below it, the sign goes to the middle.
            val y = if (text == null) 54f else 46f
            fun put(d: Drawable, x: Float, y: Float, side: Float) { d.setBounds((x - side / 2).toInt(), (y - side / 2).toInt(), (x + side / 2).toInt(), (y + side / 2).toInt()); d.draw(s) }
            // The picture from a widget has no empty space around it.
            if (shown != null) shown.sign?.let { put(it, 54f, y, 32f) } else put(sign ?: SkySign(c, w?.code ?: SkySign.PARTLY, w?.day ?: true, ink, sun, cloud, moon, t), 54f, y, if (sign != null) 38f else 40f)
            if (text != null) degrees(s, p, text.replace(" ", ""), ink, shown != null && shown.sign == null)
        }
        // What the picture of a pack looks like in one colour has to be found out from its picture.
        return Moving.layered(back, front(ink, sun, if (ground == "light") 0xFF66717E.toInt() else ink, if (ground == "light") 0xFF6F7FB5.toInt() else 0xFFF5EBC4.toInt()), if (if (widget != null) widget.plain || widget.glance(null)?.sign == null else sign == null) front(-1, -1, -1, -1) else null)
    }

    /** [alone]: there is no picture above it. */
    private fun degrees(c: Canvas, p: Paint, text: String, ink: Int, alone: Boolean) {
        p.color = ink; p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); p.textSize = if (alone) 30f else 20f; p.textAlign = Paint.Align.LEFT
        // The number is in the middle; the small sign after it, or a minus before it, would pull it aside. A letter after it is a part of it.
        val letter = text.last().isLetter(); val digits = if (letter) text else text.filter(Char::isDigit); val before = text.substringBefore(digits, ""); val after = text.substringAfter(digits, "")
        val wide = p.measureText(digits) / 2 + maxOf(p.measureText(before), p.measureText(after)); val room = (if (alone) 28f else ROOM) - (if (letter) 4 else 0); if (wide > room) p.textSize *= room / wide
        c.drawText(text, 54f - p.measureText(before) - p.measureText(digits) / 2, if (alone) 54f + p.textSize * .36f else 81f, p)
    }

    /** To either side of the middle. Icons are narrower down there in most shapes, and a letter reaches further down than a small sign. */
    private const val ROOM = 19f
}
