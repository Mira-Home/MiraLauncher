package app.miralauncher.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Xml
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import app.miralauncher.R
import app.miralauncher.str
import org.xmlpull.v1.XmlPullParser

class BackupException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** One database row. Column names vary between Nova versions, so every lookup is optional. */
class Row(private val v: Map<String, Any?>) {
    fun str(c: String): String? = v[c.lowercase()]?.takeIf { it !is ByteArray }?.toString()?.takeIf { it.isNotEmpty() }
    fun num(c: String): Double? = str(c)?.toDoubleOrNull()
    fun int(c: String): Int? = num(c)?.toInt()
    fun long(c: String): Long? = str(c)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
    fun blob(c: String): ByteArray? = (v[c.lowercase()] as? ByteArray)?.takeIf { it.isNotEmpty() }
    fun has(c: String) = c.lowercase() in v
    fun with(vararg p: Pair<String, Any?>) = Row(v + p)
    fun bool(c: String): Boolean = str(c).let { it == "1" || it.equals("true", ignoreCase = true) }
}

/** The raw contents of a Nova export, before any interpretation. */
class NovaRaw(val tables: Map<String, List<Row>>, val prefs: Map<String, Any>) {
    fun rows(t: String) = tables[t.lowercase()].orEmpty()
}

/**
 * Reads everything Nova can export: a full `.novabackup` archive, or a bare settings XML or layout
 * database taken from one. Files are recognised by content, because older versions used other names.
 */
object NovaReader {
    private const val MAX_ENTRY = 128 * 1024 * 1024
    private val TABLES = listOf("favorites", "workspaceScreens", "drawer_groups", "appgroups", "allapps", "customIcons")

    fun read(context: Context, input: InputStream): NovaRaw {
        val bytes = input.use { it.readLimited(context) }
        return when {
            isZip(bytes) -> readZip(context, bytes)
            isSqlite(bytes) -> NovaRaw(readDb(context, bytes), emptyMap())
            looksLikeXml(bytes) -> NovaRaw(emptyMap(), readPrefs(context, bytes))
            else -> throw BackupException(context.str(R.string.error_not_nova))
        }
    }

    fun isZip(b: ByteArray) = b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()
    internal fun isSqlite(b: ByteArray) = b.size > 16 && String(b, 0, 15, Charsets.US_ASCII) == "SQLite format 3"
    private fun looksLikeXml(b: ByteArray) = String(b, 0, minOf(b.size, 200), Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("<")

    private fun readZip(context: Context, bytes: ByteArray): NovaRaw {
        var tables: Map<String, List<Row>>? = null
        var prefs: Map<String, Any>? = null
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val body = zip.readLimited(context)
                    if (tables == null && isSqlite(body)) tables = readDb(context, body)
                    else if (e.name.endsWith(".xml", true) && looksLikeXml(body)) {
                        val p = readPrefs(context, body)
                        if (p.size > (prefs?.size ?: 0)) prefs = p
                    }
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: IOException) {
            throw BackupException(context.str(R.string.error_archive_damaged), e)
        }
        if (tables == null && prefs == null) throw BackupException(context.str(R.string.error_archive_empty))
        return NovaRaw(tables.orEmpty(), prefs.orEmpty())
    }

    internal fun readDb(context: Context, bytes: ByteArray, tables: List<String> = TABLES, needs: String = "favorites"): Map<String, List<Row>> {
        val file = File.createTempFile("import", ".db", context.cacheDir)
        try {
            file.writeBytes(bytes)
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                val present = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    buildSet { while (c.moveToNext()) add(c.getString(0).lowercase()) }
                }
                if (needs !in present) throw BackupException(context.str(R.string.error_no_layout))
                return tables.filter { it.lowercase() in present }.associate { it.lowercase() to readTable(db, it) }
            }
        } catch (e: SQLiteException) {
            throw BackupException(context.str(R.string.error_db_damaged), e)
        } catch (e: IllegalStateException) { // Android closes a database as soon as it finds damage
            throw BackupException(context.str(R.string.error_db_damaged), e)
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }

    private fun readTable(db: SQLiteDatabase, table: String): List<Row> {
        val ids = db.rawQuery("SELECT rowid FROM $table", null).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        val rows = ArrayList<Row>(ids.size)
        for (id in ids) {
            // Row by row, so that one oversized icon costs that row and not the whole import.
            try {
                db.rawQuery("SELECT * FROM $table WHERE rowid=$id", null).use { c ->
                    if (c.moveToFirst()) rows += Row((0 until c.columnCount).associate { i ->
                        c.getColumnName(i).lowercase() to when (c.getType(i)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> null
                            android.database.Cursor.FIELD_TYPE_BLOB -> c.getBlob(i)
                            else -> c.getString(i)
                        }
                    })
                }
            } catch (e: SQLiteException) {
                if (!db.isOpen) throw e
            } catch (e: IllegalStateException) {
                if (!db.isOpen) throw e // otherwise the rest of the layout would go missing without a word
            }
        }
        return rows
    }

    /** Android SharedPreferences XML. */
    fun readPrefs(context: Context, bytes: ByteArray): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        try {
            val p = Xml.newPullParser()
            p.setInput(ByteArrayInputStream(bytes), null)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG) continue
                val name = p.getAttributeValue(null, "name") ?: continue
                val value = p.getAttributeValue(null, "value")
                when (p.name) {
                    "int" -> value?.toIntOrNull()?.let { out[name] = it }
                    "long" -> value?.toLongOrNull()?.let { out[name] = it }
                    "float" -> value?.toFloatOrNull()?.let { out[name] = it }
                    "boolean" -> out[name] = value == "true"
                    "string" -> out[name] = p.nextText()
                    "set" -> {
                        val set = LinkedHashSet<String>()
                        while (!(p.next() == XmlPullParser.END_TAG && p.name == "set")) {
                            if (p.eventType == XmlPullParser.END_DOCUMENT) break
                            if (p.eventType == XmlPullParser.START_TAG && p.name == "string") set += p.nextText()
                        }
                        out[name] = set
                    }
                }
            }
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            throw BackupException(context.str(R.string.error_settings_damaged), e)
        }
        return out
    }

    internal fun InputStream.readLimited(context: Context): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = read(buf)
            if (n < 0) return out.toByteArray()
            out.write(buf, 0, n)
            if (out.size() > MAX_ENTRY) throw BackupException(context.str(R.string.error_too_large))
        }
    }
}
