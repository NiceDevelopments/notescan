package com.nicedevelopments.vomblatt.model

/**
 * Begleitung aus den gedruckten Akkordsymbolen – ohne solche aus den Akkorden, die [ChordFinder] in den Noten findet: ein
 * Akkordinstrument mit einem Muster passend zur Taktart, dazu ein ruhiger Bass. Vor dem ersten Akkordsymbol schweigt sie; ein Akkord gilt bis zum nächsten.
 */
object Accompaniment {
    /** Akkord als Tonklassen: Grundton, Basston, Töne über dem Grundton (Halbtöne) – [must] davon dürfen nicht fehlen. */
    class Harmony(val root: Int, val bass: Int, val tones: Set<Int>, val must: Set<Int>)

    /** „N.C.“: kein Akkord */
    private val SILENT = Harmony(0, 0, emptySet(), emptySet())

    private val SYMBOL = Regex("""^([A-H])([b#])?(mmaj|m(?!aj)|maj|min|dim|aug|sus|add|\+|°|ø)?(\d{1,2})?((?:(?:sus|add|b|#)\d{1,2})*)(?:/([A-H])([b#])?)?$""")

    /** [german]: Das Blatt schreibt H für h und B für b. */
    fun parse(text: String, german: Boolean = false): Harmony? {
        val m = SYMBOL.find(text) ?: return null
        val (l, acc, kind, num, extra, bl, bacc) = m.destructured
        fun pc(letter: String, a: String): Int {
            val base = when (letter) { "C" -> 0; "D" -> 2; "E" -> 4; "F" -> 5; "G" -> 7; "A" -> 9; "H" -> 11; else -> if (german && a.isEmpty()) 10 else 11 }
            return Math.floorMod(base + when (a) { "b" -> -1; "#" -> 1; else -> 0 }, 12)
        }
        val root = pc(l, acc)
        var n = num.toIntOrNull() ?: 0
        val more = Regex("(sus|add|b|#)(\\d{1,2})").findAll(extra).map { it.groupValues[1] to it.groupValues[2].toInt() }.toMutableList()
        if (kind == "sus" || kind == "add") { more.add(kind to n); n = 0 }
        var third: Int? = if (kind == "m" || kind == "mmaj" || kind == "min" || kind == "dim" || kind == "°" || kind == "ø") 3 else 4
        var fifth = when (kind) { "dim", "°", "ø" -> 6; "aug", "+" -> 8; else -> 7 }
        val add = sortedSetOf<Int>()
        fun degree(d: Int) = when (d) { 2, 9 -> 2; 4, 11 -> 5; 6, 13 -> 9; 7 -> 10; else -> null }
        val seventh = when {
            kind == "ø" -> 10
            n !in setOf(7, 9, 11, 13) -> null
            kind == "maj" || kind == "mmaj" -> 11
            kind == "dim" || kind == "°" -> 9
            else -> 10
        }
        when (n) { 5 -> third = null; 2 -> { third = 2 }; 4 -> third = 5; 6 -> add.add(9); 9 -> add.add(2); 11 -> add.add(5); 13 -> add.add(9); 69 -> { add.add(9); add.add(2) } }
        for ((what, d) in more) when (what) {
            "sus" -> third = if (d == 2) 2 else 5
            "add" -> degree(d)?.let { add.add(it) }
            else -> { val s = if (what == "b") -1 else 1; if (d == 5) fifth = 7 + s else degree(d)?.let { add.add(it + s) } }
        }
        val must = setOfNotNull(0, third, seventh) + add + (if (fifth != 7 || third == null) setOf(fifth) else emptySet())
        return Harmony(root, if (bl.isEmpty()) root else pc(bl, bacc), must + fifth, must)
    }

    private val STRINGS = intArrayOf(40, 45, 50, 55, 59, 64)

