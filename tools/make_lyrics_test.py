"""Pruefblaetter Liedtext + Akkordsymbole: „Stille Nacht“ (gemeinfrei).
  en   = Liederbuch: ein System, drei Strophen untereinander, Akkorde darueber
  de   = Chorsatz: zwei Systeme, eine Strophe dazwischen, Akkorde darueber
Aufruf: make_lyrics_test.py <ordner>, dann <name>.html mit Chrome headless aufnehmen (2100x2970).
Soll: <name>.musicxml (auch Testdatei app/src/test/resources/lyrics)."""
import sys, verovio
D = {"q": 4, "e": 2, "s": 1, "h": 8}
T = {"q": "quarter", "e": "eighth", "s": "16th", "h": "half"}
M = ["G4e. A4s G4e E4q.", "G4e. A4s G4e E4q.", "D5q D5e B4q.", "C5q C5e G4q.", "A4q A4e C5e. B4s A4e", "G4e. A4s G4e E4q.",
     "A4q A4e C5e. B4s A4e", "G4e. A4s G4e E4q.", "D5q D5e F5e. D5s B4e", "C5q. E5q.", "C5e G4e E4e G4e. F4s D4e", "C4h."]
B = ["C3q. C3q.", "C3q. C3q.", "G3q. G2q.", "C3q. C3q.", "F3q. F3q.", "C3q. C3q.", "F3q. F3q.", "C3q. C3q.", "G2q. G2q.", "C3q. C3q.", "C3q. G2q.", "C3h."]
C = {0: [(0, "C")], 2: [(0, "G")], 3: [(0, "C")], 4: [(0, "F")], 5: [(0, "C")], 6: [(0, "F")], 7: [(0, "C")], 8: [(0, "G7")], 9: [(0, "C"), (6, "Am")], 10: [(0, "C"), (6, "G7")], 11: [(0, "C")]}
EN = ["Si- _ lent night,|Ho- _ ly night,|All is calm,|All is bright|Round yon Vir- _ gin|Moth- er and Child,|Ho- ly In- fant so|ten- der and mild,|Sleep in heav- en- ly|peace, _|Sleep in heav- en- _ ly|peace.",
      "Si- _ lent night,|Ho- _ ly night,|Shep- herds quake|at the sight,|Glo- ries stream _ from|heav- en a- far,|Heav'n- ly hosts _ sing|Al- le- lu- ia;|Christ the Sav- ior is|born, _|Christ the Sav- ior _ is|born.",
      "Si- _ lent night,|Ho- _ ly night,|Son of God,|love's pure light|Ra- diant beams _ from|Thy ho- ly face,|With the dawn _ of|deem- _ ing grace,|Je- sus, Lord, at Thy|birth, _|Je- sus, Lord, at _ Thy|birth."]
DE = ["Stil- _ le Nacht,|hei- li- ge Nacht!|Al- les schläft,|ein- sam wacht|nur das trau- te hoch-|hei- li- ge Paar.|Hol- der Kna- be im|lo- cki- gen Haar,|schlaf in himm- li- scher|Ruh, _|schlaf in himm- li- _ scher|Ruh."]

def notes(m, i, verses, staff, voice, two):
    out = ""
    for k, tok in enumerate(m[i].split()):
        p, o, t, dot = tok[0], tok[1], tok[2], tok.endswith(".")
        dur = D[t] * 3 // 2 if dot else D[t]
        ly = ""
        for v, text in enumerate(verses):
            w = text.split("|")[i].split()
            if k < len(w) and w[k] != "_":
                before = [x for x in " ".join(text.split("|")[:i] + [" ".join(w[:k])]).split() if x != "_"]
                was = bool(before) and before[-1].endswith("-")
                go = w[k].endswith("-")
                syl = ("middle" if go else "end") if was else ("begin" if go else "single")
                num = f"{v + 1}. " if i == 0 and k == 0 and len(verses) > 1 else ""
                ly += f'<lyric number="{v + 1}"><syllabic>{syl}</syllabic><text>{num}{w[k].rstrip("-")}</text></lyric>'
        out += (f"<note><pitch><step>{p}</step><octave>{o}</octave></pitch><duration>{dur}</duration><voice>{voice}</voice><type>{T[t]}</type>{'<dot/>' if dot else ''}"
                f"{f'<staff>{staff}</staff>' if two else ''}{ly}</note>")
    return out

def harm(i):
    out = ""
    for off, c in C.get(i, []):
        kind = {"7": "dominant", "m": "minor", "": "major"}[c[1:]]
        out += f'<harmony><root><root-step>{c[0]}</root-step></root><kind text="{c[1:]}">{kind}</kind><offset>{off}</offset></harmony>'
    return out

def build(name, title, verses, two, folder):
    ms = ""
    for i in range(12):
        at = ("<attributes><divisions>4</divisions><key><fifths>0</fifths></key><time><beats>6</beats><beat-type>8</beat-type></time>"
              + ("<staves>2</staves>" if two else "") + '<clef number="1"><sign>G</sign><line>2</line></clef>'
              + ('<clef number="2"><sign>F</sign><line>4</line></clef>' if two else "") + "</attributes>") if i == 0 else ""
        brk = '<print new-system="yes"/>' if i and i % 3 == 0 else ""
        low = "<backup><duration>12</duration></backup>" + notes(B, i, [], 2, 5, True) if two else ""
        ms += f'<measure number="{i + 1}">{brk}{at}{harm(i)}{notes(M, i, verses, 1, 1, two)}{low}</measure>'
    xml = f'<?xml version="1.0" encoding="UTF-8"?><score-partwise version="3.1"><part-list><score-part id="P1"><part-name></part-name></score-part></part-list><part id="P1">{ms}</part></score-partwise>'
    plain = xml
    for v in range(1, 4): plain = plain.replace(f"<text>{v}. ", "<text>")
    open(f"{folder}/{name}.musicxml", "w", encoding="utf-8").write(plain)
    tk = verovio.toolkit()
    tk.setOptions({"pageWidth": 2000, "pageHeight": 6000, "scale": 50, "adjustPageHeight": True, "header": "none", "footer": "none", "breaks": "encoded", "spacingSystem": 8})
    tk.loadData(xml)
    open(f"{folder}/{name}.svg", "w", encoding="utf-8").write(tk.renderToSVG(1))
    open(f"{folder}/{name}.html", "w", encoding="utf-8").write(
        f'<meta charset="utf-8"><body style="margin:0;width:2100px;height:2970px;background:#fff"><h1 style="position:absolute;top:110px;width:2100px;text-align:center;font:64px Georgia">{title}</h1>'
        f'<img src="{name}.svg" style="position:absolute;left:180px;top:300px;width:1740px"></body>')

build("en", "Silent Night", EN, False, sys.argv[1])
build("de", "Stille Nacht", DE, True, sys.argv[1])
