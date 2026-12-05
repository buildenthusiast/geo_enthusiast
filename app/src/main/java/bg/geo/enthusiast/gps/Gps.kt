package bg.geo.enthusiast.gps

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import bg.geo.enthusiast.geo.Lambert
import bg.geo.enthusiast.geo.LatLon
import kotlin.math.sqrt

/** Едно измерване от GPS. altitude е елипсоидна височина над WGS84 (така я дава Android). */
data class Fix(
    val lat: Double,
    val lon: Double,
    val altitude: Double?,
    val accuracy: Float?,
    val verticalAccuracy: Float?,
    val elapsedMs: Long,
) {
    val latLon get() = LatLon(lat, lon)
}

/** Осреднена позиция от няколко измервания. */
data class Average(
    val fix: Fix,
    val count: Int,
    /** Средноквадратично разсейване в хоризонтала (m). */
    val spread: Double,
    /** Средноквадратично разсейване по височина (m). */
    val heightSpread: Double?,
)

/** Състоянието на GPS, наблюдавано от целия интерфейс. */
object Gps {
    var fix by mutableStateOf<Fix?>(null)
        private set
    var satellitesUsed by mutableStateOf(0)
        private set
    var satellitesSeen by mutableStateOf(0)
        private set
    var enabled by mutableStateOf(true)
        private set
    var running by mutableStateOf(false)
        private set

    /** Откъде идва позицията: телефона или външен приемник. */
    var externalActive by mutableStateOf(false)
        private set
    /** Вид на решението от външния приемник: GPS, DGPS, RTK Fix, RTK Float. */
    var quality by mutableStateOf<String?>(null)
        private set

    var averaging by mutableStateOf(false)
        private set
    var average by mutableStateOf<Average?>(null)
        private set
    private val samples = mutableListOf<Fix>()

    private var manager: LocationManager? = null

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = onFix(l)
        override fun onProviderEnabled(provider: String) {
            enabled = true
        }
        override fun onProviderDisabled(provider: String) {
            enabled = false
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val gnss = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satellitesSeen = status.satelliteCount
            satellitesUsed = (0 until status.satelliteCount).count { status.usedInFix(it) }
        }
    }

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        if (running) return
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        manager = lm
        enabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
        runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            lm.registerGnssStatusCallback(gnss, android.os.Handler(Looper.getMainLooper()))
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { if (fix == null) onFix(it) }
            running = true
        }
    }

    fun stop() {
        manager?.let {
            it.removeUpdates(listener)
            it.unregisterGnssStatusCallback(gnss)
        }
        running = false
    }

    /** Колко секунди е старо последното измерване. */
    fun ageSeconds(f: Fix): Long = (SystemClock.elapsedRealtime() - f.elapsedMs) / 1000

    private fun onFix(l: Location) {
        if (externalActive) return
        val f = Fix(
            lat = l.latitude,
            lon = l.longitude,
            altitude = if (l.hasAltitude()) l.altitude else null,
            accuracy = if (l.hasAccuracy()) l.accuracy else null,
            verticalAccuracy = if (Build.VERSION.SDK_INT >= 26 && l.hasVerticalAccuracy()) l.verticalAccuracyMeters else null,
            elapsedMs = l.elapsedRealtimeNanos / 1_000_000,
        )
        accept(f)
    }

    private fun accept(f: Fix) {
        fix = f
        if (averaging) {
            samples += f
            average = computeAverage()
        }
    }

    /** Позиция от външен GNSS приемник (извиква се от главния поток). */
    fun externalFix(f: Fix, quality: String, used: Int) {
        externalActive = true
        this.quality = quality
        satellitesUsed = used
        satellitesSeen = used
        accept(f)
    }

    fun externalStopped() {
        externalActive = false
        quality = null
    }

    fun startAveraging() {
        samples.clear()
        average = null
        averaging = true
    }

    fun stopAveraging() {
        averaging = false
    }

    fun clearAverage() {
        averaging = false
        samples.clear()
        average = null
    }

    /**
     * Претеглено средно (тегло 1/σ²). Разсейването се смята в равнината на
     * Кадастралната система, за да е в метри.
     */
    private fun computeAverage(): Average? {
        if (samples.isEmpty()) return null
        var sw = 0.0
        var sLat = 0.0
        var sLon = 0.0
        var swh = 0.0
        var sh = 0.0
        for (s in samples) {
            val sigma = (s.accuracy ?: 10f).toDouble().coerceAtLeast(0.5)
            val w = 1 / (sigma * sigma)
            sw += w
            sLat += w * s.lat
            sLon += w * s.lon
            s.altitude?.let {
                val sv = (s.verticalAccuracy ?: (s.accuracy?.times(1.5f)) ?: 15f).toDouble().coerceAtLeast(0.5)
                val wh = 1 / (sv * sv)
                swh += wh
                sh += wh * it
            }
        }
        val lat = sLat / sw
        val lon = sLon / sw
        val h = if (swh > 0) sh / swh else null
        val c = Lambert.BGS2005.forward(LatLon(lat, lon))
        var ss = 0.0
        var shh = 0.0
        var nh = 0
        for (s in samples) {
            val p = Lambert.BGS2005.forward(s.latLon)
            ss += (p.north - c.north) * (p.north - c.north) + (p.east - c.east) * (p.east - c.east)
            if (h != null && s.altitude != null) {
                shh += (s.altitude - h) * (s.altitude - h)
                nh++
            }
        }
        val n = samples.size
        val last = samples.last()
        // Грешките на GPS са свързани във времето, затова точността не се дели на √n:
        // взима се медианата на обявената точност, а разсейването се показва отделно.
        val acc = samples.mapNotNull { it.accuracy }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        val vacc = samples.mapNotNull { it.verticalAccuracy }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        return Average(
            fix = Fix(lat, lon, h, acc, vacc, last.elapsedMs),
            count = n,
            spread = sqrt(ss / n),
            heightSpread = if (nh > 1) sqrt(shh / nh) else null,
        )
    }
}
