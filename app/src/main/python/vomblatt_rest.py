"""
Sicherheitsnetz: Gedrucktes neben den Notensystemen, das die App sieht, aber nicht versteht (unbekannte Zeichen, Griffbilder, unlesbare
Wörter). Es kommt als Bildausschnitt an seine Stelle im Notenbild, damit nichts fehlt, was auf dem Blatt steht.

Erklärt ist, was zu Noten, Hälsen, Balken, Bögen, Gabeln, Pedallinien gehört, was gelesen wurde und was die Zeichen-Netze kennen.
"""
import numpy as np

SICHER = 0.8   # so sicher muss das Netz „fremd“ sein, dass ein Stück nichts Bekanntes ist


def _streifen(blatt, ri, k):
    """Maske des Raums über, zwischen oder unter den Systemen der Zeile [ri]: (Maske, x0, y0) oder None"""
    import cv2

    row = blatt.rows[ri]; H, W = blatt.ink.shape[:2]; ls = blatt.ls
    above, below = row[k - 1] if k else None, row[k] if k < len(row) else None
    xs = (below or above).xs
    if below is not None:
        hi = below.lines[0] - 0.5 * ls
    else:
        nxt = blatt.rows[ri + 1][0].lines[0].min() - 0.5 * ls if ri + 1 < len(blatt.rows) else H
        hi = np.minimum(above.lines[4] + 11 * ls, nxt)
    if above is not None:
        lo = np.interp(xs, above.xs, above.lines[4]) + 0.5 * ls
    else:
        prev = blatt.rows[ri - 1][-1].lines[4].max() + 0.5 * ls if ri else 0
        lo = np.maximum(below.lines[0] - 11 * ls, prev)
    if float(np.max(hi - lo)) < 1.2 * ls:
        return None
    y0, y1 = int(max(0, lo.min())), int(min(H, hi.max() + 1))
    x0, x1 = int(max(0, xs[0])), int(min(W, xs[-1]))
    if y1 - y0 < 4 or x1 - x0 < 4:
        return None
    m = np.zeros((y1 - y0, x1 - x0), np.uint8)
    cv2.fillPoly(m, [np.array(list(zip(xs - x0, lo - y0)) + list(zip(xs[::-1] - x0, hi[::-1] - y0)), np.int32)], 255)
    return m, x0, y0


