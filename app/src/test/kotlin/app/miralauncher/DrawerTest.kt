package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.apps.AppEntry
import app.miralauncher.apps.AppRepo
import app.miralauncher.apps.Names
import app.miralauncher.backup.MiraBackup
import app.miralauncher.icons.Moving
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.model.*
import app.miralauncher.model.Store
import app.miralauncher.service.Badge
import app.miralauncher.service.BadgeService
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.Pickers
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.GroupPicker
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.Match
import app.miralauncher.ui.MenuRow
import app.miralauncher.ui.PopupMenu
import app.miralauncher.ui.Zoomer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The drawer, its folders, and search, with made-up apps. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class DrawerTest {
    private val app get() = TestPhone.app
    private fun LauncherActivity.labels() = shown().filterIsInstance<IconView>().map { it.label }
    private fun LauncherActivity.icon(name: String) = shown().filterIsInstance<IconView>().last { it.label == name }
    private fun dialogList() = ShadowDialog.getLatestDialog().window!!.decorView.all().filterIsInstance<ListView>().first()
    private fun ListView.ticks() = all().filterIsInstance<CheckedTextView>().associate { it.text.toString() to it.isChecked }
    private fun ListView.tap(name: String) { val i = (0 until count).first { (getItemAtPosition(it) as Group).title == name }; performItemClick(getChildAt(i), i, i.toLong()); settle() }
    private fun ok() { (ShadowDialog.getLatestDialog() as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle() }

    /** Folders are chosen from the window for editing. */
    private fun toGroups(a: LauncherActivity) = row(a, R.string.menu_folders_and_tabs)
    private fun row(a: LauncherActivity, words: Int) {
        ShadowDialog.getLatestDialog().window!!.decorView.all().filterIsInstance<android.widget.TextView>().first { it.text == a.getString(words) }
            .let { v -> generateSequence<View>(v) { it.parent as? View }.first { it.isClickable }.performClick() }; settle()
    }
    private fun png(color: Int) = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** What an app offers can be read whole while there is room for it, with large text too. A long message does not fill the screen for that. */
    @Test fun theMenuIsAsWideAsItsNames() = menu("New private browsing tab", 1f)
    @Test @Config(fontScale = 1.3f) fun theMenuIsAsWideAsItsNamesInLargeText() = menu("New conversation", 1.3f)
    @Test @Config(fontScale = 2f) fun theMenuIsAsWideAsItsNamesInHugeText() = menu("New event", 2f)
    private fun menu(name: String, size: Float) = launcher { a ->
        assertEquals(size, a.resources.configuration.fontScale, 0f)
        val picture = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888); val wide = a.root.width; val dp = a.resources.displayMetrics.density
        fun width(what: String, vararg rows: MenuRow): Pair<Int, List<String>> {
            a.menu(rows.toList(), wide / 2, 900, 1000); settle(); val menu = a.shown().filterIsInstance<PopupMenu>().single(); menu.picture("menu-$what-$size")
            assertTrue(menu.x >= 0 && menu.x + menu.width <= wide)
            return (menu.width to menu.all().filterIsInstance<android.widget.TextView>().filter { it.layout.getEllipsisCount(0) > 0 }.map { it.text.toString() }).also { a.closePopup(); settle() }
        }
        val two = arrayOf(MenuRow("Edit", symbol = R.drawable.ic_edit) {}, MenuRow("Remove", symbol = R.drawable.ic_remove) {})
        val (w, cut) = width("name", *two, MenuRow(name, picture, drag = {}) {}); assertEquals(emptyList<String>(), cut)
        val long = width("message", *two, MenuRow("A message that goes on and on, and then on again for a while") {}).first; assertTrue("$long", long <= maxOf(w.toFloat(), 281 * dp * size))
        if (size == 1f) assertEquals("short ones as ever", (230 * dp).toInt(), width("short", *two, MenuRow("Home") {}).first)
    }

    @Test fun pullingTheDrawerDown() {
        install(*('a'..'h').map { "t.$it" to "App $it" }.toTypedArray())
        launcher { a ->
            val drawer = a.window.decorView.all().filterIsInstance<app.miralauncher.ui.AppDrawer>().single()
            /** Down by [far], as a finger does it, and let go. */
            fun pull(far: Float) {
                val began = android.os.SystemClock.uptimeMillis()
                fun touch(what: Int, y: Float) { android.view.MotionEvent.obtain(began, android.os.SystemClock.uptimeMillis(), what, 300f, 500f + y, 0).let { drawer.dispatchTouchEvent(it); it.recycle() }; shadowOf(android.os.Looper.getMainLooper()).idleFor(20, java.util.concurrent.TimeUnit.MILLISECONDS) }
                touch(android.view.MotionEvent.ACTION_DOWN, 0f); for (i in 1..12) touch(android.view.MotionEvent.ACTION_MOVE, far * i / 12); touch(android.view.MotionEvent.ACTION_UP, far); settle()
            }
            for (follow in listOf(true, false)) {
                app.prefs[P.drawerFollow] = follow
                app.prefs[P.drawerPull] = "SEARCH"; a.openDrawer(); settle(); drawer.clearFocus(); pull(700f)
                assertTrue("stays", drawer.isOpen); assertTrue("searches", drawer.findFocus() is android.widget.EditText); assertEquals("where it was", 0f, drawer.translationY, 0f)
                assertEquals(1f, drawer.alpha, 0f)
                app.prefs[P.drawerPull] = "CLOSE"; pull(900f); assertFalse("closes", drawer.isOpen)
            }
        }
    }

    /** All apps lie on one card, or each on its own, however the drawer shows them. No name is cut off for it, and there is space between two cards. */
    @Test fun appsLieOnOneCardOrOnOneEach() {
        install(*(1..17).map { "t.a$it" to "App $it" }.toTypedArray()); val p = app.prefs
        launcher { a -> val gap = 8 * a.resources.displayMetrics.density; settle()
        val was = listOf(P.drawerCards, P.drawerCardEach, P.drawerStyle, P.drawerCols, P.drawerRows, P.drawerCardColor, P.drawerWidgets, P.drawerTabs).associateWith { p[it] }
        try {
            p[P.drawerCards] = true; p[P.drawerCols] = 5; p[P.drawerRows] = 6; p[P.drawerCardColor] = 0xFFE8D9B0.toInt()
            for (style in listOf("VERTICAL", "HORIZONTAL", "LIST")) for (each in listOf(false, true)) {
                val what = "$style ${if (each) "each" else "one"}"; p[P.drawerStyle] = style; p[P.drawerCardEach] = each; a.rebuild(); settle(); a.openDrawer(); settle(); a.picture("drawer-cards-$what")
                val drawer = a.window.decorView.all().filterIsInstance<app.miralauncher.ui.AppDrawer>().first(); val icons = drawer.all().filterIsInstance<IconView>().filter { it.isShown && it.width > 0 }.toList()
                assertTrue(what, icons.size >= 8); assertEquals(what, if (each) icons.size else 0, icons.count { it.background != null })
                assertEquals("$what, one behind them all", !each, generateSequence(icons[0] as View) { it.parent as? View }.takeWhile { it !== drawer }.any { it !is IconView && it.background is android.graphics.drawable.GradientDrawable })
                val places = icons.map { a.boundsInRoot(it) }; assertTrue("$what, all alike but for a pixel: $places", listOf(places.map { it.width() }, places.map { it.height() }).all { it.max() - it.min() <= 1 })
                if (each) for ((k, r) in places.withIndex()) for (o in places.drop(k + 1)) assertTrue("$what $r $o", o.left - r.right >= gap - 1 || r.left - o.right >= gap - 1 || o.top - r.bottom >= gap - 1 || r.top - o.bottom >= gap - 1)
                a.closeDrawer(); settle()
            }
            // What is written on the widgets tab can be read on a light card in a dark drawer.
            p[P.drawerStyle] = "VERTICAL"; p[P.drawerWidgets] = true; p[P.drawerTabs] = true; p[P.drawerColor] = 0xFF101114.toInt(); p[P.drawerCardColor] = -1
            for ((each, ink) in listOf(false to Look.textOn(-1), true to Look.textOn(0xFF101114.toInt()))) {
                p[P.drawerCardEach] = each; a.rebuild(); settle(); a.openDrawer(); settle()
                val list = a.window.decorView.all().filterIsInstance<app.miralauncher.ui.WidgetList>().first(); val names = list.all().filterIsInstance<TextView>().filter { it.text.isNotBlank() }.toList()
                if (names.isNotEmpty()) assertTrue("$each ${names.map { it.text }}", names.any { it.currentTextColor or 0xFF000000.toInt() == ink }); a.closeDrawer(); settle()
            }
        } finally { @Suppress("UNCHECKED_CAST") was.forEach { (k, v) -> p[k as Pref<Any>] = v as Any }; p.sp.edit().remove(P.drawerColor.key).apply() }
        }
    }

    @Test fun aDrawerFolderCanHaveAnIconOfItsOwn() {
        install("t.a" to "Aa", "t.b" to "Bb")
        app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a")))); app.store.save(Group(2, "Shops", GroupType.FOLDER, 2, apps = listOf(key("t.b"), Group.ref(1))))
        app.store.save(Item(type = ItemType.FOLDER, title = "Money", link = -1, x = 1f, y = 1f))
        launcher { a ->
            fun middle(name: String) = a.icon(name).icon?.let { it.getPixel(it.width / 2, it.height / 2) }
            fun edit() { a.openDrawer(); settle(); a.icon("Money").performLongClick(); settle(); assertFalse("no longer in the menu", "Folders" in a.texts()); a.press(R.string.edit) }
            fun pick(b: ByteArray?) {
                ShadowDialog.getLatestDialog().window!!.decorView.findViewById<View>(R.id.edit_icon).performClick(); settle()
                shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, android.content.Intent().putExtra(PickerActivity.RESULT_ICON, b)); settle()
            }
            assertNull("a preview at first", middle("Money"))
            edit(); ShadowDialog.getLatestDialog().window!!.decorView.picture("edit-drawer-folder"); pick(png(android.graphics.Color.RED)); ok()
            assertEquals(android.graphics.Color.RED, middle("Money")); a.picture("folder-own-icon")
            a.closeDrawer(); settle(); assertEquals("wherever it is shown", android.graphics.Color.RED, middle("Money"))
            // Kept, and in backups.
            val out = java.io.ByteArrayOutputStream(); MiraBackup.write(app.store.snapshot(app.prefs), out)
            assertNotNull(MiraBackup.readAny(app, out.toByteArray().inputStream()).snapshot.groups.first { it.id == 1L }.icon)
            Store(app).run { assertNotNull(groups.first { it.id == 1L }.icon); close() }
            edit(); pick(null); ok(); assertNull("back to a preview", middle("Money")); assertNull(app.store.groups.first { it.id == 1L }.icon)
            // What was entered is kept on the way to what is inside.
            edit(); ShadowDialog.getLatestDialog().window!!.decorView.findViewById<EditText>(R.id.edit_name).setText("Coins"); row(a, R.string.folder_contents)
            assertEquals("Coins", app.store.groups.first { it.id == 1L }.title); assertEquals(GroupsActivity::class.java.name, shadowOf(a).nextStartedActivity.component!!.className)
        }
    }

    private fun top() = ShadowDialog.getLatestDialog().window!!.decorView
    private fun words(v: View) = v.all().filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }.toList()

    /** A folder that is missing in the list can be made there, and what is being edited goes into it. */
    @Test fun aFolderIsMadeWhereItIsNeeded() {
        install("t.a" to "Aa", "t.b" to "Bb"); app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.b"))))
        launcher { a ->
            fun edit(name: String) { a.openDrawer(); settle(); a.icon(name).performLongClick(); settle(); a.press(R.string.edit); toGroups(a) }
            fun make(name: String, tab: Boolean) { top().findViewById<View>(R.id.group_new).performClick(); settle(); top().picture("new-group"); top().findViewById<EditText>(R.id.edit_name).setText(name); if (tab) row(a, R.string.a_tab); ok() }
            edit("Aa"); val list = top(); make("Bills", false); list.picture("group-made"); assertSame("back at the list", list, a.card!!.window!!.decorView)
            assertEquals("its apps leave the main list, as with every new folder", mapOf("Apps" to false, "Bills" to true, "Money" to false), list.all().filterIsInstance<ListView>().first().ticks())
            assertEquals("not before it is confirmed", listOf("Money"), app.store.groups.map { it.title })
            (a.card as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle()
            app.store.groups.first { it.title == "Bills" }.let { g -> assertTrue(g.id > 0); assertEquals(listOf(key("t.a")), g.apps); assertEquals(GroupType.FOLDER, g.type) }
            (a.card as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle(); assertTrue("${a.labels()}", "Bills" in a.labels() && "Aa" !in a.labels())
            // A tab, and a folder in it.
            edit("Bills"); make("Home", true); (a.card as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle()
            app.store.groups.first { it.title == "Home" }.let { g -> assertEquals(GroupType.TAB, g.type); assertEquals(listOf(app.store.groups.first { it.title == "Bills" }.ref), g.apps) }
            (a.card as android.app.AlertDialog).cancel(); settle()
            edit("Bb"); make("Nothing", false); (a.card as android.app.AlertDialog).cancel(); settle(); assertTrue("not wanted after all", app.store.groups.none { it.title == "Nothing" })
        }
    }

    /** Folders with the same name can be told apart where one is chosen. */
    @Test fun foldersWithTheSameNameSayWhereTheyAre() {
        install("t.a" to "Aa"); fun put(id: Long, name: String, type: GroupType = GroupType.FOLDER, vararg inside: Long) = app.store.save(Group(id, name, type, id.toInt(), apps = listOf(key("t.a")) + inside.map(Group::ref)))
        put(1, "Utilities"); put(2, "utilities"); put(3, "Utilities"); put(4, "Utilities"); put(5, "Games", GroupType.FOLDER, 2, 3); put(6, "Work", GroupType.TAB, 3); put(7, "Lonely"); app.putInMain(app.store.groups.first { it.id == 4L }, false)
        fun name(id: Long) = GroupPicker.name(app, app.store.groups.first { it.id == id })
        assertEquals(listOf("Utilities", "utilities (Games)", "Utilities (Work, Games)", "Utilities (Not in the main list)", "Games", "Work", "Lonely"), (1L..7L).map(::name))
        launcher { a -> a.openDrawer(); settle(); a.icon("Aa").performLongClick(); settle(); a.press(R.string.edit); toGroups(a); top().picture("same-names")
            assertTrue("${dialogList().ticks()}", "utilities (Games)" in dialogList().ticks()); assertTrue("not in the drawer itself", a.labels().none { "(" in it }) }
        androidx.test.core.app.ActivityScenario.launch(GroupsActivity::class.java).use { s -> s.onActivity { a -> settle(); a.picture("groups-same-names"); assertTrue("utilities (Games)" in a.texts()) } }
    }

    /** One card turns into the next and back, over one shade. What is behind them is only drawn anew once they have gone. */
    @Test fun oneCardTurnsIntoAnother() {
        install("t.a" to "Aa", "t.b" to "Bb"); app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.b"))))
        app.store.save(Item(title = "Aa", target = app.apps[key("t.a")]!!.target))
        launcher { a ->
            val dim = android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND; val icon = a.icon("Aa")
            icon.performLongClick(); settle(); a.press(R.string.edit); val edit = a.card!!; assertTrue(edit.window!!.attributes.flags and dim != 0); assertEquals(1f, edit.window!!.decorView.alpha, 0f)
            toGroups(a); val list = a.card!!; assertNotSame(edit, list); assertEquals("one shade is enough", 0, list.window!!.attributes.flags and dim); assertEquals("gone while the other is there", 0f, edit.window!!.decorView.alpha, 0f)
            dialogList().tap("Money"); ok(); assertSame(edit, a.card); assertTrue(edit.isShowing); assertEquals("and back", 1f, edit.window!!.decorView.alpha, 0f)
            assertEquals("done", 2, app.store.groups.first { it.id == 1L }.apps.size); assertSame("nothing moves behind it", icon, a.icon("Aa"))
            edit.cancel(); settle(); assertNull(a.card); assertNotSame("now it does", icon, a.icon("Aa"))
        }
    }

    /** The card goes at once. What takes long comes after that, and is only as much as it has to be. */
    @Test fun doneDoesNotKeepTheUserWaiting() {
        install("t.a" to "Aa", "t.b" to "Bb")
        launcher { a ->
            val other = app.apps[key("t.b")]!!; a.openDrawer(); settle(); a.icon("Aa").performLongClick(); settle(); a.press(R.string.edit)
            val d = a.card as android.app.AlertDialog; var gone: Boolean? = null; top().findViewById<EditText>(R.id.edit_name).setText("Zz")
            val seen = { if (gone == null) gone = !d.isShowing }; app.editListeners += seen
            d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle(); app.editListeners -= seen
            assertEquals("gone before anything is done", true, gone); assertTrue("${a.labels()}", "Zz" in a.labels() && "Aa" !in a.labels()); assertEquals("in its new place", listOf("Bb", "Zz"), app.apps.all.map { it.label })
            assertSame("no other app was read again", other, app.apps[key("t.b")])
        }
    }

    @Test fun aFolderIsEditedOnACard() {
        install("t.a" to "Aa", "t.b" to "Bb"); app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a"), key("t.b")))); app.store.save(Group(2, "Shops", GroupType.FOLDER, 2, hideFromAll = true, apps = listOf(key("t.b"), Group.ref(1))))
        fun page(id: Long, f: (GroupsActivity, androidx.appcompat.app.AlertDialog) -> Unit) = androidx.test.core.app.ActivityScenario.launch<GroupsActivity>(Intent(app, GroupsActivity::class.java).putExtra(GroupsActivity.EXTRA_GROUP, id)).use { s -> s.onActivity { a -> settle(); f(a, ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog) } }
        page(2) { a, d ->
            val v = d.window!!.decorView; v.picture("folder-card"); assertTrue("${words(v)}", words(v).containsAll(listOf("1 app", "1 folder", a.getString(R.string.show_in_main), a.getString(R.string.hide_from_main))))
            val (main, hides) = v.all().filterIsInstance<android.widget.CompoundButton>().toList(); assertTrue(main.isChecked && hides.isChecked); hides.performClick(); v.findViewById<EditText>(R.id.edit_name).setText("Markets")
            v.findViewById<View>(R.id.edit_icon).performClick(); settle(); shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_ICON, png(android.graphics.Color.RED))); settle()
            d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle(); app.store.groups.first { it.id == 2L }.let { g -> assertEquals("Markets", g.title); assertFalse(g.hideFromAll); assertNotNull(g.icon); assertEquals(2, g.apps.size) }
        }
        page(1) { _, d -> d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick(); settle(); assertEquals(2, app.store.groups.size) }
        // Whatever showed it has it back as well.
        app.store.save(Item(type = ItemType.FOLDER, title = "Money", link = -1, x = 1f, y = 1f)); app.putInMain(app.store.groups.first { it.id == 1L }, false)
        page(1) { a, d -> d.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).performClick(); settle(); a.picture("folder-removed"); assertEquals(listOf("Markets"), app.store.groups.map { it.title }); assertTrue(app.store.items.isEmpty())
            a.press(R.string.undo); assertEquals(listOf("Money", "Markets"), app.store.groups.map { it.title }); assertEquals(1, app.store.items.size); assertTrue(Group.ref(1) in app.store.groups[1].apps); assertFalse(app.inMain(app.store.groups[0])); assertTrue("Money" in a.texts()); assertNull(a.findViewById<View>(R.id.undo_bar)) }
    }

    @Test fun olderDataTakesIconsForDrawerFolders() {
        val name = "older.db"; app.deleteDatabase(name)
        Store(app, name).run { save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf("a/b#-1"))); close() }
        app.openOrCreateDatabase(name, 0, null).use { d ->
            d.execSQL("CREATE TABLE old (id INTEGER PRIMARY KEY, title TEXT NOT NULL, type TEXT NOT NULL, ord INTEGER NOT NULL, hideFromAll INTEGER NOT NULL, apps TEXT NOT NULL)")
            d.execSQL("INSERT INTO old SELECT id, title, type, ord, hideFromAll, apps FROM groups"); d.execSQL("DROP TABLE groups"); d.execSQL("ALTER TABLE old RENAME TO groups"); val had = d.rawQuery("SELECT * FROM items", null).use { it.columnNames.toList() - "side" - "look" }; d.execSQL("CREATE TABLE things AS SELECT ${had.joinToString()} FROM items"); d.execSQL("DROP TABLE items"); d.execSQL("ALTER TABLE things RENAME TO items"); d.version = 1
        }
        val s = Store(app, name); val g = s.groups.single(); assertEquals("Money", g.title); assertEquals(listOf("a/b#-1"), g.apps); assertNull(g.icon)
        g.icon = byteArrayOf(1); s.save(g); s.close(); Store(app, name).run { assertArrayEquals(byteArrayOf(1), groups.single().icon); close() }
    }

    @Test fun searchKnowsBothNamesAndShowsTheOriginal() {
        install("t.fox" to "Firefox", "t.maps" to "Maps")
        app.store.setOverride(AppOverride(key("t.fox"), "Internet", null)); app.apps.reload()
        assertEquals("Internet", app.apps[key("t.fox")]!!.label)
        for (q in listOf("firef", "inter")) assertEquals(q, listOf("t.fox"), Match.apps(app.apps.searchable(), q).map { it.component.packageName })
        launcher { a ->
            a.openSearch(); settle()
            for (q in listOf("firefox", "internet")) {
                a.shown().filterIsInstance<EditText>().first().setText(q); settle(); a.picture("search-$q")
                assertTrue("$q: ${a.labels()}", "Firefox" in a.labels() && "Internet" !in a.labels())
            }
        }
    }

    @Test fun aFoldersNameGoesAboveOrBelowItsIcons() {
        install("t.a" to "Aa")
        app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a"))))
        launcher { a ->
            assertEquals("BOTTOM", app.prefs[P.folderTitleAt])
            for (at in listOf("BOTTOM", "TOP")) {
                app.prefs[P.folderTitleAt] = at; a.openDrawer(); settle(); a.icon("Money").performClick(); settle(); a.picture("folder-name-$at")
                fun y(v: View) = IntArray(2).also(v::getLocationInWindow)[1]
                val w = a.shown().filterIsInstance<FolderWindow>().single(); val name = w.all().filterIsInstance<EditText>().single(); val icon = w.all().filterIsInstance<IconView>().single()
                assertEquals(at, at == "BOTTOM", y(name) >= y(icon) + icon.height); assertTrue("the menu goes along", kotlin.math.abs(y(w.findViewById(R.id.folder_menu)) - y(name)) < name.height)
                a.closeFolders(); settle()
            }
        }
    }

    @Test fun foldersOpenAndCloseInEveryWay() {
        install("t.a" to "Aa")
        app.store.save(Group(1, "Bits", GroupType.FOLDER, 1, apps = listOf(key("t.a"))))
        launcher { a ->
            fun open() = a.shown().filterIsInstance<FolderWindow>()
            for (kind in listOf("ZOOM", "POP", "CIRCLE", "FADE", "SLIDE", "UNFOLD", "FLIP", "NONE")) {
                app.prefs[P.folderAnimation] = kind; a.openDrawer(); settle(); a.icon("Bits").performClick(); settle()
                val w = open().single(); val panel = (w.all().filterIsInstance<IconView>().single().parent.parent.parent as View)
                assertEquals(kind, listOf(1f, 1f, 1f, 0f), listOf(w.alpha, panel.scaleX, panel.scaleY, panel.rotationY))
                a.closeFolders(); settle(); assertEquals("$kind is gone", 0, open().size)
                // Closed while it is still opening.
                a.icon("Bits").performClick(); a.closeFolders(); settle(); assertEquals("$kind, cut short", 0, open().size)
            }
        }
    }

    @Test fun iconsHopTheWayTheyAreSwiped() {
        for (speed in listOf(100, 0)) {
            app.prefs[P.animSpeed] = speed
            var done = 0
            val v = IconView(app, CellStyle(app, app.prefs, P.desktopCell)).apply { onSwipeUp = { done++ }; layout(0, 0, 200, 260) }
            fun touch(what: Int, y: Float) = android.view.MotionEvent.obtain(0, 0, what, 100f, y, 0).let { v.dispatchTouchEvent(it); it.recycle() }
            touch(android.view.MotionEvent.ACTION_DOWN, 200f); touch(android.view.MotionEvent.ACTION_MOVE, 60f); touch(android.view.MotionEvent.ACTION_MOVE, 20f); touch(android.view.MotionEvent.ACTION_UP, 20f)
            settle(); assertEquals("once, at speed $speed", 1, done)
        }
        app.prefs[P.animSpeed] = P.animSpeed.default
    }

    @Test fun aLongNameDoesNotWidenAFolder() {
        install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc")
        val all = listOf(key("t.a"), key("t.b"), key("t.c"))
        app.store.save(Group(1, "Bits", GroupType.FOLDER, 1, apps = all)); app.store.save(Group(2, "Composition Tricks", GroupType.FOLDER, 2, apps = all))
        launcher { a ->
            val wide = listOf("Bits", "Composition Tricks").map { n ->
                a.openDrawer(); settle(); a.icon(n).performClick(); settle(); a.picture("folder-named-$n")
                val w = a.shown().filterIsInstance<FolderWindow>().single(); val name = w.all().filterIsInstance<EditText>().single()
                assertTrue("all of the name shows", name.paint.measureText(n) <= name.width - name.paddingLeft - name.paddingRight)
                a.shown().filterIsInstance<android.widget.ScrollView>().last().let { (it.parent as View).width }.also { a.closeFolders(); settle() }
            }
            assertTrue("$wide", wide[1] <= wide[0] * 1.12f)
        }
    }

    @Test fun nightModeCoversEverythingAtFirst() {
        assertEquals(if (Support.systemNight) "SYSTEM" else "OFF", P.nightMode.default)
        app.prefs[P.nightMode] = "ALWAYS"; val l = Look(app, app.prefs)
        for ((name, c) in mapOf("drawer" to l.drawer, "folder" to l.folder, "menus" to l.popup, "search bar" to l.searchBar, "search" to l.search)) assertEquals(name, android.graphics.Color.WHITE, Look.textOn(c))
    }

    @Test fun onlyTheInnermostFolderShows() {
        install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc")
        app.store.save(Group(1, "Outer", GroupType.FOLDER, 1, apps = listOf(key("t.a"), Group.ref(2)))); app.store.save(Group(2, "Inner", GroupType.FOLDER, 2, apps = listOf(key("t.b"), key("t.c"))))
        launcher { a ->
            a.openDrawer(); settle(); a.icon("Outer").performClick(); settle(); a.picture("folder-menu"); a.icon("Inner").performClick(); settle(); a.picture("folder-inner")
            fun open() = a.shown().filterIsInstance<FolderWindow>()
            assertEquals(1, open().size); assertTrue("Bb" in a.labels())
            a.findViewById<View>(R.id.folder_menu); a.shown().last { it.id == R.id.folder_menu }.performClick(); settle(); a.picture("folder-menu-open")
            assertTrue("${a.texts()}", listOf(R.string.edit_folder, R.string.show_in_folders).all { a.getString(it) in a.texts() })
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); @Suppress("DEPRECATION") a.onBackPressed(); settle()
            assertEquals("back to the one it is in", 1, open().size); assertTrue("${a.labels()}", "Inner" in a.labels())
        }
    }

    @Test fun theMainTabCanBeTicked() {
        install("t.a" to "Aa", "t.b" to "Bb")
        app.store.save(Group(1, "Money", GroupType.FOLDER, 1, hideFromAll = true)); app.store.save(Group(2, "Open", GroupType.FOLDER, 2, hideFromAll = false))
        launcher { a ->
            fun choose() {
                a.openDrawer(); settle(); a.icon("Aa").performLongClick(); settle()
                a.press(R.string.edit); toGroups(a)
            }
            choose()
            val apps = a.getString(R.string.apps)
            assertEquals(mapOf(apps to true, "Money" to false, "Open" to false), dialogList().ticks()); dialogList().let { it.rootView.picture("choose-groups") }
            dialogList().tap("Open"); assertEquals("a folder that hides nothing", true, dialogList().ticks()[apps])
            dialogList().tap("Money"); assertEquals("the main list lets go", false, dialogList().ticks()[apps])
            dialogList().tap(apps); ok(); a.card!!.cancel(); settle()
            assertTrue("in both, as asked", a.labels().containsAll(listOf("Aa", "Bb", "Money"))); assertTrue(key("t.a") in app.store.groups.first { it.id == 1L }.apps)
            choose(); assertEquals(true, dialogList().ticks()[apps]); dialogList().tap(apps); ok(); a.card!!.cancel(); settle()
            assertFalse("${a.labels()}", "Aa" in a.labels()); assertTrue("not hidden, just elsewhere", app.store.hidden.isEmpty())
        }
    }

    /** The list in the settings goes by name. What order the drawer has its folders in is another matter. */
    @Test fun foldersAreListedByName() {
        install("t.a" to "Aa", "t.m" to "Mm"); val all = listOf("Zoo", "Food", "art")
        for ((i, n) in all.withIndex()) app.store.save(Group(i + 1L, n, GroupType.FOLDER, i + 1, apps = listOf(key("t.a"))))
        app.store.save(Group(4, "Zz", GroupType.TAB, 4)); app.store.save(Group(5, "Aaa", GroupType.TAB, 5))
        fun page(id: Long = -1, then: (Boolean, View?) -> Unit = { _, _ -> }): List<String> { lateinit var names: List<String>
            androidx.test.core.app.ActivityScenario.launch<GroupsActivity>(Intent(app, GroupsActivity::class.java).putExtra(GroupsActivity.EXTRA_GROUP, id)).use { s -> s.onActivity { a -> settle()
                if (id >= 0) top().all().filterIsInstance<TextView>().firstOrNull { it.text == a.getString(R.string.move_earlier) }.let { v -> then(v != null, v?.let { generateSequence<View>(it) { p -> p.parent as? View }.first { p -> p.isClickable } }) }
                settle(); names = a.texts().filter { it in all || it in setOf("Zz", "Aaa") }; a.picture("folders-by-name") } }
            return names
        }
        fun drawer(): List<String> { lateinit var names: List<String>; launcher { a -> a.openDrawer(); settle(); names = a.labels().filter { it in all || it == "Mm" } }; return names }
        val listed = listOf("Zz", "Aaa", "art", "Food", "Zoo")
        assertEquals("tabs as they are in the drawer, folders by name", listed, page()); assertEquals(listOf("Zoo", "Food", "art", "Mm"), drawer())
        assertEquals(listed, page(3) { on, b -> assertTrue(on); b!!.performClick() }); assertEquals("in the drawer it has moved", listOf("Zoo", "art", "Food", "Mm"), drawer())
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().endsWith("art, Food"))
        page(1) { on, _ -> assertFalse("nothing is before the first", on) }
        app.prefs[P.drawerFoldersFirst] = false; page(3) { on, _ -> assertFalse("among the apps it goes by name", on) }; assertEquals(listOf("art", "Food", "Mm", "Zoo"), drawer())
    }

    @Test fun aFolderCanBeHiddenAndShownAgain() {
        install("t.a" to "Aa", "t.b" to "Bb")
        app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a")))); app.store.save(Group(2, "Shops", GroupType.FOLDER, 2, apps = listOf(key("t.b"), Group.ref(1))))
        app.store.save(Group(3, "Tab", GroupType.TAB, 3, apps = listOf(Group.ref(2))))
        launcher { a ->
            fun hold() { a.openDrawer(); settle(); a.icon("Shops").performLongClick(); settle() }
            hold(); a.picture("hold-folder"); a.press(R.string.menu_hide); a.picture("folder-hidden"); assertFalse("Shops" in a.labels())
            a.press(R.string.undo); assertTrue("undone", "Shops" in a.labels())
            hold(); a.press(R.string.menu_hide); assertFalse("Shops" in a.labels())
            assertTrue("what is in it is still found", app.apps.searchable().any { it.label == "Bb" })
            // The other tab still has it, and does not offer to hide it.
            a.shown().filterIsInstance<TextView>().first { it.text == "Tab" }.performClick(); settle(); settle()
            a.icon("Shops").performLongClick(); settle(); assertFalse(a.getString(R.string.menu_hide) in a.texts())
        }
        androidx.test.core.app.ActivityScenario.launch<GroupsActivity>(Intent(app, GroupsActivity::class.java).putExtra(GroupsActivity.EXTRA_GROUP, 2L)).use { s -> s.onActivity { a ->
            settle(); val box = ShadowDialog.getLatestDialog().findViewById<android.widget.CompoundButton>(R.id.in_main); box.rootView.picture("folder-in-main")
            assertFalse(box.isChecked); box.performClick(); (ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle(); a.window.decorView.picture("folders-list")
        } }
        launcher { a -> a.openDrawer(); settle(); assertTrue("back", "Shops" in a.labels()) }
        // Another drawer has other folders under the same numbers.
        app.putInMain(app.store.groups.first { it.id == 2L }, false); val mine = app.store.snapshot(app.prefs)
        app.store.apply(Snapshot(emptyList(), listOf(Group(2, "Other", GroupType.FOLDER, 1, apps = listOf(key("t.a")))), emptySet(), emptyList(), emptyMap()), app.prefs, layout = false, drawer = true, settings = false)
        assertTrue(app.inMain(app.store.groups.first { it.id == 2L }))
        app.store.apply(mine, app.prefs, layout = false, drawer = true, settings = false); assertFalse("a backup knows", app.inMain(app.store.groups.first { it.id == 2L }))
    }

    @Test fun theWallpaperStepsBackBehindTheDrawer() {
        org.junit.Assume.assumeTrue(Zoomer.BUILT)
        install("t.a" to "Aa")
        launcher { a ->
            assertEquals(0f, a.zoom.amount); a.openDrawer(); settle(); settle(); assertEquals(1f, a.zoom.amount)
            a.showHome(.4f); assertEquals("with the finger", .6f, a.zoom.amount, .01f); a.closeDrawer(); settle(); settle(); assertEquals(0f, a.zoom.amount)
            app.prefs[P.wallpaperZoom] = false; a.openDrawer(); settle(); settle(); assertEquals("only if wanted", 0f, a.zoom.amount)
        }
    }

    /** Shadow, line and background go around the menu and its arrow as one, and no shadow is cut off by what is around it. */
    @Test fun theMenuIsOnePiece() {
        install("t.a" to "Aa", "t.b" to "Bb"); app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a"))))
        for (glass in listOf(false, true)) { app.prefs[P.glass] = glass; app.prefs[P.nightMode] = "ALWAYS"; app.prefs[P.drawerColor] = 0xFF6A5A78.toInt()
            launcher { a ->
                a.openDrawer(); settle(); a.icon("Money").performLongClick(); settle(); a.picture("menu-one-$glass")
                val menu = a.shown().filterIsInstance<PopupMenu>().first()
                assertTrue(menu.elevation > 0); assertTrue("nothing in it casts a shadow of its own", menu.all().drop(1).none { it.elevation > 0 })
                a.closePopup(); a.icon("Money").performClick(); settle(); a.picture("folder-one-$glass")
                val f = a.shown().filterIsInstance<FolderWindow>().first(); assertTrue(f.panel.elevation > 0); assertFalse("it may reach under the bars", f.clipToPadding)
            }
        }
    }

    @Test fun aFolderCanAlsoStayInTheMainTab() {
        install("t.a" to "Aa", "t.b" to "Bb")
        app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a")))); app.store.save(Group(2, "Shops", GroupType.FOLDER, 2, apps = listOf(key("t.b"))))
        app.store.save(Group(3, "Tab", GroupType.TAB, 3, apps = listOf(key("t.a"))))
        launcher { a ->
            val apps = a.getString(R.string.apps)
            fun choose() { a.openDrawer(); settle(); a.icon("Shops").performLongClick(); settle(); a.press(R.string.edit); toGroups(a) }
            choose(); assertEquals(mapOf(apps to true, "Tab" to false, "Money" to false), dialogList().ticks()); dialogList().let { it.rootView.picture("folder-in") }
            dialogList().tap("Money"); assertEquals("into a folder, off the main list", false, dialogList().ticks()[apps])
            dialogList().tap(apps); ok(); a.card!!.cancel(); settle(); assertTrue("in both, as asked", "Shops" in a.labels()); assertTrue(Group.ref(2) in app.store.groups.first { it.id == 1L }.apps)
            choose(); assertEquals(mapOf(apps to true, "Tab" to false, "Money" to true), dialogList().ticks())
            dialogList().tap("Money"); dialogList().tap("Tab"); dialogList().tap(apps); ok(); a.card!!.cancel(); settle(); assertFalse("only in the tab", "Shops" in a.labels())
            app.store.groups.first { it.id == 3L }.let { it.apps = it.apps - Group.ref(2); app.store.save(it) }; a.rebuild(); settle()
            assertTrue("never out of reach", "Shops" in a.labels())
        }
    }

    @Test fun theHomeScreenGetsReadyBehindSettings() {
        install("t.a" to "Aa", "t.b" to "Bb")
        app.prefs[P.onboarded] = true
        fun waitFor(what: String, f: () -> Boolean) { var n = 0; while (!f() && n++ < 200) { Thread.sleep(10); settle() }; assertTrue(what, f()) }
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            var home: Any? = null; lateinit var l: LauncherActivity
            s.onActivity { a -> l = a; settle(); home = a.workspace }
            waitFor("drawn ahead at the start") { app.icons.ready }
            s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); settle()
            assertSame("nothing changed, so nothing is built again", home, l.workspace)
            val before = app.icons.of(app.apps.all.first())
            app.prefs[P.iconShape] = "HEXAGON"; assertFalse(app.icons.ready)
            waitFor("drawn while settings are open") { app.icons.ready }; waitFor("built while settings are open") { l.workspace !== home }
            assertNotSame(before, app.icons.of(app.apps.all.first())); home = l.workspace
            s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); settle(); assertSame("ready on coming home", home, l.workspace)
            s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); settle()
            app.prefs[P.iconPack] = "a.pack"; assertFalse("the pack is read first", app.icons.ready)
            waitFor("a pack is read while settings are open") { app.icons.ready }; waitFor("and shown") { l.workspace !== home }
            home = l.workspace; app.apps.reload(); app.changed() // as after an update of an app
            waitFor("built while another app is in use") { l.workspace !== home }; home = l.workspace
            s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); settle(); assertSame("ready on closing it", home, l.workspace)
            fun homeAfter(change: () -> Unit): Boolean { s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); settle(); home = l.workspace; change(); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); return l.workspace !== home }
            assertFalse("an app that was just updated must not hold up coming home", homeAfter { app.changed() })
            settle(); assertNotSame("but shows right after", home, l.workspace)
            assertTrue("what the user changed is there at once", homeAfter { app.prefs[P.desktopCols] = 6 })
        }
    }

    @Test fun whatASwipeDoesCanBeSearched() {
        install("t.a" to "Apple", "t.b" to "Banana")
        for (now in listOf("action:LOCK_SCREEN", "app:t.b/t.b.Main#-1")) androidx.test.core.app.ActivityScenario.launch<PickerActivity>(PickerActivity.target(app, "Swipe up", now)).use { s -> s.onActivity { a ->
            fun list() = a.window.decorView.all().filterIsInstance<ListView>().first()
            fun rows() = list().let { l -> (0 until l.count).map { l.getItemAtPosition(it).toString() } }
            settle(); a.picture("actions-${now.substringBefore(':')}"); assertEquals("Swipe up", a.title)
            assertTrue("${rows()}", rows().containsAll(listOf(a.getString(R.string.actions_phone), a.getString(R.string.action_lock_screen))))
            assertEquals("what is set comes first", if (now.startsWith("app")) "Banana" else a.getString(R.string.action_lock_screen), rows().first())
            val field = a.findViewById<EditText>(R.id.choice_search)
            field.setText("lock"); settle(); a.picture("actions-search"); assertTrue("${rows()}", a.getString(R.string.action_lock_screen) in rows())
            field.setText("zzz"); settle(); assertTrue(rows().isEmpty()); assertTrue(a.getString(R.string.nothing_found) in a.texts())
            field.setText("appl"); settle(); assertEquals("apps turn up as well", listOf("Apple"), rows())
            a.onBackPressedDispatcher.onBackPressed(); settle(); assertTrue("back ends the search first", rows().size > 10 && !a.isFinishing)
            field.setText("appl"); settle(); list().performItemClick(list().getChildAt(0), 0, 0); settle()
            assertTrue(a.isFinishing); assertTrue(shadowOf(a).resultIntent.getStringExtra(PickerActivity.RESULT_TARGET)!!.startsWith("app:t.a/"))
        } }
    }

    @Test fun ticksOutliveASearch() {
        install(*(1..9).map { "t.a$it" to "App $it" }.toTypedArray())
        launcher { a ->
            var got: Set<String>? = null
            Pickers.apps(androidx.appcompat.view.ContextThemeWrapper(a, R.style.Theme_Mira), "Hide", setOf(key("t.a2"))) { got = it }; settle()
            val v = ShadowDialog.getLatestDialog().window!!.decorView; v.picture("apps-search")
            val field = v.findViewById<EditText>(R.id.choice_search); field.setText("app 7"); settle(); assertEquals(1, dialogList().count)
            dialogList().let { it.performItemClick(it.getChildAt(0), 0, 0) }; field.setText(""); settle(); assertEquals(9, dialogList().count)
            (ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).getButton(-1).performClick(); settle()
            assertEquals(setOf(key("t.a2"), key("t.a7")), got)
        }
    }

    @Test fun iconsCanBeSearched() {
        install("t.a" to "Apple", "t.b" to "Banana", "t.c" to "Cherry")
        val i = android.content.Intent(app, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.ICON)
        androidx.test.core.app.ActivityScenario.launch<PickerActivity>(i).use { s ->
            s.onActivity { a ->
                settle(); a.window.decorView.all().filterIsInstance<ListView>().first().let { it.performItemClick(it.getChildAt(2), 2, 2) }; settle()
                assertTrue("${a.texts()}", a.texts().containsAll(listOf("A", "Apple", "B", "Banana", "C", "Cherry")))
                a.press(R.string.search_icons); a.picture("icons-search-open")
                a.shown().filterIsInstance<EditText>().single().setText("ban"); settle(); a.picture("icons-search")
                assertTrue("Banana" in a.texts()); assertFalse("Apple" in a.texts())
                for (up in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) a.dispatchKeyEvent(android.view.KeyEvent(up, android.view.KeyEvent.KEYCODE_BACK))
                settle(); assertTrue("closing the search brings all back: ${a.texts()}", "Apple" in a.texts() && !a.isFinishing)
            }
        }
    }

    @Test fun theOwnSearchAddressShowsOnlyWhenChosen() {
        val i = android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "search")
        for ((engine, there) in listOf("DUCKDUCKGO" to false, "CUSTOM" to true)) {
            app.prefs[P.searchProvider] = engine
            androidx.test.core.app.ActivityScenario.launch<SettingsScreen>(i).use { s -> s.onActivity { a ->
                settle(); val f = a.supportFragmentManager.fragments.filterIsInstance<androidx.preference.PreferenceFragmentCompat>().first()
                assertEquals(engine, there, f.findPreference<androidx.preference.Preference>(P.searchProviderUrl.key) != null)
                val pick = f.findPreference<androidx.preference.ListPreference>(P.searchProvider.key)!!
                if (!there) { pick.onPreferenceChangeListener?.onPreferenceChange(pick, "CUSTOM"); pick.value = "CUSTOM"; settle(); assertNotNull("as soon as it is chosen", f.findPreference<androidx.preference.Preference>(P.searchProviderUrl.key)) }
            } }
        }
    }

    @Test fun appsThatAreNotInstalledOfferToBe() {
        install("t.a" to "Aa")
        val gone = "com.quantum.android/com.quantum.android.Main#-1"
        app.store.save(Group(1, "Learn", GroupType.FOLDER, 1, apps = listOf(key("t.a"), gone, "not a component#-1")))
        launcher { a ->
            a.openDrawer(); settle(); a.icon("Learn").performClick(); settle(); a.picture("missing")
            assertEquals(1, a.labels().count { it == "Quantum" })
            while (shadowOf(a).nextStartedActivity != null) Unit
            a.icon("Quantum").performClick(); settle()
            assertEquals("market://details?id=com.quantum.android", shadowOf(a).nextStartedActivity.dataString)
            app.apps.dismiss("com.quantum.android", true); a.rebuild(); settle(); a.closeFolders(); settle(); a.icon("Learn").performClick(); settle()
            assertFalse("turned down", "Quantum" in a.labels()); assertTrue("Aa" in a.labels())
            assertTrue("the folder still has it, for when it is installed", gone in app.store.groups.first().apps)
        }
    }

    @Test fun backupsNameAppsThatAreNotInstalled() {
        install("t.a" to "Aa")
        val red = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        val png = java.io.ByteArrayOutputStream().also { red.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val f = java.io.File(app.cacheDir, "made-up.db"); f.delete()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            d.execSQL("CREATE TABLE favorites (_id INTEGER, title TEXT, intent TEXT, container INTEGER, screen INTEGER, cellX REAL, cellY REAL, spanX REAL, spanY REAL, itemType INTEGER, icon BLOB)")
            d.execSQL("CREATE TABLE drawer_groups (_id INTEGER, title TEXT, groupType TEXT, tabOrder INTEGER, hideApps INTEGER, flags INTEGER, icon BLOB)")
            d.execSQL("CREATE TABLE appgroups (_id INTEGER, groupId INTEGER, component TEXT)")
            d.execSQL("INSERT INTO drawer_groups VALUES (8, 'Learn', 'FOLDER_APP_GROUP', 1, 0, 0, ?)", arrayOf<Any>(png))
            listOf("t.a" to "Old name", "com.maker.qx7" to "Nice App", "com.maker.other" to null).forEachIndexed { i, (pkg, name) ->
                d.execSQL("INSERT INTO appgroups VALUES ($i, 8, '$pkg/$pkg.Main#-1')")
                if (name != null) d.execSQL("INSERT INTO favorites VALUES ($i, ?, ?, -208, 0, 0, 0, 1, 1, 0, ?)",
                    arrayOf<Any>(name, "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;component=$pkg/.Main;end", png))
            }
        }
        val i = android.content.Intent(app, ImportActivity::class.java).setData(android.net.Uri.fromFile(f))
        androidx.test.core.app.ActivityScenario.launch<ImportActivity>(i).use { s ->
            var tries = 0; var there = false
            while (!there && tries++ < 100) { Thread.sleep(50); s.onActivity { a -> settle(); there = a.getString(R.string.import_button) in a.texts() } }
            s.onActivity { a ->
                val all = a.texts().joinToString("\n"); assertTrue(all, "•  Nice App (Learn)" in all && "com.maker.qx7" !in all); assertTrue("no name to go by: $all", "•  com.maker.other (Learn)" in all)
                a.press(R.string.import_button); settle(); assertNotNull("the folder's icon came along", app.store.groups.first { it.id == 8L }.icon)
            }
        }
        assertEquals("only for apps that are not here", setOf(AppOverride.memory("com.maker.qx7")), app.store.overrides.keys)
        launcher { a ->
            a.openDrawer(); settle(); a.icon("Learn").performClick(); settle(); a.picture("missing-named")
            assertEquals(setOf("Aa", "Nice App", "Other"), a.labels().toSet() intersect setOf("Aa", "Nice App", "Other", "Qx7", "Old name"))
            val b = app.icons.of(Item(target = Launchable.App(android.content.ComponentName("com.maker.qx7", "com.maker.qx7.Main"), -1), title = "Nice App", container = 0))
            assertEquals("the icon from the backup", android.graphics.Color.RED, b.getPixel(b.width / 2, b.height / 2))
            // Six corners instead of the usual shape: the point at the top or side leaves the corner of a square open.
            fun outline(b: android.graphics.Bitmap) = (0 until b.width).map { b.getPixel(it, b.height / 5) ushr 24 > 128 }
            val usual = app.icons.of(Item(target = Launchable.App(android.content.ComponentName("t.a", "t.a.Main"), -1), title = "Aa", container = 0))
            assertNotEquals("told apart by its shape", outline(usual), outline(b))
           
        }
    }

    @Test fun namesFromPackages() {
        for ((p, n) in listOf("com.udemy.android" to "Udemy", "com.duolingo" to "Duolingo", "org.mozilla.fire_fox" to "Fire fox", "au.com.bank.mobile" to "Bank", "com.android" to "Android", "x" to "X"))
            assertEquals(p, n, Names.guess(p))
    }

    /** An app that is in a folder or a tab is only put away. */
    @Test fun hiddenMeansInNoFolderOrTab() {
        install("t.a" to "App lone", "t.b" to "App folder", "t.c" to "App tab", "t.d" to "App deep", "t.e" to "App home", "t.f" to "App seen"); app.apps.reload()
        for (x in "abcde") app.store.setHidden(key("t.$x"), true)
        app.apps.all.forEach { app.store.recordLaunch(it.key) }
        val inner = Group(0, "In", GroupType.FOLDER, 0, apps = listOf(key("t.d"))).also(app.store::save)
        app.store.save(Group(0, "Out", GroupType.FOLDER, 1, apps = listOf(key("t.b"), inner.ref)))
        app.store.save(Group(0, "Tab", GroupType.TAB, 2, apps = listOf(key("t.c"))))
        val home = Item(type = ItemType.FOLDER, title = "Home", container = 1).also(app.store::save)
        app.store.save(Item(target = app.apps[key("t.e")]!!.target, title = "App home", container = home.id))
        fun names(l: List<AppEntry>) = l.map { it.label.removePrefix("App ") }.toSet()
        val put = setOf("folder", "tab", "deep", "home", "seen")
        assertEquals("the setting is on", put + "lone", names(app.apps.searchable()))
        app.prefs[P.searchHidden] = false
        assertEquals(put, names(app.apps.searchable())); for (l in listOf(app.apps.frequent(9), app.apps.recent(9), app.apps.newest(9))) assertEquals(put, names(l))
        assertEquals("the main list stays as it was", setOf("seen"), names(app.apps.visible()))
        app.prefs[P.drawerTabs] = false; assertEquals("no tabs, so it cannot be seen there", put - "tab", names(app.apps.searchable()))
    }

    @Test fun hiddenAppsAreListedByTheirOwnNames() {
        install("t.fox" to "Firefox", "t.maps" to "Maps")
        app.store.setOverride(AppOverride(key("t.fox"), "Zebra", null)); app.apps.reload()
        launcher { a ->
            Pickers.apps(androidx.appcompat.view.ContextThemeWrapper(a, androidx.appcompat.R.style.Theme_AppCompat), "Hide", emptySet(), original = true) {}; settle()
            val list = dialogList(); assertEquals(listOf("Firefox", "Maps"), (0 until list.count).map { list.getItemAtPosition(it) })
        }
    }

    @Test fun editingAnIcon() {
        install("t.fox" to "Firefox", "t.maps" to "Maps")
        app.store.setOverride(AppOverride(key("t.fox"), "Internet", null)); app.apps.reload()
        for (i in 0..9) app.store.save(Group(0, "Folder $i", GroupType.FOLDER, i, apps = if (i == 2) listOf(key("t.fox")) else emptyList()))
        for (night in listOf("OFF", "ALWAYS")) { app.prefs[P.nightMode] = night; launcher { a ->
            a.openDrawer(); settle()
            fun edit() { a.icon("Internet").performLongClick(); settle(); a.press(R.string.edit) }
            fun card() = ShadowDialog.getLatestDialog().window!!.decorView
            fun <T : android.view.View> find(id: Int) = card().findViewById<T>(id)
            edit(); card().picture("edit-$night")
            val name = find<EditText>(R.id.edit_name); val offer = find<android.view.View>(R.id.edit_original)
            assertEquals("Internet", name.text.toString()); assertFalse("only once the name is gone", offer.isShown)
            name.setText(""); settle(); assertTrue(offer.isShown); card().picture("edit-empty-$night")
            find<android.view.View>(R.id.edit_icon).performClick(); settle()
            shadowOf(a).nextStartedActivity.let { assertEquals("the icon opens the picker", PickerActivity::class.java.name, it.component!!.className); assertNotNull("which knows the app", it.getStringExtra(PickerActivity.EXTRA_APP)) }
            offer.performClick(); settle(); assertEquals("Firefox", name.text.toString()); assertFalse(offer.isShown)
            card().all().filterIsInstance<android.widget.TextView>().first { it.text == a.getString(R.string.menu_folders_and_tabs) }.let { v -> generateSequence<android.view.View>(v) { it.parent as? android.view.View }.first { it.isClickable }.performClick() }; settle()
            card().picture("groups-$night"); assertEquals(true, dialogList().ticks()["Folder 2"])
        } }
    }

    /** Whatever is picked is shown in the window as it is going to be, and not only once that is closed. */
    @Test fun aPickedIconIsSeenAtOnce() {
        install("t.a" to "Aa", "t.b" to "Bb"); val key = key("t.a"); val red = png(android.graphics.Color.RED); val gone = Launchable.App(android.content.ComponentName("t.gone", "t.gone.Main"), -1)
        app.store.save(Item(title = "Aa", target = app.apps[key]!!.target)); app.store.save(Item(type = ItemType.FOLDER, title = "Folder", x = 1f)); app.store.save(Item(title = "Bb", target = app.apps[key("t.b")]!!.target, container = app.store.items.last().id))
        app.store.save(Group(1, "Drawer folder", GroupType.FOLDER, 1, apps = listOf(key("t.b")))); app.store.save(Item(title = "Gone", target = gone, icon = png(android.graphics.Color.CYAN), x = 2f))
        val picks = listOf("image" to png(android.graphics.Color.GREEN), "calendar" to Moving.own("calendar-blue").bytes(), "weather" to WeatherIcons.of(app, "sky", null)!!.bytes(), "default" to null)
        fun look(b: android.graphics.Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList()
        fun card() = ShadowDialog.getLatestDialog().window!!.decorView.findViewById<android.view.ViewGroup>(R.id.edit_icon)
        fun seen() = look(((card().getChildAt(0) as android.widget.ImageView).drawable as android.graphics.drawable.BitmapDrawable).bitmap)
        val wrong = ArrayList<String>()
        launcher { a ->
            for (shadow in listOf(false, true)) for ((name, home) in listOf("Aa" to false, "Aa" to true, "Folder" to true, "Drawer folder" to false, "Gone" to true)) for (had in listOf(null, red)) {
                if (shadow && home) continue
                val item = app.store.items.first { it.title == (if (home) name else "Aa") }
                fun edit() { a.icon(name).performLongClick(); settle(); a.press(R.string.edit) }
                fun pick(b: ByteArray?) { card().performClick(); settle(); shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, android.content.Intent().putExtra(PickerActivity.RESULT_ICON, b)); settle() }
                app.prefs[P.iconShadow] = shadow; if (home) a.closeDrawer() else a.openDrawer(); settle()
                for ((kind, b) in picks) {
                    if (name == "Gone") item.icon = had else if (home) { item.icon = had; item.customIcon = had != null } else if (name == "Aa") { app.store.setOverride(AppOverride(key, null, had)); app.apps.reload() } else app.store.groups.first { it.id == 1L }.icon = had
                    app.icons.forgetAll(); a.rebuild(); settle(); val what = "$name $kind, shadow $shadow, home $home, own ${had != null}"
                    edit(); val was = seen(); pick(b); val now = seen(); if ((now == was) != (b == null && had == null)) wrong += "$what: the same as before"
                    (ShadowDialog.getLatestDialog() as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick(); settle(); a.rebuild(); settle()
                    edit(); if (seen() != was) wrong += "$what: not undone"
                    pick(b); ok(); if (name == "Aa" && now != look(a.icon(name).icon!!)) wrong += "$what: another one on the page"
                    edit(); if (seen() != now) wrong += "$what: another one the next time"
                    ShadowDialog.getLatestDialog().dismiss(); settle()
                }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** Duolingo and others change their icon by switching to another start screen. */
    @Test fun whatTheUserChoseOutlivesAnAppsNewIcon() {
        fun k(p: String, c: String) = "$p/$p.$c#-1"
        val red = java.io.ByteArrayOutputStream().also { o -> android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
        app.store.setOverride(AppOverride(k("t.owl", "Sad"), "Languages", red)); app.store.setHidden(k("t.owl", "Sad"), true); repeat(3) { app.store.recordLaunch(k("t.owl", "Sad")) }
        app.store.setOverride(AppOverride(k("t.gone", "Old"), "Gone", null)); app.prefs[P.drawerKeep] = setOf(k("t.owl", "Sad"))
        install("t.owl" to "Duolingo", "t.b" to "Bb"); val key = key("t.owl"); val e = app.apps[key]!!
        assertEquals("Languages", e.label); assertEquals("Duolingo", e.original)
        val b = app.icons.of(e); assertEquals("the icon that was chosen", android.graphics.Color.RED, b.getPixel(b.width / 2, b.height / 2))
        assertTrue(key in app.store.hidden); assertEquals(3, app.store.usage[key]!!.count); assertEquals(setOf(key), app.prefs[P.drawerKeep])
        val again = Store(app); assertEquals("kept for good", setOf(key, k("t.gone", "Old")), again.overrides.keys.toSet()); assertEquals(setOf(key), again.hidden); assertEquals(setOf(key), again.usage.keys)
        // What the user has chosen since then comes first.
        app.store.setOverride(AppOverride(k("t.owl", "Party"), "Older", null)); app.apps.reload(); assertEquals("Languages", app.apps[key]!!.label)
    }

    @Test fun onlyACertainMoveIsFollowed() {
        fun moved(kept: String, before: String, now: String) = AppRepo.moved(kept.chunked(1).toSet(), before.chunked(1).toSet(), now.chunked(1).toSet())
        assertEquals("one start screen", mapOf("a" to "b"), moved("a", "a", "b")); assertEquals("while Mira was not running", mapOf("a" to "b"), moved("a", "", "b"))
        assertEquals("one of two", mapOf("a" to "c"), moved("ab", "ab", "bc")); assertEquals("both at once for a moment", emptyMap<String, String>(), moved("a", "a", "ab"))
        assertEquals("which of them?", emptyMap<String, String>(), moved("a", "ab", "cd")); assertEquals("nothing moved", emptyMap<String, String>(), moved("a", "a", "a"))
    }

    /** A renamed app is found by both names. Which of them search shows is the user's choice. */
    @Test fun searchShowsTheNameTheUserWants() {
        install("t.fox" to "Firefox", "t.b" to "Bb")
        app.store.setOverride(AppOverride(key("t.fox"), "Internet", null)); app.apps.reload()
        for ((original, shown, other) in listOf(Triple(true, "Firefox", "Internet"), Triple(false, "Internet", "Firefox"))) for (cards in listOf(false, true)) {
            app.prefs[P.searchOriginal] = original; app.prefs[P.searchCards] = cards
            launcher { a ->
                for (q in listOf("firef", "intern")) {
                    a.openSearch(q); settle(); val names = a.window.decorView.all().filterIsInstance<IconView>().filter { it.isShown }.map { it.label.toString() }
                    assertTrue("$q, original $original: $names", shown in names); assertFalse("$q, original $original: $names", other in names)
                    if (q == "firef" && !cards) a.picture("search-name-$original"); a.closeSearch(false); settle()
                }
            }
        }
    }

    @Test fun aFolderHasMoreToEdit() {
        install("t.a" to "Aa")
        val f = Item(type = ItemType.FOLDER, title = "Tools", x = 1f, y = 2f); app.store.save(f)
        app.store.save(Item(target = Launchable.App(android.content.ComponentName("t.a", "t.a.Main"), -1), title = "Aa", container = f.id))
        app.prefs[P.glass] = true
        launcher { a ->
            a.icon("Tools").performLongClick(); settle(); a.press(R.string.edit)
            val v = ShadowDialog.getLatestDialog().window!!.decorView; v.picture("edit-folder")
            fun sheet(words: Int) = v.all().filterIsInstance<android.widget.TextView>().first { it.text == a.getString(words) }.let { t -> generateSequence<View>(t) { it.parent as? View }.first { it.clipToOutline } }
            assertSame(sheet(R.string.change_icon), sheet(R.string.menu_folders_and_tabs)); assertSame(sheet(R.string.gesture_swipe_up), sheet(R.string.gesture_swipe_down)); assertNotSame("swipes are apart", sheet(R.string.change_icon), sheet(R.string.gesture_swipe_up))
            v.all().filterIsInstance<android.widget.Switch>().single().performClick(); ok()
            assertTrue(app.store.items.first { it.id == f.id }.swipeToOpen)
        }
    }

    @Test fun turningTheScreenAndBackChangesNothing() {
        install("t.a" to "Aa"); app.store.save(Item(target = Launchable.App(android.content.ComponentName("t.a", "t.a.Main"), -1), title = "Aa", x = 1f, y = 1f))
        launcher { a ->
            val was = a.icon("Aa"); val own = android.content.res.Configuration(a.resources.configuration)
            val side = android.content.res.Configuration(own).apply { screenWidthDp = own.screenHeightDp; screenHeightDp = own.screenWidthDp; orientation = 2 }
            fun turn(c: android.content.res.Configuration) { @Suppress("DEPRECATION") a.resources.updateConfiguration(c, a.resources.displayMetrics); a.onConfigurationChanged(c) }
            turn(side); turn(own); settle(); assertSame("nothing was drawn anew", was, a.icon("Aa"))
            turn(side); settle(); assertNotSame("laid out for the new size", was, a.icon("Aa")); turn(own); settle()
        }
    }

    /** For a layout that was imported before Mira kept what a backup knows about missing apps. */
    @Test fun namesOfMissingAppsCanBeTakenAlone() {
        val key = "jp.co.trains.nrkj/jp.co.trains.Main#-1"; val memory = AppOverride.memory("jp.co.trains.nrkj")
        val f = java.io.File(app.cacheDir, "names.mirabackup")
        f.outputStream().use { MiraBackup.write(Snapshot(emptyList(), emptyList(), emptySet(), listOf(AppOverride(memory, "Train Planner", byteArrayOf(1, 2)), AppOverride(AppOverride.memory("a.stranger"), "Stranger", null)), mapOf(P.desktopCols.key to 9)), it) }
        app.store.save(Group(1, "Japan", GroupType.FOLDER, 1, apps = listOf(key))); app.apps.reload()
        assertEquals("Nrkj", app.store.nameOf("jp.co.trains.nrkj"))
        val cols = app.prefs[P.desktopCols]
        androidx.test.core.app.ActivityScenario.launch<ImportActivity>(android.content.Intent(app, ImportActivity::class.java).setData(android.net.Uri.fromFile(f))).use { s -> s.onActivity { a ->
            val words = app.resources.getQuantityString(R.plurals.import_names_only, 1, 1)
            fun button() = a.window.decorView.all().firstOrNull { (it as? android.widget.TextView)?.text?.toString() == words }
            for (i in 0 until 40) { settle(); if (button() != null) break; Thread.sleep(50) }
            button()!!.performClick(); settle()
        } }
        assertEquals("Train Planner", app.store.nameOf("jp.co.trains.nrkj")); assertNotNull(app.store.overrides[memory]!!.icon)
        assertNull(app.store.overrides[AppOverride.memory("a.stranger")]); assertEquals(cols, app.prefs[P.desktopCols]); assertTrue(app.store.groups.any { it.title == "Japan" })
    }

    @Test fun aDraggedIconIsNoSmallerThanOnTheHomeScreen() {
        TestPhone.install("t.a" to "Aa"); app.prefs[P.iconBounce] = true; app.prefs[P.drawerCell.iconScale] = 60; app.prefs[P.desktopCell.iconScale] = 120
        app.store.save(Item(target = app.apps.all.first { it.label == "Aa" }.target, title = "Aa", x = 1f, y = 2f))
        TestPhone.launcher { a ->
            fun touch(what: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); val e = android.view.MotionEvent.obtain(t, t, what, x, y, 0); a.root.dispatchTouchEvent(e); e.recycle() }
            fun dragged(v: app.miralauncher.ui.IconView): Float {
                val at = IntArray(2).also(v::getLocationInWindow); val x = at[0] + v.width / 2f; val y = at[1] + v.height / 2f
                touch(android.view.MotionEvent.ACTION_DOWN, x, y); v.isPressed = true; settle(); assertTrue(v.performLongClick())
                touch(android.view.MotionEvent.ACTION_MOVE, x, y - 200); assertTrue(a.root.dragging)
                val s = (0 until a.root.childCount).map(a.root::getChildAt).filterIsInstance<android.widget.ImageView>().single(); val b = (s.drawable as android.graphics.drawable.BitmapDrawable).bitmap
                // How wide what can be seen is, along the middle of the icon.
                val row = v.iconBounds().centerY().toInt(); val seen = (0 until b.width).filter { android.graphics.Color.alpha(b.getPixel(it, row)) > 128 }
                touch(android.view.MotionEvent.ACTION_CANCEL, x, y); settle(); return (seen.last() - seen.first()) * s.scaleX
            }
            val home = a.icon("Aa"); val want = home.iconBounds().width() * .9f; val fromHome = dragged(home); assertTrue("from home $fromHome, on it $want", fromHome > want)
            a.openDrawer(); settle(); val fromDrawer = dragged(a.icon("Aa")); assertTrue("from the drawer $fromDrawer, on it $want", fromDrawer > want)
        }
    }

    @Test fun aFolderWithoutANameIsLevelAndSaysWhatIsInIt() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); fun of(l: String) = app.apps.all.first { it.label == l }.target
        app.store.save(Item(target = of("Bb"), title = "Older name", x = 1f, y = 2f)); val f = Item(type = ItemType.FOLDER, x = 2f, y = 2f).also(app.store::save)
        for (l in listOf("Aa", "Bb")) app.store.save(Item(container = f.id, target = of(l), title = l))
        TestPhone.launcher { a ->
            val icons = a.shown().filterIsInstance<app.miralauncher.ui.IconView>(); val folder = icons.first { it.folder != null }
            assertEquals(a.getString(R.string.folder_with, "Aa, Bb"), folder.contentDescription); assertEquals("the app's name, not the one it had", "Bb", a.icon("Bb").label)
            assertEquals("level", a.icon("Bb").iconBounds().top, folder.iconBounds().top, 1f)
        }
    }

    @Test fun searchShowsAsManyRowsAsTheUserWants() {
        TestPhone.install(*(1..40).map { "t.n$it" to "New $it" }.toTypedArray()); app.prefs[P.searchTab] = "NEW"; app.prefs[P.drawerCols] = 4
        for ((rows, apps) in listOf(null to 12, 1 to 4, 5 to 20)) {
            if (rows != null) app.prefs[P.searchTabRows] = rows
            launcher { a -> a.openSearch(); settle(); assertEquals("$rows rows", apps, a.window.decorView.all().filterIsInstance<app.miralauncher.ui.SearchOverlay>().last().all().count { it is IconView }) }
        }
    }

    private fun notified(vararg pkg: String) {
        org.robolectric.util.ReflectionHelpers.setStaticField(BadgeService::class.java, "badges", pkg.associate { "$it#-1" to Badge(1, null) })
        BadgeService.onChange?.invoke(); settle()
    }

    /** Small icons of notifications are white, which cannot be seen on a pale badge. */
    @Test fun theIconOnABadgeStandsOut() {
        install("t.a" to "Aa"); app.prefs[P.badgeStyle] = "DYNAMIC"; app.prefs[P.badgeAutoColor] = false; app.prefs[P.badgeColor] = Color.WHITE
        launcher { a -> a.openDrawer(); settle()
            fun drawn(plain: Boolean): Int {
                org.robolectric.util.ReflectionHelpers.setStaticField(BadgeService::class.java, "badges", mapOf("t.a#-1" to Badge(1, android.graphics.drawable.Icon.createWithBitmap(Bitmap.createBitmap(9, 9, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }), plain = plain)))
                BadgeService.onChange?.invoke(); settle(); val d = a.icon("Aa").badgeIcon!!; return Bitmap.createBitmap(9, 9, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, 9, 9); d.draw(android.graphics.Canvas(it)) }.getPixel(4, 4)
            }
            assertEquals(Look.textOn(Color.WHITE), drawn(true)); assertEquals("a picture keeps its colours", Color.WHITE, drawn(false))
            app.prefs[P.badgeText] = Color.RED; assertEquals(Color.RED, drawn(true))
        }
    }

    /** An icon that is scrolled away for a moment is kept as it is, and hears nothing of notifications meanwhile. */
    @Test fun noBadgeStaysBehind() {
        install(*(0 until 60).map { "t.a$it" to "App %02d".format(it) }.toTypedArray()); app.prefs[P.badgeStyle] = "COUNT"
        launcher { a ->
            val names = (0 until 5).map { "App %02d".format(it) }; val all = Array(5) { "t.a$it" }; fun row() = names.map { a.icon(it) }
            a.openDrawer(); settle(); notified(*all); val before = row(); assertEquals("have a notification", List(5) { 1 }, before.map { it.badge })
            val list = generateSequence(before[0] as View) { it.parent as? View }.filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first()
            // Just far enough for the first row to wait off the screen. A phone reads ahead while a list moves, and keeps a row more for that.
            list.setItemViewCacheSize(7)
            var n = 0; while (before.any { it.isAttachedToWindow } && n++ < 40) { list.scrollBy(0, 20); settle() }
            assertFalse(before.any { it.isAttachedToWindow }); notified(); while (list.canScrollVertically(-1)) { list.scrollBy(0, -20); settle() }
            assertTrue("some were kept", row().any { it in before }); assertEquals("which are gone", List(5) { 0 }, row().map { it.badge })
            notified(*all); assertEquals("hear of the next ones", List(5) { 1 }, row().map { it.badge }); notified(); assertEquals(List(5) { 0 }, row().map { it.badge })
        }
    }

    /** A list makes new icons while it scrolls, and lets go of those it has no use for. If something else held on to them, each look through the drawer would take more memory. */
    @Test fun scrolledIconsAreLetGo() {
        install(*(0 until 200).map { "t.a$it" to "App %03d".format(it) }.toTypedArray())
        launcher { a ->
            val made = ArrayList<java.lang.ref.WeakReference<IconView>>(); fun look() = a.window.decorView.all().filterIsInstance<IconView>().forEach { v -> if (made.none { it.get() === v }) made += java.lang.ref.WeakReference(v) }
            a.openDrawer(); settle(); look()
            fun list() = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first { it.isShown && it.childCount > 0 }
            // It starts at the top each time it is opened, so all icons further down go at once.
            repeat(30) { list().scrollToPosition(150); settle(); look(); a.closeDrawer(); settle(); a.openDrawer(); settle(); look() }
            val here = a.window.decorView.all().count { it is IconView }; var left = 0
            for (i in 0 until 20) { System.gc(); System.runFinalization(); left = made.count { it.get() != null }; if (left < here + 100) break; Thread.sleep(50) }
            assertTrue("${made.size} were made", made.size > here + 400); assertTrue("$left of ${made.size} are still there, with $here on the screen", left < here + 100)
        }
    }

    /** The home screen that goes comes to its end after the next one is there. */
    @Test fun theNextHomeScreenHearsOfNotifications() {
        install("t.a" to "Aa"); app.prefs[P.badgeStyle] = "COUNT"
        app.prefs[P.onboarded] = true; fun home() = org.robolectric.Robolectric.buildActivity(LauncherActivity::class.java).setup().also { settle() }
        val old = home(); val next = home(); old.pause().stop().destroy()
        val a = next.get(); a.openDrawer(); settle(); notified("t.a"); assertEquals(1, a.icon("Aa").badge); notified(); assertEquals(0, a.icon("Aa").badge)
        assertNotNull(app.apps.onInstalled); next.pause().stop().destroy(); assertNull(app.apps.onInstalled); assertNull(BadgeService.onChange)
    }
}
