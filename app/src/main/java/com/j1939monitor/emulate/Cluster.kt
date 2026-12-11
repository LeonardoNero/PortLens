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
data class Tile(val label: String, val icon: String, val text: String, val fraction: Double?, val bind: String)
data class Lamp(val icon: String, val color: String, val on: Boolean)
data class Alert(val icon: String, val title: String, val text: String, val bind: String)
data class ClusterView(
    val speed: Gauge, val rpm: Gauge, val tiles: List<Tile>, val lamps: List<Lamp>, val alerts: List<Alert>,
    val odometer: String?, val hours: String?, val speedUnit: String,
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

    fun tile(label: String, icon: String, spn: Int, unit: String, lo: Double, hi: Double, digits: Int = 0): Tile {
        val v = raw(spn) ?: return Tile(label, icon, DASH, null, "spn:$spn")
        val d = conv(v, unit)
        val text = "%.${digits}f %s".format(d, Units.label(unit, usUnits)).trim()
        return Tile(label, icon, text, ((v - lo) / (hi - lo)).coerceIn(0.0, 1.0), "spn:$spn")
    }
    val air = run {
        val a = raw(117); val b = raw(118)
        if (a == null && b == null) Tile("Air 1|2", "air", DASH, null, "spn:117")
        else {
            fun f(v: Double?) = v?.let { "%.0f".format(conv(it, "kPa")) } ?: DASH
            Tile("Air 1|2", "air", "${f(a)} | ${f(b)} ${Units.label("kPa", usUnits)}", listOfNotNull(a, b).min() / 1000.0, "spn:117")
        }
    }
    val tiles = listOf(
        tile("Coolant", "coolant", 110, "°C", 40.0, 120.0),
        tile("Oil", "oil", 100, "kPa", 0.0, 700.0),
        air,
        tile("Volts", "battery", 168, "V", 10.0, 16.0, 1),
        tile("Fuel", "fuel", 96, "%", 0.0, 100.0),
        tile("DEF", "def", 1761, "%", 0.0, 100.0),
    )

    val turn = raw(2876)?.toInt()
    val lowAir = listOfNotNull(raw(117), raw(118)).any { it < 414.0 }
    val brakeDm1 = faults.active.any { m -> m.sa == 11 && m.codes.isNotEmpty() }
    val lamps = listOf(
        Lamp("turn_left", "green", turn == 1),
        Lamp("turn_right", "green", turn == 2),
        Lamp("stop", "red", "RedStop" in faults.lamps),
        Lamp("warn", "amber", "Amber" in faults.lamps),
        Lamp("wait_to_start", "amber", raw(1081)?.toInt() == 1),
        Lamp("park_brake", "red", raw(70)?.toInt() == 1),
        Lamp("brake", "red", lowAir),
        Lamp("abs", "amber", brakeDm1),
    )

    val alerts = buildList {
        faults.active.forEach { m ->
            m.codes.forEach { c -> add(Alert(if (c.red) "stop" else "warn", m.name, c.desc, "faults")) }
        }
        raw(3719)?.takeIf { it >= 80.0 }?.let { add(Alert("dpf", "DPF soot ${"%.0f".format(it)} %", "Regeneration needed", "spn:3719")) }
    }
    val odo = (raw(917) ?: raw(245))?.let { "%,.0f %s".format(conv(it, "km"), Units.label("km", usUnits)) }
    val hours = raw(247)?.let { "%,.1f h".format(it) }
    return ClusterView(speed, rpm, tiles, lamps, alerts, odo, hours, speedUnit)
}
