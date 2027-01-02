package com.nicedevelopments.vomblatt.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.nicedevelopments.vomblatt.engrave.Layout
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.TPQ
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Sprung in der Aufführung: Nach [from] geht es nicht mit dem nächsten notierten Takt weiter (Wiederholung, Klammer,
 * D.C., D.S., Coda, Schleife). Der Zeitbalken läuft bis zuletzt weiter und steht dann ohne Zwischenweg am Ziel (Gideon 27.12.:
 * das Zurückfliegen „sieht nicht gut aus“). Liegt das Ziel außerhalb des Bilds, gleitet nur der Ausschnitt kurz vor [at] dorthin.
 */
class Jump(
    /** Zeitpunkt des Sprungs in Ticks der Aufführung. */
    val at: Int,
    val from: Int,
    /** Zieltakt (notiert). */
    val to: Int,
    /** Dauer des Gleitens des Bildausschnitts vor [at] in Ticks. */
    val viewTicks: Double,
) {
    /** Fortschritt 0…1 mit sanftem An- und Auslaufen. */
    fun view(pos: Double): Float = ease((pos - (at - viewTicks)) / viewTicks)

    companion object {
        /** Gleitzeit des Bildausschnitts in Millisekunden. */
        const val VIEW_MS = 260.0
        /** In Partituren füllt eine Zeile das ganze Bild, ein Sprung geht über mehrere davon: In 260 ms war das ein harter Wisch (Gideon 02.01.2027). */
        const val FAR_MS = 640.0

        fun ease(u: Double): Float { val x = u.coerceIn(0.0, 1.0); return ((1 - cos(PI * x)) / 2).toFloat() }

        /**
         * Sprung am Ende des Takts, der bei [pos] klingt – null, wenn es normal weitergeht. [loop]: Schleife in Ticks der
         * Aufführung. [ticksPerMs] nach dem eingestellten Tempo.
         */
        fun next(perf: Performance, pos: Double, loop: IntRange?, ticksPerMs: Double, viewMs: Double = VIEW_MS): Jump? {
            val i = perf.playedIndexAt(pos.toInt()); if (i < 0) return null
            val pm = perf.timeline[i]
            val end = pm.tick + pm.length
            val target = if (loop != null && end >= loop.last && pos < loop.last) perf.playedAt(loop.first) else perf.timeline.getOrNull(i + 1)
            if (target == null || (target.measureIndex == pm.measureIndex + 1)) return null
            return Jump(end, pm.measureIndex, target.measureIndex,
                viewTicks = minOf(viewMs * ticksPerMs, pm.length * if (viewMs > VIEW_MS) 0.5 else 0.4).coerceAtLeast(0.5))
        }
    }
}

/** Zeitbalken; vor einem Sprung ([jump]) bleibt er in seiner Zeile, bis das Ziel an der Reihe ist. */
fun playCursor(layout: Layout, measure: Int, tick: Float, jump: Jump?): Cursor? {
    if (jump == null || jump.from != measure) return cursorAt(layout, measure, tick)
    // Vor einem Rücksprung nicht schon in die nächste Zeile laufen; über den Taktstrich darf der Balken ein Stück hinaus, statt zu warten
    val x = cursorX(layout, measure, tick) ?: return null
    val mb = layout.measures.firstOrNull { it.index == measure } ?: return null
    return Cursor(measure, minOf(x, mb.rect.right + layout.sp, layout.systems[mb.system].x1 - layout.sp * 0.6f))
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
        val y = if (kotlin.math.abs(qq - k) < r) {
            val va = anchor(k) - anchor(k - 1); val vb = anchor(k + 1) - anchor(k)
            val u = qq - (k - r)
            anchor(k) + va * (qq - k) + (vb - va) * u * u / (4 * r)
        } else anchor(jj) + (anchor(jj + 1) - anchor(jj)) * ff
        return visible(measure, y)
    }

    /** Die laufende Zeile muss ganz zu sehen sein (Querformat, kleine Bildschirme) – passt sie nicht, zählt ihr oberer Rand. */
    fun visible(measure: Int, y: Float): Float {
        val cur = byMeasure[measure]?.let { layout.systems.getOrNull(it.index) } ?: return y.coerceIn(0f, maxScroll)
        return minOf(maxOf(y, cur.bottom - viewport), cur.top).coerceIn(0f, maxScroll)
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
        if (jump == null || jump.from != measure) return onward(measure, tick)
        val here = top(measure, tick) ?: return null
        val there = top(jump.to, 0f) ?: return here
        return here + (there - here) * jump.view(pos)
    }

    /** Wie [top] ohne Sprung; passt die nächste Zeile noch nicht ins Bild, rückt es schon vor ihrem Anfang weich dorthin ([lineGlide]). */
    private fun onward(measure: Int, tick: Float): Float? {
        val here = top(measure, tick) ?: return null
        val length = (score.measures.getOrNull(measure)?.length ?: return here).toFloat()
        val gap = (top(measure + 1, 0f) ?: return here) - (top(measure, length) ?: return here)
        return here + lineGlide(gap, length - tick, length, viewport)
    }

    companion object {
        /**
         * Weicher Weg über einen Zeilenwechsel (Gideon, 31.12.2026: das Mitscrollen „springt etwas hin und her“): Beginnt die nächste Zeile bei einer
         * anderen Bildstelle ([gap]) als die laufende aufhört, wird der Unterschied in den letzten [rest] Ticks davor zurückgelegt statt in einem Bild.
         */
        fun lineGlide(gap: Float, rest: Float, length: Float, viewport: Float): Float {
            if (abs(gap) < 1f) return 0f
            val w = minOf(TPQ * (1f + 1.5f * (abs(gap) / viewport).coerceAtMost(1f)), length * 0.8f)
            return if (rest >= w) 0f else gap * Jump.ease(1.0 - rest / w)
        }
    }
}

