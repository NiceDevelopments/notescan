"""Unscharfe Fotos: nachsehen, was das lesende Netz dort verwechselt (28.12.2026).

Hohle Köpfe laufen zu und werden als volle gelesen, Verlängerungspunkte verschwinden. Im Bild sind beide noch klar zu trennen – gemessen an
den Messblättern: Kopfmitte voller Köpfe höchstens 30, hohler mindestens 44 (von 255, Papier weiß gerechnet). Scharfe Fotos bleiben unberührt."""
import os
import sys

import numpy as np

PUNKT = 148     # so dunkel ist die Stelle neben dem Kopf nur, wenn dort ein Punkt steht (ohne: 160 bis 220)


def _weiss(feld):
    if not hasattr(feld, "weiss"):
        import vomblatt_schaerfe as s

        feld.weiss = s._weiss(feld.blatt.gray) * 255 if s.kante(feld.blatt.gray) < s.SCHARF else None
    return feld.weiss


def unscharf(feld):
    return _weiss(feld) is not None


def _kopfmitte(feld, l):
    """dunkelste Stelle der Kopfmitte (der Kopf sitzt nicht immer genau auf der gerechneten Höhe)"""
    b = feld.blatt
    r, q, u = max(1, int(0.14 * b.ls)), max(1, int(0.2 * b.lsx)), int(0.3 * b.ls)
    y, x = int(round(l.y)), int(round(l.x))
    return min((float(a.mean()) for d in range(-u, u + 1) for a in [feld.weiss[max(0, y + d - r):y + d + r + 1, max(0, x - q):x + q + 1]] if a.size), default=255.0)


def _punkt(feld, l):
    """dunkelste Stelle dort, wo ein Verlängerungspunkt säße: rechts neben dem Kopf, auf seiner Höhe oder einen halben Abstand darüber"""
    b, w = feld.blatt, feld.weiss
    r = max(1, int(round(0.13 * b.ls)))
    out = 255.0
    for y in np.arange(l.y - 0.75 * b.ls, l.y + 0.3 * b.ls, 1.0):
        for x in np.arange(l.x + 0.95 * b.lsx, l.x + 1.75 * b.lsx, 1.0):
            a = w[max(0, int(y) - r):int(y) + r + 1, max(0, int(x) - r):int(x) + r + 1]
            if a.size:
                out = min(out, float(a.mean()))
    return out


def nachsehen(voices, feld):
    """Halbe, die als Viertel gelesen wurden (und umgekehrt), und verlorene Punkte – nur wo der Takt dadurch nicht schlechter aufgeht"""
    from collections import Counter

    from vomblatt_fein import _gruppen, _laenge

    if _weiss(feld) is None:
        return 0
    zahl = 0
    for seq in voices:
        takte, takt = [], []
        for g in _gruppen(seq):
            if "barline" in seq[g[0]].rhythm or seq[g[0]].rhythm.startswith("repeat"):
                takte.append(takt); takt = []
            else:
                takt.append([seq[i] for i in g])
        takte.append(takt)
        laengen = [_laenge(t) for t in takte]
        for k, t in enumerate(takte):
            nah = Counter(l for j, l in enumerate(laengen) if l and abs(j - k) <= 8)
            if not nah or not laengen[k]:
                continue
            soll = max(nah, key=lambda l: (nah[l], -l))
            stand = abs(laengen[k] - soll)

            def setzen(noten, rhythmus, besser=False):
                """gleicher Wert für alle [noten], wenn der Takt danach mindestens so gut aufgeht"""
                nonlocal stand, zahl
                alt = [s.rhythm for s in noten]
                for s in noten:
                    s.rhythm, s._duration = rhythmus, None
                neu = abs(_laenge(t) - soll)
                if neu < stand or neu == stand and not besser:
                    stand = neu; zahl += 1
                    return True
                for s, r in zip(noten, alt):
                    s.rhythm, s._duration = r, None
                return False

            koepfe, punkte = [], []
            for g in t:
                nach = {}
                for s in g:
                    if s.rhythm.startswith("note_") and "G" not in s.rhythm:
                        nach.setdefault((s.rhythm, s.position), []).append(s)
                for (r, _), alle in nach.items():
                    da = [s for s in alle if getattr(s, "lage", None) is not None and s.lage.sicher]
                    if not da:
                        continue
                    if r.rstrip(".") in ("note_2", "note_4", "note_8"):
                        m = float(np.median([_kopfmitte(feld, s.lage) for s in da]))
                        if r.startswith("note_2") and m < 30:
                            koepfe.append((m, alle, "note_4" + r[6:]))
                        elif not r.startswith("note_2") and 60 < m < 170:
                            koepfe.append((255 - m, alle, "note_2" + r[6:]))
                    if r in ("note_2", "note_4", "note_8"):
                        punkte.append((float(np.median([_punkt(feld, s.lage) for s in da])), alle))
            # erst was den Takt verbessert, dann was ihn nicht stört
            offen = [q for q in koepfe if not setzen(q[1], q[2], True)]
            for m, alle in sorted(punkte, key=lambda q: q[0]):
                if m < 156 and stand:
                    setzen(alle, alle[0].rhythm + ".", True)
            for q in offen:
                setzen(q[1], q[2])
            for m, alle in punkte:
                if m < PUNKT and not alle[0].rhythm.endswith("."):
                    setzen(alle, alle[0].rhythm + ".")
    return zahl


