package com.enzonic.home.apps

import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Page
import com.enzonic.home.model.Placed
import org.junit.Assert.assertEquals
import org.junit.Test

class NewAppsTest {
    private fun app(pkg: String, installed: Long, mine: Boolean = true, cls: String = "Main") =
        InstalledApp(AppKey(pkg, cls), installed, mine)

    private fun pick(apps: List<InstalledApp>, layout: Layout = Layout(), hidden: Set<AppKey> = emptySet()) =
        newAppsFor(layout, apps, since = 100, hidden = hidden, own = "home").map { it.pkg }

    @Test
    fun `only apps installed since, oldest first`() {
        assertEquals(listOf("b", "c"), pick(listOf(app("c", 300), app("a", 100), app("b", 200))))
    }

    @Test
    fun `work apps, hidden apps and Home itself are left out`() {
        val apps = listOf(app("work", 200, mine = false), app("secret", 200), app("home", 200), app("ok", 200))
        assertEquals(listOf("ok"), pick(apps, hidden = setOf(AppKey("secret", "Main"))))
    }

    @Test
    fun `an app already there is not added again, and a package only once`() {
        val there = Layout(pages = listOf(Page("p", listOf(Placed(AppItem("i", AppKey("a", "Main")), 0, 0)))))
        val apps = listOf(app("a", 200), app("b", 200, cls = "One"), app("b", 200, cls = "Two"))
        assertEquals(listOf("b"), pick(apps, layout = there))
    }
}
