package com.j1939monitor.recording

import com.j1939monitor.bus.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RecordingFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val frames = listOf(
        Frame(1_000, 61444, 3, 0, 255, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)),
        Frame(2_500, 65226, 6, 0, 255, ByteArray(17) { it.toByte() }),
        Frame(3_000, 59904, 6, 249, 0, byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0)),
    )

    @Test fun roundTrip() {
        val w = RecordingWriter(tmp.root, "Simulated · B6.7") { 1_700_000_000_000 }
        val f = w.start()
        w.frames(frames.take(2)); w.mark(2_000, "hard brake"); w.frames(frames.drop(2)); w.stop()
        val r = RecordingFile.read(f)
        assertEquals(1_700_000_000_000, r.startWallMs); assertEquals("Simulated · B6.7", r.source)
        assertEquals(frames, r.frames); assertEquals(listOf(2_000L to "hard brake"), r.marks)
    }

    @Test fun readsFrameLog() {
        val f = File(tmp.root, "j1939_20261211_093000_frames.csv")
        f.writeText("t_us,prio,pgn,sa,da,len,data_hex\n1000,3,61444,0,255,8,0102030405060708\n")
        val r = RecordingFile.read(f)
        assertEquals(frames.take(1), r.frames)
        assertEquals("Frame log", r.source)
    }

    @Test fun skipsBadLines() {
        val f = File(tmp.root, "x.csv")
        f.writeText("# j1939-recording v1\nt_us,prio,pgn,sa,da,len,data_hex\ngarbage\n1000,3,61444,0,255,8,0102030405060708\n1,2,3\n")
        assertEquals(1, RecordingFile.read(f).frames.size)
    }

    @Test fun writerIoErrorSetsError() {
        val dir = File(tmp.root, "notadir").apply { writeText("x") }
        val w = RecordingWriter(dir, "s") { 0 }
        w.start(); w.frames(frames); w.stop()
        assertNotNull(w.error)
    }
}
