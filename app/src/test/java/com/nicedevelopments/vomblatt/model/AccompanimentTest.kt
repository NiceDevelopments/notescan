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
        assertEquals(listOf(36, 43), bass.filter { it.tick < 72.t }.map { it.midi }.take(2).map { it })
        assertTrue(bass.all { it.midi in 28..52 })
        assertTrue(band.filter { it.staff == Sounds.BAND_CHORDS }.all { it.midi in 40..76 })
        assertTrue(band.all { it.tick + it.length <= p.totalTicks })
        // zum Akkordwechsel klingt genau der neue Akkord
        for (c in s.chordSymbols) {
            val at = p.tickAt(c.measure, c.tick); val h = Accompaniment.parse(c.text)!!
            val now = band.filter { it.tick == at }
            assertTrue("${c.text} T. ${c.measure + 1}", now.isNotEmpty() && now.all { Math.floorMod(it.midi - h.root, 12) in h.tones })
            assertTrue(band.none { it.tick < at && it.tick + it.length > at })
        }
        // ohne Akkordsymbole nimmt die Begleitung die Akkorde aus den Noten, ohne Noten schweigt sie
        assertTrue(Accompaniment.build(s.copy(chordSymbols = emptyList()), p).isNotEmpty())
        val empty = s.copy(chordSymbols = emptyList(), measures = s.measures.map { it.copy(chords = emptyList()) })
        assertTrue(Accompaniment.build(empty, Performance.build(empty)).isEmpty())
    }

    @Test fun begleitung_ist_ein_muster_fuer_jedes_akkordinstrument() {
        val s = song(); val p = Performance.build(s)
        for (inst in Sounds.FOR_BAND) for (full in listOf(false, true)) {
            val band = Accompaniment.build(s, p, inst, full); val name = "$inst ganz=$full"
            val chords = band.filter { it.staff == Sounds.BAND_CHORDS }
            for (pm in p.timeline.dropLast(1)) {
                val at = chords.filter { it.tick >= pm.tick && it.tick < pm.tick + pm.length }.map { it.tick }.distinct()
                assertTrue("$name Takt ${pm.measureIndex + 1}: $at", at.size >= if (full && inst.held) 1 else if (full && inst != Instrument.STEEL && inst != Instrument.ELECTRIC) 2 else 4)
            }
            // die Begleitung reißt nie ab, spielt nie mehr als sechs Töne zugleich und nichts außerhalb des Umfangs
            for (t in 0 until p.totalTicks step 6.t) assertTrue(name, chords.count { it.tick <= t && it.tick + it.length > t } in 1..6)
            assertTrue(name, band.all { it.length > 0 } && chords.all { it.midi in inst.low..inst.high })
            if (!full) assertTrue("$name zerlegt: höchstens zwei Töne zugleich", chords.filter { it.tick < p.timeline.last().tick }.groupBy { it.tick }.values.all { it.size <= 2 })
            for (c in s.chordSymbols) {
                val at = p.tickAt(c.measure, c.tick); val h = Accompaniment.parse(c.text)!!
                assertTrue("$name ${c.text}", chords.filter { it.tick <= at && it.tick + it.length > at }.all { Math.floorMod(it.midi - h.root, 12) in h.tones })
            }
            java.io.File(System.getProperty("java.io.tmpdir"), "band").run {
                if (exists()) java.io.File(this, "${inst.folder}_${if (full) "ganz" else "zerlegt"}.txt").writeText((p.notes + band).joinToString("\n") { "${it.tick} ${it.length} ${it.midi} ${it.velocity} ${it.staff} ${it.delayMs}" })
            }
        }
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
            PlayNote(0.t, 23.t, 48, 70, 1, 1), PlayNote(0.t, 23.t, 52, 70, 1, 1), PlayNote(0.t, 23.t, 55, 70, 1, 1),
            PlayNote(24.t, 46.t, 41, 70, 1, 2), PlayNote(36.t, 11.t, 57, 70, 1, 3), PlayNote(48.t, 11.t, 60, 70, 1, 4),
            PlayNote(72.t, 24.t, 60, 70, 1, 5), PlayNote(0.t, 24.t, 90, 70, 0, 6), PlayNote(24.t, 24.t, 30, 70, 0, 7),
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
        for (i in Instrument.entries) for (m in i.low..i.high) for (l in if (i.layers == 1) listOf("m") else listOf("p", "m", "f"))
            assertTrue("${i.folder} $m", java.io.File(dir, "${i.folder}/${i.rootFor(m)}_$l.ogg").exists())
        // gehaltene Klänge – und nur sie – haben für jeden Ton eine Schleife von mindestens einer halben Sekunde
        val loops = java.io.File(dir, "loops.txt").readLines().filter { it.isNotBlank() }.map { it.split(' ') }.associate { it[0] to (it[1].toInt() to it[2].toInt()) }
        assertEquals(Instrument.entries.filter { it.held }.flatMap { i -> (i.roots step 3).map { "${i.folder}/$it" } }.toSet(), loops.keys)
        // jede Aufnahme hat einen Pegel – sonst klänge sie lauter oder leiser als alle anderen
        val levels = java.io.File(dir, "levels.txt").readLines().filter { it.isNotBlank() }.map { it.split(' ') }.associate { it[0] to it[1].toFloat() }
        for (i in Instrument.entries) for (r in i.roots step i.step) for (l in if (i.layers == 1) listOf("m") else listOf("p", "m", "f")) assertTrue("${i.folder}/${r}_$l", levels["${i.folder}/${r}_$l"]!! in 0.1f..8f)
        for ((k, l) in loops) assertTrue(k, l.first > 0 && l.second - l.first > 22050)
        for (i in Instrument.entries) {
            // jeder Ton höchstens einen Halbton neben einer Aufnahme (Randtöne der Gitarre und tiefe des Tenorsaxophons ausgenommen), Umfang mindestens eine Oktave
            if (i !in setOf(Instrument.STEEL, Instrument.ELECTRIC, Instrument.LEADGUITAR, Instrument.BASS)) for (m in (if (i == Instrument.ALTOSAX) 49 else i.low)..i.high) assertTrue("${i.folder} $m", kotlin.math.abs(i.rootFor(m) - m) <= 1)
            assertTrue(i.high - i.low >= 12)
        }
    }

    @Test fun zu_tiefe_stimme_wandert_als_ganzes() {
        fun line(vararg midi: Int) = midi.mapIndexed { k, m -> PlayNote(k * 12.t, 11.t, m, 70, 0, k.toLong()) }
        // Melodie um das eingestrichene C: auf dem Glockenspiel eine Oktave höher, die Tonschritte bleiben
        assertEquals(listOf(72, 76, 79, 84, 81), Sounds(right = Instrument.GLOCKENSPIEL).voicing(line(60, 64, 67, 72, 69)).toList())
        // ein einzelner zu tiefer Ton verlegt nicht das ganze Stück
        val long = IntArray(40) { 60 + it % 12 }.also { it[7] = 50 }
        assertEquals(long.map { if (it == 50) 62 else it }, Sounds(right = Instrument.VIOLIN).voicing(line(*long)).toList())
    }

    @Test fun begleitung_richtet_sich_nach_der_melodie() {
        val snd = Sounds(band = Instrument.STEEL)
        fun melody(voices: Int, velocity: Int) = (0 until 32).flatMap { k -> (0 until voices).map { PlayNote(k * 24.t, 23.t, 60 + 4 * it, velocity, 0, k.toLong()) } }
        val band = (0 until 32).flatMap { k -> listOf(PlayNote(k * 24.t, 24.t, 55, 70, Sounds.BAND_CHORDS, -1), PlayNote(k * 24.t, 22.t, 40, 70, Sounds.BAND_BASS, -1)) }
        val (chords, bass) = snd.bandMix(melody(2, 70), band, 90)
        assertTrue("$chords $bass", chords in 0.1f..0.9f && bass > chords)
        // dünne oder leise Melodie: Begleitung im selben Maß leiser; doppelt so viele Töne sind 3 dB
        assertEquals(chords / 1.4142f, snd.bandMix(melody(1, 70), band, 90).first, 0.005f)
        assertEquals(bass * Math.pow(10.0, -20 * Sounds.DYNAMIC_DB / 20).toFloat(), snd.bandMix(melody(2, 50), band, 90).second, 0.005f)
        // ohne Melodie (alles außerhalb des Umfangs) kein Absturz
        assertTrue(snd.bandMix(emptyList(), band, 90).first.isFinite())
    }

    /** Nur auf Wunsch (Ordner „mix“ im Zwischenspeicher): alles Klingende als Text, zum Abmischen mit tools/mix_levels.py. */
    @Test fun zum_abmischen() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "mix").takeIf { it.exists() } ?: return
        // eigene Stücke (score.json) in mix/stuecke zählen mit
        val pieces = listOf("lyrics/en", "cue/elise", "cue/cue", "koepfe/klavier_amazing_grace").mapNotNull { n -> javaClass.getResourceAsStream("/$n.musicxml")?.let { n.substringAfter('/') to MusicXml.parse(it) } } +
            java.io.File(dir, "stuecke").listFiles().orEmpty().map { it.nameWithoutExtension to ScoreJson.read(it.readText()) }
        for ((name, s) in pieces) {
            val p = Performance.build(s)
            fun text(n: List<PlayNote>, m: (Int) -> Int) = n.indices.filter { m(it) >= 0 }.joinToString("\n") { "${n[it].tick} ${n[it].length} ${m(it)} ${n[it].velocity} ${n[it].staff} ${n[it].delayMs}" }
            for (inst in Instrument.entries - Instrument.DRUMS) {
                val v = Sounds(inst, inst, inst).voicing(p.notes)
                java.io.File(dir, "$name.${inst.folder}.main.txt").writeText(text(p.notes) { v[it] })
                if (inst in Sounds.FOR_BAND) for (full in listOf(false, true)) {
                    val b = Accompaniment.build(s, p, inst, full)
                    java.io.File(dir, "$name.${inst.folder}.${if (full) "full" else "broken"}.txt").writeText(text(b) { b[it].midi })
                }
            }
        }
    }

    @Test fun feinstimmung_ist_logarithmisch() {
        assertEquals(1.0, Sounds.tuningRatio(0), 1e-12)
        // 100 Cent = ein Halbton: aus a′ = 440 Hz wird b′ = 466,16 Hz
        assertEquals(466.16, 440 * Sounds.tuningRatio(100), 0.01)
        assertEquals(1.0, Sounds.tuningRatio(-37) * Sounds.tuningRatio(37), 1e-12)
    }
}
