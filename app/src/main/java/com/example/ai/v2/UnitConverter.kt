package com.example.ai.v2

import java.util.Locale

/** Everyday unit conversion for the `convert_units` tool. Pure Kotlin, unit-tested. */
object UnitConverter {

    private enum class Kind { LENGTH, MASS, VOLUME, SPEED, DATA, TIME, TEMPERATURE }

    private data class Measure(val kind: Kind, val perBase: Double)

    private val units: Map<String, Measure> = buildMap<String, Measure> {
        fun add(kind: Kind, perBase: Double, vararg names: String) = names.forEach { put(it, Measure(kind, perBase)) }
        // length, base = metre
        add(Kind.LENGTH, 0.001, "mm", "millimeter", "millimeters", "millimetre", "millimetres")
        add(Kind.LENGTH, 0.01, "cm", "centimeter", "centimeters", "centimetre", "centimetres")
        add(Kind.LENGTH, 1.0, "m", "meter", "meters", "metre", "metres")
        add(Kind.LENGTH, 1000.0, "km", "kilometer", "kilometers", "kilometre", "kilometres")
        add(Kind.LENGTH, 0.0254, "in", "inch", "inches")
        add(Kind.LENGTH, 0.3048, "ft", "foot", "feet")
        add(Kind.LENGTH, 0.9144, "yd", "yard", "yards")
        add(Kind.LENGTH, 1609.344, "mi", "mile", "miles")
        // mass, base = kilogram
        add(Kind.MASS, 0.000001, "mg", "milligram", "milligrams")
        add(Kind.MASS, 0.001, "g", "gram", "grams")
        add(Kind.MASS, 1.0, "kg", "kilogram", "kilograms", "kilo", "kilos")
        add(Kind.MASS, 1000.0, "t", "tonne", "tonnes", "ton", "tons")
        add(Kind.MASS, 0.45359237, "lb", "lbs", "pound", "pounds")
        add(Kind.MASS, 0.028349523125, "oz", "ounce", "ounces")
        // volume, base = litre (US customary)
        add(Kind.VOLUME, 0.001, "ml", "milliliter", "milliliters", "millilitre", "millilitres")
        add(Kind.VOLUME, 1.0, "l", "liter", "liters", "litre", "litres")
        add(Kind.VOLUME, 0.00492892159375, "tsp", "teaspoon", "teaspoons")
        add(Kind.VOLUME, 0.01478676478125, "tbsp", "tablespoon", "tablespoons")
        add(Kind.VOLUME, 0.0295735295625, "floz", "fl oz", "fluid ounce", "fluid ounces")
        add(Kind.VOLUME, 0.2365882365, "cup", "cups")
        add(Kind.VOLUME, 0.473176473, "pt", "pint", "pints")
        add(Kind.VOLUME, 0.946352946, "qt", "quart", "quarts")
        add(Kind.VOLUME, 3.785411784, "gal", "gallon", "gallons")
        // speed, base = metre per second
        add(Kind.SPEED, 1.0, "m/s", "mps")
        add(Kind.SPEED, 1000.0 / 3600.0, "km/h", "kph", "kmh", "kmph")
        add(Kind.SPEED, 0.44704, "mph")
        add(Kind.SPEED, 1852.0 / 3600.0, "kn", "knot", "knots")
        // data, base = byte (decimal and binary prefixes)
        add(Kind.DATA, 1.0, "b", "byte", "bytes")
        add(Kind.DATA, 1_000.0, "kb", "kilobyte", "kilobytes")
        add(Kind.DATA, 1_000_000.0, "mb", "megabyte", "megabytes")
        add(Kind.DATA, 1_000_000_000.0, "gb", "gigabyte", "gigabytes")
        add(Kind.DATA, 1_000_000_000_000.0, "tb", "terabyte", "terabytes")
        add(Kind.DATA, 1024.0, "kib")
        add(Kind.DATA, 1_048_576.0, "mib")
        add(Kind.DATA, 1_073_741_824.0, "gib")
        // time, base = second
        add(Kind.TIME, 1.0, "s", "sec", "secs", "second", "seconds")
        add(Kind.TIME, 60.0, "min", "mins", "minute", "minutes")
        add(Kind.TIME, 3600.0, "h", "hr", "hrs", "hour", "hours")
        add(Kind.TIME, 86400.0, "d", "day", "days")
        add(Kind.TIME, 604800.0, "wk", "week", "weeks")
        // temperature (handled separately)
        add(Kind.TEMPERATURE, 0.0, "c", "°c", "celsius", "centigrade")
        add(Kind.TEMPERATURE, 0.0, "f", "°f", "fahrenheit")
        add(Kind.TEMPERATURE, 0.0, "k", "kelvin")
    }

    private fun key(raw: String): String = raw.trim().lowercase(Locale.US)

    fun convert(value: Double, from: String, to: String): Result<Double> {
        val a = units[key(from)] ?: return Result.failure(IllegalArgumentException("I don't know the unit '${from.trim()}'."))
        val b = units[key(to)] ?: return Result.failure(IllegalArgumentException("I don't know the unit '${to.trim()}'."))
        if (a.kind != b.kind) {
            return Result.failure(
                IllegalArgumentException("'${from.trim()}' and '${to.trim()}' measure different things.")
            )
        }
        if (a.kind == Kind.TEMPERATURE) return Result.success(temperature(value, key(from), key(to)))
        return Result.success(value * a.perBase / b.perBase)
    }

    private fun letter(unit: String): Char = when {
        unit.endsWith("c") || unit == "celsius" || unit == "centigrade" -> 'c'
        unit.endsWith("f") || unit == "fahrenheit" -> 'f'
        else -> 'k'
    }

    private fun temperature(value: Double, from: String, to: String): Double {
        val celsius = when (letter(from)) {
            'c' -> value
            'f' -> (value - 32.0) * 5.0 / 9.0
            else -> value - 273.15
        }
        return when (letter(to)) {
            'c' -> celsius
            'f' -> celsius * 9.0 / 5.0 + 32.0
            else -> celsius + 273.15
        }
    }
}
