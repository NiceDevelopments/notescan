"""
Verzierungen und Spielzeichen an der Note nachsehen: Richtung des Doppelschlags, Prall oder Mordent, Vorzeichen und Wellenlinie am
Triller, durchgestrichene Vorschläge, Schrägbalken beim Tremolo, Arpeggio abwärts, Glissando, kurze und lange Fermaten.

homr kennt nur „turn“, „mordent“, „trill“, „tremolo“ und verwechselt sie untereinander. Jede Note trägt danach ein Wörterbuch [verz];
[eintragen] übersetzt es in MusicXML. Grundlage ist die genaue Lage der Köpfe (vomblatt_fein.koepfe).
"""
import json
import sys

import numpy as np

from vomblatt_fein import _gruppen, _hand, _note, _striche

ORN = {
    "doppelschlag": "turn", "doppelschlag_um": "inverted-turn", "doppelschlag_strich": "inverted-turn",
    "prall": "inverted-mordent", "mordent": "mordent", "prall_lang": "inverted-mordent-long", "triller": "trill-mark",
}
FAMILIE = ("turn", "mordent", "trill")
SCHRIFT = {"kreuz": "sharp", "be": "flat", "aufloes": "natural"}


def _verz(s):
    if getattr(s, "verz", None) is None:
        s.verz = {}
    return s.verz


def _hat(s, was):
    return was in (s.articulation or "").split("_")


class Ort:
    """alle Noten einer Gruppe (Akkord) in einer Hand"""
    def __init__(self, noten):
        self.noten = noten
        self.x = float(np.median([s.lage.x for s in noten]))
        self.oben = min(s.lage.y for s in noten); self.unten = max(s.lage.y for s in noten)
        self.system = noten[0].lage.system
        self.sicher = any(s.lage.sicher for s in noten)
        self.klein = "G" in noten[0].rhythm

    @property
    def erste(self):
        return self.noten[0]


def orte(seq, a, e):
    """Akkorde einer Notenzeile je Hand, von links nach rechts"""
    out = {0: [], 1: []}
    for g in _gruppen(seq[a:e]):
        for h in (0, 1):
            ns = [seq[a + i] for i in g if _note(seq[a + i]) and _hand(seq[a + i]) == h and getattr(seq[a + i], "lage", None)]
            if ns:
                out[h].append(Ort(ns))
    return out


class Sicht:
    """Arbeitsbild ohne Notenlinien und mit nur dicken Strichen"""
    def __init__(self, blatt):
        import cv2

        self.b = blatt
        ink = blatt.ink
        ls = blatt.ls
        self.dick = cv2.morphologyEx(ink, cv2.MORPH_OPEN, np.ones((max(3, int(round(0.3 * ls))), 1), np.uint8)) > 0
        self.ink = ink > 0

    def laeufe(self, x, y0, y1, dick=True):
        """zusammenhängende dunkle Stücke auf der Senkrechten x zwischen y0 und y1: Liste (Anfang, Ende)"""
        bild = self.dick if dick else self.ink
        H, W = bild.shape
        x = int(round(x)); y0, y1 = int(max(0, y0)), int(min(H, y1))
        if not 0 <= x < W or y1 - y0 < 2:
            return []
        z = np.concatenate([[0], bild[y0:y1, x].astype(np.int8), [0]])
        d = np.diff(z)
        return list(zip(np.flatnonzero(d == 1) + y0, np.flatnonzero(d == -1) + y0))


def _wert(s):
    try:
        return int(s.rhythm.split("_")[1].rstrip(".").rstrip("G"))
    except (IndexError, ValueError):
        return 4


# --- Zeichen über und unter den Noten --------------------------------------------------------------------------------------------------

def _nahe(ort, k, blatt):
    """Abstand eines Kandidaten (l,t,r,b) zum Akkord: waagrecht und senkrecht in Linienabständen, senkrecht + = darüber"""
    cx, cy = (k[0] + k[2]) / 2, (k[1] + k[3]) / 2
    dx = (cx - ort.x) / blatt.lsx
    return dx, (ort.oben - cy) / blatt.ls if cy < ort.oben else -(cy - ort.unten) / blatt.ls


