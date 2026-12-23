package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Parcel
import android.view.View
import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.sesame.Sesame
import app.miralauncher.ui.Actions
import app.miralauncher.sesame.Sesame.Companion.shortcut
import app.miralauncher.sesame.Sesame.Companion.write
import app.miralauncher.sesame.SesameActivity
import app.miralauncher.sesame.SesameConsent
import app.miralauncher.sesame.SesameProvider
import app.miralauncher.sesame.SesameShortcut
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** A stand-in answers as Sesame does. It shows that Mira says what Sesame's own library says; only the real one can show that it is happy with it. */
@RunWith(AndroidJUnit4::class)
class SesameTest {
    private fun act(intent: String) = SesameShortcut.Act("chat", 0, "open", 1, "Open", "", intent, false)
    private fun one(label: String, intent: String = "intent:#Intent;action=a.b.CHAT;package=t.a1;end") = SesameShortcut("id-$label", "deepLink", "t.a1", "", label, "<b>$label</b>", null, listOf(act(intent)))

    /** Notes what it is asked, and offers a chat. */
    private inner class Fake(var offer: List<SesameShortcut>) : Binder() {
        val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        override fun onTransact(code: Int, d: Parcel, r: Parcel?, flags: Int): Boolean {
            d.enforceInterface("ninja.sesame.lib.bridge.v1_1.ISesameConnect"); r!!
            fun list(all: List<SesameShortcut>) { r.writeNoException(); r.writeInt(all.size); all.forEach { r.writeInt(1); r.write(it) } }
            when (code) {
                1 -> { asked += "app ${d.readString()} ${d.readInt()} ${d.createStringArray()!!.toList()}"; list(offer) }
                3 -> { val q = d.readString()!!; asked += "search $q ${d.readInt()}"; list(offer.filter { it.label.startsWith(q, true) }) }
                6 -> { r.writeNoException(); r.writeStringList(listOf("t.a1")) }
                7 -> { d.readInt(); d.readString(); d.readInt(); d.readString(); d.readInt(); d.readString(); d.readString(); val i = Intent.parseUri(d.readString(), Intent.URI_INTENT_SCHEME); r.writeNoException(); r.writeInt(1); i.writeToParcel(r, 0) }
                8 -> { d.readInt(); asked += "opened ${d.readString()}"; r.writeNoException() }
                13 -> { asked += "told"; r.writeNoException() }
                else -> return false
            }
            return true
        }
    }

