package app.miralauncher

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.miralauncher.ui.Fonts
import app.miralauncher.ui.PhoneFont
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** The fonts that a real phone has. */
@RunWith(AndroidJUnit4::class)
class FontPhoneTest {
    @Test fun eachIsNamedAndLooksLikeItself() {
        val app = App.of(InstrumentationRegistry.getInstrumentation().targetContext); val all = PhoneFont.all(); println("Fonts: $all")
        if (Build.VERSION.SDK_INT < 29) return assertTrue("$all", all.isEmpty())
        // Android itself comes with this one, for handwriting.
        assertTrue("$all", "Dancing Script" in all.values); assertEquals("$all", all.size, all.values.toSet().size)
        assertTrue("$all", all.values.none { Regex("Emoji|Symbols|Arabic|Devanagari|Thai").containsMatchIn(it) })
        for ((k, _) in all) assertEquals("found by its name", k, PhoneFont.find(k)?.key)
        fun wide(t: Typeface) = Paint().apply { typeface = t; textSize = 200f }.let { p -> listOf("Hamburg", "iiiiii", "WWWW").map(p::measureText) }
        val usual = wide(Typeface.DEFAULT); val same = all.filter { (k, _) -> wide(Fonts.of(app, Fonts.PHONE + k)) == usual }
        assertFalse("looks like the usual font: $same", "Dancing Script" in same.values)
    }
}
