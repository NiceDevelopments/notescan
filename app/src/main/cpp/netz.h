#pragma once
#include <cstddef>
#include <cstdint>
#include "netz_pool.h"
struct NetzTeil {
    virtual ~NetzTeil() = default;
    virtual int kachel(const uint8_t*, uint8_t*) { return -1; }        // Segmentierung: 320×320 Grau → Klassen 0–5
    virtual int encode(const float*, float*, Pool&) { return -1; }     // Encoder: 256×1280 → 1280×512
    // Decoder: n Zeilen zu 1280×512 → je Zeile bis 608 Zeichen (6 Nummern, Fotostelle x/y) und ihre Anzahl; 1 = abgebrochen
    virtual int decode(int, const float*, int, int, int, int32_t*, float*, int32_t*, const std::function<bool()>&, const std::function<int()>&, Pool&) { return -1; }
    // kleine Netze: n Ausschnitte 5×h×w, dazu je nm Merkmale → je Ausschnitt die Werte der Klassen
    virtual int klein(int, const float*, const float*, int, int, int, float*, Pool&) { return -1; }
};
namespace netz16 { NetzTeil* lade(const uint8_t* p, size_t n, Pool& pool); }
namespace netz32 { NetzTeil* lade(const uint8_t* p, size_t n, Pool& pool); }
