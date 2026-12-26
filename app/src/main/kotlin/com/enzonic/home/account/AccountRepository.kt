package com.enzonic.home.account

import android.util.Log
import com.enzonic.home.BuildConfig
import com.enzonic.home.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val SETTLE_MS = 5_000L

/** What the account page shows. [loaded] is false until the file has been read. */
data class AccountState(
    val loaded: Boolean = false,
    val signedIn: Boolean = false,
    val name: String = "",
    val email: String = "",
    val sync: SyncState = SyncState(),
    val canUndo: Boolean = false,
    val signingIn: Boolean = false,
    /** When the sign-in that is open in the browser began, 0 without one. */
    val waitingSince: Long = 0,
    val message: String? = null,
)

/** Enzonic sign-in and layout sync. Making one touches neither disk nor network. */
class AccountRepository(private val graph: Graph) {
    private val file = AccountFile(File(graph.app.filesDir, "home/account.json"))
    private val session by lazy { Session(AccountApi(graph.http), file, keystoreSealer(), BuildConfig.VERSION_NAME) }
    private val layoutSync by lazy {
        LayoutSync(
            session, file,
            LocalHome(
                read = { SyncDoc(layout = graph.layout.value, appearance = graph.appearance.value) },
                hidden = { graph.focus.config.value.hidden },
                swap = ::swap,
                flush = ::flush,
            ),
        )
    }

    private val current = MutableStateFlow(AccountState())
    val state: StateFlow<AccountState> = current.asStateFlow()
    val sync: StateFlow<SyncView> get() = layoutSync.view

    init {
        guarded {
            file.onChange = { publish() }
            publish()
            // Waits until Home has been still for a moment. The sync itself runs on its own, so a new edit can't cut it off.
            combine(graph.layout.state, graph.appearance.state) { layout, appearance -> layout to appearance }
                .drop(1)
                .collectLatest {
                    delay(SETTLE_MS)
                    guarded { layoutSync.onLocalChange() }
                }
        }
    }

    /** Cheap and safe to call every time Home comes to the front, signed in or not. */
    fun onHomeShown() {
        guarded {
            if (file.read().session == null) return@guarded
            session.loadProfile()
            layoutSync.onForeground()
        }
    }

    /** The sign-in page to open, or null with the reason in [state]. */
    suspend fun beginSignIn(): String? = withContext(Dispatchers.IO) {
        current.update { it.copy(message = null) }
        try {
            session.begin()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            current.update { it.copy(message = "Couldn't start sign-in. Check your connection and try again.") }
            null
        }
    }

    /** Whether a sign-in is open in the browser and can still be finished. Yes while that is not read yet, so none is lost. */
    fun waitsForBrowser(): Boolean =
        state.value.let { !it.loaded || System.currentTimeMillis() - it.waitingSince in 0..PENDING_MS }

    fun browserMissing() = current.update { it.copy(message = "No browser can open the sign-in page. Install one and try again.") }

    fun handleRedirect(uri: String) {
        guarded {
            current.update { it.copy(signingIn = true, message = null) }
            try {
                val result = session.complete(uri)
                if (result is SignIn.Failed) current.update { it.copy(message = result.message) }
                if (result == SignIn.Done) layoutSync.reset()
            } finally {
                current.update { it.copy(signingIn = false) }
            }
        }
    }

    fun signOut() {
        guarded {
            layoutSync.reset()
            session.signOut()
        }
    }

    fun setSync(on: Boolean) {
        guarded { if (on) layoutSync.enable() else layoutSync.disable() }
    }

    fun syncNow() {
        guarded { layoutSync.syncNow() }
    }

    fun useSaved() {
        guarded { layoutSync.useSaved() }
    }

    fun keepPhone() {
        guarded { layoutSync.keepPhone() }
    }

    fun deleteSaved() {
        guarded { layoutSync.deleteSaved() }
    }

    fun undo() {
        guarded { layoutSync.undo() }
    }

    private fun swap(expected: SyncDoc, next: SyncDoc): Boolean {
        if (graph.appearance.value != expected.appearance) return false
        var same = false
        graph.layout.update {
            same = it == expected.layout
            if (same) next.layout else it
        }
        if (!same) return false
        graph.appearance.update { next.appearance }
        // On disk before the caller notes that both sides agree: stopped in between, an old layout would pass for an edit.
        flush()
        return true
    }

    private fun flush() {
        val layout = graph.layout.flush()
        if (!graph.appearance.flush() || !layout) throw PhoneFull()
    }

    /** Reads inside the lock, so two changes at once can't leave the older one on screen. */
    @Synchronized
    private fun publish() {
        val data = file.read()
        val tokens = session.tokens(data)
        current.update {
            it.copy(
                loaded = true,
                signedIn = tokens != null,
                name = tokens?.name.orEmpty(),
                email = tokens?.email.orEmpty(),
                sync = data.sync,
                canUndo = data.previous != null,
                waitingSince = data.pending?.createdAt ?: 0,
                message = if (data.signedOutRemotely) "You were signed out of your Enzonic account. Sign in again." else it.message,
            )
        }
    }

    /** Nothing here may take Home down with it. */
    private fun guarded(work: suspend CoroutineScope.() -> Unit) {
        graph.scope.launch(Dispatchers.IO) {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The type only: messages can hold addresses or account details.
                Log.w("Account", "Account work failed: ${e.javaClass.simpleName}")
            }
        }
    }
}
