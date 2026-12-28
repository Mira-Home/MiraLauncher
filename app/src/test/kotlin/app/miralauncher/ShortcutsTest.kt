package app.miralauncher

import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLauncherApps
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.ConcurrentHashMap

/** Notes what is to be pinned. */
@Implements(LauncherApps::class)
class PinnedShortcuts : ShadowLauncherApps() {
    @Implementation public override fun pinShortcuts(packageName: String, shortcutIds: List<String>, user: UserHandle) { pins[packageName] = shortcutIds.toSet() }
    companion object { val pins = ConcurrentHashMap<String, Set<String>>() }
}

/** Android keeps a shortcut for as long as a launcher has it pinned, even if its app has taken it back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [PinnedShortcuts::class])
class ShortcutsTest {
    private val offered = 1; private val pinned = 2; private val fixed = 32 // as ShortcutInfo has them
    @Before fun fresh() { PinnedShortcuts.pins.clear(); app.prefs[P.onboarded] = true; install("t.chat" to "Chat") }

    private fun add(id: String, name: String, flags: Int) = shadowOf(app.getSystemService(LauncherApps::class.java)).run {
        setHasShortcutHostPermission(true)
        addDynamicShortcut(ShortcutInfo.Builder(app.createPackageContext("t.chat", 0), id).setShortLabel(name).setIntent(Intent(Intent.ACTION_VIEW)).build().also { ReflectionHelpers.callInstanceMethod<Any?>(it, "addFlags", ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, flags)) })
    }
    private fun put(id: String) = Item(target = Launchable.Shortcut("t.chat", id, -1, id), title = id).also { app.store.save(it) }
    private fun known() = app.apps.shortcuts(null, -1).map { it.id }.toSet()

    @Test fun whatIsLeftOfOldShortcutsIsNotFound() {
        add("new", "Ann Lee", offered); add("both", "Trip", offered or pinned); add("always", "New chat", fixed or pinned); add("old", "Ann Lee", pinned); add("gone", "Kim", pinned); add("home", "Family", pinned)
        put("home"); val again = put("old"); app.apps; settle()
        assertEquals("one that is offered again under the same name is there once", setOf("new", "both", "always", "home"), known())
        assertEquals("what is on the home screen has its picture", listOf("old"), app.apps.shortcuts("t.chat", -1, listOf("old")).map { it.id })
        assertEquals(setOf("new", "both", "always", "home"), app.apps.readQuicks().map { it.info.id }.toSet())
        app.store.delete(again); app.store.items.toList().forEach(app.store::delete); settle(); assertEquals("taken off the home screen", setOf("new", "both", "always"), known())
    }

    @Test fun whatIsUsedIsKept() {
        add("on", "On the home screen", offered); add("swipe", "On an icon", offered); add("bar", "On a gesture", offered); add("had", "Pinned before", offered or pinned); add("other", "Nowhere", offered)
        fun pins(what: String, vararg ids: String) { val end = System.currentTimeMillis() + 10_000; while (PinnedShortcuts.pins["t.chat"] != ids.toSet() && System.currentTimeMillis() < end) { settle(); Thread.sleep(10) }; assertEquals(what, ids.toSet(), PinnedShortcuts.pins["t.chat"]) }
        app.apps; settle(); assertNull("nothing is used", PinnedShortcuts.pins["t.chat"])
        put("on"); pins("home screen", "had", "on")
        app.store.save(Item(target = Launchable.Do(Action.APP_SEARCH), title = "x", swipeUp = Launchable.Shortcut("t.chat", "swipe", -1, "On an icon"))); pins("swiping over an icon", "had", "on", "swipe")
        app.prefs[P.gestures.getValue(Gesture.DOUBLE_TAP)] = Launchable.Shortcut("t.chat", "bar", -1, "On a gesture | \"quoted\"").serialize(); pins("a gesture", "had", "on", "swipe", "bar")
    }
}
