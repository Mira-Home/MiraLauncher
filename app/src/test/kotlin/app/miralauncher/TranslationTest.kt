package app.miralauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Guards what a translation can break: a placeholder that is missing or of the wrong kind crashes the app in that language. */
class TranslationTest {
    private val res = File("src/main/res")
    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    /** Every text by name; plural forms are listed as name/quantity. */
    private fun texts(f: File): Map<String, String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement
        fun all(tag: String, e: Element = root) = e.getElementsByTagName(tag).let { n -> (0 until n.length).map { n.item(it) as Element } }
        return all("string").associate { it.getAttribute("name") to it.textContent } +
            all("plurals").flatMap { p -> all("item", p).map { "${p.getAttribute("name")}/${it.getAttribute("quantity")}" to it.textContent } }
    }
    private fun marks(s: String) = placeholder.findAll(s.replace("%%", "")).map { it.value }.toSortedSet()

    private val english = texts(File(res, "values/strings.xml"))

    @Test fun englishUsesNumberedPlaceholders() = english.forEach { (k, v) ->
        val m = marks(v)
        assertTrue("$k: number the placeholders, as in %1\$s, so that translators can reorder them", m.all { '$' in it })
        assertEquals("$k: placeholders must count up from 1", (1..m.size).toList(), m.map { it.drop(1).substringBefore('$').toInt() })
    }

    @Test fun translationsKeepTheirPlaceholders() {
        for (dir in res.listFiles { f -> f.name.startsWith("values-") }.orEmpty()) texts(File(dir, "strings.xml").takeIf { it.exists() } ?: continue).forEach { (k, v) ->
            // Languages have more plural forms than English; each is held to the general one. "One" may leave the number out.
            val source = english[k] ?: english["${k.substringBefore('/')}/other"] ?: return@forEach
            if ('/' in k) assertTrue("${dir.name}: $k has a placeholder that English does not", marks(source).containsAll(marks(v)))
            else assertEquals("${dir.name}: $k must have the same placeholders as English", marks(source), marks(v))
        }
    }

    /** American English has only the texts that differ. A new text with "colour" in it, or a changed one, needs its line there too. */
    @Test fun americanEnglishFollowsEnglish() {
        val words = listOf("colour" to "color", "grey" to "gray", "behaviour" to "behavior", "licence" to "license", "normalise" to "normalize", "recognise" to "recognize",
            "counter-clockwise" to "counterclockwise", "parcel tracking" to "package tracking", "international post" to "international mail")
        fun american(t: String) = words.fold(t) { s, (a, b) -> s.replace(Regex(a, RegexOption.IGNORE_CASE)) { if (it.value[0].isUpperCase()) b.replaceFirstChar(Char::uppercase) else b } }
        val wanted = english.mapValues { american(it.value) }; val us = texts(File(res, "values-en-rUS/strings.xml"))
        val differ = wanted.filter { (k, v) -> v != english[k] }.keys.map { it.substringBefore('/') }.toSet()
        assertEquals(wanted.filterKeys { it.substringBefore('/') in differ }.toSortedMap(), us.toSortedMap())
        // Android shows the American texts on every phone set to English, unless the British ones are marked as English too.
        assertEquals(english.filterKeys { it.substringBefore('/') in differ }.toSortedMap(), texts(File(res, "values-en-rGB/strings.xml")).toSortedMap())
    }
}
