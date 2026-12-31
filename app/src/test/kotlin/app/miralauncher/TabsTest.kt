package app.miralauncher

import android.view.MotionEvent
import android.view.View
import android.widget.CheckedTextView
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.P
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PagedView
import app.miralauncher.ui.Tabs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The tabs of the app drawer: whether there are any, and how to get from one to another. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class TabsTest {
    private val app get() = TestPhone.app

    private fun View.touch(action: Int, x: Float, at: Long) = MotionEvent.obtain(0, at, action, x, height / 2f, 0).let { dispatchTouchEvent(it); it.recycle() }
    /** A finger that moves by [by] times the width. */
    private fun PagedView.swipe(by: Float) {
        val x = width * if (by < 0) .9f else .1f; touch(MotionEvent.ACTION_DOWN, x, 0); for (i in 1..8) touch(MotionEvent.ACTION_MOVE, x + by * width * i / 8, 20L * i); touch(MotionEvent.ACTION_UP, x + by * width, 170); settle()
    }
    private fun pager(vararg tabs: Int, endless: Boolean = false, ms: Long = 0) = PagedView(RuntimeEnvironment.getApplication()).apply {
        infinite = endless; durationMs = ms; repeat(tabs.sum()) { addView(View(context)) }
        val firsts = tabs.runningFold(0, Int::plus); together = { p -> firsts.indexOfLast { it <= p }.let { firsts[it] until firsts[it + 1] } }
        val exact = { n: Int -> View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY) }; measure(exact(1000), exact(2000)); layout(0, 0, 1000, 2000); jumpTo(0)
    }
    private val PagedView.seen get() = (0 until childCount).filter { getChildAt(it).visibility == View.VISIBLE }

    @Test fun aSwipeStaysWithinItsPages() = pager(2, 1, 3).run {
        swipe(-.6f); assertEquals(1, page); swipe(-.6f); assertEquals("the last page of the first tab", 1, page); assertEquals(listOf(1), seen); swipe(.6f); assertEquals(0, page); swipe(.6f); assertEquals(0, page)
        goTo(2); assertEquals("a tap on a tab", 2, page); swipe(-.6f); assertEquals(2, page); swipe(.6f); assertEquals("a tab of one page", 2, page)
        goTo(3); swipe(.6f); assertEquals("not back to the tab before", 3, page); swipe(-.6f); swipe(-.6f); assertEquals(5, page); swipe(-.6f); assertEquals(5, page); next(); assertEquals(5, page); previous(); assertEquals(4, page); assertEquals(listOf(4), seen)
    }
    @Test fun pagesThatGoRoundDoSoWithinATab() = pager(2, 1, 3, endless = true).run {
        swipe(-.6f); swipe(-.6f); assertEquals("round to its first page", 0, page); swipe(.6f); assertEquals(1, page); goTo(3); swipe(.6f); assertEquals(5, page); swipe(-.6f); assertEquals(3, page); assertEquals(listOf(3), seen)
        previous(); assertEquals(5, page); next(); assertEquals(3, page); goTo(0); assertEquals(0, page); assertEquals(listOf(0), seen); goTo(2); swipe(-.6f); assertEquals(2, page); assertEquals(listOf(2), seen)
    }
    /** What is seen while a finger is down: the next page of this tab, and nothing of any other. */
    @Test fun whileMovingNothingOfAnotherTabIsSeen() = pager(2, 2).run {
        touch(MotionEvent.ACTION_DOWN, 900f, 0); for (i in 1..5) touch(MotionEvent.ACTION_MOVE, 900f - 100 * i, 20L * i); assertEquals(listOf(0, 1), seen); touch(MotionEvent.ACTION_CANCEL, 400f, 120); settle()
        jumpTo(1); touch(MotionEvent.ACTION_DOWN, 900f, 0); for (i in 1..5) touch(MotionEvent.ACTION_MOVE, 900f - 100 * i, 20L * i); assertEquals("it gives a little, with nothing beside it", listOf(1), seen); assertTrue(position > 1f && position < 1.2f)
        touch(MotionEvent.ACTION_CANCEL, 400f, 120); settle(); assertEquals(1f, position, 0f)
    }
    @Test fun withoutThisASwipeGoesOn() = pager(2, 1, 3).run { together = null; jumpTo(0); repeat(3) { swipe(-.6f) }; assertEquals(3, page) }

    private fun two() {
        TestPhone.install(*Array(6) { "t.a$it" to "App $it" }); app.store.save(Group(1, "Games", GroupType.TAB, 1, apps = listOf(key("t.a1")))); app.store.save(Group(2, "Tools", GroupType.TAB, 2, apps = listOf(key("t.a2")))); app.store.save(Group(3, "Bank", GroupType.FOLDER, 3, apps = listOf(key("t.a3")), hideFromAll = true))
    }
    private val LauncherActivity.pages get() = root.all().filterIsInstance<AppDrawer>().single().all().filterIsInstance<PagedView>().single()
    private fun LauncherActivity.now() = shown().filterIsInstance<Tabs.Tab>().single { it.isSelected }.text.toString()

    @Test fun inTheDrawerOnlyATapLeadsToAnotherTab() { two(); for (style in listOf("VERTICAL", "HORIZONTAL", "LIST")) for (apart in listOf(false, true)) { app.prefs[P.drawerStyle] = style; app.prefs[P.drawerIsolate] = apart; app.prefs[P.drawerRows] = 2; app.prefs[P.drawerCols] = 2; launcher { a ->
        a.openDrawer(); settle(); assertEquals("Apps", a.now()); val here = "$style $apart"
        repeat(7) { a.pages.swipe(-.6f); }; assertEquals(here, if (apart) "Apps" else "Tools", a.now()); if (apart && style == "HORIZONTAL") assertTrue("its own pages still turn", a.pages.page > 0)
        a.press("Games"); assertEquals(here, "Games", a.now()); a.pages.swipe(.6f); assertEquals(here, if (apart) "Games" else "Apps", a.now())
    } } }

    /** In a list, a row is as wide as the page. A swipe across it does not open the app. */
    @Test fun aSwipeInAListIsNoTap() { two(); app.prefs[P.drawerStyle] = "LIST"; app.prefs[P.drawerTabs] = false; for (endless in listOf(false, true)) { app.prefs[P.drawerInfinite] = endless; launcher { a ->
        a.openDrawer(); settle(); assertEquals(1, a.pages.childCount); for (by in listOf(-.6f, .6f)) { a.pages.swipe(by); assertNull("nothing opens", org.robolectric.Shadows.shadowOf(a).nextStartedActivity); assertTrue(a.pages.isShown); assertEquals(0f, a.pages.position, 0f); assertEquals(listOf(0), a.pages.seen) }
    } } }

    private fun card() = ShadowDialog.getLatestDialog().window!!.decorView.all().filter { it.isShown }
    private fun words() = card().filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotBlank() }
    private fun LauncherActivity.edit(name: String) { openDrawer(); settle(); shown().filterIsInstance<IconView>().last { it.label == name }.performLongClick(); settle(); press("Edit") }
    private fun tap(words: String) { generateSequence<View>(card().filterIsInstance<TextView>().last { it.text.toString() == words }) { it.parent as? View }.first { it.isClickable }.performClick(); settle() }
    private fun ListView.names() = all().filterIsInstance<CheckedTextView>().map { it.text.toString() to it.contentDescription.toString() }

    /** Whoever has no tabs is not asked about them. What was in them is still there when they come back. */
    @Test fun withoutTabsNothingAsksForOne() { two(); for (tabs in listOf(true, false)) { app.prefs[P.drawerTabs] = tabs; launcher { a ->
        a.edit("App 1"); assertEquals(tabs, "Folders and tabs" in words()); assertEquals(!tabs, "Folders" in words()); tap(if (tabs) "Folders and tabs" else "Folders"); ShadowDialog.getLatestDialog().window!!.decorView.picture("folders-tabs-$tabs")
        val l = card().filterIsInstance<ListView>().single(); assertEquals(if (tabs) listOf("Apps" to "Apps (tab)", "Games" to "Games (tab)", "Tools" to "Tools (tab)", "Bank" to "Bank") else listOf("Apps" to "Apps", "Bank" to "Bank"), l.names())
        assertTrue(words().toString(), (if (tabs) "New folder or tab" else "Add folder") in words()); tap(if (tabs) "New folder or tab" else "Add folder"); assertEquals("only then there is a choice", tabs, "Tab" in words()); assertEquals(tabs, "Folder" in words())
    } }; assertEquals(listOf(key("t.a1")), app.store.groups.first { it.title == "Games" }.apps) }

    @Test fun theMenuOffersOnlyWhatThereIs() { two(); app.prefs[P.drawerMenu] = setOf("MENU"); app.prefs[P.drawerEntries] = "NEW GROUPS"; for (tabs in listOf(true, false)) { app.prefs[P.drawerTabs] = tabs; launcher { a ->
        a.openDrawer(); settle(); a.press(R.string.more); assertEquals(tabs, "New folder or tab" in a.texts()); assertEquals(!tabs, "Add folder" in a.texts())
    } } }

    /** The switch is where tabs are made, too: that is where someone looks who does not want any. */
    @Test fun thePageOfTabsAndFoldersHasTheSwitch() { two(); ActivityScenario.launch(GroupsActivity::class.java).use { s -> s.onActivity { a ->
        settle(); a.picture("groups-with-tabs"); assertTrue("${a.texts()}", a.texts().containsAll(listOf("Show tabs", "Games", "Add tab", "Bank"))); a.press("Show tabs"); assertFalse(app.prefs[P.drawerTabs]); a.picture("groups-without-tabs")
        assertTrue("${a.texts()}", a.texts().none { it in listOf("Games", "Add tab") }); assertTrue(a.texts().containsAll(listOf("Show tabs", "Bank", "Add folder"))); a.press("Show tabs"); assertTrue(app.prefs[P.drawerTabs]); assertTrue("Games" in a.texts())
    } } }

    /** The preview has what the drawer has, and in the same order. */
    @Test fun thePreviewHasTabsAndSearch() { two(); app.prefs[P.drawerMenu] = setOf("MENU", "SEARCH")
        for ((search, tabs, at) in listOf(Triple("TOP", true, "TOP"), Triple("BOTTOM", true, "TOP"), Triple("TOP", true, "BOTTOM"), Triple("BOTTOM", true, "BOTTOM"), Triple("NONE", true, "TOP"), Triple("NONE", true, "BOTTOM"), Triple("TOP", false, "TOP"), Triple("NONE", false, "TOP"))) for (page in listOf("drawer", "drawer_tabs", "drawer_search", "drawer_colours")) {
            app.prefs[P.drawerSearch] = search; app.prefs[P.drawerTabs] = tabs; app.prefs[P.drawerTabPosition] = at
            ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s -> s.onActivity { a -> settle(); val name = "$page $search $tabs $at"; a.picture("drawer-sample $name")
                fun y(id: Int) = a.findViewById<View>(id)?.let { v -> IntArray(2).also(v::getLocationInWindow)[1] }
                val icons = y(R.id.sample_drawer)!!; val bar = y(R.id.sample_search); val strip = y(R.id.sample_tabs)
                if (search == "NONE") assertNull(name, bar) else assertEquals(name, search == "TOP", bar!! < icons); if (!tabs) assertNull(name, strip) else assertEquals(name, at == "TOP", strip!! < icons)
                if (bar != null && strip != null && search == at) assertEquals("$name: the bar is farther out", at == "TOP", bar < strip)
                if (tabs) assertEquals(listOf("Apps", "Games", "Tools"), a.findViewById<View>(R.id.sample_tabs).all().filterIsInstance<Tabs.Tab>().map { it.text.toString() })
                val whole = a.findViewById<View>(R.id.sample); assertNotNull(whole); val box = android.graphics.Rect(); a.findViewById<View>(R.id.sample_drawer).getGlobalVisibleRect(box); val all = android.graphics.Rect(); whole.getGlobalVisibleRect(all); assertTrue("$name: $box in $all", all.contains(box))
            } }
        } }
}
