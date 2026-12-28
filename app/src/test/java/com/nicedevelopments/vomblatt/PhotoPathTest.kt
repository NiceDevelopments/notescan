package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.SystemGeom
import com.nicedevelopments.vomblatt.ui.PhotoPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zeitbalken im Foto und Stichnoten an echten Erkennungen (eigene bzw. gemeinfreie Blätter, als Foto aufgenommen). */
class PhotoPathTest {
    private fun text(n: String) = javaClass.getResource("/cue/$n")!!.readText()
    private fun load(n: String): Triple<Score, List<SystemGeom>, Int> {
        val lines = text("$n.systems.txt").trim().lines()
        val geo = lines.drop(1).map { l -> l.trim().split(" ").map { it.toFloat() }.let { SystemGeom(it[0], it[1], it[2], it[3], it[4], it[5], it[6]) } }
        return Triple(MusicXml.parse(text("$n.musicxml").byteInputStream()), geo, lines[0].removePrefix("width ").trim().toInt())
    }

    @Test fun stichnoten_verlaengern_den_takt_nicht() {
        val s = load("cue").first
        assertEquals(12, s.measures.size)
        for (m in s.measures) assertEquals("Takt", 4 * com.nicedevelopments.vomblatt.model.TPQ, m.chords.maxOf { it.start + it.duration })
        assertTrue(s.measures.all { m -> m.chords.all { it.voice == 1 } })
    }

    private fun steady(name: String) {
        val (s, geo, w) = load(name)
        val path = PhotoPath(s, geo, w)
        val ls = geo[0].ls
        var row = -1f; var last = 0f; var speeds = ArrayList<Float>(); val changes = ArrayList<Float>()
        fun close() {
            if (speeds.isEmpty()) return
            val mean = speeds.average().toFloat()
            println("$name Zeile: Tempo ${"%.2f".format(speeds.min() / mean)}–${"%.2f".format(speeds.max() / mean)} des Mittels")
            assertTrue("bleibt stehen", speeds.min() > 0.35f * mean)
            assertTrue("hüpft", speeds.max() < 2.2f * mean)
            speeds.zipWithNext { a, b -> changes.add(kotlin.math.abs(a - b) / mean) }
            speeds = ArrayList()
        }
        for ((mi, m) in s.measures.withIndex()) for (q in 0 until m.length * 2) {
            val c = path.at(mi, q / 2f)!!
            if (c.top != row) { close(); row = c.top } else speeds.add(c.x - last)
            last = c.x
            if (q % 2 == 0) m.chords.filter { it.start == q / 2 }.flatMap { it.notes }.mapNotNull { it.imgX }.let { xs ->
                if (xs.isNotEmpty()) assertTrue("neben der Note, Takt $mi: ${c.x} / ${xs.average()}", kotlin.math.abs(c.x - xs.average()) < 2.2 * ls)
            }
        }
        close()
        assertTrue("ruckt: ${changes.max()}", changes.max() < 0.2f)
    }

    @Test fun balken_laeuft_gleichmaessig_lied() = steady("cue")
    @Test fun balken_laeuft_gleichmaessig_klavier() = steady("elise")
}
