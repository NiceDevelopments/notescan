package com.nicedevelopments.vomblatt.engrave

import com.nicedevelopments.vomblatt.model.BarStyle
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.WordKind

/**
 * Zeilenaufteilung bei „2 oder 3“ (Gideon, 30.12.2026): Ein Takt steht nur allein in einer Zeile, wenn danach ein neuer
 * Abschnitt beginnt – oder wenn er neben keinen Nachbarn passt.
 */
object BarGroups {
    /** Beginnt mit Takt [i] ein neuer Abschnitt? Wiederholung, Doppelstrich, neue Tonart, Formteil, Coda. */
    fun sectionStart(score: Score, i: Int): Boolean {
        val m = score.measures.getOrNull(i) ?: return false
        val p = score.measures.getOrNull(i - 1) ?: return false
        // Der 2. Schluss gehört noch zum Abschnitt davor
        if (m.volta > 0) return false
        return p.volta > 0 || p.repeatEnd || p.finalBar || p.bar == BarStyle.DOUBLE || p.bar == BarStyle.HEAVY || m.repeatStart || m.fifths != p.fifths ||
            score.words.any { it.measure == i && (it.kind == WordKind.REHEARSAL || it.kind == WordKind.CODA) }
    }

    /**
     * Teilt Takte neu in Zeilen zu 1–3 (von, bis – ohne bis). [now] ist die Aufteilung nach dem Foto; davon wird nur so weit
     * abgewichen wie nötig, eine Zeile darf dafür Takte zweier Fotozeilen enthalten.
     */
    fun regroup(n: Int, now: List<Pair<Int, Int>>, fits: (Int, Int) -> Boolean, section: (Int) -> Boolean): List<Pair<Int, Int>> {
        val old = now.toSet()
        val breaks = now.map { it.second }.toSet()
        fun cost(a: Int, b: Int): Int {
            var c = if (a to b in old) 0 else b - a - 1
            if (b - a == 1) c += if (section(b)) 1 else 30
            else if (!fits(a, b)) c += 100
            for (i in a + 1 until b) { if (i in breaks) c += 1; if (section(i)) c += 3 }
            return c
        }
        val best = IntArray(n + 1) { if (it == 0) 0 else Int.MAX_VALUE }
        val from = IntArray(n + 1)
        for (b in 1..n) for (a in maxOf(0, b - 3) until b) {
            val c = best[a] + cost(a, b)
            if (c < best[b]) { best[b] = c; from[b] = a }
        }
        val out = ArrayList<Pair<Int, Int>>()
        var b = n
        while (b > 0) { out.add(from[b] to b); b = from[b] }
        return out.reversed()
    }
}
