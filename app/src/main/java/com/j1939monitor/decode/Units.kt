package com.j1939monitor.decode

object Units {
    private val us: Map<String, Pair<String, (Double) -> Double>> = mapOf(
        "km/h" to ("mph" to { v -> v * 0.621371 }),
        "km" to ("mi" to { v -> v * 0.621371 }),
        "°C" to ("°F" to { v -> v * 9 / 5 + 32 }),
        "kPa" to ("psi" to { v -> v * 0.145038 }),
        "L" to ("gal" to { v -> v * 0.264172 }),
        "L/h" to ("gal/h" to { v -> v * 0.264172 }),
        "km/L" to ("mpg" to { v -> v * 2.35215 }),
    )

    /** [v] converted to US units when [us] is set and [unit] has a US form. */
    fun convert(v: Double, unit: String, us: Boolean): Double = if (us) this.us[unit]?.second?.invoke(v) ?: v else v

    /** The unit label shown for [unit]. */
    fun label(unit: String, us: Boolean): String = if (us) this.us[unit]?.first ?: unit else unit

    /** Formatted value and unit, converted to US units when [us] is set. Empty value text for null. */
    fun show(v: Double?, unit: String, scale: Double, us: Boolean): Pair<String, String> {
        if (v == null) return "" to unit
        var u = unit
        var value: Double = v
        var s = scale
        val conv = if (us) this.us[unit] else null
        if (conv != null) {
            u = conv.first
            value = conv.second(v)
            if (u == "°F") s = minOf(scale * 1.8, 1.0)
        }
        return fmtValue(value, s) to u
    }
}
