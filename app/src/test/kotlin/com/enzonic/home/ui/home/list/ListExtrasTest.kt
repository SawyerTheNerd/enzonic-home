package com.enzonic.home.ui.home.list

import com.enzonic.home.data.HomeJson
import com.enzonic.home.model.Action
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.ListLook
import com.enzonic.home.model.Side
import com.enzonic.home.ui.StarMark
import com.enzonic.home.ui.barMarks
import com.enzonic.home.ui.onLeft
import com.enzonic.home.ui.onRight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListExtrasTest {
    private fun key(name: String) = AppKey("p.$name", "c", 0)

    @Test
    fun eachSideTakesItsOwnEdges() {
        assertEquals(listOf(true, true), listOf(Side.BOTH.onLeft, Side.BOTH.onRight))
        assertEquals(listOf(true, false), listOf(Side.LEFT.onLeft, Side.LEFT.onRight))
        assertEquals(listOf(false, true), listOf(Side.RIGHT.onLeft, Side.RIGHT.onRight))
    }

    @Test
    fun savedListSettingsStillDecode() {
        fun read(json: String) = HomeJson.decodeFromString(ListLook.serializer(), json)
        assertEquals(ListLook(alphabet = Side.LEFT), read("""{"alphabet":"LEFT"}"""))
        // A value that is no longer a side.
        assertEquals(ListLook(), read("""{"alphabet":"OFF"}"""))
        val off = ListLook(alphabet = Side.LEFT, letters = false)
        assertEquals(off, read(HomeJson.encodeToString(ListLook.serializer(), off)))
    }

    @Test
    fun theStarGoesAboveTheLetters() {
        assertEquals(listOf(StarMark, "#", "A"), barMarks(listOf("#", "A"), star = true))
        assertEquals(listOf("#", "A"), barMarks(listOf("#", "A"), star = false))
        assertEquals(emptyList<String>(), barMarks(emptyList(), star = true))
    }

    @Test
    fun appsInFavouritesIncludeFoldersAndAppActions() {
        val items = listOf(
            AppItem("1", key("a")),
            FolderItem("2", "F", listOf(AppItem("3", key("b")))),
            ActionItem("4", Action(GestureAction.APP, app = key("c"))),
        )
        assertEquals(setOf(key("a"), key("b"), key("c")), appsIn(items))
    }

    @Test
    fun aRenamedAppCountsUnderItsNewName() {
        assertEquals(setOf(key("a"), key("new")), appsIn(listOf(AppItem("1", key("a")))) { key("new") })
    }

    @Test
    fun theHintOnlyPromisesASwipeThatOpensAllApps() {
        assertTrue(allAppsHint(swipeUpOpens = true).startsWith("Swipe up"))
        assertTrue(allAppsHint(swipeUpOpens = false).contains("tap All apps"))
    }

    @Test
    fun onlyAnUnbrokenPushPastTheEndAddsUp() {
        assertEquals(-30f, pushedPast(pushedPast(0f, -10f), -20f), 0f)
        assertEquals(0f, pushedPast(-30f, 0f), 0f)
        assertEquals(0f, pushedPast(-30f, 5f), 0f)
    }

    @Test
    fun suggestionSlotsFitTheWidth() {
        assertEquals(5, suggestionSlots(360f))
        assertEquals(4, suggestionSlots(224f))
        assertEquals(1, suggestionSlots(10f))
    }
}
