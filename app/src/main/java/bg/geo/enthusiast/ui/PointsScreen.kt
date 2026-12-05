package bg.geo.enthusiast.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.SavedPoint
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.geo.Format

@Composable
fun PointsScreen(openTab: (Int) -> Unit) {
    val ctx = LocalContext.current
    val list = Points.list
    var open by remember { mutableStateOf<Long?>(null) }
    var edit by remember { mutableStateOf<SavedPoint?>(null) }
    var delete by remember { mutableStateOf<SavedPoint?>(null) }

    if (list.isEmpty()) {
        Hint("Още няма запазени точки. Запазват се от „Позиция“, от картата или от конвертора.", size = 14.sp)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { Points.shareCsv(ctx, list) }, modifier = Modifier.weight(1f)) { Text("Експорт CSV (${list.size})") }
    }
    for (p in list.asReversed()) {
        val pos = remember(p) { Bgs.position(p.latLon, p.h) }
        val expanded = open == p.id
        Card(
            Modifier
                .fillMaxWidth()
                .clickable { open = if (expanded) null else p.id },
            colors = CardDefaults.cardColors(containerColor = if (Points.targetId == p.id) GoldBg else CardBg),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Text(p.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text(Points.date(p.time), color = Muted, fontSize = 12.sp)
                }
                Text(
                    "X ${Format.m(pos.kk.north, 2)}  Y ${Format.m(pos.kk.east, 2)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                )
                val sub = listOfNotNull(
                    pos.heights?.baltic?.let { "H ${Format.m(it, 2)} m" },
                    pos.zone?.zone?.label,
                    p.accuracy?.let { "±${Format.m(it.toDouble(), 1)} m" },
                    if (p.count > 1) "${p.count} изм." else null,
                ).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 13.sp)
                if (p.note.isNotBlank()) Text(p.note, fontSize = 13.sp)
                if (expanded) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Button(onClick = { Points.targetId = p.id; openTab(0) }, modifier = Modifier.weight(1f)) { Text("Навигирай", fontSize = 13.sp) }
                        OutlinedButton(onClick = { Points.shareText(ctx, Points.shareText(p)) }, modifier = Modifier.weight(1f)) { Text("Сподели", fontSize = 13.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { MapFocus.request(p.lat, p.lon); openTab(2) }, modifier = Modifier.weight(1f)) { Text("На картата", fontSize = 13.sp) }
                        OutlinedButton(onClick = { edit = p }, modifier = Modifier.weight(1f)) { Text("Промени", fontSize = 13.sp) }
                        OutlinedButton(onClick = { delete = p }, modifier = Modifier.weight(1f)) { Text("Изтрий", fontSize = 13.sp, color = Red) }
                    }
                    PositionCards(pos, p.accuracy, p.verticalAccuracy)
                }
            }
        }
    }

    edit?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        var note by remember(p.id) { mutableStateOf(p.note) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text("Промени точка") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Име") }, singleLine = true)
                    OutlinedTextField(note, { note = it }, label = { Text("Бележка") })
                }
            },
            confirmButton = { Button(onClick = { Points.update(p.copy(name = name, note = note)); edit = null }) { Text("Запази") } },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Откажи") } },
        )
    }
    delete?.let { p ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Изтриване") },
            text = { Text("Да се изтрие ли точка ${p.name}?") },
            confirmButton = { Button(onClick = { Points.delete(p.id); delete = null }) { Text("Изтрий") } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Откажи") } },
        )
    }
}
