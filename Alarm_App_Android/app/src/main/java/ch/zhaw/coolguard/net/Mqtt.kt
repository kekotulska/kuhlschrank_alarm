package ch.zhaw.coolguard.net

import android.content.Context
import androidx.annotation.StringRes
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.data.Device
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/*
 * Direkte MQTT-Verbindung zum Broker von akenza (mqtt.akenza.io), ohne akenza-API.
 *
 * Die App meldet sich mit denselben Zugangsdaten an wie der Wio (akenza: «Send Data to this Device»),
 * aber mit eigener Client-ID. Getestet am 03.12.2026 mit MQTT Studio:
 * - Das Uplink-Topic lässt sich abonnieren, die Werte des Wio kommen an.
 * - Eine Nachricht auf dem Downlink-Topic wird vom Broker angenommen und weitergeleitet.
 * Beides ist in der akenza-Doku nicht beschrieben und kann sich ändern.
 *
 * Bibliothek: Eclipse Paho MQTT 1.2.5 (MQTT 3.1.1), https://github.com/eclipse-paho/paho.mqtt.java
 */

/** Zugangsdaten eines Wio beim MQTT-Broker. */
data class MqttConfig(
    val host: String,
    val port: Int,
    val tls: Boolean,
    val username: String,
    val password: String,
    val uplinkTopic: String,
) {
    val serverUri: String get() = (if (tls) "ssl://" else "tcp://") + host.trim() + ":" + port
    val downlinkTopic: String get() = Topics.downlink(uplinkTopic)
}

fun Device.mqttConfig(password: String) = MqttConfig(host, port, tls, username, password, uplinkTopic.trim())

/** Topics nach dem Muster von akenza: /up/<secret>/id/<geräte-id> und /down/<secret>/id/<geräte-id>/... */
object Topics {
    /**
     * Downlink-Topic ohne Unter-Topic: /down/<secret>/id/<id>.
     * Passt zum Wio-Code auf main (abonniert genau dieses Topic) und zum Test-Branch (abonniert .../#,
     * das schliesst das Topic selbst ein).
     */
    fun downlink(uplink: String): String =
        uplink.trim().trimEnd('/').replaceFirst("/up/", "/down/")

    /** Geräte-ID: der Teil nach "/id/" (sonst der letzte Teil des Topics). */
    fun deviceId(uplink: String): String {
        val t = uplink.trim().trimEnd('/')
        val i = t.lastIndexOf("/id/")
        return if (i >= 0) t.substring(i + 4).substringBefore('/') else t.substringAfterLast('/')
    }

    /** Sieht aus wie ein Uplink-Topic von akenza und enthält keine Platzhalter. */
    fun isValidUplink(topic: String): Boolean {
        val t = topic.trim()
        return t.startsWith("/up/") && t.contains("/id/") && '#' !in t && '+' !in t && ' ' !in t && deviceId(t).isNotEmpty()
    }

    /** Nachricht für einen neuen Grenzwert, z.B. {"grenzwert": 7.5} (so erwartet sie der Wio). */
    fun grenzwertPayload(value: Double): String = "{\"grenzwert\": " + String.format(Locale.ROOT, "%.1f", value) + "}"
}

/** Der Broker hat das Abonnieren abgelehnt (z.B. kein Leserecht auf dem Topic). */
class SubscribeRefusedException : Exception("subscribe refused")

/**
 * Fehler mit Text für die Anzeige.
 * [fatal] = erneutes Verbinden hilft nicht, die Zugangsdaten müssen geändert werden.
 */
data class LinkError(@param:StringRes val textRes: Int, val fatal: Boolean, val detail: String? = null)

fun Throwable.toLinkError(): LinkError {
    val reason = (this as? MqttException)?.reasonCode
    val chain = generateSequence(this) { it.cause }.take(10).toList()
    return when {
        this is SubscribeRefusedException || reason == SUBACK_FAILURE -> LinkError(R.string.err_mqtt_topic, fatal = true)
        reason == MqttException.REASON_CODE_FAILED_AUTHENTICATION.toInt() ||
            reason == MqttException.REASON_CODE_NOT_AUTHORIZED.toInt() -> LinkError(R.string.err_mqtt_auth, fatal = true)
        reason == MqttException.REASON_CODE_INVALID_CLIENT_ID.toInt() -> LinkError(R.string.err_mqtt_client_id, fatal = false)
        reason == MqttException.REASON_CODE_BROKER_UNAVAILABLE.toInt() -> LinkError(R.string.err_mqtt_broker, fatal = false)
        chain.any { it is UnknownHostException || it is NoRouteToHostException } -> LinkError(R.string.err_mqtt_host, fatal = false)
        chain.any { it is SSLException } -> LinkError(R.string.err_mqtt_tls, fatal = false)
        chain.any { it is SocketTimeoutException } || reason == MqttException.REASON_CODE_CLIENT_TIMEOUT.toInt() ->
            LinkError(R.string.err_timeout, fatal = false)
        chain.any { it is ConnectException } || reason == MqttException.REASON_CODE_SERVER_CONNECT_ERROR.toInt() ->
            LinkError(R.string.err_mqtt_broker, fatal = false)
        reason == MqttException.REASON_CODE_CONNECTION_LOST.toInt() -> LinkError(R.string.err_connection_lost, fatal = false)
        else -> LinkError(R.string.err_unknown, fatal = false, detail = message ?: javaClass.simpleName)
    }
}

