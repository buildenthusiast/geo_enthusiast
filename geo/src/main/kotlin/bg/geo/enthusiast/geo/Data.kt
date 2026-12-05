package bg.geo.enthusiast.geo

import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

internal fun resource(name: String): InputStream =
    Ellipsoid::class.java.getResourceAsStream("/geo/$name") ?: error("Липсва файл $name")

/**
 * Решетка с отмествания от БГС2005 Кадастрална към зона на система 1970 (формат BCSG).
 * Решетките са от проекта bojko108/transformations (MIT) и са получени от официалната
 * програма на АГКК; с контролната точка от Инструкция РД-02-20-12 съвпадат до 3 mm.
 */
class ShiftGrid private constructor(
    private val x0: Double,
    private val y0: Double,
    private val size: Double,
    private val rows: Int,
    private val cols: Int,
    private val dx: DoubleArray,
    private val dy: DoubleArray,
    private val valid: BooleanArray,
) {
    private val stride = cols + 1

    /** Прилага решетката (билинейна интерполация). null извън обхвата ѝ. */
    fun forward(p: Plane): Plane? {
        val x = p.east
        val y = p.north
        val c = floor((x - x0) / size).toInt()
        val r = floor((y - y0) / size).toInt()
        if (c < 0 || r < 0 || c >= cols || r >= rows) return null
        val i00 = r * stride + c
        val i01 = i00 + 1
        val i10 = i00 + stride
        val i11 = i10 + 1
        if (!valid[i00] || !valid[i01] || !valid[i10] || !valid[i11]) return null
        val fx = (x - x0 - c * size) / size
        val fy = (y - y0 - r * size) / size
        val w00 = (1 - fx) * (1 - fy)
        val w01 = fx * (1 - fy)
        val w10 = (1 - fx) * fy
        val w11 = fx * fy
        val sx = w00 * dx[i00] + w01 * dx[i01] + w10 * dx[i10] + w11 * dx[i11]
        val sy = w00 * dy[i00] + w01 * dy[i01] + w10 * dy[i10] + w11 * dy[i11]
        return Plane(north = y + sy, east = x + sx)
    }

    /** Обратно: от система 1970 към БГС2005 (метод на Нютон върху правата решетка). */
    fun inverse(target: Plane): Plane? {
        // Начално приближение: линеаризация в средата на решетката (грешка от порядъка на десетки метри).
        val center = Plane(y0 + rows * size / 2, x0 + cols * size / 2)
        var g = newtonStep(center, target) ?: return null
        repeat(40) {
            val f = forward(g) ?: return null
            if (hypot(target.north - f.north, target.east - f.east) < 1e-5) return g
            g = newtonStep(g, target) ?: return null
        }
        return null
    }

    private fun newtonStep(g: Plane, target: Plane): Plane? {
        val f = forward(g) ?: return null
        val rn = target.north - f.north
        val re = target.east - f.east
        // Крайни разлики; на ръба на решетката се взима другата страна.
        val hn = if (forward(Plane(g.north + 1.0, g.east)) != null) 1.0 else -1.0
        val he = if (forward(Plane(g.north, g.east + 1.0)) != null) 1.0 else -1.0
        val fn = forward(Plane(g.north + hn, g.east)) ?: return null
        val fe = forward(Plane(g.north, g.east + he)) ?: return null
        val a = (fn.north - f.north) / hn
        val b = (fe.north - f.north) / he
        val c = (fn.east - f.east) / hn
        val d = (fe.east - f.east) / he
        val det = a * d - b * c
        return Plane(g.north + (d * rn - b * re) / det, g.east + (-c * rn + a * re) / det)
    }

    companion object {
        fun load(name: String): ShiftGrid = DataInputStream(resource(name).buffered()).use { inp ->
            val magic = ByteArray(4).also { inp.readFully(it) }
            require(String(magic, Charsets.US_ASCII) == "BCSG") { "Грешен формат на $name" }
            require(inp.readUnsignedByte() == 1) { "Неподдържана версия на $name" }
            val flags = inp.readUnsignedByte()
            require(flags and 1 == 1) { "Очакват се float64 стойности в $name" }
            val metaLen = inp.readUnsignedShort()
            val meta = String(ByteArray(metaLen).also { inp.readFully(it) }, Charsets.UTF_8)
            fun num(key: String) = Regex("\"$key\"\\s*:\\s*(-?[0-9.eE+-]+)").find(meta)?.groupValues?.get(1)?.toDouble()
                ?: error("Липсва $key в $name")
            val rows = num("rows").toInt()
            val cols = num("cols").toInt()
            val m = (rows + 1) * (cols + 1)
            val dx = DoubleArray(m) { inp.readDouble() }
            val dy = DoubleArray(m) { inp.readDouble() }
            val bits = ByteArray((m + 7) / 8).also { inp.readFully(it) }
            val valid = BooleanArray(m) { (bits[it / 8].toInt() shr (it % 8)) and 1 == 1 }
            ShiftGrid(num("x0"), num("y0"), num("size"), rows, cols, dx, dy, valid)
        }
    }
}

