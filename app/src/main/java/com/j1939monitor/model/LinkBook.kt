package com.j1939monitor.model

import com.j1939monitor.bus.Frame

/** Directed traffic between two modules. [pgns] are (pgn, count), busiest first. */
data class Link(val from: Int, val to: Int, val count: Int, val ratePerSec: Double, val lastUs: Long, val stale: Boolean, val pgns: List<Pair<Int, Int>>)

/** Records every PDU1 message sent to one address (DA ≠ 255). Confine to the bus dispatcher. */
class LinkBook {
    private class Acc(var count: Int = 0, var lastUs: Long = 0, val window: RateWindow = RateWindow(64), val pgns: MutableMap<Int, Int> = mutableMapOf())
    private val acc = sortedMapOf<Pair<Int, Int>, Acc>(compareBy({ it.first }, { it.second }))

    fun onFrame(f: Frame) {
        if (!f.isPdu1 || f.da == 255 || f.da == f.sa) return
        val a = acc.getOrPut(f.sa to f.da) { Acc() }
        a.count++; a.lastUs = f.tUs; a.window.add(f.tUs)
        a.pgns.merge(f.pgn, 1, Int::plus)
    }

    fun links(nowUs: Long): List<Link> = acc.map { (k, a) ->
        Link(k.first, k.second, a.count, a.window.rate(nowUs), a.lastUs, nowUs - a.lastUs > STALE_US,
            a.pgns.entries.sortedByDescending { it.value }.map { it.key to it.value })
    }

    companion object { const val STALE_US = 10_000_000L }
}
