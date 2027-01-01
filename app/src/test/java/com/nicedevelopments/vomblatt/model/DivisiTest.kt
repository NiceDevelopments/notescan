package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zwei Stimmen auf einer Notenzeile (Chorsatz, Posaunenchor, „Trompete 1+2“) trennen. */
class DivisiTest {
    private fun p(midi: Int) = Pitch.fromMidi(midi, true)
    private var id = 0L
    private fun c(staff: Int, voice: Int, start: Int, type: NoteType, vararg midi: Int, tie: Int = 0) =
        Chord(++id, staff, voice, start, type, 0, midi.map { Note(p(it), tieStart = tie == 1, tieStop = tie == 2) })

    private val q = TPQ
    /** Sopran über Alt, Tenor über Bass; im 2. Takt liegt der Alt über dem Sopran, im 3. Ganze ohne Hals, im 4. singen Sopran und Alt denselben Ton. */
    private fun choir(): Score {
        fun four(st: Int, v: Int, vararg m: Int) = m.mapIndexed { i, x -> c(st, v, i * q, NoteType.QUARTER, x) }
        val lower = { four(1, 1, 60, 60, 59, 60) + four(1, 2, 48, 53, 55, 48) }
        val bars = listOf(
            four(0, 1, 72, 74, 76, 77) + four(0, 2, 67, 69, 67, 69) + lower(),
            four(0, 1, 67, 65, 64, 65) + four(0, 2, 72, 71, 72, 71) + lower(),
            listOf(c(0, 1, 0, NoteType.WHOLE, 76, 67), c(1, 1, 0, NoteType.WHOLE, 60, 48)),
            listOf(c(0, 1, 0, NoteType.HALF, 72), c(0, 1, 2 * q, NoteType.HALF, 74), c(0, 2, 2 * q, NoteType.HALF, 67)) + lower(),
            four(0, 1, 72, 74, 76, 77) + four(0, 2, 67, 69, 67, 69) + lower(),
        )
        return Score("Choral", 100, bars.map { Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), it) },
            slurs = listOf(Slur(bars[0][0].id, bars[0][1].id), Slur(bars[0][4].id, bars[0][5].id)), lyrics = listOf(Lyric(0, 0, 1, "Lobt")))
    }

    private fun Score.line(staff: Int, m: Int) = measures[m].chords.filter { it.staff == staff }.sortedBy { it.start }.map { ch -> ch.notes.map { it.pitch.midi } }
    private fun names(s: Score) = Divisi.separated(s) { g, i -> listOf("Sopran", "Alt", "Tenor", "Bass").getOrElse(g.role) { "Stimme ${i + 1}" } }

    @Test fun chorsatzWirdErkannt() {
        val s = choir()
        assertEquals(setOf(0, 1), Divisi.staves(s))
        assertEquals(listOf(0, 1, 2, 3), Divisi.singers(s).map { it.role })
        assertEquals(4, Divisi.singers(s).map { it.key }.distinct().size)
    }

    @Test fun klavierBleibtKlavier() {
        // rechte Hand Akkorde, linke Hand eine Stimme
        val bars = List(8) { listOf(c(0, 1, 0, NoteType.HALF, 72, 76), c(0, 1, 2 * q, NoteType.HALF, 74, 77), c(1, 1, 0, NoteType.WHOLE, 48)) }
        assertTrue(Divisi.staves(Score("K", 100, bars.map { Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), it) })).isEmpty())
        // nur die rechte Hand zweistimmig
        val b = List(8) { List(4) { i -> c(0, 1, i * q, NoteType.QUARTER, 76) } + listOf(c(0, 2, 0, NoteType.WHOLE, 67), c(1, 1, 0, NoteType.WHOLE, 48)) }
        assertTrue(Divisi.staves(Score("K", 100, b.map { Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), it) })).isEmpty())
    }

    @Test fun jedeStimmeAufEigenerZeile() {
        val t = names(choir())
        assertEquals(listOf("Sopran", "Alt", "Tenor", "Bass"), t.ensemble!!.lines.map { it.name })
        val (s, a, te, b) = t.rows
        assertEquals(listOf(listOf(72), listOf(74), listOf(76), listOf(77)), t.line(s, 0))
        // gekreuzt: Der Hals entscheidet, nicht die Höhe
        assertEquals(listOf(listOf(67), listOf(65), listOf(64), listOf(65)), t.line(s, 1))
        assertEquals(listOf(listOf(72), listOf(71), listOf(72), listOf(71)), t.line(a, 1))
        // Ganze ohne Hals: oberer Ton oben, unterer unten
        assertEquals(listOf(listOf(76)), t.line(s, 2)); assertEquals(listOf(listOf(67)), t.line(a, 2))
        assertEquals(listOf(listOf(60)), t.line(te, 2)); assertEquals(listOf(listOf(48)), t.line(b, 2))
        // eine Note ohne Gegenstimme singen beide
        assertEquals(listOf(listOf(72), listOf(74)), t.line(s, 3)); assertEquals(listOf(listOf(72), listOf(67)), t.line(a, 3))
        assertEquals(Clef.BASS, t.measures[0].clefs[te]); assertEquals(Clef.TREBLE, t.measures[0].clefs[a])
        assertTrue(t.measures.all { !it.suspicious() })
        val ids = t.measures.flatMap { m -> m.chords.map { it.id } }
        assertEquals(ids.size, ids.distinct().size)
        // Bögen bleiben bei ihrer Stimme
        val at = t.measures[0].chords.associate { it.id to it.staff }
        assertEquals(listOf(s to s, a to a), t.slurs.map { at[it.from] to at[it.to] })
    }

    @Test fun ausgabeAlsMusicXmlUndMidi() {
        val t = names(choir())
        val xml = MusicXmlWriter.write(t, 100, everyoneSings = true)
        assertEquals(4, Regex("<score-part ").findAll(xml).count())
        assertEquals(4, Regex("<text>Lobt</text>").findAll(xml).count())
        val back = MusicXml.parse(xml.byteInputStream())
        assertEquals(listOf("Sopran", "Alt", "Tenor", "Bass"), back.ensemble!!.lines.map { it.name })
        for (m in t.measures.indices) for ((x, y) in t.rows.zip(back.rows)) assertEquals(t.line(x, m), back.line(y, m))
        val midi = MidiFile.write(t, Performance.build(t), 100)
        assertEquals(5, midi[11].toInt())     // Tempospur und vier Stimmen
    }

    @Test fun stummschalten() {
        val s = choir(); val n = Performance.build(s).notes
        val alt = Divisi.key(0, Divisi.LOWER); val sopran = Divisi.key(0, Divisi.UPPER)
        fun heard(muted: Set<Int>, tick: Int) = n.filter { it.tick == tick && !it.silent(muted) }.map { it.midi }.toSet()
        assertEquals(setOf(72, 67, 60, 48), heard(emptySet(), 0))
        assertEquals(setOf(72, 60, 48), heard(setOf(alt), 0))
        assertEquals(setOf(67, 60, 48), heard(setOf(sopran), 0))
        // gemeinsamer Ton klingt, solange eine von beiden an ist
        val bar4 = 12 * TPQ
        assertTrue(72 in heard(setOf(alt), bar4) && 72 in heard(setOf(sopran), bar4) && 72 !in heard(setOf(alt, sopran), bar4))
        assertEquals(setOf(76, 60, 48), heard(setOf(alt), 8 * TPQ))
    }

    @Test fun eigenesInstrumentJeStimme() {
        val s = choir(); val all = Performance.build(s).notes
        val g = Divisi.singers(s); val inst = listOf(Instrument.TRUMPET, Instrument.CLARINET, Instrument.HORN, Instrument.TUBA)
        val snd = Sounds(parts = g.mapIndexed { i, x -> x.key to inst[i] }.toMap())
        val n = snd.spread(all); val v = snd.voicing(n)
        fun at(tick: Int, muted: Set<Int> = emptySet()) = n.indices.filter { n[it].tick == tick && !n[it].silent(muted) && v[it] >= 0 }.map { snd.of(n[it]) to v[it] }.toSet()
        assertEquals(setOf(Instrument.TRUMPET to 72, Instrument.CLARINET to 67, Instrument.HORN to 60, Instrument.TUBA to 48), at(0))
        // gekreuzt: Jede behält ihr Instrument
        assertEquals(setOf(Instrument.TRUMPET to 67, Instrument.CLARINET to 72), at(4 * TPQ).filter { it.second > 60 }.toSet())
        // der gemeinsame Ton klingt in beiden, bei stummem Alt nur in der Trompete
        assertEquals(setOf(Instrument.TRUMPET to 72, Instrument.CLARINET to 72), at(12 * TPQ).filter { it.second > 60 }.toSet())
        assertEquals(setOf(Instrument.TRUMPET to 72), at(12 * TPQ, setOf(g[1].key)).filter { it.second > 60 }.toSet())
        assertEquals(n.map { it.tick }.sorted(), n.map { it.tick })
        // zwei Bässe auf einer Zeile: Beide Linien bleiben, statt dass nur die tiefere spielt
        val low = Sounds(parts = mapOf(g[2].key to Instrument.BASS, g[3].key to Instrument.BASS))
        assertTrue(low.spread(all).let { x -> low.voicing(x).withIndex().all { (i, m) -> x[i].staff != 1 || m >= 0 } })
        // ohne eigene Wahl alles wie bisher
        assertTrue(Sounds().spread(all) === all)
        assertEquals(all.map { it.midi }, Sounds().voicing(all).toList())
    }

    @Test fun eineOktaveTiefer() {
        val s = choir(); val all = Performance.build(s).notes; val g = Divisi.singers(s)
        fun at(snd: Sounds, tick: Int): Map<Int, List<Int>> { val n = snd.spread(all); val v = snd.voicing(n); return n.indices.filter { n[it].tick == tick && n[it].staff == 1 }.groupBy({ n[it].part }, { v[it] }) }
        val tuba = Sounds(parts = mapOf(g[3].key to Instrument.TUBA), lower = setOf(g[3].key))
        assertEquals(mapOf(Divisi.UPPER to listOf(60), Divisi.LOWER to listOf(36)), at(tuba, 0))
        assertTrue(tuba.low(1, Divisi.LOWER)); assertTrue(!tuba.low(1, Divisi.UPPER)); assertTrue(!tuba.low(0, Divisi.LOWER))
        // gleiches Instrument, nur die Oktave verschieden: Gemeinsame Töne spielt trotzdem jede Stimme für sich
        val low = Sounds(lower = setOf(g[1].key)); val n = low.spread(all); val v = low.voicing(n)
        assertEquals(listOf(60, 72), n.indices.filter { n[it].tick == 12 * TPQ && n[it].staff == 0 }.map { v[it] }.sorted())
        // ganzes System
        assertEquals(all.map { if (it.staff == 1) it.midi - 12 else it.midi }, Sounds(lower = setOf(1)).voicing(all).toList())
        assertTrue(Sounds(lower = setOf(Sounds.THIRD)).let { it.low(2) && !it.low(1) && !it.low(Sounds.BAND_BASS) })
    }

    @Test fun uebergebundenerGemeinsamerTon() {
        val s = choir()
        val ms = s.measures.toMutableList()
        ms[3] = ms[3].copy(chords = ms[3].chords.filter { it.staff == 1 } + c(0, 1, 0, NoteType.WHOLE, 72, tie = 1))
        ms[4] = ms[4].copy(chords = ms[4].chords.filter { it.staff == 1 } + c(0, 1, 0, NoteType.WHOLE, 72, tie = 2) + c(0, 2, 0, NoteType.WHOLE, 67))
        val held = Performance.build(s.copy(measures = ms)).notes.single { it.midi == 72 && it.tick == 12 * TPQ }
        assertEquals(Divisi.UPPER or Divisi.LOWER, held.part)
        assertTrue(held.length > 7 * TPQ)
    }

    @Test fun namen() {
        assertEquals("Trompete 1" to "Trompete 2", Divisi.names("Trompete 1+2"))
        assertEquals("Trompete 1" to "Trompete 2", Divisi.names("Trompete 1. 2."))
        assertEquals("Horn 1 (ad lib.)" to "Horn 2 (ad lib.)", Divisi.names("Horn 1+2 (ad lib.)"))
        assertEquals("Horn I" to "Horn II", Divisi.names("Horn I/II"))
        assertEquals("Oboe 1" to "Oboe 2", Divisi.names("Oboe 1 u. 2"))
        assertEquals("Sopran" to "Alt", Divisi.names("Sopran/Alt"))
        assertEquals("Tenor" to "Bass", Divisi.names("Tenor und Bass"))
        assertEquals("Violine III 1" to "Violine III 2", Divisi.names("Violine III"))
        assertEquals("Alt-Sax 1" to "Alt-Sax 2", Divisi.names("Alt-Sax"))
    }

    @Test fun zweiTrompetenAufEinerZeile() {
        val shift = PartNames.known("Trompete")!!.shift!!
        val bars = List(6) { List(4) { i -> c(0, 1, i * q, NoteType.QUARTER, 72) } + List(4) { i -> c(0, 2, i * q, NoteType.QUARTER, 67) } + c(2, 1, 0, NoteType.WHOLE, 48) }
        val s = Score("T", 100, bars.map { Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS, Clef.BASS), it) },
            ensemble = Ensemble(listOf(PartLine(0, "Trompete 1+2", shift), PartLine(2, "Tuba")), listOf(PartGroup(0, 1, brace = false, bars = true))))
        assertEquals(setOf(0), Divisi.staves(s))
        val t = Divisi.separated(s) { g, _ -> g.name }
        assertEquals(listOf("Trompete 1", "Trompete 2", "Tuba"), t.ensemble!!.lines.map { it.name })
        assertEquals(listOf(shift, shift, null), t.ensemble!!.lines.map { it.shift })
        assertEquals(PartGroup(0, 2, brace = false, bars = true), t.ensemble!!.groups.single())
        assertEquals(listOf(listOf(48)), t.line(t.rows[2], 0))
    }

    /** Wald-Polka: Solofanfare über dem Akkord der beiden Trompeten */
    @Test fun soloUeberZweiTrompeten() {
        val bars = List(8) { k -> if (k % 2 == 0) List(4) { i -> c(0, 1, i * q, NoteType.QUARTER, 72, 60) }
            else List(4) { i -> c(0, 1, i * q, NoteType.QUARTER, 72) } + List(4) { i -> if (i % 2 == 0) c(0, 2, i * q, NoteType.QUARTER) else c(0, 2, i * q, NoteType.QUARTER, 69, 65) } }
        val s = Score("T", 100, bars.map { Measure(4, 4, 0, listOf(Clef.TREBLE), it) }, ensemble = Ensemble(listOf(PartLine(0, "Trompete 1+2"))))
        assertEquals(setOf(0), Divisi.staves(s))
        val t = Divisi.separated(s) { g, _ -> g.name }
        assertEquals(List(4) { if (it % 2 == 0) emptyList() else listOf(65) }, t.line(t.rows[1], 1))
        assertEquals(listOf(72, 72, 69, 72, 72, 69), t.line(t.rows[0], 1).flatten())
        assertEquals(setOf(1, 2), t.measures[1].chords.filter { it.staff == t.rows[0] }.map { it.voice }.toSet())
    }

    @Test fun zweiTrompetenMitGemeinsamemHals() {
        val bars = List(6) { k -> List(4) { i -> if (k % 2 == 0) c(0, 1, i * q, NoteType.QUARTER, 72, 67) else c(0, 1, i * q, NoteType.QUARTER, 72) } }
        val s = Score("T", 100, bars.map { Measure(4, 4, 0, listOf(Clef.TREBLE), it) })
        assertTrue(Divisi.staves(s).isEmpty())
        assertEquals(setOf(0), Divisi.staves(s.copy(ensemble = Ensemble(listOf(PartLine(0, "Trompete 1+2"))))))
        assertTrue(Divisi.staves(s.copy(ensemble = Ensemble(listOf(PartLine(0, "Trompete 1"))))).isEmpty())
    }
}
