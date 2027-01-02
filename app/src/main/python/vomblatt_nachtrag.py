"""
Übersehene Noten nachtragen: Geht ein Takt nicht auf, weil einer Hand etwas fehlt, und stehen dort im Bild Köpfe mit Hals, die zu keiner gelesenen
Note gehören, sind es genau die – aber nur, wenn ihre gemessenen Notenwerte den Takt auch wirklich füllen. Ebenso Vorschläge mit Köpfen in voller
Größe: Das sind gewöhnliche Noten.
"""
import copy
import sys

import numpy as np

from vomblatt_fein import _hand

def _koepfe(feld):
    """[(x, y, Art)] aller einzeln stehenden Köpfe der Seite, auch Kreuz- und Schrägköpfe"""
    import cv2

    b = feld.blatt
    if not hasattr(feld, "einzelkoepfe"):
        n, _, st, mi = cv2.connectedComponentsWithStats((np.asarray(b.koepfe) > 0).astype(np.uint8), connectivity=8)
        feld.einzelkoepfe = [(float(mi[i][0]), float(mi[i][1])) for i in range(1, n) if 0.8 * b.lsx < st[i][2] < 1.8 * b.lsx and 0.7 * b.ls < st[i][3] < 1.4 * b.ls]
    return [(x, y, None) for x, y in feld.einzelkoepfe] + [(f[1], f[2], f[0]) for f in getattr(feld, "formen", None) or ()]


def _wert(feld, l, art):
    """gemessener Notenwert („4“, „8“ …) oder None"""
    from vomblatt_hals import haelse

    werte = {n for n in haelse(feld, l).values() if n is not None}
    if len(werte) != 1:
        return None
    n = werte.pop()
    if n:
        return str(4 << n)
    b = feld.blatt
    r = max(1, int(0.12 * b.ls))
    mitte = b.ink[int(l.y) - r:int(l.y) + r + 1, int(l.x) - r:int(l.x) + r + 1]
    return "4" if art or mitte.size and (mitte > 0).mean() > 0.6 else "2"


def _hohl(feld, s):
    """
    Wie hell ist die Kopfmitte: 0 = so schwarz wie die vollen Köpfe der Seite, 1 = Papier. Auf unscharfen Fotos läuft der hohle Kopf der Halben zu,
    bleibt aber deutlich heller als ein voller.
    """
    b = feld.blatt
    if not hasattr(feld, "voll"):
        werte = [_mitte(b, l.x, l.y) for l in feld.lagen if l.sicher]
        feld.voll = float(np.percentile(werte, 30)) if len(werte) >= 8 else None
        feld.papier = float(np.percentile(b.gray, 70))
    if feld.voll is None or feld.papier - feld.voll < 40 or getattr(s, "lage", None) is None or not s.lage.sicher:
        return 0.0
    return (_mitte(b, s.lage.x, s.lage.y) - feld.voll) / (feld.papier - feld.voll)


def _mitte(b, x, y):
    r, q = max(1, int(0.14 * b.ls)), max(1, int(0.2 * b.lsx))
    # der Kopf sitzt nicht immer genau auf der gerechneten Höhe: die dunkelste Lage zählt nicht, der Mittelwert schon
    a = b.gray[max(0, int(round(y)) - r):int(round(y)) + r + 1, max(0, int(round(x)) - q):int(round(x)) + q + 1]
    return float(a.mean()) if a.size else 255.0


def _tonart(gruppen, bis):
    t = 0
    for g in gruppen[:bis]:
        for s in g:
            if s.rhythm.startswith("keySignature_"):
                t = int(s.rhythm.split("_")[1])
    return t


def _x(s, feld):
    l = getattr(s, "lage", None)
    return l.x if l is not None else feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None


