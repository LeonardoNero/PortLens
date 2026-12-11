package com.j1939monitor.playground

import java.io.File
import java.io.IOException
import java.io.Reader
import java.io.Writer

/** A labelled message in the per-manufacturer library. */
data class LibEntry(
    val make: String, val pgn: Int, val sa: Int, val name: String, val notes: String, val bits: String,
    val data: ByteArray, val confirmed: Boolean,
    /** What the message carried with the switch off, when it was learned from a real switch. */
    val offData: ByteArray? = null,
    /** A push button rather than a latching switch. */
    val momentary: Boolean = false,
    val da: Int = 255,
) {
    override fun equals(other: Any?) = other is LibEntry && make == other.make && pgn == other.pgn && sa == other.sa &&
        name == other.name && notes == other.notes && bits == other.bits && data.contentEquals(other.data) && confirmed == other.confirmed &&
        (if (offData == null) other.offData == null else other.offData != null && offData.contentEquals(other.offData)) && momentary == other.momentary && da == other.da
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

    fun write(entries: List<LibEntry>, out: Writer, keep: List<String> = emptyList()) {
        out.write("$MAGIC\n")
        keep.forEach { out.write(it); out.write("\n") }
        for (e in entries) {
            out.write(listOf(esc(e.make), e.pgn.toString(), e.sa.toString(), esc(e.name), esc(e.notes), esc(e.bits),
                e.data.joinToString("") { "%02X".format(it) }, if (e.confirmed) "confirmed" else "unconfirmed",
                // Ninth field, optional: switch details (older files have eight).
                listOfNotNull(e.offData?.let { "off=" + it.joinToString("") { b -> "%02X".format(b) } },
                    "kind=" + if (e.momentary) "momentary" else "latching", "da=${e.da}").joinToString(";")).joinToString("\t"))
            out.write("\n")
        }
    }

    fun read(r: Reader): List<LibEntry> = readAll(r).first

    /** Entries, plus the lines that could not be read (kept so a save doesn't drop them). */
    fun readAll(r: Reader): Pair<List<LibEntry>, List<String>> {
        val bad = mutableListOf<String>()
        val ok = r.buffered().lineSequence().mapNotNull { line -> parse(line).also { if (it == null && !line.startsWith("#") && line.isNotBlank()) bad += line } }.toList()
        return ok to bad
    }

    private fun parse(line: String): LibEntry? {
        if (line.startsWith("#") || line.isBlank()) return null
        val p = line.split('\t')
        if (p.size != 8 && p.size != 9) return null
        val hex = p[6]
        if (hex.length % 2 != 0 || hex.length > 16 || hex.any { Character.digit(it, 16) < 0 }) return null
        val pgn = p[1].toIntOrNull()?.takeIf { it in 0..0x3FFFF } ?: return null
        val sa = p[2].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        val extra = p.getOrNull(8).orEmpty().split(';').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val off = extra["off"]?.let { h -> if (h.length % 2 != 0 || h.length > 16 || h.any { Character.digit(it, 16) < 0 }) return null
            ByteArray(h.length / 2) { h.substring(2 * it, 2 * it + 2).toInt(16).toByte() } }
        val da = extra["da"]?.let { it.toIntOrNull()?.takeIf { d -> d in 0..255 } ?: return null } ?: 255
        return LibEntry(unesc(p[0]), pgn, sa, unesc(p[3]), unesc(p[4]), unesc(p[5]),
            ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }, p[7] == "confirmed",
            off, extra["kind"] == "momentary", da)
    }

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

/** The library on disk. Not thread-safe: call it from one thread (or a single-thread dispatcher). */
class Library(private val file: File) {
    var entries: List<LibEntry> = emptyList(); private set
    /** Lines from the file this version can't read; written back unchanged. */
    private var unread: List<String> = emptyList()
    /** Set when the file exists but couldn't be read; saving is then refused so it isn't overwritten. */
    var loadError: String? = null; private set

    init {
        if (file.exists()) runCatching { file.reader().use(LibraryFile::readAll) }
            .onSuccess { (ok, bad) -> entries = ok; unread = bad }
            .onFailure { loadError = it.message ?: it.javaClass.simpleName }
    }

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
        loadError?.let { throw IOException("The library file couldn't be read ($it), so it won't be overwritten") }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writer().use { LibraryFile.write(entries, it, unread) }
        if (!tmp.renameTo(file)) { file.delete(); if (!tmp.renameTo(file)) throw IOException("Can't save the library") }
    }
}
