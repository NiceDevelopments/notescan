"""
Anbindung des eigenen Rechenkerns (src/main/cpp → libnetz.so) an homr: die drei Bildnetze (Segmentierung, Encoder, Decoder)
und zwei Bildfunktionen (Morphologie mit großen Kernen, Weichzeichnen) laufen dort um ein Vielfaches schneller als über
ONNX Runtime bzw. OpenCV. Gewichte: *.netz (tools/make_netz.py, aus denselben Modellen).

Gibt es die Bibliothek nicht (PC), bleibt alles beim Alten: homr rechnet mit onnxruntime, cv2 mit OpenCV.
Auf dem Handy gibt es keinen anderen Weg mehr (ONNX Runtime ist seit 0.1.12 nicht mehr in der App).
Vergleich in der Testfassung: Datei „no_bild“ im App-Ordner schaltet die Bildfunktionen ab, „netz_genau“ rechnet mit 32 Bit.
"""
import ctypes as C
import os
import sys
import threading
import time

_DATEIEN = {
    "paare": "staff_relations_pdmx2-cc40992a36690003f7ed2bebe197016f19242fa6.netz",
    "stuecke": "staff_pieces_h1-165e413e0edb2d8d2486e2bface8f345e6641ec9.netz",
    "segnet": "segnet_308-3296ccd40960f90ca6ab9c035cca945675d30a0f.netz",
    "encoder": "encoder_566-ccd1cb311c368b5711dd238d2464c615397a3f2b.netz",
    "decoder": "decoder_566-ccd1cb311c368b5711dd238d2464c615397a3f2b.netz",
}
_lib = None
_ordner = ""
_netze = {}
_sperre = threading.Lock()
zeiten = {}  # Schritt → Sekunden der laufenden Seite (Protokoll der Testfassung)


def _aus(name):
    return os.path.exists(os.path.join(os.environ.get("HOME", ""), name))


def _genau(name):
    """Vergleich in der Testfassung: Datei „netz_genau“ (leer = alle Netze, sonst Namen) → 32 statt 16 Bit."""
    try:
        with open(os.path.join(os.environ.get("HOME", ""), "netz_genau")) as f:
            t = f.read()
        return not t.strip() or name in t
    except OSError:
        return False


# Priorität (Unix „nice“, 0 = wie die Oberfläche) der Nebenarbeiten und der Netze: Die Texterkennung und homrs eigene Schritte
# laufen vor, gemessen am Pixel 7a kommt so alles zusammen am frühesten an
NEBENHER, NETZE = 10, 5


def leise(nice):
    """Priorität des laufenden Fadens senken."""
    try:
        os.setpriority(os.PRIO_PROCESS, threading.get_native_id(), nice)
    except Exception:
        pass


def lib():
    """Die Bibliothek oder None (PC, fremde Architektur)."""
    global _lib
    if _lib is None:
        _lib = False
        try:
            from java import jclass  # noqa: F401  (nur in der App)

            b = C.CDLL("libnetz.so")
            p, i, l64 = C.c_void_p, C.c_int, C.c_int64
            for name, res, args in (
                ("netz_open", p, [i, l64, l64, i, i, i]), ("netz_close", None, [p]), ("netz_halb", i, [p]), ("netz_kacheln", i, [i, i]),
                ("netz_segment", i, [p, p, i, i, p, i, i]), ("netz_merge", None, [p, i, i, p]), ("netz_encode", i, [p, p, p]),
                ("netz_klein", i, [p, i, p, p, i, i, i, p]), ("netz_decode", i, [p, i, p, i, i, i, p, p, p, p, p]),
                ("bild_morph", None, [p, p, i, i, p, i, i]), ("bild_weich", None, [p, p, i, i, p, i, p, i]),
                ("bild_vergleich", None, [p, i, i, p, i, p]), ("bild_abgleich", None, [p, p, p, l64]),
            ):
                f = getattr(b, name)
                f.restype, f.argtypes = res, args
            _lib = b
        except Exception as e:
            print("Rechenkern nicht verfügbar:", e, file=sys.stderr)
    return _lib or None


def _z(a):
    return a.ctypes.data_as(C.c_void_p)


class _Uhr:
    def __init__(self, name):
        self.name = name

    def __enter__(self):
        self.t = time.monotonic()

    def __exit__(self, *a):
        zeiten[self.name] = zeiten.get(self.name, 0.0) + time.monotonic() - self.t


