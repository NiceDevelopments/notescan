"""
Zeichen rund um Tempo und Ausdruck, die weder homr noch die Texterkennung liefert: Strichelungen hinter „cresc.“ oder „rit.“,
Gleichungen aus Notenwerten („♩. = ♩“, „♫ = ♩³♪“) und Zäsuren (zwei Schrägstriche durch die oberste Notenlinie).
Eingang ist das Blatt aus vomblatt_zeichen; Lagen in Bildpunkten des Arbeitsbilds, ausgegeben in Fotokoordinaten.
"""
import numpy as np


def _teile(blatt):
    """alle zusammenhängenden Tintenstücke außerhalb der Notensysteme: Liste (l, t, r, b, Fläche)"""
    import cv2

    if getattr(blatt, "teile", None) is None:
        m = (blatt.ink > 0).astype(np.uint8)
        for row in blatt.rows:
            for s in row:   # tief sitzende Zeichen berühren die oberste Linie
                rand = 0.14 * blatt.ls
                cv2.fillPoly(m, [np.array(list(zip(s.xs, s.lines[0] - rand)) + list(zip(s.xs[::-1], s.lines[4][::-1] + rand)), np.int32)], 0)
        _, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
        blatt.teile = np.column_stack([st[1:, 0], st[1:, 1], st[1:, 0] + st[1:, 2], st[1:, 1] + st[1:, 3], st[1:, 4]]).astype(float)
    return blatt.teile


def _frei(blatt, x, y):
    """nicht zwischen den Linien eines Notensystems"""
    for row in blatt.rows:
        for s in row:
            if s.xs[0] - blatt.lsx <= x <= s.xs[-1] + blatt.lsx and s.y(x, 0) - 0.3 * blatt.ls <= y <= s.y(x, 4) + 0.3 * blatt.ls:
                return False
    return True


def _rahmen(blatt, k, art, **mehr):
    ecken = [blatt.map((float(x), float(y))) for x in (k[0], k[2]) for y in (k[1], k[3])]
    x, y = [float(e[0]) for e in ecken], [float(e[1]) for e in ecken]
    return dict(type=art, l=round(min(x), 1), t=round(min(y), 1), r=round(max(x), 1), b=round(max(y), 1), **mehr)


def strichelungen(blatt):
    """Reihen kurzer waagrechter Striche außerhalb der Notensysteme: ab zwei gleichmäßigen (dahinter muss ein passendes Wort stehen, das prüft die App)"""
    ls, lsx = blatt.ls, blatt.lsx
    t = _teile(blatt)
    w, h = (t[:, 2] - t[:, 0]) / lsx, (t[:, 3] - t[:, 1]) / ls
    k = t[(h <= 0.42) & (w >= 0.3) & (w <= 2.0) & (w * lsx >= 1.4 * h * ls)]
    k = np.array([s for s in k if _frei(blatt, (s[0] + s[2]) / 2, (s[1] + s[3]) / 2)])
    if len(k) < 2:
        return []
    k = k[np.argsort(k[:, 0])]
    frei = np.ones(len(k), bool)
    out = []
    for i in range(len(k)):
        if not frei[i]:
            continue
        kette = [i]
        while True:
            a = k[kette[-1]]
            y, breit = (a[1] + a[3]) / 2, a[2] - a[0]
            nah = [j for j in range(kette[-1] + 1, len(k)) if frei[j] and 0.25 * lsx <= k[j][0] - a[2] <= 6.5 * lsx
                   and abs((k[j][1] + k[j][3]) / 2 - y) <= 0.3 * ls and 0.5 * breit <= k[j][2] - k[j][0] <= 2 * breit]
            if len(kette) > 1:   # gleichmäßig weiter
                schritt = a[0] - k[kette[-2]][0]
                nah = [j for j in nah if abs(k[j][0] - a[0] - schritt) <= 0.35 * schritt + 0.4 * lsx]
            if not nah:
                break
            kette.append(nah[0])
        if len(kette) >= 2 and k[kette[-1]][2] - k[i][0] >= 2.5 * lsx:
            frei[kette] = False
            q = k[kette]
            out.append(_rahmen(blatt, (q[:, 0].min(), q[:, 1].min(), q[:, 2].max(), q[:, 3].max()), "strich", n=len(kette)))
    return out


def _balkenpaar(blatt, k):
    """zwei Achtel mit gemeinsamem Balken: oben über die ganze Breite dunkel, darunter zwei Hälse"""
    l, t, r, b = (int(v) for v in k[:4])
    m = blatt.ink[t:b, l:r] > 0
    h, w = m.shape
    if h < 5 or w < 5 or not 0.55 <= (w / blatt.lsx) / (h / blatt.ls) <= 2.2:
        return False
    oben = m[:max(2, int(0.3 * h))].any(axis=0)
    mitte = m[int(0.38 * h):int(0.6 * h)].mean(axis=0) > 0.5
    laeufe = int((np.diff(np.concatenate([[0], mitte.astype(int), [0]])) == 1).sum())
    return oben[int(0.35 * w):].mean() >= 0.9 and laeufe == 2 and mitte.mean() <= 0.45


