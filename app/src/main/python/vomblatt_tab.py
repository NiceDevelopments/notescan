"""
Tabulatur: Zeilen mit sechs Linien (Gitarre, TAB) sind keine Notenzeilen. homr hält fünf ihrer Linien für ein Notensystem und liest die Ziffern
als Töne. Hier fallen sie weg, bevor Systeme zusammengefasst und gelesen werden – die Notenzeile darüber trägt dieselbe Musik – und ihr Platz wird
im Arbeitsbild weiß, damit weder Pedal noch Zeichen darin gesucht werden.
"""
import numpy as np

FELDER = 8


def _linien(gray, xs, mitte, von, bis):
    """Offsets (zur Mitte) der durchgehenden dunklen Linien in einem kurzen Abschnitt"""
    H, W = gray.shape
    off = np.arange(int(von), int(bis) + 1)
    spalten = np.clip(xs, 0, W - 1)[None, :]
    best = None
    for k in np.linspace(-0.012, 0.012, 7):   # Rest der Schräglage: dort sind die Linien am schärfsten
        yy = np.clip(np.round(mitte + k * (xs - xs.mean()) + off[:, None]).astype(int), 0, H - 1)
        z = gray[yy, spalten]
        p = (z < np.percentile(z, 80, axis=0)[None, :] - 28).mean(axis=1)
        s = float((p ** 2).sum())
        if best is None or s > best[0]:
            best = (s, p)
    da = np.concatenate([[0], (best[1] >= 0.55).astype(np.int8), [0]])
    d = np.diff(da)
    return [float(off[a:b].mean()) for a, b in zip(np.flatnonzero(d == 1), np.flatnonzero(d == -1))]


def _sechs(ls):
    """Sechs gleich weit entfernte Linien (und keine siebte)? (oberste, unterste, Abstand) oder None"""
    for a in range(len(ls) - 5):
        d = np.diff(ls[a:a + 6])
        m = float(np.median(d))
        if m > 5 and np.abs(d - m).max() <= max(1.6, 0.13 * m) and not (a + 6 < len(ls) and abs(ls[a + 6] - ls[a + 5] - m) < 0.13 * m):
            return ls[a], ls[a + 5], m
    return None


def _suchen(gray, x, y, von, bis):
    """TAB-Zeile zwischen den Offsets [von] und [bis] zur Kurve durch (x, y): Kästen (l, t, r, b) je Abschnitt, leer ohne TAB"""
    if len(x) < 6 or bis - von < 30:
        return []
    kurve = np.polyfit(x, y, 2 if len(x) > 20 else 1)
    raender = np.linspace(x.min(), x.max(), FELDER + 1)

    def feld(i):
        xs = np.unique(np.round(np.linspace(raender[i], raender[i + 1], 48)).astype(int))
        if len(xs) < 20:
            return None
        ls = _linien(gray, xs, np.polyval(kurve, xs), von, bis)
        return _sechs(ls) or (() if len(ls) >= 5 else None)

    funde = {i: feld(i) for i in (1, 3, 5, 6)}
    if not any(funde.values()):   # gewöhnliche Notenzeile: fertig
        return []
    funde.update({i: feld(i) for i in range(FELDER) if i not in funde})
    ja = {i: f for i, f in funde.items() if f}
    if not ja:
        return []
    o, u, m = (float(np.median([f[k] for f in ja.values()])) for k in range(3))
    # überall dieselben sechs Linien, nicht hier und da zufällig sechs Striche (Pedal, Falz, Textzeile dicht am System)
    ja = {i: f for i, f in ja.items() if abs(f[2] - m) < 0.08 * m and abs(f[0] - o) < 0.8 * m}
    if len(ja) < 5:
        return []
    out = []
    for i in range(FELDER):
        q = ja.get(i, (o, u, m))
        c = np.polyval(kurve, np.linspace(raender[i], raender[i + 1], 5))
        out.append((float(raender[i]) - (m if i == 0 else 0), float(c.min()) + q[0] - 0.9 * m, float(raender[i + 1]) + (m if i == FELDER - 1 else 0), float(c.max()) + q[1] + 0.9 * m))
    return out


