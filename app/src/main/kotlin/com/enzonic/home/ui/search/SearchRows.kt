package com.enzonic.home.ui.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.model.AppItem
import com.enzonic.home.search.Contact
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.BoundsHolder
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.theme.LocalLook

/** How many apps sit side by side in one row. */
internal const val APP_COLUMNS = 4

/** Cards stand this far from the sides, so that with [CARD_PADDING] their text is on the left line. */
internal val CARD_MARGIN = 12.dp
internal val CARD_PADDING = Edge - CARD_MARGIN

private val MARK_MARGIN = 8.dp

/** Shades the result the keyboard's Go opens, and says so to screen readers. */
@Composable
internal fun Modifier.bestMatch(best: Boolean, margin: Dp = MARK_MARGIN): Modifier = if (!best) {
    this
} else {
    padding(horizontal = margin)
        .clip(MaterialTheme.shapes.medium)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .semantics { stateDescription = "Best match" }
}

/** The padding inside a row that keeps its text on the left line, marked or not. */
internal fun rowPadding(best: Boolean): Dp = if (best) Edge - MARK_MARGIN else Edge

/**
 * A line of app results, icons side by side.
 * Not IconCell, whose long press starts a drag onto the home pages hidden behind search.
 */
@Composable
internal fun AppRow(
    state: HomeState,
    apps: List<AppInfo>,
    best: Boolean,
    onOpen: (AppInfo, Rect) -> Unit,
    onHold: (AppInfo, Rect) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = CARD_MARGIN)) {
        apps.forEachIndexed { i, app -> AppCell(state, app, best && i == 0, Modifier.weight(1f), onOpen, onHold) }
        repeat(APP_COLUMNS - apps.size) { Spacer(Modifier.weight(1f)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.appClick(app: AppInfo, bounds: BoundsHolder, onOpen: (AppInfo, Rect) -> Unit, onHold: (AppInfo, Rect) -> Unit) =
    then(bounds.modifier).combinedClickable(
        role = Role.Button,
        onLongClickLabel = "Options",
        onLongClick = { onHold(app, bounds.rect) },
        onClick = { onOpen(app, bounds.rect) },
    )

private val AppInfo.shownName get() = if (isWork) "$label (work)" else label

@Composable
private fun AppCell(
    state: HomeState,
    app: AppInfo,
    best: Boolean,
    modifier: Modifier,
    onOpen: (AppInfo, Rect) -> Unit,
    onHold: (AppInfo, Rect) -> Unit,
) {
    val bounds = remember { BoundsHolder() }
    val item = remember(app.key) { AppItem(app = app.key) }
    Column(
        modifier.bestMatch(best, 0.dp).appClick(app, bounds, onOpen, onHold)
            .heightIn(min = 52.dp).padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ItemIcon(state.graph, item, LocalLook.current.iconSize)
        Spacer(Modifier.height(5.dp))
        val label = MaterialTheme.typography.labelMedium
        Text(app.shownName, style = label, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One app per line, for the list look and the text-only style. */
@Composable
internal fun AppLine(state: HomeState, app: AppInfo, best: Boolean, onOpen: (AppInfo, Rect) -> Unit, onHold: (AppInfo, Rect) -> Unit) {
    val bounds = remember { BoundsHolder() }
    Row(
        Modifier.fillMaxWidth().bestMatch(best).appClick(app, bounds, onOpen, onHold)
            .heightIn(min = 56.dp).padding(horizontal = rowPadding(best), vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!LocalLook.current.spec.textOnly) {
            val item = remember(app.key) { AppItem(app = app.key) }
            ItemIcon(state.graph, item, 40.dp)
            Spacer(Modifier.width(16.dp))
        }
        val name = MaterialTheme.typography.titleLarge
        Text(app.shownName, Modifier.weight(1f), style = name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The answer to a sum, large enough to read at a glance. Tapping copies it. */
@Composable
internal fun SumCard(typed: String, answer: String, best: Boolean, onCopy: () -> Unit) {
    Surface(
        onClick = onCopy,
        modifier = Modifier.fillMaxWidth().padding(horizontal = CARD_MARGIN, vertical = 4.dp)
            .semantics { if (best) stateDescription = "Best match" },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(CARD_PADDING), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                Text(typed, style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("= $answer", style = MaterialTheme.typography.displaySmall)
                Text("Tap to copy", style = MaterialTheme.typography.bodySmall, color = quiet)
            }
            Spacer(Modifier.width(12.dp))
            Icon(Glyphs.Calculator, null, Modifier.size(22.dp))
        }
    }
}

/** Contacts together on one card: tapping a name opens it, the buttons dial or write. The first of [contacts] is lowest. */
@Composable
internal fun ContactCard(
    contacts: List<Contact>,
    best: Boolean,
    onOpen: (Contact) -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = CARD_MARGIN, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            contacts.asReversed().forEach { contact ->
                val number = contact.number
                val marked = best && contact == contacts.first()
                ActionRow(
                    contact.name,
                    Modifier.bestMatch(marked, 0.dp),
                    detail = number,
                    horizontal = CARD_PADDING,
                    trailing = {
                        if (number != null) {
                            GlyphButton(Glyphs.Phone, "Call ${contact.name}", { onCall(number) })
                            Spacer(Modifier.width(4.dp))
                            GlyphButton(Glyphs.Message, "Message ${contact.name}", { onMessage(number) })
                        }
                    },
                    onClick = { onOpen(contact) },
                )
            }
        }
    }
}
