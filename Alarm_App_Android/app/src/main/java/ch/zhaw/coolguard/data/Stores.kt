package ch.zhaw.coolguard.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * MQTT-Passwörter der Geräte, verschlüsselt mit einem Schlüssel aus dem Android Keystore.
 * Der Klartext steht nie in einer Datei. Nach einem Geräte-Umzug sind sie nicht mehr lesbar
 * (der Keystore-Schlüssel bleibt auf dem alten Handy), dann gelten sie als fehlend.
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("coolguard_secret", Context.MODE_PRIVATE)
    private val alias = "coolguard_secret_key"

    fun getPassword(deviceKey: String): String? {
        val stored = try { prefs.getString(prefKey(deviceKey), null) } catch (_: ClassCastException) { null } ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val data = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Passwort nicht lesbar", e)
            null
        }
    }

    fun setPassword(deviceKey: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(prefKey(deviceKey), Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }

    fun removePassword(deviceKey: String) {
        prefs.edit().remove(prefKey(deviceKey)).apply()
    }

    private fun prefKey(deviceKey: String) = "pw_$deviceKey"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    private companion object {
        const val TAG = "SecretStore"
    }
}

/** Liest einen Wert; hat er den falschen Typ (z.B. nach einem Update), gilt der Standardwert. */
private inline fun <T> readOr(default: T, read: () -> T): T =
    try { read() } catch (_: ClassCastException) { default }

/** App-Einstellungen in SharedPreferences, als StateFlow für die Oberfläche. */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("coolguard_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(change: (AppSettings) -> AppSettings) {
        val s = change(_settings.value)
        prefs.edit()
            .putBoolean("alarmEnabled", s.alarmEnabled)
            .putBoolean("soundAndVibration", s.soundAndVibration)
            .putBoolean("notifyClear", s.notifyClear)
            .putBoolean("ringInSilent", s.ringInSilent)
            .putBoolean("maxVolume", s.maxVolume)
            .putString("alarmTone", s.alarmTone)
            .putString("alarmToneTitle", s.alarmToneTitle)
            .putString("forwardText", s.forwardText)
            .putString("whatsappName", s.whatsappName)
            .putString("whatsappNumber", s.whatsappNumber)
            .putString("callName", s.callName)
            .putString("callNumber", s.callNumber)
            .putBoolean("backgroundService", s.backgroundService)
            .putInt("alarmDelaySec", s.alarmDelaySec)
            .putInt("offlineMin", s.offlineMin)
            .apply()
        _settings.value = s
    }

    private fun load(): AppSettings {
        val d = AppSettings()
        // Jeder Wert einzeln: ein defekter Eintrag setzt nur diesen auf den Standard zurück
        return AppSettings(
            alarmEnabled = readOr(d.alarmEnabled) { prefs.getBoolean("alarmEnabled", d.alarmEnabled) },
            soundAndVibration = readOr(d.soundAndVibration) { prefs.getBoolean("soundAndVibration", d.soundAndVibration) },
            notifyClear = readOr(d.notifyClear) { prefs.getBoolean("notifyClear", d.notifyClear) },
            ringInSilent = readOr(d.ringInSilent) { prefs.getBoolean("ringInSilent", d.ringInSilent) },
            maxVolume = readOr(d.maxVolume) { prefs.getBoolean("maxVolume", d.maxVolume) },
            alarmTone = readOr(d.alarmTone) { prefs.getString("alarmTone", d.alarmTone) ?: d.alarmTone },
            alarmToneTitle = readOr(d.alarmToneTitle) { prefs.getString("alarmToneTitle", d.alarmToneTitle) ?: d.alarmToneTitle },
            forwardText = readOr(d.forwardText) { prefs.getString("forwardText", d.forwardText) ?: d.forwardText },
            whatsappName = readOr(d.whatsappName) { prefs.getString("whatsappName", d.whatsappName) ?: d.whatsappName },
            whatsappNumber = readOr(d.whatsappNumber) { prefs.getString("whatsappNumber", d.whatsappNumber) ?: d.whatsappNumber },
            callName = readOr(d.callName) { prefs.getString("callName", d.callName) ?: d.callName },
            callNumber = readOr(d.callNumber) { prefs.getString("callNumber", d.callNumber) ?: d.callNumber },
            backgroundService = readOr(d.backgroundService) { prefs.getBoolean("backgroundService", d.backgroundService) },
            alarmDelaySec = readOr(d.alarmDelaySec) { prefs.getInt("alarmDelaySec", d.alarmDelaySec) },
            offlineMin = readOr(d.offlineMin) { prefs.getInt("offlineMin", d.offlineMin) },
        )
    }
}

/** Liste der Geräte, als JSON in SharedPreferences. */
class DeviceStore(context: Context) {
    private val prefs = context.getSharedPreferences("coolguard_devices", Context.MODE_PRIVATE)
    private val _devices = MutableStateFlow(load())
    val devices: StateFlow<List<Device>> = _devices.asStateFlow()

    fun get(key: String): Device? = _devices.value.firstOrNull { it.key == key }

