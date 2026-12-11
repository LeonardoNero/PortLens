package com.j1939monitor.ui.emulate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.emulate.LearnCandidate
import com.j1939monitor.emulate.LearnStep
import com.j1939monitor.ui.LearnUi
import com.j1939monitor.ui.theme.Palette

internal val LearnAmber = Color(0xFFFFB020)

/** A dashed outline: the look a pack takes while learning and confirming. */
fun Modifier.dashedBorder(color: Color, radius: Dp = 14.dp, width: Dp = 1.5.dp) = drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
}

/** Thin grey X over a rocker face that hasn't been confirmed on this make. */
fun Modifier.unconfirmedMark() = this.then(Modifier.drawWithContent {
    drawContent()
    val inset = 10.dp.toPx()
    val p = Path().apply {
        moveTo(inset, inset); lineTo(size.width - inset, size.height - inset)
        moveTo(size.width - inset, inset); lineTo(inset, size.height - inset)
    }
    drawPath(p, Color(0x66A9B4BF), style = Stroke(1.dp.toPx()))
})

private fun hex(b: ByteArray, mark: Set<Int>) = b.mapIndexed { i, x -> if (i in mark) "[%02X]".format(x) else "%02X".format(x) }.joinToString(" ")

/** The learner: baseline, flip on, flip off, then pick the message and save it as a rocker or a button. */
@Composable
fun LearnCard(learn: LearnUi, onStart: () -> Unit, onCancel: () -> Unit, onSave: (LearnCandidate, String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var momentary by remember { mutableStateOf(false) }
    var pick by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().background(Color(0xFF1E1A10), RoundedCornerShape(14.dp)).dashedBorder(LearnAmber)
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("+ Learn a switch from the truck", color = LearnAmber, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (learn.step == LearnStep.IDLE) {
            Text("The phone only listens while learning. Leave the real switch off, press Start, and follow the prompts.", color = Palette.TextDim, fontSize = 12.sp)
            OutlinedButton(onClick = { name = ""; pick = 0; onStart() }) { Text("Start learning", color = Palette.Text) }
            return@Column
        }
        val big = learn.step == LearnStep.FLIP_ON || learn.step == LearnStep.FLIP_OFF
        Text(learn.step.prompt, color = if (big) LearnAmber else Palette.Text, fontSize = if (big) 18.sp else 13.sp, fontWeight = FontWeight.Bold)
        val cands = learn.candidates.take(4)
        cands.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().clickable { pick = i }.background(if (i == pick) Color(0xFF2A2414) else Color.Transparent, RoundedCornerShape(8.dp))
                .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = i == pick, onClick = { pick = i })
                Column(Modifier.weight(1f)) {
                    Text("PGN ${c.pgn} (0x%04X) from SA ${c.sa}${if (c.offSeen) " · went back off ✓" else ""}".format(c.pgn), color = Palette.Text, fontSize = 12.sp)
                    Text(if (c.off.isEmpty()) "new message: ${hex(c.on, emptySet())}" else "off ${hex(c.off, c.changed)}\non  ${hex(c.on, c.changed)}",
                        color = Palette.TextDim, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp)
                }
            }
        }
        if (cands.isNotEmpty()) {
            OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name, e.g. Strobe") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(!momentary, { momentary = false }); Text("Rocker (stays on)", color = Palette.Text, fontSize = 12.sp)
                RadioButton(momentary, { momentary = true }); Text("Button (push)", color = Palette.Text, fontSize = 12.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (cands.isNotEmpty()) Button(onClick = { onSave(cands[pick.coerceIn(cands.indices)], name, momentary) }, enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = LearnAmber, contentColor = Color.Black)) { Text("Save") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
