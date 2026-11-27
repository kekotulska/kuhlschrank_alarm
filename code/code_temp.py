from machine import I2C, Pin
from dht20 import DHT20
from utime import sleep

# I2C-Bus am Wio Terminal (entspricht BCM2/BCM3 am 40-Pin-Header / linker Grove-Port)
i2c = I2C(3, scl=Pin("SCL1"), sda=Pin("SDA1"), freq=400000)

# Kontrolle: findet der Bus den Sensor?
print("I2C-Scan:", [hex(a) for a in i2c.scan()])
# DHT20 sollte als 0x38 auftauchen

dht = DHT20(i2c)

while True:
    temp, hum = dht.measurements()
    print("Temp: {:.1f} °C | Feuchte: {:.1f} %".format(temp, hum))
    sleep(2)