package com.enzonic.home.apps

import com.enzonic.home.model.AppKey
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class AppNamesTest {
    private val mail = AppKey("org.example.mail", "org.example.mail.Main", 0)

    @Test
    fun keepsTheNameOfAnAppThatLeftTheList() {
        val names = keptNames(keptNames(emptyMap(), listOf(mail to "Mail")), emptyList())
        assertEquals("Mail", lastName(names, mail))
    }

    @Test
    fun aPackageNameNeverReplacesARealOne() {
        val names = keptNames(mapOf(mail.toString() to "Mail"), listOf(mail to mail.pkg))
        assertEquals("Mail", lastName(names, mail))
    }

    @Test
    fun followsARenamedActivityWithinTheSameProfileOnly() {
        val names = keptNames(emptyMap(), listOf(mail to "Mail"))
        assertEquals("Mail", lastName(names, mail.copy(cls = "org.example.mail.Other")))
        assertNull(lastName(names, mail.copy(user = 10)))
        assertNull(lastName(names, mail.copy(pkg = "org.example")))
    }

    @Test
    fun forgetsOnlyTheUninstalledCopy() {
        val work = mail.copy(user = 10)
        val names = withoutNames(keptNames(emptyMap(), listOf(mail to "Mail", work to "Mail")), mail.pkg, 10)
        assertEquals(setOf(mail.toString()), names.keys)
    }
}
