package app.miralauncher.ui

/** Unit conversion for the search box: "70F", "1/2 pounds in grams", "5 ft to cm". Unit names are English, symbols are universal. */
object Units {
    /** One unit is [size] of its kind's base unit. Only temperatures have an [offset]. */
    private class U(val kind: Char, val symbol: String, val size: Double, val names: List<String>, val offset: Double = 0.0)

    private fun u(kind: Char, symbol: String, size: Double, vararg names: String) = U(kind, symbol, size, names.toList() + symbol)
    private val all = listOf(
        u('l', "mm", .001, "millimeter", "millimetre"), u('l', "cm", .01, "centimeter", "centimetre"), u('l', "m", 1.0, "meter", "metre"), u('l', "km", 1000.0, "kilometer", "kilometre"),
        u('l', "in", .0254, "inch", "inches", "\""), u('l', "ft", .3048, "foot", "feet", "'"), u('l', "yd", .9144, "yard"), u('l', "mi", 1609.344, "mile"),
        u('w', "mg", 1e-6, "milligram"), u('w', "g", .001, "gram", "gramme"), u('w', "kg", 1.0, "kilogram", "kilo"), u('w', "t", 1000.0, "tonne"),
        u('w', "oz", .028349523125, "ounce"), u('w', "lb", .45359237, "pound", "lbs"), u('w', "st", 6.35029318, "stone"),
        u('v', "ml", .001, "milliliter", "millilitre"), u('v', "l", 1.0, "liter", "litre"), u('v', "tsp", .00492892159375, "teaspoon"), u('v', "tbsp", .01478676478125, "tablespoon"),
        u('v', "fl oz", .0295735295625, "fluid ounce"), u('v', "cup", .2365882365, "cups"), u('v', "pt", .473176473, "pint"), u('v', "gal", 3.785411784, "gallon"),
        u('s', "km/h", 1 / 3.6, "kph", "kmh"), u('s', "mph", .44704), u('s', "m/s", 1.0), u('s', "kn", 1852 / 3600.0, "knot"),
        u('b', "kB", 1e3, "kilobyte"), u('b', "MB", 1e6, "megabyte"), u('b', "GB", 1e9, "gigabyte"), u('b', "TB", 1e12, "terabyte"),
        U('t', "°C", 1.0, listOf("°c", "c", "celsius"), 273.15), U('t', "°F", 5 / 9.0, listOf("°f", "f", "fahrenheit"), 459.67 * 5 / 9), U('t', "K", 1.0, listOf("k", "kelvin")),
    )
    /** What to show when no target is given. */
    private val other = mapOf(
        "mm" to "in", "cm" to "in", "m" to "ft", "km" to "mi", "in" to "cm", "ft" to "m", "yd" to "m", "mi" to "km", "g" to "oz", "kg" to "lb", "oz" to "g", "lb" to "kg", "st" to "kg",
        "ml" to "fl oz", "l" to "gal", "tsp" to "ml", "tbsp" to "ml", "fl oz" to "ml", "cup" to "ml", "pt" to "ml", "gal" to "l", "km/h" to "mph", "mph" to "km/h", "m/s" to "km/h", "kn" to "km/h", "°C" to "°F", "°F" to "°C", "K" to "°C",
    )
    private val shape = Regex("([-+]?[0-9.,/ ]*[0-9])\\s*([^0-9\\s].*?)(?:\\s+(?:in|to|as)\\s+(\\S.*))?")

    private fun find(s: String): U? = s.lowercase().let { n -> all.firstOrNull { u -> u.names.any { it.lowercase() == n || it.length > 2 && "${it}s" == n } } }

    /** The converted amount with its unit, or null unless [s] is a complete question. */
    fun convert(s: String): String? {
        val m = shape.matchEntire(s.trim()) ?: return null
        val from = find(m.groupValues[2].trim()) ?: return null
        val to = (if (m.groups[3] == null) other[from.symbol] else m.groupValues[3].trim())?.let(::find) ?: return null
        if (from.kind != to.kind || from === to) return null
        val n = m.groupValues[1].trim().let { it.replace(',', '.').toDoubleOrNull() ?: Calculator.eval(it) } ?: return null
        val v = (n * from.size + from.offset - to.offset) / to.size
        if (v.isInfinite() || v.isNaN()) return null
        if (from.kind == 't' && n * from.size + from.offset < -1e-9) return null // colder than possible
        return java.math.BigDecimal(v).round(java.math.MathContext(6)).stripTrailingZeros().let { if (it.signum() == 0) "0" else it.toPlainString() } + " " + to.symbol
    }
}
