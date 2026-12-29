"""
Prüfblätter „Lücken“: Zeichen, die in üblichen Klavier-, Lied- und Popnoten vorkommen und bis 0.1.13 als fehlend galten.
Aufruf wie make_notation_test.py: <ordner> [schrift …] → n_<blatt>_<schrift>.musicxml/.html
"""
import json
import re
import sys

import verovio
import make_notation_test as T
from make_notation_test import Q, note, first, word, direction, chord, tuplet, run, REST, HALVES, beams


def dyn(x): return direction(f"<dynamics>{x}</dynamics>", 1, "below")
def par(p): return note(p).replace("<accidental>", "<accidental parentheses='yes'>")
def rest(t, d): return f"<note><rest/><duration>{int(Q * d)}</duration><voice>1</voice><type>{t}</type><staff>1</staff></note>"


LV, TS, TE = "<tied type='let-ring'/>", "<tied type='start'/>", "<tied type='stop'/>"
def akkord(ps, t, nota=""): return "".join(note(p, t, nota=nota, chord=i > 0) for i, p in enumerate(ps))


SHEETS = {
    "klingen": [
        ("l.v. hohe Note", note("C5", "half") + note("G5", "half", nota=LV)), ("l.v. tiefe Note", note("G4", "half") + note("E4", "half", nota=LV)),
        ("l.v. Akkord", note("G5", "half") + akkord(["C5", "E5", "G5"], "half", LV)),
        ("l.v. vor Pause", note("A4", nota=LV) + rest("quarter", 1) + rest("half", 2)), ("Haltebogen", note("D5", "half") + note("B4", "half", nota=TS)),
        ("Ende Haltebogen, Bindebogen", note("B4", "half", nota=TE) + note("C5", nota="<slur type='start'/>") + note("E5", nota="<slur type='stop'/>")),
        ("Fermate Taktstrich", first(), "fermata"), ("Fermate auf letzter Note", note("C5") + note("E5") + note("D5") + note("B4", nota="<fermata/>")),
        ("Haltebogen ins Zeilenende", note("D5", "half") + note("F5", "half", nota=TS)), ("Haltebogen-Rest", note("F5", "half", nota=TE) + note("A4", "half")),
        ("Fermate Taktstrich nach Halber", note("D5", "half") + note("F5", "half"), "fermata"), ("l.v. Schlussakkord", akkord(["E4", "G4", "C5"], "whole", LV)),
    ],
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
    "summen": [
        (f"{z}/{n}", f"<attributes><time><beats>{z}</beats><beat-type>{n}</beat-type></time></attributes>" + "".join(run("eighth", int(k), 1) if n == 8 else note("C5") * int(k) for k in z.split("+")))
        for z, n in (("3+2", 8), ("2+3", 8), ("2+2+3", 8), ("5", 8), ("3+3+2", 8), ("3+2", 4), ("7", 8), ("4+3", 8), ("3", 4))
    ],
}
LEN = {"2+3/8": 2.5, "2+2+3/8": 3.5, "3+3+2/8": 4.0001, "3+2/4": 5, "4+3/8": 3.5, "3/4": 3, "6/8": 3, "Duole": 3, "Quartole": 3, "5/8": 2.5, "7/8": 3.5, "5/4": 5, "2/2": 4, "12/8": 6, "3+2/8": 2.5}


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
            if name == "klingen":   # Verovio lässt die Bögen aus MusicXML null lang: Ende selbst setzen
                lang = iter([1.4, 0.7, 1.1, 1.1, 1.1, 0.7, 3.2, 3.2, 3.2])
                mei = re.sub(r'(<lv [^>]*tstamp2="0m\+)([\d.]+)"', lambda m: f'{m[1]}{int(float(m[2])) + next(lang)}"', tk.getMEI())
                tk.loadData(mei)
            open(f"{out}/n_{name}_{font}.html", "w", encoding="utf-8").write(
                "<html><head><style>svg{width:2000px;height:auto;margin:40px}</style></head><body style='margin:0;background:white'>" + tk.renderToSVG(1) + "</body></html>")
