package bg.geo.enthusiast.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import bg.geo.enthusiast.data.Prefs
import bg.geo.enthusiast.gps.External
import bg.geo.enthusiast.gps.Gps

@Composable
fun ReceiverScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    fun btAllowed() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(btAllowed()) }
    var refresh by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = btAllowed()
        refresh++
    }

    OutlinedButton(onClick = back) { Text("← Назад") }
    Section("Външен GNSS приемник") {
        Hint(
            "Свързва RTK приемник по Bluetooth (сериен профил, NMEA). С корекции от BULiPOS или друга NTRIP мрежа " +
                "точността е 1–3 cm при „RTK Fix“. Приемникът трябва първо да е сдвоен в настройките на Android и да праща GGA (и по желание GST).",
        )
        Text(External.status, fontSize = 15.sp)
        Gps.quality?.let { Text("Решение: $it", color = if (it.startsWith("RTK Fix")) Green else Amber, fontSize = 15.sp) }
        if (!allowed) {
            Button(onClick = { ask.launch(Manifest.permission.BLUETOOTH_CONNECT) }, modifier = Modifier.fillMaxWidth()) { Text("Разреши Bluetooth") }
        } else if (External.connected) {
            OutlinedButton(onClick = { External.disconnect() }, modifier = Modifier.fillMaxWidth()) { Text("Прекъсни") }
        } else {
            val devices = remember(refresh, allowed) { External.pairedDevices(ctx) }
            if (devices.isEmpty()) Hint("Няма сдвоени Bluetooth устройства.")
            for (d in devices) {
                FilterChip(
                    selected = d.address == Prefs.btAddress,
                    onClick = { External.connect(ctx, d.address) },
                    label = { Text("${External.deviceName(d)}  ·  ${d.address}") },
                )
            }
        }
        if (External.lastNmea.isNotEmpty()) Hint(External.lastNmea, size = 11.sp)
    }

    var host by remember { mutableStateOf(Prefs.ntripHost) }
    var port by remember { mutableStateOf(Prefs.ntripPort) }
    var mount by remember { mutableStateOf(Prefs.ntripMount) }
    var user by remember { mutableStateOf(Prefs.ntripUser) }
    var pass by remember { mutableStateOf(Prefs.ntripPass) }
    Section("Корекции NTRIP (напр. BULiPOS)") {
        Hint("Данните за достъп (адрес, порт, точка за достъп, име и парола) се получават с абонамента за услугата. Те се пазят само на телефона.")
        OutlinedTextField(host, { host = it }, label = { Text("Адрес на сървъра") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(port, { port = it }, label = { Text("Порт") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.35f))
            OutlinedTextField(mount, { mount = it }, label = { Text("Точка за достъп") }, singleLine = true, modifier = Modifier.weight(0.65f))
        }
        OutlinedTextField(user, { user = it }, label = { Text("Потребител") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pass, { pass = it }, label = { Text("Парола") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Text("NTRIP: ${External.ntripStatus}" + if (External.ntripBytes > 0) " · ${External.ntripBytes / 1024} KB" else "", fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                Prefs.saveNtrip(host, port, mount, user, pass)
                External.startNtrip()
            }, enabled = External.connected, modifier = Modifier.weight(1f)) { Text("Пусни корекции") }
            OutlinedButton(onClick = { External.stopNtrip() }, modifier = Modifier.weight(1f)) { Text("Спри") }
        }
        if (!External.connected) Hint("Корекциите се пускат след като приемникът е свързан, защото се пращат към него.")
    }
    Hint(
        "Корекциите от BULiPOS са в ETRS89, тоест направо в БГС2005. Височината от приемника се преизчислява до елипсоидна " +
            "(надморска + отклонение на геоида от GGA), а нормалната височина се смята с модела на приложението.",
    )
}
