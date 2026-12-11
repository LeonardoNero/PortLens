package com.j1939monitor.sim

import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.FrameSource
import com.j1939monitor.bus.requestFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class SimSource(private val profile: BusProfile, private val faults: Boolean) : FrameSource {
    override val label: String = "Simulated · ${profile.label}"

    private val requests = java.util.concurrent.ConcurrentLinkedQueue<Pair<Int, Int>>()

    override fun request(pgn: Int, da: Int) { requests.add(pgn to da) }

    override fun frames(): Flow<List<Frame>> = flow {
        val start = System.nanoTime()
        var last = 0L
        val pending = mutableListOf<Frame>()   // requests and answers not yet due
        while (true) {
            delay(50)
            val now = (System.nanoTime() - start) / 1000
            while (true) {
                val (pgn, da) = requests.poll() ?: break
                val req = requestFrame(pgn, da, now)
                pending += req
                pending += simAnswer(profile, faults, req, now)
            }
            val due = pending.filter { it.tUs < now }
            pending.removeAll(due)
            emit((simulate(profile, faults, last, now) + due).sortedBy { it.tUs })
            last = now
        }
    }
}
