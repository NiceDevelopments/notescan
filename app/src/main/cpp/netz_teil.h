// Gemeinsame Hülle je Genauigkeit (in netz_fp16.cpp und netz_fp32.cpp eingebunden)
#include "netz.h"
#include "netz_dec.h"
#include "netz_klein.h"
namespace NETZ_NS {
struct Seg : NetzTeil {
    Segnet s; std::vector<Segnet::Platz> plaetze; std::mutex m; std::vector<int> frei;
    int kachel(const uint8_t* g, uint8_t* out) override {
        int k; { std::lock_guard<std::mutex> l(m); k = frei.back(); frei.pop_back(); }
        s.run(g, out, plaetze[k]);
        std::lock_guard<std::mutex> l(m); frei.push_back(k); return 0;
    }
};
struct Enc : NetzTeil {
    Encoder e;
    int encode(const float* x, float* y, Pool& p) override { e.run(x, y, p); return 0; }
};
struct Dec : NetzTeil {
    Decoder d;
    int decode(int n, const float* ctx, int start, int leer, int ende, int32_t* tok, float* ort, int32_t* len, const std::function<bool()>& weiter, const std::function<int()>& bereit, Pool& p) override { return d.lies(n, ctx, start, leer, ende, tok, ort, len, weiter, bereit, p) ? 0 : 1; }
};
struct Kln : NetzTeil {
    Klein k;
    int klein(int n, const float* x, const float* m, int nm, int h, int w, float* out, Pool& p) override {
        if (k.ein != 32 * (h / 16) * (w / 16) + nm) return -1;
        p.run(n, [&](int i) { k.run(x + (size_t)i * 5 * h * w, m + (size_t)i * nm, nm, h, w, out + i * k.aus); });
        return k.aus;
    }
};
NetzTeil* lade(const uint8_t* p, size_t n, Pool& pool) {
    if (n > 8 && memcmp(p, "NTZ1seg", 7) == 0) {
        auto* s = new Seg; if (!s->s.init(p, n, pool)) { delete s; return nullptr; }
        s->plaetze.resize(pool.size()); for (int i = 0; i < pool.size(); i++) s->frei.push_back(i);
        return s;
    }
    if (n > 8 && memcmp(p, "NTZ1dec", 7) == 0) { auto* d = new Dec; if (!d->d.init(p, n, pool)) { delete d; return nullptr; } return d; }
    if (n > 8 && memcmp(p, "NTZ1kln", 7) == 0) { auto* k = new Kln; if (!k->k.init(p, n)) { delete k; return nullptr; } return k; }
    auto* e = new Enc; if (!e->e.init(p, n, pool)) { delete e; return nullptr; }
    return e;
}
}  // namespace NETZ_NS
