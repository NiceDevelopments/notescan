// Bildfunktionen der Notiz-Freistellung und Fingersatzsuche: dieselben Ergebnisse wie OpenCV, Bit für Bit, aber für große
// Kerne um Größenordnungen schneller (OpenCV vergleicht bei einer Ellipse von 100 px rund 8000 Punkte je Bildpunkt) und
// auf mehrere Kerne verteilt. Aufruf aus Python per ctypes (vomblatt_netz.py).
#include "netz_pool.h"
#include <algorithm>
#include <cstdlib>
#include <cstring>

#define API extern "C" __attribute__((visibility("default")))
typedef uint8_t u8; typedef uint16_t u16; typedef uint32_t u32;

static Pool& pool() { static Pool* p = new Pool(std::min(4, std::max(1, (int)std::thread::hardware_concurrency()))); return *p; }

static inline void groesser(u8* __restrict d, const u8* __restrict a, int n) { for (int i = 0; i < n; i++) d[i] = d[i] > a[i] ? d[i] : a[i]; }

// d[x] = größter Wert aus a[x−s], a[x], a[x+s]
static inline void weiten(u8* __restrict d, const u8* __restrict a, int s, int n) {
    const u8 *l = a - s, *r = a + s;
    for (int i = 0; i < n; i++) { const u8 q = l[i] > r[i] ? l[i] : r[i]; d[i] = q > a[i] ? q : a[i]; }
}

// Dilatation (oder Erosion) mit einem Kern, dessen Zeilen je ein mittiges Stück der halben Breite halb[k] sind (−1 = leer);
// kh ungerade, Bezugspunkt in der Mitte, Rand neutral (wie OpenCVs Vorgabe). Je Quellzeile entstehen die waagrechten Maxima aller
// vorkommenden Breiten der Reihe nach auseinander und werden in die passenden Zielzeilen eingetragen.
API void bild_morph(const u8* src, u8* dst, int h, int w, const int* halb, int kh, int erode) {
    const int R = kh / 2; int B = 0; std::vector<std::vector<int>> zeilen;
    for (int k = 0; k < kh; k++) B = std::max(B, halb[k]);
    zeilen.resize(B + 1);
    for (int k = 0; k < kh; k++) if (halb[k] >= 0) zeilen[halb[k]].push_back(k - R);
    Pool& p = pool(); const int teile = h * (int64_t)w < 60000 ? 1 : std::min(3 * p.size(), std::max(1, h / 24));
    p.run(teile, [&](int t) {
        const int ya = (int)((int64_t)h * t / teile), yb = (int)((int64_t)h * (t + 1) / teile), P = 2 * B + 64, L = w + 2 * P;
        memset(dst + (size_t)ya * w, 0, (size_t)(yb - ya) * w);
        std::vector<u8> pa(L, 0), pb(L, 0); u8 *a = pa.data() + P, *b = pb.data() + P;
        for (int sy = std::max(0, ya - R); sy < std::min(h, yb + R); sy++) {
            const u8* s = src + (size_t)sy * w;
            memset(a - B, 0, B); memset(a + w, 0, B);
            if (erode) for (int x = 0; x < w; x++) a[x] = (u8)~s[x]; else memcpy(a, s, w);
            for (int r = 0;;) {
                for (int k : zeilen[r]) { const int y = sy - k; if (y >= ya && y < yb) groesser(dst + (size_t)y * w, a, w); }
                int q = r + 1; while (q <= B && zeilen[q].empty()) q++;
                if (q > B) break;
                while (r < q) { const int d = std::min(q - r, 2 * r + 1); weiten(b - B, a - B, d, w + 2 * B); std::swap(a, b); r += d; }
            }
        }
        if (erode) for (size_t i = (size_t)ya * w; i < (size_t)yb * w; i++) dst[i] = (u8)~dst[i];
    });
}

static inline int spiegel(int i, int n) { if (n == 1) return 0; while (i < 0 || i >= n) i = i < 0 ? -i : 2 * n - 2 - i; return i; }

