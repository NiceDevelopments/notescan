"""
Klaviersätze, deren Hälse und Balken quer durch mehrere Systeme laufen (zwei bis vier Systeme je Zeile).

homr liest jedes System für sich. Steht der Balken im einen und der Kopf im anderen System, fehlt der Note dort der Wert, und keines der
Systeme füllt für sich den Takt. Hier wird deshalb nach der Zeichnung gelesen: Köpfe, Hälse, Balken, Fähnchen, Pausen einer ganzen Zeile
gemeinsam, daraus ein gemeinsamer Zeitablauf je Takt. Alle Maße in Linienabständen (ls); Bild = homrs Arbeitsbild, durch das Teilen durch
[Blatt.f] waagrecht und senkrecht gleich.
"""
import sys

import numpy as np


class Kopf:
    __slots__ = ("schritt", "alter", "oktave", "x", "y", "sy", "stufe", "hals", "vz", "punkte", "hohl", "klein", "linien", "fuelle", "haelt", "gehalten")

    def __init__(self, x, y):
        self.x, self.y = x, y
        self.sy = None; self.stufe = 0; self.hals = None; self.vz = None; self.punkte = 0; self.hohl = False; self.klein = False; self.linien = None; self.haelt = self.gehalten = False
        self.schritt = 0; self.alter = 0; self.oktave = 0

    def midi(self):
        return 12 * (self.schritt // 7 + 1) + (0, 2, 4, 5, 7, 9, 11)[self.schritt % 7] + self.alter + 12 * self.oktave


class Hals:
    __slots__ = ("x", "y0", "y1", "koepfe", "links", "rechts", "trem", "faehnchen", "schraeg", "striche", "dicke")

    def __init__(self, x, y0, y1):
        self.x, self.y0, self.y1 = x, y0, y1
        self.koepfe = []; self.links = []; self.rechts = []; self.trem = 0; self.faehnchen = 0; self.schraeg = 0.0; self.striche = []; self.dicke = 0.0


class Reihe:
    """eine Zeile des Blatts: Systeme von oben nach unten, die zusammengehören"""
    def __init__(self, systeme):
        self.systeme = systeme


class Bild:
    def __init__(self, gray, nh, ck, systeme, ls, strich=None):
        import cv2

        self.probe_h = None; self.kein_be = []; self.gedeutet = []
        self.gray, self.nh, self.ck, self.ls = gray, np.asarray(nh) > 0, np.asarray(ck) > 0, ls
        self.systeme = systeme
        k = max(15, int(4 * ls)) | 1
        ad = cv2.adaptiveThreshold(gray, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, k, 22)
        self.ink = ((ad > 0) & (gray < 175)).astype(np.uint8)
        self.H, self.W = gray.shape[:2]
        verlaengern(self)
        self.frei = self._ohne_linien()

    def _ohne_linien(self):
        """Tinte ohne Notenlinien: Wo an einer Linie nur ein dünner Strich steht, kommt er heraus"""
        out = self.ink.copy()
        dick = max(2, int(round(0.27 * self.ls)))
        for s in self.systeme:
            a, b = int(max(0, s.xs[0] - 2 * self.ls)), int(min(self.W, s.xs[-1] + 2 * self.ls))
            xs = np.arange(a, b)
            for k in range(5):
                yy = np.interp(xs, s.xs, s.lines[k])
                for x, y in zip(xs, yy):
                    y = int(round(y))
                    # Lauf suchen, der die Linie enthält
                    for d in (0, -1, 1, -2, 2):
                        if 0 <= y + d < self.H and self.ink[y + d, x]:
                            o = u = y + d
                            while o > 0 and self.ink[o - 1, x] and u - o <= dick + 1: o -= 1
                            while u < self.H - 1 and self.ink[u + 1, x] and u - o <= dick + 1: u += 1
                            if u - o + 1 <= dick + 1:
                                out[o:u + 1, x] = 0
                            break
        return out


def reihen(bild):
    """Welche Systeme gehören zusammen? Entscheidend ist der Strich am Zeilenanfang, der sie verbindet"""
    ls, ink = bild.ls, bild.ink
    ss = sorted(bild.systeme, key=lambda s: float(np.mean(s.lines)))
    out = [[ss[0]]]
    for a, b in zip(ss, ss[1:]):
        x0 = max(a.xs[0], b.xs[0])
        beste = 0.0
        ya, yb = int(a.y(x0, 4)) + 2, int(b.y(x0, 0)) - 2
        for x in range(int(max(0, x0 - 2.5 * ls)), int(x0 + 3 * ls)):
            sp = ink[ya:yb, max(0, x - 1):x + 2].any(axis=1)
            beste = max(beste, float(sp.mean()) if sp.size else 0)
        (out[-1].append(b) if beste > 0.85 else out.append([b]))
    return [Reihe(r) for r in out]


def senkrechte(bild):
    """alle dünnen senkrechten Striche ab 1,5 Linienabständen: (x, y0, y1). Gerissene Striche (Scan) werden mit blasserer Tinte weiterverfolgt"""
    import cv2

    ls = bild.ls
    # nur, was waagrecht schmal ist: Balken, Köpfe und Linien fallen heraus, über ihre Lücken wird wieder geschlossen
    schmal = bild.ink & ~cv2.morphologyEx(bild.ink, cv2.MORPH_OPEN, np.ones((1, max(5, int(round(0.5 * ls)))), np.uint8)) & 1
    z = cv2.morphologyEx(schmal, cv2.MORPH_CLOSE, np.ones((max(3, int(0.6 * ls)), 1), np.uint8))
    lang = cv2.morphologyEx(z, cv2.MORPH_OPEN, np.ones((int(1.2 * ls), 1), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(lang, connectivity=8)
    blass = bild.gray < 205
    keime = []
    for i in range(1, n):
        x, y, w, h, area = st[i]
        if h < 1.2 * ls or w > 1.0 * ls + 0.05 * h:
            continue
        ys, xs = np.nonzero(lab[y:y + h, x:x + w] == i)
        keime.append((h, float(xs.mean()) + x, y, y + h - 1))
    keime.sort(reverse=True)

    def weiter(x, y, dy, luecke=0.55):
        """von y aus in Richtung dy, solange Tinte da ist; liefert das Ende"""
        ende, leer, xx = y, 0, x
        while 0 < y + dy < bild.H - 1:
            y += dy
            a = int(round(xx))
            z = blass[y, max(0, a - 1):a + 2]
            if z.any():
                ende, leer = y, 0
                xx += float(np.clip(np.nonzero(z)[0].mean() + max(0, a - 1) - xx, -0.1, 0.1)) if z.sum() < 3 else 0.0
            else:
                leer += 1
                if leer > luecke * ls:
                    break
        return ende

    fertig = []
    for h, x, o, u in keime:
        if any(abs(t[0] - x) < 0.3 * ls and t[1] - 2 <= o and u <= t[2] + 2 for t in fertig):
            continue
        fertig.append([x, float(weiter(x, o, -1)), float(weiter(x, u, 1))])
    einig = []
    for t in sorted(fertig, key=lambda t: t[1] - t[2]):
        g = next((g for g in einig if abs(g[0] - t[0]) < 0.12 * ls and min(g[2], t[2]) - max(g[1], t[1]) > 0.5 * (t[2] - t[1])), None)
        if g is None: einig.append(t)
        else: g[1], g[2] = min(g[1], t[1]), max(g[2], t[2])
    for t in einig:
        # Eine gestrichelte Linie in der Flucht des Halses gehört nicht zu ihm: mindestens zwei echte Lücken hintereinander
        sp = blass[int(t[1]):int(t[2]) + 1, max(0, int(t[0]) - 2):int(t[0]) + 4].any(1)
        d = np.diff(np.concatenate([[1], sp.astype(int), [1]])); ll = [(p, q) for p, q in zip(np.nonzero(d == -1)[0], np.nonzero(d == 1)[0]) if q - p >= 0.24 * ls]
        ll = [(p, q) for p, q in ll if p > 0 and q < len(sp)]
        if len(ll) >= 2:
            oben = [l for l in ll if l[1] < 0.6 * len(sp)]; unten = [l for l in ll if l[0] > 0.4 * len(sp)]
            if len(oben) >= 2 and len(sp) - oben[-1][1] > 1.5 * ls: t[1] += float(oben[-1][1])
            elif len(unten) >= 2 and unten[0][0] > 1.5 * ls: t[2] = t[1] + float(unten[0][0])
    return einig


def _ellipse(ls):
    """Notenkopf als Schablone: schräge Ellipse 1,25 × 0,9 Linienabstände"""
    a, b, w = 0.62 * ls, 0.44 * ls, np.deg2rad(-22)
    r = int(np.ceil(a)) + 1
    yy, xx = np.mgrid[-r:r + 1, -r:r + 1]
    u, v = xx * np.cos(w) + yy * np.sin(w), -xx * np.sin(w) + yy * np.cos(w)
    return ((u / a) ** 2 + (v / b) ** 2) <= 1


def koepfe(bild):
    """Notenköpfe aus der Kopf-Ebene; zusammenhängende (Terzen, Sekunden) werden mit der Kopfform zerlegt"""
    import cv2

    ls = bild.ls
    n, lab, st, mit = cv2.connectedComponentsWithStats(bild.nh.astype(np.uint8), connectivity=8)
    el = _ellipse(ls); voll = float(el.sum()); r = el.shape[0] // 2
    out = []
    for i in range(1, n):
        x, y, w, h, area = st[i]
        if area < 0.3 * voll:
            continue
        if h <= 1.4 * ls and w <= 1.75 * ls:
            k = Kopf(float(mit[i][0]), float(mit[i][1])); k.klein = area < 0.55 * voll
            out.append(k); continue
        m = np.zeros((h + 4 * r, w + 4 * r), np.float32)
        m[2 * r:2 * r + h, 2 * r:2 * r + w] = lab[y:y + h, x:x + w] == i
        rest = m.sum()
        for _ in range(6):
            if rest < 0.4 * voll:
                break
            g = cv2.filter2D(m, cv2.CV_32F, el.astype(np.float32), borderType=cv2.BORDER_CONSTANT)
            # am Rand anfangen: der äußerste gut gefüllte Platz, damit sich die Köpfe nicht in der Mitte treffen
            gut = g >= 0.8 * g.max()
            if g.max() < 0.42 * voll:
                break
            ys, xs = np.nonzero(gut)
            j = int(np.argmin(ys)); obere = ys <= ys[j] + 1
            c = np.argmax(g[ys[obere], xs[obere]]); cy, cx = int(ys[obere][c]), int(xs[obere][c])
            # auf das örtliche Maximum rücken
            a0, b0 = max(0, cy - int(0.35 * ls)), max(0, cx - int(0.35 * ls))
            f = g[a0:cy + int(0.35 * ls) + 1, b0:cx + int(0.35 * ls) + 1]
            dy, dx = np.unravel_index(int(np.argmax(f)), f.shape); cy, cx = a0 + dy, b0 + dx
            out.append(Kopf(float(cx - 2 * r + x), float(cy - 2 * r + y)))
            gross = cv2.dilate(el.astype(np.uint8), np.ones((3, 3), np.uint8), borderType=cv2.BORDER_CONSTANT) > 0
            m[cy - r:cy + r + 1, cx - r:cx + r + 1][gross] = 0
            rest = m.sum()
    return out


def balkenflaeche(bild):
    """dicke waagrechte Flächen, die länger sind als zwei Köpfe nebeneinander"""
    import cv2

    ls = bild.ls
    d = cv2.morphologyEx(bild.frei, cv2.MORPH_OPEN, np.ones((max(3, int(round(0.3 * ls))), 1), np.uint8))
    return cv2.morphologyEx(d, cv2.MORPH_OPEN, np.ones((1, int(2.4 * ls)), np.uint8))


def nur_koepfe(bild, kk):
    """Köpfe, die in Wahrheit ein Stück Balken sind, streichen"""
    fl, el = balkenflaeche(bild), _ellipse(bild.ls); r = el.shape[0] // 2; out = []
    for k in kk:
        y, x = int(round(k.y)), int(round(k.x))
        t = fl[max(0, y - r):y + r + 1, max(0, x - r):x + r + 1]
        # Ein Balkenstück ist ein Rechteck: auch links oben und rechts unten, wo ein schräger Kopf keine Tinte hat, ist es schwarz
        dx, dy = int(round(0.52 * bild.ls)), int(round(0.3 * bild.ls))
        ecken = [bild.ink[max(0, y + sy * dy - 1):y + sy * dy + 2, max(0, x + sx * dx - 1):x + sx * dx + 2].mean() for sx, sy in ((-1, -1), (1, 1), (-1, 1), (1, -1))]
        # Hilfslinien durch den Kopf sind neben ihm dünn, ein Balken ist überall gleich dick
        def dick(d):
            sp = bild.frei[max(0, y - 2 * r):y + 2 * r + 1, max(0, x + d - 1):x + d + 2].mean(1) > 0.5; best = n = 0
            for v in sp: n = n + 1 if v else 0; best = max(best, n)
            return best / bild.ls
        if dick(0) > 1.0 and dick(-int(1.05 * bild.ls)) < 0.6 and dick(int(1.05 * bild.ls)) < 0.6:
            out.append(k); continue
        if min(ecken) > 0.8 and bild.frei[max(0, y - r - 2):y + r + 3, x].sum() < 1.0 * bild.ls or t.shape == el.shape and float(t[el].mean()) > 0.45:
            bild.nh[y - r:y + r + 1, x - r:x + r + 1] = False
            continue
        out.append(k)
    return out


def hals_x(bild, h, y):
    """wo ein langer, schief gescannter Hals auf der Höhe [y] wirklich steht"""
    ls = bild.ls
    a, b = int(max(h.y0, y - 2.5 * ls)), int(min(h.y1, y + 2.5 * ls)) + 1
    x0 = max(1, int(h.x - 0.45 * ls)); t = bild.frei[a:b, x0:int(h.x + 0.45 * ls) + 2]
    if t.shape[0] < ls:
        return h.x
    v = np.convolve(t.mean(0), np.ones(3) / 3, "same")
    return float(x0 + np.mean(np.nonzero(v >= v.max() - 0.03)[0])) if v.max() > 0.5 else h.x


def querstrich(bild, k):
    """Ein Tremolostrich ist flacher als ein Kopf, steigt nach rechts und ragt auf beiden Seiten über den Hals"""
    ls = bild.ls
    sx = hals_x(bild, k.hals, k.y)
    def dick(x):
        x = int(round(x))
        o = max(0, int(k.y - 1.3 * ls)); sp = bild.frei[o:int(k.y + 1.3 * ls) + 1, x - 1:x + 2].mean(1) > 0.5
        nah = [i for i in range(len(sp)) if sp[i] and abs(o + i - k.y) < 0.6 * ls]
        if not nah: return 0.0, 0.0
        i = min(nah, key=lambda i: abs(o + i - k.y)); a = b = i
        while a > 0 and sp[a - 1]: a -= 1
        while b < len(sp) - 1 and sp[b + 1]: b += 1
        return (b - a + 1) / ls, o + (a + b) / 2
    l, r = dick(sx - 0.5 * ls), dick(sx + 0.5 * ls)
    return min(l[0], r[0]) > 0.72 and l[0] + r[0] < 1.9 and 0.1 < (l[1] - r[1]) / ls < 1.0


def nachsuchen(bild, hh, kk):
    """Köpfe an einem Hals, die die Kopf-Ebene nicht kennt: gefüllte Kopfform auf einer Tonhöhe, ringsum Platz"""
    import cv2

    ls, neu = bild.ls, []
    el = _ellipse(ls); r = el.shape[0] // 2
    aussen = cv2.dilate(np.pad(el, 3).astype(np.uint8), np.ones((5, 7), np.uint8)) > 0
    ring = aussen & ~(cv2.dilate(np.pad(el, 3).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0); R = r + 3
    fl = balkenflaeche(bild)
    # Hilfslinien links und rechts eines Kopfs zählen nicht als Störung
    flach = cv2.morphologyEx(bild.frei, cv2.MORPH_OPEN, np.ones((1, max(4, int(0.42 * ls))), np.uint8)); dick = cv2.morphologyEx(bild.frei, cv2.MORPH_OPEN, np.ones((max(3, int(round(0.49 * ls))), 1), np.uint8))
    frei = bild.frei & ~((flach > 0) & (dick == 0))
    def ringsum(x, y, g):
        """Papier um den Kopf; ist er selbst makellos und oben frei (unten kann eine Hilfslinie sein), darf seitlich mehr stehen (Hals eines schiefen Scans)"""
        v = float(frei[y - R:y + R + 1, x - R:x + R + 1][ring].mean())
        return v < 0.35 or v < 0.43 and g > 0.98 and float(frei[y - R:y - r, x - 3:x + 4].mean()) < 0.35
    for h in hh:
        if h.y1 - h.y0 < (1.5 if h.koepfe else 2.6) * ls:
            continue
        leer = not h.koepfe
        if leer and (bild.ck[int(h.y0):int(h.y1), max(0, int(h.x) - 2):int(h.x) + 3].any(1).mean() > 0.15 or not any(s.xs[0] + 2 * ls < h.x < s.xs[-1] - ls for s in bild.systeme)):
            continue
        seiten = {(-1 if k.x < h.x else 1) for k in h.koepfe} or {-1, 1}
        for sx in seiten:
            x = int(round(np.median([k.x for k in h.koepfe if (k.x < h.x) == (sx < 0)] or [h.x + sx * 0.6 * ls])))
            y = int(h.y0 - 0.4 * ls)
            werte = []
            while y <= h.y1 + 0.4 * ls:
                if R < y < bild.H - R - 1 and R < x < bild.W - R - 1 and all(abs(k.y - y) > 0.8 * ls for k in kk if abs(k.x - x) < 1.6 * ls):
                    t = bild.ink[y - r:y + r + 1, x - r:x + r + 1]; g = float(t[el].mean())
                    if g > (0.88 if leer else 0.86) and (not leer or min(y - h.y0, h.y1 - y) < 1.2 * ls) and not fl[y, x] and ringsum(x, y, g) and not bild.ck[y, x]:
                        werte.append((g, y))
                y += 1
            while werte:
                g, y = max(werte)
                nn = [q for _, q in werte if abs(q - y) < 0.8 * ls and _ >= g - 0.02]; y = int(np.mean(nn))
                k = Kopf(float(x), float(y))
                if lage(bild, k, bild.systeme):
                    k.hals = h; h.koepfe.append(k); kk.append(k); neu.append(k)
                    bild.nh[y - r:y + r + 1, x - r:x + r + 1][el] = True
                werte = [w for w in werte if abs(w[1] - y) > 0.9 * ls]
    return neu


def _kopf_bei(bild, kk, x0, x1, y0, y1, rand):
    """bester gefüllter Kopf in diesem Feld, der keinen bekannten überdeckt; am äußeren Rand ([rand] = -1 links, 1 rechts, 0 beide, -9 egal) muss Papier sein"""
    ls = bild.ls
    el = _ellipse(ls * 0.96); r = el.shape[0] // 2; best = None
    a = int(round(0.92 * ls)); h_ = max(1, int(0.22 * ls))
    for y in range(int(y0), int(y1) + 1):
        for x in range(int(x0), int(x1) + 1):
            if not (a + 2 < x < bild.W - a - 3 and r + 2 < y < bild.H - r - 3) or any(abs(k.x - x) < 0.95 * ls and abs(k.y - y) < 0.8 * ls for k in kk):
                continue
            g = float(bild.ink[y - r:y + r + 1, x - r:x + r + 1][el].mean())
            if g < 0.9 or best and g <= best[0] or bild.ck[y, x]:
                continue
            if any((bild.frei[y - h_:y + h_ + 1, x + sx * a - 1:x + sx * a + 2] & ~bild.ck[y - h_:y + h_ + 1, x + sx * a - 1:x + sx * a + 2]).mean() > 0.4 for sx in ((-1, 1) if rand == 0 else () if rand == -9 else (rand,))):
                continue
            best = (g, x, y)
    return best


def leere_haelse(bild, hh, kk):
    """Am Ende eines langen Halses ohne Kopf stehen zwei Köpfe beidseits (Sekunde), die mit einem Zeichen daneben verschmolzen sind"""
    ls = bild.ls; ck = bild.ck; bild.leer = []
    def balken_(x, y):
        z = bild.frei[y, max(0, x - int(3.4 * ls)):x + int(3.4 * ls)]
        return (np.convolve(z, np.ones(int(3.2 * ls)), "valid") >= 3.1 * ls).any()
    for h in hh:
        if h.koepfe or h.y1 - h.y0 < 4.5 * ls or any(abs(s.y(h.x, 0) - h.y0) < 0.6 * ls or abs(s.y(h.x, 4) - h.y1) < 0.6 * ls for s in bild.systeme if s.xs[0] - ls < h.x < s.xs[-1] + ls and (abs(s.y(h.x, 0) - h.y0) < 0.6 * ls and min(abs(o.y(h.x, 4) - h.y1) for o in bild.systeme) < 0.6 * ls)):
            continue
        for ende, r in ((h.y0, 1), (h.y1, -1)):
            for dy in (-0.5, 0.5):
                gefunden = []
                bild.ck = np.zeros_like(ck)
                for sx, d in ((-1, dy), (1, -dy)):
                    y = ende + r * 0.25 * ls + d * 0.5 * ls; x = h.x + sx * 0.58 * ls
                    f = _kopf_bei(bild, kk, x - 0.2 * ls, x + 0.2 * ls, y - 0.45 * ls, y + 0.45 * ls, sx if sx < 0 else -9)
                    if f: gefunden.append(f)
                bild.ck = ck
                if len(gefunden) == 2 and not any(balken_(x, y) for _, x, y in gefunden) and 0.3 * ls < (gefunden[0][2] - gefunden[1][2]) / (2 * dy) < 0.75 * ls:
                    neu = [Kopf(float(x), float(y)) for _, x, y in gefunden]
                    if all(lage(bild, k, bild.systeme) for k in neu):
                        for k in neu: k.hals = h; h.koepfe.append(k); kk.append(k)
                        bild.leer.append((round(h.x), [(int(k.x), int(k.y)) for k in neu]))
                    break
            if h.koepfe: break


def fahnenhaelse(bild, hh):
    """Der Bogen eines Fähnchens steht fast senkrecht und galt als Hals; sein Kopf (die zweite Seite einer Sekunde) gehört an den Hals links daneben"""
    ls = bild.ls
    for h in hh:
        if not h.koepfe or h.y1 - h.y0 > 5 * ls: continue
        for g in hh:
            if g is h or not 0.5 * ls < h.x - g.x < 1.25 * ls or not 0.5 * ls < h.y0 - g.y0 < 2.4 * ls or g.y1 < h.y1 - 1.5 * ls or g.y1 - g.y0 < 2.5 * ls or any(k.y - g.y0 < 1.8 * ls for k in g.koepfe): continue
            if all(abs(k.x - g.x) < 1.0 * ls and k.y < g.y1 + 0.8 * ls for k in h.koepfe):
                for k in h.koepfe: k.hals = g; g.koepfe.append(k)
                g.y1 = max(g.y1, max(k.y for k in h.koepfe)); h.koepfe = []; break


def sekunden(bild, hh, kk):
    """Bei einer Sekunde steht der zweite Kopf auf der anderen Seite des Halses; die Kopf-Ebene verschmilzt beide gern zu einem"""
    ls = bild.ls
    for h in hh:
        for k in list(h.koepfe):
            sx = 1 if k.x < h.x else -1
            if any((o.x - h.x) * sx > 0 and abs(o.y - k.y) < 0.8 * ls for o in h.koepfe):
                continue
            for dy in (-0.5, 0.5):
                x, y = h.x + sx * abs(k.x - h.x), k.y + dy * ls
                if not h.y0 - 0.8 * ls < y < h.y1 + 0.8 * ls:
                    continue
                f = _kopf_bei(bild, kk, x - 0.2 * ls, x + 0.25 * ls, y - 0.2 * ls, y + 0.2 * ls, sx)
                if f:
                    n = Kopf(float(f[1]), float(f[2]))
                    if lage(bild, n, bild.systeme):
                        n.hals = h; h.koepfe.append(n); kk.append(n)
                        break


def neben_vorzeichen(bild, hh, kk):
    """Köpfe, die nur ihr Vorzeichen verrät"""
    ls, neu = bild.ls, 0
    for x, y, w, h, soll in bild.kopf_fehlt:
        f = _kopf_bei(bild, kk, x + w + 0.5 * ls, x + w + 3.2 * ls, soll - 0.8 * ls, soll + 0.8 * ls, -1)
        if not f:
            continue
        n = Kopf(float(f[1]), float(f[2]))
        nah = [s for s in hh if 0.35 * ls < abs(s.x - n.x) < 0.95 * ls and s.y0 - 0.6 * ls < n.y < s.y1 + 0.6 * ls]
        if nah and lage(bild, n, bild.systeme):
            n.hals = min(nah, key=lambda s: (not s.koepfe, abs(s.x - n.x))); n.hals.koepfe.append(n); kk.append(n); neu += 1
    return neu


def _hilfslinien(bild, k, s):
    """Hilfslinien zwischen System [s] und Kopf [k]: ihre Höhen vom System weg; None, wenn eine fehlt"""
    ls = bild.ls
    oben = k.y < s.y(k.x, 2)
    rand = s.y(k.x, 0 if oben else 4)
    weit = (rand - k.y if oben else k.y - rand) / ls
    if weit < 0.75:
        return []
    funde = []
    H = bild.ink
    y, richtung = rand, -1 if oben else 1
    while True:
        ziel = y + richtung * ls
        if (ziel - k.y) * richtung > 0.42 * ls:
            return funde
        beste = None
        for d in range(-int(0.35 * ls), int(0.35 * ls) + 1):
            yy = int(round(ziel + d))
            if not 1 <= yy < bild.H - 1:
                continue
            # links und rechts des Kopfs muss die Linie überstehen; ist er selbst dort, zählt eine Seite
            def seite(a, b):
                a, b = max(0, int(round(k.x + a * ls))), int(round(k.x + b * ls))
                if b <= a:
                    return 0.0
                # Eine Hilfslinie ist dünn: darüber und darunter ist Papier (sonst Schrift, Vorzeichen oder der Kopf selbst)
                e = max(2, int(round(0.36 * ls)))
                dick = H[max(0, yy - e), a:b] & H[min(bild.H - 1, yy + e), a:b]
                return float((H[yy - 1:yy + 2, a:b].any(axis=0) & (dick == 0)).mean())
            li, re = seite(-1.0, -0.66), seite(0.66, 1.0)
            if abs(yy - k.y) > 0.85 * ls:      # abseits des Kopfs zählt der Strich auch weiter innen
                li, re = max(li, seite(-0.92, -0.45)), max(re, seite(0.45, 0.92))
            g = max(li, re) + 0.5 * min(li, re) - 0.02 * abs(d)
            if beste is None or g > beste[0]:
                beste = (g, yy)
        if beste is None or beste[0] < 0.75:
            return None
        # Mitte des Strichs, nicht sein Rand: Davon hängt ab, ob der Kopf auf oder über der Linie sitzt
        mitten = []
        for a, b in ((-0.98, -0.62), (0.62, 0.98)):
            for x in range(max(0, int(round(k.x + a * ls))), min(bild.W, int(round(k.x + b * ls)) + 1)):
                if not H[beste[1] - 1:beste[1] + 2, x].any():
                    continue
                o = u = beste[1] if H[beste[1], x] else beste[1] - 1 if H[beste[1] - 1, x] else beste[1] + 1
                while o > 0 and H[o - 1, x] and u - o < 0.5 * ls: o -= 1
                while u < bild.H - 1 and H[u + 1, x] and u - o < 0.5 * ls: u += 1
                if u - o < 0.45 * ls: mitten.append((o + u) / 2)
        y = float(np.median(mitten)) if len(mitten) >= 2 else beste[1]; funde.append(y)


def schluessel(bild):
    """Violin- und Bassschlüssel nach ihrer Größe: (x links, x rechts, System, "G"|"F")"""
    import cv2

    ls, out = bild.ls, []
    z = cv2.morphologyEx(bild.ck.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((int(0.5 * ls), int(0.5 * ls)), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    for i in range(1, n):
        x, y, w, h, area = st[i]
        sy = min(bild.systeme, key=lambda s: abs(s.y(x + w / 2, 2) - (y + h / 2)))
        if h > 5 * ls and 1.6 * ls < w < 3.6 * ls and abs(sy.y(x, 2) - (y + h / 2)) < 1.6 * ls:
            out.append((x, x + w, sy, "G"))
        elif 2.3 * ls < h < 4.2 * ls and 1.7 * ls < w < 3.6 * ls and abs(sy.y(x, 0) - y) < 0.9 * ls:
            out.append((x, x + w, sy, "F"))
    # Am Zeilenanfang steht immer einer; nur der Violinschlüssel ragt oben und unten aus dem System heraus
    for s in bild.systeme:
        a, b = int(s.xs[0] + 0.5 * ls), int(s.xs[0] + 4.6 * ls)
        o, u = s.y(a, 0), s.y(a, 4)
        voll = np.nonzero(bild.frei[int(o - ls):int(u + ls), a:a + int(1.2 * ls)].mean(0) > 0.6)[0]      # der Anfangsstrich selbst
        if len(voll): a += int(voll.max()) + 2; b = a + int(4.1 * ls)
        if bild.frei[int(o):int(u), a:b].sum() < 1.2 * ls * ls:
            continue
        hoch = bild.ink[max(0, int(o - 1.1 * ls)):int(o - 0.35 * ls), a:b].any(1).mean() > 0.8 and bild.ink[int(u + 0.35 * ls):int(u + 1.0 * ls), a:b].any(1).mean() > 0.8
        pk_ = [t for t in cv2.connectedComponentsWithStats(bild.frei[int(o - 0.3 * ls):int(o + 2.2 * ls), a + int(1.0 * ls):b], connectivity=8)[2][1:] if 0.15 * ls <= t[2] <= 0.6 * ls and 0.15 * ls <= t[3] <= 0.6 * ls]
        if any(abs(p[0] - q[0]) < 0.35 * ls and 0.6 * ls < q[1] - p[1] < 1.4 * ls for p in pk_ for q in pk_):
            hoch = False
        out = [c for c in out if not (c[2] is s and c[0] < b + ls)]
        sp = np.nonzero(bild.frei[int(o):int(u), a:b].any(0))[0]
        out.append((a + int(sp[0]), min(b, a + int(sp[0] + 3.2 * ls)), s, "G" if hoch else "F"))
    # Bassschlüssel mitten im Takt kennt die Ebene oft nicht: zwei Punkte links und rechts der zweiten Linie, davor der Bauch
    n, lab, st, mitte = cv2.connectedComponentsWithStats(bild.frei, connectivity=8)
    pk = [(float(mitte[i][0]), float(mitte[i][1])) for i in range(1, n) if 0.15 * ls <= st[i][2] <= 0.6 * ls and 0.15 * ls <= st[i][3] <= 0.6 * ls and st[i][4] > 0.03 * ls * ls]
    for s in bild.systeme:
        for x, y in pk:
            yl = s.y(x, 1)
            if not (s.xs[0] < x < s.xs[-1] and 0.2 * ls < yl - y < 0.8 * ls):
                continue
            if not any(abs(a - x) < 0.35 * ls and 0.2 * ls < b - yl < 0.8 * ls for a, b in pk):
                continue
            if any(a - ls < x < b + ls and t is s for a, b, t, _ in out):
                continue
            t = bild.frei[int(yl - 1.2 * ls):int(yl + 2.6 * ls), max(0, int(x - 2.9 * ls)):int(x - 0.25 * ls)]
            oben = t[:int(1.4 * ls)]; unten = t[int(2.2 * ls):]
            if bild.nh[int(yl - 1.2 * ls):int(yl + 1.6 * ls), int(x - 2.6 * ls):int(x + 1.2 * ls)].sum() > 0.35 * ls * ls:
                continue
            if t.sum() > 1.1 * ls * ls and oben.any(0).mean() > 0.55 and unten.sum() > 0.08 * ls * ls:
                out.append((int(x - 2.8 * ls), int(x + 0.3 * ls), s, "F"))
    # Die Schlüssel der Zeilenanfänge sind das Muster für alle anderen: vom selben Stempel, mitten in der Zeile manchmal etwas kleiner
    anfang = {id(s): s.xs[0] + 5.2 * ls for s in bild.systeme}
    vorn = [c for c in out if c[0] < anfang[id(c[2])]]
    mitte_ = [c for c in out if c[0] >= anfang[id(c[2])]]
    fl = balkenflaeche(bild)
    for art, oben, unten in (("F", 0.3, 3.6), ("G", 1.3, 5.2)):
        bb = []
        for a, b, s, c in vorn:
            if c == art:
                y = int(s.y(a, 0) - oben * ls); t = bild.frei[max(0, y):y + int((oben + unten) * ls), a:a + int(2.7 * ls)]
                if t.shape == (int((oben + unten) * ls), int(2.7 * ls)): bb.append(t.astype(np.float32))
        if len(bb) < 2:
            continue
        # aufeinanderlegen: das Stück, das den anderen am ähnlichsten ist, gibt die Lage vor
        d_ = int(0.5 * ls)
        def legen(l, b):
            q = cv2.matchTemplate(cv2.copyMakeBorder(b, d_, d_, d_, d_, cv2.BORDER_CONSTANT), l, cv2.TM_CCORR_NORMED)
            _, g, _, (u, v) = cv2.minMaxLoc(q)
            return g, cv2.copyMakeBorder(b, d_, d_, d_, d_, cv2.BORDER_CONSTANT)[v:v + l.shape[0], u:u + l.shape[1]]
        leit = max(bb, key=lambda l: sum(sorted((legen(l, b)[0] for b in bb), reverse=True)[:max(2, len(bb) // 2 + 1)]))
        bb = [b for g, b in (legen(leit, b) for b in bb) if g > 0.6]
        m = cv2.GaussianBlur(np.median(bb, 0) if len(bb) > 2 else np.mean(bb, 0), (3, 3), 0)
        fund = []
        for f in (1.0, 0.85, 0.72):
            t = cv2.resize(m, None, fx=f, fy=f) if f < 1 else m
            if t.max() <= 0: continue
            q = cv2.matchTemplate(cv2.GaussianBlur(bild.frei.astype(np.float32), (3, 3), 0), t, cv2.TM_CCOEFF_NORMED)
            for s in bild.systeme:
                for x in range(int(anfang[id(s)] - 0.5 * ls), int(s.xs[-1] - t.shape[1])):
                    # auf der Tonhöhe, die er bezeichnet: F-Linie bzw. G-Linie bleibt beim Verkleinern an ihrem Platz
                    linie = 1 if art == "F" else 3
                    y = int(s.y(x, linie) - (linie * ls + oben * ls) * f)
                    if not 3 <= y < q.shape[0] - 4: continue
                    g = float(q[y - 3:y + 4, x].max())
                    if g <= (0.45 if any(c[2] is s and c[3] == art and abs(c[0] - x) < ls for c in mitte_) else 0.6): continue
                    # gleich viel Tinte wie das Muster, und keine Notenköpfe darin
                    n = bild.frei[max(0, y):y + t.shape[0], x:x + t.shape[1]].sum() / t.sum()
                    if art == "F" and fl[max(0, y):y + t.shape[0], x:x + t.shape[1]].mean() > 0.12: continue
                    if 0.7 < n < 1.5 and (g > 0.7 or bild.nh[max(0, y):y + t.shape[0], x:x + t.shape[1]].mean() < 0.06): fund.append((g, x, x + t.shape[1], s))
        klar = []
        for g, a, b, s in sorted(fund, key=lambda t: -t[0]):
            if not any(c[2] is s and a < c[1] and b > c[0] for c in klar): klar.append((a, b, s, art))
        mitte_ = [c for c in mitte_ if c[3] != art] + klar
    return sorted(vorn + mitte_, key=lambda c: c[0])


def ohne_schluessel(kk, ss, ls):
    return [k for k in kk if not any(a - 0.5 * ls <= k.x <= b + 0.5 * ls and s.y(k.x, 0) - 2.5 * ls < k.y < s.y(k.x, 4) + 2.3 * ls for a, b, s, _ in ss)]


def lage(bild, k, systeme):
    """System und Stufe (0 = unterste Linie, 1 = Zwischenraum darüber …) eines Kopfs"""
    ls, kand = bild.ls, []
    for s in systeme:
        if not s.xs[0] - 3 * ls <= k.x <= s.xs[-1] + 3 * ls:
            continue
        o, u = s.y(k.x, 0), s.y(k.x, 4)
        weit = max(o - k.y, k.y - u, 0) / ls
        if weit > 8.5:
            continue
        h = _hilfslinien(bild, k, s)
        if h is None and weit > 1.4:
            kand.append((100 + weit, s, None)); continue
        kand.append((weit * (0.35 if h else 1.0), s, h or []))
    if not kand:
        return False
    _, s, h = min(kand, key=lambda c: c[0])
    k.sy = s
    o, u, g = s.y(k.x, 0), s.y(k.x, 4), s.gap(k.x)
    if h:
        n = len(h)
        ab = (h[-1] - k.y) / g if k.y < o else (k.y - h[-1]) / g
        drauf = ab < 0.27
        k.stufe = 8 + 2 * n + (0 if drauf else 1) if k.y < o else -2 * n - (0 if drauf else 1)
        k.linien = h
    else:
        k.stufe = int(round((u - k.y) / (g / 2)))
    return True


ALTER = {"kreuz": 1, "be": -1, "aufloes": 0, "doppelkreuz": 2, "doppelbe": -2}


def kein_be(bild, k, cx, f=1.0):
    """Ein ♭ endet kurz unter der Tonhöhe. Steht tiefer noch Tinte, ist es ♮ oder ♯; liefert dann dieses, sonst None"""
    import vomblatt_eye

    ls = bild.ls * f; t = bild.frei[int(k.y + 1.0 * ls):int(k.y + 1.5 * ls), max(0, int(cx - 0.7 * ls)):int(cx + 0.7 * ls) + 1] > 0
    if t.size == 0 or t.any(1).mean() < 0.7: return None
    pp = [q for q in (vomblatt_eye.vor_patch(bild.gray, cx + a * ls, k.y + b * ls, ls, ls) for a in (-0.2, 0, 0.2) for b in (-0.3, 0, 0.3)) if q is not None]
    if not pp: return None
    w = {a: sum(float(pr[a]) for _, _, pr in vomblatt_eye.lesen("vor", pp)) for a in ("kreuz", "aufloes")}
    bild.kein_be.append((int(k.x), int(k.y), {a: round(v, 2) for a, v in w.items()}))
    return max(w, key=w.get) if max(w.values()) > 0.3 else None


def vorzeichen(bild, kk):
    """
    Jedes Zeichen der Vorzeichen-Ebene gehört genau einem Kopf rechts davon. Was es ist, sagt das Netz; ob es auf der Höhe des Kopfs sitzt, das Bild.
    Setzt [Kopf.vz] und liefert alle Zeichen (auch die ohne Kopf) als [Zeichen].
    """
    import cv2
    import vomblatt_eye

    ls = bild.ls
    m = bild.ck.astype(np.uint8)
    for a, b, s, art in bild.schluessel:
        m[max(0, int(s.y(a, 0) - 2.4 * ls)):int(s.y(a, 4) + 2 * ls), max(0, int(a - 0.2 * ls)):int(b + 0.3 * ls)] = 0
    n, lab, st, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.3 * ls)), 3), np.uint8)), connectivity=8)
    stuecke = [tuple(int(v) for v in st[i][:4]) for i in range(1, n) if st[i][4] > 0.25 * ls * ls and st[i][3] > 0.9 * ls and st[i][2] < 3.2 * ls]
    paare, bilder = [], []
    for i, (x, y, w, h) in enumerate(stuecke):
        for k in kk:
            weg = (k.x - 0.6 * ls - (x + w)) / ls
            if not (-0.45 < weg < 5.5 and y - 0.25 * ls < k.y < y + h + 0.25 * ls):
                continue
            for cx in {x + w / 2} if w < 1.5 * ls else {x + 0.55 * ls, x + w / 2, x + w - 0.55 * ls}:
                # gedruckt sitzt das Zeichen nicht immer genau auf der Höhe des Kopfs; einzelne werden in ihrer eigenen Mitte angesehen
                for cy in {k.y} if h > 4.4 * ls else {k.y, y + 0.5 * h, y + 0.68 * h} | {y + 0.4 * h}:
                    q = vomblatt_eye.vor_patch(bild.gray, cx, cy, ls, ls)
                    if q is not None:
                        paare.append((i, k, cx, weg)); bilder.append(q)
    wahl = []
    for (i, k, cx, weg), (_, _, pr) in zip(paare, vomblatt_eye.lesen("vor", bilder)):
        x, y, w, h = stuecke[i]
        for art in ALTER:
            g = pr[art]
            if g < 0.25:
                continue
            ab = 0.0
            if h < 4.4 * ls:      # ein einzelnes Zeichen: Kreuz und Auflöser sitzen mittig, der Bauch des ♭ im unteren Drittel
                soll = y + (0.72 if "be" in art else 0.43 if art == "kreuz" and h > 2.7 * ls else 0.5) * h      # der untere Strich des ♯ ist oft länger
                ab = abs(k.y - soll) / ls
                if ab > 1.45:
                    continue
            wahl.append((g - 0.4 * ab - 0.05 * max(0, weg), i, k, art, cx, g))
    belegt, out = {}, []
    for v, i, k, art, cx, g in sorted(wahl, key=lambda t: -t[0]):
        if k.vz is not None or any(abs(cx - a) < 0.8 * ls and abs(k.y - b) < 1.5 * ls for a, b in belegt.get(i, [])) or stuecke[i][3] < 4.4 * ls and stuecke[i][2] < 1.5 * ls and i in belegt:
            continue
        if art == "be": art = kein_be(bild, k, cx) or art
        k.vz = art; belegt.setdefault(i, []).append((cx, k.y))
        z = Zeichen(art, stuecke[i], g); z.sy = k.sy; out.append(z)
    # Klar gelesene Zeichen ohne Kopf: Rechts davon muss einer stehen
    bild.kopf_fehlt = []
    for i, (x, y, w, h) in enumerate(stuecke):
        if i in belegt or w > 1.7 * ls or not 1.9 * ls < h < 4.4 * ls:
            continue
        sehen = [q for q in (vomblatt_eye.vor_patch(bild.gray, x + w / 2, y + e * h, ls, ls) for e in (0.42, 0.5, 0.58, 0.72)) if q is not None]
        art, g = max(((a, g) for a, g, _ in vomblatt_eye.lesen("vor", sehen) if a != "nichts"), key=lambda t: t[1], default=("nichts", 0))
        if g < 0.97 or any(a - 0.4 * ls < x + w / 2 < b + 0.4 * ls and abs(y + h / 2 - s.y(x, 2)) < 3 * ls for a, b, s, _ in bild.schluessel):
            continue
        bild.kopf_fehlt.append((x, y, w, h, y + (0.72 if "be" in art else 0.5) * h))
    bild.vorzeichen_ohne = [b for i, b in enumerate(stuecke) if i not in belegt]
    return out


def verbinden(bild, striche, kk):
    """Köpfe an ihre Hälse hängen; Striche ohne Kopf bleiben übrig (Taktstriche, Vorzeichen …)"""
    ls = bild.ls
    hh = [Hals(*s) for s in striche]
    for k in kk:
        kand = []
        for h in hh:
            dx = abs(h.x - k.x) / ls
            if dx > 1.0 or not h.y0 - 0.5 * ls <= k.y <= h.y1 + 0.5 * ls:
                continue
            rechts = h.x > k.x
            # Hals rechts am Kopf geht nach oben, links nach unten – oder läuft durch (Akkord über mehrere Systeme)
            laenge = (k.y - h.y0 if rechts else h.y1 - k.y) / ls
            gegen = (h.y1 - k.y if rechts else k.y - h.y0) / ls
            # Hals einer Sekunde: Kopf auf der anderen Seite
            strafe = abs(dx - 0.55) + (0.0 if max(laenge, gegen) > 1.2 else 1.0) + (0.15 if laenge < 1.0 else 0.0)
            if h.y1 - h.y0 < 3 * ls: strafe += 0.2      # eher die Kante eines Fähnchens
            if laenge >= 1.0:      # in seiner Richtung ist es wirklich ein Strich und kein blasser Rest
                a, b = (h.y0, k.y - 0.5 * ls) if rechts else (k.y + 0.5 * ls, h.y1)
                sp = bild.ink[int(a):int(b) + 1, max(0, int(h.x) - 1):int(h.x) + 3].any(1)
                if sp.size: strafe += 0.3 * max(0.0, 0.8 - float(sp.mean()))
            kand.append((strafe, h))
        if len(kand) > 1:       # neben einem langen Hals ist ein kurzer Strich eher der Rest eines Vorzeichens oder der Hilfslinien
            lang = max(h.y1 - h.y0 for _, h in kand)
            kand = [(st + (0.12 if h.y1 - h.y0 < 0.6 * lang else 0.0), h) for st, h in kand]
        if kand:
            st, h = min(kand, key=lambda c: c[0])
            if st < 0.75:
                k.hals = h; h.koepfe.append(k)
    neu = []
    # Zwei Stimmen auf denselben Köpfen: rechts geht ein Hals nach oben, links einer nach unten
    for h in hh:
        for k in kk:
            g = k.hals
            if g is None or g is h or k in h.koepfe or not 0.35 * ls < abs(h.x - k.x) < 0.78 * ls or (h.x - k.x) * (g.x - k.x) >= 0:
                continue
            ab, auf = (h, g) if h.x < k.x else (g, h)
            if not (ab.y0 - 0.5 * ls <= k.y <= ab.y1 - 2.2 * ls and auf.y0 + 2.2 * ls <= k.y <= auf.y1 + 0.5 * ls):
                continue
            # der Hals fängt an diesem Akkord an
            if ab.y0 > k.y - 2.2 * ls and auf.y1 < k.y + 2.2 * ls and bild.ink[int(k.y + 0.6 * ls):int(k.y + 2.2 * ls), int(ab.x) - 1:int(ab.x) + 3].any(1).mean() > 0.85:
                h.koepfe.append(k)
    for h in hh:
        if not h.koepfe:
            continue
        kk_ = sorted(h.koepfe, key=lambda k: k.y)
        rechts = {k: h.x > k.x for k in kk_}   # Hals rechts vom Kopf
        def sekunde(k, seite):
            return any(o is not k and abs(o.y - k.y) < 0.75 * ls and rechts[o] == seite for o in kk_)
        hoch, tief = kk_[0], kk_[-1]
        auf = [k for k in kk_ if rechts[k]]; ab = [k for k in kk_ if not rechts[k]]
        if auf and ab and max(k.y for k in auf) <= min(k.y for k in ab) + 0.8 * ls and hoch.y - h.y0 > 1.8 * ls and h.y1 - tief.y > 1.8 * ls:
            # zwei Stimmen in einer Flucht: die obere hat ihren Hals nach oben, die untere nach unten
            g = Hals(h.x, min(k.y for k in ab), h.y1); g.koepfe = ab
            for k in ab:
                if k.hals is h: k.hals = g
            h.koepfe = auf; h.y1 = max(k.y for k in auf); neu.append(g)
            continue
        # Über den äußersten Kopf hinaus geht der Hals nur auf seiner richtigen Seite weiter
        if rechts[tief] and not sekunde(tief, False):
            h.y1 = tief.y
        if not rechts[hoch] and not sekunde(hoch, True):
            h.y0 = hoch.y
        if rechts[tief] and sekunde(tief, False) or not rechts[hoch] and sekunde(hoch, True):
            if hoch.y - h.y0 > h.y1 - tief.y: h.y1 = tief.y
            else: h.y0 = hoch.y
    return hh + neu


def faehnchen(bild, hh):
    """Fähnchen an Hälsen ohne Balken: wie oft kreuzt dicht rechts neben dem freien Ende etwas"""
    ls = bild.ls
    for h in hh:
        if not h.koepfe or h.links or h.rechts:
            continue
        oben = min(k.y for k in h.koepfe) - h.y0; unten = h.y1 - max(k.y for k in h.koepfe)
        if max(oben, unten) < 1.2 * ls:
            continue
        auf = oben > unten
        a, b = (h.y0 - 0.2 * ls, min(h.y0 + 2.9 * ls, min(k.y for k in h.koepfe) - 0.55 * ls)) if auf else (max(h.y1 - 2.9 * ls, max(k.y for k in h.koepfe) + 0.55 * ls), h.y1 + 0.2 * ls)
        zahl, rand_ = [], []
        for d in (0.3, 0.38, 0.46, 0.54):
            x = int(round(h.x + d * ls))
            if x >= bild.W:
                continue
            s = bild.frei[max(0, int(a)):int(b) + 1, x].astype(int)
            z = np.diff(np.concatenate([[0], s, [0]]))
            ll = [(p, q) for p, q in zip(np.nonzero(z == 1)[0], np.nonzero(z == -1)[0])]
            zus = []
            for p, q in ll:
                if zus and p - zus[-1][1] <= max(2, 0.17 * ls): zus[-1][1] = q
                else: zus.append([p, q])
            zahl.append(sum(q - p >= 2 for p, q in zus))
            rand_ += [(p + q) / 2 for p, q in zus if 2 <= q - p < 0.28 * ls and (q < 0.6 * ls if auf else p > len(s) - 0.6 * ls)]
        n = int(np.median(zahl)) if zahl else 0
        if n > 1 and len(rand_) >= 3 and np.ptp(rand_) < 0.09 * ls: n -= 1      # waagrecht und dünn gleich am Ende: der Rest einer Notenlinie
        sp = fahnenspuren(bild, h, auf)
        if sp is not None:
            if querstriche(bild, h): h.faehnchen = sp
            elif sp: h.faehnchen = min(4, max(sp, n))
            else: h.faehnchen = int(n > 0 and fahnenspuren(bild, h, auf, True) > 0)
            continue
        h.faehnchen = max(0, min(4, n - h.trem))
    for h in hh:
        if not h.koepfe:
            continue
        h.striche = []
        t = querstriche(bild, h)
        if t:
            h.trem = t
            for name in ("links", "rechts"):
                setattr(h, name, [a for a in getattr(h, name) if a[1] > 1.3 or not any(p - 0.75 * ls < a[0] < r + 0.1 * ls for p, r in h.striche)])
        if not (h.links or h.rechts) and t < 3 and (t or not h.faehnchen) and fahne(bild, h):
            h.faehnchen = 3 - t if 0 < t < 3 else 1


def fahnenspuren(bild, h, auf, mild=False):
    """Fähnchen als Spuren: jedes beginnt am Hals und entfernt sich nach rechts vom freien Ende; Notenlinien, Balken und Tremolostriche tun das nicht"""
    ls = bild.ls; ff = np.arange(0.2, 1.0, 0.06)
    if h.x + ls >= bild.W or h.x < 1: return None
    kopf = (min(k.y for k in h.koepfe) - h.y0 if auf else h.y1 - max(k.y for k in h.koepfe)) / ls
    spuren = []
    for f in ff:
        x = int(round(h.x + f * ls)); o, u = (h.y0 - 0.2 * ls, h.y0 + 4.4 * ls) if auf else (h.y1 - 4.4 * ls, h.y1 + 0.2 * ls)
        c = bild.frei[max(0, int(o)):int(u) + 1, x] > 0
        if not auf: c = c[::-1]
        for p, r in _laeufe(c, 2):
            a, b = p / ls - 0.2, r / ls - 0.2
            if b - a > 1.05: continue
            g = [s for s in spuren if s[-1][0] < f and f - s[-1][0] < (0.4 if mild else 0.27) and -0.1 <= a - s[-1][1] <= 2.2 * (f - s[-1][0]) + 0.25 and b - s[-1][2] >= -0.17]
            if g: min(g, key=lambda s: abs(a - s[-1][1])).append((f, a, b))
            else: spuren.append([(f, a, b)])
    gut = []
    for s in spuren:
        w, st = s[-1][0] - s[0][0], (s[-1][1] + s[-1][2] - s[0][1] - s[0][2]) / 2
        if len(s) >= (4 if mild else 5) and s[0][0] < 0.55 and w >= (0.23 if mild else 0.35) and st >= (0.15 if mild else 0.3) and 0.45 <= st / w <= 2.4 and s[0][1] < min(2.6, kopf - 0.4): gut.append(s[0][1])
    gut.sort()
    return sum(1 for i, a in enumerate(gut) if i == 0 or a - gut[i - 1] > 0.45)


def _laeufe(sp, mindest):
    d = np.diff(np.concatenate([[0], sp.astype(int), [0]]))
    return [(int(p), int(q)) for p, q in zip(np.nonzero(d == 1)[0], np.nonzero(d == -1)[0]) if q - p >= mindest]


def querstriche(bild, h):
    """Tremolostriche: kurze dicke Striche, die links am Hals tiefer stehen als rechts"""
    ls = bild.ls
    o, u = min(k.y for k in h.koepfe), max(k.y for k in h.koepfe); auf = o - h.y0 > h.y1 - u
    y0, y1 = (h.y0 + 0.1 * ls, o - 0.5 * ls) if auf else (u + 0.5 * ls, h.y1 - 0.1 * ls)
    if y1 - y0 < 0.9 * ls or h.x < ls or h.x > bild.W - 2 * ls:
        return 0
    a = int(y0); beste = 0; h.striche = []
    for dx in (0.35, 0.45):
        li = _laeufe(bild.frei[a:int(y1) + 1, int(round(h.x - dx * ls))], 0.5 * ls); re = _laeufe(bild.frei[a:int(y1) + 1, int(round(h.x + dx * ls))], 0.3 * ls); n, dick = 0, False; neben = []
        for p, q in li:
            if q - p > 3.2 * ls or bild.ck[a + p:a + q, int(h.x - 0.6 * ls):int(h.x)].mean() > 0.3: continue
            aussen = bild.frei[a + p:a + q, max(0, int(h.x - 1.15 * ls)):int(h.x - 0.95 * ls)].any(1).mean()
            if aussen < 0.5 and any(0.05 * ls < (p + q) / 2 - (r + s) / 2 < 0.75 * ls or r <= p - 0.05 * ls and s > p and q - p > ls for r, s in re): n += 1 if q - p < 1.2 * ls else 2 if q - p < 2.0 * ls else 3; dick |= q - p > 0.57 * ls; neben.append((p, q, True))
            elif aussen < 0.5 and 0.5 * ls <= q - p < 0.95 * ls: neben.append((p, q, False))
        # links gibt es keine Fähnchen: ein ebenso dicker Strich dicht daneben gehört dazu, auch wenn er rechts mit dem Fähnchen verschmilzt
        n += sum(not g and any(h_ and 0 < max(p - s, r - q) < 0.5 * ls for r, s, h_ in neben) for p, q, g in neben)
        if n > beste and (dick or n > 1): h.striche = [(a + p, a + q) for p, q, _ in neben]
        beste = max(beste, n if dick or n > 1 else 0)      # ein einzelner dünner Strich ist eher eine Hilfslinie
    return min(4, beste)


def tremoloregel(bild, hh):
    """Ein Heft schreibt alle Tremoli gleich schnell: Striche und Fähnchen oder Balken ergeben zusammen immer dieselbe Zahl"""
    werte = lambda h: max(sum(a[3] for a in h.links), sum(a[3] for a in h.rechts))
    alle = [(h, h.trem, h.faehnchen, werte(h)) for h in hh if h.koepfe and h.trem]
    def dritter(h):       # was als Fähnchen gilt, ist der letzte Strich: er ragt auch links über den Hals
        ls = bild.ls; o, u = min(k.y for k in h.koepfe), max(k.y for k in h.koepfe); auf = o - h.y0 > h.y1 - u
        a, b = (h.y0 - 0.6 * ls, o - 0.6 * ls) if auf else (u + 0.6 * ls, h.y1 + 0.6 * ls); n = []
        for dx in (-0.45, -0.35, 0.35, 0.45):
            c = bild.frei[max(0, int(a)):int(b) + 1, int(round(h.x + dx * ls))] > 0
            ll = _laeufe(c, int(0.3 * ls)); n.append(max((sum(1 if q - p < 1.15 * ls else 2 for p, q in ll if p >= p0 and q < p0 + 2.9 * ls) for p0, _ in ll), default=0))
        return min(n) >= 3 or sorted(n)[1] >= 3
    if len(alle) < 5 or sum(t + f + b == 3 for _, t, f, b in alle) < 0.5 * len(alle):
        return
    for h, t, f, b in alle:
        if t == 2 and not b and dritter(h): h.trem, h.faehnchen = 3, 0; continue
        if t + f + b == 3 or t >= 3 and not b: continue
        if b: h.trem = max(0, 3 - b)
        elif t < 3: h.faehnchen = 3 - t


def fahne(bild, h):
    """Ein Fähnchen entfernt sich vom freien Ende, je weiter rechts es steht"""
    ls = bild.ls
    o, u = min(k.y for k in h.koepfe), max(k.y for k in h.koepfe); auf = o - h.y0 > h.y1 - u
    y0, y1 = (h.y0 - 0.2 * ls, min(h.y0 + 3.4 * ls, o - 0.45 * ls)) if auf else (max(h.y1 - 3.4 * ls, u + 0.45 * ls), h.y1 + 0.2 * ls)
    f = bild.frei[max(0, int(y0)):int(y1) + 1, int(round(h.x)):int(round(h.x)) + int(2 * ls)]
    if max(o - h.y0, h.y1 - u) < 1.2 * ls or f.shape[1] < int(2 * ls) or len(f) < 4:
        return False
    if not auf: f = f[::-1]
    an = []
    for j, dx in enumerate(np.arange(0.55, 1.3, 0.075)):
        r = [p for p, q in _laeufe(f[:, int(round(dx * ls))], 2) if 0.55 * ls <= p < 2.3 * ls]
        if r: an.append((j, r[0] / ls))
    return len(an) >= 3 and sum(j < 4 for j, _ in an) >= 2 and an[-1][1] - an[0][1] >= 0.07 and all(b[1] >= a[1] - 0.12 for a, b in zip(an, an[1:]))


def _entdoppelt(ll, ls):
    out = []
    for a in sorted(ll, key=lambda a: -a[1]):
        if all(abs(a[0] - b[0]) > 0.6 * ls for b in out):
            out.append(a)
    return out


def balken(bild, hh):
    """Balken, Balkenstücke und Tremolostriche an jedem Hals"""
    import cv2

    ls = bild.ls
    # Balken sind dicker als jede Notenlinie: aus der ganzen Tinte, damit ein Balken auf einer Linie nicht zerfressen wird
    m = bild.ink.copy()
    kopf = cv2.dilate(bild.nh.astype(np.uint8), np.ones((3, 3), np.uint8))
    m[(kopf > 0) | bild.ck] = 0
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((1, 3), np.uint8))
    dick = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((max(3, int(round(0.42 * ls))), 1), np.uint8))
    dick = cv2.morphologyEx(dick, cv2.MORPH_OPEN, np.ones((1, max(4, int(round(0.5 * ls)))), np.uint8))
    bild.dick = dick

    def laeufe(x, y0, y1):
        a, b = max(0, int(y0)), min(bild.H, int(y1) + 1)
        x = int(round(x))
        if not 0 <= x < bild.W or b - a < 2:
            return []
        s = dick[a:b, x]
        d = np.diff(np.concatenate([[0], s, [0]]).astype(int))
        return [(a + p, a + q) for p, q in zip(np.nonzero(d == 1)[0], np.nonzero(d == -1)[0])]

    def folgen(x, y, dx):
        """wie weit läuft der Balken ab (x, y) in Richtung dx"""
        weit, steig = 0, 0.0
        x = int(round(x)); yy = float(y)
        spur = [yy]
        while True:
            xn = x + dx
            if not 0 <= xn < bild.W:
                break
            a, b = int(round(yy - 0.22 * ls)), int(round(yy + 0.22 * ls)) + 1
            s = np.nonzero(dick[max(0, a):b, xn])[0]
            if not len(s):
                s2 = np.nonzero(dick[max(0, a):b, min(bild.W - 1, max(0, xn + dx))])[0]
                if not len(s2):
                    if any(o.box[0] - 3 <= xn <= o.box[0] + o.box[2] + 3 and o.box[1] - 3 <= yy <= o.box[1] + o.box[3] + 3 for o in bild.wellen):
                        x = xn; weit += 1; continue      # die Welle kreuzt den Balken und wurde herausgenommen
                    break
                s = s2
            neu = max(0, a) + float(s.mean())
            yy += float(np.clip(neu - yy, -0.6, 0.6)) * 0.6
            x = xn; weit += 1
            if weit > 40 * ls:
                break
        return weit, yy

    d = max(3, int(round(0.33 * ls)))
    for h in hh:
        if not h.koepfe:
            continue
        for seite, dx in ((h.links, -1), (h.rechts, 1)):
            # an mehreren Stellen dicht neben dem Hals nachsehen: Lage und Dicke, zwei verschmolzene Balken sind dicker
            proben = [laeufe(h.x + dx * (d + j), h.y0 - 0.25 * ls, h.y1 + 0.25 * ls) for j in range(0, max(3, int(0.35 * ls)))]
            for o, u in proben[len(proben) // 2]:
                m_ = (o + u) / 2; dicken = [q - p for pr in proben for p, q in pr if p - 1 <= m_ <= q + 1]
                if len(dicken) < 0.6 * len(proben):
                    continue
                t = float(np.median(dicken)) / ls
                if t < 0.38 or t < 0.58 and any(abs(s.y(h.x, z) - m_) < 0.3 * ls for s in bild.systeme for z in range(5)):
                    continue
                anzahl = 1 + (t > 1.175) + (t > 2.35) + (t > 3.2)
                weit, ye = folgen(h.x + dx * d, m_, dx)
                if anzahl == 2 and t < 1.5:      # ein Balken, der hier auf einer Notenlinie liegt: weiter hinten ist er wieder einfach
                    ll = [[q - p for p, q in laeufe(h.x + dx * v * weit, min(m_, ye) - 1.3 * ls, max(m_, ye) + 1.3 * ls)] for v in (0.4, 0.5, 0.6, 0.7)]
                    if sum(len(l) == 1 and l[0] < 1.1 * ls for l in ll) >= 3: anzahl = 1
                if anzahl == 2:      # ein Balkenstück liegt dicht am durchgehenden Balken: jeder läuft für sich
                    einzeln = [(y, *folgen(h.x + dx * d, y, dx)) for y in (m_ - max(0.33, (t - 0.64) / 2) * ls, m_ + max(0.33, (t - 0.64) / 2) * ls)]
                    if min(e[1] for e in einzeln) > weit + 0.8 * ls:
                        weit, ye = min(e[1] for e in einzeln), sum(e[2] for e in einzeln) / 2
                    elif max(e[1] for e in einzeln) > weit + 0.8 * ls:
                        seite += [(y, (w + d) / ls, ye_, 1) for y, w, ye_ in einzeln]; continue
                seite.append((m_, (weit + d) / ls, ye, anzahl))
        # Tremolostriche: kurz und zu beiden Seiten
        li, re = list(h.links), list(h.rechts)
        for a in li:
            for b in re:
                if a[1] < 1.15 and b[1] < 1.15 and abs(a[0] - b[0]) < 0.5 * ls and a in h.links and b in h.rechts and not any(abs((a[0] + b[0]) / 2 - y) < 0.3 * ls for k in h.koepfe for y in (k.linien or ())):
                    h.links.remove(a); h.rechts.remove(b); h.trem += max(a[3], b[3]); break
    # Ein Balken reicht bis zu einem anderen Hals; Balkenstücke zählen nur dicht neben einem solchen (sonst sind es Hilfslinien)
    mit = [h for h in hh if h.koepfe]
    lang = {}
    for h in mit:
        for name, dx in (("links", -1), ("rechts", 1)):
            gut = []
            for a in getattr(h, name):
                ziel = h.x + dx * a[1] * ls
                if a[1] > 1.2 and any(o is not h and (h.x < o.x <= ziel + 0.6 * ls if dx > 0 else ziel - 0.6 * ls <= o.x < h.x) and o.y0 - 1.6 * ls <= a[2] <= o.y1 + 1.6 * ls for o in mit):
                    gut.append(a)
            lang[h, name] = gut
    # Ein Balken, der bis zum anderen Hals läuft, gehört auch diesem
    ergaenzt = set()
    for h in mit:
        for name, dx, gegen in (("links", -1, "rechts"), ("rechts", 1, "links")):
            for a in list(lang[h, name]):
                ziel = h.x + dx * a[1] * ls
                for o in mit:
                    if o is h or abs(o.x - ziel) > 0.7 * ls or not (min(o.y0, o.y1) - 0.5 * ls <= a[2] <= o.y1 + 0.5 * ls):
                        continue
                    if not lang[o, gegen] or (o, gegen) in ergaenzt:
                        lang[o, gegen].append((a[2], a[1], a[0], a[3])); ergaenzt.add((o, gegen))
    for h in mit:
        haupt = lang[h, "links"] + lang[h, "rechts"]
        for name in ("links", "rechts"):
            kurz = [a for a in getattr(h, name) if a not in lang[h, name] and 0.55 <= a[1] <= 2.2 and any(0.3 * ls < abs(a[0] - g[0]) < 2.1 * ls for g in haupt)
                    and not any(abs(a[0] - y) < 0.3 * ls for k in h.koepfe for y in (k.linien or ()))]
            setattr(h, name, _entdoppelt(lang[h, name] + kurz, ls))
        # Alle Köpfe auf einer Seite: Die Balken liegen am freien Ende, dicht hintereinander. Weiter drinnen sind es Schrift und Notenlinien
        o, u = min(k.y for k in h.koepfe), max(k.y for k in h.koepfe)
        if max(o - h.y0, h.y1 - u) > 2.5 * ls and min(o - h.y0, h.y1 - u) < 0.8 * ls:
            auf = o - h.y0 > h.y1 - u; ende = h.y0 if auf else h.y1; vor = 0.0
            weg_ = lambda a: (a[0] - ende) / ls * (1 if auf else -1)
            grenze = 4.0
            for a in sorted(h.links + h.rechts, key=weg_):
                if weg_(a) - vor > grenze + 0.45 * a[3]: break
                vor = weg_(a) + 0.45 * (a[3] - 1); grenze = 0.95
            else: vor = 99.0
            h.links = [a for a in h.links if weg_(a) <= vor + 0.05]; h.rechts = [a for a in h.rechts if weg_(a) <= vor + 0.05]


def taktstriche(bild, reihe, hh):
    """
    Taktstriche einer Zeile: (x, oberstes System, unterstes System). Sie laufen von der obersten Linie eines Systems bis zur untersten eines
    anderen; hängt ein Kopf daran, ist es ein Hals. Hören Systeme mitten in der Zeile auf, laufen spätere Striche nur durch die übrigen.
    """
    import cv2

    ls = bild.ls
    dunkel = cv2.dilate((bild.gray < 190).astype(np.uint8), np.ones((1, 5), np.uint8))
    funde = []
    ss = reihe.systeme
    a, b = int(min(s.xs[0] for s in ss) - ls), int(max(s.xs[-1] for s in ss) + ls)
    haelse = [h for h in hh if h.koepfe]
    for x in range(max(1, a), min(bild.W - 1, b)):
        da = [i for i, s in enumerate(ss) if s.xs[0] - ls <= x <= s.xs[-1] + ls]
        if not da:
            continue
        for i, j in ((da[0], da[-1]),):
            if j == i and len(ss) > 1:
                continue
            o, u = int(ss[i].y(x, 0)), int(ss[j].y(x, 4))
            sp = dunkel[max(0, o):u + 1, x]
            if sp.size and sp.mean() > 0.9:
                funde.append((x, i, j))
    zus = []
    for f in funde:
        if zus and f[0] - zus[-1][-1][0] <= 0.8 * ls:
            zus[-1].append(f)
        else:
            zus.append([f])
    out = []
    for g in zus:
        x = (g[0][0] + g[-1][0]) / 2
        if g[-1][0] - g[0][0] > 1.6 * ls:
            continue
        if x < min(s.xs[0] for s in ss) + 2.2 * ls:
            continue
        # Ein Hals ragt über die äußeren Linien hinaus oder hat dort einen Kopf, ein Taktstrich endet genau an ihnen
        xi, o, u = int(round(x)), ss[g[0][1]].y(x, 0), ss[g[0][2]].y(x, 4)
        def ragt(y0, y1):
            sp = dunkel[max(0, int(y0)):max(1, int(y1)), xi]
            return sp.size > 0 and sp.mean() > 0.6
        def haengt(y0, y1):       # ein Hals geht ohne Lücke weiter, eine Pfeilspitze unter dem Strich nicht
            return (dunkel[max(0, int(y0)):max(1, int(y1)), xi] > 0).mean() > 0.75
        def kopf(y):
            r = int(0.5 * ls); w = int(1.1 * ls)
            return bild.nh[max(0, int(y) - r):int(y) + r + 1, max(0, xi - w):xi + w + 1].sum() > 0.35 * ls * ls
        if any(abs(k.x - x) < 0.95 * ls and o - ls < k.y < u + ls and k.hals is not None and abs(k.hals.x - x) < 0.35 * ls for h in haelse for k in h.koepfe):
            continue
        if ragt(o - 1.1 * ls, o - 0.3 * ls) and haengt(o - 0.5 * ls, o - 0.1 * ls) or ragt(u + 0.3 * ls, u + 1.1 * ls) and haengt(u + 0.1 * ls, u + 0.5 * ls) or kopf(o) or kopf(u):
            continue
        out.append((x, g[0][1], g[0][2]))
    return out


def verlaengern(bild):
    """Notensysteme bis dorthin verfolgen, wo ihre Linien wirklich enden"""
    ls = bild.ls
    for s in bild.systeme:
        for rechts in (True, False):
            while True:
                x = float(s.xs[-1] if rechts else s.xs[0])
                yy = s.lines[:, -1 if rechts else 0].copy()
                xa, xb = (x + 1, x + 1.5 * ls) if rechts else (x - 1.5 * ls, x - 1)
                if xa < 0 or xb >= bild.W:
                    break
                da, neu = 0, []
                for y in yy:
                    beste = max(((float((bild.gray[int(round(y + d)), int(xa):int(xb)] < 190).mean()), -abs(d), d) for d in (-2, -1, 0, 1, 2) if 0 <= int(round(y + d)) < bild.H), default=(0, 0, 0))
                    da += beste[0] > 0.7; neu.append(y + (beste[2] if beste[0] > 0.7 else 0))
                if da < 4:
                    break
                m = float(np.median(np.array(neu) - yy))
                neu = yy + m
                nx = xb if rechts else xa
                s.xs = np.append(s.xs, nx) if rechts else np.insert(s.xs, 0, nx)
                s.lines = np.concatenate([s.lines, neu[:, None]], 1) if rechts else np.concatenate([neu[:, None], s.lines], 1)


class Pause:
    __slots__ = ("x", "y", "sy", "art", "punkte", "box", "sicher")

    def __init__(self, x, y, sy, art, box):
        self.x, self.y, self.sy, self.art, self.box = x, y, sy, art, box
        self.punkte = 0


def rest_tinte(bild, hh, striche):
    """was übrig bleibt, wenn Linien, Köpfe, Hälse, Balken, Vorzeichen, Schlüssel und Taktstriche weg sind"""
    import cv2

    ls = bild.ls
    m = bild.frei.copy()
    m[cv2.dilate((bild.nh | bild.ck).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0] = 0
    for a, b, s, art in bild.schluessel:
        m[max(0, int(s.y(a, 0) - (2.2 if art == "G" else 0.6) * ls)):int(s.y(a, 4) + (1.8 if art == "G" else 0.2) * ls), max(0, int(a - 0.2 * ls)):int(b + 0.3 * ls)] = 0
    d = max(1, int(round(0.13 * ls)))
    for h in hh:
        if h.koepfe:
            m[int(h.y0):int(h.y1) + 1, max(0, int(round(h.x)) - d):int(round(h.x)) + d + 1] = 0
            for seite, dx in ((h.links, -1), (h.rechts, 1)):
                for y, w, ye, _ in seite:
                    n = max(2, int(w * ls))
                    for i in range(n):
                        yy = y + (ye - y) * i / n; x = int(np.floor(h.x + dx * i + 0.5))      # round() ließe bei halben Werten jede zweite Spalte aus
                        if 0 <= x < bild.W:
                            m[max(0, int(yy - 0.45 * ls * _)):int(yy + 0.45 * ls * _) + 1, x] = 0
    for h in hh:
        if h.koepfe and h.faehnchen:
            auf = min(k.y for k in h.koepfe) - h.y0 > h.y1 - max(k.y for k in h.koepfe)
            a, b = (h.y0 - 0.3 * ls, h.y0 + 3.4 * ls) if auf else (h.y1 - 3.4 * ls, h.y1 + 0.3 * ls)
            m[max(0, int(a)):int(b), int(h.x):int(h.x + 1.35 * ls)] = 0
    for x, s0, s1 in striche:
        m[int(s0.y(x, 0)) - 3:int(s1.y(x, 4)) + 4, max(0, int(x - 0.4 * ls)):int(x + 0.4 * ls) + 1] = 0
    return m


def _stuecke(m, ls):
    import cv2

    z = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.36 * ls)), 3), np.uint8))
    n, lab, st, mit = cv2.connectedComponentsWithStats(z, connectivity=8)
    return [(int(st[i][0]), int(st[i][1]), int(st[i][2]), int(st[i][3]), int(st[i][4])) for i in range(1, n) if st[i][4] > 0.02 * ls * ls]


