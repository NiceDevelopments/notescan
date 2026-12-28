package com.nicedevelopments.vomblatt.model

/**
 * Haltepedal, das nur als Anweisung dasteht: „con Ped.“ heißt, der Spieler tritt es selbst – üblich ist ein Wechsel bei jeder
 * neuen Harmonie. „Ped. simile“ setzt das Muster des letzten ausgeschriebenen Takts fort. „senza Ped.“ und eigene Zeichen beenden beides.
 * Nur für die Wiedergabe.
 */
object AutoPedal {
    fun fill(score: Score): List<PedalMark> {
        val words = score.words.filter { it.kind in setOf(WordKind.CON_PED, WordKind.SENZA_PED, WordKind.PED_SIM) }.sortedBy { score.abs(it.measure, it.tick) }
        if (words.isEmpty()) return score.pedals
        val order = compareBy<PedalMark>({ it.measure }, { it.tick }, { it.type != PedalType.UP })
        val out = score.pedals.toMutableList()
        words.forEachIndexed { i, w ->
            val from = score.abs(w.measure, w.tick)
            val next = words.getOrNull(i + 1)?.let { score.abs(it.measure, it.tick) } ?: Int.MAX_VALUE
            // eigene Zeichen danach gehen vor
            val own = score.pedals.map { score.abs(it.measure, it.tick) }.filter { it > from }.minOrNull() ?: Int.MAX_VALUE
            val until = minOf(next, own, score.measureStarts.last())
            when (w.kind) {
                WordKind.SENZA_PED -> if (score.pedalDownBefore(w.measure, w.tick + 1) || i > 0 && words[i - 1].kind != WordKind.SENZA_PED) out.add(PedalMark(w.measure, w.tick, PedalType.UP))
                WordKind.CON_PED -> {
                    val chords = score.chordSymbols.ifEmpty { score.foundChords }
                    val at = sortedSetOf(from)
                    score.measures.indices.forEach { at.add(score.measureStarts[it]) }
                    chords.zipWithNext { a, b -> if (a.text != b.text) at.add(score.abs(b.measure, b.tick)) }
                    at.filter { it in from until until }.forEachIndexed { k, t -> out.add(place(score, t, if (k == 0) PedalType.DOWN else PedalType.CHANGE)) }
                    if (own != until) out.add(place(score, until, PedalType.UP))
                }
                else -> {
                    val model = score.pedals.filter { score.abs(it.measure, it.tick) <= from && it.type != PedalType.UP }.maxOfOrNull { it.measure } ?: return@forEachIndexed
                    val pattern = score.pedals.filter { it.measure == model }
                    for (m in model + 1 until score.measures.size) for (p in pattern) {
                        val t = score.abs(m, p.tick)
                        if (t in from until until && p.tick < score.measures[m].length) out.add(p.copy(measure = m))
                    }
                }
            }
        }
        return out.distinctBy { Triple(it.measure, it.tick, it.type) }.sortedWith(order)
    }

    private fun place(score: Score, abs: Int, type: PedalType): PedalMark {
        val m = score.measureStarts.indexOfLast { it <= abs }.coerceIn(0, score.measures.size - 1)
        return PedalMark(m, abs - score.measureStarts[m], type)
    }
}
