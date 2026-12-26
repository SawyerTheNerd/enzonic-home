package com.enzonic.home.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.apps.IconPack
import com.enzonic.home.apps.PackSection
import com.enzonic.home.apps.searchDrawables
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every picture of an icon pack, searchable, to pick one from. */
@Composable
fun PackBrowser(graph: Graph, packs: List<IconPack>, onDismiss: () -> Unit, onPick: (pack: String, drawable: String) -> Unit) {
    var chosen by rememberSaveable {
        val active = graph.appearance.value.iconPack
        mutableStateOf(packs.firstOrNull { it.pkg == active }?.pkg ?: packs.first().pkg)
    }
    var query by rememberSaveable { mutableStateOf("") }
    val sections by produceState<List<PackSection>?>(null, chosen) {
        value = null
        value = withContext(Dispatchers.IO) { graph.iconPacks.open(chosen)?.sections.orEmpty() }
    }
    val shown = remember(sections, query) { sections?.let { searchDrawables(it, query) } }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullPage {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                PageHeader("Choose an icon", onDismiss)
                if (packs.size > 1) {
                    val selected = packs.firstOrNull { it.pkg == chosen } ?: packs.first()
                    ChoiceRow("Icon pack", packs, selected, { it.label }) { chosen = it.pkg }
                }
                OutlinedTextField(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp),
                    label = { Text("Search") },
                    leadingIcon = { Icon(Glyphs.Search, null, Modifier.size(20.dp)) },
                    singleLine = true,
                )
                val list = shown
                when {
                    list == null -> EmptyNote("Reading the icon pack")
                    list.isEmpty() -> EmptyNote(if (query.isBlank()) "This icon pack can't be read." else "No icons match.")
                    else -> LazyVerticalGrid(
                        GridCells.Adaptive(64.dp),
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = Edge - 8.dp, vertical = 8.dp),
                    ) {
                        list.forEachIndexed { index, section ->
                            if (section.title.isNotEmpty()) {
                                item(key = "title $index", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(section.title) }
                            }
                            items(section.drawables, key = { "$index/$it" }) { name ->
                                PackIcon(graph, chosen, name) { onPick(chosen, name) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackIcon(graph: Graph, pack: String, name: String, onClick: () -> Unit) {
    val version by graph.icons.version.collectAsStateWithLifecycle()
    val image by produceState<ImageBitmap?>(null, pack, name, version) { value = graph.icons.loadPackIcon(pack, name) }
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name.replace('_', ' ') }
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}
