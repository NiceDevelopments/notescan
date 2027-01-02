"""
Schlagzeug vom Foto. homr kennt den Schlagzeugschlüssel (zwei dicke Balken) nicht und rät einen anderen; dazu übersieht es Kreuzköpfe über einer
Trommel. Steht der Schlüssel eindeutig da, werden die Takte dieser Zeile aus dem Bild neu gelesen: alle Köpfe, ihre Hälse, Balken und Pausen.
Die Lage im System wird wie im Violinschlüssel geschrieben, welche Trommel das ist, sagt Drums.kt. Blätter ohne diesen Schlüssel bleiben unberührt.
"""
import copy
import sys

import numpy as np

MITTE = 34   # Stufe der Mittellinie im Violinschlüssel (B4)
ZEIGE = None  # nur zum Prüfen
VOLL = 3840  # Ticks einer Ganzen


def masse(blatt):
    """Schwärze je Bildpunkt: 0 = Papier der Umgebung, 1 = so dunkel wie die vollen Köpfe"""
    import cv2

    if getattr(blatt, "_masse", None) is None:
        # Papier der Umgebung: das Hellste in gut vier Linienabständen, auf einem Viertel der Größe gerechnet
        grau = blatt.gray.astype(np.float32)
        H, W = grau.shape[:2]
        klein = cv2.resize(blatt.gray, (max(1, W // 4), max(1, H // 4)), interpolation=cv2.INTER_AREA)
        k = max(5, int(1.2 * blatt.ls)) | 1
        papier = cv2.resize(cv2.blur(cv2.dilate(cv2.blur(klein, (3, 3)), np.ones((k, k), np.uint8)), (k, k)), (W, H), interpolation=cv2.INTER_LINEAR).astype(np.float32)
        kopf = np.asarray(blatt.koepfe) > 0
        tief = float(np.percentile((papier - grau)[kopf], 75)) if kopf.sum() > 50 else 150.0
        blatt._masse = np.clip((papier - grau) / max(25.0, tief) - 0.08, 0, 1)
    return blatt._masse


class _Satt:
    """das Blatt mit Schwarz und Weiß aus der Schwärze: Zwischen dicken Balken und auf unscharfen Fotos gehen dünne Hälse sonst verloren"""
    def __init__(self, blatt):
        self.ls, self.lsx, self.gray, self.koepfe, self.rows = blatt.ls, blatt.lsx, blatt.gray, blatt.koepfe, blatt.rows
        import cv2

        m = masse(blatt)
        # ein Hals ist auch verwaschen dunkler als das, was links und rechts daneben liegt – und zwar über eine längere Strecke
        d = max(2, int(round(0.42 * self.lsx)))
        links, rechts = np.zeros_like(m), np.zeros_like(m)
        links[:, d:], rechts[:, :-d] = m[:, :-d], m[:, d:]
        grat = cv2.blur(np.minimum(m - links, m - rechts), (1, max(3, int(1.1 * self.ls)) | 1))
        self.ink = (((m > 0.22) | (grat > 0.07) & (m > 0.1)) * 255).astype(np.uint8)


class _Feld:
    """so viel von Feld, wie vomblatt_hals braucht"""
    def __init__(self, blatt):
        if getattr(blatt, "_satt", None) is None:
            blatt._satt = _Satt(blatt)
        self.blatt = blatt._satt


def _schluessel(blatt, sy):
    """
    Stehen am Zeilenanfang zwei dicke senkrechte Balken von der zweiten bis zur vierten Linie – und nichts anderes? Gemessen am Verlauf der
    Schwärze: zwei gleich dunkle Gipfel im Abstand von etwa einem Linienabstand, ein Tal dazwischen, ringsum Papier.
    """
    ls, lsx, schwarz = blatt.ls, blatt.lsx, masse(blatt)
    W = schwarz.shape[1]
    a, e = int(max(0, sy.xs[0] - 1.5 * lsx)), int(min(W, sy.xs[0] + 6 * lsx))
    mitte, tief, rand = [], [], []
    for x in range(a, e):
        # am Zeilenanfang ist manchmal eine einzelne Linie falsch gemessen: Es gilt die Lage, die zu den meisten passt
        linien = [float(sy.y(x, i)) for i in range(5)]
        g = (linien[4] - linien[0]) / 4
        c = float(np.median([y - (i - 2) * g for i, y in enumerate(linien)]))
        o, u = c - g, c + g
        innen = schwarz[int(o + 0.2 * ls):int(u - 0.2 * ls) + 1, x]
        mitte.append(float(innen.mean()) if innen.size else 0.0)
        tief.append(float(innen.min()) if innen.size else 0.0)
        # ein Taktstrich läuft über alle Linien, der Schlüsselbalken nicht
        aussen = [schwarz[max(0, int(y0)):max(1, int(y1) + 1), x] for y0, y1 in ((o - 0.72 * ls, o - 0.45 * ls), (u + 0.45 * ls, u + 0.72 * ls))]
        rand.append(max(float(v.mean()) if v.size else 1.0 for v in aussen))
    m = np.array(mitte)
    k = np.flatnonzero(np.diff(np.concatenate([[0], (m > 0.45).astype(np.int8), [0]])))
    lauf = [(int(p), int(q)) for p, q in zip(k[::2], k[1::2])]
    # scharf gedruckt sind es zwei Läufe, unscharf einer mit einem Tal in der Mitte
    for p, q in lauf + [(p, r) for (p, q), (z, r) in zip(lauf, lauf[1:]) if z - q < 0.9 * lsx]:
        if not 1.0 * lsx < q - p < 2.7 * lsx:
            continue
        teil = m[p:q]
        h = (q - p) // 2
        def gipfel(v):   # Mitte des Balkens: Scharf gedruckt ist er überall gleich dunkel
            return int(round(float(np.flatnonzero(v >= v.max() - 0.03).mean())))
        i, j = p + gipfel(teil[:h]), p + h + gipfel(teil[h:])
        tal = float(m[i:j + 1].min())
        if not 0.55 * lsx < j - i < 1.6 * lsx or min(m[i], m[j]) < 0.8 or min(tief[i], tief[j]) < 0.6 or tal > min(m[i], m[j]) - 0.08:
            continue
        t = i + int(m[i:j + 1].argmin())
        if abs((t - p) - (q - t)) > 0.5 * lsx or max(rand[i], rand[j]) > 0.4:   # beide Balken gleich breit, darüber und darunter nichts
            continue
        neben = [m[z] for z in list(range(max(0, int(p - 0.7 * lsx)), max(0, int(p - 0.35 * lsx)))) + list(range(int(q + 0.35 * lsx), min(len(m), int(q + 0.7 * lsx))))]
        if not neben or float(np.mean(neben)) < 0.4:
            return a + float(q)
    return None


def systeme(blatt):
    """{id(System): x hinter dem Schlüssel} der Schlagzeugzeilen; fehlt der Schlüssel in einzelnen Zeilen, gilt er trotzdem"""
    out = {}
    from vomblatt_einlinie import gefunden, ist_eine

    if gefunden:         # eine einzige Linie: Schlagzeug, auch wenn der Schlüssel fehlt oder anders aussieht
        for r in blatt.rows:
            for s in r:
                x = float(s.xs[len(s.xs) // 2])
                if ist_eine(x, float(s.y(x, 2))):
                    out[id(s)] = _schluessel(blatt, s) or float(s.xs[0] + 3 * blatt.lsx)
        blatt.eine_linie = set(out)
        if out:
            return out
    if max((len(r) for r in blatt.rows), default=0) == 1:
        da = {id(r[0]): _schluessel(blatt, r[0]) for r in blatt.rows}
        if sum(v is not None for v in da.values()) * 2 >= len(da):
            for r in blatt.rows:
                out[id(r[0])] = da[id(r[0])] or float(r[0].xs[0] + 3 * blatt.lsx)
        return out
    for r in blatt.rows:
        for s in r:
            x = _schluessel(blatt, s)
            if x is not None:
                out[id(s)] = x
    return out


def _ansehen(b, stellen):
    """[(x, y, System)] → je Stelle (Art, Sicherheit) laut Netz „kopf“, gemittelt über fünf leicht verschobene Ausschnitte"""
    from vomblatt_eye import lesen, vor_patch

    bilder, wer = [], []
    for n, (x, y, sy) in enumerate(stellen):
        g = sy.gap(x)
        for dx, dy in ((0, 0), (0.12, 0), (-0.12, 0), (0, 0.12), (0, -0.12)):
            q = vor_patch(b.gray, x + dx * b.lsx, y + dy * g, b.lsx, g)
            if q is not None:
                bilder.append(q); wer.append(n)
    summe = [{} for _ in stellen]
    zahl = [0] * len(stellen)
    for n, (_, _, pr) in zip(wer, lesen("kopf", bilder)):
        zahl[n] += 1
        for k, v in pr.items():
            summe[n][k] = summe[n].get(k, 0.0) + v
    return [max(((k, v / z) for k, v in q.items()), key=lambda e: e[1]) if z else ("nichts", 1.0) for q, z in zip(summe, zahl)]


def kreuze(blatt, ohne, systeme_):
    """
    [(Art, x, y, Güte, System)]: Köpfe samt Hals, vor allem Kreuz- und andere Sonderköpfe. Am Kreuz einer Hi-Hat läuft oft der Hals der Trommel darunter vorbei, deshalb gehört er mit
    in die Vorlage. Die Vorlagen schlagen nur Stellen vor, das Netz „kopf“ entscheidet. [ohne] = Bild ohne Notenlinien.
    """
    import cv2
    from vomblatt_fein import Lage
    from vomblatt_hals import haelse

    ls, lsx = blatt.ls, blatt.lsx
    H, W = ohne.shape[:2]
    bild = cv2.GaussianBlur(ohne, (3, 3), 0)
    roh = cv2.GaussianBlur(blatt.ink, (3, 3), 0)
    f = 4
    w, h = int(round(1.7 * lsx)), int(round(1.6 * ls))
    vorlagen = []
    for bw in (0.8, 1.0):
        for hals in ("", "rauf", "durch", "runter"):
            v = np.zeros((h * f, w * f), np.uint8)
            mx, my, rx, ry, s = w * f / 2, h * f / 2, bw * lsx * f / 2, 0.45 * ls * f, max(1, int(0.14 * ls * f))
            x0, x1, y0, y1 = int(mx - rx), int(mx + rx), int(my - ry), int(my + ry)
            cv2.line(v, (x0, y1), (x1, y0), 255, s); cv2.line(v, (x0, y0), (x1, y1), 255, s)
            if hals in ("rauf", "durch"):
                cv2.line(v, (x1, 0), (x1, h * f if hals == "durch" else y0), 255, s)
            if hals == "runter":
                cv2.line(v, (x0, y1), (x0, h * f), 255, s)
            vorlagen.append(cv2.GaussianBlur(cv2.resize(v, (w, h), interpolation=cv2.INTER_AREA), (3, 3), 0))
    feld, schwarz = _Feld(blatt), masse(blatt)
    out = []
    for sy in systeme_:
        a, b = int(max(0, sy.xs[0] + 3 * lsx)), int(min(W, sy.xs[-1]))
        t, u = int(max(0, sy.lines[0].min() - 4 * ls)), int(min(H, sy.lines[4].max() + 4 * ls))
        if b - a <= w or u - t <= h:
            continue
        r = np.max([cv2.matchTemplate(q[t:u, a:b], v, cv2.TM_CCOEFF_NORMED) for v in vorlagen for q in (bild, roh)], axis=0)
        gross = cv2.dilate(r, np.ones((max(3, int(1.2 * ls)) | 1, max(3, int(1.2 * lsx)) | 1), np.uint8))
        stellen = []
        for y, x in np.argwhere((r >= 0.5) & (r == gross)):
            cx, cy = float(a + x + w / 2), float(t + y + h / 2)
            st = 2 * (sy.y(cx, 2) - cy) / sy.gap(cx)
            if abs(st - round(st)) < 0.45 and haelse(feld, Lage(sy, cx, cy, True, int(round(st))), masse=schwarz):
                stellen.append((cx, cy, sy))
        for (cx, cy, _), (art, p) in zip(stellen, _ansehen(blatt, stellen)):
            if ZEIGE:
                ZEIGE(cx, cy, art, p)
            if art != "nichts" and p >= 0.5:
                out.append((art, cx, cy, p, sy))
    return out


def _koepfe(feld, sy, ab):
    """[(x, y, Art, hohl, klein)] aller Köpfe am System; Art „x“, „circle-x“, „diamond“, „triangle“ oder None"""
    import cv2
    from vomblatt_fein import Lage
    from vomblatt_hals import haelse

    b = feld.blatt
    ls, lsx = b.ls, b.lsx
    if not hasattr(feld, "alle_koepfe"):
        ebene = (np.asarray(b.koepfe) > 0).astype(np.uint8)
        feld.alle_koepfe = cv2.connectedComponentsWithStats(ebene, connectivity=8)
    n, lab, st, mi = feld.alle_koepfe
    andere = [q for row in b.rows for q in row if q is not sy]
    out = []

    def gehoert(x, y):
        weg = max(sy.y(x, 0) - y, y - sy.y(x, 4), 0)
        return x > ab and weg < 4.5 * ls and all(max(q.y(x, 0) - y, y - q.y(x, 4), 0) >= weg for q in andere)
    for i in range(1, n):
        l, t, w, h, fl = (int(v) for v in st[i])
        if w < 0.5 * lsx or h < 0.4 * ls or w > 12 * lsx or fl < 0.2 * ls * lsx:
            continue
        neben = max(1, int(round(w / (1.45 * lsx)))) if w > 1.9 * lsx else 1   # auf unscharfen Fotos laufen benachbarte Köpfe zusammen
        for z in range(neben):
            if neben > 1:
                c0, c1 = l + z * w // neben, l + (z + 1) * w // neben
                yy, xx = np.nonzero(lab[t:t + h, c0:c1] == i)
                if len(yy) < 0.2 * ls * lsx:
                    continue
                u, hh, mx, my = t + int(yy.min()), int(yy.max() - yy.min()) + 1, c0 + float(xx.mean()), t + float(yy.mean())
            else:
                u, hh, mx, my = t, h, float(mi[i][0]), float(mi[i][1])
            teile = max(1, int(round(hh / ls - 0.15)))
            for k in range(teile):
                y = u + (k + 0.5) * hh / teile if teile > 1 else my
                if gehoert(mx, y):
                    klein = teile == 1 and neben == 1 and w < 0.85 * lsx and h < 0.8 * ls
                    out.append([mx, y, None, False, klein])
    arten = _ansehen(b, [(q[0], q[1], sy) for q in out])
    for q, (art, p) in zip(list(out), arten):
        if art == "nichts" and p > 0.9 and not haelse(_Feld(b), Lage(sy, q[0], q[1], True, 0), masse=masse(b)):
            out.remove(q)
        elif art == "hohl":
            q[3] = p > 0.5
        elif art not in ("voll", "nichts") and p > 0.6:
            q[2] = art
    for art, x, y, _, wo in getattr(feld, "schlagkoepfe", ()):
        if wo is sy and gehoert(x, y) and art != "slash":
            nah = [q for q in out if abs(q[0] - x) < 0.7 * lsx and abs(q[1] - y) < 0.6 * ls]
            if art in ("voll", "hohl"):
                if not nah:   # die Segmentierung hat diesen Kopf übersehen
                    out.append([x, y, None, art == "hohl", False])
                continue
            for q in nah:
                out.remove(q)
            out.append([x, y, art, False, False, min((q[1] for q in nah), key=lambda v: abs(v - y), default=y)] + ([] if nah else [True]))
    return _hohle_dreiecke(b, sy, ab, _kreis_kreuze(b, sy, _ohne_fahnen(b, sy, out)))


def _ohne_fahnen(b, sy, koepfe):
    """Ein Kreuz, das die Segmentierung nicht kennt, dicht rechts über einem anderen Kopf ist dessen Fähnchen"""
    def fahne(k):
        return len(k) > 6 and any(q is not k and 0.4 * b.lsx < k[0] - q[0] < 1.1 * b.lsx and 1.2 * b.ls < q[1] - k[1] < 4 * b.ls for q in koepfe)

    def schrift(k):
        """weit über oder unter dem System, aber ohne Hilfslinie: ein Buchstabe"""
        stufe = 2 * (sy.y(k[0], 2) - k[1]) / sy.gap(k[0])
        if k[2] is None or abs(stufe) < 7.6:
            return False
        m, y = masse(b), sy.y(k[0], 2) - np.sign(stufe) * 3 * sy.gap(k[0])
        streifen = m[max(0, int(y - 0.2 * b.ls)):int(y + 0.2 * b.ls) + 2, max(0, int(k[0] - 0.7 * b.lsx)):int(k[0] + 0.7 * b.lsx) + 1]
        return streifen.size > 0 and float((streifen > 0.15).mean(axis=1).max()) < 0.75
    return [k for k in koepfe if not fahne(k) and not schrift(k)]


def _kreis_kreuze(b, sy, koepfe):
    """Ein großes eingekreistes Kreuz zerfällt in zwei Sonderköpfe übereinander: Sieht das Netz dazwischen den Kreis, ist es einer"""
    for o in sorted((k for k in koepfe if k[2]), key=lambda k: k[1]):
        u = next((k for k in koepfe if k is not o and k[2] and abs(k[0] - o[0]) < 0.35 * b.lsx and 0.7 * b.ls < k[1] - o[1] < 1.3 * b.ls), None)
        if u is None or not any(k is o for k in koepfe):
            continue
        x, y = (o[0] + u[0]) / 2, (o[1] + u[1]) / 2
        nah = [(x + dx * b.lsx, y + dy * b.ls, sy) for dx in (-0.25, 0, 0.25) for dy in (-0.2, 0, 0.2)]
        stufe = 2 * (sy.y(x, 2) - y) / sy.gap(x)
        # dieselbe Stelle im System, an der die Seite sonst eingekreiste Kreuze hat
        bekannt = sum(k[2] == "circle-x" and abs(2 * (sy.y(k[0], 2) - k[1]) / sy.gap(k[0]) - stufe) < 0.6 for k in koepfe)
        if bekannt and o[2] == u[2] == "diamond" or any(art == "circle-x" and p > 0.8 for art, p in (_ansehen(b, [n])[0] for n in nah)) or _im_kreis(b, x, y):
            koepfe = [k for k in koepfe if k is not o and k is not u] + [[x, y, "circle-x", False, False, y]]
    return koepfe


def _im_kreis(b, x, y):
    """Liegt um die Stelle ringsum ein dünner Kreis und in der Mitte eine Kreuzung?"""
    m = masse(b)
    H, W = m.shape
    w = np.linspace(0, 2 * np.pi, 48, endpoint=False)

    def ring(r):
        yy, xx = np.rint(y + r * b.ls * np.sin(w)).astype(int), np.rint(x + r * b.lsx * np.cos(w)).astype(int)
        return m[np.clip(yy, 0, H - 1), np.clip(xx, 0, W - 1)]
    rund = max(float((np.maximum(ring(r), ring(r + 0.07)) > 0.25).mean()) for r in (0.6, 0.67, 0.74, 0.81))
    mitte = m[max(0, int(y) - 1):int(y) + 2, max(0, int(x) - 1):int(x) + 2]
    return rund > 0.9 and mitte.size > 0 and float(mitte.max()) > 0.35 and float((ring(0.42) > 0.25).mean()) < 0.6


def _hohle_dreiecke(b, sy, ab, koepfe):
    """
    Triangel-Halbe (hohles Dreieck, meist mit Tremolo): Weder Segmentierung noch Netz kennen sie. Steht in der Zeile schon ein gefülltes, wird auf
    derselben Höhe nach seinem Umriss gesucht – Rand dunkel, innen leer.
    """
    import cv2

    voll = [k for k in koepfe if k[2] == "triangle"] or getattr(b, "_dreiecke", {}).get("koepfe", [])
    if not voll:
        return koepfe
    if not hasattr(b, "_dreiecke"):
        b._dreiecke = {}
    m, ls, lsx = masse(b), b.ls, b.lsx
    H, W = m.shape
    if any(k[2] == "triangle" for k in koepfe):   # Höhe im System und Umriss gelten auch für die übrigen Zeilen der Seite
        rx, ry = int(round(0.8 * lsx)), int(round(0.7 * ls))
        bilder = [m[int(k[1]) - ry:int(k[1]) + ry + 1, int(k[0]) - rx:int(k[0]) + rx + 1] for k in voll if ry < k[1] < H - ry - 1 and rx < k[0] < W - rx - 1]
        if not bilder:
            return koepfe
        form = (np.median(bilder, axis=0) > 0.5).astype(np.uint8)
        stufe = float(np.median([2 * (sy.y(k[0], 2) - k[1]) / sy.gap(k[0]) for k in voll]))
        b._dreiecke = {"koepfe": voll, "form": form, "stufe": stufe, "rx": rx, "ry": ry}
    d = b._dreiecke
    form, rx, ry = d["form"], d["rx"], d["ry"]
    # Hals (rechts) und Hilfslinie (Mitte) gehören nicht zum Dreieck
    kern = cv2.morphologyEx(form, cv2.MORPH_OPEN, np.ones((3, max(3, int(0.3 * lsx)) | 1), np.uint8))
    innen = cv2.erode(kern, np.ones((max(3, int(0.28 * ls)) | 1, max(3, int(0.28 * lsx)) | 1), np.uint8)) > 0
    rand = (kern > 0) & ~(cv2.erode(kern, np.ones((3, 3), np.uint8)) > 0)
    zeilen = np.flatnonzero(innen.any(axis=1))
    if innen.sum() < 4 or rand.sum() < 8:
        return koepfe
    linie = int(round(ry))
    for y in zeilen:   # die Hilfslinie läuft auch durch das hohle Dreieck
        if abs(y - linie) <= max(1, int(0.12 * ls)) + 1 and innen.sum() - innen[y].sum() >= 4:
            innen[y] = False
    funde = []
    for x in range(int(ab + rx), int(min(W - rx - 1, sy.xs[-1] - lsx))):
        y0 = sy.y(x, 2) - d["stufe"] * sy.gap(x) / 2
        for dy in range(-int(0.25 * ls), int(0.25 * ls) + 1):
            y = int(round(y0)) + dy
            if y - ry < 0 or y + ry >= H:
                continue
            q = m[y - ry:y + ry + 1, x - rx:x + rx + 1]
            aussen = float((q[rand] > 0.25).mean())
            if aussen > 0.7:
                g = aussen - float(q[innen].mean())
                if g > 0.55:
                    funde.append((g, x, y))
    neu = []
    for g, x, y in sorted(funde, reverse=True):
        # dicht daneben über dem Kopf stehen am Hals die Tremolostriche, die manchmal als Kopf gelten
        tremolo = [k for k in koepfe if k[2] != "triangle" and 0.3 * lsx < k[0] - x < 1.3 * lsx and 0.8 * ls < y - k[1] < 4 * ls]
        if all(abs(x - k[0]) > 1.2 * lsx or any(k is q for q in tremolo) for k in koepfe + neu):
            koepfe = [k for k in koepfe if not any(k is q for q in tremolo)]
            neu.append([float(x), float(y), "triangle", True, False, float(y)])
    return koepfe + neu


def _spaltenkarte(voices, toene, row, feld):
    """
    Was in einer Partitur untereinander steht, erklingt zugleich: [(Länge, [(x, Zeit)])] der Takte aller übrigen Stimmen neben dieser Zeile, in Ticks.
    """
    from homr.music_xml_generator import GroupClock, group_into_chords, split_mixed_chords
    from vomblatt_fein import _ort, _takte_der_zeile

    out = []
    for z in toene:
        if not any(s is not None and s.row == row for s in z.systeme):
            continue
        seq = voices[z.vi]
        for gruppen, _ in _takte_der_zeile(seq, z.a, z.e):
            uhr, ende, orte = GroupClock(), 0, []
            for g in split_mixed_chords(group_into_chords([seq[i] for i in _mit_verbindung(seq, [i for q in gruppen for i in q])])):
                if not g.symbols or not g.symbols[0].rhythm.startswith(("note", "rest")) or g.symbols[0].rhythm.endswith("m") or "G" in g.symbols[0].rhythm:
                    continue
                uhr.wait_for_voices(g)
                t = uhr.time
                ende = max([ende] + [t + s.get_duration().fraction for s in uhr._timed(g)])
                xs = [x for s in g.symbols if s.rhythm.startswith("note") for x in [_ort(s, feld)] if x is not None]
                if xs:
                    orte.append((float(np.median(xs)), float(t * VOLL)))
                uhr.advance(g)
            if orte:
                out.append((float(ende * VOLL), orte))
    return out


def _karte_im_takt(karte, x0, x1, soll, lsx):
    """[(x, Zeit)] aufsteigend: nur Zeiten, über die sich die Stimmen einig sind"""
    je = {}
    stimmen = 0
    for laenge, orte in karte:
        if abs(laenge - soll) > 1 or sum(x0 < x < x1 for x, _ in orte) * 2 <= len(orte):
            continue
        stimmen += 1
        for x, t in orte:
            je.setdefault(t, []).append(x)
    if stimmen < 2:
        return []
    punkte = sorted((float(np.median(v)), t, len(v)) for t, v in je.items())
    while True:   # wo x und Zeit nicht zusammen wachsen, hat sich die kleinere Zahl der Stimmen geirrt
        i = next((i for i, (a, b) in enumerate(zip(punkte, punkte[1:])) if b[1] <= a[1] or b[0] - a[0] < 0.8 * lsx), None)
        if i is None:
            return [(x, t) for x, t, _ in punkte]
        del punkte[i if punkte[i][2] < punkte[i + 1][2] else i + 1]


def _zeit_in(karte, x, lsx):
    return next((t for z, t in karte if abs(z - x) < 0.65 * lsx), None)


def _passt(plan, karte, lsx):
    """Widerspricht die Einteilung dem, was die anderen Stimmen an denselben Stellen spielen?"""
    return all(z is None or abs(z - t) <= 1 for t, _, kk, _ in plan if kk for z in [_zeit_in(karte, float(np.mean([k["x"] for k in kk])), lsx)])


def _nach_karte(spalten, soll, karte, lsx):
    """Einteilung nach den Spalten der anderen Stimmen; die Lücken sind Pausen. None, wenn die gemessenen Notenwerte nicht dazu passen."""
    beide = any(len({r for k in sp for r in k["h"]}) == 2 for sp in spalten)
    plan = []
    for nr, r in enumerate(("auf", "ab") if beide else (None,)):
        folge = [q for q in _stimme(spalten, [], r) if q[2]]
        zeiten, jetzt = [], 0
        for x, w, _ in folge:
            t = _zeit_in(karte, x, lsx)
            if t is None:   # feinerer Rhythmus als in den anderen Stimmen: schließt an die vorige Note an
                if not zeiten or min(abs(z - x) for z, _ in karte) < 0.8 * lsx:
                    return None
                t = jetzt
            if t < (zeiten[-1] + 1 if zeiten else 0) or abs(t - round(t)) > 0.01:
                return None
            zeiten.append(int(round(t))); jetzt = int(round(t)) + _ticks(w)
        jetzt = 0
        for (x, w, kk), t, danach in zip(folge, zeiten, zeiten[1:] + [soll]):
            for v in _werte(t - jetzt) or ([] if t == jetzt else [None]):
                if v is None:
                    return None
                plan.append((jetzt, v, [], nr)); jetzt += _ticks(v)
            platz = danach - t
            if _ticks(w) > platz:   # länger gemessen, als Platz ist: ein Balken wurde übersehen
                v = _werte(platz)
                if not v or len(v) > 1:
                    return None
                w = v[0]
            plan.append((t, w, kk, nr)); jetzt = t + _ticks(w)
        rest = _werte(soll - jetzt)
        if rest is None:
            return None
        for v in rest:
            plan.append((jetzt, v, [], nr)); jetzt += _ticks(v)
    return plan


def _haelse_erben(satt, koepfe, lsx):
    """Köpfe ohne gemessenen Hals zwischen zwei Noten, deren Balken über sie hinweg läuft, gehören zu dieser Gruppe"""
    from vomblatt_hals import spitze, verbunden

    folge = sorted(koepfe, key=lambda k: k["x"])
    fest = [k for k in folge if k["h"]]
    for k in folge:
        if k["h"]:
            continue
        for auf, r in ((True, "auf"), (False, "ab")):
            links = [q for q in fest if r in q["h"] and 0 < k["x"] - q["x"] < 7 * lsx]
            rechts = [q for q in fest if r in q["h"] and 0 < q["x"] - k["x"] < 7 * lsx]
            if links and rechts:
                a, b = links[-1], rechts[0]
                n = [q["h"][r] for q in (a, b) if q["h"][r]]
                if n and (verbunden(satt, spitze(satt, a["l"], auf), spitze(satt, b["l"], auf))):
                    k["h"] = {r: min(n)}
                    break


def _punkt(b, ohne, x, y):
    """Verlängerungspunkt rechts neben dem Kopf"""
    import cv2

    ink, l0, t0 = ohne(b, x + 0.65 * b.lsx, y - 0.95 * b.ls, x + 1.9 * b.lsx, y + 0.75 * b.ls)
    if ink is None:
        return False
    n, _, st, _ = cv2.connectedComponentsWithStats((ink > 0).astype(np.uint8), connectivity=8)
    H, W = ink.shape[:2]
    return any(0.2 * b.lsx < s[2] < 0.65 * b.lsx and 0.2 * b.ls < s[3] < 0.65 * b.ls and s[4] > 0.6 * s[2] * s[3] and s[0] > 0 and s[1] > 0 and s[0] + s[2] < W and s[1] + s[3] < H
               for s in st[1:n])


def _ticks(w):
    d = VOLL // int(w.rstrip("."))
    return d * 3 // 2 if w.endswith(".") else d


def _werte(t):
    """Dauer als Folge von Notenwerten, größter zuerst"""
    out = []
    for w in ("1", "2.", "2", "4.", "4", "8.", "8", "16.", "16", "32"):
        while t >= _ticks(w):
            out.append(w); t -= _ticks(w)
    return out if t == 0 else None


def _spalten(koepfe, lsx):
    out = []
    for k in sorted(koepfe, key=lambda q: q["x"]):
        if out and k["x"] - np.mean([q["x"] for q in out[-1]]) < 0.8 * lsx:
            out[-1].append(k)
        else:
            out.append([k])
    return out


def _stimme(spalten, pausen, richtung):
    """[(x, Notenwert, Köpfe)] der Reihe nach; ohne Köpfe eine Pause"""
    out = []
    for sp in spalten:
        kk = [k for k in sp if richtung is None or richtung in k["h"] or not k["h"]]
        eigene = [k for k in kk if k["h"]] or kk
        if not kk or richtung is not None and not any(k["h"] for k in kk):
            continue
        zahl = [n for k in eigene for r, n in k["h"].items() if n is not None and (richtung is None or r == richtung)]
        n = max(set(zahl), key=lambda v: (zahl.count(v), v)) if zahl else 0
        hohl = n == 0 and any(k["hohl"] for k in kk)
        w = str(4 << min(n, 4)) if n else ("2" if any(k["h"] or k.get("halbe") for k in kk) else "1") if hohl else "4"
        out.append([float(np.mean([k["x"] for k in kk])), w + ("." if any(k["punkt"] for k in kk) else ""), kk])
    for x, _, w, wo in pausen:
        if richtung is None or wo in (None, richtung):
            out.append([x, w, []])
    return sorted(out, key=lambda q: q[0])


def _zeiten(stimme):
    t, out = 0, []
    for x, w, kk in stimme:
        out.append((t, w, kk, x)); t += _ticks(w)
    return out, t


def _einteilen(spalten, pausen, soll, lsx):
    """[(Beginn, Wert, Köpfe, Stimme)] oder None"""
    richtungen = {r for sp in spalten for k in sp for r in k["h"]}
    beide = any(len({r for k in sp for r in k["h"]}) == 2 for sp in spalten)
    if not beide:
        plan, laenge = _zeiten(_stimme(spalten, pausen, None))
        if laenge == soll:
            return [(t, w, kk, 0) for t, w, kk, _ in plan]
    if len(richtungen) < 2:
        return None
    stimmen = {r: _stimme(spalten, pausen, r) for r in ("auf", "ab")}
    fertig = {r: _zeiten(s) for r, s in stimmen.items()}
    voll = {r: p for r, (p, l) in fertig.items() if l == soll}
    if len(voll) == 2:
        return [(t, w, kk, i) for i, r in enumerate(("auf", "ab")) for t, w, kk, _ in voll[r]]
    if not voll:   # Eine Stimme schweigt ohne Pausenzeichen: noch einmal ohne Pausen der anderen
        return None
    r, plan = next(iter(voll.items()))
    andere = "ab" if r == "auf" else "auf"
    zeit = [(x, t) for t, _, _, x in plan] + [(plan[-1][3] + 1e6, soll)]
    out, jetzt = [], 0
    folge = [q for q in stimmen[andere] if q[2]]
    for x, w, kk in folge:   # was untereinander steht, erklingt zugleich; dazwischen gilt, was der vorige Wert ergibt
        t = next((t for z, t in zeit if abs(z - x) < 0.9 * lsx), jetzt)
        if t < jetzt:
            return None
        if t > jetzt:
            luecke = _werte(t - jetzt)
            if luecke is None:
                return None
            for v in luecke:
                out.append((jetzt, v, [], 1)); jetzt += _ticks(v)
        out.append((t, w, kk, 1)); jetzt = t + _ticks(w)
    if jetzt > soll or _werte(soll - jetzt) is None:
        return None
    for v in _werte(soll - jetzt):
        out.append((jetzt, v, [], 1)); jetzt += _ticks(v)
    haupt = 0 if r == "auf" else 1
    return [(t, w, kk, haupt) for t, w, kk, _ in plan] + [(t, w, kk, 1 - haupt) for t, w, kk, _ in out]


def _berichtigt(spalten, pausen, soll, lsx, homr, x1):
    """Geht ein Takt nicht auf, war eine Messung falsch: der Reihe nach ohne Punkte, mit den Balken der Nachbarn, mit homrs Notenwerten, mit einer Pause in der Lücke"""
    def neu(f):
        return [[{**k, **f(k, i)} for k in sp] for i, sp in enumerate(spalten)]

    def ohne_punkt(k, i):
        return {"punkt": False}
    alle = [r for sp in spalten for k in sp for r in k["h"]]
    haupt = max(set(alle), key=alle.count) if alle else "auf"
    einzeln = {r for r in set(alle) if alle.count(r) == 1 and len(alle) > 4}
    fest = [(i, k["h"]) for i, sp in enumerate(spalten) for k in sp if k["h"]]

    def nachbar(k, i):
        h = {r: n for r, n in k["h"].items() if r not in einzeln}
        if not h and fest:
            nah = min(fest, key=lambda q: abs(q[0] - i))[1]
            h = dict(nah) if len(nah) == 1 else {haupt: nah.get(haupt, 0)}
        return {"punkt": False, "h": h}

    def von_homr(k, i):
        x = np.mean([q["x"] for q in spalten[i]])
        s = min((s for s in homr if abs(s.lage.x - x) < 0.9 * lsx), key=lambda s: abs(s.lage.x - x), default=None)
        w = s.rhythm[5:].rstrip(".") if s is not None else ""
        if not w.isdigit() or int(w) not in (1, 2, 4, 8, 16, 32):
            return {"punkt": False}
        n = max(0, int(w).bit_length() - 3)
        return {"punkt": s.rhythm.endswith("."), "hohl": int(w) < 4, "h": {haupt: n} if int(w) > 1 else {}}
    for f in (ohne_punkt, nachbar, von_homr):
        plan = _einteilen(neu(f), pausen, soll, lsx)
        if plan is not None:
            return plan
    viertel = neu(lambda k, i: {**nachbar(k, i), "hohl": False})
    if not pausen and all(n == 0 for sp in spalten for k in sp for n in k["h"].values()) and _zeiten(_stimme(viertel, [], None))[1] * 2 == soll and len(spalten) <= 3:
        return _einteilen(neu(lambda k, i: {**nachbar(k, i), "hohl": True, "art": None, "l": k["vorher"]}), pausen, soll, lsx)   # hohle Köpfe, im Foto zugelaufen
    # mehrere Pausen blieben ungelesen („Schlag, Pause, Schlag, Pause“): hinter jede Note ohne eigene Pause eine von ihrer Länge
    spalten_n = neu(nachbar)
    gezaehlt = [max((n for k in sp for n in k["h"].values() if n is not None), default=0) for sp in spalten_n]
    if gezaehlt and len(set(gezaehlt)) == 1 and gezaehlt[0] > 0:
        orte = [float(np.mean([k["x"] for k in sp])) for sp in spalten]
        dazu = [(x + 0.5 * (y - x), None, str(4 << min(gezaehlt[0], 3)), None) for x, y in zip(orte, orte[1:] + [x1])
                if y - x > 3 * lsx and not any(x < p[0] < y for p in pausen)]
        ohne_seite = [(x, y, w, None) for x, y, w, _ in pausen] + dazu
        if dazu:
            plan = _einteilen(spalten_n, ohne_seite, soll, lsx)
            if plan is not None:
                return plan
    # eine unscharfe Pause blieb ungelesen: dort, wo zwischen den Noten am meisten Platz bleibt
    xs = [float(np.mean([k["x"] for k in sp])) for sp in spalten]
    if len(xs) >= 2:
        weg = np.diff(xs + [x1])
        i = int(np.argmax(weg))
        rest = soll - _zeiten(_stimme(neu(nachbar), pausen, None))[1]
        werte = _werte(rest) if rest > 0 else None
        if werte and len(werte) == 1 and weg[i] > 1.5 * float(np.median(weg)):
            return _einteilen([[{**k, "h": {haupt: max(k["h"].values(), default=0)}} for k in sp] for sp in neu(nachbar)], pausen + [(xs[i] + weg[i] / 2, None, werte[0], None)], soll, lsx)
    return None


def _taktstriche(b, sy, bekannt, ab, koepfe):
    """bekannte Taktstriche der Zeile und solche, die im Bild genau von der obersten bis zur untersten Linie laufen, ohne dass ein Kopf daran hängt"""
    ls, lsx, schwarz, strich = b.ls, b.lsx, masse(b), _Feld(b).blatt.ink > 0
    H, W = schwarz.shape
    da = []
    weit = max(1, int(3 * lsx))
    for x in range(int(ab), int(min(W - 1, sy.xs[-1] - lsx))):
        o, u = sy.y(x, 0), sy.y(x, 4)
        # auf einem schrägen Foto steht der Strich senkrecht zu den Linien
        neigung = -(sy.y(min(x + weit, sy.xs[-1]), 2) - sy.y(max(x - weit, sy.xs[0]), 2)) / (2 * weit)

        def spur(y0, y1, karte):
            yy = np.arange(int(y0), int(y1) + 1)
            xx = np.rint(x + neigung * (yy - (o + u) / 2)).astype(int)
            gut = (yy >= 0) & (yy < H) & (xx >= 1) & (xx < W - 1)
            yy, xx = yy[gut], xx[gut]
            return np.maximum(np.maximum(karte[yy, xx - 1], karte[yy, xx]), karte[yy, xx + 1])
        q = spur(o, u, strich)
        if len(q) < 8 or q.mean() < 0.95:
            continue
        # darüber und darunter hört er auf (ein Hals nicht); verwaschene Enden sind blasser als der Strich selbst
        voll = float(np.median(spur(o, u, schwarz)))
        ueber = [spur(y0, y1, schwarz) for y0, y1 in ((o - 1.1 * ls, o - 0.55 * ls), (u + 0.55 * ls, u + 1.1 * ls))]
        if all(not v.size or v.mean() < max(0.12, 0.45 * voll) for v in ueber) and not any(abs(k["x"] - x) < 1.25 * lsx for k in koepfe):
            da.append(x)
    neu = []
    for x in da:
        if neu and x - neu[-1][-1] <= 2:
            neu[-1].append(x)
        else:
            neu.append([x])
    erster = min((k["x"] for k in koepfe), default=ab)   # davor stehen nur Schlüssel und Taktart
    out = [bekannt[0]] + [x for x in bekannt[1:] if x > ab and x > erster]
    for g in neu:
        x = float(np.mean(g))
        if x > erster and len(g) < 1.1 * lsx and all(abs(x - q) > 1.3 * lsx for q in out):
            out.append(x)
    return sorted(out)


def _nach_nachbarn(b, sy, xs, soll, koepfe):
    """
    Taktstriche einer Schlagzeugzeile dorthin, wo die anderen Stimmen ihre haben ([soll] = [(links, rechts)]): Der Hals vom Becken-Kreuz bis zur
    großen Trommel läuft über alle fünf Linien und sieht im Bild genauso aus wie ein Strich.
    """
    from vomblatt_fein import _senkrecht

    out, lsx = [xs[0]], b.lsx
    for l, r in soll:
        da = [x for x in xs[1:-1] if l + 0.3 * lsx < x < r - 0.2 * lsx]
        out.append(max(da, key=lambda x: (min((abs(k["x"] - x) for k in koepfe), default=9 * lsx) > lsx, _senkrecht(b, [sy], x))) if da else max((l + r) / 2, r - 1.5 * lsx))
    return out + [xs[-1]] if out == sorted(out) and out[-1] < xs[-1] else xs


def _uebliche_laenge(takte, lsx):
    """Taktlänge, wenn keine Taktart zu lesen ist: die häufigste Summe der gemessenen Notenwerte"""
    summen = []
    for spalten, pausen in takte:
        if spalten:
            zwei = any(len({r for k in sp for r in k["h"]}) == 2 for sp in spalten)
            summen += [_zeiten(_stimme(spalten, pausen, r))[1] for r in (("auf", "ab") if zwei else (None,))]
    gut = [l for l in summen if l >= VOLL // 4 and l % (VOLL // 8) == 0]
    return max(set(gut), key=lambda l: (gut.count(l), l == VOLL, l)) if gut else VOLL


def _auf_einer_linie(alt):
    from vomblatt_fein import _gruppen

    out = []
    for g in _gruppen(alt):
        s = alt[g[0]]
        if s.rhythm.startswith(("clef", "keySignature")):
            s = copy.copy(s)
            if s.rhythm.startswith("clef"):
                s.rhythm = "clef_G2"
                out.append(s)
            continue
        noten = [alt[i] for i in g if alt[i].rhythm.startswith("note")]
        if noten:                 # nie ein Akkord: auf der Linie sitzt immer nur ein Kopf
            s = noten[0]
            s.pitch, s.lift, s.schlag = "B4", "_", True
        out.append(s)
    return out


def _mit_verbindung(seq, gruppe):
    """Stellen einer Gruppe samt den „chord“-Zeichen dazwischen"""
    return range(min(gruppe), max(gruppe) + 1)


def lesen(voices, zeilen, feld, balken, geerbt=None):
    """Schlagzeugzeilen neu lesen; liefert, wie viele Takte"""
    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_fein import Lage, _ist_strich, _striche, _ton, nachbarstriche
    from vomblatt_hals import haelse
    from vomblatt_stimmen import _gedruckte_pausen, aufbauen
    from vomblatt_takt import EINHEIT, _ohne_linien
    from vomblatt_taktart import laenge

    b = feld.blatt
    if not getattr(feld, "schlag", None):
        return 0
    satt = _Feld(b)
    ls, lsx = b.ls, b.lsx
    striche = _striche(b, balken)
    takte = 0
    # vorher ansehen: Danach stimmen die Stellen in [zeilen] für die neu gelesenen Stimmen nicht mehr
    from collections import Counter
    from vomblatt_fein import _takte_der_zeile
    from vomblatt_omr import _bar_length
    toene = [z for z in zeilen if not any(s is not None and id(s) in feld.schlag for s in z.systeme)]
    karten = {row: _spaltenkarte(voices, toene, row, feld) for row in {s.row for z in zeilen for s in z.systeme if s is not None and id(s) in feld.schlag}}
    andere = {id(z): nachbarstriche(voices, toene + [z], feld, z) for z in zeilen if z.systeme[0] is not None and id(z.systeme[0]) in feld.schlag}
    # Fehlt der Schlagzeugzeile die Taktart, gilt, wie lang die Takte der übrigen Stimmen sind
    laengen = Counter(_bar_length([voices[z.vi][i] for g in gruppen for i in _mit_verbindung(voices[z.vi], g)]) for z in toene for gruppen, _ in _takte_der_zeile(voices[z.vi], z.a, z.e))
    haeufig = laengen.most_common(1)[0] if laengen else (0, 0)
    von_anderen = int(haeufig[0] * VOLL) if haeufig[1] >= 6 and haeufig[1] * 2 > sum(laengen.values()) else None
    for vi, seq in enumerate(voices):
        neu, ende, jetzt, offen = [], 0, None, []
        if geerbt:
            z, n = geerbt.split("/", 1)
            jetzt = int(z) * VOLL // int(n)
        for z in sorted((z for z in zeilen if z.vi == vi), key=lambda z: z.a):
            sy = z.systeme[0]
            alt = seq[z.a:z.e]
            neu += seq[ende:z.a]; ende = z.e
            if id(sy) not in feld.schlag or z.systeme[1] is not None:
                neu += alt
                continue
            if id(sy) in getattr(b, "eine_linie", ()):       # nur ein Instrument: homrs Notenwerte stimmen, Tonhöhe und Schlüssel gibt es nicht
                neu += _auf_einer_linie(alt)
                takte += 1
                continue
            ab = feld.schlag[id(sy)] + 0.3 * lsx
            for s in alt:
                s.schlag = True

            def wo(s):
                l = getattr(s, "lage", None)
                return l.x if l is not None else feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None
            zeit = [s for s in alt if s.rhythm.startswith("timeSignature")]
            kopf = [EncodedSymbol("clef_G2", position="upper")]
            alter_schluessel = next((s for s in alt if s.rhythm.startswith("clef")), None)
            if alter_schluessel is not None:
                kopf[0] = copy.copy(alter_schluessel); kopf[0].rhythm = "clef_G2"
            kopf[0].schlag = True
            if zeit and wo(zeit[0]) is not None and wo(zeit[0]) < sy.xs[0] + 9 * lsx:
                ab = max(ab, feld.schlag[id(sy)] + 2.2 * lsx)
            koepfe = []
            for x, y, art, hohl, klein, *vorher in _koepfe(feld, sy, ab):
                l, l0 = (Lage(sy, x, v, True, int(round(2 * (sy.y(x, 2) - v) / sy.gap(x)))) for v in (y, (vorher or [y])[0]))
                koepfe.append({"x": x, "l": l, "art": art, "hohl": hohl, "klein": klein, "vorher": l0, "h": haelse(satt, l, masse=masse(b), fahne=True), "punkt": False})
            _haelse_erben(satt, koepfe, lsx)
            for k in koepfe:
                k["punkt"] = not any(0 < q["x"] - k["x"] < 2 * lsx for q in koepfe) and _punkt(b, _ohne_linien, k["x"], k["l"].y)
            striche_alt = [s for s in alt if _ist_strich(s)]
            gelesen = [s for s in alt if s.rhythm.startswith("note") and getattr(s, "lage", None) is not None]
            xs = _taktstriche(b, sy, striche[sy.row], feld.schlag[id(sy)] + 2 * lsx, koepfe)   # der Schlüssel selbst sieht aus wie ein Doppelstrich
            nachbarn = andere.get(id(z))
            if nachbarn is not None and nachbarn[1] >= 2:
                xs = _nach_nachbarn(b, sy, xs, nachbarn[2], koepfe)
            grenzen = [(x, [s for s in striche_alt if wo(s) is not None and min(xs, key=lambda q: abs(q - wo(s))) == x and abs(wo(s) - x) < 2.5 * lsx]) for x in xs]
            neu += kopf
            for i, ((x0, s0), (x1, s1)) in enumerate(zip(grenzen, grenzen[1:])):
                if i == 0:
                    neu += [s for s in s0 if "epeatStart" in s.rhythm]
                for s in zeit:
                    if wo(s) is None and i == 0 or wo(s) is not None and (x0 - lsx <= wo(s) < x1 - lsx or i == 0 and wo(s) < x0):
                        neu.append(s)
                        q = laenge(s)
                        jetzt = int(q * VOLL) if q is not None else None
                drin = [k for k in koepfe if max(x0 + 0.3 * lsx, ab) < k["x"] < x1 - 0.2 * lsx]
                gross = [k for k in drin if not (k["klein"] and any(0 < q["x"] - k["x"] < 3 * lsx and not q["klein"] for q in drin))]
                klein = [k for k in drin if not any(k is q for q in gross)]
                pausen = [(x, y, art[1:], None) for x, y, art, g in _gedruckte_pausen(feld, sy, max(x0 + 0.5 * lsx, ab), x1 - 0.3 * lsx)
                          if g > 0.8 and art[1:].isdigit() and not any(abs(k["x"] - x) < 0.8 * lsx and abs(k["l"].y - y) < 1.2 * ls for k in gross)]
                for r in alt:   # Pausen, die homr gelesen hat und die Suche im Bild nicht fand
                    x = wo(r) if r.rhythm.startswith("rest_") else None
                    if x is not None and x0 < x < x1 and r.rhythm[5:].isdigit() and all(abs(q[0] - x) > 1.5 * lsx for q in pausen) and all(abs(k["x"] - x) > 1.0 * lsx for k in gross):
                        pausen.append((x, sy.y(x, 2), r.rhythm[5:], None))
                spalten = _spalten(gross, lsx)
                if len({r for k in gross for r in k["h"]}) == 2:
                    pausen = [(x, y, w, "auf" if y < sy.y(x, 2) - 0.8 * ls else "ab" if y > sy.y(x, 2) + 0.8 * ls else None) for x, y, w, _ in pausen]
                homr = [s for s in gelesen if x0 < s.lage.x < x1]
                muster = homr[0] if homr else EncodedSymbol("note_4", "B4", "_", "_", "_", "upper")

                def zeichen(k, w, stimme, homr=homr, muster=muster):
                    s = copy.copy(muster)
                    nah = [q for q in homr if abs(q.lage.x - k["x"]) < 0.8 * lsx]
                    s.rhythm, s.pitch, s.lift, s.slur, s._duration = "note_" + w, _ton(MITTE + k["l"].stufe), "_", "_", None
                    s.articulation = nah[0].articulation if nah else "_"
                    s.lage, s.position, s.kopfform, s.schlag, s.gesehen = k["l"], "upper2" if stimme else "upper", k["art"], True, True
                    s.image_coordinates = (k["l"].x * feld.sx + feld.ox, k["l"].y * feld.sy + feld.oy)
                    return s

                def pause(w, stimme, x=None, x0=x0, x1=x1, sy=sy):
                    s = EncodedSymbol("rest_" + w, "_", "_", "_", "_", "upper2" if stimme else "upper")
                    s.schlag = True
                    s.image_coordinates = ((x if x is not None else (x0 + x1) / 2) * feld.sx + feld.ox, sy.y(x0, 2) * feld.sy + feld.oy)
                    return s
                def bauen(jetzt, spalten=spalten, pausen=pausen, gross=gross, klein=klein, homr=homr, zeichen=zeichen, pause=pause, alt=alt, x0=x0, x1=x1, karte=karten.get(sy.row, []), nummer=takte + 1):
                    gruppen = None
                    spalten_hier = _karte_im_takt(karte, x0, x1, jetzt, lsx) if jetzt else []
                    if spalten_hier and spalten_hier[0][1] == 0:   # was deutlich vor der Eins steht, ist Schrift oder ein Lautstärkezeichen
                        gross = [k for k in gross if k["x"] > spalten_hier[0][0] - 1.1 * lsx]
                        spalten = _spalten(gross, lsx)
                    if not gross and not pausen:
                        gruppen = [[pause(w, 0)] for w in _werte(jetzt or VOLL) or ["1"]]
                    elif jetzt:
                        for k in gross:   # so kurze Takte fassen keine Ganze: Der Hals eines hohlen Kopfs ging im Tremolo unter
                            k["halbe"] = jetzt < VOLL
                        plan = _einteilen(spalten, pausen, jetzt, lsx)
                        if gross and spalten_hier and (plan is None or not _passt(plan, spalten_hier, lsx)):
                            plan = _nach_karte(spalten, jetzt, spalten_hier, lsx) or plan
                        plan = plan or _berichtigt(spalten, pausen, jetzt, lsx, homr, x1)
                        if plan is not None:
                            je = {}
                            for t, w, kk, stimme in plan:
                                je.setdefault(t, []).extend([zeichen(k, w, stimme) for k in kk] or [pause(w, stimme)])
                            gruppen = [je[t] for t in sorted(je)]
                            # Vorschläge (Flam): kleine Köpfe dicht vor ihrer Note
                            for k in klein:
                                ziel = next((g for g in gruppen if any(getattr(s, "lage", None) is not None and 0 < s.lage.x - k["x"] < 3 * lsx for s in g)), None)
                                if ziel is not None:
                                    gruppen.insert(next(i for i, g in enumerate(gruppen) if g is ziel), [zeichen(k, "8G", 0)])
                    if gruppen is None:   # Tolen, fehlende Pausen: die Stimmen über die billigste Zeiteinteilung suchen
                        gruppen = [[zeichen(k, _stimme([sp], [], None)[0][1], int("ab" in k["h"] and "auf" not in k["h"])) for k in sp] for sp in spalten]
                        for x, _, w, wo_ in pausen:
                            p = pause(w, int(wo_ == "ab"), x)
                            gruppen.insert(sum(g[0].image_coordinates[0] < p.image_coordinates[0] for g in gruppen), [p])
                        if jetzt:
                            q = aufbauen(gruppen, jetzt * EINHEIT // VOLL, feld, EINHEIT)
                            if q is not None:
                                gruppen = q[1]
                            else:
                                print(f"Schlagzeug: Takt {nummer} geht nicht auf", file=sys.stderr)
                    out = []
                    for g in gruppen:
                        for j, s in enumerate(g):
                            out += [EncodedSymbol("chord"), s] if j else [s]
                    return out
                offen.append((len(neu), jetzt, bauen, (spalten, pausen)))
                takte += 1
                neu += s1[:2] or [EncodedSymbol("barline")]
        if ende:
            ueblich = von_anderen or _uebliche_laenge([q[3] for q in offen], lsx) if any(q[1] is None for q in offen) else None
            for stelle, soll, bauen, _ in reversed(offen):
                neu[stelle:stelle] = bauen(soll or ueblich)
            seq[:] = neu + seq[ende:]
            feld.lagen = None
    return takte
