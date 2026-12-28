"""
Zeichen-Auge: kleine neuronale Netze, die ein einzelnes Notationszeichen ansehen und sagen, was es ist.

homr liest nur, was in seinem Vokabular steht; „Ped.“, ✽, Doppelschläge, Faulenzer, Doppelkreuze … fehlen dort oder gehen verloren.
Trainiert wird ausschließlich mit gesetzten Zeichen aus freien Notenschriften (tools/make_sign_eye.py → vomblatt_eye.npz).
[patch] muss im Trainingsskript und hier dieselbe Funktion sein – das Skript ruft sie von hier auf.
"""
import functools
import os

import numpy as np

PX = 6            # Bildpunkte je Linienabstand im Ausschnitt
ROWS, COLS = 27, 36   # 4,5 × 6 Linienabstände

# Vorzeichen vor einer Note, feiner aufgelöst: 4 × 3,25 Linienabstände, Mitte auf der Höhe des Tons
VOR = {"rows": 32, "cols": 26, "px": 8, "rand": 0.0}

# Pausen (Notenlinien schon herausgenommen) und Lautstärken wie „ppp“, „mf“, „ffff“ als ganze Gruppe
TAKT = {"rows": 26, "cols": 30, "px": 9, "rand": 0.0}   # eine Ziffer einer Taktart: 2,9 × 3,3 Linienabstände
PAUSE = {"rows": 26, "cols": 18, "px": 7, "rand": 0.25}
DYN = {"rows": 22, "cols": 46, "px": 7, "rand": 0.25}

_netze = {}


def patch(gray, l, t, r, b, lsx, lsy, rand=0.35, rows=ROWS, cols=COLS, px=PX):
    """
    Ausschnitt um den Kasten l,t,r,b in festem Maßstab ([px] je Linienabstand), Tinte 0…1, Papier 0. Außerhalb des Kastens
    (plus [rand] Linienabstände) steht nichts – Nachbarn sollen nicht mitreden. None, wenn dort nichts zu sehen ist.
    """
    h, w = gray.shape[:2]
    cx, cy = (l + r) / 2, (t + b) / 2
    ax, bx = int(max(0, cx - (cols / px / 2 + 0.3) * lsx)), int(min(w, cx + (cols / px / 2 + 0.3) * lsx + 2))
    ay, by = int(max(0, cy - (rows / px / 2 + 0.3) * lsy)), int(min(h, cy + (rows / px / 2 + 0.3) * lsy + 2))
    sub = gray[ay:by, ax:bx].astype(np.float32)
    if sub.shape[0] < 6 or sub.shape[1] < 6:
        return None
    ia, ib = max(0, int(l) - ax), max(1, int(r) + 1 - ax)
    ja, jb = max(0, int(t) - ay), max(1, int(b) + 1 - ay)
    core = sub[ja:jb, ia:ib]
    if core.size < 4:
        return None
    paper, ink = perzentil(sub, 85), perzentil(core, 6)
    if paper - ink < 18:
        return None
    v = np.clip(((paper - sub) / (paper - ink) - 0.12) / 0.88, 0, 1)
    # dreifach feiner abgetastet (bilinear) und gemittelt; Zeilen und Spalten sind unabhängig, also zwei kleine Matrizen
    q = _raster(v.shape[0], rows, px, lsy, cy, ay, t - rand * lsy, b + rand * lsy) @ v @ _raster(v.shape[1], cols, px, lsx, cx, ax, l - rand * lsx, r + rand * lsx).T
    return q.astype(np.float32)


def perzentil(a, q):
    """wie np.percentile (linear dazwischen), ohne dessen großen Vorlauf"""
    a = a.ravel()
    p = (a.size - 1) * q / 100
    i = int(p); j = min(i + 1, a.size - 1)
    s = np.partition(a, (i, j))
    return float(s[i]) + (float(s[j]) - float(s[i])) * (p - i)


def _raster(n, felder, px, ls, mitte, start, von, bis, fein=3):
    """Gewichte (Felder × Bildpunkte) einer Achse: jedes Feld mittelt [fein] bilineare Abtastpunkte; außerhalb von [von]…[bis] zählt 0"""
    return _gewichte(n, felder, px, ls, mitte - start, von - start, bis - start, fein)


@functools.lru_cache(64)
def _gewichte(n, felder, px, ls, mitte, von, bis, fein):
    # Die Ausschnitte vor einer Note liegen alle auf derselben Höhe: Ihre Zeilengewichte sind dieselben
    z = mitte + ((np.arange(felder * fein) + 0.5) / fein - felder / 2) / px * ls - 0.5
    ok = ~((z < von) | (z > bis) | (z < -1) | (z > n))
    k = np.clip(z, 0, n - 1.001); i = k.astype(int); f = k - i
    feld = np.repeat(np.arange(felder), fein) * n
    w = np.bincount(np.concatenate([feld + i, feld + i + 1]), np.concatenate([(1 - f) * ok, f * ok]), felder * n)
    return (w.reshape(felder, n) / fein).astype(np.float32)


def vor_patch(gray, x, y, lsx, lsy):
    """Ausschnitt für das Netz „vor“ um die Mitte x,y"""
    return patch(gray, x - 1.6 * lsx, y - 2 * lsy, x + 1.6 * lsx, y + 2 * lsy, lsx, lsy, **VOR)


def linien_patch(gray, x, y, lsx, lsy):
    """Ausschnitt für das Netz „linien“: Notensystem samt Zeichen darin, y = Mittellinie"""
    return patch(gray, x - 2.6 * lsx, y - 2.2 * lsy, x + 2.6 * lsx, y + 2.2 * lsy, lsx, lsy, rand=0.0)


def takt_patch(gray, x, y, lsx, lsy):
    """Ausschnitt für das Netz „takt“ um eine Ziffer der Taktart: y = zweite bzw. vierte Notenlinie"""
    return patch(gray, x - 1.6 * lsx, y - 1.4 * lsy, x + 1.6 * lsx, y + 1.4 * lsy, lsx, lsy, **TAKT)


def _netz(name):
    if not _netze:
        with np.load(os.path.join(os.path.dirname(os.path.abspath(__file__)), "vomblatt_eye.npz"), allow_pickle=False) as z:
            for n in {k.split("/")[0] for k in z.files}:
                _netze[n] = ([str(s) for s in z[n + "/namen"]], z[n + "/w"].astype(np.float32) * z[n + "/s"], z[n + "/b"], z[n + "/w2"], z[n + "/b2"])
    return _netze[name]


def lesen(name, stuecke):
    """[stuecke] Ausschnitte aus [patch]; liefert je Ausschnitt (Klasse, Wahrscheinlichkeit, alle Wahrscheinlichkeiten als dict)."""
    if not stuecke:
        return []
    namen, w, b, w2, b2 = _netz(name)
    x = np.stack([s.reshape(-1) for s in stuecke])
    o = np.maximum(0, x @ w + b) @ w2 + b2
    e = np.exp(o - o.max(1, keepdims=True))
    p = e / e.sum(1, keepdims=True)
    return [(namen[int(k)], float(q[int(k)]), dict(zip(namen, map(float, q)))) for q, k in zip(p, p.argmax(1))]
