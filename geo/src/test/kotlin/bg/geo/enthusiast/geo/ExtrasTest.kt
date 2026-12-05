package bg.geo.enthusiast.geo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExtrasTest {
    private fun near(e: Double, a: Double, tol: Double, what: String) =
        assertTrue(abs(e - a) <= tol, "$what: очаквано $e, получено $a")

    @Test
    fun krassovskyMatchesProj() {
        // PROJ: inverse Pulkovo 1942(58) to ETRS89 (4)
        val k = Krassovsky.fromBgs2005(LatLon(42.6977, 23.3219))
        near(42.698060609, k.lat, 2e-7, "φ")
        near(23.323381308, k.lon, 2e-7, "λ")
        val v = Krassovsky.fromBgs2005(LatLon(43.2141, 27.9147))
        near(43.214389227, v.lat, 2e-7, "φ")
        near(27.916142750, v.lon, 2e-7, "λ")
    }

    @Test
    fun nomenclature() {
        val s = Nomenclature.of(LatLon(42.6977, 23.3219))
        assertEquals("K-34", s.m1000000)
        assertEquals("K-34-47", s.m100000) // листът „София“
        assertEquals("K-34-47-Г", s.m50000)
        assertEquals("K-34-47-Г-в", s.m25000)
        assertEquals("K-34-47-Г-в-4", s.m10000)
        assertEquals("K-34-47-(235)", s.m5000)
        assertEquals("K-34-47-(235-д)", s.m2000)
        val v = Nomenclature.of(LatLon(43.2141, 27.9147))
        assertEquals("K-35-32-Б-г-1", v.m10000)
        assertEquals("K-35-32-(94-ж)", v.m2000)
    }

    @Test
    fun areaAndLength() {
        // Квадрат 100 × 100 m в Кадастралната система около Пловдив.
        val c = Lambert.BGS2005.forward(LatLon(42.1354, 24.7453))
        val sq = listOf(Plane(c.north, c.east), Plane(c.north + 100, c.east), Plane(c.north + 100, c.east + 100), Plane(c.north, c.east + 100))
            .map { Lambert.BGS2005.inverse(it) }
        val m = Measure.of(sq)
        val k = Lambert.BGS2005.scale(42.1354)
        near(10000.0 / (k * k), m.area, 0.01, "площ")
        near(400.0 / k, m.perimeter, 0.001, "обиколка")
        near(300.0 / k, m.length, 0.001, "дължина")
        assertTrue(abs(k - 1) < 0.001, "мащаб $k")
        near(1.0, Lambert.BGS2005.scale(42.0), 1e-9, "мащаб на стандартния паралел")
        near(0.0, Lambert.BGS2005.convergence(25.5), 1e-12, "сближение на осевия меридиан")
        assertTrue(Lambert.BGS2005.convergence(23.0) < 0)
    }

    @Test
    fun csvFormats() {
        val a = ImportParser.csv("Номер;X;Y;H\n1;4735953,349;490177,515;512,3\n2;4735960,0;490180,0;513\n", CoordSystem.KK2005)
        assertEquals(2, a.points.size)
        assertEquals(1, a.skipped)
        assertEquals("1", a.points[0].name)
        near(4735953.349, a.points[0].north, 1e-6, "X")
        near(512.3, a.points[0].h!!, 1e-9, "H")

        val b = ImportParser.csv("T1 4735953.349 490177.515\nT2 4735960 490180 100.5", CoordSystem.KK2005)
        assertEquals(listOf("T1", "T2"), b.points.map { it.name })
        assertEquals(null, b.points[0].h)

        // Разменени X и Y се оправят сами.
        val c = ImportParser.csv("490177.515,4735953.349\n490180.0,4735960.0", CoordSystem.KK2005)
        assertTrue(c.swapped)
        near(4735953.349, c.points[0].north, 1e-6, "X след размяна")

        val d = ImportParser.csv("5 4649304.381 8675530.774", CoordSystem.K3)
        assertEquals("5", d.points[0].name)
        val g = CoordSystem.K3.toGeo(d.points[0].north, d.points[0].east)!!
        near(42.758999603, g.lat, 1e-7, "К-3 → φ")
    }

    @Test
    fun dxf() {
        val text = listOf(
            "0", "SECTION", "2", "ENTITIES",
            "0", "POINT", "8", "0", "10", "490177.515", "20", "4735953.349", "30", "512.3",
            "0", "TEXT", "8", "0", "10", "490178.0", "20", "4735954.0", "30", "0", "40", "1", "1", "101",
            "0", "INSERT", "2", "PT", "10", "490300.0", "20", "4736000.0", "30", "0",
            "0", "ENDSEC", "0", "EOF",
        ).joinToString("\n")
        val r = ImportParser.dxf(text, CoordSystem.KK2005)
        assertEquals(2, r.points.size)
        assertEquals("101", r.points[0].name)
        near(4735953.349, r.points[0].north, 1e-6, "X")
        near(490177.515, r.points[0].east, 1e-6, "Y")
        assertEquals("D2", r.points[1].name)
        assertEquals(null, r.points[1].h)
    }
}

class NmeaTest {
    @Test
    fun gga() {
        val made = Nmea.makeGga(42.759, 25.38, 500.0, 12 * 3600 + 34 * 60 + 56)
        assertTrue(Nmea.checksumOk(made), made)
        val g = Nmea.gga(made)!!
        assertTrue(kotlin.math.abs(g.lat - 42.759) < 1e-6)
        assertTrue(kotlin.math.abs(g.lon - 25.38) < 1e-6)
        assertEquals(1, g.quality)
        val rtk = "\$GNGGA,123519.00,4245.53990,N,02522.79995,E,4,18,0.7,512.345,M,40.123,M,1.0,0001*"
        var cs = 0
        for (c in rtk.substring(1, rtk.length - 1)) cs = cs xor c.code
        val line = rtk + String.format("%02X", cs)
        val r = Nmea.gga(line)!!
        assertEquals("RTK Fix", r.qualityText)
        assertTrue(kotlin.math.abs(r.ellipsoidal!! - 552.468) < 1e-9)
        assertEquals(null, Nmea.gga(line.dropLast(1) + "0".takeIf { line.last() != '0' }.orEmpty().ifEmpty { "1" }))
        val gst = "\$GNGST,123519.00,0.5,0.02,0.01,45.0,0.012,0.009,0.020*"
        var c2 = 0
        for (c in gst.substring(1, gst.length - 1)) c2 = c2 xor c.code
        val s = Nmea.gst(gst + String.format("%02X", c2))!!
        assertTrue(kotlin.math.abs(s.horizontal - 0.015) < 1e-9)
    }
}
