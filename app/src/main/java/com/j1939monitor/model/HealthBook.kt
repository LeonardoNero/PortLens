package com.j1939monitor.model

import com.j1939monitor.bus.Frame

/** One address-claim problem: two NAMEs on one address ("conflict") or a cannot-claim from SA 254 ("lost"). */
class AddressEvent(val tUs: Long, val sa: Int, val kind: String, val nameA: ByteArray?, val nameB: ByteArray?, val after: String)

data class ModuleGaps(val sa: Int, val gaps: Int, val worstJitterMs: Int)

data class HealthState(
    val loadNow: Double, val loadAvg: Double, val loadPeak: Double, val trend: List<Float>,
    val fps: Double, val fpsPeak: Double, val total: Long, val nodes: Int,
    val missed: Int, val transportAborts: Int,
    val conflicts: List<AddressEvent>, val lost: List<AddressEvent>, val gaps: List<ModuleGaps>,
    /** Totals since reset; the lists keep only the last 100. */
    val conflictTotal: Int = conflicts.size, val lostTotal: Int = lost.size,
)

/** Bus health counters fed by every frame. Confine to the bus dispatcher. */
class HealthBook(var gapFactor: Double = 3.0) {
    private class StreamGaps {
        var lastUs = -1L
        val warmup = ArrayList<Long>(WARMUP)
        var learnedUs = 0L
        var gaps = 0
        var worstJitterUs = 0L
    }

    private val streams = mutableMapOf<Pair<Int, Int>, StreamGaps>()
    /** Current holder of each address and when its NAME was last heard there. */
    private class Holder(val name: ByteArray, var lastUs: Long)
    private val holders = mutableMapOf<Int, Holder>()
    /** Last address each NAME claimed, so a cannot-claim (which carries only the NAME) maps back to its address. */
    private val home = mutableMapOf<String, Int>()
    private val lastPair = mutableMapOf<Int, Pair<String, Long>>()
    private fun key(n: ByteArray) = n.joinToString("") { "%02X".format(it) }
    private val _conflicts = ArrayDeque<AddressEvent>()
    private val _lost = ArrayDeque<AddressEvent>()
    var conflictCount = 0; private set
    var lostCount = 0; private set
    var transportAborts = 0; private set
    private val trend = ArrayDeque<Float>()
    private var lastSampleUs = Long.MIN_VALUE
    private var loadSum = 0.0
    private var samples = 0
    var loadPeak = 0.0; private set
    var fpsPeak = 0.0; private set

    /** The last [MAX_EVENTS] of each; [conflictCount] and [lostCount] are the totals since reset. */
    val conflicts: List<AddressEvent> get() = _conflicts
    val lost: List<AddressEvent> get() = _lost

    fun onFrame(f: Frame) {
        when (f.pgn) {
            60928 -> onClaim(f)
            60416 -> if (f.data.isNotEmpty() && (f.data[0].toInt() and 0xFF) == 255) transportAborts++
        }
        // Requests, commands and other messages sent to one address are event-driven, not periodic.
        if (f.pgn in NOT_PERIODIC || (f.isPdu1 && f.da != 255)) return
        val s = streams.getOrPut(f.sa to f.pgn) { StreamGaps() }
        if (s.lastUs >= 0) {
            val dt = f.tUs - s.lastUs
            if (s.learnedUs == 0L) {
                s.warmup += dt
                if (s.warmup.size == WARMUP) s.learnedUs = s.warmup.sorted()[WARMUP / 2].coerceAtLeast(1)
            } else if (dt > gapFactor * s.learnedUs) {
                s.gaps++
            } else {
                s.worstJitterUs = maxOf(s.worstJitterUs, kotlin.math.abs(dt - s.learnedUs))
            }
        }
        s.lastUs = f.tUs
    }

    /** The NAME currently holding [sa], as last claimed. */
    fun holderName(sa: Int): ByteArray? = holders[sa]?.name

    private fun <T> ArrayDeque<T>.push(e: T) { addLast(e); while (size > MAX_EVENTS) removeFirst() }

    /** J1939-81: the lower 64-bit NAME (little-endian on the wire) wins an address. */
    private fun nameValue(n: ByteArray): ULong { var v = 0UL; for (i in 7 downTo 0) v = (v shl 8) or (n.getOrElse(i) { 0 }.toULong() and 0xFFUL); return v }

