package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.ui.FollowView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FollowViewTest {
    private val vp = 1500f
    private val frame = 16_666_667L

    /** Folgt einem gleichmäßig wandernden Soll, bis es eingeschwungen ist. */
    private class Run(val f: FollowView, val vp: Float, val frame: Long) {
        var now = 0L; var y = 0; var aim = 0f
        fun next(speed: Float = 1.5f, held: Boolean = false): Int { now += frame; aim += speed; f.step(aim, y, vp, false, held, now)?.let { y = it }; return y }
    }

    private fun settled() = Run(FollowView(), vp, frame).also { r -> r.f.start(0, FollowView.START_MS, 0); repeat(60) { r.next() }; assertEquals(r.aim, r.y.toFloat(), 1f) }

    @Test fun rueckkehr_nach_eigenem_scrollen_ist_weich() {
        for (away in listOf(500, 3000, -80)) {
            val r = settled()
            repeat(30) { r.y += away / 30; val before = r.y; r.next(held = true); assertEquals("nicht gegen den Finger", before, r.y) }
            val dist = abs(r.y - r.aim)
            val steps = ArrayList<Int>()
            var n = 0
            while (abs(r.y - r.aim) > 1.5f && n++ < 60) { val b = r.y; r.next(); steps.add(abs(r.y - b)) }
            assertTrue("dauert ${n * 16} ms", n in 14..30)
            // sanftes Anlaufen und Auslaufen, kein Sprung in einem einzelnen Bild
            assertTrue("Anfang $steps", steps.first() <= dist * 0.03f + 3)
            assertTrue("Ende $steps", steps.last() <= dist * 0.05f + 3)
            assertTrue("größter Schritt $steps", steps.max() <= dist * 0.12f + 3)
        }
    }

    @Test fun stehendes_soll_laesst_in_ruhe_nachsehen() {
        val r = settled(); r.next(0f); r.next(0f)
        r.y += 900
        assertNull(r.f.step(r.aim, r.y, vp, false, false, r.now + frame))
    }

    @Test fun rueckkehr_laeuft_bei_stehendem_soll_zu_ende() {
        val r = settled(); r.y += 900
        r.next(); repeat(40) { r.next(0f) }
        assertEquals(r.aim, r.y.toFloat(), 1f)
    }
}
