package ch.zhaw.coolguard.net

import ch.zhaw.coolguard.data.Measurement
import org.json.JSONObject

/**
 * Liest die Messwerte aus einer MQTT-Nachricht des Wio.
 *
 * Der Wio sendet: {"temperatur": 4.2, "aussen": 21.5, "grenzwert": 8.0, "zuWarm": false, "alarm": false}
 * Ein paar andere Schreibweisen werden ebenfalls erkannt, falls das Team die Felder umbenennt.
 */
object SampleParser {

    private val INNEN = listOf("temperatur", "innen", "temperature", "temp")
    private val AUSSEN = listOf("aussen", "outside", "aussentemperatur")
    private val GRENZWERT = listOf("grenzwert", "soll", "limit", "setpoint")
    private val ALARM = listOf("alarm")

    fun parse(data: JSONObject, ts: Long): Measurement = Measurement(
        ts = ts,
        innen = number(data, INNEN),
        aussen = number(data, AUSSEN),
        grenzwert = number(data, GRENZWERT),
        alarm = bool(data, ALARM),
    )

    /** true, wenn die Nachricht eine Innentemperatur enthält (sonst ist es kein Messwert). */
    fun hasTemperature(data: JSONObject): Boolean = number(data, INNEN) != null

    private fun number(o: JSONObject, keys: List<String>): Double? {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.opt(k)
            val d = when (v) {
                is Number -> v.toDouble()
                is String -> v.trim().replace(',', '.').toDoubleOrNull()
                else -> null
            }
            if (d != null && !d.isNaN() && !d.isInfinite()) return d
        }
        return null
    }

    private fun bool(o: JSONObject, keys: List<String>): Boolean? {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            return when (val v = o.opt(k)) {
                is Boolean -> v
                is Number -> v.toInt() != 0
                is String -> v.trim().lowercase() in setOf("true", "1", "ja", "yes", "on")
                else -> null
            }
        }
        return null
    }
}