def _hand_fuellen(teil, fehlt, feld, tonart, spalten=None):
    """neue Gruppen dieser Hand mit den nachgetragenen Noten oder None; [fehlt] = so viel fehlt dem Takt; [spalten] = x der Noten in den anderen Stimmen einer Partitur"""
    from vomblatt_fein import ALTER, Lage, _stufe, _ton, _vor_sehen
    from vomblatt_omr import _ALTER_LIFT, _key_alter
    from vomblatt_takt import _dauer

    b = feld.blatt
    ls, lsx = b.ls, b.lsx
    noten = [s for g in teil for s in g if s.rhythm.startswith("note") and getattr(s, "lage", None) is not None]
    koepfe = _koepfe(feld)
    # Vorschläge in voller Größe
    gross = [s for s in noten if "G" in s.rhythm and any(abs(x - s.lage.x) < 0.5 * lsx and abs(y - s.lage.y) < 0.5 * ls for x, y, _ in koepfe)]
    if gross:
        neu = [copy.copy(s) for s in gross]
        for s in neu:
            s.rhythm, s._duration = s.rhythm.replace("G", ""), None
        if sum(_dauer(s) for s in neu) == fehlt:
            tausch = {id(a): n for a, n in zip(gross, neu)}
            return [[tausch.get(id(s), s) for s in g] for g in teil], "Vorschlag ist eine Note"
    klang = [s for s in noten if "G" not in s.rhythm]
    # Halbe, als Viertel gelesen
    hohl = [g for g in teil if (vv := [s for s in g if s.rhythm == "note_4"]) and min(_hohl(feld, s) for s in vv) > 0.28]
    if hohl and len(hohl) * _dauer(hohl[0][0], "note_4") == fehlt:
        neu = []
        for g in teil:
            if any(g is h for h in hohl):
                g = [copy.copy(s) if s.rhythm == "note_4" else s for s in g]
                for s in g:
                    if s.rhythm == "note_4":
                        s.rhythm, s._duration = "note_2", None
            neu.append(g)
        return neu, "Halbe statt Viertel"
    sicher = [s for s in klang if s.lage.sicher]
    if len(sicher) < (1 if spalten else 2):
        return None
    systeme = [s.lage.system for s in sicher]
    sy = max(systeme, key=lambda q: sum(q is t for t in systeme))
    if any(q is not sy for q in systeme):
        return None
    x0, x1 = min(s.lage.x for s in sicher), max(s.lage.x for s in sicher)
    # Grenzen: die Taktstriche; wo keiner erkannt ist, die Noten selbst
    striche = feld.striche[sy.row] if getattr(feld, "striche", None) else []
    links = max((x for x in striche if x < x0 - 0.5 * lsx), default=x0)
    rechts = min((x for x in striche if x > x1 + 0.5 * lsx), default=x1)
    fremd = [l for l in feld.lagen if l.sicher and l.system is sy and all(l is not s.lage for s in klang)]
    if any(links < l.x < x0 for l in fremd):
        links = x0
    if any(x1 < l.x < rechts for l in fremd):
        rechts = x1
    andere = [q for row in b.rows for q in row if q is not sy]
    neu = []
    for x, y, art in koepfe:
        if not links + 0.6 * lsx < x < rechts - 0.6 * lsx and not x0 < x < x1 or any(l.sicher and abs(l.x - x) < 0.8 * lsx for l in feld.lagen if l.system is sy):
            continue
        if any(l.sicher and abs(l.x - x) < 0.8 * lsx and abs(l.y - y) < 0.55 * ls for l in feld.lagen):   # gehört schon der anderen Hand
            continue
        if spalten and all(abs(x - q) > 0.65 * lsx for q in spalten):
            continue
        weg = max(sy.y(x, 0) - y, y - sy.y(x, 4), 0)
        if weg > 5 * ls or any(max(q.y(x, 0) - y, y - q.y(x, 4), 0) < weg for q in andere):
            continue
        stufe = 2 * (sy.y(x, 2) - y) / sy.gap(x)
        st = int(round(stufe))
        if abs(stufe - st) > 0.4 or any(abs(x - n.lage.x) < 0.8 * lsx for n in neu):
            continue
        l = Lage(sy, x, y, True, st)
        w = _wert(feld, l, art)
        if w is None:
            continue
        nah = min(sicher, key=lambda s: abs(s.lage.x - x))
        n = copy.copy(nah)
        n.lage, n.pitch = l, _ton(_stufe(nah.pitch) - nah.lage.stufe + st)
        n.slur, n.articulation, n.rhythm, n._duration = "_", "_", "note_" + w, None
        n.kopfform = art
        n.image_coordinates = (x * feld.sx + feld.ox, y * feld.sy + feld.oy)
        sieht, p = _vor_sehen(b, [l], feld.dichte)[0][:2]
        gleich = [s for s in klang if s.pitch == n.pitch and s.lage.x < x]
        n.lift = _ALTER_LIFT[ALTER[sieht]] if sieht in ALTER and p >= 0.8 else gleich[-1].lift if gleich else _ALTER_LIFT.get(_key_alter(tonart, n.pitch[0]), "_")
        neu.append(n)
    # ungenau verortete Noten könnten genau diese Köpfe sein
    if any(not s.lage.sicher and any(abs(s.lage.x - n.lage.x) < 2.5 * lsx for n in neu) for s in klang) and sum(map(_dauer, neu)) != fehlt:
        return None
    if not neu or sum(map(_dauer, neu)) != fehlt:
        return None
    out = list(teil)
    for n in sorted(neu, key=lambda s: s.lage.x):
        wo = next((i for i, g in enumerate(out) if any(s.rhythm.startswith(("note", "rest")) and (_x(s, feld) or 0) > n.lage.x for s in g)), None)
        if wo is None:
            wo = max(i for i, g in enumerate(out) if any(s.rhythm.startswith(("note", "rest")) for s in g)) + 1
        out.insert(wo, [n])
        vor = [s for g in out[:wo] for s in g if s.rhythm.startswith("note")]
        if vor and int(n.rhythm[5:]) >= 8 and ("beamStart" in vor[-1].slur or "beamContinue" in vor[-1].slur):
            n.slur = "beamContinue"
    feld.lagen += [n.lage for n in neu]
    return out, "übersehen: " + " ".join(f"{n.pitch}/{n.rhythm[5:]}" for n in neu)