def blankes_bild(bild, m):
    """Graubild, in dem nur die übrig gebliebene Tinte [m] steht"""
    import cv2

    nah = cv2.dilate(m, np.ones((3, 3), np.uint8)) > 0
    papier = float(np.percentile(bild.gray, 90))
    linie = (bild.ink > 0) & (bild.frei == 0)      # Reste der Notenlinien neben dem Zeichen gehören nicht dazu
    return np.where(nah & ~linie, bild.gray, papier).astype(np.uint8)


class Zeichen:
    """etwas Gelesenes mit Rahmen (x, y, Breite, Höhe): Lautstärke, Klammer, Wort"""
    __slots__ = ("art", "box", "sicher", "x", "y", "sy", "klammer")

    def __init__(self, art, box, sicher):
        self.art, self.box, self.sicher = art, box, sicher
        self.x, self.y = box[0] + box[2] / 2, box[1] + box[3] / 2
        self.sy = None; self.klammer = False


class Achter:
    """Oktavklammer: 8 mit Linie nach links und rechts; Enden "ecke" (dort Schluss), "pfeil" (geht weiter) oder None. richtung 1 = höher, -1 = tiefer, 0 = unklar"""
    __slots__ = ("x", "y", "x0", "x1", "links", "rechts", "richtung", "zwei", "sy", "box")


