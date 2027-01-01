"""
Grafische Sprungzeichen über den Notensystemen finden: Segno (𝄋) und Coda (𝄌).

homr kennt beide Zeichen nicht (im Vokabular auskommentiert), die Texterkennung liest sie nicht als Wort. Ohne sie
springt „D.S.“ nirgendwohin, und „D.C./D.S. al Coda“ findet die Coda nur, wenn „To Coda“/„Coda“ als Text dasteht.

Erkennung über die Form (kein Vorlagen-Abgleich – die Zeichen sehen je Notenschrift verschieden aus, die Bauweise
ist aber immer gleich):
  Coda  – Ring (Kreis/Oval) mit Kreuz, dessen Arme über den Ring hinausragen: 3–4 Löcher in verschiedenen Vierteln,
          dünne Arme oben, unten, links und rechts.
  Schlange – zweites Segno („§§“, drei ineinandergehängte S): hoch und schmal, zwei schräge Löcher übereinander, oben rechts und unten links offen.
  Segno – S mit Schrägstrich von links unten nach rechts oben, dazu zwei gefüllte Punkte (links tiefer, rechts höher).
Gesucht wird nur über dem obersten Notensystem jeder Zeile (dort stehen beide Zeichen), bis 6,5 Linienabstände hoch.
"""
import os
import sys


def _holes(mask):
    """Löcher in einem Stück (umschlossener Hintergrund): Liste (x, y, w, h, fläche) in Koordinaten von [mask]."""
    import cv2
    import numpy as np

    pad = np.zeros((mask.shape[0] + 4, mask.shape[1] + 4), np.uint8)
    pad[2:-2, 2:-2] = (mask > 0).astype(np.uint8) * 255
    res = cv2.findContours(pad, cv2.RETR_CCOMP, cv2.CHAIN_APPROX_SIMPLE)
    cnts, hier = res[-2], res[-1]
    out = []
    if hier is None:
        return out
    for c, hrow in zip(cnts, hier[0]):
        if hrow[3] < 0:  # äußere Kontur, kein Loch
            continue
        x, y, w, h = cv2.boundingRect(c)
        out.append((x - 2, y - 2, w, h, float(cv2.contourArea(c))))
    return out


def _is_coda(mask, ls, dbg=None):
    import numpy as np

    h, w = mask.shape
    if not (1.6 * ls <= h <= 6.5 * ls and 1.4 * ls <= w <= 6.5 * ls and 0.6 <= h / w <= 2.0):
        return False
    holes = [o for o in _holes(mask) if o[4] >= max(5, 0.03 * ls * ls)]
    if dbg is not None:
        dbg["holes"] = len(holes)
    if not 3 <= len(holes) <= 5:
        return False
    hx0 = min(o[0] for o in holes); hy0 = min(o[1] for o in holes)
    hx1 = max(o[0] + o[2] for o in holes); hy1 = max(o[1] + o[3] for o in holes)
    # die Löcher liegen in mindestens drei Vierteln rund um die Mitte des Rings
    mx, my = (hx0 + hx1) / 2, (hy0 + hy1) / 2
    quads = {(o[0] + o[2] / 2 > mx, o[1] + o[3] / 2 > my) for o in holes}
    if len(quads) < 3:
        return False
    # Löcher zusammen deutlich kleiner als das Zeichen: Arme ragen über den Ring hinaus
    if dbg is not None:
        dbg["arme"] = [round(v / ls, 2) for v in (hy0, h - hy1, hx0, w - hx1)]
    # manche Schriften (Sibelius) ziehen das Kreuz oben und unten nur knapp heraus – dann müssen es genau vier Felder sein
    if min(hy0, h - hy1) < (0.22 if len(holes) == 4 and len(quads) == 4 else 0.35) * ls or min(hx0, w - hx1) < 0.3 * ls:
        return False
    # oben und unten nur ein dünner Arm (kein voller Bogen wie bei einer 8 oder einem Kreis)
    top = mask[: max(1, int(0.15 * h))].any(axis=0).sum()
    bot = mask[h - max(1, int(0.15 * h)):].any(axis=0).sum()
    if dbg is not None:
        dbg["arm_oben_unten"] = [round(top / w, 2), round(bot / w, 2)]
    if top > 0.4 * w or bot > 0.4 * w:
        return False
    left = mask[:, : max(1, int(0.12 * w))].any(axis=1).sum()
    right = mask[:, w - max(1, int(0.12 * w)):].any(axis=1).sum()
    if left > 0.4 * h or right > 0.4 * h:
        return False
    return True


