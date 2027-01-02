package app.miralauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SeekBarPreference
import androidx.test.core.app.ActivityScenario
import app.miralauncher.icons.Looks
import app.miralauncher.icons.Icons
import app.miralauncher.settings.IconStudio
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.shown
import app.miralauncher.icons.Face
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.Moving
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.MovingPage
import app.miralauncher.settings.FitActivity
import app.miralauncher.settings.Paper
import app.miralauncher.R
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.Page
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.Fonts
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.service.Badge
import app.miralauncher.service.BadgeService
import app.miralauncher.ui.IconView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.lang.ref.WeakReference
import java.util.Random
import java.util.concurrent.TimeUnit

/**
 * Someone plays with the settings: each slider is dragged from one end to the other, and looks are changed in quick succession. What that sets off must
 * not pile up in memory while it goes on, and has to be gone once it is over.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-560dpi", shadows = [MemoryTest.Busy::class])
class MemoryTest {
    /** Every app has an older icon, a picture of its own on which there is a lot to see. Those take the most work. */
    @org.robolectric.annotation.Implements(android.content.pm.LauncherActivityInfo::class) class Busy {
        @org.robolectric.annotation.RealObject lateinit var real: android.content.pm.LauncherActivityInfo
        @org.robolectric.annotation.Implementation fun getIcon(density: Int): Drawable {
            val dice = Random(real.componentName.hashCode().toLong()); val p = Paint(Paint.ANTI_ALIAS_FLAG); val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            fun color() = dice.nextInt() or (255 shl 24)
            c.drawColor(color()); repeat(60) { p.color = color(); c.drawCircle(dice.nextInt(192).toFloat(), dice.nextInt(192).toFloat(), 4f + dice.nextInt(20), p) }
            return BitmapDrawable(RuntimeEnvironment.getApplication().resources, b)
        }
    }

    private fun collect() = repeat(3) { Runtime.getRuntime().gc(); Thread.sleep(40) }
    /** What is in use, in MB. */
    private fun used(): Int { collect(); return Runtime.getRuntime().run { (totalMemory() - freeMemory() shr 20).toInt() } }
    /** How many there are of everything that is Mira's own or that Android shows for it. */
    private fun things(): Map<String, Int> {
        collect(); app.icons.behind(); collect() // Pictures that are gone are only crossed off the list of clocks when somebody looks at it.
        val beans = Class.forName("java.lang.management.ManagementFactory").getMethod("getPlatformMBeanServer").invoke(null)!!; val name = Class.forName("javax.management.ObjectName")
        val said = Class.forName("javax.management.MBeanServer").getMethod("invoke", name, String::class.java, Array<Any>::class.java, Array<String>::class.java)
            .invoke(beans, name.getConstructor(String::class.java).newInstance("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram", arrayOf<Any?>(null), arrayOf("[Ljava.lang.String;")) as String
        val out = HashMap<String, Int>(); for (l in said.lines()) l.trim().split(Regex("\\s+")).let { if (it.size > 3 && OURS.any(it[3]::startsWith) && !it[3].startsWith("androidx.test.")) out.merge(it[3], it[1].toInt(), Int::plus) }
        return out
    }
    /** Pictures keep their points outside of the memory that [used] sees, so they are counted. */
    private fun pictures() = things()["android.graphics.Bitmap"] ?: 0
    private fun moment() = shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS)
    /** Until nothing is being drawn any more. */
    private fun rest() { var last = -1; var same = 0; val end = System.currentTimeMillis() + 60_000; while (same < 4 && System.currentTimeMillis() < end) { settle(); Thread.sleep(150); val n = Thread.getAllStackTraces().count { (t, s) -> t.name in setOf("icons", "examples", "fill", "pictures") && s.none { it.methodName == "getTask" } }; same = if (n == 0 && last == 0) same + 1 else 0; last = n } }

    private fun PreferenceGroup.all(): List<Preference> = (0 until preferenceCount).map(::getPreference).flatMap { if (it is PreferenceGroup) it.all() else listOf(it) }
    private fun SettingsScreen.sliders() = supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().flatMap { it.preferenceScreen?.all().orEmpty() }.filterIsInstance<SeekBarPreference>().filter { it.isVisible && it.isEnabled }

    private fun phone(apps: Int) {
        TestPhone.install(*(1..apps).map { "t.a$it" to "App $it" }.toTypedArray())
        app.prefs[P.iconFrames] = "CONTINUE"; app.prefs[P.iconShape] = "TEARDROP"
        for ((i, m) in PICKED.withIndex()) app.store.setOverride(AppOverride(TestPhone.key("t.a${i + 1}"), null, Moving.of(app, m)!!.bytes()))
    }
    /** No setting takes away what was picked by hand. */
    private fun picked() = PICKED.forEachIndexed { i, m -> assertEquals(m, app.store.overrides[TestPhone.key("t.a${i + 1}")]?.icon?.let { Moving.read(app, it) }?.name) }

    @Test fun slidersLeaveNothingBehind() {
        phone(40); val gone = ArrayList<Pair<String, WeakReference<Activity>>>(); val most = ArrayList<Pair<Int, String>>(); var moved = 0
        for (page in Page.TITLES.keys - Page.APART) ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s ->
            var n = 0; s.onActivity { moment(); gone += page to WeakReference(it); n = it.sliders().size }
            if (n > 0) {
                val before = used(); for (i in 0 until n) { for (k in 0..STEPS) s.onActivity { a -> a.sliders().getOrNull(i)?.run { value = min + (max - min) * k / STEPS }; moment(); app.apps.all.forEach(app.icons::of) }; moved++ }
                most += used() - before to page
            }
        }
        val worst = most.sortedByDescending { it.first }.take(5); println("Sliders: $moved, MB while they were dragged: $worst")
        assertTrue("sliders were found: $moved", moved > 30); assertTrue("MB that piled up: $worst", worst.first().first < PILE)
        picked(); rest(); collect(); val left = gone.filter { it.second.get() != null }.map { it.first }; assertTrue("closed, but still in memory: $left", left.size < 2) // Android itself may hold on to the last one.
    }

    /** The same for those of the icon studio, which draws all it shows anew on the way. */
    @Test fun slidersOfTheIconStudioLeaveNothingBehind() {
        phone(12); app.prefs[P.iconStyle] = Icons.STUDIO; val gone = ArrayList<WeakReference<Activity>>(); val most = ArrayList<Pair<Int, String>>(); var moved = 0
        fun bars(a: Activity) = a.findViewById<android.view.View>(R.id.bench_panel).all().filterIsInstance<android.widget.SeekBar>()
        fun told(b: android.widget.SeekBar) = android.widget.SeekBar::class.java.getDeclaredField("mOnSeekBarChangeListener").apply { isAccessible = true }[b] as android.widget.SeekBar.OnSeekBarChangeListener
        for ((tab, look, shape) in listOf(Triple(1, Looks.LEATHER, "STAR"), Triple(1, Looks.LEATHER, "CUSTOM"), Triple(1, Looks.LEATHER, "PEBBLE"), Triple(2, Looks.SMOKY, "FLOWER"), Triple(3, Looks.WOOD, "VESSEL"), Triple(4, Looks.LINES, "CIRCLE"), Triple(5, Looks.NEON, "CYLINDER"), Triple(6, Looks.VINTAGE, "TEARDROP"))) {
            look.put(app.prefs); app.prefs[P.iconShape] = shape
            ActivityScenario.launch<IconStudio>(IconStudio.intent(app, tab)).use { s -> var n = 0; s.onActivity { settle(); gone += WeakReference(it); n = bars(it).size }; val before = used()
                for (i in 0 until n) { s.onActivity { a -> bars(a).getOrNull(i)?.let { b -> val t = told(b); t.onStartTrackingTouch(b); for (k in 0..STEPS) { val to = b.max * k / STEPS; b.progress = to; t.onProgressChanged(b, to, true); moment() }; t.onStopTrackingTouch(b) }; settle() }; moved++ }
                most += used() - before to "$tab $shape" }
        }
        println("Sliders of the studio: $moved, MB while they were dragged: $most"); assertTrue("sliders were found: $moved", moved >= 14); assertTrue("MB that piled up: $most", most.maxOf { it.first } < PILE)
        rest(); collect(); assertTrue("closed, but still in memory", gone.count { it.get() != null } < 2)
    }

    @Test fun looksLeaveNothingBehind() {
        phone(12)
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { l ->
            l.openDrawer(); settle(); val looks = listOf(P.iconShape to listOf("CIRCLE", "SQUARE", "FLOWER", "TEARDROP"), P.iconStyle to listOf("GLASS", "GLYPH", "LIQUID", "STUDIO", "NORMAL"), P.iconFrames to listOf("FILL", "MATCH", "CONTINUE"))
            fun round() { for ((p, all) in looks) for (x in all) { app.prefs[p] = x; moment(); app.apps.all.forEach(app.icons::of) } }
            // The first time, things are made that stay for good.
            round(); rest(); val before = used(); val seen = pictures(); round(); val during = used(); rest(); val after = used(); val now = pictures()
            println("Looks: $before, $during and then $after MB, $seen and then $now pictures")
            picked(); assertTrue("MB that piled up: $before, $during", during - before < PILE); assertTrue("MB that stayed: $before, $after", after - before < 10); assertTrue("pictures that stayed: $seen, $now", now - seen < app.apps.all.size / 2)
        } }
    }

    /** Each part of Mira is opened and closed again and again. Whatever there is more of each time stays behind. */
    @Test fun whatIsClosedIsGone() {
        phone(12); val p = app.prefs; p[P.onboarded] = true; p[P.iconFrames] = "FILL"; p[P.badgeStyle] = "COUNT"; val keys = (1..12).map { TestPhone.key("t.a$it") }
        app.store.save(Group(1, "Inner", GroupType.FOLDER, 1, apps = keys.take(3))); app.store.save(Group(2, "Outer", GroupType.FOLDER, 2, apps = keys.drop(3).take(4) + Group.ref(1)))
        app.store.save(Item(title = "App 1", target = app.apps[keys[0]]!!.target)); app.store.save(Item(type = ItemType.FOLDER, title = "Outer", link = -2, x = 1f))
        fun page(c: Class<out Activity>, more: (Intent) -> Unit = {}, then: (Activity) -> Unit = {}) = ActivityScenario.launch<Activity>(Intent(app, c).also(more)).use { s -> s.onActivity { settle(); then(it); settle() } }
        fun settings(name: String, then: (Activity) -> Unit = {}) = page(SettingsScreen::class.java, { it.putExtra(SettingsScreen.EXTRA_PAGE, name) }, then)
        /** Opens what has to be chosen there, and closes it again. */
        fun asks(name: String, row: Int) = settings(name) { a -> val x = (a as SettingsScreen).supportFragmentManager.fragments.filterIsInstance<PreferenceFragmentCompat>().flatMap { it.preferenceScreen.all() }.first { it.title == a.getString(row) }; x.performClick(); settle(); ShadowDialog.getLatestDialog()!!.also { assertTrue("$row", it.isShowing) }.dismiss() }
        fun swipes(a: Activity, i: Int) = repeat(2 + i % 3) { a.findViewById<android.view.View>(R.id.pick_table).onKeyDown(22, android.view.KeyEvent(0, 22)); settle(); Thread.sleep(30) }
        fun told(vararg pkg: String) { org.robolectric.util.ReflectionHelpers.setStaticField(BadgeService::class.java, "badges", pkg.associate { "$it#-1" to Badge(1, null) }); BadgeService.onChange?.invoke() }
        fun LauncherActivity.icon(name: String) = shown().filterIsInstance<IconView>().first { it.label == name }
        fun LauncherActivity.edit(name: String) { icon(name).performLongClick(); settle(); press(R.string.edit); ShadowDialog.getLatestDialog()!!.dismiss() }
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            fun home(f: (LauncherActivity) -> Unit): (Int) -> Unit = { s.onActivity { a -> f(a); settle() } }
            val parts = linkedMapOf<String, (Int) -> Unit>(
                "the app drawer" to home { it.openDrawer(); settle(); it.closeDrawer() },
                "a folder in a folder" to home { a -> a.openFolder(app.store.items.first { it.type == ItemType.FOLDER }, null); settle(); a.icon("Inner").performClick(); settle(); a.closeFolders() },
                "a folder that splits the screen" to home { a ->
                    p[P.folderStyle] = "SPLIT"; a.openFolder(app.store.items.first { it.type == ItemType.FOLDER }, a.icon("Outer")); settle(); a.icon("Inner").performClick(); settle(); a.closeFolder(); settle(); a.closeFolders(); settle(); p[P.folderStyle] = "WINDOW"
                },
                "the menu of an app" to home { it.icon("App 1").performLongClick(); settle(); it.closePopup() },
                "the menu of a folder" to home { it.icon("Outer").performLongClick(); settle(); it.closePopup() },
                "editing an app" to home { it.edit("App 1") }, "editing a folder" to home { it.edit("Outer") },
                "search" to home { a -> a.openSearch(); for (q in listOf("a", "ap", "app")) { a.shown().filterIsInstance<android.widget.EditText>().first().setText(q); settle() }; a.closeSearch() },
                "the pages" to home { it.openPreviews(); settle(); it.closePreviews() }, "the widgets" to home { it.openWidgets(); settle(); it.closeWidgets() },
                "building the home screen" to home { p[P.desktopCols] = 5; it.rebuild(); settle(); p[P.desktopCols] = 4; it.rebuild() },
                "icons that come and go" to home { a ->
                    val i = Item(title = "App 5", target = app.apps[keys[4]]!!.target, x = 2f, y = 2f); app.store.save(i); a.rebuild(); settle(); i.x = 3f; app.store.save(i); a.rebuild(); settle()
                    a.removeItem(i); a.rebuild(); settle(); app.changed()
                },
                "a folder that changes while it is open" to home { a ->
                    a.openFolder(app.store.items.first { it.type == ItemType.FOLDER }, null); settle(); val g = app.store.groups.first { it.title == "Outer" }; val was = g.apps
                    g.apps = was.reversed(); app.store.save(g); app.changed(); settle(); g.apps = was; app.store.save(g); app.changed(); settle(); a.closeFolders()
                }, "notifications" to home { told("t.a1", "t.a4"); settle(); told() },
                "turning the phone" to home { TestPhone.turn(it, "w720dp-h360dp-land"); TestPhone.turn(it, "w360dp-h720dp-port") },
                "being away" to { _ -> s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); settle() },
                "beginning anew" to { _ -> s.recreate(); settle() },
                "dark mode" to home { p[P.nightMode] = "ALWAYS"; settle(); p[P.nightMode] = "OFF" },
                "an app that changes" to home { app.icons.forget("t.a1"); app.changed() },
                "settings" to { i -> settings((Page.TITLES.keys - Page.APART).elementAt(i % 6)) }, "the icon style" to { _ -> asks("icons", R.string.icon_style) }, "the icon shape" to { _ -> asks("icons", R.string.icon_shape) },
                "the scroll effect" to { _ -> asks("home_scroll", R.string.scroll_effect) }, "the wallpapers" to { i -> page(PickActivity::class.java, { it.putExtras(PickActivity.intent(app, walls = true)) }) { a -> swipes(a, i) } },
                "the themes" to { i -> page(PickActivity::class.java, { it.putExtras(PickActivity.intent(app, walls = false)) }) { a -> swipes(a, i); (a as PickActivity).openAll(); settle() } }, "the studio" to { _ -> settings("themes_studio") },
                "the icon studio" to { i -> page(IconStudio::class.java, { it.putExtras(IconStudio.intent(app, i % 7)) }) { a -> val root = a.window.decorView; app.prefs[P.iconStyle] = Icons.STUDIO; Looks.entries[i % 5].put(app.prefs); settle(); Thread.sleep(40); settle()
                    root.all().filterIsInstance<android.widget.SeekBar>().firstOrNull()?.let { bar -> val f = android.widget.SeekBar::class.java.getDeclaredField("mOnSeekBarChangeListener").apply { isAccessible = true }[bar] as android.widget.SeekBar.OnSeekBarChangeListener
                        f.onStartTrackingTouch(bar); for (n in 0..12) f.onProgressChanged(bar, n, true); settle(); f.onStopTrackingTouch(bar) }; a.findViewById<android.view.View>(R.id.bench_layers).performClick(); settle(); Thread.sleep(40) } },
                "a font of the user's own" to { _ -> val name = Fonts.put(app, "Blocks", javaClass.getResourceAsStream("/blocks.ttf")!!.readBytes())!!; app.prefs[P.desktopCell.labelFont] = Fonts.OWN + name; settings("home_names"); Fonts.remove(app, name) },
                "a moving icon that is being made" to { i -> page(PickerActivity::class.java, { it.putExtra("mode", "icon").putExtra("now", Face.ready(FaceKind.entries[i % 4])[0].moving(app).bytes()) }) { a ->
                    val root = a.window.decorView; root.all().filterIsInstance<android.widget.ListView>().first().let { it.performItemClick(null, 0, 0) }; settle(); val page = root.all().filterIsInstance<MovingPage>().single()
                    page.all().first { v -> v.contentDescription == "#1F8A8A" }.performClick(); Thread.sleep(30) } },
                "a picture that is being placed" to { _ -> Paper.trying = Paper.Trial(android.graphics.Bitmap.createBitmap(90, 90, android.graphics.Bitmap.Config.ARGB_8888), true); page(FitActivity::class.java) { a -> a.findViewById<android.view.View>(R.id.fit_stage).isShown; Thread.sleep(30) } },
                "tabs and folders" to { _ -> page(GroupsActivity::class.java) }, "a theme" to { i -> page(ImportActivity::class.java, { it.putExtra(ImportActivity.EXTRA_READY, "${i % 3}") }) },
            )
            val bad = ArrayList<String>()
            for ((name, act) in parts) {
                val t = System.currentTimeMillis(); fun again() { repeat(TIMES, act); settle(); ShadowDialog.reset() } // The simulated phone holds on to every dialog it has ever shown.
                repeat(3, act); settle(); ShadowDialog.reset(); val a = things(); again(); val b = things(); again(); val c = things()
                // Something that is made ahead or kept for the next time does not grow with each time.
                fun grew(x: Map<String, Int>, y: Map<String, Int>, k: String, times: Int) = (y[k] ?: 0) - (x[k] ?: 0) >= times * 2 / 3
                var more = c.keys.filter { grew(a, b, it, TIMES) && grew(b, c, it, TIMES) }
                // Other tests have left things of their own, and icons may still be on their way. What really stays goes on growing.
                if (more.isNotEmpty()) { rest(); val d = things(); repeat(3) { again() }; rest(); val e = things(); more = more.filter { grew(d, e, it, 3 * TIMES) }.map { "$it ${a[it] ?: 0} ${b[it]} ${c[it]}, ${d[it]} ${e[it]}" } }
                println("Closed: $name, ${System.currentTimeMillis() - t} ms $more"); if (more.isNotEmpty()) bad += "$name: $more"
            }
            assertTrue(bad.joinToString("\n"), bad.isEmpty())
        }
    }

    /** A clock that changes gets a new second hand. The old ones go along with their pictures, without waiting for a clock to be drawn. */
    @Test fun noSecondHandOutlivesItsClock() {
        phone(3); app.prefs[P.clockSeconds] = true
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            settle(); val hand = "app.miralauncher.icons.Hand"; val before = things()[hand] ?: 0
            repeat(30) { s.onActivity { app.icons.forget("t.a1"); app.changed() }; settle() }
            rest(); val after = things()[hand] ?: 0; println("Hands: $before, $after"); assertTrue("second hands: $before, then $after", after < before + 5)
        }
    }

    private companion object {
        val PICKED = listOf("own|clock-dark", "mine|CLOCK|DIAL|FF2F5FC4||||SECONDS|NUMBERS", "mine|DIGITAL|SEGMENTS|FF10231C||||BLINK|", "weather|sky")
        /** What is counted. */
        val OURS = listOf("app.miralauncher.", "android.view.", "android.widget.", "android.app.", "android.graphics.Bitmap", "androidx.")
        /** So often each part is opened between two counts. */
        const val TIMES = 9
        /** So many times each slider moves. */
        const val STEPS = 8
        /** So many MB may wait at a time. */
        const val PILE = 60
    }
}
