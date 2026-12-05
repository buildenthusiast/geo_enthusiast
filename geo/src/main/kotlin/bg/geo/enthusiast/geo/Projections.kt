package bg.geo.enthusiast.geo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.atanh
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

fun Double.rad() = this * PI / 180.0
fun Double.deg() = this * 180.0 / PI

/** Елипсоид. GRS80 е елипсоидът на БГС2005 (ETRS89); WGS84 се различава от него с части от милиметъра. */
class Ellipsoid(val a: Double, val invF: Double) {
    val f = 1.0 / invF
    val e2 = f * (2 - f)
    val e = sqrt(e2)

    companion object {
        val GRS80 = Ellipsoid(6378137.0, 298.257222101)
    }
}

/** Плоски координати: north = X (на север), east = Y (на изток), както е прието в България. */
data class Plane(val north: Double, val east: Double)

/** Географски координати в градуси. */
data class LatLon(val lat: Double, val lon: Double)

/**
 * Ламбертова конформна конична проекция с два стандартни паралела (EPSG метод 9802).
 * Кадастралната проекция на БГС2005 (EPSG:7801) е [Lambert.BGS2005].
 */
class Lambert(
    private val ell: Ellipsoid,
    lat1: Double,
    lat2: Double,
    latF: Double,
    private val lon0: Double,
    private val falseEast: Double,
    private val falseNorth: Double,
) {
    private val n: Double
    private val bigF: Double
    private val rF: Double

    init {
        val m1 = m(lat1.rad())
        val m2 = m(lat2.rad())
        val t1 = t(lat1.rad())
        val t2 = t(lat2.rad())
        n = (ln(m1) - ln(m2)) / (ln(t1) - ln(t2))
        bigF = m1 / (n * t1.pow(n))
        rF = ell.a * bigF * t(latF.rad()).pow(n)
    }

    private fun m(phi: Double) = cos(phi) / sqrt(1 - ell.e2 * sin(phi) * sin(phi))
    private fun t(phi: Double): Double {
        val es = ell.e * sin(phi)
        return tan(PI / 4 - phi / 2) / ((1 - es) / (1 + es)).pow(ell.e / 2)
    }

    /** Сближение на меридианите (°): истинският азимут = азимут в мрежата + γ. */
    fun convergence(lon: Double): Double = n * (lon - lon0)

    /** Мащабен коефициент на проекцията в точката (линейни изкривявания). */
    fun scale(lat: Double): Double {
        val phi = lat.rad()
        val r = ell.a * bigF * t(phi).pow(n)
        return r * n / (ell.a * m(phi))
    }

    fun forward(p: LatLon): Plane {
        val r = ell.a * bigF * t(p.lat.rad()).pow(n)
        val theta = n * (p.lon - lon0).rad()
        return Plane(north = falseNorth + rF - r * cos(theta), east = falseEast + r * sin(theta))
    }

    fun inverse(p: Plane): LatLon {
        val dE = p.east - falseEast
        val dN = rF - (p.north - falseNorth)
        val r = sqrt(dE * dE + dN * dN) * (if (n > 0) 1.0 else -1.0)
        val tt = (r / (ell.a * bigF)).pow(1 / n)
        val theta = atan2(dE, dN)
        var phi = PI / 2 - 2 * atan(tt)
        repeat(15) {
            val es = ell.e * sin(phi)
            phi = PI / 2 - 2 * atan(tt * ((1 - es) / (1 + es)).pow(ell.e / 2))
        }
        return LatLon(phi.deg(), (theta / n).deg() + lon0)
    }

    companion object {
        /** БГС2005 Кадастрална координатна система (CCS2005), EPSG:7801, Инструкция РД-02-20-12, прил. 20. */
        val BGS2005 = Lambert(
            Ellipsoid.GRS80,
            lat1 = 42.0,
            lat2 = 43.0 + 20.0 / 60.0,
            latF = 42.6678756833333,
            lon0 = 25.5,
            falseEast = 500000.0,
            falseNorth = 4725824.3591,
        )
    }
}

