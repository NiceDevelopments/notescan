package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/** Ganzes Stück um Halbtöne verschieben: Tonarten, Noten (richtig geschrieben), Vorschläge und Akkordsymbole. */
object Transpose {
    private fun pc(fifths: Int) = Math.floorMod(7 * fifths, 12)
    private fun letter(fifths: Int) = Math.floorMod(4 * fifths, 7)
    private val NATURAL = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /** Neue Tonart: höchstens sechs Vorzeichen; bei sechs ♯/♭ wie bisher Kreuze bzw. Bs. */
    fun key(fifths: Int, semitones: Int): Int {
        if (Math.floorMod(semitones, 12) == 0) return fifths
        val want = Math.floorMod(pc(fifths) + semitones, 12)
        return (-6..6).filter { pc(it) == want }.minWith(compareBy({ abs(it) }, { if ((it < 0) == (fifths < 0)) 0 else 1 }))
    }

    /** Stammtonschritte, um die sich die Noten im Liniensystem bewegen. */
    private fun steps(fifths: Int, semitones: Int): Int {
        val d = Math.floorMod(letter(key(fifths, semitones)) - letter(fifths), 7)
        // die Oktave, die am nächsten an der Verschiebung liegt
        return (-3..3).map { d + 7 * it }.minBy { abs(it * 12 - semitones * 7) }
    }

    fun pitch(p: Pitch, fifths: Int, semitones: Int): Pitch {
        val midi = p.midi + semitones
        val moved = p.shiftDiatonic(steps(fifths, semitones))
        fun alterOf(q: Pitch) = midi - q.copy(alter = 0).midi
        val a = alterOf(moved)
        if (abs(a) <= 1) return moved.copy(alter = a)
        // Doppelvorzeichen vermeiden: denselben Ton einfacher schreiben, wenn es geht
        return listOf(moved.shiftDiatonic(1), moved.shiftDiatonic(-1)).map { it.copy(alter = alterOf(it)) }.minBy { abs(it.alter) }.takeIf { abs(it.alter) <= 1 }
            ?: moved.copy(alter = a)
    }

    private val ROOT = Regex("^([A-H])(b|#)?(.*)$")

    /** Akkordsymbol („Am“, „F#7/C#“). [german]: H = h, B = b – so geschrieben, wie das Blatt es tut. */
    fun chord(text: String, fifths: Int, semitones: Int, german: Boolean): String = chord(text, german) { pitch(it, fifths, semitones) }

    /** Akkordsymbole einer transponierenden Einzelstimme: notiert ↔ klingend. */
    fun chords(symbols: List<ChordSymbol>, measures: List<Measure>, shift: Shift?, sounding: Boolean): List<ChordSymbol> {
        if (shift == null || symbols.isEmpty()) return symbols
        val german = german(symbols)
        return symbols.map { c ->
            val key = measures.getOrNull(c.measure)?.fifths ?: 0
            c.copy(text = chord(c.text, german) { if (sounding) shift.sounding(it, key) else shift.written(it, key) })
        }
    }

    /** Dieselben Akkorde mit H und B ([h]) oder international mit B und Bb geschrieben. */
    fun spelled(symbols: List<ChordSymbol>, h: Boolean): List<ChordSymbol> {
        val german = german(symbols)
        return symbols.map { it.copy(text = chord(it.text, german, h) { p -> p }) }
    }

    private fun german(symbols: List<ChordSymbol>) = symbols.any { it.text.startsWith("H") || "/H" in it.text }

    private fun chord(text: String, german: Boolean, out: Boolean = german, move: (Pitch) -> Pitch): String {
        fun root(s: String): String {
            val m = ROOT.find(s) ?: return s
            val (l, acc, rest) = m.destructured
            var step = "CDEFGAB".indexOf(if (l == "H") "B" else l)
            var alter = when (acc) { "b" -> -1; "#" -> 1; else -> 0 }
            if (german && l == "B" && acc.isEmpty()) alter = -1
            val p = move(Pitch(step, 4, alter))
            step = p.step; alter = p.alter
            val name = if (out && step == 6) (if (alter == -1) "B" else if (alter == 0) "H" else "H#")
            else "CDEFGAB"[step] + when (alter) { -1 -> "b"; 1 -> "#"; else -> "" }
            return name + rest
        }
        val cut = text.indexOf('/')
        return if (cut > 0) root(text.substring(0, cut)) + "/" + root(text.substring(cut + 1)) else root(text)
    }

    fun apply(score: Score, semitones: Int): Score {
        if (semitones == 0) return score
        val german = german(score.chordSymbols)
        return score.copy(
            measures = score.measures.map { m ->
                m.copy(fifths = key(m.fifths, semitones), chords = m.chords.map { c ->
                    c.copy(
                        notes = c.notes.map { if (it.drum > 0) it else it.copy(pitch = pitch(it.pitch, m.fifths, semitones)) }.sortedBy { it.pitch.diatonic },
                        graces = c.graces.map { g -> g.map { pitch(it, m.fifths, semitones) } },
                    )
                })
            },
            chordSymbols = score.chordSymbols.map { c -> c.copy(text = chord(c.text, score.measures.getOrNull(c.measure)?.fifths ?: 0, semitones, german)) },
        )
    }

    /** Größter Schritt nach unten und oben, bei dem das Stück auf der Klaviatur bleibt. */
    fun range(score: Score): IntRange {
        val all = score.measures.flatMap { m -> m.chords.flatMap { c -> c.notes.filter { it.drum == 0 }.map { it.pitch.midi } } }
        val lo = all.minOrNull() ?: 60; val hi = all.maxOrNull() ?: 60
        return -(lo - 21).coerceIn(0, 12)..(108 - hi).coerceIn(0, 12)
    }
}
