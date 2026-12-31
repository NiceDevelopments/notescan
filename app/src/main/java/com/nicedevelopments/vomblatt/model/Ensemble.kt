package com.nicedevelopments.vomblatt.model

/**
 * Transponierendes Instrument: So viel höher klingt es, als es notiert ist (B-Trompete −2 Halbtöne, −1 Stammton).
 * Im Modell stehen immer klingende Töne und klingende Tonarten; nur Notenbild, Korrektur und MusicXML rechnen um.
 */
data class Shift(val chromatic: Int, val diatonic: Int) {
    /** So viele Quinten liegt die notierte Tonart über der klingenden (B-Trompete +2). */
    val fifths: Int get() = 12 * diatonic - 7 * chromatic

    /** Notierte Tonart zur klingenden; mehr als sieben Vorzeichen schreibt man gleichnamig anders (8 ♯ → 4 ♭). */
    fun key(concert: Int): Int = fold(concert + fifths)

    fun concertKey(written: Int): Int = fold(written - fifths)

    fun written(p: Pitch, concert: Int): Pitch = move(p, -diatonic + enharmonic(concert), p.midi - chromatic)

    fun sounding(p: Pitch, concert: Int): Pitch = move(p, diatonic - enharmonic(concert), p.midi + chromatic)

    /** Für die Einstellungen; Gegenstück [parse]. */
    fun store(): String = "$chromatic,$diatonic"

    companion object {
        fun parse(s: String?): Shift? = s?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 && it[0] != 0 }?.let { Shift(it[0], it[1]) }
    }

    /** Der Ton, der bei einem notierten C klingt – mit dem Namen der Stimmung (Fes, nicht E). */
    val tone: Pitch get() = Pitch(0, 5, 0).let { move(it, diatonic, it.midi + chromatic) }

    private fun fold(f: Int) = if (f > 7) f - 12 else if (f < -7) f + 12 else f
    private fun enharmonic(concert: Int) = (concert + fifths).let { if (it > 7) 1 else if (it < -7) -1 else 0 }
    private fun move(p: Pitch, steps: Int, midi: Int): Pitch = p.shiftDiatonic(steps).let { it.copy(alter = midi - it.copy(alter = 0).midi) }
}

/** Eine Notenzeile der Partitur, [staff] wie bei [Chord.staff]. Klavierzeilen: 0 und 1, der Name steht bei 0. */
data class PartLine(val staff: Int, val name: String = "", val shift: Shift? = null)

/** Klammer vor den Zeilen [first]..[last] (Stelle in [Ensemble.lines]). [bars]: Die Taktstriche laufen durch alle Zeilen. */
data class PartGroup(val first: Int, val last: Int, val brace: Boolean, val bars: Boolean, /** Klammer gezeichnet (sonst nur gemeinsame Taktstriche). */ val sign: Boolean = true)

/**
 * Mehrstimmiger Satz (Gideon 27.12.2026: „die App sollte das durchaus auch dann unterstützen können“): drei und mehr eigenständige
 * Stimmen oder ein Satz ohne Klavier. [lines] von oben nach unten. Ein Klavier darin behält die Systeme 0 und 1; ohne Klavier ist
 * die oberste Stimme System 0 und System 1 bleibt frei.
 */
data class Ensemble(val lines: List<PartLine>, val groups: List<PartGroup> = emptyList()) {
    fun line(staff: Int): PartLine? = lines.firstOrNull { it.staff == staff }

    /** Zeilen, die sich einzeln schalten lassen; die beiden Klavierzeilen haben ihre Handknöpfe. */
    val voices: List<PartLine> get() = if (lines.any { it.staff == 1 }) lines.filter { it.staff > 1 } else lines
}
