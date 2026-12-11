/*
 * CoolGuard – Temperaturüberwachung für Kühlboxen und Kühlschränke
 * PCLS-Projekt, Xmas-Demo-Day
 *
 * Hardware: Seeed Wio Terminal (+ Temperatursensor DS18B20, optional ein zweiter für aussen)
 * Ablauf:   Temperatur messen -> auf dem Bildschirm anzeigen
 *           -> per WLAN (Handy-Hotspot) und MQTT an Akenza senden
 *           -> Akenza zeigt den Verlauf und schickt bei Alarm E-Mail/SMS
 *
 * Bildschirm (wie im Design "CoolGuard Design", Abschnitt Wio Terminal):
 *   4 Ansichten: Live | Verlauf | Grenzwert | Status
 *
 * Bedienung:
 *   Joystick links/rechts : Ansicht wechseln
 *   Joystick hoch/runter  : Grenzwert ändern (in der Ansicht "Grenzwert")
 *   Joystick drücken      : Grenzwert speichern / Alarm bestätigen (Buzzer aus)
 *   Taste A / Taste B     : simulierte Temperatur +1 / -1 °C (nur im Simulationsmodus)
 *   Taste C               : Alarm bestätigen (Buzzer aus)
 *
 * Zugangsdaten stehen in include/secrets.h (siehe include/secrets.example.h).
 */

#include <Arduino.h>
#include <rpcWiFi.h>
#include <PubSubClient.h>
#include <TFT_eSPI.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <DFRobot_DHT20.h>

#include "secrets.h"

#include <Seeed_FS.h>
#include "SD/Seeed_SD.h"

// ===========================================================================
// Einstellungen
// ===========================================================================

// true  = Temperatur wird simuliert (Tasten A/B), solange kein Sensor da ist
// false = echte Messung mit dem DS18B20
const bool SIMULATION = true;

const char* GERAETENAME = "wio-01";              // wird oben rechts angezeigt

const int   SENSOR_PIN       = D0;               // DS18B20 am rechten Grove-Port
float       grenzwert        = 8.0;              // °C, ab hier ist es "zu warm"
const float WARN_ABSTAND     = 2.0;              // Warnzone: 2 °C unter dem Grenzwert
const float SKALA_MIN        = -10.0;            // Balken auf der Live-Ansicht
const float SKALA_MAX        = 30.0;

const unsigned long ALARM_NACH_MS     = 30UL * 1000;   // Zeit nach dem Alarm wird aufgelöst (Demo: 30 Sekunden) )
const unsigned long SENDE_INTERVALL   = 10UL * 1000;   // alle 10 Sekunden an Akenza
const unsigned long MESS_INTERVALL    = 2UL * 1000;    // alle 2 Sekunden messen
const unsigned long VERLAUF_INTERVALL = 30UL * 1000;   // alle 30 s ein Punkt -> 120 Punkte = 60 Min.

// ===========================================================================
// Farben (aus dem Design, umgerechnet auf das Format des Bildschirms)
// ===========================================================================

constexpr uint16_t rgb(uint8_t r, uint8_t g, uint8_t b) {
  return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3);
}

const uint16_t C_BG         = rgb(0x0E, 0x11, 0x16);   // Hintergrund
const uint16_t C_PANEL      = rgb(0x16, 0x1B, 0x22);   // Kopfzeile, Kästchen
const uint16_t C_LINE       = rgb(0x2A, 0x33, 0x40);   // Trennlinien
const uint16_t C_GRID       = rgb(0x23, 0x2B, 0x36);   // Raster, Balken-Hintergrund
const uint16_t C_TEXT       = rgb(0xE6, 0xED, 0xF3);   // Text
const uint16_t C_MUTED      = rgb(0x9A, 0xA7, 0xB4);   // leiser Text
const uint16_t C_ACCENT     = rgb(0x38, 0xBD, 0xF8);   // Hellblau
const uint16_t C_ACCENT_LT  = rgb(0x7D, 0xD3, 0xFC);
const uint16_t C_ACCENT_BG  = rgb(0x0C, 0x3B, 0x52);
const uint16_t C_WARN       = rgb(0xF2, 0xB3, 0x3D);   // Gelb/Orange
const uint16_t C_WARN_BG    = rgb(0x3A, 0x2E, 0x12);
const uint16_t C_ALARM      = rgb(0xFF, 0x6B, 0x5B);   // Rot
const uint16_t C_ALARM_BG   = rgb(0x2A, 0x14, 0x11);
const uint16_t C_ALARM_BOX  = rgb(0x3A, 0x1C, 0x18);
const uint16_t C_ALARM_EDGE = rgb(0x7A, 0x2E, 0x26);
const uint16_t C_ALARM_TXT  = rgb(0xFF, 0xB4, 0xAA);
const uint16_t C_ALARM_MUT  = rgb(0xE6, 0xC9, 0xC5);
const uint16_t C_ALARM_INK  = rgb(0x1A, 0x0B, 0x0A);

// Bildschirm-Bereiche (320 x 240 Pixel)
const int HEADER_H = 24;
const int NAV_Y    = 24, NAV_H = 22;
const int MAIN_Y   = 46, MAIN_H = 176;
const int FOOT_Y   = 222, FOOT_H = 18;

// ===========================================================================
// Objekte und Zustand
// ===========================================================================

