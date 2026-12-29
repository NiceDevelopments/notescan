"""
Gedruckte Einzelzeichen suchen, die homr nicht kennt, und mit dem Zeichen-Auge (vomblatt_eye) lesen.

[Blatt] kennt die Lage aller Notensysteme; [kandidaten] liefert freistehende Tintenstücke außerhalb der Notenlinien (einzeln und
zu Gruppen zusammengefasst, „Ped.“ besteht aus mehreren Stücken); [lesen] behält, was das Auge sicher erkennt, ohne Überlappungen.
Alle Koordinaten beziehen sich auf homrs Arbeitsbild; das ist oft waagrecht gestaucht oder gedehnt, deshalb zwei Maßstäbe
(lsx, lsy = Bildpunkte je Linienabstand waagrecht und senkrecht).
"""
import bisect

import numpy as np


class System:
    """ein Notensystem mit fünf Linien"""
    def __init__(self, xs, lines, row, index, count):
        self.xs, self.lines, self.row, self.index, self.count = xs, lines, row, index, count   # row = Zeile, index von oben, count = Systeme der Zeile
        self.ls = float(np.median(np.diff(lines, axis=0))) or 10.0
        self._listen = None

    def y(self, x, line):
        """Höhe von Linie 0 (oben) … 4 (unten) an der Stelle x"""
        if self._listen is None:   # wird hunderttausendfach gefragt: ohne NumPy zehnmal so schnell, gleiches Ergebnis
            self._listen = [float(v) for v in self.xs], [[float(v) for v in z] for z in self.lines]
        xs, ys = self._listen[0], self._listen[1][line]
        if x <= xs[0]:
            return ys[0]
        if x >= xs[-1]:
            return ys[-1]
        i = bisect.bisect_right(xs, x) - 1
        if xs[i] == x:
            return ys[i]
        return (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i]) * (x - xs[i]) + ys[i]

    def gap(self, x):
        return (self.y(x, 4) - self.y(x, 0)) / 4


class Blatt:
    def __init__(self, gray, multi_staffs, to_input_image, koepfe=None):
        self.gray, self.map, self.koepfe = gray, to_input_image, koepfe   # koepfe = Notenkopf-Ebene der Segmentierung
        self.rows = []
        for ri, ms in enumerate(sorted(multi_staffs, key=lambda m: m.staffs[0].min_y)):
            fives = []
            for st in ms.staffs:
                xs = np.array([float(p.x) for p in st.grid])
                n = min(len(p.y) for p in st.grid)
                ys = np.array([[float(v) for v in p.y[:n]] for p in st.grid]).T
                fives += [(xs, ys[k:k + 5]) for k in range(0, n - 4, 5)]
            fives.sort(key=lambda f: float(np.mean(f[1])))
            self.rows.append([System(x, y, ri, i, len(fives)) for i, (x, y) in enumerate(fives)])
        self.ls = float(np.median([s.ls for r in self.rows for s in r])) if self.rows else 10.0
        # Breitenverzerrung des Arbeitsbilds gegenüber dem Foto
        h, w = gray.shape[:2]
        p, a, b = (np.array(to_input_image(q), float) for q in ((w / 2, h / 2), (w / 2 + 100, h / 2), (w / 2, h / 2 + 100)))
        sx, sy = float(np.hypot(*(a - p))), float(np.hypot(*(b - p)))
        self.f = sx / sy if sx > 0 and sy > 0 else 1.0   # so viel breiter ist es im Foto
        self._ink = None
        self._bilder, self._kandidaten = {}, None

    @property
    def lsx(self):
        return self.ls / self.f

    @property
    def ink(self):
        if self._ink is None:
            import cv2
            k = max(15, int(3 * self.ls)) | 1
            self._ink = cv2.adaptiveThreshold(self.gray, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, k, 9)
        return self._ink

    def patch(self, box, ls=None):
        from vomblatt_eye import patch
        ls = ls or self.ls
        # Verzierungen, Spielzeichen und Sicherheitsnetz sehen sich dieselben Stücke an
        k = (*map(float, box), ls)
        if k not in self._bilder:
            self._bilder[k] = patch(self.gray, *box, ls / self.f, ls)
        return self._bilder[k]

    def foto(self, x, y):
        a, b = self.map((float(x), float(y)))
        return round(float(a), 1), round(float(b), 1)


