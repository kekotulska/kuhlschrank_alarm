#pragma once

// --- WLAN (Handy-Hotspot) ---
// Bitte hier die Zugangsdaten eintragen (SSID und Passwort) - ohne Angabe wird Wio nicht funktionieren!!!
#define WIFI_SSID     
#define WIFI_PASSWORT  

// --- Akenza MQTT (aus Akenza: Gerät -> API-Configuration) ---
#define MQTT_HOST      "mqtt.akenza.io"
#define MQTT_PORT      1883
#define MQTT_USER       "07201bd7129e49eb" // Username aus Akenza → API-Configuration
#define MQTT_PASS      "l2uugmym3570j2a45mg7z1j7v0aisax8"   // Password aus Akenza → API-Configuration
#define MQTT_TOPIC     "/up/l2uugmym3570j2a45mg7z1j7v0aisax8/id/coldguard-wio-01"   // Uplink Topic
#define MQTT_CLIENT_ID "coldguard-wio-01"   // Device ID
#define MQTT_TOPIC_DOWN "/down/l2uugmym3570j2a45mg7z1j7v0aisax8/id/coldguard-wio-01/#"   // Downlink: Grenzwert aus der App