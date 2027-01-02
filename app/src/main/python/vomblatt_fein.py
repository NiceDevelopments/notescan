"""
Feinarbeit an homrs Ergebnis: Zeichen, die homr nicht kennt oder verwechselt, an genau der Note nachsehen, zu der sie gehören.

[koepfe] ordnet jeder gelesenen Note ihren Notenkopf im Arbeitsbild zu (homrs eigene Positionen sind nur ungefähr): die ganze Zeile
auf einmal, streng von links nach rechts; die Höhe folgt aus Tonhöhe, Schlüssel und Notenlinien. Damit weiß das Zeichen-Auge
(vomblatt_eye), wo es hinschauen muss. Ergebnisse stehen als Zusatzangaben an homrs Zeichen und kommen über [ergaenzen] ins MusicXML.
"""
import copy
import os
import sys
from fractions import Fraction

import numpy as np


def _note(s):
    return s.rhythm.startswith("note") and isinstance(s.pitch, str) and len(s.pitch) >= 2 and s.pitch[0] in "CDEFGAB"


def _stufe(pitch):
    return int(pitch[-1]) * 7 + "CDEFGAB".index(pitch[0])


def _hand(s):
    return 1 if "lower" in (s.position or "") else 0


def _gruppen(seq):
    """Zeichen, die gleichzeitig stehen (homrs „chord“ verbindet sie), als Listen von Stellen in [seq]"""
    out, dazu = [], False
    for i, s in enumerate(seq):
        if s.rhythm == "chord":
            dazu = True
        elif dazu and out:
            out[-1].append(i); dazu = False
        else:
            out.append([i])
    return out


class Lage:
    """Wo eine Note steht: System, Zeile der Seite, Kopfmitte x/y im Arbeitsbild; [sicher] = Kopf dort wirklich gesehen"""
    __slots__ = ("system", "x", "y", "sicher", "stufe")

    def __init__(self, system, x, y, sicher, stufe):
        self.system, self.x, self.y, self.sicher, self.stufe = system, x, y, sicher, stufe   # stufe = Abstand zur Mittellinie in halben Linienabständen, + nach oben


class Zeile:
    """eine Notenzeile einer Stimme: [a, e) in der Zeichenfolge, zugehörige Systeme (oben, unten), Gruppen"""
    def __init__(self, vi, a, e, systeme):
        self.vi, self.a, self.e, self.systeme = vi, a, e, systeme


class Feld:
    """Umrechnung Foto → Arbeitsbild und die geglättete Notenkopf-Ebene"""
    def __init__(self, blatt):
        import cv2

        self.blatt = blatt
        ox, oy = blatt.map((0.0, 0.0))
        self.ox, self.oy = ox, oy
        self.sx = (blatt.map((1000.0, 0.0))[0] - ox) / 1000.0
        self.sy = (blatt.map((0.0, 1000.0))[1] - oy) / 1000.0
        ls, lsx = blatt.ls, blatt.lsx
        k = (np.asarray(blatt.koepfe) > 0).astype(np.float32)
        self.dichte = cv2.blur(k, (max(3, int(0.8 * lsx)) | 1, max(3, int(0.6 * ls)) | 1))

    def arbeit(self, xy):
        return (xy[0] - self.ox) / self.sx, (xy[1] - self.oy) / self.sy


def zeilen(voices, feld):
    """Notenzeilen aller Stimmen mit ihren Systemen (nach der Höhe, die homr angibt – die ist auf etwa zwei Linienabstände genau)"""
    blatt, out = feld.blatt, []
    alle = [s for r in blatt.rows for s in r]
    if not alle:
        return out
    for vi, seq in enumerate(voices):
        a = 0
        enden = [i for i, s in enumerate(seq) if s.rhythm == "newline"] + [len(seq)]
        for e in enden:
            stimmen = {}
            for s in seq[a:e]:
                if not s.rhythm.startswith(("note", "rest", "clef")) or s.image_coordinates is None:
                    continue
                x, y = feld.arbeit(s.image_coordinates)
                sy = min(alle, key=lambda t: abs(t.y(x, 2) - y))
                k = (sy.row, sy.index - _hand(s))   # oberes System des Paars
                stimmen[k] = stimmen.get(k, 0) + 1
            if stimmen:
                ri, k = max(stimmen, key=stimmen.get)
                row = blatt.rows[ri]
                if 0 <= k < len(row):
                    zwei = any(_hand(s) for s in seq[a:e])
                    out.append(Zeile(vi, a, e, [row[k], row[k + 1] if zwei and k + 1 < len(row) else None]))
            a = e + 1
    return out


def endlos(voices, feld):
    """
    Auf sehr unscharfen Zeilen bleibt homrs Decoder manchmal hängen und schreibt dieselbe Note hundertfach. Steht am Zeilenende eine lange Kette
    gleicher Noten und hat die Zeile weit mehr Noten als das Bild Köpfe, fällt die Kette weg.
    """
    import cv2

    b = feld.blatt
    n, _, st, mi = cv2.connectedComponentsWithStats((np.asarray(b.koepfe) > 0).astype(np.uint8), connectivity=8)
    koepfe_ = [mi[i] for i in range(1, n) if st[i][2] > 0.5 * b.lsx and st[i][3] > 0.4 * b.ls]
    weg = 0
    for z in reversed(zeilen(voices, feld)):
        seq = voices[z.vi]
        gr = [[z.a + i for i in g] for g in _gruppen(seq[z.a:z.e])]
        noten = [g for g in gr if any(_note(seq[i]) for i in g)]
        if len(noten) < 30:
            continue
        da = sum(any(y is not None and y.y(x, 0) - 5 * b.ls < h < y.y(x, 4) + 5 * b.ls for y in z.systeme) for x, h in koepfe_)
        if len(noten) <= 1.5 * da + 8:
            continue

        def art(g):
            return tuple((seq[i].rhythm.split("_")[0], seq[i].pitch) for i in g)
        k = len(gr)
        while k and not any(_note(seq[i]) for i in gr[k - 1]):
            k -= 1
        letzte, a = art(gr[k - 1]), k - 1
        while a and (art(gr[a - 1]) == letzte or a > 1 and art(gr[a - 2]) == letzte):
            a -= 1
        if k - a < 20:
            continue
        a = min(a + 1, k)
        ab, bis = gr[a][0], gr[k - 1][-1] + 1
        while ab > z.a and seq[ab - 1].rhythm == "chord":
            ab -= 1
        weg += k - a
        del seq[ab:bis]
    return weg


SPRUNG = 0.6      # Mindestabstand zweier Anschläge in Linienabständen
FEHLT = -0.35     # so viel kostet es, eine Note nicht wiederzufinden


def kopfformen(blatt, dichte, schlag=(), koepfe_=None):
    """
    Kreuzköpfe (gedämpft, gesprochen) und Schrägköpfe (nur Rhythmus): (art, x, y, güte). Die Segmentierung hält sie nicht für Notenköpfe, deshalb
    fände [koepfe] sie nicht; gesucht wird die Form selbst, nur in den Systemen und einzelne Hilfslinien darüber und darunter.
    Schlagzeugsysteme ([schlag]) durchsucht vomblatt_schlag genauer (→ [koepfe_]).
    """
    import cv2

    ls, lsx = blatt.ls, blatt.lsx
    H, W = blatt.ink.shape[:2]
    ink = blatt.ink.copy()
    # Notenlinien heraus, wo sie nur Linie sind (dünn): sonst ähnelt jede Linie einem Querstrich
    dick = max(2, int(0.3 * ls))
    spalten = np.arange(W)
    for row in blatt.rows:
        for sy in row:
            a, b = int(max(0, sy.xs[0])), int(min(W, sy.xs[-1] + 1))
            for k in range(5):
                y = np.round([sy.y(x, k) for x in range(a, b, 8)]); yy = np.interp(np.arange(a, b), np.arange(a, b, 8), y).astype(int)
                r = dick
                cols = spalten[a:b]
                st = np.stack([ink[np.clip(yy + d, 0, H - 1), cols] > 0 for d in range(-r, r + 1)])
                duenn = ~(st[0] | st[-1]) & (st.sum(axis=0) <= dick + 1)
                for d in range(-r, r + 1):
                    ink[np.clip(yy[duenn] + d, 0, H - 1), cols[duenn]] = 0
    bild = cv2.GaussianBlur(ink, (3, 3), 0)
    out = []
    for art, bw, bh, dicke, schwelle in (("x", 0.95, 0.9, 0.14, 0.62), ("slash", 1.85, 1.95, 0.34, 0.72)):
        w, h = int(round((bw + 0.5) * lsx)), int(round((bh + 0.5) * ls))
        if w < 6 or h < 6:
            continue
        v = np.zeros((h * 4, w * 4), np.uint8)
        x0, x1, y0, y1 = int(0.25 * lsx * 4), int((0.25 + bw) * lsx * 4), int(0.25 * ls * 4), int((0.25 + bh) * ls * 4)
        s = max(1, int(dicke * ls * 4))
        cv2.line(v, (x0, y1), (x1, y0), 255, s)
        if art == "x":
            cv2.line(v, (x0, y0), (x1, y1), 255, s)
        v = cv2.GaussianBlur(cv2.resize(v, (w, h), interpolation=cv2.INTER_AREA), (3, 3), 0)
        for row in blatt.rows:
            for sy in row:
                a, b = int(max(0, sy.xs[0] + 3 * lsx)), int(min(W, sy.xs[-1]))
                t = int(max(0, sy.lines[0].min() - 4 * ls)); u = int(min(H, sy.lines[4].max() + 4 * ls))
                if b - a <= w or u - t <= h:
                    continue
                r = cv2.matchTemplate(bild[t:u, a:b], v, cv2.TM_CCOEFF_NORMED)
                gross = cv2.dilate(r, np.ones((max(3, int(ls)), max(3, int(lsx))), np.uint8))
                for y, x in np.argwhere((r >= schwelle) & (r == gross)):
                    cx, cy = a + x + w / 2, t + y + h / 2
                    if dichte[min(H - 1, int(cy)), min(W - 1, int(cx))] < 0.35:   # dort steht ein gewöhnlicher Notenkopf
                        out.append((art, float(cx), float(cy), float(r[y, x]), sy))
    if schlag:
        import vomblatt_schlag

        koepfe_ += vomblatt_schlag.kreuze(blatt, ink, [sy for row in blatt.rows for sy in row if id(sy) in schlag])
    # solche Köpfe stehen nie allein: mindestens drei gleiche in einem System, einzelne sind Zufall (Vorzeichen, Schlüssel, Bleistift)
    gut, kreuze = [], []
    for art in ("x", "slash"):
        je = {}
        for q in out:
            if q[0] == art and all(abs(q[1] - z[1]) > 0.5 * lsx or abs(q[2] - z[2]) > 0.5 * ls for z in je.get(id(q[4]), [])):
                je.setdefault(id(q[4]), []).append(q)
        for v in je.values():
            if len(v) < 3 or id(v[0][4]) in schlag:
                continue
            # dazwischen überwiegen gewöhnliche Köpfe: doch nur Zufallstreffer
            a, b = int(min(q[1] for q in v)), int(max(q[1] for q in v)) + 1
            sy = v[0][4]
            band = (dichte[int(max(0, sy.lines[0].min() - 2 * ls)):int(sy.lines[4].max() + 2 * ls), a:b] > 0.6).any(axis=0).astype(int)
            if int((np.diff(np.concatenate([[0], band, [0]])) == 1).sum()) <= len(v):
                gut += v
                if art == "x":
                    kreuze.append((sy, v))
    # Vereinzelte „Kreuze“ sind meist kleine ♯ oder Vorschlagsköpfe (Skrjabin S. 19: vier); erst eine Seite mit vielen hat wirklich Kreuzköpfe
    if sum(len(v) for _, v in kreuze) >= 8:
        for sy, v in kreuze:
            gut += _gestapelt(blatt, bild, dichte, sy, v)
    return gut + [q for q in koepfe_ or () if q[0] not in ("voll", "hohl")]


