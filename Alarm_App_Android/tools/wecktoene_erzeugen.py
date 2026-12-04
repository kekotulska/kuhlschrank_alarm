"""Erzeugt die 4 Wecktöne für CoolGuard (synthetisch, mono, 44.1 kHz).

Jede Datei ist eine Schleife: MediaPlayer spielt sie mit isLooping wiederholt ab.
Anfang und Ende sind still, damit beim Wiederholen kein Knacken entsteht.
"""
import sys
import numpy as np
from scipy.io import wavfile

SR = 44100
out = sys.argv[1]


def t(sec):
    return np.arange(int(SR * sec)) / SR


def fade(x, ms=6):
    n = int(SR * ms / 1000)
    env = np.ones_like(x)
    env[:n] = np.linspace(0, 1, n)
    env[-n:] = np.linspace(1, 0, n)
    return x * env


def silence(sec):
    return np.zeros(int(SR * sec))


def normalize(x, peak_db):
    return x / np.max(np.abs(x)) * 10 ** (peak_db / 20)


def save(name, x, peak_db):
    x = normalize(x, peak_db)
    wavfile.write(f"{out}/{name}.wav", SR, (x * 32767).astype(np.int16))


# 1) Sirene (deutlich): schneller Anstieg 650 -> 1500 Hz, 4 Mal, kräftiger Klang mit Obertönen
def sirene():
    parts = []
    for _ in range(4):
        d = 0.55
        tt = t(d)
        f = 650 + (1500 - 650) * (tt / d) ** 0.8
        phase = 2 * np.pi * np.cumsum(f) / SR
        wave = np.sin(phase) + 0.45 * np.sin(2 * phase) + 0.25 * np.sin(3 * phase)
        parts += [fade(wave, 8), silence(0.07)]
    return np.concatenate(parts)


# 2) Warnpiep (deutlich): drei harte Pieptöne 2.9 kHz wie ein Rauchmelder, dann Pause
def warnpiep():
    parts = []
    for _ in range(3):
        tt = t(0.16)
        wave = np.sign(np.sin(2 * np.pi * 2900 * tt)) * 0.6 + 0.4 * np.sin(2 * np.pi * 2900 * tt)
        parts += [fade(wave, 4), silence(0.09)]
    parts.append(silence(0.45))
    return np.concatenate(parts)


# 3) Glocke (dezent): zwei weiche Glockenschläge (E5, C5) mit langem Ausklang
def bell(freq, dur):
    tt = t(dur)
    partials = [(1.0, 1.0, 2.2), (2.0, 0.45, 3.5), (2.76, 0.25, 5.0), (5.4, 0.08, 8.0)]
    wave = sum(a * np.exp(-tt * k) * np.sin(2 * np.pi * freq * r * tt) for r, a, k in partials)
    attack = np.minimum(1, tt / 0.004)
    return wave * attack


def glocke():
    a = bell(659.25, 1.2)
    b = bell(523.25, 1.6)
    return fade(np.concatenate([a, b, silence(0.2)]), 30)


# 4) Sanfte Melodie (dezent): drei weiche Töne aufwärts (C5, E5, G5) wie ein Xylofon, dann Ruhe
def soft(freq, dur):
    tt = t(dur)
    env = np.minimum(1, tt / 0.012) * np.exp(-tt * 4.0)
    return env * (np.sin(2 * np.pi * freq * tt) + 0.2 * np.sin(2 * np.pi * 4 * freq * tt) * np.exp(-tt * 12))


def melodie():
    notes = [soft(523.25, 0.32), soft(659.25, 0.32), soft(783.99, 0.9)]
    return fade(np.concatenate(notes + [silence(1.1)]), 30)


save("alarm_sirene", sirene(), -1.0)
save("alarm_warnpiep", warnpiep(), -1.5)
save("alarm_glocke", glocke(), -4.0)
save("alarm_melodie", melodie(), -4.0)
print("ok")
