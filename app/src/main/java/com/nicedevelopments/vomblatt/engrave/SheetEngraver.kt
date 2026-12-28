package com.nicedevelopments.vomblatt.engrave

import android.graphics.RectF
import com.nicedevelopments.vomblatt.model.Chord
import com.nicedevelopments.vomblatt.model.Clef
import com.nicedevelopments.vomblatt.model.Measure
import com.nicedevelopments.vomblatt.model.Note
import com.nicedevelopments.vomblatt.model.NoteType
import com.nicedevelopments.vomblatt.model.Orn
import com.nicedevelopments.vomblatt.model.Place
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.Sheet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * Notensatz für Blätter mit zwei bis fünf Systemen je Zeile, deren Hälse und Balken quer hindurch laufen ([Sheet]): jedes Zeichen dort, wo es
 * gedruckt steht, neu gezeichnet. Die Höhe eines Kopfs folgt aus seinem Ton – so wirkt eine Korrektur sofort.
 */
class SheetEngraver(private val sp: Float, private val measureGlyph: (String) -> Float, private val measureText: (String, Float, TextStyle) -> Float) {
    companion object {
        /** Zeilenkopf (Klammer steht davor): Schlüssel samt Abstand. */
        const val HEAD = 4.3f
        /** So eng dürfen die Takte höchstens zusammenrücken. */
        const val TIGHT = 0.84f

        fun fits(score: Score) = score.measures.isNotEmpty() && score.measures.all { it.sheet != null }

        /** Linienabstand, bei dem auch der breiteste Takt in die Breite passt. */
        fun size(score: Score, width: Float, sp: Float): Float {
            val widest = score.measures.maxOf { it.sheet!!.width }
            return min(sp, width / (widest * TIGHT + HEAD + 3.6f))
        }
    }

    private val headW = measureGlyph(G.HEAD_BLACK)
    private val ops = ArrayList<Op>()
    private val drawn = HashSet<Op>()

    private fun add(op: Op) { if (drawn.add(op)) ops.add(op) }
    private fun poly(vararg p: Float, id: Long = -1) { ops.add(Op.Poly(p, id)) }
    /** Balken von a nach b, [y]: Mitte, [n] übereinander. */
    private fun beam(xa: Float, ya: Float, xb: Float, yb: Float, n: Int, id: Long = -1) {
        val h = sp * 0.25f
        for (k in 0 until max(1, n)) { val d = (k - (n - 1) / 2f) * sp * 0.75f; poly(xa, ya + d - h, xb, yb + d - h, xb, yb + d + h, xa, ya + d + h, id = id) }
    }

