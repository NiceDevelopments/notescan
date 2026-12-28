// Decoder von homr (schreibt je Notenzeile die Zeichen nacheinander), eigener Rechenkern.
//
// Gleiche Rechnung wie das ONNX-Modell „decoderstep“: Matrizen in 8 Bit, Eingänge je Zeile und Schritt dynamisch auf 8 Bit
// gebracht (DynamicQuantizeLinear), ganzzahlig exakt multipliziert. Schneller, weil alle Notenzeilen einer Seite gemeinsam
// Schritt für Schritt laufen (die 42 MB Gewichte werden je Schritt nur einmal aus dem Speicher geholt, nicht je Zeile), weil Schlüssel
// und Werte der Bildstellen passend abgelegt sind und weil die Bildaufmerksamkeit für die Fotoposition nicht doppelt gerechnet wird.
#pragma once
#include "netz_kern.h"
#include <mutex>

namespace NETZ_NS {
#if defined(__aarch64__)
typedef __fp16 K16;  // Ablage der Schlüssel und Werte; gerechnet wird in float32
static inline void ld16(const K16* p, F4& a, F4& b) { const float16x8_t v = vld1q_f16(p); a = vcvt_f32_f16(vget_low_f16(v)); b = vcvt_high_f32_f16(v); }
#else
typedef float K16;
static inline void ld16(const K16* p, F4& a, F4& b) { a = ld4(p); b = ld4(p + 4); }
#endif

// e hoch x, Fehler < 2e-7 (Cephes); einfache Schleifen, die der Compiler von selbst in Vektoren umsetzt
static inline float ehoch(float x) {
    x = x < -87.0f ? -87.0f : x > 88.0f ? 88.0f : x; const float k = std::floor(x * 1.44269504088896341f + 0.5f);
    const float r = x - k * 0.693359375f + k * 2.12194440e-4f;
    float p = 1.9875691500e-4f; p = p * r + 1.3981999507e-3f; p = p * r + 8.3334519073e-3f; p = p * r + 4.1665795894e-2f; p = p * r + 1.6666665459e-1f; p = p * r + 5.0000001201e-1f;
    p = p * r * r + r + 1.0f; const int32_t b = ((int32_t)k + 127) << 23; float s; memcpy(&s, &b, 4); return p * s;
}

struct Quant { float skala; int32_t null; };  // Skala und Nullpunkt eines auf 8 Bit gebrachten Vektors

// wie ONNX DynamicQuantizeLinear, Ergebnis um 128 verschoben (mit Vorzeichen)
static Quant quantisiere(const float* x, size_t n, int8_t* o) {
    float lo = 0, hi = 0; for (size_t i = 0; i < n; i++) { lo = x[i] < lo ? x[i] : lo; hi = x[i] > hi ? x[i] : hi; }
    const float s = hi == lo ? 1.0f : (hi - lo) / 255.0f; const int32_t z = (int32_t)std::nearbyint(std::max(0.0f, std::min(255.0f, 0.0f - lo / s)));
#if defined(__aarch64__)
    const float32x4_t d = vdupq_n_f32(s); const int32x4_t zz = vdupq_n_s32(z - 128); size_t i = 0;
    for (; i + 16 <= n; i += 16) {
        int32x4_t q[4]; for (int k = 0; k < 4; k++) q[k] = vaddq_s32(vcvtnq_s32_f32(vdivq_f32(vld1q_f32(x + i + k * 4), d)), zz);
        vst1q_s8(o + i, vqmovn_high_s16(vqmovn_s16(vqmovn_high_s32(vqmovn_s32(q[0]), q[1])), vqmovn_high_s32(vqmovn_s32(q[2]), q[3])));
    }
    for (; i < n; i++) o[i] = (int8_t)std::max(-128, std::min(127, (int)std::nearbyint(x[i] / s) + z - 128));
#else
    for (size_t i = 0; i < n; i++) o[i] = (int8_t)std::max(-128, std::min(127, (int)std::nearbyint(x[i] / s) + z - 128));
#endif
    return {s, z};
}

// Ganzzahlkern: N Zeilen × 16 Ausgaben; Gewichte [Eingabe/4][16 Ausgaben][4]
template <int N>
static void kern8(const int8_t* const* x, int in4, const int8_t* w, int32_t (*o)[16]) {
#if defined(__aarch64__)
    int32x4_t s[N][4]; for (int i = 0; i < N; i++) for (int k = 0; k < 4; k++) s[i][k] = vdupq_n_s32(0);
#if defined(NETZ_FP16)  // Skalarprodukt-Befehle (ARMv8.2-dotprod) – zusammen mit halber Genauigkeit vorausgesetzt
    for (int j = 0; j < in4; j += 4, w += 256) {
        int8x16_t v[N]; for (int i = 0; i < N; i++) v[i] = vld1q_s8(x[i] + j * 4);
#define SPUR(L)                                                                                         \
        {                                                                                               \
            const int8x16_t w0 = vld1q_s8(w + L * 64), w1 = vld1q_s8(w + L * 64 + 16), w2 = vld1q_s8(w + L * 64 + 32), w3 = vld1q_s8(w + L * 64 + 48); \
            for (int i = 0; i < N; i++) {                                                               \
                s[i][0] = vdotq_laneq_s32(s[i][0], w0, v[i], L); s[i][1] = vdotq_laneq_s32(s[i][1], w1, v[i], L); \
                s[i][2] = vdotq_laneq_s32(s[i][2], w2, v[i], L); s[i][3] = vdotq_laneq_s32(s[i][3], w3, v[i], L); \
            }                                                                                           \
        }
        SPUR(0) SPUR(1) SPUR(2) SPUR(3)
#undef SPUR
    }
#else
    for (int j = 0; j < in4; j++, w += 64) for (int i = 0; i < N; i++) {
        int32_t q; memcpy(&q, x[i] + j * 4, 4); const int8x16_t v = vreinterpretq_s8_s32(vdupq_n_s32(q));
        for (int k = 0; k < 4; k++) {
            const int8x16_t g = vld1q_s8(w + k * 16);
            s[i][k] = vaddq_s32(s[i][k], vpaddq_s32(vpaddlq_s16(vmull_s8(vget_low_s8(g), vget_low_s8(v))), vpaddlq_s16(vmull_high_s8(g, v))));
        }
    }
#endif
    for (int i = 0; i < N; i++) for (int k = 0; k < 4; k++) vst1q_s32(o[i] + k * 4, s[i][k]);
#else
    for (int i = 0; i < N; i++) {
        int32_t s[16] = {}; const int8_t* g = w;
        for (int j = 0; j < in4; j++, g += 64) for (int q = 0; q < 4; q++) { const int32_t v = x[i][j * 4 + q]; for (int k = 0; k < 16; k++) s[k] += v * g[k * 4 + q]; }
        memcpy(o[i], s, sizeof s);
    }
#endif
}
typedef void (*Kern8)(const int8_t* const*, int, const int8_t*, int32_t (*)[16]);
static const Kern8 KERNE8[5] = {nullptr, kern8<1>, kern8<2>, kern8<3>, kern8<4>};

struct Mat8 {
    int in = 0, out = 0, bl = 0; float skala = 0; Buf<int8_t> w; std::vector<int32_t> summe; std::vector<float> bias;
    void init(const int8_t* g, int in_, int out_, float s) {  // g: [Eingabe][Ausgabe]
        in = in_; out = out_; skala = s; bl = (out + 15) / 16; w.need((size_t)bl * in * 16); summe.assign((size_t)bl * 16, 0);
        for (int b = 0; b < bl; b++) for (int i = 0; i < in; i++) for (int k = 0; k < 16; k++) {
            const int8_t v = b * 16 + k < out ? g[(size_t)i * out + b * 16 + k] : 0;
            w[(size_t)b * in * 16 + (i / 4) * 64 + k * 4 + (i & 3)] = v; summe[b * 16 + k] += v;
        }
    }
    // Ausgabeblöcke [von, bis) für n Zeilen; ziel(Zeile, Block, 16 Werte)
    template <class Z> void rechne(int n, const int8_t* const* x, const Quant* q, int von, int bis, const Z& ziel) const {
        alignas(16) int32_t a[4][16]; alignas(16) float f[16];
        for (int b = von; b < bis; b++) for (int i = 0; i < n; i += 4) {
            const int m = std::min(4, n - i); KERNE8[m](x + i, in / 4, w.p + (size_t)b * in * 16, a);
            for (int k = 0; k < m; k++) {
                const float s = q[i + k].skala * skala; const int32_t z = 128 - q[i + k].null; const int32_t* c = summe.data() + b * 16;
                if (bias.empty()) for (int e = 0; e < 16; e++) f[e] = (float)(a[k][e] + z * c[e]) * s;
                else for (int e = 0; e < 16; e++) f[e] = (float)(a[k][e] + z * c[e]) * s + bias[b * 16 + e];
                ziel(i + k, b, f);
            }
        }
    }
};

struct Decoder {
    static constexpr int D = 512, KOPF = 8, KD = 64, ORT = 1280, SCHICHT = 8, LMAX = 608, SLOTS = 8;
    static constexpr int AUS[6] = {285, 72, 7, 5, 96, 17};  // Rhythmus, Tonhöhe, Vorzeichen, Lage, Artikulation, Bogen
    std::vector<float> emb[6]; std::vector<float> ng, nb, tafel[2];
    struct Schicht { std::vector<float> g[3]; Mat8 qkv, sa, q, k, v, ca, f1, f2; } s[SCHICHT];
    std::vector<float> gEnde; Mat8 kopf[6];

