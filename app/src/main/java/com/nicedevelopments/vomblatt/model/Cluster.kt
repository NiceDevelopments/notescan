package com.nicedevelopments.vomblatt.model

/** Cluster: Hand oder Unterarm auf allen Tasten zwischen zwei Tönen. Im Modell stehen nur die beiden Ränder ([Head.CLUSTER]). */
object Cluster {
    /** Dazu die Töne dazwischen, höchstens drei Oktaven. */
    fun fill(notes: List<Note>): List<Note> {
        val edge = notes.filter { it.head == Head.CLUSTER && it.drum == 0 }
        if (edge.size < 2) return notes
        val low = edge.minBy { it.pitch.midi }
        val high = edge.maxOf { it.pitch.midi }
        val there = notes.map { it.pitch.midi }.toSet()
        return notes + (low.pitch.midi + 1 until minOf(high, low.pitch.midi + 37)).filter { it !in there }.map { low.copy(pitch = Pitch.fromMidi(it, false), micro = 0, finger = null, finger2 = null) }
    }
}
