package com.j1939monitor.decode

import kotlin.math.roundToLong

fun extract(data: ByteArray, startBit: Int, nbits: Int): Long? {
    if (startBit + nbits > data.size * 8 || nbits > 63) return null
    var v = 0L
    for (i in 0 until nbits) {
        val bit = startBit + i
        if ((data[bit / 8].toInt() shr (bit % 8)) and 1 == 1) v = v or (1L shl i)
    }
    return v
}

/** J1939 "not available" / "error" ranges; null when the raw value is valid. */
fun rawStatus(raw: Long, nbits: Int): String? {
    if (nbits >= 8) {
        val top = raw ushr (nbits - 8)
        return when {
            top == 0xFFL -> "n/a"
            top == 0xFEL -> "error"
            top > 0xFAL -> "n/a"
            else -> null
        }
    }
    val allOnes = (1L shl nbits) - 1
    return when (raw) {
        allOnes -> "n/a"
        allOnes - 1 -> "error"
        else -> null
    }
}

/** Physical value, or null when the data is too short or the raw value is n/a / error. */
fun physical(def: SpnDef, data: ByteArray): Double? {
    val raw = extract(data, def.startBit, def.nbits) ?: return null
    if (rawStatus(raw, def.nbits) != null) return null
    return raw * def.scale + def.offset
}

data class Dtc(val spn: Int, val fmi: Int, val oc: Int)
data class Dm1(val lamps: Set<String>, val dtcs: List<Dtc>)

private val LAMPS = listOf("MIL" to 6, "RedStop" to 4, "Amber" to 2, "Protect" to 0)

fun parseDm1(data: ByteArray): Dm1 {
    if (data.size < 6) return Dm1(emptySet(), emptyList())
    val lampByte = data[0].toInt() and 0xFF
    val lamps = LAMPS.filter { (_, s) -> (lampByte shr s) and 3 == 1 }.map { it.first }.toSet()
    val dtcs = mutableListOf<Dtc>()
    var i = 2
    while (i + 3 < data.size) {
        val b0 = data[i].toInt() and 0xFF
        val b1 = data[i + 1].toInt() and 0xFF
        val b2 = data[i + 2].toInt() and 0xFF
        val b3 = data[i + 3].toInt() and 0xFF
        i += 4
        if (b0 == 0xFF && b1 == 0xFF && b2 == 0xFF && b3 == 0xFF) continue
        val spn = b0 or (b1 shl 8) or ((b2 and 0xE0) shl 11)
        val fmi = b2 and 0x1F
        if (spn == 0 && fmi == 0) continue
        dtcs += Dtc(spn, fmi, b3 and 0x7F)
    }
    return Dm1(lamps, dtcs)
}

data class J1939Name(val manufacturer: Int, val function: Int, val functionInstance: Int, val identity: Int)

fun parseName(data: ByteArray): J1939Name? {
    if (data.size < 8) return null
    var v = 0L
    for (i in 7 downTo 0) v = (v shl 8) or (data[i].toLong() and 0xFF)
    return J1939Name(
        manufacturer = ((v ushr 21) and 0x7FF).toInt(),
        function = ((v ushr 40) and 0xFF).toInt(),
        functionInstance = ((v ushr 35) and 0x1F).toInt(),
        identity = (v and 0x1FFFFF).toInt(),
    )
}

fun decodeAscii(data: ByteArray): String {
    val parts = String(data, Charsets.ISO_8859_1).split('*').map { it.trim() }.filter { it.isNotEmpty() }
    return if (parts.isEmpty()) "(empty)" else parts.joinToString(" * ")
}

/** Builds a payload from physical SPN values; unlisted bytes stay 0xFF ("not available"). */
fun encode(pgn: Int, values: Map<Int, Double>, length: Int = 8): ByteArray {
    val data = ByteArray(length) { 0xFF.toByte() }
    val defs = SpnTable.pgns[pgn]?.spns?.associateBy { it.spn } ?: return data
    for ((spn, v) in values) {
        val def = defs[spn] ?: continue
        val maxValid = if (def.nbits >= 8) (0xFAL shl (def.nbits - 8)) or ((1L shl (def.nbits - 8)) - 1) else (1L shl def.nbits) - 3
        val raw = ((v - def.offset) / def.scale).roundToLong().coerceIn(0, maxValid)
        for (i in 0 until def.nbits) {
            val bit = def.startBit + i
            if (bit / 8 >= length) break
            val mask = 1 shl (bit % 8)
            val cur = data[bit / 8].toInt()
            data[bit / 8] = (if ((raw shr i) and 1L == 1L) cur or mask else cur and mask.inv()).toByte()
        }
    }
    return data
}

/** Decimal places for a value with this resolution (Python fmt_value). */
fun decimalsFor(scale: Double): Int = when {
    scale >= 1 -> 0
    scale >= 0.1 -> 1
    scale >= 0.01 -> 2
    scale >= 1e-4 -> 3
    else -> 6
}

fun fmtValue(v: Double, scale: Double): String = "%,.${decimalsFor(scale)}f".format(java.util.Locale.US, v)

data class FreezeFrame(val dtc: Dtc, val values: List<Pair<String, String>>)

/**
 * DM4 freeze frames (J1939-73): per record a length byte, the 4-byte DTC, torque mode, boost (2 kPa/bit),
 * engine speed (0.125 rpm/bit, 2 bytes), load (1 %/bit), coolant (1 °C/bit, -40), road speed (1/256 km/h/bit, 2 bytes).
 */
fun parseDm4(data: ByteArray, us: Boolean): List<FreezeFrame> {
    val out = mutableListOf<FreezeFrame>()
    var i = 0
    while (i < data.size) {
        val len = data[i].toInt() and 0xFF
        if (len < 4 || i + 1 + len > data.size) break
        val rec = data.copyOfRange(i + 1, i + 1 + len)
        val dtc = parseDm1(byteArrayOf(0, 0) + rec.copyOfRange(0, 4)).dtcs.firstOrNull()
        if (dtc != null) {
            val vals = mutableListOf<Pair<String, String>>()
            fun add(label: String, startBit: Int, nbits: Int, scale: Double, offset: Double, unit: String) {
                val raw = extract(rec, startBit, nbits) ?: return
                if (rawStatus(raw, nbits) != null) return
                val (v, u) = Units.show(raw * scale + offset, unit, if (scale < 1) 1.0 else scale, us)
                vals += label to "$v $u".trim()
            }
            add("Engine speed", 6 * 8, 16, 0.125, 0.0, "rpm")
            add("Road speed", 10 * 8, 16, 1.0 / 256, 0.0, "km/h")
            add("Coolant temp", 9 * 8, 8, 1.0, -40.0, "°C")
            add("Engine load", 8 * 8, 8, 1.0, 0.0, "%")
            add("Boost", 5 * 8, 8, 2.0, 0.0, "kPa")
            out += FreezeFrame(dtc, vals)
        }
        i += 1 + len
    }
    return out
}
