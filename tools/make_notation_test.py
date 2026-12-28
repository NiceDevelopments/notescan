"""
Prüfblätter „alle Zeichen“: Jeder Takt der rechten Hand trägt genau ein Zeichen, die linke eine Ganze.
Aufruf: make_notation_test.py <ordner> [schrift …] → n_<blatt>_<schrift>.musicxml/.html und names.json (Takt → Zeichen);
danach mit Chrome headless aufnehmen (2100x2970).
"""
import json
import sys

import verovio

Q = 3360  # Teile je Viertel: durch 3, 5, 7 und 16 teilbar
TYPES = {"breve": 8, "whole": 4, "half": 2, "quarter": 1, "eighth": 1 / 2, "16th": 1 / 4, "32nd": 1 / 8, "64th": 1 / 16}
ACC = {"#": (1, "sharp"), "b": (-1, "flat"), "x": (2, "double-sharp"), "d": (-2, "flat-flat"), "n": (0, "natural")}


def note(p, t="quarter", art="", orn="", tech="", nota="", staff=1, chord=False, grace=None, tup=None, head="", beam="", lyric=""):
    dur = int(Q * TYPES[t] * (tup[1] / tup[0] if tup else 1))
    alter = f"<alter>{ACC[p[1]][0]}</alter>" if len(p) == 3 else ""
    s = "<note>"
    if grace is not None:
        s += "<grace slash='yes'/>" if grace else "<grace/>"
    s += "<chord/>" if chord else ""
    s += f"<pitch><step>{p[0]}</step>{alter}<octave>{p[-1]}</octave></pitch>"
    s += "" if grace is not None else f"<duration>{dur}</duration>"
    s += f"<voice>1</voice><type>{t}</type>"
    s += f"<accidental>{ACC[p[1]][1]}</accidental>" if len(p) == 3 else ""
    s += f"<time-modification><actual-notes>{tup[0]}</actual-notes><normal-notes>{tup[1]}</normal-notes></time-modification>" if tup else ""
    s += head + f"<staff>{staff}</staff>" + beam
    ly = f"<lyric number='1'><syllabic>single</syllabic><text>{lyric}</text></lyric>" if lyric else ""
    n = "".join(f"<{k}>{v}</{k}>" for k, v in (("articulations", art), ("ornaments", orn), ("technical", tech)) if v) + nota
    return s + (f"<notations>{n}</notations>" if n else "") + ly + "</note>"


REST = note("E5") + note("D5") + note("B4")
def first(**k): return note("C5", **k) + REST
def chord(nota): return note("C5", nota=nota) + note("E5", chord=True, nota=nota) + note("G5", chord=True, nota=nota) + REST
def direction(x, staff=1, pl="above"):
    return f"<direction placement='{pl}'><direction-type>{x}</direction-type><staff>{staff}</staff></direction>"
def word(t, staff=1, pl="above"): return direction(f"<words font-style='italic'>{t}</words>", staff, pl)
def beams(n, i, cnt=1):
    v = "begin" if i == 0 else "end" if i == n - 1 else "continue"
    return "".join(f"<beam number='{b + 1}'>{v}</beam>" for b in range(cnt))
def tuplet(n, m, t, cnt):
    ps = ["C5", "D5", "E5", "F5", "G5", "F5", "E5", "D5", "C5"]
    return "".join(note(ps[i % 9], t, tup=(n, m), beam=beams(n, i, cnt),
                        nota="<tuplet type='start' bracket='yes'/>" if i == 0 else "<tuplet type='stop'/>" if i == n - 1 else "") for i in range(n))
def run(t, n, cnt): return "".join(note(["C5", "D5", "E5", "F5"][i % 4], t, beam=beams(n, i, cnt)) for i in range(n))


