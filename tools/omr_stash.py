"""Erkennung am PC in zwei Teilen, damit sich Änderungen an der Nachbearbeitung in Sekunden am ganzen Bestand prüfen lassen.

omr_stash.py lesen <ordner> <bild> …      einmal langsam: alles, was homr liefert, in <ordner>/<bild>.stash ablegen
omr_stash.py weiter <ordner> <ziel> …     schnell: Nachbesserung, MusicXML, Pedal, Gabeln, Zeichen aus den Stashes nach <ziel>/<bild>.xml/.json
Modelle: tools/_homr/models oder Umgebungsvariable HOMR_MODELS."""
import copy
import glob
import json
import os
import pickle
import sys
import time

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(root, "app", "src", "main", "python"))
import numpy as np  # noqa: E402
import vomblatt_omr as v  # noqa: E402
import vomblatt_zeichen  # noqa: E402

v.vomblatt_zeichen = vomblatt_zeichen

MODELS = os.environ.get("HOMR_MODELS") or os.path.join(root, "tools", "_homr", "models")


class Karte:
    """to_input_image als Tabelle (alle 8 Punkte, dazwischen linear)."""
    def __init__(self, fn, w, h, step=8):
        self.step = step
        self.t = np.array([[fn((float(x), float(y))) for x in range(0, w + 2 * step, step)] for y in range(0, h + 2 * step, step)], float)

    def __call__(self, p):
        x, y = float(p[0]) / self.step, float(p[1]) / self.step
        i = int(np.clip(y, 0, self.t.shape[0] - 2)); j = int(np.clip(x, 0, self.t.shape[1] - 2))
        a, b = x - j, y - i
        r = (self.t[i, j] * (1 - a) + self.t[i, j + 1] * a) * (1 - b) + (self.t[i + 1, j] * (1 - a) + self.t[i + 1, j + 1] * a) * b
        return float(r[0]), float(r[1])


def lesen(ziel, bilder):
    os.makedirs(ziel, exist_ok=True)
    orig = v._correct
    now = {}

    def merken(result, multi, tomap, *rest):
        pred = v._last_predictions["p"]
        h, w = pred.preprocessed.shape[:2]
        felder = {k: (np.packbits(np.asarray(a) > 0), a.shape) if k != "preprocessed" else a for k, a in vars(pred).items() if hasattr(a, "shape")}
        with open(now["out"], "wb") as f:
            pickle.dump({"result": result, "multi": multi, "map": Karte(tomap, w, h), "pred": felder, "klasse": type(pred),
                         "last": {k: x for k, x in v._last_predictions.items() if k != "p"}}, f, protocol=4)
        orig(result, multi, tomap, *rest)

    v._correct = merken
    for b in bilder:
        t = time.time()
        now["out"] = os.path.join(ziel, os.path.basename(b) + ".stash")
        if os.path.exists(now["out"]):
            continue
        try:
            v.recognize(b, MODELS)
            print(os.path.basename(b), round(time.time() - t, 1), "s", file=sys.__stdout__, flush=True)
        except Exception as e:
            print(os.path.basename(b), "FEHLER", e, file=sys.__stdout__, flush=True)


def laden(pfad):
    """Stash wieder in vomblatt_omr einsetzen; liefert (result, multi, karte)."""
    import types

    v._compat()
    v.configure(MODELS)
    v._patch_ties()
    sys.modules["__main__"].Karte = Karte  # geschrieben hat sie dieses Skript als Hauptprogramm
    with open(pfad, "rb") as f:
        d = pickle.load(f)
    p = types.SimpleNamespace(**{k: a if k == "preprocessed" else np.unpackbits(a[0])[:int(np.prod(a[1]))].reshape(a[1]) for k, a in d["pred"].items()})
    v._last_predictions.clear()
    v._last_predictions.update(d["last"], p=p)
    return d["result"], d["multi"], d["map"]


def weiter(quelle, ziel, nur=()):
    os.makedirs(ziel, exist_ok=True)
    for f in sorted(glob.glob(os.path.join(quelle, "*.stash"))):
        name = os.path.basename(f)[:-6]
        if nur and not any(n in name for n in nur):
            continue
        result, multi, karte = laden(f)
        fund = {}
        blatt = v._zeichenblatt(multi, karte)
        zeichen = v.vomblatt_zeichen.lesen(blatt)
        for art, fn in (("pedals", lambda a, b: v._pedale(a, b, blatt, zeichen)), ("signs", lambda a, b: v._detect_signs(a, b, blatt, zeichen) + v._tempozeichen(blatt)), ("hairpins", v._detect_hairpins)):
            fund[art] = fn(multi, karte)
        erbt = dict(e.split("=") for e in os.environ.get("GEERBT", "").split(",") if e).get(name.split(".")[0])   # „p04=3/4,p07=3/8“
        v._geerbt["takt"] = erbt
        v._correct(result, multi, karte, blatt, zeichen)
        open(os.path.join(ziel, name + ".xml"), "w", encoding="utf8").write(v._write_xml(result, multi, "", [tuple(erbt.split("/"))] * len(result) if erbt else None))
        json.dump(fund, open(os.path.join(ziel, name + ".json"), "w", encoding="utf8"))


if __name__ == "__main__":
    if sys.argv[1] == "lesen":
        lesen(sys.argv[2], sys.argv[3:])
    else:
        weiter(sys.argv[2], sys.argv[3], sys.argv[4:])