def _is_schlange(mask, ls):
    import numpy as np

    h, w = mask.shape
    if not (3.2 * ls <= h <= 7 * ls and 1.7 <= h / w <= 3.6):
        return False
    holes = sorted((o for o in _holes(mask) if o[4] >= 0.02 * h * w), key=lambda o: o[1])
    if len(holes) != 2:
        return False
    # beide Löcher in der Mitte übereinander, fast gleich groß, zusammen das mittlere Drittel
    if any(abs(o[0] + o[2] / 2 - w / 2) > 0.2 * w or o[2] < 0.35 * w for o in holes) or not 0.5 <= holes[0][4] / holes[1][4] <= 2:
        return False
    if holes[0][1] < 0.15 * h or holes[1][1] + holes[1][3] > 0.85 * h:
        return False
    c = int(w / 2)
    col = mask[:, max(0, c - 1):c + 2].any(axis=1).astype(np.int8)
    if int((np.diff(np.concatenate([[0], col])) == 1).sum()) != 5:
        return False
    # Bögen: oben nach rechts offen, unten nach links
    r, l = mask[int(0.15 * h):int(0.35 * h), int(0.6 * w):], mask[int(0.65 * h):int(0.85 * h), :int(0.4 * w)]
    return bool((~r.any(axis=1)).any() and (~l.any(axis=1)).any())


def _is_segno(mask, dots, ls, dbg=None, gap=0.0):
    """[mask] Hauptstück (S + Schrägstrich), [dots] Mitten (x, y) gefüllter Punkte in Koordinaten des Ausschnitts."""
    import cv2
    import numpy as np

    h, w = mask.shape
    if not (1.8 * ls <= h <= 5.0 * ls and 1.0 * ls <= w <= 3.8 * ls and 0.9 <= h / w <= 2.8):
        return False
    cx, cy = w / 2, h / 2
    left = [d for d in dots if d[0] < cx - 0.1 * w]
    right = [d for d in dots if d[0] > cx + 0.1 * w]
    if dbg is not None:
        dbg["punkte"] = (len(left), len(right))
    # Punkte getrennt: links tiefer, rechts höher (wie der Schrägstrich). Manche Schriften setzen sie so dicht an S und
    # Schrägstrich, dass sie im Foto anwachsen – dann muss die Form allein eindeutig sein (siehe unten).
    separate = bool(left and right and any(l[1] > r[1] for l in left for r in right))
    # S: die Mittelsenkrechte kreuzt mindestens drei Striche (Bogen oben, Mitte/Schrägstrich, Bogen unten)
    col = mask[:, max(0, int(cx) - 1):int(cx) + 2].any(axis=1).astype(np.int8)
    runs = int((np.diff(np.concatenate([[0], col])) == 1).sum())
    # Schrägstrich von links unten nach rechts oben über die ganze Höhe
    thick = cv2.dilate(mask, np.ones((3, 3), np.uint8))
    best = 0.0
    for a in (0.05, 0.12, 0.2):
        for b in (0.05, 0.12, 0.2):
            p0 = np.array([a * w, (1 - 0.04) * h]); p1 = np.array([(1 - b) * w, 0.04 * h])
            pts = [p0 + (p1 - p0) * t for t in np.linspace(0.1, 0.9, 25)]
            hit = np.mean([thick[min(h - 1, int(y)), min(w - 1, int(x))] > 0 for x, y in pts])
            best = max(best, float(hit))
    if dbg is not None:
        dbg["s_striche"] = runs
        dbg["schraeg"] = round(best, 2)
    if separate:
        return runs >= 3 and best >= 0.8
    # ohne getrennte Punkte: durchgehender Schrägstrich und kein geschlossener Ring (Ø hat zwei Löcher)
    holes = [o for o in _holes(mask) if o[4] >= max(5, 0.03 * ls * ls)]
    if dbg is not None:
        dbg["loecher"] = len(holes)
    # nur dicht über dem System – weiter oben sind S, Z, 3 aus Titeln und Abzeichen zu ähnlich (Hey Roger, Stufe Zwei)
    return runs >= 3 and best >= 0.9 and len(holes) <= 1 and h >= 2.2 * ls and gap <= 3.0


