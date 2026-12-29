"""
Takte, die nicht aufgehen: homr liest jede Note für sich und zählt nicht nach. Ist ein Takt länger oder kürzer als seine Nachbarn, werden hier
die üblichen Lesefehler durchprobiert – übersehene Triolen, ein übersehener zweiter Balken, Zeichen, die nur scheinbar zusammen stehen,
Akkorde an einem Hals mit zweierlei Notenwert. Es gilt nur, was am Ende genau aufgeht UND im Druck belegt ist (die Ziffer 3, der Balken, der
gemeinsame Hals). Takte, die aufgehen, rührt [loesen] nicht an.
"""
import sys

import numpy as np

from vomblatt_fein import _gruppen, _hand, _ist_strich, _note, _stufe

PAUSEN = {"1": 26880, "2.": 20160, "2": 13440, "4.": 10080, "4": 6720, "8.": 5040, "8": 3360}
EINHEIT = 26880   # Ganze Note; teilbar durch 128, 3, 5 und 7
_dauern = {}


def _dauer(s, rhythm=None):
    r = rhythm or s.rhythm
    if r not in _dauern:
        if not r.startswith(("note", "rest")) or r.endswith("m") or "G" in r:
            _dauern[r] = 0
        else:
            import copy

            q = copy.copy(s)
            q.rhythm, q._duration = r, None
            _dauern[r] = int(q.get_duration().fraction * EINHEIT)
    return _dauern[r]


def _neu(seq, gruppen):
    """setzt die Zeichenfolge aus Gruppen neu zusammen"""
    from homr.transformer.vocabulary import EncodedSymbol

    out = []
    for g in gruppen:
        for k, s in enumerate(g):
            if k:
                out.append(EncodedSymbol("chord"))
            out.append(s)
    seq[:] = out


# --- Unsinnige Zeichen ----------------------------------------------------------------------------------------------------------------

def aufraeumen(voices, feld):
    """
    - „Note“ ohne Tonhöhe: es gibt sie nicht im Druck.
    - „Pause“ mit Tonhöhe: Steht dort ein Notenkopf, ist es eine Note mit dem Wert ihrer Nachbarn im Akkord, sonst eine Pause.
    - Zweite Stimme eines Systems, die im ganzen Takt nur aus einer Pause bestünde: erfunden, sofern an der Stelle nichts gedruckt steht.
    """
    from vomblatt_fein import Lage
    from vomblatt_omr import _clef_center

    zahl = 0
    for seq in voices:
        gruppen = [[seq[i] for i in g] for g in _gruppen(seq)]
        mitte, weg = {}, set()
        takte, takt = [], []
        for g in gruppen:
            for s in g:
                if s.rhythm.startswith("clef"):
                    mitte[_hand(s)] = _clef_center(s.rhythm)
            if _ist_strich(g[0]):
                takte.append(takt); takt = []
                continue
            takt.append(g)
            for s in g:
                hoehe = isinstance(s.pitch, str) and len(s.pitch) >= 2 and s.pitch[0] in "CDEFGAB"
                if s.rhythm.startswith("note") and not hoehe and _kopf_dazu(s, seq, feld, mitte, _clef_center):
                    zahl += 1
                elif s.rhythm.startswith("note") and not hoehe:
                    weg.add(id(s)); zahl += 1
                elif s.rhythm.startswith("rest") and hoehe and mitte.get(_hand(s)) is not None:
                    nachbarn = [q for q in g if _note(q) and _hand(q) == _hand(s) and getattr(q, "lage", None) and q.lage.sicher]
                    wert = next((q for q in nachbarn if q.position == s.position), None)
                    if wert is None:
                        continue
                    sy, x, st = wert.lage.system, wert.lage.x, _stufe(s.pitch) - mitte[_hand(s)]
                    y = sy.y(x, 2) - st * sy.gap(x) / 2
                    if feld.dichte[int(np.clip(y, 0, feld.dichte.shape[0] - 1)), int(np.clip(x, 0, feld.dichte.shape[1] - 1))] < 0.45:
                        continue
                    s.rhythm, s._duration = wert.rhythm, None
                    s.lage = Lage(sy, x, y, True, st)
                    zahl += 1
        takte.append(takt)
        for t in takte:
            alle = [s for g in t for s in g if id(s) not in weg]
            for ort in ("upper2", "lower2"):
                da = [s for s in alle if s.position == ort and s.rhythm.startswith(("note", "rest"))]
                if len(da) == 1 and da[0].rhythm.startswith("rest") and not da[0].rhythm.endswith("m") \
                        and any(s.position == ort[:5] and s.rhythm.startswith("note") for s in alle) and not _pause_gedruckt(da[0], feld):
                    weg.add(id(da[0])); zahl += 1
            for g in t:
                for s in g:
                    if s.rhythm.startswith("rest") and id(s) not in weg and any(q.position == s.position and _note(q) and "G" not in q.rhythm for q in g) and not _pause_gedruckt(s, feld):
                        weg.add(id(s)); zahl += 1
        if weg:
            _neu(seq, [h for h in ([s for s in g if id(s) not in weg] for g in gruppen) if h])
    return zahl


def _kopf_dazu(s, seq, feld, mitte, _):
    """homr sah hier eine Note, aber keine Tonhöhe: Steht genau dort ein Kopf, der zu keiner gelesenen Note gehört, ist er es."""
    import cv2
    from vomblatt_fein import ALTER, Lage, _ton, _vor_sehen
    from vomblatt_omr import _ALTER_LIFT, _key_alter

    b, h = feld.blatt, _hand(s)
    if s.image_coordinates is None or mitte.get(h) is None or "G" in s.rhythm:
        return False
    x, y = feld.arbeit(s.image_coordinates)
    if not hasattr(feld, "einzelkoepfe"):
        n, _, st, mi = cv2.connectedComponentsWithStats((np.asarray(b.koepfe) > 0).astype(np.uint8), connectivity=8)
        feld.einzelkoepfe = [(float(mi[i][0]), float(mi[i][1])) for i in range(1, n) if 0.8 * b.lsx < st[i][2] < 1.8 * b.lsx and 0.7 * b.ls < st[i][3] < 1.4 * b.ls]
    lagen = [q.lage for q in seq if getattr(q, "lage", None)]
    nahe = [q.lage.system for q in seq if getattr(q, "lage", None) and _hand(q) == h and abs(q.lage.x - x) < 25 * b.lsx and abs(q.lage.system.y(x, 2) - y) < 9 * b.ls]
    if not nahe:
        return False
    sy = min(nahe, key=lambda q: abs(q.y(x, 2) - y))
    kopf = [k for k in feld.einzelkoepfe if abs(k[0] - x) < 1.6 * b.lsx and abs(sy.y(k[0], 2) - k[1]) < 5 * b.ls
            and not any(l.sicher and abs(l.x - k[0]) < 0.9 * b.lsx and abs(l.y - k[1]) < 0.6 * b.ls for l in lagen)]
    if len(kopf) != 1:
        return False
    x, y = kopf[0]
    stufe = 2 * (sy.y(x, 2) - y) / sy.gap(x)
    st = int(round(stufe))
    if abs(stufe - st) > 0.35:
        return False
    s.pitch, s.lage = _ton(mitte[h] + st), Lage(sy, x, y, True, st)
    tonart, gilt = 0, {}
    for q in seq:   # Vorzeichen: was gesehen wird, sonst was im Takt oder nach der Tonart gilt
        if q is s:
            break
        if q.rhythm.startswith("keySignature_"):
            tonart = int(q.rhythm.split("_")[1])
        elif _ist_strich(q) or q.rhythm == "newline":
            gilt = {}
        elif _note(q) and _hand(q) == h:
            gilt[q.pitch] = q.lift
    art, p = _vor_sehen(b, [s.lage], feld.dichte)[0][:2]
    a = _key_alter(tonart, s.pitch[0])
    s.lift = _ALTER_LIFT[ALTER[art]] if art in ALTER and p >= 0.8 else gilt.get(s.pitch, _ALTER_LIFT.get(a, "_"))
    print(f"Kopf ohne Tonhöhe: {s.pitch} {s.lift}", file=sys.stderr)
    return True


def _ohne_linien(blatt, x0, y0, x1, y1):
    """Tinte des Ausschnitts (0/1) ohne die Notenlinien, wo sie nur Linie sind"""
    H, W = blatt.ink.shape[:2]
    x0, y0, x1, y1 = max(0, int(x0)), max(0, int(y0)), min(W, int(x1)), min(H, int(y1))
    if x1 <= x0 or y1 <= y0:
        return None, x0, y0
    ink = (blatt.ink[y0:y1, x0:x1] > 0).astype(np.uint8)
    dick = max(2, int(0.3 * blatt.ls))
    xs = np.arange(x0, x1)
    for row in blatt.rows:
        for sy in row:
            for k in range(5):
                yy = np.rint(np.interp(xs, sy.xs, sy.lines[k])).astype(int) - y0
                for x in xs[(yy >= dick) & (yy + dick < y1 - y0)]:
                    y = yy[x - x0]
                    if y - dick < 0 or y + dick >= y1 - y0:
                        continue
                    st = ink[y - dick:y + dick + 1, x - x0]
                    if not (st[0] or st[-1]) and st.sum() <= dick + 1:
                        st[:] = 0
    return ink, x0, y0


