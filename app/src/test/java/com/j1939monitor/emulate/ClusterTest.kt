package com.j1939monitor.emulate

import com.j1939monitor.model.BusModel
import com.j1939monitor.model.faultSnapshot
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClusterTest {
    private val clock: (Long) -> String = { "t" }

    private fun simAt(fromS: Int, toS: Int, faults: Boolean = false) = BusModel().apply {
        ingest(simulate(BusProfile.IH_CE_B67, faults, fromS * 1_000_000L, toS * 1_000_000L))
    }

    @Test fun readsGaugesFromBus() {
        val m = simAt(0, 10)
        val v = m.cluster(10_000_000, m.faultSnapshot(10_000_000, false, clock), false)
        assertNotNull(v.speed.value); assertNotNull(v.rpm.value)
        assertTrue(v.rpm.value!! > 400)
        assertTrue(v.tiles.any { it.label == "Coolant" && it.text != "—" })
    }

    @Test fun missingShowsDash() {
        val m = BusModel()
        val v = m.cluster(1_000_000, m.faultSnapshot(1_000_000, false, clock), false)
        assertNull(v.speed.value); assertNull(v.rpm.value)
        assertTrue(v.tiles.all { it.text == "—" })
        assertTrue(v.lamps.none { it.on })
        assertTrue(v.alerts.isEmpty()); assertNull(v.odometer)
    }

    @Test fun dm1MakesAlert() {
        val m = simAt(440, 450, faults = true)
        val v = m.cluster(450_000_000, m.faultSnapshot(450_000_000, false, clock), false)
        assertTrue(v.alerts.any { it.bind == "faults" && it.text.contains("NOx") })
        assertTrue(v.lamps.single { it.icon == "warn" }.on)
    }

    @Test fun usUnits() {
        val m = simAt(0, 10)
        val metric = m.cluster(10_000_000, m.faultSnapshot(10_000_000, false, clock), false)
        val us = m.cluster(10_000_000, m.faultSnapshot(10_000_000, true, clock), true)
        assertEquals("mph", us.speedUnit); assertEquals("km/h", metric.speedUnit)
        assertTrue(us.tiles.single { it.label == "Coolant" }.text.endsWith("°F"))
        assertTrue(us.speed.max < metric.speed.max)
    }

    @Test fun sootAlertAtEighty() {
        val m = BusModel()
        m.ingest(listOf(com.j1939monitor.bus.Frame(1_000_000, 64891, 6, 0, 255, byteArrayOf(85, -1, -1, -1, -1, -1, -1, -1))))
        val v = m.cluster(1_100_000, m.faultSnapshot(1_100_000, false, clock), false)
        assertTrue(v.alerts.any { it.title.contains("DPF") })
    }
}
