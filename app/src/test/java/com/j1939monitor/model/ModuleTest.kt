package com.j1939monitor.model

import com.j1939monitor.bus.Frame
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleTest {
    private fun f(t: Long, pgn: Int, sa: Int, da: Int, data: ByteArray = ByteArray(8)) = Frame(t, pgn, 6, sa, da, data)
    private fun name(id: Int) = ByteArray(8) { if (it == 0) id.toByte() else 0 }

    @Test fun directedMessageMakesLink() {
        val m = BusModel(); m.ingest(listOf(f(1_000, 59904, 23, 0, byteArrayOf(0xEC.toByte(), 0xFE.toByte(), 0))))
        val l = m.links.links(2_000).single()
        assertEquals(23, l.from); assertEquals(0, l.to); assertEquals(1, l.count); assertEquals(listOf(59904 to 1), l.pgns)
    }

    @Test fun globalRequestNoLink() {
        val m = BusModel(); m.ingest(listOf(f(1_000, 59904, 23, 255)))
        assertTrue(m.links.links(2_000).isEmpty())
    }

    @Test fun broadcastNoLink() {
        val m = BusModel(); m.ingest(listOf(f(1_000, 61444, 0, 255)))
        assertTrue(m.links.links(2_000).isEmpty())
    }

    @Test fun linkGoesStale() {
        val m = BusModel(); m.ingest(listOf(f(1_000, 0, 3, 0)))
        assertFalse(m.links.links(5_000_000).single().stale)
        assertTrue(m.links.links(12_000_000).single().stale)
    }

    @Test fun moduleCardsFromSim() {
        val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 0, 10_000_000))
        val e = m.moduleSnapshot(10_000_000).single { it.sa == 0 }
        assertTrue("ci=${e.componentId} sw=${e.softwareId} n=${e.nameText}", e.componentId!!.startsWith("CMMNS * B6.7")); assertNotNull(e.softwareId)
        assertNotNull("raw", e.nameRaw); assertTrue("n=${e.nameText}", e.nameText!!.contains("mfr 15")); assertTrue(e.present)
    }

    @Test fun silentModuleMissing() {
        val m = BusModel(); m.ingest(listOf(f(0, 65313, 33, 255), f(1_000_000, 61444, 0, 255), f(4_000_000, 61444, 0, 255)))
        val c = m.moduleSnapshot(4_100_000)
        assertFalse(c.single { it.sa == 33 }.present); assertTrue(c.single { it.sa == 0 }.present)
    }

    @Test fun conflictFlagged() {
        val m = BusModel(); m.ingest(listOf(f(1_000, 60928, 33, 255, name(1)), f(2_000, 60928, 33, 255, name(2))))
        assertTrue(m.moduleSnapshot(3_000).single { it.sa == 33 }.conflict)
    }

    @Test fun appOwnAddressIsNotAModule() {
        val m = BusModel(); m.ingest(listOf(f(0, 59904, 249, 0), f(1_000, 61444, 0, 255)))
        assertTrue(m.moduleSnapshot(5_000_000).none { it.sa == 249 })
        assertEquals(listOf(249 to 0), m.links.links(5_000_000).map { it.from to it.to })
    }
}
