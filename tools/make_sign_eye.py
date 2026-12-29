"""Zeichen-Auge trainieren (vomblatt_eye.py): Netze für einzelne Notationszeichen, nur aus gesetzten Zeichen freier Notenschriften.
Aufruf: python tools/make_sign_eye.py [netz …]     Netze: siehe NETZE; ohne Angabe alle. Ergebnis: app/src/main/python/vomblatt_eye.npz
Braucht numpy, opencv, Pillow, fontTools, verovio und Windows-Schriften. Je Netz etwa 3 Minuten."""
import os
import random
import re
import sys
from multiprocessing import Pool

os.environ.setdefault("OPENBLAS_NUM_THREADS", "8")
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))).replace("\\", "/")
sys.path.insert(0, ROOT + "/app/src/main/python")
from vomblatt_eye import DYN, PAUSE, linien_patch, patch, takt_patch, vor_patch  # noqa: E402

LS = 40  # Zeichengröße beim Setzen: Bildpunkte je Linienabstand
W = "C:/Windows/Fonts/"
U = os.path.expandvars("$LOCALAPPDATA/Microsoft/Windows/Fonts/")
BRAVURA = ROOT + "/app/src/main/assets/fonts/Bravura.otf"
VEROVIO = ("Leipzig", "Leland", "Petaluma", "Gootville")
KURSIV = [p for f in "timesi.ttf timesbi.ttf georgiai.ttf cambriai.ttf BOOKOSI.TTF palai.ttf GARAIT.TTF constani.ttf CENSCBKI.TTF ITCEDSCR.TTF times.ttf georgia.ttf CENSCBK.TTF".split() for p in (W + f, U + f) if os.path.exists(p)]
TEXT = [p for f in "times.ttf timesbd.ttf georgia.ttf georgiab.ttf arial.ttf arialbd.ttf calibri.ttf calibrib.ttf cambriab.ttf pala.ttf GARA.TTF verdana.ttf segoeui.ttf CENSCBK.TTF".split() for p in (W + f, U + f) if os.path.exists(p)] + KURSIV
NOTO = next((p for p in (U + "NotoMusic-Regular.ttf", W + "NotoMusic-Regular.ttf") if os.path.exists(p)), None)

_c = {}


def _font(p, s):
    if (p, s) not in _c:
        _c[p, s] = ImageFont.truetype(p, s)
    return _c[p, s]


def zeichen(p, ch, size):
    """gesetztes Zeichen (oder Wort) als Bild, eng beschnitten"""
    k = (p, ch, size)
    if k not in _c:
        f = _font(p, size); bb = f.getbbox(ch, anchor="ls")
        if bb[2] - bb[0] < 2 or bb[3] - bb[1] < 2:
            _c[k] = None
        else:
            im = Image.new("L", (bb[2] - bb[0] + 2, bb[3] - bb[1] + 2), 0)
            ImageDraw.Draw(im).text((1 - bb[0], 1 - bb[1]), ch, fill=255, font=f, anchor="ls")
            _c[k] = np.array(im)
    return _c[k]


def umriss(schrift, code):
    """SMuFL-Zeichen einer Schrift, die verovio als Umrisse mitbringt (1000 Einheiten = 4 Linienabstände)"""
    k = (schrift, code)
    if k in _c:
        return _c[k]
    import verovio
    from fontTools.pens.recordingPen import RecordingPen
    from fontTools.svgLib.path import parse_path
    f = f"{os.path.dirname(verovio.__file__)}/data/{schrift}/{code}.xml"
    m = re.search(r' d="([^"]+)"', open(f).read()) if os.path.exists(f) else None
    if not m:
        _c[k] = None
        return None
    pen = RecordingPen(); parse_path(m.group(1), pen)
    parts, cur, last = [], [], None
    for op, a in pen.value:
        if op == "moveTo":
            cur, last = [a[0]], a[0]
        elif op == "lineTo":
            cur.append(a[0]); last = a[0]
        elif op in ("curveTo", "qCurveTo"):
            for t in np.linspace(0, 1, 13)[1:]:
                r = [np.array(z, float) for z in (last, *a)]
                while len(r) > 1:
                    r = [r[i] * (1 - t) + r[i + 1] * t for i in range(len(r) - 1)]
                cur.append(tuple(r[0]))
            last = a[-1]
        else:
            parts.append(np.array(cur)); cur = []
    alle = np.concatenate(parts); lo, hi = alle.min(0), alle.max(0); z = LS / 250
    im = np.zeros((int((hi[1] - lo[1]) * z) + 3, int((hi[0] - lo[0]) * z) + 3), np.uint8)
    cv2.fillPoly(im, [np.round(np.stack([(c[:, 0] - lo[0]) * z + 1, (hi[1] - c[:, 1]) * z + 1], 1) * 16).astype(np.int32) for c in parts], 255, cv2.LINE_AA, 4)
    _c[k] = im
    return im


def smufl(code, uni=None):
    """alle Ausführungen eines SMuFL-Zeichens in richtiger Größe; [uni] = dasselbe Zeichen im Unicode-Block (Noto Music)"""
    out = [zeichen(BRAVURA, chr(int(code, 16)), LS * 4)] + [umriss(s, code) for s in VEROVIO]
    out = [o for o in out if o is not None]
    if uni and NOTO and out:
        g = zeichen(NOTO, uni, LS * 4)
        if g is not None:  # auf die Größe des Bravura-Zeichens bringen
            z = out[0].shape[0] / g.shape[0]
            out.append(cv2.resize(g, None, fx=z, fy=z, interpolation=cv2.INTER_AREA))
    return out


def wort(text, hoch, schriften=None):
    """Wort in mehreren Schriften, Versalhöhe [hoch] Linienabstände"""
    out = []
    for p in schriften or KURSIV:
        e = zeichen(p, "E", 100)
        if e is None:
            continue
        g = zeichen(p, text, max(8, int(100 * hoch * LS / e.shape[0])))
        if g is not None:
            out.append(g)
    return out


FREI = {
    "ped": lambda: smufl("E650", "\U0001D1AE") * 4 + wort("Ped.", 1.5) + wort("ped.", 1.4)[:4] + wort("Ped", 1.5)[:4],
    "stern": lambda: smufl("E655", "\U0001D1AF") * 2 + wort("*", 2.2, TEXT)[:6],
    "kreis": lambda: wort("O", 1.3)[:8] + wort("0", 1.3)[:8] + wort("Ø", 1.3)[:3],   # alte Drucke: O = Pedal lösen; zählt nur neben „Ped.“
    "sost": lambda: smufl("E659") * 2 + wort("Sost.", 1.4)[:5],
    "segno": lambda: smufl("E047", "\U0001D10B"),
    "coda": lambda: smufl("E048", "\U0001D10C") + smufl("E049"),
    "doppelschlag": lambda: smufl("E567", "\U0001D197"),
    "doppelschlag_um": lambda: smufl("E568", "\U0001D198"),
    "doppelschlag_strich": lambda: smufl("E569"),
    "prall": lambda: smufl("E56C"),
    "mordent": lambda: smufl("E56D"),
    "prall_lang": lambda: smufl("E56E"),
    "triller": lambda: smufl("E566", "\U0001D196") * 2 + wort("tr", 1.7)[:6],
    "zaesur": lambda: smufl("E4D1") + smufl("E4D3") + smufl("E4D2") + smufl("E4D4"),
    "fermate": lambda: smufl("E4C0", "\U0001D110") + smufl("E4C1"),
    "fermate_kurz": lambda: smufl("E4C4") + smufl("E4C5"),
    "fermate_lang": lambda: smufl("E4C6") + smufl("E4C7"),
    "acht": lambda: smufl("E510") * 2 + smufl("E511") + smufl("E51C") + smufl("E512") + smufl("E513") + wort("8va", 1.4)[:6] + wort("8", 1.5) + wort("8vb", 1.4)[:6] + wort("8va bassa", 1.3)[:4],
    "fuenfzehn": lambda: smufl("E514") * 2 + smufl("E515") + smufl("E51D") + wort("15ma", 1.4)[:6] + wort("15", 1.5) + wort("15mb", 1.4)[:6],
}
for _z in "5679":   # Zahl über einer Quintole, Septole …; Fingersätze sehen genauso aus, das entscheidet der Takt
    FREI["zahl" + _z] = lambda z=_z: smufl("E88" + z) * 3 + wort(z, 1.4) + wort(z, 1.4, [f for f in KURSIV if "b" in os.path.basename(f).lower()])
