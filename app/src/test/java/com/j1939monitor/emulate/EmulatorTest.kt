package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame
import com.j1939monitor.playground.Ccvs
import com.j1939monitor.playground.Safety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmulatorTest {
    /** Sends EEC1 every 100 ms, plus TSC1 when [withTsc1]. */
    private class Fake(override val sa: Int = 23, val withTsc1: Boolean = false) : EmuSource {
        override val label = "fake"
        override fun due(fromUs: Long, toUs: Long): List<Frame> = buildList {
            var t = (fromUs / 100_000 + 1) * 100_000
            while (t <= toUs) {
                add(Frame(t, 61444, 3, sa, 255, ByteArray(8)))
                if (withTsc1) add(Frame(t, 0, 3, sa, 0, ByteArray(8)))
                t += 100_000
            }
        }
    }

    private val parked = Ccvs(0.0, true)
    private fun nameOf(v: Long) = ByteArray(8) { (v ushr (8 * it)).toByte() }
    private fun running(e: Emulator): Emulator { e.start(0); e.tick(CLAIM_WAIT_US + 10_000, true, false, parked); return e }

    @Test fun claimsBeforeSending() {
        val e = Emulator(Fake(), Safety())
        val c = e.start(0)
        assertEquals(1, c.size); assertEquals(60928, c[0].pgn); assertEquals(23, c[0].sa)
        assertTrue(c[0].data.contentEquals(TOOL_NAME))
        assertTrue(e.tick(100_000, true, false, parked).isEmpty())
        assertTrue(e.state is EmuState.Claiming)
    }

    @Test fun runsAfterClaimWindow() {
        val e = Emulator(Fake(), Safety()); e.start(0)
        e.tick(100_000, true, false, parked)
        val out = e.tick(400_000, true, false, parked)
        assertTrue(e.state is EmuState.Running)
        assertTrue(out.isNotEmpty() && out.all { it.pgn == 61444 && it.sa == 23 })
    }

    @Test fun backsOffOnLowerName() {
        val e = Emulator(Fake(), Safety()); e.start(0)
        e.onBus(Frame(50_000, 60928, 6, 23, 255, nameOf(1)))
        assertTrue(e.tick(300_000, true, false, parked).isEmpty())
        val s = e.state; assertTrue("$s", s is EmuState.Stopped && s.reason.contains("claimed by another module"))
    }

    @Test fun backsOffOnTrafficDuringClaim() {
        val e = Emulator(Fake(), Safety()); e.start(0)
        e.onBus(Frame(80_000, 65265, 6, 23, 255, ByteArray(8)))
        e.tick(300_000, true, false, parked)
        assertTrue(e.state is EmuState.Stopped)
    }

    @Test fun ourOwnClaimEchoIsIgnored() {
        val e = Emulator(Fake(), Safety()); val c = e.start(0)
        e.onBus(Frame(60_000, 60928, 6, 23, 255, c[0].data))
        e.tick(300_000, true, false, parked)
        assertTrue(e.state is EmuState.Running)
    }

    @Test fun anyCompetingClaimStops() {
        // Review I3: real on-highway NAMEs are higher than ours; we must still back off, never defend.
        val e = Emulator(Fake(), Safety()); e.start(0)
        e.onBus(Frame(50_000, 60928, 6, 23, 255, nameOf(-1L)))
        assertTrue(e.tick(60_000, true, false, parked).isEmpty())
        assertTrue(e.state is EmuState.Stopped)
        val r = running(Emulator(Fake(), Safety()))
        r.onBus(Frame(1_000_000, 60928, 6, 23, 255, nameOf(-1L)))
        assertTrue(r.tick(1_050_000, true, false, parked).isEmpty())
        assertTrue(r.state is EmuState.Stopped)
    }

    @Test fun recentlyHeardAddress() {
        val m = com.j1939monitor.model.BusModel()
        m.ingest(listOf(Frame(1_000_000, 65280, 6, 33, 255, ByteArray(8))))
        assertTrue(m.recentlyHeard(33, 3_500_000))
        assertTrue(!m.recentlyHeard(33, 5_000_000))
        assertTrue(!m.recentlyHeard(34, 1_100_000))
    }

    @Test fun stopsOnInterlock() {
        val e = running(Emulator(Fake(), Safety()))
        assertTrue(e.tick(1_000_000, true, false, Ccvs(8.0, true)).isEmpty())
        val s = e.state; assertTrue("$s", s is EmuState.Stopped && s.reason.contains("moving"))
        assertTrue(e.tick(2_000_000, true, false, parked).isEmpty())
    }

    @Test fun stopsWhenDisarmedOrReplaying() {
        val a = running(Emulator(Fake(), Safety()))
        a.tick(1_000_000, false, false, parked); assertTrue(a.state is EmuState.Stopped)
        val b = running(Emulator(Fake(), Safety()))
        b.tick(1_000_000, true, true, parked); assertTrue(b.state is EmuState.Stopped)
    }

    @Test fun blockedFramesDropped() {
        val e = running(Emulator(Fake(withTsc1 = true), Safety()))
        val out = e.tick(1_000_000, true, false, parked)
        assertTrue(out.isNotEmpty() && out.none { it.pgn == 0 })
        val s = e.state as EmuState.Running
        assertTrue(s.dropped > 0); assertTrue(s.sent >= out.size)
    }

    @Test fun conflictWhileRunningStops() {
        val e = running(Emulator(Fake(), Safety()))
        e.onBus(Frame(600_000, 60928, 6, 23, 255, nameOf(1)))
        assertTrue(e.tick(700_000, true, false, parked).isEmpty())
        assertTrue(e.state is EmuState.Stopped)
    }

    @Test fun nameOrdering() {
        assertTrue(nameLess(nameOf(1), nameOf(2)))
        assertTrue(nameLess(nameOf(0x7FFFFFFFFFFFFFFF), nameOf(-1L)))   // unsigned compare
    }

    @Test fun safetyChangesApplyMidRun() {
        var safety = Safety(needParkBrake = false)
        val e = Emulator(Fake(), { safety }); e.start(0); e.tick(CLAIM_WAIT_US + 10_000, true, false, parked)
        safety = safety.copy(needParkBrake = true)
        assertTrue(e.tick(1_000_000, true, false, com.j1939monitor.playground.Ccvs(0.0, false)).isEmpty())
        assertTrue(e.state is EmuState.Stopped)
    }
}
