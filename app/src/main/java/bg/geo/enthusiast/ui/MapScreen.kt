package bg.geo.enthusiast.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import bg.geo.enthusiast.R
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.Prefs
import bg.geo.enthusiast.data.SavedPoint
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.geo.Format
import bg.geo.enthusiast.geo.LatLon
import bg.geo.enthusiast.geo.Measure
import bg.geo.enthusiast.gps.Gps
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.modules.OfflineTileProvider
import org.osmdroid.tileprovider.tilesource.FileBasedTileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.File

/** Заявка от друг екран да се центрира картата върху точка. */
object MapFocus {
    var pending by mutableStateOf<GeoPoint?>(null)
    fun request(lat: Double, lon: Double) {
        pending = GeoPoint(lat, lon)
    }
}

fun initMaps(ctx: Context) {
    Configuration.getInstance().apply {
        load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        userAgentValue = ctx.packageName
        // Разгледаните райони остават в кеша (до ~500 MB) и се виждат и без интернет.
        tileFileSystemCacheMaxBytes = 500L * 1024 * 1024
        tileFileSystemCacheTrimBytes = 400L * 1024 * 1024
    }
}

private fun mapsDir(ctx: Context) = File(ctx.filesDir, "maps").apply { mkdirs() }

/** Слага офлайн карта (MBTiles и др.) или връща онлайн OpenStreetMap. */
private fun applyTiles(ctx: Context, map: MapView) {
    val f = Prefs.offlineMap.takeIf { it.isNotEmpty() }?.let { File(mapsDir(ctx), it) }?.takeIf { it.exists() }
    if (f == null) {
        map.setTileProvider(MapTileProviderBasic(ctx))
        map.setTileSource(TileSourceFactory.MAPNIK)
    } else {
        val provider = OfflineTileProvider(SimpleRegisterReceiver(ctx), arrayOf(f))
        map.setTileProvider(provider)
        val names = provider.archives.firstOrNull()?.tileSources.orEmpty()
        map.setTileSource(if (names.isNotEmpty()) FileBasedTileSource.getSource(names.first()) else TileSourceFactory.MAPNIK)
    }
    map.invalidate()
}

private fun importMap(ctx: Context, uri: Uri): String? = runCatching {
    var name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "map.mbtiles"
    name = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val ext = name.substringAfterLast('.', "").lowercase()
    require(ext in setOf("mbtiles", "sqlite", "gemf", "zip")) { "Поддържат се .mbtiles, .sqlite, .gemf и .zip" }
    val out = File(mapsDir(ctx), name)
    ctx.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
    name
}.onFailure { Toast.makeText(ctx, it.message ?: "Грешка при зареждане", Toast.LENGTH_LONG).show() }.getOrNull()

