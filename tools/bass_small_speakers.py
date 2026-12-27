"""Macht den E-Bass auf Handy-Lautsprechern hörbar: Sie geben unter etwa 450 Hz kaum etwas wieder, die Grundtöne des Basses
liegen bei 41–196 Hz. Das Gehör ergänzt den tiefen Ton aus seinen Obertönen – die werden hier angehoben und, wo die Aufnahme zu
wenige hat, durch leichte Sättigung (wie ein Röhrenverstärker) ergänzt. Der tiefe Anteil bleibt für Kopfhörer unverändert.

Läuft über die von build_guitar_samples.py erzeugten Dateien und nur einmal je Fassung:
  python tools/bass_small_speakers.py <ordner mit unbearbeiteten *_m.ogg> [bass|doublebass] [--nur-messen]
Benötigt numpy, scipy und ffmpeg im PATH.
"""
import pathlib
import subprocess
import sys

import numpy as np
from scipy.signal import butter, sosfilt

from build_guitar_samples import OUT, SR, read

PHONE_HZ = 450


def loud(x, phone: bool) -> float:
    """Lautheit der ersten 0,6 s (A-bewertet), auf Wunsch wie durch einen Handy-Lautsprecher (18 dB je Oktave)."""
    s = x[:int(0.6 * SR)]
    f = np.maximum(np.fft.rfftfreq(len(s), 1 / SR), 1.0)
    w = 1.2589 * 12194**2 * f**4 / ((f**2 + 20.6**2) * np.sqrt((f**2 + 107.7**2) * (f**2 + 737.9**2)) * (f**2 + 12194**2))
    if phone:
        r = (f / PHONE_HZ) ** 3
        w = w * r / np.sqrt(1 + r * r)
    return 10 * np.log10(np.sum(np.abs(np.fft.rfft(s) * w) ** 2) * 2 / len(s) ** 2 + 1e-12)


def band(x, lo, hi):
    return sosfilt(butter(2, [lo, hi], "band", fs=SR, output="sos"), x)


def shape(x, amount: float):
    """[amount] 0…1: vorhandene Obertöne anheben und neue dazugeben."""
    peak = np.abs(x).max()
    low = sosfilt(butter(2, 900, fs=SR, output="sos"), x) / peak
    drive = np.tanh(2.2 * low + 0.35) - np.tanh(0.35)  # leicht unsymmetrisch: gerade und ungerade Obertöne
    # nur die unteren Obertöne: über 1,1 kHz angehoben knurrt der Bass (Gideon 27.12.2026)
    return x + 2.0 * amount * band(x, 250, 1000) + 0.7 * amount * peak * band(drive, 250, 900)


def main():
    src = pathlib.Path(sys.argv[1])
    name = next((a for a in sys.argv[2:] if not a.startswith("-")), "bass")
    for p in sorted(src.glob("*_m.ogg")):
        x = read(p).astype(np.float64)
        full, small = loud(x, False), loud(x, True)
        # so viel, dass der Ton am Handy höchstens 8 dB leiser ankommt als über Kopfhörer; der Kontrabass verliert seine Obertöne
        # im Ausklingen schneller und braucht deshalb mehr
        gap, most = (4, 4.0) if name == "doublebass" else (8, 1.5)
        a = next((k for k in np.arange(0, most + 0.01, 0.05) if (y := shape(x, k)) is not None and loud(y, False) - loud(y, True) <= gap), most)
        y = shape(x, a)
        y *= 10 ** ((-26 - loud(y, False)) / 20)
        y *= min(1, 0.95 / np.abs(y).max())
        print(f"{p.stem}: Kopfhörer {full:.1f} → {loud(y, False):.1f} dB, Handy {small:.1f} → {loud(y, True):.1f} dB, Anteil {a:.2f}, Spitze {np.abs(y).max():.2f}")
        if "--nur-messen" not in sys.argv:
            subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5",
                            str(OUT / name / p.name)], input=y.astype(np.float32).tobytes(), check=True)


if __name__ == "__main__":
    main()
