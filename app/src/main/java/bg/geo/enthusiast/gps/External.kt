package bg.geo.enthusiast.gps

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import bg.geo.enthusiast.data.Prefs
import bg.geo.enthusiast.geo.Gst
import bg.geo.enthusiast.geo.Nmea
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/**
 * Външен GNSS приемник по Bluetooth (сериен профил SPP, NMEA) и NTRIP клиент,
 * който праща корекциите (RTCM) към приемника, например от BULiPOS.
 */
object External {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val main = Handler(Looper.getMainLooper())

    var status by mutableStateOf("Не е свързан")
        private set
    var connected by mutableStateOf(false)
        private set
    var ntripStatus by mutableStateOf("Изключен")
        private set
    var ntripBytes by mutableLongStateOf(0L)
        private set
    var lastNmea by mutableStateOf("")
        private set

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var ntripSocket: Socket? = null
    @Volatile private var lastGgaLine: String? = null
    @Volatile private var running = false
    @Volatile private var ntripRunning = false

    @SuppressLint("MissingPermission")
    fun pairedDevices(ctx: Context): List<BluetoothDevice> {
        val a: BluetoothAdapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return runCatching { a.bondedDevices.toList().sortedBy { it.name ?: it.address } }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    fun deviceName(d: BluetoothDevice): String = runCatching { d.name }.getOrNull() ?: d.address

    @SuppressLint("MissingPermission")
    fun connect(ctx: Context, address: String) {
        disconnect()
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            status = "Bluetooth е изключен"
            return
        }
        Prefs.saveBtAddress(address)
        running = true
        status = "Свързване…"
        Thread {
            try {
                val dev = adapter.getRemoteDevice(address)
                adapter.cancelDiscovery()
                val s = dev.createRfcommSocketToServiceRecord(SPP)
                s.connect()
                socket = s
                out = s.outputStream
                main.post {
                    connected = true
                    status = "Свързан с ${deviceName(dev)}"
                }
                readNmea(s.inputStream)
            } catch (e: Exception) {
                main.post { status = "Грешка: ${e.message ?: e.javaClass.simpleName}" }
            } finally {
                closeBt()
                main.post {
                    connected = false
                    Gps.externalStopped()
                    if (running) status = "Връзката прекъсна"
                }
            }
        }.start()
    }

    private fun readNmea(input: InputStream) {
        val reader = input.bufferedReader(Charsets.US_ASCII)
        var gst: Gst? = null
        while (running) {
            val line = reader.readLine() ?: break
            val t = line.trim()
            if (t.length < 6 || !t.startsWith("$")) continue
            when {
                t.substring(3, 6) == "GST" -> Nmea.gst(t)?.let { gst = it }
                t.substring(3, 6) == "GGA" -> {
                    val g = Nmea.gga(t) ?: continue
                    lastGgaLine = t
                    val sd = gst
                    // Без GST: груба оценка по HDOP (≈ 3 m × HDOP за единично решение).
                    val acc = sd?.horizontal ?: when (g.quality) {
                        4 -> 0.03
                        5 -> 0.3
                        2 -> 1.0 * (g.hdop ?: 1.0)
                        else -> 3.0 * (g.hdop ?: 1.0)
                    }
                    val f = Fix(
                        lat = g.lat,
                        lon = g.lon,
                        altitude = g.ellipsoidal,
                        accuracy = acc.toFloat(),
                        verticalAccuracy = (sd?.altSd ?: (acc * 2)).toFloat(),
                        elapsedMs = SystemClock.elapsedRealtime(),
                    )
                    main.post {
                        lastNmea = t
                        Gps.externalFix(f, g.qualityText + (g.correctionAge?.let { " · корекции преди ${it.toInt()} s" } ?: ""), g.satellites)
                    }
                }
            }
        }
    }

    private fun closeBt() {
        runCatching { socket?.close() }
        socket = null
        out = null
    }

    fun disconnect() {
        running = false
        stopNtrip()
        closeBt()
        connected = false
        Gps.externalStopped()
        status = "Не е свързан"
    }

    /** NTRIP v1: прост поток след „ICY 200 OK“. На всеки 10 s се праща GGA (нужно за VRS). */
    fun startNtrip() {
        stopNtrip()
        val host = Prefs.ntripHost
        val port = Prefs.ntripPort.toIntOrNull() ?: 2101
        val mount = Prefs.ntripMount
        if (host.isBlank() || mount.isBlank()) {
            ntripStatus = "Попълни адрес и точка за достъп"
            return
        }
        ntripRunning = true
        ntripBytes = 0
        ntripStatus = "Свързване с $host…"
        Thread {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 15000)
                s.soTimeout = 30000
                ntripSocket = s
                val auth = Base64.encodeToString("${Prefs.ntripUser}:${Prefs.ntripPass}".toByteArray(), Base64.NO_WRAP)
                val req = "GET /$mount HTTP/1.0\r\n" +
                    "User-Agent: NTRIP GeoEnthusiast/1.0\r\n" +
                    "Accept: */*\r\n" +
                    "Authorization: Basic $auth\r\n" +
                    "Connection: close\r\n\r\n"
                val os = s.getOutputStream()
                os.write(req.toByteArray(Charsets.US_ASCII))
                lastGgaLine?.let { os.write("$it\r\n".toByteArray(Charsets.US_ASCII)) }
                os.flush()
                val input = s.getInputStream()
                val head = readHeader(input)
                if (!head.startsWith("ICY 200") && !head.contains(" 200 ")) {
                    val first = head.lineSequence().firstOrNull().orEmpty()
                    error(if (first.contains("401")) "грешно име или парола" else first.ifBlank { "няма отговор" })
                }
                main.post { ntripStatus = "Получава корекции" }
                var lastGga = SystemClock.elapsedRealtime()
                val buf = ByteArray(4096)
                while (ntripRunning) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out?.write(buf, 0, n)
                    main.post { ntripBytes += n }
                    if (SystemClock.elapsedRealtime() - lastGga > 10000) {
                        lastGgaLine?.let { os.write("$it\r\n".toByteArray(Charsets.US_ASCII)); os.flush() }
                        lastGga = SystemClock.elapsedRealtime()
                    }
                }
                main.post { if (ntripRunning) ntripStatus = "Връзката с NTRIP прекъсна" }
            } catch (e: Exception) {
                main.post { ntripStatus = "Грешка: ${e.message ?: e.javaClass.simpleName}" }
            } finally {
                runCatching { ntripSocket?.close() }
                ntripSocket = null
            }
        }.start()
    }

    private fun readHeader(input: InputStream): String {
        val sb = StringBuilder()
        while (sb.length < 4096) {
            val c = input.read()
            if (c < 0) break
            sb.append(c.toChar())
            if (sb.startsWith("ICY 200 OK") && sb.endsWith("\r\n")) break
            if (sb.endsWith("\r\n\r\n")) break
        }
        return sb.toString()
    }

    fun stopNtrip() {
        ntripRunning = false
        runCatching { ntripSocket?.close() }
        ntripSocket = null
        ntripStatus = "Изключен"
    }
}
