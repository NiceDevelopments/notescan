package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/**
 * Akkordblatt: Liedtext mit den Akkorden über der Silbe, auf der sie wechseln. Stellen ohne Text (Vorspiel, Zwischenspiel,
 * reine Akkordstücke) stehen als Takte „| C | Am F |“. Ausgabe als Text, als ChordPro und (über [place]) als PDF.
 */
class ChordSheet(val title: String, val fifths: Int, val minor: Boolean, val tempo: Int, val beats: Int, val beatType: Int, val lines: List<Line>) {

    /** Stück einer Textzeile: Akkord (oder null) über [text]; [inWord]: das Wort geht ohne Leerzeichen weiter. */
    data class Seg(val chord: String?, val text: String, val inWord: Boolean = false)
    /** Ein Akkord im Takt und sein Schlag (ab 0). */
    data class Hit(val beat: Int, val chord: String)
    data class Bar(val hits: List<Hit>, val beats: Int, val repeatStart: Boolean, val repeatEnd: Boolean)

    sealed interface Line {
        /** Formteil („A“) oder Nummer der Strophe. */
        data class Head(val text: String) : Line
        data class Sung(val segs: List<Seg>) : Line
        data class Bars(val bars: List<Bar>) : Line
        /** Spielanweisung wie „D.C. al Fine“. */
        data class Note(val text: String) : Line
        data object Gap : Line
    }

    /** Ein gesetztes Zeichenstück einer Textzeile; [x] in der Einheit der Breitenmessung. */
    class Spot(val x: Float, val text: String, val chord: Boolean)

    /**
     * Taktzeilen als Text: Jede Spalte ist im ganzen Blatt so breit wie ihr längster Takt, die Taktstriche stehen untereinander
     * (Gideon 27.12.: Zeilen mit gleich vielen Takten sollen gleich breit sein).
     */
    private fun grid(cell: (Bar) -> String): (List<Bar>) -> String {
        val rows = lines.filterIsInstance<Line.Bars>().map { it.bars }
        fun column(k: Int) = rows.mapNotNull { it.getOrNull(k) }
        val width = List(rows.maxOfOrNull { it.size } ?: 0) { k -> column(k).maxOf { cell(it).length } }
        val starts = width.indices.map { k -> column(k).any { it.repeatStart } }
        val ends = width.indices.map { k -> column(k).any { it.repeatEnd } }
        return { bars ->
            bars.withIndex().joinToString("", postfix = "|") { (k, b) ->
                (if (b.repeatStart) "|:" else if (starts[k]) "| " else "|") + " " + cell(b).padEnd(width[k]) + " " + (if (b.repeatEnd) ":" else if (ends[k]) " " else "")
            }
        }
    }

    fun text(subtitle: String = ""): String = buildString {
        val barText = grid { b -> b.hits.joinToString("  ") { it.chord }.ifEmpty { "%" } }
        appendLine(title)
        if (subtitle.isNotEmpty()) appendLine(subtitle)
        appendLine()
        for (l in lines) when (l) {
            is Line.Head -> appendLine("[${l.text}]")
            is Line.Note -> appendLine("(${l.text})")
            is Line.Bars -> appendLine(barText(l.bars))
            is Line.Gap -> appendLine()
            is Line.Sung -> {
                val spots = place(l.segs, 1f) { t, _ -> t.length.toFloat() }
                fun row(chord: Boolean) = buildString {
                    for (s in spots.filter { it.chord == chord }) { while (length < s.x.toInt()) append(' '); append(s.text) }
                }.trimEnd()
                row(true).takeIf { it.isNotEmpty() }?.let { appendLine(it) }
                row(false).takeIf { it.isNotEmpty() }?.let { appendLine(it) }
            }
        }
    }.trimEnd() + "\n"

