"""
Prüfblätter mit Tabulatur und Griffbildern: make_tab_test.py <ordner> [schrift …] → t_<blatt>_<schrift>.html/.musicxml
gt = Gitarre mit Notenzeile und TAB darunter, tab = nur TAB, griff = Gesang + Klavier mit Griffbildern über den Akkorden.
"""
import re
import sys

import verovio

Q = 4
SAITEN = {1: 64, 2: 59, 3: 55, 4: 50, 5: 45, 6: 40}
STEP = [("C", 0), ("C", 1), ("D", 0), ("D", 1), ("E", 0), ("F", 0), ("F", 1), ("G", 0), ("G", 1), ("A", 0), ("A", 1), ("B", 0)]
# je Takt Viertel: Liste von (Saite, Bund)
TAKTE = [[[(5, 3)], [(3, 0)], [(2, 1)], [(3, 0)]], [[(5, 0)], [(3, 2)], [(2, 1)], [(3, 2)]], [[(4, 3)], [(3, 2)], [(2, 1)], [(1, 1)]], [[(6, 3)], [(4, 0)], [(3, 0)], [(2, 0)]],
         [[(5, 3), (4, 2), (3, 0), (2, 1)], [(1, 0)], [(1, 3)], [(1, 0)]], [[(2, 5)], [(2, 3)], [(2, 1)], [(3, 2)]], [[(4, 12)], [(3, 12)], [(2, 13)], [(1, 12)]], [[(5, 3)], [(4, 2)], [(3, 0)], [(2, 1)]]]


def noten(takt, staff, tab, voice):
    out = ""
    for griff in takt:
        for i, (s, b) in enumerate(griff):
            m = SAITEN[s] + b + (0 if tab else 12)   # Gitarre: eine Oktave höher notiert (ohne <transpose>, damit das Bild stimmt)
            st, al = STEP[m % 12]
            out += "<note>" + ("<chord/>" if i else "") + f"<pitch><step>{st}</step>" + (f"<alter>{al}</alter>" if al else "") + f"<octave>{m // 12 - 1}</octave></pitch><duration>{Q}</duration><voice>{voice}</voice><type>quarter</type><staff>{staff}</staff>"
            out += (f"<notations><technical><string>{s}</string><fret>{b}</fret></technical></notations>" if tab else "") + "</note>"
    return out


def gitarre(mit):
    ms = ""
    details = "<staff-details{}><staff-lines>6</staff-lines>" + "".join(f"<staff-tuning line='{i + 1}'><tuning-step>{s}</tuning-step><tuning-octave>{o}</tuning-octave></staff-tuning>" for i, (s, o) in enumerate((("E", 2), ("A", 2), ("D", 3), ("G", 3), ("B", 3), ("E", 4)))) + "</staff-details>"
    for i, t in enumerate(TAKTE):
        at = ""
        if i == 0:
            cl = ("<staves>2</staves><clef number='1'><sign>G</sign><line>2</line></clef><clef number='2'><sign>TAB</sign><line>5</line></clef>" + details.format(" number='2'")) if mit else ("<clef><sign>TAB</sign><line>5</line></clef>" + details.format(""))
            at = f"<attributes><divisions>{Q}</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>{cl}</attributes>"
        n = noten(t, 1, not mit, 1) + (f"<backup><duration>{4 * Q}</duration></backup>" + noten(t, 2, True, 5) if mit else "")
        ms += f"<measure number='{i + 1}'>{'<print new-system=' + chr(39) + 'yes' + chr(39) + '/>' if i and i % 2 == 0 else ''}{at}{n}</measure>"
    return ("<?xml version='1.0' encoding='UTF-8'?><score-partwise version='3.1'><work><work-title>Gitarre</work-title></work><part-list><score-part id='P1'><part-name>Guitar</part-name></score-part></part-list><part id='P1'>" + ms + "</part></score-partwise>")


GRIFFE = {"C": (0, 1, 0, 2, 3, -1), "Am": (0, 1, 2, 2, 0, -1), "F": (1, 1, 2, 3, 3, 1), "G": (3, 0, 0, 0, 2, 3)}   # hohe bis tiefe Saite


