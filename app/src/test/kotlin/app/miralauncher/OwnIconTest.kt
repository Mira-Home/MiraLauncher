package app.miralauncher

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.OwnIcon
import app.miralauncher.model.AppOverride
import app.miralauncher.model.P
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/** Mira's own icon, which the user can change at the bottom of the page Icons. */
@RunWith(RobolectricTestRunner::class)
class OwnIconTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val pm get() = app.packageManager

    private fun offered() = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName), 0).map { it.activityInfo }
    private fun on() = offered().map { ComponentName(it.packageName, it.name) }
    private fun page(f: (SettingsScreen) -> Unit) { ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "icons")).use { s -> s.onActivity { settle(); f(it) } } }
    private fun Activity.says(id: Int) = findViewById<androidx.recyclerview.widget.RecyclerView>(androidx.preference.R.id.recycler_view).let { l ->
        l.scrollToPosition(l.adapter!!.itemCount - 1); settle(); window.decorView.all().any { it.isShown && (it as? TextView)?.text?.toString() == getString(id) } }
    private fun Activity.choose(name: String) {
        assertTrue("in sight", says(R.string.own_icon))
        val row = window.decorView.all().first { it.isShown && (it as? TextView)?.text?.toString() == getString(R.string.own_icon) }
        generateSequence(row) { it.parent as? View }.first { it.isClickable }.performClick(); settle()
        ShadowDialog.getLatestDialog().window!!.decorView.let { v -> v.picture("own-icon"); v.findViewWithTag<View>(name) }.performClick(); settle()
    }
    private val red get() = ByteArrayOutputStream().also { Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    @Test fun thereIsAnEntryForEach() {
        assertEquals("only the first is on", listOf(OwnIcon.MIRA.component(app)), on())
        val all = pm.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS).activities!!.filter { it.targetActivity != null }.associateBy { ComponentName(it.packageName, it.name) }
        assertEquals(OwnIcon.entries.map { it.component(app) }.toSet(), all.keys)
        val seen = HashSet<Int>()
        for (i in OwnIcon.entries) {
            val e = all.getValue(i.component(app)); assertEquals(SettingsScreen::class.java.name, e.targetActivity); assertTrue(e.exported)
            assertEquals("$i", app.resources.getResourceEntryName(e.icon), if (i == OwnIcon.MIRA) "ic_launcher" else "ic_launcher_" + i.name.lowercase())
            assertEquals(app.getString(R.string.settings_name), e.loadLabel(pm).toString())
            val d = i.picture(app) as AdaptiveIconDrawable; val b = app.icons.plain(d); assertTrue("$i looks like another", seen.add(IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.contentHashCode()))
            if (android.os.Build.VERSION.SDK_INT >= 33) assertNotNull("$i as a themed icon", d.monochrome)
        }
    }

    @Test fun choosingOneSwitchesToIt() = page { a ->
        a.choose("NEON"); assertEquals("NEON", app.prefs[P.ownIcon]); assertEquals(listOf(OwnIcon.NEON.component(app)), on()); assertFalse(a.isFinishing)
        assertTrue("the row says which", a.says(R.string.theme_neon)); a.picture("own-icon-row"); assertFalse(a.says(R.string.own_icon_note))
        a.choose("RETRO"); assertEquals(listOf(OwnIcon.RETRO.component(app)), on())
        a.choose("MIRA"); assertEquals(listOf(OwnIcon.MIRA.component(app)), on())
        assertNull("nothing had to be opened anew", shadowOf(a).nextStartedActivity)
    }

    @Test fun aPictureOfTheUsersIsKeptAsForAnyApp() = page { a ->
        val key = OwnIcon.MIRA.key(app); app.store.setOverride(AppOverride(key, "My settings", null))
        a.choose("CUSTOM"); assertEquals("not yet", "MIRA", app.prefs[P.ownIcon])
        val asked = shadowOf(a).nextStartedActivityForResult; assertEquals(PickerActivity::class.java.name, asked.intent.component!!.className); assertEquals(PickerActivity.ICON, asked.intent.getStringExtra(PickerActivity.EXTRA_MODE))
        val picture = red; shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_ICON, picture)); settle()
        assertArrayEquals(picture, app.store.overrides[key]!!.icon); assertEquals("My settings", app.store.overrides[key]!!.title); assertTrue(a.says(R.string.own_icon_note)); assertTrue(a.says(R.string.own_icon_custom))
        a.choose("CUSTOM"); assertNotNull("another picture", shadowOf(a).nextStartedActivityForResult)
        a.choose("INK"); assertNull("no longer", app.store.overrides.values.firstOrNull { it.icon != null }); assertFalse(a.says(R.string.own_icon_note)); assertEquals(listOf(OwnIcon.INK.component(app)), on())
        assertTrue("still has its name", app.store.overrides.values.any { it.title == "My settings" })
    }

    /** Android may have closed Mira while the user looked for a picture in another app. */
    @Test fun thePictureArrivesEvenIfMiraWasClosedMeanwhile() {
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "icons")).use { s ->
            var code = 0; s.onActivity { settle(); it.choose("CUSTOM"); code = shadowOf(it).nextStartedActivityForResult.requestCode }
            s.recreate()
            s.onActivity { settle(); it.activityResultRegistry.dispatchResult(code, Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_ICON, red)); settle(); assertNotNull(app.store.overrides[OwnIcon.MIRA.key(app)]?.icon) }
        }
    }

    private fun openedWith(a: Activity, i: ComponentName) = org.robolectric.shadows.ShadowAppTask.newInstance().also { t ->
        shadowOf(t).setTaskInfo(ActivityManager.RecentTaskInfo().apply { @Suppress("DEPRECATION") id = a.taskId; baseIntent = Intent().setComponent(i) })
        shadowOf(app.getSystemService(ActivityManager::class.java)).setAppTasks(listOf(t))
    }

    /** Android closes what was opened with an icon as soon as that is turned off. So the settings, if opened with it, go on in a window of the new one. */
    @Test fun whatWasOpenedWithTheOldOneGoesOn() = page { a ->
        val task = openedWith(a, OwnIcon.MIRA.component(app)); val title = a.title; a.choose("NEON")
        val i = shadowOf(a).nextStartedActivity; assertEquals(OwnIcon.NEON.component(app), i.component)
        val new = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK; assertEquals("a window of its own", new, i.flags and new)
        fun touch() = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 5f, 5f, 0).let(a::dispatchTouchEvent)
        assertTrue("nothing is chosen in the old one any more", touch())
        val c = org.robolectric.Robolectric.buildActivity(SettingsScreen::class.java, i).create().start().postCreate(null).resume().visible(); val b = c.get(); settle()
        assertEquals("the same page", title, b.title); assertTrue("as far down as before", b.window.decorView.all().any { it.isShown && (it as? TextView)?.text?.toString() == b.getString(R.string.own_icon) })
        c.windowFocusChanged(true); settle(); assertTrue("the old one is closed", shadowOf(task).isFinishedAndRemoved()); assertFalse(b.isFinishing)
        b.choose("DUNE"); assertEquals("and it still does what it is told", listOf(OwnIcon.DUNE.component(app)), on()); c.pause().stop().destroy()
    }

    @Test fun whatWasOpenedInAnotherWayStays() = page { a ->
        openedWith(a, ComponentName(app, SettingsScreen::class.java)); a.choose("DUNE"); assertNull(shadowOf(a).nextStartedActivity)
    }

    /** What Mira itself shows for it, next to the icons of other apps. */
    @Test fun anIconPackDoesNotReplaceTheOneThatWasChosen() {
        TestPhone.install("t.a" to "Aa")
        fun offer(i: OwnIcon) { val all = pm.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS).activities!!; TestPhone.offer(all.first { it.name == i.component(app).className }) }
        fun same(a: Bitmap, b: Bitmap) = a.sameAs(b)
        offer(OwnIcon.MIRA); offer(OwnIcon.NEON); app.apps.reload()
        val pack = IconPack(app.packageName, app.resources).apply { parse(org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser().apply {
            setInput("<resources>${OwnIcon.entries.joinToString("") { "<item component=\"ComponentInfo{${OwnIcon.MIRA.component(app).flattenToString()}}\" drawable=\"ic_bell\"/>" }}</resources>".reader()) }) }
        org.robolectric.util.ReflectionHelpers.setField(app.icons, "pack", pack); app.icons.forgetAll()
        val first = app.apps[OwnIcon.MIRA.key(app)]!!; val neon = app.apps[OwnIcon.NEON.key(app)]!!
        assertFalse("the pack has one for Mira", same(app.icons.plain(OwnIcon.MIRA.picture(app)!!), app.icons.of(first)))
        assertTrue("which is not what was chosen", same(app.icons.plain(OwnIcon.NEON.picture(app)!!), app.icons.of(neon)))
        app.prefs[P.iconStyle] = "GLYPH"; app.icons.refresh(); assertFalse("it takes on the style", same(app.icons.plain(OwnIcon.NEON.picture(app)!!), app.icons.of(neon)))
        app.prefs[P.styleOwnIcons] = false; app.icons.refresh(); assertTrue("unless icons picked by hand do not", same(app.icons.plain(OwnIcon.NEON.picture(app)!!), app.icons.of(neon)))
    }

    @Test fun aBackupBringsItAlong() {
        page { app.prefs[P.ownIcon] = "FOREST" }
        assertEquals(listOf(OwnIcon.MIRA.component(app)), on())
        page { assertEquals("as soon as Mira is opened", listOf(OwnIcon.FOREST.component(app)), on()) }
        app.prefs[P.ownIcon] = "OF A LATER VERSION"; page { assertEquals(listOf(OwnIcon.MIRA.component(app)), on()) }
    }
}
