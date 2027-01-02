package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Stufe 2: Wörter, Akkordsymbole, Gabeln, Sprünge – lesen, speichern, spielen. Prüfblatt: tools/make_s2_test.py */
class Stufe2Test {
    private val s = File("src/test/resources/stufe2.musicxml").inputStream().use { MusicXml.parse(it) }

    @Test fun woerter_werden_erkannt() {
        assertEquals(WordKind.DC, WordKind.of("D.C. al Fine"))
        assertEquals(WordKind.DS_AL_CODA, WordKind.of("D.S. al Coda"))
        assertEquals(WordKind.RIT, WordKind.of("poco rit."))
        assertEquals(WordKind.RIT, WordKind.of("rall."))
        assertEquals(WordKind.A_TEMPO, WordKind.of("a tempo"))
        assertEquals(WordKind.CRESC, WordKind.of("poco a poco cresc."))
        assertEquals(WordKind.DIM, WordKind.of("dim."))
        assertEquals(WordKind.SIM, WordKind.of("sim."))
        assertEquals(WordKind.UNA_CORDA, WordKind.of("una corda"))
        assertEquals(WordKind.TEMPO, WordKind.of("Allegro moderato"))
        assertEquals(118, WordKind.tempoOf("Allegro moderato"))
        assertEquals(WordKind.FINE, WordKind.of("Fine"))
        assertNull(WordKind.of("Florian Tekale"))
        assertNull(WordKind.of("Am"))
    }

    @Test fun pruefblatt_wird_gelesen() {
        assertEquals(12, s.measures.size)
        assertEquals(listOf("C", "G", "Am", "F", "C", "Em/B", "Dm7", "G7", "F/G", "Bb", "Am", "C"), s.chordSymbols.map { it.text })
        assertEquals(listOf(Hairpin(0, 0, 1, 96.t, true), Hairpin(2, 0, 3, 96.t, false)), s.hairpins)
        val kinds = s.words.map { it.measure to it.kind }
        assertTrue(kinds.containsAll(listOf(
            0 to WordKind.REHEARSAL, 0 to WordKind.TEMPO, 4 to WordKind.CRESC, 5 to WordKind.SIM, 6 to WordKind.RIT,
            8 to WordKind.A_TEMPO, 9 to WordKind.UNA_CORDA, 10 to WordKind.TRE_CORDE, 7 to WordKind.FINE, 11 to WordKind.DC,
        )))
        assertEquals(80, s.tempo) // Andante, keine Metronomzahl
        assertEquals(s, ScoreJson.read(ScoreJson.write(s)))
    }

    @Test fun dc_al_fine_springt_an_den_anfang() {
        assertEquals((0..11).toList() + (0..7).toList(), Performance.order(s))
    }

    @Test fun dc_al_coda() {
        val w = listOf(
            WordMark(1, 0, 0, "To Coda", WordKind.TO_CODA), WordMark(2, 96.t, 0, "D.C. al Coda", WordKind.DC_AL_CODA),
            WordMark(3, 0, 0, "Coda", WordKind.CODA),
        )
        val sc = s.copy(measures = s.measures.take(4), words = w)
        assertEquals(listOf(0, 1, 2, 0, 1, 3), Performance.order(sc))
    }

    /** Waldpolka-Partitur: „D.C. al Coda (mit Wh.)“ spielt die Wiederholungen noch einmal und verlässt den Anfang erst im zweiten Durchgang. */
    @Test fun dc_al_coda_mit_wiederholungen() {
        val base = s.measures[0].copy(repeatStart = false, repeatEnd = false, volta = 0)
        fun piece(second: Int, text: String) = s.copy(
            measures = (0 until 10).map { i -> base.copy(repeatStart = i == 1 || i == 5, repeatEnd = i == 3 || i == 6, volta = when (i) { 3 -> 1; 4 -> second; else -> 0 }) },
            words = listOf(WordMark(4, 48.t, 0, "Coda", WordKind.CODA), WordMark(6, 72.t, 0, text, WordKind.DC_AL_CODA), WordMark(7, 0, 0, "Coda", WordKind.CODA)),
        )
        val first = listOf(0, 1, 2, 3, 1, 2, 4, 5, 6, 5, 6)
        for (second in listOf(2, 0)) {   // die Klammer „2.“ kann übersehen sein
            assertEquals(first + listOf(0, 1, 2, 3, 1, 2, 4, 7, 8, 9), Performance.order(piece(second, "D.C. al Coda (mit Wh.)")))
            assertEquals(first + listOf(0, 1, 2, 4, 7, 8, 9), Performance.order(piece(second, "D.C. al Coda")))
        }
        // Absprung mitten in der Wiederholung: erst im letzten Durchgang
        val mid = piece(2, "D.C. al Coda con rep.").let { p -> p.copy(words = p.words.map { if (it.measure == 4) it.copy(measure = 2) else it }) }
        assertEquals(first + listOf(0, 1, 2, 3, 1, 2, 7, 8, 9), Performance.order(mid))
        for (x in listOf("mit Wh.", "m. Wdh.", "mit Wiederholungen", "con repetizione", "with repeats", "avec reprises")) assertTrue(x, WordKind.withRepeats("D.C. al Coda ($x)"))
        for (x in listOf("D.C. al Coda", "D.C. al Fine", "D.C. senza rep.")) assertTrue(x, !WordKind.withRepeats(x))
    }

