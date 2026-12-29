package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.ui.PlayReview
import com.nicedevelopments.vomblatt.ui.ReviewAsk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayReviewTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1000 * day

    private fun ask(
        recognized: Int = 3, listened: Long = 20_000, bars: Int = 20, odd: Int = 0, installed: Long = 3 * day,
        first: Long = 0, atFirst: Int = 3, second: Long = 0, inStore: Boolean = false,
    ) = PlayReview.due(recognized, listened, bars, odd, installed, now, first, atFirst, second, inStore)

    @Test fun erste_frage_ist_googles_karte() {
        assertEquals(ReviewAsk.PLAY_CARD, ask())
        assertEquals(ReviewAsk.NONE, ask(recognized = 2))
        assertEquals(ReviewAsk.NONE, ask(listened = 19_999))
        assertEquals(ReviewAsk.NONE, ask(installed = 3 * day - 1))
        assertEquals(ReviewAsk.NONE, ask(odd = 3))
    }

    @Test fun zweite_frage_ist_der_eigene_dialog() {
        val first = now - 90 * day
        assertEquals(ReviewAsk.OWN_DIALOG, ask(recognized = 4, first = first))
        assertEquals(ReviewAsk.NONE, ask(recognized = 4, first = first + 1))
        assertEquals(ReviewAsk.NONE, ask(recognized = 3, first = first))
        assertEquals(ReviewAsk.NONE, ask(recognized = 4, first = first, inStore = true))
        assertEquals(ReviewAsk.NONE, ask(recognized = 4, first = first, second = now - day))
        assertEquals(ReviewAsk.NONE, ask(recognized = 4, first = first, listened = 5_000))
    }

    @Test fun kaum_rote_punkte() {
        assertTrue(PlayReview.readWell(8, 1))
        assertFalse(PlayReview.readWell(8, 2))
        assertTrue(PlayReview.readWell(40, 4))
        assertFalse(PlayReview.readWell(40, 5))
        assertFalse(PlayReview.readWell(0, 0))
    }

    @Test fun gehoerte_zeit_zaehlt_nur_beim_spielen() {
        val v = PlayReview.Visit(true)
        v.playing(true, 1_000); assertEquals(4_000, v.listened(5_000))
        v.playing(false, 11_000); assertEquals(10_000, v.listened(99_000))
        v.playing(true, 100_000); v.playing(false, 120_000)
        assertEquals(30_000, v.listened(500_000))
    }
}
