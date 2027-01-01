"""Bleistift oder Druck? (Gideon 01.01.2027, bekritzelte Waldpolka)

Schwärze allein trennt nicht: Dünner Druck ist im Foto so grau wie Bleistift. Aber ein dicker gedruckter Strich ist in der Mitte fast so
schwarz wie ein Notenkopf, ein ebenso dicker Bleistiftstrich bleibt grau. Wie hell ein gedruckter Strich je Dicke erscheint, folgt aus der
Unschärfe des Fotos; die misst das Blatt selbst an seinen Notenlinien."""
import os

import numpy as np

SCHWELLE = 205      # bis hierhin zählt ein Bildpunkt zum Strich


BREITEN = np.arange(0.5, 8.01, 0.25)        # halbe Strichbreiten in Punkten
SIGMAS = np.arange(0.5, 5.01, 0.1)          # Unschärfe in Punkten


def _tabelle(schwarz):
    """Helligkeit in der Mitte eines gedruckten Strichs, je Unschärfe (Zeile) und bei SCHWELLE gemessener halber Breite (Spalte)."""
    from math import erf
    f = np.vectorize(erf)
    x = np.arange(0, 20, 0.05)
    dicken = np.concatenate([np.arange(0.2, 4, 0.1), np.arange(4, 18, 0.5)])
    tab = np.zeros((len(SIGMAS), len(BREITEN)), np.float32)
    for k, s in enumerate(SIGMAS):
        hb, mi = [], []
        z = f(np.arange(-20, 30, 0.05) / (s * 1.41421356))
        at = lambda q: z[np.clip(((q + 20) / 0.05).round().astype(int), 0, len(z) - 1)]
        for t in dicken:
            p = 255 - (255 - schwarz) * (at(x + t / 2) - at(x - t / 2)) / 2
            i = int(np.argmax(p >= SCHWELLE))
            if p[0] >= SCHWELLE or i == 0:
                continue
            hb.append(x[i - 1] + 0.05 * (SCHWELLE - p[i - 1]) / max(1e-6, p[i] - p[i - 1])); mi.append(p[0])
        # unscharfer Druck wird nie schmaler als sein Hof: darunter gilt der hellste mögliche Wert
        tab[k] = np.interp(BREITEN, hb, mi) if hb else SCHWELLE
    return tab


MISCHEN = np.maximum


class Druck:
    """So hell ist gedruckter Strich hier: Schwärze des Blatts und örtliche Unschärfe, gemessen an den Strichen ringsum – Notenlinien zeigen nur das
    Verwischen nach oben und unten, Hälse und Taktstriche das zur Seite."""
    def __init__(self, grau, linien, koepfe, ls, haelse=None):
        self.gut = False
        if not koepfe.any() or not linien.any():
            return
        self.schwarz = float(np.percentile(grau[koepfe], 25))
        self.tab = _tabelle(self.schwarz)
        self.r = 6 * ls
        self.feld = self._messen(grau, linien, ls)
        if self.feld is None:
            return
        self.hoch = self.feld
        if haelse is not None:
            q = self._messen(grau.T, haelse.T, ls)
            if q is not None:
                self.feld = MISCHEN(self.hoch, q.T)
        self.gut = True

    def _messen(self, grau, linien, ls):
        """Unschärfe quer zu den (waagrechten) Linien, je Feld von 6 Linienabständen"""
        import cv2
        an = (grau < SCHWELLE) & (cv2.dilate(linien.astype(np.uint8), np.ones((5, 1), np.uint8)) > 0)
        px, py, mi, br = [], [], [], []
        for sp in np.nonzero(linien.any(axis=0))[0][::5]:
            d = np.diff(np.concatenate([[0], an[:, sp].astype(np.int8), [0]]))
            for a, b in zip(np.nonzero(d == 1)[0], np.nonzero(d == -1)[0]):
                if a < 1 or b >= len(grau) or b - a > 0.45 * ls:
                    continue        # Köpfe, Balken, Kreuzungen
                g = grau[a - 1:b + 1, sp].astype(float)
                px.append(sp); py.append((a + b) / 2); mi.append(g.min())
                br.append(((b - a) - 1 + (SCHWELLE - g[1]) / max(1.0, g[0] - g[1]) + (SCHWELLE - g[-2]) / max(1.0, g[-1] - g[-2])) / 2)
        if len(px) < 80:
            return None
        p = np.array([px, py], np.float32); mi = np.array(mi); br = np.array(br)
        j = np.clip(np.round((br - BREITEN[0]) / 0.25).astype(int), 0, len(BREITEN) - 1)
        s = SIGMAS[np.abs(self.tab[:, j] - mi[None]).argmin(axis=0)]
        # je Feld der Median der nächsten Messungen
        ny, nx = int(grau.shape[0] / self.r) + 2, int(grau.shape[1] / self.r) + 2
        feld = np.zeros((ny, nx), np.float32)
        for a in range(ny):
            for b in range(nx):
                d = np.abs(p[0] - b * self.r) + 1.5 * np.abs(p[1] - a * self.r)
                feld[a, b] = np.percentile(s[np.argpartition(d, min(len(d) - 1, 60))[:60]], 45)
        return feld

    def sigma(self, x, y):
        a, b = y / self.r, x / self.r
        i, j = min(int(a), self.feld.shape[0] - 2), min(int(b), self.feld.shape[1] - 2); a -= i; b -= j
        f = self.feld
        return float((f[i, j] * (1 - b) + f[i, j + 1] * b) * (1 - a) + (f[i + 1, j] * (1 - b) + f[i + 1, j + 1] * b) * a)

    def soll(self, breite, x, y):
        k = (self.sigma(x, y) - SIGMAS[0]) / 0.1
        i = int(np.clip(k, 0, len(SIGMAS) - 2)); k = min(1.0, max(0.0, k - i))
        return np.interp(breite, BREITEN, self.tab[i] * (1 - k) + self.tab[i + 1] * k)


