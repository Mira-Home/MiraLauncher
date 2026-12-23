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
    MAP(setOf("tile.openstreetmap.org", "geocoding-api.open-meteo.com"));

    fun allowed(c: Context) = name in said(c)
    fun allow(c: Context, on: Boolean) { file(c).writeText((if (on) said(c) + name else said(c) - name).joinToString("\n")); if (!on) Net.forget(c, this) }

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

    /** Tests put something else here. */
    @Volatile internal var fetch: (url: String, app: String, since: Long) -> ByteArray? = ::download

    /** Fetches [url] and tells [then] on the main thread; null if that is not allowed or did not work. */
    fun get(c: Context, what: Online, url: String, since: Long = 0, same: () -> Unit = {}, then: (ByteArray?) -> Unit) {
        val u = URL(url)
        if (!what.allowed(c) || u.protocol != "https" || u.host !in what.hosts) return then(null)
        // Says which app is asking, as the map's rules demand, and nothing about the phone.
        val app = "MiraLauncher/${c.packageManager.getPackageInfo(c.packageName, 0).versionName} (+https://miralauncher.app)"
        worker.execute {
            var fine = true
            val r = try { fetch(url, app, since) } catch (_: IOException) { fine = false; null } catch (_: SecurityException) { fine = false; null } // Some phones let their user take the permission away.
            ui.post { if (fine && r == null) same() else then(r) }
        }
    }

    /**
     * What was fetched before, if anything. Fetches it anew if it is older than [age] and somebody is [looking], and then calls [changed].
     * After a failure it waits a while before trying again. What is older than [last] is not worth showing any more.
     */
    fun kept(c: Context, what: Online, url: String, age: Long, looking: Boolean, last: Long = Long.MAX_VALUE, changed: () -> Unit): ByteArray? {
        if (!what.allowed(c)) return null
        val f = File(folder(c, what), java.util.UUID.nameUUIDFromBytes(url.toByteArray()).toString()); val now = System.currentTimeMillis()
        val old = !f.exists() || now - f.lastModified() !in 0..age
        if (looking && old && now - (asked[url] ?: 0) > AGAIN) {
            asked[url] = now
            get(c, what, url, if (f.exists()) f.lastModified() else 0, { f.setLastModified(System.currentTimeMillis()); asked -= url }) { r -> if (r != null && what.allowed(c)) try { f.parentFile?.mkdirs(); f.writeBytes(r); asked -= url; changed() } catch (_: IOException) {} }
        }
        return try { if (f.exists() && now - f.lastModified() in -age..last) f.readBytes() else null } catch (_: IOException) { null }
    }

    fun forget(c: Context, what: Online) { folder(c, what).deleteRecursively(); asked.clear() }
    private fun folder(c: Context, what: Online) = File(c.cacheDir, "online/${what.name}")

    /** Null if nothing has changed there since the time [since]. */
    private fun download(url: String, app: String, since: Long): ByteArray? {
        val c = URL(url).openConnection() as HttpsURLConnection
        try {
            c.connectTimeout = WAIT; c.readTimeout = WAIT; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", app); if (since > 0) c.ifModifiedSince = since
            if (since > 0 && c.responseCode == 304) return null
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
