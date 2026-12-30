package app.miralauncher.service

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import java.util.concurrent.atomic.AtomicBoolean

/** Performs system actions that only an accessibility service may. It receives and reads no events. */
class ActionService : AccessibilityService() {
    override fun onServiceConnected() { instance = this; Updated.connected(this) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() { instance = null; super.onDestroy() }

    /** A picture of the screen, or null if there is none. Only for [app.miralauncher.ui.WallpaperShot], which sees to it that the wallpaper is all there is to see. */
    @androidx.annotation.RequiresApi(33) fun picture(display: Int, again: Int = 3, then: (Bitmap?) -> Unit): Unit = takeScreenshot(display, mainExecutor, object : TakeScreenshotCallback {
        override fun onSuccess(r: ScreenshotResult) = then(r.hardwareBuffer.use { b -> Bitmap.wrapHardwareBuffer(b, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) })
        // Android allows only so many in a second.
        override fun onFailure(code: Int) { if (code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT && again > 0) Handler(mainLooper).postDelayed({ picture(display, again - 1, then) }, 400) else then(null) }
    })

    companion object {
        var instance: ActionService? = null; private set
        fun enabled(c: Context) = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    }
}

/** [shows] stands for the notification that [icon] is from. A [plain] one is only a shape, for the colour that suits what is behind it. */
class Badge(val count: Int, val icon: Icon?, val shows: String = "", val plain: Boolean = false) {
    override fun equals(other: Any?) = other is Badge && other.count == count && other.shows == shows
    override fun hashCode() = 31 * count + shows.hashCode()
}

/** One notification, for the long-press menu. */
class Notice(val key: String, val text: String, val open: android.app.PendingIntent?, val leaves: Boolean)

/** Counts notifications per app and keeps their text for menus while they last. Nothing about them is stored or leaves this process. */
class BadgeService : NotificationListenerService() {
    override fun onListenerConnected() { instance = this; heard() }
    // Android may have started the next one already.
    override fun onListenerDisconnected() { if (instance === this) { instance = null; forget() } }
    override fun onNotificationPosted(n: StatusBarNotification?) = heard()
    override fun onNotificationRemoved(n: StatusBarNotification?) = heard()
    /** While an app is paused, such as at bedtime, Android hides its notifications without taking them away. This is where it says so. */
    override fun onNotificationRankingUpdate(r: RankingMap?) = heard()

    private val told = AtomicBoolean()
    private val waiting = AtomicBoolean()
    private fun heard() { told.set(true); soon() }

    /**
     * Some notifications change every second, whatever app is in use, and all of them have to be fetched to count them. The main thread is
     * the one that answers the Home button, so that is not done there, and Mira only hears of it if a badge changes.
     */
    private fun soon() { if (waiting.compareAndSet(false, true)) worker.postDelayed({ waiting.set(false); recount() }, 100) }

    private fun text(n: StatusBarNotification) = n.notification.extras.let { x -> listOfNotNull(x.getCharSequence(Notification.EXTRA_TITLE), x.getCharSequence(Notification.EXTRA_TEXT)) }.filter { it.isNotBlank() }.joinToString(": ")
    /** One that stands for a group of others. */
    private fun heads(n: StatusBarNotification) = n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

