package com.nicedevelopments.vomblatt.model

import com.nicedevelopments.vomblatt.engrave.Engraver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Schlagzeug, Vierteltöne und Cluster: Datei → Modell → Wiedergabe, Speichern und wieder Schreiben. */
class DrumsTest {
    private fun file(attrs: String, notes: String, list: String = "<score-part id=\"P1\"><part-name>X</part-name></score-part>") = MusicXml.parse(
        ("<score-partwise version=\"4.0\"><part-list>$list</part-list><part id=\"P1\"><measure number=\"1\"><attributes><divisions>2</divisions><key><fifths>1</fifths></key>" +
            "<time><beats>4</beats><beat-type>4</beat-type></time>$attrs</attributes>$notes</measure></part></score-partwise>").byteInputStream())
    private val perc = "<clef><sign>percussion</sign><line>2</line></clef>"
    private fun hit(step: String, oct: Int, chord: Boolean = false, head: String = "", inst: String = "") =
        "<note>${if (chord) "<chord/>" else ""}<unpitched><display-step>$step</display-step><display-octave>$oct</display-octave></unpitched><duration>2</duration>" +
            (if (inst.isEmpty()) "" else "<instrument id=\"$inst\"/>") + "<voice>1</voice><type>quarter</type>${if (head.isEmpty()) "" else "<notehead>$head</notehead>"}</note>"
    private fun tone(step: String, alter: String, oct: Int = 4, chord: Boolean = false, head: String = "") =
        "<note>${if (chord) "<chord/>" else ""}<pitch><step>$step</step><alter>$alter</alter><octave>$oct</octave></pitch><duration>2</duration><voice>1</voice><type>quarter</type>${if (head.isEmpty()) "" else "<notehead>$head</notehead>"}</note>"

    private fun again(s: Score) = listOf(ScoreJson.read(ScoreJson.write(s)), MusicXml.parse(MusicXmlWriter.write(s, s.tempo).byteInputStream()))

    private val groove = file(perc, hit("F", 4) + hit("G", 5, true, "x") + hit("C", 5) + hit("G", 5, true, "x") + hit("F", 4) + hit("G", 5, true, "circle-x") + hit("E", 4, inst = "P1-I57"),
        "<score-part id=\"P1\"><part-name>Drums</part-name><score-instrument id=\"P1-I57\"><instrument-name>Cowbell</instrument-name></score-instrument><midi-instrument id=\"P1-I57\"><midi-channel>10</midi-channel><midi-unpitched>57</midi-unpitched></midi-instrument></score-part>")

    @Test fun schlagzeug_spielt_die_richtigen_trommeln() {
        for (s in listOf(groove) + again(groove)) {
            assertEquals(Clef.PERCUSSION, s.measures[0].clefs[0])
            val p = Performance.build(s)
            assertTrue(p.notes.all { it.drum })
            assertEquals(listOf(setOf(36, 42), setOf(38, 42), setOf(36, 46), setOf(56)), p.notes.groupBy { it.tick }.toSortedMap().values.map { l -> l.map { it.midi }.toSet() })
            // jedes gewählte Instrument lässt das Schlagzeug, wie es ist
            assertEquals(p.notes.map { it.midi }, Sounds(right = Instrument.GLOCKENSPIEL).voicing(p.notes).toList())
            assertEquals(Instrument.DRUMS, Sounds(right = Instrument.FLUTE).of(p.notes[0]))
            assertTrue(s.drumStaff(0))
        }
        assertTrue(!ChordFinder.possible(groove))
        assertEquals(groove.measures[0].chords.map { it.notes }, Transpose.apply(groove, 3).measures[0].chords.map { it.notes })
    }

    @Test fun schlagzeug_im_midi_auf_kanal_zehn() {
        val b = MidiFile.write(groove, Performance.build(groove), 100)
        val on = b.indices.filter { it + 2 < b.size && (b[it].toInt() and 0xFF) == 0x99 && b[it + 1].toInt() in 35..81 }
        assertEquals(7, on.size)
        assertTrue(b.none { (it.toInt() and 0xFF) == 0x90 })
    }

    @Test fun schlagzeug_auf_einer_linie() {
        val one = file(perc + "<staff-details><staff-lines>1</staff-lines></staff-details>", hit("E", 4) + hit("F", 4) + hit("D", 4) + hit("E", 4, head = "x"))
        for (s in listOf(one) + again(one)) {
            assertEquals(setOf(0), s.oneLine)
            assertEquals(listOf(34, 35, 33, 34), s.measures[0].chords.map { it.notes[0].pitch.diatonic })
            assertEquals(38, s.measures[0].chords[0].notes[0].drum)
        }
    }

