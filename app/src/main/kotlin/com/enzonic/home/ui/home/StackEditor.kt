package com.enzonic.home.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.DialogBarIcons
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle

private val WideItem.title: String
    get() = when (this) {
        is WidgetItem -> label
        is PanelItem -> kind.title
    }

/** The widgets of a stack: their order, taking one out and adding another. Closes by itself once the stack is gone. */
@Composable
fun StackEditor(state: HomeState, stack: StackItem, onDismiss: () -> Unit = { state.widgets.editingStack = null }) {
    val layout by state.graph.layout.state.collectAsStateWithLifecycle()
    val now = layout.find(stack.id) as? StackItem
    if (now == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    // The dialog is a window of its own over Home, so messages and their undo only show once it has closed.
    if (state.layoutLocked) {
        LaunchedEffect(Unit) {
            onDismiss()
            state.refuseWhenLocked()
        }
        return
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The panel is light in the light theme. The status bar stays over the dim.
        DialogBarIcons(status = false)
        BottomPanel(onDismiss) {
            SectionTitle("Widget stack")
            now.items.forEachIndexed { i, inside ->
                key(inside.id) {
                    ActionRow(
                        inside.title,
                        trailing = {
                            fun move(by: Int) {
                                state.edit { LayoutOps.moveInStack(it, now.id, inside.id, by) }
                            }
                            GlyphButton(Glyphs.Up, "Move ${inside.title} up", { move(-1) }, enabled = i > 0)
                            GlyphButton(Glyphs.Down, "Move ${inside.title} down", { move(1) }, enabled = i < now.items.lastIndex)
                            GlyphButton(Glyphs.Trash, "Remove ${inside.title}", {
                                onDismiss()
                                state.remove(inside)
                            })
                        },
                        onClick = null,
                    )
                }
            }
            ActionRow("Add a widget", icon = Glyphs.Plus) {
                onDismiss()
                state.widgets.onto = now.id
                state.overlay = Overlay.WidgetPicker
            }
        }
    }
}
