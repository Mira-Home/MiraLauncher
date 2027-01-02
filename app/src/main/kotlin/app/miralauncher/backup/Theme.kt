package app.miralauncher.backup

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.alive.Film
import app.miralauncher.alive.Scenery
import app.miralauncher.backup.NovaReader.readLimited
import app.miralauncher.icons.IconPack
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Prefs
import app.miralauncher.model.Support
import app.miralauncher.str
import app.miralauncher.settings.Alive
import app.miralauncher.settings.Paper
import app.miralauncher.ui.Look
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A look: settings for colours, shapes and icons, and perhaps a wallpaper. Apps, folders and their places are no part of it. */
class Theme(val name: String, val author: String, val settings: Map<String, Any>, val wallpaper: ByteArray? = null, /** What the file asks for that Mira does not have. */ val unknown: List<String> = emptyList(),
    /** One of [Wallpapers], for Mira's own themes. */ val painted: String? = null,
    /** Which of the looks of a theme this is, and what it is called there. */ val variant: String = "", val variantName: String = "", /** The icon pack it is made for, installed or not. */ val pack: Pack? = null,
    /** What it is in the dark, with all of its settings, if that is more than what dark mode itself does. */ val dark: Theme? = null) {
    val hasWallpaper: Boolean get() = wallpaper != null || painted != null || dark?.hasWallpaper == true
    /** Whether Mira can have its wallpaper move, by day and in the dark. */
    val moves: Boolean get() = wallpaper == null && painted in Scenery.ALL && dark?.moves != false
    fun copy(settings: Map<String, Any> = this.settings, wallpaper: ByteArray? = this.wallpaper, dark: Theme? = this.dark, name: String = this.name) = Theme(name, author, settings, wallpaper, unknown, if (wallpaper === this.wallpaper) painted else null, variant, variantName, pack, dark)
    /** What it is by day, or in the dark. */
    fun half(night: Boolean) = if (night) dark ?: this else this
}

/** A theme as it is in its file: one look, or several that have most in common. [doc] is what is written there, and [pictures] are the wallpapers that lie next to it. */
class ThemeSet(val doc: JSONObject, val pictures: Map<String, ByteArray>, /** The first is the one that the others differ from. */ val looks: List<Theme>, /** The name of the file it is kept in. */ val file: String? = null, val own: Boolean = false) {
    val id: String get() = doc.optString("id").ifEmpty { "name:$name" }
    val name get() = looks[0].name
    val author get() = looks[0].author
    /** What its author calls this state of it, such as 1.2. */
    val version: String get() = doc.optString("version").ifEmpty { "1" }
    val first get() = looks[0]
}

/** A theme together with what the user has ticked for it. */
class Choice(val set: ThemeSet, /** Which of its looks. */ val look: Int = 0, /** Off for Mira's own, which are always there. */ val keep: Boolean = !set.own,
    /** Settings of the user that stay. */ val mine: List<Pref<String>> = emptyList(), val restyle: Boolean? = null, val saveFirst: Boolean = false, val wallpaper: Boolean = false, /** Whether that is to move, where it can: see [Theme.moves]. */ val moves: Boolean = false, /** Which half is being looked at. Null: the one that would be on now. */ val dark: Boolean? = null, /** What the theme is not to change: any of [PARTS]. */ val leave: Set<String> = emptySet()) {
    companion object { const val COLORS = "COLORS"; const val ICONS = "ICONS"; val PARTS = setOf(COLORS, ICONS) }
    val theme get() = set.looks[look]
}

/** Reads and writes theme files. Mira's own are explained in docs/THEME_FORMAT.md. They and Nova's are a zip with a JSON file and perhaps pictures. */
object ThemeFile {
    /** Nova's file has the same name as Mira's. */
    private const val MAIN = "theme.json"
    /** Where themes were up to Mira 0.4. That version finds a note in there now, which has it say that the theme is too new for it. */
    private const val OLD = "mira-theme.json"
    /** Goes up only if a Mira that does not know of it could not make sense of a theme. Whatever is merely added is skipped there, and the user told. */
    const val FORMAT = 2
    private const val HELP = "https://github.com/Mira-Home/MiraLauncher/blob/main/docs/THEME_FORMAT.md"
    private const val PAINTED = "mira:"; private const val NONE = "none"; private const val LOOKS = 60

    /** The settings that make up a look. */
    val keys: Set<String> = ThemeWords.byKey.keys

    /** The look as it is now. */
    fun current(app: App, name: String) = Theme(name, "", P.all.filter { it.key in keys }.filter { it.key !in ThemeWords.habits || app.prefs.has(it) }.associate { it.key to app.prefs[it] }, pack = app.prefs[P.iconPack].let { Pack(it, IconPack.installed(app)[it] ?: it) })

    fun looksLike(b: ByteArray) = if (NovaReader.isZip(b)) try { entries(b, want = ::main).isNotEmpty() } catch (_: IOException) { false } catch (_: IllegalArgumentException) { false } else bare(b)

    /** Somebody may have written no more than the JSON file, which is all that a theme without pictures needs. */
    private fun bare(b: ByteArray) = b.size < 1_000_000 && String(b).let { s -> s.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("{") && LOOK.containsMatchIn(s) }
    private val LOOK = Regex("\"(look|variants|inDark)\"\\s*:")

    /** Whoever puts the parts together again by hand may well put the folder around them in, too. */
    private fun main(name: String) = name.substringAfterLast('/').let { it == MAIN || it == OLD } && !name.startsWith("__MACOSX")

