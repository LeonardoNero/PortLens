package com.j1939monitor.model

import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceClockTest {
    @Test fun clockKeepsRunningWhenTrafficStops() {
        val c = SourceClock()
        c.onIngest(lastUs = 1_000, nowNanos = 0)
        assertEquals(2_001_000L, c.now(nowNanos = 2_000_000_000))
    }

    @Test fun clockNeverRunsBehindLatestFrame() {
        val c = SourceClock()
        c.onIngest(lastUs = 5_000_000, nowNanos = 10)
        assertEquals(5_000_000L, c.now(nowNanos = 10))
    }

    @Test fun allModulesDecayWhenBusGoesQuiet() {
        val m = BusModel(); val c = SourceClock()
        m.ingest(simulate(BusProfile.IH_CE_B67, false, 0, 10_000_000))
        c.onIngest(m.lastUs, nowNanos = 0)
        val snap = m.snapshot(c.now(nowNanos = 5_000_000_000), "x", us = false, showNa = false)
        snap.modules.forEach { assertEquals("SA ${it.sa}", 0.0, it.msgPerSec, 0.0) }
        assertEquals(0.0, m.framesPerSec(c.now(nowNanos = 5_000_000_000)), 0.0)
    }

    @Test fun emptyBatchDoesNotFreezeClock() {
        val c = SourceClock()
        c.onIngest(lastUs = 1_000, nowNanos = 0)
        c.onIngest(lastUs = 1_000, nowNanos = 1_000_000_000)   // empty batch: no new frames
        assertEquals(2_001_000L, c.now(nowNanos = 2_000_000_000))
    }

    @Test fun clockNeverGoesBackwards() {
        val c = SourceClock()
        c.onIngest(lastUs = 0, nowNanos = 0)
        val a = c.now(nowNanos = 40_000_000)
        c.onIngest(lastUs = 20_000, nowNanos = 40_000_000)
        org.junit.Assert.assertTrue(c.now(nowNanos = 40_000_000) >= a)
    }
}