    /** Summer Reggae (Pixel 29.11.): 1./2. Schluss, Wiederholung, D.C., danach Coda mit eigener Wiederholung. */
    @Test fun dc_ueberspringt_gespielte_wiederholungen_aber_nicht_die_der_coda() {
        val base = s.measures[0]
        val ms = (0 until 12).map { i ->
            base.copy(
                repeatStart = i == 5 || i == 9,
                repeatEnd = i == 3 || i == 8 || i == 10,
                volta = when (i) { 3 -> 1; 4 -> 2; else -> 0 },
            )
        }
        val sc = s.copy(measures = ms, words = listOf(WordMark(8, 72.t, 1, "D.C.", WordKind.DC), WordMark(9, 0, 0, "Coda", WordKind.CODA)))
        val first = listOf(0, 1, 2, 3, 0, 1, 2, 4, 5, 6, 7, 8, 5, 6, 7, 8)
        val afterDc = listOf(0, 1, 2, 4, 5, 6, 7, 8) // nur der 2. Schluss, T. 6–9 einmal
        val coda = listOf(9, 10, 9, 10, 11)          // Wiederholung der Coda gilt
        assertEquals(first + afterDc + coda, Performance.order(sc))
    }

    /** Sprungzeichen als Grafik (vomblatt_signs): zwei Coda-Zeichen ohne „To Coda“, Segno als Sprungziel. */
    @Test fun coda_zeichen_ohne_wort_und_segno() {
        val ms = s.measures.take(12).map { it.copy(repeatStart = false, repeatEnd = false, volta = 0) }
        val dc = s.copy(measures = ms, words = listOf(
            WordMark(3, 72.t, 0, "Coda", WordKind.CODA), WordMark(7, 72.t, 0, "D.C. al Coda", WordKind.DC_AL_CODA),
            WordMark(8, 0, 0, "Coda", WordKind.CODA),
        ))
        assertEquals((0..7).toList() + (0..3).toList() + (8..11).toList(), Performance.order(dc))
        // Absprung-Zeichen genau über dem Taktstrich (am Anfang von T. 5) gilt für das Ende von T. 4
        val dc2 = dc.copy(words = dc.words.map { if (it.measure == 3) it.copy(measure = 4, tick = 0) else it })
        assertEquals((0..7).toList() + (0..3).toList() + (8..11).toList(), Performance.order(dc2))
        val ds = s.copy(measures = ms, words = listOf(
            WordMark(2, 0, 0, "Segno", WordKind.SEGNO), WordMark(5, 72.t, 0, "To Coda", WordKind.TO_CODA),
            WordMark(5, 72.t, 0, "Coda", WordKind.CODA), WordMark(7, 72.t, 0, "D.S. al Coda", WordKind.DS_AL_CODA),
            WordMark(8, 0, 0, "Coda", WordKind.CODA),
        ))
        assertEquals((0..7).toList() + (2..5).toList() + (8..11).toList(), Performance.order(ds))
        // so kam es auf dem Mate 9 an: „To Coda“ am Anfang von T. 7 (Text ragt über den Taktstrich), Zeichen in T. 6
        val ds2 = ds.copy(words = ds.words.map { if (it.kind == WordKind.TO_CODA) it.copy(measure = 6, tick = 0) else it })
        assertEquals((0..7).toList() + (2..5).toList() + (8..11).toList(), Performance.order(ds2))
    }