@Composable
fun MapScreen() {
    val ctx = LocalContext.current
    var picked by remember { mutableStateOf<LatLon?>(null) }
    val fix = Gps.fix

    val map = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            controller.setZoom(8.0)
            controller.setCenter(GeoPoint(42.7, 25.4))
        }.also { applyTiles(ctx, it) }
    }
    val me = remember {
        Marker(map).apply {
            icon = ContextCompat.getDrawable(ctx, R.drawable.ic_target)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = "Тук съм"
        }
    }
    val accuracyCircle = remember {
        Polygon(map).apply {
            fillPaint.color = 0x223DD68C
            outlinePaint.color = 0x883DD68C.toInt()
            outlinePaint.strokeWidth = 2f
        }
    }
    val pickMarker = remember {
        Marker(map).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Избрано място"
        }
    }
    var centered by remember { mutableStateOf(false) }
    val mapPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importMap(ctx, uri)?.let {
            Prefs.saveOfflineMap(it)
            applyTiles(ctx, map)
            Toast.makeText(ctx, "Офлайн картата е заредена", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(Unit) {
        map.onResume()
        onDispose {
            map.onPause()
            // Освобождава кеша с плочки и нишките му. Иначе всяко влизане в „Карта“ оставя стара карта в паметта.
            map.onDetach()
        }
    }

    LaunchedEffect(fix, Points.list, picked, MeasureState.vertices, MeasureState.onMap, Points.targetId) {
        map.overlays.clear()
        map.overlays += MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (MeasureState.onMap) MeasureState.add(LatLon(p.latitude, p.longitude)) else picked = LatLon(p.latitude, p.longitude)
                return true
            }
            override fun longPressHelper(p: GeoPoint): Boolean {
                picked = LatLon(p.latitude, p.longitude)
                return true
            }
        })
        val v = MeasureState.vertices
        if (v.size >= 3) {
            map.overlays += Polygon(map).apply {
                points = v.map { GeoPoint(it.lat, it.lon) } + GeoPoint(v[0].lat, v[0].lon)
                fillPaint.color = 0x3300B4FF
                outlinePaint.color = 0xFF0090D0.toInt()
                outlinePaint.strokeWidth = 5f
            }
        } else if (v.size == 2) {
            map.overlays += Polyline(map).apply {
                setPoints(v.map { GeoPoint(it.lat, it.lon) })
                outlinePaint.color = 0xFF0090D0.toInt()
                outlinePaint.strokeWidth = 5f
            }
        }
        for (p in Points.list) map.overlays += pointMarker(map, ctx, p)
        picked?.let {
            pickMarker.position = GeoPoint(it.lat, it.lon)
            map.overlays += pickMarker
        }
        if (fix != null) {
            val g = GeoPoint(fix.lat, fix.lon)
            Points.target?.let { t ->
                map.overlays += Polyline(map).apply {
                    setPoints(listOf(g, GeoPoint(t.lat, t.lon)))
                    outlinePaint.color = 0xFF3DD68C.toInt()
                    outlinePaint.strokeWidth = 4f
                }
            }
            fix.accuracy?.let {
                accuracyCircle.points = Polygon.pointsAsCircle(g, it.toDouble())
                map.overlays += accuracyCircle
            }
            me.position = g
            map.overlays += me
            if (!centered && MapFocus.pending == null) {
                map.controller.setZoom(17.0)
                map.controller.setCenter(g)
                centered = true
            }
        }
        MapFocus.pending?.let {
            map.controller.setZoom(18.0)
            map.controller.setCenter(it)
            MapFocus.pending = null
            centered = true
        }
        map.invalidate()
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(if (picked == null) 1f else 0.5f)) {
            AndroidView({ map }, Modifier.fillMaxSize())
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(if (picked == null) 0.3f else 0.5f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (MeasureState.onMap) {
                val m = Measure.of(MeasureState.vertices)
                Section("Измерване на картата", highlight = true) {
                    Text(
                        when {
                            MeasureState.vertices.size >= 3 -> "${Format.m(m.area, 1)} m² · ${Format.m(m.area / 1000, 3)} дка · обиколка ${Format.m(m.perimeter, 1)} m"
                            MeasureState.vertices.size == 2 -> "${Format.m(m.length, 2)} m"
                            else -> "Докосвай картата по контура"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { MeasureState.undo() }, modifier = Modifier.weight(1f)) { Text("Отмени", fontSize = 13.sp) }
                        OutlinedButton(onClick = { MeasureState.clear() }, modifier = Modifier.weight(1f)) { Text("Изчисти", fontSize = 13.sp) }
                        Button(onClick = { MeasureState.onMap = false }, modifier = Modifier.weight(1f)) { Text("Готово", fontSize = 13.sp) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    fix?.let { map.controller.animateTo(GeoPoint(it.lat, it.lon), 18.0, 600L) }
                }, enabled = fix != null, modifier = Modifier.weight(1f)) { Text("Към мен") }
                OutlinedButton(onClick = {
                    val c = picked ?: fix?.latLon ?: return@OutlinedButton
                    val uri = Uri.parse("geo:${c.lat},${c.lon}?q=${c.lat},${c.lon}")
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.weight(1f)) { Text("Отвори в карти") }
            }
            val p = picked
            if (p == null) {
                OfflineCard(map, onPick = { mapPicker.launch(arrayOf("*/*")) })
            } else {
                val pos = remember(p) { Bgs.position(p) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        Points.add(
                            SavedPoint(
                                id = System.currentTimeMillis(),
                                name = Points.nextName(),
                                time = System.currentTimeMillis(),
                                lat = p.lat,
                                lon = p.lon,
                                h = null,
                                accuracy = null,
                                verticalAccuracy = null,
                                count = 1,
                                note = "избрана от картата",
                            ),
                        )
                        Toast.makeText(ctx, "Точката е запазена", Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.weight(1f)) { Text("Запази като точка") }
                    OutlinedButton(onClick = { picked = null }, modifier = Modifier.weight(1f)) { Text("Затвори") }
                }
                Hint("Избрано място от картата (без височина). Точността зависи от картата и мащаба.")
                PositionCards(pos)
            }
        }
    }
}

@Composable
private fun OfflineCard(map: MapView, onPick: () -> Unit) {
    val ctx = LocalContext.current
    val files = remember(Prefs.offlineMap) { mapsDir(ctx).listFiles()?.map { it.name }?.sorted().orEmpty() }
    Section("Карта без интернет") {
        Hint(
            "Докосни картата, за да видиш координатите на мястото. Разгледаните райони остават в паметта и се виждат без покритие. " +
                "За цял район зареди готов файл .mbtiles (напр. направен с Mobile Atlas Creator или QGIS). " +
                "Масово теглене от сървърите на OpenStreetMap не е позволено, затова приложението не го прави.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = Prefs.offlineMap.isEmpty(), onClick = { Prefs.saveOfflineMap(""); applyTiles(ctx, map) }, label = { Text("Онлайн OSM") })
            for (f in files) FilterChip(selected = Prefs.offlineMap == f, onClick = { Prefs.saveOfflineMap(f); applyTiles(ctx, map) }, label = { Text(f) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPick, modifier = Modifier.weight(1f)) { Text("Зареди .mbtiles") }
            if (Prefs.offlineMap.isNotEmpty()) {
                OutlinedButton(onClick = {
                    File(mapsDir(ctx), Prefs.offlineMap).delete()
                    Prefs.saveOfflineMap("")
                    applyTiles(ctx, map)
                }, modifier = Modifier.weight(1f)) { Text("Изтрий файла", color = Red) }
            }
        }
    }
}

private fun pointMarker(map: MapView, ctx: Context, p: SavedPoint) = Marker(map).apply {
    position = GeoPoint(p.lat, p.lon)
    icon = ContextCompat.getDrawable(ctx, R.drawable.ic_point)
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
    title = p.name
    snippet = Points.date(p.time) + if (p.group.isNotEmpty()) " · ${p.group}" else ""
}
