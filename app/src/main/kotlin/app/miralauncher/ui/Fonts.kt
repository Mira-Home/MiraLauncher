package app.miralauncher.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import app.miralauncher.backup.NovaReader.readLimited
import app.miralauncher.model.P
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Fonts for the names of apps and folders: those that Android calls by name, others that came with the phone ([PHONE]), and files that the user has added. Mira keeps a copy of such a file, and
 * settings and themes know it by [OWN] and its name. They are in Mira's backups, but never in a theme, as many fonts may not be passed on.
 */
object Fonts {
    const val OWN = "own:"
    const val PHONE = "phone:"
    private val known = ConcurrentHashMap<String, Typeface>()
    private fun folder(c: Context) = File(c.filesDir, "fonts")

    /** One that is not on this phone looks like the phone's own. */
    fun of(c: Context, name: String): Typeface = if (isFile(name)) known[name] ?: (if (name.startsWith(OWN)) File(folder(c), clean(name.removePrefix(OWN))).takeIf { it.isFile }?.let { open(it) }
        else PhoneFont.find(name.removePrefix(PHONE))?.let { open(it.file, it.index) })?.also { known[name] = it } ?: Typeface.DEFAULT else Typeface.create(name, Typeface.NORMAL)
    fun isFile(name: String) = name.startsWith(OWN) || name.startsWith(PHONE)
    /** What to call one that is not here. */
    fun title(name: String) = name.removePrefix(OWN).removePrefix(PHONE).replace(KIND, "")

    /** The names of the user's own. */
    fun all(c: Context): List<String> = folder(c).list().orEmpty().filterNot { it.endsWith(NEW) }.sortedWith(String.CASE_INSENSITIVE_ORDER)
    fun files(c: Context): Map<String, ByteArray> = all(c).associateWith { File(folder(c), it).readBytes() }

    /** Takes over the file at [uri] and says what it is called from now on. Null if it is no font. Not for the main thread. */
    fun add(c: Context, uri: Uri): String? {
        val title = try { c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: RuntimeException) { null }
        val body = try { c.contentResolver.openInputStream(uri)?.use { it.readLimited(c) } } catch (e: RuntimeException) { throw IOException(e) } ?: throw IOException()
        return put(c, clean((title ?: uri.lastPathSegment.orEmpty()).substringAfterLast('/').replace(KIND, "")), body)
    }

    /** The same file is not kept twice, and another one of the same name gets a number. Null if it is no font. */
    fun put(c: Context, title: String, body: ByteArray): String? {
        if (START.none { s -> body.size > 4 && s.indices.all { body[it] == s[it] } }) return null
        val dir = folder(c).apply { mkdirs() }; val name = clean(title)
        val to = generateSequence(1) { it + 1 }.map { n -> File(dir, if (n == 1) name else "$name $n") }.first { !it.exists() || it.length() == body.size.toLong() && it.readBytes().contentEquals(body) }
        if (to.exists()) return to.name
        val new = File(dir, to.name + NEW); new.writeBytes(body)
        if (open(new) == null) { new.delete(); return null }
        if (!new.renameTo(to)) { new.delete(); throw IOException(to.name) }
        return to.name
    }

    /** Names that were written in it go back to the usual font. */
    fun remove(c: Context, name: String) {
        File(folder(c), clean(name)).delete(); known.remove(OWN + name); val p = app.miralauncher.App.of(c).prefs
        for (x in listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell)) if (p[x.labelFont] == OWN + name) p[x.labelFont] = x.labelFont.default
    }

    private fun open(f: File, index: Int = 0): Typeface? = try { Typeface.Builder(f).setTtcIndex(index).build() } catch (_: RuntimeException) { null }
    /** It names a file, also when it comes from someone else's theme or backup. */
    private fun clean(s: String) = s.map { if (it in "/\\:" || it.isISOControl()) ' ' else it }.joinToString("").trim().trimStart('.').removeSuffix(NEW).take(60).trim().ifEmpty { "Font" }

    private const val NEW = ".new"
    private val KIND = Regex("\\.(ttf|otf|ttc|otc)(#\\d+)?$", RegexOption.IGNORE_CASE)
    /** How a font begins. Android takes some other files without a word. */
    private val START = listOf(byteArrayOf(0, 1, 0, 0), "OTTO".toByteArray(), "true".toByteArray(), "ttcf".toByteArray())

    /** Writes in [font]. Android's own only knows names before Android 9. */
    class Span(find: () -> Typeface) : MetricAffectingSpan() {
        /** Opened once it is drawn, as a list can have a hundred. */
        val font by lazy(LazyThreadSafetyMode.NONE, find)
        override fun updateDrawState(p: TextPaint) { p.typeface = font }
        override fun updateMeasureState(p: TextPaint) { p.typeface = font }
    }
}
