package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.model.Frames
import com.nicedevelopments.vomblatt.model.OcrText
import com.nicedevelopments.vomblatt.model.SystemGeom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Formteile im Kästchen (02.01.2027, „Wald-Polka“ mit Bleistift): Rahmen gegen Akkorde und Handschrift. */
class FramesTest {
    private val w = 1000; private val h = 1000
    private val page = IntArray(w * h) { 190 }
    private val systems = (0 until 4).map { val y = 200f + 220 * it; SystemGeom(y, y + 60, y, y + 60, 50f, 950f, 15f) }

    init { for (s in systems) for (i in 0..4) for (x in 50..950) page[(s.top0.toInt() + 15 * i) * w + x] = 60 }

    private fun dot(x: Int, y: Int) { for (a in 0..2) for (b in 0..2) page[(y + a) * w + x + b] = 50 }
    private fun frame(cx: Int, cy: Int, lean: Float = 0f) { for (d in -5..5) dot(cx + d, cy); for (i in -25..25) { val d = (i * lean).toInt(); dot(cx + i, cy - 25 + d); dot(cx + i, cy + 25 + d); dot(cx - 25 - d, cy + i); dot(cx + 25 - d, cy + i) } }
    private fun ring(cx: Int, cy: Int) { for (y in -40..40) for (x in -40..40) if (hypot(x.toFloat(), y.toFloat()) in 25f..28f) page[(cy + y) * w + cx + x] = 50 }
    private fun text(t: String, cx: Int, cy: Int) = OcrText(t, cx - 11f, cy - 12f, cx + 11f, cy + 12f)
    private fun mark(vararg l: OcrText) = Frames.mark(l.toList(), systems, Frames.Gray(w, h) { x, y, n, m -> IntArray(n * m) { page[(y + it / n) * w + x + it % n] } })

    @Test fun reihe_mit_handschrift_und_luecke() {
        frame(300, 150); frame(700, 370, 0.04f); frame(500, 590); frame(200, 810, -0.04f)
        // das „C“ hat die Texterkennung übersehen, „D“ und „B“ ohne Rahmen sind Handschrift
        val out = mark(text("A", 300, 150), text("D", 600, 150), text("B", 700, 370), text("B", 800, 590), text("D", 200, 810), text("Halleluja", 400, 370))
        assertEquals(listOf("A", "B", "C", "D"), out.filter { it.boxed }.sortedBy { it.cy }.map { it.text })
        assertEquals(500f, out.first { it.text == "C" }.cx, 4f)
        assertEquals(listOf("Halleluja"), out.filter { !it.boxed }.map { it.text })
    }

    @Test fun mehrere_luecken() {
        frame(300, 150); frame(700, 370); frame(200, 590); frame(600, 590); frame(300, 810)
        assertEquals(listOf("A", "B", "C", "D", "E"), mark(text("A", 300, 150), text("B", 700, 370)).filter { it.boxed }.sortedWith(compareBy({ it.cy }, { it.cx })).map { it.text })
    }

    /** Zwei Hälse, Balken und oberste Notenlinie sind kein Kasten („Lyra“: erfundenes F und G). */
    @Test fun balkengruppe_ist_kein_kasten() {
        frame(300, 150); frame(700, 370); frame(500, 590)
        for (y in 810..860) { dot(300, y); dot(350, y) }
        for (x in 300..350) for (y in 808..814) dot(x, y)
        for (d in -5..5) dot(325 + d, 835)
        assertEquals(listOf("A", "B", "C"), mark(text("A", 300, 150), text("B", 700, 370), text("C", 500, 590)).filter { it.boxed }.map { it.text })
    }

    @Test fun akkorde_bleiben() {
        frame(300, 150); frame(700, 370); frame(500, 590)
        val out = mark(text("A", 300, 150), text("B", 700, 370), text("C", 500, 590), text("G", 500, 150), text("Am7", 300, 370))
        assertTrue(out.filter { !it.boxed }.map { it.text }.containsAll(listOf("G", "Am7")))
    }

    @Test fun kreis_ist_kein_rahmen() {
        ring(300, 150); ring(500, 370); ring(500, 590)
        val l = listOf(text("A", 300, 150), text("B", 500, 370), text("C", 500, 590))
        assertEquals(l, mark(*l.toTypedArray()))
    }
}
