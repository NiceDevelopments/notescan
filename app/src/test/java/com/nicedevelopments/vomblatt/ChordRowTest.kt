package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.chordRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Akkordsymbole einer Zeile dürfen sich nie überdecken („Gsus4 G Gsus2/B G/B“ auf vier Vierteln). */
class ChordRowTest {
    private fun apart(xs: List<Float>, w: List<Float>): List<Pair<Float, Float>> {
        val r = chordRow(xs, w, 4f, 16f)
        for (i in 1 until r.size) assertTrue("$r", r[i].first >= r[i - 1].first + w[i - 1] * r[i - 1].second + 3.9f)
        return r
    }

    @Test fun genug_platz_aendert_nichts() = assertEquals(listOf(10f to 1f, 100f to 1f), apart(listOf(10f, 100f), listOf(50f, 200f)))

    @Test fun vier_akkorde_im_takt() {
        val r = apart(listOf(0f, 38f, 76f, 114f), listOf(43f, 11f, 60f, 27f))
        assertEquals(38f, r[1].first, 0.01f); assertEquals(114f, r[3].first, 0.01f) // die übrigen bleiben über ihrer Note
        assertTrue("$r", r[2].second > 0.75f)
    }

    @Test fun sehr_eng_schiebt_weiter() { apart(listOf(0f, 20f, 40f), listOf(60f, 60f, 60f)) }

    /** „dim.“ unter einem tiefen Akkord (Stay Together T. 13) weicht nach unten aus, sonst bleibt es in der Mitte */
    @Test fun zeichen_zwischen_den_systemen_weicht_aus() {
        fun mid(top: Float, bottom: Float) = com.nicedevelopments.vomblatt.engrave.clearMid(50f, top, bottom, 10f)
        assertEquals(50f, mid(20f, 80f), 0.01f)
        assertEquals(65f, mid(55f, 80f), 0.01f)
        assertEquals(35f, mid(20f, 45f), 0.01f)
        assertEquals(58f, mid(52f, 64f), 0.01f)
    }
}
