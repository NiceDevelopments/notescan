// Rechenkern der beiden Bildnetze von homr (Segmentierung und Encoder), auf genau diese Netze zugeschnitten.
// Wird zweimal übersetzt: mit NETZ_FP16 (halbe Genauigkeit, ARMv8.2 – alle neueren Handys) und ohne (float32, Rückfall).
//
// Warum eigener Code: Das Segmentierungsnetz besteht nur aus 3×3-Faltungen. ONNX Runtime und XNNPACK rechnen sie
// direkt; das Winograd-Verfahren F(4×4, 3×3) braucht nur ein Viertel der Multiplikationen (Lavin & Gray 2015) –
// Ergebnis bis auf Rundung gleich. Der Encoder (ConvNeXt) läuft zeilenweise mit kleinen Puffern statt Schicht für Schicht.
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <vector>

#include "netz_pool.h"
#include "netz_vec.h"

namespace NETZ_NS {

template <class E>
struct Buf {  // 64-Byte-ausgerichteter Speicher ohne Initialisierung
    E* p = nullptr; size_t n = 0;
    Buf() = default;
    explicit Buf(size_t k) { need(k); }
    Buf(const Buf&) = delete; Buf& operator=(const Buf&) = delete;
    Buf(Buf&& o) noexcept : p(o.p), n(o.n) { o.p = nullptr; o.n = 0; }
    Buf& operator=(Buf&& o) noexcept { std::swap(p, o.p); std::swap(n, o.n); return *this; }
    ~Buf() { free(p); }
    E* need(size_t k) {
        if (k > n) { free(p); p = nullptr; if (posix_memalign((void**)&p, 64, k * sizeof(E) + 64)) abort(); n = k; }
        return p;
    }
    E& operator[](size_t i) const { return p[i]; }
};

// ---------------------------------------------------------------------------------------------------------------------
// Matrixkern: n Stellen × 16 Ausgabekanäle, Eingabekanäle in Achterblöcken.
//  a[Stelle * as + Block * ab + 0..7], w fortlaufend [Eingabekanal][16], c[Stelle * cs + {0, cb} + 0..7]
template <int N>
static void kern(const T* a, size_t as, size_t ab, int kb, const T* w, T* c, size_t cs, size_t cb, const T* bias, bool add) {
    V s0[N], s1[N];
    for (int i = 0; i < N; i++) {
        s0[i] = add ? ld(c + i * cs) : bias ? ld(bias) : zero();
        s1[i] = add ? ld(c + i * cs + cb) : bias ? ld(bias + 8) : zero();
    }
    for (int k = 0; k < kb; k++) {
        V x[N];
        for (int i = 0; i < N; i++) x[i] = ld(a + i * as);
#define SPUR(L)                                                     \
        {                                                           \
            const V w0 = ld(w + L * 16), w1 = ld(w + L * 16 + 8);   \
            for (int i = 0; i < N; i++) {                           \
                s0[i] = fma_lane<L>(s0[i], w0, x[i]);               \
                s1[i] = fma_lane<L>(s1[i], w1, x[i]);               \
            }                                                       \
        }
        SPUR(0) SPUR(1) SPUR(2) SPUR(3) SPUR(4) SPUR(5) SPUR(6) SPUR(7)
#undef SPUR
        a += ab; w += 128;
    }
    for (int i = 0; i < N; i++) { st(c + i * cs, s0[i]); st(c + i * cs + cb, s1[i]); }
}

typedef void (*Kern)(const T*, size_t, size_t, int, const T*, T*, size_t, size_t, const T*, bool);
static const Kern KERNE[9] = {nullptr, kern<1>, kern<2>, kern<3>, kern<4>, kern<5>, kern<6>, kern<7>, kern<8>};

// n Stellen in möglichst gleich große Gruppen (≤ MAXN) teilen. Lange Summen laufen in halber Genauigkeit nur über KB Blöcke
// und werden dann in float32 zusammengezählt – sonst sammelt sich der Rundungsfehler von über tausend Additionen.
static constexpr int KB = sizeof(T) == 2 ? 12 : 1 << 30;

static inline void gemm(int n, const T* a, size_t as, size_t ab, int kb, const T* w, T* c, size_t cs, size_t cb, const T* bias, bool addiere) {
    const int g = (n + MAXN - 1) / MAXN;
    for (int i = 0, at = 0; i < g; i++) {
        const int m = (n - at + (g - i) - 1) / (g - i); const T* x = a + at * as; T* y = c + at * cs;
        if (kb <= KB + KB / 2) KERNE[m](x, as, ab, kb, w, y, cs, cb, bias, addiere);
        else {
            const int teile = (kb + KB - 1) / KB; F4 s[MAXN][4]; T t[MAXN * 16];
            for (int q = 0, k = 0; q < teile; q++) {
                const int l = (kb - k + teile - q - 1) / (teile - q);
                KERNE[m](x + k * ab, as, ab, l, w + (size_t)k * 128, t, 16, 8, nullptr, false); k += l;
                for (int j = 0; j < m; j++) for (int e = 0; e < 2; e++) {
                    F4 lo, hi; to2(ld(t + j * 16 + e * 8), lo, hi);
                    s[j][e * 2] = q ? add4(s[j][e * 2], lo) : lo; s[j][e * 2 + 1] = q ? add4(s[j][e * 2 + 1], hi) : hi;
                }
            }
            for (int j = 0; j < m; j++) for (int e = 0; e < 2; e++) {
                T* o = y + j * cs + e * cb;
                if (addiere || bias) { F4 lo, hi; to2(ld(addiere ? o : bias + e * 8), lo, hi); s[j][e * 2] = add4(s[j][e * 2], lo); s[j][e * 2 + 1] = add4(s[j][e * 2 + 1], hi); }
                st(o, from2(s[j][e * 2], s[j][e * 2 + 1]));
            }
        }
        at += m;
    }
}

// Gewichte [Ausgabe][Eingabe] → [Ausgabe/16][Eingabe][16]
static Buf<T> pack(const std::function<float(int, int)>& w, int in, int out) {
    int in8 = (in + 7) / 8 * 8, o16 = (out + 15) / 16;
    Buf<T> r((size_t)o16 * in8 * 16);
    for (int o = 0; o < o16; o++) for (int i = 0; i < in8; i++) for (int k = 0; k < 16; k++)
        r[(size_t)(o * in8 + i) * 16 + k] = (i < in && o * 16 + k < out) ? (T)w(o * 16 + k, i) : (T)0;
    return r;
}

static Buf<T> packBias(const float* b, int out) {
    int n = (out + 15) / 16 * 16; Buf<T> r(n);
    for (int i = 0; i < n; i++) r[i] = i < out ? (T)b[i] : (T)0;
    return r;
}

// ---------------------------------------------------------------------------------------------------------------------
// Karten: [Kanalblock][y][x][8]
struct Map {
    const T* p; int cb, h, w, shift;  // shift 1 = auf das Doppelte vergrößert lesen (nächster Nachbar)
    int H() const { return h << shift; }
    int W() const { return w << shift; }
};

// Winograd F(4×4,3×3) mit den Stützstellen 0, ±1/√2, ±√2, ∞ – kleinere Rundungsfehler als 0, ±1, ±2 (Barabasz u. a. 2020)
static const float A1 = 0.70710678118654752f, B1 = 1.41421356237309505f, A2 = 0.5f, B2 = 2.0f;

struct Wino {
    int in = 0, out = 0; Buf<T> w, bias;  // w: [36][Ausgabe/16][Eingabe][16]
    void init(const float* k, const float* b, int in_, int out_, Pool& pool) {
        in = in_; out = out_; bias = packBias(b, out);
        const int o16 = (out + 15) / 16; w.need((size_t)36 * o16 * in * 16);
        const float ca = 1.0f / (2 * A2 * (A2 - B2)), cb = 1.0f / (2 * B2 * (B2 - A2)), c0 = 1.0f / (A2 * B2);
        const float G[6][3] = {{c0, 0, 0}, {ca, ca * A1, ca * A2}, {ca, -ca * A1, ca * A2}, {cb, cb * B1, cb * B2}, {cb, -cb * B1, cb * B2}, {0, 0, 1}};
        pool.run(o16, [&](int o) {
            for (int q = 0; q < 16; q++) for (int i = 0; i < in; i++) {
                float t[6][3] = {}, r[6][6] = {};
                if (o * 16 + q < out) {
                    const float* g = k + ((size_t)(o * 16 + q) * in + i) * 9;
                    for (int a = 0; a < 6; a++) for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) t[a][x] += G[a][y] * g[y * 3 + x];
                    for (int a = 0; a < 6; a++) for (int c = 0; c < 6; c++) for (int x = 0; x < 3; x++) r[a][c] += t[a][x] * G[c][x];
                }
                for (int f = 0; f < 36; f++) w[((size_t)(f * o16 + o) * in + i) * 16 + q] = (T)r[f / 6][f % 6];
            }
        });
    }
};

