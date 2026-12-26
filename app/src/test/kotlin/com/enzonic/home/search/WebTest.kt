package com.enzonic.home.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebTest {
    @Test fun `web addresses`() {
        assertEquals("https://example.com", Web.address("example.com"))
        assertEquals("https://www.example.co.uk/a?b=1", Web.address(" www.example.co.uk/a?b=1 "))
        assertEquals("http://example.com", Web.address("http://example.com"))
        assertEquals("https://Example.com/x", Web.address("HTTPS://Example.com/x"))
        assertEquals("https://192.168.1.1:8080", Web.address("192.168.1.1:8080"))
    }

    @Test fun `things that are not addresses`() {
        listOf("", "maps", "3.14", "e.g", "1.2.3", "me@example.com", "two words.com", "ftp://x.org", "https://", "a..com", "end.")
            .forEach { assertNull(it, Web.address(it)) }
    }

    @Test fun `engine urls encode the query`() {
        val q = "a b&c=d #é"
        val encoded = "a+b%26c%3Dd+%23%C3%A9"
        assertEquals("https://duckduckgo.com/?q=$encoded", Engine.DUCKDUCKGO.url(q))
        assertEquals("https://www.google.com/search?q=$encoded", Engine.GOOGLE.url(q))
        assertEquals("https://www.bing.com/search?q=$encoded", Engine.BING.url(q))
        assertEquals("https://www.startpage.com/sp/search?query=$encoded", Engine.STARTPAGE.url(q))
        assertEquals("https://www.ecosia.org/search?q=$encoded", Engine.ECOSIA.url(q))
    }
}
