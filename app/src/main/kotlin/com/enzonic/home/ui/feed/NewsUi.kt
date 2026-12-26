package com.enzonic.home.ui.feed

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.NewsCache
import com.enzonic.home.feed.NewsItem
import com.enzonic.home.feed.agoText
import com.enzonic.home.feed.mergeNews
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.HomeState
import kotlinx.coroutines.launch

/** The headlines and their fetching, held apart from the rows so scrolling never cancels a refresh. */
internal class News(
    val hasSources: Boolean,
    val items: List<NewsItem>,
    val failed: List<String>,
    val busy: Boolean,
    val read: Boolean,
    val now: Long,
    val refresh: () -> Unit,
)

@Composable
internal fun rememberNews(state: HomeState, active: Boolean): News {
    val feed = state.graph.feed
    val config by feed.config.state.collectAsStateWithLifecycle()
    val cache by feed.news.collectAsStateWithLifecycle(null as NewsCache?)
    val busy by feed.newsBusy.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sources = config.sources
    WhileVisible(sources, active && sources.isNotEmpty()) { feed.refreshNews() }
    val stored = cache?.sources.orEmpty()
    val items = remember(cache, sources) { mergeNews(sources.map { stored[it.url]?.items.orEmpty() }) }
    val failed = sources.filter { stored[it.url]?.failed == true }.map { it.title }
    return News(sources.isNotEmpty(), items, failed, busy, cache != null, rememberNow()) {
        scope.launch { feed.refreshNews(force = true) }
    }
}

/** The news group as rows of the feed's list, so only the headlines on screen are composed. */
internal fun LazyListScope.newsRows(state: HomeState, news: News, count: Int, onMore: () -> Unit) {
    val line = Modifier.fillMaxWidth().padding(horizontal = Edge)
    item("news") {
        Column(Modifier.padding(top = 24.dp)) {
            GroupHeader("News", Modifier.padding(start = Edge, end = 12.dp)) {
                if (news.hasSources) GlyphButton(Glyphs.Refresh, "Refresh news", news.refresh, enabled = !news.busy)
            }
            if (!news.hasSources) {
                PanelNote("Add the news feeds you want to read", line, "Add a feed") { state.openSettings("feed") }
                return@Column
            }
            if (news.busy) LinearProgressIndicator(line, color = panelInk(), trackColor = Color.Transparent)
            if (news.failed.isNotEmpty()) {
                Text(
                    "Couldn't update ${news.failed.joinToString()}. Check your connection, then refresh.",
                    line.padding(vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall.onPanel(),
                )
            }
            if (news.items.isEmpty() && news.failed.isEmpty()) {
                PanelNote(if (news.busy || !news.read) "Loading news" else "No headlines yet", line)
            }
        }
    }
    items(news.items.take(count), key = { "news " + it.link }) { item ->
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Read in the browser", role = Role.Button) {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.link)).addCategory(Intent.CATEGORY_BROWSABLE)
                    state.openIntent(intent, "No browser found")
                }
                .padding(horizontal = Edge)
                .heightIn(min = 48.dp),
        ) {
            Text(item.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge.onPanel())
            Text(
                listOfNotNull(item.source, item.date?.let { newsAge(it, news.now) }).joinToString(", "),
                Modifier.padding(top = 2.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall.onPanel(),
            )
            HorizontalDivider(color = panelInk().copy(alpha = 0.16f))
        }
    }
    if (news.items.size > count) {
        item("news more") { PanelNote("${news.items.size - count} more", line, "Show more", onMore) }
    }
}

private fun newsAge(date: Long, now: Long): String =
    if (now - date < 24 * 3_600_000L) agoText(now - date) else formatDate(today(date), "dMMM")