/**
 * Bildausschnitt über die ganze Aufführung: Liegt ein Rücksprung vor uns (Wiederholung, D.C. …) und passt alles bis dahin auf den
 * Bildschirm, bleibt das Bild stehen – sonst scrollte es erst weiter und beim Sprung wieder zurück (Gideon 27.12.). Erst wenn kein
 * solcher Sprung mehr kommt, geht es im gewohnten Gang ([ReadingView]) weiter, ohne Ruck aus der stehenden Ansicht heraus.
 */
class ReadingPlan(private val view: ReadingView, private val layout: Layout, private val perf: Performance, private val viewport: Float, private val maxScroll: Float) {
    /** Von Abschnitt [a] bis zum Rücksprung am Ende von [b] steht das Bild bei [y]; vorher stand es bei [from]. */
    private class Still(val a: Int, val b: Int, val y: Float, val from: Float)
    private val stills = ArrayList<Still>()
    private val played = perf.timeline
    private val back = played.indices.filter { it + 1 < played.size && played[it + 1].measureIndex <= played[it].measureIndex }

    init {
        val line = layout.measures.associate { it.index to layout.systems[it.system] }
        var i = 0
        while (i < played.size && back.any { it >= i }) {
            val y0 = view.top(played[i].measureIndex, 0f) ?: 0f
            // so weit wie möglich: alle Zeilen bis zum Rücksprung und ab seinem Ziel
            fun reach(fits: (Float, Float) -> Boolean): Triple<Int, Float, Float>? {
                var top = Float.MAX_VALUE; var bottom = 0f; var next = i; var best: Triple<Int, Float, Float>? = null
                for (j in back) if (j >= i) {
                    val seen = (next..j).map { played[it].measureIndex } + (played[j + 1].measureIndex..played[j].measureIndex)
                    for (m in seen) line[m]?.let { top = minOf(top, it.top); bottom = maxOf(bottom, it.bottom) }
                    next = j + 1
                    if (!fits(top, bottom)) break
                    best = Triple(j, top, bottom)
                }
                return best
            }
            val here = reach { top, bottom -> top >= y0 - 1f && bottom <= y0 + viewport }
            // am Anfang der Wiederholung noch nicht ganz im Bild, würde aber passen: einmal dorthin rücken, dann stehen bleiben
            val moved = if (here == null && back.first { it >= i }.let { played[it + 1].measureIndex == played[i].measureIndex }) reach { top, bottom -> bottom - top <= viewport } else null
            when {
                here != null -> { stills.add(Still(i, here.first, y0, y0)); i = here.first + 1 }
                moved != null -> { stills.add(Still(i, moved.first, y0.coerceIn(maxOf(0f, moved.third - viewport), maxOf(0f, moved.second)).coerceAtMost(maxScroll), y0)); i = moved.first + 1 }
                else -> i++
            }
        }
    }

    /** Bildstelle in Abschnitt [k]; schließt weich an den nächsten an, wenn es ohne Sprung weitergeht. */
    private fun at(k: Int, pos: Double): Float? {
        val here = raw(k, pos) ?: return null
        val pm = played[k]
        if (played.getOrNull(k + 1)?.measureIndex != pm.measureIndex + 1) return here
        val end = (pm.tick + pm.length).toDouble()
        val gap = (raw(k + 1, end) ?: return here) - (raw(k, end) ?: return here)
        return here + ReadingView.lineGlide(gap, (end - pos).toFloat(), pm.length.toFloat(), viewport)
    }

    private fun raw(k: Int, pos: Double): Float? {
        val pm = played[k]
        stills.firstOrNull { k in it.a..it.b }?.let { s ->
            return if (s.y == s.from) s.y else s.from + (s.y - s.from) * Jump.ease((pos - played[s.a].tick) / (2.0 * TPQ))
        }
        val r = view.top(pm.measureIndex, pm.toNotated(pos - pm.tick).toFloat()) ?: return null
        // nach dem letzten Durchgang: stehen lassen, bis das gewohnte Mitscrollen dort angekommen ist
        val s = stills.lastOrNull { it.b < k }?.takeIf { s -> back.none { it > s.b && it < k } } ?: return r
        return view.visible(pm.measureIndex, s.y + (maxOf(s.y, r) - s.y) * Jump.ease((pos - played[s.b + 1].tick) / (4.0 * TPQ)))
    }