def _gestapelt(blatt, bild, dichte, sy, da):
    """
    Kreuze in Akkorden: Im Terzabstand ragen die Nachbarn ins Suchfenster von [kopfformen], dort fallen die meisten durch. In einem System mit
    sicheren Kreuzen ([da]) deshalb noch einmal mit einem Fenster ohne Rand, nur genau auf einer Stufe.
    """
    import cv2

    ls, lsx = blatt.ls, blatt.lsx
    H, W = bild.shape[:2]
    a, b = int(max(0, sy.xs[0] + 3 * lsx)), int(min(W, sy.xs[-1]))
    t, u = int(max(0, sy.lines[0].min() - 4 * ls)), int(min(H, sy.lines[4].max() + 4 * ls))
    # Vorlage aus den sicheren Kreuzen dieses Systems selbst: gleiche Schrift, gleiche Schärfe
    w, h = max(5, int(round(0.95 * lsx))), max(5, int(round(0.8 * ls)))
    # auf einer Linie sehen sie anders aus als im Zwischenraum (die Linie ist herausgenommen): je eine Vorlage
    lage = [int(round(2 * (sy.y(q[1], 2) - q[2]) / sy.gap(q[1]))) % 2 for q in da]
    r = None
    xs = np.arange(a, b - w + 1) + (w - 1) / 2; ys = np.arange(t, u - h + 1) + (h - 1) / 2
    mitte = np.interp(xs, sy.xs, sy.lines[2]); g = np.interp(xs, sy.xs, sy.lines[4] - sy.lines[0]) / 4
    stufen = 2 * (mitte[None] - ys[:, None]) / g[None]
    for art in (0, 1):
        teile = [cv2.getRectSubPix(bild, (w, h), (q[1], q[2])) for q, l in zip(da, lage) if l == art]
        if len(teile) < 2:
            continue
        s = cv2.matchTemplate(bild[t:u, a:b], np.median(np.stack(teile), axis=0).astype(np.uint8), cv2.TM_CCOEFF_NORMED)
        s = np.where(np.round(stufen) % 2 == art, s, -1).astype(np.float32)
        r = s if r is None else np.maximum(r, s)
    if r is None:
        return []
    gross = cv2.dilate(r, np.ones((max(3, int(0.8 * ls)) | 1, max(3, int(lsx)) | 1), np.uint8))
    neu = []
    for y, x in sorted(np.argwhere((r >= 0.65) & (r == gross)).tolist(), key=lambda q: -r[q[0], q[1]]):
        cx, cy = a + x + (w - 1) / 2, t + y + (h - 1) / 2
        # ein schwächerer Treffer zählt nur im Terz- bis Quintabstand genau über oder unter einem anderen Kreuz
        if r[y, x] < 0.72 and not any(abs(cx - q[1]) < 0.3 * lsx and 0.8 * ls < abs(cy - q[2]) < 2.3 * ls for q in da + neu):
            continue
        stufe = 2 * (sy.y(cx, 2) - cy) / sy.gap(cx)
        # die Segmentierung macht aus gestapelten Kreuzen gern einen Kopf: Ist die Form sehr klar, zählt sie mehr
        if abs(stufe - round(stufe)) > 0.36 or r[y, x] < 0.8 and dichte[min(H - 1, int(cy)), min(W - 1, int(cx))] >= 0.35:
            continue
        if any(abs(cx - q[1]) < 0.6 * lsx and abs(cy - q[2]) < 0.45 * ls for q in da):
            continue
        neu.append(("x", float(cx), float(cy), float(r[y, x]), sy))
    return neu


