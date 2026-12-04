package ch.zhaw.coolguard.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.ToneChoice
import ch.zhaw.coolguard.data.AppSettings
import ch.zhaw.coolguard.data.Device
import ch.zhaw.coolguard.data.Hub
import ch.zhaw.coolguard.data.Limits
import ch.zhaw.coolguard.data.Measurement
import ch.zhaw.coolguard.net.MqttConfig
import ch.zhaw.coolguard.net.MqttLink
import ch.zhaw.coolguard.net.SampleParser
import ch.zhaw.coolguard.net.Topics
import ch.zhaw.coolguard.net.mqttConfig
import ch.zhaw.coolguard.net.userText
import ch.zhaw.coolguard.service.MonitorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Bildschirme der App. */
sealed interface Screen {
    data object Home : Screen
    data object Add : Screen
    data class Edit(val key: String) : Screen
    data class Dev(val key: String, val tab: Tab = Tab.LIVE) : Screen
    data object Settings : Screen
}

/** Ergebnis von "Verbindung prüfen". */
sealed interface Lookup {
    data object Idle : Lookup
    data object Busy : Lookup
    /** Verbunden und ein Messwert ist angekommen. */
    data class Found(val config: MqttConfig, val last: Measurement) : Lookup
    /** Verbunden, aber in der Wartezeit kam kein Messwert (Wio aus oder falsches Topic). */
    data class NoData(val config: MqttConfig) : Lookup
    data class Failed(val message: String) : Lookup
}

/** Zustand beim Senden des Grenzwerts an den Wio. */
sealed interface SollSend {
    data object Sending : SollSend
    data class Failed(val message: String) : SollSend
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val hub = Hub.get(app)

    val devices = hub.devices.devices
    val alarms = hub.alarms
    val connection = hub.connection
    val settings = hub.settings.settings
    val sampleVersion = hub.sampleVersion