def _zuordnen(seq, feld, kreuze):
    """
    Welche Kreuze gehören zu welchem Einsatz? Je Notenzeile und Hand der Reihe nach, jede Spalte höchstens einmal: Weil homr die Höhe der
    Kreuze oft verfehlt, landen sonst mehrere Noten auf demselben Kreuz („Stan“ T. 1). Liefert {id(erste Note des Einsatzes): Kreuze}.
    """
    from vomblatt_fein import _gruppen, _hand, _note

    b, out, zeilen, z = feld.blatt, {}, {}, 0
    for g in _gruppen(seq):
        if seq[g[0]].rhythm == "newline":
            z += 1
        for hand in (0, 1):
            noten = [seq[i] for i in g if _note(seq[i]) and _hand(seq[i]) == hand and "G" not in seq[i].rhythm and getattr(seq[i], "lage", None) is not None
                     and not getattr(seq[i], "schlag", False)]
            if noten:
                zeilen.setdefault((z, hand), []).append(noten)
    for ereignisse in zeilen.values():
        syst = [s.lage.system for n in ereignisse for s in n]
        sy = max(set(syst), key=syst.count)
        ereignisse = [n for n in ereignisse if n[0].lage.system is sy]
        spalten = []
        for x, y, t in sorted((q[0], q[1], q[2]) for q in kreuze):
            if t is not sy:
                continue
            if spalten and x - np.mean([q[0] for q in spalten[-1]]) < 0.6 * b.lsx:
                spalten[-1].append((x, y))
            else:
                spalten.append([(x, y)])
        if not spalten:
            continue
        sx = [float(np.mean([q[0] for q in c])) for c in spalten]
        st = [[2 * (sy.y(x, 2) - y) / sy.gap(x) for x, y in c] for c in spalten]
        n, m = len(ereignisse), len(spalten)
        wert = np.zeros((n + 1, m + 1)); weg = np.zeros((n + 1, m + 1), int)
        wert[0] = np.arange(m + 1) * 1.3; weg[0] = 2
        for i, noten in enumerate(ereignisse, 1):
            lx = float(np.median([s.lage.x for s in noten]))
            hx = feld.arbeit(noten[0].image_coordinates)[0] if noten[0].image_coordinates is not None else lx
            rund = all(s.lage.sicher and getattr(s, "kopfform", None) != "x" for s in noten) and min(abs(lx - x) for x in sx) > 0.8 * b.lsx
            frei = 0.0 if rund else 1.3
            wert[i, 0] = wert[i - 1, 0] + frei; weg[i, 0] = 1
            for j in range(1, m + 1):
                weit = min(abs(hx - sx[j - 1]), abs(lx - sx[j - 1])) / b.lsx
                hoch = np.mean([min(abs(s.lage.stufe - t) for t in st[j - 1]) for s in noten])
                c = 9.0 if weit > 6 or hoch > 5 or len(noten) > len(st[j - 1]) + 1 else 0.25 * weit + 0.12 * hoch + 0.15 * abs(len(noten) - len(st[j - 1])) + (1.0 if rund else 0)
                k = [wert[i - 1, j - 1] + c, wert[i - 1, j] + frei, wert[i, j - 1] + 1.3]
                w = int(np.argmin(k)); wert[i, j], weg[i, j] = k[w], w
        i, j = n, m
        while i > 0 or j > 0:
            w = weg[i, j]
            if w == 0:
                out[id(ereignisse[i - 1][0])] = spalten[j - 1]; i -= 1; j -= 1
            elif w == 1:
                i -= 1
            else:
                j -= 1
    return out


