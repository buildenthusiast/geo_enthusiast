package bg.geo.enthusiast.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.SavedPoint
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.geo.Format
import bg.geo.enthusiast.geo.Lambert
import bg.geo.enthusiast.geo.distanceAzimuth
import bg.geo.enthusiast.gps.Fix
import bg.geo.enthusiast.gps.Compass
import bg.geo.enthusiast.gps.Gps
import kotlinx.coroutines.delay

@Composable
fun PositionScreen(hasPermission: Boolean, askPermission: () -> Unit, openReceiver: () -> Unit) {
    val ctx = LocalContext.current
    if (!hasPermission && !Gps.externalActive) {
        Banner("Приложението има нужда от достъп до точното местоположение, за да чете GPS.")
        Button(onClick = askPermission, modifier = Modifier.fillMaxWidth()) { Text("Разреши местоположение") }
        return
    }
    if (!Gps.enabled && !Gps.externalActive) {
        Banner("GPS е изключен. Включи „Местоположение“ в настройките на телефона.")
        OutlinedButton(onClick = {
            ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, modifier = Modifier.fillMaxWidth()) { Text("Отвори настройките") }
    }

    // Опреснява „преди N s“ всяка секунда.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            tick++
        }
    }

    val live = Gps.fix
    val avg = Gps.average
    val shown: Fix? = if (Gps.averaging || avg != null) avg?.fix ?: live else live

    StatusCard(live, tick, openReceiver)

    if (shown == null) {
        Hint("Изчаква се първото определяне. На открито това отнема от няколко секунди до минута.", size = 14.sp)
        return
    }

    AveragingCard()

    val pos = remember(shown) { Bgs.position(shown.latLon, shown.altitude) }

    Points.target?.let { t -> TargetCard(t, shown) }

    var saving by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { saving = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
            Text(" Запази точка")
        }
        OutlinedButton(onClick = {
            Points.shareText(ctx, Format.share(pos, null, shown.accuracy?.toDouble()))
        }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
            Text(" Сподели")
        }
    }

    PositionCards(pos, shown.accuracy, shown.verticalAccuracy)

    Hint(
        "Точност: телефонният GPS дава обикновено 2–5 m в хоризонтала и 5–15 m по височина, " +
            "затова сантиметрите и милиметрите са само изчислителни. За геодезическа точност е нужен " +
            "GNSS приемник с RTK корекции (напр. BULiPOS). WGS84 и БГС2005 се приемат за еднакви (разлика ~0.5 m).",
    )

    if (saving) SaveDialog(shown, avg?.count ?: 1) { saving = false }
}

@Composable
private fun StatusCard(live: Fix?, @Suppress("UNUSED_PARAMETER") tick: Long, openReceiver: () -> Unit) {
    Section(if (Gps.externalActive) "Външен приемник" else "GPS на телефона", trailing = {
        TextButton(onClick = openReceiver) { Text("Приемник", fontSize = 13.sp) }
    }) {
        if (live == null) {
            Text("Търсене на сателити…", fontSize = 16.sp)
        } else {
            val age = Gps.ageSeconds(live)
            val acc = live.accuracy
            val color = when {
                acc == null -> Muted
                acc <= 5f -> Green
                acc <= 15 -> Amber
                else -> Red
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    acc?.let { "±${Format.acc(it)} m" } ?: "—",
                    color = color,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text("Сателити ${Gps.satellitesUsed}/${Gps.satellitesSeen}", fontSize = 13.sp)
                    Text(if (age <= 2) "сега" else "преди $age s", color = if (age > 10) Red else Muted, fontSize = 13.sp)
                }
            }
            Gps.quality?.let { Text(it, color = if (it.startsWith("RTK Fix")) Green else Amber, fontSize = 14.sp) }
        }
    }
}

@Composable
private fun AveragingCard() {
    val avg = Gps.average
    Section("Осредняване", highlight = Gps.averaging) {
        when {
            Gps.averaging -> {
                Text("Записват се измервания: ${avg?.count ?: 0}", fontSize = 15.sp)
                avg?.let {
                    Hint("Разсейване ${Format.m(it.spread, 2)} m" + (it.heightSpread?.let { h -> ", по височина ${Format.m(h, 2)} m" } ?: ""))
                }
                Hint("Стой неподвижно над точката. Показват се осреднените координати.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { Gps.stopAveraging() }, modifier = Modifier.weight(1f)) { Text("Спри") }
                    OutlinedButton(onClick = { Gps.clearAverage() }, modifier = Modifier.weight(1f)) { Text("Откажи") }
                }
            }
            avg != null -> {
                Text("Осреднени ${avg.count} измервания, разсейване ${Format.m(avg.spread, 2)} m", fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Gps.clearAverage() }, modifier = Modifier.weight(1f)) { Text("Към живата позиция") }
                }
            }
            else -> {
                Hint("Събира измервания няколко минути и показва средното. Помага да се намали разсейването, когато стоиш на една точка.")
                OutlinedButton(onClick = { Gps.startAveraging() }, modifier = Modifier.fillMaxWidth()) { Text("Започни осредняване") }
            }
        }
    }
}