FREI["kreuz"] = lambda: smufl("E262", "\u266f")
FREI["be"] = lambda: smufl("E260", "\u266d")
FREI["aufloes"] = lambda: smufl("E261", "\u266e")
def _bereiche(*paare):
    from fontTools.ttLib import TTFont
    da = TTFont(BRAVURA).getBestCmap()
    out = []
    for a, b in paare:
        for c in range(a, b + 1):
            g = zeichen(BRAVURA, chr(c), LS * 4) if c in da else None
            if g is not None and 1.2 * LS <= max(g.shape) <= 9 * LS and min(g.shape) >= 0.7 * LS:
                out.append(g)
    return out


# Netz „fremd“ (Sicherheitsnetz, vomblatt_rest): alles Seltene, das die App nicht kennt – Schlagzeug-Bilder, Griffbilder, Harfenpedal, Akkordeon, Elektronik, Pfeile …
FREMD = {"fremd": lambda: _bereiche((0xE120, 0xE13F), (0xE590, 0xE5B1), (0xE5D0, 0xE5EF), (0xE640, 0xE65F), (0xE670, 0xE69F), (0xE6A0, 0xE82F), (0xE850, 0xE87F), (0xE890, 0xE8CF), (0xEB10, 0xEB8F))}


def bogen(rng):
    """Bindebogen, Haltebogen oder ein Stück davon: außen spitz, in der Mitte dick; manchmal hängt ein Akzent oder Kopf daran"""
    a = np.zeros((LS * 6, LS * 14), np.uint8); b = LS * rng.uniform(1.5, 12); h = LS * rng.uniform(0.3, 2.2); d = LS * rng.uniform(0.12, 0.32); s = LS * rng.uniform(-1.5, 1.5)
    x = np.linspace(0, 1, 40); m = 4 * x * (1 - x) * rng.uniform(0.7, 1.3)
    o = np.stack([LS + x * b, LS * 3 + s * (x - 0.5) - m * h - m * d / 2 - 1.5], 1); u = np.stack([LS + x * b, LS * 3 + s * (x - 0.5) - m * h + m * d / 2 + 1.5], 1)
    cv2.fillPoly(a, [np.round(np.concatenate([o, u[::-1]])).astype(np.int32)], 255, cv2.LINE_AA)
    if rng.random() < 0.5:
        a = a[::-1].copy()
    if rng.random() < 0.35:
        g = rng.choice(smufl("E4A0") + smufl("E4A2") + smufl("E4AC") + smufl("E0A4")); y0 = rng.randint(LS, LS * 4); x0 = rng.randint(LS, max(LS + 1, int(b)))
        t = a[y0:y0 + g.shape[0], x0:x0 + g.shape[1]]; np.maximum(t, g[:t.shape[0], :t.shape[1]], out=t)
    y, x = np.nonzero(a); a = a[y.min():y.max() + 1, x.min():x.max() + 1]
    if rng.random() < 0.3 and a.shape[1] > 2 * LS:
        k = int(a.shape[1] * rng.uniform(0.35, 0.65)); a = a[:, :k] if rng.random() < 0.5 else a[:, k:]
    return a if a.max() > 0 else smufl("E4A0")[0]


def fremd(rng, klasse, formen):
    """seltenes Zeichen oder etwas Bekanntes, darunter alle Zeichen der übrigen Netze"""
    if "bekannt" not in _c:
        _c["bekannt"] = [g for f in (FREI, STRICH) for fn in f.values() for g in fn()]
    q = rng.random()
    return frei(rng, klasse, formen, None if q > 0.4 else bogen(rng) if q < 0.22 else rng.choice(_c["bekannt"]))


STRICH = {   # Spielzeichen der Streicher und Bläser, dicht über der Note
    "abstrich": lambda: smufl("E610"),
    "aufstrich": lambda: smufl("E612"),
    "flageolett": lambda: smufl("E614"),
    "gestopft": lambda: smufl("E5E5"),
    "knall": lambda: smufl("E631"),
}
_neben = None


