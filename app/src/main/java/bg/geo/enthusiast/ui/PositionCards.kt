package bg.geo.enthusiast.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.geo.enthusiast.geo.Format
import bg.geo.enthusiast.geo.Position

/** Всички карти с координати за една позиция (използва се от GPS, картата, точките и конвертора). */
@Composable
fun PositionCards(pos: Position, accuracy: Float? = null, verticalAccuracy: Float? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val hAcc = accuracy?.let { " ±${Format.m(it.toDouble(), 1)} m" } ?: ""

        Section("БГС2005 Кадастрална$hAcc", highlight = true) {
            ValueRow("X (север)", Format.m(pos.kk.north), big = true)
            ValueRow("Y (изток)", Format.m(pos.kk.east), big = true)
            Hint("Ламбертова проекция, EPSG:7801. Докосни стойност, за да я копираш.")
        }

        Zone1970Card(pos)

        HeightsCard(pos, verticalAccuracy)

        Section("UTM ${pos.utmZone}N (БГС2005)") {
            ValueRow("N", Format.m(pos.utm.north))
            ValueRow("E", Format.m(pos.utm.east))
            val other = if (pos.utmZone == 34) 35 else 34
            val o = if (other == 34) pos.utm34 else pos.utm35
            Hint("В зона ${other}N: N ${Format.m(o.north)}  E ${Format.m(o.east)}")
        }

        Section("Географски БГС2005 / WGS84") {
            ValueRow("Ширина", Format.deg(pos.geo.lat), copyText = Format.m(pos.geo.lat, 8))
            ValueRow("Дължина", Format.deg(pos.geo.lon), copyText = Format.m(pos.geo.lon, 8))
            ValueRow("φ", Format.dms(pos.geo.lat))
            ValueRow("λ", Format.dms(pos.geo.lon))
            ValueRow("Google", "${Format.m(pos.geo.lat, 6)}, ${Format.m(pos.geo.lon, 6)}")
        }
    }
}

@Composable
private fun Zone1970Card(pos: Position) {
    var all by rememberSaveable { mutableStateOf(false) }
    val z = pos.zone
    val title = if (z == null) "Система 1970" else "Система 1970 · ${z.zone.label} (${z.zone.quadrant})"
    Section(title, trailing = { TextButton(onClick = { all = !all }) { Text(if (all) "Скрий" else "Всички зони", fontSize = 13.sp) } }) {
        when {
            z == null -> Hint("Точката е извън зоните на системата 1970.")
            pos.own1970 == null -> Hint("Точката е в зона ${z.zone.label}, но извън обхвата на трансформационната решетка (близо до границата на страната).")
            else -> {
                ValueRow("X", Format.m(pos.own1970!!.north), big = true)
                ValueRow("Y", Format.m(pos.own1970!!.east), big = true)
            }
        }
        if (z != null && !z.inside) {
            Hint("Точката е извън очертанията на зоните, ${Format.m(z.distanceKm, 1)} km от зона ${z.zone.label}.", color = Gold)
        }
        if (all) {
            for (c in pos.k1970) {
                val p = c.plane
                ValueRow(
                    c.zone.label,
                    if (p == null) "извън решетката" else "${Format.m(p.north, 2)}  ${Format.m(p.east, 2)}",
                    copyText = if (p == null) "" else "${Format.m(p.north)} ${Format.m(p.east)}",
                )
            }
        }
        Hint("По решетките на АГКК (точност на преобразуването ~0.1 m). Номерът на зоната е по официалните ѝ граници.")
    }
}

@Composable
private fun HeightsCard(pos: Position, verticalAccuracy: Float?) {
    val h = pos.heights
    val vAcc = verticalAccuracy?.let { " ±${Format.m(it.toDouble(), 1)} m" } ?: ""
    Section("Височини$vAcc") {
        if (h == null) {
            Hint("Няма височина от GPS.")
            return@Section
        }
        h.baltic?.let { ValueRow("Балтийска", "${Format.m(it, 2)} m", big = true, copyText = Format.m(it, 3)) }
        h.evrf2007?.let { ValueRow("EVRF2007", "${Format.m(it, 2)} m", copyText = Format.m(it, 3)) }
        ValueRow("Елипсоидна", "${Format.m(h.ellipsoidal, 2)} m", copyText = Format.m(h.ellipsoidal, 3))
        h.undulation?.let { ValueRow("Аномалия ζ", "${Format.m(it, 2)} m", copyText = Format.m(it, 3)) }
        if (h.undulation == null) Hint("Извън България: няма модел на геоида.")
        Hint("Нормална височина = елипсоидна − ζ (EGM2008). Балтийска = EVRF2007 − 0.228 m (Инструкция РД-02-20-12).")
    }
}
