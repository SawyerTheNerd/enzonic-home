package com.enzonic.home.feed

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.StringReader
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
data class NewsItem(val title: String, val link: String, val date: Long? = null, val source: String = "")

data class ParsedFeed(val title: String, val items: List<NewsItem>)

private const val ATOM = "http://www.w3.org/2005/Atom"
private const val DUBLIN_CORE = "http://purl.org/dc/elements/1.1/"

/**
 * Reads RSS 2.0 or Atom. Null when [xml] is neither. [parser] must have namespaces switched on.
 * The document type is cut out first, so a feed can't define entities of its own.
 */
fun parseFeed(xml: String, parser: XmlPullParser, base: String): ParsedFeed? = try {
    parser.setInput(StringReader(prepareXml(xml)))
    read(parser, base)
} catch (e: XmlPullParserException) {
    null
} catch (e: IOException) {
    null
} catch (e: RuntimeException) {
    null
}

private fun read(parser: XmlPullParser, base: String): ParsedFeed? {
    var event = parser.eventType
    while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) event = parser.next()
    if (event == XmlPullParser.END_DOCUMENT) return null
    val atom = parser.name == "feed" && parser.namespace == ATOM
    if (!atom && parser.name != "rss") return null

    var title = ""
    val items = mutableListOf<NewsItem>()
    // The feed's own title sits right under <feed>, or under <rss><channel>.
    val titleDepth = if (atom) 2 else 3
    try {
        while (true) {
            event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event != XmlPullParser.START_TAG) continue
            val own = if (atom) parser.namespace == ATOM else parser.namespace.isNullOrEmpty()
            when {
                own && parser.name == (if (atom) "entry" else "item") -> readItem(parser, atom, base)?.let(items::add)
                own && parser.name == "title" && parser.depth == titleDepth -> title = cleanText(readText(parser))
            }
        }
    } catch (e: XmlPullParserException) {
        // A feed that breaks off or goes wrong part way still gives what came before.
        if (items.isEmpty()) throw e
    } catch (e: IOException) {
        if (items.isEmpty()) throw e
    }
    return ParsedFeed(title, items.map { it.copy(source = title) })
}

private fun readItem(parser: XmlPullParser, atom: Boolean, base: String): NewsItem? {
    var title = ""
    var link: String? = null
    var guid: String? = null
    var published: Long? = null
    var updated: Long? = null
    while (true) {
        val event = parser.next()
        if (event == XmlPullParser.END_TAG || event == XmlPullParser.END_DOCUMENT) break
        if (event != XmlPullParser.START_TAG) continue
        val name = parser.name
        val namespace = parser.namespace.orEmpty()
        val own = if (atom) namespace == ATOM else namespace.isEmpty()
        val href = if (own && atom && name == "link" && parser.getAttributeValue(null, "rel").let { it == null || it == "alternate" }) {
            parser.getAttributeValue(null, "href")
        } else null
        val permalink = name == "guid" && parser.getAttributeValue(null, "isPermaLink") != "false"
        // Every child is read to its end, so the next END_TAG is the item's own.
        val text = readText(parser)
        when {
            namespace == DUBLIN_CORE && name == "date" -> published = published ?: parseFeedDate(text)
            !own -> Unit
            name == "title" -> title = cleanText(text)
            name == "link" -> link = link ?: (if (atom) href else text)
            permalink && text.trim().startsWith("http") -> guid = text
            name == "pubDate" || name == "published" -> published = parseFeedDate(text) ?: published
            name == "updated" -> updated = parseFeedDate(text)
        }
    }
    val address = (link?.takeIf { it.isNotBlank() } ?: guid)?.let { decodeEntities(it.trim()) } ?: return null
    val url = base.toHttpUrlOrNull()?.resolve(address) ?: address.toHttpUrlOrNull() ?: return null
    if (title.isEmpty()) return null
    return NewsItem(title, url.toString(), published ?: updated)
}

/** All the text inside the current element, however deeply it is nested. */
private fun readText(parser: XmlPullParser): String {
    val text = StringBuilder()
    var depth = 1
    while (depth > 0) {
        when (parser.next()) {
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
            XmlPullParser.TEXT -> text.append(parser.text)
            XmlPullParser.END_DOCUMENT -> break
        }
    }
    return text.toString()
}

