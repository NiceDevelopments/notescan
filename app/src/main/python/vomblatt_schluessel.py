"""
Kleine Schlüssel mitten in der Zeile am Bild nachprüfen.

homr liest einen Schlüsselwechsel fast immer, ordnet ihn aber manchmal dem falschen Notensystem zu – dann stimmen alle Töne danach
nicht. Ein Schlüssel sitzt immer auf derselben Höhe im System; darum genügt ein Vergleich mit gesetzten Vorlagen (vomblatt_schluessel.npz,
tools/make_clef_templates.py) auf dem gerade gezogenen System.
"""
import os
import sys

import numpy as np

MASS, OBEN, UNTEN = 12, 1.6, 5.6   # wie in make_clef_templates.py
_vorlagen = {}


def _laden():
    if not _vorlagen:
        with np.load(os.path.join(os.path.dirname(__file__), "vomblatt_schluessel.npz")) as d:
            for k in d.files:
                _vorlagen.setdefault(k.split("_")[0], []).append(d[k].astype(np.float32))
    return _vorlagen


def streifen(blatt, sy, a, e):
    """System zwischen x = a und e gerade gezogen, MASS Bildpunkte je Linienabstand; dunkel = groß"""
    import cv2

    n = max(4, int(round((e - a) / blatt.lsx * MASS)))
    xs = a + (np.arange(n) + 0.5) * (e - a) / n
    o = np.interp(xs, sy.xs, sy.lines[0]); g = (np.interp(xs, sy.xs, sy.lines[4]) - o) / 4
    zeilen = (np.arange(int((OBEN + UNTEN) * MASS) + 6) - 3) / MASS - OBEN
    my = (o[None] + zeilen[:, None] * g[None]).astype(np.float32)
    mx = np.broadcast_to(xs[None].astype(np.float32), my.shape).copy()
    return 255.0 - cv2.remap(blatt.gray, mx, my, cv2.INTER_AREA if g.mean() > MASS else cv2.INTER_LINEAR, borderValue=255).astype(np.float32)


def aehnlich(blatt, sy, a, e, art):
    """(beste Ähnlichkeit 0–1, x) eines kleinen Schlüssels [art] („G2“, „F4“, „C3“) zwischen x = a und e"""
    import cv2

    if art not in _laden() or e - a < 1.2 * blatt.lsx:
        return 0.0, None
    s = cv2.GaussianBlur(streifen(blatt, sy, a, e), (0, 0), 0.8)
    best = (0.0, None)
    for v in _vorlagen[art]:
        if v.shape[1] >= s.shape[1]:
            continue
        r = cv2.matchTemplate(s, cv2.GaussianBlur(v, (0, 0), 1.2), cv2.TM_CCOEFF_NORMED)
        i = int(r.argmax()); q = float(r.flat[i])
        if q > best[0]:
            best = q, a + (i % r.shape[1] + v.shape[1] / 2) / MASS * blatt.lsx
    return best


def _kopf(feld, sy, x, stufe):
    """wie sicher auf Höhe [stufe] (halbe Linienabstände über der Mittellinie) nahe x ein Notenkopf liegt"""
    b = feld.blatt
    y = int(round(sy.y(x, 2) - stufe * sy.gap(x) / 2))
    if not 0 <= y < feld.dichte.shape[0]:
        return 0.0
    r = feld.dichte[y, int(max(0, x - 0.7 * b.lsx)):int(x + 0.7 * b.lsx) + 1]
    return float(r.max()) if r.size else 0.0


def _umdeuten(seq, i, e, hand, alt, neu, feld, sy):
    """
    Ab Stelle i gilt in [hand] die Mittellinie [neu] statt [alt], bis zum nächsten Schlüssel oder Zeilenende. homr liest Noten oft passend zum
    vermeintlichen Schlüssel: Passen die Köpfe im Bild nur mit den alten Höhen, rücken die Töne mit.
    """
    from vomblatt_fein import _hand, _note, _stufe, _ton

    noten = []
    for s in seq[i:e]:
        if s.rhythm.startswith("clef") and _hand(s) == hand:
            break
        if _note(s) and _hand(s) == hand and s.image_coordinates is not None:
            noten.append(s)
    if not noten or alt == neu:
        return 0
    bleibt, rueckt = [], []
    for s in noten:
        x, p = feld.arbeit(s.image_coordinates)[0], _stufe(s.pitch)
        bleibt.append(_kopf(feld, sy, x, p - neu)); rueckt.append(_kopf(feld, sy, x, p - alt))
    if os.environ.get("VOMBLATT_DEBUG"):
        print("  Köpfe", [s.pitch for s in noten], [round(q, 1) for q in bleibt], [round(q, 1) for q in rueckt], file=sys.stderr)
    if np.mean(rueckt) < np.mean(bleibt) + 0.2:
        return 0
    for s in noten:
        s.pitch = _ton(_stufe(s.pitch) + neu - alt)
    return len(noten)


