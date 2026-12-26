package com.enzonic.home.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** What text needs against what is behind it to be read, in both light and dark. */
const val TEXT_CONTRAST = 4.5f

/** What a mark needs against what is behind it to be seen. */
const val MARK_CONTRAST = 3f

fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

/** The text colour for a fill: Home's ink or white where either can be read, else black, which covers the middle tones. */
fun textOn(fill: Color): Color {
    val best = if (contrast(Ink, fill) >= contrast(Color.White, fill)) Ink else Color.White
    return if (contrast(best, fill) >= TEXT_CONTRAST) best else Color.Black
}

/** [colour] moved towards black or white just far enough for [needed] contrast, that of text unless said, on every one of [papers]. */
fun legible(colour: Color, papers: List<Color>, needed: Float = TEXT_CONTRAST): Color {
    fun worst(text: Color) = papers.minOf { contrast(text, it) }
    val end = if (worst(Color.Black) >= worst(Color.White)) Color.Black else Color.White
    return (0..20).firstNotNullOfOrNull { step -> lerp(colour, end, step / 20f).takeIf { worst(it) >= needed } } ?: end
}

/** The scheme with [colour] as its accent, as text on every surface Home writes on. */
fun ColorScheme.withAccent(colour: Color, dark: Boolean): ColorScheme {
    val papers = listOf(surface, background, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
    val primary = legible(colour, papers)
    // Marks keep more of the colour than text does, but a pale one would vanish on light surfaces.
    val mark = legible(colour, papers, MARK_CONTRAST)
    val container = lerp(surface, colour, if (dark) 0.35f else 0.22f)
    return copy(
        primary = primary, onPrimary = textOn(primary),
        primaryContainer = container, onPrimaryContainer = legible(colour, listOf(container)),
        secondaryContainer = container, onSecondaryContainer = legible(colour, listOf(container)),
        inversePrimary = legible(colour, listOf(inverseSurface)), tertiary = mark, onTertiary = textOn(mark),
    )
}