def striche(grau, sperre, druck, ls):
    """Alle freien Tintenstücke: (x, y, b, h, Fläche, halbe Breite, Mitte, Abstand zum Druck 0…1), dazu die Nummernkarte."""
    import cv2
    m = ((grau < SCHWELLE) & ~sperre).astype(np.uint8)
    n, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    out = []
    for i in range(1, n):
        x, y, b, h, a = (int(v) for v in st[i])
        if a < 0.06 * ls * ls or max(b, h) < 0.25 * ls:
            continue
        x0, y0, x1, y1 = max(0, x - 2), max(0, y - 2), min(m.shape[1], x + b + 2), min(m.shape[0], y + h + 2)
        sel = (lab[y0:y1, x0:x1] == i).astype(np.uint8)
        g = np.where(cv2.dilate(sel, np.ones((3, 3), np.uint8)) > 0, grau[y0:y1, x0:x1], 255).astype(np.uint8)
        gg = cv2.resize(g, None, fx=3, fy=3, interpolation=cv2.INTER_LINEAR)
        mm = (gg < SCHWELLE).astype(np.uint8)
        dt = cv2.distanceTransform(cv2.copyMakeBorder(mm, 1, 1, 1, 1, cv2.BORDER_CONSTANT), cv2.DIST_L2, 5)[1:-1, 1:-1]
        r = (dt >= cv2.dilate(dt, np.ones((3, 3), np.uint8)) - 1e-3) & (dt > 2)
        if r.sum() < 4:
            continue
        w = dt[r] / 3; v = gg[r].astype(float)
        ab = (v - druck.soll(w, x + b / 2, y + h / 2)) / max(1.0, 255.0 - druck.schwarz)
        # dicke Stellen sagen viel, dünne fast nichts
        gew = np.clip(w, 0.2, 4)
        o = np.argsort(ab); c = np.cumsum(gew[o])
        out.append((x, y, b, h, a, float(np.average(w, weights=gew)), float(np.average(v, weights=gew)), float(ab[o][np.searchsorted(c, c[-1] / 2)]), i))
    return out, lab


