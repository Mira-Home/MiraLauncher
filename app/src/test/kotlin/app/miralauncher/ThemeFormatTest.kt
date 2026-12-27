package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import app.miralauncher.backup.BackupException
import app.miralauncher.backup.Choice
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.ThemeSet
import app.miralauncher.backup.ThemeWords
import app.miralauncher.backup.Themes
import app.miralauncher.model.P
import app.miralauncher.settings.ThemePicture
import app.miralauncher.ui.Look
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Theme files are written by hand, by Mira itself, and by versions of it that are older or newer than this one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeFormatTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())
    private val p get() = app.prefs
    private val themes get() = Themes(app)

    private fun png(color: Int) = ByteArrayOutputStream().also { o -> Bitmap.createBitmap(9, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }.toByteArray()
    private fun unzip(b: ByteArray) = ZipInputStream(b.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name to z.readBytes() }.toMap() }
    private fun read(json: String) = ThemeFile.read(app, json.toByteArray())
    private fun again(t: ThemeSet) = ThemeFile.read(app, ThemeFile.write(t), t.file)
    private fun refused(f: () -> Unit): String = try { f(); fail("it was taken"); "" } catch (e: BackupException) { e.message.orEmpty() }

    /** As anybody could write it. */
    private val sunny = """{
      // My own notes
      "name": "Sunny", "author": "Someone", "version": 1.2, "variant": "Noon", "about": "Bright",
      "palette": { "paper": "#FFF4D0", "ink": "#402000", },
      "look": {
        "home": { "labelColor": "${'$'}ink" },
        "drawer": { "color": "${'$'}paper 50%", "labelColor": "${'$'}ink" },
        "dock": { "radius": 12, "corners": ["top-left", "top-right"] },
        "icons": { "shape": "hexagon-tall", "shapeHexagonTall": 7, "style": "glyph" },
        "dark": { "mode": "time", "from": "21:30", "to": "06:05", "drawer": "auto", "folders": "#102030" }
      },
      "variants": [ { "name": "Evening", "palette": { "paper": "#302040" } }, { "name": "Night", "look": { "dark": { "mode": "always" }, "icons": { "shape": "circle" } } }, ]
    }"""

    @Test fun oneWrittenByHandIsRead() {
        assertTrue(ThemeFile.looksLike(sunny.toByteArray())); val t = read(sunny); val s = t.first.settings
        assertEquals("Sunny", t.name); assertEquals("Someone", t.author); assertEquals("1.2", t.version); assertEquals(listOf("Noon", "Evening", "Night"), t.looks.map { it.variantName }); for (l in t.looks) assertEquals(emptyList<String>(), l.unknown)
        assertEquals(0xFF402000.toInt(), s[P.desktopCell.labelColor.key]); assertEquals("half of it", 0x7FFFF4D0, s[P.drawerColor.key]); assertEquals(12, s[P.dockRadius.key]); assertEquals(setOf("TOP_LEFT", "TOP_RIGHT"), s[P.dockCorners.key])
        assertEquals("HEXAGON_TALL", s[P.iconShape.key]); assertEquals(7, s[P.iconDials.getValue("HEXAGON_TALL").key]); assertEquals("GLYPH", s[P.iconStyle.key])
        assertEquals("TIME", s[P.nightMode.key]); assertEquals(21 * 60 + 30, s[P.nightStart.key]); assertEquals(6 * 60 + 5, s[P.nightEnd.key]); assertEquals(0, s[P.nightOwn.getValue("DRAWER").key])
        // A variant is what the theme is, except for what it says itself, and a colour of the palette is another wherever it is used.
        val (_, evening, night) = t.looks; fun other(a: Theme, b: Theme) = (a.settings.keys + b.settings.keys).filter { a.settings[it] != b.settings[it] }.toSet()
        assertEquals(setOf(P.drawerColor.key), other(t.first, evening)); assertEquals(0x7F302040, evening.settings[P.drawerColor.key]); assertEquals(setOf(P.nightMode.key, P.iconShape.key), other(t.first, night))
    }

    @Test fun slipsAreForgivenOrExplained() {
        val line = refused { read(sunny.replace("\"dock\": {", "\"dock\" {")) }; assertEquals("the line is told", app.getString(R.string.error_theme_line, 8), line)
        assertEquals("a file that ends too early", app.getString(R.string.error_theme_line, 2), refused { read("{ \"look\": {\n \"home\": { \"labels\": true }") })
        val t = read("""{"name":"x","pallete":{},"palette":{"ink":"#12345","paper":"red"},"wallpaper":"gone.jpg","look":{"icon":{"shape":"circle"},"icons":{"shpae":"circle","shape":"cirlce","style":"shiny","glyph":"${'$'}inc","sameSize":"yes"},"dock":{"corners":["top-left","middle"]},"dark":{"from":"25:00"},"home":{"labels":true}},"variants":[{"name":"V","lok":{}}]}""")
        val said = t.first.unknown
        for (x in listOf("pallete (palette?)", "palette.ink: #12345", "palette.paper: red", "wallpaper: gone.jpg", "icon.shape (icons.shape?)", "icons.shpae (icons.shape?)", "icons.shape: cirlce (circle?)", "icons.style: shiny", "icons.glyph: \$inc", "icons.sameSize: yes", "dark.from: 25:00")) assertTrue("$x is not in $said", x in said)
        assertTrue("$said", said.any { it.startsWith("dock.corners: ") }); assertEquals("what is right counts", mapOf(P.desktopCell.label.key to true), t.first.settings); assertTrue("variants[V].lok (look?)" in t.looks[1].unknown)
        for (bad in listOf("{", "[]", "{}", "\"look\":", "")) assertFalse(bad, ThemeFile.looksLike(bad.toByteArray()))
    }

    /** People unpack a theme, change it, and pack the folder that they have changed it in. */
    @Test fun itMayBePackedWithItsFolder() {
        val json = """{"name":"Folder","wallpaper":"sea.png","look":{"dock":{"radius":3}}}""".toByteArray(); val sea = png(Color.BLUE)
        for (at in listOf("", "Folder/", "a/b/")) { val b = zip("__MACOSX/${at}theme.json" to byteArrayOf(0, 5), "${at}sea.png" to sea, "${at}theme.json" to json); assertTrue(ThemeFile.looksLike(b)); val t = ThemeFile.read(app, b); assertEquals("Folder", t.name); assertArrayEquals(at, sea, t.first.wallpaper) }
    }

    /** Something else than what is usual, for each kind of setting. */
    private fun others(w: ThemeWords.Word): List<Any> = when (val d = w.pref.default) {
        is Boolean -> listOf(!d)
        is Int -> when (w.kind) { ThemeWords.Kind.COLOR -> listOf(0x12345678, 0xFF0A0B0C.toInt()); ThemeWords.Kind.AUTO -> listOf(0x12345678, 0); else -> listOf(w.pref.range!!.first, w.pref.range!!.last) }
        is Set<*> -> if (w.kind == ThemeWords.Kind.NAMES) listOf(emptySet<String>(), setOf(P.dockColor.key, P.drawerColor.key)) else ThemeWords.choices(w)!!.map { setOf(ThemeWords.high(it)) } + listOf(emptySet<String>())
        else -> ThemeWords.choices(w)?.map(ThemeWords::high) ?: listOf("a.font.or.pack", if (w.pref === P.iconPack) "" else "sans-serif-black")
    }

    @Test fun everySettingOfALookComesBackAsItWas() {
        for (w in ThemeWords.all) for (v in others(w)) for (whole in listOf(false, true)) {
            val s = (if (whole) P.all.filter { it.key in ThemeFile.keys }.associate { it.key to it.default } else emptyMap()) + (w.pref.key to v)
            val t = again(ThemeFile.of(app, Theme("T", "", s), "t")).first; assertEquals("${w.full} = $v", emptyList<String>(), t.unknown); assertEquals("${w.full} = $v", v, t.settings[w.pref.key])
            if (whole) assertEquals("${w.full} = $v", s, t.settings)
        }
        // Everything that a setting can be is known: whatever the user can choose can be saved.
        for (w in ThemeWords.all) (w.pref.default as? String)?.takeIf { it.isNotEmpty() && ThemeWords.choices(w) != null }?.let { assertTrue(w.full, it in ThemeWords.choices(w)!!.map(ThemeWords::high)) }
        assertEquals("no name twice", ThemeWords.all.size, ThemeWords.all.distinctBy { it.full }.size); assertEquals(ThemeWords.all.size, ThemeWords.byKey.size)
    }

    /** Somebody who writes a theme finds everything in there. */
    @Test fun theFormatIsExplained() {
        val said = File("../docs/THEME_FORMAT.md").readText(); val lack = ArrayList<String>()
        for ((g, words) in ThemeWords.all.groupBy { it.group }) { val part = said.substringAfter("\n### `$g`", "").substringBefore("\n## ").substringBefore("\n### `")
            for (w in words) { val row = part.lines().firstOrNull { "`${w.name}`" in it.substringAfter('|').substringBefore('|') } ?: "".also { lack += w.full }
                val all = said.substringAfter("\n### Shapes", "").substringBefore("\n## "); for (c in ThemeWords.choices(w).orEmpty()) if (row.isNotEmpty() && "`$c`" !in row && !("shapes" in row && "`$c`" in all)) lack += "${w.full}: $c" } }
        assertEquals(emptyList<String>(), lack)
        // And the examples in there work.
        val examples = Regex("```json\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(said).map { it.groupValues[1] }.filter { "\"look\"" in it && it.trimStart().startsWith("{") }.toList(); assertTrue(examples.isNotEmpty())
        for (e in examples) for (l in read(e).looks) assertEquals(e, emptyList<String>(), l.unknown.filterNot { it.substringAfter("inDark.").startsWith("wallpaper: ") })
    }

    @Test fun aThemeSpeaksSeveralLanguages() {
        val file = """{"id":"x","name":{"en":"Sunny","de":"Sonnig","pt-BR":"Ensolarado","zh_TW":"晴"},"about":{"fr":"Pour les beaux jours","de":"Für helle Tage"},"variant":"Plain","look":{"dock":{"radius":1}},"variants":[{"name":{"en":"Yellow","de":"Gelb"},"look":{"dock":{"radius":2}}},{"id":"r","name":"Red"}]}"""
        fun seen(language: String): List<String> { org.robolectric.RuntimeEnvironment.setQualifiers("+$language"); val t = read(file); return listOf(t.name, ThemeWords.text(app, t.doc, "about")) + t.looks.map { it.variantName } }
        assertEquals(listOf("Sonnig", "Für helle Tage", "Plain", "Gelb", "Red"), seen("de-rAT")); assertEquals(listOf("Ensolarado", "Pour les beaux jours", "Plain", "Yellow", "Red"), seen("pt-rBR")); assertEquals("Sunny", seen("pt-rPT")[0]); assertEquals("晴", seen("zh-rTW")[0]); assertEquals("Sunny", seen("zh-rCN")[0])
        seen("de"); val t = read(file); assertEquals(emptyList<String>(), t.looks.flatMap { it.unknown }); assertEquals("the same on every phone", "Yellow", t.looks[1].variant)
        // What the user leaves as it is stays in all languages, and what they write is theirs.
        var x = ThemeFile.read(app, ThemeFile.write(ThemeFile.details(app, t, "Sonnig", "Ich", "2"))); assertEquals("Sunny", x.doc.getJSONObject("name").getString("en")); x = ThemeFile.call(app, x, 1, "Gold"); assertEquals("Gold", x.looks[1].variantName); assertEquals("Yellow", x.looks[1].variant)
        ThemeFile.details(app, x, "Meins", "Ich", "2").let { assertEquals("Meins", it.name); assertEquals("Meins", it.doc.get("name")) }
        // Without the first of its looks.
        ThemeFile.drop(app, t, 0).let { d -> assertEquals(listOf("Gelb", "Red"), d.looks.map { it.variantName }); seen("en"); val e = ThemeFile.read(app, ThemeFile.write(d)); assertEquals("Sunny", e.name); assertEquals(listOf("Yellow", "Red"), e.looks.map { it.variantName }) }
    }

    /** What the file of Mira 0.4 looked like. */
    private fun old(name: String, settings: JSONObject, picture: ByteArray? = null) = zip(*listOfNotNull("mira-theme.json" to JSONObject().put("version", 1).put("name", name).put("author", "Me").put("settings", settings).apply { if (picture != null) put("wallpaper", "wallpaper.jpg") }.toString().toByteArray(), picture?.let { "wallpaper.jpg" to it }).toTypedArray())

    @Test fun onesFromOlderVersionsStillWork() {
        val sea = png(Color.CYAN); val s = JSONObject().put(P.drawerColor.key, 0xFF010203.toInt()).put(P.nightColor.key, 0xFF040506.toInt()).put(P.dockCorners.key, JSONArray(listOf("TOP_LEFT"))).put(P.iconShape.key, "FLOWER").put(P.searchContacts.key, true).put("made_up", 1).put(P.iconPack.key, "pack.not.here")
        val t = ThemeFile.read(app, old("Old", s, sea)); val l = t.first
        assertEquals("Old", t.name); assertEquals("Me", t.author); assertArrayEquals(sea, l.wallpaper); assertEquals(0xFF010203.toInt(), l.settings[P.drawerColor.key]); assertEquals(setOf("TOP_LEFT"), l.settings[P.dockCorners.key]); assertEquals("FLOWER", l.settings[P.iconShape.key])
        assertEquals("a theme may only change the look", setOf(P.searchContacts.key, "made_up"), l.unknown.toSet()); assertFalse(P.searchContacts.key in l.settings); assertEquals("pure black came later", false, l.settings[P.nightBlack.key]); assertEquals("pack.not.here", l.pack!!.pkg)
        // Kept by an older Mira, and changed with this one.
        val dir = File(app.filesDir, "themes").apply { mkdirs() }; File(dir, "12.miratheme").writeBytes(old("Old", s, sea)); val kept = themes.all().getValue("12.miratheme"); themes.keep(ThemeFile.details(app, kept, "New name", "Me", "2"))
        themes.all().entries.single().let { (f, x) -> assertEquals("12.miratheme", f); assertEquals("New name", x.name); assertEquals(l.settings, x.first.settings); assertArrayEquals(sea, x.first.wallpaper); assertEquals("it is still the same theme", t.id, x.id) }
        // A theme that is on since before the update is still the one in use after it.
        File(dir, "13.miratheme").writeBytes(old("Second", JSONObject().put(P.dockRadius.key, 9))); File(app.filesDir, "before-theme.json").writeText(JSONObject().put("name", "Second").put(P.dockRadius.key, JSONArray(listOf(JSONObject.NULL, 9))).toString()); p[P.dockRadius] = 9
        assertEquals(listOf("Second"), themes.all().values.filter { themes.wears(it) != null }.map { it.name }); themes.undo(); assertEquals(0, p[P.dockRadius])
    }

    /** Mira 0.4 looks for its own file, and says that the theme is too new for it. */
    @Test fun olderVersionsHearThatTheyAreTooOld() {
        val files = unzip(ThemeFile.write(read(sunny))); assertTrue(JSONObject(String(files.getValue("mira-theme.json"))).getInt("version") > 1); assertTrue("theme.json" in files)
    }

    @Test fun onesFromNewerVersionsWorkAsFarAsPossible() {
        val o = JSONObject(sunny.replace("}, }", "} }").replace("\", }", "\" }").replace("}, ]", "} ]")).put("mood", "calm"); o.getJSONObject("look").put("sound", JSONObject().put("click", "soft")).getJSONObject("icons").put("sparkle", 5).put("shape", "octopus"); o.getJSONArray("variants").getJSONObject(0).put("season", "winter")
        val t = read(o.toString()); assertEquals("${t.first.unknown}", setOf("mood", "sound.click", "icons.sparkle", "icons.shape: octopus"), t.first.unknown.toSet()); assertEquals(12, t.first.settings[P.dockRadius.key]); assertFalse(P.iconShape.key in t.first.settings)
        // Nothing of that is lost if the user changes the theme with this one.
        var x = again(ThemeFile.details(app, t, "Mine now", "Me", "3")); x = again(ThemeFile.call(app, x, 1, "Dusk")); x = again(ThemeFile.hang(app, x, 0, png(Color.RED))); x = again(ThemeFile.add(app, x, Theme("", "", x.first.settings + (P.dockRadius.key to 40)), "Round"))
        val d = x.doc; assertEquals("calm", d.getString("mood")); assertEquals("soft", d.getJSONObject("look").getJSONObject("sound").getString("click")); assertEquals(5, d.getJSONObject("look").getJSONObject("icons").getInt("sparkle")); assertEquals("octopus", d.getJSONObject("look").getJSONObject("icons").getString("shape"))
        assertEquals("winter", d.getJSONArray("variants").getJSONObject(0).getString("season")); assertEquals("\$paper 50%", d.getJSONObject("look").getJSONObject("drawer").getString("color")); assertEquals("Bright", d.getString("about")); assertEquals(listOf("Noon", "Dusk", "Night", "Round"), x.looks.map { it.variantName })
        assertEquals("only one that is built in another way altogether is refused", app.getString(R.string.error_newer_theme), refused { read(o.put("format", ThemeFile.FORMAT + 1).toString()) })
    }

    /** A theme may be no more than a wallpaper, or say only what is different in the dark. */
    @Test fun aLookIsNotNeeded() {
        val sea = png(Color.BLUE); val t = ThemeFile.read(app, zip("theme.json" to """{"format":2,"name":"Sea","wallpaper":"sea.png"}""".toByteArray(), "sea.png" to sea))
        assertEquals("Sea", t.name); assertArrayEquals(sea, t.first.wallpaper); assertEquals(emptyList<String>(), t.first.unknown); assertEquals(emptyMap<String, Any>(), t.first.settings)
        val d = """{"name":"Dim","inDark":{"look":{"dock":{"radius":7}}}}"""; assertTrue(ThemeFile.looksLike(d.toByteArray())); read(d).first.let { assertEquals(emptyList<String>(), it.unknown); assertEquals(7, it.dark!!.settings[P.dockRadius.key]) }
    }

    @Test fun variantsComeAndGo() {
        val red = png(Color.RED); val blue = png(Color.BLUE)
        fun radius(t: ThemeSet) = t.looks.map { it.settings[P.dockRadius.key] }
        fun paper(t: ThemeSet) = t.looks.map { l -> l.wallpaper?.let { if (it.contentEquals(red)) "red" else "blue" } }
        var t = ThemeFile.of(app, ThemeFile.current(app, "Mine").copy(wallpaper = red), "my-1"); fun look(r: Int, w: ByteArray?) = ThemeFile.current(app, "x").let { it.copy(it.settings + (P.dockRadius.key to r), w) }
        t = again(ThemeFile.add(app, t, look(5, red), "Five")); t = again(ThemeFile.add(app, t, look(6, blue), "Six")); t = again(ThemeFile.add(app, t, look(7, null), "Seven"))
        assertEquals(listOf(0, 5, 6, 7), radius(t)); assertEquals(listOf("red", "red", "blue", null), paper(t)); assertEquals("each picture is in there once", 2, t.pictures.size); assertEquals(4, t.looks.map { it.variant }.distinct().size)
        assertEquals("only what is different is written", 1, t.doc.getJSONArray("variants").getJSONObject(0).getJSONObject("look").length())
        val less = again(ThemeFile.drop(app, t, 1)); assertEquals(listOf(0, 6, 7), radius(less)); assertEquals(listOf("red", "blue", null), paper(less))
        // Without the first, on which the others were built.
        val rest = again(ThemeFile.drop(app, t, 0)); assertEquals(listOf(5, 6, 7), radius(rest)); assertEquals(listOf("red", "blue", null), paper(rest)); assertEquals(listOf("Five", "Six", "Seven"), rest.looks.map { it.variantName }); for (i in 0..2) assertEquals(t.looks[i + 1].settings, rest.looks[i].settings)
        // Another wallpaper for the first is none for the others.
        val sea = again(ThemeFile.hang(app, read(sunny), 0, blue)); assertEquals(listOf("blue", null, null), paper(sea)); assertEquals(listOf(null, null, null), paper(again(ThemeFile.hang(app, sea, 0, null)))); assertEquals(listOf("blue", "red", null), paper(again(ThemeFile.hang(app, sea, 1, red))))
        val twin = ThemeFile.twin(app, t, "Copy", "my-2"); themes.keep(t); themes.keep(twin); assertEquals(listOf("Copy", "Mine"), themes.all().values.map { it.name }); assertEquals(radius(t), radius(twin))
        for (r in themes.ready()) assertEquals(r.name, r.looks.size, r.looks.map { ThemePicture.sameness(app, it) }.distinct().size); assertEquals(4, themes.ready().first { it.id == "mira.neon" }.looks.size)
    }

    @Test fun aNewerVersionReplacesTheOld() {
        for ((a, b) in listOf("2" to "1", "1.10" to "1.9", "1.0.1" to "1.0", "v3" to "v2 beta")) { assertTrue("$a after $b", ThemeFile.later(a, b)); assertFalse("$b after $a", ThemeFile.later(b, a)) }; assertFalse(ThemeFile.later("1.0", "1")); assertFalse(ThemeFile.later("99999999999999", "99999999999999"))
        for ((a, b) in listOf("1" to "2", "1.9" to "1.10", "2.0-rc1" to "2.0-rc2", "final" to "final 2")) assertEquals(b, ThemeFile.next(a))
        val first = read(sunny.replace("\"name\": \"Sunny\"", "\"id\": \"sun\", \"name\": \"Sunny\"")); themes.keep(first); val kept = themes.all().values.single()
        themes.keep(ThemeFile.add(app, kept, Theme("", "", kept.first.settings + (P.dockRadius.key to 50)), "My own")); val mine = themes.all().values.single()
        val second = read(sunny.replace("\"name\": \"Sunny\"", "\"id\": \"sun\", \"name\": \"Sunny again\"").replace("1.2", "1.3").replace("\"Night\"", "\"Deep night\"")); val new = ThemeFile.update(app, mine, second)
        assertEquals("Sunny again", new.name); assertEquals("1.3", new.version); assertEquals("what the user has added stays", listOf("Noon", "Evening", "Deep night", "My own"), new.looks.map { it.variantName }); assertEquals(50, new.looks.last().settings[P.dockRadius.key])
        assertEquals("and so it does the next time", 4, ThemeFile.update(app, new, second).looks.size); themes.keep(second); assertEquals("it takes the place of the one before", listOf("Sunny again"), themes.all().values.map { it.name })
    }

    /** The theme that is on is known by its look too, and going from one of its looks to another keeps what the user has ticked. */
    @Test fun goingFromOneVariantToAnother() {
        p[P.iconShape] = "FLOWER"; val before = p.snapshot(); themes.keep(read(sunny)); val t = themes.all().values.single()
        themes.use(Choice(t, 1, mine = listOf(P.iconShape))); assertEquals(1, themes.wears(t)); assertEquals("Sunny", themes.worn); assertEquals(0x7F302040, p[P.drawerColor]); assertEquals("FLOWER", p[P.iconShape])
        val c = themes.again(t, 2); assertEquals(listOf(P.iconShape), c.mine); assertFalse(c.wallpaper); themes.use(c); assertEquals(2, themes.wears(t)); assertEquals("ALWAYS", p[P.nightMode]); assertEquals("FLOWER", p[P.iconShape]); assertEquals("only one is kept", 1, themes.all().size)
        assertNull("another theme is not in use", themes.ready().firstNotNullOfOrNull { themes.wears(it) }); themes.undo(); assertNull(themes.wears(t)); assertEquals(before, p.snapshot() - P.packShape.key)
    }

    private val packed = """{"name":"Packed","look":{"icons":{"pack":{"package":"pack.lines","name":"Lines"},"style":"glyph"}}}"""
    private fun installPack(pkg: String) {
        val i = android.content.pm.ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = "Lines"; flags = android.content.pm.ApplicationInfo.FLAG_INSTALLED } }
        org.robolectric.Shadows.shadowOf(app.packageManager).run { installPackage(android.content.pm.PackageInfo().apply { packageName = pkg; applicationInfo = i.applicationInfo }); addOrUpdateActivity(i); addIntentFilterForActivity(android.content.ComponentName(pkg, i.name), android.content.IntentFilter("org.adw.launcher.THEMES").apply { addCategory(Intent.CATEGORY_DEFAULT) }) }
    }

    @Test fun aThemeWaitsForItsIconPack() {
        val t = read(packed); assertEquals("Lines", t.first.pack!!.name); assertEquals("pack.lines", themes.missing(t.first)!!.pkg)
        themes.use(Choice(t)); assertEquals("the rest works without", "GLYPH", p[P.iconStyle]); assertEquals("", p[P.iconPack]); themes.arrived(); assertEquals("", p[P.iconPack])
        installPack("pack.lines"); Themes(app).arrived(); assertEquals("pack.lines", p[P.iconPack]); assertNull(themes.missing(t.first)); themes.undo(); assertEquals("", p[P.iconPack])
        themes.use(Choice(t)); assertEquals("at once if it is there", "pack.lines", p[P.iconPack]); themes.undo()
        // A theme that names none leaves the user's, and one can ask for none.
        p[P.iconPack] = "pack.lines"; themes.use(Choice(read(sunny))); assertEquals("pack.lines", p[P.iconPack]); themes.undo(); val none = read(packed.replace("""{"package":"pack.lines","name":"Lines"}""", "\"none\""))
        assertNull(none.first.pack); assertEquals(listOf(P.iconPack), themes.takes(none.first)); themes.use(Choice(none)); assertEquals("", p[P.iconPack]); themes.undo(); assertEquals("pack.lines", p[P.iconPack]); themes.use(Choice(none, mine = listOf(P.iconPack))); assertEquals("pack.lines", p[P.iconPack])
    }

    @Test fun whoeverChoosesAnotherPackMeanwhileKeepsIt() {
        installPack("pack.other"); themes.use(Choice(read(packed))); p[P.iconPack] = "pack.other"; installPack("pack.lines"); themes.arrived(); assertEquals("pack.other", p[P.iconPack])
        // Nor does a theme get what it asked for once it is no longer on.
        p[P.iconPack] = ""; themes.use(Choice(read(packed.replace("lines", "dots")))); themes.undo(); installPack("pack.dots"); themes.arrived(); assertEquals("", p[P.iconPack])
    }

    /** What the user has now, with the pack that they have now, even if they have no longer got it when they come back to it. */
    @Test fun aSavedLookKnowsItsPack() {
        installPack("pack.lines"); p[P.iconPack] = "pack.lines"; val t = again(ThemeFile.of(app, ThemeFile.current(app, "Mine"), "m")); assertEquals("Lines", t.first.pack!!.name); assertEquals("pack.lines", t.first.settings[P.iconPack.key])
        assertEquals("pack.lines", t.doc.getJSONObject("look").getJSONObject("icons").getJSONObject("pack").getString("package"))
        for (bad in listOf("Lines", "../x", "a b.c", "")) assertNull(bad, ThemeWords.pack(bad)); assertEquals("pack.lines", ThemeWords.pack("pack.lines")!!.pkg)
    }

    /** No file, however odd, may take the home screen down. */
    @Test fun oddValuesDoNoHarm() {
        val r = java.util.Random(7); fun odd(): Any = listOf<Any>(-1, Int.MAX_VALUE, Long.MIN_VALUE, 3.7, "", "none", "auto", "#FFFFFF", "#00000000", true, JSONObject.NULL, JSONArray(), JSONArray(listOf("x", 5)), JSONObject(), "\$ink", "NaN", "circle", "../..", "99:99").let { it[r.nextInt(it.size)] }
        for (n in 1..40) {
            val look = JSONObject(); for (w in ThemeWords.all) if (r.nextInt(3) > 0) (look.optJSONObject(w.group) ?: JSONObject().also { look.put(w.group, it) }).put(w.name, odd())
            val t = read(JSONObject().put("name", odd()).put("version", odd()).put("wallpaper", odd()).put("palette", JSONObject().put("ink", odd())).put("look", look).put("variants", JSONArray(listOf(odd(), JSONObject().put("look", odd()).put("palette", odd()).put("id", odd())))).toString())
            for ((k, v) in t.first.settings) assertTrue("$k: $v", (P.byKey(k)!!.default is Set<*>) == (v is Set<*>)); themes.apply(t.first); Look(app, p); ThemePicture.draw(app, t.first, 90, 160); again(t); themes.undo()
        }
        for (part in listOf("look", "palette", "variants", "name")) for (v in listOf("5", "\"x\"", "null", "[1]", "{}")) read("""{"look":{"dock":{"radius":3}},"$part":$v}""").let { ThemePicture.draw(app, it.first, 90, 160) }
    }

    @Test fun itReadsWell() {
        val s = String(unzip(ThemeFile.write(themes.ready().first { it.id == "mira.neon" })).getValue("theme.json")); val order = listOf("\"help\"", "\"format\"", "\"id\"", "\"name\"", "\"author\"", "\"version\"", "\"wallpaper\"", "\"palette\"", "\"look\"", "\"variants\"").map(s::indexOf)
        assertEquals("in the order one would look for them", order.sorted(), order); assertTrue(order.all { it > 0 }); assertFalse("no address with strokes in it", "\\/" in s); assertTrue(s.lines().all { it.length < 160 })
        val dock = ThemeFile.text(ThemeFile.of(app, Theme("D", "", mapOf(P.dockCorners.key to setOf("TOP_LEFT", "TOP_RIGHT"), P.drawerColor.key to 5, P.nightColor.key to 5)), "d").doc); assertTrue(dock, "\"corners\": [\"top-left\", \"top-right\"]" in dock); assertTrue("a colour in two places has a name", "\"paper\": \"#00000005\"" in dock || "\$paper" in dock || "\"#00000005\"" in dock)
        assertEquals(JSONObject(dock).toString(), ThemeFile.of(app, Theme("D", "", mapOf(P.dockCorners.key to setOf("TOP_LEFT", "TOP_RIGHT"), P.drawerColor.key to 5, P.nightColor.key to 5)), "d").doc.toString())
    }

    /** Two of one name are two themes, unless they are the same one. */
    @Test fun aBackupBringsThemBack() {
        themes.keep(read(sunny)); themes.keep(ThemeFile.twin(app, read(sunny), "Sunny", "other")); assertEquals(2, themes.all().size); val files = themes.files().values.toList()
        val out = ByteArrayOutputStream(); MiraBackup.write(app.store.snapshot(p), out, themes = themes.files()); themes.all().keys.forEach(themes::drop); val back = MiraBackup.readAny(app, out.toByteArray().inputStream()).themes
        themes.add(back); themes.add(back); assertEquals(2, themes.all().size); assertEquals("as they were, to the last letter", files.map { it.toList() }.toSet(), themes.files().values.map { it.toList() }.toSet())
    }
}