def _satt(b, teil, x0, y0, kopf):
    """
    Ist der Strich so schwarz wie der Notenkopf? Nur dann ist er sicher das ganze Zeichen – von einem blassen Akzentkeil sieht die Tintenschwelle oft
    nur einen Schenkel, der genauso flach aussieht.
    """
    h, w = teil.shape
    ls = b.ls
    papier = float(np.percentile(b.gray[max(0, int(y0 - ls)):int(y0 + h + ls), max(0, int(x0 - ls)):int(x0 + w + ls)], 85))
    schwarz = float(b.gray[max(0, int(kopf.y - 0.2 * ls)):int(kopf.y + 0.2 * ls) + 1, max(0, int(kopf.x - 0.3 * ls)):int(kopf.x + 0.3 * ls) + 1].min())
    strich = float(np.percentile(b.gray[y0:y0 + h, x0:x0 + w][teil], 30))
    return papier - strich > 0.8 * (papier - schwarz)


def akzente(voices, feld):
    """
    homr verwechselt den kurzen Tenutostrich mit dem Akzentkeil. Liegt über oder unter dem Akkord nur ein flacher Strich und nirgends ein Keil, ist
    es Tenuto. Und wo ein Triller steht, sind keine Tremolostriche – homr liest dessen Wellenlinie so.
    """
    import cv2

    b, zahl = feld.blatt, 0
    ls, lsx = b.ls, b.lsx
    for seq in voices:
        for g in _gruppen(seq):
            for hand in (0, 1):
                ss = [seq[i] for i in g if _note(seq[i]) and _hand(seq[i]) == hand and getattr(seq[i], "lage", None) and seq[i].lage.sicher]
                for s in ss:
                    teile = (s.articulation or "").split("_")
                    v = getattr(s, "verz", None) or {}
                    if v.get("orn") == "trill-mark" and "tremolo" in v:
                        del v["tremolo"]
                        v["weg"] = [*v.get("weg", []), "tremolo"]; zahl += 1
                    if "accent" not in teile:
                        continue
                    flach = keil = False
                    x = s.lage.x
                    for y0, y1 in ((min(q.lage.y for q in ss) - 5 * ls, min(q.lage.y for q in ss) - 0.7 * ls), (max(q.lage.y for q in ss) + 0.7 * ls, max(q.lage.y for q in ss) + 5 * ls)):
                        ink, l0, o0 = _ohne_linien(b, x - 2.5 * lsx, y0, x + 2.5 * lsx, y1)
                        if ink is None:
                            continue
                        n, lab, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
                        for nr in range(1, n):
                            l, t, w, h, a = (int(v) for v in st[nr])
                            if abs(l0 + l + w / 2 - x) > 0.8 * lsx or not 0.9 * lsx < w < 2.4 * lsx:
                                continue
                            flach |= 0.12 * ls < h < 0.45 * ls and a > 0.7 * w * h and _satt(b, lab[t:t + h, l:l + w] == nr, l0 + l, o0 + t, s.lage)
                            keil |= 0.5 * ls < h < 1.5 * ls
                    if flach and not keil:
                        s.articulation = "_".join("tenuto" if q == "accent" else q for q in teile); zahl += 1
    return zahl


def _pause_gedruckt(s, feld):
    """Steht in der Spalte dieser Stelle irgendwo beim System ein freies Zeichen, das wie eine Pause aussieht?"""
    funde = _pausen_bei(s, feld)
    # Halbe und Ganze sind ein Klotz, alle kürzeren hoch und schmal: nur die eigene Art zählt, sonst belegt die Pause der anderen Stimme die erfundene
    klotz = s.rhythm.rstrip(".") in ("rest_1", "rest_2")
    return funde is None or any(g > 0.5 and (art == "ganz" if klotz else art not in ("nichts", "ganz")) for art, g, _ in funde)


def _pause_gemessen(s, feld):
    """Welche Pause steht hier wirklich? „rest_16“ … oder None, wenn das Auge nicht sicher ist"""
    if s.rhythm.rstrip(".") in ("rest_1", "rest_2"):
        return None
    nah = [(ab, art, g) for art, g, ab in _pausen_bei(s, feld) or () if ab < 0.9 and art not in ("nichts", "ganz")]
    if not nah:
        return None
    _, art, g = min(nah)
    if g <= 0.8:
        return None
    if art in ("p4", "p8"):
        return "rest_" + art[1:]
    # Zwei oder drei Punkte hält das Auge je nach Stich nicht auseinander: Es sagt nur, dass es mehr als einer ist
    return None if _schrift(s.rhythm) >= 16 else "rest_16"


def _pausen_bei(s, feld):
    """[(Art, Sicherheit, Abstand in Linienabständen)] der freien Zeichen in der Spalte dieser Pause; None, wenn sich nichts nachsehen lässt"""
    import cv2
    import vomblatt_eye

    if s.image_coordinates is None:
        return None
    b = feld.blatt
    ls, (x, y) = b.ls, feld.arbeit(s.image_coordinates)
    sy = min((q for r in b.rows for q in r), key=lambda q: abs(q.y(x, 2) - y))
    ink, x0, y0 = _ohne_linien(b, x - 2.2 * ls, sy.y(x, 0) - 4.5 * ls, x + 2.2 * ls, sy.y(x, 4) + 4.5 * ls)
    if ink is None:
        return None
    zu = cv2.morphologyEx(ink, cv2.MORPH_CLOSE, np.ones((max(3, int(0.35 * ls)), 1), np.uint8))
    n, lab, st, _ = cv2.connectedComponentsWithStats(zu, connectivity=8)
    bilder, wo = [], []
    klotz = s.rhythm.rstrip(".") in ("rest_1", "rest_2")
    for i in range(1, n):
        l, t, w, h, a = (int(v) for v in st[i])
        if not (0.45 * ls < w < 2.2 * ls and 0.36 * ls < h < 4 * ls):
            continue
        if klotz and (a < 0.78 * w * h or not 0.8 * ls < w < 1.9 * ls or h > 0.85 * ls or l == 0 or l + w == ink.shape[1]):
            continue
        # Eine halbe oder ganze Pause hängt an einer Notenlinie; frei schwebend ist es ein Tenutostrich
        if klotz and min(abs(q.y(x0 + l + w / 2, k) - y0 - e) for row in b.rows for q in row for k in range(5) for e in (t, t + h)) > 0.25 * ls:
            continue
        teil = lab[t:t + h, l:l + w] == i
        if (feld.dichte[y0 + t:y0 + t + h, x0 + l:x0 + l + w][teil] > 0.6).mean() > 0.15:
            continue   # Notenkopf
        p = vomblatt_eye.patch(255 - 215 * np.where(lab == i, zu, 0).astype(np.uint8), l, t, l + w, t + h, b.lsx, ls, **vomblatt_eye.PAUSE)
        if p is not None:
            bilder.append(p)
            wo.append(max(abs(x0 + l + w / 2 - x), 0.5 * abs(y0 + t + h / 2 - y)) / ls)
    return [(art, g, ab) for (art, g, _), ab in zip(vomblatt_eye.lesen("pause", bilder), wo)]


# --- Takte, die nicht aufgehen --------------------------------------------------------------------------------------------------------

def _spielen(takt, wert):
    """
    Zählt den Takt so durch wie der Erzeuger. [takt]: Gruppen von (Nr, Stimme), [wert]: Dauer je Nr. Stehen in einer Gruppe Stimmen, die zu verschiedenen
    Zeiten frei werden, kommt die frühere zuerst. Liefert (Länge, Lücken, Zahl der Teilungen, geteilte Gruppen, Stockungen):
    Lücke = eine Stimme schweigt vor ihrer nächsten Note, Stockung = alles wartet auf eine Stimme, die noch klingt.
    """
    zeit, klingt, frei = 0, [], {}
    luecke, geteilt, neu, stockt = 0, 0, [], 0
    for g in takt:
        rest = [q for q in g if wert[q[0]] > 0]
        stumm = [q for q in g if wert[q[0]] <= 0]
        if not rest:
            neu.append(g)
            continue
        zeiten = sorted({max(zeit, frei[p]) for _, p in rest if p in frei})
        teile = [rest]
        if len(zeiten) > 1:
            teile = [[q for q in rest if max(zeit, frei.get(q[1], zeiten[0])) == z] for z in zeiten]
            geteilt += len(teile) - 1
        for k, t in enumerate(teile):
            neu.append((stumm if k == 0 else []) + t)
            da = [frei[p] for _, p in t if p in frei]
            stockt += max(0, max([zeit] + da) - zeit)
            zeit = max([zeit] + da)
            luecke += sum(zeit - d for d in {p: frei[p] for _, p in t if p in frei}.values())
            klingt = [e for e in klingt if e > zeit]
            kurz = {}
            for n, p in t:
                kurz[p] = min(wert[n], kurz.get(p, wert[n]))
                klingt.append(zeit + wert[n])
            for p, d in kurz.items():
                frei[p] = zeit + d
            if not (k + 1 < len(teile)):
                zeit = min(klingt)
            else:
                zeit = min(min(klingt), min(frei[p] for _, p in teile[k + 1] if p in frei))
            klingt = [e for e in klingt if e > zeit]
    return max(list(frei.values()) + [0]), luecke, geteilt, neu, stockt