    /** People write these by hand. A comma too many does no harm, and of any other slip they hear in which line it is. */
    private fun json(context: Context, b: ByteArray): JSONObject {
        val s = SPARE.replace(String(b).removePrefix("\uFEFF")) { it.groupValues[1] }
        try { return JSONObject(s) } catch (e: JSONException) {
            val at = Regex("at character (\\d+) of").find(e.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: throw e
            throw BackupException(context.str(R.string.error_theme_line, s.take(at).count { it == '\n' } + 1), e)
        }
    }
    /** Texts, which stay, and commas with nothing after them. */
    private val SPARE = Regex("(\"(?:[^\"\\\\]++|\\\\.)*+\")|,(?=\\s*[}\\]])")

    private fun entries(b: ByteArray, context: Context? = null, want: (String) -> Boolean): Map<String, ByteArray> = ZipInputStream(b.inputStream()).use { zip ->
        val out = LinkedHashMap<String, ByteArray>()
        while (true) { val e = zip.nextEntry ?: break; if (!e.isDirectory && want(e.name)) out[e.name] = if (context == null) ByteArray(0) else zip.readLimited(context) }
        out
    }

    fun read(context: Context, b: ByteArray, file: String? = null): ThemeSet = try {
        val zip = NovaReader.isZip(b); val texts = if (zip) entries(b, context, ::main) else mapOf(MAIN to b)
        val at = texts.keys.minWithOrNull(compareBy({ it.count { c -> c == '/' } }, { it.endsWith(OLD) })) ?: throw BackupException(context.str(R.string.error_theme_damaged))
        val o = json(context, texts.getValue(at)); val folder = at.substringBeforeLast('/', "").let { if (it.isEmpty()) it else "$it/" }
        fun picture(name: String?) = name?.takeIf { it.isNotEmpty() }?.let { n -> entries(b, context) { it == folder + n }[folder + n] }
        if (at.endsWith(OLD)) {
            if (o.getInt("version") > 1) throw BackupException(context.str(R.string.error_newer_theme))
            old(context, o, picture(o.optString("wallpaper")), file)
        } else if (o.has("formatVersion") || listOf("format", "look", "variants", DARK).none(o::has)) of(Nova(o).read(context, picture(o.optJSONObject("wallpaper")?.optString("file"))), "nova:" + o.optString("id").ifEmpty { o.optString("name") }, file = file)
        else {
            if (o.optInt("format", FORMAT) > FORMAT) throw BackupException(context.str(R.string.error_newer_theme))
            val names = pictures(o)
            parse(context, o, if (zip) entries(b, context) { it.removePrefix(folder) in names }.mapKeys { it.key.removePrefix(folder) } else emptyMap(), file)
        }
    } catch (e: BackupException) { throw e
    } catch (e: JSONException) { throw damaged(context, e) } catch (e: IOException) { throw damaged(context, e) } catch (e: IllegalArgumentException) { throw damaged(context, e)
    // One thing inside another a hundred thousand times over is no theme.
    } catch (e: StackOverflowError) { throw damaged(context, e) }
    private fun damaged(c: Context, e: Throwable) = BackupException(c.str(R.string.error_theme_damaged), e)

    /** The names of the pictures that are used somewhere in there. */
    private fun pictures(o: JSONObject) = (listOf(o) + variants(o)).flatMap { listOfNotNull(it, it.optJSONObject(DARK)) }.map { it.optString("wallpaper") }.toSet()
    private fun variants(o: JSONObject): List<JSONObject> = o.optJSONArray("variants")?.let { a -> (0 until minOf(a.length(), LOOKS)).mapNotNull(a::optJSONObject) }.orEmpty()

    /** What [doc] says. Each variant has what the theme has, except for what it says itself. */
    fun parse(context: Context, doc: JSONObject, pictures: Map<String, ByteArray>, file: String? = null, own: Boolean = false): ThemeSet {
        val name = ThemeWords.text(context, doc, "name"); val author = doc.optString("author")
        fun colours(o: JSONObject) = o.optJSONObject("palette")?.let { p -> p.keys().asSequence().mapNotNull { k -> ThemeWords.color(p.optString(k))?.let { k to it } }.toMap() }.orEmpty()
        val palette = colours(doc); val base = doc.optJSONObject("look") ?: JSONObject()
        val rest = if (doc.optString("everythingElse") == "default") P.all.filter { it.key in keys && it.key !in ThemeWords.habits }.associate { it.key to it.default } else emptyMap()
        fun odd(o: JSONObject, known: Set<String>, where: String = "") = o.keys().asSequence().filter { it !in known }.map { where + ThemeWords.like(it, known) }.toList() +
            o.optJSONObject("palette")?.let { p -> p.keys().asSequence().filter { ThemeWords.color(p.optString(it)) == null }.map { "${where}palette.$it: ${p.opt(it)}" }.toList() }.orEmpty()
        val odd = odd(doc, KNOWN); val ids = hashSetOf("")
        val looks = (listOf(doc) + variants(doc)).mapIndexed { i, o ->
            val inks = if (i == 0) palette else palette + colours(o); val missed = ArrayList(odd); if (i > 0) missed += odd(o, OF_VARIANT, "variants[${ThemeWords.text(context, o, "name")}]."); val more = if (i == 0) null else o.optJSONObject("look")
            // A variant can do with another palette alone, so the theme's own look is read again with that.
            val s = rest + ThemeWords.read(base, inks, missed) + (more?.let { ThemeWords.read(it, inks, missed) } ?: emptyMap())
            val paper = if (i > 0 && !o.has("wallpaper")) doc.optString("wallpaper") else o.optString("wallpaper")
            val pack = more?.optJSONObject("icons")?.opt(ThemeWords.PACK) ?: base.optJSONObject("icons")?.opt(ThemeWords.PACK)
            val painted = if (paper.startsWith(PAINTED)) paper.removePrefix(PAINTED).uppercase(Locale.ROOT).takeIf { it in Wallpapers.names } else null
            if (paper.isNotEmpty() && paper != NONE && painted == null && paper !in pictures) missed += "wallpaper: $paper"
            // Dark mode does the same again, on top of that. A variant that has a part of its own about it has that instead of the theme's.
            val dark = (if (i > 0 && o.has(DARK)) o else doc).optJSONObject(DARK)?.let { dim ->
                missed += odd(dim, OF_DARK, "$DARK."); val tones = inks + colours(dim); val its = dim.optJSONObject("look")
                val n = settled(listOfNotNull(base, more, its).fold(rest) { all, l -> all + ThemeWords.read(l, tones, missed) }); val day = settled(s)
                if (its?.optJSONObject("dark")?.keys()?.asSequence()?.any { it in WHEN } == true) missed += "$DARK: dark.mode"
                val from = if (dim.has("wallpaper")) dim.optString("wallpaper") else paper; val made = if (from.startsWith(PAINTED)) from.removePrefix(PAINTED).uppercase(Locale.ROOT).takeIf { it in Wallpapers.names } else null
                if (from.isNotEmpty() && from != NONE && made == null && from !in pictures) missed += "$DARK.wallpaper: $from"
                val seen = HashMap(n).apply {
                    for (k in Themes.MODE) day[k]?.let { put(k, it) } ?: remove(k)
                    // A surface whose colour is another one here is to be seen in that. Dark mode would have its own for it.
                    val told = its?.let { ThemeWords.read(it, tones, ArrayList()).keys }.orEmpty()
                    for ((p, own) in Look.pairs) if (n[p.key] != day[p.key] && n[own.key] == day[own.key] && own.key !in told) n[p.key]?.let { put(own.key, it) }
                }
                if (seen == day && from == paper) null else Theme(name, author, seen, pictures[from], painted = made, pack = ThemeWords.pack(its?.optJSONObject("icons")?.opt(ThemeWords.PACK) ?: pack)?.takeIf { it.pkg.isNotEmpty() })
            }
            // Each is known by its own name, so that the one in use can be told from the others.
            var id = if (i == 0) "" else o.optString("id").ifEmpty { ThemeWords.plain(o, "name") }; if (i > 0) while (!ids.add(id)) id += "+"
            Theme(name, author, settled(s), pictures[paper], missed.distinct(), painted, id, ThemeWords.text(context, o, if (i == 0) "variant" else "name"), ThemeWords.pack(pack)?.takeIf { it.pkg.isNotEmpty() }, dark)
        }
        return ThemeSet(doc, pictures, looks, file, own)
    }
    private val KNOWN = setOf("help", "format", "id", "name", "author", "version", "about", "variant", "wallpaper", "palette", "everythingElse", "look", DARK, "variants")
    private val OF_VARIANT = setOf("id", "name", "about", "wallpaper", "palette", "look", DARK, HERE)
    /** What is different in the dark. */
    private const val DARK = "inDark"
    private val OF_DARK = setOf("wallpaper", "palette", "look")
    /** When it is dark cannot depend on whether it is. */
    private val WHEN = setOf("mode", "from", "to")

    /** Settings that came later are off in a theme that has the ones they belong to but says nothing about them. */
    private fun settled(s: Map<String, Any>): Map<String, Any> = HashMap(s).also { out ->
        if (P.wallpaperColors.key in out) { out.putIfAbsent(P.wallpaperExcept.key, emptySet<String>()); out.putIfAbsent(P.oneColor.key, 0) }
        if (P.nightColor.key in out) { out.putIfAbsent(P.nightBlack.key, false); out.putIfAbsent(P.blackExcept.key, emptySet<String>()) }
    }

    /** The first format, which had Mira's own names for everything and one look only. */
    private fun old(context: Context, o: JSONObject, picture: ByteArray?, file: String?): ThemeSet {
        val s = o.getJSONObject("settings"); val out = HashMap<String, Any>(); val unknown = ArrayList<String>()
        for (k in s.keys()) {
            val v = s.get(k).let { a -> if (a is JSONArray) (0 until a.length()).map { a.getString(it) }.toSet() else a }
            // Whatever is no part of a look has no business in a theme from someone else.
            if (k !in keys) unknown += k else if (v is Int || v is Boolean || v is String || v is Set<*>) out[k] = v
        }
        val pack = (out[P.iconPack.key] as? String)?.takeIf { it.isNotEmpty() }
        return of(Theme(o.optString("name"), o.optString("author"), settled(out), picture, unknown, pack = pack?.let { Pack(it, IconPack.installed(context)[it] ?: it) }), "old:" + o.optString("name"), file = file)
    }

    /** A theme with this look alone. */
    fun of(t: Theme, id: String, version: String = "1", file: String? = null): ThemeSet {
        val plain = P.all.filter { it.key in keys }
        // A whole look is told by what is unlike Mira's own, which is far less to read. One saved by an older Mira lacks what came later.
        val whole = plain.count { it.key in t.settings } > plain.size * 3 / 4; val said = if (whole) t.settings - plain.filter { it.key !in ThemeWords.habits && t.settings[it.key] == it.default }.map { it.key }.toSet() else t.settings
        val palette = ThemeWords.palette(said); val (paper, own) = hanging(t, "wallpaper", emptyMap()); val (dark, theirs) = dark(t, "wallpaper-dark", palette, own)
        val doc = JSONObject().put("help", HELP).put("format", FORMAT).put("id", id).put("name", t.name).put("author", t.author).put("version", version)
        if (paper != NONE) doc.put("wallpaper", paper)
        if (palette.isNotEmpty()) doc.put("palette", JSONObject().apply { palette.forEach { (k, c) -> put(k, ThemeWords.hex(c)) } })
        if (whole) doc.put("everythingElse", "default")
        doc.put("look", ThemeWords.write(said, palette, t.pack)); dark?.let { doc.put(DARK, it) }
        return ThemeSet(doc, own + theirs, listOf(t), file)
    }
    /** What [t] has for a wallpaper, as it is written, and the picture if there is none like it [there] yet. */
    private fun hanging(t: Theme, name: String, there: Map<String, ByteArray>): Pair<String, Map<String, ByteArray>> = t.wallpaper?.let { b -> there.entries.firstOrNull { it.value.contentEquals(b) }?.let { it.key to emptyMap() } ?: fileName(b, name).let { it to mapOf(it to b) } }
        ?: ((t.painted?.let { PAINTED + it.lowercase(Locale.ROOT) } ?: NONE) to emptyMap())
    /** The part of a file about how [t] differs in the dark, with the pictures it needs. */
    private fun dark(t: Theme, name: String, palette: Map<String, Int>, there: Map<String, ByteArray>): Pair<JSONObject?, Map<String, ByteArray>> {
        val d = t.dark ?: return null to emptyMap(); val o = JSONObject()
        val keys = d.settings.keys.filter { it !in Themes.MODE && d.settings[it] != t.settings[it] }.toSet()
        // A surface that has another colour here is seen in that. What dark mode has for it is only said if it is not the same.
        val (same, own) = Look.pairs.filter { (p, _) -> p.key in keys }.partition { (p, o) -> d.settings[o.key].let { it == null || it == d.settings[p.key] } }
        val s = d.settings.filterKeys { k -> k in keys && same.none { it.second.key == k } || own.any { it.second.key == k } }
        val more = if (d.painted == t.painted && d.wallpaper contentEquals t.wallpaper) emptyMap() else hanging(d, name, there).let { (n, p) -> o.put("wallpaper", n); p }
        if (s.isNotEmpty()) o.put("look", ThemeWords.write(s, palette, d.pack))
        return o.takeIf { it.length() > 0 } to more
    }
    private fun fileName(b: ByteArray, name: String) = name + when { b.size > 3 && b[0] == 0x89.toByte() -> ".png"; b.size > 12 && String(b, 8, 4, Charsets.ISO_8859_1) == "WEBP" -> ".webp"; else -> ".jpg" }

    /** [doc] the way that people like to read it. */
    fun text(doc: JSONObject): String = LIST.replace(doc.toString(2).replace("\\/", "/")) { m -> "[" + m.groupValues[1].trim().split(Regex(",\\s*\n\\s*")).joinToString() + "]" } + "\n"
    /** A list of nothing but texts, which fits on a line. */
    private val LIST = Regex("\\[\n((?:\\s*\"(?:\\\\.|[^\"\\\\\n])*\",?\n)+)\\s*]")

    fun write(t: ThemeSet): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            fun put(name: String, b: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(b); zip.closeEntry() }
            put(MAIN, text(t.doc).toByteArray())
            put(OLD, JSONObject().put("version", FORMAT).put("note", "The theme is in $MAIN. This file only tells Mira 0.4 that it is too old for it.").toString(2).toByteArray())
            t.pictures.forEach(::put)
        }
    }.toByteArray()

    // ---- Changes to a theme ---------------------------------------------------------------------------------------

    /** Everything that is in the file stays as its author wrote it, except for what [f] changes. */
    private fun edit(c: Context, t: ThemeSet, pictures: Map<String, ByteArray> = t.pictures, f: JSONObject.() -> Unit): ThemeSet {
        val doc = JSONObject(t.doc.toString()).apply(f); val used = pictures(doc)
        return parse(c, doc, pictures.filterKeys { it in used }, t.file)
    }
    /** The part of the file that is about this one of its looks. */
    private fun JSONObject.part(look: Int) = if (look == 0) this else variants(this)[look - 1]

    fun details(c: Context, t: ThemeSet, name: String, author: String, version: String) = edit(c, t) { ThemeWords.say(c, this, "name", name); put("author", author); put("version", version) }
    fun call(c: Context, t: ThemeSet, look: Int, name: String) = edit(c, t) { part(look).run { if (look > 0 && !has("id")) put("id", ThemeWords.plain(this, "name")); ThemeWords.say(c, this, if (look == 0) "variant" else "name", name) } }
    /** Another theme that is the same so far. */
    fun twin(c: Context, t: ThemeSet, name: String, id: String) = parse(c, JSONObject(t.doc.toString()).put("id", id).put("name", name), t.pictures)

    /** The look [t] as one more of [set]: only what differs from its first is written. */
    fun add(c: Context, set: ThemeSet, t: Theme, name: String): ThemeSet { val taken = set.looks.map { it.variant }; return add(c, set, t, name, generateSequence(1) { it + 1 }.map { "added-$it" }.first { it !in taken }, true) }
    private fun add(c: Context, set: ThemeSet, t: Theme, /** One text, or one for each language. */ name: Any, id: String, here: Boolean): ThemeSet {
        val was = set.first.settings
        // What only this look sets is Mira's own in the first one, or else nobody knows.
        val differs = t.settings.filter { (k, v) -> was[k] != v && (k in was || v != P.byKey(k)?.default) }
        val palette = set.doc.optJSONObject("palette")?.let { p -> p.keys().asSequence().mapNotNull { k -> ThemeWords.color(p.optString(k))?.let { k to it } }.toMap() }.orEmpty()
        val (paper, own) = hanging(t, "wallpaper-$id", set.pictures); val (dark, theirs) = dark(t, "wallpaper-$id-dark", palette, set.pictures + own)
        return edit(c, set, set.pictures + own + theirs) {
            val v = JSONObject().put("id", id).put("name", name).apply { if (here) put(HERE, true) }.put("wallpaper", paper).put("look", ThemeWords.write(differs, palette, t.pack))
            // What the theme itself does in the dark is not for a look that has nothing of the kind.
            if (dark != null) v.put(DARK, dark) else if (has(DARK)) v.put(DARK, NONE)
            (optJSONArray("variants") ?: JSONArray().also { put("variants", it) }).put(v)
        }
    }
    /** The look [t] as what [set] is in the dark: only what differs from its first is written. */
    fun dim(c: Context, set: ThemeSet, t: Theme): ThemeSet {
        val first = set.first; val eyes = Look(c, Prefs(c, t.settings))
        // Whatever can be seen now is what it is to be, whether it comes from the settings for the day or from those for the night.
        val s = first.settings + t.settings.filterKeys { it !in Themes.MODE } + P.nightOwn.keys.plus("SEARCH").associate { eyes.source(it).key to eyes.set(it) }.let { now -> Look.pairs.flatMap { (p, own) -> (now[own.key] ?: now[p.key] ?: t.settings[p.key])?.let { v -> listOf(p.key to v, own.key to v) }.orEmpty() } }
        val palette = set.doc.optJSONObject("palette")?.let { p -> p.keys().asSequence().mapNotNull { k -> ThemeWords.color(p.optString(k))?.let { k to it } }.toMap() }.orEmpty()
        val (dark, more) = dark(first.copy(dark = Theme(t.name, "", s, t.wallpaper ?: first.wallpaper, painted = if (t.wallpaper == null) t.painted ?: first.painted else null, pack = t.pack)), "wallpaper-dark-" + Integer.toHexString(s.hashCode()), palette, set.pictures)
        return edit(c, set, set.pictures + more) {
            if (dark == null) remove(DARK) else put(DARK, dark)
            // It would never be seen otherwise.
            if (first.settings[P.nightMode.key].let { it == "OFF" || it == "ALWAYS" }) (optJSONObject("look") ?: JSONObject().also { put("look", it) }).let { l -> (l.optJSONObject("dark") ?: JSONObject().also { l.put("dark", it) }).put("mode", if (Support.systemNight) "system" else "time") }
        }
    }

    /** One of the user's own that was added to somebody else's theme. It is not lost when that is updated. */
    private const val HERE = "addedByMe"

    /** Without this one of its looks. If it is the first, the next takes its place, and the others stay as they are. */
    fun drop(c: Context, t: ThemeSet, look: Int): ThemeSet {
        if (look > 0) return edit(c, t) { put("variants", JSONArray(variants(this).filterIndexed { i, _ -> i != look - 1 })) }
        val next = t.looks[1]; val left = t.looks.drop(2); val here = variants(t.doc).filter { it.optBoolean(HERE) }.map { it.optString("id") }; val said = t.looks.zip(listOf(t.doc.opt("variant")) + variants(t.doc).map { it.opt("name") }) { l, n -> l.variant to (n ?: "") }.toMap()
        val new = of(next, t.id, t.version).let { s -> edit(c, ThemeSet(s.doc, s.pictures, s.looks, t.file)) { put("variant", said[next.variant]); for (k in listOf("name", "about")) t.doc.opt(k)?.let { put(k, it) } } }
        return left.fold(new) { s, l -> add(c, s, l, said.getValue(l.variant), l.variant, l.variant in here) }
    }

    /** With another wallpaper for one of its looks, or without any. [dark]: only for what that is in the dark. */
    fun hang(c: Context, t: ThemeSet, look: Int, picture: ByteArray?, dark: Boolean = false): ThemeSet {
        val file = picture?.let { fileName(it, "wallpaper" + (if (look == 0) "" else "-$look") + (if (dark) "-dark" else "") + (if (t.pictures.keys.any { n -> n.startsWith("wallpaper") }) "-" + Integer.toHexString(it.contentHashCode()) else "")) }
        return edit(c, t, t.pictures + (if (file != null) mapOf(file to picture) else emptyMap())) {
            if (dark) { part(look).run { optJSONObject(DARK) ?: JSONObject().also { put(DARK, it) } }.put("wallpaper", file ?: NONE); return@edit }
            // The others go on having what they had from the first.
            if (look == 0) variants(this).filter { !it.has("wallpaper") }.forEach { v -> v.put("wallpaper", optString("wallpaper").ifEmpty { NONE }) }
            if (file != null) part(look).put("wallpaper", file) else if (look == 0) remove("wallpaper") else part(look).put("wallpaper", NONE)
        }
    }

    /** [new] in the place of [was], with the looks that the user has added to that. */
    fun update(c: Context, was: ThemeSet, new: ThemeSet): ThemeSet {
        val mine = variants(was.doc).filter { it.optBoolean(HERE) }; val there = new.looks.map { it.variant }
        return if (mine.isEmpty()) new else edit(c, new, was.pictures + new.pictures) { val a = optJSONArray("variants") ?: JSONArray().also { put("variants", it) }; mine.filter { it.optString("id") !in there }.forEach(a::put) }
    }

    /** Whether version [a] is later than [b]. Numbers count as numbers: 1.10 comes after 1.9. */
    fun later(a: String, b: String): Boolean {
        fun parts(s: String) = Regex("\\d+").findAll(s).map { it.value.take(9).toInt() }.toList()
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrNull(i) ?: 0) - (y.getOrNull(i) ?: 0); if (d != 0) return d > 0 }
        return false
    }
    /** The version after this one: 1.2 becomes 1.3. */
    fun next(version: String) = Regex("\\d+(?!.*\\d)").find(version)?.takeIf { it.value.length < 9 }?.let { version.replaceRange(it.range, "${it.value.toInt() + 1}") } ?: "$version 2"

    /** Nova's format, version 1, worked out from its own files. */
    private class Nova(private val o: JSONObject) {
        private val out = HashMap<String, Any>()
        private val unknown = ArrayList<String>()
        private fun <T : Any> set(p: Pref<T>, v: T) { out[p.key] = v }
        private fun color(o: JSONObject?, k: String): Int? = o?.optString(k)?.takeIf { it.isNotEmpty() }?.let(Color::parseColor)
        private fun rest(o: JSONObject, at: String, known: Set<String>) { for (k in o.keys()) if (k !in known) unknown += at + k }

        fun read(context: Context, picture: ByteArray?): Theme {
            if (o.optInt("formatVersion", 1) > 1) throw BackupException(context.str(R.string.error_newer_nova_theme))
            rest(o, "", setOf("formatVersion", "id", "name", "author", "mode", "color", "icons", "shape", "wallpaper", "surfaceStyle"))
            val mode = o.optString("mode")
            when (mode) { "dark" -> set(P.nightMode, "ALWAYS"); "light" -> set(P.nightMode, "OFF"); "" -> Unit; else -> unknown += "mode: $mode" }
            o.optJSONObject("color")?.let { colors(it, mode == "dark") }
            o.optJSONObject("icons")?.let { i ->
                rest(i, "icons.", setOf("type", "tile", "glyph"))
                when (val t = i.optString("type")) {
                    "glass" -> set(P.iconStyle, "GLASS")
                    "glyph" -> { set(P.iconStyle, "GLYPH"); color(i, "tile")?.let { set(P.iconTile, it) }; color(i, "glyph")?.let { set(P.iconGlyph, it) } }
                    else -> unknown += "icons: $t"
                }
            }
            o.optString("shape").takeIf { it.isNotEmpty() }?.let { s -> NovaMapper.SHAPES[s.uppercase(java.util.Locale.ROOT)]?.let { set(P.iconShape, it) } ?: run { unknown += "shape: $s" } }
            o.optString("surfaceStyle").takeIf { it.isNotEmpty() }?.let { if (it == "glass") set(P.glass, true) else unknown += "surfaceStyle: $it" }
            return Theme(o.optString("name"), o.optString("author"), out, picture, unknown)
        }

        private fun colors(c: JSONObject, dark: Boolean) {
            rest(c, "color.", setOf("seed", "surfaces", "darkSurfaces"))
            val day = c.optJSONObject("surfaces"); val night = c.optJSONObject("darkSurfaces")
            // The wallpaper's colour would cover those that the theme brings.
            set(P.wallpaperColors, false); set(P.oneColor, 0); set(P.wallpaperExcept, emptySet()); set(P.nightBlack, false); set(P.nightTargets, P.nightTargets.default)
            // Whatever has no colour of its own takes on a hint of the main one.
            color(c, "seed")?.let { seed ->
                val pale = ColorUtils.blendARGB(seed, Color.WHITE, .9f); val deep = ColorUtils.blendARGB(seed, 0xFF0E0F12.toInt(), .8f)
                for (p in listOf(P.drawerColor, P.folderBackground, P.searchColor, P.popupColor, P.searchBarColor)) set(p, pale)
                set(P.nightColor, deep); set(P.searchNightColor, deep); set(P.folderIconColor, ColorUtils.setAlphaComponent(pale, 0xA0))
            }
            P.nightOwn.values.forEach { set(it, 0) }
            color(c, "seed")?.let { set(P.nightOwn.getValue("FOLDER_ICON"), ColorUtils.setAlphaComponent(ColorUtils.blendARGB(it, 0xFF3A3D46.toInt(), .75f), 0xC0)) }
            fun surface(name: String, p: Pref<Int>, atNight: Pref<Int>?) {
                color(day?.optJSONObject(name), "bg")?.let { set(p, it) }
                if (atNight != null) (color(night?.optJSONObject(name), "bg") ?: if (dark) color(day?.optJSONObject(name), "bg") else null)?.let { set(atNight, it) }
            }
            surface("dock", P.dockColor, P.nightOwn["DOCK"]); surface("desktopSearchBar", P.searchBarColor, P.nightOwn["SEARCH_BAR"])
            surface("drawer", P.drawerColor, P.nightOwn["DRAWER"]); surface("drawerSearchBar", P.drawerSearchColor, P.nightOwn["DRAWER_SEARCH"])
            surface("desktopFolderIcon", P.folderIconColor, P.nightOwn["FOLDER_ICON"]); surface("desktopFolder", P.folderBackground, P.nightOwn["FOLDER"])
            surface("popupMenu", P.popupColor, P.nightOwn["POPUP"]); surface("searchWindow", P.searchColor, P.searchNightColor); surface("numericBadge", P.badgeColor, null)
            if (P.badgeColor.key in out) { set(P.badgeAutoColor, false); set(P.badgeText, color(day?.optJSONObject("numericBadge"), "fg") ?: 0); set(P.badgeLine, 0) }
            for ((name, p) in listOf("dock" to P.dockCell, "drawer" to P.drawerCell, "desktopFolder" to P.folderCell)) color(day?.optJSONObject(name), "fg")?.let { set(p.labelColor, it) }
            // Text elsewhere is black or white by itself, whichever reads better.
            val known = setOf("dock", "desktopSearchBar", "drawer", "drawerSearchBar", "desktopFolderIcon", "desktopFolder", "popupMenu", "searchWindow", "numericBadge")
            unknown += listOfNotNull(day, night).flatMap { s -> s.keys().asSequence().filter { it !in known }.map { "color.$it" } }.distinct()
        }
    }
}

