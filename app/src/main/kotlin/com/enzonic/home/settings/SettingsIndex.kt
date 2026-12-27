package com.enzonic.home.settings

import com.enzonic.home.apps.Match
import com.enzonic.home.model.Gesture
import com.enzonic.home.model.StyleId

/**
 * A row that searching Home settings can find. [words] are other things people call it, and [under] is the row that decides
 * whether this one shows. The list home has no grid, so it leaves [grid] rows out.
 */
data class SettingRow(
    val page: SettingsPage,
    val section: String?,
    val title: String,
    val words: String = "",
    val under: String? = null,
    val grid: Boolean = false,
) {
    /** Where to stop on the page, best first: the row, the ones it hangs on, then its section. */
    fun stops(): List<String> {
        val above = generateSequence(under) { title -> settingRows.firstOrNull { it.page == page && it.title == title }?.under }
        return listOf(title) + above + listOfNotNull(section)
    }
}

/** A result: a [row], or the whole [page] when that is null. */
data class SettingFound(val page: SettingsPage, val row: SettingRow?) {
    val title get() = row?.title ?: page.title
    val place get() = listOfNotNull(page.title, row?.section).joinToString()
}

/** A home that is one list has no dock, and only that home has the settings of the list. */
fun SettingsPage.shownIn(style: StyleId) = when (this) {
    SettingsPage.LIST -> style == StyleId.LIST
    SettingsPage.DOCK -> style != StyleId.LIST
    else -> true
}

/** Words someone might type to reach a whole page. */
fun pageWords(page: SettingsPage) = when (page) {
    SettingsPage.MAIN -> "launcher preferences"
    SettingsPage.LOOK -> "theme dark light icons shape appearance"
    SettingsPage.WALLPAPER -> "background photo picture image change lock screen gradients designs plain"
    SettingsPage.LIST -> "favourites alphabet header clock corner button notifications"
    SettingsPage.HOME -> "grid columns rows labels padding scroll effect endless indicator search bar status bar landscape"
    SettingsPage.DOCK -> "hide icons pages background opacity labels"
    SettingsPage.DRAWER -> "drawer sort newest tabs groups suggestions keyboard columns"
    SettingsPage.FOLDERS -> "preview window background animation"
    SettingsPage.ICONS -> "icon pack shape size themed rename"
    SettingsPage.BADGES -> "badges unread count dots numbers corner colour"
    SettingsPage.MOTION -> "animation speed opening effect"
    SettingsPage.ATTENTION -> "break reminder digest batch snooze long session headphones earphones earbuds ear buds bluetooth music"
    SettingsPage.BACKUP -> "export import restore file"
    SettingsPage.GESTURES -> "swipe double tap pinch lock screen torch assistant"
    SettingsPage.SEARCH -> "web engine suggestions contacts results history"
    SettingsPage.FEED -> "weather calendar tasks news location place city"
    SettingsPage.NOTIFICATIONS -> "media players centre"
    SettingsPage.FOCUS -> "hidden apps locked limits screen time"
    SettingsPage.ACCOUNT -> "sign in sync backup login log in"
    SettingsPage.ABOUT -> "version licences permissions"
}

/** One letter would match nearly everything. */
fun isSearch(query: String) = wordsOf(query).sumOf { it.length } >= 2

/**
 * What [query] finds in a home of this [style]. Every word typed has to start a word of the row. Its section and page
 * count too once something of the row itself matches, so "dock background" finds the dock's and "folders" isn't every row
 * on that page.
 */
fun findSettings(query: String, style: StyleId): List<SettingFound> {
    if (!isSearch(query)) return emptyList()
    val typed = wordsOf(query)
    return entries
        .filter { it.found.page.shownIn(style) && !(style == StyleId.LIST && it.found.row?.grid == true) }
        .map { it.found to it.score(typed) }
        .filter { it.second > 0 }
        // Equal scores keep the order of the list: pages first, then rows as they are on the pages.
        .sortedByDescending { it.second }
        .map { it.first }
}

private class Entry(val found: SettingFound, words: String) {
    private val start = wordsOf(found.title).joinToString(" ").let { setOf(it, american(it)) }
    private val title = searchable(found.title)
    private val words = searchable(words)
    private val around = if (found.row == null) emptyList() else searchable("${found.row.section.orEmpty()} ${found.page.title}")