TFT_eSPI tft;
WiFiClient wifiClient;
PubSubClient mqtt(wifiClient);
OneWire oneWire(SENSOR_PIN);
DallasTemperature sensoren(&oneWire);
DFRobot_DHT20 dht20;    // Grove DHT20 (I2C) - Temp & Feuchte
bool dsDa = false;          // DS18B20 angeschlossen?

enum Ansicht { LIVE = 0, VERLAUF = 1, GRENZWERT = 2, STATUS = 3 };
const char* ANSICHT_NAMEN[] = {"Live", "Verlauf", "Grenzwert", "Status"};
int ansicht = LIVE;

float temperatur = 4.2;          // innen (Startwert für die Simulation)
float aussen = 21.5;             // aussen (zweiter Sensor oder Simulation)
bool  hatAussen = SIMULATION;    // wird bei echtem Betrieb automatisch erkannt

bool  zuWarm = false;
bool  alarmAktiv = false;
bool  alarmBestaetigt = false;
unsigned long zuWarmSeit = 0;

float grenzwertEntwurf = 8.0;    // Wert, der in der Ansicht "Grenzwert" eingestellt wird
bool  grenzwertGespeichert = true;

unsigned long letzteMessung = 0;
unsigned long letzteSendung = 0;
unsigned long letzterVerlaufspunkt = 0;
unsigned long anzahlGesendet = 0;

// Verlauf der letzten 60 Minuten (Ringpuffer)
const int VERLAUF_PUNKTE = 120;
float verlaufInnen[VERLAUF_PUNKTE];
float verlaufAussen[VERLAUF_PUNKTE];
int   verlaufAnzahl = 0;
int   verlaufStart = 0;

// Damit der Bildschirm nur neu gezeichnet wird, wenn sich etwas ändert
long letzteSignatur = -1;
int  gezeichneteAnsicht = -1;
int  gezeichneterZustand = -1;
bool gezeichnetWlan = false, gezeichnetMqtt = false;


bool sdDa = false;                      // SD-Karte erkannt?
unsigned long letzteSdSpeicherung = 0;
const unsigned long SD_INTERVALL = 30UL * 1000;   // alle 30 s eine Zeile

unsigned long letzterStatus = 0; //Debugging: Status alle 60 Sekunden ausgeben
const unsigned long STATUS_INTERVALL = 60UL * 1000;   // alle 60 s
bool aussenEcht = false;    // nur true, wenn der DHT20 WIRKLICH liefert
// ===========================================================================
// Hilfsfunktionen
// ===========================================================================

String zahl(float wert) { return String(wert, 1); }

// "°C" zeichnen: kleiner Kreis + "C" (die eingebauten Schriften haben kein °)
void gradC(int x, int y, int schrift, uint16_t farbe, int kreis) {
  tft.drawCircle(x + kreis, y + kreis + 1, kreis, farbe);
  tft.setTextColor(farbe);
  tft.setTextDatum(TL_DATUM);
  tft.drawString("C", x + 2 * kreis + 3, y, schrift);
}

int zustand() { return alarmAktiv ? 2 : (zuWarm ? 1 : 0); }   // 0 = OK, 1 = zu warm, 2 = Alarm

uint16_t akzentfarbe() { return alarmAktiv ? C_ALARM : C_ACCENT; }

int skalaX(float wert, int x0, int breite) {
  float anteil = (wert - SKALA_MIN) / (SKALA_MAX - SKALA_MIN);
  anteil = constrain(anteil, 0.0f, 1.0f);
  return x0 + (int)(anteil * breite);
}

void verlaufMinMax(float& minW, float& maxW, float& mittel) {
  if (verlaufAnzahl == 0) { minW = maxW = mittel = temperatur; return; }
  minW = 1000; maxW = -1000; float summe = 0;
  for (int i = 0; i < verlaufAnzahl; i++) {
    float w = verlaufInnen[(verlaufStart + i) % VERLAUF_PUNKTE];
    minW = min(minW, w); maxW = max(maxW, w); summe += w;
  }
  mittel = summe / verlaufAnzahl;
}

// ===========================================================================
// Rahmen: Kopfzeile, Navigation, Fusszeile
// ===========================================================================

void zeichneLogo(int x, int y) {
  tft.fillRoundRect(x, y, 14, 14, 4, C_ACCENT_BG);
  tft.drawCircle(x + 7, y + 7, 5, C_ACCENT);
  tft.fillRect(x + 9, y + 4, 4, 6, C_ACCENT_BG);         // Öffnung des "C"
  tft.drawCircle(x + 7, y + 7, 2, C_TEXT);
}

void zeichneKopfzeile() {
  bool wlan = WiFi.status() == WL_CONNECTED;
  bool mq = mqtt.connected();

  tft.fillRect(0, 0, 320, HEADER_H, C_PANEL);
  tft.drawFastHLine(0, HEADER_H - 1, 320, C_LINE);

  zeichneLogo(10, 5);
  tft.setTextDatum(ML_DATUM);
  tft.setTextColor(C_ACCENT);
  tft.drawString("Cool", 30, 12, 2);
  tft.setTextColor(C_TEXT);
  tft.drawString("Guard", 30 + tft.textWidth("Cool", 2), 12, 2);

  // rechts: Gerätename, WLAN-Balken, MQTT-Punkt
  tft.setTextDatum(MR_DATUM);
  tft.setTextColor(C_MUTED);
  tft.drawString(GERAETENAME, 270, 12, 2);
  uint16_t wFarbe = wlan ? C_ACCENT : C_GRID;
  tft.fillRect(278, 13, 3, 4, wFarbe);
  tft.fillRect(283, 10, 3, 7, wFarbe);
  tft.fillRect(288, 7, 3, 10, wFarbe);
  tft.fillCircle(304, 12, 3, mq ? C_ACCENT : C_ALARM);

  gezeichnetWlan = wlan;
  gezeichnetMqtt = mq;
}

