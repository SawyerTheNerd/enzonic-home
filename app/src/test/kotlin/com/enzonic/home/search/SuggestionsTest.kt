package com.enzonic.home.search

import com.enzonic.home.data.HomeJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {
    @Test fun `words may be sent`() {
        listOf("cat", "weather tomorrow", "iphone 15", "c++ tutorial", "max speed").forEach { assertTrue(it, maySuggest(it)) }
    }

    @Test fun `private and unfinished things stay on the phone`() {
        listOf(
            "a", "12*7", "12*", "(3+4", "12x7", "sqrt(", "sqrt 9", "√2", "200*10%", "+46 70 123 45 67", "0701234567", "call 0701234567",
            "1984", "name@example.com", "example.com", "https://example.com/x", "192.168.0.1", "x".repeat(101), "two\nlines",
        ).forEach { assertFalse(it, maySuggest(it)) }
    }

    @Test fun `reads the usual answer`() {
        val json = """["te",["te","tea","tea","tennis","terrace","tent","test"],[],{"a":1}]"""
        assertEquals(listOf("tea", "tennis", "terrace", "tent"), parseSuggestions(json, "te"))
    }

    @Test fun `anything else gives nothing`() {
        listOf("", "<html>", "{}", "[]", """["q"]""", """["q",{"a":1}]""", """["q",[1,null,["x"]]]""").forEach {
            assertEquals(it, emptyList<String>(), parseSuggestions(it, "q"))
        }
    }

    @Test fun `what is typed is escaped into the engine's own address`() {
        Engine.entries.forEach {
            val url = it.suggestUrl("a&b=c #d")
            assertTrue(url, url.startsWith("https://") && url.endsWith("a%26b%3Dc+%23d"))
        }
    }

    @Test fun `asks for the weather`() {
        listOf("weather", "Weat", "forecast", "temperature", "weather oslo", "weather in Os").forEach {
            assertTrue(it, asksForWeather(it, "Oslo"))
        }
        listOf("", "wea", "for", "whatsapp", "weather london", "my weather").forEach { assertFalse(it, asksForWeather(it, "Oslo")) }
        assertFalse(asksForWeather("weather oslo", null))
    }

    @Test fun `suggestions are off until asked for, also for settings saved before`() {
        val old = HomeJson.decodeFromString(SearchSettingsData.serializer(), """{"web":true,"engine":"BING"}""")
        assertFalse(old.suggestions)
        assertEquals(SearchLook.ROW, old.look)
        assertEquals(Engine.BING, old.engine)
    }

    @Test fun `an unknown look falls back`() {
        val data = HomeJson.decodeFromString(SearchSettingsData.serializer(), """{"look":"SPIRAL"}""")
        assertEquals(SearchLook.ROW, data.look)
    }
}
