package app.miralauncher

import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.widget.CheckedTextView
import android.widget.ListView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.MiraBackup
import app.miralauncher.model.P
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.CellStyle
import app.miralauncher.ui.Fonts
import app.miralauncher.ui.PhoneFont
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayOutputStream

/** Fonts that the user adds for the names of apps and folders. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class FontTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private val blocks get() = javaClass.getResourceAsStream("/blocks.ttf")!!.readBytes()
    private fun wide(t: Typeface) = Paint().apply { typeface = t; textSize = 100f }.measureText("iiii")
    private val cells = listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell)

    @After fun tidy() { PhoneFont.source = { emptyList() }; Fonts.all(app).forEach { Fonts.remove(app, it) } }

    @Test fun itIsKeptOnceAndWrittenIn() {
        assertEquals("Blocks", Fonts.put(app, "Blocks", blocks)); assertEquals("the same file again", "Blocks", Fonts.put(app, "Blocks", blocks))
        assertEquals("another one of that name", "Blocks 2", Fonts.put(app, "Blocks", blocks + 0)); assertEquals(listOf("Blocks", "Blocks 2"), Fonts.all(app))
        p[P.desktopCell.labelFont] = Fonts.OWN + "Blocks"; val font = CellStyle(app, p, P.desktopCell).font
        assertEquals("its own letters", 600f, wide(font), 1f); assertSame("read only once", font, CellStyle(app, p, P.desktopCell).font)
        Fonts.remove(app, "Blocks"); assertEquals(P.desktopCell.labelFont.default, p[P.desktopCell.labelFont]); assertEquals(Typeface.DEFAULT, Fonts.of(app, Fonts.OWN + "Blocks"))
    }

    @Test fun whatIsNoFontChangesNothing() {
        for (x in listOf(ByteArray(0), "hello there".toByteArray(), byteArrayOf(0, 1, 0, 0), blocks.copyOf(40))) assertNull("${x.size}", Fonts.put(app, "Bad", x))
        assertTrue(Fonts.all(app).isEmpty())
        // A name cannot lead out of the folder.
        assertEquals("files settings", Fonts.put(app, "../files/settings".substringAfter("../"), blocks)); assertFalse(Fonts.put(app, "../../x", blocks)!!.contains('/'))
    }

    @Test fun aBackupBringsItAlongAndASharedThemeOnlyItsName() {
        Fonts.put(app, "Blocks", blocks); p[P.drawerCell.labelFont] = Fonts.OWN + "Blocks"
        val file = ByteArrayOutputStream().also { MiraBackup.write(app.store.snapshot(p), it, fonts = Fonts.files(app)) }.toByteArray()
        val layout = ByteArrayOutputStream().also { MiraBackup.write(app.store.snapshot(p), it, MiraBackup.Part.LAYOUT, fonts = Fonts.files(app)) }.toByteArray()
        assertTrue(MiraBackup.readAny(app, layout.inputStream()).fonts.isEmpty())
        val back = MiraBackup.readAny(app, file.inputStream()); assertArrayEquals(blocks, back.fonts.getValue("Blocks")); assertEquals(Fonts.OWN + "Blocks", back.snapshot.prefs[P.drawerCell.labelFont.key])
        assertEquals("a theme from a phone that has it", Typeface.DEFAULT, Fonts.of(app, Fonts.OWN + "Someone's"))
    }

    private fun page(name: String, f: (SettingsScreen) -> Unit) =
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, name)).use { s -> s.onActivity { settle(); f(it) } }
    private fun list() = (ShadowDialog.getLatestDialog() as AlertDialog).listView
    private fun names(l: ListView) = (0 until l.adapter.count).map { l.adapter.getItem(it).toString() }

    /** By way of the phone's own file picker. */
    private fun pick(a: SettingsScreen, title: String, body: ByteArray) {
        val l = list(); val at = names(l).indexOf(a.getString(R.string.font_add)); assertEquals("it is the last", l.adapter.count - 1, at)
        l.performItemClick(l.getChildAt(at), at, at.toLong()); settle()
        val asked = shadowOf(a).nextStartedActivityForResult; assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.intent.action)
        val uri = Uri.parse("content://files/$title"); shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { body.inputStream() }
        a.activityResultRegistry.dispatchResult(asked.requestCode, android.app.Activity.RESULT_OK, Intent().setData(uri))
        val end = System.currentTimeMillis() + 5_000; while (System.currentTimeMillis() < end && Thread.getAllStackTraces().keys.any { it.name == "font" }) Thread.sleep(10); settle()
    }

    /** Android here knows of no fonts, so one is put in its place. What a real one has is looked at on a phone, see FontPhoneTest. */
    @Config(qualifiers = "w360dp-h2400dp-xhdpi") @Test fun thoseOfThePhoneAreInTheList() {
        val f = java.io.File(app.cacheDir, "Blocks-Regular.ttf").apply { writeBytes(blocks) }; val none = java.io.File(app.cacheDir, "Broken.ttf").apply { writeBytes(blocks.copyOf(60)) }
        PhoneFont.source = { listOf(PhoneFont(none), PhoneFont(f), PhoneFont(java.io.File("/nowhere.ttf"))) }; assertEquals(mapOf("Blocks-Regular.ttf" to "Blocks"), PhoneFont.all())
        page("home_names") { a ->
            a.press(R.string.label_font); val l = list(); val at = names(l).indexOf("Blocks"); l.performItemClick(l.getChildAt(at), at, at.toLong()); settle()
            assertEquals("phone:Blocks-Regular.ttf", p[P.desktopCell.labelFont]); assertEquals(600f, wide(CellStyle(app, p, P.desktopCell).font), 1f)
        }
        // On another phone.
        PhoneFont.source = { emptyList() }
        page("home_names") { a -> a.press(R.string.label_font); assertTrue("${names(list())}", a.getString(R.string.font_missing, "Blocks-Regular") in names(list())); ShadowDialog.getLatestDialog().dismiss(); settle() }
        assertEquals(Typeface.DEFAULT, Fonts.of(app, "phone:Elsewhere.ttf")); p[P.desktopCell.labelFont] = P.desktopCell.labelFont.default
    }

    /** Some phones take seconds to say which fonts they have. Pages open all the same, and the fonts are there once that is known. */
    @Config(qualifiers = "w360dp-h2400dp-xhdpi") @Test fun nobodyWaitsForThoseOfThePhone() {
        val f = java.io.File(app.cacheDir, "Blocks-Regular.ttf").apply { writeBytes(blocks) }; val go = java.util.concurrent.CountDownLatch(1); var main = false
        PhoneFont.source = { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) main = true else go.await(20, java.util.concurrent.TimeUnit.SECONDS); listOf(PhoneFont(f)) }
        page("home_names") { a ->
            a.press(R.string.label_font); assertTrue("Android's are there at once", names(list()).size > 8); assertFalse("Blocks" in names(list())); ShadowDialog.getLatestDialog().dismiss(); settle()
            go.countDown(); val end = System.currentTimeMillis() + 5_000; while (PhoneFont.known == null && System.currentTimeMillis() < end) Thread.sleep(10); Thread.sleep(50); settle()
            a.press(R.string.label_font); assertTrue("${names(list())}", "Blocks" in names(list())); ShadowDialog.getLatestDialog().dismiss(); settle()
        }
        assertFalse("the main thread never asks for all", main)
    }

    @Config(qualifiers = "w360dp-h2400dp-xhdpi") @Test fun theUserPicksAFile() {
        for ((page, of) in listOf("home_names" to listOf(P.desktopCell), "themes_studio" to cells)) page(page) { a ->
            ShadowDialog.reset(); a.press(R.string.label_font); a.picture("font-page-$page"); pick(a, "Not one.ttf", "nothing".toByteArray())
            assertEquals(a.getString(R.string.font_bad), org.robolectric.shadows.ShadowToast.getTextOfLatestToast()); of.forEach { assertEquals(it.labelFont.default, p[it.labelFont]) }
            a.press(R.string.label_font); pick(a, "Blocks.ttf", blocks); of.forEach { assertEquals("own:Blocks", p[it.labelFont]) }; assertEquals(of.size, cells.count { p[it.labelFont] == "own:Blocks" })
            a.press(R.string.label_font); val l = list(); assertTrue("${names(l)}", "Blocks" in names(l)); ShadowDialog.getLatestDialog().window!!.decorView.picture("own-font-$page")
            val row = l.all().filterIsInstance<CheckedTextView>().first { it.text.toString() == "Blocks" }; assertEquals("written in itself", 1, (row.text as android.text.Spanned).getSpans(0, 6, Fonts.Span::class.java).size)
            ShadowDialog.getLatestDialog().dismiss(); settle(); tidy()
        }
    }

    @Test fun oneThatIsNotHereIsNamed() {
        p[P.desktopCell.labelFont] = "own:Elsewhere"
        page("home_names") { a ->
            a.press(R.string.label_font); assertTrue(a.getString(R.string.font_missing, "Elsewhere") in names(list())); assertEquals("and it stays chosen", "own:Elsewhere", p[P.desktopCell.labelFont])
            ShadowDialog.getLatestDialog().dismiss(); settle()
        }
        p[P.desktopCell.labelFont] = P.desktopCell.labelFont.default
    }
}
