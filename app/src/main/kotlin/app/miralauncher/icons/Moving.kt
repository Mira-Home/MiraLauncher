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

/** What becomes of the hand for the seconds: a clock has none, or it has one that is drawn [APART] from it, or it is part of the picture. */
enum class Tick { NONE, APART, DRAWN }

/** An icon that shows the date, the time or the weather. Every kind has a [name], which stands in place of a picture where the user has chosen it for something. */
class Moving(val name: String, val clock: Boolean, /** Drawn like any icon of a pack, rather than cut to the icon shape. */ val packed: Boolean, /** Whether it has a hand for the seconds. */ val ticks: Boolean, /** For one that shows the weather: what it is now. */ private val weather: (() -> Any)? = null, private val apart: Boolean = false, private val make: (LocalDateTime, Tick) -> Drawable?) {
    /** [seconds]: with the hand for them, if it has one. */
    fun draw(t: LocalDateTime, seconds: Boolean = false) = make(t, if (seconds && ticks) Tick.DRAWN else if (seconds && apart) Tick.APART else Tick.NONE)
    /** The same one without its hand for the seconds. [apart]: as that is drawn on it. */
    fun calm(apart: Boolean = false) = Moving(name, clock, packed, false, weather, apart, make)
    /** The same for as long as the icon looks the same. */
    fun moment(t: LocalDateTime, seconds: Boolean = false): Any = weather?.invoke() ?: if (clock) t.truncatedTo(if (seconds && ticks) ChronoUnit.SECONDS else ChronoUnit.MINUTES) else t.toLocalDate()
    val ofWeather get() = weather != null
    fun bytes() = (MARK + name).toByteArray()

    companion object {
        /** Light enough to be seen on a dark drawer or wallpaper, where a darker tile vanishes and leaves an icon that looks too small. */
        internal val DARK = intArrayOf(0xFF464F64.toInt(), 0xFF282E3C.toInt())
        private const val MARK = "mira-moving-icon|"
        private const val CLOCK = "com.android.launcher3."

        /** The ones that Mira draws, with what they are called. */
        val OWN = mapOf("calendar-light" to R.string.calendar_light, "calendar-dark" to R.string.calendar_dark, "calendar-blue" to R.string.calendar_blue,
            "clock-light" to R.string.clock_light, "clock-dark" to R.string.clock_dark)

        fun isOne(b: ByteArray) = b.size in MARK.length..500 && String(b, 0, MARK.length) == MARK

        /** What [bytes] once stood for, unless it was from an icon pack or an app that is gone. */
        fun read(c: Context, b: ByteArray): Moving? = if (isOne(b)) of(c, String(b).removePrefix(MARK)) else null

        fun of(c: Context, name: String): Moving? {
            val part = name.split('|')
            return when (part[0]) {
                "own" -> part.getOrNull(1)?.takeIf { it in OWN }?.let(::own)
                "weather" -> part.getOrNull(1)?.let { WeatherIcons.of(c, it, part.getOrNull(2)) }
                "app" -> part.getOrNull(1)?.let(ComponentName::unflattenFromString)?.let { ofApp(c, it) }
                "pack" -> if (part.size < 4) null else try {
                    val pack = IconPack(part[1], c.packageManager.getResourcesForApplication(part[1]))
                    if (part[2] == "calendar") pack.calendar(part[3]) else part.getOrNull(4)?.let(Hands::read)?.let { pack.clock(part[3], it) }
                } catch (_: PackageManager.NameNotFoundException) { null }
                else -> null
            }
        }

        fun own(kind: String): Moving {
            val dark = kind.endsWith("dark"); val back = if (dark) DARK[0] else if (kind.endsWith("blue")) 0xFF3568D4.toInt() else 0xFFFAFAF7.toInt()
            val ink = if (kind.endsWith("light")) 0xFF23262E.toInt() else 0xFFFFFFFF.toInt()
            val clock = kind.startsWith("clock"); val accent = if (dark) 0xFFFF7A63.toInt() else 0xFFE5533D.toInt()
            return Moving("own|$kind", clock, false, clock) { t, seconds ->
                fun front(ink: Int, accent: Int) = Sketch { c, p -> if (clock) face(c, p, t, ink, accent, seconds != Tick.NONE, seconds == Tick.DRAWN) else sheet(c, p, t.toLocalDate(), ink, accent) }
                layered(if (dark) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, DARK) else ColorDrawable(back), front(ink, if (!clock && kind.endsWith("blue")) ink else accent), front(-1, -1))
            }
        }

        /** An icon in layers. [one]: the picture in one colour, for where Android knows of that. */
        internal fun layered(back: Drawable, front: Drawable, one: Drawable?) = if (Build.VERSION.SDK_INT >= 33) AdaptiveIconDrawable(back, front, one) else AdaptiveIconDrawable(back, front)

        // Both are drawn on 108 by 108 units, of which the middle 72 are seen.
        private fun sheet(c: Canvas, p: Paint, d: LocalDate, ink: Int, accent: Int) {
            val l = Locale.getDefault(); p.textAlign = Paint.Align.CENTER
            fun line(s: String, size: Float, wide: Float, y: Float) { p.textSize = size; p.measureText(s).let { if (it > wide) p.textSize = size * wide / it }; c.drawText(s, 54f, y, p) }
            p.color = accent; p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); line(d.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, l).uppercase(l), 14f, 40f, 42f)
            p.color = ink; line(String.format(l, "%d", d.dayOfMonth), 40f, 50f, 76f)
        }
        private fun face(c: Canvas, p: Paint, t: LocalDateTime, ink: Int, accent: Int, seconds: Boolean, drawn: Boolean) {
            p.strokeCap = Paint.Cap.ROUND
            fun ray(turn: Float, from: Float, to: Float, wide: Float, color: Int) {
                val a = turn * 2 * PI - PI / 2; p.strokeWidth = wide; p.color = color
                c.drawLine(54 + (from * cos(a)).toFloat(), 54 + (from * sin(a)).toFloat(), 54 + (to * cos(a)).toFloat(), 54 + (to * sin(a)).toFloat(), p)
            }
            for (i in 0 until 12) ray(i / 12f, if (i % 3 == 0) 24f else 26f, 28f, if (i % 3 == 0) 2.6f else 1.6f, ink and 0xFFFFFF or (0x80 shl 24))
            ray((t.hour % 12 + t.minute / 60f) / 12, 0f, 14f, 4.4f, ink); ray(t.minute / 60f, 0f, 22f, 3f, if (seconds) ink else accent)
            p.color = ink; c.drawCircle(54f, 54f, 3f, p)
            // Starts a little behind the middle, as on a real clock.
            if (drawn) { ray(t.second / 60f, -6f, 25f, 1.5f, accent); p.color = accent; c.drawCircle(54f, 54f, 1.8f, p) }
        }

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