    @Test fun generalbass_bleibt_stehen() {
        val bass = "<clef><sign>F</sign><line>4</line></clef>"
        fun fig(vararg f: String, dur: Int = 0) = "<figured-bass>" + f.joinToString("") { "<figure>$it</figure>" } + (if (dur > 0) "<duration>$dur</duration>" else "") + "</figured-bass>"
        val s = file(bass, tone("C", "0", 3) + fig("<figure-number>6</figure-number>", "<prefix>sharp</prefix><figure-number>4</figure-number>") + tone("D", "0", 3) +
            fig("<figure-number>7</figure-number>", dur = 1) + fig("<figure-number>6</figure-number><suffix>slash</suffix>", dur = 1) + tone("E", "0", 3) + fig("<prefix>flat</prefix>") + tone("F", "0", 3))
        for (x in listOf(s) + again(s)) assertEquals(
            listOf(FiguredBass(0, TPQ, listOf("6", "#4")), FiguredBass(0, 2 * TPQ, listOf("7")), FiguredBass(0, 2 * TPQ + TPQ / 2, listOf("6\\")), FiguredBass(0, 3 * TPQ, listOf("b"))), x.figures)
        assertEquals("\uEA66\uEA55", FiguredBass.glyphs("#4")); assertEquals("\uEA5C", FiguredBass.glyphs("6\\"))
    }

    @Test fun andere_lage_andere_trommel() {
        val c = groove.measures[0].chords[1]
        val i = c.notes.indexOfFirst { it.drum == 38 }
        assertEquals(47, ScoreEdit.step(groove, c.id, i, 1).chordById(c.id)!!.second.notes.first { it.head == Head.NORMAL }.drum)
        assertEquals(groove, ScoreEdit.setAlter(groove, c.id, i, 1))
    }

    @Test fun schlagzeug_neben_dem_klavier_ist_eine_eigene_stimme() {
        fun part(id: String, attrs: String, notes: String) = "<part id=\"$id\"><measure number=\"1\"><attributes><divisions>2</divisions><time><beats>4</beats><beat-type>4</beat-type></time>$attrs</attributes>$notes</measure></part>"
        val s = MusicXml.parse(("<score-partwise version=\"4.0\"><part-list><score-part id=\"P1\"><part-name>Piano</part-name></score-part><score-part id=\"P2\"><part-name>Drumset</part-name></score-part></part-list>" +
            part("P1", "<staves>2</staves><clef number=\"1\"><sign>G</sign><line>2</line></clef><clef number=\"2\"><sign>F</sign><line>4</line></clef>",
                "<note><pitch><step>C</step><octave>5</octave></pitch><duration>8</duration><voice>1</voice><type>whole</type><staff>1</staff></note><backup><duration>8</duration></backup><note><pitch><step>C</step><octave>3</octave></pitch><duration>8</duration><voice>5</voice><type>whole</type><staff>2</staff></note>") +
            part("P2", perc, hit("F", 4) + hit("C", 5) + hit("F", 4) + hit("C", 5)) + "</score-partwise>").byteInputStream())
        assertEquals("Drumset", s.ensemble!!.voices.single().name)
        assertTrue(1 in s.bassStaves && 2 !in s.bassStaves)
        val p = Performance.build(s)
        assertEquals(4, p.notes.count { it.drum }); assertEquals(setOf(72, 48), p.notes.filter { !it.drum }.map { it.midi }.toSet())
    }

    @Test fun vierteltoene() {
        // G-Dur: F mit Viertelton-Kreuz, C mit Dreiviertelkreuz, H mit Viertel-B, H aufgelöst
        val first = file("", tone("F", "0.5") + tone("C", "1.5") + tone("B", "-0.5") + tone("B", "0"))
        for (s in listOf(first) + again(first)) {
            val n = Performance.build(s).notes
            assertEquals(listOf(65 to 50, 61 to 50, 71 to -50, 71 to 0), n.map { it.midi to it.cents })
            val e = Engraver(16f, { 20f })
            assertEquals(listOf("\uE282", "\uE283", "\uE280", "\uE261"), e.accidentals(s.measures[0]).entries.sortedBy { it.key.first }.map { it.value })
        }
        val b = MidiFile.write(first, Performance.build(first), 100)
        assertTrue(b.any { (it.toInt() and 0xFF) == 0xEE } && b.any { (it.toInt() and 0xFF) == 0xEF })
        // ein gewöhnliches Vorzeichen löst den Viertelton ab
        val c = first.measures[0].chords[0]
        assertEquals(66 to 0, Performance.build(ScoreEdit.setAlter(first, c.id, 0, 1)).notes[0].let { it.midi to it.cents })
    }

    @Test fun cluster_spielt_alles_dazwischen() {
        val first = file("", tone("C", "0", 4, head = "cluster") + tone("G", "0", 4, chord = true, head = "cluster"))
        for (s in listOf(first) + again(first)) assertEquals((60..67).toList(), Performance.build(s).notes.map { it.midi }.sorted())
    }
}