class Stufen:
    """Zeit je Abschnitt mitschreiben: stage("Name") nach dem Abschnitt."""

    def __init__(self, gruppe):
        self.gruppe, self.t = gruppe, time.monotonic()

    def __call__(self, name):
        melden()
        n = time.monotonic()
        key = self.gruppe + ": " + name
        zeiten[key] = zeiten.get(key, 0.0) + n - self.t
        self.t = n


def zeiten_text():
    t = ", ".join("%s %.2f" % kv for kv in zeiten.items())
    zeiten.clear()
    return t


# --- Netze -----------------------------------------------------------------------------------------------------------


def _netz(name):
    if name not in _netze:
        t = threading.Thread(target=lambda: (leise(NETZE), _netz_(name)))
        t.start()
        t.join()
    return _netze[name]


def _netz_(name):
    """Netz öffnen (einmal; Gewichte werden dabei umsortiert in den Speicher geladen) – None, wenn es nicht geht."""
    with _sperre:
        if name not in _netze:
            z = None
            b = lib()
            if b is not None:
                try:
                    pfad = os.path.join(_ordner, _DATEIEN[name])
                    if pfad.startswith("asset:"):
                        from java import jclass

                        fd, start, laenge = (int(v) for v in jclass("com.nicedevelopments.vomblatt.recognize.ModelFiles").open(pfad[6:]))
                    else:
                        fd, start, laenge = os.open(pfad, os.O_RDONLY), 0, os.path.getsize(pfad)
                    try:
                        with _Uhr("laden"):
                            kerne = os.cpu_count() or 2
                            # Ältere Prozessoren (Mate 9) haben vier gleich schnelle Kerne: Dort lesen drei Fäden je einen Teil der Zeilen,
                            # und beim Segmentieren helfen auch die kleinen Kerne mit
                            alt = {"decoder": 3 if kerne >= 8 else 2, "segnet": kerne}.get(name, 0)
                            z = b.netz_open(fd, start, laenge, 1 if name == "decoder" else min(4, kerne), alt, 1 if _genau(name) else 0)
                    finally:
                        os.close(fd)
                except Exception as e:
                    print("Rechenkern:", name, e, file=sys.stderr)
            _netze[name] = z
        return _netze[name]


def vorladen():
    """Beim Öffnen der Kamera: Netze schon einmal laden, damit die Erkennung sofort beginnen kann."""
    for name in _DATEIEN:
        _netz(name)


def schliessen(*namen):
    with _sperre:
        for name in namen or tuple(_DATEIEN):
            z = _netze.pop(name, None)
            if z:
                lib().netz_close(z)


def _segmentieren(orig):
    import numpy as np

    def inference(image_org, use_gpu_inference, batch_size, step_size, win_size):
        z = _netz("segnet") if step_size == 320 and win_size == 320 and image_org.ndim == 2 else None
        if z is None:
            return orig(image_org, use_gpu_inference, batch_size, step_size, win_size)
        b = lib()
        img = np.ascontiguousarray(image_org, np.uint8)
        h, w = img.shape
        n = b.netz_kacheln(h, w)
        klassen = np.empty(n * 320 * 320, np.uint8)
        with _Uhr("segnet"):
            for k in range(0, n, 12):
                melden()
                if b.netz_segment(z, _z(img), h, w, _z(klassen), k, min(n, k + 12)):
                    raise RuntimeError("Segmentierung")
            out = np.empty((h, w), np.uint8)
            b.netz_merge(_z(klassen), h, w, _z(out))
            stems_rests, notehead, clefs_keys, staff, symbols = ((out == c).astype(np.uint8) for c in (1, 2, 3, 4, 5))
        return staff, symbols, stems_rests, notehead, clefs_keys

    return inference


def _einordnen(rel):
    """homr.staff_relations: Wahrscheinlichkeit je Paar benachbarter Zeilen."""
    import numpy as np

    class StaffRelationModel(rel.StaffRelationModel):
        def __init__(self, path):
            self.z = _netz("stuecke" if "staff_pieces" in path else "paare")
            if self.z is None:
                super().__init__(path)

        def predict(self, crops, feats=None):
            if self.z is None or len(crops) == 0:
                return super().predict(crops, feats)
            x = np.ascontiguousarray(crops, np.float32)
            m = np.zeros((len(x), 0), np.float32) if feats is None else np.ascontiguousarray(feats, np.float32)
            out = np.empty(len(x) * 8, np.float32)
            with _Uhr("einordnen"):
                k = lib().netz_klein(self.z, len(x), _z(x), _z(m), m.shape[1], x.shape[2], x.shape[3], _z(out))
            if k <= 0:
                raise RuntimeError("Notenzeilen einordnen")
            logits = out[:len(x) * k].reshape(len(x), k)
            exp = np.exp(logits - logits.max(axis=1, keepdims=True))
            return exp / exp.sum(axis=1, keepdims=True)

    return StaffRelationModel


