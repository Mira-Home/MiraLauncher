package app.miralauncher.ui

import app.miralauncher.apps.AppEntry
import java.text.Normalizer

/** Search matching: names, initials, beginnings of words, and names with a slip in them. Best match first. */
object Match {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")
    /** Where a new word begins without a space, as in YouTube. */
    private val HUMP = Regex("(?<=\\p{Ll})(?=\\p{Lu})")
    private const val LOOSE = 20
    /** What people type for a name that is one word. For YouTube and the like the capitals do. */
    private val SHORT = mapOf("bt" to "bluetooth", "fb" to "facebook", "ig" to "instagram", "tg" to "telegram", "dc" to "discord", "ff" to "firefox", "msg" to "messages", "pw" to "passwords")
    internal fun fold(s: String) = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

    /** Higher is better; 0 is no match. */
    fun score(name: String, query: String): Int {
        val q = fold(query).trim(); val n = fold(name)
        if (q.isEmpty()) return 0
        val words = SPLIT.split(n).filter { it.isNotEmpty() }
        return when {
            n == q -> 100
            n.startsWith(q) -> 90
            words.any { it.startsWith(q) } -> 80
            SHORT[q]?.let { it in words } == true -> 72
            words.size > 1 && words.joinToString("") { it.take(1) }.startsWith(q) -> 70
            q.length > 1 && parts(name).joinToString("") { it.take(1) }.startsWith(q) -> 70 // "yt" is YouTube
            q in n -> 60
            joined(n, q) != null -> 75 // "wifi" is Wi-Fi, and "you tube" is YouTube
            q.length > 2 && (starts(parts(name), q) || slip(words + words.joinToString(""), q)) -> LOOSE
            else -> 0
        }
    }

    /** Whether every word of [of] is in [name] as well, as those of "Weather" are in "Today Weather". */
    fun holds(name: String, of: String): Boolean {
        val want = parts(of); if (want.sumOf { it.length } < 2) return false
        // Some languages put no spaces between words.
        return if (of.any { Character.isIdeographic(it.code) }) fold(of.trim()) in fold(name) else parts(name).containsAll(want)
    }

    private fun parts(name: String) = HUMP.split(name).flatMap { SPLIT.split(fold(it)) }.filter { it.isNotEmpty() }

    /** Where [q] begins at a word of [n] when nothing but letters and digits counts in either. */
    private fun joined(n: String, q: String): IntRange? {
        val want = q.filter(Char::isLetterOrDigit); if (want.length < 3) return null
        val at = n.indices.filter { n[it].isLetterOrDigit() }; val i = at.map { n[it] }.joinToString("").indexOf(want)
        return if (i < 0 || at[i] > 0 && n[at[i] - 1].isLetterOrDigit()) null else at[i]..at[i + want.length - 1]
    }

    /** Whether [q] is made of the beginnings of words in the order they come, as "gomaps" is of Google Maps. Words may be left out. */
    private fun starts(words: List<String>, q: String, from: Int = 0): Boolean = q.isEmpty() || (from until words.size).any { i ->
        val same = words[i].commonPrefixWith(q).length
        (same downTo 1).any { starts(words, q.substring(it), i + 1) }
    }

    /** Whether a word begins with what was typed, but for a slip: a letter too many, too few, wrong, or two swapped. */
    private fun slip(words: List<String>, q: String): Boolean {
        val most = if (q.length >= 9) 2 else if (q.length >= 5) 1 else return false
        return words.any { w -> w.length >= q.length - most && w[0] == q[0] && away(w, q) <= most }
    }

    /** How many slips lie between [q] and the beginning of [w] that is closest to it. */
    private fun away(w: String, q: String): Int {
        var before = IntArray(0); var last = IntArray(w.length + 1) { it }
        for (i in 1..q.length) {
            val now = IntArray(w.length + 1); now[0] = i
            for (j in 1..w.length) {
                now[j] = minOf(last[j] + 1, now[j - 1] + 1, last[j - 1] + if (q[i - 1] == w[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && q[i - 1] == w[j - 2] && q[i - 2] == w[j - 1]) now[j] = minOf(now[j], before[j - 2] + 1)
            }
            before = last; last = now
        }
        return last.min()
    }

    /** Which letters of [name] made it match. */
    fun marks(name: String, query: String): List<IntRange> {
        val q = fold(query).trim(); val n = fold(name)
        if (q.isEmpty() || n.length != name.length) return emptyList()
        val starts = n.indices.filter { n[it].isLetterOrDigit() && (it == 0 || !n[it - 1].isLetterOrDigit()) }
        starts.firstOrNull { n.startsWith(q, it) }?.let { return listOf(it until it + q.length) }
        val humps = n.indices.filter { it in starts || it > 0 && name[it].isUpperCase() && name[it - 1].isLowerCase() }
        for (s in listOf(starts, humps)) if (q.length > 1 && s.size >= q.length && q.indices.all { n[s[it]] == q[it] }) return q.indices.map { s[it]..s[it] }
        return (n.indexOf(q).takeIf { it >= 0 }?.let { it until it + q.length } ?: joined(n, q))?.let(::listOf).orEmpty()
    }

    fun bold(name: String, query: String): CharSequence = android.text.SpannableString(name).apply {
        for (r in marks(name, query)) setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), r.first, r.last + 1, 0)
    }

    /** What only fits loosely is a guess, of use when nothing else fits. */
    fun apps(all: List<AppEntry>, q: String): List<AppEntry> {
        val fits = all.map { it to score(it.label, q).let { s -> if (it.original == it.label) s else maxOf(s, score(it.original, q)) } }.filter { it.second > 0 }.sortedByDescending { it.second }
        return fits.filter { it.second > LOOSE || fits[0].second == LOOSE }.map { it.first }
    }
}

/** Arithmetic for the search box: + - * / ^ %, brackets and "15% of 80". Returns null unless [s] is a complete sum. */
object Calculator {
    private val PART = Regex("%\\s*of\\s+", RegexOption.IGNORE_CASE)
    fun eval(s: String): Double? {
        val t = PART.replace(s, "%*").replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.').removeSuffix("=")
        if (t.length > 100 || t.none(Char::isDigit) || t.drop(1).none { it in "+-*/^%" }) return null
        return try { Parser(t).run { expr().takeIf { i == t.length && it.isFinite() } } } catch (_: NumberFormatException) { null }
    }

    fun format(d: Double): String = java.math.BigDecimal(d).round(java.math.MathContext(12)).stripTrailingZeros().toPlainString()

    private class Parser(val t: String) {
        var i = 0
        private fun eat(c: Char) = (i < t.length && t[i] == c).also { if (it) i++ }

        fun expr(): Double { var v = term(); while (true) v = if (eat('+')) v + term() else if (eat('-')) v - term() else return v }
        private fun term(): Double { var v = unary(); while (true) v = if (eat('*')) v * unary() else if (eat('/')) v / unary() else return v }
        private fun unary(): Double = if (eat('-')) -unary() else if (eat('+')) unary() else power()
        private fun power(): Double { val b = atom(); return if (eat('^')) Math.pow(b, unary()) else b }
        private fun atom(): Double {
            val v = if (eat('(')) expr().also { if (!eat(')')) throw NumberFormatException() } else {
                val s = i
                while (i < t.length && (t[i].isDigit() || t[i] == '.')) i++
                t.substring(s, i).toDouble()
            }
            return if (eat('%')) v / 100 else v
        }
    }
}
