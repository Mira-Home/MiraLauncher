package app.miralauncher.icons

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RotateDrawable
import android.os.Build
import android.os.Bundle
import androidx.core.content.res.ResourcesCompat
import app.miralauncher.R
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Which layers of a clock are its hands, and the time they show in the picture as it comes. Hands turn by their level, one for each minute. */
class Hands(val hour: Int, val minute: Int, val second: Int, val atHour: Int, val atMinute: Int, val atSecond: Int = 0) {
    /** Without [seconds], that hand is taken away: one that stands still would be wrong. */
    fun set(d: Drawable, t: LocalDateTime, seconds: Boolean = false): Drawable = d.mutate().also {
        layers(if (it is AdaptiveIconDrawable) it.foreground else it, t, seconds)
        if (Build.VERSION.SDK_INT >= 33 && it is AdaptiveIconDrawable) layers(it.monochrome, t, seconds)
    }

    private fun layers(d: Drawable?, t: LocalDateTime, seconds: Boolean) {
        d as? LayerDrawable ?: return
        // How far each of them turns with one level, which tells what hand it is. In the icon of one colour, some clocks have theirs in another order than they say.
        val turns = List(d.numberOfLayers) { i -> (d.getDrawable(i) as? RotateDrawable)?.let { abs(it.toDegrees - it.fromDegrees) / 10000 } }
        fun like(i: Int, by: Float) = turns.getOrNull(i)?.let { abs(it - by) < by * .05f } == true
        fun find(i: Int, by: Float) = if (like(i, by)) i else turns.indices.firstOrNull { like(it, by) } ?: if (HANDS.any { like(i, it) }) -1 else i
        fun level(i: Int, to: Int) { if (i in turns.indices) d.getDrawable(i)?.level = to }
        val (h, m, s) = HANDS.zip(listOf(hour, minute, second)) { by, i -> find(i, by) }
        level(h, (t.hour + 12 - atHour) % 12 * 60 + t.minute)
        level(m, t.hour % 12 * 60 + (t.minute + 60 - atMinute) % 60)
        if (seconds) level(s, (t.second + 60 - atSecond) % 60 * 10) else if (s in turns.indices) d.setDrawable(s, null)
    }

    override fun toString() = "$hour,$minute,$second,$atHour,$atMinute" + if (atSecond == 0) "" else ",$atSecond"
    companion object {
        /** By how many degrees the hands for the hour, the minute and the second turn with each level, of which there are 60 to the hour for the first two, and ten to the second, as in Android's own launcher. */
        private val HANDS = listOf(.5f, 6f, .6f)
        fun read(s: String): Hands? = s.split(',').mapNotNull(String::toIntOrNull).takeIf { it.size in 5..6 }?.let { Hands(it[0], it[1], it[2], it[3], it[4], it.getOrElse(5) { 0 }) }
    }
}

/** What becomes of the hand for the seconds: a clock has none, or it has one that is drawn [APART] from it, or it is part of the picture. The same goes for a colon that flashes, except that it stays there where nothing moves. */
enum class Tick { NONE, APART, DRAWN }

/** An icon that shows the date, the time or the weather. Every kind has a [name], which stands in place of a picture where the user has chosen it for something. */
class Moving(val name: String, val clock: Boolean, /** Drawn like any icon of a pack, rather than cut to the icon shape. */ val packed: Boolean, /** Whether it has a hand for the seconds. */ val ticks: Boolean, /** For one that shows the weather: what it is now. */ private val weather: (() -> Any)? = null, private val apart: Boolean = false, /** Its hand for the seconds is the user's choice for this one, whatever the others have. */ val sure: Boolean = false, /** What changes each second is not a hand but the colon, which is there every other one. */ val blinks: Boolean = false, private val make: (LocalDateTime, Tick) -> Drawable?) {
    /** [seconds]: with the hand for them, if it has one. */
    fun draw(t: LocalDateTime, seconds: Boolean = false) = make(t, if (seconds && ticks) Tick.DRAWN else if (seconds && apart) Tick.APART else Tick.NONE)
    /** The same one without its hand for the seconds. [apart]: as that is drawn on it. */
    fun calm(apart: Boolean = false) = Moving(name, clock, packed, false, weather, apart, sure, blinks, make)
    /** The same as it is at [t], whatever the time is. */
    fun still(t: LocalDateTime) = Moving(name, clock, packed, false, weather, apart, sure, blinks) { _, s -> make(t, s) }
    /** The same for as long as the icon looks the same. */
    fun moment(t: LocalDateTime, seconds: Boolean = false): Any = weather?.invoke() ?: if (clock) t.truncatedTo(if (seconds && ticks) ChronoUnit.SECONDS else ChronoUnit.MINUTES) else t.toLocalDate()
    val ofWeather get() = weather != null
    fun bytes() = (MARK + name).toByteArray()

