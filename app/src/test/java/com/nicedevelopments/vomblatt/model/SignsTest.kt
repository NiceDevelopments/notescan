package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Übrige Notationszeichen (Stufe 2 bis 6): lesen, erhalten, spielen. */
class SignsTest {
    private fun xml(body: String) = """<?xml version="1.0"?><score-partwise><part-list><score-part id="P1"/></part-list><part id="P1">$body</part></score-partwise>""".byteInputStream()
    private fun note(step: String, oct: Int, dur: Int, type: String, extra: String = "", notations: String = "", staff: Int = 1) =
        """<note>$extra<pitch><step>$step</step><octave>$oct</octave></pitch><duration>$dur</duration><type>$type</type><staff>$staff</staff>${if (notations.isNotEmpty()) "<notations>$notations</notations>" else ""}</note>"""
    private fun bar(n: Int, step: String, left: String = "", right: String = "", attr: String = "") =
        """<measure number="$n">${if (n == 1) "<attributes><divisions>1</divisions></attributes>" else ""}$attr${if (left.isEmpty()) "" else "<barline location=\"left\">$left</barline>"}${note(step, 4, 4, "whole")}${if (right.isEmpty()) "" else "<barline location=\"right\">$right</barline>"}</measure>"""

    /** Speichern und als MusicXML ausgeben ändert nichts. */
    private fun check(s: Score): Score {
        assertEquals(s, ScoreJson.read(ScoreJson.write(s)))
        return MusicXmlWriter.write(s).byteInputStream().use { MusicXml.parse(it) }
    }

    private fun sheet(name: String) = javaClass.getResourceAsStream("/notation/$name.musicxml")!!.use { MusicXml.parse(it) }
    /** Taktweise: Tonhöhen und Beginn (in Vierteln) der rechten Hand. */
    private fun played(s: Score, m: Int) = Performance.build(s).let { p -> p.timeline.first { it.measureIndex == m }.let { t -> p.notes.filter { it.staff == 0 && it.tick >= t.tick - TPQ / 6 && it.tick < t.tick + t.length - TPQ / 6 }.map { it.midi to (it.tick - t.tick).toFloat() / TPQ } } }

    @Test fun verzierungen() {
        val s = sheet("verz")
        val first = s.measures.map { it.chords.first { c -> c.staff == 0 } }
        assertTrue(Orn.TURN in first[0].orn && Orn.TURN_INV in first[1].orn && Orn.MORDENT in first[2].orn && Orn.PRALL in first[3].orn && Orn.TRILL in first[4].orn)
        assertEquals(1, first[6].ornAbove)
        assertEquals(listOf(Span(first[5].id, s.measures[5].chords.last { it.staff == 0 }.id, SpanKind.TRILL)), s.spans)
        assertEquals(listOf(true, false, false), listOf(7, 8, 9).map { first[it].graces[0].slash })
        assertEquals(2, first[9].graces.size)
        assertTrue(Orn.ARPEGGIO_DOWN in first[11].orn && Orn.ARPEGGIO_DOWN !in first[10].orn)
        // Triller mit ♯: oberer Nebenton Dis statt D
        assertTrue(played(s, 6).any { it.first == 75 }); assertTrue(played(s, 4).any { it.first == 74 })
        // langer Vorschlag auf dem Schlag, die Hauptnote kommt später; kurzer davor
        assertEquals(listOf(74 to 0f, 72 to 0.5f), played(s, 8).take(2))
        assertTrue(played(s, 7).let { it[0].first == 74 && it[0].second < 0f && it[1] == 72 to 0f })
        // Arpeggio abwärts beginnt oben
        assertEquals(listOf(72, 76, 79), played(s, 10).take(3).map { it.first }); assertEquals(listOf(79, 76, 72), played(s, 11).take(3).map { it.first })
        val r = check(s)
        assertEquals(s.measures.map { m -> m.chords.map { listOf(it.orn, it.graces, it.ornAbove, it.strokes) } }, r.measures.map { m -> m.chords.map { listOf(it.orn, it.graces, it.ornAbove, it.strokes) } })
        assertEquals(1, r.spans.size)
    }

