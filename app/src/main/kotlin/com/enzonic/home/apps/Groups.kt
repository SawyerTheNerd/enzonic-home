package com.enzonic.home.apps

import com.enzonic.home.Graph
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.newId
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** A tab or a folder of all apps. The order of [apps] doesn't matter: all apps shows them in its own order. */
@Serializable
data class AppGroup(val id: String, val name: String, val apps: List<AppKey> = emptyList())

/** A tab is a second view of some apps; a folder takes its apps out of the main list. An app is in one folder at most. */
enum class GroupKind(val title: String) { TAB("Tab"), FOLDER("Folder") }

/** [unsuggested] are the apps someone removed from the suggestions. */
@Serializable
data class GroupsData(
    val tabs: List<AppGroup> = emptyList(),
    val folders: List<AppGroup> = emptyList(),
    val unsuggested: List<AppKey> = emptyList(),
) {
    fun of(kind: GroupKind) = if (kind == GroupKind.TAB) tabs else folders

    fun find(kind: GroupKind, id: String) = of(kind).firstOrNull { it.id == id }

    private fun with(kind: GroupKind, groups: List<AppGroup>) =
        if (kind == GroupKind.TAB) copy(tabs = groups) else copy(folders = groups)

    fun add(kind: GroupKind, group: AppGroup) = with(kind, of(kind) + group)

    fun rename(kind: GroupKind, id: String, name: String) =
        with(kind, of(kind).map { if (it.id == id) it.copy(name = name.take(NAME_CAP)) else it })

    fun delete(kind: GroupKind, id: String) = with(kind, of(kind).filter { it.id != id })

    /** Moves a tab or folder [by] places, staying inside the list. */
    fun move(kind: GroupKind, id: String, by: Int): GroupsData {
        val list = of(kind).toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return this
        val group = list.removeAt(from)
        list.add((from + by).coerceIn(0, list.size), group)
        return with(kind, list)
    }

    /**
     * Puts [key] into a group or takes it out. [installed] lets an app whose activity was renamed by an update count as
     * the same one. Members that can't be seen right now, such as hidden ones, are left as they are.
     */
    fun toggle(kind: GroupKind, id: String, key: AppKey, installed: Set<AppKey>): GroupsData {
        val group = find(kind, id) ?: return this
        val had = group.holds(key, installed)
        return with(
            kind,
            of(kind).map {
                when {
                    it.id == id -> it.copy(apps = if (had) it.without(key, installed) else it.apps + key)
                    kind == GroupKind.FOLDER && !had -> it.copy(apps = it.without(key, installed))
                    else -> it
                }
            },
        )
    }

    /** Puts all of [keys] into a group. Unlike [toggle], one that is already there stays. */
    fun put(kind: GroupKind, id: String, keys: List<AppKey>, installed: Set<AppKey>): GroupsData =
        keys.fold(this) { data, key ->
            val group = data.find(kind, id)
            if (group == null || group.holds(key, installed)) data else data.toggle(kind, id, key, installed)
        }

    fun withoutPackage(pkg: String, user: Long): GroupsData {
        fun List<AppGroup>.clean() = map { g -> g.copy(apps = g.apps.filterNot { it.pkg == pkg && it.user == user }) }
        return copy(
            tabs = tabs.clean(),
            folders = folders.clean(),
            unsuggested = unsuggested.filterNot { it.pkg == pkg && it.user == user },
        )
    }

    companion object {
        const val NAME_CAP = 30
    }
}

/** Whether [key] is in the group, also under an activity name that is no longer installed. */
fun AppGroup.holds(key: AppKey, installed: Set<AppKey>): Boolean =
    key in apps || apps.any { it.pkg == key.pkg && it.user == key.user && it !in installed }

private fun AppGroup.without(key: AppKey, installed: Set<AppKey>) =
    apps.filterNot { it == key || (it.pkg == key.pkg && it.user == key.user && it !in installed) }

/** A group may have no name while it is being typed. */
fun AppGroup.title(kind: GroupKind) = name.ifBlank { kind.title }

/** Tabs and folders of the all-apps screen. Stays on this phone. */
class Groups(private val graph: Graph) {
    private val store = graph.store("app-groups", GroupsData.serializer(), GroupsData())
    val state: StateFlow<GroupsData> = store.state
    val value: GroupsData get() = store.value

    init {
        // Only a real uninstall removes an app. One that is merely missing, such as in a paused profile, stays.
        graph.scope.launch { graph.apps.removed.collect { gone -> update { it.withoutPackage(gone.pkg, gone.user) } } }
    }

    fun update(change: (GroupsData) -> GroupsData) = store.update(change)

    /** Returns the new group's id. */
    fun create(kind: GroupKind, name: String = ""): String {
        val id = newId()
        update { it.add(kind, AppGroup(id, name)) }
        return id
    }
}
