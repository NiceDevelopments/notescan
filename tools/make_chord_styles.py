"""Prüfblätter für Akkordschreibweisen: nimmt f_<schrift>_<nr>.svg aus make_flat_test.py und setzt die Akkorde in anderer Schreibweise und Schrift
(auch handschriftlich wirkend, Zusatz hochgestellt oder in Klammern). Aufruf: make_chord_styles.py <ordner mit f_*.svg> <ausgabe>
→ t_stil<nr>.html/.svg (mit Chrome headless aufnehmen, 2100x2970) und soll.json (je Takt der erwartete Akkord)."""
import json
import re
import sys

SRC, OUT = sys.argv[1:3]
FONTS = ["Arial", "Segoe Print", "Georgia", "Ink Free", "Bahnschrift", "Comic Sans MS"]
STYLES = [("(sus4)", "sus4"), ("m7", "m7"), ("(sus2)", "sus2"), ("maj7", "maj7"), ("7(♭9)", "7b9"), ("(add9)", "add9"), ("-7", "m7"), ("SUS4", "sus4"), ("Δ7", "maj7"),
          ("mi7", "m7"), ("M7", "maj7"), ("6/9", "69"), ("7sus4", "7sus4"), ("m7(♭5)", "m7b5"), ("dim7", "dim7"), ("7(♯9)", "7#9"), ("ma7", "maj7"), ("9", "9")]
soll = {}
for n, font in enumerate(FONTS):
    name = ["Leipzig", "Bravura", "Leland"][n % 3]
    svg = open(f"{SRC}/f_{name}_{n % 4}.svg", encoding="utf-8").read()
    want = []

    def swap(m):
        k = len(want)
        show, plain = STYLES[(k + 5 * n) % len(STYLES)]
        size = int(re.search(r'<tspan font-size="(\d+)px">', m.group(0)).group(1))
        root = re.search(r'px">([A-G][♭b]?)', re.sub(r"</?tspan[^>]*>\s*(?=[♭])", "", m.group(0))).group(1).replace("♭", "b")
        want.append(root + plain)
        up = n % 2 == 0
        tail = f'<tspan font-size="{int(size * .72)}px" dy="{-int(size * .3)}">{show}</tspan>' if up else f'<tspan font-size="{size}px">{show}</tspan>'
        x, y = re.search(r'<text x="(\d+)" y="(-?\d+)"', m.group(0)).groups()
        return f'<g class="harm"><text x="{x}" y="{y}" style="font-family:\'{font}\'"><tspan font-size="{size}px">{root.replace("b", "♭")}</tspan>{tail}</text></g>'

    svg = re.sub(r'<g id="\w+" class="harm">.*?</text>\s*</g>', swap, svg, flags=re.S)
    soll[f"t_stil{n}"] = want
    open(f"{OUT}/t_stil{n}.svg", "w", encoding="utf-8").write(svg)
    open(f"{OUT}/t_stil{n}.html", "w", encoding="utf-8").write(
        f'<meta charset="utf-8"><body style="margin:0;width:2100px;height:2970px;background:#fff"><h1 style="position:absolute;top:90px;width:2100px;text-align:center;font:60px Georgia">Study No. {n + 1}</h1>'
        f'<img src="t_stil{n}.svg" style="position:absolute;left:150px;top:260px;width:1800px;max-height:2600px;object-fit:contain;object-position:top"></body>')
json.dump(soll, open(f"{OUT}/soll.json", "w"))
