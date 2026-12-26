package com.enzonic.home.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.enzonic.home.Graph
import com.enzonic.home.focus.DayUsage
import com.enzonic.home.focus.barFraction
import com.enzonic.home.focus.chartTop
import com.enzonic.home.focus.readUsage
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.rememberUsageAccess
import java.time.format.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ChartHeight = 160.dp

/** The last seven days as one bar chart; the chosen day is listed app by app under it. */
@Composable
fun ScreenTimeDetail(graph: Graph) {
    val access = rememberUsageAccess()
    if (!access.granted) {
        SectionTitle("Screen time")
        EmptyNote("Allow usage access to see how long you use each app.") {
            Button(access.ask) { Text("Allow usage access") }
        }
        return
    }
    val context = LocalContext.current.applicationContext
    var reads by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reads++ }
    val week by produceState<List<DayUsage>?>(null, reads) { value = withContext(Dispatchers.IO) { context.readUsage(7) } }
    val days = week
    if (days == null) {
        EmptyNote("Loading screen time")
        return
    }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    // Home itself is never counted.
    val totals = days.map { day -> day.apps?.let { (it - graph.app.packageName).values.sum() } }
    val index = days.indexOfFirst { it.date.toString() == picked }.takeIf { it >= 0 } ?: days.lastIndex
    val day = days[index]
    val report = rememberScreenTime(graph, day.apps.orEmpty())

    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp).semantics(mergeDescendants = true) { heading() }) {
        Text(
            if (day.apps == null) "No data" else duration(report.total),
            style = MaterialTheme.typography.displaySmall,
        )
        Text(
            if (index == days.lastIndex) "Today" else dayName(day.date.dayOfWeek.value, TextStyle.FULL),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Chart(days, totals, index) { picked = days[it].date.toString() }

    when {
        day.apps == null -> EmptyNote("Android no longer has anything about this day.")
        report.total == 0L -> EmptyNote(if (index == days.lastIndex) "Nothing used yet today." else "Nothing was used this day.")
        else -> {
            SectionTitle("Apps")
            report.apps.forEach { AppTimeRow(it.label, it.time) }
            if (report.other > 0) AppTimeRow("Other apps", report.other)
        }
    }
}

@Composable
private fun Chart(days: List<DayUsage>, totals: List<Long?>, selected: Int, onPick: (Int) -> Unit) {
    val top = chartTop(totals.maxOf { it ?: 0 })
    // Three letters don't fit a seventh of a phone at large font sizes.
    val style = if (LocalDensity.current.fontScale > 1.3f) TextStyle.NARROW else TextStyle.SHORT
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 12.dp)) {
        Text(
            duration(top),
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
        HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = line)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEachIndexed { i, day ->
                val total = totals[i]
                val on = i == selected
                val spoken = dayName(day.date.dayOfWeek.value, TextStyle.FULL) + ", " + (total?.let(::duration) ?: "no data")
                Column(
                    Modifier.weight(1f)
                        .selectable(on, role = Role.Tab) { onPick(i) }
                        .semantics { contentDescription = spoken },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(ChartHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth(0.62f), contentAlignment = Alignment.BottomCenter) {
                            Box(
                                Modifier.widthIn(max = 28.dp).fillMaxWidth()
                                    .height(ChartHeight * barFraction(total, top))
                                    .background(
                                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
                                    ),
                            )
                        }
                    }
                    HorizontalDivider(color = line)
                    Text(
                        dayName(day.date.dayOfWeek.value, style),
                        Modifier.padding(vertical = 10.dp).clearAndSetSemantics {},
                        style = MaterialTheme.typography.labelMedium,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppTimeRow(label: String, time: Long) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = Edge, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Text(duration(time), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
