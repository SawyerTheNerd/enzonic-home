package com.enzonic.home.feed

import android.util.Log
import android.util.Xml
import com.enzonic.home.Graph
import com.enzonic.home.data.fetch
import com.enzonic.home.data.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import java.time.ZoneId

/** The last forecast, kept so it can be shown offline. [key] is the address it came from. */
@Serializable
data class WeatherCache(
    val key: String = "",
    val points: List<WeatherPoint> = emptyList(),
    val fetchedAt: Long = 0,
    val expires: Long = 0,
    val lastModified: String? = null,
    val retryAt: Long = 0,
    val failures: Int = 0,
    val problem: WeatherProblem? = null,
)

@Serializable
enum class WeatherProblem { OFFLINE, SERVER }

/** What one news address last gave, so a 304 or an outage keeps its headlines. */
@Serializable
data class SourceCache(
    val items: List<NewsItem> = emptyList(),
    val etag: String? = null,
    val lastModified: String? = null,
    val checkedAt: Long = 0,
    val failed: Boolean = false,
    /** The last try never reached the server, so the next one comes sooner. */
    val offline: Boolean = false,
)

@Serializable
data class NewsCache(val sources: Map<String, SourceCache> = emptyMap())

/** What the daily feed and its panels show. */
class FeedRepository(private val graph: Graph) {
    val config = graph.store("feed", FeedConfig.serializer(), FeedConfig())
    val lists = graph.store("lists", FeedLists.serializer(), FeedLists())

    // Read from disk the first time somebody looks, which the flows below do off the main thread.
    private val weatherStore by lazy { graph.store("weather", WeatherCache.serializer(), WeatherCache()) }
    private val newsStore by lazy { graph.store("news", NewsCache.serializer(), NewsCache()) }

    val weather: Flow<WeatherCache> = flow { emitAll(weatherStore.state) }.flowOn(Dispatchers.IO)
    val news: Flow<NewsCache> = flow { emitAll(newsStore.state) }.flowOn(Dispatchers.IO)

    private val busy = MutableStateFlow(false)
    val newsBusy: StateFlow<Boolean> = busy.asStateFlow()

    private val weatherLock = Mutex()
    private val newsLock = Mutex()

    /** Redirects from https to plain http are not followed. */
    private val web by lazy { graph.http.newBuilder().followSslRedirects(false).build() }

    /** Asks MET Norway for a forecast, but never before the last answer expired. */
    suspend fun refreshWeather(): Unit = weatherLock.withLock {
        withContext(Dispatchers.IO) {
            val place = config.value.place ?: return@withContext
            val url = forecastUrl(place.lat, place.lon)
            val old = weatherStore.value.takeIf { it.key == url } ?: WeatherCache(key = url)
            val now = System.currentTimeMillis()
            if (stillWaiting(old.expires, now) || stillWaiting(old.retryAt, now)) return@withContext
            val request = Request.Builder().url(url).apply {
                if (old.points.isNotEmpty()) old.lastModified?.let { header("If-Modified-Since", it) }
            }.build()
            val result = try {
                graph.http.fetch(request) { response ->
                    val fresh = old.copy(
                        fetchedAt = now,
                        expires = expiresAt(response.headers.getDate("Expires")?.time, now),
                        retryAt = 0,
                        failures = 0,
                        problem = null,
                    )
                    when {
                        response.code == 304 -> fresh
                        response.isSuccessful -> fresh.copy(
                            points = keepEarlierToday(
                                old.points,
                                parseForecast(response.text()).also { require(it.isNotEmpty()) { "Empty forecast" } },
                                ZoneId.systemDefault(),
                                now,
                            ),
                            lastModified = response.header("Last-Modified"),
                        )
                        else -> old.failed(now, response.header("Retry-After")?.toLongOrNull())
                    }
                }
            } catch (e: IOException) {
                // Leaving Home cuts the request off, which is not being offline.
                currentCoroutineContext().ensureActive()
                // Offline is nobody's fault: try again in a minute.
                old.copy(retryAt = now + 60_000, problem = WeatherProblem.OFFLINE)
            } catch (e: IllegalArgumentException) {
                Log.w("Feed", "Unreadable forecast", e)
                old.failed(now, null)
            }
            weatherStore.update { result }
        }
    }

