package com.j1939monitor.adapter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rp1210CodecTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun parsesJ1939Message() {
        // ts 0x00010203 BE, PGN 61444 (F004) LE, priority 3, SA 0, DA 255, 8 data bytes
        val m = b(0x00, 0x01, 0x02, 0x03, 0x04, 0xF0, 0x00, 0x03, 0x00, 0xFF, 1, 2, 3, 4, 5, 6, 7, 8)
        val r = Rp1210Codec.parse(m)!!
        assertEquals(0x00010203L, r.tsUs); assertEquals(61444, r.pgn); assertEquals(3, r.priority)
        assertEquals(0, r.sa); assertEquals(255, r.da); assertArrayEquals(b(1, 2, 3, 4, 5, 6, 7, 8), r.data)
    }

    @Test fun parsesLongTransportMessage() {
        val data = ByteArray(20) { it.toByte() }
        val r = Rp1210Codec.parse(b(0, 0, 0, 9, 0xCA, 0xFE, 0x00, 0x06, 0x00, 0xFF) + data)!!
        assertEquals(65226, r.pgn); assertEquals(20, r.data.size)
    }

    @Test fun tooShortIsNull() = assertNull(Rp1210Codec.parse(b(0, 0, 0, 1, 0, 0)))

    @Test fun priorityIsLowThreeBits() = assertEquals(6, Rp1210Codec.parse(b(0, 0, 0, 1, 0, 0xEA, 0, 0x86, 249, 0, 1, 2, 3))!!.priority)

    @Test fun splitsBatch() {
        val one = b(0, 0, 0, 1, 0x04, 0xF0, 0, 3, 0, 255, 1, 2, 3, 4, 5, 6, 7, 8)
        val buf = ByteArray(100)
        var i = 0
        repeat(2) { buf[i] = one.size.toByte(); buf[i + 1] = 0; one.copyInto(buf, i + 2); i += 2 + one.size }
        val msgs = Rp1210Codec.split(buf, i)
        assertEquals(2, msgs.size); assertArrayEquals(one, msgs[1])
    }

    @Test fun encodesRequest() {
        // Request (59904) for 65259 to DA 0 from SA 249, priority 6
        val m = Rp1210Codec.encode(59904, 6, 249, 0, b(0xEB, 0xFE, 0x00))
        assertArrayEquals(b(0x00, 0xEA, 0x00, 0x06, 249, 0, 0xEB, 0xFE, 0x00), m)
    }

    @Test fun pdu1PgnLowByteCleared() {
        // A PDU1 PGN carries the destination separately; the PGN field's low byte is 0.
        val m = Rp1210Codec.encode(59904 + 5, 6, 249, 5, b(1, 2, 3))
        assertEquals(0x00, m[0].toInt())
    }

    @Test fun claimCommand() =
        assertArrayEquals(b(249, 1, 2, 3, 4, 5, 6, 7, 8, 0), Rp1210Codec.claim(249, b(1, 2, 3, 4, 5, 6, 7, 8)))

    @Test fun timestampUnwraps() {
        val u = TimestampUnwrap()
        assertEquals(0L, u.us(0xFFFF_FF00L))
        assertEquals(0x100L + 0x10, u.us(0x10L))   // wrapped past 2^32
        assertEquals(0x200L, u.us(0x100L))
    }

    @Test fun hardwareStatusBits() {
        val s = HwStatus.from(b(0x01, 0, 0x07, 0))
        assertTrue(s.linkActive); assertTrue(s.traffic); assertTrue(s.busOff)
        assertTrue(!HwStatus.from(b(0x01, 0, 0x01, 0)).busOff)
    }

    @Test fun unwrapStartsAtBase() {
        // Review I8: a new connection continues from the last time, not from zero.
        val u = TimestampUnwrap(5_000_000)
        assertEquals(5_000_000L, u.us(123L)); assertEquals(5_000_100L, u.us(223L))
    }
}