def _drei(zeichen):
    """
    Ist das eine „3“? Tolenziffern stehen meist kursiv, die Vorlagen sind aufrecht: Eine kursive 3 wird ihnen erst beim Aufrichten ähnlich,
    aufrechte Buchstaben dabei gerade nicht. Von der 8 trennt sie, dass sie kein Loch hat.
    """
    import cv2
    from vomblatt_digits import _compare, _templates, classify, glyph24

    h, w = zeichen.shape
    if classify(zeichen)[0] == 3:
        return True
    # Ein paar eingeschlossene Bildpunkte sind noch kein Loch: Bei kleinen Ziffern berühren sich die Bögen
    aussen = np.pad(zeichen, 1).copy()
    cv2.floodFill(aussen, None, (0, 0), 255)
    loch = float((aussen == 0).sum()) / (w * h)
    if w < 0.75 * h or loch > 0.085:
        return False
    vorlagen, klassen, _ = _templates()
    wert = []
    for schraeg in (0.0, 0.3):
        q = cv2.warpAffine(np.pad(zeichen, ((0, 0), (h, h))), np.float32([[1, schraeg, -schraeg * h / 2], [0, 1, 0]]), (w + 2 * h, h))
        g = glyph24(q)
        if g is None:
            return False
        wert.append(float(_compare(vorlagen, g)[klassen == 3].max()))
    return wert[1] >= max(0.795, 0.74 + loch) and wert[1] - wert[0] >= 0.14


