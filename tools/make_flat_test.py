"""Prüfblätter für Vorzeichen in Klaviernoten und ♭ in Akkordsymbolen (Rückmeldung aus dem Musiker-Board, 27.12.2026:
leichte Klavierfassung, einzelne ♭ vor Noten fehlten, „B♭“ wurde als Akkord „B“ gelesen).
Zufällig, aber fest (Startwert): a-Moll/C-Dur/G-Dur/d-Moll mit leiterfremden Akkorden, Melodie rechts, Akkorde oder Achtel links.
Aufruf: make_flat_test.py <ordner>  → f_<schrift>_<nr>.musicxml (Soll) und .html; dann mit Chrome headless aufnehmen (2100x2970).
Vergleich: tools/cmp_flat.py"""
import random
import sys

import verovio

STEP = "CDEFGAB"
CHORDS = {  # Töne von unten: (Stufe, Versetzung)
    "Am": ("A", 0, "C", 0, "E", 0), "Dm": ("D", 0, "F", 0, "A", 0), "Bb": ("B", -1, "D", 0, "F", 0), "E7": ("E", 0, "G", 1, "B", 0),
    "F": ("F", 0, "A", 0, "C", 0), "Gm": ("G", 0, "B", -1, "D", 0), "A7": ("A", 0, "C", 1, "E", 0), "Eb": ("E", -1, "G", 0, "B", -1),
    "Ab": ("A", -1, "C", 0, "E", -1), "C": ("C", 0, "E", 0, "G", 0), "Bdim": ("B", 0, "D", 0, "F", 0), "B7": ("B", 0, "D", 1, "F", 1),
    "Bbmaj7": ("B", -1, "D", 0, "A", 0), "Bb/D": ("D", 0, "F", 0, "B", -1), "D7": ("D", 0, "F", 1, "A", 0), "G": ("G", 0, "B", 0, "D", 0),
    "Fm": ("F", 0, "A", -1, "C", 0), "Db": ("D", -1, "F", 0, "A", -1), "Eb7": ("E", -1, "G", 0, "D", -1),
    "Cm": ("C", 0, "E", -1, "G", 0), "G7": ("G", 0, "B", 0, "F", 0), "C7": ("C", 0, "E", 0, "B", -1), "Bbm": ("B", -1, "D", -1, "F", 0),
    "Gb": ("G", -1, "B", -1, "D", -1), "Ab7": ("A", -1, "C", 0, "G", -1), "Gm/Bb": ("B", -1, "D", 0, "G", 0), "Bb7": ("B", -1, "D", 0, "A", -1),
    "Ebm": ("E", -1, "G", -1, "B", -1),
}
KIND = {"": "major", "m": "minor", "7": "dominant", "dim": "diminished", "maj7": "major-seventh"}
PLAN = [  # Tonart und Akkordfolge: 18 Takte, 6 Zeilen
    (0, "Am Dm Bb E7 Am Bb/D E7 Am F Bb Gm A7 Dm Bdim Bbmaj7 E7 Eb Am"),
    (0, "C Fm C Ab Eb Bb C B7 Am Ab Db G C Eb7 Ab Bb Fm C"),
    (1, "G Eb C Bb G B7 Gm D7 F Bb Eb Am D7 Gm Ab D7 C G"),
    (-1, "Dm Gm Eb A7 Dm Ab Gm Bb E7 A7 Db Dm Fm C Eb Bb/D A7 Dm"),
]
KEYS = [  # „make_flat_test.py <ordner> tonarten“: g-, c-, f-, b-Moll, Des-Dur (Dateien t_…)
    (-2, "Gm Cm D7 Gm Bb Eb Cm D7 Gm Gm/Bb F Bb Eb Ab D7 G7 Cm Gm"),
    (-3, "Cm Fm G7 Cm Ab Bb Eb G7 Cm Db Bb/D Gm Ab D7 Gm C7 Fm Cm"),
    (-4, "Fm Bbm C7 Fm Db Eb Ab C7 Fm Gm C7 G Ab Bb Eb7 Ab C7 Fm"),
    (-5, "Bbm Ebm F Bbm Gb Ab Db F Bbm C7 F Bb7 Ebm Ab7 Db G7 F Bbm"),
]


def key_alter(fifths, step):
    return 1 if step in "FCGDAEB"[:max(0, fifths)] else -1 if step in "BEADGCF"[:max(0, -fifths)] else 0


def harmony(name):
    base, _, bass = name.partition("/")
    root, rest = base[0], base[1:]
    alter = -1 if rest.startswith("b") else 0
    rest = rest[1:] if alter else rest
    b = f"<bass><bass-step>{bass[0]}</bass-step>{'<bass-alter>-1</bass-alter>' if bass[1:] else ''}</bass>" if bass else ""
    return (f"<harmony><root><root-step>{root}</root-step>{'<root-alter>-1</root-alter>' if alter else ''}</root>"
            f"<kind text='{rest}'>{KIND[rest]}</kind>{b}</harmony>")


