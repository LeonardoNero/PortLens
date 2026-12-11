package com.j1939monitor.playground

/** Messages the Playground refuses to send unless their group is unblocked. */
enum class BlockGroup(val label: String, val pgns: Set<Int>) {
    BRAKES("Brakes (XBR, EBC1)", setOf(1024, 61441)),
    STEERING("Steering (VDC2)", setOf(61449)),
    TSC1("TSC1 torque/speed control", setOf(0)),
    TC1("TC1 transmission control", setOf(256)),
    DM3_DM11("DM3 / DM11 clear codes", setOf(65228, 65235)),
    DM14_16("DM14 to DM16 memory access", setOf(55552, 55296, 55040)),
    ADDRESS_CLAIM("Address claim", setOf(60928)),
    ;

    companion object {
        fun of(pgn: Int): BlockGroup? = entries.firstOrNull { pgn in it.pgns }
    }
}

/** Playground safety settings. Defaults are the safest; every field set to false (or a group removed) loosens. */
data class Safety(
    val armRequired: Boolean = true,
    val holdRequired: Boolean = true,
    val needSpeedZero: Boolean = true,
    val needParkBrake: Boolean = true,
    val rateLimit: Boolean = true,
    val blocked: Set<BlockGroup> = BlockGroup.entries.toSet(),
) {
    /** True when going from this to [new] turns any protection off, even if another is turned on. */
    fun loosens(new: Safety): Boolean =
        (armRequired && !new.armRequired) || (holdRequired && !new.holdRequired) ||
            (needSpeedZero && !new.needSpeedZero) || (needParkBrake && !new.needParkBrake) ||
            (rateLimit && !new.rateLimit) || (blocked - new.blocked).isNotEmpty()

    /** One of the two locked safeties is off: the red banner shows. */
    val anyLockOff: Boolean get() = !armRequired || !holdRequired

    fun encode(): String = listOf(
        "arm=${b(armRequired)}", "hold=${b(holdRequired)}", "speed=${b(needSpeedZero)}",
        "park=${b(needParkBrake)}", "rate=${b(rateLimit)}", "blocked=${blocked.joinToString(",") { it.name }}",
    ).joinToString(";")

    companion object {
        private fun b(v: Boolean) = if (v) "1" else "0"

        /** Unknown or missing keys keep the safe default. */
        fun decode(s: String?): Safety {
            if (s.isNullOrBlank()) return Safety()
            val m = s.split(';').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            val d = Safety()
            fun flag(k: String, def: Boolean) = m[k]?.let { it != "0" } ?: def
            return Safety(
                armRequired = flag("arm", d.armRequired), holdRequired = flag("hold", d.holdRequired),
                needSpeedZero = flag("speed", d.needSpeedZero), needParkBrake = flag("park", d.needParkBrake),
                rateLimit = flag("rate", d.rateLimit),
                blocked = m["blocked"]?.let { v -> v.split(',').mapNotNull { n -> BlockGroup.entries.firstOrNull { it.name == n } }.toSet() } ?: d.blocked,
            )
        }
    }
}