    fun score(typed: List<String>): Int {
        val each = typed.map { word ->
            when {
                title.any { it.startsWith(word) } -> 3
                words.any { it.startsWith(word) } -> 2
                around.any { it.startsWith(word) } -> 1
                else -> return 0
            }
        }
        if (each.all { it == 1 }) return 0
        val whole = typed.joinToString(" ")
        // An average, so a long query is judged by how well its words match and not by how many there are.
        val fit = each.sum() * 10 / each.size
        return fit + if (whole in start) 20 else if (start.any { it.startsWith(whole) }) 5 else 0
    }
}

private val gaps = Regex("[^\\p{L}\\p{N}]+")

private fun wordsOf(text: String) = Match.fold(text).split(gaps).filter { it.isNotEmpty() }

/** The words of a text, with the American spelling next to the British one. */
private fun searchable(text: String) = wordsOf(text).flatMap { setOf(it, american(it)) }

private fun american(text: String) =
    text.replace("colour", "color").replace("favour", "favor").replace("centre", "center").replace("licence", "license")

private class Rows(private val page: SettingsPage, private val into: MutableList<SettingRow>) {
    private var section: String? = null
    private var grid = false

    fun section(title: String?, grid: Boolean = false) {
        section = title
        this.grid = grid
    }

    fun row(title: String, words: String = "", under: String? = null, grid: Boolean = this.grid) {
        into += SettingRow(page, section, title, words, under, grid)
    }
}

