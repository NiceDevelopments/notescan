"""
Quer oder auf dem Kopf liegende Fotos aufrichten (29.12.2026).

Die Kamera merkt sich die Lage des Handys; hält man es flach über das Blatt, stimmt sie oft nicht, und beim Verschicken geht sie leicht
verloren. Dann stehen die Notenlinien senkrecht, und homr findet gar nichts. Die Lage zeigen die fünf
gleich weit entfernten Notenlinien und die Notenschlüssel am Zeilenanfang. Im Zweifel bleibt das Foto, wie es ist.
"""
import os
import sys

import numpy as np

MASS = 8          # Bildpunkte je Linienabstand (wie tools/make_lage_templates.py)
SEITE = 1600      # Suchbild
GENUG = 60        # so oft müssen fünf gleich weit entfernte Linien untereinander liegen
GENUG_BLASS = 25  # dasselbe in den Streifen eines unscharfen Fotos
KLAR = 0.75       # so ähnlich muss ein Schlüssel wenigstens sein, damit gedreht wird
SICHER = 0.08     # so viel ähnlicher müssen die Schlüssel auf dem Kopf sein (aufrechte Blätter: höchstens 0,05)
_vorlagen = {}


def _laden():
    if not _vorlagen:
        with np.load(os.path.join(os.path.dirname(__file__), "vomblatt_lage.npz")) as d:
            _vorlagen.update({k: d[k].astype(np.float32) for k in d.files})
    return _vorlagen


def striche(ink):
    """Bildpunkte auf langen, etwa waagrechten Strichen"""
    import cv2

    li = np.zeros_like(ink)
    for d in range(-4, 5, 2):
        k = np.zeros((9, 61), np.uint8)
        cv2.line(k, (0, 4 - d), (60, 4 + d), 1, 1)
        li = np.maximum(li, cv2.morphologyEx(ink, cv2.MORPH_OPEN, k))
    return li


