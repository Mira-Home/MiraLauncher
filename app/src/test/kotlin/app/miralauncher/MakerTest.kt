package app.miralauncher

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.settings.PickerActivity
import app.miralauncher.ui.FastScroller
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Makers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Shortcuts that other apps make, chosen from among their widgets. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class MakerTest {
    private val app get() = TestPhone.app
    private val maker = ComponentName("t.way", "t.way.Make")
    private val way = Intent(Intent.ACTION_VIEW, Uri.parse("geo:1,2")).setPackage("t.way")

    private fun phone() {
        install("t.way" to "Routes", "t.none" to "Plain")
        shadowOf(app.packageManager).run {
            addOrUpdateActivity(ActivityInfo().apply { packageName = maker.packageName; name = maker.className; nonLocalizedLabel = "Way home"; exported = true; applicationInfo = getInternalMutablePackageInfo("t.way").applicationInfo!!.apply { nonLocalizedLabel = "Routes" } })
            addIntentFilterForActivity(maker, IntentFilter(Intent.ACTION_CREATE_SHORTCUT).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
    }
    private fun LauncherActivity.answer(code: Int, data: Intent?) { val q = shadowOf(this).nextStartedActivityForResult.intent; assertEquals(maker, q.component); shadowOf(this).receiveResult(q, code, data); Makers.reader.submit { }.get(); settle() }
    private fun made() = app.store.items.filter { it.target is Launchable.Launch }
    @Suppress("DEPRECATION")
    private fun answer(b: Bitmap? = null) = Intent().putExtra(Intent.EXTRA_SHORTCUT_INTENT, way).putExtra(Intent.EXTRA_SHORTCUT_NAME, "Home").apply { if (b != null) putExtra(Intent.EXTRA_SHORTCUT_ICON, b) }

    @Test fun fromTheListToThePage() {
        phone()
        launcher { a ->
            a.openWidgets(); settle(); assertTrue("${a.texts()}", a.texts().containsAll(listOf("Routes", "1 app shortcut"))); assertFalse("Plain" in a.texts())
            a.press("Routes"); a.picture("widget-list-shortcut"); assertTrue("Way home" in a.texts())
            a.press("Way home"); a.answer(Activity.RESULT_OK, answer(Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)))
            val i = made().single(); assertEquals("Home", i.title); assertEquals(Box.DESKTOP, i.container); assertEquals(ItemType.ITEM, i.type); assertTrue("its own icon", i.customIcon && i.icon != null)
            assertTrue("on the page", "Home" in a.shown().filterIsInstance<app.miralauncher.ui.IconView>().map { it.label })
            a.shown().filterIsInstance<app.miralauncher.ui.IconView>().first { it.label == "Home" }.performClick()
            assertEquals("geo:1,2", shadowOf(a).nextStartedActivity.dataString)
        }
    }

    @Test fun whoBacksOutHasNothing() {
        phone()
        launcher { a ->
            a.openWidgets(); settle(); a.press("Routes")
            a.press("Way home"); a.answer(Activity.RESULT_CANCELED, null); assertTrue(made().isEmpty())
            a.openWidgets(); settle(); a.press("Routes"); a.press("Way home"); a.answer(Activity.RESULT_OK, Intent()); assertTrue("an empty answer", made().isEmpty())
            // One that was dropped on an icon has made a folder with it, which goes again too.
            val f = Item(type = ItemType.FOLDER).also(app.store::save); val one = Item(target = Launchable.App(ComponentName("t.none", "t.none.Main"), -1), title = "Plain", container = f.id).also(app.store::save)
            fun dropped() = Item(target = Launchable.Launch(Makers.ask(maker), "Way home"), title = "Way home", container = f.id, rank = 1).also(app.store::save)
            a.widgets.make(dropped()); a.answer(Activity.RESULT_CANCELED, null); assertEquals(Box.DESKTOP, one.container); assertFalse(f in app.store.items); assertTrue(made().isEmpty())
            // Mira was ended while the other app was open: a tap asks again.
            val left = dropped().apply { container = Box.DESKTOP; x = 2f }.also(app.store::save); a.rebuild(); settle()
            a.shown().filterIsInstance<app.miralauncher.ui.IconView>().first { it.label == "Way home" }.performClick(); a.answer(Activity.RESULT_OK, answer()); assertEquals("Home", left.title); assertEquals(way.data, (left.target as Launchable.Launch).intent.data)
        }
    }

    /** A shortcut from elsewhere must not get at what only Mira may open. */
    @Test fun miraOpensNothingOfItsOwnForOthers() {
        install("t.way" to "Routes")
        launcher { a ->
            a.actions.open(Launchable.Launch(Intent().setClass(app, PickerActivity::class.java), "x"), null); assertNull(shadowOf(a).nextStartedActivity)
            a.actions.open(Launchable.Launch(Intent(way).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "x"), null); assertEquals(0, shadowOf(a).nextStartedActivity.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    @Test fun aLowListStillScrolls() {
        val c = android.view.ContextThemeWrapper(app, R.style.Theme_Mira); val rv = RecyclerView(c).apply { layoutManager = LinearLayoutManager(c) }
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 100
            override fun onCreateViewHolder(p: ViewGroup, t: Int) = object : RecyclerView.ViewHolder(View(c).apply { layoutParams = RecyclerView.LayoutParams(-1, 20) }) {}
            override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) = Unit
        }
        val s = FastScroller(rv, -1) { "a" }; rv.addItemDecoration(s); android.widget.FrameLayout(c).addView(rv)
        for (high in listOf(1, 30, 89, 100, 400)) {
            rv.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY)); rv.layout(0, 0, 300, high)
            s.onInterceptTouchEvent(rv, MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 295f, high / 2f, 0)); s.onDrawOver(Canvas(Bitmap.createBitmap(300, high, Bitmap.Config.ARGB_8888)), rv, RecyclerView.State())
            s.onTouchEvent(rv, MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 295f, high / 2f, 0))
        }
    }
}
