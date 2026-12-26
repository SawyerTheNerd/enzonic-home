package com.enzonic.home.ui.home.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.withFavourite
import com.enzonic.home.model.AppKey
import com.enzonic.home.ui.focus.AppPicker
import com.enzonic.home.ui.focus.PickedApp
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.home.refuseWhenLocked

private fun Graph.current(key: AppKey): AppKey = apps.findSamePackage(key)?.key ?: key

// By the exact icon, as Home does: one package can have several, and only one of them hidden.
private fun visible(apps: List<AppInfo>?, hidden: Set<AppKey>) = apps.orEmpty().filter { it.key !in hidden }

/** The favourite apps in their order, without hidden and missing ones. */
@Composable
fun rememberFavourites(graph: Graph): List<PickedApp> {
    val layout by graph.layout.state.collectAsStateWithLifecycle()
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    return remember(layout, apps, hidden) {
        val known = visible(apps, hidden).associateBy { it.key }
        chosenFavourites(layout, hidden, graph::current).mapNotNull { chosen ->
            known[chosen.app]?.let { PickedApp(chosen.id, it, chosen.place, movable = chosen.place == null) }
        }
    }
}

/**
 * Where favourites are chosen and put in order. On Home, [state] says what changed and offers to undo it, and new apps
 * go on the page that shows.
 */
@Composable
fun FavouritesPicker(graph: Graph, onDismiss: () -> Unit, state: HomeState? = null) {
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val choices = remember(apps, hidden) { visible(apps, hidden) }
    val favourites = rememberFavourites(graph)
    val ticked = favourites.mapTo(mutableSetOf()) { it.app.key }
    val locked = appearance.pages.locked
    val byUse = appearance.list.sortByUse

    // Asked again at each change, because the lock can be turned on elsewhere while this is open.
    fun refused() = state?.refuseWhenLocked() ?: graph.appearance.value.pages.locked

    fun toggle(key: AppKey) {
        if (refused()) return
        // Read now, because a second quick tap comes before the ticks have caught up.
        val before = graph.layout.value
        // Every copy goes, also one kept under the name the app had before an update.
        val stored = chosenFavourites(before, emptySet(), graph::current).filter { it.app == key }.map { it.stored }.toSet()
        if (stored.isEmpty()) {
            if (state != null) state.addApp(key) else graph.layout.update { withFavourite(it, key, true) }
            return
        }
        graph.layout.update { layout -> stored.fold(layout) { now, old -> withFavourite(now, old, false) } }
        val after = graph.layout.value
        state?.show(
            Snack("Removed from home", "Undo") {
                // Only undo if nothing else changed since, or the undo would throw that change away.
                graph.layout.update { if (it == after) before else it }
            },
        )
    }

    fun move(rows: List<String>, id: String, to: Int) {
        if (!refused()) graph.layout.update { moveFavourite(it, id, rows, to) }
    }

    AppPicker(
        graph,
        "Favourite apps",
        choices,
        onDismiss,
        checked = { it.key in ticked },
        picked = favourites,
        onMove = if (byUse) null else ::move,
        note = when {
            locked -> "The layout is locked. Touch and hold Home, then choose Unlock layout."
            byUse -> "The list is sorted by use, so the order is set there."
            else -> null
        },
        enabled = !locked,
    ) { toggle(it.key) }
}
