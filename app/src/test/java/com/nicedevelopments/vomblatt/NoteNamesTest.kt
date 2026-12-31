package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.engrave.Op
import com.nicedevelopments.vomblatt.engrave.TextStyle
import com.nicedevelopments.vomblatt.engrave.freeSpot
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.Pitch
import com.nicedevelopments.vomblatt.ui.MusicNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notennamen über den Noten (Gideon, 31.12.2026). */
class NoteNamesTest {
    @Test fun `Schreibweise je Land, Buchstaben oder Silben`() {
        val fis = Pitch(3, 4, 1); val b = Pitch(6, 4, -1); val h = Pitch(6, 4, 0)
        assertEquals("Fis", MusicNames.above(fis, "de", false)); assertEquals("Fa♯", MusicNames.above(fis, "de", true))
        assertEquals("B", MusicNames.above(b, "de", false)); assertEquals("H", MusicNames.above(h, "de", false))
        assertEquals("B♭", MusicNames.above(b, "en", false)); assertEquals("Ti", MusicNames.above(h, "en", true))
        assertEquals("F♯", MusicNames.above(fis, "fr", false)); assertEquals("Fa♯", MusicNames.above(fis, "fr", true))
        assertEquals("ファ♯", MusicNames.above(fis, "ja", true)); assertEquals("파♯", MusicNames.above(fis, "ko", true))
        assertTrue(MusicNames.usesSyllables("ko") && MusicNames.usesSyllables("it") && !MusicNames.usesSyllables("de"))
    }

    @Test fun `rueckt nach aussen, bis nichts mehr im Weg ist`() {
        val boxes = listOf(floatArrayOf(0f, 40f, 10f, 50f), floatArrayOf(0f, 20f, 10f, 32f), floatArrayOf(50f, 0f, 60f, 100f))
        assertEquals(10f, freeSpot(boxes, 2f, 8f, 9f, 45f, false, 1f), 0.2f)
        assertEquals(51f, freeSpot(boxes, 2f, 8f, 9f, 41f, true, 1f), 0.2f)
        assertEquals(36f, freeSpot(boxes, 20f, 30f, 9f, 45f, false, 1f), 0.01f)
    }

    private fun note(step: String, oct: Int, dur: Int, type: String, chord: Boolean = false, staff: Int = 1, alter: Int = 0) =
        "<note>" + (if (chord) "<chord/>" else "") + "<pitch><step>$step</step>" + (if (alter != 0) "<alter>$alter</alter>" else "") + "<octave>$oct</octave></pitch><duration>$dur</duration><voice>$staff</voice><type>$type</type><staff>$staff</staff></note>"

    private val piano = "<score-partwise><part-list><score-part id=\"P1\"><part-name>Piano</part-name></score-part></part-list><part id=\"P1\"><measure number=\"1\">" +
        "<attributes><divisions>4</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><staves>2</staves><clef number=\"1\"><sign>G</sign><line>2</line></clef><clef number=\"2\"><sign>F</sign><line>4</line></clef></attributes>" +
        "CDEFGABC".mapIndexed { i, c -> note("$c", if (i == 7) 6 else 5, 1, "16th", alter = if (c == 'F') 1 else 0) }.joinToString("") +
        note("C", 5, 8, "half") + note("E", 5, 8, "half", true) + note("G", 5, 8, "half", true) +
        "<backup><duration>16</duration></backup>" + note("C", 3, 16, "whole", staff = 2) + note("G", 3, 16, "whole", true, 2) + "</measure></part></score-partwise>"

    @Test fun `jede Note bekommt ihren Namen, nichts ueberdeckt sich`() {
        val score = MusicXml.parse(piano.byteInputStream())
        fun set(names: Boolean) = Engraver(10f, { it.length * 12f }, nameOf = if (names) ({ MusicNames.above(it, "de", false) }) else null).layout(score, 900f, 20f, 10f)
        val l = set(true); val off = set(false)
        val names = l.ops.filterIsInstance<Op.Label>().filter { it.style == TextStyle.NAME }
        assertEquals(8 + 3 + 2, names.size)
        assertTrue(names.any { it.text == "Fis" })
        assertTrue(off.ops.none { it is Op.Label && it.style == TextStyle.NAME })
        fun box(o: Op.Label) = floatArrayOf(o.x, o.y - o.size * 0.75f, o.x + o.text.length * o.size * 0.55f, o.y)
        for (a in names) for (b in names) if (a !== b) { val p = box(a); val q = box(b); assertTrue("${a.text}/${b.text}", p[2] <= q[0] || q[2] <= p[0] || p[3] <= q[1] || q[3] <= p[1]) }
        // rechte Hand darüber, linke darunter, alles innerhalb des Bilds
        val sys = l.systems[0]
        assertTrue(names.all { it.y < sys.staffTops[0] || it.y > sys.staffTops[1] + 40f })
        assertTrue(names.all { it.y - it.size > 0f && it.y < l.height })
        assertEquals(2, names.count { it.y > sys.staffTops[1] })
        assertEquals("G", names.filter { it.y > sys.staffTops[1] }.minByOrNull { it.y }!!.text)
    }

    /** Ode to Joy, gelesen mit einer Fassung vor 0.1.10: Takt 6 rechts und Takt 12 links haben zwei Einsätze auf demselben Kopf. */
    @Test fun `zwei Einsaetze auf einem Kopf ruecken auseinander`() {
        val t6 = com.nicedevelopments.vomblatt.ui.apart(mapOf((0 to 0) to 791.7f, (0 to 1) to 911.3f, (0 to 2) to 911.3f, (0 to 3) to 971.4f, (1 to 0) to 791.6f, (1 to 2) to 912.2f))
        assertEquals(851.5f, t6.getValue(0 to 1), 1f); assertEquals(911.3f, t6.getValue(0 to 2), 0.1f)
        val t12 = com.nicedevelopments.vomblatt.ui.apart(mapOf((0 to 0) to 1313.3f, (0 to 1) to 1371.1f, (0 to 2) to 1428.5f, (1 to 0) to 1314.8f, (1 to 2) to 1314.8f))
        assertEquals(1314.8f, t12.getValue(1 to 0), 0.1f); assertEquals(1428.5f, t12.getValue(1 to 2), 0.1f)
        val gut = mapOf((0 to 0) to 10f, (0 to 1) to 30f)
        assertEquals(gut, com.nicedevelopments.vomblatt.ui.apart(gut))
    }
}