    /** Liederbuch: „D.S. al 𝄌1“, danach „D.S. al 𝄌2“ zum zweiten Segno. */
    @Test fun zwei_spruenge_mit_nummern() {
        val ms = s.measures.take(12).map { it.copy(repeatStart = false, repeatEnd = false, volta = 0) }
        val words = listOf(
            WordMark(1, 0, 0, "Segno", WordKind.SEGNO), WordMark(2, 72.t, 0, "Coda 1", WordKind.CODA), WordMark(3, 0, 0, "Segno 2", WordKind.SEGNO),
            WordMark(5, 0, 0, "Coda 2", WordKind.CODA), WordMark(6, 72.t, 0, "D.S. al Coda 1", WordKind.DS_AL_CODA), WordMark(7, 0, 0, "Coda 1", WordKind.CODA),
            WordMark(8, 72.t, 0, "D.S. al Coda 2", WordKind.DS_AL_CODA), WordMark(9, 0, 0, "Coda 2", WordKind.CODA),
        )
        val soll = (0..6).toList() + (1..2) + (7..8) + (3..4) + (9..11)
        assertEquals(soll, Performance.order(s.copy(measures = ms, words = words)))
        // Nummern nicht gelesen: der Reihe nach
        assertEquals(soll, Performance.order(s.copy(measures = ms, words = words.map { it.copy(text = it.text.dropLastWhile { c -> c.isDigit() }.trim()) })))
        assertEquals(WordKind.DS_AL_CODA, WordKind.of("D.S.al 2")); assertEquals(WordKind.DS_AL_CODA, WordKind.of("D.S. al 01"))
        assertEquals("D.S. al Coda 2", WordKind.tidy("D.S.al 2")); assertEquals(WordKind.DS, WordKind.of("D.S. al Fine")); assertEquals(WordKind.DS, WordKind.of("D.S."))
        assertEquals("D.S. al Coda", WordKind.tidy("D.S. al Coda")); assertEquals("dolce", WordKind.tidy("dolce")); assertEquals(WordKind.CODA, WordKind.of("Coda 1"))
        assertEquals(1, WordKind.jumpNumber("D.S. al Coda 1"))
    }

    /** Echtes Erkennungsergebnis (Mate 9, 29.11.) des Prüfblatts tools/make_sign_test.py „ds“ als Foto. */
    @Test fun ds_al_coda_vom_foto() {
        val sc = ScoreJson.read(File("src/test/resources/signs/ds_mate9.json").readText())
        assertEquals((0..7).toList() + (2..5).toList() + (8..11).toList(), Performance.order(sc))
    }

    @Test fun gabeln_und_rit_wirken() {
        val p = Performance.build(s)
        // Gabel cresc. Takt 1–2: Takt 2 lauter als Takt 1 (gleiche Schlagposition, rechte Hand)
        fun vel(m: Int) = p.notes.first { n -> p.timeline.first { it.measureIndex == m }.let { n.tick == it.tick } && n.staff == 0 }.velocity
        assertTrue("cresc ${vel(0)} -> ${vel(1)}", vel(1) > vel(0) + 5)
        assertTrue("dim ${vel(2)} -> ${vel(3)}", vel(3) < vel(2) - 5)
        // rit. in Takt 7: Takt 8 klingt deutlich länger als Takt 6, „a tempo“ in Takt 9 wieder normal
        val len = { m: Int -> p.timeline.first { it.measureIndex == m }.length }
        assertEquals(96.t, len(5))
        assertTrue("rit ${len(7)}", len(7) > 110.t && len(6) > 96.t)
        assertEquals(96.t, len(8))
        // Zeitkarte umkehrbar
        val pm = p.timeline.first { it.measureIndex == 6 }
        for (n in listOf(0, 24.t, 50.t, 96.t)) assertTrue(kotlin.math.abs(pm.toNotated(pm.toPlayed(n)) - n) <= 1)
        // una corda (Takt 10) leiser als tre corde (Takt 11)
        assertTrue(vel(9) < vel(10))
    }

    @Test fun simile_setzt_betonungen_fort() {
        val m0 = s.measures[0]
        val accented = s.copy(
            measures = s.measures.mapIndexed { i, m -> if (i == 4) m.copy(chords = m.chords.map { if (it.staff == 0 && it.start == 0) it.copy(accent = true) else it }) else m },
        )
        val sim = Performance.applySimile(accented)
        assertTrue(sim.measures[5].chords.first { it.staff == 0 && it.start == 0 }.accent)
        assertTrue(!sim.measures[5].chords.first { it.staff == 0 && it.start == 24.t }.accent)
        assertEquals(m0, sim.measures[0])
    }
}
