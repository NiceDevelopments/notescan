"""
Einstieg für die Notenerkennung in „Vom Blatt“.

Ruft homr (AGPL-3.0, https://github.com/liebharc/homr) ohne Kommandozeile auf, mit
Modellpfaden aus der App und Fortschrittsmeldungen an Kotlin. Liefert MusicXML als Text.
"""
import io
import os
import re
import sys
import threading
import xml.etree.ElementTree as ET

_configured = False


def _compat() -> None:
    """Brücken für die älteren Paketversionen auf Android (OpenCV 4.5, numpy 1.26)."""
    import types

    import cv2

    if "cv2.typing" not in sys.modules:
        try:
            import cv2.typing  # noqa: F401
        except Exception:
            from typing import Any

            mod = types.ModuleType("cv2.typing")
            mod.__getattr__ = lambda name: Any  # type: ignore[attr-defined]
            sys.modules["cv2.typing"] = mod
            cv2.typing = mod  # type: ignore[attr-defined]

    # OpenCV 4.5.1 verlangt für Größenangaben (dsize) ein Tupel aus int; homr übergibt teils
    # numpy-Arrays oder Listen, was erst neuere Versionen akzeptieren.
    if not getattr(cv2, "_vomblatt_patched", False):
        def _size(v):
            if v is None or isinstance(v, tuple):
                return v
            try:
                return tuple(int(x) for x in v)
            except TypeError:
                return v

        def _wrap(name, index):
            orig = getattr(cv2, name, None)
            if orig is None:
                return

            def fn(*args, **kwargs):
                if len(args) > index:
                    args = list(args)
                    args[index] = _size(args[index])
                if "dsize" in kwargs:
                    kwargs["dsize"] = _size(kwargs["dsize"])
                return orig(*args, **kwargs)

            setattr(cv2, name, fn)

        for _name, _index in (("resize", 1), ("warpAffine", 2), ("warpPerspective", 2)):
            _wrap(_name, _index)
        _small_morphology(cv2)
        cv2._vomblatt_patched = True  # type: ignore[attr-defined]


def _small_morphology(cv2) -> None:
    """
    OpenCV 4.5.1 stürzt auf ARM (Handy) bei Morphologie auf sehr kleinen Bildern ab (Schreibzugriff hinter den
    Puffer, nur auf ARM – Emulator und PC laufen). Kleine Bilder deshalb vorher mit einem neutralen Rand vergrößern
    und danach wieder zuschneiden: bei dilate der kleinste, bei erode der größte Wert – das Ergebnis ist dasselbe.
    """
    import numpy as np

    import vomblatt_netz

    MIN = 48
    orig_dilate, orig_erode, orig_morph = cv2.dilate, cv2.erode, cv2.morphologyEx
    cv2._vb_orig = (orig_dilate, orig_erode, cv2.GaussianBlur)
    # Eigener Rechenkern (nur in der App): große Ellipsen und starkes Weichzeichnen, Ergebnis Bit für Bit wie OpenCV
    eigen = vomblatt_netz.bild_an()
    if eigen:
        cv2.GaussianBlur = vomblatt_netz.weich(cv2.GaussianBlur)
    cv2.imread = vomblatt_netz.bild_lesen(cv2.imread)

    def _schnell(src, kernel, args, kwargs, weg):
        if not eigen or args or any(k != "iterations" or v != 1 for k, v in kwargs.items()):
            return None
        return vomblatt_netz.morph(src, kernel, weg)

    def _pad_amount(src, kernel, iterations):
        kh, kw = (kernel.shape[:2] if kernel is not None and hasattr(kernel, "shape") else (3, 3))
        it = max(1, int(iterations or 1))
        return max(MIN, kh * it + 2, kw * it + 2)

    def _limits(src):
        if src.dtype == np.uint8:
            return 0, 255
        if src.dtype == np.bool_:
            return False, True
        if np.issubdtype(src.dtype, np.integer):
            info = np.iinfo(src.dtype); return info.min, info.max
        return -np.inf, np.inf

    def _small(src):
        return isinstance(src, np.ndarray) and src.ndim >= 2 and (src.shape[0] < MIN or src.shape[1] < MIN)

    def _run(fn, src, kernel, args, kwargs, fill):
        iterations = kwargs.get("iterations", args[2] if len(args) > 2 else 1)
        p = _pad_amount(src, kernel, iterations)
        pad = [(p, p), (p, p)] + [(0, 0)] * (src.ndim - 2)
        big = np.pad(src, pad, mode="constant", constant_values=fill)
        out = fn(big, kernel, *args, **kwargs)
        return np.ascontiguousarray(out[p:p + src.shape[0], p:p + src.shape[1]])

    def dilate(src, kernel, *args, **kwargs):
        out = _schnell(src, kernel, args, kwargs, False)
        if out is not None:
            return out
        if not _small(src):
            return orig_dilate(src, kernel, *args, **kwargs)
        return _run(orig_dilate, src, kernel, args, kwargs, _limits(src)[0])

    def erode(src, kernel, *args, **kwargs):
        out = _schnell(src, kernel, args, kwargs, True)
        if out is not None:
            return out
        if not _small(src):
            return orig_erode(src, kernel, *args, **kwargs)
        return _run(orig_erode, src, kernel, args, kwargs, _limits(src)[1])

    def morphologyEx(src, op, kernel, *args, **kwargs):
        if op in (cv2.MORPH_OPEN, cv2.MORPH_CLOSE):
            out = _schnell(src, kernel, args, kwargs, op == cv2.MORPH_OPEN)
            if out is not None:
                return vomblatt_netz.morph(out, kernel, op == cv2.MORPH_CLOSE)
        if not _small(src):
            return orig_morph(src, op, kernel, *args, **kwargs)
        it = kwargs.get("iterations", 1)
        if op == cv2.MORPH_OPEN:
            return dilate(erode(src, kernel, iterations=it), kernel, iterations=it)
        if op == cv2.MORPH_CLOSE:
            return erode(dilate(src, kernel, iterations=it), kernel, iterations=it)
        if op == cv2.MORPH_GRADIENT:
            return cv2.subtract(dilate(src, kernel, iterations=it), erode(src, kernel, iterations=it))
        # übrige Arten: mit Randspiegelung vergrößern (für die verwendeten Fälle nicht nötig)
        p = _pad_amount(src, kernel, it)
        big = cv2.copyMakeBorder(src, p, p, p, p, cv2.BORDER_REPLICATE)
        out = orig_morph(big, op, kernel, *args, **kwargs)
        return np.ascontiguousarray(out[p:p + src.shape[0], p:p + src.shape[1]])

    cv2.dilate, cv2.erode, cv2.morphologyEx = dilate, erode, morphologyEx


_fault_file = None


def install_faulthandler(path: str) -> None:
    """Bei einem Absturz in nativem Code (OpenCV, numpy) die Python-Aufrufstellen in [path] schreiben."""
    global _fault_file
    import faulthandler

    try:
        _fault_file = open(path, "a")
        _fault_file.write("--- Start ---" + chr(10))
        _fault_file.flush()
        faulthandler.enable(file=_fault_file, all_threads=True)
    except Exception as e:
        print("faulthandler:", e, file=sys.stderr)


def prepare(models_dir: str) -> None:
    """Alles laden, was die Erkennung braucht – beim Öffnen der Kamera bzw. während das Foto vorbereitet wird."""
    configure(models_dir)
    import homr.main  # noqa: F401  (zieht die übrigen homr-Module nach)
    import vomblatt_netz

    vomblatt_netz.vorladen()


def release() -> None:
    """Netze schließen (gibt ihren Speicher frei)."""
    import vomblatt_netz

    vomblatt_netz.schliessen()


def configure(models_dir: str) -> None:
    """Modellpfade setzen – muss vor dem Import der homr-Module laufen, die sie übernehmen."""
    global _configured
    if _configured:
        return
    # Mehrere Python-Fäden arbeiten nebeneinander: Wer aus OpenCV oder dem Rechenkern zurückkommt, soll nicht jedes Mal
    # bis zu 5 ms (Vorgabe) auf einen anderen warten müssen
    sys.setswitchinterval(0.0005)
    _compat()
    import homr.segmentation.config as seg

    seg.segnet_path_onnx = os.path.join(models_dir, os.path.basename(seg.segnet_path_onnx))
    seg.segnet_path_onnx_fp16 = seg.segnet_path_onnx

    import homr.staff_relations as rel

    rel.model_path = os.path.join(models_dir, os.path.basename(rel.model_path))
    rel.horizontal_model_path = os.path.join(models_dir, os.path.basename(rel.horizontal_model_path))
    # Standardargumente wurden beim Import gebunden – Funktionen mit neuen Pfaden versehen
    rel.StaffRelationModel.__init__.__defaults__ = (rel.model_path,)
    rel.get_model.__defaults__ = (rel.model_path,)

    _patch_piano_grouping(rel)
    _patch_time_signatures()
    _patch_box_merging()
    import vomblatt_fast

    vomblatt_fast.patch()
    import vomblatt_netz

    vomblatt_netz.netze_einsetzen(models_dir)

    import homr.transformer.configs as cfg

    _orig_init = cfg.FilePaths.__init__

    def _init(self, *a, **k):
        _orig_init(self, *a, **k)
        for attr in ("encoder_path", "decoder_path", "encoder_path_fp16", "decoder_path_fp16"):
            setattr(self, attr, os.path.join(models_dir, os.path.basename(getattr(self, attr))))

    cfg.FilePaths.__init__ = _init
    cfg.default_config = cfg.Config()
    _configured = True


def _patch_box_merging() -> None:
    """
    Tempo: homr vergleicht beim Zusammenfassen überlappender Rahmen jede Gruppe mit jeder (Bohemian S. 5: 1,6 Mio.
    Paarprüfungen, ~5 s auf dem Handy). Die Schnellprüfung darin (Mittelpunktabstand > Summe der großen Achsen → keine
    Berührung) lässt sich vorab für ganze Gruppen machen: nach x sortiert werden nur Gruppen verglichen, deren Bereiche
    [Mitte − Achse, Mitte + Achse] sich in x und y überschneiden. Übersprungen werden nur Paare, die homrs eigene
    Prüfung ohnehin verwürfe – Gruppen und ihre Reihenfolge bleiben identisch (Union-Find, Ausgabe nach Index).
    """
    import homr.bounding_boxes as bb

    if getattr(bb, "_vomblatt_merge", False) or os.environ.get("VOMBLATT_ORIGINAL_MERGE"):
        return

    def extent(group):
        x0 = y0 = float("inf")
        x1 = y1 = float("-inf")
        for b in group:
            (cx, cy), axes, _ = b.rotated_box if isinstance(b, bb.BoundingBox) else b.box
            r = max(axes) + 1e-3  # Marge gegen Rundung – nur Vorfilter, homrs Prüfung entscheidet
            x0 = min(x0, cx - r); x1 = max(x1, cx + r); y0 = min(y0, cy - r); y1 = max(y1, cy + r)
        return x0, x1, y0, y1

    def merge(groups):
        n = len(groups)
        uf = bb.UnionFind(n)
        ext = [extent(g) for g in groups]
        order = sorted(range(n), key=lambda k: ext[k][0])
        for a_pos, i in enumerate(order):
            ex = ext[i]
            for j in order[a_pos + 1:]:
                ey = ext[j]
                if ey[0] > ex[1]:
                    break  # alle weiteren beginnen noch weiter rechts
                if ey[2] > ex[3] or ex[2] > ey[3]:
                    continue
                lo, hi = (i, j) if i < j else (j, i)
                if bb._do_groups_overlap(groups[lo], groups[hi]):
                    uf.union(lo, hi)
        merged = {}
        for i in range(n):
            merged.setdefault(uf.find(i), []).extend(groups[i])
        return list(merged.values())

    bb._merge_groups_optimized = merge

    # Schnellprüfung „können sich berühren“: Mitte und große Achse je Rahmen einmal bestimmen und am Objekt merken
    # (Rahmen werden nach dem Anlegen nie verändert); gleiche Rechnung wie homr, ohne isinstance je Aufruf
    def shape_of(o):
        try:
            return o._vb_touch
        except AttributeError:
            pass
        if isinstance(o, bb.BoundingBox):
            c, axes, _ = o.rotated_box
        elif isinstance(o, bb.AngledBoundingBox):
            c, axes, _ = o.box
        else:
            raise ValueError(f"Unknown type {type(o)}")
        v = (c[0], c[1], max(axes))
        o._vb_touch = v
        return v

    def touch(self, other):
        x1, y1, m1 = shape_of(self)
        x2, y2, m2 = shape_of(other)
        distance = ((x1 - x2) ** 2 + (y1 - y2) ** 2) ** 0.5
        return not distance > m1 + m2

    bb.AngledBoundingBox._can_shapes_possibly_touch = touch
    bb._vomblatt_merge = True


def _patch_time_signatures() -> None:
    """
    Taktartwechsel: homrs Modell liest von einer Taktart nur den Nenner („timeSignature/4“), den Zähler schätzt
    der MusicXML-Erzeuger aus den Taktlängen bis zur nächsten Taktart. homrs Aufräumen verwirft aber jede Taktart,
    die wie die vorige aussieht – bei gleichem Nenner also jeden Wechsel (4/4 → 5/4 → 4/4, Bohemian Rhapsody T. 3).
    Hier bleibt eine Taktart erhalten, sobald seit der vorigen Noten standen; nur unmittelbare Wiederholungen
    (z. B. je System oben und unten) fallen weg. Ändert sich der geschätzte Zähler nicht, ist es kein Wechsel.
    """
    import homr.transformer.vocabulary as voc

    if getattr(voc, "_vomblatt_times", False):
        return
    orig = voc._remove_redudant_clefs_keys_and_time_signatures

    def keep_times(chords):
        # Schlüssel dem richtigen System zuordnen, bevor homr „doppelte“ Schlüssel entfernt
        try:
            flat = [sym for c in chords for sym in c]
            _fix_clef_positions([flat])
            fixed = _add_missing_clefs(flat)
            if len(fixed) != len(flat):
                # eingefügte Schlüssel als eigene Gruppen an ihre Stelle
                inserted = {id(x) for x in fixed} - {id(x) for x in flat}
                regrouped, k = [], 0
                for c in chords:
                    for sym in c:
                        while k < len(fixed) and id(fixed[k]) in inserted:
                            regrouped.append([fixed[k]]); k += 1
                        k += 1
                    regrouped.append(c)
                chords = regrouped
        except Exception as e:  # Nachbesserung darf die Erkennung nie verhindern
            print("Schlüssel:", e, file=sys.stderr)
        # Taktarten markieren, die nach Noten stehen; homrs Funktion entfernt sie sonst
        marked = []
        time = ""
        notes_since = True
        for chord in chords:
            out = []
            for sym in chord:
                r = sym.rhythm
                if r.startswith("timeSignature"):
                    if r != time or notes_since:
                        time = r
                        notes_since = False
                        out.append(("keep", sym))
                    continue
                if r.startswith(("note", "rest", "measureRest")):
                    notes_since = True
                out.append(("pass", sym))
            marked.append(out)
        cleaned = orig([[s for k, s in c if k == "pass"] for c in marked])
        # Taktarten wieder an ihre Stelle (vor den übrigen Zeichen des Akkords, wie bei homr)
        result = []
        for c, rest in zip(marked, cleaned):
            times = [s for k, s in c if k == "keep"]
            result.append(times + rest if times else rest)
        return result

    voc._remove_redudant_clefs_keys_and_time_signatures = keep_times
    voc._vomblatt_times = True


def _page_gray():
    """Graubild der Segmentierung – gleiche Koordinaten wie Notenlinien und Taktstriche."""
    import numpy as np

    pred = _last_predictions.get("p")
    if pred is None:
        return None
    gray = np.asarray(pred.preprocessed)
    return gray.mean(axis=2) if gray.ndim == 3 else gray


def _runs_through(gray, x, y0, y1, slope, ls, broad=0.9) -> bool:
    """
    Läuft bei x ein dünner, gerader Strich von y0 (unterste Linie des oberen Systems) bis y1 (oberste des unteren)?
    [slope]: Neigung der Notenlinien – der Strich steht senkrecht darauf. [broad]: So breit darf Dunkles daneben sein (Klammer).
    """
    import numpy as np

    a, b = int(round(y0 + 0.4 * ls)), int(round(y1 - 0.4 * ls))
    if b - a < 1.0 * ls:
        return False
    side = max(2, int(round(1.1 * ls)))
    reach = max(1, int(round(0.45 * ls)))
    rows = []
    for y in range(max(0, a), min(gray.shape[0], b)):
        c = int(round(x - slope * (y - y0)))
        if c - reach - side < 0 or c + reach + side >= gray.shape[1]:
            return False
        rows.append(gray[y, c - reach - side:c + reach + side + 1])
    if not rows:
        return False
    m = np.array(rows, float)
    paper = np.percentile(m, 85)
    ink = max(22.0, 0.3 * (paper - m.min()))
    # derselbe schmale Streifen ist fast über die ganze Lücke deutlich dunkler als das Papier links und rechts davon;
    # die Kante eines Schattens (Falz, Seitenrand) ist es nur gegenüber einer Seite
    best = 0.0
    for c in range(side, side + 2 * reach + 1):
        line = m[:, c - 1:c + 2].min(axis=1)
        free = np.minimum(m[:, max(0, c - side):c - 1].max(axis=1), m[:, c + 2:c + side + 1].max(axis=1))
        best = max(best, float((free - line > ink).mean()))
    wide = (m < paper - ink).mean(axis=0)
    return best >= 0.9 and float((wide > 0.8).sum()) <= max(3.0, broad * ls)


def _gap_at(upper, lower, x):
    """Unterste Linie oben, oberste Linie unten, Neigung und Linienabstand an der Stelle x; [upper]/[lower]: Punkte (x, 5 Linien)."""
    import numpy as np

    xs, ys = upper[0], upper[1]
    y0 = float(np.interp(x, xs, ys[:, 4]))
    y1 = float(np.interp(x, lower[0], lower[1][:, 0]))
    k = float(np.polyfit(xs, ys[:, 4], 1)[0]) if len(xs) > 1 else 0.0
    return y0, y1, k, float(np.median(np.diff(ys, axis=1)))


def _lines_of(staff, first=0):
    import numpy as np

    return np.array([float(p.x) for p in staff.grid]), np.array([[float(v) for v in p.y[first:first + 5]] for p in staff.grid])


def _same_start(gray, upper, lower) -> bool:
    """
    Verbindet links am Zeilenanfang ein Strich die beiden Systeme? So sind Systeme gedruckt, die zusammen klingen.
    Die Notenlinien beider Systeme beginnen genau an diesem Strich – an Falz oder Seitenrand nicht.
    """
    import numpy as np

    a, b = _lines_of(upper), _lines_of(lower)
    left = max(float(a[0].min()), float(b[0].min()))
    y0, y1, k, ls = _gap_at(a, b, left)
    if y1 - y0 < ls:
        return False

    def touches(g, x):
        hit = 0
        for li in range(5):
            y = float(np.interp(x + ls, g[0], g[1][:, li])) - k * 0.5 * ls
            x0, x1 = int(round(x + 0.2 * ls)), int(round(x + 1.0 * ls)) + 1
            box = gray[max(0, int(y - 0.35 * ls)):int(y + 0.35 * ls) + 2, max(0, x0):x1]
            gap = gray[max(0, int(y + 0.35 * ls)):int(y + 0.65 * ls) + 1, max(0, x0):x1]
            if box.size and gap.size:
                hit += float((box.min(axis=0) < np.median(gap) - 25).mean()) > 0.75
        return hit >= 4

    for d in np.arange(-2.0, 1.01, 0.25):
        x = left + d * ls
        if _runs_through(gray, x, y0, y1, k, ls, 1.8) and touches(a, x) and touches(b, x - k * (y1 - y0)):
            return True
    return False


def _bars_between(gray, a, b) -> tuple:
    """(durchgehende, alle) Taktstriche zwischen zwei Nachbarsystemen; der Strich am Zeilenanfang verbindet immer alles und zählt nicht."""
    import numpy as np

    left, right = max(a[0].min(), b[0].min()), min(a[0].max(), b[0].max())
    _, _, _, ls = _gap_at(a, b, (left + right) / 2)
    xs = []
    for bx, by in sorted((float(q.center[0]), float(q.center[1])) for q in _last_predictions.get("bars", [])):
        if not left + 5 * ls < bx <= right + 2 * ls:
            continue
        near = any(np.interp(bx, g[0], g[1][:, 0]) - 2 * ls <= by <= np.interp(bx, g[0], g[1][:, 4]) + 2 * ls for g in (a, b))
        if near and (not xs or bx - xs[-1] > 1.5 * ls):
            xs.append(bx)
    through = 0
    for bx in xs:
        y0, y1, k, l2 = _gap_at(a, b, bx)
        through += any(_runs_through(gray, bx + d * ls, y0, y1, k, l2) for d in (0.0, -0.5, 0.5))
    return through, len(xs)


def _bar_joins(multi_staffs) -> list:
    """
    Welche Nachbarsysteme verbinden die Taktstriche (Klavier, Streicher- oder Bläsergruppe)? Bei Gesang und Solostimmen steht
    dazwischen Luft. Je Stimme (Reihenfolge wie im MusicXML): {"inner": innerhalb eines Klaviersystems, "next": zur nächsten Stimme};
    True, False oder None, wenn es sich nicht messen lässt.
    """
    gray = _page_gray()
    n = max((len(ms.staffs) for ms in multi_staffs), default=0)
    votes = [{"inner": [0, 0], "next": [0, 0]} for _ in range(n)]
    if gray is None:
        return []
    for ms in multi_staffs:
        if len(ms.staffs) != n:
            continue
        rows = []
        for vi, st in enumerate(ms.staffs):
            lines = len(st.grid[0].y)
            rows.append((vi, _lines_of(st)))
            if lines >= 10:
                rows.append((vi, _lines_of(st, 5)))
        for (va, a), (vb, b) in zip(rows, rows[1:]):
            v = votes[va]["inner" if va == vb else "next"]
            through, count = _bars_between(gray, a, b)
            v[0] += through
            v[1] += count
    if _debug():
        print("Taktstriche durch die Lücken:", votes, file=sys.stderr)
    # homr hält lange Hälse gern für Taktstriche – die gehen nie durch; ein knappes Drittel genügt deshalb
    def says(v):
        return None if v[1] == 0 else v[0] >= max(1, 0.3 * v[1])
    out = [{k: says(v) for k, v in e.items()} for e in votes]
    # Steht das Klavier in anderen Zeilen allein, ist es ein Klavier mit einem dritten System, kein Satz aus drei Stimmen
    layouts = {tuple(len(st.grid[0].y) >= 10 for st in ms.staffs) for ms in multi_staffs}
    if n == 2 and layouts == {(False, True), (True,)}:
        out[0]["next"] = False
    return out


def _score_voices(multi_staffs) -> set:
    """Einzelsysteme eines mehrstimmigen Satzes: Die Taktstriche verbinden sie mit mindestens zwei weiteren Systemen (Klavier: nur zwei)."""
    n = max((len(ms.staffs) for ms in multi_staffs), default=0)
    full = next((ms for ms in multi_staffs if len(ms.staffs) == n), None)
    joins = _bar_joins(multi_staffs)
    if full is None or len(joins) != n:
        return set()
    piano = [len(st.grid[0].y) >= 10 for st in full.staffs]
    out, run = set(), [0]
    for i in range(n):
        if i + 1 < n and joins[i]["next"]:
            run.append(i + 1)
            continue
        if sum(2 if piano[j] else 1 for j in run) >= 3:
            out.update(j for j in run if not piano[j])
        run = [i + 1]
    return out


def _three_staff_piano(rel, staffs, pairs, probs) -> None:
    """
    Klavier auf drei Systemen (Skrjabin, Debussy): Einzelne Zeilen einer Klavierseite haben ein drittes System, die Taktstriche laufen durch
    alle drei. homr sieht darin mal das obere, mal das untere Paar als Klavier, und mit zwei verschiedenen Aufteilungen liest es die ganze Seite
    als eine einzige Stimme. Hier ist es immer das untere Paar, das obere System die weitere Stimme. Nur wenn auf derselben Seite auch
    Zeilen mit genau einem Klavierpaar stehen – ein Trio und ein Lied mit Klavier haben in jeder Zeile drei Systeme.
    """
    rows = [[0]]
    at = {}
    for k, (i, j) in enumerate(pairs):
        if j == i + 1:
            at[i] = k
    for i in range(1, len(staffs)):
        if i - 1 in at and probs[at[i - 1]][rel.SEPARATE] < 0.5:
            rows[-1].append(i)
        else:
            rows.append([i])
    three = [r for r in rows if len(r) == 3]
    two = [r for r in rows if len(r) == 2 and int(probs[at[r[0]]].argmax()) == rel.GRAND_STAFF]
    if not three or not two or len(three) + len(two) != len(rows) or any(st.is_grandstaff for st in staffs):
        return
    gray = _page_gray()
    if gray is None:
        return
    for r in three:
        for a, b in zip(r, r[1:]):
            through, count = _bars_between(gray, _lines_of(staffs[a]), _lines_of(staffs[b]))
            if through < max(1, 0.3 * count):
                return
    for a, b, _ in three:
        probs[at[a]] = [0.0, 1.0, 0.0]
        probs[at[b]] = [0.0, 0.0, 1.0]
    print("Klavier auf drei Systemen in", len(three), "von", len(rows), "Zeilen", file=sys.stderr)


def _own_bars(line) -> list:
    """x-Lagen der Taktstriche eines Notensystems ohne Zeilenanfang und Zeilenende (dort stehen sie in jeder Zeile gleich)."""
    import numpy as np

    left, right = line[0].min(), line[0].max()
    ls = float(np.median(np.diff(line[1], axis=1)))
    xs = []
    for bx, by in sorted((float(q.center[0]), float(q.center[1])) for q in _last_predictions.get("bars", [])):
        if left + 5 * ls < bx < right - 3 * ls and (not xs or bx - xs[-1] > 1.5 * ls) \
                and np.interp(bx, line[0], line[1][:, 0]) - 2 * ls <= by <= np.interp(bx, line[0], line[1][:, 4]) + 2 * ls:
            xs.append(bx)
    return xs


def _rows_by_bars(staffs, pairs) -> int:
    """
    Alte Drucke ziehen die Taktstriche nicht durch. Dafür stehen sie in zusammengehörigen Systemen genau untereinander und in der
    nächsten Zeile woanders. Rückgabe: Systeme je Zeile (2–4), wenn sich dieses Muster über die ganze Seite wiederholt, sonst 0.
    """
    import numpy as np

    n = len(staffs)
    at = {(i, j): k for k, (i, j) in enumerate(pairs)}
    if n < 4 or any((i, i + 1) not in at for i in range(n - 1)):
        return 0
    lines = [_lines_of(s) for s in staffs]
    # Ist der Zeilenanfang im Bild, sagen Klammer und Anfangsstrich Bescheid. Ein einstimmiges Lied (A A B B) hätte dasselbe Muster.
    cut = [g[0].min() < 5 * float(np.median(np.diff(g[1], axis=1))) for g in lines]
    if _debug():
        print("Zeilen am Bildrand abgeschnitten:", sum(cut), "von", n, file=sys.stderr)
    if sum(cut) < 0.6 * n:
        return 0
    bars = [_own_bars(g) for g in lines]
    same, gaps = [], []
    for i in range(n - 1):
        ls = float(np.median(np.diff(lines[i][1], axis=1)))
        a, b = sorted((bars[i], bars[i + 1]), key=len)
        # auf schrägen Fotos steht der Taktstrich senkrecht auf den Notenlinien
        slope = float(np.polyfit(lines[i][0], lines[i][1][:, 2], 1)[0])
        d = float(np.median(lines[i + 1][1][:, 2]) - np.median(lines[i][1][:, 2])) * slope
        sign = 1 if a is bars[i] else -1
        x = np.linspace(max(lines[i][0].min(), lines[i + 1][0].min()), min(lines[i][0].max(), lines[i + 1][0].max()), 9)
        gaps.append(float(np.median(np.interp(x, lines[i + 1][0], lines[i + 1][1][:, 0]) - np.interp(x, lines[i][0], lines[i][1][:, 4]))) / ls)
        same.append((sum(any(abs(x - sign * d - y) < 1.2 * ls for y in b) for x in a), len(a)))
    if _debug():
        print("Taktstriche untereinander:", same, [round(g, 1) for g in gaps], file=sys.stderr)
    for p in (2, 3, 4):
        if n % p or n // p < 2:
            continue
        inner = [same[i] for i in range(n - 1) if (i + 1) % p]
        outer = [same[i] for i in range(n - 1) if not (i + 1) % p]
        good = sum(c >= 1 and m >= 0.66 * c for m, c in inner)
        bad = sum(m > 0.5 * c for m, c in outer)
        # Sind alle Takte ähnlich breit, stehen auch Striche verschiedener Zeilen zufällig übereinander; die Abstände müssen es deshalb mit zeigen
        near = max(g for i, g in enumerate(gaps) if (i + 1) % p) < 0.9 * min(g for i, g in enumerate(gaps) if not (i + 1) % p)
        if sum(m for m, _ in inner) >= 5 and good >= 0.8 * len(inner) and near and bad <= 0.5 * len(outer):
            return p
    return 0


def _join_by_bars(rel, staffs, pairs, probs) -> set:
    """
    Fehlen links Klammer und Anfangsstrich (Rand nicht mit im Foto), hält homr die beiden Hände für getrennte Zeilen, und das Stück
    läuft Zeile für Zeile nacheinander ab. Laufen die Taktstriche von einem System zum nächsten durch, gehören sie trotzdem zusammen:
    zwei Systeme sind ein Klavier, drei und mehr ein Satz. Zwischen zwei Notenzeilen läuft nie einer durch.
    Greift nur, wenn mindestens ein als getrennt gelesenes Paar so verbunden ist. Rückgabe: die verbundenen Paare.
    """
    gray = _page_gray()
    if gray is None:
        return set()
    counts = [_bars_between(gray, _lines_of(staffs[i]), _lines_of(staffs[j])) for i, j in pairs]
    tied = {k for k, (t, n) in enumerate(counts) if t >= 1 and t >= 0.6 * n}
    if sum(counts[k][0] for k in tied) < 3:
        tied = set()
    rows = _rows_by_bars(staffs, pairs)
    if rows and all((i + 1) % rows for i, _ in (pairs[k] for k in tied)):
        lone = {k for k, (i, _) in enumerate(pairs) if (i + 1) % rows and k not in tied}
    else:
        lone = set()
    if not any(int(probs[k].argmax()) == rel.SEPARATE for k in tied | lone):
        return set()
    group = {}
    for k in sorted(tied, key=lambda k: pairs[k]):
        i, j = pairs[k]
        g = group.get(i, {i}) | group.get(j, {j})
        for s in g:
            group[s] = g
    for k, (i, j) in enumerate(pairs):
        if k in tied:
            if int(probs[k].argmax()) == rel.SEPARATE:
                probs[k] = [0.0, 0.0, 1.0] if len(group[i]) == 2 else [0.0, 1.0, 0.0]
                print(f"Taktstriche: Paar {i}/{j} ist verbunden {counts[k]} ->", rel.CLASSES[int(probs[k].argmax())], file=sys.stderr)
        elif i in group and j in group and counts[k][0] == 0 and counts[k][1] >= 2 and int(probs[k].argmax()) != rel.SEPARATE \
                and not _same_start(gray, staffs[i], staffs[j]):
            probs[k] = [1.0, 0.0, 0.0]
            print(f"Taktstriche: Paar {i}/{j} ist getrennt {counts[k]}", file=sys.stderr)
    for k in lone:
        if int(probs[k].argmax()) == rel.SEPARATE:
            probs[k] = [0.0, 0.0, 1.0] if rows == 2 else [0.0, 1.0, 0.0]
            print("Taktstriche stehen untereinander: Paar", pairs[k], "->", rel.CLASSES[int(probs[k].argmax())], file=sys.stderr)
    return tied | lone


