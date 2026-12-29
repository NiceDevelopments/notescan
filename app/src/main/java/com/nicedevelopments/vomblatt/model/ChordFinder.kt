package com.nicedevelopments.vomblatt.model

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Akkorde aus den Noten bestimmen. Auf dieselben Töne passen oft mehrere Akkorde (C–E: C-Dur oder a-Moll); entschieden wird wie
 * beim Begleiten nach Gehör, für das ganze Stück auf einmal:
 *  - **Töne:** Anteil der klingenden Zeit, der zum Akkord gehört. Lange Töne und solche auf dem Schlag zählen mehr als Durchgänge.
 *  - **Bass:** Der tiefste Ton ist meist der Grundton, sonst steht er hinter dem Schrägstrich („C/E“).
 *  - **Tonart:** Leitereigene Akkorde zuerst, dann Zwischendominanten, alles andere nur, wenn die Töne es verlangen.
 *  - **Umfeld:** Wechsel am liebsten auf der Eins, dann zur Taktmitte; Quintfälle (G7 → C) und ein Schluss auf dem Grundakkord.
 * Bei einstimmigen Melodien ist das Ergebnis ein Vorschlag zum Begleiten: wenige Wechsel, vor allem Haupt- und Nebendreiklänge.
 */
object ChordFinder {
    /** Akkordart: Halbtöne über dem Grundton, Abzug für die Seltenheit, Töne, die wirklich klingen müssen. */
    private class Kind(val suffix: String, val tones: IntArray, val cost: Float, val must: IntArray = IntArray(0), val minor: Boolean = false) {
        val has = BooleanArray(12).also { a -> tones.forEach { a[it] = true } }
        val third = tones.firstOrNull { it == 3 || it == 4 }
        /** Farbton über dem Dreiklang (Septime, Sexte, Vorhalt): zählt nur, wenn er so präsent ist wie die anderen Akkordtöne. */
        val color = if (tones.size == 4) tones[3] else if (third == null) tones[1] else null
    }

    private val KINDS = listOf(
        Kind("", intArrayOf(0, 4, 7), 0f),
        Kind("m", intArrayOf(0, 3, 7), 0f, minor = true),
        Kind("7", intArrayOf(0, 4, 7, 10), 0.08f, intArrayOf(10)),
        Kind("maj7", intArrayOf(0, 4, 7, 11), 0.14f, intArrayOf(4, 11)),
        Kind("m7", intArrayOf(0, 3, 7, 10), 0.08f, intArrayOf(3, 10), minor = true),
        Kind("6", intArrayOf(0, 4, 7, 9), 0.26f, intArrayOf(0, 4, 7, 9)),
        Kind("m6", intArrayOf(0, 3, 7, 9), 0.24f, intArrayOf(0, 3, 7, 9), minor = true),
        Kind("sus4", intArrayOf(0, 5, 7), 0.2f, intArrayOf(0, 5, 7)),
        Kind("sus2", intArrayOf(0, 2, 7), 0.2f, intArrayOf(0, 2, 7)),
        Kind("dim", intArrayOf(0, 3, 6), 0.1f, intArrayOf(0, 3, 6)),
        Kind("dim7", intArrayOf(0, 3, 6, 9), 0.1f, intArrayOf(0, 3, 6, 9)),
        Kind("m7b5", intArrayOf(0, 3, 6, 10), 0.12f, intArrayOf(0, 3, 6, 10)),
        Kind("aug", intArrayOf(0, 4, 8), 0.2f, intArrayOf(0, 4, 8)),
    )

    private class Tone(val pitch: Pitch, val from: Int, val to: Int, val weight: Float, val low: Boolean) { val pc = Math.floorMod(pitch.midi, 12) }
    private class Key(val fifths: Int, val minor: Boolean) {
        val tonic = Math.floorMod(7 * fifths + if (minor) 9 else 0, 12)
        /** Leitereigene Töne (Vorzeichen). */
        val scale = BooleanArray(12).also { a -> intArrayOf(0, 2, 4, 5, 7, 9, 11).forEach { a[Math.floorMod(7 * fifths + it, 12)] = true } }
    }
    /** Abschnitt innerhalb eines Takts mit seinen besten Akkorden. */
    private class Part(val measure: Int, val from: Int, val to: Int, val picks: List<Pick>)
    private class Pick(val root: Int, val kind: Kind, val score: Float)

