package com.j1939monitor.dash

import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.Units
import com.j1939monitor.decode.fmtValue
import com.j1939monitor.model.BusModel
import com.j1939monitor.model.ParamStat

data class GaugeKey(val sa: Int, val spn: Int) {
    fun encode(): String = "$sa:$spn"

    companion object {
        fun decode(s: String): GaugeKey? {
            val parts = s.split(':')
            if (parts.size != 2) return null
            val sa = parts[0].toIntOrNull() ?: return null
            val spn = parts[1].toIntOrNull() ?: return null
            return GaugeKey(sa, spn)
        }
    }
}

/** One gauge ready to draw. Fractions are 0..1 of the gauge scale; min and max are in display units. */
data class GaugeState(
    val key: GaugeKey, val label: String, val module: String, val system: DashSystem,
    val value: String, val unit: String, val baseUnit: String, val min: Double, val max: Double,
    val fraction: Float?, val warnFraction: Float?, val warning: Boolean,
    val normal: ClosedFloatingPointRange<Float>?, val seen: ClosedFloatingPointRange<Float>?,
    val generic: Boolean, val rangeSource: String?,
    val cur: String, val seenMin: String, val seenMax: String, val normalText: String?,
)

data class PickerRow(val key: GaugeKey, val module: String, val name: String, val reading: String)

private const val STALE_US = 3_000_000L

fun BusModel.resetSeen(key: GaugeKey) = resetSeen(key.sa, key.spn)

/** Engine component ID (PGN 65259 from SA 0), used to pick engine-specific normal ranges. */
fun BusModel.engineComponentId(): String? = texts[0 to 65259]

fun BusModel.dashSnapshot(
    nowUs: Long, selected: List<GaugeKey>, us: Boolean,
    overrides: Map<String, Pair<Double, Double>>, vin: String?,
): List<GaugeState> {
    val component = engineComponentId()
    return selected.map { key ->
        val p = params[key.sa to key.spn]
        val def = GaugeCatalog.forSpn(key.spn, p?.def?.name ?: "SPN ${key.spn}", fallbackMax(p))
        val unit = p?.def?.unit ?: ""
        val span = def.max - def.min
        fun frac(v: Double): Float = ((v - def.min) / span).coerceIn(0.0, 1.0).toFloat()
        // Gauge precision: whole numbers on wide scales, one decimal on narrow ones (battery, DPF pressure).
        val gaugeScale = if (span < 40) 0.1 else 1.0
        fun show(v: Double?): String = v?.let { Units.show(it, unit, gaugeScale, us).first } ?: "–"

        val fresh = p?.cur != null && nowUs - p.tUs <= STALE_US
        val cur = if (fresh) p!!.cur else null
        val range = NormalRanges.lookup(key.spn, component, vin?.let { overrides["$it|${key.spn}"] })
        val seen = if (p?.min != null && p.max != null) frac(p.min!!)..frac(p.max!!) else null
        val warning = cur != null && ((def.warnHigh != null && cur > def.warnHigh) || (def.warnLow != null && cur < def.warnLow))
        GaugeState(
            key = key, label = def.label, module = SaNames.name(key.sa), system = def.system,
            value = show(cur), unit = Units.label(unit, us), baseUnit = unit,
            min = Units.convert(def.min, unit, us), max = Units.convert(def.max, unit, us),
            fraction = cur?.let(::frac),
            warnFraction = (def.warnHigh ?: def.warnLow)?.let(::frac),
            warning = warning,
            normal = range?.let { frac(it.low)..frac(it.high) },
            seen = seen,
            generic = range?.generic == true, rangeSource = range?.source,
            cur = show(cur), seenMin = show(p?.min), seenMax = show(p?.max),
            normalText = range?.let { r -> r.toDisplay(unit, us).let { (lo, hi) -> "${fmtValue(lo, gaugeScale)}–${fmtValue(hi, gaugeScale)}" } },
        )
    }
}

/** Scale top for values outside the catalog: the largest valid raw value of the SPN, at least 1. */
private fun fallbackMax(p: ParamStat?): Double {
    val d = p?.def ?: return 100.0
    val maxRaw = if (d.nbits >= 8) (0xFAL shl (d.nbits - 8)) - 1 else (1L shl d.nbits) - 3
    return (maxRaw * d.scale + d.offset).coerceAtLeast(1.0)
}

const val NOT_ON_BUS = "Not on this bus"

/** Every value with a reading, plus any [picked] key without one (listed last) so it can still be unticked. */
fun BusModel.pickerRows(us: Boolean, picked: List<GaugeKey> = emptyList()): List<PickerRow> {
    val live = params.values.filter { it.cur != null }
        .sortedWith(compareBy({ it.sa }, { it.def.spn }))
        .map { p ->
            val (v, u) = Units.show(p.cur, p.def.unit, p.def.scale, us)
            PickerRow(GaugeKey(p.sa, p.def.spn), SaNames.name(p.sa), p.def.name, "$v $u".trim())
        }
    val shown = live.map { it.key }.toSet()
    val gone = picked.filter { it !in shown }.map { k ->
        val name = params[k.sa to k.spn]?.def?.name ?: GaugeCatalog.defs[k.spn]?.label ?: "SPN ${k.spn}"
        PickerRow(k, NOT_ON_BUS, "$name · SA ${k.sa}", "–")
    }
    return live + gone
}

/** Top and height of a bar segment from fraction [start] to [end] in a box [h] tall, at least [minH] tall and inside the box. */
fun barSpan(start: Float, end: Float, h: Float, minH: Float): Pair<Float, Float> {
    val height = maxOf(h * (end - start), minH).coerceAtMost(h)
    val top = (h * (1 - end)).coerceIn(0f, h - height)
    return top to height
}

fun defaultSelection(model: BusModel): List<GaugeKey> =
    GaugeCatalog.defaultSpns.mapNotNull { spn ->
        model.params.values.filter { it.def.spn == spn }.minByOrNull { it.sa }?.let { GaugeKey(it.sa, spn) }
    }