def _genau(ort, blatt):
    """Wo homr eine Verzierung meldet: alles dicht über bzw. unter dem Akkord als ein Bild ansehen (im Foto hängt es oft an der Notenlinie)"""
    from vomblatt_eye import lesen

    ls, lsx = blatt.ls, blatt.lsx
    H, W = blatt.ink.shape
    out, bilder = [], []
    for zw, rand, richtung in ((ort.system.index, min(ort.system.y(ort.x, 0) - 0.24 * ls, ort.oben - 0.7 * ls), -1), (ort.system.index + 1, max(ort.system.y(ort.x, 4) + 0.24 * ls, ort.unten + 0.7 * ls), 1)):
        for tief, weit in ((2.4, 1.7), (4.0, 1.7), (2.4, 1.05)):
            x0, x1 = int(max(0, ort.x - 1.7 * lsx)), int(min(W, ort.x + weit * lsx))
            y0, y1 = (rand - tief * ls, rand) if richtung < 0 else (rand, rand + tief * ls)
            y0, y1 = int(max(0, y0)), int(min(H, y1))
            m = blatt.ink[y0:y1, x0:x1] > 0
            if m.size == 0 or m.sum() < 0.3 * ls * lsx:
                continue
            ys, xs = np.flatnonzero(m.sum(axis=1) > 1), np.flatnonzero(m.sum(axis=0) > 1)
            if len(ys) < 3 or len(xs) < 3:
                continue
            k = (x0 + int(xs[0]), y0 + int(ys[0]), x0 + int(xs[-1]) + 1, y0 + int(ys[-1]) + 1)
            p = blatt.patch(k)
            if p is not None:
                out.append(k + (ort.system.row, zw)); bilder.append(p)
    return [(p, art, k, pr) for (art, p, pr), k in zip(lesen("frei", bilder), out)] if bilder else []


def _halbe_triller(kand, ort, blatt):
    """Wo „tr“ in seine Wellenlinie übergeht, endet das Stück manchmal mitten im r: mit etwas mehr Rand rechts noch einmal ansehen"""
    from vomblatt_eye import lesen

    ls, lsx = blatt.ls, blatt.lsx
    out, bilder = [], []
    for p, art, k, pr in kand:
        if k[4] != ort.system.row or k[5] not in (ort.system.index, ort.system.index + 1) or not 0.2 <= pr.get("triller", 0) < 0.97:
            continue
        dx, dy = _nahe(ort, k, blatt)
        if not (abs(dx) <= 1.3 and 0.6 <= abs(dy) <= 8):
            continue
        for mehr in (0.3, 0.6, 0.9):
            q = (k[0], k[1], int(k[2] + mehr * lsx), k[3])
            b = blatt.patch(q)
            if b is not None:
                out.append(q + tuple(k[4:])); bilder.append(b)
    return [(p, art, k, pr) for (art, p, pr), k in zip(lesen("frei", bilder), out) if art == "triller" and p >= 0.97] if bilder else []


def _zeichen(alle, blatt):
    """Verzierungen aller Zeilen: homrs Angaben berichtigen, klar gesehene ergänzen"""
    kand = blatt.alle
    n = 0
    vergeben = []
    for ort in alle:
        if ort.klein:
            continue
        homr = [w for w in FAMILIE if any(_hat(s, w) for s in ort.noten)]
        ferm = any(_hat(s, "fermata") for s in ort.noten)
        beste = None
        fermate = None
        nah = _genau(ort, blatt) if homr else []
        nah += _halbe_triller(kand, ort, blatt)
        for p, art, k, pr in kand + nah:
            if k[4] != ort.system.row or k[5] not in (ort.system.index, ort.system.index + 1):
                continue
            dx, dy = _nahe(ort, k, blatt)
            if not (abs(dx) <= 1.3 and 0.6 <= abs(dy) <= 8):
                continue
            q = sum(pr.get(a, 0) for a in ORN)
            a = max(ORN, key=lambda a: pr.get(a, 0))
            from vomblatt_zeichen import _groesse

            if q >= (0.7 if homr else 0.97) and (homr or pr.get(a, 0) >= 0.97) and _groesse(blatt, a, k):
                g = q - 0.1 * abs(dx) - 0.05 * abs(dy) + 0.05 * (k[2] - k[0]) / blatt.lsx
                if beste is None or g > beste[0]:
                    beste = (g, a, k, dy)
            if ferm:
                f = max(("fermate", "fermate_kurz", "fermate_lang"), key=lambda a: pr.get(a, 0))
                if pr.get(f, 0) >= 0.9 and (fermate is None or pr[f] > fermate[0]):
                    fermate = (pr[f], f)
        if fermate and fermate[1] != "fermate":
            _verz(ort.erste)["fermate"] = "angled" if fermate[1] == "fermate_kurz" else "square"
        if beste is None:
            # über Tonart, Fingersatz oder Akkordsymbol erfindet homr auf unscharfen Fotos gern Doppelschläge und Mordente
            unklar = any(sum(pr.get(a, 0) for a in ORN) > 0.25 for _, _, _, pr in nah)
            for s in ort.noten:
                if not unklar and (_hat(s, "turn") or _hat(s, "mordent")):
                    _verz(s)["weg"] = ["inverted-turn", "mordent"]
                elif _hat(s, "turn"):
                    _verz(s)["orn"] = "turn"
            continue
        _, a, k, dy = beste
        vergeben.append((ort, a, k, dy, bool(homr)))
    # ein Zeichen gehört nur einer Note – der nächsten; eigene Funde nur, wenn homr dort nichts und kein Nachbar es schon hat
    vergeben.sort(key=lambda v: (not v[4], abs(_nahe(v[0], v[2], blatt)[0])))
    genommen = []
    for ort, a, k, dy, von_homr in vergeben:
        if any(min(k[2], g[2]) > max(k[0], g[0]) and min(k[3], g[3]) > max(k[1], g[1]) for g in genommen):
            continue
        genommen.append(k)
        v = _verz(ort.erste)
        v["orn"] = ORN[a]
        v["_kasten"] = k
        for s in ort.noten[1:]:   # im Akkord hängt homrs Zeichen auch an einem anderen Ton
            if any(_hat(s, w) for w in FAMILIE):
                _verz(s)["weg"] = ["turn", "inverted-turn", "mordent", "trill-mark"]
        n += 0 if von_homr else 1
        for wo, oben in (("oben", True), ("unten", False)):
            z = _kleines_vorzeichen(blatt, ort, k, oben)
            if z:
                v[wo] = z
    return n


