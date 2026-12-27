"""
Tempo: ergebnisgleiche, schnellere Fassungen einiger Rechenschritte von homr (homr selbst bleibt unverändert).

Gleiche Zahlen, gleiche Reihenfolge, gleiche Rundung – nur ohne die Umwege, die am Handy Sekunden kosten: Winkelfunktionen und
Mengen je Vergleich neu, Rahmen für Zwischenstände, die niemand ansieht, Zählschleifen über einzelne Bildpunkte. Geprüft mit
40 Blättern, alle Ergebnisse Byte für Byte gleich. Vergleich mit homrs eigenen Fassungen: Umgebungsvariable VOMBLATT_ORIGINAL=1.
"""
import math
import os


def patch() -> None:
    if os.environ.get("VOMBLATT_ORIGINAL"):
        return
    import cv2
    import numpy as np
    import homr.bounding_boxes as bb
    import homr.find_peaks as fp
    import homr.model as model
    import homr.staff_detection as sd
    from homr import constants

    if getattr(sd, "_vomblatt_fast", False):
        return
    sd._vomblatt_fast = True
    Seg, Raw, Rot = sd.StaffLineSegment, sd.RawStaff, bb.RotatedBoundingBox

    def kenn(b):
        """Mitte, halbe Breite, Steigung, linker/rechter Rand und Breite eines Linienstücks – einmal je Rahmen."""
        try:
            return b._vb_k
        except AttributeError:
            (x, y), (w, _), a = b.box
            k = b._vb_k = (x, y, w // 2, math.tan(a * math.pi / 180.0), float(b.bottom_left[0]), float(b.bottom_right[0]), w)
            return k

    # ---- Linienstücke verbinden -------------------------------------------------------------------------------------
    def verbinde(stuecke, unit):
        """wie connect_staff_lines, liefert die Listen statt fertiger Abschnitte"""
        gap, tol, kurz = constants.max_line_gap_size(unit), constants.tolerance_for_staff_line_detection(unit), constants.is_short_line(unit)
        folge = sorted(stuecke, key=lambda b: kenn(b)[4], reverse=True)
        folge.reverse()
        alle, aktiv, zuletzt = [], [], 0
        for b in folge:
            k = b._vb_k
            bx, by, bh, bt, x = k[0], k[1], k[2], k[3], k[4]
            if x - zuletzt > gap:
                aktiv = [e for e in aktiv if x - e[1][5] < gap]
                zuletzt = x
            if k[6] < kurz:
                continue
            dran = False
            for e in aktiv:
                ax, ay, ah, at, _, _, _ = e[1]
                m = (ax + bx) * 0.5
                if ax > bx:
                    if m - bx - bh > gap or ax - m - ah > gap:
                        continue
                elif m - ax - ah > gap or bx - m - bh > gap:
                    continue
                if abs(((m - ax) * at + ay) - ((m - bx) * bt + by)) <= tol:
                    e[0].append(b)
                    e[1] = k
                    dran = True
            if not dran:
                e = [[b], k]
                alle.append(e[0])
                aktiv.append(e)
        alle.sort(key=lambda li: li[0].box[0][1])
        return alle

    def connect_staff_lines(staff_lines, unit_size):
        return [Seg(i, li) for i, li in enumerate(verbinde(staff_lines, unit_size))]

    def raw_init(self, staff_id, lines, anchors):
        c = np.concatenate([f.contours for li in lines for f in li.staff_fragments])
        Rot.__init__(self, cv2.minAreaRect(c), c.reshape(-1, 2), staff_id)
        self.staff_id, self.lines, self.anchors = staff_id, lines, anchors
        self.min_x = self.center[0] - self.size[0] / 2
        self.max_x = self.center[0] + self.size[0] / 2
        self.min_y = self.center[1] - self.size[1] / 2
        self.max_y = self.center[1] + self.size[1] / 2

    def find_raw(anchors, staff_fragments):
        """Rahmen (minAreaRect) nur für die fertigen Systeme statt für jeden Zwischenstand; Stücke über Nummern vergleichen."""
        nummer = {}

        def nr(b):
            return nummer.setdefault(b.box, len(nummer))

        nrs = {id(f): nr(f) for f in staff_fragments}
        hoehe = [f.center[1] for f in staff_fragments]
        systeme = []  # [Nummer, fünf Linien (debug_id, Stücke, Nummern), Anker]

        def linie(debug_id, stuecke):
            stuecke = sorted(stuecke, key=lambda b: b.box[0][0])
            return debug_id, stuecke, {nrs.get(id(f)) if id(f) in nrs else nr(f) for f in stuecke}

        for lauf, anker in enumerate(anchors):
            soll = [linie(li.debug_id, li.staff_fragments) for li in anker.staff_lines]
            alt = next((s for s in systeme if any(li[2] <= s[1][i][2] for i, li in enumerate(soll))), None)
            lo, hi = anker.zone.start, anker.zone.stop
            listen = verbinde([f for f, y in zip(staff_fragments, hoehe) if lo <= y <= hi], anker.average_unit_size)
            wo = {}
            for i, li in enumerate(listen):
                for f in li:
                    wo.setdefault(nrs[id(f)], []).append(i)
            neu = []
            for li in soll:
                erste, *rest = li[2]
                treffer = set(wo.get(erste, ()))
                for k in rest:
                    treffer.intersection_update(wo.get(k, ()))
                    if not treffer:
                        break
                if len(treffer) == 1:
                    i = treffer.pop()
                    neu.append(linie(i, listen[i]))
                else:
                    neu.append(li)
            if alt is None:
                systeme.append([lauf, neu, [anker]])
                continue
            systeme = [s for s in systeme if s is not alt]
            zusammen = []
            for i, vorher in enumerate(alt[1]):
                debug_id, stuecke, menge = neu[i]
                stuecke, menge = list(stuecke), set(menge)
                for f in vorher[1]:
                    k = nrs[id(f)] if id(f) in nrs else nr(f)
                    if k not in menge:
                        menge.add(k)
                        stuecke.append(f)
                zusammen.append(linie(debug_id, stuecke))
            systeme.append([alt[0], zusammen, alt[2] + [anker]])
        return [Raw(n, [Seg(d, st) for d, st, _ in linien], ank) for n, linien, ank in systeme]

    def break_wide(fragments, limit=100):
        aus = []
        for f in fragments:
            while f.size[0] > limit:
                c = f.contours
                xs = c[:, 0, 0]
                links = xs < xs.min() + limit
                a, b = c[links], c[~links]
                if len(a) == 0 or len(b) == 0:
                    break
                a = a[np.argsort(a[:, 0, 0], kind="stable")]
                b = b[np.argsort(b[:, 0, 0], kind="stable")]
                aus.append(bb.create_rotated_bounding_box(np.concatenate((a, b[:1])), f.debug_id))
                f = bb.create_rotated_bounding_box(np.concatenate((b, b[:1])), f.debug_id)
            aus.append(f)
        return aus

    # ---- Anker: fünf parallele Linien an einem Zeichen --------------------------------------------------------------
    def halb(box):
        (_, _), (w, h), a = box
        c, s = abs(math.cos(math.radians(a))), abs(math.sin(math.radians(a)))
        return (w * c + h * s) / 2, (w * s + h * c) / 2

    def find_staff_anchors(staff_lines, anchor_symbols, are_clefs=False):
        aus = []
        n = constants.number_of_lines_on_a_staff
        if not staff_lines or not anchor_symbols:
            return aus
        mitte = np.array([b.box[0] for b in staff_lines], np.float64)
        weit = np.array([halb(b.box) for b in staff_lines], np.float64) + 2.0  # Vorfilter mit Rand, die Schnittprüfung entscheidet
        for zeichen in anchor_symbols:
            for dx in ((-10, 0, 10, 30, 60, 80) if are_clefs else (-10, -5, 0, 5, 10)):
                symbol = zeichen.move_to_x_horizontal_by(dx) if dx else zeichen
                unit = round(symbol.size[1] / (n - 1))
                dick = symbol.make_box_taller(unit)
                hx, hy = halb(dick.box)
                nah = np.nonzero((np.abs(mitte[:, 0] - dick.box[0][0]) <= weit[:, 0] + hx) & (np.abs(mitte[:, 1] - dick.box[0][1]) <= weit[:, 1] + hy))[0]
                if len(nah) < n:
                    continue
                treffer = [b for b in (staff_lines[i] for i in nah) if cv2.rotatedRectangleIntersection(b.box, dick.box)[0] != cv2.INTERSECT_NONE]
                listen = verbinde(treffer, unit)
                if len(listen) < n:
                    continue
                linien = [Seg(i, li) for i, li in enumerate(listen)]
                if len(linien) > n:
                    linien = [li for li in linien if (li.max_x - li.min_x) > constants.is_short_connected_line(unit)]
                if len(linien) != n or not sd.are_lines_parallel(linien, unit) or sd.are_lines_crossing(linien):
                    continue
                if not are_clefs and not sd.begins_or_ends_on_one_staff_line(symbol, linien, unit):
                    continue
                aus.append(sd.StaffAnchor(linien, symbol))
        return aus

    def center_extrapolated(self, x):
        try:
            t = self._vb_t
        except AttributeError:
            t = self._vb_t = np.tan(self.box[2] / 180 * np.pi)
        return (x - self.box[0][0]) * t + self.box[0][1]

    # ---- Linien je Bildstreifen: Zählen und Spitzen suchen ----------------------------------------------------------
    def find_horizontal_lines(image, unit_size, line_threshold=0.0):
        count = np.count_nonzero(image > 0, axis=1).astype(np.uint16)
        count = np.insert(count, [0, len(count)], [0, 0])
        if np.std(count) == 0:
            return []
        norm = (count - np.mean(count)) / np.std(count)
        centers, _ = fp.find_peaks(norm, height=line_threshold, distance=0.7 * unit_size, prominence=1)
        centers -= 1
        if len(centers) < constants.number_of_lines_on_a_staff:
            return []
        norm = norm[1:-1]
        _, groups = sd.filter_line_peaks(centers, norm)
        je = {}
        for i, center in enumerate(centers):
            je.setdefault(groups[i], []).append(center)
        return [sorted(g) for g in je.values() if len(g) == constants.number_of_lines_on_a_staff]

    def find_peaks(x, height=None, distance=None, prominence=None):
        """homrs Fassung, gerechnet auf einer Python-Liste statt Zugriff für Zugriff auf ein numpy-Feld"""
        a = np.asarray(x)
        if a.ndim != 1:
            raise ValueError("x must be 1D")
        leer = np.array([], dtype=int), {}
        x = a.tolist()
        n = len(x)
        if n < 3:
            return leer
        peaks = []
        i = 1
        while i < n - 1:
            if x[i] < x[i - 1]:
                i += 1
                continue
            j = i
            while j < n - 1 and x[j] == x[j + 1]:
                j += 1
            if j < n - 1 and x[j] > x[j + 1]:
                peaks.append((i + j) // 2)
            i = j + 1
        if height is not None:
            peaks = [p for p in peaks if x[p] >= height]
        if prominence is not None:
            gut = []
            for p in peaks:
                v = x[p]
                li = re = v
                for k in range(p - 1, -1, -1):
                    if x[k] > v:
                        break
                    if x[k] < li:
                        li = x[k]
                for k in range(p + 1, n):
                    if x[k] > v:
                        break
                    if x[k] < re:
                        re = x[k]
                if v - max(li, re) >= prominence:
                    gut.append(p)
            peaks = gut
        if not peaks:
            return leer
        peaks = np.array(peaks, dtype=int)
        if distance is not None and len(peaks) > 1:
            keep = []
            for p in peaks[np.argsort(a[peaks])[::-1]].tolist():
                if all(abs(k - p) >= distance for k in keep):
                    keep.append(p)
            peaks = np.array(sorted(keep), dtype=int)
        return peaks, {}

    # ---- Punkt eines Systems an einer Stelle ------------------------------------------------------------------------
    def staff_get_at(self, x):
        g = self.grid
        try:
            xs, von = self._vb_xs
            if von is not g or len(xs) != len(g):
                raise AttributeError
        except AttributeError:
            xs = [float(p.x) for p in g]
            self._vb_xs = (xs, g)
        x = float(x)
        d = [abs(p - x) for p in xs]
        m = min(d)
        return None if m > constants.staff_position_tolerance else g[d.index(m)]

    sd.connect_staff_lines, sd.find_raw_staffs_by_connecting_line_fragments = connect_staff_lines, find_raw
    sd.break_wide_fragments, sd.find_staff_anchors, sd.find_horizontal_lines = break_wide, find_staff_anchors, find_horizontal_lines
    Raw.__init__, Rot.get_center_extrapolated, fp.find_peaks, model.Staff.get_at = raw_init, center_extrapolated, find_peaks, staff_get_at
    import homr.main as hm

    hm.break_wide_fragments = break_wide
