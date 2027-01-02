package app.miralauncher

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.Choice
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.ThemeSet
import app.miralauncher.backup.Themes
import app.miralauncher.model.P
import app.miralauncher.alive.Film
import app.miralauncher.alive.LiveView
import app.miralauncher.alive.MovingPaper
import app.miralauncher.backup.Wallpapers
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.Paper
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.Shelf
import app.miralauncher.settings.Shades
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.fakes.RoboMenu
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** The page with all themes, and that of one of them with its variants. On a screen so high that nothing has to be scrolled to. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h2600dp-xhdpi")
class ThemePageTest {
    private val app get() = App.of(RuntimeEnvironment.getApplication())
    private val p get() = app.prefs
    private val themes get() = Themes(app)
    private fun s(id: Int, vararg a: Any) = app.getString(id, *a)

    private fun Activity.texts() = window.decorView.all().filter { it.isShown }.mapNotNull { (it as? TextView)?.text?.toString() }
    private fun Activity.named(id: Int) = window.decorView.all().filter { it.id == id && it.isShown }
    private fun View.words() = all().filterIsInstance<TextView>().map { "${it.text}" }
    private fun Activity.tap(words: String) { window.decorView.all().first { it.isShown && (it as? TextView)?.text?.toString() == words }.let { v -> generateSequence(v) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick() }; settle() }
    private fun drawn(a: Activity) { val end = System.currentTimeMillis() + 20_000; while (System.currentTimeMillis() < end && a.window.decorView.all().any { it is ImageView && it.isShown && it.id == View.NO_ID && it.drawable == null }) { Thread.sleep(20); settle() } }
    /** A screen that may start anew at any time, as it does for other colours. */
    private class Here<T : Activity>(val of: ActivityScenario<T>) {
        val now: T get() { lateinit var a: T; of.onActivity { a = it }; return a }
        val gone get() = of.state == androidx.lifecycle.Lifecycle.State.DESTROYED || now.isFinishing
        /** Until nothing changes any more. */
        fun rest(): T { while (true) { val a = now; settle(); if (gone || a === now) return a } }
    }
    private fun list(f: Here<PickActivity>.() -> Unit) = ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls = false)).use { x -> Here(x).run { rest(); f() } }
    private fun settings(f: Here<SettingsScreen>.() -> Unit) = ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "themes")).use { x -> Here(x).run { rest(); f() } }
    private fun one(i: Intent, f: Here<ImportActivity>.() -> Unit) = ActivityScenario.launch<ImportActivity>(i.setClass(app, ImportActivity::class.java)).use { x -> Here(x).run { for (n in 0 until 100) { rest(); if (now.findViewById<View>(R.id.theme_picture) != null) break; Thread.sleep(20) }; f() } }
    private fun <T : Activity> Here<T>.tap(words: String) { now.tap(words); if (!gone) rest() }
    private fun Here<ImportActivity>.menu(words: Int) { now.menu(words); if (!gone) rest() }
    private fun Here<ImportActivity>.variant(i: Int) { now.named(R.id.theme_variant)[i].performClick(); rest() }
    private fun ready(id: String) = Intent().putExtra(ImportActivity.EXTRA_READY, "${themes.ready().indexOfFirst { it.id == id }}")
    private fun kept(name: String) = Intent().putExtra(ImportActivity.EXTRA_THEME, themes.all().entries.single { it.value.name == name }.key)
    private fun file(t: ThemeSet) = Intent().setData(Uri.fromFile(File(app.cacheDir, "x.miratheme").apply { writeBytes(ThemeFile.write(t)) }))
    private fun ImportActivity.menu(): List<String> { val m = RoboMenu(this); onCreateOptionsMenu(m); return (0 until m.size()).map { "${m.getItem(it).title}" } }
    private fun Activity.menu(words: Int) { val m = RoboMenu(this); onCreateOptionsMenu(m); (0 until m.size()).map(m::getItem).first { "${it.title}" == s(words) }.let { (it as RoboMenuItem).click() }; settle() }
    private fun answer(vararg fields: Pair<Int, String>) { val d = ShadowDialog.getLatestDialog() as AlertDialog; for ((id, t) in fields) d.findViewById<EditText>(id)!!.setText(t); d.window!!.decorView.picture("theme-ask-${fields.size}"); d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); settle() }
    private fun shot(a: Activity) = (a.findViewById<ImageView>(R.id.theme_picture).drawable as android.graphics.drawable.BitmapDrawable).bitmap.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList() }

    @Test fun thePicturesAreLetGoOfWithTheSettings() {
        list {
            drawn(now); val some = Shelf.kept; assertTrue("$some", some > 3)
            // From one page to the next there is always one of them open.
            one(ready("mira.neon")) { of.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); assertTrue(Shelf.kept >= some) }
            assertTrue("back on the list, they are still there", Shelf.kept >= some)
            of.recreate(); assertTrue("the same page anew", Shelf.kept >= some)
        }
        fun wait(ms: Long) = org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        wait(Shelf.STAY / 2); assertTrue("back after a look at the home screen", Shelf.kept > 3)
        list { wait(Shelf.STAY); assertTrue("not while someone looks at them", Shelf.kept > 3) }
        wait(Shelf.STAY + 1); assertEquals("nobody looks at them any more", 0, Shelf.kept)
        list { drawn(now); assertTrue("and they are drawn again", Shelf.kept > 3) }
    }

    @Test fun variantsAreSwitchedOnThePage() {
        val neon = themes.ready().first { it.id == "mira.neon" }; p[P.folderIconShape] = "HEXAGON"; themes.use(Choice(neon, 0, mine = listOf(P.folderIconShape)))
        list {
            drawn(now); now.picture("themes-worn"); assertEquals("the one in use is in the middle", "Neon", now.findViewById<TextView>(R.id.pick_name).text.toString())
            fun use() = now.findViewById<TextView>(R.id.pick_use)
            assertEquals(s(R.string.theme_in_use), use().text.toString()); assertFalse(use().isEnabled)
            fun dots() = now.named(R.id.theme_variant)
            assertEquals(neon.looks.map { it.variantName }, dots().map { v -> "${v.contentDescription}" }); assertEquals(listOf(0), dots().indices.filter { dots()[it].isSelected })
            dots()[1].performClick(); rest(); assertEquals(listOf(1), dots().indices.filter { dots()[it].isSelected }); assertEquals("only looked at so far", neon.looks[0].settings[P.iconGlyph.key], p[P.iconGlyph]); assertTrue(use().isEnabled)
            use().performClick(); rest(); assertEquals(neon.looks[1].settings[P.iconGlyph.key], p[P.iconGlyph]); assertEquals("what was ticked still is", "HEXAGON", p[P.folderIconShape]); assertFalse(use().isEnabled)
            drawn(now); now.picture("themes-yellow"); assertTrue(themes.canUndo); now.menu(R.string.undo_theme); rest(); assertEquals(P.iconGlyph.default, p[P.iconGlyph])
        }
    }

    @Test fun aThemeShowsItsVariants() = one(ready("mira.neon")) {
        drawn(now); now.picture("theme-variants"); val first = shot(now); val cards = now.named(R.id.theme_variant); assertEquals(4, cards.size); assertTrue(cards[0].isSelected); assertTrue(s(R.string.theme_by, "Mira") in now.texts())
        assertEquals("Mira's own cannot be changed", listOf(R.string.theme_copy, R.string.share, R.string.theme_export).map { s(it) }, now.menu())
        now.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked = false; now.findViewById<CheckBox>(R.id.theme_save_first).isChecked = true; val bare = shot(now)
        variant(2); assertTrue(now.named(R.id.theme_variant)[2].isSelected); assertNotEquals("another picture", bare, shot(now)); assertNotEquals(first, shot(now))
        assertFalse("what is ticked stays", now.findViewById<CheckBox>(R.id.theme_wallpaper).isChecked); assertTrue(now.findViewById<CheckBox>(R.id.theme_save_first).isChecked)
        tap(s(R.string.theme_apply)); assertEquals(2, themes.ready().firstNotNullOf { themes.wears(it) }); assertEquals("only the look from before was kept", 1, themes.all().size)
    }

    @Test fun aThemeCanBeChanged() {
        one(ready("mira.neon")) { menu(R.string.theme_copy); assertEquals(1, themes.all().size) }; val copy = themes.all().values.single(); assertEquals(s(R.string.theme_copy_name, "Neon"), copy.name); assertNotEquals("mira.neon", copy.id); assertEquals(4, copy.looks.size)
        one(kept(copy.name)) {
            menu(R.string.theme_details); answer(R.id.theme_name to "Glow", R.id.theme_author to "Somebody", R.id.theme_version to "2.5"); assertTrue("${now.texts()}", listOf("Glow", s(R.string.theme_by, "Somebody") + " · " + s(R.string.theme_version, "2.5")).all { it in now.texts() })
            variant(1); menu(R.string.variant_rename); answer(R.id.theme_name to "Lemon"); assertTrue("Lemon" in now.texts()); assertTrue("and it is still looked at", now.named(R.id.theme_variant)[1].isSelected)
            menu(R.string.variant_delete); assertEquals(listOf("Cyan", "Pink", "Green"), themes.all().values.single().looks.map { it.variantName }); assertEquals(3, now.named(R.id.theme_variant).size)
            menu(R.string.variant_delete); menu(R.string.variant_delete); assertTrue("one is left, and has no variants", now.named(R.id.theme_variant).isEmpty()); assertFalse(s(R.string.variant_delete) in now.menu()); assertEquals(1, themes.all().values.single().looks.size)
            menu(R.string.theme_remove_wallpaper); assertFalse(themes.all().values.single().first.hasWallpaper); assertTrue(s(R.string.theme_add_wallpaper) in now.menu()); now.picture("theme-own")
            TestPhone.forgetFolders(); menu(R.string.share); val i = shadowOf(now).nextStartedActivity; assertEquals(Intent.ACTION_CHOOSER, i.action); assertEquals(listOf("Glow.miratheme"), File(app.cacheDir, "shared").list()!!.toList())
            menu(R.string.theme_delete); assertTrue(themes.all().isEmpty()); assertTrue(gone)
        }
    }

    private fun sunny(version: String, radius: Int) = ThemeFile.read(app, """{"id":"someone.sunny","name":"Sunny","author":"Someone","version":"$version","about":"For bright days","look":{"dock":{"radius":$radius}},"variants":[{"id":"n","name":"Night","look":{"dark":{"mode":"always"}}}]}""".toByteArray())

    @Test fun aNewVersionTakesThePlaceOfTheOld() {
        one(file(sunny("1.2", 5))) { assertTrue("For bright days" in now.texts()); now.picture("theme-new"); assertEquals("nothing to change before it is kept", emptyList<String>(), now.menu()); variant(1); tap(s(R.string.theme_apply)) }
        val kept = themes.all().values.single(); assertEquals("1.2", kept.version); assertEquals(1, themes.wears(kept)); assertEquals(5, p[P.dockRadius])
        one(file(sunny("1.10", 9))) { assertTrue("${now.texts()}", s(R.string.theme_have, "1.2", "1.10") in now.texts()); now.picture("theme-update"); tap(s(R.string.theme_update)); assertTrue(gone) }
        themes.all().values.single().let { t -> assertEquals("1.10", t.version); assertEquals("the one in use changes with it", 9, p[P.dockRadius]); assertEquals(1, themes.wears(t)); assertEquals("ALWAYS", p[P.nightMode]) }
        one(file(sunny("1.0", 2))) { assertTrue("an older one is offered, too", s(R.string.theme_replace) in now.texts()) }
        one(file(sunny("1.10", 9))) { assertTrue("the very same is the one that is kept", now.texts().none { it == s(R.string.theme_replace) || it == s(R.string.theme_update) }); assertTrue(s(R.string.theme_details) in now.menu()) }
        // Tried on without a decision about the one that is there: that stays as it is.
        one(file(sunny("3", 7))) { tap(s(R.string.theme_apply)) }; assertEquals(7, p[P.dockRadius]); assertEquals("1.10", themes.all().values.single().version)
        one(file(ThemeFile.read(app, """{"name":"Other","look":{"dock":{"radius":1}}}""".toByteArray()))) { tap(s(R.string.theme_keep)); assertTrue(gone) }; assertEquals(2, themes.all().size); assertEquals("only kept", 7, p[P.dockRadius])
    }

    private fun save(f: (AlertDialog) -> Unit) = list { now.menu(R.string.save_this_look); val d = ShadowDialog.getLatestDialog() as AlertDialog; d.findViewById<CheckBox>(R.id.theme_wallpaper)?.isChecked = false; f(d); d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); settle() }

    @Test fun aLookIsSavedAsAVariant() {
        p[P.dockRadius] = 3; save { d -> d.findViewById<EditText>(R.id.theme_name)!!.setText("Mine"); assertTrue("nothing to be a variant of", d.window!!.decorView.all().none { it is RadioButton }) }
        val warning = s(R.string.save_replaces); fun warned(d: AlertDialog) = d.window!!.decorView.all().any { it.isShown && (it as? TextView)?.text == warning }
        p[P.dockRadius] = 30; save { d -> d.findViewById<EditText>(R.id.theme_name)!!.setText("Round"); val (_, of) = d.window!!.decorView.all().filterIsInstance<RadioButton>(); assertEquals(s(R.string.save_as_variant, "Mine"), "${of.text}"); of.performClick(); d.window!!.decorView.picture("theme-save"); assertFalse(warned(d)) }
        themes.all().values.single().let { t -> assertEquals(listOf(3, 30), t.looks.map { it.settings[P.dockRadius.key] }); assertEquals(listOf("", "Round"), t.looks.map { it.variantName }) }
        one(kept("Mine")) { assertTrue("${now.texts()}", listOf(s(R.string.variant_first), "Round").all { it in now.texts() }) }
        // One with the same name takes its place, with all that was in there, so that is said before.
        p[P.dockRadius] = 9; save { d -> d.findViewById<EditText>(R.id.theme_name)!!.setText("Mine"); settle(); assertTrue(warned(d)); d.window!!.decorView.picture("theme-save-again") }; assertEquals(listOf(9), themes.all().values.single().looks.map { it.settings[P.dockRadius.key] })
    }

    @Test fun aPackThatIsMissingIsOffered() {
        p[P.iconPack] = ""; val t = ThemeFile.read(app, """{"name":"Packed","look":{"icons":{"pack":{"package":"pack.lines","name":"Lines"}}}}""".toByteArray())
        one(file(t)) {
            assertTrue("${now.texts()}", s(R.string.theme_pack_missing, "Lines") in now.texts()); now.picture("theme-pack"); tap(s(R.string.theme_pack_get)); assertEquals("market://details?id=pack.lines", shadowOf(now).nextStartedActivity.dataString)
            tap(s(R.string.theme_apply)); assertEquals("", p[P.iconPack])
        }
        // One that the user has chosen is theirs, unless they say otherwise.
        p[P.iconPack] = "pack.mine"; one(file(ThemeFile.read(app, """{"name":"Bare","look":{"icons":{"pack":"none"}}}""".toByteArray()))) { assertTrue(now.findViewById<CheckBox>(R.id.theme_own_pack).isChecked); tap(s(R.string.theme_apply)); assertEquals("pack.mine", p[P.iconPack]) }
        one(kept("Bare")) { assertFalse("one that they keep is put on as it is", now.findViewById<CheckBox>(R.id.theme_own_pack).isChecked); tap(s(R.string.theme_apply)); assertEquals("", p[P.iconPack]) }
    }

    // ---- In the colours of the theme ----

    private fun Activity.ground(): Int = window.decorView.run { val b = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888); draw(android.graphics.Canvas(b)); b.getPixel(2, height - 3) }
    private fun Activity.written() = window.decorView.all().filterIsInstance<TextView>().filter { it.isShown && it.id == View.NO_ID && it.background == null && !it.hasOnClickListeners() }.map { it.currentTextColor }.toSet()

    /** The page of a theme looks like the settings will once that is on. */
    @Test fun thePageWearsTheTheme() {
        val seen = HashSet<Int>()
        for (t in themes.ready()) {
            lateinit var here: Shades; var ground = 0
            one(ready(t.id)) {
                drawn(now); here = now.shades ?: return@one; ground = now.ground(); assertEquals(t.name, here.page.ground, ground); seen += ground; now.picture("theme-page-${t.id.substringAfter('.')}")
                assertTrue("${t.name}: ${now.written()}", now.written().all { it in listOf(here.page.text, here.page.dim, here.page.accent, here.bar.text, here.bar.dim) })
                // And so does the one that says that it is done, as it is one of the settings by then.
                tap(s(R.string.theme_apply)); assertEquals(t.name, here, now.shades); assertEquals(t.name, ground, now.ground())
            }
            settings { assertEquals("the settings themselves: ${t.name}", if (ground == 0) null else here, now.shades) }
            themes.undo()
        }
        assertTrue("$seen", seen.size >= 9); settings { assertNull("and none of it stays", now.shades) }
        // Symbols that are lost on this ground are no colour for a button: the tiles they are on have one.
        for ((id, c) in listOf("mira.blossom" to 0xFFD8648F, "mira.retro" to 0xFFD9552F, "mira.forest" to 0xFFDCEBDA)) one(ready(id)) { val a = now.shades!!.page.accent; val want = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toInt(), it) }; val got = FloatArray(3).also { android.graphics.Color.colorToHSV(a, it) }; assertEquals("$id ${a.toUInt().toString(16)}", want[0], got[0], 8f); assertTrue(id, got[1] > .05f) }
        // Whoever wants the settings to be in Mira's colours sees them like that here, too.
        p[P.settingsColors] = "MIRA"; one(ready("mira.neon")) { assertNull(now.shades) }
    }

    private val sun = """{"id":"t.sun","name":"Sun","look":{"drawer":{"color":"#FFF4D6","labelColor":"#33260A"},"dark":{"mode":"time"}},"inDark":{"look":{"drawer":{"color":"#10141F","labelColor":"#FFE9A8"}},"wallpaper":"mira:aurora"},
        "variants":[{"id":"r","name":"Red","look":{"drawer":{"color":"#FFD0D0"}}},{"id":"m","name":"Same","look":{"dark":{"mode":"off"}}}]}"""

    @Test fun lightAndDarkCanBothBeSeen() {
        p[P.dockRadius] = 5; p[P.folderIconShape] = "HEXAGON"
        one(file(ThemeFile.read(app, sun.toByteArray()))) {
            fun chips() = now.named(R.id.theme_day) + now.named(R.id.theme_night)
            fun on() = chips().map { it.isSelected }
            fun words(id: Int) = now.findViewById<TextView>(id).currentTextColor
            fun light() = now.findViewById<View>(R.id.theme_day).let { it.performClick(); rest() }
            fun dark() = now.findViewById<View>(R.id.theme_night).let { it.performClick(); rest() }
            assertEquals(listOf(s(R.string.light_mode), s(R.string.page_night)), chips().map { "${(it as TextView).text}" }); light(); assertEquals(listOf(true, false), on())
            assertEquals(0xFFFFF4D6.toInt(), now.ground()); val day = shot(now); now.picture("theme-light"); now.findViewById<CheckBox>(R.id.theme_save_first).isChecked = true; val was = now
            dark(); assertEquals(listOf(false, true), on()); assertEquals(0xFF10141F.toInt(), now.ground()); assertNotEquals(day, shot(now)); now.picture("theme-dark"); assertEquals("words on a colour go by that", Look.textOn(now.shades!!.page.accent), words(R.id.theme_night)); assertEquals(now.shades!!.page.text, words(R.id.theme_day)); assertTrue("ticks stay", now.findViewById<CheckBox>(R.id.theme_save_first).isChecked); assertNotSame("only by starting anew", was, now)
            light(); assertEquals(day, shot(now)); assertEquals(0xFFFFF4D6.toInt(), now.ground())
            // From one to another that is as light, it all happens in place.
            val here = now; variant(1); assertSame(here, now); assertEquals(0xFFFFD0D0.toInt(), now.ground()); assertEquals(listOf(true, false), on()); assertEquals(here.shades!!.bar.text, now.window.decorView.all().filterIsInstance<androidx.appcompat.widget.Toolbar>().flatMap { it.all() }.filterIsInstance<TextView>().first().currentTextColor)
            dark(); variant(0); assertEquals("still in the dark", listOf(false, true), on()); variant(2); assertEquals("always light, so there is nothing to choose", emptyList<View>(), chips()); assertEquals(0xFFFFF4D6.toInt(), now.ground())
            variant(0); dark(); tap(s(R.string.theme_try)); assertTrue("tried on in the dark", Look.isNight(p)); assertEquals(true, Themes.trying!!.dark); themes.endTrial(); settle(); assertTrue(themes.all().isEmpty())
        }
    }

    @Test @Config(qualifiers = "w360dp-h700dp-xhdpi") fun thePageStaysWhereItWas() = one(file(ThemeFile.read(app, sun.toByteArray()))) {
        fun scroll() = now.window.decorView.all().filterIsInstance<android.widget.ScrollView>().single()
        now.findViewById<View>(R.id.theme_day).performClick(); rest(); scroll().scrollTo(0, 150); assertEquals(150, scroll().scrollY); now.findViewById<View>(R.id.theme_night).performClick(); rest(); assertEquals(0xFF10141F.toInt(), now.shades!!.page.ground); assertEquals(150, scroll().scrollY)
        // The same if the phone is turned meanwhile, or Mira has been away.
        of.recreate(); rest(); assertEquals(0xFF10141F.toInt(), now.shades!!.page.ground); assertTrue(now.findViewById<View>(R.id.theme_night).isSelected)
    }

    @Test fun aLookIsSavedAsTheDarkMode() {
        p[P.nightMode] = "OFF"; p[P.drawerColor] = 0xFFFFF0E0.toInt(); save { d -> d.findViewById<EditText>(R.id.theme_name)!!.setText("Mine") }
        fun dark(warns: Boolean) = save { d -> d.window!!.decorView.all().filterIsInstance<RadioButton>().single { "${it.text}" == s(R.string.save_as_dark, "Mine") }.performClick(); settle(); val v = d.window!!.decorView; v.picture("theme-save-dark"); assertFalse("it needs no name", d.findViewById<EditText>(R.id.theme_name)!!.isShown); assertEquals(warns, v.all().any { it.isShown && (it as? TextView)?.text == s(R.string.save_replaces_dark) }) }
        p[P.drawerColor] = 0xFF201008.toInt(); dark(false); val t = themes.all().values.single(); assertEquals(0xFFFFF0E0.toInt(), t.first.settings[P.drawerColor.key]); assertEquals(0xFF201008.toInt(), t.first.dark!!.settings[P.drawerColor.key])
        // The drawer alone does not make a look dark.
        for (x in listOf(P.drawerColor, P.searchColor, P.folderBackground, P.popupColor)) p[x] = 0xFF081020.toInt()
        dark(true); assertEquals(0xFF081020.toInt(), themes.all().values.single().first.dark!!.settings[P.drawerColor.key])
        one(kept("Mine")) { now.findViewById<View>(R.id.theme_night).performClick(); rest(); assertEquals(0xFF081020.toInt(), now.shades!!.page.ground); assertTrue(now.menu().contains(s(R.string.theme_add_wallpaper))) }
    }

    @Test @Config(qualifiers = "ar-w320dp-h2600dp-xhdpi") fun itFitsTheOtherWayRound() {
        themes.use(Choice(themes.ready().first { it.id == "mira.neon" }, 1)); list { drawn(now); now.picture("themes-ar"); val at = IntArray(2); val all = now.named(R.id.theme_variant); assertEquals(4, all.size); val lefts = all.map { v -> v.getLocationInWindow(at); assertTrue(at[0] >= 0 && at[0] + v.width <= 640); at[0] }; assertEquals("the first is on the right", lefts.sortedDescending(), lefts) }
    }

    // ---- Wallpapers that move ----

    private fun live() {
        val pm = shadowOf(app.packageManager); pm.setSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_WALLPAPER, true)
        val i = android.content.pm.ActivityInfo().apply { packageName = "w.picker"; name = "w.picker.Preview"; exported = true; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "w.picker"; flags = android.content.pm.ApplicationInfo.FLAG_INSTALLED } }
        pm.addOrUpdateActivity(i); pm.addIntentFilterForActivity(android.content.ComponentName("w.picker", i.name), android.content.IntentFilter(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }
    /** What the user does on Android's own screen. */
    private fun turnOn() {
        shadowOf(app).grantPermissions("android.permission.SET_WALLPAPER_COMPONENT")
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any?>(android.app.WallpaperManager.getInstance(app), "setWallpaperComponent", org.robolectric.util.ReflectionHelpers.ClassParameter.from(android.content.ComponentName::class.java, android.content.ComponentName(app, MovingPaper::class.java)))
        assertTrue("the simulated phone shows it", Film.on(app))
    }
    private fun wait(what: String, until: () -> Boolean) { for (i in 0 until 400) { settle(); if (until()) return; Thread.sleep(20) }; fail(what) }
    private fun Here<ImportActivity>.box(id: Int) = now.findViewById<android.widget.CheckBox>(id)
    private fun asked() = generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER }
    private val hung get() = Paper.present(app)

    @Test fun aThemeOffersToHaveItsWallpaperMove() {
        one(ready("mira.glass")) { assertNull("this phone has no live wallpapers", box(R.id.theme_moves)) }
        live(); one(ready("mira.glass")) {
            assertTrue("on by itself", box(R.id.theme_moves).isChecked && box(R.id.theme_moves).isShown); now.picture("theme-moves")
            box(R.id.theme_wallpaper).performClick(); rest(); assertFalse("no wallpaper, nothing to move", box(R.id.theme_moves).isShown); assertFalse(s(R.string.theme_moves_about) in now.texts())
            box(R.id.theme_wallpaper).performClick(); rest(); assertTrue(box(R.id.theme_moves).isShown); box(R.id.theme_moves).performClick(); rest(); assertFalse(box(R.id.theme_moves).isChecked)
        }
        themes.keep(ThemeFile.current(app, "Photo").copy(wallpaper = Wallpapers.file(android.graphics.Bitmap.createBitmap(90, 180, android.graphics.Bitmap.Config.ARGB_8888), android.graphics.Bitmap.CompressFormat.PNG, 100)))
        one(kept("Photo")) { assertNull("this one has nothing that moves", box(R.id.theme_moves)); assertTrue(box(R.id.theme_wallpaper).isShown) }
    }

    @Test fun androidIsAskedOnce() {
        live(); val none = hung; asked()
        one(ready("mira.glass")) {
            tap(s(R.string.theme_apply)); assertTrue("Android's own screen", asked()); assertEquals(Wallpapers.GLASS, Film.now(app).painted); assertEquals("nothing else is hung meanwhile", none, hung)
            // The screen before that can come to the front for a moment, and the user can take their time.
            of.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); of.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); of.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); Thread.sleep(3500); settle(); assertEquals("not while they are away", none, hung)
            turnOn(); of.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); wait("noted") { !File(app.filesDir, "asked-wallpaper").exists() }; Thread.sleep(200); settle(); assertTrue(Film.on(app)); assertEquals(Wallpapers.GLASS, Film.shown(app))
        }
        one(ready("mira.aurora")) { tap(s(R.string.theme_apply)); wait("the next one is there at once") { Film.shown(app) == Wallpapers.AURORA }; assertFalse("without a question", asked()); assertTrue(Film.on(app)) }
        // It belongs to the look, so it is saved with that.
        val t = themes.current("Mine", null, Film.shown(app)); val file = themes.keep(t); assertEquals(Wallpapers.AURORA, themes.all().getValue(file).first.painted); assertTrue(themes.all().getValue(file).first.moves)
        one(ready("mira.lagoon")) { box(R.id.theme_moves).performClick(); rest(); tap(s(R.string.theme_apply)); wait("a picture") { !Film.on(app) && hung != null }; assertFalse(asked()) }
    }

    /** Trying a theme on shows its wallpaper as it is going to be. Nothing is hung for that. */
    @Test fun itMovesWhileItIsTriedOn() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        live(); p[P.onboarded] = true; val none = hung; asked(); val go = Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.TRIAL)
        fun trial(id: String, name: String, still: Boolean = false, test: (LauncherActivity, List<LiveView>) -> Unit) {
            one(ready(id)) { if (still) { box(R.id.theme_moves).performClick(); rest() }; now.findViewById<View>(R.id.theme_try).performClick(); rest() }
            ActivityScenario.launch<LauncherActivity>(go).use { s -> s.onActivity { a ->
                settle(); val v = a.window.decorView.all().filterIsInstance<LiveView>().toList(); test(a, v)
                if (v.isNotEmpty()) { v[0].visibility = View.INVISIBLE; assertFalse("it is not seen now, so the real one is", MovingPaper.covered); v[0].visibility = View.VISIBLE; assertTrue(MovingPaper.covered) }
                a.findViewById<View>(R.id.way_back).performClick(); settle(); assertTrue(name, a.window.decorView.all().none { it is LiveView }); assertFalse("the real one goes on", MovingPaper.covered)
            } }
        }
        trial("mira.lagoon", "moves") { a, v -> assertEquals(Wallpapers.LAGOON, v.single().what.painted); assertTrue("one is enough", MovingPaper.covered); assertEquals("behind everything", 0, a.findViewById<android.view.ViewGroup>(android.R.id.content).let { v.single().parent as View }.let { (it.parent as android.view.ViewGroup).indexOfChild(it) }); assertEquals(a.window.decorView.width, v.single().width) }
        trial("mira.lagoon", "as ticked", still = true) { _, v -> assertTrue("the user wants a picture", v.isEmpty()) }
        assertEquals("nothing is hung", none, hung); assertFalse("nothing is asked", asked())
    }

    @Test fun whoeverSaysNoThereGetsAPicture() {
        live(); val none = hung; asked()
        one(ready("mira.neon")) {
            tap(s(R.string.theme_apply)); assertTrue(asked()); of.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); of.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            wait("the picture is hung") { hung != none && hung != null }; assertFalse(Film.on(app)); assertFalse(File(app.filesDir, "asked-wallpaper").exists())
        }
    }
}
