package org.quoinlauncher

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.quoinlauncher.backup.BackupException
import org.quoinlauncher.backup.LauncherSource
import org.quoinlauncher.model.*
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Stands in for another launcher built on Android's own. */
class FakeLauncher : ContentProvider() {
    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? {
        if (refuse) throw SecurityException("READ_SETTINGS needed")
        fun app(c: String) = "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;component=$c;end"
        return when (u.lastPathSegment) {
            "favorites" -> MatrixCursor(arrayOf<String>("_id", "title", "intent", "container", "screen", "cellX", "cellY", "spanX", "spanY", "itemType", "appWidgetProvider", "rank")).apply {
                addRow(arrayOf<Any?>(1, "Mail", app("a.mail/.Main"), -100, 1, 2, 3, 1, 1, 0, null, 0))
                addRow(arrayOf<Any?>(2, "Tools", null, -100, 0, 0, 0, 1, 1, 2, null, 0))
                addRow(arrayOf<Any?>(3, "B", app("b.b/.B"), 2, 0, 0, 0, 1, 1, 0, null, 1))
                addRow(arrayOf<Any?>(4, "A", app("a.a/.A"), 2, 0, 0, 0, 1, 1, 0, null, 0))
                addRow(arrayOf<Any?>(5, null, null, -100, 0, 0, 1, 4, 2, 4, "w.w/.Clock", 0))
                addRow(arrayOf<Any?>(6, "Phone", app("p.p/.P"), -101, 3, 3, 0, 1, 1, 0, null, 0)) // fourth dock icon, not fourth dock page
            }
            else -> null
        }
    }
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    companion object { var refuse = false }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LauncherSourceTest {
    private val c = RuntimeEnvironment.getApplication()

    private fun install(): LauncherSource.Launcher {
        val info = ApplicationInfo().apply { packageName = PKG; name = "Other"; nonLocalizedLabel = "Other launcher" }
        val provider = ProviderInfo().apply { packageName = PKG; name = FakeLauncher::class.java.name; authority = "$PKG.settings"; exported = true; applicationInfo = info }
        val home = ActivityInfo().apply { packageName = PKG; name = "$PKG.Home"; exported = true; applicationInfo = info }
        val pm = shadowOf(c.packageManager)
        pm.installPackage(PackageInfo().apply { packageName = PKG; applicationInfo = info; providers = arrayOf(provider); activities = arrayOf(home) })
        @Suppress("DEPRECATION") pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), ResolveInfo().apply { activityInfo = home })
        Robolectric.buildContentProvider(FakeLauncher::class.java).create(provider)
        return LauncherSource.installed(c).single()
    }

    @Test fun readsTheLayoutOfAnotherLauncher() {
        FakeLauncher.refuse = false
        val from = install(); assertEquals("Other launcher", from.label)
        val r = LauncherSource.read(c, from)
        val items = r.snapshot.items.associateBy { it.id }
        assertEquals(6, items.size)
        assertEquals(1, items.getValue(1).screen); assertEquals(2f, items.getValue(1).x); assertEquals(3f, items.getValue(1).y)
        assertEquals(listOf("A", "B"), r.snapshot.items.filter { it.container == 2L }.sortedBy { it.rank }.map { it.title })
        assertEquals(ItemType.WIDGET, items.getValue(5).type)
        items.getValue(6).let { assertEquals(Box.DOCK, it.container); assertEquals(0, it.screen); assertEquals(3f, it.x) }
        assertTrue(r.hasLayout); assertFalse("its drawer is unknown, so ours must be kept", r.hasDrawer); assertFalse(r.hasSettings)
    }

    @Test fun saysSoWhenRefused() {
        FakeLauncher.refuse = true
        val e = assertThrows(BackupException::class.java) { LauncherSource.read(c, install()) }
        assertTrue(e.message!!, "Other launcher" in e.message!!)
    }

    private companion object { const val PKG = "org.other.launcher" }
}
