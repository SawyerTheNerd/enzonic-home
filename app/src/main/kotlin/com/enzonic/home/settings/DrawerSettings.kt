package com.enzonic.home.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppGroup
import com.enzonic.home.apps.Candidate
import com.enzonic.home.apps.Categories
import com.enzonic.home.apps.GroupKind
import com.enzonic.home.apps.GroupsData
import com.enzonic.home.apps.PlannedFolder
import com.enzonic.home.apps.holds
import com.enzonic.home.apps.title
import com.enzonic.home.graph
import com.enzonic.home.model.AppSort
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.DrawerLook
import com.enzonic.home.model.DrawerMode
import com.enzonic.home.model.PageEffect
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SliderRow
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.drawer.GroupEditor
import com.enzonic.home.ui.theme.Styles
import kotlin.math.roundToInt

private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

private fun percent(value: Float) = "${(value * 100).roundToInt()}%"

@Composable
fun DrawerSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val drawer = appearance.drawer
    val spec = Styles.getValue(appearance.style)
    fun edit(change: (DrawerLook) -> DrawerLook) = graph.appearance.update { it.copy(drawer = change(it.drawer)) }

    val mode = drawer.mode ?: spec.drawer
    val cells = !spec.textOnly && mode != DrawerMode.LIST

    ChoiceRow(
        "View", DrawerMode.entries, mode, { it.title },
        detail = if (spec.textOnly && mode == DrawerMode.GRID) "This style shows names, so the grid appears as a list" else null,
    ) { picked -> edit { it.copy(mode = picked) } }
    if (cells) {
        SliderRow(
            "Columns", drawer.columns.toFloat(),
            Appearance.DRAWER_COLUMNS.first.toFloat()..Appearance.DRAWER_COLUMNS.last.toFloat(),
            Appearance.DRAWER_COLUMNS.last - Appearance.DRAWER_COLUMNS.first - 1,
            { it.roundToInt().toString() },
        ) { value -> edit { it.copy(columns = value.roundToInt()) } }
    }
    SliderRow("Icon size", drawer.iconScale, 0.5f..2f, 14, ::percent) { value -> edit { it.copy(iconScale = value) } }
    if (cells) SwitchRow("Names under icons", drawer.labels) { on -> edit { it.copy(labels = on) } }
    SliderRow("Background", drawer.opacity, 0f..1f, 19, ::percent) { value -> edit { it.copy(opacity = value) } }
    SwitchRow("Card behind apps", drawer.cards) { on -> edit { it.copy(cards = on) } }
    if (mode == DrawerMode.PAGES) {
        ChoiceRow("Page effect", PageEffect.entries, drawer.effect, { it.title }) { picked -> edit { it.copy(effect = picked) } }
        SwitchRow("Endless pages", drawer.endless, "Swiping past the last page goes to the first") { on ->
            edit { it.copy(endless = on) }
        }
    }

    val data by graph.groups.state.collectAsStateWithLifecycle()

    SectionTitle("Order")
    ChoiceRow(
        "Sort by", AppSort.entries, drawer.sort, { it.title },
        detail = if (drawer.sort == AppSort.USE) "Counts apps opened from all apps and search. This stays on your phone." else null,
    ) { picked -> edit { it.copy(sort = picked) } }
    if (drawer.sort == AppSort.NAME) {
        SwitchRow("Letters at the side", drawer.letters, "Slide along them to jump") { on -> edit { it.copy(letters = on) } }
        if (drawer.letters) {
            DrawerAlphabetRows(appearance.list) { change -> graph.appearance.update { it.copy(list = change(it.list)) } }
        }
    }
    SwitchRow("Suggested apps", drawer.suggestions, "The ones you open most. Hold one to leave it out.") { on ->
        edit { it.copy(suggestions = on) }
    }
    if (drawer.suggestions && data.unsuggested.isNotEmpty()) {
        ActionRow(
            "Suggest left-out apps again",
            icon = Glyphs.Apps,
            detail = count(data.unsuggested.size, "app") + " left out",
        ) { graph.groups.update { it.copy(unsuggested = emptyList()) } }
    }

    SectionTitle("Search")
    SwitchRow("Search field", drawer.search, "At the bottom, within reach") { on -> edit { it.copy(search = on) } }
    if (drawer.search) {
        SwitchRow("Keyboard at once", drawer.keyboard, "Start typing as soon as all apps opens") { on -> edit { it.copy(keyboard = on) } }
    }

    SectionTitle("When you come back")
    SwitchRow("Keep your place", drawer.remember, "Open on the same tab and position as last time") { on ->
        edit { it.copy(remember = on) }
    }
    SwitchRow("Close after opening an app", drawer.close) { on -> edit { it.copy(close = on) } }

    Groupings(host, data)
}