def _line_strength(gray, lines) -> float:
    """Wie kräftig die fünf Notenlinien gedruckt sind: Helligkeitsabstand zum Papier dicht daneben, anteilig (Mitte über die ganze Zeile)."""
    import numpy as np

    xs, ys = lines
    ls = float(np.median(np.diff(ys, axis=1)))
    near, half = max(1, int(round(0.3 * ls))), max(1, int(round(0.5 * ls)))
    at = np.linspace(xs.min() + ls, xs.max() - ls, 80)
    out = []
    for li in range(5):
        seen = []
        for x, y in zip(at.astype(int), np.rint(np.interp(at, xs, ys[:, li])).astype(int)):
            if y - half - 1 < 0 or y + half + 2 > gray.shape[0] or not 0 <= x < gray.shape[1]:
                continue
            paper = max(1.0, min(float(gray[y - half - 1:y - half + 2, x].max()), float(gray[y + half - 1:y + half + 2, x].max())))
            seen.append((paper - float(gray[y - near:y + near + 1, x].min())) / paper)
        out.append(float(np.median(seen)) if seen else 0.0)
    return float(np.median(out))


def _without_ghosts(staffs) -> list:
    """
    Dünnes Papier: Die Rückseite scheint durch, und homr liest ihre blassen Notenlinien als eigene Zeile (gern mitten im Liedtext). Eine
    einzige solche Zeile bringt die Zuordnung der Hände auf der ganzen Seite durcheinander. Echte Zeilen einer Seite sind ähnlich kräftig
    gedruckt (gemessen 0,67–1,26 der üblichen Stärke, auch auf ungleich beleuchteten Fotos), durchscheinende nur 0,08–0,18.
    """
    import numpy as np

    gray = _page_gray()
    if gray is None or len(staffs) < 2:
        return staffs
    strength = [_line_strength(gray, _lines_of(s)) for s in staffs]
    usual = float(np.percentile(strength, 75))
    real = [s for s, k in zip(staffs, strength) if k >= 0.4 * usual]
    if len(real) < len(staffs):
        print("Durchscheinende Rückseite:", len(staffs) - len(real), "Zeilen verworfen", [round(k / usual, 2) for k in strength], file=sys.stderr)
    return real


def _patch_piano_grouping(rel) -> None:
    """
    Klaviersatz: homrs Beziehungsmodell hält bei dichten Seiten manchmal die Bass-Zeile eines
    Systems und die Violin-Zeile des nächsten für „dasselbe System“. Ist die Seite erkennbar
    Klaviersatz (mindestens ein sicheres Klaviersystem), entscheidet bei solchen Paaren der
    Abstand: so eng wie in den sicheren Klaviersystemen → Klaviersystem, deutlich weiter → getrennt.
    Gemessen wird zwischen den Notenlinien selbst, in Linienabständen: Die Rahmen schräg fotografierter
    Zeilen überlappen je nach Neigung verschieden weit („Memories“: 1,2/2,8/4,4 statt überall 5,5).
    """
    import numpy as np

    if getattr(rel, "_vomblatt_grouping", False):
        return
    orig = rel.group_staffs
    join_pieces = rel.join_pieces_with_model

    def join_real_pieces(predictions, staffs):
        try:
            staffs = _without_ghosts(staffs)
        except Exception as e:
            print("Durchscheinende Rückseite:", e, file=sys.stderr)
        return join_pieces(predictions, staffs)

    rel.join_pieces_with_model = join_real_pieces

    def group_staffs(staffs, pairs, probabilities):
        probs = np.array(probabilities, dtype=np.float32).copy()
        if len(pairs) == 0:
            return orig(staffs, pairs, probs)
        # Partitur: Das Modell ist bei großen Lücken unsicher; ein Strich am Zeilenanfang samt durchgehender Taktstriche entscheidet
        try:
            gray = _page_gray()
            for k, (i, j) in enumerate(pairs):
                if gray is not None and 0.5 <= probs[k][rel.SEPARATE] < 0.95 and _same_start(gray, staffs[i], staffs[j]) \
                        and _bars_between(gray, _lines_of(staffs[i]), _lines_of(staffs[j]))[0] > 0:
                    to = rel.GRAND_STAFF if probs[k][rel.GRAND_STAFF] > probs[k][rel.SAME_SYSTEM] else rel.SAME_SYSTEM
                    print(f"Zeilenanfang: Paar {i}/{j} ist verbunden ({probs[k].round(2)}) ->", rel.CLASSES[to], file=sys.stderr)
                    probs[k] = [0.0, float(to == rel.SAME_SYSTEM), float(to == rel.GRAND_STAFF)]
        except Exception as e:
            print("Zeilenanfang:", e, file=sys.stderr)

        tied = set()
        try:
            tied = _join_by_bars(rel, staffs, pairs, probs)
        except Exception as e:
            print("Taktstriche:", e, file=sys.stderr)

        def gap(i, j):
            up, low = staffs[i], staffs[j]
            unit = (up.average_unit_size + low.average_unit_size) / 2
            x = np.linspace(max(up.min_x, low.min_x), min(up.max_x, low.max_x), 9)
            return float(np.median(rel._line_at(low, 0, x) - rel._line_at(up, -1, x))) / unit

        sure = [gap(i, j) for (i, j), p in zip(pairs, probs) if p[rel.GRAND_STAFF] > 0.8]
        if sure:
            grand_gap = float(np.median(sure))
            # Jede Zeile gehört höchstens zu einem Klaviersystem: Die erkannten gelten, dann die engsten Paare.
            # Sonst zieht eine Gesangszeile dicht über dem Klavier die rechte Hand an sich und der Bass fällt heraus.
            taken = {s for pair, p in zip(pairs, probs) if int(p.argmax()) == rel.GRAND_STAFF for s in pair}
            unclear = [(gap(i, j), k) for k, ((i, j), p) in enumerate(zip(pairs, probs))
                       if int(p.argmax()) == rel.SAME_SYSTEM]
            # Systeme, die links ein Strich verbindet, bilden eine Partiturzeile; darin steht höchstens ein Klavier
            linked, row_of = set(), list(range(len(staffs)))
            try:
                gray = _page_gray()
                linked = {k for _, k in unclear if gray is not None and _same_start(gray, staffs[pairs[k][0]], staffs[pairs[k][1]])}
            except Exception as e:
                print("Zeilenanfang:", e, file=sys.stderr)
            linked |= {k for _, k in unclear if k in tied}

            def row(i):
                while row_of[i] != i:
                    i = row_of[i]
                return i

            for k, ((i, j), p) in enumerate(zip(pairs, probs)):
                if k in linked or int(p.argmax()) == rel.GRAND_STAFF:
                    row_of[row(j)] = row(i)
            pianos = {row(i) for (i, _), p in zip(pairs, probs) if int(p.argmax()) == rel.GRAND_STAFF}
            for g, k in sorted(unclear):
                i, j = pairs[k]
                if k in linked:
                    if row(i) in pianos or g > grand_gap * 1.35:
                        probs[k] = [0.0, 1.0, 0.0]
                    else:
                        probs[k] = [0.0, 0.0, 1.0]
                        taken.update((i, j))
                        pianos.add(row(i))
                elif g <= grand_gap * 1.35 and i not in taken and j not in taken:
                    probs[k] = [0.0, 0.0, 1.0]
                    taken.update((i, j))
                else:
                    probs[k] = [1.0, 0.0, 0.0]
                print(f"Klaviersatz: Paar {i}/{j} Abstand {g:.1f} (Klaviersystem {grand_gap:.1f}){' verbunden' if k in linked else ''} ->",
                      rel.CLASSES[int(probs[k].argmax())], file=sys.stderr)
        try:
            _three_staff_piano(rel, staffs, pairs, probs)
        except Exception as e:
            print("Klavier auf drei Systemen:", e, file=sys.stderr)
        return orig(staffs, pairs, probs)

    rel.group_staffs = group_staffs
    rel._vomblatt_grouping = True


_LIFT_ALTER = {"_": 0, "N": 0, "#": 1, "b": -1, "##": 2, "bb": -2}
_ALTER_LIFT = {0: "_", 1: "#", -1: "b", 2: "##", -2: "bb"}
_last_predictions = {}


def _key_alter(fifths: int, step: str) -> int:
    if fifths > 0:
        return 1 if step in "FCGDAEB"[:fifths] else 0
    if fifths < 0:
        return -1 if step in "BEADGCF"[:-fifths] else 0
    return 0


def _is_note(s) -> bool:
    return s.rhythm.startswith("note") and isinstance(s.pitch, str) and len(s.pitch) >= 2 and s.pitch[0] in "CDEFGAB"


def _clef_center(rhythm: str):
    """Diatonische Stufe der Mittellinie für „clef_G2“, „clef_F4“, „clef_C3“ … (None, wenn unbekannt)."""
    try:
        sign, line = rhythm.split("_")[1][0], int(rhythm.split("_")[1][1])
    except (IndexError, ValueError):
        return None
    base = {"G": 4 * 7 + 4, "F": 3 * 7 + 3, "C": 4 * 7 + 0}.get(sign)
    return None if base is None else base + (3 - line) * 2


def _step(pitch: str) -> int:
    return int(pitch[-1]) * 7 + "CDEFGAB".index(pitch[0])


def _fix_clef_positions(voices) -> int:
    """
    Schlüsselwechsel mitten in der Zeile: homrs Modell ordnet den Schlüssel manchmal dem falschen System zu
    (Bohemian Rhapsody T. 27: der zurückkehrende Bassschlüssel des unteren Systems als „upper“ – danach standen
    oben Bass-, unten Violinschlüssel). Die Tonhöhen sind davon unabhängig richtig; entschieden wird deshalb nach
    den folgenden Noten: Der Schlüssel gehört zu dem System, in dem sie mit weniger Hilfslinien stehen.
    """
    fixed = 0
    for seq in voices:
        if not any(getattr(t, "position", "") == "lower" for t in seq if _is_note(t)):
            continue  # kein Klaviersystem
        cur = {"upper": None, "lower": None}
        seen_note = False
        for i, t in enumerate(seq):
            r = t.rhythm
            if r == "newline":
                seen_note = False
                continue
            if _is_note(t):
                seen_note = True
                continue
            if not r.startswith("clef_"):
                continue
            pos = "lower" if t.position == "lower" else "upper"
            other = "upper" if pos == "lower" else "lower"
            new = _clef_center(r)
            if not seen_note or new is None or cur[pos] is None or cur[other] is None:
                cur[pos] = new
                continue
            # folgende Noten je System bis zum nächsten Schlüssel oder Zeilenende (höchstens 16 je System)
            ahead = {"upper": [], "lower": []}
            for u in seq[i + 1:]:
                if u.rhythm == "newline" or u.rhythm.startswith("clef_"):
                    break
                if _is_note(u):
                    lst = ahead["lower" if u.position == "lower" else "upper"]
                    if len(lst) < 16:
                        lst.append(_step(u.pitch))

            def cost(state):
                return sum(max(0, abs(d - state[st]) - 5) for st in ahead for d in ahead[st])

            claimed = dict(cur); claimed[pos] = new
            swapped = dict(cur); swapped[other] = new
            a, b = cost(claimed), cost(swapped)
            if ahead[other] and b + 2 < a and b < 0.5 * a:
                print(f"Schlüssel: {r} gehört ins System {other} (Hilfslinien {a} → {b})", file=sys.stderr)
                t.position = other
                pos, other = other, pos
                fixed += 1
            cur[pos] = new
    return fixed


def _add_missing_clefs(seq) -> list:
    """
    Fehlender Schlüssel am Taktanfang: Ein Wechsel zurück steht im Druck oft direkt vor dem Taktstrich, homrs Modell
    übersieht ihn dann (Bohemian Rhapsody T. 16, 19: Bass-System bleibt im Violinschlüssel, G2/G1 hängen weit unter
    den Linien). Die Tonhöhen sind richtig; steht ein System im „fremden“ Schlüssel (unten Violin-, oben Bassschlüssel)
    und passen seine Noten im Takt mit dem eigenen deutlich besser, wird dieser am Taktanfang eingefügt. Nur die
    Rückkehr – ein Wechsel weg vom eigenen Schlüssel wird nie erfunden (Sunshine T. 4: falsch zugeordnete Noten).
    """
    from homr.transformer.vocabulary import EncodedSymbol

    if not any(getattr(t, "position", "") == "lower" for t in seq if _is_note(t)):
        return seq
    treble, bass = _clef_center("clef_G2"), _clef_center("clef_F4")
    out = []
    cur = {"upper": None, "lower": None}
    at_start = True  # Taktanfang (nach Taktstrich oder Zeilenbeginn)
    for i, t in enumerate(seq):
        r = t.rhythm
        if r.startswith("clef_"):
            cur["lower" if t.position == "lower" else "upper"] = _clef_center(r)
        elif r == "newline" or "barline" in r:
            at_start = True
            out.append(t)
            continue
        elif _is_note(t) and at_start:
            at_start = False
            # Noten je System bis zum nächsten Taktstrich oder Schlüssel dieses Systems
            for pos in ("upper", "lower"):
                c = cur[pos]
                own = treble if pos == "upper" else bass
                if c is None or c == own:
                    continue
                other = own
                notes = []
                for u in seq[i:]:
                    if u.rhythm == "newline" or "barline" in u.rhythm:
                        break
                    if u.rhythm.startswith("clef_") and (u.position == "lower") == (pos == "lower"):
                        break
                    if _is_note(u) and (u.position == "lower") == (pos == "lower"):
                        notes.append(_step(u.pitch))
                if not notes:
                    continue
                a = sum(max(0, abs(d - c) - 5) for d in notes)
                b = sum(max(0, abs(d - other) - 5) for d in notes)
                if a / len(notes) >= 6 and b <= a / 4:
                    name = "clef_F4" if other == bass else "clef_G2"
                    print(f"Schlüssel: {name} am Taktanfang ergänzt (Hilfslinien {a} → {b})", file=sys.stderr)
                    out.append(EncodedSymbol(name, position=pos))
                    cur[pos] = other
        elif _is_note(t):
            at_start = False
        out.append(t)
    return out


def _fix_key_changes(voices) -> int:
    """
    Tonartwechsel ohne Doppelstrich davor sind fast immer Lesefehler (homr liest z. B. in F-Dur
    plötzlich C-Dur und dann folgerichtig H statt B). Solche Wechsel werden zurückgenommen und
    die Noten danach wieder auf die alte Tonart bezogen.
    """
    fixed = 0
    for seq in voices:
        prev = None
        for i, s in enumerate(seq):
            if not s.rhythm.startswith("keySignature_"):
                continue
            k = int(s.rhythm.split("_")[1])
            if prev is not None and k != prev:
                bar = next((t.rhythm for t in reversed(seq[:i]) if "barline" in t.rhythm or "repeat" in t.rhythm), "")
                # Bestätigt: Die nächste Zeile beginnt mit der neuen Tonart (Bohemian Rhapsody T. 25 – Wechsel nach
                # Es-Dur hinter einfachem Taktstrich). Ein Lesefehler wiederholt sich am Zeilenanfang nicht.
                # homrs Aufräumen hat eine gleiche Tonart am Zeilenanfang schon entfernt: keine Tonart vor den ersten
                # Noten der nächsten Zeile heißt also „unverändert“ = neue Tonart.
                nl = next((j for j in range(i + 1, len(seq)) if seq[j].rhythm == "newline"), None)
                nk = None
                for t in seq[nl + 1:] if nl is not None else []:
                    if t.rhythm.startswith("keySignature_"):
                        nk = int(t.rhythm.split("_")[1])
                        break
                    if _is_note(t) or "barline" in t.rhythm:
                        nk = k
                        break
                has_next_line = nl is not None and any(_is_note(u) for u in seq[nl + 1:])
                # letzte Zeile: keine Zeile, die bestätigen könnte. Lesefehler ändern um ein Vorzeichen (Hey Roger: F → C),
                # echte Wechsel am Seitenende oft um mehr (Bohemian T. 55: 3 ♭ → 3 ♯) – die bleiben
                if not has_next_line and abs(k - prev) >= 2:
                    print(f"Tonart: Wechsel {prev}->{k} in der letzten Zeile (mehrere Vorzeichen), bleibt", file=sys.stderr)
                    prev = k
                    continue
                if nk == k:
                    print(f"Tonart: Wechsel {prev}->{k} von der nächsten Zeile bestätigt", file=sys.stderr)
                    prev = k
                    continue
                if bar == "barline":  # einfacher Taktstrich -> kein echter Tonartwechsel
                    print(f"Tonart: Wechsel {prev}->{k} ohne Doppelstrich verworfen", file=sys.stderr)
                    s.rhythm = f"keySignature_{prev}"
                    for t in seq[i + 1:]:
                        if t.rhythm.startswith("keySignature_"):
                            break
                        if not _is_note(t):
                            continue
                        a_prev, a_new = _key_alter(prev, t.pitch[0]), _key_alter(k, t.pitch[0])
                        if a_prev != a_new and _LIFT_ALTER.get(t.lift, 0) == a_new:
                            t.lift = _ALTER_LIFT[a_prev]
                    k = prev
                    fixed += 1
            prev = k
    return fixed


def _held_over(seq, nachtragen=False) -> set:
    """
    Noten hinter dem Taktstrich, die ein Haltebogen mit demselben Ton davor verbindet (gleiche Tonhöhe, gleiches Vorzeichen). homr hängt den
    Bogen bei Akkorden nur an einen der Töne, deshalb zählt der Bogen des ganzen Akkords.
    [nachtragen]: E♭ übergebunden, danach E ohne Zeichen – der gehaltene Ton behält sein Vorzeichen (homr vergisst es am Zeilenanfang).
    """
    groups, joined = [], False
    for s in seq:
        if s.rhythm == "chord":
            joined = True
        elif joined and groups:
            groups[-1].append(s)
            joined = False
        else:
            groups.append([s])
    held, before, bar = set(), {}, 0
    for g in groups:
        if "barline" in g[0].rhythm or "repeat" in g[0].rhythm:
            bar += 1
            continue
        now = {}
        for s in g:
            if _is_note(s) and "G" not in s.rhythm:
                now.setdefault(s.position, []).append(s)
        for place, notes in now.items():
            old, at = before.get(place, ([], bar))
            if at < bar and any("slurStart" in q.slur for q in old) and any("slurStop" in q.slur for q in notes):
                for s in notes if nachtragen else ():
                    q = next((q for q in old if q.pitch == s.pitch and _LIFT_ALTER.get(q.lift, 0)), None)
                    if q is not None and s.lift == "_":
                        s.lift = q.lift
                sounding = {(q.pitch, _LIFT_ALTER.get(q.lift, 0)) for q in old}
                held.update(id(s) for s in notes if (s.pitch, _LIFT_ALTER.get(s.lift, 0)) in sounding)
            before[place] = (notes, bar)
    return held


