package com.enzonic.home

import com.enzonic.home.model.Action
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Layout
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.mapActions

/** Shortcut ids by the package and profile they belong to. */
typealias Pins = Map<Pair<String, Long>, Set<String>>

/** Every shortcut that an icon, a swipe or a gesture still opens. */
fun pinsOf(layout: Layout?, appearance: Appearance?): Pins {
    val pins = HashMap<Pair<String, Long>, MutableSet<String>>()
    fun add(pkg: String, user: Long, id: String) {
        pins.getOrPut(pkg to user) { HashSet() }.add(id)
    }
    fun note(action: Action): Action {
        val app = action.app
        val shortcut = action.shortcut
        if (action.kind == GestureAction.SHORTCUT && app != null && shortcut != null) add(app.pkg, app.user, shortcut)
        return action
    }
    layout?.allItems()?.forEach { item ->
        if (item is ShortcutItem) add(item.pkg, item.user, item.shortcutId)
        item.mapActions(::note)
    }
    appearance?.mapActions(::note)
    return pins
}

fun mergePins(vararg all: Pins): Pins =
    all.flatMap { it.keys }.toSet().associateWith { owner -> all.flatMapTo(HashSet<String>()) { it[owner].orEmpty() } }
