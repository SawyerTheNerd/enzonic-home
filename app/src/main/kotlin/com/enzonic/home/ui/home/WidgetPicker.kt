package com.enzonic.home.ui.home

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.enzonic.home.apps.Match
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.drawer.FilterField
import com.enzonic.home.ui.onHold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class WidgetChoice(val app: String, val label: String, val info: AppWidgetProviderInfo)

@Composable
fun WidgetPicker(state: HomeState) {
    val context = state.activity
    var query by remember { mutableStateOf("") }
    val choices by produceState<List<WidgetChoice>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            // Hidden apps show nowhere, and that includes what they offer here.
            val hidden = state.graph.focus.hidden.value.map { PackageKey(it.pkg, it.user) }.toSet()
            state.graph.widgets.providers().filterNot {
                PackageKey(it.provider.packageName, state.graph.apps.serial(it.profile)) in hidden
            }.map { info ->
                val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }
                WidgetChoice(app.getOrDefault(info.provider.packageName), info.loadLabel(pm).orEmpty(), info)
            }.sortedWith(compareBy({ Match.fold(it.app) }, { it.label }))
        }
    }
    fun matches(vararg names: String) = query.isBlank() || names.any { Match.score(it, query) > 0 }
    val panels = PanelKind.entries.filter { matches(it.title, "Home") }
    // The list home gives every widget the width of the screen, so a size in cells would mean nothing there.
    val list = state.graph.listHome
    val byApp = remember(choices, query) { choices?.filter { matches(it.app, it.label) }?.groupBy { it.app } }

    val title = remember {
        val onto = state.widgets.onto
        when {
            onto == null -> "Add widgets"
            state.graph.layout.value.find(onto) is FolderItem -> "Add to folder"
            else -> "Add to stack"
        }
    }
    DisposableEffect(Unit) { onDispose { state.widgets.onto = null } }

    FullPage {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
            PageHeader(title, { state.overlay = null })
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (panels.isNotEmpty()) item(key = "home") { SectionTitle("Enzonic Home") }
                items(panels, key = { it.name }) { kind ->
                    val drag = Modifier.onHold { state.drag.armNew(PanelItem(kind = kind), kind.w, kind.h) }
                    ActionRow(kind.title, drag, icon = kind.glyph(), detail = if (list) null else "${kind.w} × ${kind.h}") { state.widgets.place(PanelItem(kind = kind)) }
                }
                if (byApp == null) item(key = "wait") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                byApp?.forEach { (app, widgets) ->
                    item(key = "app:$app") { SectionTitle(app) }
                    items(widgets, key = { it.info.provider.flattenToString() + it.info.profile.hashCode() }) { WidgetRow(state, it) }
                }
                if (byApp?.isEmpty() == true && panels.isEmpty()) item(key = "none") { EmptyNote("No widget is called “$query”") }
            }
            // At the bottom, where a thumb reaches it and the keyboard leaves it in view.
            FilterField(query, { query = it }, "Search widgets")
        }
    }
}

@Composable
private fun WidgetRow(state: HomeState, choice: WidgetChoice) {
    val preview by produceState<ImageBitmap?>(null, choice.info.provider) {
        value = withContext(Dispatchers.IO) {
            val d = runCatching { choice.info.loadPreviewImage(state.activity, 0) ?: choice.info.loadIcon(state.activity, 0) }.getOrNull()
            d?.let {
                val w = it.intrinsicWidth.coerceIn(48, 720)
                val h = it.intrinsicHeight.coerceIn(48, 540)
                runCatching { it.toBitmap(w, h).asImageBitmap() }.getOrNull()
            }
        }
    }
    val grid = state.graph.layout.value
    val page = state.drag.pageBounds
    val (w, h) = state.graph.widgetSpan(choice.info, page.width, page.height)
    Column(
        Modifier.fillMaxWidth()
            // Held, it comes along to the page; nothing is added until it is dropped.
            .onHold {
                val info = choice.info
                val item = WidgetItem(
                    provider = info.provider.flattenToString(),
                    label = choice.label,
                    user = state.graph.apps.serial(info.profile),
                )
                state.drag.armNew(item, w, h, preview) { at, span -> state.widgets.dropped(info, item, at, span) }
            }
            .clickable(role = Role.Button, onClickLabel = "Add") { state.widgets.start(choice.info) }
            .padding(horizontal = Edge, vertical = 12.dp),
    ) {
        // A mid grey: previews come in white, in black and in colour.
        val behind = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color(0xFF85858B))
        Box(behind.height(126.dp).padding(8.dp), contentAlignment = Alignment.Center) {
            preview?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                ?: Icon(Glyphs.Widgets, null, Modifier.size(32.dp), tint = Color.White)
        }
        Text(choice.label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
        if (!state.graph.listHome) Text(
            "${w.coerceAtMost(grid.columns)} × ${h.coerceAtMost(grid.rows)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