    bool init(const uint8_t* p, size_t n, Pool& pool) {
        Datei f{p, n}; bool ok = n > 8 && memcmp(p, "NTZ1dec", 7) == 0; if (!ok) return false;
        auto get = [&](const std::string& nm, size_t c) { auto r = f.next(nm.c_str(), c); if (r.empty()) ok = false; return r; };
        const int voc[6] = {285, 72, 7, 96, 17, LMAX}; for (int i = 0; i < 6 && ok; i++) emb[i] = get("emb" + std::to_string(i), (size_t)voc[i] * D);
        ng = get("norm.g", D); nb = get("norm.b", D); if (!ok) return false;
        struct Auftrag { Mat8* m; const int8_t* g; int in, out; float s; }; std::vector<Auftrag> a;
        auto mat = [&](Mat8& m, const std::string& nm, int in, int out, bool bias) {
            const auto sk = get(nm + ".s", 1); const int8_t* g = ok ? f.roh((nm + ".w").c_str(), (size_t)in * out) : nullptr; if (!g) { ok = false; return; }
            a.push_back({&m, g, in, out, sk[0]}); if (bias) { m.bias = get(nm + ".b", out); m.bias.resize((out + 15) / 16 * 16); }
        };
        for (int i = 0; i < SCHICHT && ok; i++) {
            const std::string nm = "s" + std::to_string(i) + "."; Schicht& c = s[i]; for (int k = 0; k < 3; k++) c.g[k] = get(nm + "g" + std::to_string(k), D);
            mat(c.qkv, nm + "qkv", D, 3 * D, false); mat(c.sa, nm + "sa", D, 2 * D, false); mat(c.q, nm + "q", D, D, false); mat(c.k, nm + "k", D, D, false);
            mat(c.v, nm + "v", D, D, false); mat(c.ca, nm + "ca", D, 2 * D, false); mat(c.f1, nm + "f1", D, 8 * D, true); mat(c.f2, nm + "f2", 4 * D, D, true);
        }
        if (ok) gEnde = get("ende.g", D);
        for (int i = 0; i < 6 && ok; i++) mat(kopf[i], "kopf" + std::to_string(i), D, AUS[i], true);
        for (int i = 0; i < 2 && ok; i++) tafel[i] = get("tafel" + std::to_string(i), ORT);
        if (!ok) return false;
        pool.run((int)a.size(), [&](int i) { a[i].m->init(a[i].g, a[i].in, a[i].out, a[i].s); });
        return true;
    }