static inline void btd(V* d, int s) {  // 1D-Eingangstransformation an Ort und Stelle, Schrittweite s
    const V d0 = d[0], d1 = d[s], d2 = d[2 * s], d3 = d[3 * s], d4 = d[4 * s], d5 = d[5 * s];
    const V ea = fms_n(d4, d2, B2), oa = mul_n(fms_n(d3, d1, B2), A1);
    const V eb = fms_n(d4, d2, A2), ob = mul_n(fms_n(d3, d1, A2), B1);
    d[0] = add(fms_n(d4, d2, A2 + B2), mul_n(d0, A2 * B2));
    d[s] = add(ea, oa); d[2 * s] = sub(ea, oa);
    d[3 * s] = add(eb, ob); d[4 * s] = sub(eb, ob);
    d[5 * s] = add(fms_n(d5, d3, A2 + B2), mul_n(d1, A2 * B2));
}

static inline void atm(const V* m, int s, V* y, int t) {
    const V pa = add(m[s], m[2 * s]), na = sub(m[s], m[2 * s]), pb = add(m[3 * s], m[4 * s]), nb = sub(m[3 * s], m[4 * s]);
    y[0] = add(add(m[0], pa), pb);
    y[t] = fma_n(mul_n(na, A1), nb, B1);
    y[2 * t] = fma_n(mul_n(pa, A2), pb, B2);
    y[3 * t] = add(fma_n(mul_n(na, A1 * A2), nb, B1 * B2), m[5 * s]);
}

