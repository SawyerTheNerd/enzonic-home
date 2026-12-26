package com.enzonic.home.apps

import android.os.Process
import com.enzonic.home.Graph
import com.enzonic.home.data.Store
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.children
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** [since] is the install time up to which apps have been dealt with; 0 while the setting is off. */
@Serializable
data class NewAppsState(val since: Long = 0)

/** What the choice of apps to add needs to know about one. [mine] is false for a work or private profile. */
data class InstalledApp(val key: AppKey, val installed: Long, val mine: Boolean)

/** The apps to put on home: installed after [since], not hidden and not there yet. One per package. */
fun newAppsFor(layout: Layout, apps: List<InstalledApp>, since: Long, hidden: Set<AppKey>, own: String): List<AppKey> {
    val there = layout.allItems().flatMap { listOf(it) + it.children }.filterIsInstance<AppItem>().map { it.app.pkg to it.app.user }.toSet()
    return apps.asSequence()
        .filter { it.mine && it.installed > since && it.key.pkg != own }
        .filter { it.key !in hidden && (it.key.pkg to it.key.user) !in there }
        .sortedBy { it.installed }
        .map { it.key }
        .distinctBy { it.pkg to it.user }
        .toList()
}

/** A file may only have one store per process. */
private object Seen {
    private var store: Store<NewAppsState>? = null

    @Synchronized
    fun of(graph: Graph): Store<NewAppsState> =
        store ?: graph.store("new-apps", NewAppsState.serializer(), NewAppsState()).also { store = it }
}

/** Notes when the setting was turned on, also while Home is covered by the settings screen. */
suspend fun watchNewAppsSetting(graph: Graph) {
    val seen = Seen.of(graph)
    graph.appearance.state.map { it.pages.addNewApps }.distinctUntilChanged().collect { on ->
        seen.update {
            if (!on) NewAppsState() else if (it.since == 0L) NewAppsState(System.currentTimeMillis()) else it
        }
    }
}

/**
 * Puts newly installed apps on home while the setting is on, and offers to take them off again. Run it only while Home
 * is on screen, so the offer is seen.
 */
suspend fun addNewApps(state: HomeState) {
    val graph = state.graph
    val seen = Seen.of(graph)
    combine(graph.apps.apps.filterNotNull(), seen.state) { apps, at -> apps to at.since }.collect { (apps, since) ->
        val newest = apps.maxOfOrNull { it.firstInstalled } ?: return@collect
        if (since == 0L || newest <= since) return@collect
        seen.update { if (it.since == 0L) it else NewAppsState(maxOf(it.since, newest)) }
        // With the pages locked nothing moves, and these apps are not brought back later.
        if (graph.appearance.value.pages.locked) return@collect

        val installed = apps.map { InstalledApp(it.key, it.firstInstalled, it.user == Process.myUserHandle()) }
        val added = mutableListOf<String>()
        val keys = mutableListOf<AppKey>()
        var oldPages = emptySet<String>()
        graph.layout.update { before ->
            // The update may run more than once, so what it collects starts over each time.
            added.clear()
            keys.clear()
            oldPages = before.pages.map { it.id }.toSet()
            newAppsFor(before, installed, since, graph.focus.hidden.value, graph.app.packageName).fold(before) { layout, key ->
                val item = AppItem(app = key)
                added += item.id
                keys += key
                LayoutOps.add(layout, item, fromPage = layout.mainPage)
            }
        }
        if (added.isEmpty()) return@collect
        val ids = added.toList()
        val pagesBefore = oldPages
        val name = apps.firstOrNull { it.key == keys.singleOrNull() }?.label
        state.show(
            Snack(if (name != null) "Added $name to home" else "Added ${ids.size} apps to home", "Undo") {
                state.edit { now ->
                    val without = ids.fold(now) { layout, id -> LayoutOps.remove(layout, id) }
                    // A page made for these apps goes with them.
                    without.copy(pages = without.pages.filterNot { it.id !in pagesBefore && it.items.isEmpty() })
                }
            },
        )
    }
}
