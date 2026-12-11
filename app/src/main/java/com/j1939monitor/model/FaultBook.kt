package com.j1939monitor.model

import com.j1939monitor.decode.Dtc
import com.j1939monitor.decode.parseDm1

data class CodeRow(val sa: Int, val dtc: Dtc, val lamps: Set<String>, val firstUs: Long, val lastUs: Long, val active: Boolean)

/** Active (DM1), previous (DM2) codes and raw freeze frames (DM4) per module. Confine to the bus dispatcher. */
class FaultBook {
    private class ModuleDm1(var tUs: Long, var lamps: Set<String>, var dtcs: List<Dtc>)

    private val dm1 = sortedMapOf<Int, ModuleDm1>()
    /** Keyed by (sa, spn, fmi): the occurrence count rises when a code returns, but it is the same code. */
    private data class CodeId(val sa: Int, val spn: Int, val fmi: Int)
    private fun id(sa: Int, d: Dtc) = CodeId(sa, d.spn, d.fmi)
    private val firstSeen = mutableMapOf<CodeId, Long>()
    private val lastSeen = mutableMapOf<CodeId, Long>()
    private val dm2 = sortedMapOf<Int, Pair<Long, List<Dtc>>>()
    private val dm4 = sortedMapOf<Int, ByteArray>()

    fun onDm1(sa: Int, data: ByteArray, tUs: Long) {
        val d = parseDm1(data)
        dm1[sa] = ModuleDm1(tUs, d.lamps, d.dtcs)
        for (c in d.dtcs) {
            firstSeen.getOrPut(id(sa, c)) { tUs }
            lastSeen[id(sa, c)] = tUs
        }
    }

    fun onDm2(sa: Int, data: ByteArray, tUs: Long) { dm2[sa] = tUs to parseDm1(data).dtcs }

    fun onDm4(sa: Int, data: ByteArray, tUs: Long) { dm4[sa] = data }

    private fun fresh(m: ModuleDm1, nowUs: Long) = nowUs - m.tUs <= STALE_US

    fun active(nowUs: Long): List<CodeRow> = dm1.flatMap { (sa, m) ->
        if (!fresh(m, nowUs)) emptyList()
        else m.dtcs.map { CodeRow(sa, it, m.lamps, firstSeen.getValue(id(sa, it)), lastSeen.getValue(id(sa, it)), true) }
    }

    fun previous(): List<CodeRow> = dm2.flatMap { (sa, v) -> v.second.map { CodeRow(sa, it, emptySet(), v.first, v.first, false) } }

    fun lamps(nowUs: Long): Set<String> = dm1.values.filter { fresh(it, nowUs) }.flatMap { it.lamps }.toSet()

    /** Raw DM4 payload per module, parsed for display with parseDm4. */
    fun freezeFrames(): Map<Int, ByteArray> = dm4

    companion object { const val STALE_US = 5_000_000L }
}
