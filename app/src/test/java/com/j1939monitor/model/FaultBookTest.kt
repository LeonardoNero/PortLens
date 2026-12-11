package com.j1939monitor.model

import com.j1939monitor.decode.Dtc
import com.j1939monitor.decode.Fmi
import com.j1939monitor.decode.parseDm4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaultBookTest {
    private val F = 0xFF.toByte()
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private val dm1Amber3226 = b(0x04, 0xFF, 0x9A, 0x0C, 0x02, 0x04, 0xFF, 0xFF)
    private val dm1Clear = b(0x00, 0xFF, 0, 0, 0, 0, 0xFF, 0xFF)

    @Test fun activeCodesAgeOut() {
        val fb = FaultBook(); fb.onDm1(0, dm1Amber3226, 0)
        assertEquals(1, fb.active(4_000_000).size)
        assertTrue(fb.active(6_000_000).isEmpty())
    }

    @Test fun multiCodeDm1() {
        val fb = FaultBook()
        fb.onDm1(0, b(0x04, 0xFF, 0x9A, 0x0C, 0x02, 0x04, 0xB3, 0x0C, 0x00, 0x02, 0x6E, 0x00, 0x03, 0x01), 0)
        assertEquals(listOf(3226, 3251, 110), fb.active(0).map { it.dtc.spn })
    }

    @Test fun clearDm1HasNoCodes() {
        val fb = FaultBook(); fb.onDm1(0, dm1Clear, 0)
        assertTrue(fb.active(0).isEmpty()); assertTrue(fb.lamps(0).isEmpty())
    }

    @Test fun firstSeenKept() {
        val fb = FaultBook(); fb.onDm1(0, dm1Amber3226, 0); fb.onDm1(0, dm1Clear, 5_000_000); fb.onDm1(0, dm1Amber3226, 10_000_000)
        val r = fb.active(10_000_000).single()
        assertEquals(0L, r.firstUs); assertEquals(10_000_000L, r.lastUs)
    }

    @Test fun dm2IsPrevious() {
        val fb = FaultBook(); fb.onDm2(0, dm1Amber3226.copyOf().also { it[0] = 0 }, 0)
        assertTrue(fb.active(0).isEmpty()); assertEquals(3226, fb.previous().single().dtc.spn)
    }

    @Test fun lampsUnion() {
        val fb = FaultBook(); fb.onDm1(0, dm1Amber3226, 0); fb.onDm1(3, b(0x10, 0xFF, 0x6E, 0x00, 0x03, 0x01, 0xFF, 0xFF), 0)
        assertEquals(setOf("Amber", "RedStop"), fb.lamps(0))
    }

    @Test fun dm4FreezeFrame() {
        val data = b(12, 0x9A, 0x0C, 0x02, 0x04, 0x00, 0x3C, 0x20, 0x2C, 0x29, 0x80, 0x00, 0x3E)
        val ff = parseDm4(data, us = false).single()
        assertEquals(Dtc(3226, 2, 4), ff.dtc)
        val m = ff.values.toMap()
        assertEquals("1,412 rpm", m["Engine speed"]); assertEquals("88 °C", m["Coolant temp"])
        assertEquals("41 %", m["Engine load"]); assertEquals("62 km/h", m["Road speed"])
    }

    @Test fun fmiText() {
        assertTrue(Fmi.text(2).contains("erratic")); assertEquals("FMI 40", Fmi.text(40))
    }

    @Test fun firstSeenKeptWhenCountRises() {
        val fb = FaultBook(); fb.onDm1(0, dm1Amber3226, 0); fb.onDm1(0, dm1Clear, 5_000_000)
        fb.onDm1(0, dm1Amber3226.copyOf().also { it[5] = 5 }, 10_000_000)
        val r = fb.active(10_000_000).single()
        assertEquals(5, r.dtc.oc); assertEquals(0L, r.firstUs)
    }
}
