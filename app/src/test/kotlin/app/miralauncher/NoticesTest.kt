package app.miralauncher

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.*
import app.miralauncher.service.BadgeService
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationListenerService
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Lets notifications go without a word, and can refuse to say which there are. */
@Implements(NotificationListenerService::class)
class QuietListener : ShadowNotificationListenerService() {
    @Implementation override fun getActiveNotifications(keys: Array<String>?, trim: Int): Array<StatusBarNotification> { if (closed) throw SecurityException("Disallowed call from unknown listener"); return super.getActiveNotifications(keys, trim).filter { it.key !in gone }.toTypedArray() }
    companion object { var closed = false; val gone = HashSet<String>() }
}

/** Knows which notifications are hidden with their app. */
@Implements(NotificationListenerService.RankingMap::class)
class HidingRanking {
    @Implementation fun getRanking(key: String, to: NotificationListenerService.Ranking): Boolean { ReflectionHelpers.setField(to, "mShowBadge", true); ReflectionHelpers.setField(to, "mHidden", key in hidden); return true }
    companion object { val hidden = HashSet<String>() }
}

/** Badges go when the notifications do, whatever Android tells of it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [QuietListener::class, HidingRanking::class])
class NoticesTest {
    private lateinit var s: BadgeService
    private val worker by lazy { ReflectionHelpers.callInstanceMethod<android.os.Handler>(BadgeService.Companion, "getWorker") }
    @Before fun start() { QuietListener.closed = false; QuietListener.gone.clear(); HidingRanking.hidden.clear(); app.prefs[P.onboarded] = true; app.prefs[P.badgeStyle] = "COUNT"; s = Robolectric.setupService(BadgeService::class.java); s.onListenerConnected(); count() }
    @After fun end() { s.onListenerDisconnected(); BadgeService.instance?.onListenerDisconnected(); BadgeService.onChange = null }

    private fun count(ms: Long = 200) { shadowOf(worker.looper).idleFor(Duration.ofMillis(ms)); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun post(id: Int, title: String?, summary: Boolean = false, number: Int = 0) = shadowOf(s).addActiveNotification("t.a", id, Notification.Builder(app, "c").setSmallIcon(R.drawable.ic_bell).setContentTitle(title).setNumber(number).setGroup("g").setGroupSummary(summary).build())
    private fun badge() = BadgeService.badges["t.a#-1"]?.count ?: 0
    private fun LauncherActivity.badge() = window.decorView.all().filterIsInstance<IconView>().first { it.label == "Aa" }.badge

    @Test fun oneThatWentUnheardIsGoneOnceBadgesAreInView() {
        install("t.a" to "Aa"); app.store.save(Item(target = app.apps.all.first { it.label == "Aa" }.target)); val key = post(1, "One"); s.onNotificationPosted(null); count(); assertEquals(1, badge())
        val home = Robolectric.buildActivity(LauncherActivity::class.java).setup(); val a = home.get(); settle(); count(); assertEquals(1, a.badge())
        home.pause().stop(); QuietListener.gone += key; settle(); count(); home.start().resume(); count(); settle(); assertEquals("home again", 0, a.badge())
        QuietListener.gone -= key; a.openDrawer(); count(); settle(); assertEquals("in the drawer", 1, a.badge())
        assertTrue(Report.write(app), Regex("Changes that Android did not tell of: [2-9]").containsMatchIn(Report.write(app))); home.pause().stop().destroy()
    }

    /** Whatever made an icon miss a change, it does not stay so. */
    @Test fun anIconWithAnOldNumberIsPutRight() {
        install("t.a" to "Aa"); val key = app.apps.all.first { it.label == "Aa" }.key; app.store.groups += Group(id = 1, title = "Social", type = GroupType.FOLDER, order = 1, hideFromAll = true, apps = listOf(key)); app.changed()
        val home = Robolectric.buildActivity(LauncherActivity::class.java).setup(); val a = home.get(); a.openDrawer(); settle(); count()
        fun folder() = a.window.decorView.all().filterIsInstance<IconView>().first { it.label == "Social" }
        assertEquals(0, folder().badge); folder().badge = 10; a.closeDrawer(); settle(); a.openDrawer(); count(); settle(); assertEquals("in the drawer", 0, folder().badge)
        folder().badge = 10; home.pause().stop(); settle(); home.start().resume(); count(); settle(); assertEquals("home again", 0, folder().badge)
        assertTrue(Report.write(app), Regex("Icons that had an old number: [2-9]").containsMatchIn(Report.write(app))); home.pause().stop().destroy()
    }

    @Test fun thoseOfAPausedAppDoNotCount() {
        val key = post(1, "One"); s.onNotificationPosted(null); count(); assertEquals(1, badge()); assertEquals(1, BadgeService.notices.size)
        HidingRanking.hidden += key; s.onNotificationRankingUpdate(null); count(); assertEquals(0, badge()); assertEquals("nor are they in menus", 0, BadgeService.notices.size)
        HidingRanking.hidden -= key; s.onNotificationRankingUpdate(null); count(); assertEquals("until it goes on", 1, badge())
    }

    @Test fun withoutAccessNothingIsKept() {
        post(1, "One"); s.onNotificationPosted(null); count(); assertEquals(1, badge())
        QuietListener.closed = true; BadgeService.look(app); count(); assertEquals(0, badge()); QuietListener.closed = false; BadgeService.look(app); count(); assertEquals(1, badge())
    }

    @Test fun whatIsLeftOfAGroupCountsOnlyIfItSaysSomething() {
        val one = post(1, "One"); post(2, null, true, 10); s.onNotificationPosted(null); count(); assertEquals(1, badge())
        QuietListener.gone += one; s.onNotificationRemoved(null); count(); assertEquals("an empty one", 0, badge())
        post(3, "3 new messages", true); s.onNotificationPosted(null); count(); assertEquals(1, badge())
    }

    @Test fun oneThatChangesAllTheTimeHoldsNothingUp() {
        post(1, "One"); repeat(20) { s.onNotificationPosted(null); count(50) }; assertEquals(1, badge())
    }

    @Test fun theNextOneIsNotSilencedByTheLast() {
        val next = Robolectric.setupService(BadgeService::class.java); next.onListenerConnected(); s.onListenerDisconnected(); assertSame(next, BadgeService.instance)
    }

    /** One home screen comes and goes while another stays. */
    @Test fun aHomeScreenHearsOfThemAgain() {
        install("t.a" to "Aa"); app.store.save(Item(target = app.apps.all.first { it.label == "Aa" }.target)); fun home() = Robolectric.buildActivity(LauncherActivity::class.java).setup().also { settle() }
        val home = home(); home.pause(); home().pause().stop().destroy(); post(1, "One"); s.onNotificationPosted(null); count(); home.resume(); settle(); assertEquals(1, home.get().badge()); assertNotNull("nor does it miss new apps", app.apps.onInstalled); home.pause().stop().destroy()
    }
}
