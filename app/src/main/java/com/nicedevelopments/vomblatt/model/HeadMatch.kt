package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/**
 * Setzt die Noten auf ihre Köpfe im Foto. homr schätzt die Lage nur grob; einzeln auf den nächsten Kopf gezogen,
 * landen Nachbarn gleicher Höhe schnell auf demselben. Hier wird deshalb die ganze Notenzeile auf einmal zugeordnet:
 * die Einsätze stehen von links nach rechts, die Höhe folgt aus der Tonhöhe, die Schätzung entscheidet nur den Rest.
 */
object HeadMatch {
    private class Place(val measure: Int, val chord: Int, val note: Int, val y: Float, val x: Float)
    private class Event(val places: List<Place>, val time: Pair<Int, Int>) { val x = places.map { it.x }.average().toFloat() }

    /** So viel (in Linienabständen Höhenfehler) kostet es, einen Einsatz ohne Kopf zu lassen. */
    private const val SKIP = 1.6f

    /** [score] mit homrs Schätzungen; [rest] = gleiches Stück mit der Lage für Noten, die hier leer ausgehen. */
    fun place(score: Score, heads: FloatArray, systems: List<SystemGeom>, rest: Score = score): Score {
        // mehrere eigenständige Systeme je Zeile: Hier wird nur nach rechter und linker Hand unterschieden
        if (heads.isEmpty() || systems.isEmpty() || score.ensemble != null) return rest
        val at = HashMap<Triple<Int, Int, Int>, Pair<Float, Float>>()
        // Zwei einzelne Systeme statt eines Klaviersystems (Chorsatz ohne Klammer): Jede Hand sucht in ihrem eigenen
        val sysOf = score.measures.map { m ->
            val all = systemOf(m, systems)
            IntArray(2) { staff -> if (all < 0 || systems[all].grand) all else systemOf(m, systems, staff) }
        }
        // Stelle je Zeitpunkt und Einsätze ohne Kopf – für den Abgleich zwischen den beiden Händen
        val columns = HashMap<Pair<Int, Int>, Float>()
        val open = ArrayList<Pair<Event, SystemGeom>>()
        for ((si, g) in systems.withIndex()) {
            for (staff in 0..1) {
                if (g.ls <= 0f) continue
                val events = score.measures.indices.filter { sysOf[it][staff] == si }.flatMap { mi -> eventsOf(score.measures[mi], mi, staff, g) }
                if (events.isEmpty()) continue
                // Köpfe dieses Systems: Höhe ohne Neigung der Zeile
                val top = if (staff == 0 || !g.grand) g.top0 else g.top1
                val near = heads.indices.step(2).filter { i ->
                    val x = heads[i]; val y = heads[i + 1] - g.shiftAt(x)
                    x in g.left - 2 * g.ls..g.right + 2 * g.ls && y in top - 7 * g.ls..top + 11 * g.ls
                }.sortedBy { heads[it] }
                val raw = near.map { heads[it + 1] }
                val all = near.map { heads[it] to heads[it + 1] - g.shiftAt(heads[it]) }
                if (all.isEmpty()) continue
                solve(events, all, g.ls).forEachIndexed { i, col ->
                    if (col < 0) { open += events[i] to g; return@forEachIndexed }
                    columns.putIfAbsent(events[i].time, all[col].first)
                    for (p in events[i].places) {
                        val h = nearest(all, all[col].first, p.y, g.ls)
                        val x = all[if (h >= 0) h else col].first
                        at[Triple(p.measure, p.chord, p.note)] =
                            if (h >= 0 && abs(all[h].second - p.y) < g.ls) x to raw[h] else all[col].first.let { it to p.y + g.shiftAt(it) }
                    }
                }
            }
        }
        // kein passender Kopf (etwa falsch gelesene Tonhöhe): dort, wo die andere Hand zur selben Zeit steht
        for ((e, g) in open) {
            val x = columns[e.time] ?: continue
            for (p in e.places) at[Triple(p.measure, p.chord, p.note)] = x to p.y + g.shiftAt(x)
        }
        if (at.isEmpty()) return rest
        return rest.copy(measures = rest.measures.mapIndexed { mi, m ->
            m.copy(chords = m.chords.mapIndexed { ci, c ->
                c.copy(notes = c.notes.mapIndexed { ni, n -> at[Triple(mi, ci, ni)]?.let { (x, y) -> n.copy(imgX = x, imgY = y) } ?: n })
            })
        })
    }