    @Test fun tremolo_glissando_und_koepfe() {
        val s = sheet("artik")
        val first = s.measures.map { it.chords.first { c -> c.staff == 0 } }
        assertEquals(listOf(1, 3), listOf(first[0].strokes, first[1].strokes))
        assertEquals(2, played(s, 0).count { it.first == 72 })
        assertEquals(8, played(s, 1).count { it.first == 72 })
        assertTrue(Orn.TREMOLO_TO in first[2].orn); assertEquals(0, first[2].tuplet)
        assertEquals(listOf(72, 79, 72, 79), played(s, 2).take(4).map { it.first })
        assertTrue(Orn.CAESURA in first[4].orn && Orn.BREATH in first[5].orn)
        assertEquals(SpanKind.GLISSANDO, s.spans.single().kind)
        assertEquals(listOf(72, 74, 76, 77, 79, 81, 83, 84), played(s, 6).take(8).map { it.first })
        assertEquals(4 to 3, first[10].notes[0].finger to first[10].notes[0].finger2)
        assertEquals(Head.CROSS, first[11].notes[0].head)
        val r = check(s)
        assertEquals(s.measures.map { m -> m.chords.map { listOf(it.orn, it.strokes, it.type, it.duration, it.notes) } }, r.measures.map { m -> m.chords.map { listOf(it.orn, it.strokes, it.type, it.duration, it.notes) } })
    }

    @Test fun nachschlag_und_vorschlag_akkord() {
        val g = { step: String, chord: Boolean -> "<note><grace slash=\"yes\"/>${if (chord) "<chord/>" else ""}<pitch><step>$step</step><octave>5</octave></pitch><type>16th</type></note>" }
        val s = MusicXml.parse(xml("<measure number=\"1\"><attributes><divisions>1</divisions></attributes>" + g("C", false) + g("E", true) + note("D", 5, 4, "whole") + g("C", false) + g("D", false) + "</measure>" + bar(2, "E")))
        val c = s.measures[0].chords[0]
        assertEquals(listOf(2, 1, 1), c.graces.map { it.notes.size }); assertEquals(listOf(false, true, true), c.graces.map { it.after })
        assertTrue(s.measures[1].chords[0].graces.isEmpty())
        assertEquals(c.graces, check(s).measures[0].chords[0].graces)
    }

    @Test fun klammer_mit_zwei_nummern() {
        val s = MusicXml.parse(xml(bar(1, "C") +
            bar(2, "D", """<ending number="1, 2" type="start">1., 2.</ending>""", """<ending number="1, 2" type="stop"/><repeat direction="backward"/>""") +
            bar(3, "E", """<ending number="3" type="start"/>""", """<ending number="3" type="discontinue"/>""") + bar(4, "F")))
        assertEquals(listOf(listOf(), listOf(1, 2), listOf(3), listOf()), s.measures.map { it.voltas })
        assertEquals("1., 2.", s.measures[1].voltaLabel)
        assertEquals(listOf(0, 1, 0, 1, 0, 2, 3), Performance.order(s))
        val r = check(s)
        assertEquals(s.measures.map { it.voltas }, r.measures.map { it.voltas })
        assertEquals(Performance.order(s), Performance.order(r))
    }

    @Test fun dreimal_spielen() {
        val s = MusicXml.parse(xml(bar(1, "C") + bar(2, "D", """<repeat direction="forward"/>""", """<repeat direction="backward" times="3"/>""") + bar(3, "E")))
        assertEquals(3, s.measures[1].times)
        assertEquals(listOf(0, 1, 1, 1, 2), Performance.order(s))
        assertEquals(Performance.order(s), Performance.order(check(s)))
    }

    @Test fun faulenzer_wiederholt_den_takt() {
        val start = """<attributes><measure-style><measure-repeat type="start">1</measure-repeat></measure-style></attributes>"""
        val stop = """<attributes><measure-style><measure-repeat type="stop"/></measure-style></attributes>"""
        val empty = """<measure number="2">$start<note><rest measure="yes"/><duration>4</duration><staff>1</staff></note></measure>"""
        val s = MusicXml.parse(xml(bar(1, "C") + empty + bar(3, "E", attr = stop)))
        assertEquals(listOf(mapOf(), mapOf(0 to 1), mapOf()), s.measures.map { it.same })
        assertEquals(listOf(60, 60, 64), Performance.build(s).notes.map { it.midi })
        val ids = s.measures.flatMap { it.chords }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(s.measures.map { it.same }, check(s).measures.map { it.same })
        // Vorbild korrigiert → der Faulenzer zieht mit
        val up = SameBars.sync(s, ScoreEdit.step(s, s.measures[0].chords[0].id, 0, 1))
        assertEquals(listOf(62, 62, 64), Performance.build(up).notes.map { it.midi })
        assertEquals(mapOf(0 to 1), up.measures[1].same)
        // Faulenzer selbst korrigiert → er wird zum gewöhnlichen Takt
        val own = SameBars.sync(s, ScoreEdit.step(s, s.measures[1].chords[0].id, 0, 1))
        assertTrue(own.measures[1].same.isEmpty())
        assertEquals(listOf(60, 62, 64), Performance.build(own).notes.map { it.midi })
    }

