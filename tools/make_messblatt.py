"""Messblätter mit bekannter Wahrheit: zufällige, aber musikalisch übliche Stücke in sechs Satzarten und fünf Notenschriften,
dazu nachgebildete Handyfotos (f gewöhnlich, u unscharf und klein, k schräg und gewölbt, d dunkel mit Schatten).

make_messblatt.py setzen <ordner>            <name>.musicxml (Wahrheit) und .html; danach mit Chrome headless als <name>.png aufnehmen (2100x2970)
make_messblatt.py fotos <ordner> [name …]    <name>_f.jpg, _u.jpg, _k.jpg, _d.jpg
Vergleich: tools/cmp_mess.py"""
import glob
import os
import random
import sys

SLASH, GANZ = '<grace slash="yes"/>', ' measure="yes"'
STEP = "CDEFGAB"
TYP = {1: ("32nd", 0), 2: ("16th", 0), 3: ("16th", 1), 4: ("eighth", 0), 6: ("eighth", 1), 8: ("quarter", 0), 12: ("quarter", 1), 16: ("half", 0), 24: ("half", 1), 32: ("whole", 0)}
Q = 24   # Teilung je Viertel (Triolen gehen auf); TYP zählt in Achteln einer Viertel = 3 Teile
FONTS = ("Leipzig", "Bravura", "Leland", "Gootville", "Petaluma")


def alter(fifths, step):
    return 1 if step in "FCGDAEB"[:max(0, fifths)] else -1 if step in "BEADGCF"[:max(0, -fifths)] else 0


