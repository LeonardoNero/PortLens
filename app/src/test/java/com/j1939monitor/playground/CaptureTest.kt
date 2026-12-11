package com.j1939monitor.playground

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    private fun f(t: Long, pgn: Int, sa: Int, vararg b: Int) = Frame(t, pgn, 6, sa, 255, ByteArray(8) { if (it < b.size) b[it].toByte() else 0 })

    /** 10 ms stream of [pgn] from [sa] with byte 0 = rpm-like counter and the rest from [rest]. */
    private fun run(book: CaptureBook, fromUs: Long, toUs: Long, pgn: Int, sa: Int, rest: (Long) -> Int) {
        var t = fromUs
        while (t < toUs) { book.onFrame(f(t, pgn, sa, (t / 10_000 % 256).toInt(), rest(t))); t += 10_000 }
    }

    @Test fun steadyTrafficHidden() {
        val b = CaptureBook(); b.start(0)
        run(b, 0, 10_000_000, 61444, 0) { 7 }
        assertTrue(b.events.toString(), b.events.isEmpty())
    }

    @Test fun newMessageIsEvent() {
        val b = CaptureBook(); b.start(0)
        run(b, 0, 4_000_000, 61444, 0) { 7 }
        b.onFrame(f(4_000_000, 65280, 33, 1, 2))
        val e = b.events.single()
        assertEquals(33, e.sa); assertEquals(65280, e.pgn); assertNull(e.before)
    }

    @Test fun changedByteIsEventWithMask() {
        val b = CaptureBook(); b.start(0)
        run(b, 0, 5_000_000, 61444, 0) { t -> if (t < 4_000_000) 7 else 9 }
        val e = b.events.single()
        assertEquals(setOf(1), e.changed); assertEquals(7, e.before!![1].toInt()); assertEquals(9, e.after[1].toInt())
        assertEquals(4_000_000L, e.tUs)
    }

    @Test fun noisyBytesIgnoredAfterLearning() {
        val b = CaptureBook(); b.start(0)
        run(b, 0, 20_000_000, 61444, 0) { 7 }   // byte 0 changes every frame
        assertTrue(b.events.isEmpty())
    }

    @Test fun messagesSeenOnlyDuringLearningAreNotNew() {
        val b = CaptureBook(); b.start(0)
        b.onFrame(f(100_000, 65280, 33, 1)); b.onFrame(f(5_000_000, 65280, 33, 1))
        assertTrue(b.events.isEmpty())
    }

    @Test fun repeatedSameValueNotRepeated() {
        val b = CaptureBook(); b.start(0)
        run(b, 0, 8_000_000, 61444, 0) { t -> if (t < 4_000_000) 7 else 9 }
        assertEquals(1, b.events.size)
    }

    @Test fun markIsDivider() {
        val b = CaptureBook(); b.start(0)
        b.mark(4_000_000, "door switch")
        assertEquals("door switch", b.events.single().mark)
    }

    @Test fun capped() {
        val b = CaptureBook(cap = 10); b.start(0)
        repeat(30) { b.onFrame(f(4_000_000L + it, 65280 + it, 33, 1)) }
        assertEquals(10, b.events.size)
        assertArrayEquals(ByteArray(8) { if (it == 0) 1 else 0 }, b.events.first().after)
    }

    @Test fun byteThatKeepsChangingAfterLearningGoesQuiet() {
        val b = CaptureBook(); b.start(0)
        run(b, 0, 4_000_000, 61444, 0) { 7 }
        run(b, 4_000_000, 10_000_000, 61444, 0) { t -> (t / 100_000 % 200).toInt() }   // starts moving every 100 ms
        assertTrue(b.events.size.toString(), b.events.size <= CaptureBook.QUIET_AFTER)
    }

    @Test fun simDrivingAwayStaysReadable() {
        val b = CaptureBook(); b.start(0)
        com.j1939monitor.sim.simulate(com.j1939monitor.sim.BusProfile.IH_CE_B67, false, 0, 120_000_000).forEach(b::onFrame)
        assertTrue(b.events.size.toString(), b.events.size < 150)
    }

    @Test fun switchToggledRepeatedlyKeepsReporting() {
        val b = CaptureBook(); b.start(0)
        // Byte 1 toggles 0/1 every 1.5 s after learning, like someone working a switch.
        run(b, 0, 13_000_000, 61444, 0) { t -> if (t < 4_000_000) 0 else ((t - 4_000_000) / 1_500_000 % 2).toInt() }
        assertEquals(5, b.events.size)   // changes at 5.5, 7, 8.5, 10 and 11.5 s
    }
}