    /** Griff in Standardstimmung: Bund je Saite (tiefes E zuerst, −1 = nicht gespielt). Bevorzugt tiefe Lagen und Leersaiten. */
    fun grip(h: Harmony): IntArray? = grips.getOrPut(listOf(h.root, h.tones, h.must)) {
        // „C5“: nur Grundton, Quinte, Oktave auf den tiefen Saiten
        if (h.tones == setOf(0, 7)) {
            val e = Math.floorMod(h.root - 40, 12); val a = Math.floorMod(h.root - 45, 12)
            return@getOrPut if (e <= a) intArrayOf(e, e + 2, e + 2, -1, -1, -1) else intArrayOf(-1, a, a + 2, a + 2, -1, -1)
        }
        var best: IntArray? = null; var bestCost = Double.MAX_VALUE
        for (first in 0..2) for (pos in 1..9) {
            // Leersaite oder ein Bund innerhalb der vier Bünde ab [pos]
            val choices = (first..5).map { s -> (listOf(0) + (pos..pos + 3)).filter { Math.floorMod(STRINGS[s] + it - h.root, 12) in h.tones } }
            if (choices.any { it.isEmpty() }) continue
            val f = IntArray(6) { -1 }
            fun go(s: Int) {
                if (s > 5) {
                    val got = (first..5).map { Math.floorMod(STRINGS[it] + f[it] - h.root, 12) }.toSet()
                    if (!got.containsAll(h.must)) return
                    val pressed = (first..5).map { f[it] }.filter { it > 0 }
                    val lo = pressed.minOrNull() ?: 0
                    // Barré: liegt keine Leersaite dazwischen, greift ein Finger alle Töne im untersten Bund
                    val open = (first..5).any { f[it] == 0 }
                    var fingers = if (open) pressed.size else pressed.count { it > lo } + 1
                    // drei gleiche Bünde nebeneinander deckt ebenfalls ein Finger ab
                    for (i in first..3) if (f[i] > lo && f[i] == f[i + 1] && f[i] == f[i + 2]) fingers -= if (i > first && f[i - 1] == f[i]) 1 else 2
                    if (fingers > 4) return
                    val span = (pressed.maxOrNull() ?: 0) - lo
                    val cost = lo * 1.0 + (if (open || pressed.isEmpty()) 0.0 else 1.6) + first * 0.7 + span * 0.35 + fingers * 0.25 + (if (7 in h.tones && 7 !in got) 2.0 else 0.0) +
                        // zweimal derselbe Ton nebeneinander klingt dünn
                        (first until 5).count { STRINGS[it] + f[it] == STRINGS[it + 1] + f[it + 1] } * 0.8
                    if (cost < bestCost) { bestCost = cost; best = f.copyOf() }
                    return
                }
                for (c in choices[s - first]) { if (s == first && Math.floorMod(STRINGS[s] + c - h.root, 12) != 0) continue; f[s] = c; go(s + 1) }
            }
            go(first)
        }
        best ?: IntArray(0)
    }.takeIf { it.isNotEmpty() }

    private val grips = java.util.concurrent.ConcurrentHashMap<Any, IntArray>()

    fun printed(score: Score): Boolean = score.chordSymbols.any { parse(it.text) != null }

    /** Zerlegte Akkorde, Gitarrenschlag, Akkorde auf den Zählzeiten (Tasten) oder liegende Akkorde (Orgel, Streicher …). */
    private enum class Style { BROKEN, STRUM, BEATS, PAD }

    /** Was auf einem Achtel geschieht: Bass- und Melodietöne einzeln oder der ganze Akkord. */
    private enum class Hit { BASS, ALT, LOW, MID, TOP, PINCH, BRUSH, DOWN, UP }

