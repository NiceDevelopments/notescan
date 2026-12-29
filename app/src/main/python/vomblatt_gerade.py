"""Schief fotografierte Blätter vor dem Lesen gerade drehen (28.12.2026).

Die Notenzeilen werden als waagrechte Streifen ausgeschnitten. Liegt das Blatt mehrere Grad schief, ragen am Zeilenende Noten der
Nachbarzeile hinein und das Netz verliert Töne (Messblatt m07 mit 7°: nur 54 % richtig). Gedreht wird die Fotodatei selbst, vor allem
anderen – so stimmen alle Lagen dahinter von allein."""
import sys

import cv2
import numpy as np

AB = 2.6       # Grad; darunter bleibt das Foto unberührt (bis dahin liest homr ohne Verlust)
WEIT = 14.0    # mehr als das ist kein schiefes Blatt mehr


def _tinte(bild):
    s = 1200.0 / max(bild.shape[:2])
    g = cv2.resize(bild, None, fx=s, fy=s, interpolation=cv2.INTER_AREA) if s < 1 else bild
    g = cv2.cvtColor(g, cv2.COLOR_BGR2GRAY) if g.ndim == 3 else g
    return cv2.adaptiveThreshold(g, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 25, 10), min(s, 1.0)


def neigung(bild) -> float:
    """Neigung der Notenlinien in Grad (positiv = nach rechts abfallend), 0.0 wenn unklar."""
    t, _ = _tinte(bild)
    h, w = t.shape
    n = 5
    werte = []
    for i in range(n):
        a, b = i * w // n, (i + 1) * w // n
        y, x = np.nonzero(t[:, a:b])
        if len(y) < 500:
            continue
        x = x - (b - a) / 2.0

        def guete(grad):
            z = np.bincount((y - np.tan(np.radians(grad)) * x + 80).astype(np.int32), minlength=h + 160).astype(np.float64)
            return float(np.sum(np.diff(z) ** 2))

        grob = [(guete(g), g) for g in np.arange(-WEIT, WEIT + 0.1, 0.5)]
        q, g0 = max(grob)
        q, g0 = max((guete(g), g) for g in np.arange(g0 - 0.5, g0 + 0.51, 0.1))
        mitte = float(np.median([v for v, _ in grob]))
        if q > 1.6 * mitte:   # Linien heben sich ab; bloßer Untergrund nicht
            werte.append((g0, q - mitte))
    if len(werte) < 2:
        return 0.0
    werte.sort()
    summe = np.cumsum([v for _, v in werte])
    return float(werte[int(np.searchsorted(summe, summe[-1] / 2))][0])


def drehen(bild, grad, rahmen=None):
    """Bild um [grad] gerade gedreht. Es behält seine Größe, nur wo Noten sonst abgeschnitten würden, wird es größer. Liefert (Bild, Rahmen in Anteilen)."""
    h, w = bild.shape[:2]
    c, s = abs(np.cos(np.radians(grad))), abs(np.sin(np.radians(grad)))
    gw, gh = int(w * c + h * s), int(h * c + w * s)
    M = cv2.getRotationMatrix2D((w / 2.0, h / 2.0), grad, 1.0)
    M[0, 2] += (gw - w) / 2.0; M[1, 2] += (gh - h) / 2.0
    if rahmen is None:
        t, k = _tinte(bild)
        N = M.copy(); N[:, 2] *= k
        d = cv2.warpAffine(t, N, (int(gw * k), int(gh * k)), flags=cv2.INTER_LINEAR)
        d = cv2.morphologyEx((d > 90).astype(np.uint8), cv2.MORPH_OPEN, np.ones((1, max(15, int(w * k * 0.035))), np.uint8))
        y, x = np.nonzero(d)
        l, r, o, u = (gw - w) / 2.0, (gw + w) / 2.0, (gh - h) / 2.0, (gh + h) / 2.0
        if len(x) > 200:
            xa, xb = np.percentile(x, (0.3, 99.7)) / k; ya, yb = np.percentile(y, (0.3, 99.7)) / k
            l, r = min(l, xa - 0.07 * w), max(r, xb + 0.04 * w); o, u = min(o, ya - 0.06 * h), max(u, yb + 0.05 * h)
        rahmen = max(0.0, l / gw), min(1.0, r / gw), max(0.0, o / gh), min(1.0, u / gh)
    l, r, o, u = int(rahmen[0] * gw), int(rahmen[1] * gw), int(rahmen[2] * gh), int(rahmen[3] * gh)
    M[0, 2] -= l; M[1, 2] -= o
    rand = np.concatenate([bild[0], bild[-1], bild[:, 0], bild[:, -1]])
    farbe = np.median(rand.reshape(len(rand), -1), axis=0)
    out = cv2.warpAffine(bild, M, (r - l, u - o), flags=cv2.INTER_CUBIC, borderMode=cv2.BORDER_CONSTANT, borderValue=tuple(float(v) for v in farbe))
    return out, rahmen


def richten(pfad, original="") -> float:
    """Dreht die Fotodatei [pfad] und die Fassung in voller Auflösung [original] gerade; liefert die Drehung in Grad (0.0 = nichts getan)."""
    bild = cv2.imread(pfad, cv2.IMREAD_COLOR)
    if bild is None:
        return 0.0
    grad = neigung(bild)
    if not AB <= abs(grad) < WEIT - 0.5:
        return 0.0
    neu, rahmen = drehen(bild, grad)
    voll = cv2.imread(original, cv2.IMREAD_COLOR) if original else None
    cv2.imwrite(pfad, neu, [cv2.IMWRITE_JPEG_QUALITY, 94])
    if voll is not None:
        cv2.imwrite(original + ".jpg", drehen(voll, grad, rahmen)[0], [cv2.IMWRITE_JPEG_QUALITY, 94])
        import os

        os.replace(original + ".jpg", original)
    print(f"Blatt {grad:.1f}° schief, gerade gedreht", file=sys.stderr)
    return grad
