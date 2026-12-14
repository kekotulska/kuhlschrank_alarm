<p align="center">
  <img src="docs/assets/kopf.svg" width="100%" alt="CoolGuard – Temperatur im Blick: auf dem Wio, im Browser und auf dem Handy.">
</p>

**Abstract.** CoolGuard überwacht die Temperatur in Kühlboxen und Kühlschränken. Ein Wio Terminal misst mit einem DS18B20, zeigt den Wert an und sendet ihn per WLAN und MQTT an die IoT-Plattform akenza. Eine eigene Android-App liest mit und weckt bei zu hoher Temperatur wie ein Wecker, auch auf dem Sperrbildschirm.

<table align="center">
  <tr>
    <td align="center" width="140"><a href="https://github.com/Jan-N-L"><img src="https://github.com/Jan-N-L.png?size=128" width="64" alt=""><br><b>Jan Landolt</b></a><br><sub>@Jan-N-L</sub></td>
    <td align="center" width="140"><a href="https://github.com/bobajele"><img src="https://github.com/bobajele.png?size=128" width="64" alt=""><br><b>Elena Bobaj</b></a><br><sub>@bobajele</sub></td>
    <td align="center" width="140"><a href="https://github.com/kekotulska"><img src="https://github.com/kekotulska.png?size=128" width="64" alt=""><br><b>Karolina Kotulska</b></a><br><sub>@kekotulska</sub></td>
  </tr>
</table>

<p align="center"><sub>PCLS-Projekt · Physical Computing · ZHAW · HS26</sub></p>

---

## 1 Idee und Motivation

Lieferdienste, Caterer, Hofläden und kleine Restaurants müssen die Kühlkette einhalten. Ob eine Kühlbox unterwegs oder ein Kühlschrank über Nacht die Temperatur hält, merkt man oft erst, wenn die Ware verdorben ist. Professionelle Überwachungssysteme sind für kleine Betriebe zu teuer.

**Ziel:** ein günstiger Sensor, der laufend misst, den Verlauf speichert und sofort alarmiert, wenn es zu lange zu warm ist. **Warum WLAN:** Kühlschränke stehen meist dort, wo es WLAN gibt, unterwegs reicht der Hotspot des Handys.

## 2 Komponenten

| Komponente | Funktion |
|:--|:--|
| **Seeed Wio Terminal** | Mikrocontroller mit Bildschirm, Joystick, Tasten, Buzzer und WLAN. Misst, zeigt an, piept, sendet. |
| **DS18B20** (wasserdicht) | Temperaturfühler in der Kühlbox, OneWire. |
| **DHT20 / I²C** | Temperaturfühler für Messung der Aussentemperatur. |
| **microSDHC** carte | SD Card für Speicherung der Temperaturmessung. |
| **MQTT** | Leichtes Publish/Subscribe-Protokoll. Der Wio publiziert, App und akenza abonnieren. |
| **akenza** | IoT-Plattform mit MQTT-Broker. Speichert den Verlauf, zeigt ihn im Browser, verschickt E-Mail und SMS. Ersetzt bei uns Node-RED. |
| **Android-App** | Eigene App (Kotlin). Live-Wert, Verlauf, Vollbild-Wecker, Grenzwert an den Wio senden. |
| **Handy-Hotspot** | WLAN für den Wio unterwegs. |

## 3 Funktionsschema

<p align="center">
  <img src="docs/assets/system.svg" width="100%" alt="Funktionsschema: DS18B20 → Wio Terminal → akenza → Browser und Android-App. Der Grenzwert fliesst von der App über akenza zurück an den Wio.">
</p>
<p align="center"><sub><b>Abb. 1</b> · Datenfluss. Blau: Messwerte. Gelb gestrichelt: Grenzwert zurück an den Wio.</sub></p>

1. Der Wio liest alle **2 s** zwei Sensoren: den **DS18B20** (innen, OneWire an Pin D0) und den **DHT20** (aussen, I²C an BCM2/BCM3). Fehlt ein Sensor, fällt sein Wert automatisch auf den Demo-Modus zurück – das Gerät läuft immer.
2. Alle **10 s** (bei Alarm sofort) publiziert er auf das Uplink-Topic von akenza:
   ```json
   { "temperatur": 4.2, "aussen": 21.5, "grenzwert": 8.0, "zuWarm": false, "alarm": false }
   ```