    @Test fun faulenzer_ueber_zwei_takte() {
        val start = """<attributes><measure-style><measure-repeat type="start">2</measure-repeat></measure-style></attributes>"""
        val rest = """<note><rest measure="yes"/><duration>4</duration><staff>1</staff></note>"""
        val s = MusicXml.parse(xml(bar(1, "C") + bar(2, "D") + """<measure number="3">$start$rest</measure><measure number="4">$rest</measure>"""))
        assertEquals(listOf(60, 62, 60, 62), Performance.build(s).notes.map { it.midi })
        assertTrue(SameBars.first(s.measures, 2, 0) && !SameBars.first(s.measures, 3, 0))
    }

    @Test fun fuenfzehnma_klingt_zwei_oktaven_hoeher_als_notiert() {
        val s = MusicXml.parse(xml("""<measure number="1"><attributes><divisions>1</divisions></attributes>
            <direction><direction-type><octave-shift type="down" size="15"/></direction-type><staff>1</staff></direction>${note("C", 7, 2, "half")}
            <direction><direction-type><octave-shift type="stop" size="15"/></direction-type><staff>1</staff></direction>${note("C", 5, 2, "half")}</measure>"""))
        assertEquals(listOf(2, 0), s.measures[0].chords.map { it.ottava })
        assertEquals(96, Performance.build(s).notes.first().midi)
        assertEquals(listOf(2, 0), check(s).measures[0].chords.map { it.ottava })
    }

    @Test fun tempo_swing_und_strichelung() {
        val s = sheet("tempo")
        val w = s.words.associateBy { it.kind to it.measure }
        assertEquals(BeatUnit.QUARTER_DOT to BeatUnit.QUARTER, w[WordKind.TEMPO to 1]!!.let { it.beat to it.beatTo })
        assertEquals(3 to 0, w[WordKind.RIT to 2]!!.let { it.untilMeasure to it.untilTick })
        assertEquals(5 to 0, w[WordKind.CRESC to 4]!!.let { it.untilMeasure to it.untilTick })
        // Swing: das zweite Achtel erst auf dem dritten Triolenachtel; ab „Straight“ wieder gerade (dort anderthalbmal so langsam)
        assertEquals(listOf(0f, 0.67f, 1f, 1.67f), played(s, 0).take(4).map { Math.round(it.second * 100) / 100f })
        assertEquals(listOf(0f, 0.75f, 1.5f, 2.25f), played(s, 9).take(4).map { Math.round(it.second * 100) / 100f })
        // „♩. = ♩“: die neue Viertel dauert so lange wie die alte punktierte
        Performance.build(s).timeline.let { t -> assertEquals(1.5f, t[1].length.toFloat() / t[0].length, 0.01f) }
        assertTrue(Orn.FERMATA_LONG in s.measures[6].chords.first { it.staff == 0 }.orn && Orn.FERMATA_SHORT in s.measures[7].chords.first { it.staff == 0 }.orn)
        assertEquals(s.words, check(s).words)
        // Swingzeichen „♫ = ♩³♪“
        val sign = s.copy(words = listOf(WordMark(0, 0, 0, "", WordKind.SWING, beat = BeatUnit.EIGHTH, place = 0)))
        assertEquals(sign.words, check(sign).words)
    }

    @Test fun druckbild() {
        val s = sheet("druck")
        val c = check(s)
        assertEquals(1, s.measures[0].timeSign)
        assertEquals(listOf(BarStyle.DOUBLE, BarStyle.DASHED, BarStyle.DOTTED), s.measures.subList(3, 6).map { it.bar })
        assertEquals(listOf(Clef.ALTO, Clef.TENOR, Clef.TREBLE), s.measures.subList(9, 12).map { it.clefs[0] })
        assertTrue(s.measures[12].barFermata)
        assertEquals(s.measures.map { listOf(it.bar, it.timeSign, it.barFermata, it.clefs) }, c.measures.map { listOf(it.bar, it.timeSign, it.barFermata, it.clefs) })
        assertEquals(listOf("La", "lu"), c.lyrics.map { it.text })
        assertEquals(0, s.sungStaff)
        // Fermate über dem Taktstrich hält kurz an
        Performance.build(s).timeline.let { t -> assertTrue(t[12].length > t[13].length) }
        // Schrägköpfe geben nur den Rhythmus an
        assertEquals(emptyList<Any>(), played(s, 7))
        assertEquals(8, played(s, 8).size)
        // Vorzeichen stehen in jedem Schlüssel im System
        for (k in Clef.entries) assertTrue("$k", 8 + (30 - k.bottom) + k.keyShift in 2..9)
    }

