package com.nicedevelopments.vomblatt.model

import kotlin.random.Random

/** Ein zu spielender Ton in absoluter Zeit (Ticks ab Stückbeginn, Wiederholungen ausgeschrieben). */
data class PlayNote(
    val tick: Int,
    val length: Int,
    val midi: Int,
    val velocity: Int,
    val staff: Int,
    val chordId: Long,
    /** Etwas später anschlagen (Millisekunden) – die Saiten eines Gitarrenschlags. */
    val delayMs: Int = 0,
    /** Vierteltöne: so viele Hundertstel Halbton neben [midi]. */
    val cents: Int = 0,
    /** Schlagzeug: [midi] ist die Taste nach General MIDI, keine Tonhöhe. */
    val drum: Boolean = false,
    /** Zwei Stimmen auf einer Notenzeile: für welche dieser Ton klingt ([Divisi.UPPER], [Divisi.LOWER], beide), 0 = nicht geteilt. */
    val part: Int = 0,
) {
    /** Schweigt der Ton, wenn diese Systeme bzw. Stimmen stumm sind? Ein gemeinsamer Ton klingt, solange eine von beiden ihn singt. */
    fun silent(muted: Set<Int>): Boolean = muted.isNotEmpty() && (staff in muted ||
        part != 0 && (part and Divisi.UPPER == 0 || Divisi.key(staff, Divisi.UPPER) in muted) && (part and Divisi.LOWER == 0 || Divisi.key(staff, Divisi.LOWER) in muted))
}

/**
 * Abschnitt der Aufführung: welcher notierte Takt zu welcher absoluten Zeit erklingt.
 * Die Zeitkarte ([nPts] notiert → [pPts] gespielt, stückweise linear) bildet Fermaten, rit. und accel. ab.
 */
class PlayedMeasure(
    val measureIndex: Int,
    val tick: Int,
    /** Gespielte Länge in Ticks. */
    val length: Int,
    val beatTicks: Int = TPQ,
    private val nPts: IntArray = intArrayOf(0, length),
    private val pPts: IntArray = intArrayOf(0, length),
    /** Auftakt: so viel des vollen Takts liegt davor (für Schläge und Betonung). */
    val lead: Int = 0,
    /** Länge des vollen Takts nach der Taktart (notiert). */
    val fullLength: Int = nPts.last(),
) {
    val notatedLength: Int get() = nPts.last()

    private fun map(v: Int, from: IntArray, to: IntArray): Int {
        if (v <= from[0]) return to[0] + (v - from[0])
        for (i in 0 until from.size - 1) {
            if (v <= from[i + 1]) {
                val span = from[i + 1] - from[i]
                if (span == 0) return to[i + 1]
                return to[i] + ((v - from[i]).toLong() * (to[i + 1] - to[i]) / span).toInt()
            }
        }
        return to.last() + (v - from.last())
    }

    /** Notierte Position im Takt → gespielte Position. */
    fun toPlayed(n: Int): Int = map(n, nPts, pPts)

    /** Gespielte Position im Takt → notierte Position (für Cursor und Anzeige). */
    fun toNotated(p: Int): Int = map(p, pPts, nPts)

    /** Wie [toNotated], stufenlos: in gedehnten Stellen (rit., Fermate) wandert der Zeitbalken sonst in Tick-Schritten. */
    fun toNotated(p: Double): Double {
        for (i in 1 until pPts.size) if (p <= pPts[i] || i == pPts.size - 1) {
            val span = pPts[i] - pPts[i - 1]
            if (span > 0) return nPts[i - 1] + (p - pPts[i - 1]) * (nPts[i] - nPts[i - 1]) / span
        }
        return p
    }

    /** Wie [toNotated], aber genau die notierte Stelle, die auf [p] gespielt wird (Rundung ausgeglichen; für den MIDI-Export). */
    fun notatedAt(p: Int): Int {
        val n0 = toNotated(p)
        fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
        return (n0 - 2..n0 + 2).filter { toPlayed(it) == p }.maxByOrNull { gcd(kotlin.math.abs(it), 4 * TPQ) } ?: n0
    }

    /** Dehnung je Abschnitt: notierter Beginn → gespielte durch notierte Länge (1 = im Tempo, größer = langsamer). */
    fun stretches(): List<Pair<Int, Double>> = (0 until nPts.size - 1)
        .filter { nPts[it + 1] > nPts[it] && pPts[it + 1] > pPts[it] }
        .map { nPts[it] to (pPts[it + 1] - pPts[it]).toDouble() / (nPts[it + 1] - nPts[it]) }
}

/** Pedal in absoluter Zeit der Aufführung. */
data class PlayPedal(val tick: Int, val type: PedalType)

/** Ein Ton ([note] = Stelle in der Liste), der bei [at] per Haltebogen weiterklang; [goesOn] = Bogen führt noch weiter. */
private class HeldTie(val note: Int, val at: Int, val goesOn: Boolean)

class Performance(val notes: List<PlayNote>, val timeline: List<PlayedMeasure>, val pedals: List<PlayPedal> = emptyList()) {
    val totalTicks: Int = timeline.lastOrNull()?.let { it.tick + it.length } ?: 0

    /** Notierter Takt und Position darin zu einem Zeitpunkt der Aufführung. */
    fun locate(tick: Int): Pair<Int, Int>? {
        val pm = playedAt(tick) ?: return null
        return pm.measureIndex to pm.toNotated((tick - pm.tick).coerceIn(0, pm.length)).coerceIn(0, pm.notatedLength)
    }

    /** Bruchteil, um den die stufenlose notierte Stelle hinter der ganzzahligen aus [locate] liegt. */
    fun beyond(pos: Double): Float {
        val pm = playedAt(pos.toInt()) ?: return 0f
        val whole = pm.toNotated((pos.toInt() - pm.tick).coerceIn(0, pm.length)).coerceIn(0, pm.notatedLength)
        return (pm.toNotated((pos - pm.tick).coerceIn(0.0, pm.length.toDouble())) - whole).toFloat()
    }

