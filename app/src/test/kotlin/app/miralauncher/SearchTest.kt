package app.miralauncher

import org.junit.Assert.*
import org.junit.Test
import app.miralauncher.model.Grid
import app.miralauncher.model.Item
import app.miralauncher.ui.Calculator
import app.miralauncher.ui.Match
import app.miralauncher.ui.Units

class SearchTest {
    @Test fun sums() {
        fun v(s: String) = Calculator.eval(s)?.let(Calculator::format)
        assertEquals("14", v("2+3*4")); assertEquals("20", v("(2+3)*4")); assertEquals("-4", v("-2^2")); assertEquals("0.3", v("0.1+0.2"))
        assertEquals("5", v("50*10%")); assertEquals("512", v("2^3^2")); assertEquals("2", v("4÷2=")); assertEquals("12", v("15% of 80")); assertEquals("13", v("1 + 15 % of 80"))
        for (s in listOf("7", "2+", "1/0", "maps", "(1+2", "555-", "", "15% of", "% of 80", "15 of 80")) assertNull(s, v(s))
    }

    @Test fun units() {
        assertEquals("21.1111 °C", Units.convert("70F")); assertEquals("226.796 g", Units.convert("1/2 pounds in grams")); assertEquals("12.7 cm", Units.convert("5 in"))
        assertEquals("152.4 cm", Units.convert("5 ft to cm")); assertEquals("5 in", Units.convert("12.7 cm in in")); assertEquals("-40 °F", Units.convert("-40 c")); assertEquals("0 °C", Units.convert("32 °F"))
        assertEquals("1.5 km", Units.convert("1500 metres to km")); assertEquals("62.1371 mph", Units.convert("100 km/h"))
        for (s in listOf("5", "5 apps", "5 kg in cm", "2048", "cm", "-500 c", "1/0 kg", "", "9".repeat(400) + " km")) assertNull(s, Units.convert(s))
    }

    @Test fun matching() {
        val order = listOf("Maps", "Google Maps", "Bitmaps", "My amps").map { Match.score(it, "maps") }
        assertTrue(order == order.sortedDescending() && order[2] > 0)
        assertTrue(Match.score("Google Play Store", "gps") > 0); assertTrue(Match.score("Café", "cafe") > 0); assertEquals(0, Match.score("Clock", "maps"))
    }

    @Test fun whatPeopleTypeForShort() {
        for ((n, q) in listOf("YouTube" to "yt", "YouTube Music" to "ytm", "YouTube Music" to "ym", "WhatsApp" to "wa", "Bluetooth" to "bt", "Bluetooth" to "blue tooth", "Facebook" to "fb", "Google Play Store" to "gps")) assertTrue("$q is $n", Match.score(n, q) >= 70)
        for ((n, q) in listOf("Booster" to "bt", "Yurt" to "yt")) assertEquals("$q is not $n", 0, Match.score(n, q))
        assertEquals(listOf(0..0, 3..3), Match.marks("YouTube", "yt")); assertEquals(listOf(0..0, 8..8), Match.marks("YouTube Music", "ym"))
    }

    /** Letters scattered over a name are no match: "nemo" once found a music player. */
    @Test fun looseButNotGenerous() {
        for ((n, q) in listOf("GoneMAD Music Player Unlocker" to "nemo", "Tauon Music Remote" to "nemo", "Neon" to "nemo", "Calendar" to "car", "Messages" to "maps", "Photos" to "pots")) assertEquals("$q is not $n", 0, Match.score(n, q))
        for ((n, q) in listOf("Google Maps" to "gomaps", "Play Store" to "plst", "Firefox" to "frefox", "Firefox" to "fierfox", "Spotify" to "spotfy", "WhatsApp" to "whtsapp", "Calculator" to "calculatro", "Play Store" to "playstroe")) assertTrue("$q is $n", Match.score(n, q) in 1..59)
        assertTrue("a slip while still typing", Match.score("Calculator", "caluc") > 0)
    }

    @Test fun matchedLettersAreMarked() {
        assertEquals(listOf(0..1), Match.marks("Calendar: New event", "ca")); assertEquals(listOf(7..10), Match.marks("Google Maps", "maps"))
        assertEquals(listOf(0..0, 7..7, 12..12), Match.marks("Google Play Store", "gps")); assertEquals(listOf(0..3), Match.marks("Café au lait", "cafe"))
        assertEquals(emptyList<IntRange>(), Match.marks("Clock", "maps"))
        for ((name, q) in listOf("Wi\u2011Fi" to "wifi", "Wifi" to "wi-fi", "YouTube" to "you tube", "My Wi-Fi tool" to "wifi")) assertTrue(name, Match.score(name, q) >= 60)
        assertEquals(listOf(0..4), Match.marks("Wi\u2011Fi", "wifi")); assertTrue("not from the middle of a word", Match.score("Kiwi fi", "wifi") < 60)
    }

    @Test fun freeCells() {
        val items = listOf(Item(x = 0f, y = 0f, w = 2f, h = 1f), Item(x = 2.5f, y = 0f))
        assertFalse(Grid.isFree(items, 2f, 0f, 1f, 1f, 4, 1)); assertTrue(Grid.isFree(items, 2f, 0f, .5f, 1f, 4, 1))
        assertNull(Grid.nearest(items, 1f, 1f, 3, 1)); assertEquals(0f to 1f, Grid.nearest(items, 1f, 1f, 4, 2))
    }
}
