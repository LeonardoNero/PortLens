package com.j1939monitor.bus

import kotlinx.coroutines.flow.Flow

/** Anything that produces J1939 traffic: the simulator, the adapter, a replayed recording. */
interface FrameSource {
    val label: String
    /** Batches of frames in time order, roughly every 50 ms. */
    fun frames(): Flow<List<Frame>>
}
