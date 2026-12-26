package com.enzonic.home.notifications

import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import com.enzonic.home.apps.PackageKey

/** A button on a notification. [reply] is set when it takes typed text. */
data class NoticeAction(val title: String, val intent: PendingIntent?, val reply: RemoteInput? = null)

/** One notification as Home sees it. It lives in memory only: never save or log one. */
data class Notice(
    val key: String,
    val pkg: PackageKey,
    val appName: String,
    val title: String,
    val text: String,
    val time: Long,
    val group: String,
    val isGroupSummary: Boolean = false,
    val isOngoing: Boolean = false,
    val isClearable: Boolean = true,
    val actions: List<NoticeAction> = emptyList(),
    val content: PendingIntent? = null,
    val autoCancel: Boolean = false,
    val largeIcon: Icon? = null,
    val canShowBadge: Boolean = true,
    val importance: Int = 3,
    val number: Int = 0,
    /** Set on a player's own notification. */
    val media: MediaSession.Token? = null,
    /** The app is locked, so nothing it wrote is kept here. */
    val masked: Boolean = false,
    /** When it was last posted or changed, unlike [time], which the app picks. */
    val posted: Long = 0,
) {
    val hasReply: Boolean get() = actions.any { it.reply != null }
}
