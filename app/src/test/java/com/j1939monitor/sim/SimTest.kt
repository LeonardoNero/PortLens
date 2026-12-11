package com.j1939monitor.sim

import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.parseDm1
import com.j1939monitor.decode.physical
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

class SimTest {
    @Test fun routeStartsParkedAtIdle() {
        val s = Route.at(0.0); assertEquals(0.0, s.speedKmh, 0.0); assertTrue(s.parked); assertTrue(s.rpm in 850.0..950.0)
    }

    @Test fun routeIsOnHighwayAt450() {
        val s = Route.at(450.0); assertEquals(90.0, s.speedKmh, 3.0); assertTrue(s.rpm in 1700.0..2100.0)
    }

    @Test fun routeLoops() { assertEquals(Route.at(123.0).speedKmh, Route.at(723.0).speedKmh, 1e-9) }

    @Test fun coolantWarmsUp() {
        assertTrue(Route.at(0.0).coolantC < 20); assertTrue(Route.at(300.0).coolantC in 84.0..93.0)
    }

    @Test fun eec1Every20ms() {
        val f = simulate(BusProfile.IH_CE_B67, false, 0, 1_000_000).filter { it.pgn == 61444 }
        assertEquals(50, f.size); assertTrue(f.all { it.sa == 0 && it.data.size == 8 })
    }

    @Test fun dtHasNoNoxSensors() {
        val sas = simulate(BusProfile.IH_CE_DT, false, 0, 6_000_000).map { it.sa }.toSet()
        assertEquals(setOf(0, 3, 11, 23, 33), sas)
    }

    @Test fun faultScenarioSilencesBodyController() {
        val f = simulate(BusProfile.IH_CE_B67, true, 205_000_000, 225_000_000)
        assertTrue(f.none { it.sa == 33 && it.pgn != 60928 })   // the one 60928 on SA 33 here is the intruder claiming its address
        assertTrue(f.any { it.sa == 0 && it.pgn == 65226 && parseDm1(it.data).dtcs.isNotEmpty() })
    }

    @Test fun simulatedSpeedDecodes() {
        val ccvs = simulate(BusProfile.IH_CE_B67, false, 450_000_000, 450_200_000).first { it.pgn == 65265 }
        assertEquals(90.0, physical(SpnTable.pgns.getValue(65265).spns.first { it.spn == 84 }, ccvs.data)!!, 3.0)
    }

    @Test fun faultScenarioRaisesHealthEvents() {
        val m = com.j1939monitor.model.BusModel()
        m.ingest(simulate(BusProfile.IH_CE_B67, true, 0, 320_000_000))
        val h = m.health
        assertEquals(1, h.conflicts.size); assertEquals(33, h.conflicts.single().sa)
        assertEquals(1, h.lost.size); assertEquals(33, h.lost.single().sa)
        assertTrue(h.conflicts.single().after.contains("first NAME keeps"))
        assertTrue(h.transportAborts >= 1)
        assertTrue(h.gapsByModule(320_000_000).any { it.sa == 33 })
    }

    @Test fun noFaultsNoEvents() {
        val m = com.j1939monitor.model.BusModel()
        m.ingest(simulate(BusProfile.IH_CE_B67, false, 0, 320_000_000))
        assertTrue(m.health.conflicts.isEmpty() && m.health.lost.isEmpty())
        assertEquals(0, m.health.transportAborts); assertEquals(0, m.health.missed(320_000_000))
    }

    @Test fun simHasDirectedLinks() {
        val m = com.j1939monitor.model.BusModel()
        m.ingest(simulate(BusProfile.IH_CE_B67, false, 0, 60_000_000))
        val l = m.links.links(60_000_000).map { it.from to it.to }.toSet()
        assertTrue(l.toString(), l.containsAll(setOf(23 to 0, 3 to 0)))
        assertEquals(0, m.health.missed(60_000_000))
    }

    @Test fun sentFrameAppearsOnSimBus() = kotlinx.coroutines.runBlocking {
        val sim = SimSource(BusProfile.IH_CE_B67, false)
        val sent = com.j1939monitor.bus.Frame(0, 65280, 6, 249, 255, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        assertTrue(sim.send(sent))
        val got = sim.frames().take(2).toList().flatten()
        val f = got.single { it.pgn == 65280 && it.sa == 249 }
        assertTrue(f.data.contentEquals(sent.data)); assertTrue(f.tUs > 0)
    }

    @Test fun pulledModuleSilent() = kotlinx.coroutines.runBlocking {
        val sim = SimSource(BusProfile.IH_CE_B67, false)
        sim.pull(33)
        val got = sim.frames().take(10).toList().flatten()
        assertTrue(got.isNotEmpty() && got.none { it.sa == 33 })
    }
}