/** The themes kept on this phone, and putting them on. */
class Themes(private val app: App) {
    private val dir = File(app.filesDir, "themes")
    private val before = File(app.filesDir, "before-theme.json")

    /** Tells one state of the kept themes from another, without reading them. */
    fun kept() = dir.listFiles().orEmpty().map { it.name to it.lastModified() }.toSet()

    /** Kept themes by file name, in alphabetical order. */
    fun all(): Map<String, ThemeSet> = dir.listFiles().orEmpty().mapNotNull { f -> try { f.name to ThemeFile.read(app, f.readBytes(), f.name) } catch (_: IOException) { null } }.sortedWith(compareBy(java.text.Collator.getInstance()) { it.second.name }).toMap()

    /** The files themselves, for a backup. */
    fun files(): Map<String, ByteArray> = dir.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { f -> try { f.name to f.readBytes() } catch (_: IOException) { null } }.toMap()

    /** Mira's own. */
    fun ready(): List<ThemeSet> = Ready.all(app)

    /** Another state of one that is here already takes its place. Tells the name of its file. */
    fun keep(t: ThemeSet): String {
        dir.mkdirs()
        val file = t.file ?: all().entries.firstOrNull { it.value.id == t.id && t.id.isNotEmpty() }?.key ?: fresh().name
        // Not half of it, should Mira be ended meanwhile.
        val f = File(dir.parentFile, "theme.part"); f.writeBytes(ThemeFile.write(t)); if (!f.renameTo(File(dir, file))) throw IOException(file)
        return file
    }
    /** Keeps a look that the user has now under its name. One of theirs that has the same name is replaced by the next version of it. */
    fun keep(t: Theme): String {
        val same = named(t.name)
        return keep(if (same == null) ThemeFile.of(t, newId()) else ThemeFile.of(Theme(t.name, t.author.ifEmpty { same.author }, t.settings, t.wallpaper, t.unknown, t.painted, pack = t.pack, dark = t.dark), same.id, ThemeFile.next(same.version), same.file))
    }
    /** The look as it is now, with [paper] as its wallpaper, or the [painted] one. If the theme in use has another half, that goes along. */
    fun current(name: String, paper: ByteArray?, painted: String? = null): Theme {
        val now = ThemeFile.current(app, name).run { Theme(name, author, settings, paper, unknown, painted.takeIf { paper == null }, pack = pack) }; val (dark, differs) = halves.other() ?: return now
        val picture = if (paper == null && painted == null) null to null else halves.paper(dark); val s = now.settings + differs.mapNotNull { (k, v) -> (v ?: P.byKey(k)?.default)?.let { k to it } }
        val pack = (s[P.iconPack.key] as String).takeIf { it.isNotEmpty() }?.let { Pack(it, IconPack.installed(app)[it] ?: it) }
        val other = Theme(name, "", s, picture.second ?: paper.takeIf { picture.first == null }, painted = picture.first ?: painted.takeIf { picture.second == null && paper == null }, pack = pack)
        return if (dark) now.copy(dark = other) else other.copy(dark = now)
    }
    fun named(name: String) = all().values.firstOrNull { it.name == name }
    fun newId() = "my-" + java.util.UUID.randomUUID().toString().take(13)
    private fun fresh() = generateSequence(System.currentTimeMillis()) { it + 1 }.map { File(dir, "$it.miratheme") }.first { !it.exists() }

