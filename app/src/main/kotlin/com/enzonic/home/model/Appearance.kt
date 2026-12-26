package com.enzonic.home.model

import kotlinx.serialization.Serializable

@Serializable
enum class StyleId { ENZONIC, MATERIAL_YOU, MINIMAL, DASHBOARD, LIST }

@Serializable
enum class ThemeMode(val title: String) {
    SYSTEM("Same as phone"), LIGHT("Light"), DARK("Dark"), TIMES("Dark at set times")
}

@Serializable
enum class IconShape(val title: String) {
    CIRCLE("Circle"), SQUIRCLE("Squircle"), ROUNDED("Rounded square"), SQUARE("Square"), TEARDROP("Teardrop"),
    NONE("As the app drew it")
}

@Serializable
enum class Backdrop(val title: String) { WALLPAPER("Wallpaper"), DIMMED("Dimmed wallpaper"), SOLID("Plain colour") }

@Serializable
enum class DrawerMode(val title: String) { GRID("Icon grid"), LIST("List"), PAGES("Pages side by side") }

@Serializable
enum class FontChoice(val title: String) {
    STYLE("Follow the style"), PHONE("Phone's font"), LIGHT("Light"), CONDENSED("Condensed"), SERIF("Serif"),
    MONO("Monospace"), CASUAL("Casual"), CURSIVE("Handwritten"), OWN("Your own font file")
}

@Serializable
enum class MenuStyle(val title: String) { LIST("List"), ICONS("Shortcuts as icons") }

/** How pages move as they are swiped, on the home screen and in all apps. */
@Serializable
enum class PageEffect(val title: String) {
    SLIDE("Slide"), FADE("Fade"), ZOOM("Zoom"), CUBE("Cube"), FLIP("Flip"), CARDS("Card stack"), TURN("Turn")
}

@Serializable
enum class Indicator(val title: String) { DOTS("Dots"), LINE("Line"), NUMBER("Number"), NONE("None") }

@Serializable
enum class SearchBarPlace(val title: String) {
    TOP("At the top"), ABOVE_DOCK("Above the dock"), BELOW_DOCK("Below the dock"), OFF("Off")
}

@Serializable
enum class BarStyle(val title: String) { FILLED("Filled"), GLASS("See-through"), OUTLINE("Outline"), LINE("Line") }

/** The home pages. A null [searchBar] follows the style. */
@Serializable
data class Pages(
    val feed: Boolean = true,
    /** Nothing on the home screen can be moved, added or removed. */
    val locked: Boolean = false,
    /** Extra space at the sides, and at top and bottom, in dp. */
    val padH: Int = 0,
    val padV: Int = 0,
    val effect: PageEffect = PageEffect.SLIDE,
    val endless: Boolean = false,
    val wallpaperScroll: Boolean = true,
    val indicator: Indicator = Indicator.DOTS,
    val addNewApps: Boolean = false,
    val hideStatusBar: Boolean = false,
    val shadowTop: Boolean = false,
    val shadowBottom: Boolean = false,
    val searchBar: SearchBarPlace? = null,
    val barStyle: BarStyle = BarStyle.FILLED,
    val barWeather: Boolean = false,
)

/** Names under icons. [colour] is ARGB; null picks light or dark by the wallpaper. */
@Serializable
data class Labels(
    val show: Boolean? = null,
    val scale: Float = 1f,
    val colour: Int? = null,
    val shadow: Boolean = true,
    val lines: Int = 1,
)

@Serializable
enum class DockShow(val title: String) { ALWAYS("Always"), GESTURE("After a gesture"), NEVER("Never") }

@Serializable
enum class PlateShape(val title: String) {
    STYLE("Follow the style"), NONE("None"), BAR("Full width"), CARD("Card"), PILL("Pill")
}

@Serializable
data class DockLook(
    val show: DockShow = DockShow.ALWAYS,
    val background: PlateShape = PlateShape.STYLE,
    val opacity: Float = 1f,
    val labels: Boolean = false,
    val endless: Boolean = false,
    val iconScale: Float = 1f,
)

@Serializable
enum class AppSort(val title: String) { NAME("Name"), NEWEST("Newest first"), USE("Most used first") }

/** All apps. A null [mode] follows the style. */
@Serializable
data class DrawerLook(
    val mode: DrawerMode? = null,
    val columns: Int = 4,
    val iconScale: Float = 1f,
    val labels: Boolean = true,
    val opacity: Float = 1f,
    /** A card behind the apps. */
    val cards: Boolean = false,
    val sort: AppSort = AppSort.NAME,
    val suggestions: Boolean = true,
    val search: Boolean = true,
    /** Opens the keyboard as soon as all apps opens. */
    val keyboard: Boolean = false,
    /** Comes back to the place in the list where it was left. */
    val remember: Boolean = false,
    val close: Boolean = true,
    val letters: Boolean = true,
    val effect: PageEffect = PageEffect.SLIDE,
    val endless: Boolean = false,
)

@Serializable
enum class FolderPreview(val title: String) { GRID("Grid"), STACK("Stack"), FAN("Fan"), LINE("Line") }

@Serializable
enum class FolderWindow(val title: String) { CENTER("In the middle"), BOTTOM("At the bottom"), FULL("Full screen") }

@Serializable
enum class FolderPlate(val title: String) { ICON("Same as icons"), CIRCLE("Circle"), SQUARE("Square"), NONE("None") }

@Serializable
enum class OpenEffect(val title: String) { ZOOM("Zoom"), RISE("Rise"), FADE("Fade"), NONE("None") }

