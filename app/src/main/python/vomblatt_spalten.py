"""
Querformat-Blatt mit zwei Hälften (Liederbuch: A4 quer mit zwei A5-Spalten, ohne Falz): homr hält zwei nebeneinander stehende Notenzeilen
für eine und wirft eine Hälfte weg. Hier wird das Foto vor der Erkennung in voller Auflösung geteilt.

Getrennt wird, wo links Notenzeilen enden oder rechts welche beginnen und keine Zeile hindurchläuft – die Trennlinie darf schräg sein.
"""
import json

import numpy as np

BREIT = 1500     # Suchbild
ZEILEN = 3       # so viele Zeilenränder müssen an der Trennlinie liegen


def notenzeilen(g):
    """Notenzeilen als (x0, x1, y am Anfang, y am Ende)"""
    import cv2

    h, w = g.shape
    ink = cv2.adaptiveThreshold(g, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 25, 7)
    li = np.zeros_like(ink)
    for d in range(-3, 4):   # Notenlinien, auch leicht schräg
        k = np.zeros((7, 31), np.uint8)
        cv2.line(k, (0, 3 - d), (30, 3 + d), 1, 1)
        li = np.maximum(li, cv2.morphologyEx(ink, cv2.MORPH_OPEN, k))
    b = cv2.morphologyEx(li, cv2.MORPH_CLOSE, np.ones((9, 1), np.uint8))
    b = cv2.morphologyEx(b, cv2.MORPH_OPEN, np.ones((14, 1), np.uint8))
    b = cv2.morphologyEx(b, cv2.MORPH_CLOSE, np.ones((1, 13), np.uint8))
    n, l, st, _ = cv2.connectedComponentsWithStats(b)
    out = []
    for i in range(1, n):
        x, y, bw, bh = (int(v) for v in st[i][:4])
        if bw < 0.1 * w or bh > 0.12 * h:
            continue
        m = l[y:y + bh, x:x + bw] == i
        out.append((x, x + bw, y + float(np.nonzero(m[:, :8].any(1))[0].mean()), y + float(np.nonzero(m[:, -8:].any(1))[0].mean())))
    return out


def grenze(z, w, h):
    """Trennlinie x = p + q·(y − h/2) zwischen den Spalten, None bei einem gewöhnlichen Blatt"""
    enden = np.array([(x1, y1) for x0, x1, y0, y1 in z if 0.25 * w < x1 < 0.75 * w], float).reshape(-1, 2)
    anf = np.array([(x0, y0) for x0, x1, y0, y1 in z if 0.25 * w < x0 < 0.75 * w], float).reshape(-1, 2)
    if len(enden) + len(anf) < ZEILEN:
        return None
    a = np.array(z, float)
    bester = None
    for q in np.arange(-0.12, 0.121, 0.01):
        for p in range(int(0.25 * w), int(0.75 * w), 3):
            m = p + q * ((a[:, 2] + a[:, 3]) / 2 - h / 2)
            kreuzt = int(((a[:, 0] + 12 < m) & (m < a[:, 1] - 12)).sum())
            d = np.concatenate([p + q * (enden[:, 1] - h / 2) - enden[:, 0], anf[:, 0] - p - q * (anf[:, 1] - h / 2)])
            nah = d[(d > -4) & (d < 0.08 * w)]
            wert = len(nah) - 3 * kreuzt + min(0.1 * float(nah.min()) if len(nah) else 0.0, 2.0) - abs(q)
            if bester is None or wert > bester[0]:
                bester = (wert, p, q)
    return bester[1:] if bester[0] > ZEILEN else None


