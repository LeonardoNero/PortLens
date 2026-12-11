package com.j1939monitor.logging

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LogWriterTest {
    @get:Rule val tmp = TemporaryFolder()
    private val frame = Frame(1_500_000, 61444, 3, 0, 255, byteArrayOf(0xFF.toByte(), 0x85.toByte(), 1, 2, 3, 4, 5, 6))
    private var t = 1_765_450_800_000L   // fixed wall clock

    @Test fun writesCsvHeaderAndRows() {
        val w = LogWriter(tmp.root, 50L shl 20) { t }
        w.start(frames = true, events = false); w.frame(frame); w.stop()
        val csv = w.files.single { it.name.endsWith("_frames.csv") }.readLines()
        assertEquals("t_us,prio,pgn,sa,da,len,data_hex", csv[0])
        assertEquals("1500000,3,61444,0,255,8,FF85010203040506", csv[1])
    }

    @Test fun eventsGoToTextFile() {
        val w = LogWriter(tmp.root, 50L shl 20) { t }
        w.start(frames = true, events = true); w.event("Address conflict on SA 33"); w.stop()
        val txt = w.files.single { it.name.endsWith("_events.txt") }.readText()
        assertTrue(txt.contains("Address conflict on SA 33"))
    }

    @Test fun rotationKeepsUnderMax() {
        val max = 200_000L
        val w = LogWriter(tmp.root, max, rollBytes = 50_000) { t++ * 1000 }
        w.start(frames = true, events = false)
        repeat(20_000) { w.frame(frame) }
        w.stop()
        val total = tmp.root.listFiles()!!.sumOf(File::length)
        assertTrue("total $total", total <= max)
        assertTrue(tmp.root.listFiles()!!.size > 1)
    }

    @Test fun ioErrorStopsWithoutThrowing() {
        val notDir = tmp.newFile("not-a-folder")
        val w = LogWriter(notDir, 50L shl 20) { t }
        w.start(frames = true, events = true); w.frame(frame); w.event("x"); w.stop()
        assertNotNull(w.error)
    }

    @Test fun eventsOnDiskBeforeStop() {
        val w = LogWriter(tmp.root, 50L shl 20) { t }
        w.start(frames = true, events = true); w.event("Address lost"); w.frame(frame); w.flush()
        assertTrue(w.files.single { it.name.endsWith("_events.txt") }.readText().contains("Address lost"))
        assertEquals(2, w.files.single { it.name.endsWith("_frames.csv") }.readLines().size)
        w.stop()
    }
}