def gleichungen(blatt):
    """„=“ über dem obersten System mit einem Notenzeichen links und rechts"""
    ls, lsx = blatt.ls, blatt.lsx
    t = _teile(blatt)
    w, h = (t[:, 2] - t[:, 0]) / lsx, (t[:, 3] - t[:, 1]) / ls
    flach = t[(h <= 0.4) & (w >= 0.35) & (w <= 2.0)]
    hoch = t[(h >= 1.1) & (h <= 5.5) & (w >= 0.4) & (w <= 5)]
    out = []
    paare = [(a, b) for a in flach for b in flach if 0 < b[1] - a[3] + 1 <= 0.8 * ls and b[3] - a[1] >= 0.35 * ls and abs(a[0] - b[0]) <= 0.35 * lsx and abs(a[2] - b[2]) <= 0.35 * lsx]
    for q in t[(h > 0.3) & (h <= 1.0) & (w >= 0.6) & (w <= 2.0)]:   # im Foto laufen beide Striche an einer Stelle zusammen
        m = blatt.ink[int(q[1]):int(q[3]), int(q[0]):int(q[2])] > 0
        zwei = (np.diff(np.vstack([np.zeros((1, m.shape[1]), int), m.astype(int)]), axis=0) == 1).sum(axis=0) == 2
        if zwei.mean() >= 0.6:
            paare.append((q, q))
    for a, b in paare:
        x, y = (a[0] + a[2]) / 2, (a[1] + b[3]) / 2
        zeile = [r for r in blatt.rows if 0.5 * ls <= r[0].y(x, 0) - y <= 11 * ls and r[0].xs[0] - 2 * lsx <= x <= r[0].xs[-1] + lsx]
        if not zeile or not _frei(blatt, x, y):
            continue
        links = [q for q in hoch if 0 < a[0] - q[2] <= 2.6 * lsx and q[1] <= y <= q[3] + 0.6 * ls]
        rechts = [q for q in hoch if 0 < q[0] - a[2] <= 2.6 * lsx and q[1] <= y <= q[3] + 0.6 * ls]
        if not links or not rechts:
            continue
        l, r = max(links, key=lambda q: q[2]), min(rechts, key=lambda q: q[0])
        if _balkenpaar(blatt, l):
            out.append(_rahmen(blatt, (l[0], min(l[1], r[1]), r[2] + 2.5 * lsx, max(l[3], r[3])), "swing"))
            continue
        f1, f2 = _rahmen(blatt, l, ""), _rahmen(blatt, r, "")
        e = _rahmen(blatt, (a[0], a[1], a[2], b[3]), "")
        out.append(dict(type="gleich", l=f1["l"], t=min(f1["t"], f2["t"]), r=f2["r"], b=max(f1["b"], f2["b"]),
                        links=[f1[q] for q in "ltrb"], rechts=[f2[q] for q in "ltrb"], mitte=[e[q] for q in "ltrb"]))
    return out


def zeichen(blatt):
    """Strichelungen und Gleichungen fürs Protokoll der Sprungzeichen (progress.signs)"""
    return strichelungen(blatt) + gleichungen(blatt)


def zaesuren(blatt):
    """zwei parallele Schrägstriche durch die oberste Notenlinie: Liste (System, x)"""
    ls, lsx = blatt.ls, blatt.lsx
    ink = blatt.ink > 0
    H, W = ink.shape
    out = []
    for row in blatt.rows:
        for s in row:
            xs = np.arange(int(s.xs[0] + 5 * lsx), int(s.xs[-1]))
            if len(xs) < 10:
                continue
            y0 = np.interp(xs, s.xs, s.lines[0])
            dy = np.array([q for q in np.arange(-0.85, 0.86, 0.1) if abs(q) > 0.2]) * ls
            beste = np.zeros(len(xs))
            for st in (0.24, 0.32, 0.42, 0.55, 0.7):   # waagrecht je Linienabstand nach oben
                def tinte(v, dicke=0):
                    px = np.clip(np.round(xs[None] + v - dy[:, None] * st * lsx / ls).astype(int), 0, W - 1)
                    py = np.clip(np.round(y0[None] + dy[:, None]).astype(int), 0, H - 1)
                    m = ink[py, px]
                    return (m | ink[py, np.minimum(px + 1, W - 1)]) if dicke else m
                strich = tinte(0, 1).mean(axis=0) >= 0.93
                # daneben über der Linie Papier (darunter stößt der zweite Strich oft an den nächsten Kopf)
                hoch = dy < 0
                rand = np.maximum(tinte(-0.33 * lsx)[hoch].mean(axis=0), tinte(0.36 * lsx)[hoch].mean(axis=0)) <= 0.2
                gut = np.flatnonzero(strich & rand)
                if len(gut) < 2:
                    continue
                gruppen = np.split(gut, np.flatnonzero(np.diff(gut) > 0.25 * lsx) + 1)
                mitten = [float(g.mean()) for g in gruppen]
                for a, b in zip(mitten, mitten[1:]):
                    if 0.4 * lsx <= b - a <= 1.25 * lsx:
                        beste[int((a + b) / 2)] = 1
            for i in np.flatnonzero(beste):
                x = float(xs[i])
                if not any(o[0] is s and abs(o[1] - x) < 1.5 * lsx for o in out):
                    out.append((s, x))
    # im unteren System nur zusammen mit dem oberen
    return [(s, x) for s, x in out if s.index == 0 or any(o[0].row == s.row and o[0].index == 0 and abs(o[1] - x) < 2 * lsx for o in out)]
