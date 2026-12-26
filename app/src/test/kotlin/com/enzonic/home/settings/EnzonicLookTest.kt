package com.enzonic.home.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.enzonic.home.model.Appearance
import com.enzonic.home.ui.theme.TEXT_CONTRAST
import com.enzonic.home.ui.theme.contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home in Enzonic's green, and what people chose before it was. */
class EnzonicLookTest {
    private val oldDark = 0xFF141C30.toInt()
    private val amber = 0xFFFFC46B.toInt()

    @Test fun labelColoursAreNamed() {
        assertEquals(listOf(null, -1, 0xFF0C0E09.toInt(), 0xFFB2FF00.toInt(), amber), labelColours(null))
        assertEquals(listOf("Match wallpaper", "White", "Dark", "Green", "Amber"), labelColours(null).map { labelColourName(it) })
    }

    @Test fun aSavedLabelColourStaysAndKeepsItsName() {
        assertEquals("Amber", labelColourName(amber))
        assertEquals(labelColours(null), labelColours(amber))
        assertEquals("Dark blue", labelColourName(oldDark))
        assertEquals(labelColours(null) + oldDark, labelColours(oldDark))
        assertEquals("Your own colour", labelColourName(0xFF123456.toInt()))
        assertEquals(0xFF123456.toInt(), labelColours(0xFF123456.toInt()).last())
    }

    @Test fun enzonicGreenLeadsAndTheOldAccentsStay() {
        assertEquals("Enzonic green" to 0xFFB2FF00.toInt(), Accents.first())
        val old = listOf(0xFFFFC46B, 0xFF2F4F8F, 0xFF22C55E, 0xFF14B8A6, 0xFF8B7CF6, 0xFFE5639B, 0xFFE5484D, 0xFFF2762E)
        assertEquals(old.map { it.toInt() }, Accents.drop(1).map { it.second })
    }

    @Test fun enzonicIsTheFirstThemeAndDuskKeepsItsLamp() {
        val first = Themes.first()
        assertEquals("Enzonic", first.name)
        assertEquals(Gradients.first(), first.gradient)
        assertNull(first.applyTo(Appearance(accent = 5)).accent)
        val dusk = Themes.single { it.name == "Dusk" }
        assertEquals(amber, dusk.applyTo(Appearance()).accent)
        assertEquals("Dusk", dusk.gradient?.name)
    }

    @Test fun whiteCanBeReadAnywhereOnTheEnzonicWallpaper() {
        val gradient = Gradients.first()
        assertEquals("Enzonic", gradient.name)
        for (paper in gradient.colours) {
            // The middle of every glow at once, which is brighter than any spot of the picture.
            val brightest = gradient.glows.fold(Color(paper)) { under, glow -> Color(glow.colour).compositeOver(under) }
            assertTrue("$brightest", contrast(Color.White, brightest) >= TEXT_CONTRAST)
        }
    }
}
