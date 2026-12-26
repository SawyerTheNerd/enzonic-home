package com.enzonic.home.ui.home

import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.enzonic.home.Graph
import com.enzonic.home.apps.Links
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Item
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.ShortcutItem

/** Takes a shortcut another app asks to pin and gives the item that shows it, or null when it is no longer offered. */
fun acceptShortcut(graph: Graph, request: LauncherApps.PinItemRequest): ShortcutItem? = runCatching {
    val info = request.shortcutInfo?.takeIf { request.isValid }
    if (info == null || graph.apps.inPrivateSpace(info.userHandle) || !request.accept()) return@runCatching null
    ShortcutItem(
        pkg = info.`package`,
        shortcutId = info.id,
        user = graph.apps.serial(info.userHandle),
        label = (info.shortLabel ?: info.longLabel)?.toString().orEmpty(),
    )
}.getOrNull()

/**
 * Shortcuts that apps make when asked: a chat, a playlist, a route. The app shows its own screen and hands the result back.
 * Must be created while the activity is being created, so a result that arrives after a restart still lands.
 */
class ShortcutMaker(private val state: HomeState) {
    private val launcherApps = state.activity.getSystemService(LauncherApps::class.java)
    private val launcher = state.activity.activityResultRegistry.register(KEY, ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.let(::take)
    }

    /** Every app that can make a shortcut, except hidden ones and the private space. Reads other apps, so call it off the main thread. */
    fun offers(): List<LauncherActivityInfo> {
        val hidden = state.graph.focus.config.value.hidden.map { it.pkg to it.user }.toSet()
        // One profile at a time: a paused work profile must not empty the whole list.
        return runCatching { launcherApps.profiles.filterNot(state.graph.apps::inPrivateSpace) }.getOrDefault(emptyList()).flatMap { user ->
            runCatching {
                val serial = state.graph.apps.serial(user)
                launcherApps.getShortcutConfigActivityList(null, user).filter { (it.componentName.packageName to serial) !in hidden }
            }.getOrDefault(emptyList())
        }.sortedBy { it.label.toString().lowercase() }
    }

    /** Opens the app's own screen for making a shortcut, after the same checks as opening the app. */
    fun make(info: LauncherActivityInfo) {
        val pkg = info.componentName.packageName
        val user = state.graph.apps.serial(info.user)
        val bare = AppKey(pkg, "", user)
        val owner = state.graph.focus.config.value.locked.firstOrNull { it.pkg == pkg && it.user == user }
            ?: state.graph.apps.findSamePackage(bare)?.key ?: bare
        state.gated(owner) {
            // Kept outside this object, which is replaced when the activity restarts.
            asked = Asked(pkg, user, info.label.toString())
            val opened = runCatching {
                val sender = launcherApps.getShortcutConfigActivityIntent(info)!!
                launcher.launch(IntentSenderRequest.Builder(sender).build())
            }.isSuccess
            if (!opened) state.show(Snack("That app didn't open. Make Home your default home app and try again"))
        }
    }

    private fun take(data: Intent) {
        val request = runCatching { launcherApps.getPinItemRequest(data) }.getOrNull()
        val item = if (request != null) acceptShortcut(state.graph, request) else fromIntent(data)
        if (item == null) state.show(Snack("Home can't add this shortcut")) else add(item)
    }

    private fun add(item: Item) {
        state.edit { LayoutOps.add(it, item, fromPage = state.page) }
        state.show(Snack("Added to home"))
    }

    /** The old way: the app hands over a name and an intent. Those only work for the owner's own apps. */
    @Suppress("DEPRECATION")
    private fun fromIntent(data: Intent): LinkItem? {
        val from = asked ?: return null
        if (from.user != state.graph.apps.serial(Process.myUserHandle())) return null
        val intent = runCatching { data.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT) }.getOrNull() ?: return null
        val uri = Links.encode(state.activity, intent) ?: return null
        val name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)?.take(40)?.ifBlank { null } ?: from.label
        return LinkItem(pkg = from.pkg, user = from.user, label = name, uri = uri)
    }

    private class Asked(val pkg: String, val user: Long, val label: String)

    private companion object {
        const val KEY = "com.enzonic.home.create-shortcut"
        var asked: Asked? = null
    }
}
