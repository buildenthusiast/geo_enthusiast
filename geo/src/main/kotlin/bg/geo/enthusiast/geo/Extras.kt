package bg.geo.enthusiast.geo

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Преход БГС2005 (GRS80) → Пулково 1942(58) (Красовски) с 7-те параметъра на EPSG
 * (Pulkovo 1942(58) to ETRS89 (4), точност ~3 m). Нужен е само за номенклатурата на
 * топографските карти, чиито листове са по географски координати на Красовски.
 */
object Krassovsky {
    private val grs = Ellipsoid.GRS80
    private val kr = Ellipsoid(6378245.0, 298.3)
    private const val AS = Math.PI / 180 / 3600

    // Krassovsky → GRS80, coordinate frame
    private const val TX = 2.3287
    private const val TY = -147.0425
    private const val TZ = -92.0802
    private const val RX = 0.3092483 * AS
    private const val RY = -0.32482185 * AS
    private const val RZ = -0.49729934 * AS
    private const val S = 5.68906266e-6

    private fun toCart(e: Ellipsoid, p: LatLon, h: Double): DoubleArray {
        val phi = p.lat.rad()
        val lam = p.lon.rad()
        val n = e.a / sqrt(1 - e.e2 * sin(phi) * sin(phi))
        return doubleArrayOf((n + h) * cos(phi) * cos(lam), (n + h) * cos(phi) * sin(lam), (n * (1 - e.e2) + h) * sin(phi))
    }

    private fun toGeo(e: Ellipsoid, c: DoubleArray): LatLon {
        val (x, y, z) = Triple(c[0], c[1], c[2])
        val p = hypot(x, y)
        var phi = atan2(z, p * (1 - e.e2))
        repeat(10) {
            val n = e.a / sqrt(1 - e.e2 * sin(phi) * sin(phi))
            val h = p / cos(phi) - n
            phi = atan2(z, p * (1 - e.e2 * n / (n + h)))
        }
        return LatLon(phi.deg(), atan2(y, x).deg())
    }

    fun fromBgs2005(p: LatLon): LatLon {
        val g = toCart(grs, p, 0.0)
        val dx = (g[0] - TX) / (1 + S)
        val dy = (g[1] - TY) / (1 + S)
        val dz = (g[2] - TZ) / (1 + S)
        // R (coordinate frame) = [[1, rz, -ry], [-rz, 1, rx], [ry, -rx, 1]]; обратната е транспонираната.
        val x = dx - RZ * dy + RY * dz
        val y = RZ * dx + dy - RX * dz
        val z = -RY * dx + RX * dy + dz
        return toGeo(kr, doubleArrayOf(x, y, z))
    }
}

/** Номенклатура на топографските карти (система на листовете 1:1 000 000 → 1:2000). */
data class SheetNames(
    val m1000000: String,
    val m100000: String,
    val m50000: String,
    val m25000: String,
    val m10000: String,
    val m5000: String,
    val m2000: String,
)

object Nomenclature {
    private val big = "АБВГ"
    private val small = "абвг"
    private val m2000letters = "абвгдежзи"

    /** От географски координати в БГС2005. */
    fun of(p: LatLon): SheetNames = ofKrassovsky(Krassovsky.fromBgs2005(p))

    fun ofKrassovsky(p: LatLon): SheetNames {
        val row = floor(p.lat / 4).toInt()
        val col = floor((p.lon + 180) / 6).toInt() + 1
        val letter = ('A' + row)
        val m1 = "$letter-$col"
        val top = (row + 1) * 4.0
        val left = (col - 1) * 6.0 - 180
        // 1:100 000 — 12 × 12 листа от 20′ × 30′.
        val dy = top - p.lat
        val dx = p.lon - left
        val r100 = floor(dy / (20.0 / 60)).toInt().coerceIn(0, 11)
        val c100 = floor(dx / 0.5).toInt().coerceIn(0, 11)
        val n100 = r100 * 12 + c100 + 1
        val m100 = "$m1-$n100"
        val top100 = top - r100 * (20.0 / 60)
        val left100 = left + c100 * 0.5
        val fy = (top100 - p.lat) / (20.0 / 60) // 0..1 отгоре надолу
        val fx = (p.lon - left100) / 0.5 // 0..1 отляво надясно
        fun quad(f1: Double, f2: Double, parts: Int): Pair<Int, Int> =
            floor(f1 * parts).toInt().coerceIn(0, parts - 1) to floor(f2 * parts).toInt().coerceIn(0, parts - 1)
        val (r50, c50) = quad(fy, fx, 2)
        val m50 = "$m100-${big[r50 * 2 + c50]}"
        val (r25, c25) = quad(fy * 2 - r50, fx * 2 - c50, 2)
        val m25 = "$m50-${small[r25 * 2 + c25]}"
        val (r10, c10) = quad(fy * 4 - r50 * 2 - r25, fx * 4 - c50 * 2 - c25, 2)
        val m10 = "$m25-${r10 * 2 + c10 + 1}"
        // 1:5000 — 16 × 16 листа в 1:100 000, номер в скоби.
        val (r5, c5) = quad(fy, fx, 16)
        val n5 = r5 * 16 + c5 + 1
        val m5 = "$m100-($n5)"
        val (r2, c2) = quad(fy * 16 - r5, fx * 16 - c5, 3)
        val m2 = "$m100-($n5-${m2000letters[r2 * 3 + c2]})"
        return SheetNames(m1, m100, m50, m25, m10, m5, m2)
    }
}

/** Площ и обиколка на многоъгълник, сметнати в Кадастралната система с поправка за мащаба. */
data class Measurement(val length: Double, val perimeter: Double, val area: Double)

object Measure {
    fun of(points: List<LatLon>): Measurement {
        if (points.size < 2) return Measurement(0.0, 0.0, 0.0)
        val lat = points.sumOf { it.lat } / points.size
        val k = Lambert.BGS2005.scale(lat)
        val pl = points.map { Lambert.BGS2005.forward(it) }
        var len = 0.0
        for (i in 1 until pl.size) len += hypot(pl[i].north - pl[i - 1].north, pl[i].east - pl[i - 1].east)
        val closing = hypot(pl.last().north - pl.first().north, pl.last().east - pl.first().east)
        var a2 = 0.0
        for (i in pl.indices) {
            val p = pl[i]
            val q = pl[(i + 1) % pl.size]
            a2 += p.east * q.north - q.east * p.north
        }
        val area = if (pl.size >= 3) kotlin.math.abs(a2) / 2 / (k * k) else 0.0
        return Measurement(len / k, if (pl.size >= 3) (len + closing) / k else len / k, area)
    }
}
