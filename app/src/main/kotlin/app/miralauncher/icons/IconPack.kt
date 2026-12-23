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
class IconPack internal constructor(val pkg: String, private val res: Resources) {
    private val icons = HashMap<String, String>()
    private val calendars = HashMap<String, String>()
    private val backs = ArrayList<String>()
    private var mask: String? = null
    private var upon: String? = null
    var scale = 1f; private set
    val hasMask get() = backs.isNotEmpty() || mask != null || upon != null
    val hasCalendars get() = calendars.isNotEmpty()

    internal fun parse(p: XmlPullParser? = xml("appfilter")) {
        p ?: return
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            fun a(n: String): String? = p.getAttributeValue(null, n)
            when (p.name) {
                "item" -> key(a("component"))?.let { k -> a("drawable")?.let { icons.putIfAbsent(k, it) } }
                "calendar" -> key(a("component"))?.let { k -> a("prefix")?.let { calendars[k] = it } }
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
            XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("$name.xml"), null) }
        } catch (_: IOException) { null }
    }

    /**
     * Packs name each app by its start screen, and apps rename that now and then. With [alone], an app that has just one icon,
     * whatever the pack has for its package will do.
     */
    fun icon(c: ComponentName, alone: Boolean): Drawable? {
        val exact = c.flattenToString()
        val k = if (!alone || exact in icons || exact in calendars) exact else renamed(c.packageName) ?: return null
        calendars[k]?.let { prefix -> drawable(prefix + Calendar.getInstance().get(Calendar.DAY_OF_MONTH))?.let { return it } }
        return icons[k]?.let(::drawable)
    }

    /** Packs name thousands of start screens, too many to go through for every app. */
    private val byPackage by lazy { icons.keys.groupBy { it.substringBefore('/') } }

    private fun renamed(pkg: String): String? {
        return calendars.keys.filter { it.startsWith("$pkg/") }.minOrNull()
            // Mostly all entries of an app show the same icon. If not, the one named most often is the app itself.
            ?: byPackage[pkg].orEmpty().groupBy(icons::get).values.minWithOrNull(compareBy({ -it.size }, { it.min() }))?.min()
    }

    fun drawable(name: String): Drawable? {
        val id = res.getIdentifier(name, "drawable", pkg).takeIf { it != 0 } ?: res.getIdentifier(name, "mipmap", pkg)
        if (id == 0) return null
        return try { ResourcesCompat.getDrawable(res, id, null) } catch (_: Resources.NotFoundException) { null }
    }

    fun back(seed: Int): Drawable? = if (backs.isEmpty()) null else drawable(backs[Math.floorMod(seed, backs.size)])
    fun mask(): Drawable? = mask?.let(::drawable)
    fun upon(): Drawable? = upon?.let(::drawable)

    /** Every icon offered for manual picking. */
    fun names(): List<String> {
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

    /** Which apps, by package, get each icon. */
    fun users(): Map<String, Set<String>> = icons.entries.groupBy({ it.value }, { it.key.substringBefore('/') }).mapValues { it.value.toSet() }

    /** Some of the icons it has for apps, from all over the pack. */
    fun some(n: Int): List<Drawable> = icons.values.distinct().sorted().let { all -> all.filterIndexed { i, _ -> i % maxOf(1, all.size / n) == 0 }.take(n) }.mapNotNull(::drawable)

    companion object {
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