/** Every row worth finding, in the order of the pages. SettingsIndexTest compares this with the pages. */
val settingRows: List<SettingRow> = buildList {
    fun page(page: SettingsPage, rows: Rows.() -> Unit) = Rows(page, this).rows()

    page(SettingsPage.LOOK) {
        section("Themes")
        row("Save this look", "theme own")
        section("Light and dark")
        row("When to be dark", "dark mode light night theme")
        row("Dark from", "night mode time", "When to be dark")
        row("Light from", "day mode time", "When to be dark")
        section("Colour")
        row("The style's own colour", "accent green reset")
        row("Your own colour", "accent theme custom")
        section("Font")
        row("Font", "typeface text letters")
        row("Pick a font file", "typeface own custom")
        section("Screen")
        row("Turn with the phone", "rotate rotation landscape sideways")
        row("Press and hold menu", "long press")
    }
    page(SettingsPage.WALLPAPER) {
        row("Choose a photo", "own picture image gallery crop zoom")
        row("Designs", "gradients colour fades built in")
        section("Plain colours")
        row("Mix a colour", "own custom solid plain")
        section("On the home screen")
        row("Behind the home screen", "background dim dimmed solid")
        section("More wallpapers")
        row("Live wallpapers and other apps", "moving animated android phone")
    }
    page(SettingsPage.LIST) {
        section("Alphabet")
        row("Letters at the side", "alphabet a-z scroll")
        row("Edge", "alphabet left right side", "Letters at the side")
        row("Bend letters away from your thumb", "wave", "Letters at the side")
        row("Tick at each letter", "vibrate vibration haptics", "Letters at the side")
        row("Star for favourites", "", "Letters at the side")
        section("Favourites")
        row("Favourite apps", "add remove order reorder pin")
        row("Widget height", "size taller shorter")
        row("Position", "align left centre right top bottom")
        row("Show icons", "names only")
        row("Most used first", "sort order usage")
        row("Show notifications under apps", "messages")
        row("Suggested apps", "suggestions most used")
        row("Suggest left-out apps again", "suggestions", "Suggested apps")
        section("Header")
        row("Clock", "time")
        row("Date", "day calendar")
        row("Weather", "temperature forecast")
        row("Next event", "calendar agenda")
        row("Next alarm", "clock")
        row("Battery", "charge percent")
        row("Music and podcasts", "media player playing")
        section("Corner button")
        row("Show the corner button", "round button")
        row("Tap", "corner button", "Show the corner button")
        row("Swipe up", "corner button", "Show the corner button")
    }
    page(SettingsPage.HOME) {
        section("Grid", grid = true)
        row("Columns", "size")
        row("Rows", "size")
        row("Half cells", "between")
        row("Overlapping widgets", "overlap")
        section("Pages")
        row("Daily feed", "news left page")
        row("Space at the sides", "padding margin")
        row("Space above and below", "padding margin")
        row("Scroll effect", "animation transition swipe")
        row("Endless scrolling", "infinite loop", grid = true)
        row("Wallpaper moves with the pages", "scroll")
        row("Page marks", "indicator dots", grid = true)
        row("Add new apps to home", "installed icons shortcuts", grid = true)
        row("Lock the pages", "layout edit move")
        row("Add widgets", "widget panel clock weather music notes")
        row("Add a page of panels", "dashboard widgets clock weather notes", grid = true)
        section("Search bar")
        row("Place", "search bar widget google hide")
        row("Style", "search bar", "Place")
        row("Weather on the bar", "search temperature", "Place")
        section("Screen")
        row("Hide the status bar", "full screen fullscreen top")
        row("Turn with the phone", "rotate rotation landscape sideways")
        row("Shadow at the top", "status bar")
        row("Shadow at the bottom", "dock")
        section("Labels", grid = true)
        row("Names under icons", "labels app hide text")
        row("Size", "labels names text", "Names under icons")
        row("Colour", "labels names text", "Names under icons")
        row("Text shadow", "labels names", "Names under icons")
        row("Lines", "labels names text long", "Names under icons")
    }
    page(SettingsPage.DOCK) {
        val shown = "Show the dock"
        row(shown, "hide")
        row("Icons side by side", "dock number columns", shown)
        row("Dock pages", "", shown)
        row("Endless scrolling", "dock infinite loop", "Dock pages")
        row("Widget height", "dock size", shown)
        row("Background", "dock", shown)
        row("Background strength", "dock opacity transparent", "Background")
        row("Names under icons", "dock labels text", shown)
        row("Icon size", "dock scale bigger smaller", shown)
    }
    page(SettingsPage.DRAWER) {
        row("View", "list grid pages layout drawer")
        row("Columns", "grid size drawer", "View")
        row("Icon size", "scale bigger smaller drawer")
        row("Names under icons", "labels text drawer", "View")
        row("Background", "opacity transparent drawer")
        row("Card behind apps", "drawer")
        row("Page effect", "scroll animation transition drawer", "View")
        row("Endless pages", "infinite loop scrolling drawer", "View")
        section("Order")
        row("Sort by", "name newest most used alphabetical order")
        row("Letters at the side", "alphabet a-z scroll", "Sort by")
        row("Edge", "alphabet left right side", "Letters at the side")
        row("Bend letters away from your thumb", "wave", "Letters at the side")
        row("Tick at each letter", "vibrate vibration haptics", "Letters at the side")
        row("Suggested apps", "suggestions most used")
        row("Suggest left-out apps again", "suggestions", "Suggested apps")
        section("Search")
        row("Search field", "find apps")
        row("Keyboard at once", "typing open automatically", "Search field")
        section("When you come back")
        row("Keep your place", "remember position")
        row("Close after opening an app", "drawer")
        section("Tabs")
        row("New tab", "groups")
        section("Folders")
        row("New folder", "groups")
        row("Sort into folders", "automatic categories groups")
    }
    page(SettingsPage.FOLDERS) {
        row("Closed folder", "preview icon look")
        row("Background shape", "folder plate")
        row("Background strength", "folder opacity transparent", "Background shape")
        row("Where folders open", "window popup full screen")
        row("Columns", "folder grid size")
        row("App names in folders", "labels text")
        row("Opening animation", "folder motion")
    }
    page(SettingsPage.ICONS) {
        row("Icon pack", "theme install")
        section("Look")
        row("Shape", "round circle square squircle")
        row("Themed icons", "monochrome material you wallpaper colours")
        row("Icon size", "scale bigger smaller")
        section("Your own icons and names")
        row("Change an app's icon or name", "rename label edit custom")
    }
    page(SettingsPage.BADGES) {
        val shown = "Notification marks"
        row("Style", "badges dots numbers count unread", shown)
        row("Corner", "badges place position", shown)
        row("Colour", "badges dots", shown)
        row("Size", "badges dots", shown)
    }
    page(SettingsPage.MOTION) {
        row("Time movements take", "animation speed faster slower off")
        row("Try the speed", "animation test")
        section("Opening apps")
        row("Effect", "animation launch transition", "Time movements take")
        row("Try it", "animation test", "Effect")
    }
    page(SettingsPage.ATTENTION) {
        section("Break reminders")
        row("Remind me to take a break", "screen time rest pause")
        row("After", "break minutes", "Remind me to take a break")
        section("Batches")
        row("Hold notifications until set times", "digest batch silence snooze quiet")
        row("Apps to hold", "digest batch notifications", "Hold notifications until set times")
        row("Deliver", "digest batch notifications hours", "Hold notifications until set times")
        row("Add a time", "digest batch notifications deliver", "Deliver")
        section("Headphones")
        row("Offer music apps", "headphones earphones earbuds ear buds bluetooth speaker podcasts connected")
        row("Apps to offer", "headphones earphones earbuds ear buds bluetooth speaker music podcasts", "Offer music apps")
    }
    page(SettingsPage.BACKUP) {
        row("Save to a file", "backup back up export")
        row("Restore from a file", "backup import")
    }
    page(SettingsPage.GESTURES) {
        fun gestures(vararg all: Gesture) = all.forEach { row(it.title, "gesture action") }
        section("One finger")
        gestures(Gesture.UP, Gesture.DOWN, Gesture.DOUBLE_TAP, Gesture.DOUBLE_TAP_UP, Gesture.DOUBLE_TAP_DOWN)
        section("Two fingers")
        gestures(Gesture.TWO_UP, Gesture.TWO_DOWN, Gesture.PINCH_IN, Gesture.PINCH_OUT, Gesture.TWIST_LEFT, Gesture.TWIST_RIGHT)
        section("Buttons")
        gestures(Gesture.HOME, Gesture.ALPHABET)
        section("Locking and recent apps")
        row("Screen control", "lock accessibility recents turn off")
    }
    page(SettingsPage.SEARCH) {
        section("Results")
        row("Apps in results", "icons list")
        section("What search looks through")
        row("App shortcuts", "actions")
        row("Contacts", "people phone")
        row("Calendar events", "agenda")
        row("Notes and tasks", "to-do")
        row("Settings pages", "android")
        row("Calculator", "sums maths units convert")
        row("Weather", "forecast")
        section("Web")
        row("Web search", "internet online")
        row("Search engine", "google duckduckgo bing web", "Web search")
        row("Suggestions while you type", "web", "Web search")
        row("Only on unmetered networks", "mobile data wifi wi-fi", "Suggestions while you type")
        section("History")
        row("Clear search history", "delete recent privacy")
    }
    page(SettingsPage.FEED) {
        row("On the feed", "cards order show hide")
        section("Weather")
        row("Fahrenheit", "celsius temperature units degrees")
        section(null)
        row("Calendars", "events agenda")
        row("News feeds", "rss website sources", "On the feed")
    }
    page(SettingsPage.NOTIFICATIONS) {
        row("Notification access", "permission allow")
        row("Ignored apps", "hide mute")
    }
    page(SettingsPage.FOCUS) {
        row("Screen time", "usage today week")
        section("Focus modes")
        row("Add a focus mode", "work sleep distraction")
        section("Apps")
        row("App limits", "timer minutes daily")
        row("Locked apps", "fingerprint pin password privacy")
        row("Hidden apps", "hide private secret privacy")
    }
    page(SettingsPage.ACCOUNT) {
        section("Layout sync")
        row("Sync layout", "account cloud backup")
        row("Delete the saved copy", "account sync remove cloud", "Sync layout")
        section("Account")
        row("Sign out", "log out logout")
    }
    page(SettingsPage.ABOUT) {
        row("Permissions", "app info android")
        section("What Home uses")
        row("Weather data", "met norway licence")
        row("Onest typeface", "font licence")
        row("AndroidX, Kotlin and OkHttp", "licence open source")
        row("Public Suffix List", "licence")
    }
}

private val entries: List<Entry> by lazy {
    // Home settings itself is the page being searched.
    val pages = SettingsPage.entries.filter { it != SettingsPage.MAIN }.map { Entry(SettingFound(it, null), pageWords(it)) }
    pages + settingRows.map { Entry(SettingFound(it.page, it), it.words) }
}