void zeichneNavigation() {
  tft.fillRect(0, NAV_Y, 320, NAV_H, C_BG);
  tft.drawFastHLine(0, NAV_Y + NAV_H - 1, 320, C_LINE);
  tft.setTextDatum(MC_DATUM);
  for (int i = 0; i < 4; i++) {
    int mitte = i * 80 + 40;
    bool aktiv = (i == ansicht);
    tft.setTextColor(aktiv ? C_TEXT : C_MUTED);
    tft.drawString(ANSICHT_NAMEN[i], mitte, NAV_Y + 11, 2);
    if (aktiv) tft.fillRect(i * 80, NAV_Y + NAV_H - 3, 80, 2, akzentfarbe());
  }
}

void zeichneFusszeile() {
  tft.fillRect(0, FOOT_Y, 320, FOOT_H, C_BG);
  tft.drawFastHLine(0, FOOT_Y, 320, C_LINE);
  tft.setTextDatum(MC_DATUM);
  if (ansicht == LIVE && alarmAktiv && !alarmBestaetigt) {
    tft.setTextColor(C_ALARM_TXT);
    tft.drawString("Joystick druecken: Alarm bestaetigen", 160, FOOT_Y + 10, 2);
  } else if (ansicht == GRENZWERT) {
    tft.setTextColor(C_MUTED);
    tft.drawString("Hoch/runter: aendern - Druecken: speichern", 160, FOOT_Y + 10, 2);
  } else {
    tft.setTextColor(C_MUTED);
    tft.drawString("Joystick links/rechts: Ansicht wechseln", 160, FOOT_Y + 10, 2);
  }
}

// ===========================================================================
// Ansicht 1: Live (normal und im Alarm)
// ===========================================================================

void zeichneLive() {
  bool a = alarmAktiv;
  uint16_t bg    = a ? C_ALARM_BG : C_BG;
  uint16_t muted = a ? C_ALARM_MUT : C_MUTED;
  uint16_t wert  = a ? C_ALARM_TXT : C_TEXT;

  tft.fillRect(0, MAIN_Y, 320, MAIN_H, bg);
  if (a) {   // roter Rahmen wie im Design
    tft.drawRect(0, MAIN_Y, 320, MAIN_H, C_ALARM);
    tft.drawRect(1, MAIN_Y + 1, 318, MAIN_H - 2, C_ALARM);
  }

  // links: "Aktuell" und grosse Temperatur
  tft.setTextDatum(TL_DATUM);
  tft.setTextColor(muted);
  tft.drawString("Aktuell", 12, MAIN_Y + 8, 2);

  String t = zahl(temperatur);
  int schrift = (t.length() <= 4) ? 8 : 6;     // Schrift 8 = 75 px hohe Ziffern
  tft.setTextColor(wert);
  tft.drawString(t, 10, MAIN_Y + 28, schrift);
  gradC(14 + tft.textWidth(t, schrift), MAIN_Y + 32, 4, muted, 3);

  // rechts: Status-Pille
  const char* pille = a ? "ALARM" : (zuWarm ? "ZU WARM" : "OK");
  int pw = tft.textWidth(pille, 2) + 24;
  int px = 308 - pw;
  int py = MAIN_Y + 8;
  if (a) {
    tft.fillRoundRect(px, py, pw, 20, 10, C_ALARM);
    tft.setTextColor(C_ALARM_INK);
  } else if (zuWarm) {
    tft.fillRoundRect(px, py, pw, 20, 10, C_WARN_BG);
    tft.drawRoundRect(px, py, pw, 20, 10, C_WARN);
    tft.setTextColor(C_WARN);
  } else {
    tft.fillRoundRect(px, py, pw, 20, 10, C_ACCENT_BG);
    tft.drawRoundRect(px, py, pw, 20, 10, C_ACCENT);
    tft.setTextColor(C_ACCENT_LT);
  }
  tft.setTextDatum(MC_DATUM);
  tft.drawString(pille, px + pw / 2, py + 10, 2);

  // rechts: Kästchen "Aussen" (nur wenn ein zweiter Sensor da ist)
  int infoY = py + 28;
  if (hatAussen) {
    int bx = 228, by = infoY, bw = 80, bh = 44;
    tft.fillRoundRect(bx, by, bw, bh, 8, a ? C_ALARM_BOX : C_PANEL);
    tft.drawRoundRect(bx, by, bw, bh, 8, a ? C_ALARM_EDGE : C_LINE);
    tft.setTextDatum(TR_DATUM);
    tft.setTextColor(muted);
    tft.drawString("Aussen", bx + bw - 8, by + 4, 2);
    String s = zahl(aussen);
    tft.setTextColor(C_TEXT);
    int sw = tft.textWidth(s, 4);
    tft.setTextDatum(TL_DATUM);
    tft.drawString(s, bx + bw - 8 - 14 - sw, by + 20, 4);
    tft.drawCircle(bx + bw - 12, by + 24, 2, C_TEXT);
    infoY = by + bh + 6;
  }

  // darunter: Min/Max der letzten Stunde oder "seit ... Min."
  tft.setTextDatum(TR_DATUM);
  tft.setTextColor(muted);
  if (a) {
    unsigned long minuten = (millis() - zuWarmSeit) / 60000UL;
    tft.drawString("zu warm seit " + String(minuten) + " Min.", 308, infoY, 2);
  } else {
    float mi, ma, mit;
    verlaufMinMax(mi, ma, mit);
    tft.drawString("Min " + zahl(mi) + " - Max " + zahl(ma), 308, infoY, 2);
  }

  // unten: Balken von -10 bis 30 °C mit Warnzone, Alarmzone und Grenzwert
  int bx = 12, bw = 296, by = MAIN_Y + 136, bh = 10;
  tft.fillRoundRect(bx, by, bw, bh, 5, a ? C_ALARM_BOX : C_GRID);
  int xWarn = skalaX(grenzwert - WARN_ABSTAND, bx, bw);
  int xGrenz = skalaX(grenzwert, bx, bw);
  tft.fillRect(xWarn, by, xGrenz - xWarn, bh, a ? C_ALARM_EDGE : C_WARN_BG);
  tft.fillRect(xGrenz, by, bx + bw - xGrenz - 4, bh, a ? C_ALARM_EDGE : C_ALARM_BOX);
  int xWert = skalaX(temperatur, bx, bw);
  if (xWert > bx) tft.fillRoundRect(bx, by, xWert - bx, bh, 5, a ? C_ALARM : (zuWarm ? C_WARN : C_ACCENT));
  tft.fillRect(xGrenz - 1, by - 3, 2, bh + 6, C_TEXT);

  tft.setTextColor(muted);
  tft.setTextDatum(TL_DATUM);
  tft.drawString(String((int)SKALA_MIN), bx, by + 14, 2);
  tft.setTextDatum(TR_DATUM);
  tft.drawString(String((int)SKALA_MAX) + " C", bx + bw, by + 14, 2);
  tft.setTextDatum(TC_DATUM);
  tft.setTextColor(C_TEXT);
  tft.drawString(zahl(grenzwert) + " Grenzwert", xGrenz, by + 14, 2);
}

