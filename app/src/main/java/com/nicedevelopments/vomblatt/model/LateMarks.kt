package com.nicedevelopments.vomblatt.model

/**
 * Nachtrag zu einem schon geöffneten Stück: Fingersätze und Bleistiftnotizen liest die Erkennung erst, wenn die Noten auf dem
 * Bildschirm stehen. [merge] überträgt genau das, was sich dadurch ändert (neue Fingersätze; Bögen und Zeichen, die sich als
 * Bleistift herausstellen), auf den aktuellen Stand – was inzwischen korrigiert wurde, bleibt. Zweimal angewendet ändert sich nichts mehr.
 */
object LateMarks {
    /** [early]: Stand beim Öffnen, [full]: derselbe Stand mit Nachtrag, [now]: was gerade gilt. */
    fun merge(early: Score, full: Score, now: Score): Score {
        val a = early.measures.flatMap { it.chords }.associateBy { it.id }
        val b = full.measures.flatMap { it.chords }.associateBy { it.id }
        var hit = false
        val measures = now.measures.map { m ->
            var here = false
            val chords = m.chords.map { c ->
                val x = a[c.id]; val y = b[c.id]
                if (x == null || y == null || x == y || c.isRest != x.isRest) c else chord(x, y, c).also { if (it != c) { hit = true; here = true } }
            }
            if (here) m.copy(chords = chords) else m
        }
        val out = now.copy(
            measures = if (hit) measures else now.measures,
            pedals = list(early.pedals, full.pedals, now.pedals), dynamics = list(early.dynamics, full.dynamics, now.dynamics),
            slurs = list(early.slurs, full.slurs, now.slurs), words = list(early.words, full.words, now.words),
            chordSymbols = list(early.chordSymbols, full.chordSymbols, now.chordSymbols),
            hairpins = list(early.hairpins, full.hairpins, now.hairpins), spans = list(early.spans, full.spans, now.spans), lyrics = list(early.lyrics, full.lyrics, now.lyrics),
        )
        return if (out == now) now else out
    }

    private fun chord(x: Chord, y: Chord, c: Chord): Chord {
        // Ton für Ton nach der Reihenfolge im Akkord; nach „Ton dazu/weg“ nach der Tonhöhe
        val same = c.notes.size == x.notes.size && x.notes.size == y.notes.size
        val notes = c.notes.mapIndexed { i, n ->
            val p = if (same) x.notes[i] else x.notes.firstOrNull { it.pitch == n.pitch }
            val q = if (same) y.notes[i] else y.notes.firstOrNull { it.pitch == n.pitch }
            if (p == null || q == null || n.finger != p.finger) n else n.copy(finger = q.finger, fingerDx = q.fingerDx, fingerDy = q.fingerDy)
        }
        return c.copy(notes = notes, orn = c.orn - (x.orn - y.orn) + (y.orn - x.orn))
    }

    private fun <T> list(a: List<T>, b: List<T>, now: List<T>): List<T> {
        if (a == b) return now
        val gone = a.toSet() - b.toSet()
        val new = b.filter { it !in a && it !in now }
        return if (gone.isEmpty() && new.isEmpty()) now else now.filter { it !in gone } + new
    }
}
