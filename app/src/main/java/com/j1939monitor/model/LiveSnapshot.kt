package com.j1939monitor.model

import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.Units

data class SpnRow(
    val spn: Int, val name: String, val value: String, val min: String, val max: String,
    val unit: String, val available: Boolean,
)

data class PgnRow(
    val pgn: Int, val acronym: String, val name: String, val hz: Double,
    val bytes: List<Int>, val changed: List<Boolean>, val alsoFrom: List<Int>, val spns: List<SpnRow>,
)

data class ModuleRow(val sa: Int, val name: String, val msgPerSec: Double, val pgns: List<PgnRow>)

data class LiveSnapshot(
    val sourceLabel: String,
    val vin: String?,
    val make: String?,
    val rpm: String?,
    val speed: String?,
    val coolant: String?,
    val dtcCount: Int,
    val lamps: Set<String>,
    val fps: Double,
    val busLoadPct: Double,
    val modules: List<ModuleRow>,
)

private val WMI = mapOf(
    "4DR" to "IC Bus (International)",
    "1HT" to "International", "3HS" to "International", "3HA" to "International",
    "1XK" to "Kenworth", "2NK" to "Kenworth",
    "1XP" to "Peterbilt",
    "1FU" to "Freightliner", "3AK" to "Freightliner",
    "4V4" to "Volvo",
    "1M1" to "Mack", "1M2" to "Mack",
    "5KJ" to "Western Star",
    "4UZ" to "Freightliner Custom Chassis",
)

fun makeFromVin(vin: String): String? = if (vin.length < 3) null else WMI[vin.substring(0, 3).uppercase()]

private const val CHANGED_WINDOW_US = 1_000_000L

fun BusModel.snapshot(nowUs: Long, sourceLabel: String, us: Boolean, showNa: Boolean): LiveSnapshot {
    fun valueText(p: ParamStat?): String? {
        p ?: return null
        val (v, u) = Units.show(p.cur, p.def.unit, 1.0, us)   // header shows whole numbers
        return if (u.isEmpty()) v else "$v $u"
    }

    val bySa = streams.values.groupBy { it.sa }
    val sendersByPgn = streams.values.groupBy({ it.pgn }, { it.sa })

    val modules = addrs.keys.sorted().map { sa ->
        val pgnRows = bySa[sa].orEmpty().sortedBy { it.pgn }.map { st ->
            val (acr, name) = SpnTable.info(st.pgn)
            val spnRows = SpnTable.pgns[st.pgn]?.spns.orEmpty().mapNotNull { def ->
                val p = params[sa to def.spn] ?: return@mapNotNull null
                val available = p.status == null
                if (!available && !showNa) return@mapNotNull null
                val (cur, unit) = Units.show(p.cur, def.unit, def.scale, us)
                SpnRow(
                    spn = def.spn,
                    name = def.name,
                    value = if (available) cur else p.status!!,
                    min = Units.show(p.min, def.unit, def.scale, us).first,
                    max = Units.show(p.max, def.unit, def.scale, us).first,
                    unit = unit,
                    available = available,
                )
            }
            PgnRow(
                pgn = st.pgn,
                acronym = acr,
                name = name,
                hz = st.rate(nowUs),
                bytes = st.data.map { it.toInt() and 0xFF },
                changed = st.changedAtUs.map { it > 0 && nowUs - it <= CHANGED_WINDOW_US },
                alsoFrom = sendersByPgn[st.pgn].orEmpty().filter { it != sa }.sorted(),
                spns = spnRows,
            )
        }
        ModuleRow(sa, SaNames.name(sa), addrs.getValue(sa).rate(nowUs), pgnRows)
    }

    val vin = texts.entries.firstOrNull { it.key.second == 65260 }?.value?.substringBefore(' ')
    return LiveSnapshot(
        sourceLabel = sourceLabel,
        vin = vin,
        make = vin?.let(::makeFromVin),
        rpm = valueText(best(190)),
        speed = valueText(best(84)),
        coolant = valueText(best(110)),
        dtcCount = dm1.values.sumOf { it.dtcs.size },
        lamps = dm1.values.flatMap { it.lamps }.toSet(),
        fps = framesPerSec(nowUs),
        busLoadPct = busLoadPct(nowUs),
        modules = modules,
    )
}
