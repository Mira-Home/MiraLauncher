package app.miralauncher.icons

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.util.Calendar

/** An installed icon pack using the common `appfilter.xml` convention. */
@SuppressLint("DiscouragedApi")
open class IconPack internal constructor(val pkg: String, private val res: Resources) {
    private val icons = HashMap<String, String>()
    private val calendars = HashMap<String, String>()
    private val clocks = HashMap<String, Hands>()
    private val backs = ArrayList<String>()
    private var mask: String? = null
    private var upon: String? = null
    open var scale = 1f; protected set
    open val hasMask get() = backs.isNotEmpty() || mask != null || upon != null
    val hasCalendars get() = calendars.isNotEmpty()

    internal fun parse(p: XmlPullParser? = xml("appfilter")) {
        p ?: return
        // Some lists have a slip far down. What stands above it is good, and better than no pack at all.
        try { read(p) } catch (e: XmlPullParserException) { if (icons.isEmpty()) throw e else android.util.Log.w("Mira", "The list of $pkg ends early", e) }
    }

    private fun read(p: XmlPullParser) {
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            fun a(n: String): String? = p.getAttributeValue(null, n)
            when (p.name) {
                "item" -> key(a("component"))?.let { k -> a("drawable")?.let { icons.putIfAbsent(k, it) } }
                "calendar" -> key(a("component"))?.let { k -> a("prefix")?.let { calendars[k] = it } }
                "dynamic-clock" -> a("drawable")?.let { d -> fun n(s: String, or: Int) = a(s)?.toIntOrNull() ?: or
                    clocks[d] = Hands(n("hourLayerIndex", -1), n("minuteLayerIndex", -1), n("secondLayerIndex", -1), n("defaultHour", 0), n("defaultMinute", 0), n("defaultSecond", 0)) }
                "iconback" -> for (i in 0 until p.attributeCount) backs += p.getAttributeValue(i)
                "iconmask" -> mask = if (p.attributeCount > 0) p.getAttributeValue(0) else null
                "iconupon" -> upon = if (p.attributeCount > 0) p.getAttributeValue(0) else null
                "scale" -> scale = a("factor")?.toFloatOrNull()?.coerceIn(.2f, 2f) ?: 1f
            }
        }
    }

    private fun key(s: String?): String? =
        s?.removePrefix("ComponentInfo{")?.removeSuffix("}")?.let(ComponentName::unflattenFromString)?.flattenToString()

    private fun xml(name: String): XmlPullParser? {
        val id = res.getIdentifier(name, "xml", pkg)
        if (id != 0) return res.getXml(id)
        return try {
            XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("$name.xml").use { it.readBytes() }.inputStream(), null) }
        } catch (_: IOException) { null }
    }

    /**
     * Packs name each app by its start screen, and apps rename that now and then. With [alone], an app that has just one icon,
     * whatever the pack has for its package will do.
     */
    fun icon(c: ComponentName, alone: Boolean): Drawable? {
        val k = key(c, alone) ?: return null
        calendars[k]?.let { prefix -> drawable(prefix + Calendar.getInstance().get(Calendar.DAY_OF_MONTH))?.let { return it } }
        return icons[k]?.let(::drawable)
    }

    private fun key(c: ComponentName, alone: Boolean): String? = c.flattenToString().let { if (!alone || it in icons || it in calendars) it else renamed(c.packageName) }

    /** The icon for an app, if it is one that shows the date or the time. */
    fun moving(c: ComponentName, alone: Boolean): Moving? = key(c, alone)?.let { k -> calendars[k]?.let(::calendar) ?: icons[k]?.let { d -> clocks[d]?.let { clock(d, it) } } }
    internal fun calendar(prefix: String) = Moving("pack|$pkg|calendar|$prefix", false, true, false) { t, _ -> drawable(prefix + t.dayOfMonth) }
    internal fun clock(name: String, hands: Hands) = Moving("pack|$pkg|clock|$name|$hands", true, true, hands.second >= 0) { t, seconds -> drawable(name)?.let { hands.set(it, t, seconds == Tick.DRAWN) } }
    fun has(c: ComponentName, alone: Boolean) = key(c, alone)?.let(icons::get)?.let(::id) ?: 0 != 0
    /** All of those that it has, by the names of their pictures. */
    fun allMoving(): List<Pair<String, Moving>> = calendars.values.distinct().sorted().map { it to calendar(it) } + clocks.entries.sortedBy { it.key }.map { (n, h) -> n to clock(n, h) }

    /** Packs name thousands of start screens, too many to go through for every app. */
    private val byPackage by lazy { icons.keys.groupBy { it.substringBefore('/') } }

    private fun renamed(pkg: String): String? {
        return calendars.keys.filter { it.startsWith("$pkg/") }.minOrNull()
            // Mostly all entries of an app show the same icon. If not, the one named most often is the app itself.
            ?: byPackage[pkg].orEmpty().groupBy(icons::get).values.minWithOrNull(compareBy({ -it.size }, { it.min() }))?.min()
    }

    internal open fun id(name: String) = res.getIdentifier(name, "drawable", pkg).takeIf { it != 0 } ?: res.getIdentifier(name, "mipmap", pkg)
    open fun drawable(name: String): Drawable? {
        val id = id(name)
        if (id == 0) return null
        return try { ResourcesCompat.getDrawable(res, id, null) } catch (_: Resources.NotFoundException) { null }
    }

    /** Some packs name frames that are not in them. An app that got one of those would have none. */
    private val there by lazy { backs.filter { id(it) != 0 } }
    /** What it does with icons it does not have, for the problem report. */
    val frames get() = "${there.size} of ${backs.size} found, ${if (mask() == null) "no mask" else "a mask"}, ${if (upon() == null) "nothing on top" else "a picture on top"}, scale $scale"
    open fun back(seed: Int): Drawable? = if (there.isEmpty()) null else drawable(there[Math.floorMod(seed, there.size)])
    fun mask(): Drawable? = mask?.let(::drawable)
    open fun upon(): Drawable? = upon?.let(::drawable)

    /** Every icon offered for manual picking. */
    open fun names(): List<String> {
        val out = LinkedHashSet<String>()
        try {
            xml("drawable")?.let { p ->
                while (p.next() != XmlPullParser.END_DOCUMENT)
                    if (p.eventType == XmlPullParser.START_TAG && p.name == "item") p.getAttributeValue(null, "drawable")?.let { out += it }
            }
        } catch (_: XmlPullParserException) {
        } catch (_: IOException) {
        }
        out += icons.values.sorted()
        return out.toList()
    }

    /** Everything to choose from, in no order: by name, and how it moves if it does. */
    fun every(): List<Pair<String, Moving?>> = names().map { n -> n to clocks[n]?.let { clock(n, it) } } + calendars.values.distinct().map { it to calendar(it) }

    /** What it has for [c] alone: first the one that the app gets by itself, then others that were drawn for it. See [icon] for [alone]. */
    fun made(c: ComponentName, alone: Boolean): List<Pair<String, Moving?>> {
        val own = key(c, alone); val out = LinkedHashMap<String, Moving?>()
        own?.let(calendars::get)?.let { out[it] = calendar(it) }
        val mine = (listOf(own) + if (alone) byPackage[c.packageName].orEmpty().sorted() else emptyList()).mapNotNull(icons::get).distinct(); val users = users(); val days = calendars.values.toSet()
        // Others go by the same name with a number or the like behind it. Nobody else gets them, or they would be somebody else's.
        val roots = mine.map { OTHER.replace(it, "") }.filter { it.length > 2 }
        val more = names().filter { n -> n !in users && days.none(n::startsWith) && (n in roots || OTHER.find(n)?.let { n.removeSuffix(it.value) in roots } == true) }
        // A calendar is there once, not once for every day.
        for (n in mine.filter { n -> days.none(n::startsWith) } + more.sorted()) if (n !in out && id(n) != 0) out[n] = clocks[n]?.let { clock(n, it) }
        return out.toList()
    }

    /** Which apps, by package, get each icon. */
    fun users(): Map<String, Set<String>> = (icons.entries + calendars.entries).groupBy({ it.value }, { it.key.substringBefore('/') }).mapValues { it.value.toSet() }

    /** Some of the icons it has for apps, from all over the pack. */
    fun some(n: Int): List<Drawable> = icons.values.distinct().sorted().let { all -> all.filterIndexed { i, _ -> i % maxOf(1, all.size / n) == 0 }.take(n) }.mapNotNull(::drawable)

    companion object {
        /** How packs tell apart several icons for one app. */
        private val OTHER = Regex("(?:(?<=\\D)|_)(?:\\d{1,2}|v\\d{1,2})$|_(?:alt|old|new|classic|legacy|dark|light|black|white|mono|round|beta)\\w{0,3}$")
        private val ACTIONS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme", "app.miralauncher.THEME")

        fun installed(c: Context): Map<String, String> = ACTIONS.flatMap { c.packageManager.queryIntentActivities(Intent(it), 0) }
            .associate { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(c.packageManager).toString() }

        fun load(c: Context, pkg: String): IconPack? = try {
            IconPack(pkg, c.packageManager.getResourcesForApplication(pkg)).apply { parse() }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: XmlPullParserException) {
            null
        } catch (_: IOException) {
            null
        }
    }
}