    fun layout(score: Score, width: Float, marginX: Float, topPad: Float): Layout {
        val heads = ArrayList<HeadHit>(); val boxes = ArrayList<MeasureBox>(); val systems = ArrayList<SystemBox>()
        val slots = HashMap<Int, List<Pair<Int, Float>>>()
        val x0 = marginX + sp * 0.9f
        val room = width - sp * 0.8f - x0 - sp * HEAD
        // Zeilen: gedruckte Nachbarn, solange sie nebeneinander passen
        val lines = ArrayList<MutableList<Int>>()
        for ((i, m) in score.measures.withIndex()) {
            val s = m.sheet!!; val last = lines.lastOrNull(); val before = last?.let { score.measures[it.last()].sheet!! }
            if (before != null && before.row == s.row && before.staves == s.staves && last.sumOf { score.measures[it].sheet!!.width.toDouble() } + s.width <= room / sp / TIGHT) last.add(i)
            else lines.add(mutableListOf(i))
        }
        // Gabeln laufen über Taktstriche: ihre Lage in der gedruckten Zeile
        val from = FloatArray(score.measures.size)
        for (i in 1 until from.size) if (score.measures[i].sheet!!.row == score.measures[i - 1].sheet!!.row) from[i] = from[i - 1] + score.measures[i - 1].sheet!!.width
        val wedges = score.measures.flatMapIndexed { i, m -> m.sheet!!.marks.filter { it.kind == "ga" }.map { Triple(m.sheet.row, from[i], it.v) } }
        var y = topPad
        for ((li, line) in lines.withIndex()) {
            val first = score.measures[line.first()]; val staves = first.sheet!!.staves
            // Ausdehnung über und unter den Systemen
            var lo = staves.first().y - 2.6f; var hi = staves.last().y + 6.0f
            fun seen(v: Float, r: Float) { lo = min(lo, v - r); hi = max(hi, v + r) }
            for (mi in line) {
                val m = score.measures[mi]; val s = m.sheet!!
                for (c in m.chords) {
                    val top = s.staves.firstOrNull { it.staff == c.staff }?.y ?: continue
                    c.notes.forEach { seen(top + (8 - pos(c, it, m)) / 2f, 0.8f) }
                    c.place?.stem?.let { seen(it[2], 0.4f) }
                }
                for (k in s.marks) when (k.kind) { "ar" -> { seen(k.v[1], 0.6f); seen(k.v[2], 0.6f) }; "bk", "bo" -> { seen(k.v[1], 0.4f); seen(k.v[3], 0.4f) }; "8" -> seen(k.v[1], 1.2f); "zg" -> seen(k.v[1], k.v[3] / 2); "ga" -> { seen(k.v[1], 0.9f); seen(k.v[3], 0.9f) }; else -> seen(k.v[1], 1.3f) }
            }
            val oy = y + (0.8f - lo) * sp                       // Höhe der obersten Linie dieser Zeile
            val end = oy + (hi + 1.6f) * sp
            fun Y(v: Float) = oy + v * sp
            val tops = FloatArray(Sheet.COUNT) { Y(staves.last().y) }
            for (s in staves) tops[s.staff] = Y(s.y)
            val sum = line.sumOf { score.measures[it].sheet!!.width.toDouble() }.toFloat() * sp
            val f = (room / sum).coerceIn(TIGHT * 0.98f, 1.25f)
            val x1 = x0 + sp * HEAD + sum * f
            for (s in staves) for (l in 0..4) ops.add(Op.Line(x0, Y(s.y + l), x1, Y(s.y + l), sp * 0.11f))
            val a = Y(staves.first().y); val b = Y(staves.last().y + 4)
            ops.add(Op.Line(x0, a, x0, b, sp * 0.16f))
            for ((i, j) in first.sheet.braces.ifEmpty { if (staves.size > 1) listOf(0 to staves.size - 1) else emptyList() }) {
                val p = Y(staves.getOrNull(i)?.y ?: continue); val q = Y((staves.getOrNull(j)?.y ?: continue) + 4)
                val k = (q - p) / (4 * sp); val kx = min(k, 3.2f)
                ops.add(Op.Glyph(G.BRACE, x0 - sp * 0.3f - measureGlyph(G.BRACE) * kx, q, kx, scaleY = k / kx))
            }
            score.numbers.getOrElse(line.first()) { line.first() + 1 }.takeIf { it > 0 }?.let { ops.add(Op.Label("$it", x0, min(a - sp * 1.6f, a), sp * 1.25f)) }
            for (s in staves) clef(first.clefs[s.staff], x0 + sp * 0.7f, Y(s.y), 1f)
            var x = x0 + sp * HEAD
            for ((k, mi) in line.withIndex()) {
                val m = score.measures[mi]; val w = m.sheet!!.width * sp * f
                val mx = x
                slots[mi] = measure(m, mi, heads, { mx + it * sp * f }, ::Y, w)
                val r = x + w
                if (mi == score.measures.size - 1 && m.finalBar) { ops.add(Op.Line(r - sp * 0.85f, a, r - sp * 0.85f, b, sp * 0.16f)); ops.add(Op.Line(r - sp * 0.25f, a, r - sp * 0.25f, b, sp * 0.5f)) }
                else ops.add(Op.Line(r, a, r, b, sp * 0.16f))
                boxes.add(MeasureBox(mi, li, RectF(if (k == 0) x0 else x, y, r, end), slots[mi]!!.first().second, r))
                x = r
            }
            for ((row, off, v) in wedges) if (row == first.sheet.row) {
                val s0 = from[line.first()]; val s1 = s0 + sum / sp
                val a0 = off + v[0]; val a1 = off + v[2]; val p = max(a0, s0); val q = min(a1, s1)
                if (q - p < 0.8f) continue
                fun at(t: Float, i: Int, j: Int) = v[i] + (v[j] - v[i]) * (t - a0) / (a1 - a0)
                wedge(x0 + sp * HEAD + (p - s0) * sp * f, Y(at(p, 1, 3)), x0 + sp * HEAD + (q - s0) * sp * f, Y(at(q, 1, 3)), at(p, 4, 5) * sp, at(q, 4, 5) * sp)
            }
            systems.add(SystemBox(y, end, tops, x0, x1, rows = staves.map { it.staff }))
            y = end
        }
        ties(score, heads, systems, boxes)
        return Layout(width, y + topPad, ops, heads, boxes, systems, slots, sp)
    }