def _ohne_klammer(ink, ls):
    """
    Die Ziffer berührt oft die Tolenklammer. Nimmt lange, gerade, dünne Striche heraus, gleich wie schräg; None, wenn es keinen gibt.
    """
    import cv2

    n, lab, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
    out, weg = ink.copy(), False
    dick = max(2, 0.42 * ls)
    for i in range(1, n):
        l, t, w, h, _ = (int(v) for v in st[i])
        if w < 3.5 * ls:
            continue
        teil = np.pad((lab[t:t + h, l:l + w] == i).astype(np.int8), ((1, 1), (0, 0)))
        d = np.diff(teil, axis=0)
        x, a = np.nonzero(d.T == 1)
        e = np.nonzero(d.T == -1)[1]
        duenn = e - a <= dick
        xs, ys = x[duenn], (a[duenn] + e[duenn] - 1) / 2
        if len(xs) < 3 * ls:
            continue
        # Geraden durch je zwei weit auseinanderliegende Stellen; die meisten Treffer gewinnen
        wahl = np.arange(0, len(xs), max(1, len(xs) // 25))
        k, q = (g.ravel() for g in np.meshgrid(wahl, wahl))
        k, q = k[xs[q] - xs[k] > 2 * ls], q[xs[q] - xs[k] > 2 * ls]
        ms = (ys[q] - ys[k]) / (xs[q] - xs[k])
        k, ms = k[abs(ms) <= 0.5], ms[abs(ms) <= 0.5]
        if not len(k):
            continue
        fern = np.abs(ys[k][:, None] + ms[:, None] * (xs[None] - xs[k][:, None]) - ys[None]) < 0.09 * ls + 0.5
        # Spalten statt Punkte zählen: xs ist sortiert, ein neuer Treffer zählt nur in einer neuen Spalte
        stellen = np.flatnonzero(np.diff(xs, prepend=-1))
        zahlen = np.logical_or.reduceat(fern, stellen, axis=1).sum(1)
        g = int(zahlen.argmax())
        treffer = xs[fern[g]]
        best = int(zahlen[g]), xs[k[g]], ys[k[g]], ms[g], treffer.min(), treffer.max()
        if best[0] < 3 * ls or best[0] < 0.7 * (best[5] - best[4]):
            continue
        _, x0, y0, m, von, bis = best
        halb = float(np.median((e - a)[duenn])) / 2 + 0.5
        for q in range(von, bis + 1):
            y = y0 + m * (q - x0)
            out[max(0, t + int(round(y - halb))):t + int(round(y + halb)) + 1, l + q] = 0
        weg = True
    return out if weg else None


def _ziffer3(feld, sy, mitte):
    """Steht über, unter oder neben dem System eine freie „3“ innerhalb von [mitte]?"""
    weit = 8 * feld.blatt.ls
    ls = feld.blatt.ls
    for x, y in _dreien_der_seite(feld):
        if mitte[0] <= x <= mitte[1] and sy.y(x, 0) - 7 * ls < y < sy.y(x, 4) + 7 * ls and not sy.y(x, 0) + 2.5 * ls < y < sy.y(x, 4) - 2.5 * ls:
            return True
    return any(mitte[0] <= x <= mitte[1] for oben in (True, False) for j in range(int(mitte[0] // weit), int(mitte[1] // weit) + 1) for x in _dreien(feld, sy, oben, j))


def _dreien_der_seite(feld):
    """
    [(x, y)] der „3“, die aussehen wie die anderen dieses Blatts: Auf einer Seite stammen alle Tolenziffern aus derselben Schrift. Die freistehenden,
    sicher gelesenen sind die Schablone; sie findet auch die, die eine Klammer oder Notenlinie berührt und die deshalb kein eigenes Zeichen sind.
    """
    import cv2

    if hasattr(feld, "schablone3"):
        return feld.schablone3
    out = feld.schablone3 = []
    b, ls = feld.blatt, feld.blatt.ls
    ink = (np.asarray(b.ink) > 0).astype(np.uint8)
    _, lab, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
    l, t, w, h, a = st.T
    sicher = []
    for i in np.flatnonzero((h > 0.8 * ls) & (h < 2 * ls) & (w > 0.4 * ls) & (w < 1.6 * ls) & (a < 0.75 * w * h) & (a > 0.15 * w * h)):
        if i == 0:
            continue
        z = 255 * (lab[t[i]:t[i] + h[i], l[i]:l[i] + w[i]] == i).astype(np.uint8)
        if _drei(z):
            sicher.append(z)
    if len(sicher) < 2:
        return out
    hoch, breit = (int(np.median([z.shape[k] for z in sicher])) for k in (0, 1))
    gleich = [cv2.resize(z, (breit, hoch), interpolation=cv2.INTER_AREA).astype(np.float32) for z in sicher
              if abs(z.shape[0] - hoch) <= 0.15 * hoch + 1 and abs(z.shape[1] - breit) <= 0.2 * breit + 1]
    if len(gleich) < 2:
        return out
    # Ein einzelner Irrtum unter den sicheren soll die Schablone nicht verderben: Punkt für Punkt der mittlere Wert
    rand = max(1, int(0.12 * ls))
    muster = cv2.GaussianBlur(np.pad(np.median(gleich, axis=0).astype(np.float32), rand), (3, 3), 0)
    seite = cv2.GaussianBlur(ink.astype(np.float32) * 255, (3, 3), 0)
    mh, mw = muster.shape
    if seite.shape[0] <= mh or seite.shape[1] <= mw:
        return out
    wert = cv2.matchTemplate(seite, muster, cv2.TM_CCOEFF_NORMED)
    n = max(3, int(ls))
    ys, xs = np.nonzero((wert >= 0.62) & (wert >= cv2.dilate(wert, np.ones((n, n)))))
    andere = [f for f in getattr(feld, "funde", None) or () if f["art"].startswith("zahl")]
    for y, x in zip(ys, xs):
        g, mx, my = float(wert[y, x]), x + mw / 2, y + mh / 2
        if any(f["l"] - 2 <= mx <= f["r"] + 2 and f["t"] - 2 <= my <= f["b"] + 2 for f in andere):
            continue
        if g < 0.86:
            # Läuft eine Notenlinie hindurch, zählen nur die Punkte daneben
            frei = np.ones(mh, bool)
            for row in b.rows:
                for sy in row:
                    if sy.y(mx, 0) - ls < my < sy.y(mx, 4) + ls:
                        for k in range(5):
                            frei[max(0, int(round(sy.y(mx, k) - y - 0.16 * ls))):max(0, int(round(sy.y(mx, k) - y + 0.16 * ls)) + 1)] = False
            if frei.all() or frei.sum() < 0.5 * mh:
                continue
            p, q = muster[frei].ravel(), seite[y:y + mh, x:x + mw][frei].ravel()
            if np.corrcoef(p, q)[0, 1] < (0.8 if frei.sum() >= 0.6 * mh else 0.88):
                continue
        out.append((mx, my))
    return out


def _dreien(feld, sy, ist_oben, j):
    """x-Mitten aller „3“ über bzw. unter dem System im j-ten Feld von 8 Linienabständen Breite; jedes Feld wird nur einmal angesehen"""
    import cv2

    if not hasattr(feld, "dreien"):
        feld.dreien = {}
    k = (id(sy), ist_oben, j)
    if k in feld.dreien:
        return feld.dreien[k]
    out = feld.dreien[k] = []
    b, ls = feld.blatt, feld.blatt.ls
    von, bis = 8 * j * ls, 8 * (j + 1) * ls
    m = (von + bis) / 2
    oben, unten = (sy.y(m, 0) - 7 * ls, sy.y(m, 0) + 0.5 * ls) if ist_oben else (sy.y(m, 4) - 0.5 * ls, sy.y(m, 4) + 7 * ls)
    ink, l0, _ = _ohne_linien(b, von - 2 * ls, oben, bis + 2 * ls, unten)
    if ink is None:
        return out
    for ohne in (False, True):
        if ohne:
            ink = _ohne_klammer(ink, ls)
            if ink is None:
                break
        n, lab, st, _ = cv2.connectedComponentsWithStats(ink, connectivity=8)
        for i in range(1, n):
            l, t, w, h, a = (int(v) for v in st[i])
            if not (0.8 * ls < h < 2 * ls and 0.4 * ls < w < 1.6 * ls and a < 0.75 * w * h):
                continue
            if l == 0 or t == 0 or l + w == ink.shape[1] or t + h == ink.shape[0]:
                continue
            x = l0 + l + w / 2
            if von <= x < bis and x not in out and _drei(255 * (lab[t:t + h, l:l + w] == i).astype(np.uint8)):
                out.append(x)
    return out


def ziffer_mitten(feld, sy, x0, x1, zahl):
    """Steht über oder unter dem System mitten zwischen x0 und x1 eine freie Ziffer [zahl] (1–5), aufrecht oder kursiv?"""
    import cv2
    from vomblatt_digits import classify

    b, ls = feld.blatt, feld.blatt.ls
    m, spiel = (x0 + x1) / 2, max(0.7 * ls, 0.15 * (x1 - x0))
    for oben, unten in ((sy.y(m, 0) - 7 * ls, sy.y(m, 0) + 0.5 * ls), (sy.y(m, 4) - 0.5 * ls, sy.y(m, 4) + 7 * ls)):
        ink, l0, _ = _ohne_linien(b, m - spiel - 3 * ls, oben, m + spiel + 3 * ls, unten)
        for bild in (ink, None if ink is None else _ohne_klammer(ink, ls)):
            if bild is None:
                continue
            n, lab, st, _ = cv2.connectedComponentsWithStats(bild, connectivity=8)
            for i in range(1, n):
                l, t, w, h, a = (int(v) for v in st[i])
                if not (0.8 * ls < h < 2.2 * ls and 0.4 * ls < w < 1.8 * ls and a < 0.75 * w * h) or abs(l0 + l + w / 2 - m) > spiel:
                    continue
                z = 255 * (lab[t:t + h, l:l + w] == i).astype(np.uint8)
                for schraeg in (0.0, 0.2, 0.3):
                    q = cv2.warpAffine(np.pad(z, ((0, 0), (h, h))), np.float32([[1, schraeg, -schraeg * h / 2], [0, 1, 0]]), (w + 2 * h, h))
                    if classify(q)[0] == zahl:
                        return True
    return False


def _am_selben_hals(feld, a, b):
    """Verbindet ein durchgehender senkrechter Strich links oder rechts die beiden Köpfe?"""
    ls, ink = feld.blatt.ls, feld.blatt.ink
    if abs(a.x - b.x) > 0.8 * ls or abs(a.y - b.y) < 0.4 * ls:
        return False
    y0, y1 = sorted((int(a.y), int(b.y)))
    m = (a.x + b.x) / 2
    for x in np.arange(m - 1.1 * ls, m + 1.1 * ls):
        if max(abs(x + 1 - a.x), abs(x + 1 - b.x)) > 0.85 * ls:   # der Hals liegt am Rand beider Köpfe
            continue
        sp = ink[y0:y1 + 1, max(0, int(x)):int(x) + 3]
        if sp.size and (sp > 0).any(axis=1).mean() > 0.97:
            return True
    return False


def _zweiter_balken(feld, a, b):
    """
    Zwei Noten unter einem Balken, die eine doppelt so schnell wie die andere: Zwischen den Hälsen läuft mindestens ein dicker Balken durch
    (Viertel und längere Noten haben keinen).
    """
    ls, ink = feld.blatt.ls, feld.blatt.ink
    if not 0.9 * ls < b.x - a.x < 7 * ls:
        return False
    for y0, y1 in ((min(a.y, b.y) - 6 * ls, min(a.y, b.y) - 1.5 * ls), (max(a.y, b.y) + 1.5 * ls, max(a.y, b.y) + 6 * ls)):
        for dx in (-0.6 * ls, 0.6 * ls):
            z = 0
            for t in (0.3, 0.5, 0.7):
                x = int(a.x + dx + t * (b.x - a.x))
                sp = (ink[max(0, int(y0)):max(1, int(y1)), x] > 0).astype(np.int8)
                k = np.flatnonzero(np.diff(np.concatenate([[0], sp, [0]])))
                z += any(0.33 * ls <= e - s <= 0.9 * ls for s, e in zip(k[::2], k[1::2]))
            if z == 3:
                return True
    return False


def _nackter_hals(feld, l):
    """Hat dieser Kopf einen Hals, an dessen freiem Ende weder Balken noch Fähnchen sitzt?"""
    b = feld.blatt
    ls, ink = b.ls, b.ink > 0
    hoch, breit = ink.shape
    bester = None
    for auf in (True, False):
        for x in range(int(l.x + (0.35 if auf else -0.95) * ls), int(l.x + (0.95 if auf else -0.35) * ls) + 1):
            if not 2 <= x < breit - 3:
                continue
            y, leer = int(l.y - (0.6 if auf else -0.6) * ls), 0
            ende = y
            while 0 < y < hoch - 1 and leer <= 0.12 * ls:
                if ink[y, x - 1:x + 2].any():
                    ende, leer = y, 0
                else:
                    leer += 1
                y += -1 if auf else 1
            lang = abs(ende - l.y)
            if lang >= 2.3 * ls and (bester is None or lang > bester[0]):
                bester = (lang, x, ende, auf)
    if bester is None or bester[0] > 5.5 * ls:
        return False
    _, x, ende, auf = bester
    y0, y1 = (ende - 0.3 * ls, ende + 1.9 * ls) if auf else (ende - 1.9 * ls, ende + 0.3 * ls)
    for dx in (-0.6, -0.4, 0.3, 0.45, 0.6):   # dicker Strich neben dem Hals: Balken oder Fähnchen
        q = int(x + dx * ls)
        if not 0 <= q < breit:
            return False
        k = np.flatnonzero(np.diff(np.concatenate([[0], ink[max(0, int(y0)):int(y1), q].astype(np.int8), [0]])))
        if any(e - s > 0.26 * ls for s, e in zip(k[::2], k[1::2])):
            return False
    return True


GERADE = {"1", "2", "4", "8", "16", "32", "64"}
TIEFE, BREITE = 7, 8
SPUR = False
FRIST = 12.0   # Sekunden je Seite; danach bleiben die übrigen Takte, wie homr sie gelesen hat (roter Punkt)


def _solls(gruppen, takte, geerbt):
    """Je Takt die Länge nach der gedruckten Taktart (oder der der vorigen Seite); None, wo homr nur einen Nenner gelesen hat"""
    from vomblatt_taktart import laenge

    jetzt = None
    if geerbt:
        z, n = geerbt.split("/", 1)
        jetzt = int(z) * EINHEIT // int(n)
    out = []
    for a, e in takte:
        for g in gruppen[a:e]:
            for s in g:
                if s.rhythm.startswith("timeSignature"):
                    l = laenge(s)
                    jetzt = int(l * EINHEIT) if l is not None else None
        out.append(jetzt)
    return out


def ganze_pausen(voices, geerbt=None):
    """
    Die Ganztaktpause gibt es in jeder Taktart, homr nennt sie nach Gefühl „rest_2.“ oder „rest_4.“: In 5/8 oder 2/8 ist der Takt dann zu lang.
    Schweigt eine Hand den ganzen Takt mit einer einzigen Pause, die nicht zur gedruckten Taktart passt, ist es diese.
    """
    zahl = 0
    for seq in voices:
        gruppen = [[seq[i] for i in g] for g in _gruppen(seq)]
        takte, a = [], 0
        for i, g in enumerate(gruppen):
            if _ist_strich(g[0]):
                takte.append((a, i)); a = i + 1
        takte.append((a, len(gruppen)))
        for (a, e), soll in zip(takte, _solls(gruppen, takte, geerbt)):
            if soll is None:
                continue
            klang = [s for g in gruppen[a:e] for s in g if s.rhythm.startswith(("note", "rest"))]
            for h in (0, 1):
                hand = [s for s in klang if _hand(s) == h]
                if len(hand) != 1 or not hand[0].rhythm.startswith("rest"):
                    continue
                d = _dauer(hand[0])
                # Füllt die andere Hand den Takt, kann eine einzelne kürzere Pause (6/8: „rest_4.“) auch nur die ganze sein
                andere = [s for s in klang if _hand(s) != h]
                voll = any(s.rhythm.startswith("note") for s in andere) and _echte_laenge([g for g in ([s for s in g if _hand(s) != h] for g in gruppen[a:e]) if g]) == soll
                if d > soll or d != soll and (d >= EINHEIT // 2 or voll):
                    passt = max((w for w in PAUSEN if PAUSEN[w] <= soll), key=PAUSEN.get, default=None)
                    if passt:
                        hand[0].rhythm, hand[0]._duration, hand[0].ganzer_takt = "rest_" + passt, None, True
                        zahl += 1
    return zahl


def _muster(voices, geerbt):
    """
    Triolenfiguren (gedruckte Werte der Reihe nach) aus Takten, die aufgehen. Stecher lassen die 3 weg, sobald eine Figur sich wiederholt:
    Was auf der Seite schon als Triole steht, darf es auch ohne Ziffer sein.
    """
    out = set()
    for seq in voices:
        gruppen = [[seq[i] for i in g] for g in _gruppen(seq)]
        takte, a = [], 0
        for i, g in enumerate(gruppen):
            if _ist_strich(g[0]):
                takte.append((a, i)); a = i + 1
        for (a, e), soll in zip(takte, _solls(gruppen, takte, geerbt)):
            if soll is None or _echte_laenge(gruppen[a:e]) != soll:
                continue
            for ort in {s.position for g in gruppen[a:e] for s in g}:
                lauf = []
                for g in gruppen[a:e] + [[]]:
                    hier = [s for s in g if s.position == ort and s.rhythm.startswith(("note", "rest")) and _dauer(s)]
                    w = hier and min(hier, key=_dauer).rhythm.partition("_")[2]
                    if hier and w.isdigit() and int(w) % 3 == 0:
                        lauf.append((_schrift("note_" + w), _dauer(hier[0], "note_" + w)))
                    elif hier or not g:
                        zeit, ab = 0, [0]
                        for i, (_, d) in enumerate(lauf):
                            zeit += d
                            if zeit % (EINHEIT // 4) == 0:
                                out.add(tuple(v for v, _ in lauf[ab[-1]:i + 1])); ab.append(i + 1)
                        lauf = []
    return out


def loesen(voices, feld, geerbt=None, figuren=None):
    """[figuren]: Tolenfiguren, die auf den vorigen Seiten mit Ziffer standen; neue kommen dazu"""
    import time

    feld.muster, feld.frist = set(), time.monotonic() + FRIST
    feld.figuren = figuren if figuren is not None else set()
    feld.lagen = [s.lage for seq in voices for s in seq if getattr(s, "lage", None) is not None]
    zahl = _loesen(voices, feld, geerbt)
    feld.muster = _muster(voices, geerbt)
    return zahl + (_loesen(voices, feld, geerbt, True) if feld.muster else 0)


def _kreuzkoepfe(gruppen, feld):
    """steht der Takt in einem System voller Kreuzköpfe? (einzelne Treffer sind oft nur enge Akkorde)"""
    systeme = [s.lage.system for g in gruppen for s in g if _note(s) and getattr(s, "lage", None) is not None]
    return any(sum(f[4] is sy for f in getattr(feld, "formen", None) or ()) >= 5 for sy in {id(q): q for q in systeme}.values())


def _loesen(voices, feld, geerbt, nur_genau=False):
    """[nur_genau]: zweiter Durchgang mit den Figuren der Seite; was die einfache Suche nicht fand, findet sie auch jetzt nicht"""
    from vomblatt_nachtrag import _tonart, nachtragen

    zahl = 0
    for seq in voices:
        gruppen = [[seq[i] for i in g] for g in _gruppen(seq)]
        takte, a = [], 0
        for i, g in enumerate(gruppen):
            if _ist_strich(g[0]):
                takte.append((a, i)); a = i + 1
        takte.append((a, len(gruppen)))
        echt = [_echte_laenge(gruppen[a:e]) for a, e in takte]
        ersatz = {}
        solls = _solls(gruppen, takte, geerbt)
        if not geerbt and not any(s.rhythm.startswith("timeSignature") for g in gruppen for s in g):
            # Folgeseite für sich fotografiert, keine Taktart: Es gilt die häufigste sinnvolle Taktlänge der Seite
            zaehlt = [l for l in echt if l]
            ueblich = max(set(zaehlt), key=lambda l: (zaehlt.count(l), l), default=None)
            if ueblich and zaehlt.count(ueblich) >= max(4, len(zaehlt) / 4) and ueblich % (EINHEIT // 8) == 0:
                solls = [ueblich] * len(takte)
        for k, (a, e) in enumerate(takte):
            nachbarn = sorted(l for j, l in enumerate(echt) if l and j != k and abs(j - k) <= 6 and solls[j] == solls[k])
            if not echt[k]:
                continue
            soll = solls[k]
            if soll is not None and soll not in nachbarn and echt[k] != soll:
                # Kein Nachbar geht auf: Dann gilt nur, was sich an jeder Hand einzeln belegen lässt
                neu = None if k in (0, len(takte) - 1) and echt[k] < soll else _genauer(gruppen[a:e], soll, feld, nur_genau)
                if neu is not None:
                    was, ersatz[k] = neu
                    print(f"Takt {k + 1} geht jetzt auf: {was}", file=sys.stderr)
                    zahl += 1
                    continue
            if soll is None or soll not in nachbarn:   # die gedruckte Taktart gilt, sobald ein anderer Takt sie bestätigt
                if len(nachbarn) < 2:
                    continue
                soll = nachbarn[len(nachbarn) // 2]
                if nachbarn.count(soll) * 2 < len(nachbarn):
                    continue
            if echt[k] == soll:
                continue
            if k in (0, len(takte) - 1) and echt[k] < soll:   # Auftakt, unvollständiger Schluss
                continue
            neu = None if nur_genau else nachtragen(gruppen[a:e], soll, feld, _tonart(gruppen, a + 1)) or _suche(gruppen[a:e], soll, feld)
            # genauer hinsehen lohnt nur, wenn die Taktlänge gedruckt ist; Kreuzköpfe übersieht homr zu oft, da ginge auch Falsches auf
            if neu is None and soll == solls[k] and not _kreuzkoepfe(gruppen[a:e], feld):
                neu = _genauer(gruppen[a:e], soll, feld, nur_genau)
            if neu is not None:
                was, ersatz[k] = neu
                print(f"Takt {k + 1} geht jetzt auf: {was}", file=sys.stderr)
                zahl += 1
        if ersatz:
            out, i = [], 0
            for k, (a, e) in enumerate(takte):
                out += gruppen[i:a] + ersatz.get(k, gruppen[a:e]); i = e
            _neu(seq, out + gruppen[i:])
    return zahl


def _genauer(gruppen, soll, feld, zweiter):
    """die Stimmen aus dem Bild neu aufbauen; gelingt das nicht, wenigstens flicken"""
    import time
    import vomblatt_stimmen

    neu = None
    if not zweiter and time.monotonic() < feld.frist:
        neu = vomblatt_stimmen.aufbauen(gruppen, soll, feld, EINHEIT)
    neu = neu or _je_hand(gruppen, soll, feld)
    if neu is None and zweiter and time.monotonic() < feld.frist:
        neu = vomblatt_stimmen.ohne_ergaenzte(gruppen, soll, feld, EINHEIT)
    return neu


def _echte_laenge(gruppen):
    from vomblatt_fein import _laenge

    return int(_laenge([g for g in gruppen]) * EINHEIT)


def _als_takt(gruppen):
    wert, takt, n = [], [], 0
    for g in gruppen:
        t = []
        for s in g:
            wert.append(_dauer(s)); t.append((n, s.position)); n += 1
        takt.append(t)
    return takt, wert


def _schrift(r):
    """gedruckter Notenwert: 20, 24 und 28 je Ganze sind alle Sechzehntel"""
    w = int(r.partition("_")[2].rstrip(".") or 0)
    return 1 << (w.bit_length() - 1) if w else 0


def _krumm(r):
    """Fünftel, Siebtel …: weder gerade noch Triole"""
    w = r.partition("_")[2].rstrip(".")
    return w.isdigit() and w not in GERADE and int(w) > 1 and int(w) % 3 != 0


def _andere(ort):
    """die andere Stimme desselben Systems"""
    return ort[:-1] if ort.endswith("2") else ort + "2"


def _gemessen(feld, s):
    """Balken am Hals dieser Note: (Zahl am eigenen Hals, hat sie zwei Hälse?)"""
    from vomblatt_hals import haelse

    l = getattr(s, "lage", None)
    if l is None or not l.sicher:
        return None, False
    if not hasattr(feld, "haelse"):
        feld.haelse = {}
    k = (round(l.x), round(l.y))
    if k not in feld.haelse:
        feld.haelse[k] = haelse(feld, l)
    h = feld.haelse[k]
    if len(h) == 2:
        return h["ab" if s.position.endswith("2") else "auf"], True
    return next(iter(h.values()), None), False


def _geteilte_koepfe(gruppen, feld):
    """
    Ein Kopf mit zwei Hälsen gehört zu zwei Stimmen (oben die Melodie, unten beginnt die Begleitfigur); homr liest ihn oft nur einmal, und die
    andere Stimme setzt dann eine Note zu spät ein. Ergänzt wird er nur, wenn beide Hälse zu sehen sind und die andere Stimme gleich danach spielt.
    """
    import copy

    out, n = [list(g) for g in gruppen], 0
    for k, g in enumerate(gruppen):
        for s in g:
            if not s.rhythm.startswith("note") or "G" in s.rhythm:
                continue
            ziel = _andere(s.position)
            if any(t.position == ziel and t.rhythm.startswith(("note", "rest")) and "G" not in t.rhythm for t in g):
                continue
            if sum(t.rhythm.startswith("note") and "G" not in t.rhythm for t in g if t.position == s.position) != 1:
                continue
            _, zwei = _gemessen(feld, s)
            folgt = next((t for h in gruppen[k + 1:k + 3] for t in h if t.position == ziel and t.rhythm.startswith("note") and "G" not in t.rhythm), None)
            if not zwei or folgt is None:
                continue
            neu = copy.copy(s)
            neu.position, neu.rhythm, neu._duration = ziel, folgt.rhythm, None
            neu.slur, neu.articulation = "_", "_"
            m, _ = _gemessen(feld, neu)
            if m:
                neu.rhythm = f"note_{4 << m}" if _schrift(folgt.rhythm) != 4 << m else folgt.rhythm
            out[k].append(neu); n += 1
    return out, n


def _onsets(gruppen):
    """Einsatz je Gruppe, gezählt wie im Erzeuger"""
    zeit, klingt, frei, out = 0, [], {}, []
    for g in gruppen:
        t = [(s.position, _dauer(s)) for s in g if s.rhythm.startswith(("note", "rest")) and _dauer(s) > 0]
        if not t:
            out.append(None); continue
        zeit = max([zeit] + [frei[p] for p, _ in t if p in frei])
        out.append(zeit)
        klingt = [e for e in klingt if e > zeit] + [zeit + d for _, d in t]
        for p in {p for p, _ in t}:
            frei[p] = zeit + min(d for q, d in t if q == p)
        zeit = min(klingt)
    return out


def _zusammenlegen(teile, soll):
    """Hände nach der Zeit zusammenlegen; Zeichen ohne Dauer bleiben vor der Gruppe, vor der sie standen"""
    zeilen_ = []
    for h, teil in enumerate(teile):
        vor = []
        for g, t in zip(teil, _onsets(teil)):
            if t is None:
                vor.append(g)
            else:
                zeilen_.append((t, h, vor, g)); vor = []
        if vor:
            zeilen_.append((soll, h, vor, []))
    neu = []
    for t in sorted({z[0] for z in zeilen_}):
        hier = [z for z in zeilen_ if z[0] == t]
        for z in hier:
            neu += z[2]
        g = [s for z in hier for s in z[3]]
        if g:
            neu.append(g)
    return neu


def _je_hand(gruppen, soll, feld):
    """
    Jede Hand für sich: In dichter Musik verschiebt ein einziger Lesefehler links auch alles rechts, zusammen findet die Suche dann nichts. Gehen
    beide Hände einzeln auf (mit Belegen im Druck), werden sie nach der Zeit wieder zusammengelegt.
    """
    alle = [s for g in gruppen for s in g]
    alt = [(s, s.rhythm, s.position) for s in alle]
    teile, was = [], []

    def zurueck():
        for s, r, p in alt:
            s.rhythm, s.position, s._duration = r, p, None

    for h in sorted({_hand(s) for s in alle if s.rhythm.startswith(("note", "rest"))}):
        teil = [[s for s in g if _hand(s) == h] for g in gruppen]
        teil = [g for g in teil if g]
        neu = None
        # Eine Stimme nur aus Pausen, die den Takt nicht füllt, ist erfunden (meist war es ein Tenutostrich), wenn die andere allein aufgeht
        for ort in {s.position for g in teil for s in g}:
            hier = [s for g in teil for s in g if s.position == ort and s.rhythm.startswith(("note", "rest"))]
            if hier and all(s.rhythm.startswith("rest") for s in hier):
                rest = [q for q in ([s for s in g if s not in hier] for g in teil) if q]
                l, lu, _, get, st = _spielen(*_als_takt(rest))
                if l == soll and lu == 0 and st == 0:
                    noten = [s for g in rest for s in g]
                    neu = [[noten[i] for i, _ in t] for t in get]
                    was.append("erfundene Pause")
                    break
        for versuch in range(0 if neu else 2):
            if versuch:
                teil, n = _geteilte_koepfe(teil, feld)
                if not n:
                    break
            takt, wert = _als_takt(teil)
            l, lu, _, get, st = _spielen(takt, wert)
            if l == soll and lu == 0 and st == 0:
                noten = [s for g in teil for s in g]
                neu = [[noten[i] for i, _ in t] for t in get]
                if versuch:
                    was.append("geteilter Kopf")
                break
            fund = _suche(teil, soll, feld, genau=True)
            if fund:
                was.append(("geteilter Kopf, " if versuch else "") + fund[0]); neu = fund[1]
                break
        if neu is None:
            zurueck()
            return None
        teile.append(neu)
    neu = _zusammenlegen(teile, soll)
    if _echte_laenge(neu) != soll:
        zurueck()
        return None
    return "je Hand: " + "; ".join(was), neu


def _suche(gruppen, soll, feld, genau=False):
    """probiert Kombinationen von Lesefehlern; liefert (Beschreibung, neue Gruppen) oder None"""
    import time

    if time.monotonic() > getattr(feld, "frist", float("inf")):
        return None
    takt, wert0 = _als_takt(gruppen)
    noten = [s for g in gruppen for s in g]
    gruppe = [i for i, g in enumerate(gruppen) for _ in g]
    if len(noten) > 80:
        return None
    klang = [s.rhythm.startswith(("note", "rest")) and wert0[i] > 0 for i, s in enumerate(noten)]
    rh0 = tuple(s.rhythm for s in noten)
    lage = [getattr(s, "lage", None) for s in noten]
    stimmen = {}
    for i, s in enumerate(noten):
        if klang[i]:
            stimmen.setdefault(s.position, []).append(i)
    gemerkt = {}

    def belegt3(ii):
        """Triole nur mit gedruckter 3 in ihrem Bereich"""
        k = ("belegt3", tuple(ii))
        if k not in gemerkt:
            ll = [lage[i] for i in ii if lage[i] is not None]
            if not ll:
                gemerkt[k] = False
                return False
            x0, x1 = min(l.x for l in ll), max(l.x for l in ll)
            weit = max(x1 - x0, feld.blatt.ls)
            mitte = (x0 + 0.12 * weit, x1 + 0.12 * weit)   # die Ziffer steht mitten über ihrer Gruppe, nicht erst über der nächsten
            gemerkt[k] = any(_ziffer3(feld, sy, mitte) for sy in {id(l.system): l.system for l in ll}.values())
        return gemerkt[k]

    def triole(r):
        art, _, w = r.partition("_")
        return f"{art}_{int(w) * 3 // 2}" if w in GERADE and int(w) >= 2 else None

    def ist_triole(r):
        w = r.partition("_")[2].rstrip(".")
        return w.isdigit() and int(w) % 3 == 0

    gemessen = [_gemessen(feld, s)[0] if genau and klang[i] and s.rhythm.startswith("note") else None for i, s in enumerate(noten)]

    def ziffer(ii, zahl):
        """gedruckte 5, 6, 7 oder 9 mitten über der Gruppe (Zeichen-Auge)"""
        ll = [lage[i] for i in ii if lage[i] is not None]
        if not ll:
            return False
        x0, x1 = min(l.x for l in ll), max(l.x for l in ll)
        y0, y1 = min(min(l.y, l.system.y(l.x, 0)) for l in ll) - 7 * feld.blatt.ls, max(max(l.y, l.system.y(l.x, 4)) for l in ll) + 7 * feld.blatt.ls
        weit = max(x1 - x0, feld.blatt.ls)
        return any(f["art"] == "zahl" + zahl and x0 + 0.15 * weit <= (f["l"] + f["r"]) / 2 <= x1 + 0.1 * weit and y0 < (f["t"] + f["b"]) / 2 < y1 for f in getattr(feld, "funde", None) or ())

    def bezifferte(ort, ii):
        """alle Notenfolgen einer Stimme, über denen eine 5, 6, 7 oder 9 steht (hängt nicht von den Notenwerten ab)"""
        if ("bezifferte", ort) not in gemerkt:
            stufen = sorted({gruppe[i] for i in ii})
            out = gemerkt["bezifferte", ort] = []
            for zahl, m in (("6", 4), ("5", 4), ("7", 4), ("9", 8)):
                if any(f["art"] == "zahl" + zahl for f in getattr(feld, "funde", None) or ()):
                    for a in range(len(stufen)):
                        for e in range(a + 2, min(len(stufen), a + 9)):
                            drin = [i for i in ii if stufen[a] <= gruppe[i] <= stufen[e]]
                            if ziffer(drin, zahl):
                                out.append((zahl, m, drin))
        return gemerkt["bezifferte", ort]

    def unter_balken(i):
        """Fähnchen einzelner Noten zählt die Messung nicht sicher: Ein Balken muss zu einer Nachbarnote hinüberlaufen"""
        from vomblatt_hals import spitze, verbunden

        if ("balken", i) not in gemerkt:
            ab = [False] if not _gemessen(feld, noten[i])[1] else [noten[i].position.endswith("2")]
            if ab == [False]:
                ab = [False, True]
            gemerkt["balken", i] = any(verbunden(feld, spitze(feld, lage[i], not u), spitze(feld, lage[j], not u))
                                       for u in ab for j in range(len(noten))
                                       if klang[j] and lage[j] is not None and 0 < abs(gruppe[j] - gruppe[i]) <= 3 and rh0[j].startswith("note"))
        return gemerkt["balken", i]

    def vollstaendig(teile, rh, orte):
        """Tolen beginnen und enden auf einer geraden Zählzeit; angebrochene gibt es nicht. Geprüft je Stimme an den Einsätzen."""
        if not genau:
            return True
        zeit, klingt, frei, letzte = 0, [], {}, {}
        for t in teile:
            tt = [(i, _andere(noten[i].position) if i in orte else noten[i].position) for i, _ in t if klang[i]]
            if not tt:
                continue
            zeit = max([zeit] + [frei[p] for _, p in tt if p in frei])
            dd = {i: _dauer(noten[i], rh[i]) for i, _ in tt}
            for p in {p for _, p in tt}:
                hier = [i for i, q in tt if q == p]
                tole = any(ist_triole(rh[i]) or _krumm(rh[i]) for i in hier)
                if zeit % (EINHEIT // 256) and not (tole and letzte.get(p)):
                    return False
                letzte[p] = tole
                frei[p] = zeit + min(dd[i] for i in hier)
            klingt = [e for e in klingt if e > zeit] + [zeit + d for d in dd.values()]
            zeit = min(klingt)
        return all(e % (EINHEIT // 256) == 0 for e in frei.values())

    def genauer(rh, getauscht):
        """Züge, die sich auf Gemessenes stützen: gezählte Balken, Ziffern über der Gruppe, Punkt am geteilten Kopf, Pause der anderen Stimme"""
        for i, s in enumerate(noten):
            if klang[i] and rh[i].startswith("rest"):
                if ("pause", i) not in gemerkt:
                    gemerkt["pause", i] = _pause_gemessen(s, feld)
                m = gemerkt["pause", i]
                if m and _schrift(m) != _schrift(rh[i]):
                    yield "Pause nachgesehen", {i: m}
        falsch = {}
        for i, n in enumerate(gemessen):
            if n and n >= 2 and _schrift(rh[i]) != 4 << n and _schrift(rh[i]) >= 4 and n <= 4 and unter_balken(i):
                falsch[i] = f"note_{4 << n}"
        # Drei und mehr gleiche Noten nebeneinander liest homr als Ganzes: Zählt die Messung nur an einem Teil davon etwas anderes, irrt sie
        for ort, ii in stimmen.items():
            lauf = []
            for i in ii + [None]:
                if lauf and (i is None or rh[i] != rh[lauf[-1]] or gruppe[i] > gruppe[lauf[-1]] + 1):
                    if len({gruppe[j] for j in lauf}) >= 3 and any(j not in falsch for j in lauf):
                        for j in lauf:
                            falsch.pop(j, None)
                    lauf = []
                if i is not None:
                    lauf.append(i)
        if len(falsch) > 1:
            for ort in stimmen:
                je = {i: r for i, r in falsch.items() if noten[i].position == ort}
                if je:
                    yield "Balken gezählt", je
        for i, r in falsch.items():
            yield "Balken gezählt", {i: r}
        for ort, ii in stimmen.items():
            # Krumme Werte ohne Ziffer: gewöhnliche
            lauf = []
            for i in ii + [None]:
                if i is not None and (ist_triole(rh[i]) or _krumm(rh[i])) and not rh[i].endswith("."):
                    lauf.append(i); continue
                if lauf and not belegt3(lauf) and not any(ziffer(lauf, z) for z in "5679"):
                    yield "keine Tole", {j: f"{rh[j].partition('_')[0]}_{_schrift(rh[j])}" for j in lauf}
                lauf = []
            # 5, 6, 7, 9 gleiche Werte (oder was zusammen so lang ist) unter der Ziffer
            for zahl, m, drin in bezifferte(ort, ii):
                werte = [rh[i].partition("_")[2] for i in drin]
                if not all(w in GERADE and int(w) >= 4 for w in werte):
                    continue
                je = {}
                for i in drin:
                    je[gruppe[i]] = min(_dauer(noten[i], rh[i]), je.get(gruppe[i], 1 << 30))
                if sum(je.values()) != int(zahl) * min(je.values()) or any(int(w) * int(zahl) % m for w in werte):
                    continue
                yield zahl + "er", {i: f"{rh[i].partition('_')[0]}_{int(rh[i].partition('_')[2]) * int(zahl) // m}" for i in drin}
        for i, s in enumerate(noten):
            if not klang[i] or i in getauscht:
                continue
            if rh[i].startswith("note") and rh[i].endswith(".") and any(
                    j != i and gruppe[j] == gruppe[i] and noten[j].pitch == s.pitch and rh[j].endswith(".") and _dauer(noten[j], rh[j]) > _dauer(s, rh[i]) for j in range(len(noten)) if klang[j]):
                yield "Punkt der anderen Stimme", {i: rh[i][:-1]}
            if rh[i].startswith("rest") and not any(klang[j] and gruppe[j] == gruppe[i] and noten[j].position == _andere(s.position) for j in range(len(noten))):
                yield "Pause der anderen Stimme", {("ort", i): True}

    def zuege(rh, getauscht):
        if genau:
            yield from genauer(rh, getauscht)
        # Triolen je Stimme
        for ort, ii in stimmen.items():
            stufen = sorted({gruppe[i] for i in ii})
            je_stufe = {g: [i for i in ii if gruppe[i] == g] for g in stufen}
            for a in range(len(stufen)):
                drin = []
                for e in range(a, min(len(stufen), a + 8)):
                    if not all(triole(rh[i]) for i in je_stufe[stufen[e]]):
                        break   # auch jede längere Folge enthält diese Note
                    drin = drin + je_stufe[stufen[e]]
                    if drin:
                        nachbar = any(ist_triole(rh[i]) for i in ii if gruppe[i] in (stufen[a - 1] if a else -1, stufen[e + 1] if e + 1 < len(stufen) else -1))
                        je = {}
                        for i in drin:
                            je[gruppe[i]] = min(_dauer(noten[i], rh[i]), je.get(gruppe[i], 1 << 30))
                        teile, rest = divmod(sum(je.values()), 3 * min(je.values()))
                        voll = rest == 0 and teile & (teile - 1) == 0   # 3, 6 oder 12 kleinste Werte: eine Triole, keine anderthalb
                        dauern = [_dauer(noten[i], rh[i]) for i in drin]
                        if max(dauern) >= EINHEIT // 2 and min(dauern) < EINHEIT // 4:   # eine Halbe steht in keiner Achteltriole
                            continue
                        # Halbe und Viertel neben einer Achteltriole gehören nicht von selbst dazu
                        if nachbar and all(int(rh[i].partition("_")[2]) >= 8 for i in drin) or voll and (belegt3(drin) or genau and tuple(
                                _schrift(min((rh[i] for i in drin if gruppe[i] == g), key=lambda q: _dauer(noten[drin[0]], q))) for g in sorted(je)) in feld.muster):
                            yield "Triole", {i: triole(rh[i]) for i in drin}
        # Unter einem Balken mischt homr manchmal Fünftel und Sechstel: Es gilt, was überwiegt
        for ort, ii in stimmen.items():
            krumm = [i for i in ii if _krumm(rh[i])]
            for i in krumm:
                nah = [j for j in ii if j != i and abs(gruppe[j] - gruppe[i]) <= 6 and ist_triole(rh[j]) and _schrift(rh[j]) == _schrift(rh[i])]
                if len(nah) >= 2:
                    ziel = rh[nah[0]].partition("_")[2]
                    yield "Tole", {j: rh[j].partition("_")[0] + "_" + ziel for j in krumm if _schrift(rh[j]) == _schrift(rh[i]) and abs(gruppe[j] - gruppe[i]) <= 6}
                    break
        # Triolen über alle Stimmen einer Gruppenfolge (Balken quer durch beide Systeme)
        je_gruppe = [[] for _ in gruppen]
        for i in range(len(noten)):
            if klang[i] and triole(rh[i]) and _dauer(noten[i], rh[i]) <= EINHEIT // 8:
                je_gruppe[gruppe[i]].append(i)
        for a in range(len(gruppen)):
            drin = []
            for e in range(a, min(len(gruppen), a + 5)):
                drin = drin + je_gruppe[e]
                if len({noten[i].position for i in drin}) < 2:
                    continue
                je = {}
                for i in drin:
                    je[gruppe[i]] = min(_dauer(noten[i], rh[i]), je.get(gruppe[i], 1 << 30))
                teile, rest = divmod(sum(je.values()), 3 * min(je.values()))
                if any(ist_triole(rh[i]) for i in range(len(noten)) if klang[i] and a - 1 <= gruppe[i] <= e + 1) \
                        or len(je) >= 3 and rest == 0 and teile & (teile - 1) == 0 and all(gruppe[i] in je for i in range(len(noten)) if klang[i] and a <= gruppe[i] <= e) and belegt3(drin):
                    yield "Triole quer", {i: triole(rh[i]) for i in drin}
        # Achtel + punktierte Viertel unter einem Balken: Sechzehntel + punktierte Achtel
        for ort, ii in stimmen.items():
            je = {}
            for i in ii:
                je.setdefault(gruppe[i], []).append(i)
            ff = [je[k] for k in sorted(je)]
            for u, v in zip(ff, ff[1:]):
                ru, rv = {rh[i] for i in u}, {rh[i] for i in v}
                if len(ru) != 1 or len(rv) != 1 or not all(rh[i].startswith("note") for i in u + v):
                    continue
                wu, wv = ru.pop().partition("_")[2], rv.pop().partition("_")[2]
                kurz, lang = (wu, wv) if wv.endswith(".") else (wv, wu)
                if kurz in GERADE and lang.endswith(".") and lang[:-1] in GERADE and int(kurz) == 2 * int(lang[:-1]) and lang == "4." \
                        and lage[u[0]] is not None and lage[v[0]] is not None and any(_zweiter_balken(feld, lage[p], lage[q]) for p in u for q in v):
                    yield "Balken", {i: f"note_{int(rh[i].partition('_')[2].rstrip('.')) * 2}" + ("." if rh[i].endswith(".") else "") for i in u + v}
        # Als Achtel gelesen, aber am Hals hängt weder Balken noch Fähnchen: ein Viertel
        for i in range(len(noten)):
            if klang[i] and rh[i] in ("note_8", "note_12") and lage[i] is not None and lage[i].sicher:
                if ("nackt", i) not in gemerkt:
                    gemerkt["nackt", i] = _nackter_hals(feld, lage[i])
                if gemerkt["nackt", i]:
                    yield "Viertel", {i: "note_4"}
        # Ein Hals, zweierlei Wert: der kürzere gilt
        for g in range(len(gruppen)):
            ii = [i for i in range(len(noten)) if gruppe[i] == g and klang[i] and rh[i].startswith("note") and lage[i] is not None]
            if len({_dauer(noten[i], rh[i]) for i in ii}) < 2:
                continue
            kurz = min(ii, key=lambda i: _dauer(noten[i], rh[i]))
            d = _dauer(noten[kurz], rh[kurz])
            lang = [i for i in ii if d < _dauer(noten[i], rh[i]) <= EINHEIT // 4]   # Halbe haben hohle Köpfe, die verwechselt homr nicht
            if lang:
                k = ("hals", g, tuple(lang), kurz)
                if k not in gemerkt:
                    gemerkt[k] = [i for i in lang if any(_am_selben_hals(feld, lage[i], lage[j]) for j in ii if j not in lang)]
                if gemerkt[k]:
                    yield "gemeinsamer Hals", {i: rh[kurz] for i in gemerkt[k]}

        # Eine lange Note, die in der zweiten Stimme die nächste blockiert, gehört zum Akkord der ersten (dort zählt der kürzeste Wert)
        for i, s in enumerate(noten):
            if klang[i] and s.position.endswith("2") and i not in getauscht and any(
                    klang[j] and gruppe[j] == gruppe[i] and noten[j].position == s.position[:-1] and _dauer(noten[j], rh[j]) < _dauer(s, rh[i]) for j in range(len(noten))) \
                    and any(klang[j] and noten[j].position == s.position and gruppe[j] > gruppe[i] for j in range(len(noten))):
                yield "Stimme", {("ort", i): True}
        # Eine Note setzt die Nachbarstimme desselben Systems fort (gleicher Wert), steht aber in der, die noch klingt
        for i, s in enumerate(noten):
            if klang[i] and i not in getauscht and gruppe[i] and rh[i].startswith("note"):
                vor = [j for j in range(i) if gruppe[j] == gruppe[i] - 1 and klang[j]]
                if any(noten[j].position == _andere(s.position) and rh[j] == rh[i] for j in vor) \
                        and any(noten[j].position == s.position and _dauer(noten[j], rh[j]) > _dauer(s, rh[i]) for j in vor):
                    yield "Stimme", {("ort", i): True}

    # Hälse durch beide Systeme: Da wandert die Melodie zwischen den Händen, eine Hand darf zwischendurch schweigen
    quer = any(gruppe[i] == gruppe[j] and lage[i] is not None and lage[j] is not None and _hand(noten[i]) != _hand(noten[j]) and _am_selben_hals(feld, lage[i], lage[j])
               for i in range(len(noten)) if klang[i] for j in range(i + 1, min(len(noten), i + 9)) if klang[j])

    # Was an einem Hals hängt, hat einen Notenwert: Ändert sich einer, ändern sich alle
    hals = {}
    for i in range(len(noten)):
        for j in range(i + 1, min(len(noten), i + 9)):
            if gruppe[i] == gruppe[j] and all(klang[q] and lage[q] is not None and noten[q].rhythm.startswith("note") and wert0[q] <= EINHEIT // 4 for q in (i, j)) \
                    and _am_selben_hals(feld, lage[i], lage[j]):
                hals.setdefault(i, set()).add(j); hals.setdefault(j, set()).add(i)

    def bewerten(rh, getauscht=frozenset()):
        w = [_dauer(s, r) if k else 0 for s, r, k in zip(noten, rh, klang)]
        l, lu, get, neu, st = _spielen([[(i, _andere(p) if i in getauscht else p) for i, p in g] for g in takt] if getauscht else takt, w)
        return abs(l - soll) + 2 * st + (lu // 4 if quer else lu), l, lu, get, neu, st

    start = bewerten(rh0)
    if start[1] == soll and start[2] == start[5] == 0:   # nur falsch zusammengestellt
        return "getrennt", [[noten[i] for i, _ in t] for t in start[4]]
    leer = frozenset()
    # Akkorde an einem Hals und Viertel ohne Balken zuerst: Das ist am Druck belegt und lohnt sich beim Zählen oft erst im Zusammenspiel
    rh, was = rh0, ()
    for _ in range(len(gruppen)):
        name, tausch = next(((a, q) for a, q in zuege(rh, leer) if a in ("gemeinsamer Hals", "Viertel")), ("", None))
        if tausch is None:
            break
        rh, was = tuple(tausch.get(i, q) for i, q in enumerate(rh)), was + (name,)
    schweigt = max(start[2], bewerten(rh)[2])
    for anfang in ([(0, rh, was, leer)] if was else []) + ([] if "Viertel" in was else [(start[0], rh0, (), leer)]):
        fund = _breitensuche(anfang, zuege, bewerten, soll, hals, lambda b: b[2] == 0 or quer and b[2] <= schweigt, vollstaendig, 5 if genau else TIEFE)
        if fund:
            rh, was, orte, b = fund
            alt = [(s.rhythm, s.position) for s in noten]
            for i, (s, r) in enumerate(zip(noten, rh)):
                if s.rhythm != r:
                    s.rhythm, s._duration = r, None
                if i in orte:
                    s.position = _andere(s.position)
            neu = [[noten[i] for i, _ in t] for t in b[4]]
            if _echte_laenge(neu) == soll:   # der Erzeuger zählt genauso
                return ", ".join(was), neu
            for s, (r, p) in zip(noten, alt):
                s.rhythm, s.position, s._duration = r, p, None
    return None


def _breitensuche(anfang, zuege, bewerten, soll, hals, luecken_gut, vollstaendig, tiefe):
    schicht, gesehen = [anfang], {(anfang[1], anfang[3])}
    for _ in range(tiefe):
        weiter = []
        for _, rh, was, orte in schicht:
            for name, tausch in zuege(rh, orte):
                offen = [i for i in tausch if not isinstance(i, tuple)]
                while offen:
                    i = offen.pop()
                    for j in hals.get(i, ()):
                        if j not in tausch and rh[j] == rh[i]:
                            tausch[j] = tausch[i]; offen.append(j)
                n = tuple(tausch.get(i, r) for i, r in enumerate(rh))
                o = orte | {k[1] for k in tausch if isinstance(k, tuple)}
                if (n, o) in gesehen:
                    continue
                gesehen.add((n, o))
                b = bewerten(n, o)
                weiter.append((b[0] + 40 * b[3], n, was + (name,), o, b))
        weiter.sort(key=lambda q: q[0])
        for _, rh, was, orte, b in weiter:
            # Ein Stimmentausch allein ist nirgends gedruckt: Er macht auch einen Takt mit einer falschen Note passend
            if b[1] == soll and b[5] == 0 and luecken_gut(b) and set(was) - {"Stimme", "Pause der anderen Stimme"} and vollstaendig(b[4], rh, orte):
                return rh, was, orte, b
        schicht = [q[:4] for q in weiter[:BREITE]]
        if SPUR:
            print([(round(q[0] / 6720, 2), q[2], q[4][1] / 6720, q[4][2] / 6720, q[4][5] / 6720) for q in weiter[:3]], file=sys.stderr)
    return None