/** The tabs and folders, and sorting apps into folders. */
@Composable
private fun Groupings(host: SettingsActivity, data: GroupsData) {
    val graph = host.graph
    val all by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val installed = remember(all) { all.orEmpty().mapTo(HashSet()) { it.key } }
    val visible = remember(all, hidden) { all.orEmpty().filter { it.key !in hidden } }
    // Saved, so that turning the phone doesn't drop the editor and leave a new group behind with nothing in it.
    var editing by rememberSaveable { mutableStateOf<Pair<GroupKind, String>?>(null) }
    var preview by remember { mutableStateOf<List<PlannedFolder>?>(null) }
    // Everything before and after the last big change. Undo is offered for as long as nothing else has changed.
    var undo by remember { mutableStateOf<Pair<GroupsData, GroupsData>?>(null) }

    @Composable
    fun rows(kind: GroupKind, groups: List<AppGroup>) {
        for (group in groups) {
            val members = visible.count { group.holds(it.key, installed) }
            ActionRow(
                group.title(kind),
                icon = if (kind == GroupKind.TAB) Glyphs.Apps else Glyphs.Edit,
                detail = count(members, "app"),
            ) { editing = kind to group.id }
        }
    }

    SectionTitle("Tabs")
    rows(GroupKind.TAB, data.tabs)
    ActionRow("New tab", icon = Glyphs.Apps, detail = "A second view of the apps you choose") {
        editing = GroupKind.TAB to graph.groups.create(GroupKind.TAB)
    }

    SectionTitle("Folders")
    rows(GroupKind.FOLDER, data.folders)
    ActionRow("New folder", icon = Glyphs.Edit, detail = "Keeps its apps out of the main list") {
        editing = GroupKind.FOLDER to graph.groups.create(GroupKind.FOLDER)
    }
    ActionRow("Sort into folders", icon = Glyphs.Apps, detail = "Groups your apps by what they are for") {
        // Work apps have their own tab, so they are left there.
        val candidates = visible.filter { !it.isWork }.map { Candidate(it.key, it.category) }
        preview = Categories.plan(candidates, graph.groups.value.folders, installed)
    }
    undo?.takeIf { it.second == data }?.let { (before, _) ->
        ActionRow("Undo the last change to folders and tabs", icon = Glyphs.Close) {
            graph.groups.update { before }
            undo = null
        }
    }

    preview?.let { plan ->
        val names = remember(visible) { visible.associate { it.key to it.label } }
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Sort into folders") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (plan.isEmpty()) Text("There is nothing more to sort.")
                    for (folder in plan) {
                        val apps = folder.apps.mapNotNull { names[it] }.joinToString(", ")
                        val heading = if (folder.existing == null) "New folder ${folder.name}" else "Add to ${folder.name}"
                        Text("$heading: $apps\n")
                    }
                }
            },
            confirmButton = {
                if (plan.isNotEmpty()) {
                    TextButton({
                        val before = graph.groups.value
                        graph.groups.update { Categories.apply(it, plan) }
                        undo = before to graph.groups.value
                        preview = null
                    }) { Text("Sort") }
                }
            },
            dismissButton = { TextButton({ preview = null }) { Text(if (plan.isEmpty()) "Close" else "Cancel") } },
        )
    }

    editing?.let { (kind, id) ->
        GroupEditor(graph, kind, id, onClose = { editing = null }) { before -> undo = before to graph.groups.value }
    }
}