    private fun WeatherCache.failed(now: Long, retryAfter: Long?) = copy(
        failures = failures + 1,
        retryAt = now + backoffMillis(failures + 1, retryAfter),
        problem = WeatherProblem.SERVER,
    )

    /** Fetches the sources that are due (see [newsDue]), or all of them when [force] is set. */
    suspend fun refreshNews(force: Boolean = false): Unit = newsLock.withLock {
        withContext(Dispatchers.IO) {
            val sources = config.value.sources
            val cache = newsStore.value.sources
            val now = System.currentTimeMillis()
            val due = sources.filter { force || cache[it.url]?.let { old -> newsDue(old.checkedAt, old.offline, now) } != false }
            if (due.isEmpty()) return@withContext
            busy.value = true
            try {
                val answers = coroutineScope {
                    due.map { source -> async { source.url to check(source, cache[source.url] ?: SourceCache(), now) } }.awaitAll()
                }
                newsStore.update { stored ->
                    val wanted = config.value.sources.map { it.url }.toSet()
                    NewsCache((stored.sources + answers).filterKeys { it in wanted })
                }
            } finally {
                busy.value = false
            }
        }
    }

    private suspend fun check(source: NewsSource, old: SourceCache, now: Long): SourceCache {
        val failed = old.copy(checkedAt = now, failed = true, offline = false)
        return try {
            val request = Request.Builder().url(source.url).apply {
                old.etag?.let { header("If-None-Match", it) }
                old.lastModified?.let { header("If-Modified-Since", it) }
            }.build()
            web.fetch(request) { response ->
                if (response.code == 304) return@fetch old.copy(checkedAt = now, failed = false, offline = false)
                if (!response.isSuccessful) return@fetch failed
                val feed = parseFeed(response.text(), newParser(), response.request.url.toString()) ?: return@fetch failed
                SourceCache(
                    feed.items.take(MAX_NEWS).map { it.copy(source = source.title) },
                    response.header("ETag"),
                    response.header("Last-Modified"),
                    now,
                )
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            failed.copy(offline = e is UnknownHostException || e is SocketException || e is InterruptedIOException)
        } catch (e: IllegalArgumentException) {
            failed
        }
    }

    /** Adds the feed at [input], or the one a web page there names. Returns what went wrong, or null. */
    suspend fun addSource(input: String): String? {
        val typed = normaliseFeedUrl(input) ?: return "That is not a web address"
        return try {
            var url = typed
            var (body, feed) = load(url)
            if (feed == null) {
                url = discoverFeed(body, url) ?: return "No news feed found there. Try the address of the feed itself."
                feed = load(url).second ?: return "That feed can't be read"
            }
            if (config.value.sources.any { it.url == url }) return "You already have that feed"
            // Short enough for a backup to accept it again.
            val title = feed.title.ifBlank { url.removePrefix("https://").substringBefore('/') }.take(200)
            config.update { it.copy(sources = it.sources + NewsSource(url, title)) }
            refreshNews()
            null
        } catch (e: IOException) {
            "Couldn't reach that address. Check it and your connection."
        } catch (e: IllegalArgumentException) {
            "That is not a web address"
        }
    }

    private suspend fun load(url: String): Pair<String, ParsedFeed?> =
        web.fetch(Request.Builder().url(url).build()) { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val address = response.request.url.toString()
            val body = response.text()
            body to parseFeed(body, newParser(), address)
        }

    private fun newParser(): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        // Android reads document types unless told not to. parseFeed cuts them out as well.
        runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
    }
}