struct Arbeit { Buf<T> v, m; };  // Zwischenspeicher je Faden

// 3×3-Faltung, Schritt 1, Rand 1; Quellen werden aneinandergehängt (Concat). res: wird vor dem ReLU addiert.
static void conv3(const Wino& c, const Map* src, int ns, const T* res, T* out, bool relu, Arbeit& ar) {
    const int H = src[0].H(), W = src[0].W(), th = (H + 3) / 4, tw = (W + 3) / 4, cin = c.in / 8, o16 = (c.out + 15) / 16;
    const int per = std::max(1, 262144 / (int)((c.in + o16 * 16) * 36 * sizeof(T)));
    const int G = std::min(th * tw, std::max(per / MAXN * MAXN, MAXN));
    T* v = ar.v.need((size_t)36 * cin * G * 8); T* m = ar.m.need((size_t)36 * o16 * 2 * G * 8);
    const size_t vb = (size_t)G * 8, vf = vb * cin, mf = vb * 2 * o16;
    const int teile = (th * tw + G - 1) / G;
    for (int t0 = 0, nr = 0, n; nr < teile; nr++, t0 += n) {
        n = (th * tw - t0 + teile - nr - 1) / (teile - nr);
        int cb = 0;
        for (int q = 0; q < ns; q++) for (int b = 0; b < src[q].cb; b++, cb++) {
            const Map& s = src[q]; const T* base = s.p + (size_t)b * s.h * s.w * 8;
            T* vp = v + cb * vb;
            for (int t = 0; t < n; t++) {
                const int ty = (t0 + t) / tw * 4 - 1, tx = (t0 + t) % tw * 4 - 1;
                V d[36];
                if (s.shift == 0 && ty >= 0 && tx >= 0 && ty + 6 <= H && tx + 6 <= W) {
                    for (int y = 0; y < 6; y++) { const T* r = base + ((size_t)(ty + y) * s.w + tx) * 8; for (int x = 0; x < 6; x++) d[y * 6 + x] = ld(r + x * 8); }
                } else for (int y = 0; y < 6; y++) for (int x = 0; x < 6; x++) {
                    const int yy = ty + y, xx = tx + x;
                    d[y * 6 + x] = (yy < 0 || xx < 0 || yy >= H || xx >= W) ? zero() : ld(base + ((size_t)(yy >> s.shift) * s.w + (xx >> s.shift)) * 8);
                }
                for (int x = 0; x < 6; x++) btd(d + x, 6);
                for (int y = 0; y < 6; y++) btd(d + y * 6, 1);
                for (int f = 0; f < 36; f++) st(vp + f * vf + t * 8, d[f]);
            }
        }
        for (int f = 0; f < 36; f++) for (int o = 0; o < o16; o++)
            gemm(n, v + f * vf, 8, vb, cin, c.w.p + (size_t)(f * o16 + o) * c.in * 16, m + f * mf + o * 2 * vb, 8, vb, nullptr, false);
        for (int o = 0; o < o16 * 2; o++) {
            const V bi = ld(c.bias.p + o * 8); T* dst = out + (size_t)o * H * W * 8; const T* rs = res ? res + (size_t)o * H * W * 8 : nullptr;
            const T* mp = m + o * vb;
            for (int t = 0; t < n; t++) {
                V d[36], e[24], y4[16];
                for (int f = 0; f < 36; f++) d[f] = ld(mp + f * mf + t * 8);
                for (int x = 0; x < 6; x++) atm(d + x, 6, e + x, 6);
                for (int y = 0; y < 4; y++) atm(e + y * 6, 1, y4 + y * 4, 1);
                const int oy = (t0 + t) / tw * 4, ox = (t0 + t) % tw * 4;
                for (int y = 0; y < 4 && oy + y < H; y++) for (int x = 0; x < 4 && ox + x < W; x++) {
                    const size_t at = ((size_t)(oy + y) * W + ox + x) * 8;
                    V r = add(y4[y * 4 + x], bi);
                    if (rs) r = add(r, ld(rs + at));
                    st(dst + at, relu ? max0(r) : r);
                }
            }
        }
    }
}

