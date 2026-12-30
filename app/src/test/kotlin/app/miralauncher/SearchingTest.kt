package app.miralauncher

import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.TestPhone.until
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowLauncherApps
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Counts how often Android is asked who opens something. On a phone each time is a question to another process. */
@Implements(className = "android.app.ApplicationPackageManager")
class CountingPackages : ShadowApplicationPackageManager() {
    @Implementation public override fun resolveActivity(intent: Intent, flags: Int): ResolveInfo? { asked.incrementAndGet(); return super.resolveActivity(intent, flags) }
    companion object { val asked = AtomicInteger() }
}

/** Takes as long to hand out shortcuts as a phone that is busy. */
@Implements(LauncherApps::class)
class SlowShortcuts : ShadowLauncherApps() {
    @Implementation public override fun getShortcuts(query: LauncherApps.ShortcutQuery, user: UserHandle): List<ShortcutInfo>? { times.incrementAndGet(); hold?.await(20, TimeUnit.SECONDS); return super.getShortcuts(query, user) }
    companion object { @Volatile var hold: CountDownLatch? = null; val times = AtomicInteger() }
}

/** What search finds first, and how much it does for each letter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [CountingPackages::class, SlowShortcuts::class])
class SearchingTest {
    @Before fun fresh() { SlowShortcuts.hold = null; app.prefs[P.onboarded] = true }

    /** Of what was found. Other places to search look the same, but are not among them. */
    private fun LauncherActivity.names() = search!!.all().filterIsInstance<IconView>().filter { it.isShown && (it.parent.parent as? android.view.View)?.id != R.id.search_places && (it.parent as? android.view.View)?.id != R.id.search_places }.map { it.label.toString() }
    private fun opened(pkg: String, times: Int) = repeat(times) { app.store.recordLaunch(key(pkg)) }
    private fun shortcut(pkg: String, id: String, name: String) = shadowOf(app.getSystemService(LauncherApps::class.java)).run {
        setHasShortcutHostPermission(true)
        addDynamicShortcut(ShortcutInfo.Builder(app.createPackageContext(pkg, 0), id).setShortLabel(name).setIntent(Intent(Intent.ACTION_VIEW)).build())
    }

    @Test fun ofAppsThatFitTheOneOpenedMostIsFirst() {
        install("t.able" to "Audible", "t.connect" to "Audi connect", "t.book" to "Audiobookshelf"); opened("t.book", 3); opened("t.able", 1)
        launcher { a -> a.openSearch("audi"); settle(); assertEquals(listOf("Audiobookshelf", "Audible", "Audi connect"), a.names()) }
    }

    /** Only a name with the letters somewhere inside a word stays behind. Without any use it is as well as they fit. */
    @Test fun useCountsHoweverANameFits() {
        install("t.wallet" to "Wallet", "t.chat" to "WhatsApp", "t.swap" to "Swap", "t.tube" to "YouTube", "t.tubes" to "Tubes")
        assertEquals(listOf("Wallet", "WhatsApp", "Swap"), app.apps.matching("wa").map { it.label }); assertEquals(listOf("Tubes", "YouTube"), app.apps.matching("tube").map { it.label })
        opened("t.swap", 9); opened("t.chat", 2); opened("t.wallet", 1); opened("t.tube", 1)
        assertEquals(listOf("WhatsApp", "Wallet", "Swap"), app.apps.matching("wa").map { it.label }); assertEquals(listOf("YouTube", "Tubes"), app.apps.matching("tube").map { it.label })
    }

    @Test fun theDrawersSearchHasTheSameOrder() {
        install("t.able" to "Audible", "t.book" to "Audiobookshelf", "t.other" to "Other"); opened("t.book", 1)
        launcher { a ->
            a.openDrawer(); settle(); a.window.decorView.all().filterIsInstance<android.widget.EditText>().first { it.isShown }.setText("audi"); settle()
            assertEquals(listOf("Audiobookshelf", "Audible"), a.window.decorView.all().filterIsInstance<IconView>().filter { it.isShown }.map { it.label.toString() }.filter { it.startsWith("Aud") })
        }
    }

    @Test fun ofShortcutsTheOneOpenedMostIsFirst() {
        install("t.chat" to "Chat"); shortcut("t.chat", "a", "Message Ann"); shortcut("t.chat", "b", "Message Bob")
        app.store.recordLaunch(Launchable.Shortcut("t.chat", "b", -1, "Message Bob").serialize())
        launcher { a -> a.openSearch("mess"); settle(); val t = a.texts(); assertTrue("$t", t.indexOf("Message Bob") in 0 until t.indexOf("Message Ann")) }
    }

    /** The shortcuts of the last time are there at once, and what has changed since then follows. */
    @Test fun theNextSearchKnowsTheShortcutsAlready() {
        install("t.chat" to "Family chat"); shortcut("t.chat", "ann", "Family group")
        launcher { a ->
            a.openSearch("fam"); a.until("Family group"); a.closeSearch(false); settle()
            shortcut("t.chat", "trip", "Family trip"); val hold = CountDownLatch(1); SlowShortcuts.hold = hold
            a.openSearch("fam"); assertTrue("${a.texts()}", "Family group" in a.texts()); assertFalse("Family trip" in a.texts()); hold.countDown(); a.until("Family trip")
        }
    }

    @Test fun aLetterAsksAndroidLittleHoweverManyAppsThereAre() {
        install(*(1..300).map { "t.a$it" to "App $it" }.toTypedArray())
        launcher { a ->
            a.openSearch("a"); settle()
            for (q in listOf("ap", "app", "app 1")) { val before = CountingPackages.asked.get(); a.search!!.field.setText(q); assertTrue("$q: ${CountingPackages.asked.get() - before}", CountingPackages.asked.get() - before < 10) }
        }
    }

    @Test fun appsDoNotWaitForShortcuts() {
        install("t.chat" to "Family chat"); shortcut("t.chat", "ann", "Family group")
        val hold = CountDownLatch(1); SlowShortcuts.hold = hold
        launcher { a ->
            val began = System.nanoTime(); a.openSearch("fam"); val ms = (System.nanoTime() - began) / 1_000_000
            assertTrue("waited $ms ms", ms < 10_000); assertTrue("Family chat" in a.names()); assertFalse("Family group" in a.texts())
            hold.countDown(); a.until("Family group")
        }
    }
}
