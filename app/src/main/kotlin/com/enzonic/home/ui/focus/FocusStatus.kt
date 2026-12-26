package com.enzonic.home.ui.focus

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.enzonic.home.ui.Edge

/** What is on now, said large with the way to end it, the same in the panel and in settings. */
@Composable
fun FocusStatus(title: String, detail: String, onStop: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text(
            detail,
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onStop != null) Button(onStop, Modifier.padding(top = 12.dp)) { Text("Turn focus off") }
    }
}
