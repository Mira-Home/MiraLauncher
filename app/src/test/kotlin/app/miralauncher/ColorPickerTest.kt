package app.miralauncher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.P
import app.miralauncher.settings.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import kotlin.math.abs

/** Choosing a color. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class ColorPickerTest {
    private val app get() = TestPhone.app

    /** The one for the background of the drawer, which has to be set, or with [auto] the one for the search field, which need not be. */
    private fun open(auto: Boolean = false, f: (AlertDialog) -> Unit) { ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "drawer_colours")).use { s -> s.onActivity { a ->
        settle(); fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
        all((a.supportFragmentManager.fragments.last() as PreferenceFragmentCompat).preferenceScreen).first { it.title == a.getString(if (auto) R.string.search_field else R.string.background_color) }.performClick(); settle(); f(ShadowDialog.getLatestDialog() as AlertDialog)
    } } }
    private val AlertDialog.root get() = window!!.decorView
    private fun AlertDialog.v(id: Int) = findViewById<View>(id)!!
    private fun AlertDialog.tap(id: Int) { v(id).performClick(); settle() }
    private val AlertDialog.hex get() = findViewById<EditText>(R.id.color_hex)!!.text.toString()
    private fun AlertDialog.write(s: String) { findViewById<EditText>(R.id.color_hex)!!.setText(s); settle() }
    private fun AlertDialog.bar(name: Int) = root.all().filterIsInstance<SeekBar>().first { it.contentDescription == context.getString(name) }
    private fun AlertDialog.touch(x: Float, y: Float) = v(R.id.color_square).run { for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(0, 0, a, x * width, y * height, 0).let { dispatchTouchEvent(it); it.recycle() }; settle() }
    private fun near(a: Int, b: Int) = listOf(24, 16, 8, 0).all { abs((a ushr it and 255) - (b ushr it and 255)) <= 3 }
    private fun argb(s: String) = Color.parseColor(s)

    @Test fun theSquareIsHowStrongAndHowBright() = open { d ->
        d.write("#FF00FF00"); d.root.picture("color-custom"); assertEquals(120, d.bar(R.string.hue).progress); assertEquals(255, d.bar(R.string.opacity).progress)
        for ((at, to) in listOf((1f to 0f) to "#FF00FF00", (0f to 0f) to "#FFFFFFFF", (0f to 1f) to "#FF000000", (1f to .5f) to "#FF008000", (.5f to 0f) to "#FF80FF80")) { d.touch(at.first, at.second); assertTrue("$at: ${d.hex}", near(argb(d.hex), argb(to))) }
        d.touch(0f, 1f); assertEquals("black forgets no hue", 120, d.bar(R.string.hue).progress); d.touch(1f, 0f); assertEquals("#FF00FF00", d.hex)
        d.touch(-3f, 9f); assertEquals("a finger that leaves it", "#FF000000", d.hex); d.tap(R.id.color_done); assertEquals(Color.BLACK, app.prefs[P.drawerColor])
    }
    @Test @Config(qualifiers = "ar-ldrtl-w360dp-h720dp-xhdpi") fun fromRightToLeftItIsTheOtherWayRound() = open { d -> d.write("#FF00FF00"); d.root.picture("color-custom-rtl"); d.touch(0f, 0f); assertEquals("#FF00FF00", d.hex); d.touch(1f, 0f); assertEquals("#FFFFFFFF", d.hex) }

    /** For those who cannot drag: keys, and actions for a screen reader, which is told where it is. */
    @Test fun theSquareCanBeUsedWithoutTouchingIt() = open { d ->
        d.write("#FF00FF00"); val s = d.v(R.id.color_square); assertEquals("Saturation 100%, Brightness 100%", s.contentDescription); assertTrue(s.isFocusable)
        fun press(k: Int) = s.onKeyDown(k, KeyEvent(KeyEvent.ACTION_DOWN, k))
        assertTrue(press(KeyEvent.KEYCODE_DPAD_LEFT)); assertTrue(press(KeyEvent.KEYCODE_DPAD_DOWN)); assertEquals("Saturation 95%, Brightness 95%", s.contentDescription)
        assertTrue(press(KeyEvent.KEYCODE_DPAD_UP)); assertFalse("at the top, on to what is above", press(KeyEvent.KEYCODE_DPAD_UP))
        val n = AccessibilityNodeInfo.obtain(s); s.onInitializeAccessibilityNodeInfo(n); val own = n.actionList.filter { it.label != null }; assertEquals(listOf("Saturation +", "Saturation −", "Brightness +", "Brightness −"), own.map { it.label.toString() })
        s.performAccessibilityAction(own[3].id, null); assertEquals("Saturation 95%, Brightness 90%", s.contentDescription)
    }

    @Test fun aColorCanBeCopiedAndPasted() = open { d ->
        val board = app.getSystemService(ClipboardManager::class.java); d.write("#80336699"); d.tap(R.id.color_copy); assertEquals("#80336699", board.primaryClip!!.getItemAt(0).text.toString())
        for ((s, to) in listOf("#112233" to "#FF112233", " 445566\n" to "#FF445566", "#20aabbcc" to "#20AABBCC")) { board.setPrimaryClip(ClipData.newPlainText("", s)); d.tap(R.id.color_paste); assertEquals(to, d.hex) }
        for (s in listOf("hello", "", "#12345", "https://a.b/#112233")) { ShadowToast.reset(); board.setPrimaryClip(ClipData.newPlainText("", s)); d.tap(R.id.color_paste); assertEquals("#20AABBCC", d.hex); assertEquals("There is no color on the clipboard.", ShadowToast.getTextOfLatestToast()) }
        d.write("#12"); assertEquals("half a code changes nothing yet", 0x20, d.bar(R.string.opacity).progress)
    }

    @Test fun presetsKeepHowOpaqueItWas() { app.prefs[P.dockColor] = argb("#80123456"); app.prefs[P.badgeColor] = argb("#FF654321"); open { d ->
        d.write("#40FFFFFF"); d.tap(R.id.color_presets); d.root.picture("color-presets"); val list = d.v(R.id.color_list).all(); val names = list.mapNotNull { it.contentDescription?.toString() }
        assertTrue("$names", names.containsAll(listOf("#123456", "#654321", "#FFFFFF", "#000000"))); assertTrue("Used in Mira" in list.filterIsInstance<TextView>().map { it.text.toString() }); assertFalse(d.v(R.id.color_square).isShown)
        fun dot(s: String) = list.first { it.contentDescription == s }
        assertTrue(dot("#FFFFFF").isSelected); dot("#123456").performClick(); settle(); assertEquals("#40123456", d.hex); assertTrue(dot("#123456").isSelected); assertFalse(dot("#FFFFFF").isSelected)
        d.write("#00000000"); dot("#654321").performClick(); settle(); assertEquals("nobody picks what cannot be seen", "#FF654321", d.hex); d.tap(R.id.color_custom); assertTrue(d.v(R.id.color_square).isShown); d.tap(R.id.color_done); assertEquals(argb("#FF654321"), app.prefs[P.drawerColor])
    } }

    @Test fun goingBackChangesNothing() { val was = app.prefs[P.drawerColor]; open { d -> d.write("#FF123456"); assertNull("it has to have a color", d.getButton(AlertDialog.BUTTON_NEUTRAL)?.takeIf { it.isShown }); d.cancel(); settle() }; assertEquals(was, app.prefs[P.drawerColor]) }

    /** On its side a phone is low. All of it has to be in reach there, also with large text. */
    @Test @Config(qualifiers = "w720dp-h360dp-land-xhdpi") fun allOfItCanBeReachedOnItsSide() = reach("land")
    @Test @Config(qualifiers = "w280dp-h560dp-xhdpi", fontScale = 1.5f) fun allOfItCanBeReachedOnASmallPhone() = reach("small")
    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun allOfItCanBeReachedOnATablet() = reach("tablet")
    @Test @Config(qualifiers = "w360dp-h720dp-night-xhdpi") fun allOfItCanBeReachedInTheDark() = reach("dark")
    private fun reach(name: String) = open(auto = true) { d ->
        d.root.picture("color-$name"); val seen = android.graphics.Rect()
        for (id in listOf(R.id.color_done, R.id.color_custom, R.id.color_presets, R.id.color_square, R.id.color_hex, R.id.color_copy, R.id.color_paste)) { val v = d.v(id); assertTrue(name, v.width > 0 && v.height > 0); v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true); settle(); assertTrue("$name ${app.resources.getResourceEntryName(id)}", v.getGlobalVisibleRect(seen) && seen.height() >= v.height * .95f && seen.width() >= v.width * .95f) }
        assertTrue(d.getButton(AlertDialog.BUTTON_NEUTRAL).isShown); d.tap(R.id.color_presets); d.root.picture("color-$name-presets")
    }

    /** Copy and paste only move below the code where there is no room for them beside it. */
    @Test fun theButtonsStandBesideTheCode() = open { v ->
        fun at(id: Int): Int { val a = IntArray(2); v.findViewById<View>(id)!!.getLocationOnScreen(a); return a[1] }
        assertTrue("${at(R.id.color_copy)} and ${at(R.id.color_hex)}", kotlin.math.abs(at(R.id.color_copy) - at(R.id.color_hex)) < 60)
    }
}
