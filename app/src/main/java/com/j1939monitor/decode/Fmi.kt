package com.j1939monitor.decode

/** J1939-73 failure mode identifier texts. */
object Fmi {
    private val texts = mapOf(
        0 to "data valid but above normal range, most severe",
        1 to "data valid but below normal range, most severe",
        2 to "data erratic, intermittent or incorrect",
        3 to "voltage above normal or shorted to high source",
        4 to "voltage below normal or shorted to low source",
        5 to "current below normal or open circuit",
        6 to "current above normal or grounded circuit",
        7 to "mechanical system not responding or out of adjustment",
        8 to "abnormal frequency, pulse width or period",
        9 to "abnormal update rate",
        10 to "abnormal rate of change",
        11 to "root cause not known",
        12 to "bad intelligent device or component",
        13 to "out of calibration",
        14 to "special instructions",
        15 to "data valid but above normal range, least severe",
        16 to "data valid but above normal range, moderately severe",
        17 to "data valid but below normal range, least severe",
        18 to "data valid but below normal range, moderately severe",
        19 to "received network data in error",
        20 to "data drifted high",
        21 to "data drifted low",
        31 to "condition exists",
    )

    fun text(fmi: Int): String = texts[fmi] ?: "FMI $fmi"
}

/** SPN name from the table, else "SPN n". */
fun spnText(spn: Int): String =
    SpnTable.pgns.values.asSequence().flatMap { it.spns }.firstOrNull { it.spn == spn }?.name ?: "SPN $spn"
