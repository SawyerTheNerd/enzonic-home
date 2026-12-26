package com.enzonic.home.apps

import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.AppSort
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Side
import com.enzonic.home.search.Opened
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerLogicTest {
    private fun key(pkg: String, cls: String = "Main", user: Long = 0) = AppKey(pkg, cls, user)
    private val a = key("a")
    private val b = key("b")
    private val c = key("c")
    private val installed = setOf(a, b, c)

    private val names = listOf("Alpha", "Beta", "Gamma")
    private val age = mapOf("Alpha" to 1L, "Beta" to 3L, "Gamma" to 2L)
    private val used = mapOf("Gamma" to 5)

    private fun sorted(sort: AppSort) = sortApps(names, sort, { age.getValue(it) }, { used[it] ?: 0 })

    @Test fun `sorting keeps name order among equals`() {
        assertEquals(names, sorted(AppSort.NAME))
        assertEquals(listOf("Beta", "Gamma", "Alpha"), sorted(AppSort.NEWEST))
        assertEquals(listOf("Gamma", "Alpha", "Beta"), sorted(AppSort.USE))
    }

    @Test fun `suggestions go by count, skip left out and gone apps, and stop at the limit`() {
        val history = listOf(Opened(a, 1), Opened(b, 4), Opened(key("gone"), 9), Opened(c, 2))
        fun suggest(leftOut: List<AppKey>, max: Int) = suggestedApps(listOf(a, b, c), { it }, history, leftOut, max)
        assertEquals(listOf(b, c, a), suggest(emptyList(), 5))
        assertEquals(listOf(c), suggest(listOf(b), 1))
    }

    @Test fun `letters start where they are first met, after what is in front`() {
        val starts = letterStarts(listOf("1Password", "Ärger", "apple", "Bank"), offset = 2)
        assertEquals(mapOf("#" to 2, "A" to 3, "B" to 5), starts)
        assertNull(letterAt(starts, 1))
        assertEquals("A", letterAt(starts, 4))
        assertEquals("B", letterAt(starts, 40))
    }

    @Test fun `pages are counted and wrap both ways`() {
        assertEquals(1, pagesFor(0, 20))
        assertEquals(1, pagesFor(20, 20))
        assertEquals(2, pagesFor(21, 20))
        assertEquals(2, wrapPage(-1, 3))
        assertEquals(1, wrapPage(3001, 3))
    }

    private val two = GroupsData(folders = listOf(AppGroup("1", "One", listOf(a)), AppGroup("2", "Two")))

    @Test fun `an app is in one folder at most but any number of tabs`() {
        val moved = two.toggle(GroupKind.FOLDER, "2", a, installed)
        assertEquals(listOf(emptyList(), listOf(a)), moved.folders.map { it.apps })
        val tabbed = GroupsData(tabs = two.folders).toggle(GroupKind.TAB, "2", a, installed)
        assertEquals(listOf(listOf(a), listOf(a)), tabbed.tabs.map { it.apps })
        assertEquals(emptyList<AppKey>(), moved.toggle(GroupKind.FOLDER, "2", a, installed).folders[1].apps)
    }

    @Test fun `an app whose activity was renamed is still in its group`() {
        val old = key("a", "Old")
        val data = GroupsData(folders = listOf(AppGroup("1", "One", listOf(old, b))))
        assertTrue(data.folders[0].holds(a, installed))
        assertEquals(listOf(b), data.toggle(GroupKind.FOLDER, "1", a, installed).folders[0].apps)
    }

    @Test fun `putting several in a folder keeps those there and takes the rest from other folders`() {
        val data = GroupsData(folders = listOf(AppGroup("1", "One", listOf(a)), AppGroup("2", "Two", listOf(key("b", "Old")))))
        val put = data.put(GroupKind.FOLDER, "2", listOf(a, b, c), installed)
        assertEquals(listOf(emptyList(), listOf(key("b", "Old"), a, c)), put.folders.map { it.apps })
        assertEquals(data, data.put(GroupKind.FOLDER, "gone", listOf(a), installed))
    }

    @Test fun `tabs take apps without taking them from each other`() {
        val data = GroupsData(tabs = listOf(AppGroup("1", "One", listOf(a)), AppGroup("2", "Two")))
        assertEquals(listOf(listOf(a), listOf(a, b)), data.put(GroupKind.TAB, "2", listOf(a, b), installed).tabs.map { it.apps })
    }

    @Test fun `several apps go to home as icons or as one folder`() {
        val icons = addedToHome(Layout(), listOf(a, b), 0).pages.flatMap { p -> p.items.map { it.item } }
        assertEquals(listOf(a, b), icons.map { (it as AppItem).app })
        val folder = folderOnHome(Layout(), listOf(a, b), 0).pages.flatMap { p -> p.items.map { it.item } }.single() as FolderItem
        assertEquals(listOf(a, b), folder.items.map { (it as AppItem).app })
        val empty = Layout()
        assertEquals(empty, folderOnHome(empty, listOf(a), 0))
    }

    @Test fun `both sides puts the drawer letters on each edge`() {
        assertEquals(listOf(Side.RIGHT), letterSides(Side.RIGHT))
        assertEquals(listOf(Side.LEFT), letterSides(Side.LEFT))
        assertEquals(listOf(Side.LEFT, Side.RIGHT), letterSides(Side.BOTH))
    }

    @Test fun `groups move, rename and forget uninstalled apps`() {
        assertEquals(listOf("2", "1"), two.move(GroupKind.FOLDER, "1", 1).folders.map { it.id })
        assertEquals(listOf("1", "2"), two.move(GroupKind.FOLDER, "1", -1).folders.map { it.id })
        assertEquals("New", two.rename(GroupKind.FOLDER, "1", "New").folders[0].name)
        val data = two.copy(unsuggested = listOf(a, key("a", user = 10)))
        val gone = data.withoutPackage("a", 0)
        assertEquals(emptyList<AppKey>(), gone.folders[0].apps)
        assertEquals(listOf(key("a", user = 10)), gone.unsuggested)
    }

    @Test fun `sorting into folders uses known apps and categories, and settles`() {
        val apps = listOf(
            Candidate(key("com.whatsapp"), -1),
            Candidate(key("com.discord"), -1),
            Candidate(key("chess"), 0),
            Candidate(key("go"), 0),
            Candidate(key("lonely.news"), 5),
            Candidate(key("unknown"), -1),
        )
        val all = apps.mapTo(HashSet()) { it.key }
        val plan = Categories.plan(apps, emptyList(), all)
        assertEquals(listOf("Games", "Social"), plan.map { it.name })
        var next = 0
        val sorted = Categories.apply(GroupsData(), plan) { "${next++}" }
        assertEquals(2, sorted.folders.size)
        assertTrue(Categories.plan(apps, sorted.folders, all).isEmpty())
    }

    @Test fun `an existing folder of the same name takes even one app`() {
        val folders = listOf(AppGroup("g", "games"))
        val plan = Categories.plan(listOf(Candidate(a, 0)), folders, installed)
        assertEquals(listOf(PlannedFolder("Games", listOf(a), "g")), plan)
        assertEquals(listOf(a), Categories.apply(GroupsData(folders = folders), plan).folders.single().apps)
    }
}
