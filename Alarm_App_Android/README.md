# CoolGuard Android-App

Android-App zur Kühlbox-Überwachung mit dem Wio Terminal. Die App verbindet sich per MQTT direkt mit dem Broker von akenza (mit den Zugangsdaten des Wio, ohne akenza-API), startet bei zu hoher Temperatur einen Vollbild-Wecker und kann den Grenzwert an den Wio senden.
Design: Claude-Design-Canvas «CoolGuard Design» (inkl. Artboard «Vollbild-Alarm (Wecker)»).

## Öffnen und auf das Handy laden
1. Android Studio › **File › Open** › diesen Ordner (`Alarm_App_Android`) wählen.
2. Fragt Android Studio nach fehlenden Teilen (Gradle 9.9.3, Android SDK Platform 37.2), mit **Install** bestätigen.
3. Fairphone per USB verbinden (Entwickleroptionen › USB-Debugging an), oben das Handy wählen und **Run ▶** drücken.

Der Build-Ordner liegt ausserhalb von OneDrive: `<Benutzerordner>/.build/CoolGuard/`.

## Erster Start
1. **Benachrichtigungen erlauben** (Abfrage auf Home).
2. **Vollbild-Alarm erlauben** und **Akku: nicht einschränken** (Knöpfe auf Home).
3. **Gerät hinzufügen**: Die Angaben stehen in akenza beim Gerät unter «Send Data to this Device».
   - Uplink-Topic (`/up/<secret>/id/coldguard-wio-01`), Username, Passwort
   - Broker `mqtt.akenza.io`, Port 8883 mit TLS (ohne TLS: 1883)
   - **Verbindung prüfen** (wartet bis 25 s auf einen Messwert) › **Hinzufügen**
4. Optional: Einstellungen › «Bitte nicht stören» › Zugriff erlauben und CoolGuard als Ausnahme zulassen.

## Was die App macht
| Funktion | Umsetzung |
|---|---|
| Live-Werte | MQTT (Eclipse Paho 1.2.5), Abo auf das Uplink-Topic des Wio, im Hintergrunddienst |
| Verlauf 1 h / 24 h / 7 Tage, CSV | Werte, die die App empfangen hat (auf dem Handy, 8 Tage). Werte aus der Zeit ohne App liegen nur auf der SD-Karte im Wio |
| Diagramm | Zeitachse mit Uhrzeiten und Tagen. Maximieren (Symbol oder Antippen), dann zwei Finger zoomen, ein Finger verschieben, Doppeltippen zeigt alles. Hoch oder quer |
| Grenzwert an den Wio | `{"grenzwert": 7.5}` auf `/down/<secret>/id/<geräte-id>` (QoS 1, nicht retained). Der Wio abonniert dieses Topic (oder `…/#`) |
| Grenzwert vom Wio | Feld `grenzwert` im Uplink, gilt als massgebend |
| Alarm | innen > Grenzwert während 60 s (einstellbar) **oder** `alarm: true` vom Wio |
| Ende des Alarms | innen ≤ Grenzwert − 0.5 °C und Wio meldet keinen Alarm |
| Wecker | Vollbild über Sperrbildschirm, Weckton (Wecker-Lautstärke) und Vibration in Schleife, dezenter roter Schimmer von den Rändern. Auch bei benutztem Handy im Vollbild, dafür braucht es «Über anderen Apps anzeigen» |
| Weckton | Einstellungen › Weckton: 4 eigene Töne (deutlich: Sirene, Warnpiep; dezent: Glocke, Sanfte Melodie) oder jeder Weckton des Handys, mit Probehören |
| Knöpfe | «Alarm bestätigen» (Ton aus bis Alarmende), «WhatsApp» und «Anrufen» (bestätigen ebenfalls). Schliessen mit der Zurück-Geste |
| Weiterleiten | Einstellungen › Alarm weiterleiten: Nachricht (`{Name}` = Gerätename), fester WhatsApp-Kontakt (optional), Anruf-Kontakt. WhatsApp über den Link `wa.me`, Telefon über `ACTION_DIAL`. Keine Berechtigung nötig |
| Keine Daten | nach 5 Min. normale Benachrichtigung (kein Wecker) |
| Entwarnung | Benachrichtigung, schaltbar |

