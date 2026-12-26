package com.enzonic.home.ui.notifications

import android.graphics.drawable.Icon
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.enzonic.home.notifications.Notice
import com.enzonic.home.notifications.NoticeAction
import com.enzonic.home.notifications.SnoozeChoice
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.feed.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The reply being typed, if any. Held by the list, and never saved anywhere. */
internal class Draft(val notice: String, val action: Int, val text: String)

/**
 * One notification. Swipe it away or use its Dismiss button, when Android lets it be cleared. [onSnooze] is null for one
 * that can't be snoozed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoticeRow(
    notice: Notice,
    draft: Draft?,
    onDraft: (Draft?) -> Unit,
    onOpen: () -> Unit,
    onAction: (NoticeAction) -> Unit,
    onReply: (NoticeAction, String) -> Unit,
    onDismiss: () -> Unit,
    onSnooze: ((SnoozeChoice) -> Unit)?,
) {
    var snoozing by remember(notice.key) { mutableStateOf(false) }
    // Not saved: a chat app reposts with the same key, and a restored swipe would dismiss the new message.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val swipe = remember(notice.key) { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    LaunchedEffect(swipe.settledValue) {
        if (swipe.settledValue != SwipeToDismissBoxValue.Settled) {
            onDismiss()
            // Still here: Android kept it, so bring the row back.
            delay(800)
            swipe.reset()
        }
    }
    SwipeToDismissBox(
        swipe,
        backgroundContent = {},
        enableDismissFromStartToEnd = notice.isClearable,
        enableDismissFromEndToStart = notice.isClearable,
    ) {
        // The page's own colour, so a swipe does not slide the words over anything.
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).semantics {
                customActions = listOfNotNull(
                    CustomAccessibilityAction("Dismiss") { onDismiss(); true }.takeIf { notice.isClearable },
                    onSnooze?.let { CustomAccessibilityAction("Snooze") { snoozing = true; true } },
                )
            },
        ) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen)
                    .heightIn(min = 56.dp).padding(start = Edge, top = 8.dp, bottom = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) { Words(notice) }
                notice.largeIcon?.let { LargeIcon(it) }
                onSnooze?.let { snooze ->
                    Box {
                        GlyphButton(Glyphs.Clock, "Snooze", { snoozing = true })
                        DropdownMenu(snoozing, { snoozing = false }) {
                            SnoozeChoice.entries.forEach { choice ->
                                DropdownMenuItem({ Text(choice.label) }, {
                                    snoozing = false
                                    snooze(choice)
                                })
                            }
                        }
                    }
                }
                if (notice.isClearable) GlyphButton(Glyphs.Close, "Dismiss", onDismiss)
            }
            if (notice.actions.isNotEmpty()) {
                FlowRow(Modifier.padding(horizontal = Edge - 12.dp)) {
                    notice.actions.forEachIndexed { i, action ->
                        TextButton({
                            if (action.reply == null) onAction(action)
                            else onDraft(if (draft?.action == i) null else Draft(notice.key, i, ""))
                        }) { Text(action.title) }
                    }
                }
            }
            val replying = draft?.let { notice.actions.getOrNull(it.action) }
            if (draft != null && replying?.reply != null) {
                ReplyField(replying, draft.text, { onDraft(Draft(notice.key, draft.action, it)) }) {
                    onReply(replying, draft.text)
                }
            }
        }
    }
}

@Composable
private fun Words(notice: Notice) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (notice.masked) {
        Text("Content hidden", style = MaterialTheme.typography.bodyMedium, color = quiet)
        return
    }
    Text(
        notice.title.ifEmpty { notice.appName },
        style = MaterialTheme.typography.titleSmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (notice.text.isNotEmpty()) {
        Text(notice.text, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
    val now = rememberNow()
    // A calendar or alarm notification can carry a time that is still to come.
    val time = if (abs(now - notice.time) < DateUtils.MINUTE_IN_MILLIS) "Just now"
    else DateUtils.getRelativeTimeSpanString(notice.time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    Text(time, style = MaterialTheme.typography.bodySmall, color = quiet)
}

@Composable
private fun LargeIcon(icon: Icon) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, icon) {
        value = withContext(Dispatchers.IO) {
            runCatching { icon.loadDrawable(context)?.toBitmap(128, 128)?.asImageBitmap() }.getOrNull()
        }
    }
    image?.let { Image(it, null, Modifier.size(40.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop) }
}

@Composable
private fun ReplyField(action: NoticeAction, text: String, onText: (String) -> Unit, onSend: () -> Unit) {
    var sent by remember { mutableStateOf(false) }
    fun send() {
        if (text.isNotBlank() && !sent) {
            sent = true
            onSend()
        }
    }
    LaunchedEffect(sent) {
        // Lets a second reply go out, without one tap sending twice.
        if (sent) {
            delay(800)
            sent = false
        }
    }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (text.isEmpty()) field.requestFocus() }
    Box(Modifier.padding(start = Edge, end = Edge, bottom = 12.dp)) {
        OutlinedTextField(
            text,
            onText,
            Modifier.fillMaxWidth().focusRequester(field),
            label = { Text(action.reply?.label?.toString() ?: action.title) },
            trailingIcon = { TextButton({ send() }, enabled = text.isNotBlank()) { Text("Send") } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            maxLines = 4,
        )
    }
}