def ebene(blatt, rahmen, druck, pedale=(), gabeln=(), texte=()):
    """
    Deckkraft-Bild (Arbeitsbild) der unerklärten Druckstücke und ihre Zahl. [rahmen]: gelesener Text und erkannte Zeichen in Fotokoordinaten,
    [pedale] und [gabeln] wie von vomblatt_omr gemeldet, [texte] Rahmen gelesener, aber unbekannter Anweisungen.
    """
    H, W = blatt.ink.shape[:2]
    a, c = np.array(blatt.map((0.0, 0.0))), np.array(blatt.map((float(W), float(H))))
    um = lambda rs: [((l - a[0]) / (c[0] - a[0]) * W, (t - a[1]) / (c[1] - a[1]) * H, (r - a[0]) / (c[0] - a[0]) * W, (b - a[1]) / (c[1] - a[1]) * H) for l, t, r, b in rs]
    kasten = um(rahmen)
    y = lambda v: (v - a[1]) / (c[1] - a[1]) * H
    x = lambda v: (v - a[0]) / (c[0] - a[0]) * W
    kasten += [(x(p["x"]) - 1.5 * blatt.lsx, y(p["y"]) - 2 * blatt.ls, x(p["x"]) + 1.5 * blatt.lsx, y(p["y"]) + 1.5 * blatt.ls) for p in pedale]
    kasten += [(x(g["x0"]), y(g["y"]) - 1.2 * blatt.ls, x(g["x1"]), y(g["y"]) + 1.2 * blatt.ls) for g in gabeln]
    maske, stuecke = suchen(blatt, kasten + getattr(blatt, "spiel", []), druck, um(texte))
    g = blatt.gray.astype(np.float32)
    alpha = np.zeros((H, W), np.uint8)
    for l, t, r, b, *_ in stuecke:
        m = maske[t:b, l:r] > 0
        q = g[t:b, l:r]
        dunkel, papier = float(np.percentile(q[m], 15)), float(np.percentile(g[max(0, t - 8):b + 8, max(0, l - 8):r + 8], 85))
        # weiche Kanten: auch die halbdunklen Punkte am Rand der Striche
        import cv2
        rand = cv2.dilate(m.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
        v = np.clip((papier - q) / max(1.0, papier - dunkel) * 1.15 - 0.1, 0, 1) * 255
        alpha[t:b, l:r] = np.maximum(alpha[t:b, l:r], np.where(rand, v, 0).astype(np.uint8))
    return alpha, len(stuecke)


def suchen(blatt, erklaert, druck, texte=()):
    """
    Unerklärte Druckstücke als Maske im Arbeitsbild, dazu ihre Kästen. [erklaert]: Rahmen (Arbeitsbild) von gelesenem Text und erkannten
    Zeichen; [druck]: Ebenen der Segmentierung (Köpfe, Hälse, Schlüssel); [texte]: gelesene, aber unbekannte Anweisungen.
    """
    import cv2
    from vomblatt_eye import lesen

    bilder, masken = [], []
    ls, lsx = blatt.ls, blatt.lsx
    ink = blatt.ink; H, W = ink.shape[:2]
    frei = ink.copy()
    for l, t, r, b in list(erklaert) + list(texte):
        frei[max(0, int(t - 0.2 * ls)):int(b + 0.2 * ls) + 1, max(0, int(l - 0.25 * lsx)):int(r + 0.25 * lsx) + 1] = 0
    # Ragt ein Rahmen (Textzeile) nur in ein Zeichen hinein, bleibt es ganz
    n, lab = cv2.connectedComponents(cv2.dilate(ink, np.ones((3, 3), np.uint8)), connectivity=8)
    voll, rest = (np.bincount(lab[q > 0], minlength=n) for q in (ink, frei))
    ganz = (rest < voll) & (rest > 0.3 * voll); ganz[0] = False
    frei = np.where(ganz[lab], ink, frei)
    # was an Köpfen, Hälsen, Balken hängt, ist Notensatz
    n, lab, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
    fest = np.zeros(n, bool)
    for e in druck:
        e = np.asarray(e)[:H, :W] > 0
        fest[np.unique(lab[:e.shape[0], :e.shape[1]][e])] = True
    gross = (st[:, 2] > 12 * lsx) | (st[:, 3] > 7 * ls)
    fest |= gross; fest[0] = True
    # Kästchen um einen gelesenen Buchstaben (Formteil): das zeichnet die App selbst
    for i in np.flatnonzero(~fest & (st[:, 2] < 5 * lsx) & (st[:, 2] > 1.2 * lsx) & (st[:, 3] < 4 * ls) & (st[:, 3] > 1.2 * ls)):
        l, t, w, h = st[i, :4]
        if any(l - 1 <= q[0] and q[2] <= l + w + 1 and t - 1 <= q[1] and q[3] <= t + h + 1 and (q[2] - q[0]) < 0.9 * w and (q[3] - q[1]) < 0.95 * h for q in erklaert):
            fest[i] = True
    frei[fest[lab]] = 0
    maske = np.zeros_like(ink); kaesten = []
    # Druckerschwärze dieser Seite: die Notenköpfe
    kopf = np.asarray(druck[0])[:H, :W] > 0
    schwarz = float(np.median(blatt.gray[:kopf.shape[0], :kopf.shape[1]][kopf])) if kopf.any() else 60.0
    hell = float(np.percentile(blatt.gray[::7, ::7], 70))
    for ri in range(len(blatt.rows)):
        for k in range(len(blatt.rows[ri]) + 1):
            s = _streifen(blatt, ri, k)
            if s is None:
                continue
            m, x0, y0 = s
            sub = cv2.bitwise_and(frei[y0:y0 + m.shape[0], x0:x0 + m.shape[1]], m)
            g = cv2.dilate(sub, np.ones((max(1, int(0.35 * ls)) | 1, max(1, int(0.6 * lsx)) | 1), np.uint8))
            c, la, q, _ = cv2.connectedComponentsWithStats(g, connectivity=8)
            for i in range(1, c):
                x, y, w, h, _a = q[i]
                teil = ((la[y:y + h, x:x + w] == i) & (sub[y:y + h, x:x + w] > 0))
                yy, xx = np.nonzero(teil)
                if len(xx) < 0.25 * ls * lsx:
                    continue
                l, r, t, b = xx.min() + x + x0, xx.max() + x + x0 + 1, yy.min() + y + y0, yy.max() + y + y0 + 1
                bw, bh = (r - l) / lsx, (b - t) / ls
                if not (max(bw, bh) >= 1.5 and min(bw, bh) >= 0.8 and bw <= 14 and bh <= 6.5):
                    continue
                # zwischen zwei Zeilen: Das Stück gehört zur näheren, und nur dicht an den Noten steht ein Zeichen
                zeile = blatt.rows[ri]; mx, my = (l + r) / 2, (t + b) / 2
                if k == 0:
                    if zeile[0].y(mx, 0) - b > 5 * ls or ri and my - blatt.rows[ri - 1][-1].y(mx, 4) < zeile[0].y(mx, 0) - my:
                        continue
                elif k == len(zeile):
                    if t - zeile[-1].y(mx, 4) > 5 * ls or ri + 1 < len(blatt.rows) and blatt.rows[ri + 1][0].y(mx, 0) - my <= my - zeile[-1].y(mx, 4):
                        continue
                # Bogenstücke und Linien: überall nur ein dünner Strich übereinander
                spalten = teil[:, xx.min():xx.max() + 1]
                striche = (np.diff(np.pad(spalten.astype(np.int8), ((1, 0), (0, 0))), axis=0) == 1).sum(0)
                if bw >= 2 and (striche <= 1).mean() >= 0.8 and float(np.percentile(spalten.sum(0), 85)) <= 0.55 * ls:
                    continue
                # Bleistift und Papierrauschen sind heller als die Noten
                tinte = blatt.gray[t:b, l:r][teil[yy.min():yy.max() + 1, xx.min():xx.max() + 1]]
                if float(np.percentile(tinte, 8)) > schwarz + 0.6 * (hell - schwarz):
                    continue
                p = blatt.patch((l, t, r, b))
                if p is None:
                    continue
                bilder.append(p); masken.append((l, t, r, b, teil[yy.min():yy.max() + 1, xx.min():xx.max() + 1]))
                kaesten.append((int(l), int(t), int(r), int(b), ri, k))
    out = []
    for l, t, r, b in texte:
        l, t, r, b = int(max(0, l - 0.2 * lsx)), int(max(0, t - 0.15 * ls)), int(min(W, r + 0.2 * lsx)), int(min(H, b + 0.15 * ls))
        teil = (ink[t:b, l:r] > 0) & ~fest[lab[t:b, l:r]]
        # Handschrift ist heller als der Druck
        if teil.sum() > 0.5 * ls * lsx and float(np.percentile(blatt.gray[t:b, l:r][teil], 25)) <= schwarz + 0.4 * (hell - schwarz):
            maske[t:b, l:r][teil] = 255
            out.append((l, t, r, b, -1, -1))
    for (art, p, _), (l, t, r, b, teil), k in zip(lesen("fremd", bilder), masken, kaesten):
        if art == "fremd" and p >= SICHER:
            maske[t:b, l:r][teil] = 255
            out.append(k)
    return maske, out
