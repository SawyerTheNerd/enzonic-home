package com.enzonic.home.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.theme.Lime
import com.enzonic.home.ui.theme.MARK_CONTRAST
import com.enzonic.home.ui.theme.TEXT_CONTRAST
import com.enzonic.home.ui.theme.colors
import com.enzonic.home.ui.theme.contrast
import com.enzonic.home.ui.theme.looksLikeFont
import com.enzonic.home.ui.theme.textOn
import com.enzonic.home.ui.theme.withAccent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    /** Every strength of a few hues, the greys, and the colours that sit in the awkward middle. */
    private val colours = buildList {
        for (r in 0..255 step 51) for (g in 0..255 step 51) for (b in 0..255 step 51) add(Color(r, g, b))
        add(Lime)
        add(Color(0xFFFFC46B))
        add(Color(0xFF2F4F8F))
        add(Color(0xFF777777))
    }

    private fun check(what: String, text: Color, fill: Color, needed: Float = TEXT_CONTRAST) =
        assertTrue("$what is ${contrast(text, fill)}", contrast(text, fill) >= needed - 0.01f)

    private fun ColorScheme.check(what: String) {
        listOf(surface, background, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest).forEach {
            check("$what accent text", primary, it)
            check("$what text", onSurface, it)
            check("$what quiet text", onSurfaceVariant, it)
            check("$what mark", tertiary, it, MARK_CONTRAST)
        }
        check("$what on primary", onPrimary, primary)
        check("$what on a mark", onTertiary, tertiary)
        check("$what on primary container", onPrimaryContainer, primaryContainer)
        check("$what on secondary container", onSecondaryContainer, secondaryContainer)
    }

    @Test fun textOnAnyFillCanBeRead() {
        colours.forEach { check("text on $it", textOn(it), it) }
    }

    @Test fun everyStyleCanBeReadLightAndDark() {
        for (style in StyleId.entries) for (dark in listOf(false, true)) {
            colors(style, dark, null).check("$style dark=$dark")
        }
    }

    @Test fun tilesStandOutFromThePage() {
        for (style in StyleId.entries - StyleId.MATERIAL_YOU) for (dark in listOf(false, true)) {
            colors(style, dark, null).let { check("$style dark=$dark tile", it.surfaceContainer, it.background, 1.08f) }
        }
    }

    @Test fun anyAccentCanBeRead() {
        for (style in StyleId.entries) for (dark in listOf(false, true)) {
            val own = colors(style, dark, null)
            colours.forEach { own.withAccent(it, dark).check("$style dark=$dark accent $it") }
        }
    }

    @Test fun onlyFontFilesPassTheFirstLook() {
        assertTrue(looksLikeFont(byteArrayOf(0, 1, 0, 0)))
        assertTrue(looksLikeFont("OTTO".toByteArray()))
        assertFalse(looksLikeFont("PK".toByteArray()))
        assertFalse(looksLikeFont("<htm".toByteArray()))
    }
}
