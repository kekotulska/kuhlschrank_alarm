# Temperaturvergleich: DS18B20 (Port D16) vs. Grove Temp&Humi V2.x / DHT20 (Port I2C1)
# DS18B20: siehe ds18b20_test.py (4.7 kOhm Pull-up, Schalter 3.3V)
# DHT20: schwarzes Gehaeuse, I2C1 -> SDA = GP6, SCL = GP7
# dht20.py (aus Kursmaterial sw05) muss auch auf den Pico hochgeladen werden!

from machine import Pin, I2C
import onewire, ds18x20
import time
from dht20 import DHT20

ds = ds18x20.DS18X20(onewire.OneWire(Pin(16)))
roms = ds.scan()
print("DS18B20 gefunden:", len(roms))

dht = DHT20(I2C(1, sda=Pin(6), scl=Pin(7), freq=400000))
time.sleep_ms(500)

summe, n = 0.0, 0                    # fuer mittlere Differenz (= Offset)

while True:
    try:
        ds.convert_temp()
        time.sleep_ms(750)           # Messzeit DS18B20
        t_ds = ds.read_temp(roms[0])
        t_dht = dht.temperature()
        diff = t_dht - t_ds
        summe += diff
        n += 1
        print("DS18B20: {:6.2f} °C | DHT20: {:6.2f} °C | Diff: {:+5.2f} K | Mittel: {:+5.2f} K"
              .format(t_ds, t_dht, diff, summe / n))
    except Exception as e:
        print("Lesefehler:", e)
        roms = ds.scan()
    time.sleep(1)
