package com.j1939monitor.playground

/** One byte that flipped back and forth between two values: a switch being worked. */
class ToggleHit(val sa: Int, val pgn: Int, val byteIndex: Int, val values: Set<Byte>, val toggles: Int, val last: CaptureEvent)

/** Finds the switch the user is flipping: a byte that alternates between two values at least [minToggles] times. */
object ToggleFinder {
    fun find(events: List<CaptureEvent>, minToggles: Int = 3): List<ToggleHit> {
        val byByte = HashMap<Triple<Int, Int, Int>, MutableList<Pair<CaptureEvent, Byte>>>()
        for (e in events.asReversed()) {
            if (e.mark != null || e.before == null) continue
            for (i in e.changed) byByte.getOrPut(Triple(e.sa, e.pgn, i)) { mutableListOf() } += e to e.after[i]
        }
        return byByte.mapNotNull { (k, seq) ->
            val first = seq.first().first.before!![k.third]
            val vals = (listOf(first) + seq.map { it.second }).toSet()
            if (vals.size != 2 || seq.size < minToggles) null
            else ToggleHit(k.first, k.second, k.third, vals, seq.size, seq.last().first)
        }.sortedWith(compareByDescending<ToggleHit> { it.toggles }.thenByDescending { it.last.tUs })
    }
}
