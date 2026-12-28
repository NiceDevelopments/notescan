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

    /** Skrjabin, 6. Sonate, T. 1: Vorschlag B♭, dann H – ohne ♮ läse man B */
    @Test fun nach_einem_vorschlag_steht_das_aufloesungszeichen() {
        fun g(alter: Int, main: Int) = b(0, main).copy(graces = listOf(Grace(listOf(Pitch(6, 4, alter)))))
        assertEquals(listOf(0), signs(g(-1, 0), b(TPQ, 0)))
        assertEquals(listOf(0), signs(g(-1, -1), b(TPQ, -1)))
        assertEquals(emptyList<Int>(), signs(g(0, 0), b(TPQ, 0)))
    }

    @Test fun bogen_im_selben_takt_aendert_nichts() = assertEquals(listOf(0), signs(b(0, -1, ts = true), b(TPQ, -1, te = true), b(2 * TPQ, -1)))

    /** Skrjabin, 6. Sonate, S. 2 T. 1: sechs Sechzehntel auf einen Schlag tragen die 6, Achtel + vier Sechzehntel die 3 */
    @Test fun sextole_und_triole() {
        fun t(type: NoteType) = b(0, 0).copy(type = type, tuplet = 3)
        val e = Engraver(16f, { 20f })
        assertEquals(6, e.tupletNumber(List(6) { t(NoteType.SIXTEENTH) }))
        assertEquals(3, e.tupletNumber(List(3) { t(NoteType.EIGHTH) }))
        assertEquals(3, e.tupletNumber(listOf(t(NoteType.EIGHTH)) + List(4) { t(NoteType.SIXTEENTH) }))
    }
}
