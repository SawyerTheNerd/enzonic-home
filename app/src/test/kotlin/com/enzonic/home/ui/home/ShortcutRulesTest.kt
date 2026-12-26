package com.enzonic.home.ui.home

import com.enzonic.home.model.AppKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutRulesTest {
    private val locked = setOf(AppKey("chat", "Main", 0))

    @Test
    fun aLockedAppsPublishedShortcutsAreNotNamed() {
        assertFalse(mayName(false, locked, "chat", 0))
        assertTrue(mayName(true, locked, "chat", 0))
    }

    @Test
    fun otherAppsAndProfilesAreUnaffected() {
        assertTrue(mayName(false, locked, "mail", 0))
        assertTrue(mayName(false, locked, "chat", 10))
    }
}