class Satz:
    def __init__(self, seed, fifths, beats, unit, staves):
        self.r = random.Random(seed); self.f = fifths; self.beats = beats; self.unit = unit; self.staves = staves
        self.len = beats * 32 // unit   # in Achteln einer Viertel (Viertel = 8)
        self.state = {}
        self.offen = {}

    def neuer_takt(self):
        self.state = {}

    def note(self, p, alt, dur, staff, voice, chord=False, beam="", stem="", tole=False, tie=(), extra="", grace=False):
        s, o = STEP[p % 7], p // 7
        k = (staff, p)
        sign = ""
        if self.state.get(k, alter(self.f, s)) != alt and "stop" not in tie:
            sign = f"<accidental>{ {-1: 'flat', 0: 'natural', 1: 'sharp'}[alt]}</accidental>"
            self.state[k] = alt
        typ, dots = TYP[dur]
        d = dur * 3 * 2 // 3 if tole else dur * 3
        ties = "".join(f'<tie type="{t}"/>' for t in tie)
        nota = "".join(f'<tied type="{t}"/>' for t in tie) + extra
        return (f"<note>{SLASH if grace else ''}{'<chord/>' if chord else ''}<pitch><step>{s}</step>{f'<alter>{alt}</alter>' if alt else ''}<octave>{o}</octave></pitch>"
                f"{'' if grace else f'<duration>{d}</duration>'}{ties}<voice>{voice}</voice><type>{typ}</type>{'<dot/>' * dots}{sign}"
                + ("<time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>" if tole else "")
                + (f"<stem>{stem}</stem>" if stem else "") + f"<staff>{staff}</staff>" + beam + (f"<notations>{nota}</notations>" if nota else "") + "</note>")

    def rest(self, dur, staff, voice, voll=False):
        typ, dots = TYP.get(dur, ("whole", 0))
        return f"<note><rest{GANZ if voll else ''}/><duration>{dur * 3}</duration><voice>{voice}</voice>" + ("" if voll else f"<type>{typ}</type>{'<dot/>' * dots}") + f"<staff>{staff}</staff></note>"

    def balken(self, stuecke, schlag):
        """stuecke: (Beginn, Dauer, Pause?, Tole?) → Balkenangaben je Note"""
        out = [""] * len(stuecke)
        gr = {}
        for i, (t, d, pause, _) in enumerate(stuecke):
            if not pause and d <= 6:
                gr.setdefault(t // schlag, []).append(i)
        for ids in gr.values():
            lauf = [[ids[0]]]
            for i in ids[1:]:
                (lauf[-1].append(i) if i == lauf[-1][-1] + 1 else lauf.append([i]))
            for l in lauf:
                if len(l) < 2:
                    continue
                for n, i in enumerate(l):
                    out[i] = f'<beam number="1">{"begin" if n == 0 else "end" if n == len(l) - 1 else "continue"}</beam>'
                kurz = [stuecke[i][1] <= 3 for i in l]
                for n, i in enumerate(l):
                    if kurz[n]:
                        vor, nach = n > 0 and kurz[n - 1], n < len(l) - 1 and kurz[n + 1]
                        out[i] += f'<beam number="2">{"continue" if vor and nach else "end" if vor else "begin" if nach else "backward hook" if n else "forward hook"}</beam>'
        return out

    def rhythmus(self, art):
        """Folge (Dauer, Pause?, Tole?) über den Takt"""
        z = 12 if self.unit == 8 and self.beats % 3 == 0 else 8
        muster = {
            "leicht": [[8]] * 5 + [[4, 4]] * 3 + [[16]] * 3 + [[12, 4]] * 1 + [[-8]],
            "mittel": [[8]] * 3 + [[4, 4]] * 4 + [[2, 2, 2, 2]] * 3 + [[4, 2, 2]] * 2 + [[2, 2, 4]] * 2 + [[6, 2]] * 2 + [[-4, 4]] * 2 + [[16]] + [[12, 4]] * 2 + [["t"]] * 2 + [[4, 8, 4]] + [[-8]],
            "dicht": [[8]] * 2 + [[4, 4]] * 3 + [[2, 2, 2, 2]] * 5 + [[4, 2, 2]] * 2 + [[6, 2]] * 2 + [["t"]] * 3 + [[-2, 2, 2, 2]] + [[4, -4]] + [[2, 4, 2]],
            "lead": [[8]] * 3 + [[4, 4]] * 4 + [[4, 8, 4]] * 4 + [[12, 4]] * 3 + [[-4, 4]] * 2 + [[-8]] + [[16]] * 2 + [["t"]],
        }[art] if z == 8 else {
            "leicht": [[12]] * 3 + [[8, 4]] * 4 + [[4, 4, 4]] * 3, "mittel": [[12]] * 2 + [[8, 4]] * 2 + [[4, 4, 4]] * 4 + [[4, 2, 2, 4]] * 2 + [[6, 2, 4]] * 2 + [[-4, 4, 4]],
            "dicht": [[2] * 6] * 3 + [[4, 4, 4]] * 2 + [[4, 2, 2, 2, 2]] * 2 + [[8, 2, 2]], "lead": [[12]] * 2 + [[8, 4]] * 4 + [[4, 4, 4]] * 3}[art]
        out, t = [], 0
        while t < self.len:
            m = self.r.choice(muster)
            n = 8 if m == ["t"] else sum(abs(x) for x in m)
            if t + n > self.len or (n == 16 and t % 16):
                continue
            out += [(4, False, True)] * 3 if m == ["t"] else [(abs(x), x < 0, False) for x in m]
            t += n
        return out

    def linie(self, art, staff, voice, lo, hi, vor, dreiklang, akkord=0.0, fremd=0.12, stem="", bogen=0.12, letzter=False, text=None, verz=0.0):
        """Eine Stimme über den ganzen Takt; liefert (xml, letzte Tonhöhe)."""
        rh = [(self.len, False, False)] if letzter and self.len in TYP else self.rhythmus(art)
        stk, t = [], 0
        for d, pause, tole in rh:
            stk.append((t, d, pause, tole)); t += d * 2 / 3 if tole else d
            t = round(t, 4)
        schlag = 12 if self.unit == 8 and self.beats % 3 == 0 else 8
        bm = self.balken([(int(a + 1e-3), b, c, e) for a, b, c, e in stk], schlag)
        xml = ""
        tn = 0
        p = vor
        for i, (a, d, pause, tole) in enumerate(stk):
            if pause:
                self.offen.pop((staff, voice), None)
                xml += self.rest(d, staff, voice); continue
            halt = self.offen.pop((staff, voice), None)
            if halt:
                toene = halt
            else:
                nah = [q for q in range(p - 4, p + 5) if lo <= q <= hi and (q != p or self.r.random() < 0.2)] or [min(max(p, lo), hi)]
                gut = [q for q in nah if STEP[q % 7] in dreiklang]
                p = self.r.choice(gut if gut and (a % 8 == 0 or self.r.random() < 0.5) else nah)
                alt = dreiklang.get(STEP[p % 7], alter(self.f, STEP[p % 7]))
                if self.r.random() < fremd * 0.5:
                    alt = self.r.choice([x for x in (-1, 0, 1) if x != alt])
                    if (STEP[p % 7], alt) in (("E", 1), ("B", 1), ("C", -1), ("F", -1)):
                        alt = 0
                toene = [(p, alt)]
                if self.r.random() < akkord:
                    for q in range(p - 2, p - 8, -1):
                        if STEP[q % 7] in dreiklang and q >= lo - 2 and len(toene) < 3 and toene[-1][0] - q >= 2:
                            toene.append((q, dreiklang[STEP[q % 7]]))
                    toene = toene[:self.r.choice([2, 3, 3])]
            haelt = not letzter and not tole and d >= 4 and self.r.random() < bogen * 0.6
            tie = (["stop"] if halt else []) + (["start"] if haelt else [])
            if haelt:
                self.offen[(staff, voice)] = toene
            for n, (q, al) in enumerate(sorted(toene)):
                ex = ""
                if n == 0:
                    if tole:
                        tn += 1
                        ex += '<tuplet type="start" bracket="no"/>' if tn % 3 == 1 else '<tuplet type="stop"/>' if tn % 3 == 0 else ""
                    if verz and not tole and self.r.random() < verz:
                        ex += "<articulations><" + self.r.choice(["staccato", "staccato", "accent", "tenuto"]) + "/></articulations>"
                x = self.note(q, al, d, staff, voice, n > 0, bm[i] if n == 0 else "", stem, tole, tie, ex)
                if text is not None and n == 0 and not halt:
                    x = x.replace("</note>", f"<lyric number='1'><syllabic>single</syllabic><text>{self.r.choice(text)}</text></lyric></note>")
                xml += x
        return xml, p


def dreiklang(fifths, stufe, dom=False):
    tonika = ("C", "G", "D", "A", "E", "B", "F", "C", "G", "D", "A", "E")[fifths % 12] if fifths >= 0 else ("F", "B", "E", "A", "D")[-fifths - 1]
    g = STEP.index(tonika) + stufe
    return {STEP[(g + k) % 7]: alter(fifths, STEP[(g + k) % 7]) for k in (0, 2, 4)}, g % 7


WORTE = "all the light will shine on down this road and we sing so high my heart can feel you now".split()
BASS = "<clef{n}><sign>F</sign><line>4</line></clef>"
VIOLIN = "<clef{n}><sign>G</sign><line>2</line></clef>"


def stueck(art, seed):
    r = random.Random(seed)
    f = r.choice([-4, -3, -2, -1, 0, 1, 2, 3, 4] if art != "leicht" else [-1, 0, 1, 2, -2])
    beats, unit = r.choice([(4, 4), (4, 4), (3, 4), (6, 8), (2, 4)])
    staves = 1 if art == "lead" else 2
    s = Satz(seed, f, beats, unit, staves)
    ntakt = {"leicht": 24, "mittel": 18, "zwei": 18, "dicht": 12, "lied": 12, "lead": 32}[art]
    je = {"leicht": 4, "mittel": 3, "zwei": 3, "dicht": 2, "lied": 3, "lead": 4}[art]
    takte, gesang = [], []
    a, b, c, d = 4 * 7 + 5, 4 * 7 + 5, 3 * 7, 4 * 7 + 6
    for i in range(ntakt):
        s.neuer_takt()
        if i == ntakt // 2 and art in ("mittel", "dicht", "lead") and i % je == 0:   # Tonartwechsel am Zeilenanfang
            s.f = f = max(-4, min(4, f + r.choice([-3, -2, 2, 3]))); wechsel = True
            s.offen.clear()
        else:
            wechsel = False
        stufe = 0 if i in (0, ntakt - 1) else r.choice([0, 3, 4, 5, 1, 4, 3])
        dr, grund = dreiklang(f, stufe)
        ende = i == ntakt - 1
        dyn = ""
        if staves == 2 and r.random() < 0.2:
            dyn = f"<direction placement='below'><direction-type><dynamics><{r.choice(['p', 'f', 'mf', 'mp'])}/></dynamics></direction-type><staff>1</staff></direction>"
        zurueck = f"<backup><duration>{s.len * 3}</duration></backup>"
        x = dyn
        if art == "lead":
            y, a = s.linie("lead", 1, 1, 4 * 7 + 1, 5 * 7 + 5, a, dr, bogen=0.3, letzter=ende)
            x += y
        elif art == "leicht":
            y, a = s.linie("leicht", 1, 1, 4 * 7, 5 * 7 + 4, a, dr, letzter=ende); x += y + zurueck
            y, c = s.linie("leicht", 2, 5, 2 * 7 + 4, 4 * 7, c, dr, akkord=0.4 if seed % 2 else 0, letzter=ende); x += y
        else:
            rart = "dicht" if art == "dicht" else "leicht" if art == "lied" else "mittel"
            if art == "zwei":
                y, a = s.linie("mittel", 1, 1, 5 * 7, 6 * 7, max(a, 35), dr, stem="up", letzter=ende); x += y + zurueck
                y, b = s.linie("leicht", 1, 2, 4 * 7, 4 * 7 + 5, min(b, 33), dr, stem="down", letzter=ende); x += y + zurueck
            else:
                y, a = s.linie(rart, 1, 1, 4 * 7, 6 * 7 + (1 if art == "dicht" else -2), a, dr, akkord={"dicht": 0.45, "lied": 0.6}.get(art, 0.15), letzter=ende, verz=0.12); x += y + zurueck
            tief = [q for q in range(2 * 7 - 2, 4 * 7) if q % 7 == grund]
            if r.random() < 0.55 and not ende and not s.offen.get((2, 5)):   # gebrochener Dreiklang
                w = r.choice(tief[:2]); folge = [w, w + 4, w + 7, w + 4] if r.random() < 0.5 else [w, w + 2, w + 4, w + 2]
                n = s.len // 4; ids = [folge[k % 4] for k in range(n)] if s.len % 12 or unit == 4 else [[w, w + 2, w + 4][k % 3] for k in range(n)]
                bm = s.balken([(k * 4, 4, False, False) for k in range(n)], 12 if unit == 8 else 16)
                x += "".join(s.note(q, dr.get(STEP[q % 7], alter(f, STEP[q % 7])), 4, 2, 5, beam=bm[k]) for k, q in enumerate(ids))
            else:
                y, c = s.linie("leicht" if art != "dicht" else "mittel", 2, 5, 2 * 7 - 2, 4 * 7 + 1, c, dr, akkord=0.5, letzter=ende); x += y
        at = ""
        if i == 0 or wechsel:
            cl = VIOLIN.format(n=" number='1'") + BASS.format(n=" number='2'") if staves == 2 else VIOLIN.format(n="")
            at = f"<attributes>{f'<divisions>{Q}</divisions>' if i == 0 else ''}<key><fifths>{f}</fifths></key>" + (f"<time><beats>{beats}</beats><beat-type>{unit}</beat-type></time>{f'<staves>{staves}</staves>' if staves > 1 else ''}{cl}" if i == 0 else "") + "</attributes>"
        br = "<print new-system='yes'/>" if i and i % je == 0 else ""
        bar = "<barline location='right'><bar-style>light-heavy</bar-style></barline>" if ende else ""
        takte.append(f"<measure number='{i + 1}'>{br}{at}{x}{bar}</measure>")
        if art == "lied":
            alt = s.state; s.state = {}
            y, d = s.linie("leicht", 1, 9, 4 * 7 + 1, 5 * 7 + 3, d, dr, bogen=0, letzter=ende, text=WORTE)
            s.state = alt
            gesang.append(f"<measure number='{i + 1}'>{br}{at.split('<staves>')[0] + VIOLIN.format(n='') + '</attributes>' if at else ''}{y}{bar}</measure>")
    # Teilung: eine Viertel = 24 Teile, die Dauern oben sind mal 3 gerechnet (Viertel 8 → 24)
    kopf = "<?xml version='1.0' encoding='UTF-8'?><score-partwise version='3.1'><part-list>"
    if art == "lied":
        return kopf + "<score-part id='P1'><part-name>Voice</part-name></score-part><score-part id='P2'><part-name>Piano</part-name></score-part></part-list><part id='P1'>" + "".join(gesang) + "</part><part id='P2'>" + "".join(takte) + "</part></score-partwise>"
    return kopf + "<score-part id='P1'><part-name></part-name></score-part></part-list><part id='P1'>" + "".join(takte) + "</part></score-partwise>"


ARTEN = ("leicht", "mittel", "zwei", "dicht", "lied", "lead")


def setzen(ziel, runden=2):
    import verovio
    os.makedirs(ziel, exist_ok=True)
    for i in range(runden * len(ARTEN)):
        art = ARTEN[i % len(ARTEN)]; font = FONTS[(i + i // len(ARTEN)) % len(FONTS)]
        name = f"m{i:02d}_{art}_{font}"
        xml = stueck(art, 1000 + i)
        open(f"{ziel}/{name}.musicxml", "w", encoding="utf-8").write(xml)
        tk = verovio.toolkit()
        tk.setOptions({"pageWidth": 2100, "pageHeight": 9000, "scale": 50, "adjustPageHeight": True, "header": "none", "footer": "none", "breaks": "encoded", "spacingSystem": 8,
                       "spacingStaff": 10 if art != "lead" else 8, "font": font, "smuflTextFont": "embedded"})
        tk.loadData(xml)
        open(f"{ziel}/{name}.svg", "w", encoding="utf-8").write(tk.renderToSVG(1))
        open(f"{ziel}/{name}.html", "w", encoding="utf-8").write(
            f'<meta charset="utf-8"><body style="margin:0;width:2100px;height:2970px;background:#fff"><h1 style="position:absolute;top:70px;width:2100px;text-align:center;font:60px Georgia">Exercise {i + 1}</h1>'
            f'<img src="{name}.svg" style="position:absolute;left:150px;top:240px;width:1800px;max-height:2640px;object-fit:contain;object-position:top"></body>')


def foto(png, art, seed):
    import cv2
    import numpy as np
    rng = np.random.default_rng(seed)
    W, H, rand = {"f": (2400, 3200, 60), "u": (1500, 2000, 40), "k": (2400, 3200, 130), "d": (1900, 2533, 50)}[art]
    page = cv2.imread(png).astype(np.float32) / 255
    ph, pw = page.shape[:2]
    paper = page * np.array([0.93, 0.96, 0.975], np.float32) + rng.normal(0, .008, page.shape).astype(np.float32)
    grad = {"f": 0.8, "u": 1.2, "k": 3.8, "d": 1.5}[art] * rng.choice([-1, 1]) * rng.uniform(0.8, 1.1)
    cs, sn = np.cos(np.radians(grad)), np.sin(np.radians(grad))
    ecken = np.float32([[-pw / 2, -ph / 2], [pw / 2, -ph / 2], [pw / 2, ph / 2], [-pw / 2, ph / 2]]) @ np.float32([[cs, sn], [-sn, cs]])
    m = np.abs(ecken).max(0)
    sc = min((W / 2 - rand) / m[0], (H / 2 - rand) / m[1])
    kipp = {"f": 0.012, "u": 0.015, "k": 0.045, "d": 0.02}[art] * W
    dst = np.float32(ecken * sc + [W / 2, H / 2] + rng.uniform(-kipp, kipp, (4, 2)))
    M = cv2.getPerspectiveTransform(np.float32([[0, 0], [pw, 0], [pw, ph], [0, ph]]), dst)
    glatt = cv2.GaussianBlur(paper, (0, 0), max(0.1, 0.45 * pw / (W - 2 * rand)))
    warp = cv2.warpPerspective(glatt, M, (W, H), flags=cv2.INTER_CUBIC)
    mask = cv2.warpPerspective(np.ones((ph, pw), np.float32), M, (W, H))
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    wo = {"f": 0.004, "u": 0.004, "k": 0.012, "d": 0.006}[art] * W
    dy = (wo * np.sin(np.pi * (x / W) * (1.6 if art == "k" else 1))).astype(np.float32)
    warp = cv2.remap(warp, x, y - dy, cv2.INTER_LINEAR); mask = cv2.remap(mask, x, y - dy, cv2.INTER_LINEAR)
    grund = np.dstack([np.full((H, W), v, np.float32) for v in (0.30, 0.34, 0.38)]) + cv2.resize(cv2.GaussianBlur(rng.normal(0, 1, (H // 8, W // 8)).astype(np.float32), (0, 0), 5), (W, H))[..., None] * 0.1
    img = grund * (1 - mask[..., None]) + warp * mask[..., None]
    licht = 1.03 - {"f": 0.15, "u": 0.2, "k": 0.25, "d": 0.45}[art] * (x / W * 0.6 + y / H * 0.6)
    if art in "dk":   # Schatten der Hand: weiche Kante quer übers Blatt
        k = (x / W - 0.55) * 9 + (y / H - 0.4) * 5
        licht = licht * (1 - (0.42 if art == "d" else 0.25) / (1 + np.exp(-k)))
    img = img * licht[..., None]
    img = cv2.GaussianBlur(img, (0, 0), {"f": 0.9, "u": 1.5, "k": 1.0, "d": 1.1}[art])
    if art == "u":   # leicht verwackelt
        n = 5; ker = np.zeros((n, n), np.float32); ker[np.arange(n), np.arange(n)] = 1 / n
        img = cv2.filter2D(img, -1, ker)
    img += rng.normal(0, {"f": .012, "u": .02, "k": .014, "d": .03}[art], img.shape).astype(np.float32)
    return np.clip(img * 255, 0, 255).astype(np.uint8)


if __name__ == "__main__":
    if sys.argv[1] == "setzen":
        setzen(sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 2)
    else:
        import cv2
        for f in sorted(glob.glob(sys.argv[2] + "/m*.png")):
            name = os.path.basename(f)[:-4]
            if sys.argv[3:] and name not in sys.argv[3:]:
                continue
            for k, art in enumerate("fukd"):
                cv2.imwrite(f"{sys.argv[2]}/{name}_{art}.jpg", foto(f, art, 10 * int(name[1:3]) + k), [cv2.IMWRITE_JPEG_QUALITY, 88])
