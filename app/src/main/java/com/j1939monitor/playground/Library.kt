package com.j1939monitor.playground

import java.io.File
import java.io.IOException
import java.io.Reader
import java.io.Writer

/** A labelled message in the per-manufacturer library. */
data class LibEntry(
    val make: String, val pgn: Int, val sa: Int, val name: String, val notes: String, val bits: String,
    val data: ByteArray, val confirmed: Boolean,
) {
    override fun equals(other: Any?) = other is LibEntry && make == other.make && pgn == other.pgn && sa == other.sa &&
        name == other.name && notes == other.notes && bits == other.bits && data.contentEquals(other.data) && confirmed == other.confirmed
    override fun hashCode() = listOf(make, pgn, sa, name, notes, bits, confirmed).hashCode() * 31 + data.contentHashCode()
}

/** Manufacturer from the VIN's world manufacturer identifier (first three characters). */
object Makes {
    private val wmi = mapOf(
        "4DR" to "IC Bus", "4DB" to "IC Bus",
        "1HT" to "International", "1HS" to "International", "3HA" to "International", "3HS" to "International", "3HT" to "International",
        "1FU" to "Freightliner", "1FV" to "Freightliner", "3AK" to "Freightliner", "3AL" to "Freightliner",
        "1XK" to "Kenworth", "2NK" to "Kenworth", "1XP" to "Peterbilt", "2NP" to "Peterbilt",
        "4V4" to "Volvo", "4V5" to "Volvo", "1M1" to "Mack", "1M2" to "Mack",
        "4UZ" to "Freightliner Custom Chassis", "4UB" to "Blue Bird",
    )
    fun fromVin(vin: String?): String = vin?.takeIf { it.length >= 3 }?.let { wmi[it.substring(0, 3).uppercase()] } ?: "Unknown"
}

/** Tab-separated text, one entry per line, with \t, \n and \\ escaped. */
object LibraryFile {
    const val MAGIC = "# j1939-library v1"

    fun write(entries: List<LibEntry>, out: Writer) {
        out.write("$MAGIC\n")
        for (e in entries) {
            out.write(listOf(esc(e.make), e.pgn.toString(), e.sa.toString(), esc(e.name), esc(e.notes), esc(e.bits),
                e.data.joinToString("") { "%02X".format(it) }, if (e.confirmed) "confirmed" else "unconfirmed").joinToString("\t"))
            out.write("\n")
        }
    }

    fun read(r: Reader): List<LibEntry> = r.buffered().lineSequence().mapNotNull { line ->
        if (line.startsWith("#") || line.isBlank()) return@mapNotNull null
        val p = line.split('\t')
        if (p.size != 8) return@mapNotNull null
        val hex = p[6]
        if (hex.length % 2 != 0 || hex.any { Character.digit(it, 16) < 0 }) return@mapNotNull null
        LibEntry(unesc(p[0]), p[1].toIntOrNull() ?: return@mapNotNull null, p[2].toIntOrNull() ?: return@mapNotNull null,
            unesc(p[3]), unesc(p[4]), unesc(p[5]), ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() },
            p[7] == "confirmed")
    }.toList()

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val b = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                b.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2
            } else { b.append(c); i++ }
        }
        return b.toString()
    }
}

/** The library on disk. Not thread-safe. */
class Library(private val file: File) {
    var entries: List<LibEntry> = load(); private set

    private fun load(): List<LibEntry> = if (file.isFile) runCatching { file.reader().use(LibraryFile::read) }.getOrDefault(emptyList()) else emptyList()

    fun add(e: LibEntry) { entries = entries + e; save() }
    fun remove(e: LibEntry) { entries = entries - e; save() }
    fun replace(old: LibEntry, new: LibEntry) { entries = entries.map { if (it == old) new else it }; save() }

    /** Merges another library file; returns how many entries were new. */
    fun importFrom(f: File): Int {
        val add = f.reader().use(LibraryFile::read).filter { it !in entries }.distinct()
        entries = entries + add; save(); return add.size
    }

    fun exportTo(f: File) = f.writer().use { LibraryFile.write(entries, it) }

    private fun save() {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writer().use { LibraryFile.write(entries, it) }
        if (!tmp.renameTo(file)) { file.delete(); if (!tmp.renameTo(file)) throw IOException("Can't save the library") }
    }
}
