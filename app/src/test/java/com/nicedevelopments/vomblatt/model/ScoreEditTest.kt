package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Korrekturen: Oktave, zeitlich tauschen, an Stelle und Tonhöhe einsetzen, ins andere System verschieben. */
class ScoreEditTest {
    private fun p(step: Int, octave: Int, alter: Int = 0) = Pitch(step, octave, alter)
    private fun note(id: Long, staff: Int, start: Int, type: NoteType, vararg ps: Pitch, dots: Int = 0) =
        Chord(id, staff, if (staff == 0) 1 else 5, start, type, dots, ps.map { Note(it) })
    private fun rest(id: Long, staff: Int, start: Int, type: NoteType) = Chord(id, staff, if (staff == 0) 1 else 5, start, type, 0, emptyList())
    private fun score(vararg chords: Chord) =
        Score("T", 100, listOf(Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), chords.toList())))
    private fun Score.voice(staff: Int) = measures[0].chords.filter { it.staff == staff }.sortedBy { it.start }
    private fun Score.ok() = assertFalse("Takt geht nicht auf", measures[0].suspicious())

    /** Notierte Stammtonnummer (wie das Notenbild sie aus der Höhe ermittelt). */
    private fun d(step: Int, octave: Int) = octave * 7 + step

    private val bass = rest(100, 1, 0, NoteType.WHOLE).copy(wholeMeasureRest = true, duration = 96.t)

    @Test fun oktave_hoch_behaelt_vorzeichen() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(3, 4, 1)), bass)
        val r = ScoreEdit.octave(s, 1, 0, +1)
        assertEquals(p(3, 5, 1), r.chordById(1)!!.second.notes[0].pitch)
    }

    @Test fun spaeter_tauscht_mit_der_naechsten_note() {
        val s = score(
            note(1, 0, 0, NoteType.QUARTER, p(0, 4)), note(2, 0, 24.t, NoteType.QUARTER, p(1, 4)),
            note(3, 0, 48.t, NoteType.QUARTER, p(2, 4)), note(4, 0, 72.t, NoteType.QUARTER, p(3, 4)), bass,
        )
        val r = ScoreEdit.swapWithNeighbor(s, 2, +1)
        assertEquals(listOf(1L, 3L, 2L, 4L), r.voice(0).map { it.id })
        assertEquals(listOf(0, 24.t, 48.t, 72.t), r.voice(0).map { it.start })
        r.ok()
    }

    @Test fun frueher_mit_unterschiedlichen_dauern() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), note(2, 0, 48.t, NoteType.QUARTER, p(1, 4)), note(3, 0, 72.t, NoteType.QUARTER, p(2, 4)), bass)
        val r = ScoreEdit.swapWithNeighbor(s, 2, -1)
        assertEquals(listOf(2L to 0, 1L to 24.t, 3L to 72.t), r.voice(0).map { it.id to it.start })
        r.ok()
        // am Taktanfang passiert nichts
        assertEquals(r, ScoreEdit.swapWithNeighbor(r, 2, -1))
    }

    @Test fun einsetzen_in_eine_pause_teilt_sie() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), rest(2, 0, 48.t, NoteType.HALF), bass)
        val (r, sel) = ScoreEdit.insertAt(s, 0, 0, 72.t, d(4, 4), want = 24.t)
        assertNotNull(sel)
        val v = r.voice(0)
        assertEquals(listOf(0, 48.t, 72.t), v.map { it.start })
        assertEquals(listOf(false, true, false), v.map { it.isRest })
        assertEquals(p(4, 4), r.chordById(sel!!.first)!!.second.notes[sel.second].pitch)
        r.ok()
    }

    @Test fun einsetzen_am_akkordanfang_fuegt_ton_hinzu() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(0, 4)), bass)
        val (r, sel) = ScoreEdit.insertAt(s, 0, 0, 0, d(2, 4))
        assertEquals(1L, sel!!.first)
        assertEquals(listOf(p(0, 4), p(2, 4)), r.chordById(1)!!.second.notes.map { it.pitch })
        r.ok()
    }

    @Test fun einsetzen_mitten_in_einer_note_teilt_sie() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(0, 4)), bass)
        val (r, sel) = ScoreEdit.insertAt(s, 0, 0, 48.t, d(2, 4), want = 24.t)
        val v = r.voice(0)
        // C wird Halbe, die neue Note Viertel (gewünschter Wert), der Rest Pause
        assertEquals(listOf(NoteType.HALF to 0, NoteType.QUARTER to 48.t, NoteType.QUARTER to 72.t), v.map { it.type to it.start })
        assertEquals(listOf(false, false, true), v.map { it.isRest })
        assertEquals(p(2, 4), r.chordById(sel!!.first)!!.second.notes.single().pitch)
        r.ok()
    }

    @Test fun einsetzen_in_ganztaktige_pause_links() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(0, 4)), bass)
        val (r, sel) = ScoreEdit.insertAt(s, 0, 1, 24.t, d(0, 3), want = 24.t)
        val v = r.voice(1)
        assertEquals(listOf(true, false, true), v.map { it.isRest })
        assertEquals(listOf(0, 24.t, 48.t), v.map { it.start })
        assertEquals(p(0, 3), r.chordById(sel!!.first)!!.second.notes.single().pitch)
        r.ok()
    }

    @Test fun einsetzen_folgt_der_tonart() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(0, 4)), bass)
            .let { it.copy(measures = it.measures.map { m -> m.copy(fifths = -1) }) } // F-Dur: H wird B
        val (r, sel) = ScoreEdit.insertAt(s, 0, 0, 0, d(6, 4))
        assertEquals(-1, r.chordById(sel!!.first)!!.second.notes[sel.second].pitch.alter)
    }

    @Test fun andere_hand() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4), p(2, 4)), rest(2, 0, 48.t, NoteType.HALF), bass)
        val (r, sel) = ScoreEdit.moveToStaff(s, 1, 1) // E4 nach unten
        assertEquals(listOf(p(0, 4)), r.chordById(1)!!.second.notes.map { it.pitch })
        val moved = r.chordById(sel!!.first)!!.second
        assertEquals(1, moved.staff)
        assertEquals(0, moved.start)
        assertEquals(NoteType.HALF, moved.type)
        assertEquals(p(2, 4), moved.notes[sel.second].pitch)
        r.ok()
    }

    @Test fun kuerzen_im_aufgehenden_takt_laesst_pause() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), note(2, 0, 48.t, NoteType.HALF, p(2, 4)), bass)
        val r = ScoreEdit.setDuration(s, 1, NoteType.QUARTER, 0)
        assertEquals(listOf(0 to false, 24.t to true, 48.t to false), r.voice(0).map { it.start to it.isRest })
        r.ok()
    }

    @Test fun verlaengern_nimmt_pause_am_ende_weg() {
        val s = score(note(1, 0, 0, NoteType.QUARTER, p(0, 4)), note(2, 0, 24.t, NoteType.QUARTER, p(2, 4)), rest(3, 0, 48.t, NoteType.HALF), bass)
        val r = ScoreEdit.setDuration(s, 1, NoteType.HALF, 0)
        assertEquals(listOf(0 to false, 48.t to false, 72.t to true), r.voice(0).map { it.start to it.isRest })
        r.ok()
    }

    @Test fun rhythmusfehler_ruecken_weiter_nach() {
        // Takt geht nicht auf (Erkennung: Halbe statt Viertel) – nach dem Korrigieren rücken die Folgenden vor
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), note(2, 0, 48.t, NoteType.QUARTER, p(2, 4)),
            note(3, 0, 72.t, NoteType.QUARTER, p(4, 4)), note(4, 0, 96.t, NoteType.QUARTER, p(5, 4)), bass)
        val r = ScoreEdit.setDuration(s, 1, NoteType.QUARTER, 0)
        assertEquals(listOf(0, 24.t, 48.t, 72.t), r.voice(0).map { it.start })
        r.ok()
    }

    @Test fun taktbilanz() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), note(2, 0, 48.t, NoteType.QUARTER, p(2, 4)), bass)
        assertEquals(listOf(0 to 24.t), ScoreEdit.balance(s.measures[0]))
    }

    @Test fun zerlegen_in_notenwerte() {
        assertEquals(listOf(NoteType.HALF to 1), ScoreEdit.pieces(72.t))
        assertEquals(listOf(NoteType.HALF to 0, NoteType.SIXTEENTH to 0), ScoreEdit.pieces(54.t))
    }

    @Test fun verlaengern_verschluckt_keine_noten() {
        // vier Viertel, die erste wird Halbe: Die letzte passt nicht mehr – sie bleibt stehen, der rote Punkt zeigt das Zuviel
        val s = score(*Array(4) { note(it + 1L, 0, it * 24.t, NoteType.QUARTER, p(it, 4)) }, bass)
        val r = ScoreEdit.setDuration(s, 1, NoteType.HALF, 0)
        assertEquals(listOf(1L to 0, 2L to 48.t, 3L to 72.t, 4L to 96.t), r.voice(0).map { it.id to it.start })
        assertEquals(listOf(0 to -24.t), ScoreEdit.balance(r.measures[0]))
        // die überzählige Note löschen: der Takt geht wieder auf
        val d = ScoreEdit.deleteNote(r, 4, 0)
        assertEquals(listOf(1L, 2L, 3L), d.voice(0).map { it.id })
        d.ok()
    }

    /** Achteltriole auf der Eins, danach Viertel und Halbe. */
    private fun triplet() = score(
        *Array(3) { note(it + 1L, 0, it * 8.t, NoteType.EIGHTH, p(it, 4)).copy(duration = 8.t, tuplet = 3) },
        note(4, 0, 24.t, NoteType.QUARTER, p(3, 4)), note(5, 0, 48.t, NoteType.HALF, p(4, 4)), bass,
    )

    @Test fun notenwert_in_der_triole() {
        val s = triplet()
        // derselbe Wert noch einmal: nichts ändert sich
        assertEquals(s, ScoreEdit.setDuration(s, 2, NoteType.EIGHTH, 0))
        // Sechzehntel: halb so lang wie die Triolenachtel, der Rest ist eine Triolenpause
        val r = ScoreEdit.setDuration(s, 2, NoteType.SIXTEENTH, 0)
        val v = r.voice(0)
        assertEquals(listOf(0, 8.t, 12.t, 16.t, 24.t, 48.t), v.map { it.start })
        assertEquals(listOf(3, 3, 3, 3, 0, 0), v.map { it.tuplet })
        assertEquals(true to NoteType.SIXTEENTH, v[2].isRest to v[2].type)
        r.ok()
    }

    @Test fun einsetzen_in_eine_luecke() {
        // Erkennungsfehler: Nach der Halben fehlt etwas, dann ein Viertel am Ende
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), note(2, 0, 72.t, NoteType.QUARTER, p(2, 4)), bass)
        val (r, sel) = ScoreEdit.insertAt(s, 0, 0, 48.t, d(1, 4), want = 48.t)
        val v = r.voice(0)
        assertEquals(listOf(1L, sel!!.first, 2L), v.map { it.id })
        assertEquals(NoteType.QUARTER to 24.t, v[1].type to v[1].duration)
        r.ok()
        // am Taktende
        val e = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), bass)
        val (r2, _) = ScoreEdit.insertAt(e, 0, 0, 72.t, d(1, 4), want = 24.t)
        assertEquals(listOf(0 to false, 48.t to true, 72.t to false), r2.voice(0).map { it.start to it.isRest })
        r2.ok()
    }

    @Test fun ton_auf_ganztaktiger_pause() {
        val r = ScoreEdit.addNote(score(note(1, 0, 0, NoteType.WHOLE, p(0, 4)), bass), 100)
        val c = r.chordById(100)!!.second
        assertFalse(c.wholeMeasureRest); assertEquals(NoteType.WHOLE to 96.t, c.type to c.duration)
        // Dreivierteltakt: punktierte Halbe
        val w = Score("T", 100, listOf(Measure(3, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(note(1, 0, 0, NoteType.HALF, p(0, 4), dots = 1), bass.copy(duration = 72.t)))))
        val c3 = ScoreEdit.addNote(w, 100).also { it.ok() }.chordById(100)!!.second
        assertEquals(listOf(NoteType.HALF, 1, 72.t), listOf(c3.type, c3.dots, c3.duration))
    }

    @Test fun geloeschte_note_hinterlaesst_nichts() {
        val s = score(
            note(1, 0, 0, NoteType.HALF, p(0, 4)).let { c -> c.copy(notes = c.notes.map { it.copy(tieStart = true) }) },
            note(2, 0, 48.t, NoteType.HALF, p(0, 4)).let { c -> c.copy(notes = c.notes.map { it.copy(tieStop = true) }, orn = setOf(Orn.TRILL, Orn.FERMATA)) }, bass,
        ).copy(slurs = listOf(Slur(1, 2)))
        val r = ScoreEdit.deleteNote(s, 2, 0)
        val c = r.chordById(2)!!.second
        assertEquals(true to setOf(Orn.FERMATA), c.isRest to c.orn)
        assertEquals(false, r.chordById(1)!!.second.notes[0].tieStart)
        assertEquals(emptyList<Slur>(), r.slurs)
    }

    @Test fun liedtext_wandert_mit() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 4)), note(2, 0, 48.t, NoteType.QUARTER, p(2, 4)), note(3, 0, 72.t, NoteType.QUARTER, p(4, 4)), note(4, 0, 96.t, NoteType.QUARTER, p(5, 4)), bass)
            .copy(lyrics = listOf(Lyric(0, 0, 1, "A"), Lyric(0, 48.t, 1, "ve"), Lyric(0, 72.t, 1, "Ma"), Lyric(0, 96.t, 1, "ria")))
        assertEquals(listOf(0, 24.t, 48.t, 72.t), ScoreEdit.setDuration(s, 1, NoteType.QUARTER, 0).lyrics.map { it.tick })
    }

    @Test fun oktave_auf_der_schlagzeugzeile() {
        val s = score(Chord(1, 0, 1, 0, NoteType.WHOLE, 0, listOf(Note(p(0, 5), drum = Drums.at(p(0, 5).diatonic, Head.NORMAL)))), bass)
        val n = ScoreEdit.octave(s, 1, 0, -1).chordById(1)!!.second.notes[0]
        assertEquals(Drums.at(n.pitch.diatonic, Head.NORMAL), n.drum)
    }

    @Test fun neue_note_rastet_auf_sechzehntel() {
        assertEquals(listOf(0, 0, 6.t, 6.t, 12.t), listOf(0, 2.t, 4.t, 8.t, 10.t).map { com.nicedevelopments.vomblatt.ui.sixteenth(it) })
    }

    // ---- ganzer Akkord, Tasten, Bögen, Triolen (Umbau der Korrektur, 01.01.2027)

    private val ceg = arrayOf(p(0, 5), p(2, 5), p(4, 5))
    private fun two(a: List<Chord>, b: List<Chord>, fifths: Int = 0) =
        Score("T", 100, listOf(a, b).map { Measure(4, 4, fifths, listOf(Clef.TREBLE, Clef.BASS), it) })

    @Test fun ganzer_akkord_hoeher_und_eine_oktave_tiefer() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, *ceg), bass)
        assertEquals(listOf(p(1, 5), p(3, 5), p(5, 5)), ScoreEdit.step(s, 1, ScoreEdit.ALL, 1).chordById(1)!!.second.notes.map { it.pitch })
        assertEquals(listOf(4, 4, 4), ScoreEdit.octave(s, 1, ScoreEdit.ALL, -1).chordById(1)!!.second.notes.map { it.pitch.octave })
        assertEquals(1, ScoreEdit.step(s, 1, 1, 1).chordById(1)!!.second.notes.count { it.pitch == p(3, 5) })
    }

    @Test fun ganzen_akkord_loeschen_dann_die_pause() {
        val s = score(note(1, 0, 0, NoteType.HALF, *ceg), note(2, 0, 48.t, NoteType.HALF, p(0, 5)), bass)
        val r = ScoreEdit.deleteNote(s, 1, ScoreEdit.ALL)
        assertEquals(true, r.chordById(1)!!.second.isRest); r.ok()
        val q = ScoreEdit.deleteNote(r, 1, 0)
        assertEquals(listOf(2L to 0), q.voice(0).map { it.id to it.start })
        // die Ganztaktpause der anderen Hand bleibt
        assertEquals(q, ScoreEdit.deleteNote(q, 100, 0))
    }

    @Test fun taste_schaltet_ton_an_und_aus() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, *ceg), bass)
        val r = ScoreEdit.toggleKey(s, 1, p(5, 5).midi)
        assertEquals(listOf(0, 2, 4, 5), r.chordById(1)!!.second.notes.map { it.pitch.step })
        assertEquals(s, ScoreEdit.toggleKey(r, 1, p(5, 5).midi))
        // unter den tiefsten Ton
        assertEquals(p(0, 4), ScoreEdit.toggleKey(s, 1, 60).chordById(1)!!.second.notes[0].pitch)
    }

    @Test fun schwarze_tasten_nach_der_tonart() {
        assertEquals(p(6, 4, -1), ScoreEdit.spell(70, -2))
        assertEquals(p(5, 4, 1), ScoreEdit.spell(70, 0))
        assertEquals(p(3, 4, 1), ScoreEdit.spell(66, 3))
        assertEquals(p(0, 4), ScoreEdit.spell(60, 2))
        for (f in -7..7) for (m in 21..108) assertEquals(m, ScoreEdit.spell(m, f).midi)
    }

    @Test fun haltebogen_fuer_den_ganzen_akkord_ueber_den_taktstrich() {
        val s = two(listOf(note(1, 0, 0, NoteType.WHOLE, *ceg)), listOf(note(2, 0, 0, NoteType.WHOLE, p(0, 5), p(4, 5))))
        assertEquals(false, ScoreEdit.tied(s, 1, ScoreEdit.ALL, true))
        val r = ScoreEdit.toggleTie(s, 1, ScoreEdit.ALL)
        assertEquals(listOf(true, false, true), r.chordById(1)!!.second.notes.map { it.tieStart })
        assertEquals(listOf(true, true), r.chordById(2)!!.second.notes.map { it.tieStop })
        assertEquals(true, ScoreEdit.tied(r, 2, 0, after = false))
        // von der zweiten Note aus wieder lösen
        assertEquals(s, ScoreEdit.toggleTie(r, 2, ScoreEdit.ALL, after = false))
        // neue Tonhöhe: der Bogen fällt auf beiden Seiten weg
        val q = ScoreEdit.step(r, 1, 0, -1)
        assertEquals(false, q.chordById(2)!!.second.notes[0].tieStop)
    }

    @Test fun haltebogen_nur_zur_note_direkt_dahinter() {
        val s = score(note(1, 0, 0, NoteType.QUARTER, p(0, 5)), note(2, 0, 24.t, NoteType.QUARTER, p(1, 5)), note(3, 0, 48.t, NoteType.HALF, p(0, 5)), bass)
        assertEquals(null, ScoreEdit.tied(s, 1, 0, true))
        assertEquals(s, ScoreEdit.toggleTie(s, 1, 0))
    }

    @Test fun note_dahinter_nimmt_der_pause_platz_weg() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(4, 4)), rest(2, 0, 48.t, NoteType.HALF), bass)
        val (r, id) = ScoreEdit.insertAfter(s, 1, 0)
        assertEquals(listOf(1L, id), r.voice(0).map { it.id }); r.ok()
        // voller Takt ohne Pause: nichts geht verloren, der Takt ist zu voll
        val (q, _) = ScoreEdit.insertAfter(r, 1, 0)
        assertEquals(3, q.voice(0).size); assertEquals(true, q.measures[0].suspicious())
    }

    @Test fun triole_hin_und_zurueck() {
        val e = NoteType.EIGHTH
        // zu lang gelesen: drei Achtel statt einer Triole – danach geht der Takt auf
        val s = score(note(1, 0, 0, e, p(0, 5)), note(2, 0, 12.t, e, p(1, 5)), note(3, 0, 24.t, e, p(2, 5)), note(4, 0, 36.t, NoteType.HALF, p(0, 5)), note(5, 0, 84.t, NoteType.QUARTER, p(0, 5)), bass)
        val r = ScoreEdit.toggleTriplet(s, 1)
        assertEquals(listOf(0, 8.t, 16.t, 24.t, 72.t), r.voice(0).map { it.start }); r.ok()
        assertEquals(s, ScoreEdit.toggleTriplet(r, 2))
        // ging er auf, bleibt dahinter eine Pause
        val f = score(note(1, 0, 0, e, p(0, 5)), note(2, 0, 12.t, e, p(1, 5)), note(3, 0, 24.t, e, p(2, 5)), note(4, 0, 36.t, e, p(0, 5)), note(5, 0, 48.t, NoteType.HALF, p(0, 5)), bass)
        ScoreEdit.toggleTriplet(f, 1).let { t -> t.ok(); assertEquals(6, t.voice(0).size) }
        assertEquals(null, ScoreEdit.triplet(f, 4))
    }

    @Test fun bindebogen_zeichen_und_fingersatz() {
        val s = score(note(1, 0, 0, NoteType.HALF, p(0, 5)), note(2, 0, 48.t, NoteType.HALF, p(1, 5)), bass)
        val r = ScoreEdit.addSlur(s, 2, 1)
        assertEquals(listOf(Slur(1, 2)), r.slurs)
        assertEquals(s, ScoreEdit.dropSlurs(r, 2))
        assertEquals(s, ScoreEdit.toggleOrn(ScoreEdit.toggleOrn(s, 1, Orn.FERMATA), 1, Orn.FERMATA))
        val g = ScoreEdit.setFinger(s, 1, 0, 3)
        assertEquals(3, g.chordById(1)!!.second.notes[0].finger); assertEquals(s, ScoreEdit.setFinger(g, 1, 0, 3))
    }

    @Test fun ganzer_akkord_in_die_andere_hand() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(0, 4), p(2, 4)), bass)
        val (r, sel) = ScoreEdit.moveToStaff(s, 1, ScoreEdit.ALL)
        assertEquals(listOf(p(0, 4), p(2, 4)), r.chordById(sel!!.first)!!.second.notes.map { it.pitch })
        assertEquals(ScoreEdit.ALL, sel.second); assertEquals(true, r.chordById(1)!!.second.isRest)
    }

    @Test fun ton_landet_nie_unsichtbar_auf_einem_anderen() {
        val s = score(note(1, 0, 0, NoteType.WHOLE, p(0, 5), p(1, 5), p(2, 5)), bass)
        assertEquals(3, ScoreEdit.free(s, 1, 0, 1)); assertEquals(-3, ScoreEdit.free(s, 1, 2, -1)); assertEquals(-1, ScoreEdit.free(s, 1, 0, -1))
    }

    @Test fun blaettern_ueber_den_taktstrich() {
        val s = two(listOf(note(1, 0, 0, NoteType.WHOLE, p(0, 5)), bass), listOf(note(2, 0, 0, NoteType.HALF, p(0, 5)), rest(3, 0, 48.t, NoteType.HALF)))
        assertEquals(2L, ScoreEdit.next(s, 1, 1)); assertEquals(1L, ScoreEdit.next(s, 2, -1)); assertEquals(null, ScoreEdit.next(s, 3, 1)); assertEquals(null, ScoreEdit.next(s, 100, 1))
        assertEquals(null, ScoreEdit.neighbor(s, 2, -1))
    }
}
