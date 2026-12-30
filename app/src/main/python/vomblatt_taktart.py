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


def _plus(gray, s, x0, x1):
    """Steht zwischen den Ziffern bei x0 und x1 ein Pluszeichen? Ober- oder unterhalb der Notenlinie muss dort ein eigener dunkler Strich mit hellen
    Lücken zu beiden Ziffern stehen – so gemessen auch auf unscharfen Fotos, wo das kleine Zeichen nur noch ein Fleck ist."""
    m = (x0 + x1) / 2
    ls = s.gap(m)
    xs = np.arange(m - 1.0 * ls, m + 1.0 * ls + 1).astype(int)
    if xs[0] < 0 or xs[-1] >= gray.shape[1]:
        return False
    for a, b in ((-0.5, -0.2), (0.2, 0.5)):
        y = s.y(m, 1)
        zeilen = np.arange(int(round(y + a * ls)), int(round(y + b * ls)) + 1)
        if zeilen[0] < 0 or zeilen[-1] >= gray.shape[0]:
            continue
        p = gray[np.ix_(zeilen, xs)].astype(np.float32).mean(axis=0)
        n = len(p)
        mitte = slice(int(0.25 * n), int(0.75 * n) + 1)
        k = mitte.start + int(p[mitte].argmin())
        hell = min(p[max(0, k - int(0.9 * ls)):k + 1].max(), p[k:k + int(0.9 * ls) + 1].max())
        if hell - p[k] >= 24:
            return True
    return False


def _summe(gray, s, x, lsx, lesen, takt_patch):
    """„3+2“ über einem Nenner bei x: Ziffern der Reihe nach mit Pluszeichen dazwischen, das Ganze mittig darüber; sonst None"""
    raster = np.arange(x - 5.5 * lsx, x + 5.5 * lsx, 0.15 * lsx)
    bilder = [takt_patch(gray, u, s.y(u, 1), lsx, s.gap(u)) for u in raster]
    da = [i for i, p in enumerate(bilder) if p is not None]
    treffer = []
    for i, (z, p, _) in zip(da, lesen("takt", [bilder[i] for i in da])):
        if z not in ("nichts", "16", "12") and p >= 0.5:
            treffer.append((p, float(raster[i]), z))
    ziffern = []
    for p, u, z in sorted(treffer, reverse=True):
        if all(abs(u - v) > 1.3 * lsx for _, v, _ in ziffern):
            nah = [(q, w) for q, w, y in treffer if y == z and abs(w - u) < 0.8 * lsx]
            ziffern.append((z, float(np.average([w for _, w in nah], weights=[q for q, _ in nah])), len(nah)))
    ziffern = sorted((z for z in ziffern if z[2] >= 2), key=lambda z: z[1])
    beste = None
    for a in range(len(ziffern)):
        for e in range(a + 2, min(len(ziffern), a + 4) + 1):
            teil = ziffern[a:e]
            if max(max(q for q, w, y in treffer if y == z and abs(w - u) < 0.8 * lsx) for z, u, _ in teil) < 0.95:
                continue
            if abs((teil[0][1] + teil[-1][1]) / 2 - x) > 0.9 * lsx or not all(2.1 * lsx < q[1] - p[1] < 4.5 * lsx for p, q in zip(teil, teil[1:])):
                continue
            if all(_plus(gray, s, p[1], q[1]) for p, q in zip(teil, teil[1:])):
                if beste is None or len(teil) > len(beste):
                    beste = teil
    return [int(z) for z, _, _ in beste] if beste else None