def detect(gray, systems, to_input_image, debug=False):
    """
    [gray] vorverarbeitetes Graubild (homrs Koordinaten), [systems] Liste (xs, oberste_linie_y, ls, obergrenze_y) je
    Zeile (nach Höhe sortiert). Liefert [{"type": "segno"|"coda", "l","t","r","b" (Foto), "system": i}].
    """
    import cv2
    import numpy as np

    ink = cv2.adaptiveThreshold(gray, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 31, 10)
    H, W = ink.shape[:2]
    found = []
    for si, (xs, top_y, ls, upper) in enumerate(systems):
        # Stücke im weiten Streifen bilden (nicht am Suchrand zerschneiden), dann nach ihrer Mitte auswählen
        mask = np.zeros_like(ink)
        lo = np.maximum(top_y - 9.0 * ls, upper)
        hi = top_y - 0.15 * ls
        poly = np.array([[x, y] for x, y in zip(xs, lo - 3 * ls)] + [[x, y] for x, y in zip(xs[::-1], hi[::-1])], np.int32)
        cv2.fillPoly(mask, [poly], 255)
        band = cv2.bitwise_and(ink, mask)
        n, lab, st, cen = cv2.connectedComponentsWithStats(band, connectivity=8)

        # homrs vorverarbeitetes Bild ist oft waagrecht gestaucht oder gedehnt (Fotos: bis etwa Faktor 2) – die
        # Formprüfung braucht die echten Seitenverhältnisse
        xm, ym = float(np.median(xs)), float(np.median(top_y)) - 3 * ls
        q0 = np.array(to_input_image((xm, ym)), float)
        sx = float(np.hypot(*(np.array(to_input_image((xm + 100.0, ym)), float) - q0))) / 100.0
        sy = float(np.hypot(*(np.array(to_input_image((xm, ym + 100.0)), float) - q0))) / 100.0
        f = sx / sy if sx > 0 and sy > 0 else 1.0
        if debug:
            print(f"  Zeichen Sys{si}: Seitenverhältnis-Ausgleich {f:.2f}", file=sys.stderr)

        def inside(px, py):
            k = int(np.clip(np.searchsorted(xs, px), 0, len(xs) - 1))
            return lo[k] <= py <= hi[k]
        # kleine gefüllte Punkte (für das Segno)
        dots = []
        for i in range(1, n):
            x, y, cw, ch, a = st[i]
            if 0.1 * ls <= cw * f <= 0.8 * ls and 0.1 * ls <= ch <= 0.8 * ls and a >= 0.55 * cw * ch and 0.5 <= cw * f / max(ch, 1) <= 2:
                dots.append((i, float(cen[i][0]), float(cen[i][1])))
        for i in range(1, n):
            x, y, cw, ch, a = st[i]
            if ch < 1.6 * ls or cw * f < 1.0 * ls or ch > 7 * ls or cw * f > 7 * ls or not inside(x + cw / 2, y + ch / 2):
                continue
            sub = (lab[y:y + ch, x:x + cw] == i).astype(np.uint8)
            if abs(f - 1.0) > 0.05:
                sub = (cv2.resize(sub * 255, (max(2, int(round(cw * f))), ch), interpolation=cv2.INTER_LINEAR) > 110).astype(np.uint8)
            info = {} if debug else None
            k_ = int(np.clip(np.searchsorted(xs, x + cw / 2), 0, len(xs) - 1))
            gap = (top_y[k_] - (y + ch)) / ls  # Abstand Unterkante → oberste Notenlinie
            if info is not None:
                info["abstand"] = round(float(gap), 1)
            kind = None
            if _is_coda(sub, ls, info):
                kind = "coda"
            elif _is_schlange(sub, ls):
                kind = "schlange"
            else:
                near = [((dx - x) * f, dy - y) for j, dx, dy in dots
                        if x - 0.6 * ls <= dx <= x + cw + 0.6 * ls and y - 0.3 * ls <= dy <= y + ch + 0.3 * ls]
                if _is_segno(sub, near, ls, info, gap):
                    kind = "segno"
            if debug and os.environ.get("VOMBLATT_DEBUG_IMG") and ch >= 2 * ls:
                g = gray[max(0, y - 10):y + ch + 10, max(0, x - 10):x + cw + 10]
                cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], f"sign_{si}_{x}_{y}.png"),
                            np.hstack([g, ink[max(0, y - 10):y + ch + 10, max(0, x - 10):x + cw + 10]]))
            if debug:
                print(f"  Zeichen-Kandidat Sys{si}: x {x} y {y} {cw * f / ls:.1f}×{ch / ls:.1f} ls {info} -> {kind}", file=sys.stderr)
            if kind is None:
                continue
            p0 = to_input_image((float(x), float(y)))
            p1 = to_input_image((float(x + cw), float(y + ch)))
            found.append({"type": kind, "l": round(p0[0], 1), "t": round(p0[1], 1), "r": round(p1[0], 1),
                          "b": round(p1[1], 1), "system": si})
    return found
