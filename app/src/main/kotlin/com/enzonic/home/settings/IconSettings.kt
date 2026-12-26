package com.enzonic.home.settings

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.IconPack
import com.enzonic.home.graph
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.IconShape
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.DialogBarIcons
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SliderRow
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.focus.AppPicker
import com.enzonic.home.ui.focus.AppRow
import com.enzonic.home.ui.home.rememberIcon
import com.enzonic.home.ui.icons.IconSheet
import com.enzonic.home.ui.icons.renameApp
import com.enzonic.home.ui.theme.Styles
import kotlin.math.roundToInt

/** Icon pack, shape and size, and the apps the owner gave their own icon or name. */
@Composable
fun IconSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val styles by graph.appStyles.state.collectAsStateWithLifecycle()
    val spec = Styles.getValue(appearance.style)
    fun edit(change: (Appearance) -> Appearance) = graph.appearance.update(change)

    // A pack may have been installed or removed while the owner was away from this page.
    var visits by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        visits++
        onPauseOrDispose {}
    }
    val packs by produceState<List<IconPack>?>(null, visits, apps) { value = graph.iconPacks.installed() }
    val visible = apps.orEmpty().filter { it.key !in hidden }

    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }

    if (spec.textOnly) {
        ActionRow("Home pages show names only", detail = "These choices apply to all apps, search and folders", onClick = null)
    }

    SectionTitle("Icon pack")
    packs?.let { found ->
        Column(Modifier.selectableGroup()) {
            PackRow("None", "Each app's own icon", appearance.iconPack == null) { edit { it.copy(iconPack = null) } }
            found.forEach { pack ->
                PackRow(pack.label, null, appearance.iconPack == pack.pkg) { edit { it.copy(iconPack = pack.pkg) } }
            }
        }
        if (appearance.iconPack != null && found.none { it.pkg == appearance.iconPack }) {
            EmptyNote("The chosen icon pack isn't installed, so apps show their own icons.")
        } else if (found.isEmpty()) {
            EmptyNote("No icon packs are installed. Install one and it appears here.")
        }
    }

    // A few apps as they look with the choices on this page.
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        visible.take(PREVIEWS).forEach { app ->
            Box(Modifier.size(48.dp * appearance.iconScale)) {
                rememberIcon(graph, app)?.let { Image(it, app.label, Modifier.fillMaxSize()) }
            }
        }
    }

    SectionTitle("Look")
    ChoiceRow("Shape", IconShape.entries, appearance.shape ?: spec.shape, { it.title }) { s -> edit { it.copy(shape = s) } }
    val themed = if (Build.VERSION.SDK_INT >= 33) {
        "One colour for every app that offers it"
    } else {
        "Tints the background of simple icons. Apps' own one-colour icons need Android 13."
    }
    SwitchRow("Themed icons", appearance.themedIcons ?: spec.themedIcons, themed) { on -> edit { it.copy(themedIcons = on) } }
    SliderRow("Icon size", appearance.iconScale, 0.8f..1.2f, steps = 3, name = { "${(it * 100).roundToInt()}%" }) { size ->
        edit { it.copy(iconScale = (size * 10).roundToInt() / 10f) }
    }

    SectionTitle("Your own icons and names")
    visible.forEach { app ->
        val own = styles.entries[app.key.toString()] ?: return@forEach
        val detail = when {
            own.hasIcon && own.name != null -> "Own icon and name"
            own.hasIcon -> "Own icon"
            else -> "Own name"
        }
        AppRow(graph, app, Modifier.clickable(role = Role.Button) { editing = app.key.toString() }, detail)
    }
    ActionRow("Change an app's icon or name", icon = Glyphs.Edit) { picking = true }

    if (picking) {
        AppPicker(graph, "Choose an app", visible, { picking = false }) { app ->
            picking = false
            editing = app.key.toString()
        }
    }
    val app = visible.firstOrNull { it.key.toString() == editing }
    if (app != null) {
        val close = { editing = null }
        // A dialog, because this page scrolls and the sheet needs the whole screen.
        Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            DialogBarIcons(status = false)
            IconSheet(
                graph = graph,
                id = app.key.toString(),
                app = app.key,
                item = null,
                name = app.label,
                onName = { typed -> renameApp(graph, app.key, typed, app.originalLabel) },
                onDismiss = close,
            )
        }
    }
}

@Composable
private fun PackRow(title: String, detail: String?, selected: Boolean, onPick: () -> Unit) {
    ActionRow(
        title,
        Modifier.selectable(selected, role = Role.RadioButton, onClick = onPick),
        detail = detail,
        trailing = { RadioButton(selected, null) },
        onClick = null,
    )
}

private const val PREVIEWS = 5
