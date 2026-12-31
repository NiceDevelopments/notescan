"""Bereitet 21 Instrumente aus „MuseScore_General.sf3“ (MIT) für die App auf: ein Ton je kleine Terz, mono, 44,1 kHz, eine
Anschlagstufe, Einsatz bündig, Stimmung und Lautheit je Ton ausgeglichen, als OGG in app/src/main/assets/<ordner>/<midi>_m.ogg.
Klänge, die beliebig lange gehalten werden (Streicher, Bläser, Orgel, Chor …), bekommen eine nahtlose Schleife: Lage in Frames in
assets/loops.txt („ordner/midi anfang ende“). Der Ton wird dafür ganz ausgespielt, die ähnlichste Stelle gesucht und übergeblendet.

Quelle: https://ftp.osuosl.org/pub/musescore/soundfont/MuseScore_General/ – Lizenz: assets/licenses/MuseScore_General-MIT.txt
Aufruf:  python tools/build_instrument_samples.py <MuseScore_General.sf3> [ordner …]     Benötigt numpy, scipy, ffmpeg im PATH.
"""
import pathlib
import struct
import subprocess
import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from scipy.signal import butter, sosfilt

OUT = pathlib.Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets"
SR = 44100
FADE = 0.35  # Sekunden Überblendung, wo sich der Klang nicht genau wiederholt
# Ordner: Programm, Töne von/bis, gehalten?, Lautheit gegen den Flügel (dB) – dieselben Umfänge wie in model/Instrument.kt
SETS = {
    "epiano": (4, 28, 100, False, 0), "harpsichord": (6, 29, 89, False, 0), "organ": (19, 36, 96, True, -2),
    "accordion": (21, 41, 101, True, -1), "violin": (40, 55, 100, True, -1), "cello": (42, 36, 81, True, -1),
    "doublebass": (32, 28, 58, False, 0), "strings": (48, 28, 100, True, -1), "flute": (73, 60, 96, True, -1),
    "recorder": (74, 60, 96, True, -1), "clarinet": (71, 50, 92, True, -1), "oboe": (68, 58, 91, True, -1),
    "altosax": (65, 49, 82, True, -1), "trumpet": (56, 54, 87, True, -1), "horn": (60, 41, 77, True, -1),
    "trombone": (57, 34, 75, True, -1), "tuba": (58, 24, 71, True, -1),
    "harp": (46, 24, 102, False, 0), "vibraphone": (11, 53, 89, False, 0), "marimba": (12, 45, 96, False, 0),
    "glockenspiel": (9, 72, 108, False, -1), "harmonica": (22, 55, 97, True, -1), "choir": (52, 43, 85, True, -1),
}


def tc(v):
    return 2.0 ** (v / 1200)