def _fix_accidentals(voices, multi_staffs, to_input_image) -> int:
    """
    Fingersatz-Ziffern werden manchmal als ♭ gelesen. Ein Vorzeichen, das nicht schon durch die
    Tonart oder früher im Takt gilt, muss als Zeichen links vom Notenkopf stehen – sonst fällt es weg.
    Beweis ist die Ebene „Schlüssel/Vorzeichen“ der Segmentierung (clefs_keys).
    Zwei Ausnahmen (27.12.), denn unscharfe Bilder und alte Drucke zeigen dort kein hohes Zeichen, obwohl homr richtig liest:
    ein ♯ bleibt, sobald links vom Kopf überhaupt etwas steht (Ziffern liest homr nur als ♭), und in Bläser-, Streicher- oder Chorsätzen bleiben alle Vorzeichen –
    Fingersätze vor dem Notenkopf gibt es nur in Klaviernoten.
    Dazu `stem_left` (27.12., Rückmeldung aus dem Forum: fehlende ♭ in Klaviernoten): der senkrechte Strich des ♭ im Foto selbst.
    """
    import numpy as np

    pred = _last_predictions.get("p")
    if pred is None:
        return 0
    mask = pred.clefs_keys
    units = [float(st.average_unit_size) for ms in multi_staffs for st in ms.staffs]
    if not units:
        return 0
    u = float(np.median(units))
    # Fotokoordinaten -> Segmentierungskoordinaten (die Abbildung ist Skalierung + Verschiebung)
    ox, oy = to_input_image((0.0, 0.0))
    sx = (to_input_image((1000.0, 0.0))[0] - ox) / 1000.0
    sy = (to_input_image((0.0, 1000.0))[1] - oy) / 1000.0
    import cv2

    staffs = [st for ms in multi_staffs for st in ms.staffs]
    # Maßstab: mittlere Notenkopfhöhe (aus der Ebene „Notenköpfe“)
    nh, hlab, hstats, hmid = cv2.connectedComponentsWithStats((pred.notehead > 0).astype(np.uint8), connectivity=8)
    heads = [hstats[i, cv2.CC_STAT_HEIGHT] for i in range(1, nh) if hstats[i, cv2.CC_STAT_AREA] > 15]
    head = float(np.median(heads)) if heads else u * 0.6
    # Kandidaten für gedruckte Vorzeichen: hohe, schmale Zeichen der Ebene „Schlüssel/Vorzeichen“.
    # ♯ ♭ ♮ sind gut doppelt so hoch wie ein Notenkopf; Fingersatz-Ziffern etwa so hoch wie einer.
    # Notenlinien zerschneiden ♯ und ♮ – vorher senkrecht zusammenfügen.
    joined = cv2.dilate((mask > 0).astype(np.uint8), np.ones((max(3, int(head * 0.5)), 1), np.uint8))
    n, _, stats, centers = cv2.connectedComponentsWithStats(joined, connectivity=8)
    signs = []
    for i in range(1, n):
        cw, ch = stats[i, cv2.CC_STAT_WIDTH], stats[i, cv2.CC_STAT_HEIGHT]
        if 1.75 * head <= ch <= 4.5 * head and cw <= 1.6 * head:
            signs.append((float(centers[i][0]), float(centers[i][1])))

    def has_sign(coords, fifths) -> bool:
        if coords is None:
            return True  # ohne Position nichts verwerfen
        px = (coords[0] - ox) / sx
        py = (coords[1] - oy) / sy
        # Zeilenanfang (Schlüssel, Tonart, Taktart) zählt nicht als Vorzeichen
        left = 0.0
        for st in staffs:
            if st.min_y - 4 * u <= py <= st.max_y + 4 * u:
                left = max(left, st.min_x + (5 + 1.2 * abs(fifths)) * head)
        # Die Position stammt aus der Aufmerksamkeit des Modells und ist ungenau – großzügiges Fenster
        return any(
            max(left, px - 8 * head) <= cx <= px + 3 * head and abs(cy - py) <= 3 * head
            for cx, cy in signs
        )

    gray = pred.preprocessed
    if gray.ndim == 3:
        gray = cv2.cvtColor(gray, cv2.COLOR_BGR2GRAY)
    heads_of = [i for i in range(1, nh) if hstats[i, cv2.CC_STAT_AREA] > 0.3 * head * head]

    def ink_left(coords) -> bool:
        """Steht dicht links vom Notenkopf etwas anderes als Notenlinien?"""
        if coords is None or not heads_of:
            return True
        px, py = (coords[0] - ox) / sx, (coords[1] - oy) / sy
        i = min(heads_of, key=lambda j: (hmid[j][0] - px) ** 2 + (hmid[j][1] - py) ** 2)
        if abs(hmid[i][0] - px) > 2.5 * head or abs(hmid[i][1] - py) > 2.5 * head:
            if os.environ.get("VOMBLATT_SIGN_TRACE"):
                print(f"LINKS {px:.0f} {py:.0f} kein Kopf: {(hmid[i][0] - px) / head:.1f} {(hmid[i][1] - py) / head:.1f}", file=sys.stderr)
            return True  # Kopf nicht gefunden: nichts, was homr widerspricht
        x1 = int(hstats[i, cv2.CC_STAT_LEFT] - 0.15 * head)
        x0, y0, y1 = int(max(0, x1 - 1.3 * head)), int(max(0, hmid[i][1] - 1.2 * head)), int(hmid[i][1] + 1.2 * head)
        box = gray[y0:y1, x0:max(x0 + 1, x1)].astype(np.float32)
        if box.size == 0:
            return False
        paper = float(np.percentile(gray[y0:y1, max(0, x0 - int(4 * head)):x1 + int(5 * head)], 85))
        black = float(np.percentile(gray[hlab == i], 30))
        ink = box < (paper + black) / 2
        # Zeilen, die quer ganz dunkel sind, sind Notenlinien
        free = ink[ink.mean(axis=1) < 0.85]
        if os.environ.get("VOMBLATT_SIGN_TRACE"):
            print(f"LINKS {px:.0f} {py:.0f} {free.sum() / (head * head):.2f}", file=sys.stderr)
        return float(free.sum()) >= 0.15 * head * head

    def stem_left(s, center) -> bool:
        """
        Steht links vom Kopf ein Zeichen mit hohem senkrechtem Strich? homrs Position ist ungenau, die Höhe folgt aber aus Tonhöhe,
        Schlüssel und Notenlinien. ♭ und ♮ ragen mindestens 1,2 Linienabstände über die Mitte des Kopfes, eine Ziffer höchstens gut einen.
        """
        if s.image_coordinates is None or center is None or not staffs:
            return False
        px, py = (s.image_coordinates[0] - ox) / sx, (s.image_coordinates[1] - oy) / sy
        st = min(staffs, key=lambda t: max(t.min_y - py, py - t.max_y, 0))
        lines = min(st.grid, key=lambda p: abs(p.x - px)).y
        lines = lines[-5:] if "lower" in s.position else lines[:5]
        ls = float(lines[-1] - lines[0]) / max(1, len(lines) - 1)
        if ls < 3:
            return False
        y = float(lines[len(lines) // 2]) + (center - _step(s.pitch)) * ls / 2
        h, w = gray.shape[:2]
        # der Notenkopf auf dieser Höhe, der homrs Position am nächsten liegt
        a, b = int(round(y - 0.2 * ls)), int(round(y + 0.2 * ls)) + 1
        x0, x1 = int(max(0, px - 3.5 * ls)), int(min(w, px + 3.5 * ls))
        if a < 0 or b >= h or x1 <= x0:
            return False
        row = (pred.notehead[a:b, x0:x1] > 0).sum(axis=0) >= 0.5 * (b - a)
        ends = np.flatnonzero(np.diff(np.concatenate([[0], row.astype(np.int8), [0]])))
        runs = [(l + x0, r + x0) for l, r in zip(ends[::2], ends[1::2]) if r - l >= 0.6 * ls]
        if not runs:
            return False
        left, right = min(runs, key=lambda r: abs((r[0] + r[1]) / 2 - px))
        top, bottom = int(max(0, y - 3.2 * ls)), int(min(h, y + 3.2 * ls))
        x0, x1 = int(max(0, left - 1.6 * ls)), int(max(0, left - 0.3 * ls)) + 1
        box = gray[top:bottom, x0:x1].astype(np.float32)
        around = gray[top:bottom, max(0, x0 - int(2.7 * ls)):min(w, right + int(3 * ls))]
        if box.shape[1] < 2 or around.size == 0:
            return False
        paper, black = float(np.percentile(around, 80)), float(np.percentile(around, 3))
        ink = cv2.dilate((box < paper - 0.44 * (paper - black)).astype(np.uint8), np.ones((1, 3), np.uint8)) > 0
        mid, gap = int(round(y)) - top, int(round(0.18 * ls))

        def run(col, i, step):
            """Wie weit reicht der Strich von i aus? Kleine Lücken zählen mit."""
            end, miss = i, 0
            while 0 <= i + step < len(col) and miss <= gap:
                i += step
                if col[i]:
                    end, miss = i, 0
                else:
                    miss += 1
            return end

        for x in range(ink.shape[1]):
            col = ink[:, x]
            near = np.flatnonzero(col[max(0, mid - int(0.5 * ls)):mid + int(0.35 * ls)])
            if not len(near):
                continue
            i = int(near[0]) + max(0, mid - int(0.5 * ls))
            up, down = (mid - run(col, i, -1)) / ls, (run(col, i, 1) - mid) / ls
            # höher ist ein Hals oder Taktstrich
            if 1.2 <= up <= 2.6 and 0.25 <= down <= 1.25:
                return True
        return False

    try:
        part_of_score = _score_voices(multi_staffs)
    except Exception as e:  # im Zweifel wie Klaviernoten prüfen
        print("Satzart:", e, file=sys.stderr)
        part_of_score = set()

    removed = 0
    for vi, seq in enumerate(voices):
        key = 0
        state = {}
        last = {}  # je Stimme die vorige Note
        center = {}  # Mittellinie je Hand aus dem Schlüssel
        bar = 0
        held = _held_over(seq)
        for s in seq:
            r = s.rhythm
            if r.startswith("clef_"):
                center["lower" if "lower" in s.position else "upper"] = _clef_center(r)
                continue
            if r.startswith("keySignature_"):
                key = int(r.split("_")[1])
                continue
            if "barline" in r or "repeat" in r:
                bar += 1
            if "barline" in r or r == "newline":
                state.clear()
                continue
            if not _is_note(s):
                if r.startswith("rest"):
                    last.pop(s.position, None)
                continue
            # Haltebogen über den Taktstrich: Das Vorzeichen gilt für die gehaltene Note weiter, ohne noch einmal gedruckt zu sein
            before, last[s.position] = last.get(s.position), (s, bar, False)
            if before is not None and before[0].pitch == s.pitch and "slurStart" in before[0].slur and "slurStop" in s.slur \
                    and s.lift == "_" and (before[1] < bar or before[2]) and _LIFT_ALTER.get(before[0].lift, 0) != 0:
                s.lift = before[0].lift
                last[s.position] = (s, bar, True)
                continue
            a = _LIFT_ALTER.get(s.lift, 0)
            k = ("lower" in s.position, s.pitch)   # ein Vorzeichen gilt für das ganze System, auch für die andere Stimme darin
            expected = state.get(k, _key_alter(key, s.pitch[0]))
            if a == expected:
                continue
            if id(s) in held:   # übergebunden: homr weiß das Vorzeichen noch, gedruckt steht es nicht noch einmal
                continue
            if getattr(s, "gesehen", False):   # das Zeichen-Auge hat es an genau dieser Note gesehen
                state[k] = a
                continue
            if vi in part_of_score or has_sign(s.image_coordinates, key) or a > 0 and ink_left(s.image_coordinates) \
                    or stem_left(s, center.get("lower" if "lower" in s.position else "upper")):
                state[k] = a
                continue
            print(f"Vorzeichen verworfen: {s.pitch} {s.lift} -> {_ALTER_LIFT.get(expected, '_')}", file=sys.stderr)
            s.lift = _ALTER_LIFT.get(expected, "_")
            removed += 1
    return removed


def _drop_finger_notes(voices, multi_staffs, to_input_image) -> int:
    """
    Fingersatz-Ziffer als Note gelesen (Gideon 24.12., House of the Rising Sun T. 1: aus der „5“ unter der Bassnote
    wurde ein tiefes D). Eine Note so weit außerhalb des Systems braucht Hilfslinien. Fehlt die äußerste und steht an der
    Stelle ein freies, ziffernförmiges Zeichen ohne Notenkopf, ist es keine Note.
    """
    import cv2
    import numpy as np

    pred = _last_predictions.get("p")
    staffs = [st for ms in multi_staffs for st in ms.staffs]
    if pred is None or not staffs:
        return 0
    gray = pred.preprocessed
    if gray.ndim == 3:
        gray = cv2.cvtColor(gray, cv2.COLOR_BGR2GRAY)
    ink = cv2.adaptiveThreshold(gray, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 31, 8)
    h, w = ink.shape[:2]
    heads = np.asarray(pred.notehead)[:h, :w] > 0
    ox, oy = to_input_image((0.0, 0.0))
    sx = (to_input_image((1000.0, 0.0))[0] - ox) / 1000.0
    sy = (to_input_image((0.0, 1000.0))[1] - oy) / 1000.0

    def is_digit(tok, center) -> bool:
        off = _step(tok.pitch) - center  # Stufen über der Mittellinie
        ledgers = (abs(off) - 4) // 2
        if ledgers < 1 or tok.image_coordinates is None:
            return False
        x, y = (tok.image_coordinates[0] - ox) / sx, (tok.image_coordinates[1] - oy) / sy
        st = min(staffs, key=lambda s: max(s.min_y - y, y - s.max_y, 0))
        lines = min(st.grid, key=lambda p: abs(p.x - x)).y
        lines = lines[-5:] if "lower" in tok.position else lines[:5]
        ls = float(np.median(np.diff(lines)))
        below = off < 0
        edge = float(lines[-1] if below else lines[0])
        sign = 1 if below else -1
        xa, xb = int(max(0, x - 2.5 * ls)), int(min(w, x + 2.5 * ls))
        # Ein erkannter Notenkopf außerhalb des Systems an dieser Stelle: echte Note (Hey Roger, gewölbte Seite am Falz –
        # die schräge Hilfslinie allein wäre dort übersehen worden)
        y0, y1 = sorted((edge + sign * 0.3 * ls, edge + sign * ((abs(off) - 4) / 2 + 2.5) * ls))
        if np.count_nonzero(heads[int(max(0, y0)):int(max(0, y1)), xa:xb]) > 0.25 * ls * ls:
            return False
        # äußerste nötige Hilfslinie: waagrechter Strich, breiter als jede Ziffer
        yl = edge + sign * ledgers * ls
        band = ink[int(max(0, yl - 0.45 * ls)):int(max(1, min(h, yl + 0.45 * ls))), xa:xb]
        if band.size == 0:
            return False
        closed = cv2.morphologyEx(band, cv2.MORPH_CLOSE, np.ones((1, 5), np.uint8))
        for row in closed > 0:
            run = best = 0
            for v in row:
                run = run + 1 if v else 0
                best = max(best, run)
            if best >= 1.3 * ls:
                return False
        # frei stehendes Zeichen in Zifferngröße auf derselben Seite des Systems
        ya, yb = sorted((edge + sign * 0.2 * ls, edge + sign * 6 * ls))
        ya, yb = int(max(0, ya)), int(min(h, yb))
        zone = ink[ya:yb, xa:xb]
        if zone.size == 0:
            return False
        n, lab, stats, _ = cv2.connectedComponentsWithStats(zone, connectivity=8)
        for i in range(1, n):
            cx, cy, cw, ch, area = stats[i]
            free = cx > 0 and cy > 0 and cx + cw < zone.shape[1] and cy + ch < zone.shape[0]
            if (free and 0.6 * ls <= ch <= 1.9 * ls and 0.2 * ls <= cw <= 1.3 * ls and ch >= 1.05 * cw
                    and not np.any(heads[ya:yb, xa:xb][lab == i])):
                return True
        return False

    dropped = 0
    for seq in voices:
        clefs, out = {}, set()
        for i, t in enumerate(seq):
            if t.rhythm.startswith("clef"):
                c = _clef_center(t.rhythm)
                if c is not None:
                    clefs["lower" if "lower" in t.position else "upper"] = c
            elif _is_note(t) and "G" not in t.rhythm:
                c = clefs.get("lower" if "lower" in t.position else "upper")
                if c is not None and is_digit(t, c):
                    print(f"Fingersatz als Note gelesen: {t.pitch} {t.rhythm} weggelassen, Foto {t.image_coordinates[0]:.0f}/{t.image_coordinates[1]:.0f}", file=sys.stderr)
                    out.add(i)
        if out:
            seq[:] = [seq[i] for i in _without(seq, 0, len(seq), out)]
            dropped += len(out)
    return dropped


def _bar_length(tokens):
    """Länge eines Takts in ganzen Noten – gleiche Rechnung wie homrs MusicXML-Erzeuger."""
    from fractions import Fraction

    from homr.music_xml_generator import GroupClock, group_into_chords, split_mixed_chords

    clock, end = GroupClock(), Fraction(0)
    for group in split_mixed_chords(group_into_chords(list(tokens))):
        if not group.symbols or not group.symbols[0].rhythm.startswith(("note", "rest")) or group.symbols[0].rhythm.endswith("m"):
            continue
        clock.wait_for_voices(group)
        start = clock.time
        end = max([end] + [start + s.get_duration().fraction for s in clock._timed(group)])
        clock.advance(group)
    return end


def _tie_unisons(part) -> int:
    """Haltebögen über Stimmen hinweg (Liederbuch: ein Bogen je Strophe, zwei Notenköpfe auf demselben Ton).

    homr sucht das Ende eines Haltebogens nur in derselben Stimme. Steht der gehaltene Ton im nächsten Takt in zwei
    Stimmen, bleibt einer davon ohne Bogen und wird beim Abspielen neu angeschlagen. Hier zählt die Zeit statt der
    Stimme: Endet ein Ton mit Bogenanfang genau dort, wo derselbe Ton im selben System mit Bogenende beginnt, sind
    alle dort beginnenden Noten dieser Tonhöhe gehalten.
    """
    from homr import music_xml_generator as mx

    def drop(note, kind):
        found = mx.get_slur(note, kind)
        if found:
            found[1].remove(found[0])

    starts, ends = {}, {}
    base = 0
    for measure in part.findall("measure"):
        now = last = longest = 0
        here = []
        for el in measure:
            length = int(el.findtext("duration", "0"))
            if el.tag == "backup":
                now -= length
            elif el.tag == "forward":
                now += length
            elif el.tag == "note" and el.find("grace") is None:
                if el.find("chord") is None:
                    last = now
                    now += length
                longest = max(longest, now)
                pitch = mx.get_note_pitch(el)
                if pitch is not None:
                    here.append((el.findtext("staff", "1"), pitch, last, last + length, el))
        for staff, pitch, a, b, el in here:
            starts.setdefault((staff, pitch, base + a), []).append(el)
            ends.setdefault((staff, pitch, base + b), []).append(el)
        base += longest
    count = 0
    for key, before in ends.items():
        after = starts.get(key, [])
        begins = [n for n in before if mx._has_tie(n, "start") or mx.get_slur(n, "start")]
        if not begins or not any(mx._has_tie(n, "stop") or mx.get_slur(n, "stop") for n in after):
            continue
        for notes, kind in ((begins, "start"), (after, "stop")):
            for n in notes:
                if mx._has_tie(n, kind):
                    continue
                drop(n, kind)
                mx.add_tie(n, kind, mx._notations(n))
                count += 1
    return count


def _patch_ties() -> None:
    """Hängt _tie_unisons an homrs convert_ties an."""
    from homr import music_xml_generator as mx

    if getattr(mx, "_vomblatt_ties", False):
        return
    original = mx.convert_ties

    def convert_ties(part):
        original(part)
        try:
            n = _tie_unisons(part)
            if n:
                print(f"Haltebögen über Stimmen: {n}", file=sys.stderr)
        except Exception as e:  # Nachbesserung darf die Erkennung nie verhindern
            print("Haltebögen:", e, file=sys.stderr)

    mx.convert_ties = convert_ties
    mx._vomblatt_ties = True


def _drop_cue_notes(voices, multi_staffs, to_input_image) -> int:
    """
    Stichnoten (klein gedruckte Noten neben den normalen, z. B. der abweichende Rhythmus der 2. Strophe in
    Liederbüchern): homr liest sie als normale Noten und reiht sie zwischen die Melodie – der Takt wird zu lang, alles
    danach kommt zu spät (Musiker-Board 24.12.: „Tie a Yellow Ribbon“, 5½ statt 4 Schläge). Erkannt am Notenkopf: etwa
    70 % so breit wie die übrigen, dazwischen liegt nichts. Weggelassen wird nur, wenn der Takt damit mindestens so
    gut aufgeht wie vorher; ein Takt nur aus kleinen Noten bleibt, Vorschläge bleiben immer.
    """
    from collections import Counter
    from fractions import Fraction
    from itertools import combinations

    import cv2
    import numpy as np

    pred = _last_predictions.get("p")
    if pred is None:
        return 0
    n, _, stats, centers = cv2.connectedComponentsWithStats((np.asarray(pred.notehead) > 0).astype(np.uint8), connectivity=8)
    raw = [(float(centers[i][0]), float(centers[i][1]), int(stats[i][2]), int(stats[i][3]), int(stats[i][4]))
           for i in range(1, n) if stats[i][4] > 15]
    staffs = [st for ms in multi_staffs for st in ms.staffs]
    if len(raw) < 8 or not staffs:
        return 0

    def unit_at(x, y):  # Größe auf den Linienabstand der eigenen Zeile beziehen (schräg fotografierte Seiten)
        return float(min(staffs, key=lambda s: max(s.min_y - y, y - s.max_y, 0)).average_unit_size) or 1.0

    heads = []
    for x, y, w, h, a in raw:
        u = unit_at(x, y)
        if w >= 0.6 * u and h >= 0.55 * u and a >= 0.4 * w * h:  # Schrift und Linienreste sind keine Köpfe
            heads.append((x, y, w / u, h / u, a / (u * u)))
    if len(heads) < 8:
        return 0
    mw, mh, ma = (float(np.median([h[k] for h in heads])) for k in (2, 3, 4))

    def small(h):
        return 0.55 * mw <= h[2] <= 0.8 * mw and 0.6 * mh <= h[3] <= 1.05 * mh and 0.35 * ma <= h[4] <= 0.75 * ma

    if sum(1 for h in heads if small(h)) < 2:
        return 0
    ox, oy = to_input_image((0.0, 0.0))
    sx = (to_input_image((1000.0, 0.0))[0] - ox) / 1000.0
    sy = (to_input_image((0.0, 1000.0))[1] - oy) / 1000.0

    def looks(tok):
        """3 = Stichnote, 0 = normale Note; steht ein kleiner dicht neben einem normalen Kopf: 2 = eher klein, 1 = eher normal"""
        if getattr(tok, "kopfform", None) == "cluster":      # ein Block, kein Kopf
            return 0
        if tok.image_coordinates is None:
            return 0
        x, y = (tok.image_coordinates[0] - ox) / sx, (tok.image_coordinates[1] - oy) / sy
        u = unit_at(x, y)
        near = sorted((np.hypot(h[0] - x, h[1] - y) / u, small(h)) for h in heads if h[4] >= 0.35 * ma)[:3]
        if not near or near[0][0] > 4:
            return 0
        other = next((d for d, sm in near if sm != near[0][1]), 99.0)
        close = other - near[0][0] < 1.6 * mw
        return (2 if near[0][1] else 1) if close else (3 if near[0][1] else 0)

    def own_voice(a, b, seq, cues, want):
        """
        Klein gedruckte zweite Stimme („Solofanfare“, Rückmeldung 31.12.): Sie füllt den Takt für sich, und die andere Stimme pausiert
        dabei mit eigenen Pausen. Der Rhythmus einer 2. Strophe ergänzt dagegen nur einzelne Noten der Melodie.
        """
        where = Counter(seq[k].position for k in cues).most_common(1)[0][0]
        cues = {k for k in cues if seq[k].position == where}
        rests, i = 0, a
        filled = Fraction(0)
        while i < b:
            group = [i]
            while i + 2 < b and seq[i + 1].rhythm == "chord":
                i += 2
                group.append(i)
            i += 1
            small_ones = [k for k in group if k in cues]
            if small_ones:
                filled += seq[small_ones[0]].get_duration().fraction
                rests += any(seq[k].rhythm.startswith("rest") for k in group)
        return rests > 0 and filled == want

    dropped = 0
    for seq in voices:
        single = not any("lower" in str(getattr(t, "position", "")) for t in seq)
        bars, start = [], 0
        for i, t in enumerate(seq):
            if "barline" in t.rhythm or t.rhythm.startswith("repeat"):
                bars.append((start, i))
                start = i + 1
        bars.append((start, len(seq)))
        lengths = [_bar_length(seq[a:b]) for a, b in bars]
        changed, solo, fits = [], 0, set()
        for no, (a, b) in enumerate(bars):
            marks = {i: looks(seq[i]) for i in range(a, b) if _is_note(seq[i]) and "G" not in seq[i].rhythm}
            sure = [i for i, m in marks.items() if m == 3]
            if sure and all(seq[i].position == "upper2" for i in sure):
                # Kopf der Stichnote steckt im Kopf der normalen Note: Die Stimme verrät sie
                for i, m in marks.items():
                    if m < 2 and seq[i].position == "upper2":
                        marks[i] = 2
            maybe = [i for i, m in marks.items() if m]
            if not sure or len(maybe) == len(marks) and len(sure) == len(marks):
                continue
            # übliche Taktlänge aus der Umgebung (Taktartwechsel)
            around = Counter(x for x in lengths[max(0, no - 6):no] + lengths[no + 1:no + 7] if x > 0)
            if not around:
                continue
            want = around.most_common(1)[0][0]
            if lengths[no] == want:
                fits.add((a, b))
                solo += own_voice(a, b, seq, set(maybe), want)

            def rest_of(out):
                left = [seq[i] for i in _without(seq, a, b, out)]
                return _one_voice(left) if single and out else left

            options = [()]
            if len(maybe) <= 9:
                options += [c for k in range(1, len(maybe) + 1) for c in combinations(maybe, k)]
            else:
                options.append(tuple(sure))
            best = None
            for out in options:
                off = abs(_bar_length(rest_of(set(out))) - want)
                kept = sum({3: 3, 2: 1}.get(marks[i], 0) for i in maybe if i not in out)
                lost = sum(1 for i in out if marks[i] == 1)
                # Klaviernoten: im Zweifel nichts weglassen; einstimmige Lieder: die Stichnoten sollen weg
                score = (off, kept + lost, len(out)) if single else (off, len(out) if not out else 1, kept + lost)
                if best is None or score < best[0]:
                    best = (score, out)
            out = set(best[1])
            if not out:
                continue
            if len(voices) >= 4 and best[0][0] >= abs(lengths[no] - want):   # Partitur: Ohne die kleinen Noten geht der Takt auch nicht besser auf
                continue
            print(f"Stichnoten: Takt {no + 1}, {len(out)} weggelassen, Länge {lengths[no]} -> {_bar_length(rest_of(out))}", file=sys.stderr)
            changed.append((a, b, rest_of(out)))
        if solo >= 2:   # Blatt mit eigener kleiner Stimme: Nur Takte, die sonst nicht aufgehen, verlieren Noten
            changed = [c for c in changed if (c[0], c[1]) not in fits]
        for a, b, left in reversed(changed):
            dropped += b - a - len(left)
            seq[a:b] = left
    return dropped


def _one_voice(tokens) -> list:
    """Melodie ohne zweite Stimme: Pausen gleichzeitig mit einer Note und doppelte Töne eines Akkords fallen weg."""
    import copy

    groups = []
    for i, t in enumerate(tokens):
        if t.rhythm == "chord":
            continue
        if i > 0 and tokens[i - 1].rhythm == "chord" and groups:
            groups[-1].append((tokens[i - 1], t))
        else:
            groups.append([(None, t)])
    out = []
    for group in groups:
        sounding = any(_is_note(t) and "G" not in t.rhythm for _, t in group)
        link, seen = next((c for c, _ in group if c is not None), None), set()
        first = True
        for _, t in group:
            if sounding and t.rhythm.startswith("rest") or _is_note(t) and (t.pitch, t.rhythm) in seen:
                continue
            seen.add((t.pitch, t.rhythm))
            if t.position == "upper2":
                t = copy.copy(t)
                t.position = "upper"
            if not first:
                out.append(link)
            out.append(t)
            first = False
    return out


def _without(seq, a, b, out) -> list:
    """Stellen des Takts a..b ohne die Noten [out]; das Verbindungszeichen „chord“ steht vor jedem weiteren Akkordton."""
    keep, first = [], True
    for i in range(a, b):
        if seq[i].rhythm == "chord":
            continue
        joined = i > a and seq[i - 1].rhythm == "chord"
        if not joined:
            first = True
        if i in out:
            continue
        if joined and not first:
            keep.append(i - 1)
        keep.append(i)
        first = False
    return keep


def _debug() -> bool:
    return bool(os.environ.get("VOMBLATT_DEBUG"))


def _zeichenblatt(multi_staffs, to_input_image):
    """Grundlage für vomblatt_zeichen: Lage der Systeme und das Arbeitsbild der laufenden Seite"""
    import cv2
    import numpy as np

    import vomblatt_zeichen

    pred = _last_predictions.get("p")
    if pred is None:
        return None
    gray = pred.preprocessed
    if gray.ndim == 3:
        gray = cv2.cvtColor(gray, cv2.COLOR_BGR2GRAY)
    return vomblatt_zeichen.Blatt(gray, multi_staffs, to_input_image, np.asarray(pred.notehead))


def _detect_pedals(multi_staffs, to_input_image, peds=()) -> list:
    """
    Pedallinien unter den Klaviersystemen finden (homr kennt kein Pedal):
    ┌ Senkrechtstrich = treten, ── Linie = gehalten, ^ Kerbe = wechseln, ┘ Ende = lösen.
    Liefert Ereignisse in Fotokoordinaten: {"x", "y", "type": down|change|up, "system": i}.
    [peds]: gefundene „Ped.“ (vomblatt_zeichen, Arbeitsbild) – eine Linie dahinter braucht keinen Anfangsstrich („Ped.____|“).
    """
    import cv2
    import numpy as np

    pred = _last_predictions.get("p")
    if pred is None:
        return []
    gray = pred.preprocessed
    if gray.ndim == 3:
        gray = cv2.cvtColor(gray, cv2.COLOR_BGR2GRAY)
    ink = cv2.adaptiveThreshold(gray, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 31, 8)
    h, w = ink.shape[:2]
    heads = np.asarray(pred.notehead)[:h, :w] > 0
    systems = sorted(multi_staffs, key=lambda ms: ms.staffs[0].min_y)
    events = []
    for si, ms in enumerate(systems):
        st = max(ms.staffs, key=lambda s: s.max_y)  # unterstes System (Bass)
        if len(ms.staffs) == 1 and np.median([len(p.y) for p in st.grid]) <= 5:
            continue  # nur ein Notensystem (Melodie mit Text): Dehnungsstriche unter den Noten sind kein Pedal
        ls = float(np.median([np.median(np.diff(p.y[-5:])) for p in st.grid])) or 10.0
        y0 = int(st.max_y + 0.8 * ls)
        nxt = systems[si + 1].staffs[0].min_y if si + 1 < len(systems) else h
        y1 = int(min(h, st.max_y + 8.5 * ls, nxt - 1.5 * ls))
        x0, x1 = int(max(0, st.min_x - 2 * ls)), int(min(w, st.max_x + 2 * ls))
        if y1 - y0 < 2 * ls or x1 <= x0:
            continue
        region = ink[y0:y1, x0:x1]
        rh, rw = region.shape[:2]
        _, comp = cv2.connectedComponents(region, connectivity=8)

        def comp_at(x, yy):
            xa, xb = int(max(0, x - 2)), int(min(rw, x + 3))
            ya, yb = int(max(0, yy - 3)), int(min(rh, yy + 4))
            ids = comp[ya:yb, xa:xb]
            ids = ids[ids > 0]
            return set(int(i) for i in np.unique(ids))
        # Lange, dünne waagrechte Stücke behalten (Hilfslinien ~1,6 ls sind kürzer, Balken dicker)
        kern = cv2.getStructuringElement(cv2.MORPH_RECT, (max(3, int(2.5 * ls)), 1))
        horiz = cv2.morphologyEx(region, cv2.MORPH_OPEN, kern)
        n, lab, stats, _ = cv2.connectedComponentsWithStats(horiz, connectivity=8)
        segs = []
        for i in range(1, n):
            sx, sy, sw, sh, area = stats[i]
            if sw < 2.5 * ls or area / max(sw, 1) > 0.45 * ls:
                continue
            sub = lab[sy:sy + sh, sx:sx + sw] == i
            k = max(2, min(6, sw // 4))
            yl = sy + float(np.mean(np.where(sub[:, :k])[0]))
            yr = sy + float(np.mean(np.where(sub[:, -k:])[0]))
            segs.append([sx, sx + sw, yl, yr])
        segs.sort()

        def ink_above(xa, xb, yy) -> int:
            box = region[int(max(0, yy - 1.8 * ls)):int(max(1, yy - 0.25 * ls)), int(max(0, xa)):int(min(rw, max(xa + 1, xb)))]
            return int(np.count_nonzero(box))

        def touches_line(xa, xb, yy) -> bool:
            # Schenkel der Zacke setzen direkt auf der Linie an (ein darüber schwebender Akzent nicht)
            band = region[int(max(0, yy - 0.7 * ls)):int(max(1, yy - 0.1 * ls)), int(max(0, xa)):int(min(rw, max(xa + 1, xb)))]
            return int(np.count_nonzero(band)) > 0.3 * ls

        def ink_below(xa, xb, yy) -> int:
            # Eine Pedal-Zacke ragt nur nach oben; Schrift oder Noten reichen auch unter die Linie
            box = region[int(yy + 0.35 * ls):int(min(rh, yy + 1.5 * ls)), int(max(0, xa)):int(min(rw, max(xa + 1, xb)))]
            return int(np.count_nonzero(box))

        def vertical_up(x, yy) -> bool:
            # echter Senkrechtstrich: in einer schmalen Spalte durchgehend Tinte nach oben
            top, bottom = int(max(0, yy - 2.0 * ls)), int(max(1, yy - 0.15 * ls))
            best = 0
            for cx in range(int(max(0, x - 0.6 * ls)), int(min(rw, x + 0.6 * ls + 1))):
                run = 0
                for yv in range(bottom, top, -1):
                    if region[yv, cx]:
                        run += 1
                    elif run > 0:
                        break
                best = max(best, run)
            return best >= 0.75 * ls

        def stem_up(x, yy) -> float:
            """Höhe des Strichs nach oben in Linienabständen (auch über den Suchbereich hinaus); 0, wenn er nicht an einem Notenkopf endet."""
            by, bx = int(y0 + yy - 0.15 * ls), int(x0 + x)
            tall, at = 0, bx
            for cx in range(max(0, int(bx - 0.6 * ls)), min(w, int(bx + 0.6 * ls) + 1)):
                run = miss = 0
                for yv in range(min(h - 1, by), max(0, int(by - 9 * ls)), -1):
                    if ink[yv, max(0, cx - 1):cx + 2].any():
                        run, miss = run + 1 + miss, 0
                    else:
                        miss += 1
                        if miss > 0.25 * ls:
                            break
                if run > tall:
                    tall, at = run, cx
            box = heads[max(0, int(by - tall - 0.8 * ls)):max(1, int(by - tall + 1.5 * ls)), max(0, int(at - 1.2 * ls)):int(at + 1.2 * ls) + 1]
            return tall / ls if np.count_nonzero(box) > 0.15 * ls * ls else 0.0

        def stem_down(x, yy) -> float:
            """wie stem_up nach unten: Der Balken über den hohen Noten der nächsten Zeile ist keine Pedallinie."""
            by, bx = int(y0 + yy + 0.15 * ls), int(x0 + x)
            tall, at = 0, bx
            for cx in range(max(0, int(bx - 0.6 * ls)), min(w, int(bx + 0.6 * ls) + 1)):
                run = miss = 0
                for yv in range(max(0, by), min(h, int(by + 9 * ls))):
                    if ink[yv, max(0, cx - 1):cx + 2].any():
                        run, miss = run + 1 + miss, 0
                    else:
                        miss += 1
                        if miss > 0.25 * ls:
                            break
                if run > tall:
                    tall, at = run, cx
            box = heads[max(0, int(by + tall - 1.5 * ls)):int(by + tall + 0.8 * ls), max(0, int(at - 1.2 * ls)):int(at + 1.2 * ls) + 1]
            return tall / ls if np.count_nonzero(box) > 0.15 * ls * ls else 0.0

        def drifts(x, yy, step) -> float:
            """Wie weit läuft der Strich hinter seinem flachen Stück allmählich nach oben weiter? Ein Bogen tut das, eine Pedallinie endet gerade oder im rechten Winkel."""
            x, y_, first = int(x), yy, yy
            for _ in range(int(3 * ls)):
                x += step
                if not 0 <= x < rw:
                    break
                ys = np.flatnonzero(region[int(max(0, y_ - 2)):int(y_ + 4), x])
                if not len(ys):
                    break
                y_ = max(0, int(y_ - 2)) + float(ys.mean())
                a = b = int(round(y_))
                while a > 0 and region[a - 1, x]:
                    a -= 1
                while b < rh - 1 and region[b + 1, x]:
                    b += 1
                if b - a > 0.5 * ls:   # Senkrechtstrich, Kopf, Hals
                    break
            return (first - y_) / ls

        lines = []
        for sx, ex, yl, yr in segs:
            if lines:
                ln = lines[-1]
                gap = sx - ln["x1"]
                yy = (ln["yr"] + yl) / 2
                # Echte Zacke: Tinte über der Lücke, nichts darunter, und mit beiden Linienenden verbunden
                notch = (gap > 0.4 * ls and ink_above(ln["x1"], sx, yy) > 0.4 * ls
                         and ink_below(ln["x1"], sx, yy) < 0.3 * ls
                         and (bool(comp_at(ln["x1"] - 1, ln["yr"]) & comp_at(sx + 1, yl))
                              or touches_line(ln["x1"], sx, yy)))
                if -ls <= gap <= 4.0 * ls and abs(yl - ln["yr"]) <= (2.0 if notch else 1.4) * ls:
                    if notch:
                        ln["changes"].append((ln["x1"] + sx) / 2)   # Zacke = Pedalwechsel
                        ln["x1"], ln["yr"] = max(ln["x1"], ex), yr
                        continue
                    if gap <= 1.2 * ls or (gap <= 3.0 * ls and abs(yl - ln["yr"]) <= 0.5 * ls):  # Hals / blasse Stelle
                        ln["x1"], ln["yr"] = max(ln["x1"], ex), yr
                        continue
            lines.append({"x0": sx, "x1": ex, "yl": yl, "yr": yr, "changes": []})

        for ln in lines:
            if ln["x1"] - ln["x0"] < 3.5 * ls or ln["x0"] + x0 < st.min_x - 1.2 * ls:
                continue   # zu kurz, oder sie beginnt vor dem System: der Rand des Papiers
            start_tick = vertical_up(ln["x0"], ln["yl"])
            end_tick = vertical_up(ln["x1"], ln["yr"])
            starts_system = ln["x0"] + x0 <= st.min_x + 6 * ls
            ends_system = ln["x1"] + x0 >= st.max_x - 3 * ls
            stems = (stem_up(ln["x0"], ln["yl"]), stem_up(ln["x1"], ln["yr"]), stem_down(ln["x0"], ln["yl"]), stem_down(ln["x1"], ln["yr"]))
            if _debug():
                print(f"  Pedal-Kandidat Sys{si}: x {ln['x0'] + x0:.0f}-{ln['x1'] + x0:.0f} Zacken {len(ln['changes'])} "
                      f"Anfangsstrich {start_tick} Endstrich {end_tick} Hälse {stems[0]:.1f}/{stems[1]:.1f} unten {stems[2]:.1f}/{stems[3]:.1f}", file=sys.stderr)
            if max(stems) >= 2.2:
                continue  # Balken unter den Bassnoten (oder über denen der nächsten Zeile): lange Hälse bis zum Notenkopf (Pedalhaken sind kurz und frei)
            if not ln["changes"] and max(drifts(ln["x0"], ln["yl"], -1), drifts(ln["x1"], ln["yr"], 1)) > 0.3:
                continue
            nach_ped = any(z["zeile"] == si and -1.5 * ls <= ln["x0"] + x0 - z["r"] <= 3 * ls and z["t"] - 0.5 * ls <= ln["yl"] + y0 <= z["b"] + 0.8 * ls for z in peds)
            if not (start_tick or starts_system or ln["changes"] or nach_ped):
                continue  # ohne Anfangsstrich und ohne Zacken eher Bogen oder Unterstreichung
            if not (start_tick or ln["changes"] or nach_ped) and ln["x1"] - ln["x0"] < 8 * ls:
                continue  # nur „am Zeilenanfang“ reicht bei kurzen Stücken nicht (Papierkante, Rahmen)
            if ln["x1"] - ln["x0"] < 8 * ls and not nach_ped:
                # kurze Klammer ┌──┐: innen ist Papier; ist da Schrift, war die „Linie“ ein Strich in unscharfen Buchstaben
                a, b, yy = ln["x0"] + 0.5 * ls, ln["x1"] - 0.5 * ls, (ln["yl"] + ln["yr"]) / 2
                if ink_above(a, b, yy) > 0.12 * (b - a) * 1.55 * ls and not ln["changes"]:
                    continue
            pts = [] if nach_ped else [("down", ln["x0"], ln["yl"])]
            pts += [("change", c, (ln["yl"] + ln["yr"]) / 2) for c in ln["changes"]]
            if end_tick or not ends_system:  # läuft die Linie bis zum Zeilenende weiter, bleibt das Pedal unten
                pts.append(("up", ln["x1"], ln["yr"]))
            for kind, x, yy in pts:
                px, py = to_input_image((float(x + x0), float(yy + y0)))
                events.append({"x": round(px, 1), "y": round(py, 1), "type": kind, "system": si})
    return events


def _detect_hairpins(multi_staffs, to_input_image) -> list:
    """
    Gabeln (cresc. <, decresc. >) zwischen den Systemen eines Klaviersystems und darunter finden:
    zwei gerade, dünne Linien, die sich an einem Ende treffen und am anderen ~1 Linienabstand offen sind.
    Liefert {"x0", "x1", "y", "type": cresc|dim, "system": i} in Fotokoordinaten.
    """
    import cv2
    import numpy as np

    pred = _last_predictions.get("p")
    if pred is None:
        return []
    gray = pred.preprocessed
    if gray.ndim == 3:
        gray = cv2.cvtColor(gray, cv2.COLOR_BGR2GRAY)
    ink = cv2.adaptiveThreshold(gray, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 31, 8)
    h, w = ink.shape[:2]
    systems = sorted(multi_staffs, key=lambda ms: ms.staffs[0].min_y)
    found = []
    for si, ms in enumerate(systems):
        for st in ms.staffs:
            grid = st.grid
            n_lines = len(grid[0].y)
            ls = float(np.median([np.median(np.diff(p.y[:5])) for p in grid])) or 10.0
            xs = np.array([float(p.x) for p in grid])
            bands = []
            if n_lines >= 10:
                # zwischen oberem und unterem System
                bands.append((np.array([float(p.y[4]) for p in grid]) + 0.6 * ls, np.array([float(p.y[5]) for p in grid]) - 0.6 * ls))
            bottom = np.array([float(p.y[-1]) for p in grid])
            nxt = systems[si + 1].staffs[0].min_y if si + 1 < len(systems) else h
            bands.append((bottom + 0.6 * ls, np.minimum(bottom + 6.0 * ls, nxt - 1.0 * ls)))
            for top_y, bot_y in bands:
                mask = np.zeros_like(ink)
                poly = np.array([[x, y] for x, y in zip(xs, top_y)] + [[x, y] for x, y in zip(xs[::-1], bot_y[::-1])], np.int32)
                cv2.fillPoly(mask, [poly], 255)
                band = cv2.bitwise_and(ink, mask)
                # nur dünne Striche: dickere Flächen (Notenköpfe, Balken, Schrift-Kerne) abziehen
                thick = cv2.morphologyEx(band, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (max(5, int(0.65 * ls)),) * 2))
                thin = cv2.subtract(band, cv2.dilate(thick, np.ones((3, 3), np.uint8)))
                if os.environ.get("VOMBLATT_DEBUG_IMG"):
                    cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], f"pin_{si}_{len(bands)}_{int(top_y[0])}.png"), np.hstack([band, thin]))
                # Senkrechtes (Taktstriche, Hälse) entfernen, sonst hängt es an der Gabel
                vert = cv2.morphologyEx(thin, cv2.MORPH_OPEN, np.ones((max(3, int(1.2 * ls)), 1), np.uint8))
                thin = cv2.subtract(thin, vert)
                # kleine Lücken (unscharfe Spitze, Taktstrich-Kreuzung) schließen
                thin = cv2.morphologyEx(thin, cv2.MORPH_CLOSE, np.ones((3, max(3, int(0.5 * ls))), np.uint8))
                n, lab, stats, _ = cv2.connectedComponentsWithStats(thin, connectivity=8)
                # kurze Gabeln: Ihre Spitze ist so dick wie ein Schriftkern und fehlt oben – sie stehen frei, deshalb dort die ganze Tinte ansehen
                nb, labb, statsb, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(band, cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8)), connectivity=8)
                for lab, stats, ci in [(lab, stats, k) for k in range(1, n)] + [(labb, statsb, k) for k in range(1, nb)]:
                    cx, cy, cw, ch, area = stats[ci]
                    short = lab is labb
                    if cw < (4 if short else 6) * ls or short and cw > 9 * ls or ch < 0.5 * ls or ch > (2.2 if short else 3.5) * ls:
                        continue
                    sub = lab[cy:cy + ch, cx:cx + cw] == ci
                    if short:
                        # am Rand des Streifens abgeschnittene Balken sehen genauso aus; Balken sind außerdem dick
                        inner = cv2.erode(mask[max(0, cy - 3):cy + ch + 3, max(0, cx - 3):cx + cw + 3], np.ones((5, 5), np.uint8), borderType=cv2.BORDER_REPLICATE)
                        inner = inner[cy - max(0, cy - 3):, cx - max(0, cx - 3):][:ch, :cw]
                        if (sub & (inner == 0)).any() or np.median(sub.sum(axis=0)) > 0.75 * ls:
                            continue
                    cols = np.where(sub.any(axis=0))[0]
                    if len(cols) < 0.8 * cw:
                        continue
                    top = np.array([np.argmax(sub[:, c]) for c in range(cw)], float)
                    bot = np.array([ch - 1 - np.argmax(sub[::-1, c]) for c in range(cw)], float)
                    has = sub.any(axis=0)
                    open_ = np.where(has, bot - top, np.nan)
                    # Spalten mit zwei getrennten Strichen (Gabel innen hohl)
                    hollow = np.array([has[c] and (np.diff(sub[:, c].astype(np.int8)) == 1).sum() + int(sub[0, c]) >= 2 for c in range(cw)])

                    def bent(edge, ok):
                        """So weit liegen die Randpunkte (90 %) höchstens neben ihrer Ausgleichsgeraden."""
                        x = np.where(ok)[0]
                        y = edge[ok]
                        for _ in range(2):  # Ausreißer (Taktstrichrest, Loch) zählen beim zweiten Mal nicht mit
                            k, c = np.polyfit(x, y, 1)
                            off = np.abs(edge[ok] - (k * np.where(ok)[0] + c))
                            keep = off <= np.percentile(off, 90)
                            x, y = np.where(ok)[0][keep], edge[ok][keep]
                        return float(np.percentile(off, 90))

                    def piece(a, b):
                        """Abschnitt [a, b) als Gabel prüfen; gibt (art, öffnung) oder None."""
                        seg = open_[a:b]
                        if b - a < (4 if short else 6) * ls or np.isnan(seg).mean() > 0.2:
                            return None
                        k = max(2, int(0.15 * (b - a)))
                        left, right = np.nanmedian(seg[:k]), np.nanmedian(seg[-k:])
                        mid = np.nanmedian(seg[(b - a) // 2 - k // 2:(b - a) // 2 + k // 2 + 1])
                        narrow, wide = min(left, right), max(left, right)
                        if wide - narrow < 0.55 * ls or narrow > 0.9 * ls or wide > 2.6 * ls:
                            return None
                        if abs(mid - (left + right) / 2) > 0.3 * ls:  # Öffnung wächst gleichmäßig
                            return None
                        if hollow[a:b].mean() < 0.4:  # zwei Schenkel, keine gefüllte Fläche
                            return None
                        # beide Schenkel sind gerade Striche; der Umriss eines Worts (Liedtext) springt von Buchstabe zu Buchstabe
                        rough = max(bent(top[a:b], has[a:b]), bent(bot[a:b], has[a:b]))
                        if _debug():
                            print(f"  Gabel-Schenkel: Abweichung von der Geraden {rough / ls:.2f} ls", file=sys.stderr)
                        if rough > 0.3 * ls:
                            return None
                        return ("cresc" if left < right else "dim"), wide

                    # „<>“ ohne Lücke: an der breitesten Stelle teilen
                    sm = np.convolve(np.nan_to_num(open_), np.ones(5) / 5, "same")
                    peak = int(np.argmax(sm))
                    parts = [(0, cw)]
                    if 6 * ls <= peak <= cw - 6 * ls:
                        parts = [(0, peak), (peak, cw)]
                    for a, b in parts:
                        r = piece(a, b)
                        if _debug():
                            print(f"  Gabel-Kandidat Sys{si}: x {cx + a}-{cx + b} h {ch / ls:.1f} ls -> {r}", file=sys.stderr)
                        if r is None:
                            continue
                        kind, wide = r
                        yc = cy + float(np.nanmedian((top[a:b] + bot[a:b]) / 2))
                        p0 = to_input_image((float(cx + a), yc))
                        p1 = to_input_image((float(cx + b), yc))
                        if any(f["system"] == si and min(f["x1"], p1[0]) - max(f["x0"], p0[0]) > 0 and abs(f["y"] - p0[1]) < 1.5 * ls for f in found):
                            continue  # schon gefunden
                        if _debug():
                            print(f"  Gabel Sys{si}: {kind} x {cx + a}-{cx + b} offen {wide / ls:.2f} ls", file=sys.stderr)
                        found.append({"x0": round(p0[0], 1), "x1": round(p1[0], 1), "y": round(p0[1], 1), "type": kind, "system": si})
    return found


def _detect_signs(multi_staffs, to_input_image, blatt=None, zeichen=()) -> list:
    """Segno- und Coda-Zeichen über den Zeilen (vomblatt_signs), in Fotokoordinaten."""
    import cv2
    import numpy as np

    import vomblatt_signs

    pred = _last_predictions.get("p")
    if pred is None:
        return []
    gray = pred.preprocessed
    if gray.ndim == 3:
        gray = cv2.cvtColor(gray, cv2.COLOR_BGR2GRAY)
    rows = sorted(multi_staffs, key=lambda ms: ms.staffs[0].min_y)
    geo = []
    prev_bottom = 0.0
    for ms in rows:
        st = min(ms.staffs, key=lambda s: s.min_y)  # oberstes System der Zeile
        grid = st.grid
        ls = float(np.median([np.median(np.diff(p.y[:5])) for p in grid])) or 10.0
        xs = np.array([float(p.x) for p in grid])
        top = np.array([float(p.y[0]) for p in grid])
        geo.append((xs, top, ls, np.full_like(top, prev_bottom + 1.0 * ls)))
        prev_bottom = float(max(s.max_y for s in ms.staffs))
    found = vomblatt_signs.detect(gray, geo, to_input_image, _debug())
    return found if blatt is None else _signs_bestaetigt(found, blatt, zeichen)


def _tempozeichen(blatt) -> list:
    """Strichelungen und Notenwert-Gleichungen (vomblatt_tempo); die App ordnet sie den gelesenen Wörtern zu."""
    if blatt is None:
        return []
    try:
        import vomblatt_tempo

        return vomblatt_tempo.zeichen(blatt)
    except Exception as e:
        print("Tempozeichen:", e, file=sys.stderr)
        return []


def _signs_bestaetigt(found, blatt, zeichen) -> list:
    """Segno und Coda nach der Bauweise ([found]) und nach dem Zeichen-Auge zusammen: Was das Auge sicher anders sieht, fällt weg; was nur das Auge sieht, kommt dazu."""
    import numpy as np
    import vomblatt_eye

    out = []
    # Arbeitsbild ← Foto: aus zwei Punkten (die Karte ist nahezu linear)
    h, w = blatt.gray.shape[:2]
    a, b, c = (np.array(blatt.map(q), float) for q in ((0.0, 0.0), (float(w), 0.0), (0.0, float(h))))
    M = np.linalg.inv(np.stack([(b - a) / w, (c - a) / h], axis=1))
    for s in found:
        p, q = M @ (np.array([s["l"], s["t"]]) - a), M @ (np.array([s["r"], s["b"]]) - a)
        bild = blatt.patch((p[0], p[1], q[0], q[1]))
        art, sicher, alle = vomblatt_eye.lesen("frei", [bild])[0] if bild is not None else ("nichts", 0, {})
        if alle.get("segno", 0) + alle.get("coda", 0) >= 0.05 or sicher < 0.6 or s["type"] in ("coda", "schlange"):
            out.append(s)
        elif _debug():
            print("Zeichen verworfen:", s, art, sicher, file=sys.stderr)
    for z in zeichen:
        if z["art"] in ("segno", "coda") and z["p"] >= 0.97 and z["zwischen"] == 0:
            # sehr kleine Segnos stehen nur am Zeilenende („hier zurückspringen“)
            if z["b"] - z["t"] < 2.2 * blatt.ls and z["r"] < blatt.rows[z["zeile"]][0].xs[-1] - 4 * blatt.lsx:
                continue
            l, t = blatt.foto(z["l"], z["t"])
            r_, b_ = blatt.foto(z["r"], z["b"])
            if not any(min(r_, s["r"]) > max(l, s["l"]) and min(b_, s["b"]) > max(t, s["t"]) for s in out):
                out.append({"type": z["art"], "l": l, "t": t, "r": r_, "b": b_, "system": z["zeile"]})
    return out


class _ProgressStream(io.TextIOBase):
    """Liest homrs Statusmeldungen mit und übersetzt sie in Fortschritt (Phase, erledigt, gesamt)."""

    def __init__(self, cb, echo):
        self.cb = cb
        self.echo = echo
        self.faden = threading.get_ident()
        self.total = 0
        self.buf = ""

    def write(self, s):
        if self.echo is not None:
            try:
                self.echo.write(s)
            except Exception:
                pass
        if threading.get_ident() != self.faden:
            return len(s)  # Meldungen der Nebenarbeiten sagen nichts über den Fortschritt
        self.buf += s
        while "\n" in self.buf:
            line, self.buf = self.buf.split("\n", 1)
            self._line(line)
        return len(s)

    def _line(self, line):
        if self.cb is None:
            return
        if line.startswith("Creating bounds for noteheads") or line.startswith("Found ") and "staff line fragments" in line:
            self.cb("STAFFS", 0, 0)
        m = re.match(r"Systems after the repair of the layout: \[(.*)\]", line)
        if m:
            # Jede Notenzeile (bzw. jedes Klaviersystem) wird einzeln gelesen
            self.total = sum(int(x) for x in m.group(1).split(",") if x.strip())
        m = re.match(r"Running TrOmr inference on staff image (\d+)", line)
        if m:
            self.cb("READ", int(m.group(1)) + 1, max(self.total, int(m.group(1)) + 1))
        if line.startswith("Writing XML") or line.startswith("Found title"):
            self.cb("WRITE", 0, 0)


def _line_gap(staff):
    """Üblicher Abstand der Notenlinien in der Linien-Ebene (Bildpunkte), None ohne Linien."""
    import numpy as np

    m = np.asarray(staff) > 0
    gaps = []
    for x in np.linspace(0, m.shape[1] - 1, 160).astype(int):
        e = np.diff(np.concatenate(([0], m[:, x].astype(np.int8), [0])))
        c = (np.flatnonzero(e > 0) + np.flatnonzero(e < 0)) / 2
        if len(c) > 4:
            gaps.append(np.diff(c))
    if not gaps:
        return None
    g = np.concatenate(gaps)
    g = g[(g >= 4) & (g <= 80)]
    if len(g) < 40:
        return None
    n = np.bincount(np.round(g).astype(int), minlength=90)
    peak = int(np.argmax(n[:-1] + n[1:]))
    near = g[np.abs(g - peak - 0.5) <= 2]
    return float(np.median(near))


def _true_bars(multi_staffs):
    import numpy as np
    """
    Erkannte Taktstriche ohne Bleistift: Im Klaviersystem geht ein Taktstrich durch beide Systeme und wird in jedem
    erkannt. Ein senkrechter Bleistiftbogen durch ein System (Harmony T. 4, 8, 12, 16) erscheint nur in einem – er ist
    kein Taktstrich (sonst bekäme das Original-Layout einen falschen Takt-Anker und die Zeichnung würde als „Druck“
    zerschnitten). Zeilen mit nur einem System bleiben unverändert.
    """
    bars = list(_last_predictions.get("bars", []))
    if not bars:
        return bars
    where = []
    for bl in bars:
        cx_, cy_ = float(bl.center[0]), float(bl.center[1])
        # System mit der nächsten Mitte (die Bereiche der beiden Systeme eines Klavierpaars überlappen sich)
        hit = None
        best = 1e9
        for mi_, ms in enumerate(multi_staffs):
            for si_, st in enumerate(ms.staffs):
                if st.min_y - 2 <= cy_ <= st.max_y + 2 and st.min_x - 5 <= cx_ <= st.max_x + 5:
                    d_ = abs(cy_ - (float(st.min_y) + float(st.max_y)) / 2)
                    if d_ < best:
                        best = d_
                        # homr führt ein Klavierpaar oft als EIN System mit 10 Linien: oben/unten an der Mitte trennen
                        half = 0
                        try:
                            if len(st.grid[0].y) >= 10:
                                mid_ = float(np.median([(float(gp.y[4]) + float(gp.y[5])) / 2 for gp in st.grid]))
                                half = 0 if cy_ < mid_ else 1
                        except Exception:
                            pass
                        hit = (mi_, si_ * 2 + half, float(st.average_unit_size), len(ms.staffs) >= 2 or half >= 0 and len(st.grid[0].y) >= 10)
        where.append((cx_, hit))
    if _debug():
        print("Taktstriche:", [(round(c), h[:2] if h else None, round(float(b.center[1])), [round(float(v)) for v in b.size]) for (c, h), b in zip(where, bars)], file=sys.stderr)
    # Bild der Segmentierung (gleiche Koordinaten wie die Taktstriche): läuft eine gerade Linie durch die Lücke zwischen
    # den beiden Systemen? So sind Klavier-Taktstriche gedruckt – homr erkennt sie manchmal nur in einem System
    pre = None
    try:
        pp_ = _last_predictions.get("p")
        if pp_ is not None:
            pre = np.asarray(pp_.preprocessed)
            if pre.ndim == 3:
                pre = pre.mean(axis=2)
    except Exception:
        pre = None

    def through_gap(bl, hit):
        if pre is None:
            return False
        try:
            st = multi_staffs[hit[0]].staffs[hit[1] // 2]
            if len(st.grid[0].y) < 10:
                return False
            cx_ = float(bl.center[0])
            gp = min(st.grid, key=lambda q: abs(float(q.x) - cx_))
            ls_ = (float(gp.y[4]) - float(gp.y[0])) / 4
            y0, y1 = int(float(gp.y[4]) + 0.5 * ls_), int(float(gp.y[5]) - 0.5 * ls_)
            if y1 - y0 < 2:
                return False
            r_ = max(1, int(round(0.2 * ls_)))
            x0, x1 = int(round(cx_)) - r_, int(round(cx_)) + r_ + 1
            band = pre[y0:y1, max(0, x0):x1]
            ctx = pre[y0:y1, max(0, x0 - int(2 * ls_)):x1 + int(2 * ls_)]
            if band.size == 0 or ctx.size == 0:
                return False
            thr = (float(np.percentile(ctx, 5)) + float(np.percentile(ctx, 95))) / 2
            if float(np.percentile(ctx, 95)) - float(np.percentile(ctx, 5)) < 30:
                return False
            rows = (band < thr).any(axis=1)
            return float(rows.mean()) >= 0.85
        except Exception:
            return False

    keep = []
    for i, (cx_, hit) in enumerate(where):
        if hit is None or not hit[3]:
            keep.append(bars[i])
            continue
        tol = 0.75 * hit[2]  # ~1,5 Linienabstände (average_unit_size ≈ 2 Linienabstände)
        cy_ = float(bars[i].center[1])
        partner = any(
            j != i and abs(c2 - cx_) <= tol and (
                (h2 is not None and h2[0] == hit[0] and h2[1] != hit[1])
                # Taktstrich mit Mitte zwischen den Systemen (keinem zugeordnet): geht durch beide
                or (h2 is None and abs(float(bars[j].center[1]) - cy_) < 4 * hit[2]))
            for j, (c2, h2) in enumerate(where))
        if partner or through_gap(bars[i], hit):
            keep.append(bars[i])
    if len(keep) < len(bars):
        print(f"Taktstriche: {len(bars) - len(keep)} nur in einem System (Bleistift) verworfen", file=sys.stderr)
        if _debug():
            print("  verworfen bei x:", sorted(round(float(b.center[0])) for b in bars if not any(b is k for k in keep)), file=sys.stderr)
    return keep


def _overlay(multi_staffs, to_input_image) -> str:
    """Erkannte Notenlinien, Notenköpfe und Zeilenrahmen in Fotokoordinaten (JSON für die App)."""
    import json

    staffs = []
    notes = []
    true_bars = _true_bars(multi_staffs)
    for ms in multi_staffs:
        for st in ms.staffs:
            grid = st.grid
            step = max(1, len(grid) // 28)
            pts = grid[::step] + ([grid[-1]] if grid[-1] is not grid[::step][-1] else [])
            n_lines = len(grid[0].y)
            lines = []
            for li in range(n_lines):
                line = []
                for gp in pts:
                    x, y = to_input_image((float(gp.x), float(gp.y[li])))
                    line += [round(x, 1), round(y, 1)]
                lines.append(line)
            x0, y0 = to_input_image((float(st.min_x), float(st.min_y)))
            x1, y1 = to_input_image((float(st.max_x), float(st.max_y)))
            # Taktstriche (Mitte, Fotokoordinaten) – für den Notensatz im Original-Layout
            bars = []
            for bl in true_bars:
                cx_, cy_ = float(bl.center[0]), float(bl.center[1])
                if st.min_y - 2 <= cy_ <= st.max_y + 2 and st.min_x - 5 <= cx_ <= st.max_x + 5:
                    bx, by = to_input_image((cx_, cy_))
                    bars.append(round(bx, 1))
            staffs.append({"lines": lines, "box": [round(x0), round(y0), round(x1), round(y1)], "bars": sorted(bars)})
            for n in st.get_notes():
                x, y = to_input_image((float(n.center[0]), float(n.center[1])))
                notes += [round(x, 1), round(y, 1)]
    return json.dumps({"staffs": staffs, "notes": notes, "leer": _im_foto("tab", to_input_image) + _im_foto("griff", to_input_image)})


def hole_full(band, hole, oy, ox):
    """Maske „liegt im Loch“ in Bandgröße."""
    import numpy as np

    m = np.zeros(band.shape, bool)
    m[oy:oy + hole.shape[0], ox:ox + hole.shape[1]] = hole
    return m


def _stift_karte(gross, systems, to_input_image, pred, zone, ls, scale):
    """Handschrift außerhalb der Notenlinien im Maßstab der Notiz-Ebene, gemessen im Arbeitsfoto voller Größe (vomblatt_stift.maske)"""
    import cv2
    import numpy as np
    import vomblatt_stift

    H, W = gross.shape[:2]
    ph, pw = pred.preprocessed.shape[:2]
    a0, a1 = to_input_image((0.0, 0.0)), to_input_image((float(pw), float(ph)))
    M = np.float32([[(a1[0] - a0[0]) / pw, 0, a0[0]], [0, (a1[1] - a0[1]) / ph, a0[1]]])
    ebenen = [cv2.warpAffine((np.asarray(e) > 0).astype(np.uint8), M, (W, H), flags=cv2.INTER_NEAREST) > 0 for e in (pred.staff, pred.notehead, pred.stems_rest)]
    band = np.zeros((H, W), np.uint8)
    for ms in systems:
        for st in ms.staffs:
            for g0 in range(0, len(st.grid[0].y), 5):
                g1 = min(len(st.grid[0].y) - 1, g0 + 4)
                rand = 0.35 * float(np.median(np.diff(st.grid[0].y[:5])))
                oben = [to_input_image((float(p.x), float(p.y[g0]) - rand)) for p in st.grid]
                unten = [to_input_image((float(p.x), float(p.y[g1]) + rand)) for p in st.grid]
                cv2.fillPoly(band, [np.array(oben + unten[::-1], np.int32)], 1)
    return vomblatt_stift.maske(gross, ebenen, band > 0, zone, ls / scale, scale)


def _stift_gegen_text(stift, boxes, zeichen, zeilen, hairpins, scale, ls, gray, zone, stuecke):
    """
    Die Texterkennung liest auch Handschrift. Ein Rahmen, dessen Tinte überwiegend Bleistift ist, gilt nicht als Druck; auf Blättern voller Text
    (Liederbuch) bleibt Gelesenes Druck. Erkannte Notationszeichen und Gabeln sind nie Handschrift. Ändert [stift], liefert die übrigen Rahmen.
    """
    import numpy as np

    h, w = stift.shape
    aus = lambda b, r=0.0: (slice(int(max(0, b[1] - r)), int(min(h, max(0, b[3] + r))) + 1), slice(int(max(0, b[0] - r)), int(min(w, max(0, b[2] + r))) + 1))
    for b in zeichen:
        # mitten in einem handgeschriebenen Wort ist ein „Zeichen“ ein Buchstabe, und eines, das nur einen Teil der Zahl deckt, ist keins
        q = aus(b)
        drin = set(np.unique(stift[q][stift[q] > 0]).tolist())
        rundum = stift[aus((b[0] - 1.2 * ls, b[1] + 0.3 * (b[3] - b[1]), b[2] + 1.2 * ls, b[3]))]
        if set(np.unique(rundum[rundum > 0]).tolist()) - drin:
            continue
        nah = stift[aus(b, 3.5 * ls)]
        if any(0 < (stift[q] == k).sum() < 0.65 * (nah == k).sum() and (stift == k).sum() < 1.2 * (nah == k).sum() for k in drin):
            continue
        stift[aus(b, 0.2 * ls)] = 0
    for g in hairpins:
        x0, x1, y = (float(g[k]) * scale for k in ("x0", "x1", "y"))
        stift[aus((x0, y - ls, x1, y + ls))] = 0
    def anteil(b):
        q = aus(b)
        g = gray[q]
        if g.size and np.percentile(g, 85) < 238:   # graues Feld: gedruckt
            return 0.0
        tinte = g < 205
        return float((stift[q] > 0)[tinte].mean()) if tinte.any() else 0.0

    innen = [b for b in zeilen if zone[int(min(h - 1, max(0, (b[1] + b[3]) / 2))), int(min(w - 1, max(0, (b[0] + b[2]) / 2)))]]
    if len(innen) >= 20 and sum(anteil(b) > 0.5 for b in innen) < 0.45 * len(innen):
        for b in zeilen + boxes:
            stift[aus(b, 0.3 * ls)] = 0
        stift[stift < 0] = 0
        return boxes
    if _debug(): print("BOXEN", [(tuple(int(v) for v in b), round(anteil(b), 2)) for b in boxes], "ZEICHEN", [tuple(int(v) for v in b) for b in zeichen], file=sys.stderr)
    # so weit streut gelesener Druck auf diesem Blatt: erst darüber gilt ein Zweifelsfall als Handschrift
    mitte = [(q[0] + q[2] / 2, q[1] + q[3] / 2, q[4], int(stift[aus((q[0], q[1], q[0] + q[2], q[1] + q[3]))].max(initial=0))) for q in stuecke]
    druck = [q[2] for q in mitte if q[3] <= 0 and any(b[0] <= q[0] <= b[2] and b[1] <= q[1] <= b[3] for b in boxes)]
    huerde = max(0.08, float(np.percentile(druck, 90)) + 0.03) if len(druck) >= 6 else 0.12
    # streut der Druck stark, brauchen auch die klaren Fälle mehr Abstand – oder einen Nachbarn, der ihn hat
    klar = huerde + 0.03 if len(druck) >= 6 else 0.0
    sicher = [(q, m[3]) for q, m in zip(stuecke, mitte) if m[3] > 0 and (stift[aus((q[0], q[1], q[0] + q[2], q[1] + q[3]))] == m[3]).any()]
    fest = [q for q, _ in sicher if q[4] >= klar]
    for q, k in sicher:
        if q[4] < klar and not any(a[0] - ls < q[0] + q[2] and q[0] < a[0] + a[2] + ls and a[1] - ls < q[1] + q[3] and q[1] < a[1] + a[3] + ls for a in fest):
            stift[aus((q[0], q[1], q[0] + q[2], q[1] + q[3]), 2)] *= stift[aus((q[0], q[1], q[0] + q[2], q[1] + q[3]), 2)] != k
    for b in zeilen + boxes:   # eine gedruckte Zeile zieht Zweifelsfälle mit
        if (stift[aus(b)] < 0).any() and b[2] - b[0] > 3 * (b[3] - b[1]) and anteil(b) < 0.5:
            stift[aus(b)] = np.maximum(stift[aus(b)], 0)
    for k in np.unique(stift[stift < 0]):
        teil = stift == k
        ys, xs = np.nonzero(teil)
        q = min(stuecke, key=lambda q: abs(q[0] - xs.min()) + abs(q[1] - ys.min()) + abs(q[0] + q[2] - xs.max()) + abs(q[1] + q[3] - ys.max()))
        stift[teil] = -k if q[4] >= huerde else 0
    out = []
    grau_ = [anteil(b) for b in boxes]
    reihe = [b for b, q in zip(boxes, grau_) if q <= 0.3]
    for b, q in zip(boxes, grau_):
        # steht in einer Reihe gedruckter Akkorde gleicher Größe
        t = b[3] - b[1]
        if q > 0.5 and len({round(a[0]) for a in reihe if abs(a[1] + a[3] - b[1] - b[3]) < 1.2 * ls + 0.06 * abs(a[0] - b[0]) and 0.72 < (a[3] - a[1]) / max(1.0, t) < 1.4}) >= 2:
            schwach = [p for p in stuecke if b[0] <= p[0] + p[2] / 2 <= b[2] and b[1] <= p[1] + p[3] / 2 <= b[3]]
            if schwach and np.median([p[4] for p in schwach]) < 0.2:
                stift[aus(b)] = 0
                q = 0.0
        if q <= 0.5:
            out.append(b)
            if b[2] - b[0] < 5 * ls and gray[aus(b)].size and np.percentile(gray[aus(b)], 85) < 238:
                stift[aus(b)] = 0
    return out


def _druck_am_text(boxes, stueck, stuecke, stift, kaesten, gray, ls):
    """
    Buchstaben, die zu einem gelesenen gedruckten Text gehören (auch der abgeschnittene erste: „D. C.“), als Karte. Trägt in [kaesten] den Kasten um
    einen einzelnen Buchstaben ein, auch wenn eine Zeichnung daran hängt.
    """
    import cv2
    import numpy as np

    h, w = gray.shape
    nummern = set()
    for b in boxes:
        b = list(b)
        for _ in range(3):
            neu = False
            for x, y, bb, hh, ab, k in stuecke:
                if k in nummern or ab >= 0.05 or hh > 1.3 * (b[3] - b[1]) + 2 or bb > 2.5 * ls or not b[1] - 0.3 * ls < y + hh / 2 < b[3] + 0.3 * ls:
                    continue
                if x + bb > b[0] - 0.7 * ls and x < b[2] + 0.7 * ls:
                    nummern.add(k); neu = True
                    b[0], b[2] = min(b[0], x), max(b[2], x + bb)
            if not neu:
                break
    karte = cv2.dilate(np.isin(stueck, [int(k) for k in nummern]).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
    tinte = gray < 205
    for b in boxes:
        if not (0.4 * ls < b[2] - b[0] < 3 * ls and 0.7 * ls < b[3] - b[1] < 3 * ls):
            continue
        cx, cy, e = int((b[0] + b[2]) / 2), int((b[1] + b[3]) / 2), int(0.75 * ls)
        rand = []
        for achse, richtung in ((0, -1), (0, 1), (1, -1), (1, 1)):   # oben, unten, links, rechts
            for d in range(int(0.7 * ls), int(2.2 * ls)):
                z = (cy if achse == 0 else cx) + richtung * d
                if not 1 <= z < (h if achse == 0 else w) - 1:
                    break
                q = tinte[z - 1:z + 2, max(0, cx - e):cx + e].any(0) if achse == 0 else tinte[max(0, cy - e):cy + e, z - 1:z + 2].any(1)
                if q.size and q.mean() > 0.9:
                    rand.append(z); break
            else:
                rand.append(None)
        if len(rand) < 4 or sum(z is not None for z in rand) < 3:
            continue
        o, u, l, r = rand
        o, u = (o if o is not None else 2 * cy - u), (u if u is not None else 2 * cy - o)
        l, r = (l if l is not None else 2 * cx - r), (r if r is not None else 2 * cx - l)
        if max(u - o, r - l) < 1.5 * min(u - o, r - l):
            d = max(3, int(0.45 * ls)); m = np.zeros((h, w), np.uint8)
            cv2.rectangle(m, (l - d, o - d), (r + d, u + d), 1, -1)
            kaesten |= m > 0
            stift[(m > 0) & (stift < 0)] = 0
    return karte & (stift <= 0)


def _extract_notes(image_path, multi_staffs, to_input_image, print_boxes=(), pedals=(), hairpins=(), max_side=1800, return_clean=False, signs=(), text_rows=None, stift_out=None, fragen=None, antwort=None):
    """
    Handschriftliche Notizen (Bleistift, Kuli, Buntstift) vom Druck trennen und freistellen.
    1. Weißabgleich: Papierhintergrund schätzen (Schließen mit großem Kern) und herausrechnen.
    2. Was die Segmentierung als Druck kennt (Linien, Köpfe, Hälse, Schlüssel, Symbole), abziehen.
    3. Übrige Stücke einzeln prüfen: farbig → Notiz; grau → Notiz nur, wenn deutlich heller als
       Druckerschwärze (Bleistift); tiefschwarz → Druck (Akkordbuchstaben, Fingersätze, Text).
    [print_boxes]: Rahmen (l, t, r, b im Eingabebild) von Text, den die Texterkennung als Druck gelesen hat
    (Akkordsymbole, Anweisungen, Fingersätze) – Stücke darin sind Druck, egal wie hell sie wirken.
    [signs]: Rahmen erkannter Notationszeichen („Ped.“, ✽, Segno …), sie sind immer Druck.
    [print_boxes], [pedals], [hairpins] und [signs] dürfen auch Funktionen sein: Sie werden erst geholt, wenn sie gebraucht werden
    (die erste Hälfte der Arbeit läuft so schon, während Text und Fingersätze noch gelesen werden).
    Nur in den Bereichen um die Notensysteme. Liefert (RGBA-Bild, Maßstab gegenüber dem Eingabebild).
    """
    import cv2
    import numpy as np
    import vomblatt_netz

    stage = vomblatt_netz.Stufen("Notizen")
    pred = _last_predictions.get("p")
    img = cv2.imread(image_path, cv2.IMREAD_COLOR)
    if img is None or pred is None:
        return None, 1.0
    H0, W0 = img.shape[:2]
    scale = min(1.0, max_side / max(H0, W0))
    gross = img
    if scale < 1.0:
        img = cv2.resize(img, (int(W0 * scale), int(H0 * scale)), interpolation=cv2.INTER_AREA)
    h, w = img.shape[:2]

    # Abbildung Segmentierung (vorverarbeitetes Bild) → dieses Bild
    ph, pw = pred.preprocessed.shape[:2]
    ax0, ay0 = to_input_image((0.0, 0.0))
    ax1, ay1 = to_input_image((float(pw), float(ph)))
    sx, sy = (ax1 - ax0) / pw * scale, (ay1 - ay0) / ph * scale
    M = np.float32([[sx, 0, ax0 * scale], [0, sy, ay0 * scale]])

    layers_ = {}

    def to_img(mask):
        # je Ebene nur einmal umrechnen (Ergebnis nie an Ort und Stelle ändern)
        if id(mask) not in layers_:
            m = (mask > 0).astype(np.uint8) * 255
            layers_[id(mask)] = cv2.warpAffine(m, M, (w, h), flags=cv2.INTER_NEAREST)
        return layers_[id(mask)]

    # Linienabstand im Bild (für Kerngrößen)
    systems = sorted(multi_staffs, key=lambda ms: ms.staffs[0].min_y)
    ls_pre = float(np.median([np.median(np.diff(p.y[:5])) for ms in systems for st in ms.staffs for p in st.grid])) or 10.0
    ls = max(4.0, ls_pre * sy)

    # 1. Weißabgleich je Farbkanal
    k = max(15, int(2.5 * ls)) | 1
    kern = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (k, k))
    norm = np.empty_like(img)
    shade = np.ones(img.shape[:2], np.float32)
    for c in range(3):
        bg = cv2.morphologyEx(img[:, :, c], cv2.MORPH_CLOSE, kern)
        bg = cv2.GaussianBlur(bg, (0, 0), k / 3)
        norm[:, :, c] = vomblatt_netz.abgleich(img[:, :, c], bg)
        # Fürs Foto: was viel dunkler ist als das Papier (Tisch, Schatten am Rand), nicht mit aufhellen –
        # sonst wird aus dem Rauschen dort ein bunter Streifen (Musiker-Board 24.12.)
        shade = np.minimum(shade, bg.astype(np.float32) / max(1.0, 0.4 * float(np.percentile(bg, 75))))
    stage("Weißabgleich")
    gray = cv2.cvtColor(norm, cv2.COLOR_BGR2GRAY)
    hsv = cv2.cvtColor(norm, cv2.COLOR_BGR2HSV)
    sat = hsv[:, :, 1]
    # Textmarker (Akkordbuchstaben übermalt, Gideon 18.11.): breite, helle, farbige Flächen. Bleistift und farbige
    # Stifte sind dünne Striche und überstehen das Öffnen mit ~0,7 ls nicht. Die Fläche samt allem darin (gedruckte
    # Buchstaben, die durch den Marker farbig wirken) gehört nicht in die Notiz-Ebene – sonst bleibt ein Farbfleck
    # mit ausgeschnittenem Buchstaben oder ein farbiger Doppelgänger des Akkordsymbols der App.
    marker = np.zeros(gray.shape, bool)
    try:
        colm = ((sat > 22) & (hsv[:, :, 2] > 140)).astype(np.uint8)
        ko_ = max(3, int(0.7 * ls)) | 1
        broad_ = cv2.morphologyEx(colm, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (ko_, ko_)))
        if broad_.any():
            kc2_ = max(3, int(1.6 * ls)) | 1  # Buchstaben in der Fläche schließen
            broad_ = cv2.morphologyEx(broad_, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kc2_, kc2_)))
            kd2_ = 2 * max(1, int(0.3 * ls)) + 1  # weicher Rand
            marker = cv2.dilate(broad_, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kd2_, kd2_))) > 0
        if _debug():
            print(f"  Notizen: Textmarker {float(marker.mean()) * 100:.2f} % der Fläche", file=sys.stderr)
        if os.environ.get("VOMBLATT_DEBUG_IMG"):
            dm_ = norm.copy(); dm_[marker] = (dm_[marker] * 0.5 + np.array([255, 0, 255]) * 0.5).astype(np.uint8)
            cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "marker_dbg.png"), dm_)
            cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "sat_dbg.png"), sat)
    except Exception as e:
        print("Textmarker:", e, file=sys.stderr)

    stage("Marker")
    # Druck laut Segmentierung – aber nur, wo das Foto auch druckdunkel ist: homr hält lange Bleistiftstriche
    # (Seiten eines Kreises) gern für Hälse oder Symbole; blasser Bleistift darf nicht als Druck verschwinden
    staff_px = to_img(pred.staff) > 0
    thin_ref = float(np.percentile(gray[staff_px], 25)) if staff_px.any() else 120.0
    print_dark = gray < thin_ref + 0.35 * (255 - thin_ref)
    printed = np.zeros((h, w), np.uint8)
    for layer in (pred.staff, pred.notehead, pred.stems_rest, pred.clefs_keys, pred.symbols):
        printed |= to_img(layer)
    seg_raw = printed > 0
    printed = ((printed > 0) & (print_dark | staff_px | (to_img(pred.notehead) > 0))).astype(np.uint8) * 255
    pencil_in_seg = int((seg_raw & ~(printed > 0)).sum())
    printed = cv2.dilate(printed, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (max(3, int(0.35 * ls)) | 1,) * 2))

    # Bereich um die Systeme
    zone = np.zeros((h, w), np.uint8)
    for ms in systems:
        for st in ms.staffs:
            x0, y0 = to_input_image((float(st.min_x), float(st.min_y)))
            x1, y1 = to_input_image((float(st.max_x), float(st.max_y)))
            m = 6 * ls_pre * sy / scale
            # waagrecht knapp (sonst kommen Buchkanten und Nachbarseiten mit), senkrecht großzügig
            mx = 1.5 * ls_pre * sy / scale
            # links erst hinter Klammer und Anfangsstrich, rechts knapp über das Zeilenende
            cv2.rectangle(zone, (int((x0 + mx / 4) * scale), int((y0 - m) * scale)), (int((x1 + mx / 3) * scale), int((y1 + m) * scale)), 255, -1)

    # Handschrift außerhalb der Notenlinien an ihrem Grau erkennen (vomblatt_stift); was das ist, entscheiden die Regeln unten nicht mehr
    stift, kaesten_, stueck_, stuecke = np.zeros((h, w), np.int32), np.zeros((h, w), bool), np.zeros((h, w), np.int32), np.zeros((0, 6))
    try:
        import vomblatt_netz

        if not vomblatt_netz._aus("no_stift"):   # Vergleich in der Testfassung
            stift, kaesten_, stueck_, stuecke = _stift_karte(gross, systems, to_input_image, pred, zone, ls, scale)
    except Cancelled:
        raise
    except Exception as e:
        print("Bleistift-Probe:", e, file=sys.stderr)
    del gross
    stage("Bleistift-Probe")

    # Druckerschwärze: typischer Grauwert in den Notenköpfen
    heads = to_img(pred.notehead) > 0
    ink_dark = float(np.percentile(gray[heads], 30)) if heads.any() else 40.0
    pencil_limit = ink_dark + 0.45 * (255 - ink_dark)
    # Dünner Druck (Notenlinien): wie dunkel erscheint er in diesem Foto? Je unschärfer, desto heller.
    lines_m = (to_img(pred.staff) > 0) & (zone > 0)
    thin_dark = float(np.percentile(gray[lines_m], 25)) if lines_m.any() else ink_dark
    if _debug():
        print(f"  Notizen: Linien {thin_dark:.0f} (p25), Köpfe {ink_dark:.0f}, ls {ls:.1f}px", file=sys.stderr)

    cand = ((gray < 234) | (sat > 70)) & (zone > 0) & (printed == 0)
    # Bleistiftstriche, die eine Notenlinie kreuzen, sind dort unterbrochen (die Linie gilt als Druck). Linienpixel
    # mit Notiz-Tinte direkt darüber und darunter gehören zum Strich – so bleibt ein Kreis ein Stück und wird nicht in
    # kleine Teile zerlegt, die einzeln als „Druckrest im System“ verworfen würden. Grauwert von oben übernehmen.
    try:
        staff_line = (cv2.dilate(to_img(pred.staff), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (max(3, int(0.35 * ls)) | 1,) * 2)) > 0) & (printed > 0)
        staff_line &= ~(cv2.dilate(to_img(pred.stems_rest) | to_img(pred.notehead), np.ones((3, 3), np.uint8)) > 0)
        T = max(2, int(0.6 * ls))
        up = cand.copy(); dn = cand.copy()
        gfill = np.where(cand, gray, 255).astype(np.uint8)
        for _ in range(T):
            nxt = up[:-1] & staff_line[1:] & ~up[1:]
            gfill[1:][nxt] = gfill[:-1][nxt]
            up[1:] |= nxt
            dn[:-1] |= dn[1:] & staff_line[:-1]
        bridged = staff_line & up & dn & ~cand
        if bridged.any():
            gray = gray.copy()
            gray[bridged] = gfill[bridged]
            norm = norm.copy()
            norm[bridged] = np.dstack([gfill] * 3)[bridged]
            cand = cand | bridged
    except Exception as e:
        print("Notizen überbrücken:", e, file=sys.stderr)
    stage("Druck")
    # Tinte pixelgenau trennen: druckdunkel (samt weichem Rand) und heller. Ein zarter Bleistiftkreis, der eine
    # gedruckte Linie (Pedal, Bogen, Taktstrich) berührt, bleibt so ein eigenes Stück und wird nicht mit ihr
    # zusammen verworfen – und umgekehrt kommt keine Druckzeile mit dem Kreis in die Notizen.
    print_thr = thin_dark + 0.35 * (255 - thin_dark)
    core = cand & (gray < print_thr)
    rr = max(1, int(round(0.12 * ls)))
    darkp = cand & (cv2.dilate(core.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * rr + 1, 2 * rr + 1))) > 0)
    # Helle Tinte unabhängig von der Druck-Segmentierung: alles deutlich unter Papierweiß, außer dem weichen Rand
    # druckdunkler Striche (Notenlinien, Köpfe, Hälse, Schrift). Ob es Bleistift ist, entscheidet danach die Form.
    r2 = max(2, int(round(0.2 * ls)))
    near_print = cv2.dilate((gray < print_thr).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * r2 + 1, 2 * r2 + 1))) > 0
    # Notenlinien sind an unscharfen Stellen heller als Druck – sie samt Rand nie als helle Tinte zählen
    staff_zone = cv2.dilate(staff_px.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * r2 + 1, 2 * r2 + 1))) > 0
    lightp = ((gray < 238) & ~near_print & ~staff_zone & (zone > 0) & (sat <= 70)) & ~darkp
    # Gleichmäßig graue Flächen (Abzeichen „Demo Track“, Titelbalken, Rasterflächen): mit allem darin keine Notiz
    try:
        kf = max(3, int(0.9 * ls)) | 1
        disk = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kf, kf))
        # mittelgraue Flächen (Abzeichen, Raster) und dunkle Flächen fern von Notenköpfen (Balken mit weißer Schrift);
        # Akkordtrauben aus Notenköpfen sind auch dunkle Flächen – die zählen nicht
        # graue Flächen dürfen weiße Schrift enthalten (vorher schließen); auch sehr hellgraue Flächen zählen –
        # Bleistift ist ein dünner Strich und passt nie ganz in die Prüfscheibe
        midm = ((gray > 100) & (gray < 232)).astype(np.uint8)
        kc = 3
        midm = cv2.morphologyEx(midm, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kc, kc)))
        # größere Prüfscheibe: Handschrift (Striche mit grauem Hof) füllt nie eine Fläche von 1,4 Linienabständen
        disk_m = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(1.4 * ls) | 1,) * 2)
        fill_mid = cv2.morphologyEx(midm, cv2.MORPH_OPEN, disk_m) > 0
        fill_mid &= ~(cv2.dilate(heads.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(1.5 * ls) | 1,) * 2)) > 0)
        fill_dark = cv2.morphologyEx((gray <= 100).astype(np.uint8), cv2.MORPH_OPEN, disk) > 0
        fill_dark &= ~(cv2.dilate(heads.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(4 * ls) | 1,) * 2)) > 0)
        kd = int(3 * kf) | 1  # großzügig: auch der helle Rand eines Abzeichens gehört dazu
        fill_reg = cv2.dilate((fill_mid | fill_dark).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kd, kd))) > 0
        lightp &= ~fill_reg
        cand &= ~fill_reg
        darkp &= ~fill_reg
        stift[fill_reg] = 0
    except Exception as e:
        print("Flächen:", e, file=sys.stderr)
    stift[marker] = 0
    cand = cand | lightp
    stage("Tinte und Flächen")
    # Einkreisungen: Nicht-Druck-Tinte (auch blasse Striche), leicht verdickt – schließt Lücken an Notenlinien und
    # Hälsen –, die eine Fläche rundum umschließt, in der gedruckte Noten liegen. Gedruckte Bögen, Pedallinien, Gabeln
    # umschließen nichts; Buchstaben umschließen keine Druckschwärze; Kästen (Formteil-Buchstaben) sind rechteckig.
    # Die Striche gefundener Einkreisungen kommen samt blasser Stellen vollständig in die Notiz-Ebene.
    ring_px = np.zeros((h, w), bool)
    try:
        r3 = max(3, int(round(0.4 * ls)))
        far = ~(cv2.dilate(((gray < print_thr) | staff_px).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * r3 + 1, 2 * r3 + 1))) > 0)
        faint = (gray < 244) & far & (zone > 0) & (sat <= 70) & (printed == 0)
        try:
            faint &= ~fill_reg
            faint &= ~marker
        except NameError:
            pass
        fn_, flab_, fst_, _ = cv2.connectedComponentsWithStats(faint.astype(np.uint8), connectivity=8)
        okf = np.zeros(fn_, bool)
        for k in range(1, fn_):
            okf[k] = max(fst_[k][2], fst_[k][3]) >= 0.4 * ls
        faint = okf[flab_]
        src = cand | faint
        re_ = max(2, int(round(0.5 * ls)))
        ringm = cv2.dilate(src.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * re_ + 1, 2 * re_ + 1)))
        if os.environ.get("VOMBLATT_DEBUG_IMG"):
            dv = np.dstack([gray] * 3).copy()
            dv[ringm > 0] = (dv[ringm > 0] * 0.5 + np.array([0, 200, 255]) * 0.5).astype(np.uint8)
            dv[faint] = (0, 120, 255)
            dv[cand] = (0, 0, 200)
            cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "ring_dbg.png"), dv)
        res_ = cv2.findContours(ringm, cv2.RETR_CCOMP, cv2.CHAIN_APPROX_SIMPLE)
        contours, hier = res_[-2], res_[-1]
        dark_print = (gray < print_thr) & ~staff_px & ~cand
        n_rings = 0
        if hier is not None:
            for ci, cnt_ in enumerate(contours):
                if hier[0][ci][3] < 0:
                    continue  # nur Löcher
                bx_, by_, bw_, bh_ = cv2.boundingRect(cnt_)
                if bw_ < 1.5 * ls or bh_ < 1.5 * ls or bw_ > 14 * ls or bh_ > 16 * ls:
                    continue
                hole = np.zeros((bh_, bw_), np.uint8)
                cv2.drawContours(hole, [cnt_ - np.array([bx_, by_])], -1, 1, -1)
                hole = hole > 0
                area_ = float(hole.sum())
                if area_ > 0.88 * bw_ * bh_:
                    continue  # rechteckig (gedruckter Kasten)
                inside_dark = float((dark_print[by_:by_ + bh_, bx_:bx_ + bw_] & hole).sum())
                inside_heads = float((heads[by_:by_ + bh_, bx_:bx_ + bw_] & hole).sum())
                if inside_heads < 0.3 * ls * ls and inside_dark < 0.5 * ls * ls:
                    continue
                # nicht am Zeilenanfang (Klammer, Schlüssel, Vorzeichen bilden dort geschlossene Formen)
                zc_ = np.where(zone[by_:by_ + bh_].any(axis=0))[0]
                if len(zc_) and bx_ < zc_.min() + 5 * ls:
                    continue
                y0b, x0b = max(0, by_ - re_ - 2), max(0, bx_ - re_ - 2)
                y1b, x1b = min(h, by_ + bh_ + re_ + 2), min(w, bx_ + bw_ + re_ + 2)
                big_band = np.zeros((y1b - y0b, x1b - x0b), np.uint8)
                big_band[by_ - y0b:by_ - y0b + bh_, bx_ - x0b:bx_ - x0b + bw_] = hole
                big_band = cv2.dilate(big_band, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * re_ + 3, 2 * re_ + 3))) > 0
                # nur der Ring um das Loch, nicht sein Inneres (Akkordbuchstaben, Schatten darin)
                inner = cv2.erode(hole_full(big_band, hole, by_ - y0b, bx_ - x0b).astype(np.uint8),
                                  cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * re_ + 3, 2 * re_ + 3))) > 0
                big_band &= ~inner
                band_src = big_band & src[y0b:y1b, x0b:x1b]
                band_cand = big_band & cand[y0b:y1b, x0b:x1b]
                # überwiegend echte Striche (nicht nur blasser Schleier)
                if band_src.sum() == 0 or band_cand.sum() < 0.35 * band_src.sum():
                    continue
                ring_px[y0b:y1b, x0b:x1b] |= band_src
                n_rings += 1
        # blasse Ringteile als helle Tinte übernehmen
        add = ring_px & ~cand
        if add.any():
            lightp = lightp | add
            cand = cand | add
        print(f"Notizen: {n_rings} Einkreisungen", file=sys.stderr)
    except Exception as e:
        print("Einkreisungen:", e, file=sys.stderr)
    stage("Einkreisungen")
    n1, lab1, st1, _ = cv2.connectedComponentsWithStats(darkp.astype(np.uint8), connectivity=8)
    n2, lab2, st2, _ = cv2.connectedComponentsWithStats(lightp.astype(np.uint8), connectivity=8)
    lab = lab1.astype(np.int32)
    lab[lightp] = lab2[lightp] + (n1 - 1)
    stats = np.vstack([st1, st2[1:]])
    n = n1 + n2 - 1
    is_light = np.zeros(n, bool)
    is_light[n1:] = True
    # Zusammengehörige helle Striche (Abstand bis ~0,5 Linienabstände): ergeben sie zusammen eine große Form
    # (Kreis, Schleife, Pfeil ≥ 3 Linienabstände), sind auch ihre kleinen Teile Notiz – ein Kreisbogen zwischen
    # zwei Notenlinien ist dann kein „Druckrest im System“
    rd = max(1, int(round(0.35 * ls)))  # überbrückt auch die Lücke an einer Notenlinie samt Rand
    near = cv2.dilate(lightp.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * rd + 1, 2 * rd + 1)))
    sn, slab, sst, _ = cv2.connectedComponentsWithStats(near, connectivity=8)
    big_struct = np.zeros(sn, bool)
    for k in range(1, sn):
        bx_, by_, bw_, bh_ = sst[k][:4]
        if max(bw_, bh_) - 2 * rd < 3 * ls:
            continue
        # nur dünne, gekrümmte Striche: keine Flächen (graue Abzeichen, Balken) und keine geraden Linien
        # (Kastenränder, Seitenkanten, Falz)
        reg = ((slab[by_:by_ + bh_, bx_:bx_ + bw_] == k) & lightp[by_:by_ + bh_, bx_:bx_ + bw_]).astype(np.uint8)
        cnt = int(reg.sum())
        if cnt == 0:
            continue
        fill = cnt / float(bw_ * bh_)
        # gerade: Hauptachsen der Tinte (eine Linie ist extrem schmal gegenüber ihrer Länge, eine Schleife nicht)
        yy_, xx_ = np.nonzero(reg)
        cov = np.cov(np.vstack([xx_.astype(np.float64), yy_.astype(np.float64)])) if cnt > 3 else np.eye(2)
        ev = np.sort(np.linalg.eigvalsh(cov))
        straight = float(np.sqrt(max(ev[0], 0.0) / max(ev[1], 1e-6))) < 0.08
        # Fläche: irgendwo dicker als ein Bleistiftstrich
        thick_ = float(cv2.distanceTransform(reg, cv2.DIST_L2, 3).max()) > 0.35 * ls
        # deutlich grau (kein Durchscheinen der Rückseite, kein Schatten): genug Pixel klar unter Papierweiß
        gsub = gray[by_:by_ + bh_, bx_:bx_ + bw_][reg > 0]
        clear = float((gsub < 228).mean()) >= 0.12
        big_struct[k] = fill < 0.25 and not straight and not thick_ and clear
    cand = cand.astype(np.uint8) * 255
    keep = np.zeros(n, bool)
    comp_dark = np.full(n, 200.0, np.float32)  # dunkelste Stellen je Stück (für die Deckkraft)
    whys = [""] * n
    min_area = max(6, int(0.08 * ls * ls))
    dbg_items = []
    # gelesener Text ist nie höher als ~2,5 Linienabstände – höhere „Wörter“ sind falsch gelesene Zeichnungen
    # (ein Kreis um eine Note wird gern als „O“ gelesen)
    print_boxes, pedals, hairpins = (q() if callable(q) else q for q in (print_boxes, pedals, hairpins))
    stage("warten")
    boxes = [(l * scale, t * scale, r * scale, b * scale) for (l, t, r, b) in print_boxes if (b - t) * scale <= 2.5 * ls]
    zeichen_ = [tuple(v * scale for v in b) for b in (signs() if callable(signs) else signs)]
    if stift.any():
        boxes = _stift_gegen_text(stift, boxes, zeichen_, [tuple(v * scale for v in b) for b in text_rows()] if text_rows else [], hairpins, scale, ls, gray, zone, stuecke)
    if _debug():
        print("Bleistift-Probe:", len(np.unique(stift)) - 1, "Stücke", file=sys.stderr)
    if antwort is not None and (stift > 0).any():
        # Welche gelesenen Wörter sind Handschrift, und wo stehen einzelne handschriftliche Zeichen? Die App nimmt sie dann nicht als Akkord, Fingersatz …
        def hand_(b):
            q = (slice(int(max(0, b[1] * scale)), int(max(0, b[3] * scale)) + 1), slice(int(max(0, b[0] * scale)), int(max(0, b[2] * scale)) + 1))
            tinte = gray[q] < 205
            return tinte.any() and (stift[q] > 0)[tinte].mean() > 0.6
        antwort["texte"] = [i for i, b in enumerate(fragen() if fragen else ()) if hand_(b)]
        antwort["stellen"] = [[round(float(v) / scale, 1) for v in (q[0], q[1], q[0] + q[2], q[1] + q[3])] for q in stuecke if max(q[2], q[3]) < 3.5 * ls and hand_([v / scale for v in (q[0], q[1], q[0] + q[2], q[1] + q[3])])]
    boxes += zeichen_
    try:
        gedruckt = _druck_am_text(boxes[:len(boxes) - len(zeichen_)], stueck_, stuecke, stift, kaesten_, gray, ls)
    except Exception as e:
        print("Druck am Text:", e, file=sys.stderr)
        gedruckt = np.zeros((h, w), bool)
    pad = 0.3 * ls

    # Gedruckte Pedallinien (aus _detect_pedals): je System Höhe und waagrechter Bereich
    pedal_lines = []  # je System: Stützpunkte (x, y) der Linie, nach x sortiert
    by_sys = {}
    for e in pedals:
        if e.get("sign"):
            continue
        by_sys.setdefault(e.get("system", -1), []).append((float(e["x"]) * scale, float(e["y"]) * scale))
    for pts in by_sys.values():
        pedal_lines.append(sorted(pts))

    def on_pedal_line(cx, cy):
        for pts in pedal_lines:
            if not (pts[0][0] - ls <= cx <= pts[-1][0] + 4 * ls):
                continue
            yl = float(np.interp(cx, [q[0] for q in pts], [q[1] for q in pts]))
            if abs(cy - yl) < 1.2 * ls:
                return True
        return False

    # Innerhalb der Notenlinien (je System ±1 ls): kleine Stücke dort sind Druck (Haltebögen, Taktstrich-Reste)
    staff_band = np.zeros((h, w), np.uint8)
    for ms in systems:
        for st in ms.staffs:
            n_l = len(st.grid[0].y)
            for g0 in range(0, n_l, 5):
                g1 = min(n_l - 1, g0 + 4)
                top = [to_input_image((float(gp.x), float(gp.y[g0]) - ls_pre)) for gp in st.grid]
                bot = [to_input_image((float(gp.x), float(gp.y[g1]) + ls_pre)) for gp in st.grid]
                poly = np.array([[px * scale, py * scale] for px, py in top] + [[px * scale, py * scale] for px, py in bot[::-1]], np.int32)
                cv2.fillPoly(staff_band, [poly], 255)
    staff_band = staff_band > 0
    # Rand des Suchbereichs (Seitenkanten, Nachbarseite)
    zone_cols = np.where(zone.any(axis=0))[0]
    zx0, zx1 = (int(zone_cols.min()), int(zone_cols.max())) if len(zone_cols) else (0, w - 1)

    # Abstand zum nächsten Notenkopf (für die Bogen-Erkennung)
    head_dist = cv2.distanceTransform((~heads).astype(np.uint8) * 255, cv2.DIST_L2, 3) if heads.any() else np.full((h, w), 1e9, np.float32)

    def printed_arc(sel, x, y, cw, ch, area):
        """Gedruckter Bogen/Haltebogen: dünne, saubere Kurve (Parabel), beide Enden an Notenköpfen."""
        # auch Bogenstücke, die die Notenlinien zerschnitten haben (kürzer, steiler)
        # dünn – außer bei kurzen Bögen (Fermaten sind eine dickere Sichel)
        if cw < 0.9 * ls or ch > 1.1 * cw or (area > 0.55 * ls * max(cw, ch) and cw > 3.5 * ls):
            return False
        cols = np.where(sel.any(axis=0))[0]
        if len(cols) < 0.8 * cw:
            return False
        ys = np.array([np.mean(np.where(sel[:, c])[0]) for c in cols], np.float64)
        xs = cols.astype(np.float64)
        coef = np.polyfit(xs, ys, 2)
        resid = float(np.sqrt(np.mean((np.polyval(coef, xs) - ys) ** 2)))
        if resid > 0.25 * ls:
            return False
        if area > 0.55 * ls * max(cw, ch):
            # dicke, kurze Sichel nur, wenn symmetrisch wie eine Fermate (Scheitel mittig, Enden gleich hoch)
            vx = -coef[1] / (2 * coef[0]) if abs(coef[0]) > 1e-9 else -1e9
            if abs(vx - (xs[0] + xs[-1]) / 2) > 0.2 * cw or abs(ys[0] - ys[-1]) > 0.35 * ls:
                return False
        ends = [(int(x + cols[0]), int(y + ys[0])), (int(x + cols[-1]), int(y + ys[-1]))]
        # mindestens ein Ende an einem Notenkopf (hohle Köpfe kennt die Segmentierung nicht immer)
        if any(head_dist[min(h - 1, ey), min(w - 1, ex)] < 3.0 * ls for ex, ey in ends):
            return True
        # von Notenlinien zerschnittenes Bogenstück: im System und so dunkel wie gedruckte Linien
        # (auch Fermaten knapp über/unter dem System)
        inside = float(system_near[y:y + ch, x:x + cw][sel].mean()) > 0.6
        dark = float(np.percentile(gray[y:y + ch, x:x + cw][sel], 10))
        return inside and dark <= thin_dark + 10

    # Fläche der Systeme (oberste bis unterste Linie, ±1 ls)
    system_area = np.zeros((h, w), np.uint8)
    for ms in systems:
        for st in ms.staffs:
            top = [to_input_image((float(gp.x), float(gp.y[0]) - ls_pre)) for gp in st.grid]
            bot = [to_input_image((float(gp.x), float(gp.y[-1]) + ls_pre)) for gp in st.grid]
            poly = np.array([[px * scale, py * scale] for px, py in top] + [[px * scale, py * scale] for px, py in bot[::-1]], np.int32)
            cv2.fillPoly(system_area, [poly], 255)
    system_near = cv2.dilate(system_area, cv2.getStructuringElement(cv2.MORPH_RECT, (3, int(6 * ls) | 1))) > 0
    system_area = system_area > 0

    # Pedalband unter jedem Klaviersystem: dünne Striche dort sind gedrucktes Pedal, Gabeln, Klammern
    pedal_band = np.zeros((h, w), np.uint8)
    for ms in systems:
        st = max(ms.staffs, key=lambda q: q.max_y)
        top = [to_input_image((float(gp.x), float(gp.y[-1]) + 0.6 * ls_pre)) for gp in st.grid]
        bot = [to_input_image((float(gp.x), float(gp.y[-1]) + 6.5 * ls_pre)) for gp in st.grid]
        poly = np.array([[px * scale, py * scale] for px, py in top] + [[px * scale, py * scale] for px, py in bot[::-1]], np.int32)
        cv2.fillPoly(pedal_band, [poly], 255)
    pedal_band = pedal_band > 0

    # erkannte Gabeln (aus _detect_hairpins)
    hairpin_boxes = [(float(e["x0"]) * scale, float(e["x1"]) * scale, float(e["y"]) * scale) for e in hairpins]

    # Notenspalten: über und unter Notenköpfen stehen gedruckte Fingersätze (kleine Ziffern)
    head_cols = cv2.dilate(heads.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_RECT, (int(2.6 * ls) | 1, int(12 * ls) | 1))) > 0

    # Nähe der Notenköpfe: kleine Stücke dort sind Haltebögen, Artikulationen, Fingersätze
    near_heads = cv2.dilate(heads.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(3.6 * ls) | 1,) * 2)) > 0

    # auf textreichen Blättern gibt es über 2000 Rahmen und ebenso viele Stücke: gebündelt rechnen
    rahmen_ = np.array(boxes, np.float64).reshape(-1, 4)

    def in_print(x, y, cw, ch):
        # Anteil des Stücks, den gelesener Druck (alle Rahmen zusammen) abdeckt
        area = max(1.0, float(cw * ch))
        ow = np.minimum(x + cw, rahmen_[:, 2] + pad) - np.maximum(x, rahmen_[:, 0] - pad)
        oh = np.minimum(y + ch, rahmen_[:, 3] + pad) - np.maximum(y, rahmen_[:, 1] - pad)
        nah = (ow > 0) & (oh > 0)
        return float((ow[nah] * oh[nah]).sum()) >= 0.4 * area

    def in_print_px(sel, x, y):
        # Anteil der Pixel (nicht des Rahmens), die in gelesenem Druck liegen – ein Bleistiftbogen dicht neben einem
        # Akkordbuchstaben ist kein Druck
        hh, ww = sel.shape
        cover = np.zeros_like(sel)
        nah = (rahmen_[:, 0] < x + ww) & (rahmen_[:, 2] > x) & (rahmen_[:, 1] < y + hh) & (rahmen_[:, 3] > y)
        for l, t, r, b in rahmen_[nah]:
            x0_, y0_ = int(max(0, l - x)), int(max(0, t - y))
            x1_, y1_ = int(min(ww, r - x)), int(min(hh, b - y))
            if x1_ > x0_ and y1_ > y0_:
                cover[y0_:y1_, x0_:x1_] = True
        return float((cover & sel).sum()) >= 0.6 * float(sel.sum())

    staff_near = cv2.dilate(staff_px.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(1.0 * ls) | 1,) * 2)) > 0
    # oberste Notenlinie je System im Bild (für die Akkordzeile)
    top_lines = []
    for ms in systems:
        st0 = min(ms.staffs, key=lambda q: q.min_y)
        top_lines.append(sorted((to_input_image((float(gp.x), float(gp.y[0])))[0] * scale, to_input_image((float(gp.x), float(gp.y[0])))[1] * scale) for gp in st0.grid))

    top_lines = [tuple(np.array(q_, np.float64).reshape(-1, 2).T) for q_ in top_lines]

    def top_line_at(si_, xx):
        return float(np.interp(xx, *top_lines[si_]))

    stage("Vorbereitung der Stücke")
    n_print = 0
    dbg_glyph = {}
    for i in range(1, n):
        x, y, cw, ch, area = stats[i]
        if area < min_area:
            # winzige Stücke nur als Teil einer Einkreisung oder großen Bleistiftform
            if float(ring_px[y:y + ch, x:x + cw][lab[y:y + ch, x:x + cw] == i].mean()) > 0.5:
                pass
            elif not is_light[i]:
                continue
            else:
                sl0 = slab[y:y + ch, x:x + cw][lab[y:y + ch, x:x + cw] == i]
                sl0 = sl0[sl0 > 0]
                if len(sl0) == 0 or not big_struct[int(np.bincount(sl0).argmax())]:
                    continue
        sel = lab[y:y + ch, x:x + cw] == i
        g = gray[y:y + ch, x:x + cw][sel]
        s_ = sat[y:y + ch, x:x + cw][sel]
        dark = float(np.percentile(g, 10))
        colored = float(np.median(s_)) > 60
        rel = (dark - ink_dark) / max(1.0, 255 - ink_dark)  # 0 = so schwarz wie Druck, 1 = papierweiß
        # Form: Reste von Taktstrichen/Hälsen (schmal und hoch) und gedruckte Linien (Pedal, Gabeln,
        # Klammern: lang, flach, dünn) sind kein Bleistift
        sliver = cw < 0.45 * ls and ch > 1.5 * ls
        flat_line = ((ch < 0.7 * ls and cw > 1.6 * ls) or (ch < 1.8 * ls and cw > 5 * ls)  # Bogenstücke, Pedallinien mit Zacken
                     or (cw > 5 * ls and area < 0.4 * ls * cw)  # lange dünne Bögen
                     or (cw > 8 * ls and ch < 2.5 * ls and area < 0.6 * ls * cw))  # lange Linien mit Zacken
        on_pedal = on_pedal_line(x + cw / 2, y + ch / 2)
        at_heads = max(cw, ch) < 4 * ls and float(near_heads[y:y + ch, x:x + cw][sel].mean()) > 0.8
        finger_digit = (max(cw, ch) <= 1.25 * ls and ch >= 0.4 * ls and not colored
                        and float(head_cols[y:y + ch, x:x + cw][sel].mean()) > 0.8)
        in_staff = max(cw, ch) < 3 * ls and float(staff_band[y:y + ch, x:x + cw][sel].mean()) > 0.7
        at_edge = ch > 2 * ls and (x <= zx0 + 0.6 * ls or x + cw >= zx1 - 0.6 * ls)
        # Pedal-Band: dort steht gedrucktes Pedal (Linien, Zacken, Haken) – alles Kleinere ist Druck,
        # große Bleistiftkreise bleiben
        in_pedal_band = (float(pedal_band[y:y + ch, x:x + cw][sel].mean()) > 0.7 and max(cw, ch) < 3 * ls) or             (cw >= 1.3 * ch and float(pedal_band[y:y + ch, x:x + cw][sel].mean()) > 0.7 and area < 0.5 * ls * max(cw, ch))
        in_hairpin = any(hx0 - ls <= x + cw / 2 <= hx1 + ls and abs(y + ch / 2 - hy) < 1.5 * ls for hx0, hx1, hy in hairpin_boxes)
        # gefüllte Flächen (Abzeichen, Titelbalken, Druckgrafik): Bleistift ist ein Strich, keine Fläche
        thick = False
        if max(cw, ch) > 1.0 * ls and area > 0.45 * cw * ch:
            dt = cv2.distanceTransform(sel.astype(np.uint8), cv2.DIST_L2, 3)
            thick = float(dt.max()) > 0.45 * ls
        # dunkle Einzelzeichen, die wie gedruckte Schrift aussehen (Akkordbuchstaben, Ziffern, die die
        # Texterkennung nicht gelesen hat): Vergleich mit Druckschrift-Vorlagen
        glyph = False
        if not colored and rel < 0.45 and 0.6 * ls <= ch <= 2.6 * ls and cw <= 3.0 * ls:
            try:
                import vomblatt_digits
                m_ = cv2.dilate(sel.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
                ink_ = np.clip((255.0 - gray[y:y + ch, x:x + cw].astype(np.float32)) / max(1.0, 255.0 - ink_dark) * 255.0, 0, 255)
                ink_[~m_] = 0
                gs, glab = vomblatt_digits.best_glyph(ink_.astype(np.uint8))
                # auch mit dem vollen Bildausschnitt (die Druck-Segmentierung schneidet Buchstaben gern an)
                pg = max(2, int(0.25 * ls))
                ya, yb, xa, xb = max(0, y - pg), min(h, y + ch + pg), max(0, x - pg), min(w, x + cw + pg)
                full = np.clip((255.0 - gray[ya:yb, xa:xb].astype(np.float32)) / max(1.0, 255.0 - ink_dark) * 255.0, 0, 255)
                full[full < 60] = 0
                gs2, _ = vomblatt_digits.best_glyph(full.astype(np.uint8))
                gs = max(gs, gs2)
                # in der Akkordzeile über einem System (1,5–7 Linienabstände über der obersten Linie) steht Druck:
                # dort genügt eine etwas geringere Schriftähnlichkeit
                in_chord_band = any(1.5 * ls <= top_line_at(sy_, x + cw / 2) - (y + ch / 2) <= 7 * ls for sy_ in range(len(systems)))
                glyph = gs >= (0.8 if in_chord_band else 0.9)
                dbg_glyph[i] = gs
            except Exception as e:
                print("Druckzeichen:", e, file=sys.stderr)
        why = ""
        # heller Teil einer großen Bleistiftform?
        in_big = False
        if is_light[i]:
            sl_ = slab[y:y + ch, x:x + cw][sel]
            sl_ = sl_[sl_ > 0]
            in_big = len(sl_) > 0 and bool(big_struct[int(np.bincount(sl_).argmax())])
        # heller, waagrechter Saum an einer gedruckten Linie (Notenlinie, Pedallinie): unscharfer Druckrand
        fringe = bool(is_light[i]) and cw >= 3 * ch and ch <= 0.35 * ls and (
            float(staff_near[y:y + ch, x:x + cw][sel].mean()) > 0.7 or on_pedal_line(x + cw / 2, y + ch / 2))
        in_ring = float(ring_px[y:y + ch, x:x + cw][sel].mean()) > 0.5
        if float(marker[y:y + ch, x:x + cw][sel].mean()) > 0.6:
            ok = False
            why = "mk"
        elif colored and in_print_px(sel, x, y):
            # gelesener Druck bleibt Druck, auch wenn er farbig wirkt (mit Textmarker übermalter Akkordbuchstabe)
            ok = False
            why = "pr"
        elif colored:
            ok = True
        elif in_ring and not (glyph or thick or at_edge or in_print_px(sel, x, y)):
            ok = True
            why = "ring"
        elif fringe:
            ok = False
            why = "fr"
        elif in_big and not (glyph or thick or at_edge or in_print_px(sel, x, y)):
            ok = True
            why = "big"
        elif is_light[i] and dark > 226:
            ok = False  # blasses Einzelstück ohne kräftige Stelle: Durchscheinen der Rückseite, Schatten
            why = "gh"
        elif area < 0.25 * ls * ls and not in_ring:
            ok = False  # graue Krümel
            why = "kr"
        elif sliver or flat_line or on_pedal or in_pedal_band or in_hairpin or finger_digit or at_heads or in_staff or at_edge or thick or glyph or in_print(x, y, cw, ch)                 or printed_arc(sel, x, y, cw, ch, area):
            ok = False
            why = "".join(k for k, v in (("sl", sliver), ("fl", flat_line), ("op", on_pedal), ("pb", in_pedal_band), ("hp", in_hairpin),
                                         ("fd", finger_digit), ("ah", at_heads), ("is", in_staff), ("ae", at_edge), ("th", thick), ("gl", glyph)) if v)
            if not why:
                why = "pr" if in_print(x, y, cw, ch) else "arc"
        elif rel >= 0.45:
            ok = True  # hell: Bleistift
        else:
            # dunkler Bleistift (fest aufgedrückt): nur als größere Schrift/Zeichnung, nicht tiefschwarz
            ok = rel >= 0.12 and ch >= 1.2 * ls and cw >= 0.4 * ls
        keep[i] = ok
        comp_dark[i] = dark
        whys[i] = why
        if not colored and in_print(x, y, cw, ch):
            n_print += 1
        if os.environ.get("VOMBLATT_DEBUG_IMG") and area >= 4 * min_area:
            dbg_items.append((x, y, cw, ch, dark, float(np.median(s_)), bool(ok), int(area), (why if not ok or why else ("" if rel >= 0.45 else "dk")) + (" g%.2f" % dbg_glyph[i] if i in dbg_glyph else "")))
    # Anwachsen: Bruchstücke, die nur wegen ihrer Lage/Form verworfen wurden (klein im System, an Köpfen, schmal,
    # bogenförmig), aber direkt an einer behaltenen Notiz anschließen und genauso dunkel sind, gehören zu ihr
    # (Teile eines Bleistiftkreises zwischen Notenlinien). Was als Druck erkannt ist, wächst nie an.
    # Was eindeutig als Druck erkannt ist, wächst nie an: erkannte Pedallinie, Gabel, Seitenrand, Fläche,
    # Druckschrift, gelesener Text, Druckrand einer Linie. Alles andere (Stücke zwischen Notenlinien, an Köpfen,
    # im Pedalband, flache Kreisböden, Krümel) gehört zur Zeichnung, an der es hängt – bis nichts mehr dazukommt.
    printed_codes = ("op", "hp", "ae", "th", "gl", "pr", "fr", "fd", "mk")

    def growable_(j):
        # lange gerade Stücke (Kastenränder, Seitenkanten, Linien) wachsen nie an
        if max(stats[j][2], stats[j][3]) > 4 * ls and ("fl" in whys[j] or "sl" in whys[j] or stats[j][4] < 0.5 * ls * max(stats[j][2], stats[j][3])):
            return False
        return not any(c in whys[j] for c in printed_codes)

    stage("Stücke")
    for _ in range(40 if keep.any() else 0):
        kept_mask = keep[lab] & (lab > 0)
        # bis ~0,6 Linienabstände: so weit unterbricht eine Notenlinie samt Rand einen Strich
        near_kept = cv2.dilate(kept_mask.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (max(3, int(1.2 * ls)) | 1,) * 2)) > 0
        touched = np.unique(lab[near_kept & ~kept_mask & (lab > 0)])
        grew = 0
        for j in touched:
            if keep[j] or not growable_(j):
                continue
            x, y, cw, ch, area = stats[j]
            selj = lab[y:y + ch, x:x + cw] == j
            # Nachbar-Notiz mit ähnlicher Schwärze?
            pr = max(2, int(0.6 * ls))
            yy0, xx0 = max(0, y - pr), max(0, x - pr)
            yy1, xx1 = min(h, y + ch + pr), min(w, x + cw + pr)
            selp = np.zeros((yy1 - yy0, xx1 - xx0), np.uint8)
            selp[y - yy0:y - yy0 + ch, x - xx0:x - xx0 + cw] = selj
            ring = cv2.dilate(selp, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * pr + 1, 2 * pr + 1))) > 0
            neigh = lab[yy0:yy1, xx0:xx1][ring & (selp == 0)]
            neigh = [int(v) for v in np.unique(neigh) if v > 0 and keep[v]]
            # Schwärze eines Bleistiftstrichs schwankt; an einer großen hellen Form darf ein Stück deutlich dunkler sein
            if neigh and min(abs(comp_dark[v] - comp_dark[j]) - (25 if is_light[v] and whys[v] == "big" else 0) for v in neigh) <= 25:
                keep[j] = True
                grew += 1
        if not grew:
            break
    mask = keep[lab] | (stift > 0)
    print(f"Notizen: {len(boxes)} Druck-Rahmen, {n_print} Stücke darin verworfen, {int(keep.sum())} behalten, {pencil_in_seg} helle Pixel aus der Druck-Segmentierung zurückgeholt", file=sys.stderr)
    if boxes:
        print("  erste Rahmen:", [tuple(int(v) for v in bx) for bx in boxes[:5]], "Bild", (w, h), file=sys.stderr)
    if _debug():
        print(f"  Notizen: Schwärze Druck {ink_dark:.0f}, Grenze {pencil_limit:.0f}, {int(keep.sum())} Stücke behalten", file=sys.stderr)

    if os.environ.get("VOMBLATT_DEBUG_IMG"):
        d = norm.copy()
        d[(printed > 0) & (zone > 0)] = (d[(printed > 0) & (zone > 0)] * 0.5 + np.array([255, 200, 0]) * 0.5).astype(np.uint8)
        for l, t, r, b in boxes:
            cv2.rectangle(d, (int(l), int(t)), (int(r), int(b)), (200, 0, 200), 1)
        for x, y, cw, ch, dark, sm, kp, area, why in dbg_items:
            col = (0, 160, 0) if kp else (0, 0, 220)
            cv2.rectangle(d, (int(x), int(y)), (int(x + cw), int(y + ch)), col, 1)
            cv2.putText(d, f"{dark:.0f} {why}", (int(x), int(y) - 2), cv2.FONT_HERSHEY_SIMPLEX, 0.35, col, 1)
        cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "notes_dbg.png"), d)

    stage("Anwachsen")
    clean = (norm * shade[..., None]).astype(np.uint8) if return_clean else None
    if not mask.any() and not os.environ.get("VOMBLATT_DEBUG_IMG"):
        # nichts behalten: keine Zeichnung, die zu vervollständigen wäre – leere Ebene
        rgba = np.zeros((h, w, 4), np.uint8)
        stage("Ergebnis")
        return (rgba, scale, clean) if return_clean else (rgba, scale)
    gray_n = gray.astype(np.float32)
    norm_n = norm.astype(np.float32)
    # Zeichnung vollständig: von jeder erkannten Zeichnung aus der Linie entlang alles mitnehmen, was ein Strich ist
    # (Linienfilter), auch wenn er blass ist. Abgezogen wird nur, was als Druck erkannt ist: Notenzeichen der
    # Segmentierung, Pedallinien und -zacken, Gabeln, gelesener Text.
    try:
        g32 = gray.astype(np.float32)
        ridge = np.zeros_like(g32)
        for sg_r in (1.2, 2.0):
            b_ = cv2.GaussianBlur(g32, (0, 0), sg_r)
            xx_ = cv2.Sobel(b_, cv2.CV_32F, 2, 0, ksize=3); yy_ = cv2.Sobel(b_, cv2.CV_32F, 0, 2, ksize=3)
            xy_ = cv2.Sobel(b_, cv2.CV_32F, 1, 1, ksize=3)
            ridge = np.maximum(ridge, ((xx_ + yy_) + np.sqrt((xx_ - yy_) ** 2 + 4 * xy_ * xy_)) / 2 * sg_r * sg_r)
        ridge_thr = max(8.0, 6.0 * float(np.median(ridge[zone > 0])))
        # Notenlinien: nur die tatsächlichen dünnen, waagrechten Linienpixel – die Linien-Ebene der Erkennung ist breiter
        # und deckt die Zwischenräume mit ab, in denen die Zeichnung weiterläuft
        dark_line = ((gray < 236) & staff_px).astype(np.uint8)
        thin_lines = cv2.morphologyEx(dark_line, cv2.MORPH_OPEN, np.ones((1, max(3, int(1.0 * ls))), np.uint8)) > 0
        known = thin_lines | heads
        # Hälse und Taktstriche bleiben NICHT ausgespart: im Original-Layout liegen sie im Notenbild an derselben
        # Stelle, ein Bleistiftstrich daran entlang (Kreis am Taktstrich) kommt ganz mit
        for layer_ in (pred.clefs_keys, pred.symbols):
            known |= to_img(layer_) > 0
        known = cv2.dilate(known.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
        # erkannte Pedallinien samt Zacken
        for pts in pedal_lines:
            xs_ = np.array([q[0] for q in pts]); ys_ = np.array([q[1] for q in pts])
            x0p, x1p = int(max(0, xs_.min() - ls)), int(min(w, xs_.max() + 4 * ls))
            cols_ = np.arange(x0p, x1p)
            yl_ = np.interp(cols_, xs_, ys_)
            for cxp, ylp in zip(cols_, yl_):
                known[int(max(0, ylp - 0.6 * ls)):int(min(h, ylp + 0.6 * ls)), cxp] = True
            for qx, qy in pts:  # Zacken und Haken ragen bis ~1,3 ls über die Linie
                known[int(max(0, qy - 1.0 * ls)):int(min(h, qy + 0.4 * ls)), int(max(0, qx - 0.6 * ls)):int(min(w, qx + 0.6 * ls))] = True
        for hx0, hx1, hy in hairpin_boxes:
            known[int(max(0, hy - 1.5 * ls)):int(min(h, hy + 1.5 * ls)), int(max(0, hx0)):int(min(w, hx1))] = True
        known |= kaesten_ | gedruckt
        mask &= ~(kaesten_ | gedruckt)
        gedruckt_ = [tuple(v * scale for v in b) for b in text_rows()] if text_rows else []
        for l_, t_, r_, b_b in boxes + [b for b in gedruckt_ if (stift[int(max(0, b[1])):int(max(0, b[3])) + 1, int(max(0, b[0])):int(max(0, b[2])) + 1] > 0).mean() < 0.1]:
            known[int(max(0, t_ - 1)):int(min(h, b_b + 1)), int(max(0, l_ - 1)):int(min(w, r_ + 1))] = True
        # nur Bleistift-Grau: Gedrucktes (Hälse, Taktstriche, Buchstaben, Pedalzacken) ist schwärzer und wird nie
        # Teil einer Zeichnung – so läuft das Wachsen auch nicht über Hälse von Note zu Note
        gsm_ = cv2.GaussianBlur(gray, (0, 0), 1.0)
        # Gedrucktes laut Erkennung (Linien, Köpfe, Hälse, Taktstriche, Zeichen) samt Saum: dort wächst nichts – auch
        # fest aufgedrückter Bleistift ist so dunkel wie Druck, unterscheidet sich aber durch seine Lage
        # Hälse/Taktstriche laut Erkennung – aber nur echte: am Notenkopf oder an einem erkannten Taktstrich.
        # Senkrechte Bleistiftstriche (Seiten eines Kreises) hält die Erkennung sonst auch für Hälse.
        stems_all = (to_img(pred.stems_rest) > 0).astype(np.uint8)
        sn_, slab_ = cv2.connectedComponents(stems_all, connectivity=8)
        anchor_ = cv2.dilate(heads.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(1.0 * ls) | 1,) * 2)) > 0
        # Taktstriche: nur ihre eigene Spalte UND ihre eigene Höhe (vorher die ganze Bildhöhe – ein Taktstrich in einer
        # anderen Zeile an derselben Stelle machte einen Bleistiftbogen zum „Taktstrich“, Harmony T. 16)
        bar_cols = np.zeros((h, w), bool)
        for bl in _true_bars(multi_staffs):
            bcx, bcy = float(bl.center[0]), float(bl.center[1])
            bhh = max(float(bl.size[0]), float(bl.size[1])) / 2
            bxi = int(round(to_input_image((bcx, bcy))[0] * scale))
            byt = int(round(to_input_image((bcx, bcy - bhh))[1] * scale - 0.5 * ls))
            byb = int(round(to_input_image((bcx, bcy + bhh))[1] * scale + 0.5 * ls))
            bar_cols[max(0, byt):min(h, byb + 1), max(0, bxi - int(0.25 * ls)):min(w, bxi + int(0.25 * ls) + 1)] = True
        # Hälse: das ganze Stück am Kopf – aber nur, wenn es wie ein Hals am Kopf sitzt: rechts am Kopf nach oben oder
        # links am Kopf nach unten (Notensatzregel). Ein Bleistiftbogen, der links an einem Kopf vorbei nach oben durchs
        # System läuft (Harmony T. 4, 16), ist sonst „Hals“ und wird aus der Zeichnung geschnitten.
        real_ = np.zeros(sn_, bool)
        try:
            _, _, sst2_, scen_ = cv2.connectedComponentsWithStats(stems_all, connectivity=8)
            hn_, hlab_, _, hcen_ = cv2.connectedComponentsWithStats(heads.astype(np.uint8), connectivity=8)
            hlab_d = cv2.dilate(hlab_.astype(np.float32), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(1.0 * ls) | 1,) * 2))
            for k_ in np.unique(slab_[anchor_]):
                if k_ == 0:
                    continue
                bx_, by_, bw_, bh_ = sst2_[k_][:4]
                selk = slab_[by_:by_ + bh_, bx_:bx_ + bw_] == k_
                hs_ = np.unique(hlab_d[by_:by_ + bh_, bx_:bx_ + bw_][selk]).astype(int)
                cx_, cy_ = scen_[k_]
                for hk in hs_:
                    if hk <= 0 or hk >= hn_:
                        continue
                    hx_, hy_ = hcen_[hk]
                    if (cx_ > hx_ and cy_ < hy_ - 0.3 * ls) or (cx_ < hx_ and cy_ > hy_ + 0.3 * ls):
                        real_[k_] = True
                        break
        except Exception as e:
            print("Hälse prüfen:", e, file=sys.stderr)
            real_[np.unique(slab_[anchor_])] = True
        real_[0] = False
        # Von Notenlinien zerteilte Hälse: schmale Stücke in derselben Flucht über/unter einem erkannten Hals gehören dazu
        try:
            ext_ = cv2.dilate(real_[slab_].astype(np.uint8), np.ones((int(3 * ls) | 1, 1), np.uint8)) > 0
            for k_ in np.unique(slab_[ext_ & (stems_all > 0)]):
                if k_ > 0 and not real_[k_] and sst2_[k_][2] <= 0.4 * ls:
                    real_[k_] = True
        except Exception as e:
            print("Halsstücke:", e, file=sys.stderr)
        # Taktstriche: nur ihre eigene Spalte (ein Bleistiftstrich, der den Taktstrich berührt, bleibt Zeichnung)
        stems_true = real_[slab_] | ((stems_all > 0) & bar_cols)
        blobs_ = heads | (to_img(pred.clefs_keys) > 0) | (to_img(pred.symbols) > 0) | stems_true
        if os.environ.get("VOMBLATT_DEBUG_IMG"):
            ds_ = np.dstack([gray] * 3).copy()
            ds_[stems_all > 0] = (0, 160, 255); ds_[stems_true] = (0, 0, 220); ds_[heads] = (200, 120, 0)
            ds_[to_img(pred.symbols) > 0] = (200, 0, 200)
            cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "stems_dbg.png"), ds_)
        thin_ = staff_px
        pd_ = (cv2.dilate(blobs_.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * max(2, int(0.3 * ls)) + 1,) * 2)) > 0) |               (cv2.dilate(thin_.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * max(1, int(0.15 * ls)) + 1,) * 2)) > 0)
        # ein Kreis um die letzten Noten ragt über das Zeilenende hinaus
        weit_ = cv2.dilate(zone, np.ones((1, 2 * int(3 * ls) + 1), np.uint8))
        # tiefschwarzer Druck (Zacken, Buchstaben, Balken) ist nie Bleistift
        line_ = (ridge > ridge_thr) & (gray < 250) & ~known & (weit_ > 0) & (sat <= 70) & ~pd_ & (gsm_ >= ink_dark + 0.25 * (255 - ink_dark))
        # lange waagrechte Linien (Pedallinien, Kastenränder) und graue Flächen (Abzeichen) sind Druck
        hl_ = cv2.morphologyEx(line_.astype(np.uint8), cv2.MORPH_OPEN, np.ones((1, max(3, int(2.5 * ls))), np.uint8))
        line_ &= ~(cv2.dilate(hl_, np.ones((3, 3), np.uint8)) > 0)
        try:
            line_ &= ~fill_reg
        except NameError:
            pass
        line_ &= ~marker
        if os.environ.get("VOMBLATT_PROBE"):
            for pp_ in os.environ["VOMBLATT_PROBE"].split(";"):
                px_, py_ = (int(v) for v in pp_.split(","))
                win = (slice(py_ - 5, py_ + 6), slice(px_ - 5, px_ + 6))
                rm = ridge[win] > ridge_thr
                print("PROBE", pp_, "ridge>thr", int(rm.sum()), "gray", int(gray[win].min()), "known", int((known[win] & rm).sum()), "pd", int((pd_[win] & rm).sum()), "dark", int(((gsm_ < ink_dark + 0.25 * (255 - ink_dark))[win] & rm).sum()), "line", int(line_[win].sum()), "mask", int(mask[win].sum()), file=sys.stderr)
        if os.environ.get("VOMBLATT_DEBUG_IMG"):
            dv_ = np.dstack([gray] * 3).copy()
            dv_[known] = (dv_[known] * 0.5 + np.array([255, 200, 0]) * 0.5).astype(np.uint8)
            dv_[line_] = (0, 0, 255); dv_[mask] = (0, 170, 0)
            cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "grow_dbg.png"), dv_)
        lk = max(2, int(round(1.1 * ls)))  # springt über Notenlinien, Hälse und blasse Stellen des Strichs
        kern_ = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * lk + 1, 2 * lk + 1))
        # Ausgangspunkte nur Zeichnungen, die selbst schon ein Strich sind (≥ 1,5 ls) und grau (Bleistift): Punkte,
        # Krümel und Farbflecken bleiben Notiz, ziehen aber nichts nach – sonst sammelt ein Fleck am Rand blassen,
        # unscharfen Druck in der Nähe ein (Balken, Hälse, Pausen; Bohemian-Foto T. 8). Ein Farbfleck fände ohnehin
        # nur graue Pixel, also keinen Strich seiner Farbe.
        cur = np.zeros_like(mask)
        mn_, mlab_, mst_, _ = cv2.connectedComponentsWithStats(cv2.dilate(mask.astype(np.uint8), np.ones((3, 3), np.uint8)), connectivity=8)
        for k_ in range(1, mn_):
            bx_, by_, bw_, bh_ = mst_[k_][:4]
            if max(bw_, bh_) < 1.5 * ls:
                continue
            selk = (mlab_[by_:by_ + bh_, bx_:bx_ + bw_] == k_) & mask[by_:by_ + bh_, bx_:bx_ + bw_]
            if float(np.median(sat[by_:by_ + bh_, bx_:bx_ + bw_][selk])) > 60:
                continue
            cur[by_:by_ + bh_, bx_:bx_ + bw_] |= selk
        for _ in range(80):
            nxt = (cv2.dilate(cur.astype(np.uint8), kern_) > 0) & line_ & ~cur
            if not nxt.any():
                break
            cur |= nxt
        grown = cur & ~mask
        if os.environ.get("VOMBLATT_DEBUG_IMG"):
            dv_ = np.dstack([gray] * 3).copy()
            dv_[line_] = (0, 0, 255); dv_[grown] = (255, 0, 255); dv_[mask] = (0, 170, 0)
            cv2.imwrite(os.path.join(os.environ["VOMBLATT_DEBUG_IMG"], "grow2_dbg.png"), dv_)
        mask = mask | grown
        # Keine Aussparungen um Gedrucktes: wo die Zeichnung über Notenlinien, Hälse, Köpfe läuft, das Foto dort
        # unverändert mitnehmen (die Überschneidung gehört zur Zeichnung)
        kc_ = int(1.2 * ls) | 1
        closed_ = cv2.morphologyEx(mask.astype(np.uint8), cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kc_, kc_))) > 0
        over_ = closed_ & ~mask & ((printed > 0) | known) & (gray < 250)
        # Pausen und andere Zeichen, die der Strich nur berührt, gehören nicht dazu: dort nur die schmale Kreuzung selbst
        ks_ = int(0.6 * ls) | 1
        eng_ = cv2.morphologyEx(mask.astype(np.uint8), cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (ks_, ks_))) > 0
        zeichen_px = cv2.dilate(to_img(pred.symbols) | to_img(pred.clefs_keys), np.ones((3, 3), np.uint8)) > 0
        over_ &= ~(zeichen_px | kaesten_ | gedruckt) | eng_
        mask = mask | over_
        # Stellen dicht an Taktstrichen und Hälsen, wo der Strich daneben weiterläuft: zwischen zwei Enden derselben
        # Zeichnung (bis ~1,6 ls) das Foto dort übernehmen, wo es einen Strich zeigt
        kb_ = int(1.6 * ls) | 1
        closed2 = cv2.morphologyEx(mask.astype(np.uint8), cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (kb_, kb_))) > 0
        mask = mask | (closed2 & ~mask & (ridge > ridge_thr) & (gray < 250) & ~known)
        # Gedrucktes selbst nicht mitzeichnen: druckdunkle Pixel von Notenlinien, Hälsen, Taktstrichen und Köpfen
        # (samt 1 px Rand) liegen im Original-Layout unter dem Gedruckten der App – als graue Kopie daneben störten sie
        # Notenlinien und Köpfe bleiben in der Zeichnung: im Original-Layout liegen sie genau unter denen der App, ein
        # Herausschneiden hinterließe nur Lücken im Strich. Hälse nicht (ihre Richtung/Länge kann im Notensatz abweichen).
        # Gideon 18.11.: Kreuzt eine Zeichnung Gedrucktes, bleibt der Strich stehen – nichts herausschneiden (sonst
        # Lücken und Krümel). Herausgenommen wird nur das gedruckte Pedal (die App zeichnet ihr eigenes).
        pdark = np.zeros((h, w), bool)
        # gedruckte Pedallinie samt Zacken (tiefschwarz im Pedalband): die App zeichnet ihr eigenes Pedal
        ped_band = np.zeros((h, w), bool)
        for pts in pedal_lines:
            xs_ = np.array([q[0] for q in pts]); ys_ = np.array([q[1] for q in pts])
            for cxp in range(int(max(0, xs_.min() - 2 * ls)), int(min(w, xs_.max() + 4 * ls))):
                ylp = float(np.interp(cxp, xs_, ys_))
                ped_band[int(max(0, ylp - 1.6 * ls)):int(min(h, ylp + 0.6 * ls)), cxp] = True
        pdark |= ped_band & (cv2.GaussianBlur(gray, (0, 0), 0.8) < print_thr)
        mask &= ~pdark | (stift > 0)
        print(f"Notizen: {int(grown.sum())} Pixel an Zeichnungen ergänzt (Linienfilter > {ridge_thr:.0f})", file=sys.stderr)
    except Exception as e:
        print("Notizen vervollständigen:", e, file=sys.stderr)

    # 4. Ergebnis: Farbe aus dem abgeglichenen Bild, Deckkraft aus der Dunkelheit
    # Deckkraft je Notiz an ihren dunkelsten Stellen ausrichten: auch zarter Bleistift wird gut lesbar
    ref = np.minimum(comp_dark[lab], 218.0)
    if stift.any():
        if stift_out is not None:
            stift_out.append(stift > 0)
        hell = np.full(int(stift.max()) + 1, 218.0, np.float32)
        o_ = np.argsort(stift, axis=None, kind="stable"); o_ = o_[np.searchsorted(stift.ravel()[o_], 1):]
        for teil in np.split(o_, np.flatnonzero(np.diff(stift.ravel()[o_])) + 1):
            if len(teil):
                hell[stift.ravel()[teil[0]]] = min(218.0, float(np.percentile(gray.ravel()[teil], 10)))
        ref = np.where(stift > 0, hell[stift], ref)
    alpha = np.clip((250.0 - gray_n) / np.maximum(250.0 - ref, 12.0), 0, 1) * 255
    alpha[~mask] = 0
    rgba = np.dstack([np.clip(norm_n, 8, 255).astype(np.uint8), alpha.astype(np.uint8)])
    rgba[alpha == 0, :3] = 0  # unsichtbare Pixel ohne Farbe – das PNG wird viel kleiner
    stage("Vervollständigen und Ergebnis")
    if return_clean:
        return rgba, scale, clean
    return rgba, scale