    fun chordPro(): String = buildString {
        // je Schlag ein Feld; zwei Akkorde auf einem Schlag teilen sich eines
        val barText = grid { b -> (0 until b.beats).joinToString(" ") { k -> b.hits.filter { it.beat == k }.joinToString("~") { it.chord }.ifEmpty { "." } } }
        fun value(s: String) = s.replace('{', '(').replace('}', ')').replace('\n', ' ')
        appendLine("{title: ${value(title)}}")
        appendLine("{key: ${keyLetter(fifths, minor)}}")
        appendLine("{time: $beats/$beatType}")
        appendLine("{tempo: $tempo}")
        appendLine()
        for (l in lines) when (l) {
            is Line.Head, is Line.Note -> appendLine("{comment: ${value(if (l is Line.Head) l.text else (l as Line.Note).text)}}")
            is Line.Gap -> appendLine()
            is Line.Sung -> appendLine(l.segs.joinToString("") { s ->
                (s.chord?.let { "[$it]" } ?: "") + s.text.replace('[', '(').replace(']', ')') + (if (s.inWord) "" else " ")
            }.trimEnd())
            is Line.Bars -> {
                appendLine("{start_of_grid}")
                appendLine(barText(l.bars))
                appendLine("{end_of_grid}")
            }
        }
    }.trimEnd() + "\n"

    companion object {
        /** Takte je Zeile in Stellen ohne Text. */
        private const val BARS = 4
        private const val LONG_LINE = 46

        fun keyLetter(fifths: Int, minor: Boolean): String {
            val major = arrayOf("Cb", "Gb", "Db", "Ab", "Eb", "Bb", "F", "C", "G", "D", "A", "E", "B", "F#", "C#")
            val min = arrayOf("Ab", "Eb", "Bb", "F", "C", "G", "D", "A", "E", "B", "F#", "C#", "G#", "D#", "A#")
            return if (minor) min.getOrElse(fifths + 7) { "A" } + "m" else major.getOrElse(fifths + 7) { "C" }
        }

        /**
         * Akkorde und Text einer Zeile nebeneinander setzen: Der Akkord beginnt über seiner Silbe; braucht er mehr Platz als sie,
         * rückt der folgende Text nach (mitten im Wort mit Trennstrich).
         */
        fun place(segs: List<Seg>, space: Float, width: (String, Boolean) -> Float): List<Spot> {
            val out = ArrayList<Spot>()
            var x = 0f
            var free = 0f // ab hier darf der nächste Akkord stehen
            var inWord = false
            for (s in segs) {
                if (s.chord != null && x < free) {
                    if (inWord) {
                        val dash = width("-", false)
                        out.add(Spot(x + ((free - x - dash) / 2).coerceAtLeast(0f), "-", false))
                        x = maxOf(free, x + dash)
                    } else x = free
                }
                if (s.chord != null) { out.add(Spot(x, s.chord, true)); free = x + width(s.chord, true) + space }
                if (s.text.isNotEmpty()) { out.add(Spot(x, s.text, false)); x += width(s.text, false) }
                if (!s.inWord && s.text.isNotEmpty()) x += space
                inWord = s.inWord
            }
            return out
        }

        /** [found]: Akkorde aus den Noten statt der gedruckten; ohne [lyrics] stehen nur die Takte mit ihren Akkorden da. */
        fun of(sheet: Score, found: Boolean = false, lyrics: Boolean = true): ChordSheet {
            val score = (if (found) sheet.copy(chordSymbols = sheet.foundChords) else sheet).let { if (lyrics) it else it.copy(lyrics = emptyList()) }
            val first = score.measures.firstOrNull()
            return ChordSheet(
                score.title, first?.fifths ?: 0, score.minor, score.tempo, first?.beats ?: 4, first?.beatType ?: 4, Builder(score).lines(),
            )
        }
    }

    private class Builder(private val score: Score) {
        private class Syl(val at: Int, val text: String, val hyphen: Boolean)
        private class Sign(val at: Int, val text: String)
        /** Abschnitt des Lieds, in dem dieselben Strophen untereinander stehen. */
        private class Block(val from: Int, val to: Int, val verses: List<Int>)

        private val total = score.measureStarts.last()
        private val chords = score.chordSymbols.map { Sign(score.abs(it.measure, it.tick), it.text) }.sortedBy { it.at }
        private val byVerse = score.lyrics.groupBy { it.verse }.toSortedMap()
            .mapValues { (_, l) -> l.map { Syl(score.abs(it.measure, it.tick), it.text, it.hyphen) }.sortedBy { it.at } }
        private val out = ArrayList<Line>()

