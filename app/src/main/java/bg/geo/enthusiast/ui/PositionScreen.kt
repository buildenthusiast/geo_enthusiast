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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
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
import bg.geo.enthusiast.gps.Gps
import kotlinx.coroutines.delay

@Composable
fun PositionScreen(hasPermission: Boolean, askPermission: () -> Unit) {
    val ctx = LocalContext.current
    if (!hasPermission) {
        Banner("Приложението има нужда от достъп до точното местоположение, за да чете GPS.")
        Button(onClick = askPermission, modifier = Modifier.fillMaxWidth()) { Text("Разреши местоположение") }
        return
    }
    if (!Gps.enabled) {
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

    StatusCard(live, tick)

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
private fun StatusCard(live: Fix?, @Suppress("UNUSED_PARAMETER") tick: Long) {
    Section("GPS") {
        if (live == null) {
            Text("Търсене на сателити…", fontSize = 16.sp)
        } else {
            val age = Gps.ageSeconds(live)
            val acc = live.accuracy
            val color = when {
                acc == null -> Muted
                acc <= 5 -> Green
                acc <= 15 -> Gold
                else -> Red
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    acc?.let { "±${Format.m(it.toDouble(), 1)} m" } ?: "—",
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
    val a = Lambert.BGS2005.forward(here.latLon)
    val b = Lambert.BGS2005.forward(t.latLon)
    val (dist, az) = distanceAzimuth(a, b)
    Section("Към точка ${t.name}", highlight = true, trailing = {
        TextButton(onClick = { Points.targetId = null }) { Text("Спри", fontSize = 13.sp) }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (dist < 1000) "${Format.m(dist, 1)} m" else "${Format.m(dist / 1000, 3)} km",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            // Стрелка по азимута спрямо север (не по посоката на телефона).
            Text("↑", fontSize = 30.sp, color = Gold, modifier = Modifier.rotate(az.toFloat()).padding(horizontal = 8.dp))
            Text("${Format.m(az, 0)}°", fontSize = 18.sp)
        }
        Hint("Азимутът е спрямо севера на картата (Кадастрална система). ΔX ${Format.signed(b.north - a.north, 2)}  ΔY ${Format.signed(b.east - a.east, 2)}")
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