def build(rng, fifths, chords, fingers):
    ms = []
    acc_name = {-1: "flat", 0: "natural", 1: "sharp"}
    prev = 4 * 7 + 6  # H4
    for i, name in enumerate(chords.split()):
        t = CHORDS[name]
        tones = [(t[k], t[k + 1]) for k in (0, 2, 4)]
        state = {}

        def note(step, octv, alter, dur, typ, staff, chord=False, finger=None):
            k = (staff, step, octv)
            sign = ""
            if state.get(k, key_alter(fifths, step)) != alter:
                sign = f"<accidental>{acc_name[alter]}</accidental>"
                state[k] = alter
            f = f"<notations><technical><fingering>{finger}</fingering></technical></notations>" if finger else ""
            return (f"<note>{'<chord/>' if chord else ''}<pitch><step>{step}</step>{f'<alter>{alter}</alter>' if alter else ''}<octave>{octv}</octave></pitch>"
                    f"<duration>{dur}</duration><voice>{1 if staff == 1 else 5}</voice><type>{typ}</type>{sign}<staff>{staff}</staff>{f}</note>")

        alters = {s: a for s, a in tones}
        right = ""
        left = 8
        while left > 0:
            dur = rng.choice([1, 2, 2, 2, 4] if left >= 4 else [1, 2, 2] if left >= 2 else [1])
            if left % 2:
                dur = 1
            # nächster Akkordton in der Nähe, manchmal Nachbarton
            near = [p for p in range(prev - 4, prev + 5) if 4 * 7 + 2 <= p <= 5 * 7 + 5 and (STEP[p % 7] in alters or rng.random() < 0.25) and p != prev]
            p = rng.choice(near or [4 * 7 + 6])
            prev = p
            s = STEP[p % 7]
            right += note(s, p // 7, alters.get(s, key_alter(fifths, s)), dur, {1: "eighth", 2: "quarter", 4: "half"}[dur], 1, finger=rng.randint(1, 5) if fingers and rng.random() < 0.5 else None)
            left -= dur
        low = [(s, 3 if k == 0 and STEP.index(s) < 4 else 2 if k == 0 else 3, a) for k, (s, a) in enumerate(tones)]
        for k in (1, 2):  # aufsteigend stapeln
            s, o, a = low[k]
            while o * 7 + STEP.index(s) <= low[k - 1][1] * 7 + STEP.index(low[k - 1][0]):
                o += 1
            low[k] = (s, o, a)
        if rng.random() < 0.5:
            leftn = "".join("".join(note(s, o, a, 4, "half", 2, chord=k > 0) for k, (s, o, a) in enumerate(low)) for _ in (0, 1))
        else:
            leftn = "".join(note(*low[k], 1, "eighth", 2) for k in (0, 1, 2, 1, 0, 1, 2, 1))
        at = ""
        if i == 0:
            at = (f"<attributes><divisions>2</divisions><key><fifths>{fifths}</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><staves>2</staves>"
                  "<clef number='1'><sign>G</sign><line>2</line></clef><clef number='2'><sign>F</sign><line>4</line></clef></attributes>")
        br = "<print new-system='yes'/>" if i and i % 3 == 0 else ""
        ms.append(f"<measure number='{i + 1}'>{br}{at}{harmony(name)}{right}<backup><duration>8</duration></backup>{leftn}</measure>")
    return ("<?xml version='1.0' encoding='UTF-8'?><score-partwise version='3.1'><part-list><score-part id='P1'><part-name></part-name></score-part></part-list>"
            "<part id='P1'>" + "".join(ms) + "</part></score-partwise>")


for n, font in enumerate(("Leipzig", "Bravura", "Leland", "Petaluma")):
    keys = "tonarten" in sys.argv[2:]
    for j, (fifths, chords) in enumerate(KEYS if keys else PLAN):
        name = f"{'t' if keys else 'f'}_{font}_{j}"
        xml = build(random.Random(100 * n + j), fifths, chords, fingers=j % 2 == 1)
        open(f"{sys.argv[1]}/{name}.musicxml", "w", encoding="utf-8").write(xml)
        tk = verovio.toolkit()
        tk.setOptions({"pageWidth": 2100, "pageHeight": 6000, "scale": 50, "adjustPageHeight": True, "header": "none", "footer": "none", "breaks": "encoded",
                       "spacingSystem": 6, "font": font})
        tk.loadData(xml)
        open(f"{sys.argv[1]}/{name}.svg", "w", encoding="utf-8").write(tk.renderToSVG(1))
        open(f"{sys.argv[1]}/{name}.html", "w", encoding="utf-8").write(
            f'<meta charset="utf-8"><body style="margin:0;width:2100px;height:2970px;background:#fff"><h1 style="position:absolute;top:90px;width:2100px;text-align:center;font:60px Georgia">Study No. {4 * n + j + 1}</h1>'
            f'<img src="{name}.svg" style="position:absolute;left:150px;top:260px;width:1800px;max-height:2600px;object-fit:contain;object-position:top"></body>')