/** Напречна проекция на Меркатор (редове на Крюгер до n⁴, точност под милиметър в зоната). */
class TransverseMercator(
    private val ell: Ellipsoid,
    private val lon0: Double,
    private val k0: Double,
    private val falseEast: Double,
    private val falseNorth: Double,
) {
    private val n = ell.f / (2 - ell.f)
    private val bigA = ell.a / (1 + n) * (1 + n * n / 4 + n.pow(4) / 64)
    private val alpha = doubleArrayOf(
        n / 2 - 2 * n * n / 3 + 5 * n.pow(3) / 16 + 41 * n.pow(4) / 180,
        13 * n * n / 48 - 3 * n.pow(3) / 5 + 557 * n.pow(4) / 1440,
        61 * n.pow(3) / 240 - 103 * n.pow(4) / 140,
        49561 * n.pow(4) / 161280,
    )
    private val beta = doubleArrayOf(
        n / 2 - 2 * n * n / 3 + 37 * n.pow(3) / 96 - n.pow(4) / 360,
        n * n / 48 + n.pow(3) / 15 - 437 * n.pow(4) / 1440,
        17 * n.pow(3) / 480 - 37 * n.pow(4) / 840,
        4397 * n.pow(4) / 161280,
    )
    private val delta = doubleArrayOf(
        2 * n - 2 * n * n / 3 - 2 * n.pow(3) + 116 * n.pow(4) / 45,
        7 * n * n / 3 - 8 * n.pow(3) / 5 - 227 * n.pow(4) / 45,
        56 * n.pow(3) / 15 - 136 * n.pow(4) / 35,
        4279 * n.pow(4) / 630,
    )

    fun forward(p: LatLon): Plane {
        val phi = p.lat.rad()
        val dl = (p.lon - lon0).rad()
        val c = 2 * sqrt(n) / (1 + n)
        val t = sinh(atanh(sin(phi)) - c * atanh(c * sin(phi)))
        val xi1 = atan(t / cos(dl))
        val eta1 = atanh(sin(dl) / sqrt(1 + t * t))
        var xi = xi1
        var eta = eta1
        for (j in 1..4) {
            xi += alpha[j - 1] * sin(2 * j * xi1) * cosh(2 * j * eta1)
            eta += alpha[j - 1] * cos(2 * j * xi1) * sinh(2 * j * eta1)
        }
        return Plane(north = falseNorth + k0 * bigA * xi, east = falseEast + k0 * bigA * eta)
    }

    fun inverse(p: Plane): LatLon {
        val xi = (p.north - falseNorth) / (k0 * bigA)
        val eta = (p.east - falseEast) / (k0 * bigA)
        var xi1 = xi
        var eta1 = eta
        for (j in 1..4) {
            xi1 -= beta[j - 1] * sin(2 * j * xi) * cosh(2 * j * eta)
            eta1 -= beta[j - 1] * cos(2 * j * xi) * sinh(2 * j * eta)
        }
        val chi = asin(sin(xi1) / cosh(eta1))
        var phi = chi
        for (j in 1..4) phi += delta[j - 1] * sin(2 * j * chi)
        val lon = lon0 + atan(sinh(eta1) / cos(xi1)).deg()
        return LatLon(phi.deg(), lon)
    }

    companion object {
        fun utm(zone: Int) = TransverseMercator(Ellipsoid.GRS80, zone * 6.0 - 183.0, 0.9996, 500000.0, 0.0)
        val UTM34 = utm(34)
        val UTM35 = utm(35)
    }
}

/** Разстояние и посока (азимут от север по часовниковата стрелка) между две точки в равнината. */
fun distanceAzimuth(from: Plane, to: Plane): Pair<Double, Double> {
    val dn = to.north - from.north
    val de = to.east - from.east
    var az = atan2(de, dn).deg()
    if (az < 0) az += 360.0
    return sqrt(dn * dn + de * de) to az
}
