// Vektoren zu 8 Werten: halbe Genauigkeit (ein NEON-Register) oder float32 (zwei Register bzw. SSE)
#pragma once
#include <cmath>
#include <cstring>
#include <vector>
#if defined(__aarch64__)
#include <arm_neon.h>
#endif

namespace NETZ_NS {
#if defined(__aarch64__)
typedef float32x4_t F4;
static inline F4 ld4(const float* p) { return vld1q_f32(p); }
static inline void st4(float* p, F4 v) { vst1q_f32(p, v); }
static inline F4 fma4(F4 s, F4 a, float x) { return vfmaq_n_f32(s, a, x); }
static inline F4 fmav4(F4 s, F4 a, F4 b) { return vfmaq_f32(s, a, b); }
static inline F4 add4(F4 a, F4 b) { return vaddq_f32(a, b); }
static inline F4 mul4(F4 a, float x) { return vmulq_n_f32(a, x); }
static inline F4 zero4() { return vdupq_n_f32(0); }
static inline F4 dup4(float x) { return vdupq_n_f32(x); }
static inline float sum4(F4 a) { return vaddvq_f32(a); }
static inline void halb(const uint8_t* p, float* o, size_t n) {
    size_t i = 0; float16x4_t h;
    for (; i + 4 <= n; i += 4) { memcpy(&h, p + i * 2, 8); vst1q_f32(o + i, vcvt_f32_f16(h)); }
    if (i < n) { uint16_t r[4] = {}; float q[4]; memcpy(r, p + i * 2, (n - i) * 2); memcpy(&h, r, 8); vst1q_f32(q, vcvt_f32_f16(h)); for (size_t k = 0; i < n; i++, k++) o[i] = q[k]; }
}
#else
typedef float F4 __attribute__((vector_size(16)));
static inline F4 ld4(const float* p) { F4 v; memcpy(&v, p, 16); return v; }
static inline void st4(float* p, F4 v) { memcpy(p, &v, 16); }
static inline F4 fma4(F4 s, F4 a, float x) { return s + a * x; }
static inline F4 fmav4(F4 s, F4 a, F4 b) { return s + a * b; }
static inline F4 add4(F4 a, F4 b) { return a + b; }
static inline F4 mul4(F4 a, float x) { return a * x; }
static inline F4 zero4() { return F4{}; }
static inline F4 dup4(float x) { return F4{x, x, x, x}; }
static inline float sum4(F4 a) { return a[0] + a[1] + a[2] + a[3]; }
static inline void halb(const uint8_t* p, float* o, size_t n) {
    for (size_t i = 0; i < n; i++) {
        uint16_t h; memcpy(&h, p + i * 2, 2); const uint32_t s = (h & 0x8000u) << 16, e = (h >> 10) & 31, m = h & 1023; uint32_t r;
        if (e == 0) { o[i] = (s ? -1.0f : 1.0f) * m * 5.9604644775390625e-8f; continue; }
        r = s | (e == 31 ? 0x7f800000u : (e + 112) << 23) | m << 13; memcpy(o + i, &r, 4);
    }
}
#endif

#if defined(NETZ_FP16)
typedef __fp16 T;
typedef float16x8_t V;
static constexpr int MAXN = 8;
static inline V ld(const T* p) { return vld1q_f16(p); }
static inline void st(T* p, V v) { vst1q_f16(p, v); }
static inline V zero() { return vdupq_n_f16(0); }
static inline V add(V a, V b) { return vaddq_f16(a, b); }
static inline V sub(V a, V b) { return vsubq_f16(a, b); }
static inline V mul_n(V a, float x) { return vmulq_n_f16(a, (T)x); }
static inline V fma(V s, V a, V b) { return vfmaq_f16(s, a, b); }
static inline V fma_n(V s, V a, float x) { return vfmaq_n_f16(s, a, (T)x); }
static inline V fms_n(V s, V a, float x) { return vfmsq_n_f16(s, a, (T)x); }
template <int L> static inline V fma_lane(V s, V w, V x) { return vfmaq_laneq_f16(s, w, x, L); }
static inline V max0(V a) { return vmaxq_f16(a, vdupq_n_f16(0)); }
static inline V vmax(V a, V b) { return vmaxq_f16(a, b); }
static inline V from2(F4 a, F4 b) { return vcvt_high_f16_f32(vcvt_f16_f32(a), b); }
static inline void to2(V v, F4& a, F4& b) { a = vcvt_f32_f16(vget_low_f16(v)); b = vcvt_high_f32_f16(v); }

// GELU (exakte Fassung mit erf) als Tabelle über alle Werte halber Genauigkeit
struct Gelu {
    std::vector<T> t;
    void init() {
        t.resize(65536);
        for (int i = 0; i < 65536; i++) { uint16_t h = (uint16_t)i; T x; memcpy(&x, &h, 2); const float v = x; t[i] = std::isnan(v) ? (T)0 : v > 12 ? x : v < -12 ? (T)0 : (T)(0.5f * v * (1 + std::erf(v * 0.70710678f))); }
    }
    void an(T* p, size_t n) const {
        const T* tt = t.data(); uint16_t* q = (uint16_t*)p;
        for (size_t i = 0; i < n; i += 4) { uint64_t u; memcpy(&u, q + i, 8); p[i] = tt[u & 0xffff]; p[i + 1] = tt[(u >> 16) & 0xffff]; p[i + 2] = tt[(u >> 32) & 0xffff]; p[i + 3] = tt[u >> 48]; }
    }
};
#else
typedef float T;
struct V { F4 a, b; };
static constexpr int MAXN = 4;
static inline V ld(const T* p) { return {ld4(p), ld4(p + 4)}; }
static inline void st(T* p, V v) { st4(p, v.a); st4(p + 4, v.b); }
static inline V zero() { return {zero4(), zero4()}; }
static inline V add(V a, V b) { return {a.a + b.a, a.b + b.b}; }
static inline V sub(V a, V b) { return {a.a - b.a, a.b - b.b}; }
static inline V mul_n(V a, float x) { return {mul4(a.a, x), mul4(a.b, x)}; }
static inline V fma(V s, V a, V b) { return {fmav4(s.a, a.a, b.a), fmav4(s.b, a.b, b.b)}; }
static inline V fma_n(V s, V a, float x) { return {fma4(s.a, a.a, x), fma4(s.b, a.b, x)}; }
static inline V fms_n(V s, V a, float x) { return fma_n(s, a, -x); }
#if defined(__aarch64__)
template <int L> static inline V fma_lane(V s, V w, V x) { const F4 q = L < 4 ? x.a : x.b; return {vfmaq_laneq_f32(s.a, w.a, q, L & 3), vfmaq_laneq_f32(s.b, w.b, q, L & 3)}; }
static inline V vmax(V a, V b) { return {vmaxq_f32(a.a, b.a), vmaxq_f32(a.b, b.b)}; }
#else
template <int L> static inline V fma_lane(V s, V w, V x) { const float q = L < 4 ? x.a[L & 3] : x.b[L & 3]; return {s.a + w.a * q, s.b + w.b * q}; }
static inline F4 m4(F4 a, F4 b) { return a > b ? a : b; }
static inline V vmax(V a, V b) { return {m4(a.a, b.a), m4(a.b, b.b)}; }
#endif
static inline V max0(V a) { return vmax(a, zero()); }
static inline V from2(F4 a, F4 b) { return {a, b}; }
static inline void to2(V v, F4& a, F4& b) { a = v.a; b = v.b; }

// GELU mit linear verbundener Tabelle (Schritt 1/512, Fehler < 1e-6)
struct Gelu {
    std::vector<float> t;
    static float g(float v) { return 0.5f * v * (1 + std::erf(v * 0.70710678f)); }
    void init() { t.resize(16 * 512 + 2); for (size_t i = 0; i < t.size(); i++) t[i] = g((float)i / 512 - 8); }
    void an(T* p, size_t n) const {
        for (size_t i = 0; i < n; i++) { const float v = p[i]; if (v >= 8) continue; if (v <= -8) { p[i] = 0; continue; } const float q = (v + 8) * 512; const int k = (int)q; p[i] = t[k] + (t[k + 1] - t[k]) * (q - k); }
    }
};
#endif
}  // namespace NETZ_NS
