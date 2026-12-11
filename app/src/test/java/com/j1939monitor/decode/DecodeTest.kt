package com.j1939monitor.decode

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecodeTest {
    @Test fun fromCanIdSplitsPdu1AndPdu2() {
        val eec1 = Frame.fromCanId(0, 0x0CF00400, ByteArray(8))
        assertEquals(61444, eec1.pgn); assertEquals(3, eec1.priority); assertEquals(0, eec1.sa); assertEquals(255, eec1.da)
        val rq = Frame.fromCanId(0, 0x18EA00F9, ByteArray(3))
        assertEquals(59904, rq.pgn); assertEquals(0, rq.da); assertEquals(249, rq.sa); assertTrue(rq.isPdu1)
    }

    @Test fun engineSpeedDecodes() {
        val d = byteArrayOf(0xF0.toByte(), 125, 140.toByte(), 0x80.toByte(), 0x25, 0, 0xFF.toByte(), 0xFF.toByte())
        val rpm = SpnTable.pgns.getValue(61444).spns.first { it.spn == 190 }
        assertEquals(1200.0, physical(rpm, d)!!, 0.01)
    }

    @Test fun rawStatusFlagsNotAvailableAndError() {
        assertEquals("n/a", rawStatus(0xFFFF, 16)); assertEquals("error", rawStatus(0xFE00, 16))
        assertEquals("n/a", rawStatus(0x3, 2)); assertEquals("error", rawStatus(0x2, 2)); assertNull(rawStatus(0x1F40, 16))
    }

    @Test fun dm1ParsesLampsAndCodes() {
        val dm1 = parseDm1(byteArrayOf(0x04, 0xFF.toByte(), 0x9A.toByte(), 0x0C, 0x02, 0x04, 0xFF.toByte(), 0xFF.toByte()))
        assertEquals(setOf("Amber"), dm1.lamps); assertEquals(listOf(Dtc(3226, 2, 4)), dm1.dtcs)
    }

    @Test fun encodeRoundTrips() {
        val d = encode(65262, mapOf(110 to 88.0, 175 to 101.5))
        val defs = SpnTable.pgns.getValue(65262).spns.associateBy { it.spn }
        assertEquals(88.0, physical(defs.getValue(110), d)!!, 0.5); assertEquals(101.5, physical(defs.getValue(175), d)!!, 0.05)
        assertEquals(0xFF.toByte(), d[1])
    }

    @Test fun usUnitsConvert() {
        assertEquals("190" to "°F", Units.show(88.0, "°C", 1.0, true))
        assertEquals("62.137" to "mph", Units.show(100.0, "km/h", 1.0 / 256, true))
    }
}
