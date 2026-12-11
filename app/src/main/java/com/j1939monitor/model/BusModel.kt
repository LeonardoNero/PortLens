package com.j1939monitor.model

import com.j1939monitor.bus.Frame
import com.j1939monitor.decode.Dm1
import com.j1939monitor.decode.J1939Name
import com.j1939monitor.decode.SpnDef
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.decodeAscii
import com.j1939monitor.decode.extract
import com.j1939monitor.decode.parseDm1
import com.j1939monitor.decode.parseName
import com.j1939monitor.decode.rawStatus
import kotlin.math.ceil

/** Timestamps of the last [cap] arrivals; rate as in the Python rate_of. */
class RateWindow(private val cap: Int) {
    private val times = ArrayDeque<Long>(cap)

    fun add(tUs: Long) {
        if (times.size == cap) times.removeFirst()
        times.addLast(tUs)
    }

    fun rate(nowUs: Long): Double {
        if (times.size < 2) return 0.0
        val span = (times.last() - times.first()) / 1e6
        if (span <= 0) return 0.0
        val meanInterval = span / (times.size - 1)
        if ((nowUs - times.last()) / 1e6 > 3 * meanInterval + 2) return 0.0
        return (times.size - 1) / span
    }
}

class AddrStat(val sa: Int, val first: Long) {
    var last = first; internal set
    var count = 0L; internal set
    var name: J1939Name? = null; internal set
    internal val window = RateWindow(200)
    fun rate(nowUs: Long) = window.rate(nowUs)
}

class Stream(val sa: Int, val pgn: Int, val first: Long) {
    var data: ByteArray = ByteArray(0); internal set
    var changedAtUs: LongArray = LongArray(0); internal set
    var count = 0L; internal set
    var last = first; internal set
    var priority = 0; internal set
    val destinations: MutableSet<Int> = mutableSetOf()
    internal val window = RateWindow(50)
    fun rate(nowUs: Long) = window.rate(nowUs)
}

class ParamStat(val def: SpnDef, val sa: Int, val pgn: Int) {
    var cur: Double? = null; internal set
    var min: Double? = null; internal set
    var max: Double? = null; internal set
    /** "n/a" or "error" when the latest raw value was not valid, else null. */
    var status: String? = null; internal set
    var tUs = 0L; internal set
}

/** Everything learned from the bus. Not thread-safe: confine to one dispatcher. */
class BusModel(val baud: Int = 250_000) {
    private val _addrs = sortedMapOf<Int, AddrStat>()
    private val _streams = mutableMapOf<Pair<Int, Int>, Stream>()
    private val _params = mutableMapOf<Pair<Int, Int>, ParamStat>()
    private val _dm1 = mutableMapOf<Int, Dm1>()
    private val _texts = mutableMapOf<Pair<Int, Int>, String>()
    private val recent = ArrayDeque<Pair<Long, Int>>()   // (tUs, bits on the wire) for the last 2 s

    val addrs: Map<Int, AddrStat> get() = _addrs
    val streams: Map<Pair<Int, Int>, Stream> get() = _streams
    val params: Map<Pair<Int, Int>, ParamStat> get() = _params
    val dm1: Map<Int, Dm1> get() = _dm1
    val texts: Map<Pair<Int, Int>, String> get() = _texts
    val faults = FaultBook()
    val log = LogBuffer()
    val health = HealthBook()
    val links = LinkBook()
    val profiler = com.j1939monitor.recording.Profiler()
    var total = 0L; private set
    var lastUs = 0L; private set

    fun ingest(frames: List<Frame>) = frames.forEach(::ingestOne)

    private fun ingestOne(f: Frame) {
        total++
        log.add(f)
        health.onFrame(f)
        links.onFrame(f)
        profiler.onFrame(f)
        lastUs = maxOf(lastUs, f.tUs)
        recent.addLast(f.tUs to frameBits(f.data.size))
        trim(lastUs)

        val a = _addrs.getOrPut(f.sa) { AddrStat(f.sa, f.tUs) }
        a.last = f.tUs; a.count++; a.window.add(f.tUs)
        if (f.pgn == 60928) a.name = parseName(f.data)

        val st = _streams.getOrPut(f.sa to f.pgn) { Stream(f.sa, f.pgn, f.tUs) }
        if (st.data.size != f.data.size) {
            st.changedAtUs = LongArray(f.data.size)
        } else {
            for (i in f.data.indices) if (st.data[i] != f.data[i]) st.changedAtUs[i] = f.tUs
        }
        st.data = f.data; st.count++; st.last = f.tUs; st.priority = f.priority; st.window.add(f.tUs)
        if (f.isPdu1) st.destinations += f.da

        decode(f)
    }

    private fun decode(f: Frame) {
        when (f.pgn) {
            65226 -> { _dm1[f.sa] = parseDm1(f.data); faults.onDm1(f.sa, f.data, f.tUs); return }
            65227 -> { faults.onDm2(f.sa, f.data, f.tUs); return }
            65229 -> { faults.onDm4(f.sa, f.data, f.tUs); return }
            65259, 65260 -> { _texts[f.sa to f.pgn] = decodeAscii(f.data); return }
            65242 -> { _texts[f.sa to f.pgn] = decodeAscii(f.data.copyOfRange(minOf(1, f.data.size), f.data.size)); return }
        }
        val def = SpnTable.pgns[f.pgn] ?: return
        for (d in def.spns) {
            val raw = extract(f.data, d.startBit, d.nbits) ?: continue
            val p = _params.getOrPut(f.sa to d.spn) { ParamStat(d, f.sa, f.pgn) }
            p.tUs = f.tUs
            val status = rawStatus(raw, d.nbits)
            if (status != null) {
                p.status = status; p.cur = null
            } else {
                val v = raw * d.scale + d.offset
                p.status = null; p.cur = v
                p.min = p.min?.let { minOf(it, v) } ?: v
                p.max = p.max?.let { maxOf(it, v) } ?: v
            }
        }
    }

    private fun trim(nowUs: Long) {
        while (recent.isNotEmpty() && nowUs - recent.first().first >= 2_000_000) recent.removeFirst()
    }

    fun framesPerSec(nowUs: Long): Double { trim(nowUs); return recent.size / 2.0 }

    fun busLoadPct(nowUs: Long): Double { trim(nowUs); return recent.sumOf { it.second } / 2.0 / baud * 100 }

    /** Most recent valid value of [spn] from any source address. */
    fun best(spn: Int): ParamStat? =
        _params.values.filter { it.def.spn == spn && it.cur != null }.maxByOrNull { it.tUs }

    /** Collapses the seen range of one value to its current reading. */
    fun resetSeen(sa: Int, spn: Int) {
        _params[sa to spn]?.let { it.min = it.cur; it.max = it.cur }
    }

    fun resetMinMax() {
        _params.values.forEach { it.min = it.cur; it.max = it.cur }
    }

    companion object {
        /** Approximate bits on the wire (29-bit CAN, no stuffing), as in j1939_debugger.py. */
        fun frameBits(n: Int): Int = if (n <= 8) 67 + 8 * n else ((ceil(n / 7.0) + 1) * 131).toInt()
    }
}
