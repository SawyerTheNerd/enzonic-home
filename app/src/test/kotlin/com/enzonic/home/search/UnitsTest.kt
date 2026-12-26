package com.enzonic.home.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitsTest {
    private fun check(expected: String, input: String) = assertEquals(input, expected, Units.answer(input))

    @Test fun `each kind converts`() {
        check("3.10686 mi", "5 km in miles")
        check("22.2222 °C", "72 f to c")
        check("709.765 ml", "3 cups to ml")
        check("22.0462 lb", "10kg lb")
        check("62.1371 mph", "100 km/h in mph")
        check("10.7639 ft²", "1 sq m to sq ft")
        check("1024 MB", "1.024 gb to mb")
        check("1024 B", "1 KiB in bytes")
        check("90 min", "1.5 hours in minutes")
    }

    @Test fun `a capital and a small b is a bit`() {
        check("125 MB", "1 Gb in MB")
        check("12.5 MB", "100 Mb in MB")
        check("1000 B", "8Kb in bytes")
        check("1000 MB", "1 gb in mb")
    }

    @Test fun `ounces are weight or volume by what they are beside`() {
        check("28.3495 g", "1 oz in g")
        check("236.588 ml", "8 oz to ml")
    }

    @Test fun `in is both a unit and a joining word`() {
        check("25.4 cm", "10 in cm")
        check("25.4 cm", "10 in in cm")
        check("25.4 cm", "10 in to cm")
        check("60 in", "5 ft in in")
    }

    @Test fun `ways of writing it`() {
        check("22.2222 °C", "72°F in °C")
        check("32 °F", "0 degrees celsius to fahrenheit")
        check("0 °C", "32f c")
        check("-40 °F", "-40 c to f")
        check("5000 m", "5km=m")
        check("5000 m", "5 KM to M =")
        check("1234567 m", "1234.567 km in m")
    }

    @Test fun `comma decimals`() {
        assertEquals("1500 m", Units.answer("1,5 km in m", ','))
        assertEquals("0,621371 mi", Units.answer("1 km in mi", ','))
    }

    @Test fun `ordinary searches are left alone`() {
        listOf(
            "in", "go to", "to", "5 km", "5 km in", "2 in 1", "7 zip", "1password", "3 in a row", "km in miles",
            "5 km in kg", "5 km in km", "-5 km in m", "12*7", "",
        ).forEach { assertNull(it, Units.answer(it)) }
    }

    @Test fun `a search that only starts like a conversion may be suggested`() {
        listOf("7 days to die", "10 days in rome").forEach { assertTrue(it, maySuggest(it)) }
    }

    @Test fun `a conversion, finished or not, is not sent for suggestions`() {
        listOf("5 km in miles", "5 km", "5 km in", "5 km in mil", "10kg lb").forEach { assertFalse(it, maySuggest(it)) }
    }
}
