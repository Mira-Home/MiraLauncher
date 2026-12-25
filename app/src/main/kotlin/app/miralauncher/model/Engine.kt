package app.miralauncher.model

import android.util.Base64

/** A place to search that the user added: its [url] has %s where the words go, and so has the address it [suggest]s searches at, if it has one. */
class Engine(val name: String, val url: String, val icon: ByteArray? = null, val suggest: String = "") {
    /** What the setting for the web search holds if this is the one. Small letters, so that a report does not show the name. */
    val key get() = "own:$name"
    fun address(q: String) = url.replace("%s", android.net.Uri.encode(q))
    fun write() = "$name\t$url" + (if (icon != null || suggest.isNotEmpty()) "\t" + (icon?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: "") else "") + (if (suggest.isNotEmpty()) "\t$suggest" else "")

    companion object {
        fun all(p: Prefs): List<Engine> = p[P.searchOwn].mapNotNull(::read).sortedWith(compareBy(java.text.Collator.getInstance()) { it.name })
        fun of(p: Prefs, key: String) = all(p).firstOrNull { it.key == key }
        fun read(s: String): Engine? = s.split('\t').takeIf { it.size in 2..4 }?.let { x ->
            Engine(x[0], x[1], x.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let { try { Base64.decode(it, Base64.NO_WRAP) } catch (_: IllegalArgumentException) { null } }, x.getOrNull(3).orEmpty())
        }
        fun fits(name: String, url: String) = name.isNotEmpty() && url.startsWith("https://") && "%s" in url

        /** Puts [new] in place of [old]. Either may be missing. The web search stays with it. */
        fun change(p: Prefs, old: Engine?, new: Engine?) {
            val rest = p[P.searchOwn].filterTo(HashSet()) { s -> read(s)?.name.let { it == null || it != old?.name && it != new?.name } }
            p[P.searchOwn] = if (new == null) rest else rest + new.write()
            if (old != null && p[P.searchProvider] == old.key) p[P.searchProvider] = new?.key ?: P.searchProvider.default
        }
    }
}
