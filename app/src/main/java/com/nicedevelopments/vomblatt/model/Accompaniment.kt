package com.nicedevelopments.vomblatt.model

/**
 * Begleitung aus den gedruckten Akkordsymbolen: Die Gitarre schlägt die Akkorde auf den Zählzeiten, der Bass spielt den Grundton
 * (bzw. den Basston hinter dem Schrägstrich) und auf der zweiten Takthälfte die Quinte. Vor dem ersten Akkordsymbol schweigt sie;
 * ein Akkord gilt bis zum nächsten.
 */
object Accompaniment {
    /** Akkord als Tonklassen: Grundton, Basston, Töne über dem Grundton (Halbtöne) – [must] davon dürfen nicht fehlen. */
    class Harmony(val root: Int, val bass: Int, val tones: Set<Int>, val must: Set<Int>)

    private val SYMBOL = Regex("""^([A-H])([b#])?(m(?!aj)|maj|min|dim|aug|sus|add|\+|°|ø)?(\d{1,2})?((?:(?:sus|add|b|#)\d{1,2})*)(?:/([A-H])([b#])?)?$""")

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
        var third: Int? = if (kind == "m" || kind == "min" || kind == "dim" || kind == "°" || kind == "ø") 3 else 4
        var fifth = when (kind) { "dim", "°", "ø" -> 6; "aug", "+" -> 8; else -> 7 }
        val add = sortedSetOf<Int>()
        fun degree(d: Int) = when (d) { 2, 9 -> 2; 4, 11 -> 5; 6, 13 -> 9; 7 -> 10; else -> null }
        val seventh = when {
            kind == "ø" -> 10
            n !in setOf(7, 9, 11, 13) -> null
            kind == "maj" -> 11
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

    fun possible(score: Score): Boolean = score.chordSymbols.any { parse(it.text) != null }

    fun build(score: Score, perf: Performance): List<PlayNote> {
        val german = score.chordSymbols.any { it.text.startsWith("H") || "/H" in it.text }
        val chords = score.chordSymbols.mapNotNull { c -> parse(c.text, german)?.let { Triple(c.measure, c.tick, it) } }
            .sortedWith(compareBy({ it.first }, { it.second }))
        if (chords.isEmpty()) return emptyList()
        val levels = Performance.Companion.LevelMap(score)

        class Hit(val at: Int, val h: Harmony, val strum: Int, val bass: Int?, val level: Int)
        val hits = ArrayList<Hit>()
        perf.timeline.forEachIndexed { k, pm ->
            val m = score.measures[pm.measureIndex]
            val before = chords.lastOrNull { it.first < pm.measureIndex }?.third
            val here = chords.filter { it.first == pm.measureIndex && it.second < pm.notatedLength }
            fun at(n: Int) = here.lastOrNull { it.second <= n }?.third ?: before
            val compound = m.beatType == 8 && m.beats % 3 == 0
            val beat = if (compound) TPQ * 3 / 2 else TPQ
            val steady = compound || m.beatType <= 4
            val last = k == perf.timeline.size - 1
            val ticks = sortedSetOf<Int>()
            here.forEach { ticks.add(it.second) }
            if (pm.lead == 0) ticks.add(0)
            // Schlusstakt: Akkord anschlagen und ausklingen lassen
            if (steady && !last) for (p in 0 until pm.fullLength step beat / (if (compound) 3 else 1)) {
                val n = p - pm.lead
                if (n in 0 until pm.notatedLength && (!compound || p % beat != beat / 3)) ticks.add(n)
            }
            for (n in ticks) {
                val h = at(n) ?: continue
                val p = n + pm.lead
                val change = n == 0 || here.any { it.second == n }
                // Bass: Taktanfang, Akkordwechsel und die zweite Takthälfte (bei drei Vierteln nur die Eins)
                val half = if (compound) p > 0 && p % beat == 0 else pm.fullLength == 4 * TPQ && p == 2 * TPQ
                val bass = when {
                    change -> h.bass
                    half -> if (h.bass == h.root && 7 in h.tones && (p / (if (compound) beat else 2 * TPQ)) % 2 == 1) (h.root + 7) % 12 else h.bass
                    else -> null
                }
                val strum = if (change) 0 else if (compound && p % beat != 0) 2 else 1
                hits.add(Hit(pm.tick + pm.toPlayed(n), h, strum, bass, levels.at(score.abs(pm.measureIndex, n))))
            }
        }
        val out = ArrayList<PlayNote>()
        var lastBass = -1
        hits.forEachIndexed { i, hit ->
            val next = hits.getOrNull(i + 1)?.at ?: perf.totalTicks
            if (next <= hit.at) return@forEachIndexed
            // Lauter Akkordwechsel, leichtere Schläge dazwischen, Aufschlag nur auf den hohen Saiten
            val v = (hit.level - 18 - 7 * hit.strum).coerceIn(24, 92)
            grip(hit.h)?.let { f ->
                val strings = (0..5).filter { f[it] >= 0 && (hit.strum < 2 || it >= 3) }.let { if (hit.strum == 2) it.reversed() else it }
                strings.forEachIndexed { k, s ->
                    out.add(PlayNote(hit.at, next - hit.at, STRINGS[s] + f[s], v - (if (hit.strum == 2) k else 0), Sounds.BAND_GUITAR, -1, delayMs = k * (if (hit.strum == 0) 11 else 8)))
                }
            }
            if (hit.bass != null) {
                val to = hits.drop(i + 1).firstOrNull { it.bass != null }?.at ?: perf.totalTicks
                // Grundton in tiefer Lage (E1 bis Es2); die Quinte liegt auf dem näheren Platz
                val low = 28 + Math.floorMod(hit.bass - 28, 12)
                val midi = if (lastBass >= 0 && hit.bass != hit.h.bass && low + 12 - lastBass < lastBass - low) low + 12 else low
                lastBass = midi
                out.add(PlayNote(hit.at, (to - hit.at - 1).coerceAtLeast(2), midi, (hit.level - 6).coerceIn(30, 104), Sounds.BAND_BASS, -1))
            }
        }
        return out
    }
}
