package app.miralauncher

import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Support
import app.miralauncher.settings.MenuSample
import app.miralauncher.settings.Sample
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.SetupActivity
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.MenuEntry
import app.miralauncher.ui.PopupMenu
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What stays above the list of a settings page, and the page about the long-press menu. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class HeadTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private fun page(name: String, f: (SettingsScreen) -> Unit) { ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, name)).use { s -> s.onActivity { settle(); f(it) } } }
    private val SettingsScreen.list get() = (supportFragmentManager.fragments.last() as PreferenceFragmentCompat).listView
    private fun View.place() = Rect().also { if (!isShown || !getGlobalVisibleRect(it)) it.setEmpty() }
    private fun View.within(o: View) = generateSequence(this) { it.parent as? View }.any { it === o }

    private fun apps() = install("t.a" to "One", "t.b" to "Two", "t.c" to "Three", "t.d" to "Four")

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun samplesStayWhileTheListMoves() {
        apps(); p[P.drawerCards] = true; p[P.badgeStyle] = "COUNT"; p[P.iconPack] = "some.pack"; p[P.iconShape] = "CUSTOM"
        for (n in listOf("home_cell", "dock", "dock_cell", "drawer", "drawer_cell", "drawer_colours", "folders", "folders_icon", "folders_window", "icons", "icons_uncovered", "badges", "menu", "fill")) page(n) { a ->
            fun head() = a.shown().first { if (n == "badges") it.javaClass.simpleName == "Spot" else if (n == "fill") it.javaClass.simpleName == "FillSample" else it.id == R.id.sample }
            val v = head(); val was = v.place(); assertFalse("$n: seen", was.isEmpty); assertFalse(n, v.within(a.list)); assertTrue("$n: most of the page is for the list, ${a.list.height}", a.list.height > a.window.decorView.height * .4)
            a.picture("head-$n"); val more = a.list.canScrollVertically(1); a.list.scrollBy(0, 100_000); settle(); if (more) { a.picture("head-$n-end"); assertTrue(n, a.list.canScrollVertically(-1)) }
            assertSame(n, v, head()); assertEquals("$n: still there", was, v.place())
        }
    }

    /** It takes a moment to work the icons out, and only then is there something to say about it. The list must not move for that. */
    private fun growing() { apps(); for (pack in listOf("", "some.pack")) { p[P.iconPack] = pack; page("fill") { a ->
        val v = a.shown().first { it.javaClass.simpleName == "FillSample" }; val line = a.findViewById<TextView>(R.id.fill_time)
        // What it is still working on would take the place of what is written here.
        var same = 0; var last: CharSequence = ""; for (i in 0 until 400) { settle(); Thread.sleep(10); if (line.text.isNotEmpty() && line.text.toString() == last.toString()) same++ else same = 0; last = line.text; if (same > 5) break }
        val said = listOf("", a.getString(R.string.fill_time, "0.25"), a.getString(R.string.fill_kept), a.getString(if (pack.isEmpty()) R.string.fill_no_legacy else R.string.fill_no_icons)).map { line.text = it; settle(); v.height to a.list.height }
        assertEquals("$said", 1, said.toSet().size); if (pack.isNotEmpty()) assertTrue(line.lineCount >= 2)
    } } }
    @Test fun theListStaysWhenTheIconsAreReady() = growing()
    @Test @Config(fontScale = 1.5f) fun theListStaysWhenTheIconsAreReadyInLargeText() = growing()

    /** A folder between two halves of the screen has settings of its own, and none that say nothing there. */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun aFolderThatSplitsTheScreen() {
        apps(); val own = listOf(R.string.studio_texture, R.string.folder_edges); val not = listOf(R.string.corner_radius)
        fun rows(a: SettingsScreen) = (a.supportFragmentManager.fragments.last() as PreferenceFragmentCompat).preferenceScreen.let { s -> val out = ArrayList<String>(); fun go(g: androidx.preference.PreferenceGroup) { for (i in 0 until g.preferenceCount) g.getPreference(i).let { if (it.isVisible) out += it.title.toString(); if (it is androidx.preference.PreferenceGroup) go(it) } }; go(s); out }
        fun has(a: SettingsScreen, x: Int) = a.getString(x) in rows(a)
        page("folders_window") { a -> own.forEach { assertFalse(has(a, it)) } }
        p[P.folderStyle] = "SPLIT"; p[P.folderTexture] = "LEATHER"; p[P.folderBackground] = 0xFF6B4A32.toInt()
        page("folders_window") { a -> own.forEach { assertTrue(has(a, it)) }; assertTrue(has(a, R.string.studio_strength)); not.forEach { assertFalse(has(a, it)) }; a.picture("split-page") }
        page("folders_animation") { a -> assertTrue(has(a, R.string.folder_animation_ms)); assertFalse(has(a, R.string.folder_animation)) }
    }

    /** There, it would leave next to nothing of the list. */
    @Test @Config(qualifiers = "w720dp-h360dp-land-xhdpi") fun onALowScreenTheyMoveAway() { apps(); p[P.badgeStyle] = "COUNT"; for (n in listOf("home_cell", "drawer_colours", "menu", "badges")) page(n) { a ->
        fun head() = a.window.decorView.all().firstOrNull { it.id == R.id.sample || it.javaClass.simpleName == "Spot" }
        a.picture("head-low-$n"); val v = head()!!; assertTrue(n, v.within(a.list)); val seen = v.place().height(); a.list.scrollBy(0, 100_000); settle(); assertTrue("$n: out of the way", (head()?.place()?.height() ?: 0) < seen)
        a.list.scrollBy(0, -100_000); settle(); assertSame("$n: and back as it was", v, head()); assertFalse(n, v.place().isEmpty)
    } }

    /** The page is built anew when another setting comes or goes, or its size changes. The sample then neither flashes nor gets lost, and still follows. */
    @Test fun theSampleOutlivesTheList() { apps(); page("drawer_colours") { a ->
        val v = a.findViewById<Sample>(R.id.sample); val rows = a.list.adapter!!.itemCount
        a.press(R.string.card_background); assertTrue("the list has changed", a.list.adapter!!.itemCount != rows); assertSame(v, a.findViewById(R.id.sample)); assertNotNull("and shows it", a.findViewById<View>(R.id.sample_drawer).background)
    } }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun setupHasRoomForThem() { apps(); ActivityScenario.launch(SetupActivity::class.java).use { s -> s.onActivity { a ->
        settle(); generateSequence(a.shown().first { (it as? TextView)?.text?.toString() == a.getString(R.string.start_fresh) }) { it.parent as? View }.first { it.isClickable }.performClick(); settle(); a.picture("head-setup")
        val v = a.findViewById<Sample>(R.id.sample); assertFalse(v.place().isEmpty)
    } } }

    @Test fun aPageComesBackWithItsSample() { apps(); page("folders") { a ->
        val v = a.findViewById<Sample>(R.id.sample); a.list.scrollBy(0, 100_000); settle(); a.press(R.string.folder_name); assertNull("this page has none", a.findViewById(R.id.sample)); assertTrue(a.list.top == 0 || a.list.place().top > 0)
        a.onBackPressedDispatcher.onBackPressed(); settle(); assertSame(v, a.findViewById(R.id.sample)); assertFalse(v.place().isEmpty)
        val folder = a.findViewById<IconView>(R.id.sample_folder); p[P.folderIconShape] = "HEXAGON"; settle(); assertNotSame("it still follows", folder, a.findViewById<IconView>(R.id.sample_folder)); assertEquals("HEXAGON", a.findViewById<IconView>(R.id.sample_folder).folderLook!!.shape)
    } }

    /** Whatever is set, the list below stays where it is, and so does what is touched there. */
    @Test @Config(qualifiers = "w360dp-h802dp-xhdpi") fun samplesHaveOneHeight() { apps(); p[P.drawerCards] = true; val of = mapOf("home_cell" to P.desktopCell, "dock_cell" to P.dockCell, "drawer_cell" to P.drawerCell, "folders_cell" to P.folderCell)
        for ((n, c) in of) { p[c.label] = true; page(n) { a ->
            val v = a.findViewById<Sample>(R.id.sample); val was = v.height to a.list.height; assertTrue("$was", was.first > 0)
            fun look(what: String) { settle(); assertEquals("$n: $what", was, v.height to a.list.height); val icons = v.all().filterIsInstance<IconView>().toList(); assertTrue(icons.size > 2); for (i in icons) { val r = i.place(); assertFalse("$n $what", r.isEmpty); assertTrue("$n $what ${v.place()} $r", v.place().contains(r)) }
                a.picture("height-$n-$what"); for (row in icons.groupBy { it.parent }.values) row.map { it.place().top + it.iconBounds().top * it.scale() }.let { t -> assertEquals("$n $what level", t.min(), t.max(), 1.5f) } }
            look("first"); p[c.singleLine] = false; look("lines"); p[c.labelSize] = 24; look("large"); p[c.iconScale] = 150; p[P.desktopCell.iconScale] = 150; look("icons"); p[c.label] = false; look("none"); p[c.label] = true; p[c.labelSize] = 100; look("most")
            for (k in listOf(c.label, c.labelSize, c.singleLine, c.iconScale, P.desktopCell.iconScale)) p.sp.edit().remove(k.key).commit()
        } }
    }
    /** How much smaller it is shown than it is. */
    private fun View.scale() = generateSequence(this) { it.parent as? View }.fold(1f) { s, v -> s * v.scaleY }

    /** One with a long name is no higher up than those beside it, however low the cells are. */
    @Test fun iconsAreLevel() { val c = P.desktopCell; p[c.singleLine] = false
        for (size in listOf(8, 13, 24, 40)) for (scale in listOf(70, 100, 160)) { p[c.labelSize] = size; p[c.iconScale] = scale; val s = Look(app, p).desktop(app)
            for (h in 40..260 step 4) for (w in listOf(120, 150, 190)) for (names in listOf(listOf("Phone", "", "Messages of the day"), listOf("Phone", "A", ""))) { val row = android.widget.LinearLayout(app)
                val all = names.map { n -> IconView(app, s).apply { label = n }.also { row.addView(it, android.widget.LinearLayout.LayoutParams(w, h)) } }; row.measure(0, 0); row.layout(0, 0, w * 3, h)
                val at = all.map { android.graphics.RectF(it.iconBounds()) }; val why = "size $size scale $scale $w x $h: $at"; assertEquals(why, 1, at.toSet().size); assertTrue(why, at[0].top >= 0 && at[0].bottom <= h && at[0].width() >= 1)
            }
        }
    }

    @Test @Config(sdk = [36]) fun iconsInTheDockAreLevel() { apps(); val c = P.dockCell; p[c.label] = true; p[c.singleLine] = false; app.store.inBox(Box.DOCK, 0).forEach(app.store::delete)
        for ((i, n) in listOf("Phone", "Camera of mine", "App drawer", "Contacts", "Messages").withIndex()) app.store.save(Item(title = n, customTitle = true, target = Launchable.App(android.content.ComponentName("t.a", "t.a.Main"), -1), container = Box.DOCK, x = i.toFloat()))
        for (size in listOf(13, 24)) { p[c.labelSize] = size; launcher { a ->
            val all = a.window.decorView.all().filterIsInstance<IconView>().filter { it.isShown && it.style.label }.groupBy { it.parent }.values.filter { it.size > 2 }; a.picture("dock-level-$size"); assertTrue("${all.map { r -> r.map { it.label } }}", all.any { r -> r.map { it.label }.containsAll(listOf("Phone", "Camera of mine")) })
            for (row in all) for (line in row.groupBy { it.place().top }.values) assertEquals("${line.map { it.label to it.iconBounds().top }}", 1, line.map { it.iconBounds().top }.toSet().size)
        } }
    }

    // ---- The long-press menu --------------------------------------------------------------------------------------

    private fun SettingsScreen.menu() = findViewById<MenuSample>(R.id.sample)
    private fun SettingsScreen.said() = menu().all().filterIsInstance<TextView>().filter { v -> v.within(menu().all().filterIsInstance<PopupMenu>().firstOrNull() ?: return@filter false) }.map { it.text.toString() }.toList()
    /** The box for this entry in the one column or the other. */
    private fun SettingsScreen.box(e: MenuEntry, drawer: Boolean): View? {
        val said = getString(R.string.name_and_value, getString(if (drawer) R.string.action_app_drawer else R.string.page_home), getString(e.title))
        for (i in 0 until list.adapter!!.itemCount) { list.scrollToPosition(i); settle(); list.all().firstOrNull { it.isShown && it.contentDescription == said }?.let { return it } }
        return null
    }
    private val View.ticked get() = all().filterIsInstance<CheckBox>().single().isChecked

    @Test fun everyEntryHasABoxForEachPlace() { apps(); p[P.popupItems] = P.popupItems.default; p[P.popupItemsDrawer] = P.popupItemsDrawer.default; page("menu") { a ->
        a.picture("menu-page")
        for (e in MenuEntry.entries) for (drawer in listOf(false, true)) {
            val what = "$e ${if (drawer) "drawer" else "home"}"; val set = if (drawer) P.popupItemsDrawer else P.popupItems; val other = p[if (drawer) P.popupItems else P.popupItemsDrawer]; val b = a.box(e, drawer)
            if (!e.isIn(drawer) || e !in MenuEntry.here) { assertNull(what, b); continue }
            val was = e.name in p[set]; val all = p[set]; assertEquals(what, was, b!!.ticked); assertTrue("$what: ${b.width} x ${b.height}", b.width >= 96 && b.height >= 96)
            b.performClick(); settle(); assertEquals(what, !was, e.name in p[set]); assertEquals("$what: the rest stays", all - e.name, p[set] - e.name); assertEquals(what, other, p[if (drawer) P.popupItems else P.popupItemsDrawer])
            assertEquals("$what: the menu of the place that was touched", drawer, a.menu().drawer); assertEquals(what, !was, a.box(e, drawer)!!.ticked)
            val name = when (e) { MenuEntry.NOTIFICATIONS -> R.string.sample_notice; MenuEntry.SHORTCUTS -> R.string.example; else -> e.label }; assertEquals("$what ${a.said()}", !was, a.getString(name) in a.said())
            a.box(e, drawer)!!.performClick(); settle(); assertEquals(what, all, p[set])
        }
    } }

    @Test fun theMenuLooksAsItWill() { apps(); p[P.popupItems] = MenuEntry.entries.map { it.name }.toSet() - "HIDE"; page("menu") { a ->
        a.picture("menu-page-all"); assertEquals("all of it is in the picture", emptyList<String>(), a.menu().all().filterIsInstance<TextView>().filter { v -> v.place().let { it.isEmpty || it.top < a.menu().place().top } }.map { it.text.toString() }.toList())
        assertEquals(2, a.said().count { it == a.getString(R.string.example) }); p[P.popupGroup] = true; settle(); assertTrue("${a.said()}", app.resources.getQuantityString(R.plurals.n_shortcuts, 2, 2) in a.said()); assertFalse(a.getString(R.string.example) in a.said())
        p[P.popupColor] = 0xFF00FF00.toInt(); p[P.popupRadius] = 0; settle(); a.picture("menu-page-green")
        p[P.popupItems] = emptySet(); settle(); a.picture("menu-page-none"); assertEquals("nothing to show", emptyList<String>(), a.said())
        p[P.popupItems] = setOf("INFO"); settle(); a.picture("menu-page-one"); assertEquals(listOf(a.getString(R.string.menu_info)), a.said())
    } }

    @Test fun onlyWhatThisAndroidAllows() { assertEquals(Support.closeApps, MenuEntry.CLOSE in MenuEntry.here); page("menu") { a -> assertEquals(Support.closeApps, a.box(MenuEntry.CLOSE, false) != null) } }

    /** An entry is found by its name, and the settings then open where its boxes are. */
    @Test fun entriesAreFound() { ActivityScenario.launch(SettingsScreen::class.java).use { s -> s.onActivity { a ->
        settle(); a.findViewById<android.widget.EditText>(R.id.settings_search).setText(a.getString(R.string.save_apk)); settle(); a.press(R.string.save_apk)
        assertTrue(a.shown().any { it.contentDescription == a.getString(R.string.name_and_value, a.getString(R.string.page_home), a.getString(R.string.save_apk)) }); a.picture("menu-found")
    } } }

    /** Two columns of boxes say nothing without their names, so those stay at the top once the list has gone past them. */
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun theColumnsKeepTheirNames() { apps(); page("menu") { a ->
        fun names() = a.shown().filter { (it as? TextView)?.text?.toString() == a.getString(R.string.column_drawer) && !it.place().isEmpty }.map { it.place().top }.toList()
        val top = a.list.place().top; val before = names(); assertTrue("in its place: $before", before.none { it < top + 200 })
        var seen = 0; while (a.list.canScrollVertically(1)) { a.list.scrollBy(0, 40); settle(); val n = names(); if (n.isNotEmpty()) seen++ else assertEquals(0, seen); assertTrue("$n", n.all { it >= top }) }
        a.picture("menu-end"); assertTrue(seen > 3); val e = a.box(MenuEntry.UNINSTALL, true)!!; e.performClick(); settle(); a.picture("menu-end-drawer"); assertTrue(names().isNotEmpty())
        a.list.scrollBy(0, -100_000); settle(); assertTrue("not above other settings: ${names()}", names().none { it < top + 200 })
    } }

    /** In the menu itself, what has a line of its own has the same symbol as in the settings. */
    @Test fun theMenuHasThem() {
        apps(); p[P.popupItems] = setOf("INFO", "RELAUNCH", "SAVE", "UNINSTALL"); app.store.items.toList().forEach(app.store::delete)
        app.store.save(Item(title = "One", customTitle = true, target = Launchable.App(android.content.ComponentName("t.a", "t.a.Main"), -1), x = 1f, y = 5f))
        launcher { a -> a.shown().filterIsInstance<IconView>().first { it.label == "One" }.performLongClick(); settle(); a.picture("menu-real")
            for (t in listOf(R.string.menu_info, R.string.relaunch, R.string.save_apk, R.string.menu_uninstall)) assertTrue(a.getString(t) in a.texts()) }
    }

    @Test @Config(qualifiers = "ar-w280dp-h650dp-night-xhdpi") fun boxesOnANarrowScreen() { apps(); page("menu") { a ->
        a.picture("menu-narrow"); a.list.scrollBy(0, 100_000); settle(); a.picture("menu-narrow-end")
        val e = MenuEntry.INFO; val x = listOf(false, true).map { d -> a.box(e, d)!!.place() }; assertTrue("read from the right: $x", x[0].left >= x[1].right && x[1].left >= 0)
    } }

    private fun SettingsScreen.press(id: Int) {
        val row = shown().first { it !is android.widget.EditText && (it as? TextView)?.text?.toString() == getString(id) }
        generateSequence(row) { it.parent as? View }.first { it.isClickable }.performClick(); settle()
    }
}
