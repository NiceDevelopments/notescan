"""Cluster vom Foto: ein dicker schwarzer Block statt einzelner Köpfe (28.12.2026).

homr liest an seiner Stelle irgendeinen Akkord mit richtigem Notenwert. Der Block selbst sagt, von wo bis wo gedrückt wird; geschrieben werden
wie in MusicXML üblich nur der oberste und der unterste Ton, beide mit der Kopfform „cluster“."""
import copy

import numpy as np


def bloecke(blatt):
    """[(x, oben, unten)] der Blöcke im Arbeitsbild: so breit wie ein Kopf, mindestens zwei Linienabstände hoch, ganz schwarz, gerade Seiten"""
    import cv2
    from vomblatt_schaerfe import _weiss

    ls, lsx = blatt.ls, blatt.lsx
    hell = _weiss(blatt.gray)
    dunkel = (hell < 0.45).astype(np.uint8)
    kern = cv2.morphologyEx(dunkel, cv2.MORPH_OPEN, np.ones((max(3, int(1.7 * ls)), max(3, int(0.75 * lsx))), np.uint8))
    n, bild, st, _ = cv2.connectedComponentsWithStats(kern, connectivity=8)
    out = []
    for i in range(1, n):
        x, y, w, h, f = st[i]
        if 0.75 * lsx <= w <= 1.9 * lsx and 1.7 * ls <= h <= 12 * ls and f >= 0.9 * w * h:
            # Gestapelte Terzen laufen auf weichen Fotos auch zusammen, ihre Seiten sind aber gewellt; die eines Blocks sind gerade
            a, e = max(0, int(x - 0.6 * lsx)), int(x + w + 0.6 * lsx)
            rand = int(0.3 * ls)
            zeilen = hell[y + rand:y + h - rand, a:e]
            breit = np.sort((zeilen < 0.6).sum(axis=1))
            m = int(x + w / 2) - a
            seiten = [zeilen[:, max(0, int(m + d * lsx) - 1):int(m + d * lsx) + 2].mean(axis=1) for d in (-0.42, 0.42)]
            if len(breit) and breit[int(0.1 * len(breit))] >= 0.88 * np.median(breit) and max(float(np.ptp(q)) for q in seiten) < 0.13:
                out.append((x + w / 2, float(y), float(y + h)))
    return out


def lesen(voices, feld):
    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_fein import _gruppen, _hand, _note, _stufe, _ton
    from vomblatt_unscharf import unscharf

    b = feld.blatt
    if unscharf(feld):
        return 0
    alle = bloecke(b)
    if not alle:
        return 0
    # Zu jedem Block der nächste Einsatz: Köpfe gibt es dort keine, an denen sich die Noten festhalten könnten – es zählt, wo homr sie gesehen hat
    folgen = [[[seq[i] for i in g] for g in _gruppen(seq)] for seq in voices]
    paare = []
    for v, gruppen in enumerate(folgen):
        for k, g in enumerate(gruppen):
            noten = [s for s in g if _note(s) and "G" not in s.rhythm and getattr(s, "lage", None) is not None and not getattr(s, "schlag", False)]
            for hand in {_hand(s) for s in noten}:
                eigene = [s for s in noten if _hand(s) == hand]
                sy = eigene[0].lage.system
                orte = [feld.arbeit(s.image_coordinates)[0] for s in eigene if s.image_coordinates is not None] or [s.lage.x for s in eigene]
                sicher = [s.lage.x for s in eigene if s.lage.sicher]
                for n, (x, o, u) in enumerate(alle):
                    if not sy.y(x, 0) - 5 * b.ls < (o + u) / 2 < sy.y(x, 4) + 5 * b.ls:
                        continue
                    weit = abs(float(np.median(orte)) - x) / b.lsx
                    # sitzt die Note sicher auf einem Kopf neben dem Block, gehört sie nicht zu ihm
                    if sicher and min(abs(q - x) for q in sicher) > 0.9 * b.lsx:
                        weit += 0.7
                    if weit < 1.6:
                        paare.append((weit, n, v, k, hand, eigene))
    vergeben, ersetzt = set(), {}
    for weit, n, v, k, hand, eigene in sorted(paare, key=lambda q: q[0]):
        if n in vergeben or (v, k, hand) in ersetzt:
            continue
        vergeben.add(n)
        x, o, u = alle[n]
        sy = eigene[0].lage.system
        gap = sy.gap(x)
        mitte = _stufe(eigene[0].pitch) - eigene[0].lage.stufe
        neu = []
        for y in (u - gap / 2, o + gap / 2):
            stufe = int(round((sy.y(x, 2) - y) / (gap / 2)))
            s = copy.copy(eigene[0])
            s.lage = copy.copy(eigene[0].lage)
            s.pitch, s.lift, s.kopfform = _ton(mitte + stufe), "_", "cluster"
            s.lage.x, s.lage.y, s.lage.stufe, s.lage.sicher = x, y, stufe, True
            neu.append(s)
        ersetzt[(v, k, hand)] = neu
    for (v, k, hand), neu in ersetzt.items():
        folgen[v][k] = [s for s in folgen[v][k] if not _note(s) or _hand(s) != hand or "G" in s.rhythm] + neu
    for v in {q[0] for q in ersetzt}:
        voices[v][:] = []
        for g in folgen[v]:
            for k, s in enumerate(g):
                if k:
                    voices[v].append(EncodedSymbol("chord"))
                voices[v].append(s)
    return len(ersetzt)
