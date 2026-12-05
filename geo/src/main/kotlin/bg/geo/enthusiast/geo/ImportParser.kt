package bg.geo.enthusiast.geo

import kotlin.math.hypot

/** Ред от внесен файл: north = X, east = Y (по българския обичай), h по избор. */
data class RawPoint(val name: String, val north: Double, val east: Double, val h: Double?)

data class ParseResult(val points: List<RawPoint>, val skipped: Int, val swapped: Boolean = false)

/** Входни системи за внасяне и конвертора. */
enum class CoordSystem(val label: String) {
    KK2005("БГС2005 Кадастрална"),
    K3("1970 К-3"),
    K5("1970 К-5"),
    K7("1970 К-7"),
    K9("1970 К-9"),
    UTM34("UTM 34N"),
    UTM35("UTM 35N"),
    GEO("Географски (φ λ)");

    val zone1970: Zone1970?
        get() = when (this) {
            K3 -> Zone1970.K3
            K5 -> Zone1970.K5
            K7 -> Zone1970.K7
            K9 -> Zone1970.K9
            else -> null
        }

    /** Превръща X/Y (или φ/λ) в географски. null, ако е извън обхвата. */
    fun toGeo(north: Double, east: Double): LatLon? = runCatching {
        when (this) {
            KK2005 -> Bgs.fromKk(Plane(north, east))
            UTM34 -> Bgs.fromUtm(34, Plane(north, east))
            UTM35 -> Bgs.fromUtm(35, Plane(north, east))
            GEO -> LatLon(north, east)
            else -> Bgs.from1970(zone1970!!, Plane(north, east))
        }
    }.getOrNull()?.takeIf { !it.lat.isNaN() && !it.lon.isNaN() && it.lat in 30.0..60.0 && it.lon in 10.0..40.0 }

    /** Дали X и Y изглеждат разменени (X е на север, около 4.4–4.95 милиона метра). */
    fun looksSwapped(north: Double, east: Double): Boolean = when (this) {
        GEO -> north < east && east in 40.0..45.0 && north in 21.0..30.0
        K3, K5, K7, K9 -> north > east
        else -> north < east
    }
}

object ImportParser {
    private val number = Regex("^[-+]?[0-9]+([.,][0-9]+)?$")

    private fun num(s: String, commaDecimal: Boolean): Double? {
        val t = s.trim().trim('"')
        if (!number.matches(t)) return null
        if (t.contains(',') && !commaDecimal) return null
        return t.replace(',', '.').toDoubleOrNull()
    }

    /**
     * CSV/TXT: „име X Y [H]“ или „X Y [H]“, разделител ; , табулация или интервал.
     * Заглавен ред и празни редове се пропускат.
     */
    fun csv(text: String, system: CoordSystem): ParseResult {
        val lines = text.removePrefix("﻿").lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val sample = lines.take(20).joinToString("\n")
        val head = lines.take(20)
        fun numericFields(sep: Regex, comma: Boolean) =
            head.count { l -> l.split(sep).count { num(it, comma) != null } >= 2 }
        val delimiter: Regex = when {
            sample.count { it == ';' } >= head.size -> Regex(";")
            sample.count { it == '\t' } >= head.size -> Regex("\t")
            numericFields(Regex(","), false) > numericFields(Regex("\\s+"), true) -> Regex(",")
            else -> Regex("\\s+")
        }
        val commaDecimal = delimiter.pattern != ","
        val out = mutableListOf<RawPoint>()
        var skipped = 0
        for (line in lines) {
            val f = line.split(delimiter).map { it.trim() }.filter { it.isNotEmpty() }
            val nums = f.map { num(it, commaDecimal) }
            val p = when {
                f.size >= 3 && nums[0] == null && nums[1] != null && nums[2] != null ->
                    RawPoint(f[0].trim('"'), nums[1]!!, nums[2]!!, nums.getOrNull(3))
                f.size >= 3 && nums[0] != null && nums[1] != null && nums[2] != null && f.size >= 4 && nums[3] != null ->
                    // „номер X Y H“ с числов номер
                    RawPoint(f[0], nums[1]!!, nums[2]!!, nums[3])
                f.size == 3 && nums.all { it != null } && looksLikeNumberedPoint(nums[0]!!, nums[1]!!, nums[2]!!, system) ->
                    RawPoint(f[0], nums[1]!!, nums[2]!!, null)
                f.size >= 2 && nums[0] != null && nums[1] != null ->
                    RawPoint("Т${out.size + 1}", nums[0]!!, nums[1]!!, nums.getOrNull(2))
                else -> null
            }
            if (p == null) skipped++ else out += p
        }
        return fixSwap(out, skipped, system)
    }

