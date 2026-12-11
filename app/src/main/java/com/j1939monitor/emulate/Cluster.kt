package com.j1939monitor.emulate

import com.j1939monitor.decode.Units
import com.j1939monitor.model.BusModel
import com.j1939monitor.model.FaultState

/** One dial or bar. Values are already in display units. */
data class Gauge(
    val value: Double?, val min: Double, val max: Double,
    val lo: Double? = null, val hi: Double? = null, val red: Double? = null,
    val seen: ClosedFloatingPointRange<Double>? = null,
)
data class Tile(
    val label: String, val icon: String, val text: String, val fraction: Double?, val bind: String,
    /** The normal band as fractions of the bar, and a second value's mark (Air 2). */
    val band: ClosedFloatingPointRange<Double>? = null, val second: Double? = null, val alert: Boolean = false,
)
data class Lamp(val icon: String, val color: String, val on: Boolean)
data class Alert(val icon: String, val title: String, val text: String, val bind: String)
data class ClusterView(
    val speed: Gauge, val rpm: Gauge, val tiles: List<Tile>, val lamps: List<Lamp>, val alerts: List<Alert>,
    val odometer: String?, val hours: String?, val speedUnit: String,
    /** Current gear: "N", "R", "P" or a number; null when not on the bus. */
    val gear: String? = null,
    val soot: Double? = null,
)

private const val FRESH_US = 5_000_000L
private const val DASH = "—"

/** The digital cluster (mockup ClusterB), built only from what is on the bus. */
fun BusModel.cluster(nowUs: Long, faults: FaultState, usUnits: Boolean): ClusterView {
    fun raw(spn: Int): Double? = best(spn)?.takeIf { nowUs - it.tUs <= FRESH_US }?.cur
    fun disp(spn: Int, unit: String) = raw(spn)?.let { Units.convert(it, unit, usUnits) }
    fun conv(v: Double, unit: String) = Units.convert(v, unit, usUnits)
    fun seen(spn: Int, unit: String): ClosedFloatingPointRange<Double>? {
        val p = best(spn) ?: return null
        val lo = p.min ?: return null; val hi = p.max ?: return null
        return conv(lo, unit)..conv(hi, unit)
    }

    val speedUnit = Units.label("km/h", usUnits)
    val speed = Gauge(disp(84, "km/h"), 0.0, conv(130.0, "km/h"), seen = seen(84, "km/h"))
    val rpm = Gauge(raw(190), 0.0, 3000.0, red = 2500.0, seen = seen(190, "rpm"))

    fun tile(label: String, icon: String, spn: Int, unit: String, lo: Double, hi: Double, okLo: Double, okHi: Double, bind: String, digits: Int = 0): Tile {
        val band = ((okLo - lo) / (hi - lo)).coerceIn(0.0, 1.0)..((okHi - lo) / (hi - lo)).coerceIn(0.0, 1.0)
        val v = raw(spn) ?: return Tile(label, icon, DASH, null, bind, band)
        val text = "%.${digits}f %s".format(conv(v, unit), Units.label(unit, usUnits)).trim()
        return Tile(label, icon, text, ((v - lo) / (hi - lo)).coerceIn(0.0, 1.0), bind, band, alert = v < okLo || v > okHi)
    }
    val air = run {
        val a = raw(117); val b = raw(118)
        val bind = "B 65274 · SPN 117 / 118"
        val band = 690.0 / 1035..900.0 / 1035
        if (a == null && b == null) Tile("Air 1|2", "air", DASH, null, bind, band)
        else {
            fun f(v: Double?) = v?.let { "%.0f".format(conv(it, "kPa")) } ?: DASH
            Tile("Air 1|2", "air", "${f(a)}|${f(b)}", a?.let { it / 1035 }, bind, band, b?.let { it / 1035 },
                alert = listOfNotNull(a, b).any { it < 414.0 })
        }
    }
    val tiles = listOf(
        tile("Coolant", "coolant", 110, "°C", 40.0, 125.0, 80.0, 102.0, "ET1 65262 · SPN 110"),
        tile("Oil press", "oil", 100, "kPa", 0.0, 700.0, 170.0, 550.0, "EFL/P1 65263 · SPN 100"),
        tile("Boost", "turbo", 102, "kPa", 0.0, 280.0, 0.0, 220.0, "IC1 65270 · SPN 102"),
        air,
        tile("Fuel", "fuel", 96, "%", 0.0, 100.0, 15.0, 100.0, "DD 65276 · SPN 96"),
        tile("DEF", "def", 1761, "%", 0.0, 100.0, 15.0, 100.0, "AT1T1I 65110 · SPN 1761"),
        tile("Volts", "batt", 168, "V", 8.0, 18.0, 13.2, 14.6, "VEP1 65271 · SPN 168", 1),
        tile("DPF in", "hest", 3242, "°C", 0.0, 700.0, 200.0, 600.0, "AT1IG2 64948 · SPN 3242"),
    )

    val turn = raw(2876)?.toInt()
    val lowAir = listOfNotNull(raw(117), raw(118)).any { it < 414.0 }
    val brakeDm1 = faults.active.any { m -> m.sa == 11 && m.codes.isNotEmpty() }
    val soot = raw(3719)
    val def = raw(1761)
    // Lamps with no source on the bus stay off; nothing is invented.
    val lamps = listOf(
        Lamp("turnl", "green", turn == 1),
        Lamp("stop", "red", "RedStop" in faults.lamps),
        Lamp("warn", "amber", "Amber" in faults.lamps),
        Lamp("mil", "amber", "MIL" in faults.lamps),
        Lamp("wts", "amber", raw(1081)?.toInt() == 1),
        Lamp("dpf", "amber", soot != null && soot >= 80.0),
        Lamp("hest", "red", false),
        Lamp("turnr", "green", turn == 2),
        Lamp("park", "red", raw(70)?.toInt() == 1),
        Lamp("brake", "red", lowAir),
        Lamp("abs", "amber", brakeDm1),
        Lamp("dpfx", "amber", false),
        Lamp("def", "amber", def != null && def < 15.0),
        Lamp("wif", "amber", false),
        Lamp("hibeam", "blue", false),
        Lamp("pto", "green", false),
    )

    val alerts = buildList {
        faults.active.forEach { m ->
            m.codes.forEach { c -> add(Alert(if (c.red) "stop" else "warn", m.name, c.desc, "faults")) }
        }
        raw(3719)?.takeIf { it >= 80.0 }?.let { add(Alert("dpf", "DPF soot ${"%.0f".format(it)} %", "Regeneration needed", "spn:3719")) }
    }
    val odo = (raw(917) ?: raw(245))?.let { "%,.0f %s".format(conv(it, "km"), Units.label("km", usUnits)) }
    val hours = raw(247)?.let { "%,.1f h".format(it) }
    val gear = raw(523)?.toInt()?.let { g -> when { g == 0 -> "N"; g < 0 -> "R"; g == 126 -> "P"; else -> g.toString() } }
    return ClusterView(speed, rpm, tiles, lamps, alerts, odo, hours, speedUnit, gear, soot)
}