        private fun measureAt(t: Int): Int {
            val i = score.measureStarts.binarySearch(t)
            return (if (i >= 0) i else -i - 2).coerceIn(0, score.measures.lastIndex)
        }

        fun lines(): List<Line> {
            if (score.measures.isEmpty()) return emptyList()
            val heads = score.words.filter { it.kind == WordKind.REHEARSAL }.map { Sign(score.abs(it.measure, it.tick), it.text) }
            if (byVerse.isEmpty()) {
                bars(0, score.measures.size, heads)
                notes(0, total + 1, before = false)
                return trimmed()
            }
            for (b in blocks(heads.map { it.at }.toSet())) {
                heads.filter { it.at in b.from until b.to }.forEach { gap(); out.add(Line.Head(it.text)) }
                notes(b.from, b.to, before = true)
                val sung = b.verses.associateWith { v -> byVerse.getValue(v).filter { it.at in b.from until b.to } }
                val ends = lineEnds(sung)
                b.verses.forEachIndexed { k, v ->
                    gap(keepHead = k == 0)
                    if (b.verses.size > 1) out.add(Line.Head("$v"))
                    verse(sung.getValue(v), ends[v] ?: emptySet(), b, instrumental = k == 0)
                }
                notes(b.from, b.to, before = false)
            }
            return trimmed()
        }

        private fun trimmed() = out.dropWhile { it is Line.Gap }.dropLastWhile { it is Line.Gap }

        private fun gap(keepHead: Boolean = false) {
            val last = out.lastOrNull() ?: return
            if (last !is Line.Gap && !(keepHead && last is Line.Head)) out.add(Line.Gap)
        }

        private val STARTS = setOf(WordKind.SEGNO, WordKind.CODA)
        private val JUMPS = setOf(WordKind.FINE, WordKind.DC, WordKind.DC_AL_CODA, WordKind.DS, WordKind.DS_AL_CODA, WordKind.TO_CODA)

        private fun notes(from: Int, to: Int, before: Boolean) {
            score.words.filter { it.kind in (if (before) STARTS else JUMPS) && score.abs(it.measure, it.tick) in from until to }
                .forEach { out.add(Line.Note(it.text)) }
        }

        /**
         * Wo mehrere Strophen untereinander stehen, gibt es je Strophe einen eigenen Absatz; ein Refrain mit nur einer Textzeile
         * folgt einmal danach. Einzelne Silben am Rand (Auftakt) gehören zum Nachbarn.
         */
        private fun blocks(heads: Set<Int>): List<Block> {
            val more = byVerse.filterKeys { it != byVerse.keys.first() }.values.flatten().map { it.at }.sorted()
            val main = byVerse.values.first().map { it.at }
            val spans = ArrayList<IntArray>()
            for (t in more) {
                val last = spans.lastOrNull()
                if (last != null && (main.count { it > last[1] && it < t } < 6 || measureAt(t) - measureAt(last[1]) < 3)) last[1] = t
                else spans.add(intArrayOf(t, t))
            }
            // Ränder: weniger als vier Silben davor oder danach sind Auftakt bzw. Zeilenende derselben Strophe
            for (s in spans) {
                main.filter { it < s[0] && spans.none { o -> o !== s && it <= o[1] } }.let { if (it.size < 4) s[0] = minOf(s[0], it.firstOrNull() ?: s[0]) }
                main.filter { it > s[1] && spans.none { o -> o !== s && it >= o[0] } }.let { if (it.size < 4) s[1] = maxOf(s[1], it.lastOrNull() ?: s[1]) }
            }
            val cuts = sortedSetOf(0, total + 1)
            for (s in spans) {
                if (main.any { it < s[0] }) cuts.add(s[0])
                (main.firstOrNull { it > s[1] })?.let { cuts.add(it) }
            }
            for (h in heads) if (h > 0) cuts.add(h)
            return cuts.zipWithNext { a, b ->
                Block(a, b, byVerse.filterValues { v -> v.any { it.at in a until b } }.keys.toList().ifEmpty { listOf(byVerse.keys.first()) })
            }
        }

