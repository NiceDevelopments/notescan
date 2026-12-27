package com.nicedevelopments.vomblatt.model

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

/**
 * Was im Foto hinter dem Buchstaben eines Akkordsymbols steht: Wahrscheinlichkeit für ♭ bzw. ♯, dazu der Buchstabe selbst
 * ([root], [sure]). [bass]: dasselbe für den Basston hinter dem Schrägstrich („Gm/B♭“).
 */
data class ChordLook(val root: Char, val sure: Float, val flat: Float, val sharp: Float, val bass: ChordLook? = null)

/**
 * Sieht sich Akkordsymbole im Bild an. Die Texterkennung kennt das ♭ nicht: Sie lässt es weg („B“) oder liest „B»“, „D>“, „Et“
 * (Rückmeldung aus dem Forum, 27.12.2026). Ein kleines neuronales Netz (24 × 36 Bildpunkte → Buchstabe und Zeichen dahinter),
 * trainiert mit künstlich gesetzten Akkorden in rund 50 Schriften: `tools/make_chord_eye.py` → `assets/chords.bin`.
 */
class ChordEye(data: ByteArray) {
    private val hidden: Int
    private val scale: FloatArray
    private val first: ByteArray
    private val firstBias: FloatArray
    private val second: FloatArray
    private val secondBias: FloatArray

    init {
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        require(b.int == ROWS && b.int == COLS)
        hidden = b.int
        fun floats(n: Int) = FloatArray(n) { b.float }
        scale = floats(hidden); firstBias = floats(hidden); second = floats(hidden * OUT); secondBias = floats(OUT)
        first = ByteArray(ROWS * COLS * hidden).also { b.get(it) } // je verdecktem Knoten eine Zeile
    }

    /**
     * Akkordsymbol im Kasten [l]…[b] eines Fotos mit [width] × [height] Bildpunkten; [region] liefert Grauwerte eines Ausschnitts (x, y, Breite, Höhe).
     * [slash]: Der Kasten beginnt genau am Buchstaben, links davon steht der Schrägstrich. null, wenn dort kein Buchstabe zu sehen ist.
     */
    fun look(width: Int, height: Int, l: Float, t: Float, r: Float, b: Float, slash: Boolean = false, region: (Int, Int, Int, Int) -> IntArray): ChordLook? {
        val x = patch(width, height, l, t, r, b, slash, region) ?: return null
        val out = secondBias.copyOf()
        for (k in 0 until hidden) {
            var s = 0f
            val at = k * x.size
            for (i in x.indices) if (x[i] != 0f) s += x[i] * first[at + i]
            s = s * scale[k] + firstBias[k]
            if (s > 0f) for (o in 0 until OUT) out[o] += s * second[k * OUT + o]
        }
        fun soft(from: Int, to: Int): FloatArray {
            val top = (from until to).maxOf { out[it] }
            val e = FloatArray(to - from) { exp(out[from + it] - top) }; val sum = e.sum()
            return FloatArray(e.size) { e[it] / sum }
        }
        val letter = soft(0, LETTERS.length); val sign = soft(LETTERS.length, OUT)
        val best = letter.indices.maxByOrNull { letter[it] }!!
        return ChordLook(LETTERS[best], letter[best], sign[1], sign[2])
    }

