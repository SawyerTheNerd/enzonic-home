package com.enzonic.home.search

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs

/** Conversions typed into search, such as "5 km in miles". Worked out on the phone. */
object Units {
    private const val LONGEST = 80

    /** Digits in an answer. More than a measurement is worth, fewer than would show binary leftovers. */
    private const val DIGITS = 6

    private enum class Kind { LENGTH, MASS, TEMPERATURE, VOLUME, SPEED, AREA, DATA, TIME }

    /** [size] is how many of the kind's base unit one of these is, counted from [zero]. */
    private class Measure(val symbol: String, val kind: Kind, val size: Double, val zero: Double)

    /** A name can mean more than one unit: "oz" is a weight, or a fluid ounce beside another volume. */
    private val names = HashMap<String, MutableList<Measure>>()

    private fun unit(kind: Kind, symbol: String, size: Double, called: String, zero: Double = 0.0) {
        val measure = Measure(symbol, kind, size, zero)
        called.split(',').forEach { names.getOrPut(it) { mutableListOf() }.add(measure) }
    }

    init {
        // Metres.
        unit(Kind.LENGTH, "mm", 0.001, "mm,millimetre,millimetres,millimeter,millimeters")
        unit(Kind.LENGTH, "cm", 0.01, "cm,centimetre,centimetres,centimeter,centimeters")
        unit(Kind.LENGTH, "m", 1.0, "m,metre,metres,meter,meters")
        unit(Kind.LENGTH, "km", 1000.0, "km,kms,kilometre,kilometres,kilometer,kilometers")
        unit(Kind.LENGTH, "in", 0.0254, "in,inch,inches")
        unit(Kind.LENGTH, "ft", 0.3048, "ft,foot,feet")
        unit(Kind.LENGTH, "yd", 0.9144, "yd,yds,yard,yards")
        unit(Kind.LENGTH, "mi", 1609.344, "mi,mile,miles")
        unit(Kind.LENGTH, "nmi", 1852.0, "nmi,nautical mile,nautical miles")
        // Grams.
        unit(Kind.MASS, "mg", 0.001, "mg,milligram,milligrams")
        unit(Kind.MASS, "g", 1.0, "g,gram,grams,gramme,grammes")
        unit(Kind.MASS, "kg", 1000.0, "kg,kgs,kilo,kilos,kilogram,kilograms")
        unit(Kind.MASS, "t", 1_000_000.0, "t,tonne,tonnes")
        unit(Kind.MASS, "oz", 28.349523125, "oz,ounce,ounces")
        unit(Kind.MASS, "lb", 453.59237, "lb,lbs,pound,pounds")
        unit(Kind.MASS, "st", 6350.29318, "st,stone,stones")
        // Kelvin.
        unit(Kind.TEMPERATURE, "°C", 1.0, "c,celsius,centigrade", zero = 273.15)
        unit(Kind.TEMPERATURE, "°F", 5.0 / 9, "f,fahrenheit", zero = 273.15 - 32 * 5.0 / 9)
        unit(Kind.TEMPERATURE, "K", 1.0, "k,kelvin")
        // Litres. Spoons, cups, pints and gallons are the US ones.
        unit(Kind.VOLUME, "ml", 0.001, "ml,millilitre,millilitres,milliliter,milliliters")
        unit(Kind.VOLUME, "cl", 0.01, "cl,centilitre,centilitres,centiliter,centiliters")
        unit(Kind.VOLUME, "dl", 0.1, "dl,decilitre,decilitres,deciliter,deciliters")
        unit(Kind.VOLUME, "l", 1.0, "l,litre,litres,liter,liters")
        unit(Kind.VOLUME, "m³", 1000.0, "m3,m³,cubic metre,cubic metres,cubic meter,cubic meters")
        unit(Kind.VOLUME, "tsp", 0.00492892159375, "tsp,teaspoon,teaspoons")
        unit(Kind.VOLUME, "tbsp", 0.01478676478125, "tbsp,tablespoon,tablespoons")
        unit(Kind.VOLUME, "fl oz", 0.0295735295625, "fl oz,floz,oz,fluid ounce,fluid ounces")
        unit(Kind.VOLUME, "cups", 0.2365882365, "cup,cups")
        unit(Kind.VOLUME, "pt", 0.473176473, "pt,pint,pints")
        unit(Kind.VOLUME, "qt", 0.946352946, "qt,quart,quarts")
        unit(Kind.VOLUME, "gal", 3.785411784, "gal,gallon,gallons")
        // Metres a second.
        unit(Kind.SPEED, "m/s", 1.0, "m/s,metres per second,meters per second")
        unit(Kind.SPEED, "km/h", 1 / 3.6, "km/h,kmh,kph,kilometres per hour,kilometers per hour")
        unit(Kind.SPEED, "mph", 0.44704, "mph,mi/h,miles per hour")
        unit(Kind.SPEED, "ft/s", 0.3048, "ft/s,feet per second")
        unit(Kind.SPEED, "knots", 1852.0 / 3600, "kn,kt,knot,knots")
        // Square metres.
        unit(Kind.AREA, "cm²", 0.0001, "cm2,cm²,sq cm,square centimetres,square centimeters")
        unit(Kind.AREA, "m²", 1.0, "m2,m²,sq m,sqm,square metre,square metres,square meter,square meters")
        unit(Kind.AREA, "km²", 1_000_000.0, "km2,km²,sq km,square kilometres,square kilometers")
        unit(Kind.AREA, "in²", 0.00064516, "in2,in²,sq in,square inch,square inches")
        unit(Kind.AREA, "ft²", 0.09290304, "ft2,ft²,sq ft,sqft,square foot,square feet")
        unit(Kind.AREA, "yd²", 0.83612736, "yd2,yd²,sq yd,square yard,square yards")
        unit(Kind.AREA, "mi²", 2_589_988.110336, "mi2,mi²,sq mi,square mile,square miles")
        unit(Kind.AREA, "acres", 4046.8564224, "acre,acres")
        unit(Kind.AREA, "ha", 10_000.0, "ha,hectare,hectares")
        // Bytes. KB is a thousand and KiB is 1024.
        unit(Kind.DATA, "bits", 0.125, "bit,bits")
        unit(Kind.DATA, "kbit", 125.0, "kbit,kilobit,kilobits")
        unit(Kind.DATA, "Mbit", 125e3, "mbit,megabit,megabits")
        unit(Kind.DATA, "Gbit", 125e6, "gbit,gigabit,gigabits")
        unit(Kind.DATA, "B", 1.0, "b,byte,bytes")
        unit(Kind.DATA, "KB", 1e3, "kb,kilobyte,kilobytes")
        unit(Kind.DATA, "MB", 1e6, "mb,megabyte,megabytes")
        unit(Kind.DATA, "GB", 1e9, "gb,gigabyte,gigabytes")
        unit(Kind.DATA, "TB", 1e12, "tb,terabyte,terabytes")
        unit(Kind.DATA, "KiB", 1024.0, "kib,kibibyte,kibibytes")
        unit(Kind.DATA, "MiB", 1048576.0, "mib,mebibyte,mebibytes")
        unit(Kind.DATA, "GiB", 1073741824.0, "gib,gibibyte,gibibytes")
        unit(Kind.DATA, "TiB", 1099511627776.0, "tib,tebibyte,tebibytes")
        // Seconds. A year is 365.25 days.
        unit(Kind.TIME, "ms", 0.001, "ms,millisecond,milliseconds")
        unit(Kind.TIME, "s", 1.0, "s,sec,secs,second,seconds")
        unit(Kind.TIME, "min", 60.0, "min,mins,minute,minutes")
        unit(Kind.TIME, "h", 3600.0, "h,hr,hrs,hour,hours")
        unit(Kind.TIME, "days", 86400.0, "d,day,days")
        unit(Kind.TIME, "weeks", 604800.0, "wk,week,weeks")
        unit(Kind.TIME, "years", 31557600.0, "yr,yrs,year,years")
    }

