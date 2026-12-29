package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/**
 * Ist ein Foto scharf genug zum Lesen? Gemessen wird, welcher Anteil des örtlichen Kontrasts an der steilsten Kante eines Feldes
 * auf einen einzigen Bildpunkt fällt (bei 1350 Punkten auf der kurzen Seite). Scharfe Handyfotos liegen über 0,5, unscharfe unter 0,3
 * (tools/make_messblatt.py, 28.12.2026). Felder ohne Druck zählen nicht.
 */
object Sharpness {
    const val SIDE = 1350
    const val BLURRED = 0.27f
    private const val CELL = 54

    /** [luma] Helligkeit 0…255 zeilenweise; null, wenn zu wenig Druck im Bild ist. */
    fun of(luma: IntArray, w: Int, h: Int): Float? {
        val found = ArrayList<Float>()
        val hist = IntArray(256)
        var y0 = CELL
        while (y0 + 2 * CELL < h) {
            var x0 = CELL
            while (x0 + 2 * CELL < w) {
                hist.fill(0)
                var low = 255; var edge = 0
                for (y in y0 until y0 + CELL) for (x in x0 until x0 + CELL) {
                    val v = luma[y * w + x]
                    hist[v]++
                    if (v < low) low = v
                    if (x + 1 < x0 + CELL) edge = maxOf(edge, abs(luma[y * w + x + 1] - v))
                    if (y + 1 < y0 + CELL) edge = maxOf(edge, abs(luma[(y + 1) * w + x] - v))
                }
                var rest = CELL * CELL / 50; var high = 255   // helle 2 % außen vor
                while (high > 0 && rest >= hist[high]) rest -= hist[high--]
                if (high - low >= 60) found += edge.toFloat() / (high - low)
                x0 += CELL
            }
            y0 += CELL
        }
        if (found.size < 25) return null
        found.sort()
        return found[found.size / 2]
    }

    fun blurred(luma: IntArray, w: Int, h: Int): Boolean = of(luma, w, h)?.let { it < BLURRED } ?: false
}