def _digit_candidates(st, orig_path):
    """
    Fingersatz-Ziffern suchen und lesen (vomblatt_digits), wenn möglich im Original in voller Auflösung. Liefert
    (Kandidaten, Vergrößerung gegenüber dem Arbeitsfoto) – noch ohne Abgleich mit dem gelesenen Text (vomblatt_digits.finish).
    """
    import cv2
    import numpy as np
    import vomblatt_digits

    pred = _last_predictions.get("p")
    if pred is None:
        return [], 1.0
    to_input_image = st["map"]
    systems = sorted(st["staffs"], key=lambda ms: ms.staffs[0].min_y)
    img = cv2.imread(st["image"], cv2.IMREAD_COLOR)
    if img is None:
        return [], 1.0
    factor = 1.0
    o = None
    if "original" in st:
        o = st.pop("original").holen()
    elif orig_path and os.path.exists(orig_path):
        o = cv2.imread(orig_path, cv2.IMREAD_COLOR)
    # nur, wenn das Original genauso ausgerichtet ist wie das Arbeitsfoto
    if o is not None and abs(o.shape[0] / o.shape[1] - img.shape[0] / img.shape[1]) < 0.01 and o.shape[1] > img.shape[1]:
        factor = o.shape[1] / img.shape[1]
        img = o
    del o
    ph, pw = pred.preprocessed.shape[:2]
    ax0, ay0 = to_input_image((0.0, 0.0))
    ax1, ay1 = to_input_image((float(pw), float(ph)))
    sx, sy = (ax1 - ax0) / pw, (ay1 - ay0) / ph
    M = [[sx * factor, 0, ax0 * factor], [0, sy * factor, ay0 * factor]]
    ls_pre = float(np.median([np.median(np.diff(p.y[:5])) for ms in systems for s_ in ms.staffs for p in s_.grid])) or 10.0
    ls = ls_pre * sy * factor
    boxes = []
    for ms in systems:
        pts = []
        for s_ in ms.staffs:
            pts.append(to_input_image((float(s_.min_x), float(s_.min_y))))
            pts.append(to_input_image((float(s_.max_x), float(s_.max_y))))
        boxes.append((min(p[0] for p in pts) * factor, min(p[1] for p in pts) * factor,
                      max(p[0] for p in pts) * factor, max(p[1] for p in pts) * factor))
    dbg = os.environ.get("VOMBLATT_DEBUG_IMG")
    print("Ziffern: Bild", img.shape, "Linienabstand %.1f" % ls, file=sys.stderr)
    pedals = st["pedals"].holen() if "pedals" in st else ()
    return vomblatt_digits.candidates(img, pred, M, boxes, ls, pedals, factor, dbg), factor