def koepfe(voices, feld):
    """setzt an jede Note [Lage] (Attribut „lage“); liefert die Zeilen"""
    import cv2

    from vomblatt_omr import _clef_center

    blatt = feld.blatt
    lsx, H, W = blatt.lsx, *blatt.gray.shape[:2]
    out = zeilen(voices, feld)
    import vomblatt_schlag

    feld.schlag = vomblatt_schlag.systeme(blatt)
    feld.schlagkoepfe = []
    feld.formen = kopfformen(blatt, feld.dichte, feld.schlag, feld.schlagkoepfe)
    for _, x, y, _, _ in feld.formen:   # damit die Zuordnung sie findet wie jeden anderen Kopf
        cv2.ellipse(feld.dichte, (int(round(x)), int(round(y))), (max(1, int(0.35 * lsx)), max(1, int(0.3 * blatt.ls))), 0, 0, 360, 1.0, -1)
    schritt = max(1, int(lsx / 5))
    for z in out:
        seq = voices[z.vi]
        x0 = int(max(0, z.systeme[0].xs[0] - lsx)); x1 = int(min(W - 1, z.systeme[0].xs[-1] + lsx))
        xs = np.arange(x0, x1 + 1)
        if len(xs) < 20:
            continue
        mitte = [None, None]
        # Schlüssel, der beim Beginn der Zeile gilt (steht dort oder früher)
        for s in seq[:z.a]:
            if s.rhythm.startswith("clef"):
                mitte[_hand(s)] = _clef_center(s.rhythm)
        profile = {}

        def profil(system, stufe):
            k = (system.index, stufe)
            if k not in profile:
                y = np.interp(xs, system.xs, system.lines[2])
                g = np.interp(xs, system.xs, system.lines[4] - system.lines[0]) / 4
                yy = np.clip(np.round(y - stufe * g / 2).astype(int), 0, H - 1)
                roh = feld.dichte[yy, xs]
                n = max(3, int(1.3 * lsx)) | 1
                profile[k] = (roh, cv2.dilate(roh[None], np.ones((1, n), np.uint8))[0])
            return profile[k]

        ereignisse = []
        for g in _gruppen(seq[z.a:z.e]):
            noten = []
            for i in g:
                s = seq[z.a + i]
                if s.rhythm.startswith("clef"):
                    mitte[_hand(s)] = _clef_center(s.rhythm)
                elif _note(s):
                    sy = z.systeme[_hand(s)]
                    if sy is not None and mitte[_hand(s)] is not None:
                        noten.append((s, sy, _stufe(s.pitch) - mitte[_hand(s)]))
            if noten:
                hx = [feld.arbeit(s.image_coordinates)[0] for s, _, _ in noten if s.image_coordinates is not None]
                ereignisse.append((noten, float(np.median(hx)) if hx else None))
        if not ereignisse:
            continue
        px = np.arange(0, len(xs), schritt)
        ab = max(1, int(round(SPRUNG * lsx / schritt)))
        beste, wege = [], []
        vor = np.zeros(len(px))
        for noten, hx in ereignisse:
            klein = "G" in noten[0][0].rhythm
            w = np.mean([profil(sy, st)[1][px] for _, sy, st in noten], axis=0)
            w = np.clip((w - 0.3) / 0.5, -0.6, 1)
            if hx is not None:
                w = w - np.minimum(0.03 * np.abs(xs[px] - hx) / lsx, 0.45)
            # bestes Ergebnis bis zu einer Stelle mindestens [ab] weiter links
            m = np.maximum.accumulate(vor); wo = np.maximum.accumulate(np.where(vor >= m, np.arange(len(px)), 0))
            d = max(1, ab // 2) if klein else ab
            links = np.full(len(px), -1e9); links[d:] = m[:-d]; links[:d] = 0 if not beste else -1e9
            q = np.zeros(len(px), int); q[d:] = wo[:-d]
            da = w + links
            weg = vor + FEHLT   # diese Note bleibt ohne Kopf
            nimm = da >= weg
            jetzt = np.where(nimm, da, weg)
            wege.append((nimm, q)); beste.append(jetzt); vor = jetzt
        j = int(np.argmax(vor))
        for (noten, hx), (nimm, q) in zip(reversed(ereignisse), reversed(wege)):
            if not nimm[j]:
                for s, sy, st in noten:
                    x = hx if hx is not None else float(xs[px[j]])
                    s.lage = Lage(sy, x, sy.y(x, 2) - st * sy.gap(x) / 2, False, st)
                continue
            mitte_x = px[j]
            for s, sy, st in noten:
                roh = profil(sy, st)[0]
                a, b = max(0, mitte_x - int(1.5 * lsx)), min(len(xs), mitte_x + int(1.5 * lsx) + 1)
                r = roh[a:b]
                gut = float(r.max()) if len(r) else 0
                if gut > 0.25:
                    wo_ = np.flatnonzero(r >= 0.93 * gut)
                    nah = wo_[np.argmin(np.abs(wo_ + a - mitte_x))]
                    gr = wo_[np.abs(wo_ - nah) <= 0.6 * lsx]
                    x = float(xs[a] + gr.mean())
                else:
                    x = float(xs[mitte_x])
                s.lage = Lage(sy, x, sy.y(x, 2) - st * sy.gap(x) / 2, gut > 0.45, st)
                for art, fx, fy, _, wo in feld.formen:
                    if wo is sy and abs(fx - x) < 0.5 * lsx and abs(fy - s.lage.y) < 0.45 * blatt.ls:
                        s.kopfform = art
            j = q[j]
        # dazwischen einzelne ohne erkennbaren Kopf: gehören zur selben Folge
        for sy in {id(t): t for t in z.systeme if t is not None}.values():
            folge = [s for noten, _ in ereignisse for s, t, _ in noten if t is sy]
            da = [i for i, s in enumerate(folge) if getattr(s, "kopfform", None)]
            for a, b in zip(da, da[1:]):
                if folge[a].kopfform == folge[b].kopfform and b - a <= 3 and not any(s.lage.sicher for s in folge[a + 1:b]):
                    for s in folge[a + 1:b]:
                        s.kopfform = folge[a].kopfform
    return out


def _ton(stufe):
    return "CDEFGAB"[stufe % 7] + str(stufe // 7)


def _hilfslinien(b, system, x, y):
    """
    Lage eines Kopfs außerhalb des Systems nach der Zahl seiner Hilfslinien (halbe Linienabstände zur Mittellinie, + nach oben) oder None.
    Messen allein reicht bei fünf, sechs Hilfslinien nicht: Im alten Notenstich stehen sie etwas weiter auseinander als die Notenlinien.
    """
    ls, unten = b.ls, y > system.y(x, 2)
    rand = system.y(x, 4 if unten else 0)
    a, e = sorted((rand, y))
    a, e = (a + 0.5 * ls, e + 0.35 * ls) if unten else (a - 0.35 * ls, e - 0.5 * ls)
    zahlen = []
    for d in (-0.85, -0.75, 0.75, 0.85):   # links und rechts neben dem Kopf ragen die Hilfslinien heraus; auf einer Seite kann der Hals stehen
        sp = (b.ink[int(a):int(e) + 1, int(np.clip(x + d * b.lsx, 0, b.ink.shape[1] - 1))] > 0).astype(np.int8)
        k = np.flatnonzero(np.diff(np.concatenate([[0], sp, [0]])))
        ll = [(p + q) / 2 + int(a) for p, q in zip(k[::2], k[1::2]) if q - p <= 0.45 * ls]
        if ll:
            zahlen.append((len(ll), min(abs(v - y) for v in ll) <= 0.3 * ls))
    if len(zahlen) < 2:
        return None
    best = max(set(zahlen), key=lambda z: (zahlen.count(z), z))
    if zahlen.count(best) < 2:
        return None
    st = 4 + 2 * best[0] + (0 if best[1] else 1)
    return -st if unten else st


def nachmessen(voices, feld):
    """
    Zwei Stellen, an denen homr leicht danebengreift und der gedruckte Kopf die Tonhöhe besser zeigt:
    - Töne mit vielen Hilfslinien: Ist auf der gelesenen Höhe kein Kopf, aber in derselben Spalte genau einer, gilt dessen Höhe.
    - Vorschläge: kleine Köpfe dicht vor der Hauptnote. Sind in der Spalte mehr Köpfe als gelesen, fehlt einer.
    """
    import cv2

    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_omr import _clef_center

    b, zahl = feld.blatt, 0
    ls, lsx = b.ls, b.lsx
    n, _, st, mi = cv2.connectedComponentsWithStats((np.asarray(b.koepfe) > 0).astype(np.uint8), connectivity=8)
    k = [(float(mi[i][0]), float(mi[i][1]), int(st[i][2]), int(st[i][3])) for i in range(1, n) if st[i][4] > 0.15 * ls * ls]
    for seq in voices:
        mitte = {}
        neu = []   # (vor welcher Stelle, Zeichen)
        gruppen = _gruppen(seq)
        belegt = [(s.lage.x, s.lage.y) for s in seq if getattr(s, "lage", None) and s.lage.sicher]
        for g in gruppen:
            for i in g:
                if seq[i].rhythm.startswith("clef"):
                    mitte[_hand(seq[i])] = _clef_center(seq[i].rhythm)
            for i in g:
                s = seq[i]
                l = getattr(s, "lage", None)
                if not _note(s) or l is None or l.sicher or abs(l.stufe) < 10 or "G" in s.rhythm or s.image_coordinates is None or _hand(s) not in mitte:
                    continue
                x = feld.arbeit(s.image_coordinates)[0]
                sp = [q for q in k if abs(q[0] - x) < 1.3 * lsx and 0.7 * lsx < q[2] < 1.9 * lsx and 0.6 * ls < q[3] < 1.5 * ls and (q[1] - l.system.y(x, 2)) * l.stufe < 0
                      and not any(abs(q[0] - u) < lsx and abs(q[1] - w) < 0.6 * ls for u, w in belegt)]
                if len(sp) != 1:
                    continue
                stufe = 2 * (l.system.y(sp[0][0], 2) - sp[0][1]) / l.system.gap(sp[0][0])
                r = _hilfslinien(b, l.system, sp[0][0], sp[0][1])
                if r is not None and abs(stufe - r) < 1.4 and 0 < abs(r - l.stufe) <= 4 and abs(r) > 6:
                    print(f"Tonhöhe am Kopf: {s.pitch} -> {_ton(mitte[_hand(s)] + r)}", file=sys.stderr)
                    s.pitch = _ton(mitte[_hand(s)] + r)
                    s.lage = Lage(l.system, sp[0][0], sp[0][1], True, r)
                    zahl += 1
            for hand in (0, 1):
                vor = [i for i in g if _note(seq[i]) and "G" in seq[i].rhythm and _hand(seq[i]) == hand and seq[i].image_coordinates is not None and getattr(seq[i], "lage", None)]
                if not vor or hand not in mitte:
                    continue
                x = float(np.median([feld.arbeit(seq[i].image_coordinates)[0] for i in vor]))
                sy = seq[vor[0]].lage.system
                sp = [q for q in k if abs(q[0] - x) < 0.8 * lsx and sy.y(x, 0) - 4 * ls < q[1] < sy.y(x, 4) + 4 * ls and 0.35 * lsx < q[2] < 0.95 * lsx and 0.4 * ls < q[3] < 0.9 * ls]
                if not sp and len(vor) == 1:   # die Kopf-Ebene kennt den kleinen Kopf nicht: Tinte auf den Höhen daneben vergleichen
                    i, wert = vor[0], {}
                    for t in range(_stufe(seq[vor[0]].pitch) - mitte[hand] - 2, _stufe(seq[vor[0]].pitch) - mitte[hand] + 3):
                        y = sy.y(x, 2) - t * sy.gap(x) / 2
                        o = cv2.ellipse(np.zeros((int(ls) | 1, int(1.2 * ls) | 1), np.uint8), (int(1.2 * ls) // 2, int(ls) // 2), (max(2, int(0.36 * lsx)), max(2, int(0.3 * ls))), -20, 0, 360, 1, -1) > 0
                        hh, ww = o.shape
                        for dx in np.arange(-0.8 * lsx, 0.81 * lsx, max(1, 0.1 * lsx)):
                            st_ = b.ink[int(y - hh / 2):int(y - hh / 2) + hh, int(x + dx - ww / 2):int(x + dx - ww / 2) + ww]
                            if st_.shape == o.shape:
                                wert[t] = max(wert.get(t, 0), float((st_[o] > 0).mean()))
                    da = _stufe(seq[i].pitch) - mitte[hand]
                    t = max(wert, key=wert.get, default=da)
                    if t != da and wert[t] > 0.9 and wert[t] - wert.get(da, 0) > 0.12 and abs(t - da) == 1:
                        print(f"Vorschlag am Kopf: {seq[i].pitch} -> {_ton(mitte[hand] + t)}", file=sys.stderr)
                        seq[i].pitch = _ton(mitte[hand] + t); zahl += 1
                    if os.environ.get("VOMBLATT_DEBUG"):
                        print("Vorschlag", seq[i].pitch, {k: round(v, 2) for k, v in wert.items()}, da, file=sys.stderr)
                    continue
                if not len(vor) <= len(sp) <= len(vor) + 2 or max(q[0] for q in sp) - min(q[0] for q in sp) > 0.5 * lsx:
                    continue
                stufen = [2 * (sy.y(q[0], 2) - q[1]) / sy.gap(q[0]) for q in sp]
                if any(abs(t - round(t)) > 0.36 for t in stufen):
                    continue
                stufen = sorted({int(round(t)) for t in stufen})
                frei = list(stufen)
                da = sorted(vor, key=lambda i: _stufe(seq[i].pitch))
                paare = []
                for i in da:
                    t = min(frei, key=lambda t: abs(t + mitte[hand] - _stufe(seq[i].pitch)), default=None)
                    if t is None or abs(t + mitte[hand] - _stufe(seq[i].pitch)) > 1:
                        paare = None
                        break
                    frei.remove(t); paare.append((i, t))
                if paare is None:
                    continue
                for i, t in paare:
                    ton = _ton(mitte[hand] + t)
                    if ton != seq[i].pitch:
                        print(f"Vorschlag am Kopf: {seq[i].pitch} -> {ton}", file=sys.stderr)
                        seq[i].pitch = ton; zahl += 1
                    seq[i].lage = Lage(sy, x, sy.y(x, 2) - t * sy.gap(x) / 2, True, t)
                for t in frei:
                    import copy

                    q = copy.copy(seq[vor[0]])
                    q.pitch, q.lift, q.slur, q.articulation = _ton(mitte[hand] + t), "_", "_", "_"
                    q.lage = Lage(sy, x, sy.y(x, 2) - t * sy.gap(x) / 2, True, t)
                    print(f"Vorschlag ergänzt: {q.pitch}", file=sys.stderr)
                    neu.append((g[-1] + 1, q)); zahl += 1
        for wo, q in reversed(neu):
            seq[wo:wo] = [EncodedSymbol("chord"), q]
    return zahl


ALTER = {"kreuz": 1, "be": -1, "aufloes": 0, "doppelkreuz": 2, "doppelbe": -2}


def _vor_sehen(blatt, lagen, dichte=None):
    """
    Was steht als Vorzeichen links vor diesen Köpfen? Je Lage (Klasse, Sicherheit) des klarsten Zeichens auf der Höhe des Tons, bis drei
    Linienabstände links vom Kopf. Wo laut [dichte] (Notenkopf-Ebene) selbst ein Kopf steht – der vorige Ton –, wird nicht nachgesehen.
    """
    from vomblatt_eye import lesen, vor_patch

    lsx = blatt.lsx
    stellen, bilder = [], []
    reihe = {}
    for n, l in enumerate(lagen):
        g = l.system.gap(l.x)
        for dx in np.arange(1.0, 3.1, 0.2):
            if dichte is not None:
                x, y = int(l.x - dx * lsx), int(l.y)
                if 0 <= x < dichte.shape[1] and 0 <= y < dichte.shape[0] and dichte[y, x] > 0.45:
                    continue
            p = vor_patch(blatt.gray, l.x - dx * lsx, l.y, lsx, g)
            if p is not None:
                stellen.append((n, dx)); bilder.append(p)
    out = [("nichts", 0.0, 0.0)] * len(lagen)
    for (n, dx), (art, p, pr) in zip(stellen, lesen("vor", bilder)):
        reihe.setdefault(n, []).append((art, p, dx))
        if art != "nichts" and p > out[n][1]:
            out[n] = (art, p, dx)
    # Doppel-♭: Rückt der Ausschnitt nach links, sieht das Netz erst ein ♭, dann beide, dann wieder eins
    for n, q in reihe.items():
        if any(a not in ("be", "doppelbe", "nichts") and s >= 0.6 and any(b == "doppelbe" and 0 < d - dx < 0.5 for b, _, d in q) for a, s, dx in q):
            if out[n][0] == "doppelbe":   # rechts davon ein anderes Zeichen: zwei einzelne ♭ verschiedener Töne nebeneinander
                out[n] = max(((a, s, d) for a, s, d in q if a == "be"), key=lambda e: e[1], default=out[n])
            continue
        for art, p, dx in q:
            if art == "doppelbe" and p >= 0.65 and out[n][0] in ("be", "doppelbe") and any(a == "be" and s >= 0.9 and 0.15 < d - dx < 1.1 for a, s, d in q) \
                    and (p >= 0.98 or any(a == "be" and s >= 0.9 and 0.15 < dx - d < 1.1 for a, s, d in q)):
                out[n] = ("doppelbe", 0.99, min(max(dx, 1.1), 2.5))
    return out


VIERTEL = {"viertelkreuz": 1, "viertelbe": -1, "dreikreuz": 3, "dreibe": -3}   # Vierteltöne über bzw. unter dem Stammton


def vierteltoene(voices, blatt, dichte=None):
    """
    Vierteltonzeichen (halbes ♯, dreistrichiges ♯, gespiegeltes ♭, ♭ mit gespiegeltem ♭) kennt homr nicht. Sie gelten nur, wenn auf dem Blatt
    mindestens sechs davon klar zu sehen sind und halb so viele wie gewöhnliche – einzelne sind eher unscharf gedruckte ♯ und ♭. An die Note kommt „viertel“ (Vierteltöne gegenüber dem Stammton).
    """
    from vomblatt_eye import lesen, vor_patch
    from vomblatt_omr import _ALTER_LIFT, _LIFT_ALTER

    noten = [s for seq in voices for s in seq if _note(s) and getattr(s, "lage", None) and s.lage.sicher and "G" not in s.rhythm and not getattr(s, "schlag", False)]
    stellen, bilder = [], []
    for n, s in enumerate(noten):
        l = s.lage
        for dx in np.arange(1.0, 2.7, 0.2):
            x, y = int(l.x - dx * blatt.lsx), int(l.y)
            if dichte is not None and 0 <= x < dichte.shape[1] and 0 <= y < dichte.shape[0] and dichte[y, x] > 0.45:
                continue
            p = vor_patch(blatt.gray, l.x - dx * blatt.lsx, l.y, blatt.lsx, l.system.gap(l.x))
            if p is not None:
                stellen.append(n); bilder.append(p)
    summe = {}
    for n, (art, p, pr) in zip(stellen, lesen("viertel", bilder)):
        q = summe.setdefault(n, {})
        for k, v in pr.items():
            if k != "nichts" and v >= 0.5:
                q.setdefault(k, []).append(v)
    gesehen = {}
    for n, q in summe.items():
        if not q:
            continue
        # das Zeichen, das an den meisten Stellen klar zu sehen ist
        art = max(q, key=lambda k: sum(q[k]))
        if max(q[art]) >= 0.95 and sum(v >= 0.8 for v in q[art]) >= 2:
            gesehen[id(noten[n])] = art
    klar = sum(a in VIERTEL for a in gesehen.values())
    if klar < 6 or klar * 25 < len(noten) or klar * 2 < len(gesehen) - klar:
        return 0
    zahl = 0
    for seq in voices:
        takt = {}
        for s in seq:
            if _ist_strich(s) or s.rhythm == "newline":
                takt = {}
            if not _note(s):
                continue
            k, art = (_hand(s), s.pitch), gesehen.get(id(s))
            if art in VIERTEL:
                takt[k] = VIERTEL[art]
                zahl += 1
            elif art is not None or s.lift not in ("_", "", None) and _LIFT_ALTER.get(s.lift, 0) * 2 != takt.get(k, 99):
                if art in ALTER:
                    s.lift, s.gesehen = _ALTER_LIFT[ALTER[art]], True
                takt.pop(k, None)
            if k in takt:   # gilt wie jedes Vorzeichen bis zum Taktende
                s.viertel, s.gesehen, s.lift = takt[k], True, _ALTER_LIFT[int(takt[k] / 2)]
    return zahl


def vorzeichen(voices, blatt, dichte=None):
    """
    Doppelkreuz und Doppel-♭ kennt homr zwar, liest sie aber fast nie; auch ein ♮ geht öfter verloren. Wo das Auge an der Note klar ein
    Vorzeichen sieht, gilt es. Bestätigte Zeichen bekommen das Merkmal „gesehen“ – die Prüfung auf Fingersätze streicht sie dann nicht mehr.
    """
    from vomblatt_omr import _ALTER_LIFT, _LIFT_ALTER, _key_alter

    neu = 0
    for seq in voices:
        noten = [s for s in seq if _note(s) and getattr(s, "lage", None) and s.lage.sicher and "G" not in s.rhythm]
        sehen = dict(zip(map(id, noten), _vor_sehen(blatt, [s.lage for s in noten], dichte)))
        tonart, takt = 0, {}
        for s in seq:
            if s.rhythm.startswith("keySignature_"):
                tonart = int(s.rhythm.split("_")[1])
                continue
            if "barline" in s.rhythm or "repeat" in s.rhythm or s.rhythm == "newline":
                takt = {}
                continue
            if not _note(s):
                continue
            k = (_hand(s), s.pitch)
            erwartet = takt.get(k, (_key_alter(tonart, s.pitch[0]), False))
            a = _LIFT_ALTER.get(s.lift, 0)
            art, p, dx = sehen.get(id(s), ("nichts", 0.0, 0.0))
            ton = ALTER.get(art)
            if ton is not None and ton == a and p >= 0.8:
                s.gesehen = True
            elif ton is not None and abs(ton) == 2 and p >= 0.98 and 1.1 <= dx <= 2.5:
                print(f"Vorzeichen: {s.pitch} {s.lift} -> {_ALTER_LIFT[ton]} ({p:.2f})", file=sys.stderr)
                s.lift, s.gesehen, a = _ALTER_LIFT[ton], True, ton
                neu += 1
            elif erwartet[1] and a != erwartet[0]:
                # Ein Doppelvorzeichen gilt wie jedes andere bis zum Taktende – homr wusste nichts davon. Nur ein gesehenes Zeichen hebt es auf.
                if ton is None:
                    s.lift, s.gesehen, a = _ALTER_LIFT[erwartet[0]], True, erwartet[0]
            takt[k] = (a, abs(a) == 2)
    return neu


# --- Takte, die nur aus einem Wiederholungszeichen bestehen -------------------------------------------------------------------------

def _striche(blatt, balken):
    """Taktstriche je Notenzeile (x im Arbeitsbild), Doppelstriche zusammengefasst; Anfang und Ende der Zeile zählen mit"""
    out = []
    for row in blatt.rows:
        xs = []
        for x, y in balken:
            if any(s.y(x, 0) - s.ls <= y <= s.y(x, 4) + s.ls for s in row) or row[0].y(x, 0) <= y <= row[-1].y(x, 4):
                xs.append(x)
        xs = sorted(xs + [float(row[0].xs[0]), float(row[0].xs[-1])])
        eng = [xs[0]]
        for x in xs[1:]:
            if x - eng[-1] > 1.2 * blatt.lsx:
                eng.append(x)
            else:
                eng[-1] = x if x == xs[-1] else (eng[-1] + x) / 2
        out.append(eng)
    return out


def _faulenzer(blatt, striche, koepfe_je_system):
    """Takte mit 𝄎 (1) oder unter 𝄏 (2): je System Liste (links, rechts, Takte zurück)"""
    from vomblatt_eye import lesen, linien_patch

    stellen, bilder = [], []

    def ansehen(s, x, was):
        g = s.gap(x)
        p = linien_patch(blatt.gray, x, s.y(x, 2), blatt.lsx, g)
        if p is not None:
            stellen.append(was); bilder.append(p)

    for ri, row in enumerate(blatt.rows):
        xs = striche[ri]
        for s in row:
            hx = koepfe_je_system.get((ri, s.index), [])
            leer = [a_b for a_b in zip(xs, xs[1:]) if a_b[1] - a_b[0] > 3 * blatt.lsx and not any(a_b[0] < x < a_b[1] for x in hx)]
            for a, b in leer:
                # am Zeilenanfang stehen noch Schlüssel und Vorzeichen davor
                von, bis = (a + 0.25 * (b - a), a + 0.75 * (b - a)) if a > xs[0] else (a + 4 * blatt.lsx, b - 2 * blatt.lsx)
                for x in np.arange(von, max(bis, von + 1), 0.35 * blatt.lsx):
                    ansehen(s, x, (ri, s.index, a, b, 1))
            for (a, m), (m2, b) in zip(leer, leer[1:]):
                if m == m2:
                    for dx in (-0.4, 0, 0.4):
                        ansehen(s, m + dx * blatt.lsx, (ri, s.index, a, b, 2, m))
    gut = {}
    for w, (art, p, _) in zip(stellen, lesen("linien", bilder)):
        if art == ("faulenzer" if w[4] == 1 else "faulenzer2") and p >= 0.95 and p > gut.get(w, 0):
            gut[w] = p
    out = {}
    for w in gut:
        ziel = out.setdefault(w[:2], [])
        if w[4] == 1:
            ziel.append((w[2], w[3], 1))
        else:
            ziel += [(w[2], w[5], 2), (w[5], w[3], 2)]
    return {k: sorted(set(v)) for k, v in out.items()}


def _ist_strich(s):
    return "barline" in s.rhythm or "repeat" in s.rhythm


def gleiche_takte(voices, zeilen_, feld, balken):
    """
    𝄎: homr überspringt solche Takte oder liest Unsinn („Taktart“, Pause). Der Takt kommt als Platzhalter an seine Stelle; was er wiederholt,
    trägt der Leser der Datei ein (SameBars.kt).
    """
    from homr.transformer.vocabulary import EncodedSymbol

    blatt = feld.blatt
    koepfe_ = {}
    for seq in voices:
        for s in seq:
            l = getattr(s, "lage", None)
            if l is not None and l.sicher:
                koepfe_.setdefault((l.system.row, l.system.index), []).append(l.x)
    funde = _faulenzer(blatt, _striche(blatt, balken), koepfe_)
    if not funde:
        return 0
    zahl = 0
    for z in sorted(zeilen_, key=lambda t: (t.vi, -t.a)):   # von hinten, damit die Stellen davor gültig bleiben
        seq = voices[z.vi]
        je = [funde.get((s.row, s.index), []) if s is not None else [] for s in z.systeme]
        spannen = sorted({(a, b) for f in je for a, b, _ in f})
        if not spannen:
            continue

        def ort(s):
            l = getattr(s, "lage", None)
            return l.x if l is not None else feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None

        for a, b in reversed(spannen):
            n = {h: next((c for p, q, c in je[h] if (p, q) == (a, b)), 0) for h in (0, 1)}
            zeile_ende = next((i for i in range(z.a, len(seq)) if seq[i].rhythm == "newline"), len(seq))
            teil = range(z.a, zeile_ende)
            hier = [i for i in teil if seq[i].rhythm.startswith(("note", "rest")) and getattr(seq[i], "lage", None) is not None and seq[i].lage.sicher and a < seq[i].lage.x < b]
            if hier:   # die andere Hand spielt: nur anmerken
                seq[hier[0]].gleich = {h + 1: c for h, c in n.items() if c}
                # Pausen, die homr anstelle des Zeichens gelesen hat
                takt_a = next((i for i in range(hier[0], z.a, -1) if _ist_strich(seq[i])), z.a)
                takt_e = next((i for i in range(hier[-1], zeile_ende) if _ist_strich(seq[i])), zeile_ende)
                for i in range(takt_a, takt_e):
                    if seq[i].rhythm.startswith("rest") and n.get(_hand(seq[i])):
                        seq[i].weg = True
                zahl += 1
                continue
            links = [i for i in teil if _note(seq[i]) and seq[i].lage.sicher and seq[i].lage.x < a]
            rechts = [i for i in teil if _note(seq[i]) and seq[i].lage.sicher and seq[i].lage.x > b]
            i0, i1 = (links[-1] + 1 if links else z.a), (rechts[0] if rechts else zeile_ende)
            mitte = list(range(i0, i1))
            for i in mitte:   # was homr in diesem Takt gelesen haben will
                x = ort(seq[i])
                if seq[i].rhythm.startswith(("note", "rest", "timeSignature", "measureRest")) and (x is None or a < x < b):
                    seq[i].weg = True
            striche_ = [i for i in mitte if _ist_strich(seq[i])]
            platz = [EncodedSymbol("measureRest", position="upper")]
            platz[0].gleich = {h + 1: c for h, c in n.items() if c} or {1: 1}
            if z.systeme[1] is not None:
                platz += [EncodedSymbol("chord"), EncodedSymbol("measureRest", position="lower")]
            if links:
                if not striche_:   # Taktstrich davor fehlt
                    stelle, neu = i0, [EncodedSymbol("barline")] + platz
                else:
                    stelle, neu = striche_[0] + 1, platz + ([EncodedSymbol("barline")] if len(striche_) < 2 else [])
            else:   # erster Takt der Zeile: hinter Schlüssel und Vorzeichen
                kopf = [i for i in mitte if seq[i].rhythm.startswith(("clef", "keySignature", "timeSignature")) and not getattr(seq[i], "weg", False) and (ort(seq[i]) or 0) < a + 0.5 * (b - a)]
                stelle, neu = (kopf[-1] + 1 if kopf else z.a), platz + ([EncodedSymbol("barline")] if not striche_ else [])
            seq[stelle:stelle] = neu
            zahl += 1
        _streichen(seq)
    return zahl


def _streichen(seq):
    """entfernt mit „weg“ markierte Zeichen samt überflüssiger Verbindungen („chord“)"""
    if not any(getattr(s, "weg", False) for s in seq):
        return
    neu = []
    for g in _gruppen(seq):
        bleibt = [i for i in g if not getattr(seq[i], "weg", False)]
        for k, i in enumerate(bleibt):
            if k:
                neu.append(copy.copy(next(s for s in seq if s.rhythm == "chord")))
            neu.append(seq[i])
    seq[:] = neu


# --- Taktstriche, die homr überliest --------------------------------------------------------------------------------------------------

def _senkrecht(blatt, row, x):
    """
    Wie sehr steht bei [x] ein Taktstrich: Anteil der Höhe von der obersten bis zur untersten Linie, der auf einer schmalen, leicht schrägen
    Bahn Tinte hat; 0, wenn der Strich über das System hinausragt (Notenhals) oder daran ein Notenkopf sitzt.
    """
    ls, lsx = blatt.ls, blatt.lsx
    oben, unten = row[0].y(x, 0), row[-1].y(x, 4)
    ys = np.arange(int(oben - 1.2 * ls), int(unten + 1.2 * ls) + 1)
    H, W = blatt.ink.shape
    if ys[0] < 0 or ys[-1] >= H:
        return 0.0
    bester = 0.0
    for q in (-0.03, -0.015, 0.0, 0.015, 0.03):   # Neigung
        xs = np.round(x + q * (ys - (oben + unten) / 2)).astype(int)
        if xs.min() < 1 or xs.max() >= W - 1:
            continue
        m = (blatt.ink[ys, xs] > 0) | (blatt.ink[ys, xs - 1] > 0) | (blatt.ink[ys, xs + 1] > 0)
        innen = (ys >= oben) & (ys <= unten)
        # Notenlinien zählen nicht mit
        for s in row:
            for k in range(5):
                innen &= np.abs(ys - s.y(x, k)) > 0.18 * ls
        if not innen.any():
            continue
        aussen = max(m[ys < oben - 0.35 * ls].mean(), m[ys > unten + 0.35 * ls].mean())
        if aussen > 0.6:
            continue
        # dünn: links und rechts davon ist Papier
        r = max(2, int(round(0.35 * lsx)))
        neben = ((blatt.ink[ys, np.clip(xs - r, 0, W - 1)] > 0) | (blatt.ink[ys, np.clip(xs + r, 0, W - 1)] > 0))[innen].mean()
        if neben > 0.3:
            continue
        bester = max(bester, float(m[innen].mean()))
    return bester


def _takte_der_zeile(seq, a, e):
    """[(Gruppen, Stelle des Strichs dahinter)] einer Notenzeile; nur Takte, in denen etwas klingt"""
    def klingt(takt):
        return any(seq[i].rhythm.startswith(("note", "rest")) for g in takt for i in g)

    out, takt = [], []
    for g in _gruppen(seq[a:e]):
        g = [i + a for i in g]
        if _ist_strich(seq[g[0]]):
            if klingt(takt):
                out.append((takt, g[0]))
            takt = []
        else:
            takt.append(g)
    return out + ([(takt, None)] if klingt(takt) else [])


def _nachbartakte(voices, zeilen_, z):
    """
    Wie viele Takte die anderen Stimmen neben der Notenzeile [z] zählen: (Anzahl, wie viele Stimmen das sagen), oder None, wenn keine da ist oder
    weniger als zwei Drittel sich einig sind. In einer Partitur stehen die Taktstriche untereinander.
    """
    from collections import Counter

    row = next((s.row for s in z.systeme if s is not None), None)
    n = Counter(len(_takte_der_zeile(voices[q.vi], q.a, q.e)) for q in zeilen_
                if q.vi != z.vi and row is not None and any(s is not None and s.row == row for s in q.systeme))
    if not n:
        return None
    zahl, oft = n.most_common(1)[0]
    return (zahl, oft) if oft * 3 >= 2 * sum(n.values()) else None


def _ort(s, feld):
    """x eines Zeichens im Arbeitsbild, None = homr hat es nicht verortet"""
    l = getattr(s, "lage", None)
    return l.x if l is not None else feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None


def _grenzen(voices, z, feld):
    """[(Stelle des Strichs, letztes x davor, erstes x dahinter)] der inneren Taktstriche einer Notenzeile"""
    seq, da = voices[z.vi], _takte_der_zeile(voices[z.vi], z.a, z.e)
    xs = [[x for g in t for i in g if seq[i].rhythm.startswith(("note", "rest")) for x in [_ort(seq[i], feld)] if x is not None] for t, _ in da]
    return [(da[k][1], max(xs[k]), min(xs[k + 1])) for k in range(len(da) - 1)] if all(xs) else None


def nachbarstriche(voices, zeilen_, feld, z):
    """
    Wo die anderen Stimmen neben der Zeile [z] ihre inneren Taktstriche haben: (Taktzahl, wie viele Stimmen einig sind, [(links, rechts)] = hinter
    der letzten Note aller Stimmen, vor der ersten), oder None.
    """
    n = _nachbartakte(voices, zeilen_, z)
    if n is None:
        return None
    row = next(s.row for s in z.systeme if s is not None)
    andere = [g for q in zeilen_ if q.vi != z.vi and any(s is not None and s.row == row for s in q.systeme) and len(_takte_der_zeile(voices[q.vi], q.a, q.e)) == n[0]
              for g in [_grenzen(voices, q, feld)] if g is not None]
    if not andere:
        return None
    soll = []
    for k in range(n[0] - 1):
        # eine einzelne Stimme mit falsch verorteter Ganztaktpause darf die Stelle nicht verschieben
        mitte = float(np.median([(g[k][1] + g[k][2]) / 2 for g in andere]))
        gut = [g[k] for g in andere if g[k][1] - feld.blatt.lsx < mitte < g[k][2] + feld.blatt.lsx] or [g[k] for g in andere]
        l, r = max(g[1] for g in gut), min(g[2] for g in gut)
        soll.append((l, r) if l < r else ((l + r) / 2, (l + r) / 2))
    return n[0], n[1], soll


def striche_abgleichen(voices, zeilen_, feld):
    """
    In einer Partitur stehen die Taktstriche untereinander: Ein Strich, den die anderen Stimmen an dieser Stelle nicht haben, ist erfunden, einer, den
    nur diese Stimme nicht hat, fehlt (Rückmeldung 31.12.2026: Eine Stimme bekam mitten im ersten Takt einen Strich und lief danach bis zum
    Schluss gegen die anderen). Ein Strich liegt zwischen der letzten Note davor und der ersten dahinter – das weiß die App sicherer, als sich
    im Bild Taktstrich und Notenhals unterscheiden lassen. Gibt es nur eine Nachbarstimme, muss das Bild es zusätzlich bestätigen.
    """
    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_unscharf import unscharf

    blatt = feld.blatt
    nah = 1.5 * blatt.lsx       # so weit daneben darf eine Note liegen; Pausen verortet homr ungenau

    aenderungen = []
    for z in zeilen_:
        row = [s for s in z.systeme if s is not None]
        nachbarn = nachbarstriche(voices, zeilen_, feld, z)
        if nachbarn is None or nachbarn[0] == len(_takte_der_zeile(voices[z.vi], z.a, z.e)):
            continue
        _, oft, soll = nachbarn
        eigene = _grenzen(voices, z, feld)
        if eigene is None:
            continue

        def abstand(e, t):
            return max(0.0, t[0] - e[2], e[1] - t[1])

        # eigene und fremde Striche der Reihe nach einander zuordnen; was übrig bleibt, ist erfunden bzw. fehlt
        N, M = len(eigene), len(soll)
        kosten = np.zeros((N + 1, M + 1)); kosten[:, 0] = np.arange(N + 1) * 2.0; kosten[0, :] = np.arange(M + 1) * 2.0
        for i in range(1, N + 1):
            for j in range(1, M + 1):
                d = abstand(eigene[i - 1], soll[j - 1])
                kosten[i, j] = min(kosten[i - 1, j] + 2, kosten[i, j - 1] + 2, kosten[i - 1, j - 1] + (d / nah if d <= nah else 99))
        i, j, weg, dazu = N, M, [], []
        while i or j:
            d = abstand(eigene[i - 1], soll[j - 1]) if i and j else 1e9
            if i and j and d <= nah and abs(kosten[i, j] - kosten[i - 1, j - 1] - d / nah) < 1e-9:
                i, j = i - 1, j - 1
            elif i and abs(kosten[i, j] - kosten[i - 1, j] - 2) < 1e-9:
                i -= 1; weg.append(eigene[i])
            else:
                j -= 1; dazu.append(soll[j])
        seq = voices[z.vi]
        stellen = []
        for l, r in dazu:
            gr = [(min(xs), max(xs), g[0]) for g in ([z.a + i for i in g] for g in _gruppen(seq[z.a:z.e]))
                  if any(seq[i].rhythm.startswith(("note", "rest")) for i in g) for xs in [[x for x in (_ort(seq[i], feld) for i in g) if x is not None]] if xs]
            k = next((k for k in range(1, len(gr)) if gr[k - 1][1] < r + nah and gr[k][0] > l and gr[k][0] > (l + r) / 2 - nah / 2), None)
            if k is not None:
                stellen.append((gr[k][2], gr[k - 1][1], gr[k][0]))
        if len(stellen) < len(dazu) or any("repeat" in seq[i].rhythm for i, _, _ in weg):
            continue
        if oft < 2:
            def bild(l, r):
                return max((_senkrecht(blatt, row, x) for x in np.arange(l + 0.6 * blatt.lsx, r - 0.6 * blatt.lsx, 1.0)), default=0.0)
            # auf unscharfen Fotos sind auch echte Striche blass: Dann fehlen sie eher der anderen Stimme
            if weg and unscharf(feld) or any(bild(l, r) >= 0.4 for _, l, r in weg) or any(bild(l, r) < 0.7 for _, l, r in stellen):
                continue
        print(f"Taktstriche nach den anderen Stimmen (Stimme {z.vi + 1}): {len(weg)} weg, {len(stellen)} dazu", file=sys.stderr)
        aenderungen += [(z.vi, i, False) for i, _, _ in weg] + [(z.vi, i, True) for i, _, _ in stellen]
    for vi, i, neu in sorted(aenderungen, key=lambda t: -t[1]):
        if neu:
            voices[vi].insert(i, EncodedSymbol("barline"))
        else:
            del voices[vi][i]
    return len(aenderungen)


def fehlende_striche(voices, zeilen_, feld, balken):
    """
    Hauchdünne Taktstriche überliest homr: Aus zwei Takten wird einer mit doppelt so vielen Schlägen. Ein Strich kommt nur dorthin, wo die
    Zählzeit eines vollen Takts erreicht ist und im Bild zwischen den Noten eine senkrechte Linie steht (oder die Notenzeile endet).
    """
    from collections import Counter

    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_unscharf import unscharf

    blatt, zahl = feld.blatt, 0
    striche = feld.striche = _striche(blatt, balken)

    def takte(seq):
        out, takt = [], []
        for g in _gruppen(seq):
            if _ist_strich(seq[g[0]]):
                out.append(takt); takt = []
            else:
                takt.append(g)
        return out + [takt]

    def laenge(seq, t):
        return _laenge([[seq[i] for i in g] for g in t])

    zaehlt = Counter(l for seq in voices for l in (laenge(seq, t) for t in takte(seq)) if l)
    if not zaehlt:
        return 0

    def ort(s):
        l = getattr(s, "lage", None)
        return l.x if l is not None else feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None

    def klingt(seq, g):
        return any(seq[i].rhythm.startswith(("note", "rest")) for i in g)

    def gesehene_striche(vi, seq, t, lang, soll):
        """
        Mehrere Takte ohne Strich, einzelne Notenwerte darin falsch gelesen: Dann geht die Zählung nicht auf. Die Striche, die homr im Bild
        gefunden hat, gelten trotzdem, wenn sie das Stück in lauter Takte von ungefähr der richtigen Länge teilen.
        """
        if lang < soll * Fraction(16, 10):
            return []
        schnitte, vorige = [], None      # vorige = (Zeile, größtes x der Gruppe)
        matt = unscharf(feld)

        def steht(z, x):
            # Hälse von Kreuzköpfen gelten bei homr als Taktstriche: Ein echter läuft von der obersten bis zur untersten Linie
            row = [s for s in z.systeme if s is not None]
            return matt or max(_senkrecht(blatt, row, x + d) for d in range(-3, 4)) >= 0.85

        for n, g in enumerate(t):
            if seq[g[0]].rhythm == "newline":
                if vorige is not None:
                    schnitte.append(n)
                vorige = None
                continue
            if not klingt(seq, g):
                continue
            z = next((q for q in zeilen_ if q.vi == vi and q.a <= g[0] <= q.e), None)
            system = next((s for s in z.systeme if s is not None), None) if z else None
            xs = [x for i in g for x in [ort(seq[i])] if x is not None]
            if system is None or not xs:
                continue
            if vorige is not None and vorige[0] is z and any(vorige[1] + 0.4 * blatt.lsx < x < min(xs) + 0.2 * blatt.lsx and steht(z, x) for x in striche[system.row][1:-1]):
                schnitte.append(n)
            vorige = (z, max(xs))
        grenzen = [0] + schnitte + [len(t)]
        teile = [laenge(seq, t[a:b]) or 0 for a, b in zip(grenzen, grenzen[1:])]
        if schnitte and not teile[-1]:
            schnitte.pop(); teile.pop()
        # auf unscharfen Fotos fehlen den Noten oft noch Punkte, und Halbe stehen als Viertel da (vomblatt_unscharf sieht danach nach)
        if schnitte and matt and all(soll * Fraction(3, 10) <= l <= 2 * soll for l in teile):
            return [t[n][0] for n in schnitte]
        if schnitte and all(soll * Fraction(6, 10) <= l <= soll * Fraction(14, 10) for l in teile) and abs(lang - len(teile) * soll) <= soll * Fraction(len(teile), 5):
            return [t[n][0] for n in schnitte]
        return []

    for vi, seq in enumerate(voices):
        alle = takte(seq)
        laengen = [laenge(seq, t) for t in alle]
        neu = []
        # Zählen die Stimmen daneben nicht mehr Takte, fehlt hier kein Strich: Der Takt ist zu lang, weil eine Note falsch gelesen ist,
        # und was wie ein Strich aussieht, ist ein Notenhals
        voll = [(z.a, z.e) for z in zeilen_ if z.vi == vi for n in [_nachbartakte(voices, zeilen_, z)] if n is not None and n[0] <= len(_takte_der_zeile(seq, z.a, z.e))]
        for k, t in enumerate(alle):
            nah = Counter(l for j, l in enumerate(laengen) if l and abs(j - k) <= 8 and j != k)
            if not nah or not laengen[k]:
                continue
            soll = max(nah, key=lambda l: (nah[l] + 0.2 * zaehlt[l], -l))
            if nah[soll] < 3 or laengen[k] < soll * Fraction(5, 4):
                continue
            if any(a <= t[0][0] and t[-1][0] < e for a, e in voll):
                if _debug():
                    print(f"Kein Taktstrich in Takt {k + 1}: Die anderen Stimmen zählen gleich viele Takte", file=sys.stderr)
                continue
            seit, vorher = 0, len(neu)      # seit = ab dieser Gruppe zählt der laufende Takt
            for n in range(1, len(t)):
                if not klingt(seq, t[n]) and seq[t[n][0]].rhythm != "newline":
                    continue
                vor = laenge(seq, t[seit:n])
                rest = laenge(seq, t[n:])
                if not vor or not rest:
                    continue
                links = [x for g in t[seit:n] if klingt(seq, g) for i in g for x in [ort(seq[i])] if x is not None]
                z = next((q for q in zeilen_ if q.vi == vi and q.a <= t[n][0] <= q.e), None)
                if z is None:
                    continue
                if seq[t[n][0]].rhythm == "newline":
                    if vor == soll:
                        neu.append(t[n][0]); seit = n; print(f"Taktstrich am Zeilenende ergänzt (Takt {k + 1})", file=sys.stderr)
                    continue
                if vor < soll * Fraction(3, 4) or vor > soll * Fraction(5, 4) or vor != soll and rest < soll * Fraction(3, 4) or not links:
                    continue
                rechts = [x for i in t[n] for x in [ort(seq[i])] if x is not None]
                system = next((s for s in z.systeme if s is not None), None)
                if not rechts or system is None or any(seq[g[0]].rhythm == "newline" for g in t[max(seit, n - 1):n]):
                    continue
                # eine Pause verortet homr ungenau, oft schon auf dem Taktstrich davor
                spiel = -0.4 if all(seq[i].rhythm.startswith("rest") for i in t[n] if ort(seq[i]) == min(rechts)) else 0.6
                a, b = max(links) + 0.6 * blatt.lsx, min(rechts) - spiel * blatt.lsx
                if b <= a:
                    continue
                row = [s for s in z.systeme if s is not None]
                wert, wo = max(((_senkrecht(blatt, row, x), x) for x in np.arange(a, b, 1.0)), default=(0, 0))
                gesehen = any(a < x < b for x in striche[system.row][1:-1])
                # bleibt danach nur ein Rest, ist es eher ein blasser Hals in einem Takt mit ungelesener Tole
                gut = wert >= (0.7 if vor == soll and rest >= soll / 2 else 0.93) or gesehen and vor == soll
                if _debug():
                    print(f"Taktstrich? Takt {k + 1} nach {vor} von {soll}: {wert:.2f} homr {gesehen} -> {gut}", file=sys.stderr)
                if gut and vor > soll and n - 1 > seit and laenge(seq, t[seit:n - 1]) == soll:
                    neu.append(t[n - 1][0]); seit = n - 1   # voll war der Takt schon eine Note früher: homr hat sie zu weit links verortet
                elif gut:
                    neu.append(t[n][0]); seit = n
            gesehene = gesehene_striche(vi, seq, t, laengen[k], soll) if len(neu) == vorher else []
            if gesehene:
                neu += gesehene; print(f"Taktstriche ergänzt, die im Bild stehen (Takt {k + 1}): {len(gesehene)}", file=sys.stderr)
        for i in sorted(set(neu), reverse=True):
            seq.insert(i, EncodedSymbol("barline"))
        zahl += len(set(neu))
    return zahl


def _debug():
    from vomblatt_omr import _debug as d
    return d()


# --- Taktstriche und Taktzeichen ---------------------------------------------------------------------------------------------------------

def _strichart(blatt, row, x):
    """Strichart des Taktstrichs bei [x]. In einer Partitur ist er in allen Zwischenräumen gleich gedruckt: Klammern „1.“ und Staccatopunkte über einer Stimme
    sehen in einem einzelnen Zwischenraum wie ein gestrichelter Strich aus (Waldpolka T. 18, 01.01.2027)"""
    if len(row) > 2:
        arten = [_strichart(blatt, row[k:k + 2], x) for k in range(len(row) - 1)]
        gut = [q for q in arten if q]
        return max(set(gut), key=gut.count) if 2 * len(gut) > len(arten) else None
    # gestrichelter oder punktierter Taktstrich? Angesehen im Zwischenraum der Systeme, bei einem einzelnen System zwischen seinen Linien
    ls, lsx = blatt.ls, blatt.lsx
    oben, unten = (row[0].y(x, 4) + 0.25 * ls, row[1].y(x, 0) - 0.25 * ls) if len(row) > 1 else (row[0].y(x, 0), row[0].y(x, 4))
    y0, y1 = int(oben), int(unten)
    if y1 - y0 < 3 * ls:
        return None
    beste = None
    for d in np.arange(-0.5, 0.51, 0.1):
        a, b = int(x + d * lsx - 0.12 * lsx), int(x + d * lsx + 0.12 * lsx) + 1
        if a < 0 or b > blatt.ink.shape[1]:
            continue
        m = (blatt.ink[y0:y1, a:b] > 0).any(axis=1)
        if beste is None or m.mean() > beste.mean():
            beste = m
    if beste is None or not 0.2 <= beste.mean() <= 0.88:
        return None
    if len(row) == 1:   # die Notenlinien selbst zählen nicht
        for k in range(1, 4):
            q = int(row[0].y(x, k)) - y0; r = max(1, int(0.12 * ls))
            beste[max(0, q - r):q + r + 1] = False
    kanten = np.diff(np.concatenate([[0], beste.astype(int), [0]]))
    an, aus = np.flatnonzero(kanten == 1), np.flatnonzero(kanten == -1)
    if len(an) < (4 if len(row) > 1 else 6):   # blasse Taktstriche eines einzelnen Systems zerfallen im Foto auch in Stücke
        return None
    laenge, luecke = aus - an, an[1:] - aus[:-1]
    # gleichmäßig: gleich lange Striche, gleich weite Lücken (Ränder dürfen angeschnitten sein)
    # ein blasser Taktstrich zerfällt im Foto in ungleiche Stücke; am einzelnen System schneiden die Notenlinien mit
    spiel = 2.2 if len(row) > 1 else 3.0
    if laenge[1:-1].max() > spiel * max(1, laenge[1:-1].min()) or luecke.max() > spiel * max(1, luecke.min()):
        return None
    return "dashed" if np.median(laenge) >= 0.42 * ls else "dotted"


def striche_und_takt(voices, zeilen_, feld, balken):
    """Merkt an Noten an, was am Takt anders gedruckt ist: Strichart des Taktstrichs dahinter, C oder ₵ davor"""
    from vomblatt_eye import lesen, linien_patch

    blatt = feld.blatt
    striche = _striche(blatt, balken)
    n = 0
    for z in zeilen_:
        seq = voices[z.vi]
        ende = next((i for i in range(z.a, len(seq)) if seq[i].rhythm == "newline"), len(seq))
        system = next((s for s in z.systeme if s is not None), None)
        if system is None:
            continue
        noten = [i for i in range(z.a, ende) if _note(seq[i]) and getattr(seq[i], "lage", None) is not None and seq[i].lage.sicher]
        for i in range(z.a, ende):
            vor, nach = [k for k in noten if k < i], [k for k in noten if k > i]
            if seq[i].rhythm == "barline" and vor:
                a = seq[vor[-1]].lage.x; b = seq[nach[0]].lage.x if nach else float(system.xs[-1]) + blatt.lsx
                xs = [x for x in striche[system.row] if a < x < b]
                if len(xs) != 1:
                    # homr zählt gestrichelte oft nicht zu den Taktstrichen: im Zwischenraum selbst suchen
                    xs = list(np.arange(a + 1.2 * blatt.lsx, b - 0.8 * blatt.lsx, 0.5 * blatt.lsx)) if nach else [float(system.xs[-1])]
                    durch = [x for x in xs if _durchgehend(blatt, blatt.rows[system.row], x)]
                    if durch:
                        continue
                arten = [q for q in (_strichart(blatt, blatt.rows[system.row], x) for x in xs) if q]
                if arten:
                    seq[vor[-1]].strich = max(set(arten), key=arten.count); n += 1
            elif seq[i].rhythm.startswith("timeSignature") and nach:
                a = seq[vor[-1]].lage.x + 1.5 * blatt.lsx if vor else float(system.xs[0]) + 3 * blatt.lsx
                b = seq[nach[0]].lage.x - 0.8 * blatt.lsx
                stellen = np.arange(a, b, 0.3 * blatt.lsx)
                bilder = [(x, linien_patch(blatt.gray, x, system.y(x, 2), blatt.lsx, system.gap(x))) for x in stellen]
                gut = [(p, art) for art, p, _ in lesen("linien", [q for _, q in bilder if q is not None]) if art in ("c", "allabreve") and p >= 0.95]
                if gut:
                    seq[nach[0]].takt = "common" if max(gut)[1] == "c" else "cut"; n += 1
    return n


def _durchgehend(blatt, row, x):
    if len(row) < 2:
        return False
    y0, y1 = int(row[0].y(x, 4) + 0.25 * blatt.ls), int(row[1].y(x, 0) - 0.25 * blatt.ls)
    a, b = int(x - 0.3 * blatt.lsx), int(x + 0.3 * blatt.lsx) + 1
    m = blatt.ink[y0:y1, max(0, a):b] > 0
    return m.size > 0 and m.mean(axis=0).max() >= 0.93


# --- Oktavlinien --------------------------------------------------------------------------------------------------------------------

def strichelung(blatt, z, hoehe=None):
    """Wie weit rechts von einem Zeichen läuft eine gestrichelte (oder gewellte) Linie weiter? x des letzten Strichs, None ohne Linie"""
    ls, lsx = blatt.ls, blatt.lsx
    t, b = (z["t"] - 0.4 * ls, z["b"] + 0.4 * ls) if hoehe is None else hoehe
    t, b = int(max(0, t)), int(min(blatt.ink.shape[0], b))
    band = blatt.ink[t:b, int(z["r"]) + 1:] > 0
    if band.size == 0:
        return None
    spalten = band.sum(axis=0)
    da = (spalten > 0) & (spalten <= 0.55 * (b - t))
    x, ende, luecke = 0, None, 0
    while x < len(da) and luecke < 2.4 * lsx:
        if da[x]:
            ende, luecke = x, 0
        else:
            luecke += 1
        x += 1
    return None if ende is None or ende < 1.5 * lsx else int(z["r"]) + 1 + ende


def oktaven(voices, zeilen_, feld, funde):
    """8va, 8vb, 15ma, 15mb: Ziffer und Lage (über oder unter dem System) aus dem Bild, einen fehlenden Anfang ergänzen"""
    from homr.transformer.vocabulary import EncodedSymbol

    zeichen = [f for f in funde if f["art"] in ("acht", "fuenfzehn")]
    n = 0
    for z in sorted(zeilen_, key=lambda t: (t.vi, -t.a)):
        seq = voices[z.vi]
        e = next((i for i in range(z.a, len(seq)) if seq[i].rhythm == "newline"), len(seq))
        offen, einfuegen = {0: None, 1: None}, []
        for i in range(z.a, e):
            s = seq[i]
            if not s.rhythm.startswith("octaveShift"):
                continue
            h = _hand(s); sy = z.systeme[h]
            if sy is None:
                continue
            x = feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None
            nah = [f for f in zeichen if f["zeile"] == sy.row and f["zwischen"] in (sy.index, sy.index + 1)]
            if s.rhythm == "octaveShiftStop":
                if offen[h] is None and x is not None and nah:
                    davor = [f for f in nah if f["l"] < x and not f.get("benutzt")]
                    if davor:
                        einfuegen.append((max(davor, key=lambda f: f["l"]), h, sy, i))
                offen[h] = None
                continue
            offen[h] = i
            if x is None or not nah:
                continue
            f = min(nah, key=lambda f: abs((f["l"] + f["r"]) / 2 - x))
            if abs((f["l"] + f["r"]) / 2 - x) > 5 * blatt_x(feld):
                continue
            f["benutzt"] = True
            neu = _oktavart(f, sy)
            if neu != s.rhythm:
                print(f"Oktavlinie: {s.rhythm} -> {neu}", file=sys.stderr)
                s.rhythm = neu
                n += 1
        for f, h, sy, stop in reversed(einfuegen):
            ziel = [i for i in range(z.a, stop) if _note(seq[i]) and _hand(seq[i]) == h and seq[i].lage.x >= f["l"] - 1.2 * blatt_x(feld)]
            if not ziel:
                continue
            i = ziel[0]
            while i > z.a and seq[i - 1].rhythm == "chord":   # vor die ganze Gruppe
                i -= 2
            print(f"Oktavlinie ergänzt: {_oktavart(f, sy)}", file=sys.stderr)
            seq.insert(i, EncodedSymbol(_oktavart(f, sy), "_", "_", "_", "_", "lower" if h else "upper"))
            n += 1
    return n


def blatt_x(feld):
    return feld.blatt.lsx


def _oktavart(f, sy):
    oben = f["zwischen"] == sy.index
    return "octaveShift_" + ("15" if f["art"] == "fuenfzehn" else "8") + (("ma" if f["art"] == "fuenfzehn" else "va") if oben else ("mb" if f["art"] == "fuenfzehn" else "vb"))


# --- n-Tolen, die homr als gewöhnliche Noten liest -----------------------------------------------------------------------------------

def _laenge(gruppen):
    """Länge eines Takts (Ganze = 1), so gezählt wie im Erzeuger"""
    from homr.music_xml_generator import GroupClock, SymbolChord

    uhr, ende = GroupClock(), Fraction(0)
    for g in gruppen:
        if not any(s.rhythm.startswith(("note", "rest")) and not s.rhythm.endswith("m") for s in g):
            continue
        c = SymbolChord(g)
        uhr.wait_for_voices(c)
        zeiten = [s.get_duration().fraction for s in g if s.rhythm.startswith(("note", "rest"))]
        ende = max(ende, uhr.time + max(zeiten, default=0))
        uhr.advance(c)
    return ende


def ntolen(voices):
    """
    Quintolen (und andere n-Tolen) liest homr oft als gewöhnliche Noten: fünf gleiche unter einem Balken, und der Takt ist genau um eine
    davon zu lang. Dann sind es fünf im Raum von vier.
    """
    zahl = 0
    for seq in voices:
        takte, takt = [], []
        for g in _gruppen(seq):
            if _ist_strich(seq[g[0]]):
                takte.append(takt); takt = []
            else:
                takt.append(g)
        takte.append(takt)
        laengen = [_laenge([[seq[i] for i in g] for g in t]) for t in takte]
        for k, t in enumerate(takte):
            nachbarn = sorted(l for j, l in enumerate(laengen) if l and j != k and abs(j - k) <= 6)
            if not laengen[k] or len(nachbarn) < 2:
                continue
            soll = nachbarn[len(nachbarn) // 2]
            if nachbarn.count(soll) * 2 < len(nachbarn):
                continue
            for h in ("upper", "lower", "upper2", "lower2"):
                lauf = None
                for g in t:
                    s = next((seq[i] for i in g if seq[i].position == h and _note(seq[i])), None)
                    if s is None:
                        continue
                    if "beamStart" in s.slur:
                        lauf = []
                    if lauf is None:
                        continue
                    lauf.append((g, s))
                    if "beamStop" not in s.slur:
                        continue
                    n = len(lauf); werte = {q.rhythm for _, q in lauf}; lauf_, lauf = lauf, None
                    if n < 5 or n == 8 or len(werte) != 1:
                        continue
                    r = next(iter(werte)).split("_")[1]
                    m = 1 << (n.bit_length() - 1)
                    if not r.isdigit() or int(r) & (int(r) - 1) or int(r) * n % m or m == n:
                        continue
                    if laengen[k] - Fraction(n - m, int(r)) != soll:
                        continue
                    neu = f"note_{int(r) * n // m}"
                    alt = []
                    for g_, _ in lauf_:
                        for i in g_:
                            if seq[i].position == h and seq[i].rhythm == "note_" + r:
                                alt.append(seq[i]); seq[i].rhythm, seq[i]._duration = neu, None
                    laengen[k] = _laenge([[seq[i] for i in g] for g in t])
                    if laengen[k] != soll:   # geht doch nicht auf: zurück
                        for q in alt:
                            q.rhythm, q._duration = "note_" + r, None
                        laengen[k] = _laenge([[seq[i] for i in g] for g in t])
                    else:
                        print(f"{n} im Raum von {m} in Takt {k + 1}", file=sys.stderr)
                        zahl += 1
    return zahl


def duolen(voices, feld):
    """
    Duole und Quartole im Dreiertakt: zwei bzw. vier gleiche Noten im Raum von drei bzw. sechs. homr liest gewöhnliche Achtel, der Takt ist genau
    um die Hälfte der Gruppe zu kurz. Das gilt nur mit der gedruckten 2 oder 4 über dem Balken – sonst fehlt eher eine übersehene Note.
    """
    from vomblatt_takt import ziffer_mitten

    zahl = 0
    for seq in voices:
        takte, takt = [], []
        for g in _gruppen(seq):
            if _ist_strich(seq[g[0]]):
                takte.append(takt); takt = []
            else:
                takt.append(g)
        takte.append(takt)
        laenge = lambda t: _laenge([[seq[i] for i in g] for g in t])
        laengen = [laenge(t) for t in takte]
        for k, t in enumerate(takte):
            nachbarn = sorted(l for j, l in enumerate(laengen) if l and j != k and abs(j - k) <= 6)
            if not laengen[k] or len(nachbarn) < 2:
                continue
            soll = max(set(nachbarn), key=nachbarn.count)
            if laengen[k] >= soll or (soll / Fraction(3, 8)).denominator != 1:
                continue
            for h in ("upper", "lower", "upper2", "lower2"):
                lauf = None
                for g in t:
                    ss = [seq[i] for i in g if seq[i].position == h and _note(seq[i])]
                    if not ss:
                        continue
                    if any("beamStart" in s.slur for s in ss):
                        lauf = []
                    if lauf is None:
                        continue
                    lauf.append(ss)
                    if not any("beamStop" in s.slur for s in ss):
                        continue
                    gruppe, lauf = lauf, None
                    n = len(gruppe)
                    alle = [s for ss_ in gruppe for s in ss_]
                    # die Quartole kommt auch als „Triole und eine Achtel“
                    werte = {s.rhythm for s in alle}
                    gerade = [w for w in werte if w in ("note_8", "note_16")]
                    if n not in (2, 4) or len(gerade) != 1 or any(w not in (gerade[0], f"note_{int(gerade[0][5:]) * 3 // 2}") for w in werte):
                        continue
                    lagen = [getattr(ss_[0], "lage", None) for ss_ in (gruppe[0], gruppe[-1])]
                    if None in lagen:
                        continue
                    if not ziffer_mitten(feld, lagen[0].system, lagen[0].x, lagen[1].x, n):
                        continue
                    alt = [(s, s.rhythm) for s in alle]
                    for s in alle:
                        s.rhythm, s._duration = gerade[0] + ".", None
                    neu = laenge(t)
                    if neu > soll:
                        for s, r in alt:
                            s.rhythm, s._duration = r, None
                        continue
                    laengen[k] = neu
                    for s in alle:
                        s.duole = n
                    print(f"{n} im Raum von {n * 3 // 2} in Takt {k + 1}", file=sys.stderr)
                    zahl += 1
    return zahl


# --- ins MusicXML ---------------------------------------------------------------------------------------------------------------------

def _patch_erzeuger():
    """homrs Erzeuger um die Zusatzangaben erweitern (homr selbst bleibt unverändert)"""
    import xml.etree.ElementTree as ET

    import homr.music_xml_generator as g
    import vomblatt_verz

    if getattr(g, "_vomblatt_fein", False):
        return
    note, rest, okt, richtung, um = g.build_note_or_rest, g.build_measure_rest, g.build_octave_shift, g._build_octave_shift_direction, g.octaves_of_shift

    def build_note_or_rest(s, *a, **k):
        x = note(s, *a, **k)
        merken(s, x)
        if getattr(s, "duole", None) and x.find("dot") is not None:
            # gerechnet als punktierte Note, geschrieben als Tole
            x.remove(x.find("dot"))
            t = ET.Element("time-modification")
            ET.SubElement(t, "actual-notes").text, ET.SubElement(t, "normal-notes").text = str(s.duole), str(s.duole * 3 // 2)
            x.insert(next((i for i, c in enumerate(x) if c.tag == "voice"), len(x)), t)
        return x

    def build_measure_rest(s, *a, **k):
        x = rest(s, *a, **k)
        merken(s, x)
        return x

    def merken(s, x):
        if getattr(s, "gleich", None):
            x.set("notescan-gleich", " ".join(f"{h}:{n}" for h, n in sorted(s.gleich.items())))
        for name in ("strich", "takt"):
            if getattr(s, name, None):
                x.set("notescan-" + name, getattr(s, name))
        if getattr(s, "kopfform", None) and x.find("notehead") is None:
            h = ET.Element("notehead"); h.text = s.kopfform
            x.insert(next((i + 1 for i, c in enumerate(x) if c.tag == "type"), len(x)), h)
        if getattr(s, "viertel", None) and x.find("pitch") is not None:
            q = x.find("pitch")
            a = q.find("alter")
            if a is None:
                a = ET.Element("alter"); q.insert(1, a)
            a.text = str(s.viertel / 2)
            for v in x.findall("accidental"):
                x.remove(v)
        if getattr(s, "schlag", False):
            x.set("notescan-schlag", "1")
        if getattr(s, "ganzer_takt", False) and x.find("rest") is not None:
            x.find("rest").set("measure", "yes")
        if getattr(s, "verz", None):
            text = vomblatt_verz.als_text(s)
            if text:
                x.set("notescan-verz", text)

    groesse = {}

    def octaves_of_shift(art):
        return {"octaveShift_15ma": 2, "octaveShift_15mb": -2}.get(art) or um(art)

    def build_octave_shift(s, measure, state):
        h = g.get_staff(s)
        groesse["jetzt"] = groesse.get(h, "8")   # beendet zuerst die laufende Linie
        neu = "15" if "_15" in s.rhythm else "8"
        groesse["neu"], groesse["h"] = neu, h
        okt(s, measure, state)
        groesse[h] = neu

    def _build_octave_shift_direction(measure, staff, art, lage):
        richtung(measure, staff, art, lage)
        size = groesse.get(staff, "8") if art == "stop" else groesse.get("neu", "8")
        if size != "8":
            for o in measure.iter("octave-shift"):
                if o.get("number") == str(staff) and o.get("type") == art and o.get("size") == "8":
                    o.set("size", size)

    g.build_note_or_rest, g.build_measure_rest, g.build_octave_shift = build_note_or_rest, build_measure_rest, build_octave_shift
    g._build_octave_shift_direction, g.octaves_of_shift = _build_octave_shift_direction, octaves_of_shift
    import vomblatt_taktart

    vomblatt_taktart.patch_erzeuger(g)
    g._vomblatt_fein = True


def ergaenzen(root):
    """Merkmale der Noten in das übliche MusicXML übersetzen"""
    import xml.etree.ElementTree as ET

    import vomblatt_verz

    for n in root.iter("note"):
        text = n.attrib.pop("notescan-verz", None)
        if text:
            vomblatt_verz.eintragen(n, text)
    for part in root.iter("part"):
        trommeln = [n for n in part.iter("note") if n.attrib.pop("notescan-schlag", None)]
        if len(trommeln) * 2 > sum(1 for _ in part.iter("note")):
            for a in part.iter("attributes"):
                for c in a.findall("clef"):
                    c.find("sign").text = "percussion"
                for f in a.findall("key/fifths"):
                    f.text = "0"
        offen = {}
        for m in part.findall("measure"):
            strich, takt, halt = None, None, None
            for n in m.findall("note"):
                strich, takt = n.attrib.pop("notescan-strich", None) or strich, n.attrib.pop("notescan-takt", None) or takt
                halt = n.attrib.pop("notescan-strichfermate", halt)
            if strich and not any(b.get("location", "right") == "right" for b in m.findall("barline")):
                ET.SubElement(ET.SubElement(m, "barline", location="right"), "bar-style").text = strich
            if halt is not None:
                b = next((b for b in m.findall("barline") if b.get("location", "right") == "right"), None)
                ET.SubElement(b if b is not None else ET.SubElement(m, "barline", location="right"), "fermata").text = halt
            for t in m.iter("time"):
                if takt and (t.findtext("beats"), t.findtext("beat-type")) == (("4", "4") if takt == "common" else ("2", "2")):
                    t.set("symbol", takt)
            gleich = {}
            for n in m.findall("note"):
                for t in (n.attrib.pop("notescan-gleich", "") or "").split():
                    h, c = t.split(":"); gleich[h] = c
            for h in sorted(set(offen) | set(gleich)):
                if offen.get(h) == gleich.get(h):
                    continue
                a = ET.Element("attributes")
                st = ET.SubElement(a, "measure-style", number=h)
                w = ET.SubElement(st, "measure-repeat", type="start" if h in gleich else "stop")
                if h in gleich:
                    w.text = gleich[h]
                erste = next((i for i, c in enumerate(m) if c.tag == "note"), len(m))
                m.insert(erste, a)
            offen = gleich
