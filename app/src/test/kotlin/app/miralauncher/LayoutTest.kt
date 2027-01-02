package app.miralauncher

import android.content.Intent
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.backup.Themes
import app.miralauncher.model.P
import app.miralauncher.service.BadgeService
import app.miralauncher.settings.Bounce
import app.miralauncher.settings.Hole
import app.miralauncher.settings.Page
import app.miralauncher.settings.Ink
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.Shades
import app.miralauncher.ui.FolderLook
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the settings are, and the colours they have. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class LayoutTest {
    private val app = TestPhone.app
    private val p = app.prefs
    private fun open(page: String?, f: (SettingsScreen) -> Unit) = ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s -> s.onActivity { settle(); f(it) } }
    private fun texts(a: SettingsScreen) = a.shown().filterIsInstance<TextView>().filter { it.text.isNotBlank() && it.alpha == 1f }

    @Test fun optionsThatDoNothingAreLeftOutButCanBeFound() {
        TestPhone.install("t.a" to "Aa"); p[P.dockEnabled] = false
        open("dock") { a -> assertFalse(a.getString(R.string.icons_per_page) in texts(a).map { "${it.text}" }) }
        open(null) { a ->
            a.findViewById<android.widget.EditText>(R.id.settings_search).setText(a.getString(R.string.icons_per_page)); settle()
            assertTrue("${texts(a).map { it.text }}", texts(a).any { a.getString(R.string.needs_other, a.getString(R.string.show_dock)) in it.text })
        }
        // By where it was before.
        open(null) { a -> a.findViewById<android.widget.EditText>(R.id.settings_search).setText(a.getString(R.string.page_look)); settle(); assertTrue(a.getString(R.string.icon_shape) in texts(a).map { "${it.text}" }) }
    }

    @Test fun rowsSayWhatIsSetInside() {
        p[P.desktopRows] = 7; p[P.drawerStyle] = "LIST"
        open("home") { a -> assertTrue("${texts(a).map { it.text }}", texts(a).any { "${a.getString(R.string.rows)}: 7 · ${a.getString(R.string.columns)}: 5" in it.text }) }
    }

    @Test fun whatIsOffDoesNotLookOn() = Unit.also {
        p[P.iconParallax] = false // One of them is on from the start.
        open("icons") { a ->
            val f = a.supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().first(); fun every(g: androidx.preference.PreferenceGroup): List<androidx.preference.Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is androidx.preference.PreferenceGroup) every(it) else listOf(it) }
            fun row() = every(f.preferenceScreen).first { it.title == a.getString(R.string.movement) }.summary.toString()
            assertEquals(a.getString(R.string.off), row())
        }
        p[P.wiggle] = true; open("icons") { a -> val f = a.supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().first(); assertTrue((0 until f.preferenceScreen.preferenceCount).map(f.preferenceScreen::getPreference).filterIsInstance<androidx.preference.PreferenceGroup>().any { g -> (0 until g.preferenceCount).any { g.getPreference(it).summary == a.getString(R.string.wiggle) } }) }
    }

    @Test fun thePermissionsPageIsOnlyAboutPermissions() {
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", android.content.ComponentName(app, BadgeService::class.java).flattenToString())
        fun badges(page: String): Boolean { var there = false; open(null) { a ->
            val f = Page().apply { arguments = android.os.Bundle().apply { putString("page", page) } }; a.supportFragmentManager.beginTransaction().replace(android.R.id.content, f).commitNow(); settle()
            there = f.findPreference<androidx.preference.Preference>(P.badgeStyle.key) != null
        }; return there }
        assertFalse(badges("permissions")); assertTrue(badges("setup_permissions")); assertTrue(badges("badges"))
    }

    @Test fun oldPagesLeadToTheNewOnes() { for ((old, new) in Page.MOVED) open(old) { a -> assertEquals(old, a.getString(Page.TITLES.getValue(new)), a.title) } }

    @Test fun mirasOwnColoursUnlessSomethingElseIsSet() {
        assertNull("nothing changed", Shades.of(app))
        p[P.drawerColor] = 0xFFE0F0D0.toInt(); assertEquals(0xFFE0F0D0.toInt(), Shades.of(app)!!.page.ground)
        val rest = listOf(P.searchColor, P.folderBackground, P.popupColor); p[P.drawerColor] = 0xFF102030.toInt(); assertFalse("the drawer alone does not turn it", Shades.of(app)!!.page.dark)
        for (x in rest) p[x] = 0xFF1A2447.toInt(); assertEquals(0xFF102030.toInt(), Shades.of(app)!!.page.ground)
        p[P.settingsColors] = "MIRA"; assertNull(Shades.of(app))
        p[P.settingsColors] = "THEME"; p[P.drawerColor] = 0x10000000; p[P.drawerCell.labelColor] = Color.WHITE; assertTrue("solid, and dark as the rest", Shades.of(app)!!.page.run { dark && Color.alpha(ground) == 255 })
        for (x in rest) p[x] = x.default; assertTrue("light as the rest, with dark words", Shades.of(app)!!.page.run { !dark && Color.alpha(ground) == 255 && ColorUtils.calculateContrast(text, ground) >= 4.5 })
    }

    @Test fun whateverIsChosenCanBeRead() {
        val all = listOf(0xFFFFFFFF, 0xFF000000, 0xFF808080, 0xFF777777, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00, 0xFFE08A3C, 0xFF3C6FB0).map { it.toInt() }
        for (g in all) for (t in all) Ink(g, t, t).run {
            fun of(c: Int) = ColorUtils.calculateContrast(c, ground)
            assertTrue("%08X on %08X".format(t, g), of(text) >= 4.5 && of(dim) >= 4.4 && of(accent) >= 4.4)
        }
    }

    @Config(qualifiers = "w360dp-h1700dp-hdpi")
    /** Every page, as each of Mira's own themes makes it look. */
    @Test fun everyPageCanBeReadInEveryTheme() {
        TestPhone.install(*(1..8).map { "t.a$it" to "App $it" }.toTypedArray())
        val themes = Themes(app)
        for ((i, t) in themes.ready().withIndex()) {
            themes.apply(t.first); val s = Shades.of(app)!!
            for (page in listOf<String?>(null) + (Page.TITLES.keys - Page.PICKS).filter { i == 0 || '_' !in it }) open(page) { a ->
                a.picture("shade-$i-${page ?: "main"}"); val bar = a.window.decorView.all().filterIsInstance<androidx.appcompat.widget.Toolbar>().firstOrNull()?.all().orEmpty().toSet()
                fun inHole(v: View): Boolean = generateSequence<Any>(v) { (it as? View)?.parent }.any { it is Hole }
                for (v in texts(a)) if (!inHole(v) && v.background == null) assertTrue("$i $page ${v.text}", ColorUtils.calculateContrast(ColorUtils.compositeColors(v.currentTextColor, (if (v in bar) s.bar else s.page).ground), (if (v in bar) s.bar else s.page).ground).let { if (v.isEnabled) it >= 4.4 else true })
            }
        }
    }

    @Test fun aNewColourShowsAtOnceAndTheUserStaysWhereTheyAre() {
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "drawer")).use { s ->
            s.onActivity { settle(); assertNull(it.shades); p[P.drawerColor] = 0xFFE0F0D0.toInt(); settle() }
            s.onActivity { settle(); assertEquals(0xFFE0F0D0.toInt(), it.shades!!.page.ground); assertEquals(app.getString(R.string.action_app_drawer), it.title) }
        }
    }

    /** The list draws the lines between its rows. It does not notice by itself that the rows have been moved. */
    @Test fun theLinesFollowTheRows() { open("icons") { a ->
        var drawn = 0
        val list = object : RecyclerView(a) { override fun invalidate() { super.invalidate(); drawn++ } }
        list.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(a)
        list.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() { override fun getItemCount() = 9; override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) = Unit; override fun onCreateViewHolder(p: ViewGroup, t: Int) = object : RecyclerView.ViewHolder(View(a).apply { minimumHeight = 90 }) {} }
        Bounce.on(list); a.setContentView(list); settle()
        fun redrawn(move: () -> Unit): Int { list.viewTreeObserver.dispatchOnPreDraw(); drawn = 0; move(); list.viewTreeObserver.dispatchOnPreDraw(); return drawn }
        assertEquals("at rest", 0, redrawn { }); assertEquals("a row", 1, redrawn { list.getChildAt(1).translationY = 40f }); assertEquals("and back", 1, redrawn { list.getChildAt(1).translationY = 0f })
        if (android.os.Build.VERSION.SDK_INT < 31) return@open
        val f = list.edgeEffectFactory; val edge = f.javaClass.getDeclaredMethod("createEdgeEffect", RecyclerView::class.java, Int::class.java).apply { isAccessible = true }.invoke(f, list, RecyclerView.EdgeEffectFactory.DIRECTION_TOP) as android.widget.EdgeEffect
        assertEquals("pulled", 1, redrawn { edge.onPull(.3f, .5f) }); assertTrue(list.getChildAt(0).translationY > 0)
        assertEquals("sprung back", 1, redrawn { edge.finish() }); assertEquals(0f, list.getChildAt(0).translationY)
    } }

    @Config(qualifiers = "w720dp-h360dp-land-night-xhdpi")
    @Test fun choicesArePicturesOnTheSide() { TestPhone.install(*Array(9) { "t.a$it" to "App $it" }); p[P.folderPreview] = "NONE"; open("folders") { a ->
        a.supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().first().findPreference<androidx.preference.ListPreference>(P.folderPreview.key)!!.performClick(); settle()
        val box = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView; box.picture("tiles-side"); val on = box.findViewWithTag<View>("NONE")
        assertTrue("what is chosen can be seen", on.getGlobalVisibleRect(android.graphics.Rect())); assertTrue("more in a row", box.all().filter { it.tag in listOf("GRID", "GRID_9", "STACK", "FAN") }.map { it.top }.toSet().size == 1)
    } }

    /** A folder's background can let the wallpaper through. The apps on it do not. */
    @Test fun appsOnAFolderAreSolid() {
        val style = Look(app, p).desktop(app); val red = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val v = IconView(app, style).apply { alone = true; folder = listOf(red); folderLook = FolderLook("FIRST", "CIRCLE", 0x40FFFFFF); layout(0, 0, 200, 200) }
        val b = android.graphics.Bitmap.createBitmap(200, 200, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        assertEquals(Color.RED, b.getPixel(100, 100)); assertTrue("the background still does", Color.alpha(b.getPixel(100, 14)) in 0x30..0x50)
    }

    /** The choices of folders and shapes show what they stand for. */
    @Test fun choicesArePictures() {
        TestPhone.install(*Array(9) { "t.a$it" to "App $it" }); p[P.folderPreview] = "RADIAL_9"
        for ((page, x, to) in listOf(Triple("folders", P.folderPreview, "FAN"), Triple("folders_icon", P.folderIconShape, "FLOWER"), Triple("icons", P.iconShape, "SQUIRCLE"), Triple("drawer_missing", P.missingShape, "SAME"))) open(page) { a ->
            fun dialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            val f = a.supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().first(); val line = f.findPreference<androidx.preference.ListPreference>(x.key)!!
            line.performClick(); val d = dialog(); val box = d.window!!.decorView
            fun tiles() = line.entryValues.map { v -> box.findViewWithTag<View>(v)!! }
            repeat(50) { settle(); if (box.all().filterIsInstance<android.widget.ImageView>().filter { (it.parent.parent as View) in tiles() }.all { it.drawable != null }) return@repeat; Thread.sleep(20) }
            box.picture("tiles-$page"); assertEquals("the one chosen now", listOf(p[x]), tiles().filter { it.isSelected }.map { it.tag })
            for (v in box.all().filterIsInstance<android.widget.ImageView>().filter { (it.parent.parent as View) in tiles() }) assertNotNull("$page ${(v.parent.parent as View).tag}", v.drawable)
            fun look(v: View) = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).let { b -> v.draw(android.graphics.Canvas(b)); IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.contentHashCode() }
            // A few shapes mean the same as another, such as the phone's own.
            val different = tiles().filter { !it.isSelected }.map { look((it as ViewGroup).getChildAt(0)) }.toSet().size
            if (x == P.folderPreview) assertEquals(tiles().size - 1, different) else assertTrue("$page: $different", different >= 12)
            box.findViewWithTag<View>(to).performClick(); settle(); assertFalse(d.isShowing); assertEquals(to, p[x])
        }
    }

    @Test fun questionsHaveTheColoursToo() {
        themesApply(1)
        open("home_scroll") { a ->
            val f = a.supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().first(); f.onDisplayPreferenceDialog(f.findPreference<androidx.preference.ListPreference>(P.scrollEffect.key)!!); settle()
            val d = org.robolectric.shadows.ShadowDialog.getLatestDialog(); d.window!!.decorView.run { viewTreeObserver.dispatchOnPreDraw(); picture("shade-question") }
            val bar = a.shades!!.bar
            for (v in d.window!!.decorView.all().filterIsInstance<TextView>().filter { it.isShown && it.text.isNotBlank() }) assertTrue("${v.text}", ColorUtils.calculateContrast(v.currentTextColor or 0xFF000000.toInt(), bar.ground) >= 4.4)
        }
    }
    private fun themesApply(i: Int) = Themes(app).run { apply(ready()[i].first) }

    @Test fun iconSizeAndNamesOfEachPlaceAreOnOnePage() {
        TestPhone.install("t.a" to "Aa")
        open("icons") { a ->
            val list = a.window.decorView.all().filterIsInstance<RecyclerView>().first()
            fun chip(): View? { for (i in 0 until list.adapter!!.itemCount) { a.window.decorView.all().firstOrNull { it.isShown && it.tag == "2" }?.let { return it }; list.scrollToPosition(i); settle() }; return null }
            chip()!!.performClick(); settle()
            val f = a.supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().first()
            assertNotNull(f.findPreference(P.drawerCell.label.key)); assertNull(f.findPreference(P.desktopCell.label.key))
        }
    }
}
