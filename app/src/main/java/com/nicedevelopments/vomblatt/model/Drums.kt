package com.nicedevelopments.vomblatt.model

import org.w3c.dom.Element

/**
 * Schlagzeug: Im Schlagzeugschlüssel ist die Lage keine Tonhöhe, sondern ein Instrument. [Note.drum] nennt es als General-MIDI-Taste
 * (36 = große Trommel, 38 = kleine Trommel, 42 = geschlossene Hi-Hat …), 0 = gewöhnlicher Ton.
 */
object Drums {
    val KEYS = 35..81
    /** MIDI-Kanal 10. */
    const val CHANNEL = 9
    const val SNARE = 38

    /** Welche Hi-Hat verstummt, wenn eine andere anschlägt. */
    val HIHAT = setOf(42, 44, 46)

    /** Übliche Belegung (Lage wie im Violinschlüssel, [diatonic]: C4 = 28), wenn die Datei nichts dazu sagt oder das Blatt ein Foto ist. */
    fun at(diatonic: Int, head: Head): Int = when (head) {
        Head.CROSS, Head.CIRCLE_X, Head.DIAMOND -> when {
            diatonic <= 32 -> 44                                   // Hi-Hat mit dem Fuß
            diatonic <= 36 -> 37                                   // auf den Rand der kleinen Trommel
            diatonic <= 38 -> if (head == Head.DIAMOND) 53 else 51 // Ride-Becken, Glocke
            diatonic == 39 -> if (head == Head.CIRCLE_X) 46 else 42
            diatonic <= 41 -> 49
            else -> 57
        }
        Head.TRIANGLE -> if (diatonic >= 40) 81 else 56
        else -> when {
            diatonic <= 30 -> 35; diatonic == 31 -> 36
            diatonic == 32 -> 41; diatonic == 33 -> 43; diatonic == 34 -> 45
            diatonic == 35 -> 38
            diatonic == 36 -> 47; diatonic == 37 -> 48; diatonic == 38 -> 50
            else -> 49
        }
    }

    /** `score-instrument` → Taste, aus der Stimmenliste einer Datei (`midi-unpitched` zählt ab 1). */
    internal fun table(root: Element): Map<String, Int> {
        val out = HashMap<String, Int>()
        val all = root.getElementsByTagName("midi-instrument")
        for (i in 0 until all.length) (all.item(i) as? Element)?.let { e ->
            val key = e.getElementsByTagName("midi-unpitched").item(0)?.textContent?.trim()?.toDoubleOrNull()?.toInt() ?: return@let
            if (key - 1 in KEYS) out[e.getAttribute("id")] = key - 1
        }
        return out
    }
}