    private fun recount() {
        val app = App.of(this); val told = told.getAndSet(false); val asked = asked.getAndSet(false)
        val ongoing = app.prefs[P.badgeOngoing]
        // Without access to them, what was there before says nothing any more.
        val active = try { activeNotifications } catch (_: SecurityException) { null } ?: run { main.post { if (instance === this) forget() }; return }
        val ranking: RankingMap? = currentRanking // there is none once Android has let go of this service
        val r = Ranking(); fun known(n: StatusBarNotification) = ranking?.getRanking(n.key, r) == true
        val there = active.filter { !(known(it) && Build.VERSION.SDK_INT >= 28 && r.isSuspended) }
        val texts = there.filterNot(::heads).sortedByDescending { it.postTime }.mapNotNull { n ->
            val text = text(n)
            if (text.isEmpty()) null else "${n.packageName}#${app.apps.profileOf(n.user)}" to Notice(n.key, text, n.notification.contentIntent, n.notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        }.groupBy({ it.first }, { it.second })
        val counted = there.filter { n -> (ongoing || !n.isOngoing) && !(known(n) && !r.canShowBadge()) }
        val counts = counted.groupBy { "${it.packageName}#${app.apps.profileOf(it.user)}" }.mapNotNull { (key, all) ->
            // One that stands for a group only counts when it is alone, and then only if it says something: some apps leave an empty one behind.
            val children = all.filterNot(::heads).ifEmpty { all.filter { text(it).isNotEmpty() }.take(1) }
            val last = children.maxByOrNull { it.postTime } ?: return@mapNotNull null
            val large = last.notification.getLargeIcon()
            key to Badge(children.sumOf { it.notification.number.coerceAtLeast(1) }, large ?: last.notification.smallIcon, "${last.key} ${last.postTime}", large == null)
        }.toMap()
        val quiet = there.count { known(it) && r.importance <= android.app.NotificationManager.IMPORTANCE_LOW }; val now = System.currentTimeMillis()
        val state = "${active.size} there, of which ${active.size - there.size} hidden with their app, ${there.count { it.isOngoing }} ongoing, ${there.count(::heads)} for groups, ${there.count { text(it).isEmpty() }} without words, $quiet silent. " +
            "${counted.size} count, on ${counts.size} apps, ${counts.values.sumOf { it.count }} in all, ${counts.count { (k, _) -> counted.none { "${it.packageName}#${app.apps.profileOf(it.user)}" == k && !heads(it) } }} only for a group. The oldest is ${counted.minOfOrNull { it.postTime }?.let { (now - it) / 60_000 } ?: 0} minutes old"
        main.post {
            if (instance !== this) return@post
            about = state; notices = texts
            if (counts != badges) { if (!told) missed++; publish(counts) } else if (asked) { again = true; onChange?.invoke(); again = false }
        }
    }

    private fun forget() { notices = emptyMap(); about = "none known"; publish(emptyMap()) }
    private fun publish(m: Map<String, Badge>) { badges = m; onChange?.invoke() }

    companion object {
        private val worker by lazy { android.os.Handler(android.os.HandlerThread("badges", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }.looper) }
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        var badges: Map<String, Badge> = emptyMap(); private set
        var notices: Map<String, List<Notice>> = emptyMap(); private set
        var instance: BadgeService? = null; private set
        var onChange: (() -> Unit)? = null

        /** What was there when they were last counted, in numbers. */
        private var about = "none known"
        /** How often the badges had to change although Android had said nothing. */
        private var missed = 0
        private val asked = AtomicBoolean()
        /** Nothing has changed, and icons only make sure that they show what they should. */
        var again = false; private set
        /** How many icons did not, and how often another home screen had been the one to hear of changes. */
        var wrong = 0; var deaf = 0
        /** For a report: nothing in it says what the notifications are, or from which app. */
        fun report() = listOf("Android has ${if (instance == null) "not " else ""}started Mira's part for them", about, "Changes that Android did not tell of: $missed", "Icons that had an old number: $wrong", "Another home screen heard of changes instead: $deaf")

        /**
         * Counts them anew. Phones that save power can hold up a home screen that nobody sees, and what happens to notifications meanwhile may never be
         * heard of. So this is for whenever badges come into view. Every icon then takes its number anew, even if nothing has changed.
         */
        fun look(c: Context) { asked.set(true); instance?.soon() ?: if (enabled(c)) requestRebind(ComponentName(c, BadgeService::class.java)) else Unit }

        /** A notification from Mira itself, to see what a badge looks like. It goes by itself after ten minutes. */
        fun test(c: Context) {
            val m = c.getSystemService(android.app.NotificationManager::class.java); val name = c.getString(R.string.test_notification)
            m.createNotificationChannel(android.app.NotificationChannel(TEST, name, android.app.NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(true) })
            val open = android.content.Intent(c, app.miralauncher.settings.SettingsScreen::class.java).putExtra(app.miralauncher.settings.SettingsScreen.EXTRA_PAGE, "badges")
            m.notify(1, Notification.Builder(c, TEST).setSmallIcon(R.drawable.ic_bell).setContentTitle(name).setContentText(c.getString(R.string.test_notification_text)).setAutoCancel(true).setTimeoutAfter(10 * 60_000L)
                .setContentIntent(android.app.PendingIntent.getActivity(c, 0, open, android.app.PendingIntent.FLAG_IMMUTABLE)).build())
        }
        private const val TEST = "test"

        fun enabled(c: Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    }
}
