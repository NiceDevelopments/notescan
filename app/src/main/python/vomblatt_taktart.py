"""
Gedruckte Taktarten lesen. homr liest nur den Nenner („/8“), den Zähler schätzt der Erzeuger aus den Taktlängen – in dichter Musik mit
häufigen Wechseln (Skrjabin: 3/4, 9/8, 5/8, 2/8, 3/8) stimmt er oft nicht, und mit ihm jede Rechnung, die auf der Taktlänge beruht.
Hier sieht das Netz „takt“ (vomblatt_eye) beide Ziffern an. Gesucht wird nur, wo eine Taktart stehen kann: am Zeilenanfang und hinter Taktstrichen.
"""
import sys
from fractions import Fraction

import numpy as np

NENNER = {"2", "4", "8", "16"}


def _moeglich(z, n):
    return n in NENNER and z != "16" and not (n == "16" and z in "248") and not (n == "2" and z not in "234569")


def _ohne_striche(blatt):
    """Arbeitsbild ohne Taktstriche: Ein Doppelstrich dicht vor der „5“ liest sich sonst wie eine „16“. Keine Ziffer ist so hoch wie das System."""
    gray = blatt.gray.copy()
    for row in blatt.rows:
        for s in row:
            a, b = int(max(0, s.xs[0])), int(min(gray.shape[1] - 1, s.xs[-1] + 2 * blatt.lsx))
            for x0 in range(a, b, 64):   # stückweise, damit auch gebogene Zeilen stimmen
                x1 = min(b, x0 + 64); m = (x0 + x1) / 2
                y0, y1 = int(s.y(m, 0) + 0.15 * s.ls), int(s.y(m, 4) - 0.15 * s.ls)
                teil = blatt.ink[y0:y1, x0:x1] > 0
                if teil.size == 0:
                    continue
                voll = teil.mean(axis=0) >= 0.93
                for c in np.nonzero(voll)[0]:
                    l, r = c, c
                    while l > 0 and voll[l]:
                        l -= 1
                    while r < len(voll) - 1 and voll[r]:
                        r += 1
                    l, r = max(0, l - 1), min(len(voll) - 1, r + 1)
                    o, u = max(0, y0 - int(s.ls)), y1 + int(s.ls)
                    gray[o:u, x0 + c] = np.maximum(blatt.gray[o:u, x0 + l], blatt.gray[o:u, x0 + r])
    return gray


def finden(blatt, striche):
    """[(Zeile, x, Zähler, Nenner, Güte)]; [striche]: x der Taktstriche je Zeile im Arbeitsbild"""
    from vomblatt_eye import lesen, takt_patch

    getrennt = {}      # Taktart je System, solange die Hände verschiedene haben
    out, lsx, gray = [], blatt.lsx, _ohne_striche(blatt)
    for ri, row in enumerate(blatt.rows):
        if not row:
            continue
        orte = []      # (System, x)
        for si, s in enumerate(row):
            a, b = float(s.xs[0]), float(s.xs[-1])
            raster = np.arange(a + 2 * lsx, b - 0.5 * lsx, 0.35 * lsx)
            nah = raster < a + 20 * lsx
            for x in striche[ri]:
                nah |= (raster > x + 0.7 * lsx) & (raster < x + 6.5 * lsx)
            orte += [(si, float(x)) for x in raster[nah]]
        def ziffern(orte, linie):
            bilder = [takt_patch(gray, x, row[si].y(x, linie), lsx, row[si].gap(x)) for si, x in orte]
            da = [i for i, p in enumerate(bilder) if p is not None]
            erg = [None] * len(orte)
            for i, (_, _, alle) in zip(da, lesen("takt", [bilder[i] for i in da])):
                erg[i] = alle
            return erg
        oben = [(o, e) for o, e in zip(orte, ziffern(orte, 1)) if e is not None and e["nichts"] < 0.5]
        funde = []
        for (o, e), f in zip(oben, ziffern([o for o, _ in oben], 3)):
            if f is None or f["nichts"] >= 0.5:
                continue
            paare = [(min(p, q), z, n) for z, p in e.items() if z != "nichts" for n, q in f.items() if n != "nichts" and _moeglich(z, n)]
            p, z, n = max(paare)
            if p >= (0.99 if n == "16" else 0.5):
                funde.append((o[0], o[1], z, n, p))
        # je System die besten Stellen, dann die Systeme gegeneinander
        beste = []
        for f in sorted(funde, key=lambda f: -f[4]):
            if all(g[0] != f[0] or abs(g[1] - f[1]) > 3 * lsx for g in beste):
                beste.append(f)
        beste.sort(key=lambda f: f[1])
        while beste:
            f = beste.pop(0)
            gruppe = [f] + [g for g in beste if g[0] != f[0] and abs(g[1] - f[1]) < 2 * lsx]
            beste = [g for g in beste if g not in gruppe]
            f = max(gruppe, key=lambda g: g[4])
            arten = {(g[2], g[3]) for g in gruppe if g[4] >= 0.9}
            if len(arten) > 1:
                getrennt = {g[0]: (g[2], g[3]) for g in gruppe if g[4] >= 0.9}
                print("Taktart uneinig in Zeile", ri + 1, gruppe, file=sys.stderr)   # zwei Taktarten übereinander: beide Hände laufen verschieden
                continue
            gleich = [g for g in gruppe if (g[2], g[3]) == (f[2], f[3])]
            if len(gleich) < 2 <= len(row) and f[1] > float(row[f[0]].xs[0]) + 20 * lsx:
                # mitten in der Zeile steht sie in jedem System; nur in einem gilt sie auch nur für diese Hand
                andere = [(si, f[1] + d * lsx) for si in range(len(row)) if si != f[0] for d in (-0.7, -0.35, 0.0, 0.35, 0.7)]
                if getrennt and all(a == (f[2], f[3]) for si, a in getrennt.items() if si != f[0]):
                    getrennt = {}      # die Hände liefen verschieden, jetzt wieder gleich
                    out.append((ri, f[1], f[2], f[3], f[4]))
                    continue
                if not any(e is not None and e["nichts"] < 0.5 for e in ziffern(andere, 1)):
                    print("Taktart nur in einem System:", f, file=sys.stderr)
                    continue
            if len(gleich) >= 2 and f[4] >= 0.8 or f[4] >= (0.95 if len(row) > 1 else 0.9):
                out.append((ri, float(np.median([g[1] for g in gleich])), f[2], f[3], f[4]))
    return sorted(out)


