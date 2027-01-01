package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.engrave.Layout
import com.nicedevelopments.vomblatt.engrave.Op
import com.nicedevelopments.vomblatt.engrave.SheetEngraver
import com.nicedevelopments.vomblatt.model.ChordSymbol
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.ScoreJson
import com.nicedevelopments.vomblatt.model.WordKind
import com.nicedevelopments.vomblatt.model.WordMark
import com.nicedevelopments.vomblatt.ui.MusicNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Zeilen rücken nach dem gezeichneten Platz zusammen (Gideon, 01.01.2027): nie weiter als vorher, nie ineinander. */
class RowSpaceTest {
    private val sp = 16f
    /** Breite und Umriss der Notenzeichen, wenn sie vorliegen (`C:/Temp/gradletmp/bravura.txt`), sonst grob. */
    private val table = File("C:/Temp/gradletmp/bravura.txt").takeIf { it.exists() }?.readLines()?.associate { l -> l.split(' ').let { it[0].toInt() to FloatArray(5) { k -> it[k + 1].toFloat() * 4 * sp } } }
    private fun width(t: String) = if (table == null) 20f else t.sumOf { (table[it.code]?.get(0) ?: 20f).toDouble() }.toFloat()
    private fun box(t: String): FloatArray {
        if (table == null) return floatArrayOf(0f, -sp * 1.1f, 20f, sp * .5f)
        var x = 0f; var b: FloatArray? = null
        for (c in t) { val g = table[c.code] ?: continue; val q = floatArrayOf(x + g[1], g[2], x + g[3], g[4]); b = b?.let { floatArrayOf(minOf(it[0], q[0]), minOf(it[1], q[1]), maxOf(it[2], q[2]), maxOf(it[3], q[3])) } ?: q; x += g[0] }
        return b ?: FloatArray(4)
    }

    private fun set(s: Score, pack: Boolean, names: Boolean = false, reach: Map<Int, Pair<Float, Float>> = emptyMap()) =
        Engraver(sp, ::width, glyphBox = ::box, nameOf = if (names) ({ MusicNames.above(it, "de", false) }) else null, pack = pack).layout(s, 1000f, marginX = 40f, topPad = 20f, reach = reach)

    private fun top(op: Op) = when (op) {
        is Op.Glyph -> op.y + box(op.text)[1] * op.scale * op.scaleY; is Op.Label -> op.y - op.size * .8f; is Op.Shape -> op.y
        is Op.Line -> minOf(op.y1, op.y2); is Op.Curve -> minOf(op.y1, op.y2) - (if (op.up) sp else 0f); is Op.Poly -> op.pts.filterIndexed { i, _ -> i % 2 == 1 }.min()
    }
    private fun bottom(op: Op) = when (op) {
        is Op.Glyph -> op.y + box(op.text)[3] * op.scale * op.scaleY; is Op.Label -> op.y + op.size * .2f; is Op.Shape -> op.y
        is Op.Line -> maxOf(op.y1, op.y2); is Op.Curve -> maxOf(op.y1, op.y2) + (if (!op.up) sp else 0f); is Op.Poly -> op.pts.filterIndexed { i, _ -> i % 2 == 1 }.max()
    }
    private fun y(op: Op) = when (op) { is Op.Glyph -> op.y; is Op.Label -> op.y; is Op.Shape -> op.y; is Op.Line -> op.y1; is Op.Curve -> op.y1; is Op.Poly -> op.pts[1] }

    /** Prüft beide Fassungen gegeneinander; Ergebnis: eingesparte Höhe und kleinster Abstand zweier Zeilen (Linienabstände). */
    private fun check(name: String, s: Score, names: Boolean): Pair<Float, Float> {
        val a = set(s, false, names); val b = set(s, true, names)
        assertEquals(name, a.ops.size, b.ops.size)
        val staves = s.staves
        fun up(l: Layout, i: Int) = staves.minOf { l.systems[i].staffTops[it] } - l.systems[i].top
        fun down(l: Layout, i: Int) = l.systems[i].bottom - staves.maxOf { l.systems[i].staffTops[it] } - 4 * sp
        for (i in a.systems.indices) {
            assertTrue("$name Zeile $i weiter", up(b, i) <= up(a, i) + .05f && down(b, i) <= down(a, i) + .05f)
            assertTrue("$name Zeile $i zu eng", up(b, i) >= 3.2f * sp - .05f && down(b, i) >= 3.2f * sp - .05f)
            if (i > 0) assertEquals(b.systems[i - 1].bottom, b.systems[i].top, .01f)
            // innerhalb der Zeile bleibt alles, wie es war
            for (st in staves) assertEquals(a.systems[i].staffTops[st] - a.systems[i].staffTops[staves[0]], b.systems[i].staffTops[st] - b.systems[i].staffTops[staves[0]], .05f)
        }
        val shifts = a.systems.indices.map { b.systems[it].staffTops[staves[0]] - a.systems[it].staffTops[staves[0]] }
        val far = FloatArray(a.systems.size) { -Float.MAX_VALUE }; val high = FloatArray(a.systems.size) { Float.MAX_VALUE }
        a.ops.zip(b.ops).forEach { (p, q) ->
            val i = shifts.indices.minByOrNull { abs(y(q) - y(p) - shifts[it]) * 1000 + if (y(q) in b.systems[it].top - sp..b.systems[it].bottom + sp) 0f else abs(y(q) - b.systems[it].staffTops[staves[0]]) / 1000 }!!
            assertEquals("$name ${p::class.simpleName}", shifts[i], y(q) - y(p), .1f)
        }
        // kleinster freier Streifen zwischen Nachbarzeilen, nach der Lage der Zeichen selbst
        for (op in b.ops) { val i = b.systems.indexOfLast { y(op) >= it.top }.coerceAtLeast(0); far[i] = maxOf(far[i], bottom(op)); high[i] = minOf(high[i], top(op)) }
        val free = (1 until far.size).minOfOrNull { high[it] - far[it - 1] } ?: 99f * sp
        for (h in b.heads) assertTrue(h.y > 0f && h.y < b.height)
        return (a.height - b.height) / a.height to free / sp
    }

