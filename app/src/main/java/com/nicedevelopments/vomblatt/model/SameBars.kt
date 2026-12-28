package com.nicedevelopments.vomblatt.model

/**
 * Faulenzer: 𝄎 wiederholt den vorigen Takt, 𝄏 mit „2“ die beiden vorigen. Im Modell stehen die Töne als Kopie im Takt
 * (Wiedergabe, Akkorde, Export brauchen nichts davon zu wissen); [Measure.same] sagt dem Notensatz, dass dort nur das Zeichen steht.
 */
object SameBars {
    private fun Measure.of(staff: Int) = chords.filter { it.staff == staff }

    /** Ohne Nummern und Fotostellen: So vergleicht man Kopie und Vorbild. */
    private fun plain(cs: List<Chord>) = cs.map { c -> c.copy(id = 0, notes = c.notes.map { it.copy(imgX = null, imgY = null, finger = null, fingerDx = null, fingerDy = null) }) }

    /** Kopie der Noten von [src]; vorhandene Nummern aus [ids] bleiben, damit eine Auswahl gültig bleibt. */
    private fun copy(src: Measure, to: Measure, staff: Int, ids: List<Long>, next: () -> Long): List<Chord> {
        var k = 0
        return src.of(staff).filter { it.start < to.length }.map { c ->
            c.copy(
                id = ids.getOrNull(k++) ?: next(),
                duration = if (c.wholeMeasureRest) to.length else c.duration,
                notes = c.notes.map { n ->
                    // Haltebögen über den Taktstrich gehören zum Vorbild, nicht zur Wiederholung
                    n.copy(imgX = null, imgY = null, finger = null, fingerDx = null, fingerDy = null, tieStop = n.tieStop && c.start > 0, tieStart = n.tieStart && c.end < src.length)
                },
            )
        }
    }

    private fun merge(m: Measure, staff: Int, cs: List<Chord>) =
        m.copy(chords = (m.chords.filter { it.staff != staff } + cs).sortedWith(compareBy({ it.staff }, { it.voice }, { it.start })))

    /** Takte mit 𝄎, in denen noch nichts steht, mit den Tönen ihres Vorbilds füllen; ohne Vorbild fällt das Zeichen weg. */
    fun fill(score: Score): Score {
        if (score.measures.none { it.same.isNotEmpty() }) return score
        var id = (score.measures.flatMap { m -> m.chords.map { it.id } }.maxOrNull() ?: 0L) + 1
        val ms = score.measures.toMutableList()
        val slurs = score.slurs.toMutableList()
        for (i in ms.indices) for ((staff, back) in ms[i].same) {
            val src = ms.getOrNull(i - back)
            if (src == null || src.of(staff).none { !it.isRest }) { ms[i] = ms[i].copy(same = ms[i].same - staff); continue }
            if (ms[i].of(staff).any { !it.isRest }) continue
            val cs = copy(src, ms[i], staff, emptyList()) { id++ }
            ms[i] = merge(ms[i], staff, cs)
            val now = src.of(staff).map { it.id }.zip(cs.map { it.id }).toMap()
            score.slurs.forEach { s -> val a = now[s.from]; val b = now[s.to]; if (a != null && b != null) slurs.add(Slur(a, b)) }
        }
        return score.copy(measures = ms, slurs = slurs)
    }

    /**
     * Nach einer Korrektur ([before] → [after]): Hat sich das Vorbild geändert, ändert sich die Wiederholung mit. Wurde die Wiederholung
     * selbst geändert, ist sie keine mehr – dann stehen dort die Noten.
     */
    fun sync(before: Score, after: Score): Score {
        if (after.measures.none { it.same.isNotEmpty() } || before.measures.size != after.measures.size) return after
        var id = (after.measures.flatMap { m -> m.chords.map { it.id } }.maxOrNull() ?: 0L) + 1
        val ms = after.measures.toMutableList()
        for (i in ms.indices) for ((staff, back) in ms[i].same) {
            val old = before.measures[i]; val src = ms.getOrNull(i - back) ?: continue
            if (old.same[staff] != back) continue
            if (plain(old.of(staff)) != plain(ms[i].of(staff))) {
                ms[i] = ms[i].copy(same = ms[i].same - staff)
                // zwei Takte unter einem Zeichen: beide ausschreiben
                val partner = if (back == 2) (if (first(ms, i, staff)) i + 1 else i - 1) else -1
                ms.getOrNull(partner)?.let { p -> if (p.same[staff] == back) ms[partner] = p.copy(same = p.same - staff) }
            } else if (plain(before.measures[i - back].of(staff)) != plain(src.of(staff)))
                ms[i] = merge(ms[i], staff, copy(src, ms[i], staff, ms[i].of(staff).map { it.id }) { id++ })
        }
        return if (ms == after.measures) after else after.copy(measures = ms)
    }

    /** Ist Takt [i] der erste der beiden unter einem Zweitakt-Zeichen? */
    fun first(ms: List<Measure>, i: Int, staff: Int): Boolean {
        var k = i
        while (k > 0 && ms[k - 1].same[staff] == 2) k--
        return (i - k) % 2 == 0
    }
}