    /**
     * Muster eines Takts: Achtel (notierte Ticks) → was gespielt wird, [quick]: bei schnellem Tempo in Vierteln statt Achteln.
     * [beats] Zählzeiten; bei zusammengesetzten Takten (6/8 …) hat jede drei Achtel.
     */
    private fun pattern(beats: Int, compound: Boolean, style: Style, quick: Boolean): Map<Int, Hit> {
        val out = sortedMapOf<Int, Hit>()
        val e = TPQ / 2
        val strum = style == Style.STRUM
        when (style) {
            Style.PAD -> return mapOf(0 to Hit.DOWN)
            Style.BEATS -> { for (b in 0 until beats) if (!quick || b % 2 == 0 || beats == 3) out[b * (if (compound) 3 * e else TPQ)] = Hit.DOWN; return out }
            else -> {}
        }
        if (compound) for (b in 0 until beats) {
            val t = b * 3 * e
            if (strum) { out[t] = Hit.DOWN; out[t + 2 * e] = Hit.UP }
            // p i m | a m i, bei vier Zählzeiten zweimal
            else if (b % 2 == 0 && (b == 0 || beats % 2 == 0)) { out[t] = if (b == 0) Hit.BASS else Hit.ALT; out[t + e] = Hit.LOW; out[t + 2 * e] = Hit.MID }
            else { out[t] = Hit.TOP; out[t + e] = Hit.MID; out[t + 2 * e] = Hit.LOW }
        } else if (beats == 3) when {
            strum -> { for (b in 0..2) out[b * TPQ] = Hit.DOWN; if (!quick) { out[TPQ + e] = Hit.UP; out[2 * TPQ + e] = Hit.UP } }
            quick -> { out[0] = Hit.BASS; out[TPQ] = Hit.BRUSH; out[2 * TPQ] = Hit.BRUSH }
            else -> listOf(Hit.BASS, Hit.LOW, Hit.MID, Hit.TOP, Hit.MID, Hit.LOW).forEachIndexed { i, h -> out[i * e] = h }
        } else for (b in 0 until beats) {
            val t = b * TPQ
            if (strum) {
                // ab · ab-auf · (–)auf · ab-auf: der dritte Schlag bleibt aus, der Aufschlag danach trägt weiter
                if (quick) out[t] = Hit.DOWN
                else when {
                    b % 4 == 0 -> out[t] = Hit.DOWN
                    b % 4 == 2 && b + 1 < beats -> out[t + e] = Hit.UP
                    else -> { out[t] = Hit.DOWN; out[t + e] = Hit.UP }
                }
            } else when {
                quick -> out[t] = if (b % 4 == 0) Hit.BASS else if (b % 4 == 2) Hit.ALT else Hit.BRUSH
                b % 4 == 0 -> { out[t] = Hit.PINCH; out[t + e] = Hit.LOW }
                b % 4 == 1 -> { out[t] = Hit.MID; out[t + e] = Hit.LOW }
                b % 4 == 2 -> { out[t] = Hit.ALT; out[t + e] = Hit.TOP }
                else -> { out[t] = Hit.MID; out[t + e] = Hit.LOW }
            }
        }
        return out
    }