def zusammengesetzt(blatt, gray):
    """[(Zeile, x, Gruppen, Nenner)]: Taktarten wie 3+2/8. Der Nenner steht mittig darunter – dort, wo oben ein Pluszeichen oder nichts Lesbares ist."""
    from vomblatt_eye import lesen, takt_patch

    out, lsx = [], blatt.lsx
    for ri, row in enumerate(blatt.rows):
        funde = []
        for si, s in enumerate(row):
            a, b = float(s.xs[0]), float(s.xs[-1])
            orte = [float(x) for x in np.arange(a + 2 * lsx, b - 0.5 * lsx, 0.3 * lsx)]
            if len(row) == 2 and si == 1:   # beide Hände zeigen sie: unten nur dort nachsehen, wo oben eine steht
                orte = [x for x in orte if any(abs(x - f[1]) < 2.2 * lsx for f in funde)]

            def nenner(orte):
                bilder = [(x, takt_patch(gray, x, s.y(x, 3), lsx, s.gap(x))) for x in orte]
                bilder = [q for q in bilder if q[1] is not None]
                return [(x, alle) for (x, _), (_, _, alle) in zip(bilder, lesen("takt", [p for _, p in bilder]))]
            grob = [x for x, alle in nenner(orte[::2]) if max(alle.get(n, 0) for n in ("4", "8", "16")) > 0.1]   # erst jede zweite Stelle, genau nur um die Treffer
            stellen = [(p, x, n) for x, alle in nenner([x for x in orte if any(abs(x - q) < 0.65 * lsx for q in grob)]) for p, n in [max((v, k) for k, v in alle.items())] if n in ("4", "8", "16") and p >= 0.9]
            weg = []
            for p, x, n in sorted(stellen, reverse=True):
                if any(abs(x - w) < 2 * lsx for w in weg):
                    continue
                weg.append(x)
                g = _summe(gray, s, x, lsx, lesen, takt_patch)
                if g:
                    funde.append((si, x, g, n))
        for si, x, g, n in funde:
            gleich = [f for f in funde if abs(f[1] - x) < 2 * lsx]
            if (len(gleich) >= 2 or len(row) == 1) and all(f[2:] == (g, n) for f in gleich) and gleich[0][0] == si:
                out.append((ri, x, g, n))
    return sorted(out, key=lambda f: f[:2])


def _zweiter_blick(gesehen, x, lsx):
    """Was das Netz an dieser Stelle sonst noch für möglich hält: je Ziffer oben und unten das geometrische Mittel über alle Ausschnitte. Bei einer
    Fehllesung steht die richtige Ziffer fast immer noch mit ein paar Prozent da, bei einer klaren Lesung alles andere bei null."""
    nah = [q[1:] for q in gesehen if abs(q[0] - x) < 1.0 * lsx]
    return tuple({z: float(np.exp(np.mean([np.log(max(q[k][z], 1e-6)) for q in nah]))) for z in nah[0][k] if z != "nichts"} for k in (0, 1)) if nah else None


def finden(blatt, striche):
    """[(Zeile, x, Zähler, Nenner, Güte, zweiter Blick)]; [striche]: x der Taktstriche je Zeile im Arbeitsbild"""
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
        funde, gesehen = [], []
        for (o, e), f in zip(oben, ziffern([o for o, _ in oben], 3)):
            if f is None or f["nichts"] >= 0.5:
                continue
            gesehen.append((o[1], e, f))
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
                    out.append((ri, f[1], f[2], f[3], f[4], _zweiter_blick(gesehen, f[1], lsx)))
                    continue
                if not any(e is not None and e["nichts"] < 0.5 for e in ziffern(andere, 1)):
                    print("Taktart nur in einem System:", f, file=sys.stderr)
                    continue
            if len(gleich) >= 2 and f[4] >= 0.8 or f[4] >= (0.95 if len(row) > 1 else 0.9):
                out.append((ri, float(np.median([g[1] for g in gleich])), f[2], f[3], f[4], _zweiter_blick(gesehen, f[1], lsx)))
    # „3+2/8“: die Lesung einzelner Ziffern an derselben Stelle („2/8“) gilt dann nicht
    for ri, x, g, n in zusammengesetzt(blatt, gray):
        out = [f for f in out if f[0] != ri or abs(f[1] - x) > 5 * lsx]
        out.append((ri, x, "+".join(map(str, g)), n, 1.0, None))
    return sorted(out, key=lambda f: f[:5])


