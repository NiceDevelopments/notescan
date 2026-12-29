package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tabulatur in Dateien: unter einer Notenzeile entfällt sie, allein wird sie zu Noten. Material: tools/make_tab_test.py */
class TabTest {
    private fun load(name: String) = MusicXml.parse(javaClass.getResourceAsStream("/$name")!!)

    @Test
    fun tab_unter_noten_klingt_nicht_doppelt() {
        val s = load("tab_gitarre.musicxml")
        assertEquals(1, s.staves.size)
        assertEquals(8, s.measures.size)
        assertEquals(listOf("C4", "G4", "C5", "G4"), s.measures[0].chords.map { it.notes.single().pitch.name() })
        assertTrue(s.measures.all { m -> m.chords.none { it.staff == 1 } })
    }

    @Test
    fun tab_allein_wird_zu_noten() {
        val s = load("tab_allein.musicxml")
        assertEquals(1, s.staves.size)
        assertEquals(Clef.TREBLE_8, s.measures[0].clefs[0])
        assertEquals(listOf(48, 55, 60, 55), s.measures[0].chords.map { it.notes.single().pitch.midi })
        assertEquals(4, s.measures[4].chords.first().notes.size)
    }
}