def achter(bild):
    """Oktavklammern: Eine 8 hat zwei Löcher übereinander, und auf halber Höhe setzt links oder rechts eine dünne Linie an"""
    import cv2

    ls, F = bild.ls, 3
    g3 = cv2.resize(bild.gray, None, fx=F, fy=F, interpolation=cv2.INTER_CUBIC)
    n, _, st, mt = cv2.connectedComponentsWithStats((g3 >= 150).astype(np.uint8), connectivity=4)
    loch = [(mt[i][0] / F, mt[i][1] / F, st[i][2] / F / ls) for i in range(1, n) if 0.08 * ls < st[i][2] / F < 0.75 * ls and 0.08 * ls < st[i][3] / F < 0.85 * ls]
    ink, out = bild.ink, []

    def linie(x, y, dx):
        """dünne waagrechte Linie ab x in Richtung dx (kurze Lücken erlaubt); liefert (Ende, Art)"""
        luecke, ende, yy, start = 0, None, y, x
        while 2 < x < bild.W - 3 and luecke < 1.1 * ls:
            sp = ink[int(yy - 0.3 * ls):int(yy + 0.3 * ls) + 1, int(x)]
            if sp.any():
                if ende is None or luecke == 0 and sp.sum() < 0.35 * ls:
                    yy += 0.2 * (float(np.nonzero(sp)[0].mean()) + int(yy - 0.3 * ls) - yy)
                ende = x; luecke = 0
            else:
                luecke += 1
                if ende is None and luecke > 0.7 * ls:
                    return None, None, yy
            if ende is not None and abs(x - start) > 0.3 * ls:      # Haken: ab hier geht es senkrecht nach oben oder unten weiter
                for r in (-1, 1):
                    sp = ink[int(yy + min(r * 0.25, r * 0.75) * ls):int(yy + max(r * 0.25, r * 0.75) * ls) + 1, int(x) - 1:int(x) + 2].any(1)
                    if sp.mean() > 0.9:
                        weiter = ink[int(yy - 0.15 * ls):int(yy + 0.15 * ls) + 1, int(min(x + dx * 0.3 * ls, x + dx * 0.9 * ls)):int(max(x + dx * 0.3 * ls, x + dx * 0.9 * ls))]
                        gegen = ink[int(yy + min(-r * 0.25, -r * 0.6) * ls):int(yy + max(-r * 0.25, -r * 0.6) * ls) + 1, int(x) - 1:int(x) + 2].any(1).mean()
                        if gegen > 0.5:
                            return x, "pfeil", yy
                        if weiter.any(0).mean() < 0.5:
                            return x, ("ab" if r > 0 else "auf"), yy
            x += dx
        if ende is None or abs(ende - start) < 0.3 * ls:
            return None, None, yy
        a, b = sorted((ende, ende - dx * 0.9 * ls))
        dick = ink[int(yy - 0.45 * ls):int(yy + 0.45 * ls) + 1, int(a):int(b) + 1].sum(0).max()
        return ende, ("pfeil" if dick > 0.38 * ls else "offen"), yy

    def nimm(cx, cy):
        if any(s.xs[0] < cx < s.xs[-1] and s.y(cx, 0) - 0.3 * ls < cy < s.y(cx, 4) + 0.3 * ls for s in bild.systeme) or any(abs(cx - p.x) < ls and abs(cy - p.y) < ls for p in out):
            return
        c, d = int(1.35 * ls), max(2, int(0.25 * ls))
        v = ink[max(0, int(cy) - c):int(cy) + c + 1, max(0, int(cx - 0.3 * ls)):int(cx + 0.3 * ls) + 1]
        if v.shape[0] != 2 * c + 1 or v[:d].mean() > 0.2 and v[-d:].mean() > 0.2 or bild.ck[int(cy - 0.8 * ls):int(cy + 0.8 * ls), int(cx - 0.4 * ls):int(cx + 0.4 * ls)].mean() > 0.2:
            return

        # rechts und links der 8 ist Papier, nur auf halber Höhe darf die Linie ansetzen
        def rand(sx):
            a = int(cx + sx * 0.75 * ls); e = max(1, int(0.12 * ls)); q = ink[int(cy - 0.8 * ls):int(cy + 0.8 * ls) + 1, a - e:a + e + 1].copy()
            m_ = q.shape[0] // 2; k = int(0.32 * ls); q[m_ - k:m_ + k + 1] = 0
            return q.sum() / max(1, q.size)
        # … oder der Haken der Klammer sitzt gleich daneben
        def haken(sx):
            for x in range(int(cx + sx * 0.65 * ls), int(cx + sx * 1.15 * ls), sx):
                sp = lambda a, b: ink[int(cy + a * ls):int(cy + b * ls) + 1, x - 1:x + 2].any(1).mean()
                if sp(-0.8, -0.1) > 0.9 and sp(0.35, 0.8) < 0.3: return x, "auf"
                if sp(0.1, 0.8) > 0.9 and sp(-0.8, -0.35) < 0.3: return x, "ab"
            return None
        hl, hr = (haken(-1) if rand(-1) > 0.12 else None), (haken(1) if rand(1) > 0.12 else None)
        if rand(-1) > 0.12 and not hl or rand(1) > 0.12 and not hr or hl and hr or not 0.3 < ink[int(cy - 0.7 * ls):int(cy + 0.7 * ls), int(cx - 0.5 * ls):int(cx + 0.5 * ls)].mean() < 0.93:
            return
        li, la, _ = linie(cx - 0.62 * ls, cy, -1); re, ra, _ = linie(cx + 0.62 * ls, cy, 1)
        if hl: li, la = hl
        if hr: re, ra = hr
        if li is None and re is None or not {la, ra} & {"pfeil", "ab", "auf"}:
            return
        # hinter den Enden ist Papier – in einem Wort stehen dort die nächsten Buchstaben
        def papier(x, dx):
            a, b = sorted((int(x + dx * 0.35 * ls), int(x + dx * 0.95 * ls)))
            return ink[int(cy - 0.6 * ls):int(cy + 0.35 * ls), max(0, a):b].mean() < 0.12
        if sum(e is not None and not papier(e, d_) for e, d_ in ((li, -1), (re, 1))) == 2 or "ab" not in (la, ra) and "auf" not in (la, ra) and not (papier(li if li is not None else cx - ls, -1) and papier(re if re is not None else cx + ls, 1)):
            return
        o = Achter(); o.x, o.y = cx, cy
        o.x0, o.x1 = li if li is not None else cx - 0.6 * ls, re if re is not None else cx + 0.6 * ls
        if o.x1 - o.x0 < 2.6 * ls:
            return
        o.richtung = 1 if "ab" in (la, ra) else -1 if "auf" in (la, ra) else 0
        o.links, o.rechts = ("ecke" if a in ("ab", "auf") else a for a in (la, ra))
        o.zwei = False; o.sy = None; o.box = (int(o.x0), int(cy - 0.9 * ls), int(o.x1 - o.x0), int(1.8 * ls))
        out.append(o)

    for x, y, w in loch:
        for x2, y2, w2 in loch:
            if 0.35 * ls < y2 - y < 1.0 * ls and abs(x2 - x) < 0.3 * ls and 0.4 < w / w2 < 2.5:
                cx, cy = (x + x2) / 2, (y + y2) / 2
                if sum(abs(a - cx) < 0.55 * ls and abs(b - cy) < 0.95 * ls for a, b, _ in loch) == 2:
                    nimm(cx, cy)
    # Zugelaufene Löcher: mit dem Bild der gefundenen Achten weitersuchen
    r, h = int(0.5 * ls), int(0.95 * ls)
    muster = [bild.gray[int(o.y) - h:int(o.y) + h + 1, int(o.x) - r:int(o.x) + r + 1] for o in out if h < o.y < bild.H - h - 1 and r < o.x < bild.W - r - 1]
    if "8" in _MERKER:       # dazu die Achten der vorigen Seiten desselben Hefts
        muster += [cv2.resize(m_, (2 * r + 1, 2 * h + 1)) for m_ in _MERKER["8"]]
    if muster:
        _MERKER["8"] = [np.array(m_) for m_ in muster[:8]]
        q = cv2.matchTemplate(bild.gray, np.mean(muster, 0).astype(np.uint8), cv2.TM_CCOEFF_NORMED)
        for _ in range(60):
            _, g, _, (x, y) = cv2.minMaxLoc(q)
            if g < 0.6:
                break
            q[max(0, y - h):y + h, max(0, x - r):x + r] = -1
            nimm(x + r, y + h)
    # Was den übrigen Achten nicht ähnlich sieht (Buchstaben), fällt weg
    bilder = [(o, bild.gray[int(o.y) - h:int(o.y) + h + 1, int(o.x) - r:int(o.x) + r + 1].astype(np.float32)) for o in out if h < o.y < bild.H - h - 1 and r < o.x < bild.W - r - 1]
    if len(bilder) > 2:
        m_ = np.median([b for _, b in bilder], 0)
        def gleich(b):
            return cv2.minMaxLoc(cv2.matchTemplate(np.pad(b, 3, mode="edge").astype(np.float32), m_.astype(np.float32), cv2.TM_CCOEFF_NORMED))[1]
        bild.achtgleich = [(int(o.x), int(o.y), round(gleich(b), 2)) for o, b in bilder]
        out = [o for o, b in bilder if gleich(b) > 0.6 or o.links == o.rechts == "pfeil" and gleich(b) > 0.4]
    return [o for o in out if any(s.xs[0] - 3 * ls < o.x < s.xs[-1] + 2 * ls and s.y(o.x, 0) - 14 * ls < o.y < s.y(o.x, 4) + 14 * ls for s in bild.systeme)]


class Welle:
    """Arpeggio-Wellenlinie; richtung 1 = nach oben (Pfeil oben), -1 = nach unten, 0 = ohne Pfeil"""
    __slots__ = ("x", "y0", "y1", "richtung", "box", "ereignis")


def wellen(bild):
    """
    Senkrechte Wellenlinien. In der Größe des Arbeitsbilds sind sie ein Strich, der gut doppelt so dick ist wie ein Hals und dessen Mitte (in
    Graustufen gemessen) regelmäßig pendelt; ein Dreieck am Ende ist die Pfeilspitze.
    """
    import cv2

    ls, out = bild.ls, []
    m = bild.ink.copy()
    z = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.3 * ls)), 1), np.uint8))
    kern = cv2.morphologyEx(z, cv2.MORPH_OPEN, np.ones((int(1.6 * ls), max(3, int(round(0.27 * ls)))), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(kern, connectivity=8)
    papier = float(np.percentile(bild.gray, 90)); bild.wellenwerte = []
    for i in range(1, n):
        x, y, w, h = (int(v) for v in st[i][:4])
        if w > 0.95 * ls:
            continue
        cx = x + w / 2
        # nach oben und unten verfolgen, solange der Strich da ist
        r = int(0.55 * ls)
        a, b_ = max(0, int(cx) - r), int(cx) + r + 1
        def breite(yy):
            sp = bild.ink[yy, a:b_]
            return int(sp.sum()) if 0 <= yy < bild.H else 0
        o, u, leer = y, y + h, 0
        while o > 1 and leer < 0.35 * ls: o -= 1; leer = 0 if breite(o) >= 0.18 * ls else leer + 1
        o += leer; leer = 0
        while u < bild.H - 1 and leer < 0.35 * ls: u += 1; leer = 0 if breite(u) >= 0.18 * ls else leer + 1
        u -= leer
        # Was am Ende seitlich ausweicht, gehört schon zum nächsten Zeichen (Kreuz, Hilfslinie)
        def daneben(yy):
            sp = np.nonzero(bild.ink[yy, a:b_])[0]
            return len(sp) > 0 and abs(sp.mean() + a - cx) > 0.27 * ls
        for _ in range(int(1.5 * ls)):
            if u - o > 3 * ls and np.mean([daneben(v) for v in range(u - int(0.6 * ls), u)]) > 0.6: u -= 1
            if u - o > 3 * ls and np.mean([daneben(v) for v in range(o, o + int(0.6 * ls))]) > 0.6: o += 1
        h = u - o
        if h < 2.3 * ls or b_ > bild.W:
            continue
        g = np.clip(papier - bild.gray[o:u, a:b_].astype(np.float32) - 25, 0, None)
        su = g.sum(1); mi = (g * np.arange(g.shape[1])).sum(1) / np.maximum(su, 1)
        k = max(3, int(1.4 * ls)) | 1
        mi = mi - np.convolve(np.pad(mi, k // 2, mode="edge"), np.ones(k) / k, "valid")
        # Zeilen mit Notenlinien stören: dort ist der ganze Ausschnitt dunkel
        mi[su > 0.85 * g.shape[1] * (papier - 60)] = 0
        zeile = np.arange(o, u)
        for s in bild.systeme:
            if s.xs[0] - 2 * ls < cx < s.xs[-1] + 2 * ls:
                for q in range(5):
                    mi[np.abs(zeile - s.y(cx, q)) < 0.3 * ls] = 0
        if any(min(abs(cx - s.xs[0]), abs(cx - s.xs[-1])) < 1.2 * ls and s.y(cx, 0) - ls < u and s.y(cx, 4) + ls > o for s in bild.systeme) or bild.ck[o:u, a:b_].mean() > 0.08 or min(abs(s.y(cx, 0) - o) for s in bild.systeme) < 0.5 * ls and min(abs(s.y(cx, 4) - u) for s in bild.systeme) < 0.5 * ls:
            continue
        f = np.abs(np.fft.rfft(mi * np.hanning(len(mi)), 512)) ** 2; pr = np.fft.rfftfreq(512) * ls      # Schwingungen je Linienabstand
        band = (pr > 0.75) & (pr < 2.6)
        spitze = pr[band][f[band].argmax()]; nah = np.abs(pr - spitze) < 0.22
        rein = float(f[nah].sum() / max(1e-6, f[pr > 0.3].sum())); hub = float(np.std(mi)) / ls
        br = np.array([breite(v) for v in range(o, u)]) / ls
        # Zeilen mit Notenlinien und die Pfeilspitze am Ende sagen nichts über den Strich
        gilt = su <= 0.85 * g.shape[1] * (papier - 60)
        for s in bild.systeme:
            if s.xs[0] - 2 * ls < cx < s.xs[-1] + 2 * ls:
                for q in range(5): gilt[np.abs(zeile - s.y(cx, q)) < 0.3 * ls] = False
        spitz = int(0.9 * ls)
        gleich = float(((br > 0.24) & (br < 0.72)).mean()); innen = 0.0
        if h > 5.5 * ls and gilt[spitz:-spitz].sum() > 2 * ls: innen = float(((br > 0.24) & (br < 0.72))[spitz:-spitz][gilt[spitz:-spitz]].mean())
        if innen > 0.9 and rein > 0.25 and h > 7 * ls and np.median(br) >= 0.5 and not bild.nh[o:u, a:b_].any() or innen > 0.78 and rein > 0.5: gleich, rein = max(gleich, innen), max(rein, 0.5)
        if not (0.42 <= np.median(br) <= 0.68 and rein > 0.45 and 0.86 < spitze < 1.5 and 0.053 < hub < 0.2 and gleich > 0.78 and (h > 3.3 * ls or rein > 0.72)) or bild.nh[o:u, a:b_].sum() > 0.2 * ls * ls or any(abs(q.x - cx) < 0.8 * ls and min(q.y1, u) - max(q.y0, o) > 0.5 * h for q in out):
            continue
        bild.wellenwerte.append((int(cx), o, round(h / ls, 1), round(float(np.median(br)), 2), round(rein, 2), round(float(spitze), 2), round(hub, 3)))
        out_ = Welle(); out_.x, out_.y0, out_.y1 = cx, o, u
        e = max(3, int(0.75 * ls)); mitte = np.median(br)
        br = np.convolve(su / max(1.0, float(np.median(su))), np.ones(3) / 3, 'same'); mitte = 1.0
        ob, un = br[:e].max(), br[-e:].max()
        out_.richtung = 1 if ob > max(un + 0.1, 1.22) else -1 if un > max(ob + 0.1, 1.22) else 0
        out_.box = (a, o, b_ - a, h); out_.ereignis = None
        out.append(out_)
    return out


def oktaven(bild, rr, kk):
    """
    Oktavklammern auf die Köpfe anwenden. „8→“ und „←8→“ auf gleicher Höhe sind eine Klammer; ein Pfeil am Ende gilt bis zum Zeilenrand.
    Haken nach unten: über dem System, also höher; Haken nach oben: darunter, also tiefer.
    """
    ls = bild.ls
    rest = sorted(bild.achter, key=lambda o: o.x)
    ketten = []
    for o in rest:
        for k in ketten:
            v = k[-1]
            if abs(v.y - o.y) < 1.6 * ls and v.rechts != "ecke" and o.links != "ecke":
                k.append(o); break
        else:
            ketten.append([o])
    bild.oktavketten = []
    for k in ketten:
        y = float(np.mean([o.y for o in k])); x = k[0].x
        richtung = next((o.richtung for o in k if o.richtung), 0)
        alle = [s for r in rr for s in r.systeme if s.xs[0] - 3 * ls < x < s.xs[-1] + 2 * ls]
        unter = min((s for s in alle if s.y(x, 0) > y), key=lambda s: s.y(x, 0) - y, default=None)
        ueber = min((s for s in alle if s.y(x, 4) < y), key=lambda s: y - s.y(x, 4), default=None)
        if not richtung:
            # Zwischen zwei Zeilen zählt die nähere, innerhalb einer Zeile die Klammer unter dem System darüber
            reihe = lambda s: next(r for r in rr if s in r.systeme)
            if ueber is None or unter is not None and reihe(ueber) is not reihe(unter) and unter.y(x, 0) - y < y - ueber.y(x, 4):
                richtung = 1
            else:
                richtung = -1
        sy = unter if richtung > 0 else ueber
        if sy is None:
            continue
        a = k[0].x0 - 0.8 * ls if k[0].links == "ecke" else -1e9
        b = k[-1].x1 + 0.8 * ls if k[-1].rechts == "ecke" else 1e9
        # Ein langer Haken bindet auch die Systeme dahinter ein
        bis = [sy]
        for o in k:
            for ex, art in ((o.x0, o.links), (o.x1, o.rechts)):
                if art != "ecke":
                    continue
                yy = o.y + richtung * 0.3 * ls; x_ = int(ex); fehl = 0
                while 1 < yy < bild.H - 2 and fehl < 0.6 * ls:
                    fehl = 0 if bild.ink[int(yy), max(0, x_ - 2):x_ + 3].any() else fehl + 1
                    yy += richtung
                for s in alle:
                    if s not in bis and (sy.y(x, 0) < s.y(x, 2) < yy if richtung > 0 else yy < s.y(x, 2) < sy.y(x, 0)):
                        bis.append(s)
        bild.oktavketten.append((a, b, richtung * (2 if any(o.zwei for o in k) else 1), bis))
        for q in kk:
            if q.sy in bis and a < q.x < b:
                q.oktave = richtung * (2 if any(o.zwei for o in k) else 1)


GRUND = {"G": 30, "F": 18}      # Stufe der untersten Linie: E4 bzw. G2, gezählt in Stammtönen ab C0


def toene(bild, rr, kk):
    """Schlüssel, Vorzeichen (gelten im Takt auf derselben Stufe desselben Systems weiter) und Oktavklammern ergeben die Tonhöhe"""
    for k in kk:
        art = "G"
        for a, b, s, c in bild.schluessel:
            if s is k.sy and a < k.x:
                art = c
        k.schritt = GRUND[art] + k.stufe; k.alter = 0; k.oktave = 0
    for r in rr:
        for t in r.takte:
            gilt = {}
            for k in sorted((k for k in kk if k.sy in r.systeme and t.x0 <= k.x < t.x1), key=lambda k: k.x):
                if k.vz is not None:
                    gilt[k.sy, k.schritt] = ALTER[k.vz]
                k.alter = gilt.get((k.sy, k.schritt), 0)
    oktaven(bild, rr, kk)


def dynamik(bild, kk):
    """Lautstärken (ppp … ffff, sfz …): Buchstabengruppen in freier Tinte, gelesen vom Netz. Läuft vor den Balken – ein f quert gern einen Hals"""
    import cv2
    import vomblatt_eye

    ls = bild.ls
    m = bild.frei.copy()
    m[bild.ck] = 0
    for a, b, s, art in bild.schluessel:
        m[max(0, int(s.y(a, 0) - 2.4 * ls)):int(s.y(a, 4) + 2.2 * ls), max(0, int(a - 0.5 * ls)):int(b + 0.5 * ls)] = 0
    r = int(0.75 * ls)
    for k in kk:
        m[max(0, int(k.y) - int(0.6 * ls)):int(k.y) + int(0.6 * ls) + 1, max(0, int(k.x) - r):int(k.x) + r + 1] = 0
    lang = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((int(2.6 * ls), 1), np.uint8))
    m[cv2.dilate(lang, np.ones((1, 3), np.uint8)) > 0] = 0
    dick = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((max(3, int(0.42 * ls)), int(2.2 * ls)), np.uint8))   # Balken
    m[cv2.dilate(dick, np.ones((5, 5), np.uint8)) > 0] = 0
    blank = blankes_bild(bild, m)
    z = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.3 * ls)), max(3, int(0.42 * ls))), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    kand = []
    for i in range(1, n):
        x, y, w, h, _ = (int(v) for v in st[i]); x_, y_ = x, y
        fl = int(m[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i].sum())
        if not (0.75 * ls < h < 3.0 * ls and 0.6 * ls < w < 6.5 * ls) or fl < 0.35 * ls * ls:
            continue
        # Klammern „(ffff)“, Punkte und Schmutz daneben gehören nicht zum Wort: durch Leerspalten getrennte schmale Stücke am Rand abnehmen
        t = m[y:y + h, x:x + w] * (lab[y:y + h, x:x + w] == i)
        da = t.sum(0) > 0; d = np.diff(np.concatenate([[0], da.astype(int), [0]]))
        ll = list(zip(np.nonzero(d == 1)[0], np.nonzero(d == -1)[0])); ab = 0
        def rand(a, b):
            q = t[:, a:b]; r_ = np.nonzero(q.any(1))[0]
            return b - a < 0.75 * ls and (np.ptp(r_) < 0.8 * ls or np.ptp(r_) > 2.1 * ls and q.sum() < 0.3 * ls * np.ptp(r_)) or q.sum() < 0.12 * ls * ls
        while len(ll) > 1 and rand(*ll[0]): ab += np.ptp(np.nonzero(t[:, ll[0][0]:ll[0][1]].any(1))[0]) > 1.8 * ls; ll.pop(0)
        while len(ll) > 1 and rand(*ll[-1]): ab += np.ptp(np.nonzero(t[:, ll[-1][0]:ll[-1][1]].any(1))[0]) > 1.8 * ls; ll.pop()
        zz = np.nonzero(t[:, ll[0][0]:ll[-1][1]].sum(1))[0]
        if len(zz) and np.ptp(zz) > 0.7 * ls:
            y, h = y + int(zz[0]), int(np.ptp(zz)) + 1
        x, w = x + int(ll[0][0]), int(ll[-1][1] - ll[0][0])
        p = vomblatt_eye.patch(blank, x, y, x + w, y + h, ls, ls, **vomblatt_eye.DYN)
        if p is not None:
            q = np.nonzero(t[y - y_:, x - x_:x - x_ + w][int(0.12 * h):int(0.55 * h)].any(0))[0]
            kand.append((p, (x, y, w, h), ab, (np.ptp(q) + 1) / h if len(q) else 0.0))
    return _buchstaben(bild, _gemeinsam(bild, kand, vomblatt_eye.lesen("dyn", [k[0] for k in kand])))


_MERKER = {}


def _buchstaben(bild, dyn):
    """
    p und f einer Seite sind immer derselbe Stempel. Aus den sicher gelesenen Gruppen entsteht je ein Musterbuchstabe; damit werden alle Stellen
    noch einmal gelesen, auch die, an denen ein Hals, eine Notenlinie oder ein anderes Zeichen durch die Schrift läuft.
    """
    import cv2

    ls = bild.ls
    frei = cv2.GaussianBlur((bild.frei > 0).astype(np.float32), (3, 3), 0)
    ketten, muster = [], {}; bild.dynschritt = {}
    def _kette(b, m, schritt, hoch, breit):
        """alle Stellen, an denen der Musterbuchstabe steht, zu Ketten gereiht"""
        muster[b] = m; bild.dynschritt[b] = schritt
        q = cv2.matchTemplate(frei, m, cv2.TM_CCOEFF_NORMED); q0 = q.copy(); pk = []
        while len(pk) < 400:
            _, g, _, (x, y) = cv2.minMaxLoc(q)
            if g < 0.5: break
            pk.append((x, y, g)); q[max(0, y - int(0.8 * ls)):y + int(0.8 * ls) + 1, max(0, x - int(0.45 * schritt)):x + int(0.45 * schritt) + 1] = -1
        pk.sort(); benutzt = set()
        for i, (x, y, g) in enumerate(pk):
            if i in benutzt: continue
            kette = [pk[i]]; benutzt.add(i)
            while True:
                n = [j for j in range(len(pk)) if j not in benutzt and abs(pk[j][0] - kette[-1][0] - schritt) < 0.3 * schritt and abs(pk[j][1] - kette[-1][1]) < 0.25 * ls]
                if not n: break
                j = max(n, key=lambda j: pk[j][2]); kette.append(pk[j]); benutzt.add(j)
            # am Rand der Kette darf ein schwächerer Buchstabe noch dazugehören
            for ende, dx in ((0, -1), (-1, 1)):
                x2, y2 = int(kette[ende][0] + dx * schritt), int(kette[ende][1]); d = int(0.2 * schritt) + 1
                t = q0[max(0, y2 - 2):y2 + 3, max(0, x2 - d):x2 + d + 1]
                if t.size and len(kette) < 4 and (t.max() > 0.42 or t.max() > 0.3 and frei[y2:y2 + hoch, max(0, x2 + 1):x2 + 1 + int(schritt)].sum() > 0.75 * m[2:-2, 1:1 + int(schritt)].sum()):
                    yy, xx = np.unravel_index(int(t.argmax()), t.shape); e = (max(0, x2 - d) + xx, max(0, y2 - 2) + yy, float(t.max()))
                    kette = [e] + kette if dx < 0 else kette + [e]
            wert = float(np.mean([k[2] for k in kette]))
            ketten.append((wert, b, kette, (kette[0][0] + 1, int(np.median([k[1] for k in kette])) + 2, kette[-1][0] - kette[0][0] + breit, hoch)))
    for b in "pf":
        gr = [z for z in dyn if set(z.art) == {b} and z.sicher > 0.6]
        mehr = [z for z in gr if len(z.art) > 1]
        if len(mehr) < 2:
            if b in _MERKER:       # das Muster der vorigen Seite desselben Hefts
                a, schritt, ls_ = _MERKER[b]; f_ = ls / ls_
                m = cv2.resize(a, (int(round(a.shape[1] * f_)), int(round(a.shape[0] * f_)))); schritt *= f_; hoch, breit = m.shape[0] - 4, m.shape[1] - 2
                _kette(b, m, schritt, hoch, breit)
            continue
        # Breite eines Buchstabens und Schritt zum nächsten aus den Gruppen verschiedener Länge
        A = np.array([[1, len(z.art) - 1] for z in gr], float); w = np.array([z.box[2] for z in gr], float)
        (w1, schritt), *_ = np.linalg.lstsq(A, w, rcond=None)
        if len({len(z.art) for z in gr}) < 2 or not 0.6 * ls < schritt < 1.6 * ls:
            schritt = float(np.median(w / (np.array([len(z.art) for z in gr]) + 0.35))); w1 = 1.35 * schritt
        hoch = int(np.median([z.box[3] for z in gr])); breit = int(round(max(schritt, min(w1, 1.7 * schritt))))
        st = []
        for z in gr:
            for i in range(len(z.art)):
                x, y = int(round(z.box[0] + i * (z.box[2] - w1) / max(1, len(z.art) - 1))) if len(z.art) > 1 else z.box[0], z.box[1]
                t = frei[y - 2:y + hoch + 2, max(0, x - 1):x + breit + 1]
                if t.shape == (hoch + 4, breit + 2): st.append(t)
        if len(st) < 4:
            continue
        m = np.mean(st, 0)
        for _ in range(2):       # genauer aufeinanderlegen
            neu = []
            for z in st:
                g = cv2.copyMakeBorder(z, 3, 3, 3, 3, cv2.BORDER_CONSTANT)
                _, v, _, (u, o) = cv2.minMaxLoc(cv2.matchTemplate(g, m.astype(np.float32), cv2.TM_CCOEFF_NORMED))
                if v > 0.4: neu.append(g[o:o + m.shape[0], u:u + m.shape[1]])
            m = np.mean(neu, 0) if len(neu) > 2 else m
        m = m.astype(np.float32); _MERKER[b] = (m, schritt, ls)
        _kette(b, m, schritt, hoch, breit)
    bild.dynmuster = muster
    out, r = [], lambda a, b: max(0, min(a[0] + a[2], b[0] + b[2]) - max(a[0], b[0])) * max(0, min(a[1] + a[3], b[1] + b[3]) - max(a[1], b[1])) / min(a[2] * a[3], b[2] * b[3])
    for wert, b, kette, box in sorted(ketten, key=lambda k: -(k[0] + 0.08 * min(3, len(k[2])))):
        alt = [z for z in dyn if r(z.box, box) > 0.4]
        if len(kette) > 4 or any(r(a.box, box) > 0.4 for a in getattr(bild, 'achter', [])) or bild.nh[box[1]:box[1] + box[3], box[0]:box[0] + box[2]].sum() > 0.15 * box[2] * box[3] or wert < ({1: 0.7, 2: 0.6}.get(len(kette), 0.54) if alt else 0.74 if len(kette) == 1 else 0.6) or any(r(z.box, box) > 0.3 for z in out):
            continue
        x, y, w, h = box
        if bild.ck[y:y + h, x:x + w].mean() > 0.3 or not any(s.xs[0] - 3 * ls < x + w / 2 < s.xs[-1] + 2 * ls and s.y(x, 0) - 11 * ls < y + h / 2 < s.y(x, 4) + 11 * ls for s in bild.systeme):
            continue
        art = b * len(kette)
        if len(kette) == 1 and b == "f":       # davor ein m (breit, nur halb so hoch) oder s
            t = bild.frei[y:y + h, max(0, int(x - 2.0 * ls)):x]
            u = t[int(0.3 * h):int(0.78 * h)]; sp = u.any(0); n = 0
            while n < len(sp) and sp[max(0, len(sp) - 4 - n):len(sp) - n].any(): n += 1
            if n > 1.05 * ls and t[:int(0.2 * h)].mean() < 0.15:
                art = "mf"; box = (x - n, y, w + n, h)
        z = Zeichen(art, box, wert); z.klammer = any(a.klammer for a in alt); out.append(z)
    # „m“ ebenso: aus den gefundenen „mf“ das Muster, damit die übrigen
    mm = [(x - n, y, n, t) for x, y, n, t in ((z.box[0] + z.box[2] - int(muster['f'].shape[1]) + 2, z.box[1], z.box[2] - int(muster['f'].shape[1]) + 2, z) for z in out if z.art == "mf")] if "f" in muster else []
    if "f" in muster:
        h, w = muster["f"].shape[0] - 4, int(1.45 * ls)
        st = [t for t in (frei[y:y + h, x + n - w:x + n] for x, y, n, _ in mm) if t.shape == (h, w)]
        if st or _MERKER.get('m') is not None:      # sonst das Muster der vorigen Seite desselben Hefts
            m = max(st, key=lambda a: sum(float(cv2.matchTemplate(np.pad(b, 2), a, cv2.TM_CCOEFF_NORMED).max()) for b in st)) if st else cv2.resize(_MERKER['m'], (w, h))
            _MERKER['m'] = m
            q = cv2.matchTemplate(frei, m, cv2.TM_CCOEFF_NORMED)
            for _ in range(200):
                _, g, _, (x, y) = cv2.minMaxLoc(q)
                if g < 0.82: break
                q[max(0, y - int(ls)):y + int(ls) + 1, max(0, x - int(ls)):x + int(ls) + 1] = -1
                # dahinter das f (oder p)
                best = max(((float(cv2.minMaxLoc(cv2.matchTemplate(a, muster[b], cv2.TM_CCOEFF_NORMED))[1]) - 0.15 * (b == 'p'), b) for b in muster for a in [frei[max(0, y - 5):y + h + 5, x + w - int(0.6 * ls):x + w + muster[b].shape[1] + int(0.4 * ls)]] if a.shape[0] >= muster[b].shape[0] and a.shape[1] >= muster[b].shape[1]), default=(0, ""))
                if best[0] < 0.35: continue
                box = (x, y, w + muster[best[1]].shape[1] - 2, h)
                out = [z for z in out if r(z.box, box) < 0.3]
                out.append(Zeichen("m" + best[1], box, g))
    weg = [z for z in dyn if any(r(z.box, o.box) > 0.3 for o in out)]
    return out + [z for z in dyn if z not in weg and z.sicher > 0.8 and z.box[2] < 5.5 * ls and (not muster or len(z.art) > 2) and not (muster and set(z.art) - set("pf"))]


def _gemeinsam(bild, kand, gelesen):
    """
    Gleich aussehende Gruppen einer Seite stimmen gemeinsam ab, was sie sind. Ob „ppp“ oder „fff“, entscheidet das Verhältnis von Breite zu Höhe:
    Ein p ist breit und niedrig, ein f schmal und hoch – in jeder Schrift.
    """
    import cv2

    ls, n, out = bild.ls, len(kand), []
    if not n:
        return out
    namen = list(gelesen[0][2])
    pr = np.array([[g[2][a] for a in namen] for g in gelesen], np.float32)
    bl = [k[0] for k in kand]
    nah = np.eye(n, dtype=np.float32)
    for i in range(n):
        gross = np.pad(bl[i], 2)
        for j in range(i):
            if abs(kand[i][1][2] - kand[j][1][2]) < 0.5 * ls and abs(kand[i][1][3] - kand[j][1][3]) < 0.6 * ls:
                g = cv2.minMaxLoc(cv2.matchTemplate(gross, bl[j], cv2.TM_CCOEFF_NORMED))[1]
                nah[i, j] = nah[j, i] = max(0.0, (g - 0.72) / 0.28) ** 2
    for i in range(n):
        q = dict(zip(namen, (nah[i][:, None] * pr).sum(0) / nah[i].sum()))
        w_ = nah[i].sum(); viele = w_ > 1.4
        verh = kand[i][3] + 0.08
        for k, grenze in ((1, 0.87), (2, 1.22), (3, 1.65), (4, 2.25)):
            zus = q.get("p" * k, 0) + q.get("f" * k, 0)
            q["p" * k], q["f" * k] = (zus, 0) if verh > grenze else (0, zus)
        art = max((a for a in q if a != "nichts"), key=lambda a: q[a])
        if art in ("sf", "fz", "sfz", "sffz", "fp", "mp") and (not viele or q[art] < 0.9):
            continue
        if q[art] < (0.35 if viele and w_ > 3 else 0.45 if viele else 0.8):
            continue
        x, y, b, h = box = kand[i][1]
        if bild.ck[y:y + h, x:x + b].mean() > 0.15:
            continue
        if any(s.xs[0] - 3 * ls < x + b / 2 < s.xs[-1] + 2 * ls and s.y(x, 0) - 11 * ls < y + h / 2 < s.y(x, 4) + 11 * ls for s in bild.systeme):
            z = Zeichen(art, box, float(q[art])); z.klammer = kand[i][2] > 0
            out.append(z)
    return out


