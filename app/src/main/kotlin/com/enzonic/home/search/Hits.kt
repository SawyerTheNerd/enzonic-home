package com.enzonic.home.search

import com.enzonic.home.apps.Match

/** The kinds of result, best first. The best one found sits right above the field and is what the keyboard's Go opens. */
enum class Hit { SUM, APP, WEATHER, SHORTCUT, CONTACT, EVENT, NOTE, TASK, SETTING, ADDRESS, WEB }

/** The kinds that have something to show, best first. The web kinds need web search to be on. */
fun hitsFound(present: Set<Hit>, web: Boolean): List<Hit> =
    Hit.entries.filter { it in present && (web || (it != Hit.ADDRESS && it != Hit.WEB)) }

/**
 * Whether Go has to wait for contacts that are still being looked up. A name typed fast must not go to the web,
 * or to an earlier name's contact, but sums, apps, the weather and shortcuts come first whatever turns up.
 */
fun waitsForContacts(hits: List<Hit>, contactsPending: Boolean): Boolean =
    contactsPending && (hits.firstOrNull()?.let { it >= Hit.CONTACT } ?: true)

/**
 * What may stay up of the results [found] for [askedFor] while [query] is being looked up: only those whose name
 * still answers it. Results for [query] itself are all kept, since a number or a nickname may have matched.
 */
fun <T> stillMatching(found: List<T>, askedFor: String, query: String, name: (T) -> String): List<T> =
    if (askedFor == query) found else found.filter { Match.score(name(it), query) > 0 }
