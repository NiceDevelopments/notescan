package com.nicedevelopments.vomblatt.ui

import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.SystemGeom
import kotlin.math.abs

/** Zeitbalken im Foto (Fotokoordinaten). */
class PhotoCursor(val x: Float, val top: Float, val bottom: Float)

/**
 * Bahn des Zeitbalkens im Foto (Gideon 24.12.: „in linearem Tempo, nicht hüpfen oder vor Taktbalken stehenbleiben“).
 * Gedruckte Abstände entsprechen nie genau der Zeit; von Note zu Note gerechnet wechselt der Balken deshalb ständig das
 * Tempo. Hier gilt je Notenzeile eine einzige Bahn: ein straff gespannter Faden durch alle Noten, der jeden Notenkopf nur
 * auf [SLACK] Linienabstände genau treffen muss. So bleibt die Geschwindigkeit über lange Strecken gleich, die übrigen
 * Wechsel sind weich, und Taktstriche spielen keine Rolle.
 */
class PhotoPath(private val score: Score, systems: List<SystemGeom>, width: Int) {
    private class Row(val top: Float, val bottom: Float, val t: FloatArray, val x: FloatArray) {
        /** Zeit → Ort, auf den geraden Stücken des Fadens. */
        fun straight(at: Float): Float {
            if (at <= t[0]) return x[0]
            for (i in 1 until t.size) if (at <= t[i]) return x[i - 1] + (x[i] - x[i - 1]) * (at - t[i - 1]) / (t[i] - t[i - 1])
            return x.last()
        }

        /** Gemittelt über ein kurzes Zeitfenster: Knicke im Faden werden zu sanften Übergängen. */
        fun smooth(at: Float): Float {
            val w = minOf(SOFT, at - t[0], t.last() - at)
            if (w <= 0f) return straight(at)
            var sum = 0f
            for (k in 0 until STEPS) sum += straight(at + w * ((2 * k + 1f) / STEPS - 1f))
            return sum / STEPS
        }
    }

    private class Place(val row: Int, val before: Int)
    private val places = HashMap<Int, Place>()
    private val rows = ArrayList<Row>()

    init {
        val anchors = score.measures.map { m ->
            m.chords.filter { c -> c.notes.any { it.imgX != null && it.imgY != null } }.groupBy { it.start }.map { (t, cs) ->
                val ns = cs.flatMap { it.notes }.filter { it.imgX != null && it.imgY != null }
                Triple(t, ns.map { it.imgX!! }.average().toFloat(), ns.map { it.imgY!! }.average().toFloat())
            }.sortedBy { it.first }
        }
        // Takte auf die Zeilen des Fotos verteilen; Takte ohne Noten stehen in der Zeile ihres Vorgängers
        val lines = ArrayList<Pair<SystemGeom?, MutableList<Int>>>()
        var lastX = Float.MAX_VALUE; var waiting = mutableListOf<Int>()
        if (width > 0) for ((mi, a) in anchors.withIndex()) {
            if (a.isEmpty()) { (lines.lastOrNull()?.second ?: waiting).add(mi); continue }
            val y = a.map { it.third }.average().toFloat()
            val g = systems.minByOrNull { if (y in it.top0..it.bot1) 0f else minOf(abs(y - it.top0), abs(y - it.bot1)) }
            val fresh = lines.isEmpty() || (if (g != null) g !== lines.last().first else a.first().second < lastX)
            if (fresh) { lines.add(g to waiting); waiting = mutableListOf() }
            lines.last().second.add(mi); lastX = a.last().second
        }
        for ((g, ms) in lines) {
            val ls = g?.ls ?: (width * 0.008f)
            val pts = ArrayList<Pair<Float, Float>>()
            var total = 0
            for (mi in ms) {
                places[mi] = Place(rows.size, total)
                for ((t, x, _) in anchors[mi]) pts.add((total + t).toFloat() to x)
                total += score.measures[mi].length
            }
            val ys = ms.flatMap { anchors[it] }.map { it.third }
            val good = rising(pts, ls * 0.3f)
            val right = maxOf(g?.right?.takeIf { it < width * 2f } ?: 0f, good.last().second + 1.5f * ls)
            val (t, x) = thread(good, total.toFloat(), (g?.left ?: 0f) + 5 * ls, right, ls)
            // schräg fotografierte Zeile: der Balken deckt sie an jeder Stelle ab
            val tilt = g?.topLine?.filterIndexed { i, _ -> i % 2 == 1 }?.map { it - g.top0 }.orEmpty()
            rows.add(Row(
                (g?.top0 ?: (ys.min() - 3 * ls)) + (tilt.minOrNull() ?: 0f) - 1.2f * ls,
                (g?.bot1 ?: (ys.max() + 3 * ls)) + (tilt.maxOrNull() ?: 0f) + 1.2f * ls, t, x,
            ))
        }
    }

