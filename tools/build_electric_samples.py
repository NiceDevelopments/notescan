"""Rechnet zwei E-Gitarren für die App aus den Direktaufnahmen von Harmonica Cheatsheet (Gitarre ohne Verstärker, „Guitar-TECHS“ von H. Pedroza,
W. Abreu, R. M. Corey, I. R. Roman, CC BY 4.0) durch dessen Verstärker und eingemessenen Lautsprecher (GuitarRig.kt, CabTones.kt):
  electric – sauber (CLEAN), leadguitar – verzerrt, singend (LEAD).
Die Aufnahmen sind 2,4–3,4 s lang; sie werden vor dem Verstärker im eigenen Ausklingen verlängert, damit lange Noten nicht abreißen. Jeder Ton
läuft für sich durch die Verzerrung: Akkorde aus Klaviernoten blieben sonst nicht verständlich. Ausgabe wie build_instrument_samples.py.

Aufruf:  python tools/build_electric_samples.py <Ordner „Harmonica Cheatsheet 1.0“>     Benötigt numpy, scipy, ffmpeg im PATH.
"""
import base64
import pathlib
import re
import subprocess
import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from scipy.signal import lfilter, resample_poly

from build_instrument_samples import OUT, SR, bake_loop, cents_off, find_loop, level, lufs, passage, piano_line

ROOTS = range(40, 84, 3)
POWER = 0.77  # kräftiger Anschlag wie GuitarHand
# Ordner: Klang, Hochpass, Mitten Hz/dB, Höhen dB, Röhrenstufen, Vorspannung, Nachgeben, Lautheit gegen den Flügel (dB), Anteil des Ausklingens
# (verzerrt singt die Saite länger: Rückkopplung vom Verstärker, sonst fällt sie nach zwei Sekunden aus der Verzerrung heraus)
SETS = {
    "electric": ("CLEAN", 70, 700, 0, 9, (0.55,), 0.1, 0.05, 0, 0.6),
    "leadguitar": ("LEAD", 130, 850, 7, 9, (5.5, 3.0, 1.6), 0.18, 0.25, -2, 0.35),
}


def biquad(kind, f, q, gain=0.0):
    w = 2 * np.pi * f / SR
    al, c = np.sin(w) / (2 * q), np.cos(w)
    if kind == "hp":
        b, a = [(1 + c) / 2, -(1 + c), (1 + c) / 2], [1 + al, -2 * c, 1 - al]
    else:
        g = 10 ** (gain / 40)
        b, a = [1 + al * g, -2 * c, 1 - al * g], [1 + al / g, -2 * c, 1 - al / g]
    return np.array(b) / a[0], np.array(a) / a[0]


def cabinet(src, sound):
    text = re.search(rf'{sound}_L = "([^"]+)"', (src / "mixer" / "CabTones.kt").read_text(encoding="utf-8"))[1]
    h = np.frombuffer(base64.b64decode(text), "<f4").astype(float)
    r = 48000 / SR
    return np.interp(np.arange(int(len(h) / r)) * r, np.arange(len(h)), h) * r


def rig(x, cab, tight, mid_hz, mid, bright, stages, bias, sag):
    """GuitarRig.kt: Klangregelung, nachgebende Endstufe, Röhrenstufen mit vierfacher Abtastrate, Lautsprecher."""
    for b, a in (biquad("hp", tight, 0.707), biquad("pk", mid_hz, 0.6, mid), biquad("pk", 3500, 0.5, bright)):
        x = lfilter(b, a, x)
    up, down = 1 - np.exp(-1 / (0.012 * SR)), 1 - np.exp(-1 / (0.14 * SR))
    env, e = np.empty(len(x)), 0.0
    for i, v in enumerate(np.abs(x).tolist()):
        e += (v - e) * (up if v > e else down)
        env[i] = e
    v = resample_poly(x / (1 + sag * 6 * env), 4, 1)
    hp, lp = np.exp(-2 * np.pi * 40 / (SR * 4)), 1 - np.exp(-2 * np.pi * 9000 / (SR * 4))
    clip = lambda y: y / np.sqrt(1 + y * y)
    for g in stages:
        v = lfilter([lp], [1, lp - 1], lfilter([hp, -hp], [1, -hp], clip(v * g + bias) - clip(bias)))
    return np.convolve(resample_poly(v, 1, 4), cab)[:len(x)]