def _stuecke(blatt, mask):
    """Kästen (l,t,r,b) der Tintenstücke und -gruppen in [mask]"""
    import cv2

    ls, lsx = blatt.ls, blatt.lsx
    out = set()
    lang = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((1, max(5, int(5.5 * lsx))), np.uint8))
    hoch = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((max(5, int(4.5 * ls)), 1), np.uint8))
    m = cv2.subtract(mask, cv2.dilate(cv2.bitwise_or(lang, hoch), np.ones((3, 3), np.uint8)))
    # dasselbe ohne Strichelung: Die Striche hinter „15ma“ oder „8va“ zögen die Ziffern sonst mit in die lange Linie
    n, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    strich = np.zeros(n, bool); strich[1:] = (st[1:, 3] <= 0.35 * ls) & (st[1:, 2] >= 0.15 * lsx) & (st[1:, 2] <= 1.6 * lsx)
    ohne = np.where(strich[lab], 0, m).astype(np.uint8) if strich.sum() >= 4 else None
    for q, gx, gy in [(m, 0, 0), (m, 0.3, 0.2), (m, 0.55, 0.3), (m, 0.9, 0.3)] + ([(ohne, 0.3, 0.2), (ohne, 0.55, 0.3)] if ohne is not None else []):
        g = q
        if gx:
            g = cv2.dilate(q, np.ones((max(1, int(gy * ls)) | 1, max(1, int(gx * lsx)) | 1), np.uint8))
        n, lab, st, _ = cv2.connectedComponentsWithStats(g, connectivity=8)
        dx, dy = (max(1, int(gx * lsx)) | 1) // 2 if gx else 0, (max(1, int(gy * ls)) | 1) // 2 if gx else 0
        for x, y, w, h, _a in st[1:]:
            w, h = w - 2 * dx, h - 2 * dy
            if 0.5 * lsx <= w <= 8 * lsx and 0.4 * ls <= h <= 5.5 * ls and max(w / lsx, h / ls) >= 0.8:
                out.add((int(x + dx), int(y + dy), int(x + dx + w), int(y + dy + h)))
    return sorted(out)


def kandidaten(blatt):
    """freistehende Stücke außerhalb der Notensysteme: Liste (l, t, r, b, zeile, zwischenraum); zwischenraum 0 = über dem obersten System …"""
    if blatt._kandidaten is None:
        blatt._kandidaten = _kandidaten(blatt)
    return blatt._kandidaten


def _kandidaten(blatt):
    import cv2

    ink = blatt.ink
    H, W = ink.shape[:2]
    out = []
    for ri, row in enumerate(blatt.rows):
        for k in range(len(row) + 1):
            above, below = row[k - 1] if k else None, row[k] if k < len(row) else None
            ref = below or above
            xs = ref.xs
            if below is not None:
                hi = below.lines[0] - 0.12 * below.ls
            else:
                nxt = blatt.rows[ri + 1][0].lines[0].min() - 0.5 * blatt.ls if ri + 1 < len(blatt.rows) else H
                hi = np.minimum(above.lines[4] + 10 * above.ls, nxt)
            if above is not None:
                lo = np.interp(xs, above.xs, above.lines[4]) + 0.12 * above.ls
            else:
                prev = blatt.rows[ri - 1][-1].lines[4].max() + 0.5 * blatt.ls if ri else 0
                lo = np.maximum(below.lines[0] - 10 * below.ls, prev)
            if float(np.max(hi - lo)) < blatt.ls:
                continue
            y0, y1 = int(max(0, lo.min())), int(min(H, hi.max() + 1))
            x0, x1 = int(max(0, xs[0] - 4 * blatt.lsx)), int(min(W, xs[-1] + 3 * blatt.lsx))
            if y1 - y0 < 4 or x1 - x0 < 4:
                continue
            m = np.zeros((y1 - y0, x1 - x0), np.uint8)
            px = np.concatenate([[x0], xs, [x1]]); lo2 = np.concatenate([[lo[0]], lo, [lo[-1]]]); hi2 = np.concatenate([[hi[0]], hi, [hi[-1]]])
            cv2.fillPoly(m, [np.array(list(zip(px - x0, lo2 - y0)) + list(zip(px[::-1] - x0, hi2[::-1] - y0)), np.int32)], 255)
            m = cv2.bitwise_and(m, ink[y0:y1, x0:x1])
            out += [(l + x0, t + y0, r + x0, b + y0, ri, k) for l, t, r, b in _stuecke(blatt, m)]
    return out


PEDAL = ("ped", "stern", "kreis", "sost")
SCHRIFT = ("kreuz", "be", "aufloes", "zahl5", "zahl6", "zahl7", "zahl9")   # nur im Zusammenhang gültig (Triller, Takt), nie allein


