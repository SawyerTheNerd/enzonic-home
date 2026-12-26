package com.enzonic.home.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPagesTest {
    private fun find(q: String) = matchSettings(androidSettings, q).map { it.title }

    @Test fun `by title`() {
        assertEquals("Wi-Fi", find("wi-fi").first())
        assertEquals("Bluetooth", find("blue").first())
    }

    @Test fun `by keyword`() {
        assertEquals("Wi-Fi", find("wifi").first())
        assertEquals("Display", find("brightness").first())
        assertTrue("Battery saver" in find("power"))
        assertTrue("Sound and vibration" in find("volume"))
    }

    @Test fun `initials of keywords do not count`() = assertTrue("Location" !in find("gm"))

    @Test fun `one letter or nonsense finds nothing`() {
        assertEquals(emptyList<String>(), find("s"))
        assertEquals(emptyList<String>(), find("zzqx"))
    }

    @Test fun `a title beats a keyword and the list is short`() {
        assertEquals("Location", find("location").first())
        assertTrue(find("se").size <= 5)
    }

    @Test fun `pages the phone cannot open are left out`() {
        val night = androidSettings.first { it.title == "Night light" }
        val left = openablePages(androidSettings) { it != night.target }
        assertEquals(androidSettings - night, left)
    }

    @Test fun `a check that cannot see settings hides nothing`() =
        assertEquals(androidSettings, openablePages(androidSettings) { false })

    @Test fun `titles are unique`() = assertEquals(androidSettings.size, androidSettings.map { it.title }.distinct().size)
}
