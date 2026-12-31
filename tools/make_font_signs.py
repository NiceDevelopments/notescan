"""Setzt ♭ ♮ ♯ in die Oberflächenschrift (Instrument Sans kennt sie nicht, Android nahm dafür ein sehr dünnes Ersatzzeichen).
Die Formen sind selbst gezeichnet, die Strichstärke wächst mit der Schriftstärke (Achse wght). Mehrfach ausführbar.
Aufruf: python tools/make_font_signs.py   (System-Python mit fontTools)"""
import os
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables.TupleVariation import TupleVariation
from fontTools.pens.ttGlyphPen import TTGlyphPen

F = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app/src/main/res/font/instrument_sans.ttf')


def poly(p, pts):
    p.moveTo(pts[0]); [p.lineTo(q) for q in pts[1:]]; p.closePath()


def flat(p, w):
    """w: Strichstärke der Senkrechten"""
    l, r, h = 50, 400 + (w - 80) // 2, w * .92
    poly(p, [(l, -30), (l, 790), (l + w, 790), (l + w, -30)])
    # Bauch: außen im Uhrzeigersinn, innen dagegen
    p.moveTo((l, -30)); p.lineTo((l + w * .6, 380)); p.qCurveTo((l + w + 60, 470), (255, 470)); p.qCurveTo((r, 470), (r, 335)); p.qCurveTo((r, 170), (l, -30)); p.closePath()
    i = r - w
    p.moveTo((l + w, 118 + w * .35)); p.qCurveTo((i, 235), (i, 325)); p.qCurveTo((i, 470 - h), (238, 470 - h)); p.qCurveTo((l + w + 30, 470 - h), (l + w, 300)); p.closePath()
    return r + 40


def bars(p, x0, x1, ys, t, slope):
    for y in ys: poly(p, [(x0, y), (x0, y + t), (x1, y + t + slope), (x1, y + slope)])


def sharp(p, w):
    t = w * 1.15
    for x, d in ((125, 0), (300, 40)): poly(p, [(x, -60 + d), (x, 740 + d), (x + w * .9, 740 + d), (x + w * .9, -60 + d)])
    bars(p, 40, 465 + (w - 80) * .4, (180, 420), t, 75)
    return 505 + (w - 80) * .4


def natural(p, w):
    t, r = w * 1.1, 330 + (w - 80) * .4
    poly(p, [(60, 130), (60, 790), (60 + w, 790), (60 + w, 130)])
    poly(p, [(r - w, -60), (r - w, 600), (r, 600), (r, -60)])
    bars(p, 60, r, (130, 420), t, 60)
    return r + 60


def draw(fn, w):
    pen = TTGlyphPen(None); adv = round(fn(pen, w)); g = pen.glyph(dropImpliedOnCurves=False)
    g.coordinates.toInt(); return g, adv


t = TTFont(F)
order = t.getGlyphOrder()
glyf, gvar, hmtx = t['glyf'], t['gvar'], t['hmtx']
for name, code, fn in (('sign.flat', 0x266D, flat), ('sign.natural', 0x266E, natural), ('sign.sharp', 0x266F, sharp)):
    (a, wa), (b, wb) = draw(fn, 80), draw(fn, 122)
    assert len(a.coordinates) == len(b.coordinates) and a.flags == b.flags
    a.flags[0] |= 0x40   # Umrisse überlappen
    glyf[name] = a; a.recalcBounds(glyf)
    hmtx[name] = (wa, a.xMin)
    d = [(x2 - x1, y2 - y1) for (x1, y1), (x2, y2) in zip(a.coordinates, b.coordinates)] + [(0, 0), (wb - wa, 0), (0, 0), (0, 0)]
    gvar.variations[name] = [TupleVariation({'wght': (0, 1, 1)}, d)]
    for s in t['cmap'].tables:
        if s.isUnicode() and s.format != 14: s.cmap[code] = name
if 'HVAR' in t: del t['HVAR']   # Breiten kommen dann aus gvar; die Tabelle kennt die neuen Zeichen nicht
t['maxp'].numGlyphs = len(t.getGlyphOrder())
t.save(F)
print('Zeichen gesetzt:', len(t.getGlyphOrder()), os.path.getsize(F))
