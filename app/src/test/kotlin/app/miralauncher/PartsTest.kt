package app.miralauncher

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.TextView
import androidx.preference.Preference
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
import app.miralauncher.TestPhone.widget
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.Theme
import app.miralauncher.backup.Themes
import app.miralauncher.model.Card
import app.miralauncher.model.Effects
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.ui.PageEffects
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Backups of only a part, sharing them, the test notification, and what a card can wait for. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class PartsTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs

    private fun file(part: MiraBackup.Part) = java.io.ByteArrayOutputStream().also { MiraBackup.write(app.store.snapshot(p), it, part) }.toByteArray()
    private fun restore(f: ByteArray) = MiraBackup.readAny(app, f.inputStream()).also { app.store.apply(it.snapshot, p, it.hasLayout, it.hasDrawer, it.hasSettings) }

    @Test fun aPartLeavesTheRestAlone() {
        app.store.items.toList().forEach(app.store::delete); app.store.save(Item(title = "old", customTitle = true)); p[P.desktopCols] = 6; p[P.dockRadius] = 7; p[P.cards] = Card.write(listOf(Card("c", widget = "a/.B", widgetId = 9)))
        val layout = file(MiraBackup.Part.LAYOUT); val settings = file(MiraBackup.Part.SETTINGS); val all = file(MiraBackup.Part.ALL)
        fun change() { app.store.items.toList().forEach(app.store::delete); app.store.save(Item(title = "new", customTitle = true)); p[P.desktopCols] = 4; p[P.dockRadius] = 1; p[P.cards] = "" }
        fun now() = Triple(app.store.items.single().title, p[P.desktopCols], p[P.dockRadius])
        change(); restore(layout).let { assertFalse(it.hasSettings) }; assertEquals(Triple("old", 6, 1), now())
        change(); restore(settings).let { assertFalse(it.hasLayout); assertFalse(it.hasDrawer) }; assertEquals("the grid stays with the layout", Triple("new", 4, 7), now())
        change(); restore(all); assertEquals(Triple("old", 6, 7), now())
        assertEquals("numbers of widgets are for one phone only", Card("c", widget = "a/.B"), Card.read(p[P.cards]).single())
        // An older Mira would take the file for a whole one, so it has to refuse it.
        fun version(f: ByteArray) = java.util.zip.ZipInputStream(f.inputStream()).run { nextEntry; org.json.JSONObject(String(readBytes())).getInt("version") }
        assertEquals(listOf(2, 2, 1), listOf(layout, settings, all).map(::version))
    }

    private fun page(name: String, f: (SettingsActivity, (String) -> Unit) -> Unit) { ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, name)).use { s -> s.onActivity { a ->
        settle(); fun every(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) every(it) else listOf(it) }
        f(a) { t -> every((a.supportFragmentManager.fragments.last() as androidx.preference.PreferenceFragmentCompat).preferenceScreen).first { it.title == t }.performClick(); settle() }
    } } }

    @Test fun aBackupIsSharedInOneStep() = page("backup") { a, tap ->
        TestPhone.forgetFolders(); tap(app.getString(R.string.back_up)); val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog; d.window!!.decorView.picture("back-up")
        d.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).performClick(); settle()
        @Suppress("DEPRECATION") val send = shadowOf(a).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!; assertEquals(Intent.ACTION_SEND, send.action); assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION") val u = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!; assertTrue("$u", u.toString().endsWith(".mirabackup"))
        assertTrue(app.contentResolver.openInputStream(u)!!.use { MiraBackup.readAny(app, it) }.hasLayout)
    }

    @Test fun themesAreInABackup() {
        val themes = Themes(app); fun names() = themes.all().values.map { it.name to it.settings[P.dockRadius.key] }
        fun theme(name: String, r: Int) = Theme(name, "", mapOf(P.dockRadius.key to r, P.iconPack.key to "not.installed.yet"), byteArrayOf(5, 6)).also { java.io.File(app.filesDir, "themes").mkdirs() }
        themes.keep(theme("One", 3)); themes.keep(theme("Two", 4))
        val out = java.io.ByteArrayOutputStream(); MiraBackup.write(app.store.snapshot(p), out, themes = themes.files()); val r = MiraBackup.readAny(app, out.toByteArray().inputStream())
        themes.all().keys.forEach(themes::drop); themes.keep(theme("Two", 9)); themes.add(r.themes); themes.add(r.themes)
        assertEquals("what is here already stays", listOf("One" to 3, "Two" to 9), names())
        assertTrue("an icon pack can be installed later", themes.files().values.any { f -> "not.installed.yet" in java.util.zip.ZipInputStream(f.inputStream()).run { nextEntry; String(readBytes()) } })
        val layout = java.io.ByteArrayOutputStream(); MiraBackup.write(app.store.snapshot(p), layout, MiraBackup.Part.LAYOUT, themes.files()); assertEquals(0, MiraBackup.readAny(app, layout.toByteArray().inputStream()).themes.size)
    }

    @Test fun theTestNotificationAsksFirst() { p[P.badgeStyle] = "DOT"; page("badges") { _, tap ->
        val m = shadowOf(app.getSystemService(NotificationManager::class.java)); val sdk = android.os.Build.VERSION.SDK_INT
        if (sdk >= 33) { shadowOf(app).denyPermissions("android.permission.POST_NOTIFICATIONS"); tap(app.getString(R.string.test_notification)); assertEquals("not without a yes", 0, m.size()); shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS") }
        tap(app.getString(R.string.test_notification)); assertEquals(1, m.size())
    } }

    @Test fun cardsWait() {
        assertTrue(Card(shown = Card.WIFI).due(Card.Now(0, wifi = true))); assertFalse(Card(shown = Card.WIFI).due(Card.Now(0)))
        val car = Card(shown = Card.DEVICE, having = "My car"); assertTrue(car.due(Card.Now(0, devices = setOf("My car", "Buds")))); assertFalse(car.due(Card.Now(0, devices = setOf("Buds"))))
        val rain = Card(shown = Card.SKY, having = "RAIN"); assertTrue(rain.due(Card.Now(0, sky = "RAIN"))); assertFalse("unknown weather", rain.due(Card.Now(0)))
    }

    @Test fun aCardHoldsAWidget() {
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("a.b", "a.b.Clock") }; shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(7, info)
        install("t.a" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.cards] = Card.write(listOf(Card("Clock", widget = info.provider.flattenToString(), widgetId = 7, rows = 3), Card("Gone", widget = "x.y/x.y.Z")))
        launcher { a ->
            a.openDrawer(); settle(); assertTrue("Clock" in a.texts() && "Gone" in a.texts()); a.picture("card-widget")
            val v = a.window.decorView.all().filterIsInstance<android.appwidget.AppWidgetHostView>().single { it.isShown }; assertEquals((72 * 3 * v.resources.displayMetrics.density).toInt(), v.height)
        }
    }

    /** Cards take their widget from the list that the home screen has: apps with their icons, which open to pictures of what they have. */
    @Test fun aCardChoosesFromTheSameList() {
        val named = listOf("a.b" to "Alpha", "c.d" to "Delta"); install(*named.toTypedArray())
        for ((pkg, name) in named) shadowOf(app.packageManager).getInternalMutablePackageInfo(pkg).applicationInfo!!.nonLocalizedLabel = name
        widget("a.b", "Clock", 40); widget("a.b", "Month", 200); widget("a.b", "Secret", 40, true); widget("c.d", "Delta one", 100)
        fun names(a: android.app.Activity) = a.shown().filterIsInstance<TextView>().map { it.text.toString() }
        lateinit var home: List<String>
        launcher { a -> a.openWidgets(); settle(); a.press("Alpha"); home = names(a).filter { it in listOf("Alpha", "Delta", "Clock", "Month", "Secret") || "×" in it }; a.picture("widgets-home") }
        assertEquals("the home screen offers them", listOf("Alpha", "Clock", "Month", "Delta"), home.filter { "×" !in it })

        p[P.cards] = Card.write(listOf(Card("Mine", widget = "", rows = 2))); val page = Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "cards")
        ActivityScenario.launch<SettingsActivity>(page).use { s -> s.onActivity { a -> settle(); a.press("Mine")
            fun choose(look: (PickerActivity) -> Unit) {
                settle(); a.press(app.getString(R.string.card_widget)); val q = shadowOf(a).nextStartedActivityForResult.intent; assertEquals(PickerActivity.WIDGET, q.getStringExtra(PickerActivity.EXTRA_MODE))
                org.robolectric.Robolectric.buildActivity(PickerActivity::class.java, q).setup().use { c -> settle(); look(c.get()); assertTrue(c.get().isFinishing); val r = shadowOf(c.get()); shadowOf(a).receiveResult(q, r.resultCode, r.resultIntent) }; settle()
            }
            fun card() = Card.read(p[P.cards]).single()
            val none = app.getString(R.string.none)
            choose { c ->
                assertFalse("nothing to take away yet", none in names(c)); assertFalse("closed at first", "Clock" in names(c)); c.press("Alpha"); c.picture("widgets-card")
                assertEquals("the same as on the home screen", home, names(c).filter { it in home || "×" in it }); assertFalse("Secret" in names(c)); assertFalse("only widgets", app.getString(R.string.search_bar) in names(c))
                c.findViewById<android.widget.EditText>(R.id.choice_search).setText("mon"); settle(); assertTrue("Month" in names(c)); assertFalse("Clock" in names(c)); assertFalse("Delta" in names(c))
                c.onBackPressedDispatcher.onBackPressed(); settle(); assertFalse("back ends the search first", c.isFinishing); assertTrue("Delta" in names(c)); c.press("Alpha"); c.press("Month")
            }
            assertEquals("a.b/a.b.Month", card().widget); assertEquals("as high as it needs", 3, card().rows)
            choose { c ->
                assertEquals("what is there now comes first, and can go", listOf(none, "Alpha"), names(c).filter { it == none || it == "Alpha" || it == "Delta" }.take(2)); c.picture("widgets-card-now")
                val used = c.shown().filter { it.isSelected && it.contentDescription != null }.map { it.contentDescription.toString().substringBefore(",") }; assertEquals(listOf("Alpha", "Month"), used); c.press("Month")
            }
            assertEquals("the same again changes nothing", 3, card().rows)
            choose { it.press(none) }; assertEquals("", card().widget); choose { it.finish() }; assertEquals("backed out", "", card().widget)
        } }
    }

    /** Whatever an effect does to a page on its way, it is as it was once the page has arrived. */
    @Test fun effectsLeaveNothingBehind() {
        for (e in Effects.names) {
            val v = View(app).apply { layout(0, 0, 400, 800) }; var moved = false
            for (d in listOf(-1f, -.7f, -.2f, .3f, .8f, 1f)) { PageEffects.apply(e, v, d, 400f); moved = moved || v.translationX != d * 400 || v.matrix.isIdentity.not() }
            assertTrue(e, moved || e == "SIMPLE"); PageEffects.apply(e, v, 0f, 400f); assertTrue(e, v.matrix.isIdentity && v.alpha == 1f && v.translationZ == 0f)
        }
    }
}
