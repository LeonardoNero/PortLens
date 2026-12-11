package com.j1939monitor.dash

import com.j1939monitor.bus.Frame
import com.j1939monitor.decode.encode
import com.j1939monitor.model.BusModel
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashSnapshotTest {
    private fun model(t1: Long = 450_000_000) = BusModel().apply { ingest(simulate(BusProfile.IH_CE_B67, false, t1 - 10_000_000, t1)) }

    @Test fun coolantGaugeHasNormalBandAndSeenTrail() {
        val g = model().dashSnapshot(450_000_000, listOf(GaugeKey(0, 110)), false, emptyMap(), null).single()
        assertEquals("Coolant", g.label); assertEquals("°C", g.unit); assertNotNull(g.fraction); assertTrue(g.generic)
        assertEquals(80f / 120f, g.normal!!.start, 0.001f); assertNotNull(g.seen)
    }

    @Test fun staleGaugeShowsNoValue() {
        val g = model().dashSnapshot(460_000_000, listOf(GaugeKey(0, 110)), false, emptyMap(), null).single()
        assertEquals("–", g.value); assertNull(g.fraction)
    }

    @Test fun fractionClamps() {
        val m = BusModel(); m.ingest(listOf(Frame(0, 65262, 6, 0, 255, encode(65262, mapOf(110 to 180.0)))))
        assertEquals(1f, m.dashSnapshot(0, listOf(GaugeKey(0, 110)), false, emptyMap(), null).single().fraction!!, 0f)
    }

    @Test fun defaultSelectionWhenEmpty() {
        val sel = defaultSelection(model()); assertTrue(sel.size >= 10); assertEquals(GaugeKey(0, 110), sel.first())
    }

    @Test fun sameSpnTwoModules() {
        val rows = model().pickerRows(false).filter { it.key.spn == 84 || it.key.spn == 904 }
        assertTrue(rows.map { it.key.sa }.toSet().containsAll(setOf(0, 11)))
    }

    @Test fun warningPastLowLine() {
        val m = BusModel(); m.ingest(listOf(Frame(0, 65263, 6, 0, 255, encode(65263, mapOf(100 to 60.0)))))
        assertTrue(m.dashSnapshot(0, listOf(GaugeKey(0, 100)), false, emptyMap(), null).single().warning)
    }

    @Test fun resetSeenCollapsesTrail() {
        val m = model(); m.resetSeen(GaugeKey(0, 190))
        val g = m.dashSnapshot(450_000_000, listOf(GaugeKey(0, 190)), false, emptyMap(), null).single()
        assertEquals(g.seen!!.start, g.seen!!.endInclusive, 0.0001f)
    }

    @Test fun keyRoundTrips() { assertEquals(GaugeKey(11, 904), GaugeKey.decode(GaugeKey(11, 904).encode())) }

    @Test fun usUnitsRelabelButKeepFraction() {
        val m = model()
        val metric = m.dashSnapshot(450_000_000, listOf(GaugeKey(0, 110)), false, emptyMap(), null).single()
        val us = m.dashSnapshot(450_000_000, listOf(GaugeKey(0, 110)), true, emptyMap(), null).single()
        assertEquals("°F", us.unit); assertEquals(248.0, us.max, 1e-9); assertEquals(metric.fraction!!, us.fraction!!, 1e-6f)
    }

    @Test fun gaugeValuesUseGaugePrecision() {
        val m = BusModel()
        m.ingest(listOf(
            Frame(0, 65262, 6, 0, 255, encode(65262, mapOf(110 to 85.0, 175 to 97.3))),
            Frame(0, 65271, 6, 0, 255, encode(65271, mapOf(168 to 13.95))),
        ))
        val g = m.dashSnapshot(0, listOf(GaugeKey(0, 175), GaugeKey(0, 168)), true, emptyMap(), null)
        assertEquals("207", g[0].value); assertEquals("14.0", g[1].value)
    }
}