def trennen(gray, staffs):
    """(Notenzeilen, Kästen aller TAB-Zeilen im Arbeitsbild)"""
    noten, kaesten = [], []
    lage, tab = [], []
    for s in staffs:
        x = np.array([float(p.x) for p in s.grid]); y = np.array([[float(v) for v in p.y] for p in s.grid])
        h = float(np.median(y[:, -1] - y[:, 0]))
        k = _suchen(gray, x, y.mean(axis=1), -1.1 * h, 1.1 * h) if y.shape[1] == 5 else []
        (tab if k else lage).append((x, y, h, s, k))
    # TAB-Linien stehen weiter auseinander als Notenlinien; sonst ist die sechste eine Pedallinie dicht am System (Hey Roger)
    eng = float(np.median([q[2] for q in lage])) / 4 if lage else 0
    for q in tab:
        if (q[4][3][3] - q[4][3][1]) / 6.8 < 1.2 * eng:
            lage.append(q)
        else:
            kaesten += q[4]
    noten = [s for s in staffs if any(s is q[3] for q in lage)]
    # TAB, die homr gar nicht für eine Notenzeile hielt: unter jeder Notenzeile nachsehen
    for x, y, h, *_ in lage:
        unten = float(np.median(y[:, -1])); m = float(np.median(x))
        naechste = min([float(np.median(q[1][:, 0])) for q in lage if np.median(q[1][:, 0]) > unten and q[0].min() < m < q[0].max()], default=unten + 7 * h)
        bis = min(naechste - unten - 0.15 * h, 6 * h)
        # bei sehr nahen Zeilen bleibt kein Platz für sechs weite Linien
        if bis > 1.6 * h:
            k = _suchen(gray, x, y[:, -1], 0.2 * h, bis)
            if k and (k[3][3] - k[3][1]) / 6.8 >= 1.2 * eng and not any(a[0] < k[3][2] and a[2] > k[3][0] and a[1] < k[3][3] and a[3] > k[3][1] for a in kaesten):
                kaesten += k
    return noten, kaesten


def weissen(pred, kaesten):
    """Arbeitsbild und Segmentierung im Bereich der TAB-Zeilen leeren"""
    for l, t, r, b in kaesten:
        l, t, r, b = (int(max(0, v)) for v in (l, t, r, b))
        bild = pred.preprocessed[t:b, l:r]
        if bild.size:
            bild[...] = np.percentile(bild.reshape(-1, bild.shape[2]) if bild.ndim == 3 else bild, 85, axis=0 if bild.ndim == 3 else None)
        for name in ("notehead", "symbols", "staff", "clefs_keys", "stems_rest"):
            getattr(pred, name)[t:b, l:r] = 0


# --- Griffbilder über den Akkordsymbolen ----------------------------------------------------------------------------------------------

def _gitter(profil, mindestens, hoechstens):
    """Längste Reihe gleich weit entfernter Spitzen im Profil: (Anzahl, erste, letzte) oder None"""
    p = np.convolve(np.pad(profil, 1, mode="edge"), (0.25, 0.5, 0.25), "valid")
    # Spitzen und die Täler dazwischen
    spitzen = [i for i in range(1, len(p) - 1) if p[i] >= p[i - 1] and p[i] > p[i + 1]]
    gut = []
    for i in spitzen:
        if gut:
            tal = p[gut[-1]:i + 1].min()
            if min(p[i], p[gut[-1]]) < 1.12 * tal + 2:   # kein echtes Tal: dieselbe Linie
                if p[i] > p[gut[-1]]:
                    gut[-1] = i
                continue
        gut.append(i)
    best = None
    for a in range(len(gut)):
        for e in range(a + mindestens - 1, min(len(gut), a + hoechstens)):
            x = np.array(gut[a:e + 1], float); d = np.diff(x); m = d.mean()
            if m >= 3.5 and np.abs(d - m).max() <= max(1.3, 0.2 * m) and (best is None or e - a + 1 > best[0]):
                best = (e - a + 1, x[0], x[-1])
    return best


