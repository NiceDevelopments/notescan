"""
Prüfblätter „Lücken“: Zeichen, die in üblichen Klavier-, Lied- und Popnoten vorkommen und bis 0.1.13 als fehlend galten.
Aufruf wie make_notation_test.py: <ordner> [schrift …] → n_<blatt>_<schrift>.musicxml/.html
"""
import json
import sys

import verovio
import make_notation_test as T
from make_notation_test import Q, note, first, word, direction, chord, tuplet, run, REST, HALVES, beams


def dyn(x): return direction(f"<dynamics>{x}</dynamics>", 1, "below")
def par(p): return note(p).replace("<accidental>", "<accidental parentheses='yes'>")
def rest(t, d): return f"<note><rest/><duration>{int(Q * d)}</duration><voice>1</voice><type>{t}</type><staff>1</staff></note>"


SHEETS = {
    "luecke1": [
        ("♮ in Klammern", note("C#5") + par("Cn5") + note("D5") + note("B4")), ("♯ in Klammern", par("F#5") + note("E5") + note("D5") + note("B4")),
        ("♭ in Klammern", note("E5") + par("Bb4") + note("D5") + note("B4")), ("Klingen lassen", note("C5", "half") + note("G5", "half", nota="<tied type='let-ring'/>")),
        ("Arpeggio-Klammer", chord("<non-arpeggiate type='bottom'/>")), ("Triller mit Nachschlag", note("C5", "half", orn="<trill-mark/>") + note("B4", "16th", grace=False, beam=beams(2, 0, 2)) + note("C5", "16th", grace=False, beam=beams(2, 1, 2)) + note("D5", "half")),
        ("ffff", dyn("<ffff/>") + first()), ("pppp", dyn("<pppp/>") + first()), ("poco f", word("poco", 1, "below") + dyn("<f/>") + first()),
        ("più p", word("più p", 1, "below") + first()), ("sfpp", dyn("<sfpp/>") + first()), ("n (niente)", dyn("<n/>") + first()),
    ],
    "luecke2": [
        ("G.P.", word("G.P.") + rest("whole", 4)), ("attacca", first() + word("attacca")), ("loco", word("loco") + first()),
        ("½ Ped.", word("½ Ped.", 2, "below") + first()), ("Sost. Ped.", word("Sost. Ped.", 2, "below") + first()), ("due corde", word("due corde", 2, "below") + first()),
        ("Fermate auf dem Taktstrich", first(), "fermata"), ("Brevis", note("C5", "breve").replace(str(8 * Q), str(4 * Q))), ("sotto voce", word("sotto voce", 1, "below") + first()),
        ("quasi niente", word("al niente", 1, "below") + first()), ("tacet", word("tacet") + rest("whole", 4)), ("L.H.", word("L.H.") + first()),
    ],
    "sechs": [
        ("6/8", run("eighth", 3, 1) * 2), ("Duole", tuplet(2, 3, "eighth", 1) + run("eighth", 3, 1)), ("Quartole", tuplet(4, 6, "eighth", 1)),
        ("5/8", "<attributes><time><beats>5</beats><beat-type>8</beat-type></time></attributes>" + run("eighth", 3, 1) + run("eighth", 2, 1)),
        ("7/8", "<attributes><time><beats>7</beats><beat-type>8</beat-type></time></attributes>" + run("eighth", 4, 1) + run("eighth", 3, 1)),
        ("5/4", "<attributes><time><beats>5</beats><beat-type>4</beat-type></time></attributes>" + first() + note("C5")),
        ("2/2", "<attributes><time><beats>2</beats><beat-type>2</beat-type></time></attributes>" + HALVES * 2),
        ("12/8", "<attributes><time><beats>12</beats><beat-type>8</beat-type></time></attributes>" + run("eighth", 3, 1) * 4),
        ("3+2/8", "<attributes><time><beats>3+2</beats><beat-type>8</beat-type></time></attributes>" + run("eighth", 3, 1) + run("eighth", 2, 1)),
    ],
}
LEN = {"6/8": 3, "Duole": 3, "Quartole": 3, "5/8": 2.5, "7/8": 3.5, "5/4": 5, "2/2": 4, "12/8": 6, "3+2/8": 2.5}


def build(name, bars):
    time = "<time><beats>6</beats><beat-type>8</beat-type></time>" if name == "sechs" else "<time><beats>4</beats><beat-type>4</beat-type></time>"
    x = T.build([b[:2] for b in bars], time)
    parts = x.split("<measure ")
    for i, b in enumerate(bars):
        p = parts[i + 1]
        if len(b) > 2:
            p = p.replace("</measure>", "<barline location='right'><bar-style>regular</bar-style><fermata/></barline></measure>")
        l = LEN.get(b[0])
        if l and l != 4:  # Bass: Ganztaktpause statt Ganzer
            a, c = p.rsplit("<backup>", 1)
            end = c[c.index("</note>") + 7:]
            p = a + f"<backup><duration>{int(l * Q)}</duration></backup><note><rest measure='yes'/><duration>{int(l * Q)}</duration><voice>5</voice><staff>2</staff></note>" + end
        parts[i + 1] = p
    return "<measure ".join(parts)


if __name__ == "__main__":
    out = sys.argv[1]
    for font in sys.argv[2:] or ["Bravura", "Leland"]:
        for name, bars in SHEETS.items():
            xml = build(name, bars)
            open(f"{out}/n_{name}_{font}.musicxml", "w", encoding="utf-8").write(xml)
            tk = verovio.toolkit()
            tk.setOptions({"pageWidth": 2100, "pageHeight": 2970, "scale": 55, "adjustPageHeight": True, "breaks": "encoded", "header": "auto", "font": font})
            tk.loadData(xml)
            open(f"{out}/n_{name}_{font}.html", "w", encoding="utf-8").write(
                "<html><head><style>svg{width:2000px;height:auto;margin:40px}</style></head><body style='margin:0;background:white'>" + tk.renderToSVG(1) + "</body></html>")
