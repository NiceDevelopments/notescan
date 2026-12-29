"""Unscharfe Fotos vor dem Lesen der Notenzeilen scharf rechnen (28.12.2026).

Linien, Köpfe und Taktstriche findet homr auch auf unscharfen Fotos; das lesende Netz kennt aber nur scharfe Noten und verliert dort ganze
Takte. Gemessen an Messblättern (tools/make_messblatt.py): 20 % der Töne richtig ohne, rund 95 % mit Weißabgleich, helleren Mitteltönen und
Richardson-Lucy-Entfaltung. Scharfe Fotos bleiben unberührt, Bildpunkt für Bildpunkt."""
import cv2
import numpy as np

SCHARF = 0.30     # ab hier bleibt das Bild, wie es ist
FELD = 60


def kante(grau) -> float:
    """Anteil des örtlichen Kontrasts, den die steilste Kante eines Feldes auf einen Bildpunkt legt (Mitte über alle bedruckten Felder)."""
    g = grau[:grau.shape[0] // FELD * FELD, :grau.shape[1] // FELD * FELD].astype(np.int16)
    if min(g.shape) < 5 * FELD:
        return 1.0

    def felder(a):
        h, w = a.shape[0] // FELD, a.shape[1] // FELD
        return a[:h * FELD, :w * FELD].reshape(h, FELD, w, FELD).swapaxes(1, 2).reshape(h, w, -1)[1:-1, 1:-1]

    f = felder(g)
    hell = np.partition(f, int(f.shape[2] * 0.98), axis=2)[:, :, int(f.shape[2] * 0.98)]
    k = hell - f.min(axis=2)
    dx = np.zeros_like(g); dx[:, :-1] = np.abs(g[:, 1:] - g[:, :-1]); dx[:, FELD - 1::FELD] = 0
    dy = np.zeros_like(g); dy[:-1] = np.abs(g[1:] - g[:-1]); dy[FELD - 1::FELD] = 0
    d = felder(np.maximum(dx, dy)).max(axis=2)
    gut = k >= 60
    return float(np.median(d[gut] / k[gut])) if gut.sum() >= 25 else 1.0


def _weiss(g):
    """Papier überall weiß (Schatten heraus)"""
    klein = cv2.resize(g, None, fx=0.25, fy=0.25, interpolation=cv2.INTER_AREA)
    papier = cv2.GaussianBlur(cv2.morphologyEx(klein, cv2.MORPH_CLOSE, np.ones((11, 11), np.uint8)), (0, 0), 4)
    papier = cv2.resize(papier, (g.shape[1], g.shape[0]), interpolation=cv2.INTER_LINEAR)
    return np.clip(g.astype(np.float32) / np.maximum(papier, 1), 0, 1)


def schaerfen(bild, s=None, runden=25):
    """[bild] der Seite für das Notenlesen; dasselbe Objekt zurück, wenn es scharf genug ist."""
    g = bild if bild.ndim == 2 else cv2.cvtColor(bild, cv2.COLOR_BGR2GRAY)
    if s is None:
        k = kante(g)
        if k >= SCHARF:
            return bild
        s = float(np.clip(0.44 / k, 1.3, 3.0))
        print(f"Unscharf: Kante {k:.2f}, Entfaltung {s:.1f}")
    f = np.power(_weiss(g), 0.6).astype(np.float32) + 0.02
    e = f.copy()
    n = 2 * int(np.ceil(2.6 * s)) + 1
    for _ in range(runden):
        cv2.multiply(e, cv2.GaussianBlur(cv2.divide(f, cv2.max(cv2.GaussianBlur(e, (n, n), s), 1e-3)), (n, n), s), dst=e)
    out = np.clip((e - 0.02) * 255, 0, 255).astype(np.uint8)
    return out if bild.ndim == 2 else cv2.cvtColor(out, cv2.COLOR_GRAY2BGR)