    fun possible(score: Score) = score.measures.any { m -> m.chords.any { c -> c.notes.any { it.drum == 0 } } }

    /** Akkordsymbole aus den Noten, an den Stellen, an denen sie wechseln. */
    fun find(score: Score): List<ChordSymbol> {
        val measures = score.measures
        if (!possible(score)) return emptyList()
        val tones = tones(score)
        // nur eine Melodie: fast immer klingt nur ein Ton auf einmal, und eine linke Hand spielt höchstens dasselbe in Oktaven
        val low = tones.flatMap { l -> l.filter { it.low }.map { b -> l.any { !it.low && it.from == b.from && it.pc == b.pc } } }
        val at = tones.flatMap { l -> l.map { it.from }.distinct().map { t -> l.filter { it.from <= t && it.to > t }.map { it.pc }.distinct().size } }
        val melody = at.average() < 1.25 && low.count { !it } <= low.size / 5
        val keys = keys(score)

        // Zustand: Akkord am Ende des bisher gelesenen Stücks → beste Summe und Weg dorthin
        class Way(val pick: Pick, val part: Part, val sum: Float, val back: Way?)
        var ways = emptyList<Way>()
        val lastSounding = measures.indices.last { m -> tones[m].isNotEmpty() }
        for ((mi, m) in measures.withIndex()) {
            val here = tones[mi]
            if (here.isEmpty()) continue
            val lead = m.full - m.length
            // Auftakt ohne Begleitung: der erste Akkord steht auf der ersten Eins
            if (mi == 0 && lead > 0 && here.none { it.low }) continue
            val compound = m.beatType == 8 && m.beats % 3 == 0
            val beat = if (compound) TPQ * 3 / 2 else if (m.beatType >= 8) m.full else TPQ
            val cuts = (listOf(0) + (beat until m.full step beat).map { it - lead }.filter { it in 1 until m.length } + m.length).distinct()
            val ends = arrayOfNulls<List<Way>>(cuts.size)
            ends[0] = ways
            for (j in 1 until cuts.size) {
                val reached = HashMap<Int, Way>()
                for (i in 0 until j) {
                    val before = ends[i]!!
                    if (i > 0 && before.isEmpty()) continue
                    val part = part(score, mi, cuts[i], cuts[j], here, keys[mi], melody, low.isNotEmpty()) ?: continue
                    // Wechsel mitten im Takt kosten, je unbetonter die Stelle, desto mehr
                    val p = cuts[i] + lead
                    val change = when {
                        p == 0 || i == 0 -> 0.22f
                        2 * p == m.full -> 0.55f
                        else -> 1.05f
                    } * if (!melody) 1f else if (p == 0 || i == 0) 1f else 2.5f
                    val end = mi == lastSounding && j == cuts.lastIndex
                    for (pick in part.picks) {
                        val own = pick.score + if (end && pick.root == keys[mi].tonic) 0.35f else 0f
                        val best = before.maxByOrNull { it.sum + link(it.pick, pick, change, melody) }
                        // ein geteilter Abschnitt mit demselben Akkord ist nie besser als der ganze
                        val sum = (best?.let { it.sum + link(it.pick, pick, change, melody) } ?: 0f) + own - if (i > 0) 0.02f else 0f
                        val id = pick.root * 32 + KINDS.indexOf(pick.kind)
                        if ((reached[id]?.sum ?: -Float.MAX_VALUE) < sum) reached[id] = Way(pick, part, sum, best)
                    }
                }
                ends[j] = reached.values.sortedByDescending { it.sum }.take(24)
            }
            ends.last()!!.let { if (it.isNotEmpty()) ways = it }
        }
        // derselbe Akkord über mehrere Abschnitte eines Takts ist ein Abschnitt
        class Stay(val pick: Pick, val part: Part)
        val chain = ArrayList<Stay>()
        for (w in generateSequence(ways.maxByOrNull { it.sum }) { it.back }.toList().asReversed()) {
            val last = chain.lastOrNull()
            if (last != null && last.part.measure == w.part.measure && last.pick.root == w.pick.root && last.pick.kind === w.pick.kind)
                chain[chain.lastIndex] = Stay(last.pick, Part(last.part.measure, last.part.from, w.part.to, emptyList()))
            else chain.add(Stay(w.pick, w.part))
        }

        val out = ArrayList<ChordSymbol>()
        var prev: Pick? = null
        for (w in chain) {
            val here = tones[w.part.measure].filter { it.from < w.part.to && it.to > w.part.from }
            val same = prev != null && prev.root == w.pick.root && prev.kind.minor == w.pick.kind.minor
            val text = name(w.pick.root, here, keys[w.part.measure]) + w.pick.kind.suffix +
                ((if (melody) null else slash(w.pick, w.part, here, same))?.let { "/" + name(it, here, keys[w.part.measure]) } ?: "")
            if (out.lastOrNull()?.text != text) out.add(ChordSymbol(w.part.measure, w.part.from, text))
            // Der Bass geht unter dem liegenden Akkord einen Schritt weiter: „Am“ → „Am/G“, „F“ → „F/G“
            if (!melody) passing(w.pick, w.part, here)?.let { (tick, pc) ->
                val color = w.pick.kind.color?.let { (w.pick.root + it) % 12 }
                val plain = name(w.pick.root, here, keys[w.part.measure]) + if (w.pick.kind.has[6]) w.pick.kind.suffix else if (w.pick.kind.minor) "m" else ""
                if (color == pc) {
                    // schon als Septakkord benannt; liegt die Septime nur im Bass, heißt er davor schlicht „Am“
                    if (here.any { it.pc == pc && it.from < tick }) return@let
                    out.removeAt(out.lastIndex)
                    if (out.lastOrNull()?.text != plain) out.add(ChordSymbol(w.part.measure, w.part.from, plain))
                }
                out.add(ChordSymbol(w.part.measure, tick, plain + "/" + name(pc, here, keys[w.part.measure])))
            }
            prev = w.pick
        }
        return out
    }

