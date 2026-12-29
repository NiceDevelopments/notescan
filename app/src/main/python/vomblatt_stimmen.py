"""
Dichte Takte neu aufbauen: Spielt eine Hand zwei Stimmen übereinander, die sich Köpfe teilen, wirft homr sie durcheinander – Köpfe und Tonhöhen
stimmen aber fast immer. Hier wird gelesen wie gedruckt: Die Halsrichtung bestimmt die Stimme, Balken und Fähnchen den Notenwert, und was
untereinander steht, erklingt gleichzeitig. Jede Stimme muss für sich genau in den Takt passen; Tolen kosten etwas, wenn keine Ziffer dasteht.
Stimmen, die eindeutig sind, geben den übrigen die Zeit vor.
"""
import copy

import numpy as np

from vomblatt_fein import _hand

VERHAELTNIS = {3: (2, 3), 5: (4, 5), 7: (4, 7), 52: (2, 5), 4: (3, 4)}   # Tole → (tatsächlich, gedruckt); 52 = fünf Achtel auf ein Viertel, so sticht man auch; 4 = Quartole über den ganzen Dreiertakt
BELEGT = -0.5   # eine gedruckte Ziffer spricht für die Tole
ZU_TEUER = 9.0
WEGE = 500   # so viele Zwischenstände verfolgt die Suche höchstens
ZEIGE = None   # nur zum Prüfen


class Ereignis:
    def __init__(self, x, pause, werte, noten):
        self.fremd, self.zeichen, self.koepfe = False, None, set()
        self.x, self.pause, self.werte, self.noten = x, pause, werte, noten   # werte: {gedruckte Dauer: (Kosten, Schreibweise)}


def _wert(r):
    """gedruckter Wert ohne Tole als „8“ oder „8.“ """
    from vomblatt_takt import _schrift

    w = _schrift(r)
    return f"{w}{'.' if r.endswith('.') else ''}" if w else None


def _dauer(w, einheit):
    d = einheit // int(w.rstrip("."))
    return d * 3 // 2 if w.endswith(".") else d


def _uebersehen(noten, feld, h):
    """
    Köpfe im Bereich dieses Takts, die zu keiner gelesenen Note gehören, aber einen Hals haben: homr hat sie ausgelassen oder im falschen System
    abgelegt. Tonhöhe aus der Lage, Schlüssel aus den Nachbarn, Vorzeichen aus dem Bild oder von derselben Note im Takt.
    """
    import cv2
    from vomblatt_fein import ALTER, Lage, _stufe, _ton, _vor_sehen
    from vomblatt_hals import haelse
    from vomblatt_omr import _ALTER_LIFT

    b = feld.blatt
    ls = b.ls
    if not hasattr(feld, "einzelkoepfe"):
        n, _, st, mi = cv2.connectedComponentsWithStats((np.asarray(b.koepfe) > 0).astype(np.uint8), connectivity=8)
        feld.einzelkoepfe = [(float(mi[i][0]), float(mi[i][1])) for i in range(1, n) if 0.8 * b.lsx < st[i][2] < 1.8 * b.lsx and 0.7 * ls < st[i][3] < 1.4 * ls]
    da = [s for s in noten if s.rhythm.startswith("note") and getattr(s, "lage", None) is not None and s.lage.sicher]
    if len(da) < 3:
        return []
    x0, x1 = min(s.lage.x for s in da) - 0.8 * ls, max(s.lage.x for s in da) + 3 * ls
    sy = max((s.lage.system for s in da), key=lambda q: sum(s.lage.system is q for s in da))
    alle = getattr(feld, "lagen", None) or [s.lage for s in da]
    x1 = min([x1] + [l.x - ls for l in alle if l.sicher and l.system is sy and l.x > max(s.lage.x for s in da) + 0.5 * ls])
    andere = [q for row in b.rows for q in row if q is not sy]
    out = []
    for x, y in feld.einzelkoepfe:
        if not x0 < x < x1 or any(l.sicher and abs(l.x - x) < 0.8 * b.lsx and abs(l.y - y) < 0.55 * ls for l in alle):
            continue
        weg = max(sy.y(x, 0) - y, y - sy.y(x, 4), 0)
        if weg > 6 * ls or any(max(q.y(x, 0) - y, y - q.y(x, 4), 0) < weg for q in andere):
            continue
        stufe = 2 * (sy.y(x, 2) - y) / sy.gap(x)
        st = int(round(stufe))
        if abs(stufe - st) > 0.4:
            continue
        l = Lage(sy, x, y, True, st)
        if not haelse(feld, l):
            continue
        nah = min((s for s in da if s.lage.system is sy), key=lambda s: abs(s.lage.x - x))
        neu = copy.copy(nah)
        neu.lage, neu.pitch = l, _ton(_stufe(nah.pitch) - nah.lage.stufe + st)
        neu.slur, neu.articulation, neu.rhythm, neu._duration, neu.gefunden = "_", "_", "note_4", None, True
        art, p = _vor_sehen(b, [l], feld.dichte)[0][:2]
        gleich = [s for s in da if s.pitch == neu.pitch and s.lage.x < x]
        neu.lift = _ALTER_LIFT[ALTER[art]] if art in ALTER and p >= 0.8 else gleich[-1].lift if gleich else "_"
        out.append(neu)
    return out


