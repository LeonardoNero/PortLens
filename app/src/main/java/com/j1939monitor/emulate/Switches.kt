package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame
import com.j1939monitor.model.BusModel
import com.j1939monitor.playground.LibEntry

/** A bit field in an 8-byte payload; [startBit] is 0-based, LSB first. */
data class Bits(val pgn: Int, val startBit: Int, val len: Int) {
    fun read(d: ByteArray): Int? {
        if ((startBit + len + 7) / 8 > d.size) return null
        var v = 0L
        for (i in 0 until len) { val b = startBit + i; if ((d[b / 8].toInt() shr (b % 8)) and 1 == 1) v = v or (1L shl i) }
        return v.toInt()
    }
    fun write(d: ByteArray, value: Int) {
        for (i in 0 until len) {
            val b = startBit + i
            val m = 1 shl (b % 8)
            d[b / 8] = (if ((value shr i) and 1 == 1) d[b / 8].toInt() or m else d[b / 8].toInt() and m.inv()).toByte()
        }
    }
}

data class SwitchDef(
    val id: String,
    val name: String,
    val icon: String,
    /** The field this switch sets in its message; null for requests and learned switches. */
    val tx: Bits?,
    val onValue: Int,
    val offValue: Int,
    /** Source address to read back from (-1 any) and the field to read. */
    val readback: Pair<Int, Bits>?,
    val momentary: Boolean = false,
    /** Needs a hold to turn on. */
    val guard: Boolean = false,
    /** Never sends; shows the readback only (moving parts). */
    val blocked: Boolean = false,
    val learnedFrom: LibEntry? = null,
    /** For a request switch: the PGN asked for. */
    val requestPgn: Int? = null,
    /** Readback value that means on, when it differs from [onValue]; null = any value but [offValue]. */
    val readOn: Int? = onValue,
    /** Off data for a learned switch, if a "before" was captured. */
    val offData: ByteArray? = null,
    /** Destination for a learned PDU1 frame. */
    val da: Int = 255,
)

enum class ReadState { ON_OK, OFF, MISMATCH, LOCKED, UNKNOWN }
data class Readback(val text: String, val state: ReadState)

/**
 * The switches the panel offers. Bit positions for regen come from the Danfoss DP200 and Basler DGC-2020 manuals
 * (SPN 3695 byte 6 bits 1-2, SPN 3696 byte 6 bits 3-4) and are unverified until a readback confirms them.
 */
object Catalog {
    val switches: List<SwitchDef> = listOf(
        SwitchDef("regen_inhibit", "Regen inhibit", "dpfx", Bits(57344, 40, 2), 1, 0, 0 to Bits(64892, 18, 2)),
        SwitchDef("force_regen", "Force regen", "regen", Bits(57344, 42, 2), 1, 0, null, momentary = true, guard = true),
        SwitchDef("pto", "PTO enable", "pto", Bits(65264, 48, 2), 1, 0, -1 to Bits(65265, 48, 5), readOn = null),
        SwitchDef("read_faults", "Read faults", "mil", null, 1, 0, null, momentary = true, requestPgn = 65226),
        SwitchDef("stop_arm", "Stop arm", "stoparm", null, 1, 0, null, blocked = true),
        SwitchDef("crossing_arm", "Crossing arm", "crossarm", null, 1, 0, null, blocked = true),
        SwitchDef("entry_door", "Entry door", "door", null, 1, 0, null, blocked = true),
    )
}

/** A Library entry with a name becomes a switch that sends the stored data when on. */
fun learnedSwitch(e: LibEntry, before: ByteArray? = e.offData, da: Int = e.da) = SwitchDef(
    "lib:${e.pgn}:${e.sa}:${e.name}", e.name, "flash", null, 1, 0, null, momentary = e.momentary, learnedFrom = e, offData = before, da = da,
)

private const val REPEAT_US = 1_000_000L
private const val GRACE_US = 1_500_000L
private const val STALE_US = 3_000_000L

