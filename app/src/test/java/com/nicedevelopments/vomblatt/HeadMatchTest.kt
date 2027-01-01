package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.model.HeadMatch
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.SystemGeom
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private class Tone(val measure: Int, val tick: Int, n: com.nicedevelopments.vomblatt.model.Note) { val x = n.imgX; val y = n.imgY; val midi = n.pitch.midi }

/** Echte Erkennungen: jede Melodienote bekommt ihren eigenen Kopf, von links nach rechts. */
class HeadMatchTest {
    private fun JSONArray.floats() = FloatArray(length()) { getDouble(it).toFloat() }

    private class Page(val placed: com.nicedevelopments.vomblatt.model.Score, val heads: FloatArray, val systems: List<SystemGeom>)

    private fun page(name: String): Page {
        val dir = File("src/test/resources/koepfe")
        val o = JSONObject(File(dir, "$name.json").readText())
        val staffs = o.getJSONArray("staffs")
        val systems = (0 until staffs.length()).map { i ->
            val s = staffs.getJSONObject(i); val b = s.getJSONArray("box").floats()
            val lines = s.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getJSONArray(it).floats() } }
            val ys = lines.map { l -> l.filterIndexed { k, _ -> k % 2 == 1 }.average().toFloat() }
            SystemGeom(ys[0], ys[4], if (ys.size >= 10) ys[5] else ys[4], ys.last(), b[0], b[2], (ys[4] - ys[0]) / 4, lines[0], s.optJSONArray("bars")?.floats() ?: FloatArray(0))
        }
        val heads = o.getJSONArray("notes").floats()
        val raw = File(dir, "$name.musicxml").inputStream().use { MusicXml.parse(it, name) }
        val placed = HeadMatch.place(raw, heads, systems)
        return Page(placed, heads, systems)
    }

    private fun check(name: String) {
        val (placed, heads, systems) = page(name).let { Triple(it.placed, it.heads, it.systems) }
        val real = heads.indices.step(2).map { heads[it] to heads[it + 1] }.toSet()
        // Melodie = höchster Ton der rechten Hand je Einsatz
        val notes = placed.measures.flatMapIndexed { mi, m ->
            m.chords.filter { it.staff == 0 && it.notes.isNotEmpty() }.groupBy { it.start }.toSortedMap()
                .map { (t, cs) -> Tone(mi, t, cs.flatMap { it.notes }.maxBy { it.pitch.midi }) }
        }
        val on = notes.count { (it.x!! to it.y!!) in real }
        println("$name: $on von ${notes.size} Melodienoten auf einem Kopf")
        val lost = notes.filter { (it.x!! to it.y!!) !in real }
        for (n in lost) println("  ohne Kopf: Takt ${n.measure} Tick ${n.tick} Ton ${n.midi} bei ${n.x}/${n.y}")
        val free = real - notes.map { it.x!! to it.y!! }.toSet()
        println("  freie Köpfe: ${free.sortedBy { it.second }.take(12)}")
        assertEquals(notes.size, on)
        assertEquals("jeder Kopf nur einmal", notes.size, notes.map { it.x!! to it.y!! }.toSet().size)
        val back = notes.zipWithNext().count { (a, b) -> b.x!! <= a.x!! }
        assertTrue("Zeilensprünge: $back", back < systems.size)
    }

    @Test fun singleLine() = check("god_rest_ye")
    @Test fun piano() = check("klavier_amazing_grace")

    /** Zwei Basstöne sind falsch gelesen und passen zu keinem Kopf: Sie stehen dort, wo die rechte Hand gleichzeitig spielt. */
    @Test fun wrongPitchFollowsOtherHand() {
        val p = page("pruefblatt_vorzeichen")
        p.placed.measures.forEachIndexed { mi, m ->
            fun x(staff: Int) = m.chords.first { it.staff == staff && it.start == 0 }.notes.first().imgX!!
            assertEquals("Takt ${mi + 1}", x(0), x(1), 1.6f * p.systems[0].ls)
        }
    }

    /** Chorsatz auf zwei Systemen ohne geschweifte Klammer: homr führt sie einzeln, der Bass landete auf den Köpfen des Soprans. */
    @Test fun choirWithoutBrace() {
        for (pair in listOf(false, true)) {
            val p = page("chor_zwei_systeme")
            assertEquals(4, p.systems.size)
            val (systems, index) = SystemGeom.paired(p.placed, p.systems)
            assertEquals(2, systems.size); assertEquals(listOf(0, 0, 1, 1), index)
            val placed = if (pair) HeadMatch.place(p.placed, p.heads, systems) else p.placed
            placed.measures.forEachIndexed { mi, m ->
                val g = systems[if (mi < 8) 0 else 1]
                for (c in m.chords) for (n in c.notes) {
                    val mid = (if (c.staff == 0) g.top0 + g.bot0 else g.top1 + g.bot1) / 2
                    assertTrue("Takt ${mi + 1}, System ${c.staff}: ${n.imgY}", kotlin.math.abs(n.imgY!! - mid) < 6 * g.ls)
                }
            }
        }
    }
}
