package com.enzonic.home.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedUrlTest {
    @Test
    fun makesAddressesHttps() {
        assertEquals("https://example.com/", normaliseFeedUrl("  example.com "))
        assertEquals("https://example.com/rss.xml", normaliseFeedUrl("http://example.com/rss.xml"))
        assertEquals("https://example.com/f", normaliseFeedUrl("feed://example.com/f"))
        assertEquals("https://example.com:8443/a?b=1", normaliseFeedUrl("HTTPS://Example.com:8443/a?b=1"))
    }

    @Test
    fun refusesWhatIsNotAWebAddress() {
        listOf("", "news", "two words.com", "file:///sdcard/a.xml", "mailto:a@example.com", "https://a:b@example.com")
            .forEach { assertNull(it, normaliseFeedUrl(it)) }
    }

    @Test
    fun findsTheFeedAPageNames() {
        val html = """<head><link rel="stylesheet" href="/s.css">
            <link type='application/atom+xml' rel='alternate' href='/feed.atom?a=1&amp;b=2'></head>"""
        assertEquals("https://example.com/feed.atom?a=1&b=2", discoverFeed(html, "https://example.com/news/"))
        assertEquals(
            "https://example.com/f",
            discoverFeed("""<link rel="alternate" type="application/rss+xml" href="http://example.com/f">""", "https://example.com/"),
        )
        assertNull(discoverFeed("<p>nothing</p>", "https://example.com/"))
    }
}