        /** Eine Strophe eines Abschnitts: Textzeilen, dazwischen Takte ohne Text ([instrumental], nur einmal je Abschnitt). */
        private fun verse(syls: List<Syl>, ends: Set<Int>, b: Block, instrumental: Boolean) {
            val m0 = measureAt(b.from)
            val m1 = if (b.to > total) score.measures.size else measureAt(b.to)
            if (syls.isEmpty()) { if (instrumental) bars(m0, maxOf(m1, m0 + 1).coerceAtMost(score.measures.size), emptyList()); return }
            // Vorspiel: ganze Takte vor der ersten Silbe
            val lead = measureAt(syls.first().at)
            if (lead > m0 && instrumental) bars(m0, lead, emptyList())
            var from = if (lead > m0) score.measureStarts[lead] else b.from
            var i = 0
            while (i < syls.size) {
                val end = ends.filter { it > i }.minOrNull() ?: syls.size
                val next = syls.getOrNull(end)?.at ?: b.to
                // Pause im Gesang: ab zwei ganzen Takten ohne Silbe stehen die Akkorde als Takte da
                val a = measureAt(syls[end - 1].at) + 1
                val z = if (next > total) score.measures.size else measureAt(next)
                val rest = z - a >= 2 && chords.any { it.at >= score.measureStarts[a] && it.at < score.measureStarts[z] }
                val to = if (rest) score.measureStarts[a] else next
                out.add(Line.Sung(segments(syls.subList(i, end), chords.filter { it.at in from until to })))
                if (rest && instrumental) bars(a, z, emptyList())
                from = if (rest) score.measureStarts[z] else next
                i = end
            }
        }

        /**
         * Zeilenumbruch wie im Liederbuch: Liedzeilen sind meist gleich viele Takte lang. Gesucht ist die Aufteilung, die am besten
         * zu 1, 2, 4 oder 8 Takten je Zeile passt und dabei an Satzzeichen und langen Tönen trennt. Alle Strophen entscheiden
         * gemeinsam – ein falsch gelesenes Satzzeichen wirft die Aufteilung dann nicht um. Ergebnis je Strophe: Zeilenenden.
         */
        private fun lineEnds(verses: Map<Int, List<Syl>>): Map<Int, Set<Int>> {
            fun bar(s: Syl) = score.measures[measureAt(s.at)].full.coerceAtLeast(1)
            // Güte einer Trennung nach Silbe k, 0..1
            fun own(syls: List<Syl>, k: Int): Float {
                val s = syls[k]; val next = syls.getOrNull(k + 1) ?: return 1f
                if (s.hyphen) return 0f
                val mark = when (s.text.last()) { in ".!?;:" -> 0.75f; in ",–—" -> 0.6f; else -> 0f }
                val hold = (0.4f * (next.at - s.at) / bar(s)).coerceAtMost(0.3f)
                return (mark + hold + if (next.text.first().isUpperCase()) 0.15f else 0f).coerceAtMost(1f)
            }
            fun joint(syls: List<Syl>, k: Int): Float {
                val at = syls.getOrNull(k + 1)?.at ?: return 1f
                val all = verses.values.filter { v -> v.first().at < at && v.last().at >= at }.map { v ->
                    v.indices.drop(1).filter { abs(v[it].at - at) <= bar(syls[k]) / 4 }.maxOfOrNull { own(v, it - 1) } ?: 0f
                }
                return (own(syls, k) + (if (all.isEmpty()) 0f else all.average().toFloat())) / 2
            }
            fun split(syls: List<Syl>, unit: Int, worth: FloatArray): Pair<Float, Set<Int>> {
                val n = syls.size
                val best = FloatArray(n + 1) { Float.MAX_VALUE }.also { it[0] = 0f }
                val from = IntArray(n + 1)
                for (i in 0 until n) {
                    if (best[i] == Float.MAX_VALUE) continue
                    var len = 0
                    var passed = 0f
                    for (k in i until n) {
                        len += syls[k].text.length + if (syls[k].hyphen) 0 else 1
                        if (syls[k].hyphen && k < n - 1) continue
                        val next = syls.getOrNull(k + 1)
                        val b = bar(syls[k])
                        // Ende des Tons, höchstens der nächste Taktanfang: die Pause danach zählt nicht zur Zeile
                        val end = minOf(next?.at ?: Int.MAX_VALUE, score.measureStarts[measureAt(syls[k].at)] + 2 * b)
                        val bars = (end - syls[i].at).toFloat() / b
                        val off = if (next == null) (bars / unit - 1).coerceIn(0f, 1f) else (abs(bars - unit) / unit).coerceAtMost(1f)
                        val size = (len - 30) / 30f
                        val cost = best[i] + 2 * off + 0.6f * size * size + (1 - worth[k]) + passed + if (len > LONG_LINE) 3 + (len - LONG_LINE) / 10f else 0f
                        if (cost < best[k + 1]) { best[k + 1] = cost; from[k + 1] = i }
                        // lange Pause im Gesang: hier endet die Zeile immer
                        if (next != null && measureAt(next.at) - measureAt(syls[k].at) > 2) break
                        passed += when (syls[k].text.last()) { in ".!?;" -> 0.4f; else -> 0f }
                    }
                }
                val ends = HashSet<Int>()
                var e = n
                while (e > 0) { ends.add(e); e = from[e] }
                return best[n] to ends
            }
            val sung = verses.filterValues { it.isNotEmpty() }
            val worth = sung.mapValues { (_, l) -> FloatArray(l.size) { joint(l, it) } }
            return listOf(1, 2, 4, 8).map { u -> sung.mapValues { (v, l) -> split(l, u, worth.getValue(v)) } }
                .minByOrNull { r -> r.values.sumOf { it.first.toDouble() } }?.mapValues { it.value.second } ?: emptyMap()
        }

