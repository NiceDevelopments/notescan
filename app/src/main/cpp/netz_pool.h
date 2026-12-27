// Kleiner Fadenvorrat: Aufgaben 0..n−1 werden aus einer Schlange geholt – schnelle Kerne nehmen von selbst mehr.
// Zwischen zwei Aufträgen warten die Helfer kurz (höchstens ~60 µs) wach, danach schlafen sie: Der Decoder gibt je Notenzeichen
// viele sehr kleine Aufträge, ein Wecken über das Betriebssystem wäre dort teurer als die Arbeit selbst.
#pragma once
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <functional>
#include <mutex>
#include <thread>
#include <vector>

class Pool {
    std::vector<std::thread> t; std::mutex m, einer; std::condition_variable los;
    std::atomic<uint64_t> z{0};  // Auftragsnummer << 32 | nächste Aufgabe
    std::atomic<const std::function<void(int)>*> f{nullptr}; std::atomic<uint32_t> n{0};
    std::atomic<int> offen{0}, schlafen{0}; std::atomic<bool> ende{false}; uint32_t nr = 0;

    static void pause() {
#if defined(__aarch64__)
        __asm__ __volatile__("yield");
#elif defined(__x86_64__)
        __builtin_ia32_pause();
#endif
    }
    static int64_t us() { return std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(); }

    // Aufgaben des Auftrags a holen; ist er vorbei (Nummer geändert), schlägt der Tausch fehl
    void arbeite(uint32_t a) {
        for (;;) {
            uint64_t v = z.load(); if ((uint32_t)(v >> 32) != a) return;
            const auto* g = f.load(); const uint32_t k = n.load(), i = (uint32_t)v; if (i >= k) return;
            if (!z.compare_exchange_weak(v, v + 1)) continue;
            (*g)((int)i); offen.fetch_sub(1);
        }
    }

public:
    explicit Pool(int faeden) {
        for (int i = 1; i < faeden; i++) t.emplace_back([this] {
            uint32_t gesehen = 0;
            for (;;) {
                const int64_t t0 = us(); uint32_t a;
                for (int q = 0; (a = (uint32_t)(z.load() >> 32)) == gesehen && !ende; q++) {
                    pause();
                    if ((q & 63) == 63 && us() - t0 > 60) {
                        std::unique_lock<std::mutex> l(m); schlafen++;
                        los.wait(l, [&] { return ende || (uint32_t)(z.load() >> 32) != gesehen; }); schlafen--;
                    }
                }
                if (ende) return;
                gesehen = a; if (!(a & 1)) arbeite(a);  // ungerade Nummer: Auftrag wird gerade ausgetauscht
            }
        });
    }
    ~Pool() { { std::lock_guard<std::mutex> l(m); ende = true; } los.notify_all(); for (auto& x : t) x.join(); }
    int size() const { return (int)t.size() + 1; }

    void run(int k, const std::function<void(int)>& g) {
        if (k <= 0) return;
        if (k == 1 || t.empty()) { for (int i = 0; i < k; i++) g(i); return; }
        std::lock_guard<std::mutex> nurEiner(einer);
        z = (uint64_t)++nr << 32; f = &g; n = (uint32_t)k; offen = k; z = (uint64_t)++nr << 32;
        if (schlafen > 0) { std::lock_guard<std::mutex> l(m); los.notify_all(); }
        arbeite(nr);
        for (int q = 0; offen > 0; q++) if (q < 4000) pause(); else std::this_thread::yield();
    }
};
