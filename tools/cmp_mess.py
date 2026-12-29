"""Erkanntes gegen die Wahrheit der Messblätter, Note für Note.
cmp_mess.py <ordner mit m*.musicxml> <lauf> [zweiter lauf] [-v name]   Lauf = Ordner mit <name>.<endung>.xml aus omr_stash.py weiter
„Ton“ = Tonhöhe an richtiger Stelle im Takt, „ganz“ = dazu der richtige Notenwert, „zuviel“ = erfundene Töne, „Takte“ = Takte ohne jeden Fehler."""
import collections
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET
from fractions import Fraction as F

sys.stdout.reconfigure(encoding="utf-8")
HALB = dict(zip("CDEFGAB", (0, 2, 4, 5, 7, 9, 11)))


def takte(pfad):
    """je Takt {(System, Beginn, Tonhöhe, Versetzung, Dauer, Haltebogenende)}; Systeme über alle Stimmen durchgezählt"""
    root = ET.parse(pfad).getroot()
    out = []
    basis = 0
    for part in root.iter("part"):
        div, st = 1, 1
        for i, m in enumerate(part.iter("measure")):
            while len(out) <= i:
                out.append(set())
            t = beg = F(0)
            for e in m:
                if e.tag == "attributes":
                    div = int(e.findtext("divisions") or div); st = max(st, int(e.findtext("staves") or 1))
                elif e.tag in ("backup", "forward"):
                    t += F(int(float(e.findtext("duration"))), div) * (1 if e.tag == "forward" else -1)
                elif e.tag == "note" and e.find("grace") is None:
                    d = F(int(float(e.findtext("duration") or 0)), div)
                    if e.find("chord") is None:
                        beg = t; t += d
                    p = e.find("pitch")
                    if p is not None:
                        s = p.findtext("step"); o = int(p.findtext("octave")); a = int(float(p.findtext("alter") or 0))
                        n = int(e.findtext("staff") or 1); st = max(st, n)
                        out[i].add((basis + n, beg, o * 7 + "CDEFGAB".index(s), a, d, any(x.get("type") == "stop" for x in e.findall("tie"))))
        basis += st
    return out


def gleich(a, b):
    return 2 * len({x[:3] for x in a} & {x[:3] for x in b}) / max(1, len(a) + len(b))


def paare(a, b):
    """Takte einander zuordnen (fehlende und überzählige erlaubt)"""
    n, m = len(a), len(b)
    w = [[0.0] * (m + 1) for _ in range(n + 1)]
    for i in range(n - 1, -1, -1):
        for j in range(m - 1, -1, -1):
            w[i][j] = max(w[i + 1][j], w[i][j + 1], w[i + 1][j + 1] + gleich(a[i], b[j]) + 0.01)
    i = j = 0
    out = []
    while i < n and j < m:
        if w[i][j] == w[i + 1][j + 1] + gleich(a[i], b[j]) + 0.01:
            out.append((i, j)); i += 1; j += 1
        elif w[i][j] == w[i + 1][j]:
            out.append((i, None)); i += 1
        else:
            out.append((None, j)); j += 1
    return out + [(k, None) for k in range(i, n)] + [(None, k) for k in range(j, m)]