    private val quarters = listOf("C", "D", "E", "F").joinToString("") { note(it, 4, 1, "quarter") }
    private fun words(t: String) = "<direction><direction-type><words>$t</words></direction-type></direction>"

    @Test fun pizzicato_und_daempfer() {
        val body = """<measure number="1"><attributes><divisions>1</divisions></attributes>$quarters</measure><measure number="2">${words("pizz.")}$quarters</measure>
            <measure number="3">${words("arco")}${words("con sord.")}$quarters</measure><measure number="4">${words("senza sord.")}$quarters</measure>"""
        val s = MusicXml.parse(xml(body))
        assertEquals(listOf("pizz.", "arco", "con sord.", "senza sord."), check(s).words.map { it.text })
        val p = Performance.build(s)
        fun notes(m: Int) = p.timeline[m].let { t -> p.notes.filter { it.tick in t.tick until t.tick + t.length } }
        assertTrue(notes(1).all { it.length <= TPQ / 4 } && notes(0).all { it.length > TPQ / 2 } && notes(2).all { it.length > TPQ / 2 })
        assertTrue(notes(2).map { it.velocity }.average() < notes(0).map { it.velocity }.average() - 8)
        assertEquals(notes(0).map { it.velocity }.average(), notes(3).map { it.velocity }.average(), 4.0)
        // am Klavier ohne Wirkung
        val piano = s.copy(measures = s.measures.map { m -> m.copy(chords = m.chords + m.chords.map { it.copy(id = it.id + 1000, staff = 1) }) })
        assertTrue(Performance.build(piano).notes.none { it.length <= TPQ / 4 })
    }

    @Test fun kein_akkord() {
        val c = "<harmony><root><root-step>C</root-step></root><kind text=\"\">major</kind></harmony>"
        val nc = "<harmony><root><root-step text=\"\">C</root-step></root><kind text=\"N.C.\">none</kind></harmony>"
        val s = MusicXml.parse(xml("""<measure number="1"><attributes><divisions>1</divisions></attributes>$c$quarters</measure><measure number="2">$nc$quarters</measure><measure number="3">$c$quarters</measure>"""))
        assertEquals(listOf("C", "N.C.", "C"), s.chordSymbols.map { it.text })
        assertEquals(s.chordSymbols, check(s).chordSymbols)
        assertEquals(listOf("N.C.", "N.C.", "N.C.", null), listOf("N.C.", "NC", "(N.C.)", "NO").map(ChordText::of))
        val p = Performance.build(s)
        for (full in listOf(false, true)) for (inst in listOf(Instrument.STEEL, Instrument.PIANO)) {
            val band = Accompaniment.build(s, p, inst, full)
            val t = p.timeline[1]
            assertTrue("Im Takt ohne Akkord schweigt die Begleitung", band.none { it.tick < t.tick + t.length && it.tick + it.length > t.tick + TPQ / 20 })
            assertTrue(band.any { it.tick < t.tick } && band.any { it.tick >= t.tick + t.length })
        }
    }

    @Test fun ossia_wird_nicht_mitgespielt() {
        val ossia = """<staff-details number="1"><staff-type>ossia</staff-type></staff-details>"""
        val body = """<measure number="1"><attributes><divisions>1</divisions><staves>3</staves><clef number="1"><sign>G</sign><line>2</line></clef><clef number="2"><sign>G</sign><line>2</line></clef><clef number="3"><sign>F</sign><line>4</line></clef>$ossia</attributes>
            ${note("A", 5, 4, "whole", staff = 1)}<backup><duration>4</duration></backup>${note("C", 5, 4, "whole", staff = 2)}<backup><duration>4</duration></backup>${note("C", 3, 4, "whole", staff = 3)}</measure>"""
        val s = MusicXml.parse(xml(body))
        assertEquals(listOf(0 to 72, 1 to 48), s.measures[0].chords.map { it.staff to it.notes[0].pitch.midi })
        assertEquals(listOf(Clef.TREBLE, Clef.BASS), s.measures[0].clefs.take(2))
    }

    @Test fun null_statt_o() = assertEquals(listOf(WordKind.A_TEMPO, WordKind.TEMPO), listOf("a temp0", "Allegr0").map { WordKind.of(it) })
}
