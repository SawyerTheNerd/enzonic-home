package com.enzonic.home.notifications

import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log

/**
 * Fires a notification's intent. Home is in front when the user taps, so it lends the app the right
 * to open a screen. False when the app has withdrawn the intent.
 */
fun PendingIntent.sendFrom(context: Context, fill: Intent? = null): Boolean = try {
    val options = ActivityOptions.makeBasic()
    if (Build.VERSION.SDK_INT >= 36) {
        options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
    } else if (Build.VERSION.SDK_INT >= 34) {
        @Suppress("DEPRECATION")
        options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
    }
    send(context, 0, fill, null, null, null, options.toBundle())
    true
} catch (e: PendingIntent.CanceledException) {
    false
} catch (e: RuntimeException) {
    Log.w("Notifications", "Could not send: ${e.javaClass.simpleName}")
    false
}

/** Sends [text] back through a notification's reply action. */
fun NoticeAction.sendReply(context: Context, text: String): Boolean {
    val input = reply ?: return false
    val fill = Intent()
    RemoteInput.addResultsToIntent(arrayOf(input), fill, Bundle().apply { putCharSequence(input.resultKey, text) })
    RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
    return intent?.sendFrom(context, fill) == true
}
