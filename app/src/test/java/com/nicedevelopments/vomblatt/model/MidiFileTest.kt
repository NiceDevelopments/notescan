package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** MIDI-Export: Datei wieder einlesen und mit der Aufführung vergleichen. */
class MidiFileTest {
    private data class On(val tick: Int, val end: Int, val midi: Int)
    private class Parsed(val tracks: List<List<Pair<Int, ByteArray>>>)

    private fun parse(b: ByteArray): Parsed {
        var i = 0
        fun u8() = b[i++].toInt() and 0xFF
        fun u32() = (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
        fun tag() = String(b, i, 4).also { i += 4 }
        fun vlq(): Int { var v = 0; while (true) { val x = u8(); v = (v shl 7) or (x and 0x7F); if (x < 0x80) return v } }
        assertEquals("MThd", tag()); assertEquals(6, u32())
        assertEquals(1, (u8() shl 8) or u8()); val n = (u8() shl 8) or u8(); assertEquals(MidiFile.PPQ, (u8() shl 8) or u8())
        val tracks = List(n) {
            assertEquals("MTrk", tag()); val stop = u32() + i
            val evs = ArrayList<Pair<Int, ByteArray>>(); var t = 0
            while (i < stop) {
                t += vlq(); val s = i; val st = u8()
                if (st == 0xFF) { u8(); val l = vlq(); i += l } else i += if (st and 0xF0 == 0xC0) 1 else 2
                evs.add(t to b.copyOfRange(s, i))
            }
            assertEquals(stop, i); assertEquals(0x2F, evs.last().second[1].toInt())
            evs
        }
        assertEquals(b.size, i)
        return Parsed(tracks)
    }

    private fun notes(t: List<Pair<Int, ByteArray>>): List<On> {
        val open = HashMap<Int, Int>(); val out = ArrayList<On>()
        for ((tick, d) in t) when (d[0].toInt() and 0xF0) {
            0x90 -> assertEquals("Ton klingt noch", null, open.put(d[1].toInt(), tick))
            0x80 -> out.add(On(open.remove(d[1].toInt())!!, tick, d[1].toInt()))
        }
        assertTrue("hängende Töne", open.isEmpty())
        return out
    }

    /** Echte Dauer bis [tick] in Sekunden nach den Tempowechseln der Datei. */
    private fun seconds(p: Parsed, tick: Int): Double {
        var s = 0.0; var at = 0; var us = 500_000.0
        for ((t, d) in p.tracks[0]) if (d[0].toInt() == -1 && d[1].toInt() == 0x51) {
            if (t >= tick) break
            s += (t - at) * us / MidiFile.PPQ / 1e6; at = t
            us = (((d[3].toInt() and 255) shl 16) or ((d[4].toInt() and 255) shl 8) or (d[5].toInt() and 255)).toDouble()
        }
        return s + (tick - at) * us / MidiFile.PPQ / 1e6
    }

    private fun load(path: String) = File("src/test/resources/$path").inputStream().use { MusicXml.parse(it) }

    @Test fun klingt_wie_die_wiedergabe() {
        for (path in listOf("stufe2.musicxml", "keys/fuer_elise.musicxml")) {
            val s = load(path); val perf = Performance.build(s); val p = parse(MidiFile.write(s, perf, 90))
            assertEquals(1 + perf.notes.map { it.staff }.distinct().size, p.tracks.size)
            val got = p.tracks.drop(1).flatMap { notes(it) }.map { it.midi to seconds(p, it.tick) }.sortedWith(compareBy({ it.first }, { it.second }))
            val want = perf.notes.distinctBy { Triple(it.staff, it.midi, it.tick) }.map { it.midi to it.tick * 60.0 / 90 / TPQ }.sortedWith(compareBy({ it.first }, { it.second }))
            assertEquals(path, want.size, got.size)
            for ((a, b) in want.zip(got)) { assertEquals(a.first, b.first); assertEquals("$path Ton ${a.first}", a.second, b.second, 0.06) }
        }
    }

    /** Trotz rit. und a tempo (stufe2) liegen alle Akkorde genau auf ihrer notierten Stelle. */
    @Test fun noten_im_taktraster() {
        val s = load("stufe2.musicxml"); val perf = Performance.build(s)
        assertTrue("Prüfblatt hat Tempowechsel", perf.timeline.any { pm -> pm.stretches().any { it.second > 1.05 } })
        val p = parse(MidiFile.write(s, perf, 80))
        val got = p.tracks[1].filter { it.second[0].toInt() and 0xF0 == 0x90 }.map { it.first }.toSet()
        var start = 0; fun ppq(t: Int) = Math.round(t.toDouble() * MidiFile.PPQ / TPQ).toInt()
        for (pm in perf.timeline) {
            val m = s.measures[pm.measureIndex]
            for (c in m.chords) if (c.staff == 0 && !c.isRest && c.orn.isEmpty() && c.notes.any { !it.tieStop })
                assertTrue("Takt ${pm.measureIndex + 1}, ${c.start}", ppq(start + c.start) in got)
            start += m.length
        }
    }

    @Test fun haltebogen_ist_ein_ton_und_pedal() {
        fun n(start: Int, ts: Boolean, te: Boolean, id: Long) = Chord(id = id, staff = 0, voice = 1, start = start, duration = 48.t,
            type = NoteType.HALF, dots = 0, notes = listOf(Note(Pitch(0, 4, 0), tieStart = ts, tieStop = te)))
        val s = Score("Bogen: a/b", 60, listOf(Measure(4, 4, -2, listOf(Clef.TREBLE), listOf(n(0, true, false, 1), n(48.t, false, true, 2)))),
            pedals = listOf(PedalMark(0, 0, PedalType.DOWN), PedalMark(0, 48.t, PedalType.CHANGE)))
        val p = parse(MidiFile.write(s, Performance.build(s), 60))
        val on = notes(p.tracks[1]).single()
        assertEquals(0, on.tick); assertTrue(on.end > 2 * MidiFile.PPQ && on.end <= 4 * MidiFile.PPQ)
        val cc = p.tracks[1].filter { it.second[0].toInt() and 0xF0 == 0xB0 }.map { it.first to it.second[2].toInt() }
        assertEquals(listOf(0 to 127, 1920 to 0, 1980 to 127, 3840 to 0), cc)
        val key = p.tracks[0].single { it.second[1].toInt() == 0x59 }.second
        assertEquals(-2, key[3].toInt())
        assertEquals("Bogen a b.mid", MidiFile.fileName(s.title))
    }
}
