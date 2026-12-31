package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.Themes
import app.miralauncher.model.*
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.Shades
import app.miralauncher.settings.Tabbing
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.Tabs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The tabs of the drawer, and how they are chosen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class TabsTest {
    private val app = TestPhone.app
    private val p = app.prefs

    private fun View.seen(on: Int = Color.TRANSPARENT): Bitmap = createBitmap(width, height).also { b -> Canvas(b).let { it.drawColor(on); draw(it) } }
    private fun Bitmap.px() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    private fun differ(a: Bitmap, b: Bitmap) = a.px().zip(b.px()).count { (x, y) -> (0..24 step 8).any { kotlin.math.abs((x ushr it and 255) - (y ushr it and 255)) > 24 } } * 100.0 / (a.width * a.height)

    @Test @Config(sdk = [36]) fun everyStyleShowsWhichTabIsOpen() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); p[P.onboarded] = true; p[P.drawerTabs] = true; p[P.drawerWidgets] = true
        app.store.save(Group(0, "Games", GroupType.TAB, 2, apps = listOf("t.a/t.a.Main#0")))
        for (theme in listOf(null, "Glass", "Lagoon", "Neon")) {
            theme?.let { n -> Themes(app).apply(Themes(app).ready().first { t -> t.name == n }.first); p[P.drawerTabs] = true; p[P.drawerWidgets] = true }
            val open = Tabs.STYLES.associateWith { style ->
                p[P.drawerTabStyle] = style; var b: Bitmap? = null
                ActivityScenario.launch(LauncherActivity::class.java).use { it.onActivity { a -> a.openDrawer(); settle(); a.picture("tabs-$style-$theme")
                    val tabs = a.window.decorView.all().filterIsInstance<Tabs.Tab>().toList(); assertEquals("$style", 1, tabs.count { t -> t.isSelected }); val t = tabs.first { t -> t.isSelected }; assertEquals(0, tabs.indexOf(t)); assertTrue("one is dimmed", tabs.drop(1).all { x -> x.alpha < 1 })
                    assertEquals("only one in capitals", style == "CLASSIC", t.isAllCaps); b = t.seen()
                    assertTrue("$style: its name has room around it", t.compoundPaddingLeft >= 30 && t.compoundPaddingRight >= 30)
                    // The next one is marked in its place once it is tapped.
                    tabs[1].performClick(); settle(); assertTrue(style, tabs[1].isSelected); assertFalse(tabs[0].isSelected)
                } }; b!!
            }
            for (x in Tabs.STYLES - "CLASSIC") for (y in Tabs.STYLES - "CLASSIC") if (x < y) assertTrue("$theme: $x and $y", differ(open.getValue(x), open.getValue(y)) > .3)
        }
    }

    @Test fun wordsOnABubbleCanBeRead() {
        for (n in listOf("Lagoon", "Neon", "Blossom", "Chalk", "Retro")) { Themes(app).apply(Themes(app).ready().first { t -> t.name == n }.first)
            val look = Look(app, p); val bg = look.seen(look.drawer); val t = Tabs.Tab(app, "Aa", "BUBBLE", bg, Shades.accent(app, bg), look)
            if (!p[P.glass]) { t.isNow(true); assertTrue(n, androidx.core.graphics.ColorUtils.calculateContrast(t.currentTextColor, t.accent or 0xFF000000.toInt()) >= 3); t.isNow(false); assertEquals(Look.textOn(bg), t.currentTextColor) } }
        // Mira's own orange, a pale and a dark one.
        p.sp.edit().clear().commit(); for (accent in listOf(Shades.ORANGE, 0xFFFFD0B0.toInt(), 0xFF9C4A00.toInt())) Tabs.Tab(app, "Aa", "BUBBLE", Color.WHITE, accent, Look(app, p)).let { t -> t.isNow(true); assertTrue(Integer.toHexString(accent), androidx.core.graphics.ColorUtils.calculateContrast(t.currentTextColor, accent) >= 3) }
    }

    @Test fun theQuestionShowsEachStyle() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); p[P.drawerTabs] = true
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "drawer_tabs")).use { it.onActivity { a -> settle(); a.press(R.string.tab_style)
            val root = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView; root.picture("tab-styles"); val all = root.all().filterIsInstance<Tabbing>().toList(); assertEquals(Tabs.STYLES.size, all.size)
            assertEquals("all as large as each other", 1, all.map { v -> v.width to v.height }.toSet().size); val seen = all.map { v -> v.show(0f); v.seen() }
            for (i in seen.indices) for (j in 0 until i) assertTrue("${Tabs.STYLES[i]} and ${Tabs.STYLES[j]}", differ(seen[i], seen[j]) > .1)
            all.first().show(1f); assertTrue("it goes from one to the other", differ(seen[0], all.first().seen()) > 1)
            root.all().first { v -> v.tag == "BUBBLE" }.performClick(); settle(); assertEquals("BUBBLE", p[P.drawerTabStyle])
            // Where they are is shown in the same way, in the style that was chosen.
            a.press(R.string.tab_position); val next = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView; next.picture("tab-positions"); val (top, low) = next.all().filterIsInstance<Tabbing>().toList().also { l -> assertEquals(2, l.size) }.map { v -> v.show(0f); v.seen() }
            fun marked(b: Bitmap, from: Int) = b.px().slice(from * b.width until (from + b.height / 5) * b.width).count { x -> x == Shades.accent(a, Look(a, p).run { seen(drawer) }) } > 50
            assertTrue("at the top", marked(top, 0) && !marked(top, top.height * 4 / 5)); assertTrue("at the bottom", marked(low, low.height * 4 / 5) && !marked(low, 0))
            next.all().first { v -> v.tag == "BOTTOM" }.performClick(); settle(); assertEquals("BOTTOM", p[P.drawerTabPosition])
        } }
    }
}
