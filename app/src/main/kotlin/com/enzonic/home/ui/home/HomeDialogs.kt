package com.enzonic.home.ui.home

import android.content.pm.LauncherActivityInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Item
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.ui.ActionPicker
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.icons.IconEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whatever [HomeState.dialog] asks for. */
@Composable
fun HomeDialogs(state: HomeState) {
    val dialog = state.dialog ?: return
    val close = { state.dialog = null }
    when (dialog) {
        is HomeDialog.Swipe -> {
            val name = itemLabel(state.graph, dialog.item)
            // The list scrolls up and down, so its rows are swiped to the side.
            val way = if (state.graph.appearance.value.style == StyleId.LIST) "sideways" else "up"
            ActionPicker(state.graph, "Swipe $way on $name", onDismiss = close) { action ->
                val chosen = action.takeIf { it.kind != GestureAction.NONE }
                state.edit { l ->
                    LayoutOps.replace(l, dialog.item.id) {
                        when (it) {
                            is AppItem -> it.copy(swipe = chosen)
                            is FolderItem -> it.copy(swipe = chosen)
                            else -> it
                        }
                    }
                }
                close()
            }
        }
        HomeDialog.AddAction -> ActionPicker(state.graph, "Add which action?", allowNone = false, onDismiss = close) { action ->
            state.edit { LayoutOps.add(it, ActionItem(action = action), fromPage = state.page) }
            state.show(Snack("Added to home"))
            close()
        }
        HomeDialog.AddShortcut -> ShortcutOffers(state, close)
        is HomeDialog.Stack -> StackPicker(state, dialog.id, close)
        is HomeDialog.Icon -> IconEditor(state, dialog.app, dialog.itemId, dialog.name, close)
    }
}

/** The apps that can make a shortcut on request. */
@Composable
private fun ShortcutOffers(state: HomeState, close: () -> Unit) {
    // Null while Android is being asked.
    val offers by produceState<List<LauncherActivityInfo>?>(null) {
        value = withContext(Dispatchers.IO) { state.shortcutMaker.offers() }
    }
    PickerPage("Add an app shortcut", close) {
        val all = offers
        if (all == null) {
            item { EmptyNote("Looking for apps") }
        } else if (all.isEmpty()) {
            item { EmptyNote("No app offers shortcuts to make. Home has to be your default home app to see them.") }
        } else {
            items(all, key = { "${it.componentName.flattenToShortString()}/${it.user}" }) { offer ->
                OfferRow(state, offer) {
                    close()
                    state.shortcutMaker.make(offer)
                }
            }
        }
    }
}

@Composable
private fun OfferRow(state: HomeState, offer: LauncherActivityInfo, onClick: () -> Unit) {
    val icon by produceState<ImageBitmap?>(null, offer.componentName, offer.user) {
        value = withContext(Dispatchers.IO) {
            val density = state.activity.resources.displayMetrics.densityDpi
            runCatching { offer.getBadgedIcon(density).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(it, null, Modifier.size(36.dp)) } ?: Spacer(Modifier.size(36.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Text(offer.label.toString(), style = MaterialTheme.typography.bodyLarge) }
    }
}

/** Picks the widget or panel to put on the stack [id]. */
@Composable
private fun StackPicker(state: HomeState, id: String, close: () -> Unit) {
    val others = stackCandidates(state.graph.layout.value, id)
    BottomPanel(close) {
        SectionTitle("Stack which one on this?")
        for (other in others) {
            val (title, icon) = when (other) {
                is WidgetItem -> other.label to Glyphs.Widgets
                is PanelItem -> other.kind.title to other.kind.glyph()
                else -> "Widget" to Glyphs.Widgets
            }
            ActionRow(title, icon = icon) {
                state.edit { l -> stackOnto(l, other, id) }
                close()
            }
        }
    }
}

private fun stackOnto(layout: com.enzonic.home.model.Layout, item: Item, id: String) =
    (item as? WideItem)?.let { LayoutOps.stack(layout, it, id) } ?: layout

/** A full screen list, for choices too long for a panel. */
@Composable
private fun PickerPage(title: String, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullPage {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                PageHeader(title, onDismiss)
                LazyColumn(Modifier.weight(1f), content = content)
            }
        }
    }
}
