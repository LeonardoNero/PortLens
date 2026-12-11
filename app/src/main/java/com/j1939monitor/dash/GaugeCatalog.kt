package com.j1939monitor.dash

enum class DashSystem(val label: String) { ENGINE("Engine"), TRANS("Trans"), BRAKES("Brakes"), AFTERTREAT("Aftertreat") }

/** A value that can be drawn as a gauge. Scale and warning lines are in the SPN table's metric units. */
data class GaugeDef(
    val spn: Int, val label: String, val min: Double, val max: Double,
    val warnHigh: Double?, val warnLow: Double?, val system: DashSystem,
)

object GaugeCatalog {
    private fun g(spn: Int, label: String, min: Double, max: Double, hi: Double? = null, lo: Double? = null, sys: DashSystem = DashSystem.ENGINE) =
        spn to GaugeDef(spn, label, min, max, hi, lo, sys)

    val defs: Map<Int, GaugeDef> = mapOf(
        g(190, "Engine speed", 0.0, 3000.0, hi = 2600.0),
        g(84, "Road speed", 0.0, 130.0, hi = 105.0),
        g(110, "Coolant", 0.0, 120.0, hi = 105.0),
        g(175, "Oil temp", 0.0, 150.0, hi = 120.0),
        g(100, "Oil press", 0.0, 700.0, lo = 100.0),
        g(102, "Boost", 0.0, 300.0, hi = 260.0),
        g(105, "Intake air", -20.0, 100.0, hi = 75.0),
        g(174, "Fuel temp", -20.0, 100.0, hi = 80.0),
        g(168, "Battery", 10.0, 16.0, lo = 12.4),
        g(92, "Engine load", 0.0, 100.0, hi = 95.0),
        g(173, "Exhaust", 0.0, 700.0, hi = 600.0, sys = DashSystem.AFTERTREAT),
        g(96, "Fuel level", 0.0, 100.0, lo = 10.0),
        g(1761, "DEF level", 0.0, 100.0, lo = 10.0, sys = DashSystem.AFTERTREAT),
        g(177, "Trans oil", 0.0, 150.0, hi = 120.0, sys = DashSystem.TRANS),
        g(191, "Output shaft", 0.0, 3000.0, sys = DashSystem.TRANS),
        g(521, "Brake pedal", 0.0, 100.0, sys = DashSystem.BRAKES),
        g(904, "Front axle speed", 0.0, 130.0, sys = DashSystem.BRAKES),
        g(3251, "DPF diff press", 0.0, 30.0, hi = 20.0, sys = DashSystem.AFTERTREAT),
        g(3242, "DPF inlet temp", 0.0, 700.0, hi = 650.0, sys = DashSystem.AFTERTREAT),
        g(3216, "NOx in", 0.0, 2000.0, sys = DashSystem.AFTERTREAT),
        g(3226, "NOx out", 0.0, 500.0, hi = 200.0, sys = DashSystem.AFTERTREAT),
    )

    val defaultSpns: List<Int> = listOf(110, 175, 100, 102, 105, 174, 168, 92, 173, 96, 1761, 177)

    /** Catalog entry, or a plain 0..[fallbackMax] gauge named [name] for SPNs the catalog does not list. */
    fun forSpn(spn: Int, name: String, fallbackMax: Double): GaugeDef =
        defs[spn] ?: GaugeDef(spn, name, 0.0, if (fallbackMax > 0) fallbackMax else 100.0, null, null, DashSystem.ENGINE)
}
