package bg.geo.enthusiast.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import bg.geo.enthusiast.R
import bg.geo.enthusiast.data.Points
import bg.geo.enthusiast.data.SavedPoint
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.geo.LatLon
import bg.geo.enthusiast.gps.Gps
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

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
    }
}

@Composable
fun MapScreen() {
    val ctx = LocalContext.current
    var picked by remember { mutableStateOf<LatLon?>(null) }
    val fix = Gps.fix

    val map = remember {
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            controller.setZoom(8.0)
            controller.setCenter(GeoPoint(42.7, 25.4))
        }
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
            fillPaint.color = 0x22F5B323
            outlinePaint.color = 0x88F5B323.toInt()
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

    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause() }
    }

    // Наслагвания: събития, точност, точки, аз.
    LaunchedEffect(fix, Points.list, picked) {
        map.overlays.clear()
        map.overlays += MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                picked = LatLon(p.latitude, p.longitude)
                return true
            }
            override fun longPressHelper(p: GeoPoint): Boolean {
                picked = LatLon(p.latitude, p.longitude)
                return true
            }
        })
        for (p in Points.list) map.overlays += pointMarker(map, ctx, p)
        picked?.let {
            pickMarker.position = GeoPoint(it.lat, it.lon)
            map.overlays += pickMarker
        }
        if (fix != null) {
            val g = GeoPoint(fix.lat, fix.lon)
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
                .weight(if (picked == null) 0.2f else 0.5f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                Hint("Докосни картата, за да видиш координатите на мястото. Картата е от OpenStreetMap и има нужда от интернет; разгледаните места остават в кеша.")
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

private fun pointMarker(map: MapView, ctx: Context, p: SavedPoint) = Marker(map).apply {
    position = GeoPoint(p.lat, p.lon)
    icon = ContextCompat.getDrawable(ctx, R.drawable.ic_point)
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
    title = p.name
    snippet = Points.date(p.time)
}
