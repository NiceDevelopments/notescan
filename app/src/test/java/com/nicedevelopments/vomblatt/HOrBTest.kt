package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.model.Accompaniment
import com.nicedevelopments.vomblatt.model.ChordSymbol
import com.nicedevelopments.vomblatt.model.PartNames
import com.nicedevelopments.vomblatt.model.Pitch
import com.nicedevelopments.vomblatt.model.Transpose
import com.nicedevelopments.vomblatt.ui.MusicNames
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Einstellung „H oder B“ (Gideon, 01.01.2027). */
class HOrBTest {
    private val h = Pitch(6, 4, 0); private val b = Pitch(6, 4, -1); private val fis = Pitch(3, 4, 1); private val es = Pitch(2, 4, -1)
    @After fun reset() { MusicNames.useH = null }

    private fun names(lang: String = "de") = listOf(h, b, fis, es).map { MusicNames.note(it, lang) + MusicNames.world(it, lang) }
    private fun keys(lang: String = "de") = listOf(MusicNames.key(5, lang), MusicNames.key(-2, lang), MusicNames.key(2, lang, true), MusicNames.key(-5, lang, true))

    @Test fun ohne_wahl_wie_bisher() {
        assertEquals(listOf("H (int. B)", "B (int. B♭)", "Fis", "Es"), names())
        assertEquals(listOf("H-Dur", "B-Dur", "h-Moll", "b-Moll"), keys())
    }

    @Test fun gewaehltes_h_ohne_zusatz() {
        MusicNames.useH = true
        assertEquals(listOf("H", "B", "Fis", "Es"), names()); assertEquals(listOf("H-Dur", "B-Dur", "h-Moll", "b-Moll"), keys())
    }

    @Test fun gewaehltes_b_ueberall() {
        MusicNames.useH = false
        assertEquals(listOf("B", "B♭", "Fis", "Es"), names())
        assertEquals(listOf("B-Dur", "B♭-Dur", "b-Moll", "b♭-Moll"), keys())
        assertEquals("B♭4", MusicNames.pitch(b, "de")); assertEquals("B♭", MusicNames.above(b, "de", false)); assertEquals("Si♭", MusicNames.above(b, "de", true))
        // andere Sprachen bleiben, wie sie sind
        assertEquals("B♭", MusicNames.note(b, "en")); assertEquals("Bes", MusicNames.note(b, "nl"))
    }

    private val parts = listOf("B♭ Trompete", "B-Trompete 1", "Bb Clarinet", "Klarinette in B", "B-flat Trumpet 2", "Horn in H", "Es-Horn", "Trompete 1+2 in B", "Flöte", "Clarinette en si♭", "Bariton", "Kontrabass")

    @Test fun instrumentnamen() {
        assertEquals(parts, parts.map(MusicNames::instrument))
        val shifts = parts.map { PartNames.known(it)?.shift }
        MusicNames.useH = true
        assertEquals(listOf("B Trompete", "B-Trompete 1", "B Clarinet", "Klarinette in B", "B Trumpet 2", "Horn in H", "Es-Horn", "Trompete 1+2 in B", "Flöte", "Clarinette en si♭", "Bariton", "Kontrabass"), parts.map(MusicNames::instrument))
        MusicNames.useH = false
        assertEquals(listOf("B♭ Trompete", "B♭-Trompete 1", "B♭ Clarinet", "Klarinette in B♭", "B♭ Trumpet 2", "Horn in B", "Es-Horn", "Trompete 1+2 in B♭", "Flöte", "Clarinette en si♭", "Bariton", "Kontrabass"), parts.map(MusicNames::instrument))
        // Die Wahl ändert nur die Anzeige, nie den Klang
        assertEquals(shifts, parts.map { PartNames.known(it)?.shift })
        assertEquals(-2, shifts[0]!!.chromatic)
    }

    private fun spell(h: Boolean, vararg t: String) = Transpose.spelled(t.map { ChordSymbol(0, 0, it) }, h).map { it.text }

    @Test fun akkordsymbole() {
        // international gedruckt
        assertEquals(listOf("H7", "B", "Bmaj7/D", "G/H", "F#m"), spell(true, "B7", "Bb", "Bbmaj7/D", "G/B", "F#m"))
        assertEquals(listOf("B7", "Bb", "G/B"), spell(false, "B7", "Bb", "G/B"))
        // deutsch gedruckt (ein H verrät es): Dort ist B schon das b
        assertEquals(listOf("B7", "Bb", "G/B", "Bbm7"), spell(false, "H7", "B", "G/H", "Bm7"))
        assertEquals(listOf("H7", "B", "N.C."), spell(true, "H7", "B", "N.C."))
    }
}
