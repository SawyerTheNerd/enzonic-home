package com.enzonic.home.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.graph
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FolderLook
import com.enzonic.home.model.FolderPlate
import com.enzonic.home.model.FolderPreview
import com.enzonic.home.model.FolderWindow
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.OpenEffect
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.SliderRow
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.home.FolderPlateView
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.theme.LocalLook
import kotlin.math.roundToInt

/** A few installed apps to draw previews with. Hidden apps must not turn up here either. */
@Composable
internal fun rememberSampleApps(graph: Graph, count: Int): List<IconItem> {
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    return remember(apps, hidden, count) {
        apps.orEmpty().filter { it.key !in hidden }.take(count).map { AppItem(id = "sample " + it.key, app = it.key) }
    }
}

@Composable
fun FolderSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val look = appearance.folders
    fun edit(change: (FolderLook) -> FolderLook) = graph.appearance.update { it.copy(folders = change(it.folders)) }

    Preview(graph, look)
    ChoiceRow("Closed folder", FolderPreview.entries, look.preview, { it.title }) { v -> edit { it.copy(preview = v) } }
    ChoiceRow("Background shape", FolderPlate.entries, look.plate, { it.title }) { v -> edit { it.copy(plate = v) } }
    if (look.plate != FolderPlate.NONE) {
        SliderRow("Background strength", look.opacity, 0f..1f, 9, { "${(it * 100).roundToInt()}%" }) { v -> edit { it.copy(opacity = v) } }
    }
    ChoiceRow("Where folders open", FolderWindow.entries, look.window, { it.title }) { v -> edit { it.copy(window = v) } }
    val columns = Appearance.FOLDER_COLUMNS
    SliderRow(
        "Columns", look.columns.toFloat(), columns.first.toFloat()..columns.last.toFloat(), columns.last - columns.first - 1,
        { it.roundToInt().toString() },
    ) { v -> edit { it.copy(columns = v.roundToInt()) } }
    SwitchRow("App names in folders", look.labels) { v -> edit { it.copy(labels = v) } }
    ChoiceRow("Opening animation", OpenEffect.entries, look.transition, { it.title }) { v -> edit { it.copy(transition = v) } }
}

/** The closed folder next to a small picture of a phone with the folder open. */
@Composable
private fun Preview(graph: Graph, look: FolderLook) {
    val apps = rememberSampleApps(graph, 8)
    val colors = MaterialTheme.colorScheme
    val says = "Preview. ${look.preview.title}, opens ${look.window.title.lowercase()}, ${look.columns} columns"
    Row(
        Modifier.fillMaxWidth().padding(vertical = 16.dp).clearAndSetSemantics { contentDescription = says },
        horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderPlateView(graph, apps, look, LocalLook.current.iconSize * 1.4f)
        val full = look.window == FolderWindow.FULL
        Box(
            Modifier.size(132.dp, 220.dp).clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainerLowest),
            contentAlignment = if (look.window == FolderWindow.BOTTOM) Alignment.BottomCenter else Alignment.Center,
        ) {
            val width = if (look.window == FolderWindow.CENTER) 112.dp else 132.dp
            val cell = (width - 12.dp) / look.columns
            Column(
                Modifier.size(width, if (full) 220.dp else 128.dp)
                    .clip(RoundedCornerShape(if (full) 0.dp else 14.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.width(44.dp).height(6.dp).background(colors.onSurface.copy(alpha = 0.6f)))
                for (row in apps.chunked(look.columns).take(if (full) 3 else 2)) {
                    Row {
                        for (item in row) {
                            Column(Modifier.width(cell), horizontalAlignment = Alignment.CenterHorizontally) {
                                ItemIcon(graph, item, cell * 0.72f)
                                if (look.labels) {
                                    Box(
                                        Modifier.padding(top = 4.dp).size(cell * 0.6f, 3.dp)
                                            .background(colors.onSurfaceVariant.copy(alpha = 0.6f)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
