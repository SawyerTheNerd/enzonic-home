package com.enzonic.home.apps

import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.StyleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedTest {
    private fun key(pkg: String) = AppKey(pkg, "$pkg.Main", 0)

    private fun app(pkg: String, system: Boolean = true) = SeedApp(key(pkg), system)

    private val phone = Everyday(listOf("dial", "sms", "web", "camera"), listOf("calendar", "clock", "photos", "maps"))
    private val installed = listOf("dial", "sms", "web", "camera", "calendar", "clock", "photos", "maps", "other", "home")
        .map { app(it) }

    private fun names(keys: Iterable<AppKey>) = keys.map { it.pkg }

    private fun favourites(style: StyleId, apps: List<SeedApp> = installed, everyday: Everyday = phone) =
        LayoutOps.favourites(starterLayout(style, apps, everyday, "home")).map { (it as AppItem).app.pkg }

    @Test
    fun listStartsWithPhoneMessagesCameraBrowser() {
        assertEquals(listOf("dial", "sms", "camera", "web", "calendar", "clock", "photos", "maps"), favourites(StyleId.LIST))
        assertTrue(starterLayout(StyleId.LIST, installed, phone, "home").dock.isEmpty())
    }

    @Test
    fun listSkipsWhatThePhoneDoesNotHave() {
        val apps = listOf(app("dial"), app("web"), app("home"))
        assertEquals(listOf("dial", "web"), favourites(StyleId.LIST, apps, Everyday(listOf("dial", "gone", "web"), listOf("web"))))
    }

    @Test
    fun listWithNothingKnownTakesWhatIsInstalled() {
        val apps = listOf(app("a"), app("b", system = false), app("home"))
        assertEquals(listOf("b", "a"), names(listFavourites(apps, Everyday(emptyList()), "home")))
    }

    @Test
    fun manyFavouritesRunOntoASecondPageInOrder() {
        val picks = (1..15).map { key("a$it") }
        val layout = listLayout(picks)
        assertEquals(2, layout.pages.size)
        assertEquals(names(picks), LayoutOps.favourites(layout).map { (it as AppItem).app.pkg })
    }

    @Test
    fun gridKeepsTheDockAndPutsEverydayAppsFirstOnThePage() {
        val layout = starterLayout(StyleId.ENZONIC, installed, phone, "home")
        assertEquals(listOf("dial", "sms", "web", "camera"), layout.dock.map { (it as AppItem).app.pkg })
        assertEquals(listOf("calendar", "clock", "photos", "maps"), favourites(StyleId.ENZONIC).dropLast(4))
    }

    @Test
    fun goingBackAndForthRestores() {
        fun again(style: StyleId, from: StyleId) =
            restarted(starterLayout(from, installed, phone, "home"), style, installed, phone, "home")
        assertTrue(again(StyleId.LIST, StyleId.ENZONIC).dock.isEmpty())
        assertEquals(4, again(StyleId.ENZONIC, StyleId.LIST).dock.size)
        assertEquals(1, again(StyleId.MINIMAL, StyleId.DASHBOARD).pages.size)
    }

    @Test
    fun aChangedLayoutStays() {
        val changed = withFavourite(starterLayout(StyleId.ENZONIC, installed, phone, "home"), key("other"), true)
        assertEquals(changed, restarted(changed, StyleId.LIST, installed, phone, "home"))
        assertEquals(changed, restarted(changed, StyleId.ENZONIC, installed, phone, "home"))
    }

    @Test
    fun aWidgetAboveTheDockCountsAsAChange() {
        for (layout in listOf(starterLayout(StyleId.ENZONIC, installed, phone, "home"), Layout())) {
            val changed = layout.copy(dockWidget = PanelItem(kind = PanelKind.CLOCK))
            assertEquals(changed, restarted(changed, StyleId.ENZONIC, installed, phone, "home"))
        }
    }

    @Test
    fun favouritesAreAddedAtTheEndAndTakenOut() {
        val start = starterLayout(StyleId.LIST, installed, phone, "home")
        val added = withFavourite(start, key("other"), true)
        assertEquals("other", (LayoutOps.favourites(added).last() as AppItem).app.pkg)
        assertEquals(added, withFavourite(added, key("other"), true))
        assertEquals(favouriteApps(start), favouriteApps(withFavourite(added, key("other"), false)))
    }
}
