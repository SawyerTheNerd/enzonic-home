package com.enzonic.home.ui.home.list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.suggestedApps
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.ui.home.BoundsHolder
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.home.backdropText
import com.enzonic.home.ui.theme.LocalLook

/**
 * The apps opened most that are not favourites already, as all apps suggests them. [apps] must come without hidden ones;
 * the private space is never in it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeSuggestions(state: HomeState, apps: List<AppInfo>, layout: Layout, icons: Boolean) {
    val graph = state.graph
    val groups by graph.groups.state.collectAsStateWithLifecycle()
    // Read each time Home comes back, so nothing moves under the finger that is about to tap it.
    var starts by remember { mutableIntStateOf(0) }
    LifecycleStartEffect(Unit) {
        starts++
        onStopOrDispose {}
    }
    val history = remember(starts) { graph.search.history.value }
    val pool = remember(apps, layout, history, groups.unsuggested) {
        val taken = appsIn(LayoutOps.favourites(layout)) { graph.apps.findSamePackage(it)?.key ?: it }
        suggestedApps(apps.filter { !it.isWork }, { it.key }, history, groups.unsuggested + taken, 5)
    }
    if (pool.isEmpty()) return
    val look = LocalLook.current
    val style = look.backdropText(MaterialTheme.typography.labelMedium)

    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val slots = suggestionSlots(maxWidth.value)
        Row(Modifier.fillMaxWidth()) {
            val shown = pool.take(slots)
            for (app in shown) {
                key(app.key) {
                    val bounds = remember { BoundsHolder() }
                    Column(
                        Modifier.weight(1f).then(bounds.modifier)
                            .combinedClickable(
                                role = Role.Button,
                                onLongClickLabel = "Stop suggesting",
                                onLongClick = {
                                    graph.groups.update { it.copy(unsuggested = it.unsuggested + app.key) }
                                    state.show(
                                        Snack("${app.label} won't be suggested", "Undo") {
                                            graph.groups.update { it.copy(unsuggested = it.unsuggested - app.key) }
                                        },
                                    )
                                },
                                onClick = { state.open(app.key, bounds.rect) },
                            )
                            .semantics { contentDescription = "${app.label}, suggested" }
                            .heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (icons) ItemIcon(graph, remember(app.key) { AppItem(app = app.key) }, look.iconSize * 0.72f)
                        Text(
                            app.label,
                            Modifier.padding(top = if (icons) 4.dp else 0.dp),
                            style = style,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            repeat(slots - shown.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
