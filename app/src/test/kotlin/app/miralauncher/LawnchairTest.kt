package app.miralauncher

import android.database.sqlite.SQLiteDatabase
import app.miralauncher.backup.LawnchairBackup
import app.miralauncher.backup.MiraBackup
import app.miralauncher.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A made-up backup, laid out as Lawnchair lays out its own. */
@RunWith(RobolectricTestRunner::class)
class LawnchairTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())

    private fun db(name: String, vararg sql: String): ByteArray {
        val f = File(app.cacheDir, name).apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d -> sql.forEach(d::execSQL) }
        return f.readBytes()
    }
    private fun bytes(f: ByteArrayOutputStream.() -> Unit) = ByteArrayOutputStream().apply(f).toByteArray()
    private fun field(n: Int, b: ByteArray) = bytes { write(n shl 3 or 2); write(b.size); write(b) }
    private fun entry(k: String, v: ByteArray) = field(1, field(1, k.toByteArray()) + field(2, v))
    private fun app(id: Int, pkg: String, box: Int, screen: Int, x: Int, y: Int, rank: Int = 0) =
        "INSERT INTO favorites VALUES($id,'$pkg','#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;component=$pkg/.Main;end',$box,$screen,$x,$y,1,1,0,-1,NULL,0,$rank)"

    private fun backup(store: ByteArray = entry("hidden_apps", field(6, field(1, "t.hid/t.hid.Main#0".toByteArray()))) + entry("drawer_columns", bytes { write(3 shl 3); write(7) }) +
        entry("drawer_icon_size_factor", bytes { write(2 shl 3 or 5); val i = 1.5f.toRawBits(); repeat(4) { write(i shr (8 * it)) } }) + entry("icon_shape", field(5, "squircle".toByteArray())) + entry("sleep_mode", field(5, "odd".toByteArray()))) = bytes {
        ZipOutputStream(this).use { z ->
            fun put(n: String, b: ByteArray) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
            put("info.pb", byteArrayOf(8, 1))
            put("launcher.db", db("l.db", "CREATE TABLE favorites(_id INTEGER PRIMARY KEY,title TEXT,intent TEXT,container INTEGER,screen INTEGER,cellX INTEGER,cellY INTEGER,spanX INTEGER,spanY INTEGER,itemType INTEGER,appWidgetId INTEGER,appWidgetProvider TEXT,profileId INTEGER,rank INTEGER)",
                app(1, "t.one", -100, 0, 2, 3), app(2, "t.dock", -101, 3, 3, 0), "INSERT INTO favorites VALUES(3,'Things',NULL,-100,1,0,1,1,1,2,-1,NULL,0,0)", app(4, "t.b", 3, 0, 1, 0, 1), app(5, "t.a", 3, 0, 0, 0, 0),
                "INSERT INTO favorites VALUES(6,'W',NULL,-100,1,1,2,3,2,4,9,'t.w/t.w.Widget',0,0)"))
            put("com.android.launcher3.prefs.xml", """<map><int name="pref_workspaceColumns" value="6" /><int name="pref_workspaceRows" value="7" /><int name="pref_hotseatColumns" value="4" /><string name="pref_iconPackPackage">a.pack</string>
                <boolean name="pref_infiniteScrolling" value="true" /><string name="pref_launcherTheme">dark</string><string name="pref_appNameMap">{"t.one\/t.one.Main#0":"Uno"}</string><boolean name="pref_recentsActionLens" value="true" /></map>""".toByteArray())
            put("preferences", db("p.db", "CREATE TABLE Folders(id INTEGER PRIMARY KEY,title TEXT,hide INTEGER,rank INTEGER,timestamp INTEGER)", "CREATE TABLE FolderItems(id INTEGER PRIMARY KEY,folderId INTEGER,rank INTEGER,item_info TEXT,timestamp INTEGER)",
                "INSERT INTO Folders VALUES(1,'Work',0,1,0),(2,'Play',0,0,0),(3,'Off',1,2,0)", "INSERT INTO FolderItems VALUES(1,1,1,'t.b/t.b.Main#0',0),(2,1,0,'t.a/t.a.Main#0',0),(3,2,0,'t.one/t.one.Main#0',0)"))
            put("preferences.preferences_pb", store)
            put("wallpaper.png", byteArrayOf(1, 2, 3))
        }
    }

    @Test fun everythingComesAcross() {
        val r = MiraBackup.readAny(app, backup().inputStream()); val s = r.snapshot
        fun at(pkg: String) = s.items.single { (it.target as? Launchable.App)?.component?.packageName == pkg }
        at("t.one").run { assertEquals(Box.DESKTOP, container); assertEquals(2f, x); assertEquals(3f, y) }
        at("t.dock").run { assertEquals(Box.DOCK, container); assertEquals(3f, x); assertEquals("the dock's first page", 0, screen) }
        val f = s.items.single { it.type == ItemType.FOLDER }; assertEquals("Things", f.title)
        assertEquals(listOf("t.a", "t.b"), s.items.filter { it.container == f.id }.sortedBy { it.rank }.map { (it.target as Launchable.App).component.packageName })
        s.items.single { it.type == ItemType.WIDGET }.run { assertEquals("t.w", provider!!.packageName); assertEquals(3f, w) }
        assertEquals(listOf("Play", "Work"), s.groups.map { it.title }); assertEquals(listOf("t.a/t.a.Main#-1", "t.b/t.b.Main#-1"), s.groups[1].apps); assertTrue(s.groups.all { it.hideFromAll })
        assertEquals(setOf("t.hid/t.hid.Main#-1"), s.hidden); assertEquals("Uno", s.overrides.single { it.key == "t.one/t.one.Main#-1" }.title)
        val want = mapOf(P.desktopCols to 6, P.desktopRows to 7, P.dockCols to 4, P.drawerCols to 7, P.drawerCell.iconScale to 150, P.iconPack to "a.pack", P.infiniteScroll to true, P.nightMode to "ALWAYS", P.iconShape to "SQUIRCLE")
        for ((p, v) in want) assertEquals(p.key, v, s.prefs[p.key])
        assertEquals("the rest is listed", setOf("pref_recentsActionLens", "sleep_mode"), r.unmapped.keys)
        assertTrue("other settings stay as they are", r.partial)
    }

    @Test fun damageIsNoticed() {
        val good = entry("a", bytes { write(1 shl 3); write(1) })
        assertEquals(mapOf("a" to true), LawnchairBackup.store(good))
        for (n in 1 until good.size) try { LawnchairBackup.store(good.copyOf(n)) } catch (_: IndexOutOfBoundsException) { }
        try { MiraBackup.readAny(app, backup(byteArrayOf(10, 120, 1)).inputStream()); fail() } catch (_: app.miralauncher.backup.BackupException) { }
        assertNull("something else", LawnchairBackup.read(app, "no".toByteArray()))
    }
}
