package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Klänge je Hand und Begleitung aus den Akkordsymbolen. */
class AccompanimentTest {
    private fun song() = MusicXml.parse(javaClass.getResourceAsStream("/lyrics/en.musicxml")!!, "Silent Night")
    private fun grip(t: String) = Accompaniment.grip(Accompaniment.parse(t)!!)!!.joinToString("") { if (it < 0) "x" else "$it" }

    @Test fun uebliche_griffe() {
        val want = mapOf("C" to "x32010", "G" to "320003", "D" to "xx0232", "A" to "x02220", "E" to "022100", "Am" to "x02210", "Em" to "022000", "Dm" to "xx0231", "F" to "133211", "Bm" to "x20432")
        val got = want.keys.associateWith(::grip)
        println(got + listOf("C7", "G7", "D7", "A7", "E7", "B7", "Bb", "F#m", "Cmaj7", "Dm7", "Gsus4", "Cdim7", "Eb", "Caug", "C5", "G9", "F#m7b5", "Cadd9").associateWith(::grip))
        assertEquals(want, got)
    }

    @Test fun jeder_akkord_hat_einen_griff_mit_allen_wichtigen_toenen() {
        val kinds = listOf("", "m", "7", "m7", "maj7", "6", "m6", "9", "sus4", "sus2", "7sus4", "dim", "dim7", "aug", "+", "°", "ø", "m7b5", "add9", "5", "13", "11", "m9", "maj9", "7b9", "7#5")
        val missing = ArrayList<String>()
        val open = intArrayOf(40, 45, 50, 55, 59, 64)
        for (r in listOf("C", "C#", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B", "H")) for (k in kinds) {
            val h = Accompaniment.parse(r + k); assertNotNull(r + k, h)
            val f = Accompaniment.grip(h!!)
            if (f == null) { missing.add(r + k); continue }
            val notes = (0..5).filter { f[it] >= 0 }.map { open[it] + f[it] }
            assertTrue("$r$k ${f.toList()}", notes.size >= if (k == "5") 3 else 4)
            assertEquals("Grundton unten $r$k", h.root, notes.first() % 12)
            assertTrue("$r$k", notes.all { Math.floorMod(it - h.root, 12) in h.tones })
            assertTrue("$r$k", notes.map { Math.floorMod(it - h.root, 12) }.toSet().containsAll(h.must))
        }
        assertEquals(emptyList<String>(), missing)
    }

    @Test fun symbole() {
        fun tones(t: String, g: Boolean = false) = Accompaniment.parse(t, g)!!.let { h -> h.tones.map { (it + h.root) % 12 }.sorted() }
        assertEquals(listOf(0, 4, 7), tones("C"))
        assertEquals(listOf(0, 4, 9), tones("Am"))
        assertEquals(listOf(0, 4, 7, 9), tones("Am7"))
        assertEquals(listOf(0, 4, 7, 11), tones("Cmaj7"))
        assertEquals(listOf(2, 5, 10), tones("Bb"))
        assertEquals(listOf(2, 5, 10), tones("B", true)) // deutsch: B = b
        assertEquals(listOf(3, 6, 11), tones("H", true))
        assertEquals(7, Accompaniment.parse("C/G")!!.bass)
        assertNull(Accompaniment.parse("Refrain"))
    }

    @Test fun stille_nacht() {
        val s = song(); val p = Performance.build(s)
        val band = Accompaniment.build(s, p)
        assertEquals(band.sortedBy { it.tick }, band)
        val bass = band.filter { it.staff == Sounds.BAND_BASS }
        // Grundton auf der Eins, Quinte auf der zweiten Takthälfte
        assertEquals(listOf(36, 31), bass.filter { it.tick < 36 * 2 }.map { it.midi }.take(2).map { it })
        assertTrue(bass.all { it.midi in 28..51 })
        assertTrue(band.filter { it.staff == Sounds.BAND_GUITAR }.all { it.midi in 40..76 })
        assertTrue(band.all { it.tick + it.length <= p.totalTicks })
        // zum Akkordwechsel klingt genau der neue Akkord
        for (c in s.chordSymbols) {
            val at = p.tickAt(c.measure, c.tick); val h = Accompaniment.parse(c.text)!!
            val now = band.filter { it.tick == at }
            assertTrue("${c.text} T. ${c.measure + 1}", now.isNotEmpty() && now.all { Math.floorMod(it.midi - h.root, 12) in h.tones })
            assertTrue(band.none { it.tick < at && it.tick + it.length > at })
        }
        // ohne Akkordsymbole keine Begleitung
        assertTrue(Accompaniment.build(s.copy(chordSymbols = emptyList()), p).isEmpty())
    }

    @Test fun begleitung_folgt_wiederholungen() {
        val s = song().let { sc -> sc.copy(measures = sc.measures.mapIndexed { i, m -> if (i == 3) m.copy(repeatEnd = true) else m }) }
        val p = Performance.build(s)
        assertEquals(16, p.timeline.size)
        val band = Accompaniment.build(s, p)
        fun bar(k: Int) = band.filter { it.tick >= p.timeline[k].tick && it.tick < p.timeline[k].tick + p.timeline[k].length }.map { Triple(it.tick - p.timeline[k].tick, it.midi, it.staff) }
        assertEquals(bar(2), bar(6))
    }

    @Test fun bass_spielt_eine_linie_und_nichts_ausserhalb_des_umfangs() {
        // linke Hand: Dreiklang in Mittellage, dann ein gehaltener Grundton mit Nachschlägen
        val notes = listOf(
            PlayNote(0, 23, 48, 70, 1, 1), PlayNote(0, 23, 52, 70, 1, 1), PlayNote(0, 23, 55, 70, 1, 1),
            PlayNote(24, 46, 41, 70, 1, 2), PlayNote(36, 11, 57, 70, 1, 3), PlayNote(48, 11, 60, 70, 1, 4),
            PlayNote(72, 24, 60, 70, 1, 5), PlayNote(0, 24, 90, 70, 0, 6), PlayNote(24, 24, 30, 70, 0, 7),
        )
        val v = Sounds(right = Instrument.STEEL, left = Instrument.BASS).voicing(notes)
        assertEquals(listOf(-1, -1, -1), listOf(v[1], v[2], v[4]))
        assertEquals(-1, v[5])
        // die ganze Linie eine Oktave tiefer, damit das C nicht aus der Reihe springt
        assertEquals(listOf(36, 29, 48), listOf(v[0], v[3], v[6]))
        assertEquals(listOf(78, 42), listOf(v[7], v[8]))
        assertEquals(notes.map { it.midi }, Sounds().voicing(notes).toList())
    }

    @Test fun alle_klaenge_liegen_bei() {
        val dir = java.io.File("src/main/assets")
        for (i in Instrument.entries) for (m in i.low..i.high) for (l in if (i == Instrument.BASS) listOf("m") else listOf("p", "m", "f"))
            assertTrue("${i.folder} $m", java.io.File(dir, "${i.folder}/${i.rootFor(m)}_$l.ogg").exists())
    }
}