    private fun pos(c: Chord, n: Note, m: Measure) = n.pitch.diatonic - 7 * c.ottava - m.clefAt(c.staff, c.start).bottom

    private fun clef(c: Clef, x: Float, top: Float, k: Float) =
        ops.add(Op.Glyph(if (c == Clef.BASS) G.F_CLEF else G.G_CLEF, x, top + (8 - (c.line * 2 - 2)) * sp / 2f, k))

    /** Ein Takt; liefert Zeit → linke Kante der Notenspalte. */
    private fun measure(m: Measure, mi: Int, heads: MutableList<HeadHit>, X: (Float) -> Float, Y: (Float) -> Float, w: Float): List<Pair<Int, Float>> {
        val s = m.sheet!!
        val tops = s.staves.associate { it.staff to Y(it.y) }
        // Spalten: gedruckte Lage; neu eingefügte Töne dazwischen nach der Zeit
        val known = m.chords.filter { it.place != null }.groupBy { it.start }.mapValues { (_, cs) -> cs.map { c -> X(c.place!!.x) - if (c.isRest) 0f else headW / 2 }.min() }.toSortedMap()
        fun column(t: Int): Float {
            known[t]?.let { return it }
            val p = known.entries.lastOrNull { it.key < t }; val q = known.entries.firstOrNull { it.key > t }
            val ta = p?.key ?: 0; val xa = p?.value ?: X(0.6f); val tb = q?.key ?: m.length; val xb = q?.value ?: (X(0f) + w - sp)
            return xa + (xb - xa) * (t - ta) / max(1, tb - ta)
        }
        for (c in s.clefs) tops[c.staff]?.let { clef(c.clef, X(c.x) - measureGlyph(if (c.clef == Clef.BASS) G.F_CLEF else G.G_CLEF) * 0.4f, it, 0.8f) }
        for (k in s.marks) mark(k, X, Y)
        val shown = accidentals(m)
        val done = HashSet<List<Float>>()
        for (c in m.chords.sortedBy { it.start }) {
            val top = tops[c.staff] ?: continue
            val p = c.place
            if (c.isRest) {
                val x = p?.let { X(it.x) } ?: column(c.start)
                rest(c, x, p?.rest?.let(Y) ?: (top + 2 * sp), heads, mi, top); continue
            }
            val ys = c.notes.map { top + (8 - pos(c, it, m)) * sp / 2f }
            val stem = p?.stem
            val up = stem?.let { it[2] < it[1] } ?: (ys.average() > top + 2 * sp)
            val hx = stem?.let { X(it[0]) } ?: (column(c.start) + if (up) headW - sp * 0.06f else sp * 0.06f)
            val lefts = c.notes.mapIndexed { i, n ->
                val side = if (stem != null && n.at != null) sign(stem[0] - n.at) else if (up) 1f else -1f
                if (c.type.stemless) column(c.start) else if (side >= 0) hx - headW + sp * 0.06f else hx - sp * 0.06f
            }
            notes(c, ys, lefts, top, heads, mi, 1f, shown)
            if (!c.type.stemless) {
                val far = stem?.let { if (up) max(ys.max(), Y(it[1])) else min(ys.min(), Y(it[1])) }?.takeIf { abs(it - (if (up) ys.max() else ys.min())) > sp * 0.6f } ?: if (up) ys.max() else ys.min()
                val near = stem?.let { Y(it[2]) } ?: if (up) ys.min() - 3.5f * sp else ys.max() + 3.5f * sp
                add(Op.Line(hx, far, hx, near, sp * 0.13f))
                val same = p == null || p.type == c.type
                if (p != null && same) {
                    if (stem != null && done.add(stem)) {
                        for (b in p.stubs) beam(hx, Y(b[1]), hx + b[0] * b[2] * sp, Y(b[1]), b[3].toInt(), c.id)
                        if (p.stubs.isEmpty()) flag(p.flags, up, hx, near, c.id)
                        if (Orn.TREMOLO in c.orn) tremolo(c, hx, if (up) ys.min() else ys.max(), near)
                    }
                } else flag(c.type.beams, up, hx, near, c.id)
            }
            val right = lefts.max() + headW
            if (c.dots > 0) for (v in ys.map { yy -> if (abs(((yy - top) / sp).let { it - Math.round(it) }) < 0.1f) yy - sp / 2 else yy }.distinct())
                for (d in 0 until c.dots) add(Op.Glyph(G.DOT, right + sp * (0.35f + 0.55f * d), v, chordId = c.id))
            if (c.accent) ops.add(Op.Glyph(G.ACCENT_ABOVE, lefts.min(), ys.min() - sp * 1.1f, chordId = c.id))
            if (c.staccato) ops.add(Op.Glyph(G.STACCATO_ABOVE, lefts.min() + headW / 2 - sp * 0.17f, (if (up) ys.max() + sp * 1.0f else ys.min() - sp * 0.9f), chordId = c.id))
            for (g in c.graces) grace(g, c, m, tops, X, Y)
        }
        val times = (known.keys + m.chords.map { it.start }).toSortedSet().ifEmpty { sortedSetOf(0) }
        val out = ArrayList<Pair<Int, Float>>()
        for (t in times) { val v = column(t); out.add(t to max(v, (out.lastOrNull()?.second ?: -1e9f) + 0.5f)) }
        out.add(m.length to max(X(0f) + w, out.last().second + 1f))
        return out
    }

