package com.j1939monitor.model

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthBookTest {
    private fun f(t: Long, pgn: Int, sa: Int, data: ByteArray = ByteArray(8)) = Frame(t, pgn, 6, sa, 255, data)
    private fun name(id: Int) = ByteArray(8) { if (it == 0) id.toByte() else 0 }

    @Test fun quietBusDecaysToZero() {
        val m = BusModel()
        m.ingest((0 until 100).map { f(it * 10_000L, 61444, 0) })
        val busy = m.healthSnapshot(1_000_000)
        assertTrue(busy.fps > 0 && busy.loadNow > 0)
        val quiet = m.healthSnapshot(60_000_000)
        assertEquals(0.0, quiet.fps, 0.0); assertEquals(0.0, quiet.loadNow, 0.0)
        assertTrue(quiet.loadPeak > 0); assertTrue(!quiet.loadAvg.isNaN())
    }

    @Test fun slowPgnNotMissedInWarmup() {
        val m = BusModel()
        m.ingest((0 until 3).map { f(it * 5_000_000L, 65259, 0) })
        assertEquals(0, m.healthSnapshot(15_000_000).missed)
    }

    @Test fun gapCounted() {
        val m = BusModel()
        val times = (0 until 20).map { it * 100_000L } + (0 until 5).map { 2_400_000L + it * 100_000L }
        m.ingest(times.map { f(it, 61444, 0) })
        val s = m.healthSnapshot(3_000_000)
        assertEquals(1, s.missed)
        val g = s.gaps.single(); assertEquals(0, g.sa); assertEquals(1, g.gaps); assertTrue(g.worstJitterMs < 400)   // the gap itself is not jitter
    }

    @Test fun conflictRecorded() {
        val m = BusModel()
        m.ingest(listOf(f(1_000, 60928, 33, name(1)), f(2_000, 60928, 33, name(1)), f(3_000, 60928, 33, name(2))))
        val c = m.healthSnapshot(4_000).conflicts.single()
        assertEquals(33, c.sa); assertEquals("conflict", c.kind)
        assertArrayEquals(name(1), c.nameA); assertArrayEquals(name(2), c.nameB)
    }

    @Test fun cannotClaimIsLost() {
        val m = BusModel()
        m.ingest(listOf(f(1_000, 60928, 33, name(1)), f(2_000, 60928, 254, name(1))))
        val l = m.healthSnapshot(3_000).lost.single()
        assertEquals(33, l.sa); assertEquals("lost", l.kind)
    }

    @Test fun transportAbortCounted() {
        val m = BusModel()
        m.ingest(listOf(f(1_000, 60416, 0, byteArrayOf(-1, 1, -1, -1, -1, 0xCA.toByte(), 0xFE.toByte(), 0)), f(2_000, 60416, 0, byteArrayOf(16, 20, 0, 3, -1, 0, 0, 0))))
        assertEquals(1, m.healthSnapshot(3_000).transportAborts)
    }

    @Test fun resetClears() {
        val m = BusModel()
        m.ingest(listOf(f(1_000, 60928, 33, name(1)), f(3_000, 60928, 33, name(2))))
        m.health.reset()
        val s = m.healthSnapshot(4_000)
        assertTrue(s.conflicts.isEmpty()); assertEquals(0, s.missed)
    }

    @Test fun tpAndRequestsNotGaps() {
        val m = BusModel()
        val frames = (0 until 20).flatMap { k ->
            val t = k * 1_000_000L
            listOf(f(t, 60416, 0), f(t + 50_000, 60160, 0), f(t + 100_000, 60160, 0), f(t + 150_000, 60160, 0), f(t + 200_000, 59904, 249))
        }
        m.ingest(frames)
        assertEquals(0, m.healthSnapshot(20_000_000).missed)
    }

    @Test fun contentionIsOneConflictLowerNameWins() {
        val m = BusModel()
        m.ingest(listOf(
            f(1_000_000, 60928, 33, name(1)),          // holder
            f(2_000_000, 60928, 33, name(2)),          // intruder, higher NAME
            f(2_250_000, 60928, 33, name(1)),          // holder defends
            f(2_500_000, 60928, 254, name(2)),         // intruder gives up
            f(6_000_000, 60928, 33, name(1)),
        ))
        val s = m.healthSnapshot(7_000_000)
        assertEquals(1, s.conflicts.size); assertTrue(s.conflicts.single().after.contains("first NAME keeps SA 33"))
        val l = s.lost.single(); assertEquals(33, l.sa); assertArrayEquals(name(2), l.nameA)
    }

    @Test fun staleReassignmentNotConflict() {
        val m = BusModel()
        m.ingest(listOf(f(0, 60928, 33, name(1)), f(60_000_000, 60928, 33, name(2))))
        assertTrue(m.healthSnapshot(61_000_000).conflicts.isEmpty())
    }

    @Test fun eventListsCapped() {
        val m = BusModel()
        m.ingest((0 until 150).flatMap { k -> listOf(f(k * 20_000_000L, 60928, 33, name(k * 2 + 1)), f(k * 20_000_000L + 1_000_000, 60928, 33, name(k * 2 + 2))) })
        assertEquals(100, m.health.conflicts.size); assertEquals(150, m.health.conflictCount)
    }

    @Test fun silentModuleCountsAsMissed() {
        val m = BusModel()
        m.ingest((0 until 20).map { f(it * 100_000L, 61444, 0) })
        assertEquals(0, m.healthSnapshot(2_000_000).missed)
        assertEquals(1, m.healthSnapshot(5_000_000).missed)
    }

    @Test fun fastStreamBetweenBatchesNotSilent() {
        val m = BusModel()
        m.ingest((0 until 50).map { f(it * 10_000L, 61442, 3) })
        assertEquals(0, m.healthSnapshot(490_000 + 60_000).missed)   // next 50 ms batch not in yet
    }
}