# übliche Größe der Zeichen in Linienabständen: (Breite von, bis, Höhe von, bis)
GROESSE = {
    "ped": (2, 7, 1.2, 4), "sost": (3, 9, 1.2, 4), "stern": (0.9, 2.8, 0.9, 2.8), "kreis": (0.8, 2.2, 1.1, 2.4),
    "segno": (1.4, 5, 1.9, 5.5), "coda": (1.8, 5.5, 2, 5.5),
    "doppelschlag": (1.2, 3.5, 0.5, 1.7), "doppelschlag_um": (1.2, 3.5, 0.5, 1.7), "doppelschlag_strich": (1.2, 3.5, 0.8, 3),
    "prall": (1.2, 4, 0.5, 1.8), "mordent": (1.2, 4, 0.7, 2.4), "prall_lang": (2, 7, 0.5, 2), "triller": (1.3, 4, 1.1, 3),
    "zaesur": (0.7, 3, 1.2, 3.5), "fermate": (1.5, 4, 0.9, 2.6), "fermate_kurz": (1.3, 4, 0.9, 3), "fermate_lang": (1.5, 4, 0.8, 2.6),
    "acht": (0.7, 2.6, 1.1, 3), "fuenfzehn": (1.2, 4.5, 1.1, 3),
}


def _groesse(blatt, art, k):
    g = GROESSE.get(art)
    w, h = (k[2] - k[0]) / blatt.lsx, (k[3] - k[1]) / blatt.ls
    return not g or g[0] <= w <= g[1] and g[2] <= h <= g[3]


def _allein(blatt, k, abstand=0.7):
    """steht links und rechts auf gleicher Höhe nichts?"""
    l, t, r, b = k[:4]
    d = max(2, int(abstand * blatt.lsx)); ink = blatt.ink[t:b]
    return int((ink[:, max(0, l - d):max(0, l - 1)] > 0).sum() + (ink[:, r + 1:r + d] > 0).sum()) <= 0.06 * blatt.ls * blatt.lsx


def _auf_koepfen(blatt, box):
    """Anteil der Tinte im Kasten, der zu erkannten Notenköpfen gehört"""
    if blatt.koepfe is None:
        return 0.0
    l, t, r, b = box
    ink = blatt.ink[t:b, l:r] > 0
    n = int(ink.sum())
    return float((ink & (blatt.koepfe[t:b, l:r] > 0)[:ink.shape[0], :ink.shape[1]]).sum()) / n if n else 0.0


def _tiefe(blatt, k):
    """Höhe der Kastenmitte unter dem System darüber, in Linienabständen"""
    l, t, r, b, ri, zw = k
    s = blatt.rows[ri][zw - 1]
    return ((t + b) / 2 - s.y((l + r) / 2, 4)) / s.ls


