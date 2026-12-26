"""Bereitet Stahlsaitengitarre und E-Bass aus Metas „Meta-open-sound“ (CC0 1.0) für die App auf:
Kleinterz-Abstand wie beim Flügel, mono, 44,1 kHz, Anschlag bündig am Anfang, Stimmung ausgeglichen, Lautheit je Ton an den Flügel angeglichen (die
Rohaufnahmen springen von Ton zu Ton um bis zu 15 dB), sanft ausgeblendet,
als OGG Vorbis in app/src/main/assets/{steel,bass}/.

Quelle: https://github.com/facebookincubator/Meta-open-sound/releases (die „…-ogg.zip“), entpackt nach
<ordner>/steel, <ordner>/bass.
Aufruf:  python tools/build_guitar_samples.py <ordner> [--nur-messen]
Benötigt numpy und ffmpeg im PATH.
"""
import pathlib
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np

OUT = pathlib.Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets"
SR = 44100
NAMES = ["C", "Cs", "D", "Ds", "E", "F", "Fs", "G", "Gs", "A", "As", "B"]
GUITAR = [("LowE", 40), ("A", 45), ("D", 50), ("G", 55), ("B", 59), ("HighE", 64)]
BASS = [("E", 28), ("A", 33), ("D", 38), ("G", 43)]
# Instrument: Saiten, Grundtöne, Dateianfang, Anschlagstufe → Namensteil
SETS = {
    "steel": (GUITAR, range(40, 84, 3), "INSGuitarSteel", {"p": "Vel01", "m": "Vel02", "f": "Vel03"}),
    "bass": (BASS, range(28, 56, 3), "INSBassElectric", {"m": "Finger"}),
}


def read(path) -> np.ndarray:
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", str(path), "-ar", str(SR), "-ac", "1", "-f", "f32le", "-"],
                         check=True, capture_output=True).stdout
    return np.frombuffer(raw, np.float32)


def onset(x) -> int:
    """Beginn des Anschlags: 4 ms bevor die Hüllkurve ein Viertel ihrer ersten Spitze erreicht (Griffgeräusche davor zählen nicht)."""
    n = SR // 1000
    env = np.abs(x[:SR // 2 // n * n]).reshape(-1, n).max(axis=1)
    return max(0, int(np.argmax(env > 0.25 * env.max())) - 4) * n


def cents(x, midi) -> float:
    """Abweichung vom Sollton in Cent, aus den Obertönen 1–6 des ausklingenden Tons (0,3–2,3 s)."""
    s = x[int(0.3 * SR):int(2.3 * SR)]
    n = 1 << 19
    spec = np.abs(np.fft.rfft(s * np.hanning(len(s)), n))
    f0 = 440 * 2 ** ((midi - 69) / 12)
    got = []
    for h in range(1, 7):
        lo, hi = (int(f0 * h * 2 ** (c / 1200) * n / SR) for c in (-60, 60))
        if hi >= len(spec):
            break
        k = lo + int(np.argmax(spec[lo:hi]))
        got.append((spec[k], 1200 * np.log2(k * SR / n / (f0 * h))))
    # der stärkste Teilton unter den ersten dreien: höhere sind durch die Saitensteifigkeit zu hoch
    return max(got[:3])[1]


def level(x) -> float:
    """Gehörte Lautheit der ersten 400 ms (A-bewertet)."""
    s = x[:int(0.4 * SR)]
    f = np.maximum(np.fft.rfftfreq(len(s), 1 / SR), 1.0)
    w = 1.2589 * 12194**2 * f**4 / ((f**2 + 20.6**2) * np.sqrt((f**2 + 107.7**2) * (f**2 + 737.9**2)) * (f**2 + 12194**2))
    return 10 * np.log10(np.sum(np.abs(np.fft.rfft(s) * w) ** 2) * 2 / len(s) ** 2 + 1e-12)


def piano() -> dict:
    """Lautheit des Flügels über die Tonhöhe, je Anschlagstufe als Gerade."""
    fit = {}
    for t in "pmf":
        pts = [(m, level(y[onset(y):])) for m in range(27, 85, 3) for y in [read(OUT / "piano" / f"{m}_{t}.ogg")]]
        fit[t] = np.polyfit(*zip(*pts), 1)
    return fit


def job(args):
    base, name, midi, tag, measure, target = args
    strings, roots, prefix, layers = SETS[name]
    # tiefste Saite, auf der der Ton höchstens im 4. Bund liegt (wie in der mitgelieferten Zuordnung), sonst die höchste
    string = next((s for s, o in strings if o <= midi <= o + 4), strings[-1][0])
    top = NAMES[midi % 12] + str(midi // 12 - 1)
    want = float(np.polyval(target[tag], midi))
    # sehr leise Aufnahmen (hohe Töne) würden beim Anheben rauschen: dann die nächstkräftigere, auf dieselbe Lautheit gebracht
    for use in [t for t in "pmf"["pmf".index(tag):] if t in layers]:
        src = next((base / name).glob(f"*/ogg/{prefix}_String{string}_{layers[use]}_{top}_01.ogg"), None)
        if src is None:
            raise SystemExit(f"fehlt: {name} {string} {layers[use]} {top}")
        x = read(src)
        on, ct = onset(x), cents(x, midi)
        lv = level(x[on:])
        if want - lv <= 16:
            break
    gain = min(want - lv, 20 * np.log10(0.95 / np.abs(x).max()))
    hiss = min(level(x[k:k + int(0.4 * SR)]) for k in range(on, len(x) - int(0.4 * SR), SR // 5)) + gain - want
    if not measure:
        dur = 6.0 if midi < 52 else 5.0 if midi < 64 else 4.0 if midi < 76 else 3.0
        y = x[on:] * 10 ** (gain / 20)
        # Stimmung ausgleichen: minimal schneller oder langsamer abtasten
        step = 2 ** (-ct / 1200)
        pos = np.arange(0, min(len(y) - 1, int(dur * SR * step)), step)
        y = np.interp(pos, np.arange(len(y)), y).astype(np.float32)
        rise = SR // 1000 * 2
        y[:rise] *= np.linspace(0, 1, rise)
        fade = int(min(1.2, 0.3 * dur) * SR)
        fade = min(fade, len(y))
        y[-fade:] *= np.cos(np.linspace(0, np.pi / 2, fade)) ** 2
        dst = OUT / name / f"{midi}_{tag}.ogg"
        dst.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-",
                        "-c:a", "libvorbis", "-q:a", "5", str(dst)], input=y.tobytes(), check=True)
    return name, midi, tag, string, on / SR * 1000, ct, lv, len(x) / SR, gain, want - lv - gain, use, hiss


def main():
    base = pathlib.Path(sys.argv[1])
    measure = "--nur-messen" in sys.argv
    target = piano()
    jobs = [(base, n, m, t, measure, target) for n, s in SETS.items() for m in s[1] for t in s[3]]
    with ThreadPoolExecutor(4) as pool:
        for r in pool.map(job, jobs):
            print("%s %d_%s Saite %-5s Einsatz %5.1f ms  Stimmung %+5.1f ct  Pegel %6.1f dB  Länge %4.1f s  angehoben %+5.1f dB, fehlt %.1f, Aufnahme %s, Rauschen %.0f dB" % r)


if __name__ == "__main__":
    main()