    struct Zeile {  // eine Notenzeile in Arbeit
        int nr = -1, t = 0; int tok[5];  // Zeichen des vorigen Schritts: Rhythmus, Tonhöhe, Vorzeichen, Artikulation, Bogen
        Buf<K16> k, v; Buf<float> sk, sv; int platz = 0;  // Bildstellen: k [Schicht][Kopf][40][64][32], v [Schicht][1280][512]; Verlauf [Schicht][Schritt][512]
        alignas(16) float x[D], h[D], qkv[3 * D], a[D], g[2 * D], f[8 * D], aus[6][288]; alignas(16) int8_t i8[4 * D]; Quant q;
        alignas(16) float w[KOPF][ORT], mitte[KOPF][ORT];
        void verlauf(int n) {  // Platz für n Schritte; wächst mit
            if (n <= platz) return;
            const int neu = std::min((int)LMAX, std::max(n, platz * 2)); Buf<float> a_((size_t)SCHICHT * neu * D), b((size_t)SCHICHT * neu * D);
            for (int i = 0; i < SCHICHT; i++) { if (platz) { memcpy(a_.p + (size_t)i * neu * D, sk.p + (size_t)i * platz * D, (size_t)platz * D * 4); memcpy(b.p + (size_t)i * neu * D, sv.p + (size_t)i * platz * D, (size_t)platz * D * 4); } }
            sk = std::move(a_); sv = std::move(b); platz = neu;
        }
    };

