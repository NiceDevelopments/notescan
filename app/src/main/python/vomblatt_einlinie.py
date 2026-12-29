"""Schlagzeug auf einer einzigen Linie (Triangel, Becken, Rhythmusübungen; 28.12.2026).

homr kennt nur Systeme aus fünf Linien und findet auf solchen Blättern nichts. Hier wird die einzelne Linie gesucht – lang, allein, mit Köpfen
genau auf ihr und Taktstrichen quer hindurch – und bekommt nur für das Lesen die vier fehlenden Linien dazu. Das Foto bleibt, wie es ist."""
import sys

import cv2
import numpy as np

gefunden = []      # [(xs, ys, Linienabstand)] der laufenden Seite, im Arbeitsbild


def _linien(tinte):
    """lange waagrechte Linien: [(x0, x1, y je Spalte)]"""
    b = tinte.shape[1]
    lang = cv2.morphologyEx(cv2.dilate(tinte, np.ones((3, 1), np.uint8)), cv2.MORPH_OPEN, np.ones((1, max(20, b // 30)), np.uint8))
    lang = cv2.bitwise_and(cv2.dilate(lang, np.ones((1, 9), np.uint8)), cv2.dilate(tinte, np.ones((3, 9), np.uint8)))
    # Köpfe und Balken sind dick: Reste, die höher sind als eine Linie, zählen nicht zur Linie
    n, bild, st, _ = cv2.connectedComponentsWithStats(lang, connectivity=8)
    out = []
    for i in range(1, n):
        x, y, w, h, _ = st[i]
        if w < 0.2 * b or h > 0.06 * b:
            continue
        teil = bild[y:y + h, x:x + w] == i
        dicke = teil.sum(axis=0)
        mitte = (teil * np.arange(h)[:, None]).sum(axis=0) / np.maximum(dicke, 1)
        duenn = (dicke > 0) & (dicke <= max(6, b // 250))
        if duenn.mean() < 0.35:
            continue
        xs = np.flatnonzero(duenn)
        for _ in range(3):         # Ausreißer (Hälse, Balken) fallen heraus
            p = np.polyfit(xs, mitte[xs], 3)
            gut = np.abs(np.polyval(p, xs) - mitte[xs]) < 2.0
            if gut.all() or gut.sum() < 0.2 * w:
                break
            xs = xs[gut]
        out.append((x, x + w, y + np.polyval(p, np.arange(w)), float(np.median(dicke[duenn]))))
    return out


def _allein(linien, b):
    """Linien ohne Nachbarn im Abstand von Notenlinien"""
    out = []
    for z in linien:
        x0, x1, y = z[0], z[1], float(np.median(z[2]))
        if not any(q is not z and min(q[1], x1) - max(q[0], x0) > 0.3 * (x1 - x0) and abs(float(np.median(q[2])) - y) < 0.03 * b for q in linien):
            out.append(z)
    return out


def _gewoehnlich(grau):
    """Schneller Blick auf das halbe Bild: lauter Linien mit Nachbarn – dann erübrigt sich alles Weitere"""
    klein = cv2.resize(grau, None, fx=0.5, fy=0.5, interpolation=cv2.INTER_AREA)
    papier = cv2.resize(cv2.morphologyEx(cv2.resize(klein, None, fx=0.25, fy=0.25, interpolation=cv2.INTER_AREA), cv2.MORPH_CLOSE, np.ones((7, 7), np.uint8)),
                        (klein.shape[1], klein.shape[0]), interpolation=cv2.INTER_LINEAR)
    linien = _linien((klein.astype(np.uint16) * 100 < papier.astype(np.uint16) * 84).astype(np.uint8))
    return len(linien) >= 5 and len(_allein(linien, klein.shape[1])) < 0.4 * len(linien)


def ergaenzen(bild):
    """[bild] mit vier Hilfslinien je gefundener Einzellinie; dasselbe Objekt, wenn es keine gibt"""
    gefunden.clear()
    grau = bild if bild.ndim == 2 else cv2.cvtColor(bild, cv2.COLOR_BGR2GRAY)
    H, B = grau.shape
    if _gewoehnlich(grau):
        return bild
    from vomblatt_schaerfe import _weiss

    hell = _weiss(grau)
    tinte = (hell < 0.6).astype(np.uint8)
    linien = _linien((hell < 0.75).astype(np.uint8))
    if not linien or len(linien) > 40:      # fünf Linien je Zeile: ein gewöhnliches Blatt
        return bild
    allein = _allein(linien, B)
    if len(allein) < 0.6 * len(linien):
        return bild
    # Köpfe: gefüllte Flecken, deren Mitte auf der Linie liegt
    abstand = cv2.distanceTransform(tinte, cv2.DIST_L2, 3)
    zeilen = []
    for x0, x1, ys, dick in allein:
        spur = np.array([abstand[max(0, int(y) - 2):int(y) + 3, x0 + i].max(initial=0) for i, y in enumerate(ys)])
        gipfel = [i for i in range(2, len(spur) - 2) if spur[i] > 1.8 * dick / 2 + 1.5 and spur[i] >= spur[max(0, i - 12):i + 13].max()]
        einzeln = [i for k, i in enumerate(gipfel) if not k or i - gipfel[k - 1] > 6]
        if len(einzeln) >= 4:
            zeilen.append((x0, x1, ys, dick, float(np.median(spur[einzeln]))))
    if not zeilen:
        return bild
    ls = 2.0 * float(np.median([z[4] for z in zeilen])) / 0.80      # der Kreis im schrägen Notenkopf misst rund vier Fünftel des Linienabstands
    if not 0.004 * B < ls < 0.02 * B:
        return bild
    # Läuft im Abstand einer Notenlinie durchgehend etwas Dunkles mit, ist es doch ein gewöhnliches System, dessen Linien nur zu blass waren
    for x0, x1, ys, _, _ in zeilen:
        xs = np.arange(x0, x1)
        for d in range(int(0.5 * ls), int(1.7 * ls) + 1):
            for y in (ys - d, ys + d):
                if float(np.median(hell[np.clip(np.round(y).astype(int), 0, H - 1), xs])) < 0.93:
                    return bild
    out = bild.copy()
    for x0, x1, ys, dick, _ in zeilen:
        # Taktstriche: gerade Striche, die gleich weit über und unter die Linie reichen und keinen Kopf tragen
        frei = [i for i in range(len(ys)) if tinte[max(0, int(ys[i] - 0.5 * ls)), x0 + i] == 0 and tinte[min(H - 1, int(ys[i] + 0.5 * ls)), x0 + i] == 0]
        ton = int(np.median([grau[min(H - 1, max(0, int(round(ys[i])))), x0 + i] for i in frei])) if frei else 90
        breiter = cv2.dilate(tinte[:, x0:x1], np.ones((1, 3), np.uint8))
        for i in range(int(3.5 * ls), len(ys)):      # davor steht der Schlüssel, ebenfalls zwei Striche
            x, y = x0 + i, ys[i]
            o, u = breiter[max(0, int(y - 0.7 * ls)):int(y - 0.25 * ls), i], breiter[int(y + 0.25 * ls):int(y + 0.7 * ls), i]
            if not tinte[int(y - 0.5 * ls), x] or not o.size or not u.size or o.mean() < 0.9 or u.mean() < 0.9:
                continue
            a, e = int(max(0, x - 0.55 * ls)), int(x + 0.55 * ls)
            breit = tinte[int(y - 0.6 * ls):int(y - 0.3 * ls), a:e + 1].mean(), tinte[int(y + 0.3 * ls):int(y + 0.6 * ls), a:e + 1].mean()
            if max(breit) > 0.45:
                continue
            wert = grau[int(y - 0.7 * ls):int(y - 0.3 * ls), x].mean()
            out[max(0, int(round(y - 2 * ls))):int(round(y + 2 * ls)) + 1, x] = np.minimum(
                out[max(0, int(round(y - 2 * ls))):int(round(y + 2 * ls)) + 1, x], int(wert))
        for k in (-2, -1, 1, 2):
            d = max(1, int(round(dick - 1.5)))
            for i, y in enumerate(ys):
                q = int(round(y + k * ls - (d - 1) / 2))
                if 0 <= q < H - d:
                    out[q:q + d, x0 + i] = np.minimum(out[q:q + d, x0 + i], ton)
        gefunden.append((np.arange(x0, x1), ys, ls))
    print(f"Einzelne Schlagzeuglinien: {len(gefunden)}, Linienabstand {ls:.1f}", file=sys.stderr)
    return out


def ist_eine(x, y):
    """Liegt die Mittellinie eines Systems auf einer ergänzten Einzellinie?"""
    return any(xs[0] - 2 * ls <= x <= xs[-1] + 2 * ls and abs(float(np.interp(x, xs, ys)) - y) < 0.6 * ls for xs, ys, ls in gefunden)
