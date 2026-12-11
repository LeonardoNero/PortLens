package com.j1939monitor.model

import com.j1939monitor.bus.requestFrame
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simAnswer
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaultSnapshotTest {
    private val clock: (Long) -> String = { "t${it / 1_000_000}" }

    @Test fun activeCodeWithDescriptionLampAndFreezeFrame() {
        val m = BusModel()
        m.ingest(simulate(BusProfile.IH_CE_B67, true, 440_000_000, 450_000_000))
        m.ingest(simAnswer(BusProfile.IH_CE_B67, true, requestFrame(65229, 255, 450_000_000), 450_000_000))
        val s = m.faultSnapshot(450_100_000, false, clock)
        assertEquals(setOf("Amber"), s.lamps)
        val card = s.active.single { it.sa == 0 }.codes.single()
        assertEquals(3226, card.spn); assertTrue(card.desc.contains("erratic")); assertEquals("amber", card.lamp)
        assertTrue(card.seen.endsWith("active")); assertEquals("1,412 rpm", card.freeze.toMap()["Engine speed"])
        assertEquals(1, s.activeCount)
    }

    @Test fun previousCodesAfterDm2() {
        val m = BusModel()
        m.ingest(simAnswer(BusProfile.IH_CE_B67, false, requestFrame(65227, 255, 0), 0))
        val s = m.faultSnapshot(100_000, false, clock)
        assertEquals(2, s.previousCount); assertEquals(0, s.activeCount)
        assertEquals(listOf(4364, 3216), s.previous.single().codes.map { it.spn })
    }
}