    companion object {
        /** Light enough to be seen on a dark drawer or wallpaper, where a darker tile vanishes and leaves an icon that looks too small. */
        internal val DARK = intArrayOf(0xFF464F64.toInt(), 0xFF282E3C.toInt())
        private const val MARK = "mira-moving-icon|"
        private const val CLOCK = "com.android.launcher3."

        fun isOne(b: ByteArray) = b.size in MARK.length..500 && String(b, 0, MARK.length) == MARK

        /** What [bytes] once stood for, unless it was from an icon pack or an app that is gone. */
        fun read(c: Context, b: ByteArray): Moving? = if (isOne(b)) of(c, String(b).removePrefix(MARK)) else null

        fun of(c: Context, name: String): Moving? {
            val part = name.split('|')
            return when (part[0]) {
                "own" -> part.getOrNull(1)?.takeIf { it in Face.OWN }?.let(::own)
                "mine" -> Face.read(name)?.moving(c)
                "weather" -> part.getOrNull(1)?.let { WeatherIcons.of(c, it, part.getOrNull(2)) }
                "app" -> part.getOrNull(1)?.let(ComponentName::unflattenFromString)?.let { ofApp(c, it) }
                "pack" -> if (part.size < 4) null else try {
                    val pack = IconPack(part[1], c.packageManager.getResourcesForApplication(part[1]))
                    if (part[2] == "calendar") pack.calendar(part[3]) else part.getOrNull(4)?.let(Hands::read)?.let { pack.clock(part[3], it) }
                } catch (_: PackageManager.NameNotFoundException) { null }
                else -> null
            }
        }

        /** One of those that Mira came with before they could be changed. */
        fun own(kind: String): Moving = Face.own(kind)

        /** An icon in layers. [one]: the picture in one colour, for where Android knows of that. */
        internal fun layered(back: Drawable, front: Drawable, one: Drawable?) = if (Build.VERSION.SDK_INT >= 33) AdaptiveIconDrawable(back, front, one) else AdaptiveIconDrawable(back, front)

        /** The app's own icon, if it says that it has one that moves, in the way that Android's own launcher understands. */
        fun ofApp(c: Context, app: ComponentName): Moving? = try {
            val info = c.packageManager.getActivityInfo(app, PackageManager.GET_META_DATA)
            if (info.metaData == null && info.applicationInfo.metaData == null) null
            else c.packageManager.getResourcesForApplication(info.applicationInfo).let { ofData("app|${app.flattenToString()}", app.packageName, it, info.metaData, info.applicationInfo.metaData) }
        } catch (_: PackageManager.NameNotFoundException) { null }

        @SuppressLint("Recycle")
        internal fun ofData(name: String, pkg: String, res: Resources, own: Bundle?, whole: Bundle?): Moving? {
            fun picture(id: Int) = if (id == 0) null else try { ResourcesCompat.getDrawable(res, id, null) } catch (_: Resources.NotFoundException) { null }
            // The first is how Google's calendar says it, the second the way that Nova has laid down for all calendar apps and launchers.
            val days = own?.run { getInt("$pkg.dynamic_icons", 0).takeIf { it != 0 } ?: getInt("com.teslacoilsw.launcher.calendarIconArray", 0) } ?: 0
            if (days != 0) return Moving(name, false, false, false) { t, _ ->
                try { res.obtainTypedArray(days).run { try { if (t.dayOfMonth > length()) null else picture(getResourceId(t.dayOfMonth - 1, 0)) } finally { recycle() } } } catch (_: RuntimeException) { null } // Whatever is wrong with another app's files.
            }
            val clock = whole?.getInt("${CLOCK}LEVEL_PER_TICK_ICON_ROUND", 0) ?: 0
            if (clock == 0) return null
            val hands = whole!!.run { Hands(getInt("${CLOCK}HOUR_LAYER_INDEX", -1), getInt("${CLOCK}MINUTE_LAYER_INDEX", -1), getInt("${CLOCK}SECOND_LAYER_INDEX", -1), getInt("${CLOCK}DEFAULT_HOUR", 0), getInt("${CLOCK}DEFAULT_MINUTE", 0), getInt("${CLOCK}DEFAULT_SECOND", 0)) }
            return Moving(name, true, false, hands.second >= 0) { t, seconds -> (picture(clock) as? AdaptiveIconDrawable ?: Layers.read(res, clock))?.let { hands.set(it, t, seconds == Tick.DRAWN) } }
        }
    }

    /** Draws on 108 by 108 units, whatever its real size. */
    internal class Sketch(private val paint: (Canvas, Paint) -> Unit) : Drawable() {
        override fun draw(c: Canvas) {
            val n = c.save(); c.translate(bounds.left.toFloat(), bounds.top.toFloat()); c.scale(bounds.width() / 108f, bounds.height() / 108f)
            paint(c, Paint(Paint.ANTI_ALIAS_FLAG)); c.restoreToCount(n)
        }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
