package org.quoinlauncher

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
}