    private fun link(a: Pick, b: Pick, change: Float, melody: Boolean): Float = when {
        a.root == b.root && a.kind === b.kind -> 0f
        // C → C7: derselbe Akkord bekommt eine Farbe
        a.root == b.root && a.kind.minor == b.kind.minor -> -change * if (a.kind.tones.size > b.kind.tones.size) 2f else 1.5f
        // Dur und Moll über demselben Grundton wechseln selten
        a.root == b.root -> -change * 2f
        else -> -change + if (Math.floorMod(a.root - b.root, 12) == 7 && !a.kind.minor) (if (melody) 0.45f else 0.12f) else if (Math.floorMod(a.root - b.root, 12) == 7) 0.05f else 0f
    }

    private fun tones(score: Score): List<List<Tone>> {
        val out = List(score.measures.size) { ArrayList<Tone>() }
        for ((mi, m) in score.measures.withIndex()) for (c in m.chords) for (n in c.notes) {
            if (n.drum > 0) continue
            val lead = m.full - m.length
            val onBeat = (c.start + lead) % TPQ == 0
            // Durchgänge neben dem Schlag und verzierende Gesangsnoten zählen weniger
            val w = (if (c.staff >= 2 && c.staff !in score.bassStaves && 1 in score.staves) 0.5f else 1f) * (if (onBeat || c.duration >= TPQ) 1f else 0.7f)
            out[mi].add(Tone(n.pitch, c.start, minOf(c.end, m.length).coerceAtLeast(c.start + 1), w, c.staff in score.bassStaves))
        }
        return out
    }

