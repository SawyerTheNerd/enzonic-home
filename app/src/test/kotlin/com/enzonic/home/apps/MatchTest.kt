package com.enzonic.home.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchTest {
    private val names = listOf("Google Maps", "Messages", "Gmail", "YouTube", "Café Finder", "Settings", "Image Maker")
    private fun find(q: String) = Match.rank(names, q) { it }

    @Test fun `a start beats a later word, which beats the middle`() {
        assertEquals(listOf("Messages"), find("mes"))
        assertEquals(listOf("Messages", "Google Maps", "Image Maker"), find("m"))
        assertTrue(find("ma").indexOf("Google Maps") < find("ma").indexOf("Gmail"))
    }

    @Test fun `accents, capitals inside names, initials and several words all match`() {
        assertEquals("Café Finder", find("cafe").first())
        assertEquals("YouTube", find("tube").first())
        assertEquals("Google Maps", find("gm").first { it == "Google Maps" })
        assertEquals(listOf("Image Maker"), find("im mak"))
    }

    @Test fun `initials work with and without the capitals inside a name`() {
        assertEquals(70, Match.score("YouTube Music", "ytm"))
        assertEquals(70, Match.score("YouTube Music", "ym"))
        assertEquals(0, Match.score("YouTube Music", "mt"))
    }

    @Test fun `a renamed app is also found by its original name`() {
        val apps = listOf("Post" to "Gmail", "Chats" to "Messages")
        fun find(q: String) = Match.rank(apps, q, { it.second }) { it.first }.map { it.first }
        assertEquals(listOf("Post"), find("gma"))
        assertEquals(listOf("Post"), find("po"))
        assertEquals(100, Match.score("Post", "Gmail", "gmail"))
        assertEquals(0, Match.score("Post", null, "gmail"))
    }

    @Test fun `nothing typed or nothing alike gives nothing`() {
        assertTrue(find("  ").isEmpty())
        assertTrue(find("zzz").isEmpty())
    }
}
