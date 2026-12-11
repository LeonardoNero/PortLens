package com.j1939monitor.model

import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSnapshotTest {
    @Test fun headerValuesFromSimulatedBus() {
        val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 440_000_000, 450_000_000))
        val s = m.snapshot(450_000_000, "Simulated", us = false, showNa = false)
        assertEquals("4DRBUC8N7LB123456", s.vin); assertEquals("IC Bus (International)", s.make)
        assertEquals(listOf(0, 3, 11, 23, 33, 81, 82), s.modules.map { it.sa }); assertEquals(0, s.dtcCount)
    }

    @Test fun usUnitsConvertMinMaxToo() {
        val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 440_000_000, 450_000_000))
        val row = m.snapshot(450_000_000, "", us = true, showNa = false).modules.first { it.sa == 0 }
            .pgns.first { it.pgn == 65262 }.spns.first { it.spn == 110 }
        assertEquals("°F", row.unit); assertTrue(row.min.replace(",", "").toDouble() > 150)
    }

    @Test fun naHiddenUnlessAsked() {
        val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 0, 2_000_000))
        val hidden = m.snapshot(2_000_000, "", false, showNa = false).modules.first { it.sa == 0 }.pgns.first { it.pgn == 65262 }.spns
        val shown = m.snapshot(2_000_000, "", false, showNa = true).modules.first { it.sa == 0 }.pgns.first { it.pgn == 65262 }.spns
        assertTrue(hidden.all { it.available }); assertTrue(shown.size > hidden.size)
    }

    @Test fun faultsCountedInHeader() {
        val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, true, 0, 3_000_000))
        val s = m.snapshot(3_000_000, "", false, false); assertEquals(1, s.dtcCount); assertEquals(setOf("Amber"), s.lamps)
    }

    @Test fun headerValuesAreWholeNumbers() {
        val m = BusModel(); m.ingest(simulate(BusProfile.IH_CE_B67, false, 440_000_000, 450_000_000))
        val s = m.snapshot(450_000_000, "", false, false)
        assertTrue(s.rpm!!.matches(Regex("[0-9,]+ rpm"))); assertTrue(s.speed!!.matches(Regex("[0-9]+ km/h")))
    }

    @Test fun makeFromVinKnowsWmis() {
        assertEquals("Kenworth", makeFromVin("1XKYD49X0LJ123456")); assertEquals(null, makeFromVin("ZZZ123"))
    }

    @Test fun silentModuleCodesLeaveHeader() {
        val m = BusModel()
        m.ingest(listOf(com.j1939monitor.bus.Frame(0, 65226, 6, 0, 255,
            byteArrayOf(0x04, 0xFF.toByte(), 0x9A.toByte(), 0x0C, 0x02, 0x04, 0xFF.toByte(), 0xFF.toByte()))))
        assertEquals(1, m.snapshot(1_000_000, "t", false, false).dtcCount)
        val later = m.snapshot(10_000_000, "t", false, false)
        assertEquals(0, later.dtcCount); assertTrue(later.lamps.isEmpty())
    }
}