// Gauß-Weichzeichnen für Bytes wie OpenCVs bitgenaue Fassung: Gewichte in 1/256 (gx/gy = Mitte und eine Seite, Länge r+1), erst
// waagrecht (16 Bit), dann senkrecht (32 Bit), am Ende gerundet; Rand gespiegelt ohne Doppelung.
API void bild_weich(const u8* src, u8* dst, int h, int w, const u16* gx, int rx, const u16* gy, int ry) {
    std::vector<u16> mitte((size_t)h * w); Pool& p = pool(); const int teile = h * (int64_t)w < 60000 ? 1 : std::min(3 * p.size(), std::max(1, h / 8));
    while (rx > 0 && !gx[rx]) rx--;
    while (ry > 0 && !gy[ry]) ry--;
    p.run(teile, [&](int t) {
        std::vector<u8> z(w + 2 * rx);
        for (int y = (int)((int64_t)h * t / teile); y < (int)((int64_t)h * (t + 1) / teile); y++) {
            const u8* s = src + (size_t)y * w; u8* m = z.data() + rx; memcpy(m, s, w);
            for (int i = 1; i <= rx; i++) { m[-i] = s[spiegel(-i, w)]; m[w - 1 + i] = s[spiegel(w - 1 + i, w)]; }
            u16* o = mitte.data() + (size_t)y * w;
            for (int x0 = 0; x0 < w; x0 += 1024) {
                const int n = std::min(1024, w - x0); u16* __restrict q = o + x0; const u8* c = m + x0;
                for (int x = 0; x < n; x++) q[x] = (u16)(c[x] * gx[0]);
                for (int i = 1; i <= rx; i++) { const u8 *l = c - i, *r = c + i; const u16 g = gx[i]; if (g) for (int x = 0; x < n; x++) q[x] = (u16)(q[x] + (u16)(l[x] + r[x]) * g); }
            }
        }
    });
    p.run(teile, [&](int t) {
        u32 su[512];
        for (int y = (int)((int64_t)h * t / teile); y < (int)((int64_t)h * (t + 1) / teile); y++) for (int x0 = 0; x0 < w; x0 += 512) {
            const int n = std::min(512, w - x0); const u16* c = mitte.data() + (size_t)y * w + x0;
            for (int x = 0; x < n; x++) su[x] = 0x8000u + (u32)c[x] * gy[0];
            for (int i = 1; i <= ry; i++) {
                const u16 g = gy[i]; if (!g) continue;
                const u16 *l = mitte.data() + (size_t)spiegel(y - i, h) * w + x0, *r = mitte.data() + (size_t)spiegel(y + i, h) * w + x0;
                for (int x = 0; x < n; x++) su[x] += (u32)l[x] * g + (u32)r[x] * g;
            }
            u8* o = dst + (size_t)y * w + x0;
            for (int x = 0; x < n; x++) o[x] = (u8)(su[x] >> 16);
        }
    });
}

// Vorlagenvergleich (vomblatt_digits): je Vorlage (n Zeilen zu d Werten) das größte Skalarprodukt mit einem der m Muster
API void bild_vergleich(const float* t, int n, int d, const float* g, int m, float* best) {
    Pool& p = pool(); const int B = 128; typedef float V __attribute__((vector_size(16), aligned(4)));
    p.run((n + B - 1) / B, [&](int k) {
        for (int i = k * B; i < std::min(n, (k + 1) * B); i++) {
            const float* a = t + (size_t)i * d; float mx = -1e30f;
            for (int j = 0; j < m; j++) {
                const float* b = g + (size_t)j * d; V s[4] = {}; int x = 0;
                for (; x + 16 <= d; x += 16) for (int q = 0; q < 4; q++) s[q] += *(const V*)(a + x + q * 4) * *(const V*)(b + x + q * 4);
                const V u = (s[0] + s[1]) + (s[2] + s[3]); float r = (u[0] + u[1]) + (u[2] + u[3]);
                for (; x < d; x++) r += a[x] * b[x];
                mx = std::max(mx, r);
            }
            best[i] = mx;
        }
    });
}

// Weißabgleich: Bild durch geschätzte Papierhelligkeit teilen – min(255, a / max(b, 1) * 255), abgeschnitten (float wie numpy)
API void bild_abgleich(const u8* a, const u8* b, u8* o, int64_t n) {
    Pool& p = pool(); const int64_t B = 1 << 16;
    p.run((int)((n + B - 1) / B), [&](int k) {
        for (int64_t i = k * B, e = std::min(n, (k + 1) * B); i < e; i++) {
            const float v = (float)a[i] / (float)(b[i] > 1 ? b[i] : 1) * 255.0f; o[i] = (u8)(int)(v < 255.0f ? v : 255.0f);
        }
    });
}
