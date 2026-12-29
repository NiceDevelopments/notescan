"""Mischt die Klänge der App ab: rechnet echte Stücke mit jedem Instrument wie PianoEngine (ohne Hall) und misst die Lautheit –
über Kopfhörer und durch einen nachgebildeten Handy-Lautsprecher. Daraus kommt `assets/levels.txt`: ein Faktor je Aufnahme, mit dem jeder Ton
jedes Instruments bei gleichem Anschlag gleich laut klingt (Verlauf über die Tonhöhe wie beim Flügel). Zeigt außerdem das Verhältnis
Melodie : Bass : Akkorde und die Werte für Sounds.bandMix.

Noten schreiben:  Ordner <Zwischenspeicher>/mix anlegen, dann ./gradlew testDebugUnitTest --tests "*AccompanimentTest"
Aufruf:           python tools/mix_levels.py <ordner mix> [schreiben]      „schreiben“: levels.txt neu berechnen, danach nochmals ohne aufrufen;
                  die letzten Zeilen gehören nach Instrument.kt.
Weitere Stücke (score.json) in <ordner mix>/stuecke zählen mit.
"""
import functools
import pathlib
import re
import subprocess
import sys
from collections import defaultdict
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from scipy.signal import butter, sosfilt

from build_guitar_samples import SR
from build_instrument_samples import OUT

KT = pathlib.Path(__file__).parent.parent / "app/src/main/java/com/nicedevelopments/vomblatt/model/Instrument.kt"
SECONDS, BPM = 20, 90
STEREO = ("piano",)
LOW_BAND = ("steel", "electric", "epiano")  # E-Bass, sonst Kontrabass


def instruments():
    out = {}
    for m in re.finditer(r'^    [A-Z]+\("(\w+)", (\d+), (\d+), (\d+)\.\.(\d+)(.*?)\)[,;]', KT.read_text(encoding="utf-8"), re.M):
        if m[1] == "drums":
            continue  # eigene Pegel, siehe build_drum_samples.py
        damp = re.match(r", ([\d.]+)", m[6])
        out[m[1]] = dict(lo=int(m[4]), hi=int(m[5]), damp=float(damp[1]) if damp else 0.13, held="held = true" in m[6],
                         layers=3 if "layers = 3" in m[6] else 1)
    return out


INST = instruments()
LEVELS = {l.split()[0]: float(l.split()[1]) for l in open(OUT / "levels.txt")} if (OUT / "levels.txt").exists() and "schreiben" not in sys.argv else {}
RING = 0.4  # wie Sounds.bandMix
MASTER, DYNAMIC_DB = 0.7, 0.11  # wie PianoEngine
LOOPS = {l.split()[0]: tuple(map(int, l.split()[1:])) for l in open(OUT / "loops.txt") if l.strip()}


@functools.lru_cache(None)
def sample(inst, root, layer):
    """Aufnahme in Stereo (Frames × 2). Der Flügel ist breit aufgenommen: Zu Mono gemischt löschen sich Teile aus und er mäße 3 dB zu leise."""
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", str(OUT / inst / f"{root}_{layer}.ogg"), "-ar", str(SR), "-f", "f32le", "-"], check=True, capture_output=True).stdout
    x = np.frombuffer(raw, np.float32).astype(float)
    return x.reshape(-1, 2) if inst in STEREO else np.stack([x, x], 1)


def layers(inst, vel):
    if INST[inst]["layers"] == 1:
        return [("m", 1)]
    return [("p", 1)] if vel <= 45 else [("p", 1 - (vel - 45) / 35), ("m", (vel - 45) / 35)] if vel <= 80 else \
        [("m", 1 - (vel - 80) / 32), ("f", (vel - 80) / 32)] if vel <= 112 else [("f", 1)]


def note(inst, midi, vel, seconds, only=None):
    """Ein Ton wie PianoEngine.startNote; [only]: nur diese Anschlagstufe."""
    i = INST[inst]
    root = i["lo"] + int((min(max(midi, i["lo"]), i["hi"]) - i["lo"]) / 3 + 0.5) * 3
    n = int((seconds + i["damp"] * 6) * SR)
    pos = np.arange(n) * 2 ** ((midi - root) / 12)
    if i["held"]:
        a, b = LOOPS[f"{inst}/{root}"]
        pos = np.where(pos < b, pos, a + (pos - a) % (b - a))
    y = np.zeros((n, 2))
    for layer, w in [(only, 1)] if only else layers(inst, vel):
        x = sample(inst, root, layer)
        y += w ** 0.5 * LEVELS.get(f"{inst}/{root}_{layer}", 1) * np.stack([np.interp(pos, np.arange(len(x)), x[:, c], right=0) for c in ((0, 1) if inst in STEREO else (0, 0))], 1)
    k = int(seconds * SR)
    y[k:] *= np.exp(-np.arange(n - k) / SR / i["damp"])[:, None]
    return y * MASTER * 10 ** ((vel - 70) * DYNAMIC_DB / 20)


