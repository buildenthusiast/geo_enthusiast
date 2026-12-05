package bg.geo.enthusiast.ui

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.SavedPoint
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.geo.LatLon
import bg.geo.enthusiast.geo.Plane
import bg.geo.enthusiast.geo.Zone1970

private enum class Input(val label: String, val a: String, val b: String) {
    GEO("Географски", "Ширина φ (°)", "Дължина λ (°)"),
    KK("КК2005", "X (север)", "Y (изток)"),
    UTM34("UTM 34N", "N", "E"),
    UTM35("UTM 35N", "N", "E"),
    K3("1970 К-3", "X", "Y"),
    K5("1970 К-5", "X", "Y"),
    K7("1970 К-7", "X", "Y"),
    K9("1970 К-9", "X", "Y"),
}

private enum class HeightInput(val label: String) { NONE("без"), BALTIC("Балтийска"), EVRF("EVRF2007"), ELLIPSOIDAL("елипсоидна") }

/** Приема 42.7589, 42,7589 и 42°45'32.4" / 42 45 32.4. */
private fun parseNumber(s: String, angle: Boolean): Double? {
    val t = s.trim().replace(',', '.')
    t.toDoubleOrNull()?.let { return it }
    if (!angle) return null
    val parts = Regex("[-+]?[0-9]+(?:\\.[0-9]+)?").findAll(t).map { it.value.toDouble() }.toList()
    if (parts.isEmpty() || parts.size > 3) return null
    val sign = if (t.startsWith("-")) -1 else 1
    val d = kotlin.math.abs(parts[0])
    val m = parts.getOrElse(1) { 0.0 }
    val sec = parts.getOrElse(2) { 0.0 }
    return sign * (d + m / 60 + sec / 3600)
}

@Composable
fun ConverterScreen() {
    val ctx = LocalContext.current
    var input by rememberSaveable { mutableStateOf(Input.KK) }
    var a by rememberSaveable { mutableStateOf("") }
    var b by rememberSaveable { mutableStateOf("") }
    var hType by rememberSaveable { mutableStateOf(HeightInput.NONE) }
    var h by rememberSaveable { mutableStateOf("") }

    SmallLabel("Входна система")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in Input.entries) FilterChip(selected = input == i, onClick = { input = i }, label = { Text(i.label) })
    }
    val number = KeyboardOptions(keyboardType = if (input == Input.GEO) KeyboardType.Text else KeyboardType.Decimal)
    OutlinedTextField(a, { a = it }, label = { Text(input.a) }, singleLine = true, keyboardOptions = number, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(b, { b = it }, label = { Text(input.b) }, singleLine = true, keyboardOptions = number, modifier = Modifier.fillMaxWidth())

    SmallLabel("Височина")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in HeightInput.entries) FilterChip(selected = hType == i, onClick = { hType = i }, label = { Text(i.label) })
    }
    if (hType != HeightInput.NONE) {
        OutlinedTextField(h, { h = it }, label = { Text("Височина (m)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
    }

    val va = parseNumber(a, input == Input.GEO)
    val vb = parseNumber(b, input == Input.GEO)
    if (va == null || vb == null) {
        if (a.isNotBlank() || b.isNotBlank()) Hint("Въведи двете стойности като числа.", color = Red)
        else Hint("Въведи координати в избраната система. В България X е на север, Y на изток. Ъглите може да са в градуси (42.7589) или в градуси, минути и секунди (42 45 32.4).")
        return
    }
    val geo: LatLon? = runCatching {
        when (input) {
            Input.GEO -> LatLon(va, vb)
            Input.KK -> Bgs.fromKk(Plane(va, vb))
            Input.UTM34 -> Bgs.fromUtm(34, Plane(va, vb))
            Input.UTM35 -> Bgs.fromUtm(35, Plane(va, vb))
            Input.K3 -> Bgs.from1970(Zone1970.K3, Plane(va, vb))
            Input.K5 -> Bgs.from1970(Zone1970.K5, Plane(va, vb))
            Input.K7 -> Bgs.from1970(Zone1970.K7, Plane(va, vb))
            Input.K9 -> Bgs.from1970(Zone1970.K9, Plane(va, vb))
        }
    }.getOrNull()
    if (geo == null || geo.lat.isNaN() || geo.lon.isNaN() || geo.lat !in -90.0..90.0) {
        Hint("Тези координати са извън обхвата на системата.", color = Red)
        return
    }
    if (geo.lat !in 40.0..45.5 || geo.lon !in 21.0..30.0) Banner("Точката е извън България. Провери дали стойностите не са разменени (X е на север).")

    val hv = h.trim().replace(',', '.').toDoubleOrNull()
    val ellipsoidal = if (hv == null) null else when (hType) {
        HeightInput.NONE -> null
        HeightInput.ELLIPSOIDAL -> hv
        HeightInput.EVRF -> Bgs.ellipsoidalFromEvrf(geo, hv)
        HeightInput.BALTIC -> Bgs.ellipsoidalFromBaltic(geo, hv)
    }
    val pos = Bgs.position(geo, ellipsoidal)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            Points.add(
                SavedPoint(
                    id = System.currentTimeMillis(),
                    name = Points.nextName(),
                    time = System.currentTimeMillis(),
                    lat = geo.lat,
                    lon = geo.lon,
                    h = ellipsoidal,
                    accuracy = null,
                    verticalAccuracy = null,
                    count = 1,
                    note = "от конвертора (${input.label})",
                ),
            )
            Toast.makeText(ctx, "Точката е запазена", Toast.LENGTH_SHORT).show()
        }, modifier = Modifier.weight(1f)) { Text("Запази точка") }
        OutlinedButton(onClick = { MapFocus.request(geo.lat, geo.lon); ConverterNav.openMap() }, modifier = Modifier.weight(1f)) { Text("На картата") }
    }
    PositionCards(pos)
}

/** Връзка към навигацията, за да може конверторът да отвори картата. */
object ConverterNav {
    var openMap: () -> Unit = {}
}
