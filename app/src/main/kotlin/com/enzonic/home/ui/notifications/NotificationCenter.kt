package com.enzonic.home.ui.notifications

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.Action
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.notifications.AppNotices
import com.enzonic.home.notifications.HeldRow
import com.enzonic.home.notifications.HeldRules
import com.enzonic.home.notifications.MediaRules
import com.enzonic.home.notifications.MediaState
import com.enzonic.home.notifications.Notice
import com.enzonic.home.notifications.NoticeAction
import com.enzonic.home.notifications.NoticeRules
import com.enzonic.home.notifications.SnoozeChoice
import com.enzonic.home.notifications.sendFrom
import com.enzonic.home.notifications.sendReply
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.focus.clockTime
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.rememberNotificationAccess
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle

/** Home's own list of notifications, grouped by app, with the player and the buttons low where a thumb reaches. */
@Composable
fun NotificationCenter(state: HomeState) {
    val repository = state.graph.notifications
    val digest = state.graph.digest
    val access = rememberNotificationAccess()
    val connected by repository.connected.collectAsStateWithLifecycle()
    val notices by repository.notices.collectAsStateWithLifecycle()
    val media by repository.media.collectAsStateWithLifecycle()
    val held by repository.held.collectAsStateWithLifecycle()
    var showHeld by remember { mutableStateOf(false) }
    // Or the next snooze would open the list unasked.
    LaunchedEffect(held.isEmpty()) { if (held.isEmpty()) showHeld = false }
    // The player already stands for its own notification.
    val listed = notices.filterNot { it.media != null && it.pkg == media?.pkg }
    val groups = remember(listed) { NoticeRules.grouped(listed) }
    var expanded by remember { mutableStateOf(emptySet<PackageKey>()) }
    var draft by remember { mutableStateOf<Draft?>(null) }
    val clearable = listed.filter { it.isClearable }
    LaunchedEffect(connected, listed.size) { digest.refresh() }

    FullPage {
        Box(Modifier.statusBarsPadding().imePadding()) {
            // On a short screen or with large text a pinned player would leave no room for the list.
            val playerInList = LocalConfiguration.current.screenHeightDp < 600 || LocalDensity.current.fontScale > 1.3f
            val ime = WindowInsets.ime
            val density = LocalDensity.current
            val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
            val player = media.takeIf { access.granted && connected }
            Column(Modifier.fillMaxSize()) {
                PageHeader("Notifications", { state.overlay = null })
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (!access.granted) {
                        item(key = "access") {
                            EmptyNote("Allow notification access to see your notifications and music controls here.") {
                                Button(access.ask) { Text("Allow access") }
                            }
                        }
                    } else if (!connected) {
                        item(key = "wait") {
                            EmptyNote("Waiting for Android. If this stays, turn notification access off and on again.") {
                                CircularProgressIndicator()
                                TextButton(access.ask) { Text("Open access settings") }
                            }
                        }
                    } else {
                        if (playerInList) player?.let { item(key = "player") { Player(state, it) } }
                        if (groups.isEmpty()) {
                            item(key = "empty") { EmptyNote("No notifications. New ones show up here.") }
                        }
                        groups.forEach { group ->
                            val id = "${group.pkg.pkg}#${group.pkg.user}"
                            val first = group.notices.first()
                            // A locked app gets one line however many it has, and there is nothing to expand.
                            val open = group.pkg in expanded && !first.masked
                            item(key = "h:$id") {
                                GroupHeader(state, group, open) {
                                    expanded = if (open) expanded - group.pkg else expanded + group.pkg
                                }
                            }
                            // A newer message must not take away the one being answered.
                            val rows = if (open) group.notices
                            else group.notices.filter { it.key == first.key || (!first.masked && it.key == draft?.notice) }
                            items(rows, key = { "n:${it.key}" }) { notice ->
                                NoticeRow(
                                    notice,
                                    draft = draft?.takeIf { it.notice == notice.key },
                                    onDraft = { draft = it },
                                    onOpen = { open(state, notice) },
                                    onAction = { act(state, notice, it) },
                                    onReply = { action, text ->
                                        if (action.sendReply(state.activity, text)) draft = null
                                        else state.show(Snack("The reply did not send. Open the app and try again."))
                                    },
                                    onDismiss = {
                                        repository.dismiss(if (notice.masked) group.notices.map { it.key } else listOf(notice.key))
                                    },
                                    onSnooze = snoozer(state, if (notice.masked) group.notices else listOf(notice)),
                                )
                            }
                        }
                    }
                }
                if (!typing) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
                        if (!playerInList) player?.let { Player(state, it) }
                        if (access.granted && held.isNotEmpty()) HeldLine(held) { showHeld = true }
                        Row(
                            Modifier.fillMaxWidth().padding(start = Edge - 12.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (access.granted && clearable.isNotEmpty()) {
                                TextButton({ repository.dismiss(clearable.map { it.key }) }) { Text("Clear all") }
                            }
                            Spacer(Modifier.weight(1f))
                            GlyphButton(Glyphs.Down, "Android notification shade", { state.perform(Action(GestureAction.SYSTEM_SHADE)) })
                        }
                    }
                }
            }
            if (showHeld && held.isNotEmpty()) {
                BackHandler { showHeld = false }
                HeldPanel(held, { showHeld = false }, digest::show)
            }
        }
    }
}

