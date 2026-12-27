package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Vorzeichen nach einem Haltebogen über den Taktstrich (Bläsersatz, Posaune T. 2: gehaltenes B, dann neu angeschlagenes B). */
class AccidentalTest {
    private var id = 0L
    private fun b(start: Int, alter: Int, ts: Boolean = false, te: Boolean = false) = Chord(
        id = ++id, staff = 0, voice = 1, start = start, duration = TPQ, type = NoteType.QUARTER, dots = 0,
        notes = listOf(Note(Pitch(6, 4, alter), tieStart = ts, tieStop = te)),
    )

    /** Notenanfänge (in Vierteln), an denen ein Vorzeichen steht. */
    private fun signs(vararg c: Chord): List<Int> {
        val shown = Engraver(16f, { 20f }).accidentals(Measure(4, 4, 0, listOf(Clef.TREBLE), c.toList()))
        return c.filter { (it.id to 0) in shown }.map { it.start / TPQ }
    }

    @Test fun neu_angeschlagen_steht_das_zeichen_wieder_da() = assertEquals(listOf(1), signs(b(0, -1, te = true), b(TPQ, -1), b(2 * TPQ, -1)))

    @Test fun auch_wenn_der_bogen_im_takt_weitergeht() =
        assertEquals(listOf(2), signs(b(0, -1, ts = true, te = true), b(TPQ, -1, te = true), b(2 * TPQ, -1)))

    @Test fun wechsel_nach_gehaltenem_ton_bekommt_aufloesung() = assertEquals(listOf(1), signs(b(0, -1, te = true), b(TPQ, 0), b(2 * TPQ, 0)))

    @Test fun bogen_im_selben_takt_aendert_nichts() = assertEquals(listOf(0), signs(b(0, -1, ts = true), b(TPQ, -1, te = true), b(2 * TPQ, -1)))
}