    // Normierung ohne eigene Gewichte (eps 1e-5) mal gelerntem Faktor
    static void norm(const float* x, const float* g, const float* b, float* o) {
        F4 m = zero4(), q = zero4(); for (int i = 0; i < D; i += 4) { const F4 v = ld4(x + i); m = add4(m, v); q = fmav4(q, v, v); }
        const float mi = sum4(m) / D, r = 1.0f / std::sqrt(sum4(q) / D - mi * mi + 1e-5f);
        if (b) for (int i = 0; i < D; i++) o[i] = (x[i] - mi) * r * g[i] + b[i]; else for (int i = 0; i < D; i++) o[i] = (x[i] - mi) * r * g[i];
    }
    static void glu(Zeile& z) { for (int i = 0; i < D; i++) z.x[i] += z.g[i] * (1.0f / (1.0f + ehoch(-z.g[D + i]))); }
    static float gelu(float v) {  // v · Φ(v); erf nach Abramowitz/Stegun wäre zu grob, daher die Fassung aus Cephes/MLAS
        return 0.5f * v * (1.0f + std::erf(v * 0.70710678118654752f));
    }

    // Schlüssel und Werte aller Bildstellen einer Zeile (einmal je Notenzeile)
    void bild(Zeile& z, const float* ctx, Pool& pool) const {
        z.k.need((size_t)SCHICHT * ORT * D); z.v.need((size_t)SCHICHT * ORT * D); Buf<int8_t> i8((size_t)ORT * D); const Quant q = quantisiere(ctx, (size_t)ORT * D, i8.p);
        static constexpr int STUECK = 64;
        pool.run(SCHICHT * 2 * (ORT / STUECK), [&](int a) {
            const int st = a % (ORT / STUECK), l = a / (ORT / STUECK) / 2; const bool wert = a / (ORT / STUECK) & 1; const int8_t* x[STUECK]; Quant qq[STUECK];
            for (int i = 0; i < STUECK; i++) { x[i] = i8.p + (size_t)(st * STUECK + i) * D; qq[i] = q; }
            const Mat8& m = wert ? s[l].v : s[l].k; K16* o = (wert ? z.v.p : z.k.p) + (size_t)l * ORT * D;
            m.rechne(STUECK, x, qq, 0, m.bl, [&](int i, int b, const float* f) {
                const int j = st * STUECK + i;
                if (wert) { K16* p = o + (size_t)j * D + b * 16; for (int e = 0; e < 16; e++) p[e] = (K16)f[e]; }
                else { K16* p = o + ((size_t)(b / 4) * (ORT / 32) + j / 32) * KD * 32 + (b % 4) * 16 * 32 + j % 32; for (int e = 0; e < 16; e++) p[e * 32] = (K16)f[e]; }
            });
        });
    }