def phone(x):
    """Handy-Lautsprecher: unter etwa 350 Hz 12 dB je Oktave weniger."""
    return sosfilt(butter(2, 350, "high", fs=SR, output="sos"), x, axis=0)


def shelf(f, gain, q):
    a, w = 10 ** (gain / 40), 2 * np.pi * f / SR
    al, c, r = np.sin(w) / (2 * q), np.cos(w), 2 * a ** 0.5
    b = np.array([a * ((a + 1) + (a - 1) * c + r * al), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - r * al)])
    d = np.array([(a + 1) - (a - 1) * c + r * al, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - r * al])
    return np.append(b, d) / d[0]


def highpass(f, q):
    w = 2 * np.pi * f / SR
    al, c = np.sin(w) / (2 * q), np.cos(w)
    return np.array([(1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al]) / (1 + al)


K = np.array([shelf(1681.97, 3.99984, 0.70718), highpass(38.1355, 0.50033)])


def lufs(x):
    """Lautheit nach EBU R128, links und rechts nach Leistung gemittelt (mono = gleich laut wie beide Seiten gleich)."""
    e = (sosfilt(K, x, axis=0) ** 2).mean(1)
    n, hop = int(0.4 * SR), int(0.1 * SR)
    s = np.concatenate([[0], np.cumsum(e)])
    at = np.arange(0, max(1, len(e) - n + 1), hop)
    p = (s[np.minimum(at + n, len(e))] - s[at]) / n + 1e-12
    db = lambda v: 10 * np.log10(v) - 0.691
    p = p[db(p) > -70] if (db(p) > -70).any() else p
    return float(db(p[db(p) > db(p.mean()) - 10].mean()))


def both(x):
    """Lautheit über Kopfhörer und am Handy."""
    return lufs(x), lufs(phone(x))


def render(path):
    """Spuren je Rolle: main, chords, bass."""
    piece, inst, kind, _ = pathlib.Path(path).name.split(".")
    tick = 60 / BPM / 24
    out = defaultdict(lambda: np.zeros((SECONDS * SR, 2)))
    for line in open(path):
        t, length, midi, vel, staff, delay = map(int, line.split())
        at = t * tick + delay / 1000
        if at >= SECONDS - 0.05:
            continue
        role = "bass" if staff == 101 else "chords" if staff == 100 else "main"
        if role == "bass" and (kind, inst) not in (("broken", "steel"), ("broken", "piano")):
            continue  # der Bass ist überall derselbe
        y = note(("bass" if inst in LOW_BAND else "doublebass") if role == "bass" else inst, midi, vel, length * tick)
        i = int(at * SR)
        e = min(SECONDS * SR, i + len(y))
        out[role][i:e] += y[:e - i]
    return piece, inst, kind, {r: both(x) for r, x in out.items()}


def tones(inst):
    """Lautheit jeder Aufnahme als kurzer Ton: (Ton, Stufe, Mittel aus Kopfhörer und Handy)."""
    i = INST[inst]
    out = []
    for layer in "pmf" if i["layers"] == 3 else "m":
        for m in range(i["lo"], i["hi"] + 1, 3):
            x = np.tile(np.append(note(inst, m, 70, 0.5, layer)[:int(0.6 * SR)], np.zeros((int(0.05 * SR), 2)), 0), (4, 1))
            out.append((m, layer, float(np.mean(both(x)))))
    return inst, out


def write(pool, files):
    """Erst jeden Ton auf den Verlauf des Flügels, dann jedes Instrument im Spiel auf dessen Lautheit."""
    got = dict(pool.map(tones, INST))
    line = np.polyfit(*zip(*[(m, v) for m, l, v in got["piano"] if l == "m"]), 2)
    want = lambda m: min(np.polyval(line, m), np.polyval(line, 60))
    gain = {f"{i}/{m}_{l}": want(m) - v for i, t in got.items() for m, l, v in t}
    for i, t in got.items():
        mid = np.median([gain[f"{i}/{m}_{l}"] for m, l, _ in t])
        for m, l, _ in t:
            gain[f"{i}/{m}_{l}"] = float(np.clip(gain[f"{i}/{m}_{l}"], mid - 9, mid + 9))
    save(gain)
    print("Töne angeglichen, Verlauf Flügel", [round(want(m), 1) for m in range(24, 109, 12)])
    offset = {}
    res = list(pool.map(played, [f for f in files if ".main." in f.name], chunksize=4))
    ref = {p: v for p, i, v in res if i == "piano"}
    for i in INST:
        offset[i] = float(np.median([np.subtract(v, ref[p]).mean() for p, x, v in res if x == i and min(v) > -60]))
    save({k: g - offset[k.split("/")[0]] for k, g in gain.items()})
    print("Instrumente im Spiel nachgezogen (dB):", {k: round(-v, 1) for k, v in offset.items()})


def save(gain):
    drums = "".join(l for l in open(OUT / "levels.txt") if l.startswith("drums/"))
    (OUT / "levels.txt").write_text("".join(f"{k} {10 ** (g / 20):.3f}\n" for k, g in gain.items()) + drums, encoding="utf-8", newline="\n")


def played(f):
    global LEVELS
    LEVELS = {l.split()[0]: float(l.split()[1]) for l in open(OUT / "levels.txt")}
    piece, inst, _, v = render(f)
    return piece, inst, v["main"]


def main():
    files = sorted(pathlib.Path(sys.argv[1]).glob("*.txt"))
    with ProcessPoolExecutor(5) as pool:
        if "schreiben" in sys.argv:
            return write(pool, files)
        got = list(pool.map(render, files, chunksize=4))
        for inst, t in pool.map(tones, INST):
            mid = np.array([v for *_, v in t])
            print(f"{inst:12s} Töne {np.median(mid):6.1f} dB, Spanne {np.ptp(mid):4.1f}")
    print("\nHauptstimme gegen Klavier (dB, Kopfhörer / Handy)")
    for inst in INST:
        d = np.array([v["main"] for p, x, k, v in got if x == inst and k == "main" and "main" in v and min(v["main"]) > -60])
        r = np.array([[*next(v["main"] for p2, x2, k2, v in got if p2 == p and x2 == "piano" and k2 == "main")] for p, x, k, v in got
                      if x == inst and k == "main" and "main" in v and min(v["main"]) > -60])
        diff = d - r
        off = np.median(diff.mean(axis=1))
        print(f"  {inst:12s} {diff[:, 0].mean():+5.1f} / {diff[:, 1].mean():+5.1f}   Stücke {diff.mean(axis=1).round(1)}   Median {off:+.1f} dB")
    # Schätzung aus den Noten (Sounds.bandMix) gegen die Messung
    power = dict(pool_power(files))
    level = {(p, i, k, r): np.array(v) for p, i, k, vs in got for r, v in vs.items() if min(v) > -60}
    ref = lambda p: level[p, "piano", "main", "main"]
    base = lambda p: power[p, "piano", "main", "main"]
    held = float(np.median([(level[q] - ref(q[0])).mean() - (power[q] - base(q[0])) for q in level if q[2] == "main" and INST[q[1]]["held"]]))
    print(f"\nHELD = {10 ** (held / 10):.2f}")
    print("Begleitung gegen das Klavier (dB, Kopfhörer / Handy) ohne Anpassung, Abweichung von der Schätzung: Mittelwert (= BAND_DB) ± Streuung")
    found = {}
    for role in ("chords", "bass"):
        for inst in INST:
            for kind in ("broken", "full"):
                q = [k for k in level if k[1:] == (inst, kind, role)]
                if not q:
                    continue
                m = np.median([level[k] - ref(k[0]) for k in q], axis=0)
                rest = [(level[k] - ref(k[0])).mean() - (power[k] + (held if role == "chords" and INST[inst]["held"] else 0) - base(k[0])) for k in q]
                found[role, inst, kind] = np.median(rest)
                print(f"  {role:6s} {inst:12s} {kind:6s} {m[0]:+5.1f} / {m[1]:+5.1f}   {np.median(rest):+5.1f} ± {np.std(rest):.1f}")
    print("\nFür Instrument.kt:")
    print(", ".join(f"Instrument.{i.upper()} to ({found['chords', i, 'broken']:.1f} to {found['chords', i, 'full']:.1f})" for i in INST if ("chords", i, "full") in found))
    print(f"E_BASS_DB = {found['bass', 'steel', 'broken']:.1f}, DOUBLE_BASS_DB = {found['bass', 'piano', 'broken']:.1f}")


def pool_power(files):
    """Geschätzte Lautheit je Datei und Rolle wie Sounds.bandMix: Anschlag und Dauer, angeschlagene Töne verklingen in RING Sekunden."""
    tick = 60 / BPM / 24
    for f in files:
        piece, inst, kind, _ = f.name.split(".")
        out = defaultdict(float)
        for line in open(f):
            t, length, _, vel, staff, _ = map(int, line.split())
            if t * tick < SECONDS:
                role = "bass" if staff == 101 else "chords" if staff == 100 else "main"
                d = min(length * tick, SECONDS - t * tick)
                out[role] += 10 ** (vel * DYNAMIC_DB / 10) * (d if role != "bass" and INST[inst]["held"] else RING * (1 - np.exp(-d / RING)))
        for role, x in out.items():
            yield (piece, inst, kind, role), 10 * np.log10(x)


if __name__ == "__main__":
    main()
