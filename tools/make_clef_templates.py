"""Vorlagen kleiner Schlüssel (Wechsel in der Zeile) für vomblatt_schluessel.py: fünf Notenschriften, auf ihren Notenlinien gesetzt.
python tools/make_clef_templates.py   (fontTools, verovio, Pillow)   → app/src/main/python/vomblatt_schluessel.npz"""
import os
import re

import cv2
import numpy as np
from make_sign_eye import BRAVURA, LS, ROOT, VEROVIO, _font, umriss, zeichen

ZIEL = 12          # Bildpunkte je Linienabstand in der Vorlage
OBEN, UNTEN = 1.6, 5.6   # von der obersten Linie aus, in Linienabständen


def grenze(schrift, code):
    """obere Kante über der Grundlinie, in Linienabständen"""
    import verovio
    from fontTools.pens.boundsPen import BoundsPen
    from fontTools.svgLib.path import parse_path
    if schrift == "Bravura":
        return -_font(BRAVURA, LS * 4).getbbox(chr(int(code, 16)), anchor="ls")[1] / LS
    m = re.search(r' d="([^"]+)"', open(f"{os.path.dirname(verovio.__file__)}/data/{schrift}/{code}.xml").read())
    p = BoundsPen(None); parse_path(m.group(1), p)
    return p.bounds[3] / 250


def bauen():
    aus = {}
    for art, code, linie in (("G2", "E050", 3), ("F4", "E062", 1), ("C3", "E05C", 2)):   # linie von oben gezählt
        bilder = []
        for schrift in ("Bravura",) + VEROVIO:
            g = zeichen(BRAVURA, chr(int(code, 16)), LS * 4) if schrift == "Bravura" else umriss(schrift, code)
            if g is None:
                continue
            for mass in (0.66, 0.78):
                z = mass * ZIEL / LS
                k = cv2.resize(g, None, fx=z, fy=z, interpolation=cv2.INTER_AREA)
                oben = linie - grenze(schrift, code) * mass   # Lage der Oberkante unter der obersten Linie
                h, w = int((OBEN + UNTEN) * ZIEL), k.shape[1] + ZIEL // 2
                b = np.zeros((h, w), np.uint8)
                y0 = int(round((OBEN + oben) * ZIEL)); a, e = max(0, y0), min(h, y0 + k.shape[0])
                b[a:e, ZIEL // 4:ZIEL // 4 + k.shape[1]] = k[a - y0:e - y0]
                for l in range(5):
                    y = int(round((OBEN + l) * ZIEL)); b[y:y + 1, :] = np.maximum(b[y:y + 1, :], 200)
                bilder.append(b)
        for i, b in enumerate(bilder):
            aus[f"{art}_{i}"] = b
    np.savez_compressed(os.path.join(ROOT, "app/src/main/python/vomblatt_schluessel.npz"), **aus)
    cv2.imwrite(os.environ.get("BILD", "C:/Temp/gradletmp/schl.png"), 255 - np.concatenate([np.pad(b, ((0, 0), (0, 8))) for b in aus.values()], 1))
    print(len(aus))


if __name__ == "__main__":
    bauen()