    private fun connect(vararg s: SesameShortcut): Fake {
        install("t.a0" to "Zero", "t.a1" to "One", Sesame.PACKAGE to "Sesame"); val f = Fake(s.toList())
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(Sesame.PACKAGE, Sesame.SERVICE), f)
        app.prefs[P.sesame] = true; app.sesame.start(); settle(); assertTrue(app.sesame.connected)
        return f
    }
    /** Sesame is asked on a thread of its own. */
    private fun wait(what: () -> Boolean) { repeat(100) { if (what()) return; Thread.sleep(20); settle() }; assertTrue(what()) }

    @Test fun aShortcutSurvivesTheTrip() {
        val p = Parcel.obtain(); p.write(SesameShortcut("i", "contact", "p", "p/c", "Ada", "<b>A</b>da", Uri.parse("content://x/1"), listOf(act("intent:#Intent;end")))); p.setDataPosition(0); val s = p.shortcut(); p.recycle()
        assertEquals(listOf("i", "contact", "p", "p/c", "Ada", "<b>A</b>da", "content://x/1"), listOf(s.id, s.type, s.pkg, s.activity, s.label, s.html, s.icon.toString())); assertEquals("intent:#Intent;end", s.actions.single().intent)
    }

    @Test fun searchFindsThem() {
        val f = connect(one("Family chat"))
        launcher { a ->
            a.openSearch(); settle(); a.shown().filterIsInstance<EditText>().first().setText("fam"); wait { "Family chat" in a.texts() }
            a.picture("search-shortcut"); val r = a.shown().filterIsInstance<android.widget.ImageView>().first { it.width == it.height && it.parent.let { p -> (p as View).all().any { v -> (v as? android.widget.TextView)?.text?.toString() == "Family chat" } } }
            assertTrue("as large as an app", r.width >= 46 * a.resources.displayMetrics.density - 1)
            a.shown().first { (it as? android.widget.TextView)?.text?.toString() == "Family chat" }.let { v -> generateSequence(v) { it.parent as? View }.first { it.isClickable }.performClick() }; settle()
            assertEquals("a.b.CHAT", generateSequence { shadowOf(a).nextStartedActivity }.last().action); wait { "opened chat" in f.asked }
            assertTrue("search fam 8" in f.asked)
        }
    }

    @Test fun theMenuOffersThemAndAPlaceToMakeMore() {
        connect(one("Family chat"))
        launcher { a ->
            a.beginPress(Item(target = app.apps[key("t.a1")]!!.target, title = "One"), a.window.decorView, true); settle()
            assertTrue("${a.texts()}", "Family chat" in a.texts()); assertTrue(a.getString(R.string.more_shortcuts) in a.texts()); a.closePopup()
            val i = a.actions.itemOf(one("Family chat"))!!; assertEquals("a.b.CHAT", (i.target as Launchable.Launch).intent.action); assertNotNull(i.icon)
        }
    }

    @Test fun offMeansOff() {
        val f = connect(one("Family chat")); app.prefs[P.sesame] = false; app.sesame.stop(); f.asked.clear()
        assertEquals(0, app.sesame.of("t.a1", 5).size); app.sesame.search("fam", 5) { fail() }; Thread.sleep(50); settle(); assertEquals(emptyList<String>(), f.asked)
    }

    /** Another app that finds shortcuts. It gives no results back, but takes what was typed. */
    @Test fun quickSearchTakesOver() {
        app.prefs[P.searchProvider] = Actions.QUICK; app.prefs[P.searchMore] = setOf(Actions.QUICK); install("t.a1" to "One")
        launcher { a ->
            assertFalse("not offered without the app", Actions.quick(a)); a.actions.webSearch("fam"); assertEquals("duckduckgo.com", shadowOf(a).nextStartedActivity.data!!.host)
            install("t.a1" to "One", Actions.QUICK_APP to "Quick Search"); a.actions.webSearch("fam")
            shadowOf(a).nextStartedActivity.let { assertEquals(Intent.ACTION_SEARCH, it.action); assertEquals(Actions.QUICK_APP, it.`package`); assertEquals("fam", it.getStringExtra("query")) }
            a.actions.webSearch(""); assertEquals("com.tk.quicksearch.action.OPEN_OVERLAY", shadowOf(a).nextStartedActivity.action)
        }
    }

    @Test fun anAppsOwnShortcutIsOpenedByMira() {
        val i = Intent(Sesame.RELAY).putExtra("relay_type", "shortcutInfo").putExtra("package", "t.a1").putExtra("shortcut_id", "new")
        assertEquals(Launchable.Shortcut("t.a1", "new", -1, "New"), Sesame.relayed(i, "New")); assertNull(Sesame.relayed(Intent(Sesame.RELAY), ""))
    }

    /** Which app is asking is for Android to say. */
    private fun ask(from: String, method: String, extras: Bundle? = null): Bundle? {
        val p = Robolectric.buildContentProvider(SesameProvider::class.java).create("${app.packageName}.sesame-lib.command").get()
        org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowContentProvider>(p).setCallingPackage(from)
        return p.call(method, null, extras)
    }

    @Test fun onlySesameIsAnswered() {
        connect(); assertNull(ask("some.app", "getShortcutInfos")); assertNull(ask("some.app", "isConnected"))
        assertTrue(ask(Sesame.PACKAGE, "isConnected")!!.getBoolean("isConnected"))
        ask(Sesame.PACKAGE, "setIntegrationEnabled", Bundle().apply { putBoolean(Sesame.ANSWER, false) }); assertFalse(app.prefs[P.sesame])
        ask(Sesame.PACKAGE, "setIntegrationEnabled", Bundle().apply { putBoolean(Sesame.ANSWER, true) }); assertFalse("only the user can turn it on", app.prefs[P.sesame])
        assertFalse(ask(Sesame.PACKAGE, "getShortcutInfos")!!.getBoolean("success"))
    }

    @Test fun sesamesSetupAsksTheUser() {
        fun open(from: String) = Robolectric.buildActivity(SesameConsent::class.java, Intent("ninja.sesame.app.action.CONFIG_INTEGRATION")).also { shadowOf(it.get()).setCallingPackage(from); it.setup(); settle() }.get()
        assertTrue(open("some.app").isFinishing); assertFalse(app.prefs[P.sesame])
        val a = open(Sesame.PACKAGE); assertFalse("nothing without an answer", app.prefs[P.sesame])
        val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog; d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle()
        assertTrue(app.prefs[P.sesame]); assertTrue(shadowOf(a).resultIntent.getBooleanExtra(Sesame.ANSWER, false)); assertTrue(a.isFinishing)
        val i = Intent("ninja.sesame.app.action.CONFIG_INTEGRATION").setPackage(app.packageName); assertEquals(SesameConsent::class.java.name, app.packageManager.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)!!.activityInfo.name)
    }

    @Test fun strangersCannotUseTheActivity() {
        val a = Robolectric.buildActivity(SesameActivity::class.java, Intent(Sesame.BEACON)); shadowOf(a.get()).setCallingPackage("some.app"); a.create(); assertEquals(android.app.Activity.RESULT_CANCELED, shadowOf(a.get()).resultCode); assertTrue(a.get().isFinishing)
        val b = Robolectric.buildActivity(SesameActivity::class.java, Intent(Sesame.BEACON)); shadowOf(b.get()).setCallingPackage(Sesame.PACKAGE); b.create(); assertEquals(android.app.Activity.RESULT_OK, shadowOf(b.get()).resultCode)
    }
}
