// Die beiden kleinen Netze, mit denen homr benachbarte Notenzeilen einordnet (getrennt / ein System / Klavier): vier Stufen aus
// je zwei 3×3-Faltungen und einer Verkleinerung, dann zwei volle Schichten. Klein genug für einfachen Code in float32.
#pragma once
#include <algorithm>
#include <cstring>
#include <vector>
#include "netz_kern.h"

namespace NETZ_NS {
struct Klein {
    std::vector<float> w[9], b[9], g0, h0, g1, h1; int ein = 0, aus = 0;
    static constexpr int CH[9] = {24, 24, 48, 48, 64, 64, 96, 96, 32};

    bool init(const uint8_t* p, size_t n) {
        if (n < 8 || memcmp(p, "NTZ1kln", 7)) return false;
        Datei f{p, n}; int c = 5; auto m = f.next("form", 2); if (m.empty()) return false;
        ein = (int)m[0]; aus = (int)m[1];
        for (int i = 0; i < 9; i++) {
            const std::string s = "c" + std::to_string(i);
            w[i] = f.next((s + ".w").c_str(), (size_t)c * CH[i] * (i < 8 ? 9 : 1)); b[i] = f.next((s + ".b").c_str(), CH[i]);
            if (w[i].empty() || b[i].empty()) return false;
            c = CH[i];
        }
        g0 = f.next("g0.w", (size_t)128 * ein); h0 = f.next("g0.b", 128); g1 = f.next("g1.w", (size_t)aus * 128); h1 = f.next("g1.b", aus);
        return !g0.empty() && !h0.empty() && !g1.empty() && !h1.empty();
    }

    // Faltung 3×3 mit Rand 1 und ReLU; Bilder liegen mit einem Rand aus Nullen (Zeilenlänge w + 2)
    static void faltung(const float* x, int ci, float* y, int co, int h, int br, const float* k, const float* bias) {
        const int z = br + 2, e = z * (h + 2);
        for (int o = 0; o < co; o++) {
            float* q = y + (size_t)o * e; std::fill(q, q + e, 0.0f);
            for (int r = 1; r <= h; r++) {
                float* __restrict a = q + r * z + 1;
                for (int i = 0; i < br; i++) a[i] = bias[o];
                for (int c = 0; c < ci; c++) {
                    const float *w = k + ((size_t)o * ci + c) * 9, *p = x + (size_t)c * e + (r - 1) * z, *m = p + z, *u = m + z;
                    const float w0 = w[0], w1 = w[1], w2 = w[2], w3 = w[3], w4 = w[4], w5 = w[5], w6 = w[6], w7 = w[7], w8 = w[8];
                    for (int i = 0; i < br; i++)
                        a[i] += w0 * p[i] + w1 * p[i + 1] + w2 * p[i + 2] + w3 * m[i] + w4 * m[i + 1] + w5 * m[i + 2] + w6 * u[i] + w7 * u[i + 1] + w8 * u[i + 2];
                }
                for (int i = 0; i < br; i++) a[i] = a[i] > 0 ? a[i] : 0;
            }
        }
    }

    void run(const float* bild, const float* merkmale, int nm, int h, int br, float* out) const {
        std::vector<float> x((size_t)5 * (h + 2) * (br + 2), 0.0f), y; int c = 5;
        for (int k = 0; k < 5; k++) for (int r = 0; r < h; r++) memcpy(&x[((size_t)k * (h + 2) + r + 1) * (br + 2) + 1], bild + ((size_t)k * h + r) * br, br * 4);
        for (int s = 0; s < 4; s++) {
            for (int q = 0; q < 2; q++) { const int i = 2 * s + q; y.resize((size_t)CH[i] * (h + 2) * (br + 2)); faltung(x.data(), c, y.data(), CH[i], h, br, w[i].data(), b[i].data()); c = CH[i]; x.swap(y); }
            const int H = h / 2, B = br / 2; y.assign((size_t)c * (H + 2) * (B + 2), 0.0f);
            for (int k = 0; k < c; k++) for (int r = 0; r < H; r++) for (int i = 0; i < B; i++) {
                const float* p = &x[((size_t)k * (h + 2) + 2 * r + 1) * (br + 2) + 2 * i + 1];
                y[((size_t)k * (H + 2) + r + 1) * (B + 2) + i + 1] = std::max(std::max(p[0], p[1]), std::max(p[br + 2], p[br + 3]));
            }
            h = H; br = B; x.swap(y);
        }
        std::vector<float> f((size_t)CH[8] * h * br); size_t at = 0;
        for (int o = 0; o < CH[8]; o++) for (int r = 0; r < h; r++) for (int i = 0; i < br; i++) {
            float v = b[8][o]; for (int k = 0; k < c; k++) v += w[8][(size_t)o * c + k] * x[((size_t)k * (h + 2) + r + 1) * (br + 2) + i + 1];
            f[at++] = v;
        }
        f.insert(f.end(), merkmale, merkmale + nm);
        float m[128];
        for (int o = 0; o < 128; o++) { float v = h0[o]; for (int k = 0; k < ein; k++) v += g0[(size_t)o * ein + k] * f[k]; m[o] = v > 0 ? v : 0; }
        for (int o = 0; o < aus; o++) { float v = h1[o]; for (int k = 0; k < 128; k++) v += g1[(size_t)o * 128 + k] * m[k]; out[o] = v; }
    }
};
constexpr int Klein::CH[9];
}  // namespace NETZ_NS