fun LinkError.text(ctx: Context): String =
    if (detail == null) ctx.getString(textRes) else ctx.getString(R.string.err_with_detail, ctx.getString(textRes), detail)

fun Throwable.userText(ctx: Context): String = toLinkError().text(ctx)

/** SUBACK-Code 0x80: Abo abgelehnt (MQTT 3.1.1). */
private const val SUBACK_FAILURE = 0x80

/** Kurze, eindeutige Client-ID (darf nie der Geräte-ID des Wio entsprechen, sonst wirft der Broker den Wio raus). */
fun newClientId(): String = "cg-" + UUID.randomUUID().toString().replace("-", "").take(12)

/**
 * Eine Verbindung zum Broker. Wird nicht wiederverwendet: nach einem Abbruch eine neue anlegen.
 * Wirft im Konstruktor eine MqttException, wenn Adresse oder Port ungültig sind.
 */
class MqttLink(private val config: MqttConfig, clientId: String) {
    private val client = MqttAsyncClient(config.serverUri, clientId, MemoryPersistence())

    /** Vor [connect] aufrufen. Die Rückrufe kommen auf einem Thread von Paho. */
    fun listen(onMessage: (topic: String, payload: String) -> Unit, onLost: (Throwable?) -> Unit) {
        client.setCallback(object : MqttCallback {
            override fun connectionLost(cause: Throwable?) = onLost(cause)

            override fun messageArrived(topic: String?, message: MqttMessage?) {
                if (topic == null || message == null) return
                // Eine Ausnahme hier würde Paho die Verbindung trennen lassen
                try {
                    onMessage(topic, String(message.payload, Charsets.UTF_8))
                } catch (_: Exception) {
                }
            }

            override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
        })
    }

    suspend fun connect(timeoutSec: Int = 20) {
        val options = MqttConnectOptions().apply {
            userName = config.username.trim()
            password = config.password.toCharArray()
            isCleanSession = true
            keepAliveInterval = 60
            connectionTimeout = timeoutSec
            mqttVersion = MqttConnectOptions.MQTT_VERSION_3_1_1
            isAutomaticReconnect = false
            if (config.tls) socketFactory = SSLSocketFactory.getDefault()
        }
        await { listener -> client.connect(options, null, listener) }
    }

    suspend fun subscribe(topic: String) {
        val token = await { listener -> client.subscribe(topic, 0, null, listener) }
        if (token.grantedQos?.any { it == SUBACK_FAILURE } == true) throw SubscribeRefusedException()
    }

    /** Senden mit QoS 1, nicht «retained» (sonst würde der Wert bei jedem Neustart des Wio erneut gesetzt). */
    suspend fun publish(topic: String, payload: String) {
        await { listener -> client.publish(topic, payload.toByteArray(Charsets.UTF_8), 1, false, null, listener) }
    }

    /** Trennt und gibt alles frei. Blockiert kurz: nicht auf dem Haupt-Thread aufrufen. */
    fun close() {
        try {
            if (client.isConnected) client.disconnectForcibly(0, 1000)
        } catch (_: Exception) {
        }
        try {
            client.close()
        } catch (_: Exception) {
        }
    }

    /** Startet eine Aktion von Paho und wartet, bis sie fertig ist. Gibt das Token der Aktion zurück. */
    private suspend fun await(start: (IMqttActionListener) -> IMqttToken): IMqttToken {
        var token: IMqttToken? = null
        suspendCancellableCoroutine<Unit> { cont ->
            val listener = object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {
                    if (cont.isActive) cont.resume(Unit)
                }

                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    if (cont.isActive) {
                        cont.resumeWithException(exception ?: MqttException(MqttException.REASON_CODE_UNEXPECTED_ERROR.toInt()))
                    }
                }
            }
            try {
                token = start(listener)
            } catch (e: Exception) {
                if (cont.isActive) cont.resumeWithException(e)
            }
        }
        return token ?: throw MqttException(MqttException.REASON_CODE_UNEXPECTED_ERROR.toInt())
    }

    companion object {
        /**
         * Verbindet kurz, wartet höchstens [waitMs] auf eine Nachricht im Uplink-Topic, die [accept] erfüllt,
         * und trennt wieder. Gibt den Text der Nachricht zurück oder null, wenn in der Zeit keine kam.
         */
        suspend fun probe(config: MqttConfig, waitMs: Long, accept: (String) -> Boolean): String? {
            val link = MqttLink(config, newClientId())
            val first = CompletableDeferred<String>()
            link.listen(
                onMessage = { topic, payload -> if (topic == config.uplinkTopic && accept(payload)) first.complete(payload) },
                onLost = { cause -> first.completeExceptionally(cause ?: MqttException(MqttException.REASON_CODE_CONNECTION_LOST.toInt())) },
            )
            try {
                link.connect()
                link.subscribe(config.uplinkTopic)
                return withTimeoutOrNull(waitMs) { first.await() }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { link.close() }
            }
        }

        /** Verbindet kurz, sendet eine Nachricht und trennt wieder. */
        suspend fun sendOnce(config: MqttConfig, topic: String, payload: String) {
            val link = MqttLink(config, newClientId())
            try {
                link.connect()
                link.publish(topic, payload)
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { link.close() }
            }
        }
    }
}