// ===========================================================================
// Ansicht 2: Verlauf (letzte 60 Minuten)
// ===========================================================================

void zeichneVerlauf() {
  tft.fillRect(0, MAIN_Y, 320, MAIN_H, C_BG);

  // Legende
  tft.setTextDatum(TL_DATUM);
  tft.setTextColor(C_MUTED);
  tft.drawString("60 Min., C", 12, MAIN_Y + 4, 2);
  int lx = 150;
  if (hatAussen) {
    for (int i = 0; i < 12; i += 3) tft.drawPixel(lx + i, MAIN_Y + 12, C_MUTED);
    tft.drawString("Aussen", lx + 16, MAIN_Y + 4, 2);
    lx += 72;
  }
  for (int i = 0; i < 12; i += 4) tft.drawFastHLine(lx + i, MAIN_Y + 12, 2, C_ALARM);
  tft.drawString("Grenzwert", lx + 16, MAIN_Y + 4, 2);

  // Diagramm: 0 bis 30 °C
  const int x0 = 30, x1 = 308, y0 = MAIN_Y + 28, y1 = MAIN_Y + 140;
  auto yPos = [&](float w) {
    w = constrain(w, 0.0f, 30.0f);
    return y1 - (int)((w / 30.0f) * (y1 - y0));
  };

  tft.setTextDatum(MR_DATUM);
  for (int w = 0; w <= 30; w += 10) {
    int y = yPos(w);
    tft.drawFastHLine(x0, y, x1 - x0, C_GRID);
    tft.setTextColor(C_MUTED);
    tft.drawString(String(w), x0 - 4, y, 2);
  }

  // Grenzwert gestrichelt
  int yg = yPos(grenzwert);
  for (int x = x0; x < x1; x += 8) tft.drawFastHLine(x, yg, 4, C_ALARM);

  if (verlaufAnzahl < 2) {
    tft.setTextDatum(MC_DATUM);
    tft.setTextColor(C_MUTED);
    tft.drawString("Verlauf wird aufgezeichnet...", (x0 + x1) / 2, (y0 + y1) / 2 - 10, 2);
  } else {
    float schritt = (float)(x1 - x0) / (VERLAUF_PUNKTE - 1);
    int startX = x1 - (int)((verlaufAnzahl - 1) * schritt);
    int px = 0, pyI = 0;
    for (int i = 0; i < verlaufAnzahl; i++) {
      int idx = (verlaufStart + i) % VERLAUF_PUNKTE;
      int x = startX + (int)(i * schritt);
      int yI = yPos(verlaufInnen[idx]);
      int yA = yPos(verlaufAussen[idx]);
      if (i > 0) {
        if (hatAussen && i % 2 == 0) tft.drawPixel(x, yA, C_MUTED);   // aussen gepunktet
        tft.drawLine(px, pyI, x, yI, C_ACCENT);                        // innen, 2 px dick
        tft.drawLine(px, pyI + 1, x, yI + 1, C_ACCENT);
      }
      px = x; pyI = yI;
    }
    tft.fillCircle(px, pyI, 3, C_ACCENT);
  }

  // Min / Mittel / Max
  float mi, ma, mit;
  verlaufMinMax(mi, ma, mit);
  int yz = MAIN_Y + 152;
  tft.setTextColor(C_MUTED);
  tft.setTextDatum(TL_DATUM);
  tft.drawString("Min", 12, yz, 2);
  tft.setTextColor(C_TEXT);
  tft.drawString(zahl(mi), 12 + tft.textWidth("Min ", 2), yz, 2);

  String mitteText = "Mittel " + zahl(mit);
  int mx = 160 - tft.textWidth(mitteText, 2) / 2;
  tft.setTextColor(C_MUTED);
  tft.drawString("Mittel", mx, yz, 2);
  tft.setTextColor(C_TEXT);
  tft.drawString(zahl(mit), mx + tft.textWidth("Mittel ", 2), yz, 2);

  String maxWert = zahl(ma);
  int maxX = 308 - tft.textWidth("Max " + maxWert, 2);
  tft.setTextColor(C_MUTED);
  tft.drawString("Max", maxX, yz, 2);
  tft.setTextColor(C_TEXT);
  tft.drawString(maxWert, maxX + tft.textWidth("Max ", 2), yz, 2);
}

