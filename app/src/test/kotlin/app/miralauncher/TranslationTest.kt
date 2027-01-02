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

    private val languages = res.listFiles { f -> f.name.startsWith("values-") && "-en-" !in f.name && File(f, "strings.xml").exists() }.orEmpty().sortedBy { it.name }.associate { it.name.drop(7) to texts(File(it, "strings.xml")) }

    /** A form that a language needs but lacks shows English in the middle of its texts, or stops the app where "other" is missing. */
    @Test fun countedTextsHaveEveryFormTheirLanguageNeeds() {
        val needs = mapOf("" to "one other", "es it fr pt" to "one many other", "hr" to "one few other", "pl ru uk" to "one few many other", "ar" to "zero one two few many other", "ja ko zh in vi" to "other")
        for ((lang, t) in languages) {
            val wanted = needs.entries.first { (k, _) -> lang.substringBefore('-') in k.split(' ') || k.isEmpty() && needs.keys.none { lang.substringBefore('-') in it.split(' ') } }.value.split(' ').toSet()
            t.keys.filter { '/' in it }.groupBy({ it.substringBefore('/') }, { it.substringAfter('/') }).forEach { (k, forms) -> assertEquals("$lang: $k", wanted, forms.toSet()) }
        }
    }

    /** Texts that send someone to a setting or a button must call it what it is called. */
    @Test fun textsNameSettingsAsTheyAreCalled() {
        val names = mapOf("app_hidden" to "settings action_app_drawer", "welcome_text" to "settings page_backup", "no_feed" to "settings page_home", "fill_each_app" to "edit",
            "import_replaces" to "page_backup", "sideways_about" to "infinite_scroll", "cards_note" to "page_home feed", "access_refused" to "page_permissions", "why_uninstall" to "menu_uninstall",
            "why_close" to "close_app", "folder_hidden" to "settings action_app_drawer tabs_and_folders", "card_sky_needs" to "weather", "test_notification_about" to "settings_name", "test_notification_sent" to "settings_name", "drawer_follow_about" to "anim_slide anim_fade anim_zoom")
        for ((lang, t) in languages + ("en" to english)) for ((k, others) in names) for (o in others.split(' ')) { val text = t[k] ?: continue; val name = t[o] ?: continue
            assertTrue("$lang: $k should say \"$name\": $text", text.contains(name, ignoreCase = true)) }
    }

    /** British English has only the texts that differ. A new text with "color" in it, or a changed one, needs its line there too. */
    @Test fun britishEnglishHasOnlyWhatDiffers() {
        val words = listOf("color" to "colour", "gray" to "grey", "behavior" to "behaviour", "normalize" to "normalise", "recognize" to "recognise", "customize" to "customise", "counterclockwise" to "counter-clockwise", "package tracking" to "parcel tracking",
            "package number" to "parcel number", "kilometer" to "kilometre", "City or ZIP code" to "Town or postcode", "international mail" to "international post", "built-in" to "inbuilt", "license" to "licence")
        fun british(t: String) = words.fold(t) { s, (a, b) -> s.replace(Regex(a, RegexOption.IGNORE_CASE)) { if (it.value[0].isUpperCase()) b.replaceFirstChar(Char::uppercase) else b } }
        for ((k, v) in english) for ((_, b) in words) assertTrue("$k: \"$b\" is British, and belongs in values-en-rGB", !v.contains(b, true))
        val wanted = english.mapValues { british(it.value) }; val differ = wanted.filter { (k, v) -> v != english[k] }.keys.map { it.substringBefore('/') }.toSet()
        assertEquals(wanted.filterKeys { it.substringBefore('/') in differ }.toSortedMap(), texts(File(res, "values-en-rGB/strings.xml")).toSortedMap())
        assertEquals("one file is enough", listOf("values-en-rGB"), res.list().orEmpty().filter { it.startsWith("values-en") })
    }
}
