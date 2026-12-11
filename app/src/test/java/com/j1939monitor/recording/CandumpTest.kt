package com.j1939monitor.recording

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandumpTest {
    @Test fun parsesLogFormat() {
        val r = Candump.parse(sequenceOf(
            "(1530034568.459934) can0 0CF00400#FF7D7D0000FFFFFF",
            "(1530034568.469934) can0 18FEF100#0102030405060708",
        ))
        assertEquals(2, r.frames.size); assertEquals(0, r.skipped)
        val f = r.frames[0]
        assertEquals(0L, f.tUs); assertEquals(61444, f.pgn); assertEquals(3, f.priority); assertEquals(0, f.sa)
        assertEquals(10_000L, r.frames[1].tUs); assertEquals(65265, r.frames[1].pgn)
    }

    @Test fun parsesPlainFormat() {
        val r = Candump.parse(sequenceOf(
            "  can0  18FEF100   [8]  01 02 03 04 05 06 07 08",
            "  can0  18FEEE00   [8]  5A FF FF FF FF FF FF FF",
        ))
        assertEquals(listOf(0L, 1_000L), r.frames.map { it.tUs })
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8), r.frames[0].data)
    }

    // DM1 with two codes = 10 bytes, sent by BAM from SA 0.
    private val dm1 = byteArrayOf(0x04, 0xFF.toByte(), 0x9A.toByte(), 0x0C, 0x02, 0x01, 0x6E, 0x00, 0x03, 0x01)

    @Test fun bamReassembled() {
        val r = Candump.parse(sequenceOf(
            "(1.000000) can0 18ECFF00#200A0002FFCAFE00",
            "(1.050000) can0 18EBFF00#01" + hex(dm1.copyOfRange(0, 7)),
            "(1.100000) can0 18EBFF00#02" + hex(dm1.copyOfRange(7, 10)) + "FFFFFFFF",
        ))
        val msg = r.frames.filter { it.pgn == 65226 }
        assertEquals(1, msg.size); assertArrayEquals(dm1, msg[0].data); assertEquals(100_000L, msg[0].tUs)
        assertEquals(3, r.frames.count { it.pgn == 60416 || it.pgn == 60160 })
    }

    @Test fun rtsCtsReassembled() {
        val r = Candump.parse(sequenceOf(
            "(1.000000) can0 18EC0003#100A0002FFCAFE00",  // RTS from 3 to 0
            "(1.010000) can0 18EC0300#110201FFFFCAFE00",  // CTS from 0 to 3
            "(1.020000) can0 18EB0003#01" + hex(dm1.copyOfRange(0, 7)),
            "(1.030000) can0 18EB0003#02" + hex(dm1.copyOfRange(7, 10)) + "FFFFFFFF",
        ))
        val msg = r.frames.single { it.pgn == 65226 }
        assertEquals(3, msg.sa); assertEquals(0, msg.da); assertArrayEquals(dm1, msg.data)
    }

    @Test fun incompleteBamDropped() {
        val aborted = Candump.parse(sequenceOf(
            "(1.000000) can0 18ECFF00#200A0002FFCAFE00",
            "(1.050000) can0 18EBFF00#01" + hex(dm1.copyOfRange(0, 7)),
            "(1.060000) can0 18ECFF00#FF03FFFFFFCAFE00",
            "(1.100000) can0 18EBFF00#02" + hex(dm1.copyOfRange(7, 10)) + "FFFFFFFF",
        ))
        assertTrue(aborted.frames.none { it.pgn == 65226 })
        val late = Candump.parse(sequenceOf(
            "(1.000000) can0 18ECFF00#200A0002FFCAFE00",
            "(1.050000) can0 18EBFF00#01" + hex(dm1.copyOfRange(0, 7)),
            "(2.000000) can0 18EBFF00#02" + hex(dm1.copyOfRange(7, 10)) + "FFFFFFFF",
        ))
        assertTrue(late.frames.none { it.pgn == 65226 })
    }

    @Test fun standardIdsSkipped() {
        val r = Candump.parse(sequenceOf("(1.0) can0 123#0102", "(1.1) can0 18FEF100#0102030405060708", "junk"))
        assertEquals(1, r.frames.size); assertEquals(2, r.skipped)
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
}
