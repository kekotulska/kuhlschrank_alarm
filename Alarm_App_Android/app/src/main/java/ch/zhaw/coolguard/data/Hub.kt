package ch.zhaw.coolguard.data

import android.content.Context
import androidx.annotation.StringRes
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.AlarmEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** Verbindungszustand zum MQTT-Broker (über alle Geräte zusammengefasst), für die Anzeige. */
sealed interface Connection {
    data object Off : Connection
    data object NoDevices : Connection
    data object Connecting : Connection
    data object Connected : Connection
    /** [textRes]: Text aus strings.xml, [detail]: Zusatz, z.B. Name des Geräts (oder null). */
    data class Error(@param:StringRes val textRes: Int, val detail: String? = null) : Connection
}

/** Fehlertext zum Anzeigen, ausserhalb von Compose (Dienst, Benachrichtigung). */
fun Connection.Error.text(ctx: Context): String =
    if (detail == null) ctx.getString(textRes) else ctx.getString(R.string.err_with_detail, ctx.getString(textRes), detail)

/**
 * Zentrale Stelle der App: Speicher, Alarmlogik und Live-Zustand.
 * Wird von Dienst, Oberfläche und Vollbild-Alarm gemeinsam benutzt.
 */
class Hub private constructor(context: Context) {
    private val app = context.applicationContext

    val secrets = SecretStore(app)
    val settings = SettingsStore(app)
    val devices = DeviceStore(app)
    val db = SampleDb(app)
    val engine = AlarmEngine()

    private val _alarms = MutableStateFlow<Map<String, AlarmEngine.DeviceAlarm>>(emptyMap())
    /** Alarm- und Live-Zustand pro Gerät (Schlüssel = Device.key). */
    val alarms: StateFlow<Map<String, AlarmEngine.DeviceAlarm>> = _alarms.asStateFlow()

    private val _connection = MutableStateFlow<Connection>(Connection.Off)
    val connection: StateFlow<Connection> = _connection.asStateFlow()

    private val _sampleVersion = MutableStateFlow(0L)
    /** Zählt hoch, sobald neue Messwerte gespeichert wurden (Verläufe neu laden). */
    val sampleVersion: StateFlow<Long> = _sampleVersion.asStateFlow()

    fun setConnection(c: Connection) {
        _connection.value = c
    }

    fun applySettings() {
        val s = settings.settings.value
        engine.config = engine.config.copy(
            delayMs = s.alarmDelaySec * 1000L,
            offlineMs = s.offlineMin * 60_000L,
            hysteresis = s.hysteresis,
        )
    }

    /**
     * Neuer Messwert eines Geräts. [live] = aus dem Live-Strom (zählt für Alarm und Offline),
     * sonst nur für den Verlauf.
     */
    fun ingest(device: Device, m: Measurement, now: Long, live: Boolean): List<AlarmEngine.Event> {
        db.insert(device.key, listOf(m))
        _sampleVersion.value = _sampleVersion.value + 1
        if (!live) return emptyList()

        // Sollwert vom Wio übernehmen; ein gesendeter Wert gilt als bestätigt, wenn der Wio ihn meldet
        m.grenzwert?.let { g ->
            devices.update(device.key) { d ->
                val pending = d.sollPending
                if (pending != null && abs(g - pending) < 0.01) d.copy(soll = g, sollPending = null, sollPendingSince = 0L)
                else d.copy(soll = g)
            }
        }
        val current = devices.get(device.key) ?: device
        val events = engine.update(device.key, m, current.soll, now)
        publish()
        return events
    }

    /** Letzten bekannten Wert anzeigen (beim Start), ohne Alarm auszulösen. */
    fun seed(device: Device, m: Measurement, now: Long) {
        db.insert(device.key, listOf(m))
        engine.seed(device.key, m, device.soll, m.ts, now)
        _sampleVersion.value = _sampleVersion.value + 1
        publish()
    }

    fun tick(now: Long): List<AlarmEngine.Event> {
        val events = engine.tick(now)
        publish()
        return events
    }

    fun acknowledge(key: String) {
        engine.acknowledge(key)
        publish()
    }

    fun removeDevice(key: String): Device? {
        val d = devices.remove(key)
        engine.remove(key)
        publish()
        return d
    }

    fun publish() {
        _alarms.value = engine.snapshot()
    }

    companion object {
        @Volatile
        private var instance: Hub? = null

        fun get(context: Context): Hub =
            instance ?: synchronized(this) {
                instance ?: Hub(context).also {
                    it.applySettings()
                    instance = it
                }
            }
    }
}