def zaehle(soll, ist, zeigen=False):
    a, b = takte(soll), takte(ist)
    z = collections.Counter()
    for i, j in paare(a, b):
        x, y = a[i] if i is not None else set(), b[j] if j is not None else set()
        z["n"] += len(x); z["t"] += i is not None
        z["taktweg"] += j is None; z["taktzuviel"] += i is None
        frei = set(y); rest = []
        fehler = collections.Counter()
        for q in sorted(x):
            r = next((k for k in frei if k[:5] == q[:5]), None) or next((k for k in frei if k[:4] == q[:4]), None)
            if r is None:
                rest.append(q); continue
            frei.discard(r); z["ton"] += 1
            if r[4] == q[4]:
                z["ganz"] += 1
            else:
                fehler["wert"] += 1
            if r[5] != q[5]:
                fehler["bogen"] += 1
        for q in rest:   # Fehlerart
            for art, ok in (("versetzung", lambda k: k[:3] == q[:3]), ("hoehe", lambda k: k[:2] == q[:2] and abs(k[2] - q[2]) <= 2), ("oktave", lambda k: k[:2] == q[:2] and k[2] % 7 == q[2] % 7),
                            ("system", lambda k: k[1:3] == q[1:3]), ("stelle", lambda k: k[0] == q[0] and k[2] == q[2])):
                r = next((k for k in frei if ok(k)), None)
                if r:
                    frei.discard(r); fehler[art] += 1; break
            else:
                fehler["fehlt" if j is not None else "takt fehlt"] += 1
        fehler["erfunden"] += len(frei)
        z["gut"] += i is not None and not +fehler
        z.update({"f:" + k: v for k, v in fehler.items()})
        if zeigen and +fehler:
            sys.stdout.write(f"  T{'–' if i is None else i + 1}/{'–' if j is None else j + 1} {dict(+fehler)}\n")
            if zeigen == 2:
                w = lambda s: " ".join(f"{k[0]}@{float(k[1]):g}:{'CDEFGAB'[k[2] % 7]}{ {-1: 'b', 1: '#'}.get(k[3], '')}{k[2] // 7}/{float(k[4]):.3g}{'~' if k[5] else ''}" for k in sorted(s))
                print("     Soll:", w(x - y)); print("     Ist: ", w(y - x))
    return z


def lauf(soll, ordner):
    out = {}
    for f in sorted(glob.glob(ordner + "/*.xml")):
        name = re.sub(r"\.(jpg|png)\.xml$", "", os.path.basename(f))
        s = os.path.join(soll, re.sub(r"_[fukd]$", "", name) + ".musicxml")
        out[name] = zaehle(s, f)
    return out


def zeile(z):
    n = max(1, z["n"])
    return f"Ton {100 * z['ton'] / n:5.1f}  ganz {100 * z['ganz'] / n:5.1f}  zuviel {100 * z['f:erfunden'] / n:4.1f}  Takte {z['gut']:3d}/{z['t']:3d}  weg/zuviel {z['taktweg']}/{z['taktzuviel']}"


if __name__ == "__main__":
    arg = [a for a in sys.argv[1:] if not a.startswith("-")]
    if "-v" in sys.argv or "-vv" in sys.argv:
        soll, ordner, *namen = arg
        for name in namen:
            f = glob.glob(f"{ordner}/{name}*.xml")
            for g in f:
                n = re.sub(r"\.(jpg|png)\.xml$", "", os.path.basename(g)); print(n)
                print(" ", zeile(zaehle(os.path.join(soll, re.sub(r"_[fukd]$", "", n) + ".musicxml"), g, 2 if "-vv" in sys.argv else 1)))
        raise SystemExit
    laeufe = [lauf(arg[0], o) for o in arg[1:]]
    for name in sorted(laeufe[-1]):
        zs = [l[name] for l in laeufe if name in l]
        if len(laeufe) == 1 or any(zs[0][k] != zs[-1][k] for k in ("ganz", "gut", "ton", "f:erfunden")):
            print(name.ljust(26), "   |   ".join(zeile(z) for z in zs))
    for art, was in (("", "scharf"), ("f", "Foto"), ("u", "unscharf"), ("k", "schräg"), ("d", "dunkel"), (None, "ALLE")):
        for o, l in zip(arg[1:], laeufe):
            z = collections.Counter()
            for name, q in l.items():
                if art is None or (re.search(r"_([fukd])$", name) or [0, ""])[1] == art:
                    z.update(q)
            print(was.ljust(9), os.path.basename(o).ljust(6), zeile(z), {k[2:]: v for k, v in z.items() if k[0:2] == "f:"} if z["n"] else "")
