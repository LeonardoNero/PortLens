package com.j1939monitor.ui.dash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.j1939monitor.dash.GaugeKey
import com.j1939monitor.dash.NOT_ON_BUS
import com.j1939monitor.dash.PickerRow
import com.j1939monitor.ui.BusViewModel
import com.j1939monitor.ui.theme.Palette
import kotlinx.coroutines.delay

/** Tickbox list of every value seen on this bus, grouped by module. Done keeps the existing order and appends new picks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GaugePicker(current: List<GaugeKey>, vm: BusViewModel, onDone: (List<GaugeKey>) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rows by remember { mutableStateOf<List<PickerRow>>(emptyList()) }
    val picked = remember { mutableStateListOf<GaugeKey>().apply { addAll(current) } }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { while (true) { rows = vm.pickerRows(current); delay(1000) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pick values", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.Text, modifier = Modifier.weight(1f))
                TextButton(onClick = { onDone(picked.toList()) }) { Text("Done") }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Search values") },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            val q = query.trim().lowercase()
            val groups = rows.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.key.spn.toString().contains(q) || it.module.lowercase().contains(q) }
                .groupBy { if (it.module == NOT_ON_BUS) -1 else it.key.sa }
            LazyColumn(Modifier.fillMaxWidth()) {
                groups.forEach { (sa, list) ->
                    item(key = "h$sa") {
                        Text(
                            (if (list.first().module == NOT_ON_BUS) NOT_ON_BUS else "${list.first().module}  ·  SA $sa").uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = Palette.TextDim, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                        )
                    }
                    items(list, key = { it.key.encode() }) { r ->
                        val on = r.key in picked
                        Row(
                            Modifier.fillMaxWidth().clickable { if (on) picked.remove(r.key) else picked.add(r.key) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(on, onCheckedChange = { if (on) picked.remove(r.key) else picked.add(r.key) }, colors = CheckboxDefaults.colors(checkedColor = Palette.Accent))
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontSize = 14.sp, color = Palette.Text)
                                Text("SPN ${r.key.spn}", fontSize = 11.sp, color = Palette.TextDim, fontFamily = FontFamily.Monospace)
                            }
                            Text(r.reading, fontSize = 13.sp, color = Palette.Text, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}
