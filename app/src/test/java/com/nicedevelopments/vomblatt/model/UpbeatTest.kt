package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Auftakt, geteilte Takte und mehrere Stimmen (24.t.12.t.2026). */
class UpbeatTest {
    private fun load(p: String) = File("src/test/resources/$p").inputStream().use { MusicXml.parse(it) }

    private fun m(ticks: List<Int>, rep: Boolean = false, start: Boolean = false): Measure {
        var at = 0
        return Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), ticks.map { d ->
            val (t, dots) = ScoreEdit.pieces(d).single()
            Chord(++id, 0, 1, at, t, dots, listOf(Note(Pitch(0, 5, 0)))).also { at += d }
        }, repeatEnd = rep, repeatStart = start)
    }
    private var id = 0L

    @Test fun fuer_elise_auftakt() {
        val s = load("keys/fuer_elise.musicxml")
        assertEquals(12.t, s.measures[0].length)
        assertEquals(0, s.numbers[0]); assertEquals(1, s.numbers[1])
        assertTrue("kein roter Punkt am Auftakt", !s.measures[0].suspicious())
        val p = Performance.build(s)
        assertEquals("Takt 1 folgt ohne Lücke", 12.t, p.timeline[1].tick)
        // Betonung und Metronom: der Auftakt liegt vor der Eins
        assertEquals(24.t, p.timeline[0].lead)
    }

    @Test fun geteilter_takt_an_der_wiederholung() {
        val s = Upbeat.mark(Score("x", 100, listOf(m(listOf(24.t)), m(listOf(96.t)), m(listOf(72.t), rep = true), m(listOf(24.t)), m(listOf(96.t)), m(listOf(72.t)))))
        assertEquals(listOf(24.t, 96.t, 72.t, 24.t, 96.t, 72.t), s.measures.map { it.length })
        assertEquals(listOf(0, 1, 2, 2, 3, 4), s.numbers.toList())
    }

    @Test fun lesefehler_bleibt_lesefehler() {
        // ein zu kurzer Takt mitten im Stück ist kein Auftakt – der rote Punkt muss bleiben
        val s = Upbeat.mark(Score("x", 100, listOf(m(listOf(96.t)), m(listOf(72.t)), m(listOf(96.t)))))
        assertEquals(listOf(96.t, 96.t, 96.t), s.measures.map { it.length })
        assertTrue(s.measures[1].suspicious())
        // auch vorn: drei Viertel ohne Ergänzung am Schluss
        assertEquals(96.t, Upbeat.mark(Score("x", 100, listOf(m(listOf(72.t)), m(listOf(96.t))))).measures[0].length)
    }

    @Test fun speichern_behaelt_den_auftakt() {
        val s = load("keys/fuer_elise.musicxml")
        assertEquals(s, ScoreJson.read(ScoreJson.write(s)))
    }

    @Test fun auftakt_verlaengern() {
        val s = Upbeat.mark(Score("x", 100, listOf(m(listOf(24.t)), m(listOf(96.t)))))
        val c = s.measures[0].chords[0]
        val t = ScoreEdit.setDuration(s, c.id, NoteType.HALF, 0)
        assertEquals(48.t, t.measures[0].length)
        assertTrue(!t.measures[0].suspicious())
    }

    @Test fun gesang_und_klavier() {
        for (f in listOf("voice/lied.musicxml", "voice/lied_foto.musicxml")) {
            val s = load(f)
            assertEquals(f, listOf(0, 1, 2), s.staves)
            val by = s.measures.flatMap { it.chords }.filter { !it.isRest }.groupBy { it.staff }
            assertEquals(f, 3, by.size)
            assertEquals(f, Clef.BASS, s.measures[0].clefs[1])
            val ids = s.measures.flatMap { it.chords }.map { it.id }
            assertEquals("$f: eindeutige Kennungen", ids.size, ids.toSet().size)
            // Gesang ist die Melodie über dem Klavier, die linke Hand liegt unten
            fun mean(st: Int) = by.getValue(st).flatMap { it.notes }.map { it.pitch.midi }.average()
            assertTrue(f, mean(1) < mean(0) && mean(0) <= mean(2) + 2)
            assertTrue(Performance.build(s).notes.map { it.staff }.toSet() == setOf(0, 1, 2))
        }
    }
}