    /**
     * Begleitung zum Stück mit [inst] und einem Bass. Zerlegt ([full] = false): Achtel, Bassnote, dann die hohen Töne einzeln, alles klingt
     * ineinander. Ganze Akkorde: die Gitarre schlägt ab und auf, Tasten schlagen auf den Zählzeiten an, Orgel und Streicher halten aus.
     * Der Bass legt ruhige Grundtöne und Quinten darunter. Jeder Akkordwechsel setzt neu an.
     */
    fun build(score: Score, perf: Performance, inst: Instrument = Instrument.STEEL, full: Boolean = false): List<PlayNote> {
        val guitar = inst == Instrument.STEEL || inst == Instrument.ELECTRIC
        val style = when { !full -> Style.BROKEN; guitar -> Style.STRUM; inst.held -> Style.PAD; else -> Style.BEATS }
        val german = score.chordSymbols.any { it.text.startsWith("H") || "/H" in it.text }
        val chords = (if (printed(score)) score.chordSymbols else score.foundChords).mapNotNull { c -> (if (c.text == ChordText.NO_CHORD) SILENT else parse(c.text, german))?.let { Triple(c.measure, c.tick, it) } }
            .sortedWith(compareBy({ it.first }, { it.second }))
        if (chords.isEmpty()) return emptyList()
        val levels = Performance.Companion.LevelMap(score)
        val quick = score.tempo > 150

        class Stroke(val at: Int, val h: Harmony, val hit: Hit, val fresh: Boolean, val accent: Int, val bass: Int?, val level: Int, val end: Boolean)
        val strokes = ArrayList<Stroke>()
        val swing = Performance.Companion.Swing(score)
        var was: Harmony? = null
        perf.timeline.forEachIndexed { k, pm ->
            val m = score.measures[pm.measureIndex]
            val before = chords.lastOrNull { it.first < pm.measureIndex }?.third
            val here = chords.filter { it.first == pm.measureIndex && it.second < pm.notatedLength }
            fun at(n: Int) = here.lastOrNull { it.second <= n }?.third ?: before
            val compound = m.beatType == 8 && m.beats % 3 == 0
            val beat = if (compound) TPQ * 3 / 2 else TPQ
            val beats = (pm.fullLength + beat - 1) / beat
            val last = k == perf.timeline.size - 1
            val changes = here.map { it.second }.toMutableSet()
            if (pm.lead == 0) changes.add(0)
            val grid = sortedMapOf<Int, Hit?>()
            // Schlusstakt: Akkord anschlagen und ausklingen lassen
            if (!last) for ((p, h) in pattern(beats, compound, style, quick && !compound)) {
                val n = p - pm.lead
                // dicht nach einem Akkordwechsel nicht noch einmal ansetzen
                if (n in 0 until pm.notatedLength && changes.none { n - it in 1 until TPQ / 2 }) grid[n] = h
            }
            for (n in changes) grid[n] = null
            for ((n, planned) in grid) {
                val h = at(n) ?: continue
                val p = n + pm.lead
                val change = n in changes
                if (h === SILENT) { if (change) strokes.add(Stroke(pm.tick + pm.toPlayed(swing.at(pm.measureIndex, n, pm.lead)), h, Hit.DOWN, false, 0, null, 0, last)); was = h; continue }
                val fresh = change && (h !== was || n == 0)
                val hit = if (change) (if (full || last) Hit.DOWN else if (planned != null) planned else Hit.PINCH) else planned!!
                // Bass: Taktanfang, Akkordwechsel und die zweite Takthälfte (bei drei Vierteln nur die Eins)
                val half = if (compound) p > 0 && p % beat == 0 && beats % 2 == 0 && p / beat % (if (beats == 2) 1 else 2) == 0 else beats >= 4 && p == 2 * TPQ
                val bass = when {
                    change -> h.bass
                    half -> if (h.bass == h.root && 7 in h.tones) (h.root + 7) % 12 else h.bass
                    else -> null
                }
                strokes.add(Stroke(pm.tick + pm.toPlayed(swing.at(pm.measureIndex, n, pm.lead)), h, hit, fresh, if (p % beat != 0) 2 else if (p == 0) 0 else 1, bass, levels.at(score.abs(pm.measureIndex, n)), last))
                was = h
            }
            // das zweite Taktviertel kann im Schlagmuster leer sein: der Bass spielt dort trotzdem
            if (full && !last && !compound && beats >= 4) {
                val n = 2 * TPQ - pm.lead
                if (n in 0 until pm.notatedLength && n !in grid) at(n)?.takeIf { it !== SILENT }?.let { h ->
                    strokes.add(Stroke(pm.tick + pm.toPlayed(swing.at(pm.measureIndex, n, pm.lead)), h, Hit.ALT, false, 1, if (h.bass == h.root && 7 in h.tones) (h.root + 7) % 12 else h.bass, levels.at(score.abs(pm.measureIndex, n)), false))
                }
            }
        }
        strokes.sortBy { it.at }

        val out = ArrayList<PlayNote>()
        // jede Saite bzw. Stimme klingt, bis sie wieder angeschlagen wird oder der Akkord wechselt
        val ringing = arrayOfNulls<PlayNote>(8)
        fun damp(slot: Int, at: Int) { ringing[slot]?.let { if (at > it.tick) out.add(it.copy(length = at - it.tick)) }; ringing[slot] = null }
        var lastBass = -1
        var chord: Harmony? = null
        var hand: Hand? = null
        strokes.forEachIndexed { i, st ->
            val next = strokes.getOrNull(i + 1)?.at ?: perf.totalTicks
            if (next <= st.at) return@forEachIndexed
            if (st.h !== chord) {
                for (s in ringing.indices) damp(s, st.at)
                chord = st.h
                hand = if (st.h === SILENT) null else if (guitar) grip(st.h)?.let(::strings) else keys(st.h, hand, inst)
            }
            val f = hand
            if (f != null && !(full && st.hit == Hit.ALT)) {
                val hit = st.hit
                val slots = when (hit) {
                    Hit.BASS -> listOf(f.low)
                    Hit.ALT -> listOf(f.alt)
                    Hit.LOW -> f.high.take(1)
                    Hit.MID -> listOf(f.high[1])
                    Hit.TOP -> f.high.takeLast(1)
                    Hit.PINCH -> listOf(f.low, f.high.last())
                    Hit.BRUSH -> f.high
                    // Schläge auf unbetonten Zählzeiten lassen die tiefste Saite aus, sonst brummt es
                    Hit.DOWN -> if (st.fresh) f.all else if (guitar) f.all.drop(1) else f.high
                    Hit.UP -> f.high.reversed()
                }
                val whole = hit == Hit.DOWN || hit == Hit.UP || hit == Hit.BRUSH
                val base = st.level + when (hit) {
                    Hit.BASS, Hit.PINCH -> 0
                    Hit.ALT -> -6
                    Hit.DOWN -> if (st.accent == 0) 0 else -6
                    Hit.UP -> -16
                    Hit.BRUSH -> -10
                    else -> 0
                }
                // gehaltene Klänge (Orgel, Streicher …): zerlegte Töne lösen einander ab, sonst stünde bald der ganze Akkord
                if (inst.held && !whole) for (s in f.high) damp(s, st.at)
                slots.forEachIndexed { j, s ->
                    damp(s, st.at)
                    // Saiten nacheinander; Tasten und gehaltene Klänge zusammen, nur der Schlussakkord rollt leicht
                    val delay = if (!whole || inst.held) 0 else j * (if (st.end) 28 else if (!guitar) 0 else if (hit == Hit.UP) 7 else 10)
                    ringing[s] = PlayNote(st.at, perf.totalTicks - st.at, f.midi[s], (base - (if (hit == Hit.UP) 2 * j else 0)).coerceIn(26, 108), Sounds.BAND_CHORDS, -1, delayMs = delay)
                }
            }
            if (st.bass != null) {
                val to = strokes.drop(i + 1).firstOrNull { it.bass != null || it.h === SILENT }?.at ?: perf.totalTicks
                // So tief wie ein Bass, aber noch auf dem Handy zu hören; der kürzere Weg gewinnt
                val here = generateSequence(28 + Math.floorMod(st.bass - 28, 12)) { it + 12 }.takeWhile { it <= 52 }.toList()
                val midi = here.minBy { kotlin.math.abs(it - 41) + (if (lastBass < 0) 0 else kotlin.math.abs(it - lastBass) / 2) }
                lastBass = midi
                // etwas vor dem nächsten Ton loslassen: Luft statt Dauerbrummen
                val len = (to - st.at) - ((to - st.at) / 8).coerceIn(1, TPQ / 4)
                out.add(PlayNote(st.at, len.coerceAtLeast(2), midi, (st.level - (if (st.fresh) 2 else 10)).coerceIn(30, 104), Sounds.BAND_BASS, -1))
            }
        }
        for (s in ringing.indices) damp(s, perf.totalTicks)
        return out.sortedBy { it.tick }
    }