    // Aufmerksamkeit auf das Bild, ein Kopf
    void blick(Zeile& z, int l, int h) const {
        const float* q = z.qkv + h * KD; float* w = z.w[h]; const K16* k = z.k.p + ((size_t)l * ORT * D) + (size_t)h * ORT * KD;
        for (int b = 0; b < ORT / 32; b++, k += KD * 32) {
            F4 a[8]; for (auto& e : a) e = zero4();
            for (int d = 0; d < KD; d++) { F4 u[8]; for (int e = 0; e < 4; e++) ld16(k + d * 32 + e * 8, u[e * 2], u[e * 2 + 1]); for (int e = 0; e < 8; e++) a[e] = fma4(a[e], u[e], q[d]); }
            for (int e = 0; e < 8; e++) st4(w + b * 32 + e * 4, mul4(a[e], 0.125f));
        }
        // Bildstelle 0 zählt ab Schritt 1 mehrfach (homrs Export hängt sie je Schritt einmal an): im Zähler und Nenner mal (Schritt + 1).
        // Der größte Wert wird samt dieser Zugabe bestimmt, damit nichts überläuft
        float m = w[0]; for (int j = 1; j < ORT; j++) m = w[j] > m ? w[j] : m;
        float sum = 0; { F4 a = zero4(); for (int j = 0; j < ORT; j++) w[j] = ehoch(w[j] - m); for (int j = 0; j < ORT; j += 4) a = add4(a, ld4(w + j)); sum = sum4(a); }
        if (l >= SCHICHT - 3) { const float r = 1.0f / sum; float* o = z.mitte[h]; if (l == SCHICHT - 3) for (int j = 0; j < ORT; j++) o[j] = w[j] * r; else for (int j = 0; j < ORT; j++) o[j] += w[j] * r; }
        const float voll = 1.0f / (sum + z.t * w[0]); const K16* v = z.v.p + (size_t)l * ORT * D + h * KD; F4 a[16]; for (auto& e : a) e = zero4();
        for (int j = 0; j < ORT; j++) {
            const float g = w[j] * voll * (j ? 1.0f : (float)(z.t + 1)); if (g < 1e-10f) continue;
            const K16* p = v + (size_t)j * D; for (int e = 0; e < 8; e++) { F4 x, y; ld16(p + e * 8, x, y); a[e * 2] = fma4(a[e * 2], x, g); a[e * 2 + 1] = fma4(a[e * 2 + 1], y, g); }
        }
        for (int e = 0; e < 16; e++) st4(z.a + h * KD + e * 4, a[e]);
    }

    // Aufmerksamkeit auf die schon geschriebenen Zeichen
    void rueckblick(Zeile& z, int l) const {
        float* k = z.sk.p + (size_t)l * z.platz * D; float* v = z.sv.p + (size_t)l * z.platz * D; const int n = z.t + 1; float w[LMAX + 4];
        memcpy(k + (size_t)z.t * D, z.qkv + D, D * 4); memcpy(v + (size_t)z.t * D, z.qkv + 2 * D, D * 4);
        for (int h = 0; h < KOPF; h++) {
            const float* q = z.qkv + h * KD; float m = -1e30f;
            for (int j = 0; j < n; j++) { const float* p = k + (size_t)j * D + h * KD; F4 a[4]; for (auto& e : a) e = zero4(); for (int d = 0; d < KD; d += 16) for (int e = 0; e < 4; e++) a[e] = fmav4(a[e], ld4(q + d + e * 4), ld4(p + d + e * 4)); w[j] = sum4(add4(add4(a[0], a[1]), add4(a[2], a[3]))) * 0.125f; m = std::max(m, w[j]); }
            float s_ = 0; for (int j = 0; j < n; j++) w[j] = ehoch(w[j] - m); for (int j = 0; j < n; j++) s_ += w[j];
            F4 a[16]; for (auto& e : a) e = zero4();
            for (int j = 0; j < n; j++) { const float g = w[j] / s_; const float* p = v + (size_t)j * D + h * KD; for (int e = 0; e < 16; e++) a[e] = fma4(a[e], ld4(p + e * 4), g); }
            for (int e = 0; e < 16; e++) st4(z.a + h * KD + e * 4, a[e]);
        }
    }