// ===========================================================================
// Ansicht 3: Grenzwert
// ===========================================================================

void zeichneGrenzwert() {
  tft.fillRect(0, MAIN_Y, 320, MAIN_H, C_BG);

  // links: Pfeil hoch, Wert, Pfeil runter
  int cx = 82;
  tft.fillTriangle(cx - 12, MAIN_Y + 34, cx + 12, MAIN_Y + 34, cx, MAIN_Y + 20, C_ACCENT);
  String g = zahl(grenzwertEntwurf);
  tft.setTextDatum(TC_DATUM);
  tft.setTextColor(C_TEXT);
  tft.drawString(g, cx - 8, MAIN_Y + 58, 6);
  gradC(cx - 8 + tft.textWidth(g, 6) / 2 + 4, MAIN_Y + 60, 2, C_MUTED, 2);
  tft.fillTriangle(cx - 12, MAIN_Y + 124, cx + 12, MAIN_Y + 124, cx, MAIN_Y + 138, C_ACCENT);

  // rechts: Erklärung
  int x = 172;
  tft.setTextDatum(TL_DATUM);
  tft.setTextColor(C_TEXT);
  tft.drawString("Grenzwert", x, MAIN_Y + 30, 4);
  tft.setTextColor(C_MUTED);
  tft.drawString("Darueber schickt", x, MAIN_Y + 62, 2);
  tft.drawString("der Wio einen Alarm.", x, MAIN_Y + 80, 2);
  tft.setTextColor(C_WARN);
  tft.drawString("Warnung ab " + zahl(grenzwertEntwurf - WARN_ABSTAND) + " C", x, MAIN_Y + 104, 2);
  if (grenzwertGespeichert) {
    tft.setTextColor(C_ACCENT_LT);
    tft.drawString("Gespeichert", x, MAIN_Y + 128, 2);
  } else {
    tft.setTextColor(C_TEXT);
    tft.drawString("Druecken: speichern", x, MAIN_Y + 128, 2);
  }
}

// ===========================================================================
// Ansicht 4: Status
// ===========================================================================

void statusZeile(int i, const char* name, const String& wert, uint16_t farbe, int schrift = 2) {
  int y = MAIN_Y + 10 + i * 26;
  tft.setTextDatum(ML_DATUM);
  tft.setTextColor(C_MUTED);
  tft.drawString(name, 12, y + 12, 2);
  tft.setTextDatum(MR_DATUM);
  tft.setTextColor(farbe);
  tft.drawString(wert, 308, y + 12, schrift);
  if (i < 5) tft.drawFastHLine(12, y + 25, 296, C_GRID);
}

void zeichneStatus() {
  tft.fillRect(0, MAIN_Y, 320, MAIN_H, C_BG);
  bool wlan = WiFi.status() == WL_CONNECTED;
  unsigned long minuten = millis() / 60000UL;
  char laufzeit[16];
  snprintf(laufzeit, sizeof(laufzeit), "%lu h %02lu min", minuten / 60, minuten % 60);

  statusZeile(0, "Geraete-ID", GERAETENAME, C_ACCENT);
  String wlanText = "nicht verbunden";
  if (wlan) {
    wlanText = String(WiFi.SSID());
    wlanText += " - ";
    wlanText += String(WiFi.RSSI());
    wlanText += " dBm";
  }
  statusZeile(1, "WLAN", wlanText, wlan ? C_TEXT : C_ALARM);
  String ipText = "-";
  if (wlan) ipText = WiFi.localIP().toString();
  statusZeile(2, "IP-Adresse", ipText, C_TEXT);
  statusZeile(3, "MQTT (Akenza)", mqtt.connected() ? "Verbunden" : "Getrennt",
              mqtt.connected() ? C_ACCENT_LT : C_ALARM);
  statusZeile(4, "Gesendet", String(anzahlGesendet) + " Nachrichten", C_TEXT);
  statusZeile(5, "Laufzeit", laufzeit, C_TEXT);
}

// ===========================================================================
// Bildschirm aktualisieren (nur wenn sich etwas geändert hat)
// ===========================================================================

long signatur() {
  long s = ansicht;
  s = s * 31 + (long)(temperatur * 10);
  s = s * 31 + (long)(aussen * 10);
  s = s * 31 + (long)(grenzwert * 10);
  s = s * 31 + (long)(grenzwertEntwurf * 10);
  s = s * 31 + zustand() * 7 + (grenzwertGespeichert ? 1 : 0) + (alarmBestaetigt ? 2 : 0);
  s = s * 31 + verlaufAnzahl;
  s = s * 31 + (alarmAktiv ? (long)((millis() - zuWarmSeit) / 60000UL) : 0);
  if (ansicht == STATUS) s = s * 31 + (long)(millis() / 60000UL) + anzahlGesendet;
  return s;
}