    @Synchronized
    fun upsert(device: Device) {
        val list = _devices.value.toMutableList()
        val i = list.indexOfFirst { it.key == device.key }
        if (i >= 0) list[i] = device else list += device
        save(list)
    }

    @Synchronized
    fun update(key: String, change: (Device) -> Device) {
        val current = get(key) ?: return
        val updated = change(current)
        if (updated != current) upsert(updated)
    }

    @Synchronized
    fun remove(key: String): Device? {
        val d = get(key) ?: return null
        save(_devices.value.filterNot { it.key == key })
        return d
    }

    @Synchronized
    fun insertAt(index: Int, device: Device) {
        val list = _devices.value.toMutableList()
        list.add(index.coerceIn(0, list.size), device)
        save(list)
    }

    private fun save(list: List<Device>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject()
                    .put("key", d.key).put("name", d.name).put("deviceId", d.deviceId)
                    .put("host", d.host).put("port", d.port).put("tls", d.tls)
                    .put("username", d.username).put("uplinkTopic", d.uplinkTopic)
                    .put("soll", d.soll)
                    .put("sollPending", d.sollPending ?: JSONObject.NULL)
                    .put("sollPendingSince", d.sollPendingSince)
            )
        }
        prefs.edit().putString(KEY_DEVICES, arr.toString()).apply()
        _devices.value = list
    }

    /**
     * Jeder Eintrag einzeln: ein defekter Eintrag wird übersprungen, die übrigen Geräte bleiben.
     * Ist die ganze Liste unlesbar, bleibt der Text unter [KEY_CORRUPT] erhalten, statt verloren zu gehen.
     */
    private fun load(): List<Device> {
        val text = readOr<String?>(null) { prefs.getString(KEY_DEVICES, null) } ?: return emptyList()
        val arr = try {
            JSONArray(text)
        } catch (e: Exception) {
            Log.w(TAG, "Geräteliste unlesbar, Kopie gesichert", e)
            prefs.edit().putString(KEY_CORRUPT, text).apply()
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            try {
                val o = arr.getJSONObject(i)
                Device(
                    key = o.getString("key"),
                    name = o.optString("name"),
                    deviceId = o.optString("deviceId"),
                    host = o.optString("host", Device.DEFAULT_HOST).ifBlank { Device.DEFAULT_HOST },
                    port = o.optInt("port", Device.DEFAULT_PORT_TLS).takeIf { it in 1..65535 } ?: Device.DEFAULT_PORT_TLS,
                    tls = o.optBoolean("tls", true),
                    username = o.optString("username"),
                    uplinkTopic = o.optString("uplinkTopic"),
                    soll = o.optDouble("soll", 8.0).takeUnless { it.isNaN() } ?: 8.0,
                    sollPending = if (o.isNull("sollPending")) null else o.optDouble("sollPending").takeUnless { it.isNaN() },
                    sollPendingSince = o.optLong("sollPendingSince", 0L),
                )
            } catch (e: Exception) {
                Log.w(TAG, "Geräte-Eintrag $i übersprungen", e)
                null
            }
        }
    }

    private companion object {
        const val TAG = "DeviceStore"
        const val KEY_DEVICES = "devices"
        const val KEY_CORRUPT = "devices_corrupt"
    }
}

/** Zwischenspeicher der Messwerte (für Verlauf und CSV), höchstens 8 Tage. */
class SampleDb(context: Context) : SQLiteOpenHelper(context, "coolguard.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE samples (device TEXT NOT NULL, ts INTEGER NOT NULL, innen REAL, aussen REAL, " +
                "grenzwert REAL, alarm INTEGER, PRIMARY KEY (device, ts))"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun insert(deviceKey: String, list: List<Measurement>) {
        if (list.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (m in list) {
                val cv = ContentValues().apply {
                    put("device", deviceKey)
                    put("ts", m.ts)
                    m.innen?.let { put("innen", it) }
                    m.aussen?.let { put("aussen", it) }
                    m.grenzwert?.let { put("grenzwert", it) }
                    m.alarm?.let { put("alarm", if (it) 1 else 0) }
                }
                db.insertWithOnConflict("samples", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun range(deviceKey: String, from: Long, to: Long = Long.MAX_VALUE): List<Measurement> {
        val out = ArrayList<Measurement>()
        readableDatabase.rawQuery(
            "SELECT ts, innen, aussen, grenzwert, alarm FROM samples WHERE device = ? AND ts >= ? AND ts <= ? ORDER BY ts",
            arrayOf(deviceKey, from.toString(), to.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += Measurement(
                    ts = c.getLong(0),
                    innen = if (c.isNull(1)) null else c.getDouble(1),
                    aussen = if (c.isNull(2)) null else c.getDouble(2),
                    grenzwert = if (c.isNull(3)) null else c.getDouble(3),
                    alarm = if (c.isNull(4)) null else c.getInt(4) != 0,
                )
            }
        }
        return out
    }

    fun deleteDevice(deviceKey: String) {
        writableDatabase.delete("samples", "device = ?", arrayOf(deviceKey))
    }

    fun prune(olderThan: Long) {
        writableDatabase.delete("samples", "ts < ?", arrayOf(olderThan.toString()))
    }
}
