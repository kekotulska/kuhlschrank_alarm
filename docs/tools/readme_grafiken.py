"""Erzeugt die README-Grafiken von CoolGuard (docs/assets/*.svg).

Alle Texte werden als Pfade gezeichnet (Space Grotesk und Inter aus der App),
damit GitHub sie ohne Webfonts genau so anzeigt wie im Design.

Aufruf (braucht uharfbuzz und fonttools):
    python docs/tools/readme_grafiken.py
"""

from pathlib import Path

import uharfbuzz as hb
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen

ROOT = Path(__file__).resolve().parents[2]
FONTS = ROOT / "Alarm_App_Android/app/src/main/res/font"
OUT = ROOT / "docs/assets"

# Farben aus «Logo und Stil»
GRUND = "#0E1116"
FLAECHE = "#161B22"
LINIE = "#2A3340"
RASTER = "#232B36"
TEXT = "#E6EDF3"
LEISE = "#8D99A6"
MARKE = "#38BDF8"
WARNUNG = "#F2B33D"
ALARM = "#FF6B5B"
OFFLINE = "#5B6875"
ICON_BG = "#0C3B52"
ALARM_BG = "#221312"
ALARM_RAND = "#7A2E26"
ALARM_TEXT = "#FFB4AA"
ALARM_TINTE = "#1A0B0A"


class Schrift:
    def __init__(self, datei, **achsen):
        self.face = hb.Face(hb.Blob.from_file_path(str(FONTS / datei)))
        self.upem = self.face.upem
        self.achsen = achsen

    def _font(self, gewicht, groesse):
        font = hb.Font(self.face)
        var = dict(self.achsen)
        var["wght"] = gewicht
        if "opsz" in var:
            var["opsz"] = max(14, min(32, groesse * 0.75))
        font.set_variations(var)
        return font

    def text(self, s, x, y, groesse, farbe, gewicht=400, anker="start", sperrung=0.0):
        """Gibt (svg, breite) zurück. y ist die Grundlinie."""
        font = self._font(gewicht, groesse)
        buf = hb.Buffer()
        buf.add_str(s)
        buf.guess_segment_properties()
        hb.shape(font, buf, {"kern": True, "liga": True})
        k = groesse / self.upem
        extra = sperrung * groesse
        breite = sum(p.x_advance for p in buf.glyph_positions) * k + extra * (len(buf.glyph_infos) - 1)
        if anker == "middle":
            x -= breite / 2
        elif anker == "end":
            x -= breite
        stift = SVGPathPen(None, ntos=lambda v: f"{v:.1f}".rstrip("0").rstrip("."))
        cx = x
        for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
            t = TransformPen(stift, (k, 0, 0, -k, cx + pos.x_offset * k, y - pos.y_offset * k))
            font.draw_glyph_with_pen(info.codepoint, t)
            cx += pos.x_advance * k + extra
        return f'<path fill="{farbe}" d="{stift.getCommands()}"/>', breite


GROTESK = Schrift("space_grotesk.ttf")
INTER = Schrift("inter.ttf", opsz=14)


def svg(breite, hoehe, titel, inhalt, rand=56):
    """Jede Grafik liegt auf einer dunklen Platte, damit sie auch im hellen GitHub-Modus wirkt."""
    B, H = breite + 2 * rand, hoehe + 2 * rand
    if rand:
        inhalt = (f'<rect width="{B}" height="{H}" rx="32" fill="{GRUND}"/>\n'
                  f'<g transform="translate({rand} {rand})">\n{inhalt}\n</g>')
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {B} {H}" '
        f'width="{B}" height="{H}" role="img" aria-label="{titel}">\n'
        f"<title>{titel}</title>\n{inhalt}\n</svg>\n"
    )


def flaeche(x, y, b, h, r=20, fill=FLAECHE, rand=LINIE):
    return f'<rect x="{x}" y="{y}" width="{b}" height="{h}" rx="{r}" fill="{fill}" stroke="{rand}" stroke-width="2"/>'