    private val shape = Regex("""([-−]?)\s*(\d[\d.,]*|[.,]\d+)\s*(\D.*)""")
    private val degrees = Regex("""°|\bdeg(rees?)?\b""")
    private val spaces = Regex("""\s+""")

    /** Written this way the b is a bit. All in small letters, "mb" and "gb" are taken as bytes. */
    private val bits = Regex("""(?<!\p{L})[KMG]b(?!\p{L})""")
    private val joins = setOf("in", "to", "as", "into", "=")

    /**
     * The converted amount with its unit, or null unless the whole text is a number, a unit and another unit of
     * the same kind. Anything looser would take over searches for apps.
     * [decimal] and [grouping] are the phone's separators.
     */
    fun answer(input: String, decimal: Char = '.', grouping: Char = if (decimal == ',') '.' else ','): String? {
        if (input.length > LONGEST) return null
        val spelled = input.trim().replace(bits) { "${it.value}it" }
        val text = spelled.lowercase().removeSuffix("=").replace("=", " = ").trim()
        val (minus, digits, rest) = shape.matchEntire(text)?.destructured ?: return null
        val typed = Calculator.number(digits, decimal, grouping) ?: return null
        val words = rest.replace(degrees, " ").trim().split(spaces)
        val (from, to) = pair(words) ?: return null
        // Only a temperature can be less than nothing.
        if (minus.isNotEmpty() && from.kind != Kind.TEMPERATURE) return null
        val value = if (minus.isEmpty()) typed else -typed
        var result = (value * from.size + from.zero - to.zero) / to.size
        if (!result.isFinite()) return null
        if (from.kind == Kind.TEMPERATURE && abs(result) < 1e-9) result = 0.0
        val written = format(result)
        return "${if (decimal == ',') written.replace('.', ',') else written} ${to.symbol}"
    }