@Composable
private fun TargetCard(t: SavedPoint, here: Fix) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        Compass.start(ctx)
        onDispose { Compass.stop() }
    }
    val a = Lambert.BGS2005.forward(here.latLon)
    val b = Lambert.BGS2005.forward(t.latLon)
    val (dist, gridAz) = distanceAzimuth(a, b)
    // Истински азимут = азимут в мрежата + сближение на меридианите.
    val trueAz = (gridAz + Lambert.BGS2005.convergence(here.lon) + 360) % 360
    val heading = Compass.heading
    val close = dist <= maxOf(1.0, (here.accuracy ?: 3f).toDouble())
    Section("Трасиране: ${t.name}", highlight = true, trailing = {
        TextButton(onClick = { Points.targetId = null }) { Text("Спри", fontSize = 13.sp) }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (dist < 1000) "${Format.m(dist, if (dist < 10) 2 else 1)} m" else "${Format.m(dist / 1000, 3)} km",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (close) Green else Color.Unspecified,
                )
                if (close) Text("Тук си (в рамките на точността)", color = Green, fontSize = 14.sp)
                Text("Азимут ${Format.m(trueAz, 0)}° от север", color = Muted, fontSize = 13.sp)
            }
            // Стрелката сочи към точката спрямо телефона (ако има компас), иначе спрямо севера.
            val rot = if (heading != null) trueAz - heading else trueAz
            Text("⬆", fontSize = 64.sp, color = Accent, modifier = Modifier.rotate(rot.toFloat()))
        }
        val dN = b.north - a.north
        val dE = b.east - a.east
        Text(
            (if (dN >= 0) "На север " else "На юг ") + "${Format.m(kotlin.math.abs(dN), 2)} m   " +
                (if (dE >= 0) "на изток " else "на запад ") + "${Format.m(kotlin.math.abs(dE), 2)} m",
            fontSize = 15.sp,
        )
        val hHere = here.altitude?.let { Bgs.heights(here.latLon, it).baltic }
        val hThere = t.h?.let { Bgs.heights(t.latLon, it).baltic }
        if (hHere != null && hThere != null) {
            val dh = hThere - hHere
            Text("Височина: точката е " + (if (dh >= 0) "по-високо" else "по-ниско") + " с ${Format.m(kotlin.math.abs(dh), 2)} m", fontSize = 14.sp)
        }
        Hint(
            if (heading == null) "Няма компас: стрелката е спрямо севера." else
                "Дръж телефона хоризонтално, с горния край напред." + if (Compass.lowAccuracy) " Компасът е неточен: завърти телефона като осмица." else "",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                Points.update(t.copy(found = true))
                Points.targetId = Points.nextInGroup(t)?.id
            }, modifier = Modifier.weight(1f)) { Text(if (t.group.isNotEmpty()) "Намерена → следваща" else "Намерена") }
        }
    }
}

@Composable
private fun SaveDialog(fix: Fix, count: Int, close: () -> Unit) {
    var name by remember { mutableStateOf(Points.nextName()) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Запази точка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Име") }, singleLine = true)
                OutlinedTextField(note, { note = it }, label = { Text("Бележка") })
                if (count > 1) Hint("Ще се запази средното от $count измервания.")
            }
        },
        confirmButton = {
            Button(onClick = {
                Points.add(
                    SavedPoint(
                        id = System.currentTimeMillis(),
                        name = name.ifBlank { Points.nextName() },
                        time = System.currentTimeMillis(),
                        lat = fix.lat,
                        lon = fix.lon,
                        h = fix.altitude,
                        accuracy = fix.accuracy,
                        verticalAccuracy = fix.verticalAccuracy,
                        count = count,
                        note = note,
                    ),
                )
                close()
            }) { Text("Запази") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Откажи") } },
    )
}
