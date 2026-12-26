package com.enzonic.home.ui.icons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.ui.theme.LocalLook

/** The icon the owner chose for the app, folder or item [id], or null when it has none. */
@Composable
fun rememberOwnIcon(graph: Graph, id: String): ImageBitmap? {
    val look = LocalLook.current.icons
    val version by graph.icons.version.collectAsStateWithLifecycle()
    val image by produceState(graph.icons.cachedOverride(id, look), id, look, version) {
        value = graph.icons.loadOverride(id, look)
    }
    return image
}