/** What to do with the choice of a snooze time, or null when none of [notices] may be snoozed. */
@Composable
private fun snoozer(state: HomeState, notices: List<Notice>): ((SnoozeChoice) -> Unit)? {
    val user = notices.first().pkg.user
    // Home does not list what sleeps in the private space, so one snoozed there would seem to be lost.
    val private = remember(user) { state.graph.apps.inPrivateSpace(user) }
    val able = notices.filter(HeldRules::snoozable)
    if (private || able.isEmpty()) return null
    return { choice ->
        val done = state.graph.digest.snooze(able, choice.until(ZonedDateTime.now()))
        state.show(Snack(if (done) "Snoozed" else "That did not snooze. Try again."))
    }
}

/** "at 18:00", with the day when it is not today. */
@Composable
private fun dueText(due: Long): String {
    val at = Instant.ofEpochMilli(due)
    val date = at.atZone(ZoneId.systemDefault()).toLocalDate()
    val day = when (date.toEpochDay() - ZonedDateTime.now().toLocalDate().toEpochDay()) {
        0L -> ""
        1L -> "tomorrow "
        else -> "${date.dayOfWeek.getDisplayName(TextStyle.FULL, LocalLocale.current.platformLocale)} "
    }
    return "${day}at ${clockTime(at)}"
}

@Composable
private fun HeldPanel(held: List<HeldRow>, onDismiss: () -> Unit, onShow: (List<String>) -> Unit) {
    BottomPanel(onDismiss) {
        SectionTitle("Waiting")
        held.forEach { row ->
            val title = row.title?.ifEmpty { null }
            val name = listOfNotNull(row.appName, title).joinToString(", ")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Edge, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(row.appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    title?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    Text(
                        row.due?.let { "Comes out ${dueText(it)}" } ?: "Android has not said when it comes out",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton({ onShow(row.keys) }, Modifier.semantics { contentDescription = "Show now, $name" }) {
                    Text("Show now")
                }
            }
        }
        TextButton({ onShow(held.flatMap { it.keys }) }, Modifier.align(Alignment.End).padding(horizontal = 12.dp)) {
            Text("Show all now")
        }
    }
}

@Composable
private fun HeldLine(held: List<HeldRow>, onList: () -> Unit) {
    // Sorted soonest first.
    val next = held.first().due?.let { ", next ${dueText(it)}" }.orEmpty()
    Row(Modifier.fillMaxWidth().padding(start = Edge, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${held.size} waiting$next",
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onList) { Text("See list") }
    }
}

private fun open(state: HomeState, notice: Notice) {
    val key = state.appKey(notice.pkg)
    val intent = notice.content ?: return state.open(key)
    state.gated(key) {
        if (intent.sendFrom(state.activity)) {
            if (notice.autoCancel) state.graph.notifications.dismiss(listOf(notice.key))
            state.overlay = null
        } else {
            state.show(Snack("This notification can't be opened any more"))
        }
    }
}

/** An action may open the app, so it goes through the same gate as opening it. */
private fun act(state: HomeState, notice: Notice, action: NoticeAction) {
    val intent = action.intent ?: return
    state.gated(state.appKey(notice.pkg)) {
        if (!intent.sendFrom(state.activity)) state.show(Snack("That did not work. Open the app and try again."))
    }
}

@Composable
private fun GroupHeader(state: HomeState, group: AppNotices, open: Boolean, onToggle: () -> Unit) {
    val first = group.notices.first()
    val more = group.notices.size - 1
    val expandable = more > 0 && !first.masked
    val label = if (open) "Show less" else "Show $more more"
    Row(
        Modifier.fillMaxWidth()
            .then(if (expandable) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onToggle) else Modifier)
            .heightIn(min = 48.dp).padding(start = Edge, end = Edge, top = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val item = remember(group.pkg) { AppItem(id = "notice", app = state.appKey(group.pkg)) }
        ItemIcon(state.graph, item, 24.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            first.appName,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (expandable) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Player(state: HomeState, media: MediaState) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open ${media.appName}") {
                state.open(state.appKey(media.pkg))
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(media.art, 64.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(media.heading, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (media.subheading.isNotEmpty()) {
                    Text(
                        media.subheading,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Seek(media)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Transport(media) }
    }
}

/** A bar to drag where the player can seek, a plain one where it can't, nothing for a live stream. */
@Composable
private fun Seek(media: MediaState) {
    val at = MediaRules.fraction(rememberPosition(media), media.duration) ?: return
    if (!media.canSeek) {
        LinearProgressIndicator({ at }, Modifier.fillMaxWidth().padding(vertical = 16.dp))
        return
    }
    var dragged by remember { mutableStateOf<Float?>(null) }
    Slider(
        dragged ?: at,
        { dragged = it },
        Modifier.semantics { contentDescription = "Position in track" },
        onValueChangeFinished = {
            dragged?.let { to -> runCatching { media.controls?.seekTo((to * media.duration).toLong()) } }
            dragged = null
        },
    )
}
