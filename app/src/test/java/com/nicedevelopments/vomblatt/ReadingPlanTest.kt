package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.ui.Jump
import com.nicedevelopments.vomblatt.ui.ReadingPlan
import com.nicedevelopments.vomblatt.ui.ReadingView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Passt eine Wiederholung ganz auf den Bildschirm, wird bis zum Rücksprung nicht gescrollt (Gideon 27.12.2026, „Memories“). */
class ReadingPlanTest {
    private val T = com.nicedevelopments.vomblatt.model.TPQ / 24   // hier wird in Vierundzwanzigsteln eines Viertels gemessen

    /** Wiederholung vom Anfang der Zeile [from] bis zum Ende der Zeile [to] (ab 0), Bildschirm [lines] Zeilen hoch. */
    private fun run(from: Int, to: Int, lines: Float, check: (perf: Performance, line: (Double) -> Int, y: List<Float>, height: Float) -> Unit) {
        val raw = MusicXml.parse(javaClass.getResourceAsStream("/lyrics/en.musicxml")!!)
        fun lay(s: com.nicedevelopments.vomblatt.model.Score) = Engraver(16f, { 20f }).layout(s, 700f, marginX = 40f, topPad = 20f)
        val sys = lay(raw).measures.groupBy({ it.system }, { it.index })
        val s = raw.copy(measures = raw.measures.mapIndexed { i, m -> m.copy(repeatStart = i == sys[from]!!.min() && from > 0, repeatEnd = i == sys[to]!!.max()) })
        val l = lay(s); assertTrue(l.systems.size >= 5)
        val p = Performance.build(s); val h = l.systems[0].bottom - l.systems[0].top
        val vp = l.systems.take(lines.toInt()).last().bottom + h * (lines - lines.toInt()); val max = (l.systems.last().bottom + 40f - vp).coerceAtLeast(0f)
        val plan = ReadingPlan(ReadingView(l, s, vp, max), l, p, vp, max)
        val y = (0 until p.totalTicks / T * 2).map { q -> val pos = q / 2.0 * T; plan.top(pos, Jump.next(p, pos, null, 0.05 * T))!! }
        val step = y.zipWithNext { a, b -> kotlin.math.abs(a - b) }
        println("Zeilen $from–$to, Bild $lines: größter Schritt je halbem Tick %.1f (Zeile %.0f)".format(step.max(), h))
        // immer: die gespielte Zeile ist ganz im Bild, nichts springt
        y.forEachIndexed { q, top -> if (Jump.next(p, q / 2.0 * T, null, 0.05 * T)?.view(q / 2.0 * T).let { it != null && it > 0f }) return@forEachIndexed // gleitet gerade zurück
            val ls = l.systems[l.measures.first { it.index == p.playedAt((q / 2.0 * T).toInt())!!.measureIndex }.system]; assertTrue("q=$q", ls.top >= top - 1 && ls.bottom <= top + vp + 1) }
        check(p, { t -> l.measures.first { it.index == p.playedAt((t * T).toInt())!!.measureIndex }.system }, y, h)
    }

    private fun second(p: Performance) = p.timeline.indices.first { it > 0 && p.timeline[it].measureIndex <= p.timeline[it - 1].measureIndex }.let { p.timeline[it].tick / T }

    @Test fun wiederholung_im_bild_steht_still() = run(0, 1, 3.2f) { p, line, y, h ->
        val back = second(p) * 2
        assertTrue("erster Durchgang steht", y.take(back + 1).all { it == y[0] })
        // letzter Durchgang: ganz gewohnt weiter, ohne Ruck
        assertTrue(y.last() > h * 0.5f)
        assertTrue(y.zipWithNext { a, b -> b - a }.all { it > -0.01f && it < h * 0.03f })
        assertEquals(0, line(back / 2.0))
    }

    @Test fun wiederholung_spaeter_im_stueck() = run(2, 3, 3.2f) { p, line, y, h ->
        val back = second(p) * 2
        val start = (0 until back).first { line(it / 2.0) == 2 }
        assertTrue("steht spätestens nach zwei Schlägen", y.subList(start + 100, back + 1).let { it.max() - it.min() < 0.5f })
        assertTrue("ohne Ruck", y.zipWithNext { a, b -> kotlin.math.abs(b - a) }.all { it < h * 0.06f })
    }

    @Test fun zu_lange_wiederholung_scrollt_wie_bisher() = run(0, 3, 2.2f) { p, _, y, h ->
        val back = second(p) * 2
        assertTrue("scrollt mit", y[back - 40] > h * 0.8f)
        assertTrue("und kehrt zurück", y[back + 1] < h * 0.1f)
    }
}
