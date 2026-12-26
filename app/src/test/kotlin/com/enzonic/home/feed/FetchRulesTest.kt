package com.enzonic.home.feed

import com.enzonic.home.data.textCharset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import org.xmlpull.v1.XmlPullParser

class FetchRulesTest {
    @Test
    fun readsTheCharsetTheDocumentNames() {
        val latin = """<?xml version="1.0" encoding="ISO-8859-1"?><rss/>""".toByteArray(Charsets.ISO_8859_1)
        assertEquals(Charsets.ISO_8859_1, textCharset(null, latin))
        assertEquals(Charsets.UTF_8, textCharset(Charsets.UTF_8, latin))
        assertEquals(Charsets.UTF_8, textCharset(null, """{"a":1}""".toByteArray()))
        assertEquals(Charsets.UTF_8, textCharset(null, """<?xml version="1.0" encoding="nonsense"?>""".toByteArray()))
        assertEquals(Charsets.UTF_8, textCharset(null, """<?xml version="1.0" encoding="UTF-16"?>""".toByteArray()))
        assertEquals(Charsets.UTF_16LE, textCharset(Charsets.UTF_8, byteArrayOf(-1, -2, 60, 0)))
        assertEquals(Charsets.UTF_8, textCharset(null, ByteArray(0)))
    }

    @Test
    fun aFeedCutOffPartWayKeepsWhatCameBefore() {
        val parser = KXmlParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true) }
        val feed = parseFeed(
            "<rss><channel><title>t</title><item><title>One</title><link>https://example.com/1</link></item><item><title>Tw",
            parser,
            "https://example.com/feed",
        )!!
        assertEquals(listOf("One"), feed.items.map { it.title })
    }

    @Test
    fun anUnreachableSourceIsAskedAgainSoon() {
        val now = 10_000_000L
        assertFalse(newsDue(now - 120_000, false, now))
        assertTrue(newsDue(now - 120_000, true, now))
        assertFalse(newsDue(now - 30_000, true, now))
        assertTrue(newsDue(now - 31 * 60_000, false, now))
        assertTrue(newsDue(now + 60_000, false, now))
    }

    @Test
    fun aClockSetBackDoesNotStopTheForecast() {
        val now = 1_000_000_000L
        assertTrue(stillWaiting(now + 60_000, now))
        assertFalse(stillWaiting(now, now))
        assertFalse(stillWaiting(now + 3 * 86_400_000L, now))
        // A server asking for more than a day, or a phone clock far behind, still waits.
        assertEquals(now + 86_400_000L, expiresAt(now + 3 * 86_400_000L, now))
        assertEquals(86_400_000L, backoffMillis(1, 1_000_000))
    }
}