    /** Ausschnitt auf einheitliche Schriftgröße gebracht (Buchstabe links, 16 Punkte hoch); 0 = Papier, 1 = Druck. Muss genau so rechnen wie `norm` im Trainingsskript. */
    internal fun patch(width: Int, height: Int, l: Float, t: Float, r: Float, b: Float, slash: Boolean, region: (Int, Int, Int, Int) -> IntArray): FloatArray? {
        val h = b - t
        if (h < 6 || b <= 0 || r <= 0 || l >= width || t >= height) return null
        val ax = maxOf(0, (l - 1.1f * h).toInt()); val ay = maxOf(0, (t - 0.4f * h).toInt())
        val w = minOf(width, (l + 2.6f * h).toInt() + 1) - ax; val n = minOf(height, (b + 0.4f * h).toInt() + 1) - ay
        if (n < 6 || w < 8) return null
        val g = region(ax, ay, w, n)
        val top = maxOf(0, maxOf(0, t.toInt()) - ay); val bottom = minOf(n, b.toInt() + 1 - ay)
        val paper = quantile(g.copyOf(), 0.75f)
        val cx0 = maxOf(0, (l - 0.3f * h).toInt()) - ax; val cx1 = minOf(width, (l + 0.9f * h).toInt() + 1) - ax
        if (bottom <= top || cx1 <= cx0) return null
        val core = IntArray((bottom - top) * (cx1 - cx0)) { g[(top + it / (cx1 - cx0)) * w + cx0 + it % (cx1 - cx0)] }
        val ink = quantile(core, 0.04f)
        if (paper - ink < 18) return null
        val v = FloatArray(g.size) { (((paper - g[it]) / (paper - ink) - 0.1f) / 0.9f).coerceIn(0f, 1f) }
        val high = FloatArray(w) { x -> var m = 0f; for (y in top until bottom) m = maxOf(m, v[y * w + x]); m }
        // linker Rand des Buchstabens
        val from = maxOf(0, (l - (if (slash) 0.08f else 0.3f) * h).toInt() - ax); val to = minOf(w, maxOf(1, (l + 0.4f * h).toInt() - ax))
        var x0 = (from until to).firstOrNull { high[it] > 0.5f } ?: return null
        if (!slash) {
            // Der Kasten beginnt manchmal mitten im Buchstaben: nach links, solange Tinte kommt. Ist er sehr schmal, umfasst er oft nur das
            // Zeichen hinter dem Buchstaben – dann auch über die kleine Lücke davor.
            val lim = maxOf(0, (l - 0.9f * h).toInt() - ax)
            val hop = if (r - l < 0.45f * h) (0.2f * h).toInt() else 0
            while (x0 > lim) {
                val step = (1..hop + 1).firstOrNull { x0 - it >= lim && high[x0 - it] > 0.4f } ?: break
                x0 -= step
            }
        }
        // Höhe des Buchstabens
        val wide = minOf(w, x0 + maxOf(3, (0.55f * h).toInt()))
        val row = BooleanArray(n) { y -> (x0 until wide).any { v[y * w + it] > 0.45f } }
        val c = (top + bottom) / 2
        var y0 = row.indices.filter { row[it] }.minByOrNull { kotlin.math.abs(it - c) } ?: return null
        var y1 = y0
        while (y0 > 0 && row[y0 - 1]) y0--
        while (y1 < n - 1 && row[y1 + 1]) y1++
        var cap = y1 - y0 + 1f; var start = y0.toFloat()
        if (cap < 0.5f * h || cap > 1.3f * h) { start = top + 0.1f * h; cap = 0.8f * h }
        val s = cap / CAP
        val out = FloatArray(ROWS * COLS)
        for (i in 0 until ROWS * 3) {
            val ys = start + (i + 0.5f) / 3 * s - 4 * s - 0.5f
            if (ys < -1 || ys > n) continue
            val yy = ys.coerceIn(0f, n - 1.001f); val a = yy.toInt(); val fy = yy - a
            for (j in 0 until COLS * 3) {
                val xs = x0 + (j + 0.5f) / 3 * s - 2 * s - 0.5f
                if (xs < -1 || xs > w) continue
                val xx = xs.coerceIn(0f, w - 1.001f); val q = xx.toInt(); val fx = xx - q
                out[i / 3 * COLS + j / 3] += (v[a * w + q] * (1 - fy) * (1 - fx) + v[(a + 1) * w + q] * fy * (1 - fx) + v[a * w + q + 1] * (1 - fy) * fx + v[(a + 1) * w + q + 1] * fy * fx) / 9
            }
        }
        return out
    }

    private fun quantile(a: IntArray, q: Float): Float {
        a.sort()
        val p = q * (a.size - 1); val i = p.toInt()
        return a[i] + (a[minOf(i + 1, a.size - 1)] - a[i]) * (p - i)
    }

    private companion object {
        const val ROWS = 24
        const val COLS = 36
        const val CAP = 16
        const val LETTERS = "ABCDEFGH"
        const val OUT = 11
    }
}
