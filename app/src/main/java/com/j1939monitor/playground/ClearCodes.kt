package com.j1939monitor.playground

/** Clearing diagnostic codes: a request for DM11 (clear active) and then DM3 (clear previously active). */
object ClearCodes {
    val PGNS = intArrayOf(65235, 65228)

    /**
     * The gate for the Faults screen's Clear buttons: arming, speed zero and parking brake still apply. The Playground
     * blocklist entry for DM3/DM11 guards raw frames typed by hand; these buttons are the deliberate path, so it is lifted
     * here, and the one-per-second limit is replaced by the hold-to-send.
     */
    fun safety(s: Safety) = s.copy(blocked = s.blocked - BlockGroup.DM3_DM11, rateLimit = false)
}

/** Fields of the J1939 Reset message (PGN 56832). Which a module honours is up to its maker. */
enum class ResetField(val label: String, val spn: Int) {
    TRIP_1("Trip group 1", 988),
    TRIP_2("Trip group 2 (maker-specific)", 989),
    ;

    /** This field's two bits set to 01 ("reset"); every other field 11 ("take no action"). */
    fun payload(): ByteArray {
        val b = ByteArray(8) { 0xFF.toByte() }
        val shift = 2 * ordinal
        b[0] = ((0xFF and (3 shl shift).inv()) or (1 shl shift)).toByte()
        return b
    }

    companion object { const val PGN = 56832 }
}