/**
 * Височинна аномалия (ундулация) по EGM2008 за България, решетка 1′ (≈1.85 km), билинейна интерполация.
 * Официалната повърхнина на БГС2005 (EGG08, напасната към EVRF2007) не е публикувана свободно,
 * затова се ползва EGM2008. Разликата между двете е от порядъка на дециметри.
 */
class Geoid private constructor(
    private val lat0: Double,
    private val lon0: Double,
    private val dLat: Double,
    private val dLon: Double,
    private val rows: Int,
    private val cols: Int,
    private val scale: Double,
    private val offset: Double,
    private val raw: ShortArray,
) {
    private fun v(r: Int, c: Int) = (raw[r * cols + c].toInt() and 0xFFFF) * scale + offset

    /** Ундулация в метри или null извън района на България. */
    fun undulation(p: LatLon): Double? {
        val r = (p.lat - lat0) / dLat
        val c = (p.lon - lon0) / dLon
        val r0 = floor(r).toInt()
        val c0 = floor(c).toInt()
        if (r0 < 0 || c0 < 0 || r0 >= rows - 1 || c0 >= cols - 1) return null
        val fr = r - r0
        val fc = c - c0
        return v(r0, c0) * (1 - fr) * (1 - fc) + v(r0, c0 + 1) * (1 - fr) * fc +
            v(r0 + 1, c0) * fr * (1 - fc) + v(r0 + 1, c0 + 1) * fr * fc
    }

    companion object {
        fun load(): Geoid = DataInputStream(resource("geoid_egm2008_bg.bin").buffered()).use { inp ->
            val magic = ByteArray(4).also { inp.readFully(it) }
            require(String(magic, Charsets.US_ASCII) == "GEOD")
            val lat0 = inp.readDouble()
            val lon0 = inp.readDouble()
            val dLat = inp.readDouble()
            val dLon = inp.readDouble()
            val rows = inp.readInt()
            val cols = inp.readInt()
            val scale = inp.readDouble()
            val offset = inp.readDouble()
            val raw = ShortArray(rows * cols) { inp.readShort() }
            Geoid(lat0, lon0, dLat, dLon, rows, cols, scale, offset, raw)
        }
    }
}

/** Зоните на координатна система 1970 като многоъгълници (ширина, дължина). */
class Zones1970 private constructor(private val rings: List<Pair<Zone1970, List<LatLon>>>) {

    /** Зоната, в която е точката. Ако е малко извън очертанията (до [maxKm]), връща най-близката. */
    fun find(p: LatLon, maxKm: Double = 30.0): ZoneHit? {
        rings.firstOrNull { inside(p, it.second) }?.let { return ZoneHit(it.first, true, 0.0) }
        var best: Pair<Zone1970, Double>? = null
        for ((z, ring) in rings) {
            val d = distanceToRingKm(p, ring)
            if (best == null || d < best.second) best = z to d
        }
        return best?.takeIf { it.second <= maxKm }?.let { ZoneHit(it.first, false, it.second) }
    }

    /** Разстояние до най-близката граница с друга зона (km), за предупреждение близо до граница. */
    fun distanceToBoundaryKm(p: LatLon, zone: Zone1970): Double =
        rings.filter { it.first == zone }.minOf { distanceToRingKm(p, it.second) }

    private fun inside(p: LatLon, ring: List<LatLon>): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[j]
            if ((a.lat > p.lat) != (b.lat > p.lat) &&
                p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon
            ) inside = !inside
            j = i
        }
        return inside
    }

    private fun distanceToRingKm(p: LatLon, ring: List<LatLon>): Double {
        val kx = 111.32 * cos(p.lat.rad())
        val ky = 111.13
        var best = Double.MAX_VALUE
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            val ax = (a.lon - p.lon) * kx
            val ay = (a.lat - p.lat) * ky
            val bx = (b.lon - p.lon) * kx
            val by = (b.lat - p.lat) * ky
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            best = minOf(best, hypot(ax + t * dx, ay + t * dy))
        }
        return best
    }

    companion object {
        fun load(): Zones1970 {
            val rings = mutableListOf<Pair<Zone1970, MutableList<LatLon>>>()
            resource("zones1970.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    val s = line.trim()
                    if (s.isEmpty() || s.startsWith("#")) continue
                    if (s.startsWith("K")) {
                        rings += Zone1970.valueOf(s) to mutableListOf()
                    } else {
                        val (a, b) = s.split(' ')
                        rings.last().second += LatLon(a.toDouble(), b.toDouble())
                    }
                }
            }
            return Zones1970(rings)
        }
    }
}

enum class Zone1970(val label: String, val quadrant: String) {
    K3("К-3", "северозападна"),
    K5("К-5", "югоизточна"),
    K7("К-7", "североизточна"),
    K9("К-9", "югозападна"),
}

data class ZoneHit(val zone: Zone1970, val inside: Boolean, val distanceKm: Double)
