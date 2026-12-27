package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.model.*
import org.junit.Assert.*
import org.junit.Test

/** Nachtrag von Fingersätzen und Notizen in ein schon geöffnetes (und vielleicht schon korrigiertes) Stück. */
class LateMarksTest {
    private fun chord(id: Long, start: Int, vararg steps: Int, orn: Set<Orn> = emptySet()) =
        Chord(id, 0, 1, start, NoteType.QUARTER, 0, steps.map { Note(Pitch(it, 4, 0)) }, orn = orn)

    private val early = Score(
        "Stück", 90,
        listOf(Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(
            chord(1, 0, 0, 2, 4), chord(2, 24, 1, orn = setOf(Orn.FERMATA, Orn.TENUTO)), chord(3, 48, 2), chord(4, 72, 3)))),
        slurs = listOf(Slur(1, 2), Slur(3, 4)), chordSymbols = listOf(ChordSymbol(0, 0, "C")),
    )

    private fun Score.chord(id: Long, f: (Chord) -> Chord) = copy(measures = measures.map { m -> m.copy(chords = m.chords.map { if (it.id == id) f(it) else it }) })
    private fun Score.at(id: Long) = measures.flatMap { it.chords }.first { it.id == id }

    /** Dazu: Fingersatz am Dreiklang und an der dritten Note; weg: Fermate und erster Bogen (waren Bleistift). */
    private val full = early
        .chord(1) { c -> c.copy(notes = c.notes.mapIndexed { i, n -> n.copy(finger = listOf(1, 3, 5)[i], fingerDx = 0f, fingerDy = -4f + i) }) }
        .chord(2) { it.copy(orn = setOf(Orn.TENUTO)) }
        .chord(3) { c -> c.copy(notes = c.notes.map { it.copy(finger = 2) }) }
        .copy(slurs = listOf(Slur(3, 4)))

    @Test fun ohne_korrektur_kommt_genau_der_volle_stand_heraus() {
        val m = LateMarks.merge(early, full, early)
        assertEquals(full, m)
        assertSame(m, LateMarks.merge(early, full, m))
    }

    @Test fun korrekturen_bleiben() {
        // inzwischen: Ton verschoben, Note in Pause verwandelt, Bogen gesetzt, Akzent gesetzt
        val now = early
            .chord(1) { c -> c.copy(notes = c.notes.mapIndexed { i, n -> if (i == 2) n.copy(pitch = Pitch(5, 4, 0)) else n }) }
            .chord(3) { it.copy(notes = emptyList()) }
            .chord(4) { it.copy(accent = true) }
            .let { it.copy(slurs = it.slurs + Slur(2, 4)) }
        val m = LateMarks.merge(early, full, now)
        assertEquals(listOf(0, 2, 5), m.at(1).notes.map { it.pitch.step })
        assertEquals(listOf(1, 3, 5), m.at(1).notes.map { it.finger })
        assertEquals(setOf(Orn.TENUTO), m.at(2).orn)
        assertTrue(m.at(3).isRest)
        assertTrue(m.at(4).accent)
        assertEquals(listOf(Slur(3, 4), Slur(2, 4)), m.slurs)
        assertEquals(m, LateMarks.merge(early, full, m))
    }

    @Test fun ton_dazu_und_geloeschter_akkord() {
        val now = early
            .chord(1) { c -> c.copy(notes = listOf(Note(Pitch(0, 4, 0)), Note(Pitch(1, 4, 0)), Note(Pitch(2, 4, 0)), Note(Pitch(4, 4, 0)))) }
            .let { it.copy(measures = it.measures.map { m -> m.copy(chords = m.chords.filter { c -> c.id != 2L }) }) }
        val m = LateMarks.merge(early, full, now)
        assertEquals(listOf(1, null, 3, 5), m.at(1).notes.map { it.finger })
        assertEquals(listOf(1L, 3L, 4L), m.measures[0].chords.map { it.id })
    }

    @Test fun ohne_nachtrag_bleibt_das_stueck_unberuehrt() { assertSame(early, LateMarks.merge(early, early, early)) }

    @Test fun die_gelesene_zeile_bleibt_beim_nachtrag_stehen() {
        val raw = MusicXml.parse(javaClass.getResourceAsStream("/lyrics/en.musicxml")!!)
        fun lay(s: Score) = com.nicedevelopments.vomblatt.engrave.Engraver(16f, { 20f }).layout(s, 700f, marginX = 40f, topPad = 20f)
        val late = raw.copy(measures = raw.measures.map { m -> m.copy(chords = m.chords.map { c -> c.copy(notes = c.notes.map { it.copy(finger = 3) }) }) })
        val a = lay(raw); val b = lay(late)
        assertTrue(a.systems.size >= 5 && a.systems.size == b.systems.size)
        for (k in a.systems.indices) {
            val top = if (k == 0) 0f else a.systems[k - 1].bottom + 1f
            assertEquals(b.systems[k].staffTops[0] - a.systems[k].staffTops[0], com.nicedevelopments.vomblatt.ui.movedBy(a, b, top), 0.01f)
        }
        assertTrue(com.nicedevelopments.vomblatt.ui.movedBy(a, b, a.systems[3].bottom + 1f) > 0f)
        assertEquals(0f, com.nicedevelopments.vomblatt.ui.movedBy(a, a, 0f), 0f)
    }
}
