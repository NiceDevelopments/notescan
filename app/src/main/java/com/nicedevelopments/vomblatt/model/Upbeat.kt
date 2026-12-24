package com.nicedevelopments.vomblatt.model

/**
 * Unvollständige Takte: Auftakt und Takte, die ein Wiederholungszeichen teilt. Sie sind so lang wie ihre Noten – sonst
 * entstünde beim Abspielen eine Lücke bis zum Taktende, und der rote Punkt meldete einen Fehler, der keiner ist.
 */
object Upbeat {
    /** Ende der Noten eines Takts, wenn alle Stimmen gemeinsam aufhören; sonst null. Ganztaktige Pausen zählen nicht. */
    fun contentEnd(m: Measure): Int? {
        val voices = m.chords.filterNot { it.wholeMeasureRest }.groupBy { it.staff to it.voice }.values
        if (voices.isEmpty() || m.chords.none { !it.isRest }) return null
        // Lücken innerhalb einer Stimme sind Lesefehler, kein Auftakt
        for (v in voices) {
            var at = 0
            for (c in v.sortedBy { it.start }) { if (c.start != at) return null; at = c.end }
        }
        return voices.map { v -> v.maxOf { it.end } }.distinct().singleOrNull()
    }

    private fun Measure.shorten(ticks: Int) = copy(actual = ticks, chords = chords.map { if (it.wholeMeasureRest) it.copy(duration = ticks) else it })

    /**
     * Kurze Takte erkennen und auf ihre wirkliche Länge setzen. [declared]: in der MusicXML-Datei ausdrücklich als
     * unvollständig bezeichnete Takte (`implicit="yes"`).
     */
    fun mark(score: Score, declared: Set<Int> = emptySet()): Score {
        val ms = score.measures
        if (ms.size < 2) return score
        val short = ms.map { m -> contentEnd(m)?.takeIf { it in 1 until m.full } }
        val cut = HashMap<Int, Int>()
        for (i in declared) short.getOrNull(i)?.let { cut[i] = it }
        // Auftakt: höchstens der halbe Takt – oder er ergänzt sich mit dem Ende eines Abschnitts zum ganzen
        short[0]?.let { p ->
            val completes = ms.indices.any { i -> i > 0 && short[i]?.let { it + p == ms[i].full } == true && (i == ms.size - 1 || ms[i].repeatEnd) }
            if (p * 2 <= ms[0].full || completes) cut[0] = p
        }
        for (i in 1 until ms.size) {
            val a = short[i] ?: continue
            val m = ms[i]
            val next = ms.getOrNull(i + 1)
            // geteilt: dieser Takt und der folgende ergeben zusammen einen, dazwischen steht ein Wiederholungszeichen
            val b = short.getOrNull(i + 1)
            if (next != null && b != null && a + b == m.full && next.full == m.full && (m.repeatEnd || next.repeatStart)) { cut[i] = a; cut[i + 1] = b }
            // Ende eines Abschnitts, das der Auftakt ergänzt
            val p = cut[0]
            if (p != null && a + p == m.full && (m.repeatEnd || i == ms.size - 1)) cut[i] = a
            // Schluss einer Klammer, den der Beginn des wiederholten Abschnitts ergänzt
            if (m.repeatEnd) {
                val s = (i downTo 1).firstOrNull { ms[it].repeatStart }
                val q = s?.let { short[it] }
                if (s != null && s != i && q != null && a + q == m.full) { cut[i] = a; cut[s] = q }
            }
        }
        if (cut.isEmpty()) return score
        return score.copy(measures = ms.mapIndexed { i, m -> cut[i]?.let { m.shorten(it) } ?: m })
    }

    /** Taktzahlen wie auf dem Blatt: Auftakt = 0, die zweite Hälfte eines geteilten Takts zählt nicht noch einmal. */
    fun numbers(ms: List<Measure>): IntArray {
        val out = IntArray(ms.size)
        var n = 0
        for ((i, m) in ms.withIndex()) {
            if (!(i == 0 && m.actual > 0 && ms.size > 1) && !isSecondHalf(ms, i)) n++
            out[i] = n
        }
        return out
    }

    private fun isSecondHalf(ms: List<Measure>, i: Int): Boolean {
        val m = ms[i]; val p = ms.getOrNull(i - 1) ?: return false
        return i > 1 && m.actual > 0 && p.actual > 0 && p.full == m.full && p.actual + m.actual == m.full
    }

    /** Wie viel des vollen Takts vor diesem Takt „fehlt“ (Auftakt, zweite Hälfte) – für Betonung und Metronom. */
    fun offset(ms: List<Measure>, i: Int): Int {
        val m = ms[i]
        return if (m.actual > 0 && (i == 0 || isSecondHalf(ms, i) || m.repeatStart)) m.full - m.actual else 0
    }
}
