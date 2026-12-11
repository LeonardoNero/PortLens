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
    private val names = mutableMapOf<Int, ByteArray>()
    /** Last address each NAME claimed, so a cannot-claim (which carries only the NAME) maps back to its address. */
    private val home = mutableMapOf<String, Int>()
    private fun key(n: ByteArray) = n.joinToString("") { "%02X".format(it) }
    private val _conflicts = mutableListOf<AddressEvent>()
    private val _lost = mutableListOf<AddressEvent>()
    var transportAborts = 0; private set
    private val trend = ArrayDeque<Float>()
    private var lastSampleUs = Long.MIN_VALUE
    private var loadSum = 0.0
    private var samples = 0
    var loadPeak = 0.0; private set
    var fpsPeak = 0.0; private set

    val conflicts: List<AddressEvent> get() = _conflicts
    val lost: List<AddressEvent> get() = _lost

    fun onFrame(f: Frame) {
        val s = streams.getOrPut(f.sa to f.pgn) { StreamGaps() }
        if (s.lastUs >= 0) {
            val dt = f.tUs - s.lastUs
            if (s.learnedUs == 0L) {
                s.warmup += dt
                if (s.warmup.size == WARMUP) s.learnedUs = s.warmup.sorted()[WARMUP / 2].coerceAtLeast(1)
            } else {
                if (dt > gapFactor * s.learnedUs) s.gaps++
                s.worstJitterUs = maxOf(s.worstJitterUs, kotlin.math.abs(dt - s.learnedUs))
            }
        }
        s.lastUs = f.tUs
        when (f.pgn) {
            60928 -> onClaim(f)
            60416 -> if (f.data.isNotEmpty() && (f.data[0].toInt() and 0xFF) == 255) transportAborts++
        }
    }

    private fun onClaim(f: Frame) {
        if (f.sa == 254) {
            val sa = home[key(f.data)] ?: 254
            _lost += AddressEvent(f.tUs, sa, "lost", f.data.copyOf(), null, "Module could not claim an address and went silent on SA $sa")
            if (sa != 254) names.remove(sa)
            return
        }
        val old = names[f.sa]
        if (old != null && !old.contentEquals(f.data)) {
            _conflicts += AddressEvent(f.tUs, f.sa, "conflict", old, f.data.copyOf(), "The second NAME now holds SA ${f.sa}")
        }
        names[f.sa] = f.data.copyOf()
        home[key(f.data)] = f.sa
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

    fun missed(): Int = streams.values.sumOf { it.gaps }

    fun gapsByModule(): List<ModuleGaps> = streams.entries.groupBy { it.key.first }
        .map { (sa, list) -> ModuleGaps(sa, list.sumOf { it.value.gaps }, (list.maxOf { it.value.worstJitterUs } / 1000).toInt()) }
        .filter { it.gaps > 0 }.sortedByDescending { it.gaps }

    fun reset() {
        streams.clear(); names.clear(); home.clear(); _conflicts.clear(); _lost.clear(); transportAborts = 0
        trend.clear(); lastSampleUs = Long.MIN_VALUE; loadSum = 0.0; samples = 0; loadPeak = 0.0; fpsPeak = 0.0
    }

    companion object { const val WARMUP = 8; const val TREND = 120 }
}

fun BusModel.healthSnapshot(nowUs: Long): HealthState {
    val load = busLoadPct(nowUs); val fps = framesPerSec(nowUs)
    health.sample(nowUs, load, fps)
    return HealthState(
        loadNow = load, loadAvg = health.loadAvg, loadPeak = health.loadPeak, trend = health.trendLine,
        fps = fps, fpsPeak = health.fpsPeak, total = total, nodes = addrs.size,
        missed = health.missed(), transportAborts = health.transportAborts,
        conflicts = health.conflicts.toList(), lost = health.lost.toList(), gaps = health.gapsByModule(),
    )
}