    /** Tonart je Takt; Dur oder Moll wird für jeden Abschnitt mit gleichen Vorzeichen eigens bestimmt. */
    private fun keys(score: Score): List<Key> {
        val out = ArrayList<Key>()
        var i = 0
        while (i < score.measures.size) {
            val f = score.measures[i].fifths
            var j = i
            while (j < score.measures.size && score.measures[j].fifths == f) j++
            val k = Key(f, if (i == 0) score.minor else KeyMode.isMinor(score.copy(measures = score.measures.subList(i, j))))
            repeat(j - i) { out.add(k) }
            i = j
        }
        return out
    }

    private fun part(score: Score, mi: Int, from: Int, to: Int, all: List<Tone>, key: Key, melody: Boolean, leftHand: Boolean): Part? {
        val here = all.filter { it.from < to && it.to > from }
        if (here.isEmpty()) return null
        val time = FloatArray(12)
        for (t in here) time[t.pc] += t.weight * (minOf(t.to, to) - maxOf(t.from, from))
        // derselbe Ton in mehreren Lagen soll die anderen nicht erdrücken
        for (k in 0 until 12) time[k] = sqrt(time[k] / TPQ)
        val sum = time.sum().coerceAtLeast(0.01f)
        val share = FloatArray(12) { time[it] / sum }
        val bass = bassOf(here, from)?.pc
        // Pausiert die linke Hand, sagt der tiefste Ton der rechten wenig, und der Grundton kann gut fehlen
        val noBass = leftHand && here.none { it.low }
        val beats = (to - from).toFloat() / TPQ
        val picks = ArrayList<Pick>()
        for (root in 0 until 12) for (kind in KINDS) {
            if (melody && kind.suffix !in PLAIN) continue
            fun at(iv: Int) = share[(root + iv) % 12]
            if (melody && kind.suffix == "7" && Math.floorMod(root - key.tonic, 12) != 7) continue
            if (!melody && kind.must.any { at(it) < 0.06f }) continue
            // Durchgangstöne färben den Akkord nicht: Der Farbton muss mindestens halb so lange klingen wie die übrigen Töne (die Septime der
            // Dominante kürzer, dort gehört sie dazu)
            if (!melody && kind.color != null && !kind.has[6]) {
                val others = kind.tones.filter { it != kind.color }.map { time[(root + it) % 12] }.filter { it > 0f }
                if (others.isEmpty() || time[(root + kind.color) % 12] < (if (kind.suffix == "7" && Math.floorMod(root - key.tonic, 12) == 7) 0.5f else 0.72f) * others.average()) continue
                // Vorhalte und Sexten nur über ihrem Grundton – sonst ist es ein anderer Akkord
                if ((kind.third == null || kind.color == 9) && bass != root) continue
                if (kind.color == 9 && here.none { it.pc == (root + 9) % 12 && it.from < from + TPQ }) continue
            }
            // Umkehrung nur mit gehörter Terz: Ein einzelnes A über liegendem G ist kein „A7/G“
            if (!melody && !noBass && bass != null && bass != root && kind.third != null && at(kind.third) == 0f) continue
            var fit = 0f
            for (iv in 0 until 12) fit += if (kind.has[iv]) at(iv) else -1.1f * at(iv)
            if (at(0) == 0f) fit -= if (melody) 0.05f else if (noBass) 0.08f else 0.3f
            if (kind.third != null && at(kind.third) == 0f) fit -= if (melody) 0.08f else 0.16f
            if (at(7) == 0f && kind.has[7]) fit -= 0.05f
            if (!melody && !noBass && bass != null) fit += when (val iv = Math.floorMod(bass - root, 12)) {
                0 -> 0.32f
                3, 4 -> if (!kind.has[iv]) -0.3f else if (kind.suffix == "m7") -0.1f else 0.08f // „Gm7/Bb“ ist meist B♭6
                7 -> 0.06f
                2 -> if (kind.suffix.isEmpty()) 0.8f * at(iv) else -0.3f // „F/G“: Subdominante über der Dominante
                else -> if (kind.has[iv]) 0f else -0.3f
            }
            fit -= kind.cost + unusual(root, kind, key) * if (melody) 4f else 1f
            picks.add(Pick(root, kind, fit * beats))
        }
        return Part(mi, from, to, picks.sortedByDescending { it.score }.take(14))
    }