def klavierlied(klavier=True):
    P = lambda s, o, t, d, st, v, ch="": f"<note>{ch}<pitch><step>{s}</step><octave>{o}</octave></pitch><duration>{d}</duration><voice>{v}</voice><type>{t}</type><staff>{st}</staff></note>"
    folge = ["C", "Am", "F", "G", "C", "F", "G", "C"]
    drei = {"C": "CEG", "Am": "ACE", "F": "FAC", "G": "GBD"}
    ges, kla = "", ""
    for i, a in enumerate(folge):
        ns = "<print new-system='yes'/>" if i and i % 2 == 0 else ""
        kopf = f"<divisions>{Q}</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>"
        har = f"<harmony><root><root-step>{a[0]}</root-step></root><kind text='{a[1:]}'>{'minor' if 'm' in a else 'major'}</kind></harmony>"
        mel = "".join(P(s, 5 if s in "CDE" else 4, "quarter", Q, 1, 1).replace("</note>", f"<lyric><text>{w}</text></lyric></note>") for s, w in zip((drei[a] + drei[a][1]), ("La", "li", "lu", "la")))
        ges += f"<measure number='{i + 1}'>{ns}{'<attributes>' + kopf + '<clef><sign>G</sign><line>2</line></clef></attributes>' if i == 0 else ''}{har}{mel}</measure>"
        re_ = "".join(P(s, 4, "half", 2 * Q, 1, 1, "<chord/>" if k else "") for k, s in enumerate(drei[a])) * 2
        kla += f"<measure number='{i + 1}'>{ns}{'<attributes>' + kopf + '<staves>2</staves><clef number=' + chr(39) + '1' + chr(39) + '><sign>G</sign><line>2</line></clef><clef number=' + chr(39) + '2' + chr(39) + '><sign>F</sign><line>4</line></clef></attributes>' if i == 0 else ''}{re_}<backup><duration>{4 * Q}</duration></backup>{P(a[0], 3, 'whole', 4 * Q, 2, 5)}</measure>"
    return ("<?xml version='1.0' encoding='UTF-8'?><score-partwise version='3.1'><work><work-title>Lied</work-title></work><part-list><score-part id='P1'><part-name>Voice</part-name></score-part>" + ("<score-part id='P2'><part-name>Piano</part-name></score-part>" if klavier else "") + "</part-list>"
            f"<part id='P1'>{ges}</part>" + (f"<part id='P2'>{kla}</part>" if klavier else "") + "</score-partwise>"), folge


def griffbild(x, y, a, g):
    """Griffbild (SVG) mit linker oberer Ecke des Gitters x, y; Saitenabstand a"""
    s = f"<g stroke='black' fill='black' stroke-width='{a * 0.09:.1f}'>"
    for i in range(6): s += f"<path d='M{x + i * a} {y}V{y + 4 * 1.15 * a}'/>"
    for i in range(5): s += f"<path d='M{x} {y + i * 1.15 * a}H{x + 5 * a}' stroke-width='{a * (0.35 if i == 0 else 0.09):.1f}'/>"
    for k, b in enumerate(reversed(g)):
        cx = x + k * a
        if b > 0: s += f"<circle cx='{cx}' cy='{y + (b - 0.5) * 1.15 * a}' r='{a * 0.36}'/>"
        elif b == 0: s += f"<circle cx='{cx}' cy='{y - 0.6 * a}' r='{a * 0.28}' fill='none'/>"
        else: s += f"<path d='M{cx - a * .25} {y - .85 * a}l{a * .5} {a * .5}m0 {-a * .5}l{-a * .5} {a * .5}'/>"
    return s + "</g>"


if __name__ == "__main__":
    out = sys.argv[1]
    for font in sys.argv[2:] or ["Bravura", "Leland"]:
        lied, folge = klavierlied()
        for name, xml in (("gt", gitarre(True)), ("tab", gitarre(False)), ("griff", lied), ("blatt", klavierlied(False)[0])):
            open(f"{out}/x_{name}.musicxml", "w", encoding="utf-8").write(xml)
            tk = verovio.toolkit()
            tk.setOptions({"pageWidth": 2100, "pageHeight": 2970, "scale": 55 if name not in ("griff", "blatt") else 45, "adjustPageHeight": True, "breaks": "encoded", "header": "auto", "font": font, "spacingSystem": 12 if name not in ("griff", "blatt") else 24, "svgViewBox": True})
            tk.loadData(xml)
            open(f"{out}/t_{name}_{font}.html", "w", encoding="utf-8").write("<html><head><style>svg{width:2000px;height:auto;margin:40px}</style></head><body style='margin:0;background:white'>" + tk.renderToSVG(1) + ("""
<script>const S=document.querySelector('svg'),G=%s;document.querySelectorAll('g.harm').forEach((h,i)=>{const b=h.getBoundingClientRect();const d=document.createElement('div');
d.style='position:absolute;left:'+(b.left-6)+'px;top:'+(b.top-78)+'px';d.innerHTML='<svg style="width:80px;height:80px;margin:0" viewBox="0 0 80 80">'+G[i]+'</svg>';document.body.appendChild(d)})</script>""" % repr([griffbild(10, 18, 11, GRIFFE[a]) for a in folge]) if name in ("griff", "blatt") else "") + "</body></html>")