    /** Vorzeichen: was gedruckt steht, dazu was nach einer Korrektur nötig ist (gilt im Takt auf derselben Stufe weiter). */
    private fun accidentals(m: Measure): Set<Pair<Long, Int>> {
        val out = HashSet<Pair<Long, Int>>()
        for (st in m.chords.map { it.staff }.distinct()) {
            val now = HashMap<Int, Int>()
            for (c in m.chords.filter { it.staff == st && !it.isRest }.sortedWith(compareBy({ it.place?.x ?: 0f }, { it.start }))) c.notes.forEachIndexed { i, n ->
                val d = n.pitch.diatonic - 7 * c.ottava
                if (n.printed || !n.tieStop && n.pitch.alter != (now[d] ?: 0)) { out.add(c.id to i); now[d] = n.pitch.alter }
            }
        }
        return out
    }

    private fun notes(c: Chord, ys: List<Float>, lefts: List<Float>, top: Float, heads: MutableList<HeadHit>, mi: Int, k: Float, shown: Set<Pair<Long, Int>>) {
        val g = when { c.type == NoteType.BREVE -> G.HEAD_BREVE; c.type == NoteType.WHOLE -> G.HEAD_WHOLE; c.type == NoteType.HALF -> G.HEAD_HALF; else -> G.HEAD_BLACK }
        val w = measureGlyph(g) * k
        c.notes.forEachIndexed { i, n ->
            ledgers(lefts[i], w, ys[i], top, c.id)
            ops.add(Op.Glyph(g, lefts[i], ys[i], k, c.id))
            heads.add(HeadHit(c.id, i, mi, RectF(lefts[i] - sp * 0.4f, ys[i] - sp * 0.8f, lefts[i] + w + sp * 0.4f, ys[i] + sp * 0.8f), lefts[i], ys[i]))
        }
        // Vorzeichen links vom Akkord; zu nahe übereinander rücken sie in eine zweite Spalte
        val cols = ArrayList<MutableList<Float>>()
        for (i in c.notes.indices.filter { (c.id to it) in shown }.sortedBy { ys[it] }) {
            val a = G.accidental(c.notes[i].pitch.alter)
            var q = cols.indexOfFirst { col -> col.all { abs(it - ys[i]) > sp * 2.4f } }
            if (q < 0) { cols.add(mutableListOf()); q = cols.size - 1 }
            cols[q].add(ys[i])
            ops.add(Op.Glyph(a, lefts.min() - sp * (0.22f + 1.05f * q) - measureGlyph(a), ys[i], chordId = c.id))
        }
    }

