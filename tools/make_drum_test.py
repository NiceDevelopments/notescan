"""Prüfblätter Schlagzeug, Vierteltöne und Cluster: MusicXML und (über verovio) HTML zum Abfotografieren mit Chrome headless.
Aufruf: python tools/make_drum_test.py <ordner>
"""
import pathlib
import random
import sys

OUT = pathlib.Path(sys.argv[1])
OUT.mkdir(parents=True, exist_ok=True)
R = random.Random(3)
TYPE = {1: "16th", 2: "eighth", 4: "quarter", 8: "half", 16: "whole"}


def note(step, octave, dur, chord=False, head="", voice=1, alter=None, unp=True, stem="", beam=""):
    where = (f"<unpitched><display-step>{step}</display-step><display-octave>{octave}</display-octave></unpitched>" if unp else
             f"<pitch><step>{step}</step>{'' if alter is None else f'<alter>{alter}</alter>'}<octave>{octave}</octave></pitch>")
    acc = {0.5: "quarter-sharp", -0.5: "quarter-flat", 1.5: "three-quarters-sharp", -1.5: "three-quarters-flat", 1: "sharp", -1: "flat", 0: "natural"}.get(alter)
    return (f"<note>{'<chord/>' if chord else ''}{where}<duration>{dur}</duration><voice>{voice}</voice><type>{TYPE[dur]}</type>" + (f"<accidental>{acc}</accidental>" if acc else "") +
            (f"<stem>{stem}</stem>" if stem else "") + (f"<notehead>{head}</notehead>" if head else "") + (f'<beam number="1">{beam}</beam>' if beam else "") + "</note>")


def rest(dur, voice=1):
    return f"<note><rest/><duration>{dur}</duration><voice>{voice}</voice><type>{TYPE[dur]}</type></note>"


def score(measures, clef, name, breaks=4):
    out = [f'<?xml version="1.0" encoding="UTF-8"?><score-partwise version="4.0"><part-list><score-part id="P1"><part-name>{name}</part-name></score-part></part-list><part id="P1">']
    for i, m in enumerate(measures):
        new = '<print new-system="yes"/>' if i and i % breaks == 0 else ""
        head = f"<attributes><divisions>4</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>{clef}</attributes>" if i == 0 else ""
        out.append(f'<measure number="{i + 1}">{new}{head}{m}</measure>')
    return "".join(out) + "</part></score-partwise>"


PERC = "<clef><sign>percussion</sign><line>2</line></clef>"
TREBLE = "<clef><sign>G</sign><line>2</line></clef>"


def groove(kick, snare, hats="x" * 8, open_at=(), cym="G"):
    """Eine Stimme, wie in Schlagzeugheften üblich: Hi-Hat-Achtel mit Hals nach oben, Trommeln im selben Akkord."""
    out = ""
    for i in range(8):
        n = []
        if i in kick:
            n.append(("F", 4, ""))
        if i in snare:
            n.append(("C", 5, ""))
        n.append((cym, 5, "circle-x" if i in open_at else "x"))
        for k, (s, o, h) in enumerate(n):
            out += note(s, o, 2, k > 0, h, stem="up", beam=("begin" if i % 2 == 0 else "end") if k == 0 else "")
    return out


def fill():
    return "".join(note(s, o, 1, stem="up", beam=("begin", "continue", "continue", "end")[i % 4]) for i, (s, o) in enumerate([("C", 5)] * 4 + [("E", 5)] * 4 + [("D", 5)] * 4 + [("A", 4)] * 4))


def two_voices():
    up = "".join(note("G", 5, 2, head="x", stem="up", beam="begin" if i % 2 == 0 else "end") for i in range(8))
    down = "".join(note(*s, 4, voice=2, stem="down") for s in (("F", 4), ("C", 5), ("F", 4), ("C", 5)))
    return up + "<backup><duration>16</duration></backup>" + down


drums = [groove({0, 4}, {2, 6}), groove({0, 3, 4}, {2, 6}), groove({0, 4, 5}, {2, 6}, open_at={7}), fill(),
         two_voices(), two_voices(), groove({0, 4}, {2, 6}, cym="F"), note("F", 4, 4) + note("C", 5, 4) + note("F", 4, 4) + rest(4),
         note("A", 5, 4, head="x") + note("C", 5, 4) + note("D", 5, 4) + note("E", 5, 4), groove({0, 1, 4}, {2, 6}), fill(), note("F", 4, 8) + note("C", 5, 8)]
steps = [("G", 4), ("A", 4), ("B", 4), ("C", 5), ("D", 5), ("E", 5), ("F", 4), ("E", 4)]
alters = [0.5, -0.5, 1.5, -1.5, 1, -1]
quarter = ["".join(note(*steps[(i * 3 + k * 2) % 8], 4, alter=alters[(i + k * (1 + i % 3)) % 6], unp=False) for k in range(4)) for i in range(12)]
cluster = [note("C", 4, 4, unp=False, head="cluster") + note("G", 4, 4, True, "cluster", unp=False) + note("E", 4, 4, unp=False, head="cluster") + note("C", 5, 4, True, "cluster", unp=False)
           + note("F", 4, 8, unp=False, head="cluster") + note("D", 5, 8, True, "cluster", unp=False)]
FILES = {"drums": score(drums, PERC, "Drumset"), "viertel": score(quarter, TREBLE, "Violin"), "cluster": score(cluster, TREBLE, "Piano")}
for k, x in FILES.items():
    (OUT / f"{k}.musicxml").write_text(x, encoding="utf-8")

try:
    import verovio
except ImportError:
    sys.exit("ohne verovio nur MusicXML")
for k in ("drums", "viertel"):
    for font in ("Bravura", "Leland", "Petaluma"):
        tk = verovio.toolkit()
        tk.setOptions({"font": font, "scale": 60, "pageWidth": 3300, "pageHeight": 4600, "header": "none", "footer": "none", "breaks": "encoded", "adjustPageHeight": False})
        tk.loadData(FILES[k])
        (OUT / f"t_{k}_{font}.html").write_text('<html><body style="margin:60px 40px;background:#fff"><h1 style="text-align:center;font:44px serif">' +
                                                {"drums": "Groove Study", "viertel": "Quarter Tones"}[k] + "</h1>" + tk.renderToSVG(1) + "</body></html>", encoding="utf-8")