_melder = [None]


def melder(fn):
    """[fn] wird während langer Rechnungen regelmäßig aufgerufen und wirft, wenn der Nutzer abgebrochen hat."""
    _melder[0] = fn


def melden():
    if _melder[0] is not None:
        _melder[0]()


def _alle_zeilen(orig, sp):
    """
    homrs parse_staffs liest Zeile für Zeile: gerade ziehen, Encoder, Decoder. Hier in drei Schritten über alle Zeilen –
    der Decoder liest sie gemeinsam (ein Gang durch den Speicher für alle). Der Aufbau bleibt homrs eigener: ein erster
    Durchlauf sammelt nur, welche Zeilen in welcher Reihenfolge drankommen, der letzte setzt die Ergebnisse ein.
    """
    import numpy as np
    from homr.simple_logging import eprint
    from homr.transformer import staff2score as s2s
    from homr.transformer.vocabulary import EncodedSymbol, is_upper_or_has_no_position

    def parse_staffs(debug, staffs, image, config, selected_staff=-1, page_to_input_image=sp.identity):
        ze, zd = _netz("encoder"), _netz("decoder")
        if ze is None or zd is None or debug.debug or selected_staff >= 0:
            return orig(debug, staffs, image, config, selected_staff, page_to_input_image)
        b = lib()
        eins = sp.parse_staff_image
        auftraege = []

        def sammeln(debug_, index, staff, image_, regions, config_, karte=sp.identity):
            auftraege.append((index, staff, image_, regions, karte))
            return [EncodedSymbol("newline")]

        sp.parse_staff_image = sammeln
        try:
            orig(debug, staffs, image, config, selected_staff, page_to_input_image)
        finally:
            sp.parse_staff_image = eins
        n = len(auftraege)
        ctx = np.empty((n, 1280, 512), np.float32)
        fertig = [None] * n
        bereit = [threading.Event() for _ in range(n)]

        def richten():
            for k, (index, staff, image_, regions, _k) in enumerate(auftraege):
                try:
                    bild, st, karte = sp.prepare_staff_image(debug, index, staff, image_, regions=regions)
                    fertig[k] = (s2s._transform(image=bild), st, karte)
                except BaseException as e:  # im Hauptfaden wieder werfen
                    fertig[k] = e
                bereit[k].set()

        # Drei Arbeiten hintereinander versetzt: gerade ziehen (ein Kern) → Encoder (vier) → Decoder (ein Kern; mehr Fäden
        # belegen dort vier Kerne und sparen kaum Zeit). Jeder nimmt sich eine Zeile, sobald der Vorgänger sie fertig hat.
        faden = threading.Thread(target=richten, daemon=True)
        faden.start()
        tok = np.empty((n, 608, 6), np.int32)
        ort = np.empty((n, 608, 2), np.float32)
        laenge = np.zeros(n, np.int32)
        abbruch, da = np.zeros(1, np.int32), np.zeros(1, np.int32)
        rc = [None]

        def lesen():
            leise(NETZE)
            with _Uhr("decoder"):
                rc[0] = b.netz_decode(zd, n, _z(ctx), 1, 0, int(config.eos_token), _z(tok), _z(ort), _z(laenge), _z(abbruch), _z(da))

        leser = threading.Thread(target=lesen, daemon=True)
        leser.start()
        try:
            for k in range(n):
                with _Uhr("warten"):
                    bereit[k].wait()
                if isinstance(fertig[k], BaseException):
                    raise fertig[k]
                eprint("Running TrOmr inference on staff image", auftraege[k][0])
                melden()
                x = np.ascontiguousarray(fertig[k][0], np.float32)
                with _Uhr("encoder"):
                    if b.netz_encode(ze, _z(x), _z(ctx[k])):
                        raise RuntimeError("Encoder")
                da[0] = k + 1
            while leser.is_alive():
                leser.join(0.08)
                melden()
        finally:
            abbruch[0] = 1
            leser.join()
        if rc[0]:
            raise RuntimeError("Decoder")
        inv = [{v: k for k, v in t.items()} for t in (
            config.rhythm_vocab, config.pitch_vocab, config.lift_vocab, config.position_vocab, config.articulation_vocab, config.slur_vocab)]
        ergebnis = {}
        for k, (index, _s, _i, _r, zur_seite) in enumerate(auftraege):
            _x, st, karte = fertig[k]
            zeichen = []
            for j in range(int(laenge[k])):
                r, p, l, pos, a, s = (inv[q][int(tok[k, j, q])] for q in range(6))
                sym = EncodedSymbol(rhythm=r, pitch=p, lift=l, articulation=a, slur=s, position=pos, coordinates=ort[k, j].reshape(1, 1, 2).copy())
                zeichen.append(sym)
            if not st.is_grandstaff:
                zeichen = [z for z in zeichen if is_upper_or_has_no_position(z.position)]
            for z in zeichen:
                mitte = sp._get_symbol_center(z)
                if mitte is not None:
                    z.image_coordinates = zur_seite(karte(mitte))
            ergebnis[index] = zeichen

        def einsetzen(debug_, index, *a, **k):
            return ergebnis[index]

        sp.parse_staff_image = einsetzen
        try:
            return orig(debug, staffs, image, config, selected_staff, page_to_input_image)
        finally:
            sp.parse_staff_image = eins

    return parse_staffs


