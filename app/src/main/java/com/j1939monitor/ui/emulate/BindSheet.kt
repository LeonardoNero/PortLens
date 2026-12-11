package com.j1939monitor.ui.emulate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.emulate.ReadState
import com.j1939monitor.emulate.Readback
import com.j1939monitor.emulate.SwitchDef
import com.j1939monitor.emulate.blockedFor
import com.j1939monitor.playground.Safety
import com.j1939monitor.ui.EmuUi
import com.j1939monitor.ui.GateStatus
import com.j1939monitor.ui.theme.Palette

private val OkC = Color(0xFF7CF0B0)
private val WarnC = Color(0xFFFFB020)

private fun pgnLabel(p: Int) = SpnTable.info(p).first.let { a -> if (a == "?" || a == "PDU1") "PGN $p" else "$a $p" } + " (0x%04X)".format(p)

/** One switch's bindings: what it sends, what it reads back, and the gates on it now. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BindSheet(d: SwitchDef, emu: EmuUi, armed: Boolean, safety: Safety, gate: GateStatus, rb: Readback?, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Surface) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(d.name, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Rocker · ${if (d.momentary) "momentary" else "latching"} · emulated SA ${emu.sa}", color = Palette.TextDim, fontSize = 13.sp)
            val tx = buildList {
                when {
                    d.blocked -> add(Triple("Sends", "nothing (moving part, blocked)", WarnC))
                    d.requestPgn != null -> {
                        add(Triple("PGN", pgnLabel(59904), Palette.Text))
                        add(Triple("Asks for", pgnLabel(d.requestPgn), Palette.Text))
                        add(Triple("Timing", "once per press", Palette.Text))
                    }
                    d.learnedFrom != null -> {
                        val e = d.learnedFrom
                        add(Triple("PGN", pgnLabel(e.pgn), Palette.Text))
                        add(Triple("On data", e.data.joinToString(" ") { "%02X".format(it) }, Palette.Text))
                        add(Triple("Off data", d.offData?.joinToString(" ") { "%02X".format(it) } ?: "none (sends nothing when off)", Palette.Text))
                        add(Triple("Learned", "${e.make} · ${if (e.confirmed) "confirmed" else "unconfirmed"}", if (e.confirmed) OkC else WarnC))
                    }
                    d.tx != null -> {
                        val id = (6 shl 26) or (d.tx.pgn shl 8) or (emu.sa ?: 0)
                        add(Triple("PGN", pgnLabel(d.tx.pgn), Palette.Text))
                        add(Triple("ID", "%08X · P6 · DA FF".format(id), Palette.Text))
                        add(Triple("Bits", "${d.tx.startBit}–${d.tx.startBit + d.tx.len - 1} (${d.tx.len} bits)", Palette.Text))
                        add(Triple("Values", "%02d off · %02d on".format(d.offValue.toString(2).toInt(), d.onValue.toString(2).toInt()), Palette.Text))
                        add(Triple("Bit position", if (rb?.state == ReadState.ON_OK) "confirmed by readback" else "unverified", if (rb?.state == ReadState.ON_OK) OkC else WarnC))
                        add(Triple("Timing", if (d.momentary) "once per press" else "on change + 1 s while on", Palette.Text))
                    }
                }
            }
            Section("Transmit", tx)
            val r = d.readback
            Section("Readback (drives LED)", if (r == null) listOf(Triple("From", "no readback bound", Palette.TextDim)) else {
                val (sa, bits) = r
                listOf(
                    Triple("From", if (sa < 0) "any module" else "${SaNames.name(sa)} SA $sa", Palette.Text),
                    Triple("PGN", pgnLabel(bits.pgn), Palette.Text),
                    Triple("Bits", "${bits.startBit}–${bits.startBit + bits.len - 1} · unverified", WarnC),
                    Triple("Now", rb?.text ?: "no data", when (rb?.state) { ReadState.ON_OK -> OkC; ReadState.MISMATCH -> WarnC; else -> Palette.Text }),
                )
            })
            val c = gate.ccvs
            val sample = d.tx?.let { com.j1939monitor.bus.Frame(0, it.pgn, 6, emu.sa ?: 0, 255, ByteArray(8)) }
            val blocked = sample?.let { safety.blockedFor(it) }
            Section("Gates", listOf(
                Triple("Armed this session", if (!safety.armRequired) "not required" else if (armed) "yes" else "no", if (armed || !safety.armRequired) OkC else WarnC),
                Triple("Speed (SPN 84)", c?.speedKmh?.let { "%.0f km/h".format(it) + if (it < 1) " ✓" else " ✗" } ?: "unknown",
                    if (!safety.needSpeedZero) Palette.TextDim else if ((c?.speedKmh ?: 99.0) < 1) OkC else WarnC),
                Triple("Parking brake (SPN 70)", when (c?.parkBrakeSet) { true -> "set ✓"; false -> "off ✗"; null -> "unknown" },
                    if (!safety.needParkBrake) Palette.TextDim else if (c?.parkBrakeSet == true) OkC else WarnC),
                Triple("Blocklist", blocked?.let { "blocked: ${it.label}" } ?: "not brake/steer/torque ✓", if (blocked == null) OkC else WarnC),
            ))
        }
    }
}

@Composable
private fun Section(title: String, rows: List<Triple<String, String, Color>>) {
    Column(Modifier.fillMaxWidth().background(Palette.Bg, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        rows.forEach { (k, v, col) ->
            Row {
                Text(k, color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(v, color = col, fontSize = 13.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
            }
        }
    }
}
