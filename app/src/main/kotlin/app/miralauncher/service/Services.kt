package app.miralauncher.service

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P

/** Performs system actions that only an accessibility service may. It receives and reads no events. */
class ActionService : AccessibilityService() {
    override fun onServiceConnected() { instance = this; Updated.connected(this) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() { instance = null; super.onDestroy() }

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
    override fun onListenerConnected() { instance = this; soon() }
    override fun onListenerDisconnected() { instance = null; notices = emptyMap(); publish(emptyMap()) }
    override fun onNotificationPosted(n: StatusBarNotification?) = soon()
    override fun onNotificationRemoved(n: StatusBarNotification?) = soon()

    /**
     * Some notifications change every second, whatever app is in use, and all of them have to be fetched to count them. The main thread is
     * the one that answers the Home button, so that is not done there, and Mira only hears of it if a badge changes.
     */
    private fun soon() { worker.removeCallbacksAndMessages(null); worker.postDelayed({ recount() }, 100) }

    private fun recount() {
        val app = App.of(this)
        val ongoing = app.prefs[P.badgeOngoing]
        val active = try { activeNotifications.orEmpty() } catch (_: SecurityException) { return }
        val texts = active.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.sortedByDescending { it.postTime }.mapNotNull { n ->
            val x = n.notification.extras
            val text = listOfNotNull(x.getCharSequence(Notification.EXTRA_TITLE), x.getCharSequence(Notification.EXTRA_TEXT)).filter { it.isNotBlank() }.joinToString(": ")
            if (text.isEmpty()) null else "${n.packageName}#${app.apps.profileOf(n.user)}" to Notice(n.key, text, n.notification.contentIntent, n.notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        }.groupBy({ it.first }, { it.second })
        val ranking: RankingMap? = currentRanking // there is none once Android has let go of this service
        val counts = active.filter { n ->
            val r = Ranking()
            (ongoing || !n.isOngoing) && !(ranking?.getRanking(n.key, r) == true && !r.canShowBadge())
        }.groupBy { "${it.packageName}#${app.apps.profileOf(it.user)}" }.mapValues { (_, all) ->
            // A group summary stands in for its children, so it only counts when it has none.
            val children = all.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.ifEmpty { all.take(1) }
            val last = children.maxBy { it.postTime }
            val large = last.notification.getLargeIcon()
            Badge(children.sumOf { it.notification.number.coerceAtLeast(1) }, large ?: last.notification.smallIcon, "${last.key} ${last.postTime}", large == null)
        }
        main.post { if (instance === this) { notices = texts; if (counts != badges) publish(counts) } }
    }

    private fun publish(m: Map<String, Badge>) { badges = m; onChange?.invoke() }

    companion object {
        private val worker by lazy { android.os.Handler(android.os.HandlerThread("badges", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }.looper) }
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        var badges: Map<String, Badge> = emptyMap(); private set
        var notices: Map<String, List<Notice>> = emptyMap(); private set
        var instance: BadgeService? = null; private set
        var onChange: (() -> Unit)? = null

        /** A notification from Mira itself, to see what a badge looks like. It goes by itself after ten minutes. */
        fun test(c: Context) {
            val m = c.getSystemService(android.app.NotificationManager::class.java); val name = c.getString(R.string.test_notification)
            m.createNotificationChannel(android.app.NotificationChannel(TEST, name, android.app.NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(true) })
            val open = android.content.Intent(c, app.miralauncher.settings.SettingsActivity::class.java).putExtra(app.miralauncher.settings.SettingsActivity.EXTRA_PAGE, "badges")
            m.notify(1, Notification.Builder(c, TEST).setSmallIcon(R.drawable.ic_bell).setContentTitle(name).setContentText(c.getString(R.string.test_notification_text)).setAutoCancel(true).setTimeoutAfter(10 * 60_000L)
                .setContentIntent(android.app.PendingIntent.getActivity(c, 0, open, android.app.PendingIntent.FLAG_IMMUTABLE)).build())
        }
        private const val TEST = "test"

        fun enabled(c: Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    }
}
