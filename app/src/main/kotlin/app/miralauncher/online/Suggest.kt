package app.miralauncher.online

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What a search engine suggests for the beginning of a search, in the form that browsers use too. */
object Suggest {
    /** Those that offer it to everyone. %s is where the words go. */
    val ADDRESSES = mapOf(
        "DUCKDUCKGO" to "https://duckduckgo.com/ac/?q=%s&type=list",
        "GOOGLE" to "https://www.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&q=%s",
        "BRAVE" to "https://search.brave.com/api/suggest?q=%s",
        "ECOSIA" to "https://ac.ecosia.org/autocomplete?q=%s&type=list",
        "STARTPAGE" to "https://www.startpage.com/osuggestions?q=%s",
        "BING" to "https://www.bing.com/qsonhs.aspx?q=%s",
        // The search itself leads there too.
        "WIKIPEDIA" to "https://en.wikipedia.org/w/api.php?action=opensearch&namespace=0&limit=8&format=json&search=%s",
        "YOUTUBE" to "https://www.google.com/complete/search?client=firefox&ds=yt&ie=utf-8&oe=utf-8&q=%s",
        "KAGI" to "https://kagi.com/api/autosuggest?q=%s",
    )
    /** The one that Kagi has for those who search with Privacy Pass. */
    const val KAGI_PASS = "https://kagisuggest.com/api/autosuggest?q=%s"

    fun host(address: String) = Uri.parse(address).host.orEmpty()

    /** Numbers of parcels and phones, addresses and the like are nobody's business, and nothing would be suggested for them. */
    fun worth(q: String) = q.length in 2..80 && q.count(Char::isDigit) <= 4 && '@' !in q && "://" !in q && q.any(Char::isLetter)

    fun ask(c: Context, address: String, q: String, then: (List<String>) -> Unit) =
        Net.get(c, Online.SUGGEST, address.replace("%s", Uri.encode(q))) { r -> then(r?.let { read(String(it), q) }.orEmpty()) }

    /** `["nem", ["nemo", "nemesis"]]`, with more behind it that is of no use here. Bing has a form of its own. */
    fun read(s: String, q: String): List<String> = try {
        val all = if (s.trimStart().startsWith("{")) bing(JSONObject(s)) else JSONArray(s).getJSONArray(1).let { a -> (0 until a.length()).map(a::optString) }
        all.map { it.trim() }.filter { it.length in 1..100 && !it.equals(q, true) }.distinctBy { it.lowercase() }
    } catch (_: JSONException) { emptyList() }

    /** `{"AS": {"Results": [{"Suggests": [{"Txt": "nemo"}]}]}}`, where there can be several groups. */
    private fun bing(o: JSONObject): List<String> {
        val groups = o.getJSONObject("AS").optJSONArray("Results") ?: return emptyList()
        return (0 until groups.length()).mapNotNull { groups.optJSONObject(it)?.optJSONArray("Suggests") }.flatMap { a -> (0 until a.length()).map { a.optJSONObject(it)?.optString("Txt").orEmpty() } }
    }
}

/** The icon of a website, which browsers show on its tab. */
object SiteIcon {
    private val LINK = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private fun of(tag: String, name: String) = Regex("\\b$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.replace("&amp;", "&")

    /** The addresses of the icons that a page names, the largest first. Drawings in lines are left out, as Android cannot read them. */
    fun named(page: String): List<String> = LINK.findAll(page).map { it.value }.mapNotNull { t ->
        val rel = of(t, "rel")?.lowercase().orEmpty(); val at = of(t, "href") ?: return@mapNotNull null
        if ("icon" !in rel || "mask" in rel || "svg" in of(t, "type").orEmpty() || at.substringBefore('?').endsWith(".svg", true)) return@mapNotNull null
        val size = of(t, "sizes")?.lowercase()?.split(' ')?.mapNotNull { it.substringBefore('x').toIntOrNull() }?.maxOrNull() ?: if ("apple" in rel) 180 else 32
        at to if (size > 512) 1 else size
    }.sortedByDescending { it.second }.map { it.first }.distinct().toList()

    /** Asks the site [host] once, and gives the icon as a small PNG. */
    fun get(host: String, then: (ByteArray?) -> Unit) = Net.visit(host, { get ->
        val home = "https://$host/"
        val all = get(home)?.let { named(String(it, Charsets.ISO_8859_1)) }.orEmpty().take(3) + "/favicon.ico"
        all.firstNotNullOfOrNull { x -> try { java.net.URI(home).resolve(x).toString() } catch (_: IllegalArgumentException) { null }?.let(get)?.let(::small) }
    }, then)

    private fun small(b: ByteArray): ByteArray? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o)
        val large = maxOf(o.outWidth, o.outHeight); if (large < 16 || large > 4096) return null
        o.inJustDecodeBounds = false; o.inSampleSize = Integer.highestOneBit(maxOf(1, large / 192))
        val m = BitmapFactory.decodeByteArray(b, 0, b.size, o) ?: return null
        val s = minOf(192f / maxOf(m.width, m.height), 1f)
        return java.io.ByteArrayOutputStream().also { Bitmap.createScaledBitmap(m, maxOf(1, (m.width * s).toInt()), maxOf(1, (m.height * s).toInt()), true).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
