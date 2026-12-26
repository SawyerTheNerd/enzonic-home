package com.enzonic.home.feed

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One moment of a MET Norway forecast. Temperatures are in Celsius. */
@Serializable
data class WeatherPoint(
    val time: Long,
    val temp: Double,
    val next1: String? = null,
    val next6: String? = null,
    val next12: String? = null,
) {
    /** The weather at this moment. Far ahead MET only gives longer periods. */
    val symbol: String? get() = next1 ?: next6 ?: next12
}

data class DayWeather(val date: LocalDate, val high: Double, val low: Double, val symbol: String?)

/** Reads a locationforecast "compact" answer. Throws [IllegalArgumentException] when it is something else. */
fun parseForecast(json: String): List<WeatherPoint> {
    fun JsonElement?.at(name: String) = (this as? JsonObject)?.get(name)
    val series = Json.parseToJsonElement(json).jsonObject.at("properties").at("timeseries")
    requireNotNull(series) { "No forecast in the answer" }
    return series.jsonArray.mapNotNull { entry ->
        val data = entry.at("data")
        val time = runCatching { Instant.parse(entry.at("time")!!.jsonPrimitive.content).toEpochMilli() }.getOrNull()
        val temp = data.at("instant").at("details").at("air_temperature")?.jsonPrimitive?.doubleOrNull
        fun symbol(period: String) = data.at(period).at("summary").at("symbol_code")?.jsonPrimitive?.content
        if (time == null || temp == null) null
        else WeatherPoint(time, temp, symbol("next_1_hours"), symbol("next_6_hours"), symbol("next_12_hours"))
    }.sortedBy { it.time }
}

private fun dateOf(time: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

/** A new forecast starts at the present, so today's earlier points are kept for today's high and low. */
fun keepEarlierToday(old: List<WeatherPoint>, fresh: List<WeatherPoint>, zone: ZoneId, now: Long): List<WeatherPoint> {
    val start = fresh.firstOrNull()?.time ?: return old
    val today = dateOf(now, zone)
    return old.filter { it.time < start && dateOf(it.time, zone) == today } + fresh
}

/** One entry per local date. The symbol is the one for the middle of that day. */
fun dailyWeather(points: List<WeatherPoint>, zone: ZoneId): List<DayWeather> =
    points.groupBy { dateOf(it.time, zone) }.toSortedMap().map { (date, day) ->
        val noon = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        // A six hour summary taken at noon would describe the afternoon, so centre it on 09:00 to 15:00.
        val morning = noon - 3 * HOUR
        val symbol = day.filter { it.next6 != null }.minByOrNull { abs(it.time - morning) }
            ?.takeIf { abs(it.time - morning) <= 4 * HOUR }?.next6
            ?: day.filter { it.symbol != null }.minByOrNull { abs(it.time - noon) }?.symbol
        DayWeather(date, day.maxOf { it.temp }, day.minOf { it.temp }, symbol)
    }

/** The latest point that has started, or the first one when all are still ahead. Null when the forecast has run out. */
fun currentPoint(points: List<WeatherPoint>, now: Long): WeatherPoint? {
    // Far ahead the points are six hours apart, so the last one stands for that long.
    if (points.isEmpty() || now - points.last().time > 6 * HOUR) return null
    return points.lastOrNull { it.time <= now } ?: points.first()
}

fun upcomingPoints(points: List<WeatherPoint>, now: Long, count: Int): List<WeatherPoint> = points.filter { it.time > now }.take(count)

private const val HOUR = 3_600_000L

/** The picture a symbol code stands for. */
enum class Sky { CLEAR, CLEAR_NIGHT, CLOUD, FOG, RAIN, SLEET, SNOW, STORM }

fun skyOf(symbol: String?): Sky {
    val code = symbol.orEmpty()
    val base = code.substringBefore('_')
    return when {
        "thunder" in base -> Sky.STORM
        "sleet" in base -> Sky.SLEET
        "snow" in base -> Sky.SNOW
        "rain" in base -> Sky.RAIN
        "fog" in base -> Sky.FOG
        base == "clearsky" || base == "fair" -> if (code.endsWith("_night")) Sky.CLEAR_NIGHT else Sky.CLEAR
        else -> Sky.CLOUD
    }
}

/** "lightrainshowersandthunder_day" becomes "Light rain showers and thunder". */
fun describeSymbol(symbol: String?): String {
    var rest = symbol?.substringBefore('_') ?: return "No description"
    when (rest) {
        "clearsky" -> return "Clear"
        "fair" -> return "Mostly clear"
        "partlycloudy" -> return "Partly cloudy"
        "cloudy" -> return "Cloudy"
        "fog" -> return "Fog"
    }
    val thunder = rest.endsWith("andthunder")
    rest = rest.removeSuffix("andthunder")
    val showers = rest.endsWith("showers")
    rest = rest.removeSuffix("showers")
    val strength = listOf("light", "heavy").firstOrNull(rest::startsWith)
    rest = rest.removePrefix(strength.orEmpty())
    // MET spells two of its codes "lightssleet" and "lightssnow".
    if (rest == "ssleet" || rest == "ssnow") rest = rest.drop(1)
    if (rest !in setOf("rain", "sleet", "snow")) return "Mixed weather"
    val words = listOfNotNull(strength, rest, "showers".takeIf { showers }, "and thunder".takeIf { thunder })
    return words.joinToString(" ").replaceFirstChar { it.uppercase() }
}

fun degrees(celsius: Double, fahrenheit: Boolean): String = "${(if (fahrenheit) celsius * 9 / 5 + 32 else celsius).roundToInt()}°"

/** Regions that read temperatures in Fahrenheit. */
fun usesFahrenheit(country: String): Boolean = country.uppercase() in setOf("US", "BS", "BZ", "KY", "PW", "FM", "MH", "LR", "PR", "GU", "VI")

/** Two decimals is about a kilometre: enough for a forecast, too coarse to say which house. */
fun roundCoordinate(value: Double): Double = Math.round(value * 100) / 100.0

fun forecastUrl(lat: Double, lon: Double): String = String.format(
    Locale.US,
    "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.2f&lon=%.2f",
    roundCoordinate(lat),
    roundCoordinate(lon),
)

/** When MET's answer may be asked for again. Without an Expires header, half an hour. */
fun expiresAt(header: Long?, now: Long): Long = header?.coerceIn(now + 60_000, now + 24 * HOUR) ?: (now + HOUR / 2)

/** Whether a wait that ends at [until] still holds. One more than a day away means the phone's clock was set back. */
fun stillWaiting(until: Long, now: Long): Boolean = until - now in 1..24 * HOUR

/** The wait after a refusal or server error: 5 minutes, doubling up to 6 hours, never less than the server asks. */
fun backoffMillis(failures: Int, retryAfterSeconds: Long?): Long {
    val own = (5 * 60_000L shl (failures - 1).coerceIn(0, 10)).coerceAtMost(6 * HOUR)
    return maxOf(own, (retryAfterSeconds ?: 0).coerceIn(0L, 24 * 3600L) * 1000)
}
