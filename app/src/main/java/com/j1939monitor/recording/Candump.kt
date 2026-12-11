package com.j1939monitor.recording

import com.j1939monitor.bus.Frame

/** [t0Us] is the first line's absolute time (0 when the log has none); frames are rebased to it. */
data class Imported(val frames: List<Frame>, val skipped: Int, val t0Us: Long = 0)

/** Reads candump logs (`(sec.usec) can0 ID#DATA` or `can0 ID [n] bytes`). Extended IDs only. */
object Candump {
    private val logLine = Regex("""^\s*\((\d+)\.(\d+)\)\s+\S+\s+([0-9A-Fa-f]+)#([0-9A-Fa-f]*)\s*$""")
    private val plainLine = Regex("""^\s*(?:\(([\d.]+)\)\s+)?\S+\s+([0-9A-Fa-f]+)\s+\[(\d)\]\s*((?:[0-9A-Fa-f]{2}\s*)*)$""")

    fun parse(lines: Sequence<String>): Imported {
        val tp = TpAssembler()
        val out = ArrayList<Frame>()
        var skipped = 0
        var t0: Long? = null
        var lineNo = 0L
        for (line in lines) {
            if (line.isBlank()) continue
            val raw = parseLine(line, lineNo++)
            if (raw == null) { skipped++; continue }
            val (tAbs, id, data) = raw
            val base = t0 ?: tAbs.also { t0 = it }
            out += tp.onFrame(Frame.fromCanId(tAbs - base, id, data))
        }
        return Imported(out, skipped, t0 ?: 0)
    }

    private fun parseLine(line: String, n: Long): Triple<Long, Int, ByteArray>? {
        logLine.matchEntire(line)?.let { m ->
            val (sec, frac, id, hex) = m.destructured
            if (id.length != 8 || hex.length % 2 != 0 || hex.length > 16) return null
            val us = sec.toLong() * 1_000_000 + frac.padEnd(6, '0').take(6).toLong()
            return Triple(us, id.toLong(16).toInt() and 0x1FFFFFFF, bytes(hex))
        }
        plainLine.matchEntire(line)?.let { m ->
            val (ts, id, len, hexSp) = m.destructured
            val hex = hexSp.replace(Regex("\\s"), "")
            if (id.length != 8 || hex.length != len.toInt() * 2) return null
            val us = ts.toDoubleOrNull()?.let { (it * 1_000_000).toLong() } ?: (n * 1_000)
            return Triple(us, id.toLong(16).toInt() and 0x1FFFFFFF, bytes(hex))
        }
        return null
    }

    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
}
