package com.j1939monitor.model

import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.requestFrame
import com.j1939monitor.decode.summaryOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogTest {
    private fun f(t: Long, pgn: Int, sa: Int, da: Int = 255) = Frame(t, pgn, 6, sa, da, ByteArray(8))

    @Test fun filterBareNumberIsSaOrPgn() {
        assertEquals(mapOf("sa" to setOf(23)), parseFilter("23").inc)
        assertEquals(mapOf("pgn" to setOf(61444)), parseFilter("61444").inc)
    }

    @Test fun filterAcronym() { assertEquals(mapOf("pgn" to setOf(61444)), parseFilter("pgn=EEC1").inc) }

    @Test fun filterHex() { assertEquals(mapOf("pgn" to setOf(61444)), parseFilter("0xF004").inc) }

    @Test fun filterNegation() {
        val flt = parseFilter("!pgn=EEC1")
        assertFalse(flt.match(0, 255, 61444)); assertTrue(flt.match(0, 255, 65262))
    }

    @Test fun filterOrWithinAndAcross() {
        val flt = parseFilter("sa=0,3 pgn=EEC1")
        assertTrue(flt.match(3, 255, 61444)); assertFalse(flt.match(11, 255, 61444)); assertFalse(flt.match(0, 255, 65262))
        assertEquals(listOf("sa=0,3", "pgn=EEC1"), flt.terms)
    }

    @Test fun badFilterKeepsError() {
        val e = runCatching { parseFilter("foo=1") }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException && e.message!!.contains("unknown field"))
        assertTrue(runCatching { parseFilter("sa=zz") }.exceptionOrNull()!!.message!!.contains("can't read"))
    }

    @Test fun bufferIsCapped() {
        val b = LogBuffer(5000)
        repeat(6000) { b.add(f(it.toLong(), 61444, 0)) }
        assertEquals(5000, b.size)
        val snap = b.snapshot(LogFilter.NONE, 300)
        assertEquals(300, snap.size); assertEquals(5999L, snap.last().tUs)
    }

    @Test fun snapshotFilters() {
        val b = LogBuffer(100)
        b.add(f(1, 61444, 0)); b.add(f(2, 65262, 0)); b.add(f(3, 61444, 3))
        assertEquals(listOf(1L, 3L), b.snapshot(parseFilter("pgn=EEC1")).map { it.tUs })
    }

    @Test fun summaryDm1AndRequest() {
        val dm1 = byteArrayOf(0x04, 0xFF.toByte(), 0x9A.toByte(), 0x0C, 0x02, 0x04, 0xFF.toByte(), 0xFF.toByte())
        assertEquals("SPN 3226 FMI 2 [Amber]", summaryOf(65226, dm1, false))
        assertTrue(summaryOf(59904, requestFrame(65227, 0, 0).data, false).startsWith("request PGN 65227"))
    }

    @Test fun logRowShowsRoute() {
        val r = requestFrame(65227, 0, 1_500_000).toLogRow(startUs = 0, us = false)
        assertEquals("1.500", r.t); assertEquals("249→0", r.route)
    }
}