    // Ein Zeichen für alle Zeilen in z[0..n)
    void schritt(Zeile** z, int n, Pool& pool) const {
        const int8_t* x[SLOTS]; Quant q[SLOTS];
        auto mal = [&](const Mat8& m, int stuecke, float* (*ziel)(Zeile&)) {
            for (int i = 0; i < n; i++) { x[i] = z[i]->i8; q[i] = z[i]->q; }
            stuecke = std::min(stuecke, m.bl);
            pool.run(stuecke, [&](int a) { m.rechne(n, x, q, m.bl * a / stuecke, m.bl * (a + 1) / stuecke, [&](int i, int b, const float* f) { memcpy(ziel(*z[i]) + b * 16, f, 64); }); });
        };
        auto qkv = [](Zeile& y) { return y.qkv; }; auto g = [](Zeile& y) { return y.g; }; auto f = [](Zeile& y) { return y.f; }; auto a = [](Zeile& y) { return y.a; };
        auto vor = [&](Zeile& y, const float* faktor) { norm(y.x, faktor, nullptr, y.h); y.q = quantisiere(y.h, D, y.i8); };  // Normierung und Eingang des nächsten Blocks
        for (int i = 0; i < n; i++) {
            Zeile& y = *z[i]; const float* e[6]; for (int k = 0; k < 5; k++) e[k] = emb[k].data() + (size_t)y.tok[k] * D; e[5] = emb[5].data() + (size_t)y.t * D;
            float r[D]; for (int k = 0; k < D; k++) r[k] = e[0][k] + e[1][k] + e[2][k] + e[3][k] + e[4][k] + e[5][k];
            norm(r, ng.data(), nb.data(), y.x); y.verlauf(y.t + 1); vor(y, s[0].g[0].data());
        }
        for (int l = 0; l < SCHICHT; l++) {
            const Schicht& c = s[l];
            mal(c.qkv, 4, qkv); pool.run(n, [&](int i) { rueckblick(*z[i], l); z[i]->q = quantisiere(z[i]->a, D, z[i]->i8); });
            mal(c.sa, 4, g); for (int i = 0; i < n; i++) { glu(*z[i]); vor(*z[i], c.g[1].data()); }
            mal(c.q, 2, qkv); pool.run(n * KOPF, [&](int i) { blick(*z[i / KOPF], l, i % KOPF); });
            for (int i = 0; i < n; i++) z[i]->q = quantisiere(z[i]->a, D, z[i]->i8);
            mal(c.ca, 4, g); for (int i = 0; i < n; i++) { glu(*z[i]); vor(*z[i], c.g[2].data()); }
            mal(c.f1, 8, f); pool.run(n, [&](int i) { float* p = z[i]->f; for (int k = 0; k < 4 * D; k++) p[k] *= gelu(p[4 * D + k]); z[i]->q = quantisiere(p, 4 * D, z[i]->i8); });
            mal(c.f2, 4, a); for (int i = 0; i < n; i++) { Zeile& y = *z[i]; for (int k = 0; k < D; k++) y.x[k] += y.a[k]; vor(y, l + 1 < SCHICHT ? s[l + 1].g[0].data() : gEnde.data()); }
        }
        for (int i = 0; i < n; i++) { x[i] = z[i]->i8; q[i] = z[i]->q; }
        pool.run(6, [&](int k) { kopf[k].rechne(n, x, q, 0, kopf[k].bl, [&](int i, int b, const float* w) { memcpy(z[i]->aus[k] + b * 16, w, 64); }); });
    }