    fun top(pos: Double, jump: Jump?): Float? {
        val k = perf.playedIndexAt(pos.toInt()).takeIf { it >= 0 } ?: return null
        val here = calm(k, pos) ?: return null
        if (jump == null || k + 1 >= played.size || jump.from != played[k].measureIndex) return here
        val there = at(k + 1, played[k + 1].tick.toDouble()) ?: return here
        return here + (there - here) * jump.view(pos)
    }

    /** Weich zum Stehen kommen statt mitten im Scrollen anzuhalten. */
    private fun calm(k: Int, pos: Double): Float? {
        val here = at(k, pos) ?: return null
        val stop = stills.firstOrNull { it.a > 0 && abs(pos - played[it.a].tick) < TPQ && played[it.a].measureIndex == played[it.a - 1].measureIndex + 1 } ?: return here
        // nur über das mitteln, was ohne Sprung zusammenhängt
        val from = back.lastOrNull { it < k }?.let { played[it + 1].tick } ?: 0
        val to = back.firstOrNull { it >= k }?.let { played[it].tick + played[it].length } ?: perf.totalTicks
        val w = minOf(TPQ - abs(pos - played[stop.a].tick), pos - from, to - pos).coerceAtLeast(0.0)
        return (0 until 12).mapNotNull { q -> (pos + w * ((2 * q + 1) / 12.0 - 1)).let { p -> perf.playedIndexAt(p.toInt()).takeIf { it >= 0 }?.let { at(it, p) } } }.average().toFloat()
    }

    /** Hier rückt das Bild nicht (für Anzeige und Prüfung). */
    fun stands(k: Int): Boolean = stills.any { k in it.a..it.b }
}

/**
 * Führt den Bildausschnitt beim Abspielen nach. Nach Start, Spulen und eigenem Scrollen gleitet er mit sanftem An- und
 * Auslaufen von der aktuellen Ansicht zurück, wie bei Sprüngen (Gideon 25.12.: „nicht ruckig“).
 */
class FollowView {
    private var t0 = 0L; private var ns = 1.0; private var from = 0
    /** Angekommen; sonst muss [step] auch dann weiter jedes Bild laufen, wenn das Stück steht (Vorzählen). */
    var settled = true
        private set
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

/**
 * Notenzeilen gleiten an ihre neue Stelle, jede ihren eigenen Weg (Gideon 01.01.2027: nicht „hart nach unten gebeamt“), wenn nachgelieferte
 * Zeichnungen Platz brauchen. [from]: je Zeile des neuen Notensatzes, wie weit sie anfangs noch an ihrer alten Stelle hängt.
 * [top]: Scrollstelle zu Beginn, [anchor]: Weg der obersten sichtbaren Zeile.
 */
class RowGlide(private val from: FloatArray, val top: Float = 0f, val anchor: Float = 0f) {
    /** 1 = alte Lage, 0 = angekommen; erst beim Zeichnen gelesen. */
    var rest by mutableFloatStateOf(1f)
    /** So weit ist die Ansicht seitdem mitgegangen. */
    var scrolled by mutableFloatStateOf(0f)
    fun at(row: Int): Float = ((from.getOrNull(row) ?: 0f) + scrolled) * rest

    companion object {
        const val MS = 750

        /** [running]: noch laufende Bewegung des alten Notensatzes, es geht von dort weiter. Null, wenn sich keine Zeile verschiebt. */
        fun between(old: Layout, new: Layout, running: RowGlide?, top: Float): RowGlide? {
            val before = old.measures.associateBy { it.index }
            val first = new.measures.groupBy { it.system }.mapValues { (_, ms) -> ms.minOf { it.index } }
            val from = FloatArray(new.systems.size) { i ->
                val m = first[i]?.let { before[it] }
                if (m == null) Float.NaN else old.systems[m.system].staffTops[0] + (running?.at(m.system) ?: 0f) - new.systems[i].staffTops[0]
            }
            // Zeilen ohne Gegenstück gehen mit ihrer Nachbarin
            for (i in from.indices) if (from[i].isNaN()) from[i] = if (i > 0) from[i - 1] else 0f
            return if (from.all { kotlin.math.abs(it) < 1f }) null else RowGlide(from, top, movedBy(old, new, top))
        }
    }
}

/** Notenzeile, zu der die Höhe [y] gehört. */
internal fun Layout.rowAt(y: Float): Int {
    var i = 0
    while (i < systems.lastIndex && y > (systems[i].bottom + systems[i + 1].top) / 2) i++
    return i
}

/** Um wie viel ist die oberste sichtbare Notenzeile ([top] = Oberkante des Ausschnitts) im neuen Notensatz nach unten gerückt? */
internal fun movedBy(old: Layout, new: Layout, top: Float): Float {
    val m = old.measures.firstOrNull { old.systems[it.system].bottom > top } ?: return 0f
    val n = new.measures.firstOrNull { it.index == m.index } ?: return 0f
    return new.systems[n.system].staffTops[0] - old.systems[m.system].staffTops[0]
}
