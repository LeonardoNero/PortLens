package com.j1939monitor.sim

import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.parseDm1
import com.j1939monitor.decode.physical
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertTrue(f.none { it.sa == 33 })
        assertTrue(f.any { it.sa == 0 && it.pgn == 65226 && parseDm1(it.data).dtcs.isNotEmpty() })
    }

    @Test fun simulatedSpeedDecodes() {
        val ccvs = simulate(BusProfile.IH_CE_B67, false, 450_000_000, 450_200_000).first { it.pgn == 65265 }
        assertEquals(90.0, physical(SpnTable.pgns.getValue(65265).spns.first { it.spn == 84 }, ccvs.data)!!, 3.0)
    }
}