Erwartete Uplink-Nachricht des Wio (so sendet es `code/main code`):
`{"temperatur": 4.2, "aussen": 21.5, "grenzwert": 8.0, "zuWarm": false, "alarm": false}`

## Voraussetzungen
- Für den Grenzwert aus der App braucht der Wio den aktuellen Code aus `src/main.cpp` (main) mit `MQTT_TOPIC_DOWN` in `secrets.h`.
- Das Passwort wird verschlüsselt auf dem Handy gespeichert (Android Keystore) und nie gesichert oder auf ein neues Handy übertragen.

## Noch zu prüfen (nicht offiziell dokumentiert)
- Dass ein zweiter Client das Uplink-Topic mitlesen und auf das Downlink-Topic schreiben darf, ist in der akenza-Doku nicht beschrieben. Getestet am 03.12.2026 mit MQTT Studio: Mitlesen geht, Senden wird vom Broker angenommen.
- Ab Android 15 darf keine App «Bitte nicht stören» ausschalten. Die App nutzt darum Ausnahme-Erlaubnis und den Wecker-Ton.
- Im Tiefschlaf des Handys (Doze) kann die Verbindung abreissen. Die App verbindet danach selbst neu. «Akku: nicht einschränken» verringert das.

## Testliste
1. Gerät hinzufügen, **Verbindung prüfen**: Werte des Wio erscheinen. App zeigt Live-Wert und «Online».
2. Am Wio mit Taste A über den Grenzwert: nach 60 s Wecker im Vollbild, auch bei gesperrtem Bildschirm und auf Lautlos.
3. «Alarm bestätigen»: Ton aus. Temperatur senken: Entwarnung.
4. Im Wecker «WhatsApp»: Ton aus, WhatsApp öffnet mit der Nachricht (mit Kontakt direkt im Chat). «Anrufen»: Telefon-App mit der Nummer. Bei gesperrtem Handy zuerst entsperren.
5. Grenzwert in der App ändern › «An Wio senden»: Wio zeigt den neuen Wert, App meldet «bestätigt» (Wio mit `src/main.cpp` ab Commit `6f8f409`).
6. Grenzwert am Wio ändern: App übernimmt ihn.
7. Wio ausschalten: nach 5 Min. Meldung «Keine Daten».
8. Verlauf ansehen, Diagramm maximieren, zoomen und verschieben, quer drehen. CSV exportieren.
9. Handy neu starten: Überwachung läuft wieder.
10. Falsches Passwort eintragen: klare Meldung «Username oder Passwort falsch».

## Technik
Kotlin, Jetpack Compose, Material 3, Eclipse Paho MQTT 1.2.5. compileSdk 37.2, targetSdk 36 (Android 16), minSdk 29.
Hintergrunddienst als Foreground Service Typ `specialUse` (dataSync ist ab Android 15 auf 6 h pro Tag begrenzt).
Release-Build mit R8 (Code und Ressourcen verkleinert, Regeln für Paho in `proguard-rules.pro`). Schriften auf lateinische Zeichen gekürzt (gleiche Umrisse, ca. 640 KB kleiner).
Unit-Tests: `./gradlew testDebugUnitTest` (Alarmlogik, Parser).

| Ordner | Inhalt |
|---|---|
| `alarm/` | AlarmEngine (Logik), AlarmPlayer (Ton, Vibration), Notifications |
| `data/` | Modelle, Speicher (Geräte, Einstellungen, Passwörter verschlüsselt, Messwerte), Hub |
| `net/` | MQTT-Verbindung (Mqtt.kt), Parser |
| `service/` | MonitorService (Hintergrund), BootReceiver |
| `ui/` | Screens: Home, Gerät hinzufügen/bearbeiten, Live, Verlauf, Einstellungen, Vollbild-Alarm |

Schriften: Space Grotesk und Inter, SIL Open Font License (`licenses/`).
Wecktöne in `app/src/main/res/raw`: selbst erzeugt (synthetisch, keine fremden Aufnahmen) mit `tools/wecktoene_erzeugen.py`.
