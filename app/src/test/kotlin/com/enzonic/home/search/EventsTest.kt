package com.enzonic.home.search

import com.enzonic.home.feed.RawEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class EventsTest {
    private val zone: ZoneId = ZoneOffset.ofHours(2)
    private fun at(day: String, hour: Int = 12) = LocalDateTime.parse("${day}T00:00").plusHours(hour.toLong()).atZone(zone).toInstant().toEpochMilli()
    private fun utc(day: String) = LocalDateTime.parse("${day}T00:00").toInstant(ZoneOffset.UTC).toEpochMilli()
    private val now = at("2026-03-10")

    private fun event(id: Long, title: String, day: String, hour: Int = 15) =
        RawEvent(id, title, at(day, hour), at(day, hour + 1), false, null, 0)

    private fun find(q: String, vararg events: RawEvent) = matchEvents(events.toList(), q, zone, now).map { it.event.id }

    @Test fun `by title, soonest first, three at most`() {
        val events = arrayOf(
            event(1, "Dentist", "2026-04-20"), event(2, "Dentist", "2026-03-11"), event(3, "Lunch", "2026-03-11"),
            event(4, "Dentist", "2026-03-12"), event(5, "Dentist", "2026-03-13"),
        )
        assertEquals(listOf(2L, 4L, 5L), find("dent", *events))
    }

    @Test fun `over, too far off or barely typed is not listed`() {
        assertEquals(emptyList<Long>(), find("run", event(1, "Run", "2026-03-10", 8), event(2, "Run", "2026-05-09")))
        assertEquals(listOf(3L), find("run", event(3, "Run", "2026-05-08")))
        assertEquals(emptyList<Long>(), find("r", event(3, "Run", "2026-03-11")))
    }

    @Test fun `a repeating event is listed once, at its next time`() {
        val found = matchEvents(listOf(event(1, "Gym", "2026-03-18"), event(1, "Gym", "2026-03-11")), "gym", zone, now)
        assertEquals(listOf(at("2026-03-11", 15)), found.map { it.event.begin })
    }

    @Test fun `an all day event lasts its whole date`() {
        val today = RawEvent(1, "Holiday", utc("2026-03-10"), utc("2026-03-11"), true, null, 0)
        val yesterday = RawEvent(2, "Holiday", utc("2026-03-09"), utc("2026-03-10"), true, null, 0)
        assertEquals(listOf(1L), find("holi", today, yesterday))
    }

    @Test fun `a hidden or locked calendar app keeps events out`() {
        assertFalse(eventsMayShow(listOf("cal"), setOf("cal")))
        assertFalse(eventsMayShow(listOf("cal", "other"), setOf("other")))
        assertTrue(eventsMayShow(listOf("cal"), setOf("mail")))
    }

    @Test fun `events without a title are not found by the stand-in`() =
        assertEquals(emptyList<Long>(), find("title", event(1, "No title", "2026-03-11")))
}