def logo(cx, cy, groesse, mit_flaeche=True):
    """Logo aus ic_launcher_foreground.xml (64er-Raster, Mitte 32/32)."""
    s = groesse * 0.64 / 46
    teile = []
    if mit_flaeche:
        teile.append(
            f'<rect x="{cx - groesse / 2}" y="{cy - groesse / 2}" width="{groesse}" height="{groesse}" '
            f'rx="{groesse * 0.225:.1f}" fill="{ICON_BG}"/>'
        )
    teile.append(
        f'<g transform="translate({cx - 32 * s:.2f} {cy - 32 * s:.2f}) scale({s:.4f})" fill="none" stroke-linecap="round">'
        f'<path d="M46.14,17.86A20,20 0,1 0,46.14 46.14" stroke="{MARKE}" stroke-width="6"/>'
        f'<path d="M39.07,24.93A10,10 0,1 0,42 32H32" stroke="{TEXT}" stroke-width="5" stroke-linejoin="round"/>'
        "</g>"
    )
    return "".join(teile)


def pille(x, y, label, farbe, gefuellt=False, groesse=22):
    t, b = INTER.text(label, 0, 0, groesse, ALARM_TINTE if gefuellt else farbe, 650, sperrung=0.06)
    h = groesse * 1.75
    w = b + groesse * 1.6
    bg = (
        f'<rect x="{x}" y="{y}" width="{w:.1f}" height="{h:.1f}" rx="{h / 2:.1f}" fill="{farbe}"/>'
        if gefuellt
        else f'<rect x="{x}" y="{y}" width="{w:.1f}" height="{h:.1f}" rx="{h / 2:.1f}" fill="{farbe}" fill-opacity=".14" stroke="{farbe}" stroke-opacity=".55" stroke-width="2"/>'
    )
    t, _ = INTER.text(label, x + groesse * 0.8, y + h / 2 + groesse * 0.36, groesse,
                      ALARM_TINTE if gefuellt else farbe, 650, sperrung=0.06)
    return bg + t, w


# ---------------------------------------------------------------------------
# 1  Kopf
# ---------------------------------------------------------------------------
def kopf():
    B, H = 1600, 500
    teile = [f'<rect width="{B}" height="{H}" rx="32" fill="{GRUND}"/>']
    teile.append(logo(250, 250, 300))
    x0 = 464
    cool, bc = GROTESK.text("Cool", x0, 250, 168, MARKE, 650, sperrung=-0.015)
    guard, _ = GROTESK.text("Guard", x0 + bc - 0.015 * 168, 250, 168, TEXT, 650, sperrung=-0.015)
    teile += [cool, guard]
    teile.append(INTER.text("Temperatur im Blick: auf dem Wio, im Browser und auf dem Handy.",
                            x0 + 6, 324, 36, LEISE, 400)[0])
    x = x0 + 4
    for label in ("Wio Terminal", "DS18B20", "MQTT · akenza", "Android 16"):
        t, w = INTER.text(label, 0, 0, 24, TEXT, 500)
        teile.append(flaeche(x, 370, w + 44, 52, r=26))
        teile.append(INTER.text(label, x + 22, 405, 24, TEXT, 500)[0])
        x += w + 44 + 14
    teile.append(INTER.text("PCLS · ZHAW · HS26", B - 64, 72, 22, OFFLINE, 600, anker="end", sperrung=0.08)[0])
    return svg(B, H, "CoolGuard – Temperatur im Blick: auf dem Wio, im Browser und auf dem Handy.", "\n".join(teile), rand=0)


# ---------------------------------------------------------------------------
# 2  Zustände
# ---------------------------------------------------------------------------
GRENZ = 8.0
SKALA = (-10.0, 30.0)


