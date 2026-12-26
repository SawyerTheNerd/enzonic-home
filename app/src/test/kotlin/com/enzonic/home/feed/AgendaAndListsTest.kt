package com.enzonic.home.feed

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class AgendaAndListsTest {
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun allDay(title: String, from: String, endExclusive: String) =
        RawEvent(1, title, at("${from}T00:00:00Z"), at("${endExclusive}T00:00:00Z"), true, null, 0)

    private fun timed(title: String, from: String, to: String) = RawEvent(2, title, at(from), at(to), false, null, 0)

    @Test
    fun allDayEventsKeepTheirDateWestAndEastOfGreenwich() {
        for (zone in listOf("America/Los_Angeles", "Pacific/Auckland", "UTC").map(ZoneId::of)) {
            val noon = LocalDate.of(2026, 5, 10).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val list = agenda(
                listOf(allDay("yesterday", "2026-05-09", "2026-05-10"), allDay("today", "2026-05-10", "2026-05-11")),
                zone,
                noon,
            )
            assertEquals(zone.id, listOf("today"), list.map { it.event.title })
            assertEquals(LocalDate.of(2026, 5, 10), list[0].day)
            assertEquals(LocalDate.of(2026, 5, 10), list[0].last)
        }
    }

    @Test
    fun dropsWhatIsOverAndSortsAllDayFirst() {
        val now = at("2026-05-10T12:00:00Z")
        val list = agenda(
            listOf(
                timed("over", "2026-05-10T08:00:00Z", "2026-05-10T09:00:00Z"),
                timed("running", "2026-05-10T11:00:00Z", "2026-05-10T13:00:00Z"),
                allDay("trip", "2026-05-08", "2026-05-12"),
                timed("tomorrow", "2026-05-11T09:00:00Z", "2026-05-11T10:00:00Z"),
                timed("next week", "2026-05-17T09:00:00Z", "2026-05-17T10:00:00Z"),
            ),
            ZoneId.of("UTC"),
            now,
        )
        assertEquals(listOf("trip", "running", "tomorrow"), list.map { it.event.title })
        assertEquals(LocalDate.of(2026, 5, 8), list[0].first)
        assertEquals(LocalDate.of(2026, 5, 10), list[0].day)
    }

    @Test
    fun ordersOverdueThenDatedThenUndatedThenDone() {
        val tasks = listOf(
            Task("a", "undated", created = 1),
            Task("b", "done", done = true, due = 1, created = 2),
            Task("c", "next week", due = 107, created = 3),
            Task("d", "overdue", due = 90, created = 4),
            Task("e", "today", due = 100, created = 5),
        )
        assertEquals(listOf("overdue", "today", "next week", "undated", "done"), orderTasks(tasks).map { it.text })
        assertEquals(listOf("overdue"), tasks.filter { it.overdue(100) }.map { it.text })
    }

    @Test
    fun undoPutsOnlyTheDeletedItemBack() {
        val a = Task("a", "one")
        val b = Task("b", "two")
        val c = Task("c", "three")
        val lists = FeedLists(tasks = listOf(a, b)).without(a).save(c)
        assertEquals(listOf(a, b, c), lists.restore(a, 0).tasks)
        assertEquals(listOf(a, b, c), lists.restore(a, 0).restore(a, 0).tasks)
        assertEquals(listOf(b), lists.save(c.copy(done = true)).clearDone().tasks)
    }

    @Test
    fun newNotesGoFirstAndEditsStayInPlace() {
        val lists = FeedLists().save(Note("1", "first")).save(Note("2", "second")).save(Note("1", "changed"))
        assertEquals(listOf("second", "changed"), lists.notes.map { it.text })
        assertEquals("Title", noteTitle("\n  Title \nbody\nmore"))
        assertEquals("body more", notePreview("Title\nbody\n\nmore"))
        assertEquals("Empty note", noteTitle("  \n "))
    }

    @Test
    fun pickerDatesAreUtcDays() {
        val day = LocalDate.of(2026, 12, 24).toEpochDay()
        assertEquals(day, dayFromPicker(at("2026-12-24T00:00:00Z")))
        assertEquals(at("2026-12-24T00:00:00Z"), dayToPicker(day))
    }

    @Test
    fun cardsCanMoveAndNewOnesAreNotLost() {
        val config = FeedConfig(order = listOf(FeedCard.NEWS, FeedCard.WEATHER), off = listOf(FeedCard.WEATHER))
        assertEquals(FeedCard.entries.size, config.cards().size)
        assertEquals(FeedCard.NEWS, config.shownCards().first())
        assertEquals(FeedCard.WEATHER, config.move(FeedCard.WEATHER, -1).cards().first())
        assertEquals(FeedCard.WEATHER, config.move(FeedCard.WEATHER, -5).cards().first())
    }
}
