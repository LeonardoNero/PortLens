package com.j1939monitor.decode

data class SpnDef(
    val spn: Int,
    val name: String,
    /** 0-based little-endian bit position in the payload. */
    val startBit: Int,
    val nbits: Int,
    val scale: Double,
    val offset: Double,
    val unit: String,
)

/** [byte] is 1-based, J1939 style. */
fun sp(spn: Int, name: String, byte: Int, nbytes: Int, scale: Double, offset: Double, unit: String) =
    SpnDef(spn, name, (byte - 1) * 8, nbytes * 8, scale, offset, unit)

data class PgnDef(val pgn: Int, val acronym: String, val name: String, val spns: List<SpnDef>)

object SpnTable {
    // Ported from j1939_debugger.py PGNS.
    internal val ported: Map<Int, PgnDef> = listOf(
        PgnDef(0, "TSC1", "Torque/Speed Control 1", emptyList()),
        PgnDef(59392, "ACKM", "Acknowledgment", emptyList()),
        PgnDef(59904, "RQST", "Request", emptyList()),
        PgnDef(60160, "TP.DT", "Transport Protocol - Data Transfer", emptyList()),
        PgnDef(60416, "TP.CM", "Transport Protocol - Connection Mgmt", emptyList()),
        PgnDef(60928, "AC", "Address Claimed", emptyList()),
        PgnDef(61184, "PropA", "Proprietary A", emptyList()),
        PgnDef(61440, "ERC1", "Electronic Retarder Controller 1", emptyList()),
        PgnDef(61441, "EBC1", "Electronic Brake Controller 1", listOf(
            SpnDef(521, "Brake Pedal Position", 8, 8, 0.4, 0.0, "%"),
        )),
        PgnDef(61442, "ETC1", "Electronic Transmission Controller 1", listOf(
            SpnDef(191, "Transmission Output Shaft Speed", 8, 16, 0.125, 0.0, "rpm"),
            SpnDef(161, "Transmission Input Shaft Speed", 40, 16, 0.125, 0.0, "rpm"),
        )),
        PgnDef(61443, "EEC2", "Electronic Engine Controller 2", listOf(
            SpnDef(91, "Accelerator Pedal Position 1", 8, 8, 0.4, 0.0, "%"),
            SpnDef(92, "Engine Percent Load At Current Speed", 16, 8, 1.0, 0.0, "%"),
        )),
        PgnDef(61444, "EEC1", "Electronic Engine Controller 1", listOf(
            SpnDef(512, "Driver's Demand Engine - Percent Torque", 8, 8, 1.0, -125.0, "%"),
            SpnDef(513, "Actual Engine - Percent Torque", 16, 8, 1.0, -125.0, "%"),
            SpnDef(190, "Engine Speed", 24, 16, 0.125, 0.0, "rpm"),
            SpnDef(1483, "Source Address of Controlling Device", 40, 8, 1.0, 0.0, ""),
        )),
        PgnDef(61445, "ETC2", "Electronic Transmission Controller 2", listOf(
            SpnDef(524, "Transmission Selected Gear", 0, 8, 1.0, -125.0, ""),
            SpnDef(526, "Transmission Actual Gear Ratio", 8, 16, 0.001, 0.0, ""),
            SpnDef(523, "Transmission Current Gear", 24, 8, 1.0, -125.0, ""),
        )),
        PgnDef(64777, "HRLFC", "High Resolution Fuel Consumption (Liquid)", listOf(
            SpnDef(5053, "High Resolution Engine Trip Fuel", 0, 32, 0.001, 0.0, "L"),
            SpnDef(5054, "High Resolution Engine Total Fuel Used", 32, 32, 0.001, 0.0, "L"),
        )),
        PgnDef(65110, "AT1T1I", "Aftertreatment 1 DEF Tank 1 Information", listOf(
            SpnDef(1761, "Aftertreatment 1 DEF Tank Level", 0, 8, 0.4, 0.0, "%"),
            SpnDef(3031, "Aftertreatment 1 DEF Tank Temperature", 8, 8, 1.0, -40.0, "°C"),
        )),
        PgnDef(65132, "TCO1", "Tachograph", listOf(
            SpnDef(1624, "Tachograph Vehicle Speed", 48, 16, 0.00390625, 0.0, "km/h"),
        )),
        PgnDef(65213, "FD", "Fan Drive", listOf(
            SpnDef(975, "Estimated Percent Fan Speed", 0, 8, 0.4, 0.0, "%"),
        )),
        PgnDef(65215, "EBC2", "Wheel Speed Information", listOf(
            SpnDef(904, "Front Axle Speed", 0, 16, 0.00390625, 0.0, "km/h"),
        )),
        PgnDef(65217, "VDHR", "High Resolution Vehicle Distance", listOf(
            SpnDef(917, "High Resolution Total Vehicle Distance", 0, 32, 0.005, 0.0, "km"),
            SpnDef(918, "High Resolution Trip Distance", 32, 32, 0.005, 0.0, "km"),
        )),
        PgnDef(65226, "DM1", "Active Diagnostic Trouble Codes", emptyList()),
        PgnDef(65227, "DM2", "Previously Active Diagnostic Trouble Codes", emptyList()),
        PgnDef(65242, "SOFT", "Software Identification", emptyList()),
        PgnDef(65247, "EEC3", "Electronic Engine Controller 3", emptyList()),
        PgnDef(65248, "VD", "Vehicle Distance", listOf(
            SpnDef(244, "Trip Distance", 0, 32, 0.125, 0.0, "km"),
            SpnDef(245, "Total Vehicle Distance", 32, 32, 0.125, 0.0, "km"),
        )),
        PgnDef(65249, "RC", "Retarder Configuration", emptyList()),
        PgnDef(65250, "TC", "Transmission Configuration", emptyList()),
        PgnDef(65251, "EC1", "Engine Configuration 1", emptyList()),
        PgnDef(65253, "HOURS", "Engine Hours, Revolutions", listOf(
            SpnDef(247, "Engine Total Hours of Operation", 0, 32, 0.05, 0.0, "h"),
            SpnDef(249, "Engine Total Revolutions", 32, 32, 1000.0, 0.0, "r"),
        )),
        PgnDef(65254, "TD", "Time/Date", listOf(
            SpnDef(959, "Seconds", 0, 8, 0.25, 0.0, "s"),
            SpnDef(960, "Minutes", 8, 8, 1.0, 0.0, "min"),
            SpnDef(961, "Hours", 16, 8, 1.0, 0.0, "h"),
            SpnDef(963, "Month", 24, 8, 1.0, 0.0, ""),
            SpnDef(962, "Day", 32, 8, 0.25, 0.0, ""),
            SpnDef(964, "Year", 40, 8, 1.0, 1985.0, ""),
        )),
        PgnDef(65257, "LFC", "Fuel Consumption (Liquid)", listOf(
            SpnDef(182, "Engine Trip Fuel", 0, 32, 0.5, 0.0, "L"),
            SpnDef(250, "Engine Total Fuel Used", 32, 32, 0.5, 0.0, "L"),
        )),
        PgnDef(65259, "CI", "Component Identification", emptyList()),
        PgnDef(65260, "VI", "Vehicle Identification", emptyList()),
        PgnDef(65262, "ET1", "Engine Temperature 1", listOf(
            SpnDef(110, "Engine Coolant Temperature", 0, 8, 1.0, -40.0, "°C"),
            SpnDef(174, "Engine Fuel Temperature 1", 8, 8, 1.0, -40.0, "°C"),
            SpnDef(175, "Engine Oil Temperature 1", 16, 16, 0.03125, -273.0, "°C"),
            SpnDef(176, "Engine Turbocharger Oil Temperature", 32, 16, 0.03125, -273.0, "°C"),
            SpnDef(52, "Engine Intercooler Temperature", 48, 8, 1.0, -40.0, "°C"),
        )),
        PgnDef(65263, "EFL/P1", "Engine Fluid Level/Pressure 1", listOf(
            SpnDef(94, "Engine Fuel Delivery Pressure", 0, 8, 4.0, 0.0, "kPa"),
            SpnDef(98, "Engine Oil Level", 16, 8, 0.4, 0.0, "%"),
            SpnDef(100, "Engine Oil Pressure", 24, 8, 4.0, 0.0, "kPa"),
            SpnDef(101, "Engine Crankcase Pressure", 32, 16, 0.0078125, -250.0, "kPa"),
            SpnDef(109, "Engine Coolant Pressure", 48, 8, 2.0, 0.0, "kPa"),
            SpnDef(111, "Engine Coolant Level", 56, 8, 0.4, 0.0, "%"),
        )),
        PgnDef(65264, "PTO", "Power Takeoff Information", listOf(
            SpnDef(90, "PTO Oil Temperature", 0, 8, 1.0, -40.0, "°C"),
            SpnDef(186, "PTO Speed", 8, 16, 0.125, 0.0, "rpm"),
            SpnDef(187, "PTO Set Speed", 24, 16, 0.125, 0.0, "rpm"),
        )),
        PgnDef(65265, "CCVS", "Cruise Control/Vehicle Speed", listOf(
            SpnDef(84, "Wheel-Based Vehicle Speed", 8, 16, 0.00390625, 0.0, "km/h"),
            SpnDef(86, "Cruise Control Set Speed", 40, 8, 1.0, 0.0, "km/h"),
        )),
        PgnDef(65266, "LFE", "Fuel Economy (Liquid)", listOf(
            SpnDef(183, "Engine Fuel Rate", 0, 16, 0.05, 0.0, "L/h"),
            SpnDef(184, "Engine Instantaneous Fuel Economy", 16, 16, 0.001953125, 0.0, "km/L"),
            SpnDef(185, "Engine Average Fuel Economy", 32, 16, 0.001953125, 0.0, "km/L"),
            SpnDef(51, "Engine Throttle Position", 48, 8, 0.4, 0.0, "%"),
        )),
        PgnDef(65267, "VP", "Vehicle Position", listOf(
            SpnDef(584, "Latitude", 0, 32, 1e-07, -210.0, "deg"),
            SpnDef(585, "Longitude", 32, 32, 1e-07, -210.0, "deg"),
        )),
        PgnDef(65269, "AMB", "Ambient Conditions", listOf(
            SpnDef(108, "Barometric Pressure", 0, 8, 0.5, 0.0, "kPa"),
            SpnDef(170, "Cab Interior Temperature", 8, 16, 0.03125, -273.0, "°C"),
            SpnDef(171, "Ambient Air Temperature", 24, 16, 0.03125, -273.0, "°C"),
            SpnDef(172, "Engine Air Inlet Temperature", 40, 8, 1.0, -40.0, "°C"),
            SpnDef(79, "Road Surface Temperature", 48, 16, 0.03125, -273.0, "°C"),
        )),
        PgnDef(65270, "IC1", "Inlet/Exhaust Conditions 1", listOf(
            SpnDef(102, "Engine Intake Manifold #1 Pressure", 8, 8, 2.0, 0.0, "kPa"),
            SpnDef(105, "Engine Intake Manifold 1 Temperature", 16, 8, 1.0, -40.0, "°C"),
            SpnDef(106, "Engine Air Inlet Pressure", 24, 8, 2.0, 0.0, "kPa"),
            SpnDef(173, "Engine Exhaust Gas Temperature", 40, 16, 0.03125, -273.0, "°C"),
        )),
        PgnDef(65271, "VEP1", "Vehicle Electrical Power 1", listOf(
            SpnDef(167, "Charging System Potential (Voltage)", 16, 16, 0.05, 0.0, "V"),
            SpnDef(168, "Battery Potential / Power Input 1", 32, 16, 0.05, 0.0, "V"),
            SpnDef(158, "Keyswitch Battery Potential", 48, 16, 0.05, 0.0, "V"),
        )),
        PgnDef(65272, "TRF1", "Transmission Fluids 1", listOf(
            SpnDef(177, "Transmission Oil Temperature 1", 32, 16, 0.03125, -273.0, "°C"),
        )),
        PgnDef(65276, "DD", "Dash Display", listOf(
            SpnDef(80, "Washer Fluid Level", 0, 8, 0.4, 0.0, "%"),
            SpnDef(96, "Fuel Level 1", 8, 8, 0.4, 0.0, "%"),
            SpnDef(95, "Engine Fuel Filter Differential Pressure", 16, 8, 2.0, 0.0, "kPa"),
            SpnDef(99, "Engine Oil Filter Differential Pressure", 24, 8, 0.5, 0.0, "kPa"),
            SpnDef(169, "Cargo Ambient Temperature", 32, 16, 0.03125, -273.0, "°C"),
            SpnDef(38, "Fuel Level 2", 48, 8, 0.4, 0.0, "%"),
        )),
    ).associateBy { it.pgn }