        private fun segments(syls: List<Syl>, here: List<Sign>): List<Seg> {
            val segs = ArrayList<Seg>()
            var c = 0
            syls.forEachIndexed { k, s ->
                // Akkorde vor der Silbe (Auftakt, gehaltener Ton) stehen für sich, der auf ihrem Anfang über ihr
                while (c < here.size && here[c].at < s.at) segs.add(Seg(here[c++].text, "", inWord = segs.lastOrNull()?.inWord == true))
                val own = if (c < here.size && here[c].at == s.at) here[c++].text else null
                val glued = s.hyphen && k < syls.lastIndex
                val last = segs.lastOrNull()
                if (own == null && last != null && last.text.isNotEmpty())
                    segs[segs.lastIndex] = last.copy(text = last.text + (if (last.inWord) "" else " ") + s.text, inWord = glued)
                else segs.add(Seg(own, s.text, glued))
            }
            while (c < here.size) segs.add(Seg(here[c++].text, ""))
            return segs
        }

        private fun bars(from: Int, to: Int, heads: List<Sign>) {
            var row = ArrayList<Bar>()
            fun flush() { if (row.isNotEmpty()) out.add(Line.Bars(row)); row = ArrayList() }
            // ohne einen einzigen Akkord sagen leere Takte nichts
            val a = score.measureStarts[from]; val z = score.measureStarts[to]
            if (chords.none { it.at in a until z }) return
            for (i in from until to) {
                val m = score.measures[i]
                val s = score.measureStarts[i]
                // Auftakt ohne Akkord: „%“ (wie der Takt davor) wäre dort falsch
                if (i == 0 && m.length < m.full && chords.none { it.at < s + m.length }) continue
                heads.filter { it.at in s until s + m.length }.forEach { flush(); gap(); out.add(Line.Head(it.text)) }
                val beat = TPQ * 4 / m.beatType
                row.add(Bar(chords.filter { it.at in s until s + m.length }.map { Hit((it.at - s) / beat, it.text) }, (m.length / beat).coerceAtLeast(1), m.repeatStart, m.repeatEnd))
                if (row.size == BARS) flush()
            }
            flush()
        }
    }
}