    fun playedAt(tick: Int): PlayedMeasure? = timeline.getOrNull(playedIndexAt(tick))

    /** Nummer des Abschnitts in [timeline], der zu [tick] klingt (−1 = leeres Stück). */
    fun playedIndexAt(tick: Int): Int {
        if (timeline.isEmpty()) return -1
        var lo = 0; var hi = timeline.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (timeline[mid].tick <= tick) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** Erster Zeitpunkt, an dem ein notierter Takt erklingt. */
    fun tickOfMeasure(index: Int): Int = timeline.firstOrNull { it.measureIndex == index }?.tick ?: 0

    /** Abspielzeit für Takt [index] an der notierten Stelle [notated]; bei Wiederholungen der Durchgang, der [near] am nächsten liegt. */
    fun tickAt(index: Int, notated: Int, near: Int = 0): Int {
        val pm = timeline.filter { it.measureIndex == index }.minByOrNull { kotlin.math.abs(it.tick - near) } ?: return 0
        return pm.tick + pm.toPlayed(notated.coerceIn(0, pm.notatedLength))
    }

    /** Ende des ersten Erklingens eines notierten Takts. */
    fun endOfMeasure(index: Int): Int = timeline.firstOrNull { it.measureIndex == index }?.let { it.tick + it.length } ?: 0

    companion object {
        private const val RIT_FACTOR = 0.72f
        private const val ACCEL_FACTOR = 1.25f

        /**
         * Spielreihenfolge der Takte:
         * - Wiederholungen: Rücksprung zum letzten Wiederholungsbeginn (oder Stückanfang), einmal.
         * - Volta-Klammern: 1. Schluss nur im ersten Durchgang, 2. Schluss nur im zweiten.
         * - D.C. / D.S.: nach dem Takt mit der Anweisung zurück an den Anfang bzw. zum Segno, dann ohne
         *   Wiederholungen bis „Fine“ – oder bis „To Coda“ und weiter bei „Coda“.
         */
        fun order(score: Score): List<Int> {
            val n = score.measures.size
            fun kindsAt(i: Int) = score.words.filter { it.measure == i }.map { it.kind }.toSet()
            val fine = score.words.firstOrNull { it.kind == WordKind.FINE }?.measure
            val jumps = jumps(score, fine)

            /** So viele Durchgänge hat der Abschnitt, dessen Wiederholungszeichen am Ende von Takt [end] steht. */
            fun passes(end: Int): Int {
                val m = score.measures[end]
                if (m.volta == 0) return maxOf(2, m.times)
                var a = end; var b = end
                while (a > 0 && score.measures[a - 1].volta != 0) a--
                while (b + 1 < n && score.measures[b + 1].volta != 0) b++
                return maxOf(2, (a..b).maxOf { score.measures[it].voltas.max() }, (a..b).maxOf { score.measures[it].times })
            }

            val out = mutableListOf<Int>()
            var i = 0
            var sectionStart = 0
            val repeated = mutableSetOf<Int>()       // Takte, an deren Ende schon wiederholt wurde
            val repeatedStarts = mutableSetOf<Int>() // Anfänge schon wiederholter Abschnitte
            var old = emptySet<Int>()                // dasselbe beim Sprung (D.C./D.S.): nicht noch einmal
            var oldStarts = emptySet<Int>()
            val useVolta = score.measures.any { it.repeatEnd }
            var pass = 1
            var passUntil = -1
            var jumped = false
            var next = 0                    // so viele Sprünge sind schon gemacht
            var active: Jump? = null        // Sprung, dessen Ende (Fine, Coda) noch aussteht
            // Klammergruppe, deren Wiederholung vor dem Sprung schon gespielt wurde
            fun oldVolta(i: Int) = old.any { r -> score.measures[r].volta != 0 && kotlin.math.abs(r - i) < 8 }
            /** Steht Takt [i] in einem Abschnitt, der noch einmal kommt? */
            fun again(i: Int, pass: Int): Boolean {
                val e = (i until n).firstOrNull { it > i && score.measures[it].repeatStart || score.measures[it].repeatEnd } ?: return false
                return score.measures[e].repeatEnd && (e == i || !score.measures[e].repeatStart) && pass < passes(e)
            }
            while (i < n) {
                val m = score.measures[i]
                if (m.volta == 0 && i > passUntil) pass = 1
                if (jumped && m.volta != 0 && oldVolta(i)) {
                    // nach D.C./D.S.: nur der letzte Schluss einer schon gespielten Klammergruppe
                    if ((i + 1 until minOf(n, i + 8)).any { score.measures[it].volta > m.volta }) { i++; continue }
                    // Klammer „1.“ ohne erkannte „2.“: Dahinter geht es ohne sie weiter
                    var e = i
                    while (e + 1 < n && !score.measures[e].repeatEnd && score.measures[e + 1].volta == m.volta) e++
                    if (score.measures[e].repeatEnd && m.volta == 1) { i++; continue }
                } else if (useVolta && m.volta != 0 && pass !in m.voltas) {
                    if (m.repeatEnd && i in repeated && pass >= passes(i)) sectionStart = i + 1
                    i++; continue
                }
                if (m.repeatStart && (!jumped || i !in oldStarts)) sectionStart = i
                out.add(i)
                if (out.size > 4000) break
                // Nach dem Sprung: bis Fine bzw. zur Coda
                val back = active
                if (back != null && !back.alCoda && fine != null && i == fine) break
                if (back != null && back.alCoda && back.toCoda != null && back.coda != null && i == back.toCoda && !(back.repeats && again(i, pass))) {
                    active = null; i = back.coda; continue
                }
                // Schon gespielte Wiederholungen nach dem Sprung nicht noch einmal – neue (z. B. in der Coda, die erst nach dem
                // Sprung erreicht wird) schon, sonst wären ihre Zeichen sinnlos (Summer Reggae T. 10–11)
                if (m.repeatEnd && pass < passes(i) && i !in old) {
                    repeated.add(i); repeatedStarts.add(sectionStart)
                    pass += 1; passUntil = i
                    i = sectionStart
                    continue
                }
                if (m.repeatEnd) sectionStart = i + 1
                val jump = jumps.getOrNull(next)
                if (jump != null && i == jump.at) {
                    next++; active = jump; jumped = true
                    old = if (jump.repeats) emptySet() else repeated.toSet(); oldStarts = if (jump.repeats) emptySet() else repeatedStarts.toSet()
                    if (jump.repeats) { repeated.clear(); repeatedStarts.clear(); sectionStart = jump.target }
                    pass = 1; passUntil = -1
                    i = jump.target
                    continue
                }
                i++
            }
            return out
        }

        /** Sprung D.C./D.S. am Ende von Takt [at]; mit Coda geht es von [toCoda] nach [coda]. */
        private class Jump(val at: Int, val target: Int, val alCoda: Boolean, val toCoda: Int?, val coda: Int?, val repeats: Boolean = false)

        /**
         * Die Sprünge eines Stücks der Reihe nach. Bei mehreren („D.S. al 𝄌1“, später „D.S. al 𝄌2“) gehört zu jedem sein eigenes Coda-Paar:
         * gleiche Nummer, ohne Nummern der Reihe nach (Ziel ist das erste Coda-Zeichen hinter dem Sprung).
         */
        private fun jumps(score: Score, fine: Int?): List<Jump> {
            val kinds = setOf(WordKind.DC, WordKind.DC_AL_CODA, WordKind.DS, WordKind.DS_AL_CODA)
            val words = score.words.sortedWith(compareBy({ it.measure }, { it.tick }))
            // je Takt einer; „al Coda“ sagt mehr als ein zweites, unvollständig gelesenes „D.S.“
            val marks = words.filter { it.kind in kinds }.groupBy { it.measure }.values.map { l -> l.firstOrNull { it.kind == WordKind.DS_AL_CODA || it.kind == WordKind.DC_AL_CODA } ?: l[0] }
            if (marks.isEmpty()) return emptyList()
            val segnos = words.filter { it.kind == WordKind.SEGNO }
            val codas = words.filter { it.kind == WordKind.CODA }
            // Absprung zur Coda: „To Coda“ als Wort, sonst das Coda-Zeichen (das andere steht über der Coda selbst). Ein Zeichen genau am
            // Taktanfang gehört zum Taktstrich davor.
            fun endOf(w: WordMark) = if (w.tick == 0 && w.measure > 0) w.measure - 1 else w.measure
            fun segnoOf(k: Int): Int? {
                if (marks[k].kind == WordKind.DC || marks[k].kind == WordKind.DC_AL_CODA) return 0
                val no = WordKind.jumpNumber(marks[k].text)
                val before = segnos.filter { it.measure <= marks[k].measure }
                if (no != null) before.firstOrNull { (WordKind.jumpNumber(it.text) ?: 1) == no }?.let { return it.measure }
                val nth = (0 until k).count { marks[it].kind == WordKind.DS || marks[it].kind == WordKind.DS_AL_CODA }
                return (before.getOrNull(nth) ?: before.lastOrNull() ?: segnos.firstOrNull())?.measure
            }
            if (marks.size == 1) {
                val m = marks[0]
                val toCodaWord = words.firstOrNull { it.kind == WordKind.TO_CODA }?.measure
                // „To Coda“ als Text ragt oft über den Taktstrich und landet am Anfang des Folgetakts – das Zeichen selbst
                // sitzt genauer über dem letzten Schlag und gilt, wenn beide nicht weiter als einen Takt auseinander liegen
                val toCodaSign = codas.takeIf { cm -> cm.map { it.measure }.distinct().size >= 2 }?.first()?.let(::endOf)
                val toCoda = if (toCodaSign != null && (toCodaWord == null || kotlin.math.abs(toCodaSign - toCodaWord) <= 1)) toCodaSign else toCodaWord
                val coda = codas.lastOrNull { toCoda == null || it.measure > toCoda }?.measure
                val target = (if (m.kind == WordKind.DS || m.kind == WordKind.DS_AL_CODA) segnos.firstOrNull()?.measure else 0) ?: return emptyList()
                // „D.S. al“ ohne gelesenes Zeichen: Gibt es kein Fine, aber Absprung und Coda, ist die Coda gemeint
                val al = m.kind == WordKind.DS_AL_CODA || m.kind == WordKind.DC_AL_CODA || fine == null && toCoda != null && coda != null && coda > m.measure
                // „D.C. al Coda“ und nur das Zeichen am Absprung gelesen: Was hinter der Anweisung kommt, ist die Coda
                val before = codas.firstOrNull { endOf(it) in target..m.measure }
                if (al && codas.none { it.measure > m.measure } && m.measure < score.measures.lastIndex && (toCoda != null || before != null)) {
                    return listOf(Jump(m.measure, target, true, toCoda ?: endOf(before!!), m.measure + 1, WordKind.withRepeats(m.text)))
                }
                return listOf(Jump(m.measure, target, al, toCoda, coda, WordKind.withRepeats(m.text)))
            }
            val goals = marks.mapIndexed { k, m ->
                val until = marks.getOrNull(k + 1)?.measure ?: Int.MAX_VALUE
                val after = codas.filter { it.measure > m.measure }
                WordKind.jumpNumber(m.text)?.let { no -> after.firstOrNull { WordKind.jumpNumber(it.text) == no } } ?: after.firstOrNull { it.measure <= until }
            }
            val leave = (codas.filter { it !in goals } + words.filter { it.kind == WordKind.TO_CODA && codas.none { c -> c !in goals && kotlin.math.abs(endOf(c) - it.measure) <= 1 } }).sortedWith(compareBy({ it.measure }, { it.tick }))
            return marks.indices.mapNotNull { k ->
                val target = segnoOf(k) ?: return@mapNotNull null
                val goal = goals[k]
                val no = WordKind.jumpNumber(marks[k].text) ?: goal?.let { WordKind.jumpNumber(it.text) }
                val open = leave.filter { it.measure >= target && it.measure <= marks[k].measure }
                val from = open.firstOrNull { no != null && WordKind.jumpNumber(it.text) == no } ?: open.getOrNull(if (open.size >= marks.size) k else 0)
                val al = marks[k].kind == WordKind.DS_AL_CODA || marks[k].kind == WordKind.DC_AL_CODA || fine == null && from != null && goal != null
                Jump(marks[k].measure, target, al, from?.let { if (it.kind == WordKind.TO_CODA) it.measure else endOf(it) }, goal?.measure, WordKind.withRepeats(marks[k].text))
            }
        }

        /** Tonabstand beim Tremolo: jeder Schrägbalken (und jeder Balken der Note selbst) halbiert, ab Vierteln gerechnet. */
        private fun tremoloStep(c: Chord): Int = (TPQ shr (c.strokes + c.type.beams).coerceIn(1, 4)).coerceAtLeast(TPQ / 12)

        /** Lauf vom ersten zum zweiten Akkord in der zweiten Hälfte der Note: Glissando über die weißen Tasten, Schleifer chromatisch. */
        private fun glide(from: Chord, to: Chord, kind: SpanKind, add: (Int, Int, Int) -> Unit) {
            val a = from.notes.maxOf { it.pitch.midi }; val b = to.notes.maxOf { it.pitch.midi }
            val run = (if (b > a) (a + 1 until b).toList() else (b + 1 until a).toList().reversed())
                .filter { kind == SpanKind.SLIDE || it % 12 in Pitch.STEP_SEMITONES }
            if (run.isEmpty()) return
            val room = if (kind == SpanKind.SLIDE) minOf(from.duration / 2, TPQ / 2) else from.duration * 2 / 3
            // sehr kurze Noten: nur so viele Töne, wie hörbar hineinpassen
            val n = minOf(run.size, (room / (TPQ / 24)).coerceAtLeast(1))
            val start = from.end - room
            for (k in 0 until n) add(start + room * k / n, start + room * (k + 1) / n, run[k * run.size / n])
        }

        /** Fermaten eines Takts: (von, bis, Verlängerung) – jede dehnt ihren Akkord etwa auf das Doppelte. */
        private fun holdsOf(m: Measure): List<Triple<Int, Int, Int>> {
            val raw = (m.chords.filter { Orn.FERMATA in it.orn && it.duration > 0 }
                .map { c -> Triple(c.start, c.end, c.duration.coerceIn(TPQ / 2, TPQ * 2).let { when { Orn.FERMATA_SHORT in c.orn -> it / 2; Orn.FERMATA_LONG in c.orn -> it * 3 / 2; else -> it } }) } +
                // Zäsur: kleine Pause am Ende der Note
                m.chords.filter { Orn.CAESURA in it.orn && Orn.FERMATA !in it.orn && it.duration > 0 }.map { Triple(maxOf(it.start, it.end - TPQ / 4), it.end, TPQ * 3 / 4) } +
                (if (m.barFermata) listOf(Triple(maxOf(0, m.length - TPQ / 4), m.length, TPQ)) else emptyList()))
                .sortedBy { it.first }
            val merged = mutableListOf<Triple<Int, Int, Int>>()
            for (h in raw) {
                val last = merged.lastOrNull()
                if (last != null && h.first < last.second) merged[merged.size - 1] = Triple(last.first, maxOf(last.second, h.second), maxOf(last.third, h.third))
                else merged.add(h)
            }
            return merged
        }

        /** Tempo relativ zum Grundtempo (1 = wie angegeben) an jeder notierten Stelle. */
        internal class TempoMap(score: Score) {
            private data class Seg(val s: Int, val e: Int, val f0: Float, val f1: Float)
            private val segs = mutableListOf<Seg>()
            private var tail = 1f

            init {
                val evs = score.words.filter { it.kind in setOf(WordKind.RIT, WordKind.ACCEL, WordKind.A_TEMPO, WordKind.TEMPO) }
                    .map { score.abs(it.measure, it.tick) to it }.sortedWith(compareBy({ it.first }, { it.second.bpm != null }))
                val total = score.measureStarts.last()
                // Wörter untereinander vergleichen („Allegro“ → „Andante“), Metronomzahlen mit dem Grundtempo
                val baseWord = evs.firstOrNull { it.second.kind == WordKind.TEMPO && it.first == 0 && WordKind.tempoOf(it.second.text) != null }?.second?.let { WordKind.tempoOf(it.text) } ?: score.tempo
                var f = 1f
                var stable = 1f
                var pos = 0
                for ((k, ev) in evs.withIndex()) {
                    val (p, w) = ev
                    if (p > pos) segs.add(Seg(pos, p, f, f))
                    pos = maxOf(pos, p)
                    when (w.kind) {
                        WordKind.TEMPO -> {
                            f = when {
                                w.beat != null && w.beatTo != null -> f * w.beatTo.quarters / w.beat.quarters
                                w.bpm != null && p == 0 -> 1f   // das Grundtempo selbst
                                w.bpm != null -> w.bpm / score.tempo.coerceAtLeast(1)
                                else -> WordKind.relativeOf(w.text)?.let { f * it } ?: WordKind.tempoOf(w.text)?.let { it.toFloat() / baseWord } ?: f
                            }
                            stable = f
                        }
                        WordKind.A_TEMPO -> { f = w.bpm?.let { it / score.tempo.coerceAtLeast(1) } ?: if (WordKind.isFirstTempo(w.text)) 1f else stable; stable = f }
                        else -> {
                            // rit./accel.: über höchstens zwei Takte gleitend, danach gehalten
                            val next = evs.drop(k + 1).firstOrNull()?.first ?: total
                            val dashes = if (w.untilMeasure >= 0) score.abs(w.untilMeasure, w.untilTick) - p else 0
                            val len = minOf(next - p, if (dashes > 0) dashes else score.measures.getOrNull(w.measure)?.length?.times(2) ?: (TPQ * 8)).coerceAtLeast(1)
                            val target = f * (1f + ((if (w.kind == WordKind.RIT) RIT_FACTOR else ACCEL_FACTOR) - 1f) * WordKind.amountOf(w.text))
                            segs.add(Seg(p, p + len, f, target))
                            pos = p + len
                            f = target
                        }
                    }
                }
                tail = f
                if (pos < total) segs.add(Seg(pos, total, f, f))
            }

            fun at(abs: Int): Float {
                for (s in segs) if (abs >= s.s && abs < s.e) {
                    return s.f0 + (s.f1 - s.f0) * (abs - s.s).toFloat() / (s.e - s.s)
                }
                return tail
            }
        }

        /** Zeitkarte eines Takts aus Tempo (je Schlag) und Fermaten. */
        private fun timeMap(score: Score, mi: Int, tempo: TempoMap): Pair<IntArray, IntArray> {
            val m = score.measures[mi]
            val beat = TPQ * 4 / m.beatType
            val holds = holdsOf(m)
            val cuts = sortedSetOf(0, m.length)
            var b = beat - Upbeat.offset(score.measures, mi) % beat; while (b < m.length) { cuts.add(b); b += beat }
            for ((s, e, _) in holds) { cuts.add(s.coerceIn(0, m.length)); cuts.add(e.coerceIn(0, m.length)) }
            val n = cuts.toIntArray()
            val p = IntArray(n.size)
            var acc = 0.0
            for (i in 0 until n.size - 1) {
                val a = n[i]; val e = n[i + 1]
                val f = tempo.at(score.abs(mi, a)).coerceIn(0.3f, 3f)
                var len = (e - a).toDouble()
                for ((hs, he, extra) in holds) if (a >= hs && e <= he && he > hs) len += extra.toDouble() * (e - a) / (he - hs)
                acc += len / f
                p[i + 1] = Math.round(acc).toInt()
            }
            return n to p
        }

        /** Lautstärke (Anschlagstärke) an jeder notierten Stelle: Dynamikzeichen plus Gabeln/cresc./dim. */
        internal class LevelMap(score: Score) {
            private data class Ev(val pos: Int, val level: Int?, val rampEnd: Int = 0, val cresc: Boolean = true)
            private val evs: List<Ev>
            private val deltas = HashMap<Int, Int>()

            init {
                val list = mutableListOf<Ev>()
                for (d in score.dynamics) d.level?.let { list.add(Ev(score.abs(d.measure, d.tick), it)) }
                val levelsPos = list.map { it.pos to it.level!! }.sortedBy { it.first }
                for (h in score.hairpins) {
                    val s = score.abs(h.measure, h.tick); val e = score.abs(h.endMeasure, h.endTick)
                    if (e > s) list.add(Ev(s, null, e, h.cresc))
                }
                for (w in score.words) if (w.kind == WordKind.CRESC || w.kind == WordKind.DIM) {
                    val s = score.abs(w.measure, w.tick)
                    // bis zum nächsten Dynamikzeichen (höchstens vier Takte), sonst zwei Takte
                    val bar = score.measures.getOrNull(w.measure)?.length ?: (TPQ * 4)
                    val next = levelsPos.firstOrNull { it.first > s }?.first?.takeIf { it - s <= 4 * bar }
                    val dashes = if (w.untilMeasure >= 0) score.abs(w.untilMeasure, w.untilTick).takeIf { it > s } else null
                    list.add(Ev(s, null, dashes ?: next ?: (s + 2 * bar), w.kind == WordKind.CRESC))
                }
                evs = list.sortedBy { it.pos }
                // Ziel jeder Gabel: das nächste Dynamikzeichen kurz nach ihrem Ende, sonst ±14
                var lvl = DynamicMark.LEVELS.getValue("mf")
                for ((i, ev) in evs.withIndex()) {
                    if (ev.level != null) { lvl = ev.level; continue }
                    val bar = TPQ * 4
                    val target = levelsPos.firstOrNull { it.first >= ev.pos && it.first <= ev.rampEnd + bar }?.second
                    val delta = if (target != null && (target > lvl) == ev.cresc && target != lvl) target - lvl else if (ev.cresc) 14 else -14
                    deltas[i] = delta
                    lvl = (lvl + delta).coerceIn(20, 118)
                }
            }

            fun at(abs: Int): Int {
                var lvl = DynamicMark.LEVELS.getValue("mf").toFloat()
                for ((i, ev) in evs.withIndex()) {
                    if (ev.pos > abs) break
                    if (ev.level != null) { lvl = ev.level.toFloat(); continue }
                    val d = deltas[i] ?: 0
                    val prog = if (abs >= ev.rampEnd) 1f else (abs - ev.pos).toFloat() / (ev.rampEnd - ev.pos)
                    lvl += d * prog
                }
                return lvl.toInt().coerceIn(20, 118)
            }
        }

        /**
         * „sim.“ (simile): Betonungen des Vortakts gelten in den folgenden Takten derselben Hand weiter –
         * solange der Rhythmus gleich bleibt und keine eigenen Zeichen stehen. Nur für die Wiedergabe.
         */
        fun applySimile(score: Score): Score {
            var s = score
            for (w in score.words.filter { it.kind == WordKind.SIM }) {
                fun arts(c: Chord) = c.accent || c.staccato || c.orn.any { it in setOf(Orn.TENUTO, Orn.STACCATISSIMO, Orn.MARCATO) }
                val staffChords = { mi: Int -> s.measures.getOrNull(mi)?.chords?.filter { it.staff == w.staff && !it.isRest } ?: emptyList() }
                val tm = if (staffChords(w.measure).any(::arts)) w.measure else w.measure - 1
                val template = staffChords(tm)
                if (template.none(::arts)) continue
                val onsets = template.map { it.start }.toSet()
                var k = tm + 1
                while (k < s.measures.size && k - tm <= 16) {
                    val cs = staffChords(k)
                    if (cs.isEmpty() || cs.any(::arts) || cs.map { it.start }.toSet() != onsets) break
                    val byStart = template.associateBy { it.start }
                    s = s.copy(measures = s.measures.mapIndexed { i, m ->
                        if (i != k) m else m.copy(chords = m.chords.map { c ->
                            val t = byStart[c.start]
                            if (c.staff != w.staff || c.isRest || t == null) c
                            else c.copy(accent = t.accent, staccato = t.staccato, orn = c.orn + t.orn.filter { it in setOf(Orn.TENUTO, Orn.STACCATISSIMO, Orn.MARCATO) })
                        })
                    })
                    k++
                }
            }
            return s
        }

        /**
         * Swing: Im geraden Achtelpaar klingt das zweite Achtel erst auf dem dritten Triolenachtel. Verschoben wird nur, was genau auf dem
         * Achtel (bzw. den Sechzehnteln dazwischen) liegt – Triolen bleiben, wo sie sind.
         */
        internal class Swing(private val score: Score) {
            private val marks = score.words.filter { it.kind == WordKind.SWING || it.kind == WordKind.STRAIGHT }.sortedBy { score.abs(it.measure, it.tick) }

            fun at(mi: Int, n: Int, lead: Int): Int {
                if (marks.isEmpty()) return n
                val w = marks.lastOrNull { score.abs(it.measure, it.tick) <= score.abs(mi, n) } ?: return n
                if (w.kind == WordKind.STRAIGHT || score.measures[mi].beatType != 4 && score.measures[mi].beatType != 2) return n
                val pair = if (WordKind.swings16(w.text)) TPQ / 2 else TPQ
                val r = Math.floorMod(n + lead, pair)
                return n + when (r) { pair / 2 -> pair / 6; pair / 4, pair * 3 / 4 -> pair / 12; else -> 0 }
            }
        }

        private fun before(m1: Int, t1: Int, m2: Int, t2: Int) = m1 < m2 || (m1 == m2 && t1 <= t2)

        fun build(original: Score, seed: Int = 7): Performance {
            val score = applySimile(original)
            val rnd = Random(seed)
            val notes = mutableListOf<PlayNote>()
            val timeline = mutableListOf<PlayedMeasure>()
            // Offene Haltebögen: (System, MIDI) -> Index in notes
            val openTies = HashMap<Pair<Int, Int>, Int>()
            val heldTies = HashMap<Pair<Int, Int>, HeldTie>()
            val tempo = TempoMap(score)
            val levels = LevelMap(score)
            val swing = Swing(score)
            // Bass unter dem Klavier; stehen Stimmen darüber, zählt er zur linken Hand (ein Knopf für alles Übrige)
            val low = score.below?.staff
            val punches = score.dynamics.filter { it.punch > 0 }
            // una corda: Bereiche (notiert, absolut), in denen leiser gespielt wird
            val corda = mutableListOf<IntRange>()
            run {
                var startUc: Int? = null
                for (w in score.words.sortedBy { score.abs(it.measure, it.tick) }) {
                    val p = score.abs(w.measure, w.tick)
                    if (w.kind == WordKind.UNA_CORDA && startUc == null) startUc = p
                    if (w.kind == WordKind.TRE_CORDE && startUc != null) { corda.add(startUc!! until p); startUc = null }
                }
                startUc?.let { corda.add(it until Int.MAX_VALUE) }
            }

            // „pizz.“ und Dämpfer gelten je Stimme, bis sie aufgehoben werden – am Klavier haben sie keine Bedeutung
            val owners = Divisi.owners(score)
            val techniques = if (score.ensemble == null && 1 in score.staves) emptyList() else
                score.words.filter { it.kind == WordKind.TECHNIQUE }.sortedBy { score.abs(it.measure, it.tick) }.map { Triple(score.abs(it.measure, it.tick), it.staff, it.text) }
            fun state(staff: Int, at: Int, of: (String) -> Boolean?) = techniques.lastOrNull { it.first <= at && it.second == staff && of(it.third) != null }?.let { of(it.third) } == true

            // Bindebögen: Akkorde innerhalb eines Bogens legato, letzter Ton etwas abgesetzt
            val legato = HashSet<Long>()
            val slurEnd = HashSet<Long>()
            for (sl in score.slurs) {
                val (mf, cf) = score.chordById(sl.from) ?: continue
                val (mt, ct) = score.chordById(sl.to) ?: continue
                if (!before(mf, cf.start, mt, ct.start)) continue
                for (mi in mf..mt) for (c in score.measures[mi].chords) {
                    if (c.staff != cf.staff) continue
                    if (before(mf, cf.start, mi, c.start) && before(mi, c.start, mt, ct.start)) {
                        if (c.id == ct.id || (mi == mt && c.start == ct.start)) slurEnd.add(c.id) else legato.add(c.id)
                    }
                }
            }
            legato.removeAll(slurEnd)

            // Trillerlinien und Glissandi: Akkord → Art bzw. Ziel
            val trilled = HashSet<Long>()
            val slides = HashMap<Long, Pair<Chord, SpanKind>>()
            for (sp in score.spans) {
                val (mf, cf) = score.chordById(sp.from) ?: continue
                val (mt, ct) = score.chordById(sp.to) ?: continue
                if (sp.kind != SpanKind.TRILL) { if (cf.notes.isNotEmpty() && ct.notes.isNotEmpty()) slides[cf.id] = ct to sp.kind; continue }
                // Die Linie trillert weiter, solange derselbe Ton gehalten wird
                val tones = cf.notes.map { it.pitch }
                for (mi in mf..mt) for (c in score.measures[mi].chords) if (c.staff == cf.staff && c.voice == cf.voice && c.notes.map { it.pitch } == tones &&
                    !before(mi, c.start, mf, cf.start) && !before(mt, ct.start, mi, c.start)) trilled.add(c.id)
            }

            var t = 0
            for (mi in order(score)) {
                val m = score.measures[mi]
                val partner = HashMap<Long, Chord>()   // Tremolo zwischen zwei Akkorden
                for (c in m.chords) if (Orn.TREMOLO_TO in c.orn) m.chords.firstOrNull { it.staff == c.staff && it.voice == c.voice && it.start == c.end && Orn.TREMOLO_FROM in it.orn }?.let { partner[c.id] = it }
                val second = partner.values.map { it.id }.toSet()
                val beatTicks = TPQ * 4 / m.beatType
                val groupStarts = m.groupStarts
                val (nPts, pPts) = timeMap(score, mi, tempo)
                val lead = Upbeat.offset(score.measures, mi)
                val pm = PlayedMeasure(mi, t, pPts.last(), beatTicks, nPts, pPts, lead, m.full)
                timeline.add(pm)
                fun at(n: Int) = t + pm.toPlayed(swing.at(mi, n, lead))
                /** Welcher der beiden Stimmen einer Zeile der Ton gehört; Vorschläge gehen mit dem obersten Ton. */
                fun partOf(c: Chord, n: Note?): Int = owners[c.id]?.let { w -> w.getOrNull(if (n == null) 0 else c.notes.indexOfFirst { it === n }) ?: w.maxOrNull() } ?: 0
                fun add(start: Int, end: Int, midi: Int, vel: Int, c: Chord, n: Note? = null): Int {
                    val s = at(start).coerceAtLeast(0)
                    notes.add(PlayNote(s, (at(end) - s).coerceAtLeast(TPQ / 12), midi, vel.coerceIn(16, 127), if (score.grand) c.staff % 2 else if (c.staff == low && score.third != Third.PEDAL && score.third != Third.BASS) 1 else c.staff, c.id,
                        cents = (n?.micro ?: 0) * 50, drum = n != null && n.drum > 0, part = partOf(c, n)))
                    return notes.size - 1
                }
                for (c in m.chords.sortedBy { it.start }) {
                    if (c.isRest || c.id in second) continue
                    val hit = c.notes.any { it.drum > 0 }
                    // Vorschläge auf der Trommel („Flam“): dasselbe Instrument wie an dieser Stelle üblich
                    fun grace(s: Int, e: Int, p: Pitch, v: Int) = if (hit) Drums.at(p.diatonic, Head.NORMAL).let { add(s, e, it, v, c, Note(p, drum = it)) } else add(s, e, p.midi, v, c)
                    val absPos = score.abs(mi, c.start)
                    val onBeatOne = c.start + lead == 0
                    val onBeat = (c.start + lead) % beatTicks == 0
                    var base = levels.at(absPos)
                    if (c.level > 0) base = c.level       // jede Stimme hat ihr eigenes Zeichen, Schwerpunkte gibt es dort nicht
                    else if (onBeatOne) base += 8 else if (if (groupStarts.isEmpty()) onBeat else c.start + lead in groupStarts) base += 3 else base -= 4
                    if (c.accent) base += 20
                    if (Orn.MARCATO in c.orn) base += 6
                    base += punches.filter { it.measure == mi && it.tick == c.start }
                        .let { ps -> ps.filter { it.staff == c.staff }.ifEmpty { ps } }.maxOfOrNull { it.punch } ?: 0
                    if (corda.any { absPos in it }) base -= 12
                    val pizz = techniques.isNotEmpty() && state(c.staff, absPos, WordKind::plucked)
                    if (techniques.isNotEmpty() && state(c.staff, absPos, WordKind::muted)) base -= 12
                    // Begleitung (linke Hand) etwas zurücknehmen, Melodie tragen lassen.
                    if (!score.grand && (c.staff == 1 || c.staff == low)) base -= 7
                    val factor = when {
                        Orn.STACCATISSIMO in c.orn -> 0.3
                        c.staccato -> 0.45
                        Orn.BREATH in c.orn -> 0.75
                        Orn.MARCATO in c.orn -> 0.85
                        c.id in slurEnd -> 0.88
                        Orn.TENUTO in c.orn -> 1.0
                        c.id in legato -> 1.0
                        else -> 0.96
                    }
                    val overlap = if (c.id in legato && !c.staccato) TPQ / 12 else 0
                    val soundEnd = c.start + (if (pizz) minOf(c.duration * 3 / 4, TPQ / 4) else (c.duration * factor).toInt() + overlap).coerceAtLeast(TPQ / 12)

                    partner[c.id]?.let { o ->
                        // schneller Wechsel zwischen beiden Akkorden über ihre gemeinsame Dauer
                        val step = tremoloStep(c).coerceAtMost(c.duration)
                        val n = ((o.end - c.start) / step).coerceAtLeast(2)
                        for (k in 0 until n) for (x in (if (k % 2 == 0) c else o).notes) add(c.start + k * step, c.start + (k + 1) * step, x.key, base + (if (k == 0) 0 else -6) + rnd.nextInt(-2, 3), if (k % 2 == 0) c else o, x)
                    }
                    if (c.id in partner) continue

                    // Vorschläge: durchgestrichen ganz kurz vor dem Schlag; ein einzelner ohne Strich nimmt der Hauptnote seinen Wert weg
                    val before = c.graces.filter { !it.after }
                    val long = before.singleOrNull()?.takeIf { !it.slash && it.type.ticks >= TPQ / 2 && c.duration > TPQ / 4 }
                    val late = if (long == null) 0 else minOf(long.type.ticks, if (c.dots > 0) c.duration * 2 / 3 else c.duration / 2)
                    if (long != null) for (p in long.notes) grace(c.start, c.start + late, p, base)
                    else before.forEachIndexed { k, g ->
                        val gs = c.start - (before.size - k) * TPQ / 12
                        for (p in g.notes) grace(gs, gs + TPQ / 12, p, base - 10)
                    }
                    // Nachschläge: am Ende der Note, unmittelbar vor der nächsten
                    val after = c.graces.filter { it.after }
                    val afterStep = if (after.isEmpty()) 0 else minOf(TPQ / 8, c.duration / 2 / after.size)
                    after.forEachIndexed { k, g -> for (p in g.notes) (c.end - (after.size - k) * afterStep).let { s -> grace(s, s + afterStep, p, base - 8) } }
                    val mainEnd = if (after.isEmpty()) soundEnd else minOf(soundEnd, c.end - after.size * afterStep)
                    slides[c.id]?.let { (target, kind) -> glide(c, target, kind) { s, e, midi -> add(s, e, midi, base - 12, c) } }

                    val top = c.notes.maxByOrNull { it.pitch.midi }
                    val sorted = c.notes.sortedBy { it.pitch.midi }
                    val roll = if (Orn.ARPEGGIO in c.orn) minOf(TPQ / 8, (c.duration / 2) / maxOf(1, sorted.size)) else 0
                    for (n in Cluster.fill(c.notes)) {
                        // Schrägköpfe geben nur den Rhythmus an, ihre Lage ist keine Tonhöhe
                        if (n.head == Head.SLASH) continue
                        val vel = base + rnd.nextInt(-3, 4) - (if (n.head == Head.CROSS && n.drum == 0) 18 else 0) - (if (n.head == Head.CLUSTER) 12 else 0)
                        val key = c.staff to n.sound
                        val tied = openTies[key]
                        // Steht der gehaltene Ton in zwei Stimmen, gehören beide Köpfe zu dem einen klingenden Ton
                        val twin = heldTies[key]?.takeIf { it.at == at(c.start) }
                        val sounding = tied ?: twin?.note
                        // Ein übergebundenes Tremolo wird weitergeschlagen, nicht ausgehalten
                        val rolls = Orn.TREMOLO in c.orn && c.duration >= 2 * tremoloStep(c)
                        if (n.tieStop && sounding != null && rolls) { openTies.remove(key); heldTies.remove(key) }
                        else if (n.tieStop && sounding != null) {
                            val prev = notes[sounding]
                            notes[sounding] = prev.copy(length = maxOf(prev.length, at(soundEnd) - prev.tick), part = prev.part or partOf(c, n))
                            val goesOn = n.tieStart || twin?.goesOn == true
                            if (goesOn) openTies[key] = sounding else openTies.remove(key)
                            heldTies[key] = HeldTie(sounding, at(c.start), goesOn)
                            continue
                        }
                        val rank = sorted.indexOf(n).coerceAtLeast(0)
                        val start = c.start + late + roll * (if (Orn.ARPEGGIO_DOWN in c.orn) sorted.size - 1 - rank else rank)
                        // Kreuzköpfe: gedämpft oder gesprochen – leise und kurz
                        val soundEnd = maxOf(if (n.head == Head.CROSS && n.drum == 0 && !n.tieStart) minOf(mainEnd, start + TPQ / 6) else mainEnd, start + TPQ / 24)
                        val upper = n.pitch.shiftDiatonic(1).let { it.copy(alter = c.ornAbove ?: keyAlter(m.fifths, it.step)) }.midi
                        val lower = n.pitch.shiftDiatonic(-1).let { it.copy(alter = c.ornBelow ?: keyAlter(m.fifths, it.step)) }.midi
                        val main = n.key
                        // Auf der Trommel ist ein Triller ein Wirbel; Verzierungen mit Nebennoten gibt es dort nicht
                        val orn = if (n !== top) emptySet() else if (n.drum > 0) c.orn.intersect(setOf(Orn.TRILL)) else c.orn
                        val step = if (c.duration >= TPQ / 2) TPQ / 8 else TPQ / 12
                        val figure: List<Int>? = when {
                            (Orn.TRILL in orn || n === top && c.id in trilled) && c.duration >= 2 * step -> {
                                val count = (soundEnd - start) / step
                                List(count.coerceAtLeast(2)) { if (it % 2 == 0 || n.drum > 0) main else upper }
                            }
                            Orn.MORDENT in orn -> if (Orn.PRALL_LONG in orn) listOf(main, lower, main, lower, main) else listOf(main, lower, main)
                            Orn.PRALL in orn -> if (Orn.PRALL_LONG in orn) listOf(main, upper, main, upper, main) else listOf(main, upper, main)
                            Orn.SCHLEIFER in orn -> listOf(n.pitch.shiftDiatonic(-2).let { it.copy(alter = keyAlter(m.fifths, it.step)) }.midi, lower, main)
                            Orn.TURN in orn -> listOf(upper, main, lower, main)
                            Orn.TURN_INV in orn -> listOf(lower, main, upper, main)
                            Orn.TREMOLO in c.orn && c.duration >= 2 * tremoloStep(c) -> tremoloStep(c).let { d -> List(((soundEnd - start + d / 2) / d).coerceAtLeast(2)) { main } }
                            else -> null
                        }
                        if (figure != null) {
                            // Verzierung ausspielen; der letzte Ton hält bis zum Ende
                            val turnStep = if (Orn.TURN in orn || Orn.TURN_INV in orn) minOf(step, (soundEnd - start) / 4).coerceAtLeast(1) else if (Orn.TREMOLO in c.orn && Orn.TRILL !in orn) tremoloStep(c) else minOf(step, ((soundEnd - start) / figure.size).coerceAtLeast(1))
                            var s = start
                            figure.forEachIndexed { k, midi ->
                                val last = k == figure.size - 1
                                val e = if (last) soundEnd else minOf(s + turnStep, soundEnd)
                                val idx = add(s, e, midi, if (k == 0) vel else vel - 8, c, n)
                                if (last && n.tieStart) openTies[key] = idx
                                s = e
                            }
                            continue
                        }
                        val idx = add(start, soundEnd, main, vel, c, n)
                        // Bogen ins Leere: Der Ton klingt weiter, als er notiert ist
                        if (Orn.LET_RING in c.orn) notes[idx] = notes[idx].let { it.copy(length = it.length + 2 * TPQ) }
                        if (n.tieStart) openTies[key] = idx
                    }
                }
                t += pm.length
            }
            // Einklang zweier Stimmen ist eine Taste: Sie klingt so lange wie die längere (sonst schneidet die kürzere sie ab)
            for (same in notes.indices.groupBy { Triple(notes[it].tick, notes[it].staff, notes[it].midi * 100 + notes[it].cents) }.values) {
                if (same.size < 2) continue
                val longest = same.maxOf { notes[it].length }
                for (i in same) notes[i] = notes[i].copy(length = longest)
            }
            notes.sortBy { it.tick }
            val marks = AutoPedal.fill(score)
            val pedals = timeline.flatMap { pm ->
                marks.filter { it.measure == pm.measureIndex }.map { PlayPedal(pm.tick + pm.toPlayed(it.tick), it.type) }
            }.sortedBy { it.tick }
            return Performance(notes, timeline, pedals)
        }
    }
}