def _gedruckte_pausen(feld, sy, x0, x1):
    """[(x, y, Art, Sicherheit)] aller freien Pausenzeichen am System zwischen x0 und x1, gemessen im Bild"""
    import cv2
    import vomblatt_eye
    from vomblatt_takt import _ohne_linien

    b = feld.blatt
    ls, m = b.ls, (x0 + x1) / 2
    oben, unten = sy.y(m, 0) - 4 * ls, sy.y(m, 4) + 3 * ls
    ink, l0, t0 = _ohne_linien(b, x0, oben, x1, unten)
    if ink is None:
        return []
    zu = cv2.morphologyEx(ink, cv2.MORPH_CLOSE, np.ones((max(3, int(0.35 * ls)), 1), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(zu, connectivity=8)
    bilder, wo = [], []
    for i in range(1, n):
        l, t, w, h, _ = (int(v) for v in st[i])
        if not (0.45 * ls < w < 2.2 * ls and 0.9 * ls < h < 4 * ls):
            continue
        teil = lab[t:t + h, l:l + w] == i
        if (feld.dichte[t0 + t:t0 + t + h, l0 + l:l0 + l + w][teil] > 0.6).mean() > 0.15:
            continue
        stuecke = [[(t, t + h)]]
        if h > 2.5 * ls:   # zwei Pausen dicht übereinander hängen oft zusammen
            zeilen = teil.sum(1)
            a, e = int(0.3 * h), int(0.7 * h)
            q = t + a + int(zeilen[a:e].argmin())
            stuecke.append([(t, q), (q, t + h)])
        for teile in stuecke:
            pp = []
            for o, u in teile:
                maske = lab == i
                maske[:o] = False; maske[u:] = False
                xs = np.flatnonzero(maske.any(0))
                p = vomblatt_eye.patch(255 - 215 * np.where(maske, zu, 0).astype(np.uint8), int(xs[0]), o, int(xs[-1]) + 1, u, b.lsx, ls, **vomblatt_eye.PAUSE)
                pp.append((p, l0 + (xs[0] + xs[-1] + 1) / 2, t0 + (o + u) / 2))
            if all(p is not None for p, _, _ in pp):
                bilder += [p for p, _, _ in pp]
                wo.append([i, [(x, y) for _, x, y in pp]])
    gelesen = iter(vomblatt_eye.lesen("pause", bilder))
    out = {}
    andere = [q for row in b.rows for q in row if q is not sy]

    def fern(q, x, y):
        return max(q.y(x, 0) - y, y - q.y(x, 4), 0)
    for i, orte in wo:
        eigen = all(fern(sy, x, y) <= min((fern(q, x, y) for q in andere), default=99 * ls) for x, y in orte)
        fund = [(x, y, *next(gelesen)[:2]) for x, y in orte]
        if eigen and all(g > (0.75 if len(orte) == 1 else 0.85) and art not in ("nichts", "ganz") for _, _, art, g in fund) and (i not in out or min(q[3] for q in fund) > out[i][0][3]):
            out[i] = fund
    return [q for f in out.values() for q in f]


def _ereignisse(noten, feld, einheit):
    """
    Köpfe und Pausen einer Hand → {„auf“: [...], „ab“: [...], "eins": [...]}. Ein Kopf, den homr zweimal liest, zählt einmal; hat er zwei Hälse,
    gehört er beiden Stimmen.
    """
    from vomblatt_hals import haelse

    ls = feld.blatt.ls
    koepfe, pausen = [], []
    for s in noten:
        l = getattr(s, "lage", None)
        if s.rhythm.startswith("note"):
            if l is None:
                return None
            k = next((k for k in koepfe if abs(k["l"].x - l.x) < 0.3 * ls and abs(k["l"].y - l.y) < 0.3 * ls), None)
            if k:
                k["s"].append(s)
            else:
                koepfe.append({"l": l, "s": [s]})
        elif s.image_coordinates is not None:
            pausen.append((feld.arbeit(s.image_coordinates), s))
    # Ohne eigenen Kopf im Bild und dicht neben einem anderen: erfunden
    koepfe = [k for k in koepfe if k["l"].sicher or not any(q["l"].sicher and abs(q["l"].x - k["l"].x) < 1.5 * ls for q in koepfe)
              and not any(l.sicher and abs(l.x - k["l"].x) < 1.5 * ls for l in feld.lagen)]
    for k in koepfe:
        k["h"] = haelse(feld, k["l"]) if k["l"].sicher else {}

    # Pausen, wie sie dastehen: Lage und Art aus dem Bild, homrs Lesung als zweite Meinung
    systeme = [k["l"].system for k in koepfe]
    sy = max(systeme, key=lambda q: sum(q is z for z in systeme)) if systeme else None
    rr = []
    if sy is not None:
        xs = [k["l"].x for k in koepfe] + [x for (x, _), _ in pausen]
        for x, y, art, g in _gedruckte_pausen(feld, sy, min(xs) - 2.5 * ls, max(xs) + 2.5 * ls):
            rr.append({"x": x, "y": y, "art": art, "s": None})
    for (x, y), s in sorted(pausen, key=lambda q: q[0][0]):
        nah = [q for q in rr if q["art"] and abs(q["x"] - x) < 1.6 * ls and q["s"] is None]
        geteilt = next((q for q in rr if q["art"] and abs(q["x"] - x) < ls and q["s"] is not None and abs(sy.y(q["x"], 2) - q["y"]) < 0.9 * ls), None)
        if nah:
            min(nah, key=lambda q: abs(q["x"] - x) + abs(q["y"] - y))["s"] = s
        elif geteilt is not None:
            geteilt["beide"] = True   # ein Zeichen für beide Stimmen, homr schreibt es jeder einzeln hin
        else:
            rr.append({"x": x, "y": y, "art": None, "s": s})
    muster = next((s for _, s in pausen), None)
    if muster is None:   # nichts da, wovon sich eine Pause abschreiben ließe
        rr = [q for q in rr if q["s"] is not None]
    for q in rr:
        q["ort"], q["klar"] = None, 0.15
        if q["art"]:
            neben = [z["y"] for z in rr if z is not q and z["art"] and abs(z["x"] - q["x"]) < 1.2 * ls]
            hoch = sy.y(q["x"], 2) - q["y"]
            if neben:
                q["ort"], q["klar"] = "auf" if q["y"] < min(neben) else "ab", 2.0
            elif abs(hoch) > 0.2 * ls and not q.get("beide"):
                q["ort"], q["klar"] = "auf" if hoch > 0 else "ab", min(1.6, 0.8 * abs(hoch) / ls)
        elif q["s"] is not None:
            q["ort"] = "ab" if q["s"].position.endswith("2") else "auf"

    def stimme(richtung):
        ff = []
        for k in koepfe:
            if richtung is None or richtung in k["h"] or not k["h"] and any(s.position.endswith("2") == (richtung == "ab") for s in k["s"]):
                ff.append(k)
        ff.sort(key=lambda k: k["l"].x)
        gruppen = []
        for k in ff:
            if gruppen and k["l"].x - gruppen[-1][0]["l"].x < 0.75 * ls:
                gruppen[-1].append(k)
            else:
                gruppen.append([k])
        out = []
        for g in gruppen:
            werte, zeichen, gezaehlt = {}, [], set()

            def dazu(w, kosten):
                d = _dauer(w, einheit)
                if d not in werte or werte[d][0] > kosten:
                    werte[d] = (kosten, w)
            for k in g:
                eigene = [s for s in k["s"] if richtung is None or s.position.endswith("2") == (richtung == "ab")]
                n = k["h"].get(richtung) if richtung else max((q for q in k["h"].values() if q is not None), default=None)
                if n is not None and 1 <= n <= 4:
                    gezaehlt.add(_dauer(str(4 << n), einheit))
                for s in eigene or k["s"]:
                    if getattr(s, "gefunden", False):
                        continue
                    w = _wert(s.rhythm)
                    if w:
                        dazu(w, 0.0 if eigene and len(k["h"]) < 2 or len(eigene) == len(k["s"]) else 0.0 if eigene and len(k["s"]) > 1 else 1.0)
                        if w.endswith("."):
                            dazu(w[:-1], 1.5)
                if n is not None and n <= 4:
                    dazu(str(4 << n), 0.4 if n else 1.0)
                    if n >= 3:   # ein Balken mehr oder weniger ist schnell verzählt
                        dazu(str(2 << n), 1.0)
                if len(k["h"]) and max(q or 0 for q in k["h"].values()) <= 1:   # einzelne Fähnchen zählt die Messung nicht sicher
                    dazu("8", 1.2); dazu("16", 1.4)
                zeichen.append((eigene or k["s"])[0])
            out.append(Ereignis(float(np.mean([k["l"].x for k in g])), False, werte, zeichen))
            out[-1].gezaehlt, out[-1].koepfe = gezaehlt, {id(k) for k in g}
            out[-1].gemessen = gezaehlt | ({einheit // 4} if any(0 in k["h"].values() for k in g) else set())
            # Ohne gemessenen Hals ist nicht klar, welcher Stimme der Kopf gehört: Eine von beiden darf ihn auslassen
            unklar = not any(k["h"] for k in g) or all(len(k["h"]) == 2 and not any(s.position.endswith("2") == (richtung == "ab") for s in k["s"]) for k in g)
            out[-1].weg = 0.7 if richtung is not None and unklar else None
        # Zählt die Messung an zwei Nachbarn dasselbe, hängen sie an denselben Balken: Dann gilt sie vor homrs Schätzung
        for i, e in enumerate(out):
            gleich = e.gezaehlt & set().union(*(out[j].gezaehlt for j in (i - 1, i + 1) if 0 <= j < len(out)))
            if len(e.gezaehlt) == 1 and gleich:
                g = next(iter(gleich))
                # Aus „24“ geht nicht hervor, ob Sechzehntel oder Zweiunddreißigstel gemeint waren; eine glatte Zahl ist verlässlicher
                glatt = all(int(s.rhythm.partition("_")[2].rstrip(".")) in (1, 2, 4, 8, 16, 32, 64) for s in e.noten)
                e.werte = {d: ((0.0 if d == g else k + (0.2 if glatt else 0.6)), w) for d, (k, w) in e.werte.items()}
            elif len(e.gezaehlt) == 1:
                # An der Nachbarnote zählt die Messung genau das, was homr hier liest: Die einzelne Abweichung ist eher verzählt
                def gelesen(x):
                    return {_dauer(_wert(s.rhythm), einheit) for s in x.noten if not getattr(s, "gefunden", False) and _wert(s.rhythm)}
                g = next(iter(e.gezaehlt))
                if g not in gelesen(e) and any(gelesen(e) & gelesen(out[j]) & out[j].gemessen for j in (i - 1, i + 1) if 0 <= j < len(out)) and g in e.werte:
                    e.werte[g] = (max(1.4, e.werte[g][0]), e.werte[g][1])
        for q in rr:
            fremd = richtung is not None and q["ort"] not in (None, richtung)
            werte = {}
            if q["art"]:
                n = int(q["art"][1:])
                w = q["s"] and _wert(q["s"].rhythm)
                werte[_dauer(str(n), einheit)] = (0.0, str(n))
                if n >= 16:   # zwei oder drei Punkte hält das Auge nicht auseinander, homr auch nicht immer
                    werte = {_dauer("16", einheit): (0.1 if w == "32" else 0.0, "16"), _dauer("32", einheit): (0.1 if w == "32" else 0.3, "32")}
                for z in (n // 2, n * 2):
                    if 4 <= z <= 32:
                        werte.setdefault(_dauer(str(z), einheit), (0.8, str(z)))
            w = q["s"] and _wert(q["s"].rhythm)
            if w and _dauer(w, einheit) not in werte:
                werte[_dauer(w, einheit)] = (0.5, w)
            if not werte:
                continue
            if fremd:
                werte = {d: (k + q["klar"], z) for d, (k, z) in werte.items()}
            z = q["s"]
            if z is None:
                z = copy.copy(muster)
            out.append(Ereignis(float(q["x"]), True, werte, [z]))
            out[-1].fremd = fremd
            out[-1].weg = 0.05 if fremd else 1.5 if q["art"] else 0.1
            out[-1].zeichen = None if q.get("beide") else q
        # Steht eine Pause über oder unter einer langen Note, beginnt mit ihr die Figur: die Note zuerst
        noten_x = [e.x for e in out if not e.pause]
        out.sort(key=lambda e: max([x + 0.01 for x in noten_x if 0 <= x - e.x < ls], default=e.x) if e.pause else e.x)
        return out

    return stimme, any(len(k["h"]) == 2 for k in koepfe)


def _loesen(ee, soll, einheit, anker, ls, tole, figuren=()):
    """
    Billigste Zeiteinteilung der Stimme: Liste (Einsatz, Schreibweise, Tole) je Ereignis (None = weggelassen) und ihre Kosten. [anker]: (x, Einsatz)
    der schon gelösten Stimmen. [tole](von, bis, art) = Kosten einer Tole über diese Ereignisse.
    """
    fein = einheit // 256
    beginnt = {(art, w[:i]) for art, w in figuren for i in range(1, len(w) + 1)}

    def anfang(art, werte):
        return werte if (art, werte) in beginnt else None

    def umgebung(e):
        nah = {q for x, q in anker if abs(x - e.x) < 0.55 * ls}
        weiter = {q for x, q in anker if abs(x - e.x) < 1.3 * ls}   # bei Sekunden rückt ein Kopf um eine Kopfbreite zur Seite
        vor = max((q for x, q in anker if x < e.x - 1.3 * ls), default=-1)
        nach = min((q for x, q in anker if x > e.x + 1.3 * ls), default=soll + 1)
        return nah, weiter, vor, nach

    def passt(e, t):
        if t not in gemerkt:
            gemerkt[t] = _passt(e, t)
        return gemerkt[t]

    def _passt(e, t):
        if t in nah or not nah and t in weiter:
            return 0.0
        if nah:
            fern = min(abs(q - t) for q in nah)
            if einheit // 47 < fern <= einheit // 28 and not e.pause:
                return 1.0   # Triole gegen Quintole
            return (0.8 if e.pause else 6.0) if fern > einheit // 47 else 0.3   # Triole gegen Zweiunddreißigstel steht fast übereinander
        if vor < t < nach:
            return 0.0
        if any(q == t and abs(x - e.x) < 2.0 * ls for x, q in anker):
            return 0.3   # bei Sekunden rücken Kopf und Vorzeichen der anderen Stimme zur Seite
        return 0.5 if e.pause else 4.0

    # Zustand: (Zeit, Tole oder None); Tole = (Art, erstes Ereignis, gedruckte Summe, Werte bisher, solange sie eine bekannte Figur beginnen)
    stand = {(0, None): (0.0, None)}
    schritte = []
    for i, e in enumerate(ee):
        neu, gemerkt = {}, {}
        nah, weiter, vor, nach = umgebung(e)

        def merke(z, kosten, her, eintrag):
            if kosten < ZU_TEUER and (z not in neu or neu[z][0] > kosten):
                neu[z] = (kosten, (her, eintrag))
        for (t, tt), (kosten, _) in stand.items():
            if e.weg is not None:
                merke((t, tt), kosten + e.weg, (t, tt), None)
            for d, (k, w) in e.werte.items():
                if tt is None and not e.pause and t + d <= soll and i + 1 < len(ee) and (d >= einheit // 4 or ee[i + 1].pause and ee[i + 1].x - e.x < 1.2 * ls):
                    # Eine lange Note, über der die Figur gleichzeitig (meist mit einer Pause) beginnt
                    merke((t, None), kosten + k + passt(e, t) + (0.8 if ee[i + 1].x - e.x < 1.2 * ls else 2.0), (t, None), (t, w, 0, None))
                if tt is None:
                    starts = {t}
                    if not e.pause:
                        starts |= {q for q in nah if q > t}
                    for s in starts:
                        z = kosten + k + passt(e, s) + (0.0 if s == t else 1.2)
                        if s + d <= soll and s % fein == 0:
                            merke((s + d, None), z, (t, tt), (s, w, 0, None))
                        for art, (zaehler, nenner) in VERHAELTNIS.items():
                            if art == 4 and (s or soll % 3):
                                continue
                            if s % fein == 0 and d * zaehler % nenner == 0 and s + d * zaehler // nenner <= soll:
                                merke((s + d * zaehler // nenner, (art, i, d, anfang(art, (-d if e.pause else d,)))), z, (t, tt), (s, w, art, None))
                else:
                    art, erst, summe, bisher = tt
                    zaehler, nenner = VERHAELTNIS[art]
                    ende = t + d * zaehler // nenner
                    if d * zaehler % nenner or ende > soll:
                        continue
                    z = kosten + k + passt(e, t)
                    summe += d
                    folge = bisher and anfang(art, bisher + (-d if e.pause else d,))
                    lang = summe * zaehler // nenner
                    if art == 4 and lang == soll:
                        merke((ende, None), z + tole(erst, i, art, folge, 0, ende), (t, tt), (t, w, art, erst))
                    elif art != 4 and summe * zaehler % nenner == 0 and einheit % lang == 0 and (einheit // lang) & (einheit // lang - 1) == 0 and lang >= einheit // 16:
                        merke((ende, None), z + tole(erst, i, art, folge, ende - lang, ende) + (0.0 if (ende - lang) % lang == 0 else 2.0), (t, tt), (t, w, art, erst))
                    if lang < (soll if art == 4 else einheit // 2):
                        merke((ende, (art, erst, summe, folge)), z, (t, tt), (t, w, art, None))
        schritte.append(neu)
        stand = neu
        if len(neu) > WEGE:   # aussichtslose Wege fallen früh weg
            grenze = sorted(k for k, _ in neu.values())[WEGE]
            stand = {z: v for z, v in neu.items() if v[0] < grenze or v[0] <= grenze and z[1] is None}
        if not stand:
            return None
    ziel = [(k + (0.0 if t == soll else 1.5), (t, tt)) for (t, tt), (k, _) in stand.items() if tt is None and (t == soll or anker and t < soll)]
    if not ziel:
        return None
    kosten, z = min(ziel)
    if kosten >= ZU_TEUER:
        return None
    out = []
    for neu in reversed(schritte):
        her, eintrag = neu[z][1]
        out.append(eintrag); z = her
    return kosten, out[::-1]


def plan_von(plan, i):
    return next((q[0] for q in plan[i:] if q is not None), 0)


def _kurz(e):
    """die naheliegendsten gedruckten Werte dieses Ereignisses"""
    k = min(q[0] for q in e.werte.values())
    return [d for d, q in e.werte.items() if q[0] == k]


def aufbauen(gruppen, soll, feld, einheit):
    """Wie [_aufbauen]; steht die Tolenziffer nur bei der ersten Figur, gilt sie für die gleichen Figuren danach mit"""
    if not hasattr(feld, "figuren"):
        feld.figuren = set()
    for _ in range(3):
        vorher = len(feld.figuren)
        neu = _aufbauen(gruppen, soll, feld, einheit)
        if len(feld.figuren) == vorher:
            break
    return neu


def ohne_ergaenzte(gruppen, soll, feld, einheit):
    """Letzter Versuch: Vielleicht war ein ergänzter Kopf gar keiner und hat die Einteilung verdorben"""
    return _aufbauen(gruppen, soll, feld, einheit, ergaenzen=False)


def _aufbauen(gruppen, soll, feld, einheit, ergaenzen=True):
    """(Beschreibung, neue Gruppen) oder None. Die Zeichen selbst werden erst bei Erfolg verändert."""
    from vomblatt_takt import _dreien_der_seite, _echte_laenge, _schrift, _ziffer3

    ls = feld.blatt.ls
    alle = [s for g in gruppen for s in g]
    klang = [s for s in alle if s.rhythm.startswith(("note", "rest")) and "G" not in s.rhythm and not s.rhythm.endswith("m")]
    if not klang:
        return None
    haende = {h: [s for s in klang if _hand(s) == h] for h in (0, 1)}
    # je Hand mögliche Aufteilungen: nach Halsrichtung oder alles eine Stimme
    offen = {}
    for h, noten in haende.items():
        if not noten:
            continue
        gefunden = _uebersehen(noten, feld, h) if ergaenzen else []
        if len(gefunden) * 3 > len(noten):   # hier hat homr die Zeile gar nicht gelesen
            return None
        noten += gefunden
        klang += gefunden
        e = _ereignisse(noten, feld, einheit)
        if e is None:
            return None
        stimme, geteilt = e
        zwei = {r: stimme(r) for r in ("auf", "ab")}
        zwei = {r: q for r, q in zwei.items() if any(not x.pause for x in q)}
        moeglich = []
        if len(zwei) == 2:
            moeglich.append(zwei)
        if not geteilt:
            moeglich.append({"eins": stimme(None)})
        offen[h] = moeglich
    systeme = {h: {id(s.lage.system): s.lage.system for s in q if getattr(s, "lage", None) is not None}.values() for h, q in haende.items()}

    def naechstes(x, y):
        """das System, zu dem ein Zeichen neben den Linien gehört"""
        fern = [(max(sy.y(x, 0) - y, y - sy.y(x, 4), 0.0), sy) for q in systeme.values() for sy in q]
        d, sy = min(fern, key=lambda q: q[0], default=(0.0, None))
        return sy if d < 7 * ls else None

    ziffern = [(f["art"], (f["l"] + f["r"]) / 2, naechstes((f["l"] + f["r"]) / 2, (f["t"] + f["b"]) / 2)) for f in getattr(feld, "funde", None) or () if f["art"].startswith("zahl")]

    def tole(h, ee):
        merk = {}

        def kosten(a, b, art, werte, von, bis):
            if bis is not None and (art, werte) in feld.figuren and len(werte) >= 4:   # „Viertel, Achtel“ allein sagt nichts
                return -1.5   # dieselbe Figur stand schon mit Ziffer da: Das wiegt mehr als ein unsicher gezählter Balken
            if any(q[0] == h and q[1] == art and q[2] == von and bis == q[3] for q in tolen):
                return min(0.0, allein(a, b, art, werte))
            return allein(a, b, art, werte)

        def allein(a, b, art, werte):
            if (a, b, art) in merk:
                return merk[a, b, art]
            x0, x1 = ee[a].x, ee[b].x
            weit = max(x1 - x0, ls)
            mitte = (x0 + 0.1 * weit, x1 + 0.12 * weit)
            krumm = sum(any(int(s.rhythm.partition("_")[2].rstrip(".") or 0) % (99 if art == 4 else 3 if art == 3 else 5 if art in (5, 52) else 7) == 0 for s in e.noten) for e in ee[a:b + 1])
            k = 2.0 if krumm * 2 < b - a + 1 else 1.0
            if art == 7:
                k += 1.5   # selten; ohne Ziffer fast immer eine verlesene Sextole
            if art == 3 and tuple(_schrift(e.noten[0].rhythm) for e in ee[a:b + 1]) in getattr(feld, "muster", ()):
                k = min(k, 0.5)
            if werte is not None and (art, werte) in feld.figuren:
                k = min(k, 0.2)
            zahlen = ("zahl6",) if art == 3 else ("zahl5",) if art in (5, 52) else ("zahl4",) if art == 4 else ("zahl7",)
            for sy in systeme[h]:
                sechs = b - a == 5 and len({next(iter(_kurz(e))) for e in ee[a:b + 1]}) == 1   # über sechs gleichen Zeichen stünde eine 6
                if art == 3 and not sechs and _ziffer3(feld, sy, mitte):
                    k = 2 * BELEGT   # die 3 liest die Seite selbst nach, sie irrt praktisch nie
                m = (x0 + x1) / 2
                if any(z in zahlen and mitte[0] <= zx <= mitte[1] and bei is sy for z, zx, bei in ziffern):
                    k = BELEGT
            merk[a, b, art] = k + (0.6 if art == 52 else 0.0)
            if art == 4 and k == 2.0 and b - a == 3 and len({next(iter(_kurz(e))) for e in ee[a:b + 1]}) == 1:
                merk[a, b, art] = 1.5   # vier gleiche Zeichen über den ganzen Dreiertakt
            if art in (3, 5) and k == 2.0 and b - a == (5 if art == 3 else 4) and len({next(iter(_kurz(e))) for e in ee[a:b + 1]}) == 1:
                merk[a, b, art] = 1.0 if art == 3 else 1.2   # sechs oder fünf gleiche Zeichen auf eine Zählzeit stehen oft ohne Ziffer
            return merk[a, b, art]
        return kosten

    def rechnen(h, ee, anker):
        voll = tole(h, ee)
        f = _loesen(ee, soll, einheit, anker, ls, voll, feld.figuren)
        # Läuft die ganze Stimme in Tolen, ist nur die erste überraschend
        g = None if f is not None and f[0] <= 2.1 else _loesen(ee, soll, einheit, anker, ls, lambda *q: min(voll(*q), 0.6 if q[2] == 3 else 9.0), feld.figuren)
        return (g[0] + 1.5, g[1]) if g is not None and (f is None or g[0] + 1.5 < f[0]) else f

    def benutzt(ee, plan):
        return {id(e.zeichen) for e, p in zip(ee, plan) if e.zeichen is not None and p is not None}

    def ohne(ee, weg):
        """dieselbe Stimme, aber Pausen, die schon der anderen gehören, stehen ihr nicht mehr frei"""
        out = []
        for e in ee:
            if e.zeichen is not None and id(e.zeichen) in weg:
                e = copy.copy(e)
                e.werte, e.weg = {d: (k + 1.2, w) for d, (k, w) in e.werte.items()}, 0.0
            out.append(e)
        return out

    def anker_von(teile):
        return [(e.x, p[0]) for _, _, ee, plan, _ in teile for e, p in zip(ee, plan) if p is not None and not e.pause]

    anker, fertig, summe, tolen = [], [], 0.0, []
    while offen:
        best = None
        for h, moeglich in offen.items():
            for m in moeglich:
                for r, ee in m.items():
                    f = rechnen(h, ee, anker)
                    if f is None:
                        continue
                    # Wer viel mitbringt und wenig kostet, gibt die Zeit vor
                    guete = max(f[0], 0.0) - 0.25 * sum(p is not None and not x.pause for x, p in zip(ee, f[1]))
                    if best is None or guete < best[0]:
                        best = guete, h, m, r, ee, f
        if best is None:
            return None
        _, h, m, r, ee, (kosten, plan) = best
        erste = next((q for q in fertig if q[0] == h), None)
        if erste is not None and benutzt(ee, plan) & benutzt(erste[2], erste[3]):
            # Beide Stimmen nehmen dieselbe Pause: Eine muss ohne sie auskommen, die billigere Lösung gilt
            b = rechnen(h, ohne(ee, benutzt(erste[2], erste[3])), anker)
            a = rechnen(h, ohne(erste[2], benutzt(ee, plan)), anker_von(q for q in fertig if q is not erste))
            wahl = [(b[0] + erste[4], erste[3], b[1], erste[4], b[0])] if b else []
            if a:   # mit der neuen Zeiteinteilung der ersten Stimme muss auch diese neu gerechnet werden
                rest = [(*erste[:3], a[1], a[0]) if q is erste else q for q in fertig]
                c = rechnen(h, ohne(ee, benutzt(erste[2], a[1])), anker_von(rest))
                wahl += [(a[0] + c[0], a[1], c[1], a[0], c[0])] if c else []
            if wahl:
                _, plan1, plan, kosten1, kosten = min(wahl, key=lambda q: q[0])
                fertig[fertig.index(erste)] = (h, erste[1], erste[2], plan1, kosten1)
                summe += kosten1 - erste[4]
                anker = anker_von(fertig)
                if ZEIGE:
                    ZEIGE(h, erste[1], erste[2], plan1, kosten1)
        summe += kosten
        fertig.append((h, r, ee, plan, kosten))
        if ZEIGE:
            ZEIGE(h, r, ee, plan, kosten)
        anker += [(e.x, p[0]) for e, p in zip(ee, plan) if p is not None and not e.pause]
        von = None
        for p in [q for q in plan if q is not None] + [None]:
            if von is not None and (p is None or p[2] != von[1] or (p[0] - von[0]) % (einheit // 4) == 0):
                tolen.append((h, von[1], von[0], p[0] if p is not None else soll)); von = None
            if p is not None and p[2] and von is None:
                von = p[0], p[2]
        rest = {q: e for q, e in m.items() if q != r}
        if rest:
            offen[h] = [rest]
        else:
            del offen[h]
    for h, _, ee, plan, _ in fertig:   # Figuren mit Ziffer merken: Sie gelten für die übrigen Takte der Seite mit
        teuer = tole(h, ee)
        for i, q in enumerate(plan):
            if q is not None and q[3] is not None:
                werte = tuple((-1 if ee[j].pause else 1) * _dauer(plan[j][1], einheit) for j in range(q[3], i + 1) if plan[j] is not None)
                if len(set(map(abs, werte))) > 1 and teuer(q[3], i, q[2], werte, plan_von(plan, q[3]), None) <= 0:
                    feld.figuren.add((q[2], werte))
    if summe > 1.5 + 0.12 * sum(len(ee) for _, _, ee, _, _ in fertig):
        return None

    gespielt = set().union(*(e.koepfe for _, _, ee, plan, _ in fertig for e, p in zip(ee, plan) if p is not None))
    if any(e.koepfe - gespielt for _, _, ee, _, _ in fertig for e in ee):
        if ZEIGE:
            print("   Kopf ohne Stimme")
        return None   # ein Kopf gehörte am Ende keiner Stimme

    if len({(q[0], q[1]) for q in fertig}) == len({q[0] for q in fertig}) and not any(p is not None and p[2] for q in fertig for p in q[3]):
        # Ein schlichter Takt, je Hand eine Stimme und keine Tole: Da liest homr die Notenwerte sicher, es fehlt etwas anderes. Lieber offen lassen
        for _, _, ee, plan, _ in fertig:
            for e, p in zip(ee, plan):
                if p is not None and not e.pause:
                    gelesen = {_wert(s.rhythm) for s in e.noten if not getattr(s, "gefunden", False)}
                    if gelesen and p[1] not in gelesen and all(w and int(w.rstrip(".")) in (1, 2, 4, 8, 16, 32, 64) for w in gelesen):
                        return None

    # Eine gedruckte Tolenziffer, die keine Tole erklärt: Dann stimmt die Einteilung nicht
    arten = {"zahl5": (5, 52), "zahl6": (3,), "zahl7": (7,), "zahl9": (), "zahl3": (3,)}
    x0, x1 = (f(e.x for _, _, ee, _, _ in fertig for e in ee) for f in (min, max))
    ziffern = [(f["art"], (f["l"] + f["r"]) / 2, (f["t"] + f["b"]) / 2) for f in getattr(feld, "funde", None) or () if f["art"] in arten]
    for zahl, x, y in ziffern + [("zahl3", x, y) for x, y in _dreien_der_seite(feld)]:
        if not x0 < x < x1 or not any(sy.y(x, 0) - 5 * ls < y < sy.y(x, 4) + 5 * ls for q in systeme.values() for sy in q):
            continue
        erklaert = False
        for _, _, ee, plan, _ in fertig:
            for i, p in enumerate(plan):   # eine 4 kennt das Auge nicht und meldet sie als andere Ziffer
                if p is not None and p[3] is not None and (p[2] == 4 or p[2] in arten[zahl]):
                    erklaert = erklaert or ee[p[3]].x - ls < x < ee[i].x + 1.5 * ls
        if not erklaert:
            if ZEIGE:
                print("   Ziffer ohne Tole", zahl, round(x), round(y))
            return None

    # Zeichen neu ausstellen
    zeiten = {}
    vergeben = set()
    for h, r, ee, plan, _ in fertig:
        ort = ("upper", "lower")[h] + ("2" if r == "ab" and sum(q[0] == h for q in fertig) == 2 else "")
        for e, p in zip(ee, plan):
            if p is None:
                continue
            t, w, art, _ = p
            zahl = int(w.rstrip("."))
            if art:
                zaehler, nenner = VERHAELTNIS[art]
                if art == 4:   # vier Viertel über drei Schläge klingen wie vier punktierte Achtel
                    if w.endswith("."):
                        return None
                    zahl, w = 2 * zahl, w + "."
                else:
                    zahl = zahl * nenner // zaehler
            if not e.pause and not art:
                # Klingt eine Note über die nächste ihrer Stimme hinweg, hält die Schreibweise das nur aus, wenn dort gleich eine Pause steht
                danach = min((q[0] for q in plan if q is not None and q[0] > t), default=soll)
                zugleich = any(q is not None and q is not p and q[0] == t for q in plan)
                if t + _dauer(w, einheit) > danach and not zugleich:
                    lang = danach - t
                    if einheit % lang == 0 and (einheit // lang) & (einheit // lang - 1) == 0:
                        w = str(einheit // lang)
                    elif 3 * einheit % (2 * lang) == 0 and (3 * einheit // (2 * lang)) & (3 * einheit // (2 * lang) - 1) == 0:
                        w = f"{3 * einheit // (2 * lang)}."
                    else:
                        return None
                    zahl = int(w.rstrip("."))
            for s in e.noten:
                q = copy.copy(s)
                if id(s) in vergeben:
                    q.slur, q.articulation = "_", "_"
                vergeben.add(id(s))
                q.rhythm = ("rest_" if e.pause else "note_") + str(zahl) + ("." if w.endswith(".") else "")
                q.position, q._duration = ort, None
                zeiten.setdefault(t, []).append(q)
                if not e.pause:
                    zeiten.setdefault(("alt", id(s)), t)
    # Die Ganztaktpause einer schweigenden Hand bleibt stehen, auch wenn sie in keiner Stimme aufgeht
    for q in haende.values():
        if len(q) == 1 and getattr(q[0], "ganzer_takt", False) and id(q[0]) not in vergeben:
            zeiten.setdefault(0, []).append(q[0])
    # Was keine Dauer hat (Schlüssel, Lautstärke, Vorschläge), bleibt vor der Note, vor der es stand
    neu, vor, wartend = [], {}, []
    for g in gruppen:
        stumm = [s for s in g if s not in klang or not any(s is q for q in klang)]
        t = min((zeiten[("alt", id(s))] for s in g if ("alt", id(s)) in zeiten), default=None)
        if stumm:
            wartend.append(stumm)
        if t is not None:
            vor.setdefault(t, []).extend(wartend); wartend = []
    for t in sorted(k for k in zeiten if isinstance(k, int)):
        neu += vor.get(t, []) + [zeiten[t]]
    neu += wartend
    if _echte_laenge(neu) != soll:
        if ZEIGE:
            print("   Länge", _echte_laenge(neu) / einheit, [(k / einheit, [(q.rhythm, q.position) for q in v]) for k, v in sorted((z for z in zeiten.items() if isinstance(z[0], int)))])
        return None
    return f"neu aufgebaut ({summe:.1f})", neu
