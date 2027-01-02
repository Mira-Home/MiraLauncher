package app.miralauncher

import android.content.ComponentName
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.miralauncher.backup.*
import app.miralauncher.model.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun action(name: String, extra: String = "") =
        "#Intent;action=com.teslacoilsw.launcher.ACTION;launchFlags=0x10000000;component=com.teslacoilsw.launcher/.NovaShortcutHandler;S.LAUNCHER_ACTION=$name;${extra}end"

    private fun app(c: String, extra: String = "") =
        "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;launchFlags=0x10200000;${extra}component=$c;end"

    private fun db(more: (SQLiteDatabase) -> Unit = {}): ByteArray {
        val f = File.createTempFile("nova", ".db", ctx.cacheDir)
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            d.execSQL("CREATE TABLE favorites (_id INTEGER PRIMARY KEY,title TEXT,intent TEXT,container INTEGER,screen INTEGER,cellX REAL,cellY REAL,spanX REAL,spanY REAL,itemType INTEGER,appWidgetProvider TEXT,icon BLOB,flingUpIntent TEXT,flingAsTap BOOLEAN DEFAULT false,profileId LONG DEFAULT -1,rank INTEGER,customIconSource TEXT,novaFlags INTEGER DEFAULT 0)")
            d.execSQL("CREATE TABLE workspaceScreens (_id INTEGER,screenRank INTEGER)")
            d.execSQL("CREATE TABLE drawer_groups (_id INTEGER PRIMARY KEY,title TEXT,groupType TEXT,tabOrder INTEGER,hideApps BOOLEAN)")
            d.execSQL("CREATE TABLE appgroups (_id INTEGER PRIMARY KEY,groupId INTEGER,component TEXT)")
            d.execSQL("CREATE TABLE allapps (_id INTEGER PRIMARY KEY,componentName TEXT,profileId LONG,title TEXT,icon BLOB,flags INTEGER,customIconSource TEXT)")
            d.execSQL("CREATE TABLE customIcons (_id INTEGER PRIMARY KEY,icon BLOB)")
            d.execSQL("INSERT INTO workspaceScreens VALUES (7,0),(3,1)")
            fun fav(vararg v: Any?) = d.execSQL("INSERT INTO favorites (_id,title,intent,container,screen,cellX,cellY,spanX,spanY,itemType,appWidgetProvider,flingUpIntent,rank,novaFlags,profileId,customIconSource) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", v)
            fav(1, "Mail", app("a.mail/.Main", "extendedLaunchFlags=0x2;"), -100, 3, 5.5, 6.0, 1.0, 1.0, 0, null, "Drawer$" + action("APP_DRAWER"), 0, 2, -1, "x://settings/customIcons/9")
            fav(2, "Tools", null, -100, 7, 0.0, 0.0, 1.0, 1.0, 2, null, null, 0, 4, -1, null)
            fav(3, "B", app("b.b/.B"), 2, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 1, 0, 10, null)
            fav(4, "A", app("a.a/.A"), 2, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 0, 0, -1, null)
            fav(5, null, null, -100, 7, 0.0, 1.0, 4.0, 2.0, 4, "w.w/.Clock", null, 0, 0, -1, null)
            fav(6, null, null, -100, 7, 0.0, 3.0, 4.0, 1.0, 1001, null, null, 0, 0, -1, null)
            fav(7, "Apps", action("APP_DRAWER"), -101, 0, 2.0, 0.0, 1.0, 1.0, 1, null, null, 0, 0, -1, null)
            fav(8, "Chat", "#Intent;action=android.intent.action.MAIN;category=com.android.launcher3.DEEP_SHORTCUT;package=c.chat;S.shortcut_id=bob;end", -101, 0, 3.0, 0.0, 1.0, 1.0, 6, null, null, 0, 0, -1, null)
            fav(9, "Lost", app("l.l/.L"), 999, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 0, 0, -1, null)
            fav(10, null, null, null, 0, 0.0, 0.0, 1.0, 1.0, -1, null, null, 0, 0, -1, null)
            fav(11, "Z", app("z.z/.Z"), -205, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 0, 0, -1, null)
            // A drawer folder in a drawer folder, two deep, and a home folder in a home folder.
            fav(12, "Puzzles", null, -205, 0, 0.0, 0.0, 1.0, 1.0, 2, null, null, 1, 0, -1, null)
            fav(13, "P", app("p.p/.P"), 12, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 0, 0, -1, null)
            fav(14, "Hard", null, 12, 0, 0.0, 0.0, 1.0, 1.0, 2, null, null, 1, 0, -1, null)
            fav(15, "Z", app("z.z/.Z"), 14, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 0, 0, -1, null)
            fav(16, "Inner", null, 2, 0, 0.0, 0.0, 1.0, 1.0, 2, null, null, 2, 0, -1, null)
            fav(17, "A", app("a.a/.A"), 16, 0, 0.0, 0.0, 1.0, 1.0, 0, null, null, 0, 0, -1, null)
            d.execSQL("INSERT INTO drawer_groups VALUES (1,'Apps','TAB_APPS',0,0),(4,'Work','TAB_APP_GROUP',1,1),(5,'Games','FOLDER_APP_GROUP',-1,1)")
            d.execSQL("INSERT INTO appgroups VALUES (1,-1,'h.h/.Hidden#-1'),(2,4,'a.a/.A#-1')")
            d.execSQL("INSERT INTO allapps VALUES (1,'a.a/.A',-1,'Renamed',NULL,2,NULL)")
            d.execSQL("INSERT INTO customIcons VALUES (9, X'0102')")
            more(d)
        }
        return f.readBytes()
    }

    private val xml = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>
        <string name="desktop_grid">6x5 subgrid</string><int name="desktop_grid_rows" value="4" /><int name="desktop_grid_cols" value="5" />
        <int name="dock_grid_cols" value="5" /><string name="desktop_cellspecs">1.3:true:12.0:#80112233:false:sans-serif:true:false</string>
        <string name="scroll_effect">CUBE</string><string name="gesture_pinch">Prev${'$'}${action("SHOW_PREVIEWS")}</string>
        <string name="gesture_swipe_up">Page${'$'}${action("GOTO_SCREEN", "i.PAGE_NUMBER=2;")}</string>
        <string name="gesture_pinch_out">Odd${'$'}${action("SOMETHING_NEW")}</string>
        <string name="folder_window_config">IMMERSIVE:172:-1:24:true:false:3:4:VERTICAL</string>
        <int name="drawer_background_color" value="-16777216" /><int name="drawer_transparency" value="55" />
        <set name="drawer_menu_action_set"><string>MARKET</string><string>MENU</string></set>
        <string name="after_set">kept</string><int name="preference_version" value="70057" /></map>""".toByteArray()

    private fun zip(vararg e: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> e.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    // For DamagedBackupTest.
    internal fun sampleZip() = zip("nova.db" to db(), "nova.xml" to xml)
    internal fun sampleDatabase() = db()
    internal fun sampleSettings() = xml

    private fun import(b: ByteArray) = MiraBackup.readAny(ctx, ByteArrayInputStream(b))
    private fun ImportResult.item(id: Long) = snapshot.items.first { it.id == id }
    private operator fun <T : Any> ImportResult.get(p: Pref<T>) = snapshot.prefs[p.key]

    @Test fun layout() {
        val r = import(zip("nova.db" to db(), "nova.xml" to xml, "supportDetails.txt" to "x".toByteArray()))
        assertEquals("page order comes from screenRank", 0, r.item(2).screen)
        val mail = r.item(1)
        assertEquals(1, mail.screen); assertEquals(5.5f, mail.x)
        assertEquals("a.mail.Main", (mail.target as Launchable.App).component.className)
        assertEquals(Launchable.Do(Action.APP_DRAWER), mail.swipeUp)
        assertTrue(mail.customTitle && mail.customIcon); assertArrayEquals(byteArrayOf(1, 2), mail.icon)
        assertTrue(r.item(2).swipeToOpen)
        assertEquals(listOf(4L, 3L, 16L), r.snapshot.items.filter { it.container == 2L }.sortedBy { it.rank }.map { it.id })
        assertEquals("work profile kept", 10L, (r.item(3).target as Launchable.App).profile)
        assertEquals("w.w.Clock", r.item(5).provider!!.className)
        assertEquals(ItemType.SEARCH_BAR, r.item(6).type)
        assertEquals(Launchable.Do(Action.APP_DRAWER), r.item(7).target)
        assertEquals("bob", (r.item(8).target as Launchable.Shortcut).id)
        assertTrue(r.snapshot.items.none { it.id in listOf(9L, 10L, 11L) })
        // The 6-row grid holds everything vertically only after growing to 7; columns grow for x = 5.5.
        assertEquals(7, r[P.desktopRows]); assertEquals(7, r[P.desktopCols])
    }

    @Test fun drawer() {
        val s = import(zip("nova.db" to db())).snapshot
        assertEquals(setOf("h.h/h.h.Hidden#-1"), s.hidden)
        assertEquals(listOf("a.a/a.a.A#-1"), s.groups.first { it.type == GroupType.TAB }.apps)
        val games = s.groups.first { it.title == "Games" }; val puzzles = s.groups.first { it.title == "Puzzles" }; val hard = s.groups.first { it.title == "Hard" }
        assertEquals(listOf("z.z/z.z.Z#-1", puzzles.ref), games.apps)
        assertEquals(listOf("p.p/p.p.P#-1", hard.ref), puzzles.apps)
        assertEquals("one app in two folders", listOf("z.z/z.z.Z#-1"), hard.apps)
        assertEquals("only the outer folder is at the top level", listOf(games), GroupTree(s.groups).top())
        assertTrue("nothing is reported lost", s.items.none { it.id in 12L..15L } && s.items.any { it.id == 17L && it.container == 16L })
        assertEquals("Renamed", s.overrides.single { !it.remembered }.title)
    }

    @Test fun drawerFoldersInsideFoldersInEveryLikelyForm() {
        val r = import(zip("nova.db" to db { d ->
            d.execSQL("INSERT INTO drawer_groups VALUES (20,'Money','FOLDER_APP_GROUP',-1,1),(21,'Banks','FOLDER_APP_GROUP',-1,1),(22,'Coins','FOLDER_APP_GROUP',-1,1),(23,'Loans','FOLDER_APP_GROUP',-1,1),(24,'Tax','FOLDER_APP_GROUP',-1,1),(25,'Office','TAB_WORK',9,0)")
            d.execSQL("INSERT INTO appgroups VALUES (30,20,'a.a/.A#-1'),(31,20,'21'),(32,20,'folder:22#-1'),(33,20,'com.teslacoilsw.launcher/.Folder23#-1'),(34,20,'-224'),(35,20,'odd thing'),(36,20,'com.teslacoilsw.launcher/.NovaLauncher#-1')")
        }))
        val g = r.snapshot.groups
        val money = g.first { it.title == "Money" }
        assertEquals(listOf("a.a/a.a.A#-1") + listOf(21L, 22L, 23L, 24L).map(Group::ref) + "com.teslacoilsw.launcher/com.teslacoilsw.launcher.NovaLauncher#-1", money.apps)
        assertEquals("only the outer folders are at the top level", setOf("Games", "Money"), GroupTree(g).top().map { it.title }.toSet())
        assertEquals("what makes no sense is reported", "odd thing", r.unmapped["in drawer folder “Money”"])
        assertTrue("reported where the user can copy it", "odd thing" in (r[P.unmapped] ?: "").toString())
        assertTrue("Mira makes the work tab itself", g.none { it.title == "Office" })
    }

    /** Modelled on a backup made by Nova 9.0.8. */
    @Test fun novaNine() {
        val settings = """<?xml version='1.0'?><map><string name="theme_icon_pack">My Pack:GO:com.example.pack:false</string>
            <string name="adaptive_icon_shape">{SHAPE:{4:SQUIRCLE}:{4:SQUIRCLE}:{4:SQUIRCLE}:{4:SQUIRCLE}:true:{0.0:0.0:0.0:0.0:0.0:0.0:0.0:0.0}}</string>
            <string name="adaptive_icon_reshape">AUTO</string><string name="folder_icon_config">CIRCLE:RADIAL_9:true:#40302:255:true:false</string>
            <string name="night_mode">ALWAYS</string><int name="night_mode_bg_color" value="-15592942" />
            <int name="drawer_background_color" value="-1710091758" /><int name="drawer_transparency" value="128" /><string name="drawer_grid_land">4x9</string>
            <string name="drawer_cellspecs">1.2774454:true:13.0:-1:true::true:false</string><string name="dock_cellspecs">1.1:false:13.0:#40302:true:sans-serif-condensed:true:true</string>
            <boolean name="unread_count" value="true" /><string name="unread_count_provider">NUMERIC</string><string name="unread_count_badge_style">#ffffffff:#f0f44235:#40302:12:8</string>
            <boolean name="drawer_work_tab" value="false" /><string name="drawer_tab_style">CLASSIC</string><string name="user_tier_status_last_tier">x</string></map>""".toByteArray()
        val r = import(zip("nova.xml" to settings, "nova.db" to db { d ->
            d.execSQL("ALTER TABLE drawer_groups ADD COLUMN flags INTEGER")
            d.execSQL("INSERT INTO drawer_groups VALUES (20,'Money','FOLDER_APP_GROUP',3,1,0),(21,'Banks','FOLDER_APP_GROUP',3,0,0),(22,'Tabbed','FOLDER_APP_GROUP',3,0,0),(23,'Play','TAB_APP_GROUP',2,1,0),(24,'Shopping','FOLDER_APP_GROUP',3,1,128),(25,'Office','TAB_WORK_APPS',3,0,0)")
            fun fav(id: Int, component: String, rank: Int) = d.execSQL("INSERT INTO favorites (_id,title,intent,container,screen,spanX,spanY,itemType,profileId,rank) VALUES (?,'x',?,-220,0,1,1,0,-1,?)", arrayOf<Any>(id, app(component), rank))
            fav(70, "z.z/.Z", 2); fav(71, "com.teslacoilsw.launcher/FOLDER%3A-221", 1); fav(72, "a.a/.A", 0)
            d.execSQL("INSERT INTO appgroups VALUES (30,20,'z.z/.Z#-1'),(31,20,'com.teslacoilsw.launcher/FOLDER:-221#-1'),(32,20,'a.a/.A#-1'),(33,-1,'com.teslacoilsw.launcher/FOLDER:-221#-1'),(34,23,'com.teslacoilsw.launcher/FOLDER:-222#-1')")
            d.execSQL("INSERT INTO allapps VALUES (61,'n.n/.N',-1,'Chosen',NULL,0,NULL),(62,'m.m/.M',-1,NULL,NULL,32,NULL)")
        }))
        val g = r.snapshot.groups
        assertEquals("order, with the folder in its place", listOf("a.a/a.a.A#-1", Group.ref(21), "z.z/z.z.Z#-1"), g.first { it.title == "Money" }.apps)
        assertEquals("folders in a tab of their own are not in the main list", setOf("Games", "Money"), GroupTree(g).top().map { it.title }.toSet())
        assertTrue("folders Nova filled by itself, and its work tab, are switched off", g.none { it.title == "Shopping" || it.title == "Office" })
        assertEquals("a hidden folder is not a hidden app", setOf("h.h/h.h.Hidden#-1"), r.snapshot.hidden)
        assertEquals("names are only stored when chosen", "Chosen", r.snapshot.overrides.first { it.key == "n.n/n.n.N#-1" }.title)
        assertTrue("nothing is reported as unsupported", r.notes.size <= 3)
        assertEquals("com.example.pack", r[P.iconPack]); assertEquals("SQUIRCLE", r[P.iconShape]); assertEquals(true, r[P.reshapeLegacy])
        assertEquals("theme colour at night", 0xFF121212.toInt(), r[P.folderIconColor]); assertEquals(0x9A121212.toInt(), r[P.drawerColor])
        assertEquals(-1, r[P.drawerCell.labelColor]); assertEquals(true, r[P.dockCell.matchDesktop]); assertEquals(false, r[P.drawerCell.matchDesktop])
        assertEquals("a number", "COUNT", r[P.badgeStyle]); assertEquals(0xF0F44235.toInt(), r[P.badgeColor]); assertEquals(100, r[P.badgeRadius]); assertEquals(true, r[P.badgeOutline]); assertEquals(false, r[P.drawerWorkTab]); assertEquals("CLASSIC", r[P.drawerTabStyle])
        assertEquals(4, r[P.drawerRowsLand]); assertEquals(9, r[P.drawerColsLand])
        assertTrue(r.unmapped.toString(), r.unmapped.isEmpty())
    }

    @Test fun exportedHomeLayout() {
        val r = import("""{"kind":"home","version":1,"columns":5,"rows":6,"subgrid":true,"pageCount":2,"defaultPage":1,"dockEnabled":true,"dockColumns":5,"dockPages":1,"items":[
            {"placement":{"kind":"desktop","page":1,"x":3,"y":8},"content":{"kind":"app","app":{"component":"a.a/.A","profile":"personal"}}},
            {"placement":{"kind":"dock","page":0,"column":4},"content":{"kind":"app","app":{"component":"b.b/b.b.B","profile":"personal"}}},
            {"placement":{"kind":"desktop","page":0,"x":0,"y":0},"content":{"kind":"something new"}}]}""".toByteArray())
        assertTrue(r.hasLayout); assertTrue("the drawer and settings are not in this file", !r.hasDrawer && !r.hasSettings)
        val (a, b) = r.snapshot.items
        assertEquals(Launchable.App(android.content.ComponentName("a.a", "a.a.A"), -1), a.target); assertEquals(1, a.screen); assertEquals(1.5f, a.x); assertEquals(4f, a.y)
        assertEquals(Box.DOCK, b.container); assertEquals(4f, b.x)
        assertEquals(6, r[P.desktopRows]); assertEquals(true, r[P.subgrid]); assertEquals(1, r[P.defaultPage])
        assertEquals("what is not understood is reported", setOf("home item 3"), r.unmapped.keys)
    }

    @Test fun exportedSettings() {
        val r = import("""{"kind":"preferences","version":1,"values":{"drawer.grid.portrait.rows":9,"drawer.tabs.style":"classic","drawer.tabs.button.search":true,"drawer.tabs.button.menu":false,
            "icons.drawer.size":128,"icons.drawer.label.size":13.0,"icons.drawer.label.font":"condensed","folder.icon.preview":"radial_9","folder.icon.match_window_color":true,
            "dock.background.enabled":false,"lookfeel.colors.day.dock.background":"#3F51B5","lookfeel.colors.night.dock.background":"#3F51B5","lookfeel.colors.day.drawer.opacity":200,"lookfeel.colors.day.drawer.background":"#FFFFFF",
            "lookfeel.colors.night.drawer.opacity":154,"lookfeel.colors.night.drawer.background":"#121212","lookfeel.colors.night.folder.background":"#121212","lookfeel.colors.night.nova_now.background":"palette:22",
            "nightmode.mode":"always","badges.enabled":true,"badges.type":"numeric","novanow.enabled":false,"brand.new":"x"}}""".toByteArray())
        assertTrue(r.hasSettings && r.partial); assertTrue(!r.hasLayout && !r.hasDrawer)
        assertEquals(9, r[P.drawerRows]); assertEquals("CLASSIC", r[P.drawerTabStyle]); assertEquals(setOf("SEARCH"), r[P.drawerMenu])
        assertEquals(128, r[P.drawerCell.iconScale]); assertEquals(13, r[P.drawerCell.labelSize]); assertEquals("sans-serif-condensed", r[P.drawerCell.labelFont])
        assertEquals(0xC8FFFFFF.toInt(), r[P.drawerColor]); assertEquals("at night, the night's colours", 0x9A121212.toInt(), r[P.nightOwn.getValue("DRAWER")]); assertEquals(0, r[P.dockColor]); assertEquals(0xFF121212.toInt(), r[P.nightOwn.getValue("FOLDER_ICON")])
        assertEquals("RADIAL_9", r[P.folderPreview]); assertEquals("ALWAYS", r[P.nightMode]); assertEquals("COUNT", r[P.badgeStyle])
        assertEquals("Nova's own services are left out quietly, the rest is reported", setOf("brand.new"), r.unmapped.keys)
    }

    @Test(expected = BackupException::class) fun otherJson() { import("""{"kind":"playlist"}""".toByteArray()) }

    @Test fun iconsInTwoLayersAreJoined() {
        fun png(f: (Int, Int) -> Int) = ByteArrayOutputStream().also { o ->
            android.graphics.Bitmap.createBitmap(108, 108, android.graphics.Bitmap.Config.ARGB_8888).apply { for (x in 0 until 108) for (y in 0 until 108) setPixel(x, y, f(x, y)) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o)
        }.toByteArray()
        val blue = 0xFF0000FF.toInt(); val white = 0xFFFFFFFF.toInt()
        val r = import(zip("nova.db" to db { d ->
            d.execSQL("ALTER TABLE customIcons ADD COLUMN adaptivefg BLOB")
            d.execSQL("INSERT INTO customIcons VALUES (50, ?, ?)", arrayOf(png { _, _ -> blue }, png { x, y -> if (x in 40..68 && y in 40..68) white else 0 }))
            d.execSQL("INSERT INTO allapps VALUES (50,'c.c/.Calendar',-1,'Calendar',NULL,0,'x://settings/customIcons/50')")
        }))
        val icon = r.snapshot.overrides.first { it.key == "c.c/c.c.Calendar#-1" }.icon!!
        val b = android.graphics.BitmapFactory.decodeByteArray(icon, 0, icon.size)
        assertEquals("foreground", white, b.getPixel(b.width / 2, b.height / 2)); assertEquals("background", blue, b.getPixel(4, 4))
        // 40 of 108 lies 22 into the 72 that are seen: the edge of the foreground tells whether the rest was cut off.
        assertEquals(blue, b.getPixel(b.width * 19 / 72, b.height / 2)); assertEquals(white, b.getPixel(b.width * 25 / 72, b.height / 2))
    }

    /** A name at home that Nova did not mark is an old copy. What the drawer has instead of the app's own name was chosen. */
    @Test fun renamedAppsKeepTheirNamesAndOldCopiesAreNotKept() {
        // The simulated phone has no apps; real ones do. Others can go at any time: Android's keyboard switches its setup screen off soon after the first start.
        val app = App.of(ctx).apps.all.also { assertTrue(it.isEmpty() || it.any { a -> a.component.packageName == ctx.packageName }) }.firstOrNull { it.component.packageName == ctx.packageName } ?: return
        val c = app.component.flattenToString(); val real = app.info.label.toString()
        fun names(home: String, drawer: String, mark: Int = 0): Pair<Boolean, String?> {
            val r = import(zip("nova.db" to db { d ->
                d.execSQL("INSERT INTO allapps VALUES (60,?,-1,?,NULL,0,NULL)", arrayOf(c, drawer))
                d.execSQL("INSERT INTO favorites (_id,title,intent,container,screen,cellX,cellY,spanX,spanY,itemType,profileId,novaFlags) VALUES (60,?,?,-100,7,3,0,1,1,0,-1,?)", arrayOf<Any>(home, app(c), mark))
            }))
            return r.item(60).customTitle to r.snapshot.overrides.firstOrNull { it.key == app.key }?.title
        }
        assertEquals("not renamed", false to null, names(real, real))
        assertEquals("renamed in the drawer, which home follows", false to "Mine", names("Mine", "Mine"))
        assertEquals("an old copy", false to null, names("Mine", real))
        assertEquals("renamed on the home screen alone", true to null, names("Mine", real, 2))
    }

    /** Nova shows folders by name and after the tabs, whatever numbers they have. */
    @Test fun drawerFoldersComeInNovasOrder() {
        val r = import(zip("nova.db" to db { d ->
            d.execSQL("INSERT INTO drawer_groups VALUES (20,'Travel','FOLDER_APP_GROUP',4,0),(21,'bank','FOLDER_APP_GROUP',9,0),(22,'Old ones','FOLDER_APP_GROUP',3,0),(23,'Reading','TAB_APP_GROUP',7,0)")
        }))
        val all = r.snapshot.groups.sortedBy { it.order }.map { it.title }
        assertEquals(listOf("bank", "Old ones", "Travel"), all.filter { it in setOf("bank", "Old ones", "Travel") }); assertTrue("$all", all.indexOf("Reading") < all.indexOf("bank") && all.indexOf("Apps") < all.indexOf("Reading"))
    }

    @Test fun aFolderKeepsItsAppsInTheListWhateverItIsIn() {
        val t = GroupTree(listOf(
            Group(1, "Money", GroupType.FOLDER, hideFromAll = true, apps = listOf("a/a.A#-1", Group.ref(2))),
            Group(2, "Banks", GroupType.FOLDER, hideFromAll = false, apps = listOf("b/b.B#-1", Group.ref(3))),
            Group(3, "Old", GroupType.FOLDER, hideFromAll = true, apps = listOf("c/c.C#-1"))))
        assertEquals(setOf("a/a.A#-1", "c/c.C#-1"), t.hiddenFromMain())
    }

    @Test fun homeScreenHabitsCarryOver() {
        val r = import("""<?xml version='1.0'?><map><boolean name="desktop_lock" value="true" /><boolean name="auto_add_shortcuts" value="true" /><boolean name="google_now_bezel_swipe" value="true" />
            <int name="widget_corner_radius" value="9" /><boolean name="widget_overlap" value="false" /><boolean name="widget_overlap_when_placing" value="true" /></map>""".toByteArray())
        for (p in listOf(P.desktopLock, P.autoAddApps, P.feedAnywhere, P.overlapWidgets)) assertEquals(p.key, true, r[p]); assertEquals(9, r[P.widgetRadius]); assertEquals(emptySet<String>(), r.unmapped.keys)
    }

    @Test fun searchHabitsCarryOver() {
        val r = import("""<?xml version='1.0'?><map><boolean name="search_limit_apps_to_one_row" value="true" /><boolean name="enable_card_view" value="true" />
            <boolean name="drawer_search_keyboard_incognito" value="true" /><boolean name="notification_bar_transparency" value="false" /></map>""".toByteArray())
        for (p in listOf(P.searchOneRow, P.searchCards, P.searchPrivate)) assertEquals(p.key, true, r[p]); assertEquals(false, r[P.statusBarClear]); assertEquals(emptySet<String>(), r.unmapped.keys)
    }

    /** The names and values are those that Nova 8 and 9 wrote when these were changed by hand. */
    @Test fun drawerHabitsAndSideSwipesCarryOver() {
        fun go(what: String) = "#Intent;action=com.teslacoilsw.launcher.ACTION;launchFlags=0x10000000;extendedLaunchFlags=0x4;component=com.teslacoilsw.launcher/.NovaShortcutHandler;S.LAUNCHER_ACTION=$what;end"
        val r = import("""<?xml version='1.0'?><map><boolean name="drawer_predictive_apps" value="true" /><boolean name="drawer_predictive_shortcuts" value="true" />
            <boolean name="drawer_show_keyboard_by_default" value="true" /><boolean name="drawer_user_reset" value="false" />
            <string name="gesture_swipe_left">Page 1${'$'}${go("GOTO_SCREEN;i.PAGE_NUMBER=0")}</string><string name="gesture_swipe_right">Default page${'$'}${go("GOTO_DEFAULT_SCREEN")}</string></map>""".toByteArray())
        for (p in listOf(P.drawerFrequent, P.drawerShortcuts, P.drawerPersistentSearch, P.drawerKeepPosition)) assertEquals(p.key, true, r[p])
        assertEquals(Launchable.Do(Action.GO_TO_PAGE, 1).serialize(), r[P.gestures.getValue(Gesture.SWIPE_LEFT)]); assertEquals(Launchable.Do(Action.DEFAULT_PAGE).serialize(), r[P.gestures.getValue(Gesture.SWIPE_RIGHT)])
        assertEquals(emptySet<String>(), r.unmapped.keys)
    }

    @Test fun barsAndMenuCarryOver() {
        val r = import("""<?xml version='1.0'?><map><boolean name="show_notification_bar" value="false" /><boolean name="navigation_bar_transparency" value="false" /><boolean name="show_undo_bar" value="false" />
            <boolean name="disable_animations" value="true" /><string name="popup_menu_style_config">false:true:7:#ff202020:#40302</string></map>""".toByteArray())
        assertEquals(true, r[P.hideStatusBar]); assertEquals(false, r[P.navBarClear]); assertEquals(false, r[P.undoBar]); assertEquals(0, r[P.animSpeed])
        assertEquals(true, r[P.popupGroup]); assertEquals(7, r[P.popupRadius]); assertEquals(0xFF202020.toInt(), r[P.popupColor]); assertEquals(emptySet<String>(), r.unmapped.keys)
    }

    @Test fun searchSettingsAndNormalValuesCarryOver() {
        val r = import("""<?xml version='1.0'?><map><string name="drawer_search_providers">[[&quot;DDG&quot;],[&quot;PLAY&quot;]]</string><int name="appsearch_background" value="-15592942" />
            <boolean name="branch_search_contacts" value="true" /><boolean name="show_drop_targets" value="true" /><int name="color_palette_mode" value="0" /><string name="notification_bar_hide_clock">DISABLED</string>
            <string name="weather_units">CELSIUS</string><string name="qsb_date_format">MMMMd</string><string name="feed_page">SOMETHING</string></map>""".toByteArray())
        assertEquals("DUCKDUCKGO", r[P.searchProvider]); assertEquals(setOf("STORE"), r[P.searchMore]); assertEquals(0xFF121212.toInt(), r[P.searchColor]); assertEquals(true, r[P.searchContacts])
        assertEquals("Nova searches in a window", true, r[P.searchWindow])
        assertEquals(setOf("feed_page"), r.unmapped.keys)
        val odd = import("<?xml version='1.0'?><map><string name=\"drawer_search_providers\">[[&quot;DDG&quot;],[&quot;ODD&quot;]]</string></map>".toByteArray())
        assertEquals("what is unknown is reported", setOf("drawer_search_providers"), odd.unmapped.keys)
    }

    @Test fun folderIconColours() {
        fun colour(v: String) = import("<?xml version='1.0'?><map><string name=\"folder_icon_config\">$v</string></map>".toByteArray())
        assertEquals(0xB4101010.toInt(), colour("CIRCLE:RADIAL_9:true:#101010:180:true:false")[P.folderIconColor])
        assertEquals(true, colour("CIRCLE:RADIAL_9:true:#101010:180:true:false")[P.folderIconOutline])
        assertEquals(0x80101010.toInt(), colour("CIRCLE:RADIAL_9:true:#80101010:255:false:false")[P.folderIconColor])
        assertEquals(0xFF000000.toInt(), colour("CIRCLE:GRID:true:-16777216:255:false:false")[P.folderIconColor])
        assertEquals("a colour that cannot be read is reported", setOf("folder_icon_config"), colour("CIRCLE:GRID:true:#40302:255:false:false").unmapped.keys)
    }

    @Test fun folderLoopsAreRefusedAndRepaired() {
        val a = Group(1, "A", GroupType.FOLDER, apps = listOf("x#-1", Group.ref(2))); val b = Group(2, "B", GroupType.FOLDER, apps = listOf("x#-1", "y#-1"))
        val t = GroupTree(listOf(a, b))
        assertTrue(t.wouldLoop(2, 1)); assertTrue(t.wouldLoop(1, 1)); assertFalse(t.wouldLoop(1, 2))
        assertEquals(listOf("x#-1", "y#-1"), t.appsIn(1))
        b.apps += Group.ref(1)
        assertEquals("a loop must not hang", setOf(1L, 2L), GroupTree(listOf(a, b)).below(1))
        assertEquals(1, GroupTree.repair(listOf(a, b)))
        assertEquals("something stays reachable", 1, GroupTree(listOf(a, b)).top().size)
    }

    @Test fun homeFoldersNest() {
        val s = Store(ctx, null)
        val outer = Item(type = ItemType.FOLDER, title = "outer").also(s::save); val inner = Item(type = ItemType.FOLDER, container = outer.id, rank = 1).also(s::save)
        val app = Item(container = outer.id).also(s::save); val kids = List(2) { Item(container = inner.id, rank = it).also(s::save) }
        assertTrue(s.wouldLoop(outer, inner)); assertTrue(s.wouldLoop(outer, outer)); assertFalse(s.wouldLoop(inner, outer)); assertFalse(s.wouldLoop(app, inner))
        s.delete(kids[0]); s.tidyFolder(inner)
        assertEquals("the last child moves up one level, not to the desktop", outer.id, kids[1].container)
        s.delete(outer); assertTrue("deleting a folder deletes everything in it", s.items.isEmpty() && app.id != 0L)
    }

    @Test fun oneHomeFolderInManyFolders() {
        val s = Store(ctx, null)
        fun folder(t: String, box: Long = Box.DESKTOP, link: Long = 0) = Item(type = ItemType.FOLDER, title = t, container = box, link = link).also(s::save)
        val a = folder("a"); val b = folder("b"); val shared = folder("shared", a.id); val link = folder("", b.id, shared.id)
        val app = Item(container = shared.id).also(s::save)
        assertEquals("both places show the same contents", listOf(app), s.folderItems(link))
        assertTrue("loops through a link are refused", s.wouldLoop(b, shared)); assertTrue(s.wouldLoop(a, link))
        s.tidyFolder(shared); assertTrue("a shared folder is not dissolved", s.items.any { it === shared })
        val saved = s.snapshot(Prefs(ctx)); val out = ByteArrayOutputStream(); MiraBackup.write(saved, out)
        assertEquals(shared.id, import(out.toByteArray()).item(link.id).link)
        s.delete(a)
        assertEquals("deleting one place keeps the folder in the other", listOf(app), s.folderItems(link))
        assertEquals("shared", link.title); assertEquals(0L, link.link)
        s.delete(b); assertTrue(s.items.isEmpty())
    }

    @Test fun oneDrawerFolderInManyFolders() {
        val x = Group(3, "X", GroupType.FOLDER, apps = listOf("x#-1")); val a = Group(1, "A", GroupType.FOLDER, apps = listOf(x.ref)); val b = Group(2, "B", GroupType.FOLDER, apps = listOf(x.ref))
        assertEquals(0, GroupTree.repair(listOf(a, b, x)))
        assertEquals(listOf(a, b), GroupTree(listOf(a, b, x)).top()); assertEquals(listOf("x#-1"), GroupTree(listOf(a, b, x)).appsIn(2))
        val s = Store(ctx, null); listOf(a, b, x).forEach(s::save)
        Item(type = ItemType.FOLDER, link = -3).also(s::save); s.delete(x)
        assertTrue("home links go with the drawer folder", s.items.isEmpty())
    }

    @Test fun deletingADrawerFolderUnlinksIt() {
        val s = Store(ctx, null)
        val b = Group(0, "B", GroupType.FOLDER).also(s::save); val a = Group(0, "A", GroupType.FOLDER, apps = listOf("x#-1", b.ref)).also(s::save)
        s.delete(b); assertEquals(listOf("x#-1"), a.apps)
    }

    @Test fun settingsAlone() {
        val r = import(xml)
        assertFalse(r.hasLayout)
        assertEquals(6, r[P.desktopRows]); assertEquals(5, r[P.desktopCols]); assertEquals(true, r[P.subgrid])
        assertEquals(130, r[P.desktopCell.iconScale]); assertEquals(0x80112233.toInt(), r[P.desktopCell.labelColor])
        assertEquals(false, r[P.desktopCell.labelShadow]); assertEquals("CUBE", r[P.scrollEffect])
        assertEquals("action:SHOW_PREVIEWS", r[P.gestures.getValue(Gesture.PINCH_IN)])
        assertEquals("action:GO_TO_PAGE:3", r[P.gestures.getValue(Gesture.SWIPE_UP)])
        assertEquals("IMMERSIVE", r[P.folderStyle]); assertEquals(false, r[P.folderTitle])
        assertEquals(0xC8000000.toInt(), r[P.drawerColor])
        assertEquals("unknown things are reported, not dropped", setOf("gesture_pinch_out", "after_set"), r.unmapped.keys)
        assertEquals(setOf("STORE", "MENU"), r[P.drawerMenu])
    }

    @Test fun layoutDatabaseAlone() = assertTrue(import(db()).run { hasLayout && !hasSettings })

    @Test fun oldEntryNames() =
        assertEquals("CUBE", import(zip("databases/launcher.db" to db(), "shared_prefs/com.teslacoilsw.launcher_preferences.xml" to xml))[P.scrollEffect])

    @Test fun badFilesAreRefusedClearly() {
        for (b in listOf("hello".toByteArray(), zip("a.txt" to byteArrayOf(1)), "SQLite format 3\u0000garbage garbage".toByteArray(), byteArrayOf()))
            assertThrows(BackupException::class.java) { import(b) }
    }

    @Test fun ownBackupRoundTripsThroughTheStore() {
        val prefs = Prefs(ctx); val store = Store(ctx, null)
        store.apply(import(zip("nova.db" to db(), "nova.xml" to xml)).snapshot, prefs, layout = true, drawer = true, settings = true)
        val before = store.snapshot(prefs)
        val out = ByteArrayOutputStream(); MiraBackup.write(before, out)
        val after = import(out.toByteArray()).snapshot
        assertEquals(P.all.filter { it.key in Store.LAYOUT_KEYS }.associate { it.key to it.default } + before.prefs, after.prefs); assertEquals(before.hidden, after.hidden); assertEquals(before.groups, after.groups)
        assertEquals(before.items.map { it.toString().replace(Regex("icon=\\[B@\\w+"), "") }, after.items.map { it.toString().replace(Regex("icon=\\[B@\\w+"), "") })
        assertArrayEquals(before.items.first { it.id == 1L }.icon, after.items.first { it.id == 1L }.icon)
    }

    /** Every setting there is, each with a value that is not its usual one. */
    @Suppress("UNCHECKED_CAST") private fun changed(): Map<String, Any> = P.all.associate { p -> p.key to when (val d = p.default) { is Boolean -> !d; is Int -> p.range?.let { r -> if (d + 1 in r) d + 1 else d - 1 } ?: (d xor 5); is Set<*> -> d as Set<String> + "x\ny \u05d0" else -> "$d \"é\n" } } +
        mapOf(P.cards.key to Card.write(listOf(Card("c", widget = "a/.B", widgetId = 9))), P.clockHidden.key to false)

    @Test fun everythingComesBack() {
        val prefs = Prefs(ctx); val store = Store(ctx, null); val pic = byteArrayOf(1, -2, 3)
        prefs.putAll(changed(), clearFirst = true)
        val name = ComponentName("a.b", "a.b.C"); val go = Launchable.Do(Action.GO_TO_PAGE, 3); val app = Launchable.App(name, 10)
        val folder = Item(type = ItemType.FOLDER, title = "f|ü", customTitle = true, icon = pic, customIcon = true, swipeUp = go, swipeDown = app, swipeToOpen = true, sorted = true).also(store::save)
        for (t in listOf(app, go, Launchable.Shortcut("a.b", "id|1", 10, "l|\n", "a.b.D"), Launchable.Launch(android.content.Intent("x").setClassName("a", "b").putExtra("n", 5L).putExtra("s", "ß;="), "w|")))
            store.save(Item(container = folder.id, target = t, title = "t", rank = store.items.size, profile = 10))
        store.save(Item(type = ItemType.WIDGET, provider = name, widgetId = 7, screen = 2, x = 1.5f, y = .5f, w = 2.5f, h = 3f, side = Seat(1, 2f, 1f, 3f, 2f), look = "GLASS")); store.save(Item(type = ItemType.SEARCH_BAR, w = 4f))
        store.save(Item(type = ItemType.FOLDER, link = folder.id, container = Box.DOCK)); store.save(Item(type = ItemType.FOLDER, link = -3, y = 3f))
        for (t in GroupType.entries) store.save(Group(0, "g$t", t, t.ordinal, t.ordinal % 2 == 1, if (t == GroupType.TAB) listOf("a.b/a.b.C#10", "folder:3") else emptyList(), pic, t == GroupType.FOLDER))
        store.setHidden("h/h.I#-1", true); store.setOverride(AppOverride("a.b/a.b.C#10", null, pic)); store.setOverride(AppOverride("o/p#-1", "name", null))
        // Something added to these later has to come back too, so it has to be set here.
        fun <T : Any> covered(all: List<T>, plain: T) = plain.javaClass.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.name.startsWith("$") }.forEach { f -> f.isAccessible = true
            assertTrue("no ${plain.javaClass.simpleName} here has its own ${f.name}", all.any { val v = f.get(it); if (v is ByteArray) true else v != f.get(plain) }) }
        covered(store.items, Item()); covered(store.groups, Group(0, "", GroupType.ALL_APPS)); covered(store.overrides.values.toList(), AppOverride("", null, null))
        fun state() = store.snapshot(prefs).let { s ->
            fun b(x: ByteArray?) = x?.toList()
            fun t(x: Launchable?) = x?.serialize()
            listOf(s.items.sortedBy { it.id }.map { listOf(it.copy(icon = null, target = null, swipeUp = null, swipeDown = null).toString(), b(it.icon), t(it.target), t(it.swipeUp), t(it.swipeDown)) }, s.groups.map { listOf(it.id, it.title, it.type, it.order, it.hideFromAll, it.apps, b(it.icon), it.sorted) },
                s.hidden, s.overrides.sortedBy { it.key }.map { listOf(it.key, it.title, b(it.icon)) }, s.prefs.toSortedMap())
        }
        val was = state()
        val file = ByteArrayOutputStream().also { MiraBackup.write(store.snapshot(prefs), it, here = true) }.toByteArray(); val moved = ByteArrayOutputStream().also { MiraBackup.write(store.snapshot(prefs), it) }.toByteArray()
        fun back(s: Snapshot) { store.items.toList().forEach(store::delete); store.apply(Snapshot(emptyList(), emptyList(), emptySet(), emptyList(), emptyMap()), prefs, layout = true, drawer = true, settings = true); store.apply(s, prefs, layout = true, drawer = true, settings = true) }
        back(MiraBackup.readAny(ctx, file.inputStream(), here = true).snapshot); was.zip(state()).forEach { (a, b) -> assertEquals(a, b) }
        assertEquals(setOf(7, 9), store.widgetIds(prefs))
        back(import(moved).snapshot); assertEquals("widgets have other numbers elsewhere", emptySet<Int>(), store.widgetIds(prefs))
        val numbers = Regex("\"widgetId\\\\?\":-?\\d+")
        assertEquals(was[4].toString().replace(numbers, ""), state()[4].toString().replace(numbers, "")); was.subList(1, 4).zip(state().subList(1, 4)).forEach { (a, b) -> assertEquals(a, b) }
        // What Mira did to the status bar of one phone is no business of another.
        prefs[P.clockHidden] = true; back(import(moved).snapshot); assertTrue(prefs[P.clockHidden])
    }

    @Test fun anImpossibleBackupIsMadePossible() {
        val prefs = Prefs(ctx); val store = Store(ctx, null)
        fun folder(id: Long, box: Long, link: Long = 0) = Item(id, ItemType.FOLDER, box, link = link)
        val items = listOf(folder(1, 1), folder(2, 3), folder(3, 2), folder(4, Box.DESKTOP), folder(5, 4, 4), Item(6, container = 99), Item(7, screen = Int.MAX_VALUE, x = Float.NaN, y = -5f, w = 0f, h = 1e9f, side = Seat(-3, 1f, 1f, 1f, 1f)))
        val groups = listOf(Group(1, "a", GroupType.FOLDER, apps = listOf("folder:2")), Group(2, "b", GroupType.FOLDER, apps = listOf("folder:1", "folder:9")))
        val wild = P.all.filter { it.default is Int }.associate { it.key to Int.MIN_VALUE }
        store.apply(Snapshot(items, groups, emptySet(), emptyList(), wild), prefs, layout = true, drawer = true, settings = true)
        for (f in store.items.filter { it.type == ItemType.FOLDER && it.container > 0 }) assertFalse("a folder in itself", store.wouldLoop(f, store.parent(f)!!))
        assertTrue("nothing is nowhere", store.items.all { i -> i.container < 0 || store.items.any { it.id == i.container } }); assertEquals(setOf(1L, 2L, 3L, 4L, 6L, 7L), store.items.map { it.id }.toSet())
        assertEquals("99,0.0,0.0,0.5,100.0", store.items.first { it.id == 7L }.seat.toString()); assertEquals(0, store.items.first { it.id == 7L }.side!!.screen)
        assertEquals(0, GroupTree.repair(store.groups))
        for (p in P.all) p.range?.let { r -> assertTrue(p.key, p.default as Int in r && prefs[p] as Int == r.first) }
        for (p in listOf(P.desktopCols, P.desktopRows, P.dockCols, P.drawerCols, P.folderCols, P.pageCount, P.dockPages)) assertEquals(p.key, 1, prefs[p])
        prefs.putAll(wild.mapValues { Int.MAX_VALUE }, clearFirst = true); assertTrue(P.all.all { p -> p.range?.let { prefs[p] as Int == it.last } ?: true })
    }

    /** Android's own backup copies the files themselves. */
    @Test fun aNewPhoneHasOtherWidgets() {
        val prefs = Prefs(ctx); Store(ctx).run { items.toList().forEach(::delete); save(Item(type = ItemType.WIDGET, provider = ComponentName("a", "a.B"), widgetId = 5)); close() }
        prefs[P.cards] = Card.write(listOf(Card("c", widget = "a/.B", widgetId = 9))); prefs[P.clockHidden] = true
        PhoneBackup.settleIn(ctx)
        Store(ctx).run { assertEquals(-1, items.single().widgetId); assertEquals(emptySet<Int>(), widgetIds(prefs)); close() }; assertEquals("c", Card.read(prefs[P.cards]).single().title); assertFalse(prefs[P.clockHidden])
    }

    @Test fun halfABackupLinksToNoOtherFolder() {
        fun one(title: String, app: String) = Snapshot(listOf(Item(id = 1, type = ItemType.FOLDER, link = -4), Item(id = 2, type = ItemType.FOLDER, link = -5, y = 1f)), listOf(Group(4, title, GroupType.FOLDER, 0, apps = listOf(app)), Group(5, "Both", GroupType.FOLDER, 1)), emptySet(), emptyList(), emptyMap())
        val prefs = Prefs(ctx); val store = Store(ctx, null)
        fun links(layout: Boolean, title: String, app: String): List<Long> { store.apply(one("Games", "a/b#-1"), prefs, layout = true, drawer = true, settings = false); store.apply(one(title, app), prefs, layout = layout, drawer = !layout, settings = false); return store.items.map { it.link } }
        for (layout in listOf(true, false)) {
            assertEquals("another folder that has the same number", listOf(-5L), links(layout, "Work", "c/d#-1"))
            assertEquals(listOf(-4L, -5L), links(layout, "Games", "c/d#-1")); assertEquals("renamed since", listOf(-4L, -5L), links(layout, "Play", "a/b#-1"))
        }
    }

    @Test fun layoutOnlyImportKeepsOtherSettings() {
        val prefs = Prefs(ctx); val store = Store(ctx, null)
        prefs[P.scrollEffect] = "FLIP"
        store.apply(import(zip("nova.db" to db(), "nova.xml" to xml)).snapshot, prefs, layout = true, drawer = false, settings = false)
        assertEquals("FLIP", prefs[P.scrollEffect]); assertEquals(7, prefs[P.desktopRows]); assertTrue(store.groups.isEmpty())
    }

    /** Set NOVA_BACKUP to check a real file: NOVA_BACKUP=/path/x.novabackup ./gradlew test */
    @Test fun realBackup() {
        val path = System.getenv("NOVA_BACKUP") ?: return
        val r = import(File(path).readBytes())
        Store(ctx, null).apply(r.snapshot, Prefs(ctx), layout = true, drawer = true, settings = true)
        r.snapshot.items.forEach { println("${it.id} ${it.type} box=${it.container} s=${it.screen} ${it.x},${it.y} ${it.w}x${it.h} '${it.title}' ${it.target?.serialize()} up=${it.swipeUp?.serialize()}") }
        println(r.snapshot.groups); println(r.snapshot.hidden); println("overrides ${r.snapshot.overrides.size}")
        println(r.snapshot.prefs); println(r.notes); println(r.unmapped)
    }
}