def _kleines_vorzeichen(blatt, ort, k, oben):
    """kleines ♯ ♭ ♮ dicht über bzw. unter einer Verzierung, freistehend"""
    from vomblatt_eye import lesen

    ls, lsx = blatt.ls, blatt.lsx
    H, W = blatt.ink.shape
    cx = (k[0] + min(k[2], k[0] + 2.4 * lsx)) / 2   # bei einer Trillerlinie zählt der Anfang
    x0, x1 = int(max(0, cx - 1.3 * lsx)), int(min(W, cx + 1.3 * lsx))
    bilder = []
    # das Zeichen sitzt oft so dicht an der Verzierung, dass beide zusammenhängen: mehrere Schnitthöhen versuchen
    for schnitt in (-0.15, 0.1, 0.35, 0.6, 0.85):
        y0, y1 = (k[1] - 2.2 * ls, k[1] + schnitt * ls) if oben else (k[3] - schnitt * ls, k[3] + 2.2 * ls)
        if not oben and k[3] < ort.oben:
            y1 = min(y1, ort.system.y(cx, 0) - 0.25 * ls)
        y0, y1 = int(max(0, y0)), int(min(H, y1))
        if y1 - y0 < 0.8 * ls:
            continue
        m = blatt.ink[y0:y1, x0:x1] > 0
        # vom Rand der Verzierung aus das zusammenhängende Stück
        z = np.flatnonzero(m.any(axis=1))
        if not len(z):
            continue
        luecke = np.flatnonzero(np.diff(z) > 0.35 * ls)
        z = z[luecke[-1] + 1:] if oben and len(luecke) else z[:luecke[0] + 1] if len(luecke) else z
        s = np.flatnonzero(m[z[0]:z[-1] + 1].any(axis=0))
        l, t, r, b = x0 + int(s[0]), y0 + int(z[0]), x0 + int(s[-1]) + 1, y0 + int(z[-1]) + 1
        if not (0.8 * ls <= b - t <= 2.0 * ls and 0.3 * lsx <= r - l <= 1.3 * lsx and abs((l + r) / 2 - cx) <= 0.9 * lsx):
            continue
        p = blatt.patch((l, t, r, b), 0.62 * ls)   # kleiner gedruckt als vor einer Note
        if p is not None:
            bilder.append(p)
    gut = [(q, art) for art, q, _ in lesen("frei", bilder) if art in SCHRIFT and q >= 0.85] if bilder else []
    return SCHRIFT[max(gut)[1]] if gut else None


def _trillerlinie(blatt, k, system):
    """Wie weit läuft eine Wellenlinie rechts vom Triller? Durchgehende Tinte, niedrig, auf- und abschwingend; None ohne Linie"""
    ls, lsx = blatt.ls, blatt.lsx
    t, b = int(max(0, k[1] - 0.2 * ls)), int(min(blatt.ink.shape[0], k[3] + 0.3 * ls))
    x0 = int(k[2]) + 1
    band = blatt.ink[t:b, x0:] > 0
    if band.size == 0:
        return None
    # ohne Notenlinien (die Wellen liegen dicht darüber)
    sp = np.arange(x0, x0 + band.shape[1]); zl = np.arange(t, b)[:, None]
    for q in range(5):
        band &= np.abs(zl - np.interp(sp, system.xs, system.lines[q])[None]) > 0.2 * ls
    x, ende, luecke, mitten = 0, None, 0, []
    neigung = 0.0
    while x < band.shape[1] and luecke <= 0.8 * lsx:
        ys = np.flatnonzero(band[:, x])
        if len(ys) and ys[-1] - ys[0] <= 1.1 * ls and (not mitten or abs(ys.mean() - np.mean(mitten[-6:])) <= 0.6 * ls):
            ende, luecke = x, 0; mitten.append(float(ys.mean()))
        else:
            luecke += 1
        x += 1
    if ende is None or ende < 2.5 * lsx or len(mitten) < 0.8 * ende:
        return None
    m = np.array(mitten); m = m - np.convolve(np.pad(m, 8, mode="edge"), np.ones(17) / 17, mode="valid")
    if m.std() < 0.05 * ls or int((np.diff(np.sign(m)) != 0).sum()) < 1.2 * ende / lsx:   # gerade Linie: keine Trillerlinie
        return None
    return x0 + ende


