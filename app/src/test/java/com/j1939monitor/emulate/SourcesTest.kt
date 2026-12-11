package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame
import com.j1939monitor.recording.Recording
import com.j1939monitor.sim.BusProfile
import com.j1939monitor.sim.simulate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourcesTest {
    private fun f(t: Long, pgn: Int, sa: Int, v: Int) = Frame(t, pgn, 6, sa, 255, byteArrayOf(v.toByte(), 0, 0, 0, 0, 0, 0, 0))

    /** SA 23: PGN 65280 every 100 ms (values 0..9), PGN 65281 once a second, plus a claim; SA 0 noise. */
    private val rec = Recording(0, "test", buildList {
        for (i in 0 until 10) add(f(1_000_000 + i * 100_000L, 65280, 23, i))
        add(f(1_050_000, 65281, 23, 42))
        add(Frame(1_020_000, 60928, 6, 23, 255, ByteArray(8)))
        add(f(1_030_000, 61444, 0, 1))
    }.sortedBy { it.tUs }, emptyList())

    @Test fun recordingKeepsRates() {
        val e = RecordingEmu(rec, 23)
        val out = e.due(5_000_000, 6_000_000)
        assertEquals(10, out.count { it.pgn == 65280 }); assertEquals(1, out.count { it.pgn == 65281 })
        assertTrue(out.all { it.sa == 23 })
    }

    @Test fun recordingLoops() {
        val e = RecordingEmu(rec, 23)
        val first = e.due(0, 1_000_000).filter { it.pgn == 65280 }.map { it.data[0].toInt() }
        val second = e.due(1_000_000, 2_000_000).filter { it.pgn == 65280 }.map { it.data[0].toInt() }
        assertEquals((0..9).toList(), first); assertEquals((0..9).toList(), second)
    }

    @Test fun recordingSkipsClaims() = assertTrue(RecordingEmu(rec, 23).due(0, 3_000_000).none { it.pgn == 60928 })

    @Test fun addressesListed() = assertEquals(listOf(23 to 12, 0 to 1), emulatableAddresses(rec))

    @Test fun profileMatchesSim() {
        val e = ProfileEmu(BusProfile.IH_CE_B67, 23, false)
        val got = e.due(0, 10_000_000).map { it.pgn }.toSet()
        val want = simulate(BusProfile.IH_CE_B67, false, 0, 10_000_000).filter { it.sa == 23 && it.pgn != 60928 }.map { it.pgn }.toSet()
        assertEquals(want, got); assertTrue(got.isNotEmpty())
    }
}
