package ch.zhaw.coolguard.data

/**
 * Ein überwachtes Gerät (ein Wio Terminal), wie es in der App gespeichert ist.
 * Die MQTT-Zugangsdaten stehen in akenza beim Gerät unter «Send Data to this Device».
 * Das Passwort liegt nicht hier, sondern verschlüsselt im SecretStore.
 *
 * @param key         interne ID in der App (bleibt gleich, auch wenn sich Name oder Topic ändern)
 * @param name        Anzeigename, z.B. "Kühlbox Küche"
 * @param deviceId    Geräte-ID, aus dem Uplink-Topic gelesen, z.B. "coldguard-wio-01"
 * @param host        MQTT-Broker
 * @param port        8883 mit TLS, 1883 ohne
 * @param tls         verschlüsselt verbinden
 * @param username    MQTT-Username
 * @param uplinkTopic Topic, auf dem der Wio sendet: /up/<secret>/id/<geräte-id>
 * @param soll        zuletzt bekannter Grenzwert (der Wio ist massgebend)
 * @param sollPending in der App eingestellt und gesendet, aber noch nicht vom Wio bestätigt
 */
data class Device(
    val key: String,
    val name: String,
    val deviceId: String,
    val host: String = DEFAULT_HOST,
    val port: Int = DEFAULT_PORT_TLS,
    val tls: Boolean = true,
    val username: String = "",
    val uplinkTopic: String = "",
    val soll: Double = 8.0,
    val sollPending: Double? = null,
    val sollPendingSince: Long = 0L,
) {
    companion object {
        const val DEFAULT_HOST = "mqtt.akenza.io"
        const val DEFAULT_PORT_TLS = 8883
        const val DEFAULT_PORT_PLAIN = 1883
    }
}

/** Ein Messwert, wie ihn der Wio sendet. Fehlende Felder sind null. */
data class Measurement(
    val ts: Long,
    val innen: Double?,
    val aussen: Double?,
    val grenzwert: Double?,
    val alarm: Boolean?,
)

/** Einstellungen der App (ohne Passwörter, die liegen verschlüsselt im SecretStore). */
data class AppSettings(
    val alarmEnabled: Boolean = true,
    val soundAndVibration: Boolean = true,
    val notifyClear: Boolean = true,
    val ringInSilent: Boolean = true,
    val maxVolume: Boolean = false,
    /** Weckton, siehe ToneChoice ("default", "app:SIRENE", "phone:<uri>"). */
    val alarmTone: String = "default",
    /** Anzeigename eines Tons des Handys (nur bei "phone:"). */
    val alarmToneTitle: String = "",
    /** Nachricht für WhatsApp, leer = Standardtext. «{Name}» wird durch den Gerätenamen ersetzt. */
    val forwardText: String = "",
    /** Fester WhatsApp-Kontakt (leer = WhatsApp fragt beim Senden). */
    val whatsappName: String = "",
    val whatsappNumber: String = "",
    /** Kontakt für «Anrufen» (leer = Telefon-App öffnet ohne Nummer). */
    val callName: String = "",
    val callNumber: String = "",
    val backgroundService: Boolean = true,
    val alarmDelaySec: Int = 60,
    val offlineMin: Int = 5,
    val hysteresis: Double = 0.5,
)

object Limits {
    // Gleicher Bereich wie auf dem Wio (Skala -10 bis 30 °C). Die Werte im Design sind nur Beispiele.
    const val SOLL_MIN = -10.0
    const val SOLL_MAX = 30.0
    const val SOLL_STEP = 0.5
    const val WARN_ABSTAND = 2.0
    const val SCALE_MIN = -10.0
    const val SCALE_MAX = 30.0
    const val SOLL_CONFIRM_TIMEOUT_MS = 90_000L

    /** Auf 0.5er-Schritte runden und auf den erlaubten Bereich begrenzen (wie auf dem Wio). */
    fun clampSoll(value: Double): Double {
        val r = Math.round(value / SOLL_STEP) * SOLL_STEP
        return r.coerceIn(SOLL_MIN, SOLL_MAX)
    }
}
