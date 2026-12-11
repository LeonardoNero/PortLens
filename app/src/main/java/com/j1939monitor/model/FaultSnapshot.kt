package com.j1939monitor.model

import com.j1939monitor.decode.Fmi
import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.parseDm4
import com.j1939monitor.decode.spnText

data class CodeCard(
    val sa: Int, val spn: Int, val fmi: Int, val oc: Int, val lamp: String, val red: Boolean,
    val desc: String, val seen: String, val freeze: List<Pair<String, String>>,
)

data class ModuleCodes(val sa: Int, val name: String, val codes: List<CodeCard>)

data class FaultState(
    val lamps: Set<String>, val active: List<ModuleCodes>, val previous: List<ModuleCodes>,
    val activeCount: Int, val previousCount: Int,
)

private fun lampOf(lamps: Set<String>) = when {
    "RedStop" in lamps -> "red stop"
    "Amber" in lamps -> "amber"
    "MIL" in lamps -> "MIL"
    "Protect" in lamps -> "protect"
    else -> "none"
}

/** Faults pane data; [clock] turns a source time in µs into a wall-clock label. */
fun BusModel.faultSnapshot(nowUs: Long, us: Boolean, clock: (Long) -> String): FaultState {
    val frames = faults.freezeFrames().mapValues { (_, d) -> parseDm4(d, us) }
    fun card(r: CodeRow) = CodeCard(
        sa = r.sa, spn = r.dtc.spn, fmi = r.dtc.fmi, oc = r.dtc.oc,
        lamp = lampOf(r.lamps), red = "RedStop" in r.lamps,
        desc = "${spnText(r.dtc.spn)}: ${Fmi.text(r.dtc.fmi)}",
        seen = if (r.active) "first ${clock(r.firstUs)} · last ${clock(r.lastUs)} · active" else "read ${clock(r.lastUs)}",
        freeze = frames[r.sa]?.firstOrNull { it.dtc.spn == r.dtc.spn && it.dtc.fmi == r.dtc.fmi }?.values.orEmpty(),
    )
    fun group(rows: List<CodeRow>) = rows.groupBy { it.sa }.toSortedMap().map { (sa, list) -> ModuleCodes(sa, SaNames.name(sa), list.map(::card)) }
    val active = faults.active(nowUs)
    val previous = faults.previous()
    return FaultState(faults.lamps(nowUs), group(active), group(previous), active.size, previous.size)
}
