package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Dur oder Moll aus den Noten (KeyMode). */
class KeyModeTest {
    @Test fun grundtoene() {
        assertEquals(0 to 0, KeyMode.majorTonic(0))    // C
        assertEquals(5 to 0, KeyMode.minorTonic(0))    // a
        assertEquals(2 to 0, KeyMode.minorTonic(1))    // e
        assertEquals(1 to 0, KeyMode.minorTonic(-1))   // d
        assertEquals(6 to -1, KeyMode.minorTonic(-5))  // b-Moll
        assertEquals(4 to 1, KeyMode.minorTonic(5))    // gis-Moll
        assertEquals(5 to 1, KeyMode.minorTonic(7))    // ais-Moll
        assertEquals(0 to -1, KeyMode.majorTonic(-7))  // Ces
    }

    @Test fun namen() {
        assertEquals("a-Moll", Score.keyName(0, true))
        assertEquals("fis-Moll", Score.keyName(3, true))
        assertEquals("b-Moll", Score.keyName(-5, true))
        assertEquals("C-Dur", Score.keyName(0))
    }

    /** Für Elise (gemeinfrei, verovio-Fassung der Store-Grafiken): a-Moll – Schluss auf A, Leitton gis. */
    @Test fun fuer_elise_ist_moll() {
        val s = File("src/test/resources/keys/fuer_elise.musicxml").inputStream().use { MusicXml.parse(it) }
        assertTrue("Punkte ${KeyMode.minorScore(s)}", s.minor)
        assertEquals("a-Moll", s.keyName)
    }

    @Test fun stufe_zwei_bleibt_dur() {
        val s = File("src/test/resources/stufe2.musicxml").inputStream().use { MusicXml.parse(it) }
        assertFalse("Punkte ${KeyMode.minorScore(s)}", s.minor)
    }

    /** Akkordfolge als Klaviersatz: Bass ganze Note, rechts zwei halbe Dreiklänge. */
    private fun song(fifths: Int, chords: String): Score {
        var id = 0L
        return Score("x", 100, chords.split(' ').map { c ->
            val root = "C D EF G A B".indexOf(c[0]).also { require(it >= 0) }
            val third = if (c.endsWith("m")) 3 else 4
            val right = listOf(0, third, 7).map { Note(Pitch.fromMidi(60 + (root + it) % 12, fifths < 0)) }
            Measure(4, 4, fifths, listOf(Clef.TREBLE, Clef.BASS), listOf(
                Chord(id++, 0, 1, 0, NoteType.HALF, 0, right), Chord(id++, 0, 1, 48, NoteType.HALF, 0, right),
                Chord(id++, 1, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch.fromMidi(36 + root, fifths < 0))))))
        })
    }

    /** Offenes Ende (kreisende Popfolgen, einzelne Seiten): dann entscheidet der Anfang. */
    @Test fun offenes_ende() {
        fun name(f: Int, c: String) = song(f, c).keyName
        assertEquals("e-Moll", name(1, "Em C G D Em C G D"))
        assertEquals("a-Moll", name(0, "Am C G F Am C G F"))
        assertEquals("C-Dur", name(0, "C G Am F C G Am F"))
        assertEquals("G-Dur", name(1, "G D Em Bm C G C D"))
        // der Schluss auf dem Grundton wiegt mehr als der Anfang
        assertEquals("G-Dur", name(1, "Em C D G"))
        assertEquals("G-Dur", name(1, "C C Em Em C C Em Em C C G G"))
    }

    /** Am Ende klingt nur noch ein Melodie-C über zerlegtem a-Moll: Der Bass des Takts entscheidet. */
    @Test fun schluss_mit_zerlegter_begleitung() {
        val s = song(0, "Am E Am")
        val bass = listOf(45, 52, 57).mapIndexed { i, m -> Chord(900L + i, 1, 1, i * 12, NoteType.EIGHTH, 0, listOf(Note(Pitch.fromMidi(m, false)))) }
        val tune = listOf(76, 72).mapIndexed { i, m -> Chord(950L + i, 0, 1, i * 48, NoteType.HALF, 0, listOf(Note(Pitch.fromMidi(m, false)))) }
        val t = s.copy(measures = s.measures.dropLast(1) + s.measures.last().copy(chords = tune + bass))
        assertEquals("a-Moll", t.keyName)
    }

    /**
     * Echte Erkennungsergebnisse (geschützte Stücke, nur lokal in tools/_homr/test/keys – nicht im öffentlichen Repo).
     * Fehlen die Dateien, wird nichts geprüft.
     */
    @Test fun echte_stuecke() {
        val dir = File("../tools/_homr/test/keys")
        val expect = mapOf("summer_reggae" to false, "bohemian" to false, "coming_home" to false, "harmony" to false)
        for ((name, minor) in expect) {
            val f = File(dir, "$name.json")
            if (!f.exists()) continue
            val s = ScoreJson.read(f.readText())
            println("$name: ${s.keyName} (Punkte ${KeyMode.minorScore(s)})")
            assertEquals(name, minor, s.minor)
        }
    }
}