    private fun systemOf(m: Measure, systems: List<SystemGeom>, staff: Int = -1): Int {
        val votes = m.chords.filter { staff < 0 || it.staff == staff }.flatMap { it.notes }.mapNotNull { n ->
            val x = n.imgX ?: return@mapNotNull null; val y = (n.imgY ?: return@mapNotNull null)
            systems.indices.minByOrNull { val s = systems[it]; val v = y - s.shiftAt(x); if (v in s.top0..s.bot1) 0f else minOf(abs(v - s.top0), abs(v - s.bot1)) }
        }
        return votes.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: -1
    }

    private fun eventsOf(m: Measure, mi: Int, staff: Int, g: SystemGeom): List<Event> {
        val top = if (staff == 0 || !g.grand) g.top0 else g.top1
        return m.chords.withIndex().filter { (_, c) -> c.staff == staff && c.notes.isNotEmpty() }.groupBy { it.value.start }.toSortedMap().values.mapNotNull { cs ->
            val places = cs.flatMap { (ci, c) ->
                val bottomLine = m.clefAt(staff, c.start).bottom
                c.notes.mapIndexedNotNull { ni, n ->
                    val x = n.imgX ?: return@mapIndexedNotNull null
                    Place(mi, ci, ni, top + (8 - (n.pitch.diatonic - 7 * c.ottava - bottomLine)) * g.ls / 2, x)
                }
            }
            if (places.isEmpty()) null else Event(places, mi to cs[0].value.start)
        }
    }

    /** Kopf um [x] (Akkorde mit Sekunden stehen etwas versetzt), der der Höhe [y] am nächsten kommt; −1 = keiner. */
    private fun nearest(heads: List<Pair<Float, Float>>, x: Float, y: Float, ls: Float): Int {
        var best = -1; var bestD = Float.MAX_VALUE
        for (i in heads.indices) {
            if (abs(heads[i].first - x) > 1.3f * ls) continue
            val d = abs(heads[i].second - y)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Je Einsatz die Nummer des Kopfs, an dessen Stelle er steht (−1 = keiner) – kleinste Gesamtkosten, streng von links nach rechts. */
    private fun solve(events: List<Event>, heads: List<Pair<Float, Float>>, ls: Float): IntArray {
        val n = events.size; val k = heads.size
        // best[i][j]: die ersten i Einsätze, der letzte gesetzte Kopf ist einer der ersten j
        val best = Array(n + 1) { FloatArray(k + 1) }
        val take = Array(n + 1) { BooleanArray(k + 1) }
        val free = IntArray(k + 1) // Köpfe, die für den vorigen Einsatz noch in Frage kommen: klar weiter links
        for (j in 1..k) { var f = free[j - 1]; while (f < j - 1 && heads[f].first < heads[j - 1].first - 1.0f * ls) f++; free[j] = f }
        for (i in 1..n) {
            best[i][0] = i * SKIP
            for (j in 1..k) {
                val x = heads[j - 1].first
                var c = 0f
                for (p in events[i - 1].places) { val h = nearest(heads, x, p.y, ls); c += minOf(abs(heads[h].second - p.y) / ls, 2.5f) }
                c = c / events[i - 1].places.size + minOf(.12f * abs(x - events[i - 1].x) / ls, 1.5f)
                val on = best[i - 1][free[j]] + c
                val off = minOf(best[i][j - 1], best[i - 1][j] + SKIP)
                take[i][j] = on < off
                best[i][j] = minOf(on, off)
            }
        }
        val out = IntArray(n) { -1 }
        var i = n; var j = k
        while (i > 0 && j > 0) {
            if (take[i][j]) { out[i - 1] = j - 1; j = free[j]; i-- }
            else if (best[i][j - 1] <= best[i - 1][j] + SKIP) j-- else i--
        }
        return out
    }
}