/** The phone's switch pack: sends on change, then every second while on; off sends once. */
class SwitchPanel(override val sa: Int, defs: List<SwitchDef>) : EmuSource {
    var defs: List<SwitchDef> = defs; private set

    /** Adds a switch, or replaces the one with the same id (keeping its on/off state). */
    fun upsert(d: SwitchDef) { defs = if (defs.any { it.id == d.id }) defs.map { if (it.id == d.id) d else it } else defs + d }
    fun remove(id: String) { set(id, false, 0); defs = defs.filter { it.id != id }; st.remove(id) }

    override val label = "Switch panel · SA $sa"
    private class St(var on: Boolean, var changedUs: Long, var nextUs: Long?)
    private val st = HashMap<String, St>()

    fun isOn(id: String) = st[id]?.on == true

    /** Mirrors Settings › Connection › Allow diagnostic requests: when off, request switches do nothing. */
    @Volatile var requestsAllowed = true

    fun set(id: String, on: Boolean, nowUs: Long) {
        val d = defs.firstOrNull { it.id == id } ?: return
        if (d.blocked || (d.requestPgn != null && !requestsAllowed)) return
        val s = st.getOrPut(id) { St(false, nowUs, null) }
        if (s.on == on && !d.momentary) return
        s.on = on; s.changedUs = nowUs
        s.nextUs = if (on || d.offData != null || d.tx != null) nowUs else null
        if (!on && d.momentary) s.nextUs = null
    }

    private fun frameFor(d: SwitchDef, on: Boolean, t: Long): Frame? {
        d.requestPgn?.let { p -> return if (on) Frame(t, 59904, 6, sa, 255, byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte())) else null }
        d.learnedFrom?.let { e -> val data = if (on) e.data else d.offData ?: return null; return Frame(t, e.pgn, 6, sa, d.da, data.copyOf()) }
        val tx = d.tx ?: return null
        val data = ByteArray(8) { 0xFF.toByte() }
        tx.write(data, if (on) d.onValue else d.offValue)
        return Frame(t, tx.pgn, 6, sa, 255, data)
    }

    override fun due(fromUs: Long, toUs: Long): List<Frame> {
        val out = ArrayList<Frame>()
        for (d in defs) {
            val s = st[d.id] ?: continue
            while (true) {
                val t = s.nextUs ?: break
                if (t > toUs) break
                frameFor(d, s.on, t)?.let(out::add)
                s.nextUs = when {
                    d.momentary -> { s.on = false; null }
                    s.on -> t + REPEAT_US
                    else -> null
                }
            }
        }
        return out.sortedBy { it.tUs }
    }

    /** What the bus says about each switch. */
    fun readback(model: BusModel, nowUs: Long): Map<String, Readback> = defs.associate { d ->
        val s = st[d.id]
        val on = s?.on == true
        val rb = d.readback
        val value: Int? = rb?.let { (rsa, bits) ->
            val streams = model.streams.values.filter { it.pgn == bits.pgn && (rsa < 0 || it.sa == rsa) && nowUs - it.last <= STALE_US }
            streams.maxByOrNull { it.last }?.let { bits.read(it.data) }
        }
        val settled = s != null && nowUs - s.changedUs >= GRACE_US
        val readOn = value?.let { v -> if (d.readOn != null) v == d.readOn else v != d.offValue && v != (1 shl rb!!.second.len) - 1 }
        val r = when {
            d.blocked -> Readback(value?.let { "read $it" } ?: "watch only", ReadState.LOCKED)
            rb == null -> if (on) Readback("sent", ReadState.ON_OK) else Readback("off", ReadState.OFF)
            readOn == null -> if (on && settled) Readback("no answer", ReadState.MISMATCH) else Readback("no data", ReadState.UNKNOWN)
            readOn == on -> if (on) Readback("confirmed", ReadState.ON_OK) else Readback("off", ReadState.OFF)
            settled || s == null -> Readback(if (on) "not taken" else "still on", ReadState.MISMATCH)
            else -> Readback("waiting", ReadState.UNKNOWN)
        }
        d.id to r
    }
}
