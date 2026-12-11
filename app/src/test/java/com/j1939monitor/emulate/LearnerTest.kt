package com.j1939monitor.emulate

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnerTest {
    private fun f(t: Long, sa: Int, pgn: Int, vararg b: Int) = Frame(t, pgn, 6, sa, 255, ByteArray(b.size) { b[it].toByte() })

    /** Body controller SA 33 sends 0xFF20 every 100 ms; byte 0 is a counter (noisy). Engine sends EEC1 with changing rpm. */
    private fun bus(l: SwitchLearner, from: Long, to: Long, switchByte: Int) {
        var t = from
        while (t < to) {
            l.onFrame(f(t, 33, 0xFF20, (t / 100_000).toInt() and 0xFF, switchByte, 0, 0))
            l.onFrame(f(t + 10, 0, 61444, 0, 0, 0, (t / 7).toInt() and 0xFF, 0x20))
            t += 100_000
        }
    }

    @Test fun findsTheSwitchFrame() {
        val l = SwitchLearner(); l.start(0)
        bus(l, 0, 3_000_000, 0x00)
        assertEquals(LearnStep.FLIP_ON, l.step(3_000_000))
        bus(l, 3_000_000, 4_000_000, 0x04)
        val c = l.candidates.first()
        assertEquals(33, c.sa); assertEquals(0xFF20, c.pgn); assertEquals(setOf(1), c.changed)
        assertEquals(0x04, c.on[1].toInt()); assertEquals(0x00, c.off[1].toInt())
        assertTrue(l.candidates.none { it.pgn == 61444 })
        bus(l, 4_000_000, 5_000_000, 0x00)
        assertTrue(l.candidates.first().offSeen)
    }

    @Test fun ignoresPhoneFrames() {
        val l = SwitchLearner(); l.exclude = setOf(40); l.start(0)
        bus(l, 0, 3_000_000, 0)
        l.onFrame(f(3_500_000, 40, 57344, 0xFF, 0xFF, 0xFF))
        l.onFrame(f(3_600_000, 40, 57344, 0xFE, 0xFF, 0xFF))
        assertTrue(l.candidates.isEmpty())
    }

    @Test fun newMessageAfterBaselineIsCandidate() {
        val l = SwitchLearner(); l.start(0)
        bus(l, 0, 3_000_000, 0)
        l.onFrame(f(3_200_000, 33, 0xFF21, 1, 0, 0))
        assertEquals(0xFF21, l.candidates.single().pgn)
    }
}
