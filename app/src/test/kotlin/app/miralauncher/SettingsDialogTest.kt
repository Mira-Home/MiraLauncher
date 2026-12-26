package app.miralauncher

import android.content.Intent
import android.graphics.Color
import android.widget.EditText
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.P
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.settings.Shades
import app.miralauncher.ui.Look
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** What the dialogs of the settings say and do. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class SettingsDialogTest {
    private val app get() = TestPhone.app
    private val folder = P.nightOwn.getValue("FOLDER")

    private fun page(name: String, f: (SettingsActivity) -> Unit) {
        ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, name)).use { s -> s.onActivity { settle(); f(it) } }
    }
    private fun SettingsActivity.row(title: Int, of: Class<*> = androidx.preference.Preference::class.java) = (supportFragmentManager.fragments.last() as PreferenceFragmentCompat).run {
        fun all(g: androidx.preference.PreferenceGroup): List<androidx.preference.Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is androidx.preference.PreferenceGroup) all(it) else listOf(it) }
        all(preferenceScreen).first { it.title == getString(title) && of.isInstance(it) }
    }
    private fun SettingsActivity.titles() = (supportFragmentManager.fragments.last() as PreferenceFragmentCompat).preferenceScreen.run { (0 until preferenceCount).map { getPreference(it).title.toString() } }
    private fun SettingsActivity.open(title: Int): AlertDialog { row(title).performClick(); settle(); return ShadowDialog.getLatestDialog() as AlertDialog }
    private fun AlertDialog.views() = window!!.decorView.all()
    private fun AlertDialog.hex() = views().filterIsInstance<EditText>().single()
    private fun AlertDialog.press(which: Int) { getButton(which).performClick(); settle() }
    /** As a finger does. */
    private fun AlertDialog.move(name: Int, v: Int) {
        val b = views().filterIsInstance<SeekBar>().first { it.contentDescription == app.getString(name) }
        val m = android.widget.ProgressBar::class.java.getDeclaredMethod("setProgressInternal", Int::class.java, Boolean::class.java, Boolean::class.java).apply { isAccessible = true }; m.invoke(b, v, true, false); settle()
    }
    private fun argb(s: String) = Color.parseColor(s)

    @Test fun anAutomaticColorCanBeSetAndGoesBack() = page("themes_night") { a ->
        val now = Look.atNight("FOLDER") { app.prefs[it] }; assertEquals("Automatic", a.row(R.string.open_folders).summary)
        var d = a.open(R.string.open_folders); assertEquals("starts as it looks", "#%08X".format(now), d.hex().text.toString()); d.window!!.decorView.picture("color-automatic")
        d.press(AlertDialog.BUTTON_POSITIVE); assertEquals("nothing was changed", 0, app.prefs[folder]); assertEquals("Automatic", a.row(R.string.open_folders).summary)
        d = a.open(R.string.open_folders); d.hex().setText("#FF336699"); d.press(AlertDialog.BUTTON_POSITIVE)
        assertEquals(argb("#FF336699"), app.prefs[folder]); assertEquals("#FF336699", a.row(R.string.open_folders).summary)
        d = a.open(R.string.open_folders); assertEquals("#FF336699", d.hex().text.toString()); assertEquals("Automatic", d.getButton(AlertDialog.BUTTON_NEUTRAL).text); d.press(AlertDialog.BUTTON_NEUTRAL)
        assertEquals(0, app.prefs[folder]); assertEquals("Automatic", a.row(R.string.open_folders).summary)
        d = a.open(R.string.open_folders); d.hex().setText("#FF336699"); d.press(AlertDialog.BUTTON_NEGATIVE); assertEquals("cancelled", 0, app.prefs[folder])
    }

    /** What is written on a badge goes by the badge's own colour, which may be changed on the same page. */
    @Test fun whatIsOnABadgeFollowsIt() { app.prefs[P.badgeStyle] = "COUNT"; app.prefs[P.badgeOutline] = true; page("badges") { a ->
        for ((ground, ink) in listOf("#FFFFFFFF" to "#FF202124", "#FF000000" to "#FFFFFFFF")) {
            var d = a.open(R.string.badge_colour); d.hex().setText(ground); d.press(AlertDialog.BUTTON_POSITIVE); settle()
            for (x in listOf(R.string.badge_text_colour, R.string.outline_colour)) { assertEquals("Automatic", a.row(x).summary); d = a.open(x); assertEquals(ink, d.hex().text.toString()); d.press(AlertDialog.BUTTON_NEGATIVE) }
        }
        val d = a.open(R.string.badge_text_colour); d.hex().setText("#FF336699"); d.press(AlertDialog.BUTTON_POSITIVE); assertEquals(argb("#FF336699"), app.prefs[P.badgeText])
    } }

    /** The dock has no background at first. Making it red is no use while it cannot be seen. */
    @Test fun aColorThatIsChosenCanBeSeen() = page("themes_night") { a ->
        app.prefs[P.dockColor] = 0; val d = a.open(R.string.page_dock); assertEquals("#00000000", d.hex().text.toString())
        d.move(R.string.red, 200); assertEquals("#FFC80000", d.hex().text.toString())
        d.move(R.string.opacity, 0); assertEquals("it can still be made clear", "#00C80000", d.hex().text.toString()); d.move(R.string.opacity, 128); assertEquals("#80C80000", d.hex().text.toString())
        d.move(R.string.blue, 16); assertEquals("and stays half clear", "#80C80010", d.hex().text.toString())
    }

    @Test fun whereItIsNotAutomaticNothingSaysSo() = page("drawer_colours") { a ->
        val d = a.open(R.string.background_color); assertFalse(d.getButton(AlertDialog.BUTTON_NEUTRAL)?.isShown == true); d.press(AlertDialog.BUTTON_NEGATIVE)
        assertEquals("Automatic", a.row(R.string.search_field).summary); assertEquals("#%08X".format(Look.field(app.prefs[P.drawerColor])), a.open(R.string.search_field).hex().text.toString())
    }

    @Test fun theDialogForAnAddressSaysWhatItIsFor() {
        app.prefs[P.searchProvider] = "CUSTOM"
        page("search") { a ->
            a.row(R.string.custom_address, androidx.preference.EditTextPreference::class.java).performClick(); settle(); val d = (a.supportFragmentManager.fragments.last { it is androidx.fragment.app.DialogFragment } as androidx.fragment.app.DialogFragment).requireDialog()
            val t = d.window!!.decorView.all().filterIsInstance<android.widget.TextView>().filter { it.isShown }.map { it.text.toString() }; d.window!!.decorView.picture("custom-address")
            assertTrue("$t", t.containsAll(listOf("Custom address", "Use an https:// address containing %s")))
        }
    }

    /** With a quick finger, the list is another one before the question is there, or the page has been left. */
    @Test fun aQuestionWhoseSettingIsGoneIsNotAsked() {
        fun SettingsActivity.asked() = supportFragmentManager.fragments.filterIsInstance<DialogFragment>()
        fun SettingsActivity.engine() = row(R.string.search_engine, ListPreference::class.java)
        fun SettingsActivity.list() = supportFragmentManager.fragments.last { it is PreferenceFragmentCompat } as PreferenceFragmentCompat
        page("search") { a -> val old = a.engine(); a.list().preferenceScreen.removeAll(); old.performClick(); settle(); assertEquals("a row from before", emptyList<DialogFragment>(), a.asked()) }
        page("search") { a -> a.engine().performClick(); a.list().preferenceScreen.removeAll(); settle(); assertEquals("changed after the tap", 1, a.asked().size) }
        page("search") { a -> val old = a.engine(); a.supportFragmentManager.beginTransaction().replace(android.R.id.content, androidx.fragment.app.Fragment()).addToBackStack(null).commit(); old.performClick(); settle(); assertEquals("the page was left", emptyList<DialogFragment>(), a.asked()) }
    }

    /** Turned, the phone brings an open question back. Here, the setting it is about has gone meanwhile. */
    @Test fun aQuestionThatComesBackStillHasItsSetting() {
        app.prefs[P.searchProvider] = "CUSTOM"
        fun asked(a: SettingsActivity) = a.supportFragmentManager.fragments.filterIsInstance<DialogFragment>().size
        ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "search")).use { s ->
            s.onActivity { a -> settle(); a.row(R.string.custom_address, androidx.preference.EditTextPreference::class.java).performClick(); settle(); assertEquals(1, asked(a)) }
            s.recreate(); s.onActivity { a -> settle(); assertEquals("it is still there", 1, asked(a)); app.prefs[P.searchProvider] = "SYSTEM" }
            s.recreate(); s.onActivity { a -> settle(); assertEquals("nothing to ask about", 0, asked(a)) }
        }
    }

    /** The name of this very build, such as 0.4.0-dev.152+13, not only the version that is being worked on. */
    @Test fun thePageAboutMiraNamesTheBuild() = page("about") { a ->
        val name = app.packageManager.getPackageInfo(app.packageName, 0).versionName!!; assertEquals("Mira Launcher $name", a.titles().single { it.startsWith("Mira Launcher ") })
        val git = java.io.File("..", ".git").exists(); if (git && System.getenv("MIRA_VERSION") == null) assertTrue(name, name.contains('+') || name.contains('-') || "v$name" in tags())
    }
    private fun tags() = ProcessBuilder("git", "tag", "--points-at", "HEAD").start().inputStream.bufferedReader().readLines()

    /** What the dialog starts with is what shows. */
    @Test fun atNightIsWhatShowsAtNight() {
        val p = app.prefs; p[P.nightMode] = "ALWAYS"; p[P.nightColor] = argb("#FF102030"); p[P.folderBackground] = argb("#80FFFFFF"); p[P.dockColor] = argb("#FF445566"); p[P.popupColor] = argb("#FFFFFFFF")
        val l = Look(app, p); val at = { k: String -> Look.atNight(k) { p[it] } }
        assertEquals(l.folder, at("FOLDER")); assertEquals(l.dock, at("DOCK")); assertEquals(l.popup, at("POPUP")); assertEquals(l.drawer, at("DRAWER")); assertEquals(l.searchBar, at("SEARCH_BAR")); assertEquals(l.folderIcon, at("FOLDER_ICON"))
        assertEquals(l.drawerCard, at("DRAWER_CARD")); p[P.nightOwn.getValue("DRAWER")] = argb("#C0335577"); assertEquals(Look(app, p).drawerCard, at("DRAWER_CARD"))
    }

    /** Every row about a surface: the page it is on, what it says and what of [Look] it is about. */
    private val rows = listOf(Triple("drawer_colours", R.string.background_color, "DRAWER"), Triple("drawer_colours", R.string.card_color, "DRAWER_CARD"), Triple("drawer_colours", R.string.search_field, "DRAWER_SEARCH"), Triple("folders_window", R.string.background_color, "FOLDER"),
        Triple("folders_icon", R.string.background_color, "FOLDER_ICON"), Triple("menu", R.string.background_color, "POPUP"), Triple("dock", R.string.background_color, "DOCK"), Triple("home_bar", R.string.colour, "SEARCH_BAR"), Triple("search", R.string.background_color, "SEARCH"))

    /** Whatever is chosen shows at once, whether it is dark mode, whether colours come from the wallpaper, and what each has at night. */
    private fun chosenShows(night: String, wallpaper: Boolean, own: Boolean, black: Boolean = false) {
        val p = app.prefs; p[P.nightBlack] = black; p[P.nightMode] = night; p[P.wallpaperColors] = wallpaper; p[P.drawerCards] = true; p[P.folderMatch] = false; if (own) P.nightOwn.values.forEach { p[it] = argb("#FF402010") }
        for ((where, title, what) in rows) {
            val name = "$night $wallpaper $own $where $what"
            fun now() = Look(app, p).of(what)
            val before = now(); val others = rows.map { it.third }.filter { it != what && !(what == "DRAWER" && it.startsWith("DRAWER_")) }.associateWith { Look(app, p).of(it) }
            val kept = P.nightOwn[what]?.let { p[it] }
            if (black && night == "ALWAYS" && what != "DOCK" && what != "FOLDER_ICON") { assertEquals("$name: black", Color.BLACK, before)
                page(where) { a -> assertEquals("$name: says why", "Automatic · Pure black", a.row(title).summary); val d = a.open(title); d.press(AlertDialog.BUTTON_NEUTRAL); if (kept != null) assertEquals("$name: its colour is kept for later", kept, p[P.nightOwn.getValue(what)]) } }
            // The settings have these colours too, and start anew with other ones. So each step has its own.
            page(where) { a -> val d = a.open(title); assertEquals("$name: starts as it looks", "#%08X".format(before), d.hex().text.toString()); d.press(AlertDialog.BUTTON_POSITIVE); assertEquals("$name: nothing was changed", before, now()) }
            page(where) { a -> val d = a.open(title); d.hex().setText("#FF61FFFF"); d.press(AlertDialog.BUTTON_POSITIVE); assertEquals(name, argb("#FF61FFFF"), now()); for ((k, v) in others) assertEquals("$name: $k stays", v, Look(app, p).of(k)) }
            page(where) { a -> assertTrue("$name: ${a.row(title).summary}", a.row(title).summary!!.startsWith("#FF61FFFF")); val d = a.open(title); assertEquals(name, "#FF61FFFF", d.hex().text.toString())
                val back = d.getButton(AlertDialog.BUTTON_NEUTRAL)?.isShown == true; d.press(if (back) AlertDialog.BUTTON_NEUTRAL else AlertDialog.BUTTON_NEGATIVE); if (back) assertNotEquals("$name: goes back", argb("#FF61FFFF"), now()) }
        }
    }
    @Test fun chosenShowsByDay() { for (w in listOf(false, true)) chosenShows("OFF", w, false) }
    @Test fun chosenShowsAtNight() { for (w in listOf(false, true)) chosenShows("ALWAYS", w, false) }
    @Test fun chosenShowsInPureBlack() { for (w in listOf(false, true)) chosenShows("ALWAYS", w, false, true) }
    @Test fun chosenShowsInPureBlackWithColorsForTheNight() { for (w in listOf(false, true)) chosenShows("ALWAYS", w, true, true) }
    @Test fun byDayNothingIsBlack() = chosenShows("OFF", false, true, true)

    /** It only covers the colours that there are, and turning it on again covers all of them. */
    @Test fun pureBlackComesAndGoes() { val p = app.prefs; p[P.nightMode] = "ALWAYS"; p[P.drawerCards] = true; p[P.nightOwn.getValue("DRAWER")] = argb("#90402010"); val names = rows.map { it.third }; fun all() = names.associateWith { Look(app, p).of(it) }
        val was = all(); fun turn() = page("themes") { a -> a.row(R.string.pure_black).performClick(); settle() }
        turn(); assertTrue(p[P.nightBlack]); for ((k, c) in all()) assertEquals(k, if (k in setOf("DOCK", "FOLDER_ICON")) was[k] else Color.BLACK, c)
        page("folders_window") { a -> val d = a.open(R.string.background_color); d.hex().setText("#FF61FFFF"); d.press(AlertDialog.BUTTON_POSITIVE) }; assertEquals(argb("#FF61FFFF"), Look(app, p).folder); assertEquals(Color.BLACK, Look(app, p).drawer)
        turn(); assertEquals(was - "FOLDER", all() - "FOLDER"); turn(); assertEquals("black again", Color.BLACK, Look(app, p).folder)
        p[P.nightTargets] = setOf("FOLDER"); assertEquals("only what dark mode is for", p[P.drawerColor], Look(app, p).drawer); assertEquals(Color.BLACK, Look(app, p).folder)
        p[P.nightTargets] = P.nightTargets.default; p[P.searchBarColor] = 0; assertEquals("a search bar without a background stays so", 0, Color.alpha(Look(app, p).searchBar))
    }
    @Test fun whoeverLooksForOledFindsIt() { app.prefs[P.nightMode] = "ALWAYS"; ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java)).use { s -> s.onActivity { a -> settle(); a.findViewById<EditText>(R.id.settings_search).setText("oled"); settle()
        assertTrue(a.window.decorView.all().filterIsInstance<android.widget.TextView>().any { it.isShown && it.text.toString() == "Pure black" }) } } }
    @Test fun chosenShowsAtNightWithColorsForIt() { for (w in listOf(false, true)) chosenShows("ALWAYS", w, true) }

    /** The whole picture on the page, not only what [Look] says. */
    @Test fun thePreviewShowsTheColor() { TestPhone.install("t.a" to "One", "t.b" to "Two", "t.c" to "Three", "t.d" to "Four"); val p = app.prefs; p[P.drawerCards] = true; p[P.nightMode] = "ALWAYS"; p[P.wallpaperColors] = true; 
        fun SettingsActivity.has(c: Int) = window.decorView.findViewById<android.view.View>(R.id.sample).let { v -> val b = androidx.core.graphics.createBitmap(v.width, v.height); v.draw(android.graphics.Canvas(b)); IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.count { it == c } > 2000 }
        page("drawer_colours") { it.picture("colours-before") }
        for ((title, c) in listOf(R.string.card_color to "#FF61FFFF", R.string.search_field to "#FFB05020", R.string.background_color to "#FF203010")) {
            page("drawer_colours") { a -> assertFalse(c, a.has(argb(c))); val d = a.open(title); d.hex().setText(c); d.press(AlertDialog.BUTTON_POSITIVE) }
            page("drawer_colours") { a -> assertTrue(c, a.has(argb(c))); a.picture("colours-$c"); assertEquals("$c: words are for the page, not for the card", Color.WHITE, Shades.of(a)!!.page.text) }
        }
    }

    /** More or less see-through is no reason to part with the wallpaper, and turning it off and on takes everything from it again. */
    @Test fun wallpaperColorsStayWithLessOpacity() { org.junit.Assume.assumeNotNull(Look.wallpaperTint(app)); val p = app.prefs; p[P.wallpaperColors] = true; page("folders_window") { a ->
        val was = Look(app, p).folder; assertEquals("Automatic · Wallpaper colors", a.row(R.string.background_color).summary); var d = a.open(R.string.background_color); d.move(R.string.opacity, 100); d.press(AlertDialog.BUTTON_POSITIVE)
        assertEquals((was and 0xFFFFFF) or (100 shl 24), Look(app, p).folder); assertEquals("Automatic · Wallpaper colors", a.row(R.string.background_color).summary)
        d = a.open(R.string.background_color); d.hex().setText("#FF61FFFF"); d.press(AlertDialog.BUTTON_POSITIVE); assertEquals("#FF61FFFF", a.row(R.string.background_color).summary); assertEquals(setOf(P.folderBackground.key), p[P.wallpaperExcept])
    }; repeat(2) { page("themes") { a -> a.row(R.string.wallpaper_colours).performClick(); settle() } }; page("themes") { assertTrue(p[P.wallpaperColors]); assertEquals(emptySet<String>(), p[P.wallpaperExcept]); assertTrue(Look(app, p).follows("FOLDER")) } }
}