    /**
     * Uhr für "vor x s" und Wartezeiten, tickt jede Sekunde, aber nur solange die Oberfläche sie sichtbar
     * anzeigt (WhileSubscribed + collectAsStateWithLifecycle). Im Hintergrund weckt sie die CPU nicht.
     */
    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), System.currentTimeMillis())

    val stack = mutableStateListOf<Screen>(Screen.Home)

    private val _lookup = MutableStateFlow<Lookup>(Lookup.Idle)
    val lookup: StateFlow<Lookup> = _lookup.asStateFlow()

    private val _sollSend = MutableStateFlow<Map<String, SollSend>>(emptyMap())
    val sollSend: StateFlow<Map<String, SollSend>> = _sollSend.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var removed: Pair<Int, Device>? = null

    // --- Navigation -------------------------------------------------------------

    fun go(s: Screen) { stack.add(s) }
    fun replace(s: Screen) { if (stack.isNotEmpty()) stack[stack.lastIndex] = s else stack.add(s) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun home() { stack.clear(); stack.add(Screen.Home) }

    fun openDevice(key: String) {
        home()
        if (hub.devices.get(key) != null) go(Screen.Dev(key, Tab.LIVE))
    }

    fun showMessage(text: String?) { _message.value = text }

    // --- Geräte -----------------------------------------------------------------

    fun resetLookup() { _lookup.value = Lookup.Idle }

    /**
     * Verbindet mit den Zugangsdaten, abonniert das Uplink-Topic und wartet auf einen Messwert.
     * Der Wio sendet alle 10 s, darum wird bis zu [LOOKUP_WAIT_MS] gewartet.
     */
    fun lookup(config: MqttConfig) {
        _lookup.value = Lookup.Busy
        viewModelScope.launch {
            _lookup.value = try {
                val payload = withContext(Dispatchers.IO) {
                    MqttLink.probe(config, LOOKUP_WAIT_MS) { text -> parseOrNull(text) != null }
                }
                val m = payload?.let { parseOrNull(it) }
                if (m != null) Lookup.Found(config, m) else Lookup.NoData(config)
            } catch (e: Exception) {
                Lookup.Failed(e.userText(getApplication()))
            }
        }
    }

    private fun parseOrNull(text: String): Measurement? = try {
        val o = JSONObject(text)
        if (SampleParser.hasTemperature(o)) SampleParser.parse(o, System.currentTimeMillis()) else null
    } catch (_: Exception) {
        null
    }

    /** Gerät speichern. Der Grenzwert kommt vom Wio (er ist massgebend), sonst 8.0 °C. */
    fun addDevice(name: String, config: MqttConfig, last: Measurement?) {
        val deviceId = Topics.deviceId(config.uplinkTopic)
        val d = Device(
            key = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { deviceId },
            deviceId = deviceId,
            host = config.host.trim(),
            port = config.port,
            tls = config.tls,
            username = config.username.trim(),
            uplinkTopic = config.uplinkTopic.trim(),
            soll = last?.grenzwert ?: 8.0,
        )
        hub.secrets.setPassword(d.key, config.password)
        hub.devices.upsert(d)
        _lookup.value = Lookup.Idle
        MonitorService.start(getApplication())
    }

    /** Gerät ändern. [newPassword] leer = Passwort bleibt. */
    fun updateDevice(device: Device, newPassword: String) {
        if (newPassword.isNotEmpty()) hub.secrets.setPassword(device.key, newPassword)
        hub.devices.upsert(device.copy(deviceId = Topics.deviceId(device.uplinkTopic)))
        // Neu verbinden, auch wenn sich nur das Passwort geändert hat
        MonitorService.send(getApplication(), MonitorService.ACTION_RECONNECT)
    }

    fun hasPassword(key: String): Boolean = hub.secrets.getPassword(key) != null

    fun removeDevice(key: String) {
        val index = devices.value.indexOfFirst { it.key == key }
        val d = hub.removeDevice(key) ?: return
        removed = index to d
        _message.value = getApplication<Application>().getString(R.string.device_removed, d.name)
    }

    fun undoRemove() {
        val (i, d) = removed ?: return
        hub.devices.insertAt(i, d)
        removed = null
        _message.value = null
    }

    fun forgetRemoved() {
        removed?.second?.let {
            hub.db.deleteDevice(it.key)
            hub.secrets.removePassword(it.key)
        }
        removed = null
    }

    // --- Grenzwert ----------------------------------------------------------------

    /**
     * Grenzwert an den Wio senden: {"grenzwert": x} auf /down/<secret>/id/<geräte-id>/grenzwert.
     * Bestätigt ist er erst, wenn der Wio ihn im nächsten Uplink meldet.
     */
    fun sendSoll(key: String, value: Double) {
        val d = hub.devices.get(key) ?: return
        val app = getApplication<Application>()
        val password = hub.secrets.getPassword(key)
        if (password.isNullOrEmpty()) {
            _sollSend.value = _sollSend.value + (key to SollSend.Failed(app.getString(R.string.err_mqtt_incomplete)))
            return
        }
        val v = Limits.clampSoll(value)
        val config = d.mqttConfig(password)
        _sollSend.value = _sollSend.value + (key to SollSend.Sending)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { MqttLink.sendOnce(config, config.downlinkTopic, Topics.grenzwertPayload(v)) }
                hub.devices.update(key) { it.copy(sollPending = v, sollPendingSince = System.currentTimeMillis()) }
                _sollSend.value = _sollSend.value - key
            } catch (e: Exception) {
                _sollSend.value = _sollSend.value + (key to SollSend.Failed(e.userText(app)))
            }
        }
    }

    fun discardPending(key: String) {
        hub.devices.update(key) { it.copy(sollPending = null, sollPendingSince = 0L) }
        _sollSend.value = _sollSend.value - key
    }

    // --- Alarm --------------------------------------------------------------------

    fun acknowledge(key: String) {
        hub.acknowledge(key)
        MonitorService.send(getApplication(), MonitorService.ACTION_ACK, key)
    }

    // --- Verlauf ------------------------------------------------------------------

    /** Gespeicherte Werte seit [from]. Die App speichert jeden empfangenen Wert (höchstens 8 Tage). */
    suspend fun history(key: String, from: Long): List<Measurement> =
        withContext(Dispatchers.IO) { hub.db.range(key, from) }

    suspend fun exportCsv(uri: Uri, device: Device, data: List<Measurement>) = withContext(Dispatchers.IO) {
        val f = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
        getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
            w.write("zeit,innen_c,aussen_c,grenzwert_c,alarm\n")
            for (m in data) {
                w.write(
                    listOf(
                        f.format(Instant.ofEpochMilli(m.ts)),
                        m.innen?.let { "%.1f".format(Locale.ROOT, it) } ?: "",
                        m.aussen?.let { "%.1f".format(Locale.ROOT, it) } ?: "",
                        m.grenzwert?.let { "%.1f".format(Locale.ROOT, it) } ?: "",
                        when (m.alarm) { true -> "1"; false -> "0"; null -> "" },
                    ).joinToString(",") + "\n"
                )
            }
        }
        Unit
    }

    // --- Einstellungen ----------------------------------------------------------

    fun updateSettings(change: (AppSettings) -> AppSettings) = hub.settings.update(change)

    /** Weckton wählen. [title] nur für Töne des Handys (Anzeigename). */
    fun setTone(choice: ToneChoice, title: String) =
        hub.settings.update { it.copy(alarmTone = choice.encode(), alarmToneTitle = title) }

    fun reconnect() = MonitorService.send(getApplication(), MonitorService.ACTION_RECONNECT)

    private companion object {
        const val LOOKUP_WAIT_MS = 25_000L
    }
}
