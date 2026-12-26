package com.enzonic.home.settings

import com.enzonic.home.model.Appearance
import com.enzonic.home.model.BadgeLook
import com.enzonic.home.model.BadgeStyle
import com.enzonic.home.model.DockLook
import com.enzonic.home.model.DockShow
import com.enzonic.home.model.FolderLook
import com.enzonic.home.model.Gestures
import com.enzonic.home.model.Labels
import com.enzonic.home.model.Motion
import com.enzonic.home.model.MyThemes
import com.enzonic.home.model.Pages
import com.enzonic.home.model.StyleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksTest {
    private val mine = Appearance(
        iconPack = "com.pack", iconScale = 1.1f, rotate = true, nightFrom = 60, motion = Motion(speed = 0.5f),
        pages = Pages(locked = true, padH = 8), gestures = Gestures(),
    )

    @Test fun everyThemeAndWallpaperHasItsOwnName() {
        assertEquals(9, Themes.size)
        assertEquals(11, Gradients.size)
        assertEquals(Themes.size, Themes.map { it.name }.toSet().size)
        assertEquals(Gradients.size, Gradients.map { it.name }.toSet().size)
        assertTrue(Gradients.all { it.colours.size >= 2 })
    }

    @Test fun aThemeChangesOnlyTheLook() {
        for (theme in Themes) {
            val worn = theme.applyTo(mine)
            assertTrue(theme.name, worn.isSane())
            assertEquals(theme.style, worn.style)
            assertEquals("com.pack", worn.iconPack)
            assertEquals(mine.iconScale, worn.iconScale)
            assertEquals(mine.pages.copy(searchBar = worn.pages.searchBar), worn.pages)
            assertEquals(mine.gestures, worn.gestures)
            assertEquals(mine.nightFrom, worn.nightFrom)
            assertEquals(mine.motion, worn.motion)
        }
    }

    @Test fun everyWallpaperAThemeNamesExists() {
        Themes.filter { it.wallpaper != null }.forEach { assertNotNull(it.name, it.gradient) }
    }

    @Test fun undoingAThemeKeepsWhatWasChangedSince() {
        val before = mine.copy(style = StyleId.LIST, accent = 5)
        val since = Themes.last().applyTo(before).copy(rotate = false)
        assertEquals(before.copy(rotate = false), since.takingLook(before))
    }

    private val saved = Appearance(
        style = StyleId.LIST, iconPack = "com.other", iconScale = 1.4f, labels = Labels(show = false),
        folders = FolderLook(columns = 3), dock = DockLook(show = DockShow.NEVER, endless = true, opacity = 0.5f),
        badges = BadgeLook(show = false, style = BadgeStyle.DOT), rotate = false, gestures = Gestures(),
    )

    @Test fun aSavedThemeBringsTheWholeLookAndNoBehaviour() {
        val worn = mine.takingLook(saved, everything = true)
        assertEquals("com.other", worn.iconPack)
        assertEquals(1.4f, worn.iconScale)
        assertEquals(saved.labels, worn.labels)
        assertEquals(saved.folders, worn.folders)
        assertEquals(DockLook(opacity = 0.5f), worn.dock)
        assertEquals(BadgeLook(style = BadgeStyle.DOT), worn.badges)
        assertEquals(mine.rotate, worn.rotate)
        assertEquals(mine.pages.copy(searchBar = saved.pages.searchBar), worn.pages)
        assertEquals(mine.motion, worn.motion)
        assertEquals(mine.nightFrom, worn.nightFrom)
    }

    @Test fun undoingAfterASavedThemePutsEverythingBack() {
        val since = Themes.first().applyTo(mine).takingLook(saved, everything = true)
        assertEquals(mine, since.takingLook(mine, everything = true))
    }

    @Test fun aThemeNameIsTrimmedAndCut() {
        assertEquals("Evening", themeName("  Evening  "))
        assertEquals("", themeName("   "))
        assertEquals("x".repeat(MAX_THEME_NAME), themeName("x".repeat(MAX_THEME_NAME + 9)))
        // A character made of two halves is not cut between them.
        assertEquals("x".repeat(MAX_THEME_NAME - 1), themeName("x".repeat(MAX_THEME_NAME - 1) + "\uD83C\uDF19"))
    }

    @Test fun savedThemesAreKeptRenamedReplacedAndDeleted() {
        var all = MyThemes()
        repeat(MAX_MY_THEMES + 3) { all = all.adding("$it", "Look $it", mine) }
        assertEquals(MAX_MY_THEMES, all.themes.size)
        assertEquals(lookOnly(mine), all.themes.first().look)
        assertEquals(MyThemes(), MyThemes().adding("a", "  ", mine))
        assertEquals("New", all.renaming("0", " New ").themes.first().name)
        assertEquals(all, all.renaming("0", " "))
        assertEquals(lookOnly(saved), all.replacing("0", saved).themes.first().look)
        assertEquals("Look 0", all.replacing("0", saved).themes.first().name)
        assertEquals(MAX_MY_THEMES - 1, all.without("0").themes.size)
    }
}
