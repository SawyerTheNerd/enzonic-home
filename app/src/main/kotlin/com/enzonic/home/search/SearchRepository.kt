package com.enzonic.home.search

import android.content.Intent
import android.content.pm.PackageManager
import android.os.CancellationSignal
import com.enzonic.home.Graph
import com.enzonic.home.apps.Match
import com.enzonic.home.data.text
import com.enzonic.home.model.AppKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** How apps are shown among the results. */
@Serializable
enum class SearchLook(val title: String) { ROW("One row"), LIST("List") }

/** What search looks through and how it shows it. Apps are always on. */
@Serializable
data class SearchSettingsData(
    val shortcuts: Boolean = true,
    val contacts: Boolean = true,
    val lists: Boolean = true,
    val settings: Boolean = true,
    val calculator: Boolean = true,
    val web: Boolean = true,
    val engine: Engine = Engine.DUCKDUCKGO,
    /** False once "Search your contacts too" has been dismissed. */
    val offerContacts: Boolean = true,
    val look: SearchLook = SearchLook.ROW,
    val weather: Boolean = true,
    /** Off until asked for: it sends what is typed to the engine. */
    val suggestions: Boolean = false,
    val unmeteredOnly: Boolean = false,
    /** Read only where calendar access was already given. */
    val events: Boolean = true,
)

/** An app opened from search, and how often. */
@Serializable
data class Opened(val app: AppKey, val count: Int)

const val HISTORY_CAP = 100
private const val SUGGESTIONS_BYTES = 64_000L

/** [history] is newest first. */
fun opened(history: List<Opened>, app: AppKey): List<Opened> {
    val count = history.firstOrNull { it.app == app }?.count ?: 0
    return (listOf(Opened(app, count + 1)) + history.filter { it.app != app }).take(HISTORY_CAP)
}

/** [Match.rank] with one more rule: between equally good matches, the one opened more often wins. */
fun <T> rankByOpens(
    items: List<T>,
    query: String,
    name: (T) -> String,
    also: (T) -> String? = { null },
    opens: (T) -> Int,
): List<T> = items
    .map { it to Match.score(name(it), also(it), query) }
    .filter { it.second > 0 }
    .sortedWith(
        compareByDescending<Pair<T, Int>> { it.second }.thenByDescending { opens(it.first) }.thenBy { name(it.first).length },
    )
    .map { it.first }

/** For when nothing matches: names that start like [query] but for one letter wrong, missing, extra or swapped. */
fun <T> nearMisses(
    items: List<T>,
    query: String,
    name: (T) -> String,
    also: (T) -> String? = { null },
    opens: (T) -> Int,
): List<T> {
    val typed = Match.fold(query).trim()
    if (typed.length < 4) return emptyList()
    return items
        .filter { item ->
            listOfNotNull(name(item), also(item)).any { Match.fold(it).let { full -> (full.split(' ') + full).any { w -> startsNearly(w, typed) } } }
        }
        .sortedWith(compareByDescending<T> { opens(it) }.thenBy { name(it).length })
}

private fun startsNearly(word: String, typed: String) =
    (typed.length - 1..typed.length + 1).any { it <= word.length && oneSlip(word.take(it), typed) }

private fun oneSlip(a: String, b: String): Boolean {
    val i = a.commonPrefixWith(b).length
    return when (a.length - b.length) {
        0 -> a == b || a.substring(i + 1) == b.substring(i + 1) ||
            (i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2))
        1 -> a.substring(i + 1) == b.substring(i)
        -1 -> a.substring(i) == b.substring(i + 1)
        else -> false
    }
}

/** Search settings and what was opened from search before. */
class SearchRepository(private val graph: Graph) {
    val settings = graph.store("search", SearchSettingsData.serializer(), SearchSettingsData())

    /** Kept apart from the settings: it says which apps someone uses. */
    val history = graph.store("search-history", ListSerializer(Opened.serializer()), emptyList())

    fun record(app: AppKey) = history.update { opened(it, app) }

    fun clearHistory() = history.update { emptyList() }

    /** The Android settings pages this phone can open. Null until [androidPages] has looked. */
    @Volatile
    var knownPages: List<SettingHit>? = null
        private set

    suspend fun androidPages(): List<SettingHit> = knownPages ?: withContext(Dispatchers.IO) {
        openablePages(androidSettings) { action ->
            // A failed question is not a no.
            runCatching {
                graph.app.packageManager.resolveActivity(Intent(action), PackageManager.MATCH_DEFAULT_ONLY) != null
            }.getOrDefault(true)
        }
    }.also { knownPages = it }

    // Only the engine's own address is asked: a redirect elsewhere is not followed.
    private val suggestClient by lazy {
        graph.http.newBuilder().followRedirects(false).followSslRedirects(false).callTimeout(5, TimeUnit.SECONDS).build()
    }

    /** Empty when offline or the engine answers with something else. Cancelling also stops the request. */
    suspend fun suggestions(engine: Engine, query: String): List<String> = suspendCancellableCoroutine { waiting ->
        val call = suggestClient.newCall(Request.Builder().url(engine.suggestUrl(query)).build())
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resume(emptyList())

            override fun onResponse(call: Call, response: Response) {
                val found = response.use {
                    runCatching { if (it.isSuccessful) parseSuggestions(it.text(SUGGESTIONS_BYTES), query) else emptyList() }
                }
                waiting.resume(found.getOrDefault(emptyList()))
            }
        })
    }

    /** Empty without permission or when the provider fails. Cancelling also stops the query. */
    suspend fun contacts(query: String): List<Contact> = suspendCancellableCoroutine { waiting ->
        val signal = CancellationSignal()
        waiting.invokeOnCancellation { signal.cancel() }
        graph.scope.launch(Dispatchers.IO) {
            waiting.resume(runCatching { graph.app.findContacts(query, signal) }.getOrDefault(emptyList()))
        }
    }
}