def blasse(g):
    """Dunkle Zeilen in schmalen Hochkantstreifen: Über 40 Bildpunkte gemittelt treten auch verwaschene Linien hervor"""
    import cv2

    k = cv2.resize(g, (max(8, g.shape[1] // 40), g.shape[0]), interpolation=cv2.INTER_AREA).astype(np.float32)
    fein = cv2.GaussianBlur(k, (1, 7), 0, sigmaY=1.2)
    return (fein < cv2.GaussianBlur(k, (1, 31), 0, sigmaY=4.5) - 1.0).astype(np.uint8)


def systeme(li, schritt=4):
    """(wie oft fünf Linien in gleichem Abstand untereinander liegen, die ein bis zwei häufigsten Abstände); gezählt in jeder [schritt]. Spalte"""
    b = li[:, ::schritt] > 0
    x, y = np.nonzero((b[1:] & ~b[:-1]).T)
    if len(x) < 5:
        return 0, []
    d = np.stack([y[k + 1:len(y) - 3 + k] - y[k:len(y) - 4 + k] for k in range(4)])
    gut = (x[4:] == x[:-4]) & (d.min(0) >= 4) & (d.max(0) <= 45) & (d.max(0) - d.min(0) <= np.maximum(2, 0.2 * d.mean(0)))
    n = int(gut.sum())
    if not n:
        return 0, []
    ab = d[:, gut].mean(0)
    z = np.bincount(np.round(ab).astype(int), minlength=48)
    aus = []
    while len(aus) < 2 and (not aus or z.max() >= max(GENUG_BLASS, 0.05 * n)):   # der zweite: gestreifter Tisch neben dem Blatt
        i = int(z.argmax())
        aus.append(float(ab[np.abs(ab - i) <= 1.5].mean()))
        z[max(0, i - 2):i + 3] = 0
    return n, aus


def schluessel(g, ls):
    """Ähnlichkeit der gefundenen Schlüssel: (aufrecht, auf dem Kopf), je absteigend"""
    import cv2

    z = MASS / ls
    s = 255.0 - cv2.resize(g, None, fx=z, fy=z, interpolation=cv2.INTER_AREA if z < 1 else cv2.INTER_LINEAR).astype(np.float32)
    s = cv2.GaussianBlur(s, (0, 0), 0.8)
    aus = []
    for bild in (s, s[::-1, ::-1]):
        breit = 0.65 if bild.shape[1] > 1.1 * bild.shape[0] else 0.4   # Querformat: links steht vielleicht nur Text, die Noten beginnen in der Mitte
        bild = np.ascontiguousarray(bild[:, :int(bild.shape[1] * breit)])
        m, q2 = (cv2.boxFilter(b, -1, (3 * MASS, 7 * MASS)) for b in (bild, bild * bild))
        glatt = q2 - m * m < 15 ** 2   # auf leerem Papier ist die Ähnlichkeit Zufall
        funde = []
        for v in _laden().values():
            if v.shape[0] >= bild.shape[0] or v.shape[1] >= bild.shape[1]:
                continue
            r = cv2.matchTemplate(bild, cv2.GaussianBlur(v, (0, 0), 0.8), cv2.TM_CCOEFF_NORMED)
            a, b = v.shape[0] // 2, v.shape[1] // 2
            r[glatt[a:a + r.shape[0], b:b + r.shape[1]]] = 0
            for _ in range(24):
                i = int(r.argmax()); y, x = divmod(i, r.shape[1]); q = float(r[y, x])
                if q < 0.4:
                    break
                funde.append((q, y, x))
                r[max(0, y - 4 * MASS):y + 4 * MASS, max(0, x - 3 * MASS):x + 3 * MASS] = -1
        funde.sort(reverse=True)
        gut = []
        for q, y, x in funde:
            if all(abs(y - b) > 4 * MASS or abs(x - c) > 3 * MASS for _, b, c in gut):
                gut.append((q, y, x))
        aus.append([q for q, _, _ in gut])
    return aus


def messen(bild):
    """Ähnlichkeit der Schlüssel je Lage: Vierteldrehung gegen den Uhrzeigersinn → absteigend; nur Lagen, in denen Notenlinien waagrecht liegen"""
    import cv2

    s = SEITE / max(bild.shape[:2])
    g = cv2.resize(bild, None, fx=s, fy=s, interpolation=cv2.INTER_AREA) if s < 1 else bild
    g = cv2.cvtColor(g, cv2.COLOR_BGR2GRAY) if g.ndim == 3 else g
    ink = cv2.adaptiveThreshold(g, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 25, 7)
    zahl = [systeme(striche(i)) for i in (ink, np.ascontiguousarray(ink.T))]
    genug = GENUG
    if max(n for n, _ in zahl) < GENUG:   # auf unscharfen Fotos sind die Linien nur blasse Streifen
        zahl = [systeme(blasse(b), 1) for b in (g, np.ascontiguousarray(g.T))]
        genug = GENUG_BLASS
    aus = {}
    for quer, (n, ls) in enumerate(zahl):
        if n >= max(genug, 0.05 * max(n for n, _ in zahl)):
            b = np.ascontiguousarray(np.rot90(g)) if quer else g
            for l in ls:
                for k, q in zip((quer, quer + 2), schluessel(b, l)):
                    aus[k] = max(aus.get(k, []), q, key=lambda v: sum(v[:3]))
    return aus


def drehung(bild, leer=False) -> int:
    """Um wie viele Vierteldrehungen gegen den Uhrzeigersinn das Blatt gedreht werden muss (0 = steht richtig oder unklar).
    [leer]: So, wie es liegt, fand homr keine Notenzeilen – dann genügen senkrechte Notenlinien (abgeschnittener Zeilenanfang ohne Schlüssel)."""
    lagen = {k: (q + [0.4] * 3)[:3] for k, q in messen(bild).items()}
    if not lagen:
        return 0
    if leer:
        return max((k for k in lagen if k % 2), key=lambda k: sum(lagen[k]), default=0)
    n = max(lagen, key=lambda k: sum(lagen[k]))
    if n == 0 or lagen[n][0] < KLAR:   # gestreifter Tisch, Lamellen: gleichmäßige Linien allein beweisen nichts
        return 0
    steht = lagen.get(0)
    if steht and (lagen[n][0] - steht[0] < SICHER or sum(lagen[n]) - sum(steht) < 3 * SICHER):
        return 0
    return n


def aufrichten(pfad, leer=False) -> int:
    """Dreht die Fotodatei [pfad], wenn das Blatt darauf quer oder auf dem Kopf liegt; liefert die Drehung in Grad gegen den Uhrzeigersinn."""
    import cv2

    klein = cv2.imread(pfad, cv2.IMREAD_REDUCED_GRAYSCALE_2)
    if klein is not None and max(klein.shape) < SEITE:
        klein = cv2.imread(pfad, cv2.IMREAD_GRAYSCALE)
    if klein is None:
        return 0
    n = drehung(klein, leer)
    if n:
        bild = np.ascontiguousarray(np.rot90(cv2.imread(pfad, cv2.IMREAD_COLOR), n))
        # daneben schreiben und umbenennen: Die Oberfläche zeigt das Foto vielleicht gerade
        cv2.imwrite(pfad + ".lage.jpg", bild, [cv2.IMWRITE_JPEG_QUALITY, 95])
        os.replace(pfad + ".lage.jpg", pfad)
        print(f"Blatt lag verdreht, um {90 * n}° gegen den Uhrzeigersinn aufgerichtet", file=sys.stderr)
    return 90 * n