HALVES = note("D5", "half")
SHEETS = {
    "verz": [
        ("Doppelschlag", first(orn="<turn/>")), ("Doppelschlag umgekehrt", first(orn="<inverted-turn/>")),
        ("Mordent (mit Strich)", first(orn="<mordent/>")), ("Pralltriller (ohne Strich)", first(orn="<inverted-mordent/>")),
        ("Triller", first(orn="<trill-mark/>")), ("Triller mit Wellenlinie", note("C5", "half", orn="<trill-mark/><wavy-line type='start'/>") + note("D5", "half", orn="<wavy-line type='stop'/>")),
        ("Triller mit ♯", first(orn="<trill-mark/><accidental-mark placement='above'>sharp</accidental-mark>")), ("Vorschlag durchgestrichen", note("D5", "eighth", grace=True) + first()),
        ("Vorschlag lang", note("D5", "eighth", grace=False) + first()), ("Zwei Vorschläge", note("D5", "16th", grace=False, beam=beams(2, 0, 2)) + note("E5", "16th", grace=False, beam=beams(2, 1, 2)) + first()),
        ("Arpeggio", chord("<arpeggiate/>")), ("Arpeggio abwärts", chord("<arpeggiate direction='down'/>")),
    ],
    "artik": [
        ("Tremolo 1 Strich", first(orn="<tremolo type='single'>1</tremolo>")), ("Tremolo 3 Striche", first(orn="<tremolo type='single'>3</tremolo>")),
        ("Tremolo zwei Noten", note("C5", "half", orn="<tremolo type='start'>3</tremolo>", tup=(2, 1)) + note("G5", "half", orn="<tremolo type='stop'>3</tremolo>", tup=(2, 1)) + HALVES),
        ("Fermate", first(nota="<fermata/>")), ("Zäsur", first(art="<caesura/>")), ("Atemzeichen", first(art="<breath-mark/>")),
        ("Glissando", note("C5", "half", nota="<glissando type='start' line-type='wavy'/>") + note("C6", "half", nota="<glissando type='stop'/>")),
        ("Keil", first(art="<staccatissimo/>")), ("Portato", first(art="<staccato/><tenuto/>")), ("Marcato", first(art="<strong-accent/>")),
        ("Fingerwechsel 4-3", first(tech="<fingering>4-3</fingering>")), ("Kreuzkopf", first(head="<notehead>x</notehead>")),
    ],
    "werte": [
        ("64stel", run("64th", 16, 4) + REST), ("Quintole", tuplet(5, 4, "16th", 2) + REST), ("Sextole", tuplet(6, 4, "16th", 2) + REST),
        ("Septole", tuplet(7, 4, "16th", 2) + REST), ("Duole auf 2 Viertel", tuplet(3, 2, "quarter", 0) + HALVES), ("Doppelkreuz", note("Cx5") + REST),
        ("Doppel-b", note("Ed5") + note("Dn5") + note("D5") + note("B4")), ("8va", direction("<octave-shift type='down' size='8'/>") + note("C6") + note("E6") + note("D6") + note("B5") + direction("<octave-shift type='stop' size='8'/>")),
        ("15ma", direction("<octave-shift type='down' size='15'/>") + note("C7") + note("E7") + note("D7") + note("B6") + direction("<octave-shift type='stop' size='15'/>")),
        ("Doppelstrich", first(), "light-light"), ("Strichpunktierter Taktstrich", first(), "dashed"), ("Hand über zwei Systeme", note("C5") + note("E3", staff=2) + note("D5") + note("G3", staff=2)),
    ],
    "form": [
        ("Einleitung", first()), ("Faulenzer %", "<attributes><measure-style><measure-repeat type='start'>1</measure-repeat></measure-style></attributes>" + first()),
        ("nach Faulenzer", "<attributes><measure-style><measure-repeat type='stop'/></measure-style></attributes>" + first()),
        ("8vb", direction("<octave-shift type='up' size='8'/>", 1, "below") + note("C4") + note("E4") + note("D4") + note("B3") + direction("<octave-shift type='stop' size='8'/>", 1, "below")),
        ("Fermate auf Pause", f"<note><rest/><duration>{Q}</duration><voice>1</voice><type>quarter</type><staff>1</staff><notations><fermata/></notations></note>" + REST),
        ("Doppelt punktiert", f"<note><pitch><step>C</step><octave>5</octave></pitch><duration>{Q * 7 // 4}</duration><voice>1</voice><type>quarter</type><dot/><dot/><staff>1</staff></note>" + note("D5", "16th") + HALVES),
        ("Triole Achtel", tuplet(3, 2, "eighth", 1) + REST), ("Schlüssel im Takt", note("C5") + note("E5") + "<attributes><clef number='1'><sign>F</sign><line>4</line></clef></attributes>" + note("D3") + note("B3")),
        ("zurück im Violinschlüssel", "<attributes><clef number='1'><sign>G</sign><line>2</line></clef></attributes>" + first()),
        ("Tonart D-Dur", "<attributes><key><fifths>2</fifths></key></attributes>" + first()), ("3/4-Takt", "<attributes><time><beats>3</beats><beat-type>4</beat-type></time></attributes>" + note("C5") + note("E5") + note("D5")),
        ("Brevis-Pause", note("D5", "half") + note("E5")),
    ],
    "tempo": [
        ("Swing als Wort", word("Swing") + run("eighth", 8, 1)), ("♩. = ♩", direction("<metronome><beat-unit>quarter</beat-unit><beat-unit-dot/><beat-unit>quarter</beat-unit></metronome>") + first()),
        ("rit. - - -", word("rit.") + direction("<dashes type='start' number='1'/>") + first()), ("a tempo", direction("<dashes type='stop' number='1'/>") + word("a tempo") + first()),
        ("cresc. - - -", word("cresc.", 1, "below") + direction("<dashes type='start' number='1'/>", 1, "below") + first()), ("f", direction("<dashes type='stop' number='1'/>", 1, "below") + direction("<dynamics><f/></dynamics>", 1, "below") + first()),
        ("Fermate eckig", first(nota="<fermata>square</fermata>")), ("Fermate spitz", first(nota="<fermata>angled</fermata>")), ("Zäsur", first(art="<caesura/>")),
        ("Straight", word("Straight 8ths") + run("eighth", 8, 1)), ("Zäsur am Ende", note("C5") + note("E5") + note("D5") + note("B4", art="<caesura/>")), ("Atemzeichen", note("C5") + note("E5", art="<breath-mark/>") + note("D5") + note("B4")),
    ],
    "druck": [
        ("m.d.", word("m.d.") + first(lyric="La")), ("m.s.", word("m.s.") + first(lyric="lu")), ("Fingerwechsel 5-1", first(tech="<fingering substitution='no'>5</fingering><fingering substitution='yes'>1</fingering>")),
        ("Doppelstrich", first(), "light-light"), ("gestrichelt", first(), "dashed"), ("punktiert", first(), "dotted"),
        ("Raute", first(head="<notehead>diamond</notehead>")), ("Schrägköpfe", "".join(note("B4", head="<notehead>slash</notehead>") for _ in range(4))), ("Kreuzköpfe", "".join(note(p, "eighth", head="<notehead>x</notehead>", beam=beams(4, i % 4)) for i, p in enumerate(["C5", "E5", "D5", "B4"] * 2))),
        ("Altschlüssel", "<attributes><clef number='1'><sign>C</sign><line>3</line></clef></attributes>" + note("C4") + note("E4") + note("D4") + note("B3")),
        ("Tenorschlüssel", "<attributes><clef number='1'><sign>C</sign><line>4</line></clef></attributes>" + note("C4") + note("E4") + note("D4") + note("B3")),
        ("Violinschlüssel", "<attributes><clef number='1'><sign>G</sign><line>2</line></clef></attributes>" + first()),
    ],
    "selten": [
        ("Abstrich", first(tech="<down-bow/>")), ("Aufstrich", first(tech="<up-bow/>")), ("Flageolett", first(tech="<harmonic/>")),
        ("gestopft", first(tech="<stopped/>")), ("Bartók-Pizzicato", first(tech="<snap-pizzicato/>")), ("Doppelzunge", first(tech="<double-tongue/>")),
        ("pizz.", word("pizz.") + first()), ("arco", word("arco") + first()), ("con sord.", word("con sord.") + first()),
        ("N.C.", "<harmony><root><root-step text=''>C</root-step></root><kind text='N.C.'>none</kind></harmony>" + first()), ("Spitze", first(tech="<toe/>")), ("Absatz", first(tech="<heel/>")),
    ],
    "pedal": [
        ("Ped. … *", direction("<pedal type='start' line='no' sign='yes'/>", 2, "below") + first() + direction("<pedal type='stop' line='no' sign='yes'/>", 2, "below")),
        ("Ped. ohne *", direction("<pedal type='start' line='no' sign='yes'/>", 2, "below") + first()),
        ("con Ped.", word("con Ped.", 2, "below") + first()), ("senza Ped.", word("senza Ped.", 2, "below") + first()), ("Ped. simile", word("Ped. simile", 2, "below") + first()),
        ("m.s.", word("m.s.") + first()), ("rf", direction("<dynamics><rf/></dynamics>", 1, "below") + first()), ("ffp", direction("<dynamics><fp/></dynamics>", 1, "below") + first()),
        ("meno mosso", word("meno mosso") + first()), ("poco rit.", word("poco rit.") + first()), ("Metronom", direction("<metronome><beat-unit>quarter</beat-unit><per-minute>120</per-minute></metronome>") + first()),
        ("Moderately", word("Moderately") + first()),
    ],
}


