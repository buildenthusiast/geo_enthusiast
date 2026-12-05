package bg.geo.enthusiast.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Настройки на приложението (пазят се между пусканията). */
object Prefs {
    private lateinit var sp: SharedPreferences

    /** Светла тема с висок контраст за работа на слънце. */
    var light by mutableStateOf(false)
        private set
    var fontScale by mutableFloatStateOf(1f)
        private set

    // Външен GNSS приемник и NTRIP
    var btAddress by mutableStateOf("")
        private set
    var ntripHost by mutableStateOf("")
        private set
    var ntripPort by mutableStateOf("2101")
        private set
    var ntripMount by mutableStateOf("")
        private set
    var ntripUser by mutableStateOf("")
        private set
    var ntripPass by mutableStateOf("")
        private set
    var offlineMap by mutableStateOf("")
        private set

    fun load(ctx: Context) {
        sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        light = sp.getBoolean("light", false)
        fontScale = sp.getFloat("fontScale", 1f)
        btAddress = sp.getString("btAddress", "") ?: ""
        ntripHost = sp.getString("ntripHost", "") ?: ""
        ntripPort = sp.getString("ntripPort", "2101") ?: "2101"
        ntripMount = sp.getString("ntripMount", "") ?: ""
        ntripUser = sp.getString("ntripUser", "") ?: ""
        ntripPass = sp.getString("ntripPass", "") ?: ""
        offlineMap = sp.getString("offlineMap", "") ?: ""
    }

    fun saveLight(v: Boolean) {
        light = v
        sp.edit().putBoolean("light", v).apply()
    }

    fun saveFontScale(v: Float) {
        fontScale = v
        sp.edit().putFloat("fontScale", v).apply()
    }

    fun saveBtAddress(v: String) {
        btAddress = v
        sp.edit().putString("btAddress", v).apply()
    }

    fun saveOfflineMap(v: String) {
        offlineMap = v
        sp.edit().putString("offlineMap", v).apply()
    }

    fun saveNtrip(host: String, port: String, mount: String, user: String, pass: String) {
        ntripHost = host.trim()
        ntripPort = port.trim()
        ntripMount = mount.trim().removePrefix("/")
        ntripUser = user.trim()
        ntripPass = pass
        sp.edit()
            .putString("ntripHost", ntripHost)
            .putString("ntripPort", ntripPort)
            .putString("ntripMount", ntripMount)
            .putString("ntripUser", ntripUser)
            .putString("ntripPass", ntripPass)
            .apply()
    }
}
