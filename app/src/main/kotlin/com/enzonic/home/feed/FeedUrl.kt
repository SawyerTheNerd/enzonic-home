package com.enzonic.home.feed

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What the user typed as an https address, or null when it isn't one. */
fun normaliseFeedUrl(input: String): String? {
    val typed = input.trim()
    if (typed.isEmpty() || typed.any(Char::isWhitespace)) return null
    val scheme = typed.substringBefore("://", "").lowercase()
    val rest = if (scheme.isEmpty()) typed else typed.substringAfter("://")
    if (scheme !in setOf("", "http", "https", "feed")) return null
    val url = "https://$rest".toHttpUrlOrNull() ?: return null
    if ('.' !in url.host || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url.toString()
}

private val linkTag = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
private val attribute = Regex("([a-zA-Z-]+)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s\"'>]+)")

/** The feed a web page names in its head, as an https address like a typed one. */
fun discoverFeed(html: String, base: String): String? {
    val page = base.toHttpUrlOrNull() ?: return null
    return linkTag.findAll(html).firstNotNullOfOrNull { match ->
        val values = attribute.findAll(match.value).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim('"', '\'') }
        val isFeed = values["rel"]?.lowercase()?.split(' ')?.contains("alternate") == true &&
            values["type"]?.lowercase() in setOf("application/rss+xml", "application/atom+xml")
        if (!isFeed) null
        else values["href"]?.let { page.resolve(decodeEntities(it)) }?.newBuilder()?.scheme("https")?.build()?.toString()
    }
}
