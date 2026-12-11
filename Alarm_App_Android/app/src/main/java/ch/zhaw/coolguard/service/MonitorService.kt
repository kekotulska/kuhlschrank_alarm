package ch.zhaw.coolguard.service

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.AlarmEngine
import ch.zhaw.coolguard.alarm.AlarmPlayer
import ch.zhaw.coolguard.alarm.Notifications
import ch.zhaw.coolguard.alarm.ToneChoice
import ch.zhaw.coolguard.alarm.uri
import ch.zhaw.coolguard.data.Connection
import ch.zhaw.coolguard.data.Device
import ch.zhaw.coolguard.data.Hub
import ch.zhaw.coolguard.data.text
import ch.zhaw.coolguard.net.LinkError
import ch.zhaw.coolguard.net.MqttLink
import ch.zhaw.coolguard.net.SampleParser
import ch.zhaw.coolguard.net.Topics
import ch.zhaw.coolguard.net.mqttConfig
import ch.zhaw.coolguard.net.newClientId
import ch.zhaw.coolguard.net.toLinkError
import ch.zhaw.coolguard.ui.fmt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Hintergrunddienst (Foreground Service, Typ specialUse):
 * hält pro Gerät eine MQTT-Verbindung zum Broker, wertet die Alarmlogik aus und startet den Wecker.
 * Typ specialUse statt dataSync, weil dataSync ab Android 15 auf 6 h pro Tag begrenzt ist.
 */
class MonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var hub: Hub
    private lateinit var player: AlarmPlayer

    private var alarmShownFor: String? = null
    private var lastPrune = 0L
    // Daueranzeige: zuletzt gesendeter Text und Zeitpunkt
    private var lastOngoing: Pair<String, String>? = null
    private var lastOngoingAt = 0L

    // Pro Gerät (Schlüssel = Device.key). Zugriff nur in @Synchronized-Funktionen.
    private val links = HashMap<String, MqttLink>()
    private val linkStates = HashMap<String, Connection>()
    private val retryJobs = HashMap<String, Job>()
    private val retries = HashMap<String, Int>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        hub = Hub.get(this)
        player = AlarmPlayer(this)
        Notifications.ensureChannels(this)
        startInForeground()

        // Letzten gespeicherten Wert anzeigen, bis der erste Live-Wert kommt (löst keinen Alarm aus)
        scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            for (d in hub.devices.devices.value) {
                hub.db.range(d.key, now - SEED_MAX_AGE_MS).lastOrNull()?.let { hub.seed(d, it, now) }
            }
        }
        // Neu verbinden, wenn sich Geräte oder ihre Zugangsdaten ändern (nicht beim Grenzwert)
        scope.launch {
            hub.devices.devices
                .map { list -> list.map { listOf(it.key, it.host, it.port, it.tls, it.username, it.uplinkTopic) } }
                .distinctUntilChanged()
                .collect { connectAll() }
        }
        scope.launch {
            hub.settings.settings.collect { hub.applySettings(); evaluateRinging() }
        }
        // Takt: Verzögerung, Stummschaltung, Offline
        scope.launch {
            while (isActive) {
                delay(5_000)
                val now = System.currentTimeMillis()
                handle(hub.tick(now))
                evaluateRinging()
                updateOngoing()
                if (now - lastPrune > 6 * 3_600_000L) {
                    hub.db.prune(now - 8L * 24 * 3_600_000L)
                    lastPrune = now
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val key = intent?.getStringExtra(Notifications.EXTRA_DEVICE_KEY)
        when (intent?.action) {
            ACTION_STOP -> {
                hub.settings.update { it.copy(backgroundService = false) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ACK -> key?.let { hub.acknowledge(it) }
            ACTION_RECONNECT -> connectAll()
        }
        evaluateRinging()
        return START_STICKY
    }

    override fun onDestroy() {
        closeAll()
        player.stop()
        Notifications.cancel(this, Notifications.ID_ALARM)
        hub.setConnection(Connection.Off)
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground() {
        val n = Notifications.ongoing(this, getString(R.string.ongoing_start_title), getString(R.string.ongoing_start_text))
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifications.ID_ONGOING, n, type)
    }

    // --- Verbindung -----------------------------------------------------------

    /** Alle Verbindungen neu aufbauen (Geräte geändert, Passwort geändert oder Knopf «Neu verbinden»). */
    @Synchronized
    private fun connectAll() {
        closeAll()
        hub.devices.devices.value.forEach { connectDevice(it) }
        publishState()
    }

    @Synchronized
    private fun closeAll() {
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        retries.clear()
        val old = links.values.toList()
        links.clear()
        linkStates.clear()
        closeInBackground(old)
    }

    @Synchronized
    private fun connectDevice(d: Device) {
        retryJobs.remove(d.key)?.cancel()
        links.remove(d.key)?.let { closeInBackground(listOf(it)) }
        val password = hub.secrets.getPassword(d.key)
        if (d.username.isBlank() || password.isNullOrEmpty() || !Topics.isValidUplink(d.uplinkTopic)) {
            linkStates[d.key] = Connection.Error(R.string.err_mqtt_incomplete, nameIfSeveral(d))
            return
        }
        val config = d.mqttConfig(password)
        val link = try {
            MqttLink(config, newClientId())
        } catch (e: Exception) {
            Log.w(TAG, "Ungültige Adresse", e)
            linkStates[d.key] = Connection.Error(R.string.err_mqtt_host, nameIfSeveral(d))
            return
        }
        links[d.key] = link
        linkStates[d.key] = Connection.Connecting
        link.listen(
            onMessage = { topic, payload -> onMessage(d.key, topic, payload) },
            onLost = { cause -> onLinkFailed(d.key, link, cause) },
        )
        scope.launch(Dispatchers.IO) {
            try {
                link.connect()
                link.subscribe(config.uplinkTopic)
                onLinkConnected(d.key, link)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onLinkFailed(d.key, link, e)
            }
        }
    }

    @Synchronized
    private fun onLinkConnected(key: String, link: MqttLink) {
        if (links[key] !== link) {
            // Inzwischen ersetzt (z.B. Zugangsdaten geändert): diese Verbindung nicht offen lassen
            closeInBackground(listOf(link))
            return
        }
        retries[key] = 0
        linkStates[key] = Connection.Connected
        publishState()
        updateOngoing()
    }

    @Synchronized
    private fun onLinkFailed(key: String, link: MqttLink, cause: Throwable?) {
        if (links[key] !== link) return   // alte Verbindung, schon ersetzt
        links.remove(key)
        closeInBackground(listOf(link))
        val d = hub.devices.get(key) ?: return
        val err = cause?.toLinkError() ?: LinkError(R.string.err_connection_lost, fatal = false)
        Log.w(TAG, "Verbindung ${d.deviceId}: ${err.detail ?: getString(err.textRes)}", cause)
        val detail = listOfNotNull(nameIfSeveral(d), err.detail).joinToString(SEP).ifEmpty { null }
        linkStates[key] = Connection.Error(err.textRes, detail)
        // Bei falschen Zugangsdaten nicht endlos neu versuchen; nach einer Änderung wird neu verbunden
        if (!err.fatal) {
            val n = retries[key] ?: 0
            retries[key] = n + 1
            val wait = RETRY_SECONDS[n.coerceAtMost(RETRY_SECONDS.lastIndex)]
            retryJobs[key] = scope.launch {
                delay(wait * 1000L)
                hub.devices.get(key)?.let { connectDevice(it); publishState() }
            }
        }
        publishState()
        updateOngoing()
    }

    /** Wird auf einem Thread von Paho aufgerufen. */
    private fun onMessage(key: String, topic: String, payload: String) {
        val d = hub.devices.get(key) ?: return
        if (topic != d.uplinkTopic.trim()) return
        val data = try { JSONObject(payload) } catch (_: Exception) { return }
        if (!SampleParser.hasTemperature(data)) return
        val now = System.currentTimeMillis()
        handle(hub.ingest(d, SampleParser.parse(data, now), now, live = true))
        evaluateRinging()
        updateOngoing()
    }

    /** Zustand aller Geräte zu einem Zustand zusammenfassen. */
    @Synchronized
    private fun publishState() {
        val devices = hub.devices.devices.value
        val states = devices.mapNotNull { linkStates[it.key] }
        hub.setConnection(
            when {
                devices.isEmpty() -> Connection.NoDevices
                states.size == devices.size && states.all { it == Connection.Connected } -> Connection.Connected
                else -> states.firstOrNull { it is Connection.Error } ?: Connection.Connecting
            }
        )
    }

    /** Name des Geräts als Zusatz zur Fehlermeldung, aber nur, wenn es mehrere Geräte gibt. */
    private fun nameIfSeveral(d: Device): String? = if (hub.devices.devices.value.size > 1) d.name else null

    /** Trennen blockiert kurz und darf nicht im Rückruf von Paho passieren: darum auf eigenem Thread. */
    private fun closeInBackground(list: List<MqttLink>) {
        if (list.isEmpty()) return
        Thread { list.forEach { it.close() } }.start()
    }

    // --- Alarm ------------------------------------------------------------------

    private fun handle(events: List<AlarmEngine.Event>) {
        val s = hub.settings.settings.value
        for (e in events) {
            val d = hub.devices.get(e.key) ?: continue
            when (e) {
                is AlarmEngine.Event.AlarmStarted -> Unit   // Wecker startet in evaluateRinging()
                is AlarmEngine.Event.AlarmEnded ->
                    if (s.notifyClear) Notifications.showClear(this, d, hub.alarms.value[d.key]?.last?.innen)
                is AlarmEngine.Event.WentOffline -> Notifications.showOffline(this, d, s.offlineMin)
                is AlarmEngine.Event.BackOnline -> Notifications.cancelOffline(this, d)
            }
        }
    }

    @Synchronized
    private fun evaluateRinging() {
        val s = hub.settings.settings.value
        val ringing = if (s.alarmEnabled) hub.engine.ringingKeys() else emptyList()
        val key = ringing.firstOrNull { hub.devices.get(it) != null }
        if (key != null) {
            if (alarmShownFor != key) {
                val d = hub.devices.get(key)!!
                val a = hub.engine.snapshot()[key]
                val direct = canOpenDirectly()
                Notifications.notify(this, Notifications.ID_ALARM, Notifications.alarm(this, d, a?.last?.innen, a?.soll ?: d.soll, a?.since, popup = !direct))
                openAlarmScreen(key)
                alarmShownFor = key
            }
            if (s.soundAndVibration && !player.isActive) {
                player.start(sound = true, ignoreSilent = s.ringInSilent, maxVolume = s.maxVolume, tone = ToneChoice.decode(s.alarmTone).uri(this))
            }
            if (!s.soundAndVibration && player.isActive) player.stop()
        } else {
            if (alarmShownFor != null) {
                Notifications.cancel(this, Notifications.ID_ALARM)
                alarmShownFor = null
            }
            if (player.isActive) player.stop()
        }
    }

    /**
     * Wecker immer im Vollbild, nie als Banner:
     * - Handy gesperrt oder dunkel: Der Full-Screen-Intent der Meldung öffnet den Wecker.
     * - Handy wird benutzt: Android würde den Full-Screen-Intent nur als Banner zeigen. Darum den Wecker direkt
     *   öffnen und die Meldung still ablegen. Aus dem Hintergrund erlaubt Android das nur mit
     *   «Über anderen Apps anzeigen». Fehlt diese Erlaubnis, bleibt nur das Banner (sonst käme gar nichts).
     */
    private fun canOpenDirectly(): Boolean =
        Settings.canDrawOverlays(this) &&
            getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun openAlarmScreen(key: String) {
        try {
            startActivity(Notifications.alarmScreen(this, key))
        } catch (e: Exception) {
            Log.w(TAG, "Wecker nicht geöffnet", e)
        }
    }

    private fun updateOngoing() {
        val devices = hub.devices.devices.value
        val alarms = hub.alarms.value
        val conn = when (val c = hub.connection.value) {
            Connection.Connected -> getString(R.string.ongoing_connected)
            Connection.Connecting -> getString(R.string.ongoing_connecting)
            Connection.NoDevices -> getString(R.string.ongoing_no_devices)
            Connection.Off -> getString(R.string.ongoing_off)
            is Connection.Error -> c.text(this)
        }
        val title: String
        val text: String
        if (devices.size == 1) {
            val a = alarms[devices[0].key]
            val innen = a?.last?.innen
            title = if (innen != null) getString(R.string.ongoing_active_value, fmt(innen)) else getString(R.string.ongoing_active)
            val aussen = a?.last?.aussen?.let { getString(R.string.ongoing_outside, fmt(it)) }
            text = listOfNotNull(aussen, conn).joinToString(SEP)
        } else {
            val active = alarms.values.count { it.active }
            val max = alarms.values.mapNotNull { it.last?.innen }.maxOrNull()
            title = if (active > 0) getString(R.string.ongoing_alarm_count, active, devices.size)
            else getString(R.string.ongoing_active_count, devices.size)
            text = listOfNotNull(max?.let { getString(R.string.ongoing_max, fmt(it)) }, conn).joinToString(SEP)
        }
        // Nur bei geändertem Text sofort senden, sonst höchstens einmal pro Minute
        // (holt die Anzeige zurück, falls sie unter Android 14+ weggewischt wurde)
        val now = System.currentTimeMillis()
        if (lastOngoing == title to text && now - lastOngoingAt < ONGOING_REFRESH_MS) return
        lastOngoing = title to text
        lastOngoingAt = now
        Notifications.notify(this, Notifications.ID_ONGOING, Notifications.ongoing(this, title, text))
    }

    companion object {
        private const val TAG = "MonitorService"
        private const val SEP = " · "
        private val RETRY_SECONDS = listOf(5L, 10L, 30L, 60L)
        private const val SEED_MAX_AGE_MS = 30L * 60_000L
        private const val ONGOING_REFRESH_MS = 60_000L
        const val ACTION_ACK = "ch.zhaw.coolguard.ACK"
        const val ACTION_STOP = "ch.zhaw.coolguard.STOP"
        const val ACTION_RECONNECT = "ch.zhaw.coolguard.RECONNECT"

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, MonitorService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Dienst nicht startbar", e)
            }
        }

        fun send(ctx: Context, action: String, deviceKey: String? = null) {
            try {
                ctx.startService(
                    Intent(ctx, MonitorService::class.java).setAction(action)
                        .putExtra(Notifications.EXTRA_DEVICE_KEY, deviceKey)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Aktion nicht zustellbar", e)
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, MonitorService::class.java))
        }
    }
}

/** Startet die Überwachung nach einem Neustart des Handys (wenn im Hintergrund eingeschaltet). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val hub = Hub.get(context)
        if (hub.settings.settings.value.backgroundService && hub.devices.devices.value.isNotEmpty()) {
            MonitorService.start(context)
        }
    }
}
