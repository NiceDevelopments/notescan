package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Übergebundene Töne, die im nächsten Takt in zwei Stimmen stehen (Liederbuch: ein Bogen je Strophe). */
class TieTest {
    private fun chord(id: Long, start: Int, dur: Int, ts: Boolean = false, te: Boolean = false) = Chord(
        id = id, staff = 0, voice = 1, start = start, duration = dur,
        type = if (dur == 2 * TPQ) NoteType.HALF else NoteType.QUARTER, dots = 0,
        notes = listOf(Note(Pitch(0, 0, 5), tieStart = ts, tieStop = te)),
    )

    private fun play(vararg measures: List<Chord>): List<Pair<Int, Int>> {
        val score = Score("t", 100, measures.map { Measure(4, 4, 0, listOf(Clef.TREBLE), it) })
        return Performance.build(score).notes.map { it.tick to it.tick + it.length }
    }

    @Test fun ein_ton_statt_zwei_anschlaegen() {
        val a = play(
            listOf(chord(1, 2 * TPQ, 2 * TPQ, ts = true)),
            listOf(chord(2, 0, TPQ, te = true), chord(3, 0, 2 * TPQ, te = true), chord(4, 2 * TPQ, TPQ)),
        )
        assertEquals(listOf(2 * TPQ, 6 * TPQ), a.map { it.first })   // gehaltener Ton, dann der neue
        assertEquals(6f * TPQ, a[0].second.toFloat(), 3f.toInt().t.toFloat())            // so lang wie die längere Stimme
    }

    @Test fun bogen_geht_in_einer_stimme_weiter() {
        val a = play(
            listOf(chord(1, 2 * TPQ, 2 * TPQ, ts = true)),
            listOf(chord(2, 0, 2 * TPQ, ts = true, te = true), chord(3, 0, 2 * TPQ, te = true), chord(4, 2 * TPQ, TPQ, te = true)),
        )
        assertEquals(1, a.size)
        assertEquals(7f * TPQ, a[0].second.toFloat(), 3f.toInt().t.toFloat())
    }

    @Test fun einklang_klingt_so_lang_wie_die_laengere_stimme() {
        val a = play(listOf(chord(1, 0, 2 * TPQ), chord(2, 0, TPQ), chord(3, 2 * TPQ, TPQ)))
        assertEquals(listOf(0, 0, 2 * TPQ), a.map { it.first })
        assertEquals(a[0].second, a[1].second)
        assertEquals(2f * TPQ, a[1].second.toFloat(), 3f.toInt().t.toFloat())
    }
}