    private val PLAIN = setOf("", "m", "7")

    /** Wie fremd ein Akkord in der Tonart ist (0 = Grundakkord). */
    private fun unusual(root: Int, kind: Kind, key: Key): Float {
        val degree = Math.floorMod(root - key.tonic, 12)
        val own = kind.tones.all { key.scale[(root + it) % 12] }
        if (key.minor && degree == 7 && !kind.minor && kind.third == 4 && !kind.has[8] && !kind.has[11] && !kind.has[9]) return 0.02f // Dominante in Moll
        if (own) return if (key.minor) when (degree) { 0 -> 0f; 5 -> 0.04f; 7 -> 0.1f; 3, 8, 10 -> 0.04f; else -> 0.1f }
        else when (degree) { 0 -> 0f; 5, 7 -> 0.02f; 9 -> 0.03f; 2 -> 0.05f; 4 -> 0.09f; else -> 0.12f }
        // C7 in C-Dur, G7 über Auflösungszeichen: Zwischendominante zu einem leitereigenen Akkord
        if (kind.third == 4 && !kind.has[8] && key.scale[root] && key.scale[(root + 5) % 12]) return 0.14f
        if (kind.suffix == "dim7") return 0.14f
        return 0.28f
    }

    /** Tiefster Ton am Anfang des Abschnitts – sonst der erste, der danach kommt. */
    private fun bassOf(here: List<Tone>, from: Int): Tone? {
        val start = here.filter { it.from <= from }.ifEmpty { val f = here.minOf { it.from }; here.filter { it.from == f } }
        return start.minByOrNull { it.pitch.midi }
    }

    /** Basston für den Schrägstrich oder null. */
    private fun slash(pick: Pick, part: Part, here: List<Tone>, same: Boolean): Int? {
        if (here.none { it.low }) return null
        val bass = bassOf(here, part.from) ?: return null
        if (!bass.low || bass.pc == pick.root) return null
        // Wechselbass: Der Grundton kommt gleich darunter oder ebenso tief – dann ist es keine Umkehrung
        if (here.any { it.low && it.pc == pick.root && it.pitch.midi <= bass.pitch.midi + 5 }) return null
        // bei gleichem Akkord ist ein neu angeschlagener Quintbass nur Wechselbass
        if (same && bass.from >= part.from && Math.floorMod(bass.pc - pick.root, 12) == 7) return null
        return bass.pc
    }

    private fun passing(pick: Pick, part: Part, here: List<Tone>): Pair<Int, Int>? {
        val low = here.filter { it.low && it.from >= part.from }.groupBy { it.from }.toSortedMap().values.map { l -> l.minBy { it.pitch.midi } }
        for ((a, b) in low.zipWithNext()) {
            val iv = Math.floorMod(b.pc - pick.root, 12)
            if (b.from % TPQ == 0 && b.to - b.from >= TPQ && abs(a.pitch.midi - b.pitch.midi) in 1..2 && iv != 0 && iv != pick.kind.third && iv != 7 && (iv != 9 || pick.kind.minor)) return b.from to b.pc
        }
        return null
    }

    /** Grundton so geschrieben, wie er in den Noten steht, sonst so, wie es zur Tonart passt. */
    private fun name(pc: Int, here: List<Tone>, key: Key): String {
        val seen = here.filter { it.pc == pc && abs(it.pitch.alter) <= 1 }.groupingBy { it.pitch.step to it.pitch.alter }.eachCount().maxByOrNull { it.value }?.key
        val (step, alter) = seen ?: (0..6).map { it to keyAlter(key.fifths, it) }.firstOrNull { (s, a) -> Math.floorMod(Pitch.STEP_SEMITONES[s] + a, 12) == pc }
            ?: Pitch.fromMidi(60 + pc, key.fifths < 0).let { it.step to it.alter }
        return Pitch.STEP_LETTERS[step] + when (alter) { -1 -> "b"; 1 -> "#"; else -> "" }
    }
}
