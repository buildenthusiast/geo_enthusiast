package bg.geo.enthusiast.data

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import bg.geo.enthusiast.geo.Bgs
import bg.geo.enthusiast.geo.Format
import bg.geo.enthusiast.geo.LatLon
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Запазена точка. Пазят се само географските координати и височината; останалото се смята наново. */
data class SavedPoint(
    val id: Long,
    val name: String,
    val time: Long,
    val lat: Double,
    val lon: Double,
    /** Елипсоидна височина (m) или null. */
    val h: Double?,
    val accuracy: Float?,
    val verticalAccuracy: Float?,
    /** Брой осреднени измервания (1 за единично). */
    val count: Int,
    val note: String = "",
    /** Група, напр. името на внесения файл или измерването. */
    val group: String = "",
    /** Отбелязана като намерена при трасиране. */
    val found: Boolean = false,
) {
    val latLon get() = LatLon(lat, lon)

    fun toJson() = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("time", time)
        put("lat", lat)
        put("lon", lon)
        h?.let { put("h", it) }
        accuracy?.let { put("acc", it.toDouble()) }
        verticalAccuracy?.let { put("vacc", it.toDouble()) }
        put("count", count)
        put("note", note)
        put("group", group)
        put("found", found)
    }

    companion object {
        fun fromJson(o: JSONObject) = SavedPoint(
            id = o.getLong("id"),
            name = o.optString("name"),
            time = o.optLong("time"),
            lat = o.getDouble("lat"),
            lon = o.getDouble("lon"),
            h = if (o.has("h")) o.getDouble("h") else null,
            accuracy = if (o.has("acc")) o.getDouble("acc").toFloat() else null,
            verticalAccuracy = if (o.has("vacc")) o.getDouble("vacc").toFloat() else null,
            count = o.optInt("count", 1),
            note = o.optString("note"),
            group = o.optString("group"),
            found = o.optBoolean("found", false),
        )
    }
}

object Points {
    var list by mutableStateOf<List<SavedPoint>>(emptyList())
        private set

    /** Точка, към която се води навигация (id). */
    var targetId by mutableStateOf<Long?>(null)

    val target get() = list.firstOrNull { it.id == targetId }

    private lateinit var file: File

    fun load(ctx: Context) {
        file = File(ctx.filesDir, "points.json")
        list = runCatching {
            val a = JSONArray(file.readText())
            (0 until a.length()).map { SavedPoint.fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private fun save() {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        val tmp = File(file.parentFile, "points.json.tmp")
        tmp.writeText(a.toString(1))
        tmp.renameTo(file)
    }

    fun nextName(): String = "Т${list.size + 1}"

    fun add(p: SavedPoint) {
        list = list + p
        save()
    }

    fun update(p: SavedPoint) {
        list = list.map { if (it.id == p.id) p else it }
        save()
    }

    fun addAll(ps: List<SavedPoint>) {
        list = list + ps
        save()
    }

    fun deleteGroup(group: String) {
        list = list.filterNot { it.group == group }
        if (target == null) targetId = null
        save()
    }

    /** Следващата неоткрита точка от същата група (за трасиране една след друга). */
    fun nextInGroup(p: SavedPoint): SavedPoint? {
        val g = list.filter { it.group == p.group }
        val i = g.indexOfFirst { it.id == p.id }
        return (g.drop(i + 1) + g.take(i)).firstOrNull { !it.found }
    }

    fun delete(id: Long) {
        list = list.filterNot { it.id == id }
        if (targetId == id) targetId = null
        save()
    }

    private val dateFormat get() = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US)

    fun date(t: Long): String = dateFormat.format(Date(t))

    fun shareText(p: SavedPoint): String {
        val pos = Bgs.position(p.latLon, p.h)
        return Format.share(pos, p.name, p.accuracy?.toDouble()) + "\n" + date(p.time) +
            (if (p.count > 1) "\nОсреднени измервания: ${p.count}" else "") +
            (if (p.note.isNotBlank()) "\n${p.note}" else "")
    }

    /** CSV с всички системи, разделител „;“ (отваря се направо в Excel). */
    fun csv(points: List<SavedPoint>): String = buildString {
        appendLine(
            listOf(
                "Име", "Дата", "Ширина", "Дължина", "КК2005 X", "КК2005 Y", "UTM зона", "UTM N", "UTM E",
                "Зона 1970", "1970 X", "1970 Y", "Елипсоидна h", "Балтийска H", "EVRF2007 H",
                "Точност m", "Верт. точност m", "Измервания", "Бележка",
            ).joinToString(";"),
        )
        for (p in points) {
            val pos = Bgs.position(p.latLon, p.h)
            val own = pos.own1970
            fun q(s: String) = if (s.contains(';') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s
            appendLine(
                listOf(
                    q(p.name), date(p.time), Format.m(p.lat, 9), Format.m(p.lon, 9),
                    Format.m(pos.kk.north), Format.m(pos.kk.east),
                    "${pos.utmZone}N", Format.m(pos.utm.north), Format.m(pos.utm.east),
                    pos.zone?.zone?.label ?: "", own?.let { Format.m(it.north) } ?: "", own?.let { Format.m(it.east) } ?: "",
                    p.h?.let { Format.m(it) } ?: "",
                    pos.heights?.baltic?.let { Format.m(it) } ?: "",
                    pos.heights?.evrf2007?.let { Format.m(it) } ?: "",
                    p.accuracy?.let { Format.m(it.toDouble(), 1) } ?: "",
                    p.verticalAccuracy?.let { Format.m(it.toDouble(), 1) } ?: "",
                    p.count.toString(), q(p.note),
                ).joinToString(";"),
            )
        }
    }

    fun shareCsv(ctx: Context, points: List<SavedPoint>) {
        val dir = File(ctx.cacheDir, "export").apply { mkdirs() }
        val f = File(dir, "geo-enthusiast-tochki-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.csv")
        // BOM, за да разпознае Excel кирилицата.
        f.writeText("﻿" + csv(points))
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, f.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Експорт на точките").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareText(ctx: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ctx.startActivity(Intent.createChooser(send, "Сподели").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
