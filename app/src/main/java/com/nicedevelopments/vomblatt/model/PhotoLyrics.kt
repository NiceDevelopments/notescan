package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/**
 * Liedtext aus dem gelesenen Text des Fotos: Textzeilen unter einzelnen Systemen (Liederbuch) bzw. zwischen den Systemen
 * (Chorsatz auf zwei Systemen) finden und jede Silbe der Note zuordnen, unter der sie steht.
 */
object PhotoLyrics {
    /** Zeichen für einen Taktstrich, der durch die Textzeile läuft (kein gelesener Text). */
    const val BAR = "\u2502"
    /** So viele Wörter braucht eine Seite mindestens – sonst sind es Anweisungen oder Handschrift. */
    private const val MIN_WORDS = 6

    private class Part(val text: String, val l: Float, val r: Float, var hyphen: Boolean) { val cx get() = (l + r) / 2 }
    /** Eine Textzeile; [y] = Mitte, bezogen auf eine waagrechte Seite ([SystemGeom.shiftAt] herausgerechnet). */
    class Row(var y: Float) { val words = ArrayList<OcrText>() }

    /** Textzeilen je System (Index in [systems]), leer, wenn die Seite kein Lied ist. */
    fun lines(texts: List<OcrText>, systems: List<SystemGeom>): List<Pair<Int, List<Row>>> {
        val words = texts.filter { !it.checked }.flatMap { it.words.ifEmpty { listOf(it) } }.filter { it.text.isNotBlank() }
        val order = systems.indices.sortedBy { systems[it].top0 }
        val found = order.mapIndexed { k, si -> si to rows(words, systems[si], order.getOrNull(k + 1)?.let { systems[it] }) }
        if (found.sumOf { (_, rows) -> rows.sumOf { it.words.count { w -> w.text.count(Char::isLetter) >= 2 } } } < MIN_WORDS) return emptyList()
        // Partitur: „subito p“ und Spielanweisungen stehen an einzelnen Stellen. Liedtext zieht sich durch die Zeile, wenigstens in einer Stimme
        // (Waldpolka 01.01.2027: Wurden sie für Liedtext gehalten, gingen die Lautstärken verloren)
        if (systems.size >= 4 && found.count { (si, rows) -> rows.any { runs(it, systems[si]) } } * 12 < systems.size) return emptyList()
        // Klaviersatz mit einzelnen Wörtern zwischen den Systemen ist kein Lied
        val grand = found.filter { (si, _) -> isGrand(systems[si]) }
        val skipGrand = grand.count { it.second.isNotEmpty() } * 2 < grand.size
        return found.filter { (si, rows) -> rows.isNotEmpty() && !(skipGrand && isGrand(systems[si])) }
    }

    private fun runs(row: Row, g: SystemGeom): Boolean =
        row.words.count { it.text.any(Char::isLetter) } >= 6 && row.words.maxOf { it.r } - row.words.minOf { it.l } > 0.4f * (g.right - g.left)

    fun place(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): List<Lyric> {
        if (systems.isEmpty()) return emptyList()
        class Anchor(val measure: Int, val tick: Int, val x: Float, val system: Int, val staff: Int)
        val anchors = score.measures.flatMapIndexed { mi, m ->
            // weitergehaltene Töne tragen keine neue Silbe
            m.chords.filter { c -> c.notes.any { it.imgX != null && it.imgY != null && !it.tieStop } }.map { c ->
                val ns = c.notes.filter { it.imgX != null && it.imgY != null }
                val y = ns.map { it.imgY!! }.average().toFloat()
                val si = systems.indices.minBy { i ->
                    val s = systems[i]
                    if (y in s.top0 - 4 * s.ls..s.bot1 + 4 * s.ls) 0f else minOf(abs(y - s.top0), abs(y - s.bot1))
                }
                Anchor(mi, c.start, ns.map { it.imgX!! }.average().toFloat(), si, c.staff)
            }
        }
        val out = ArrayList<Lyric>()
        for ((si, rows) in lines(texts, systems)) {
            val here = anchors.filter { it.system == si }
            val notes = (here.filter { it.staff != 1 && it.staff != score.below?.staff }.ifEmpty { here }).distinctBy { it.measure to it.tick }.sortedWith(compareBy({ it.measure }, { it.tick }))
            if (notes.isEmpty()) continue
            val ls = systems[si].ls
            rows.forEachIndexed { v, row ->
                val parts = syllables(row.words, notes.first().x - 1.5f * ls)
                val at = align(parts.size, notes.size, 3 * ls) { p, n ->
                    // Silben stehen mittig unter der Note, gehaltene (Melisma) beginnen unter ihr
                    minOf(abs(parts[p].cx - notes[n].x), abs(parts[p].l - notes[n].x) + 0.5f * ls)
                }
                parts.forEachIndexed { p, part -> notes[at[p]].let { out.add(Lyric(it.measure, it.tick, v + 1, part.text, part.hyphen)) } }
            }
        }
        // Partitur ohne Liedtext: Einzelne Wörter („Solo!“) bleiben, verlesene Lautstärken („nf“, „fu“) nicht
        if ((score.ensemble?.lines?.size ?: 0) >= 4 && out.size * 2 < score.measures.size * 3) return out.filter { it.text.length >= 4 }
        return out
    }