// Faltung mit Schritt 2 (Kern k×k, Rand (k−1)/2) – direkt, über denselben Matrixkern; w: [ky][kx][Ausgabe/16][Eingabe][16]
struct Schritt2 {
    int in = 0, out = 0, k = 0; std::vector<Buf<T>> w; Buf<T> bias;
    void init(const float* g, const float* b, int in_, int out_, int k_) {
        in = in_; out = out_; k = k_; bias = packBias(b, out); w.clear();
        for (int q = 0; q < k * k; q++) w.push_back(pack([&](int o, int i) { return g[((size_t)o * in + i) * k * k + q]; }, in, out));
    }
};

static void conv2(const Schritt2& c, const T* x, int H, int W, T* out, bool relu) {
    const int h = H / 2, w = W / 2, pad = (c.k - 1) / 2, cin = c.in / 8, o16 = c.out / 16; const size_t xb = (size_t)H * W * 8, cb = (size_t)h * w * 8;
    for (int o = 0; o < o16; o++) for (int y = 0; y < h; y++) {
        T* row = out + ((size_t)o * 2 * h + y) * w * 8;
        for (int i = 0; i < w; i++) { st(row + i * 8, ld(c.bias.p + o * 16)); st(row + cb + i * 8, ld(c.bias.p + o * 16 + 8)); }
        for (int q = 0; q < c.k * c.k; q++) {
            const int yy = y * 2 + q / c.k - pad, dx = q % c.k - pad;
            if (yy < 0 || yy >= H) continue;
            int a = 0, b = w; while (a * 2 + dx < 0) a++;
            while ((b - 1) * 2 + dx >= W) b--;
            gemm(b - a, x + ((size_t)yy * W + a * 2 + dx) * 8, 16, xb, cin, c.w[q].p + (size_t)o * c.in * 16, row + a * 8, 8, cb, nullptr, true);
        }
        if (relu) for (int i = 0; i < w; i++) { st(row + i * 8, max0(ld(row + i * 8))); st(row + cb + i * 8, max0(ld(row + cb + i * 8))); }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Gewichtsdatei: „NTZ1“, dann je Tensor: Name (32 Byte), Anzahl (int64), Werte in halber Genauigkeit (Anzahl negativ: float32)
struct Datei {
    const uint8_t* p; size_t n; size_t at = 8;
    std::vector<float> next(const char* name, size_t cnt) {
        std::vector<float> r;
        if (at + 40 > n || strncmp((const char*)p + at, name, 32) != 0) return r;
        int64_t c; memcpy(&c, p + at + 32, 8); at += 40;
        const size_t b = cnt * (c < 0 ? 4 : 2);  // negative Anzahl: float32
        if ((size_t)(c < 0 ? -c : c) != cnt || at + b > n) return r;
        r.resize(cnt); if (c < 0) memcpy(r.data(), p + at, b); else halb(p + at, r.data(), cnt);
        at += (b + 63) / 64 * 64;
        return r;
    }
    const uint8_t* bytes(const char* name, size_t cnt) {  // ganzzahlige Gewichte, bleiben in der Datei liegen
        if (at + 40 > n || strncmp((const char*)p + at, name, 32) != 0) return nullptr;
        int64_t c; memcpy(&c, p + at + 32, 8); if ((size_t)c != cnt || at + 40 + cnt > n) return nullptr;
        const uint8_t* r = p + at + 40; at += 40 + (cnt + 63) / 64 * 64; return r;
    }
    const int8_t* roh(const char* name, size_t cnt) { return (const int8_t*)bytes(name, cnt); }
};

struct Segnet {
    static constexpr int S = 320;
    std::vector<float> w0, b0, kl, innen; Buf<float> k0;  // erste Faltung 7×7 in float32
    Wino l[4][4]; Schritt2 d1[4], d2[4]; Wino dec[5][2], kopf;

    bool init(const uint8_t* p, size_t n, Pool& pool) {
        Datei f{p, n}; bool ok = n > 8 && memcmp(p, "NTZ1seg", 7) == 0;
        auto get = [&](const std::string& nm, size_t c) { auto r = f.next(nm.c_str(), c); if (r.empty()) ok = false; return r; };
        if (!ok) return false;
        w0 = get("conv1.w", 64 * 49); b0 = get("conv1.b", 64); auto rd = get("conv1.r", 64 * 49);
        if (!ok) return false;
        k0.need(49 * 64); for (int o = 0; o < 64; o++) for (int q = 0; q < 49; q++) k0[q * 64 + o] = w0[o * 49 + q];
        // „conv1.r“: Beitrag der Mittelwerte je Kernstelle – am Bildrand fehlt er dort, wo der Kern über den Rand ragt
        kl = rd; innen.assign(64, 0); for (int c = 0; c < 64; c++) for (int q = 0; q < 49; q++) innen[c] += kl[c * 49 + q];
        const int ch[4] = {64, 128, 256, 512};
        for (int s = 0; s < 4 && ok; s++) for (int c = 0; c < 4; c++) {
            const std::string nm = "l" + std::to_string(s) + "." + std::to_string(c); const int in = c == 0 && s > 0 ? ch[s - 1] : ch[s];
            auto w = get(nm + ".w", (size_t)in * ch[s] * 9); auto b = get(nm + ".b", ch[s]); if (!ok) return false;
            if (c == 0 && s > 0) {
                d1[s].init(w.data(), b.data(), in, ch[s], 3);
                auto w1 = get(nm + "d.w", (size_t)in * ch[s]); auto b1 = get(nm + "d.b", ch[s]); if (!ok) return false;
                d2[s].init(w1.data(), b1.data(), in, ch[s], 1);
            } else l[s][c].init(w.data(), b.data(), in, ch[s], pool);
        }
        const int di[5] = {768, 384, 192, 128, 32}, aus[5] = {256, 128, 64, 32, 16};
        for (int s = 0; s < 5; s++) for (int c = 0; c < 2; c++) {
            const std::string nm = "d" + std::to_string(s) + "." + std::to_string(c); const int in = c ? aus[s] : di[s];
            auto w = get(nm + ".w", (size_t)in * aus[s] * 9); auto b = get(nm + ".b", aus[s]); if (!ok) return false;
            dec[s][c].init(w.data(), b.data(), in, aus[s], pool);
        }
        auto w = get("kopf.w", 16 * 6 * 9); auto b = get("kopf.b", 6); if (!ok) return false;
        kopf.init(w.data(), b.data(), 16, 6, pool);
        return true;
    }

    struct Platz { Arbeit a; Buf<T> r0, x[4], y, z, u; };

    // g: 320×320 Graustufen (0–255), out: 320×320 Klassen
    void run(const uint8_t* g, uint8_t* out, Platz& q) const {
        const int h0 = 160; T* r0 = q.r0.need((size_t)h0 * h0 * 64);
        for (int y = 0; y < h0; y++) {
            float line[64];
            for (int x = 0; x < h0; x++) {
                memcpy(line, b0.data(), sizeof line);
                F4 s[16]; for (int c = 0; c < 16; c++) s[c] = ld4(line + c * 4);
                for (int a = 0; a < 7; a++) {
                    const int yy = y * 2 + a - 3; if (yy < 0 || yy >= S) continue;
                    for (int b = 0; b < 7; b++) {
                        const int xx = x * 2 + b - 3; if (xx < 0 || xx >= S) continue;
                        const float v = g[yy * S + xx]; const float* k = k0.p + (a * 7 + b) * 64;
                        for (int c = 0; c < 16; c++) s[c] = fma4(s[c], ld4(k + c * 4), v);
                    }
                }
                // Mittelwerte abziehen: innen eine feste Summe, am Rand nur die Kernstellen im Bild
                if (y >= 2 && y < h0 - 1 && x >= 2 && x < h0 - 1) { for (int c = 0; c < 16; c++) s[c] = add4(s[c], ld4(&innen[c * 4])); }
                else for (int a = 0; a < 7; a++) for (int b = 0; b < 7; b++) {
                    const int yy = y * 2 + a - 3, xx = x * 2 + b - 3; if (yy < 0 || yy >= S || xx < 0 || xx >= S) continue;
                    for (int c = 0; c < 64; c++) ((float*)s)[c] += kl[c * 49 + a * 7 + b];
                }
                for (int c = 0; c < 8; c++) st(r0 + ((size_t)c * h0 * h0 + y * h0 + x) * 8, max0(from2(s[c * 2], s[c * 2 + 1])));
            }
        }
        // MaxPool 3×3, Schritt 2, Rand 1
        const int h1 = 80; T* x = q.x[0].need((size_t)h1 * h1 * 64); T* y = q.y.need((size_t)h1 * h1 * 64);
        for (int c = 0; c < 8; c++) for (int i = 0; i < h1; i++) for (int j = 0; j < h1; j++) {
            const T* s = r0 + (size_t)c * h0 * h0 * 8; V m = ld(s + ((size_t)i * 2 * h0 + j * 2) * 8);
            for (int a = std::max(0, i * 2 - 1); a <= std::min(h0 - 1, i * 2 + 1); a++) for (int b = std::max(0, j * 2 - 1); b <= std::min(h0 - 1, j * 2 + 1); b++)
                m = vmax(m, ld(s + ((size_t)a * h0 + b) * 8));
            st(x + (((size_t)c * h1 + i) * h1 + j) * 8, m);
        }
        const int ch[4] = {64, 128, 256, 512}; int h = h1;
        for (int s = 0; s < 4; s++) {
            const int cb = ch[s] / 8;
            if (s > 0) {
                const int hh = h / 2; T* nx = q.x[s].need((size_t)hh * hh * ch[s]); T* t = q.y.need((size_t)hh * hh * ch[s]); T* z = q.z.need((size_t)hh * hh * ch[s]);
                conv2(d1[s], x, h, h, t, true); conv2(d2[s], x, h, h, z, false);
                h = hh; Map m{t, cb, h, h, 0}; conv3(l[s][1], &m, 1, z, nx, true, q.a); x = nx; y = t;
            } else {
                Map m{x, cb, h, h, 0}; conv3(l[s][0], &m, 1, nullptr, y, true, q.a);
                Map m2{y, cb, h, h, 0}; conv3(l[s][1], &m2, 1, x, x, true, q.a);
            }
            Map m{x, cb, h, h, 0}; conv3(l[s][2], &m, 1, nullptr, y, true, q.a);
            Map m2{y, cb, h, h, 0}; conv3(l[s][3], &m2, 1, x, x, true, q.a);
        }
        const int aus[5] = {256, 128, 64, 32, 16}; const T* up = x; int ucb = 64; T* bufs[2] = {q.z.need((size_t)S * S * 16), q.u.need((size_t)S * S * 16)};
        for (int s = 0; s < 5; s++) {
            Map m[2] = {{up, ucb, h, h, 1}, {s < 3 ? q.x[2 - s].p : r0, s < 3 ? ch[2 - s] / 8 : 8, h * 2, h * 2, 0}};
            conv3(dec[s][0], m, s < 4 ? 2 : 1, nullptr, bufs[0], true, q.a);
            h *= 2; Map n{bufs[0], aus[s] / 8, h, h, 0}; conv3(dec[s][1], &n, 1, nullptr, bufs[1], true, q.a);
            up = bufs[1]; ucb = aus[s] / 8;
        }
        Map m{up, 2, S, S, 0}; conv3(kopf, &m, 1, nullptr, bufs[0], false, q.a);
        const T* e = bufs[0];
        for (int i = 0; i < S * S; i++) { int b = 0; for (int c = 1; c < 6; c++) if (e[i * 8 + c] > e[i * 8 + b]) b = c; out[i] = (uint8_t)b; }
    }
};

// ---------------------------------------------------------------------------------------------------------------------
// Encoder: ConvNeXt (96/192/384 Kanäle, 3/3/9 Blöcke), Karten als [y][x][Kanal]
struct Encoder {
    struct Norm { std::vector<float> g, b; };
    struct Block { int c = 0; Buf<float> dw, dwb; std::vector<float> gam; Buf<T> f1, b1, f2, b2; Norm n; };
    Buf<T> stem, stemb, ds[2], dsb[2]; Buf<float> proj; std::vector<float> projb, pos; Norm sn, dn[2]; Block bl[15];

    static bool norm(Datei& f, const std::string& nm, int c, Norm& n) { n.g = f.next((nm + ".g").c_str(), c); n.b = f.next((nm + ".h").c_str(), c); return !n.g.empty() && !n.b.empty(); }

    bool init(const uint8_t* p, size_t n, Pool& pool) {
        Datei f{p, n}; if (n < 8 || memcmp(p, "NTZ1enc", 7) != 0) return false;
        bool ok = true; auto get = [&](const std::string& nm, size_t c) { auto r = f.next(nm.c_str(), c); if (r.empty()) ok = false; return r; };
        auto w = get("stem.w", 96 * 16); auto b = get("stem.b", 96); ok = ok && norm(f, "stem", 96, sn); if (!ok) return false;
        stem = pack([&](int o, int i) { return w[o * 16 + i]; }, 16, 96); stemb = packBias(b.data(), 96);
        const int ch[3] = {96, 192, 384}, cnt[3] = {3, 3, 9}; int k = 0;
        for (int s = 0; s < 3; s++) {
            if (s) {
                ok = ok && norm(f, "ds" + std::to_string(s), ch[s - 1], dn[s - 1]);
                auto g = get("ds" + std::to_string(s) + ".w", (size_t)ch[s] * ch[s - 1] * 4); auto gb = get("ds" + std::to_string(s) + ".b", ch[s]); if (!ok) return false;
                const int in = ch[s - 1];  // Eingabe: vier Nachbarn hintereinander (y0x0, y0x1, y1x0, y1x1)
                ds[s - 1] = pack([&](int o, int i) { return g[((size_t)o * in + i % in) * 4 + i / in]; }, in * 4, ch[s]); dsb[s - 1] = packBias(gb.data(), ch[s]);
            }
            for (int j = 0; j < cnt[s]; j++, k++) {
                const std::string nm = "b" + std::to_string(k); const int c = ch[s]; Block& B = bl[k]; B.c = c;
                auto dw = get(nm + ".dw", (size_t)c * 49); auto db = get(nm + ".db", c); ok = ok && norm(f, nm, c, B.n);
                auto f1 = get(nm + ".f1", (size_t)c * c * 4); auto b1 = get(nm + ".b1", c * 4); auto f2 = get(nm + ".f2", (size_t)c * c * 4); auto b2 = get(nm + ".b2", c); auto ga = get(nm + ".ga", c);
                if (!ok) return false;
                B.dw.need((size_t)c * 49); for (int q = 0; q < 49; q++) for (int i = 0; i < c; i++) B.dw[(size_t)(i / 8 * 49 + q) * 8 + i % 8] = dw[(size_t)i * 49 + q];
                B.dwb.need(c); std::copy(db.begin(), db.end(), B.dwb.p); B.b1 = packBias(b1.data(), c * 4); B.b2 = packBias(b2.data(), c); B.gam = ga;
                Buf<T>* ziel[2] = {&B.f1, &B.f2}; // f1: [Eingabe][Ausgabe] wie im MatMul
                pool.run(2, [&](int t) { *ziel[t] = t == 0 ? pack([&](int o, int i) { return f1[(size_t)i * c * 4 + o]; }, c, c * 4) : pack([&](int o, int i) { return f2[(size_t)i * c + o]; }, c * 4, c); });
            }
        }
        auto pw = get("proj.w", 384 * 512); projb = get("proj.b", 512); pos = get("pos", 1280 * 512); if (!ok) return false;
        proj.need(384 * 512); for (int o = 0; o < 32; o++) for (int i = 0; i < 384; i++) for (int q = 0; q < 16; q++) proj[((size_t)o * 384 + i) * 16 + q] = pw[(size_t)i * 512 + o * 16 + q];
        gelu.init();
        return true;
    }
    Gelu gelu;

    // x: [n][c] (float32) → normiert nach y, je Stelle über die Kanäle
    static void layerNorm(const float* x, T* y, int n, int c, const Norm& nn) {
        for (int i = 0; i < n; i++, x += c, y += c) {
            F4 a0 = zero4(), a1 = zero4();
            for (int k = 0; k < c; k += 8) { a0 = add4(a0, ld4(x + k)); a1 = add4(a1, ld4(x + k + 4)); }
            const float mean = sum4(add4(a0, a1)) / c; const F4 mv = dup4(-mean); a0 = zero4(); a1 = zero4();
            for (int k = 0; k < c; k += 8) { const F4 lo = add4(ld4(x + k), mv), hi = add4(ld4(x + k + 4), mv); a0 = fmav4(a0, lo, lo); a1 = fmav4(a1, hi, hi); }
            const float inv = 1.0f / std::sqrt(sum4(add4(a0, a1)) / c + 1e-6f);
            for (int k = 0; k < c; k += 8) {
                const F4 lo = mul4(add4(ld4(x + k), mv), inv), hi = mul4(add4(ld4(x + k + 4), mv), inv);
                st(y + k, from2(fmav4(ld4(&nn.b[k]), lo, ld4(&nn.g[k])), fmav4(ld4(&nn.b[k + 4]), hi, ld4(&nn.g[k + 4]))));
            }
        }
    }

    // n Stellen [n][in] · Gewichte → [n][out]
    static void dense(const T* a, int n, int in, const Buf<T>& w, const Buf<T>& b, T* c, int out) {
        for (int o = 0; o < out; o += 16) gemm(n, a, in, 8, in / 8, w.p + (size_t)o * in, c + o, out, 8, b.p + o, false);
    }

    void block(const Block& B, const float* x, float* y, int H, int W, Pool& pool) const {
        const int c = B.c, chunk = c >= 384 ? 80 : 40, per = (W + chunk - 1) / chunk;
        pool.run(H * per, [&](int job) {
            static thread_local Buf<T> t1, t2; static thread_local Buf<float> t0; const int r = job / per, x0 = job % per * chunk, n = std::min(chunk, W - x0);
            float* d = t0.need((size_t)n * c); T* a = t1.need((size_t)n * c); T* f = t2.need((size_t)n * c * 4);
            const int q0 = std::max(0, 3 - r), q1 = std::min(7, H + 3 - r);
            for (int k = 0; k < c; k += 8) {  // 7×7 je Kanal, acht Kanäle zugleich
                const float* kn = B.dw.p + (size_t)k * 49; const F4 b0 = ld4(B.dwb.p + k), b1 = ld4(B.dwb.p + k + 4);
                for (int i = 0; i < n;) {
                    const int cx = x0 + i; float* o = d + (size_t)i * c + k;
                    if (cx >= 3 && cx + 6 < W && i + 4 <= n) {  // vier Stellen zugleich (genug unabhängige Summen)
                        F4 s[4][2] = {{b0, b1}, {b0, b1}, {b0, b1}, {b0, b1}};
                        for (int q = q0; q < q1; q++) {
                            const float* px = x + ((size_t)(r + q - 3) * W + cx - 3) * c + k; const float* kk = kn + q * 56;
                            for (int e = 0; e < 7; e++, px += c, kk += 8) {
                                const F4 w0 = ld4(kk), w1 = ld4(kk + 4);
                                for (int j = 0; j < 4; j++) { s[j][0] = fmav4(s[j][0], ld4(px + (size_t)j * c), w0); s[j][1] = fmav4(s[j][1], ld4(px + (size_t)j * c + 4), w1); }
                            }
                        }
                        for (int j = 0; j < 4; j++) { st4(o + (size_t)j * c, s[j][0]); st4(o + (size_t)j * c + 4, s[j][1]); }
                        i += 4; continue;
                    }
                    F4 s0 = b0, s1 = b1;
                    for (int q = q0; q < q1; q++) for (int e = std::max(0, 3 - cx); e < std::min(7, W + 3 - cx); e++) {
                        const float* px = x + ((size_t)(r + q - 3) * W + cx + e - 3) * c + k; const float* kk = kn + (q * 7 + e) * 8;
                        s0 = fmav4(s0, ld4(px), ld4(kk)); s1 = fmav4(s1, ld4(px + 4), ld4(kk + 4));
                    }
                    st4(o, s0); st4(o + 4, s1); i++;
                }
            }
            layerNorm(d, a, n, c, B.n);
            dense(a, n, c, B.f1, B.b1, f, c * 4);
            gelu.an(f, (size_t)n * c * 4);
            dense(f, n, c * 4, B.f2, B.b2, a, c);
            const float* in = x + ((size_t)r * W + x0) * c; float* o = y + ((size_t)r * W + x0) * c;
            for (int i = 0; i < n; i++, in += c, o += c, a += c) for (int k = 0; k < c; k += 8) {
                F4 lo, hi; to2(ld(a + k), lo, hi);
                st4(o + k, fmav4(ld4(in + k), lo, ld4(&B.gam[k]))); st4(o + k + 4, fmav4(ld4(in + k + 4), hi, ld4(&B.gam[k + 4])));
            }
        });
    }

    // img: 256×1280 normiert → out: 1280×512. Die Hauptspur (Summe über alle Blöcke) bleibt float32, nur die breiten
    // Zwischenschichten rechnen in halber Genauigkeit – die Hauptspur geht ungenormt in die Ausgabe ein.
    void run(const float* img, float* out, Pool& pool) const {
        int H = 64, W = 320; Buf<float> a((size_t)H * W * 96), b((size_t)H * W * 96); float *x = a.p, *y = b.p;
        pool.run(H, [&](int r) {
            T in[320 * 16], t[320 * 96]; float u[320 * 96];
            for (int i = 0; i < W; i++) for (int q = 0; q < 16; q++) in[i * 16 + q] = (T)img[(size_t)(r * 4 + q / 4) * 1280 + i * 4 + q % 4];
            dense(in, W, 16, stem, stemb, t, 96); breit(t, u, W * 96); layerNorm(u, t, W, 96, sn); breit(t, x + (size_t)r * W * 96, W * 96);
        });
        const int cnt[3] = {3, 3, 9}, ch[3] = {96, 192, 384}; int k = 0;
        for (int s = 0; s < 3; s++) {
            if (s) {
                const int in = ch[s - 1], h = H / 2, w = W / 2;
                pool.run(h, [&](int r) {
                    static thread_local Buf<T> t, n, o; T* p = t.need((size_t)w * in * 4); T* m = n.need((size_t)2 * W * in); T* z = o.need((size_t)w * ch[s]);
                    layerNorm(x + (size_t)r * 2 * W * in, m, 2 * W, in, dn[s - 1]);
                    for (int i = 0; i < w; i++) for (int q = 0; q < 4; q++) memcpy(p + (size_t)(i * 4 + q) * in, m + ((size_t)(q / 2) * W + i * 2 + q % 2) * in, in * sizeof(T));
                    dense(p, w, in * 4, ds[s - 1], dsb[s - 1], z, ch[s]); breit(z, y + (size_t)r * w * ch[s], (size_t)w * ch[s]);
                });
                std::swap(x, y); H = h; W = w;
            }
            for (int j = 0; j < cnt[s]; j++, k++) { block(bl[k], x, y, H, W, pool); std::swap(x, y); }
        }
        pool.run(H * 4, [&](int job) {  // Projektion 384 → 512 in float32, je 20 Stellen
            const int at = job * 20;
            for (int o = 0; o < 512; o += 16) for (int i = 0; i < 20; i += 4) {
                F4 v[4][4]; for (int j = 0; j < 4; j++) for (int q = 0; q < 4; q++) v[j][q] = add4(ld4(&projb[o + q * 4]), ld4(&pos[(size_t)(at + i + j) * 512 + o + q * 4]));
                const float* w = proj.p + (size_t)o * 384; const float* px = x + (size_t)(at + i) * 384;
                for (int e = 0; e < 384; e++, w += 16) for (int j = 0; j < 4; j++) for (int q = 0; q < 4; q++) v[j][q] = fma4(v[j][q], ld4(w + q * 4), px[j * 384 + e]);
                for (int j = 0; j < 4; j++) for (int q = 0; q < 4; q++) st4(out + (size_t)(at + i + j) * 512 + o + q * 4, v[j][q]);
            }
        });
    }
    static void breit(const T* a, float* b, size_t n) { for (size_t i = 0; i < n; i += 8) { F4 lo, hi; to2(ld(a + i), lo, hi); st4(b + i, lo); st4(b + i + 4, hi); } }
};

}  // namespace NETZ_NS