def build(bars, time="<time><beats>4</beats><beat-type>4</beat-type></time>"):
    ms = []
    for i, b in enumerate(bars):
        at = (f"<attributes><divisions>{Q}</divisions><key><fifths>0</fifths></key>{time}<staves>2</staves><clef number='1'><sign>G</sign><line>2</line></clef>"
              "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>") if i == 0 else ""
        br = "<print new-system='yes'/>" if i and i % 3 == 0 else ""
        bar = f"<barline location='right'><bar-style>{b[2]}</bar-style></barline>" if len(b) > 2 else "<barline location='right'><bar-style>light-heavy</bar-style></barline>" if i == len(bars) - 1 else ""
        ms.append(f"<measure number='{i + 1}'>{br}{at}{b[1]}<backup><duration>{4 * Q}</duration></backup><note><pitch><step>C</step><octave>3</octave></pitch>"
                  f"<duration>{4 * Q}</duration><voice>5</voice><type>whole</type><staff>2</staff></note>{bar}</measure>")
    return ("<?xml version='1.0' encoding='UTF-8'?><score-partwise version='3.1'><work><work-title>Zeichen</work-title></work><part-list><score-part id='P1'>"
            "<part-name>Piano</part-name></score-part></part-list><part id='P1'>" + "".join(ms) + "</part></score-partwise>")


if __name__ == "__main__":
    out = sys.argv[1]
    for font in sys.argv[2:] or ["Bravura", "Leland"]:
        for name, bars in SHEETS.items():
            xml = build(bars, "<time symbol='cut'><beats>2</beats><beat-type>2</beat-type></time>" if name == "verz" else "<time symbol='common'><beats>4</beats><beat-type>4</beat-type></time>")
            open(f"{out}/n_{name}_{font}.musicxml", "w", encoding="utf-8").write(xml)
            tk = verovio.toolkit()
            tk.setOptions({"pageWidth": 2100, "pageHeight": 2970, "scale": 55, "adjustPageHeight": True, "breaks": "encoded", "header": "auto", "font": font})
            tk.loadData(xml)
            open(f"{out}/n_{name}_{font}.html", "w", encoding="utf-8").write(
                "<html><head><style>svg{width:2000px;height:auto;margin:40px}</style></head><body style='margin:0;background:white'>" + tk.renderToSVG(1) + "</body></html>")
    json.dump({k: [b[0] for b in v] for k, v in SHEETS.items()}, open(f"{out}/names.json", "w", encoding="utf-8"), ensure_ascii=False)