def skala(x, y, b, wert, farbe, alarm=False):
    h = 14
    def px(v):
        return x + (v - SKALA[0]) / (SKALA[1] - SKALA[0]) * b
    teile = [f'<rect x="{x}" y="{y}" width="{b}" height="{h}" rx="7" fill="{ALARM_RAND if alarm else RASTER}"/>']
    if not alarm:
        teile.append(f'<rect x="{px(GRENZ - 2):.1f}" y="{y}" width="{px(GRENZ) - px(GRENZ - 2):.1f}" height="{h}" fill="{WARNUNG}" fill-opacity=".22"/>')
        teile.append(f'<rect x="{px(GRENZ):.1f}" y="{y}" width="{x + b - px(GRENZ) - 7:.1f}" height="{h}" fill="{ALARM}" fill-opacity=".16"/>')
    if wert is not None:
        teile.append(f'<rect x="{x}" y="{y}" width="{px(wert) - x:.1f}" height="{h}" rx="7" fill="{farbe}"/>')
    teile.append(f'<rect x="{px(GRENZ) - 1.5:.1f}" y="{y - 8}" width="3" height="{h + 16}" rx="1.5" fill="{TEXT}" fill-opacity=".8"/>')
    return "".join(teile)


def zustaende():
    B, H = 1600, 400
    karten = [
        ("OK", MARKE, False, 4.2, "unter dem Grenzwert", "Senden alle 10 Sekunden"),
        ("ZU WARM", WARNUNG, False, 8.6, "über dem Grenzwert", "Alarm nach 60 Sekunden"),
        ("ALARM", ALARM, True, 9.3, "seit 60 s zu warm", "Buzzer und Handy-Wecker"),
        ("OFFLINE", OFFLINE, False, None, "keine Daten", "Meldung nach 5 Minuten"),
    ]
    lucke = 24
    kb = (B - 3 * lucke) / 4
    teile = []
    for i, (label, farbe, alarm, wert, zeile1, zeile2) in enumerate(karten):
        x = i * (kb + lucke)
        teile.append(flaeche(x + 1, 1, kb - 2, H - 2, r=24,
                             fill=ALARM_BG if alarm else FLAECHE,
                             rand=ALARM if alarm else LINIE))
        teile.append(pille(x + 32, 32, label, farbe, gefuellt=alarm)[0])
        ziffer = TEXT if wert is not None else OFFLINE
        if alarm:
            ziffer = ALARM_TEXT
        zahl = f"{wert:.1f} °C" if wert is not None else "– – °C"
        teile.append(GROTESK.text(zahl, x + 30, 190, 96, ziffer, 600, sperrung=-0.02)[0])
        teile.append(skala(x + 32, 236, kb - 64, wert, farbe, alarm))
        teile.append(INTER.text(zeile1, x + 32, 316, 26, ALARM_TEXT if alarm else TEXT, 600)[0])
        teile.append(INTER.text(zeile2, x + 32, 354, 22, "#E6C9C5" if alarm else LEISE, 400)[0])
    return svg(B, H, "Vier Zustände: OK, zu warm, Alarm, offline. Grenzwert 8.0 °C.", "\n".join(teile))


# ---------------------------------------------------------------------------
# 3  Systembild
# ---------------------------------------------------------------------------
def icon(art, x, y, farbe=MARKE):
    """Strich-Icons 48 x 48, linke obere Ecke x/y."""
    st = f'fill="none" stroke="{farbe}" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"'
    g = f'<g transform="translate({x} {y})" {st}>'
    if art == "sensor":
        g += '<path d="M20 6a6 6 0 0 1 12 0v22a10 10 0 1 1-12 0z"/><path d="M26 18v16"/><circle cx="26" cy="36" r="3" fill="' + farbe + '"/>'
    elif art == "wio":
        g += '<rect x="4" y="8" width="40" height="30" rx="5"/><path d="M11 30l7-8 6 5 9-11"/><path d="M16 44h16"/>'
    elif art == "wolke":
        g += '<path d="M14 38h22a9 9 0 0 0 0-18 12 12 0 0 0-23-2A10 10 0 0 0 14 38z"/>'
    elif art == "browser":
        g += '<rect x="4" y="8" width="40" height="32" rx="5"/><path d="M4 17h40"/><path d="M12 32l7-7 5 4 9-9"/>'
    elif art == "handy":
        g += '<rect x="12" y="3" width="24" height="42" rx="5"/><path d="M21 38h6"/><path d="M24 14v8M24 27v1"/>'
    return g + "</g>"