private val entity = Regex("&(#[0-9]{1,7};|#[xX][0-9a-fA-F]{1,6};|[a-zA-Z][a-zA-Z0-9]{1,8};)?")
private val xmlEntities = mapOf("amp;" to "&", "lt;" to "<", "gt;" to ">", "quot;" to "\"", "apos;" to "'")
private val htmlEntities = mapOf(
    "nbsp" to '\u00a0', "rsquo" to '’', "lsquo" to '‘', "rdquo" to '”', "ldquo" to '“', "hellip" to '…',
    "mdash" to '—', "ndash" to '–', "copy" to '©', "reg" to '®', "trade" to '™', "euro" to '€', "pound" to '£',
    "eacute" to 'é', "egrave" to 'è', "agrave" to 'à', "aacute" to 'á', "iacute" to 'í', "oacute" to 'ó',
    "uacute" to 'ú', "auml" to 'ä', "ouml" to 'ö', "uuml" to 'ü', "szlig" to 'ß', "ccedil" to 'ç',
    "ntilde" to 'ñ', "middot" to '·', "bull" to '•', "deg" to '°', "times" to '×', "frac12" to '½',
    "laquo" to '«', "raquo" to '»', "shy" to '\u00ad',
).mapKeys { "${it.key};" }

/** Feeds often use HTML's entities and bare ampersands, which strict XML refuses. */
private fun prepareXml(xml: String): String = xml.removePrefix("\uFEFF").trimStart()
    .replace(Regex("<!DOCTYPE[^\\[>]*(\\[[\\s\\S]*?])?\\s*>"), "")
    .replace(entity) { match ->
        val name = match.groupValues[1]
        when {
            name.startsWith('#') || name in xmlEntities -> match.value
            else -> htmlEntities[name]?.toString() ?: "&amp;$name"
        }
    }

fun decodeEntities(text: String): String = text.replace(entity) { match ->
    val name = match.groupValues[1]
    if (name.startsWith('#')) {
        val digits = name.drop(1).dropLast(1)
        val code = if (digits.startsWith('x', ignoreCase = true)) digits.drop(1).toIntOrNull(16) else digits.toIntOrNull()
        if (code != null && code > 0 && Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
    } else {
        xmlEntities[name] ?: htmlEntities[name]?.toString() ?: match.value
    }
}

private val tag = Regex("</?[a-zA-Z!][^>]*>")
private val space = Regex("[\\s\\u00a0]+")

/** A headline as plain text on one line. */
fun cleanText(text: String): String = decodeEntities(text).replace(tag, "").replace("\u00ad", "").replace(space, " ").trim()

private val zoneNames = mapOf(
    "GMT" to "+0000", "UT" to "+0000", "UTC" to "+0000", "Z" to "+0000", "BST" to "+0100", "CET" to "+0100",
    "CEST" to "+0200", "EST" to "-0500", "EDT" to "-0400", "CST" to "-0600", "CDT" to "-0500",
    "MST" to "-0700", "MDT" to "-0600", "PST" to "-0800", "PDT" to "-0700",
)
private val mailDate = DateTimeFormatter.ofPattern("d MMM yyyy H:mm[:ss] xx", Locale.US)

/** The date formats feeds use. Null when it can't be read, never a guess. */
fun parseFeedDate(text: String): Long? {
    val t = text.trim()
    if (t.isEmpty()) return null
    fun attempt(read: () -> Instant) = runCatching { read().toEpochMilli() }.getOrNull()
    attempt { OffsetDateTime.parse(t).toInstant() }?.let { return it }
    // RSS dates, with the weekday dropped because feeds often get it wrong.
    var mail = t.substringAfter(',').trim().replace(space, " ")
    val zone = mail.substringAfterLast(' ')
    mail = mail.substringBeforeLast(' ') + " " + (zoneNames[zone.uppercase()] ?: zone.replace(":", ""))
    attempt { OffsetDateTime.parse(mail, mailDate).toInstant() }?.let { return it }
    return attempt { LocalDateTime.parse(t).toInstant(ZoneOffset.UTC) }
        ?: attempt { LocalDate.parse(t).atStartOfDay().toInstant(ZoneOffset.UTC) }
}

const val MAX_NEWS = 60

/** Whether a source is due again: half an hour after it was asked, a minute after it couldn't be reached. */
fun newsDue(checkedAt: Long, offline: Boolean, now: Long): Boolean =
    now - checkedAt !in 0 until (if (offline) 60_000L else 30 * 60_000L)

/** All sources together, newest first, without repeats. Items without a date go last. */
fun mergeNews(lists: List<List<NewsItem>>): List<NewsItem> = lists.flatten()
    .sortedByDescending { it.date ?: Long.MIN_VALUE }
    .distinctBy { it.link }
    .distinctBy { it.title.lowercase() }
    .take(MAX_NEWS)
