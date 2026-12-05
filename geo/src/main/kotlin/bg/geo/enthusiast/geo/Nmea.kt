package bg.geo.enthusiast.geo

import kotlin.math.sqrt

/** Решение от изречение GGA. altitude е над геоида на приемника; ellipsoidal = altitude + separation. */
data class Gga(
    val lat: Double,
    val lon: Double,
    val quality: Int,
    val satellites: Int,
    val hdop: Double?,
    val altitude: Double?,
    val separation: Double?,
    val correctionAge: Double?,
) {
    val ellipsoidal: Double? get() = altitude?.let { it + (separation ?: 0.0) }

    val qualityText: String
        get() = when (quality) {
            0 -> "Няма решение"
            1 -> "GPS"
            2 -> "DGPS"
            3 -> "PPS"
            4 -> "RTK Fix"
            5 -> "RTK Float"
            6 -> "Оценка"
            7 -> "Ръчно"
            8 -> "Симулация"
            else -> "Код $quality"
        }
}

/** Стандартни отклонения от изречение GST (m). */
data class Gst(val latSd: Double, val lonSd: Double, val altSd: Double?) {
    val horizontal get() = sqrt(latSd * latSd + lonSd * lonSd)
}

object Nmea {
    fun checksumOk(line: String): Boolean {
        val star = line.lastIndexOf('*')
        if (!line.startsWith("$") || star < 0 || star + 3 > line.length) return false
        var cs = 0
        for (i in 1 until star) cs = cs xor line[i].code
        return line.substring(star + 1, star + 3).toIntOrNull(16) == cs
    }

    private fun fields(line: String): List<String>? {
        val t = line.trim()
        if (!checksumOk(t)) return null
        return t.substring(1, t.lastIndexOf('*')).split(',')
    }

    private fun coord(v: String, hemi: String, degDigits: Int): Double? {
        if (v.length < degDigits + 2) return null
        val d = v.substring(0, degDigits).toDoubleOrNull() ?: return null
        val m = v.substring(degDigits).toDoubleOrNull() ?: return null
        val r = d + m / 60
        return if (hemi == "S" || hemi == "W") -r else r
    }

    fun gga(line: String): Gga? {
        val f = fields(line) ?: return null
        if (f.isEmpty() || !f[0].endsWith("GGA") || f.size < 14) return null
        val q = f[6].toIntOrNull() ?: return null
        if (q == 0) return null
        val lat = coord(f[2], f[3], 2) ?: return null
        val lon = coord(f[4], f[5], 3) ?: return null
        return Gga(lat, lon, q, f[7].toIntOrNull() ?: 0, f[8].toDoubleOrNull(), f[9].toDoubleOrNull(), f[11].toDoubleOrNull(), f[13].toDoubleOrNull())
    }

    fun gst(line: String): Gst? {
        val f = fields(line) ?: return null
        if (f.isEmpty() || !f[0].endsWith("GST") || f.size < 9) return null
        val la = f[6].toDoubleOrNull() ?: return null
        val lo = f[7].toDoubleOrNull() ?: return null
        return Gst(la, lo, f[8].toDoubleOrNull())
    }

    /** GGA за изпращане към NTRIP (VRS) от текущата позиция. */
    fun makeGga(lat: Double, lon: Double, altitude: Double, utcSeconds: Long): String {
        val hh = (utcSeconds / 3600) % 24
        val mm = (utcSeconds / 60) % 60
        val ss = utcSeconds % 60
        fun dm(v: Double, degDigits: Int): String {
            val a = kotlin.math.abs(v)
            val d = a.toInt()
            val m = (a - d) * 60
            return String.format(java.util.Locale.US, "%0${degDigits}d%07.4f", d, m)
        }
        val body = String.format(
            java.util.Locale.US,
            "GPGGA,%02d%02d%02d.00,%s,%s,%s,%s,1,10,1.0,%.1f,M,0.0,M,,",
            hh, mm, ss, dm(lat, 2), if (lat >= 0) "N" else "S", dm(lon, 3), if (lon >= 0) "E" else "W", altitude,
        )
        var cs = 0
        for (c in body) cs = cs xor c.code
        return "$" + body + "*" + String.format("%02X", cs)
    }
}
