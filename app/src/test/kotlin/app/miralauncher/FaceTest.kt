package app.miralauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.ColorUtils
import app.miralauncher.icons.Colon
import app.miralauncher.icons.Face
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.FaceKind.Look
import app.miralauncher.icons.Moving
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.model.AppOverride
import app.miralauncher.model.P
import app.miralauncher.online.Degrees
import app.miralauncher.online.Weather
import app.miralauncher.settings.MovingPage
import app.miralauncher.settings.PickerActivity
import app.miralauncher.ui.IconView
import android.widget.TextView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime

/** Moving icons that the user makes. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w360dp-h800dp-xxhdpi")
class FaceTest {
    private val app get() = TestPhone.app
    private val noon = LocalDateTime.of(2026, 12, 24, 10, 8, 35)
    private fun px(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList()
    private fun look(m: Moving, t: LocalDateTime = noon) = app.icons.picture(m, t, false, "CIRCLE")!!
    private fun sheet(name: String, columns: Int, all: List<Bitmap>) { val f = System.getenv("PICTURES") ?: return
        val n = all[0].width; val o = Bitmap.createBitmap(n * columns, n * ((all.size + columns - 1) / columns), Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF9AA3B5.toInt()) }; val c = Canvas(o)
        all.forEachIndexed { i, b -> c.drawBitmap(b, (i % columns * n).toFloat(), (i / columns * n).toFloat(), null) }; java.io.File(f, "$name.png").outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private val sets = mapOf(FaceKind.CALENDAR to listOf(setOf(Face.DATE), setOf(Face.DAY), setOf(Face.MONTH), setOf(Face.DAY, Face.DATE), setOf(Face.DATE, Face.MONTH), setOf(Face.DAY, Face.MONTH), setOf(Face.DAY, Face.DATE, Face.MONTH)),
        FaceKind.CLOCK to listOf(emptySet(), setOf(Face.SECONDS)), FaceKind.DIGITAL to listOf(emptySet(), setOf(Face.DATE), setOf(Face.STACKED), setOf(Face.STACKED, Face.DATE)), FaceKind.WEATHER to listOf(setOf(Face.SIGN), setOf(Face.TEMPERATURE), setOf(Face.SIGN, Face.TEMPERATURE)))
    private fun weather(code: Int, day: Boolean, now: Int = -8) = Weather(now, code, day, emptyList(), Degrees.CELSIUS)
    private fun moving(f: Face, w: Weather = weather(0, true)) = if (f.kind == FaceKind.WEATHER) WeatherIcons.sample(app, f, w) else f.moving(app)

    /** Whatever is turned on or off can be seen, in all backgrounds and next to everything else. */
    @Test fun eachChoiceIsSeen() {
        for (k in FaceKind.entries) { val seen = HashMap<List<Int>, String>(); val all = ArrayList<Bitmap>()
            for (l in k.looks) for (s in sets.getValue(k)) { val f = Face(k, l, 0xFF2A93D5.toInt(), shown = s); if (l == Look.SCENE && Face.SIGN in s) continue
                val b = look(moving(f)); all += b; val was = seen.put(px(b), "$f"); assertNull("$f looks like $was", was) }
            sheet("faces-$k", sets.getValue(k).size, all) }
        for (k in FaceKind.entries) sheet("ready-$k", 8, Face.ready(k).map { look(moving(it)) })
        sheet("marks", 6, listOf("", "NUMBERS", "NONE").flatMap { w -> listOf(Look.PLAIN, Look.DIAL).map { look(Face(FaceKind.CLOCK, it, 0xFF1F8A8A.toInt(), shown = setOf(Face.SECONDS), way = w).moving(app)) } })
        sheet("weathers", 6, listOf(true, false).flatMap { d -> listOf(0, 2, 3, 45, 51, 63, 65, 66, 71, 73, 75, 95).map { look(moving(Face(FaceKind.WEATHER, Look.SCENE, -1, shown = setOf(Face.TEMPERATURE)), weather(it, d))) } })
    }

    /** By itself, what is written can be read on every colour that is offered. */
    @Test fun wordsCanBeRead() {
        for (k in FaceKind.entries) for (l in k.looks.filterNot { it.ofSky }) for (c in Face.COLORS) { val f = Face(k, l, c); val on = if (l.two && l != Look.SHADE) f.seconds else c
            assertTrue("$f: ${ColorUtils.calculateContrast(f.words, on)}", ColorUtils.calculateContrast(f.words, on) >= 2.9) }
    }

    /** The page names the colour that the icon really has: in front of the sky, words are white whatever colour was chosen for other backgrounds. */
    @Test fun theColorNamedIsTheOneSeen() { for (l in listOf(Look.SCENE, Look.SKY)) { val f = Face(FaceKind.WEATHER, l, Face.COLORS[0], shown = setOf(Face.TEMPERATURE)); assertEquals(android.graphics.Color.WHITE, f.words); assertEquals("$l", px(look(moving(f.copy(ink = -1, look = Look.SKY)))), px(look(moving(f.copy(look = Look.SKY))))) } }

    /** What is kept is the same when it is read again, and nonsense is not taken for one. */
    @Test fun theyAreKept() {
        for (k in FaceKind.entries) for (f in Face.ready(k)) { assertEquals(f, Face.read("$f")); val m = Moving.read(app, f.moving(app).bytes())!!; assertEquals("$f", m.name); assertTrue(m.bytes().size < 200) }
        for (x in listOf("", "mine", "mine|CALENDAR|DIAL|||||x|", "mine|NONE|PLAIN||||||", "own|clock-light")) assertNull(x, Face.read(x))
    }

    /** Those from before they could be changed look the same when they are taken as a start. */
    @Test fun theOldOnesCanBeChanged() {
        for (n in Face.OWN.keys) for (s in listOf(false, true)) { app.prefs[P.clockSeconds] = s; val old = Moving.own(n); assertEquals(n, px(look(old)), px(look(Face.like(old.name, s)!!.moving(app)))) }
        for (g in WeatherIcons.OWN) assertEquals(g, px(look(WeatherIcons.of(app, g, null)!!)), px(look(Face.like("weather|$g", false)!!.moving(app))))
    }

    /** A clock has the hand for the seconds that was chosen for it, whatever the others have. */
    @Test fun secondsAreChosenForEach() {
        for (all in listOf(false, true)) { app.prefs[P.clockSeconds] = all
            for (s in listOf(false, true)) { val m = Face(FaceKind.CLOCK, Look.PLAIN, -1, shown = if (s) setOf(Face.SECONDS) else emptySet()).moving(app)
                assertEquals("all $all, this one $s", s, px(look(m)) != px(look(m, noon.withSecond(10)))) } }
    }

    /** Hours are counted as the phone does, or as the user likes. */
    @Test fun hoursAreCountedEitherWay() {
        fun of(way: String) = px(look(Face(FaceKind.DIGITAL, Look.PLAIN, -1, way = way).moving(app), noon.withHour(21)))
        assertNotEquals(of("12"), of("24")); android.provider.Settings.System.putString(app.contentResolver, "time_12_24", "24"); assertEquals(of("24"), of("")); android.provider.Settings.System.putString(app.contentResolver, "time_12_24", "12"); assertEquals(of("12"), of(""))
    }

    private fun colon(vararg x: String, look: Look = Look.PLAIN, back: Int = -1) = Face(FaceKind.DIGITAL, look, back, shown = setOf(Face.BLINK) + x).moving(app)
    /** The colon is there for a second and gone for the next, while the digits stay where they are. Where nothing moves, it is there. */
    @Test fun theColonFlashes() {
        for (l in listOf(Look.PLAIN, Look.SHADE, Look.SEGMENTS)) { val m = colon(look = l)
            fun at(s: Int, of: Moving = m): Bitmap { return look(of, noon.withSecond(s)) }
            val on = at(34); val off = at(35)
            assertNotEquals("$l", px(on), px(off)); assertEquals(px(on), px(at(36))); assertEquals(px(off), px(at(37))); assertEquals("$l: as it is without flashing", px(look(Face(FaceKind.DIGITAL, l, -1).moving(app), noon)), px(on)); assertEquals("$l: for what stands still", px(on), px(at(35, m.calm())))
            // Only what is around the middle changes: no digit moves.
            val n = on.width; val a = px(on); val b = px(off); val where = a.indices.filter { a[it] != b[it] }.map { it % n }; assertTrue("$l: ${where.min()} to ${where.max()} of $n", where.max() - where.min() < n * .09f)
            sheet("colon-$l", 2, listOf(on, off)) }
        for (m in listOf(colon(Face.STACKED), colon(look = Look.FLIP))) assertTrue("there is none", !m.ticks)
        app.prefs[P.clockSeconds] = true; assertEquals("the setting for hands has no say in it", px(look(Face(FaceKind.DIGITAL, Look.PLAIN, -1).moving(app), noon.withSecond(1))), px(look(Face(FaceKind.DIGITAL, Look.PLAIN, -1).moving(app), noon.withSecond(2))))
    }

    /** Laid on the clock without it, the colon looks as if all had been drawn at once, in each icon style and whatever the time. */
    @Test @Config(minSdk = 33) fun theColonFitsOnAnyStyle() {
        val bad = ArrayList<String>(); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        for (style in listOf("NORMAL", "GLYPH", "LIQUID", "GLASS", "GLASS_COLOR", "THEMED", "STUDIO")) { app.prefs[P.iconStyle] = style; app.icons.refresh()
            for (t in listOf(noon.withSecond(0), noon.withHour(9).withSecond(0))) { val m = colon(look = Look.SHADE, back = 0xFF3568D4.toInt()); val first = IconStyle.Findings(); fun make(m: Moving): Bitmap = IconStyle.alike(first) { app.icons.picture(m, t, true)!! }
                val bare = make(m.calm(true)); val whole = make(m); val c = Colon.find(bare, whole); if (c == null) { bad += "$style: none"; continue }
                val n = bare.width; val made = bare.copy(Bitmap.Config.ARGB_8888, true).also { c.draw(Canvas(it), android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()), 2, p) }; val gone = bare.copy(Bitmap.Config.ARGB_8888, true).also { c.draw(Canvas(it), android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()), 3, p) }
                if (!gone.sameAs(bare)) bad += "$style: not gone"
                val a = px(made); val b = px(whole); val far = a.indices.maxOf { i -> (0..24 step 8).maxOf { s -> kotlin.math.abs((a[i] ushr s and 255) * (if (s == 24) 255 else a[i] ushr 24) - (b[i] ushr s and 255) * (if (s == 24) 255 else b[i] ushr 24)) / 255 } }; if (far > 24) bad += "$style: $far" } }
        assertEquals(emptyList<String>(), bad)
    }

    private fun open(now: Face?, f: (PickerActivity, org.robolectric.android.controller.ActivityController<PickerActivity>) -> Unit) =
        org.robolectric.Robolectric.buildActivity(PickerActivity::class.java, PickerActivity.icon(app, null, now?.moving(app)?.bytes())).setup().let { c -> try { f(c.get(), c) } finally { c.close() } }
    private fun PickerActivity.tap(t: Int) { settle(); window.decorView.all().filterIsInstance<android.widget.ListView>().first().let { l -> val i = (0 until l.count).first { l.getItemAtPosition(it) == getString(t) }; l.performItemClick(null, i, i.toLong()) }; drawn() }
    private fun drawn() = repeat(60) { Thread.sleep(10); settle() }
    private val PickerActivity.page get() = window.decorView.all().filterIsInstance<MovingPage>().single()
    private fun PickerActivity.named(t: Int) = page.all().first { it.contentDescription == getString(t) || (it as? TextView)?.text == getString(t) }
    private val titles = mapOf(FaceKind.CALENDAR to R.string.face_calendar, FaceKind.CLOCK to R.string.face_clock, FaceKind.DIGITAL to R.string.face_digital, FaceKind.WEATHER to R.string.weather)

    /** Everything on the page changes the icon, and nothing flickers: each picture stays where it is until the next one is ready. */
    @Test @Config(qualifiers = "w400dp-h2200dp-xhdpi") fun aPageForEach() {
        for (k in FaceKind.entries) open(null) { a, _ ->
            a.tap(R.string.moving_icons); a.tap(titles.getValue(k)); a.picture("face-page-$k"); val p = a.page
            val pictures = p.all().filterIsInstance<android.widget.ImageView>().filter { it.isShown }; assertTrue(pictures.all { it.drawable != null })
            fun does(what: String, v: android.view.View) { val was = p.face; val before = p.all(); v.performClick(); assertNotEquals(what, was, p.face); assertTrue(what, pictures.all { it.drawable != null }); assertEquals("$what: the same views", before, p.all()); drawn() }
            for (l in k.looks.drop(1) + k.looks[0]) { does("$k $l", a.named(l.title)); assertEquals(l, p.face.look); assertTrue(a.named(l.title).isSelected); assertEquals("$l", !l.ofSky, a.named(R.string.face_color).isShown); assertEquals("$l", l.two, a.named(R.string.face_second).isShown) }
            if (k == FaceKind.WEATHER) does("one colour", a.named(Look.PLAIN.title))
            does("colour", p.all().first { it.contentDescription == "#1F8A8A" }); assertEquals(0xFF1F8A8A.toInt(), p.face.back)
            for (s in p.all().filterIsInstance<androidx.appcompat.widget.SwitchCompat>().filter { it.isShown }) { if (!s.isEnabled) continue; does("${s.text}", s); if (s.isEnabled) does("${s.text} again", s) }
            if (k == FaceKind.CALENDAR || k == FaceKind.WEATHER) { val all = p.all().filterIsInstance<androidx.appcompat.widget.SwitchCompat>(); for (s in all) if (s.isEnabled && s.isChecked) s.performClick(); assertEquals("something stays", 1, p.face.shown.size); assertTrue(all.single { it.isChecked }.let { !it.isEnabled }) }
            a.picture("face-after-$k")
        }
    }

    /** One that is there already is where the page begins, and what was made so far outlives a turn of the phone. */
    @Test fun itGoesOnFromTheOneThatIsThere() {
        val f = Face(FaceKind.CALENDAR, Look.RINGS, 0xFF8A3FC9.toInt(), shown = setOf(Face.DATE, Face.MONTH))
        open(f) { a, c -> a.tap(R.string.face_edit); assertEquals(f, a.page.face); a.named(Look.FLIP.title).performClick(); settle(); val made = a.page.face
            val state = android.os.Bundle(); c.saveInstanceState(state)
            val again = org.robolectric.Robolectric.buildActivity(PickerActivity::class.java, a.intent).setup(state); try { settle(); assertEquals(made, again.get().page.face); again.get().onBackPressedDispatcher.onBackPressed(); settle(); assertEquals(app.getString(R.string.moving_icons), again.get().title)
                again.get().onBackPressedDispatcher.onBackPressed(); settle(); assertEquals(app.getString(R.string.choose_icon), again.get().title) } finally { again.close() } }
        open(null) { a, _ -> assertTrue(a.window.decorView.all().none { (it as? TextView)?.text == app.getString(R.string.face_edit) }) }
    }

    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun across() = open(Face.ready(FaceKind.DIGITAL)[3]) { a, _ -> a.tap(R.string.face_edit); a.picture("face-across"); val use = a.page.findViewById<android.view.View>(R.id.face_use); val r = android.graphics.Rect(); assertTrue(use.getGlobalVisibleRect(r) && r.height() == use.height) }

    /** In the drawer: the colon is where it belongs after the next minute as well, and stays there with the battery saver. */
    @Test @Config(minSdk = 36) fun theColonKeepsUpWithTheTime() {
        TestPhone.install("t.a" to "One"); val p = app.prefs; p[P.onboarded] = true; p[P.clockSeconds] = false
        app.store.setOverride(AppOverride(app.apps.all.single { it.label == "One" }.key, null, colon().bytes())); app.icons.forgetAll()
        TestPhone.launcher { a -> a.openDrawer(); settle(); fun icon() = a.window.decorView.all().filterIsInstance<IconView>().first { it.label == "One" }.icon!!
            fun wait(f: () -> Boolean) { repeat(200) { if (!f()) { Thread.sleep(20); settle() } }; assertTrue(f()) }
            wait { app.icons.turning[icon()] != null }; assertEquals("only the colon is drawn each second", emptySet<Bitmap>(), app.icons.ticking())
            fun whole(): List<Int> { val i = icon(); val b = i.copy(Bitmap.Config.ARGB_8888, true); app.icons.turning[i]!!.draw(Canvas(b), android.graphics.RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), 0, android.graphics.Paint(3)); return px(b) }
            val was = app.icons.turning[icon()]; val t = LocalDateTime.now().plusDays(1).withHour(12).withMinute(34).withSecond(0); val bare = px(icon()); app.icons.tick(t); wait { px(icon()) != bare }; assertTrue("another one", app.icons.turning[icon()] !== was)
            val want = app.icons.picture(colon().calm(), t, true)!!; val got = whole(); val all = px(want); assertTrue("as if drawn at once", all.indices.count { i -> (0..24 step 8).any { kotlin.math.abs((all[i] ushr it and 255) - (got[i] ushr it and 255)) > 30 } } < all.size / 200)
            org.robolectric.Shadows.shadowOf(app.getSystemService(android.os.PowerManager::class.java)).setIsPowerSaveMode(true); app.icons.tick(t); wait { app.icons.turning[icon()] == null }; wait { px(icon()) != bare }; assertTrue("it rests", !app.icons.turning.shown) }
    }

    /** The arrow at the top leads back as the phone's own way does, page by page. */
    @Test fun theArrowLeadsBack() = open(null) { a, _ ->
        a.tap(R.string.moving_icons); a.tap(R.string.face_digital)
        fun arrow() = a.window.decorView.all().filterIsInstance<androidx.appcompat.widget.Toolbar>().first().let { b -> b.all().filterIsInstance<android.widget.ImageButton>().first { it.contentDescription == b.navigationContentDescription } }
        assertTrue(arrow().isShown); arrow().performClick(); settle(); assertEquals(app.getString(R.string.moving_icons), a.title); arrow().performClick(); settle(); assertEquals(app.getString(R.string.choose_icon), a.title); arrow().performClick(); settle(); assertTrue("out of it", a.isFinishing)
    }

    /** On the home screen too: its hand moves although those of all other clocks are off, and rests with the battery saver. */
    @Test @Config(minSdk = 36) fun oneClockAloneHasAHand() {
        TestPhone.install("t.a" to "One", "t.b" to "Two"); val p = app.prefs; p[P.onboarded] = true; p[P.clockSeconds] = false; fun key(n: String) = app.apps.all.single { it.label == n }.key
        app.store.setOverride(AppOverride(key("One"), null, Face(FaceKind.CLOCK, Look.DIAL, 0xFF2F5FC4.toInt(), shown = setOf(Face.SECONDS)).moving(app).bytes())); app.store.setOverride(AppOverride(key("Two"), null, Moving.own("clock-light").bytes())); app.icons.forgetAll()
        TestPhone.launcher { a -> a.openDrawer(); settle(); fun icon(n: String) = a.window.decorView.all().filterIsInstance<IconView>().first { it.label == n }.icon!!
            repeat(200) { if (app.icons.turning[icon("One")] == null) { Thread.sleep(20); settle() } }; assertTrue(app.icons.turning.shown); assertTrue("it has one", app.icons.turning[icon("One")] != null); assertNull("the other has none", app.icons.turning[icon("Two")]); assertEquals("nothing is drawn as a whole each second", emptySet<Bitmap>(), app.icons.ticking())
            org.robolectric.Shadows.shadowOf(app.getSystemService(android.os.PowerManager::class.java)).setIsPowerSaveMode(true); app.icons.tick(); settle(); assertTrue("it rests", !app.icons.turning.shown) }
    }
}