class _Nebenarbeit(threading.Thread):
    """
    Arbeit, die neben dem Notenlesen läuft. [holen] wartet darauf und liefert das Ergebnis – oder wirft, was schiefging.
    Etwas niedrigere Priorität: Das Notenlesen geht vor.
    """

    def __init__(self, fn):
        super().__init__(daemon=True)
        self.fn, self.wert, self.fehler, self.da = fn, None, None, threading.Event()
        self.start()

    def run(self):
        import vomblatt_netz

        vomblatt_netz.leise(vomblatt_netz.NEBENHER)
        try:
            self.wert = self.fn()
        except BaseException as e:
            self.fehler = e
        self.fn = None
        self.da.set()

    def holen(self):
        self.da.wait()   # nicht join(): Warten zwei Fäden zugleich, bricht Python 3.10 das gelegentlich mit einem AssertionError ab
        if self.fehler is not None:
            raise self.fehler
        return self.wert


def _pedale(multi_staffs, to_input_image, blatt, funde) -> list:
    """Pedallinien und Pedalzeichen einer Seite zusammen, je Zeile von links nach rechts"""
    import vomblatt_zeichen

    linien = _detect_pedals(multi_staffs, to_input_image, [z for z in funde if z["art"] in ("ped", "sost")])
    if blatt is None:
        return linien
    if all(len(r) < 2 for r in blatt.rows):   # Liederbuch ohne Klavier: ein „Ped.“ wäre ein Stück Liedtext
        funde = [z for z in funde if z["art"] not in ("ped", "stern", "sost")]
    if sum(z["art"] == "ped" for z in funde) >= 3:   # Seite mit ausgeschriebenen „Ped.“: einzelne Linien ohne „Ped.“ davor sind etwas anderes
        mit = {z["zeile"] for z in funde if z["art"] == "ped"}
        linien = [e for e in linien if e["type"] != "down" and e["system"] in mit]
    return sorted(linien + vomblatt_zeichen.pedale(blatt, funde), key=lambda e: (e["system"], e["x"]))