def pausen(bild, m, stuecke, blank, striche=()):
    """
    Achtel-, Sechzehntel- und Zweiunddreißigstelpausen nach ihrer Bauweise: ein schräger Strich mit einem, zwei oder drei Punkten links davon.
    Viertel-, halbe und ganze Pausen liest das Netz.
    """
    import cv2
    import vomblatt_eye

    ls, out = bild.ls, []
    # Hälse mit Köpfen, Köpfe, Vorzeichen, Balken sind in [m] schon weg; der Strich einer Pause reißt an Notenlinien, deshalb senkrecht schließen
    def bauteile():
        for breite in (3, max(3, int(0.45 * ls))):
            z = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.45 * ls)), breite), np.uint8))
            n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
            yield from ((lab, st, i) for i in range(1, n))
    for lab, st, i in bauteile():
        x, y, w, h, fl = (int(v) for v in st[i])
        if not (0.7 * ls < w < 2.3 * ls and 1.7 * ls < h < 5 * ls):
            continue
        t = lab[y:y + h, x:x + w] == i
        da = t.any(1)
        li = np.where(da, t.argmax(1), 0); re = np.where(da, w - 1 - t[:, ::-1].argmax(1), 0)
        breit = da & (re - li > 0.62 * ls)
        d = np.diff(np.concatenate([[0], breit.astype(int), [0]]))
        ll = [[p, q] for p, q in zip(np.nonzero(d == 1)[0], np.nonzero(d == -1)[0])]
        zus = []
        for p, q in ll:
            if zus and p - zus[-1][1] < 0.1 * ls: zus[-1][1] = q
            else: zus.append([p, q])
        zus = [z_ for z_ in zus if z_[1] - z_[0] >= 0.25 * ls]
        # Der untere Teil ist nur noch der Strich; er steht rechts unter den Punkten oder etwas links davon
        if not 1 <= len(zus) <= 4 or zus[0][0] > 0.95 * ls or h - zus[-1][1] < 0.55 * ls or any(q - p > 1.35 * ls for p, q in zus) or (re - li)[zus[-1][1] + 1:].max(initial=0) > 0.62 * ls:
            continue
        unten = (li + re)[zus[-1][1]:][da[zus[-1][1]:]] / 2
        punkt = float(np.mean([li[p:q].min() for p, q in zus]))
        if len(unten) < 3 or unten.mean() < punkt + 0.3 * ls or fl < 0.6 * ls * ls:
            continue
        cx, cy = x + w / 2, y + h / 2
        ss = [s for s in bild.systeme if s.xs[0] - ls < cx < s.xs[-1] + ls]
        if not ss:
            continue
        sy = min(ss, key=lambda s: abs(s.y(cx, 2) - cy))
        if abs(sy.y(cx, 2) - cy) > 6.5 * ls or any(abs(o.x - cx) < ls and abs(o.y - cy) < 1.5 * ls for o in out):
            continue
        art = ("p8", "p16", "p32", "p64")[len(zus) - 1]
        q = [vomblatt_eye.patch(b_, x, y, x + w, y + h, ls, ls, **vomblatt_eye.PAUSE) for b_ in (blank, 255 - 215 * m)]
        if any(a_[0] == "p4" and a_[1] > 0.5 for a_ in vomblatt_eye.lesen("pause", [q_ for q_ in q if q_ is not None])):
            art = "p4"
        p = Pause(cx, cy, sy, art, (x, y, w, h)); p.sicher = 1.0
        out.append(p)
    kand = []
    for x, y, w, h, _ in stuecke:
        viertel = 1.7 * ls < h < 3.7 * ls and 0.45 * ls < w < 1.4 * ls
        if not viertel and not (0.8 * ls < w < 2.1 * ls and 0.3 * ls < h < 0.75 * ls):
            continue
        cx, cy = x + w / 2, y + h / 2
        ss = [s for s in bild.systeme if s.xs[0] - ls < cx < s.xs[-1] + ls]
        if not ss:
            continue
        sy = min(ss, key=lambda s: abs(s.y(cx, 2) - cy))
        if abs(sy.y(cx, 2) - cy) > (6.5 if viertel else 1.5) * ls:
            continue
        for bild_ in (blank, 255 - 215 * m):
            p = vomblatt_eye.patch(bild_, x, y, x + w, y + h, ls, ls, **vomblatt_eye.PAUSE)
            if p is not None:
                kand.append((p, x, y, w, h, sy))
    for (_, x, y, w, h, sy), (art, g, alle) in zip(kand, vomblatt_eye.lesen("pause", [k[0] for k in kand])):
        if art not in ("p4", "ganz") or g < 0.75 or any(abs(o.x - x - w / 2) < ls and abs(o.y - y - h / 2) < 2 * ls for o in out):
            continue
        p = Pause(x + w / 2, y + h / 2, sy, art, (x, y, w, h)); p.sicher = g
        if art == "ganz" and (g < 0.9 or m[y:y + h, x:x + w].mean() < 0.8 or p.x > sy.xs[-1] - 1.5 * ls):
            continue
        if art == "ganz":   # hängt an der 4. Linie: ganze, sitzt auf der Mittellinie: halbe
            d2 = abs(y + h - sy.y(p.x, 2)); d1 = abs(y - sy.y(p.x, 1))
            if min(d1, d2) > 0.4 * ls:
                continue
            p.art = "p1" if d1 < d2 else "p2"
        out.append(p)
    return out


def liegende_pausen(bild, pp):
    """Ganze Pause: Kästchen unter der zweiten Linie von oben; halbe: Kästchen auf der Mittellinie. Die andere Hälfte des Zwischenraums ist Papier"""
    ls, out = bild.ls, []
    ink = bild.ink
    for s in bild.systeme:
        x = int(s.xs[0] + 5 * ls)
        while x < s.xs[-1] - 1.5 * ls:
            o, u = s.y(x, 1), s.y(x, 2); g = u - o; b = int(0.8 * ls)
            f = lambda a, c, x0, x1: float(ink[int(round(o + a * g)):max(int(round(o + a * g)) + 1, int(round(o + c * g))), int(x0):int(x1)].mean())
            for art, voll, leer in (("p1", (0.2, 0.45), (0.68, 0.82)), ("p2", (0.55, 0.8), (0.18, 0.32))):
                if f(*voll, x, x + b) > 0.93 and f(*leer, x, x + b) < 0.12:
                    e = x + b
                    while e < x + 3 * ls and f(*voll, e, e + 1) > 0.6: e += 1
                    a = x
                    while a > x - 3 * ls and f(*voll, a - 1, a) > 0.6: a -= 1
                    # rechts und links davon nichts als Notenlinien, darüber und darunter kein Hals
                    ruhig = max(f(0.3, 0.75, a - 0.75 * ls, a - 0.15 * ls), f(0.3, 0.75, e + 0.2 * ls, e + 0.75 * ls)) < 0.15 and bild.frei[int(o - 1.4 * g):int(o - 0.3 * g), a:e].mean() < 0.12 and bild.frei[int(u + 0.3 * g):int(u + 1.4 * g), a:e].mean() < 0.12
                    if 0.8 * ls <= e - a < 1.7 * ls and ruhig and bild.frei[int(o + voll[0] * g):int(o + voll[1] * g) + 1, a:e].mean() > 0.6 and not any(abs(p.x - (a + e) / 2) < ls and p.sy is s for p in out):
                        p = Pause((a + e) / 2, (o + u) / 2, s, art, (a, int(o + min(voll) * g) - 1, e - a, int(0.45 * g))); p.sicher = 1.0; out.append(p)
                    x = e
                    break
            x += 1
    r = int(0.4 * ls)
    out = [p for p in out if not bild.nh[int(p.y) - r:int(p.y) + r, int(p.x - 0.9 * ls):int(p.x + 0.9 * ls)].any()]
    return [p for p in pp if p.art not in ("p1", "p2")] + out


