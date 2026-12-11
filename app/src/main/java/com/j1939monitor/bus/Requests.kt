package com.j1939monitor.bus

/** Service-tool address the app's diagnostic requests come from; it is never claimed. */
const val TOOL_SA = 249

/** Request (PGN 59904) for [pgn] sent to [da] (255 = every module). */
fun requestFrame(pgn: Int, da: Int, tUs: Long): Frame =
    Frame(tUs, 59904, 6, TOOL_SA, da, byteArrayOf(pgn.toByte(), (pgn shr 8).toByte(), (pgn shr 16).toByte()))

enum class RequestResult { SENT, DISABLED, NO_SOURCE }

/** Sends a diagnostic request only when the user allows requests (Settings › Connection). */
class RequestGate(private val allow: Boolean) {
    fun send(source: FrameSource?, pgn: Int, da: Int): RequestResult = when {
        !allow -> RequestResult.DISABLED
        source == null -> RequestResult.NO_SOURCE
        else -> { source.request(pgn, da); RequestResult.SENT }
    }
}