# Laufende Seite: image, staffs, map; Nebenarbeiten pedals, hairpins, original, kandidaten, notizen; digits; druck (Rahmen)
_notes_state = {}


def _nebenher(progress):
    """Pedal, Gabeln und Sprungzeichen brauchen nur die gefundenen Notenzeilen: Sie werden neben dem Notenlesen gesucht."""
    import json

    st = _notes_state

    def suchen(name, fn, art):
        found = []
        try:
            found = fn(st["staffs"], st["map"])
            print(f"{name}: {len(found)}", file=sys.stderr)
        except Exception as e:
            import traceback

            print(name + ":", e, traceback.format_exc() if _debug() else "", file=sys.stderr)
        try:
            getattr(progress, art)(json.dumps(found))
        except Exception as e:
            print(name + ":", e, file=sys.stderr)
        return found

    def zeichen():
        import vomblatt_zeichen

        blatt, funde = None, []
        try:
            blatt = _zeichenblatt(st["staffs"], st["map"])
            funde = vomblatt_zeichen.lesen(blatt)
            st["blatt"], st["funde"] = blatt, funde
            st["zeichen"] = vomblatt_zeichen.rahmen(blatt, funde)
        except Exception as e:
            print("Zeichen:", e, file=sys.stderr)
        found = suchen("Pedal", lambda a, b: _pedale(a, b, blatt, funde), "pedals")
        suchen("Sprungzeichen", lambda a, b: _detect_signs(a, b, blatt, funde) + _tempozeichen(blatt), "signs")
        return found

    st["pedals"] = _Nebenarbeit(zeichen)
    st["hairpins"] = _Nebenarbeit(lambda: suchen("Gabeln", _detect_hairpins, "hairpins"))