3. akenza speichert, zeigt und benachrichtigt. Die App abonniert dasselbe Topic.
4. Ändert man den Grenzwert in der App, geht `{"grenzwert": 7.5}` über das Downlink-Topic zurück an den Wio.
5. 6. Ist der Alarm in der App aufgelöst, kann mit einem Tap direkt aus der App eine vorbereitete WhatsApp-Nachricht an einen Kontakt geschickt werden.
6. Ist eine SD-Karte eingelegt, schreibt der Wio zusätzlich alle 30 s eine Zeile in coolguard_log.csv (millis;temperatur;aussen;grenzwert) – unabhängig von WLAN und akenza, als lokaler Datenexport.

<p align="center">
  <img src="docs/assets/zustaende.svg" width="100%" alt="Vier Zustände bei Grenzwert 8.0 °C: OK, zu warm, Alarm nach 60 Sekunden, offline.">
</p>
<p align="center"><sub><b>Abb. 2</b> · Zustände. Der Alarm kommt erst nach 60 s über dem Grenzwert.</sub></p>

## 4 Umsetzung

### 4.1 Wio Terminal · [`src/main.cpp`](src/main.cpp)

Arduino C++ mit PlatformIO. Vier Ansichten: Live, Verlauf, Grenzwert, Status.

**Werkzeugkette und Setup:**
- **Warum C++ statt MicroPython.** Das Wio Terminal unterstützt zwar MicroPython/CircuitPython, jedoch werden WLAN und Bluetooth (Realtek RTL8720DN) dort nicht unterstützt. Für WLAN + MQTT war Arduino C++ therefore die einzige Option.
- **Entwicklungsumgebung.** VS Code mit der PlatformIO-IDE-Erweiterung. Das Projekt wird durch [`platformio.ini`](platformio.ini) im Repo-Root definiert: Board `seeed_wio_terminal`, Framework Arduino. Die Bibliotheken (rpcWiFi, PubSubClient, OneWire, DallasTemperature, DFRobot_DHT20, Seeed_FS, TFT_eSPI) stehen in `lib_deps` und werden beim ersten Build automatisch heruntergeladen – kein manuelles Installieren.
- **Workflow: bauen → flashen → beobachten.** `pio run --target upload` kompiliert `src/main.cpp` inkl. `include/secrets.h` zu einer Firmware und flasht sie per USB auf das Board. `pio device monitor` zeigt die seriellen Ausgaben (115200 Baud) live an.
- **Zugangsdaten getrennt.** WLAN und Akenza stehen in `include/secrets.h`, nicht im Code. Diese Datei ist bewusst **nicht im Repo** (.gitignore) und muss pro Person mit eigenen Werten angelegt werden. Da die Zugangsdaten beim Kompilieren in die Firmware eingebrannt werden, gilt: jede Änderung erfordert einen neuen Upload. Das Board liest keine Dateien – es führt nur die zuletzt geflashte Firmware aus.
- **Aufgaben im Team.** Elena: MQTT-Verbindung, Wio-Bildschirm. Jan: App, Dashboard. Karolina: Sensorablese (DHT20, DS18B20), SD-Speicherung, Grenzwert-Downlink, Status-Debug. Integrationstest und Präsentation: alle.

