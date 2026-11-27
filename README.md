# ColdGuard – kuhlschrank_alarm

PCLS-Projekt (Physical Computing, ZHAW HS26): günstiger Temperatursensor für Kühlboxen und Kühlschränke, der kleinen Unternehmen zeigt, ob ihre Lebensmittel immer genügend gekühlt sind.

## Problem

Lieferdienste, Caterer, Hofläden und kleine Restaurants müssen die Kühlkette einhalten. Ob eine Kühlbox unterwegs oder ein Kühlschrank über Nacht die Temperatur hält, merkt man oft erst, wenn es zu spät ist. Professionelle Überwachungssysteme sind für kleine Betriebe meist zu teuer.

## Lösung

Ein Raspberry Pi Pico W mit Temperatursensor (DS18B20) misst laufend die Temperatur und sendet die Werte per WLAN/MQTT. Auf dem Terminal sieht man den aktuellen Wert und den Verlauf. Bleibt die Temperatur zu lange über dem Grenzwert, wird ein Alarm ausgelöst (z.B. via Telegram).

**Warum WLAN?** Kühlschränke stehen meist dort, wo bereits WLAN vorhanden ist. Der Pico W hat WLAN eingebaut – kein zusätzliches Funkmodul, keine Zusatzkosten, Alarm ohne Verzögerung.

**Startup-Potenzial:** Sensor günstig verkaufen, Dashboard mit Alarm und Temperaturprotokoll als kleines Abo.

## Projektziele

- **Minimalziel:** Pico W misst die Temperatur in einer Kühlbox und sendet sie per MQTT an den Server. Terminal zeigt Live-Wert und Verlauf (gespeichert als Protokoll) und löst Alarm aus, wenn die Temperatur zu lange über dem Grenzwert liegt.
- **Festes Ziel:** Alarm per Push-Nachricht (z.B. Telegram) aufs Handy und Anzeige am Terminal.
- **Ausbauziele:** Deckel-offen-Erkennung, mehrere Kühlboxen im Dashboard, Batteriebetrieb, Funk für Kühlboxen unterwegs ohne WLAN.

## Systemaufbau

```
DS18B20 ──► Pico W ──WLAN/MQTT──► MQTT-Broker ──► Server/Terminal ──► Alarm (Telegram)
                                                      │
                                                      └─► Verlauf/Protokoll (CSV)
```

Der Pico W liest regelmässig die Temperatur aus (z.B. alle 5 Minuten) und publiziert sie an den MQTT-Broker. Der Server abonniert die Nachrichten, speichert den Verlauf, zeigt ihn im Terminal an und prüft, ob die Temperatur zu lange über dem Grenzwert liegt.

## Komponenten

| Komponente | Zweck | Anzahl |
|---|---|---|
| Raspberry Pi Pico W | Sensor auslesen, per WLAN senden | 1 |
| Temperatursensor DS18B20 (wasserdicht, mit Kabel) | Temperatur in der Kühlbox messen | 1 |
| USB-Netzteil / Powerbank | Stromversorgung | 2 |
| Kleines Gehäuse | Schutz für den Pico | 1 |
| Kabel, Breadboard, Jumper | Aufbau Prototyp | – |
| MQTT-Broker | Dashboard, Verlauf, Alarm | – |
| Micro-SD-Karte | Daten am Terminal auslesen | 1 |

## Projektplan

| Woche | Meilenstein |
|---|---|
| KW 48 (23.–29.11.) | Idee festlegen, Dokumentation abgeben, Material bestellen ✅ |
| KW 49 (30.11.–6.12.) | Sensor am Pico W / Wio-Terminal auslesen, Pico mit WLAN verbinden, HTML-Seite mit Testdaten |
| KW 50 (7.–13.12.) | Temperatur per MQTT senden, Daten kommen im Server an, Alarm-Logik |
| KW 51 (14.–18.12.) | Push-Nachricht, Test mit der Kühlbox, Pitch vorbereiten, Demo-Day |

## Repo-Struktur

- [code/](code/) – MicroPython-Code (Temperatur, WLAN, Sensortests)
- [ABGABE/](ABGABE/) – Projektdokumentation (Abgabe)
- [Hilfsmittel/](Hilfsmittel/) – Datenblätter und Unterlagen
