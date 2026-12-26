package com.enzonic.home.focus

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.enzonic.home.Graph
import com.enzonic.home.R
import com.enzonic.home.graph
import com.enzonic.home.settings.SettingsActivity
import com.enzonic.home.ui.hasUsageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.time.ZonedDateTime

@Serializable
data class BreakPrefs(val enabled: Boolean = false, val minutes: Int = 30)

/** When the last stretch that got a reminder began, so each gets one, also after Home restarts. */
@Serializable
data class BreakLog(val reminded: Long = 0)

/** One app in front, without leaving it, since [start]. */
data class Stretch(val pkg: String, val start: Long)

/** Remind about [remind] now, if set, and look again at [checkAt]. */
data class BreakStep(val remind: Stretch?, val checkAt: Long)

object BreakRules {
    val MINUTES = listOf(15, 30, 45, 60)

    /** How soon to look again when a call or a focus mode held a reminder back. */
    const val RETRY = 5 * 60_000L

    /** The app in front at [now], or null between apps and with the screen off. [events] are in time order. */
    fun currentStretch(events: List<UsageEvent>, now: Long): Stretch? {
        var pkg: String? = null
        var start = 0L
        val screens = mutableSetOf<String>()
        for (e in events) {
            if (e.time > now) break
            when (e.kind) {
                UsageKind.RESUMED -> {
                    if (e.pkg != pkg) {
                        pkg = e.pkg
                        start = e.time
                        screens.clear()
                    }
                    screens += e.cls
                }
                // "Stopped" can arrive after the same screen is back, so only "paused" counts.
                UsageKind.PAUSED -> if (e.pkg == pkg) screens -= e.cls
                UsageKind.STOPPED -> Unit
                UsageKind.SCREEN_OFF, UsageKind.STARTUP -> {
                    pkg = null
                    screens.clear()
                }
            }
        }
        return pkg?.takeIf { screens.isNotEmpty() }?.let { Stretch(it, start) }
    }

    /** [excluded] apps never count; [blocked] is a call or a focus mode. A new stretch is never due before now plus the limit. */
    fun step(stretch: Stretch?, now: Long, minutes: Int, reminded: Long, excluded: Boolean, blocked: Boolean): BreakStep {
        val limit = minutes * 60_000L
        if (stretch == null || excluded || stretch.start == reminded) return BreakStep(null, now + limit)
        val due = stretch.start + limit
        return when {
            now < due -> BreakStep(null, due)
            blocked -> BreakStep(null, now + RETRY)
            else -> BreakStep(stretch, now + limit)
        }
    }
}

/** Looks further back than the longest limit, so a long stretch keeps the same start. */
private const val LOOK_BACK = 12 * 60 * 60_000L

/** Android may move a check by this much. */
private const val WINDOW = 10 * 60_000L

private const val CHANNEL = "breaks"
private const val NOTIFICATION = 4101

/**
 * Reminds the owner after a long stretch in one app. Reads usage events when an inexact alarm fires, which waits
 * for the screen to be on and needs no service.
 */
class Breaks(private val graph: Graph) {
    private val prefs = graph.store("breaks", BreakPrefs.serializer(), BreakPrefs())
    private val log = graph.store("breaks-last", BreakLog.serializer(), BreakLog())
    val state: StateFlow<BreakPrefs> = prefs.state
    private val checking = Mutex()

    fun update(change: (BreakPrefs) -> BreakPrefs) {
        prefs.update(change)
        start()
    }

    /** Checks now and sets the next alarm. Safe to call often. */
    fun start() {
        graph.scope.launch { check() }
    }

    internal suspend fun check() = checking.withLock {
        withContext(Dispatchers.IO) {
            runCatching { look() }.onFailure { Log.w("Breaks", "Could not check for a break: ${it.javaClass.simpleName}") }
        }
        Unit
    }

    private fun look() {
        val context = graph.app
        val alarms = context.getSystemService(AlarmManager::class.java)
        val settings = prefs.value
        if (!settings.enabled) {
            alarms.cancel(alarm())
            return
        }
        // Without access there is nothing to read; the next start tries again.
        if (!context.hasUsageAccess()) return
        val now = System.currentTimeMillis()
        val stretch = BreakRules.currentStretch(context.usageEvents(now - LOOK_BACK, now), now)
        val exempt = graph.focus.exempt.value.orEmpty() + context.packageName + "com.android.settings"
        val step = BreakRules.step(
            stretch, now, settings.minutes, log.value.reminded,
            excluded = stretch != null && (stretch.pkg in exempt || context.packageManager.getLaunchIntentForPackage(stretch.pkg) == null),
            blocked = activeMode(graph.focus.config.value, ZonedDateTime.now()) != null ||
                context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL,
        )
        val remind = step.remind
        if (remind != null && remind(remind, now)) log.update { BreakLog(remind.start) }
        alarms.setWindow(AlarmManager.RTC, step.checkAt, WINDOW, alarm())
    }

    /** False when Android would not show it, so it can be tried again. */
    private fun remind(stretch: Stretch, now: Long): Boolean {
        val context = graph.app
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Break reminders", NotificationManager.IMPORTANCE_LOW))
        val minutes = (now - stretch.start) / 60_000
        val open = PendingIntent.getActivity(
            context,
            0,
            // Cleared to the top: settings left open on another page would otherwise just come forward as it was.
            Intent(context, SettingsActivity::class.java)
                .putExtra(SettingsActivity.PAGE, "attention")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_mono)
            .setContentTitle("Time for a break")
            .setContentText("You have been in ${name(stretch.pkg)} for $minutes minutes")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify(NOTIFICATION, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    /** Hidden and locked apps are not named. */
    private fun name(pkg: String): String {
        val config = graph.focus.config.value
        val user = graph.apps.serial(Process.myUserHandle())
        if ((config.hidden + config.locked).any { it.pkg == pkg && it.user == user }) return "one app"
        val manager = graph.app.packageManager
        return runCatching { manager.getApplicationLabel(manager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("one app")
    }

    private fun alarm(): PendingIntent = PendingIntent.getBroadcast(
        graph.app,
        0,
        Intent(graph.app, BreakReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** The break alarm. It must be declared in the manifest, or the alarm reaches nothing. */
class BreakReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = context.graph
        val pending = goAsync()
        graph.scope.launch {
            try {
                graph.breaks.check()
            } finally {
                pending.finish()
            }
        }
    }
}
