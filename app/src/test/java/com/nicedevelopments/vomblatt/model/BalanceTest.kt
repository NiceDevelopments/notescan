package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Roter Punkt „Notenwerte gehen nicht auf“: Alle Stimmen eines Systems zählen gemeinsam. */
class BalanceTest {
    private var id = 1L
    private fun n(voice: Int, start: Int, dur: Int, staff: Int = 0, rest: Boolean = false, whole: Boolean = false) = Chord(
        id = id++, staff = staff, voice = voice, start = start.t, duration = dur.t, type = NoteType.QUARTER, dots = 0,
        notes = if (rest || whole) emptyList() else listOf(Note(Pitch(0, 5, 0))), wholeMeasureRest = whole,
    )
    private fun m(vararg c: Chord) = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), c.toList())
    private fun check(expected: Int, m: Measure) {
        assertEquals(expected, m.imbalance(0))
        assertEquals(expected != 0, m.suspicious())
        assertEquals(if (expected == 0) emptyList() else listOf(0 to expected), ScoreEdit.balance(m))
    }

    /** Liederbuch: die letzte Achtel steht in der zweiten Stimme, die erste hört davor auf. */
    @Test fun stimmen_ergaenzen_sich() = check(0, m(n(1, 0, 48), n(1, 48, 36), n(2, 84, 12)))

    @Test fun zweite_stimme_nur_am_anfang() = check(0, m(n(1, 0, 96), n(2, 0, 48)))

    @Test fun luecke_zwischen_den_stimmen() = check((24).t, m(n(1, 0, 48), n(2, 72, 24)))

    @Test fun beide_hoeren_zu_frueh_auf() = check((24).t, m(n(1, 0, 72), n(2, 0, 48)))

    @Test fun eine_stimme_zu_lang() = check((-12).t, m(n(1, 0, 96), n(2, 48, 60)))

    @Test fun ganztaktige_pause_geht_auf() = check(0, m(n(1, 0, 96, whole = true)))

    /** Die andere Hand gleicht nichts aus. */
    @Test fun jede_hand_fuer_sich() {
        val x = m(n(1, 0, 72), n(5, 0, 96, staff = 1))
        assertEquals(24.t, x.imbalance(0)); assertEquals(0, x.imbalance(1))
        assertEquals(true, x.suspicious())
    }
}
