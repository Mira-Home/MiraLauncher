package app.miralauncher.online

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * Everything that Mira goes online for, and the only servers it speaks to for that. Each is off until the user has said yes to it.
 * The list in README.md says the same; a test compares the two.
 */
enum class Online(val hosts: Set<String>) {
    WEATHER(setOf("api.open-meteo.com", "geocoding-api.open-meteo.com")),
    MAP(setOf("tile.openstreetmap.org", "geocoding-api.open-meteo.com")),
    /** Each server needs a yes of its own. The user can add others, with a search engine of their own. */
    SUGGEST(setOf("duckduckgo.com", "www.google.com", "search.brave.com", "ac.ecosia.org", "www.startpage.com", "www.bing.com", "en.wikipedia.org", "kagi.com", "kagisuggest.com"));

    fun allowed(c: Context, host: String? = null) = (if (host == null) name else "$name:$host") in said(c)
    fun allow(c: Context, on: Boolean, host: String) { val x = "$name:$host"; file(c).writeText((if (on) said(c) + x else said(c) - x).joinToString("\n")) }
    fun allow(c: Context, on: Boolean) { file(c).writeText((if (on) said(c) + name else said(c).filterTo(HashSet()) { it != name && !it.startsWith("$name:") }).joinToString("\n")); if (!on) Net.forget(c, this) }

    private companion object {
        /** Not among the settings: a backup or a new phone must not bring a yes along that nobody gave there. */
        fun file(c: Context) = File(c.noBackupFilesDir, "online")
        fun said(c: Context) = file(c).takeIf { it.exists() }?.readLines().orEmpty().toSet()
    }
}

/** The one place where Mira opens a connection. */
object Net {
    private const val LIMIT = 1 shl 20
    private const val WAIT = 10_000
    private val worker = Executors.newFixedThreadPool(2) { Thread(it, "online").apply { isDaemon = true } }
    private val ui = Handler(Looper.getMainLooper())
    private val asked = HashMap<String, Long>()
    /** Everybody who wants to know when an address that is being fetched has arrived. */
    private val waiting = HashMap<String, MutableSet<() -> Unit>>()

    /** Tests put something else here. */
    @Volatile internal var fetch: (url: String, by: String, since: Long) -> ByteArray? = ::download

    /** Fetches [url] and tells [then] on the main thread; null if that is not allowed or did not work. */
    fun get(c: Context, what: Online, url: String, since: Long = 0, same: () -> Unit = {}, then: (ByteArray?) -> Unit) {
        val u = try { URL(url) } catch (_: java.net.MalformedURLException) { return then(null) } // an address the user wrote
        if (u.protocol != "https" || !(what.allowed(c) && u.host in what.hosts || what.allowed(c, u.host))) return then(null)
        val by = sender(u.host)
        worker.execute {
            var fine = true
            val r = try { fetch(url, by, since) } catch (_: IOException) { fine = false; null } catch (_: SecurityException) { fine = false; null } // Some phones let their user take the permission away.
            ui.post { if (fine && r == null) same() else then(r) }
        }
    }

    /**
     * What Mira calls itself. The map and Wikipedia demand that an app says who it is, and do not allow it to pose as a browser. The weather is told the
     * same. Everyone else, such as a search engine, has no use for it, and there are too few who use Mira to hide among them. Nobody learns the version
     * or anything about the phone.
     */
    internal fun sender(host: String) = if (NAMED.any { host == it || host.endsWith(".$it") }) "MiraLauncher (+https://miralauncher.app)" else "Mozilla/5.0 (Android)"
    private val NAMED = setOf("openstreetmap.org", "open-meteo.com", "wikipedia.org")

    /**
     * Looks at the site [host] once, because the user has just asked for it. The [work] is done away from the main thread, and can get
     * addresses of that site, but of no other.
     */
    fun <T> visit(host: String, work: (get: (String) -> ByteArray?) -> T?, then: (T?) -> Unit) {
        val base = host.removePrefix("www.")
        fun same(h: String) = h == base || h.endsWith(".$base") || '.' in h && base.endsWith(".$h")
        fun get(url: String): ByteArray? {
            var at = url
            repeat(4) {
                val u = try { URL(at) } catch (_: java.net.MalformedURLException) { return null }
                if (u.protocol != "https" || !same(u.host)) return null
                try { return fetch(at, sender(u.host), 0) } catch (m: Moved) { at = try { URL(u, m.to).toString() } catch (_: java.net.MalformedURLException) { return null } } catch (_: IOException) { return null } catch (_: SecurityException) { return null }
            }
            return null
        }
        worker.execute { val r = work(::get); ui.post { then(r) } }
    }

    /** The server says to look elsewhere. */
    class Moved(val to: String) : IOException(to)

    /**
     * What was fetched before, if anything. Fetches it anew if it is older than [age] and somebody is [looking], and then calls [changed].
     * Several places can wait for the same address; it is fetched once, and all of them are told.
     * After a failure it waits a while before trying again. What is older than [last] is not worth showing any more.
     */
    fun kept(c: Context, what: Online, url: String, age: Long, looking: Boolean, last: Long = Long.MAX_VALUE, changed: () -> Unit): ByteArray? {
        if (!what.allowed(c)) return null
        val f = File(folder(c, what), java.util.UUID.nameUUIDFromBytes(url.toByteArray()).toString()); val now = System.currentTimeMillis()
        val old = !f.exists() || now - f.lastModified() !in 0..age
        if (looking && old) waiting[url]?.add(changed)
        if (looking && old && url !in waiting && now - (asked[url] ?: 0) > AGAIN) {
            asked[url] = now; waiting[url] = linkedSetOf(changed)
            fun arrived() { asked -= url; waiting.remove(url)?.forEach { it() } }
            get(c, what, url, if (f.exists()) f.lastModified() else 0, { f.setLastModified(System.currentTimeMillis()); arrived() }) { r ->
                val there = r != null && what.allowed(c) && try { f.parentFile?.mkdirs(); f.writeBytes(r); true } catch (_: IOException) { false }
                if (there) arrived() else waiting -= url
            }
        }
        return try { if (f.exists() && now - f.lastModified() in -age..last) f.readBytes() else null } catch (_: IOException) { null }
    }

    /** What is still on its way does not count either: when asked for again, it is fetched again. */
    fun forget(c: Context, what: Online) { folder(c, what).deleteRecursively(); asked.clear(); waiting.keys.removeAll { url -> URL(url).host in what.hosts } }
    private fun folder(c: Context, what: Online) = File(c.cacheDir, "online/${what.name}")

    /** Null if nothing has changed there since the time [since]. */
    private fun download(url: String, by: String, since: Long): ByteArray? {
        val c = URL(url).openConnection() as HttpsURLConnection
        try {
            c.connectTimeout = WAIT; c.readTimeout = WAIT; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", by); if (since > 0) c.ifModifiedSince = since
            if (since > 0 && c.responseCode == 304) return null
            if (c.responseCode in setOf(301, 302, 303, 307, 308)) c.getHeaderField("Location")?.let { throw Moved(it) }
            if (c.responseCode != 200) throw IOException("${c.responseCode}")
            return c.inputStream.use { s ->
                val out = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
                while (true) { val n = s.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > LIMIT) throw IOException("too long") }
                out.toByteArray()
            }
        } finally { c.disconnect() }
    }

    private const val AGAIN = 10 * 60_000L
}