    /** Adds themes from a backup, as they are: an icon pack may be installed later. One that is here already is left out. */
    fun add(files: List<ByteArray>) {
        val there = all().values.mapTo(HashSet()) { it.id }
        for (f in files) { val t = try { ThemeFile.read(app, f) } catch (_: IOException) { continue }; if (there.add(t.id)) { dir.mkdirs(); fresh().writeBytes(f) } }
    }
    fun drop(file: String) { File(dir, File(file).name).delete() }

    val canUndo get() = before.exists()

    /** Puts on what the user has chosen, and keeps what they wanted kept. The wallpaper comes separately: see [hang]. */
    fun use(c: Choice) {
        endTrial()
        val name = c.theme.name.ifEmpty { app.str(R.string.unnamed_theme) }
        if (c.saveFirst) keep(current(app.str(R.string.look_before, name, java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))), Paper.copy(app), Film.shown(app)))
        if (c.keep && c.set.file == null) keep(c.set)
        c.restyle?.let { app.prefs[P.styleOwnIcons] = it }
        apply(with(c.theme, c.mine, c.leave)) { put("id", c.set.id).put("leave", JSONArray(c.leave)).put("variant", c.theme.variant).put("mine", JSONArray(c.mine.map { it.key })).put("hung", c.wallpaper).put("moves", c.wallpaper && c.moves && c.theme.moves) }
    }

    /** Makes the theme's picture the wallpaper of the home screen: the one of the half that is on. [moves]: as Mira's live wallpaper, if that is on. Not for the main thread. */
    fun hang(t: Theme, moves: Boolean = false): Boolean = put(t.half(isDark(t)), moves && t.moves).also { if (it) halves.hangs() }
    /**
     * The same for [c], and in the background. If it is to move, and Mira's live wallpaper is not on yet, only
     * the user can turn that on, on Android's own screen, which [ask] is to open. What becomes of that is seen to in [answered].
     */
    fun hang(c: Choice, ask: (android.content.Intent) -> Unit, done: (Boolean) -> Unit) {
        val to = android.os.Handler(app.mainLooper); asked.delete()
        if (c.moves && c.theme.moves && Alive.works(app) && !Film.on(app)) try {
            Film.choose(app, Film.What(c.theme.half(isDark(c.theme)).painted, null)); asked.writeText(""); return ask(Film.ask(app))
        } catch (_: android.content.ActivityNotFoundException) { asked.delete() } catch (_: SecurityException) { asked.delete() }
        kotlin.concurrent.thread(name = "wallpaper") { val ok = hang(c.theme, c.moves); to.post { done(ok) } }
    }
    private val asked = File(app.filesDir, "asked-wallpaper")
    /** To be called when the user may be back from Android's screen. If they are [here] and did not want a wallpaper that moves, they get the same one as a picture. */
    fun answered(here: () -> Boolean, done: (Boolean) -> Unit) {
        if (!asked.exists()) return; asked.delete(); val to = android.os.Handler(app.mainLooper)
        kotlin.concurrent.thread(name = "wallpaper") {
            // It takes a moment until it is on.
            val end = android.os.SystemClock.uptimeMillis() + PATIENCE; while (!Film.on(app) && android.os.SystemClock.uptimeMillis() < end) Thread.sleep(50)
            // They have not even seen it yet, or are looking at it once more.
            if (!Film.on(app) && !here()) { asked.writeText(""); return@thread }
            val ok = Film.on(app) || put(Theme("", "", emptyMap(), painted = Film.now(app).painted)); if (ok) halves.hangs(); to.post { done(ok) }
        }
    }
    private fun put(t: Theme, moves: Boolean = false): Boolean {
        if (moves && t.painted in Scenery.ALL && Film.on(app)) { Film.choose(app, Film.What(t.painted, null)); return true }
        if (t.wallpaper != null) return Paper.hang(app, t.wallpaper)
        return t.painted == null || Paper.hang(app, Wallpapers.forScreen(app, t.painted))
    }

    // ---- Trying one on ----

    private val trial = File(app.filesDir, "trial-theme.json")
    /** Whether one is being tried on now. [trying] also tells of the last one, for the way back to its page. */
    val onTrial get() = trial.exists()
    /** Has the home screen look the way it would. What was there before is noted in a file, in case Mira is ended meanwhile. */
    fun tryOn(c: Choice) {
        endTrial()
        val was = app.prefs.snapshot(); val t = with(c.theme, c.mine, c.leave); val then = then(t, c.dark) + (c.restyle?.let { mapOf(P.styleOwnIcons.key to it) } ?: emptyMap()) +
            // The other half than the one for now.
            (isDark(t, c.dark).takeIf { it != isDark(t) }?.let { mapOf(P.nightMode.key to if (it) "ALWAYS" else "OFF") } ?: emptyMap())
        trial.writeText(JSONObject().apply { then.keys.forEach { k -> put(k, JSONArray(listOf(json(was[k])))) } }.toString())
        app.prefs.restore(then); app.changed()
    }
    /** Returns whether there was one. */
    fun endTrial(): Boolean {
        if (!trial.exists()) return false
        try { val o = JSONObject(trial.readText()); app.prefs.restore(o.keys().asSequence().associateWith { value(o.getJSONArray(it).get(0)) }) } catch (_: JSONException) { }
        trial.delete(); app.changed(); turn(); return true
    }
    /** Whether it would be dark if [t] were on now. [asIf]: rather than that, if [t] can be both. */
    fun isDark(t: Theme, asIf: Boolean? = null) = asIf?.takeIf { changes(t) } ?: Look.isNight(Prefs(app, earlier() + t.settings))
    /** Whether [t] is not always light or always dark. */
    fun changes(t: Theme) = Prefs(app, earlier() + t.settings)[P.nightMode] in setOf("SYSTEM", "TIME", "SUN")
    /** The settings that would be others with [t], and what they would be. */
    fun then(t: Theme, dark: Boolean? = null): Map<String, Any?> = earlier() + possible(t.half(isDark(t, dark))).filterKeys { it in ThemeFile.keys }

    /** Puts a theme on. What an earlier one changed is put back first, so that looks do not pile up, except where the user has since chosen something else. */
    fun apply(t: Theme, note: JSONObject.() -> Unit = {}) {
        undo()
        val dark = isDark(t); val now = t.half(dark); val known = possible(now).filterKeys { it in ThemeFile.keys }
        val was = app.prefs.snapshot(); halves.split(t, dark, was, ::lacks)
        before.writeText(JSONObject().apply { put("name", t.name); note(); known.forEach { (k, v) -> put(k, JSONArray(listOf(json(was[k]), json(v)))) } }.toString())
        if (P.iconPack.key in now.settings && P.iconPack.key !in known) await(now.settings[P.iconPack.key] as String)
        app.prefs.restore(known)
        app.changed()
    }

    // ---- Day and night -----------------------------------------------------------------------------------------------

    private val halves = Halves(app)
    /** To be called whenever dark mode may have begun or ended. */
    fun turn() {
        if (!halves.exist || trial.exists()) return
        val dark = Look.isNight(app.prefs); val n = note; val next = try { halves.turn(dark, n, ::lacks) ?: return } catch (_: IOException) { return } catch (_: JSONException) { return halves.forget() }
        n?.let { before.writeText(it.toString()) }
        app.prefs.restore(next)
        halves.pack(dark)?.let { awaited.delete(); if (lacks(it)) await(it) }
        app.changed()
        // The user may have chosen another wallpaper since. Then it stays.
        if (halves.hung) kotlin.concurrent.thread(name = "wallpaper") { val (painted, picture) = halves.paper(dark); if ((painted != null || picture != null) && put(Theme("", "", emptyMap(), picture, painted = painted), Film.on(app))) halves.hangs() }
    }
    /** What there is to know about the theme in use, for a backup, and the same put back. Without anything, no theme is in use. */
    fun state(): Map<String, ByteArray> = (if (canUndo) mapOf(before.name to before.readBytes()) else emptyMap()) + halves.keep()
    fun restore(state: Map<String, ByteArray>) { awaited.delete(); before.delete(); state[before.name]?.let(before::writeBytes); halves.put(state); turn() }

    // ---- Icon packs -----------------------------------------------------------------------------------------------

    private fun await(pkg: String) = awaited.writeText(listOf(pkg, app.prefs[P.iconPack]).joinToString("\n"))
    private fun lacks(pkg: Any?) = pkg is String && pkg.isNotEmpty() && pkg !in IconPack.installed(app)
    /** The icon pack that [t] is made for, if it is not on this phone. */
    fun missing(t: Theme): Pack? = (t.settings[P.iconPack.key] as? String)?.takeIf(::lacks)?.let { t.pack ?: Pack(it, it) } ?: t.dark?.let(::missing)
    /** Icons stay as they are while there is no such pack. */
    private fun possible(t: Theme) = if ((t.settings[P.iconPack.key] as? String)?.let(::lacks) == true) t.settings - P.iconPack.key else t.settings

    /** The pack that the theme in use waits for, and which one there was. */
    private val awaited = File(app.filesDir, "awaited-pack")
    /** To be called when something was installed: that may be the icon pack of the theme in use. */
    fun arrived() {
        if (!awaited.exists()) return
        val (pkg, was) = awaited.readText().split('\n').let { it[0] to it.getOrElse(1) { "" } }
        if (app.prefs[P.iconPack] != was) { awaited.delete(); return } // the user has chosen another since
        if (lacks(pkg)) return
        awaited.delete(); val old = app.prefs.snapshot()[P.iconPack.key]
        try { if (canUndo) before.writeText(JSONObject(before.readText()).put(P.iconPack.key, JSONArray(listOf(json(old), pkg))).toString()) } catch (_: JSONException) { }
        app.prefs[P.iconPack] = pkg; app.changed()
    }

    /** The user's own choice for [p], whatever theme is on. Null if they have made none. */
    private fun <T : Any> own(p: Pref<T>): Any? = earlier().let { if (p.key in it) it[p.key] else app.prefs[p] }?.takeIf { it != p.default }

    /** What [t] would take from the user: their shapes and their icon pack. */
    fun takes(t: Theme): List<Pref<String>> = listOf(P.iconShape, P.folderIconShape, P.iconPack).filter { p -> val o = own(p); o != null && listOfNotNull(t, t.dark).any { p.key in it.settings && it.settings[p.key] != o } }

    /** Whether [t] has the widgets of other apps go with it, which is so unless it says otherwise. */
    fun dresses(t: Theme) = listOfNotNull(t, t.dark).any { (it.settings[P.widgetStyle.key] ?: "THEME") != "OWN" }

    /** [t], but with the user's own choice for these, and without the parts that it is to [leave] alone. */
    fun with(t: Theme, mine: List<Pref<String>>, leave: Set<String> = emptySet()): Theme {
        val m = (mine - P.widgetStyle).mapNotNull { p -> own(p)?.let { p.key to it } }
        // What the theme in use has there stays as well, and not only what was there before it.
        fun stays(k: String) = (if (ThemeWords.byKey[k]?.group?.startsWith("icon") == true) Choice.ICONS else Choice.COLORS) in leave
        val now: Map<String, Any> = if (leave.isEmpty()) emptyMap() else app.prefs.snapshot().let { all -> earlier().keys.filter(::stays).mapNotNull { k -> all[k]?.let { k to it } }.toMap() }
        fun mix(s: Map<String, Any>) = (if (P.widgetStyle in mine) s - listOf(P.widgetStyle.key, P.widgetRadius.key) else mapOf(P.widgetStyle.key to "THEME") + s).plus(m).filterKeys { !stays(it) } + now
        return t.copy(settings = mix(t.settings), dark = t.dark?.run { copy(settings = mix(settings)) })
    }

    private val note: JSONObject? get() = try { if (canUndo) JSONObject(before.readText()) else null } catch (_: JSONException) { null }

    /** The name of the theme put on last, if any. */
    val worn: String? get() = note?.optString("name")

    /** Which of the looks of [set] is in use, or null if none is. */
    fun wears(set: ThemeSet): Int? {
        val o = note ?: return null
        if (o.has("id")) return if (o.optString("id") == set.id) maxOf(0, set.looks.indexOfFirst { it.variant == o.optString("variant") }) else null
        // One from before themes had an id is known by what it has set.
        val now = P.all.mapNotNull { p -> o.optJSONArray(p.key)?.takeIf { it.length() > 1 }?.let { p.key to value(it.get(1)) } }.toMap()
        return set.looks.indexOfFirst { l -> now.isNotEmpty() && l.settings.all { (k, v) -> now[k] == v } && now.keys.all { it in l.settings } }.takeIf { it >= 0 }
    }

    /** The one in use, but with another of its looks, and otherwise with what the user has ticked for it. */
    fun again(set: ThemeSet, look: Int): Choice {
        val o = note; val keys = o?.optJSONArray("mine")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty(); val t = set.looks[look]; val now = wears(set)?.let { set.looks[it] }
        // The user may have another wallpaper by now, so only one that is new counts.
        fun differ(a: Theme?, b: Theme?) = a?.painted != b?.painted || !(a?.wallpaper contentEquals b?.wallpaper)
        val other = now == null || differ(now, t) || differ(now.dark ?: now, t.dark ?: t) || halves.hung
        return Choice(set, look, keep = false, mine = (takes(t) + P.widgetStyle).filter { it.key in keys }, wallpaper = o?.optBoolean("hung") == true && other && t.hasWallpaper, moves = o?.optBoolean("moves") == true && Film.on(app), leave = o?.optJSONArray("leave")?.let { a -> (0 until a.length()).mapTo(HashSet()) { a.getString(it) } }.orEmpty())
    }

    /** What the settings that a theme has changed go back to. */
    private fun earlier(): Map<String, Any?> = note?.let { o ->
        val back = HashMap<String, Any?>()
        for (p in P.all) { val a = o.optJSONArray(p.key)?.takeIf { it.length() > 1 } ?: continue; if (app.prefs[p] == value(a.get(1))) back[p.key] = value(a.get(0)) }
        back
    } ?: emptyMap() // nothing to go back to, or it cannot be read

    fun undo() {
        awaited.delete(); if (!canUndo) return halves.forget()
        val back = earlier(); halves.forget(); app.prefs.restore(back); before.delete(); app.changed()
    }

    companion object {
        /** What is being tried on, for the page it came from to go on with. */
        var trying: Choice? = null

        /** Milliseconds until a live wallpaper that the user has turned on has to be there. */
        private const val PATIENCE = 3000L

        /** When it is dark, which is the same for both halves of a theme. */
        val MODE = setOf(P.nightMode.key, P.nightStart.key, P.nightEnd.key)
        internal fun json(v: Any?): Any = when (v) { null -> JSONObject.NULL; is Set<*> -> JSONArray(v); else -> v }
        internal fun value(v: Any): Any? = when (v) { JSONObject.NULL -> null; is JSONArray -> (0 until v.length()).map { v.getString(it) }.toSet(); else -> v }
    }
}