    private val files = listOf("lyrics/en", "lyrics/de", "voice/lied_foto", "koepfe/god_rest_ye", "koepfe/klavier_amazing_grace", "koepfe/pruefblatt_vorzeichen", "koepfe/chor_zwei_systeme", "cue/cue", "cue/elise",
        "keys/fuer_elise", "notation/artik", "notation/druck", "notation/tempo", "notation/verz", "stufe2")

    @Test fun enger_aber_nie_ineinander() {
        for (f in files) for (names in listOf(false, true)) {
            val (saved, free) = check(f, MusicXml.parse(javaClass.getResourceAsStream("/$f.musicxml")!!), names)
            println("%-30s %s gespart %4.1f %%, kleinster Streifen %.1f sp".format(f, if (names) "Namen" else "     ", saved * 100, free))
        }
    }

    /** Die Klammer „2.“ und ein Formteil stehen, wo ohnehin Luft ist: Diese Zeile rückt heran, die übrigen bleiben, wie sie waren. */
    @Test fun klammer_und_kaestchen_kosten_nur_was_sie_brauchen() {
        val raw = MusicXml.parse(javaClass.getResourceAsStream("/koepfe/klavier_amazing_grace.musicxml")!!).copy(words = emptyList(), chordSymbols = emptyList(), lyrics = emptyList())
        val plain = set(raw, true)
        val m = plain.measures.first { it.system == 1 }.index
        val s = raw.copy(measures = raw.measures.mapIndexed { i, x -> if (i == m) x.copy(volta = 2) else x }, words = listOf(WordMark(m, 0, 0, "B", WordKind.REHEARSAL)))
        val old = set(s, false); val new = set(s, true)
        fun above(l: Layout, i: Int) = (l.systems[i].staffTops[0] - l.systems[i].top) / sp
        println("Zeile mit Klammer und Kästchen: vorher %.1f, jetzt %.1f, ohne beides %.1f".format(above(old, 1), above(new, 1), above(plain, 1)))
        assertTrue(above(new, 1) < above(old, 1) - 1f)
        for (i in plain.systems.indices) if (i != 1) assertEquals(above(old, i), above(new, i), .01f)
        // eine Zeichnung aus dem Foto über dieser Zeile behält ihren Platz
        assertTrue(above(set(s, true, reach = mapOf(m to (6f to 0f))), 1) >= minOf(7.2f, above(old, 1)) - .01f)
    }

    /** Alle vorhandenen Erkennungsergebnisse dieses Rechners (fehlen sie, prüft der Test nichts). */
    @Test fun bestand() {
        val roots = listOf("w74", "px6/out", "alle/out10", "elegy", "gg", "grs", "ode", "ro", "stay", "wp/pmybu2xl6").map { File("C:/Temp/gradletmp/$it") }.filter { it.isDirectory }
        val rows = roots.flatMap { r -> r.listFiles()!!.filter { it.length() > 2000 && (it.extension in setOf("xml", "musicxml") || it.name == "score.json") }.sorted() }.mapNotNull { f ->
            val s = runCatching { if (f.extension == "json") ScoreJson.read(f.readText()) else f.inputStream().use { MusicXml.parse(it) } }.getOrNull() ?: return@mapNotNull null
            if (s.measures.isEmpty() || SheetEngraver.fits(s)) null else Triple(f, check(f.path, s, false), check(f.path + " Namen", s, true))
        }
        if (rows.isEmpty()) return
        println("${rows.size} Stücke; gespart im Mittel %.1f %%, höchstens %.1f %%".format(rows.map { it.second.first * 100 }.average(), rows.maxOf { it.second.first * 100 }))
        rows.sortedBy { minOf(it.second.second, it.third.second) }.take(15).forEach { println("eng: ${it.first.parentFile.name}/${it.first.name} %.1f sp, mit Namen %.1f sp".format(it.second.second, it.third.second)) }
    }
}