**Funktionen:**
- **Zwei Sensoren, automatisch erkannt.** `messen()` liest den DS18B20 (innen, OneWire an Pin D0) und den DHT20 (aussen, I²C an BCM2/BCM3 = linker Grove-Port). Beim Start prüft `setup()`, welche Sensoren angeschlossen sind; fehlende Sensoren fallen automatisch auf Demo-Werte zurück – das Gerät läuft nie wegen eines fehlenden Fühlers nicht.
- **Bekannte Einschränkung (DHT20 / I²C).** Steckt der DHT20 bereits beim Einschalten, kann er den I²C-Bus blockieren (SDA hängt fest). Abhilfe: Sensor nach dem Start kurz ab- und wieder anstecken; danach misst er stabil. Der Innensensor (OneWire) ist davon nicht betroffen.
- **Alarm mit Verzögerung.** `alarmLogik()` startet einen Zähler, sobald es zu warm ist, und löst erst nach `ALARM_NACH_MS` (30 s) aus. Kurzes Türöffnen gibt keinen Fehlalarm.
- **Sofort senden bei Zustandswechsel.** Alarm, Entwarnung und neuer Grenzwert setzen `letzteSendung = 0`, `senden()` schickt dann ohne Wartezeit.
- **Bidirektionales MQTT.** Uplink an `/up/...` (Messwerte alle 10 s als JSON), Downlink-Abo auf `/down/...`: ändert man den Grenzwert in der App, übernimmt der Wio ihn (Callback `mqttNachricht()`) und bestätigt mit einer sofortigen Nachricht zurück.
- **Logging auf SD-Karte.** Ist eine Karte eingelegt (FAT32, bis 16 GB), schreibt der Wio alle 30 s eine Zeile in `coolguard_log.csv` (`millis;temperatur;aussen;grenzwert`) – Erkennung und Start des Logs erfolgen automatisch, auch wenn die Karte erst später eingesteckt wird. Datei direkt in R/Excel auswertbar.
- **Verlauf im Ringpuffer.** `verlaufSpeichern()` hält 120 Punkte (60 Min.) ohne dynamischen Speicher. Der Puffer lebt im RAM und wird beim Neustart geleert; für dauerhafte Daten sorgt die SD-Karte.
- **Statusbericht für Fehlersuche.** Jede Minute meldet `statusMelden()` über die serielle Schnittstelle, ob die Sensoren echt messen (oder Demo-Werte aktiv) und ob die SD-Karte erkannt wurde.
- **Robuster Start ohne Endlos-Warten.** Kein blockierendes `while` beim Sensor-Init: fehlt ein Baustein, bootet das Gerät trotzdem durch und versucht die Erkennung später erneut (`sdProbieren()`, DHT20-Retry in `messen()`).
- **Design auf dem Display.** Farben aus dem Stil, mit `rgb()` auf das RGB565-Format des Bildschirms umgerechnet. Neu gezeichnet wird nur, was sich ändert (`signatur()`).
- **Simulationsmodus.** Mit `SIMULATION = true` ändern Taste A/B die Temperatur. So liess sich alles ohne Fühler und ohne Kühlbox testen.

### 4.2 Android-App · [`Alarm_App_Android/`](Alarm_App_Android/)

Kotlin, Jetpack Compose, Eclipse Paho MQTT. Details im [README der App](Alarm_App_Android/README.md).

- **Direkt am Broker.** [`Mqtt.kt`](Alarm_App_Android/app/src/main/java/ch/zhaw/coolguard/net/Mqtt.kt) verbindet sich mit den Zugangsdaten des Wio zu `mqtt.akenza.io`, ohne Umweg über eine API.
- **Bidirektional.** Die App abonniert den Uplink des Wio und kann den Grenzwert per Downlink an das Gerät senden.
- **Wecker statt Benachrichtigung.** [`AlarmEngine.kt`](Alarm_App_Android/app/src/main/java/ch/zhaw/coolguard/alarm/AlarmEngine.kt) entscheidet, [`AlarmPlayer.kt`](Alarm_App_Android/app/src/main/java/ch/zhaw/coolguard/alarm/AlarmPlayer.kt) klingelt mit Wecker-Lautstärke, auch bei Lautlos. Entwarnung erst 0.5 °C unter dem Grenzwert (Hysterese).
- **Läuft im Hintergrund.** [`MonitorService.kt`](Alarm_App_Android/app/src/main/java/ch/zhaw/coolguard/service/MonitorService.kt) als Foreground Service, startet nach Neustart wieder.
- **Alarm weiterleiten.** Aus dem Wecker direkt WhatsApp-Nachricht oder Anruf an eine Vertretung.
- **Getestet.** Unit-Tests für Alarmlogik und Parser ([`app/src/test`](Alarm_App_Android/app/src/test/java/ch/zhaw/coolguard/)).

### 4.3 Gestaltung

<p align="center">
  <img src="docs/assets/stil.svg" width="100%" alt="Farben: Grund #0E1116, Fläche #161B22, OK #38BDF8, Warnung #F2B33D, Alarm #FF6B5B, Offline #5B6875. Schriften: Space Grotesk und Inter.">
</p>
<p align="center"><sub><b>Abb. 3</b> · Ein Stil für Wio, Browser und App. Farbe zeigt nur den Zustand, die Zahl steht immer zuerst.</sub></p>

