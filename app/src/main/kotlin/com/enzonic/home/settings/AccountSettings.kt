package com.enzonic.home.settings

import android.net.Uri
import android.text.format.DateUtils
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.enzonic.home.account.AccountRepository
import com.enzonic.home.account.AccountState
import com.enzonic.home.account.Question
import com.enzonic.home.account.SyncView
import com.enzonic.home.account.UNAVAILABLE
import com.enzonic.home.graph
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.openWeb
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** What goes to the account and what never does, said the same way signed in or out. */
private const val SENT = "Sync sends your home pages, dock, folders, style, gestures and other Home settings."
private const val KEPT = "Hidden apps, which apps are locked, notes, tasks, calendar, notifications and screen time are never sent to Enzonic."

@Composable
fun AccountSettings(host: SettingsActivity) {
    val account = host.graph.account
    val state by account.state.collectAsStateWithLifecycle()
    when {
        !state.loaded -> EmptyNote("Loading your account")
        !state.signedIn -> SignedOutPage(host, account, state)
        else -> SignedInPage(account, state)
    }
}

@Composable
private fun SignedOutPage(host: SettingsActivity, account: AccountRepository, state: AccountState) {
    Lead(
        "Not signed in",
        "An account can save your home layout and move it to another phone. Home works fully without an account.",
    )
    state.message?.let { Note(it, error = true) }
    MainButton(if (state.signingIn) "Signing in" else "Sign in", enabled = !state.signingIn) {
        host.lifecycleScope.launch {
            val url = account.beginSignIn() ?: return@launch
            val opened = runCatching { CustomTabsIntent.Builder().build().launchUrl(host, Uri.parse(url)) }.isSuccess
            if (!opened && !host.openWeb(url)) account.browserMissing()
        }
    }
    SectionTitle("What is sent")
    Note(SENT)
    Note(KEPT)
}

/** Who is signed in, large, at the top. */
@Composable
private fun Lead(title: String, text: String?) {
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp).semantics(mergeDescendants = true) { heading() }) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        if (text != null) {
            Text(
                text,
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SignedInPage(account: AccountRepository, state: AccountState) {
    val view by account.sync.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Lead(state.name.ifBlank { "Signed in" }, state.email.ifBlank { null })
    state.message?.let { Note(it, error = true) }

    SectionTitle("Layout sync")
    SwitchRow("Sync layout", state.sync.enabled, SENT) { account.setSync(it) }
    Note(KEPT)
    Status(state, view)
    view.question?.let { Choice(it, account) }
    if (state.sync.enabled && view.question == null) {
        // Trying again is also how to find out that the service has arrived.
        val label = if (state.sync.unsupported) "Check again" else "Sync now"
        ActionRow(label, icon = Glyphs.Refresh, enabled = !view.busy) { account.syncNow() }
    }
    if (state.canUndo) {
        ActionRow("Undo", detail = "Go back to the layout this phone had before the saved one") { account.undo() }
    }
    // There is no copy to delete on a service that can't keep one yet.
    if (!state.sync.unsupported) {
        ActionRow("Delete the saved copy", detail = "Removes the layout from your account and turns sync off", enabled = !view.busy) {
            confirmDelete = true
        }
    }

    SectionTitle("Account")
    ActionRow("Sign out", detail = "Your home screen stays as it is") { account.signOut() }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete the saved copy?") },
            text = { Text("The layout saved in your account is removed and sync turns off. This phone keeps its layout.") },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    account.deleteSaved()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Status(state: AccountState, view: SyncView) {
    val sync = state.sync
    val text = when {
        view.busy -> "Syncing"
        sync.unsupported -> UNAVAILABLE
        view.message != null -> view.message
        view.question != null -> null
        !sync.enabled -> null
        sync.lastSyncedAt == null -> "Not synced yet"
        else -> "Last synced " + DateUtils.getRelativeTimeSpanString(sync.lastSyncedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    }
    if (text != null) Note(text)
}

/** Both this phone and the account have a layout. */
@Composable
private fun Choice(question: Question, account: AccountRepository) {
    val saved = listOfNotNull(
        question.savedAt?.let(::localTime)?.let { "on $it" },
        question.device.ifBlank { null }?.let { "from: $it" },
    ).joinToString(", ")
    Note("Your account has a saved layout that differs from this phone's." + if (saved.isEmpty()) "" else " Saved $saved.")
    ActionRow("Use the saved layout", icon = Glyphs.Refresh, detail = "Replaces the layout on this phone. You can undo it") { account.useSaved() }
    ActionRow("Keep this phone's layout", icon = Glyphs.Home, detail = "Replaces the saved copy") { account.keepPhone() }
}

private fun localTime(iso: String): String? = runCatching {
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())
        .format(Instant.parse(iso))
}.getOrNull()

@Composable
private fun Note(text: String, error: Boolean = false) {
    Text(
        text,
        Modifier.padding(horizontal = Edge, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
