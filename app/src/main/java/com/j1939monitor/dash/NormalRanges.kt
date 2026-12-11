package com.j1939monitor.dash

import com.j1939monitor.decode.Units

data class NormalRange(val low: Double, val high: Double, val source: String, val generic: Boolean)

object NormalRanges {
    private const val GENERIC = "Generic heavy diesel"
    private val generic: Map<Int, Pair<Double, Double>> = mapOf(
        110 to (80.0 to 95.0), 175 to (85.0 to 110.0), 100 to (200.0 to 500.0), 102 to (0.0 to 240.0),
        105 to (10.0 to 60.0), 174 to (20.0 to 60.0), 168 to (13.2 to 14.6), 92 to (0.0 to 90.0),
        173 to (200.0 to 550.0), 96 to (15.0 to 100.0), 1761 to (15.0 to 100.0), 177 to (70.0 to 105.0),
    )

    private class Specific(val key: String, val spn: Int, val low: Double, val high: Double, val source: String)

    // Longer keys first so ISX15 is never read as X15.
    private val specific = listOf(
        Specific("ISX15", 175, 93.0, 118.0, "Cummins quick reference guide 0032933"),
        Specific("ISX15", 110, 82.0, 104.0, "Cummins quick reference guide 0032933"),
        Specific("X15", 110, 82.0, 99.0, "Cummins quick reference guide 0033025"),
        Specific("X15", 100, 103.0, 276.0, "Cummins quick reference guide 0033025"),
        Specific("DD15", 100, 76.0, 255.0, "Detroit service bulletin SB-10083161-2280"),
    )
    private val keys = specific.map { it.key }.distinct().sortedByDescending { it.length }

    /** Engine key from a component ID such as "CMMNS*X15*serial*": the first known key among its fields after the make. */
    private fun engineKey(componentId: String?): String? {
        val fields = componentId?.uppercase()?.split('*')?.drop(1) ?: return null
        return keys.firstOrNull { k -> fields.any { it.trim() == k } }
    }

    fun lookup(spn: Int, componentId: String?, override: Pair<Double, Double>?): NormalRange? {
        if (override != null) return NormalRange(override.first, override.second, "Your setting", false)
        val key = engineKey(componentId)
        specific.firstOrNull { it.key == key && it.spn == spn }?.let { return NormalRange(it.low, it.high, it.source, false) }
        val g = generic[spn] ?: return null
        return NormalRange(g.first, g.second, GENERIC, true)
    }
}

fun toDisplayValue(v: Double, unit: String, us: Boolean): Double = Units.convert(v, unit, us)

fun NormalRange.toDisplay(unit: String, us: Boolean): Pair<Double, Double> =
    toDisplayValue(low, unit, us) to toDisplayValue(high, unit, us)