## 5 Dokumentation

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/assets/entwurf/wio_live.png" alt="Wio Terminal, Ansicht Live: 4.2 °C, OK."></td>
    <td align="center" width="50%"><img src="docs/assets/entwurf/wio_alarm.png" alt="Wio Terminal, Ansicht Live im Alarm: 9.3 °C, rot."></td>
  </tr>
  <tr><td colspan="2" align="center"><sub><b>Abb. 4</b> · Bildschirm des Wio, normal und im Alarm (Entwurf)</sub></td></tr>
</table>

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/assets/entwurf/app_live.png" alt="App, Live-Ansicht mit 4.2 °C."></td>
    <td align="center" width="33%"><img src="docs/assets/entwurf/app_wecker.png" alt="App, Vollbild-Wecker bei 9.3 °C."></td>
    <td align="center" width="33%"><img src="docs/assets/entwurf/app_benachrichtigungen.png" alt="App, Benachrichtigungen: Alarm, Entwarnung, Dauermeldung."></td>
  </tr>
  <tr><td colspan="3" align="center"><sub><b>Abb. 5</b> · App: Live, Vollbild-Wecker, Benachrichtigungen (Entwurf)</sub></td></tr>
</table>

> **Fotos folgen:** Aufbau mit Kühlbox (`docs/assets/foto_aufbau.jpg`), akenza-Dashboard (`docs/assets/akenza_dashboard.png`), Wecker auf dem Handy (`docs/assets/handy_alarm.jpg`).

## 6 Reflexion

**Funktioniert hat**
- Messen, Anzeigen und Senden auf dem Wio allein. Der Pico W aus der ersten Skizze fiel weg, ein Gerät weniger.
- akenza statt Node-RED: Broker, Verlauf und E-Mail/SMS ohne eigenen Server.
- Die App liest am Broker mit und sendet den Grenzwert zurück (getestet 03.12.2026 mit MQTT Studio).
- Der Simulationsmodus: Wir konnten Logik und Bildschirm testen, bevor der Fühler da war.

**Nicht oder nur teilweise**
- WLAN auf dem Wio in Python (CircuitPython) hätte eine neue Funk-Firmware gebraucht. Wir blieben bei Arduino C++.
- Dass ein zweiter Client bei akenza mitlesen darf, ist nicht offiziell dokumentiert.
- Android schränkt Hintergrund-Apps stark ein (Doze, «Bitte nicht stören» ab Android 15). Die App muss Ausnahmen anfragen.
- Grenzwert per Downlink und SD-Backup liegen erst im Branch [`test/wio-downlink-sd`](https://github.com/kekotulska/kuhlschrank_alarm/tree/test/wio-downlink-sd).

**Gelernt**
- Ein Alarm braucht Zeit und Hysterese, sonst nervt er und wird ignoriert.
- Erst simulieren, dann aufbauen.
- KI ist extrem gut im Android-Apps bauen. Mit der nötigen Software, Android Studio (die Leider extrem viel Speicherplatz benötigt) ist es sehr einfach ein App zu Programmieren und zu Installieren. 
- Ein gemeinsamer Stil für alle Geräte macht den Zustand überall gleich lesbar. Es ist sinvoll zuerst das Desing zu machen, denn so kann man auch gleich die Funktionen definieren und einpflegen.

---

<details>
<summary><b>Anhang</b> · Loslegen, Bedienung, Repo</summary>

**Wio:** PlatformIO-Projekt, `code/platform.io code` → `platformio.ini`, `code/main code` → `src/main.cpp`, Zugangsdaten in `include/secrets.h`. Hochladen, Monitor 115200 Baud.
**App:** Ordner `Alarm_App_Android` in Android Studio öffnen, Run.

| Eingabe am Wio | Wirkung |
|:--|:--|
| Joystick ◀ ▶ | Ansicht wechseln |
| Joystick ▲ ▼ | Grenzwert ± 0.5 °C |
| Joystick drücken / Taste C | Grenzwert speichern / Alarm bestätigen |
| Taste A / B | Temperatur ± 1 °C (nur Simulation) |

```
code/                Wio-Firmware, WLAN- und Fühlertests
Alarm_App_Android/   Android-App
docs/                Grafiken und Skript dazu
ABGABE/              Projektdokumentation
Hilfsmittel/         Datenblätter
```
</details>

<p align="center">
  <img src="docs/assets/symbol.svg" width="48" alt="CoolGuard-Symbol"><br>
  <sub><a href="LICENSE">MIT-Lizenz</a></sub>
</p>