    private fun isGrand(g: SystemGeom) = g.top1 - g.bot0 > 0.5f * g.ls

    internal val CREDIT = Regex("""©|\(c\)|copyright|http|www\.""", RegexOption.IGNORE_CASE)

    /** Textzeilen eines Systems, von oben nach unten = Strophen. */
    private fun rows(found: List<OcrText>, g: SystemGeom, next: SystemGeom?): List<Row> {
        val ls = g.ls
        val bars = found.filter { it.text == BAR && it.cy - g.shiftAt(it.cx) in g.top0..g.bot1 }.map { it.cx }
        fun barAt(w: OcrText) = bars.any { it in w.l - 0.4f * ls..w.r + 0.4f * ls }
        // später gelesen = ohne die Taktstriche gelesen
        val order = java.util.IdentityHashMap<OcrText, Int>()
        val words = found.mapIndexedNotNull { i, w -> (if (w.text == BAR) null else unbarred(w, bars, ls))?.also { order[it] = i } }
        val from = if (isGrand(g)) g.bot0 + 0.8f * ls else g.bot1 + 0.8f * ls
        val to = if (isGrand(g)) g.top1 - 0.8f * ls else minOf(g.bot1 + 16 * ls, next?.let { it.top0 - it.ls } ?: Float.MAX_VALUE)
        val rows = ArrayList<Row>()
        for (w in words.sortedBy { it.cx }) {
            if (w.b - w.t > 3f * ls || w.cx !in g.left - 4 * ls..g.right + 3 * ls) continue
            val y = w.cy - g.shiftAt(w.cx)
            if (y !in from..to || WordKind.word(w.text) != null || '=' in w.text) continue
            val row = rows.filter { abs(it.y - y) < 0.9f * ls }.minByOrNull { abs(it.y - y) } ?: Row(y).also { rows.add(it) }
            // doppelt gelesen (ganze Seite und vergrößerter Streifen): die längere Lesung gilt
            val twin = row.words.firstOrNull { minOf(it.r, w.r) - maxOf(it.l, w.l) > 0.5f * minOf(it.r - it.l, w.r - w.l) }
            if (twin != null) {
                val better = if (barAt(w) || barAt(twin)) {
                    // ohne Strich gelesen gilt – außer ihm fehlt genau der Randbuchstabe, durch den der Strich läuft („chlaf“)
                    val (old, new) = if (order.getValue(w) > order.getValue(twin)) twin to w else w to twin
                    val cut = old.text.length == new.text.length + 1 && (old.text.endsWith(new.text) || old.text.startsWith(new.text)) && old.text.all(Char::isLetter)
                    w === if (cut) old else new
                }
                    else if (odd(w.text) != odd(twin.text)) odd(twin.text) && w.text.length >= twin.text.length - 1 else w.text.length > twin.text.length
                if (better) row.words[row.words.indexOf(twin)] = w
                continue
            }
            row.words.add(w)
            row.y += (y - row.y) / row.words.size
        }
        val good = ArrayList<Row>()
        for (row in rows.sortedBy { it.y }) {
            row.words.sortBy { it.l }
            val letters = row.words.filter { w -> w.text.any(Char::isLetter) }
            // Satzzeichenreste, Lautstärke („mf“), Fingersätze
            if (letters.isEmpty() || letters.all { it.text.trim() in DYNAMICS }) continue
            if (isGrand(g) && letters.size < 3) continue
            // Akkordzeile unter dem letzten System (Satz ohne Klavier)
            if (next == null && letters.size >= 2 && letters.all { PhotoMarks.chordOf(it.text.trim()) != null }) continue
            // die Akkordzeile des nächsten Systems, die Zeile mit den Rechten
            if (letters.count { PhotoMarks.chordOf(it.text) != null } * 10 >= letters.size * 6 && next != null && row.y > to - 6 * ls) continue
            if (CREDIT.containsMatchIn(row.words.joinToString(" ") { it.text })) break
            // Strophen stehen dicht untereinander; was weiter weg steht, gehört nicht mehr zum Lied
            if (row.y - (good.lastOrNull()?.y ?: (from + 5 * ls)) > 4f * ls) break
            good.add(row)
        }
        return good
    }