def noten(rng):
    """Stück aus dem Notensatz: Köpfe mit Hilfslinien und Hals, Akkordstapel, Balken zwischen Hälsen, Taktstriche, Bogenstücke"""
    a = np.zeros((LS * 7, LS * 8), np.uint8); d = max(3, int(LS * rng.uniform(0.1, 0.2))); x, y = LS * 2, LS * 3
    q = rng.random()
    if q < 0.6:
        kopf = rng.choice(smufl("E0A4") * 3 + smufl("E0A3") + smufl("E0A2")); h, w = kopf.shape
        for i in range(rng.choice([1, 1, 1, 2, 3])):
            yy = y + i * LS * rng.choice([1, 1, 2]) if i else y
            if yy + h < a.shape[0]:
                a[yy:yy + h, x:x + w] = np.maximum(a[yy:yy + h, x:x + w], kopf)
                if rng.random() < 0.6:
                    ly = yy + h // 2 + (rng.choice([-1, 0, 1]) * LS // 2)
                    cv2.line(a, (x - int(0.4 * LS), ly), (x + w + int(0.4 * LS), ly), 255, d)
        if rng.random() < 0.6:
            up = rng.random() < 0.5
            cv2.line(a, (x + w - 2 if up else x + 2, y + h // 2), (x + w - 2 if up else x + 2, 0 if up else a.shape[0] - 1), 255, d)
    elif q < 0.85:   # Balken zwischen zwei oder drei Hälsen
        b = int(LS * rng.uniform(1.0, 2.6)); s = int(LS * rng.uniform(-0.5, 0.5)); t = int(LS * 0.5); off = int(LS * rng.uniform(0.4, 2.0)) * rng.choice([-1, 1])
        for k in range(rng.choice([1, 1, 2])):
            yy = y + k * int(LS * 0.75)
            cv2.fillPoly(a, [np.array([[x, yy], [x + b, yy + s], [x + b, yy + s + t], [x, yy + t]])], 255)
        for xx, yy in ((x, y), (x + b, y + s)) + (((x + b // 2, y + s // 2),) if rng.random() < 0.4 else ()):
            if rng.random() < 0.85:
                cv2.line(a, (xx, yy), (xx, yy + off), 255, d)
        if rng.random() < 0.3:
            a[y:y + LS] = 0 if rng.random() < 0.5 else a[y:y + LS]
    else:            # Taktstriche, dünn und dick
        h = int(LS * rng.uniform(1.0, 4)); xx = x
        for w in rng.choice([[0.15], [0.15, 0.15], [0.15, 0.5], [0.5, 0.15]]):
            cv2.rectangle(a, (xx, y), (xx + int(w * LS), y + h), 255, -1); xx += int((w + rng.uniform(0.3, 0.5)) * LS)
    yy, xx = np.nonzero(a)
    if len(xx) < 20 or yy.max() - yy.min() < 5 or xx.max() - xx.min() < 3:
        return smufl("E0A4")[0]
    a = a[yy.min():yy.max() + 1, xx.min():xx.max() + 1]
    if rng.random() < 0.3 and a.shape[1] > LS and a.shape[0] > LS:   # Ausschnitt mittendrin
        c = a[rng.randint(0, a.shape[0] // 3):, rng.randint(0, a.shape[1] // 3):]
        if c.max() > 0:
            a = c
    return a


def nichts(rng):
    """Alles, was sonst gedruckt neben Noten steht: Dynamik, Fingersätze, Artikulation, Köpfe, Pausen, Buchstaben, Wortteile, Zahlen"""
    global _neben
    if _neben is None:
        codes = ("E520 E521 E522 E523 E524 E525 E52B E52C E52D E52F E530 E531 E539 E53E E53F E4A0 E4A2 E4A4 E4A6 E4A8 E4AC E4CE E0A2 E0A3 E0A4 E0A9 E4E3 E4E4 E4E5 E4E6 E4E7 E4E8 E263 E264 "
                 "E240 E241 E242 E050 E062 E080 E081 E082 E083 E084 E085 E086 E087 E088 E089 E08A E08B E4B4 E630 E610 E612 E614 E1D3 E1D5 E1D7 E1D9 E880 E881 E882 E883 E884 E500 E566 EAA4 E0F5 E0F6").split()
        if _c.get("dyn"):
            codes = [c for c in codes if not "E520" <= c <= "E53F"]
        if _c.get("pause"):
            codes = [c for c in codes if not "E4E3" <= c <= "E4E8"]
        _neben = [x for c in codes if c != "E566" and not (_c.get("strich") and c in ("E610", "E612", "E614", "E630")) for x in smufl(c)]
        for i in range(0xED10, 0xED16):
            g = zeichen(BRAVURA, chr(i), LS * 4)
            if g is not None:
                _neben += [g] * 4
    q = rng.random()
    if q < 0.22:
        return noten(rng)
    if q < 0.55:
        return rng.choice(_neben)
    if q < 0.93:
        abc = "ABCDEFGHIJKLMNPQRSTUVWXYZabcdefghijklmnopqrstuvwxyzäöüß1234123412341234.,:;!?()/&%-+"
        n = rng.choice([1, 1, 1, 2, 2, 3, 3, 4, 5, 7])
        t = "".join(rng.choice(abc) for _ in range(n)) if rng.random() < 0.6 else rng.choice(
            "cresc. dim. rit. sim. Fed. Pod. Led. Ted. Red. Feel Pad Pete Pet. Per Pec. con senza and the love me you ist und der die da la le Demo Track Track 51 38 Gm7 Am C G Dm F7 Bb rall. dolce leg. accel. mf Fine D.C. D.S. To Verse Rock 100 bpm R. L. Hand l.H. r.H. m.d. m.s. arco pizz. div. solo tutti".split())
        if _c.get("strich") and t in "VvUuOo+nu":
            t = "3"   # sehen genauso aus wie die Zeichen selbst
        g = zeichen(rng.choice(TEXT), t, int(LS * rng.uniform(1.0, 3.2)))
        return g if g is not None else rng.choice(_neben)
    # Linien, Bögen, Kringel, Flecken
    a = np.zeros((LS * 5, LS * 7), np.uint8); d = max(2, int(LS * rng.uniform(0.08, 0.3)))
    for _ in range(rng.choice([1, 1, 2, 3])):
        p = [rng.randint(5, LS * 7 - 5), rng.randint(5, LS * 5 - 5)]
        if rng.random() < 0.5:
            cv2.ellipse(a, p, (rng.randint(8, LS * 3), rng.randint(8, LS * 2)), rng.uniform(0, 180), rng.uniform(0, 180), rng.uniform(180, 360), 255, d, cv2.LINE_AA)
        else:
            cv2.line(a, p, (rng.randint(0, LS * 7), rng.randint(0, LS * 5)), 255, d, cv2.LINE_AA)
    y, x = np.nonzero(a)
    return a[y.min():y.max() + 1, x.min():x.max() + 1] if len(x) and y.max() > y.min() and x.max() > x.min() else rng.choice(_neben)


def verformen(rng, g, z):
    """Druckvarianten: Größe, Breite, Neigung, Strichstärke"""
    fx, fy = z * rng.uniform(0.86, 1.16), z * rng.uniform(0.92, 1.08)
    sh = rng.gauss(0, 0.07)
    h, w = g.shape; pad = 12
    M = np.array([[fx, -sh * fy, pad + max(0, sh * fy * h)], [0, fy, pad]], np.float32)
    o = cv2.warpAffine(g, M, (int(w * fx + abs(sh) * h * fy + 2 * pad), int(h * fy + 2 * pad)), flags=cv2.INTER_AREA)
    k = rng.choice([0, 0, 0, 1, 1, -1, 2])
    if k:
        o = (cv2.dilate if k > 0 else cv2.erode)(o, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * abs(k) + 1,) * 2))
    y, x = np.nonzero(o > 60)
    return o[y.min():y.max() + 1, x.min():x.max() + 1] if len(x) else None


def aufnahme(rng, c, kasten, ls=None, weich=0.0):
    """gesetzte Szene (weiß auf schwarz, LS je Linienabstand) → Foto; liefert Graubild, Kasten, Linienabstand x/y. [weich]: zusätzliche Unschärfe in Linienabständen"""
    ls = ls or rng.choice([7, 8, 9, 10, 11, 12, 13, 15, 17, 20])
    q = rng.uniform(0.55, 1.5) if rng.random() < 0.4 else 1.0  # homrs Arbeitsbild ist oft in der Breite verzerrt
    lsx, lsy = ls * q, float(ls)
    a = rng.gauss(0, 1.8)
    l, t, r, b = kasten
    M = np.vstack([cv2.getRotationMatrix2D(((l + r) / 2, (t + b) / 2), a, 1), [0, 0, 1]])
    M = np.diag([lsx / LS, lsy / LS, 1]) @ M
    M[0, 2] += rng.random(); M[1, 2] += rng.random()
    vor = cv2.GaussianBlur(c.astype(np.float32), (0, 0), sigmaX=0.42 * LS / lsx, sigmaY=0.42 * LS / lsy)
    o = cv2.warpAffine(vor, M[:2], (max(8, int(c.shape[1] * lsx / LS)), max(8, int(c.shape[0] * lsy / LS))), flags=cv2.INTER_LINEAR)
    s = max(rng.choice([0, 0.3, 0.5, 0.8, 1.1]) * ls / 13, weich * ls)
    if s > 0:
        o = cv2.GaussianBlur(o, (0, 0), s)
    o = np.clip(o / 255, 0, 1) ** rng.uniform(0.75, 1.3)
    paper = rng.uniform(150, 250); ink = paper * rng.uniform(0.05, 0.6)
    hh, ww = o.shape; gy, gx = np.mgrid[0:hh, 0:ww]
    nr = np.random.default_rng(rng.getrandbits(32))
    licht = rng.uniform(-0.12, 0.12) * (gx / ww - 0.5) + rng.uniform(-0.12, 0.12) * (gy / hh - 0.5)
    if rng.random() < 0.5:
        licht = licht + cv2.resize(nr.normal(0, rng.uniform(0.01, 0.04), (max(2, hh // 7), max(2, ww // 7))), (ww, hh), interpolation=cv2.INTER_CUBIC)
    y = paper * (1 + licht) - (paper - ink) * o + nr.normal(0, rng.choice([1, 2, 4, 7]), o.shape)
    if rng.random() < 0.5:
        _, e = cv2.imencode(".jpg", np.clip(y, 0, 255).astype(np.uint8), [1, rng.choice([55, 75, 90])]); y = cv2.imdecode(e, 0)
    ecken = (M[:2] @ np.array([[l, r, l, r], [t, t, b, b], [1, 1, 1, 1]], float))
    return np.clip(y, 0, 255).astype(np.uint8), (ecken[0].min(), ecken[1].min(), ecken[0].max(), ecken[1].max()), lsx, lsy


def frei(rng, klasse, formen, leer=None):
    """Zeichen im freien Raum über, unter oder zwischen den Notensystemen, mit Nachbarn"""
    g = (nichts(rng) if leer is None else leer) if klasse == "nichts" else rng.choice(formen[klasse])
    g = verformen(rng, g, rng.uniform(0.72, 1.25))
    if g is None:
        return None
    H, B = g.shape[0] + LS * 6, g.shape[1] + LS * 8
    c = np.zeros((H, B), np.uint8); y0, x0 = LS * 3, LS * 4
    c[y0:y0 + g.shape[0], x0:x0 + g.shape[1]] = g
    if klasse == "nichts" and rng.random() < 0.15:  # nur ein Teil des Zeichens im Kasten
        cut = rng.uniform(0.3, 0.7)
        if rng.random() < 0.5:
            c[:, x0 + int(cut * g.shape[1]):] = 0
        else:
            c[y0 + int(cut * g.shape[0]):] = 0
    for _ in range(rng.choice([0, 0, 1, 1, 2])):  # Nachbarn, die nicht in den Kasten ragen
        n = verformen(rng, nichts(rng), rng.uniform(0.6, 1.0))
        if n is None:
            continue
        gap = int(LS * rng.uniform(0.3, 1.5)); s = rng.randrange(4)
        yy = y0 - gap - n.shape[0] if s == 0 else y0 + g.shape[0] + gap if s == 1 else y0 + rng.randint(-LS, LS)
        xx = x0 - gap - n.shape[1] if s == 2 else x0 + g.shape[1] + gap if s == 3 else x0 + rng.randint(-LS, max(1, g.shape[1]))
        ya, xa = max(0, yy), max(0, xx); yb, xb = min(H, yy + n.shape[0]), min(B, xx + n.shape[1])
        if yb > ya and xb > xa:
            c[ya:yb, xa:xb] = np.maximum(c[ya:yb, xa:xb], n[ya - yy:yb - yy, xa - xx:xb - xx])
    if rng.random() < 0.15:  # Linie dicht daneben (Notenlinie, Pedallinie)
        yy = y0 + (g.shape[0] + int(LS * rng.uniform(0.15, 0.8)) if rng.random() < 0.5 else -int(LS * rng.uniform(0.15, 0.8)))
        c[yy:yy + 5] = 255
    if klasse == "nichts" and rng.random() < 0.15:  # Abzeichen, getönter Kasten hinter dem Text
        f = np.zeros_like(c); m = int(LS * rng.uniform(0.2, 1.2))
        if rng.random() < 0.5:
            cv2.circle(f, (x0 + g.shape[1] // 2, y0 + g.shape[0] // 2), max(g.shape) // 2 + m, int(rng.uniform(40, 130)), -1, cv2.LINE_AA)
        else:
            cv2.rectangle(f, (x0 - m, y0 - m), (x0 + g.shape[1] + m, y0 + g.shape[0] + m), int(rng.uniform(40, 130)), -1)
        c = np.maximum(c, f)
    y, k, lsx, lsy = aufnahme(rng, c, (x0, y0, x0 + g.shape[1], y0 + g.shape[0]))
    j = lambda: rng.gauss(0, 0.1)
    p = patch(y, k[0] + j() * lsx, k[1] + j() * lsy, k[2] + j() * lsx, k[3] + j() * lsy, lsx, lsy)
    return p


def setzen(c, g, x, y):
    """[g] mit der Mitte auf x, y in die Szene [c] zeichnen"""
    h, w = g.shape; xx, yy = int(x - w / 2), int(y - h / 2)
    ya, xa, yb, xb = max(0, yy), max(0, xx), min(c.shape[0], yy + h), min(c.shape[1], xx + w)
    if yb > ya and xb > xa:
        c[ya:yb, xa:xb] = np.maximum(c[ya:yb, xa:xb], g[ya - yy:yb - yy, xa - xx:xb - xx])


def linien(rng, c, y):
    d = max(2, int(LS * rng.uniform(0.06, 0.16)))
    for k in range(5):
        cv2.line(c, (0, int(y + (k - 2) * LS)), (c.shape[1], int(y + (k - 2) * LS)), 255, d)
    return d


# Ankerpunkt (Höhe des Tons) im Zeichen, als Anteil von oben
VORZEICHEN = {"kreuz": ("E262", 0.5), "be": ("E260", 0.72), "aufloes": ("E261", 0.5), "doppelkreuz": ("E263", 0.5), "doppelbe": ("E264", 0.72)}
# dazu die vier gebräuchlichen Vierteltonzeichen (Stein-Zimmermann): eigenes Netz, damit gewöhnliche Vorzeichen bleiben, wie sie sind
VIERTEL = {**VORZEICHEN, "viertelkreuz": ("E282", 0.5), "viertelbe": ("E280", 0.72), "dreikreuz": ("E283", 0.5), "dreibe": ("E281", 0.72)}


def ziffer(rng):
    """Fingersatz-Ziffer aus Noten- oder Textschrift, 1,1 bis 1,7 Linienabstände hoch"""
    if rng.random() < 0.4:
        z = smufl("ED1" + str(rng.randint(0, 5)))
        if z:
            return rng.choice(z)
    g = None
    while g is None:
        g = zeichen(rng.choice(TEXT), str(rng.randint(1, 5)), int(LS * rng.uniform(1.5, 2.3)))
    return g


def vorzeichen(rng, klasse, formen):
    """Vorzeichen links von einem Notenkopf, auf irgendeiner Höhe im Notensystem"""
    B, H = LS * 12, LS * 14; c = np.zeros((H, B), np.uint8); cx, cy = B // 2, H // 2
    pos = rng.randint(-8, 8)   # Tonhöhe in halben Linienabständen über der Mittellinie
    my = cy + pos * LS / 2; d = linien(rng, c, my)
    kopf = lambda: verformen(rng, rng.choice(smufl("E0A4") * 3 + smufl("E0A3") + smufl("E0A2")), rng.uniform(0.9, 1.05))
    z = lambda k: verformen(rng, rng.choice(formen[k] if k in formen else [k]), rng.uniform(0.85, 1.08))
    def stelle(k, x, y):
        g = z(k)
        if g is not None:
            setzen(c, g, x, y + (0.5 - VIERTEL[k][1]) * g.shape[0])
        return g
    dx = rng.uniform(1.15, 2.0) * LS   # Abstand zur Kopfmitte
    if klasse == "nichts":
        q = rng.random()
        if rng.random() < 0.55:   # was sonst links von einem Kopf auf Tonhöhe steht: voriger Kopf, Haltebogen, Taktstrich, Taktart, Hals und Balken
            q = 1
            r = rng.random() * 1.45; x, y = cx + rng.gauss(0, 0.45) * LS, cy + rng.choice([0, 0, 0, 0, -0.5, 0.5, 1, -1]) * LS
            if r < 0.45:
                for k in [0] + rng.sample([-4, -3, -2, 2, 3, 4], rng.choice([0, 0, 1, 2])):
                    g = kopf()
                    if g is not None:
                        setzen(c, g, x, y + k * LS / 2)
                up = rng.random() < 0.5; sx, ey = int(x + (0.55 if up else -0.55) * LS), int(y + (-3.4 if up else 3.4) * LS)
                if rng.random() < 0.8:
                    cv2.line(c, (sx, int(y)), (sx, ey), 255, max(2, int(0.12 * LS)))
                if rng.random() < 0.3:   # Akzent, Tenuto, Punkt an diesem Kopf
                    g = rng.choice(smufl(rng.choice(["E4A0", "E4A4", "E4A2"])) or _neben)
                    setzen(c, g, x, y - rng.uniform(0.9, 1.3) * LS)
                if rng.random() < 0.5:
                    for b in range(rng.choice([1, 2, 3])):
                        yy = ey + (b if up else -b) * int(0.75 * LS); n = rng.uniform(-0.3, 0.3)
                        cv2.line(c, (sx, yy), (sx + int(rng.choice([-1, 1]) * 5 * LS), int(yy + n * 5 * LS)), 255, max(3, int(0.45 * LS)))
            elif r < 0.65:
                for k in range(rng.choice([1, 1, 2, 3])):
                    s = rng.choice([-1, 1])
                    cv2.ellipse(c, (int(x - rng.uniform(0, 1.5) * LS), int(y + (k * 2 + rng.uniform(-0.6, 0.6)) * LS / 2 - s * 0.5 * LS)), (int(rng.uniform(1.2, 3.2) * LS), int(rng.uniform(0.4, 0.9) * LS)),
                                rng.gauss(0, 5), 10 if s > 0 else 190, 170 if s > 0 else 350, 255, max(2, int(rng.uniform(0.1, 0.24) * LS)), cv2.LINE_AA)
            elif r < 0.82:
                cv2.line(c, (int(x), int(my - 2 * LS)), (int(x), int(my + 2 * LS)), 255, max(2, int(rng.choice([0.13, 0.18, 0.5]) * LS)))
                if rng.random() < 0.3:
                    cv2.line(c, (int(x - 0.6 * LS), int(my - 2 * LS)), (int(x - 0.6 * LS), int(my + 2 * LS)), 255, max(2, int(0.14 * LS)))
                    for k in (-0.5, 0.5):
                        cv2.circle(c, (int(x + rng.choice([-1.2, 0.6]) * LS), int(my + k * LS)), int(0.2 * LS), 255, -1, cv2.LINE_AA)
            elif r > 1.2:   # Fingersatz links neben dem Kopf
                g = verformen(rng, ziffer(rng), rng.uniform(0.85, 1.1))
                if g is not None:
                    setzen(c, g, cx + rng.gauss(0, 0.25) * LS, cy + rng.gauss(0, 0.25) * LS)
            elif r > 1.0:   # Akkorde mit Haltebögen: Bögen nach oben und unten zwischen zwei Köpfen
                w = rng.uniform(1.0, 2.2) * LS; x = cx + dx - rng.uniform(0.9, 1.2) * LS - w
                for k in rng.sample([-6, -4, -2, 0, 2, 4], rng.choice([2, 3])) + [0]:
                    s = rng.choice([-1, 1]); yy = cy + (k / 2 + s * rng.uniform(0.1, 0.5)) * LS
                    cv2.ellipse(c, (int(x), int(yy - s * 0.3 * LS)), (int(w), int(rng.uniform(0.35, 0.75) * LS)), rng.gauss(0, 4), 10 if s > 0 else 190, 170 if s > 0 else 350, 255,
                                max(2, int(rng.uniform(0.1, 0.24) * LS)), cv2.LINE_AA)
                    g = kopf()
                    if g is not None:
                        setzen(c, g, x - w - rng.uniform(0.6, 1.0) * LS, cy + k * LS / 2)
            else:
                g = [verformen(rng, rng.choice(smufl("E08" + str(rng.randint(2, 9))) or _neben), 1.0) for _ in range(2)]
                for k, h in zip((-1, 1), g):
                    if h is not None:
                        setzen(c, h, x, my + k * LS)
        elif q < 0.3:   # Vorzeichen eines anderen Tons
            stelle(rng.choice(list(VORZEICHEN)), cx + rng.uniform(-0.4, 0.4) * LS, cy + rng.choice([-1, 1]) * rng.uniform(0.9, 3) * LS)
        elif q < 0.45:  # Vorzeichen seitlich versetzt
            stelle(rng.choice(list(VORZEICHEN)), cx + rng.choice([-1, 1]) * rng.uniform(1.1, 2) * LS, cy)
        elif q < 0.75:
            g = verformen(rng, nichts(rng), rng.uniform(0.7, 1.0))
            if g is not None:
                setzen(c, g, cx + rng.uniform(-0.6, 0.6) * LS, cy + rng.uniform(-0.8, 0.8) * LS)
    else:
        stelle(klasse, cx, cy)
    if rng.random() < 0.95:   # die Note selbst, Hals, Hilfslinien, Akkordtöne mit eigenen Vorzeichen
        nx = cx + dx + (0.35 * LS if klasse in ("doppelbe", "dreibe") else 0)
        for k in [0] + rng.sample([-7, -6, -5, -4, -3, 3, 4, 5, 6, 7], rng.choice([0, 0, 0, 1, 2])):
            g = kopf(); y = cy + k * LS / 2
            if g is not None:
                setzen(c, g, nx, y)
            if k and rng.random() < 0.4:
                stelle(rng.choice(["kreuz", "be", "aufloes"]), cx + rng.uniform(-0.9, 0.3) * LS, y)
            for i in range(3, 9):
                for s in (-1, 1):
                    ly = my + s * i * LS
                    if (s > 0 and ly <= y + 0.3 * LS) or (s < 0 and ly >= y - 0.3 * LS):
                        cv2.line(c, (int(nx - 0.95 * LS), int(ly)), (int(nx + 0.95 * LS), int(ly)), 255, d)
        up = rng.random() < 0.5; sx = int(nx + (0.55 if up else -0.55) * LS)
        cv2.line(c, (sx, cy), (sx, int(cy + (-3.4 if up else 3.4) * LS)), 255, max(2, int(0.12 * LS)))
    if rng.random() < 0.3:    # Note oder Taktstrich davor
        px = cx - rng.uniform(1.5, 3) * LS
        if rng.random() < 0.4:
            cv2.line(c, (int(px), int(my - 2 * LS)), (int(px), int(my + 2 * LS)), 255, max(2, int(0.16 * LS)))
        else:
            g = kopf()
            if g is not None:
                setzen(c, g, px - 0.4 * LS, cy + rng.randint(-5, 5) * LS / 2)
    y, k, lsx, lsy = aufnahme(rng, c, (cx, cy, cx, cy))
    return vor_patch(y, k[0] + rng.gauss(0, 0.13) * lsx, k[1] + rng.gauss(0, 0.08) * lsy, lsx, lsy)


LINIEN = {
    "faulenzer": lambda: smufl("E500"),
    "faulenzer2": lambda: smufl("E501"),
    "c": lambda: smufl("E08A", "\U0001D134"),
    "allabreve": lambda: smufl("E08B", "\U0001D135"),
}
_inlinien = None


def im_system(rng, klasse, formen):
    """Zeichen mitten in den Notenlinien: Faulenzer, C, alla breve; sonst Noten, Pausen, Schlüssel, Taktarten, leerer Takt"""
    global _inlinien
    if _inlinien is None:
        _inlinien = [x for k in "E4E3 E4E4 E4E5 E4E5 E4E6 E4E6 E4E7 E4E8 E4E3 E4E4 E050 E062 E05C E0A4 E0A4 E0A3 E0A2 E262 E260 E261 E263 E1D5 E1D7 E1D6 E1D8 E1D3 E504 E4EE".split() for x in smufl(k)]
    B, H = LS * 14, LS * 12; c = np.zeros((H, B), np.uint8); cx, cy = B // 2, H // 2
    linien(rng, c, cy)
    if klasse == "nichts":
        q = rng.random()
        if q < 0.3:
            for k in (-1, 1):
                n = smufl("E08" + str(rng.randint(1, 9)))
                if n:
                    setzen(c, verformen(rng, rng.choice(n), 1.0), cx, cy + k * LS)
        elif q < 0.9:
            for i in range(rng.choice([1, 1, 2, 3])):
                g = verformen(rng, rng.choice(_inlinien) if rng.random() < 0.85 else noten(rng), rng.uniform(0.9, 1.05))
                if g is not None:
                    setzen(c, g, cx + i * rng.uniform(1.2, 3) * LS * rng.choice([-1, 1]), cy + rng.randint(-4, 4) * LS / 2)
    else:
        setzen(c, verformen(rng, rng.choice(formen[klasse]), rng.uniform(0.9, 1.08)), cx, cy)
    for s in (-1, 1):   # Nachbarn: Taktstrich, Noten, Schlüssel
        x = cx + s * rng.uniform(1.9, 6) * LS
        if rng.random() < 0.5:
            cv2.line(c, (int(x), cy - 2 * LS), (int(x), cy + 2 * LS), 255, max(2, int(0.16 * LS)))
        elif rng.random() < 0.6:
            g = verformen(rng, rng.choice(_inlinien), 1.0)
            if g is not None:
                setzen(c, g, x + s * g.shape[1] / 2, cy + rng.randint(-4, 4) * LS / 2)
    if rng.random() < 0.2:
        g = verformen(rng, nichts(rng), 0.8)
        if g is not None:
            setzen(c, g, cx + rng.uniform(-2, 2) * LS, cy + rng.choice([-1, 1]) * (2.6 * LS + g.shape[0] / 2))
    y, k, lsx, lsy = aufnahme(rng, c, (cx, cy, cx, cy))
    return linien_patch(y, k[0] + rng.gauss(0, 0.3) * lsx, k[1] + rng.gauss(0, 0.1) * lsy, lsx, lsy)


def ohne_linien(rng, c, y):
    """Notenlinien über die Szene ziehen und wieder herausnehmen, wo sie frei liegen: Die Zeichen behalten kleine Kerben"""
    r = int(LS * rng.uniform(0.09, 0.17))
    for k in range(-2, 3):
        yy = int(y + k * LS)
        if r < yy < c.shape[0] - r - 1:
            dicht = (c[yy - r] > 90) | (c[yy + r] > 90) if rng.random() < 0.8 else (c[yy - r] > 90) & (c[yy + r] > 90)
            c[yy - r + 1:yy + r, ~dicht] = 0


def handpause(rng, n):
    """Achtel-, Sechzehntelpause … wie mit der Feder gezeichnet: Punkte links, schräger Strich rechts"""
    H, B = int(LS * (1.9 + 0.75 * (n - 1) + 1)), int(LS * 2.2); a = np.zeros((H, B), np.uint8)
    oben, unten = int(0.4 * LS), H - int(0.4 * LS); xo = B - int(0.45 * LS); xu = xo - int(LS * rng.uniform(0.05, 0.75)); d = max(3, int(LS * rng.uniform(0.09, 0.2)))
    cv2.line(a, (xo, oben), (xu, unten), 255, d, cv2.LINE_AA)
    r = LS * rng.uniform(0.17, 0.28)
    for i in range(n):
        y = oben + r + LS * (0.05 + i * rng.uniform(0.75, 1.02)); xs = xo + (xu - xo) * (y - oben) / (unten - oben); x = xs - LS * rng.uniform(0.62, 0.95)
        cv2.circle(a, (int(x), int(y)), int(r), 255, -1, cv2.LINE_AA)
        cv2.ellipse(a, (int((x + xs) / 2), int(y)), (int((xs - x) / 2) + 1, max(2, int(LS * rng.uniform(0.08, 0.3)))), 0, 0, 180, 255, d, cv2.LINE_AA)
    y, x = np.nonzero(a)
    return a[y.min():y.max() + 1, x.min():x.max() + 1]


PAUSEN = {
    "ganz": lambda: smufl("E4E3") + smufl("E4E4"),
    "p4": lambda: smufl("E4E5", "\U0001D13D"),
    "p8": lambda: smufl("E4E6", "\U0001D13E") + ["hand1"] * 6,
    "p16": lambda: smufl("E4E7", "\U0001D13F") + ["hand2"] * 6,
    "p32": lambda: smufl("E4E8") + ["hand3"] * 5,
    "p64": lambda: smufl("E4E9"),
}
_keine = None


def pause(rng, klasse, formen):
    global _keine
    if _keine is None:
        _keine = [x for k in "E240 E240 E241 E241 E242 E243 E244 E245 E220 E221 E222 E262 E261 E260 E522 E520 EAA4 E4A0 E4AC E1E7 E0A4 E050 E062".split() for x in smufl(k)]
    g = rng.choice(formen[klasse]) if klasse != "nichts" else rng.choice(_keine) if rng.random() < 0.5 else nichts(rng)
    if isinstance(g, str):
        g = handpause(rng, int(g[-1]))
    if klasse == "nichts" and rng.random() < 0.3 and min(g.shape) > 12:   # Bruchstück
        k = rng.uniform(0.3, 0.7); g = g[:, :int(k * g.shape[1])] if rng.random() < 0.5 else g[int(k * g.shape[0]):]
    g = verformen(rng, g, rng.uniform(0.85, 1.12))
    if g is None:
        return None
    c = np.zeros((g.shape[0] + LS * 4, g.shape[1] + LS * 4), np.uint8); y0 = x0 = LS * 2; c[y0:y0 + g.shape[0], x0:x0 + g.shape[1]] = g
    if rng.random() < 0.75 and klasse != "ganz":
        ohne_linien(rng, c, y0 + g.shape[0] / 2 + rng.uniform(-2, 2) * LS)
    y, k, lsx, lsy = aufnahme(rng, c, (x0, y0, x0 + g.shape[1], y0 + g.shape[0])); j = lambda: rng.gauss(0, 0.08)
    return patch(y, k[0] + j() * lsx, k[1] + j() * lsy, k[2] + j() * lsx, k[3] + j() * lsy, lsx, lsy, **PAUSE)


def buchstaben(rng, t):
    """„ppp“, „mf“ aus einzelnen Buchstaben einer Noten- oder fetten Kursivschrift, eng gesetzt, auch ineinander"""
    SM = {"p": "E520", "m": "E521", "f": "E522", "r": "E523", "s": "E524", "z": "E525"}
    i = rng.randrange(5); fett = [p for p in KURSIV if re.search("bi|ITC|CENSCBKI|timesi", os.path.basename(p))]; p = rng.choice(fett or KURSIV)
    text = rng.random() < 0.4; teile = []
    for z in t:
        g = zeichen(p, z, int(LS * 3.1)) if text else (lambda s: s[min(i, len(s) - 1)])(smufl(SM[z]))
        teile.append(g)
    if any(g is None for g in teile):
        return None
    # Grundlinie: p ragt nach unten, f bei Notenschriften auch
    tief = {"p": 0.33, "f": 0.26 if not text else 0.24}
    eng = rng.uniform(-0.42, 0.05) if t.strip("f") == "" else rng.uniform(-0.15, 0.2)
    B = sum(g.shape[1] for g in teile) + LS * 4; H = max(g.shape[0] for g in teile) * 2 + LS; a = np.zeros((H, B), np.uint8); x = LS; grund = H // 2 + LS // 2
    for z, g in zip(t, teile):
        yb = int(grund + tief.get(z, 0) * g.shape[0]); o = a[yb - g.shape[0]:yb, x:x + g.shape[1]]
        np.maximum(o, g[-o.shape[0]:], out=o); x += max(4, int(g.shape[1] + eng * LS))
    y, xx = np.nonzero(a)
    return a[y.min():y.max() + 1, xx.min():xx.max() + 1]


DYNAMIK = {t: (lambda c=c: smufl(c) if c else []) for t, c in (("pppp", "E529"), ("ppp", "E52A"), ("pp", "E52B"), ("p", "E520"), ("mp", "E52C"), ("mf", "E52D"), ("f", "E522"), ("ff", "E52F"),
           ("fff", "E530"), ("ffff", "E531"), ("sf", "E536"), ("sfz", "E539"), ("sffz", "E53B"), ("fp", "E534"), ("fz", "E535"))}


def federbuchstaben(rng, t):
    """Dieselben Zeichen, wie Notenzeichner sie mit Feder und Schablone schreiben: gleich dicker, schräger Strich, das f mit Fußstrich, eng ineinander"""
    d = max(3, int(LS * rng.uniform(0.12, 0.27))); neig = rng.uniform(0.12, 0.42); h = LS * rng.uniform(1.6, 2.4); xh = h * rng.uniform(0.58, 0.72)
    a = np.zeros((int(h * 2.2), int(LS * 14)), np.uint8); grund = int(h * 1.35); x = LS * 1.5; duenn = max(2, int(d * rng.uniform(0.6, 1.0)))
    L = lambda x0, y0, x1, y1, w=d: cv2.line(a, (int(x0), int(grund - y0)), (int(x1), int(grund - y1)), 255, w, cv2.LINE_AA)
    B = lambda cx, cy, rx, ry, von, bis, w=d: cv2.ellipse(a, (int(cx), int(grund - cy)), (max(1, int(rx)), max(1, int(ry))), 0, von, bis, 255, w, cv2.LINE_AA)
    fuss = rng.random() < 0.7; ab = rng.uniform(0.42, 1.05); tief = rng.uniform(0, 0.3) * h if not fuss else rng.uniform(-0.02, 0.1) * h
    pw = rng.uniform(0.6, 1.0); luft = rng.uniform(0.0, 0.5); ptief = rng.uniform(0.25, 0.45) * h
    for z in t:
        if z == "f":
            r = LS * rng.uniform(0.18, 0.3); xo = x + neig * h
            L(x - neig * tief, -tief, xo - neig * r, h - r); B(xo + r * 0.8, h - r, r, r, 180, 330)
            L(x + neig * xh - LS * 0.28, xh, x + neig * xh + LS * 0.36, xh, duenn)
            if fuss: L(x - neig * tief - LS * 0.3, -tief, x - neig * tief + LS * 0.25, -tief, duenn)
            else: B(x - neig * tief - r * 0.8, -tief, r, r, 0, 140)
            x += LS * ab
        elif z == "p":
            L(x - neig * ptief, -ptief, x + neig * xh, xh)
            if rng.random() < 0.8: L(x - neig * ptief - LS * 0.25, -ptief, x - neig * ptief + LS * 0.28, -ptief, duenn)
            if rng.random() < 0.5: L(x + neig * xh - LS * 0.25, xh * 0.93, x + neig * xh, xh, duenn)
            rx = LS * pw * 0.42; B(x + neig * xh / 2 + rx, xh / 2, rx, xh * 0.48, 0, 360)
            x += LS * (pw + luft)
        elif z == "m":
            b = LS * rng.uniform(0.36, 0.52)
            for i in range(3):
                L(x + i * b, 0, x + i * b + neig * xh * 0.8, xh * 0.8)
                if i: B(x + i * b + neig * xh * 0.8 - b / 2, xh * 0.78, b / 2, xh * 0.22, 180, 360)
            x += 2 * b + LS * rng.uniform(0.35, 0.6)
        elif z == "s":
            r = xh / 4; B(x + r + neig * xh * .7, xh * 0.74, r * 1.2, r, 90, 330); B(x + r + neig * xh * .3, xh * 0.26, r * 1.2, r, -90, 150); x += 2.4 * r + LS * rng.uniform(0.2, 0.4)
        elif z == "z":
            b = LS * 0.6; L(x + neig * xh, xh, x + neig * xh + b, xh, duenn); L(x + neig * xh + b, xh, x, 0, duenn); L(x, 0, x + b, 0, duenn); x += b + LS * 0.2
    y, xx = np.nonzero(a)
    return a[y.min():y.max() + 1, xx.min():xx.max() + 1] if len(y) else None


def dynamik(rng, klasse, formen):
    if klasse == "nichts":
        g = nichts(rng) if rng.random() < 0.8 else zeichen(rng.choice(TEXT), rng.choice("sec cresc. dimin. dim. partout Ped. 8 1/2 Sans 60 MM approx mit pour mp3 fin für per pas ppr eff off tff".split()), int(LS * rng.uniform(1.6, 2.8)))
    else:
        g = federbuchstaben(rng, klasse) if rng.random() < 0.6 else rng.choice(formen[klasse]) if formen[klasse] and rng.random() < 0.4 else buchstaben(rng, klasse)
    if g is None:
        return None
    g = verformen(rng, g, rng.uniform(0.72, 1.15) if klasse != "nichts" else rng.uniform(0.7, 1.2))
    if g is None or g.shape[1] > 12 * LS:
        return None
    # In den dynamischen Zeichen anderer Netze steckt auch „p“ und „f“ als „nichts“; hier sind sie Klassen
    c = np.zeros((g.shape[0] + LS * 4, g.shape[1] + LS * 6), np.uint8); y0, x0 = LS * 2, LS * 3; c[y0:y0 + g.shape[0], x0:x0 + g.shape[1]] = g
    if rng.random() < 0.4:
        ohne_linien(rng, c, y0 + g.shape[0] / 2 + rng.uniform(-3, 3) * LS)
    y, k, lsx, lsy = aufnahme(rng, c, (x0, y0, x0 + g.shape[1], y0 + g.shape[0])); j = lambda: rng.gauss(0, 0.09)
    return patch(y, k[0] + j() * lsx, k[1] + j() * lsy, k[2] + j() * lsx, k[3] + j() * lsy, lsx, lsy, **DYN)


FETT = [p for f in "timesbd.ttf CENSCBK.TTF BOD_B.TTF BOD_BLAR.TTF BOD_CB.TTF BOD_BLAI.TTF ELEPHNT.TTF ROCKB.TTF ROCKEB.TTF georgiab.ttf cambriab.ttf COOPBL.TTF PERTIBD.TTF BERNHC.TTF SCHLBKB.TTF".split() for p in (W + f, U + f) if os.path.exists(p)]


def taktziffern(t):
    """Zahl einer Taktart in Notenschriften und fetten Textschriften alter Drucke, zwei Linienabstände hoch"""
    def reihe(gg):
        h = max(g.shape[0] for g in gg)
        return np.hstack([np.pad(g, (((h - g.shape[0]) // 2, h - g.shape[0] - (h - g.shape[0]) // 2), (0, 2))) for g in gg])
    out = [reihe(gg) for gg in zip(*(smufl("E08" + z) for z in t))] * 2
    for p in FETT:
        g = zeichen(p, t, 100)
        if g is not None:
            z = 2 * LS / g.shape[0]
            out.append(cv2.resize(g, (max(8, int(g.shape[1] * z * (1 if len(t) == 1 else 0.8))), 2 * LS), interpolation=cv2.INTER_AREA))
    return out


TAKTE = "2 3 4 5 6 7 8 9 12 16".split()


def taktart(rng, klasse, formen):
    """Eine Ziffer der Taktart (Zähler oder Nenner) im Notensystem; „nichts“ sind Noten, Schlüssel, Vorzeichen, leere Linien und halb getroffene Ziffern"""
    global _inlinien
    if _inlinien is None:
        _inlinien = [x for k in "E4E3 E4E4 E4E5 E4E6 E4E7 E4E8 E050 E062 E05C E0A4 E0A4 E0A3 E0A2 E262 E260 E261 E263 E264 E1D5 E1D7 E1D6 E1D8 E1D3 E504 E4EE E08A E08B".split() for x in smufl(k)]
    B, H = LS * 14, LS * 12; c = np.zeros((H, B), np.uint8); cx, cy = B // 2, H // 2
    linien(rng, c, cy)
    oben = rng.random() < 0.6; ziel = cy + (-LS if oben else LS); dx = 0.0
    art = rng.random()
    if klasse != "nichts" or art < 0.25:
        i = rng.randrange(99)
        def ziffer(k):   # beide Zahlen aus derselben Schrift
            g = formen[k][i % len(formen[k])]
            return verformen(rng, cv2.resize(g, None, fx=breit, fy=1.0, interpolation=cv2.INTER_AREA), rng.uniform(0.95, 1.04))
        breit = rng.uniform(0.78, 1.15)
        k1 = klasse if klasse != "nichts" else rng.choice(TAKTE)
        k2 = rng.choice(["4", "8", "8", "2", "16"] if oben else TAKTE)
        for k, y in ((k1, ziel), (k2, 2 * cy - ziel)):
            g = ziffer(k)
            if g is not None:
                setzen(c, g, cx, y)
        if klasse == "nichts":
            if rng.random() < 0.5:
                dx = rng.choice([-1, 1]) * rng.uniform(1.0, 2.2)
            else:
                ziel = cy; dx = rng.uniform(-0.6, 0.6)
    elif art < 0.93:
        for i in range(rng.choice([1, 1, 2, 3])):
            g = verformen(rng, rng.choice(_inlinien) if rng.random() < 0.7 else noten(rng), rng.uniform(0.9, 1.05))
            if g is not None:
                setzen(c, g, cx + i * rng.uniform(1.0, 3) * LS * rng.choice([-1, 1]) + rng.uniform(-0.5, 0.5) * LS, cy + rng.randint(-5, 5) * LS / 2)
    for s in (-1, 1):   # Nachbarn: Taktstriche, Vorzeichen, Schlüssel, Noten
        x = cx + s * (rng.uniform(1.0, 1.7) if rng.random() < 0.35 else rng.uniform(1.5, 5)) * LS
        if rng.random() < 0.5:
            for e in range(rng.choice([1, 2])):
                cv2.line(c, (int(x + e * 0.5 * LS), cy - 2 * LS), (int(x + e * 0.5 * LS), cy + 2 * LS), 255, max(2, int(0.16 * LS)))
        elif rng.random() < 0.6:
            g = verformen(rng, rng.choice(_inlinien), 1.0)
            if g is not None:
                setzen(c, g, x + s * g.shape[1] / 2, cy + rng.randint(-4, 4) * LS / 2)
    if rng.random() < 0.2:   # Bogenstück quer durch
        cv2.ellipse(c, (cx + rng.randint(-LS, LS), cy + rng.randint(-2 * LS, 5 * LS)), (LS * 7, LS * 3), rng.uniform(-15, 15), 180, 360, 255, max(2, int(0.13 * LS)), cv2.LINE_AA)
    px, py = cx + dx * LS, ziel
    y, k, lsx, lsy = aufnahme(rng, c, (px, py, px, py))
    return takt_patch(y, k[0] + rng.uniform(-0.3, 0.3) * lsx, k[1] + rng.gauss(0, 0.1) * lsy, lsx, lsy)


def _kreuz_gezeichnet():
    """einfaches × in verschiedenen Größen und Strichstärken (manche Hefte setzen kein Notenzeichen)"""
    out = []
    for b, h, s in ((0.9, 0.9, 0.12), (1.05, 0.95, 0.16), (0.8, 0.85, 0.2), (1.15, 1.0, 0.1)):
        w, u, d = int(b * LS), int(h * LS), max(2, int(s * LS)); a = np.zeros((u + 2 * d, w + 2 * d), np.uint8)
        cv2.line(a, (d, d), (d + w, d + u), 255, d, cv2.LINE_AA); cv2.line(a, (d, d + u), (d + w, d), 255, d, cv2.LINE_AA); out.append(a)
    return out


# Köpfe in Schlagzeugnoten
KOPF = {"voll": lambda: smufl("E0A4"), "hohl": lambda: smufl("E0A3") + smufl("E0A2"), "x": lambda: smufl("E0A9") * 2 + _kreuz_gezeichnet(), "circle-x": lambda: smufl("E0B3"),
        "diamond": lambda: smufl("E0DB") + smufl("E0D9") + smufl("E0DD"), "triangle": lambda: smufl("E0BE") + smufl("E0BD")}


def schlagkopf(rng, klasse, formen):
    """Kopf einer Schlagzeugnote mit Hals (oft an einem zweiten Kopf vorbei), Balken und Notenlinien; „nichts“ = Hals, Linie, Balkenende, Fähnchen, Pause …"""
    B, H = LS * 14, LS * 16; c = np.zeros((H, B), np.uint8); cx, cy = B // 2, H // 2
    pos = rng.randint(-7, 8); d = linien(rng, c, cy + pos * LS / 2)
    if pos in (6, 7, 8, -6, -7) and rng.random() < 0.8:   # Hilfslinie
        for p in range(6, abs(pos) + 1, 2):
            y = cy + (pos - (p if pos > 0 else -p)) * LS // 2
            cv2.line(c, (cx - int(0.95 * LS), y), (cx + int(0.95 * LS), y), 255, d)
    dh = max(2, int(LS * rng.uniform(0.09, 0.16)))

    def kopf(k, x, y):
        g = verformen(rng, rng.choice(formen[k]), rng.uniform(0.85, 1.1))
        if g is not None:
            setzen(c, g, x, y)
            return g.shape[1] / 2
        return 0.55 * LS

    def balken(x, y, auf):
        for b in range(rng.choice([0, 1, 1, 1, 2, 2, 3])):
            yy = y + (b if auf else -b) * int(0.75 * LS); n = rng.uniform(-0.25, 0.25)
            for s in rng.choice([(-1,), (1,), (-1, 1)]):
                cv2.line(c, (int(x), int(yy)), (int(x + s * 6 * LS), int(yy + s * n * 6 * LS)), 255, max(3, int(0.45 * LS)))

    def saeule(x, y, k):
        """Kopf mit Hals und Balken, darüber oder darunter vielleicht ein zweiter Kopf am selben Hals"""
        auf = rng.random() < 0.75
        r = kopf(k, x, y) if k else 0.5 * LS
        sx = int(x + (r - dh / 2) * (1 if auf else -1))
        ende = int(y - (1 if auf else -1) * rng.uniform(2.3, 5) * LS)
        zurueck = 0
        if rng.random() < 0.55:
            zurueck = rng.randint(2, 9) * LS // 2 * (1 if auf else -1)
            kopf(rng.choice(["voll", "voll", "voll", "x", "hohl"]), x, y + zurueck)
        if rng.random() < 0.93 or not k:
            cv2.line(c, (sx, y + zurueck), (sx, ende), 255, dh)
            balken(sx, ende, auf)
        return sx, ende, zurueck
    x, y = cx, cy
    if klasse != "nichts":
        saeule(cx, cy, klasse)
        x += rng.gauss(0, 0.1) * LS; y += rng.gauss(0, 0.09) * LS
    else:
        q = rng.random()
        if q < 0.45:   # auf einem Hals, neben dem Kopf, am Balkenende
            sx, ende, zurueck = saeule(cx, cy, None if rng.random() < 0.6 else rng.choice(["voll", "x", "hohl"]))
            u, o = sorted((cy + zurueck, ende))
            r = rng.random()
            if r < 0.6:
                y = rng.uniform(u + 0.7 * LS, max(u + 0.8 * LS, o - 0.7 * LS)); x = sx + rng.uniform(-0.75, 0.4) * LS
                if abs(y - cy) < 0.7 * LS:
                    y = cy - math_sign(cy - ende) * 1.2 * LS
            elif r < 0.85:
                y = ende + rng.uniform(-0.4, 0.5) * LS; x = sx + rng.uniform(-0.6, 0.6) * LS
            else:
                x = cx + rng.choice([-1, 1]) * rng.uniform(0.75, 1.4) * LS; y = cy + rng.uniform(-0.3, 0.3) * LS
        elif q < 0.6:   # knapp daneben: über oder unter einem Kopf
            saeule(cx, cy, rng.choice(["voll", "x", "x", "hohl", "circle-x"]))
            y = cy + rng.choice([-1, 1]) * rng.uniform(0.65, 1.2) * LS; x = cx + rng.uniform(-0.4, 0.4) * LS
        elif q < 0.9:
            g = verformen(rng, rng.choice(smufl(rng.choice("E4E5 E4E5 E4E6 E4E6 E4E7 E4E3 E4E4 E4A0 E4A0 E4AC E4A2 E4A4 E240 E242 E241 E262 E261 E880 E881 E883 E220 E221 E222 E084 E082 E4C0 E566".split())) or _kreuz_gezeichnet()) if rng.random() < 0.8 else nichts(rng), rng.uniform(0.85, 1.1))
            if g is not None:
                setzen(c, g, cx, cy)
        elif rng.random() < 0.5:   # Taktstrich
            for e in range(rng.choice([1, 1, 2])):
                cv2.line(c, (cx + int(e * 0.5 * LS), cy + int((pos / 2 - 2) * LS)), (cx + int(e * 0.5 * LS), cy + int((pos / 2 + 2) * LS)), 255, max(2, int(rng.choice([0.14, 0.18, 0.5]) * LS)))
            x += rng.uniform(-0.5, 0.5) * LS
    for s in (-1, 1):   # Nachbarn
        if rng.random() < 0.6:
            saeule(cx + int(s * rng.uniform(1.6, 4) * LS), cy + rng.randint(-5, 5) * LS // 2, rng.choice(["voll", "x", "x", "hohl"]))
    b, k, lsx, lsy = aufnahme(rng, c, (x, y, x, y), rng.choice([6.5, 7, 7.5, 8, 9, 10, 12, 14, 17]), rng.uniform(0.08, 0.3) if rng.random() < 0.5 else 0.0)
    return vor_patch(b, k[0], k[1], lsx, lsy)


def math_sign(v):
    return 1 if v >= 0 else -1


NETZE = {   # Formen, Szene, Anteil „nichts“
    "pause": (PAUSEN, pause, 0.45),
    "dyn": (DYNAMIK, dynamik, 0.35),
    "frei": (FREI, frei, 0.5),
    "vor": ({k: (lambda c=c: smufl(c)) for k, (c, _) in VORZEICHEN.items()}, vorzeichen, 0.5),
    "viertel": ({k: (lambda c=c: smufl(c)) for k, (c, _) in VIERTEL.items()}, vorzeichen, 0.45),
    "kopf": (KOPF, schlagkopf, 0.42),
    "linien": (LINIEN, im_system, 0.5),
    "takt": ({k: (lambda k=k: taktziffern(k)) for k in TAKTE}, taktart, 0.45),
    "strich": (STRICH, frei, 0.6),
    "fremd": (FREMD, fremd, 0.65),
}


def stapel(a):
    netz, seed, n = a
    formen_fn, szene, leer = NETZE[netz]
    rng = random.Random(seed)
    if (netz,) not in _c:
        _c["strich"], _c["dyn"], _c["pause"] = netz == "strich", netz == "dyn", netz == "pause"
        _c[(netz,)] = {k: f() for k, f in formen_fn.items()}
    formen = _c[(netz,)]; namen = ["nichts"] + list(formen_fn)
    X, Y = [], []
    while len(X) < n:
        k = "nichts" if rng.random() < leer else rng.choice(namen[1:])
        p = szene(rng, k, formen)
        if p is not None:
            X.append((np.clip(p, 0, 1) * 255).astype(np.uint8)); Y.append(namen.index(k))
    return np.array(X), np.array(Y)


def soft(o):
    e = np.exp(o - o.max(1, keepdims=True))
    return e / e.sum(1, keepdims=True)


def lernen(X, Y, namen, hid=192, ep=14, bs=128):
    R = np.random.default_rng(1); n = len(X); nv = n // 12; idx = np.arange(nv, n); d = X.shape[1] * X.shape[2]; K = len(namen)
    P = [R.normal(0, np.sqrt(2 / d), (d, hid)).astype(np.float32), np.zeros(hid, np.float32), R.normal(0, .05, (hid, K)).astype(np.float32), np.zeros(K, np.float32)]
    M = [np.zeros_like(w) for w in P]; S = [np.zeros_like(w) for w in P]; t = 0; T = ep * (len(idx) // bs)
    for e in range(ep):
        R.shuffle(idx)
        for b in range(0, len(idx) - bs + 1, bs):
            i = np.sort(idx[b:b + bs]); x = X[i].reshape(bs, -1).astype(np.float32) / 255
            x = x * R.uniform(.8, 1.1, (bs, 1)).astype(np.float32) * (R.random(x.shape, dtype=np.float32) > .05)
            h = np.maximum(0, x @ P[0] + P[1]); q = soft(h @ P[2] + P[3]); q[np.arange(bs), Y[i]] -= 1
            g = (q / bs).astype(np.float32); gh = (g @ P[2].T) * (h > 0); G = [x.T @ gh, gh.sum(0), h.T @ g, g.sum(0)]
            t += 1; lr = 2e-3 * .5 * (1 + np.cos(np.pi * t / T)) + 1e-6
            for k in range(4):
                M[k] = .9 * M[k] + .1 * G[k]; S[k] = .999 * S[k] + .001 * G[k] ** 2
                P[k] -= (lr * ((M[k] / (1 - .9 ** t)) / (np.sqrt(S[k] / (1 - .999 ** t)) + 1e-8) + (2e-4 * P[k] if k in (0, 2) else 0))).astype(np.float32)
    q = soft(np.maximum(0, X[:nv].reshape(nv, -1).astype(np.float32) / 255 @ P[0] + P[1]) @ P[2] + P[3]); y = Y[:nv]; a = q.argmax(1); sicher = q.max(1) >= .9
    print(f"Prüfteil {(a == y).mean():.4f}")
    for k, name in enumerate(namen):
        m = y == k; falsch = (a == k) & (y != k) & sicher
        print(f"  {name:20s} erkannt {(a[m] == k).mean():.3f}  sicher {((a == k) & sicher)[m].mean():.3f}  sicher falsch {falsch.sum()}")
    return P


if __name__ == "__main__":
    ziel = ROOT + "/app/src/main/python/vomblatt_eye.npz"
    for netz in sys.argv[1:] or list(NETZE):
        n = int(os.environ.get("ANZAHL", 180000))
        with Pool(int(os.environ.get("FAEDEN", 12))) as pool:
            teile = pool.map(stapel, [(netz, 1000 + i, n // 120) for i in range(120)], chunksize=1)
        X = np.concatenate([a for a, _ in teile]); Y = np.concatenate([b for _, b in teile]); namen = ["nichts"] + list(NETZE[netz][0])
        p = np.random.default_rng(2).permutation(len(X)); X, Y = X[p], Y[p]
        print(netz, X.shape)
        # Bogen mit Beispielen zum Ansehen
        reihen = [np.hstack([np.pad(x, 1, constant_values=90) for x in (list(X[Y == k][:16]) + [np.zeros_like(X[0])] * 16)[:16]]) for k in range(len(namen))]
        cv2.imwrite(os.environ.get("BOGEN", os.path.join(os.environ.get("TEMP", "."), f"auge_{netz}.png")), 255 - cv2.resize(np.vstack(reihen), None, fx=2, fy=2))
        w, b, w2, b2 = lernen(X, Y, namen)
        s = np.abs(w).max(0) / 127
        fertig = dict(np.load(ziel)) if os.path.exists(ziel) else {}   # erst jetzt lesen: Netze dürfen nebeneinander trainiert werden
        fertig.update({netz + "/namen": np.array(namen), netz + "/w": np.round(w / s).clip(-127, 127).astype(np.int8), netz + "/s": s.astype(np.float32),
                       netz + "/b": b.astype(np.float32), netz + "/w2": w2.astype(np.float32), netz + "/b2": b2.astype(np.float32)})
        np.savez_compressed(ziel, **fertig)
        print(ziel, os.path.getsize(ziel) // 1024, "KB")