def lesen(blatt, sicher=0.9):
    """
    erkannte Zeichen: Liste dict(art, p, l, t, r, b, zeile, zwischen, probs), größte Sicherheit zuerst, ohne Überlappung.
    Pedalzeichen gelten nur im Zusammenhang: „Ped.“ unter einem System; Stern oder O nur auf Seiten mit „Ped.“ und auf dessen Höhe –
    dort genügt dann auch ein weniger klares Bild.
    """
    from vomblatt_eye import lesen as auge

    kand, bilder = [], []
    for k in kandidaten(blatt):
        if _auf_koepfen(blatt, k[:4]) > 0.2:
            continue
        p = blatt.patch(k[:4])
        if p is not None:
            kand.append(k); bilder.append(p)
    alle = [(p, art, k, pr) for (art, p, pr), k in zip(auge("frei", bilder), kand)]
    blatt.alle = alle   # für vomblatt_verz: auch weniger klare Bilder zählen, wo homr eine Verzierung meldet
    fund = [f for f in alle if f[1] != "nichts" and f[1] not in PEDAL and f[0] >= sicher and _groesse(blatt, f[1], f[2])]

    peds = [f for f in alle if f[1] in ("ped", "sost") and f[0] >= 0.9 and f[2][5] > 0 and _groesse(blatt, f[1], f[2]) and _auf_koepfen(blatt, f[2][:4]) < 0.02]
    if peds:
        hoehen = {}
        for f in peds:
            hoehen.setdefault((f[2][4], f[2][5]), []).append(_tiefe(blatt, f[2]))
        bereiche = {zw for _, zw in hoehen}
        mitte = {zw: float(np.median([h for (_, z), hs in hoehen.items() if z == zw for h in hs])) for zw in bereiche}
        for p, art, k, pr in alle:
            if k[5] not in bereiche:
                continue
            d = _tiefe(blatt, k)
            eigene = hoehen.get((k[4], k[5]))
            nah = min(abs(d - h) for h in eigene) <= 2.2 if eigene else abs(d - mitte[k[5]]) <= 3.0
            if not nah:
                continue
            los = pr.get("stern", 0) + pr.get("kreis", 0)
            if art in ("ped", "sost"):
                if p >= 0.6 and _groesse(blatt, art, k):
                    fund.append((p, art, k, pr))
            elif art == "stern" and _groesse(blatt, "stern", k):
                fund.append((los, "stern", k, pr))
            elif los >= 0.08 and _groesse(blatt, "kreis", k) and _allein(blatt, k):   # O oder 0 als „Pedal weg“ in alten Drucken
                fund.append((min(los, 0.9), "stern", k, pr))
    fund.sort(key=lambda f: -f[0] - 0.02 * (f[2][2] - f[2][0]) / blatt.lsx)   # bei gleicher Sicherheit das größere Stück („Ped.“ statt „P“)
    out = []
    for p, art, (l, t, r, b, ri, zw), pr in fund:
        if any(min(r, o["r"]) - max(l, o["l"]) > 0 and min(b, o["b"]) - max(t, o["t"]) > 0 for o in out):
            continue
        out.append({"art": art, "p": round(p, 3), "l": l, "t": t, "r": r, "b": b, "zeile": ri, "zwischen": zw, "probs": pr})
    # „con Ped.“, „senza Ped.“, „Ped. simile“ sind Anweisungen in Worten (die liest die Texterkennung), kein Pedaltritt an dieser Stelle
    sterne = [o for o in out if o["art"] == "stern"]
    # wenige vereinzelte „Ped.“ ohne ✽ zwischen zwei Systemen oder dicht über der nächsten Zeile sind schräge Balken, die an ihren Hälsen hängen
    def fremd(o):
        ri, zw = o["zeile"], o["zwischen"]
        if zw < len(blatt.rows[ri]):
            return True
        if ri + 1 >= len(blatt.rows):
            return False
        x, y = (o["l"] + o["r"]) / 2, (o["t"] + o["b"]) / 2
        return blatt.rows[ri + 1][0].y(x, 0) - y < y - blatt.rows[ri][-1].y(x, 4)

    tritte = [o for o in out if o["art"] in ("ped", "sost")]
    if not sterne and len(tritte) <= 3 and all(fremd(o) for o in tritte):
        out = [o for o in out if o not in tritte]
    return [o for o in out if o["art"] != "ped" or not _im_text(blatt, o, sterne)]


def _im_text(blatt, z, sterne):
    """steht direkt neben „Ped.“ ein weiteres Wort?"""
    l, t, r, b = z["l"], z["t"], z["r"], z["b"]
    ls, lsx = blatt.ls, blatt.lsx
    for a, e in ((l - 1.7 * lsx, l - 0.25 * lsx), (r + 0.5 * lsx, r + 1.8 * lsx)):
        a, e = int(max(0, a)), int(min(blatt.ink.shape[1], e))
        if e - a < 2 or any(min(e, s["r"]) > max(a, s["l"]) and min(b, s["b"]) > max(t, s["t"]) for s in sterne):
            continue
        fleck = blatt.ink[t:b, a:e] > 0
        zeilen = np.flatnonzero(fleck.any(axis=1))
        if len(zeilen) and zeilen[-1] - zeilen[0] >= 0.6 * ls and fleck.sum() >= 0.25 * ls * lsx:
            return True
    return False


def pedale(blatt, zeichen):
    """„Ped.“ und ✽ als Pedalereignisse in Fotokoordinaten (Form wie vomblatt_omr._detect_pedals, dazu „sign“)"""
    out = []
    for z in zeichen:
        if z["art"] not in ("ped", "stern", "sost"):
            continue
        # getreten wird am linken Rand von „Ped.“, gelöst in der Mitte des Sterns
        x = z["l"] + 0.6 * blatt.lsx if z["art"] != "stern" else (z["l"] + z["r"]) / 2
        px, py = blatt.foto(x, (z["t"] + z["b"]) / 2)
        out.append({"x": px, "y": py, "type": "up" if z["art"] == "stern" else "down", "system": z["zeile"], "sign": True})
    return sorted(out, key=lambda e: (e["system"], e["x"]))


def rahmen(blatt, zeichen):
    """Kästen der Zeichen in Fotokoordinaten – dort ist Druck, keine Handschrift"""
    out = []
    for z in zeichen:
        ecken = [blatt.map((float(x), float(y))) for x in (z["l"], z["r"]) for y in (z["t"], z["b"])]
        out.append([float(min(e[0] for e in ecken)), float(min(e[1] for e in ecken)), float(max(e[0] for e in ecken)), float(max(e[1] for e in ecken))])
    return out