    /** Ein am Wortrand als „I“, „l“ oder „|“ mitgelesener Taktstrich fällt weg; war er alles, bleibt nichts. */
    private fun unbarred(w: OcrText, bars: List<Float>, ls: Float): OcrText? {
        if (bars.isEmpty()) return w
        val per = (w.r - w.l) / w.text.length.coerceAtLeast(1)
        val near = 0.35f * ls
        var text = w.text; var l = w.l; var r = w.r
        if (text.first() in STROKES && bars.any { it in l - near..l + maxOf(near, 0.7f * per) }) { text = text.drop(1); l += per }
        if (text.length > 1 && text.last() in STROKES && bars.any { it in r - maxOf(near, 0.7f * per)..r + near }) { text = text.dropLast(1); r -= per }
        return if (text == w.text) w else if (text.isBlank()) null else w.copy(text = text, l = l, r = r)
    }

    private const val STROKES = "Il|1![]"

    /** Unwahrscheinliche Lesung: Ziffer im Wort („1s“) oder Zeichen mit Akzent als Großbuchstabe am Anfang („Îrom“ für from). */
    private fun odd(t: String) = t.any(Char::isDigit) && t.any(Char::isLetter) || t.first() in "ÎÏÌÐÞ"

    private val DYNAMICS = setOf("p", "pp", "ppp", "mp", "mf", "f", "ff", "fff", "sf", "sfz", "fp")
    private val NUMBER = Regex("""^\d{1,2}\s*[.):]*""")
    private const val DASH = "-–—‐‑"

    /** Wörter einer Zeile in Silben teilen; die Strophennummer am Anfang fällt weg. */
    private fun syllables(words: List<OcrText>, firstNote: Float): List<Part> {
        val out = ArrayList<Part>()
        words.forEachIndexed { k, w ->
            // häufige Verwechslungen: „1s“ = is, „Ġod“ (Fleck über dem G)
            var text = w.text.trim().replace('|', 'I').replace('Ġ', 'G').replace('ġ', 'g').replace(Regex("^1(?=\\p{L}+)"), "i")
            var l = w.l
            NUMBER.find(text)?.takeIf { k == 0 || w.r < firstNote }?.let { m ->
                l += (w.r - w.l) * m.value.length / text.length
                text = text.substring(m.range.last + 1)
            }
            text = text.replace(Regex("_+"), "")
            val per = (w.r - l) / text.length.coerceAtLeast(1)
            var i = 0
            while (i < text.length) {
                if (text[i] in DASH) { out.lastOrNull()?.hyphen = true; i++; continue }
                var j = i
                while (j < text.length && text[j] !in DASH) j++
                val piece = text.substring(i, j).trim()
                when {
                    piece.any { it.isLetter() } -> out.add(Part(piece, l + i * per, l + j * per, false))
                    // einzeln gelesenes Satzzeichen gehört zum Wort davor
                    piece.isNotEmpty() && piece.all { it in ",.;:!?" } && out.isNotEmpty() ->
                        out[out.lastIndex] = out.last().let { Part(it.text + piece, it.l, it.r, it.hyphen) }
                }
                i = j
            }
        }
        // Groß und klein verwechselt die Texterkennung bei kleiner Schrift („SIng“, „Je-Sus“): im Wort gilt klein
        val shout = out.count { p -> p.text.length > 1 && p.text.none(Char::isLowerCase) } * 2 > out.size
        return if (shout) out else out.mapIndexed { k, p ->
            val inWord = out.getOrNull(k - 1)?.hyphen == true
            // „AI-les“ = Alles: ein großes I hinter einem Selbstlaut ist ein l
            val text = p.text.replace(Regex("(?<=[AaEeOoUuÄäÖöÜü])I"), "l")
            // bei c, o, s … sehen Groß- und Kleinbuchstabe gleich aus: „SO“ = so, aber „AL“ = Al
            val all = text.count(Char::isLetter) > 1 && text.none(Char::isLowerCase) && text.first() in "CIKOPSUVWXZ"
            Part(if (inWord || all) text.lowercase() else text.take(1) + text.drop(1).lowercase(), p.l, p.r, p.hyphen)
        }
    }

    /** Silben der Reihe nach auf Noten verteilen (je Note eine), mit der kleinsten Summe der Abstände. */
    private fun align(parts: Int, notes: Int, sharePenalty: Float, cost: (Int, Int) -> Float): IntArray {
        if (parts == 0) return IntArray(0)
        val best = Array(parts) { FloatArray(notes) }
        val from = Array(parts) { IntArray(notes) }
        for (p in 0 until parts) {
            var low = Float.MAX_VALUE; var lowAt = 0 // günstigste frühere Note
            for (n in 0 until notes) {
                if (p == 0) { best[p][n] = cost(p, n); continue }
                val same = best[p - 1][n] + sharePenalty
                if (same < low) { best[p][n] = same + cost(p, n); from[p][n] = n } else { best[p][n] = low + cost(p, n); from[p][n] = lowAt }
                if (best[p - 1][n] < low) { low = best[p - 1][n]; lowAt = n }
            }
        }
        val at = IntArray(parts)
        at[parts - 1] = best[parts - 1].indices.minBy { best[parts - 1][it] }
        for (p in parts - 1 downTo 1) at[p - 1] = from[p][at[p]]
        return at
    }
}
