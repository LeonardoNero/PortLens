package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame
import com.j1939monitor.playground.BlockGroup
import com.j1939monitor.playground.Ccvs
import com.j1939monitor.playground.Safety

/** Something that produces one module's frames. Frames carry [sa]; the emulator sets their time. */
interface EmuSource {
    val sa: Int
    val label: String
    /** Frames due in (fromUs, toUs]. */
    fun due(fromUs: Long, toUs: Long): List<Frame>
}

sealed class EmuState {
    data object Idle : EmuState()
    data class Claiming(val sinceUs: Long) : EmuState()
    data class Running(val sinceUs: Long, val sent: Long, val dropped: Long) : EmuState()
    data class Stopped(val reason: String) : EmuState()
}

/** How long a claim must stand unchallenged before data is sent (J1939-81 uses 250 ms). */
const val CLAIM_WAIT_US = 250_000L

/**
 * The phone's NAME: identity 0x1F9, manufacturer 0, function 129 (off-board diagnostic tool),
 * not arbitrary-address capable. Eight bytes, little-endian.
 */
val TOOL_NAME: ByteArray = run {
    val identity = 0x1F9L
    val function = 129L
    val v = identity or (function shl 40)
    ByteArray(8) { (v ushr (8 * it)).toByte() }
}

private fun nameValue(b: ByteArray): ULong = (0 until 8).fold(0UL) { acc, i -> acc or ((b.getOrElse(i) { 0 }.toULong() and 0xFFu) shl (8 * i)) }

/** True when NAME [a] wins an address over [b] (the lower value has priority). */
fun nameLess(a: ByteArray, b: ByteArray): Boolean = nameValue(a) < nameValue(b)

/** The group that blocks [f], with the PDU1 destination byte masked off the PGN. */
fun Safety.blockedFor(f: Frame): BlockGroup? {
    val pgn = if ((f.pgn shr 8) and 0xFF < 240) f.pgn and 0x3FF00 else f.pgn
    return BlockGroup.of(pgn)?.takeIf { it in blocked }
}

/** Why the interlocks fail now, or null when they pass. Missing CCVS fails. */
fun Safety.interlockFailure(ccvs: Ccvs?): String? {
    if (needSpeedZero) {
        val v = ccvs?.speedKmh ?: return "Road speed unknown (no recent CCVS)"
        if (v >= 1.0) return "Vehicle is moving (%.0f km/h)".format(v)
    }
    if (needParkBrake) {
        val p = ccvs?.parkBrakeSet ?: return "Parking brake state unknown (no recent CCVS)"
        if (!p) return "Parking brake is not set"
    }
    return null
}

/**
 * Runs one emulated module: claims [EmuSource.sa], then sends the source's frames while every safety holds.
 * Not thread-safe: call it from the bus dispatcher only.
 */
class Emulator(private val source: EmuSource, private val safetyNow: () -> Safety, private val name: ByteArray = TOOL_NAME) {
    constructor(source: EmuSource, safety: Safety, name: ByteArray = TOOL_NAME) : this(source, { safety }, name)
    var state: EmuState = EmuState.Idle; private set
    private var lastUs = 0L
    private var sent = 0L
    private var dropped = 0L
    private var defend = false
    private var lost: String? = null

    private fun claim(tUs: Long) = Frame(tUs, 60928, 6, source.sa, 255, name.copyOf())

    fun start(nowUs: Long): List<Frame> {
        state = EmuState.Claiming(nowUs); lastUs = nowUs; sent = 0; dropped = 0; lost = null; defend = false
        return listOf(claim(nowUs))
    }

    fun stop(reason: String) { if (state is EmuState.Claiming || state is EmuState.Running) state = EmuState.Stopped(reason) }

    /** Every frame seen on the bus. Our own frames echo back and are recognised. */
    fun onBus(f: Frame) {
        if (f.sa != source.sa) return
        val s = state
        if (s !is EmuState.Claiming && s !is EmuState.Running) return
        if (f.pgn == 60928) {
            if (f.data.contentEquals(name)) return
            // Any other claim for this address means a real module wants it: back off, never fight it.
            lost = "Address ${source.sa} is claimed by another module, so emulation backed off"
        } else if (s is EmuState.Claiming) {
            lost = "Address ${source.sa} is still in use on the bus, so emulation backed off"
        }
    }

    /** Frames to send now; empty while claiming or once stopped. */
    fun tick(nowUs: Long, armed: Boolean, replaying: Boolean, ccvs: Ccvs?): List<Frame> {
        val s = state
        if (s !is EmuState.Claiming && s !is EmuState.Running) return emptyList()
        // Read each tick, so tightening a safety mid-run applies at once.
        val safety = safetyNow()
        lost?.let { state = EmuState.Stopped(it); return emptyList() }
        when {
            replaying -> { state = EmuState.Stopped("Replay started"); return emptyList() }
            safety.armRequired && !armed -> { state = EmuState.Stopped("Transmit was disarmed"); return emptyList() }
        }
        safety.interlockFailure(ccvs)?.let { state = EmuState.Stopped(it); return emptyList() }
        if (defend) {
            defend = false
            if (s is EmuState.Claiming) { state = EmuState.Claiming(nowUs); lastUs = nowUs }
            return listOf(claim(nowUs))
        }
        if (s is EmuState.Claiming) {
            if (nowUs - s.sinceUs < CLAIM_WAIT_US) return emptyList()
            // Data is due from the moment the claim stood.
            state = EmuState.Running(nowUs, 0, 0); lastUs = s.sinceUs + CLAIM_WAIT_US
        }
        val out = source.due(lastUs, nowUs).mapNotNull { f ->
            if (safety.blockedFor(f) != null) { dropped++; null } else Frame(nowUs, f.pgn, f.priority, source.sa, f.da, f.data)
        }
        lastUs = nowUs; sent += out.size
        state = EmuState.Running((state as EmuState.Running).sinceUs, sent, dropped)
        return out
    }
}

/** True when [sa] sent anything in the last [windowUs]; slow modules can be silent through the claim window. */
fun com.j1939monitor.model.BusModel.recentlyHeard(sa: Int, nowUs: Long, windowUs: Long = 3_000_000): Boolean =
    addrs[sa]?.let { nowUs - it.last <= windowUs } == true
