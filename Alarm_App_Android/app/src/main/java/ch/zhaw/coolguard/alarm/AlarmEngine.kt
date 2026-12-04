package ch.zhaw.coolguard.alarm

import ch.zhaw.coolguard.data.Limits
import ch.zhaw.coolguard.data.Measurement

/**
 * Alarmlogik der App, ohne Android-Abhängigkeiten (darum mit Unit-Tests prüfbar).
 *
 * Regeln (abgesprochen mit Jan, 03.12.2026):
 * - Alarm, wenn die Innentemperatur länger als [Config.delayMs] über dem Sollwert liegt
 *   (wie auf dem Wio: 60 s) ODER wenn der Wio selbst "alarm": true meldet.
 * - Der Alarm endet erst, wenn innen <= Soll - [Config.hysteresis] ist und der Wio keinen Alarm mehr meldet.
 * - "Alarm bestätigen" (auch WhatsApp oder Anrufen im Wecker): Ton aus bis zum Ende dieses Alarms.
 * - Kommen während [Config.offlineMs] keine Daten, gilt das Gerät als offline (nur Benachrichtigung).
 * - Kein Alarm bei zu kalt.
 */
class AlarmEngine(var config: Config = Config()) {

    data class Config(
        val delayMs: Long = 60_000L,
        val hysteresis: Double = 0.5,
        val offlineMs: Long = 5 * 60_000L,
        val warnAbstand: Double = Limits.WARN_ABSTAND,
    )

    enum class Status { UNKNOWN, OK, WARN, TOO_WARM, ALARM, OFFLINE }

    /** Zustand eines Geräts für die Anzeige. */
    data class DeviceAlarm(
        val status: Status,
        val active: Boolean,
        val since: Long?,
        val tooWarmSince: Long?,
        val acknowledged: Boolean,
        val ringing: Boolean,
        val byApp: Boolean,
        val byWio: Boolean,
        val offline: Boolean,
        val lastSeen: Long?,
        val last: Measurement?,
        val soll: Double,
    )

    sealed interface Event {
        val key: String
        data class AlarmStarted(override val key: String) : Event
        data class AlarmEnded(override val key: String) : Event
        data class WentOffline(override val key: String) : Event
        data class BackOnline(override val key: String) : Event
    }

    private class State {
        var last: Measurement? = null
        var soll: Double = 8.0
        var lastSeen: Long? = null
        var tooWarmSince: Long? = null
        var byApp = false
        var byWio = false
        var active = false
        var since: Long? = null
        var acknowledged = false
        var offline = false
    }

    private val states = LinkedHashMap<String, State>()

    @Synchronized
    fun update(key: String, m: Measurement, soll: Double, now: Long): List<Event> {
        val s = states.getOrPut(key) { State() }
        val events = mutableListOf<Event>()
        s.lastSeen = now
        if (s.offline) {
            s.offline = false
            events += Event.BackOnline(key)
        }
        s.last = m
        s.soll = m.grenzwert ?: soll
        s.byWio = m.alarm == true
        evaluate(key, s, now, events)
        return events
    }

    /**
     * Alten Messwert übernehmen (z.B. beim Start der App), ohne die Alarmlogik auszuwerten.
     * Ist er älter als [Config.offlineMs], gilt das Gerät gleich als offline (ohne Meldung).
     */
    @Synchronized
    fun seed(key: String, m: Measurement, soll: Double, seenAt: Long, now: Long) {
        val s = states.getOrPut(key) { State() }
        if (s.lastSeen != null && s.lastSeen!! >= seenAt) return
        s.last = m
        s.soll = m.grenzwert ?: soll
        s.lastSeen = seenAt
        s.offline = now - seenAt >= config.offlineMs
    }

    /** Regelmässig aufrufen (z.B. alle 5 s): Verzögerung und Offline prüfen. */
    @Synchronized
    fun tick(now: Long): List<Event> {
        val events = mutableListOf<Event>()
        for ((key, s) in states) {
            val seen = s.lastSeen
            if (seen != null && !s.offline && now - seen >= config.offlineMs) {
                s.offline = true
                events += Event.WentOffline(key)
            }
            if (!s.offline) evaluate(key, s, now, events)   // keine Alarmlogik mit veralteten Werten
        }
        return events
    }

    private fun evaluate(key: String, s: State, now: Long, events: MutableList<Event>) {
        val innen = s.last?.innen ?: return
        if (innen > s.soll) {
            if (s.tooWarmSince == null) s.tooWarmSince = now
        } else {
            s.tooWarmSince = null
        }
        val since = s.tooWarmSince
        s.byApp = since != null && now - since >= config.delayMs

        if (!s.active && (s.byApp || s.byWio)) {
            s.active = true
            s.since = now
            s.acknowledged = false
            events += Event.AlarmStarted(key)
        } else if (s.active && !s.byWio && innen <= s.soll - config.hysteresis) {
            s.active = false
            s.since = null
            s.acknowledged = false
            events += Event.AlarmEnded(key)
        }
    }

    @Synchronized
    fun acknowledge(key: String) {
        states[key]?.let { if (it.active) it.acknowledged = true }
    }

    @Synchronized
    fun remove(key: String) {
        states.remove(key)
    }

    @Synchronized
    fun snapshot(): Map<String, DeviceAlarm> = states.mapValues { (_, s) -> toView(s) }

    @Synchronized
    fun ringingKeys(): List<String> =
        states.filter { (_, s) -> isRinging(s) }.keys.toList()

    private fun isRinging(s: State): Boolean = s.active && !s.acknowledged

    private fun toView(s: State): DeviceAlarm {
        val innen = s.last?.innen
        val status = when {
            s.offline -> Status.OFFLINE
            s.active -> Status.ALARM
            innen == null -> Status.UNKNOWN
            innen > s.soll -> Status.TOO_WARM
            innen > s.soll - config.warnAbstand -> Status.WARN
            else -> Status.OK
        }
        return DeviceAlarm(
            status = status,
            active = s.active,
            since = s.since,
            tooWarmSince = s.tooWarmSince,
            acknowledged = s.acknowledged,
            ringing = isRinging(s),
            byApp = s.byApp,
            byWio = s.byWio,
            offline = s.offline,
            lastSeen = s.lastSeen,
            last = s.last,
            soll = s.soll,
        )
    }
}
