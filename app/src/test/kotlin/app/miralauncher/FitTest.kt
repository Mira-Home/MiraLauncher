package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PopupMenu
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Words are longer in some languages than in others. Nothing may be cut off, broken in the middle of a word or too small to read. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi", sdk = [36])
class FitTest(private val language: String) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages() = File("src/main/res").list().orEmpty().filter { it.startsWith("values-") && File("src/main/res/$it/strings.xml").exists() }.sorted().map { arrayOf(it.removePrefix("values-")) }
        /** The pages with the longest names and those with choices side by side. */
        private val PAGES = listOf("bars", "menu", "badges", "cards", "versions", "themes", "drawer", "folders", "icons", "fill", "backup", "drawer_missing", "icons_uncovered", "themes_night")
        private val ANYWHERE = setOf("ja", "zh-rCN", "zh-rTW", "ko") // may start a new line within a word
    }

    private fun check(v: View, where: String) {
        v.viewTreeObserver.dispatchOnPreDraw(); settle(); v.picture("fit-$language-$where")
        val bad = v.all().filter { it.isShown }.filterIsInstance<TextView>().mapNotNull { t ->
            val l = t.layout ?: return@mapNotNull null; val s = t.text
            when {
                (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 } -> "cut off: $s"
                language !in ANYWHERE && (0 until l.lineCount - 1).any { val e = l.getLineEnd(it); e in 1 until s.length && s[e - 1].isLetter() && s[e].isLetter() } -> "broken: $s"
                t.textSize < 10 * t.resources.displayMetrics.scaledDensity -> "small: $s"
                else -> null
            }
        }
        assertEquals("$language, $where", emptyList<String>(), bad)
    }

    @Test fun settingsFit() {
        RuntimeEnvironment.setQualifiers("+$language"); val app = TestPhone.app
        for (page in PAGES) ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, page)).use { s -> s.onActivity { settle(); check(it.window.decorView, page) } }
    }

    private fun home(f: (LauncherActivity) -> Unit) {
        RuntimeEnvironment.setQualifiers("+$language"); TestPhone.install("t.a" to "Aa")
        TestPhone.launcher { a ->
            val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
            app.store.save(Item(title = "Mail", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = 2f, y = 3f)); app.changed(); settle(); f(a)
        }
    }

    @Test fun theEditorFits() = home { a -> a.shown().filterIsInstance<GestureLayer>().first().onLongPress!!(); settle(); check(a.window.decorView, "editor") }

    @Test fun theMenuFitsAndPointsAtItsIcon() = home { a ->
        val icon = a.shown().filterIsInstance<IconView>().first { it.label == "Mail" }; icon.performLongClick(); settle(); check(a.window.decorView, "menu")
        fun middle(v: View) = IntArray(2).also(v::getLocationInWindow)[0] + v.width / 2f
        assertEquals("whichever way the language runs", middle(icon), middle(a.shown().filterIsInstance<PopupMenu>().first()), 2f)
    }
}
