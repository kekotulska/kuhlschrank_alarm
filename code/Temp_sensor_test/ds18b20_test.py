# DS18B20-Test: Raspberry Pi Pico W + Grove Shield, Sensor an Port D16
# Grove: gelb = GP16 (Daten), rot = VCC, schwarz = GND, weiss = frei
# Grove-Shield-Schalter auf 3.3V! (Pico-Pins vertragen keine 5V)
# 4.7 kOhm Pull-up zwischen gelb (Daten) und rot (VCC) noetig.

from machine import Pin
import onewire, ds18x20, binascii
import time

DATEN_PIN = 16                       # Port D16 = GP16

led = Pin("LED", Pin.OUT)            # Onboard-LED: blinkt = Programm laeuft
sensor = ds18x20.DS18X20(onewire.OneWire(Pin(DATEN_PIN)))


def suchen():
    roms = sensor.scan()
    print("Gefundene Sensoren:", len(roms))
    for rom in roms:
        print("  ID:", binascii.hexlify(rom).decode())
    return roms


roms = suchen()

while True:
    led.toggle()
    if not roms:
        print("Kein Sensor. Pruefen: Port D16, Kabel, 4.7k Pull-up, Schalter 3.3V")
        time.sleep(2)
        roms = suchen()
        continue
    try:
        sensor.convert_temp()
        time.sleep_ms(750)           # Messzeit DS18B20 (max. 750 ms)
        for rom in roms:
            print("Temperatur: {:.2f} °C".format(sensor.read_temp(rom)))
    except Exception as e:
        print("Lesefehler:", e)
        roms = suchen()
    time.sleep_ms(250)
