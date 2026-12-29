"""Schlüsselwechsel und Bindebögen gegen die Wahrheit: cmp_wechsel.py <ordner mit <name>.musicxml> <ergebnisordner> [<ergebnisordner2>] [-v]
Schlüssel: Takt, System, Art (Stelle im Takt auf ein Viertel genau). Bögen: Anfangs- und Endton (Takt, Schlag, Tonhöhe) höchstens einen Anschlag daneben."""
import collections
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET


def lesen(pfad):
    root = ET.parse(pfad).getroot()
    schluessel, boegen, tn = [], [], collections.defaultdict(list)
    for pi, part in enumerate(root.findall("part")):
        div, jetzt, offen = 1, {}, {}
        for mi, m in enumerate(part.findall("measure")):
            t = last = 0.0
            for q in m:
                if q.tag == "attributes":
                    if q.find("divisions") is not None:
                        div = float(q.findtext("divisions"))
                    for c in q.findall("clef"):
                        sy = int(c.get("number") or 1); art = c.findtext("sign") + (c.findtext("line") or "")
                        if jetzt.get(sy, art) != art:
                            schluessel.append((mi, pi, sy, art, t))
                        jetzt[sy] = art
                elif q.tag in ("backup", "forward"):
                    t += float(q.findtext("duration")) / div * (1 if q.tag == "forward" else -1)
                elif q.tag == "note":
                    d = float(q.findtext("duration") or 0) / div
                    if q.find("chord") is None:
                        last, t = t, t + d
                    sy = int(q.findtext("staff") or 1)
                    if q.find("pitch") is None or q.find("grace") is not None:
                        continue
                    ort = mi * 100 + last
                    if ort not in tn[pi, sy]:
                        tn[pi, sy].append(ort)
                    for s in q.iter("slur"):
                        k = (pi, s.get("number") or "1")
                        if s.get("type") == "start":
                            offen[k] = (sy, ort)
                        elif s.get("type") == "stop" and k in offen:
                            a = offen.pop(k); boegen.append((pi, a[0], a[1], ort))
    return schluessel, boegen, {k: sorted(v) for k, v in tn.items()}


def vergleich(soll, ist, laut=False):
    a, b = lesen(soll), lesen(ist)
    z = collections.Counter(schl=len(a[0]), bog=len(a[1]))
    rest = list(b[0])
    for k in a[0]:
        r = next((q for q in rest if q[:4] == k[:4] and abs(q[4] - k[4]) <= 1), None)
        # am Ende des Takts oder am Anfang des nächsten ist dasselbe
        r = r or next((q for q in rest if q[1:4] == k[1:4] and abs(q[0] - k[0]) == 1 and min(q[4], k[4]) == 0), None)
        if r:
            rest.remove(r); z["schl_gut"] += 1
        elif laut:
            print("   Schlüssel fehlt", k[0] + 1, k[2:])
    z["schl_zuviel"] = len(rest)
    if laut:
        for r in rest:
            print("   Schlüssel erfunden", r[0] + 1, r[2:])
    rest = list(b[1])

    def nah(pi, sy, x, y):
        v = a[2].get((pi, sy), [])
        i = min(range(len(v)), key=lambda n: abs(v[n] - x), default=0); j = min(range(len(v)), key=lambda n: abs(v[n] - y), default=0)
        return abs(i - j) <= 1
    for k in a[1]:
        r = next((q for q in rest if q[:2] == k[:2] and nah(k[0], k[1], q[2], k[2]) and nah(k[0], k[1], q[3], k[3])), None)
        if r:
            rest.remove(r); z["bog_gut"] += 1
        elif laut:
            print("   Bogen fehlt", k)
    z["bog_zuviel"] = len(rest)
    if laut:
        for r in rest:
            print("   Bogen erfunden", r)
    return z


if __name__ == "__main__":
    arg = [x for x in sys.argv[1:] if x != "-v"]
    for d in arg[1:]:
        ges = collections.defaultdict(collections.Counter)
        for f in sorted(glob.glob(d + "/*.xml")):
            n = re.sub(r"\.(png|jpg)\.xml$", "", os.path.basename(f)); stamm = re.sub(r"_[fukd]$", "", n)
            s = f"{arg[0]}/{stamm}.musicxml"
            if not os.path.exists(s):
                continue
            if "-v" in sys.argv:
                print(n)
            z = vergleich(s, f, "-v" in sys.argv); ges[n[len(stamm):] or "scharf"].update(z)
        for k, z in ges.items():
            print(f"{os.path.basename(d):8} {k:7} Schlüssel {z['schl_gut']}/{z['schl']} erfunden {z['schl_zuviel']}   Bögen {z['bog_gut']}/{z['bog']} erfunden {z['bog_zuviel']}")
