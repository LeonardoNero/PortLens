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

    private val outgoing = java.util.concurrent.ConcurrentLinkedQueue<Frame>()

    /** A simulated module taken off the bus, standing in for a missing one (so the phone can emulate it). */
    @Volatile var pulled: Int? = null; private set
    fun pull(sa: Int?) { pulled = sa }

    /** Fired frames join the simulated bus only. */
    override fun send(f: Frame): Boolean { outgoing.add(f); return true }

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
            // Frames the phone sends always go out, even from a pulled module's address.
            val phone = ArrayList<Frame>()
            while (true) {
                val f = outgoing.poll() ?: break
                phone += Frame(now, f.pgn, f.priority, f.sa, f.da, f.data)
            }
            val due = pending.filter { it.tUs <= now }
            pending.removeAll(due)
            val gone = pulled
            // A pulled module's own traffic and its answers stop.
            val simulated = (simulate(profile, faults, last, now) + due).filter { gone == null || it.sa != gone }
            emit((simulated + phone).sortedBy { it.tUs })
            last = now
        }
    }
}
