package com.enzonic.home.apps

import java.text.Normalizer

/** How well a name answers what someone typed. Shared by all apps and universal search. */
object Match {
    private val marks = Regex("\\p{M}+")
    private val gaps = Regex("[^\\p{L}\\p{N}]+")
    private val wordBreaks = Regex("[^\\p{L}\\p{N}]+|(?<=\\p{Ll})(?=\\p{Lu})")

    /** Letters that Unicode doesn't take apart into a plain one and a mark. */
    private val plain = mapOf('ø' to "o", 'ł' to "l", 'đ' to "d", 'æ' to "ae", 'œ' to "oe", 'ß' to "ss", 'ı' to "i")

    /** Lower case without accents, so "cafe" finds "Café". */
    fun fold(text: String): String {
        val low = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase()
        return if (low.none(plain::containsKey)) low else buildString { low.forEach { append(plain[it] ?: it) } }
    }

    /** Higher is better, 0 is no match: whole name, start, start of a word, initials, anywhere. */
    fun score(name: String, query: String): Int {
        val q = fold(query).trim()
        if (q.isEmpty()) return 0
        val n = fold(name)
        if (n == q) return 100
        if (n.startsWith(q)) return 90
        // Words also start at capitals inside a name: "tube" finds "YouTube".
        val words = name.split(wordBreaks).filter { it.isNotEmpty() }.map(::fold)
        if (words.any { it.startsWith(q) }) return 80
        // Initials work with those capitals and without: "ytm" and "ym" both find "YouTube Music".
        val spaced = n.split(gaps).filter { it.isNotEmpty() }
        if (q.length > 1 && listOf(words, spaced).any { set -> set.joinToString("") { it.take(1) }.startsWith(q) }) return 70
        val parts = q.split(' ').filter { it.isNotEmpty() }
        if (parts.size > 1 && parts.all { p -> words.any { it.startsWith(p) } }) return 60
        return if (q.length > 1 && q in n) 50 else 0
    }

    /** The better of [name] and [also], such as what an app was called before its owner renamed it. */
    fun score(name: String, also: String?, query: String): Int =
        if (also == null || also == name) score(name, query) else maxOf(score(name, query), score(also, query))

    /** [also] is a second name each item is found by. Ties still go by [name], which is what is shown. */
    fun <T> rank(items: List<T>, query: String, also: (T) -> String? = { null }, name: (T) -> String): List<T> = items
        .map { it to score(name(it), also(it), query) }.filter { it.second > 0 }
        .sortedWith(compareByDescending<Pair<T, Int>> { it.second }.thenBy { name(it.first).length })
        .map { it.first }
}
