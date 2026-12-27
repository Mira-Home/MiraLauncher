package app.miralauncher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.Theme
import app.miralauncher.backup.Themes
import app.miralauncher.model.*
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.SetupActivity
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Widgets
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Backing up and restoring the way a user does it: from the button in the settings, through the file, to the home screen and back again. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-port-xhdpi")
class WholeBackupTest {
    private val app get() = TestPhone.app
    private val s get() = app.store
    private val p get() = app.prefs
    private val themes get() = Themes(app)
    private val file by lazy { File(app.cacheDir, "chosen.mirabackup").apply { delete() } }

    private fun target(name: String) = Launchable.App(ComponentName("t.$name", "t.$name.Main"), -1)
    private fun icon(name: String, box: Long = Box.DESKTOP, x: Int = 0, y: Int = 0, page: Int = 0) = Item(title = name, customTitle = true, target = target(name), container = box, screen = page, x = x.toFloat(), y = y.toFloat()).also(s::save)
    private fun folder(name: String, box: Long = Box.DESKTOP, x: Int = 0, y: Int = 0) = Item(type = ItemType.FOLDER, title = name, customTitle = true, container = box, x = x.toFloat(), y = y.toFloat()).also(s::save)

    /** As if Mira had just been installed. */
    @Before fun wipe() {
        s.items.toList().forEach(s::delete); s.groups.toList().forEach(s::delete); s.hidden.toList().forEach { s.setHidden(it, false) }; s.overrides.keys.toList().forEach { s.setOverride(AppOverride(it, null, null)) }
        themes.all().keys.forEach(themes::drop); p.putAll(emptyMap(), clearFirst = true); p[P.onboarded] = true
    }

