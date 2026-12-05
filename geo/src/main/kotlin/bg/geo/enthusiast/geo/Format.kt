package bg.geo.enthusiast.geo

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

object Format {
    fun m(v: Double, digits: Int = 3) = String.format(Locale.US, "%.${digits}f", v)

    fun deg(v: Double, digits: Int = 8) = String.format(Locale.US, "%.${digits}f°", v)

    /** 42°45'32.3986" */
    fun dms(v: Double, digits: Int = 4): String {
        val sign = if (v < 0) "-" else ""
        var a = abs(v)
        var d = floor(a).toInt()
        a = (a - d) * 60
        var mi = floor(a).toInt()
        var s = (a - mi) * 60
        // Закръгляне без 60″.
        val limit = 60.0 - 0.5 * Math.pow(10.0, -digits.toDouble())
        if (s >= limit) {
            s = 0.0
            mi += 1
        }
        if (mi >= 60) {
            mi = 0
            d += 1
        }
        return "$sign$d°" + String.format(Locale.US, "%02d'%0${digits + 3}.${digits}f\"", mi, s)
    }

    /** Точност: сантиметри под 1 m, иначе дециметри. */
    fun acc(v: Float): String = m(v.toDouble(), if (v < 1f) 3 else 1)

    fun signed(v: Double, digits: Int = 3) = (if (v >= 0) "+" else "") + m(v, digits)

    /** Текст с всички координати, за копиране и споделяне. */
    fun share(p: Position, name: String? = null, accuracy: Double? = null): String = buildString {
        if (!name.isNullOrBlank()) appendLine(name)
        appendLine("БГС2005 / WGS84: ${deg(p.geo.lat)} N, ${deg(p.geo.lon)} E")
        appendLine("  ${dms(p.geo.lat)} N, ${dms(p.geo.lon)} E")
        appendLine("БГС2005 Кадастрална: X=${m(p.kk.north)} Y=${m(p.kk.east)}")
        appendLine("UTM ${p.utmZone}N: N=${m(p.utm.north)} E=${m(p.utm.east)}")
        p.zone?.let { z ->
            p.own1970?.let { appendLine("1970 ${z.zone.label}: X=${m(it.north)} Y=${m(it.east)}") }
        }
        p.heights?.let { h ->
            appendLine("Елипсоидна височина: ${m(h.ellipsoidal, 2)} m")
            h.baltic?.let { appendLine("Балтийска височина: ${m(it, 2)} m") }
            h.evrf2007?.let { appendLine("EVRF2007: ${m(it, 2)} m") }
        }
        accuracy?.let { appendLine("Точност на GPS: ±${m(it, 1)} m") }
    }.trimEnd()
}
