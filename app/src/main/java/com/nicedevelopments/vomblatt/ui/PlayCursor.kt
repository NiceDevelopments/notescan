package com.nicedevelopments.vomblatt.ui

import com.nicedevelopments.vomblatt.engrave.Layout
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.Score
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Sprung in der Aufführung: Nach [from] geht es nicht mit dem nächsten notierten Takt weiter (Wiederholung, Klammer,
 * D.C., D.S., Coda, Schleife). Zeitbalken und Ansicht gleiten in den letzten Augenblicken vor [at] weich zum Ziel –
 * genau wenn der erste Ton dort klingt, steht der Balken auf ihm (Gideon 24.12.: „Ease in ease out, aber sehr flink“).
 */
class Jump(
    /** Zeitpunkt des Sprungs in Ticks der Aufführung. */
    val at: Int,
    val from: Int,
    /** Zieltakt (notiert). */
    val to: Int,
    /** Dauer des Gleitens vor [at] in Ticks – Balken bzw. Bildausschnitt. */
    val barTicks: Double,
    val viewTicks: Double,
) {
    /** Fortschritt 0…1 mit sanftem An- und Auslaufen. */
    fun bar(pos: Double): Float = ease((pos - (at - barTicks)) / barTicks)
    fun view(pos: Double): Float = ease((pos - (at - viewTicks)) / viewTicks)

    companion object {
        /** Gleitzeit des Balkens und des Bildausschnitts in Millisekunden. */
        const val BAR_MS = 190.0
        const val VIEW_MS = 260.0

        fun ease(u: Double): Float { val x = u.coerceIn(0.0, 1.0); return ((1 - cos(PI * x)) / 2).toFloat() }

        /**
         * Sprung am Ende des Takts, der bei [pos] klingt – null, wenn es normal weitergeht. [loop]: Schleife in Ticks der
         * Aufführung. [ticksPerMs] nach dem eingestellten Tempo.
         */
        fun next(perf: Performance, score: Score, pos: Double, loop: IntRange?, ticksPerMs: Double): Jump? {
            val i = perf.playedIndexAt(pos.toInt()); if (i < 0) return null
            val pm = perf.timeline[i]
            val end = pm.tick + pm.length
            val target = if (loop != null && end >= loop.last && pos < loop.last) perf.playedAt(loop.first) else perf.timeline.getOrNull(i + 1)
            if (target == null || (target.measureIndex == pm.measureIndex + 1)) return null
            // Der Balken verlässt den letzten Ton nie in der ersten Hälfte: höchstens 45 % der Zeit nach dem letzten Anschlag
            val lastOnset = score.measures[pm.measureIndex].chords.filter { !it.wholeMeasureRest }.maxOfOrNull { pm.toPlayed(it.start) } ?: 0
            val tail = (pm.length - lastOnset).coerceAtLeast(1)
            return Jump(end, pm.measureIndex, target.measureIndex,
                barTicks = minOf(BAR_MS * ticksPerMs, tail * 0.45).coerceAtLeast(0.5),
                viewTicks = minOf(VIEW_MS * ticksPerMs, pm.length * 0.4).coerceAtLeast(0.5))
        }
    }
}

/** Zeitbalken mit weichem Übergang bei Sprüngen; [sys] und [toSys] mit Anteil [mix] ergeben Ober- und Unterkante. */
fun playCursor(layout: Layout, measure: Int, tick: Float, pos: Double, jump: Jump?): Cursor? {
    if (jump == null || jump.from != measure) return cursorAt(layout, measure, tick)
    // Vor einem Rücksprung nicht schon in die nächste Zeile laufen, sondern am Taktstrich warten
    val x0 = cursorX(layout, measure, tick) ?: return null
    val mb = layout.measures.firstOrNull { it.index == measure } ?: return null
    val x = minOf(x0, mb.rect.right - layout.sp * 0.6f)
    val u = jump.bar(pos)
    if (u <= 0f) return Cursor(measure, x)
    val tb = layout.measures.firstOrNull { it.index == jump.to } ?: return Cursor(measure, x)
    val tx = cursorX(layout, jump.to, 0f) ?: return Cursor(measure, x)
    val a = layout.systems[mb.system]; val b = layout.systems[tb.system]
    fun mix(p: Float, q: Float) = p + (q - p) * u
    return Cursor(measure, mix(x, tx), top = mix(a.staffTops.min(), b.staffTops.min()), bottom = mix(a.staffTops[1], b.staffTops[1]))
}

/**
 * Bildausschnitt beim Mitlesen: obere Kante für eine notierte Stelle. Fortschritt p = Zeile + Anteil der gespielten Zeit
 * dieser Zeile. Die vorige Zeile verlässt das Bild erst, wenn die laufende zu Ende gespielt ist: bei p = k + 1 steht die
 * Unterkante von Zeile k−1 am oberen Rand; dazwischen linear, an jedem Punkt ein sanfter Übergang (nie schneller als
 * vorher und nachher).
 */
