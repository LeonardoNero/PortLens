package com.j1939monitor.playground

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToggleFinderTest {
    private fun f(t: Long, sa: Int, pgn: Int, vararg b: Int) = Frame(t, pgn, 6, sa, 255, ByteArray(b.size) { b[it].toByte() })

    /** Body controller SA 33 PGN 0xFF20: byte 2 is the strobe (00/04). Engine byte 3 moves with rpm. A door byte flips once. */
    private fun run(toggles: Int, quiet: Boolean = false): CaptureBook {
        val c = CaptureBook(); c.quietMoving = quiet; c.start(0)
        var t = 0L; var strobe = 0
        var nextToggle = 3_500_000L; var done = 0
        while (t < 12_000_000) {
            if (t >= nextToggle && done < toggles) { strobe = if (strobe == 0) 4 else 0; done++; nextToggle += 600_000 }
            c.onFrame(f(t, 33, 0xFF20, 0, 0, strobe, 0))
            c.onFrame(f(t + 5, 0, 61444, 0, 0, 0, ((t / 50_000) % 200).toInt()))
            c.onFrame(f(t + 9, 49, 0xFF30, if (t > 8_000_000) 1 else 0, 0))
            t += 100_000
        }
        return c
    }

    @Test fun findsByteToggledThreeTimes() {
        val hits = ToggleFinder.find(run(4).events)
        val h = hits.first()
        assertEquals(33, h.sa); assertEquals(0xFF20, h.pgn); assertEquals(2, h.byteIndex)
        assertEquals(4, h.toggles); assertEquals(setOf<Byte>(0, 4), h.values)
        assertTrue(hits.none { it.sa == 49 }); assertTrue(hits.none { it.sa == 0 })
    }

    @Test fun oneFlipIsNotAToggle() = assertTrue(ToggleFinder.find(run(1).events).isEmpty())

    @Test fun fastTogglesNeedQuietOff() {
        // With the moving-value quieting on, the byte is hidden after its third flip in 2 s; auto-find turns it off.
        assertTrue(ToggleFinder.find(run(4, quiet = true).events).filter { it.sa == 33 }.all { it.toggles < 4 })
    }
}