class SoundFont:
    """Presets, Zonen und Aufnahmen einer SF3-Datei."""

    def __init__(self, path):
        self.c, self.cache = {}, {}
        self._walk(pathlib.Path(path).read_bytes())
        t = self._table
        self.phdr, self.pbag, self.pgen = t("phdr", "<20sHHHIII"), t("pbag", "<HH"), t("pgen", "<HH")
        self.inst, self.ibag, self.igen, self.shdr = t("inst", "<20sH"), t("ibag", "<HH"), t("igen", "<HH"), t("shdr", "<20sIIIIIBbHH")

    def _walk(self, b):
        def walk(a, e):
            while a + 8 <= e:
                k, n = b[a:a + 4], struct.unpack("<I", b[a + 4:a + 8])[0]
                if k in (b"RIFF", b"LIST"):
                    walk(a + 12, a + 8 + n)
                else:
                    self.c[k.decode()] = b[a + 8:a + 8 + n]
                a += 8 + n + (n & 1)
        walk(0, len(b))

    def _table(self, k, f):
        z = struct.calcsize(f)
        return [struct.unpack(f, self.c[k][i:i + z]) for i in range(0, len(self.c[k]) // z * z, z)]

    @staticmethod
    def _bag(bag, gen, i):
        return {k: (v & 255, v >> 8) if k in (43, 44) else (v - 65536 if v > 32767 and k not in (41, 53) else v)
                for k, v in gen[bag[i][0]:bag[i + 1][0]]}

    def zones(self, prog, bank=0):
        i = next(i for i, h in enumerate(self.phdr) if h[2] == bank and h[1] == prog)
        out, pg = [], {}
        for n, z in enumerate(range(self.phdr[i][3], self.phdr[i + 1][3])):
            p = self._bag(self.pbag, self.pgen, z)
            if 41 not in p:
                pg = p if n == 0 else pg
                continue
            p, ig, k = {**pg, **p}, {}, p[41]
            for m, y in enumerate(range(self.inst[k][1], self.inst[k + 1][1])):
                g = self._bag(self.ibag, self.igen, y)
                if 53 not in g:
                    ig = g if m == 0 else ig
                    continue
                g = {**ig, **g}
                for a, v in p.items():
                    if a not in (41, 43, 44):
                        g[a] = g.get(a, {8: 13500, 33: -12000, 34: -12000, 35: -12000, 36: -12000, 38: -12000, 56: 100}.get(a, 0)) + v
                for a in (43, 44):
                    x, w = g.get(a, (0, 127)), p.get(a, (0, 127))
                    g[a] = (max(x[0], w[0]), min(x[1], w[1]))
                if g[43][0] <= g[43][1] and g[44][0] <= g[44][1]:
                    out.append(g)
        return out

    def sample(self, i):
        if i not in self.cache:
            _, a, b, ls, le, rate, root, corr, _, _ = self.shdr[i]
            raw = subprocess.run(["ffmpeg", "-v", "error", "-i", "-", "-ac", "1", "-ar", str(rate), "-f", "f32le", "-"],
                                 input=self.c["smpl"][a:b], capture_output=True, check=True).stdout
            x = np.frombuffer(raw, "<f4").astype(float)
            miss = le + 4 - len(x)
            if miss > 0:  # ffmpeg lässt das Ende der Datei weg: um ganze Perioden zurückgreifen
                p = rate / (440 * 2 ** ((root - corr / 100 - 69) / 12))
                p *= max(1, np.ceil(miss / p))
                x = np.append(x, np.interp(np.arange(len(x), le + 4) - p, np.arange(len(x)), x))
            self.cache[i] = (x, ls, le, rate, root, corr)
        return self.cache[i]

    def tone(self, zones, key, vel, dur, cents=0.0):
        """Der Ton [key], [dur] Sekunden gehalten, ohne Ausklang."""
        t = np.arange(int(dur * SR)) / SR
        out = np.zeros(len(t))
        for z in zones:
            if not (z[43][0] <= key <= z[43][1] and z[44][0] <= vel <= z[44][1]):
                continue
            x, ls, le, rate, root, corr = self.sample(z[53])
            root = z[58] if z.get(58, -1) >= 0 else root
            c = (key - root) * z.get(56, 100) + z.get(51, 0) * 100 + z.get(52, 0) + corr + cents
            pos = np.arange(len(t)) * (rate / SR * 2 ** (c / 1200))
            if z.get(54, 0) & 1 and le > ls + 8:
                pos = np.where(pos >= le, ls + (pos - ls) % (le - ls), pos)
                x = np.append(x[:le], x[ls:ls + 2])
            else:
                x = np.append(x, [0, 0])
            i = np.minimum(pos.astype(int), len(x) - 2)
            y = np.where(pos < len(x) - 1, x[i] + (x[i + 1] - x[i]) * (pos - i), 0)
            attack = min(tc(z.get(34, -12000)), 0.12)  # träge Streicher kämen sonst hörbar zu spät
            hold, decay = tc(z.get(35, -12000)), tc(z.get(36, -12000) + (60 - key) * z.get(40, 0))
            db = np.minimum(np.maximum(0, (t - attack - hold) * 100 / decay), max(0, z.get(37, 0) / 10)) + z.get(48, 0) / 10 * 0.4
            fc = 8.176 * tc(min(z.get(8, 13500), 13500))
            if fc < 18000:
                y = sosfilt(butter(2, fc, fs=SR, output="sos"), y)
            out += y * np.minimum(1, t / max(attack, 1e-4)) * 10 ** (-db / 20)
        return out


def cents_off(x, midi) -> float:
    """Mittlere Abweichung vom Sollton (0,25–2,2 s): Schwerpunkt der Energie um die ersten drei Teiltöne, auch mit Vibrato."""
    s = x[int(0.25 * SR):int(2.2 * SR)]
    n = 1 << 19
    p = np.abs(np.fft.rfft(s * np.hanning(len(s)), n)) ** 2
    f0, num, den = 440 * 2 ** ((midi - 69) / 12), 0.0, 0.0
    for h in (1, 2, 3):
        k = np.arange(int(f0 * h * tc(-60) * n / SR), int(f0 * h * tc(60) * n / SR) + 1)
        k = k[k < len(p)]
        num += np.sum(p[k] * 1200 * np.log2(k * SR / n / (f0 * h)))
        den += np.sum(p[k])
    return num / max(den, 1e-20)


def level(x, a=0.0, b=0.4) -> float:
    """Gehörte Lautheit (A-bewertet)."""
    s = x[int(a * SR):int(b * SR)]
    f = np.maximum(np.fft.rfftfreq(len(s), 1 / SR), 1.0)
    w = 1.2589 * 12194**2 * f**4 / ((f**2 + 20.6**2) * np.sqrt((f**2 + 107.7**2) * (f**2 + 737.9**2)) * (f**2 + 12194**2))
    return 10 * np.log10(np.sum(np.abs(np.fft.rfft(s) * w) ** 2) * 2 / len(s) ** 2 + 1e-12)


def onset(x, held) -> int:
    """Hörbarer Beginn: 20 % der späteren Hüllkurve, bei Anschlägen 25 % der ersten Spitze."""
    n = SR // 200
    env = np.sqrt((x[:SR // n * n].reshape(-1, n) ** 2).mean(axis=1))
    ref = np.median(env[40:120]) * 0.2 if held else env[:100].max() * 0.25
    return max(0, int(np.argmax(env >= ref)) - 1) * n


def find_loop(x, window=0.06):
    """Schleife: Anfang, Ende, Ähnlichkeit. Sucht zu festen Anfängen das ähnlichste spätere Stück ([window] Sekunden) gleicher Lautheit."""
    w = int(window * SR)
    best = (-9, 0, 0)
    for start in np.arange(0.5, 1.5, 0.1 if window < 0.1 else 0.04):
        a = int(start * SR)
        ref = x[a - w:a]
        lo, hi = a + int(0.55 * SR), int(3.3 * SR)
        seg = x[lo - w:hi]
        n = 1 << int(np.ceil(np.log2(len(seg) + w)))
        dot = np.fft.irfft(np.fft.rfft(seg, n) * np.conj(np.fft.rfft(ref, n)), n)[:len(seg) - w + 1]
        cum = np.append(0, np.cumsum(seg ** 2))
        en = cum[w:] - cum[:-w]
        r = dot / np.sqrt(en * np.sum(ref ** 2) + 1e-20)
        r -= 0.02 * np.abs(np.log2((en + 1e-20) / (np.sum(ref ** 2) + 1e-20)))  # kein Lautstärkesprung
        k = int(np.argmax(r))
        if r[k] > best[0] + 0.002:
            best = (float(r[k]), a, lo + k)
    # Ensembles (Chor, Streicher) wiederholen sich nie genau: dann lang überblenden und die Ähnlichkeit über die ganze Blende suchen
    return find_loop(x, FADE) if best[0] < 0.97 and window < FADE else (best[1], best[2], best[0])


def bake_loop(x, a, b, r):
    """Überblendet das Schleifenende in das Stück vor dem Anfang, sodass b nahtlos an a anschließt."""
    n = int((0.06 if r > 0.97 else FADE) * SR)
    v = np.linspace(0, 1, n)
    v = v * v * (3 - 2 * v)
    c = max(0.0, r)
    y = x.copy()
    y[b - n:b] = (x[b - n:b] * (1 - v) + x[a - n:a] * v) / np.sqrt((1 - v) ** 2 + v ** 2 + 2 * c * v * (1 - v))
    if r <= 0.97:
        # heben sich Teiltöne in der Blende auf, wird sie leiser: auf den Verlauf zwischen beiden Enden bringen
        def loud(s):
            k = int(0.04 * SR)
            return np.sqrt(np.convolve(np.pad(s ** 2, k, "reflect"), np.hanning(2 * k + 1) / k, "valid"))
        want = loud(x[b - n:b]) * (1 - v) + loud(x[a - n:a]) * v
        g = np.clip(want / (loud(y[b - n:b]) + 1e-9), 0.5, 2.5)
        edge = np.minimum(1, np.minimum(np.arange(n), np.arange(n)[::-1]) / (0.02 * SR))
        y[b - n:b] *= 1 + (g - 1) * edge
    tail = 2048  # über das Ende hinaus dasselbe wie nach dem Anfang: Zwischenwerte und OGG-Blockrand stimmen
    y = np.append(y[:b], x[a:a + tail])
    return y


def piano_line():
    def read(p):
        return np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-ar", str(SR), "-ac", "1", "-f", "f32le", "-"],
                                            check=True, capture_output=True).stdout, np.float32).astype(float)
    tones = {m: read(OUT / "piano" / f"{m}_m.ogg") for m in range(27, 106, 3)}
    return tones, np.polyfit(*zip(*[(m, level(y)) for m, y in tones.items()]), 1)


def lufs(x):
    e = subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-af", "ebur128", "-f", "null", "-"],
                       input=x.astype("<f4").tobytes(), capture_output=True).stderr.decode(errors="ignore")
    return float(e.split("Integrated loudness:")[1].split("I:")[1].split()[0])


def passage(tones):
    """Töne nacheinander, je 0,5 s – zum Vergleich der Lautheit im Spiel."""
    out = np.zeros(int((len(tones) * 0.5 + 0.5) * SR))
    for k, y in enumerate(tones):
        n = min(len(y), int(0.8 * SR))
        s = y[:n].copy()
        h = int(0.5 * SR)
        if n > h:
            s[h:] *= np.exp(-np.arange(n - h) / SR / 0.1)
        out[k * h:k * h + n] += s
    return out


def build(name, path):
    prog, low, high, held, offset = SETS[name]
    sf = SoundFont(path)
    zones, (piano, line) = sf.zones(prog), piano_line()
    # wie Instrument.kt: Grundtöne im Kleinterz-Abstand, der letzte höchstens einen Halbton unter dem Umfang
    roots = list(range(low + 1, high + 1, 3))
    done, info = {}, []
    for m in roots:
        dur = 4.6 if held else (6.5 if m < 52 else 5.5 if m < 64 else 4.5 if m < 76 else 3.5)
        ct = cents_off(sf.tone(zones, m, 88, 2.4), m)
        x = sf.tone(zones, m, 88, dur, -ct)
        x = x[onset(x, held):]
        rest = cents_off(x, m)
        rise = int((0.006 if held else 0.002) * SR)
        x[:rise] *= np.linspace(0, 1, rise)
        loop, r = None, 0.0
        if held:
            a, b, r = find_loop(x)
            x, loop = bake_loop(x, a, b, r), (a, b)
        else:
            env = np.sqrt(np.convolve(x ** 2, np.ones(441) / 441, "same"))
            end = min(len(x), int(np.nonzero(env > env.max() * 10 ** (-58 / 20))[0][-1]) + 1)
            x = x[:end]
            fade = int(0.3 * len(x))
            x[-fade:] *= np.cos(np.linspace(0, np.pi / 2, fade)) ** 2
        x *= 10 ** ((np.polyval(line, m) - level(x, 0.0, 0.8 if held else 0.4)) / 20)
        done[m] = (x, loop)
        info.append((m, ct, rest, r))
    common = [m for m in roots]
    ref = [piano[min(piano, key=lambda p: abs(p - m))] for m in common]
    gain = lufs(passage(ref)) - lufs(passage([done[m][0] for m in common])) + offset
    peak = max(np.abs(x).max() for x, _ in done.values())
    gain = min(gain, 20 * np.log10(0.97 / peak))
    dst = OUT / name
    dst.mkdir(exist_ok=True)
    for old in dst.glob("*.ogg"):
        old.unlink()
    size, loops = 0, []
    for m, (x, loop) in done.items():
        f = dst / f"{m}_m.ogg"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "4", str(f)],
                       input=(x * 10 ** (gain / 20)).astype("<f4").tobytes(), check=True)
        size += f.stat().st_size
        if loop:
            loops.append(f"{name}/{m} {loop[0]} {loop[1]}")
    worst = min(info, key=lambda i: i[3]) if held else None
    print(f"{name:13} {roots[0]}–{roots[-1]} {len(roots)} Töne {size // 1024} kB, angeglichen {gain:+.1f} dB, Stimmung vorher bis "
          f"{max(abs(i[1]) for i in info):.0f} ct, nachher {max(abs(i[2]) for i in info):.1f} ct" +
          (f", Schleife ähnlich ab {worst[3]:.3f} (Ton {worst[0]})" if held else ""), flush=True)
    return loops


def main():
    path, names = sys.argv[1], sys.argv[2:] or list(SETS)
    table = OUT / "loops.txt"
    old = [z for z in table.read_text().split("\n") if z and z.split("/")[0] not in names] if table.exists() else []
    with ProcessPoolExecutor(7) as pool:
        new = [z for r in pool.map(build, names, [path] * len(names)) for z in r]
    table.write_text("\n".join(sorted(old + new)) + "\n", newline="\n")


if __name__ == "__main__":
    main()