def netze_einsetzen(ordner):
    """Vor dem ersten Lauf: homr auf den Rechenkern umstellen (nur in der App)."""
    global _ordner
    _ordner = ordner
    if lib() is None or os.environ.get("VOMBLATT_ORIGINAL"):
        return
    import homr.segmentation.inference_segnet as seg
    import homr.staff_parsing as sp
    import homr.staff_relations as rel

    if getattr(sp, "_netz_dran", False):
        return
    seg.inference = _segmentieren(seg.inference)
    rel.StaffRelationModel = _einordnen(rel)
    sp.parse_staffs = _alle_zeilen(sp.parse_staffs, sp)
    sp._netz_dran = True


# --- Bildfunktionen ----------------------------------------------------------------------------------------------------

_kerne = {}


def _halbe_breiten(kernel):
    """Kern als halbe Breite je Zeile, wenn jede Zeile ein mittiges Stück ist und er groß genug ist, dass es lohnt; sonst None."""
    import numpy as np

    k = np.asarray(kernel)
    key = (k.shape, k.tobytes())
    if key in _kerne:
        return _kerne[key]
    r = None
    if k.ndim == 2 and k.shape[0] % 2 and k.shape[1] % 2 and min(k.shape) >= 5 and not k.all():
        m = k.shape[1] // 2
        halb = np.full(k.shape[0], -1, np.int32)
        ok = True
        for y, zeile in enumerate(k != 0):
            n = int(zeile.sum())
            if n == 0:
                continue
            if n % 2 == 0 or not zeile[m - n // 2:m + n // 2 + 1].all():
                ok = False
                break
            halb[y] = n // 2
        if ok:
            r = halb
    _kerne[key] = r
    return r


def morph(src, kernel, erode):
    """dilate/erode – None, wenn dieser Fall OpenCV überlassen bleibt."""
    import numpy as np

    if src.dtype != np.uint8 or src.ndim != 2 or not src.size or kernel is None:
        return None
    halb = _halbe_breiten(kernel)
    if halb is None:
        return None
    a = np.ascontiguousarray(src)
    out = np.empty(a.shape, np.uint8)
    _lib.bild_morph(_z(a), _z(out), a.shape[0], a.shape[1], _z(halb), len(halb), 1 if erode else 0)
    return out


_gewichte = {}


def _gauss(orig, sigma):
    """OpenCVs ganzzahlige Gewichte (1/256) für diese Unschärfe – aus OpenCV selbst abgelesen (Antwort auf einen Punkt)."""
    import numpy as np

    if sigma not in _gewichte:
        r = (int(round(sigma * 6 + 1)) | 1) // 2 + 2
        c = 2 * r + 2
        a = np.zeros((3, 2 * c + 1), np.uint8)
        a[:, c] = 255
        g = orig(a, (0, 0), sigma)[1].astype(int)
        rechts, links = g[c:c + r + 1], g[c - r:c + 1][::-1]
        ok = bool((rechts == links).all()) and int(rechts[0] + 2 * rechts[1:].sum()) == 256
        _gewichte[sigma] = np.ascontiguousarray(rechts, np.uint16) if ok else None
    return _gewichte[sigma]


def weich(orig):
    import numpy as np

    def GaussianBlur(src, ksize, sigmaX, *args, **kwargs):
        if not args and not kwargs and tuple(ksize) == (0, 0) and sigmaX >= 3 and isinstance(src, np.ndarray) and src.dtype == np.uint8 and src.ndim == 2 and src.size:
            g = _gauss(orig, float(sigmaX))
            if g is not None:
                a = np.ascontiguousarray(src)
                out = np.empty(a.shape, np.uint8)
                _lib.bild_weich(_z(a), _z(out), a.shape[0], a.shape[1], _z(g), len(g) - 1, _z(g), len(g) - 1)
                return out
        return orig(src, ksize, sigmaX, *args, **kwargs)

    return GaussianBlur


def vergleich(vorlagen, muster):
    """Je Vorlage (Zeile) das größte Skalarprodukt mit einem der Muster (Zeilen); beide float32."""
    import numpy as np

    if bild_an():
        t, g = np.ascontiguousarray(vorlagen, np.float32), np.ascontiguousarray(muster, np.float32)
        best = np.empty(len(t), np.float32)
        _lib.bild_vergleich(_z(t), t.shape[0], t.shape[1], _z(g), len(g), _z(best))
        return best
    return (vorlagen @ muster.T).max(axis=1)


def abgleich(bild, papier):
    """Weißabgleich: Bild (Bytes) durch die geschätzte Papierhelligkeit teilen, 255 = Papier."""
    import numpy as np

    if bild_an():
        a, b = np.ascontiguousarray(bild), np.ascontiguousarray(papier)
        out = np.empty(a.shape, np.uint8)
        _lib.bild_abgleich(_z(a), _z(b), _z(out), a.size)
        return out
    return np.clip(bild.astype(np.float32) / np.maximum(papier, 1) * 255.0, 0, 255).astype(np.uint8)


_bilder = {}
_merken = [None]


def bild_lesen(orig):
    """cv2.imread mit Gedächtnis für das Foto der laufenden Seite: es wird sonst viermal entpackt (0,2 s je Mal)."""
    def imread(pfad, *args):
        if str(pfad) != _merken[0]:
            return orig(pfad, *args)
        try:
            st = os.stat(pfad)
            key = (str(pfad), args)
            stand = (st.st_mtime_ns, st.st_size)
        except (OSError, TypeError):
            return orig(pfad, *args)
        if not args:
            key = (key[0], (1,))  # Vorgabe: Farbe
        alt = _bilder.get(key)
        if alt is None or alt[0] != stand:
            a = orig(pfad, *args)
            if a is None:
                return None
            _bilder[key] = alt = (stand, a)
        return alt[1].copy()

    return imread


def bild_merken(pfad):
    """Foto der laufenden Seite (None: vergessen)."""
    _bilder.clear()
    _merken[0] = pfad and str(pfad)


_an = None


def bild_an():
    global _an
    if _an is None:
        _an = lib() is not None and not _aus("no_bild")
    return _an


def pruefen():
    """Selbstprobe in der App: Bildfunktionen gegen OpenCV auf Zufallsbildern; liefert die Zahl der Abweichungen."""
    import cv2
    import numpy as np

    rng = np.random.default_rng(5)
    falsch = 0
    od, oe, og = cv2._vb_orig
    for i in range(160):
        h, w = int(rng.integers(1, 260)), int(rng.integers(1, 330))
        art = i % 4
        a = rng.integers(0, 256, (h, w), np.uint8) if art == 0 else (rng.random((h, w)) < (0.01, 0.3, 0.9)[art - 1]).astype(np.uint8) * int(rng.integers(1, 256))
        k = int(rng.integers(2, 52)) * 2 + 1
        kern = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (k, k if i % 3 else int(rng.integers(2, 30)) * 2 + 1))
        p = 120
        for er in (False, True):
            m = morph(a, kern, er)
            gross = np.pad(a, p, constant_values=255 if er else 0)
            s = (oe if er else od)(gross, kern)[p:p + h, p:p + w]
            if m is None or not (m == s).all():
                falsch += 1
        sg = float(rng.uniform(3, 40))
        if not (weich(og)(a, (0, 0), sg) == og(a, (0, 0), sg)).all():
            falsch += 1
    b = np.repeat(np.arange(256, dtype=np.uint8)[None], 256, 0)
    if not (abgleich(b, b.T) == np.clip(b.astype(np.float32) / np.maximum(b.T, 1) * 255.0, 0, 255).astype(np.uint8)).all():
        falsch += 1
    t, g = rng.standard_normal((700, 576), np.float32), rng.standard_normal((9, 576), np.float32)
    if np.abs(vergleich(t, g) - (t @ g.T).max(axis=1)).max() > 1e-4:
        falsch += 1
    return falsch