void bildschirmAktualisieren() {
  bool wlan = WiFi.status() == WL_CONNECTED;
  bool mq = mqtt.connected();
  if (wlan != gezeichnetWlan || mq != gezeichnetMqtt) {
    zeichneKopfzeile();
    letzteSignatur = -1;
  }

  if (ansicht != gezeichneteAnsicht || zustand() != gezeichneterZustand) {
    zeichneNavigation();
    zeichneFusszeile();
    gezeichneteAnsicht = ansicht;
    gezeichneterZustand = zustand();
    letzteSignatur = -1;
  }

  long s = signatur();
  if (s == letzteSignatur) return;
  letzteSignatur = s;

  switch (ansicht) {
    case LIVE:      zeichneLive(); break;
    case VERLAUF:   zeichneVerlauf(); break;
    case GRENZWERT: zeichneGrenzwert(); break;
    case STATUS:    zeichneStatus(); break;
  }
  zeichneFusszeile();
}

void meldung(const String& text) {
  tft.fillRect(0, MAIN_Y, 320, MAIN_H, C_BG);
  tft.setTextDatum(MC_DATUM);
  tft.setTextColor(C_TEXT);
  tft.drawString(text, 160, MAIN_Y + MAIN_H / 2, 4);
  Serial.println(text);
  letzteSignatur = -1;
}

// ===========================================================================
// Verbindungen
// ===========================================================================

void wlanVerbinden() {
  if (WiFi.status() == WL_CONNECTED) return;
  zeichneKopfzeile();
  int versuch = 0;
  while (WiFi.status() != WL_CONNECTED) {
    versuch++;
    meldung("Verbinde mit WLAN... (" + String(versuch) + ")");
    Serial.print("WLAN-Versuch ");
    Serial.print(versuch);
    Serial.print(" mit: ");
    Serial.println(WIFI_SSID);

    WiFi.mode(WIFI_STA);
    WiFi.disconnect();
    delay(200);
    WiFi.begin(WIFI_SSID, WIFI_PASSWORT);

    // bis zu 10 Sekunden auf die Verbindung warten, dann neu versuchen
    unsigned long start = millis();
    while (WiFi.status() != WL_CONNECTED && millis() - start < 10000) {
      delay(500);
      Serial.print(".");
    }
    Serial.println();
    if (WiFi.status() != WL_CONNECTED) {
      Serial.print("Nicht verbunden, WLAN-Status: ");
      Serial.println(WiFi.status());
    }
  }
  Serial.print("WLAN verbunden, IP: ");
  Serial.println(WiFi.localIP());
  zeichneKopfzeile();
}

void mqttVerbinden() {
  bool mitLogin = true;   // abwechselnd mit und ohne Username/Passwort versuchen
  while (!mqtt.connected()) {
    meldung("Verbinde mit Akenza...");
    Serial.println("--- MQTT-Verbindung ---");
    Serial.print("Host:      "); Serial.println(MQTT_HOST);
    Serial.print("Client ID: "); Serial.println(MQTT_CLIENT_ID);
    Serial.print("Topic:     "); Serial.println(MQTT_TOPIC);
    if (mitLogin) {
      Serial.print("Username:  "); Serial.println(MQTT_USER);
      Serial.print("Passwort:  "); Serial.print(strlen(MQTT_PASS)); Serial.println(" Zeichen");
    } else {
      Serial.println("Versuch OHNE Username/Passwort (nur Secret im Topic)");
    }

    bool ok = mitLogin ? mqtt.connect(MQTT_CLIENT_ID, MQTT_USER, MQTT_PASS)
                       : mqtt.connect(MQTT_CLIENT_ID);
    if (ok) {
      Serial.println(mitLogin ? "Mit Akenza verbunden (mit Login)" : "Mit Akenza verbunden (ohne Login)");
    } else {
      // Status-Codes: -4 Timeout, -2 Verbindung fehlgeschlagen,
      // 2 ungültige Client ID, 4 falscher Username/Passwort, 5 nicht autorisiert
      Serial.print("MQTT Fehler, Status: ");
      Serial.println(mqtt.state());
      mitLogin = !mitLogin;
      delay(3000);
      if (WiFi.status() != WL_CONNECTED) wlanVerbinden();
    }
  }
  // Downlink abonnieren, damit die App den Grenzwert senden kann
  if (mqtt.subscribe(MQTT_TOPIC_DOWN)) {
  Serial.println("Downlink abonniert - App kann Grenzwert senden");
  } else {
    Serial.print("Subscribe fehlgeschlagen, Status: ");
    Serial.println(mqtt.state());
  }
  zeichneKopfzeile();
}

