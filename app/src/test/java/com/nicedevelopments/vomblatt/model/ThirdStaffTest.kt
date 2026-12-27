package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Eine Stimme neben den beiden Händen: Name des Knopfs, Orgelpedal unter dem Klavier. */
class ThirdStaffTest {
    private fun note(p: String, d: Int, type: String, staff: Int = 0, text: String? = null) =
        "<note><pitch><step>${p[0]}</step><octave>${p[1]}</octave></pitch><duration>$d</duration><voice>${if (staff == 2) 5 else 1}</voice><type>$type</type>" +
            (if (staff > 0) "<staff>$staff</staff>" else "") + (text?.let { "<lyric number=\"1\"><syllabic>single</syllabic><text>$it</text></lyric>" } ?: "") + "</note>"
    private fun clef(sign: String, n: Int = 0) = "<clef${if (n > 0) " number=\"$n\"" else ""}><sign>$sign</sign><line>${if (sign == "G") 2 else 4}</line></clef>"
    private val head = "<divisions>1</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>"
    private val hands = "<attributes>$head<staves>2</staves>${clef("G", 1)}${clef("F", 2)}</attributes>" + note("E5", 4, "whole", 1) + "<backup><duration>4</duration></backup>" + note("C3", 4, "whole", 2)
    private fun solo(sign: String, pitch: String, text: String? = null) = "<attributes>$head${clef(sign)}</attributes>" + note(pitch, 4, "whole", 0, text)
    private fun score(vararg parts: Pair<String, String>) = MusicXml.parse(
        ("<score-partwise version=\"3.1\"><part-list>" + parts.withIndex().joinToString("") { (i, p) -> "<score-part id=\"P$i\"><part-name>${p.first}</part-name></score-part>" } + "</part-list>" +
            parts.withIndex().joinToString("") { (i, p) -> "<part id=\"P$i\"><measure number=\"1\">${p.second}</measure></part>" } + "</score-partwise>").byteInputStream())

    @Test fun name_der_dritten_stimme() {
        assertNull(score("Piano" to hands).third)
        assertEquals(Third.SONG, score("Voice" to solo("G", "G4", "Nacht"), "Piano" to hands).third)
        assertEquals(Third.MELODY, score("Violin" to solo("G", "G4"), "Piano" to hands).third)
        // Bassstimme über dem Klavier bleibt oben
        val cello = score("Cello" to solo("F", "C3"), "Piano" to hands)
        assertEquals(Third.MELODY, cello.third); assertNull(cello.below)
        assertEquals(Third.PEDAL, score("Organ" to hands, "Pedal" to solo("F", "C2")).third)
        // so heißen die Stimmen aus der Erkennung
        assertEquals(Third.PEDAL, score("Piano" to hands, "Voice" to solo("F", "C2")).third)
        assertEquals(Third.BASS, score("Piano" to hands, "Bass Guitar" to solo("F", "C2")).third)
    }

    @Test fun orgelpedal_steht_unten() {
        val s = score("Organ" to hands, "Pedal" to solo("F", "C2"))
        assertEquals(Below(2, true), s.below)
        assertEquals(listOf(76, 48, 36), Performance.build(s).notes.sortedBy { it.staff }.map { it.midi })
        assertEquals(listOf(0, 1, 2), Performance.build(s).notes.map { it.staff }.sorted())
        // Speichern und Export behalten die Lage
        assertEquals(s.below, ScoreJson.read(ScoreJson.write(s)).below)
        val again = MusicXml.parse(MusicXmlWriter.write(s).byteInputStream())
        assertEquals(s.below, again.below)
        assertEquals(s.measures[0].chords.map { it.staff to it.notes.map { n -> n.pitch } }, again.measures[0].chords.map { it.staff to it.notes.map { n -> n.pitch } })
    }

    @Test fun chor_ueber_der_orgel_hat_eigene_stimmen() {
        val s = score("Choir" to solo("G", "G4", "Nacht"), "Organ" to hands, "Pedal" to solo("F", "C2"))
        assertEquals(listOf("Choir", "Pedal"), s.ensemble!!.voices.map { it.name })
        assertEquals(listOf(2, 0, 1, 3), s.rows)
        assertEquals(setOf(1, 3), s.bassStaves)
        assertEquals(listOf(67, 36), Performance.build(s).notes.filter { it.staff >= 2 }.map { it.midi })
    }
}
