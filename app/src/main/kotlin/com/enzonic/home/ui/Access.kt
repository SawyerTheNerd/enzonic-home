package com.enzonic.home.ui

import android.app.AppOpsManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import com.enzonic.home.apps.ScreenControl
import com.enzonic.home.notifications.NotificationListener

/** Something the user can allow. [ask] opens the question, or the system page when Android won't ask again. */
class Access(val granted: Boolean, val ask: () -> Unit)

/** A runtime permission such as the calendar. Follows changes made in system settings. */
@Composable
fun rememberPermission(permission: String): Access {
    val context = LocalContext.current
    var granted by remember(permission) { mutableStateOf(context.has(permission)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = context.has(permission) }
    // After two refusals Android says "no" at once, without asking. Only then is the settings page the way in.
    var asked by remember { mutableLongStateOf(0L) }
    // The clock can miss a slow phone, so a refusal is remembered too.
    var refused by rememberSaveable(permission) { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        refused = !ok
        if (!ok && SystemClock.elapsedRealtime() - asked < SILENT_ANSWER_MS) context.openAppDetails()
    }
    return Access(granted) {
        val activity = context.activity()
        if (refused && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
            context.openAppDetails()
        } else {
            asked = SystemClock.elapsedRealtime()
            launcher.launch(permission)
        }
    }
}

/** Quicker than anyone can read and answer a prompt. */
private const val SILENT_ANSWER_MS = 600L

private const val SERVICE_START_MS = 1_000L

/**
 * Access given on a system settings page, such as usage access. [check] is asked again each time Home returns.
 * [fallback] is for phones that lack [page].
 */
@Composable
fun rememberSpecialAccess(page: Intent, fallback: Intent? = null, check: () -> Boolean): Access {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(check()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    var returns by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = check()
        returns++
    }
    LaunchedEffect(returns) {
        if (returns == 0) return@LaunchedEffect
        // A service that was just switched on can start a moment after Home is back.
        delay(SERVICE_START_MS)
        granted = check()
        // From Android 13 an app installed from a file is refused these until the user lifts that in its app info.
        if (asked) blocked = !granted && Build.VERSION.SDK_INT >= 33
        asked = false
    }
    if (blocked && !granted) {
        AlertDialog(
            onDismissRequest = { blocked = false },
            title = { Text("Still off") },
            text = {
                Text(
                    "If Android said this setting is restricted, open app info, tap the menu at the top right, " +
                        "choose Allow restricted settings and try again.",
                )
            },
            confirmButton = {
                TextButton({
                    blocked = false
                    context.openAppDetails()
                }) { Text("App info") }
            },
            dismissButton = { TextButton({ blocked = false }) { Text("Not now") } },
        )
    }
    return Access(granted) {
        asked = context.open(page) || (fallback != null && context.open(fallback)) ||
            context.open(Intent(Settings.ACTION_SETTINGS))
    }
}

fun Context.has(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Starts an activity. False when nothing on this phone can handle it. */
fun Context.open(intent: Intent): Boolean = runCatching {
    startActivity(if (activity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else intent)
}.isSuccess

/** Opens a web page. Only http and https, so a feed or note can't start something else. */
fun Context.openWeb(url: String): Boolean {
    val uri = Uri.parse(url)
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return false
    return open(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
}

fun Context.openAppDetails() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

fun Context.activity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

/** Whether Home is the phone's home app. [Access.ask] opens Android's own question. */
@Composable
fun rememberHomeRole(): Access {
    val context = LocalContext.current
    val roles = remember { context.getSystemService(RoleManager::class.java) }
    fun held() = roles?.isRoleHeld(RoleManager.ROLE_HOME) == true
    var granted by remember { mutableStateOf(held()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = held() }
    val asked = remember { longArrayOf(0) }
    var refused by rememberSaveable { mutableStateOf(false) }
    fun settings() {
        if (!context.open(Intent(Settings.ACTION_HOME_SETTINGS)) &&
            !context.open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        ) {
            context.open(Intent(Settings.ACTION_SETTINGS))
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        granted = held()
        refused = !granted
        // Android closes the question at once when it was turned down before. Its settings page always works.
        if (!granted && SystemClock.elapsedRealtime() - asked[0] < 500) settings()
    }
    return Access(granted) {
        asked[0] = SystemClock.elapsedRealtime()
        val question = roles?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }?.createRequestRoleIntent(RoleManager.ROLE_HOME)
        if (refused || question == null || runCatching { launcher.launch(question) }.isFailure) settings()
    }
}

/** Needed for badges, the notification centre and media controls. */
@Composable
fun rememberNotificationAccess(): Access {
    val context = LocalContext.current
    val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    return rememberSpecialAccess(notificationAccessPage(context), list) { context.hasNotificationAccess() }
}

/** Needed to lock the screen and open recent apps. The running service is the surest sign that it is on. */
@Composable
fun rememberScreenControl(): Access {
    val context = LocalContext.current
    return rememberSpecialAccess(ScreenControl.settings(context)) { ScreenControl.isOn }
}

/** Needed for screen time and app limits. */
@Composable
fun rememberUsageAccess(): Access {
    val context = LocalContext.current
    return rememberSpecialAccess(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) { context.hasUsageAccess() }
}

private fun notificationAccessPage(context: Context): Intent {
    val name = ComponentName(context, NotificationListener::class.java).flattenToString()
    return if (Build.VERSION.SDK_INT >= 30) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, name)
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}

fun Context.hasNotificationAccess() = packageName in NotificationManagerCompat.getEnabledListenerPackages(this)

fun Context.hasUsageAccess(): Boolean {
    val ops = getSystemService(AppOpsManager::class.java) ?: return false
    @Suppress("DEPRECATION")
    return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
}
