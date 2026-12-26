package com.enzonic.home.search

import kotlinx.serialization.Serializable
import java.net.URLEncoder

/** Where "Search the web" goes, and the engine's public address for suggestions, which needs no account or key. */
@Serializable
enum class Engine(val title: String, private val prefix: String, private val suggestPrefix: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=", "https://duckduckgo.com/ac/?type=list&q="),
    GOOGLE("Google", "https://www.google.com/search?q=", "https://suggestqueries.google.com/complete/search?client=firefox&oe=utf-8&q="),
    BING("Bing", "https://www.bing.com/search?q=", "https://api.bing.com/osjson.aspx?query="),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search?query=", "https://www.startpage.com/osuggestions?q="),
    ECOSIA("Ecosia", "https://www.ecosia.org/search?q=", "https://ac.ecosia.org/autocomplete?type=list&q="),
    ;

    fun url(query: String) = prefix + URLEncoder.encode(query, "UTF-8")

    fun suggestUrl(query: String) = suggestPrefix + URLEncoder.encode(query, "UTF-8")
}

object Web {
    private const val NAME = """(?:[\p{L}\p{N}](?:[\p{L}\p{N}-]*[\p{L}\p{N}])?\.)+\p{L}{2,}"""
    private const val NUMBERS = """(?:\d{1,3}\.){3}\d{1,3}"""
    private val bare = Regex("""(?:$NAME|$NUMBERS)(?::\d{1,5})?(?:[/?#]\S*)?""")
    private val full = Regex("""(?i)https?://[^\s/?#]+\S*""")

    /** The page to open when [text] looks like a web address, else null. */
    fun address(text: String): String? {
        val t = text.trim()
        return when {
            // Android matches the scheme of an intent exactly, so it has to be lower case.
            full.matches(t) -> t.substringBefore(':').lowercase() + t.substring(t.indexOf(':'))
            bare.matches(t) -> "https://$t"
            else -> null
        }
    }
}