def _trillerlinien(folgen, blatt):
    n = 0
    for f in folgen:
        for i, ort in enumerate(f):
            v = getattr(ort.erste, "verz", None) or {}
            if v.get("orn") != "trill-mark" or "_kasten" not in v:
                continue
            ende = _trillerlinie(blatt, v["_kasten"], ort.system)
            if ende is None:
                continue
            unter = [o for o in f[i:] if o.x <= ende - 0.3 * blatt.lsx]
            letzte = unter[-1] if unter else ort
            n += 1
            _verz(ort.erste).setdefault("linie", []).append(["start", n])
            _verz(letzte.erste).setdefault("linie", []).append(["stop", n])
            for o in unter[1:]:   # homr sieht die Wellen als weitere Triller
                if "_kasten" not in (getattr(o.erste, "verz", None) or {}):
                    for s in o.noten:
                        _verz(s)["weg"] = ["trill-mark"]
    return n


# --- Vorschläge --------------------------------------------------------------------------------------------------------------------------

def _durchgestrichen(sicht, ort):
    """Schrägstrich durch Hals und Fähnchen eines einzelnen Vorschlags: steigt von links unten nach rechts oben – das Fähnchen fällt"""
    b = sicht.b
    ls, lsx = b.ls, b.lsx
    H, W = sicht.ink.shape
    for hoch in (True, False):
        y0, y1 = (ort.oben - 2.6 * ls, ort.oben - 0.75 * ls) if hoch else (ort.unten + 0.75 * ls, ort.unten + 2.6 * ls)
        hals = ort.x + (0.35 if hoch else -0.35) * lsx
        lang, hx = max((sum(e - a for a, e in sicht.laeufe(x, y0, y1, dick=False)), x) for x in np.arange(hals - 0.35 * lsx, hals + 0.4 * lsx, 1.0))
        if lang < 0.6 * (y1 - y0):
            continue
        linien = [ort.system.y(hx, k) for k in range(5)]
        links, rechts = np.arange(-0.34 * lsx, -0.15 * lsx, 0.7), np.arange(0.12 * lsx, 0.66 * lsx, 0.7)

        def anteil(dx, y, st):
            """Tinte auf der Geraden; Punkte auf Notenlinien zählen nicht. None, wenn nichts zu beurteilen ist"""
            ys = y - st * dx
            frei = np.array([min(abs(q - z) for z in linien) > 0.17 * ls for q in ys])
            if frei.sum() < 2:
                return None
            xi, yi = np.clip(np.round(hx + dx[frei]).astype(int), 0, W - 1), np.clip(np.round(ys[frei]).astype(int), 0, H - 1)
            return float(sicht.ink[yi, xi].mean())

        for y in np.arange(y0, y1, 1.0):
            for st in (0.6 * ls / lsx, 0.85 * ls / lsx, 1.1 * ls / lsx):
                r = anteil(rechts, y, st)
                if r is None or r < 0.9:
                    continue
                l = anteil(links, y, st)
                if l is None or l >= 0.6:
                    # Strich, nicht Fläche: ein Stück darüber und darunter ist Papier
                    o, u = anteil(rechts[len(rechts) // 2:], y - 0.42 * ls, st), anteil(rechts[len(rechts) // 2:], y + 0.42 * ls, st)
                    if (o is None or o <= 0.5) and (l is not None or r >= 0.99):
                        return True
    return False


def _vorschlaege(folgen, sicht):
    for f in folgen:
        i = 0
        while i < len(f):
            j = i
            while j < len(f) and f[j].klein:
                j += 1
            if j > i:
                strich = _durchgestrichen(sicht, f[i]) if f[i].sicher else True
                for o in f[i:j]:
                    for s in o.noten:
                        _verz(s)["strich"] = bool(strich)
                i = j
            else:
                i += 1


# --- Tremolo ------------------------------------------------------------------------------------------------------------------------------

def _balken_am_hals(sicht, ort):
    ls, lsx = sicht.b.ls, sicht.b.lsx
    wert = _wert(ort.erste)
    beste = 0
    for hoch in (True, False):
        if wert <= 1:
            x, y0, y1 = ort.x, (ort.oben - 4 * ls if hoch else ort.unten + 0.7 * ls), (ort.oben - 0.7 * ls if hoch else ort.unten + 4 * ls)
        else:
            x, y0, y1 = ort.x + (0.55 if hoch else -0.55) * lsx, (ort.oben - 3.7 * ls if hoch else ort.unten + 0.6 * ls), (ort.oben - 0.6 * ls if hoch else ort.unten + 3.7 * ls)
        zahl = []
        for d in (-0.45, 0.45):
            zahl.append(max(sum(1 for a, e in sicht.laeufe(x + (d + q) * lsx, y0, y1) if e - a <= 0.95 * ls) for q in (-0.1, 0, 0.1)))
        beste = max(beste, min(zahl))
    return beste


def _balken_dazwischen(sicht, a, b):
    """freie Balken zwischen zwei Akkorden (Tremolo hin und her)"""
    ls, lsx = sicht.b.ls, sicht.b.lsx
    if b.x - a.x < 2.2 * lsx:
        return 0
    y0, y1 = min(a.oben, b.oben) - 4 * ls, max(a.unten, b.unten) + 4 * ls
    zahl = []
    for t in (0.4, 0.5, 0.6):
        x = a.x + t * (b.x - a.x)
        linien = [a.system.y(x, k) for k in range(5)]
        zahl.append(sum(1 for p, e in sicht.laeufe(x, y0, y1) if e - p <= 0.95 * ls and (e - p >= 0.42 * ls or min(abs((p + e) / 2 - q) for q in linien) > 0.3 * ls)))
    return int(np.median(zahl))


def _tremolo(folgen, sicht):
    n = 0
    for f in folgen:
        i = 0
        while i < len(f):
            o = f[i]
            if not any(_hat(s, "tremolo") for s in o.noten) or o.klein:
                i += 1
                continue
            nach = f[i + 1] if i + 1 < len(f) else None
            if nach is not None and any(_hat(s, "tremolo") for s in nach.noten) and _wert(o.erste) == _wert(nach.erste) <= 4:
                z = _balken_dazwischen(sicht, o, nach)
                if z:
                    for q, t in ((o, "start"), (nach, "stop")):
                        for s in q.noten:
                            _verz(s)["tremolo"] = [t, min(z, 4)]
                            _verz(s)["typ"] = _wert(s)
                            s.rhythm = s.rhythm.replace(f"note_{_wert(s)}", f"note_{_wert(s) * 2}", 1)   # jede klingt nur halb so lang, wie sie aussieht
                    n += 1
                    i += 2
                    continue
            z = _balken_am_hals(sicht, o)
            wert = _wert(o.erste)
            if wert >= 8:   # eigene Balken der Note abziehen
                z -= {8: 1, 16: 2, 32: 3}.get(wert, 1)
            for s in o.noten:
                if z > 0:
                    _verz(s)["tremolo"] = ["single", int(np.clip(z, 1, 4))]
                else:
                    _verz(s)["weg"] = ["tremolo"]
            i += 1
    return n


# --- Arpeggio, Glissando -------------------------------------------------------------------------------------------------------------------

def _pfeil_unten(sicht, ort):
    """Endet die Wellenlinie links vom Akkord unten in einer Pfeilspitze? Dort ist sie deutlich breiter als sonst"""
    ls, lsx = sicht.b.ls, sicht.b.lsx
    H, W = sicht.ink.shape
    x0, x1 = int(max(0, ort.x - 2.6 * lsx)), int(max(1, ort.x - 0.8 * lsx))
    y0, y1 = int(max(0, ort.oben - 1.0 * ls)), int(min(H, ort.unten + 1.5 * ls))
    if x1 - x0 < 5 or y1 - y0 < 5:
        return False
    m = sicht.ink[y0:y1, x0:x1]
    mx = (x0 + x1) / 2
    linien = [ort.system.y(mx, k) for k in range(5)]
    reihen = [r for r in range(m.shape[0]) if min(abs(y0 + r - z) for z in linien) > 0.2 * ls]
    if len(reihen) < ls:
        return False
    achse = int(np.argmax(np.convolve(m[reihen].sum(axis=0), np.ones(3), mode="same")))   # hier läuft die Wellenlinie
    breit = []
    for r in reihen:
        an = np.flatnonzero(m[r])
        nah = an[np.argmin(np.abs(an - achse))] if len(an) else -99
        if abs(nah - achse) > 0.3 * lsx:
            breit.append(0)
            continue
        l = q = nah
        while l > 0 and m[r, l - 1]:
            l -= 1
        while q < m.shape[1] - 1 and m[r, q + 1]:
            q += 1
        breit.append(q - l + 1)
    breit, reihen = np.array(breit, float), np.array(reihen)
    da = np.flatnonzero(breit)
    if len(da) < 1.2 * ls:
        return False
    unten = reihen >= reihen[da[-1]] - 1.5 * ls
    rest = breit[~unten & (breit > 0)]
    normal = np.median(rest) if len(rest) >= 3 else 0.45 * lsx
    return bool(breit[unten].max() >= max(1.5 * normal, 0.7 * lsx) and (len(rest) < 3 or breit[unten].max() >= 1.25 * rest.max()))


def _arpeggien(alle, sicht):
    n = 0
    for o in alle:
        if len(o.noten) >= 2 and any(_hat(s, "arpeggiate") for s in o.noten) and _pfeil_unten(sicht, o):
            for s in o.noten:
                _verz(s)["arpeggio"] = "down"
            n += 1
    return n


def _gerade(sicht, a, b):
    """Läuft vom Kopf a zum Kopf b ein dünner gerader oder gewellter Strich? Liefert None, „slide“ oder „glissando“"""
    ls, lsx = sicht.b.ls, sicht.b.lsx
    ya, yb = (a.oben + a.unten) / 2, (b.oben + b.unten) / 2
    xa, xb = a.x + 0.95 * lsx, b.x - 0.95 * lsx
    if xb - xa < 1.6 * lsx or abs(yb - ya) < 1.4 * ls:
        return None
    H, W = sicht.ink.shape
    voll = b.x - a.x
    xs = np.arange(int(xa), int(xb) + 1)
    soll = ya + (yb - ya) * (xs - a.x) / voll
    linien = np.array([np.interp(xs, a.system.xs, a.system.lines[k]) for k in range(5)])
    mitten, da, gezaehlt, dicke = [], 0, 0, []
    for i, x in enumerate(xs):
        if not 0 <= x < W:
            return None
        t, u = int(max(0, soll[i] - 0.65 * ls)), int(min(H, soll[i] + 0.65 * ls))
        if np.abs(linien[:, i] - soll[i]).min() < 0.3 * ls:
            continue   # hier kreuzt eine Notenlinie
        gezaehlt += 1
        ys = np.flatnonzero(sicht.ink[t:u, x])
        ys = ys[np.abs(ys[:, None] + t - linien[:, i][None]).min(axis=1) > 0.16 * ls] if len(ys) else ys
        if len(ys) and len(ys) <= 0.65 * ls and ys[-1] - ys[0] <= 0.8 * ls:
            da += 1; mitten.append((x, ys.mean() + t - soll[i])); dicke.append(len(ys))
    if gezaehlt < max(0.8 * lsx, 0.55 * len(xs)) or da < 0.88 * gezaehlt:
        return None
    m = np.array(mitten)
    if abs(np.polyfit(m[:, 0], m[:, 1], 1)[0]) * (xb - xa) > 0.9 * ls:   # läuft nicht von Kopf zu Kopf (Balken, Bogen, Gabel)
        return None
    rest = m[:, 1] - np.polyval(np.polyfit(m[:, 0], m[:, 1], 2), m[:, 0])
    kr = abs(np.polyfit(m[:, 0], m[:, 1], 2)[0]) * ((xb - xa) / 2) ** 2
    if kr > 0.3 * ls:   # gekrümmt: Bogen
        return None
    wechsel = int((np.diff(np.sign(rest)) != 0).sum())
    return "glissando" if rest.std() > 0.06 * ls and wechsel >= 1.2 * (xb - xa) / lsx else "slide"


def _glissandi(folgen, sicht):
    n = 0
    for f in folgen:
        for a, b in zip(f, f[1:]):
            if a.klein or b.klein or not (a.sicher and b.sicher):
                continue
            art = _gerade(sicht, a, b)
            if art is None:
                continue
            n += 1
            _verz(a.erste).setdefault("gliss", []).append([art, "start", n])
            _verz(b.erste).setdefault("gliss", []).append([art, "stop", n])
            for s in a.noten:   # homr hält die Wellen für Triller oder Arpeggio
                if _hat(s, "trill") and "_kasten" not in _verz(s):
                    _verz(s)["weg"] = ["trill-mark"]
            if len(b.noten) == 1:
                _verz(b.erste)["weg"] = ["arpeggiate"]
    return n


def _zaesuren(folgen, blatt):
    from vomblatt_tempo import zaesuren

    n = 0
    for system, x in zaesuren(blatt):
        links = [o for f in folgen for o in f if o.system is system and not o.klein and 0 < x - o.x < 25 * blatt.lsx]
        if links:
            _verz(max(links, key=lambda o: o.x).erste)["zaesur"] = True
            n += 1
    return n


def verzierungen(voices, zeilen_, blatt, balken=()):
    """alles der Reihe nach; liefert eine kurze Übersicht fürs Protokoll"""
    folgen, ganz = [], {}
    for z in zeilen_:
        o = orte(voices[z.vi], z.a, z.e)
        folgen += [o[h] for h in (0, 1) if o[h]]
        for h in (0, 1):
            ganz.setdefault((z.vi, h), []).extend(o[h])
    alle = [o for f in folgen for o in f]
    sicht = Sicht(blatt)
    import vomblatt_ausklang

    striche = _striche(blatt, balken)
    zahl = {}
    for name, fn in (("Zeichen", lambda: _zeichen(alle, blatt)), ("Trillerlinien", lambda: _trillerlinien(folgen, blatt)), ("Vorschläge", lambda: _vorschlaege(folgen, sicht)),
                     ("Glissando", lambda: _glissandi(folgen, sicht)), ("Tremolo", lambda: _tremolo(folgen, sicht)), ("Arpeggio", lambda: _arpeggien(alle, sicht)), ("Zäsuren", lambda: _zaesuren(folgen, blatt)), ("Spielzeichen", lambda: _streicher(alle, blatt)),
                     ("Fingersatz statt Keil", lambda: _ziffern(alle, blatt)),
                     ("Klingen lassen", lambda: vomblatt_ausklang.klingen(ganz.values(), blatt, striche)), ("Fermate am Taktstrich", lambda: vomblatt_ausklang.strichfermaten(folgen, blatt, striche))):
        try:
            k = fn()
            if k:
                zahl[name] = k
        except Exception as e:
            print(f"{name}:", e, file=sys.stderr)
    return zahl or None


STRICH = {"abstrich": "down-bow", "aufstrich": "up-bow", "flageolett": "harmonic", "gestopft": "stopped", "knall": "snap-pizzicato"}
# Breite und Höhe in Linienabständen
STRICH_GROESSE = {"abstrich": (0.9, 2, 0.9, 2), "aufstrich": (0.6, 1.7, 1.3, 2.7), "flageolett": (0.4, 1.1, 0.4, 1.1), "gestopft": (0.7, 1.7, 0.7, 1.7), "knall": (0.7, 1.7, 1, 2.1)}


def _streicher(alle, blatt):
    """Ab- und Aufstrich, Flageolett, gestopft (+), Knall-Pizzicato: frei über (selten unter) der Note"""
    from vomblatt_eye import lesen

    belegt = [f[2][:4] for f in getattr(blatt, "alle", []) if f[1] in ORN and f[0] >= 0.9]
    kand, bilder = [], []
    for k in _stuecke(blatt):
        w, h = (k[2] - k[0]) / blatt.lsx, (k[3] - k[1]) / blatt.ls
        if not (0.4 <= w <= 2 and 0.4 <= h <= 2.8) or any(k[0] < b[2] and k[2] > b[0] and k[1] < b[3] and k[3] > b[1] for b in belegt):
            continue
        p = blatt.patch(k[:4])
        if p is not None:
            kand.append(k); bilder.append(p)
    zahl = 0
    for (art, p, _), k in sorted(zip(lesen("strich", bilder), kand), key=lambda q: -q[0][1]):
        if art == "nichts" or p < 0.985:
            continue
        g = STRICH_GROESSE[art]; w, h = (k[2] - k[0]) / blatt.lsx, (k[3] - k[1]) / blatt.ls
        if not (g[0] <= w <= g[1] and g[2] <= h <= g[3]) or not _frei_daneben(blatt, k):
            continue
        x, y = (k[0] + k[2]) / 2, (k[1] + k[3]) / 2
        nah = [o for o in alle if abs(o.x - x) < 0.8 * blatt.lsx and (0.6 < (o.oben - y) / blatt.ls < 6 or 0.6 < (y - o.unten) / blatt.ls < 3)]
        if not nah:
            continue
        o = min(nah, key=lambda o: min(abs(o.oben - y), abs(o.unten - y)))
        ecken = [float(q) for q in k[:4]]
        blatt.spiel = getattr(blatt, "spiel", []) + [ecken]
        v = _verz(o.erste)
        if STRICH[art] not in v.setdefault("spiel", []):
            v["spiel"].append(STRICH[art]); zahl += 1
            if art == "aufstrich":   # homr hält das V für einen Akzent oder Keil
                for s in o.noten:
                    _verz(s).setdefault("weg", []).extend(["strong-accent", "staccatissimo"])
    return zahl


def _frei_daneben(blatt, k):
    from vomblatt_zeichen import _allein
    return _allein(blatt, k, 0.5)


def _stuecke(blatt):
    """wie vomblatt_zeichen.kandidaten, dazu die kleinen Kreise und Kreuze, die dort zu klein sind"""
    import cv2
    from vomblatt_zeichen import kandidaten

    out = list(kandidaten(blatt))
    n, _, st, _ = cv2.connectedComponentsWithStats(blatt.ink, connectivity=8)
    for x, y, w, h, _a in st[1:]:
        if 0.4 * blatt.lsx <= w <= 1.2 * blatt.lsx and 0.4 * blatt.ls <= h <= 0.85 * blatt.ls:
            if all(not (s.xs[0] < x < s.xs[-1] and s.y(x, 0) - 0.3 * s.ls < y + h and y < s.y(x, 4) + 0.3 * s.ls) for r in blatt.rows for s in r):
                out.append((int(x), int(y), int(x + w), int(y + h), 0, 0))
    return out


def als_text(s):
    v = {k: w for k, w in (getattr(s, "verz", None) or {}).items() if not k.startswith("_")}
    return json.dumps(v) if v else None


NAMEN = {1: "whole", 2: "half", 4: "quarter", 8: "eighth", 16: "16th"}


def eintragen(note, text):
    """[text] (aus als_text) in das MusicXML-Element [note] übersetzen"""
    import xml.etree.ElementTree as ET

    v = json.loads(text)
    nota = note.find("notations")
    if nota is None:
        nota = ET.SubElement(note, "notations")

    def teil(name):
        e = nota.find(name)
        return e if e is not None else ET.SubElement(nota, name)

    def weg(*namen):
        for p in [nota] + [nota.find(q) for q in ("ornaments", "articulations")]:
            if p is not None:
                for e in list(p):
                    if e.tag in namen:
                        p.remove(e)

    if "weg" in v:
        weg(*v["weg"])
    if "orn" in v:
        weg("turn", "inverted-turn", "mordent", "inverted-mordent", "trill-mark")
        lang = v["orn"].endswith("-long")
        e = ET.SubElement(teil("ornaments"), v["orn"].replace("-long", ""))
        if lang:
            e.set("long", "yes")
    for wo, platz in (("oben", "above"), ("unten", "below")):
        if wo in v:
            ET.SubElement(teil("ornaments"), "accidental-mark", placement=platz).text = v[wo]
    for t, n in sorted(v.get("linie", []), key=lambda q: q[0]):
        ET.SubElement(teil("ornaments"), "wavy-line", type=t, number=str(n % 6 + 1))
    if "tremolo" in v:
        weg("tremolo")
        t, k = v["tremolo"]
        ET.SubElement(teil("ornaments"), "tremolo", type=t).text = str(k)
        if t != "single":
            typ = note.find("type")
            if typ is not None:
                typ.text = NAMEN.get(v["typ"], typ.text)
            if note.find("time-modification") is None:
                tm = ET.SubElement(note, "time-modification")
                ET.SubElement(tm, "actual-notes").text = "2"; ET.SubElement(tm, "normal-notes").text = "1"
    if "strich" in v and note.find("grace") is not None:
        note.find("grace").set("slash", "yes" if v["strich"] else "no")
    if v.get("arpeggio"):
        for e in nota.findall("arpeggiate"):
            e.set("direction", v["arpeggio"])
    for art, t, n in sorted(v.get("gliss", []), key=lambda q: q[1] == "start"):
        ET.SubElement(nota, art, type=t, number=str(n % 6 + 1))
    for name in v.get("spiel", []):
        ET.SubElement(teil("technical"), name)
    if v.get("klingen"):
        ET.SubElement(nota, "tied", type="let-ring")
    if "strichfermate" in v:
        note.set("notescan-strichfermate", v["strichfermate"])
    if v.get("zaesur"):
        weg("breath-mark")
        ET.SubElement(teil("articulations"), "caesura")
    if "fermate" in v:
        for e in nota.findall("fermata"):
            e.text = v["fermate"]


# --- Keile und Dächer, die in Wahrheit Fingersätze sind -----------------------------------------------------------------------------------

def _form(blatt, k, oben):
    """Breite an der Notenseite geteilt durch die Breite an der fernen Seite: Ein Keil läuft zur Note spitz zu, ein Dach öffnet sich zu ihr, eine Ziffer ist gleich breit"""
    m = blatt.ink[k[1]:k[3], k[0]:k[2]] > 0
    breit = m.sum(axis=1) if oben else m.sum(axis=1)[::-1]
    q = max(1, len(breit) // 4)
    return float(np.median(breit[-q:])) / max(1.0, float(np.median(breit[:q])))


def _ziffern(alle, blatt):
    """homr liest die 1 über einer Note oft als Keil (die Note klänge dann nur ein Drittel so lang), die 4 als Dach oder Atemzeichen"""
    import cv2

    falsch = ("staccatissimo", "accentStrong", "breathMark")
    orte_ = [(o, {q for s in o.noten for q in (s.articulation or "").split("_") if q in falsch}) for o in alle]
    orte_ = [(o, q) for o, q in orte_ if q]
    if not orte_:
        return 0
    ls, lsx = blatt.ls, blatt.lsx
    _, _, st, _ = cv2.connectedComponentsWithStats(blatt.ink, connectivity=8)
    teile = [(int(x), int(y), int(x + w), int(y + h)) for x, y, w, h, _a in st[1:] if 0.6 * lsx <= w <= 1.3 * lsx and 1.1 * ls <= h <= 1.75 * ls]
    weg, offen, echt = [], [], 0
    for o, was in orte_:
        nah = []
        for k in teile:
            y = (k[1] + k[3]) / 2
            if abs((k[0] + k[2]) / 2 - o.x) < 0.6 * lsx and (0.7 * ls < o.oben - y < 5 * ls or 0.7 * ls < y - o.unten < 5 * ls):
                nah.append(_form(blatt, k, y < o.oben))
        if not nah:
            offen.append((o, was))
        elif all(0.72 <= f <= 1.8 for f in nah):
            weg.append((o, was))
        else:
            echt += 1
    if len(weg) >= 3 and not echt:   # ein Blatt voller Fingersätze: auch die, die an einer Linie hängen
        weg += [(o, was & {"staccatissimo", "accentStrong"}) for o, was in offen]
    for o, was in weg:
        for s in o.noten:
            s.articulation = "_".join(q for q in (s.articulation or "").split("_") if q and q not in was) or "_"
    return len(weg)