def knoten(x, y, b, h, art, titel, zeile1, zeile2=None, farbe=MARKE):
    teile = [flaeche(x, y, b, h, r=22), icon(art, x + 28, y + 28, farbe)]
    teile.append(GROTESK.text(titel, x + 28, y + 118, 34, TEXT, 600)[0])
    teile.append(INTER.text(zeile1, x + 28, y + 156, 24, LEISE, 400)[0])
    if zeile2:
        teile.append(INTER.text(zeile2, x + 28, y + 187, 24, LEISE, 400)[0])
    return "".join(teile)


def pfeil(x1, y1, x2, y2, farbe=MARKE, gestrichelt=False):
    dash = ' stroke-dasharray="8 9"' if gestrichelt else ""
    linie = f'<path d="M{x1} {y1}L{x2} {y2}" stroke="{farbe}" stroke-width="3"{dash} fill="none" stroke-linecap="round"/>'
    import math
    w = math.atan2(y2 - y1, x2 - x1)
    a = 13
    p1 = (x2 - a * math.cos(w - 0.5), y2 - a * math.sin(w - 0.5))
    p2 = (x2 - a * math.cos(w + 0.5), y2 - a * math.sin(w + 0.5))
    spitze = f'<path d="M{p1[0]:.1f} {p1[1]:.1f}L{x2} {y2}L{p2[0]:.1f} {p2[1]:.1f}" stroke="{farbe}" stroke-width="3" fill="none" stroke-linecap="round" stroke-linejoin="round"/>'
    return linie + spitze


def system():
    B, H = 1600, 560
    kh = 210
    teile = []
    # Spalten
    b1, b2, b3, b4 = 250, 270, 290, 360
    s1, s2, s3, s4 = 0, 250 + 120, 250 + 120 + 270 + 160, 1600 - 360
    ym = (H - 60 - kh) / 2
    teile.append(knoten(s1, ym, b1, kh, "sensor", "DS18B20", "Fühler in der", "Kühlbox"))
    teile.append(knoten(s2, ym, b2, kh, "wio", "Wio Terminal", "misst, zeigt an,", "piept bei Alarm"))
    teile.append(knoten(s3, ym, b3, kh, "wolke", "akenza", "MQTT-Broker,", "Verlauf, E-Mail/SMS"))
    teile.append(knoten(s4, 0, b4, kh, "browser", "Browser", "akenza-Dashboard mit", "Verlauf und Grenzwert"))
    teile.append(knoten(s4, H - 60 - kh, b4, kh, "handy", "Android-App", "Live-Wert, Verlauf,", "Vollbild-Wecker"))

    mitte = ym + kh / 2
    app = H - 60 - kh / 2
    a_r = s3 + b3 + 16       # rechter Rand akenza
    z_l = s4 - 16            # linker Rand Browser/App
    # Messwerte
    teile.append(pfeil(s1 + b1 + 16, mitte, s2 - 16, mitte))
    teile.append(pfeil(s2 + b2 + 16, mitte - 12, s3 - 16, mitte - 12))
    teile.append(pfeil(a_r, mitte - 30, z_l, kh / 2 + 10))
    teile.append(pfeil(a_r, mitte + 4, z_l, app - 20))
    # Grenzwert zurück (parallel versetzt)
    teile.append(pfeil(s3 - 16, mitte + 14, s2 + b2 + 16, mitte + 14, WARNUNG, True))
    teile.append(pfeil(z_l, app + 6, a_r, mitte + 30, WARNUNG, True))

    teile.append(INTER.text("OneWire", (s1 + b1 + s2) / 2, mitte - 18, 21, LEISE, 500, anker="middle")[0])
    teile.append(INTER.text("WLAN · MQTT", (s2 + b2 + s3) / 2, mitte - 30, 21, LEISE, 500, anker="middle")[0])

    # Legende
    ly = H - 8
    teile.append(pfeil(0, ly - 7, 52, ly - 7))
    teile.append(INTER.text("Messwert, Alarm (JSON alle 10 s)", 70, ly, 23, LEISE, 400)[0])
    teile.append(pfeil(470, ly - 7, 522, ly - 7, WARNUNG, True))
    teile.append(INTER.text("Grenzwert zurück an den Wio (Downlink, Branch test/wio-downlink-sd)", 540, ly, 23, LEISE, 400)[0])
    return svg(B, H, "Systembild: DS18B20 → Wio Terminal → akenza → Browser und Android-App", "\n".join(teile))


