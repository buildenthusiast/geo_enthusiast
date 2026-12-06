package bg.geo.enthusiast.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import bg.geo.enthusiast.BuildConfig
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.Prefs
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.gps.Gps
import bg.geo.enthusiast.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Линк към YouTube канала на Build Enthusiast. Празно = не се показва бутон. */
const val YOUTUBE_URL = "https://www.youtube.com/@buildenthusiast"

object UpdateState {
    var release by mutableStateOf<Updater.Release?>(null)
    var checked = false
}

class MainActivity : ComponentActivity() {
    private var hasPermission by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Екранът остава включен, докато приложението е отворено (на терен).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Prefs.load(this)
        Points.load(this)
        initMaps(this)
        Thread { Bgs.warmUp() }.start()
        hasPermission = checkPermission()

        setContent {
            LaunchedEffect(Prefs.light) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (Prefs.light) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t),
                    navigationBarStyle = if (Prefs.light) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t),
                )
            }
            GeoTheme {
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    hasPermission = checkPermission()
                    if (hasPermission) Gps.start(this)
                }
                LaunchedEffect(Unit) {
                    if (!hasPermission) launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
                App(hasPermission) {
                    launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
        }
    }

    private fun checkPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onStart() {
        super.onStart()
        hasPermission = checkPermission()
        if (hasPermission) Gps.start(this)
    }

    override fun onStop() {
        super.onStop()
        Gps.stop()
    }
}

private data class Tab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("Позиция", Icons.Filled.LocationOn),
    Tab("Точки", Icons.Filled.List),
    Tab("Карта", Icons.Filled.Place),
    Tab("Измерване", Icons.Filled.Edit),
    Tab("Конвертор", Icons.Filled.Build),
)

/** Екран без раздел долу: външният приемник. */
private const val RECEIVER = 5

@Composable
private fun App(hasPermission: Boolean, askPermission: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ConverterNav.openMap = { tab = 2 }
    Scaffold(
        containerColor = Ink,
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i || (tab == RECEIVER && i == 0),
                        onClick = { tab = i },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.title, fontSize = 11.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Ink,
                            indicatorColor = Accent,
                            selectedTextColor = Accent,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            BrandHeader()
            if (tab == 2) {
                Box(Modifier.weight(1f)) { Column { MapScreen() } }
            } else {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    UpdateBanner()
                    when (tab) {
                        0 -> PositionScreen(hasPermission, askPermission) { tab = RECEIVER }
                        1 -> PointsScreen { tab = it }
                        3 -> MeasureScreen { tab = 2 }
                        4 -> ConverterScreen()
                        RECEIVER -> ReceiverScreen { tab = 0 }
                    }
                    Footer()
                }
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row {
                Text("BE ", color = Brand, fontSize = 15.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text("GEO", color = Accent, fontSize = 15.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "направено от Build Enthusiast",
                color = Muted,
                fontSize = 12.sp,
                modifier = if (YOUTUBE_URL.isNotEmpty()) Modifier.clickable { openYoutube(ctx) } else Modifier,
            )
        }
        var settings by remember { mutableStateOf(false) }
        IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, "Настройки", tint = Muted) }
        if (settings) SettingsDialog { settings = false }
        if (YOUTUBE_URL.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFF0033)),
                modifier = Modifier.clickable { openYoutube(ctx) },
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text("YouTube", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Настройки") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallLabel("Тема")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !Prefs.light, onClick = { Prefs.saveLight(false) }, label = { Text("Тъмна") })
                    FilterChip(selected = Prefs.light, onClick = { Prefs.saveLight(true) }, label = { Text("Светла за слънце") })
                }
                SmallLabel("Размер на текста")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, v) in listOf("Нормален" to 1f, "Голям" to 1.2f, "Много голям" to 1.4f)) {
                        FilterChip(selected = Prefs.fontScale == v, onClick = { Prefs.saveFontScale(v) }, label = { Text(label) })
                    }
                }
                Hint("Екранът остава включен, докато приложението е отворено.")
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Готово") } },
    )
}

private fun openYoutube(ctx: android.content.Context) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(YOUTUBE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun Footer() {
    Hint(
        "BE Geo ${BuildConfig.VERSION_NAME} · БГС2005 и 1970 по Инструкция РД-02-20-12 на АГКК; " +
            "решетки за 1970: bojko108/transformations (MIT); геоид EGM2008 (NGA); граници на зоните 1970: tlubenov/bgs2005-to-bg1970-crs; " +
            "карта © OpenStreetMap.",
        size = 11.sp,
    )
}

@Composable
private fun UpdateBanner() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (!UpdateState.checked) {
            UpdateState.checked = true
            UpdateState.release = withContext(Dispatchers.IO) { runCatching { Updater.latest() }.getOrNull() }?.takeIf { Updater.isNewer(it) }
        }
    }
    val r = UpdateState.release ?: return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AccentBg), border = BorderStroke(1.dp, AccentLine)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Има нова версия ${r.versionName}", style = MaterialTheme.typography.titleMedium)
            if (r.notes.isNotBlank()) Text(r.notes, style = MaterialTheme.typography.bodySmall)
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
            if (error.isNotEmpty()) Text(error, color = Red)
            Button(onClick = {
                val f = file
                if (!Updater.canInstall(ctx)) {
                    Updater.askInstallPermission(ctx)
                } else if (f != null) {
                    Updater.install(ctx, f)
                } else {
                    error = ""
                    progress = 0f
                    scope.launch {
                        try {
                            val downloaded = withContext(Dispatchers.IO) { Updater.download(ctx, r) { p -> progress = p } }
                            file = downloaded
                            Updater.install(ctx, downloaded)
                        } catch (e: Exception) {
                            error = "Грешка: ${e.message ?: e}"
                        } finally {
                            progress = null
                        }
                    }
                }
            }, enabled = progress == null) {
                Text(
                    when {
                        !Updater.canInstall(ctx) -> "Разреши инсталиране"
                        file != null -> "Инсталирай"
                        else -> "Изтегли и инсталирай"
                    },
                )
            }
        }
    }
}
