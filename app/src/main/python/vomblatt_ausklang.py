"""
Zeichen, die am Ausklang hängen und die homr nicht kennt: Klingenlassen-Bogen (l.v., ein kurzer Bogen, der frei endet) und Fermate über
dem Taktstrich.

homr liest den Klingenlassen-Bogen als Anfang eines Bogens ohne Ende. Ein fehlendes Ende allein beweist nichts (homr übersieht auch echte);
gezählt wird nur, wenn der Bogen im Bild kurz hinter dem Kopf beginnt und sichtbar vor der nächsten Note und vor dem Taktstrich aufhört.
"""
import numpy as np

from vomblatt_fein import _durchgehend
from vomblatt_verz import _verz


def _teile(s):
    return [t for t in (s.slur or "").split("_") if t]


def _ohne_ende(folge):
    """Akkorde einer Hand, deren Bogenanfang kein Bogenende folgt"""
    offen = []
    for o in folge:
        for s in o.noten:
            if "slurStop" in _teile(s) and offen:
                offen.pop()
        for s in o.noten:
            if "slurStart" in _teile(s):
                offen.append((o, s))
    return offen


_SCHAB = {}


def _schablonen():
    """Bögen als Punktfolgen relativ zur Kopfmitte in Linienabständen: Längen, Richtungen, x und y (je Bogen 25 Punkte)"""
    if not _SCHAB:
        t = np.linspace(0, 1, 25)
        ls, rs, xs, ys = [], [], [], []
        for l in np.arange(1.4, 14.01, 0.3):
            for h in (0.25, 0.4, 0.55, 0.75, 1.0):
                if h > 0.45 * l:
                    continue
                for x0 in (0.75, 1.0, 1.25):
                    for y0 in (0.0, 0.2, 0.4, 0.6):
                        for r in (-1, 1):
                            ls.append(l); rs.append(r); xs.append(x0 + l * t); ys.append(r * (y0 + 4 * h * t * (1 - t)))
        _SCHAB.update(l=np.array(ls), r=np.array(rs), x=np.array(xs, np.float32), y=np.array(ys, np.float32))
    return _SCHAB


def bogen(blatt, ort, y, grenze):
    """Bogen, der rechts am Kopf (ort.x, y) beginnt: (Güte 0…1, x des Endes, Richtung), längstens bis [grenze]"""
    ls, lsx = blatt.ls, blatt.lsx
    weit = min(14.0, (grenze - ort.x) / lsx - 0.6)
    if weit < 1.4:
        return None
    sy = ort.system
    # Ausschnitt gerade gerückt: Zeile = Höhe über bzw. unter dem Kopf, die Notenlinien liegen darin waagrecht
    hoch = int(np.ceil(2.4 * ls)); breit = int(np.ceil((weit + 1.5) * lsx))
    spalten = int(round(ort.x)) + np.arange(breit)
    kurve = np.interp(spalten, (spalten[0], spalten[-1]), (sy.y(float(spalten[0]), 2), sy.y(float(spalten[-1]), 2)))
    H, W = blatt.ink.shape
    grund = y + kurve - sy.y(ort.x, 2)
    zeilen = np.arange(-hoch, hoch + 1)
    bild = blatt.ink[np.clip(np.round(grund + zeilen[:, None]).astype(int), 0, H - 1), np.clip(spalten, 0, W - 1)] > 0
    dick = bild.copy(); dick[1:] |= bild[:-1]; dick[:-1] |= bild[1:]
    linie = np.zeros(len(zeilen), bool)
    for k in range(5):
        linie |= np.abs(zeilen - (sy.y(ort.x, k) - y)) < 0.27 * ls
    s = _schablonen(); m = s["l"] <= weit + 0.01
    l, r = s["l"][m], s["r"][m]
    xi = np.clip(np.round(s["x"][m] * lsx).astype(np.int32), 0, breit - 1)
    yy = s["y"][m] * ls
    yi = np.round(yy).astype(np.int32) + hoch
    da = dick[yi, xi]
    # daneben muss es hell sein, sonst ist es eine Fläche (Balken, Text)
    nb = np.zeros_like(da)
    for d in (-0.45 * ls, 0.45 * ls):
        q = np.clip(np.round(yy + d).astype(np.int32) + hoch, 0, 2 * hoch)
        nb |= bild[q, xi] & ~linie[q]
    frei = ~linie[yi]
    n = frei.sum(axis=1)
    # das Ende muss zu sehen sein, nicht in einer Notenlinie stecken
    gut = (n >= 8) & (frei[:, -10:].sum(axis=1) >= 3) & (da & frei)[:, -8:].any(axis=1)
    if not gut.any():
        return None
    n = np.maximum(n, 1)
    guete = np.where(gut, (da & ~nb & frei).sum(axis=1) / n + 0.01 * l * ((da & frei).sum(axis=1) / n >= 0.9), -1)
    k = int(guete.argmax())
    return float(guete[k]), float(ort.x + s["x"][m][k, -1] * lsx), int(r[k])