    /** При три числа: първото е номер, ако второто и третото приличат на X и Y. */
    private fun looksLikeNumberedPoint(a: Double, b: Double, c: Double, system: CoordSystem): Boolean {
        if (system == CoordSystem.GEO) return a == kotlin.math.floor(a) && b in 30.0..60.0
        return a == kotlin.math.floor(a) && a < 1_000_000 && b > 1_000_000 && c > 100_000
    }

    private fun fixSwap(list: List<RawPoint>, skipped: Int, system: CoordSystem): ParseResult {
        if (list.isEmpty()) return ParseResult(list, skipped)
        val swapped = list.count { system.looksSwapped(it.north, it.east) } > list.size / 2
        return if (swapped) ParseResult(list.map { it.copy(north = it.east, east = it.north) }, skipped, true)
        else ParseResult(list, skipped)
    }

    /**
     * DXF (текстов): точки от POINT и INSERT (блокове). В CAD оста X е нашето Y (изток),
     * а оста Y е нашето X (север). Името се взима от най-близкия текст до 5 m.
     */
    fun dxf(text: String, system: CoordSystem): ParseResult {
        val lines = text.lines().map { it.trim() }
        data class Ent(val type: String, var x: Double? = null, var y: Double? = null, var z: Double? = null, var text: String? = null)
        val ents = mutableListOf<Ent>()
        var inEntities = false
        var cur: Ent? = null
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].toIntOrNull()
            val value = lines[i + 1]
            i += 2
            if (code == null) continue
            if (code == 2 && value == "ENTITIES") inEntities = true
            if (code == 0) {
                cur?.let { ents += it }
                cur = null
                if (value == "ENDSEC") inEntities = false
                if (inEntities && value in setOf("POINT", "INSERT", "TEXT", "MTEXT")) cur = Ent(value)
                continue
            }
            val e = cur ?: continue
            when (code) {
                10 -> if (e.x == null) e.x = value.toDoubleOrNull()
                20 -> if (e.y == null) e.y = value.toDoubleOrNull()
                30 -> if (e.z == null) e.z = value.toDoubleOrNull()
                1 -> if (e.text == null) e.text = value.replace(Regex("\\\\[A-Za-z][^;]*;|[{}]"), "")
            }
        }
        cur?.let { ents += it }
        val texts = ents.filter { (it.type == "TEXT" || it.type == "MTEXT") && it.x != null && it.y != null && !it.text.isNullOrBlank() }
        val pts = ents.filter { (it.type == "POINT" || it.type == "INSERT") && it.x != null && it.y != null }
        val out = pts.mapIndexed { idx, p ->
            val label = texts.minByOrNull { hypot(it.x!! - p.x!!, it.y!! - p.y!!) }
                ?.takeIf { hypot(it.x!! - p.x!!, it.y!! - p.y!!) <= 5.0 }?.text?.trim()
            RawPoint(label ?: "D${idx + 1}", north = p.y!!, east = p.x!!, h = p.z?.takeIf { it != 0.0 })
        }
        return fixSwap(out, 0, system)
    }
}
