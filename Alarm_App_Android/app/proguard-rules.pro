# Eclipse Paho lädt Teile per Name (Logger über Class.forName, Netzwerk-Module über ServiceLoader).
# Ohne diese Regel würde R8 sie im Release-Build entfernen oder umbenennen.
-keep class org.eclipse.paho.client.mqttv3.** { *; }
-dontwarn org.eclipse.paho.client.mqttv3.**