    /**
     * A conversion, finished or still being typed: a number and a unit, alone or followed by a joining word and the
     * start of another unit. "7 days to die" is not one.
     */
    fun looksLikeOne(input: String): Boolean {
        if (input.length > LONGEST) return false
        val text = input.trim().lowercase().replace("=", " = ").trim()
        val rest = shape.matchEntire(text)?.groupValues?.get(3) ?: return false
        val words = rest.replace(degrees, " ").trim().split(spaces)
        return answer(input) != null || (1..words.size).any { cut ->
            words.subList(0, cut).joinToString(" ") in names &&
                (cut == words.size || words[cut] in joins && startsAUnit(words.drop(cut + 1).joinToString(" ")))
        }
    }

    /** True for nothing typed yet, too. */
    private fun startsAUnit(text: String): Boolean = text.isEmpty() || names.keys.any { it.startsWith(text) }

    /** Where the first unit ends and the second starts. A joining word between them is optional. */
    private fun pair(words: List<String>): Pair<Measure, Measure>? {
        for (cut in 1 until words.size) {
            val from = names[words.subList(0, cut).joinToString(" ")] ?: continue
            val tail = words.subList(cut, words.size)
            // A trailing "in" is a question not finished yet, not inches.
            if (tail.size == 1 && tail[0] == "in") continue
            val to = tail.takeIf { it.size > 1 && it.first() in joins }?.let { names[it.drop(1).joinToString(" ")] }
                ?: names[tail.joinToString(" ")]
                ?: continue
            for (a in from) for (b in to) if (a.kind == b.kind && a !== b) return a to b
        }
        return null
    }

    private fun format(value: Double): String {
        if (value == 0.0) return "0"
        val exact = BigDecimal.valueOf(value)
        // Never rounds away whole digits.
        val whole = exact.precision() - exact.scale()
        val rounded = exact.round(MathContext(maxOf(DIGITS, minOf(whole, 15)))).stripTrailingZeros()
        return if (abs(value) >= 1e15 || abs(value) < 1e-9) rounded.toString() else rounded.toPlainString()
    }
}
