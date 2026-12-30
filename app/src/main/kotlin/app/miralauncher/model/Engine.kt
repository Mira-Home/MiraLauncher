package app.miralauncher.model

import android.content.Context
import android.util.Base64
import app.miralauncher.R
import app.miralauncher.online.Suggest
import app.miralauncher.str
import app.miralauncher.ui.Actions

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

        /** Puts [new] in place of [old]. Either may be missing. The web search stays with it, and it stays where it was. */
        fun change(p: Prefs, old: Engine?, new: Engine?) {
            val rest = p[P.searchOwn].filterTo(HashSet()) { s -> read(s)?.name.let { it == null || it != old?.name && it != new?.name } }
            p[P.searchOwn] = if (new == null) rest else rest + new.write()
            if (old == null || old.key == new?.key) return
            if (p[P.searchProvider] == old.key) p[P.searchProvider] = new?.key ?: P.searchProvider.default
            if (old.key in p[P.searchOff]) p[P.searchOff] = p[P.searchOff] - old.key + setOfNotNull(new?.key)
            p[P.searchOrder] = p[P.searchOrder].split('\n').mapNotNull { if (it == old.key) new?.key else it }.distinct().joinToString("\n")
        }
    }
}

/** All places to search as one list: those that Mira brings and those the user added. Each is known by a key. */
object Engines {
    const val STORE = "STORE"
    /** The search of the phone itself. */
    const val SYSTEM = "SYSTEM"
    const val KAGI = "KAGI"
    /** Name and address of what Mira brings. */
    val KNOWN: Map<String, Pair<String, String>> = Actions.MORE + (Actions.PROVIDERS - SYSTEM)

    /** All there are: the main one, and then the others in the order of the user. What that does not say anything about is behind the rest. */
    fun keys(c: Context, p: Prefs): List<String> {
        val all = listOf(STORE) + Actions.quickly(c).keys + Actions.MORE.keys + Engine.all(p).map { it.key } + (KNOWN.keys - Actions.MORE.keys) + SYSTEM
        val main = p[P.searchProvider].takeIf(all::contains) ?: P.searchProvider.default
        val first = (listOf(main) + p[P.searchOrder].split('\n')).filter(all.toSet()::contains).distinct(); return first + (all - first.toSet())
    }
    /** The one for the web. If the one that was chosen is gone, such as an app that was removed, it is the usual one. */
    fun main(c: Context, p: Prefs): String = keys(c, p).first()
    /** The first of [keys] is the main one from now on. */
    fun arrange(p: Prefs, keys: List<String>) { p[P.searchProvider] = keys.first(); p[P.searchOrder] = keys.joinToString("\n") }
    /** Puts [key] above all others, which makes it the main one. */
    fun lead(c: Context, p: Prefs, key: String) = arrange(p, listOf(key) + (keys(c, p) - key))
    /** Whether it is offered below what was found. */
    fun isOn(p: Prefs, key: String) = if (own(key)) key !in p[P.searchOff] else key in p[P.searchMore]
    fun turn(p: Prefs, key: String, on: Boolean) {
        val x = if (own(key)) P.searchOff else P.searchMore; p[x] = if (on != own(key)) p[x] + key else p[x] - key
    }
    private fun own(key: String) = key.startsWith("own:")

    fun name(c: Context, key: String): String = when (key) { STORE -> c.str(R.string.app_store); SYSTEM -> c.str(R.string.provider_system); Actions.QUICK -> "Quick Search"; else -> KNOWN[key]?.first ?: key.removePrefix("own:") }
    /** The icon that the user chose for one that Mira brings. */
    fun icon(p: Prefs, key: String): ByteArray? = p[P.searchIcons].firstOrNull { it.startsWith("$key\t") }?.let { try { Base64.decode(it.substringAfter('\t'), Base64.NO_WRAP) } catch (_: IllegalArgumentException) { null } }
    /** Null: the usual one. */
    fun icon(p: Prefs, key: String, icon: ByteArray?) { p[P.searchIcons] = p[P.searchIcons].filterNotTo(HashSet()) { it.startsWith("$key\t") } + setOfNotNull(icon?.let { "$key\t" + Base64.encodeToString(it, Base64.NO_WRAP) }) }
    /** The app that belongs to each. An icon pack may have an icon for that, whether it is there or not. */
    val APPS = mapOf(STORE to "com.android.vending", Actions.QUICK to Actions.QUICK_APP, "DUCKDUCKGO" to "com.duckduckgo.mobile.android", "GOOGLE" to "com.google.android.googlequicksearchbox", "BING" to "com.microsoft.bing",
        "BRAVE" to "com.brave.browser", "ECOSIA" to "com.ecosia.android", "WIKIPEDIA" to "org.wikipedia", "MAPS" to "com.google.android.apps.maps", "YOUTUBE" to "com.google.android.youtube", "SPOTIFY" to "com.spotify.music",
        "CLAUDE" to "com.anthropic.claude", "CHATGPT" to "com.openai.chatgpt", "PERPLEXITY" to "ai.perplexity.app.android", KAGI to "com.kagi.search")

    /** Where [key] suggests searches while something is typed. Empty if it does not. */
    fun suggests(p: Prefs, key: String) = if (own(key)) Engine.of(p, key)?.suggest.orEmpty() else if (key == KAGI && p[P.searchKagiPass]) Suggest.KAGI_PASS else Suggest.ADDRESSES[key].orEmpty()

    /**
     * Older versions had one address of the user's in a setting of its own. It is an engine like the others now. And they brought what other launchers
     * had, such as Google, as an engine of the user's, which would be there twice.
     */
    fun tidy(p: Prefs) {
        if (p[P.searchProvider] == "CUSTOM") {
            val url = p[P.searchProviderUrl]; val name = android.net.Uri.parse(url).host.orEmpty().removePrefix("www.")
            p[P.searchProvider] = if (!p.has(P.searchProviderUrl) || !Engine.fits(name, url)) P.searchProvider.default
                else (Engine.all(p).firstOrNull { it.url == url } ?: Engine(name, url).also { Engine.change(p, null, it) }).key
        }
        for (e in Engine.all(p)) if (e.icon == null && e.suggest.isEmpty()) KNOWN.entries.firstOrNull { it.value == e.name to e.url }?.let { (known, _) ->
            val main = p[P.searchProvider] == e.key; val on = isOn(p, e.key)
            p[P.searchOrder] = p[P.searchOrder].split('\n').map { if (it == e.key) known else it }.distinct().joinToString("\n")
            Engine.change(p, e, null); if (main) p[P.searchProvider] = known; if (on) turn(p, known, true)
        }
    }
}
