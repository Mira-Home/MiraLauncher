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
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import app.miralauncher.R
import app.miralauncher.online.Weather
import app.miralauncher.online.Weather.Sky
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

/** Icons that show the weather at the place the user has chosen, as far as it is known. */
object WeatherIcons {
    /** Mira's own, by the ground they are on. */
    val OWN = mapOf("sky" to R.string.weather_icon_sky, "light" to R.string.weather_icon_light, "dark" to R.string.weather_icon_dark)
    /** For the picture of a pack with nothing behind it. */
    const val ALONE = "alone"

    fun of(c: Context, ground: String, from: String?): Moving? {
        if (ground !in OWN && (ground != ALONE || from == null)) return null
        val pack = from?.let { WeatherPack.load(c, it) ?: return null }
        fun now() = Weather.at(c, false) { }
        return Moving(listOfNotNull("weather", ground, from).joinToString("|"), false, ground == ALONE, false, { now()?.run { Triple(this.now, code, day) } ?: "" }) { _, _ ->
            val w = now(); val sign = pack?.sign(w?.code ?: PARTLY, w?.day ?: true)
            if (ground == ALONE) sign else tile(c, ground, w, sign)
        }
    }

    /** Some sun and some clouds stand for weather that is not known. */
    private const val PARTLY = 2

    private fun colors(w: Weather?): IntArray = if (w?.day == false) intArrayOf(0xFF1B2447.toInt(), 0xFF3D4A7C.toInt()) else when (w?.sky) {
        null, Sky.CLEAR -> intArrayOf(0xFF2F7DE1.toInt(), 0xFF6DB3F2.toInt()); Sky.CLOUDS -> if (w.code == PARTLY) intArrayOf(0xFF3F82CF.toInt(), 0xFF86B4DE.toInt()) else intArrayOf(0xFF5E7389.toInt(), 0xFF93A5B5.toInt())
        Sky.FOG -> intArrayOf(0xFF75808A.toInt(), 0xFFA0A9B0.toInt()); Sky.RAIN -> intArrayOf(0xFF3B5876.toInt(), 0xFF6C8AA8.toInt())
        Sky.SNOW -> intArrayOf(0xFF5B86AE.toInt(), 0xFF9DBDD6.toInt()); Sky.STORM -> intArrayOf(0xFF343A56.toInt(), 0xFF5D6485.toInt())
    }

    private fun tile(c: Context, ground: String, w: Weather?, sign: Drawable?): Drawable {
        val ink = if (ground == "light") 0xFF23262E.toInt() else 0xFFFFFFFF.toInt(); val sun = if (ground == "light") 0xFFF0A020.toInt() else 0xFFFFD257.toInt()
        val back = when (ground) { "light" -> ColorDrawable(0xFFFAFAF7.toInt()); "dark" -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, Moving.DARK); else -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors(w)) }
        return AdaptiveIconDrawable(back, Moving.Sketch { s, p ->
            // With no temperature below it, the sign goes to the middle.
            val y = if (w == null) 54f else 46f
            fun put(d: Drawable, x: Float, y: Float, side: Float) { d.setBounds((x - side / 2).toInt(), (y - side / 2).toInt(), (x + side / 2).toInt(), (y + side / 2).toInt()); d.draw(s) }
            fun own(id: Int, color: Int, x: Float, y: Float, side: Float) = put(ContextCompat.getDrawable(c, id)!!.mutate().apply { setTint(color) }, x, y, side)
            if (sign != null) put(sign, 54f, y, 38f)
            else if (w == null || w.code == PARTLY) { own(if (w?.day == false) R.drawable.ic_page_night else R.drawable.ic_sun, sun, 64f, y - 7, 26f); own(R.drawable.ic_cloud, if (ground == "light") 0xFF7C8894.toInt() else ink, 50f, y + 3, 38f) }
            else own(app.miralauncher.ui.Signs.of(w.sky, w.day), if (w.sky == Sky.CLEAR) sun else ink, 54f, y, 36f)
            if (w != null) degrees(s, p, c.getString(R.string.degrees, w.now), ink)
        })
    }

    private fun degrees(c: Canvas, p: Paint, text: String, ink: Int) {
        p.color = ink; p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); p.textSize = 20f; p.textAlign = Paint.Align.LEFT
        // The number is in the middle; the small sign after it, or a minus before it, would pull it aside.
        val digits = text.filter(Char::isDigit); val before = p.measureText(text.substringBefore(digits, ""))
        c.drawText(text, 54f - before - p.measureText(digits) / 2, 82f, p)
    }
}