def _nachher(orig_path, with_notes):
    """
    Fingersatz-Ziffern und Notiz-Ebene, sobald die Noten gelesen sind – vorher nähmen sie ihnen nur Rechenzeit weg. Beide
    laufen nebeneinander; die Notiz-Ebene wartet auf halbem Weg auf den gelesenen Text ([find_digits]).
    """
    st = _notes_state
    if with_notes is not None:
        st["kandidaten"] = _Nebenarbeit(lambda: _digit_candidates(st, orig_path))
    if with_notes:
        st["notizen"] = _Nebenarbeit(lambda: _notes_layer(st))


def _notes_layer(st):
    """Die Notiz-Ebene der laufenden Seite (siehe [_extract_notes])."""
    import vomblatt_netz

    def druck():
        while not st["druck_da"].wait(0.1):
            vomblatt_netz.melden()
        return st["druck"]

    return _extract_notes(st["image"], st["staffs"], st["map"], druck, st["pedals"].holen, st["hairpins"].holen, return_clean=True, signs=lambda: st.get("zeichen", ()),
                          text_rows=lambda: st.get("zeilen", ()), stift_out=st.setdefault("stift", []), fragen=lambda: st.get("fragen", ()),
                          antwort=st.setdefault("hand", {}))


def find_digits(image_path: str, boxes_json: str, orig_path: str = "") -> str:
    """
    Fingersatz-Ziffern der laufenden Seite als JSON (siehe vomblatt_digits.finish). [boxes_json]: Rahmen gedruckten Texts
    aus der Texterkennung der App; damit kann auch die Notiz-Ebene weiterrechnen.
    """
    import json
    import vomblatt_digits

    st = _notes_state
    if st.get("image") != image_path:
        return "[]"
    boxes = [tuple(b) for b in json.loads(boxes_json or "[]")]
    st["fragen"] = [b[:4] for b in boxes if len(b) > 4 and b[4] == 2]
    boxes = [b for b in boxes if len(b) <= 4 or b[4] != 2]
    # fünf Werte: ganze Textzeilen, die nur zählen, wenn sie so schwarz sind wie die Noten (vomblatt_druck)
    st["zeilen"] = [b[:4] for b in boxes if len(b) > 4]
    boxes = [b for b in boxes if len(b) == 4]
    digits = []
    try:
        cands, factor = st["kandidaten"].holen() if "kandidaten" in st else _digit_candidates(st, orig_path)
        digits = vomblatt_digits.finish(cands, boxes, factor)
        digits = [d for d in digits if not any(l < (d[0] + d[2]) / 2 < r and t < (d[1] + d[3]) / 2 < b for l, t, r, b in st.get("tab", []) + st.get("griff", []))]
        print(f"Ziffern: {len(digits)} Kandidaten, {sum(1 for d in digits if d[4] > 0)} gelesen (Faktor {factor:.2f})", file=sys.stderr)
    except Cancelled:
        raise
    except Exception as e:
        print("Ziffern:", e, file=sys.stderr)
    st["digits"] = digits
    # gelesene Ziffern sind Druck und gehören nicht in die Notiz-Ebene
    st["druck"] = boxes + [tuple(d[:4]) for d in digits if d[4] > 0 or d[5] >= 0.62]
    st["druck_da"].set()
    return json.dumps([[round(float(v), 3) for v in b] for b in digits])


def _ungelesen(st, rgba, sc, texte=()):
    """
    Sicherheitsnetz (vomblatt_rest): Gedrucktes, das die App nicht versteht, tiefschwarz in die Notiz-Ebene setzen. Reines Schwarz heißt dort
    „Druck“ (NotesLayer), Bleistift ist nie ganz schwarz. [rgba] None = leere Ebene (PDF). Liefert (Ebene, Maßstab, Zahl der Stücke).
    """
    import cv2
    import numpy as np
    import vomblatt_rest

    blatt, pred = st.get("blatt"), _last_predictions.get("p")
    if blatt is None or pred is None:
        return rgba, sc, 0
    boxes = list(st.get("druck", ())) + list(st.get("zeichen", ()))
    alpha, zahl = vomblatt_rest.ebene(blatt, boxes, [pred.notehead, pred.stems_rest, pred.clefs_keys], st["pedals"].holen(), st["hairpins"].holen(), texte)
    if not zahl:
        return rgba, sc, 0
    if rgba is None:
        img = cv2.imread(st["image"], cv2.IMREAD_GRAYSCALE)
        sc = min(1.0, 1800 / max(img.shape[:2]))
        rgba = np.zeros((int(img.shape[0] * sc), int(img.shape[1] * sc), 4), np.uint8)
    H, W = alpha.shape
    ecken = [(0.0, 0.0), (float(W), 0.0), (0.0, float(H))]
    M = cv2.getAffineTransform(np.float32(ecken), np.float32([[v * sc for v in blatt.map(e)] for e in ecken]))
    a = cv2.warpAffine(alpha, M, (rgba.shape[1], rgba.shape[0]), flags=cv2.INTER_LINEAR)
    # Was schon als Bleistift dasteht, nicht noch einmal
    n, lab = cv2.connectedComponents(cv2.dilate((a > 0).astype(np.uint8), np.ones((9, 9), np.uint8)))
    doppelt = np.zeros(n, bool); doppelt[np.unique(lab[(a > 0) & (rgba[:, :, 3] > 0)])] = True
    neu = (a > 0) & ~doppelt[lab]
    rgba[neu, :3] = 0
    rgba[neu, 3] = a[neu]
    return rgba, sc, zahl


def _tole(rhythmus) -> bool:
    """„note_12“ = Achteltriole: Der Nenner ist keine Zweierpotenz."""
    import re

    m = re.search(r"_(\d+)", str(rhythmus))
    z = int(m.group(1)) if m else 0
    return z > 0 and z & (z - 1) != 0


def _gelesene_boegen(hand, noten, koepfe, ls):
    """Gedruckte Halte- und Bindebögen, die der Grauwert für Bleistift hielt: saubere Kurve von Kopf zu Kopf, wo homr einen Bogen gelesen hat"""
    import cv2
    import numpy as np

    import vomblatt_druck

    out = np.zeros(hand.shape, bool)
    if not any("tie" in q[3] or "slur" in q[3] for q in noten) or not koepfe.any():
        return out
    ab = cv2.distanceTransform((~koepfe).astype(np.uint8), cv2.DIST_L2, 5)
    n, lab, st, _ = cv2.connectedComponentsWithStats(hand.astype(np.uint8), connectivity=8)
    for i in range(1, n):
        x, y, b, h, _ = st[i]
        if b < 1.2 * ls:
            continue
        ganz = m = lab[y:y + h, x:x + b] == i
        for frei in (0.0, 0.6):   # hängt an den Köpfen oder Hilfslinien: nur der freie Teil
            m = ganz & (ab[y:y + h, x:x + b] > frei * ls)
            if frei:
                kn, kl, ks, _ = cv2.connectedComponentsWithStats(m.astype(np.uint8), connectivity=8)
                m = kl == 1 + int(np.argmax(ks[1:, 4])) if kn > 1 else m & False
            sp = np.flatnonzero(m.any(0)); ze = np.flatnonzero(m.any(1))
            if len(sp) < 1.0 * ls or ze[-1] - ze[0] > max(2.5 * ls, 0.6 * len(sp)):
                continue
            x1, y1 = sp[0], ze[0]
            m = m[y1:ze[-1] + 1, x1:sp[-1] + 1]
            if vomblatt_druck._boegen(m, x + x1, y + y1, ls, noten, ab):
                break
        else:
            continue
        h, b = m.shape
        # gebogen, kein Unterstreichen
        zahl = m.sum(0); xs = np.flatnonzero(zahl)
        p = np.polyfit(xs, (m * np.arange(h)[:, None]).sum(0)[xs] / zahl[xs], 2)
        if abs(p[0]) * b * b / 4 >= max(0.15 * ls, 0.04 * b):
            out |= cv2.dilate((lab == i).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
    return out


def _linienreste(neu, systeme, ls):
    """Stücke der Notenlinien, die an einer Zeichnung hängen geblieben sind, samt den Krümeln daran (Pause, Fähnchen neben einem Kreis). Ändert [neu].
    Liegt die Zeichnung selbst auf der Linie (Scheitel eines Kreises), laufen beide Enden zur selben Seite weiter: das bleibt."""
    import cv2
    import numpy as np

    h, w = neu.shape
    r = max(1, int(round(0.2 * ls))); d = max(r + 1, int(round(0.5 * ls)))
    weg = np.zeros((h, w), bool)
    for o, u in systeme:
        a, b = int(max(0, min(o[0][0], u[0][0]))), int(min(w - 1, max(o[-1][0], u[-1][0])))
        if b - a < 4:
            continue
        xs = np.arange(a, b + 1)
        yo, yu = np.interp(xs, o[:, 0], o[:, 1]), np.interp(xs, u[:, 0], u[:, 1])
        for k in range(5):
            ym = np.round(yo + (yu - yo) * k / 4).astype(int)
            reihe = lambda v: (neu[np.clip(ym + v, 0, h - 1), xs] > 40)
            auf = np.any([reihe(v) for v in range(-r, r + 1)], 0)
            oben = np.any([reihe(-v) for v in range(r + 1, d + 1)], 0); unten = np.any([reihe(v) for v in range(r + 1, d + 1)], 0)
            rein = auf & ~oben & ~unten
            # Ein Krümel oder eine querende Zeichnung unterbricht das Linienstück nicht, wird aber selbst nicht weggenommen
            lauf = rein.copy()
            for s, e in zip(*(np.flatnonzero(np.diff(np.r_[True, rein, True].astype(np.int8)) == q) for q in (-1, 1))):
                if e - s <= 0.35 * ls and auf[s:e].all():
                    lauf[s:e] = True
            strich = np.r_[False, lauf, False].astype(np.int8)
            for s, e in zip(np.flatnonzero(np.diff(strich) == 1), np.flatnonzero(np.diff(strich) == -1)):
                if not 0.35 * ls <= e - s <= 3 * ls:
                    continue
                n = max(2, int(0.6 * ls))
                seiten = [(bool(oben[q].any()), bool(unten[q].any())) for q in (slice(max(0, s - n), s), slice(e, e + n))]
                quer = any(q == (True, True) for q in seiten)   # endet an einem Strich, der nach oben und unten läuft
                frei = seiten.count((False, False))
                # Auslaufender Bogen eines Buchstabens (C, D): kurz, ein Ende frei, das andere läuft nach einer Seite weiter – bleibt
                if quer or frei == 2 or frei and e - s >= 0.8 * ls:
                    for x, y in zip(xs[s:e], ym[s:e]):
                        if rein[x - a]:
                            weg[max(0, y - r - 1):y + r + 2, x] = True
    weg &= neu > 0
    if not weg.any():
        return
    neu[weg] = 0
    nah = cv2.dilate(weg.astype(np.uint8), np.ones((2 * max(1, int(0.25 * ls)) + 1,) * 2, np.uint8)) > 0
    n, lab, st, _ = cv2.connectedComponentsWithStats((neu > 0).astype(np.uint8), connectivity=8)
    for i in np.unique(lab[nah & (neu > 0)]):
        if i and max(st[i][2], st[i][3]) <= 1.3 * ls:
            neu[lab == i] = 0


def _ohne_druck(st, rgba, sc, norm):
    """Schlusskontrolle (vomblatt_druck): nimmt aus der fertigen Ebene, was die App schon als Notensatz kennt."""
    import cv2
    import numpy as np
    import vomblatt_druck
    import vomblatt_netz

    pred = _last_predictions.get("p")
    if pred is None or norm is None or not rgba[:, :, 3].any() or vomblatt_netz._aus("no_druck"):
        return
    h, w = rgba.shape[:2]
    ph, pw = pred.preprocessed.shape[:2]
    ax0, ay0 = st["map"]((0.0, 0.0))
    ax1, ay1 = st["map"]((float(pw), float(ph)))
    M = np.float32([[(ax1 - ax0) / pw * sc, 0, ax0 * sc], [0, (ay1 - ay0) / ph * sc, ay0 * sc]])
    ebenen = [cv2.warpAffine((np.asarray(e) > 0).astype(np.uint8), M, (w, h), flags=cv2.INTER_NEAREST) > 0
              for e in (pred.staff, pred.notehead, pred.stems_rest, pred.clefs_keys, pred.symbols)]
    ls = max(4.0, float(np.median([np.median(np.diff(p.y[:5])) for ms in st["staffs"] for s in ms.staffs for p in s.grid])) * float(M[1, 1]))
    um = lambda q: tuple(float(v) * sc for v in q[:4])
    # die gelesenen Noten mit ihrer Stelle in der Ebene (die Notiz-Ebene kann vor dem Notenlesen fertig sein)
    for _ in range(600):
        if st["noten_da"].wait(0.1):
            break
        vomblatt_netz.melden()
    noten, pausen, angaben, blatt = [], [], [], st.get("blatt")
    for s in (q for seq in st.get("noten") or [] for q in seq):
        l = getattr(s, "lage", None)
        if l is not None and blatt is not None:
            x, y = blatt.map((float(l.x), float(l.y)))
            noten.append((x * sc, y * sc, str(s.articulation), str(s.slur), _tole(s.rhythm)))
        elif s.rhythm.startswith("rest") and s.image_coordinates is not None:
            pausen.append(tuple(float(v) * sc for v in s.image_coordinates))
        elif s.rhythm.startswith(("timeSignature", "dynamic_")) and s.image_coordinates is not None:
            angaben.append((*(float(v) * sc for v in s.image_coordinates), s.rhythm))
    striche = []
    for s_ in (q for ms in st["staffs"] for q in ms.staffs):   # Strich am Zeilenende
        p_ = s_.grid[-1]
        (x0, y0), (x1, y1) = (st["map"]((float(s_.max_x), float(y))) for y in (p_.y[0], p_.y[-1]))
        striche += [((x0 + d) * sc, y0 * sc, (x1 + d) * sc, y1 * sc) for d in (-0.4 * ls / sc, 0, 0.4 * ls / sc, 0.8 * ls / sc)]
    for b in _true_bars(st["staffs"]):
        x, y, hoch = float(b.center[0]), float(b.center[1]), max(float(b.size[0]), float(b.size[1])) / 2
        (x0, y0), (x1, y1) = (st["map"]((x, y + d)) for d in (-hoch, hoch))
        striche.append((x0 * sc, y0 * sc, x1 * sc, y1 * sc))
    systeme = []   # je Zeile oberste und unterste Notenlinie als Punktfolge
    for zeile in blatt.rows if blatt is not None else ():
        if len(zeile) >= 1:
            o, u = zeile[0], zeile[-1]
            systeme.append(tuple(np.array([blatt.map((float(x), float(y))) for x, y in zip(s.xs, s.lines[k])]) * sc for s, k in ((o, 0), (u, 4))))
    erklaert, hart = vomblatt_druck.karte(
        norm, ebenen, ls, [um(q) for q in list(st.get("druck", ())) + list(st.get("zeichen", ()))], [um(q) for q in st.get("zeilen", ())],
        st["pedals"].holen(), [{k: float(g[k]) * sc for k in ("x0", "x1", "y")} for g in st["hairpins"].holen()], noten, pausen, striche, sc, systeme, angaben)
    if os.environ.get("DRUCK_ALT"):
        np.save(os.environ["DRUCK_ALT"], rgba[:, :, 3])
    neu, weg = vomblatt_druck.bereinigen(rgba[:, :, 3], erklaert, hart, ls, cv2.cvtColor(norm, cv2.COLOR_BGR2GRAY), noten, ebenen[1], ebenen[0])
    if st.get("stift"):   # am Grau als Handschrift erkannt: bleibt
        fest = st["stift"][-1].copy()
        if _debug(): print("ANGABEN", [(int(x), int(y), q) for x, y, q in angaben], "PAUSEN", [(int(q[0]),int(q[1])) for q in pausen], file=sys.stderr)
        for x, y, art in angaben:   # gelesene Lautstärke und Taktart sind Druck
            b = (1.5 if art.startswith("time") else 0.8 + 0.5 * len(art[8:])) * ls
            fest[int(max(0, y - 1.8 * ls)):int(max(0, y + 1.8 * ls)) + 1, int(max(0, x - b)):int(max(0, x + b)) + 1] = False
        boegen = _gelesene_boegen(fest, noten, ebenen[1], ls)
        neu = np.where(fest, rgba[:, :, 3], neu)
        neu[boegen] = 0
    # Pausen, an denen ein Strich vorbeiläuft: das schwarze Zeichen selbst gehört nicht zur Zeichnung
    g = cv2.cvtColor(norm, cv2.COLOR_BGR2GRAY)
    tinte = float(np.percentile(g[ebenen[1]], 30)) if ebenen[1].any() else 40.0
    hand = st["stift"][-1] if st.get("stift") else None
    for p in pausen:
        x, y = int(p[0]), int(p[1])
        x0, y0 = max(0, int(x - 1.5 * ls)), max(0, int(y - 2.5 * ls))
        q = (slice(y0, int(y + 2.5 * ls) + 1), slice(x0, int(x + 1.5 * ls) + 1))
        if not neu[q].any() or (hand is not None and not (neu[q] * ~hand[q]).any()):
            continue
        kern = ((g[q] < tinte + 0.4 * (255 - tinte)) & ~ebenen[0][q]).astype(np.uint8)
        k, kl, ks, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(kern, cv2.MORPH_CLOSE, np.ones((max(3, int(0.35 * ls)) | 1, 1), np.uint8)), connectivity=8)
        weg_ = np.zeros(kern.shape, bool)
        for j in range(1, k):
            kx, ky, kw, kh, ka = ks[j]
            if kw <= 1.6 * ls and kh <= 3.2 * ls and ka >= 0.15 * ls * ls and abs(kx + kw / 2 + x0 - x) < 0.9 * ls:
                weg_ |= kl == j
        weg_ = cv2.dilate(weg_.astype(np.uint8), np.ones((2 * int(0.15 * ls) + 1,) * 2, np.uint8)) > 0
        neu[q][weg_ if hand is None else weg_ & ~hand[q]] = 0
    # Gelesener Akzent, den eine Zeichnung berührt: das schwarze Zeichen (samt Bogenende daran) gehört nicht zu ihr
    for x, y, art, *_ in noten:
        if "accent" not in art:
            continue
        for oben in (False, True):
            y0, y1 = (y - 3 * ls, y - 0.6 * ls) if oben else (y + 0.6 * ls, y + 3 * ls)
            q = (slice(int(max(0, y0)), int(max(0, y1)) + 1), slice(int(max(0, x - 2 * ls)), int(max(0, x + 3.5 * ls)) + 1))
            if not neu[q].any():
                continue
            kern = ((g[q] < tinte + 0.5 * (255 - tinte)) & ~ebenen[1][q]).astype(np.uint8)
            k, kl, ks, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx(kern, cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8)), connectivity=8)
            mx = x - q[1].start
            weg_ = np.zeros(kern.shape, bool)
            for j in range(1, k):
                kx, ky, kw, kh, _a = ks[j]
                if 0.8 * ls <= kw <= 3.5 * ls and 0.35 * ls <= kh <= 1.4 * ls and mx - 1.3 * ls < kx < mx + 0.3 * ls and float(np.percentile(g[q][(kl == j) & (kern > 0)], 25)) < tinte + 0.35 * (255 - tinte):
                    weg_ |= kl == j
            if weg_.any():
                neu[q][cv2.dilate(weg_.astype(np.uint8), np.ones((2 * max(1, int(0.15 * ls)) + 1,) * 2, np.uint8)) > 0] = 0
    if systeme:
        _linienreste(neu, systeme, ls)
        # Schlussstrich der einzelnen Zeile (auf schiefen Fotos endet jede woanders, der Strich ist oft unterbrochen)
        for o, u in systeme:
            x1, y0, y1 = (o[-1][0] + u[-1][0]) / 2, o[-1][1], u[-1][1]
            q = (slice(int(max(0, y0 - 0.5 * ls)), int(max(0, y1 + 0.5 * ls)) + 1), slice(int(max(0, x1 - 1.2 * ls)), int(max(0, x1 + 1.2 * ls)) + 1))
            sn, sl, ss, _ = cv2.connectedComponentsWithStats(cv2.morphologyEx((neu[q] > 0).astype(np.uint8), cv2.MORPH_CLOSE, np.ones((int(0.9 * ls) | 1, 3), np.uint8)), connectivity=8)
            for i in range(1, sn):
                if ss[i][3] >= 2 * ls and ss[i][2] <= 0.6 * ls:
                    neu[q][(sl == i) if hand is None else (sl == i) & ~hand[q]] = 0
        # Rest einer gelesenen Lautstärke (Bauch des f): kleines Stück, das am Zeichen hängt
        for x, y, art in angaben:
            if art.startswith("dynamic"):
                b = (1.4 + 0.5 * len(art[8:])) * ls
                q = (slice(int(max(0, y - 2.2 * ls)), int(max(0, y + 2.2 * ls)) + 1), slice(int(max(0, x - b)), int(max(0, x + b)) + 1))
                sn, sl, ss, _ = cv2.connectedComponentsWithStats((neu[q] > 0).astype(np.uint8), connectivity=8)
                for i in range(1, sn):
                    if max(ss[i][2], ss[i][3]) <= (1.5 if ss[i][0] + ss[i][2] / 2 < b and ss[i][1] > 2.5 * ls else 0.9) * ls:
                        neu[q][sl == i] = 0
        # senkrechter Strich am oder hinter dem Zeilenende: Schlussstrich, Blattkante
        rechts = max(float(o[:, 0].max()) for o, _ in systeme); links = min(float(o[:, 0].min()) for o, _ in systeme); unten = max(float(u[:, 1].max()) for _, u in systeme)
        senk = cv2.morphologyEx(cv2.morphologyEx(cv2.dilate((neu > 0).astype(np.uint8), np.ones((1, 3), np.uint8)), cv2.MORPH_CLOSE, np.ones((int(0.8 * ls) | 1, 1), np.uint8)), cv2.MORPH_OPEN, np.ones((int(3.5 * ls), 1), np.uint8))
        senk = cv2.dilate(senk, np.ones((2 * int(0.4 * ls) + 1, 2 * int(0.25 * ls) + 1), np.uint8)) > 0
        senk[:, :int(max(0, rechts - 1.2 * ls))] = False
        neu[senk] = 0
        # Seitenzahl in der Ecke
        gn, gl, gs, _ = cv2.connectedComponentsWithStats(cv2.dilate((neu > 0).astype(np.uint8), np.ones((int(0.6 * ls) | 1,) * 2, np.uint8)))
        for i in range(1, gn):
            x, y, b, t, _ = gs[i]
            if y > unten + 3 * ls and b < 4.5 * ls and t < 3 * ls and not links + 4 * ls < x + b / 2 < rechts - 4 * ls:
                neu[gl == i] = 0
    rgba[:, :, 3] = neu
    rgba[neu == 0, :3] = 0
    print(f"Schlusskontrolle: {weg} Punkte Druck aus der Ebene genommen", file=sys.stderr)


def _ohne_tabulatur(res) -> None:
    """TAB-Zeilen aus den gefundenen Systemen nehmen (vomblatt_tab); besteht das Blatt nur daraus, sagt es die App"""
    import vomblatt_tab

    try:
        noten, kaesten = vomblatt_tab.trennen(_page_gray(), res.staffs)
        if kaesten:
            vomblatt_tab.weissen(res.predictions, kaesten)
            _last_predictions["tab"] = kaesten
            print(f"Tabulatur: {len(kaesten) // vomblatt_tab.FELDER} Zeilen, {len(res.staffs) - len(noten)} davon als Noten gelesen", file=sys.stderr)
    except Exception as e:  # im Zweifel alles behalten
        print("Tabulatur:", e, file=sys.stderr)
        return
    if kaesten and not noten:
        raise Exception("Only tablature")
    res.staffs[:] = noten
    try:
        griffe = vomblatt_tab.griffbilder(_page_gray(), noten)
        if griffe:
            vomblatt_tab.weissen(res.predictions, griffe)
            _last_predictions["griff"] = griffe
            print(f"Griffbilder: {len(griffe)}", file=sys.stderr)
    except Exception as e:
        print("Griffbilder:", e, file=sys.stderr)


def _im_foto(was, to_input_image) -> list:
    """Kästen der Tabulatur („tab“) bzw. der Griffbilder („griff“) in Fotokoordinaten"""
    out = []
    for l, t, r, b in _last_predictions.get(was, []):
        p = [to_input_image((x, y)) for x in (l, r) for y in (t, b)]
        out.append([round(float(f(q[k] for q in p)), 1) for f, k in ((min, 0), (min, 1), (max, 0), (max, 1))])
    return out


def _ohne_tab_druck(st, rgba, sc) -> None:
    """Ziffern und Linien der Tabulatur gehören nicht in die Zeichnungsebene"""
    for l, t, r, b in st.get("tab", []):
        rgba[max(0, int(t * sc)):max(0, int(b * sc) + 1), max(0, int(l * sc)):max(0, int(r * sc) + 1), 3] = 0


def _griffbilder_dazu(st, rgba, sc):
    """Griffbilder vollständig und in Druckschwärze in die Zeichnungsebene setzen: Sie stehen im Notenbild, wie sie gedruckt sind"""
    import cv2
    import numpy as np

    kaesten = st.get("griff", [])
    if not kaesten:
        return rgba, sc
    img = cv2.imread(st["image"], cv2.IMREAD_GRAYSCALE)
    if rgba is None:   # PDF: noch keine Ebene
        sc = min(1.0, 1800 / max(img.shape[:2]))
        rgba = np.zeros((int(img.shape[0] * sc), int(img.shape[1] * sc), 4), np.uint8)
    H, W = rgba.shape[:2]
    for l, t, r, b in kaesten:
        q = img[max(0, int(t)):int(b) + 1, max(0, int(l)):int(r) + 1]
        x0, y0 = max(0, int(l * sc)), max(0, int(t * sc)); x1, y1 = min(W, int(r * sc) + 1), min(H, int(b * sc) + 1)
        if q.size == 0 or x1 - x0 < 4 or y1 - y0 < 4:
            continue
        q = cv2.resize(q, (x1 - x0, y1 - y0), interpolation=cv2.INTER_AREA).astype(np.float32)
        papier, dunkel = float(np.percentile(q, 85)), float(np.percentile(q, 2))
        a = np.clip(((papier - q) / max(20.0, papier - dunkel) - 0.1) * 1.8, 0, 1) * 255
        rgba[y0:y1, x0:x1, :3] = 0
        rgba[y0:y1, x0:x1, 3] = a.astype(np.uint8)
    return rgba, sc


