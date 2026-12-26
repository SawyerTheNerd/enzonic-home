package com.enzonic.home.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HitsTest {
    private fun best(vararg present: Hit, web: Boolean = true) = hitsFound(present.toSet(), web).firstOrNull()

    @Test fun `a sum beats an app and an app beats the weather`() {
        assertEquals(Hit.SUM, best(Hit.APP, Hit.SUM, Hit.WEB))
        assertEquals(Hit.APP, best(Hit.WEATHER, Hit.APP))
    }

    @Test fun `with web search off an address gives nothing`() {
        assertEquals(null, best(Hit.ADDRESS, Hit.WEB, web = false))
        assertEquals(Hit.ADDRESS, best(Hit.ADDRESS, Hit.WEB))
    }

    @Test fun `old results stay only while their names still match`() {
        val names = listOf("Anna Berg", "Annika")
        fun shown(query: String) = stillMatching(names, "ann", query) { it }
        assertEquals(names, shown("ann"))
        assertEquals(listOf("Anna Berg"), shown("anna"))
        assertEquals(emptyList<String>(), shown("b0"))
        assertEquals(names, stillMatching(names, "070", "070") { it })
    }

    @Test fun `contacts still on their way hold back what ranks below them`() {
        listOf(Hit.CONTACT, Hit.EVENT, Hit.NOTE, Hit.TASK, Hit.SETTING, Hit.ADDRESS, Hit.WEB).forEach {
            assertTrue(it.name, waitsForContacts(listOf(it), contactsPending = true))
        }
        assertTrue(waitsForContacts(emptyList(), contactsPending = true))
        listOf(Hit.SUM, Hit.APP, Hit.WEATHER, Hit.SHORTCUT).forEach {
            assertFalse(it.name, waitsForContacts(listOf(it, Hit.WEB), contactsPending = true))
        }
        assertFalse(waitsForContacts(listOf(Hit.WEB), contactsPending = false))
    }
}
