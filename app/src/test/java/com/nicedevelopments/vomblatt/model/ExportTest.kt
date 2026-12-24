package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** MusicXML-Ausgabe (zurücklesen = dasselbe Stück) und Transponieren. */
class ExportTest {
    private fun load(p: String) = File("src/test/resources/$p").inputStream().use { MusicXml.parse(it) }

    /** Vergleichsform: ohne Kennungen, Fotopositionen und interne Reihenfolge. */
    private fun plain(s: Score): List<Any> = s.measures.map { m ->
        listOf(m.beats, m.beatType, m.fifths, m.length, m.repeatStart, m.repeatEnd, m.volta, m.voltaClosed, s.staves.map { m.clefs[it] },
            m.clefChanges.filter { it.staff in s.staves }.sortedBy { it.tick * 10 + it.staff },
            m.chords.sortedWith(compareBy({ it.staff }, { it.voice }, { it.start })).map { c ->
                listOf(c.staff, c.voice, c.start, if (c.wholeMeasureRest) 0 else c.type, if (c.wholeMeasureRest) 0 else c.dots, c.duration, c.accent, c.staccato, c.wholeMeasureRest, c.orn, c.tuplet, c.graces, c.ottava,
                    c.notes.map { listOf(it.pitch, it.tieStart, it.tieStop, it.finger) })
            })
    }

    @Test fun musicxml_hin_und_zurueck() {
        for (f in listOf("keys/fuer_elise.musicxml", "stufe2.musicxml", "voice/lied.musicxml", "voice/lied_foto.musicxml")) {
            val s = load(f)
            val xml = MusicXmlWriter.write(s)
            val r = xml.byteInputStream().use { MusicXml.parse(it) }
            assertEquals(f, s.title.ifBlank { "Ohne Titel" }, r.title); assertEquals(f, s.tempo, r.tempo); assertEquals(f, s.staves, r.staves)
            val a = plain(s); val b = plain(r)
            for (i in a.indices) (a[i] as List<*>).zip(b[i] as List<*>).forEachIndexed { k, (x, y) ->
                if (x is List<*> && y is List<*> && x.size == y.size) x.zip(y).forEach { (p, q) -> assertEquals("$f Takt ${i + 1} Feld $k", p, q) } else assertEquals("$f Takt ${i + 1} Feld $k", x, y)
            }
            assertEquals(f, s.slurs.size, r.slurs.size)
            assertEquals(f, s.pedals, r.pedals)
            assertEquals(f, s.hairpins.sortedBy { it.measure * 1000 + it.tick }, r.hairpins.sortedBy { it.measure * 1000 + it.tick })
            assertEquals(f, s.dynamics.map { listOf(it.measure, it.tick, it.text) }.toSet(), r.dynamics.map { listOf(it.measure, it.tick, it.text) }.toSet())
            assertEquals(f, s.words.map { listOf(it.measure, it.tick, it.kind) }.toSet(), r.words.map { listOf(it.measure, it.tick, it.kind) }.toSet())
            assertEquals(f, s.chordSymbols.map { it.text }, r.chordSymbols.map { it.text })
            assertEquals(f, Performance.order(s), Performance.order(r))
        }
    }

    @Test fun transponieren() {
        assertEquals(2, Transpose.key(0, 2)); assertEquals(-3, Transpose.key(0, 3)); assertEquals(1, Transpose.key(1, 12))
        // Tonleiter in jeder Tonart: Halbtöne stimmen, höchstens ein Vorzeichen je Note
        for (k in -12..12) for (f in -6..6) for (step in 0..6) {
            val p = Pitch(step, 4, keyAlter(f, step))
            val q = Transpose.pitch(p, f, k)
            assertEquals(p.midi + k, q.midi)
            assertEquals("leitereigen bleibt leitereigen ($f, $k, $step)", keyAlter(Transpose.key(f, k), q.step), q.alter)
        }
        assertEquals("Bm7/A", Transpose.chord("Am7/G", 0, 2, false))
        assertEquals("Hm", Transpose.chord("Am", 0, 2, true))
        assertEquals("C", Transpose.chord("B", -1, 2, true))
        val s = load("keys/fuer_elise.musicxml")
        val t = Transpose.apply(s, 3)
        assertEquals(s.measures.flatMap { it.chords }.flatMap { it.notes }.map { it.pitch.midi + 3 }.sorted(), t.measures.flatMap { it.chords }.flatMap { it.notes }.map { it.pitch.midi }.sorted())
        assertTrue("c-Moll", t.minor && t.measures[0].fifths == -3)
        // hin und zurück klingt gleich
        assertEquals(s.measures.flatMap { it.chords }.map { c -> c.notes.map { it.pitch.midi }.sorted() }, Transpose.apply(t, -3).measures.flatMap { it.chords }.map { c -> c.notes.map { it.pitch.midi }.sorted() })
    }
}
