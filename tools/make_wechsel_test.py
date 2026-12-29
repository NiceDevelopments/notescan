"""Prüfblätter mit bekannten Schlüsselwechseln (Taktanfang, mitten im Takt) und Bindebögen auf Grundlage von make_messblatt.py.

make_wechsel_test.py setzen <ordner> [anzahl]   w00_….musicxml (Wahrheit) und .html; danach mit Chrome headless als .png aufnehmen (2100x2970)
make_wechsel_test.py fotos <ordner>             _f.jpg und _u.jpg
Vergleich: tools/cmp_mess.py (Töne), Schlüssel und Bögen zählt tools/cmp_wechsel.py"""
import glob
import os
import random
import sys
import xml.etree.ElementTree as ET

import make_messblatt as mm


def wechseln(xml, seed):
    r = random.Random(seed)
    root = ET.fromstring(xml)
    part = root.findall("part")[-1]
    takte = part.findall("measure")
    noten = {1: [], 2: []}     # je System die Anschläge der Hauptstimme: Liste (Takt, [Noten])
    for m in takte:
        for n in m.findall("note"):
            if n.find("rest") is not None:
                noten[int(n.findtext("staff"))].append((m, None)); continue
            sy = int(n.findtext("staff"))
            if n.find("chord") is not None:
                noten[sy][-1][1].append(n)
            else:
                noten[sy].append((m, [n]))
    gebunden = lambda a: a[1] is None or any(n.find("tie") is not None for n in a[1])

    # Schlüsselwechsel: links in den Violinschlüssel, seltener rechts in den Bassschlüssel
    for sy, neu, alt, hub, wie_oft in ((2, ("G", 2), ("F", 4), 2, 4), (1, ("F", 4), ("G", 2), -2, 1)):
        liste = noten[sy]
        frei = 4
        for _ in range(wie_oft):
            cand = [i for i in range(frei, len(liste) - 8) if not gebunden(liste[i])]
            if not cand:
                break
            a = r.choice([i for i in cand if i < frei + len(liste) // (wie_oft + 1)] or cand[:1])
            e = a + r.randint(3, 7)
            while e < len(liste) - 2 and (gebunden(liste[e]) or gebunden(liste[e - 1])):
                e += 1
            if any(liste[k][1] and gebunden(liste[k]) for k in (a, e - 1)) or liste[e][1] is None:
                frei = e + 3; continue
            for k in range(a, e):
                for n in liste[k][1] or ():
                    o = n.find("pitch/octave"); o.text = str(int(o.text) + hub)
            for k, (z, l) in ((a, neu), (e, alt)):
                m, ns = liste[k]
                at = ET.Element("attributes"); c = ET.SubElement(at, "clef", number=str(sy)); ET.SubElement(c, "sign").text = z; ET.SubElement(c, "line").text = str(l)
                m.insert(list(m).index(ns[0]), at)
            frei = e + 5
    # Bindebögen über zwei bis sechs Anschläge
    for sy in (1, 2):
        i, liste, nr = 0, noten[sy], 0
        while i < len(liste) - 7:
            n = r.randint(2, 6)
            if r.random() < 0.22 and all(not gebunden(liste[k]) for k in range(i, i + n)):
                nr = nr % 3 + 1
                for k, art in ((i, "start"), (i + n - 1, "stop")):
                    x = liste[k][1][0]; no = x.find("notations")
                    if no is None:
                        no = ET.Element("notations"); ly = x.find("lyric")
                        x.insert(list(x).index(ly), no) if ly is not None else x.append(no)
                    ET.SubElement(no, "slur", type=art, number=str(nr + 3 * (sy - 1)))
                i += n
            i += 1
    # Vorzeichen neu setzen, weil Töne in andere Oktaven gewandert sind
    fifths = 0
    for m in takte:
        gilt = {}
        for q in m:
            if q.tag == "attributes" and q.find("key") is not None:
                fifths = int(q.findtext("key/fifths"))
            if q.tag != "note" or q.find("pitch") is None:
                continue
            s, o, a = q.findtext("pitch/step"), q.findtext("pitch/octave"), int(q.findtext("pitch/alter") or 0)
            k = (q.findtext("staff"), s, o)
            alt = q.find("accidental")
            if alt is not None:
                q.remove(alt)
            if gilt.get(k, mm.alter(fifths, s)) != a and not any(t.get("type") == "stop" for t in q.findall("tie")):
                ac = ET.Element("accidental"); ac.text = {-1: "flat", 0: "natural", 1: "sharp"}[a]
                vor = [t for t in q if t.tag in ("type", "dot")]
                q.insert(list(q).index(vor[-1]) + 1, ac); gilt[k] = a
    return "<?xml version='1.0' encoding='UTF-8'?>" + ET.tostring(root, encoding="unicode")


def setzen(ziel, anzahl=8):
    import verovio
    os.makedirs(ziel, exist_ok=True)
    for i in range(anzahl):
        art = ("mittel", "leicht", "dicht", "mittel")[i % 4]; font = mm.FONTS[i % len(mm.FONTS)]
        name = f"w{i:02d}_{art}_{font}"
        xml = wechseln(mm.stueck(art, 3000 + i), i)
        open(f"{ziel}/{name}.musicxml", "w", encoding="utf-8").write(xml)
        tk = verovio.toolkit()
        tk.setOptions({"pageWidth": 2100, "pageHeight": 9000, "scale": 50, "adjustPageHeight": True, "header": "none", "footer": "none", "breaks": "encoded", "spacingSystem": 8,
                       "spacingStaff": 10, "font": font, "smuflTextFont": "embedded"})
        tk.loadData(xml)
        open(f"{ziel}/{name}.svg", "w", encoding="utf-8").write(tk.renderToSVG(1))
        open(f"{ziel}/{name}.html", "w", encoding="utf-8").write(
            f'<meta charset="utf-8"><body style="margin:0;width:2100px;height:2970px;background:#fff"><h1 style="position:absolute;top:70px;width:2100px;text-align:center;font:60px Georgia">Study {i + 1}</h1>'
            f'<img src="{name}.svg" style="position:absolute;left:150px;top:240px;width:1800px;max-height:2640px;object-fit:contain;object-position:top"></body>')


if __name__ == "__main__":
    if sys.argv[1] == "setzen":
        setzen(sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 8)
    else:
        import cv2
        for f in sorted(glob.glob(sys.argv[2] + "/w*.png")):
            for k, art in enumerate("fu"):
                cv2.imwrite(f"{f[:-4]}_{art}.jpg", mm.foto(f, art, 10 * int(os.path.basename(f)[1:3]) + k), [cv2.IMWRITE_JPEG_QUALITY, 88])
