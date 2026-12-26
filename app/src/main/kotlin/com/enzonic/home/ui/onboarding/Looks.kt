package com.enzonic.home.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.theme.HomeTheme
import com.enzonic.home.ui.theme.Styles

private val MoreLooks = listOf(StyleId.MATERIAL_YOU, StyleId.MINIMAL, StyleId.DASHBOARD)

/** The first question: a list of names or a grid of icons, drawn small. The other looks wait behind one button. */
@Composable
internal fun Looks(appearance: Appearance, onPick: (StyleId) -> Unit) {
    var more by rememberSaveable { mutableStateOf(appearance.style in MoreLooks) }
    Column(Modifier.selectableGroup()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(
                Triple(StyleId.LIST, "List", "Favourite apps by name, in one column."),
                Triple(StyleId.ENZONIC, "Grid", "Icons and widgets on pages, with a dock."),
            ).forEach { (id, title, summary) ->
                val on = appearance.style == id
                Column(Modifier.weight(1f).selectable(on, role = Role.RadioButton) { onPick(id) }) {
                    Miniature(id, appearance, Modifier.widthIn(max = 200.dp).fillMaxWidth(), on, side = 14.dp)
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(on, null)
                        Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        summary,
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        TextButton({ more = !more }, Modifier.padding(horizontal = Edge - 12.dp, vertical = 8.dp)) {
            Text(if (more) "Fewer looks" else "More looks")
        }
        if (more) {
            MoreLooks.forEach { id ->
                val on = appearance.style == id
                val spec = Styles.getValue(id)
                Row(
                    Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) { onPick(id) }.heightIn(min = 56.dp)
                        .padding(horizontal = Edge, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Miniature(id, appearance, Modifier.width(72.dp), on, side = 4.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(spec.title, style = MaterialTheme.typography.titleMedium)
                        Text(spec.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(on, null)
                }
            }
        }
    }
}

/** A little picture of a home screen in the style's own colours. It says nothing to a screen reader; the title does. */
@Composable
private fun Miniature(id: StyleId, appearance: Appearance, modifier: Modifier, selected: Boolean, side: Dp) {
    val accent = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val density = LocalDensity.current.density
    HomeTheme(Appearance(style = id, theme = appearance.theme)) {
        // Text in a drawing keeps the drawing's size, whatever size the phone's own text is.
        CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
            val shape = MaterialTheme.shapes.medium
            Box(
                modifier.aspectRatio(9f / 16f)
                    .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) accent else outline), shape)
                    .background(MaterialTheme.colorScheme.background, shape)
                    .clearAndSetSemantics {},
            ) {
                // The small drawings are narrow at the sides: the whole of "messages" has to fit across them.
                Column(Modifier.fillMaxSize().padding(horizontal = side, vertical = if (side > 8.dp) side else 8.dp)) { Drawing(id) }
            }
        }
    }
}

@Composable
private fun ColumnScope.Drawing(id: StyleId) {
    val ink = MaterialTheme.colorScheme.onBackground
    Text("10:24", color = ink, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    when (id) {
        StyleId.LIST -> {
            Spacer(Modifier.weight(1f))
            listOf("Phone", "Messages", "Camera", "Browser", "Clock").forEach {
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    Text(it, Modifier.padding(start = 6.dp), color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
            Spacer(Modifier.weight(0.4f))
        }
        StyleId.MINIMAL -> {
            Spacer(Modifier.weight(1f))
            listOf("phone", "messages", "camera").forEach {
                // The smallest of these drawings is 72 dp wide, and the longest word has to fit in it.
                Text(it, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        StyleId.DASHBOARD -> {
            repeat(2) {
                Row(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Block(Modifier.weight(1f).fillMaxSize(), MaterialTheme.colorScheme.surfaceContainerHigh)
                    Block(Modifier.weight(1f).fillMaxSize(), MaterialTheme.colorScheme.surfaceContainerHigh)
                }
            }
            Spacer(Modifier.height(8.dp))
            Tiles()
        }
        else -> {
            Spacer(Modifier.weight(1f))
            repeat(2) {
                Tiles()
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            Tiles()
        }
    }
}

@Composable
private fun Tiles() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        repeat(4) {
            val color = if (it % 2 == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
            Block(Modifier.size(12.dp), color)
        }
    }
}

@Composable
private fun Block(modifier: Modifier, color: Color) = Box(modifier.background(color, MaterialTheme.shapes.small))
