package com.j1939monitor.decode

/** Short human label for one message (port of the Python summary_of), used in the log. */
fun summaryOf(pgn: Int, data: ByteArray, us: Boolean, limit: Int = 4): String {
    when (pgn) {
        65226, 65227 -> {
            val d = parseDm1(data)
            val s = d.dtcs.joinToString("; ") { "SPN ${it.spn} FMI ${it.fmi}" }.ifEmpty { "no active DTCs" }
            return s + if (d.lamps.isNotEmpty()) " [${d.lamps.joinToString(",")}]" else ""
        }
        65259, 65260 -> return decodeAscii(data)
        60928 -> return parseName(data)?.let { "NAME mfr ${it.manufacturer} fn ${it.function} id ${it.identity}" } ?: ""
        59904 -> if (data.size >= 3) {
            val req = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8) or ((data[2].toInt() and 0xFF) shl 16)
            return "request PGN $req ${SpnTable.info(req).first}".trim()
        }
    }
    val def = SpnTable.pgns[pgn] ?: return ""
    val out = mutableListOf<String>()
    for (d in def.spns) {
        val raw = extract(data, d.startBit, d.nbits) ?: continue
        if (rawStatus(raw, d.nbits) != null) continue
        val (v, u) = Units.show(raw * d.scale + d.offset, d.unit, d.scale, us)
        out += "${d.name} $v${if (u.isNotEmpty()) " $u" else ""}"
        if (out.size >= limit) break
    }
    return out.joinToString(" · ")
}
