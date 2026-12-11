package com.j1939monitor.bus

import kotlinx.coroutines.flow.Flow

/** Anything that produces J1939 traffic: the simulator, the adapter, a replayed recording. */
interface FrameSource {
    val label: String
    /** Batches of frames in time order, roughly every 50 ms. */
    fun frames(): Flow<List<Frame>>

    /** Sends a diagnostic request for [pgn] to [da]; the request itself appears in [frames]. Default: not supported. */
    fun request(pgn: Int, da: Int) {}

    /**
     * Puts [f] on the bus as raw CAN (its time is set by the source). Only the Playground calls this,
     * after the transmit gate. Returns false when this source can't send. Default: can't.
     */
    fun send(f: Frame): Boolean = false
}
