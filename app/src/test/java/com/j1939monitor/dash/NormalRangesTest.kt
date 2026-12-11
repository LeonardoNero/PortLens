package com.j1939monitor.dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalRangesTest {
    @Test fun genericWhenEngineUnknown() {
        val r = NormalRanges.lookup(110, "CMMNS*B6.7*73581234*SIM*", null)!!
        assertEquals(80.0, r.low, 0.0); assertEquals(95.0, r.high, 0.0); assertTrue(r.generic)
    }

    @Test fun cumminsX15Specific() {
        val r = NormalRanges.lookup(110, "CMMNS*X15*12345678*", null)!!
        assertEquals(82.0, r.low, 0.0); assertEquals(99.0, r.high, 0.0); assertFalse(r.generic)
    }

    @Test fun isx15NotMistakenForX15() {
        assertEquals(104.0, NormalRanges.lookup(110, "CMMNS*ISX15*1*", null)!!.high, 0.0)
    }

    @Test fun overrideWins() {
        val r = NormalRanges.lookup(110, "CMMNS*X15*1*", 70.0 to 90.0)!!
        assertEquals(70.0, r.low, 0.0); assertEquals("Your setting", r.source)
    }

    @Test fun overrideConvertsToUs() {
        val r = NormalRanges.lookup(110, null, 70.0 to 90.0)!!
        val (lo, hi) = r.toDisplay("°C", us = true)
        assertEquals(158.0, lo, 1e-9); assertEquals(194.0, hi, 1e-9)
    }

    @Test fun noRangeForUnknownSpn() { assertNull(NormalRanges.lookup(1483, null, null)) }

    @Test fun doubleDoubleTapNeedsTwoInWindow() {
        val t = DoubleDoubleTap(1500)
        assertFalse(t.onDoubleTap(0)); assertTrue(t.onDoubleTap(1000)); assertFalse(t.onDoubleTap(1200)); assertFalse(t.onDoubleTap(5000))
    }

    @Test fun toMetricInvertsConvert() {
        assertEquals(90.0, com.j1939monitor.decode.Units.toMetric(194.0, "°C", us = true), 1e-9)
        assertEquals(300.0, com.j1939monitor.decode.Units.toMetric(com.j1939monitor.decode.Units.convert(300.0, "kPa", true), "kPa", true), 1e-9)
        assertEquals(42.0, com.j1939monitor.decode.Units.toMetric(42.0, "%", us = true), 0.0)
    }
}