def _klingt(s):
    return s.rhythm.startswith(("note", "rest", "measureRest"))


def _strich(s):
    return "barline" in s.rhythm or s.rhythm.startswith("repeat")


# Zähler, die gedruckt leicht verwechselt werden (Rückmeldung 30.12.2026: Adagio in 3/4 als 8/4, die Wiedergabe schwieg bis zum nächsten Takt)
AEHNLICH = {frozenset(p) for p in (("3", "8"), ("6", "8"), ("9", "8"), ("5", "8"), ("3", "2"), ("3", "5"), ("3", "9"), ("5", "6"), ("6", "9"), ("12", "2"))}
UEBLICH = {"2/2", "3/2", "2/4", "3/4", "4/4", "5/4", "6/4", "3/8", "6/8", "9/8", "12/8"}


def _nach_laenge(z, n, laengen):
    """Zähler, den die gemessenen Taktlängen belegen – [z], solange nichts klar dagegen spricht. Je seltener die gelesene Taktart und je leichter
    die Ziffer zu verwechseln, desto weniger Takte genügen; geht auch nur ein nennenswerter Teil so auf, wie es dort steht, bleibt sie."""
    from collections import Counter

    zaehlt = Counter(l for l in laengen if l)
    zahl, soll = sum(zaehlt.values()), Fraction(sum(int(q) for q in z.split("+")), int(n))
    moeglich = [(m, l) for l, m in zaehlt.items() if l != soll and (l * int(n)).denominator == 1 and l * int(n) >= 2 and _moeglich(str(l * int(n)), n)]
    if not moeglich or "+" in z:
        return z
    m, l = max(moeglich, key=lambda q: (q[0], frozenset((z, str(q[1] * int(n)))) in AEHNLICH))
    neu, stimmt = str(l * int(n)), zaehlt[soll]
    andere = max((k for q, k in zaehlt.items() if q not in (l, soll)), default=0)
    if m >= 5 and m >= 0.6 * zahl and stimmt <= 0.08 * zahl:
        return neu
    leicht = frozenset((z, neu)) in AEHNLICH
    verdacht = leicht or f"{z}/{n}" not in UEBLICH
    if verdacht and f"{neu}/{n}" in UEBLICH and m >= 3 and m >= 0.28 * zahl and m >= 1.5 * andere and stimmt * 6 <= m:
        return neu
    # weit zu lang (8 statt 3): so gut wie kein Takt kommt auch nur in die Nähe – dann genügt auch ein einzelner Takt, der genau als 3 aufgeht
    nah = sum(k for q, k in zaehlt.items() if q >= 0.8 * soll)
    if leicht and soll >= 2 * l and f"{neu}/{n}" in UEBLICH and nah <= 0.1 * zahl and not stimmt and m >= 0.25 * zahl and m > andere:
        return neu
    # Ausschluss (Gideon 30.12.2026): Stimmte die Angabe, hätten die Takte bis zur nächsten dieses Maß. Hat es kein einziger, gilt das häufigste übliche
    if zahl >= 6 and not stimmt and f"{neu}/{n}" in UEBLICH and m >= 3 and m > andere:
        return neu
    return z


def _beginnt_so(z, n, takte, anfang):
    """Geht gleich der erste Takt hinter der Angabe so auf, war sie richtig – und weiter hinten fehlt eher die nächste Angabe (kurzer Einwurf).
    Am Anfang des Blatts müssen es zwei sein: Ein Auftakt ist zufällig so lang wie die falsch gelesene Taktart."""
    soll = Fraction(sum(int(q) for q in z.split("+")), int(n))
    noetig = 2 if anfang else 1
    return len(takte) >= noetig and all(l == soll for l in takte[:noetig])