    /** A phone that has been lived in. */
    private fun furnish() {
        icon("One", x = 1, y = 2); icon("Two", x = 3, y = 4, page = 2); icon("Docked", Box.DOCK, x = 1)
        val f = folder("Outer", x = 2, y = 2); val g = folder("Inner", f.id); icon("Deep", g.id); icon("Deeper", g.id); icon("Shallow", f.id); s.save(Item(type = ItemType.FOLDER, link = g.id, container = Box.DOCK, x = 3f))
        s.save(Item(type = ItemType.SEARCH_BAR, w = 5f)); s.save(Item(type = ItemType.WIDGET, provider = ComponentName("t.w", "t.w.W"), widgetId = 7, x = 0f, y = 5f, w = 2f))
        s.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf("t.bank/t.bank.Main#-1"))); s.save(Group(2, "Work", GroupType.TAB, 2, apps = listOf("t.mail/t.mail.Main#-1", "folder:1")))
        s.setHidden("t.dull/t.dull.Main#-1", true); s.setOverride(AppOverride("t.one/t.one.Main#-1", "Mine", byteArrayOf(9, 8, 7)))
        p[P.desktopRows] = 7; p[P.pageCount] = 3; p[P.dockRadius] = 12; p[P.scrollEffect] = "CUBE"; p[P.drawerKeep] = setOf("folder:1"); p[P.badgeStyle] = "COUNT"
        themes.keep(Theme("Dusk", "me", mapOf(P.dockRadius.key to 3), byteArrayOf(1, 2, 3)))
    }

    private fun bytes(x: ByteArray?) = x?.toList()
    private fun words(all: List<Item>) = all.sortedBy { it.id }.map { i -> i.copy(icon = null, target = null, widgetId = -1).toString() + i.target?.serialize() }
    private fun layout() = listOf(words(s.items), s.items.sortedBy { it.id }.map { bytes(it.icon) })
    private fun drawer() = listOf(s.groups.map { it.copy(icon = null).toString() }, s.hidden.toSet(), s.overrides.values.map { listOf(it.key, it.title, bytes(it.icon)) }.toSet())
    private fun settings(layout: Boolean) = p.snapshot().filterKeys { (it in Store.LAYOUT_KEYS || it in Store.DRAWER_KEYS) == layout && it != P.onboarded.key }
        // One that was never touched, and one that is as it comes, are the same.
        .filter { (k, v) -> P.byKey(k)!!.default != v }
    private fun looks() = themes.all().values.map { listOf(it.id, it.name, it.author, it.first.settings, bytes(it.first.wallpaper)) }
    private fun everything() = listOf(layout(), drawer(), settings(true), settings(false))

    private fun until(what: String, done: () -> Boolean) { for (i in 0 until 200) { settle(); if (done()) return; Thread.sleep(20) }; fail("waited for $what in vain") }

    // ---- The two screens ----------------------------------------------------------------------------------------------

    /** Settings > Backup > Back up, with the [n]th choice, into [to] unless the user backs out. Returns the name it suggests. */
    private fun backUp(n: Int = 0, to: Uri? = Uri.fromFile(file)): String {
        var name = ""
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "backup")).use { it.onActivity { a ->
            settle(); fun every(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) every(it) else listOf(it) }
            every((a.supportFragmentManager.fragments.last() as PreferenceFragmentCompat).preferenceScreen).first { it.title == a.getString(R.string.back_up) }.performClick(); settle()
            val d = ShadowDialog.getLatestDialog() as AlertDialog
            if (n > 0) d.listView.run { performItemClick(getChildAt(n), n, adapter.getItemId(n)) }
            d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle()
            val asked = shadowOf(a).nextStartedActivityForResult.intent; assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.action); name = asked.getStringExtra(Intent.EXTRA_TITLE)!!
            shadowOf(a).receiveResult(asked, if (to == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, to?.let { Intent().setData(it) }); settle()
        } }
        return name
    }

    /** Opens the import screen, picks [f] in Android's own file picker, and waits until it has been read. */
    private fun open(f: File, then: (ImportActivity) -> Unit) = ActivityScenario.launch(ImportActivity::class.java).use { it.onActivity { a -> choose(a, f); then(a) } }
    private fun choose(a: ImportActivity, f: File) {
        settle(); val asked = shadowOf(a).nextStartedActivityForResult.intent; assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.action)
        shadowOf(a).receiveResult(asked, Activity.RESULT_OK, Intent().setData(Uri.fromFile(f)))
        until("the file") { a.getString(R.string.reading) !in a.texts() && a.texts().isNotEmpty() }
    }
    private fun Activity.ticks() = shown().filterIsInstance<CheckBox>()
    /** Restores [f], but not what [without] is part of. */
    private fun restore(f: File = file, without: (Activity) -> List<CheckBox> = { emptyList() }) = ActivityScenario.launch(ImportActivity::class.java).use { s ->
        s.onActivity { a -> choose(a, f); without(a).forEach { it.performClick() }; a.press(R.string.import_button) }
        // Other colours make the screen start anew, so that it can be another one by now.
        s.onActivity { a -> settle(); assertTrue("${a.texts()}", a.getString(R.string.import_done) in a.texts()) }
    }
    private fun undo() = ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_UNDO, true)).use(::goBack)
    /** Another screen may take the place of the one where the button was: with other colours it starts anew. */
    private fun goBack(s: ActivityScenario<ImportActivity>, meanwhile: () -> Unit = {}) {
        s.onActivity { a -> settle(); a.press(R.string.undo_button) }; meanwhile(); var seen = emptyList<String>()
        for (i in 0 until 200) { s.onActivity { a -> settle(); seen = a.texts() }; if (app.getString(R.string.undo_done) in seen) return; Thread.sleep(20) }; fail("waited for the undoing in vain: $seen")
    }

    // ---- All of it ----------------------------------------------------------------------------------------------------

    @Test fun allOfItMovesToANewPhoneAndBack() {
        furnish(); val was = everything(); val dressed = looks()
        assertTrue(Regex("mira-\\d{4}-\\d\\d-\\d\\d\\.mirabackup").matches(backUp())); assertEquals(app.getString(R.string.backup_saved), ShadowToast.getTextOfLatestToast()); assertEquals("backing up changes nothing", was, everything())
        wipe(); icon("New"); p[P.scrollEffect] = "FLIP"; val fresh = everything()
        restore(); assertEquals(was[0], layout()); assertEquals(was[1], drawer()); assertEquals(was[2], settings(true)); assertEquals(was[3], settings(false)); assertEquals(dressed, looks())
        assertEquals("folders in folders, and one in two places", listOf("Deep", "Deeper"), s.folderItems(s.items.first { it.container == Box.DOCK && it.type == ItemType.FOLDER }).map { it.title })
        assertEquals("written down, not just remembered", (was[0] as List<*>)[0], Store(app).run { words(items).also { close() } })
        undo(); assertEquals(fresh, everything())
        restore(); assertEquals("and once more", was, everything())
    }

    /** While [f] runs, Android cannot write Mira's settings, as when the phone is full. */
    private fun unwritable(f: () -> Unit) {
        assertTrue(p.sp.edit().commit()); val xml = File(app.dataDir, "shared_prefs/${Prefs.FILE}.xml"); val was = xml.readText(); val both = listOf(xml, File(xml.path + ".bak"))
        both.forEach { it.delete(); File(it, "in the way").mkdirs() }
        try { f() } finally { both.forEach { it.deleteRecursively() }; xml.writeText(was) }
    }

    @Test fun whatCannotBeStoredChangesNothing() {
        furnish(); val was = everything(); backUp(); wipe(); icon("New"); p[P.scrollEffect] = "FLIP"; val fresh = everything()
        val why = app.getString(R.string.error_not_stored)
        unwritable {
            open(file) { a -> a.press(R.string.import_button); settle(); assertTrue("${a.texts()}", a.getString(R.string.import_failed, why) in a.texts()); assertFalse(a.getString(R.string.import_done) in a.texts()) }
            assertEquals("it is as it was, also on the screen", fresh, everything())
        }
        assertEquals(fresh, everything()); restore(); assertEquals("with room again", was, everything())
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_UNDO, true)).use { s -> unwritable {
            s.onActivity { a -> settle(); a.press(R.string.undo_button); until("the undoing") { a.getString(R.string.undo_failed, why) in a.texts() } }
            assertEquals(was, everything())
        } }
        undo(); assertEquals(fresh, everything())
    }

    /** Taking back what was removed is not about settings, and must work all the same. */
    @Test fun aLayoutAloneNeedsNoSettings() {
        furnish(); val was = everything(); val before = s.snapshot(p).items; s.items.first { it.title == "One" }.let(s::delete)
        unwritable { s.apply(Snapshot(before, s.groups.toList(), emptySet(), emptyList(), emptyMap()), p, layout = true, drawer = false, settings = false); assertEquals(was, everything()) }
    }

    @Test fun theHomeScreenShowsWhatWasRestored() {
        furnish(); backUp(); wipe(); restore()
        TestPhone.launcher { a ->
            val names = a.window.decorView.all().filterIsInstance<IconView>().map { it.label }; assertTrue("$names", names.containsAll(listOf("One", "Two", "Docked", "Outer")))
            assertEquals(3, a.workspace.childCount); assertEquals("CUBE", a.workspace.effect)
            a.openFolder(s.items.first { it.title == "Outer" }, null); settle(); assertTrue(a.shown().filterIsInstance<IconView>().map { it.label }.containsAll(listOf("Inner", "Shallow")))
        }
    }

    @Test fun theSetupOffersIt() {
        furnish(); val was = everything(); backUp(); wipe()
        // What the first start puts on an empty home screen must not stay behind.
        s.save(Item(type = ItemType.SEARCH_BAR, w = 5f)); icon("Phone", Box.DOCK)
        ActivityScenario.launch(SetupActivity::class.java).use { it.onActivity { a ->
            settle(); a.press(R.string.import_backup); val asked = shadowOf(a).nextStartedActivityForResult.intent; assertEquals(ImportActivity::class.java.name, asked.component!!.className); assertTrue(asked.getBooleanExtra(ImportActivity.EXTRA_SETUP, false))
            restore(); shadowOf(a).receiveResult(asked, Activity.RESULT_OK, null); settle(); a.press(R.string.done)
        } }
        assertEquals(was, everything())
    }

    // ---- Parts of it --------------------------------------------------------------------------------------------------

    @Test fun onlyTheLayout() {
        furnish(); val was = everything(); assertTrue(backUp(1).startsWith("mira-layout-")); wipe(); p[P.scrollEffect] = "FLIP"; p[P.dockRadius] = 1; val rest = settings(false)
        open(file) { a -> assertEquals("nothing is offered that is not in it", 3, a.ticks().size) }
        p[P.desktopCols] = 9 // was never touched on the other phone
        restore(); assertEquals(was.take(3), everything().take(3)); assertEquals("the look stays", rest, settings(false)); assertTrue(looks().isEmpty())
    }

    @Test fun onlyTheSettings() {
        furnish(); val was = everything(); val dressed = looks(); assertTrue(backUp(2).startsWith("mira-settings-")); wipe(); icon("Mine", x = 4, y = 4); p[P.desktopRows] = 9; val rest = everything().take(3)
        open(file) { a -> assertEquals(1, a.ticks().size) }
        restore(); assertEquals("things and their grid stay", rest, everything().take(3)); assertEquals(was[3], settings(false)); assertEquals(dressed, looks())
    }

    /** The import screen has a tick for each: home screen, drawer, icons, settings. */
    @Test fun whateverIsNotTickedStays() {
        furnish(); val was = everything(); backUp()
        for (n in 0..3) {
            wipe(); icon("Mine", x = 4, y = 4); s.save(Group(5, "Own", GroupType.FOLDER, 1, apps = listOf("t.own/t.own.Main#-1"))); p[P.scrollEffect] = "FLIP"; p[P.desktopRows] = 9; val mine = everything()
            restore { a -> assertEquals(4, a.ticks().size); listOf(a.ticks()[n]) }
            val now = everything()
            if (n == 0) { assertEquals("layout", listOf("Mine"), s.items.map { it.title }); assertEquals(9, p[P.desktopRows]) } else assertEquals(was[0], now[0])
            if (n == 1) { assertEquals("drawer", (mine[1] as List<*>).take(2), (now[1] as List<*>).take(2)); assertEquals("but its icons", (was[1] as List<*>)[2], (now[1] as List<*>)[2]) } else assertEquals((was[1] as List<*>)[0], (now[1] as List<*>)[0])
            if (n == 2) s.overrides.values.single().let { assertEquals("Mine", it.title); assertNull("icons", it.icon) } else if (n != 1) assertEquals(was[1], now[1])
            assertEquals("settings", if (n == 3) mine[3] else was[3], now[3])
        }
    }

    @Test fun aSharedBackupIsTheSame() {
        furnish(); val was = everything()
        TestPhone.forgetFolders()
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "backup")).use { it.onActivity { a ->
            settle(); ((a.supportFragmentManager.fragments.last() as PreferenceFragmentCompat).preferenceScreen).let { g -> (0 until g.preferenceCount).map(g::getPreference).first { it.title == a.getString(R.string.back_up) }.performClick() }; settle()
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); settle()
            @Suppress("DEPRECATION") val u = shadowOf(a).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
            app.contentResolver.openInputStream(u)!!.use { i -> file.outputStream().use(i::copyTo) }
        } }
        wipe(); restore(); assertEquals(was, everything()); assertEquals("Dusk", looks().single()[1])
    }

    // ---- Widgets ------------------------------------------------------------------------------------------------------

    @Test fun undoingFindsTheWidgetsAgain() {
        furnish(); val host = AppWidgetHost(app, Widgets.HOST_ID); val lost = host.allocateAppWidgetId(); val used = host.allocateAppWidgetId(); val onCard = host.allocateAppWidgetId()
        s.items.first { it.type == ItemType.WIDGET }.let { it.widgetId = used; s.save(it) }; p[P.cards] = Card.write(listOf(Card("c", widget = "t.w/.W", widgetId = onCard)))
        backUp(); restore(); assertEquals("another phone gives widgets other numbers", emptySet<Int>(), s.widgetIds(p))
        if (android.os.Build.VERSION.SDK_INT >= 27) host.appWidgetIds.toSet().let { left -> if (left.isNotEmpty()) assertEquals("those that can still come back are kept", setOf(used, onCard), left - lost); assertFalse(lost in left) }
        undo(); assertEquals(setOf(used, onCard), s.widgetIds(p))
    }

    // ---- The screen itself --------------------------------------------------------------------------------------------

    /** Has whichever screen is there start anew. The scenario can only do that to the one it knew before, and that may just have made way for one in other colours. */
    private fun anew(s: ActivityScenario<ImportActivity>) { s.onActivity { it.recreate() } }

    /** Turning the phone in the middle of it loses nothing, and neither do the new colours that a backup can bring. */
    @Test fun theScreenStartsAnewWhereItWas() {
        furnish(); p[P.drawerColor] = 0xFFF0E0D0.toInt(); p[P.drawerCell.labelColor] = 0xFF101010.toInt(); val was = everything(); backUp(); wipe()
        ActivityScenario.launch(ImportActivity::class.java).use { s ->
            s.onActivity { a -> choose(a, file) }; s.recreate()
            s.onActivity { a -> until("the file, once more") { a.getString(R.string.import_button) in a.texts() }; a.press(R.string.import_button) }
            anew(s); s.onActivity { a -> settle(); assertTrue("${a.texts()}", a.getString(R.string.import_done) in a.texts()); assertEquals(was, everything()) }; goBack(s) { anew(s) }
            anew(s); s.onActivity { a -> settle(); assertTrue("${a.texts()}", a.getString(R.string.undo_done) in a.texts()); assertTrue(s().items.isEmpty()) }
        }
    }
    private fun s() = s

    // ---- When something goes wrong ------------------------------------------------------------------------------------

    @Test fun backingOutChangesNothing() {
        furnish(); val was = everything(); backUp(to = null); assertFalse(file.exists()); assertEquals(was, everything())
        ActivityScenario.launch(ImportActivity::class.java).use { it.onActivity { a -> settle(); shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, Activity.RESULT_CANCELED, null); settle(); assertTrue(a.isFinishing) } }
        assertEquals(was, everything()); assertFalse("nothing to undo", ImportActivity.canUndo(app))
    }

    @Test fun aFullDiskIsReported() {
        furnish(); val u = Uri.parse("content://full.disk/file")
        shadowOf(app.contentResolver).registerOutputStream(u, object : java.io.OutputStream() { override fun write(b: Int): Unit = throw IOException("No space left") })
        backUp(to = u); assertEquals(app.getString(R.string.backup_failed, "No space left"), ShadowToast.getTextOfLatestToast())
    }

    private fun mira(f: (org.json.JSONObject) -> Unit = {}): ByteArray {
        val json = ZipInputStream(java.io.ByteArrayOutputStream().also { MiraBackup.write(s.snapshot(p), it) }.toByteArray().inputStream()).run { nextEntry; org.json.JSONObject(String(readBytes())) }.also(f)
        return java.io.ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("mira.json")); it.write(json.toString().toByteArray()) } }.toByteArray()
    }

    @Test fun aFileThatCannotBeUsedIsTurnedDown() {
        furnish(); val good = mira(); val was = everything()
        val bad = mapOf("cut off" to good.copyOf(good.size / 2), "empty" to byteArrayOf(), "a picture" to byteArrayOf(-119, 80, 78, 71), "words" to "hello".toByteArray(), "from a newer Mira" to mira { it.put("version", 99) },
            "without a layout" to mira { it.remove("items") }, "of an unknown kind" to mira { it.getJSONArray("items").getJSONObject(0).put("type", "SPACESHIP") }, "of an unknown part" to mira { it.put("part", "HALF") })
        for ((what, b) in bad) { file.writeBytes(b); open(file) { a ->
            assertTrue("$what: ${a.texts()}", a.getString(R.string.choose_other_file) in a.texts() && a.getString(R.string.import_button) !in a.texts())
            if (what == "from a newer Mira") assertTrue(a.getString(R.string.error_newer) in a.texts())
        }; assertEquals(what, was, everything()) }
        // The next try works on the same screen.
        file.writeBytes(good); open(File(app.cacheDir, "words").apply { writeText("hello") }) { a ->
            a.press(R.string.choose_other_file); val asked = shadowOf(a).nextStartedActivityForResult.intent; shadowOf(a).receiveResult(asked, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))); until("the second file") { a.getString(R.string.import_button) in a.texts() }
        }
    }

    /** Settings that this version does not know, and types it does not expect, are left out without harm to the rest. */
    @Test fun aStrangeSettingIsSkipped() {
        furnish(); val was = everything(); file.writeBytes(mira { it.getJSONObject("settings").put("from_the_future", 5).put(P.desktopCols.key, "many").put(P.dockShadow.key, 3).put(P.widgetRadius.key, 1.5) }); wipe(); restore()
        assertEquals(was, everything())
    }

    // ---- Files from elsewhere -----------------------------------------------------------------------------------------

    /** Every kind of file goes through the same screen, and everything it leaves behind can be shown, backed up and undone. */
    @Test fun otherLaunchersGoTheSameWay() {
        val nova = BackupTest()
        for ((what, b) in mapOf("a Nova backup" to nova.sampleZip(), "a Nova database" to nova.sampleDatabase(), "Nova's settings" to nova.sampleSettings())) {
            wipe(); icon("Mine"); val mine = everything(); val from = File(app.cacheDir, "nova").apply { writeBytes(b) }; restore(from)
            val got = everything(); assertNotEquals(what, mine, got); if (android.os.Build.VERSION.SDK_INT >= 36) TestPhone.launcher { a -> assertTrue(a.workspace.childCount > 0) }
            val now = everything(); backUp(); wipe(); restore(); assertEquals("$what, as a backup of Mira's own", now, everything())
            restore(from); undo(); assertEquals("$what undone", now, everything())
        }
    }

    // ---- Files from before --------------------------------------------------------------------------------------------

    /** Written by Mira 0.3.0 and never to be changed: whoever has such a file must always be able to use it. */
    @Test fun anOldBackupIsStillGood() {
        val json = javaClass.getResource("/backup-0.3.0.json")!!.readBytes()
        file.outputStream().use { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("mira.json")); it.write(json) } }; restore()
        fun named(n: String) = s.items.single { it.title == n }
        assertEquals(12, s.items.size); assertEquals("0,1.0,2.0,1.0,1.0", named("One").seat.toString()); assertEquals(target("One"), named("One").target); assertEquals(named("Inner").id, s.items.single { it.link > 0 }.link)
        assertEquals(Launchable.Do(Action.APP_DRAWER), named("Swipes").swipeUp); assertEquals("1,2.0,1.0,1.0,1.0", named("Swipes").side.toString()); assertTrue(named("Swipes").customIcon); assertEquals(listOf<Byte>(1, 2, 3), bytes(named("Swipes").icon))
        assertEquals(listOf("Money", "Work"), s.groups.map { it.title }); assertEquals(listOf("t.mail/t.mail.Main#-1", "folder:1"), s.groups[1].apps); assertEquals(setOf("t.dull/t.dull.Main#-1"), s.hidden); assertEquals("Mine", s.overrides.values.single().title)
        assertEquals(listOf(7, 3, 12), listOf(P.desktopRows, P.pageCount, P.dockRadius).map { p[it] }); assertEquals("CUBE", p[P.scrollEffect]); assertEquals(setOf("folder:1"), p[P.drawerKeep]); assertTrue(p[P.dockShadow])
    }

    @Test fun resettingLeavesNoClockHidden() {
        p[P.clockHidden] = true; furnish(); val was = everything()
        unwritable { reset(); assertEquals(app.getString(R.string.error_not_stored), ShadowToast.getTextOfLatestToast()); assertEquals("all or nothing", was, everything()) }
        reset(); assertEquals(app.getString(R.string.settings_reset), ShadowToast.getTextOfLatestToast())
        assertEquals("the layout stays", was.take(3), everything().take(3)); assertTrue(settings(false).isEmpty()); assertTrue("so that it is put back", p[P.clockHidden])
    }
    private fun reset() {
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "backup")).use { it.onActivity { a ->
            settle(); ((a.supportFragmentManager.fragments.last() as PreferenceFragmentCompat).preferenceScreen).let { g -> (0 until g.preferenceCount).map(g::getPreference).first { it.title == a.getString(R.string.reset_settings) }.performClick() }; settle()
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle()
        } }
    }
}
