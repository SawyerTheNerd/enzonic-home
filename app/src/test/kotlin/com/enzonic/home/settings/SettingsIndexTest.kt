package com.enzonic.home.settings

import com.enzonic.home.model.Gesture
import com.enzonic.home.model.StyleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsIndexTest {
    private fun find(query: String, style: StyleId = StyleId.ENZONIC) = findSettings(query, style)
    private fun titles(query: String, style: StyleId = StyleId.ENZONIC) = find(query, style).map { it.title }
    private fun first(query: String, style: StyleId = StyleId.ENZONIC) = find(query, style).firstOrNull()?.let { it.page to it.row?.title }

    @Test
    fun findsRowsByTheirName() {
        assertEquals(SettingsPage.HOME to "Hide the status bar", first("status bar"))
        assertEquals(SettingsPage.DRAWER to "Sort into folders", first("sort into"))
        assertEquals(SettingsPage.GESTURES to "Pinch in", first("pinch"))
    }

    @Test
    fun findsRowsByOtherWords() {
        listOf("ear buds", "earbuds", "Headphones", "bluetooth").forEach {
            assertTrue(it, "Offer music apps" in titles(it))
        }
        assertTrue("When to be dark" in titles("dark mode"))
        assertEquals(SettingsPage.BADGES, find("badges").first().page)
        assertTrue("Letters at the side" in titles("a-z"))
        assertTrue("Tick at each letter" in titles("vibrate"))
        listOf("gradient", "designs").forEach { assertTrue(it, "Designs" in titles(it)) }
        assertTrue("Mix a colour" in titles("plain colour"))
    }

    @Test
    fun bothSpellingsWork() {
        assertTrue("Your own colour" in titles("colour"))
        assertEquals(titles("colour"), titles("color"))
        assertEquals(titles("favourite", StyleId.LIST), titles("favorite", StyleId.LIST))
        assertTrue("Favourite apps" in titles("favor", StyleId.LIST))
    }

    @Test
    fun everyWordHasToMatch() {
        assertTrue(find("dock background").all { it.page == SettingsPage.DOCK })
        assertEquals("Background", find("dock background").first { it.row != null }.title)
        assertEquals(emptyList<String>(), titles("dock giraffe"))
        assertEquals(emptyList<String>(), titles("giraffe"))
    }

    @Test
    fun aPageComesBeforeItsRows() {
        assertEquals(SettingsPage.DOCK to null, first("dock"))
        assertEquals(SettingsPage.MOTION to null, first("motion"))
        assertEquals(SettingsPage.ACCOUNT to null, first("sign in"))
    }

    @Test
    fun oneLetterIsNotASearch() {
        assertFalse(isSearch(""))
        assertFalse(isSearch(" d "))
        assertTrue(isSearch("do"))
        assertEquals(emptyList<String>(), titles("d"))
        assertEquals(emptyList<String>(), titles("--"))
    }

    @Test
    fun onlyWhatTheStyleShows() {
        assertTrue(find("alphabet").none { it.page == SettingsPage.LIST })
        assertTrue(find("alphabet", StyleId.LIST).any { it.page == SettingsPage.LIST })
        assertTrue(find("dock", StyleId.LIST).none { it.page == SettingsPage.DOCK })
        // The list home has no grid, but the page with the status bar is there for it too.
        assertFalse("Half cells" in titles("half cells", StyleId.LIST))
        assertTrue("Hide the status bar" in titles("status bar", StyleId.LIST))
    }

    @Test
    fun saysWhereARowIs() {
        assertEquals("Dock", find("dock pages").first { it.title == "Dock pages" }.place)
        assertEquals("Breaks and batches, Headphones", find("earbuds").first { it.row != null }.place)
        // Rows with the same name are told apart by it.
        val same = find("icon size").filter { it.title == "Icon size" }.map { it.place }
        assertEquals(3, same.size)
        assertEquals(same.distinct(), same)
    }

    @Test
    fun aHiddenRowLeadsToTheOneThatShowsIt() {
        fun stops(page: SettingsPage, title: String) = settingRows.first { it.page == page && it.title == title }.stops()
        assertEquals(listOf("Apps to offer", "Offer music apps", "Headphones"), stops(SettingsPage.ATTENTION, "Apps to offer"))
        assertEquals(listOf("Endless scrolling", "Dock pages", "Show the dock"), stops(SettingsPage.DOCK, "Endless scrolling"))
        assertEquals(listOf("News feeds", "On the feed"), stops(SettingsPage.FEED, "News feeds"))
        assertEquals(listOf("Columns", "Grid"), stops(SettingsPage.HOME, "Columns"))
    }

    // The index is written by hand, so these two hold it against the pages themselves.

    @Test
    fun everyRowIsOnItsPage() {
        settingRows.forEach { row ->
            val shown = shownOn(row.page)
            assertTrue("${row.page}: ${row.title}", row.title in shown)
            row.under?.let { assertTrue("${row.page}: under $it", it in shown) }
            row.section?.let { assertTrue("${row.page}: section $it", it in shown) }
        }
        settingRows.groupBy { it.page to it.title }.forEach { (key, rows) -> assertEquals("$key", 1, rows.size) }
    }

    @Test
    fun noRowIsMissing() {
        val missing = SettingsPage.entries.filter { it != SettingsPage.MAIN }.flatMap { page ->
            val known = settingRows.filter { it.page == page }.flatMap { listOfNotNull(it.title, it.section) }.toSet() + page.title
            (shownOn(page) - known).map { "$page: $it" }
        }
        assertEquals(emptyList<String>(), missing - leftOut)
    }

    private val call = Regex("""\b(?:SectionTitle|ActionRow|SwitchRow|ChoiceRow|SliderRow|TimeRow|ActionChoice)\(\s*(?:graph,\s*)?"([^"$]+)"""")

    private fun shownOn(page: SettingsPage): Set<String> {
        val written = sources.getValue(page).flatMap { file ->
            call.findAll(File("src/main/kotlin/com/enzonic/home/settings/$file.kt").readText()).map { it.groupValues[1] }
        }
        return written.toSet() + when (page) {
            SettingsPage.GESTURES -> Gesture.entries.map { it.title }
            // Shared with the dock's page, which has it in its file.
            SettingsPage.LIST -> listOf("Widget height")
            // Shared with the list's own page, which has them in its file.
            SettingsPage.DRAWER -> listOf("Edge", "Bend letters away from your thumb", "Tick at each letter")
            else -> emptyList()
        }
    }

    private val sources = mapOf(
        SettingsPage.LOOK to listOf("LookSettings", "Themes"),
        SettingsPage.WALLPAPER to listOf("WallpaperSettings"),
        SettingsPage.LIST to listOf("ListSettings"),
        SettingsPage.HOME to listOf("HomePageSettings"),
        SettingsPage.DOCK to listOf("DockSettings"),
        SettingsPage.DRAWER to listOf("DrawerSettings"),
        SettingsPage.FOLDERS to listOf("FolderSettings"),
        SettingsPage.ICONS to listOf("IconSettings"),
        SettingsPage.BADGES to listOf("BadgeSettings"),
        SettingsPage.MOTION to listOf("MotionSettings"),
        SettingsPage.ATTENTION to listOf("AttentionSettings"),
        SettingsPage.BACKUP to listOf("BackupSettings"),
        SettingsPage.GESTURES to listOf("GestureSettings"),
        SettingsPage.SEARCH to listOf("SearchSettings"),
        SettingsPage.FEED to listOf("FeedSettings"),
        SettingsPage.NOTIFICATIONS to listOf("NotificationSettings"),
        SettingsPage.FOCUS to listOf("FocusSettings"),
        SettingsPage.ACCOUNT to listOf("AccountSettings"),
        SettingsPage.ABOUT to listOf("MainSettings"),
    )

    /** Left out on purpose: rows that come and go with a permission or a step, and links to other pages. */
    private val leftOut = setOf(
        "LOOK: Undo the theme", "LOOK: Also set its wallpaper", "LOOK: Wallpaper",
        "WALLPAPER: Where",
        "LIST: Allow usage access", "LIST: Allow notification access", "LIST: Allow calendar access",
        "HOME: Set your place",
        "DRAWER: Undo the last change to folders and tabs",
        "ICONS: Home pages show names only",
        "BADGES: Allow notification access",
        "ATTENTION: Allow notifications", "ATTENTION: Allow usage access", "ATTENTION: Allow notification access", "ATTENTION: Deliver now",
        "BACKUP: Restart Home", "BACKUP: Undo the last restore", "BACKUP: In this file", "BACKUP: Replace what is ticked", "BACKUP: Cancel",
        "SEARCH: Apps", "SEARCH: Allow access to contacts", "SEARCH: Allow access to your calendar",
        "FEED: Use these coordinates", "FEED: Remove place", "FEED: Allow the calendar",
        "NOTIFICATIONS: Notification marks", "NOTIFICATIONS: Breaks and batches",
        "FOCUS: Show hidden apps",
        "ACCOUNT: What is sent", "ACCOUNT: Undo", "ACCOUNT: Use the saved layout", "ACCOUNT: Keep this phone's layout",
        "ABOUT: Use as your home screen", "ABOUT: Look", "ABOUT: Home", "ABOUT: Attention", "ABOUT: Your setup", "ABOUT: Enzonic Home",
    )
}
