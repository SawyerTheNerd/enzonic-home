package com.enzonic.home.ui.focus

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.focus.GateReason
import com.enzonic.home.focus.Owner
import com.enzonic.home.focus.covers
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.GateRequest
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.open
import kotlinx.coroutines.delay

private val Durations = listOf(null to "Until I turn it off", 30 to "For 30 min", 60 to "For 1 hour", 120 to "For 2 hours")

/** Starts and stops focus modes. What is on now is said first, large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusPanel(state: HomeState) {
    val repo = state.graph.focus
    val config by repo.config.state.collectAsStateWithLifecycle()
    val active by repo.active.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf<String?>(null) }

    BottomPanel({ state.overlay = null }) {
        val now = active
        FocusStatus(
            now?.let { "${it.mode.name.ifBlank { "Focus" }} is on" } ?: "Focus",
            now?.let { onText(it) } ?: "Pause the apps you don't need for a while.",
            now?.let { { repo.stopMode() } },
        )
        if (config.modes.isEmpty()) {
            Text("No focus modes yet. Add one in focus settings.", Modifier.padding(horizontal = Edge, vertical = 8.dp))
        }
        config.modes.forEach { mode ->
            val on = now?.mode?.id == mode.id
            val open = choosing == mode.id
            val detail = when {
                on -> "On now"
                mode.allowed.isEmpty() -> "No apps allowed yet, so only Phone and Settings open"
                else -> scheduleText(mode.schedule)
            }
            ActionRow(
                mode.name.ifBlank { "Unnamed mode" },
                Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
                icon = modeIcon(mode.icon),
                detail = detail,
                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            ) { choosing = if (open) null else mode.id }
            if (open) {
                FlowRow(
                    Modifier.padding(horizontal = Edge, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Durations.forEach { (minutes, label) ->
                        FilledTonalButton(
                            { repo.startMode(mode.id, minutes); choosing = null },
                            shape = MaterialTheme.shapes.small,
                        ) { Text(label) }
                    }
                }
            }
        }
        ActionRow("Focus settings", icon = Glyphs.Settings) {
            state.overlay = null
            state.openSettings("focus")
        }
    }
}

/** Asks for whatever stands in the way of [request], one thing at a time, and opens the app when nothing does. */
@Composable
fun GateDialog(state: HomeState, request: GateRequest) = key(request) {
    val repo = state.graph.focus
    var passed by remember { mutableStateOf(emptySet<GateReason>()) }
    val reason = remember(passed) { repo.nextGate(request.key, passed) }
    // Null for a hidden app, which is never named.
    val label = state.graph.apps.findSamePackage(request.key)?.label.takeUnless { repo.config.value.hidden.covers(request.key) }
    val name = label ?: "this app"
    val start = label ?: "This app"
    fun leave() {
        state.gate = null
    }
    fun pass(it: GateReason) {
        passed = passed + it
    }

    LaunchedEffect(reason) {
        if (reason == null && state.gate === request) {
            state.gate = null
            request.open()
        }
    }

    when (reason) {
        GateReason.LOCKED -> LockedGate(state, request, name, start) { pass(GateReason.LOCKED) }
        GateReason.FOCUS -> FocusGate(state, start, ::leave) { pass(GateReason.FOCUS) }
        GateReason.LIMIT -> Ask(
            "Time limit reached",
            "You've used $name for ${duration(repo.usedToday(request.key) ?: 0)} today.",
            ::leave,
        ) {
            TextButton({ repo.allowFiveMore(request.key); pass(GateReason.LIMIT) }) { Text("5 more minutes") }
            TextButton({ repo.ignoreLimitToday(request.key); pass(GateReason.LIMIT) }) { Text("Ignore for today") }
        }
        null -> Unit
    }
}

/** The system's own unlock question comes straight up; this only draws something when it can't. */
@Composable
private fun LockedGate(state: HomeState, request: GateRequest, name: String, start: String, onPass: () -> Unit) {
    val activity = state.activity
    if (!Owner.canConfirm(activity)) {
        Ask(
            "$start is locked",
            "This phone has no screen lock, so Home can't check it's you. Set one up to open this app.",
            { state.gate = null },
        ) {
            TextButton({
                state.gate = null
                activity.open(Intent(Settings.ACTION_SECURITY_SETTINGS))
            }) { Text("Security settings") }
        }
        return
    }
    LaunchedEffect(Unit) {
        Owner.confirm(activity, "Open $name") { ok ->
            // Gone or replaced, for instance by the Home button: a late yes must not open anything.
            if (state.gate !== request) return@confirm
            if (ok) {
                onPass()
            } else {
                state.gate = null
                state.show(Snack("$start is still locked", "Try again") { state.gate = request })
            }
        }
    }
}

@Composable
private fun FocusGate(state: HomeState, name: String, onBack: () -> Unit, onOpen: () -> Unit) {
    val active by state.graph.focus.active.collectAsStateWithLifecycle()
    var wait by remember { mutableIntStateOf(5) }
    LaunchedEffect(Unit) {
        while (wait > 0) {
            delay(1000)
            wait--
        }
    }
    val by = active?.let { a ->
        " by ${a.mode.name.ifBlank { "a focus mode" }}" + (a.until?.let { " until ${clockTime(it)}" } ?: "")
    }.orEmpty()
    Ask("Paused for focus", "$name is paused$by.", onBack) {
        TextButton(onOpen, enabled = wait == 0) { Text(if (wait == 0) "Open anyway" else "Open anyway in $wait") }
    }
}

/** A question on a sheet at the thumb's end of the screen, whose main answer is to go back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Ask(title: String, text: String, onBack: () -> Unit, others: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onBack,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = Edge, end = Edge, bottom = 16.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(
                text,
                Modifier.padding(top = 8.dp, bottom = 20.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onBack, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("Go back") }
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { others() }
        }
    }
}
