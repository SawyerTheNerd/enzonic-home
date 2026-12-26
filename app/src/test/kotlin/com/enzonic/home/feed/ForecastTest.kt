package com.enzonic.home.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ForecastTest {
    private val auckland = ZoneId.of("Pacific/Auckland")

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    private val json = """
        {"type":"Feature","properties":{"meta":{},"timeseries":[
        {"time":"2026-03-01T10:00:00Z","data":{"instant":{"details":{"air_temperature":14.0}},
          "next_1_hours":{"summary":{"symbol_code":"clearsky_night"}},"next_6_hours":{"summary":{"symbol_code":"cloudy"}}}},
        {"time":"2026-03-01T11:00:00Z","data":{"instant":{"details":{"air_temperature":13.0}}}},
        {"time":"2026-03-01T20:00:00Z","data":{"instant":{"details":{"air_temperature":16.5}},
          "next_6_hours":{"summary":{"symbol_code":"rain"}}}},
        {"time":"2026-03-02T02:00:00Z","data":{"instant":{"details":{"air_temperature":22.0}},
          "next_12_hours":{"summary":{"symbol_code":"fair_day"}}}},
        {"time":"2026-03-02T03:00:00Z","data":{"instant":{"details":{}}}}
        ]}}
    """

    @Test
    fun readsPointsAndSkipsThoseWithoutATemperature() {
        val points = parseForecast(json)
        assertEquals(4, points.size)
        assertEquals("clearsky_night", points[0].symbol)
        assertEquals(null, points[1].symbol)
        assertEquals("fair_day", points[3].symbol)
    }

    @Test
    fun anythingElseIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { parseForecast("""{"error":"no"}""") }
        assertThrows(IllegalArgumentException::class.java) { parseForecast("<html>") }
    }

    @Test
    fun groupsByTheDateWhereThePhoneIs() {
        // 10:00Z and 11:00Z are 23:00 and 00:00 in Auckland.
        val days = dailyWeather(parseForecast(json), auckland)
        assertEquals(listOf(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2)), days.map { it.date })
        assertEquals(14.0, days[0].high, 0.0)
        assertEquals(22.0, days[1].high, 0.0)
        assertEquals(13.0, days[1].low, 0.0)
        // 20:00Z is 09:00 local, so its six hours describe the middle of the day.
        assertEquals("rain", days[1].symbol)
    }

    @Test
    fun todaysEarlierPointsSurviveARefresh() {
        val zone = ZoneId.of("UTC")
        val old = listOf(
            WeatherPoint(at("2026-02-28T23:00:00Z"), 1.0),
            WeatherPoint(at("2026-03-01T06:00:00Z"), 2.0),
            WeatherPoint(at("2026-03-01T12:00:00Z"), 9.0),
        )
        val fresh = listOf(WeatherPoint(at("2026-03-01T12:00:00Z"), 8.0))
        val merged = keepEarlierToday(old, fresh, zone, at("2026-03-01T12:30:00Z"))
        assertEquals(listOf(2.0, 8.0), merged.map { it.temp })
    }

    @Test
    fun nowIsTheLatestPointThatHasStarted() {
        val points = listOf(WeatherPoint(1000, 1.0), WeatherPoint(2000, 2.0), WeatherPoint(3000, 3.0))
        assertEquals(2.0, currentPoint(points, 2500)!!.temp, 0.0)
        assertEquals(1.0, currentPoint(points, 0)!!.temp, 0.0)
        assertEquals(listOf(3.0), upcomingPoints(points, 2500, 5).map { it.temp })
    }

    @Test
    fun mapsSymbolCodes() {
        assertEquals(Sky.CLEAR, skyOf("clearsky_day"))
        assertEquals(Sky.CLEAR_NIGHT, skyOf("fair_night"))
        assertEquals(Sky.CLOUD, skyOf("partlycloudy_polartwilight"))
        assertEquals(Sky.STORM, skyOf("heavysnowshowersandthunder_day"))
        assertEquals(Sky.SLEET, skyOf("lightsleet"))
        assertEquals(Sky.SNOW, skyOf("snowshowers_night"))
        assertEquals(Sky.RAIN, skyOf("heavyrain"))
        assertEquals(Sky.FOG, skyOf("fog"))
        assertEquals(Sky.CLOUD, skyOf(null))
    }

    @Test
    fun describesSymbolCodes() {
        assertEquals("Clear", describeSymbol("clearsky_day"))
        assertEquals("Partly cloudy", describeSymbol("partlycloudy_night"))
        assertEquals("Light rain showers and thunder", describeSymbol("lightrainshowersandthunder_day"))
        assertEquals("Light sleet showers and thunder", describeSymbol("lightssleetshowersandthunder_day"))
        assertEquals("Light snow", describeSymbol("lightsnow"))
        assertEquals("Light sleet showers", describeSymbol("lightsleetshowers_day"))
        assertEquals("Light snow showers and thunder", describeSymbol("lightssnowshowersandthunder_day"))
        assertEquals("Heavy snow", describeSymbol("heavysnow"))
        assertEquals("Mixed weather", describeSymbol("somethingnew"))
    }

    @Test
    fun roundsCoordinatesAndWritesThemWithDots() {
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.GERMANY)
        try {
            assertEquals(
                "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=59.91&lon=-10.75",
                forecastUrl(59.913868, -10.752245),
            )
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test
    fun honoursExpiresAndBacksOff() {
        assertEquals(10_000_000L, expiresAt(10_000_000L, 1_000))
        assertEquals(61_000L, expiresAt(500L, 1_000))
        assertEquals(1_800_000L, expiresAt(null, 0))
        assertEquals(300_000L, backoffMillis(1, null))
        assertEquals(1_200_000L, backoffMillis(3, null))
        assertEquals(21_600_000L, backoffMillis(40, null))
        assertEquals(7_200_000L, backoffMillis(1, 7200))
    }

    @Test
    fun convertsUnits() {
        assertEquals("21°", degrees(20.6, false))
        assertEquals("32°", degrees(0.0, true))
        assertEquals(true, usesFahrenheit("us"))
        assertEquals(false, usesFahrenheit("GB"))
    }
}
