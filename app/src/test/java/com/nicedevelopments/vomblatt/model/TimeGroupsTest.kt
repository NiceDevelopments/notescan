package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zusammengesetzte Taktarten (3+2/8). */
class TimeGroupsTest {
    private fun file(time: String): Score {
        val notes = (0 until 5).joinToString("") { "<note><pitch><step>${"CDEFG"[it]}</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>eighth</type></note>" }
        fun m(k: Int, t: String) = "<measure number=\"$k\">" + (if (t.isEmpty()) "" else "<attributes><divisions>2</divisions>$t</attributes>") + notes + "</measure>"
        return MusicXml.parse(("<score-partwise><part-list><score-part id=\"P1\"><part-name/></score-part></part-list><part id=\"P1\">" + m(1, time) + m(2, "") + "</part></score-partwise>").byteInputStream())
    }

    @Test
    fun lesen_speichern_schreiben() {
        val s = file("<time><beats>3+2</beats><beat-type>8</beat-type></time>")
        val m = s.measures[1]
        assertEquals(listOf(3, 2), m.groups)
        assertEquals(5, m.beats)
        assertEquals("3+2", m.timeTop)
        assertEquals(listOf(0, TPQ * 3 / 2), m.groupStarts)
        assertEquals(0, m.imbalance(0))
        assertEquals(m.groups, ScoreJson.read(ScoreJson.write(s)).measures[1].groups)
        assertEquals(m.groups, MusicXml.parse(MusicXmlWriter.write(s).byteInputStream()).measures[1].groups)
        assertTrue(s.measures[0].sameTime(m))
    }

    @Test
    fun zweite_gruppe_wird_betont() {
        val s = file("<time><beats>3+2</beats><beat-type>8</beat-type></time>")
        val v = Performance.build(s).notes.sortedBy { it.tick }.take(5).map { it.velocity }
        assertTrue("$v", v[0] > v[3] && v[3] > maxOf(v[1], v[2], v[4]) + 3)
    }

    @Test
    fun mehrere_brueche() {
        assertEquals(listOf(4, 3) to 8, MusicXml.timeOf(listOf("2", "3"), listOf("4", "8")))
        assertEquals(listOf(5) to 8, MusicXml.timeOf(listOf("5"), listOf("8")))
        assertNull(MusicXml.timeOf(listOf("x"), listOf("8")))
    }
}
