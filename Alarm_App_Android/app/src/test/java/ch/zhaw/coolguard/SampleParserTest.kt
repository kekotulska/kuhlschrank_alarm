package ch.zhaw.coolguard

import ch.zhaw.coolguard.data.Limits
import ch.zhaw.coolguard.net.SampleParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleParserTest {

    @Test
    fun wioNachricht() {
        // genau so, wie der Wio-Code (senden()) die Nachricht baut
        val json = JSONObject("""{"temperatur": 9.3, "aussen": 24.8, "grenzwert": 8.0, "zuWarm": true, "alarm": true}""")
        val m = SampleParser.parse(json, 42)
        assertEquals(9.3, m.innen!!, 0.001)
        assertEquals(24.8, m.aussen!!, 0.001)
        assertEquals(8.0, m.grenzwert!!, 0.001)
        assertTrue(m.alarm!!)
        assertEquals(42, m.ts)
    }

    @Test
    fun ohneAussensensor() {
        val m = SampleParser.parse(JSONObject("""{"temperatur": 4.2, "grenzwert": 8.0, "zuWarm": false, "alarm": false}"""), 0)
        assertNull(m.aussen)
        assertFalse(m.alarm!!)
    }

    @Test
    fun andereSchreibweisen() {
        val m = SampleParser.parse(JSONObject("""{"innen": "4,5", "alarm": 1}"""), 0)
        assertEquals(4.5, m.innen!!, 0.001)
        assertTrue(m.alarm!!)
        assertFalse(SampleParser.hasTemperature(JSONObject("""{"batterie": 3.7}""")))
    }

    @Test
    fun sollwertRunden() {
        assertEquals(8.5, Limits.clampSoll(8.4), 0.001)
        assertEquals(30.0, Limits.clampSoll(35.0), 0.001)
        assertEquals(-10.0, Limits.clampSoll(-12.0), 0.001)
        assertEquals(-9.0, Limits.clampSoll(-9.0), 0.001)
    }
}
