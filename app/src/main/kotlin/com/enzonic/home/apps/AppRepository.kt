package com.enzonic.home.apps

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.LauncherUserInfo
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.enzonic.home.data.Store
import com.enzonic.home.graph
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.ShortcutItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.text.Collator

class AppInfo(
    val key: AppKey,
    /** The owner's name for the app when they gave it one. */
    val label: String,
    val user: UserHandle,
    /** In a work profile. */
    val isWork: Boolean,
    val isSystem: Boolean,
    /** A paused work profile or an app Android has suspended. */
    val isPaused: Boolean,
    val firstInstalled: Long,
    val category: Int,
    val activity: LauncherActivityInfo,
    /** The name the app gives itself. */
    val originalLabel: String = label,
    /** In Android's private space. Such apps are only in the list while the space is unlocked. */
    val isPrivate: Boolean = false,
) {
    /** The app's own name when the owner gave it another, else null. */
    val original: String? get() = originalLabel.takeIf { it != label }
}

/** Android's private space, when there is one and Home may see it. [concealed]: the user asked Android to hide it while locked. */
data class PrivateSpace(val user: UserHandle, val locked: Boolean, val concealed: Boolean = false)

data class PackageKey(val pkg: String, val user: Long)

/** The launchable apps on this phone, kept current as apps come and go, plus the ways to open them. */
class AppRepository(private val context: Context, scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val reload = Channel<Unit>(Channel.CONFLATED)

    /** See [keptNames]. Left out of backups: profile numbers mean nothing on another phone. */
    private val names = Store(
        File(context.noBackupFilesDir, "app-names.json"),
        MapSerializer(String.serializer(), String.serializer()),
        emptyMap(),
        scope,
    )

    private val _apps = MutableStateFlow<List<AppInfo>?>(null)

    /** Null until the first load finishes. Sorted by label. Apps in the private space are never in it: see [privateApps]. */
    val apps: StateFlow<List<AppInfo>?> = _apps.asStateFlow()

    private val _privateApps = MutableStateFlow<List<AppInfo>>(emptyList())

    /** What is in the private space while it is unlocked. Only its own tab in all apps shows these. */
    val privateApps: StateFlow<List<AppInfo>> = _privateApps.asStateFlow()

    private val _privateSpace = MutableStateFlow<PrivateSpace?>(null)

    /** Null on phones without a private space, before Android 15, or while Home isn't allowed to see it. */
    val privateSpace: StateFlow<PrivateSpace?> = _privateSpace.asStateFlow()

    private val _removed = MutableSharedFlow<PackageKey>(extraBufferCapacity = 64)
    val removed: SharedFlow<PackageKey> = _removed.asSharedFlow()

    /** Packages whose icon or shortcuts may have changed. */
    private val _changed = MutableSharedFlow<PackageKey>(extraBufferCapacity = 64)
    val changed: SharedFlow<PackageKey> = _changed.asSharedFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(pkg: String, user: UserHandle) {
            names.update { withoutNames(it, pkg, serial(user)) }
            _removed.tryEmit(PackageKey(pkg, serial(user)))
            touch(pkg, user)
        }

        override fun onPackageAdded(pkg: String, user: UserHandle) = touch(pkg, user)
        override fun onPackageChanged(pkg: String, user: UserHandle) = touch(pkg, user)
        override fun onPackagesAvailable(pkgs: Array<String>, user: UserHandle, replacing: Boolean) = pkgs.forEach { touch(it, user) }
        override fun onPackagesUnavailable(pkgs: Array<String>, user: UserHandle, replacing: Boolean) = pkgs.forEach { touch(it, user) }
        override fun onPackagesSuspended(pkgs: Array<String>, user: UserHandle) = pkgs.forEach { touch(it, user) }
        override fun onPackagesUnsuspended(pkgs: Array<String>, user: UserHandle) = pkgs.forEach { touch(it, user) }
        override fun onShortcutsChanged(pkg: String, shortcuts: List<ShortcutInfo>, user: UserHandle) {
            _changed.tryEmit(PackageKey(pkg, serial(user)))
        }
    }

    init {
        val thread = HandlerThread("launcher-apps").apply { start() }
        launcherApps.registerCallback(callback, Handler(thread.looper))
        scope.launch(Dispatchers.IO) {
            reload.send(Unit)
            for (request in reload) {
                // A profile or app can vanish halfway through. Home keeps the list it had rather than crash.
                val found = try {
                    load()
                } catch (e: RuntimeException) {
                    Log.w("AppRepository", "Could not list apps", e)
                    null
                }
                if (found != null) {
                    val (secret, others) = found.partition { it.isPrivate }
                    _privateApps.value = secret
                    // Before the list, so what redraws for it finds the names. Private apps are never written down.
                    names.update { kept -> keptNames(kept, others.map { it.key to it.originalLabel }) }
                    _apps.value = others
                } else if (_apps.value == null) {
                    delay(2000)
                    reload.trySend(Unit)
                }
            }
        }
        // Read the graph from a coroutine only: it is still being built while this runs.
        scope.launch {
            context.graph.appStyles.state
                .map { styles -> styles.entries.mapValues { it.value.name }.filterValues { it != null } }
                .distinctUntilChanged()
                .drop(1)
                .collect { refresh() }
        }
        watchProfiles()
    }

    /** Locking, unlocking, adding and removing a profile is not something the package callback reports. */
    private fun watchProfiles() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            if (Build.VERSION.SDK_INT >= 35) {
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /**
     * Android only says what kind of profile another user is from version 15. Before that, every other profile Home can
     * see counts as a work profile.
     */
    private fun userType(user: UserHandle): String? =
        if (Build.VERSION.SDK_INT >= 35) runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull() else null

    /**
     * Nothing in the private space may be put on the home screen: it would show there while the space is locked, and in
     * a synced layout. Every list that offers something to add, and everything that adds it, asks this first.
     */
    fun inPrivateSpace(user: UserHandle): Boolean = userType(user) == UserManager.USER_TYPE_PROFILE_PRIVATE

    fun inPrivateSpace(serial: Long): Boolean = runCatching { inPrivateSpace(handle(serial)) }.getOrDefault(false)

    private fun concealsWhenLocked(user: UserHandle): Boolean = Build.VERSION.SDK_INT >= 36 && runCatching {
        launcherApps.getLauncherUserInfo(user)?.userConfig?.getBoolean(LauncherUserInfo.PRIVATE_SPACE_ENTRYPOINT_HIDDEN)
    }.getOrNull() == true

    /** Asks Android to lock or unlock the private space. Unlocking makes Android ask who it is. */
    fun setPrivateSpaceLocked(locked: Boolean): Boolean {
        val space = _privateSpace.value ?: return false
        return attempt(if (locked) "lock the private space" else "unlock the private space") {
            users.requestQuietModeEnabled(locked, space.user)
        }
    }

    /** Reload after something Android doesn't tell the callback about, such as a language or work profile change. */
    fun refresh() {
        reload.trySend(Unit)
    }

    private fun touch(pkg: String, user: UserHandle) {
        _changed.tryEmit(PackageKey(pkg, serial(user)))
        refresh()
    }

    private fun load(): List<AppInfo> {
        val collator = Collator.getInstance()
        val styles = context.graph.appStyles.state.value.entries
        var space: PrivateSpace? = null
        val found = launcherApps.profiles.flatMap { user ->
            val serial = serial(user)
            val quiet = runCatching { users.isQuietModeEnabled(user) }.getOrDefault(false)
            val type = userType(user)
            val private = type == UserManager.USER_TYPE_PROFILE_PRIVATE
            if (private) space = PrivateSpace(user, quiet, quiet && concealsWhenLocked(user))
            val work = if (type == null) user != Process.myUserHandle() else type == UserManager.USER_TYPE_PROFILE_MANAGED
            // A locked private space gives nothing away, not even which apps are in it.
            val activities = if (private && quiet) {
                emptyList<LauncherActivityInfo>()
            } else {
                runCatching { launcherApps.getActivityList(null, user) }.getOrDefault(emptyList())
            }
            activities
                .filter { it.componentName.packageName != context.packageName }
                .mapNotNull {
                    // One app that can't be read, say because it is being removed, is left out on its own.
                    runCatching {
                        val flags = it.applicationInfo.flags
                        val key = AppKey(it.componentName.packageName, it.componentName.className, serial)
                        val original = it.label?.toString()?.trim().takeUnless(String?::isNullOrEmpty) ?: it.componentName.packageName
                        AppInfo(
                            key = key,
                            label = styles[key.toString()]?.name ?: original,
                            user = user,
                            isWork = work,
                            isSystem = flags and ApplicationInfo.FLAG_SYSTEM != 0,
                            isPaused = quiet || flags and ApplicationInfo.FLAG_SUSPENDED != 0,
                            firstInstalled = it.firstInstallTime,
                            category = it.applicationInfo.category,
                            activity = it,
                            originalLabel = original,
                            isPrivate = private,
                        )
                    }.getOrNull()
                }
        }
        _privateSpace.value = space
        // Lists are keyed by app, so the same one twice would crash them.
        return found.distinctBy { it.key }.sortedWith { a, b -> collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.key.user.compareTo(b.key.user) }
    }

    fun find(key: AppKey): AppInfo? =
        apps.value?.firstOrNull { it.key == key } ?: privateApps.value.firstOrNull { it.key == key }

    /**
     * What to call an app that isn't in the list, because it is disabled, has no launcher entry just now or the list
     * is still loading. Null if Home never saw it.
     */
    fun lastLabel(key: AppKey): String? =
        context.graph.appStyles.state.value.entries[key.toString()]?.name ?: lastName(names.value, key)

    /** Finds an app after an update renamed its launcher activity. */
    fun findSamePackage(key: AppKey): AppInfo? =
        find(key) ?: apps.value?.firstOrNull { it.key.pkg == key.pkg && it.key.user == key.user }

    fun serial(user: UserHandle): Long = users.getSerialNumberForUser(user)

    /** Throws for a profile that is gone, so that a work app is never taken for the personal one. */
    private fun handle(serial: Long): UserHandle = users.getUserForSerialNumber(serial)
        // 0 is what an item carries when no profile was ever recorded for it.
        ?: if (serial == 0L) Process.myUserHandle() else error("No profile $serial")

    /**
     * Opens an app straight away. UI code should go through [com.enzonic.home.ui.home.HomeState.open],
     * which applies locks, limits and focus modes first.
     */
    fun launch(key: AppKey, bounds: Rect? = null, options: Bundle? = null): Boolean = attempt("open $key") {
        launcherApps.startMainActivity(ComponentName(key.pkg, key.cls), handle(key.user), bounds, options ?: options())
    }

    fun openDetails(key: AppKey): Boolean = attempt("show details of $key") {
        launcherApps.startAppDetailsActivity(ComponentName(key.pkg, key.cls), handle(key.user), null, options())
    }

    fun uninstall(key: AppKey): Boolean = attempt("uninstall $key") {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", key.pkg, null))
                .putExtra(Intent.EXTRA_USER, handle(key.user))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** The app's long-press shortcuts. Android only allows this while Home is the default home app. */
    fun shortcuts(key: AppKey): List<ShortcutInfo> = query(key.pkg, key.user) {
        setActivity(ComponentName(key.pkg, key.cls))
        setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
        )
    }.filter { it.isEnabled }.sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))

    /** Every published shortcut on the phone, for search. */
    fun allShortcuts(): List<ShortcutInfo> = runCatching { launcherApps.profiles.filterNot(::inPrivateSpace) }.getOrDefault(emptyList())
        // The private space keeps to its own tab.
        .filter { userType(it) != UserManager.USER_TYPE_PROFILE_PRIVATE }
        .flatMap { user ->
            query(null, serial(user)) {
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
                )
            }
        }
        .filter { it.isEnabled }

    fun pinned(item: ShortcutItem): ShortcutInfo? = query(item.pkg, item.user) {
        setShortcutIds(listOf(item.shortcutId))
        setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
    }.firstOrNull()

    private fun query(pkg: String?, user: Long, build: LauncherApps.ShortcutQuery.() -> Unit): List<ShortcutInfo> {
        if (!canUseShortcuts()) return emptyList()
        val query = LauncherApps.ShortcutQuery().apply { if (pkg != null) setPackage(pkg) }.apply(build)
        return runCatching { launcherApps.getShortcuts(query, handle(user)) }.getOrNull().orEmpty()
    }

    fun canUseShortcuts(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    fun launchShortcut(pkg: String, id: String, user: Long, bounds: Rect? = null, options: Bundle? = null): Boolean =
        attempt("open shortcut $id") { launcherApps.startShortcut(pkg, id, bounds, options ?: options(), handle(user)) }

    /** Tells Android exactly which shortcuts of [pkg] Home still holds, so it keeps those and drops the rest. */
    fun setPinned(pkg: String, user: Long, ids: List<String>) {
        if (canUseShortcuts()) attempt("pin shortcuts of $pkg") { launcherApps.pinShortcuts(pkg, ids, handle(user)) }
    }

    fun shortcutIcon(info: ShortcutInfo, density: Int) = runCatching { launcherApps.getShortcutIconDrawable(info, density) }.getOrNull()

    private fun options() = ActivityOptions.makeBasic().toBundle()

    private inline fun attempt(what: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: RuntimeException) {
        // ActivityNotFound, Security and IllegalState exceptions: the app went away or the profile is locked.
        Log.w("AppRepository", "Could not $what", e)
        false
    }
}