def _pause_fuellt(teil, soll, feld):
    """
    Eine Pause (oder zwei gleich hintereinander) neben lauter sicheren Noten: Ihr Wert steht fest, er ist der Rest des Takts. In groben Scans
    sehen Achtel- und Sechzehntelpause gleich aus.
    """
    from vomblatt_takt import _dauer

    klang = [s for g in teil for s in g if s.rhythm.startswith(("note", "rest")) and "G" not in s.rhythm]
    pausen = [s for s in klang if s.rhythm.startswith("rest")]
    noten = [g for g in ([s for s in g if s.rhythm.startswith("note") and "G" not in s.rhythm] for g in teil) if g]
    if len(pausen) not in (1, 2) or len(noten) < 3 or any(s.rhythm.endswith("m") for s in pausen):
        return None
    if len(pausen) == 2 and klang.index(pausen[1]) != klang.index(pausen[0]) + 1:
        return None
    anders = 0
    for g in noten:
        if len({s.rhythm for s in g}) > 1:
            return None
        for s in g:
            l = getattr(s, "lage", None)
            if l is None or not l.sicher:
                return None
            w = _wert(feld, l, None)
            if w is not None and w != s.rhythm[5:]:
                anders += 1
                if not s.rhythm[5:].isdigit() or int(w) not in (2 * int(s.rhythm[5:]), int(s.rhythm[5:]) // 2):
                    return None
    if anders * 2 > sum(map(len, noten)):   # im groben Scan laufen Balken zusammen, die meisten müssen aber stimmen
        return None
    rest = soll - sum(_dauer(g[0]) for g in noten)
    for p in pausen:
        fuer = rest - sum(_dauer(q) for q in pausen if q is not p)
        wert = next((w for w in ("4", "8", "16", "32") if _dauer(p, "rest_" + w) == fuer), None)
        if wert is not None and _dauer(p) in (2 * fuer, fuer // 2):   # nur eine Stufe daneben, sonst stimmt etwas anderes nicht
            neu = copy.copy(p)
            neu.rhythm, neu._duration = "rest_" + wert, None
            return [[neu if s is p else s for s in g] for g in teil], "Pause füllt den Takt"
    return None


def partitur(voices, zeilen, feld):
    """
    Fehlt in einer Partitur einer einzelnen Stimme eine Note, sagen die übrigen, wie lang der Takt ist und wo seine Schläge stehen. Das gilt auch in
    Takten, die für sich wie ein Auftakt aussehen (vor einer Wiederholung), und bei nur einer gelesenen Note. Liefert, wie viele Takte.
    """
    from collections import Counter

    from vomblatt_fein import _gruppen, _takte_der_zeile
    from vomblatt_takt import _echte_laenge, _neu

    if len(voices) < 4:
        return 0
    schlag = getattr(feld, "schlag", None) or {}
    toene = [z for z in zeilen if z.systeme[1] is None and z.systeme[0] is not None and id(z.systeme[0]) not in schlag]
    ersatz, zahl = {}, 0
    for row in {z.systeme[0].row for z in toene}:
        reihe = [(z, _takte_der_zeile(voices[z.vi], z.a, z.e)) for z in toene if z.systeme[0].row == row]
        if len(reihe) < 4 or len({len(t) for _, t in reihe}) != 1:
            continue
        for k in range(len(reihe[0][1])):
            takte = [(z, t[k][0], [[voices[z.vi][i] for i in g] for g in t[k][0]]) for z, t in reihe]
            laengen = [_echte_laenge(g) for _, _, g in takte]
            soll, oft = Counter(laengen).most_common(1)[0]
            if oft < 3 or oft * 3 < 2 * len(reihe):
                continue
            orte = [s.lage.x for (_, _, gr), l in zip(takte, laengen) if l == soll for g in gr for s in g
                    if s.rhythm.startswith("note") and getattr(s, "lage", None) is not None and s.lage.sicher]
            for (z, stellen, gr), l in zip(takte, laengen):
                if not 0 < l < soll or not orte or len({s.position for g in gr for s in g if s.rhythm.startswith(("note", "rest"))}) > 1:
                    continue
                vorher = voices[z.vi][:stellen[0][0]]
                fund = _hand_fuellen(gr, soll - l, feld, _tonart([[s] for s in vorher], len(vorher)), orte)
                if fund is not None and _echte_laenge(fund[0]) == soll:
                    print(f"Stimme {z.vi + 1}, nach den anderen Stimmen: {fund[1]}", file=sys.stderr)
                    ersatz.setdefault(z.vi, []).append((stellen[0][0], stellen[-1][-1], fund[0])); zahl += 1
    for vi, liste in ersatz.items():
        seq = voices[vi]
        anfang = {a: (e, neu) for a, e, neu in liste}
        out, bis = [], -1
        for g in _gruppen(seq):
            if g[0] in anfang:
                bis, neu = anfang[g[0]]
                out += neu
            elif g[0] > bis:
                out.append([seq[i] for i in g])
        _neu(seq, out)
    return zahl


def nachtragen(gruppen, soll, feld, tonart):
    """(was, neue Gruppen) oder None"""
    from vomblatt_takt import _als_takt, _echte_laenge, _spielen, _zusammenlegen

    alle = [s for g in gruppen for s in g]
    teile, was = [], []
    for h in sorted({_hand(s) for s in alle if s.rhythm.startswith(("note", "rest"))}):
        teil = [g for g in ([s for s in g if _hand(s) == h] for g in gruppen) if g]
        l = _spielen(*_als_takt(teil))[0]
        if l != soll:
            if len({s.position for g in teil for s in g if s.rhythm.startswith(("note", "rest"))}) > 1:
                return None
            fund = _pause_fuellt(teil, soll, feld) or (_hand_fuellen(teil, soll - l, feld, tonart) if l < soll else None)
            if fund is None:
                return None
            teil = fund[0]; was.append(fund[1])
        teile.append(teil)
    if not was:
        return None
    neu = _zusammenlegen(teile, soll) if len(teile) > 1 else teile[0]
    return ("; ".join(was), neu) if _echte_laenge(neu) == soll else None
