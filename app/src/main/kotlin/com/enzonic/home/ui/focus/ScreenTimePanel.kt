package com.enzonic.home.ui.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.focus.ScreenTime
import com.enzonic.home.focus.screenTime
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.quietClick
import com.enzonic.home.ui.rememberUsageAccess
import java.time.LocalDate

/** [used] with the names this phone may show. */
@Composable
fun rememberScreenTime(graph: Graph, used: Map<String, Long>): ScreenTime {
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    return remember(used, apps, hidden) {
        screenTime(
            used,
            // Android only reports use for Home's own profile, so work copies are not looked at.
            apps.orEmpty().filter { !it.isWork }.associate { it.key.pkg to it.label },
            hidden.map { it.pkg }.toSet(),
            graph.app.packageName,
        )
    }
}

/** Screen time today, for a home page or the feed. */
@Composable
fun ScreenTimePanel(state: HomeState, modifier: Modifier) {
    val access = rememberUsageAccess()
    val usage by state.graph.focus.usage.collectAsStateWithLifecycle()
    val today = usage?.takeIf { it.day == LocalDate.now() }
    val report = rememberScreenTime(state.graph, today?.apps.orEmpty())
    val quiet = LocalContentColor.current.copy(alpha = 0.75f)

    val open = {
        if (access.granted) {
            state.graph.focus.openScreenTime = true
            state.openSettings("focus")
        } else {
            access.ask()
        }
    }
    Column(
        modifier.quietClick(if (access.granted) "See screen time" else "Allow usage access", open),
        verticalArrangement = Arrangement.Center,
    ) {
        val (title, detail) = when {
            !access.granted -> "Screen time" to "Tap to allow usage access"
            today == null -> "Screen time" to "Loading"
            else -> "${duration(report.total)} today" to
                (report.apps.firstOrNull()?.let { "${it.label}, ${duration(it.time)}" } ?: "Screen time")
        }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
