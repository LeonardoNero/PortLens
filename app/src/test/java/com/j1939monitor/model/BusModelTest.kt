package com.j1939monitor.model

import com.j1939monitor.bus.Frame
import com.j1939monitor.decode.encode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BusModelTest {
    private fun eec1(tUs: Long, rpm: Double) = Frame(tUs, 61444, 3, 0, 255, encode(61444, mapOf(190 to rpm)))

    @Test fun tracksCurrentMinMax() {
        val m = BusModel(); m.ingest(listOf(eec1(0, 700.0), eec1(20_000, 1500.0), eec1(40_000, 900.0)))
        val p = m.params.getValue(0 to 190)
        assertEquals(900.0, p.cur!!, 0.2); assertEquals(700.0, p.min!!, 0.2); assertEquals(1500.0, p.max!!, 0.2)
    }

    @Test fun notAvailableKeepsPreviousMinMax() {
        val m = BusModel(); m.ingest(listOf(eec1(0, 800.0), Frame(20_000, 61444, 3, 0, 255, ByteArray(8) { 0xFF.toByte() })))
        val p = m.params.getValue(0 to 190)
        assertNull(p.cur); assertEquals("n/a", p.status); assertEquals(800.0, p.max!!, 0.2)
    }

    @Test fun ingestsLongMessage() {
        val vin = "4DRBUC8N7LB123456*".toByteArray()
        val m = BusModel(); m.ingest(listOf(Frame(0, 65260, 6, 0, 255, vin)))
        assertEquals("4DRBUC8N7LB123456", m.texts.getValue(0 to 65260))
    }

    @Test fun rateDropsToZeroWhenSilent() {
        val m = BusModel(); m.ingest((0 until 50).map { eec1(it * 20_000L, 700.0) })
        assertEquals(50.0, m.streams.getValue(0 to 61444).rate(1_000_000), 2.0)
        assertEquals(0.0, m.streams.getValue(0 to 61444).rate(4_000_000), 0.0)
    }

    @Test fun marksChangedBytes() {
        val m = BusModel(); m.ingest(listOf(eec1(0, 700.0), eec1(20_000, 800.0)))
        val ch = m.streams.getValue(0 to 61444).changedAtUs
        assertEquals(20_000L, ch[3]); assertEquals(0L, ch[0])
    }

    @Test fun busLoadFromFrameBits() {
        val m = BusModel(250_000); m.ingest((0 until 500).map { eec1(it * 4_000L, 700.0) })
        assertEquals(13.1, m.busLoadPct(2_000_000), 0.3)
    }
}
