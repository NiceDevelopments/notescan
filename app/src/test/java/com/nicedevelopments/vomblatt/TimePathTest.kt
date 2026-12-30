package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.ui.ScorePath
import com.nicedevelopments.vomblatt.ui.cursorAt
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zeitbalken im Notenbild: läuft über Taktstriche hinweg gleichmäßig (Gideon 27.12.: „durchgehend flüssig“). */
class TimePathTest {
    private fun check(path: String) {
        val s = MusicXml.parse(javaClass.getResourceAsStream(path)!!)
        val layout = Engraver(16f, { 20f }).layout(s, 1000f, marginX = 40f, topPad = 20f)
        for ((sys, boxes) in layout.measures.groupBy { it.system }) {
            val xs = ArrayList<Float>()
            for (mb in boxes.sortedBy { it.index }) for (q in 0 until s.measures[mb.index].length * 4) {
                val c = cursorAt(layout, mb.index, q / 4f)!!
                if (layout.measures.first { it.index == c.measure }.system == sys) xs.add(c.x)
                // beim Anschlag höchstens einen Notenkopf neben der Note
                if (q % 4 == 0) layout.slotX[mb.index]!!.dropLast(1).firstOrNull { it.first == q / 4 }?.let { (_, x) ->
                    if (c.measure == mb.index) assertTrue("$path Takt ${mb.index + 1}: ${(c.x - x) / layout.sp} neben der Note", kotlin.math.abs(c.x - x) <= (ScorePath.SLACK + 0.5f) * layout.sp)
                }
            }
            val v = xs.zipWithNext { a, b -> b - a }; val mean = v.average()
            println("$path Zeile ${sys + 1}: Tempo %.2f–%.2f, größter Wechsel %.3f".format(v.min() / mean, v.max() / mean, v.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() / mean))
            assertTrue("bleibt stehen", v.min() > 0.3 * mean)
            assertTrue("springt", v.max() < 2.5 * mean)
            assertTrue("ruckt", v.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() < 0.1 * mean)
        }
    }

    /** Zeilenwechsel: Der Balken ist rechtzeitig in der neuen Zeile, läuft dort nur nach rechts und trifft die erste Note beim Erklingen. */
    @Test fun anlaufInDieNaechsteZeile() {
        for (path in listOf("/lyrics/en.musicxml", "/cue/cue.musicxml", "/cue/elise.musicxml")) {
            val s = MusicXml.parse(javaClass.getResourceAsStream(path)!!)
            val layout = Engraver(16f, { 20f }).layout(s, 1000f, marginX = 40f, topPad = 20f)
            var seen = 0
            for (mb in layout.measures) {
                val next = layout.measures.firstOrNull { it.index == mb.index + 1 && it.system != mb.system } ?: continue
                val slots = layout.slotX[mb.index]!!; val end = slots.last().first; val last = slots.dropLast(1).last().first
                val first = layout.slotX[next.index]!!.first().second
                val lead = com.nicedevelopments.vomblatt.ui.TimePath.lead(end.toFloat(), last.toFloat())
                assertTrue("zu kurz: $lead", lead >= com.nicedevelopments.vomblatt.model.TPQ / 6f)
                // der letzte Ton wird noch in seiner Zeile angeschlagen
                assertTrue(cursorAt(layout, mb.index, last.toFloat())!!.measure == mb.index)
                val xs = (1..20).map { cursorAt(layout, mb.index, end - lead * (1 - it / 20f) + if (it == 20) -1f else 0f)!! }
                assertTrue(xs.all { it.measure == next.index })
                assertTrue(xs.zipWithNext { a, b -> b.x - a.x }.all { it >= 0f })
                assertTrue("$path Takt ${next.index + 1}", kotlin.math.abs(xs.last().x - first) < 0.1f * layout.sp && kotlin.math.abs(cursorAt(layout, next.index, 0f)!!.x - first) < 0.01f)
                // ein Tipp ans Zeilenende setzt die Marke in dieser Zeile, nicht in der nächsten
                val tap = com.nicedevelopments.vomblatt.ui.tapTick(layout, mb.index, layout.systems[mb.system].x1)
                assertTrue(cursorAt(layout, mb.index, tap.toFloat())!!.measure == mb.index)
                seen++
            }
            assertTrue(seen > 2)
        }
    }

    @Test fun lied() = check("/lyrics/en.musicxml")
    @Test fun klavier() = check("/cue/elise.musicxml")
}