//Download von Grenzwert aus Akenza (MQTT) - JSON-Format: {"grenzwert": 7.5}
void mqttNachricht(char* topic, byte* payload, unsigned int len) {
  String msg = "";
  for (unsigned int i = 0; i < len; i++) msg += (char)payload[i];
  Serial.println("Downlink empfangen: " + msg);

  // Erwartet z.B.: {"grenzwert": 7.5}
  int pos = msg.indexOf("grenzwert");
  if (pos >= 0) {
    int dp = msg.indexOf(':', pos);
    if (dp >= 0) {
      float g = msg.substring(dp + 1).toFloat();
      if (g > -10 && g < 40) {          // Plausibilitaet
        grenzwert = g;
        grenzwertEntwurf = g;
        grenzwertGespeichert = true;
        Serial.print("Neuer Grenzwert aus App: ");
        Serial.println(g);
        letzteSendung = 0;               // Bestaetigung sofort zurueckschicken
      }
    }
  }
}
// ===========================================================================
// Messen, Verlauf, Alarm-Logik, Senden
// ===========================================================================

void messen() {
  // --- AUSSEN: DHT20 - falls beim Start nicht bereit, hier erneut versuchen ---
  static bool dht20Ok = false;
  static bool gemeldet = false;
  if (!dht20Ok) dht20Ok = dht20.begin();
  if (dht20Ok && !gemeldet) {
    Serial.println(">>> DHT20 erkannt - echte Aussen-Werte!");
    gemeldet = true;
  }
  if (!dht20Ok) {
    aussenEcht = false;      // NEU: Sensor antwortet nicht -> Demo uebernimmt
  }
  if (dht20Ok) {
    float t20 = dht20.getTemperature();
    if (t20 > -50 && t20 < 80) {
      aussen = t20;
      hatAussen = true;
      aussenEcht = true;    // NEU: wirklich gemessen!
    } else {
      aussenEcht = false;   // NEU: Muellwert -> nicht echt
    }
  }

  // Demo fuer "Aussen", solange KEINE echten Daten kommen   (GEAENDERT: !aussenEcht statt !hatAussen)
  if (SIMULATION && !aussenEcht) {
    aussen = 21.5 + (random(-3, 4) / 10.0);
  }

  // --- INNEN: DS18B20 (wasserdicht, OneWire an Pin D0) ---
  if (dsDa) {
    sensoren.requestTemperatures();
    float t = sensoren.getTempCByIndex(0);
    if (t != DEVICE_DISCONNECTED_C) {
      temperatur = t;      // grosse "Aktuell"-Zahl
    } else {
      Serial.println("DS18B20: keine Antwort!");
    }
  }
  // wenn dsDa == false: temperatur bleibt beim Demo-Wert (4.2)
}

//Debug-Ausgabe auf serieller Schnittstelle - Statusbericht
void statusMelden() {
  Serial.println("--- Statusbericht ---");
  if (dsDa) {
    Serial.println("Sensor fuer Innentemperatur aktiv");
  } else {
    Serial.println("Temperatur aktuell: Demo-Wert");
  }
  if (hatAussen) {
    Serial.println("Sensor fuer Aussentemperatur aktiv");
  } else {
    Serial.println("Aussentemperatur: Demo-Wert");
  }
  if (sdDa) {
    Serial.println("SD-Karte erkannt - Messdaten werden gespeichert");
  } else {
    Serial.println("Keine SD-Karte");
  }
  Serial.println("---------------------");
}

//Verlauf der Messungen in RAM Speichern - Ringpuffer mit 120 Punkten (60 Minuten) - Bildchirmansicht Verlauf
void verlaufSpeichern() {
  int idx;
  if (verlaufAnzahl < VERLAUF_PUNKTE) {
    idx = (verlaufStart + verlaufAnzahl) % VERLAUF_PUNKTE;
    verlaufAnzahl++;
  } else {
    idx = verlaufStart;
    verlaufStart = (verlaufStart + 1) % VERLAUF_PUNKTE;
  }
  verlaufInnen[idx] = temperatur;
  verlaufAussen[idx] = aussen;
}

//Verfaluf der Messungen auf SD-Karte speichern - alle 30 Sekunden eine Zeile - sobald SD-Karte erkannt wurde
void sdProbieren() {
  if (sdDa) return;
  if (!SD.begin(SDCARD_SS_PIN, SDCARD_SPI)) return;   // keine Karte -> spaeter erneut
  sdDa = true;
  Serial.println(">>> SD-Karte erkannt - Log aktiv!");
}

void alarmLogik() {
  zuWarm = temperatur > grenzwert;

  if (zuWarm) {
    if (zuWarmSeit == 0) zuWarmSeit = millis();
    if (!alarmAktiv && millis() - zuWarmSeit >= ALARM_NACH_MS) {
      alarmAktiv = true;
      alarmBestaetigt = false;
      ansicht = LIVE;          // bei Alarm automatisch zur Live-Ansicht
      letzteSendung = 0;       // Alarm sofort senden
    }
  } else {
    zuWarmSeit = 0;
    if (alarmAktiv) letzteSendung = 0;   // Entwarnung sofort senden
    alarmAktiv = false;
    alarmBestaetigt = false;
  }

  analogWrite(WIO_BUZZER, (alarmAktiv && !alarmBestaetigt) ? 128 : 0);
}

void senden() {
  if (letzteSendung != 0 && millis() - letzteSendung < SENDE_INTERVALL) return;

  String json = "{\"temperatur\": " + zahl(temperatur);
  if (hatAussen) json += ", \"aussen\": " + zahl(aussen);
  json += ", \"grenzwert\": " + zahl(grenzwert);
  json += ", \"zuWarm\": " + String(zuWarm ? "true" : "false");
  json += ", \"alarm\": " + String(alarmAktiv ? "true" : "false") + "}";

  if (mqtt.publish(MQTT_TOPIC, json.c_str())) {
    anzahlGesendet++;
    Serial.println("Gesendet: " + json);
  } else {
    Serial.println("Senden fehlgeschlagen");
  }
  letzteSendung = millis(); 
}

