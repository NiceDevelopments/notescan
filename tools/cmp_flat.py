"""Vorzeichen vergleichen: cmp_flat.py <soll.musicxml> <ist.musicxml> [...Paare]. Noten je System der Reihe nach (Stufe+Oktave) ausgerichtet;
gezählt wird, wie viele gedruckte Vorzeichen ankamen, welche fehlen und wie viele Töne sonst eine falsche Versetzung haben."""
import difflib
import sys
import xml.etree.ElementTree as ET

sys.stdout.reconfigure(encoding="utf-8")


def notes(path):
    """je System: (Takt, Beginn, Stufe+Oktave, Versetzung, gedrucktes Vorzeichen)"""
    out = {"1": [], "2": []}
    for part in ET.parse(path).getroot().iter("part"):
        for mi, m in enumerate(part.iter("measure")):
            t = start = 0
            for e in m:
                d = int(float(e.findtext("duration") or 0))
                if e.tag == "backup":
                    t -= d
                elif e.tag == "forward":
                    t += d
                elif e.tag == "note":
                    if e.find("chord") is None:
                        start = t
                        t += d
                    p = e.find("pitch")
                    if p is not None:
                        s = p.findtext("step"); o = int(p.findtext("octave"))
                        out.setdefault(e.findtext("staff") or "1", []).append((mi, start, o * 7 + "CDEFGAB".index(s), f"{s}{o}", int(float(p.findtext("alter") or 0)), e.findtext("accidental")))
    return {k: sorted(v, key=lambda n: n[:3]) for k, v in out.items()}


def compare(soll, ist):
    a, b = notes(soll), notes(ist)
    res = {"flat": [0, 0], "sharp": [0, 0], "natural": [0, 0]}
    lost, wrong, n = [], [], 0
    for st in ("1", "2"):
        x, y = a[st], b.get(st, [])
        n += len(x)
        for tag, i0, i1, j0, _ in difflib.SequenceMatcher(None, [q[3] for q in x], [q[3] for q in y], False).get_opcodes():
            for k in range(i1 - i0):
                p = x[i0 + k]
                q = y[j0 + k] if tag == "equal" else None
                if p[5]:
                    res[p[5]][1] += 1
                    if q is not None and q[4] == p[4]:
                        res[p[5]][0] += 1
                    else:
                        lost.append(f"T{p[0] + 1}/{st} {p[3]}{'♭' if p[4] < 0 else '♯' if p[4] > 0 else '♮'}" + ("" if q else "(Note fehlt)"))
                elif q is not None and q[4] != p[4]:
                    wrong.append(f"T{p[0] + 1}/{st} {p[3]} {p[4]}->{q[4]}")
    return res, lost, wrong, n


if __name__ == "__main__":
    tot = {"flat": [0, 0], "sharp": [0, 0], "natural": [0, 0]}; ws = 0
    for s, i in zip(sys.argv[1::2], sys.argv[2::2]):
        try:
            r, lost, wrong, n = compare(s, i)
        except Exception as e:
            print(i, "FEHLER", e); continue
        for k in tot:
            tot[k][0] += r[k][0]; tot[k][1] += r[k][1]
        ws += len(wrong)
        print(i.replace("\\", "/").split("/")[-1][:28].ljust(28), " ".join(f"{k} {v[0]}/{v[1]}" for k, v in r.items()), "| fehlt:", ", ".join(lost[:14]) or "–", "| sonst falsch:", len(wrong), ", ".join(wrong[:4]))
    print("GESAMT", " ".join(f"{k} {v[0]}/{v[1]}" for k, v in tot.items()), "sonst falsch", ws)
