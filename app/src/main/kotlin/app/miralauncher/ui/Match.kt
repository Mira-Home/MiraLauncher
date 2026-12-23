package app.miralauncher.ui

import app.miralauncher.apps.AppEntry
import java.text.Normalizer

/** Search matching: names, initials, and letters in order. Best match first. */
object Match {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")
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
            words.size > 1 && words.joinToString("") { it.take(1) }.startsWith(q) -> 70
            q in n -> 60
            joined(n, q) != null -> 75 // "wifi" is Wi-Fi, and "you tube" is YouTube
            q.length > 2 && inOrder(n, q) -> 20
            else -> 0
        }
    }

    /** Where [q] begins at a word of [n] when nothing but letters and digits counts in either. */
    private fun joined(n: String, q: String): IntRange? {
        val want = q.filter(Char::isLetterOrDigit); if (want.length < 3) return null
        val at = n.indices.filter { n[it].isLetterOrDigit() }; val i = at.map { n[it] }.joinToString("").indexOf(want)
        return if (i < 0 || at[i] > 0 && n[at[i] - 1].isLetterOrDigit()) null else at[i]..at[i + want.length - 1]
    }

    private fun inOrder(n: String, q: String): Boolean {
        var i = 0
        for (c in n) if (i < q.length && c == q[i]) i++
        return i == q.length
    }

    /** Which letters of [name] made it match. */
    fun marks(name: String, query: String): List<IntRange> {
        val q = fold(query).trim(); val n = fold(name)
        if (q.isEmpty() || n.length != name.length) return emptyList()
        val starts = n.indices.filter { n[it].isLetterOrDigit() && (it == 0 || !n[it - 1].isLetterOrDigit()) }
        starts.firstOrNull { n.startsWith(q, it) }?.let { return listOf(it until it + q.length) }
        if (starts.size >= q.length && q.indices.all { n[starts[it]] == q[it] }) return q.indices.map { starts[it]..starts[it] }
        return (n.indexOf(q).takeIf { it >= 0 }?.let { it until it + q.length } ?: joined(n, q))?.let(::listOf).orEmpty()
    }

    fun bold(name: String, query: String): CharSequence = android.text.SpannableString(name).apply {
        for (r in marks(name, query)) setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), r.first, r.last + 1, 0)
    }

    fun apps(all: List<AppEntry>, q: String) = all.map { it to maxOf(score(it.label, q), score(it.original, q)) }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
}

/** Arithmetic for the search box: + - * / ^ % and brackets. Returns null unless [s] is a complete sum. */
object Calculator {
    fun eval(s: String): Double? {
        val t = s.replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.').removeSuffix("=")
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
