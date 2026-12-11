package com.j1939monitor.model

import com.j1939monitor.decode.SpnTable

/** Log filter in the Python tool's syntax: OR within a field, AND across fields, `!` or `-` to exclude. */
data class LogFilter(val text: String, val inc: Map<String, Set<Int>>, val exc: Map<String, Set<Int>>) {
    fun match(sa: Int, da: Int, pgn: Int): Boolean {
        fun v(f: String) = when (f) { "sa" -> sa; "da" -> da; else -> pgn }
        if (inc.any { (f, s) -> v(f) !in s }) return false
        if (exc.any { (f, s) -> v(f) in s }) return false
        return true
    }

    /** The filter's terms as typed, one chip each. */
    val terms: List<String> get() = text.split(Regex("\\s+")).filter { it.isNotBlank() }

    companion object { val NONE = LogFilter("", emptyMap(), emptyMap()) }
}

private val ACRONYMS: Map<String, Int> by lazy { SpnTable.pgns.values.associate { it.acronym.uppercase() to it.pgn } }
private val FIELDS = mapOf("sa" to "sa", "src" to "sa", "s" to "sa", "source" to "sa",
    "da" to "da", "dst" to "da", "d" to "da", "dest" to "da", "pgn" to "pgn", "p" to "pgn")

/** Parses [text]; throws IllegalArgumentException with a message fit to show under the field. */
fun parseFilter(text: String): LogFilter {
    val inc = mutableMapOf<String, MutableSet<Int>>()
    val exc = mutableMapOf<String, MutableSet<Int>>()
    for (raw in text.split(Regex("\\s+")).filter { it.isNotBlank() }) {
        val neg = raw[0] == '!' || raw[0] == '-'
        val tok = if (neg) raw.substring(1) else raw
        val eq = tok.lastIndexOf('=')
        val key = if (eq >= 0) tok.substring(0, eq).lowercase() else ""
        val vals = if (eq >= 0) tok.substring(eq + 1) else tok
        if (key.isNotEmpty() && key !in FIELDS) throw IllegalArgumentException("unknown field '$key' (use sa=, da=, pgn=)")
        for (v in vals.split(',').filter { it.isNotEmpty() }) {
            var fld = FIELDS[key]
            val num: Int
            val acr = ACRONYMS[v.uppercase()]
            if (acr != null) { num = acr; fld = "pgn" } else {
                num = try {
                    when {
                        v.lowercase().startsWith("0x") -> v.substring(2).toInt(16)
                        v.any { it in 'a'..'f' || it in 'A'..'F' } -> v.toInt(16)
                        else -> v.toInt()
                    }
                } catch (e: NumberFormatException) { throw IllegalArgumentException("can't read '$v'") }
                if (fld == null) fld = if (num <= 255) "sa" else "pgn"
            }
            (if (neg) exc else inc).getOrPut(fld) { mutableSetOf() }.add(num)
        }
    }
    return LogFilter(text.trim(), inc, exc)
}
