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
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.Hand
import app.miralauncher.icons.Hands
import app.miralauncher.icons.Looks
import app.miralauncher.icons.Studio
import app.miralauncher.icons.Icons
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.Face
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.Moving
import app.miralauncher.icons.Tick
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Store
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
        for (d in 1..31) assertNull("not a list of pictures, on day $d", day.draw(now.withMonth(1).withDayOfMonth(d))); assertEquals(day.moment(now.withHour(1)), day.moment(now.withHour(2)))
    }

    /** A clock, a calendar and the weather stay what they are when another year begins, and after Mira has started again. */
    @Test fun theyStayAsTheYearTurns() {
        app.prefs[P.clockSeconds] = false; val names = listOf("own|clock-dark", "own|calendar-light", "weather|sky"); TestPhone.install(*names.indices.map { "t.a$it" to "App $it" }.toTypedArray())
        val all = names.indices.map { app.apps[TestPhone.key("t.a$it")]!! }; val stock = all.map { look(app.icons.of(it)) }
        all.zip(names).forEach { (e, n) -> app.store.setOverride(AppOverride(e.key, null, Moving.of(app, n)!!.bytes())) }; app.icons.forgetAll()
        val shown = all.map(app.icons::of); for (t in listOf(LocalDateTime.of(2026, 12, 31, 23, 59), LocalDateTime.of(2027, 1, 1, 0, 0), LocalDateTime.of(2027, 1, 1, 9, 59))) { tick(t); shown.zip(stock).forEachIndexed { i, (b, s) -> assertNotEquals("${names[i]} at $t", s, look(b)) } }
        val again = Store(app); names.forEachIndexed { i, n -> assertEquals(n, again.overrides[all[i].key]?.icon?.let { Moving.read(app, it) }?.name) }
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
            for (k in Face.OWN.keys) { val x = app.icons.picked(Moving.own(k).bytes())!!; System.getenv("PICTURES")?.let { f -> java.io.File(f, "moving-$style-$k.png").outputStream().use { o -> x.compress(Bitmap.CompressFormat.PNG, 100, o) } } } }
    }

    /** An app that had a clock for its icon and has its own one again. The clock used to be drawn over that whenever Mira came back, and without a hand for the seconds. */
    @Test fun onceTakenOffTheyStayOff() {
        TestPhone.install("t.a" to "One", "t.b" to "Two"); app.prefs[P.onboarded] = true
        val a = app.apps.all.first { it.label == "One" }; val b = app.apps.all.first { it.label == "Two" }; val clock = Moving.own("clock-dark").bytes()
        app.store.setOverride(AppOverride(b.key, null, clock)); app.icons.forgetAll(); val usual = look(app.icons.of(a))
        app.store.save(Item(title = "One", target = a.target)); app.store.save(Item(title = "Two", target = b.target, x = 1f))
        // As the window for editing an app does it, and as a new icon pack or a backup does.
        val ways = mapOf<String, () -> Unit>("one app" to { app.icons.forget("t.a"); app.apps.renamed(a.key) }, "all of them" to { app.icons.forgetAll() })
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            fun icon(name: String): Bitmap { var x: Bitmap? = null; s.onActivity { l -> settle(); x = l.window.decorView.all().filterIsInstance<IconView>().first { it.label == name }.icon }; return x!! }
            fun have(own: ByteArray?, how: () -> Unit) { app.store.setOverride(AppOverride(a.key, null, own)); how(); s.onActivity { it.rebuild() } }
            var t = LocalDateTime.now()
            for ((name, how) in ways) {
                have(clock, how); val one = icon("One"); val two = icon("Two"); assertNotEquals(name, usual, look(one)); until("$name: both have a hand for the seconds") { app.icons.turning[one] != null && app.icons.turning[two] != null }
                have(null, how); val plain = icon("One"); assertEquals("$name: its own icon is back", usual, look(plain)); val still = icon("Two").let { it to look(it) }
                // Mira is left for an app and comes back some time later.
                s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); t = t.plusMinutes(7); tick(t)
                assertSame(plain, icon("One")); assertEquals("$name: and stays", usual, look(icon("One"))); assertNotEquals("$name: the other one goes on", still.second, look(still.first)); assertSame(still.first, icon("Two"))
                assertFalse("$name: nor is it taken for one that is late", plain in app.icons.behind(t.plusDays(1))); assertNull(app.icons.turning[plain])
            }
        }
    }

    /** Two threads may draw the icon of an app at once. Only one of the two is used, and that is the one that has to go on. */
    @Test fun theOneInUseGoesOn() {
        app.prefs[P.clockSeconds] = false; app.icons.seconds(); settle(); @Suppress("UNCHECKED_CAST") val cache = Icons::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(app.icons) as MutableMap<String, Bitmap>
        val both = List(2) { app.icons.follow("twice", Moving.own("clock-light")) { m, t -> app.icons.picture(m, t, false)!! } }; cache["twice"] = both[0]
        val was = both.map(::look); tick(now.plusMinutes(3)); assertNotEquals(was[0], look(both[0])); assertEquals("nobody sees this one", was[1], look(both[1]))
    }

    @Test fun theyAreOffered() {
        ActivityScenario.launchActivityForResult<PickerActivity>(Intent(app, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.ICON)).use { s ->
            s.onActivity { x ->
                settle()
                fun tap(t: Int) = x.window.decorView.all().filterIsInstance<android.widget.ListView>().first().let { l ->
                    val i = (0 until l.count).first { l.getItemAtPosition(it) == x.getString(t) }; l.performItemClick(l.getChildAt(i), i, i.toLong()); settle()
                }
                x.picture("moving-sources"); tap(R.string.moving_icons); repeat(20) { Thread.sleep(10); settle() }; x.picture("moving-choices"); tap(R.string.face_clock); repeat(40) { Thread.sleep(20); settle() }; x.picture("moving-clock"); x.findViewById<android.view.View>(R.id.face_use).performClick()
            }
            assertEquals(Face.ready(FaceKind.CLOCK)[0].toString(), Moving.read(app, s.result.resultData.getByteArrayExtra(PickerActivity.RESULT_ICON)!!)!!.name)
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
            fun late(b: Bitmap) { app.icons.tick(LocalDateTime.now().minusDays(1).minusMinutes(20)); Thread.sleep(300); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); then = look(b) }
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
        repeat(3) { main.idle(); Thread.sleep(100) } // Its hand is found first.
        val t = now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).plusDays(1); at(t.plusMinutes(9)); val nine = look(b); at(t.plusMinutes(8)); val eight = look(b); at(t); val old = look(b); assertEquals(3, setOf(old, eight, nine).size)
        assertEquals(all, app.icons.behind(t.plusMinutes(8))); app.icons.tick(t.plusMinutes(8), all); Thread.sleep(300)
        assertEquals("drawn, but not yet shown", old, look(b)); assertEquals(all, app.icons.behind(t.plusMinutes(8)))
        app.icons.catchUp(all, t.plusMinutes(9)); assertEquals("one second old is good enough", eight, look(b)); Thread.sleep(300); main.idle(); assertEquals("and it goes on from there", nine, look(b))
        at(t); app.icons.catchUp(all, t.plusMinutes(8)); assertEquals("nothing was there yet", eight, look(b))
        app.icons.tick(t.plusMinutes(9), all); main.idle(); app.icons.catchUp(all, t.plusMinutes(9)); Thread.sleep(300); main.idle(); assertEquals("a step behind, it moves on as always", nine, look(b)); assertEquals(emptySet<Bitmap>(), app.icons.behind(t.plusMinutes(9)))
    }

    @Test fun secondsMoveOnlyWhereTheyAreSeen() {
        TestPhone.install("t.a" to "One", "t.b" to "Two"); app.prefs[P.onboarded] = true
        val a = app.apps.all.first { it.label == "One" }; val b = app.apps.all.first { it.label == "Two" }
        app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.store.setOverride(AppOverride(b.key, null, Moving.own("clock-dark").bytes())); app.icons.forgetAll()
        app.prefs[P.pageCount] = 2; app.store.save(Item(title = "One", target = a.target)); app.store.save(Item(title = "Two", target = b.target, screen = 1))
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            val hands = app.icons.turning; val one = app.icons.of(a); val two = app.icons.of(b); until("both have the hand") { hands[one] != null && hands[two] != null }; assertEquals("nothing has to be drawn anew for it", emptySet<Bitmap>(), app.icons.ticking())
            fun icon(name: String) = l.window.decorView.all().filterIsInstance<IconView>().first { it.label == name }
            val v = icon("One"); val w = icon("Two"); var ms = 1000L * 60 * 50 + 10_000; hands.clock = { ms }; hands.look(); val ten = shot(v); shot(w); val rest = look(one); assertEquals(10, hands.shownOn(v)); assertEquals(10, hands.shownOn(w))
            fun next() { ms += 1000; org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000)) }
            // Whether it is going to be drawn, or has been.
            fun moves(x: IconView, s: Int) = x.isDirty || hands.shownOn(x) == s
            next(); assertTrue("it moves by itself", moves(v, 11)); assertFalse("unseen, it rests", moves(w, 11)); shot(v); next(); assertTrue("and goes on", moves(v, 12)); assertFalse(moves(w, 12)); assertEquals("only the hand", rest, look(one))
            ms += 15_000; assertNotEquals(ten, shot(v)); l.picture("moving-seconds")
            l.workspace.goTo(1); repeat(50) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)); l.window.decorView.viewTreeObserver.dispatchOnPreDraw() }
            assertTrue("right as soon as it is seen", moves(w, 27)); shot(v); shot(w); next(); assertTrue(moves(w, 28)); assertFalse("and now the other one rests", moves(v, 28))
            app.prefs[P.clockSeconds] = false; assertFalse("off at once", hands.shown); app.icons.refresh(); settle(); assertFalse(hands.shown); val now = icon("Two"); val still = shot(now); ms += 7000; assertEquals("without it", still, shot(now))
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

    private fun canvas(b: Bitmap, s: Int? = null) = b.copy(Bitmap.Config.ARGB_8888, true).also { o -> if (s != null) app.icons.turning[b]!!.draw(android.graphics.Canvas(o), android.graphics.RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), s, android.graphics.Paint(3)) }
    private fun save(b: Bitmap, name: String) = System.getenv("PICTURES")?.let { f -> java.io.File(f, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    /** Waits for what is worked out elsewhere. */
    private fun until(what: String, f: () -> Boolean) { repeat(200) { if (f()) return; Thread.sleep(20); settle() }; fail(what) }
    /** How far two pictures are from each other, all in all. */
    private fun apart(a: Bitmap, b: Bitmap) = each(a, b).sum()
    private fun each(a: Bitmap, b: Bitmap) = look(a).zip(look(b)).map { (x, y) -> (0..24 step 8).maxOf { kotlin.math.abs((x ushr it and 255) * (if (it == 24) 255 else x ushr 24) / 255 - (y ushr it and 255) * (if (it == 24) 255 else y ushr 24) / 255) }.let { if (it < 10) 0 else it } }

    /** White hands on blue, and a thin dark one for the seconds that lets the blue through, as on the clock of many phones. */
    private fun blue(c: android.graphics.Canvas, p: android.graphics.Paint, t: LocalDateTime, second: Boolean) {
        p.strokeCap = android.graphics.Paint.Cap.ROUND; fun ray(turn: Double, to: Float, wide: Float, color: Int) { val a = (turn - .25) * 2 * Math.PI; p.color = color; p.strokeWidth = wide; c.drawLine(54f, 54f, 54 + (to * Math.cos(a)).toFloat(), 54 + (to * Math.sin(a)).toFloat(), p) }
        ray((t.hour % 12 + t.minute / 60.0) / 12, 18f, 3.6f, -1); ray(t.minute / 60.0, 26f, 3.6f, -1); p.color = -1; c.drawCircle(54f, 54f, 3.4f, p); if (second) ray(t.second / 60.0, 31f, 1f, 0x99203050.toInt())
    }
    private fun disc(one: Boolean) = Moving("disc $one", true, false, true) { t, s -> Moving.layered(android.graphics.drawable.ColorDrawable(-1), Moving.Sketch { c, p -> p.color = 0xFF4285F4.toInt(); c.drawCircle(54f, 54f, 33f, p); blue(c, p, t, s == Tick.DRAWN) }, if (one) Moving.Sketch { c, p -> blue(c, p, t, false) } else null) }
    private val framed = Moving("framed", true, true, true) { t, s -> android.graphics.drawable.BitmapDrawable(app.resources, Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).run {
        scale(2f, 2f); clipPath(android.graphics.Path().apply { addCircle(54f, 54f, 52f, android.graphics.Path.Direction.CW) }); drawColor(-1); val p = android.graphics.Paint(1); p.color = 0xFF4285F4.toInt(); drawCircle(54f, 60f, 48f, p); blue(this, p, t, s == Tick.DRAWN)
        p.color = 0x40FFFFFF; drawRect(0f, 0f, 108f, 40f, p); p.color = 0xB05020A0.toInt(); drawRect(0f, 80f, 108f, 108f, p)
    } }) }

    /** The square middle of a clock in the round frame of a pack, which shows above and below it. Its hand is [red] with an end on the other side, or thin and dark. */
    private fun cut(red: Boolean) = Moving("cut $red", true, true, true) { t, s -> android.graphics.drawable.BitmapDrawable(app.resources, Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).run {
        scale(2f, 2f); clipPath(android.graphics.Path().apply { addCircle(54f, 54f, 50f, android.graphics.Path.Direction.CW) }); val p = android.graphics.Paint(1)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, 108f, 0xFF4A80F2.toInt(), 0xFF3E2499.toInt(), android.graphics.Shader.TileMode.CLAMP); drawRect(0f, 0f, 108f, 108f, p); p.shader = null
        translate(54f, 54f); scale(.96f, .96f); translate(-54f, -54f); clipRect(16f, 16f, 92f, 88f); p.color = -1; drawCircle(54f, 54f, 50f, p); p.color = 0xFF4285F4.toInt(); drawCircle(54f, 54f, 44f, p); p.strokeCap = android.graphics.Paint.Cap.ROUND
        fun ray(turn: Double, from: Float, to: Float, wide: Float, color: Int) { val a = (turn - .25) * 2 * Math.PI; val x = Math.cos(a).toFloat(); val y = Math.sin(a).toFloat(); p.color = color; p.strokeWidth = wide; drawLine(54 + from * x, 54 + from * y, 54 + to * x, 54 + to * y, p) }
        ray((t.hour % 12 + t.minute / 60.0) / 12, 0f, 24f, 4f, -1); ray(t.minute / 60.0, 0f, 36f, 4f, -1); p.color = -1; drawCircle(54f, 54f, 5f, p); if (s == Tick.DRAWN) { if (red) ray(t.second / 60.0, -14f, 46f, 1.6f, 0xFFD02020.toInt()) else ray(t.second / 60.0, 0f, 32f, 1.2f, 0x99203050.toInt()) }
    } }) }

    /** What a style makes of a clock goes by its dial. If the hand had a say in that, all of the icon would change with it. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun aHandDoesNotChangeTheDial() = steady()
    @Test @org.robolectric.annotation.Config(qualifiers = "w359dp-h802dp-560dpi") fun norWithSmallerPoints() = steady()
    private fun steady() {
        val six = LocalDateTime.of(2026, 1, 1, 6, 0); val bad = ArrayList<String>()
        for (style in listOf("NORMAL", "GLYPH", "LIQUID", "GLASS", "GLASS_COLOR")) for (red in listOf(true, false)) {
            app.prefs[P.iconStyle] = style; app.icons.refresh(); val m = cut(red); val first = IconStyle.Findings()
            fun at(s: Int, x: Moving = m) = IconStyle.alike(first) { app.icons.picture(x, six.withSecond(s), true)!! }
            val bare = at(0, m.calm(true)); val n = bare.width
            for (s in listOf(Hand.AT, Hand.AGAIN, Hand.ASKEW)) { val a = (s / 60.0 - .25) * 2 * Math.PI
                val far = each(bare, at(s)).withIndex().count { (i, d) -> d > 0 && Math.abs((i / n - n / 2) * Math.cos(a) - (i % n - n / 2) * Math.sin(a)) > n * .06 }; if (far > 0) bad += "$style $red $s: $far points far from the hand" }
            val hand = runCatching { Hand.find(bare, at(Hand.AT), at(Hand.AGAIN), at(Hand.ASKEW)) }; if (hand.getOrNull() == null) { bad += "$style $red: $hand"; continue }
            // What can be seen of it when it is drawn is there when it is turned, from beside the middle to its end. In one colour, not every hand stands out from its dial.
            val turned = bare.copy(Bitmap.Config.ARGB_8888, true).also { hand.getOrNull()!!.draw(android.graphics.Canvas(it), android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()), 38, android.graphics.Paint(3)) }
            fun grey(b: Bitmap) = look(b).map { p -> val alpha = p ushr 24; IntArray(3) { (p shr 8 * it and 255) * alpha / 255 + (255 - alpha) / 2 } }
            val plain = grey(bare)
            fun along(b: Bitmap, s: Int): Set<Int> { val on = grey(b).zip(plain) { x, y -> (0..2).maxOf { Math.abs(x[it] - y[it]) } }; val a = (s / 60.0 - .25) * 2 * Math.PI; return (9..28).filter { l -> val x = ((54 + l * Math.cos(a)) / 108 * n).toInt(); val y = ((54 + l * Math.sin(a)) / 108 * n).toInt(); (-1..1).any { v -> (-1..1).any { u -> on[(y + v) * n + x + u] > 3 } } }.toSet() }
            val drawn = along(at(Hand.AT), Hand.AT); if (red || style == "NORMAL" || style == "GLASS_COLOR") assertEquals("$style $red is seen", 20, drawn.size); (drawn - along(turned, 38)).let { if (it.isNotEmpty()) bad += "$style $red: gaps at $it" }
            save(turned, "dial-$n-$style-$red")
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** The studio takes colors, the size and the place of a symbol from the icon. With a red hand all of a white clock was red to it, so its outline went around with that hand. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun aHandDoesNotChangeWhatTheStudioMakes() {
        val six = LocalDateTime.of(2026, 1, 1, 6, 0); val bad = ArrayList<String>(); app.prefs[P.iconStyle] = Icons.STUDIO; val r = kotlin.random.Random(5)
        val designs = Looks.entries.map { l -> l.name to { l.put(app.prefs) } } + Studio.TILES.filter { it != "NONE" }.map { t -> "edge $t" to { Looks.INK.put(app.prefs); app.prefs[P.studioTile] = t; app.prefs[P.studioInk] = "OWN"; app.prefs[P.studioEdge] = "LINE" } } + (1..12).map { n -> "mix $n" to { Looks.surprise(app.prefs, r) } }
        for ((name, put) in designs) { put(); app.icons.refresh()
            for (m in listOf(Moving.own("clock-light"), Moving.own("clock-dark"), cut(true), redOnWhite)) {
                val first = IconStyle.Findings(); fun at(s: Int, x: Moving = m) = IconStyle.alike(first) { app.icons.picture(x, six.withSecond(s), true)!! }
                val bare = at(0, m.calm(true)); val n = bare.width; val all = listOf(Hand.AT, Hand.AGAIN, Hand.ASKEW).map { it to at(it) }
                for ((s, b) in all) { val a = (s / 60.0 - .25) * 2 * Math.PI
                    val far = each(bare, b).withIndex().count { (i, d) -> d > 24 && Math.abs((i / n - n / 2) * Math.cos(a) - (i % n - n / 2) * Math.sin(a)) > n * .13 }; if (far > 0) { bad += "$name ${m.name} $s: $far points far from the hand"; save(b, "studio-$name-${m.name}-$s") } }
                runCatching { Hand.find(bare, all[0].second, all[1].second, all[2].second) }.getOrNull()?.let { h -> val turned = bare.copy(Bitmap.Config.ARGB_8888, true).also { h.draw(android.graphics.Canvas(it), android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()), 38, android.graphics.Paint(3)) }
                    val a = (38 / 60.0 - .25) * 2 * Math.PI; val far = each(bare, turned).withIndex().count { (i, d) -> d > 24 && Math.abs((i / n - n / 2) * Math.cos(a) - (i % n - n / 2) * Math.sin(a)) > n * .13 }; if (far > 0) { bad += "$name ${m.name} turned: $far"; save(turned, "studio-$name-${m.name}-turned") } }
            } }
        assertEquals(emptyList<String>(), bad)
    }
    /** Where light falls on it, all of a clock is drawn once a second. Its colors are those that it has without that hand, and so the same each time. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun aClockThatIsDrawnAnewKeepsItsColors() {
        Looks.PAPER.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; app.icons.refresh(); val m = Moving.own("clock-light"); val calm = m.calm(true); val t = LocalDateTime.of(2026, 1, 1, 15, 20)
        app.prefs[P.clockSeconds] = true; app.icons.seconds(); settle(); val b = app.icons.follow("test paper", m) { x, at -> app.icons.picture(x, at, true)!! }; @Suppress("UNCHECKED_CAST") val cache = Icons::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(app.icons) as MutableMap<String, Bitmap>; cache["test paper"] = b; until("it is drawn anew") { b in app.icons.ticking() }
        val still = app.icons.picture(calm, t, true)!!
        fun tint(x: Bitmap) = look(x).filter { it ushr 24 == 255 }.map { (it shr 16 and 255) - (it and 255) }.average()
        for (s in listOf(3, 24, 48)) { app.icons.tick(t.withSecond(s)); until("$s") { look(b) != look(still) }; Thread.sleep(150); settle(); save(b, "paper-$s"); assertEquals("$s", tint(still), tint(b), 2.0) }
    }
    /** Dark hands and grey marks on white, and a red hand for the seconds: the only color there is. */
    private val redOnWhite = Moving("red on white", true, false, true) { t, s -> Moving.layered(android.graphics.drawable.ColorDrawable(0xFFFBFBF8.toInt()), Moving.Sketch { c, p -> p.strokeCap = android.graphics.Paint.Cap.ROUND
        fun ray(turn: Double, from: Float, to: Float, wide: Float, color: Int) { val a = (turn - .25) * 2 * Math.PI; val x = Math.cos(a).toFloat(); val y = Math.sin(a).toFloat(); p.color = color; p.strokeWidth = wide; c.drawLine(54 + from * x, 54 + from * y, 54 + to * x, 54 + to * y, p) }
        for (i in 0 until 12) ray(i / 12.0, 26f, 28f, 1.6f, 0xFF888888.toInt()); ray((t.hour % 12 + t.minute / 60.0) / 12, 0f, 13f, 2.6f, 0xFF20222A.toInt()); ray(t.minute / 60.0, 0f, 21f, 2.6f, 0xFF20222A.toInt()); if (s == Tick.DRAWN) ray(t.second / 60.0, -5f, 22f, 1.2f, 0xFFD85040.toInt()) }, null) }

    /** A clock that has nothing but hands stays where it is and as large as it is, wherever they point. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun aClockOfHandsStaysInTheMiddle() {
        Looks.PASTEL.put(app.prefs); app.prefs[P.iconStyle] = Icons.STUDIO; app.icons.refresh(); val pin = 0xFF00C040.toInt()
        val m = Moving("only hands", true, false, true) { t, _ -> Moving.layered(android.graphics.drawable.ColorDrawable(-1), Moving.Sketch { c, p -> p.strokeCap = android.graphics.Paint.Cap.ROUND; p.strokeWidth = 5f; p.color = 0xFF3060D0.toInt()
            for ((turn, to) in listOf((t.hour % 12 + t.minute / 60.0) / 12 to 14f, t.minute / 60.0 to 24f)) { val a = (turn - .25) * 2 * Math.PI; c.drawLine(54f, 54f, 54 + (to * Math.cos(a)).toFloat(), 54 + (to * Math.sin(a)).toFloat(), p) }; p.color = pin; c.drawCircle(54f, 54f, 5f, p) }, null) }.calm(true)
        val seen = listOf(3 to 0, 6 to 0, 7 to 35, 10 to 10, 1 to 5).map { (h, min) -> val b = app.icons.picture(m, LocalDateTime.of(2026, 1, 1, h, min), true)!!; save(b, "hands-$h-$min"); val n = b.width
            val on = look(b).withIndex().filter { (_, c) -> (c shr 8 and 255) > (c and 255) + 30 && (c shr 8 and 255) > (c shr 16 and 255) + 30 }.map { it.index }; Triple(on.map { it % n }.average(), on.map { it / n }.average(), on.size) }
        val n = app.icons.picture(m, LocalDateTime.of(2026, 1, 1, 3, 0), true)!!.width
        for ((x, y, much) in seen) { assertEquals("$seen", n / 2.0, x, n * .012); assertEquals("$seen", n / 2.0, y, n * .012); assertEquals("$seen", seen[0].third.toDouble(), much.toDouble(), seen[0].third * .08) }
    }

    /** Only the hand for the seconds is turned. That looks as if all of the clock were drawn anew, in any style. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun aTurnedHandLooksLikeADrawnOne() {
        val t = LocalDateTime.of(2026, 5, 4, 10, 8); val bad = ArrayList<String>(); val where = HashMap<String, List<List<Boolean>>>(); val core = HashMap<String, List<List<Int>>>()
        for (style in listOf("NORMAL", "GLYPH", "LIQUID", "GLASS", "GLASS_COLOR", "THEMED")) for (kind in listOf("clock-light", "clock-dark", "disc", "framed")) {
            app.prefs[P.iconStyle] = if (style == "THEMED") "NORMAL" else style; app.prefs[P.monochrome] = style == "THEMED"; app.icons.refresh(); app.icons.seconds(); settle()
            val m = when (kind) { "disc" -> disc(false); "framed" -> framed; else -> Moving.own(kind) }; val b = app.icons.follow("test $style $kind", m) { x, at -> app.icons.picture(x, if (at.toLocalDate() == java.time.LocalDate.of(2026, 1, 1)) at else t, true)!! }
            until("$style $kind has a hand") { app.icons.turning[b] != null }
            val at = listOf(0, 8, 22, 30, 37, 50, 59); val drawn = at.map { s -> app.icons.picture(m, t.plusSeconds(s.toLong()), true)!! }
            // Without any style, only the hand is different. So this is where it is, in every style, and there it looks like the drawn one. Everywhere else, all is as it is without a hand.
            val here = where.getOrPut(kind) { drawn.map { now -> val on = each(b, now); val w = b.width; List(on.size) { i -> (-1..1).any { y -> (-1..1).any { x -> on.getOrElse(i + y * w + x) { 0 } > 0 } } } } }
            val line = core.getOrPut(kind) { drawn.map { now -> each(b, now).let { on -> val least = .3f * on.max(); on.indices.filter { on[it] > least } } } }
            fun part(a: Bitmap, b: Bitmap, n: Int, on: Boolean) = each(a, b).filterIndexed { i, _ -> here[n][i] == on }.sum()
            val much = drawn.indices.maxOf { part(b, drawn[it], it, true) }.toFloat()
            val all = at.indices.map { n -> val turned = canvas(b, at[n]); val off = part(turned, drawn[n], n, true) / much; val stray = part(turned, b, n, false) / much
                // A thin hand that lets the blue through is nothing that some styles keep, and what they make of it when it is drawn is different each second. Where it is kept, all of it is there.
                val there = each(turned, b).let { d -> line[n].count { d[it] > 0 } } / line[n].size.toFloat(); val kept = kind == "framed" || style == "NORMAL" || style == "GLASS_COLOR"
                if (stray > .01f || (if (kind.startsWith("clock")) off > .2f else kept && there < .9f)) bad += "$style $kind ${at[n]}: $off $stray $there"; save(drawn[n], "hand-$style-$kind-${at[n]}-a"); save(turned, "hand-$style-$kind-${at[n]}-b"); "%.3f %.3f %.2f".format(off, stray, there) }
            println("HAND $style $kind $all")
        }
        assertEquals(emptyList<String>(), bad)
    }
    /** What a view looks like. */
    private fun shot(v: android.view.View, how: (android.graphics.Canvas) -> Unit = v::draw) = look(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { how(android.graphics.Canvas(it)) })

    /** The hand goes round on the small picture of a clock too, and nothing else is drawn for it. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun itMovesOnAFolderToo() {
        TestPhone.install("t.a" to "Clock", "t.b" to "Two"); app.prefs[P.onboarded] = true; val a = app.apps.all.first { it.label == "Clock" }; val b = app.apps.all.first { it.label == "Two" }
        app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.icons.forgetAll()
        val with = Item(type = ItemType.FOLDER, title = "With").also(app.store::save); val around = Item(type = ItemType.FOLDER, title = "Around", x = 1f).also(app.store::save); val inner = Item(type = ItemType.FOLDER, title = "Inner", container = around.id).also(app.store::save)
        for (f in listOf(with, inner)) { app.store.save(Item(title = "Clock", target = a.target, container = f.id)); app.store.save(Item(title = "Two", target = b.target, container = f.id)) }
        for ((preview, shape) in listOf("GRID" to "CIRCLE", "LINE" to "SQUARE", "FAN" to "CIRCLE", "STACK" to "CIRCLE", "FIRST" to "CIRCLE", "GRID" to "NONE")) { app.prefs[P.folderPreview] = preview; app.prefs[P.folderIconShape] = shape
            ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
                settle(); val hands = app.icons.turning; val clock = app.icons.of(a); until("it has a hand") { hands[clock] != null }; var ms = 10_000L; hands.clock = { ms }
                fun folder(n: String) = l.window.decorView.all().filterIsInstance<IconView>().first { it.label == n }
                val v = folder("With"); val o = folder("Around"); assertSame("nothing is kept twice", clock, v.folder!![0])
                val one = shot(v); val far = shot(o); val rest = shot(v) { v.drawAtRest(it) }; val c = look(clock); ms = 25_000; assertNotEquals("$preview $shape", one, shot(v)); assertEquals(25, hands.shownOn(v)); assertEquals(c, look(clock))
                assertEquals("a folder in a folder is a picture that stays for longer", far, shot(o)); assertEquals("and so is what is dragged", rest, shot(v) { v.drawAtRest(it) }); v.picture("folder-hand-$preview-$shape")
            } }
        }
    }

    /** Something that changes each second but does not turn is drawn as a whole, as before. */
    @Test fun whatDoesNotTurnIsDrawnAnew() {
        app.prefs[P.clockSeconds] = true; app.icons.seconds(); settle()
        fun clock(name: String, draw: (android.graphics.Canvas, android.graphics.Paint, Int) -> Unit) = Moving(name, true, true, true) { t, x -> Moving.Sketch { c, p -> p.color = -1; c.drawCircle(54f, 54f, 50f, p); p.color = 0xFFCC0000.toInt(); if (x == Tick.DRAWN) draw(c, p, t.second) } }
        fun hand(m: Moving) { fun at(s: Int, x: Moving = m) = app.icons.picture(x, LocalDateTime.of(2026, 1, 1, 6, 0, s), false)!!
            val bare = at(0, m.calm(true)); val it = runCatching { Hand.find(bare, at(Hand.AT), at(Hand.AGAIN), at(Hand.ASKEW)) }; assertTrue("${m.name}: $it", it.exceptionOrNull() is IllegalArgumentException) }
        hand(clock("dot that slides") { c, p, s -> c.drawCircle(24f + s, 70f, 5f, p) }); hand(clock("number") { c, p, s -> p.textSize = 22f; c.drawText("$s", 40f, 80f, p) }); hand(clock("disc that grows") { c, p, s -> c.drawCircle(54f, 54f, s / 2f, p) })
        val ring = clock("ring") { c, p, s -> c.drawArc(24f, 24f, 84f, 84f, -90f, s * 6f, true, p) }
        val b = app.icons.follow("ring", ring) { m, t -> app.icons.picture(m, t, false)!! }; @Suppress("UNCHECKED_CAST") val cache = Icons::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(app.icons) as MutableMap<String, Bitmap>; cache["ring"] = b
        until("it is among those") { b in app.icons.ticking() }; assertNull(app.icons.turning[b]); val t = now.withSecond(10).plusDays(1); val looks = (0..2).map { tick(t.plusSeconds(it * 9L)); look(b) }; assertEquals(3, looks.toSet().size)
    }

    /** Google's clock 7.4 has the hand for the minutes in its icon of one colour where it says that the one for the seconds is. That one then went around once a minute. */
    @Test @org.robolectric.annotation.Config(minSdk = 33) fun handsAreKnownByHowTheyTurn() {
        fun turning(from: Float, to: Float) = android.graphics.drawable.RotateDrawable().apply { drawable = android.graphics.drawable.ColorDrawable(-1); fromDegrees = from; toDegrees = to }
        fun hour() = turning(300f, 5300f)
        fun minute() = turning(60f, 60060f)
        fun second() = turning(180f, 6180f)
        fun nothing() = android.graphics.drawable.ColorDrawable(0)
        fun layers(vararg d: android.graphics.drawable.Drawable) = android.graphics.drawable.LayerDrawable(d)
        fun set(one: android.graphics.drawable.LayerDrawable, hands: Hands, seconds: Boolean = true) = (hands.set(android.graphics.drawable.AdaptiveIconDrawable(nothing(), layers(hour(), minute(), second()), one), LocalDateTime.of(2026, 1, 1, 15, 25, 40), seconds) as android.graphics.drawable.AdaptiveIconDrawable)
        fun android.graphics.drawable.Drawable?.levels() = (this as android.graphics.drawable.LayerDrawable).let { l -> List(l.numberOfLayers) { l.getDrawable(it)?.level } }
        val h = (3 + 12 - 10) * 60 + 25; val m = 3 * 60 + 15; val s = 100; val said = Hands(0, 1, 2, 10, 10, 30)
        for (seconds in listOf(true, false)) {
            val it = set(layers(hour(), nothing(), minute()), said, seconds)
            assertEquals("in one colour", listOf(h, 0, m), it.monochrome.levels()); assertEquals("in colour", listOf(h, m, if (seconds) s else null), it.foreground.levels())
        }
        assertEquals("in the order it says", listOf(h, m, s), set(layers(hour(), minute(), second()), said).monochrome.levels())
        assertEquals("without one for the seconds", listOf(h, m), set(layers(hour(), minute()), said).monochrome.levels())
        val own = set(layers(turning(0f, 360f), turning(0f, 180f), turning(0f, 90f)), said).monochrome.levels(); assertEquals("ones that turn in a way of their own are taken at their word", listOf(h, m, s), own)
    }

    /** Wherever a pack has the middle of its clock. What is laid on top, such as the sign of a work app, hides the hand. */
    @Test @org.robolectric.annotation.Config(qualifiers = "xxhdpi") fun aHandTurnsAroundItsOwnMiddle() {
        val m = Moving("off", true, true, true) { t, x -> Moving.Sketch { c, p -> p.color = -1; c.drawCircle(54f, 54f, 52f, p); if (x == Tick.DRAWN) { p.color = 0xFF0044CC.toInt(); p.strokeWidth = 3f; c.rotate(t.second * 6f, 60f, 46f); c.drawLine(60f, 52f, 60f, 22f, p) } } }
        fun at(s: Int, x: Moving = m) = app.icons.picture(x, LocalDateTime.of(2026, 1, 1, 6, 0, s), false)!!
        val bare = at(0, m.calm(true)); val n = bare.width; val r = android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()); val paint = android.graphics.Paint(3); val much = apart(bare, at(22)).toFloat()
        fun with(h: Hand, s: Int) = bare.copy(Bitmap.Config.ARGB_8888, true).also { h.draw(android.graphics.Canvas(it), r, s, paint) }
        val hand = Hand.find(bare, at(Hand.AT), at(Hand.AGAIN), at(Hand.ASKEW))!!; for (s in 0..55 step 11) assertTrue("$s", apart(with(hand, s), at(s)) < .15f * much)
        val sign = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).drawRect(n * .5f, n * .5f, n.toFloat(), n.toFloat(), android.graphics.Paint()) }
        val under = with(Hand.find(bare, at(Hand.AT), at(Hand.AGAIN), at(Hand.ASKEW), sign)!!, 24); val without = with(hand, 24); val p = (n * .55f).toInt()
        fun lower(b: Bitmap) = look(Bitmap.createBitmap(b, p, p, n - p, n - p))
        assertEquals("hidden", lower(bare), lower(under)); assertNotEquals("it would be there", lower(bare), lower(without)); assertNotEquals("the rest is not", look(bare), look(under))
        assertNull("nothing to be seen", Hand.find(bare, bare, bare, bare))
    }

    /** What is behind a folder of glass is out of focus. There a clock rests, and the one in the folder goes on. */
    @Test @org.robolectric.annotation.Config(minSdk = 31) fun outOfFocusItRests() {
        TestPhone.install("t.a" to "Clock", "t.b" to "Two"); app.prefs[P.onboarded] = true; app.prefs[P.glass] = true; val a = app.apps.all.first { it.label == "Clock" }; val b = app.apps.all.first { it.label == "Two" }
        for (e in listOf(a, b)) app.store.setOverride(AppOverride(e.key, null, Moving.own("clock-light").bytes())); app.icons.forgetAll()
        app.store.save(Item(title = "Clock", target = a.target)); val f = Item(type = ItemType.FOLDER, title = "Folder", x = 1f).also(app.store::save); app.store.save(Item(title = "Two", target = b.target, container = f.id))
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            settle(); val hands = app.icons.turning; until("both have a hand") { listOf(a, b).all { hands[app.icons.of(it)] != null } }; var ms = 10_000L; hands.clock = { ms }
            // Some are in the drawer as well, which is closed.
            fun icon(name: String) = l.window.decorView.all().filterIsInstance<IconView>().last { it.label == name && it.isShown }
            val out = icon("Clock"); shot(out); l.openFolder(f, icon("Folder")); settle(); val inside = icon("Two"); shot(inside); shot(out); assertFalse(out.isDirty)
            ms = 11_000; hands.look(); assertTrue("in the folder it goes on", inside.isDirty || hands.shownOn(inside) == 11); assertFalse("behind it, it rests", out.isDirty || hands.shownOn(out) == 11)
            l.closeFolder(); settle(); hands.look(); assertTrue("and then it is right at once", out.isDirty || hands.shownOn(out) == 11)
        } }
    }

    /** To save power, all of that rests, and the clock looks like one without a hand for the seconds. */
    @Test fun batterySaverHidesIt() {
        TestPhone.install("t.a" to "Clock"); val a = app.apps.all.first { it.label == "Clock" }; app.prefs[P.clockSeconds] = true; app.store.setOverride(AppOverride(a.key, null, Moving.own("clock-light").bytes())); app.icons.refresh(); app.icons.forgetAll(); app.icons.tick(); settle()
        val b = app.icons.of(a); val hands = app.icons.turning; until("it has a hand") { hands[b] != null }; assertTrue(hands.shown); val t = now.plusDays(1).withMinute(20); tick(t); val with = look(b)
        val power = org.robolectric.Shadows.shadowOf(app.getSystemService(android.os.PowerManager::class.java)); power.setIsPowerSaveMode(true); tick(t); tick(t); assertFalse(hands.shown); assertNotEquals("the hand for the minutes has its colour now", with, look(b))
        power.setIsPowerSaveMode(false); tick(t); tick(t); assertTrue(hands.shown); assertEquals(with, look(b))
    }
}
