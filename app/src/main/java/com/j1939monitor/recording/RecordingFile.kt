package com.j1939monitor.recording

import com.j1939monitor.bus.Frame
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Recording(val startWallMs: Long, val source: String, val frames: List<Frame>, val marks: List<Pair<Long, String>>) {
    val lengthUs: Long get() = if (frames.isEmpty()) 0 else frames.last().tUs - frames.first().tUs
}

/** Recordings use the frame-log CSV, plus `#` lines for the header and marks, so a frame log replays too. */
object RecordingFile {
    const val MAGIC = "# j1939-recording v1"
    const val COLUMNS = "t_us,prio,pgn,sa,da,len,data_hex"
    private val logName = Regex("""j1939_(\d{8}_\d{6})_frames""")

    fun header(startWallMs: Long, source: String) = "$MAGIC\n# start_wall_ms $startWallMs\n# source $source\n$COLUMNS\n"

    fun row(f: Frame): String {
        val hex = StringBuilder(f.data.size * 2)
        for (b in f.data) { val v = b.toInt() and 0xFF; hex.append(HEX[v shr 4]).append(HEX[v and 15]) }
        return "${f.tUs},${f.priority},${f.pgn},${f.sa},${f.da},${f.data.size},$hex"
    }

    fun read(file: File): Recording {
        val frames = ArrayList<Frame>()
        val (start, source, marks) = scan(file) { frames += it }
        return Recording(start, source, frames, marks)
    }

    /** Streams the frames of [file] to [onFrame] without holding them; returns start time, source and marks. */
    fun scan(file: File, onFrame: (Frame) -> Unit): Triple<Long, String, List<Pair<Long, String>>> {
        var start: Long? = null; var source: String? = null
        val marks = mutableListOf<Pair<Long, String>>()
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                when {
                    line.startsWith("# start_wall_ms ") -> start = line.substring(16).trim().toLongOrNull()
                    line.startsWith("# source ") -> source = line.substring(9).trim()
                    line.startsWith("# mark ") -> {
                        val rest = line.substring(7); val sp = rest.indexOf(' ')
                        val t = (if (sp < 0) rest else rest.substring(0, sp)).toLongOrNull() ?: continue
                        marks += t to (if (sp < 0) "" else rest.substring(sp + 1))
                    }
                    line.startsWith("#") || line.startsWith("t_us") -> {}
                    else -> parseRow(line)?.let(onFrame)
                }
            }
        }
        val fromName = logName.find(file.name)?.let {
            runCatching { SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(it.groupValues[1])?.time }.getOrNull()
        }
        return Triple(start ?: fromName ?: 0L, source ?: "Frame log", marks)
    }

    private fun parseRow(line: String): Frame? {
        val p = line.split(',')
        if (p.size != 7) return null
        val t = p[0].toLongOrNull() ?: return null
        val prio = p[1].toIntOrNull() ?: return null
        val pgn = p[2].toIntOrNull() ?: return null
        val sa = p[3].toIntOrNull() ?: return null
        val da = p[4].toIntOrNull() ?: return null
        val len = p[5].toIntOrNull() ?: return null
        val hex = p[6].trim()
        if (hex.length != len * 2) return null
        val data = ByteArray(len)
        for (i in 0 until len) {
            val hi = Character.digit(hex[2 * i], 16); val lo = Character.digit(hex[2 * i + 1], 16)
            if (hi < 0 || lo < 0) return null
            data[i] = (hi shl 4 or lo).toByte()
        }
        return Frame(t, pgn, prio, sa, da, data)
    }

    private val HEX = "0123456789ABCDEF".toCharArray()
}

/** Writes one recording. Confine to one thread (the bus dispatcher). I/O errors stop it and set [error]. */
class RecordingWriter(private val dir: File, private val source: String, private val clock: () -> Long = System::currentTimeMillis) {
    private var out: BufferedWriter? = null
    var file: File? = null; private set
    var bytes = 0L; private set
    var error: String? = null; private set

    /** [startWallMs] is the wall time of source time 0, so replays show the original clock. */
    fun start(startWallMs: Long = clock()): File {
        val f = File(dir, "rec_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(clock()))}.csv")
        file = f
        guard {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Can't create the recordings folder ${dir.path}")
            out = f.bufferedWriter().also { w -> RecordingFile.header(startWallMs, source).let { w.write(it); bytes += it.length } }
        }
        return f
    }

    fun frames(batch: List<Frame>) = guard {
        val w = out ?: return@guard
        for (f in batch) { val r = RecordingFile.row(f); w.write(r); w.write("\n"); bytes += r.length + 1 }
    }

    fun mark(tUs: Long, text: String) = guard {
        val w = out ?: return@guard
        val line = "# mark $tUs ${text.replace('\n', ' ')}\n"
        w.write(line); bytes += line.length
    }

    fun flush() = guard { out?.flush() }

    fun stop() {
        try { out?.close() } catch (e: IOException) { if (error == null) error = e.message ?: "Write failed" }
        out = null
    }

    private inline fun guard(block: () -> Unit) {
        if (error != null) return
        try { block() } catch (e: IOException) {
            error = e.message ?: "Write failed"
            try { out?.close() } catch (_: IOException) {}
            out = null
        }
    }
}
