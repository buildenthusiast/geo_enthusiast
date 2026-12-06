package bg.geo.enthusiast.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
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
import bg.geo.enthusiast.geo.CoordSystem
import bg.geo.enthusiast.geo.Format
import bg.geo.enthusiast.geo.ImportParser
import android.widget.Toast
import androidx.compose.foundation.verticalScroll

@Composable
fun PointsScreen(openTab: (Int) -> Unit) {
    val ctx = LocalContext.current
    val all = Points.list
    var open by remember { mutableStateOf<Long?>(null) }
    var edit by remember { mutableStateOf<SavedPoint?>(null) }
    var delete by remember { mutableStateOf<SavedPoint?>(null) }
    var deleteGroup by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf<ImportFile?>(null) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importing = readImportFile(ctx, uri)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Text("Внеси CSV/DXF") }
        Button(onClick = { Points.shareCsv(ctx, if (group == null) all else all.filter { it.group == group }) }, enabled = all.isNotEmpty(), modifier = Modifier.weight(1f)) {
            Text("Експорт CSV")
        }
    }
    if (all.isEmpty()) {
        Hint("Още няма точки. Запазват се от „Позиция“, картата, измерването и конвертора, или се внасят от CSV/TXT (име X Y H) и DXF.", size = 14.sp)
    }
    val groups = all.map { it.group }.filter { it.isNotEmpty() }.distinct()
    if (groups.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = group == null, onClick = { group = null }, label = { Text("Всички (${all.size})") })
            for (g in groups) FilterChip(selected = group == g, onClick = { group = g }, label = { Text("$g (${all.count { it.group == g }})") })
        }
    }
    val list = if (group == null) all else all.filter { it.group == group }
    group?.let { g ->
        val left = list.count { !it.found }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                Points.targetId = (list.firstOrNull { !it.found } ?: list.firstOrNull())?.id
                openTab(0)
            }, enabled = list.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Трасирай ($left остават)") }
            OutlinedButton(onClick = { deleteGroup = g }, modifier = Modifier.weight(1f)) { Text("Изтрий групата", color = Red) }
        }
    }

    for (p in list.asReversed()) {
        val pos = remember(p) { Bgs.position(p.latLon, p.h) }
        val expanded = open == p.id
        Card(
            Modifier
                .fillMaxWidth()
                .clickable { open = if (expanded) null else p.id },
            colors = CardDefaults.cardColors(containerColor = if (Points.targetId == p.id) AccentBg else CardBg),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Text((if (p.found) "✓ " else "") + p.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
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
    deleteGroup?.let { g ->
        AlertDialog(
            onDismissRequest = { deleteGroup = null },
            title = { Text("Изтриване на група") },
            text = { Text("Да се изтрият ли всички ${all.count { it.group == g }} точки от „$g“?") },
            confirmButton = { Button(onClick = { Points.deleteGroup(g); deleteGroup = null; group = null }) { Text("Изтрий") } },
            dismissButton = { TextButton(onClick = { deleteGroup = null }) { Text("Откажи") } },
        )
    }
    importing?.let { f -> ImportDialog(f, close = { importing = null }, done = { g -> importing = null; group = g }) }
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

class ImportFile(val name: String, val text: String)

private fun readImportFile(ctx: Context, uri: Uri): ImportFile? = runCatching {
    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "файл"
    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    // Българските файлове често са в Windows-1251.
    val utf = String(bytes, Charsets.UTF_8)
    val text = if (utf.contains('\uFFFD')) String(bytes, charset("windows-1251")) else utf
    ImportFile(name, text)
}.getOrNull()

private enum class HeightKind(val label: String) { BALTIC("Балтийска"), EVRF("EVRF2007"), ELLIPSOIDAL("елипсоидна"), NONE("без височина") }

@Composable
private fun ImportDialog(f: ImportFile, close: () -> Unit, done: (String) -> Unit) {
    val ctx = LocalContext.current
    var system by rememberSaveable { mutableStateOf(CoordSystem.KK2005) }
    var hk by rememberSaveable { mutableStateOf(HeightKind.BALTIC) }
    val isDxf = f.name.lowercase().endsWith(".dxf") || f.text.contains("\nENTITIES")
    val parsed = remember(f, system) { if (isDxf) ImportParser.dxf(f.text, system) else ImportParser.csv(f.text, system) }
    val converted = remember(parsed, system) { parsed.points.map { it to system.toGeo(it.north, it.east) } }
    val ok = converted.count { it.second != null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Внасяне: ${f.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallLabel("Координатна система във файла")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in CoordSystem.entries) FilterChip(selected = system == c, onClick = { system = c }, label = { Text(c.label) })
                }
                SmallLabel("Височините във файла са")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (h in HeightKind.entries) FilterChip(selected = hk == h, onClick = { hk = h }, label = { Text(h.label) })
                }
                Text("Намерени точки: ${parsed.points.size}, в обхвата: $ok" + (if (parsed.skipped > 0) ", пропуснати редове: ${parsed.skipped}" else ""))
                if (parsed.swapped) Text("X и Y бяха разменени във файла и са оправени.", color = Accent, fontSize = 13.sp)
                if (parsed.points.isNotEmpty() && ok == 0) Text("Нито една точка не е в обхвата на избраната система. Избери друга система.", color = Red, fontSize = 13.sp)
                for ((r, g) in converted.take(4)) {
                    Text(
                        "${r.name}: ${Format.m(r.north, 2)} ${Format.m(r.east, 2)}" + (r.h?.let { " H ${Format.m(it, 2)}" } ?: "") +
                            (if (g == null) " (извън обхвата)" else ""),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                }
                Hint("CSV/TXT: по ред „име X Y H“ (H по желание), разделител ; , табулация или интервал. DXF: точки (POINT) и блокове (INSERT); името е от най-близкия текст.")
            }
        },
        confirmButton = {
            Button(onClick = {
                val now = System.currentTimeMillis()
                val group = f.name.substringBeforeLast('.')
                val pts = converted.mapIndexedNotNull { i, (r, g) ->
                    g ?: return@mapIndexedNotNull null
                    val h = r.h?.let { v ->
                        when (hk) {
                            HeightKind.BALTIC -> Bgs.ellipsoidalFromBaltic(g, v)
                            HeightKind.EVRF -> Bgs.ellipsoidalFromEvrf(g, v)
                            HeightKind.ELLIPSOIDAL -> v
                            HeightKind.NONE -> null
                        }
                    }
                    SavedPoint(
                        id = now + i, name = r.name, time = now, lat = g.lat, lon = g.lon, h = h,
                        accuracy = null, verticalAccuracy = null, count = 1, note = "", group = group,
                    )
                }
                Points.addAll(pts)
                Toast.makeText(ctx, "Внесени ${pts.size} точки", Toast.LENGTH_SHORT).show()
                done(group)
            }, enabled = ok > 0) { Text("Внеси $ok") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Откажи") } },
    )
}
