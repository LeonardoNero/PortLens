package com.j1939monitor.ui.baseline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.j1939monitor.decode.SaNames
import com.j1939monitor.decode.SpnTable
import com.j1939monitor.decode.Units
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette

private fun mod(sa: Int) = "${SaNames.name(sa)} (SA $sa)"
private fun pgn(p: Int) = SpnTable.info(p).let { (a, n) -> if (a == "?" || a == "PDU1") "PGN $p" else "$a · $n" }

@Composable
fun BaselineScreen(vm: BusViewModel, modifier: Modifier = Modifier) {
    val st by vm.baselineState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = st
    if (s == null) {
        Placeholder("No baseline yet", "Record a known-good truck, then tap Set as baseline in Recordings.", modifier)
        return
    }
    val d = s.diff
    val us = settings.usUnits
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text("Compared with ${s.name.removeSuffix(".csv")}", color = Palette.TextDim, fontSize = 13.sp)
            s.error?.let { Text(it, color = Palette.Red, fontSize = 13.sp) }
            if (d == null && s.error == null) Text("Reading the baseline…", color = Palette.TextDim, fontSize = 13.sp)
        }
        if (d == null) return@LazyColumn
        item {
            Row(Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(12.dp)).padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Count("Missing", d.missingModules.size + d.missingPgns.size, Palette.Red)
                Count("New", d.newModules.size + d.newPgns.size, Palette.Amber)
                Count("Rate", d.rateChanges.size, Palette.Amber)
                Count("Values", d.valueShifts.size, Palette.Amber)
            }
            if (d.total == 0) Text("No differences from the baseline.", color = Palette.Green, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        }
        group("Missing modules", d.missingModules) { Line(mod(it), "not heard", Palette.Red) }
        group("New modules", d.newModules) { Line(mod(it), "not in baseline", Palette.Amber) }
        group("Missing messages", d.missingPgns) { Line(pgn(it.second), "from SA ${it.first}", Palette.Red) }
        group("New messages", d.newPgns) { Line(pgn(it.second), "from SA ${it.first}", Palette.Amber) }
        group("Rate changes", d.rateChanges) { Line("${pgn(it.pgn)} · SA ${it.sa}", "%,d → %,d ms".format(it.baseUs / 1000, it.liveUs / 1000), Palette.Amber) }
        group("Value shifts", d.valueShifts) {
            val (b, u) = Units.show(it.base, it.unit, 0.1, us); val (l, _) = Units.show(it.live, it.unit, 0.1, us)
            Line("${it.name} · SA ${it.sa} · ${if (it.moving) "moving" else "stopped"}", "$b → $l $u", Palette.Amber)
        }
    }
}

private fun <T> androidx.compose.foundation.lazy.LazyListScope.group(title: String, xs: List<T>, row: @Composable (T) -> Unit) {
    if (xs.isEmpty()) return
    item { Text(title.uppercase(), color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp)) }
    items(xs) { row(it) }
}

@Composable
private fun Count(label: String, n: Int, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(n.toString(), color = if (n == 0) Palette.Green else color, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(label, color = Palette.TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun Line(left: String, right: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(left, color = Palette.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(right, color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
    }
}
