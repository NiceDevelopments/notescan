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

    @Test fun lied() = check("/lyrics/en.musicxml")
    @Test fun klavier() = check("/cue/elise.musicxml")
}
