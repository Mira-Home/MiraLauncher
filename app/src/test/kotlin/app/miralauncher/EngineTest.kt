package app.miralauncher

import android.app.AlertDialog.BUTTON_NEUTRAL
import android.app.AlertDialog.BUTTON_POSITIVE
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Moving
import app.miralauncher.model.Engine
import app.miralauncher.model.Engines
import app.miralauncher.model.Kagi
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.online.Online
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.SetupActivity
import app.miralauncher.settings.SortRow
import app.miralauncher.ui.Actions
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PopupMenu
import app.miralauncher.ui.PlaceIcons
import app.miralauncher.ui.drawerColumns
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The places to search: one list in the settings, and what the search makes of it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EngineTest {
    private val app: App get() = androidx.test.core.app.ApplicationProvider.getApplicationContext()
    private val p get() = app.prefs
    private val wiki = Engine("My wiki", "https://wiki.example/?s=%s"); private val birds = Engine("Birds", "https://birds.example/find?q=%s", suggest = "https://birds.example/s?q=%s")

    private fun page(id: String = "search_engines", f: (SettingsScreen) -> Unit): Unit =
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, id)).use { s -> s.onActivity { a -> settle(); f(a) }; Unit }
    private val SettingsScreen.list get() = (supportFragmentManager.fragments.last { it: Fragment -> it is PreferenceFragmentCompat } as PreferenceFragmentCompat)
    private fun every(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) every(it) else listOf(it) }
    private fun SettingsScreen.ids() = every(list.preferenceScreen).filterIsInstance<SortRow>().sortedBy { it.order }.map { it.id }
    private fun SettingsScreen.row(id: String): View {
        list.listView.scrollToPosition(every(list.preferenceScreen).filter { it is SortRow || it.title != null }.size.coerceAtMost(1)); settle()
        for (i in 0 until list.listView.adapter!!.itemCount) { list.listView.scrollToPosition(i); settle(); list.listView.all().firstOrNull { (it.getTag(R.id.sort_row) as? SortRow)?.id == id }?.let { return it } }
        throw AssertionError("no $id")
    }
    private fun card() = ShadowDialog.getLatestDialog() as AlertDialog
    private fun AlertDialog.type(id: Int, s: String) { findViewById<TextView>(id)!!.text = s }
    private fun AlertDialog.press(which: Int) { getButton(which).performClick(); settle() }

    /** A finger that goes down on [v] and moves this far, a little at a time. */
    private fun drag(a: android.app.Activity, v: View, dx: Float, dy: Float) {
        val at = IntArray(2).also(v::getLocationInWindow); val x = at[0] + v.width / 2f; val y = at[1] + v.height / 2f; val t = SystemClock.uptimeMillis()
        fun touch(what: Int, k: Float) { val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), what, x + dx * k, y + dy * k, 0); a.window.decorView.dispatchTouchEvent(e); e.recycle(); shadowOf(android.os.Looper.getMainLooper()).idleFor(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
        touch(MotionEvent.ACTION_DOWN, 0f); for (i in 1..20) touch(MotionEvent.ACTION_MOVE, i / 20f); touch(MotionEvent.ACTION_UP, 1f); settle()
    }

    @Test fun allEnginesAreInOneList() {
        p[P.searchOwn] = setOf(wiki.write(), birds.write()); p[P.searchProvider] = birds.key; p[P.searchMore] = setOf("STORE", "WIKIPEDIA")
        page { a ->
            a.window.decorView.picture("engines"); val all = a.ids()
            assertEquals("the main one is above the others", listOf(birds.key, "STORE"), all.take(2)); assertEquals((Engines.KNOWN.keys + "STORE" + "SYSTEM" + wiki.key + birds.key), all.toSet()); assertEquals("each once", all.size, all.distinct().size)
            fun words(id: String) = a.row(id).all().filterIsInstance<TextView>().map { it.text.toString() }
            val hints = a.getString(R.string.has_suggestions)
            assertEquals(listOf("Birds", "birds.example · $hints"), words(birds.key)); assertEquals(listOf("My wiki", "wiki.example"), words(wiki.key).filter { it.isNotEmpty() }); assertEquals(listOf("Ecosia", hints), words("ECOSIA").filter { it.isNotEmpty() })
            fun tick(id: String) = a.row(id).findViewById<View>(R.id.sort_mark)
            fun on(id: String) = (tick(id) as ViewGroup).all().filterIsInstance<CompoundButton>().single().isChecked
            assertTrue(on("STORE")); assertTrue(on(wiki.key)); assertFalse(on("SPOTIFY")); assertTrue("the main one has a line of its own", a.row(birds.key).all().none { it is CompoundButton })
            tick("SPOTIFY").performClick(); tick(wiki.key).performClick(); tick("STORE").performClick(); settle(); assertTrue(on("SPOTIFY")); assertFalse(on(wiki.key))
            assertEquals(setOf("WIKIPEDIA", "SPOTIFY"), p[P.searchMore]); assertEquals(setOf(wiki.key), p[P.searchOff])
        }
    }

    private fun SettingsScreen.handle(id: String) = shownRows().first { (it.getTag(R.id.sort_row) as SortRow).id == id }.findViewById<View>(R.id.sort_handle)
    /** What is on the screen, from top to bottom. */
    private fun SettingsScreen.shownRows() = list.listView.let { l -> (0 until l.childCount).map(l::getChildAt) }.filter { it.getTag(R.id.sort_row) != null }.sortedBy { it.top }
    /** A finger that is at each of these heights in turn, seen from where it went down, with this much time in between. */
    private fun fling(a: android.app.Activity, v: View, vararg at: Float, gap: Long = 16, up: Boolean = true, /** Where it is let go, if not there. */ end: Float? = null, between: () -> Unit = {}) {
        val o = IntArray(2).also(v::getLocationInWindow); val x = o[0] + v.width / 2f; val y = o[1] + v.height / 2f; val t = SystemClock.uptimeMillis()
        fun touch(what: Int, dy: Float) { val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), what, x, y + dy, 0); a.window.decorView.dispatchTouchEvent(e); e.recycle(); if (gap > 0) shadowOf(android.os.Looper.getMainLooper()).idleFor(gap, java.util.concurrent.TimeUnit.MILLISECONDS) }
        // A row held at the edge scrolls the list with every frame, so frames have to take their time here.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        try { touch(MotionEvent.ACTION_DOWN, 0f); at.forEach { touch(MotionEvent.ACTION_MOVE, it); between() }; if (up) touch(MotionEvent.ACTION_UP, end ?: at.last()) } finally { org.robolectric.shadows.ShadowChoreographer.setPaused(false) }
    }

    /** However fast a finger is, and however far it goes beyond the last place that a row can have. */
    @Test @Config(qualifiers = "w411dp-h1600dp-xhdpi") fun aFastFingerMovesARowToo() {
        page { a ->
            val was = a.ids(); val high = a.row("STORE").height.toFloat(); assertEquals("all are on the screen", was.size, a.shownRows().size)
            fling(a, a.handle("GOOGLE"), -high, -high * 9); settle(); assertEquals("far above the list", listOf("GOOGLE") + (was - "GOOGLE"), a.ids()); assertEquals("GOOGLE", p[P.searchProvider])
            fling(a, a.handle("GOOGLE"), high * 40); settle(); assertEquals("far below it", (was - "GOOGLE") + "GOOGLE", a.ids()); assertEquals("DUCKDUCKGO", p[P.searchProvider])
            // Several movements before anything is drawn.
            val now = a.ids(); fling(a, a.handle(now[8]), -high * .8f, -high * 2.9f, -high * 4.1f, -high * 5f, gap = 0); settle()
            assertEquals("faster than the screen", now.toMutableList().apply { add(3, removeAt(8)) }, a.ids()); assertEquals("and it is kept", a.ids().joinToString("\n"), p[P.searchOrder])
            assertEquals("the rows are where they belong", a.ids(), a.shownRows().map { (it.getTag(R.id.sort_row) as SortRow).id }); assertTrue("nothing is left beside its place", a.shownRows().all { it.translationY == 0f })
        }
    }

    /** So fast that the phone sees it move once, or only that it is let go somewhere else. */
    @Test @Config(qualifiers = "w411dp-h1600dp-xhdpi") fun oneMovementIsEnough() {
        page { a ->
            val was = a.ids(); val high = a.row("STORE").height.toFloat(); val id = was[5]; val rest = was - id; fun at(n: Int) = a.shownRows().first { (it.getTag(R.id.sort_row) as SortRow).id == a.ids()[n] }.top
            for (gap in listOf(0L, 16L)) {
                fling(a, a.handle(id), -high * 9, gap = gap); settle(); assertEquals("$gap: to the top", listOf(id) + rest, a.ids()); assertEquals(id, p[P.searchProvider])
                fling(a, a.handle(id), at(5) - at(0).toFloat(), gap = gap); settle(); assertEquals("$gap: back", was, a.ids()); assertEquals(was.joinToString("\n"), p[P.searchOrder])
                fling(a, a.handle(id), gap = gap, end = -high * 9); settle(); assertEquals("$gap: only let go there", listOf(id) + rest, a.ids())
                fling(a, a.handle(id), high, gap = gap, end = at(5) - at(0).toFloat()); settle(); assertEquals("$gap: let go further on", was, a.ids())
                // A finger that only rests on it changes nothing.
                fling(a, a.handle(id), gap = gap, end = 0f); settle(); assertEquals(was, a.ids())
            }
            assertTrue("nothing is left beside its place", a.shownRows().all { it.translationY == 0f && it.elevation == 0f })
        }
    }

    /** A finger that goes anywhere, at any speed, one row after another. */
    @Test @Config(qualifiers = "w411dp-h700dp-xhdpi") fun anyFingerLeavesTheListInOrder() {
        page { a ->
            val was = a.ids().toSet(); val high = a.row("STORE").height; val by = java.util.Random(7)
            repeat(25) { n ->
                val rows = a.shownRows().filter { it.top >= 0 && it.bottom <= a.list.listView.height }; val v = rows[by.nextInt(rows.size)].findViewById<View>(R.id.sort_handle)
                fling(a, v, *FloatArray(1 + by.nextInt(9)) { (by.nextInt(24) - 12) * high * by.nextFloat() }, gap = if (by.nextInt(3) == 0) 0 else 16); if (by.nextBoolean()) settle()
                assertEquals("$n: some are gone, or there twice", was.size, a.ids().size); assertEquals("$n", was, a.ids().toSet()); assertEquals("$n: not kept", a.ids().first(), p[P.searchProvider])
            }
            settle(); assertEquals("the rows are not where they belong", a.shownRows().map { (it.getTag(R.id.sort_row) as SortRow).id }, a.ids().filter { id -> a.shownRows().any { (it.getTag(R.id.sort_row) as SortRow).id == id } })
            assertTrue("one is left beside its place", a.shownRows().all { it.translationY == 0f && it.elevation == 0f }); a.window.decorView.picture("engines-after-many")
        }
    }

    /** What is dragged stays one row on a ground of its own, and the others are not made anew for each place it passes. */
    @Test @Config(qualifiers = "w411dp-h1600dp-xhdpi") fun rowsStayWhatTheyAreWhileOneIsDragged() {
        page { a ->
            val high = a.row("STORE").height.toFloat(); val v = a.handle(a.ids()[9]); val row = generateSequence(v.parent as View) { it.parent as? View }.first { it.getTag(R.id.sort_row) != null }
            val parts = a.shownRows().associate { (it.getTag(R.id.sort_row) as SortRow).id to (it as ViewGroup).getChildAt(0) }; var ground: android.graphics.drawable.Drawable? = null
            fling(a, v, *(1..12).map { -high * it / 2 }.toFloatArray(), up = false) { if (ground == null) ground = row.background else assertSame("its ground is gone", ground, row.background) }
            a.window.decorView.picture("engines-while-dragged")
            assertEquals("rows were made anew", emptyList<String>(), a.shownRows().map { (it.getTag(R.id.sort_row) as SortRow).id to (it as ViewGroup).getChildAt(0) }.filter { (id, x) -> parts[id] !== x }.map { it.first })
        }
    }

    /** The next one is taken while the last one is still on its way to its place. */
    @Test @Config(qualifiers = "w411dp-h1600dp-xhdpi") fun oneRowRightAfterAnother() {
        page { a ->
            val was = a.ids(); val high = a.row("STORE").height.toFloat()
            fling(a, a.handle(was[4]), high, high * 2); assertEquals("the first is kept at once", a.ids().joinToString("\n"), p[P.searchOrder]); val first = a.ids(); assertNotEquals(was, first)
            fling(a, a.handle(was[9]), high, high * 3); settle(); assertNotEquals(first, a.ids()); assertEquals("the second too", a.ids().joinToString("\n"), p[P.searchOrder])
            // Also if the first makes another engine the main one, for which the page is built anew.
            fling(a, a.handle(was[2]), -high, -high * 9); val main = a.ids(); assertEquals(was[2], p[P.searchProvider]); fling(a, a.handle(was[7]), high, high * 2); settle()
            assertNotEquals(main, a.ids()); assertEquals("nor is it lost then", a.ids().joinToString("\n"), p[P.searchOrder]); assertEquals(was[2], a.ids().first()); assertEquals(was.toSet(), a.ids().toSet())
        }
    }

    @Test fun theHandleMovesAnEngine() {
        p[P.searchOwn] = setOf(wiki.write())
        page { a ->
            val was = a.ids(); val row = a.row("STORE"); val high = row.height.toFloat(); assertEquals(listOf("DUCKDUCKGO", "STORE", "GOOGLE", "WIKIPEDIA"), was.take(4))
            drag(a, row.findViewById(R.id.sort_handle), 0f, high * 2.2f); a.window.decorView.picture("engines-moved")
            assertEquals(listOf("DUCKDUCKGO", "GOOGLE", "WIKIPEDIA", "STORE"), a.ids().take(4)); assertEquals(a.ids().joinToString("\n"), p[P.searchOrder]); assertEquals("the rest is where it was", was.drop(4), a.ids().drop(4))
            assertEquals("and so are the rows", listOf("DuckDuckGo", "Google", "Wikipedia", a.getString(R.string.app_store)), a.list.listView.let { l -> (0 until l.childCount).map(l::getChildAt).filter { it.getTag(R.id.sort_row) != null }.sortedBy { it.top }.take(4).map { r -> r.all().filterIsInstance<TextView>().first { it !is CompoundButton }.text.toString() } })
            drag(a, a.row("STORE").findViewById(R.id.sort_handle), 0f, -high * 2.2f); assertEquals(was, a.ids())
        }
    }

    @Test fun ownEnginesCanBeSwipedAwayAndComeBack() {
        for (way in listOf(1, -1)) {
            p[P.searchOwn] = setOf(wiki.write(), birds.write()); p[P.searchOff] = setOf(birds.key); p[P.searchProvider] = birds.key; p[P.searchOrder] = "${birds.key}\nSTORE\n${wiki.key}"
            page { a ->
                val wide = a.row(birds.key).width * .8f; val was = a.ids(); drag(a, a.row("STORE"), way * wide, 0f); assertEquals("what Mira brings stays", was, a.ids())
                drag(a, a.row(birds.key), way * wide, 0f); a.window.decorView.picture("engine-gone")
                assertEquals("the usual one takes its place", listOf(P.searchProvider.default) + (was - birds.key - P.searchProvider.default), a.ids()); assertEquals(setOf(wiki.write()), p[P.searchOwn]); assertEquals(P.searchProvider.default, p[P.searchProvider])
                a.press(R.string.undo); assertEquals(was, a.ids()); assertEquals(setOf(wiki.write(), birds.write()), p[P.searchOwn]); assertEquals(birds.key, p[P.searchProvider]); assertEquals(setOf(birds.key), p[P.searchOff])
                assertEquals("where it was", 0f, a.row(birds.key).translationX)
            }
        }
    }

    @Test fun anEngineIsAddedAndChanged() = page { a ->
        fun add() { every(a.list.preferenceScreen).first { it.title == a.getString(R.string.new_engine) }.performClick(); settle() }
        add(); val d = card(); d.type(R.id.edit_name, "Kagi"); d.type(R.id.engine_url, "https://kagi.example/search"); d.press(BUTTON_POSITIVE); assertTrue("stays open until it is right", d.isShowing); assertTrue(p[P.searchOwn].isEmpty())
        d.type(R.id.engine_url, "https://kagi.example/search?q=%s"); d.type(R.id.engine_suggest, "kagi.example"); d.press(BUTTON_POSITIVE); assertTrue("neither may this be wrong", d.isShowing)
        d.type(R.id.engine_suggest, "https://kagi.example/s?q=%s"); d.window!!.decorView.picture("engine-card"); d.findViewById<View>(R.id.engine_main)!!.performClick(); settle(); assertFalse(d.isShowing)
        assertEquals(listOf("Kagi" to "https://kagi.example/search?q=%s"), Engine.all(p).map { it.name to it.url }); assertEquals("https://kagi.example/s?q=%s", Engine.all(p).single().suggest); assertEquals("own:Kagi", p[P.searchProvider])
        assertTrue("its suggestions can be turned on", every(a.list.preferenceScreen).any { it.title == a.getString(R.string.suggestions) })
        a.row("own:Kagi").performClick(); settle(); card().run { assertEquals("Kagi", findViewById<TextView>(R.id.edit_name)!!.text.toString()); assertEquals("https://kagi.example/s?q=%s", findViewById<TextView>(R.id.engine_suggest)!!.text.toString()); type(R.id.edit_name, "Kagi 2"); assertNull("it is that already", findViewById(R.id.engine_main)); press(BUTTON_POSITIVE) }
        assertEquals("own:Kagi 2", p[P.searchProvider]); assertEquals("own:Kagi 2", a.ids().first()); Engines.lead(app, p, "BING")
        a.row("own:Kagi 2").performClick(); settle(); card().findViewById<CompoundButton>(R.id.engine_shown)!!.isChecked = false; card().press(BUTTON_POSITIVE); assertEquals(setOf("own:Kagi 2"), p[P.searchOff]); assertEquals("BING", p[P.searchProvider])
        a.row("own:Kagi 2").performClick(); settle(); card().press(BUTTON_NEUTRAL); assertTrue(p[P.searchOwn].isEmpty())
    }

    private fun look(b: android.graphics.Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList()

    /** What Mira brings can have another icon, too. The picker offers what icon packs have for the app that belongs to it. */
    @Test fun anyOfThemCanHaveAnotherIcon() = page { a ->
        val red = Icons.png(android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }); val looks = PlaceIcons(app); val usual = look(looks.icon("WIKIPEDIA"))
        fun change(to: ByteArray?, then: Int): AlertDialog { a.row("WIKIPEDIA").performClick(); settle(); val d = card(); assertTrue("Wikipedia" in d.window!!.decorView.all().filterIsInstance<TextView>().map { "${it.text}" }); val pen = d.findViewById<View>(R.id.edit_icon)!!; val was = pen.all().filterIsInstance<android.widget.ImageView>().first().drawable
            pen.performClick(); val asked = shadowOf(a).nextStartedActivityForResult; assertEquals("org.wikipedia", android.content.ComponentName.unflattenFromString(asked.intent.getStringExtra(PickerActivity.EXTRA_APP)!!)!!.packageName)
            shadowOf(a).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().apply { if (to != null) putExtra(PickerActivity.RESULT_ICON, to) }); settle(); assertNotSame("it is seen at once", was, pen.all().filterIsInstance<android.widget.ImageView>().first().drawable)
            if (to != null) d.window!!.decorView.picture("engine-icon"); d.press(then); return d }
        change(red, AlertDialog.BUTTON_NEGATIVE); assertTrue("not wanted after all", p[P.searchIcons].isEmpty()); assertEquals(usual, look(looks.icon("WIKIPEDIA")))
        change(red, BUTTON_POSITIVE); val now = looks.icon("WIKIPEDIA"); assertEquals(android.graphics.Color.RED, now.getPixel(now.width / 2, now.height / 2)); assertArrayEquals(red, Engines.icon(p, "WIKIPEDIA")); assertNull(Engines.icon(p, "MAPS")); assertTrue("a different one each", look(looks.icon("MAPS")) != look(now))
        assertTrue("in the list as well", a.row("WIKIPEDIA").all().filterIsInstance<android.widget.ImageView>().any { v -> (v.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap === now }); a.window.decorView.picture("engines-own-icon")
        change(null, BUTTON_POSITIVE); assertTrue("back to the usual one", p[P.searchIcons].isEmpty()); assertEquals(usual, look(looks.icon("WIKIPEDIA")))
    }

    /** Packs go by the apps they have icons for. That of a place to search will do for it, even if the app is not here. */
    @Test fun anIconPackHasIconsForThem() {
        val pack = IconPack(app.packageName, app.resources).apply { parse(org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources><item component=\"ComponentInfo{org.wikipedia/org.wikipedia.main.MainActivity}\" drawable=\"ic_lock\"/></resources>".reader()) }) }
        val looks = PlaceIcons(app); val wiki = look(looks.icon("WIKIPEDIA")); val maps = look(looks.icon("MAPS")); assertNull("only a logo", looks.picture("WIKIPEDIA"))
        app.icons.let { i -> i.javaClass.getDeclaredField("pack").apply { isAccessible = true }.set(i, pack); i.forgetAll() }; assertNotNull(looks.picture("WIKIPEDIA")); assertNotEquals(wiki, look(looks.icon("WIKIPEDIA"))); assertEquals("the pack has none", maps, look(looks.icon("MAPS")))
        val own = Moving.own("clock-dark").bytes(); Engines.icon(p, "WIKIPEDIA", own); assertSame("what the user chose comes first", app.icons.picked(own), looks.picture("WIKIPEDIA"))
        // Every place that Mira brings a logo for has an app, but for Startpage.
        assertEquals(setOf("STARTPAGE"), Engines.KNOWN.keys - Engines.APPS.keys)
    }

    /** The place at the top is that of the main one, whichever way another gets there. */
    @Test fun whatIsAtTheTopIsTheMainOne() {
        p[P.searchOwn] = setOf(wiki.write()); p[P.searchMore] = setOf("STORE", "GOOGLE", "DUCKDUCKGO")
        page { a ->
            fun ticks(id: String) = a.row(id).all().any { it is CompoundButton }
            fun top() = a.list.listView.let { l -> l.scrollToPosition(0); settle(); a.list.preferenceScreen.run { (0 until preferenceCount).map(::getPreference) }.filter { !it.title.isNullOrEmpty() }.sortedBy { it.order }.map { "${it.title}" } }
            val heads = listOf(R.string.main_engine, R.string.engines_below).map(a::getString); assertEquals(listOf(heads[0], "DuckDuckGo", a.getString(R.string.suggestions), heads[1], a.getString(R.string.app_store), "Google"), top().take(6)); a.window.decorView.picture("engines-main")
            // Past a heading, and past what belongs to the main one.
            fun at(id: String) = IntArray(2).also(a.row(id)::getLocationInWindow)[1]
            a.row("DUCKDUCKGO")
            drag(a, a.row("GOOGLE").findViewById(R.id.sort_handle), 0f, (at("DUCKDUCKGO") - at("GOOGLE")).toFloat()); a.window.decorView.picture("engines-main-dragged")
            assertEquals("GOOGLE", p[P.searchProvider]); assertEquals("the others stay in order", listOf("GOOGLE", "DUCKDUCKGO", "STORE", "WIKIPEDIA"), a.ids().take(4)); assertEquals(listOf(heads[0], "Google", a.getString(R.string.suggestions), heads[1], "DuckDuckGo"), top().take(5))
            assertFalse("it has no box", ticks("GOOGLE")); assertTrue("the one before has", ticks("DUCKDUCKGO"))
            drag(a, a.row("GOOGLE").findViewById(R.id.sort_handle), 0f, (at("DUCKDUCKGO") - at("GOOGLE")).toFloat()); assertEquals("down again", listOf("DUCKDUCKGO", "GOOGLE", "STORE"), a.ids().take(3)); assertEquals("DUCKDUCKGO", p[P.searchProvider])

            a.row("WIKIPEDIA").performClick(); settle(); card().window!!.decorView.picture("engine-known"); card().findViewById<CompoundButton>(R.id.engine_shown)!!.isChecked = true; card().findViewById<View>(R.id.engine_main)!!.performClick(); settle(); assertFalse(card().isShowing)
            assertEquals("WIKIPEDIA", p[P.searchProvider]); assertEquals(listOf("WIKIPEDIA", "DUCKDUCKGO", "GOOGLE", "STORE"), a.ids().take(4)); assertTrue("what was changed along with it is kept", "WIKIPEDIA" in p[P.searchMore])
            a.row("WIKIPEDIA").performClick(); settle(); card().window!!.decorView.picture("engine-is-main"); assertNull("it is that already", card().findViewById(R.id.engine_main)); assertNull(card().findViewById(R.id.engine_shown)); card().press(BUTTON_POSITIVE); assertEquals("WIKIPEDIA", p[P.searchProvider])
            a.row(wiki.key).performClick(); settle(); card().type(R.id.engine_url, "nothing"); card().findViewById<View>(R.id.engine_main)!!.performClick(); settle(); assertTrue("stays open until it is right", card().isShowing); assertEquals("WIKIPEDIA", p[P.searchProvider])
            card().type(R.id.engine_url, wiki.url); card().findViewById<View>(R.id.engine_main)!!.performClick(); settle(); assertEquals(wiki.key, p[P.searchProvider]); assertEquals(listOf(wiki.key, "WIKIPEDIA"), a.ids().take(2))
            a.row("SYSTEM").performClick(); settle(); card().findViewById<View>(R.id.engine_main)!!.performClick(); settle(); assertEquals("the phone's own search is one of them", "SYSTEM", p[P.searchProvider])
        }
        p[P.searchProvider] = "own:gone"; assertEquals("the usual one, if it is gone", P.searchProvider.default, Engines.main(app, p)); assertEquals(P.searchProvider.default, Engines.keys(app, p).first())
    }

    /** What is pasted has a beginning of its own. */
    @Test fun anAddressBeginsOnlyOnce() = page { a ->
        every(a.list.preferenceScreen).first { it.title == a.getString(R.string.new_engine) }.performClick(); settle(); val field = card().findViewById<android.widget.EditText>(R.id.engine_url)!!
        fun paste(s: String, now: String = "https://", from: Int = now.length, to: Int = from): String { field.setText(""); field.setText(now); field.requestFocus(); field.setSelection(from, to); (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("", s)); field.onTextContextMenuItem(android.R.id.paste); settle(); return field.text.toString() }
        assertEquals("https://", field.text.toString()); assertEquals("https://", paste("")); val x = "wiki.example/?s=%s"
        for (way in listOf("https", "http", "ftp", "HTTPS")) { assertEquals("$way://$x", paste("$way://$x")); assertEquals("in front of it", "$way://$x", paste("$way://$x", from = 0)); assertEquals("over it", "$way://$x", paste("$way://$x", from = 0, to = 8)); assertEquals("in the middle", "$way://$x", paste("$way://$x", from = 5)) }
        assertEquals("with a gap", "https://$x", paste(" https://$x\n")); assertEquals("without one", "https://$x", paste(x)); assertEquals("an address can hold another", "https://a.example/https://$x", paste("https://$x", "https://a.example/")); assertEquals("https://a.example/?q=%s", paste("?q=%s", "https://a.example/"))
        field.setText("https://"); for (c in "http://a") field.append("$c"); assertEquals("typed", "http://a", field.text.toString()); assertEquals("the cursor is where one goes on", field.length(), field.selectionStart)
    }

    /** Kagi wants to know who searches, unless Privacy Pass is to keep that from it. */
    @Test fun aLinkSignsInToKagi() {
        val token = "aB3dE5fG7hJ9kL1m.nP3qR5sT7uV9wX1y-Z_2"
        for (x in listOf("https://kagi.com/search?token=$token", " https://kagi.com/search?token=$token&q=%s\n", "https://kagi.com/search?q=%s&token=$token", "kagi.com/search?token=$token", token)) assertEquals(x, token, Kagi.read(x))
        assertEquals("", Kagi.read("  ")); for (x in listOf("https://kagi.com/settings/user_details", "https://kagi.com/search?q=%s", "https://kagi.example/search?token=$token", "https://kagi.com/search?token=", "hello", "https://kagi.com.evil.example/?token=$token")) assertNull(x, Kagi.read(x))
        assertEquals("what is odd arrives as it was", "a+b/c=d+e/f=g+h/i=j", Kagi.read(Kagi.link("a+b/c=d+e/f=g+h/i=j")))
        val plain = Actions.PROVIDERS.getValue("KAGI").second; assertEquals("https://kagi.com/search?q=%s", plain); assertEquals("who has none is signed in by the browser", plain, Kagi.address(app, p, plain))
        page { a ->
            val needs = a.getString(R.string.kagi_account); fun words() = a.row("KAGI").all().filterIsInstance<TextView>().joinToString { it.text }
            assertTrue(needs in words())
            a.row("KAGI").performClick(); settle(); val d = card(); d.window!!.decorView.picture("engine-kagi"); val field = d.findViewById<TextView>(R.id.kagi_link)!!; assertTrue("nobody can read it over a shoulder", field.transformationMethod is android.text.method.PasswordTransformationMethod)
            generateSequence(d.window!!.decorView.all().first { (it as? TextView)?.text?.toString() == a.getString(R.string.kagi_get, "kagi.com") }) { it.parent as? View }.first { it.isClickable }.performClick(); assertEquals(Kagi.ACCOUNT, shadowOf(a).nextStartedActivity.dataString)
            field.text = "https://kagi.com/settings"; d.press(BUTTON_POSITIVE); assertTrue("stays open until it is right", d.isShowing); assertEquals("", Kagi.token(app))
            field.text = "https://kagi.com/search?token=$token&q=%s"; d.findViewById<View>(R.id.engine_main)!!.performClick(); settle(); assertFalse(d.isShowing); assertEquals(token, Kagi.token(app)); assertEquals("KAGI", p[P.searchProvider]); assertFalse(needs in words())
            assertEquals("https://kagi.com/search?token=$token&q=%s", Kagi.address(app, p, plain)); assertEquals("https://kagi.com/api/autosuggest?q=%s", Engines.suggests(p, "KAGI")); Online.SUGGEST.allow(app, true, "kagi.com")
            // Its other server is asked only after another yes.
            a.row("KAGI").performClick(); settle(); card().run { assertEquals("https://kagi.com/search?token=$token", findViewById<TextView>(R.id.kagi_link)!!.text.toString()); findViewById<CompoundButton>(R.id.kagi_pass)!!.isChecked = true; press(BUTTON_POSITIVE) }
            assertEquals(plain, Kagi.address(app, p, plain)); assertEquals("https://kagisuggest.com/api/autosuggest?q=%s", Engines.suggests(p, "KAGI")); assertFalse(Online.SUGGEST.allowed(app, "kagisuggest.com"))
            assertTrue(a.getString(R.string.suggestions_tells, "kagisuggest.com") in card().window!!.decorView.all().filterIsInstance<TextView>().map { "${it.text}" }); card().press(BUTTON_POSITIVE); assertTrue(Online.SUGGEST.allowed(app, "kagisuggest.com"))
            assertEquals("it is not lost", token, Kagi.token(app))
        }
        assertFalse("in a report", token in Report.write(app)); assertTrue("in the settings, which are what a backup has", p.sp.all.values.none { token in "$it" })
        for (x in listOf("phone_backup", "data_extraction")) { val all = java.io.File("src/main/res/xml/$x.xml").takeIf { it.exists() } ?: java.io.File("app/src/main/res/xml/$x.xml"); val s = all.readText(); assertEquals("Android's own backup", Regex("domain=\"sharedpref\" path=\"\\.\"").findAll(s).count(), Regex("<exclude domain=\"sharedpref\" path=\"kagi.xml\"").findAll(s).count()) }
        Kagi.keep(app, ""); assertEquals("", Kagi.token(app))
    }

    @Test fun theSetupAsksForTheLinkToo() = ActivityScenario.launch(SetupActivity::class.java).use { s -> s.onActivity { a ->
        settle(); a.press(R.string.start_fresh); a.press(R.string.next); val page = a.supportFragmentManager.findFragmentById(R.id.setup_page) as PreferenceFragmentCompat; val before = ShadowDialog.getLatestDialog()
        fun choose(key: String) { every(page.preferenceScreen).first { it.key == P.searchProvider.key }.run { this as androidx.preference.ListPreference; assertTrue(key in entryValues); if (callChangeListener(key)) value = key }; settle() }
        choose("BRAVE"); assertSame("nothing to ask", before, ShadowDialog.getLatestDialog()); choose("KAGI"); card().findViewById<TextView>(R.id.kagi_link)!!.text = "aB3dE5fG7hJ9kL1m.nP3qR5s"; card().press(BUTTON_POSITIVE); assertEquals("aB3dE5fG7hJ9kL1m.nP3qR5s", Kagi.token(app))
        val asked = ShadowDialog.getLatestDialog(); choose("GOOGLE"); choose("KAGI"); assertSame("only once", asked, ShadowDialog.getLatestDialog()); assertEquals("KAGI", Engines.main(app, p))
    }; Unit }

    @Test fun aSearchWithKagiCarriesTheLink() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 36); install("t.a" to "One"); p[P.onboarded] = true; p[P.searchProvider] = "KAGI"; Kagi.keep(app, "aB3dE5fG7hJ9kL1m.nP3qR5s")
        launcher { a -> a.openSearch("50% of a & b"); settle(); a.picture("kagi-search"); a.press(a.getString(R.string.search_query, "50% of a & b")); assertEquals("https://kagi.com/search?token=aB3dE5fG7hJ9kL1m.nP3qR5s&q=50%25%20of%20a%20%26%20b", next(a).dataString)
            p[P.searchKagiPass] = true; a.actions.webSearch("b"); assertEquals("https://kagi.com/search?q=b", next(a).dataString) }
    }

    /** One address of the user's had a setting of its own before, and imports brought engines that Mira has itself. */
    @Test fun whatWasChosenBeforeIsInTheList() {
        p.sp.edit().putString("search_provider", "CUSTOM").putString("search_provider_url", "https://www.birds.example/find?q=%s").putStringSet("search_own_providers", setOf("Google\thttps://www.google.com/search?q=%s", wiki.write())).putStringSet("search_more_providers", setOf("STORE")).commit()
        val now = Prefs(app); val e = Engine.of(now, now[P.searchProvider])!!; assertEquals("birds.example" to "https://www.birds.example/find?q=%s", e.name to e.url)
        assertEquals("Google is not there twice", setOf("birds.example", "My wiki"), Engine.all(now).map { it.name }.toSet()); assertEquals(setOf("STORE", "GOOGLE"), now[P.searchMore])
        p.sp.edit().clear().putString("search_provider", "CUSTOM").commit(); assertEquals("no address was typed", P.searchProvider.default, Prefs(app)[P.searchProvider])
    }

    /** Only for looking at: dark, in cards and in a window, with as many as somebody may have. */
    @Test fun howTheSearchLooks() {
        if (System.getenv("PICTURES") == null) return; assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        install("t.a" to "Calendar", "t.b" to "Calculator", "t.c" to "Camera", "t.d" to "Call log"); p[P.onboarded] = true; p[P.nightMode] = "ALWAYS"; p[P.iconShape] = "SQUIRCLE"; p[P.drawerCols] = 5
        p[P.searchOwn] = listOf("Recipes", "Dictionary", "Trains", "Library", "Films", "Kagi", "Films (old)", "Radio").map { Engine(it, "https://${it.lowercase().filter(Char::isLetter)}.example/?q=%s").write() }.toSet(); p[P.searchMore] = setOf("STORE", "GOOGLE", "WIKIPEDIA", "MAPS", "YOUTUBE", "SPOTIFY", "CLAUDE", "CHATGPT", "PERPLEXITY")
        for (cards in listOf(false, true)) { p[P.searchCards] = cards; p[P.searchWindow] = cards
            launcher { a -> a.openSearch("ca"); settle(); a.picture("look-$cards"); a.places().last().performClick(); settle(); a.picture("look-$cards-all"); a.closeSearch(false) } }
        page { a -> a.window.decorView.picture("look-engines"); a.row("own:Kagi").performClick(); settle(); card().window!!.decorView.picture("look-engine") }
    }

    private fun LauncherActivity.places() = findViewById<ViewGroup>(R.id.search_places)?.all().orEmpty().filterIsInstance<IconView>()
    private fun next(a: LauncherActivity) = generateSequence { shadowOf(a).nextStartedActivity }.last()

    @Test fun theSearchHasAGridOfThem() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        install("t.a" to "One", "t.b" to "Onto"); p[P.onboarded] = true; p[P.drawerCell.label] = false
        p[P.searchOwn] = setOf(wiki.write(), birds.write()); p[P.searchMore] = setOf("STORE", "WIKIPEDIA"); p[P.searchProvider] = "BRAVE"
        launcher { a ->
            a.openSearch("on"); settle(); a.picture("places-few"); val store = a.getString(R.string.app_store)
            assertEquals(listOf(store, "Wikipedia", "Birds", "My wiki"), a.places().map { it.label }); assertTrue("the names show, whatever apps do", a.places().all { it.style.label && it.icon != null })
            a.places()[3].performClick(); assertEquals("https://wiki.example/?s=on", next(a).dataString); a.places()[0].performClick(); assertEquals("market://search?q=on", next(a).dataString)
            a.places()[0].performLongClick(); assertEquals("asks which store", Intent.ACTION_CHOOSER, next(a).action); a.closeSearch(false); settle()

            p[P.searchMore] = Engines.KNOWN.keys + "STORE"; p[P.searchOrder] = "SPOTIFY\nMAPS"; val cols = p.drawerColumns(a); a.openSearch("on"); settle(); a.picture("places-many")
            val more = a.getString(R.string.more); assertEquals("one line of them", cols, a.places().size); assertEquals(listOf("Spotify", "Maps", store), a.places().take(3).map { it.label }); assertEquals(more, a.places().last().label)
            a.places().last().performClick(); settle(); a.picture("places-all"); val all = a.places().map { it.label }
            assertEquals("all but the main one", Engines.KNOWN.size + 3 - 1, all.size); assertFalse("Brave" in all); assertFalse(more in all)
            a.shown().filterIsInstance<android.widget.EditText>().first().setText("one"); settle(); assertEquals("they stay while more is typed", all, a.places().map { it.label })
            a.press(a.getString(R.string.search_query, "one")); assertEquals("search.brave.com", next(a).data!!.host)
        }
    }

    @Test fun aChatBeginsWithWhatWasTyped() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 36); install("t.a" to "One"); p[P.onboarded] = true; val q = "why is Mira red & what's 50% of it?"; val sent = "why%20is%20Mira%20red%20%26%20what's%2050%25%20of%20it%3F"
        launcher { a ->
            fun ask(key: String): Intent { a.actions.search(key, q); return next(a) }
            assertEquals("https://chatgpt.com/?q=$sent", ask("CHATGPT").dataString); assertEquals("https://www.perplexity.ai/search?q=$sent", ask("PERPLEXITY").dataString)
            assertEquals("without the app", "https://claude.ai/new?q=$sent", ask("CLAUDE").dataString)
            val i = ActivityInfo().apply { packageName = "com.anthropic.claude"; name = "x.Main"; exported = true; applicationInfo = ApplicationInfo().apply { packageName = "com.anthropic.claude"; flags = ApplicationInfo.FLAG_INSTALLED } }
            shadowOf(app.packageManager).addOrUpdateActivity(i); shadowOf(app.packageManager).addIntentFilterForActivity(android.content.ComponentName(i.packageName, i.name), android.content.IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("claude") })
            ask("CLAUDE").let { assertEquals("claude://claude.ai/new?q=$sent", it.dataString); assertEquals("and no other app gets it", "com.anthropic.claude", it.`package`); assertEquals(q, it.data!!.getQueryParameter("q")) }
        }
    }

    @Test fun theMenuOfTheDrawerIsUpToTheUser() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 36); install("t.a" to "One"); p[P.onboarded] = true
        fun menu(a: LauncherActivity): List<String> { a.openDrawer(); settle(); val before = a.texts(); a.shown().first { it.contentDescription == a.getString(R.string.more) }.performClick(); settle(); a.picture("drawer-menu"); return a.texts() - before.toSet() }
        launcher { a -> assertEquals(listOf(R.string.drawer_settings, R.string.tabs_and_folders, R.string.menu_settings).map(a::getString), menu(a))
            // Each with the symbol that it has where it is chosen.
            fun symbols() = a.shown().filterIsInstance<PopupMenu>().single().all().filterIsInstance<ImageView>().map { shadowOf(it.drawable).createdFromResId }
            assertEquals(listOf(R.drawable.ic_page_drawer, R.drawable.ic_folders, R.drawable.ic_settings), symbols()) }
        page("drawer_menu") { a ->
            a.window.decorView.picture("drawer-menu-settings"); assertEquals(listOf("DRAWER", "GROUPS", "SETTINGS", "NEW", "HIDDEN", "SEARCH", "STORE"), a.ids())
            a.row("NEW").performClick(); a.row("DRAWER").performClick(); settle(); drag(a, a.row("NEW").findViewById(R.id.sort_handle), 0f, -a.row("NEW").height * 3.2f)
        }
        assertEquals("NEW -DRAWER GROUPS SETTINGS -HIDDEN -SEARCH -STORE", p[P.drawerEntries])
        launcher { a -> assertEquals(listOf(R.string.new_folder_or_tab, R.string.tabs_and_folders, R.string.menu_settings).map(a::getString), menu(a)); a.press(R.string.new_folder_or_tab); settle()
            (ShadowDialog.getLatestDialog() as android.app.AlertDialog).run { findViewById<TextView>(R.id.edit_name).text = "Bills"; getButton(BUTTON_POSITIVE).performClick() }; settle(); assertEquals(listOf("Bills"), app.store.groups.map { it.title }) }
        p[P.drawerEntries] = "-DRAWER"; launcher { a -> a.openDrawer(); settle(); assertTrue("nothing to show, so no button", a.shown().none { it.contentDescription == a.getString(R.string.more) }) }
    }
}
