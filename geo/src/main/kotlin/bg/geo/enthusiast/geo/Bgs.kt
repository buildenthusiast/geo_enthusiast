package bg.geo.enthusiast.geo

import kotlin.math.cos

/** Височини в точката. Всички са в метри; null, когато не може да се изчисли. */
data class Heights(
    /** Елипсоидна (геодезична) височина над GRS80/WGS84, както я дава GPS. */
    val ellipsoidal: Double,
    /** Височинна аномалия (EGM2008). */
    val undulation: Double?,
    /** Нормална височина в EVRS, реализация EVRF2007 (официалната височинна система на БГС2005). */
    val evrf2007: Double?,
    /** Нормална височина в Балтийската височинна система. */
    val baltic: Double?,
)

data class Zone1970Coords(val zone: Zone1970, val plane: Plane?)

/** Всичко, което приложението показва за една точка. */
data class Position(
    val geo: LatLon,
    val kk: Plane,
    val utmZone: Int,
    val utm: Plane,
    val utm34: Plane,
    val utm35: Plane,
    val zone: ZoneHit?,
    /** Координати във всички зони на 1970 (за собствената зона и за съседните). */
    val k1970: List<Zone1970Coords>,
    val heights: Heights?,
) {
    val own1970: Plane? get() = zone?.let { z -> k1970.firstOrNull { it.zone == z.zone }?.plane }
}

/**
 * Преобразувания между системите, използвани в България.
 *
 * GPS на телефона дава WGS84 (ITRF, текуща епоха). БГС2005 е ETRS89 (ETRF2000, епоха 2005.0).
 * Разликата заради движението на Евразийската плоча е около 0.5–0.6 m, далеч под точността на
 * телефонен GPS, затова тук двете се приемат за еднакви.
 */
object Bgs {
    private val grids: Map<Zone1970, ShiftGrid> by lazy {
        Zone1970.entries.associateWith { ShiftGrid.load("BGS_2005_KK_to_BGS_1970_${it.name}.bcsg") }
    }
    private val geoid by lazy { Geoid.load() }
    private val zones by lazy { Zones1970.load() }

    /** Зарежда данните предварително (извиква се във фонов поток при старт). */
    fun warmUp() {
        grids
        geoid
        zones
    }

    fun utmZoneOf(lon: Double) = if (lon < 24.0) 34 else 35

    fun position(p: LatLon, ellipsoidalHeight: Double? = null): Position {
        val kk = Lambert.BGS2005.forward(p)
        val u34 = TransverseMercator.UTM34.forward(p)
        val u35 = TransverseMercator.UTM35.forward(p)
        val zone = utmZoneOf(p.lon)
        return Position(
            geo = p,
            kk = kk,
            utmZone = zone,
            utm = if (zone == 34) u34 else u35,
            utm34 = u34,
            utm35 = u35,
            zone = zones.find(p),
            k1970 = Zone1970.entries.map { Zone1970Coords(it, grids.getValue(it).forward(kk)) },
            heights = ellipsoidalHeight?.let { heights(p, it) },
        )
    }

    fun heights(p: LatLon, h: Double): Heights {
        val n = geoid.undulation(p)
        val evrf = n?.let { h - it }
        return Heights(h, n, evrf, evrf?.let { it - balticToEvrf(p) })
    }

    /**
     * ΔH = H(EVRF2007) − H(Балтийска), Инструкция РД-02-20-12, прил. 19:
     * транслация +0.228 m, −0.004 m/100 km по меридиана и −0.002 m/100 km по паралела
     * от изходна точка φ0 = 42°37′30″, λ0 = 25°22′36″.
     */
    fun balticToEvrf(p: LatLon): Double {
        val phi0 = 42.0 + 37.0 / 60 + 30.0 / 3600
        val lam0 = 25.0 + 22.0 / 60 + 36.0 / 3600
        val dNorthKm = (p.lat - phi0) * 111.13
        val dEastKm = (p.lon - lam0) * 111.32 * cos(p.lat.rad())
        return 0.228 - 0.004 * dNorthKm / 100 - 0.002 * dEastKm / 100
    }

    // ---------- Обратни преобразувания (за конвертора) ----------

    fun fromKk(p: Plane): LatLon = Lambert.BGS2005.inverse(p)

    fun fromUtm(zone: Int, p: Plane): LatLon = TransverseMercator.utm(zone).inverse(p)

    /** От зона на 1970 към географски. null извън обхвата на решетката. */
    fun from1970(zone: Zone1970, p: Plane): LatLon? = grids.getValue(zone).inverse(p)?.let { fromKk(it) }

    /** Ортометрична/нормална височина → елипсоидна, за конвертора. */
    fun ellipsoidalFromEvrf(p: LatLon, evrf: Double): Double? = geoid.undulation(p)?.let { evrf + it }

    fun ellipsoidalFromBaltic(p: LatLon, baltic: Double): Double? =
        ellipsoidalFromEvrf(p, baltic + balticToEvrf(p))
}
