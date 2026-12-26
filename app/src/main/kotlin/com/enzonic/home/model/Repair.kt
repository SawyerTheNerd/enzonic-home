package com.enzonic.home.model

/**
 * Gives every repeated page or item id a new one; the first keeps it. A saved layout with repeats would stop Home at
 * every start. The same instance when nothing repeats.
 */
fun Layout.withoutRepeatedIds(): Layout {
    val pageIds = pages.map { it.id }
    val itemIds = allItems().map { it.id }.toList()
    if (pageIds.size == pageIds.toSet().size && itemIds.size == itemIds.toSet().size) return this
    val pagesSeen = HashSet<String>()
    val itemsSeen = HashSet<String>()
    // A widget id is freed with its item, so two items must not share one.
    val widgetsSeen = HashSet<Int>()

    fun claim(id: String, seen: MutableSet<String>): String = if (seen.add(id)) id else newId().also { seen.add(it) }

    fun repair(item: Item): Item = when (item) {
        is AppItem -> item.copy(id = claim(item.id, itemsSeen))
        is ShortcutItem -> item.copy(id = claim(item.id, itemsSeen))
        is ActionItem -> item.copy(id = claim(item.id, itemsSeen))
        is LinkItem -> item.copy(id = claim(item.id, itemsSeen))
        is PanelItem -> item.copy(id = claim(item.id, itemsSeen))
        is WidgetItem -> item.copy(id = claim(item.id, itemsSeen), widgetId = item.widgetId?.takeIf { widgetsSeen.add(it) })
        is FolderItem -> item.copy(
            id = claim(item.id, itemsSeen),
            items = item.items.map { repair(it) as IconItem },
            wide = item.wide.map { repair(it) as WideItem },
        )
        is StackItem -> item.copy(id = claim(item.id, itemsSeen), items = item.items.map { repair(it) as WideItem })
    }

    return copy(
        pages = pages.map { page ->
            page.copy(id = claim(page.id, pagesSeen), items = page.items.map { it.copy(item = repair(it.item)) })
        },
        dock = dock.map { repair(it) },
        dockWidget = dockWidget?.let { repair(it) },
    )
}
