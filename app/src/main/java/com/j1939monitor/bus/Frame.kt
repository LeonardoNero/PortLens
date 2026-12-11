package com.j1939monitor.bus

/**
 * One J1939 message as delivered by the RP1210 J1939 channel or the simulator.
 * [data] may be longer than 8 bytes: the driver reassembles transport-protocol messages (up to 1785 bytes).
 */
class Frame(
    val tUs: Long,
    val pgn: Int,
    val priority: Int,
    val sa: Int,
    val da: Int,
    val data: ByteArray,
) {
    /** PDU1 (PF < 240): the message is addressed to [da]. */
    val isPdu1: Boolean get() = (pgn shr 8 and 0xFF) < 240

    override fun equals(other: Any?): Boolean =
        other is Frame && tUs == other.tUs && pgn == other.pgn && priority == other.priority &&
            sa == other.sa && da == other.da && data.contentEquals(other.data)

    override fun hashCode(): Int =
        listOf(tUs, pgn, priority, sa, da).hashCode() * 31 + data.contentHashCode()

    override fun toString(): String =
        "Frame(t=$tUs, pgn=$pgn, p=$priority, sa=$sa, da=$da, ${data.joinToString(" ") { "%02X".format(it) }})"

    companion object {
        fun fromCanId(tUs: Long, id: Int, data: ByteArray): Frame {
            val priority = (id ushr 26) and 7
            val pf = (id ushr 16) and 0xFF
            val ps = (id ushr 8) and 0xFF
            val sa = id and 0xFF
            val dpPf = (id ushr 16) and 0x3FF
            return if (pf < 240) Frame(tUs, dpPf shl 8, priority, sa, ps, data)
            else Frame(tUs, (dpPf shl 8) or ps, priority, sa, 255, data)
        }
    }
}
