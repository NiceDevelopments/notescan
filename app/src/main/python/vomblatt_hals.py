"""
Hälse und Balken an einem Notenkopf nachmessen: Welche Hälse hat er (nach oben, nach unten, beide), und wie viele Balken oder Fähnchen
sitzen am freien Ende? Das ist gedruckt und zählbar – homr schätzt den Notenwert aus dem Gesamtbild und verzählt sich bei dichten Figuren.
"""
import numpy as np


def spitze(feld, l, auf):
    """(x, y) am freien Ende des Halses oder None"""
    b = feld.blatt
    if not hasattr(feld, "spitzen"):
        feld.spitzen = {}
    k = (l.x, l.y, auf)
    if k not in feld.spitzen:
        feld.spitzen[k] = _hals(b.ink, l, b.ls, b.lsx, auf)
    return feld.spitzen[k]


def verbunden(feld, p, q):
    """Läuft zwischen zwei Halsenden ein Balken durch?"""
    b = feld.blatt
    if p is None or q is None or not 0.7 * b.ls < abs(p[0] - q[0]) < 9 * b.ls or abs(p[1] - q[1]) > 0.7 * abs(p[0] - q[0]) + 0.5 * b.ls:
        return False
    t = np.linspace(0.1, 0.9, 25)
    xs, ys = np.rint(p[0] + t * (q[0] - p[0])).astype(int), p[1] + t * (q[1] - p[1])
    hoch = b.ink.shape[0]
    dick = max(2, int(round(0.27 * b.ls))) + 1
    # je Stelle ein Strich, dicker als eine Notenlinie, höchstens einen halben Linienabstand neben der Verbindung der Enden
    da = 0
    for x, y in zip(xs, ys):
        sp = b.ink[max(0, int(y - 0.6 * b.ls)):min(hoch, int(y + 0.6 * b.ls) + 1), x] > 0
        lauf = best = 0
        for v in sp:
            lauf = lauf + 1 if v else 0
            best = max(best, lauf)
        da += best >= dick
    return da >= 22


def haelse(feld, l, andere=(), masse=None):
    """
    {"auf": n, "ab": n} mit der Zahl der Balken/Fähnchen am Ende jedes Halses, der an diesem Kopf hängt; None = Hals da, Zahl unsicher.
    [masse]: Schwärze je Bildpunkt (0 … 1). Auf kleinen, weichen Bildern ist eine Notenlinie so breit wie ein halber Balken, aber viel blasser.
    [andere]: Lagen der übrigen Köpfe an derselben Stelle – der Hals eines Akkords läuft an ihnen vorbei und gehört allen.
    """
    b = feld.blatt
    ls, lsx, ink = b.ls, b.lsx, b.ink > 0
    out = {}
    for auf in (True, False):
        hals = spitze(feld, l, auf)
        if hals is None:
            continue
        x, ende = hals
        out["auf" if auf else "ab"] = _balken(ink, x, l.y, ende, ls, lsx, auf, masse)
    return out


def _hals(ink, l, ls, lsx, auf):
    """(x, y am freien Ende) – der Hals sitzt nach oben rechts am Kopf, nach unten links (bei Sekunden auch umgekehrt, das zählt hier nicht)"""
    hoch, breit = ink.shape
    best = None
    a, e = (0.3, 0.95) if auf else (-0.95, -0.3)
    for x in range(int(l.x + a * lsx), int(l.x + e * lsx) + 2):
        if not 2 <= x < breit - 3:
            continue
        y = int(l.y + (-0.5 if auf else 0.5) * ls)
        ende, leer, voll = y, 0, 0
        while 0 < y < hoch - 1 and leer <= 0.12 * ls:
            if ink[y, x]:
                ende, leer = y, 0; voll += 1
            else:
                leer += 1
            y += -1 if auf else 1
        lang = abs(ende - l.y)
        if lang >= 2.2 * ls and voll >= 0.9 * (lang - 0.5 * ls) and (best is None or lang > best[0] + 1):
            # wirklich ein Strich: auf halber Höhe daneben meist frei
            ys = np.arange(min(ende, int(l.y)) + int(0.3 * lang), max(ende, int(l.y)) - int(0.3 * lang))
            if len(ys) and min((ink[ys, max(0, x - int(0.35 * lsx))] > 0).mean(), (ink[ys, min(breit - 1, x + int(0.35 * lsx))] > 0).mean()) < 0.5:
                best = (lang, x, ende)
    return best and (best[1], best[2])


def _balken(ink, x, kopf, ende, ls, lsx, auf, masse=None):
    """zählt die dicken Striche neben dem Hals, vom freien Ende her; links und rechts getrennt, es gilt die größere Zahl"""
    hoch, breit = ink.shape
    richtung = 1 if auf else -1                 # vom Ende zurück zum Kopf
    weit = min(abs(ende - kopf) - 0.8 * ls, 4.2 * ls)
    if weit < 0.5 * ls:
        return None
    y0, y1 = sorted((int(ende - richtung * 0.5 * ls), int(ende + richtung * weit)))
    y0, y1 = max(0, y0), min(hoch, y1)
    zahlen = []
    for seite in (-1, 1):
        je = []
        for d in (0.4, 0.55, 0.7):
            q = int(round(x + seite * d * lsx))
            if not 0 <= q < breit:
                continue
            sp = ink[y0:y1, q]
            k = np.flatnonzero(np.diff(np.concatenate([[0], sp.astype(np.int8), [0]])))
            laeufe = [(s, e) for s, e in zip(k[::2], k[1::2])]
            if not auf:
                laeufe = [(len(sp) - e, len(sp) - s) for s, e in reversed(laeufe)]
            n, letzte = 0, None
            for s, e in laeufe:                 # vom freien Ende her; der Abstand von Balken zu Balken ist etwa ¾ Linienabstand
                dick = (e - s) / ls
                if masse is not None:
                    p, r = (s, e) if auf else (len(sp) - e, len(sp) - s)
                    dick = float(masse[max(0, y0 + p - 1):y0 + r + 1, q].sum()) / ls
                    dick = 0.0 if dick < 0.3 else dick
                if dick < 0.27:                 # Notenlinie
                    continue
                if n == 0 and s > 1.4 * ls or letzte is not None and s - letzte > 0.75 * ls:
                    break
                n += 1 if dick < 0.8 else 2 if dick < 1.45 else 3 if dick < 2.2 else 4   # eng gesetzte Balken laufen zusammen
                letzte = e
            je.append(n)
        zahlen.append(sorted(je)[len(je) // 2] if je else 0)
    return max(zahlen)