    private fun ledgers(x: Float, w: Float, y: Float, top: Float, id: Long) {
        val p = Math.round(8 - (y - top) / (sp / 2))
        fun line(q: Int) = add(Op.Line(x - sp * 0.35f, top + (8 - q) * sp / 2f, x + w + sp * 0.35f, top + (8 - q) * sp / 2f, sp * 0.14f, id))
        var q = -2; while (q >= p) { line(q); q -= 2 }
        q = 10; while (q <= p) { line(q); q += 2 }
    }

    private fun flag(n: Int, up: Boolean, x: Float, y: Float, id: Long, k: Float = 1f) {
        val g = when (n) {
            0 -> return
            1 -> if (up) G.FLAG_8_UP else G.FLAG_8_DOWN
            2 -> if (up) G.FLAG_16_UP else G.FLAG_16_DOWN
            3 -> if (up) G.FLAG_32_UP else G.FLAG_32_DOWN
            else -> if (up) G.FLAG_64_UP else G.FLAG_64_DOWN
        }
        ops.add(Op.Glyph(g, x - sp * 0.06f, y, k, id))
    }

    private fun tremolo(c: Chord, x: Float, head: Float, end: Float) {
        val beams = (c.place?.stubs?.sumOf { it[3].toInt() } ?: 0)
        val mid = head + (end - head) * if (c.type.beams > 0 || beams > 0) 0.42f else 0.5f
        for (n in 0 until c.strokes) {
            val v = mid + (n - (c.strokes - 1) / 2f) * sp * 0.7f
            poly(x - sp * 0.6f, v + sp * 0.12f, x + sp * 0.6f, v - sp * 0.38f, x + sp * 0.6f, v + sp * 0.02f, x - sp * 0.6f, v + sp * 0.52f, id = c.id)
        }
    }

    private fun rest(c: Chord, x: Float, y: Float, heads: MutableList<HeadHit>, mi: Int, top: Float) {
        val (g, d) = when (c.type) {
            NoteType.WHOLE, NoteType.BREVE -> G.REST_WHOLE to -0.25f
            NoteType.HALF -> G.REST_HALF to 0.25f
            NoteType.QUARTER -> G.REST_QUARTER to 0f
            NoteType.EIGHTH -> G.REST_8 to 0.15f
            NoteType.SIXTEENTH -> G.REST_16 to -0.35f
            NoteType.THIRTY_SECOND -> G.REST_32 to 0.15f
            else -> G.REST_64 to -0.35f
        }
        ops.add(Op.Glyph(g, x, y + d * sp, chordId = c.id))
        // Ganze und halbe Pausen außerhalb des Systems hängen an einer eigenen Linie
        if (c.type.stemless || c.type == NoteType.HALF) { val v = y + d * sp; if (v < top - sp * 0.4f || v > top + 4.4f * sp) ops.add(Op.Line(x - sp * 0.4f, v, x + measureGlyph(g) + sp * 0.4f, v, sp * 0.13f, c.id)) }
        val w = measureGlyph(g)
        for (n in 0 until c.dots) ops.add(Op.Glyph(G.DOT, x + w + sp * (0.35f + 0.55f * n), y - sp * 0.35f, chordId = c.id))
        heads.add(HeadHit(c.id, -1, mi, RectF(x - sp * 0.4f, y - 1.6f * sp, x + w + sp * 0.4f, y + 1.6f * sp), x, y))
    }

