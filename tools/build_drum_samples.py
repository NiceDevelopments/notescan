"""Schlagzeug (General MIDI, Tasten 35–81) aus „MuseScore_General.sf3“ (MIT, Bank 128): je Taste ein Schlag, mono, 44,1 kHz, als OGG in
app/src/main/assets/drums/<taste>_m.ogg. Die Verhältnisse der Trommeln zueinander bleiben, wie sie im Klangpaket stehen; das ganze Set bekommt
einen gemeinsamen Pegel in assets/levels.txt: Ein einfacher Rockschlag liegt 5 dB unter einer Melodie auf dem Flügel.

Aufruf:  python tools/build_drum_samples.py <MuseScore_General.sf3>     Benötigt numpy, scipy, ffmpeg im PATH.
"""
import subprocess
import sys

import numpy as np

import mix_levels as mix
from build_instrument_samples import OUT, SR, SoundFont, onset

KEYS = range(35, 82)


def hit(sf, zones, key):
    x = sf.tone(zones, key, 100, 3.0)
    x = x[onset(x, False):]
    env = np.sqrt(np.convolve(x ** 2, np.ones(441) / 441, "same"))
    x = x[:int(np.nonzero(env > env.max() * 10 ** (-50 / 20))[0][-1]) + 1]
    n = max(int(0.35 * len(x)), 1)
    x[-n:] *= np.cos(np.linspace(0, np.pi / 2, n)) ** 2
    x[:44] *= np.linspace(0, 1, min(44, len(x)))
    return x


def main():
    sf = SoundFont(sys.argv[1])
    zones = sf.zones(0, 128)
    tones = {k: hit(sf, zones, k) for k in KEYS}
    peak = {k: np.abs(x).max() for k, x in tones.items()}
    dst = OUT / "drums"
    dst.mkdir(exist_ok=True)
    size = 0
    for k, x in tones.items():
        f = dst / f"{k}_m.ogg"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "3", str(f)],
                       input=(x * 0.9 / peak[k]).astype("<f4").tobytes(), check=True)
        size += f.stat().st_size
    # ein Takt Rock (Achtel bei 90): große Trommel, kleine Trommel, Hi-Hat – gegen acht Achtel auf dem Flügel
    step = int(SR * 30 / 90)
    beat, song = np.zeros((step * 40, 2)), np.zeros((step * 40, 2))
    gain = mix.MASTER * 10 ** (0 / 20)
    for i in range(32):
        for k in [42] + ([36] if i % 4 == 0 else [38] if i % 4 == 2 else []):
            x = tones[k][:len(beat) - i * step] * gain
            beat[i * step:i * step + len(x)] += x[:, None]
        y = mix.note("piano", 60 + (0, 4, 7, 12, 11, 7, 5, 2)[i % 8], 70, step / SR)[:len(song) - i * step]
        song[i * step:i * step + len(y)] += y
    a, b = np.mean(mix.both(song)), np.mean(mix.both(beat))
    f = 10 ** ((a - b - 5) / 20)  # 5 dB darunter: Schläge haben hohe Spitzen, sonst greift die Begrenzung
    table = OUT / "levels.txt"
    old = [l for l in table.read_text().split("\n") if l and not l.startswith("drums/")]
    new = [f"drums/{k}_m {max(0.1, f * peak[k] / 0.9):.3f}" for k in KEYS]
    table.write_text("\n".join(old + new) + "\n", newline="\n")
    print(f"{len(tones)} Schläge, {size // 1024} kB, Pegel {20 * np.log10(f):+.1f} dB, längster {max(map(len, tones.values())) / SR:.1f} s")
    print({k: (round(len(x) / SR, 2), round(f * peak[k], 2)) for k, x in tones.items()})


if __name__ == "__main__":
    main()