def _freier(g, z, p, q, w, h):
    """[p] im freien Raum zwischen den Spalten dorthin rücken, wo die Linie am wenigsten Druck durchschneidet (Coda-Zeichen und Zahlen ragen links über die Zeilen hinaus)"""
    import cv2

    ink = cv2.adaptiveThreshold(g, 1, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 25, 10)
    links, rechts = [], []
    for x0, x1, y0, y1 in z:
        if (x0 + x1) / 2 < p + q * ((y0 + y1) / 2 - h / 2):
            links.append(x1 - q * (y1 - h / 2))
        else:
            rechts.append(x0 - q * (y0 - h / 2))
    a = max(links) if links else p - 0.03 * w
    b = min(rechts) if rechts else p + 0.03 * w
    if b - a < 6:
        return p
    ys = np.arange(h)
    ps = np.arange(int(np.ceil(a)) + 2, int(b) - 1)
    druck = []
    for c in ps:
        x = np.round(c + q * (ys - h / 2)).astype(int)
        gut = (x >= 2) & (x < w - 2)
        druck.append(int((ink[ys[gut], x[gut] - 2] | ink[ys[gut], x[gut]] | ink[ys[gut], x[gut] + 2]).sum()))
    druck = np.array(druck)
    frei = ps[druck <= druck.min() + 0.004 * h]
    return float(frei[np.argmin(np.abs(frei - (a + b) / 2))])


def _haelften(z, p, q, w, h):
    """Welche Hälften Noten tragen; None, wenn es eher eine angeschnittene Nachbarseite ist"""
    links = [t for t in z if (t[0] + t[1]) / 2 < p + q * ((t[2] + t[3]) / 2 - h / 2)]
    rechts = [t for t in z if t not in links]
    # Notenzeilen, die am Bildrand abgeschnitten sind, gehören zur Nachbarseite (die lässt vomblatt_omr._crop_main_page weg)
    if links and np.mean([t[0] < 0.012 * w for t in links]) >= 0.5 or rechts and np.mean([t[1] > 0.988 * w for t in rechts]) >= 0.5:
        return None
    if min(len(links), len(rechts)) >= 1:
        if min(len(links), len(rechts)) < 2:   # eine einzelne „Zeile“ ist ein Rahmen oder die Spiralbindung
            return len(links) >= 2, len(rechts) >= 2
        a, b = (float(np.median([t[1] - t[0] for t in s])) for s in (links, rechts))
        if min(a, b) < 0.55 * max(a, b):
            return None
    return bool(links), bool(rechts)


def teilen(pfad, ziel_links, ziel_rechts):
    """Schreibt die beiden Hälften des Fotos; liefert {"links": hat Noten, "rechts": hat Noten} als JSON oder "" bei einem gewöhnlichen Blatt"""
    import cv2

    bild = cv2.imread(pfad)
    if bild is None:
        return ""
    H, W = bild.shape[:2]
    if W < 1.1 * H:
        return ""
    s = BREIT / W
    g = cv2.cvtColor(cv2.resize(bild, (BREIT, int(round(H * s))), interpolation=cv2.INTER_AREA), cv2.COLOR_BGR2GRAY)
    h, w = g.shape
    z = notenzeilen(g)
    pq = grenze(z, w, h) if len(z) >= ZEILEN else None
    if pq is None:
        return ""
    noten = _haelften(z, *pq, w, h)
    if noten is None or not any(noten):
        return ""
    p, q = pq
    p = _freier(g, z, p, q, w, h)
    x = np.clip(np.round((p + q * (np.arange(H) * s - h / 2)) / s), 0, W).astype(int)
    papier = np.median(bild[::16, ::16].reshape(-1, 3), axis=0).astype(np.uint8)
    for links, ziel in ((True, ziel_links), (False, ziel_rechts)):
        a, b = (0, int(x.max())) if links else (int(x.min()), W)
        teil = bild[:, a:b].copy()
        spalte = np.arange(a, b)[None]
        teil[(spalte >= x[:, None]) if links else (spalte < x[:, None])] = papier
        cv2.imwrite(ziel, teil, [cv2.IMWRITE_JPEG_QUALITY, 94])
    return json.dumps({"links": noten[0], "rechts": noten[1]})