    /** Was unter den Fingern liegt: Tonhöhe je Saite bzw. Stimme, dazu welche davon Bass, Wechselbass und die drei hohen sind. */
    private class Hand(val midi: IntArray, val all: List<Int>, val low: Int, val alt: Int, val high: List<Int>)

    private fun strings(f: IntArray): Hand {
        val all = (0..5).filter { f[it] >= 0 }
        return Hand(IntArray(6) { STRINGS[it] + f[it] }, all, all[0], all[1], all.takeLast(3))
    }

    /** Griff für Tasten, Harfe, Streicher …: Grundton unten, darüber der Akkord eng gesetzt und so nah wie möglich am vorigen ([before]). */
    private fun keys(h: Harmony, before: Hand?, inst: Instrument): Hand {
        val upper = (if (h.must.size > 3) h.must - 0 else h.tones).toList().sorted().take(4).let { if (it.size < 3) it + it.first() else it }
        // Vibraphon & Co. fangen erst weiter oben an
        val up = if (inst.low > 48) 12 else 0
        val old = before?.high?.map { before.midi[it] }
        val center = 63.0 + up
        val best = upper.indices.flatMap { turn ->
            val order = upper.drop(turn) + upper.take(turn)
            (0..1).map { oct ->
                var m = 54 + up + 12 * oct + Math.floorMod(h.root + order[0] - 54, 12)
                order.mapIndexed { i, t -> if (i > 0) m += Math.floorMod(h.root + t - m, 12).let { if (it == 0) 12 else it }; m }
            }
        }.minBy { v ->
            val move = if (old == null) 0.0 else kotlin.math.abs(v.average() - old.average()) + v.count { it !in old } * 0.5
            move + kotlin.math.abs(v.average() - center) * 0.6
        }
        val low = 41 + up + Math.floorMod(h.root - 41, 12)
        val fifth = h.tones.firstOrNull { it in 6..8 } ?: 12
        val midi = (listOf(low, low + fifth) + best).map { Sounds.fit(it, inst) }.toIntArray()
        val high = (2 until midi.size).toList()
        return Hand(midi, listOf(0) + high, 0, 1, high.takeLast(3))
    }
}