    private fun grace(g: com.nicedevelopments.vomblatt.model.Grace, c: Chord, m: Measure, tops: Map<Int, Float>, X: (Float) -> Float, Y: (Float) -> Float) {
        val p: Place = g.place ?: return
        val k = 0.66f; val w = headW * k
        val stem = p.stem
        val hx = stem?.let { X(it[0]) } ?: (X(p.x) + w / 2)
        val ys = g.notes.mapIndexed { i, n ->
            val st = g.staves.getOrElse(i) { c.staff }; val top = tops[st] ?: return
            val y = top + (8 - (n.diatonic - m.clefAt(st, c.start).bottom)) * sp / 2f
            val at = g.heads.getOrNull(i)?.at ?: p.x
            val left = if (stem == null || at <= stem[0]) hx - w + sp * 0.04f else hx - sp * 0.04f
            ledgers(left, w, y, top, c.id)
            ops.add(Op.Glyph(G.HEAD_BLACK, left, y, k, c.id))
            if (g.heads.getOrNull(i)?.printed == true) G.accidental(n.alter).let { a -> ops.add(Op.Glyph(a, left - sp * 0.15f - measureGlyph(a) * k, y, k, c.id)) }
            y
        }
        val up = stem?.let { it[2] < it[1] } ?: true
        val end = stem?.let { Y(it[2]) } ?: (ys.min() - 2.6f * sp)
        ops.add(Op.Line(hx, if (up) ys.max() else ys.min(), hx, end, sp * 0.1f, c.id))
        flag(1, up, hx, end, c.id, k)
        if (g.slash) (if (up) 1f else -1f).let { d -> ops.add(Op.Line(hx - sp * 0.6f, end + d * sp * 1.55f, hx + sp * 0.85f, end + d * sp * 0.55f, sp * 0.1f, c.id)) }
    }

    /** Gabel; ohne Öffnung eine gestrichelte Linie. */
    private fun wedge(xa: Float, ya: Float, xb: Float, yb: Float, ga: Float, gb: Float) {
        val w = sp * 0.16f
        if (ga <= 0f && gb <= 0f) {
            val n = max(1, Math.round((xb - xa) / (sp * 1.6f))); val d = (xb - xa) / n
            for (i in 0 until n) ops.add(Op.Line(xa + i * d, ya + (yb - ya) * i / n, xa + (i + 0.55f) * d, ya + (yb - ya) * (i + 0.55f) / n, w))
        } else for (r in intArrayOf(-1, 1)) ops.add(Op.Line(xa, ya + r * ga / 2, xb, yb + r * gb / 2, w))
    }

    private fun mark(k: Sheet.Mark, X: (Float) -> Float, Y: (Float) -> Float) {
        val v = k.v
        when (k.kind) {
            "bk" -> beam(X(v[0]) - sp * 0.06f, Y(v[1]), X(v[2]) + sp * 0.06f, Y(v[3]), v[4].toInt())
            "dy" -> {
                val g = G.dynamic(k.text); val w = measureGlyph(g) * 0.95f; val x = X(v[0]) - w / 2; val y = Y(v[1]) + sp * 0.45f
                ops.add(Op.Glyph(g, x, y, 0.95f))
                if (v.getOrElse(2) { 0f } > 0f) {
                    ops.add(Op.Glyph(G.PAREN_LEFT, x - sp * 0.7f, y - sp * 0.45f)); ops.add(Op.Glyph(G.PAREN_RIGHT, x + w + sp * 0.25f, y - sp * 0.45f))
                }
            }
            "ar" -> {
                val x = X(v[0]); var y = Y(v[2]); val top = Y(v[1]); val dir = v[3]
                if (dir < 0) { poly(x - sp * 0.42f, y - sp * 0.85f, x + sp * 0.42f, y - sp * 0.85f, x, y); y -= sp * 0.75f }
                val stop = if (dir > 0) { poly(x - sp * 0.42f, top + sp * 0.85f, x + sp * 0.42f, top + sp * 0.85f, x, top); top + sp * 0.75f } else top
                // weiche Welle aus kurzen Bögen
                val n = max(2, Math.round((y - stop) / (sp * 0.5f))); val h = (y - stop) / n; var side = 1f; val parts = 5
                for (i in 0 until n) {
                    for (q in 0 until parts) {
                        fun px(t: Float) = x + side * sp * 0.24f * kotlin.math.sin(Math.PI * t).toFloat()
                        ops.add(Op.Line(px(q / parts.toFloat()), y - h * q / parts, px((q + 1f) / parts), y - h * (q + 1f) / parts, sp * 0.16f))
                    }
                    side = -side; y -= h
                }
            }
            "8" -> {
                val x = X(v[0]); val y = Y(v[1]); val size = 0.62f; val w = measureGlyph(G.timeDigit(8)) * size
                ops.add(Op.Glyph(G.timeDigit(8), x - w / 2, y, size))
                fun side(end: Float, art: String, d: Float) {
                    val a = x + d * (w / 2 + sp * 0.2f); val b = X(end)
                    if ((b - a) * d < sp * 0.3f) return
                    ops.add(Op.Line(a, y, b, y, sp * 0.11f))
                    if (art == "ecke") { val h = if (v.getOrElse(4) { 1f } >= 0) 1f else -1f; ops.add(Op.Line(b, y, b, y + h * sp * 1.1f, sp * 0.11f)) }
                    if (art == "pfeil") poly(b, y, b - d * sp * 0.75f, y - sp * 0.32f, b - d * sp * 0.75f, y + sp * 0.32f)
                }
                side(v[2], k.text, -1f); side(v[3], k.text2, 1f)
            }
            "zg" -> {
                val x = X(v[0]); val y = Y(v[1])
                val parts = k.text.split('|').map { p -> p.split(' ').let { t -> FloatArray(t.size) { i -> (if (i % 2 == 0) x else y) + (t[i].toFloatOrNull() ?: 0f) / 40f * sp } } }.filter { it.size >= 6 }
                if (parts.isNotEmpty()) ops.add(Op.Shape(parts, y))
            }
            "sg" -> {       // gedeutetes Zeichen: Mitte dort, wo es gedruckt steht
                val g = if (k.text == "ped") G.PED else G.FERMATA_ABOVE
                ops.add(Op.Glyph(g, X(v[0]) - measureGlyph(g) / 2, Y(v[1]) + sp * (if (k.text == "ped") 1f else 0.8f)))
            }
            "bo" -> ops.add(Op.Curve(X(v[0]), Y(v[1]), X(v[2]), Y(v[3]), v[4] > 0, sp * 0.18f))
            "tx" -> ops.add(Op.Label(k.text, X(v[0]), Y(v[1]), sp * 1.5f, style = TextStyle.EXPR))
        }
    }