def longer(y, seconds, keep):
    """Verlängert den Ton in seinem eigenen Ausklingen: Abfall herausrechnen, spätes Stück nahtlos wiederholen, Abfall wieder anlegen."""
    y = y[:len(y) - int(0.3 * SR)]  # die Aufnahme ist am Ende ausgeblendet
    k = int(0.05 * SR)
    env = np.sqrt((y[:len(y) // k * k].reshape(-1, k) ** 2).mean(axis=1))
    at = np.arange(len(env)) * 0.05
    late = at > 0.8
    slope = min(-2.0, np.polyfit(at[late], 20 * np.log10(env[late] + 1e-9), 1)[0])
    t = np.arange(len(y)) / SR
    a, b, r = find_loop(y * 10 ** (-slope * t / 20))
    flat = bake_loop(y * 10 ** (-slope * t / 20), a, b, r)[:b]
    while len(flat) < seconds * SR:
        flat = np.append(flat, flat[a:b])
    flat = flat[:int(seconds * SR)]
    return flat * 10 ** (keep * slope * np.arange(len(flat)) / SR / 20), slope, r


def tone(job):
    name, m, project = job
    src = pathlib.Path(project) / "app/src/main/java/com/nicedevelopments/harmonicacheatsheet/audio"
    rows = re.findall(r"R\.raw\.(g1o_s\df\d+), 1, 'o', (\d), (\d+), (-?\d+)", (src / "guitar" / "DiSamples.kt").read_text(encoding="utf-8"))
    # nächstgelegener Ton, bei Gleichstand die dünnere Saite (näher an der ersten Lage, klarer)
    file, _, midi, cents = min(rows, key=lambda r: (abs(int(r[2]) - m), int(r[1])))
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(pathlib.Path(project) / "app/src/main/res/raw" / f"{file}.flac"), "-ar", str(SR), "-ac", "1", "-f", "f32le", "-"],
                         check=True, capture_output=True).stdout
    y = np.frombuffer(raw, np.float32).astype(float)
    step = 2 ** ((m - int(midi) - int(cents) / 100) / 12)
    rest = cents_off(np.interp(np.arange(0, len(y) - 1, step), np.arange(len(y)), y), m)
    step *= 2 ** (-rest / 1200)
    y = np.interp(np.arange(0, len(y) - 1, step), np.arange(len(y)), y)
    y, slope, r = longer(y, 6.5 if m < 52 else 5.5 if m < 64 else 5.0 if m < 76 else 4.0, SETS[name][-1])
    sound, *rest_, _, _ = SETS[name]
    x = rig(y * POWER, cabinet(src, sound), *rest_)
    env = np.sqrt(np.convolve(x ** 2, np.ones(441) / 441, "same"))
    x = x[:int(np.nonzero(env > env.max() * 10 ** (-58 / 20))[0][-1]) + 1]
    fade = int(0.3 * len(x))
    x[-fade:] *= np.cos(np.linspace(0, np.pi / 2, fade)) ** 2
    return name, m, x, cents_off(x, m), slope, r


def main():
    piano, line = piano_line()
    with ProcessPoolExecutor(6) as pool:
        got = list(pool.map(tone, [(n, m, sys.argv[1]) for n in SETS for m in ROOTS]))
    for name, (*_, offset, _) in SETS.items():
        mine = {m: x * 10 ** ((np.polyval(line, m) - level(x)) / 20) for n, m, x, *_ in got if n == name}
        gain = lufs(passage([piano[min(piano, key=lambda p: abs(p - m))] for m in mine])) - lufs(passage(list(mine.values()))) + offset
        gain = min(gain, 20 * np.log10(0.97 / max(np.abs(x).max() for x in mine.values())))
        dst = OUT / name
        dst.mkdir(exist_ok=True)
        size = 0
        for m, x in mine.items():
            f = dst / f"{m}_m.ogg"
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "4", str(f)],
                           input=(x * 10 ** (gain / 20)).astype("<f4").tobytes(), check=True)
            size += f.stat().st_size
        info = [(m, c, s, r) for n, m, _, c, s, r in got if n == name]
        print(f"{name}: {len(mine)} Töne, {size // 1024} kB, angeglichen {gain:+.1f} dB, Stimmung bis {max(abs(i[1]) for i in info):.1f} ct, "
              f"Ausklingen {min(i[2] for i in info):.0f} … {max(i[2] for i in info):.0f} dB/s, Naht ähnlich ab {min(i[3] for i in info):.3f}")


if __name__ == "__main__":
    main()
