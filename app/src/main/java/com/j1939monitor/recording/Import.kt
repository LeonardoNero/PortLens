package com.j1939monitor.recording

import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ImportResult(val file: File, val frames: Int, val skipped: Int)

/**
 * Saves an imported log into [dir] as a recording. Accepts this app's own recordings and frame logs
 * (kept as they are) and candump logs (converted, with transport messages rebuilt).
 * Throws IOException when nothing in it is usable; no file is left behind then.
 */
fun importRecording(lines: Sequence<String>, dir: File, displayName: String, clock: () -> Long = System::currentTimeMillis): ImportResult {
    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Can't create the recordings folder")
    val it = lines.iterator()
    var first: String? = null
    while (it.hasNext()) { val l = it.next(); if (l.isNotBlank()) { first = l; break } }
    first ?: throw IOException("The file is empty")
    val rest = sequence { yield(first); while (it.hasNext()) yield(it.next()) }
    val safe = displayName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]+"), "_").take(40)
    val out = File(dir, "imp_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(clock()))}_$safe.csv")
    try {
        if (first.startsWith("#") || first.startsWith("t_us")) {
            out.bufferedWriter().use { w -> rest.forEach { w.write(it); w.write("\n") } }
            val n = RecordingFile.read(out).frames.size
            if (n == 0) throw IOException("No frames found in $displayName")
            return ImportResult(out, n, 0)
        }
        val imp = Candump.parse(rest)
        if (imp.frames.isEmpty()) throw IOException("No J1939 frames found in $displayName (${imp.skipped} lines skipped)")
        // Real candump logs carry epoch seconds; anything before 2001 is a relative clock.
        val wall = if (imp.t0Us > 978_307_200_000_000L) imp.t0Us / 1000 else 0L
        out.bufferedWriter().use { w ->
            w.write(RecordingFile.header(wall, "Import · $displayName"))
            imp.frames.forEach { f -> w.write(RecordingFile.row(f)); w.write("\n") }
        }
        return ImportResult(out, imp.frames.size, imp.skipped)
    } catch (e: IOException) {
        out.delete(); throw e
    }
}
