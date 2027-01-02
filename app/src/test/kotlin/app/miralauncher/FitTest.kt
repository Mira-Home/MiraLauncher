package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Themes
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.icons.Face
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Looks
import app.miralauncher.model.P
import app.miralauncher.backup.ThemeFile
import app.miralauncher.settings.Mine
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.Paper
import app.miralauncher.settings.IconStudio
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.DrawerEntry
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PopupMenu
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Words are longer in some languages than in others. Nothing may be cut off, broken in the middle of a word or too small to read. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi", sdk = [36])
class FitTest(private val language: String) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages() = File("src/main/res").list().orEmpty().filter { it.startsWith("values-") && File("src/main/res/$it/strings.xml").exists() }.sorted().map { arrayOf(it.removePrefix("values-")) }
        /** The pages with the longest names and those with choices side by side. */
        private val PAGES = listOf("bars", "menu", "badges", "cards", "versions", "themes", "drawer", "folders", "icons", "fill", "backup", "drawer_missing", "icons_uncovered", "themes_night", "themes_studio")
        private val ANYWHERE = setOf("ja", "zh-rCN", "zh-rTW", "ko") // may start a new line within a word
    }

    private fun check(v: View, where: String) {
        v.viewTreeObserver.dispatchOnPreDraw(); settle(); v.picture("fit-$language-$where")
        assertEquals("the language that is seen", language.substringBefore("-").let { if (it == "in") "id" else it }, v.resources.configuration.locales[0].language)
        val bad = v.all().filter { it.isShown }.filterIsInstance<TextView>().mapNotNull { t ->
            val l = t.layout ?: return@mapNotNull null; val s = t.text
            when {
                (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 } -> "cut off: $s"
                language !in ANYWHERE && (0 until l.lineCount - 1).any { val e = l.getLineEnd(it); e in 1 until s.length && s[e - 1].isLetter() && s[e].isLetter() } -> "broken: $s"
                t.textSize < 10 * t.resources.displayMetrics.scaledDensity -> "small: $s"
                else -> null
            }
        }
        assertEquals("$language, $where", emptyList<String>(), bad)
    }

    @Test fun settingsFit() {
        TestPhone.speak(language); val app = TestPhone.app
        for (page in PAGES) ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s -> s.onActivity { settle(); check(it.window.decorView, page) } }
    }

    /** With everything the studio can have. */
    @Test fun theStudioFits() { TestPhone.speak(language); val app = TestPhone.app; app.prefs[P.iconStyle] = Icons.STUDIO; Looks.LEATHER.put(app.prefs); app.prefs[P.studioInk] = "COLOR"; app.prefs[P.studioLines] = true; app.prefs[P.studioEdge] = "LINE"; app.prefs[P.studioFilter] = "PASTEL"
        app.prefs[P.iconShape] = "CUSTOM"; TestPhone.install("t.a" to "Mail", "t.b" to "Maps")
        for (i in 0..6) ActivityScenario.launch<IconStudio>(IconStudio.intent(app, i)).use { s -> s.onActivity { settle(); check(it.window.decorView, "bench-$i") } }
        Looks.SMOKY.put(app.prefs); ActivityScenario.launch<IconStudio>(IconStudio.intent(app, 2)).use { s -> s.onActivity { settle(); check(it.window.decorView, "bench-glass") } } }

    @Test fun choosingAColorFits() = color("usual")
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun choosingAColorFitsOnANarrowScreen() = color("narrow")
    @Test @Config(fontScale = 1.5f) fun choosingAColorFitsInLargeText() = color("large")
    private fun color(where: String) { TestPhone.speak(language); ActivityScenario.launch<SettingsScreen>(Intent(TestPhone.app, SettingsScreen::class.java)).use { s -> s.onActivity { a -> settle()
        app.miralauncher.settings.Pickers.color(a, a.getString(R.string.background_color), 0, 0xFF336699.toInt()) {}; settle(); val d = org.robolectric.shadows.ShadowDialog.getLatestDialog(); check(d.window!!.decorView, "color $where")
        d.findViewById<View>(R.id.color_presets).performClick(); settle(); check(d.window!!.decorView, "color presets $where")
    } } }

    /** Names, and two columns with names of their own next to them. */
    private fun columns(where: String) { TestPhone.speak(language); ActivityScenario.launch<SettingsScreen>(Intent(TestPhone.app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "menu")).use { s -> s.onActivity { a ->
        settle(); val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first()
        var part = 0
        do { check(if (part == 0) a.window.decorView else list, "menu, $where ${part++}"); val more = list.canScrollVertically(1); list.scrollBy(0, list.height / 2) } while (more)
    } } }
    @Test fun theMenuPageFits() = columns("usual")
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun theMenuPageFitsOnANarrowScreen() = columns("narrow")
    @Test @Config(fontScale = 1.5f) fun theMenuPageFitsInLargeText() = columns("large")

    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun movingIconsFit() = moving("usual")
    @Test @Config(qualifiers = "w280dp-h2400dp-xhdpi") fun movingIconsFitOnANarrowScreen() = moving("narrow")
    @Test @Config(qualifiers = "w360dp-h2400dp-xhdpi", fontScale = 1.5f) fun movingIconsFitInLargeText() = moving("large")
    private fun moving(where: String) { TestPhone.speak(language); val c = TestPhone.app
        fun open(now: Face?, f: (app.miralauncher.settings.PickerActivity) -> Unit) = org.robolectric.Robolectric.buildActivity(app.miralauncher.settings.PickerActivity::class.java, app.miralauncher.settings.PickerActivity.icon(c, null, now?.moving(c)?.bytes())).setup().let { a -> try { settle(); f(a.get()) } finally { a.close() } }
        fun app.miralauncher.settings.PickerActivity.tap(t: Int) { window.decorView.all().filterIsInstance<android.widget.ListView>().first().let { l -> val i = (0 until l.count).first { l.getItemAtPosition(it) == getString(t) }; l.performItemClick(null, i, i.toLong()) }; settle() }
        open(null) { a -> a.tap(R.string.moving_icons); check(a.window.decorView, "moving, $where") }
        for (k in FaceKind.entries) open(Face.ready(k)[if (k == FaceKind.WEATHER) 0 else 2]) { a -> a.tap(R.string.face_edit); check(a.window.decorView, "moving $k, $where") }
    }

    @Test fun croppingFits() = crop("usual")
    @Test @Config(qualifiers = "w280dp-h600dp-xhdpi") fun croppingFitsOnANarrowScreen() = crop("narrow")
    @Test @Config(qualifiers = "w360dp-h720dp-xhdpi", fontScale = 1.5f) fun croppingFitsInLargeText() = crop("large")
    @Test @Config(qualifiers = "w720dp-h360dp-land-xhdpi") fun croppingFitsInLandscape() = crop("land")
    private fun crop(where: String) { TestPhone.speak(language); val c = TestPhone.app; val p = android.graphics.Bitmap.createBitmap(300, 200, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(-0x8f5f30) }
        fun <A : androidx.activity.ComponentActivity> at(page: Class<A>, icon: Boolean) = org.robolectric.Robolectric.buildActivity(page, if (icon) app.miralauncher.settings.PickerActivity.icon(c) else android.content.Intent(c, app.miralauncher.settings.FitActivity::class.java)).let { a -> try {
            androidx.lifecycle.ViewModelProvider(a.get())[app.miralauncher.settings.Fitting::class.java].fit = app.miralauncher.icons.Fit(p, if (icon) 1f else 2f)
            a.setup(); settle(); check(a.get().window.decorView, "crop ${if (icon) "icon" else "photo"}, $where") } finally { a.close() } }
        at(app.miralauncher.settings.PickerActivity::class.java, true); at(app.miralauncher.settings.FitActivity::class.java, false)
    }

    @Test fun choosingThemesAndWallpapersFits() = pick("usual")
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun choosingThemesAndWallpapersFitsOnANarrowScreen() = pick("narrow")
    @Test @Config(fontScale = 1.5f) fun choosingThemesAndWallpapersFitsInLargeText() = pick("large")
    @Test @Config(qualifiers = "w720dp-h360dp-land-xhdpi") fun choosingThemesAndWallpapersFitsInLandscape() = pick("land")
    private fun pick(where: String) { TestPhone.speak(language); val app = TestPhone.app; Themes(app).keep(ThemeFile.current(app, "A")); Mine.add(app, android.graphics.Bitmap.createBitmap(90, 180, android.graphics.Bitmap.Config.ARGB_8888), android.graphics.RectF(0f, 0f, 90f, 180f))
        for (walls in listOf(false, true)) ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls)).use { s -> PickTest.Page(s).run { settle()
            for (i in 0 until if (walls) 3 else 2) { check(a.window.decorView, "pick ${if (walls) "wallpaper" else "theme"} $i, $where"); val body = v<android.widget.ScrollView>(R.id.pick_body); assertEquals("$language, $where: buttons and all are there", false, where == "usual" && body.canScrollVertically(1))
                table.onKeyDown(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent(0, 22)); settle() }
            a.openAll(); settle(); check(a.window.decorView, "pick all ${if (walls) "wallpapers" else "themes"}, $where") } } }

    private fun home(f: (LauncherActivity) -> Unit) {
        TestPhone.speak(language); TestPhone.install("t.a" to "Aa")
        TestPhone.launcher { a ->
            val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
            app.store.save(Item(title = "Mail", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = 2f, y = 3f)); app.changed(); settle(); f(a)
        }
    }

    @Test fun theEditorFits() = home { a -> a.shown().filterIsInstance<GestureLayer>().first().onLongPress!!(); settle(); check(a.window.decorView, "editor") }

    @Test fun thePageOfAThemeFits() = themes("usual")
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun thePageOfAThemeFitsOnANarrowScreen() = themes("narrow")
    @Test @Config(fontScale = 1.5f) fun thePageOfAThemeFitsInLargeText() = themes("large")
    private fun themes(name: String) { TestPhone.speak(language); for (t in listOf("theme, light and dark", "theme with variants")) Screens.all.getValue(t).invoke { check(it, "$t, $name") } }

    /** Two buttons above the icons, while a wallpaper or a theme is looked at: next to each other, but on a narrow screen or with large letters below each other. */
    @Test fun theButtonsOfALookFit() = buttons("usual", true)
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun theButtonsOfALookFitOnANarrowScreen() = buttons("narrow")
    @Test @Config(fontScale = 1.5f) fun theButtonsOfALookFitInLargeText() = buttons("large")
    private fun buttons(name: String, roomy: Boolean = false) {
        TestPhone.speak(language); TestPhone.install("t.a" to "Aa"); val app = TestPhone.app; app.prefs[P.onboarded] = true
        for (page in listOf(LauncherActivity.PAPER, LauncherActivity.TRIAL)) try {
            Paper.trying = Paper.Trial(android.graphics.Bitmap.createBitmap(90, 90, android.graphics.Bitmap.Config.ARGB_8888), true); Themes.trying = Choice(Themes(app).ready()[0])
            ActivityScenario.launch<LauncherActivity>(Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, page)).use { s -> s.onActivity { a ->
                settle(); val v = a.window.decorView; check(v, "$page-$name"); val both = listOf(R.id.way_back, R.id.way_on).map { v.findViewById<TextView>(it) }; val at = both.map { b -> IntArray(2).also(b::getLocationInWindow) }
                val beside = at[0][1] == at[1][1]; if (roomy) assertEquals("$language: next to each other", true, beside)
                assertEquals("$language: of one size", 1, both.map { if (beside) it.height else it.width }.distinct().size)
                for (b in both) { val seen = android.graphics.Rect().also(b::getGlobalVisibleRect); assertEquals("$language: ${b.text}", b.width to b.height, seen.width() to seen.height()); assertEquals("$language: ${b.text}", true, b.lineCount <= 2 && b.layout.height <= b.height - b.paddingTop - b.paddingBottom) }
            } }
        } finally { Paper.trying = null; Themes.trying = null }
    }

    @Test fun theMenuFitsAndPointsAtItsIcon() = menu("usual")
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun theMenuFitsOnANarrowScreen() = menu("narrow")
    @Test @Config(fontScale = 1.5f) fun theMenuFitsInLargeText() = menu("large")
    private fun menu(where: String) = home { a ->
        val icon = a.shown().filterIsInstance<IconView>().first { it.label == "Mail" }; icon.performLongClick(); settle(); check(a.window.decorView, "press-$where")
        fun middle(v: View) = IntArray(2).also(v::getLocationInWindow)[0] + v.width / 2f
        assertEquals("whichever way the language runs", middle(icon), middle(a.shown().filterIsInstance<PopupMenu>().first()), 2f)
    }

    @Test fun theMenuOfTheDrawerFits() = drawerMenu("usual")
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun theMenuOfTheDrawerFitsOnANarrowScreen() = drawerMenu("narrow")
    @Test @Config(fontScale = 1.5f) fun theMenuOfTheDrawerFitsInLargeText() = drawerMenu("large")
    private fun drawerMenu(where: String) = home { a ->
        val p = TestPhone.app.prefs; p[P.drawerEntries] = DrawerEntry.write(DrawerEntry.entries.map { it to true }); a.openDrawer(); settle()
        a.shown().first { it.contentDescription == a.getString(R.string.more) }.performClick(); settle(); check(a.shown().filterIsInstance<PopupMenu>().single(), "drawer-menu-$where")
    }
}
