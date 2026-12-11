package com.j1939monitor.ui.playground

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.playground.BlockGroup
import com.j1939monitor.playground.Safety
import com.j1939monitor.ui.theme.Palette

/** Red banner while either locked safety is off. */
@Composable
fun SafetyBanner(s: Safety) {
    if (!s.anyLockOff) return
    val off = listOfNotNull("arming each session".takeIf { !s.armRequired }, "hold to send".takeIf { !s.holdRequired })
    Text(
        "Safety lock off: ${off.joinToString(" and ")}. Sends need less to go out.",
        color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().background(Palette.Red.copy(alpha = 0.35f), RoundedCornerShape(8.dp)).padding(10.dp),
    )
}

private fun Safety.offList(new: Safety): List<String> = buildList {
    if (armRequired && !new.armRequired) add("Arm each session")
    if (holdRequired && !new.holdRequired) add("Hold 1 s to send")
    if (needSpeedZero && !new.needSpeedZero) add("Road speed zero interlock")
    if (needParkBrake && !new.needParkBrake) add("Parking brake interlock")
    if (rateLimit && !new.rateLimit) add("Rate limit 1 per second")
    (blocked - new.blocked).forEach { add("Block ${it.label}") }
}

/** The Playground safety group of Settings. Saving asks twice when anything loosens. */
@Composable
fun SafetySettings(saved: Safety, onSave: (Safety) -> Unit) {
    var draft by remember(saved) { mutableStateOf(saved) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    var ask by remember { mutableStateOf(0) }
    Column {
        SafetyBanner(saved)
        Locked("Arm transmit each session", "Transmit stays off until armed on the Playground", "arm", saved.armRequired, draft.armRequired, "arm" in revealed,
            onReveal = { revealed = revealed + "arm" }) { draft = draft.copy(armRequired = it) }
        Locked("Hold 1 s to send", "Every send needs a one-second hold", "hold", saved.holdRequired, draft.holdRequired, "hold" in revealed,
            onReveal = { revealed = revealed + "hold" }) { draft = draft.copy(holdRequired = it) }
        Text("INTERLOCKS", color = Palette.TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        Check("Road speed zero", "From CCVS; missing counts as failed", draft.needSpeedZero) { draft = draft.copy(needSpeedZero = it) }
        Check("Parking brake set", "From CCVS; missing counts as failed", draft.needParkBrake) { draft = draft.copy(needParkBrake = it) }
        Check("Rate limit 1 per second", "", draft.rateLimit) { draft = draft.copy(rateLimit = it) }
        Text("BLOCKED GROUPS", color = Palette.TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        BlockGroup.entries.forEach { g ->
            Check(g.label, "PGN ${g.pgns.sorted().joinToString(", ")}", g in draft.blocked) { on -> draft = draft.copy(blocked = if (on) draft.blocked + g else draft.blocked - g) }
        }
        Row(Modifier.padding(top = 10.dp)) {
            Button(onClick = { if (saved.loosens(draft)) ask = 1 else onSave(draft) }, enabled = draft != saved,
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent)) { Text("Save") }
            if (draft != saved) TextButton(onClick = { draft = saved }) { Text("Undo changes") }
        }
    }
    val off = saved.offList(draft)
    if (ask == 1) AlertDialog(
        onDismissRequest = { ask = 0 },
        title = { Text("Loosen Playground safety?") },
        text = { Text("This turns off:\n" + off.joinToString("\n") { "• $it" }) },
        confirmButton = { TextButton(onClick = { ask = 2 }) { Text("Continue", color = Palette.Red) } },
        dismissButton = { TextButton(onClick = { ask = 0 }) { Text("Cancel") } },
    )
    if (ask == 2) AlertDialog(
        onDismissRequest = { ask = 0 },
        title = { Text("Are you sure?") },
        text = { Text("Frames sent from the Playground can change how the vehicle behaves. Only loosen safety on a parked vehicle you are allowed to test.") },
        confirmButton = { TextButton(onClick = { ask = 0; onSave(draft); revealed = emptySet() }) { Text("Turn off", color = Palette.Red) } },
        dismissButton = { TextButton(onClick = { ask = 0 }) { Text("Cancel") } },
    )
}

/**
 * A safety shown locked while on: greyed, no switch, no hint. A 5-second hold reveals its switch.
 * When it is already off (saved), the switch shows so it can be turned back on.
 */
@Composable
private fun Locked(title: String, sub: String, key: String, savedOn: Boolean, on: Boolean, revealed: Boolean, onReveal: () -> Unit, set: (Boolean) -> Unit) {
    val progress = remember(key) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val locked = savedOn && !revealed
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(bottom = 4.dp)
            .background(Palette.Surface, RoundedCornerShape(10.dp))
            .holdToConfirm(5000, progress, scope, enabled = locked, onDone = onReveal)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (locked) Palette.TextDim else Palette.Text, fontSize = 15.sp)
            Text(sub, color = Palette.TextDim, fontSize = 12.sp)
        }
        if (locked) Box(contentAlignment = Alignment.Center) {
            if (progress.value > 0f) CircularProgressIndicator(progress = { progress.value }, color = Palette.Amber, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = Palette.TextDim, modifier = Modifier.size(18.dp))
        } else Switch(checked = on, onCheckedChange = set, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent))
    }
}

@Composable
private fun Check(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 4.dp).background(Palette.Surface, RoundedCornerShape(10.dp)).clickable { set(!on) }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontSize = 14.sp)
            if (sub.isNotEmpty()) Text(sub, color = Palette.TextDim, fontSize = 11.sp)
        }
        Checkbox(checked = on, onCheckedChange = set, colors = CheckboxDefaults.colors(checkedColor = Palette.Accent))
    }
}
