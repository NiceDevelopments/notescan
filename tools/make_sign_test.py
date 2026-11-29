"""
Prüfblätter Segno/Coda: grafische Sprungzeichen (𝄋 Segno, 𝄌 Coda) in mehreren Notenschriften.
Aufruf: make_sign_test.py <ordner>  → sign_<variante>_<schrift>.musicxml/.html (+ erwartete Reihenfolge in expect.json)
Danach mit Chrome headless als Bild aufnehmen (siehe CLAUDE.md, Abschnitt Segno/Coda).

Varianten:
  ds  – Segno T. 3, „To Coda“ + Coda-Zeichen Ende T. 6, „D.S. al Coda“ Ende T. 8, Coda-Zeichen + „Coda“ T. 9
  dc  – nur Coda-Zeichen (ohne Wort) Ende T. 4, „D.C. al Coda“ Ende T. 8, Coda-Zeichen T. 9
  fine – Segno am Zeilenanfang T. 5, „Fine“ Ende T. 6, „D.S. al Fine“ Ende T. 8
"""
import json
import sys

import verovio

RH = [["E5", "D5", "C5", "D5"], ["D5", "B4", "G4", "B4"], ["C5", "E5", "A5", "E5"], ["F5", "C5", "A4", "C5"],
      ["G5", "E5", "C5", "E5"], ["G5", "E5", "B4", "E5"], ["F5", "D5", "A4", "D5"], ["F5", "D5", "B4", "D5"],
      ["A5", "F5", "C5", "F5"], ["F5", "D5", "B4", "D5"], ["E5", "C5", "A4", "C5"], ["C5", "E5", "G5", "C6"]]
LH = ["C3", "G2", "A2", "F2", "C3", "B2", "D3", "G2", "G2", "B2", "A2", "C3"]


def pitch(p):
    return f"<pitch><step>{p[0]}</step><octave>{p[1:]}</octave></pitch>"


def words(text, italic=True, bold=False, placement="above"):
    st = (' font-style="italic"' if italic else "") + (' font-weight="bold"' if bold else "")
    return f'<direction placement="{placement}"><direction-type><words{st}>{text}</words></direction-type><staff>1</staff></direction>'


SEGNO = '<direction placement="above"><direction-type><segno/></direction-type><staff>1</staff></direction>'
CODA = '<direction placement="above"><direction-type><coda/></direction-type><staff>1</staff></direction>'

VARIANTS = {
    "ds": ({2: SEGNO, 8: CODA + words("Coda", italic=False, bold=True)},
           {5: words("To Coda", italic=True) + CODA, 7: words("D.S. al Coda")},
           list(range(8)) + [2, 3, 4, 5] + [8, 9, 10, 11]),
    "dc": ({8: CODA},
           {3: CODA, 7: words("D.C. al Coda")},
           list(range(8)) + [0, 1, 2, 3] + [8, 9, 10, 11]),
    "fine": ({4: SEGNO},
             {5: words("Fine", italic=False, bold=True), 7: words("D.S. al Fine")},
             list(range(8)) + [4, 5]),
}


def build(before, after, n):
    ms = []
    for i in range(n):
        attrs = ""
        if i == 0:
            attrs = ("<attributes><divisions>1</divisions><key><fifths>0</fifths></key><time><beats>4</beats>"
                     "<beat-type>4</beat-type></time><staves>2</staves><clef number='1'><sign>G</sign><line>2</line></clef>"
                     "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>")
        br = "<print new-system='yes'/>" if i in (4, 8) else ""
        body = before.get(i, "")
        for k, p in enumerate(RH[i]):
            if k == 3:
                body += after.get(i, "")  # über dem letzten Schlag – wie im Druck üblich am Taktende
            body += f"<note>{pitch(p)}<duration>1</duration><voice>1</voice><type>quarter</type><staff>1</staff></note>"
        body += (f"<backup><duration>4</duration></backup><note>{pitch(LH[i])}<duration>4</duration><voice>5</voice>"
                 f"<type>whole</type><staff>2</staff></note>")
        bar = ""
        if i == n - 1:
            bar = "<barline location='right'><bar-style>light-heavy</bar-style></barline>"
        elif i == 7 and n > 8:
            bar = "<barline location='right'><bar-style>light-light</bar-style></barline>"
        ms.append(f"<measure number='{i + 1}'>{br}{attrs}{body}{bar}</measure>")
    return ("<?xml version='1.0' encoding='UTF-8'?><score-partwise version='3.1'><work><work-title>Sprungzeichen</work-title>"
            "</work><part-list><score-part id='P1'><part-name>Piano</part-name></score-part></part-list><part id='P1'>"
            + "".join(ms) + "</part></score-partwise>")


out = sys.argv[1]
expect = {}
for name, (before, after, order) in VARIANTS.items():
    n = 12 if name != "fine" else 8
    xml = build(before, after, n)
    for font in ("Bravura", "Leipzig", "Leland", "Petaluma"):
        tag = f"sign_{name}_{font.lower()}"
        open(f"{out}/{tag}.musicxml", "w", encoding="utf-8").write(xml)
        tk = verovio.toolkit()
        tk.setOptions({"pageWidth": 2100, "pageHeight": 2970, "scale": 55, "adjustPageHeight": True,
                       "breaks": "encoded", "header": "auto", "font": font})
        tk.loadData(xml)
        svg = tk.renderToSVG(1)
        open(f"{out}/{tag}.html", "w", encoding="utf-8").write(
            "<html><head><style>svg{width:2000px;height:auto;margin:40px}</style></head>"
            "<body style='margin:0;background:white'>" + svg + "</body></html>")
        expect[tag] = order
json.dump(expect, open(f"{out}/expect.json", "w"), indent=0)
print("ok", len(expect))
