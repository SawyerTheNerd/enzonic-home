package com.enzonic.home.feed

import kotlinx.serialization.Serializable

/** The cards of the daily feed, in the order they come until the user changes it. */
@Serializable
enum class FeedCard(val title: String) {
    WEATHER("Weather"),
    AGENDA("Agenda"),
    TASKS("Tasks"),
    NOTES("Notes"),
    MEDIA("Now playing"),
    SCREEN_TIME("Screen time"),
    NEWS("News"),
}

/** [lat] and [lon] are rounded to two decimals before they are ever stored or sent. */
@Serializable
data class Place(val name: String, val lat: Double, val lon: Double)

@Serializable
data class NewsSource(val url: String, val title: String)

/** What the user chose. [fahrenheit] is null while the phone's region decides. */
@Serializable
data class FeedConfig(
    val order: List<FeedCard> = FeedCard.entries,
    val off: List<FeedCard> = emptyList(),
    val place: Place? = null,
    val fahrenheit: Boolean? = null,
    val hiddenCalendars: List<Long> = emptyList(),
    val sources: List<NewsSource> = emptyList(),
) {
    /** Every card once, so a card added by an update shows up at the end. */
    fun cards(): List<FeedCard> = (order + FeedCard.entries).distinct()

    fun shownCards(): List<FeedCard> = cards().filterNot { it in off }

    /** [card] moved [by] places, staying inside the list. */
    fun move(card: FeedCard, by: Int): FeedConfig {
        val list = cards().toMutableList()
        val from = list.indexOf(card)
        list.add((from + by).coerceIn(0, list.lastIndex), list.removeAt(from))
        return copy(order = list)
    }
}
