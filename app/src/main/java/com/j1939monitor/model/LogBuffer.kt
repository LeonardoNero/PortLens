package com.j1939monitor.model

import com.j1939monitor.bus.Frame
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.summaryOf

/** The last [cap] frames, oldest first. Confine to the bus dispatcher. */
class LogBuffer(val cap: Int = 5000) {
    private val frames = ArrayDeque<Frame>(cap)

    val size: Int get() = frames.size

    fun add(f: Frame) {
        if (frames.size == cap) frames.removeFirst()
        frames.addLast(f)
    }

    /** The newest [limit] frames matching [filter], oldest first. */
    fun snapshot(filter: LogFilter, limit: Int = 300): List<Frame> {
        val out = ArrayList<Frame>(limit)
        for (i in frames.indices.reversed()) {
            val f = frames[i]
            if (filter.match(f.sa, f.da, f.pgn)) { out += f; if (out.size == limit) break }
        }
        out.reverse()
        return out
    }
}

data class LogRow(val t: String, val route: String, val pgn: String, val prio: Int, val hex: String, val summary: String)

fun Frame.toLogRow(startUs: Long, us: Boolean): LogRow = LogRow(
    t = "%.3f".format(java.util.Locale.US, (tUs - startUs) / 1e6),
    route = "$sa→${if (da == 255) "all" else da.toString()}",
    pgn = SpnTable.pgns[pgn]?.acronym ?: pgn.toString(),
    prio = priority,
    hex = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) },
    summary = summaryOf(pgn, data, us),
)
