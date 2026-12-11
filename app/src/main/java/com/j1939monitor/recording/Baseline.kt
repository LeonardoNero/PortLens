package com.j1939monitor.recording

import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.TOOL_SA
import com.j1939monitor.decode.SpnDef
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.physical
import com.j1939monitor.model.BusModel
import com.j1939monitor.model.HealthBook
import kotlin.math.abs

/** What a known-good bus looks like: who talks, how often, and typical values when stopped and moving. */
class Baseline(
    val name: String,
    val modules: Set<Int>,
    /** (sa, pgn) to median interval in µs. */
    val streams: Map<Pair<Int, Int>, Long>,
    /** (sa, spn, moving) to median value. */
    val values: Map<Triple<Int, Int, Boolean>, Double>,
    val firstUs: Long = 0,
) {
    companion object {
        fun from(name: String, frames: List<Frame>): Baseline = Profiler().apply { frames.forEach(::onFrame) }.toBaseline(name)

        /** Builds the baseline straight from a recording file, without loading every frame. */
        fun fromFile(name: String, file: java.io.File): Baseline {
            val p = Profiler(); RecordingFile.scan(file, p::onFrame); return p.toBaseline(name)
        }
    }
}

data class RateChange(val sa: Int, val pgn: Int, val baseUs: Long, val liveUs: Long)
data class ValueShift(val sa: Int, val spn: Int, val name: String, val unit: String, val moving: Boolean, val base: Double, val live: Double)

data class BaselineDiff(
    val missingModules: List<Int>, val newModules: List<Int>,
    val missingPgns: List<Pair<Int, Int>>, val newPgns: List<Pair<Int, Int>>,
    val rateChanges: List<RateChange>, val valueShifts: List<ValueShift>,
) {
    val total get() = missingModules.size + newModules.size + missingPgns.size + newPgns.size + rateChanges.size + valueShifts.size
}

/** Learns the shape of a bus as frames arrive. Used for baselines and, inside BusModel, for the live side. */
class Profiler {
    private val modules = sortedSetOf<Int>()
    private class Iv(var last: Long) { val gaps = Samples() }
    private val streams = HashMap<Pair<Int, Int>, Iv>()
    private val values = HashMap<Triple<Int, Int, Boolean>, Samples>()
    private var moving = false
    var firstUs: Long? = null; private set

    fun onFrame(f: Frame) {
        if (firstUs == null) firstUs = f.tUs
        if (f.sa == 254 || f.sa == TOOL_SA) return
        modules += f.sa
        if (f.pgn !in HealthBook.NOT_PERIODIC && !(f.isPdu1 && f.da != 255)) {
            val iv = streams[f.sa to f.pgn]
            if (iv == null) streams[f.sa to f.pgn] = Iv(f.tUs) else { iv.gaps.add((f.tUs - iv.last).toDouble()); iv.last = f.tUs }
        }
        val def = SpnTable.pgns[f.pgn] ?: return
        if (f.pgn == 65265) def.spns.firstOrNull { it.spn == 84 }?.let { s -> physical(s, f.data)?.let { moving = it >= 1.0 } }
        for (s in def.spns) {
            if (s.unit.isEmpty()) continue   // switch states, not measurements
            val v = physical(s, f.data) ?: continue
            values.getOrPut(Triple(f.sa, s.spn, moving)) { Samples() }.add(v)
        }
    }

    fun toBaseline(name: String) = Baseline(
        name, modules.toSet(),
        streams.filterValues { it.gaps.size >= 2 }.mapValues { it.value.gaps.median().toLong() },
        values.mapValues { it.value.median() },
        firstUs ?: 0,
    )

    /** Keeps the last [cap] samples; enough for a stable median. */
    private class Samples(private val cap: Int = 2000) {
        private val buf = DoubleArray(cap); private var n = 0; private var next = 0
        val size get() = n
        fun add(v: Double) { buf[next] = v; next = (next + 1) % cap; if (n < cap) n++ }
        fun median(): Double { val s = buf.copyOf(n).sorted(); return if (n == 0) 0.0 else s[n / 2] }
    }
}

private val defs: Map<Int, SpnDef> by lazy { SpnTable.pgns.values.flatMap { it.spns }.associateBy { it.spn } }

/** Differences between the running bus and [b]. A baseline stream counts as missing once the live side has run 3 of its intervals (at least 5 s). */
fun BusModel.diff(b: Baseline, nowUs: Long): BaselineDiff {
    val l = profiler.toBaseline("live")
    val ranUs = nowUs - (profiler.firstUs ?: nowUs)
    val missingModules = (b.modules - l.modules).filter { ranUs > 5_000_000 }.sorted()
    val newModules = (l.modules - b.modules).sorted()
    val seen = streams.keys
    val missingPgns = b.streams.filter { (k, iv) -> k.first !in missingModules && k !in seen && ranUs > maxOf(3 * iv, 5_000_000) }.keys.sortedWith(compareBy({ it.first }, { it.second }))
    val newPgns = l.streams.keys.filter { it !in b.streams && it.first !in newModules }.sortedWith(compareBy({ it.first }, { it.second }))
    val rates = b.streams.mapNotNull { (k, base) ->
        val live = l.streams[k] ?: return@mapNotNull null
        if (abs(live - base) > 0.25 * base && abs(live - base) > 20_000) RateChange(k.first, k.second, base, live) else null
    }
    val shifts = b.values.mapNotNull { (k, base) ->
        val live = l.values[k] ?: return@mapNotNull null
        val def = defs[k.second] ?: return@mapNotNull null
        if (abs(live - base) > 0.10 * abs(base) && abs(live - base) > 5 * def.scale) ValueShift(k.first, k.second, def.name, def.unit, k.third, base, live) else null
    }
    return BaselineDiff(missingModules, newModules, missingPgns, newPgns, rates, shifts)
}
