package com.j1939monitor.recording

import com.j1939monitor.bus.Frame

/**
 * Rebuilds J1939 transport-protocol messages (BAM and RTS/CTS) from raw CAN frames, the way the RP1210
 * J1939 channel delivers them. TP.CM and TP.DT frames pass through as well; a finished message follows
 * them as one frame carrying the transported PGN, timed at its last packet. Aborted or stalled
 * sessions (more than [TIMEOUT_US] between packets) are dropped.
 */
class TpAssembler {
    private class Session(val pgn: Int, val size: Int, val packets: Int, val da: Int, var lastUs: Long) {
        val buf = ByteArray(packets * 7)
        val got = BooleanArray(packets)
    }

    /** Keyed by (sender, destination); destination 255 for BAM. */
    private val sessions = HashMap<Pair<Int, Int>, Session>()

    fun onFrame(f: Frame): List<Frame> {
        sessions.entries.removeAll { f.tUs - it.value.lastUs > TIMEOUT_US }
        val d = f.data
        when {
            f.pgn == TP_CM && d.size >= 8 -> {
                val pgn = (d[5].toInt() and 0xFF) or ((d[6].toInt() and 0xFF) shl 8) or ((d[7].toInt() and 0xFF) shl 16)
                val size = (d[1].toInt() and 0xFF) or ((d[2].toInt() and 0xFF) shl 8)
                val packets = d[3].toInt() and 0xFF
                when (d[0].toInt() and 0xFF) {
                    BAM, RTS -> if (packets in 1..255 && size in 9..packets * 7) {
                        sessions[f.sa to f.da] = Session(pgn, size, packets, f.da, f.tUs)
                    }
                    ABORT -> { sessions.remove(f.sa to f.da); sessions.remove(f.da to f.sa) }
                }
            }
            f.pgn == TP_DT && d.isNotEmpty() -> {
                val s = sessions[f.sa to f.da] ?: return listOf(f)
                val seq = (d[0].toInt() and 0xFF) - 1
                if (seq !in 0 until s.packets) return listOf(f)
                d.copyInto(s.buf, seq * 7, 1, minOf(8, d.size))
                s.got[seq] = true; s.lastUs = f.tUs
                if (s.got.all { it }) {
                    sessions.remove(f.sa to f.da)
                    return listOf(f, Frame(f.tUs, s.pgn, 6, f.sa, s.da, s.buf.copyOf(s.size)))
                }
            }
        }
        return listOf(f)
    }

    companion object {
        const val TP_CM = 60416
        const val TP_DT = 60160
        const val TIMEOUT_US = 750_000L
        private const val RTS = 16
        private const val BAM = 32
        private const val ABORT = 255
    }
}
