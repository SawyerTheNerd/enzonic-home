package com.enzonic.home.ui.home

import android.appwidget.AppWidgetManager
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.enzonic.home.graph
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.ui.BarIcons
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.theme.HomeTheme
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.widgets.ReservedWidget

/** Asks before another app puts a shortcut or widget on the home screen. */
class PinActivity : ComponentActivity() {
    private var widgetId: Int? = null
    private var onAllowed: (Int) -> Unit = {}
    private val allowWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = widgetId ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) onAllowed(id) else dropWidget()
    }

    /** Gives back a widget id that never reached the home screen. */
    private fun dropWidget() {
        widgetId?.let {
            runCatching { graph.widgets.release(it) }
            forget(it)
        }
        widgetId = null
    }

    private fun forget(id: Int) = graph.reservedWidgets.update { all -> all.filterNot { it.widgetId == id } }

    override fun onDestroy() {
        if (isFinishing) dropWidget()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        widgetId?.let { outState.putInt(WIDGET, it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        widgetId = savedInstanceState?.getInt(WIDGET, 0)?.takeIf { it != 0 }
        val launcherApps = getSystemService(LauncherApps::class.java)
        // Any app can start this screen, with anything in the intent.
        val request = runCatching { launcherApps.getPinItemRequest(intent)?.takeIf { it.isValid } }.getOrNull() ?: return finish()
        val shortcut = request.shortcutInfo
        val widget = request.getAppWidgetProviderInfo(this)
        val owner = shortcut?.userHandle ?: widget?.profile
        if (owner != null && graph.apps.inPrivateSpace(owner)) {
            Toast.makeText(this, "Apps in the private space can't be added to home", Toast.LENGTH_LONG).show()
            return finish()
        }
        val pkg = shortcut?.`package` ?: widget?.provider?.packageName ?: return finish()
        val label = (shortcut?.shortLabel ?: widget?.loadLabel(packageManager))?.toString().orEmpty()
        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)) }.getOrDefault(pkg)
        val picture = runCatching {
            shortcut?.let { launcherApps.getShortcutIconDrawable(it, 0) } ?: widget?.loadPreviewImage(this, 0) ?: widget?.loadIcon(this, 0)
        }.getOrNull()

        fun done(added: Boolean) {
            Toast.makeText(this, if (added) "Added to home" else "$app took the request back", Toast.LENGTH_SHORT).show()
            finish()
        }

        // Android expects the widget to be connected to its id already when Home accepts the request.
        onAllowed = fun(id: Int) {
            val info = widget ?: return finish()
            val added = runCatching { request.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }) }.getOrDefault(false)
            if (added) {
                widgetId = null
                val metrics = resources.displayMetrics
                // The home pages aren't on screen here, so estimate the cell size from the whole screen.
                val (w, h) = graph.widgetSpan(info, metrics.widthPixels.toFloat(), metrics.heightPixels * 0.75f)
                val item = WidgetItem(provider = info.provider.flattenToString(), label = label, user = graph.apps.serial(info.profile), widgetId = id)
                graph.layout.update { withWidget(it, item, w, h, graph.listHome) }
                // Only now: until the layout holds the id, this is what keeps it from being freed.
                forget(id)
            }
            done(added)
        }

        fun add() {
            if (shortcut != null) {
                val item = acceptShortcut(graph, request)
                if (item != null) graph.layout.update { LayoutOps.add(it, item) }
                return done(item != null)
            }
            val info = widget ?: return finish()
            if (widgetId != null) return
            runCatching {
                val id = graph.widgets.allocate().also { widgetId = it }
                // On disk, since Android may end Home while its question is in front.
                graph.reservedWidgets.update { it + ReservedWidget(id, System.currentTimeMillis()) }
                if (graph.widgets.bind(id, info)) onAllowed(id) else allowWidget.launch(graph.widgets.bindIntent(id, info))
            }.onFailure {
                Toast.makeText(this, "This widget couldn't be added", Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        setContent {
            HomeTheme(graph.appearance.value) {
                BarIcons(dark = false, navigation = !LocalLook.current.dark)
                BottomPanel(::finish) {
                    Text(
                        "Add to home?",
                        Modifier.fillMaxWidth().padding(horizontal = Edge),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    remember { picture?.let { runCatching { it.toBitmap(it.intrinsicWidth.coerceIn(96, 720), it.intrinsicHeight.coerceIn(96, 540)).asImageBitmap() }.getOrNull() } }
                        ?.let { Image(it, null, Modifier.padding(20.dp).size(if (shortcut != null) 72.dp else 140.dp).align(Alignment.CenterHorizontally)) }
                    Text(label, Modifier.fillMaxWidth().padding(horizontal = Edge), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text(
                        "From $app",
                        Modifier.fillMaxWidth().padding(horizontal = Edge),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Row(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(12.dp, Alignment.End)) {
                        TextButton(::finish) { Text("Cancel") }
                        Button(::add) { Text("Add") }
                    }
                }
            }
        }
    }

    private companion object {
        const val WIDGET = "widget"
    }
}
