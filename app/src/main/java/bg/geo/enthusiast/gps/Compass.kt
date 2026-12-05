package bg.geo.enthusiast.gps

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Компас: посока на телефона спрямо истинския север (с магнитната деклинация). */
object Compass {
    /** Азимут на горния край на телефона спрямо истинския север, градуси; null без сензор. */
    var heading by mutableStateOf<Float?>(null)
        private set
    var lowAccuracy by mutableStateOf(false)
        private set

    private var sm: SensorManager? = null
    private var smoothed: Float? = null
    private var users = 0

    private val listener = object : SensorEventListener {
        private val rot = FloatArray(9)
        private val orient = FloatArray(3)
        override fun onSensorChanged(e: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(rot, e.values)
            SensorManager.getOrientation(rot, orient)
            var az = Math.toDegrees(orient[0].toDouble()).toFloat()
            Gps.fix?.let {
                az += GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), (it.altitude ?: 0.0).toFloat(), System.currentTimeMillis()).declination
            }
            az = (az + 360) % 360
            // Изглаждане по окръжността.
            val prev = smoothed
            smoothed = if (prev == null) az else {
                var d = az - prev
                if (d > 180) d -= 360
                if (d < -180) d += 360
                (prev + d * 0.15f + 360) % 360
            }
            heading = smoothed
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
            lowAccuracy = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
        }
    }

    fun start(ctx: Context) {
        users++
        if (users > 1) return
        val m = ctx.getSystemService(SensorManager::class.java) ?: return
        val s = m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return
        sm = m
        m.registerListener(listener, s, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        sm?.unregisterListener(listener)
        sm = null
        heading = null
        smoothed = null
    }
}
