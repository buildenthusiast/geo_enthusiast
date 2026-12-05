package bg.geo.enthusiast.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.SavedPoint
import bg.geo.enthusiast.geo.Format
import bg.geo.enthusiast.geo.Lambert
import bg.geo.enthusiast.geo.LatLon
import bg.geo.enthusiast.geo.Measure
import bg.geo.enthusiast.gps.Gps
import kotlin.math.hypot

/** Текущото измерване (общо за екрана „Измерване“ и картата). */
object MeasureState {
    var vertices by mutableStateOf<List<LatLon>>(emptyList())
    /** Автоматично добавяне на връх при ходене. */
    var walking by mutableStateOf(false)
    var step by mutableStateOf(5.0)
    /** Добавяне на върхове с докосване на картата. */
    var onMap by mutableStateOf(false)

    fun add(p: LatLon) {
        vertices = vertices + p
    }

    fun undo() {
        vertices = vertices.dropLast(1)
    }

    fun clear() {
        vertices = emptyList()
        walking = false
    }
}

@Composable
fun MeasureScreen(openMap: () -> Unit) {
    val ctx = LocalContext.current
    val fix = Gps.average?.fix ?: Gps.fix
    val v = MeasureState.vertices

    // Автоматично: нов връх, когато си се отдалечил на „стъпка“ метра от последния.
    LaunchedEffect(Gps.fix, MeasureState.walking) {
        val f = Gps.fix ?: return@LaunchedEffect
        if (!MeasureState.walking) return@LaunchedEffect
        val last = MeasureState.vertices.lastOrNull()
        if (last == null) {
            MeasureState.add(f.latLon)
        } else {
            val a = Lambert.BGS2005.forward(last)
            val b = Lambert.BGS2005.forward(f.latLon)
            if (hypot(a.north - b.north, a.east - b.east) >= MeasureState.step) MeasureState.add(f.latLon)
        }
    }

    val m = Measure.of(v)
    Section("Резултат", highlight = true) {
        Text("Върхове: ${v.size}", color = Muted, fontSize = 13.sp)
        if (v.size >= 3) {
            Text("${Format.m(m.area, 1)} m²", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("${Format.m(m.area / 1000, 3)} дка  ·  ${Format.m(m.area / 10000, 4)} ha", fontSize = 18.sp)
            ValueRow("Обиколка", "${Format.m(m.perimeter, 2)} m")
        }
        if (v.size >= 2) ValueRow("Дължина на линията", "${Format.m(m.length, 2)} m")
        if (v.size < 2) Hint("Добави поне 2 върха за разстояние и 3 за площ.")
    }

    Section("По GPS") {
        Hint("Застани на всеки ъгъл и натисни „Добави връх“. За по-добра точност осредни позицията от екрана „Позиция“ преди всеки ъгъл.")
        Button(onClick = { fix?.let { MeasureState.add(it.latLon) } }, enabled = fix != null, modifier = Modifier.fillMaxWidth()) {
            Text("Добави връх" + (fix?.accuracy?.let { " (±${Format.m(it.toDouble(), 1)} m)" } ?: ""))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = MeasureState.walking, onClick = { MeasureState.walking = !MeasureState.walking },
                label = { Text(if (MeasureState.walking) "Записва при ходене" else "Запис при ходене") })
            for (s in listOf(2.0, 5.0, 10.0)) {
                FilterChip(selected = MeasureState.step == s, onClick = { MeasureState.step = s }, label = { Text("${s.toInt()} m") })
            }
        }
    }

    Section("По картата") {
        Hint("Включи и докосвай картата по контура. Точността зависи от картата.")
        Button(onClick = { MeasureState.onMap = true; openMap() }, modifier = Modifier.fillMaxWidth()) { Text("Измервай на картата") }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { MeasureState.undo() }, enabled = v.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Отмени връх") }
        OutlinedButton(onClick = { MeasureState.clear() }, enabled = v.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Изчисти") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val now = System.currentTimeMillis()
            val group = "Измерване ${Points.date(now)}"
            v.forEachIndexed { i, p ->
                Points.add(
                    SavedPoint(
                        id = now + i, name = "В${i + 1}", time = now, lat = p.lat, lon = p.lon, h = null,
                        accuracy = null, verticalAccuracy = null, count = 1, note = "", group = group,
                    ),
                )
            }
            Toast.makeText(ctx, "Върховете са запазени като точки", Toast.LENGTH_SHORT).show()
        }, enabled = v.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Запази върховете") }
        OutlinedButton(onClick = { Points.shareText(ctx, shareText(v)) }, enabled = v.size >= 2, modifier = Modifier.weight(1f)) { Text("Сподели") }
    }

    if (v.isNotEmpty()) {
        SmallLabel("Върхове (БГС2005 Кадастрална)")
        v.forEachIndexed { i, p ->
            val k = Lambert.BGS2005.forward(p)
            ValueRow("В${i + 1}", "${Format.m(k.north, 2)}  ${Format.m(k.east, 2)}", copyText = "${Format.m(k.north)} ${Format.m(k.east)}")
        }
    }
    Hint("Площта е в равнината на Кадастралната система с поправка за мащаба на проекцията, тоест хоризонтална площ. С телефонен GPS грешката при парцел 1 дка е обикновено 2–5 %.")
}

private fun shareText(v: List<LatLon>): String = buildString {
    val m = Measure.of(v)
    if (v.size >= 3) {
        appendLine("Площ: ${Format.m(m.area, 1)} m² (${Format.m(m.area / 1000, 3)} дка)")
        appendLine("Обиколка: ${Format.m(m.perimeter, 2)} m")
    } else {
        appendLine("Дължина: ${Format.m(m.length, 2)} m")
    }
    appendLine("Върхове, БГС2005 Кадастрална (X Y):")
    v.forEachIndexed { i, p ->
        val k = Lambert.BGS2005.forward(p)
        appendLine("В${i + 1} ${Format.m(k.north)} ${Format.m(k.east)}")
    }
}.trimEnd()
