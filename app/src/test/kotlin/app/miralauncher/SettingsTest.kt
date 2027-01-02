package app.miralauncher

import android.app.Activity
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.icons.Examples
import app.miralauncher.model.*
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class SettingsTest {
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
    private fun View.all(): List<View> = listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()
    private fun Activity.texts() = window.decorView.all().filter { it.isShown }.mapNotNull { (it as? TextView)?.text?.toString()?.takeIf(String::isNotBlank) }
    /** Pictures to look at, only when asked for: PICTURES=/some/folder ./gradlew test */
    private fun Activity.picture(name: String) = window.decorView.picture(name)
    private fun View.picture(name: String) {
        val dir = System.getenv("PICTURES") ?: return
        val v = this; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        Canvas(b).run { drawColor(0xFF3A4668.toInt()); v.draw(this) }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun settingsCanBeSearched() {
        ActivityScenario.launch(SettingsScreen::class.java).use { s ->
            s.onActivity { a ->
                settle(); a.picture("settings")
                val field = a.findViewById<android.widget.EditText>(R.id.settings_search)
                field.setText("corner radius"); settle(); a.picture("settings-search")
                val hits = a.texts()
                assertTrue("$hits", hits.count { it == a.getString(R.string.corner_radius) } >= 3 && "Dock › Corners" in hits)
                field.setText("no such thing"); settle(); assertTrue(a.getString(R.string.no_settings_found) in a.texts())
                field.setText("subgrid half"); settle(); field.setText(""); settle()
                assertTrue("the list comes back", a.getString(R.string.page_dock) in a.texts())
            }
        }
    }

    /** Upright and landscape have settings of the same name. The one that was tapped is the one that is gone to. */
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h320dp-xhdpi") fun theSettingThatWasFoundIsShown() {
        for (side in listOf(false, true)) ActivityScenario.launch(SettingsScreen::class.java).use { s -> s.onActivity { a ->
            settle(); val grid = "${a.getString(R.string.action_app_drawer)} › ${a.getString(R.string.grid)}"; val at = if (side) "$grid › ${a.getString(R.string.landscape)}" else grid
            a.findViewById<android.widget.EditText>(R.id.settings_search).setText(a.getString(R.string.columns)); settle()
            fun list() = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first { it.isShown }
            val hit = (0 until 40).firstNotNullOfOrNull { k -> list().scrollToPosition(k); settle(); a.window.decorView.all().firstOrNull { it.isShown && (it as? TextView)?.text?.toString()?.substringBefore('\n') == at && (it.parent as View).all().any { t -> (t as? TextView)?.text?.toString() == a.getString(R.string.columns) } } }
            assertNotNull("$at ${a.texts()}", hit)
            generateSequence(hit!!) { it.parent as? View }.first { it.isClickable }.performClick(); settle(); a.picture("found-columns-$side")
            val l = list().layoutManager as androidx.recyclerview.widget.LinearLayoutManager
            if (side) assertEquals("at the end", l.itemCount - 1, l.findLastVisibleItemPosition()) else assertEquals("at the top", 0, l.findFirstVisibleItemPosition())
        } }
    }

    /** What is for landscape has a heading of its own on every page, and no name says it a second time. */
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h1600dp-xhdpi") fun landscapeHasAHeading() {
        val app = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()); app.prefs[P.drawerStyle] = "HORIZONTAL"
        try {
            for ((id, after) in listOf("home_grid" to R.string.side_grid, "drawer_grid" to R.string.rows, "dock" to R.string.placement)) page(id) { a ->
                a.picture("landscape-$id"); val seen = a.texts(); val i = seen.indexOf(a.getString(R.string.landscape))
                assertTrue("$id $seen", i > 0); assertEquals("$id $seen", a.getString(after), seen[i + 1])
            }
            page("drawer") { a -> assertTrue("${a.texts()}", a.texts().any { it.startsWith(a.getString(R.string.name_and_value, a.getString(R.string.rows), "")) && a.getString(R.string.side_padding) in it }) }
        } finally { app.prefs[P.drawerStyle] = P.drawerStyle.default }
    }

    /** The sample has what the drawer has: nothing, one card, or one for each app. */
    @Test fun theSampleShowsTheCards() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc", "t.d" to "Dd")
        val app = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()); val p = app.prefs
        try {
            for ((on, each) in listOf(false to false, true to false, true to true)) { p[P.drawerCards] = on; p[P.drawerCardEach] = each; page("drawer_colours") { a ->
                a.picture("sample-cards-$on-$each"); val box = a.findViewById<View>(R.id.sample_drawer); val icons = a.shownIcons(); assertTrue(icons.isNotEmpty())
                assertEquals("$on $each", on && !each, box.background != null); assertEquals("$on $each", if (each) icons.size else 0, icons.count { it.background != null })
                assertEquals(on, a.getString(R.string.card_each) in a.texts())
            } }
        } finally { p[P.drawerCards] = false; p[P.drawerCardEach] = false }
    }

    @Test @org.robolectric.annotation.Config(qualifiers = "fr-rFR") fun settingsAreFoundWithoutAccents() {
        ActivityScenario.launch(SettingsScreen::class.java).use { s -> s.onActivity { a ->
            settle(); val name = a.getString(R.string.infinite_scroll); assertTrue(name, name.startsWith("D\u00e9filement"))
            for (q in listOf("defilement infini", "DÉFILEMENT inf")) { a.findViewById<android.widget.EditText>(R.id.settings_search).setText(q); settle(); assertTrue("$q ${a.texts()}", name in a.texts()) }
        } }
    }

    /** Android keeps whether a screen was dark while it starts anew, which must not outlast the dark mode. */
    @Test fun settingsBecomeLightAgain() {
        val mira = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()); mira.prefs[P.nightMode] = "ALWAYS"
        ActivityScenario.launch(SettingsScreen::class.java).use { s ->
            fun light(): Boolean { var yes = false; s.onActivity { a -> settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); yes = androidx.core.graphics.ColorUtils.calculateLuminance(b.getPixel(3, v.height / 2) or (0xFF shl 24)) > .4 }; return yes }
            assertEquals(false, light()); mira.prefs[P.nightMode] = "OFF"
            // Without a phone, a dark screen makes all of the app dark.
            org.robolectric.RuntimeEnvironment.setQualifiers("+notnight"); s.recreate(); assertEquals("stays dark", true, light()); mira.prefs[P.nightMode] = "ALWAYS"; s.recreate(); assertEquals(false, light())
        }
    }

    /** From Android 15 whatever is at the top of a screen is also behind the clock and the battery. */
    private fun statusIconsStandOut() {
        if (android.os.Build.VERSION.SDK_INT < 35) return
        val mira = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        for (drawer in listOf(P.drawerColor.default, 0xFFF4F1EA.toInt(), 0xFF101318.toInt())) for (c in listOf(SettingsScreen::class.java, app.miralauncher.settings.ImportActivity::class.java,
            app.miralauncher.settings.SetupActivity::class.java, app.miralauncher.settings.GroupsActivity::class.java, app.miralauncher.settings.PickerActivity::class.java)) {
            mira.prefs[P.drawerColor] = drawer
            ActivityScenario.launch<Activity>(android.content.Intent(mira, c)).use { s -> s.onActivity { a ->
                settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
                val light = androidx.core.graphics.ColorUtils.calculateLuminance(b.getPixel(v.width / 2, 3) or (0xFF shl 24)) > .4
                assertEquals("${c.simpleName} ${Integer.toHexString(drawer)} ${Integer.toHexString(b.getPixel(v.width / 2, 3))}", light, androidx.core.view.WindowInsetsControllerCompat(a.window, v).isAppearanceLightStatusBars)
            } }
        }
    }
    @Test fun statusIconsStandOutByDay() = statusIconsStandOut()
    @Test @Config(qualifiers = "w360dp-h720dp-night-xhdpi") fun statusIconsStandOutAtNight() = statusIconsStandOut()

    @Test fun iconPagesShowASample() {
        for (page in listOf("home", "home_grid", "dock", "drawer", "folders", "icons")) {
            val i = android.content.Intent(App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()), SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)
            ActivityScenario.launch<SettingsScreen>(i).use { s -> s.onActivity { a -> settle(); a.picture("page-$page"); if (page != "home_grid") assertNotNull(page, a.findViewById<View>(R.id.sample)) else {
                    val rows = App.of(a).prefs[P.desktopRows]
                    a.window.decorView.all().first { it.contentDescription == a.getString(R.string.more_of, a.getString(R.string.rows)) }.performClick(); settle()
                    assertEquals(rows + 1, App.of(a).prefs[P.desktopRows])
                }
            } }
        }
    }

    private fun Activity.press(id: Int) {
        val row = window.decorView.all().first { it.isShown && (it as? TextView)?.text?.toString() == getString(id) }
        generateSequence(row) { it.parent as? View }.first { it.isClickable }.performClick(); settle()
    }
    private fun page(name: String, f: (SettingsScreen) -> Unit) {
        val i = android.content.Intent(App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()), SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, name)
        ActivityScenario.launch<SettingsScreen>(i).use { s -> s.onActivity { settle(); f(it) } }
    }

    /** It is right below the sliders, where a tap is easily made by mistake. */
    @Test fun iconsPickedByHandAreOnlyResetAfterAQuestion() {
        TestPhone.install("t.a" to "Aa"); val s = TestPhone.app.store; s.setOverride(app.miralauncher.model.AppOverride(TestPhone.key("t.a"), null, app.miralauncher.icons.Moving.own("clock-dark").bytes()))
        page("icons") { a ->
            fun all(g: androidx.preference.PreferenceGroup): List<androidx.preference.Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is androidx.preference.PreferenceGroup) all(it) else listOf(it) }
            fun row() = all(a.supportFragmentManager.fragments.filterIsInstance<androidx.preference.PreferenceFragmentCompat>().first().preferenceScreen).first { it.title == a.getString(R.string.own_icons_reset) }
            fun ask() = row().run { performClick(); settle(); org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog }
            val d = ask(); d.window!!.decorView.picture("reset-icons"); assertTrue(s.ownIcons); d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick(); settle(); assertTrue("still there", s.ownIcons)
            ask().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle(); assertFalse(s.ownIcons)
            a.press(R.string.undo); assertTrue("back again", s.ownIcons)
        }
    }

    @Config(qualifiers = "w360dp-h1400dp-xhdpi") @Test fun whatIsUnfinishedSaysSo() {
        fun marked(a: SettingsScreen) = a.window.decorView.all().filterIsInstance<TextView>().filter { it.isShown && it.compoundDrawablesRelative[2] != null }.map { it.text.toString() }.toSet()
        for ((page, what) in listOf("icons" to R.string.icon_studio, "themes" to R.string.theme_studio)) page(page) { a -> a.window.decorView.picture("beta-$page"); assertEquals(page, setOf(a.getString(what)), marked(a)) }
        val app = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java)).use { s -> s.onActivity { a -> settle(); a.window.decorView.picture("beta-menu"); assertEquals(setOf(a.getString(R.string.menu_wallpaper)), marked(a)) } }
    }

    /** A question on the screen can still be tapped while the page below it closes. */
    @Test fun aTapWhileThePageClosesDoesNothing() {
        page("search_engines") { a ->
            val row = a.window.decorView.all().first { (it as? TextView)?.text?.toString() == app.miralauncher.model.Engines.name(a, "DUCKDUCKGO") }; generateSequence(row) { it.parent as? View }.first { it.isClickable }.performClick(); settle()
            val d = org.robolectric.shadows.ShadowDialog.getLatestDialog(); val icon = d.window!!.decorView.all().first { it.id == R.id.edit_icon }
            val f = a.supportFragmentManager.fragments.filterIsInstance<androidx.preference.PreferenceFragmentCompat>().first()
            a.supportFragmentManager.beginTransaction().remove(f).commitNow(); icon.performClick(); settle(); d.dismiss(); settle()
        }
    }

    @Test fun eachFontIsWrittenInItself() = page("home_names") { a ->
        a.press(R.string.label_font); settle()
        val d = org.robolectric.shadows.ShadowDialog.getLatestDialog(); val rows = d.window!!.decorView.all().filterIsInstance<android.widget.CheckedTextView>().toList()
        d.window!!.decorView.picture("fonts")
        // After those that Android calls by name come the others of this phone, if it tells which it has, and the last row adds a file.
        val fonts = rows.map { r -> (r.text as? android.text.Spanned)?.getSpans(0, r.text.length, android.text.style.TypefaceSpan::class.java)?.singleOrNull()?.family }.takeWhile { it != null }
        for (r in rows.drop(fonts.size).dropLast(1)) assertEquals("${r.text}", 1, (r.text as android.text.Spanned).getSpans(0, r.text.length, app.miralauncher.ui.Fonts.Span::class.java).size)
        assertEquals("sans-serif-condensed", fonts.first()); assertEquals("each its own: $fonts", fonts.size, fonts.toSet().size); assertTrue("$fonts", fonts.size >= 8)
        val list = d.window!!.decorView.all().filterIsInstance<android.widget.ListView>().first(); val at = fonts.indexOf("serif")
        list.performItemClick(list.getChildAt(at), at, at.toLong()); settle(); assertEquals("serif", App.of(a).prefs[P.desktopCell.labelFont])
    }

    @Test fun olderIconsHaveExamples() {
        val app = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()); TestPhone.install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc")
        fun shown(a: android.app.Activity): List<IconView> { val end = System.currentTimeMillis() + 5_000; while (System.currentTimeMillis() < end && a.shownIcons().none { it.label == "Bb" }) { Thread.sleep(20); settle() }; return a.shownIcons() }
        // Only one app has an icon of the older kind.
        app.apps[TestPhone.key("t.b")]!!.let { x -> x.info.activityInfo.icon = 77; org.robolectric.Shadows.shadowOf(app.packageManager).addDrawableResolution("t.b", 77, Examples.older(app, 3, false)) }
        for (style in listOf("NORMAL", "THEMED", "GLYPH", "LIQUID")) {
            app.prefs[P.monochrome] = style == "THEMED"; app.prefs[P.iconStyle] = if (style == "THEMED") "NORMAL" else style; app.prefs[P.iconShape] = "CIRCLE"; app.prefs[P.reshapeLegacy] = true; app.prefs[P.roundLegacy] = false; app.icons.refresh()
            page("icons_older") { a ->
                val names = shown(a).map { it.label }; assertEquals(listOf("Bb") + List(3) { a.getString(R.string.example) }, names)
                fun look() = shown(a).map { v -> v.icon!!.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList() } }
                val on = look(); a.picture("older-$style-on"); a.press(R.string.reshape_older); settle(); assertFalse(app.prefs[P.reshapeLegacy])
                val off = look(); a.picture("older-$style-off")
                a.press(R.string.prefer_round); settle(); val round = look(); a.picture("older-$style-round")
                if (style == "NORMAL") { assertTrue(on.zip(off).all { (x, y) -> x != y }); assertEquals("the app has no round one", off[0], round[0]); assertTrue(off.zip(round).drop(1).all { (x, y) -> x != y }) }
            }
        }
    }
    private fun android.app.Activity.shownIcons() = findViewById<View>(R.id.sample).all().filterIsInstance<IconView>().toList()

    @Test fun longPressMenuHasButtonsAndPointsAtTheIcon() {
        // Older simulated versions stop at the wallpaper service. The menu is the same on all of them.
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                val app = App.of(a)
                app.prefs[P.onboarded] = true; app.store.items.toList().forEach(app.store::delete)
                app.store.save(Item(title = "Mail", customTitle = true, target = Launchable.App(ComponentName("a.b", "a.b.C"), -1), x = 2f, y = 3f)); app.changed(); settle()
                a.window.decorView.all().filterIsInstance<IconView>().first { it.label == "Mail" }.performLongClick(); settle()
                a.picture("menu")
                for (t in listOf(R.string.edit, R.string.remove, R.string.menu_info, R.string.menu_uninstall)) assertTrue(a.getString(t), a.getString(t) in a.texts())
            }
        }
    }

    @Test fun holdingTheHomeScreenOpensItsEditor() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                val app = App.of(a)
                app.prefs[P.onboarded] = true; app.prefs[P.pageCount] = 2; app.store.items.toList().forEach(app.store::delete)
                for (i in 0..3) app.store.save(Item(title = "App $i", customTitle = true, target = Launchable.App(ComponentName("a.b", "a.b.C$i"), -1), x = i.toFloat(), y = 1f + i % 2))
                app.changed(); settle()
                val home = a.window.decorView.all().filterIsInstance<GestureLayer>().first()
                fun hold() { home.onLongPress!!(); settle() }
                hold(); a.picture("editor")
                for (t in listOf(R.string.menu_widgets, R.string.menu_edit_pages, R.string.menu_wallpaper, R.string.menu_lock, R.string.settings, R.string.is_default_page)) assertTrue(a.getString(t), a.getString(t) in a.texts())
                assertTrue(home.scaleX < 1f)
                a.onBackPressedDispatcher.onBackPressed(); settle()
                assertEquals(1f, home.scaleX); assertFalse(a.getString(R.string.menu_widgets) in a.texts())
                app.prefs[P.desktopLock] = true; hold()
                assertTrue(a.getString(R.string.menu_unlock) in a.texts()); assertFalse("nothing to edit while locked", a.getString(R.string.menu_widgets) in a.texts())
            }
        }
    }

    @Test fun widgetsCanBeSearched() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                App.of(a).prefs[P.onboarded] = true; settle(); a.openWidgets(); settle()
                val field = a.window.decorView.all().filterIsInstance<android.widget.EditText>().first { it.isShown }
                val own = a.getString(R.string.search_bar)
                assertFalse("closed at first", own in a.texts())
                field.setText(own.take(4)); settle(); a.picture("widget-search"); assertTrue("${a.texts()}", own in a.texts())
                field.setText("zzz"); settle(); assertFalse(own in a.texts())
            }
        }
    }

    @Test fun everyIconShapeFillsItsSquare() {
        val all = Bitmap.createBitmap(110 * Shapes.names.size, 110, Bitmap.Config.ARGB_8888); val c = Canvas(all).apply { drawColor(-1) }
        Shapes.names.forEachIndexed { i, name ->
            val path = app.miralauncher.icons.IconShapes.path(name, 100f); val at = path.approximate(.05f)
            // The line itself: the bounds also count points that only bend it.
            val r = android.graphics.RectF(at[1], at[2], at[1], at[2]); for (k in at.indices step 3) r.union(at[k + 1], at[k + 2])
            assertTrue("$name $r", r.left >= -1 && r.top >= -1 && r.right <= 101 && r.bottom <= 101 && r.width() > 80 && r.height() > 80)
            path.offset(110f * i + 5, 5f); c.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG))
        }
        System.getenv("PICTURES")?.let { File(it, "shapes.png").outputStream().use { o -> all.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }

    @Test fun searchCompletesAndOffersOtherPlaces() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                App.of(a).prefs.let { it[P.onboarded] = true; it[P.searchMore] = setOf("STORE") + app.miralauncher.ui.Actions.MORE.keys }; settle()
                a.openSearch(); settle()
                a.window.decorView.all().filterIsInstance<android.widget.EditText>().first { it.isShown }.setText("mi"); settle(); a.picture("search")
                // One line at first, and the rest on demand.
                a.window.decorView.all().filterIsInstance<app.miralauncher.ui.IconView>().last { it.isShown && it.label == a.getString(R.string.more) }.performClick(); settle()
                val at = a.window.decorView.all().filterIsInstance<app.miralauncher.ui.IconView>().filter { it.isShown }; assertTrue("${a.texts()}", a.getString(R.string.search_with) in a.texts()); assertTrue(app.miralauncher.ui.Actions.MORE.values.all { x -> at.any { it.label == x.first && it.icon != null } })
                assertTrue("the store is the first of them", at.indexOfFirst { it.contentDescription == a.getString(R.string.search_for, a.getString(R.string.app_store), "mi") } in 0 until at.indexOfFirst { it.label == "Google" })
            }
        }
    }

    private fun look(v: View, name: String) = TestPhone.run { v.picture(name) }

    @Test fun aSliderTakesATypedValue() {
        ActivityScenario.launch<SettingsScreen>(android.content.Intent(androidx.test.core.app.ApplicationProvider.getApplicationContext(), SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "home_grid")).use { s ->
            s.onActivity { a ->
                settle(); a.findViewById<TextView>(androidx.preference.R.id.seekbar_value).performClick(); settle()
                val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
                d.window!!.decorView.all().filterIsInstance<android.widget.EditText>().first().setText("9999")
                d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle()
                assertTrue("kept inside its range", App.of(a).prefs[P.desktopRows] in 6..20)
            }
        }
    }

    @Test fun previewsFollowTheOpenFolder() {
        val f = app.miralauncher.ui.FolderShape
        assertEquals(listOf(2, 2, 2, 3, 3, 3, 4), listOf(2, 3, 4, 5, 6, 9, 14).map(f::side))
        assertEquals(listOf(0, 1, 3, 2), f.ring(4)); assertEquals(listOf(0, 1, 2, 4, 3), f.ring(5)); assertEquals(listOf(0, 1, 2, 5, 4, 3), f.ring(6))
        assertEquals(listOf(0, 1, 2, 5, 6, 3), f.ring(7)); assertEquals(listOf(0, 1, 2, 5, 8, 7, 6, 3), f.ring(9))
        for (n in 0..9) assertEquals("every icon once", (0 until n).toSet(), (f.ring(n) + if (n > 6) listOf(4) else emptyList()).toSet())
    }

    @Test fun aFolderShowsAllItsAppsIfTheyFit() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                val app = App.of(a); app.prefs[P.onboarded] = true; app.prefs[P.folderRows] = 3; app.prefs[P.folderCols] = 4; app.prefs[P.folderScroll] = "HORIZONTAL"
                app.store.items.toList().forEach(app.store::delete)
                val f = Item(type = ItemType.FOLDER, title = "Social", x = 1f, y = 1f).also(app.store::save)
                fun fill(n: Int) { repeat(n) { app.store.save(Item(title = "App $it", customTitle = true, target = Launchable.App(ComponentName("a.b$it", "a.b.C"), -1), container = f.id, rank = it)) }; app.changed(); settle() }
                fun open(name: String): Int { a.openFolder(app.store.items.first { it.id == f.id }, null); settle(); a.picture(name)
                    val b = android.graphics.Rect(); return a.window.decorView.all().filterIsInstance<IconView>().count { v -> v.isShown && v.label.startsWith("App ") && v.getGlobalVisibleRect(b) && b.width() == v.width && b.height() == v.height } }
                fill(20); assertEquals("a second page is not needed", 20, open("folder-20"))
                a.closeFolder(); settle(); fill(40); val seen = open("folder-many"); assertTrue("$seen fit", seen in 20..36)
                assertTrue("dots tell of more pages", a.window.decorView.all().any { it is app.miralauncher.ui.PageIndicator && it.isShown && it.width < a.window.decorView.width })
            }
        }
    }

    @Test fun tabsComeFirstAndEveryRowHasItsIcon() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                val groups = listOf(Group(1, "Social", GroupType.FOLDER, 1), Group(2, "Finances", GroupType.FOLDER, 2), Group(3, "Tools", GroupType.TAB, 9), Group(4, "Games", GroupType.TAB, 3, apps = listOf("x")))
                val (view, result) = app.miralauncher.ui.GroupPicker.list(a, groups) { "x" in it.apps }; val list = view as android.widget.ListView
                val d = android.app.AlertDialog.Builder(a).setTitle("Folders and tabs").setView(list).setPositiveButton("Done", null).show()
                settle()
                val rows = list.all().filterIsInstance<android.widget.CheckedTextView>()
                assertEquals(listOf("Games", "Tools", "Finances", "Social"), rows.map { it.text.toString() })
                assertTrue(rows.all { it.compoundDrawablesRelative[0] != null }); assertEquals(listOf(true, false, false, false), rows.map { it.isChecked })
                list.performItemClick(rows[2], 2, 0); settle()
                System.getenv("PICTURES")?.let { dir -> val v = d.window!!.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(dir, "group-list.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
                assertEquals(setOf("Games", "Finances"), result().filter { it.second }.map { it.first.title }.toSet())
            }
        }
    }

    @Test fun groupsPageHasIcons() {
        val store = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()).store
        store.save(Group(0, "Games", GroupType.TAB, 1)); store.save(Group(0, "Social", GroupType.FOLDER, 2))
        ActivityScenario.launch(app.miralauncher.settings.GroupsActivity::class.java).use { s -> s.onActivity { a -> settle(); a.picture("groups")
            assertTrue("Games" in a.texts() && "Social" in a.texts()); assertTrue(a.window.decorView.all().filterIsInstance<android.widget.ImageView>().count { it.isShown && it.drawable != null } >= 4) } }
    }

    @Test fun aShortcutPinnedToTheOldLauncherOpensItsApp() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        val t = app.miralauncher.backup.NovaMapper.gesture("Twin Space$#Intent;action=android.intent.action.MAIN;category=com.android.launcher3.DEEP_SHORTCUT;launchFlags=0x10200000;extendedLaunchFlags=0x4;package=t.space;component=t.space/.launcher.Init;S.shortcut_id=Twin;end")
        assertEquals(Launchable.Shortcut("t.space", "Twin", -1, "Twin Space", "t.space.launcher.Init"), t); assertEquals(t, Launchable.parse(t!!.serialize()))
        assertEquals("as saved by earlier versions", Launchable.Shortcut("a", "b", -1, "c"), Launchable.parse("shortcut:a|b|-1|c"))
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                settle()
                while (shadowOf(a).nextStartedActivity != null) Unit
                a.actions.insteadOf(t as Launchable.Shortcut, null); settle()
                assertEquals(ComponentName("t.space", "t.space.launcher.Init"), shadowOf(a).nextStartedActivity?.component)
            }
        }
    }

    @Test fun searchFollowsDarkMode() {
        val mira = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        fun light() = androidx.core.graphics.ColorUtils.calculateLuminance(app.miralauncher.ui.Look(mira, mira.prefs).search)
        assertTrue(light() > .8); mira.prefs[P.nightMode] = "ALWAYS"; assertTrue(light() < .1)
        val r = app.miralauncher.backup.MiraBackup.readAny(mira, """<?xml version='1.0'?><map><string name="night_mode">ALWAYS</string><boolean name="night_mode_auto_search_window" value="false" /><boolean name="night_mode_auto_drawer" value="false" /></map>""".byteInputStream())
        assertNull("nothing chosen: all of it, as usual", r.snapshot.prefs[P.nightTargets.key])
        val some = app.miralauncher.backup.MiraBackup.readAny(mira, """<?xml version='1.0'?><map><string name="night_mode">ALWAYS</string><boolean name="night_mode_auto_folder" value="true" /><boolean name="night_mode_auto_drawer" value="false" /></map>""".byteInputStream())
        assertEquals(setOf("FOLDER", "SEARCH", "POPUP"), some.snapshot.prefs[P.nightTargets.key])
    }

    @Test fun miniIconsStayInsideTheFolderShape() {
        val mira = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val red = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF0000.toInt()) }
        for (preview in listOf("GRID", "GRID_9", "RADIAL_9", "RADIAL_5", "LINE", "STACK", "FAN", "FIRST")) {
            val v = IconView(mira, app.miralauncher.ui.CellStyle(mira, mira.prefs, P.desktopCell))
            v.folder = List(9) { red }; v.folderLook = app.miralauncher.ui.FolderLook(preview, "CIRCLE", 0xFF0000FF.toInt()); v.label = ""
            v.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(260, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 200, 260)
            val b = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            System.getenv("PICTURES")?.let { File(it, "mask-$preview.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
            val seen = (0 until 260).flatMap { y -> (0 until 200).filter { x -> android.graphics.Color.alpha(b.getPixel(x, y)) > 128 }.map { it to y } }
            val cx = (seen.minOf { it.first } + seen.maxOf { it.first }) / 2.0; val cy = (seen.minOf { it.second } + seen.maxOf { it.second }) / 2.0
            val r = (seen.maxOf { it.first } - seen.minOf { it.first }) / 2.0
            assertTrue("$preview shows icons", seen.any { (x, y) -> android.graphics.Color.red(b.getPixel(x, y)) > 200 })
            assertTrue("$preview is a circle", seen.all { (x, y) -> Math.hypot(x - cx, y - cy) <= r + 1.5 })
        }
    }

    @Test fun previewsPreferAppsToFolders() {
        val shape = app.miralauncher.ui.FolderShape
        fun pick(s: String, n: Int) = shape.pick(s.toList(), n, shape.columns(s.length, 4)) { if (it.isUpperCase()) 1 else 0 }.joinToString("")
        assertEquals("abcd", pick("XaYbcd", 4)); assertEquals("folders fill what is left, in their places", "Xabc", pick("XaYbcZ", 4)); assertEquals("XaY", pick("XaY", 9))
        assertEquals("the top left corner of an open folder that has four columns", "abcefgijk", pick("abcdefghijklm", 9)); assertEquals("abef", pick("abcdefghijklm", 4)); assertEquals("abcef", pick("abcdefghijklm", 5))
        assertEquals("and of one with three", "abde", pick("abcdefg", 4)); assertEquals("a free place is not left empty", "abcefgijd", pick("abcdefghij", 9)); assertEquals("abc", pick("abcdefghij", 3))
    }

    /** With few apps in a folder there is room for larger ones. None may touch another or be cut off at the edge, whether they are round or square. */
    @Test fun iconsInPreviewsAreAsLargeAsTheyCanBe() {
        val shape = app.miralauncher.ui.FolderShape; val within = .5 - app.miralauncher.icons.Icons.MARGIN
        for (preview in listOf("GRID", "GRID_9", "RADIAL_5", "RADIAL_9")) for (square in listOf(false, true)) {
            val all = (1..shape.room(preview)).map { shape.spots(preview, it, square) }
            for (l in all) for ((i, a) in l.withIndex()) {
                val what = "$preview ${l.size} $square $i"; val half = a.size * within; val x = Math.abs(a.x - .5); val y = Math.abs(a.y - .5)
                assertTrue("$what stays inside", if (square && preview.startsWith("GRID") && l.size > 3) Math.hypot(x + half * .85, y + half * .85) < within else Math.hypot(x, y) + half < within)
                for (b in l.take(i)) assertTrue("$what touches none", if (square) maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y)) > 2 * half else Math.hypot(a.x - b.x + 0.0, a.y - b.y + 0.0) > 2 * half)
            }
            val sizes = all.map { it[0].size }; println("$preview $square $sizes")
            for ((a, b) in sizes.zipWithNext()) assertTrue("$preview $square gets smaller: $sizes", b < a + .01f); assertTrue("$preview $square $sizes", sizes.last() > .21f && sizes[1] > 1.1f * sizes.last())
        }
        for (preview in listOf("GRID", "RADIAL_5", "RADIAL_9")) shape.spots(preview, 2, false).let { (a, b) -> assertTrue("side by side", a.x < .4f && b.x > .6f && Math.abs(a.y - b.y) < .01f) }
        shape.spots("GRID", 3, false).let { (a, b, c) -> assertTrue("a triangle", a.y < .3f && b.x > .6f && c.x < .4f && b.y > .55f && Math.abs(b.y - c.y) < .01f) }
        shape.spots("GRID_9", 5, false).let { l -> assertTrue("three in a row, two below", Math.abs(l[2].y - l[0].y) < .01f && l[3].y > l[0].y + .2f && Math.abs(l[3].x - l[0].x) < .01f) }
    }

    @Test fun squareIconsFillTheShapeAndOthersGetABackground() {
        val mira = App.of(androidx.test.core.app.ApplicationProvider.getApplicationContext()); mira.icons.refresh()
        fun drawn(f: (Canvas) -> Unit) = mira.icons.of(android.graphics.drawable.BitmapDrawable(mira.resources, Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { f(Canvas(it)) }))
        val blue = android.graphics.Paint().apply { color = 0xFF0000FF.toInt() }
        val square = drawn { it.drawRoundRect(6f, 6f, 94f, 94f, 14f, 14f, blue) }; val n = square.width
        val edge = (n * app.miralauncher.icons.Icons.MARGIN).toInt() + 3
        assertEquals("no frame", 0xFF0000FF.toInt(), square.getPixel(n / 2, edge))
        val text = drawn { it.drawRect(10f, 40f, 90f, 60f, blue) }
        assertEquals(255, android.graphics.Color.alpha(text.getPixel(n / 2, edge))); assertTrue("a pale background", android.graphics.Color.red(text.getPixel(n / 2, edge)) > 180)
        val round = drawn { it.drawCircle(50f, 50f, 48f, blue) }
        assertTrue("a round icon is framed", android.graphics.Color.red(round.getPixel(n / 2, edge)) > 180)
    }

    @Test fun aDrawerThatNearlyFitsDoesNotScroll() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val px = 100; val gap = (24 * c.resources.displayMetrics.density).toInt()
        fun list(rows: Int, room: Int) = app.miralauncher.ui.AppList(c, rows, px, 8).apply {
            setPadding(0, 4, 0, gap); clipToPadding = false
            layoutManager = androidx.recyclerview.widget.GridLayoutManager(c, 5)
            adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                override fun getItemCount() = rows * 5
                override fun onCreateViewHolder(p: ViewGroup, t: Int) = object : androidx.recyclerview.widget.RecyclerView.ViewHolder(app.miralauncher.ui.AppList.Row(this@apply)
                    .apply { layoutParams = androidx.recyclerview.widget.RecyclerView.LayoutParams(-1, -2) }) {}
                override fun onBindViewHolder(h: androidx.recyclerview.widget.RecyclerView.ViewHolder, i: Int) = Unit
            }
            size(room)
        }
        fun View.scrolls() = canScrollVertically(1) || canScrollVertically(-1)
        assertFalse("exactly", list(7, 704).scrolls()); assertFalse("a little too much", list(7, 660).scrolls()); assertFalse("plenty of room", list(7, 2000).scrolls())
        assertEquals("normal rows where there is room", px, list(7, 2000).getChildAt(0).height)
        assertTrue("too much", list(7, 640).scrolls()); assertEquals("then rows keep their height", px, list(7, 640).getChildAt(0).height)
        val l = list(7, 640); l.size(660); assertFalse("after growing", l.scrolls()); l.size(500); assertTrue("after shrinking", l.scrolls()); assertEquals(px, l.getChildAt(0).height)
        list(0, 500)
    }
    private fun View.size(h: Int) { measure(View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); layout(0, 0, 500, h) }

    private fun words(tags: String) = org.robolectric.RuntimeEnvironment.getApplication().let { c -> c.createConfigurationContext(android.content.res.Configuration(c.resources.configuration).apply { setLocales(android.os.LocaleList.forLanguageTags(tags)) }) }

    /** American English is what Android falls back to, so it is also what people see whose language Mira does not have. */
    @Test fun britishSpellingIsForEveryoneWhoSpeaksEnglishOutsideTheUnitedStates() {
        fun colour(tag: String) = words(tag).getString(R.string.colour)
        for (tag in listOf("en-US", "en-US-u-mu-celsius", "nb-NO", "el-GR")) assertEquals(tag, "Color", colour(tag))
        for (tag in listOf("en-GB", "en-AU", "en-NZ", "en-IE", "en-IN", "en-ZA")) assertEquals(tag, "Colour", colour(tag))
        // As a second language. Below Android 9, Robolectric does not know which languages an app has, so there it is only tried on emulators: see SupportTest.
        if (android.os.Build.VERSION.SDK_INT >= 28) assertEquals("Colour", colour("nb-NO,en-AU"))
    }

    /** Whoever speaks a language gets it, also in countries that have no texts of their own. */
    @Test fun everyoneGetsTheNearestLanguage() {
        for ((tags, off) in mapOf("de-DE de-AT de-CH" to "Aus", "fr-FR fr-CA fr-BE" to "Désactivé", "es-ES es-MX es-US es-419" to "Desactivado", "pt-BR pt-PT pt-AO" to "Desativado", "it-IT it-CH" to null, "nl-NL nl-BE" to "Uit",
            "zh-CN zh-SG zh-Hans-CN zh-Hans-HK" to "关闭", "zh-TW zh-HK zh-MO zh-Hant-TW zh-Hant-HK" to "關閉", "hr-HR hr-BA" to null, "ar-EG ar-SA ar-MA" to "إيقاف", "eo" to "Malŝaltita", "id-ID" to null, "ru-RU ru-KZ" to null,
            "uk-UA" to null, "pl-PL" to null, "ja-JP" to null, "ko-KR" to null, "tr-TR" to null, "vi-VN" to null, "hi-IN" to null)) {
            val got = tags.split(' ').associateWith { words(it).getString(if (off == null) R.string.settings else R.string.off) }
            assertEquals("$got", 1, got.values.toSet().size); assertTrue(tags, got.values.first() !in listOf("Off", "Settings")); if (off != null) assertEquals(tags, off, got.values.first())
        }
        // The simulated Android 8 does not say which languages an app has (it answers null), so the next one cannot be chosen there. LauncherTest checks it on every version.
        if (android.os.Build.VERSION.SDK_INT >= 28) assertEquals("the next language someone chose", "Aus", words("nb-NO,de-DE").getString(R.string.off))
    }

    /** Two rows of the same name below each other cannot be told apart. */
    @Test fun noTwoSettingsNextToEachOtherHaveTheSameName() {
        val app = TestPhone.app; TestPhone.install("t.a" to "Aa"); val same = ArrayList<String>()
        for (tag in "en-rUS en-rGB de fr es it pt-rBR nl pl hr ru uk ja ko zh-rCN zh-rTW tr in vi hi ar eo".split(' ')) {
            org.robolectric.RuntimeEnvironment.setQualifiers("+$tag")
            ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java)).use { s -> s.onActivity { a -> settle()
                val page = a.supportFragmentManager.fragments.first(); val all = org.robolectric.util.ReflectionHelpers.callInstanceMethod<List<Any>>(page, "everything"); assertTrue("${all.size}", all.size > 200)
                fun Any.of(field: String) = org.robolectric.util.ReflectionHelpers.getField<String?>(this, field)
                same += all.groupBy { listOf(it.of("page"), it.of("section"), it.of("name")) }.filterValues { it.size > 1 }.keys.map { "$tag $it" }
            } }
        }
        assertEquals("", same.joinToString("\n"))
    }

    /** Every text can be read and filled in, in every language: a stray backslash or sign would show, or stop the app. */
    @Test fun everyTextCanBeShown() {
        val ids = R.string::class.java.fields.filter { it.type == Int::class.java }.associate { it.name to it.getInt(null) }; val plurals = R.plurals::class.java.fields.associate { it.name to it.getInt(null) }
        val own = Regex("<string name=\"(\\w+)\"[^>]*>(.*?)</string>").findAll(java.io.File("src/main/res/values/strings.xml").readText()).associate { it.groupValues[1] to it.groupValues[2] }
        for (tag in "en-GB en-US de fr es it pt-BR nl pl hr ru uk ja ko zh-CN zh-TW tr id vi hi ar eo".split(' ')) { val c = words(tag)
            for ((k, english) in own) {
                val t = c.str(ids.getValue(k), *Regex("%\\d\\$([sd])").findAll(english).map { it.value }.distinct().sorted().map { if (it.last() == 'd') it[1].digitToInt() as Any else "word" as Any }.toList().toTypedArray())
                assertTrue("$tag $k: $t", t.isNotBlank() && '\\' !in t && "  " !in t && !Regex("%\\d").containsMatchIn(t))
            }
            for ((k, id) in plurals) for (n in listOf(0, 1, 2, 5, 21, 100, 1000000)) assertTrue("$tag $k $n", c.count(id, n).isNotBlank())
        }
    }
}
