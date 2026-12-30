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
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.preference.ListPreference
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
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.SortRow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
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
            assertEquals("the app store comes first", "STORE", all.first()); assertEquals((Engines.KNOWN.keys + "STORE" + wiki.key + birds.key), all.toSet()); assertEquals("each once", all.size, all.distinct().size)
            fun words(id: String) = a.row(id).all().filterIsInstance<TextView>().map { it.text.toString() }
            val main = a.getString(R.string.main_engine); val hints = a.getString(R.string.has_suggestions)
            assertEquals(listOf("Birds", "$main · birds.example · $hints"), words(birds.key)); assertEquals(listOf("My wiki", "wiki.example"), words(wiki.key).filter { it.isNotEmpty() }); assertEquals(listOf("Ecosia", hints), words("ECOSIA").filter { it.isNotEmpty() })
            fun tick(id: String) = a.row(id).findViewById<View>(R.id.sort_mark)
            fun on(id: String) = (tick(id) as ViewGroup).all().filterIsInstance<CompoundButton>().single().isChecked
            assertTrue(on("STORE")); assertTrue(on(wiki.key)); assertFalse(on("SPOTIFY")); assertTrue("the main one has a line of its own", a.row(birds.key).all().none { it is CompoundButton })
            tick("SPOTIFY").performClick(); tick(wiki.key).performClick(); tick("STORE").performClick(); settle(); assertTrue(on("SPOTIFY")); assertFalse(on(wiki.key))
            assertEquals(setOf("WIKIPEDIA", "SPOTIFY"), p[P.searchMore]); assertEquals(setOf(wiki.key), p[P.searchOff])
        }
    }

    @Test fun theHandleMovesAnEngine() {
        p[P.searchOwn] = setOf(wiki.write())
        page { a ->
            val was = a.ids(); val row = a.row(was[0]); val high = row.height.toFloat(); assertEquals(listOf("STORE", "GOOGLE", "WIKIPEDIA"), was.take(3))
            drag(a, row.findViewById(R.id.sort_handle), 0f, high * 2.2f); a.window.decorView.picture("engines-moved")
            assertEquals(listOf("GOOGLE", "WIKIPEDIA", "STORE"), a.ids().take(3)); assertEquals(a.ids().joinToString("\n"), p[P.searchOrder]); assertEquals("the rest is where it was", was.drop(3), a.ids().drop(3))
            assertEquals("and so are the rows", listOf("Google", "Wikipedia", a.getString(R.string.app_store)), a.list.listView.let { l -> (0 until l.childCount).map(l::getChildAt).filter { it.getTag(R.id.sort_row) != null }.sortedBy { it.top }.take(3).map { r -> r.all().filterIsInstance<TextView>().first { it !is CompoundButton }.text.toString() } })
            drag(a, a.row("STORE").findViewById(R.id.sort_handle), 0f, -high * 2.2f); assertEquals(was, a.ids())
        }
    }

    @Test fun ownEnginesCanBeSwipedAwayAndComeBack() {
        for (way in listOf(1, -1)) {
            p[P.searchOwn] = setOf(wiki.write(), birds.write()); p[P.searchOff] = setOf(birds.key); p[P.searchProvider] = birds.key; p[P.searchOrder] = "${birds.key}\nSTORE\n${wiki.key}"
            page { a ->
                val wide = a.row(birds.key).width * .8f; val was = a.ids(); drag(a, a.row("STORE"), way * wide, 0f); assertEquals("what Mira brings stays", was, a.ids())
                drag(a, a.row(birds.key), way * wide, 0f); a.window.decorView.picture("engine-gone")
                assertEquals(was - birds.key, a.ids()); assertEquals(setOf(wiki.write()), p[P.searchOwn]); assertEquals(P.searchProvider.default, p[P.searchProvider])
                a.press(R.string.undo); assertEquals(was, a.ids()); assertEquals(setOf(wiki.write(), birds.write()), p[P.searchOwn]); assertEquals(birds.key, p[P.searchProvider]); assertEquals(setOf(birds.key), p[P.searchOff])
                assertEquals("where it was", 0f, a.row(birds.key).translationX)
            }
        }
    }

    @Test fun anEngineIsAddedAndChanged() = page { a ->
        fun add() { every(a.list.preferenceScreen).first { it.title == a.getString(R.string.new_engine) }.performClick(); settle() }
        add(); val d = card(); d.type(R.id.edit_name, "Kagi"); d.type(R.id.engine_url, "https://kagi.example/search"); d.press(BUTTON_POSITIVE); assertTrue("stays open until it is right", d.isShowing); assertTrue(p[P.searchOwn].isEmpty())
        d.type(R.id.engine_url, "https://kagi.example/search?q=%s"); d.type(R.id.engine_suggest, "kagi.example"); d.press(BUTTON_POSITIVE); assertTrue("neither may this be wrong", d.isShowing)
        d.type(R.id.engine_suggest, "https://kagi.example/s?q=%s"); d.window!!.decorView.picture("engine-card"); d.findViewById<CompoundButton>(R.id.engine_main)!!.isChecked = true; d.press(BUTTON_POSITIVE); assertFalse(d.isShowing)
        assertEquals(listOf("Kagi" to "https://kagi.example/search?q=%s"), Engine.all(p).map { it.name to it.url }); assertEquals("https://kagi.example/s?q=%s", Engine.all(p).single().suggest); assertEquals("own:Kagi", p[P.searchProvider])
        assertTrue("its suggestions can be turned on", every(a.list.preferenceScreen).any { it.title == a.getString(R.string.suggestions) })
        a.row("own:Kagi").performClick(); settle(); card().run { assertEquals("Kagi", findViewById<TextView>(R.id.edit_name)!!.text.toString()); assertEquals("https://kagi.example/s?q=%s", findViewById<TextView>(R.id.engine_suggest)!!.text.toString()); type(R.id.edit_name, "Kagi 2"); findViewById<CompoundButton>(R.id.engine_shown)!!.isChecked = false; press(BUTTON_POSITIVE) }
        assertEquals("own:Kagi 2", p[P.searchProvider]); assertEquals(setOf("own:Kagi 2"), p[P.searchOff])
        a.row("own:Kagi 2").performClick(); settle(); card().press(BUTTON_NEUTRAL); assertTrue(p[P.searchOwn].isEmpty()); assertEquals(P.searchProvider.default, p[P.searchProvider])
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

    @Test fun anyOfThemCanBeTheMainOne() {
        p[P.searchOwn] = setOf(wiki.write(), Engine("Google", "https://google.example/?q=%s").write())
        page { a ->
            val main = every(a.list.preferenceScreen).first { it.key == P.searchProvider.key } as ListPreference; val names = main.entries.map { it.toString() }
            assertTrue("$names", names.containsAll(listOf("Wikipedia", "My wiki", "Google", "Google (google.example)"))); assertEquals("they can be told apart", names.size, names.distinct().size)
            a.row("WIKIPEDIA").performClick(); settle(); card().window!!.decorView.picture("engine-known"); card().findViewById<CompoundButton>(R.id.engine_main)!!.isChecked = true; card().press(BUTTON_POSITIVE); assertEquals("WIKIPEDIA", p[P.searchProvider])
            a.row("WIKIPEDIA").performClick(); settle(); card().findViewById<CompoundButton>(R.id.engine_main)!!.isChecked = false; card().press(BUTTON_POSITIVE); assertEquals(P.searchProvider.default, p[P.searchProvider])
        }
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
        launcher { a -> assertEquals(listOf(R.string.drawer_settings, R.string.tabs_and_folders, R.string.menu_settings).map(a::getString), menu(a)) }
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
