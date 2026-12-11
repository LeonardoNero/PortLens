package com.j1939monitor.adapter

import com.j1939monitor.bus.Frame

/** One J1939 message as the RP1210 driver delivers it (echo off). */
class RawMessage(val tsUs: Long, val pgn: Int, val priority: Int, val sa: Int, val da: Int, val data: ByteArray)

/** RP1210 J1939 message layouts. */
object Rp1210Codec {
    private const val HEADER = 4 + 3 + 1 + 1 + 1

    /** Receive layout: timestamp (4, big-endian), PGN (3, LSB first), how/priority, SA, DA, data. */
    fun parse(m: ByteArray): RawMessage? {
        if (m.size < HEADER) return null
        fun u(i: Int) = m[i].toInt() and 0xFF
        val ts = (u(0).toLong() shl 24) or (u(1).toLong() shl 16) or (u(2).toLong() shl 8) or u(3).toLong()
        val pgn = u(4) or (u(5) shl 8) or ((u(6) and 0x03) shl 16)
        return RawMessage(ts, pgn, u(7) and 0x07, u(8), u(9), m.copyOfRange(HEADER, m.size))
    }

    /** Splits the bridge's batch buffer: each message is a 2-byte little-endian length, then the message. */
    fun split(buf: ByteArray, n: Int): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        var i = 0
        while (i + 2 <= n) {
            val len = (buf[i].toInt() and 0xFF) or ((buf[i + 1].toInt() and 0xFF) shl 8)
            if (len <= 0 || i + 2 + len > n) break
            out += buf.copyOfRange(i + 2, i + 2 + len)
            i += 2 + len
        }
        return out
    }

    /** Send layout: PGN (3, LSB first; PDU1 low byte 0), how/priority, SA, DA, data. */
    fun encode(pgn: Int, priority: Int, sa: Int, da: Int, data: ByteArray): ByteArray {
        val p = if ((pgn shr 8) and 0xFF < 240) pgn and 0x3FF00 else pgn
        return byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte(), (priority and 0x07).toByte(), sa.toByte(), da.toByte()) + data
    }

    /** RP1210 Protect J1939 Address (command 19): address, NAME (8), block until done (0). */
    fun claim(sa: Int, name: ByteArray): ByteArray = byteArrayOf(sa.toByte()) + name.copyOf(8) + byteArrayOf(0)
}

/** Turns the adapter's 32-bit microsecond timestamps into time since the first message. */
class TimestampUnwrap(private val baseUs: Long = 0) {
    private var first: Long? = null
    private var last = 0L
    private var wraps = 0L

    fun us(raw32: Long): Long {
        val r = raw32 and 0xFFFF_FFFFL
        if (first == null) { first = r; last = r }
        if (r < last && last - r > 0x8000_0000L) wraps++
        last = r
        return baseUs + (wraps shl 32) + r - first!!
    }
}

/** J1939 bits from RP1210_GetHardwareStatus: byte 0 hardware, byte 2 J1939 status. */
data class HwStatus(val located: Boolean, val linkActive: Boolean, val traffic: Boolean, val busOff: Boolean) {
    companion object {
        fun from(b: ByteArray): HwStatus {
            val hw = b.getOrElse(0) { 0 }.toInt()
            val j = b.getOrElse(2) { 0 }.toInt()
            return HwStatus(hw and 0x01 != 0, j and 0x01 != 0, j and 0x02 != 0, j and 0x04 != 0)
        }
    }
}

sealed class TxAction {
    /** Claim [sa] through the driver (RP1210 Protect J1939 Address), so it answers contention for us. */
    class Claim(val sa: Int, val payload: ByteArray) : TxAction()
    class Send(val message: ByteArray) : TxAction()
    class Refuse(val why: String) : TxAction()
}

/** How a frame the app wants on the bus is handed to the RP1210 driver. */
object AdapterTx {
    /** J1939 transport carries at most 1785 bytes. */
    const val MAX_DATA = 1785

    fun plan(f: Frame): TxAction = when {
        f.pgn == 60928 && f.data.size != 8 -> TxAction.Refuse("An address claim needs an 8-byte NAME")
        f.pgn == 60928 -> TxAction.Claim(f.sa, Rp1210Codec.claim(f.sa, f.data))
        f.data.size > MAX_DATA -> TxAction.Refuse("Message is ${f.data.size} bytes; J1939 allows $MAX_DATA")
        else -> TxAction.Send(Rp1210Codec.encode(f.pgn, f.priority, f.sa, f.da, f.data))
    }

    /** RP1210 send returns a negative error code; zero or a positive message id means it was accepted. */
    fun ok(code: Int) = code >= 0
}
