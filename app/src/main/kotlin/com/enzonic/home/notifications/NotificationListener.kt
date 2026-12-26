package com.enzonic.home.notifications

import android.app.Notification
import android.content.ComponentName
import android.media.session.MediaSession
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.graph

/** Android starts this once the user allows notification access. */
class NotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        graph.digest.attach(this)
        graph.notifications.connect(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        // Another app wrote this. Reading it must never crash Home; one that can't be read is simply not held.
        if (sbn != null) runCatching { graph.digest.posted(this, sbn, rankingMap) }
            .onFailure { Log.w("Notifications", "Could not check a notification: ${it.javaClass.simpleName}") }
        graph.notifications.refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = graph.notifications.refresh()

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = graph.notifications.refresh()

    override fun onListenerDisconnected() {
        graph.digest.detach(this)
        graph.notifications.disconnect(this)
        // Fails when access was taken away, which is fine.
        runCatching { requestRebind(ComponentName(this, NotificationListener::class.java)) }
    }

    override fun onDestroy() {
        graph.digest.detach(this)
        graph.notifications.disconnect(this)
        super.onDestroy()
    }

    /** Everything on the shade right now. Talks to the system, so call it off the main thread. */
    internal fun read(): List<Notice> = notices(activeNotifications)

    /**
     * What is asleep, snoozed by anyone. The private space is left out whole: a list of what is waiting must not tell
     * what is in there. Call off the main thread.
     */
    internal fun readSnoozed(): List<Notice> =
        notices(snoozedNotifications).filterNot { graph.apps.inPrivateSpace(it.pkg.user) }

    private fun notices(from: Array<StatusBarNotification>?): List<Notice> {
        if (from == null) return emptyList()
        val rankings = runCatching { currentRanking }.getOrNull()
        val ranking = Ranking()
        return from.mapNotNull { sbn ->
            runCatching {
                val ranked = rankings?.getRanking(sbn.key, ranking) == true
                notice(sbn, if (ranked) ranking else null)
            }.getOrNull()
        }
    }

    private fun notice(sbn: StatusBarNotification, ranking: Ranking?): Notice {
        val n = sbn.notification
        val extras = n.extras
        val pkg = PackageKey(sbn.packageName, graph.apps.serial(sbn.user))
        fun text(vararg keys: String) =
            keys.firstNotNullOfOrNull { extras.getCharSequence(it)?.toString()?.takeIf(String::isNotBlank) }.orEmpty()

        @Suppress("DEPRECATION")
        val session = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        return Notice(
            key = sbn.key,
            pkg = pkg,
            appName = graph.notifications.appName(pkg),
            title = text(Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG),
            text = text(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT),
            time = n.`when`.takeIf { it > 0 } ?: sbn.postTime,
            posted = sbn.postTime,
            group = sbn.groupKey,
            isGroupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = sbn.isOngoing,
            isClearable = sbn.isClearable,
            actions = n.actions.orEmpty().mapNotNull { action ->
                val title = action.title?.toString()
                if (title.isNullOrBlank() || action.actionIntent == null) return@mapNotNull null
                NoticeAction(title, action.actionIntent, action.remoteInputs?.firstOrNull { it.allowFreeFormInput })
            },
            content = n.contentIntent,
            autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
            largeIcon = n.getLargeIcon(),
            canShowBadge = ranking?.canShowBadge() ?: true,
            importance = ranking?.importance ?: 3,
            number = n.number,
            media = session,
        )
    }
}
