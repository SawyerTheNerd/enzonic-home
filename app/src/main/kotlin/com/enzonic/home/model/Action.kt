package com.enzonic.home.model

import kotlinx.serialization.Serializable

/** What a gesture, an icon or a button can do. */
@Serializable
enum class GestureAction(val title: String) {
    NONE("Nothing"),
    DRAWER("All apps"),
    SEARCH("Search"),
    NOTIFICATIONS("Notifications in Home"),
    FOCUS("Focus modes"),
    MAIN_PAGE("Main page"),
    FEED("Feed"),
    PAGES("Page overview"),
    DOCK("Show or hide the dock"),
    NIGHT("Switch light and dark"),
    SETTINGS("Home settings"),
    APP("Open an app"),
    SHORTCUT("Open an app shortcut"),
    SYSTEM_SHADE("Android notification shade"),
    QUICK_SETTINGS("Quick settings"),
    LOCK("Lock the screen"),
    RECENTS("Recent apps"),
    ASSISTANT("Assistant"),
    TORCH("Torch"),
    WALLPAPER("Wallpaper"),
    PHONE_SETTINGS("Phone settings"),
}

/** [app] goes with [GestureAction.APP] and, with [shortcut], [GestureAction.SHORTCUT]. [label] is that app's or shortcut's name. */
@Serializable
data class Action(
    val kind: GestureAction = GestureAction.NONE,
    val app: AppKey? = null,
    val shortcut: String? = null,
    val label: String? = null,
) {
    val title: String get() = label?.takeIf { app != null } ?: kind.title

    /** False for "open an app" without an app, which can only come from a damaged file. */
    val isComplete: Boolean
        get() = when (kind) {
            GestureAction.APP -> app != null
            GestureAction.SHORTCUT -> app != null && shortcut != null
            else -> true
        }

    companion object {
        val NONE = Action()
    }
}

enum class Gesture(val title: String) {
    UP("Swipe up"),
    DOWN("Swipe down"),
    DOUBLE_TAP("Double tap"),
    TWO_UP("Swipe up with two fingers"),
    TWO_DOWN("Swipe down with two fingers"),
    PINCH_IN("Pinch in"),
    PINCH_OUT("Pinch out"),
    TWIST_LEFT("Turn two fingers left"),
    TWIST_RIGHT("Turn two fingers right"),
    DOUBLE_TAP_UP("Double tap and swipe up"),
    DOUBLE_TAP_DOWN("Double tap and swipe down"),
    HOME("Home button on the main page"),
    ALPHABET("Double tap the alphabet"),
}

@Serializable
data class Gestures(
    val up: Action = Action(GestureAction.DRAWER),
    val down: Action = Action(GestureAction.SEARCH),
    val doubleTap: Action = Action.NONE,
    val twoUp: Action = Action.NONE,
    val twoDown: Action = Action.NONE,
    val pinchIn: Action = Action(GestureAction.PAGES),
    val pinchOut: Action = Action.NONE,
    val twistLeft: Action = Action.NONE,
    val twistRight: Action = Action.NONE,
    val doubleTapUp: Action = Action.NONE,
    val doubleTapDown: Action = Action.NONE,
    val home: Action = Action.NONE,
    val alphabet: Action = Action.NONE,
) {
    operator fun get(gesture: Gesture): Action = when (gesture) {
        Gesture.UP -> up
        Gesture.DOWN -> down
        Gesture.DOUBLE_TAP -> doubleTap
        Gesture.TWO_UP -> twoUp
        Gesture.TWO_DOWN -> twoDown
        Gesture.PINCH_IN -> pinchIn
        Gesture.PINCH_OUT -> pinchOut
        Gesture.TWIST_LEFT -> twistLeft
        Gesture.TWIST_RIGHT -> twistRight
        Gesture.DOUBLE_TAP_UP -> doubleTapUp
        Gesture.DOUBLE_TAP_DOWN -> doubleTapDown
        Gesture.HOME -> home
        Gesture.ALPHABET -> alphabet
    }

    fun with(gesture: Gesture, action: Action): Gestures = when (gesture) {
        Gesture.UP -> copy(up = action)
        Gesture.DOWN -> copy(down = action)
        Gesture.DOUBLE_TAP -> copy(doubleTap = action)
        Gesture.TWO_UP -> copy(twoUp = action)
        Gesture.TWO_DOWN -> copy(twoDown = action)
        Gesture.PINCH_IN -> copy(pinchIn = action)
        Gesture.PINCH_OUT -> copy(pinchOut = action)
        Gesture.TWIST_LEFT -> copy(twistLeft = action)
        Gesture.TWIST_RIGHT -> copy(twistRight = action)
        Gesture.DOUBLE_TAP_UP -> copy(doubleTapUp = action)
        Gesture.DOUBLE_TAP_DOWN -> copy(doubleTapDown = action)
        Gesture.HOME -> copy(home = action)
        Gesture.ALPHABET -> copy(alphabet = action)
    }

    fun map(change: (Action) -> Action): Gestures =
        Gesture.entries.fold(this) { g, gesture -> g.with(gesture, change(g[gesture])) }
}
