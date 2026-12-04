package ch.zhaw.coolguard

import ch.zhaw.coolguard.alarm.AlarmEngine
import ch.zhaw.coolguard.alarm.AlarmEngine.Event
import ch.zhaw.coolguard.alarm.AlarmEngine.Status
import ch.zhaw.coolguard.data.Measurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmEngineTest {

    private fun m(innen: Double, grenzwert: Double? = 8.0, alarm: Boolean? = false) =
        Measurement(ts = 0, innen = innen, aussen = 21.5, grenzwert = grenzwert, alarm = alarm)

    @Test
    fun okUndWarnung() {
        val e = AlarmEngine()
        e.update("a", m(4.2), 8.0, 0)
        assertEquals(Status.OK, e.snapshot()["a"]!!.status)
        e.update("a", m(6.5), 8.0, 1000)
        assertEquals(Status.WARN, e.snapshot()["a"]!!.status)
    }

    @Test
    fun alarmErstNachVerzoegerung() {
        val e = AlarmEngine()
        assertTrue(e.update("a", m(9.0), 8.0, 0).isEmpty())
        assertEquals(Status.TOO_WARM, e.snapshot()["a"]!!.status)
        assertTrue(e.update("a", m(9.1), 8.0, 50_000).isEmpty())
        val ev = e.update("a", m(9.2), 8.0, 60_000)
        assertEquals(listOf<Event>(Event.AlarmStarted("a")), ev)
        assertTrue(e.ringingKeys().contains("a"))
    }

    @Test
    fun ausreisserLoestKeinenAlarmAus() {
        val e = AlarmEngine()
        e.update("a", m(9.0), 8.0, 0)
        e.update("a", m(7.0), 8.0, 10_000)     // wieder unter dem Grenzwert
        assertTrue(e.update("a", m(9.0), 8.0, 65_000).isEmpty())   // Zähler beginnt neu
        assertFalse(e.snapshot()["a"]!!.active)
    }

    @Test
    fun verzoegerungLaeuftAuchOhneNeueWerte() {
        val e = AlarmEngine()
        e.update("a", m(9.0), 8.0, 0)
        assertEquals(listOf<Event>(Event.AlarmStarted("a")), e.tick(61_000))
    }

    @Test
    fun wioAlarmSofort() {
        val e = AlarmEngine()
        val ev = e.update("a", m(8.5, alarm = true), 8.0, 0)
        assertEquals(listOf<Event>(Event.AlarmStarted("a")), ev)
        assertTrue(e.snapshot()["a"]!!.byWio)
    }

    @Test
    fun hystereseBeimEnde() {
        val e = AlarmEngine()
        e.update("a", m(9.0), 8.0, 0)
        e.update("a", m(9.0), 8.0, 60_000)
        assertTrue(e.update("a", m(7.8), 8.0, 70_000).isEmpty())          // unter 8.0, aber nicht 0.5 darunter
        assertTrue(e.snapshot()["a"]!!.active)
        assertEquals(listOf<Event>(Event.AlarmEnded("a")), e.update("a", m(7.5), 8.0, 80_000))
    }

    @Test
    fun alarmEndetNichtSolangeWioAlarmMeldet() {
        val e = AlarmEngine()
        e.update("a", m(9.0, alarm = true), 8.0, 0)
        assertTrue(e.update("a", m(7.0, alarm = true), 8.0, 10_000).isEmpty())
        assertEquals(listOf<Event>(Event.AlarmEnded("a")), e.update("a", m(7.0, alarm = false), 8.0, 20_000))
    }

    @Test
    fun bestaetigenStopptTon() {
        val e = AlarmEngine()
        e.update("a", m(9.0, alarm = true), 8.0, 0)
        e.acknowledge("a")
        assertFalse(e.snapshot()["a"]!!.ringing)
        assertTrue(e.snapshot()["a"]!!.active)
    }

    @Test
    fun neuerAlarmKlingeltWiederNachBestaetigung() {
        val e = AlarmEngine()
        e.update("a", m(9.0, alarm = true), 8.0, 0)
        e.acknowledge("a")
        e.update("a", m(7.0, alarm = false), 8.0, 10_000)                   // Ende
        e.update("a", m(9.0, alarm = true), 8.0, 20_000)                    // neuer Alarm
        assertTrue(e.snapshot()["a"]!!.ringing)
    }

    @Test
    fun keinAlarmBeiZuKalt() {
        val e = AlarmEngine()
        e.update("a", m(-8.0), 8.0, 0)
        e.update("a", m(-8.0), 8.0, 120_000)
        assertFalse(e.snapshot()["a"]!!.active)
        assertEquals(Status.OK, e.snapshot()["a"]!!.status)
    }

    @Test
    fun grenzwertVomWioGilt() {
        val e = AlarmEngine()
        e.update("a", m(9.0, grenzwert = 10.0), 8.0, 0)       // App kennt 8.0, Wio meldet 10.0
        assertEquals(10.0, e.snapshot()["a"]!!.soll, 0.001)
        assertEquals(Status.WARN, e.snapshot()["a"]!!.status)
    }

    @Test
    fun offlineUndZurueck() {
        val e = AlarmEngine()
        e.update("a", m(4.0), 8.0, 0)
        assertEquals(listOf<Event>(Event.WentOffline("a")), e.tick(5 * 60_000L))
        assertEquals(Status.OFFLINE, e.snapshot()["a"]!!.status)
        assertTrue(e.tick(6 * 60_000L).isEmpty())                     // nur einmal melden
        assertEquals(listOf<Event>(Event.BackOnline("a")), e.update("a", m(4.0), 8.0, 7 * 60_000L))
    }

    @Test
    fun alterWertLoestKeinenAlarmAus() {
        val e = AlarmEngine()
        // Beim Start: letzter Wert 10 Min. alt und zu warm
        e.seed("a", m(12.0), 8.0, seenAt = 0, now = 10 * 60_000L)
        assertEquals(Status.OFFLINE, e.snapshot()["a"]!!.status)
        assertTrue(e.tick(12 * 60_000L).isEmpty())
        assertFalse(e.snapshot()["a"]!!.active)
        // Frischer Wert: wieder online, Alarm erst nach der Verzögerung
        assertEquals(listOf<Event>(Event.BackOnline("a")), e.update("a", m(12.0), 8.0, 13 * 60_000L))
        assertEquals(listOf<Event>(Event.AlarmStarted("a")), e.update("a", m(12.0), 8.0, 14 * 60_000L))
    }
}
