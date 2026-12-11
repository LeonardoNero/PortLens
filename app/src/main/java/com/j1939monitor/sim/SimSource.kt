package com.j1939monitor.sim

import com.j1939monitor.bus.Frame
import com.j1939monitor.bus.FrameSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Read-only simulated vehicle bus. */
class SimSource(private val profile: BusProfile, private val faults: Boolean) : FrameSource {
    override val label: String = "Simulated · ${profile.label}"

    override fun frames(): Flow<List<Frame>> = flow {
        val start = System.nanoTime()
        var last = 0L
        while (true) {
            delay(50)
            val now = (System.nanoTime() - start) / 1000
            emit(simulate(profile, faults, last, now))
            last = now
        }
    }
}