    /** Haltebögen ohne gedruckten Bogen: über eine Zeile hinaus oder nach einer Korrektur entstanden. */
    private fun ties(score: Score, heads: List<HeadHit>, systems: List<SystemBox>, boxes: List<MeasureBox>) {
        val at = heads.associateBy { it.chordId to it.noteIndex }
        val box = boxes.associateBy { it.index }
        val open = HashMap<Pair<Int, Int>, Pair<HeadHit, Int>>()
        val printed = ops.filterIsInstance<Op.Curve>()
        fun starts(h: HeadHit) = printed.any { it.x1 - h.x in -sp * 0.5f..sp * 3.2f && abs(it.y1 - h.y) < sp * 2.2f }
        fun ends(h: HeadHit) = printed.any { h.x - it.x2 in -sp * 1f..sp * 2.6f && abs(it.y2 - h.y) < sp * 2.2f }
        for ((mi, m) in score.measures.withIndex()) for (c in m.chords.filter { !it.isRest }.sortedBy { it.start }) c.notes.forEachIndexed { i, n ->
            val h = at[c.id to i] ?: return@forEachIndexed
            val key = c.staff % 2 to n.pitch.midi
            if (n.tieStop) open.remove(key)?.let { (from, sys) ->
                val here = box[mi]!!.system
                val up = c.place?.stem?.let { it[2] > it[1] } ?: true; val d = if (up) -sp * 0.6f else sp * 0.6f
                if (here == sys) { if (!starts(from) || !ends(h)) ops.add(Op.Curve(from.x + headW + sp * 0.1f, from.y + d, h.x - sp * 0.1f, h.y + d, up, sp * 0.18f, c.id)) }
                else {
                    if (!starts(from)) ops.add(Op.Curve(from.x + headW + sp * 0.1f, from.y + d, max(systems[sys].x1, from.x + headW + sp * 1.5f), from.y + d, up, sp * 0.18f, from.chordId))
                    if (!ends(h)) ops.add(Op.Curve(h.x - sp * 2.6f, h.y + d, h.x - sp * 0.1f, h.y + d, up, sp * 0.18f, c.id))
                }
            }
            if (n.tieStart) open[key] = h to box[mi]!!.system
        }
    }
}
