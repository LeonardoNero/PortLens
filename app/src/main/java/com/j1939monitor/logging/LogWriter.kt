package com.j1939monitor.logging

import com.j1939monitor.bus.Frame
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes frames (CSV) and events (text) to [dir]. Each file rolls over at [rollBytes]; after a roll the oldest
 * j1939_* files are deleted until the folder stays under [maxBytes]. An I/O failure sets [error] and stops logging,
 * it never throws. Confine to one thread (the bus dispatcher).
 */
class LogWriter(
    private val dir: File,
    private val maxBytes: Long,
    private val rollBytes: Long = minOf(10L shl 20, maxBytes / 4),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private inner class Sink(val kind: String, val ext: String, val header: String?) {
        var out: BufferedWriter? = null
        var bytes = 0L
        fun open() {
            val f = newFile(kind, ext)
            _files += f
            out = f.bufferedWriter()
            bytes = 0
            header?.let { write(it) }
        }
        fun write(line: String) {
            val o = out ?: return
            o.write(line); o.write("\n")
            bytes += line.length + 1
            if (bytes >= rollBytes) { o.close(); open(); prune() }
        }
        fun close() { out?.close(); out = null }
    }

    private val _files = mutableListOf<File>()
    private var framesSink: Sink? = null
    private var eventsSink: Sink? = null
    private val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val eventTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    /** Files written so far that still exist, oldest first. */
    val files: List<File> get() = _files.filter { it.exists() }
    var error: String? = null; private set
    val running: Boolean get() = framesSink != null || eventsSink != null

    fun start(frames: Boolean, events: Boolean) = guard {
        stop()
        error = null
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Can't create the log folder ${dir.path}")
        if (frames) framesSink = Sink("frames", "csv", "t_us,prio,pgn,sa,da,len,data_hex").also { it.open() }
        if (events) eventsSink = Sink("events", "txt", null).also { it.open() }
        prune()
    }

    fun frame(f: Frame) = guard {
        val s = framesSink ?: return@guard
        val hex = StringBuilder(f.data.size * 2)
        for (b in f.data) { val v = b.toInt() and 0xFF; hex.append(HEX[v shr 4]).append(HEX[v and 15]) }
        s.write("${f.tUs},${f.priority},${f.pgn},${f.sa},${f.da},${f.data.size},$hex")
    }

    /** Events are rare and matter most after a crash, so each one goes to disk at once. */
    fun event(text: String) = guard { eventsSink?.let { it.write("${eventTime.format(Date(clock()))}  $text"); it.out?.flush() } }

    /** Pushes buffered frames to disk; the caller does this once per batch. */
    fun flush() = guard { framesSink?.out?.flush(); eventsSink?.out?.flush() }

    /** Closes each file on its own, so a failure closing one (disk full) still closes the other. */
    fun stop() {
        for (s in listOfNotNull(framesSink, eventsSink)) {
            try { s.close() } catch (e: IOException) { if (error == null) error = e.message ?: "Couldn't close the log" } finally { s.out = null }
        }
        framesSink = null; eventsSink = null
    }

    private fun guard(block: () -> Unit) {
        try { block() } catch (e: IOException) { error = e.message ?: "Couldn't write the log"; stop() }
    }

    private fun newFile(kind: String, ext: String): File {
        val base = "j1939_${stamp.format(Date(clock()))}_$kind"
        var f = File(dir, "$base.$ext"); var n = 2
        while (f.exists()) f = File(dir, "${base}_${n++}.$ext")
        return f
    }

    /** Deletes the oldest closed logs until the folder plus room for the open files fits [maxBytes]. */
    private fun prune() {
        val open = setOfNotNull(_files.lastOrNull { it.name.endsWith(".csv") }.takeIf { framesSink != null },
            _files.lastOrNull { it.name.endsWith(".txt") }.takeIf { eventsSink != null })
        val closed = (dir.listFiles { f -> f.name.startsWith("j1939_") } ?: return).filter { it !in open }
            .sortedWith(compareBy({ it.lastModified() }, { it.name }))
        val budget = maxBytes - open.size * rollBytes
        var total = closed.sumOf(File::length)
        for (f in closed) { if (total <= budget) break; total -= f.length(); f.delete() }
    }

    private companion object { val HEX = "0123456789ABCDEF".toCharArray() }
}