def extract_notes(image_path: str, boxes_json: str, out_path: str, orig_path: str = "", with_notes: bool = True, unread_json: str = "[]") -> float:
    """
    Notizen der laufenden Seite freistellen und als PNG (RGBA) speichern, dazu das aufgehellte Foto. Rückgabe: Maßstab
    des PNG gegenüber dem Foto; [unread_json]: Rahmen gedruckter Wörter, die die App nicht kennt. −1 bei Fehlschlag. Die Ziffern-Kandidaten liegen danach als .digits.json daneben.
    """
    import json
    import cv2
    import vomblatt_netz

    st = _notes_state
    if st.get("image") != image_path:
        return -1.0
    try:
        if "digits" not in st:
            with open(out_path[:-4] + ".digits.json", "w") as f:
                f.write(find_digits(image_path, boxes_json, orig_path))
        # PDF: keine Handschrift, nur das Sicherheitsnetz
        rgba, sc, norm = (None, 1.0, None) if not with_notes else st["notizen"].holen() if "notizen" in st else _notes_layer(st)
        if with_notes and rgba is None:
            return -1.0
        if st.get("hand"):
            with open(out_path[:-4] + ".hand.json", "w") as f:
                json.dump(st["hand"], f)
        try:
            rgba, sc, zahl = _ungelesen(st, rgba, sc, json.loads(unread_json or "[]"))
            print(f"Ungelesener Druck: {zahl}", file=sys.stderr)
        except Exception as e:
            print("Ungelesener Druck:", e, file=sys.stderr)
        if rgba is None and not st.get("griff"):
            return -1.0
        if rgba is not None:
            _ohne_tab_druck(st, rgba, sc)
        try:
            if rgba is not None:
                _ohne_druck(st, rgba, sc, norm)
        except Cancelled:
            raise
        except Exception as e:
            print("Schlusskontrolle:", e, file=sys.stderr)
        rgba, sc = _griffbilder_dazu(st, rgba, sc)
        if norm is None:
            cv2.imwrite(out_path, rgba)
            return float(sc)
        # Saubere Foto-Ansicht: weißabgeglichen, Papier rein weiß, Grautöne kräftiger (Tonwertkurve)
        import numpy as np

        def foto():
            lut = np.array([255.0 * (v / 255.0) ** 1.5 for v in range(256)], np.uint8)
            clean = cv2.LUT(np.ascontiguousarray(norm), lut)
            cv2.imwrite(out_path[:-4] + ".clean.jpg", clean, [cv2.IMWRITE_JPEG_QUALITY, 90])

        neben = _Nebenarbeit(foto)
        cv2.imwrite(out_path, rgba)
        neben.holen()
        print(f"Notizen: {int((rgba[:, :, 3] > 0).sum())} Pixel", file=sys.stderr)
        return float(sc)
    except Cancelled:
        raise
    except Exception as e:
        print("Notizen:", e, file=sys.stderr)
        return -1.0
    finally:
        print("Rechenzeit:", vomblatt_netz.zeiten_text(), file=sys.stderr)


def page_done() -> None:
    """Seite fertig oder abgebrochen: Nebenarbeiten beenden und alles loslassen. Die App ruft das nach jeder Seite auf."""
    import vomblatt_netz

    def halt():
        raise Cancelled()

    vomblatt_netz.melder(halt)
    for v in list(_notes_state.values()):
        if isinstance(v, _Nebenarbeit):
            v.join()
    vomblatt_netz.melder(None)
    _notes_state.clear()
    _last_predictions.clear()
    vomblatt_netz.bild_merken(None)


def _crop_main_page(image_path):
    """
    Bei Fotos mit Nachbarseite (Buch, Heft) das Bild vor der Erkennung auf die Hauptseite zuschneiden –
    sonst verbindet homr Notenzeilen beider Seiten über den Falz hinweg. Seiten erkennt man an den langen
    waagrechten Notenlinien: je Seite ein „Plateau“ in der Spaltensumme, dazwischen Falz oder Seitenrand.
    Liefert (Pfad, x-Versatz); ohne Nachbarseite das Original und 0.
    """
    import cv2
    import numpy as np

    img = cv2.imread(image_path, cv2.IMREAD_COLOR)
    if img is None:
        return image_path, 0
    H, W = img.shape[:2]
    s = 1000.0 / max(H, W)
    small = cv2.cvtColor(cv2.resize(img, (int(W * s), int(H * s)), interpolation=cv2.INTER_AREA), cv2.COLOR_BGR2GRAY)
    h, w = small.shape
    ink = cv2.adaptiveThreshold(small, 255, cv2.ADAPTIVE_THRESH_MEAN_C, cv2.THRESH_BINARY_INV, 25, 10)
    lines = cv2.morphologyEx(ink, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (max(15, int(w * 0.035)), 1)))
    prof = np.convolve(lines.sum(axis=0).astype(np.float64), np.ones(7) / 7, "same")
    if prof.max() <= 0:
        return image_path, 0
    on = prof > 0.18 * prof.max()
    segs = []
    x = 0
    while x < w:
        if on[x]:
            a = x
            while x < w and on[x]:
                x += 1
            segs.append([a, x])
        x += 1
    # kleine Lücken (Taktstriche, Schlüssel) überbrücken
    merged = []
    for sg in segs:
        if merged and sg[0] - merged[-1][1] < 0.015 * w:
            merged[-1][1] = sg[1]
        else:
            merged.append(sg)
    if len(merged) < 2:
        return image_path, 0

    def weight(sg):
        cx = (sg[0] + sg[1]) / 2
        return prof[sg[0]:sg[1]].sum() * (1.0 - min(0.9, abs(cx - w / 2) / w))

    main = max(merged, key=weight)
    if (main[1] - main[0]) < 0.3 * w:
        return image_path, 0  # keine eindeutige Hauptseite – lieber nichts abschneiden
    others = sum(prof[a:b].sum() for a, b in merged if [a, b] != main)
    if others < 0.005 * prof.sum():
        return image_path, 0
    # Rand lassen: Klammer, Schlüssel, Akkordsymbole – aber nicht bis in die Nachbarseite
    left_gap = max([b for a, b in merged if b <= main[0]] or [0])
    right_gap = min([a for a, b in merged if a >= main[1]] or [w])
    x0 = max(left_gap, main[0] - int(0.06 * w))
    x1 = min(right_gap, main[1] + int(0.03 * w))
    X0, X1 = int(x0 / s), int(min(W, x1 / s))
    if X1 - X0 > 0.95 * W:
        return image_path, 0
    out = image_path + ".page.jpg"
    cv2.imwrite(out, img[:, X0:X1], [cv2.IMWRITE_JPEG_QUALITY, 95])
    print(f"Hauptseite: x {X0}–{X1} von {W} (Nachbarseite abgeschnitten)", file=sys.stderr)
    return out, X0


def _main_page(multi_staffs, image_width):
    """
    Nur die Notenzeilen des fotografierten Blatts behalten, nicht die einer Nachbarseite am Bildrand.
    Zeilen, die sich waagrecht deutlich überlappen, bilden eine Spalte (= eine Seite). Behalten wird die
    Spalte mit der meisten Notenfläche, gewichtet danach, wie mittig sie im Bild liegt.
    """
    if len(multi_staffs) < 2:
        return multi_staffs

    def span(ms):
        return min(st.min_x for st in ms.staffs), max(st.max_x for st in ms.staffs), \
            min(st.min_y for st in ms.staffs), max(st.max_y for st in ms.staffs)

    spans = [span(ms) for ms in multi_staffs]

    def overlap(a, b):
        w = min(a[1], b[1]) - max(a[0], b[0])
        return max(0.0, w) / max(1.0, min(a[1] - a[0], b[1] - b[0]))

    # Spalten bilden (Zeilen, die sich zu mindestens der Hälfte überlappen)
    cols = []
    for i, sp in enumerate(spans):
        for c in cols:
            if any(overlap(sp, spans[j]) >= 0.5 for j in c):
                c.append(i)
                break
        else:
            cols.append([i])
    if len(cols) == 1:
        return multi_staffs

    def score(c):
        area = sum((spans[j][1] - spans[j][0]) * (spans[j][3] - spans[j][2]) for j in c)
        cx = sum((spans[j][0] + spans[j][1]) / 2 for j in c) / len(c)
        return area * (1.0 - min(0.9, abs(cx - image_width / 2) / image_width))

    best = max(cols, key=score)
    keep = [multi_staffs[j] for j in sorted(best)]
    dropped = len(multi_staffs) - len(keep)
    if dropped:
        print(f"Nachbarseite: {dropped} Notenzeile(n) am Bildrand verworfen", file=sys.stderr)
    return keep


def _rss_mb() -> int:
    """Belegter Arbeitsspeicher des Prozesses in MB (Android/Linux; sonst 0)."""
    try:
        with open("/proc/self/status") as f:
            for line in f:
                if line.startswith("VmRSS:"):
                    return int(line.split()[1]) // 1024
    except Exception:
        pass
    return 0


_t0 = [0.0]


def _mem(stage: str) -> None:
    import time

    now = time.monotonic()
    if stage == "Seitenbeginn":
        _t0[0] = now
    print(f"Speicher: {stage} {_rss_mb()} MB nach {now - _t0[0]:.1f} s", file=sys.stderr, flush=True)


def _release_memory() -> None:
    """Nach einer Seite: große Zwischenergebnisse loslassen, Bindungen schließen, Speicher bereinigen."""
    import gc

    _last_predictions.clear()
    try:
        import homr.transformer.staff2score as s2s  # noqa: F401
    except Exception:
        pass
    gc.collect()


def _forget_sessions():
    """
    homr hält Modelle zwischen zwei Aufrufen fest. Die App schließt nach jedem Auftrag alle Netze (Speicher, siehe
    [release]), also müssen sie beim nächsten Mal neu geholt werden.
    """
    try:
        import homr.staff_relations as sr

        sr._models.clear()
    except Exception:
        pass
    try:
        import homr.segmentation.inference_segnet as seg

        seg._segnet_inference = None
    except Exception:
        pass
    try:
        import homr.staff_parsing_tromr as tromr

        tromr.inference = None  # Encoder/Decoder (Staff2Score)
    except Exception:
        pass


class Cancelled(Exception):
    """Der Nutzer hat die Erkennung abgebrochen."""


def _gemessen(image_path, name, fn):
    """Messung (Testfassung): liegt neben dem Bild eine Datei „profile“, läuft [fn] unter cProfile → profile_<name>.txt."""
    if not os.path.exists(os.path.join(os.path.dirname(image_path), "profile")):
        return fn()
    import cProfile
    import pstats

    pr = cProfile.Profile()
    pr.enable()
    try:
        return fn()
    finally:
        pr.disable()
        out = io.StringIO()
        st = pstats.Stats(pr, stream=out)
        st.sort_stats("cumulative").print_stats(80)
        st.sort_stats("tottime").print_stats(50)
        with open(os.path.join(os.path.dirname(image_path), f"profile_{name}.txt"), "w") as f:
            f.write(out.getvalue())


_geerbt = {}   # „takt“: Taktart der vorigen Seite („3/4“), wenn es eine gibt


def _correct(result_staffs, multi_staffs, to_input_image, blatt=None, funde=None) -> None:
    """
    Nachbesserungen an dem, was homr gelesen hat, solange es noch Zeichen je Notenzeile sind. [blatt], [funde]: Lage der Systeme und
    gelesene Einzelzeichen (vomblatt_zeichen), wenn sie schon da sind.
    """
    import vomblatt_fein
    import vomblatt_verz

    feld, zeilen = None, []
    geerbt = _geerbt.get("takt")

    def fein(name, fn):   # Nachbesserung darf die Erkennung nie verhindern
        if feld is None:
            return
        try:
            n = fn()
            if n:
                print(f"{name}: {n}", file=sys.stderr)
        except Exception as e:
            import traceback

            print(f"{name}:", e, traceback.format_exc() if _debug() else "", file=sys.stderr)

    try:
        _fix_key_changes(result_staffs)
    except Exception as e:
        print("Nachbesserung:", e, file=sys.stderr)
    try:
        if blatt is None:
            import vomblatt_zeichen

            blatt = _zeichenblatt(multi_staffs, to_input_image)
            funde = vomblatt_zeichen.lesen(blatt)
        feld = vomblatt_fein.Feld(blatt)
        feld.funde = funde
        fein("Endlose Kette", lambda: vomblatt_fein.endlos(result_staffs, feld))
        zeilen = vomblatt_fein.koepfe(result_staffs, feld)
    except Exception as e:
        print("Feinarbeit:", e, file=sys.stderr)

    def schluessel():
        nonlocal zeilen
        import vomblatt_schluessel

        n = vomblatt_schluessel.pruefen(result_staffs, zeilen, feld)
        if n:
            zeilen = vomblatt_fein.koepfe(result_staffs, feld)
        return n

    fein("Schlüssel am Bild geprüft", schluessel)
    def striche_nachtragen():
        nonlocal zeilen
        n = vomblatt_fein.fehlende_striche(result_staffs, zeilen, feld, [(float(b.center[0]), float(b.center[1])) for b in _true_bars(multi_staffs)])
        zeilen = vomblatt_fein.zeilen(result_staffs, feld) if n else zeilen
        return n

    def taktarten():
        import vomblatt_taktart

        balken = [(float(b.center[0]), float(b.center[1])) for b in _true_bars(multi_staffs)]
        funde_ = vomblatt_taktart.finden(blatt, vomblatt_fein._striche(blatt, balken))
        n = vomblatt_taktart.anwenden(result_staffs, zeilen, feld, funde_)
        zeilen[:] = vomblatt_fein.zeilen(result_staffs, feld)
        return n

    def schlagzeug():
        import vomblatt_schlag

        n = vomblatt_schlag.lesen(result_staffs, zeilen, feld, [(float(b.center[0]), float(b.center[1])) for b in _true_bars(multi_staffs)], geerbt)
        zeilen[:] = vomblatt_fein.zeilen(result_staffs, feld) if n else zeilen
        return n

    def striche_vergleichen():
        nonlocal zeilen
        n = vomblatt_fein.striche_abgleichen(result_staffs, zeilen, feld)
        zeilen = vomblatt_fein.zeilen(result_staffs, feld) if n else zeilen
        return n

    fein("Taktstriche der Stimmen", striche_vergleichen)
    fein("Taktarten", taktarten)
    fein("Fehlende Taktstriche", striche_nachtragen)
    fein("Schlagzeugtakte", schlagzeug)
    fein("Tonhöhen nachgemessen", lambda: vomblatt_fein.nachmessen(result_staffs, feld))
    import vomblatt_unscharf

    fein("Höhen am Kopf", lambda: vomblatt_unscharf.hoehen(result_staffs, feld))
    fein("Vorzeichen gesehen", lambda: vomblatt_fein.vorzeichen(result_staffs, blatt, feld.dichte))
    def cluster():
        import vomblatt_cluster

        return vomblatt_cluster.lesen(result_staffs, feld)

    fein("Cluster", cluster)
    fein("Vierteltöne", lambda: vomblatt_fein.vierteltoene(result_staffs, blatt, feld.dichte))
    try:
        _fix_accidentals(result_staffs, multi_staffs, to_input_image)
        for seq in result_staffs:
            _held_over(seq, nachtragen=True)
    except Exception as e:  # Nachbesserung darf die Erkennung nie verhindern
        print("Nachbesserung:", e, file=sys.stderr)
    try:
        _drop_finger_notes(result_staffs, multi_staffs, to_input_image)
    except Exception as e:
        print("Fingersatz-Noten:", e, file=sys.stderr)
    try:
        _drop_cue_notes(result_staffs, multi_staffs, to_input_image)
    except Exception as e:
        print("Stichnoten:", e, file=sys.stderr)
    fein("Oktavlinien", lambda: vomblatt_fein.oktaven(result_staffs, vomblatt_fein.zeilen(result_staffs, feld), feld, funde))
    fein("Wiederholte Takte", lambda: vomblatt_fein.gleiche_takte(
        result_staffs, vomblatt_fein.zeilen(result_staffs, feld), feld, [(float(b.center[0]), float(b.center[1])) for b in _true_bars(multi_staffs)]))
    fein("Taktstriche und Taktzeichen", lambda: vomblatt_fein.striche_und_takt(
        result_staffs, vomblatt_fein.zeilen(result_staffs, feld), feld, [(float(b.center[0]), float(b.center[1])) for b in _true_bars(multi_staffs)]))
    fein("Verzierungen", lambda: vomblatt_verz.verzierungen(
        result_staffs, vomblatt_fein.zeilen(result_staffs, feld), blatt, [(float(b.center[0]), float(b.center[1])) for b in _true_bars(multi_staffs)]))
    import vomblatt_takt

    fein("Unscharf nachgesehen", lambda: vomblatt_unscharf.nachsehen(result_staffs, feld))
    fein("Akzente", lambda: vomblatt_takt.akzente(result_staffs, feld))
    fein("Unsinnige Zeichen", lambda: vomblatt_takt.aufraeumen(result_staffs, feld))
    fein("Ganztaktpausen", lambda: vomblatt_takt.ganze_pausen(result_staffs, geerbt))
    fein("n-Tolen", lambda: vomblatt_fein.ntolen(result_staffs))
    fein("Duolen", lambda: vomblatt_fein.duolen(result_staffs, feld))
    fein("Ganztaktpausen danach", lambda: vomblatt_takt.ganze_pausen(result_staffs, geerbt))
    fein("Takte nachgerechnet", lambda: vomblatt_takt.loesen(result_staffs, feld, geerbt, _geerbt.setdefault("figuren", set())))
    import vomblatt_nachtrag

    fein("Nach den anderen Stimmen ergänzt", lambda: vomblatt_nachtrag.partitur(result_staffs, vomblatt_fein.zeilen(result_staffs, feld), feld))


def teilen(pfad, links, rechts) -> str:
    """Quer oder auf dem Kopf liegendes Foto aufrichten (vomblatt_lage; die Datei wird ersetzt), dann ein Querformat-Blatt mit zwei Hälften teilen
    (vomblatt_spalten); "" bei einem gewöhnlichen Blatt."""
    _compat()
    try:
        import vomblatt_lage

        vomblatt_lage.aufrichten(pfad)
    except Exception as e:   # dann eben, wie es liegt
        print("Aufrichten:", e, file=sys.stderr)
    import vomblatt_spalten

    return vomblatt_spalten.teilen(pfad, links, rechts)


def aufrichten(pfad) -> int:
    """Im Foto waren keine Notenzeilen zu finden: quer liegendes Blatt drehen (Datei wird ersetzt); 0 = nichts zu drehen."""
    _compat()
    import vomblatt_lage

    return vomblatt_lage.aufrichten(pfad, True)


def _write_xml(result_staffs, multi_staffs, title="", inherited=None) -> str:
    import vomblatt_fein
    from homr.music_xml_generator import XmlGeneratorArguments, generate_xml

    vomblatt_fein._patch_erzeuger()
    xml = generate_xml(XmlGeneratorArguments(), result_staffs, title, inherited)
    try:
        # für den Leser (MusicXml.kt): Verbindung der Taktstriche, je Takt, damit sie das Zusammenlegen mehrerer Seiten übersteht
        root_ = xml.getroot() if hasattr(xml, "getroot") else xml
        joins = _bar_joins(multi_staffs)
        parts_ = root_.findall("part")
        if len(joins) == len(parts_):
            for part_, join in zip(parts_, joins):
                for m_ in part_.findall("measure"):
                    for key, val in join.items():
                        if val is not None:
                            m_.set(f"notescan-{key}", "yes" if val else "no")
        import vomblatt_einlinie

        if vomblatt_einlinie.gefunden and multi_staffs and len(multi_staffs[0].staffs) == len(parts_):
            for part_, system_ in zip(parts_, multi_staffs[0].staffs):
                punkt = system_.grid[len(system_.grid) // 2]
                a_ = part_.find("measure/attributes")
                if a_ is not None and vomblatt_einlinie.ist_eine(float(punkt.x), float(punkt.y[2])):
                    ET.SubElement(ET.SubElement(a_, "staff-details"), "staff-lines").text = "1"
    except Exception as e:
        print("Taktstrich-Verbindung:", e, file=sys.stderr)
    try:
        vomblatt_fein.ergaenzen(xml.getroot() if hasattr(xml, "getroot") else xml)
    except Exception as e:
        print("Zusatzangaben:", e, file=sys.stderr)
    return ET.tostring(xml.getroot() if hasattr(xml, "getroot") else xml, encoding="unicode")


def gerade_ruecken(pfad: str, original: str = "") -> float:
    """Schief fotografiertes Blatt gerade drehen (Dateien werden ersetzt), siehe vomblatt_gerade."""
    try:
        import vomblatt_gerade

        return vomblatt_gerade.richten(pfad, original)
    except Exception as e:   # dann eben schief
        print("Gerade drehen:", e, file=sys.stderr)
        return 0.0


def recognize(image_path: str, models_dir: str, progress=None, inherited_time=None, orig_path=None, with_notes=None) -> str:
    """
    Noten einer Seite lesen, liefert MusicXML. Gibt der Aufrufer [with_notes] an, laufen Fingersatz-Suche (im Original
    [orig_path]) und – bei True – die Notiz-Ebene gleich nebenher; abgeholt werden sie mit [find_digits] und [extract_notes].
    """
    return _gemessen(image_path, "noten", lambda: _recognize(image_path, models_dir, progress, inherited_time, orig_path, with_notes))


_quer_folge = {"an": False}


def _quer_ablegen(gray, pred, ss):
    """Testfassung: Eingang des Quer-Lesers neben das Foto legen, damit sich die Lage am PC nachstellen lässt"""
    import numpy as np

    try:
        np.savez_compressed(_notes_state["image"] + ".quer.npz", gray=gray, nh=np.asarray(pred.notehead) > 0, ck=np.asarray(pred.clefs_keys) > 0,
                            xs=np.array([s.xs for s in ss], object), lines=np.array([s.lines for s in ss], object))
    except Exception as e:
        print("Ablegen:", e, file=sys.stderr)


def _quer(result_staffs, multi_staffs, to_input_image, folgt):
    """Klaviersatz, dessen Hälse und Balken quer durch zwei bis fünf Systeme laufen: MusicXML mit eigener Beschreibung je Takt (vomblatt_quer), sonst None"""
    import numpy as np
    import vomblatt_quer

    folgt = folgt and _quer_folge["an"]
    _quer_folge["an"] = False
    try:
        blatt, pred = _zeichenblatt(multi_staffs, to_input_image), _last_predictions.get("p")
        if blatt is None:
            return None
        ss = [s for r in blatt.rows for s in r]
        bild = vomblatt_quer.Bild(blatt.gray, np.asarray(pred.notehead), np.asarray(pred.clefs_keys), ss, float(np.median([s.ls for s in ss])))
        zeichen = [str(y.rhythm) for w in result_staffs for y in w]
        if not vomblatt_quer.zustaendig(bild, zeichen, folgt):
            return None
        bild = vomblatt_quer.Bild(blatt.gray, np.asarray(pred.notehead), np.asarray(pred.clefs_keys), ss, bild.ls)
        if not folgt:       # Schriftmuster und Lautstärke der vorigen Seite gelten nur im selben Heft
            vomblatt_quer._MERKER.clear()
        if os.path.exists(os.path.join(os.path.dirname(_notes_state.get("image", "")), "quer_ablegen")):
            _quer_ablegen(blatt.gray, pred, ss)
        takte = vomblatt_quer.ausgabe(bild, vomblatt_quer.lesen(bild), blatt.map)
        if not any("n" in c for t in takte for c in t["ch"]):
            return None
        _quer_folge["an"] = True
        _notes_state["quer"] = bild
        print(f"Quer-Leser: {len(takte)} Takte", file=sys.stderr)
        return vomblatt_quer.musicxml(takte)
    except Cancelled:
        raise
    except Exception as e:
        import traceback

        print("Quer-Leser:", e, traceback.format_exc() if _debug() else "", file=sys.stderr)
        return None


def _recognize(image_path, models_dir, progress, inherited_time, orig_path, with_notes) -> str:
    def check():
        try:
            stop = progress is not None and bool(progress.cancelled())
        except Exception:
            stop = False
        if stop:
            raise Cancelled()

    def cb(phase, done, total):
        check()
        if progress is not None:
            try:
                progress.update(phase, int(done), int(total))
            except Exception:
                pass

    configure(models_dir)
    _geerbt["takt"] = str(inherited_time) if inherited_time and "/" in str(inherited_time) else None
    if _geerbt["takt"] and "+" in _geerbt["takt"]:   # „3+2/8“ rechnet als 5/8
        z, n = _geerbt["takt"].split("/", 1)
        _geerbt["takt"] = f"{sum(int(k) for k in z.split('+'))}/{n}"
    if not inherited_time:   # erste Seite eines Stücks
        _geerbt["figuren"] = set()
    page_done()  # Reste der vorigen Seite
    _forget_sessions()
    _release_memory()
    _mem("Seitenbeginn")
    import vomblatt_netz

    vomblatt_netz.bild_merken(image_path)
    vomblatt_netz.zeiten.clear()
    if with_notes is not None and orig_path and os.path.exists(orig_path):
        import cv2

        _notes_state["original"] = _Nebenarbeit(lambda: cv2.imread(orig_path, cv2.IMREAD_COLOR))
    vomblatt_netz.melder(check)
    stufe = vomblatt_netz.Stufen("Noten")
    cb("SEGMENT", 0, 0)

    old_err = sys.stderr
    sys.stderr = _ProgressStream(cb, old_err)
    try:
        from homr.main import (
            ProcessingConfig,
            detect_staffs_in_image,
        )
        _patch_ties()
        from homr.staff_parsing import parse_staffs
        from homr.system_repair import repair_systems
        from homr.transformer.configs import Config

        config = ProcessingConfig(
            enable_debug=False,
            enable_cache=False,
            write_staff_positions=False,
            read_staff_positions=False,
            selected_staff=-1,
            transformer_use_gpu=False,
            segnet_use_gpu=False,
            coreml_encoder=False,
            title_detection=False,
        )
        import homr.main as hm

        if not getattr(hm, "_vomblatt_stash", False):
            _orig_single = hm.detect_single_staffs

            def _single(*a, **k):
                res = _orig_single(*a, **k)
                _last_predictions["p"] = res.predictions  # für die Vorzeichen-Prüfung
                _ohne_tabulatur(res)
                _mem("nach Segmentierung")
                return res

            hm.detect_single_staffs = _single
            _orig_bars = hm.detect_bar_lines

            _orig_symbols = hm.predict_symbols

            def _symbols(debug, predictions):
                _last_predictions["gap"] = _line_gap(predictions.staff)
                return _orig_symbols(debug, predictions)

            hm.predict_symbols = _symbols
            _orig_resize = hm.resize_image

            def _resize(bild):
                bild = _orig_resize(bild)
                try:
                    import vomblatt_einlinie

                    return vomblatt_einlinie.ergaenzen(bild)
                except Exception as e:
                    print("Einzelne Linie:", e, file=sys.stderr)
                    return bild

            hm.resize_image = _resize

            def _bars(lines, unit):
                # homr verlangt drei Kopfhöhen; in handschriftlichen Notenschriften (Petaluma) und bei vielen Akkorden sind die Köpfe so hoch, dass
                # jeder Taktstrich eines einzelnen Systems zu kurz wäre – ohne Taktstriche findet homr die Notenzeilen nicht
                gap = _last_predictions.get("gap")
                if gap and unit > 1.3 * gap:
                    unit = 1.1 * gap
                res = _orig_bars(lines, unit)
                _last_predictions["bars"] = list(res)  # Taktstriche für den Notensatz im Original-Layout
                return res

            hm.detect_bar_lines = _bars
            hm._vomblatt_stash = True
        _last_predictions.clear()
        # Nachbarseite vorher abschneiden; Koordinaten danach wieder aufs ganze Foto beziehen
        page_path, page_dx = image_path, 0
        try:
            page_path, page_dx = _crop_main_page(image_path)
        except Exception as e:
            print("Seite zuschneiden:", e, file=sys.stderr)
        stufe("vorbereiten")
        multi_staffs, image, debug, title_future, _, page_map = detect_staffs_in_image(page_path, config)
        if page_dx:
            def to_input_image(pt, _m=page_map, _dx=page_dx):
                x, y = _m(pt)
                return x + _dx, y
        else:
            to_input_image = page_map
        multi_staffs = repair_systems(debug, multi_staffs)
        try:
            multi_staffs = _main_page(multi_staffs, float(image.shape[1]))
        except Exception as e:  # im Zweifel alles behalten
            print("Seite:", e, file=sys.stderr)
        if progress is not None:
            try:
                progress.overlay(_overlay(multi_staffs, to_input_image))
            except Exception as e:  # Anzeige ist Beiwerk – Erkennung nie daran scheitern lassen
                print("Overlay:", e, file=sys.stderr)
            _notes_state.update(tab=_im_foto("tab", to_input_image), griff=_im_foto("griff", to_input_image), image=image_path, staffs=multi_staffs, map=to_input_image, druck_da=threading.Event(), noten=None, noten_da=threading.Event())
            _nebenher(progress)
        transformer_config = Config()
        transformer_config.use_gpu_inference = False
        transformer_config.use_coreml_encoder = False
        stufe("Notenzeilen")
        _mem("vor Notenlesen")
        try:
            import vomblatt_schaerfe

            image = vomblatt_schaerfe.schaerfen(image)
        except Exception as e:
            print("Schärfen:", e, file=sys.stderr)
        stufe("schaerfen")
        result_staffs = parse_staffs(
            debug, multi_staffs, image, selected_staff=-1, config=transformer_config,
            page_to_input_image=to_input_image,
        )
        stufe("lesen")
        quer = _quer(result_staffs, multi_staffs, to_input_image, inherited_time is not None)
        if quer is not None:
            stufe("Quer-Leser")
            if progress is not None:
                for art in ("pedals", "hairpins"):
                    _notes_state[art].holen()
                _notes_state["noten_da"].set()
            cb("WRITE", 0, 0)
            return quer
        if progress is not None:
            _nachher(orig_path, with_notes)
        if progress is not None:
            _notes_state["pedals"].holen()   # liest auch die Einzelzeichen
        _correct(result_staffs, multi_staffs, to_input_image, _notes_state.get("blatt") if progress is not None else None, _notes_state.get("funde"))
        if progress is not None:
            _notes_state["noten"] = result_staffs
            _notes_state["noten_da"].set()
            _notes_state["hairpins"].holen()
        title = ""
        try:
            if title_future is not None:
                title = title_future.result(1) or ""
        except Exception:
            title = ""
        cb("WRITE", 0, 0)
        # Taktart der vorigen Seite („12/8“): gilt, wenn diese Seite ohne eigene Taktart beginnt
        inherited = None
        if inherited_time and "/" in str(inherited_time):
            b, t = str(inherited_time).split("/", 1)
            inherited = [(b.strip(), t.strip())] * len(result_staffs)
        stufe("nachbessern")
        _mem("nach Notenlesen")
        text = _write_xml(result_staffs, multi_staffs, title, inherited)
        try:
            debug.clean_debug_files_from_previous_runs()
        except Exception:
            pass
        stufe("schreiben")
        return text
    finally:
        sys.stderr = old_err
