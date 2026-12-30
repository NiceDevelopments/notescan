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
    private class Row(val top: Float, val bottom: Float, val path: TimePath, val end: Float, val lead: Float, val left: Float)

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
            val good = TimePath.rising(pts, ls * 0.3f)
            val right = maxOf(g?.right?.takeIf { it < width * 2f } ?: 0f, good.last().second + 1.5f * ls)
            val path = TimePath.thread(good, total.toFloat(), (g?.left ?: 0f) + 5 * ls, right, ls, SLACK)
            // schräg fotografierte Zeile: der Balken deckt sie an jeder Stelle ab
            val tilt = g?.topLine?.filterIndexed { i, _ -> i % 2 == 1 }?.map { it - g.top0 }.orEmpty()
            rows.add(Row(
                (g?.top0 ?: (ys.min() - 3 * ls)) + (tilt.minOrNull() ?: 0f) - 1.2f * ls,
                (g?.bot1 ?: (ys.max() + 3 * ls)) + (tilt.maxOrNull() ?: 0f) + 1.2f * ls, path,
                total.toFloat(), TimePath.lead(total.toFloat(), pts.last().first), g?.left ?: 0f,
            ))
        }
    }

    /**
     * [tick]: notierte Stelle im Takt, mit Bruchteil. Null, wenn das Foto dafür keine Lage kennt. [onward]: Danach geht es mit der
     * nächsten Zeile weiter – dort nimmt der Balken kurz vor dem Zeilenende schon Anlauf ([TimePath.lead]).
     */
    fun at(measure: Int, tick: Float, onward: Boolean = false): PhotoCursor? {
        val p = places[measure] ?: return null
        val r = rows[p.row]
        val rest = r.end - (p.before + tick)
        if (onward && rest < r.lead) rows.getOrNull(p.row + 1)?.let { n -> return PhotoCursor(n.path.runUp(rest.coerceAtLeast(0f), n.left), n.top, n.bottom) }
        return PhotoCursor(r.path.at(p.before + tick), r.top, r.bottom)
    }

    companion object {
        /** So weit darf der Balken im Augenblick des Anschlags neben der Mitte des Notenkopfs stehen (ein Kopf ist ~1,2 breit). */
        const val SLACK = 1.0f
    }
}
