package com.j1939monitor.playground

import com.j1939monitor.bus.Frame
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.physical
import com.j1939monitor.model.BusModel

/** Road speed and parking brake from CCVS. A null field means the signal is missing or not valid. */
data class Ccvs(val speedKmh: Double?, val parkBrakeSet: Boolean?)

sealed class GateResult {
    data object Ok : GateResult()
    data class Refused(val reason: String) : GateResult()
}

/** CCVS older than this counts as missing. */
const val CCVS_STALE_US = 1_000_000L

/** The freshest CCVS on the bus, or null when none arrived in the last second. Senders in [exclude] (the phone) don't count. */
fun BusModel.ccvs(nowUs: Long, exclude: Set<Int> = emptySet()): Ccvs? {
    val s = streams.values.filter { it.pgn == 65265 && it.sa !in exclude }.maxByOrNull { it.last } ?: return null
    if (nowUs - s.last > CCVS_STALE_US) return null
    val defs = SpnTable.pgns.getValue(65265).spns
    val speed = defs.firstOrNull { it.spn == 84 }?.let { physical(it, s.data) }
    val park = defs.firstOrNull { it.spn == 70 }?.let { physical(it, s.data) }?.let { it == 1.0 }
    return Ccvs(speed, park)
}

/** Every rule that can refuse a Playground send. [clockMs] drives the rate limit. */
class TransmitGate(private val clockMs: () -> Long = System::currentTimeMillis) {
    private var lastSentMs: Long? = null

    fun check(f: Frame, safety: Safety, armed: Boolean, replaying: Boolean, ccvs: Ccvs?): GateResult {
        fun no(r: String) = GateResult.Refused(r)
        if (replaying) return no("Transmit is off during a replay")
        if (safety.armRequired && !armed) return no("Not armed: arm transmit for this session first")
        if (f.data.size > 8) return no("Only single frames (up to 8 bytes) can be sent as raw CAN; this message is ${f.data.size} bytes")
        if (f.sa !in 0..253) return no("Source address ${f.sa} is out of range (0-253)")
        if (f.da !in 0..255) return no("Destination address ${f.da} is out of range (0-255)")
        if (f.priority !in 0..7) return no("Priority ${f.priority} is out of range (0-7)")
        if (f.pgn !in 0..0x3FFFF) return no("PGN ${f.pgn} is out of range")
        // PDU1 (PF < 240): the low byte is a destination, so look the group up without it.
        val group = if ((f.pgn shr 8) and 0xFF < 240) f.pgn and 0x3FF00 else f.pgn
        BlockGroup.of(group)?.takeIf { it in safety.blocked }?.let { return no("${it.label} is blocked in Playground safety") }
        if (safety.needSpeedZero) {
            val v = ccvs?.speedKmh ?: return no("Road speed unknown (no recent CCVS), so the speed interlock fails")
            if (v >= 1.0) return no("Vehicle is moving (%.0f km/h)".format(v))
        }
        if (safety.needParkBrake) {
            val p = ccvs?.parkBrakeSet ?: return no("Parking brake state unknown (no recent CCVS), so the interlock fails")
            if (!p) return no("Parking brake is not set")
        }
        if (safety.rateLimit) lastSentMs?.let { if (clockMs() - it < 1000) return no("Rate limit: 1 per second") }
        return GateResult.Ok
    }

    /** Call after a send went out. */
    fun sent() { lastSentMs = clockMs() }
}