    /** [tick]: notierte Stelle im Takt, mit Bruchteil. Null, wenn das Foto dafür keine Lage kennt. */
    fun at(measure: Int, tick: Float): PhotoCursor? {
        val p = places[measure] ?: return null
        val r = rows[p.row]
        return PhotoCursor(r.smooth(p.before + tick), r.top, r.bottom)
    }

    companion object {
        /** So weit darf der Balken im Augenblick des Anschlags neben der Mitte des Notenkopfs stehen (ein Kopf ist ~1,2 breit). */
        const val SLACK = 1.0f
        private const val SOFT = 14f
        private const val STEPS = 14

        /** Längste Folge, die nach rechts läuft: Einzelne falsch gemessene Köpfe lassen den Balken nie zurückspringen. */
        private fun rising(pts: List<Pair<Float, Float>>, gap: Float): List<Pair<Float, Float>> {
            val len = IntArray(pts.size) { 1 }; val prev = IntArray(pts.size) { -1 }
            for (i in pts.indices) for (j in 0 until i)
                if (pts[j].second + gap <= pts[i].second && pts[j].first < pts[i].first && len[j] + 1 > len[i]) { len[i] = len[j] + 1; prev[i] = j }
            var i = len.indices.maxByOrNull { len[it] } ?: return pts
            val out = ArrayList<Pair<Float, Float>>()
            while (i >= 0) { out.add(pts[i]); i = prev[i] }
            return out.reversed()
        }

        /** Straffer Faden vom Zeilenanfang bis zum Zeilenende durch die Tore der Noten. */
        private fun thread(pts: List<Pair<Float, Float>>, end: Float, left: Float, right: Float, ls: Float): Pair<FloatArray, FloatArray> {
            class Gate(val t: Float, val lo: Float, val hi: Float)
            val gates = ArrayList<Gate>()
            val first = pts.first()
            val pace = if (pts.size > 1) (pts.last().second - first.second) / (pts.last().first - first.first) else 0f
            var t0 = 0f
            // Zeile beginnt mit einer Pause: im üblichen Tempo auf die erste Note zulaufen statt auf ihr zu warten
            var x0 = if (first.first <= 0f) first.second else maxOf(minOf(left, first.second - ls), first.second - pace * first.first)
            for ((t, x) in pts) if (t > 0f) gates.add(Gate(t, x - SLACK * ls, x + SLACK * ls))
            if (end > (gates.lastOrNull()?.t ?: 0f)) gates.add(Gate(end, minOf(pts.last().second + 1.2f * ls, right), right))
            val ts = arrayListOf(t0); val xs = arrayListOf(x0)
            var from = 0
            while (from < gates.size) {
                var lo = 0f; var hi = Float.MAX_VALUE; var iLo = -1; var iHi = -1; var turn = -1; var turnX = 0f
                for (j in from until gates.size) {
                    val g = gates[j]; val dt = g.t - t0
                    val a = (g.lo - x0) / dt; val b = (g.hi - x0) / dt
                    if (a > hi) { turn = iHi; turnX = gates[iHi].hi; break }
                    if (b < lo) { turn = iLo; turnX = if (iLo >= 0) gates[iLo].lo else x0; break }
                    if (a >= lo) { lo = a; iLo = j }
                    if (b <= hi) { hi = b; iHi = j }
                }
                if (turn < 0) { // letztes Stück: im mittleren noch möglichen Tempo bis zum Ende
                    val dt = gates.last().t - t0
                    t0 = gates.last().t; x0 += dt * (if (hi == Float.MAX_VALUE) lo else (lo + hi) / 2)
                    from = gates.size
                } else { t0 = gates[turn].t; x0 = turnX; from = turn + 1 }
                ts.add(t0); xs.add(x0)
            }
            return ts.toFloatArray() to xs.toFloatArray()
        }
    }
}