class ReadingView(private val layout: Layout, private val score: Score, private val viewport: Float, private val maxScroll: Float) {
    private class Line(val index: Int, val before: Int, val total: Int)
    private val byMeasure = HashMap<Int, Line>().apply {
        for ((sys, ms) in layout.measures.groupBy { it.system }) {
            val sorted = ms.map { it.index }.sorted()
            val total = sorted.sumOf { score.measures.getOrNull(it)?.length ?: 1 }.coerceAtLeast(1)
            var at = 0
            for (m in sorted) { put(m, Line(sys, at, total)); at += score.measures.getOrNull(m)?.length ?: 1 }
        }
    }

    private fun anchor(j: Int): Float = (if (j <= 0) 0f else layout.systems[minOf(j - 1, layout.systems.size - 1)].bottom).coerceAtMost(maxScroll)

    fun top(measure: Int, tick: Float): Float? {
        val line = byMeasure[measure] ?: return null
        val progress = line.index + ((line.before + tick) / line.total).coerceIn(0f, 1f)
        val r = 0.12f
        val qq = progress - 1f - r // ganzer Übergang nach dem Zeilenende: nichts bewegt sich, bevor die erste Zeile durch ist
        val k = kotlin.math.round(qq).toInt()
        val jj = kotlin.math.floor(qq).toInt(); val ff = qq - jj
        var y = if (kotlin.math.abs(qq - k) < r) {
            val va = anchor(k) - anchor(k - 1); val vb = anchor(k + 1) - anchor(k)
            val u = qq - (k - r)
            anchor(k) + va * (qq - k) + (vb - va) * u * u / (4 * r)
        } else anchor(jj) + (anchor(jj + 1) - anchor(jj)) * ff
        // die laufende Zeile muss ganz zu sehen sein (Querformat, kleine Bildschirme) – passt sie nicht, zählt ihr oberer Rand
        val cur = layout.systems.getOrNull(line.index)
        if (cur != null) y = minOf(maxOf(y, cur.bottom - viewport), cur.top)
        return y.coerceIn(0f, maxScroll)
    }

    /** Fester Ausschnitt, in dem alle Zeilen der [measures] ganz zu sehen sind – null, wenn sie nicht hineinpassen. */
    fun whole(measures: IntRange): Float? {
        val lines = measures.mapNotNull { byMeasure[it]?.index }
        val first = layout.systems.getOrNull(lines.minOrNull() ?: return null) ?: return null
        val last = layout.systems.getOrNull(lines.max()) ?: return null
        val spare = viewport - (last.bottom - first.top)
        return if (spare < 0f) null else (first.top - spare * 0.3f).coerceIn(0f, maxScroll)
    }

    /** Wie [top], bei einem Sprung weich zum Bildausschnitt des Ziels. */
    fun top(measure: Int, tick: Float, pos: Double, jump: Jump?): Float? {
        val here = top(measure, tick) ?: return null
        if (jump == null || jump.from != measure) return here
        val there = top(jump.to, 0f) ?: return here
        return here + (there - here) * jump.view(pos)
    }
}

/**
 * Führt den Bildausschnitt beim Abspielen nach. Nach Start, Spulen und eigenem Scrollen gleitet er mit sanftem An- und
 * Auslaufen von der aktuellen Ansicht zurück, wie bei Sprüngen (Gideon 25.12.: „nicht ruckig“).
 */
class FollowView {
    private var t0 = 0L; private var ns = 1.0; private var from = 0
    private var settled = true
    private var last = Float.NaN
    private var set = 0
    private var gliding = false

    fun start(value: Int, ms: Double, now: Long) { from = value; set = value; ns = ms * 1e6; t0 = now; settled = false }

    /**
     * Neue Scrollstelle für die Sollstelle [aim] oder null (nichts zu tun). [actual]: tatsächliche Stelle, [held]: der
     * Nutzer scrollt gerade selbst, [jumping]: [aim] gleitet schon selbst zu einem Sprungziel.
     */
    fun step(aim: Float, actual: Int, viewport: Float, jumping: Boolean, held: Boolean, now: Long): Int? {
        if (held) return null
        // Steht das Soll still (Schleife, erste Zeile), darf man in Ruhe woanders nachsehen
        if (aim == last && settled) return null
        val off = abs(actual - set)
        if (off > 2) start(actual, BACK_MS + (BACK_FAR_MS - BACK_MS) * (abs(aim - actual) / (2.0 * viewport)).coerceAtMost(1.0), now)
        else if (!jumping && !gliding && abs(aim - last) > viewport * 0.15f) start(actual, SEEK_MS, now)
        last = aim; gliding = jumping
        val u = if (settled) 1.0 else (now - t0) / ns
        if (u >= 1.0) settled = true
        set = if (settled) aim.toInt() else (from + (aim - from) * Jump.ease(u)).toInt()
        return set.takeIf { it != actual }
    }

    companion object {
        const val START_MS = 800.0
        const val SEEK_MS = 300.0
        /** Rückkehr nach eigenem Scrollen: so flink wie ein Sprung, über weite Strecken etwas länger. */
        const val BACK_MS = Jump.VIEW_MS
        const val BACK_FAR_MS = 450.0
    }
}
