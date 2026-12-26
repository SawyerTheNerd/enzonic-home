package com.enzonic.home.search

import com.enzonic.home.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryTest {
    private fun key(n: Int) = AppKey("p$n", "c")

    @Test fun `newest first and counted`() {
        val history = listOf(1, 2, 1).fold(emptyList<Opened>()) { h, n -> opened(h, key(n)) }
        assertEquals(listOf(Opened(key(1), 2), Opened(key(2), 1)), history)
    }

    @Test fun `capped, dropping the oldest`() {
        val history = (1..HISTORY_CAP + 5).fold(emptyList<Opened>()) { h, n -> opened(h, key(n)) }
        assertEquals(HISTORY_CAP, history.size)
        assertEquals(key(HISTORY_CAP + 5), history.first().app)
        assertEquals(key(6), history.last().app)
    }

    @Test fun `opens break ties but never beat a better match`() {
        val names = listOf("Mail", "Maps", "Gmail", "Market Street")
        fun find(opens: Map<String, Int>) = rankByOpens(names, "ma", { it }) { opens[it] ?: 0 }
        assertEquals(listOf("Mail", "Maps", "Market Street", "Gmail"), find(emptyMap()))
        assertEquals(listOf("Market Street", "Maps", "Mail", "Gmail"), find(mapOf("Market Street" to 9, "Maps" to 2, "Gmail" to 50)))
    }

    @Test fun `an original name is searched and slips in it are forgiven`() {
        val names = listOf("Post")
        assertEquals(names, rankByOpens(names, "gma", { it }, { "Gmail" }) { 0 })
        assertEquals(names, nearMisses(names, "gmial", { it }, { "Gmail" }) { 0 })
    }

    @Test fun `one slip still finds the app`() {
        val names = listOf("Calendar", "Camera", "Clock", "Play Music", "Go")
        fun find(query: String) = nearMisses(names, query, { it }) { 0 }
        assertEquals(listOf("Calendar"), find("calandar")) // One wrong letter.
        assertEquals(listOf("Clock"), find("clokc")) // Two swapped.
        assertEquals(listOf("Clock"), find("clck")) // One missing.
        assertEquals(listOf("Calendar"), find("callendar")) // One extra.
        assertEquals(listOf("Play Music"), find("muzic")) // A later word.
        assertEquals(emptyList<String>(), find("cla")) // Too short to guess from.
        assertEquals(emptyList<String>(), find("zebra"))
    }
}
