package com.enzonic.home.apps

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.enzonic.home.model.LinkItem

/** Shortcuts another app made by handing over an intent, the way launchers have worked since Android 1. */
object Links {
    /** The stored form of an app's intent, or null for one Home must not run on its behalf. */
    fun encode(context: Context, intent: Intent): String? {
        val safe = clean(context, intent) ?: return null
        return safe.toUri(Intent.URI_INTENT_SCHEME).takeIf { it.length <= MAX }
    }

    fun open(activity: Activity, item: LinkItem, options: Bundle? = null): Boolean = runCatching {
        activity.startActivity(clean(activity, Intent.parseUri(item.uri!!, Intent.URI_INTENT_SCHEME))!!, options)
    }.isSuccess

    /**
     * An intent started by Home runs with Home's rights, so it must not reach Home's own private screens, hand out files
     * Home can read, or place a call by itself.
     */
    private fun clean(context: Context, intent: Intent): Intent? {
        if (intent.component?.packageName == context.packageName || intent.`package` == context.packageName) return null
        if (intent.data?.scheme == "file" || intent.data?.authority?.startsWith(context.packageName) == true) return null
        return Intent(intent).apply {
            selector = null
            clipData = null
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            if (action == Intent.ACTION_CALL) {
                action = Intent.ACTION_DIAL
                component = null
            }
        }
    }

    fun web(address: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE)

    private const val MAX = 8_000
}
