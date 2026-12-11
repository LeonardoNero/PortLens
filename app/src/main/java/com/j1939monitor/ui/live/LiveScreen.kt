package com.j1939monitor.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.model.LiveSnapshot
import com.j1939monitor.model.ModuleRow
import com.j1939monitor.model.PgnRow
import com.j1939monitor.model.SpnRow
import com.j1939monitor.ui.Placeholder
import com.j1939monitor.ui.theme.Palette

private val Mono = FontFamily.Monospace

@Composable
private fun <T : Any> rememberSavedSet(): MutableState<Set<T>> = rememberSaveable(
    saver = listSaver(save = { it.value.toList() }, restore = { mutableStateOf(it.toSet()) }),
) { mutableStateOf(emptySet()) }

private fun pgnKey(sa: Int, pgn: Int): Long = (sa.toLong() shl 32) or pgn.toLong()

/** Modules and PGNs matching [q]; when searching, everything shown is expanded. */
internal fun filterModules(modules: List<ModuleRow>, q: String): List<ModuleRow> {
    val query = q.trim().lowercase()
    if (query.isEmpty()) return modules
    fun hit(vararg s: String) = s.any { it.lowercase().contains(query) }
    return modules.mapNotNull { m ->
        if (hit(m.name, m.sa.toString())) return@mapNotNull m
        val pgns = m.pgns.mapNotNull { p ->
            if (hit(p.acronym, p.name, p.pgn.toString())) p
            else p.spns.filter { hit(it.name, it.spn.toString()) }.takeIf { it.isNotEmpty() }?.let { p.copy(spns = it) }
        }
        if (pgns.isEmpty()) null else m.copy(pgns = pgns)
    }
}

@Composable
fun LiveScreen(snap: LiveSnapshot?, message: String?, highlightChanged: Boolean, modifier: Modifier = Modifier, phone: Set<Int> = emptySet(), onFilterLog: (String) -> Unit = {}) {
    // Saved state sits above the empty check so a source restart (null snapshot) never drops it.
    var query by rememberSaveable { mutableStateOf("") }
    var openModules by rememberSavedSet<Int>()
    var openPgns by rememberSavedSet<Long>()
    val listState = rememberLazyListState()
    if (snap == null) {
        Placeholder(message ?: "Connecting…", if (message == null) "Waiting for the first frames" else "Choose Simulated vehicle in Settings to see data now.", modifier)
        return
    }
    val compact by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 48 } }
    val searching = query.isNotBlank()
    val modules = filterModules(snap.modules, query)

    Column(modifier.fillMaxSize()) {
        LiveHeader(snap, compact)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            placeholder = { Text("Search modules, PGNs, SPNs", color = Palette.TextDim) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Palette.TextDim) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Divider,
                focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text,
            ),
        )
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            items(modules, key = { it.sa }) { m ->
                val open = searching || m.sa in openModules
                ModuleCard(
                    m = m,
                    phone = m.sa in phone,
                    open = open,
                    onToggle = { openModules = if (m.sa in openModules) openModules - m.sa else openModules + m.sa },
                    isPgnOpen = { p -> searching || pgnKey(m.sa, p) in openPgns },
                    onTogglePgn = { p ->
                        val k = pgnKey(m.sa, p)
                        openPgns = if (k in openPgns) openPgns - k else openPgns + k
                    },
                    highlightChanged = highlightChanged,
                    onFilterLog = onFilterLog,
                )
            }
        }
    }
}

@Composable
private fun ModuleCard(
    m: ModuleRow,
    phone: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
    isPgnOpen: (Int) -> Boolean,
    onTogglePgn: (Int) -> Unit,
    highlightChanged: Boolean,
    onFilterLog: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Palette.Surface, RoundedCornerShape(12.dp))) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).combinedClickable(onClick = onToggle, onLongClick = { onFilterLog("sa=${m.sa}") }).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(m.sa.toString(), color = Palette.Accent, fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.name, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    // The phone itself is sending as this address (module emulation).
                    if (phone) Text("PHONE", color = Palette.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = Mono,
                        modifier = Modifier.padding(start = 6.dp).border(1.dp, Palette.Amber, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
                }
                Text("${m.pgns.size} PGNs  ·  ${"%.0f".format(m.msgPerSec)} msg/s", color = Palette.TextDim, fontSize = 12.sp, fontFamily = Mono)
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (open) "Collapse" else "Expand", tint = Palette.TextDim)
        }
        if (open) {
            m.pgns.forEach { p ->
                HorizontalDivider(color = Palette.Divider)
                PgnBlock(p, isPgnOpen(p.pgn), { onTogglePgn(p.pgn) }, highlightChanged) { onFilterLog("sa=${m.sa} pgn=${p.pgn}") }
            }
        }
    }
}

@Composable
private fun PgnBlock(p: PgnRow, open: Boolean, onToggle: () -> Unit, highlightChanged: Boolean, onLongPress: () -> Unit) {
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = { if (p.spns.isNotEmpty()) onToggle() }, onLongClick = onLongPress).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.acronym, color = Palette.Accent, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(76.dp), maxLines = 1)
            Text(p.name, color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("${"%.1f".format(p.hz)} Hz", color = Palette.TextDim, fontFamily = Mono, fontSize = 12.sp)
        }
        Text(
            buildAnnotatedString {
                val shown = p.bytes.take(8)
                shown.forEachIndexed { i, b ->
                    val hot = highlightChanged && p.changed.getOrElse(i) { false }
                    withStyle(SpanStyle(color = if (hot) Palette.Amber else Palette.Text)) { append("%02X".format(b)) }
                    if (i < shown.lastIndex) append(" ")
                }
                if (p.bytes.size > 8) withStyle(SpanStyle(color = Palette.TextDim)) { append("  +${p.bytes.size - 8} bytes") }
            },
            fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, start = 76.dp),
        )
        if (p.alsoFrom.isNotEmpty()) {
            Text("also from SA ${p.alsoFrom.joinToString(", ")}", color = Palette.TextDim, fontSize = 11.sp, modifier = Modifier.padding(start = 76.dp, top = 2.dp))
        }
        if (open) p.spns.forEach { SpnLine(it) }
    }
}

@Composable
private fun SpnLine(s: SpnRow) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.name, color = if (s.available) Palette.Text else Palette.TextDim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("SPN ${s.spn}" + if (s.min.isNotEmpty()) "  ·  min ${s.min}  ·  max ${s.max}" else "", color = Palette.TextDim, fontSize = 11.sp, fontFamily = Mono)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (s.available && s.unit.isNotEmpty()) "${s.value} ${s.unit}" else s.value,
            color = if (s.available) Palette.Text else Palette.TextDim,
            fontFamily = Mono, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        )
    }
}
