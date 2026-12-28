package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.icons.Hands
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.Moving
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.settings.PickerActivity
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParserFactory
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MovingTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())
    private fun look(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList()
    private val now = LocalDateTime.now()
    /** Lets the drawing that happens elsewhere finish. */
    private fun tick(t: LocalDateTime) { app.icons.tick(t); repeat(40) { Thread.sleep(10); settle() } }

    @Test fun handsShowTheTime() {
        val l = LayerDrawable(Array(3) { ColorDrawable(it) })
        fun levels(h: Hands, hour: Int, minute: Int) = (h.set(l, LocalDateTime.of(2026, 1, 1, hour, minute)) as LayerDrawable).let { listOf(it.getDrawable(0).level, it.getDrawable(1).level) }
        assertEquals(listOf(3 * 60 + 20, 3 * 60 + 20), levels(Hands(0, 1, 2, 0, 0), 15, 20))
        val all = LayerDrawable(Array(3) { ColorDrawable(it) }); Hands(0, 1, 2, 0, 0, 50).set(all, LocalDateTime.of(2026, 1, 1, 3, 5, 20), true); assertEquals("half a turn", 300, all.getDrawable(2).level)
        assertNull("no hand for seconds that stands still", l.getDrawable(2))
        assertEquals("a picture that shows ten past ten", listOf(5 * 60 + 5, 3 * 60 + 55), levels(Hands(0, 1, -1, 10, 10), 3, 5))
        levels(Hands(7, -1, 9, 0, 0), 3, 5) // Layers that are not there are left alone.
        assertEquals("0,1,2,10,10", Hands.read("0,1,2,10,10").toString()); assertNull(Hands.read("0,x")); assertEquals("0,1,2,10,10,30", Hands.read("0,1,2,10,10,30").toString())
    }

    @Test fun packsSayWhatMoves() {
        val p = IconPack(app.packageName, app.resources).apply { parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(("<resources>" +
            "<item component=\"ComponentInfo{t.clock/t.clock.A}\" drawable=\"ic_clock\"/><dynamic-clock drawable=\"ic_clock\" hourLayerIndex=\"1\" minuteLayerIndex=\"2\" secondLayerIndex=\"3\" defaultHour=\"10\" defaultMinute=\"10\"/>" +
            "<calendar component=\"ComponentInfo{t.cal/t.cal.A}\" prefix=\"day_\"/><item component=\"ComponentInfo{t.x/t.x.A}\" drawable=\"ic_lock\"/></resources>").reader()) }) }
        fun of(s: String) = p.moving(android.content.ComponentName.unflattenFromString(s)!!, true)
        assertEquals("pack|${app.packageName}|clock|ic_clock|1,2,3,10,10", of("t.clock/.A")!!.name); assertEquals("pack|${app.packageName}|calendar|day_", of("t.cal/.Renamed")!!.name); assertNull(of("t.x/.A"))
        for ((_, m) in p.allMoving().also { assertEquals(2, it.size) }) { val again = Moving.read(app, m.bytes())!!; assertEquals(m.name, again.name); assertEquals(m.moment(now), again.moment(now)) }
        assertNotNull(Moving.of(app, of("t.clock/.A")!!.name)!!.draw(now)); assertNull("from a pack that is gone", Moving.of(app, "pack|t.gone|calendar|day_"))
        assertNull(Moving.read(app, byteArrayOf(1, 2, 3)))
    }

    @Test fun appsSayWhatMoves() {
        fun of(own: Bundle?, whole: Bundle?) = Moving.ofData("app|x", "t.x", app.resources, own, whole)
        assertNull(of(null, Bundle())); assertNull(of(Bundle(), null))
        val clock = of(null, Bundle().apply { putInt("com.android.launcher3.LEVEL_PER_TICK_ICON_ROUND", R.mipmap.ic_launcher) })!!
        assertNotNull(clock.draw(now)); assertNotEquals(clock.moment(now), clock.moment(now.plusMinutes(1)))
        val day = of(Bundle().apply { putInt("t.x.dynamic_icons", R.string.app_name) }, null)!!
        val nova = of(Bundle().apply { putInt("com.teslacoilsw.launcher.calendarIconArray", R.string.app_name) }, null)!!; assertNotEquals(nova.moment(now), nova.moment(now.plusDays(1)))
        assertNull("not a list of pictures", day.draw(now)); assertEquals(day.moment(now.withHour(1)), day.moment(now.withHour(2)))
    }

    @Test fun anyAppCanHaveOne() {
        app.prefs[P.clockSeconds] = false // It would set the clock back to the real time.
        TestPhone.install("t.a" to "One", "t.b" to "Two"); app.prefs[P.onboarded] = true
        val a = app.apps.all.first { it.label == "One" }; val b = app.apps.all.first { it.label == "Two" }
        app.store.setOverride(AppOverride(a.key, null, Moving.own("calendar-light").bytes())); app.store.setOverride(AppOverride(b.key, null, Moving.own("clock-dark").bytes())); app.icons.forgetAll()
        app.store.save(Item(title = "One", target = a.target)); app.store.save(Item(title = "Two", target = b.target, x = 1f))
        val outer = Item(type = ItemType.FOLDER, title = "Outer", x = 2f).also(app.store::save); val inner = Item(type = ItemType.FOLDER, title = "Inner", container = outer.id).also(app.store::save)
        app.store.save(Item(title = "One", target = a.target, container = inner.id))
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            settle(); val icons = l.window.decorView.all().filterIsInstance<IconView>().associateBy { it.label }
            val day = app.icons.of(a); val time = app.icons.of(b); assertSame(day, icons.getValue("One").icon); val nested = look(icons.getValue("Outer").folder!!.single())
            l.picture("moving-home")
            val d0 = look(day); val t0 = look(time)
            tick(now.plusMinutes(1)); if (now.plusMinutes(1).dayOfYear == now.dayOfYear) assertEquals("the same day", d0, look(day))
            assertNotEquals("a minute later", t0, look(time))
            tick(now.plusDays(1)); assertNotEquals("the next day", d0, look(day)); assertSame("nothing had to be built anew", day, app.icons.of(a))
            assertNotEquals("in a folder in a folder", nested, look(icons.getValue("Outer").folder!!.single()))
        } }
        // Every look, in the style of the other icons too.
        for (style in listOf("NORMAL", "LIQUID", "GLYPH")) { app.prefs[P.iconStyle] = style; app.prefs[P.styleOwnIcons] = true
            for (k in Moving.OWN.keys) { val x = app.icons.picked(Moving.own(k).bytes())!!; System.getenv("PICTURES")?.let { f -> java.io.File(f, "moving-$style-$k.png").outputStream().use { o -> x.compress(Bitmap.CompressFormat.PNG, 100, o) } } } }
    }

    @Test fun theyAreOffered() {
        ActivityScenario.launchActivityForResult<PickerActivity>(Intent(app, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.ICON)).use { s ->
            s.onActivity { x ->
                settle()
                fun tap(t: Int) = x.window.decorView.all().filterIsInstance<android.widget.ListView>().first().let { l ->
                    val i = (0 until l.count).first { l.getItemAtPosition(it) == x.getString(t) }; l.performItemClick(l.getChildAt(i), i, i.toLong()); settle()
                }
                x.picture("moving-sources"); tap(R.string.moving_icons); repeat(20) { Thread.sleep(10); settle() }; x.picture("moving-choices"); tap(R.string.clock_light)
            }
            assertEquals("own|clock-light", Moving.read(app, s.result.resultData.getByteArrayExtra(PickerActivity.RESULT_ICON)!!)!!.name)
        }
    }

    /** A clock that nobody sees stands still. When it is seen again, it does not jump to the right time: it is right in the first frame, however it got there. */
    @Test fun nobodySeesThemCatchUp() {
        TestPhone.install("t.a" to "One", "t.b" to "Two", "t.c" to "Three", "t.d" to "Four"); app.prefs[P.onboarded] = true
        val (one, two, three, four) = listOf("One", "Two", "Three", "Four").map { n -> app.apps.all.first { it.label == n } }
        for ((e, k) in listOf(one to "clock-light", two to "clock-dark", three to "clock-dark", four to "calendar-light")) app.store.setOverride(AppOverride(e.key, null, Moving.own(k).bytes()))
        app.icons.forgetAll(); app.prefs[P.pageCount] = 2
        app.store.save(Item(title = "One", target = one.target)); app.store.save(Item(title = "Four", target = four.target, x = 1f)); app.store.save(Item(title = "Two", target = two.target, screen = 1))
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            lateinit var l: LauncherActivity; val wrong = ArrayList<String>(); var drawn = 0; var eye: Bitmap? = null; var then = emptyList<Int>(); var what = ""
            // Asked before each frame, but after Mira itself was.
            fun watch() = l.window.decorView.viewTreeObserver.addOnPreDrawListener { eye?.let { b -> if (b in l.clocksSeen(setOf(b))) { drawn++; if (look(b) == then) wrong += "$what, frame $drawn" } }; true }
            // A phone draws an animation frame by frame. The simulated one does not, so it is told to.
            fun frames() = repeat(50) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)); l.window.decorView.viewTreeObserver.dispatchOnPreDraw() }
            fun late(b: Bitmap) { app.icons.tick(LocalDateTime.now().minusDays(1).minusSeconds(20)); Thread.sleep(300); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); then = look(b) }
            fun check(name: String, b: Bitmap, go: () -> Unit) {
                eye = null; settle(); late(b); assertTrue("$name: it stands still while nobody sees it", b in app.icons.behind())
                what = name; eye = b; drawn = 0; go(); frames(); assertTrue("$name: it was seen", drawn > 0); assertEquals(name, emptyList<String>(), wrong)
                // One second old is good enough. The next picture may be under way, and the second may change right here.
                val n = LocalDateTime.now(); l.window.decorView.viewTreeObserver.dispatchOnPreDraw(); assertFalse(name, b in app.icons.behind(n.minusSeconds(1))); eye = null
            }
            s.onActivity { l = it; settle(); watch()
                val a = app.icons.of(one); val b = app.icons.of(two); val c = app.icons.of(three); val d = app.icons.of(four)
                assertEquals(setOf(a, d), l.clocksSeen(setOf(a, b, c, d)))
                check("the drawer", c) { l.openDrawer() }
                check("home again", d) { l.closeDrawer() }; l.openDrawer(); check("and its clock", a) { l.closeDrawer() }
                check("the next page", b) { l.workspace.goTo(1) }; check("and back", a) { l.workspace.goTo(0) }
            }
            for ((name, e) in listOf("a clock on coming home" to one, "a calendar on coming home" to four)) {
                s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); val b = app.icons.of(e); late(b); what = name; drawn = 0; eye = b
                s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); frames(); assertTrue("$name: it was seen", drawn > 0); assertEquals(name, emptyList<String>(), wrong); eye = null
            }
        }
    }

    /** What was drawn ahead is taken as it is. Only without it does the frame have to wait. */
    @Test fun theyAreDrawnAhead() {
        TestPhone.install("t.a" to "One"); val a = app.apps.all.single { it.label == "One" }; app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.icons.forgetAll()
        val b = app.icons.of(a); val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); val all = setOf(b)
        fun at(t: LocalDateTime) { app.icons.tick(t, all); Thread.sleep(300); main.idle() }
        val t = now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusDays(1); at(t.plusSeconds(9)); val nine = look(b); at(t.plusSeconds(8)); val eight = look(b); at(t); val old = look(b); assertEquals(3, setOf(old, eight, nine).size)
        assertEquals(all, app.icons.behind(t.plusSeconds(8))); app.icons.tick(t.plusSeconds(8), all); Thread.sleep(300)
        assertEquals("drawn, but not yet shown", old, look(b)); assertEquals(all, app.icons.behind(t.plusSeconds(8)))
        app.icons.catchUp(all, t.plusSeconds(9)); assertEquals("one second old is good enough", eight, look(b)); Thread.sleep(300); main.idle(); assertEquals("and it goes on from there", nine, look(b))
        at(t); app.icons.catchUp(all, t.plusSeconds(8)); assertEquals("nothing was there yet", eight, look(b))
        app.icons.tick(t.plusSeconds(9), all); main.idle(); app.icons.catchUp(all, t.plusSeconds(9)); Thread.sleep(300); main.idle(); assertEquals("a step behind, it moves on as always", nine, look(b)); assertEquals(emptySet<Bitmap>(), app.icons.behind(t.plusSeconds(9)))
    }

    @Test fun secondsMoveOnlyWhereTheyAreSeen() {
        TestPhone.install("t.a" to "One", "t.b" to "Two"); app.prefs[P.onboarded] = true
        val a = app.apps.all.first { it.label == "One" }; val b = app.apps.all.first { it.label == "Two" }
        app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.store.setOverride(AppOverride(b.key, null, Moving.own("clock-dark").bytes())); app.icons.forgetAll()
        app.prefs[P.pageCount] = 2; app.store.save(Item(title = "One", target = a.target)); app.store.save(Item(title = "Two", target = b.target, screen = 1))
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            settle(); val one = app.icons.of(a); val two = app.icons.of(b)
            assertEquals("both have the hand", setOf(one, two), app.icons.ticking()); assertEquals("only the one on this page", setOf(one), l.clocksSeen(app.icons.ticking()))
            val w = look(two); val looks = HashSet<List<Int>>()
            repeat(25) { Thread.sleep(100); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); looks += look(one) }
            assertTrue("it moves by itself: ${looks.size}", looks.size in 2..4); assertEquals("unseen, it rests", w, look(two)); l.picture("moving-seconds")
            app.prefs[P.clockSeconds] = false; app.icons.refresh(); settle(); assertEquals(emptySet<Bitmap>(), app.icons.ticking())
        } }
    }

    @Test fun onlyFoldersThatShowAClockAreDrawnWithIt() {
        TestPhone.install("t.a" to "Clock", "t.b" to "Two"); app.prefs[P.onboarded] = true; app.prefs[P.clockSeconds] = false
        val a = app.apps.all.first { it.label == "Clock" }; val b = app.apps.all.first { it.label == "Two" }
        app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.icons.forgetAll()
        fun put(i: Item) = i.also(app.store::save)
        val with = put(Item(type = ItemType.FOLDER, title = "With")); val without = put(Item(type = ItemType.FOLDER, title = "Without", x = 1f)); val around = put(Item(type = ItemType.FOLDER, title = "Around", x = 2f))
        val inner = put(Item(type = ItemType.FOLDER, title = "Inner", container = around.id))
        put(Item(title = "Clock", target = a.target, container = with.id)); put(Item(title = "Two", target = b.target, container = without.id)); put(Item(title = "Clock", target = a.target, container = inner.id))
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            settle(); fun folder(name: String) = l.window.decorView.all().filterIsInstance<IconView>().first { it.label == name }
            val all = listOf("With", "Without", "Around").map(::folder); fun looks() = all.map { v -> look(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }) }
            tick(now.withHour(1).withMinute(10).plusDays(1)); val before = looks(); val shown = all.map { it.folder }; var drawn = 0; val was = all[1].refill!!; all[1].refill = { drawn++; was() }
            tick(now.withHour(7).withMinute(40).plusDays(1)); val after = looks()
            assertNotEquals("it shows the time", before[0], after[0]); assertNotEquals("so does one that is around it", before[2], after[2]); assertEquals(before[1], after[1])
            assertEquals("there is no clock in this one", 0, drawn); assertSame(shown[1], all[1].folder); assertSame("nor is there need to gather everything anew", shown[0], all[0].folder)
        } }
    }

    /** On a folder the hand for the seconds could not be read, and nothing should be drawn once a second for it. */
    @Test fun onAFolderThereAreNoSeconds() {
        TestPhone.install("t.a" to "Clock", "t.b" to "Two"); app.prefs[P.onboarded] = true
        val a = app.apps.all.first { it.label == "Clock" }; val b = app.apps.all.first { it.label == "Two" }
        for (style in listOf("NORMAL", "LIQUID")) { app.prefs[P.iconStyle] = style; app.prefs[P.styleOwnIcons] = true
            app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.icons.refresh(); app.icons.forgetAll()
            if (app.store.items.isEmpty()) { val f = Item(type = ItemType.FOLDER, title = "Folder").also(app.store::save); app.store.save(Item(title = "Clock", target = a.target, container = f.id)); app.store.save(Item(title = "Two", target = b.target, container = f.id)) }
            ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
                settle(); val v = l.window.decorView.all().filterIsInstance<IconView>().first { it.label == "Folder" }; val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                fun at(t: LocalDateTime) { app.icons.tick(t); Thread.sleep(300); main.idle() }
                val (small, two) = v.folder!!; val large = app.icons.of(a); assertSame("nothing else is kept twice", app.icons.of(b), two); assertNotSame(large, small); assertEquals(setOf(large), app.icons.ticking())
                assertEquals("nothing to do each second", emptySet<Bitmap>(), l.clocksSeen(app.icons.ticking())); assertEquals("but each minute", setOf(small), l.clocksSeen(setOf(small)))
                val t = now.withHour(3).withMinute(20).withSecond(10).plusDays(1); at(t); val then = look(small); val with = look(large)
                assertTrue("only that hand is missing: $style", then.indices.count { then[it] != with[it] }.let { it in 1..then.size / 8 })
                at(t.plusSeconds(7)); assertEquals(then, look(small)); assertNotEquals(with, look(large)); at(t.plusMinutes(1)); assertNotEquals("a minute later", then, look(small)); assertSame(small, v.folder!![0]); v.picture("folder-clock-$style")
                l.openFolder(app.store.items.first { it.type == ItemType.FOLDER }, v); settle(); assertEquals("in the open folder it has one", setOf(large), l.clocksSeen(app.icons.ticking()))
            } }
        }
    }
}
