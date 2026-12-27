package com.nicedevelopments.vomblatt.ui

import com.nicedevelopments.vomblatt.engrave.Layout

/**
 * Bahn Zeit → Ort für eine Notenzeile: ein straff gespannter Faden, der jeden Notenkopf nur ungefähr treffen muss. Gerechnet wird über
 * die ganze Zeile, nie Takt für Takt – so gibt es am Taktstrich weder Halt noch Sprung (Gideon 27.12.: „durchgehend flüssig, so wie
 * die Zeit um mich herum“).
 */
class TimePath(private val t: FloatArray, private val x: FloatArray) {
    /** Zeit → Ort, auf den geraden Stücken des Fadens. */
    private fun straight(at: Float): Float {
        if (at <= t[0]) return x[0]
        for (i in 1 until t.size) if (at <= t[i]) return x[i - 1] + (x[i] - x[i - 1]) * (at - t[i - 1]) / (t[i] - t[i - 1])
        return x.last()
    }

    /** Gemittelt über ein kurzes Zeitfenster: Knicke im Faden werden zu sanften Übergängen. */
    fun at(at: Float): Float {
        val w = minOf(SOFT, at - t[0], t.last() - at)
        if (w <= 0f) return straight(at)
        var sum = 0f
        for (k in 0 until STEPS) sum += straight(at + w * ((2 * k + 1f) / STEPS - 1f))
        return sum / STEPS
    }

    companion object {
        private const val SOFT = 14f
        private const val STEPS = 14

        /** Längste Folge, die nach rechts läuft: Einzelne falsch gemessene Köpfe lassen den Balken nie zurückspringen. */
        fun rising(pts: List<Pair<Float, Float>>, gap: Float): List<Pair<Float, Float>> {
            val len = IntArray(pts.size) { 1 }; val prev = IntArray(pts.size) { -1 }
            for (i in pts.indices) for (j in 0 until i)
                if (pts[j].second + gap <= pts[i].second && pts[j].first < pts[i].first && len[j] + 1 > len[i]) { len[i] = len[j] + 1; prev[i] = j }
            var i = len.indices.maxByOrNull { len[it] } ?: return pts
            val out = ArrayList<Pair<Float, Float>>()
            while (i >= 0) { out.add(pts[i]); i = prev[i] }
            return out.reversed()
        }

        /** Straffer Faden vom Zeilenanfang bis zum Zeilenende durch die Tore der Noten. */
        fun thread(pts: List<Pair<Float, Float>>, end: Float, left: Float, right: Float, ls: Float, slack: Float): TimePath {
            class Gate(val t: Float, val lo: Float, val hi: Float)
            val gates = ArrayList<Gate>()
            val first = pts.first()
            val pace = if (pts.size > 1) (pts.last().second - first.second) / (pts.last().first - first.first) else 0f
            var t0 = 0f
            // Zeile beginnt mit einer Pause: im üblichen Tempo auf die erste Note zulaufen statt auf ihr zu warten
            var x0 = if (first.first <= 0f) first.second else maxOf(minOf(left, first.second - ls), first.second - pace * first.first)
            for ((t, x) in pts) if (t > 0f) gates.add(Gate(t, x - slack * ls, x + slack * ls))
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
                if (turn < 0) { // letztes Stück: im Tempo der ganzen Zeile, soweit die letzten Noten es zulassen
                    val dt = gates.last().t - t0
                    t0 = gates.last().t; x0 += dt * (if (hi == Float.MAX_VALUE) lo else if (pace > 0f) pace.coerceIn(lo, hi) else (lo + hi) / 2)
                    from = gates.size
                } else { t0 = gates[turn].t; x0 = turnX; from = turn + 1 }
                ts.add(t0); xs.add(x0)
            }
            return TimePath(ts.toFloatArray(), xs.toFloatArray())
        }
    }
}

/** Bahn des Zeitbalkens im Notenbild: je Zeile ein Faden durch alle Notenspalten bis zur ersten Note der nächsten Zeile. */
class ScorePath(layout: Layout) {
    private class Place(val path: TimePath, val before: Int)
    private val places = HashMap<Int, Place>()

    init {
        val sp = layout.sp
        for ((sys, boxes) in layout.measures.groupBy { it.system }) {
            val pts = ArrayList<Pair<Float, Float>>(); var total = 0
            val before = ArrayList<Pair<Int, Int>>()
            for (mb in boxes.sortedBy { it.index }) {
                val slots = layout.slotX[mb.index] ?: continue
                before.add(mb.index to total)
                for ((t, x) in if (slots.size > 1) slots.dropLast(1) else slots) pts.add((total + t).toFloat() to x)
                total += slots.last().first.coerceAtLeast(1)
            }
            if (pts.isEmpty()) continue
            val line = layout.systems[sys]
            val good = TimePath.rising(pts, sp * 0.3f)
            // Am Zeilenende läuft der Balken über den Rand hinaus und kommt in der nächsten Zeile an ([cursorAt]) – höchstens so weit,
            // wie dort vor der ersten Note Platz ist
            val next = layout.systems.getOrNull(sys + 1)
            val nextFirst = layout.measures.filter { it.system == sys + 1 }.minByOrNull { it.index }?.let { layout.slotX[it.index]?.firstOrNull()?.second }
            val over = if (next == null || nextFirst == null) 0f else (nextFirst - next.x0).coerceIn(0f, 5 * sp) * 0.8f
            val right = maxOf(line.x1 - sp * 0.6f + over, good.last().second + 1.3f * sp)
            val path = TimePath.thread(good, maxOf(total.toFloat(), good.last().first + 1f), line.x0 + sp, right, sp, SLACK)
            for ((m, b) in before) places[m] = Place(path, b)
        }
    }

    fun x(measure: Int, tick: Float): Float? = places[measure]?.let { it.path.at(it.before + tick) }

    companion object {
        /** So weit (Linienabstände) darf der Balken beim Anschlag neben der Notenspalte stehen – ein Kopf ist 1,2 breit. */
        const val SLACK = 0.9f
    }
}
