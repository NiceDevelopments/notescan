package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Akkorde aus den Noten: gegen gedruckte Akkorde und bekannte Stücke. */
class ChordFinderTest {
    private fun load(n: String) = MusicXml.parse(javaClass.getResourceAsStream("/$n.musicxml")!!, "x")
    private fun bars(s: Score) = ChordFinder.find(s).groupBy { it.measure }.mapValues { (_, l) -> l.joinToString(" ") { it.text } }
    private fun piece(fifths: Int, vararg hands: Pair<List<String>, List<String>>) = Score("x", 100, hands.mapIndexed { i, (right, left) ->
        fun line(l: List<String>, staff: Int) = l.mapIndexed { k, names ->
            val d = 96.t / l.size
            val (t, dots) = NoteType.forTicks(d)
            Chord(i * 100L + staff * 50 + k, staff, 1, k * d, t, dots, names.split(' ').filter { it.isNotEmpty() }.map { n ->
                Note(Pitch("CDEFGAB".indexOf(n[0]), n.last().digitToInt(), if ('#' in n) 1 else if ('b' in n) -1 else 0))
            })
        }
        Measure(4, 4, fifths, listOf(Clef.TREBLE, Clef.BASS), line(right, 0) + line(left, 1))
    })

    @Test fun fuer_elise() {
        val b = bars(load("keys/fuer_elise"))
        assertEquals(listOf("Am", "E", "Am", "E7", "Am", "E", "Am", "C", "G", "Am", "E"), (2..12).map { b[it] })
        // der Auftakt hat keinen Akkord und steht nicht als leerer Takt da
        assertTrue(ChordSheet.of(load("keys/fuer_elise"), found = true).text().contains("\n\n| E7 | Am | E  | Am |\n"))
    }

    @Test fun klaviersatz() {
        val b = bars(load("koepfe/klavier_amazing_grace"))
        assertEquals(mapOf(1 to "G", 3 to "C", 4 to "G", 6 to "Em", 7 to "D", 9 to "G", 11 to "C", 12 to "G", 13 to "Em", 14 to "D", 15 to "G"), b)
    }

    /** Ohne die gedruckten Akkorde kommt fast dasselbe heraus – auch aus der Melodie allein („en“). */
    @Test fun wie_gedruckt() {
        for (n in listOf("lyrics/de", "lyrics/en")) {
            val s = load(n); val got = ChordFinder.find(s)
            fun at(l: List<ChordSymbol>, m: Int, t: Int) = l.last { it.measure < m || it.measure == m && it.tick <= t }.text
            val spots = s.measures.indices.flatMap { m -> listOf(m to 0, m to 36.t) }
            val right = spots.count { (m, t) -> at(got, m, t) == at(s.chordSymbols, m, t) }
            assertTrue("$n: $right von ${spots.size}, $got", right >= spots.size - 2)
        }
    }

    /** C–E passt zu C-Dur und a-Moll: Tonart und Umfeld entscheiden. */
    @Test fun mehrdeutig_nach_tonart() {
        val c = piece(0, listOf("G4 C5", "E4 G4") to listOf("C3"), listOf("C5 E5") to listOf(""), listOf("B4 D5") to listOf("G2"), listOf("C5 E5") to listOf("C3"))
        assertEquals("C", ChordFinder.find(c).last { it.measure <= 1 }.text)
        val a = piece(0, listOf("A4 C5") to listOf("A2"), listOf("C5 E5") to listOf(""), listOf("G#4 B4") to listOf("E3"), listOf("A4 C5") to listOf("A2"))
        assertEquals(listOf("Am", "E", "Am"), ChordFinder.find(a).map { it.text })
    }

    @Test fun umkehrung_septime_und_schreibweise() {
        assertEquals(listOf("C/E", "F", "G7", "C"), ChordFinder.find(piece(0, listOf("G4 C5") to listOf("E3"), listOf("A4 C5") to listOf("F3"), listOf("B4 D5 F5") to listOf("G2"), listOf("C5 E5 G5") to listOf("C3"))).map { it.text })
        // in Es-Dur heißt es Ab und Bb, nie G# oder A#
        assertEquals(listOf("Eb", "Ab", "Bb7", "Eb"), ChordFinder.find(piece(-3, listOf("G4 Bb4") to listOf("Eb3"), listOf("Ab4 C5") to listOf("Ab2"), listOf("Ab4 Bb4 D5") to listOf("Bb2"), listOf("G4 Bb4") to listOf("Eb3"))).map { it.text })
        // Durchgangston in der Melodie macht aus C kein Cmaj7
        assertEquals(listOf("C"), ChordFinder.find(piece(0, listOf("E4 G4 C5", "E4 G4 C5", "E4 G4 C5", "B4") to listOf("C3"))).map { it.text })
    }

    /** Einzelnes A über liegendem G ist kein A7/G – eine Umkehrung braucht ihre Terz. */
    @Test fun keine_umkehrung_ohne_terz() {
        val s = piece(1, listOf("B4 D5", "A4") to listOf("G2"), listOf("B4 D5") to listOf("G2"))
        assertTrue(ChordFinder.find(s).toString(), ChordFinder.find(s).none { it.text.startsWith("A") })
    }

    /** Jeder gefundene Akkord lässt sich spielen, transponieren und ausgeben. */
    @Test fun begleitung_ohne_gedruckte_akkorde() {
        for (n in listOf("keys/fuer_elise", "koepfe/god_rest_ye", "voice/lied", "cue/cue")) {
            val s = load(n).copy(chordSymbols = emptyList())
            for (c in s.foundChords) assertNotNull(c.text, Accompaniment.grip(Accompaniment.parse(c.text)!!))
            assertTrue(n, Accompaniment.build(s, Performance.build(s)).isNotEmpty())
            assertTrue(ChordSheet.of(s, found = true).text().contains(s.foundChords.first().text))
        }
        assertTrue(ChordFinder.find(Score("x", 100, emptyList())).isEmpty())
    }
}