def _buchstabe(q, sp, ze):
    """Ein D im Kasten hat in jeder Richtung vier Striche wie ein kleines Griffbild – seine inneren enden aber vor dem Rahmen"""
    xs, ys = np.linspace(sp[1], sp[2], 4), np.linspace(ze[1], ze[2], 4)
    r = max(1, int(min(xs[1] - xs[0], ys[1] - ys[0]) / 5))

    def hell(x, y, quer):
        # dunkelste Stelle quer zur Linie, gemittelt längs
        k = q[max(0, int(y) - r):int(y) + r + 1, max(0, int(x) - r):int(x) + r + 1]
        return float(k.max(axis=quer).mean()) if k.size else 0.0
    innen = [hell(x, (ys[i] + ys[i + 1]) / 2, 1) for x in xs[1:3] for i in (0, 2)] + [hell((xs[i] + xs[i + 1]) / 2, y, 0) for y in ys[1:3] for i in (0, 2)]
    rahmen = [hell(x, (ys[i] + ys[i + 1]) / 2, 1) for x in (xs[0], xs[3]) for i in range(3)] + [hell((xs[i] + xs[i + 1]) / 2, y, 0) for y in (ys[0], ys[3]) for i in range(3)]
    return sum(v < 0.5 * float(np.median(rahmen)) for v in innen) >= 4


def griffbilder(gray, staffs):
    """Akkord-Griffbilder (vier bis sieben Saiten, mindestens vier Bundstäbe) über den Notenzeilen: Kästen (l, t, r, b) samt o/x darüber"""
    import cv2

    H, W = gray.shape
    zonen = []
    for s in staffs:
        x = np.array([float(p.x) for p in s.grid]); oben = np.array([float(p.y[0]) for p in s.grid])
        ls = float(np.median([(p.y[4] - p.y[0]) / 4 for p in s.grid]))
        zonen.append((float(x.min()) - 3 * ls, float(oben.min()) - 15 * ls, float(x.max()) + 3 * ls, float(oben.max()) - 1.2 * ls, ls))
    voll, halb = [], []
    for l, t, r, b, ls in zonen:
        l, t, r, b = int(max(0, l)), int(max(0, t)), int(min(W, r)), int(min(H, b))
        if b - t < 4 * ls or r - l < 10 * ls:
            continue
        z = gray[t:b, l:r].astype(np.uint8)
        k = int(1.3 * ls) | 1
        d = cv2.subtract(cv2.blur(cv2.dilate(z, np.ones((k, k), np.uint8)), (k, k)), z)
        for schwelle in (14, 24):   # unscharfe Fotos: Rauschen klebt bei der ersten Schwelle am Gitter
            n, _, st, _ = cv2.connectedComponentsWithStats((d > schwelle).astype(np.uint8), connectivity=8)
            st = st[1:]
            st = st[(st[:, 2] >= 2.4 * ls) & (st[:, 2] <= 8 * ls) & (st[:, 3] >= 2.2 * ls) & (st[:, 3] <= 9 * ls) & (st[:, 4] >= 0.25 * st[:, 2] * st[:, 3])]
            for x, y, w, h, _a in st:
                m = d[y:y + h, x:x + w].astype(np.float32)
                # Punkte, Barré und dicker Sattel verfälschen den Mittelwert, nicht den Median
                best = 0
                for oben in (0, 0.2):   # hängen o und x am Gitter, gehört der oberste Streifen nicht dazu
                    q = m[int(oben * h):]
                    sp, ze = _gitter(np.quantile(q, 0.4, axis=0), 4, 7), _gitter(np.quantile(q, 0.4, axis=1), 4, 8)
                    if sp and ze and sp[0] == 4 and ze[0] == 4 and _buchstabe(q, sp, ze):
                        continue
                    best = max(best, bool(sp and sp[2] - sp[1] > 0.7 * w) + bool(ze and ze[2] - ze[1] > 0.55 * len(q)))
                if best:
                    (voll if best == 2 else halb).append((float(l + x - 2), float(t + y - int(ls)), float(l + x + w + 2), float(t + y + h + 2)))
    # auf einem Blatt sind alle gleich groß: neben zwei sicheren zählen auch solche, bei denen nur eine Richtung klar ist
    if len(voll) < 2:   # ein einzelnes Gitter ist etwas anderes (Tabelle, Stempel, Muster)
        return []
    bw, bh = (float(np.median([q[i + 2] - q[i] for q in voll])) for i in (0, 1))
    voll += [q for q in halb if abs(q[2] - q[0] - bw) < 0.2 * bw and abs(q[3] - q[1] - bh) < 0.25 * bh]
    out = []
    for q in voll:
        if not any(q[0] < o[2] and q[2] > o[0] and q[1] < o[3] and q[3] > o[1] for o in out):
            out.append(q)
    return out
