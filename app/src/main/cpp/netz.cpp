// C-Schnittstelle der Bildnetze; wird aus Python per ctypes aufgerufen (gibt dabei den Interpreter frei).
#include "netz.h"
#include <algorithm>
#include <cstring>
#include <sys/mman.h>
#include <unistd.h>
#if defined(__aarch64__)
#include <sys/auxv.h>
#endif

struct Netz { Pool pool; NetzTeil* t = nullptr; bool halb = false; explicit Netz(int f) : pool(f) {} ~Netz() { delete t; } };
static constexpr int S = 320;

static bool kannHalb() {
#if defined(__aarch64__)
    const unsigned long h = getauxval(AT_HWCAP); return (h & (1ul << 9)) && (h & (1ul << 10)) && (h & (1ul << 20));  // FPHP, ASIMDHP, ASIMDDP
#else
    return false;
#endif
}

#define API extern "C" __attribute__((visibility("default")))

API void netz_close(Netz* z) { delete z; }

// Gewichte aus einer geöffneten Datei (Asset in der APK: Anfang und Länge); genau: float32 erzwingen; faeden: Zahl für neue
// Prozessoren, alt: für solche ohne Halbgenauigkeit und Skalarprodukt (0 = dieselbe)
API Netz* netz_open(int fd, int64_t start, int64_t len, int faeden, int alt, int genau) {
    if (alt > 0 && !kannHalb()) faeden = alt;
    const long pg = sysconf(_SC_PAGESIZE); const int64_t a = start / pg * pg; const size_t n = (size_t)(len + start - a);
    void* m = mmap(nullptr, n, PROT_READ, MAP_PRIVATE, fd, a); if (m == MAP_FAILED) return nullptr;
    const uint8_t* p = (const uint8_t*)m + (start - a); Netz* z = new Netz(std::max(1, faeden));
#if defined(__aarch64__)
    z->halb = kannHalb() && !genau;
    z->t = z->halb ? netz16::lade(p, (size_t)len, z->pool) : netz32::lade(p, (size_t)len, z->pool);
#else
    z->t = netz32::lade(p, (size_t)len, z->pool);
#endif
    munmap(m, n);
    if (!z->t) { delete z; return nullptr; }
    return z;
}

API int netz_halb(Netz* z) { return z->halb; }

API int netz_kacheln(int h, int w) { return ((std::max(h, S) + S - 1) / S) * ((std::max(w, S) + S - 1) / S); }

// Kacheln [von, bis) der Seite segmentieren (dieselbe Einteilung wie homr: Schritt 320, letzte Reihe/Spalte am Rand bündig);
// klassen: Platz für alle Kacheln zu je 320×320
API int netz_segment(Netz* z, const uint8_t* img, int h, int w, uint8_t* klassen, int von, int bis) {
    const int sp = (std::max(w, S) + S - 1) / S; std::atomic<int> r{0};
    z->pool.run(bis - von, [&](int k) {
        const int i = von + k, y = std::min(i / sp * S, h - S), x = std::min(i % sp * S, w - S);
        static thread_local uint8_t g[S * S]; memset(g, 255, sizeof g);
        const int y0 = std::max(y, 0), x0 = std::max(x, 0), y1 = std::min(y + S, h), x1 = std::min(x + S, w);
        for (int q = y0; q < y1; q++) memcpy(g + (q - y0) * S, img + (size_t)q * w + x0, x1 - x0);
        if (z->t->kachel(g, klassen + (size_t)i * S * S)) r = -1;
    });
    return r;
}

// Kacheln zusammensetzen; überlappende Stellen: Mittel der Klassennummern, abgeschnitten – genau wie homrs merge_patches
API void netz_merge(const uint8_t* k, int h, int w, uint8_t* out) {
    const int sp = (std::max(w, S) + S - 1) / S, ze = (std::max(h, S) + S - 1) / S;
    std::vector<uint8_t> sum((size_t)h * w), cnt((size_t)h * w);
    for (int r = 0; r < ze; r++) for (int c = 0; c < sp; c++, k += S * S) {
        const int y = std::min(r * S, h - S), x = std::min(c * S, w - S), y0 = std::max(y, 0), x0 = std::max(x, 0), y1 = std::min(y + S, h), x1 = std::min(x + S, w);
        for (int q = y0; q < y1; q++) for (int p = x0; p < x1; p++) { sum[(size_t)q * w + p] += k[(q - y0) * S + p - x0]; cnt[(size_t)q * w + p]++; }
    }
    for (size_t i = 0; i < (size_t)h * w; i++) out[i] = cnt[i] > 1 ? sum[i] / cnt[i] : sum[i];
}

API int netz_encode(Netz* z, const float* x, float* y) { return z->t->encode(x, y, z->pool); }

// Notenzeilen einordnen: n Ausschnitte 5×h×w, je nm Merkmale (oder keine); Rückgabe: Zahl der Klassen, −1 = passt nicht
API int netz_klein(Netz* z, int n, const float* x, const float* merkmale, int nm, int h, int w, float* out) { return z->t->klein(n, x, merkmale, nm, h, w, out, z->pool); }

// Alle Notenzeilen einer Seite lesen; abbruch: von außen auf ≠ 0 gesetzt → hört nach dem laufenden Zeichen auf.
// bereit (oder null): so viele Zeilen liegen in ctx schon vor – der Encoder darf nebenher weiterrechnen.
API int netz_decode(Netz* z, int n, const float* ctx, int start, int leer, int ende, int32_t* tok, float* ort, int32_t* len, const int32_t* abbruch, const int32_t* bereit) {
    return z->t->decode(n, ctx, start, leer, ende, tok, ort, len, [=] { return !abbruch || !__atomic_load_n(abbruch, __ATOMIC_RELAXED); },
                        [=] { return bereit ? __atomic_load_n(bereit, __ATOMIC_ACQUIRE) : n; }, z->pool);
}
