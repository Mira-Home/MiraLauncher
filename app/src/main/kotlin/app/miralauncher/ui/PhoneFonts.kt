package app.miralauncher.ui

import android.graphics.fonts.SystemFonts
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Fonts that came with the phone, as far as it tells: Android does since version 10. A file can hold several, and [index] says which one this is. */
class PhoneFont(val file: File, val index: Int = 0) {
    /** What settings and themes call it, so that the same font is found on another phone. */
    val key get() = if (index == 0) file.name else "${file.name}#$index"

    /** What its maker calls it. Null if it has no Latin letters, as those for emoji, a clock or another script, or if it cannot be read. */
    val title: String? by lazy { try { RandomAccessFile(file, "r").use(::read) } catch (_: IOException) { null } catch (_: RuntimeException) { null } }

    private fun read(f: RandomAccessFile): String? {
        fun u16(at: Long): Int { f.seek(at); return f.readUnsignedShort() }
        fun u32(at: Long): Long { f.seek(at); return f.readInt().toLong() and 0xFFFFFFFFL }
        val start = if (u32(0) == COLLECTION) u32(12L + 4 * index) else 0L
        val tables = (0 until u16(start + 4)).associate { i -> val at = start + 12 + 16L * i; u32(at) to u32(at + 8) }
        // Which letters it has. Everything that Android takes has a table of this kind.
        val map = tables[CMAP] ?: return null
        val has = (0 until u16(map + 2)).map { map + u32(map + 4 + 8L * it + 4) }.distinct().any { t -> when (u16(t)) {
            4 -> { val n = u16(t + 6) / 2; LETTERS.all { c -> (0 until n).firstOrNull { u16(t + 14 + 2L * it) >= c.code }?.let { u16(t + 16 + 2L * n + 2L * it) <= c.code } == true } }
            12 -> { val n = u32(t + 12); LETTERS.all { c -> (0 until n).any { i -> val at = t + 16 + 12 * i; c.code in u32(at)..u32(at + 4) } } }
            else -> false
        } }
        if (!has) return null
        val names = tables[NAME] ?: return null; val words = names + u16(names + 4); val found = HashMap<Int, String>()
        for (i in 0 until u16(names + 2)) {
            val at = names + 6 + 12L * i; val id = u16(at + 6); if (u16(at) != 3 || id != FAMILY && id != WHOLE_FAMILY) continue
            // In English if it can be had, as that is how fonts are known.
            if (id in found && u16(at + 4) != ENGLISH) continue
            val b = ByteArray(u16(at + 8)); f.seek(words + u16(at + 10)); f.readFully(b); found[id] = String(b, Charsets.UTF_16BE)
        }
        return (found[WHOLE_FAMILY] ?: found[FAMILY])?.trim()?.ifEmpty { null }
    }

    companion object {
        private const val COLLECTION = 0x74746366L; private const val CMAP = 0x636D6170L; private const val NAME = 0x6E616D65L
        private const val FAMILY = 1; private const val WHOLE_FAMILY = 16; private const val ENGLISH = 0x409; private const val LETTERS = "AZaz"
        /** These are in the list as what Android calls them. */
        private val THERE = setOf("roboto", "roboto condensed", "roboto static", "noto serif", "droid sans mono", "coming soon")

        /** All there are, in their plain style. Tests put others here. */
        private val usual: () -> List<PhoneFont> = { if (Build.VERSION.SDK_INT >= 29) New.plain() else emptyList() }
        internal var source = usual
            set(x) { field = x; seen = null }
        @Volatile private var seen: Map<String, String>? = null
        /** Those to choose from, if that is known yet. */
        val known get() = seen
        private val asked = ArrayList<() -> Unit>()

        /** Finds out which there are in the background, and tells [done] on the main thread. For the main thread. */
        fun look(done: () -> Unit) {
            if (seen != null) return done(); asked += done; if (asked.size > 1) return
            Thread({ try { all() } catch (_: RuntimeException) { seen = emptyMap() }; Handler(Looper.getMainLooper()).post { val l = asked.toList(); asked.clear(); l.forEach { it() } } }, "fonts").start()
        }
        /** Nobody waits for it any more. */
        fun leave(done: () -> Unit) { asked -= done }

        /** Those to choose from, by their [key]. Read once. Not for the main thread: Android 10 and 11 read every font from end to end before they say which there are, which takes seconds. */
        @Synchronized fun all(): Map<String, String> = seen ?: source().mapNotNull { f -> f.title?.let { f.key to it } }.filter { it.second.lowercase() !in THERE && !it.second.startsWith(".") }.distinctBy { it.second }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second }).toMap().also { seen = it }
        /** Without asking those versions of Android for all of them. */
        fun find(key: String): PhoneFont? {
            if (Build.VERSION.SDK_INT !in 29..30 || source !== usual) return source().firstOrNull { it.key == key }
            val name = key.substringBeforeLast('#'); if ('/' in name) return null
            return FOLDERS.map { File(it, name) }.firstOrNull { it.isFile }?.let { PhoneFont(it, key.substringAfterLast('#', "").toIntOrNull() ?: 0) }
        }
        private val FOLDERS = listOf("/system/fonts", "/product/fonts")
    }

    @RequiresApi(29) private object New {
        /** Those with a language are there for what the others lack. */
        fun plain() = SystemFonts.getAvailableFonts().filter { it.file != null && it.localeList.isEmpty && it.style.weight == 400 && it.style.slant == 0 }.map { PhoneFont(it.file!!, it.ttcIndex) }.distinctBy { it.key }
    }
}
