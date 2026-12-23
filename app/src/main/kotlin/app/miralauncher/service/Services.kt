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
import app.miralauncher.model.P

/** Performs system actions that only an accessibility service may. It receives and reads no events. */
class ActionService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() { instance = null; super.onDestroy() }

    companion object {
        var instance: ActionService? = null; private set
    }
}

class Badge(val count: Int, val icon: Icon?)

/** One notification, for the long-press menu. */
class Notice(val key: String, val text: String, val open: android.app.PendingIntent?, val leaves: Boolean)

/** Counts notifications per app and keeps their text for menus while they last. Nothing about them is stored or leaves this process. */
class BadgeService : NotificationListenerService() {
    override fun onListenerConnected() { instance = this; recount() }
    override fun onListenerDisconnected() { instance = null; notices = emptyMap(); publish(emptyMap()) }
    override fun onNotificationPosted(n: StatusBarNotification?) = recount()
    override fun onNotificationRemoved(n: StatusBarNotification?) = recount()

    private fun recount() {
        val app = App.of(this)
        val ongoing = app.prefs[P.badgeOngoing]
        val active = try { activeNotifications.orEmpty() } catch (_: SecurityException) { return }
        notices = active.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.sortedByDescending { it.postTime }.mapNotNull { n ->
            val x = n.notification.extras
            val text = listOfNotNull(x.getCharSequence(Notification.EXTRA_TITLE), x.getCharSequence(Notification.EXTRA_TEXT)).filter { it.isNotBlank() }.joinToString(": ")
            if (text.isEmpty()) null else "${n.packageName}#${app.apps.profileOf(n.user)}" to Notice(n.key, text, n.notification.contentIntent, n.notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        }.groupBy({ it.first }, { it.second })
        val ranking = currentRanking
        publish(active.filter { n ->
            val r = Ranking()
            (ongoing || !n.isOngoing) && !(ranking.getRanking(n.key, r) && !r.canShowBadge())
        }.groupBy { "${it.packageName}#${app.apps.profileOf(it.user)}" }.mapValues { (_, all) ->
            // A group summary stands in for its children, so it only counts when it has none.
            val children = all.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.ifEmpty { all.take(1) }
            Badge(children.sumOf { it.notification.number.coerceAtLeast(1) }, children.maxBy { it.postTime }.notification.run { getLargeIcon() ?: smallIcon })
        })
    }

    private fun publish(m: Map<String, Badge>) { badges = m; onChange?.invoke() }

    companion object {
        var badges: Map<String, Badge> = emptyMap(); private set
        var notices: Map<String, List<Notice>> = emptyMap(); private set
        var instance: BadgeService? = null; private set
        var onChange: (() -> Unit)? = null

        fun enabled(c: Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    }
}
