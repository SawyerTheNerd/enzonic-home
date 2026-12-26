package com.enzonic.home.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.kxml2.io.KXmlParser
import org.xmlpull.v1.XmlPullParser
import java.time.Instant

class FeedParserTest {
    private fun parser() = KXmlParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true) }

    private fun parse(xml: String) = parseFeed(xml, parser(), "https://example.com/feed")

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun readsRssWithCdataEntitiesAndOtherNamespaces() {
        val feed = parse(
            "\uFEFF" + """<?xml version="1.0"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/" xmlns:atom="http://www.w3.org/2005/Atom"
                 xmlns:dc="http://purl.org/dc/elements/1.1/">
              <channel><title>The Daily &amp; Weekly</title>
                <image><title>Logo</title></image>
                <item>
                  <title><![CDATA[Fish &amp; chips <b>return</b>]]></title>
                  <media:title>Picture caption</media:title>
                  <atom:link href="https://example.com/other"/>
                  <link>https://example.com/a?x=1&amp;y=2</link>
                  <pubDate>Tue, 03 Jun 2025 11:05:30 GMT</pubDate>
                </item>
                <item>
                  <title>Caf&eacute;&nbsp;opens &#8211; at last &bogus; R&D</title>
                  <guid>https://example.com/b</guid>
                  <dc:date>2025-06-02T08:00:00+02:00</dc:date>
                </item>
                <item><title>No link</title></item>
                <item><title>Bad date</title><link>/c</link><pubDate>last Tuesday</pubDate></item>
              </channel>
            </rss>""",
        )!!
        assertEquals("The Daily & Weekly", feed.title)
        assertEquals(listOf("Fish & chips return", "Café opens – at last &bogus; R&D", "Bad date"), feed.items.map { it.title })
        assertEquals(
            listOf("https://example.com/a?x=1&y=2", "https://example.com/b", "https://example.com/c"),
            feed.items.map { it.link },
        )
        assertEquals(listOf(at("2025-06-03T11:05:30Z"), at("2025-06-02T06:00:00Z"), null), feed.items.map { it.date })
        assertEquals("The Daily & Weekly", feed.items[0].source)
    }

    @Test
    fun readsAtom() {
        val feed = parse(
            """<feed xmlns="http://www.w3.org/2005/Atom"><title type="text">Verge</title>
              <entry>
                <title type="html">&lt;em&gt;Big&lt;/em&gt; news &amp;amp; small</title>
                <link rel="self" href="https://example.com/self"/>
                <link rel="alternate" href="/story"/>
                <updated>2025-06-05T00:00:00Z</updated>
                <published>2025-06-04T10:00:00.5-04:00</published>
                <author><name>Someone</name></author>
              </entry>
              <entry><title type="xhtml"><div xmlns="http://www.w3.org/1999/xhtml">Nested <b>words</b></div></title>
                <link href="https://example.com/two"/></entry>
            </feed>""",
        )!!
        assertEquals("Verge", feed.title)
        assertEquals(listOf("Big news & small", "Nested words"), feed.items.map { it.title })
        assertEquals("https://example.com/story", feed.items[0].link)
        assertEquals(at("2025-06-04T14:00:00.500Z"), feed.items[0].date)
    }

    @Test
    fun ownEntitiesAreNeverExpanded() {
        val feed = parse(
            """<!DOCTYPE rss [<!ENTITY a "aaaa"><!ENTITY b "&a;&a;">]>
            <rss><channel><title>t</title><item><title>&b;</title><link>https://example.com/x</link></item></channel></rss>""",
        )!!
        assertEquals("&b;", feed.items.single().title)
    }

    @Test
    fun otherDocumentsAreNotFeeds() {
        assertNull(parse("<!DOCTYPE html><html><head><title>Page</title></head></html>"))
        assertNull(parse("""{"not":"xml"}"""))
        assertNull(parse(""))
    }

    @Test
    fun readsTheDateFormatsFeedsUse() {
        val expected = at("2025-06-03T16:05:00Z")
        assertEquals(expected, parseFeedDate("Tue, 3 Jun 2025 11:05:00 EST"))
        assertEquals(expected, parseFeedDate("Mon, 03 Jun 2025 16:05 +0000"))
        assertEquals(expected, parseFeedDate("3 Jun 2025 18:05:00 +02:00"))
        assertEquals(expected, parseFeedDate("2025-06-03T16:05:00Z"))
        assertEquals(at("2025-06-03T00:00:00Z"), parseFeedDate("2025-06-03"))
        assertNull(parseFeedDate("soon"))
        assertNull(parseFeedDate(""))
    }

    @Test
    fun mergesNewestFirstWithoutRepeats() {
        fun item(title: String, link: String, date: Long?) = NewsItem(title, link, date)
        val merged = mergeNews(
            listOf(
                listOf(item("Old", "1", 1), item("Undated", "2", null)),
                listOf(item("New", "3", 9), item("Same link", "1", 5), item("NEW", "4", 2)),
            ),
        )
        assertEquals(listOf("New", "Same link", "Undated"), merged.map { it.title })
        assertEquals(MAX_NEWS, mergeNews(listOf((1..100).map { item("t$it", "l$it", it.toLong()) })).size)
    }
}