// ===========================================================================
// Tasten und Joystick
// ===========================================================================

bool gedrueckt(int pin) {
  // erkennt nur den Moment des Drückens, nicht das Halten
  static bool vorher[128] = {false};
  int i = pin & 127;
  bool jetzt = digitalRead(pin) == LOW;
  bool neu = jetzt && !vorher[i];
  vorher[i] = jetzt;
  return neu;
}

void eingabenAbfragen() {
  if (gedrueckt(WIO_5S_LEFT))  ansicht = (ansicht + 3) % 4;
  if (gedrueckt(WIO_5S_RIGHT)) ansicht = (ansicht + 1) % 4;

  bool hoch = gedrueckt(WIO_5S_UP);
  bool runter = gedrueckt(WIO_5S_DOWN);
  bool druecken = gedrueckt(WIO_5S_PRESS);

  if (ansicht == GRENZWERT) {
    if (hoch)   { grenzwertEntwurf += 0.5; grenzwertGespeichert = false; }
    if (runter) { grenzwertEntwurf -= 0.5; grenzwertGespeichert = false; }
    grenzwertEntwurf = constrain(grenzwertEntwurf, SKALA_MIN, SKALA_MAX);
    if (druecken) {
      grenzwert = grenzwertEntwurf;
      grenzwertGespeichert = true;
      letzteSendung = 0;    // neuen Grenzwert sofort an Akenza senden
    }
  } else if (druecken && alarmAktiv) {
    alarmBestaetigt = true;
  }

  if (gedrueckt(WIO_KEY_C) && alarmAktiv) alarmBestaetigt = true;

  if (SIMULATION) {
    if (gedrueckt(WIO_KEY_A)) temperatur += 1.0;
    if (gedrueckt(WIO_KEY_B)) temperatur -= 1.0;
  }

  if (ansicht != GRENZWERT && !grenzwertGespeichert) {
    grenzwertEntwurf = grenzwert;      // Ansicht verlassen ohne Speichern: verwerfen
    grenzwertGespeichert = true;
  }
}

// ===========================================================================
// Setup und Loop
// ===========================================================================

void setup() {
  Serial.begin(115200);
  tft.begin();
  tft.setRotation(3);
  tft.fillScreen(C_BG);

  sdProbieren(); //chekt SD-Karte, falls vorhanden

  int pins[] = {WIO_KEY_A, WIO_KEY_B, WIO_KEY_C, WIO_5S_UP, WIO_5S_DOWN,
                WIO_5S_LEFT, WIO_5S_RIGHT, WIO_5S_PRESS};
  for (int p : pins) pinMode(p, INPUT_PULLUP);
  pinMode(WIO_BUZZER, OUTPUT);

  // DHT20 (Aussen) starten
    Wire.begin();
  if (dht20.begin()) {
    Serial.println("DHT20 bereit.");
  } else {
    Serial.println("DHT20 noch nicht bereit - wird automatisch erneut versucht.");
  }

  // DS18B20 (Innen) suchen - darf auch fehlen, bis Freitag
  sensoren.begin();
  dsDa = (sensoren.getDeviceCount() > 0);
  Serial.println(dsDa ? "DS18B20 gefunden - echte Innentemperatur!"
                      : "Kein DS18B20 - Innen zeigt Demo-Wert (4.2)");
  grenzwertEntwurf = grenzwert;

  zeichneKopfzeile();

  mqtt.setServer(MQTT_HOST, MQTT_PORT);
  mqtt.setCallback(mqttNachricht);
  wlanVerbinden();
  mqttVerbinden();

  messen();
  verlaufSpeichern();
  letzterVerlaufspunkt = millis();

}


void loop() {
  if (WiFi.status() != WL_CONNECTED) wlanVerbinden();
  if (!mqtt.connected()) mqttVerbinden();
  mqtt.loop();

  eingabenAbfragen();

  if (millis() - letzteMessung >= MESS_INTERVALL) {
    messen();
    letzteMessung = millis();
  }
  if (millis() - letzterVerlaufspunkt >= VERLAUF_INTERVALL) {
    verlaufSpeichern();
    letzterVerlaufspunkt = millis();
  }
  // Debug-Statusmeldung auf serieller Schnittstelle alle 5 Minuten
    if (millis() - letzterStatus >= STATUS_INTERVALL) {
    statusMelden();
    letzterStatus = millis();
  }
//Speicherung
  if (millis() - letzteSdSpeicherung >= SD_INTERVALL) {
    sdProbieren();                     // Karte spaeter eingesteckt? -> aktivieren
    if (sdDa) {
      File logDatei = SD.open("/coolguard_log.csv", FILE_APPEND);
      if (logDatei) {
        String zeile = String(millis()) + ";" + zahl(temperatur) + ";"
                     + zahl(aussen) + ";" + zahl(grenzwert) + "\n";
        logDatei.print(zeile);
        logDatei.close();               // Datei sofort schliessen = Daten sind sicher auf der Karte
      } else {
        Serial.println("SD: Datei konnte nicht geoeffnet werden!");
      }
    }
    letzteSdSpeicherung = millis();
  }

  alarmLogik();
  senden();
  bildschirmAktualisieren();

  delay(20);
}
