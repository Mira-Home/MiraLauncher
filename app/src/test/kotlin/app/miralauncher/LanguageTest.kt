package app.miralauncher

import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.LocaleList
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.P
import app.miralauncher.service.ActionService
import app.miralauncher.service.Shown
import app.miralauncher.service.Tongue
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Since Android 13, an app can have another language than the phone, and Android does not always tell each of its screens. */
@RunWith(RobolectricTestRunner::class) @Config(minSdk = 33)
class LanguageTest {
    private val app = TestPhone.app
    private val android.content.Context.language get() = resources.configuration.locales.toLanguageTags()
    /** What a screen reader says of what is there. */
    private fun LauncherActivity.said() = window.decorView.all().mapNotNull { it.contentDescription?.toString() }.toSet()

    @Test fun theHomeScreenStartsAnewForAnotherLanguage() {
        TestPhone.install("t.a" to "One"); app.prefs[P.onboarded] = true; app.prefs[P.searchBar] = "TOP"
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            var first: LauncherActivity? = null; s.onActivity { settle(); first = it; assertEquals("en-US", it.language); assertTrue("${it.said()}", "Search" in it.said()) }
            // Mira as a whole has another language now, but the home screen has not heard of it.
            app.onConfigurationChanged(Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags("de,en-US")) }); assertEquals("de,en-US", app.languages); s.onActivity { assertEquals("en-US", it.language) }
            s.moveToState(Lifecycle.State.STARTED); s.moveToState(Lifecycle.State.RESUMED); settle()
            s.onActivity { settle(); assertNotSame("it starts anew", first, it); assertEquals("de,en-US", it.language); assertTrue("${it.said()}", "Suche" in it.said()); first = it }
            s.moveToState(Lifecycle.State.STARTED); s.moveToState(Lifecycle.State.RESUMED); settle()
            s.onActivity { settle(); assertSame("and only then", first, it) }
        }
    }

    /** Android hands every new home screen the old language again, for as long as it does not know better itself. */
    @Test fun whatAndroidRemembersDoesNotCount() {
        val now = app.language; val old = app.createConfigurationContext(Configuration().apply { setLocales(LocaleList.forLanguageTags("es,en-US")) }); assertEquals("es,en-US", old.language)
        val base = object : ContextWrapper(old) { override fun getApplicationContext() = app }
        fun screen(c: android.content.Context) = LauncherActivity().also { a -> ReflectionHelpers.callInstanceMethod<Unit>(a, "attachBaseContext", ReflectionHelpers.ClassParameter.from(android.content.Context::class.java, c)) }
        screen(base).let { a -> assertEquals(now, a.language); assertEquals("Search", a.getString(R.string.search)); assertEquals("nothing else is another", old.resources.configuration.densityDpi to old.resources.configuration.fontScale, a.resources.configuration.densityDpi to a.resources.configuration.fontScale) }
        assertEquals(now, screen(app).language)
    }

    /** Android refuses the next change of language if this one is not forgotten by then: see [Shown.renew]. */
    @Test fun miraStartsAnewOnceNobodySeesIt() {
        val before = Shown.end; var ended = 0; Shown.end = { ended++ }
        fun tell(l: String) = app.onConfigurationChanged(Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(l)) })
        fun wait(s: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(s))
        app.prefs[P.onboarded] = true
        try { ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            tell("en-US"); s.moveToState(Lifecycle.State.CREATED); wait(9); assertEquals("nothing has changed", 0, ended); s.moveToState(Lifecycle.State.RESUMED)
            tell("de,en-US"); wait(9); assertEquals("not while it is seen", 0, ended)
            s.moveToState(Lifecycle.State.CREATED); wait(1); s.moveToState(Lifecycle.State.RESUMED); wait(9); assertEquals("nor if it is seen again at once", 0, ended)
            s.moveToState(Lifecycle.State.CREATED); wait(2); assertEquals(0, ended); wait(2); assertEquals(1, ended)
            // Changed while another app is in front, as in the phone's settings.
            tell("fr,en-US"); wait(2); tell("it,en-US"); wait(2); assertEquals("once for both", 1, ended); wait(2); assertEquals(2, ended)
            ReflectionHelpers.setStaticField(ActionService::class.java, "instance", ActionService()); tell("es,en-US"); wait(9); assertEquals("Android would take it for a crash", 2, ended)
        } } finally { Shown.end = before; ReflectionHelpers.setStaticField(ActionService::class.java, "instance", null) }
    }

    /** With Mira ended, only the setting changes: the home screen and all of Mira go on in the old language, and agree on it. */
    @Test fun theSettingCountsAndNotWhatAndroidStartsMiraWith() {
        val was = Tongue.tell; val told = ArrayList<String>(); Tongue.tell = { _, l -> told += l.toLanguageTags() }
        val m = app.getSystemService(android.app.LocaleManager::class.java); app.prefs[P.onboarded] = true; app.prefs[P.searchBar] = "TOP"
        fun set(l: String) { m.applicationLocales = LocaleList.forLanguageTags(l) }
        try { ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            fun again() { s.moveToState(Lifecycle.State.STARTED); s.moveToState(Lifecycle.State.RESUMED); repeat(3) { settle(); Tongue.settle() }; settle() }
            again(); assertEquals("nothing is wrong", emptyList<String>(), told)
            set("de"); s.onActivity { assertEquals("en-US", it.language); assertEquals("en-US", app.language) }
            again(); assertEquals(listOf("de"), told); again(); assertEquals("once is enough", listOf("de"), told)
            set("fr"); again(); assertEquals(listOf("de", "fr"), told)
            set("en-US"); again(); set("fr"); again(); assertEquals("it was right in between", listOf("de", "fr", "fr"), told)
            // Refused: a new process has a clean record, so Mira starts anew when nobody sees it.
            val end = Shown.end; var ended = 0; Shown.end = { ended++ }; Tongue.tell = { _, _ -> throw IllegalStateException("Can't change activity type once set") }
            try { set("it"); var first: LauncherActivity? = null; s.onActivity { first = it }; again()
                // What is on the screen is right even before that, and stays so.
                s.onActivity { assertNotSame(first, it); assertEquals("it", it.language); assertTrue("${it.said()}", "Ricerca" in it.said()); first = it }
                again(); s.onActivity { assertSame("once", first, it); assertEquals("it", it.language) }; assertEquals("not while it is seen", 0, ended)
                s.moveToState(Lifecycle.State.CREATED); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4)); assertEquals(1, ended) } finally { Shown.end = end }
        } } finally { Tongue.tell = was; set("") }
    }

    @Test fun aLanguageIsOnlyWrongIfItIsNotTheOneThatWasChosen() {
        fun l(t: String) = LocaleList.forLanguageTags(t)
        fun wrong(own: String, phone: String, has: String) = Tongue.wrong(l(own), l(phone), l(has))
        assertFalse("the phone's", wrong("", "en-US", "en-US")); assertFalse("Mira has no Danish", wrong("", "da-DK,de-DE", "de-DE,da-DK")); assertFalse("with a wish for units", wrong("", "en-AU-u-mu-celsius", "en-AU"))
        assertTrue("still the one from before", wrong("", "en-US", "de,en-US")); assertFalse(wrong("de", "en-US", "de,en-US")); assertTrue(wrong("de", "en-US", "en-US")); assertTrue(wrong("it", "en-US", "de,en-US"))
        assertTrue("the second of the phone's was chosen", wrong("de", "en-US,de", "en-US,de")); assertFalse("nothing is known", wrong("de", "en-US", ""))
    }
}
