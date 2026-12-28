"""
Schlusskontrolle der Notiz-Ebene: Was die App schon als Notensatz kennt, darf nicht noch einmal als Zeichnung erscheinen.

Aus Bild und Segmentierung entsteht eine Karte des erklärten Drucks (Köpfe, Hälse, Zeichen, Balken, Kästchen um Formbuchstaben,
gelesener Text, Pedallinien). Ein Stück der Ebene, das darin liegt, fällt weg. Kreuzt eine echte Zeichnung Gedrucktes, bleibt die
Kreuzung stehen (Gideon: nichts herausschneiden); nur was als loser Zipfel daran hängt, geht.
"""
import os

import numpy as np


def _ell(r):
    import cv2
    return cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * r + 1, 2 * r + 1))


def _schraeg(laenge, steigung):
    """Strich der Breite 1 als Kern, für Balken und lange Linien"""
    import cv2
    h = int(abs(steigung) * laenge) | 1
    k = np.zeros((h, laenge), np.uint8)
    y0, y1 = (0, h - 1) if steigung > 0 else (h - 1, 0)
    cv2.line(k, (0, y0), (laenge - 1, y1), 1, 1)
    return k


def balken(dunkel, ls, koepfe):
    """gerade, gleichmäßig dicke Streifen: Balken der Noten"""
    import cv2
    d = (dunkel & ~(cv2.dilate(koepfe.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0)).astype(np.uint8)
    dick = cv2.morphologyEx(d, cv2.MORPH_OPEN, np.ones((max(3, int(round(0.3 * ls))), 1), np.uint8))
    dick = cv2.morphologyEx(dick, cv2.MORPH_CLOSE, np.ones((3, int(0.5 * ls) | 1), np.uint8))   # Lücken, wo Bleistift den Balken berührt
    out = np.zeros_like(d)
    n = max(5, int(1.4 * ls))
    for s in (-0.45, -0.3, -0.2, -0.1, 0, 0.1, 0.2, 0.3, 0.45):
        out |= cv2.morphologyEx(dick, cv2.MORPH_OPEN, _schraeg(n, s))
    # Köpfe und Flächen sind höher
    hoch = cv2.morphologyEx(out, cv2.MORPH_OPEN, np.ones((max(4, int(round(1.1 * ls))), 1), np.uint8))
    return (out > 0) & ~(cv2.dilate(hoch, _ell(max(1, int(0.3 * ls)))) > 0)


def kaesten(dunkel, ls, texte):
    """Rahmen aus vier geraden Strichen um einen gelesenen Text (Formteil „A“): Liste (l, t, r, b)"""
    import cv2
    out = []
    n, lab, st, _ = cv2.connectedComponentsWithStats(dunkel.astype(np.uint8), connectivity=8)
    for i in range(1, n):
        x, y, w, h, a = st[i]
        if not (1.2 * ls <= h <= 6 * ls and 1.2 * ls <= w <= 14 * ls):
            continue
        gelesen = any(min(x + w, r) - max(x, l) > 0.3 * min(w, r - l) and min(y + h, b) - max(y, t) > 0.4 * min(h, b - t) for l, t, r, b in texte)
        # ohne gelesenen Text nur ein kleiner, ganz gerade gezogener Kasten mit einem Buchstaben darin
        if not gelesen and not (1.8 * ls <= h <= 4.5 * ls and 0.6 * h <= w <= 1.6 * h):
            continue
        yy, xx = np.nonzero(lab[y:y + h, x:x + w] == i)
        # auf gewölbten Seiten ist der Kasten ein schiefes Viereck
        ecken = cv2.approxPolyDP(cv2.convexHull(np.stack([xx, yy], 1).astype(np.int32)), 0.25 * ls, True)[:, 0]
        if not 4 <= len(ecken) <= (6 if gelesen else 4):
            continue
        # Anteil der Rahmenlinie, an der Tinte liegt, und Anteil der Tinte, die am Rahmen liegt
        linie = np.zeros((h + 2, w + 2), np.uint8)
        cv2.polylines(linie, [ecken.astype(np.int32)], True, 1, 1)
        nah = cv2.dilate(linie, _ell(max(1, int(round(0.18 * ls))))) > 0
        tinte = np.zeros_like(linie); tinte[yy, xx] = 1
        tn = cv2.dilate(tinte, _ell(max(1, int(round(0.18 * ls))))) > 0
        if not gelesen:
            innen = cv2.erode(cv2.fillPoly(np.zeros_like(linie), [ecken.astype(np.int32)], 1), _ell(max(1, int(round(0.25 * ls))))) > 0
            zl, _, zs, _ = cv2.connectedComponentsWithStats((dunkel[y:y + h, x:x + w] & innen[:h, :w]).astype(np.uint8), connectivity=8)
            gross = [z for z in zs[1:] if z[3] > 0.35 * h]
            seiten = np.abs(np.roll(ecken, -1, 0) - ecken)
            if len(gross) != 1 or (seiten.min(1) > 0.12 * seiten.max(1) + 1).any() or tn[linie > 0].mean() < 0.97 or nah[tinte > 0].mean() < 0.95:
                continue
        if tn[linie > 0].mean() >= 0.8 and nah[tinte > 0].mean() >= 0.7:
            out.append((int(x), int(y), int(x + w), int(y + h)))
    return out


def _echte_haelse(haelse, koepfe, ls):
    """Senkrechte Bleistiftstriche hält die Segmentierung gern für Hälse: Ein Hals sitzt rechts am Kopf nach oben oder links nach unten."""
    import cv2
    n, lab, st, mitte = cv2.connectedComponentsWithStats(haelse.astype(np.uint8), connectivity=8)
    m, kl, _, km = cv2.connectedComponentsWithStats(koepfe.astype(np.uint8), connectivity=8)
    nah = cv2.dilate(kl.astype(np.float32), _ell(max(1, int(0.5 * ls))))
    echt = np.zeros(n, bool)
    for i in range(1, n):
        x, y, w, h, _a = st[i]
        if w > 0.6 * ls:   # Pause, Balken mit Hälsen: irgendwo dicker als ein Bleistiftstrich
            echt[i] = float(cv2.distanceTransform(np.pad((lab[y:y + h, x:x + w] == i).astype(np.uint8), 1), cv2.DIST_L2, 3).max()) > 0.17 * ls
            continue
        for k in np.unique(nah[y:y + h, x:x + w][lab[y:y + h, x:x + w] == i]).astype(int):
            if k and ((mitte[i][0] > km[k][0]) == (mitte[i][1] < km[k][1])):
                echt[i] = True
    # von Notenlinien zerteilte Hälse in derselben Flucht
    for _ in range(2):
        lang = cv2.dilate((echt[lab] & (lab > 0)).astype(np.uint8), np.ones((int(3 * ls) | 1, 1), np.uint8)) > 0
        for i in np.unique(lab[lang]):
            echt[i] |= i > 0 and st[i][2] <= 0.4 * ls
    echt[0] = False
    return echt[lab]


def _boegen(teil, *rest):
    """ein Bogen oder mehrere übereinander (Haltebögen eines Akkords hängen auf unscharfen Fotos zusammen)"""
    if _bogen(teil, *rest):
        return True
    kanten = np.diff(np.pad(teil.astype(np.int8), ((1, 0), (0, 0))), axis=0) == 1
    zahl = kanten.sum(0); n = int(np.median(zahl[zahl > 0]))
    if not 2 <= n <= 4 or (zahl == n).mean() < 0.4:
        return False
    nummer = np.cumsum(kanten, axis=0) * teil * (zahl == n)
    return all(_bogen_lose(nummer == k, *rest) for k in range(1, n + 1))


def _bogen_lose(teil, *rest):
    sp = np.flatnonzero(teil.any(0))
    return len(sp) > 2 and _bogen(teil[:, sp[0]:sp[-1] + 1], rest[0] + sp[0], *rest[1:], luecken=True)


def _bogen(teil, x, y, ls, noten, koepfe_ab, schwarz=False, luecken=False):
    """Halte- oder Bindebogen: dünne glatte Kurve, deren Enden an zwei Noten liegen – und die Noten dort tragen auch gelesen einen Bogen."""
    h, w = teil.shape
    if w < 0.9 * ls or h > 0.8 * w or teil.sum() > 0.6 * ls * w:
        return False
    sp = np.flatnonzero(teil.any(0))
    if len(sp) < (0.4 if luecken else 0.75) * w:
        return False
    ys = np.array([np.flatnonzero(teil[:, c]).mean() for c in sp])
    k = np.polyfit(sp, ys, 2)
    if float(np.sqrt(np.mean((np.polyval(k, sp) - ys) ** 2))) > 0.22 * ls:
        return False
    a, b = (x + sp[0], y + ys[0]), (x + sp[-1], y + ys[-1])
    am = [koepfe_ab[int(min(koepfe_ab.shape[0] - 1, q[1])), int(min(koepfe_ab.shape[1] - 1, q[0]))] < 2.2 * ls for q in (a, b)]
    if not any(am):
        return False
    # ein gelesener Bogen, der hier entlangläuft
    m = (a[0] + b[0]) / 2
    links = [n for n in noten if ("tieStart" in n[3] or "slurStart" in n[3]) and abs(n[1] - a[1]) < 6 * ls and -1.5 * ls < m - n[0] < 25 * ls]
    rechts = [n for n in noten if ("tieStop" in n[3] or "slurStop" in n[3]) and abs(n[1] - b[1]) < 6 * ls and -1.5 * ls < n[0] - m < 25 * ls]
    if schwarz and any(a[0] > l[0] - 1.5 * ls for l in links) | any(b[0] < r[0] + 1.5 * ls for r in rechts):
        return True
    return any(l[0] <= r[0] and a[0] > l[0] - 1.5 * ls and b[0] < r[0] + 1.5 * ls for l in links for r in rechts)


def karte(norm, ebenen, ls, rahmen, zeilen, pedale, gabeln, noten=(), pausen=(), striche=(), sc=1.0, systeme=(), angaben=()):
    """Maske des erklärten Drucks. [ebenen]: Segmentierung (staff, notehead, stems, clefs, symbols) in Bildgröße."""
    import cv2
    grau = cv2.cvtColor(norm, cv2.COLOR_BGR2GRAY)
    H, W = grau.shape
    linien, koepfe, haelse, schluessel, zeichen = ebenen
    tinte = float(np.percentile(grau[koepfe], 30)) if koepfe.any() else 40.0
    duenn = float(np.percentile(grau[linien], 25)) if linien.any() else 120.0
    dunkel = grau < duenn + 0.35 * (255 - duenn)
    schwarz = grau < tinte + 0.4 * (255 - tinte)
    r1 = max(1, int(round(0.2 * ls)))
    E = np.zeros((H, W), bool)
    E |= cv2.dilate(koepfe.astype(np.uint8), _ell(max(2, int(round(0.35 * ls))))) > 0
    haelse = _echte_haelse(haelse, koepfe, ls)
    for e in (haelse, schluessel, zeichen):
        E |= cv2.dilate((e & dunkel).astype(np.uint8), _ell(max(2, int(round(0.25 * ls))))) > 0
    E |= cv2.dilate(linien.astype(np.uint8), _ell(max(1, int(round(0.12 * ls))))) > 0
    hart = cv2.dilate(balken(schwarz, ls, koepfe).astype(np.uint8), _ell(r1)) > 0
    E |= hart

    def fuellen(l, t, r, b, rand):
        E[int(max(0, t - rand)):int(min(H, b + rand)) + 1, int(max(0, l - rand)):int(min(W, r + rand)) + 1] = True

    # höhere Rahmen können falsch gelesene Bleistiftkreise sein; für einen Kasten rundherum zählen sie trotzdem
    texte = list(rahmen)
    for q in (q for q in rahmen if q[3] - q[1] <= 2.5 * ls):
        fuellen(*q, 0.25 * ls)
    for q in zeilen:
        l, t, r, b = (int(max(0, v)) for v in q)
        g = grau[t:b, l:r]
        if g.size and float(np.percentile(g, 4)) <= tinte + 0.35 * (255 - tinte):
            fuellen(*q, 0.3 * ls)
            texte.append(q)
            # Rahmen um einen gedruckten Satz (Merkkasten): gerade Linien darüber, darunter und an den Seiten, auch blasse
            z = (slice(int(max(0, t - 5 * ls)), int(b + 5 * ls)), slice(int(max(0, l - 5 * ls)), int(r + 5 * ls)))
            hell = (grau[z] < 243).astype(np.uint8)
            linie = np.zeros_like(hell)
            for s in (-0.12, -0.08, -0.04, 0, 0.04, 0.08, 0.12):
                linie |= cv2.morphologyEx(hell, cv2.MORPH_OPEN, _schraeg(int(4 * ls), s))
            o, u = int(t - z[0].start - 0.2 * ls), int(b - z[0].start + 0.8 * ls)
            linie[max(0, o):u] = 0   # dicht unter dem Text wäre es eine Unterstreichung
            if linie.any():
                E[z] |= cv2.dilate(linie, _ell(max(2, int(round(0.35 * ls))))) > 0
    for q in kaesten(dunkel, ls, texte) + kaesten(grau < 235, ls, texte):   # dünne Rahmen sind auf unscharfen Fotos sehr blass
        fuellen(*q, 0.15 * ls)
        if q[2] - q[0] <= 4.5 * ls:   # Taktzahl links daneben
            fuellen(q[0] - 1.8 * ls, q[1], q[0], q[3], 0.15 * ls)
    # lange gerade Linien, so schwarz wie die Notenlinien (Pedal, Kastenränder)
    d = (grau < duenn + 0.2 * (255 - duenn)).astype(np.uint8)
    n = int(4 * ls)
    lang = np.zeros_like(d)
    for s in (-0.1, -0.06, -0.03, 0, 0.03, 0.06, 0.1):
        lang |= cv2.morphologyEx(d, cv2.MORPH_OPEN, _schraeg(n, s))
    E |= cv2.dilate(lang, _ell(r1)) > 0
    # Zacken der Pedallinie, auch wo das Pedal nicht gelesen wurde: kleines Dach, das mit beiden Füßen auf der Linie steht
    fuss = cv2.dilate(lang, _ell(r1)) > 0
    n, lab, st, _ = cv2.connectedComponentsWithStats((dunkel & ~fuss).astype(np.uint8), connectivity=8)
    for i in range(1, n):
        x, y, w, h, _a = st[i]
        if not (0.5 * ls <= w <= 2 * ls and 0.7 * ls <= h <= 2.6 * ls):
            continue
        s = lab[y:y + h, x:x + w] == i
        spitze, unten = np.flatnonzero(s[:max(1, h // 5)].any(0)), np.flatnonzero(s[-max(1, h // 5):].any(0))
        breit = np.array([np.ptp(np.flatnonzero(z)) + 1 if z.any() else 0 for z in s])
        if (0.25 * w <= spitze.mean() <= 0.75 * w and len(spitze) <= 0.5 * w and len(unten) < 0.8 * w and unten[-1] - unten[0] >= 0.75 * w
                and breit[h // 2] >= 0.3 * w and fuss[y + h:y + h + r1 + 2, x:x + w].any(0).mean() > 0.4 and not linien[max(0, y - int(ls)):y + h, x:x + w].any()):
            fuellen(x, y, x + w, y + h, r1)
    for g in gabeln:
        fuellen(g["x0"], g["y"] - 1.0 * ls, g["x1"], g["y"] + 1.0 * ls, 0)
    # was an gelesenen Stellen druckschwarz ist: Pausen, Spielzeichen, Taktstriche, Pedalzacken
    nahe = cv2.dilate(dunkel.astype(np.uint8), _ell(r1)) > 0

    def stelle(l, t, r, b):
        q = (slice(int(max(0, t)), int(max(0, b)) + 1), slice(int(max(0, l)), int(max(0, r)) + 1))
        E[q] |= nahe[q]

    strich = np.zeros((H, W), np.uint8)
    for x, y in pausen:
        # nur was dicker ist als ein Bleistiftstrich, samt seiner Umgebung – ein Kreis daneben bleibt
        q = (slice(int(max(0, y - 2.2 * ls)), int(max(0, y + 2.2 * ls)) + 1), slice(int(max(0, x - 1.6 * ls)), int(max(0, x + 1.6 * ls)) + 1))
        kern = (cv2.distanceTransform((dunkel[q] & ~koepfe[q]).astype(np.uint8), cv2.DIST_L2, 3) >= 0.15 * ls).astype(np.uint8)
        E[q] |= (cv2.dilate(kern, _ell(max(2, int(0.95 * ls)))) > 0) & nahe[q]
    for x, y, art in angaben:   # Taktart im ganzen Notensystem, Lautstärke an ihrer Stelle: nur was dicker ist als ein Bleistiftstrich
        if art.startswith("time"):
            o, u, b = y - 5 * ls, y + 5 * ls, 1.5 * ls
        else:
            o, u, b = y - 1.8 * ls, y + 1.8 * ls, (0.8 + 0.5 * len(art[8:])) * ls
        q = (slice(int(max(0, o)), int(max(0, u)) + 1), slice(int(max(0, x - b)), int(max(0, x + b)) + 1))
        kern = (cv2.distanceTransform((schwarz[q] & ~koepfe[q]).astype(np.uint8), cv2.DIST_L2, 3) >= 0.15 * ls).astype(np.uint8)
        E[q] |= (cv2.dilate(kern, _ell(max(2, int(1.0 * ls)))) > 0) & nahe[q]
    for x, y, art, *_ in noten:
        weit = 2.9 if any(a in art for a in ("accent", "marcato", "fermata")) else 1.8 if "staccat" in art or "tenuto" in art else 0
        if weit:   # dicht über und unter dem Akkord, sonst träfe es Handschrift
            ys = [n[1] for n in noten if abs(n[0] - x) < 0.8 * ls and abs(n[1] - y) < 5 * ls]
            stelle(x - 0.9 * ls, min(ys) - weit * ls, x + 0.9 * ls, min(ys))
            stelle(x - 0.9 * ls, max(ys), x + 0.9 * ls, max(ys) + weit * ls)
    # Klammer und Ziffer einer Triole: gerade dünne Striche über oder unter den Triolennoten, dazwischen die Ziffer
    zone = np.zeros((H, W), np.uint8)
    for x, y, _a, _s, tole in noten:
        if tole:
            cv2.rectangle(zone, (int(x - 1.2 * ls), int(y - 6 * ls)), (int(x + 1.2 * ls), int(y + 6 * ls)), 1, -1)
    if zone.any():
        d1 = (nahe & ~E).astype(np.uint8)
        quer = np.zeros_like(d1)
        for s in (-0.2, -0.1, 0, 0.1, 0.2):
            quer |= cv2.morphologyEx(d1, cv2.MORPH_OPEN, _schraeg(max(5, int(1.2 * ls)), s))
        quer &= cv2.dilate(zone, np.ones((1, int(3 * ls) | 1), np.uint8))
        n, _, st, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(quer, cv2.MORPH_CLOSE, np.ones((int(0.6 * ls) | 1, int(3 * ls) | 1), np.uint8)), connectivity=8)
        for i in range(1, n):
            x, y, w, h, _a = st[i]
            if w >= 2.5 * ls and h <= 1.8 * ls and zone[y:y + h, x:x + w].any():
                stelle(x - 0.4 * ls, y - 0.6 * ls, x + w + 0.4 * ls, y + h + 0.9 * ls)
    for x0, y0, x1, y1 in striche:
        for k in range(8):
            f, g = k / 8, (k + 1) / 8
            xs = sorted((x0 + (x1 - x0) * f, x0 + (x1 - x0) * g)); ys = sorted((y0 + (y1 - y0) * f, y0 + (y1 - y0) * g))
            stelle(xs[0] - 0.3 * ls, ys[0] - 0.3 * ls, xs[1] + 0.3 * ls, ys[1] + 0.3 * ls)
    # Taktstriche, die als gerade Linie durch das ganze Klaviersystem laufen
    for o, u in systeme:
        x = np.arange(int(max(o[0][0], u[0][0])), int(min(max(o[-1][0], u[-1][0]) + 1.5 * ls, W - 1)))
        if len(x) < 10:
            continue
        for versatz in np.linspace(-1.5 * ls, 1.5 * ls, 13):
            t = np.linspace(0.02, 0.98, 80)[:, None]
            yo, yu = np.interp(x, o[:, 0], o[:, 1])[None], np.interp(x + versatz, u[:, 0], u[:, 1])[None]
            px = np.clip(np.round(x[None] + versatz * t).astype(int), 0, W - 1); py = np.clip(np.round(yo + (yu - yo) * t).astype(int), 0, H - 1)
            for i in np.flatnonzero(dunkel[py, px].mean(0) > 0.95):
                cv2.line(strich, (int(x[i]), int(yo[0, i])), (int(x[i] + versatz), int(yu[0, i])), 1, max(1, int(0.3 * ls)))
    E |= strich > 0
    for p in pedale:
        if not p.get("sign"):
            stelle(p["x"] * sc - 0.8 * ls, p["y"] * sc - 2.2 * ls, p["x"] * sc + 0.8 * ls, p["y"] * sc + 0.6 * ls)
    if os.environ.get("DRUCK_ALT"):
        np.savez_compressed(os.environ["DRUCK_ALT"] + ".karte.npz", E=E, grau=grau, balken=balken(schwarz, ls, koepfe), haelse=haelse, ls=ls, tinte=tinte, duenn=duenn, schwarz=schwarz, dunkel=dunkel, zeichen=zeichen, schluessel=schluessel, lang=lang, strich=strich, koepfe=koepfe, linien=linien)
    return E, hart


def bereinigen(alpha, E, hart, ls, grau, noten, koepfe, linien):
    """Deckkraft der Ebene ohne die erklärten Stücke; liefert (alpha, Zahl der entfernten Punkte)"""
    import cv2
    # Der blasse Hof der Striche verbände sonst alles miteinander; er folgt am Ende dem, was bleibt
    m = (alpha > 30).astype(np.uint8)
    n, lab, st, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8)), connectivity=8)
    weg = np.zeros(m.shape, bool)
    klein = 0.5 * ls
    duenn = float(np.percentile(grau[linien], 25)) if linien.any() else 120.0
    tinte = float(np.percentile(grau[koepfe], 30)) if koepfe.any() else 40.0
    tief = tinte + 0.25 * (255 - tinte)
    ab = cv2.distanceTransform((~koepfe).astype(np.uint8), cv2.DIST_L2, 3) if koepfe.any() else np.full(m.shape, 1e9, np.float32)
    for i in range(1, n):
        x, y, w, h, _a = st[i]
        x0, y0 = max(0, x - 2), max(0, y - 2)
        q = (slice(y0, y + h + 2), slice(x0, x + w + 2))
        teil = (lab[q] == i) & (m[q] > 0)
        frei = teil & ~E[q]
        # nur ein Saum schaut noch hervor: ganz erklärt
        saum = teil & ~(cv2.dilate(E[q].astype(np.uint8), np.ones((3, 3), np.uint8)) > 0)
        ganz = saum.sum() < 0.12 * teil.sum()
        k, fl, fs, _ = cv2.connectedComponentsWithStats(frei.astype(np.uint8), connectivity=8)
        gut = np.zeros(k, bool)
        # Notenlinien zerteilen einen Strich in kleine Stücke: Größe und Lage zählen für alle zusammen
        _, gl, gs, _ = cv2.connectedComponentsWithStats(cv2.dilate(frei.astype(np.uint8), _ell(max(1, int(0.45 * ls)))), connectivity=8)
        for j in range(1, k):
            fx, fy, fw, fh, fa = fs[j]
            stueck = fl[fy:fy + fh, fx:fx + fw] == j
            g = int(gl[fy:fy + fh, fx:fx + fw][stueck][0]); gx, gy, gw, gh, _ga = gs[g]
            gruppe = (gl[gy:gy + gh, gx:gx + gw] == g) & frei[gy:gy + gh, gx:gx + gw]
            if ganz and max(fw, fh) < 1.3 * ls:
                continue
            # Hals über (rechts) oder unter (links) einem gelesenen Kopf
            if gw <= 1.4 * ls and 0.7 * ls <= gh <= 5 * ls and np.ptp(np.flatnonzero(gruppe.any(0))) <= 0.7 * ls:
                hx, ho, hu = x0 + gx + float(np.flatnonzero(gruppe.any(0)).mean()), y0 + gy, y0 + gy + gh
                if any(0.25 * ls < hx - e[0] < 0.95 * ls and -0.5 * ls < e[1] - hu < 2 * ls or 0.25 * ls < e[0] - hx < 0.95 * ls and -0.5 * ls < ho - e[1] < 2 * ls for e in noten):
                    continue
            strich = max(gw, gh) >= 1.8 * ls and float(ab[q][gy:gy + gh, gx:gx + gw][gruppe].max()) >= 1.3 * ls
            grauwerte = grau[q][gy:gy + gh, gx:gx + gw][gruppe]
            if strich and float(np.percentile(grauwerte, 10)) <= tief:   # druckschwarz: kein Bleistift
                strich = False
            # blasser Fleck ohne Strich: Schatten, Rauschen des Papiers
            if float(np.median(grau[q][fy:fy + fh, fx:fx + fw][stueck])) > 228 and max(fw, fh) < 4 * ls:
                voll = cv2.morphologyEx(np.pad(gruppe.astype(np.uint8), int(ls)), cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
                if cv2.distanceTransform(voll, cv2.DIST_L2, 3).max() > 0.35 * ls:
                    continue
            if strich:
                gut[j] = fa >= 3 and (max(gw, gh) >= 1.8 * ls)
                if max(fw, fh) < 0.9 * ls:
                    continue
            else:
                gut[j] = max(fw, fh) >= klein and fa >= 0.05 * ls * ls
            # Reste zwischen und an den Köpfen eines Akkords
            if gut[j] and not strich and max(fw, fh) < 1.3 * ls and float((ab[q][fy:fy + fh, fx:fx + fw][stueck] < 0.9 * ls).mean()) > 0.7:
                gut[j] = False
            if gut[j] and noten and _boegen(stueck, x0 + fx, y0 + fy, ls, noten, ab, float(np.percentile(grau[q][fy:fy + fh, fx:fx + fw][stueck], 10)) <= duenn + 10):
                gut[j] = False
            # Seitenkante, Rand eines Kastens; gefüllte Fläche (Abzeichen)
            if gut[j] and (fh > 8 * ls and fw < 0.12 * fh or fw > 15 * ls and fh < 0.1 * fw or float(cv2.morphologyEx(np.pad(stueck.astype(np.uint8), int(ls)), cv2.MORPH_OPEN, _ell(max(2, int(0.45 * ls)))).sum()) > 0.4 * fa and fa > 2 * ls * ls):
                gut[j] = False
            # schwarze, schnurgerade waagrechte Linie: Rand eines Textkastens
            if gut[j] and fw > 6 * ls and fh < 0.25 * fw:
                oben = np.array([np.flatnonzero(s)[0] if s.any() else -1 for s in stueck.T]); sp = np.flatnonzero(oben >= 0)
                p = np.polyfit(sp, oben[sp], 2)
                if np.median(np.abs(np.polyval(p, sp) - oben[sp])) < 0.12 * ls and abs(np.polyval(p, sp[-1]) - np.polyval(p, sp[0])) < 0.15 * fw and float(np.percentile(grau[q][fy:fy + fh, fx:fx + fw][stueck], 25)) <= duenn + 25:
                    gut[j] = False
        frei = gut[fl]
        if not frei.any():
            weg[q] |= teil
            continue
        # erklärte Stücke: Brücke zwischen zwei Strichen bleibt, loser Zipfel geht
        rest = teil & ~frei
        k2, rl, rs, _ = cv2.connectedComponentsWithStats(rest.astype(np.uint8), connectivity=8)
        rand = cv2.dilate(frei.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
        for j in range(1, k2):
            stueck = rl == j
            beruehrt = (stueck & rand).astype(np.uint8)
            kontakte = cv2.connectedComponents(cv2.dilate(beruehrt, np.ones((3, 3), np.uint8)), connectivity=8)[0] - 1
            if kontakte < 2 or hart[q][stueck].mean() > 0.4:
                weg[q] |= stueck
    neu = alpha.copy()
    neu[weg | ~(cv2.dilate(((m > 0) & ~weg).astype(np.uint8), np.ones((5, 5), np.uint8)) > 0)] = 0
    return neu, int(weg.sum())
