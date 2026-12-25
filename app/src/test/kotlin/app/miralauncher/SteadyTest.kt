package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.SwitchPreferenceCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.P
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.Page
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.settings.ShadedActivity
import app.miralauncher.ui.OwnFeed
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A setting that shows or hides others changes only those. If the whole list were drawn anew, it would flash. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Tall enough for a whole page.
@Config(qualifiers = "w360dp-h4000dp-mdpi")
class SteadyTest {
    private val app get() = TestPhone.app
    private fun <T> page(name: String?, f: (SettingsActivity) -> T): T {
        val out = ArrayList<T>()
        ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, name)).use { s -> s.onActivity { settle(); out += f(it) } }
        return out.single()
    }
    /** Whoever chooses Mira's own feed page finds out what is on it and gets to its cards. An app that fills the page has its own settings. */
    @Test fun theFeedPageLeadsToItsCards() {
        val service = ServiceInfo().apply { packageName = "some.feed"; name = "some.feed.Page"; exported = true; applicationInfo = ApplicationInfo().apply { packageName = "some.feed"; nonLocalizedLabel = "Some feed" } }
        shadowOf(app.packageManager).apply { addOrUpdateService(service); addIntentFilterForService(ComponentName(service.packageName, service.name), IntentFilter("com.android.launcher3.WINDOW_OVERLAY").apply { addDataScheme("app") }) }
        val own = app.getString(R.string.feed_own_about); val other = app.getString(R.string.feed_about); val cards = app.getString(R.string.page_cards)
        fun check(from: String, saysOther: Boolean, leads: Boolean) {
            app.prefs[P.feed] = from
            page("home_feed") { a ->
                val said = a.settings().mapNotNull { it.summary?.toString() }.joinToString("\n"); val link = a.settings().singleOrNull { it.title == cards }
                assertEquals(listOf(saysOther, saysOther, leads), listOf(own in said, other in said, link != null)); assertTrue(app.getString(R.string.feed_swipe) in said)
                if (link != null) { link.performClick(); settle(); assertTrue(a.settings().any { it.title == app.getString(R.string.new_card) }) }
            }
        }
        check("", saysOther = true, leads = false); check(OwnFeed.ID, saysOther = false, leads = true); check("some.feed", saysOther = true, leads = false)
        app.prefs[P.feed] = OwnFeed.ID; page("home_feed") { a -> assertEquals(app.getString(R.string.feed_own), a.settings().single { it.key == P.feed.key }.summary); a.window.decorView.picture("feed-inbuilt") }
        // What is left out needs no settings.
        app.prefs[P.feedParts] = setOf("CLOCK", "APPS"); check(OwnFeed.ID, saysOther = false, leads = false)
    }

    /** Badges and cards have a page each, and both are in the list of pages. */
    @Test fun badgesAndCardsAreApart() {
        val badge = listOf(P.badgeStyle.key, P.badgeSize.key); val card = listOf(P.cardPlaces.key, P.cardMedia.key); app.prefs[P.badgeStyle] = "DOT"
        fun has(page: String) = page(page) { a -> a.settings().mapNotNull { it.key }.let { k -> listOf(k.containsAll(badge), k.containsAll(card), k.any { it in badge }, k.any { it in card }) } }
        assertEquals(listOf(true, false, true, false), has("badges")); assertEquals(listOf(false, true, false, true), has("cards"))
        page(null) { a -> val all = a.settings(); for ((name, there) in listOf(R.string.page_badges to P.badgeStyle.key, R.string.page_cards to P.cardMedia.key)) {
            all.single { it.title == app.getString(name) }.performClick(); settle(); assertTrue(a.settings().any { it.key == there }); assertEquals(app.getString(name), a.title); a.supportFragmentManager.popBackStack(); settle()
        } }
    }

    private val ShadedActivity.fragment get() = supportFragmentManager.fragments.last() as PreferenceFragmentCompat
    private val ShadedActivity.list: RecyclerView get() = fragment.listView
    private fun every(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { x -> listOf(x) + (if (x is PreferenceGroup) every(x) else emptyList()) }
    private fun ShadedActivity.settings() = every(fragment.preferenceScreen)

    /** What is seen: each row's setting and the view that shows it, from the top. */
    @android.annotation.SuppressLint("RestrictedApi") private fun ShadedActivity.rows() = list.run { (0 until childCount).map(::getChildAt).sortedBy { it.y }.map { v -> (adapter as PreferenceGroupAdapter).getItem(getChildAdapterPosition(v))!! to v } }
    /** Everything there is to tell two settings apart. */
    private fun Preference.said() = listOf(javaClass.simpleName, title, summary, isVisible, isEnabled, (this as? SwitchPreferenceCompat)?.isChecked).joinToString("|")
    /** The views by what they show, where that is said only once. */
    private fun ShadedActivity.views() = rows().groupBy { (p, _) -> p.javaClass.simpleName + "|" + p.title }.filterValues { it.size == 1 }.mapValues { it.value.single().second }

    /** Changes a setting and says what became of the page: null if that asks something first, or changes the look of the settings themselves, which then open anew. */
    private fun change(name: String, a: SettingsActivity, at: String, f: () -> Unit): Boolean? {
        val adapter = a.list.adapter; val before = a.views(); val many = a.rows().size
        f(); settle(); if (a.isDestroyed || org.robolectric.shadows.ShadowDialog.getLatestDialog()?.isShowing == true) return null
        assertSame("$at: the list is still the same", adapter, a.list.adapter); val after = a.views()
        for ((k, v) in before) after[k]?.let { assertSame("$at: the row of $k", v, it) }
        assertEquals("$at: all is in place", a.settings().filter { it.isVisible }.map { it.said() }, a.rows().map { it.first.said() })
        assertEquals("$at: nothing is left half faded", emptyList<Any>(), a.rows().filter { (_, v) -> v.alpha != 1f || v.translationY != 0f }.map { it.first.title })
        val changed = many != a.rows().size
        // Which place is shown there is not a setting, and starts from the first.
        if (changed && a.getString(R.string.size_and_names) !in at) assertEquals("$at: as if the page had just been opened", page(name) { b -> b.settings().map { it.said() } }, a.settings().map { it.said() })
        return changed
    }

    /** Goes over some settings of every page. [f] says whether the list changed, or null if the page has to be opened again for the next one. */
    private inline fun <reified T : Preference> each(crossinline f: (String, SettingsActivity, T) -> Boolean?): Pair<Int, List<String>> {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.READ_CALENDAR)
        var changing = 0; val left = ArrayList<String>()
        for (name in Page.TITLES.keys) {
            var next = 0; var more = true
            while (more) page(name) { a ->
                val all = a.settings().filterIsInstance<T>().map { it.title }.distinct(); more = false
                while (next < all.size) {
                    val x = a.settings().filterIsInstance<T>().firstOrNull { it.title == all[next] }; next++; if (x == null) continue
                    val was = f(name, a, x); if (was == true) changing++
                    if (was == null) { left += "$name, ${x.title}"; org.robolectric.shadows.ShadowDialog.getLatestDialog()?.dismiss(); more = true; break }
                }
            }
        }
        return changing to left
    }

    @Test fun switchesChangeOnlyWhatTheyShowAndHide() {
        val (n, left) = each<SwitchPreferenceCompat> { name, a, x ->
            val at = "$name, ${x.title}"; val on = x.isChecked; val was = a.rows().map { it.first.said() }
            fun row() = a.rows().first { (p, _) -> p is SwitchPreferenceCompat && p.title == x.title }
            val changed = change(name, a, at) { row().second.performClick() }
            if (changed != null) {
                // The row that stayed belongs to the new setting now: another tap takes it all back.
                assertEquals("$at was switched", !on, (row().first as SwitchPreferenceCompat).isChecked)
                change(name, a, at) { row().second.performClick() }; assertEquals("$at: and back", was, a.rows().map { it.first.said() })
            }
            changed
        }
        assertEquals("only there do the settings themselves change color", emptyList<String>(), left.filter { !it.startsWith("themes, ") }); assertTrue("switches that show or hide others: $n", n >= 10)
    }

    @Test fun choicesChangeOnlyWhatTheyShowAndHide() {
        val (n, _) = each<androidx.preference.ListPreference> { name, a, x ->
            val at = "$name, ${x.title}"; val was = x.value; var changed: Boolean? = false
            for (v in x.entryValues.map { it.toString() }.filter { it != was } + was) {
                val now = a.settings().filterIsInstance<androidx.preference.ListPreference>().first { it.title == x.title }
                // As its question does it.
                changed = change(name, a, "$at: $v") { if (now.callChangeListener(v)) now.value = v }?.let { it || changed == true }; if (changed == null) break
            }
            changed
        }
        assertTrue("choices that show or hide others: $n", n >= 5)
    }

    /** From one frame to the next: rows may move out of the way, but none that stays may go or fade, even for a moment. */
    @Test fun nothingFlashesOnTheWay() = page("home_cell") { a ->
        val before = a.views(); val label = before.keys.first { it.endsWith("|" + a.getString(R.string.show_labels)) }; val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        for (k in 1..2) {
            val stay = a.views().toMutableMap(); val top = stay.getValue(label).top; stay.getValue(label).performClick(); var frames = 0
            repeat(45) {
                looper.idleFor(16, java.util.concurrent.TimeUnit.MILLISECONDS); frames++; val names = a.settings().map { it.javaClass.simpleName + "|" + it.title }
                for ((n, v) in stay) if (n in names) { assertTrue("$n is there in frame $frames", v.isAttachedToWindow && v.parent === a.list); assertEquals("$n in frame $frames", 1f, v.alpha) }
                assertEquals("above it nothing moves", top.toFloat(), stay.getValue(label).y)
            }
        }
        assertEquals(before.keys, a.views().keys)
    }

    @Test @Config(qualifiers = "w360dp-h480dp-mdpi") fun whatIsLookedAtStaysWhereItIs() = page("icons") { a ->
        val m = a.list.layoutManager as LinearLayoutManager; val title = a.getString(R.string.show_labels)
        fun row() = a.rows().first { it.first.title == title }.second
        val n = (0 until a.list.adapter!!.itemCount).first { (a.list.adapter as PreferenceGroupAdapter).getItem(it)!!.title == title }
        m.scrollToPositionWithOffset(n, 200); settle(); assertEquals(200, row().top)
        val v = row(); v.performClick(); settle(); assertSame(v, row()); assertEquals("the row that was tapped", 200, row().top)
        v.performClick(); settle(); assertEquals("and back", 200, row().top)
    }

    @Test fun aSearchStartsAtTheTop() = page(null) { a ->
        val adapter = a.list.adapter; val field = a.findViewById<android.widget.EditText>(R.id.settings_search)!!; val menu = a.rows().map { it.first.said() }
        field.setText("size"); settle(); val many = a.rows(); assertTrue(many.size > 5); assertSame(adapter, a.list.adapter); assertEquals(0, a.list.getChildAdapterPosition(many.first().second))
        field.setText("sizes"); settle(); assertTrue(a.rows().size < many.size)
        field.setText(""); settle(); assertEquals("the menu again", menu, a.rows().map { it.first.said() }); assertSame(adapter, a.list.adapter)
    }

    @Test fun trialIconsAreNotLostWhenAColorCanBeChosen() = page("fill") { a ->
        fun trial() = a.rows().first { it.first.javaClass.simpleName == "FillRow" }
        val (x, v) = trial(); val order = a.rows().indexOfFirst { it.first === x }
        val paper = a.settings().first { it.title == a.getString(R.string.fill_paper) } as androidx.preference.ListPreference
        assertTrue(paper.callChangeListener("COLOR")); paper.value = "COLOR"; settle(); assertEquals("COLOR", app.prefs[P.fillPaper])
        assertTrue("the color can be chosen", a.settings().any { it.title == a.getString(R.string.background_color) })
        assertSame(x, trial().first); assertSame(v, trial().second); assertEquals(order, a.rows().indexOfFirst { it.first === x })
    }

    @Test fun tabsKeepTheirRows() {
        for (n in 1..3) app.store.save(Group(0, "Tab $n", GroupType.TAB, n))
        ActivityScenario.launch(GroupsActivity::class.java).use { s -> s.onActivity { a ->
            settle(); val adapter = a.list.adapter; val before = a.views(); assertTrue("Preference|Tab 2" in before)
            app.store.groups.first { it.title == "Tab 2" }.let { it.title = "Games"; app.store.save(it) }
            GroupListReload.of(a.fragment); settle(); val after = a.views()
            assertSame(adapter, a.list.adapter); assertTrue("Preference|Games" in after); assertFalse("Preference|Tab 2" in after); assertSame(before["Preference|Tab 1"], after["Preference|Tab 1"]); assertSame(before["Preference|Tab 3"], after["Preference|Tab 3"])
        } }
    }
    private object GroupListReload { fun of(f: PreferenceFragmentCompat) { f.javaClass.getDeclaredMethod("reload").apply { isAccessible = true }.invoke(f) } }
}