def maske(img, ebenen, band, zone, ls, scale):
    """
    Bleistift außerhalb der Notenlinien, im Maßstab der Notiz-Ebene ([zone].shape): Nummernkarte der Stücke (0 = keins). Was klar Bleistift ist,
    zieht unsichere Nachbarn mit (dünne Stellen eines Buchstabens sagen für sich wenig). [img] ist das Arbeitsfoto in voller Größe, [ebenen] = (Linien,
    Köpfe, Hälse) darin, [band] die Fläche der Systeme, [ls] der Linienabstand dort. Negative Nummern: vielleicht Handschrift (nur, wo kein Text gelesen wurde).
    Dazu die Karte gedruckter Kästen um Formteile und alle Stücke: Nummernkarte, Tabelle (x, y, b, h, Abstand zum Druck, Nummer) im Maßstab der Ebene.
    """
    import cv2
    h, w = zone.shape
    g = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    k = int(2.5 * ls) | 1
    klein = cv2.resize(g, None, fx=0.25, fy=0.25, interpolation=cv2.INTER_AREA) if ls > 12 else g
    f = klein.shape[1] / g.shape[1]
    ki = max(3, int(k * f) | 1)
    # Papier: Schließen im Kleinen (viermal größere Punkte, derselbe Kern) – der Hintergrund ist glatt
    bg = cv2.GaussianBlur(cv2.morphologyEx(klein, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (ki, ki))), (0, 0), max(1.0, ki / 3))
    bg = cv2.resize(bg, (g.shape[1], g.shape[0]), interpolation=cv2.INTER_LINEAR)
    n = np.clip(g.astype(np.float32) / np.maximum(bg, 1) * 255, 0, 255).astype(np.uint8)
    linien, koepfe, haelse = (e & band for e in ebenen)
    alle = ebenen[1]
    druck = Druck(n, linien, koepfe, ls, haelse)
    leer = np.zeros((h, w), np.int32)
    if not druck.gut:
        return leer, leer > 0, leer, np.zeros((0, 6))
    # Köpfe unter und über dem System: so groß und so schwarz wie gedruckt (homr hält auch einmal eine Kringelschrift dafür)
    kn, kl, ks, _ = cv2.connectedComponentsWithStats(alle.astype(np.uint8))
    for i in range(1, kn):
        x, y, b, t, f_ = ks[i]
        if 1.0 * ls <= b <= 2.1 * ls and t >= 0.7 * ls and f_ >= 0.5 * b * t:
            q = (slice(y, y + t), slice(x, x + b)); m = kl[q] == i
            if np.percentile(n[q][m], 30) < druck.schwarz + 0.3 * (255 - druck.schwarz):
                koepfe[q] |= m
    frei = cv2.resize(zone, (g.shape[1], g.shape[0]), interpolation=cv2.INTER_NEAREST) > 0
    sperre = cv2.dilate((linien | koepfe).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
    st, lab = striche(n, sperre | ~frei, druck, ls)
    # überwiegend zwischen den Notenlinien: dort entscheidet der übrige Ablauf
    st = [q for q in st if (band[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] & (lab[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] == q[8])).sum() < 0.5 * q[4]]
    if not st:
        return leer, leer > 0, leer, np.zeros((0, 6))
    a = np.array(st)
    if os.environ.get("STIFT_DEBUG"):
        im = (img * 0.5 + 127).astype(np.uint8)
        for q in st:
            c = (0, 0, 220) if q[7] >= 0.15 else (0, 140, 255) if q[7] >= 0.05 else (200, 120, 0)
            cv2.rectangle(im, (q[0], q[1]), (q[0] + q[2], q[1] + q[3]), c, 1); cv2.putText(im, f"{q[7] * 100:.0f}/{q[5] / ls:.2f}", (q[0], q[1] - 1), 0, 0.4, c, 1)
    # Fläche statt Strich (Abzeichen, Balken) und lange gerade Linien (Kastenrand, Pedal, Gabelschenkel) entscheidet der übrige Ablauf
    flach = (a[:, 2] > 5 * ls) & (a[:, 3] < 0.12 * a[:, 2]) | (a[:, 3] > 5 * ls) & (a[:, 2] < 0.12 * a[:, 3])
    unter = flach & (a[:, 7] >= 0.1) & (a[:, 7] < 0.18) & (a[:, 5] >= 0.115 * ls) & (a[:, 2] > a[:, 3]) & (a[:, 2] < 14 * ls)   # Unterstreichung: nur an sicherer Schrift
    strich = (a[:, 5] < 0.3 * ls) & (~flach | unter | (a[:, 7] >= 0.18) & (a[:, 5] >= 0.12 * ls) & (a[:, 2] > a[:, 3]) & (a[:, 2] < 14 * ls))
    gross = np.maximum(a[:, 2], a[:, 3])
    # haarfeine Zeichen (Taktzahlen, Ziffern der Klammern) sind im Foto immer blass: Bleistift ist dicker
    grenze = np.interp(a[:, 5] / ls, [0.085, 0.115, 0.135], [0.5, 0.15, 0.12])
    # am Notensystem hängen Reste gedruckter Zeichen (Schlüssel, Fähnchen, Taktstrich am Zeilenende)
    nah = cv2.dilate(band.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
    haengt = np.array([bool((nah[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] & (lab[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] == q[8])).any()) for q in st])
    strich &= ~haengt | (gross >= 1.8 * ls) & (a[:, 2] >= 0.5 * ls)
    # Haltebögen, Fingersätze und Hilfslinien zwischen Notenköpfen verschmelzen mit ihnen
    am_kopf = cv2.dilate(koepfe.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * int(0.5 * ls) + 1,) * 2)) > 0
    strich &= np.array([(am_kopf[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] & (lab[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] == q[8])).sum() < 0.3 * q[4] for q in st])
    # Buchstabe in einem gedruckten Kasten (Formteil)
    kasten = np.zeros(lab.max() + 1, bool)
    for q in st:
        if 1.2 * ls < q[2] < 4 * ls and 1.2 * ls < q[3] < 4 * ls and q[7] < 0.15:
            t = lab[q[1]:q[1] + q[3], q[0]:q[0] + q[2]] == q[8]; r = max(2, int(0.25 * ls))
            if min(t[:r].any(0).mean(), t[-r:].any(0).mean(), t[:, :r].any(1).mean(), t[:, -r:].any(1).mean()) > 0.9:
                kasten[q[8]] = True
                strich &= ~((a[:, 0] >= q[0]) & (a[:, 1] >= q[1]) & (a[:, 0] + a[:, 2] <= q[0] + q[2]) & (a[:, 1] + a[:, 3] <= q[1] + q[3]))
    sicher = strich & ~unter & (a[:, 7] >= grenze) & (gross >= 0.6 * ls)
    dazu = strich & (a[:, 7] >= 0.05) & ~sicher
    for _ in range(4):
        neu = [j for j in np.flatnonzero(dazu) if (
            (~unter[sicher] & ~flach[sicher] if unter[j] else True) &
            (a[sicher, 0] - 0.7 * ls < a[j, 0] + a[j, 2]) & (a[sicher, 0] + a[sicher, 2] + 0.7 * ls > a[j, 0]) &
            (a[sicher, 1] - 0.7 * ls < a[j, 1] + a[j, 3]) & (a[sicher, 1] + a[sicher, 3] + 0.7 * ls > a[j, 1])).any()]
        if not neu:
            break
        sicher[neu] = True; dazu[neu] = False
    if os.environ.get("STIFT_DEBUG"):
        for q in a[sicher].astype(int):
            cv2.rectangle(im, (q[0] - 3, q[1] - 3), (q[0] + q[2] + 3, q[1] + q[3] + 3), (0, 160, 0), 2)
        cv2.imwrite(os.environ["STIFT_DEBUG"], im)
        np.save(os.environ["STIFT_DEBUG"] + ".npy", np.column_stack([a, sicher]))
        print("sigma hoch %.1f-%.1f gemischt %.1f-%.1f" % (druck.hoch.min(), druck.hoch.max(), druck.feld.min(), druck.feld.max()))
    vielleicht = strich & ~unter & ~sicher & (a[:, 7] >= 0.08) & (a[:, 5] >= 0.115 * ls) & (gross >= 1.1 * ls) & (gross <= 3.5 * ls)
    nr = np.zeros(lab.max() + 1, np.int32)
    nr[a[sicher, 8].astype(int)] = np.arange(1, int(sicher.sum()) + 1)
    nr[a[vielleicht, 8].astype(int)] = int(sicher.sum()) + np.arange(1, int(vielleicht.sum()) + 1)
    # samt weichem Rand in den Maßstab der Ebene
    karte = cv2.resize(cv2.dilate(nr[lab].astype(np.float32), np.ones((3, 3), np.uint8)), (w, h), interpolation=cv2.INTER_NEAREST).astype(np.int32)
    karte[karte > int(sicher.sum())] *= -1
    rahmen = cv2.resize(cv2.dilate(kasten[lab].astype(np.uint8), np.ones((3, 3), np.uint8)), (w, h), interpolation=cv2.INTER_NEAREST) > 0
    f = w / g.shape[1]
    tab = np.column_stack([a[:, :4] * f, a[:, 7], a[:, 8]])
    return karte, rahmen, cv2.resize(lab.astype(np.float32), (w, h), interpolation=cv2.INTER_NEAREST).astype(np.int32), tab