def _klingt(s):
    return s.rhythm.startswith(("note", "rest", "measureRest"))


def _strich(s):
    return "barline" in s.rhythm or s.rhythm.startswith("repeat")


def anwenden(voices, zeilen, feld, funde):
    """Gelesene Taktarten in den Notentext setzen: vorhandene Zeichen berichtigen, übersehene ergänzen – in allen Stimmen im selben Takt"""
    from homr.transformer.vocabulary import EncodedSymbol

    lsx = feld.blatt.lsx

    def ort(s):
        l = getattr(s, "lage", None)
        return l.x if l is not None else feld.arbeit(s.image_coordinates)[0] if s.image_coordinates is not None else None

    def taktzahl(seq, bis):   # wie viele klingende Takte vor dieser Stelle zu Ende sind
        n, da = 0, False
        for s in seq[:bis]:
            if _klingt(s):
                da = True
            elif _strich(s) and da:
                n += 1; da = False
        return n

    wechsel = {}
    for ri, x, z, n, _ in funde:
        for q in zeilen:
            system = next((s for s in q.systeme if s is not None), None)
            if system is None or system.row != ri:
                continue
            seq = voices[q.vi]
            # Auf Noten ist Verlass, die Lage von Pausen gibt homr nur ungefähr an
            note = [i for i in range(q.a, q.e) if seq[i].rhythm.startswith("note") and ort(seq[i]) is not None]
            da = next((i for i in note if ort(seq[i]) > x + 0.5 * lsx), None)
            if da is None:
                da = next((i for i in range(note[-1] + 1 if note else q.a, q.e) if _klingt(seq[i]) and (ort(seq[i]) or 0) > x + 0.5 * lsx
                           and any(_strich(seq[k]) for k in range(note[-1] if note else i, i))), None)
            if da is None:        # am Zeilenende: kündigt nur an, die nächste Zeile zeigt sie wieder
                break
            anfang = next((i + 1 for i in range(da - 1, q.a - 1, -1) if _strich(seq[i])), q.a)
            if any(anfang <= i < da for i in note):
                break             # mitten im Takt
            nach = next(i for i in range(anfang, da + 1) if _klingt(seq[i]))
            wechsel[taktzahl(seq, nach)] = (z, n)
            break
    zahl = 0
    for seq in voices:
        fertig = set()
        i, n, da = 0, 0, False
        while i < len(seq):
            s = seq[i]
            if _klingt(s) and not da:
                da = True
                if n in wechsel and n not in fertig:
                    fertig.add(n)
                    z, nenner = wechsel[n]
                    a = i     # zurück bis zur vorigen Note: dort steht homrs Zeichen, wenn es eines gelesen hat
                    while a > 0 and not _klingt(seq[a - 1]):
                        a -= 1
                    alt = [k for k in range(a, i) if seq[k].rhythm.startswith("timeSignature")]
                    if alt:
                        neu = seq[alt[-1]]
                        for k in reversed(alt[:-1]):
                            del seq[k]; i -= 1
                        neu.rhythm = f"timeSignature/{nenner}"
                    else:
                        neu = EncodedSymbol(f"timeSignature/{nenner}")
                        seq.insert(i, neu); i += 1
                        zahl += 1
                    neu.zaehler = int(z)
            elif _strich(s) and da:
                n += 1; da = False
            i += 1
    if wechsel:
        print("Taktarten gelesen:", " ".join(f"T{k + 1}={z}/{n}" for k, (z, n) in sorted(wechsel.items())), f"({zahl} ergänzt)", file=sys.stderr)
    return zahl


def laenge(s):
    """Taktlänge einer Taktart mit gelesenem Zähler, sonst None"""
    z = getattr(s, "zaehler", None)
    return Fraction(z, int(s.rhythm.split("/")[1])) if z else None


def patch_erzeuger(g):
    """homrs Erzeuger: Wo der Zähler gelesen ist, wird er nicht geschätzt"""
    alt = g.find_division_and_time_signature_nominators

    def finden_(voice):
        teilung, zaehler = alt(voice)
        zeichen = [c.symbols[0] for c in voice if c.symbols and c.symbols[0].rhythm.startswith("timeSignature")]
        versatz = 1 if len(zaehler) > len(zeichen) else 0
        for i, s in enumerate(zeichen):
            l = laenge(s)
            if l is not None and i + versatz < len(zaehler):
                zaehler[i + versatz] = l
        return teilung, zaehler

    g.find_division_and_time_signature_nominators = finden_
