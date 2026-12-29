"""Vorlagen der Schlüssel am Zeilenanfang (volle Größe, auf ihren Notenlinien) für vomblatt_lage.py: Steht ein Foto auf dem Kopf?
python tools/make_lage_templates.py   (System-Python: fontTools, verovio, Pillow)   → app/src/main/python/vomblatt_lage.npz"""
import os

import cv2
import numpy as np
from make_clef_templates import grenze
from make_sign_eye import BRAVURA, LS, ROOT, VEROVIO, umriss, zeichen

ZIEL = 8                 # Bildpunkte je Linienabstand (vomblatt_lage.MASS)
OBEN, UNTEN = 1.6, 5.8   # von der obersten Linie aus, in Linienabständen

aus = {}
for art, code, linie in (("G", "E050", 3), ("F", "E062", 1), ("C", "E05C", 2)):   # linie von oben gezählt
    bilder = []
    for schrift in ("Bravura",) + VEROVIO:
        g = zeichen(BRAVURA, chr(int(code, 16)), LS * 4) if schrift == "Bravura" else umriss(schrift, code)
        if g is None:
            continue
        z = ZIEL / LS
        k = cv2.resize(g, None, fx=z, fy=z, interpolation=cv2.INTER_AREA)
        h, w = int((OBEN + UNTEN) * ZIEL), k.shape[1] + ZIEL
        b = np.zeros((h, w), np.float32)
        y0 = int(round((OBEN + linie - grenze(schrift, code)) * ZIEL)); a, e = max(0, y0), min(h, y0 + k.shape[0])
        b[a:e, ZIEL // 2:ZIEL // 2 + k.shape[1]] = k[a - y0:e - y0]
        for l in range(5):
            y = int(round((OBEN + l) * ZIEL)); b[y] = np.maximum(b[y], 200)
        bilder.append(b)
    # Mittel aller Schriften: eine Vorlage je Schlüssel genügt und kostet am Handy am wenigsten
    w = min(b.shape[1] for b in bilder)
    aus[art] = np.mean([b[:, (b.shape[1] - w) // 2:(b.shape[1] - w) // 2 + w] for b in bilder], 0).astype(np.uint8)
np.savez_compressed(os.path.join(ROOT, "app/src/main/python/vomblatt_lage.npz"), **aus)
cv2.imwrite(os.environ.get("BILD", "C:/Temp/gradletmp/lage.png"), 255 - np.concatenate([np.pad(b, ((0, 0), (0, 8))) for b in aus.values()], 1))
print({k: v.shape for k, v in aus.items()})