    private fun onClaim(f: Frame) {
        val n = f.data.copyOf()
        if (f.sa == 254) {
            val sa = home[key(n)] ?: 254
            lostCount++
            _lost.push(AddressEvent(f.tUs, sa, "lost", n, null, "This NAME lost SA $sa and could not claim another address"))
            if (holders[sa]?.name?.contentEquals(n) == true) holders.remove(sa)
            return
        }
        home[key(n)] = f.sa
        val old = holders[f.sa]
        if (old == null || old.name.contentEquals(n) || f.tUs - old.lastUs > RECENT_US) {
            if (old != null && old.name.contentEquals(n)) old.lastUs = f.tUs else holders[f.sa] = Holder(n, f.tUs)
            return
        }
        // Two NAMEs heard on one address within RECENT_US: a real contention.
        val pair = listOf(key(old.name), key(n)).sorted().joinToString("|")
        val prev = lastPair[f.sa]
        lastPair[f.sa] = pair to f.tUs
        val oldWins = nameValue(old.name) < nameValue(n)
        holders[f.sa] = if (oldWins) Holder(old.name, f.tUs) else Holder(n, f.tUs)
        if (prev != null && prev.first == pair && f.tUs - prev.second <= RECENT_US) return
        conflictCount++
        _conflicts.push(AddressEvent(f.tUs, f.sa, "conflict", old.name, n,
            if (oldWins) "Lower NAME wins: the first NAME keeps SA ${f.sa}" else "Lower NAME wins: the second NAME takes SA ${f.sa}"))
    }

    /** Takes one load sample per second of source time; keeps two minutes for the trend line. */
    fun sample(nowUs: Long, loadPct: Double, fps: Double) {
        if (lastSampleUs != Long.MIN_VALUE && nowUs - lastSampleUs < 1_000_000) return
        lastSampleUs = nowUs
        loadSum += loadPct; samples++
        loadPeak = maxOf(loadPeak, loadPct); fpsPeak = maxOf(fpsPeak, fps)
        trend.addLast(loadPct.toFloat()); while (trend.size > TREND) trend.removeFirst()
    }

    val loadAvg: Double get() = if (samples == 0) 0.0 else loadSum / samples
    val trendLine: List<Float> get() = trend.toList()

    /** Gaps so far, plus one for every stream silent longer than a gap right now. */
    private fun gapsOf(s: StreamGaps, nowUs: Long) = s.gaps + if (s.learnedUs > 0 && nowUs - s.lastUs > maxOf(gapFactor * s.learnedUs, SILENT_MIN_US.toDouble())) 1 else 0

    fun missed(nowUs: Long): Int = streams.values.sumOf { gapsOf(it, nowUs) }

    fun gapsByModule(nowUs: Long): List<ModuleGaps> = streams.entries.groupBy { it.key.first }
        .map { (sa, list) -> ModuleGaps(sa, list.sumOf { gapsOf(it.value, nowUs) }, (list.maxOf { it.value.worstJitterUs } / 1000).toInt()) }
        .filter { it.gaps > 0 }.sortedByDescending { it.gaps }

    fun reset() {
        streams.clear(); holders.clear(); home.clear(); lastPair.clear(); _conflicts.clear(); _lost.clear()
        conflictCount = 0; lostCount = 0; transportAborts = 0
        trend.clear(); lastSampleUs = Long.MIN_VALUE; loadSum = 0.0; samples = 0; loadPeak = 0.0; fpsPeak = 0.0
    }

    companion object {
        const val WARMUP = 8; const val TREND = 120; const val MAX_EVENTS = 100
        const val RECENT_US = 10_000_000L
        /** Frames arrive in 50 ms batches, so "silent now" needs at least this long, whatever the rate. */
        const val SILENT_MIN_US = 1_000_000L
        /** Requests, ACK, transport and address claims are not periodic, so they never count as missed. */
        val NOT_PERIODIC = setOf(59904, 59392, 60160, 60416, 60928)
    }
}

fun BusModel.healthSnapshot(nowUs: Long): HealthState {
    val load = busLoadPct(nowUs); val fps = framesPerSec(nowUs)
    health.sample(nowUs, load, fps)
    return HealthState(
        loadNow = load, loadAvg = health.loadAvg, loadPeak = health.loadPeak, trend = health.trendLine,
        fps = fps, fpsPeak = health.fpsPeak, total = total, nodes = addrs.size,
        missed = health.missed(nowUs), transportAborts = health.transportAborts,
        conflicts = health.conflicts.toList(), lost = health.lost.toList(), gaps = health.gapsByModule(nowUs),
        conflictTotal = health.conflictCount, lostTotal = health.lostCount,
    )
}