def gleiche_pausen(bild, pp, rest):
    """
    Alle Pausen einer Art sind auf einem Blatt vom selben Stempel. Aus den sicher gelesenen entsteht das Muster der Seite; damit finden sich auch
    die angeschnittenen, die an Hals, Balken oder Hilfslinie hängen und deshalb kein eigenes Stück Tinte sind.
    """
    import cv2

    ls = bild.ls
    ry, rx = int(2.6 * ls), int(1.5 * ls)
    ink, frei = (bild.ink > 0).astype(np.float32), (bild.frei > 0).astype(np.float32)
    rand = lambda a: cv2.copyMakeBorder(a, ry, ry, rx, rx, cv2.BORDER_CONSTANT)
    gi, gf = rand(ink), rand(frei)
    fund, bild.muster, bild.kugelwerte = [], {}, []
    r = max(2, int(round(0.25 * ls))); d = max(1, int(round(0.14 * ls)))
    yy, xx = np.mgrid[-r:r + 1, -r:r + 1]
    scheibe = (yy ** 2 + xx ** 2 <= (r + 0.3) ** 2).astype(np.float32)
    linie = ((ink > 0) & (frei == 0)).astype(np.float32)
    offen = cv2.filter2D(1 - linie, -1, scheibe, borderType=cv2.BORDER_CONSTANT)
    voll = cv2.filter2D(frei, -1, scheibe, borderType=cv2.BORDER_CONSTANT) / np.maximum(offen, 0.22 * scheibe.sum())

    roh = cv2.filter2D(frei, -1, scheibe, borderType=cv2.BORDER_CONSTANT) / scheibe.sum()
    # Zusammenhängendes, das viel höher ist als eine Pause, ist ein Bogen, eine Klammer oder ein Wellenpfeil
    _, tl, ts, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(rest, cv2.MORPH_CLOSE, np.ones((max(3, int(0.45 * ls)), 1), np.uint8)), connectivity=8)

    def kugeln(x, y):
        """weitere Kügelchen über und unter dem bekannten, je einen Linienabstand weiter. Was zur Notenlinie gehört, zählt dabei gar nicht"""
        n = []
        for dy in (-1, 1):
            k = 0
            while k < 4:
                a, b = int(round(x - 0.06 * ls)), int(round(y + dy * (k + 1) * ls))
                if not (d < a < bild.W - d - 1 and d < b < bild.H - d - 1):
                    break
                g = float(voll[b - d:b + d + 1, a - d:a + d + 1].max())
                bild.kugelwerte.append(g)
                if bild.nh[b, min(bild.W - 1, a):a + 3].any() or g < 0.8 or roh[b - d:b + d + 1, a - d:a + d + 1].max() < (0.12 if k == 0 else 0.5):
                    break
                k += 1
            n.append(k)
        return n

    for art in ("p4", "p8", "p16", "p32"):
        mitten = [(int(p.x), int(p.y)) for p in pp if p.art == art]
        if len(mitten) < 2:
            continue
        aus = [gf[y:y + 2 * ry + 1, x:x + 2 * rx + 1] for x, y in mitten]
        # Leitbild ist das Stück, das den anderen am ähnlichsten ist; Ausreißer (falsch gelesene) zählen nicht mit
        def passt(a, b, d=int(0.35 * ls)):
            q = cv2.matchTemplate(cv2.copyMakeBorder(b, d, d, d, d, cv2.BORDER_CONSTANT), a, cv2.TM_CCORR_NORMED)
            _, g, _, (u, v) = cv2.minMaxLoc(q)
            return g, u - d, v - d
        guete = [sorted((passt(a, b)[0] for b in aus), reverse=True) for a in aus]
        n = max(2, (len(aus) + 1) // 2)
        leit = max(range(len(aus)), key=lambda i: sum(guete[i][:n]))
        stapel = []
        for (x, y), b in zip(mitten, aus):
            g, u, v = passt(aus[leit], b)
            x2, y2 = x + u, y + v
            if g > 0.72 and 0 <= x2 < bild.W and 0 <= y2 < bild.H:
                stapel.append((gi[y2:y2 + 2 * ry + 1, x2:x2 + 2 * rx + 1], gf[y2:y2 + 2 * ry + 1, x2:x2 + 2 * rx + 1]))
        if len(stapel) < 2:
            continue
        mi, mf = np.mean([a for a, _ in stapel], 0), np.mean([b for _, b in stapel], 0)
        # Kern: überall Tinte; nur das zusammenhängende Zeichen in der Mitte, keine Nachbarn
        form = (mf > 0.5).astype(np.uint8)
        nn, lab = cv2.connectedComponents(cv2.morphologyEx(form, cv2.MORPH_CLOSE, np.ones((max(3, int(0.45 * ls)), 3), np.uint8)))
        gr = [((lab == i) & (form > 0)).sum() for i in range(nn)]
        if nn < 2:
            continue
        haupt = 1 + int(np.argmax(gr[1:]))
        form = ((lab == haupt) & (mi > 0.5)).astype(np.uint8)
        kern = ((lab == haupt) & (mf > 0.6)).astype(np.float32)
        ring = cv2.dilate(form, _ellipse(ls * 1.0).astype(np.uint8)) - cv2.dilate(form, np.ones((3, 3), np.uint8))
        ring = (ring > 0).astype(np.float32)
        if kern.sum() < 0.6 * ls * ls:
            continue
        treffer = cv2.filter2D(ink, -1, kern, borderType=cv2.BORDER_CONSTANT) / kern.sum()
        stoer = cv2.filter2D(frei, -1, ring, borderType=cv2.BORDER_CONSTANT) / ring.sum()
        vor = cv2.filter2D(bild.ck.astype(np.float32), -1, kern, borderType=cv2.BORDER_CONSTANT) / kern.sum()
        eigen = cv2.filter2D((cv2.dilate(rest, np.ones((3, 3), np.uint8)) > 0).astype(np.float32), -1, kern, borderType=cv2.BORDER_CONSTANT) / kern.sum()
        wert = treffer - 0.8 * stoer - (eigen < 0.55) - (vor > 0.25)
        bild.muster[art] = (kern, ring, len(stapel), len(mitten))
        # Lage des obersten Punkts (Kügelchen) im Zeichen: danach zählt [kugeln], wie viele es wirklich sind
        kugel = None
        if art != "p4":
            z = np.nonzero(form.any(1))[0]; li = form[z].argmax(1)
            oben = z[: max(1, int(1.1 * ls))]; lo = li[: len(oben)]
            zug = oben[lo <= lo.min() + 0.25 * ls]; zug = zug[zug < zug[0] + 0.8 * ls]
            kugel = (lo.min() + 0.33 * ls - rx, float(zug.mean()) - ry)
        ys, xs = np.nonzero(form)
        kasten = (int(xs.min()) - rx, int(ys.min()) - ry, int(np.ptp(xs)) + 1, int(np.ptp(ys)) + 1)
        for _ in range(200):
            _, g, _, (x, y) = cv2.minMaxLoc(wert)
            if g < 0.6:
                break
            wert[max(0, y - int(1.2 * ls)):y + int(1.2 * ls), max(0, x - int(0.8 * ls)):x + int(0.8 * ls)] = -1
            if treffer[y, x] > 0.86 and stoer[y, x] < 0.225 or treffer[y, x] > (0.78 if eigen[y, x] > 0.7 else 0.79) and stoer[y, x] < 0.09 or art != "p4" and treffer[y, x] > 0.76 and stoer[y, x] < 0.125 and eigen[y, x] > 0.7:
                box = [x + kasten[0], y + kasten[1], kasten[2], kasten[3]]
                t_ = tl[max(0, box[1]):box[1] + box[3], max(0, box[0]):box[0] + box[2]]; t_ = t_[t_ > 0]
                if t_.size and ts[np.bincount(t_).argmax()][3] > 1.6 * box[3] + 0.5 * ls:
                    continue
                wahl = art
                if kugel is not None:
                    auf, ab = kugeln(x + kugel[0], y + kugel[1])
                    if auf + ab > 3:
                        continue
                    wahl = ("p8", "p16", "p32", "p64")[auf + ab]
                    if auf: box[1] -= int(auf * ls); box[3] += int(auf * ls)
                fund.append((g + 0.02 * kern.sum() / ls / ls, (float(treffer[y, x]), float(stoer[y, x]), float(eigen[y, x]), float(vor[y, x])), wahl, tuple(box)))
    out = []
    mitte = lambda b: (b[0] + b[2] / 2, b[1] + b[3] / 2)
    for _, g, art, box in sorted(fund, key=lambda f: -f[0]):
        cx, cy = mitte(box)
        if any(abs(o.x - cx) < ls and abs(o.y - cy) < 1.8 * ls for o in out):
            continue
        ss = [s for s in bild.systeme if s.xs[0] + ls < cx < s.xs[-1] + ls]
        if not ss:
            continue
        sy = min(ss, key=lambda s: abs(s.y(cx, 2) - cy))
        if abs(sy.y(cx, 2) - cy) > 6.5 * ls:
            continue
        p = Pause(cx, cy, sy, art, box); p.sicher = g
        out.append(p)
    # Mit gutem Muster gilt es allein; sonst bleibt, was die Bauweise gezeigt hat
    klar = {"p4": bild.muster.get("p4", (0, 0, 0))[2] >= 3}
    klar["p8"] = klar["p16"] = klar["p32"] = klar["p64"] = max((v[2] for k, v in bild.muster.items() if k != "p4"), default=0) >= 3
    def fremd(p):
        x, y, w, h = p.box
        return bild.ck[y:y + h, x:x + w].mean() > 0.15 or any(a - ls < p.x < b + ls and abs(p.y - s.y(p.x, 2)) < 3 * ls for a, b, s, _ in bild.schluessel) or p.x > p.sy.xs[-1] - 1.2 * ls
    return out + [p for p in pp if not klar.get(p.art) and not fremd(p) and not any(abs(o.x - p.x) < ls and abs(o.y - p.y) < 1.8 * ls for o in out)]


def punkte(bild, stuecke, kk, pp):
    """Verlängerungspunkte rechts neben Kopf oder Pause"""
    import cv2

    ls = bild.ls
    pk0 = pk = [(x + w / 2, y + h / 2) for x, y, w, h, a in stuecke if 0.2 * ls <= w <= 0.72 * ls and 0.2 * ls <= h <= 0.92 * ls and a > 0.11 * ls * ls]
    def allein(x, y):
        a, b = int(0.62 * ls), int(0.36 * ls)
        t = bild.frei[max(0, int(y) - a):int(y) + a + 1, max(0, int(x) - a):int(x) + a + 1].copy()
        c = t.shape[0] // 2, t.shape[1] // 2
        # Hilfslinien (dünn und waagrecht) und der zweite Punkt daneben stören nicht
        flach = cv2.morphologyEx(t, cv2.MORPH_OPEN, np.ones((1, max(4, int(0.42 * ls))), np.uint8)); dick = cv2.morphologyEx(t, cv2.MORPH_OPEN, np.ones((max(3, int(0.42 * ls)), 1), np.uint8))
        t[(flach > 0) & (dick == 0)] = 0
        for u, w in pk0:
            if 0.3 * ls < abs(u - x) < 1.0 * ls and abs(w - y) < 0.25 * ls:
                e = int(u) - max(0, int(x) - a); f = int(0.3 * ls); t[max(0, c[0] - f):c[0] + f + 1, max(0, e - f):max(0, e + f + 1)] = 0
        n = t.sum(); i = t[max(0, c[0] - b):c[0] + b + 1, max(0, c[1] - b):c[1] + b + 1].sum()
        return n - i < 0.1 * ls * ls
    pk = [p for p in pk if allein(*p)]
    frei = set(range(len(pk)))
    for ziel in kk + pp:
        if isinstance(ziel, Kopf):
            # näher am Kopf liegt nur der Rest einer Hilfslinie
            ab, y, hoch = ziel.x + 1.25 * ls, ziel.y - 0.2 * ls, 0.45 * ls
        else:
            # Im System hängt am Punkt oft ein Stück Notenlinie: höher als breit ist hier erlaubt
            x, y, n = ziel.box[0] + ziel.box[2], ziel.y, 0
            while n < 2:
                z = [(u, v) for u, v, w, h, a in ((u + w / 2, v + h / 2, w, h, a) for u, v, w, h, a in stuecke) if 0.3 * ls < w < 0.76 * ls and 0.28 * ls < h < 1.4 * ls and 0.15 * ls * ls < a < 0.6 * ls * ls
                     and (0.35 if n == 0 else 0.5) * ls < u - x < (1.05 if n == 0 else 1.25) * ls and (-1.1 * ls < v - y < 0.15 * ls if n == 0 else abs(v - y) < 0.35 * ls)]
                if not z:
                    break
                x, y = min(z); n += 1
            ziel.punkte = n
            continue
        x, n = ab, 0
        while n < 2:
            z = [i for i in frei if x - (0.05 if n or pk[i][1] > y - 0.05 * ls else 0.25) * ls < pk[i][0] < x + (1.15 if n == 0 else 0.95) * ls and abs(pk[i][1] - y) < hoch]
            if not z:
                break
            i = min(z, key=lambda i: pk[i][0]); n += 1; x, y, hoch = pk[i][0] + 0.2 * ls, pk[i][1], 0.25 * ls
            frei.discard(i)
        ziel.punkte = n
    # Punkte, die ein Fähnchen oder eine Linie berühren, sind kein eigenes Stück: rund, gefüllt, rundum fast frei, nichts verbindet sie mit dem Kopf
    f = (bild.frei > 0).astype(np.float32); r = max(2, int(round(0.2 * ls))); g = r + 4
    yy, xx = np.mgrid[-g:g + 1, -g:g + 1]; ab = np.hypot(yy, xx); D = (ab <= r + 0.2).astype(np.float32); K = ((ab >= r + 2) & (ab <= r + 3.6)).astype(np.float32)
    dv, kv = cv2.filter2D(f, -1, D) / D.sum(), cv2.filter2D(f, -1, K) / K.sum()
    for k in kk:
        if k.punkte or k.klein or not 2 * ls < k.y < bild.H - 2 * ls or not k.x < bild.W - 4 * ls: continue
        y0, x0 = int(k.y - 0.75 * ls), int(k.x + 1.1 * ls); a = dv[y0:int(k.y + 0.4 * ls), x0:int(k.x + 2.1 * ls)]; b = kv[y0:int(k.y + 0.4 * ls), x0:int(k.x + 2.1 * ls)]
        for i, j in sorted(zip(*np.nonzero((a > 0.82) & (b < 0.27) | (a > 0.76) & (b < 0.1))), key=lambda p: b[p] * 0.6 - a[p]):
            y, x = y0 + i, x0 + j; w = int(round(0.5 * ls)); m = int(0.7 * ls)
            links = f[y - 1:y + 2, int(k.x + 0.5 * ls):x - max(1, int(0.2 * ls))].max(0).min(initial=1) > 0; rechts = f[y - 1:y + 2, x + int(0.45 * ls):x + m].max()
            oben, unten = f[y - w, x - 1:x + 2].max(), f[y + w, x - 1:x + 2].max()
            if unten and (f[y + w - 1:y + w + 2, x - w:x + w + 1].max(0).mean() > 0.9 or k.sy is not None and any(abs(k.sy.y(x, z) - y - w) < 0.2 * ls for z in range(5))): unten = 0      # Notenlinie darunter
            if links or rechts or oben and unten or bild.ck[y, x]: continue
            if k.sy is not None and any(abs(k.sy.y(x, z) - y) < 0.2 * ls for z in range(5)): continue      # Punkte stehen nie auf einer Linie
            k.punkte = 1; break
    # ein Punkt je Hals genügt (Akkord über mehrere Systeme: jeder Kopf hat seinen)


def dyn_pruefen(bild, dyn):
    """Gegenprobe mit dem f der Seite: übersehenes erstes f einer Kette, „ffff“ als „mf“ oder „ff“ als „p“ gelesen; Unsicheres fällt weg"""
    import cv2

    ls, mu, st = bild.ls, bild.dynmuster.get("f"), bild.dynschritt.get("f", 0)
    if mu is None or not st:
        return dyn
    f = cv2.GaussianBlur((bild.frei > 0).astype(np.float32), (3, 3), 0); out = []
    def spitzen(z):
        """wo ein f steht: (Mitte in f-Schritten ab dem linken Rand, Güte)"""
        x, y, w, h = z.box; r = int(2.2 * st); x0 = max(0, x - r)
        t = f[max(0, y - 6):y + h + 6, x0:x + w + r]
        if t.shape[0] < mu.shape[0] or t.shape[1] < mu.shape[1]: return []
        v = cv2.matchTemplate(t, mu, cv2.TM_CCOEFF_NORMED).max(0); pp = []
        while v.max() > 0.45:
            i = int(v.argmax()); pp.append(((i + mu.shape[1] / 2 - (x - x0)) / st, float(v[i]))); v[max(0, i - int(0.7 * st)):i + int(0.7 * st) + 1] = -1
        return sorted(pp)
    def neu(z, links, art):
        x, y, w, h = z.box; a = int(x + links * st); q = Zeichen(art, (a, y, x + w - a, h), z.sicher); q.klammer = z.klammer; q.sy = z.sy
        return q
    for z in dyn:
        pp = spitzen(z)
        if set(z.art) == {"f"} and len(z.art) < 4 and any(-0.6 < a < -0.1 and g > (0.68 if len(z.art) > 2 else 0.6) for a, g in pp):
            x, y, w, h = z.box; a_ = max(0, int(x - 1.4 * st)); _, _, st_, _ = cv2.connectedComponentsWithStats((bild.frei[y:y + h, a_:x + w + int(1.3 * ls)] > 0).astype(np.uint8), connectivity=8)
            schmal = [(a_ + int(q[0]), a_ + int(q[0] + q[2])) for q in st_[1:] if q[2] < 1.2 * ls and q[3] > 0.7 * h]
            if any(l < x + 0.4 * ls for l, _ in schmal) and any(l > x + w - 0.8 * ls and r_ > x + w + 0.3 * ls for l, r_ in schmal): z.klammer = True        # „(fff)“
            else: z = neu(z, -1.1, z.art + "f")
        elif z.art == "mf":
            letzte = [a for a, g in pp if a > 1.4 and g > 0.55]
            if letzte and max(letzte) < 2.1: z = neu(z, -2.2, "ffff")
        elif z.art == "p" and z.sicher < 0.6 and len([1 for a, g in pp if 0.4 < a < 2.2 and g > 0.55]) == 2:
            z = neu(z, 0, "ff"); z.sicher = 0.6
        if "m" in z.art:        # „dimin.“: links und rechts stehen weitere Buchstaben
            x, y, w, h = z.box; r_ = int(1.1 * ls)
            if min(bild.frei[y + h // 3:y + h, max(0, x - r_):x].any(0).sum(), bild.frei[y + h // 3:y + h, x + w:x + w + r_].any(0).sum()) > 0.6 * r_: continue
        if z.sicher < 0.6 and len(z.art) < 3 or any(z.y > max(s.y(z.x, 4) for s in bild.systeme) + 4.5 * ls for _ in (0,)) and z.sicher < 0.62:
            continue
        out.append(z)
    return out


def im_text(bild, z):
    """Weit unter dem letzten System in einer durchlaufenden Textzeile: ein Buchstabe des Copyright-Vermerks, keine Lautstärke"""
    ls = bild.ls; x, y, w, h = z.box
    if z.y - max(s.y(z.x, 4) for s in bild.systeme) < 4.5 * ls: return False
    zeile = bild.ink[y + h // 3:y + h] > 0; n = int(40 * ls)
    return any(t.shape[1] > 0.5 * n and t.any(0).mean() > 0.5 for t in (zeile[:, max(0, x - n):x], zeile[:, x + w:x + w + n]))


def _bauch(t):
    """Um wie viele Bildpunkte die Mitte eines Strichs neben der Geraden zwischen seinen Enden liegt: „(“ < 0 < „)“, ein f etwa 0"""
    n = t.sum(1); y = np.nonzero(n)[0]
    if len(y) < 9: return 0.0
    m = (t * np.arange(t.shape[1])).sum(1)[y] / n[y]; k = max(2, len(y) // 6); mitte = len(y) // 2
    return float(m[mitte - k // 2:mitte + k // 2 + 1].mean() - (m[:k].mean() + m[-k:].mean()) / 2)


def zweite_koepfe(bild, hh, kk):
    """
    Sekunden, deren zweiter Kopf in der Kopf-Ebene fehlt: in der übrigen Tinte ein kopfgroßer voller Fleck auf der anderen Seite des Halses,
    einen halben Linienabstand höher oder tiefer.
    """
    import cv2

    ls, m, neu = bild.ls, bild.rest, 0
    n, lab, st, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8)), connectivity=8)
    for i in range(1, n):
        x, y, w, h_, a = (int(v) for v in st[i])
        if not (0.5 * ls < w < 1.7 * ls and 0.62 * ls < h_ < 1.35 * ls and a > 0.52 * w * h_ and a > 0.45 * ls * ls):
            continue
        cx, cy = x + w / 2, y + h_ / 2
        for h in hh:
            sx = 1 if cx > h.x else -1
            rand = (x - h.x if sx > 0 else h.x - x - w) / ls
            if not (h.koepfe and -0.35 < rand < 0.6 and h.y0 - 0.8 * ls < cy < h.y1 + 0.8 * ls) or any((o.x - h.x) * sx > 0 and abs(o.y - cy) < 0.8 * ls for o in h.koepfe):
                continue
            if any((o.x - h.x) * sx < 0 and 0.25 * ls < abs(o.y - cy) < 0.8 * ls for o in h.koepfe):
                k = Kopf(float(h.x + sx * 0.6 * ls), float(cy))
                if lage(bild, k, bild.systeme):
                    k.hals = h; h.koepfe.append(k); kk.append(k); neu += 1; m[y:y + h_, x:x + w][lab[y:y + h_, x:x + w] == i] = 0
                    bild.zweite = getattr(bild, "zweite", []) + [(int(cx), int(cy))]
                break
    return neu


def verdeckte_pausen(bild, kk, pp):
    """Pausen, die die Vorzeichen-Ebene geschluckt hat: Tinte dieser Ebene, die weder Vorzeichen noch Schlüssel ist"""
    import cv2
    import vomblatt_eye

    ls, neu = bild.ls, []
    t = ((bild.rest > 0) | (bild.ck & (bild.frei > 0))).astype(np.uint8)
    for z in bild.vz + bild.dyn:
        x, y, w, h = (int(v) for v in z.box); t[max(0, y - 2):y + h + 3, max(0, x - 2):x + w + 3] = 0
    for a, b, s, _ in bild.schluessel:
        t[max(0, int(s.y(a, 0) - 2.5 * ls)):int(s.y(a, 4) + 2 * ls), max(0, int(a - 0.3 * ls)):int(b + 0.4 * ls)] = 0
    for p in pp:
        x, y, w, h = (int(v) for v in p.box); t[max(0, y - 2):y + h + 3, max(0, x - 2):x + w + 3] = 0
    z = cv2.morphologyEx(t, cv2.MORPH_CLOSE, np.ones((max(3, int(0.45 * ls)), 3), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    kand, bilder = [], []
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        if not (0.6 * ls < w < 2 * ls and 1.7 * ls < h < 4 * ls and a > 0.6 * ls * ls) or any(x - 2 < k.x < x + w + 2 and y - 2 < k.y < y + h + 2 for k in kk): continue
        cx, cy = x + w / 2, y + h / 2
        ss = [s for s in bild.systeme if s.xs[0] + 3 * ls < cx < s.xs[-1] - ls]
        sy = min(ss, key=lambda s: abs(s.y(cx, 2) - cy), default=None)
        if sy is None or abs(sy.y(cx, 2) - cy) > 1.3 * ls: continue
        q = vomblatt_eye.patch(255 - 215 * np.where(lab == i, t, 0).astype(np.uint8), x, y, x + w, y + h, ls, ls, **vomblatt_eye.PAUSE)
        if q is not None: kand.append((x, y, w, h, sy)); bilder.append(q)
    bild.verdeckt = []
    for (x, y, w, h, sy), (art, g, _) in zip(kand, vomblatt_eye.lesen("pause", bilder) if bilder else []):
        bild.verdeckt.append((x, y, w, h, art, round(float(g), 2)))
        if art in ("p8", "p16", "p32", "p4") and g > 0.9:
            if art == "p32" and h < 3.4 * ls: art = "p16"
            p = Pause(x + w / 2, y + h / 2, sy, art, (x, y, w, h)); p.sicher = g; neu.append(p); bild.rest[y:y + h, x:x + w] = 0
    return neu


def nachlese(bild, pp):
    """
    Was nach allem anderen als eigenes Stück Tinte übrig ist, wird noch einmal für sich angesehen – hier stört nichts mehr daneben, deshalb genügen
    schwächere Zeichen: Lautstärken (Musterbuchstaben der Seite), kurze Wellenlinien, Viertelpausen. Liefert neue Pausen.
    """
    import cv2
    import vomblatt_eye

    ls, m, neu = bild.ls, bild.rest, []
    frei = cv2.GaussianBlur((m > 0).astype(np.float32), (3, 3), 0)
    z = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.42 * ls)), max(3, int(0.35 * ls))), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    papier = float(np.percentile(bild.gray, 90))
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        ss = [s for s in bild.systeme if s.xs[0] - 2 * ls < x + w / 2 < s.xs[-1] + 2 * ls and s.y(x, 0) - 11 * ls < y + h / 2 < s.y(x, 4) + 11 * ls]
        if not ss:
            continue
        if any(p.box[0] - 2 <= x + w / 2 <= p.box[0] + p.box[2] + 2 and p.box[1] - 2 <= y + h / 2 <= p.box[1] + p.box[3] + 2 for p in pp):
            continue
        def weg():
            m[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i] = 0
        # Lautstärke: so viele Musterbuchstaben nebeneinander, wie das Stück breit ist
        beste = (0.0, "")
        for b, mu in getattr(bild, "dynmuster", {}).items():
            H, B = mu.shape; schritt = bild.dynschritt[b]
            k = int(round((w - (B - 2)) / schritt)) + 1
            if not (1 <= k <= 4 and abs(h - (H - 4)) < 0.75 * ls and abs(w - (B - 2) - (k - 1) * schritt) < 0.55 * schritt):
                continue
            t = np.zeros((h + 14, w + 14), np.float32); t[7:7 + h, 7:7 + w] = frei[y:y + h, x:x + w] * (lab[y:y + h, x:x + w] == i)
            t = np.pad(t, ((0, max(0, H - h)), (0, max(0, B - w))))
            q = cv2.matchTemplate(t, mu, cv2.TM_CCOEFF_NORMED)
            werte = []
            for j in range(k):
                u = 6 + j * (w - (B - 2)) / max(1, k - 1) if k > 1 else 6 + (w - B + 2) / 2
                f = q[:, max(0, int(u - 0.3 * schritt)):int(u + 0.3 * schritt) + 1]
                werte.append(float(f.max()) if f.size else 0.0)
            v = float(np.mean(werte))
            if v > beste[0]: beste = (v, b * k)
        # Fehlt einer gelesenen Kette nur der Buchstabe am Rand, gehört er dazu
        bauch = _bauch(lab[y:y + h, x:x + w] == i) / ls if beste[1] == "f" else 0.0
        nb = [d for d in bild.dyn if beste[1][:1] == "f" and beste[0] > 0.4 and set(d.art) <= set("pf") and abs(d.y - y - h / 2) < 0.6 * ls and max(x - d.box[0] - d.box[2], d.box[0] - x - w) < 0.45 * ls and (len(d.art) == 1 or d.art[0] == "f")
              and min(x + w, d.box[0] + d.box[2]) - max(x, d.box[0]) < 0.5 * w and len(d.art) + len(beste[1]) <= 4]
        if nb and (nb[0].klammer or bauch < -0.17 and x < nb[0].box[0] or bauch > 0.17 and x > nb[0].box[0]):       # „(fff)“
            nb[0].klammer = True; weg(); continue
        if nb:
            d = nb[0]; a_, b_ = min(x, d.box[0]), max(x + w, d.box[0] + d.box[2])
            bild.dyn.remove(d); d2 = Zeichen("f" * (len(d.art) + len(beste[1])), (a_, d.box[1], b_ - a_, d.box[3]), d.sicher); d2.klammer = d.klammer; bild.dyn.append(d2); weg(); continue
        voll = bild.ink[y:y + h, x:x + w].mean() > 0.72 if len(beste[1]) == 1 else False
        if beste[0] > (0.62 if beste[1][:1] == "p" else 0.52) and not voll and not (beste[0] < 0.62 and (y + h / 2 > max(s.y(x, 4) for s in ss) + 5 * ls or len(beste[1]) == 1 and any(0 < x - d.box[0] - d.box[2] + 3 < 0.8 * ls and abs(d.y - y - h / 2) < ls for d in bild.dyn))) and not any(abs(d.x - x - w / 2) < 0.5 * (d.box[2] + w) and abs(d.y - y - h / 2) < ls for d in bild.dyn):
            d = Zeichen(beste[1], (x, y, w, h), beste[0]); bild.dyn.append(d); weg(); continue
        # Welle: schmal, dicker als ein Hals, die Mitte pendelt
        if 0.4 * ls < w < 1.2 * ls and h > 3.0 * ls:
            t = np.clip(papier - bild.gray[y:y + h, x:x + w].astype(np.float32) - 25, 0, None) * cv2.dilate((lab[y:y + h, x:x + w] == i).astype(np.uint8), np.ones((3, 3), np.uint8))
            su = t.sum(1); mi = (t * np.arange(w)).sum(1) / np.maximum(su, 1)
            k = max(3, int(1.4 * ls)) | 1
            mi = mi - np.convolve(np.pad(mi, k // 2, mode="edge"), np.ones(k) / k, "valid")
            br = float(np.median((m[y:y + h, x:x + w] > 0).sum(1))) / ls
            vz_ = np.sign(mi[np.abs(mi) > 0.03 * ls]); wechsel = int((np.diff(vz_) != 0).sum()) / (h / ls)
            if 0.28 <= br <= 0.7 and (wechsel > 0.9 and np.std(mi) > 0.045 * ls and h > 3.4 * ls or wechsel > 1.3 and np.std(mi) > 0.036 * ls) and not bild.nh[y:y + h, x:x + w].any():
                o = Welle(); o.x, o.y0, o.y1 = x + w / 2, y, y + h
                e = max(3, int(0.75 * ls)); g = np.convolve(su / max(1.0, float(np.median(su))), np.ones(3) / 3, "same"); ob, un = g[:e].max(), g[-e:].max()
                o.richtung = 1 if ob > max(un + 0.1, 1.22) else -1 if un > max(ob + 0.1, 1.22) else 0
                o.box = (x, y, w, h); o.ereignis = None; bild.wellen.append(o); weg(); continue
        if 0.45 * ls < w < 1.5 * ls and 1.9 * ls < h < 3.5 * ls:
            cx, cy = x + w / 2, y + h / 2; sy = min(ss, key=lambda s: abs(s.y(cx, 2) - cy))
            if abs(sy.y(cx, 2) - cy) < 1.2 * ls and cx < sy.xs[-1] - 1.5 * ls and not any(abs(o.x - cx) < ls and abs(o.y - cy) < 2 * ls for o in pp):
                q = [vomblatt_eye.patch(b_, x, y, x + w, y + h, ls, ls, **vomblatt_eye.PAUSE) for b_ in (bild.blank, 255 - 215 * m)]
                gel = [g for g in vomblatt_eye.lesen("pause", [v for v in q if v is not None]) if g[0] == "p4" and g[1] > 0.6 or g[0] in WERT and g[1] > 0.9]
                if not gel and "p4" in bild.muster and 2.3 * ls < h < 3.3 * ls and w < 1.3 * ls:
                    kern = bild.muster["p4"][0]; r = [int(0.4 * ls)] * 2; a_ = (int(cy) - kern.shape[0] // 2 - r[0], int(cx) - kern.shape[1] // 2 - r[1])
                    if min(a_) >= 0:
                        t = cv2.dilate((m > 0).astype(np.uint8), np.ones((3, 3), np.uint8))[a_[0]:a_[0] + kern.shape[0] + 2 * r[0], a_[1]:a_[1] + kern.shape[1] + 2 * r[1]].astype(np.float32)
                        if t.shape[0] >= kern.shape[0] and t.shape[1] >= kern.shape[1]:
                            g_ = float(cv2.matchTemplate(t, kern, cv2.TM_CCORR).max() / kern.sum()); bild.p4werte = getattr(bild, "p4werte", []) + [(x, y, round(g_, 2))]
                            if g_ > 0.86: gel = [("p4", g_)]
                if gel:
                    gel = max(gel, key=lambda g: g[1]); p = Pause(cx, cy, sy, gel[0], (x, y, w, h)); p.sicher = gel[1]; neu.append(p)
    return neu


def spaete_vorzeichen(bild, kk):
    """Vorzeichen, die die Vorzeichen-Ebene nicht kennt: unerklärte Tinte links vom Kopf, in der das Netz klar ein Zeichen sieht (auch kleine vor Vorschlägen)"""
    import vomblatt_eye

    ls, m = bild.ls, bild.rest > 0
    paare, bilder = [], []
    for k in kk:
        if k.vz is not None: continue
        for f in ((0.72, 1.0) if k.klein else (1.0,)):
            for d in np.arange(1.15, 3.1, 0.17):
                cx = k.x - d * ls * f
                t = m[max(0, int(k.y - 1.3 * ls * f)):int(k.y + 1.3 * ls * f), max(0, int(cx - 0.5 * ls * f)):int(cx + 0.5 * ls * f) + 1]
                if t.sum() < 0.55 * (ls * f) ** 2 or t.any(1).mean() < 0.6: continue
                q = vomblatt_eye.vor_patch(bild.gray, cx, k.y, ls * f, ls * f)
                if q is not None: paare.append((k, cx, f)); bilder.append(q)
    beste = {}
    for (k, cx, f), (art, g, _) in zip(paare, vomblatt_eye.lesen("vor", bilder) if bilder else []):
        if art in ("kreuz", "aufloes", "be") and g > beste.get(id(k), (0,))[0]: beste[id(k)] = (g, art, cx, f, k)
    bild.spaet = [(int(k.x), int(k.y), art, round(float(g), 2)) for g, art, cx, f, k in beste.values()]
    for g, art, cx, f, k in sorted(beste.values(), key=lambda b: -b[0]):
        if g < 0.95 or any(abs(z.x - cx) < 0.8 * ls * f and abs(z.y - k.y) < 1.5 * ls * f for z in bild.vz): continue
        if art == "be": art = kein_be(bild, k, cx, f) or art
        k.vz = art; z = Zeichen(art, (int(cx - 0.55 * ls * f), int(k.y - 1.45 * ls * f), int(1.1 * ls * f), int(2.9 * ls * f)), g); z.sy = k.sy; bild.vz.append(z)
        x, y, w, h = z.box; m[y:y + h, x:x + w] = False; bild.rest[y:y + h, x:x + w] = 0


def bis_zum_balken(bild, hh):
    """Endet ein Hals an einer Notenlinie kurz vor seinem Balken (die Linie wurde herausgenommen), reicht er in Wirklichkeit bis dorthin"""
    ls = bild.ls; bild.laenger = []
    def balken_(x, y):
        return any(bild.ink[int(y) - int(0.2 * ls):int(y) + int(0.2 * ls) + 1, int(x + dx * 0.5 * ls) if dx > 0 else int(x - 1.6 * ls):int(x + 1.6 * ls) if dx > 0 else int(x - 0.5 * ls)].mean() > 0.93 for dx in (-1, 1))
    for h in hh:
        if not h.koepfe: continue
        o, u = min(k.y for k in h.koepfe), max(k.y for k in h.koepfe)
        for d in ([1] if h.y1 - u > o - h.y0 else [-1]):
            f = h.y1 if d > 0 else h.y0
            if abs(f - (u if d > 0 else o)) < 1.2 * ls or not 2 * ls < f < bild.H - 2 * ls: continue
            y, luecke = f, 0
            while abs(y - f) < 2.4 * ls and luecke < 2 and 2 * ls < y < bild.H - 2 * ls:
                y += d; luecke = 0 if bild.ink[int(y), int(round(h.x)) - 1:int(round(h.x)) + 5].any() else luecke + 1
            if luecke and abs(y - f) > 0.6 * ls and balken_(h.x, y - d * (luecke + 0.3 * ls)):
                bild.laenger.append((round(h.x), round(f), round(y)))
                if d > 0: h.y1 = float(y - luecke)
                else: h.y0 = float(y + luecke)


def unechte(bild, hh, kk, trem=False):
    """
    Köpfe, die keine sind. [trem]: auf den Tremolostrichen eines Halses (dünner als ein Kopf, zwischen dem echten Kopf und dem freien Ende); sonst was kaum
    Tinte hat (Punkt, Buchstabe) und was auf einem erkannten Vorzeichen sitzt.
    """
    ls = bild.ls; wert = fuelle(bild, kk); weg = []
    for k in kk:
        v = k.fuelle / max(1e-6, wert)
        if trem:
            if v > 0.92: continue
            for h in hh:
                andere = [o for o in h.koepfe if o is not k and o.fuelle > 0.92 * wert]
                if not andere or abs(h.x - k.x) > 0.8 * ls or not h.y0 - 0.2 * ls < k.y < h.y1 + 0.2 * ls or len(h.koepfe) > 2: continue
                o = min(andere, key=lambda o: abs(o.y - k.y)); auf = o.y - h.y0 > h.y1 - o.y
                if (o.y - k.y if auf else k.y - o.y) < 1.4 * ls or max(o.y - h.y0, h.y1 - o.y) > 7 * ls: continue
                # links und rechts vom Hals mindestens zwei Striche übereinander
                a, b = (h.y0, o.y - 0.6 * ls) if auf else (o.y + 0.6 * ls, h.y1); n = []
                for dx in (-0.4, 0.4):
                    c = bild.frei[max(0, int(a)):int(b) + 1, int(round(h.x + dx * ls))] > 0
                    n.append(sum(1 if q - p < 1.15 * ls else 2 for p, q in _laeufe(c, int(0.3 * ls))))
                if min(n) >= 2: weg.append(k); break
        elif v < 0.55 or v < 0.9 and any(z.art == "kreuz" and abs(k.x - z.x) < 0.45 * ls and abs(k.y - z.y) < 1.0 * ls for z in bild.vz): weg.append(k)
    ids = {id(k) for k in weg}
    for h in hh: h.koepfe = [k for k in h.koepfe if id(k) not in ids]
    kk[:] = [k for k in kk if id(k) not in ids]
    bild.unecht = getattr(bild, "unecht", []) + [(round(k.x), round(k.y)) for k in weg]


def stimmen_teilen(bild, hh):
    """Zwei Köpfe dicht übereinander, rechts ein Hals nach oben, links einer nach unten: zwei Stimmen, jede mit ihrem Kopf, kein Akkord"""
    ls = bild.ls
    def tinte(x, a, b):
        t = bild.ink[max(0, int(a)):max(0, int(b)), max(0, int(round(x)) - 2):int(round(x)) + 3]
        return float(t.max(1).mean()) if t.size else 0.0
    def eigener(x, y, dy):
        """Hals ab dem Kopf, so weit die Tinte geht"""
        e, leer = y + dy * 0.6 * ls, 0
        while 2 < e < bild.H - 2 and leer < 0.3 * ls and abs(e - y) < 9 * ls:
            e += dy; leer = 0 if bild.ink[int(e), int(round(x)) - 1:int(round(x)) + 2].any() else leer + 1
        e -= dy * leer; h = Hals(float(x), float(min(y, e)), float(max(y, e))); neue.append(h); return h
    neue = []
    for a in list(hh):
        for d in list(hh):
            if a is d or not 0.5 * ls < a.x - d.x < 1.25 * ls: continue
            kk = sorted({id(k): k for k in a.koepfe + d.koepfe}.values(), key=lambda k: k.y)
            for o, u in zip(kk, kk[1:]):
                if not 0.6 * ls < u.y - o.y < 1.4 * ls or abs(u.x - o.x) > 0.6 * ls or not (d.x < u.x + 0.2 * ls and o.x - 0.2 * ls < a.x): continue
                if a.y0 > o.y - 2 * ls or d.y1 < u.y + 1.5 * ls: continue
                if tinte(a.x, o.y - 1.9 * ls, o.y - 0.6 * ls) < 0.85 or tinte(d.x, u.y + 0.6 * ls, u.y + 1.7 * ls) < 0.85: continue
                if tinte(d.x - 0.15 * ls, o.y - 1.9 * ls, o.y - 0.8 * ls) > 0.6 or tinte(a.x + 0.15 * ls, u.y + 0.8 * ls, u.y + 1.9 * ls) > 0.6: continue
                # ein Strich in derselben Flucht, aber weit weg, ist nicht der Hals dieses Kopfs
                if a.y1 < o.y - 1.5 * ls:
                    a.koepfe = [k for k in a.koepfe if k is not o]; a = eigener(a.x, o.y, -1); kk = [k for k in kk if k.y > a.y0]
                if d.y0 > u.y + 1.5 * ls:
                    d.koepfe = [k for k in d.koepfe if k is not u]; d = eigener(d.x, u.y, 1); kk = [k for k in kk if k.y < d.y1]
                a.koepfe = [k for k in kk if k.y <= o.y]; d.koepfe = [k for k in kk if k.y >= u.y]
                for h in (a, d):
                    for k in h.koepfe: k.hals = h
                a.y1 = min(a.y1, o.y); d.y0 = max(d.y0, u.y); bild.geteilt = getattr(bild, "geteilt", []) + [(round(o.x), round(o.y))]
                break
    hh += neue


def zweiter_hals(bild, hh):
    """Unter (oder über) einem Akkord mit Hals hängt noch ein zweiter, dicht mit Tremolostrichen besetzter: eine zweite Stimme auf denselben Köpfen"""
    import cv2

    ls, m, neu = bild.ls, bild.rest, []
    n, lab, st, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((max(3, int(0.35 * ls)), 3), np.uint8)), connectivity=8)
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        if not (0.75 * ls < w < 1.9 * ls and 1.7 * ls < h < 5 * ls) or a < 0.4 * w * h: continue
        t = lab[y:y + h, x:x + w] == i
        sp = t.mean(0); mitte = int(np.argmax(np.convolve(sp, np.ones(3) / 3, "same")))
        if sp[max(0, mitte - 1):mitte + 2].max() < 0.93: continue
        breit = t.sum(1) > 0.55 * w; striche = int((np.diff(np.concatenate([[0], breit.astype(int)])) == 1).sum())
        striche = max(striche, int(round(breit.sum() / (0.85 * ls))))
        if not 1 <= striche <= 4: continue
        for g in hh:
            if not g.koepfe: continue
            o, u = min(k.y for k in g.koepfe), max(k.y for k in g.koepfe); k = max(g.koepfe, key=lambda k: k.y)
            auf = o - g.y0 > g.y1 - u
            if not auf: k = min(g.koepfe, key=lambda k: k.y)
            rand = y - u if auf else o - (y + h)
            if 0.1 * ls < rand < 1.1 * ls and 0.2 * ls < abs(x + mitte - k.x) < 0.9 * ls and (x + mitte < k.x) == auf:
                h2 = Hals(float(x + mitte), float(u if auf else y), float(y + h if auf else o)); h2.koepfe = [q for q in g.koepfe if abs(q.y - k.y) < 2 * ls]; h2.trem = striche
                if len(g.koepfe) > 1 and min(abs(q.y - k.y) for q in g.koepfe if q is not k) < 1.4 * ls:       # zwei Köpfe übereinander, jeder mit seinem Hals
                    h2.koepfe = [k]; g.koepfe = [q for q in g.koepfe if q is not k]; k.hals = h2
                neu.append(h2); m[y:y + h, x:x + w][t] = 0; break
    return neu


def hohle_koepfe(bild, kk):
    """Halbe Noten: im Kopf ist ein Loch, ringsum von Tinte umschlossen (auch neben einer Hilfslinie, die hindurchläuft)"""
    ls = bild.ls; r = int(round(0.8 * ls)); n = 2 * r + 1; e = int(0.4 * ls)
    for k in kk:
        x, y = int(round(k.x)), int(round(k.y))
        t = bild.gray[max(0, y - r):y + r + 1, max(0, x - r):x + r + 1]
        if t.shape != (n, n):
            continue
        hell = t > 115; war = np.zeros((n, n), bool)
        for a, b in np.argwhere(hell[r - e:r + e + 1, r - e:r + e + 1]) + (r - e):
            if war[a, b]: continue
            # das weiße Feld um diesen Punkt; erreicht es den Rand, ist es das Papier draußen
            feld, stapel, offen, su, sv = 0, [(a, b)], False, 0, 0; war[a, b] = True
            while stapel:
                u, v = stapel.pop(); feld += 1; su += u - r; sv += v - r
                if not (0 < u < n - 1 and 0 < v < n - 1): offen = True; continue
                for c, d in ((u + 1, v), (u - 1, v), (u, v + 1), (u, v - 1)):
                    if hell[c, d] and not war[c, d]: war[c, d] = True; stapel.append((c, d))
            if not offen and feld > 0.04 * ls * ls and np.hypot(su, sv) / feld < 0.33 * ls:
                k.hohl = True
                if k.hals: bild.lochwerte = getattr(bild, 'lochwerte', []) + [(x, y, feld, round(float(np.hypot(su, sv) / feld / ls), 2))]


class Bogen:
    """Halte- oder Nachklangbogen; von/bis: Kopf an seinem Ende oder None"""
    __slots__ = ("x0", "y0", "x1", "y1", "hoch", "von", "bis", "box", "weiter")

    def __init__(self):
        self.weiter = None


def boegen(bild, kk, rr=()):
    """Dünne, flache Bögen in der übrigen Tinte. Notenlinien zerschneiden sie; die Stücke liegen dann auf derselben Kurve"""
    import cv2

    ls, m, out = bild.ls, bild.rest, []
    z = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((3, max(3, int(0.7 * ls))), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    teile = []
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        if w < 0.45 * ls or h > 0.35 * w + 0.75 * ls or w > 40 * ls:
            continue
        t = (lab[y:y + h, x:x + w] == i) & (m[y:y + h, x:x + w] > 0)
        xs = np.nonzero(t.any(0))[0]
        if len(xs) < 0.6 * w:
            continue
        dick = t.sum(0)[xs]
        if np.median(dick) > 0.45 * ls or np.percentile(dick, 90) > 0.72 * ls:
            continue
        mi = (t * np.arange(h)[:, None]).sum(0)[xs] / dick + y
        teile.append((xs + x, mi))
    def kurve(x, y):
        u = (x - x[0]) / max(1.0, x[-1] - x[0]) * 2 - 1
        c = np.polyfit(u, y, 2)
        return c, float(np.abs(np.polyval(c, u) - y).max())
    # Stücke, die zusammen eine glatte Kurve ergeben
    teile.sort(key=lambda t: t[0][0])
    while teile:
        x, y = teile.pop(0)
        weiter = True
        while weiter:
            weiter = False
            for i, (u, v) in enumerate(teile):
                if 0 < u[0] - x[-1] < 2.5 * ls and abs(v[0] - y[-1]) < 0.8 * ls:
                    xx, yy = np.concatenate([x, u]), np.concatenate([y, v])
                    if kurve(xx, yy)[1] < max(0.17, 0.03 * (xx[-1] - xx[0]) / ls) * ls:
                        x, y = xx, yy; teile.pop(i); weiter = True; break
        c, ab = kurve(x, y)
        if x[-1] - x[0] < 1.3 * ls or ab > max(0.22, 0.035 * (x[-1] - x[0]) / ls) * ls or abs(c[0]) < 0.12 * ls or abs(c[0]) > 2.6 * ls or abs(c[1]) > 0.9 * ls + 0.15 * (x[-1] - x[0]):
            continue
        b = Bogen(); b.x0, b.x1 = float(x[0]), float(x[-1]); b.y0, b.y1 = float(np.polyval(c, -1)), float(np.polyval(c, 1)); b.hoch = c[0] > 0
        b.box = (int(x[0]), int(y.min()) - 2, int(x[-1] - x[0]) + 1, int(np.ptp(y)) + 5); b.von = b.bis = None
        out.append(b)
    def passt(k, x, y, seite, hoch):
        d = (x - k.x) * seite
        return -0.5 * ls < d < 2.6 * ls and (-0.4 * ls < k.y - y < 1.7 * ls if hoch else -0.4 * ls < y - k.y < 1.7 * ls)
    # Erst die Haltebögen zwischen zwei gleichen Tönen; was die Resttinte sonst zeigt, sind offene Bögen
    paare = []
    neu = sorted(haltepaare(bild, kk), key=lambda f: f[0].x)
    # Ein gehaltener Ton ist derselbe Ton: ein dort anders gelesenes Vorzeichen war falsch und gilt dann auch für den Rest des Takts nicht
    unecht = [(z, k) for _, _, x0, y0, x1, y1, p in neu for z in bild.vz for k in kk if z.art == "be" and k.vz == "be" and x0 < z.x < x1 + 0.5 * ls and abs(z.y - (y0 + y1) / 2 - p) < 1.1 * ls and 0 < k.x - z.x < 4 * ls and abs(k.y - z.y) < 1.5 * ls]
    for z, k in unecht:
        k.vz = None
        if z in bild.vz: bild.vz.remove(z)
    falsch = [(a, e) for a, e, *_ in neu if e.vz is not None and a.vz is not None and e.alter != a.alter]
    if (falsch or unecht) and rr:
        for a, e in falsch: e.vz = a.vz
        toene(bild, rr, kk)
    for a, e, x0, y0, x1, y1, p in neu:
        b = Bogen(); b.x0, b.y0, b.x1, b.y1, b.hoch, b.von, b.bis = x0, y0, x1, y1, p < 0, a, e
        m_ = (y0 + y1) / 2 + p; o_, u_ = min(y0, y1, m_), max(y0, y1, m_); b.box = (int(x0), int(o_) - 2, int(x1 - x0) + 1, int(u_ - o_) + 5)
        a.haelt = e.gehalten = True; e.alter = a.alter; paare.append(b)
    out = [b for b in out if not any(min(b.x1, o.x1) - max(b.x0, o.x0) > 0.5 * (b.x1 - b.x0) and o.box[1] - ls < b.y0 < o.box[1] + o.box[3] + ls for o in paare)]
    # Kurze Strichreste direkt an einem Kopf sind kein Bogen
    out = [b for b in out if not any(abs(k.y - b.y0) < 0.75 * ls and min(b.x1, k.x + 0.9 * ls) - max(b.x0, k.x - 0.9 * ls) > 0.35 * (b.x1 - b.x0) for k in kk)]
    for b in out:
        a = [k for k in kk if passt(k, b.x0, b.y0, 1, b.hoch)]; e = [k for k in kk if passt(k, b.x1, b.y1, -1, b.hoch)]
        paar = [(abs(k.y - b.y0) + abs(q.y - b.y1) + 0.3 * (abs(k.x - b.x0) + abs(q.x - b.x1)), i, j) for i, k in enumerate(a) for j, q in enumerate(e) if k is not q and k.sy is q.sy and (k.schritt, k.oktave) == (q.schritt, q.oktave) and q.x > k.x + ls]
        if paar:
            _, i, j = min(paar); b.von, b.bis = a[i], e[j]; b.von.haelt = True; b.bis.gehalten = True
            b.bis.alter = b.von.alter if b.bis.vz is None else b.bis.alter
        else:
            b.von = min(a, key=lambda k: abs(k.y - b.y0) + 0.3 * abs(k.x - b.x0), default=None); b.bis = None if b.von else min(e, key=lambda k: abs(k.y - b.y1) + 0.3 * abs(k.x - b.x1), default=None)
    out = [b for b in out if b.von or b.bis]
    # Bogen über den Zeilenwechsel: am Zeilenende offen, der gleiche Ton ist der erste der nächsten Zeile
    for r, n in zip(rr, rr[1:]):
        rand = min(s.xs[-1] for s in r.systeme)
        for b in out:
            if b.von and not b.bis and b.von.sy in r.systeme and b.x1 > rand - 2.5 * ls:
                erste = [k for k in kk if k.sy in n.systeme]; x = min((k.x for k in erste), default=0)
                gleich = [k for k in erste if k.x < x + 1.5 * ls and (k.schritt, k.oktave) == (b.von.schritt, b.von.oktave)]
                if len(gleich) == 1: b.von.haelt = True; b.weiter = gleich[0]; gleich[0].gehalten = True; gleich[0].alter = b.von.alter
    # Offene Bögen (Nachklang) sind mindestens gut drei Linienabstände lang und liegen nicht auf einer Notenlinie
    def auf_linie(b):
        x = (b.x0 + b.x1) / 2; s = min(bild.systeme, key=lambda s: min(abs(s.y(x, i) - b.box[1]) for i in range(5)))
        return min(min(abs(s.y(v, i) - w) for i in range(5)) for v, w in ((b.x0, b.y0),)) < 0.3 * ls and min(abs(s.y(b.x1, i) - b.y1) for i in range(5)) < 0.3 * ls
    out = [b for b in out if b.weiter or b.bis or b.x1 - b.x0 > 3.2 * ls and not auf_linie(b)]
    return paare + [b for b in out if b.von and (b.weiter or not b.bis) or b.bis and not b.von and b.bis.gehalten]


def haltepaare(bild, kk):
    """
    Haltebögen von den Noten her: zwischen einem Kopf und dem nächsten derselben Tonhöhe im selben System eine Bogenlinie durchprobieren.
    So finden sich auch Bögen, die Notenlinien und Hälse mehrfach zerschneiden. Liefert (Kopf, Kopf, x0, y0, x1, y1, Pfeilhöhe).
    """
    ls, ink, funde = bild.ls, bild.ink > 0, []
    H, W = ink.shape; grenze = int(0.5 * ls) + 1
    # Länge des senkrechten Laufs durch jeden Tintenpunkt
    ab = np.zeros((H, W), np.int16); lauf = np.zeros(W, np.int16)
    for y in range(H):
        lauf = np.where(ink[y], lauf + 1, 0); ab[y] = lauf
    for y in range(H - 2, -1, -1):
        ab[y] = np.where(ink[y] & ink[y + 1], ab[y + 1], ab[y])
    drei = lambda m: np.maximum(m, np.maximum(np.pad(m, ((1, 0), (0, 0)))[:-1], np.pad(m, ((0, 1), (0, 0)))[1:]))
    L = drei(ab); fr = drei((bild.frei > 0).astype(np.uint8)) > 0
    karte = np.where(L == 0, -3.0, np.where(L > grenze, -0.6, np.where(fr, 1.0, 0.0))).astype(np.float32)
    gruppen = {}
    for k in kk:
        if k.sy is not None: gruppen.setdefault(id(k.sy), {}).setdefault((k.schritt, k.oktave), []).append(k)
    A = np.array([0.25, 0.45, 0.65, 0.85, 1.05, 1.3, 1.8, 2.2]) * ls; P = np.arange(0.35, 3.01, 0.15) * ls
    I, J, K = np.meshgrid(range(len(A)), range(len(A)), range(len(P)), indexing="ij"); wahl = (np.abs(I - J) <= 3).ravel()
    a0, a1, pf = A[I].ravel()[wahl, None], A[J].ravel()[wahl, None], P[K].ravel()[wahl, None]
    for toene_ in gruppen.values():
        sy = next(iter(toene_.values()))[0].sy
        oben = max(0, int(min(l.min() for l in sy.lines) - 14 * ls)); unten = min(H, int(max(l.max() for l in sy.lines) + 14 * ls))
        m = karte[oben:unten].copy(); xx = np.arange(W)
        for i in range(5):
            y = np.interp(xx, sy.xs, sy.lines[i]) - oben
            for d in range(-int(0.3 * ls) - 1, int(0.3 * ls) + 2):
                r = np.round(y).astype(int) + d; gut = (np.abs(r - y) < 0.3 * ls) & (r >= 0) & (r < m.shape[0]); m[r[gut], xx[gut]] = 0
        for liste in toene_.values():
            liste.sort(key=lambda k: k.x)
            for a, b in zip(liste, liste[1:]):
                dx = b.x - a.x
                if not 2.0 * ls < dx < 42 * ls: continue
                best = None
                for hoch in (-1, 1):
                    # Steht dort überhaupt dünne Tinte?
                    y0, y1 = sorted((a.y + hoch * 0.4 * ls - oben, a.y + hoch * 4.6 * ls - oben)); f = m[max(0, int(y0)):max(0, int(y1)), int(a.x + 0.7 * ls):int(b.x - 0.7 * ls)]
                    if f.size == 0 or (f > 0).any(0).mean() < 0.12: continue
                    for r0 in (0.5, 0.95, 1.4):
                        for r1 in (0.5, 0.95, 1.4):
                            x0, x1 = a.x + r0 * ls, b.x - r1 * ls
                            if x1 - x0 < 1.2 * ls: continue
                            xs = np.unique(np.linspace(x0, x1, min(64, int(x1 - x0) + 1)).round().astype(int)); xs = xs[(xs >= 0) & (xs < W)]; u = (xs - x0) / (x1 - x0) * 2 - 1
                            kv = ((a.y + hoch * a0) * (1 - u) + (b.y + hoch * a1) * (1 + u)) / 2 + hoch * pf * (1 - u * u)
                            w = m[np.clip(np.round(kv).astype(int) - oben, 0, m.shape[0] - 1), xs[None]]
                            wert = w.mean(1); i = int(wert.argmax())
                            if best is None or wert[i] > best[0]:
                                best = (float(wert[i]), float((w[i] < -1).mean()), x0, float(kv[i, 0]), x1, float(kv[i, -1]), hoch * float(pf[i, 0]))
                if best is None: continue
                if bild.probe_h is not None: bild.probe_h.append((a, b, best))
                g, leer, hub = best[0], best[1], abs(best[6]) / ls
                anders = b.vz is not None and b.alter != a.alter
                if hub > 0.3 * dx / ls: continue
                if g > 0.8 or not anders and leer < 0.06 and (dx < 6 * ls and g > 0.45 or hub > 0.45 and g > 0.38 or hub > 0.7 and g > 0.17 and leer < 0.03 or hub > 1.0 and g > 0.09 and leer < 0.02): funde.append((g, a, b) + best[2:])
    # Zwei Paare auf demselben Bogen: das deutlichere gilt
    funde.sort(key=lambda f: -f[0]); out = []
    for f in funde:
        mitte = (f[4] + f[6]) / 2 + f[7]
        if all(min(f[5], o[4]) - max(f[3], o[2]) < 0.5 * min(f[5] - f[3], o[4] - o[2]) or abs((o[3] + o[5]) / 2 + o[6] - mitte) > 0.8 * ls for o in out): out.append(f[1:])
    return out


def gabeln(bild):
    """
    Lange Gabeln und gestrichelte Linien („cresc. - - -“) außerhalb der Systeme: (x0, x1, y0, y1, Öffnung links, Öffnung rechts), Öffnung 0/0 =
    gestrichelt. In Bildpunkten; die Tinte wird aus dem Rest genommen.
    """
    import cv2

    ls, m, out = bild.ls, bild.rest, []
    flach = cv2.morphologyEx(cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((1, 3), np.uint8)), cv2.MORPH_OPEN, np.ones((1, max(4, int(0.45 * ls))), np.uint8))
    dick = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((max(3, int(0.5 * ls)), 1), np.uint8)); flach[dick > 0] = 0
    for s in bild.systeme:      # im System sind es Reste der Notenlinien
        for x in range(max(0, int(s.xs[0])), min(bild.W, int(s.xs[-1]) + 1)):
            flach[max(0, int(s.y(x, 0) - 0.4 * ls)):int(s.y(x, 4) + 0.4 * ls), x] = 0
    pv, ph = int(2.4 * ls), int(1.3 * ls)
    z = cv2.copyMakeBorder(flach, pv, pv, ph, ph, cv2.BORDER_CONSTANT)
    z = cv2.morphologyEx(z, cv2.MORPH_CLOSE, np.ones((1, ph), np.uint8)); z = cv2.morphologyEx(z, cv2.MORPH_OPEN, np.ones((1, int(4 * ls)), np.uint8))
    z = cv2.morphologyEx(z, cv2.MORPH_CLOSE, np.ones((pv, 1), np.uint8))[pv:-pv, ph:-ph]
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    for i in range(1, n):
        x, y, w, h, _ = (int(v) for v in st[i])
        if w < 5 * ls or h > 0.35 * w + ls or h > 4 * ls: continue
        o_, u_ = max(0, y - 2), min(bild.H, y + h + 2); t = (flach[o_:u_, x:x + w] > 0) & (cv2.dilate((lab[o_:u_, x:x + w] == i).astype(np.uint8), np.ones((5, 1), np.uint8)) > 0)
        xs = np.nonzero(t.any(0))[0]
        if len(xs) < 0.35 * w: continue
        ob = t[:, xs].argmax(0); un = t.shape[0] - 1 - t[::-1, :][:, xs].argmax(0); ab = (un - ob) / ls
        zwei = ab > 0.42
        if zwei.mean() > 0.35:
            gut = zwei | (ab < 0.42)
            # Wo eine der Linien reißt, bleibt nur die andere: gerechnet wird mit den Spalten, in denen beide da sind
            a, b = np.polyfit(xs[zwei], ob[zwei], 1), np.polyfit(xs[zwei], un[zwei], 1)
            if np.median(np.abs(np.polyval(a, xs[zwei]) - ob[zwei])) > 0.2 * ls or np.median(np.abs(np.polyval(b, xs[zwei]) - un[zwei])) > 0.2 * ls: continue
            g = [float(np.polyval(b, v) - np.polyval(a, v)) / ls for v in (xs[0], xs[-1])]
            if not (max(g) > 0.75 and min(g) < 0.62 * max(g) and max(g) < 3): continue
            y0, y1 = (float(np.polyval(a, v) + np.polyval(b, v)) / 2 + o_ for v in (xs[0], xs[-1]))
            out.append((x + int(xs[0]), x + int(xs[-1]), y0, y1, max(0.0, g[0]), max(0.0, g[1])))
        else:
            luecken = np.diff(xs); viele = int((luecken > 0.25 * ls).sum())
            striche = xs[np.concatenate([[True], luecken > 0.25 * ls])]; schritt = np.diff(striche)
            da = m[max(0, o_ - int(0.3 * ls)):u_ + int(0.3 * ls), x:x + w].sum() / max(1, t.sum())
            if viele < 6 or np.percentile(ab, 90) > 0.4 or np.ptp(ob) > 0.8 * ls + 0.03 * w or da > 1.5 or np.mean(np.abs(schritt - np.median(schritt)) < 0.35 * np.median(schritt)) < 0.7: continue
            out.append((x + int(xs[0]), x + int(xs[-1]), float(ob[:5].mean() + o_), float(ob[-5:].mean() + o_), 0.0, 0.0))
        m[o_:u_, x:x + w][cv2.dilate(t.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0] = 0
    return sorted(out)


class Ereignis:
    """was in einem Takt an einer Stelle beginnt: ein Hals mit seinen Köpfen, ein Kopf ohne Hals oder eine Pause"""
    __slots__ = ("x", "dauer", "koepfe", "hals", "pause", "t", "vorschlag", "systeme", "sicher", "welle", "laut")

    def __init__(self, x, dauer, koepfe=(), hals=None, pause=None):
        self.x, self.dauer, self.koepfe, self.hals, self.pause = x, dauer, list(koepfe), hals, pause
        self.t = None; self.vorschlag = False; self.welle = 0; self.laut = None
        self.systeme = {k.sy for k in self.koepfe} if self.koepfe else {pause.sy}


EINHEIT = 16   # Zeit in 64teln: ein Viertel = 16
WERT = {"p1": 64, "p2": 32, "p4": 16, "p8": 8, "p16": 4, "p32": 2, "p64": 1}


def _mit_punkten(d, n):
    return d if n == 0 else d * 3 // 2 if n == 1 else d * 7 // 4


def balkenzahl(bild, hh, ss=()):
    """Nachzählen dicht am Hals: getrennte oder eindeutig doppelt dicke Balken gelten so, wie sie dastehen; im Zweifel entscheidet das andere Ende"""
    ls = bild.ls
    def genau_dazwischen(x, o, u):       # ein einzelner Balken, der von einer Notenlinie bis zur nächsten reicht, ist mit beiden zusammen so dick wie ein enger doppelter
        for s in ss:
            for i in range(4):
                a, b = s.y(x, i), s.y(x, i + 1)
                if bild.ink[int(o + 0.25 * (u - o)):int(u - 0.2 * (u - o)) + 1, x].all() and abs(o - a) < 0.3 * ls and abs(u - b) < 0.3 * ls and u - o < 1.34 * ls and o > a - 0.25 * ls and u < b + 0.25 * ls: return True
        return False
    def zahl(h, dx, y, innen):
        out, dick, allein = [], [], 0
        for v in np.arange(0.4, 0.95, 0.08):
            x = int(round(h.x + dx * v * ls))
            if not 0 <= x < bild.W: continue
            o, u = (y - 0.75 * ls, y + 3.4 * ls) if innen > 0 else (y - 3.4 * ls, y + 0.75 * ls)
            o0 = max(0, int(o)); c = bild.dick[o0:int(u) + 1, x] > 0; u0 = o0 + len(c) - 1
            if innen < 0: c = c[::-1]
            n, ende, tt = 0, None, []; ab = None
            for p, q in _laeufe(c, int(0.38 * ls)):
                if ende is None and p > 1.1 * ls or ende is not None and p - ende > 0.55 * ls: break
                t = (q - p) / ls; n += 1 if t < 1.45 else 2 if t < 2.45 else 3; ende = q; tt.append(t); ab = (p, q)
            if len(tt) == 1 and tt[0] > 1.1 and genau_dazwischen(x, *((o0 + ab[0], o0 + ab[1] - 1) if innen > 0 else (u0 - ab[1] + 1, u0 - ab[0]))): allein += 1
            out.append(n); dick.append(tt)
        n = int(np.median(out)) if out else 0; dicke[0] = float(np.median([9.0 if len(t) > 1 else sum(t) for t in dick])) if dick else 0.0     # 9 = einzeln zu sehen
        if allein >= 5: dicke[0] = 0.7; return 1, False
        weit = []
        for v in np.arange(1.5, 2.4, 0.12):       # der zweite Balken ist nur ein Stummel: weiter weg ist es deutlich dünner
            x = int(round(h.x + dx * v * ls))
            if 0 <= x < bild.W: weit.append(max(((q_ - p_) / ls for p_, q_ in _laeufe(bild.dick[max(0, int(y - 0.75 * ls if innen > 0 else y - 3.4 * ls)):int(y + 3.4 * ls if innen > 0 else y + 0.75 * ls) + 1, x] > 0, int(0.38 * ls))), default=0))
        if weit and 0.4 < np.median(weit) < dicke[0] - 0.35 and 1.25 < dicke[0] < 1.75: return 2, False
        return n if sum(a == n for a in out) >= 6 else 0, bool(dick) and np.median([len(t) for t in dick]) == 1 and 1.12 < np.median([max(t, default=0) for t in dick]) < 1.45
    dicke = [0.0]; lose, summe = [], lambda ll: sum(a[3] for a in ll)
    for h in hh:
        lang = [a for a in h.links + h.rechts if a[1] > 1.2]
        if not h.koepfe or not lang or h.trem: continue
        innen = 1 if np.mean([k.y for k in h.koepfe]) > np.mean([a[0] for a in lang]) else -1
        aussen = min(lang, key=lambda a: a[0] * innen)
        for name, dx in (("links", -1), ("rechts", 1)):
            ll = getattr(h, name)
            if not any(a[1] > 1.2 for a in ll): continue
            n, unklar = zahl(h, dx, aussen[0], innen); h.dicke = max(h.dicke, dicke[0])
            erste = max(ll, key=lambda a: a[1])
            if unklar and summe(ll) == 2 and not (min(a[1] for a in ll) < 1.9 and max(a[1] for a in ll) > 2.6): lose.append((h, name, dx, erste))
            elif n == 1 and dicke[0] == 0.7 or n > summe(ll) or n and summe(ll) > 3 and n < summe(ll): setattr(h, name, [(aussen[0] if aussen in ll else erste[0], erste[1], erste[2], n)])
    for h, name, dx, a in lose:
        ziel = [o for o in hh if o is not h and o.koepfe and abs(o.x - h.x - dx * a[1] * ls) < 0.7 * ls and o.y0 - 0.5 * ls <= a[2] <= o.y1 + 0.5 * ls]
        zwischen = sorted((o for o in hh if o is not h and o.koepfe and 0.5 * ls < dx * (o.x - h.x) < (a[1] + 0.7) * ls and o.y0 - 0.5 * ls <= (a[0] + a[2]) / 2 <= o.y1 + 0.5 * ls and (o.rechts if dx < 0 else o.links)), key=lambda o: abs(o.x - h.x))
        gegen = [summe(o.rechts if dx < 0 else o.links) for o in zwischen[:1] or ziel]
        if gegen and max(gegen) == 1: setattr(h, name, [(a[0], a[1], a[2], 1)])


def durchgestrichen(bild, h):
    """Schrägstrich durch Hals und Fähnchen: ein Vorschlag"""
    ls, ink = bild.ls, bild.ink
    auf = min(k.y for k in h.koepfe) - h.y0 > h.y1 - max(k.y for k in h.koepfe)
    t = np.linspace(-1, 1, int(2.2 * ls))
    for w in (30, 38, 46, 54) if auf else (20, 30, 38, 46, 54, -20, -30, -38, -46):       # am Hals nach unten läuft der Strich auch von links oben nach rechts unten
        c, si = np.cos(np.deg2rad(w)), np.sin(np.deg2rad(w))
        for d in np.arange(0.3, 2.6, 0.12):
            y = h.y0 + d * ls if auf else h.y1 - d * ls
            for mitte in (0.0, 0.35):
                xs, ys = h.x + (t + mitte) * 0.95 * ls * c, y - (t + mitte) * 0.95 * ls * si
                def an(dx, dy):
                    a, b = np.clip((xs + dx).round().astype(int), 0, bild.W - 1), np.clip((ys + dy).round().astype(int), 0, bild.H - 1)
                    return ink[b, a]
                links = t + mitte < -0.25
                if an(0, 0).mean() > 0.93 and an(0, 0)[links].mean() > 0.95 and an(-0.33 * ls * si, -0.33 * ls * c)[links].mean() < 0.35 and an(0.33 * ls * si, 0.33 * ls * c)[links].mean() < 0.35:
                    return True
    return False


def fuelle(bild, kk):
    """Tinte je Kopf ([Kopf.fuelle]); liefert den üblichen Wert der Seite"""
    el = _ellipse(bild.ls * 1.15); r = el.shape[0] // 2
    for k in kk:
        t = bild.frei[max(0, int(k.y) - r):int(k.y) + r + 1, max(0, int(k.x) - r):int(k.x) + r + 1]
        k.fuelle = float(t[el].sum()) if t.shape == el.shape and t[el].any() else 1e9
    return float(np.median([k.fuelle for k in kk])) if kk else 1.0


def keine_koepfe(bild, hh, kk):
    """
    Was die Kopf-Ebene für Köpfe hielt, aber zu wenig Tinte hat: Tremolostriche (kreuzen den Hals, dünner als ein Kopf), Kreuze, Pausen und Buchstaben
    (kein richtiger Hals), Balkenenden (am freien Ende eines Halses).
    """
    ls = bild.ls; mitte = fuelle(bild, kk); weg = set()
    el = _ellipse(ls * 0.9); r_ = el.shape[0] // 2
    for k in kk:
        if k.fuelle < 1e8: continue
        # Kopf im Kasten einer Lautstärke: ein voller Kopf ist echt und kein Buchstabe („●pp“ wurde zu „ppp“), sonst war es ein p
        t = bild.gray[int(k.y) - r_:int(k.y) + r_ + 1, int(k.x) - r_:int(k.x) + r_ + 1]
        if t.shape == el.shape and (t[el] < 140).mean() > 0.9 and not k.hohl:
            for d in bild.dyn:
                x, y, w, h = d.box; b = w / len(d.art)
                if x - 0.4 * ls < k.x < x + w + 0.4 * ls and y - 0.3 * ls < k.y < y + h + 0.3 * ls and len(d.art) > 1:
                    if k.x < d.x: d.box = (int(k.x + 0.75 * ls), y, int(x + w - k.x - 0.75 * ls), h); d.art = d.art[1:]
                    else: d.box = (x, y, int(k.x - 0.75 * ls - x), h); d.art = d.art[:-1]
                    d.x = d.box[0] + d.box[2] / 2
                    break
        else: weg.add(id(k))
    # Eine Halbe mit engem Loch zerfällt in zwei Köpfe, die einander überdecken; es gilt der mit dem Loch
    for h in hh:
        for i, a in enumerate(h.koepfe):
            for b in h.koepfe[i + 1:]:
                if abs(a.x - b.x) < 0.7 * ls and np.hypot(a.x - b.x, a.y - b.y) < 0.95 * ls and not {id(a), id(b)} & weg:
                    r = int(0.3 * ls); hell = [float(bild.gray[int(k.y) - r:int(k.y) + r + 1, int(k.x) - r:int(k.x) + r + 1].max()) for k in (a, b)]
                    if max(hell) > 90:
                        gut, weg_ = (a, b) if hell[0] >= hell[1] else (b, a); gut.hohl = True; weg.add(id(weg_)); bild.keine.append(("halb", round(gut.x), round(gut.y), hell))
    def welle(k, h):
        """kleiner „Kopf“ am Ende eines pendelnden Strichs: Pfeilspitze einer Wellenlinie"""
        a, b = (k.y + 0.7 * ls, h.y1) if h.y1 - k.y > k.y - h.y0 else (h.y0, k.y - 0.7 * ls)
        if b - a < 2.5 * ls: return False
        x0 = max(0, int(h.x - 0.55 * ls)); t = np.clip(200 - bild.gray[int(a):int(b), x0:int(h.x + 0.55 * ls) + 1].astype(np.float32), 0, None)
        t[bild.frei[int(a):int(b), x0:x0 + t.shape[1]] == 0] = 0
        su = t.sum(1); da_ = su > 60
        if da_.mean() < 0.6: return False
        mi = np.interp(np.arange(len(su)), np.nonzero(da_)[0], ((t * np.arange(t.shape[1])).sum(1) / np.maximum(su, 1))[da_])
        n = max(3, int(1.4 * ls)) | 1; mi = mi - np.convolve(np.pad(mi, n // 2, mode="edge"), np.ones(n) / n, "valid")
        br = float(np.median((t > 60).sum(1))) / ls; vz = np.sign(mi[np.abs(mi) > 0.03 * ls]); wechsel = int((np.diff(vz) != 0).sum()) / (len(mi) / ls)
        bild.wellenwerte.append((round(k.x), round(k.y), round(br, 2), round(wechsel, 2), round(float(np.std(mi)) / ls, 3)))
        if not (br >= 0.28 and wechsel > 1.6 and np.std(mi) > 0.045 * ls): return False
        o = Welle(); o.x, o.y0, o.y1 = h.x, float(min(h.y0, k.y - 0.5 * ls)), float(max(h.y1, k.y + 0.5 * ls)); o.richtung = 1 if h.y1 - k.y > k.y - h.y0 else -1
        for w in [w for w in bild.wellen if abs(w.x - o.x) < 0.8 * ls and w.y0 < o.y1 + 1.5 * ls and w.y1 > o.y0 - 1.5 * ls]:
            o.y0, o.y1 = min(o.y0, w.y0), max(o.y1, w.y1); bild.wellen.remove(w)
        o.box = (int(h.x - 0.5 * ls), int(o.y0), int(ls), int(o.y1 - o.y0)); o.ereignis = None; bild.wellen.append(o)
        return True
    def dick(x, y):
        x = int(round(x)); o = max(0, int(y - 1.3 * ls)); sp = bild.frei[o:int(y + 1.3 * ls) + 1, max(0, x - 1):x + 2].mean(1) > 0.5
        nah = [i for i in range(len(sp)) if sp[i] and abs(o + i - y) < 0.6 * ls]
        if not nah: return 0.0
        a = b = min(nah, key=lambda i: abs(o + i - y))
        while a > 0 and sp[a - 1]: a -= 1
        while b < len(sp) - 1 and sp[b + 1]: b += 1
        return (b - a + 1) / ls
    def unter_balken(k, h, r):
        """Höhe eines Balkens (dick, breit), der dicht über (r = -1) oder unter dem Fleck den Hals kreuzt, sonst None"""
        a, b = sorted((int(k.y - r * 0.95 * ls), int(k.y + r * 1.6 * ls))); x = int(round(h.x))
        if a < 0 or b >= bild.H: return None
        for sx in (-1, 1):      # weiter weg, als Hilfslinien reichen, ist der Strich noch so dick wie ein Balken
            mitten = []
            for d in np.arange(0.4 * ls, 2.05 * ls):
                xx = int(x + sx * d)
                if not 0 <= xx < bild.W: break
                z = np.concatenate([[0], bild.frei[a:b + 1, xx], [0]]).astype(int); d_ = np.diff(z); o, u = np.nonzero(d_ == 1)[0], np.nonzero(d_ == -1)[0]
                lang = [(q - p_, (p_ + q) / 2) for p_, q in zip(o, u) if q - p_ >= 0.33 * ls]
                if not lang: break
                mitten.append(a + min(lang, key=lambda l: abs(a + l[1] - (mitten[-1] if mitten else k.y)))[1])
            else:
                if np.ptp(mitten[int(0.8 * ls):]) < 0.62 * ls: return float(np.mean(mitten[int(0.8 * ls):]))
        return None
    for h in hh:
        if not h.koepfe: continue
        f = [k.fuelle / mitte for k in h.koepfe]
        if len(f) == 1 and f[0] < 0.82 and welle(h.koepfe[0], h):
            weg.add(id(h.koepfe[0])); continue
        # ohne richtigen Hals; ein einzelner kleiner Kopf an einem kurzen Hals kann ein Vorschlag sein
        if h.y1 - h.y0 < 3.4 * ls and np.mean(f) < 0.83 and (len(f) > 1 or not h.koepfe[0].klein or h.y1 - h.y0 < 2.4 * ls):
            # ein voller Kopf, der auch an einem anderen, richtigen Hals hängt, bleibt dort
            weg |= {id(k) for k, v in zip(h.koepfe, f) if v < 0.9 or k.hals is h or k.hals is None}; h.koepfe = [k for k in h.koepfe if id(k) in weg]; continue
        for k, v in zip(h.koepfe, f):
            # Balkenstummel am freien Ende: Zwischen Kopf und Balken ist immer mehr als ein Linienabstand Hals
            fern = [o for o in h.koepfe if o is not k and id(o) not in weg]
            if fern and min(abs(o.y - k.y) for o in fern) > 2.2 * ls and len({o.y > k.y for o in fern}) == 1:
                y_ = unter_balken(k, h, -1 if fern[0].y > k.y else 1)
                if y_ is not None:
                    weg.add(id(k)); bild.keine.append(("balken", round(k.x), round(k.y)))
                    if fern[0].y > k.y: h.y0 = min(h.y0, y_)
                    else: h.y1 = max(h.y1, y_)
                    continue
            if v > 0.88: continue
            sx = hals_x(bild, h, k.y); l, r = dick(sx - 0.5 * ls, k.y), dick(sx + 0.5 * ls, k.y)
            andere = [o for o in h.koepfe if o is not k]
            if len(andere) and v < 0.87 and 0.5 <= min(l, r) and max(l, r) <= 1.05: weg.add(id(k))
            elif andere and v < 0.87 and h.y1 - h.y0 < 6 * ls and min(k.y - h.y0, h.y1 - k.y) < 0.6 * ls and min(abs(o.y - k.y) for o in andere) > 2.5 * ls: weg.add(id(k))
    # Kopf links, Hals nach unten gibt es nicht: der Punkt einer Pause mit ihrem Strich
    for h in hh:
        if len(h.koepfe) == 1:
            k = h.koepfe[0]
            if k.x < h.x - 0.2 * ls and 1.5 * ls < h.y1 - k.y < 4.0 * ls and k.y - h.y0 < 0.9 * ls and k.fuelle < 1.02 * mitte and k.sy is not None and k.sy.y(k.x, 0) - 0.8 * ls < k.y < k.sy.y(k.x, 4):
                weg.add(id(k)); bild.keine.append(("pause", round(k.x), round(k.y)))
    r = int(0.75 * ls)
    for k in kk:
        if any(d.art[-1] == "p" and k.x - d.x < 0.5 * d.box[2] + 0.9 * ls and abs(k.y - d.y) < 0.7 * ls and k.x > d.x and k.fuelle < 0.95 * mitte for d in bild.dyn): weg.add(id(k))
        if id(k) in weg:
            bild.nh[max(0, int(k.y) - r):int(k.y) + r + 1, max(0, int(k.x) - r - 2):int(k.x) + r + 3] = False
            bild.keine.append((round(k.x), round(k.y), round(k.fuelle / mitte, 2)))
    return [k for k in kk if id(k) not in weg]


def ereignisse(bild, hh, kk, pp):
    ls, out = bild.ls, []
    mitte = fuelle(bild, kk)      # ein Vorschlag ist deutlich kleiner als die übrigen Köpfe der Seite
    for h in hh:
        if not h.koepfe:
            continue
        n = max(sum(a[3] for a in h.links), sum(a[3] for a in h.rechts)) or h.faehnchen
        if len(h.links) == len(h.rechts) == 1 == n and h.links[0][3] == h.rechts[0][3] and 0.6 * ls < abs(h.links[0][0] - h.rechts[0][0]) < 1.3 * ls and min(h.links[0][1], h.rechts[0][1]) < 1.6: n = 2      # Stummel links, Balken rechts: zwei Balken
        hohl = any(k.hohl for k in h.koepfe)
        d = 32 if hohl and n == 0 else 16 >> min(n, 4)
        d = _mit_punkten(d, max(k.punkte for k in h.koepfe) if sum(k.punkte > 0 for k in h.koepfe) * 2 >= len(h.koepfe) else 0)
        # Spalte = Mitte der Köpfe auf der üblichen Seite
        e = Ereignis(float(np.median([k.x for k in h.koepfe])), d, h.koepfe, h)
        e.vorschlag = all(k.klein for k in h.koepfe) or max(k.fuelle for k in h.koepfe) < 0.86 * mitte and not h.links and not h.rechts and h.y1 - h.y0 > 1.8 * ls and durchgestrichen(bild, h)
        out.append(e)
    for k in kk:
        if k.hals is None:
            e = Ereignis(k.x, _mit_punkten(64 if k.hohl else 16, k.punkte), [k]); e.vorschlag = k.klein
            out.append(e)
    for p in pp:
        if any(h.koepfe and p.box[0] - 1 <= h.x <= p.box[0] + p.box[2] + 1 and h.y0 < p.box[1] - ls and h.y1 > p.box[1] + p.box[3] + ls and min(k.y for k in h.koepfe) < p.box[1] and max(k.y for k in h.koepfe) > p.box[1] + p.box[3] for h in hh): continue      # Tremolostrich auf einem Hals
        out.append(Ereignis(p.box[0] + 0.45 * ls, _mit_punkten(WERT[p.art], p.punkte), pause=p))
    return sorted(out, key=lambda e: e.x)


def spalten(ee, ls):
    """Ereignisse, die gleichzeitig beginnen: dieselbe waagrechte Stelle"""
    out = []
    for e in ee:
        if e.vorschlag:
            continue
        # Zwei Stimmen auf Nachbartönen: der untere Kopf rückt nach rechts, sein Hals steht aber noch bei den anderen
        mi = np.median([o.x for o in out[-1]]) if out else 0
        if out and (e.x - mi < 1.0 * ls and e.x - out[-1][0].x < 1.5 * ls or e.hals is not None and e.hals.x < e.x - 0.3 * ls and e.hals.x - mi < 0.85 * ls and e.x - out[-1][0].x < 1.9 * ls):
            out[-1].append(e)
        else:
            out.append([e])
    return out


def ablauf(ss, laenge, x_ende):
    """
    Einsatzzeit jeder Spalte. Drei Zeugen: die gedruckten Werte (etwas Neues beginnt, wo etwas anderes endet), der Abstand auf dem Papier
    (gleich lange Schritte sind etwa gleich breit) und der Takt, der am Schluss aufgeht. Liefert (Kosten, Zeiten).
    """
    if not ss:
        return 0.0, []
    xs = [float(np.median([e.x for e in s])) for s in ss] + [x_ende]
    beste = (99.0, None)
    for vor in (0, 4, 8):                       # Stille am Taktanfang ohne Pausenzeichen
        for dehn in (0.92, 1.0, 1.1):
            u = (xs[-1] - xs[0]) / (laenge - vor) * dehn
            k, z = _suche(ss, xs, laenge, u, vor)
            k += 1.5 * (vor > 0)
            if k < beste[0]:
                beste = (k, z)
    return beste


def _suche(ss, xs, laenge, u, vor):
    alle = [o.dauer for s in ss for o in s]
    fein = sum(d % 4 > 0 for d in alle) > 0.3 * len(alle)
    stand = [(0.0, (vor,), frozenset(vor + e.dauer for e in ss[0]))]
    n = len(ss)
    for i in range(1, n + 1):
        neu = {}
        dx = max(1.0, xs[i] - xs[i - 1])
        for kosten, zeiten, enden in stand:
            t = zeiten[-1]
            offen = sorted(e for e in enden if e > t)
            if i == n:
                ziele = (laenge,)
            else:
                ziele = {e for e in offen if e < laenge} | set(range(t + 2, min(laenge, t + 37), 2))
            for e in ziele:
                if i == n:
                    k = 0.8 * sum(q != laenge for q in offen) if offen else 0.3
                    if e <= t:
                        continue
                else:
                    k = 0.0 if e in offen else 2.0 if offen and e > offen[-1] else 3.0
                    k += 0.7 * sum(q < e for q in offen)       # hört auf, ohne dass etwas folgt
                    k += 0.0 if e % 4 == 0 else 0.5 if fein else 2.5
                    k += 2.0 * sum(e + o.dauer > laenge for o in ss[i])
                    k += 1.6 * abs(float(np.log(dx / u / (e - t))))
                nachher = frozenset({q for q in enden if q > e} | ({e + o.dauer for o in ss[i]} if i < n else set()))
                z = (e, nachher)
                if z not in neu or neu[z][0] > kosten + k:
                    neu[z] = (kosten + k, zeiten + (e,), nachher)
        stand = sorted(neu.values(), key=lambda s: s[0])[:60]
    if not stand:
        return 99.0, None
    return stand[0][0], list(stand[0][1][:-1])


def luecken(ee, laenge):
    """Stellen, an denen nichts klingt und keine Pause steht, und Werte, die über den Taktstrich ragen"""
    ts = sorted({e.t for e in ee if e.t is not None and not e.vorschlag}) + [laenge]
    aus = [(0, ts[0])] if ts[0] else []
    for a, b in zip(ts, ts[1:]):
        if not any(e.t is not None and not e.vorschlag and e.t <= a and e.t + e.dauer == b for e in ee): aus.append((a, b))
    return aus + [(e.t, e.t + e.dauer) for e in ee if e.t is not None and not e.vorschlag and e.t + e.dauer > laenge]


def taktprobe(bild, t, ganz, laenge):
    """
    Geht ein Takt nicht auf, steckt fast immer ein einziger Lesefehler darin: ein Balken zu viel oder zu wenig, ein übersehener oder erfundener Punkt, eine
    erfundene Pause, ein Fleck als Kopf. Es gilt die kleinste Änderung, mit der alle Stimmen lückenlos aufgehen; gibt es keine, bleibt alles, wie es ist.
    """
    ls = bild.ls
    def rechne():
        ee = [e for e in t.ee + dazu if e not in ganz and e not in raus]
        ss = spalten(sorted(ee, key=lambda e: e.x), ls); k, z = ablauf(ss, laenge, t.x1)
        for s, tt in zip(ss, z or []):
            for e in s: e.t = tt
        return ee, k, luecken(ee, laenge) if z else [(0, laenge)]
    raus, dazu = [], []; ee, k0, l0 = rechne()
    anf = {e.t for e in ee if not e.vorschlag} | {laenge}
    for e in ee:       # ein Punkt, mit dem der Wert ins Leere läuft, ohne den er aufgeht: ein Fleck
        if e.koepfe and not e.vorschlag and e.t is not None and max(q.punkte for q in e.koepfe) == 1 and e.t + e.dauer not in anf and e.t + e.dauer * 2 // 3 in anf:
            e.dauer = e.dauer * 2 // 3
            for q in e.koepfe: q.punkte = 0
            ee, k0, l0 = rechne()
    if not l0: return
    if len(l0) > 3: return
    stand = [(e, e.t, e.dauer, e.vorschlag, e.x) for e in t.ee]
    def zurueck(zeiten=True):
        raus.clear(); dazu.clear()
        for e, tt, d, v, x in stand: e.t, e.dauer, e.vorschlag, e.x = tt, d, v, x
    a = min(l[0] for l in l0) - 32; b = max(l[1] for l in l0); wahl = []
    bb = [(e.x, e.hals, sum(q[3] for q in e.hals.links), sum(q[3] for q in e.hals.rechts)) for e in sorted(t.ee, key=lambda e: e.x) if e.hals is not None and e.hals.links + e.hals.rechts]
    def paar(h, n):
        """wie gut [n] Balken bei einer Zweiergruppe zum anderen Ende passen: 0 gleich, 1 verschieden"""
        i = next((i for i, q in enumerate(bb) if q[1] is h), None)
        if i is None: return 0
        l, r = bb[i][2], bb[i][3]; g = []
        if r and not l and i + 1 < len(bb) and bb[i + 1][2] and not bb[i + 1][3]: g.append(bb[i + 1][2])
        if l and not r and i and bb[i - 1][3] and not bb[i - 1][2]: g.append(bb[i - 1][3])
        return 0 if not g or n in g else 1
    xx = sorted({(e.t, e.x) for e in t.ee if e.t is not None and not e.vorschlag})
    for e, tt, d, v, _ in stand:
        if e in ganz or v or tt is None: continue
        if e.koepfe and len(e.koepfe) == 1 and e.koepfe[0].fuelle < 0.93 * bild.fuellwert and d == 8 and e.hals is not None and e.hals.faehnchen: wahl.append((0.8, e, "vor", 0))
        if not a <= tt <= b: continue
        if e.koepfe and e.hals is not None and (e.hals.faehnchen or e.hals.links or e.hals.rechts):        # seitlich ausgewichen: gehört zur nächsten Spalte
            z = [x for u, x in xx if u > tt and x - e.x < 6 * ls]
            if z: wahl.append((1.2 + 1.0 * any(o is not e and o.t == tt and not o.vorschlag and o.koepfe and abs(o.x - e.x) < 0.65 * ls for o in t.ee), e, "x", z[0]))
        if e.pause is not None:
            s = getattr(e.pause, "sicher", 1.0); s = s if isinstance(s, float) else 1.0
            if e.pause.punkte: wahl.append((0.6, e, "d", d * 2 // 3))
            elif d in (8, 16): wahl.append((1.15 if d == 8 else 1.6, e, "d", d * 3 // 2))
            wahl.append((2.1, e, "weg", 0))
            for z in ([x for u, x in xx if u < tt and e.x - x < 9 * ls][-1:], [x for u, x in xx if u > tt and x - e.x < 9 * ls][:1]):
                if z and not any(abs(o.x - z[0]) < 0.8 * ls and o.systeme & e.systeme for o in t.ee if o is not e): wahl.append((1.2, e, "x", z[0]))
            continue
        n = max(sum(q[3] for q in e.hals.links), sum(q[3] for q in e.hals.rechts)) if e.hals is not None else 0
        punkt = max(q.punkte for q in e.koepfe)
        if punkt: wahl.append((1.7, e, "d", d * 2 // 3))
        elif d >= 4 and d != 4: wahl.append((1.3, e, "d", d * 3 // 2))
        if d in (4, 8, 16) and not punkt:
            f = e.hals.dicke if e.hals is not None else 0.0      # so dick sind die Balken am Hals zusammen: um 0,65 je Balken, mit Papier dazwischen etwas mehr
            p0 = paar(e.hals, n); fl = e.hals is not None and e.hals.faehnchen
            if d > 4: wahl.append(((2.2 if fl else 1.4) if not n else (0.5 if 1.2 < f < 9 else 1.6) + 0.8 * (paar(e.hals, n + 1) - p0), e, "d", d // 2))
            if d == 16 and not n: wahl.append((1.5, e, "d", 4))
            if n > 1 or d == 4: wahl.append(((1.9 if n == 1 else 1.6 if f > 1.35 or not f else 0.7) + 0.8 * (paar(e.hals, n - 1) - p0), e, "d", d * 2))
        if d == 2: wahl.append((0.7, e, "d", 4))
        if len(e.koepfe) == 1:
            if e.hals is None or not n and not e.hals.faehnchen or e.koepfe[0].fuelle < 0.85 * bild.fuellwert: wahl.append((1.2 if e.koepfe[0].fuelle < 0.85 * bild.fuellwert or e.hals is None else 2.4, e, "weg", 0))
    # übersehene Pausen: ihre Punkte stehen ungedeutet übereinander (der Strich hängt oft an einem Schlüssel oder Vorzeichen)
    import cv2
    x0, x1 = int(t.x0), int(t.x1); y0, y1 = max(0, int(min(s.y(t.x0, 0) for s in t.systeme) - 3 * ls)), int(max(s.y(t.x0, 4) for s in t.systeme) + 3 * ls)
    _, _, st, _ = cv2.connectedComponentsWithStats(bild.rest[y0:y1, x0:x1].astype(np.uint8), connectivity=8)
    fl = sorted((int(x) + x0 + w / 2, int(y) + y0 + h / 2) for x, y, w, h, g in st[1:] if 0.42 * ls <= w <= 1.0 * ls and 0.42 * ls <= h <= 1.0 * ls and g > 0.2 * ls * ls)
    for i, (x, y) in enumerate(fl):
        if any(abs(x - v) < 0.6 * ls and 0.7 * ls < y - w < 1.35 * ls for v, w in fl): continue
        n, yy = 1, y
        while True:
            z = [w for v, w in fl if abs(x - v) < 0.6 * ls and 0.7 * ls < w - yy < 1.35 * ls]
            if not z: break
            yy = z[0]; n += 1
        if not 2 <= n <= 3 or any(abs(e.x - x) < 1.2 * ls and (e.pause is not None and abs(e.pause.y - y) < 2 * ls or any(abs(k.y - y) < 1.2 * ls for k in e.koepfe)) for e in t.ee): continue
        sy = min(t.systeme, key=lambda s: abs(s.y(x, 2) - y))
        if abs(sy.y(x, 2) - y) > 4 * ls: continue
        p = Pause(x + 0.3 * ls, yy, sy, ("p8", "p16", "p32")[n - 1], (int(x - 0.4 * ls), int(y - 0.5 * ls), int(1.2 * ls), int(yy - y + 2.2 * ls))); p.sicher = 0.5
        wahl.append((-0.8, Ereignis(x, WERT[p.art], pause=p), "neu", 0))
    beste = (1e9, None); wahl.sort(key=lambda w: w[0])
    bild.wahl.append((round(t.x0), l0, [(round(w[0], 2), round(w[1].x), w[2], w[3]) for w in wahl]))
    def probe(ww):
        nonlocal beste
        zurueck()
        for _, e, art, d in ww:
            if art == "weg": raus.append(e)
            elif art == "neu": dazu.append(e)
            elif art == "vor": e.vorschlag = True
            elif art == "x": e.x = d
            else: e.dauer = d
        _, k, l = rechne(); wert = k + sum(w[0] for w in ww) * 1.5
        if not l and wert < beste[0]: beste = (wert, ww)
    for w in wahl: probe([w])
    if beste[1] is None and len(wahl) <= 24:
        for i, w in enumerate(wahl):
            for v in wahl[:i]:
                if v[1] is not w[1]: probe([v, w])
    zurueck()
    if beste[1] is None or beste[0] > k0 + 0.55: bild.proben.append((round(t.x0), l0, "offen", round(k0, 1), round(beste[0], 1))); return
    for _, e, art, d in beste[1]:
        bild.proben.append((round(t.x0), l0, art, round(e.x), round(e.koepfe[0].y if e.koepfe else e.pause.y), e.dauer, d, round(k0, 1), round(beste[0], 1)))
        if art == "weg": t.ee.remove(e)
        elif art == "neu": t.ee.append(e); bild.pausen.append(e.pause)
        elif art == "vor": e.vorschlag = True
        elif art == "x": e.x = d
        else:
            h, soll = e.hals, {16: 0, 8: 1, 4: 2, 2: 3}.get(d)
            if h is not None and e.dauer % 3 and soll:      # das Notenbild zeigt so viele Balken, wie jetzt gelten
                summe = lambda ll: sum(a[3] for a in ll)
                for name in ("links", "rechts"):
                    ll = getattr(h, name)
                    if ll and summe(ll) == max(summe(h.links), summe(h.rechts)) != soll:
                        a = max(ll, key=lambda a: a[1]); setattr(h, name, [(a[0], a[1], a[2], soll)])
            e.dauer = d
    raus.clear(); dazu.clear(); rechne()


class Takt:
    def __init__(self, x0, x1, systeme, ee):
        self.x0, self.x1, self.systeme, self.ee = x0, x1, systeme, ee
        self.kosten, self.laenge = 0.0, 0


def lesen(bild):
    """alles zusammen; liefert Reihen mit ihren Takten"""
    ls = bild.ls
    rr = reihen(bild)
    bild.schluessel = schluessel(bild)
    kk = ohne_schluessel(koepfe(bild), bild.schluessel, ls)
    kk = [k for k in nur_koepfe(bild, kk) if lage(bild, k, bild.systeme)]
    bild.wellen = wellen(bild)
    for o in bild.wellen:
        x, y, w, h = o.box; d = 2
        for t in (bild.ink, bild.frei):
            t[max(0, y - d):y + h + d, max(0, x - d):x + w + d] = 0
        kk = [k for k in kk if not (x - d < k.x < x + w + d and y - 0.4 * ls < k.y < y + h + 0.4 * ls)]
    bild.achter = achter(bild)
    bild.dyn = dyn_pruefen(bild, dynamik(bild, kk))
    bild.frei_dyn = bild.frei.copy()
    for z in bild.dyn:       # aus der Tinte nehmen, was gelesen ist; durchlaufende Hälse und Notenlinien bleiben
        x, y, w, h = z.box
        for t in (bild.ink, bild.frei):
            t[y:y + h, x:x + w] = 0
    st = senkrechte(bild)
    hh = verbinden(bild, st, kk)
    # Tremolostriche, die für Köpfe gehalten wurden: sie sitzen mitten auf dem Hals
    falsch = [k for k in kk if k.hals is not None and len(k.hals.koepfe) > 1 and (abs(k.x - hals_x(bild, k.hals, k.y)) < 0.25 * ls or querstrich(bild, k))]
    # oder auf dem Hals der zweiten Stimme daneben
    falsch += [k for k in kk if k not in falsch and any(h is not k.hals and h.koepfe and abs(h.x - k.x) < 0.42 * ls and (k.y > max(o.y for o in h.koepfe) + 1.1 * ls and h.y1 - k.y > 0.9 * ls or k.y < min(o.y for o in h.koepfe) - 1.1 * ls and k.y - h.y0 > 0.9 * ls) for h in hh)]
    if falsch:
        r = int(0.75 * ls)
        for k in falsch:
            bild.nh[int(k.y) - r:int(k.y) + r + 1, int(k.x) - r - 2:int(k.x) + r + 3] = False
        kk = [k for k in kk if k not in falsch]
        for k in kk:
            k.hals = None
        hh = verbinden(bild, st, kk)
    bild.keine, bild.wellenwerte = [], []; n = len(kk); kk = keine_koepfe(bild, hh, kk)
    if len(kk) < n:
        for k in kk:
            k.hals = None
        hh = verbinden(bild, st, kk)
    nachsuchen(bild, hh, kk)
    leere_haelse(bild, hh, kk)
    # Ein schwarzer Kopf hat immer einen Hals: entweder riss er nur ab, oder es ist kein Kopf (Pfeilspitze, Buchstabe, Fleck)
    kurze = []
    def halsrest(k):
        for x in range(int(k.x - 0.75 * ls), int(k.x + 0.75 * ls) + 1):
            if abs(x - k.x) < 0.35 * ls or not 1 < x < bild.W - 2:
                continue
            for dy in (-1, 1):
                a, b = sorted((int(k.y + dy * 0.6 * ls), int(k.y + dy * 2.2 * ls)))
                sp = bild.ink[max(0, a):b, x - 1:x + 2].any(1)
                if sp.size and sp.mean() > 0.85:
                    h = Hals(float(x), float(min(k.y, k.y + dy * 2.4 * ls)), float(max(k.y, k.y + dy * 2.4 * ls))); h.koepfe = [k]; k.hals = h; hh.append(h); kurze.append((h, k, dy))
                    return True
        return False
    for k in kk:
        # der lange Hals daneben endet kurz vor ihm, weil er dort abreißt
        if k.hals is None and not k.klein:
            g = [h for h in hh if h.koepfe and h.y1 - h.y0 > 6 * ls and 0.35 * ls < abs(h.x - k.x) < 0.85 * ls and (0 < k.y - h.y1 < 3.6 * ls and h.x > k.x and k.y > max(o.y for o in h.koepfe) or 0 < h.y0 - k.y < 3.6 * ls and h.x < k.x and k.y < min(o.y for o in h.koepfe))]
            for h in g[:1]:
                a, b = (h.y1, k.y) if k.y > h.y1 else (k.y, h.y0)
                if (bild.gray[int(a):int(b) + 1, max(0, int(h.x) - 2):int(h.x) + 4] < 205).any(1).mean() > 0.85 and not any(z.box[0] <= k.x <= z.box[0] + z.box[2] and z.box[1] <= k.y <= z.box[1] + z.box[3] for z in bild.dyn):
                    k.hals = h; h.koepfe.append(k); h.y0, h.y1 = min(h.y0, k.y), max(h.y1, k.y)
        # ein Stummel, der kaum über den Kopf hinausreicht, ist nicht sein Hals (Kante der Tremolostriche)
        elif k.hals is not None and not k.klein and len(k.hals.koepfe) == 1 and k.hals.y1 - k.hals.y0 < 1.3 * ls:
            h = k.hals; h.koepfe = []; k.hals = None
            if not halsrest(k): k.hals = h; h.koepfe = [k]
    kk = [k for k in kk if k.hals is not None or not k.klein and halsrest(k)]
    def im_vorzeichen(k):
        h = k.hals
        return len(h.koepfe) == 1 and h.y1 - h.y0 < 3.3 * ls and bild.ck[max(0, int(h.y0)):int(h.y1) + 1, max(0, int(h.x) - 1):int(h.x) + 2].any(1).mean() > 0.45
    weg = {id(k) for k in kk if im_vorzeichen(k)}
    for k in kk:
        if id(k) in weg: k.hals.koepfe = []
    kk = [k for k in kk if id(k) not in weg]
    for h, k, dy in kurze:      # so weit der Strich geht: Tremolostriche und Balken decken ihn dort oft zu
        e, leer = k.y + dy * 2.2 * ls, 0; x = int(h.x)
        while h.koepfe and 1 < e < bild.H - 2 and leer < 0.3 * ls and abs(e - k.y) < 9 * ls:
            e += dy; leer = 0 if bild.ink[int(e), x - 1:x + 2].any() else leer + 1
        e -= dy * leer
        if h.koepfe and abs(e - k.y) > 2.4 * ls: h.y0, h.y1 = float(min(k.y, e)), float(max(k.y, e))
    for h in hh:        # der Hals geht über den äußersten Kopf hinaus weiter: der hängt auf der anderen Seite
        for dy in (-1, 1):
            if not h.koepfe or not ls < h.x < bild.W - ls: break
            e0 = h.y0 if dy < 0 else h.y1; k = min(h.koepfe, key=lambda k: abs(k.y - e0))
            if abs(k.y - e0) > 0.7 * ls or len(h.koepfe) < 2: continue
            x, e, leer, schmal = int(round(h.x)), int(k.y + dy * 0.7 * ls), 0, []
            while 1 < e < bild.H - 2 and leer < 0.3 * ls and abs(e - k.y) < 9 * ls:
                e += dy; da = bild.ink[e, x - 1:x + 2].any(); leer = 0 if da else leer + 1; schmal.append(da and bild.frei[e, x - 5:x + 6].sum() <= 5)
            e -= dy * leer
            if abs(e - k.y) > 2.2 * ls and np.mean(schmal) > 0.6:
                if dy < 0: h.y0 = float(e)
                else: h.y1 = float(e)
    for h in hh:        # der Hals endet, wo die Schrift anfängt
        if not h.koepfe: continue
        o, u = min(k.y for k in h.koepfe), max(k.y for k in h.koepfe)
        for z in bild.dyn:
            x, y, w, hoch = z.box
            if x - 2 <= h.x <= x + w + 2:
                if y - 2 < h.y1 <= y + hoch + 3 and y - u > 2.2 * ls: h.y1 = float(y - 1)
                elif y - 3 <= h.y0 < y + hoch + 2 and o - y - hoch > 2.2 * ls: h.y0 = float(y + hoch + 1)
                else: continue
                while h.y1 - u > 2 * ls and not bild.ink[int(h.y1), int(h.x) - 1:int(h.x) + 2].any(): h.y1 -= 1
                while o - h.y0 > 2 * ls and not bild.ink[int(h.y0), int(h.x) - 1:int(h.x) + 2].any(): h.y0 += 1
    fahnenhaelse(bild, hh)
    sekunden(bild, hh, kk)
    kk = keine_koepfe(bild, hh, kk)
    da = {id(k) for k in kk}
    for h in hh:
        h.koepfe = [k for k in h.koepfe if id(k) in da]
    unechte(bild, hh, kk, True)
    bild.vz = vorzeichen(bild, kk)
    if neben_vorzeichen(bild, hh, kk):
        for k in kk: k.vz = None
        bild.vz = vorzeichen(bild, kk)
    # die Kopf-Ebene enthält nur noch, was wirklich ein Kopf ist
    el = _ellipse(ls * 1.12); r_ = el.shape[0] // 2; neu = np.zeros((bild.H + 2 * r_, bild.W + 2 * r_), bool)
    for k in kk:
        y, x = int(round(k.y)), int(round(k.x)); neu[y:y + 2 * r_ + 1, x:x + 2 * r_ + 1] |= el
    bild.nh = neu[r_:-r_, r_:-r_]
    stimmen_teilen(bild, hh); bis_zum_balken(bild, hh)
    balken(bild, hh); faehnchen(bild, hh); balkenzahl(bild, hh, bild.systeme); tremoloregel(bild, hh)
    for r in rr:
        r.striche = taktstriche(bild, r, hh)
    m = rest_tinte(bild, hh, [(x, r.systeme[i], r.systeme[j]) for r in rr for x, i, j in r.striche])
    bild.rest = m
    if zweite_koepfe(bild, hh, kk):
        for k in kk: k.vz = None
        bild.vz = vorzeichen(bild, kk)
    bild.blank = blankes_bild(bild, m)
    stuecke = _stuecke(m, ls)
    pp = pausen(bild, m, stuecke, bild.blank, [(h.x, h.y0, h.y1) for h in hh if not h.koepfe])
    alt = {id(p) for p in pp}
    pp = liegende_pausen(bild, gleiche_pausen(bild, pp, m))
    bild.neue_pausen = [p for p in pp if id(p) not in alt]
    pp = pp + nachlese(bild, pp)
    pp = pp + verdeckte_pausen(bild, kk, pp)
    for p in pp:        # drei Punkte übereinander brauchen fast vier Linienabstände Höhe
        if p.art == "p32" and p.box[3] < 3.7 * ls: p.art = "p16"
        if p.art == "p8" and p.box[3] > 3.4 * ls: p.art = "p16"
    def laeuft_weiter(p):       # ein Stück Wellenlinie oder Pfeil sieht aus wie eine Viertelpause, hört aber nicht auf
        x, y, w, h = p.box; a, b = max(0, int(p.x - 0.35 * ls)), int(p.x + 0.35 * ls) + 1
        return any(bild.frei[max(0, int(o)):max(1, int(u)), a:b].any(1).mean() > 0.8 for o, u in ((y - 1.15 * ls, y - 0.12 * ls), (y + h + 0.12 * ls, y + h + 1.15 * ls)))
    pp = [p for p in pp if p.art != "p4" or not laeuft_weiter(p)]
    rest_koepfe(bild, hh, kk); rest_vorschlaege(bild, hh, kk); rest_vorzeichen(bild, kk, pp); spaete_vorzeichen(bild, kk); hh += zweiter_hals(bild, hh)
    unechte(bild, hh, kk); punkte(bild, stuecke, kk, pp); hohle_koepfe(bild, kk)
    bild.koepfe, bild.haelse, bild.pausen = kk, hh, pp
    ee = ereignisse(bild, hh, kk, pp)
    for r in rr:
        r.takte = []
        grenzen = [min(s.xs[0] for s in r.systeme)] + [x for x, _, _ in r.striche]
        for a, b in zip(grenzen, grenzen[1:]):
            ss = [s for s in r.systeme if s.xs[-1] > a + 3 * ls]
            r.takte.append(Takt(a, b, ss, [e for e in ee if e.systeme & set(ss) and a < e.x < b]))
    alle = [t for r in rr for t in r.takte]
    bild.fuellwert = fuelle(bild, kk); bild.proben, bild.wahl = [], []; L = 64
    bild.laenge = L
    for t in alle:
        # eine ganze Pause allein in ihrem System gilt den ganzen Takt und steht in dessen Mitte
        ganz = [e for e in t.ee if e.pause is not None and e.pause.art == "p1" and not any(o is not e and o.systeme & e.systeme for o in t.ee)]
        for e in ganz: e.t, e.dauer = 0, L
        ss = spalten([e for e in t.ee if e not in ganz], ls)
        t.kosten, z = ablauf(ss, L, t.x1); t.laenge = L
        for s, tt in zip(ss, z or []):
            for e in s:
                e.t = tt
        taktprobe(bild, t, ganz, L)
    # die rechten Enden von Tremolostrichen neben ihrem Hals sind kein Arpeggio
    bild.wellen = [o for o in bild.wellen if not any(h.koepfe and h.trem and abs(h.x - o.x) < ls and min(h.y1, o.y1) - max(h.y0, o.y0) > 0.8 * (o.y1 - o.y0) for h in hh)]
    for o in bild.wellen:
        nah = [e for e in ee if e.koepfe and 0.3 * ls < min(k.x for k in e.koepfe) - 0.6 * ls - o.x + 0.3 * ls < 4.5 * ls and max(k.y for k in e.koepfe) > o.y0 - 1.5 * ls and min(k.y for k in e.koepfe) < o.y1 + 1.5 * ls]
        o.ereignis = min(nah, key=lambda e: e.x, default=None)
        if o.ereignis is not None:
            o.ereignis.welle = o.richtung or 1
    toene(bild, rr, kk)
    bild.gabeln = gabeln(bild)
    bild.boegen = boegen(bild, kk, rr)
    return rr


# ---------------------------------------------------------------- Übergabe an die App

PLATZ = {1: (0,), 2: (0, 1), 3: (2, 0, 1), 4: (2, 0, 1, 3), 5: (4, 2, 0, 1, 3)}     # System der App je gedrucktem System, von oben; gerade = rechte Hand
NAMEN = {64: "whole", 32: "half", 16: "quarter", 8: "eighth", 4: "16th", 2: "32nd", 1: "64th"}
PEGEL = {"pppp": 26, "ppp": 33, "pp": 42, "p": 52, "mp": 62, "mf": 72, "f": 84, "ff": 96, "fff": 106, "ffff": 114}


def quer_haelse(bild):
    """
    Wie viele Hälse laufen von einem System ins nächste und tragen in beiden einen Kopf? (Zahl, Zeilen). Schnell: nur Striche, die den Zwischenraum
    sauber durchqueren und kein Taktstrich sind. Unruhige Fotos (viele Krümel) und Zeilen aus sechs und mehr Systemen zählen nicht.
    """
    import cv2

    ls, rr = bild.ls, reihen(bild)
    n, _, st, _ = cv2.connectedComponentsWithStats(bild.ink)
    if (st[1:, 4] < 0.05 * ls * ls).sum() > 0.01 * bild.H * bild.W / ls / ls or max(len(r.systeme) for r in rr) > 5 or max(len(r.systeme) for r in rr) < 2:
        return 0, rr
    w = int(round(0.45 * ls))
    def rein(x, o, u):
        o, u, x = int(o), int(u), int(round(x))
        if u - o < 3 or x < w + 2 or x > bild.W - w - 3:
            return False
        return bild.ink[o:u, x - 1:x + 2].any(1).mean() > 0.93 and bild.ink[o:u, x - w].mean() < 0.3 and bild.ink[o:u, x + w].mean() < 0.3
    quer = []
    for x, y0, y1 in senkrechte(bild):
        for r in rr:
            if abs(y0 - r.systeme[0].y(x, 0)) < 1.1 * ls and abs(y1 - r.systeme[-1].y(x, 4)) < 1.1 * ls:
                break
            if any(y0 < a.y(x, 4) + 0.3 * ls and y1 > c.y(x, 0) - 0.3 * ls and a.xs[0] + 3 * ls < x < a.xs[-1] - ls and rein(x, a.y(x, 4) + 0.3 * ls, c.y(x, 0) - 0.3 * ls) for a, c in zip(r.systeme, r.systeme[1:])):
                quer.append((x, y0, y1)); break
    if not quer:
        return 0, rr
    bild.schluessel = []
    kk = [k for k in koepfe(bild) if any(abs(k.x - x) < 1.1 * ls and y0 - ls < k.y < y1 + ls for x, y0, y1 in quer) and lage(bild, k, bild.systeme)]
    return sum(len({id(k.sy) for k in h.koepfe}) > 1 for h in verbinden(bild, quer, kk)), rr


def zustaendig(bild, zeichen, folgt):
    """
    Nur Blätter ohne Taktart und Tonart ([zeichen]: was homr gelesen hat) mit Hälsen quer durch die Systeme – an 117 anderen Blättern geprüft, dass
    keines darunter fällt. [folgt]: Die vorige Seite war so eines; dann genügt ein einziger solcher Hals oder eine Zeile mit drei Systemen.
    """
    if not folgt and any("time" in z or "keySignature" in z and not z.endswith("_0") for z in zeichen):
        return False
    n, rr = quer_haelse(bild)
    return n >= (1 if folgt else 3) or folgt and any(3 <= len(r.systeme) <= 5 for r in rr) and max(len(r.systeme) for r in rr) <= 5


def pegel(bild, rr):
    """
    Lautstärke jedes Einsatzes. Ein Zeichen gilt für die Stimme, neben der es steht, bis dort ein neues kommt; steht nur eines da, gilt es für alle.
    Auf diesen Blättern hat fast jede Stimme ihr eigenes.
    """
    ls = bild.ls; bild.dyn = [z for z in bild.dyn if not im_text(bild, z)]
    offen = _MERKER.pop("offen", [])        # (Lage der Stimme von oben 0 … 1, Zeit in Vierteln, Pegel); weiter von der vorigen Seite
    zeit = 0.0
    for r in rr:
        n = max(1, len(r.systeme) - 1)
        oben, unten = r.systeme[0], r.systeme[-1]
        def hoehe(x, y):
            return (y - oben.y(x, 2)) / max(1.0, unten.y(x, 2) - oben.y(x, 2))
        zz = [z for z in bild.dyn if z.art in PEGEL and min(((abs(z.y - s.y(z.x, 2)), i) for i, q in enumerate(rr) for s in q.systeme))[1] == rr.index(r)]
        for t in r.takte:
            ee = [e for e in t.ee if e.koepfe]
            neu = []
            for z in zz:
                if not t.x0 - 2 * ls <= z.x < t.x1 - 2 * ls:
                    continue
                nah = [(abs(e.x - z.x) / ls * (1.0 if e.x > z.x - 1.5 * ls else 2.5) + min(abs(k.y - z.y) for k in e.koepfe) / ls * 0.8, i) for i, e in enumerate(ee)]
                if not nah:
                    continue
                e = ee[min(nah)[1]]
                neu.append((e.x, float(np.mean([hoehe(k.x, k.y) for k in e.koepfe])), PEGEL[z.art], e))
            for e in sorted(ee, key=lambda e: e.x):
                jetzt = zeit + (e.t / 16 if e.t is not None else 4 * (e.x - t.x0) / max(1, t.x1 - t.x0))
                offen += [(h, jetzt, p) for x, h, p, q in neu if q is e]
                h = float(np.mean([hoehe(k.x, k.y) for k in e.koepfe]))
                if offen:
                    # steht lange nichts Neues da, gilt für alle, was der letzte bezeichnete Takt sagt
                    letztes = max(o[1] for o in offen if o[1] <= jetzt + 0.01) if any(o[1] <= jetzt + 0.01 for o in offen) else jetzt
                    gilt = [o for o in offen if o[1] >= 4 * ((letztes + 0.01) // 4)] if jetzt - letztes > 2 else offen
                    e.laut = min(gilt, key=lambda o: 1.5 * n * abs(o[0] - h) + 0.5 * (jetzt - o[1]))[2]
            zeit += t.laenge / 16 if t.laenge else 4
            offen = offen[-24:]
        gleiten(bild, rr, r)
        letzte = [e for e in sorted((e for t in r.takte for e in t.ee if e.koepfe and e.laut), key=lambda e: e.x)[-6:]]
        if letzte and any(g[1] > letzte[-1].x - 3 * ls and zeile_von(rr, g[0], g[2]) == rr.index(r) for g in bild.gabeln): offen = [(0.5, zeit, letzte[-1].laut)]
    _MERKER["offen"] = [(h, t - zeit, p) for h, t, p in offen]


def zeile_von(rr, x, y):
    return min((min(abs(y - s.y(x, 2)) for s in q.systeme), i) for i, q in enumerate(rr))[1]


def gleiten(bild, rr, r):
    """Unter Gabeln und gestrichelten cresc./dim.-Linien gleitet die Lautstärke der ganzen Zeile zum nächsten Zeichen"""
    ls, ri = bild.ls, rr.index(r)
    def zeile(x, y):
        return min((min(abs(y - s.y(x, 2)) for s in q.systeme), i) for i, q in enumerate(rr))[1]
    teile = []
    for g in bild.gabeln:
        if zeile(g[0], g[2]) != ri: continue
        if teile and -ls < g[0] - teile[-1][1] < 4 * ls and abs(g[2] - teile[-1][3]) < 2.5 * ls and (g[5] - g[4]) * teile[-1][4] >= 0 and not any(teile[-1][1] - ls < z.x < g[0] + ls and abs(z.y - g[2]) < 2 * ls for z in bild.dyn):
            t = teile[-1]; t[1], t[3], t[4] = g[1], g[3], t[4] or g[5] - g[4]
        else: teile.append([g[0], g[1], g[2], g[3], g[5] - g[4]])
    ee = sorted((e for t in r.takte for e in t.ee if e.koepfe), key=lambda e: e.x)
    for x0, x1, y0, y1, auf in teile:
        def nahe(x, y, a, b):
            return min(((abs(z.x - x), PEGEL[z.art]) for z in bild.dyn if z.art in PEGEL and a * ls < z.x - x < b * ls and abs(z.y - y) < 2.5 * ls), default=(0, None))[1]
        von = nahe(x0, y0, -12, 1.5); bis = nahe(x1, y1, -1, 5)
        drin = [e for e in ee if x0 - ls <= e.x <= x1 + ls]
        if von is None: von = next((e.laut for e in reversed(ee) if e.x < x0 and e.laut), None) or (drin[0].laut if drin else None) or 72
        if bis is None: bis = min(118, von + 16) if auf > 0 else max(26, von - 16) if auf < 0 else von
        for e in drin: e.laut = int(round(von + (bis - von) * min(1.0, max(0.0, (e.x - x0) / max(1.0, x1 - x0)))))
        for e in ee:        # danach gilt das Erreichte, bis ein neues Zeichen kommt
            naechste = min((z.x for z in bild.dyn if z.x > x1 + 5 * ls and zeile(z.x, z.y) == ri), default=1e9)
            naechste = min([naechste] + [t[0] for t in teile if t[0] > x1])
            if x1 + ls < e.x < naechste - ls: e.laut = bis


def _balkenlinien(bild, hh):
    """Durchgehende Balken als Linien (x0, y0, x1, y1, Anzahl, Hälse) und je Hals seine Stummel (Seite, y, Breite in ls, Anzahl)"""
    ls = bild.ls
    linien, stummel = [], {}
    mit = [h for h in hh if h.koepfe]
    for h in mit:
        for dx, seite in ((-1, h.links), (1, h.rechts)):
            for y, w, ye, n in seite:
                ziel = h.x + dx * w * ls
                o = [q for q in mit if q is not h and min(h.x, ziel) - 0.6 * ls <= q.x <= max(h.x, ziel) + 0.6 * ls and (q.x - h.x) * dx > 0.5 * ls
                     and q.y0 - 1.6 * ls <= y + (ye - y) * (q.x - h.x) / (ziel - h.x or 1) <= q.y1 + 1.6 * ls]
                if w < 1.2 or not o:
                    stummel.setdefault(id(h), []).append((dx, y, min(w, 1.3), n)); continue
                a, b = (h.x, y), (ziel, ye)
                linien.append([*(a + b if dx > 0 else b + a), n, {id(q): q for q in o + [h]}])
    zus = []
    for l in sorted(linien, key=lambda l: l[0] - l[2]):
        for z in zus:
            a, b = max(l[0], z[0]), min(l[2], z[2])
            if b - a < 0.4 * min(l[2] - l[0], z[2] - z[0]):
                continue
            f = lambda q, x: q[1] + (q[3] - q[1]) * (x - q[0]) / max(1.0, q[2] - q[0])
            if abs(f(l, a) - f(z, a)) < 0.45 * ls and abs(f(l, b) - f(z, b)) < 0.45 * ls:
                z[5].update(l[5]); z[6].append(l); break
        else:
            zus.append(l + [[l]])
    out = []
    for z in zus:
        qq = list(z[5].values()); xa, xb = min(q.x for q in qq), max(q.x for q in qq)
        P = [(x, y) for l in z[6] for x, y in ((l[0], l[1]), (l[2], l[3]))]
        x, y = np.array(P).T
        s, c = np.polyfit(x, y, 1) if np.ptp(x) > ls else (0.0, y.mean())
        out.append((xa, s * xa + c, xb, s * xb + c, int(np.median([l[4] for l in z[6]])), qq))
    return out, stummel


def _balken_richten(bild, rr, linien, stummel):
    """
    Balken neu aus Druck und Notenwert: Welche Hälse der oberste (äußere) Balken verbindet, sagt die Dicke der Tinte zwischen ihnen; wie viele Balken
    dazukommen, der gelesene Notenwert; auf welcher Seite sie liegen, wieder die Tinte. Wo das nicht geht, bleiben die gemessenen Linien stehen.
    """
    ls = bild.ls; W, H = bild.W, bild.H
    dick = np.zeros((H, W), np.int16); lauf = np.zeros(W, np.int16)      # Dicke senkrecht; ein Balken ist dicker als eine Notenlinie
    for y in range(H):
        lauf = np.where(bild.ink[y] > 0, lauf + 1, 0); dick[y] = lauf
    for y in range(H - 2, -1, -1):
        dick[y] = np.where((bild.ink[y] > 0) & (bild.ink[y + 1] > 0), dick[y + 1], dick[y])
    voll = dick >= 0.4 * ls
    def deckung(x0, y0, x1, y1):
        xs = np.arange(int(x0 + 0.3 * ls), int(x1 - 0.3 * ls) + 1); xs = xs[(xs >= 0) & (xs < W)]
        for o in bild.wellen:       # ein Arpeggio unterbricht den Balken
            x, y, w, h = o.box
            if y < max(y0, y1) and y + h > min(y0, y1): xs = xs[(xs < x - 0.9 * ls) | (xs > x + w + 0.9 * ls)]
        if not len(xs): return 0.0
        ys = np.round(y0 + (y1 - y0) * (xs - x0) / max(1.0, x1 - x0)).astype(int)
        return float(np.max([voll[np.clip(ys + k, 0, H - 1), xs] for k in (-1, 0, 1)], 0).mean())
    out, neu, fertig = [], {}, set()
    for r in rr:
        gg, durch = [], []
        for ti, t in enumerate(r.takte):
            for e in t.ee:
                h = e.hals
                if h is None or e.vorschlag or e.pause or h.faehnchen or not h.koepfe: continue
                g = next((g for g in (1, 2, 4, 8) if e.dauer in (g, g * 3 / 2, g * 7 / 4)), 0)
                if not g or any(q[0] is h for q in gg): continue
                oben, unten = min(k.y for k in h.koepfe) - h.y0, h.y1 - max(k.y for k in h.koepfe)
                auf = oben > unten; f = h.y0 if auf else h.y1
                if max(oben, unten) < 1.2 * ls:       # Köpfe an beiden Enden: der Balken kreuzt den Hals irgendwo
                    durch.append((h, {1: 4, 2: 3, 4: 2, 8: 1}[g], 0, None, ti)); continue
                # äußerer Rand der dicken Tinte am freien Ende, rechts und links vom Hals
                beste = None
                for dx in (1, -1):
                    x0, x1 = sorted((int(h.x + dx * 0.35 * ls), int(h.x + dx * 0.85 * ls))); y0, y1 = max(0, int(f - 1.6 * ls)), min(H, int(f + 1.6 * ls))
                    z = np.nonzero(voll[y0:y1, max(0, x0):x1 + 1].mean(1) > 0.6)[0] + y0
                    if not len(z): continue
                    st = np.split(z, np.nonzero(np.diff(z) > 1)[0] + 1); l = min(st, key=lambda q: abs((q[0] if auf else q[-1]) - f))
                    y = (l[0] + 0.25 * ls) if auf else (l[-1] - 0.25 * ls)
                    if beste is None or abs(y - f) < abs(beste - f): beste = y
                if beste is not None: gg.append((h, {1: 4, 2: 3, 4: 2, 8: 1}[g], 1 if auf else -1, float(beste), ti))
        gg.sort(key=lambda q: q[0].x)
        # benachbarte Hälse, zwischen denen durchgehend Balken liegt
        naechster = {}
        for i, a in enumerate(gg):
            for b in gg[i + 1:i + 7]:
                w = b[0].x - a[0].x
                if w < 0.6 * ls: continue
                if a[4] != b[4] or w > 40 * ls or abs(b[3] - a[3]) > 0.5 * w + ls: continue
                if deckung(a[0].x, a[3], b[0].x, b[3]) > 0.8: naechster[i] = gg.index(b); break
        hat_vor = set(naechster.values()); ketten = []
        for i in range(len(gg)):
            if i in hat_vor or i not in naechster: continue
            k = [i]
            while k[-1] in naechster: k.append(naechster[k[-1]])
            ketten.append([gg[j] for j in k])
        einzeln = [[q] for i, q in enumerate(gg) if i not in hat_vor and i not in naechster]
        for k in ketten + einzeln:       # Hälse mit Köpfen an beiden Enden einreihen, zwischen den anderen und am Rand
            w = 0.0
            if {q[2] for q in k} >= {1, -1}:       # Hälse von oben und unten: beide müssen denselben Balken meinen, nicht der eine den obersten, der andere den untersten
                w = 0.8 * (min(q[1] for q in k) - 1) * ls
                kk = [(q[0], q[1], q[2], q[3] - w, q[4]) if q[2] < 0 else q for q in k]
                if w > 0 and all(deckung(a[0].x, a[3] + v, b[0].x, b[3] + v) > 0.8 for a, b in zip(kk, kk[1:]) for v in (0, w)): k[:] = kk
                else: w = 0.0
            for h, n, _, _, ti in sorted(durch, key=lambda q: abs(q[0].x - k[0][0].x)):
                if ti != k[0][4] or any(q[0] is h for q in k): continue
                k.sort(key=lambda q: q[0].x); a, b = k[0], k[-1]; m = (b[3] - a[3]) / max(1.0, b[0].x - a[0].x) if len(k) > 1 else 0.0
                nah = a if h.x < a[0].x else b if h.x > b[0].x else None
                if nah is not None and abs(h.x - nah[0].x) > 14 * ls: continue
                best = (0.0, 0.0, 0.0)
                if nah is None:
                    y = a[3] + m * (h.x - a[0].x); best = (1.0, y, 0.0)
                else:
                    for u in ((0.0, w) if w else (0.0,)):       # setzt am obersten oder am untersten der beiden Balken an
                        for v in np.arange(-2, 2.01, 0.25) if len(k) == 1 else np.arange(-1.2, 1.21, 0.15):
                            y = nah[3] + u + m * (h.x - nah[0].x) + v * ls; p, q = sorted(((h.x, y), (nah[0].x, nah[3] + u)))
                            d = deckung(*p, *q) - 0.02 * abs(v)
                            if w and n > 1 and not u: d = min(d, deckung(p[0], p[1] + w, q[0], q[1] + w))
                            if d > best[0]: best = (d, y, u)
                if best[0] > 0.85 and h.y0 - 0.3 * ls < best[1] < h.y1 + 0.3 * ls: k[:] = [(q[0], q[1], q[2], q[3] + best[2], q[4]) for q in k] + [(h, n, 0, float(best[1]), ti)]; w = 0.0 if best[2] else w
            k.sort(key=lambda q: q[0].x)
        ketten += [k for k in einzeln if len(k) > 1]
        for k in ketten:
            if any(id(q[0]) in fertig for q in k if q[2]): continue
            fertig |= {id(q[0]) for q in k}
            x = np.array([q[0].x for q in k]); y = np.array([q[3] for q in k]); hh = [q[0] for q in k]
            c = np.polyfit(x, y, 1)
            if np.abs(np.polyval(c, x) - y).max() > 0.6 * ls: c = np.polyfit([x[0], x[-1]], [y[0], y[-1]], 1)
            Y = lambda v: float(np.polyval(c, v)); gleich = len({q[2] for q in k if q[2]}) == 1
            out.append((x[0], Y(x[0]), x[-1], Y(x[-1]), 1, hh))
            def seite(x0, x1, q):
                if gleich: return next(z[2] for z in k if z[2])
                o, u = (deckung(x0, Y(x0) + d * 0.72 * ls, x1, Y(x1) + d * 0.72 * ls) for d in (-1, 1))
                return (q[2] or 1) if abs(o - u) < 0.2 else (-1 if o > u else 1)
            mehr = {i: 1 for i in range(len(k))}
            for i in range(len(k) - 1):
                n = min(k[i][1], k[i + 1][1])
                d = seite(x[i], x[i + 1], k[i]) if n > 1 else 0
                # Unterteilung: zwei Paare unter einem Balken sind dort getrennt, wo der Druck keinen zweiten Balken hat
                if n > 1 and len(k) > 2 and max(deckung(x[i], Y(x[i]) + d * v * ls, x[i + 1], Y(x[i + 1]) + d * v * ls) for v in (0.72, 0.95, 1.15)) < 0.45: continue
                mehr[i] = max(mehr[i], n); mehr[i + 1] = max(mehr[i + 1], n)
                for j in range(1, n): out.append((x[i], Y(x[i]) + d * 0.75 * j * ls, x[i + 1], Y(x[i + 1]) + d * 0.75 * j * ls, 1, [hh[i], hh[i + 1]]))
            for i in range(len(k)):
                if k[i][1] <= mehr[i]: continue
                w = 1.1 * ls; wahl = []
                for dx in ([1] if i == 0 else [-1] if i == len(k) - 1 else [-1, 1]):
                    a, b = sorted((x[i], x[i] + dx * w)); d = seite(a - (dx < 0) * 0, b, k[i]); wahl.append((deckung(a, Y(a) + d * 0.72 * ls, b, Y(b) + d * 0.72 * ls), dx, d))
                _, dx, d = max(wahl)
                for j in range(mehr[i], k[i][1]): neu.setdefault(id(hh[i]), []).append((dx, Y(x[i]) + d * 0.75 * j * ls, 1.1, 1))
    linien = [l for l in linien if not all(id(h) in fertig for h in l[5])]
    for h_ in fertig: stummel.pop(h_, None)
    stummel.update(neu)
    # was von den alten Linien bleibt, gilt nur für die Hälse, die noch keinen Balken haben
    linien = [l for l in linien if sum(id(h) not in fertig for h in l[5]) >= 2 or len(l[5]) < 2]
    gr = [(t.x0, r) for r in rr for t in r.takte[1:]]       # und kein Balken läuft über einen Taktstrich
    linien = [l for l in linien if not any(l[0] < x - 0.5 * ls and l[2] > x + 0.5 * ls and r.systeme[0].y(x, 0) - 6 * ls < l[1] < r.systeme[-1].y(x, 4) + 6 * ls for x, r in gr)]
    return out + linien, stummel


def _uebrige_tinte(bild, rr):
    """Tinte, die nach allen Lesern niemandem gehört"""
    import cv2

    ls, W, H = bild.ls, bild.W, bild.H
    m = (bild.rest > 0).astype(np.uint8)
    def aus(x0, y0, x1, y1):
        m[max(0, int(y0)):max(0, int(y1) + 1), max(0, int(x0)):max(0, int(x1) + 1)] = 0
    for o in list(bild.pausen) + list(bild.dyn) + list(bild.vz) + list(bild.wellen) + list(bild.achter):
        x, y, w, h = o.box; aus(x - 2, y - 2, x + w + 2, y + h + 2)
    for p in bild.pausen:
        if p.punkte: aus(p.box[0], p.y - 1.3 * ls, p.box[0] + p.box[2] + (0.9 + 0.7 * p.punkte) * ls, p.y + 0.6 * ls)
    for o in bild.achter:
        aus(min(o.x0, o.x) - 0.6 * ls, o.y - 1.1 * ls, max(o.x1, o.x) + 0.6 * ls, o.y + 1.3 * ls)
    for _, _, _, _, (x, y, w, h) in bild.gedeutet: aus(x - 1, y - 1, x + w + 1, y + h + 1)
    for b in bild.boegen:
        x, y, w, h = b.box; aus(x - 2, y - 2, x + w + 2, y + h + 2)
    for k in bild.koepfe:
        aus(k.x - 0.95 * ls, k.y - 0.75 * ls, k.x + 0.95 * ls, k.y + 0.75 * ls)
        if k.punkte: aus(k.x, k.y - 0.8 * ls, k.x + (1.7 + 0.6 * k.punkte) * ls, k.y + 0.6 * ls)
    for h in bild.haelse:
        if h.koepfe: aus(h.x - (0.95 if h.trem else 0.3) * ls, h.y0 - 0.3 * ls, h.x + (0.95 if h.trem else 0.3) * ls, h.y1 + 0.3 * ls)
        if h.koepfe and h.faehnchen: aus(h.x, h.y0 - 0.2 * ls, h.x + 1.4 * ls, h.y1 + 0.2 * ls)
    for r in rr:    # Klammern am Zeilenanfang
        aus(0, r.systeme[0].y(r.systeme[0].xs[0], 0) - ls, max(s.xs[0] for s in r.systeme) + 0.6 * ls, r.systeme[-1].y(r.systeme[-1].xs[0], 4) + ls)
    # kurze waagrechte Reste: Hilfs- und Notenlinien
    n, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        im_system = any(s.xs[0] < x + w / 2 < s.xs[-1] and s.y(x, 0) - 0.4 * ls < y + h / 2 < s.y(x, 4) + 0.4 * ls for r in rr for s in r.systeme)
        if a < 3 or h <= 0.34 * ls and w > 1.6 * h and (im_system or w < 4 * ls and any(abs(k.x - x - w / 2) < 1.6 * ls and abs(k.y - y) < 8 * ls for k in bild.koepfe)) or im_system and a < 0.22 * ls * ls:
            m[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i] = 0
    # Reste der Hilfslinien samt ihren Enden: kleine flache Stücke in der Spalte eines Kopfs zwischen ihm und seinem System
    n, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        if h > 0.62 * ls or w > 2.6 * ls or a > 0.75 * ls * ls: continue
        cx, cy = x + w / 2, y + h / 2
        for k in bild.koepfe:
            if abs(k.x - cx) < 1.75 * ls and (k.y - 0.9 * ls < cy < k.sy.y(k.x, 0) + 0.4 * ls or k.sy.y(k.x, 4) - 0.4 * ls < cy < k.y + 0.9 * ls):
                m[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i] = 0; break
    return _putzen(bild, rr, m)


def _putzen(bild, rr, m):
    """Krümel von schon Gelesenem: Stücke der Notenlinien, Ränder von Lautstärken, Vorzeichen, Gabeln und Klammern"""
    import cv2

    ls = bild.ls
    n, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i]); cx, cy = x + w / 2, y + h / 2; weg = False
        if h <= 0.75 * ls and w >= 0.8 * h:
            weg = any(s.xs[0] - ls < cx < s.xs[-1] + ls and any(abs(s.y(cx, z) - cy) < 0.36 * ls for z in range(5)) for s in bild.systeme) and (h <= 0.62 * ls or a > 0.8 * w * h)
            weg = weg or any(g[0] - ls < cx < g[1] + ls and abs(cy - (g[2] + (g[3] - g[2]) * (cx - g[0]) / max(1.0, g[1] - g[0]))) < (0.6 + max(g[4], g[5]) / 2) * ls for g in bild.gabeln)
            weg = weg or w < 2.9 * ls and any(abs(k.x - cx) < 1.75 * ls and (k.y - 0.9 * ls < cy < k.sy.y(k.x, 0) + 0.4 * ls or k.sy.y(k.x, 4) - 0.4 * ls < cy < k.y + 0.9 * ls) for k in bild.koepfe)
        if not weg and h < 1.2 * ls and w > 1.2 * h:        # nur Linie: nirgends weiter als 0,4 Linienabstände von ihr weg
            yy, xx = np.nonzero(lab[y:y + h, x:x + w] == i)
            for s in bild.systeme:
                if s.xs[0] - ls < cx < s.xs[-1] + ls and s.y(cx, 0) - ls < cy < s.y(cx, 4) + ls:
                    weg = any((np.abs(np.interp(xx + x, s.xs, s.lines[z]) - yy - y) < 0.42 * ls).mean() > 0.92 for z in range(5))
        if not weg:
            for z in bild.dyn:
                u, v, b, g = z.box
                if x > u + b + 0.35 * ls or x + w < u - 0.35 * ls or y > v + g + 0.3 * ls or y + h < v - 0.3 * ls: continue
                if h > 1.8 * ls and w < 1.0 * ls and (cx < u + 0.2 * ls or cx > u + b - 0.2 * ls): continue      # Klammer um die Lautstärke
                if h < 1.8 * ls and w < b + 0.5 * ls: weg = True; break
        if not weg and h < 2.0 * ls and w < 1.6 * ls:
            for k in bild.vz:
                u, v, b, g = k.box
                if min(x + w, u + b + 0.2 * ls) > max(x, u - 0.2 * ls) and min(y + h, v + g + 0.3 * ls) > max(y, v - 0.3 * ls): weg = True; break
        if not weg and w < 0.8 * ls and h > 1.5 * ls:       # Strich am Anfang und Ende der Zeile
            weg = any(r.systeme[0].y(cx, 0) - 1.5 * ls < y and y + h < r.systeme[-1].y(cx, 4) + 1.5 * ls and (cx < r.systeme[0].xs[0] + 1.0 * ls or cx > r.systeme[0].xs[-1] - 0.6 * ls) for r in rr)
        if weg: m[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i] = 0
    return m


def rest_koepfe(bild, hh, kk):
    """Köpfe eines Akkords, die in der Kopf-Ebene fehlen: ein voller, kopfgroßer Fleck dicht am Hals"""
    import cv2

    ls = bild.ls; el = _ellipse(ls * 0.95).astype(np.float32); ring = _ellipse(ls * 1.9).astype(np.float32); d = (ring.shape[0] - el.shape[0]) // 2
    ring[d:d + el.shape[0], d:d + el.shape[1]][el > 0] = 0
    f = (bild.frei_dyn > 0).astype(np.float32)
    voll, um = cv2.filter2D(f, -1, el, borderType=cv2.BORDER_CONSTANT) / el.sum(), cv2.filter2D(f, -1, ring, borderType=cv2.BORDER_CONSTANT) / ring.sum()
    out = []
    for h in hh:
        if not h.koepfe or h.trem: continue
        for sx in (-1, 1):
            o, u = max(0, int(h.y0 - 2.1 * ls)), min(bild.H, int(h.y1 + 2.1 * ls)); l, r = sorted((int(h.x + sx * 0.4 * ls), int(h.x + sx * 0.75 * ls)))
            if l < 0 or r >= bild.W: continue
            while True:
                t = (voll - 0.5 * um)[o:u, l:r + 1].copy()
                for k in kk:
                    if abs(k.x - h.x) < 2 * ls: t[max(0, int(k.y - 0.75 * ls) - o):max(0, int(k.y + 0.75 * ls) + 1 - o)] = -1
                for y, w, ye, n in h.links + h.rechts: t[max(0, int(y - 1.7 * ls) - o):max(0, int(y + 1.7 * ls) - o)] = -1
                if not t.size: break
                j, i = np.unravel_index(int(t.argmax()), t.shape); y, x = o + j, l + i
                if t[j, i] <= 0 or voll[y, x] < 0.97 or um[y, x] > 0.42: break
                a, b = (y, int(h.y0)) if y < h.y0 else (int(h.y1), y)      # ein Stück unter dem Halsende: dazwischen muss der Hals weitergehen
                k = Kopf(float(x), float(y))
                if b - a > 0.5 * ls and (bild.frei_dyn[a:b, max(0, int(h.x) - 2):int(h.x) + 3] > 0).any(1).mean() < 0.9 or not lage(bild, k, bild.systeme): break
                h.y0, h.y1 = min(h.y0, k.y), max(h.y1, k.y); k.hals = h; h.koepfe.append(k); kk.append(k); out.append((round(x), round(y), round(float(voll[y, x]), 2), round(float(um[y, x]), 2)))
    bild.mehr_koepfe = out
    return len(out)


def rest_vorschlaege(bild, hh, kk):
    """Kleine durchgestrichene Noten in der übrigen Tinte: Hals, an einem Ende ein kleiner voller Kopf, am anderen der Schrägstrich durchs Fähnchen"""
    import cv2

    ls = bild.ls; ink = bild.ink > 0; f = ink.astype(np.float32); out = []
    el = _ellipse(ls * 0.68).astype(np.float32); ring = _ellipse(ls * 1.5).astype(np.float32); d = (ring.shape[0] - el.shape[0]) // 2
    ring[d:d + el.shape[0], d:d + el.shape[1]][el > 0] = 0
    voll, um = cv2.filter2D(f, -1, el, borderType=cv2.BORDER_CONSTANT) / el.sum(), cv2.filter2D(f, -1, ring, borderType=cv2.BORDER_CONSTANT) / ring.sum()
    n, _, st, _ = cv2.connectedComponentsWithStats(cv2.dilate((bild.rest > 0).astype(np.uint8), np.ones((5, 5), np.uint8)), connectivity=8)
    for x, y, w, h in (tuple(int(v) for v in s[:4]) for s in st[1:]):
        if not (1.6 * ls < h < 9 * ls and 0.8 * ls < w < 4 * ls): continue
        beste = (0.75,); o = max(0, y - 3 * int(ls))
        for sx in range(x, x + w):
            z = np.diff(np.concatenate([[0], ink[o:y + h + 3 * int(ls), max(0, sx - 1):sx + 2].any(1).astype(int), [0]]))
            for a, e in zip(np.nonzero(z == 1)[0] + o, np.nonzero(z == -1)[0] + o):
                if not 2.3 * ls < e - a < 5.2 * ls: continue
                for auf in (True, False):
                    ky, hx = (e, sx - 0.38 * ls) if auf else (a, sx + 0.38 * ls); l, r = (0.75, 0.45) if auf else (0.45, 0.75)
                    y0, x0 = max(0, int(ky - l * ls)), max(0, int(hx - 0.25 * ls)); t = (voll - 0.5 * um)[y0:int(ky + r * ls), x0:int(hx + 0.25 * ls) + 1]
                    if not t.size: continue
                    j, i = np.unravel_index(int(t.argmax()), t.shape); cy, cx = y0 + j, x0 + i
                    if t[j, i] <= beste[0] or voll[cy, cx] < 0.93 or um[cy, cx] > 0.45: continue
                    g = Hals(float(sx), float(a if auf else cy), float(cy if auf else e)); k = Kopf(float(cx), float(cy)); g.koepfe = [k]
                    if g.y1 - g.y0 > 2 * ls and durchgestrichen(bild, g): beste = (float(t[j, i]), g, k)
        if len(beste) < 2: continue
        _, g, k = beste
        if any(abs(q.x - k.x) < 0.9 * ls and abs(q.y - k.y) < 0.8 * ls for q in kk) or not lage(bild, k, bild.systeme): continue
        if any(q.koepfe and abs(q.x - g.x) < 1.2 * ls and min(q.y1, g.y1) - max(q.y0, g.y0) > -0.5 * ls for q in hh): continue
        if any(abs(z.x - g.x) < ls and abs(z.y - (g.y0 + g.y1) / 2) < 1.6 * ls for z in bild.vz): continue
        k.klein = True; k.hals = g; g.faehnchen = 1; kk.append(k); hh.append(g); out.append((round(k.x), round(k.y)))
        bild.rest[max(0, int(g.y0 - 0.6 * ls)):int(g.y1 + 0.6 * ls), max(0, int(g.x - 1.5 * ls)):int(g.x + 1.7 * ls)] = 0
    bild.vorschlaege = out


def rest_vorzeichen(bild, kk, pp):
    """Vorzeichen, die niemand gelesen hat: ein eigenes Stück Tinte, das das Zeichen-Auge sicher erkennt, links neben einem Kopf ohne Vorzeichen"""
    import cv2
    import vomblatt_eye

    ls = bild.ls; z = cv2.morphologyEx(bild.rest.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((7, 3), np.uint8)); kand = []; bild.mehr_vz = []
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    for i in range(1, n):
        x, y, w, h, a = (int(v) for v in st[i])
        if not (0.6 * ls < w < 2.3 * ls and 1.9 * ls < h < 3.7 * ls): continue
        nah = [k for k in kk if 0.6 * ls < k.x - x - w / 2 < 2.6 * ls and abs(k.y - y - h / 2) < 0.95 * ls]
        if not nah: continue
        t = np.full((h + 40, w + 40), 255, np.uint8); mm = lab[y:y + h, x:x + w] == i; t[20:-20, 20:-20][mm] = bild.gray[y:y + h, x:x + w][mm]
        p = vomblatt_eye.patch(t, 20, 20, 20 + w, 20 + h, ls, ls)
        if p is not None: kand.append((p, x, y, w, h, min(nah, key=lambda k: abs(k.y - y - h / 2) + 0.3 * (k.x - x))))
    for (_, x, y, w, h, k), (art, g, _a) in zip(kand, vomblatt_eye.lesen("frei", [q[0] for q in kand])):
        if g < 0.97 or art not in ("kreuz", "be", "aufloes"): continue
        bild.mehr_vz.append((x, y, art, round(g, 2), k.vz is None))
        for p in [p for p in pp if min(x + w, p.box[0] + p.box[2]) - max(x, p.box[0]) > 0.3 * min(w, p.box[2]) and min(y + h, p.box[1] + p.box[3]) - max(y, p.box[1]) > 0.3 * min(h, p.box[3])]: pp.remove(p)
        if k.vz is None:
            k.vz = art; v = Zeichen(art, (x, y, w, h), g); v.sy = k.sy; bild.vz.append(v)
            bild.rest[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i] = 0


def _gruppen(m, ls):
    """benachbarte Tinte zusammengefasst: (x, y, w, h, Maske)"""
    import cv2

    d = max(3, int(0.9 * ls)) | 1
    z = cv2.morphologyEx(cv2.copyMakeBorder(m, d, d, d, d, cv2.BORDER_CONSTANT), cv2.MORPH_CLOSE, np.ones((d, d), np.uint8))[d:-d, d:-d]
    n, lab, st, _ = cv2.connectedComponentsWithStats(z, connectivity=8)
    for i in range(1, n):
        x, y, w, h, _ = (int(v) for v in st[i])
        yield x, y, w, h, (lab[y:y + h, x:x + w] == i) & (m[y:y + h, x:x + w] > 0)


def rest_deuten(bild, rr):
    """
    Was klingt, aber bis hierher niemandem gehört: übersehene Lautstärken (mit den Buchstaben der Seite verglichen), Fermaten, „Ped.“ und der Kreis mit
    Kreuz (Pedal auf). Gezeichnet werden Fermate und Pedal weiter mit ihren gedruckten Umrissen. Setzt bild.pedal [(x, Zeile, Art)] und bild.fermaten.
    """
    import cv2
    import vomblatt_eye

    ls = bild.ls; bild.pedal, bild.fermaten, bild.rest_dyn = [], [], []
    m = _uebrige_tinte(bild, rr).astype(np.uint8)
    # Lautstärken
    mu, st = bild.dynmuster, bild.dynschritt; muster = {}
    for c in "fp":
        if c not in mu: continue
        for n in (2, 3, 4):
            t = np.zeros((mu[c].shape[0], int(mu[c].shape[1] + (n - 1) * st[c]) + 1), np.float32)
            for i in range(n): x = int(round(i * st[c])); t[:, x:x + mu[c].shape[1]] = np.maximum(t[:, x:x + mu[c].shape[1]], mu[c])
            muster[c * n] = t
        mm = _MERKER.get("m")
        if mm is not None:
            t = np.zeros((mu[c].shape[0], mm.shape[1] + mu[c].shape[1] - int(0.3 * ls)), np.float32); h_ = min(mm.shape[0], t.shape[0] - 2)
            t[2:2 + h_, :mm.shape[1]] = mm[:h_]; t[:, -mu[c].shape[1]:] = np.maximum(t[:, -mu[c].shape[1]:], mu[c]); muster["m" + c] = t
    f = cv2.GaussianBlur((bild.frei_dyn > 0).astype(np.float32), (3, 3), 0)
    for x, y, w, h, t in list(_gruppen(m, ls)):
        if not (1.4 * ls < h < 4.5 * ls and 1.2 * ls < w < 6 * ls): continue
        r = int(0.6 * ls); y0, x0 = max(0, y - r), max(0, x - r); g = f[y0:y + h + r, x0:x + w + r]; beste = (0.0,)
        for art, q in muster.items():
            if g.shape[0] >= q.shape[0] and g.shape[1] >= q.shape[1]:
                _, v, _, (a, b) = cv2.minMaxLoc(cv2.matchTemplate(g, q, cv2.TM_CCOEFF_NORMED))
                if v > beste[0]: beste = (v, art, (x0 + a, y0 + b, q.shape[1], q.shape[0]))
        if beste[0] < 0.62: continue
        z = Zeichen(beste[1], beste[2], float(beste[0])); z.klammer = False; bild.dyn.append(z); bild.rest_dyn.append((z.art, z.box, round(z.sicher, 2)))
        a, b, w_, h_ = z.box; m[b:b + h_, a:a + w_] = 0
    # Fermaten: Bogen mit Punkt, 2,4 … 4 Linienabstände breit
    li = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((1, int(1.5 * ls)), np.uint8)) | cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((int(2.6 * ls), 1), np.uint8))
    m2 = m * (1 - li)
    def sehen(x, y, w, h, t, *fenster):
        b = np.full((h + 80, w + 80), 255, np.uint8); b[40:-40, 40:-40][t] = bild.gray[y:y + h, x:x + w][t]
        pp = [p for p in (vomblatt_eye.patch(b, 40 + u, 40 + v, 40 + min(w, u + b_), 40 + min(h, v + h_), ls, ls) for u, v, b_, h_ in fenster) if p is not None]
        return [p[2] for p in vomblatt_eye.lesen("frei", pp)]
    def zeile(x, y):
        return min((max(0, r.systeme[0].y(x, 0) - y, y - r.systeme[-1].y(x, 4)), i) for i, r in enumerate(rr))
    for x, y, w, h, t in _gruppen(m, ls):
        for _ in range(int(0.7 * ls)):       # unten hängende Reste der obersten Notenlinie
            if h > 1.4 * ls and (bild.ink[y + h - 1, max(0, x - int(ls)):x + w + int(ls)] > 0).mean() > 0.6: h -= 1; t = t[:-1]
        q = np.nonzero(t.any(0))[0]
        if len(q): x += int(q[0]); w = int(q[-1] - q[0] + 1); t = t[:, q[0]:q[-1] + 1]
        if 2.2 * ls < w < 4.4 * ls and 1.4 * ls < h < 2.6 * ls and zeile(x, y)[0] < 6 * ls:
            v = max((p["fermate"] for t in (t, np.ones_like(t)) for p in sehen(x, y, w, h, t, (0, 0, w, h), (w - 3.05 * ls, 0, 3.05 * ls, h), (0, 0, 3.05 * ls, h))), default=0)
            if v > 0.95 or v > 0.6 and any(abs(x + w / 2 - f[0]) < 1.5 * ls for f in bild.fermaten): bild.fermaten.append((x + w / 2, y + h / 2)); bild.gedeutet.append(("fermate", x + w / 2, y + h / 2, zeile(x + w / 2, y)[1], (x, y, w, h)))
    # Ped.
    alt = _MERKER.get("ped"); teile = list(_gruppen(m2, ls * 0.5)); stempel = []
    for x, y, w, h, t in teile:
        weit, ri = zeile(x + w / 2, y + h / 2)
        if not (3.4 * ls <= w <= 4.9 * ls and 1.9 * ls <= h <= 2.95 * ls and weit < 7 * ls): continue
        v = max((p["ped"] for p in sehen(x, y, w, h, t, *((u * ls, v * ls, b * ls, 2.35 * ls) for b in (2.9, 3.3, 3.8) for u in np.arange(0, max(0.1, w / ls - 2.6), 0.35) for v in np.arange(0, max(0.1, h / ls - 1.8), 0.3)))), default=0)
        g = cv2.GaussianBlur(t.astype(np.float32), (3, 3), 0); aehnlich = 0.0
        if alt is not None:
            a = cv2.resize(alt[0], None, fx=ls / alt[1], fy=ls / alt[1]) if abs(alt[1] - ls) > 0.02 * ls else alt[0]; r = int(0.9 * ls)
            aehnlich = float(cv2.matchTemplate(cv2.copyMakeBorder(g, r, r, r, r, cv2.BORDER_CONSTANT), a, cv2.TM_CCOEFF_NORMED).max()) if g.shape[0] + 2 * r >= a.shape[0] and g.shape[1] + 2 * r >= a.shape[1] else 0.0
        stempel.append((x, y, round(v, 2), round(aehnlich, 2)))
        if v < 0.35 and not (v > 0.04 and aehnlich > 0.42): continue
        if v > 0.9 and alt is None: alt = _MERKER["ped"] = (g[:, :int(3.6 * ls)], ls)
        # davor „Sans“/„senza“: mehrere Buchstaben in derselben Zeile; davor ein hoher Schrägstrich: ½
        davor = [q for q in teile if -0.3 * ls < x - q[0] - q[2] < 4 * ls and q[1] < y + h and q[1] + q[3] > y + 0.3 * h and q[2] > 0.5 * ls]
        art = "halb" if any(q[3] > 3 * ls for q in davor) else "ohne" if sum(q[2] for q in davor) > 1.4 * ls and all(q[3] < 2.6 * ls for q in davor) else "tritt"
        haken = [u for u, v_, b, h_, _ in _gruppen(m, ls) if u < x and u + b > x - 5 * ls and v_ < y + 0.5 * h and v_ + h_ > y + 0.5 * h] if art != "ohne" else []
        bild.pedal.append((float(min(haken + [x])), ri, art)); bild.gedeutet.append(("ped", x + w / 2, y + h / 2, ri, (x, y, w, h)))
    bild.pedwerte = stempel
    # Kreis mit Kreuz
    fr = (bild.frei > 0).astype(np.float32); nah = cv2.boxFilter(m.astype(np.float32), -1, (int(1.5 * ls) | 1,) * 2, normalize=False, borderType=cv2.BORDER_CONSTANT); gut = np.zeros_like(fr)
    for r in np.arange(0.5, 0.82, 0.06):
        k = int(r * ls) + 3; yy, xx = np.mgrid[-k:k + 1, -k:k + 1]; ab = np.hypot(yy, xx)
        ring, innen, kreuz = (np.abs(ab - r * ls) < 0.75), (ab < 0.72 * r * ls) & (np.abs(xx) >= 0.2 * ls) & (np.abs(yy) >= 0.2 * ls), (ab < 0.8 * r * ls) & ((np.abs(xx) < 0.6) | (np.abs(yy) < 0.6))
        a, b, c = (cv2.filter2D(fr, -1, t.astype(np.float32), borderType=cv2.BORDER_CONSTANT) / t.sum() for t in (ring, innen, kreuz))
        gut = np.maximum(gut, np.where((a > 0.68) & (b < np.where(a > 0.95, 0.66, 0.46)) & (c > 0.96) & (nah > 0.8 * ls * ls), a - 0.5 * b, 0))
    while gut.max() > 0:
        _, v, _, (x, y) = cv2.minMaxLoc(gut); gut[max(0, y - int(ls)):y + int(ls), max(0, x - int(ls)):x + int(ls)] = 0
        weit, ri = zeile(x, y)
        if weit < 7 * ls and not any(a - ls < x < a + 5 * ls and b - ls < y < b + 3.5 * ls for a, b, _, _ in stempel): bild.pedal.append((float(x), ri, "auf"))
    bild.pedal.sort(key=lambda p: (p[1], p[0]))


def uebrig(bild, rr):
    """
    Gedrucktes, das kein Leser erklärt hat (Fermaten, Ped., Texte, Klammern, gestrichelte Linien …): je Stück (Zeile, Rahmen, Umrisse). Die Umrisse
    werden aus den Graustufen gezogen und so ins Notenbild gezeichnet – es fehlt also nichts, auch wenn die App das Zeichen nicht deuten kann.
    """
    import cv2

    ls, W, H = bild.ls, bild.W, bild.H
    papier = float(np.percentile(bild.gray, 90)); linie = (bild.ink > 0) & (bild.frei == 0); out = []
    for x, y, w, h, t in _gruppen(_uebrige_tinte(bild, rr), ls):
        a = int(t.sum())
        if a < 0.35 * ls * ls or max(w, h) < 0.75 * ls or x < 0.004 * W or x + w > 0.996 * W:
            continue
        cx, cy = x + w / 2, y + h / 2
        ab = []
        for ri, r in enumerate(rr):
            kk = [k.y for k in bild.koepfe if k.sy in r.systeme and abs(k.x - cx) < 12 * ls]
            o, u = min([r.systeme[0].y(cx, 0)] + kk), max([r.systeme[-1].y(cx, 4)] + kk)
            ab.append((max(o - cy, cy - u, 0) / ls, ri, cy > u))
        weit, ri, drunter = min(ab)
        if weit > (4.5 if drunter and ri == len(rr) - 1 else 7.5) or not rr[ri].systeme[0].xs[0] - 3 * ls < cx < rr[ri].systeme[0].xs[-1] + 2 * ls:
            continue
        r_, F = 3, 4
        a0, b0 = max(0, y - r_), max(0, x - r_); a1, b1 = min(H, y + h + r_), min(W, x + w + r_)
        ma = np.zeros((a1 - a0, b1 - b0), np.uint8); ma[y - a0:y - a0 + h, x - b0:x - b0 + w] = t
        g = np.where((cv2.dilate(ma, np.ones((3, 3), np.uint8)) > 0) & ~linie[a0:a1, b0:b1] | (ma > 0), bild.gray[a0:a1, b0:b1], papier).astype(np.uint8)
        g = cv2.GaussianBlur(cv2.resize(g, None, fx=F, fy=F, interpolation=cv2.INTER_CUBIC), (0, 0), 2.4)
        k = cv2.findContours((g < 0.5 * papier + 35).astype(np.uint8), cv2.RETR_CCOMP, cv2.CHAIN_APPROX_NONE)[-2]
        um = [(cv2.approxPolyDP(c, 0.6, True)[:, 0] / F + (b0 - 0.375, a0 - 0.375)) for c in k if cv2.contourArea(c) > 6]
        if um:
            out.append((ri, (x, y, w, h), um))
    return out


def ausgabe(bild, rr, karte):
    """
    Alles Gelesene je Takt als einfache Werte für die App (JSON). Längen in Linienabständen: x ab Taktanfang, y ab der obersten Linie der Zeile;
    die Wölbung des Fotos ist herausgerechnet. Zeiten in 64teln. [karte] rechnet ins Foto um.
    """
    ls = bild.ls
    rest_deuten(bild, rr); pegel(bild, rr)
    balken_, stummel = _balken_richten(bild, rr, *_balkenlinien(bild, bild.haelse))
    dichte = float(np.hypot(*np.subtract(karte((100.0 + 10 * ls, 100.0)), karte((100.0, 100.0)))) / 10)
    out = []
    v = lambda a: round(float(a), 2)
    reste = uebrig(bild, rr)
    flagge = {}
    for b in bild.boegen:
        if b.von and not b.bis and not b.weiter: flagge[id(b.von)] = flagge.get(id(b.von), 0) | 4
        if b.von and b.weiter: flagge[id(b.von)] = flagge.get(id(b.von), 0) | 1; flagge[id(b.weiter)] = flagge.get(id(b.weiter), 0) | 2
        if b.von and b.bis: flagge[id(b.von)] = flagge.get(id(b.von), 0) | 1; flagge[id(b.bis)] = flagge.get(id(b.bis), 0) | 2
    for ri, r in enumerate(rr):
        ss = r.systeme
        platz = PLATZ.get(len(ss)) or tuple(range(len(ss)))
        xs = np.linspace(max(s.xs[0] for s in ss), min(s.xs[-1] for s in ss), 9) if min(s.xs[-1] for s in ss) > max(s.xs[0] for s in ss) + ls else [ss[0].xs[0]]
        tops = [0.0]
        for a, b in zip(ss, ss[1:]):
            tops.append(tops[-1] + 4 + max(2.0, float(np.median([(b.y(x, 0) - a.y(x, 4)) / ls for x in xs]))))
        # Geschweifte Klammern: Zwischen Systemen, die zusammengehören, steht links vom Anfangsstrich Tinte
        def tinte(a, b):
            x = int(max(a.xs[0], b.xs[0])); o, u = a.y(x, 4), b.y(x, 0); o, u = int(o + 0.15 * (u - o)), int(u - 0.15 * (u - o))
            sp = bild.ink[o:u, max(0, int(x - 3 * ls)):max(1, int(x - 0.45 * ls))]
            return sp.size > 0 and sp.any(1).mean() > 0.6
        klammern, von = [], 0
        for i in range(len(ss)):
            if i == len(ss) - 1 or not tinte(ss[i], ss[i + 1]):
                if i > von: klammern.append((von, i))
                von = i + 1
        def Y(x, y):
            pp = [(s.y(x, l), tops[i] + l) for i, s in enumerate(ss) for l in (0, 4)]
            if y <= pp[0][0]: return pp[0][1] - (pp[0][0] - y) / ls
            for (a, A), (b, B) in zip(pp, pp[1:]):
                if y <= b: return A + (B - A) * (y - a) / max(1.0, b - a)
            return pp[-1][1] + (y - pp[-1][0]) / ls
        def zeile(y, x):
            return min(((0 if q.systeme[0].y(x, 0) - 1 <= y <= q.systeme[-1].y(x, 4) + 1 else min(abs(y - q.systeme[0].y(x, 0)), abs(y - q.systeme[-1].y(x, 4)))), i) for i, q in enumerate(rr))[1] == ri
        kopf = max([b for a, b, s, _ in bild.schluessel if s in ss and a < s.xs[0] + 4 * ls], default=min(s.xs[0] for s in ss))
        for ti, t in enumerate(r.takte):
            x0 = kopf + 0.2 * ls if ti == 0 else t.x0
            X = lambda x: v((x - x0) / ls)
            nr = {id(s): platz[i] for i, s in enumerate(ss)}
            def art(s, x):
                c = "G"
                for a, _, q, d in bild.schluessel:
                    if q is s and a < x: c = d
                return c
            m = {"w": X(t.x1), "row": ri, "len": t.laenge, "ls": round(dichte, 3), "x0": round(float(karte((x0, ss[0].y(x0, 0)))[0]), 1),
                 "st": [[nr[id(s)], v(tops[ss.index(s)]), art(s, x0 + 0.5 * ls)] for s in t.systeme], "ch": [], "cl": [], "mk": []}
            da = {id(s) for s in t.systeme}
            an = [i for i, s in enumerate(ss) if id(s) in da]
            m["br"] = [[an.index(i) if i in an else 0, an.index(j) if j in an else len(an) - 1] for i, j in klammern if sum(i <= k <= j for k in an) > 1]
            for a, b, s, d in bild.schluessel:
                if id(s) in da and x0 + 0.5 * ls < a < t.x1:
                    m["cl"].append([nr[id(s)], d, X((a + b) / 2)])
            def koepfe_(kk):
                return [[k.schritt % 7, k.schritt // 7 + k.oktave, k.alter, int(k.vz is not None), X(k.x), *(round(float(c), 1) for c in karte((k.x, k.y)))] + ([flagge[id(k)]] if id(k) in flagge else []) for k in sorted(kk, key=lambda k: -k.y)]
            def hals_(h):
                if h is None: return {}
                auf = min(k.y for k in h.koepfe) - h.y0 > h.y1 - max(k.y for k in h.koepfe)
                a, e = (max(k.y for k in h.koepfe), h.y0) if auf else (min(k.y for k in h.koepfe), h.y1)
                bb = [l[1] + (l[3] - l[1]) * (h.x - l[0]) / max(1.0, l[2] - l[0]) for l in balken_ if h in l[5]]
                if bb and abs((min(bb) if auf else max(bb)) - e) < 1.8 * ls: e = min(bb) if auf else max(bb)
                o = {"hs": [X(h.x), v(Y(h.x, a)), v(Y(h.x, e))]}
                if h.trem: o["tr"] = h.trem
                if h.faehnchen: o["fl"] = h.faehnchen
                if id(h) in stummel: o["bl"] = [[dx, v(Y(h.x, y)), v(w), n] for dx, y, w, n in stummel[id(h)]]
                return o
            for x, zi, was in bild.pedal:       # Zeitpunkt: der nächste Einsatz rechts vom Zeichen
                if zi != ri or was == "ohne" or not (ti == 0 or t.x0 <= x) or not (x < t.x1 or ti == len(r.takte) - 1): continue
                spaeter = [e.t for e in t.ee if e.t is not None and e.x > x - 1.0 * ls]
                m.setdefault("pd", []).append([min(spaeter) if spaeter else t.laenge - 1, was])
            halt = []
            for x, y in bild.fermaten:
                nah = [e for e in t.ee if e.t is not None and not e.vorschlag and abs(e.x - x) < 1.6 * ls]
                if t.x0 <= x < t.x1 and zeile(y, x) and nah: halt.append(min(nah, key=lambda e: (e.pause is not None, abs(e.x - x))))
            offen = []
            for e in sorted(t.ee, key=lambda e: e.x):
                zeit = e.t if e.t is not None else None
                if e.vorschlag:
                    offen.append(e); continue
                if zeit is None:
                    zeit = int(round((e.x - x0) / max(1.0, t.x1 - x0) * t.laenge / 4)) * 4
                zeit = max(0, min(t.laenge - 1, zeit))
                punkt = max(e.pause.punkte if e.pause else 0, 0) if e.pause else 0
                grund = WERT[e.pause.art] if e.pause else None
                if not e.pause:
                    punkt = 0; grund = e.dauer
                    if grund not in NAMEN:
                        grund, punkt = (e.dauer * 2 // 3, 1) if e.dauer * 2 % 3 == 0 else (e.dauer * 4 // 7, 2)
                if e.pause:
                    if id(e.pause.sy) in da:
                        m["ch"].append({"s": nr[id(e.pause.sy)], "t": zeit, "d": e.dauer, "ty": NAMEN[grund], "do": punkt, "x": X(e.pause.box[0]), "y": v(Y(e.pause.x, e.pause.box[1] + e.pause.box[3] / 2))})
                    continue
                gr = []
                if offen:
                    gr = [{"n": koepfe_(o.koepfe), "s": [nr.get(id(k.sy), 0) for k in sorted(o.koepfe, key=lambda k: -k.y)], "x": X(o.x), **hals_(o.hals)} for o in offen]; offen = []
                for s in sorted(e.systeme, key=lambda s: -s.y(e.x, 0)):
                    if id(s) not in da: continue
                    kk = [k for k in e.koepfe if k.sy is s]
                    c = {"s": nr[id(s)], "t": zeit, "d": e.dauer, "ty": NAMEN.get(grund, "16th"), "do": punkt, "x": X(np.median([k.x for k in kk])), "n": koepfe_(kk), **hals_(e.hals)}
                    if kk[0].oktave: c["ott"] = kk[0].oktave
                    if e.welle: c["ar"] = e.welle
                    if e in halt: c["fe"] = 1
                    if e.laut: c["lv"] = e.laut
                    if gr: c["gr"] = gr; gr = []
                    m["ch"].append(c)
            for xa, ya, xb, yb, n, qq in balken_:
                if t.x0 <= xa < t.x1 and zeile((ya + yb) / 2, xa):
                    m["mk"].append(["bk", X(xa), v(Y(xa, ya)), X(xb), v(Y(xb, yb)), n])
            for z in bild.dyn:
                if t.x0 - 2 * ls <= z.x < t.x1 - (2 * ls if ti < len(r.takte) - 1 else -3 * ls) and zeile(z.y, z.x):
                    m["mk"].append(["dy", X(z.x), v(Y(z.x, z.y)), z.art, int(z.klammer)])
            for o in bild.wellen:
                if t.x0 <= o.x < t.x1 and zeile((o.y0 + o.y1) / 2, o.x):
                    m["mk"].append(["ar", X(o.x), v(Y(o.x, o.y0)), v(Y(o.x, o.y1)), o.richtung])
            for o in bild.achter:
                if t.x0 <= o.x < t.x1 and zeile(o.y, o.x):
                    m["mk"].append(["8", X(o.x), v(Y(o.x, o.y)), X(o.x0), X(o.x1), o.links or "", o.rechts or "", o.richtung])
            for b in bild.boegen:
                if t.x0 <= b.x0 < t.x1 and zeile(b.y0, b.x0):
                    m["mk"].append(["bo", X(b.x0), v(Y(b.x0, b.y0)), X(b.x1), v(Y(b.x1, b.y1)), int(b.hoch)])
            for ga in bild.gabeln:
                if t.x0 <= ga[0] < t.x1 and zeile(ga[2], ga[0]):
                    m["mk"].append(["ga", X(ga[0]), v(Y(ga[0], ga[2])), X(ga[1]), v(Y(ga[1], ga[3])), v(ga[4]), v(ga[5])])
            for art, cx, cy, zi, _ in bild.gedeutet:
                if zi == ri and (ti == 0 or t.x0 <= cx) and (cx < t.x1 or ti == len(r.takte) - 1): m["mk"].append(["sg", X(cx), v(Y(cx, cy)), art])
            for zi, (x, y, w, h), um in reste:
                cx, cy = x + w / 2, y + h / 2
                if zi == ri and (ti == 0 or t.x0 <= cx) and (cx < t.x1 or ti == len(r.takte) - 1):
                    m["mk"].append(["zg", X(cx), v(Y(cx, cy)), v(w / ls), v(h / ls), "|".join(" ".join(str(int(round(q))) for q in ((c - (cx, cy)) / ls * 40).ravel()) for c in um)])
            out.append(m)
    return out


def musicxml(takte, titel=""):
    """Trägerdatei: ein Part mit leeren Takten, die Noten stehen als Beschreibung am Takt (die App liest sie, siehe model/Sheet.kt)"""
    import json
    from xml.sax.saxutils import escape, quoteattr

    ms = "".join(f'<measure number="{i + 1}" notescan-sheet={quoteattr(json.dumps(m, separators=(",", ":")))}>' + ("<attributes><divisions>16</divisions><time><beats>4</beats><beat-type>4</beat-type></time><staves>2</staves></attributes>" if i == 0 else "") + "</measure>" for i, m in enumerate(takte))
    return '<?xml version="1.0" encoding="UTF-8"?>\n<score-partwise version="4.0"><work><work-title>' + escape(titel or "") + '</work-title></work><part-list><score-part id="P1"><part-name>Piano</part-name></score-part></part-list><part id="P1">' + ms + "</part></score-partwise>"