    private val added: List<PgnDef> = listOf(
        PgnDef(65274, "B", "Brakes", listOf(
            sp(116, "Brake Application Pressure", 1, 1, 4.0, 0.0, "kPa"),
            sp(117, "Brake Primary Pressure", 2, 1, 4.0, 0.0, "kPa"),
            sp(118, "Brake Secondary Pressure", 3, 1, 4.0, 0.0, "kPa"))),
        PgnDef(64891, "AT1S", "Aftertreatment 1 Service", listOf(
            sp(3719, "Aftertreatment 1 DPF Soot Load Percent", 1, 1, 1.0, 0.0, "%"))),
        PgnDef(64972, "OEL", "Operators External Light Controls", listOf(
            SpnDef(2876, "Turn Signal Switch", 8, 4, 1.0, 0.0, ""))),
        PgnDef(65252, "SHUTDN", "Shutdown", listOf(
            SpnDef(1081, "Engine Wait to Start Lamp", 24, 2, 1.0, 0.0, ""))),
        PgnDef(61454, "AT1IG1", "Aftertreatment 1 Intake Gas 1", listOf(
            sp(3216, "Aftertreatment 1 Intake NOx", 1, 2, 0.05, -200.0, "ppm"))),
        PgnDef(61455, "AT1OG1", "Aftertreatment 1 Outlet Gas 1", listOf(
            sp(3226, "Aftertreatment 1 Outlet NOx", 1, 2, 0.05, -200.0, "ppm"))),
        PgnDef(64946, "AT1IMG", "Aftertreatment 1 Intermediate Gas", listOf(
            sp(3251, "Aftertreatment 1 DPF Differential Pressure", 3, 2, 0.1, 0.0, "kPa"))),
        PgnDef(64948, "AT1IG2", "Aftertreatment 1 Intake Gas 2", listOf(
            sp(3242, "Aftertreatment 1 DPF Intake Temperature", 1, 2, 0.03125, -273.0, "°C"))),
    )

    val pgns: Map<Int, PgnDef> = buildMap {
        putAll(ported)
        val ccvs = getValue(65265)
        put(65265, ccvs.copy(spns = listOf(SpnDef(70, "Parking Brake Switch", 2, 2, 1.0, 0.0, "")) + ccvs.spns))
        added.forEach { put(it.pgn, it) }
    }

    /** Acronym and name; falls back like the Python pgn_info. */
    fun info(pgn: Int): Pair<String, String> {
        pgns[pgn]?.let { return it.acronym to it.name }
        if (pgn in 0xFF00..0xFFFF) return "PropB_%02X".format(pgn and 0xFF) to "Proprietary B"
        if ((pgn shr 8 and 0xFF) < 0xF0) return "PDU1" to "(destination-specific)"
        return "?" to ""
    }
}