def hoehen(voices, feld):
    """
    Gesprochene und gedämpfte Töne auf die gemessene Höhe ihres Kreuzkopfs setzen – homr kennt ihn nicht und verfehlt die Höhe leicht. Nur wo
    Einsatz und Bild gleich viele Kreuze haben und jedes deutlich auf einer Linie oder in einem Zwischenraum sitzt. (Für gewöhnliche Köpfe
    auf unscharfen Fotos gemessen und verworfen: mehr neue Fehler als behobene.)
    """
    import copy

    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_fein import ALTER, Lage, _gruppen, _hand, _note, _ton, _vor_sehen
    from vomblatt_omr import _ALTER_LIFT, _clef_center, _key_alter

    b = feld.blatt
    ls, lsx = b.ls, b.lsx
    kreuze = [(f[1], f[2], f[4]) for f in getattr(feld, "formen", None) or () if f[0] == "x"]
    if not kreuze:
        return 0
    zahl = 0
    neu = []   # (Zeichenfolge, hinter welcher Stelle, Note): im Bild gezählte Kreuze eines Akkords, die homr nicht gelesen hat

    def ergaenze(seq, g, noten, da, stufen, m, sy, tonart, takt):
        """
        Mehr Kreuze im Akkord als gelesene Töne: Die gelesenen kommen der Reihe nach auf die nächstgelegenen Kreuze, der Rest wird ergänzt. Nur
        wenn die Kreuze genau übereinander stehen, jedes auf einer eigenen Stufe.
        """
        from itertools import combinations

        t = [int(round(q)) for q in stufen]
        if len(da) > 5 or any(b - a < 2 for a, b in zip(t, t[1:])) or max(q[0] for q in da) - min(q[0] for q in da) > 0.35 * lsx:
            return 0
        wahl = min(combinations(range(len(da)), len(noten)), key=lambda c: sum(abs(t[i] - s.lage.stufe) for i, s in zip(c, noten)))
        if any(abs(t[i] - s.lage.stufe) > 4 for i, s in zip(wahl, noten)):
            return 0
        if os.environ.get("VOMBLATT_DEBUG"):
            print("Kreuze", t, "Noten", [s.lage.stufe for s in noten], file=sys.stderr)
        n = sum(setze(s, da[i], t[i], m, sy, tonart, takt) for i, s in zip(wahl, noten))
        for i in range(len(da)):
            if i in wahl:
                continue
            nah = min(noten, key=lambda s: abs(s.lage.stufe - t[i]))
            k = copy.copy(nah)
            k.pitch, k.lage, k.kopfform, k._duration = _ton(m + t[i]), Lage(sy, da[i][0], da[i][1], True, t[i]), "x", None
            k.slur, k.articulation = "_", "_"
            k.image_coordinates = (da[i][0] * feld.sx + feld.ox, da[i][1] * feld.sy + feld.oy)
            k.lift = zeichen(k, tonart, takt)
            print(f"Kreuz im Akkord ergänzt: {k.pitch}", file=sys.stderr)
            neu.append((seq, g[-1], k)); takt.append(k); n += 1
        return n

    def zeichen(s, tonart, takt):
        """Vorzeichen auf der neuen Stufe: gedruckt davor, früher im Takt auf derselben Höhe oder aus der Tonart"""
        art, p = _vor_sehen(b, [s.lage], feld.dichte)[0][:2]
        if art in ALTER and p >= 0.8:
            return _ALTER_LIFT[ALTER[art]]
        gleich = [q.lift for q in takt if q is not s and q.pitch == s.pitch and getattr(q, "lage", None) is not None and q.lage.x < s.lage.x]
        return gleich[-1] if gleich else _ALTER_LIFT.get(_key_alter(tonart, s.pitch[0]), "_")

    def setze(s, q, t, m, sy, tonart, takt):
        s.kopfform = "x"
        if t == s.lage.stufe:
            s.lage = Lage(sy, q[0], q[1], True, t)
            return 0
        print(f"Höhe am Kreuz: {s.pitch} -> {_ton(m + t)}", file=sys.stderr)
        s.pitch = _ton(m + t)
        s.lage = Lage(sy, q[0], q[1], True, t)
        s.lift = zeichen(s, tonart, takt)
        return 1

    for seq in voices:
        mitte = {}
        spalte = _zuordnen(seq, feld, kreuze)
        tonart, takt = 0, []
        reihe = {0: [], 1: []}   # je Hand: (Note, gelesene Stufe, gemessene Stufe oder None, Mitte, Tonart, Takt), für Folgen gleicher Töne
        for g in _gruppen(seq):
            for i in g:
                r = seq[i].rhythm
                if r.startswith("clef"):
                    mitte[_hand(seq[i])] = _clef_center(r)
                elif r.startswith("keySignature_"):
                    tonart = int(r.split("_")[1])
                elif "barline" in r or "repeat" in r:
                    takt = []
                elif _note(seq[i]):
                    takt.append(seq[i])
            for hand in (0, 1):
                noten = [seq[i] for i in g if _note(seq[i]) and _hand(seq[i]) == hand]
                if len(noten) == 1 and hand in mitte and getattr(noten[0], "lage", None) is not None:
                    reihe[hand].append([noten[0], noten[0].lage.stufe, None, mitte[hand], tonart, takt])
                elif noten:
                    reihe[hand].append(None)
                if not noten or hand not in mitte or any("G" in s.rhythm or getattr(s, "lage", None) is None or getattr(s, "schlag", False)
                                                         or getattr(s, "kopfform", None) == "cluster" for s in noten):
                    continue
                sy = noten[0].lage.system
                da = sorted(spalte.get(id(noten[0]), ()), key=lambda q: -q[1])
                stufen = [2 * (sy.y(q[0], 2) - q[1]) / sy.gap(q[0]) for q in da]
                noten.sort(key=lambda s: s.lage.stufe)
                if len(da) > len(noten) and not any(abs(t - round(t)) > 0.3 for t in stufen):
                    zahl += ergaenze(seq, g, noten, da, stufen, mitte[hand], sy, tonart, takt)
                    continue
                if len(da) != len(noten) or any(abs(t - round(t)) > 0.3 for t in stufen) or any(abs(t - s.lage.stufe) > 4.5 for s, t in zip(noten, stufen)):
                    continue
                if len(noten) == 1:
                    reihe[hand][-1][2] = int(round(stufen[0]))
                for s, q, t in zip(noten, da, stufen):
                    zahl += setze(s, q, int(round(t)), mitte[hand], sy, tonart, takt)
        # Kreuze auf einer Hilfslinie sehen aus wie Sternchen und fehlen oft in der Messung: Liest homr eine Folge gleicher Töne und sitzen
        # alle gemessenen davon (mindestens zwei) einhellig woanders, gilt das für die ganze Folge
        for liste in reihe.values():
            a = 0
            while a < len(liste):
                e = a + 1
                while liste[a] and e < len(liste) and liste[e] and liste[e][1] == liste[a][1] and liste[e][0].lage.system is liste[a][0].lage.system:
                    e += 1
                folge = liste[a:e] if liste[a] else []
                gemessen = [k[2] for k in folge if k[2] is not None]
                if len(gemessen) >= max(2, len(folge) / 4) and len(set(gemessen)) == 1:
                    for s, _, t, m, tonart, takt in folge:
                        if t is None:
                            zahl += setze(s, (s.lage.x, s.lage.system.y(s.lage.x, 2) - gemessen[0] * s.lage.system.gap(s.lage.x) / 2), gemessen[0], m, s.lage.system, tonart, takt)
                a = e
    for seq, i, k in sorted(neu, key=lambda q: q[1], reverse=True):
        seq[i + 1:i + 1] = [EncodedSymbol("chord"), k]
        if getattr(feld, "lagen", None) is not None:
            feld.lagen = list(feld.lagen) + [k.lage]
    return zahl
