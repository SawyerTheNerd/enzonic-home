package com.enzonic.home.ui.feed

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.enzonic.home.feed.FeedConfig
import com.enzonic.home.feed.fitCount
import com.enzonic.home.feed.usesFahrenheit
import com.enzonic.home.model.AppKey
import com.enzonic.home.ui.DialogBarIcons
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.home.backdropText
import com.enzonic.home.ui.open
import com.enzonic.home.ui.theme.LocalLook
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** True where a panel sits straight on the wallpaper. */
internal val LocalBare = compositionLocalOf { false }

/** The style as it has to be drawn here: with the wallpaper's text colour when there is no card. */
@Composable
internal fun TextStyle.onPanel(): TextStyle = if (LocalBare.current) LocalLook.current.backdropText(this) else this

/** The time now, renewed each minute and on clock changes while Home is visible. */
@Composable
internal fun rememberNow(): Long {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleStartEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                now = System.currentTimeMillis()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        now = System.currentTimeMillis()
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    return now
}

/** Runs [check] once a minute while Home is visible and [active]. [check] decides whether anything is due. */
@Composable
internal fun WhileVisible(key: Any?, active: Boolean = true, check: suspend () -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, key, active) {
        if (!active) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                check()
                delay(60_000)
            }
        }
    }
}

internal fun today(now: Long): LocalDate = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()

/** A date written the way the phone's language does it, from a skeleton such as "EEEdMMM". */
internal fun formatDate(date: LocalDate, skeleton: String): String {
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}

internal fun dayName(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> formatDate(date, "EEEdMMM")
}

/** 12 or 24 hour, as the phone is set. */
internal fun formatTime(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(Date(millis))

/** The app whose lock and focus checks apply to [intent], or null when none of the listed apps would show it. */
internal fun HomeState.ownerOf(intent: Intent): AppKey? {
    val (preferred, all) = runCatching {
        val manager = activity.packageManager
        manager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName to
            manager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
    }.getOrDefault(null to emptyList<String>())
    val apps = graph.apps.apps.value.orEmpty().filter { !it.isWork }.map { it.key }
    // Android may show a chooser; then any app in it that is held back holds back the whole opening.
    return apps.firstOrNull { it.pkg == preferred }
        ?: apps.filter { it.pkg in all }.let { found -> found.firstOrNull { graph.focus.gate(it) != null } }
}

/** Opens another app's screen through the lock and focus checks of the app that will show it. */
internal fun HomeState.openIntent(intent: Intent, failed: String) {
    val key = ownerOf(intent)
    val open = { if (!activity.open(intent)) show(Snack(failed)) }
    if (key == null) open() else gated(key, open)
}

/**
 * A short line for something with nothing to list, with what to do about it.
 * The whole of it is the button, so it still works in the smallest panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PanelNote(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val press = if (action == null) Modifier else Modifier.clickable(onClickLabel = action, role = Role.Button, onClick = onAction)
    val large = LocalDensity.current.fontScale > 1.3f
    // Two large lines have to fit one grid row, which the style's own line spacing is too wide for.
    fun TextStyle.tight() = if (large) copy(lineHeight = 1.2.em) else this
    val note = @Composable { room: Modifier ->
        Text(text, room, style = MaterialTheme.typography.bodyMedium.onPanel().tight(), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    val button = @Composable {
        if (action != null) {
            val style = MaterialTheme.typography.labelLarge.onPanel().tight()
            Text(
                action,
                style = if (LocalBare.current) {
                    style.copy(textDecoration = TextDecoration.Underline)
                } else {
                    style.copy(color = MaterialTheme.colorScheme.primary)
                },
            )
        }
    }
    val box = modifier.then(press).heightIn(min = 48.dp)
    // Large text can need more than the panel has: then the sentence is cut short, not the way on.
    if (large) {
        BoxWithConstraints(box, propagateMinConstraints = true) {
            // In a list the height has no limit, and a share of that would be next to nothing.
            val limited = constraints.hasBoundedHeight
            Column(verticalArrangement = Arrangement.Center) {
                note(if (limited) Modifier.weight(1f, fill = false) else Modifier)
                button()
            }
        }
    } else {
        FlowRow(box, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.Center) {
            note(Modifier)
            button()
        }
    }
}

/**
 * A column that leaves out what doesn't fit whole, from the end. Panels don't scroll, because that would fight
 * the gestures of Home, and measuring the real rows keeps this right at any font size.
 */
@Composable
internal fun Fit(modifier: Modifier = Modifier, centred: Boolean = false, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val measured = measurables.map { it.measure(loose) }
        // The first is always placed: something clipped says more than an empty panel.
        val shown = measured.take(fitCount(measured.map { it.height }, constraints.maxHeight).coerceAtLeast(1))
        val used = shown.sumOf { it.height }
        val height = constraints.constrainHeight(used)
        layout(constraints.constrainWidth(shown.maxOfOrNull { it.width } ?: 0), height) {
            var y = if (centred) ((height - used) / 2).coerceAtLeast(0) else 0
            shown.forEach {
                it.placeRelative(0, y)
                y += it.height
            }
        }
    }
}

/** [size], but no taller on screen than [limit], so a big figure stays inside a small panel at any font size. */
@Composable
internal fun atMost(size: TextUnit, limit: Dp): TextUnit = with(LocalDensity.current) { min(size.toDp(), limit).toSp() }

/** True when a panel is too small for a heading and rows, and has to be one button instead. */
internal fun isSmall(width: Dp, height: Dp): Boolean = width < 120.dp || height < 96.dp

/** All a small panel can say: what it is and one thing about it. */
@Composable
internal fun Glance(title: String, detail: String, label: String, onClick: () -> Unit) {
    Fit(
        Modifier.fillMaxSize()
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        centred = true,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MaterialTheme.typography.bodySmall.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The title of a group, with a few words beside it and its buttons at the end. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupHeader(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    openLabel: String = "",
    onOpen: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        val press = if (onOpen == null) Modifier else Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
        FlowRow(
            Modifier.weight(1f).then(press).padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall.onPanel())
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium.onPanel())
        }
        actions()
    }
}

/**
 * A full screen on top of Home for lists and editors. Back and the Home button close it.
 * It draws the snack itself, because Home's own is behind the dialog.
 */
@Composable
internal fun FeedDialog(state: HomeState, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val presses = remember { state.homePresses }
    LaunchedEffect(state.homePresses) { if (state.homePresses != presses) onClose() }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = onClose)
        DialogBarIcons()
        Surface(Modifier.fillMaxSize()) {
            // A dialog opened from a bare panel is still on a surface of its own.
            CompositionLocalProvider(LocalBare provides false) {
                Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Column(Modifier.weight(1f), content = content)
                    state.snack?.let { snack ->
                        Surface(color = MaterialTheme.colorScheme.inverseSurface, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(snack.text, Modifier.weight(1f).padding(vertical = 12.dp))
                                snack.action?.let { label ->
                                    // A second tap can land before the bar is gone. Dismissing first also keeps a snack the action shows.
                                    TextButton(onClick = {
                                        if (state.snack === snack) {
                                            state.dismissSnack()
                                            snack.onAction()
                                        }
                                    }) {
                                        Text(label, color = MaterialTheme.colorScheme.inversePrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A text colour that is whatever surrounds the text, for Material parts that would otherwise pick a theme colour. */
@Composable
internal fun panelInk() = LocalContentColor.current

/** The unit chosen in Settings, or the one people use in the phone's region. */
@Composable
fun FeedConfig.inFahrenheit(): Boolean = fahrenheit ?: usesFahrenheit(LocalConfiguration.current.locales[0].country)