def klingen(folgen, blatt, striche):
    """[folgen]: je Stimme und Hand die Akkorde aller Zeilen – ein Bogen über das Zeilenende findet sein Ende in der nächsten"""
    n = 0
    for folge in folgen:
        for o, s in _ohne_ende(folge):
            if not o.sicher or o.klein:
                continue
            i = next(i for i, q in enumerate(folge) if q is o)
            if any({q.pitch for q in o.noten} <= {q.pitch for q in p.noten} and any("slurStop" in _teile(q) for q in p.noten) for p in folge[i + 1:i + 6]):   # dazwischen kann die zweite Stimme stehen
                continue   # derselbe Akkord folgt und trägt ein Bogenende: ein Haltebogen, dessen Mitte im Foto verblasst ist
            nach = [q for q in folge if q.system is o.system and q.x > o.x + 0.5 * blatt.lsx]
            strich = min([x for x in striche[o.system.row] if x > o.x + 1.2 * blatt.lsx], default=float(o.system.xs[-1]))
            kopf = min((q.x for q in nach), default=float(o.system.xs[-1]) + blatt.lsx)
            grenze = max(strich, min(kopf, strich + 6 * blatt.lsx))   # auch hinter den Strich sehen: ein Haltebogen läuft darüber
            funde = [f for f in (bogen(blatt, o, q.lage.y, grenze) for q in o.noten) if f]
            if not funde:
                continue
            guete, ende = max(funde)[0], float(np.median([f[1] for f in funde]))
            if guete < 0.9 or ende > strich - (0.7 if nach else 1.3) * blatt.lsx or ende > kopf - 1.5 * blatt.lsx:
                continue
            for q in o.noten:
                q.slur = "_".join(t for t in _teile(q) if t != "slurStart") or "_"
                _verz(q)["klingen"] = True
            n += 1
    return n


def _kasten(ink, k):
    """Kasten um einen Formteil-Buchstaben: links und rechts ein durchgehender senkrechter Strich (eine Fermate hat dort nur den Ansatz des Bogens)"""
    import cv2

    r = int(1.2 * max(k[2] - k[0], k[3] - k[1]))
    n, lab, st, _ = cv2.connectedComponentsWithStats((ink[max(0, k[1] - r):k[3] + r, max(0, k[0] - r):k[2] + r] > 0).astype(np.uint8), connectivity=8)
    for i in range(1, n):
        x, y, w, h, _f = st[i]
        if w < 0.7 * (k[2] - k[0]) or h < 0.7 * (k[3] - k[1]) or max(w, h) > 2 * min(w, h):
            continue
        m = lab[y:y + h, x:x + w] == i; b = max(2, int(0.15 * w)); o = max(2, int(0.15 * h))
        if min(m[:, :b].any(axis=1).mean(), m[:, -b:].any(axis=1).mean(), m[:o].any(axis=0).mean(), m[-o:].any(axis=0).mean()) > 0.85:
            return True
    return False


def strichfermaten(folgen, blatt, striche):
    """Fermate genau über (oder unter) einem Taktstrich: gehört zum Taktende, nicht zu einer Note"""
    from vomblatt_eye import lesen

    ls, lsx = blatt.ls, blatt.lsx
    H, W = blatt.ink.shape
    bilder, wo = [], []
    for ri, row in enumerate(blatt.rows):
        for x in striche[ri][1:]:
            for hoch in (2.0, 2.6):
                y1 = row[0].y(x, 0) - 0.22 * ls; y0 = y1 - hoch * ls
                l, r, t, b = int(max(0, x - 1.9 * lsx)), int(min(W, x + 1.9 * lsx)), int(max(0, y0)), int(y1)
                m = blatt.ink[t:b, l:r] > 0
                if m.size == 0 or m.sum() < 0.4 * ls * lsx:
                    continue
                ys, xs = np.flatnonzero(m.sum(axis=1) > 1), np.flatnonzero(m.sum(axis=0) > 1)
                if len(ys) < 3 or len(xs) < 3:
                    continue
                k = (l + int(xs[0]), t + int(ys[0]), l + int(xs[-1]) + 1, t + int(ys[-1]) + 1)
                w, h = (k[2] - k[0]) / lsx, (k[3] - k[1]) / ls
                if not (1.5 <= w <= 3.8 and 0.9 <= h <= 2.6) or abs((k[0] + k[2]) / 2 - x) > 0.6 * lsx or _kasten(blatt.ink, k):
                    continue
                p = blatt.patch(k)
                if p is not None:
                    bilder.append(p); wo.append((ri, x))
    gut = {w: art for (art, p, _), w in zip(lesen("frei", bilder), wo) if art.startswith("fermate") and p >= 0.97} if bilder else {}
    # klebt die Fermate am Taktstrich, fehlt er oft in homrs Liste: dann zählt der Strich, der im Bild genau darunter durchläuft
    for p, art, k, _ in getattr(blatt, "alle", []):
        x = (k[0] + k[2]) / 2
        if not art.startswith("fermate") or p < 0.97 or _kasten(blatt.ink, [int(round(v)) for v in k[:4]]) or any(ri == k[4] and abs(x - q) < 1.5 * lsx for ri, q in gut):
            continue
        row = blatt.rows[k[4]]
        if len(row) > 1 and k[3] < row[0].y(x, 1) and any(_durchgehend(blatt, row, x + d * lsx) for d in (-0.4, -0.2, 0, 0.2, 0.4)):
            gut[(k[4], x)] = art
    n = 0
    for (ri, x), art in gut.items():
        orte = [o for f in folgen for o in f if o.system.row == ri and not o.klein]
        if any(abs(o.x - x) < 1.2 * lsx for o in orte):   # steht über der Note
            continue
        vor = [o for o in orte if o.x < x]
        if vor:
            _verz(max(vor, key=lambda o: o.x).erste)["strichfermate"] = {"fermate_kurz": "angled", "fermate_lang": "square"}.get(art, "")
            n += 1
    return n
