package com.enzonic.home.ui.home

import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.FolderPreview
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.OpenEffect
import com.enzonic.home.model.ShortcutItem
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** The sums behind folders and notification marks, kept free of Android so they can be tested. */

/** One small icon on a closed folder. [x] and [y] are its centre and [size] its width, as parts of the folder's width. */
internal data class Slot(val item: Int, val x: Float, val y: Float, val size: Float, val turn: Float = 0f)

/** Where the first apps sit on a closed folder, in drawing order: the ones at the back come first. */
internal fun previewSlots(preview: FolderPreview, count: Int): List<Slot> = when (preview) {
    FolderPreview.GRID -> List(min(count, 4)) { Slot(it, if (it % 2 == 0) 0.31f else 0.69f, if (it < 2) 0.31f else 0.69f, 0.33f) }
    FolderPreview.STACK -> {
        val n = min(count, 3)
        // Centred as a whole, however many there are.
        List(n) { Slot(it, 0.5f, 0.5f + (n - 1) * 0.06f - it * 0.12f, 0.58f - it * 0.07f) }.reversed()
    }
    FolderPreview.FAN -> {
        val side = listOf(Slot(1, 0.34f, 0.53f, 0.46f, -16f), Slot(2, 0.66f, 0.53f, 0.46f, 16f))
        side.take((min(count, 3) - 1).coerceAtLeast(0)) + List(min(count, 1)) { Slot(0, 0.5f, 0.49f, 0.54f) }
    }
    FolderPreview.LINE -> {
        val n = min(count, 3)
        List(n) { Slot(it, 0.5f + (it - (n - 1) / 2f) * 0.29f, 0.5f, 0.28f) }
    }
}

/** A folder whose apps are all hidden and that holds no widgets: its place stays, but nothing is drawn there. */
internal fun allHidden(folder: FolderItem, shown: List<IconItem>): Boolean =
    folder.items.isNotEmpty() && shown.isEmpty() && folder.wide.isEmpty()

/** What a folder may show: hidden apps and everything that belongs to them are left out. */
internal fun shownItems(items: List<IconItem>, hidden: Set<AppKey>, resolve: (AppKey) -> AppKey = { it }): List<IconItem> {
    if (hidden.isEmpty()) return items
    fun hiddenPackage(pkg: String, user: Long) = hidden.any { it.pkg == pkg && it.user == user }
    fun hiddenApp(key: AppKey) = key in hidden || resolve(key) in hidden
    return items.filterNot {
        when (it) {
            is AppItem -> hiddenApp(it.app)
            is ShortcutItem -> hiddenPackage(it.pkg, it.user)
            is LinkItem -> hiddenPackage(it.pkg, it.user)
            is ActionItem -> it.action.app?.let(::hiddenApp) == true
        }
    }
}

/** The app an item belongs to, for its notifications. */
internal fun packageOf(item: IconItem): PackageKey? = when (item) {
    is AppItem -> PackageKey(item.app.pkg, item.app.user)
    is ShortcutItem -> PackageKey(item.pkg, item.user)
    is LinkItem -> PackageKey(item.pkg, item.user)
    is ActionItem -> null
}

/** A folder's mark: each app counts once, however often it is in the folder. */
internal fun unreadTotal(items: List<IconItem>, counts: Map<PackageKey, Int>): Int =
    items.filterIsInstance<AppItem>().map { PackageKey(it.app.pkg, it.app.user) }.distinct().sumOf { counts[it] ?: 0 }

internal fun badgeText(count: Int): String = if (count > 99) "99+" else count.toString()

private fun channel(value: Int): Double = (value / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }

/** True when white reads better than Home's near-black on this colour. */
internal fun whiteReadsOn(argb: Int): Boolean {
    val light = 0.2126 * channel(argb shr 16 and 0xFF) + 0.7152 * channel(argb shr 8 and 0xFF) + 0.0722 * channel(argb and 0xFF)
    // The two contrasts are equal at this lightness.
    return light < 0.189
}

/** The chosen number of columns, or fewer when icons of this size would not fit. */
internal fun folderColumns(chosen: Int, width: Float, icon: Float): Int = min(chosen, (width / (icon + 8f)).toInt().coerceAtLeast(2))

/** How long a folder takes to open. [speed] is Home's own setting; 0 turns movement off. */
internal fun openMillis(effect: OpenEffect, speed: Float): Int = if (effect == OpenEffect.NONE) 0 else (260 * speed).roundToInt()

/** A place on screen, in pixels. */
internal data class Area(val left: Float, val top: Float, val width: Float, val height: Float) {
    val x get() = left + width / 2
    val y get() = top + height / 2
}

internal data class Frame(val scaleX: Float = 1f, val scaleY: Float = 1f, val x: Float = 0f, val y: Float = 0f, val alpha: Float = 1f)

/** The open folder [p] of the way in. [from] is the icon it grows out of, when that is known; [to] is the window. */
internal fun openFrame(effect: OpenEffect, p: Float, from: Area?, to: Area): Frame {
    // Exactly in place at the end, with none of the negative zeros that multiplying by nothing leaves.
    if (p >= 1f) return Frame()
    val rest = 1f - p
    return when (effect) {
        OpenEffect.NONE -> Frame()
        OpenEffect.FADE -> Frame(alpha = p)
        OpenEffect.RISE -> Frame(y = rest * to.height * 0.25f, alpha = p)
        OpenEffect.ZOOM -> {
            val alpha = (p * 2.5f).coerceAtMost(1f)
            if (from == null || to.width <= 0f || to.height <= 0f) {
                Frame(1f - rest * 0.15f, 1f - rest * 0.15f, alpha = alpha)
            } else {
                Frame(
                    scaleX = 1f - rest * (1f - from.width / to.width),
                    scaleY = 1f - rest * (1f - from.height / to.height),
                    x = (from.x - to.x) * rest,
                    y = (from.y - to.y) * rest,
                    alpha = alpha,
                )
            }
        }
    }
}

/**
 * The folder after its apps were ticked in the list of apps. Only apps that were [offered] can leave; shortcuts, hidden apps
 * and own names stay as they are. [before] and [ticked] are what was ticked when the list opened and when it closed.
 */
internal fun mergePicked(
    items: List<IconItem>,
    offered: Set<AppKey>,
    before: Set<AppKey>,
    ticked: Set<AppKey>,
    resolve: (AppKey) -> AppKey = { it },
): List<IconItem> {
    val kept = items.filterNot {
        it is AppItem && resolve(it.app).let { key -> key in offered && key in before && key !in ticked }
    }
    val present = kept.filterIsInstance<AppItem>().map { resolve(it.app) }.toSet()
    return kept + ticked.filter { it !in before && it !in present }.map { AppItem(app = it) }
}