# ---------------------------------------------------------------------------
# 4  Farben und Schrift
# ---------------------------------------------------------------------------
def stil():
    B, H = 1600, 470
    farben = [("Grund", GRUND), ("Fläche", FLAECHE), ("OK, Marke", MARKE),
              ("Warnung", WARNUNG), ("Alarm", ALARM), ("Offline", OFFLINE)]
    lucke = 24
    fb = (B - 5 * lucke) / 6
    teile = []
    for i, (name, wert) in enumerate(farben):
        x = i * (fb + lucke)
        rand = LINIE if wert in (GRUND, FLAECHE) else wert
        teile.append(f'<rect x="{x + 1:.1f}" y="1" width="{fb - 2:.1f}" height="120" rx="18" fill="{wert}" stroke="{rand}" stroke-width="2"/>')
        teile.append(INTER.text(name, x + 2, 168, 26, TEXT, 600)[0])
        teile.append(INTER.text(wert, x + 2, 204, 22, LEISE, 400)[0])
    kb = (B - lucke) / 2
    teile.append(flaeche(1, 260, kb - 2, 200, r=24))
    t, b = GROTESK.text("4.2 °C", 36, 392, 104, TEXT, 600, sperrung=-0.02)
    teile.append(t)
    teile.append(INTER.text("Space Grotesk", 36 + b + 32, 360, 26, TEXT, 600)[0])
    teile.append(INTER.text("Zahlen und Titel", 36 + b + 32, 394, 24, LEISE, 400)[0])
    x2 = kb + lucke
    teile.append(flaeche(x2 + 1, 260, kb - 2, 200, r=24))
    t, b = INTER.text("Grenzwert", x2 + 36, 382, 64, TEXT, 600, sperrung=-0.01)
    teile.append(t)
    teile.append(INTER.text("Inter", x2 + 36 + b + 32, 360, 26, TEXT, 600)[0])
    teile.append(INTER.text("Text und Beschriftung", x2 + 36 + b + 32, 394, 24, LEISE, 400)[0])
    return svg(B, H, "Farben: Grund #0E1116, Fläche #161B22, OK #38BDF8, Warnung #F2B33D, Alarm #FF6B5B, Offline #5B6875. Schriften: Space Grotesk und Inter.", "\n".join(teile))


def symbol():
    return svg(256, 256, "CoolGuard App-Symbol", logo(128, 128, 256), rand=0)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, f in [("kopf", kopf), ("zustaende", zustaende), ("system", system),
                    ("stil", stil), ("symbol", symbol)]:
        (OUT / f"{name}.svg").write_text(f(), encoding="utf-8")
        print("geschrieben:", OUT / f"{name}.svg")
