package com.enzonic.home.ui.drawer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack

/** The private tab while the space is locked. Android asks who it is, and says nothing about what is inside. */
@Composable
internal fun LockedSpace(state: HomeState) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmptyNote("Your private space is locked")
        Button({ setLocked(state, false) }) { Text("Unlock") }
    }
}

@Composable
internal fun LockSpaceButton(state: HomeState) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterEnd) {
        TextButton({ setLocked(state, true) }) { Text("Lock private space") }
    }
}

private fun setLocked(state: HomeState, locked: Boolean) {
    if (!state.graph.apps.setPrivateSpaceLocked(locked)) {
        state.show(Snack(if (locked) "Could not lock the private space" else "Make Home your default home app to open the private space"))
    }
}
