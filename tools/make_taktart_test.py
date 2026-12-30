"""Prüfblätter für Taktarten (Rückmeldung aus dem Musiker-Board, 30.12.2026: Adagio in 3/4 wurde als 8/4 gelesen).
make_taktart_test.py setzen <ordner>   k_<zähler>_<nenner>_<schrift>.musicxml/.svg/.html; danach mit Chrome headless als .png aufnehmen (2100x2970)
make_taktart_test.py fotos <ordner>    je Blatt _f, _u, _k, _d wie make_messblatt.py
Die Musik kommt aus make_messblatt.stueck, nur die Taktart ist vorgegeben."""
import glob
import os
import sys

import make_messblatt as mb

PLAN = [(3, 4, f) for f in mb.FONTS] + [(8, 4, "Bravura"), (8, 4, "Leland"), (3, 8, "Leipzig"), (6, 8, "Bravura"), (4, 4, "Leland"), (2, 4, "Gootville")]


def setzen(ziel):
    import random

    import verovio
    os.makedirs(ziel, exist_ok=True)
    for i, (z, n, font) in enumerate(PLAN):
        class Vorgabe(random.Random):
            def choice(self, q):
                return (z, n) if isinstance(q[0], tuple) and q[0] == (4, 4) else super().choice(q)
        alt, random.Random = random.Random, Vorgabe
        try:
            xml = mb.stueck("leicht" if z == 8 else "mittel", 500 + i)
        finally:
            random.Random = alt
        name = f"k_{z}_{n}_{font}"
        open(f"{ziel}/{name}.musicxml", "w", encoding="utf-8").write(xml)
        tk = verovio.toolkit()
        tk.setOptions({"pageWidth": 2100, "pageHeight": 9000, "scale": 50, "adjustPageHeight": True, "header": "none", "footer": "none", "breaks": "encoded", "spacingSystem": 8,
                       "spacingStaff": 10, "font": font, "smuflTextFont": "embedded"})
        tk.loadData(xml)
        open(f"{ziel}/{name}.svg", "w", encoding="utf-8").write(tk.renderToSVG(1))
        open(f"{ziel}/{name}.html", "w", encoding="utf-8").write(
            f'<meta charset="utf-8"><body style="margin:0;width:2100px;height:2970px;background:#fff"><h1 style="position:absolute;top:70px;width:2100px;text-align:center;font:60px Georgia">Adagio {i + 1}</h1>'
            f'<img src="{name}.svg" style="position:absolute;left:150px;top:240px;width:1800px;max-height:2640px;object-fit:contain;object-position:top"></body>')


if __name__ == "__main__":
    if sys.argv[1] == "setzen":
        setzen(sys.argv[2])
    else:
        import cv2
        for i, f in enumerate(sorted(glob.glob(sys.argv[2] + "/k_*.png"))):
            for k, art in enumerate("fukd"):
                cv2.imwrite(f"{f[:-4]}_{art}.jpg", mb.foto(f, art, 10 * i + k), [cv2.IMWRITE_JPEG_QUALITY, 88])