def _nach_blick(z, n, laengen, blick):
    """(Zähler, Nenner), wenn eine andere Lesung im Bild noch möglich ist UND die Takte genau so lang sind, sonst None. Zwei unabhängige Belege –
    deshalb genügen hier ein, zwei Takte. Die Hürden sind gemessen (Seiten künstlich verschlechtert, 30.12.2026): bei einem einzigen Takt höher."""
    from collections import Counter

    zaehlt = Counter(l for l in laengen if l)
    zahl = sum(zaehlt.values())
    if not blick or not zahl or "+" in z:
        return None
    soll = Fraction(int(z), int(n))
    gleich = zaehlt[soll] > 0
    if gleich and f"{z}/{n}" in UEBLICH:
        return None
    # ein schlichtes 8/8 wird kaum gedruckt und ist so lang wie 4/4 – da genügt wenig
    huerde = 0.002 if (z, n) == ("8", "8") else 0.03 if gleich or zahl == 1 else 0.003
    paare = [(min(1 if a == z else p, 1 if b == n else q), a, b) for a, p in blick[0].items() for b, q in blick[1].items()]
    for p, a, b in sorted(paare, reverse=True):
        if p < huerde:
            break
        if (a, b) == (z, n) or f"{a}/{b}" not in UEBLICH:
            continue
        l = Fraction(int(a), int(b))
        if gleich:            # 8/8 statt 4/4: gleich lang, gedruckt wird so gut wie immer das Übliche
            if l == soll:
                return a, b
        elif 2 * zaehlt[l] >= zahl and zaehlt[l] > max((k for q, k in zaehlt.items() if q != l), default=0):
            return a, b
    return None


def _gegenprobe(voices, wechsel, blicke):
    """
    Auf unscharfen Fotos wird aus der 3 leicht eine 2 oder 8. Haben die Takte ab der gelesenen Angabe eine andere Länge und geht
    keiner so auf, wie es dort stünde, gilt die Länge der Takte.
    """
    from vomblatt_fein import _gruppen, _laenge

    laengen = []           # je Stimme die Länge jedes klingenden Takts, gezählt wie in taktzahl
    for seq in voices:
        liste, takt = [], []
        for g in [[seq[i] for i in g] for g in _gruppen(seq)] + [None]:
            if g is None or any(_strich(s) for s in g):
                if any(_klingt(s) for t in takt for s in t):
                    liste.append(None if any(s.rhythm.startswith("measureRest") or s.rhythm.endswith("m") for t in takt for s in t) else _laenge(takt))
                takt = []
            else:
                takt.append(g)
        laengen.append(liste)
    orte = sorted(wechsel)
    for i, k in enumerate(orte):
        z, n = wechsel[k]
        bis = orte[i + 1] if i + 1 < len(orte) else 10 ** 6
        gemessen = [l for liste in laengen for l in liste[k:bis] if l]
        neu = _nach_blick(z, n, gemessen, blicke.get(k))
        if neu:
            print(f"Taktart {z}/{n}: zweiter Blick und {len(gemessen)} Takte sprechen für {neu[0]}/{neu[1]}", file=sys.stderr)
            wechsel[k] = neu
            continue
        if any(_beginnt_so(z, n, liste[k:bis], k == 0) for liste in laengen):
            continue
        neu = _nach_laenge(z, n, gemessen)
        if neu != z:
            print(f"Taktart {z}/{n} passt nicht zu den Takten ({len(gemessen)} gemessen), es gilt {neu}/{n}", file=sys.stderr)
            wechsel[k] = (neu, n)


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

    wechsel, blicke = {}, {}
    for ri, x, z, n, _, *blick in funde:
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
            k = taktzahl(seq, nach)
            wechsel[k], blicke[k] = (z, n), blick[0] if blick else None
            break
    if wechsel:
        _gegenprobe(voices, wechsel, blicke)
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
                    neu.gruppen = z if "+" in z else None
                    neu.zaehler = sum(int(k) for k in z.split("+"))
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
    zeichnen = g.build_time_signature

    def build_time_signature(symbol, attributes, state):
        zeichnen(symbol, attributes, state)
        if getattr(symbol, "gruppen", None):
            attributes.findall("time")[-1].find("beats").text = symbol.gruppen

    g.build_time_signature = build_time_signature
