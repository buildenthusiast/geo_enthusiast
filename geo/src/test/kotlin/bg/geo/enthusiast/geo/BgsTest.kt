package bg.geo.enthusiast.geo

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BgsTest {
    private fun dms(d: Int, m: Int, s: Double) = d + m / 60.0 + s / 3600.0

    private fun near(expected: Double, actual: Double, tol: Double, what: String) =
        assertTrue(abs(expected - actual) <= tol, "$what: очаквано $expected, получено $actual (разлика ${actual - expected})")

    /** Контролната точка от Инструкция РД-02-20-12 („Числен пример“). */
    private val ref = LatLon(dms(42, 45, 32.39857), dms(25, 22, 47.99705))

    @Test
    fun kadastralnaMatchesInstruction() {
        val p = Lambert.BGS2005.forward(ref)
        near(4735953.349, p.north, 0.001, "X")
        near(490177.515, p.east, 0.001, "Y")
    }

    @Test
    fun utmMatchesInstruction() {
        // Инструкцията дава точката и в зона 34 (меридиан 21°), извън собствената ѝ зона.
        val p34 = TransverseMercator.UTM34.forward(ref)
        near(4743363.328, p34.north, 0.002, "N34")
        near(858426.293, p34.east, 0.002, "E34")
        val p35 = TransverseMercator.UTM35.forward(ref)
        near(4735325.159, p35.north, 0.002, "N35")
        near(367440.101, p35.east, 0.002, "E35")
    }

    @Test
    fun system1970MatchesInstruction() {
        val pos = Bgs.position(ref)
        val expected = mapOf(
            Zone1970.K3 to Plane(4649304.381, 8675530.774),
            Zone1970.K5 to Plane(4670595.960, 9414446.567),
            Zone1970.K7 to Plane(4634943.012, 9434006.522),
            Zone1970.K9 to Plane(4612258.812, 8666944.116),
        )
        for (c in pos.k1970) {
            val e = expected.getValue(c.zone)
            val p = assertNotNull(c.plane, "${c.zone}")
            near(e.north, p.north, 0.01, "${c.zone} X")
            near(e.east, p.east, 0.01, "${c.zone} Y")
            // Обратно към географски.
            val back = assertNotNull(Bgs.from1970(c.zone, p))
            near(ref.lat, back.lat, 1e-8, "${c.zone} φ")
            near(ref.lon, back.lon, 1e-8, "${c.zone} λ")
        }
    }

    private data class City(val name: String, val lat: Double, val lon: Double, val kkN: Double, val kkE: Double, val u34N: Double, val u34E: Double, val u35N: Double, val u35E: Double, val zone: Zone1970)

    // Очакваните стойности са от PROJ 9.8 (EPSG:7801 и UTM на GRS80).
    private val cities = listOf(
        City("София", 42.6977, 23.3219, 4731436.0703, 321559.1776, 4729859.7609, 690183.6564, 4733808.2079, 198721.7206, Zone1970.K9),
        City("Варна", 43.2141, 27.9147, 4789304.0894, 696180.9536, 4807858.7706, 1061729.6193, 4784996.7811, 574296.5068, Zone1970.K7),
        City("Бургас", 42.5048, 27.4626, 4709582.6022, 661286.7227, 4726107.2521, 1031064.3820, 4705929.7335, 538007.1821, Zone1970.K5),
        City("Видин", 43.9962, 22.8679, 4876690.5019, 288867.2048, 4873146.8366, 649767.7521, 4879756.7755, 168681.0560, Zone1970.K3),
        City("Пловдив", 42.1354, 24.7453, 4666958.0223, 437607.6193, 4671602.1664, 809540.7387, 4667270.0925, 313662.5954, Zone1970.K9),
        City("Русе", 43.8356, 25.9657, 4855659.2023, 537460.0929, 4865611.2154, 899238.9035, 4854133.4021, 416847.0962, Zone1970.K7),
        City("Благоевград", 42.0209, 23.0943, 4656796.4387, 300778.8739, 4654218.5356, 673392.2569, 4659480.9458, 176618.7350, Zone1970.K9),
        City("Кърджали", 41.6338, 25.3777, 4610972.0765, 489808.5111, 4618383.7529, 864663.9802, 4610389.8701, 364875.2598, Zone1970.K5),
        City("Велико Търново", 43.0757, 25.6172, 4771133.6020, 509544.4557, 4779577.2098, 875905.7303, 4770149.0606, 387427.9626, Zone1970.K7),
        City("Плевен", 43.417, 24.6067, 4809426.2418, 427654.0121, 4813444.4333, 791991.2473, 4809905.7217, 306247.2296, Zone1970.K3),
    )

    @Test
    fun citiesAgainstProj() {
        for (c in cities) {
            val g = LatLon(c.lat, c.lon)
            val pos = Bgs.position(g, 600.0)
            near(c.kkN, pos.kk.north, 0.001, "${c.name} КК X")
            near(c.kkE, pos.kk.east, 0.001, "${c.name} КК Y")
            near(c.u34N, pos.utm34.north, 0.002, "${c.name} UTM34 N")
            near(c.u34E, pos.utm34.east, 0.002, "${c.name} UTM34 E")
            near(c.u35N, pos.utm35.north, 0.002, "${c.name} UTM35 N")
            near(c.u35E, pos.utm35.east, 0.002, "${c.name} UTM35 E")
            assertEquals(c.zone, pos.zone?.zone, "${c.name} зона 1970")
            assertTrue(pos.zone!!.inside, c.name)
            assertNotNull(pos.own1970, "${c.name} координати 1970")

            // Обратни преобразувания.
            val k = Bgs.fromKk(pos.kk)
            near(c.lat, k.lat, 1e-9, "${c.name} КК→φ")
            near(c.lon, k.lon, 1e-9, "${c.name} КК→λ")
            for ((zone, p) in listOf(34 to pos.utm34, 35 to pos.utm35)) {
                val u = Bgs.fromUtm(zone, p)
                near(c.lat, u.lat, 1e-9, "${c.name} UTM$zone→φ")
                near(c.lon, u.lon, 1e-9, "${c.name} UTM$zone→λ")
            }
            val b = assertNotNull(Bgs.from1970(pos.zone!!.zone, pos.own1970!!), "${c.name} 1970→")
            near(c.lat, b.lat, 1e-8, "${c.name} 1970→φ")
            near(c.lon, b.lon, 1e-8, "${c.name} 1970→λ")
        }
    }

    @Test
    fun heights() {
        // EGM2008 в София ≈ 44.60 m, във Варна ≈ 36.28 m.
        val sofia = Bgs.heights(LatLon(42.6977, 23.3219), 600.0)
        near(44.602, sofia.undulation!!, 0.01, "N София")
        near(600.0 - 44.602, sofia.evrf2007!!, 0.01, "EVRF2007 София")
        // Балтийските височини в България са средно с 0.228 m по-ниски от EVRF2007.
        near(sofia.evrf2007!! - sofia.baltic!!, Bgs.balticToEvrf(LatLon(42.6977, 23.3219)), 1e-9, "ΔH")
        near(0.228, Bgs.balticToEvrf(LatLon(42.625, 25.3767)), 1e-4, "ΔH в изходната точка")
        val varna = Bgs.heights(LatLon(43.2141, 27.9147), 40.0)
        near(36.276, varna.undulation!!, 0.01, "N Варна")
        val back = Bgs.ellipsoidalFromBaltic(LatLon(42.6977, 23.3219), sofia.baltic!!)!!
        near(600.0, back, 1e-6, "Балтийска→елипсоидна")
    }

    @Test
    fun wholeCountrySweep() {
        // Решетка през 0.05° върху България: собствената зона трябва да има координати и обратното да се връща.
        var inside = 0
        var noGrid = 0
        var lat = 41.2
        while (lat <= 44.2) {
            var lon = 22.4
            while (lon <= 28.6) {
                val g = LatLon(lat, lon)
                val pos = Bgs.position(g)
                val z = pos.zone
                if (z != null && z.inside) {
                    inside++
                    val p = pos.own1970
                    if (p == null) noGrid++ else {
                        val b = assertNotNull(Bgs.from1970(z.zone, p), "обратно при $g")
                        near(g.lat, b.lat, 1e-7, "φ $g")
                        near(g.lon, b.lon, 1e-7, "λ $g")
                    }
                }
                lon += 0.05
            }
            lat += 0.05
        }
        println("Точки в зони: $inside, без решетка: $noGrid")
        assertTrue(inside > 3000)
        assertTrue(noGrid < inside * 0.08, "без решетка: $noGrid от $inside")
    }

    @Test
    fun outsideBulgaria() {
        val athens = Bgs.position(LatLon(37.98, 23.73), 100.0)
        assertEquals(null, athens.zone)
        assertEquals(null, athens.heights?.undulation)
    }

    @Test
    fun formatting() {
        assertEquals("42°45'32.3986\"", Format.dms(ref.lat))
        assertEquals("25°00'00.0000\"", Format.dms(24.99999999999))
        val (d, az) = distanceAzimuth(Plane(0.0, 0.0), Plane(-100.0, -100.0))
        near(hypot(100.0, 100.0), d, 1e-9, "разстояние")
        near(225.0, az, 1e-9, "азимут")
    }
}
