package com.enzonic.home.search

import com.enzonic.home.apps.Match
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

private const val LONGEST_SUGGESTED = 100
private const val SUGGESTION_LIMIT = 4

/** This many digits reads like a phone, card or account number, whatever stands around them. */
private const val PRIVATE_DIGITS = 6
private val sumLike = Regex("""(?:sqrt|[\d\s.,+\-*/x×÷−^%()=√])+""", RegexOption.IGNORE_CASE)

/**
 * Whether [text] may leave the phone to ask for suggestions. When in doubt it stays:
 * sums and conversions (finished or not), numbers, web and mail addresses and pasted blocks are not sent.
 */
fun maySuggest(text: String): Boolean {
    val t = text.trim()
    return t.length in 2..LONGEST_SUGGESTED &&
        t.any { it.isLetter() } &&
        '@' !in t && "://" !in t && '\n' !in t &&
        t.count { it.isDigit() } < PRIVATE_DIGITS &&
        !sumLike.matches(t) && !t.startsWith("sqrt", ignoreCase = true) &&
        Calculator.answer(t) == null && !Units.looksLikeOne(t) && Web.address(t) == null
}

/** Reads the common answer `["typed", ["first", "second"]]`. Anything else gives nothing. */
fun parseSuggestions(json: String, typed: String, limit: Int = SUGGESTION_LIMIT): List<String> {
    val list = runCatching { (Json.parseToJsonElement(json) as? JsonArray)?.getOrNull(1) as? JsonArray }.getOrNull()
    return list.orEmpty()
        .mapNotNull { entry -> (entry as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim() }
        .filter { it.isNotEmpty() && it.length <= LONGEST_SUGGESTED && !it.equals(typed.trim(), ignoreCase = true) }
        .distinct()
        .take(limit)
}

private val weatherWords = listOf("weather", "forecast", "temperature")

/** Whether what is typed asks about the weather, alone or for the [place] the forecast is for. */
fun asksForWeather(query: String, place: String?): Boolean {
    val words = Match.fold(query).split(' ').filter { it.isNotEmpty() }
    val first = words.firstOrNull() ?: return false
    if (first.length < 4 || weatherWords.none { it.startsWith(first) }) return false
    val rest = words.drop(1).filterNot { it == "in" }
    if (rest.isEmpty()) return true
    return place != null && Match.fold(place).startsWith(rest.joinToString(" "))
}