def pruefen(voices, zeilen, feld):
    """Schlüssel, die im anderen System stehen als gelesen, umhängen und übersehene ergänzen; liefert die Zahl der Änderungen"""
    from homr.transformer.vocabulary import EncodedSymbol
    from vomblatt_fein import _hand, _note
    from vomblatt_omr import _clef_center

    b, zahl, neu = feld.blatt, 0, []
    for z in zeilen:
        seq, sah = voices[z.vi], False
        mitte = [None, None]
        for s in seq[:z.a]:
            if s.rhythm.startswith("clef"):
                mitte[_hand(s)] = _clef_center(s.rhythm)
        wo = [getattr(s, "lage", None).x if _note(s) and getattr(s, "lage", None) is not None else None for s in seq[z.a:z.e]]

        def nachbarn(i, hand=None):
            """x der letzten Note davor und der ersten danach"""
            def x(k):
                return wo[k] if hand is None or _hand(seq[z.a + k]) == hand else None
            vor = [x(k) for k in range(i - z.a) if x(k) is not None][-6:]; nach = [x(k) for k in range(i - z.a, z.e - z.a) if x(k) is not None][:6]
            return (max(vor) if vor else float(z.systeme[0].xs[0])), (min(nach) if nach else float(z.systeme[0].xs[-1]))

        for i in range(z.a, z.e):
            s = seq[i]
            sah = sah or _note(s)
            if not s.rhythm.startswith("clef"):
                continue
            h, art, m = _hand(s), s.rhythm.split("_")[1], _clef_center(s.rhythm)
            if sah and z.systeme[1] is not None and art in _laden() and None not in mitte:
                l, r = nachbarn(i)
                hier, _ = aehnlich(b, z.systeme[h], l - 1.5 * b.lsx, r + 1.5 * b.lsx, art)
                dort, _ = aehnlich(b, z.systeme[1 - h], l - 1.5 * b.lsx, r + 1.5 * b.lsx, art)
                # Gilt der Schlüssel hier ohnehin schon, wird er mitten in der Zeile nie noch einmal gedruckt: dann genügt ein kleinerer Abstand
                doppelt = m == mitte[h] and m != mitte[1 - h]
                if dort > 0.62 and hier < 0.5 and dort - hier > 0.22 or doppelt and dort > 0.55 and hier < 0.5 and dort - hier > 0.14:
                    print(f"Schlüssel {art} steht im anderen System ({hier:.2f}/{dort:.2f})", file=sys.stderr)
                    s.position = "upper" if h else "lower"
                    _umdeuten(seq, i + 1, z.e, h, m, mitte[h], feld, z.systeme[h])
                    _umdeuten(seq, i + 1, z.e, 1 - h, mitte[1 - h], m, feld, z.systeme[1 - h])
                    h = 1 - h; zahl += 1
            mitte[h] = m
        # Lücken zwischen den Noten je System: steht dort ein Schlüssel, den niemand gelesen hat?
        for h, sy in enumerate(z.systeme):
            if sy is None:
                continue
            m, noten = None, []
            for s in seq[:z.a]:
                if s.rhythm.startswith("clef") and _hand(s) == h:
                    m = s.rhythm.split("_")[1]
            stellen, letzte = [], None
            for i in range(z.a, z.e):
                s = seq[i]
                if s.rhythm.startswith("clef") and _hand(s) == h:
                    m = s.rhythm.split("_")[1]; letzte = None   # hier ist einer gelesen
                elif wo[i - z.a] is not None and _hand(s) == h:
                    x = wo[i - z.a]
                    if letzte is not None and x - letzte > 2.6 * b.lsx and m in ("G2", "F4"):
                        stellen.append((i, letzte, x, m))
                    letzte = x if letzte is None else max(letzte, x)
            for i, l, r, m in stellen:
                for art in ("G2", "F4"):
                    if art == m:
                        continue
                    q, x = aehnlich(b, sy, l + 0.4 * b.lsx, r - 0.4 * b.lsx, art)
                    if q > 0.8:
                        print(f"Schlüssel {art} übersehen ({q:.2f}) System {h}", file=sys.stderr)
                        neu.append((z.vi, i, h, art, m, z.e, sy))
    for vi, i, h, art, m, e, sy in sorted(neu, key=lambda q: (q[0], q[1]), reverse=True):
        seq = voices[vi]
        _umdeuten(seq, i, e, h, _clef_center("clef_" + m), _clef_center("clef_" + art), feld, sy)
        while i > 0 and seq[i - 1].rhythm == "chord":   # vor den ganzen Akkord
            i -= 2
        t = EncodedSymbol("clef_" + art, position="lower" if h else "upper")
        t.image_coordinates = seq[i].image_coordinates
        seq.insert(i, t); zahl += 1
    return zahl