@Serializable
data class FolderLook(
    val preview: FolderPreview = FolderPreview.GRID,
    val plate: FolderPlate = FolderPlate.ICON,
    val opacity: Float = 1f,
    val window: FolderWindow = FolderWindow.CENTER,
    val columns: Int = 4,
    val labels: Boolean = true,
    val transition: OpenEffect = OpenEffect.ZOOM,
)

@Serializable
enum class BadgeStyle(val title: String) { NUMBER("Number"), DOT("Dot") }

@Serializable
enum class Corner(val title: String) {
    TOP_RIGHT("Top right"), TOP_LEFT("Top left"), BOTTOM_RIGHT("Bottom right"), BOTTOM_LEFT("Bottom left")
}

@Serializable
enum class BadgeColour(val title: String) { ACCENT("Home's accent"), APP("The app's colour"), RED("Red") }

@Serializable
data class BadgeLook(
    val show: Boolean = true,
    val style: BadgeStyle = BadgeStyle.NUMBER,
    val corner: Corner = Corner.TOP_RIGHT,
    val scale: Float = 1f,
    val colour: BadgeColour = BadgeColour.ACCENT,
)

@Serializable
enum class Side(val title: String) { RIGHT("Right"), LEFT("Left"), BOTH("Both sides") }

@Serializable
enum class ListAlign(val title: String) { TOP("Top"), CENTER("Middle"), BOTTOM("Bottom") }

/** The list style: one column of favourites with an alphabet along the edge. */
@Serializable
data class ListLook(
    val alphabet: Side = Side.RIGHT,
    /** Whether the home page has the alphabet. All apps has its own switch and uses [alphabet] either way. */
    val letters: Boolean = true,
    val wave: Boolean = true,
    val haptics: Boolean = true,
    val icons: Boolean = true,
    val align: ListAlign = ListAlign.CENTER,
    val clock: Boolean = true,
    val date: Boolean = true,
    val weather: Boolean = true,
    val event: Boolean = true,
    val alarm: Boolean = true,
    val battery: Boolean = false,
    val media: Boolean = true,
    /** Message text under the app it came from. */
    val notices: Boolean = true,
    val sortByUse: Boolean = false,
    /** A star above the alphabet that leads back to the favourites. */
    val star: Boolean = true,
    /** A row of the apps opened most, under the favourites. */
    val suggestions: Boolean = false,
    val showCorner: Boolean = true,
    val corner: Action = Action(GestureAction.SEARCH),
    val cornerUp: Action = Action(GestureAction.DRAWER),
)

@Serializable
enum class LaunchEffect(val title: String) {
    PHONE("Phone's own"), REVEAL("Grow from the icon"), RISE("Rise"), FADE("Fade"), NONE("None")
}

/** [speed] multiplies how long Home's own movements take; 0 turns them off. */
@Serializable
data class Motion(val speed: Float = 1f, val launch: LaunchEffect = LaunchEffect.REVEAL)

/** How Home looks and behaves. A null choice follows the chosen style. This is what layout sync carries. */
@Serializable
data class Appearance(
    val style: StyleId = StyleId.ENZONIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Minutes after midnight, for [ThemeMode.TIMES]. */
    val nightFrom: Int = 21 * 60,
    val nightTo: Int = 7 * 60,
    val accent: Int? = null,
    val font: FontChoice = FontChoice.STYLE,
    val shape: IconShape? = null,
    val themedIcons: Boolean? = null,
    /** The package of an icon pack. A phone without it shows the apps' own icons. */
    val iconPack: String? = null,
    val iconScale: Float = 1f,
    val backdrop: Backdrop? = null,
    val rotate: Boolean = false,
    val menu: MenuStyle = MenuStyle.LIST,
    val pages: Pages = Pages(),
    val labels: Labels = Labels(),
    val dock: DockLook = DockLook(),
    val drawer: DrawerLook = DrawerLook(),
    val folders: FolderLook = FolderLook(),
    val badges: BadgeLook = BadgeLook(),
    val list: ListLook = ListLook(),
    val motion: Motion = Motion(),
    val gestures: Gestures = Gestures(),
) {
    /** Whether every number is one the settings could have produced. */
    fun isSane(): Boolean =
        listOf(iconScale, labels.scale, dock.iconScale, drawer.iconScale, badges.scale).all { it in SCALE } &&
            listOf(dock.opacity, drawer.opacity, folders.opacity).all { it in 0f..1f } &&
            nightFrom in 0 until DAY && nightTo in 0 until DAY && motion.speed in 0f..2f &&
            pages.padH in PADDING && pages.padV in PADDING && labels.lines in 1..2 &&
            drawer.columns in DRAWER_COLUMNS && folders.columns in FOLDER_COLUMNS

    /** Whether [minute] of the day falls in the dark hours, which may run past midnight. */
    fun isNight(minute: Int) = when {
        nightFrom == nightTo -> false
        nightFrom < nightTo -> minute in nightFrom until nightTo
        else -> minute >= nightFrom || minute < nightTo
    }

    /** Changes every action, wherever it is set. */
    fun mapActions(change: (Action) -> Action) = copy(
        gestures = gestures.map(change),
        list = list.copy(corner = change(list.corner), cornerUp = change(list.cornerUp)),
    )

    companion object {
        val SCALE = 0.5f..2f
        val PADDING = 0..64
        val DRAWER_COLUMNS = 3..10
        val FOLDER_COLUMNS = 2..6
        private const val DAY = 24 * 60
    }
}

/** Facts about this phone that never leave it. */
@Serializable
data class DeviceState(val onboarded: Boolean = false, val seeded: Boolean = false)