    // Alle Zeilen: ctx je 1280×512; tok je Zeile [LMAX][6], ort je Zeile [LMAX][2], len je Zeile. weiter() → false bricht ab.
    // bereit(): so viele Zeilen liegen in ctx schon vor; neue steigen beim nächsten Zeichen mit ein (jede Zeile rechnet für sich).
    // Hat [pool] mehrere Fäden (ältere Prozessoren), liest jeder für sich einen Teil der Zeilen; das Ergebnis ist dasselbe.
    bool lies(int n, const float* ctx, int start, int leer, int ende, int32_t* tok, float* ort, int32_t* len, const std::function<bool()>& weiter, const std::function<int()>& bereit, Pool& pool) const {
        const int teile = std::max(1, std::min(pool.size(), n)); std::mutex m; int naechste = 0; std::atomic<bool> ok{true};
        pool.run(teile, [&](int) { if (!liesTeil(n, std::min((n + teile - 1) / teile, (int)SLOTS), m, naechste, ctx, start, leer, ende, tok, ort, len, weiter, bereit)) ok = false; });
        return ok;
    }

    bool liesTeil(int n, int plaetze, std::mutex& m, int& naechste, const float* ctx, int start, int leer, int ende, int32_t* tok, float* ort, int32_t* len, const std::function<bool()>& weiter, const std::function<int()>& bereit) const {
        Pool pool(1); std::vector<Zeile> platz(plaetze); std::vector<Zeile*> z, frei; bool alle = false;
        auto lade = [&](Zeile& y) {
            { std::lock_guard<std::mutex> l(m); alle = naechste >= n; if (alle || naechste >= bereit()) return false; y.nr = naechste++; }
            y.t = 0; y.tok[0] = start; for (int k = 1; k < 5; k++) y.tok[k] = leer; len[y.nr] = 0; bild(y, ctx + (size_t)y.nr * ORT * D, pool); return true;
        };
        for (auto& y : platz) frei.push_back(&y);
        while (!alle || !z.empty()) {
            if (!weiter()) return false;
            while (!frei.empty() && lade(*frei.back())) { z.push_back(frei.back()); frei.pop_back(); }
            if (z.empty()) { if (!alle) std::this_thread::sleep_for(std::chrono::milliseconds(2)); continue; }
            schritt(z.data(), (int)z.size(), pool);
            for (size_t i = 0; i < z.size();) {
                Zeile& y = *z[i]; int r[6];
                for (int k = 0; k < 6; k++) { int b = 0; for (int j = 1; j < AUS[k]; j++) if (y.aus[k][j] > y.aus[k][b]) b = j; r[k] = b; }
                bool fertig = r[0] == ende;
                if (!fertig) {
                    int32_t* o = tok + ((size_t)y.nr * LMAX + y.t) * 6; for (int k = 0; k < 6; k++) o[k] = r[k];
                    stelle(y, ort + ((size_t)y.nr * LMAX + y.t) * 2); len[y.nr] = ++y.t;
                    y.tok[0] = r[0]; y.tok[1] = r[1]; y.tok[2] = r[2]; y.tok[3] = r[4]; y.tok[4] = r[5]; fertig = y.t == LMAX;
                }
                if (fertig) { frei.push_back(&y); z.erase(z.begin() + (long)i); } else i++;
            }
        }
        return true;
    }

    // Wohin das Modell beim Zeichen gesehen hat: Schwerpunkt der gemittelten Aufmerksamkeit der letzten drei Schichten
    void stelle(const Zeile& z, float* o) const {
        float s0 = 0, s1 = 0, s2 = 0;
        for (int j = 0; j < ORT; j++) {
            float m = 0; for (int h = 0; h < KOPF; h++) m += z.mitte[h][j]; m = std::max(m / (3 * KOPF), 1e-4f); m *= m; m *= m; s0 += m; s1 += m * tafel[0][j]; s2 += m * tafel[1][j];
        }
        o[0] = s2 / s0 * 16.0f; o[1] = s1 / s0 * 16.0f;
    }
};
constexpr int Decoder::AUS[6];
}  // namespace NETZ_NS
