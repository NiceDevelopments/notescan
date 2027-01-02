package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/** Ein von der Texterkennung gelesenes Stück Text mit Rahmen in Fotopixeln; [words] = einzelne Wörter der Zeile. */
/**
 * Gelesener Text im Foto. [checked]: Fingersatz-Ziffer aus der doppelt geprüften Ziffernlesung (TitleReader.readDigits). [bassL]: linker Rand des
 * Buchstabens hinter einem Schrägstrich („Gm/B“). [look]: was im Bild hinter dem Akkordbuchstaben steht.
 */
data class OcrText(
    val text: String, val l: Float, val t: Float, val r: Float, val b: Float, val words: List<OcrText> = emptyList(), val checked: Boolean = false,
    val bassL: Float? = null, val look: ChordLook? = null,
    /** Tempoangabe „♩ = 72“: Notenwert vor dem „=“ in Vierteln. */
    val beat: Float? = null,
    /** Buchstabe im Kästchen: ein Formteil, kein Akkord ([Frames]). */
    val boxed: Boolean = false,
) {
    val cx: Float get() = (l + r) / 2
    val cy: Float get() = (t + b) / 2
}

/** Lage eines Klaviersystems im Foto: Ober-/Unterkante des oberen und unteren Systems, Linienabstand. */
data class SystemGeom(
    val top0: Float, val bot0: Float, val top1: Float, val bot1: Float, val left: Float, val right: Float, val ls: Float,
    /** Oberste Notenlinie als Punktfolge x0,y0,x1,y1 … – gewölbte oder schräge Seiten. */
    val topLine: FloatArray = FloatArray(0),
    /** Erkannte Taktstriche (x im Foto, ungefiltert – auch Hälse und Doppelungen möglich). */
    val bars: FloatArray = FloatArray(0),
) {
    /** Versatz der Notenlinien an Stelle x gegenüber dem Mittel (negativ = höher). */
    fun shiftAt(x: Float): Float {
        if (topLine.size < 4) return 0f
        var i = 0
        while (i + 3 < topLine.size && topLine[i + 2] < x) i += 2
        val x0 = topLine[i]; val y0 = topLine[i + 1]
        val x1 = topLine.getOrElse(i + 2) { x0 }; val y1 = topLine.getOrElse(i + 3) { y0 }
        val y = if (x1 == x0 || x <= x0) y0 else if (x >= x1) y1 else y0 + (y1 - y0) * (x - x0) / (x1 - x0)
        return y - top0
    }

    /** Zwei Notensysteme untereinander, die zusammen eine Zeile bilden. */
    val grand: Boolean get() = top1 - bot0 > 0.5f * ls

    companion object {
        /**
         * Stehen die zwei Systeme einer Zeile ohne geschweifte Klammer da (Chorsatz auf zwei Systemen), führt homr sie einzeln.
         * Hier werden sie wieder ein Paar: direkt untereinander, mit denselben Taktstrichen. Geht das nicht für alle auf, bleibt
         * alles, wie es war. Dazu je alter Nummer die neue (Gabeln merken sich die Nummer ihres Systems).
         */
        fun paired(score: Score, systems: List<SystemGeom>): Pair<List<SystemGeom>, List<Int>> {
            val same = systems to systems.indices.toList()
            if (score.ensemble != null || score.staves.toSet() != setOf(0, 1) || systems.none { !it.grand }) return same
            val out = ArrayList<SystemGeom>(); val to = IntArray(systems.size)
            val order = systems.indices.sortedBy { systems[it].top0 }
            var i = 0
            while (i < order.size) {
                val a = systems[order[i]]
                to[order[i]] = out.size
                if (a.grand) { out += a; i++; continue }
                val b = order.getOrNull(i + 1)?.let { systems[it] } ?: return same
                if (b.grand || !together(a, b)) return same
                to[order[i + 1]] = out.size
                out += a.copy(top1 = b.top0, bot1 = b.bot0, left = minOf(a.left, b.left), right = maxOf(a.right, b.right), bars = (a.bars + b.bars).sortedArray())
                i += 2
            }
            return out to to.toList()
        }

        private fun together(a: SystemGeom, b: SystemGeom): Boolean {
            val ls = (a.ls + b.ls) / 2
            if (b.top0 - a.bot0 > 22 * ls || minOf(a.right, b.right) - maxOf(a.left, b.left) < 0.7f * (a.right - a.left)) return false
            if (a.bars.isEmpty() || b.bars.isEmpty()) return true
            fun share(x: FloatArray, y: FloatArray) = x.count { v -> y.any { abs(it - v) < 1.5f * ls } } / x.size.toFloat()
            return minOf(share(a.bars, b.bars), share(b.bars, a.bars)) >= 0.6f
        }
    }
}

/** Gabel aus der Bilderkennung (vomblatt_omr._detect_hairpins), Fotokoordinaten. */
data class PhotoHairpin(val x0: Float, val x1: Float, val y: Float, val cresc: Boolean, val system: Int)

/**
 * Ordnet Text und Gabeln aus dem Foto den Takten zu: Akkordsymbole, Spielanweisungen, Formteil-Buchstaben.
 * Was nicht eindeutig zu einer bekannten Art passt (Fingersätze, Verlag, Bleistiftnotizen), bleibt weg.
 */
object PhotoMarks {
    /** Akkordsymbol in Schreibweise der App („Bb“, „F#m7“, „C/G“) oder null. */
    fun chordOf(raw: String): String? = ChordText.of(raw)

    /**
     * Akkordsymbol eines gelesenen Worts. Für das ♭ liefert die Texterkennung oft irgendein Zeichen („B»“, „D>“, „Et“, „B»maj7“, „B-D“);
     * das zählt nur, wenn im Bild wirklich eines steht ([OcrText.look]).
     */
    fun chordOf(w: OcrText): String? {
        if (w.boxed) return null
        val txt = w.text.trim().trim('[', ']', '|', '(', ')')
        chordOf(txt)?.let { return it }
        val k = w.look ?: return null
        if (txt.isEmpty() || k.sure < 0.95f || !(txt[0] == k.root || (txt[0] in "BER8" && k.root in "BE"))) return null
        // Den Schrägstrich übersieht die Texterkennung gern („CG“, „BD“ für „C/G“, „B♭/D“); so breit sind zwei Buchstaben allein nie.
        // Ob davor ein ♭ steht, entscheidet [checked].
        if (txt.length == 2 && txt[1] in 'A'..'H' && w.r - w.l in 1.8f * (w.b - w.t)..3f * (w.b - w.t)) return chordOf("${k.root}/${txt[1]}")
        // C♭ und F♭ gibt es kaum
        if (k.flat < (if (k.root == 'C' || k.root == 'F') 0.97f else 0.5f)) return null
        val rest = txt.drop(1).replace('♭', 'b').replace(" ", "")
        val tail = rest.dropWhile { !it.isLetterOrDigit() && it !in "/+°#" }
        return chordOf("${k.root}b$tail") ?: chordOf("${k.root}b/$tail").takeIf { tail.length < rest.length } ?: chordOf("${k.root}b" + tail.drop(1))
    }

    /** Gerade durch die Punkte (x, Höhe in Linienabständen) einer Akkordzeile; null, wenn sie keine klare Schräge zeigen. */
    fun slant(points: List<Pair<Float, Float>>, ls: Float): ((Float) -> Float)? {
        val n = points.size
        if (n < 3 || points.maxOf { it.first } - points.minOf { it.first } < 15 * ls) return null
        val mx = points.map { it.first }.average(); val my = points.map { it.second }.average()
        val k = points.sumOf { (it.first - mx) * (it.second - my) } / points.sumOf { (it.first - mx) * (it.first - mx) }
        if (points.any { abs(my + k * (it.first - mx) - it.second) > 0.8 }) return null
        return { x -> (my + k * (x - mx)).toFloat() }
    }

    /** Zwei Akkorde mit Abstand („G   F“), die die Texterkennung zu einem Wort „GF“ zusammengezogen hat, wieder trennen. */
    fun parted(w: OcrText): List<OcrText> {
        val txt = w.text.trim(); val h = w.b - w.t
        // „Gsus4)G“: zwei Akkorde ohne Lücke gelesen
        if (!w.checked && txt.length in 4..20 && chordOf(txt) == null) GLUED.find(txt)?.destructured?.let { (a, b) ->
            if (chordOf(a) != null && chordOf(b) != null) {
                val cut = w.l + (w.r - w.l) * a.length / txt.length
                return listOf(w.copy(text = a, r = cut), w.copy(text = b, l = cut))
            }
        }
        if (w.checked || txt.length != 2 || txt.any { it !in 'A'..'H' } || w.r - w.l <= 3f * h) return listOf(w)
        return listOf(w.copy(text = txt.take(1), r = w.l + 0.8f * h), w.copy(text = txt.drop(1), l = w.r - 0.8f * h))
    }

    private val GLUED = Regex("""^([A-H].*?(?:[sS][uU][sS][24]\)?|\)))([A-H].*)$""")

    /** Vom Buchstaben getrennt gelesene Zusätze wieder anhängen: „G(SUS“ „4)“, „C“ „(sus4)“. */
    fun joined(words: List<OcrText>): List<OcrText> {
        val out = ArrayList<OcrText>()
        for (w in words) {
            val a = out.lastOrNull(); val t = w.text.trim()
            val part = t.startsWith("(") || t.endsWith(")") && '(' !in t
            if (a != null && !w.checked && !a.checked && part && w.l - a.r in -0.5f * (a.b - a.t)..0.7f * (a.b - a.t) && a.text.trim().firstOrNull() in 'A'..'H' && chordOf(a.text.trim() + t) != null)
                out[out.size - 1] = a.copy(text = a.text.trim() + t, t = minOf(a.t, w.t), r = w.r, b = maxOf(a.b, w.b))
            else out.add(w)
        }
        return out
    }

    /**
     * Was in einer Akkordzeile steht, ist gedruckt: gleiche Höhe über dem System und gleiche Schriftgröße wie mindestens zwei gelesene Akkorde.
     * Ergebnis: die Wörter dieser Zeilen, deren Schreibweise die App nicht kennt.
     */
    private fun inChordRow(texts: List<OcrText>, systems: List<SystemGeom>): Set<OcrText> {
        val out = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<OcrText, Boolean>())
        val words = texts.filter { !it.checked && '=' !in it.text }.flatMap { it.words.ifEmpty { listOf(it) } }
        for (g in systems) {
            fun high(w: OcrText) = (g.top0 + g.shiftAt(w.cx) - w.cy) / g.ls
            val near = words.filter { high(it) in 0.5f..7f && it.cx in g.left - 2 * g.ls..g.right + 2 * g.ls }
            val (chords, others) = near.partition { chordOf(it) != null }
            for (w in others) if (chords.count { c -> abs(high(c) - high(w)) < 0.8f && (w.b - w.t) / (c.b - c.t) in 0.6f..1.6f } >= 2) out.add(w)
        }
        return out
    }

    /** Wie lange ein Ton (Stufe 0–6) in einem Zeitabschnitt mit ♭, ohne Zeichen und mit ♯ klingt, und ob er mit ♭ der tiefste ist. */
    private class Heard(val flat: Int, val plain: Int, val sharp: Int, val flatBelow: Boolean)

    private fun heard(m: Measure, from: Int, to: Int, step: Int): Heard {
        val sum = IntArray(3); var low: Pitch? = null
        for (c in m.chords) {
            val time = minOf(c.end, to) - maxOf(c.start, from)
            if (time <= 0) continue
            for (n in c.notes) {
                if (low == null || n.pitch.midi < low.midi) low = n.pitch
                if (n.pitch.step == step && n.pitch.alter in -1..1) sum[n.pitch.alter + 1] += time
            }
        }
        return Heard(sum[0], sum[1], sum[2], low != null && low.step == step && low.alter == -1)
    }

    /**
     * Gehört hinter den Akkordbuchstaben ein ♭ („b“), ein ♯ („#“) oder nichts? Entscheidend ist das Bild; ist es dort unklar, geben die Noten
     * unter dem Symbol den Ausschlag (unter einem B♭-Akkord klingt B♭, nicht B), dann die Tonart. [rare]: C♭ und F♭ kommen kaum vor.
     */
    private fun sign(k: ChordLook?, h: Heard, inKey: Boolean, rare: Boolean): String {
        val flat = k?.flat ?: 0f
        val pro = h.flat > 0 && h.flat >= 2 * h.plain
        val contra = h.plain > 0 && h.plain >= 2 * h.flat
        return when {
            flat >= (if (contra) 0.97f else 0.9f) && (pro || !rare) -> "b"
            pro && h.plain == 0 && h.flatBelow -> "b"
            contra -> if (inKey && flat >= 0.5f) "b" else ""
            flat >= (if (pro) 0.12f else if (rare) 2f else 0.6f) || inKey -> "b"
            (k?.sharp ?: 0f) >= 0.9f && h.sharp > 0 && h.sharp >= 2 * h.plain -> "#"
            else -> ""
        }
    }

    /** Wie lange die Töne des Dreiklangs im Zeitabschnitt klingen. */
    private fun fit(m: Measure, from: Int, to: Int, root: Char, alter: String, kind: String): Int {
        val r = Pitch(Pitch.STEP_LETTERS.indexOf(if (root == 'H') 'B' else root), 4, if (alter == "b") -1 else if (alter == "#") 1 else 0).midi
        val dim = kind.startsWith("dim") || kind.startsWith("m7b5")
        val third = if (dim || kind.startsWith("m") && !kind.startsWith("maj")) 3 else 4
        val tones = setOf(r % 12, (r + third) % 12, (r + if (dim) 6 else 7) % 12)
        return m.chords.sumOf { c -> maxOf(0, minOf(c.end, to) - maxOf(c.start, from)) * c.notes.count { it.pitch.midi % 12 in tones } }
    }

    private val PARTS = Regex("""^([A-H])([b#]?)([^/]*)(?:/([A-H])([b#]?))?$""")

    /**
     * Gelesenes Akkordsymbol [read] an Bild und Noten prüfen: verlorenes ♭, „B“ statt „E♭“. Der Akkord gilt in [m] von [from] bis [to].
     * Sieht das Bild einen anderen Buchstaben als die Texterkennung, sagt auch sein ♭ nichts („Dm“ am gewölbten Falz).
     */
    internal fun checked(read: String, k: ChordLook?, m: Measure, from: Int, to: Int): String {
        val (r, a, kind, bass, bassSign) = PARTS.matchEntire(read)?.destructured ?: return read
        fun step(c: Char) = Pitch.STEP_LETTERS.indexOf(c)
        fun signed(c: Char, k: ChordLook?): String = if (c == 'H') "" else sign(k?.takeIf { it.root == c }, heard(m, from, to, step(c)), m.fifths < 0 && keyAlter(m.fifths, step(c)) == -1, c == 'C' || c == 'F')
        var root = r[0]
        var alter = if (a == "#" && k != null && k.root == root && k.flat >= 0.9f && k.sharp < 0.05f) "b" else a.ifEmpty { signed(root, k) }
        // „E♭“ verschmilzt auf unscharfen Fotos zu einem „B“; seltener liest die Texterkennung „F“ oder „D“ – das zählt nur mit klarem ♭ im Bild und besser passenden Noten
        if (a.isEmpty() && k != null && k.root != root && k.sure >= 0.97f) {
            val other = signed(k.root, k); val gain = fit(m, from, to, k.root, other, kind) - fit(m, from, to, root, alter, kind)
            if (if (k.root in "BE" && root in "BE") gain >= 0 else k.sure >= 0.995f && k.flat >= 0.9f && other == "b" && gain > 0) { root = k.root; alter = other }
        }
        return "$root$alter$kind" + if (bass.isEmpty()) "" else "/$bass" + bassSign.ifEmpty { signed(bass[0], k?.bass) }
    }

    /**
     * Eingerahmte Formteile „A“, „B“, „C“ … über den Noten sehen aus wie Akkorde. Sie sind keine, wenn auf dem ganzen Blatt nur
     * einzelne Buchstaben stehen, jeder einmal, in der Folge des Alphabets und weit auseinander (Rückmeldung 31.12.2026, „Wald-Polka“).
     * [known]: Buchstaben, die schon als Formteil erkannt sind. Ergebnis: Takt → Buchstabe; null = es sind Akkorde.
     */
    internal fun sectionLetters(read: List<Triple<Int, Int, String>>, known: List<WordMark>, score: Score): List<Pair<Int, String>>? {
        if (read.isEmpty() || read.any { it.third.isEmpty() || it.third.drop(1) !in setOf("", "b", "#") }) return null
        // Der Rahmen steht über dem Taktstrich: Zur letzten Note des Takts davor gehört er nicht
        val at = read.map { (m, t, x) -> (if (t * 2 >= (score.measures.getOrNull(m)?.length ?: return null) && m + 1 < score.measures.size) m + 1 else m) to x.take(1) }.distinct()
            .let { l -> l.filter { (m, x) -> l.none { it.second == x && it.first == m - 1 } } }
        val sure = known.filter { it.text.length == 1 }.map { it.measure to it.text }
        val rows = score.ensemble?.lines?.size ?: 0
        if (inOrder((at + sure).distinct(), rows)) return at
        // Schon als Formteil gelesen, aber falsch („P“ zwischen A und B): Die übrigen vier und mehr stehen in der Reihe
        if (stray((at + sure).distinct(), rows) in sure) return at
        // Ein einzelner Buchstabe daneben ist verlesen (ein Bogen über Noten als „H“): Die Folge der übrigen verrät es
        return at.singleOrNull { one -> at.size + sure.size >= 6 && (at - one + sure).none { it.second == one.second } && inOrder((at - one + sure).distinct(), rows) }?.let { at - it }
    }

    /** Der eine Buchstabe, ohne den mindestens vier übrige in der Reihe stehen. */
    private fun stray(marks: List<Pair<Int, String>>, rows: Int): Pair<Int, String>? =
        if (marks.size < 5 || inOrder(marks, rows)) null else marks.singleOrNull { one -> (marks - one).none { it.second == one.second } && inOrder(marks - one, rows) }

    /** Buchstaben nach dem Alphabet, ab A oder B, jeder einmal und weit auseinander. */
    private fun inOrder(marks: List<Pair<Int, String>>, rows: Int): Boolean {
        val all = marks.sortedWith(compareBy({ it.first }, { it.second }))
        val letters = all.map { it.second[0] }
        // Über einer Partitur mit vielen Stimmen stehen kaum Akkordsymbole: dort genügt schon ein „A“
        if (letters.size < 3 && (rows < 4 || letters.firstOrNull() != 'A')) return false
        // „A“, „B“, „E“ mit je acht und mehr Takten dazwischen: C und D hat die Texterkennung übersehen, Akkorde wechseln nicht so selten
        if (letters.size >= 3 && letters.first() == 'A' && letters.zipWithNext().all { (a, b) -> b > a } && all.zipWithNext().all { (a, b) -> b.first - a.first >= 8 }) return true
        if (letters.first() > 'B' || letters.zipWithNext().any { (a, b) -> b - a !in 1..2 }) return false
        // Eine Mehrtaktpause zählt als ein Takt: Einmal dürfen zwei Buchstaben dicht stehen, wenn vier und mehr übers Stück verteilt sind (Lyra: „C“ = 8 Takte Pause)
        val narrow = all.zipWithNext().count { (a, b) -> b.first - a.first < 4 }
        return narrow <= (if (letters.size >= 4 && all.last().first - all.first().first >= 16) 1 else 0) && letters.last() - letters.first() + 1 <= letters.size + 1
    }

    private val REHEARSAL = Regex("""^\d{0,3}\W?([A-Z])\W?$""")

    /**
     * Rahmen von Text, der gedruckt ist: Tempoangaben, bekannte Anweisungen, Akkordsymbole über dem System,
     * Formbuchstaben und kleine Ziffern (Fingersätze, Taktzahlen). Handschrift ist meist größer oder steht
     * dort, wo kein Druck dieser Art steht – sie bleibt. Ergebnis: [l, t, r, b] in Fotokoordinaten.
     */
    fun printBoxes(all: List<OcrText>, systems: List<SystemGeom>): List<FloatArray> {
        val out = mutableListOf<FloatArray>()
        val (marks, texts) = all.partition(::isMark)
        marks.forEach { out.add(floatArrayOf(it.l, it.t, it.r, it.b)) }
        // Liedtext: ganze Textzeilen sind Druck, auch Silben, die die Texterkennung ausgelassen hat
        val sung = lyricRows(texts, systems) + PhotoLyrics.lines(texts, systems).filter { (i, _) -> systems[i].let { it.top1 - it.bot0 > 0.5f * it.ls } }.map { (i, rows) ->
            systems[i] to rows.map { r -> val h = r.words.maxOf { it.b - it.t } / 2; r.y - h to r.y + h }
        }
        for ((g, rows) in sung) for ((y0, y1) in rows) {
            var x = g.left - 3 * g.ls
            while (x < g.right + 3 * g.ls) {
                val d = g.shiftAt(x + 2 * g.ls)
                // flache Streifen: Rahmen über 2,5 Linienabstände Höhe gelten beim Freistellen nicht als Text (Bleistiftkreise)
                var y = y0 + d - 0.35f * g.ls; val end = y1 + d + 0.35f * g.ls
                while (y < end) { out.add(floatArrayOf(x, y, x + 4 * g.ls, minOf(end, y + 1.5f * g.ls))); y += 1.5f * g.ls }
                x += 4 * g.ls
            }
        }
        fun add(t: OcrText) { out.add(floatArrayOf(t.l, t.t, t.r, t.b)) }
        // Akkordzeile unter einem einzelnen System (Satz ohne Klavier): erst ab zwei Symbolen auf einer Höhe
        for (g in systems.filter { it.top1 - it.bot0 <= 0.5f * it.ls }) {
            val row = texts.flatMap { it.words.ifEmpty { listOf(it) } }.filter { t -> t.cy - g.shiftAt(t.cx) - g.bot1 in 0f..8 * g.ls && t.b - t.t <= 2.5f * g.ls && chordOf(t.text.trim()) != null }
            if (row.size >= 2 && row.maxOf { it.cy - g.shiftAt(it.cx) } - row.minOf { it.cy - g.shiftAt(it.cx) } < 1.5f * g.ls) row.forEach(::add)
        }
        val row = inChordRow(texts, systems)
        // Hohe Schriften und Klammern: Rahmen über 2,5 Linienabständen gelten beim Freistellen nicht als Text (Bleistiftkreise) – in flache Streifen teilen.
        // Ein einzelner Buchstabe kann ein Kreis sein und bleibt, wie er ist.
        fun addChord(t: OcrText, ls: Float) {
            if (t.text.trim().length < 2 || t.b - t.t <= 2.1f * ls || t.b - t.t > 5 * ls) return add(t)
            var y = t.t
            while (y < t.b) { out.add(floatArrayOf(t.l, y, t.r, minOf(t.b, y + 1.5f * ls))); y += 1.5f * ls }
        }
        for (line in texts) {
            // „über einem System“: bis 7 Linienabstände über dessen oberster Notenlinie (örtliche Höhe)
            val over = systems.firstOrNull { g -> val d = g.top0 + g.shiftAt(line.cx) - line.cy; d > 0 && d < 7 * g.ls }
            val s = over ?: systems.minByOrNull { g -> kotlin.math.abs(line.cy - (g.top0 + g.bot1) / 2) } ?: continue
            val above = over != null
            if ('=' in line.text) { addChord(line, s.ls); continue }     // „♩ = 116“ ist mit dem Notenhals oft höher als eine Textzeile
            if (WordKind.phrase(line.text, single = !line.text.trim().endsWith('.')) != null) { add(line); continue }
            val between = systems.any { g -> val y = line.cy - g.shiftAt(line.cx); g.top1 - g.bot0 > 0.5f * g.ls && y > g.bot0 && y < g.top1 }
            if (!above && WordKind.dynamicOf(line.text) != null) { add(line); continue }
            for (w in line.words.ifEmpty { listOf(line) }) {
                val txt = w.text.trim()
                val h = w.b - w.t
                when {
                    txt.isEmpty() -> {}
                    w.boxed -> add(w)
                    // Tempozahl, von der die Texterkennung nur „116“ gelesen hat: „♩ =“ steht links davor
                    s === systems.first() && above && h <= 4 * s.ls && line.words.size <= 1 && (txt.toIntOrNull() ?: 0) in 30..260 -> addChord(w.copy(l = w.l - 4 * s.ls), s.ls)
                    txt.all { it.isDigit() || it in "()[].," } && h <= 1.9f * s.ls -> add(w)          // Fingersatz, Takt-, Seitenzahl
                    WordKind.word(txt) != null || between && WordKind.phrase(txt) != null -> add(w)
                    above && chordOf(txt.trim('[', ']', '|')) != null -> addChord(w, s.ls)              // Akkordsymbol
                    above && REHEARSAL.matches(txt) -> add(w)                                          // Formteil
                    // Akkordzeile: kurze Wörter in Druckhöhe sind falsch gelesene Akkorde („FIG“ = F/G)
                    above && txt.length <= 4 && h <= 2.2f * s.ls -> add(w)
                    w in row && (txt[0] in 'A'..'H' || txt.any { !it.isLetter() }) -> addChord(w, s.ls)
                }
            }
        }
        return out
    }

    /** [texts] ohne die Wörter, deren Rahmen in [hand] steht (Handschrift, am Grau erkannt: vomblatt_stift). */
    fun withoutHand(texts: List<OcrText>, hand: List<FloatArray>): List<OcrText> {
        if (hand.isEmpty()) return texts
        fun written(t: OcrText) = hand.any { abs(it[0] - t.l) < 1f && abs(it[1] - t.t) < 1f && abs(it[2] - t.r) < 1f && abs(it[3] - t.b) < 1f }
        return texts.mapNotNull { t ->
            if (t.words.isEmpty()) return@mapNotNull t.takeUnless(::written)
            val rest = t.words.filterNot(::written)
            when (rest.size) {
                t.words.size -> t
                0 -> null
                else -> t.copy(text = rest.joinToString(" ") { it.text }, l = rest.minOf { it.l }, t = rest.minOf { it.t }, r = rest.maxOf { it.r }, b = rest.maxOf { it.b }, words = rest)
            }
        }
    }

    /** Ganze gelesene Sätze irgendwo auf dem Blatt (Erklärungen, Fußzeilen, Hinweise): Druck, sofern sie so schwarz sind wie die Noten. */
    fun textRows(lines: List<OcrText>, systems: List<SystemGeom>): List<FloatArray> {
        val ls = systems.firstOrNull()?.ls ?: return emptyList()
        return lines.filter { t ->
            val ws = t.text.trim().split(Regex("\\s+"))
            !isMark(t) && ws.size >= 3 && ws.count { w -> w.count(Char::isLetter) >= 2 } * 3 >= ws.size * 2 && ws.any { w -> w.count(Char::isLetter) >= 4 }
        }.flatMap { t -> t.words.ifEmpty { listOf(t) } }.filter { it.b - it.t <= 4 * ls }.map { floatArrayOf(it.l, it.t, it.r, it.b) }
    }

    /** Rahmen der Zeilen über den Noten, die im Titel stehen – sie erscheinen im Kopf des Notenbilds und gehören nicht in die Notiz-Ebene. */
    fun titleBoxes(lines: List<OcrText>, title: String?, systems: List<SystemGeom>): List<FloatArray> {
        val top = systems.minOfOrNull { it.top0 } ?: return emptyList()
        val name = title.orEmpty().filter(Char::isLetterOrDigit).lowercase()
        return lines.filter { t -> t.b < top && t.text.filter(Char::isLetterOrDigit).lowercase().let { it.length >= 3 && it in name } }
            .map { floatArrayOf(it.l, it.t, it.r, it.b) }
    }

    /**
     * Gedruckte Anweisungen in ganzen Wörtern, die keine Wortliste kennt („the melody well marked“): Rahmen für das Sicherheitsnetz, das
     * sie als Bildausschnitt an ihre Stelle setzt. Nicht dabei: Titel, Komponist, Fußzeile, Liedtext, Akkorde. Ob es Druck oder Handschrift
     * ist, zeigt erst das Bild (vomblatt_rest).
     */
    fun unreadText(all: List<OcrText>, systems: List<SystemGeom>): List<FloatArray> {
        val texts = all.filter { !isMark(it) && !it.checked }
        val sung = (lyricRows(texts, systems) + PhotoLyrics.lines(texts, systems).map { (i, rows) -> systems[i] to rows.map { it.y to it.y } }).map { it.first }
        val word = Regex("[\\p{L}'’\\-]{2,}[.,:;]?")
        return texts.filter { t ->
            val ws = t.text.trim().split(Regex("\\s+"))
            val i = systems.indices.filter { t.cx in systems[it].left..systems[it].right }.minByOrNull { k -> val s = systems[k]; val y = t.cy - s.shiftAt(t.cx); if (y < s.top0) s.top0 - y else if (y > s.bot1) y - s.bot1 else 0f } ?: return@filter false
            val s = systems[i]; val y = t.cy - s.shiftAt(t.cx)
            val near = when {
                y < s.top0 -> i > 0 && s.top0 - y < 5 * s.ls && s.top0 - systems[i - 1].bot1 < 16 * s.ls
                y > s.bot1 -> i + 1 < systems.size && y - s.bot1 < 5 * s.ls && systems[i + 1].top0 - s.bot1 < 16 * s.ls
                else -> y > s.bot0 && y < s.top1
            }
            near && s !in sung && t.b - t.t <= 2.4f * s.ls && ws.size >= 2 && ws.count { word.matches(it) } * 5 >= ws.size * 4 && ws.any { it.count(Char::isLetter) >= 4 } &&
                ws.sumOf { w -> w.drop(1).count(Char::isUpperCase) } <= 1 && ws.none { it.length > 1 && it[0].isUpperCase() && chordOf(it) != null } &&
                '=' !in t.text && WordKind.phrase(t.text, single = true) == null && ws.none { WordKind.word(it) != null }
        }.map { floatArrayOf(it.l, it.t, it.r, it.b) }
    }

    /**
     * Liedtext unter einzelnen Notensystemen (Melodie mit Text, Liederbuch): je System die Textzeilen als Höhenbereich,
     * bezogen auf eine waagrechte Zeile. Erst ab [LYRIC_WORDS] Wörtern auf der Seite – sonst kann es Handschrift sein.
     */
    fun lyricRows(texts: List<OcrText>, systems: List<SystemGeom>): List<Pair<SystemGeom, List<Pair<Float, Float>>>> {
        var count = 0
        val found = systems.sortedBy { it.top0 }.let { sorted ->
            sorted.mapIndexedNotNull { i, g ->
                if (g.top1 - g.bot0 > 0.5f * g.ls) return@mapIndexedNotNull null // Klaviersystem
                val end = sorted.getOrNull(i + 1)?.let { it.top0 - it.ls } ?: (g.bot1 + 12 * g.ls)
                val rows = ArrayList<FloatArray>()
                for (w in texts.filter { !it.checked }.flatMap { it.words.ifEmpty { listOf(it) } }) {
                    val y = w.cy - g.shiftAt(w.cx)
                    if (y < g.bot1 + 0.8f * g.ls || y > minOf(end, g.bot1 + 12 * g.ls) || w.cx !in g.left - 3 * g.ls..g.right + 3 * g.ls) continue
                    if (w.text.count(Char::isLetter) < 2 || w.b - w.t > 2.5f * g.ls || WordKind.word(w.text) != null) continue
                    // Akkordzeile des nächsten Systems gehört nicht dazu
                    if (i + 1 < sorted.size && y > end - 4 * g.ls && chordOf(w.text) != null) continue
                    count++
                    val h = (w.b - w.t) / 2
                    val row = rows.firstOrNull { abs(it[0] - y) < 0.9f * g.ls }
                    if (row == null) rows.add(floatArrayOf(y, h, 1f)) else { row[0] = (row[0] * row[2] + y) / (row[2] + 1); row[1] = maxOf(row[1], h); row[2]++ }
                }
                if (rows.isEmpty()) null else g to rows.map { it[0] - it[1] to it[0] + it[1] }.sortedBy { it.first }
            }
        }
        if (count < LYRIC_WORDS) return emptyList()
        // Zeilen, in denen die Texterkennung (fast) nichts gelesen hat: Der Text steht dort so weit unter den Noten wie sonst
        val single = systems.filter { it.top1 - it.bot0 <= 0.5f * it.ls }
        if (found.size * 2 < single.size) return found
        val usual = found.maxByOrNull { it.second.size }!!.let { (g, rows) -> rows.map { (it.first - g.bot1) / g.ls to (it.second - g.bot1) / g.ls } }
        return single.map { g ->
            val own = found.firstOrNull { it.first === g }?.second.orEmpty()
            g to (own + usual.map { g.bot1 + it.first * g.ls to g.bot1 + it.second * g.ls }
                .filter { (a, b) -> own.none { a < it.second && b > it.first } }).sortedBy { it.first }
        }
    }

    private const val LYRIC_WORDS = 6

    /** Keine gelesenen Wörter, sondern Zeichen aus dem Bild (vomblatt_tempo): Strichelung, „♫ = ♩³♪“, „♩. = ♩“ ([OcrText.beat] = Wert links, dahinter der rechte). */
    const val DASHES = "\u2504"
    const val SWING_SIGN = "\u266B=\u2669\u266A"
    const val EQUATION = "\u2669="
    private fun isMark(t: OcrText) = t.text == DASHES || t.text == SWING_SIGN || t.text.startsWith(EQUATION)

    /** Anweisungen, hinter denen eine Strichelung stehen kann („rit. - - -“). */
    internal val DASHED = setOf(WordKind.RIT, WordKind.ACCEL, WordKind.CRESC, WordKind.DIM)

    internal val FIXED = setOf(WordKind.FINE, WordKind.DC, WordKind.DC_AL_CODA, WordKind.DS, WordKind.DS_AL_CODA, WordKind.TO_CODA, WordKind.CODA, WordKind.SEGNO, WordKind.REHEARSAL)

    /** „ca. 94“ vor der Metronomzahl, auch als „ca, 94“ gelesen */
    internal const val ABOUT = "(?:c(?:a|irca|irka)?|env(?:iron)?|approx|about|etwa|um)[.,:]*\\s*"
    private val METRONOME = Regex("=\\s*(?:$ABOUT)?(\\d{2,3})(?!\\d)", RegexOption.IGNORE_CASE)
    internal fun metronome(text: String): Int? = METRONOME.find(text)?.groupValues?.get(1)?.toInt()?.takeIf { it in 30..300 }

    /** Tempowort und Metronomzahl desselben Takts gehören zusammen; doppelt Gelesenes zählt einmal. */
    private fun merged(words: List<WordMark>): List<WordMark> {
        val out = ArrayList<WordMark>()
        for ((_, ws) in words.filter { it.kind == WordKind.TEMPO }.groupBy { it.measure to it.tick }) {
            val num = ws.filter { it.bpm != null }.maxByOrNull { it.text.length }
            if (num == null) { out.addAll(ws); continue }
            val text = num.text.ifEmpty { ws.filter { it.bpm == null }.maxByOrNull { it.text.length }?.text ?: "" }
            out.add(num.copy(text = text))
        }
        return words.filter { it.kind != WordKind.TEMPO } + out
    }

    private class Anchor(val measure: Int, val tick: Int, val x: Float, val y: Float, val staff: Int = 0)

    private val TIMES = Regex("(?:(?:play|spiele?n?|jouer|suonare|tocar)\\s*)?\\(?\\s*(?:([3-9])\\s*(?:[x×X]|times|mal|fois|volte|veces)|[x×]\\s*([3-9]))\\s*\\)?(?:\\s*(?:spielen|play))?\\.?", RegexOption.IGNORE_CASE)
    private val VOLTA = Regex("[\\[|(]?\\s*[1-9]\\s*[.,](?:\\s*[-–,.+&u]?\\s*[1-9]\\s*[.,]?)*\\s*")

    /** Wie oft gespielt wird („3×“, „play 4 times“); null = keine solche Angabe. */
    internal fun timesOf(text: String): Int? = TIMES.matchEntire(text.trim())?.let { m -> (m.groupValues[1] + m.groupValues[2]).toInt() }

    /** Nummern einer Klammer („1., 2.“, „1.–3.“); leer = keine. */
    internal fun voltasOf(text: String): List<Int> = if (VOLTA.matches(text)) MusicXml.voltaNumbers(text.replace('–', '-')).filter { it in 1..9 } else emptyList()

    /**
     * Anweisungen in Worten, die die App nicht kennt, aber zeigen soll: ganze Zeilen zwischen den Notenzeilen einer Partitur mit wenigstens einem richtigen Wort.
     * Mehrzeiliges gehört zusammen; die Folgezeilen haben einen leeren Text.
     */
    internal fun remarks(texts: List<OcrText>, systems: List<SystemGeom>): Map<OcrText, String> {
        val top = systems.minByOrNull { it.top0 } ?: return emptyMap(); val low = systems.maxBy { it.bot1 }
        val lines = texts.filter { t ->
            val ls = top.ls
            val said = t.text.trim()
            !t.checked && t.l > top.left + 3 * ls && t.r < systems.maxOf { it.right } + 6 * ls && t.b - t.t < 3 * ls && t.cy - top.shiftAt(t.cx) > top.bot1 && t.cy - low.shiftAt(t.cx) < low.bot1 + 7 * ls &&
                '=' !in said && WordKind.phrase(said) == null && WordKind.dynamicOf(said) == null && !PhotoLyrics.CREDIT.containsMatchIn(said) &&
                said.count { it.isLetter() || it.isWhitespace() } >= 0.7f * said.length &&
                Regex("\\p{L}{4,}").findAll(said).any { w -> w.value.any { it.lowercaseChar() in "aeiouyäöüàèéìòùâêîôû" } && w.value.drop(2).none(Char::isUpperCase) }
        }.sortedBy { it.t }
        val groups = ArrayList<MutableList<OcrText>>()
        for (t in lines) {
            val g = groups.firstOrNull { g -> g.last().let { abs(it.l - t.l) < 1.2f * top.ls && t.cy - it.cy in 0.8f * top.ls..2.8f * top.ls } }
            if (g != null) g.add(t) else groups.add(mutableListOf(t))
        }
        // „^Solo!“, „p Solo!“: das Zeichen davor hängt am Wort
        return groups.flatMap { g -> g.mapIndexed { i, t -> t to if (i > 0) "" else g.joinToString(" ") { it.text.trim() }.replace(Regex("^[VvPp^]\\s?(?=[Ss]olo\\b)"), "").replaceFirstChar(Char::uppercase) } }.toMap()
    }

    private val JUMPS = setOf(WordKind.DC, WordKind.DC_AL_CODA, WordKind.DS, WordKind.DS_AL_CODA, WordKind.FINE)

    /**
     * Klammern mit mehreren Nummern und „3×“ am Wiederholungsstrich. homr zählt Klammern nur durch (1, 2, 3 …); steht über dem Klammeranfang
     * „1., 2.“, gilt das, und die folgenden zählen von dort weiter. [at]: Takt und x der Notenanfänge je System.
     */
    private fun repeats(score: Score, texts: List<OcrText>, systems: List<SystemGeom>, at: Map<Int, List<Pair<Int, Float>>>): Score {
        val ms = score.measures
        if (ms.none { it.volta > 0 || it.repeatEnd }) return score
        /** Nebeneinander stehende Wörter („1.“ „2.“) gehören zusammen. */
        val items = texts.flatMap { line ->
            val ws = line.words.ifEmpty { listOf(line) }.sortedBy { it.l }
            val out = ArrayList<OcrText>()
            for (w in ws) {
                val p = out.lastOrNull()
                if (p != null && w.l - p.r < 1.2f * (p.b - p.t)) out[out.size - 1] = OcrText(p.text + " " + w.text, p.l, minOf(p.t, w.t), w.r, maxOf(p.b, w.b)) else out.add(w)
            }
            if (out.any { it.text == line.text }) out else out + line
        }
        fun above(si: Int, t: OcrText): Float { val s = systems[si]; return (s.top0 + s.shiftAt(t.cx) - t.cy) / s.ls }
        val out = ms.toMutableList()
        var next = 0
        var i = 0
        while (i < ms.size) {
            val v = ms[i].volta
            if (v == 0) { if (ms[i].repeatStart) next = 0; i++; continue }
            var j = i
            while (j + 1 < ms.size && ms[j + 1].volta == v && !ms[j].voltaClosed) j++
            val si = at.entries.firstOrNull { e -> e.value.any { it.first == i } }?.key
            val read = si?.let {
                val x = at[it]!!.filter { p -> p.first == i }.minOf { p -> p.second }
                val before = at[it]!!.filter { p -> p.first == i - 1 }.maxOfOrNull { p -> p.second } ?: Float.NEGATIVE_INFINITY
                items.filter { t -> above(it, t) in 0.8f..8f && t.l > before && t.l < x + 4 * systems[it].ls }.map { t -> voltasOf(t.text) }.filter { n -> n.isNotEmpty() }.maxByOrNull { n -> n.size }
            }?.takeIf { it.size > 1 || it[0] == next + 1 }
            val ns = read ?: if (next > 0 && v != 1) listOf(maxOf(v, next + 1)) else listOf(v)
            for (k in i..j) out[k] = out[k].copy(volta = ns[0], voltaMore = ns.drop(1))
            next = ns.last(); i = j + 1
        }
        // „2.“ hinter dem ersten Schluss übersehen (neue Seite, neue Zeile): Steht die Zahl über dem nächsten Takt, beginnt dort der zweite
        for (k in 1 until ms.size) if (out[k].volta == 0 && out[k - 1].volta == 1 && out[k - 1].repeatEnd) for ((si, notes) in at) {
            val x = notes.filter { it.first == k }.minOfOrNull { it.second } ?: continue
            val s = systems[si]; val from = notes.filter { it.first == k - 1 }.maxOfOrNull { it.second } ?: (s.left - s.ls)
            if (items.any { t -> voltasOf(t.text) == listOf(2) && above(si, t) in -0.5f..8f && t.l > from && t.l < x + 4 * s.ls }) { out[k] = out[k].copy(volta = 2, voltaClosed = true); break }
        }
        for (t in items) {
            val n = timesOf(t.text) ?: continue
            val si = systems.indices.filter { above(it, t) in 0.5f..7f }.minByOrNull { above(it, t) } ?: continue
            // der Wiederholungsstrich, über dem die Zahl steht: letzte Note des Takts knapp davor
            val hit = at[si].orEmpty().filter { ms[it.first].repeatEnd }.groupBy { it.first }.mapValues { e -> e.value.maxOf { it.second } }
                .filter { t.cx > it.value - 8 * systems[si].ls }.maxByOrNull { it.value }?.key ?: continue
            out[hit] = out[hit].copy(times = n)
        }
        return score.copy(measures = out)
    }

    /** „A.“ in „A. Skrjabin“: ein abgekürzter Vorname, kein Akkord. */
    private fun isInitial(w: OcrText, line: OcrText): Boolean {
        val next = line.words.getOrNull(line.words.indexOfFirst { it === w } + 1)?.text ?: return false
        return line.words.any { it === w } && Regex("[A-Z]\\.").matches(w.text.trim()) && next.count(Char::isLetter) >= 3 && next[0].isUpperCase() && chordOf(next) == null
    }

    /** [hasSheetTempo]: Metronomzahl schon vom Blatt gelesen – dann gilt die, nicht das Tempowort. */
    fun place(score: Score, all: List<OcrText>, pins: List<PhotoHairpin>, systems: List<SystemGeom>, hasSheetTempo: Boolean = false): Score {
        if (systems.isEmpty()) return score
        val (marks, texts) = all.partition(::isMark)
        val anchors = score.measures.flatMapIndexed { mi, m ->
            // je Notenzeile für sich (beide Klavierhände gemeinsam): die mittlere Höhe mehrerer Stimmen läge in einer falschen Zeile
            m.chords.filter { c -> c.notes.any { it.imgX != null } }.groupBy { it.start to (if (it.staff > 1) it.staff else 0) }.map { (at, cs) ->
                val start = at.first
                val ns = cs.flatMap { it.notes }.filter { it.imgX != null && it.imgY != null }
                Anchor(mi, start, ns.minOf { it.imgX!! }, ns.map { it.imgY!! }.average().toFloat(), at.second)
            }
        }
        if (anchors.isEmpty()) return score
        fun systemOfAnchor(a: Anchor) = systems.indices.minByOrNull { i -> val s = systems[i]; if (a.y in s.top0 - s.ls * 4..s.bot1 + s.ls * 4) 0f else minOf(abs(a.y - s.top0), abs(a.y - s.bot1)) }!!
        val bySystem = anchors.groupBy { systemOfAnchor(it) }

        fun nearest(si: Int, x: Float): Anchor? = bySystem[si]?.minByOrNull { abs(it.x - x) }

        val words = mutableListOf<WordMark>()
        val levels = mutableListOf<DynamicMark>()
        val read = mutableListOf<Triple<Anchor, String, ChordLook?>>()
        val spots = mutableListOf<Pair<Int, OcrText>>() // zu [read]: System und Rahmen

        // Sätze ohne Klavier setzen die Akkorde gern unter das unterste System
        val rowSize = score.ensemble?.lines?.count { it.staff != 1 } ?: 0
        val lowest = if (rowSize > 0 && systems.size % rowSize == 0) systems.indices.sortedBy { systems[it].top0 }.filterIndexed { i, _ -> i % rowSize == rowSize - 1 }.toSet() else emptySet()

        // Zone eines Texts: 0 = über dem System, 1 = zwischen den Systemen, 2 = unter dem Bass-System
        fun locate(t: OcrText, known: Boolean = false): Pair<Int, Int>? {
            var best: Pair<Int, Int>? = null
            var bestD = Float.MAX_VALUE
            systems.forEachIndexed { i, s ->
                val y = t.cy - s.shiftAt(t.cx)
                val (zone, d) = when {
                    y < s.top0 -> 0 to (s.top0 - y)
                    y > s.bot0 && y < s.top1 -> 1 to 0f
                    y > s.bot1 -> 2 to (y - s.bot1)
                    else -> -1 to Float.MAX_VALUE // im System selbst: keine Anweisung
                }
                val limit = if (zone == 0) s.ls * (if (i == 0) (if (known) 10f else 5.5f) else 7f) else if (zone == 2 && i in lowest) s.ls * 8f else s.ls * 5f
                if (zone >= 0 && d <= limit && d < bestD) { bestD = d; best = i to zone }
            }
            return best
        }

        /** System, hinter dessen Ende [t] in Höhe seiner Notenlinien steht. */
        fun beside(t: OcrText): Int? = systems.indices.firstOrNull { i -> val s = systems[i]; t.l > s.right - s.ls && t.cy - s.shiftAt(s.right) in s.top0 - s.ls..s.bot1 + s.ls }

        /** Strichelung rechts neben einer Anweisung: Takt und Tick, an denen sie endet; am Zeilenende geht sie in der nächsten Zeile weiter. */
        fun dashesAfter(t: OcrText, si: Int, zone: Int): Pair<Int, Int>? {
            val s = systems[si]
            val dashes = marks.filter { it.text == DASHES }.mapNotNull { d -> locate(d)?.let { d to it } }
            val d = dashes.filter { (d, at) -> at == si to zone && d.l - t.r in -1.5f * s.ls..7f * s.ls && abs((d.cy - s.shiftAt(d.cx)) - (t.cy - s.shiftAt(t.cx))) < 1.3f * s.ls }.minByOrNull { it.first.l }?.first ?: return null
            var end = si to d.r
            if (d.r > s.right - 5 * s.ls && si + 1 < systems.size) {
                val n = systems[si + 1]
                val first = bySystem[si + 1]?.minOfOrNull { it.x } ?: n.left
                dashes.filter { (q, at) -> at == si + 1 to zone && q.l < first + 3 * n.ls }.minByOrNull { it.first.l }?.let { end = si + 1 to it.first.r }
            }
            val last = bySystem[end.first]?.filter { it.x <= end.second + systems[end.first].ls * 0.5f }?.maxByOrNull { it.x } ?: return null
            val m = score.measures[last.measure]
            return last.measure to (m.chords.map { it.start }.filter { it > last.tick }.minOrNull() ?: m.length)
        }

        val lateSegnos = mutableListOf<WordMark>()
        val atBar = java.util.IdentityHashMap<WordMark, Int>() // Coda-Zeichen → Takt, hinter dessen letzter Note es steht
        fun addWord(t: OcrText, kind: WordKind, si: Int, zone: Int) {
            val s = systems[si]
            val a = nearest(si, t.l + s.ls * 0.4f) ?: return
            val staff = if (score.ensemble != null && kind == WordKind.TECHNIQUE) a.staff else if (zone == 2) 1 else 0
            // „Fine“, „D.C.“ stehen am Taktende: der Takt, in dem der Text endet
            // kleines Segno am Zeilenende, hinter der letzten Note: nicht das Ziel, sondern die Stelle, an der zurückgesprungen wird
            // (Liederbücher schreiben „D.S. al 𝄌“ klein unter den Text, dort fehlt es oft)
            if (kind == WordKind.SEGNO && bySystem[si]?.none { it.x >= t.cx - s.ls } == true) {
                lateSegnos.add(WordMark(a.measure, a.tick, 0, "D.S.", WordKind.DS, place = -1)); return
            }
            val anchor = when (kind) {
                WordKind.FINE, WordKind.DC, WordKind.DC_AL_CODA, WordKind.DS, WordKind.DS_AL_CODA, WordKind.TO_CODA ->
                    // letzte Note links von der Textmitte: „To Coda“ steht mittig über dem letzten Schlag und ragt oft
                    // über den Taktstrich (Prüfblatt Sprungzeichen, Mate 9)
                    bySystem[si]?.filter { it.x < t.cx }?.maxByOrNull { it.x } ?: a
                // Segno markiert den Anfang: die Note unter bzw. gleich rechts vom Zeichen (steht oft über dem Taktstrich)
                WordKind.SEGNO -> bySystem[si]?.filter { it.x >= t.cx - s.ls * 1.0f }?.minByOrNull { it.x } ?: a
                else -> a
            }
            // wie gedruckt über, zwischen oder unter den Systemen; Sprünge und Formteile stehen immer oben
            val place = if (kind in FIXED) -1 else zone
            val until = if (kind in DASHED) dashesAfter(t, si, zone) else null
            val mark = WordMark(anchor.measure, anchor.tick, staff, WordKind.tidy(t.text.trim()), kind, place = place, untilMeasure = until?.first ?: -1, untilTick = until?.second ?: 0)
            words.add(mark)
            if (kind == WordKind.CODA) {
                val last = bySystem[si]?.filter { it.x < t.cx - s.ls * 0.5f }?.maxByOrNull { it.x }
                if (last != null && bySystem[si]!!.none { it.measure == last.measure && it.x > last.x }) atBar[mark] = last.measure
            }
        }

        /** „Allegro ♩ = 120“: Tempowort (falls eins davor steht), Notenwert und Zahl. */
        fun addMetronome(t: OcrText) {
            val n = metronome(t.text) ?: return
            val (si, zone) = locate(t) ?: return
            if (zone != 0) return
            val s = systems[si]
            val a = nearest(si, t.l + s.ls * 0.4f) ?: return
            val first = bySystem[si]?.minByOrNull { it.x }
            // links von der ersten Note: gilt ab Taktbeginn
            val at = if (first === a) 0 else a.tick
            val word = t.text.substringBefore('=').split(Regex("\\s+")).filter { w -> w.count(Char::isLetter) >= 3 }.joinToString(" ").trim('(', '[', ' ', '-')
            words.add(WordMark(a.measure, at, 0, word, WordKind.TEMPO, bpm = n * (t.beat ?: 1f), beat = BeatUnit.of(t.beat ?: 1f), place = 0))
        }

        for (t in marks) {
            if (t.text == DASHES) continue
            val (si, zone) = locate(t) ?: continue
            if (zone != 0) continue
            val a = nearest(si, t.l + systems[si].ls * 0.4f) ?: continue
            val at = if (a === bySystem[si]?.minByOrNull { it.x }) 0 else a.tick
            if (t.text == SWING_SIGN) words.add(WordMark(a.measure, at, 0, "", WordKind.SWING, beat = BeatUnit.EIGHTH, place = 0))
            else words.add(WordMark(a.measure, at, 0, "", WordKind.TEMPO, beat = BeatUnit.of(t.beat ?: 1f), beatTo = BeatUnit.of(t.text.removePrefix(EQUATION).toFloatOrNull() ?: 1f), place = 0))
        }

        // Wörter des Liedtexts sind keine Akkorde („A“ am Zeilenanfang) und keine Anweisungen
        val sung = PhotoLyrics.lines(texts, systems)
        val sungWords = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<OcrText, Boolean>())
        for ((_, rows) in sung) for (r in rows) sungWords.addAll(r.words.filterNot { it.boxed })

        // Manche Ausgaben setzen Akkorde linksbündig zur Note, andere mittig darüber. Bei breiten („F/G“) macht das ein
        // Achtel aus – was hier gilt, zeigen die breiten Symbole der Seite selbst.
        val wide = texts.filter { it !in sungWords }.flatMap { l -> l.words.ifEmpty { listOf(l) } }.filter { it !in sungWords }.mapNotNull { w ->
            if (chordOf(w) == null) return@mapNotNull null
            val (si, zone) = locate(w) ?: return@mapNotNull null
            val ls = systems[si].ls
            if (zone != 0 || w.r - w.l < 2f * ls) return@mapNotNull null
            fun off(x: Float) = nearest(si, x)?.let { (abs(it.x - x) / ls).coerceAtMost(2f) }
            (off(w.l + ls * 0.5f) ?: return@mapNotNull null) to (off(w.cx) ?: return@mapNotNull null)
        }
        val centred = wide.size >= 3 && wide.sumOf { it.second.toDouble() } < 0.6 * wide.sumOf { it.first.toDouble() }

        val row = inChordRow(texts, systems)
        val remarks = if (score.ensemble != null && sung.isEmpty()) remarks(texts.filter { it.text.isNotBlank() }, systems) else emptyMap()
        for (line in texts) {
            if (line in sungWords || (line.words.isNotEmpty() && line.words.all { it in sungWords })) continue
            if ('=' in line.text) { addMetronome(line); continue }
            // „ten“ ist ohne Punkt eher eine Silbe des Liedtexts als „tenuto“
            val whole = WordKind.phrase(line.text, single = !line.text.trim().endsWith('.'))
            // über der ersten Zeile stehen Titel und Namen; ein bekanntes Tempowort als ganze Zeile darf auch weiter oben stehen
            // „D.C. al Coda“ steht oft rechts neben dem letzten Takt, auf Höhe der Notenlinien
            if (whole in JUMPS) beside(line)?.let { addWord(line, whole!!, it, 0); continue }
            val (si, zone) = locate(line, whole == WordKind.TEMPO) ?: continue
            val s = systems[si]
            if (whole != null && !(whole == WordKind.TEMPO && zone != 0)) { addWord(line, whole, si, zone); continue }
            // „più p“, „pppp“: das Wort als Anweisung, die Lautstärke als Zeichen (homr liest höchstens „ppp“ und den Zusatz gar nicht)
            val level = if (zone == 0) null else WordKind.dynamicOf(line.text)
            if (level != null) {
                val a = nearest(si, line.cx) ?: continue
                // im Satz steht die Lautstärke einmal unter der obersten Stimme, das Wort dazu gehört daneben
                val staff = if (score.ensemble != null) score.rows.first() else if (zone == 2 && s.top1 - s.bot0 > 0.5f * s.ls) 1 else 0
                if (level.first.isNotEmpty()) words.add(WordMark(a.measure, a.tick, staff, level.first, WordKind.EXPR, place = zone))
                levels.add(DynamicMark(a.measure, a.tick, staff, level.second))
                continue
            }
            // Partitur: gedruckte Anweisungen einer Stimme („Triangel“, „Becken 1. x tacet!“) stehen über ihr
            remarks[line]?.let { said ->
                if (said.isNotEmpty()) nearest(si, line.l + s.ls * 0.4f)?.let { a -> words.add(WordMark(a.measure, a.tick, a.staff, said, WordKind.TECHNIQUE, place = 0)) }
                continue
            }
            for (w in line.words.ifEmpty { listOf(line) }) {
                if (w.boxed) {
                    // Der Kasten steht über dem Taktstrich oder der ersten Note: Näher an der letzten Note des Takts davor gehört er zum nächsten
                    val a = nearest(si, w.cx) ?: continue
                    val m = if (a.tick * 2 >= score.measures[a.measure].length && a.measure + 1 < score.measures.size) a.measure + 1 else a.measure
                    words.add(WordMark(m, 0, 0, w.text, WordKind.REHEARSAL))
                    continue
                }
                if (w in sungWords) continue
                val txt = w.text.trim().trim('[', ']', '|', '(', ')')
                if (txt.isEmpty() || txt.all { it.isDigit() || it in ".,()" }) continue // Fingersätze, Zahlen
                if (isInitial(w, line)) continue
                // zwischen den Klaviersystemen steht kein Liedtext: dort auch einzelne Ausdruckswörter („dolce  rit.“)
                val kind = WordKind.word(txt) ?: if (zone == 1 && s.top1 - s.bot0 > 0.5f * s.ls) WordKind.phrase(txt) else null
                if (kind != null && kind != WordKind.TEMPO) { addWord(w, kind, si, zone); continue }
                if (zone != 0 && !(zone == 2 && si in lowest)) continue
                val firstX = bySystem[si]?.minOfOrNull { it.x } ?: continue
                // Formteil-Buchstabe, oft mit der Taktzahl davor zusammengelesen („9B“, „[A]“)
                val letter = REHEARSAL.matchEntire(txt)?.groupValues?.get(1)
                if (zone == 0 && letter != null && w.r < firstX - s.ls * 0.3f) {
                    if (letter == "I" && words.none { it.text == "H" }) continue // ein Strich, etwa vom Klammerrand
                    val a = nearest(si, firstX) ?: continue
                    words.add(WordMark(a.measure, 0, 0, letter, WordKind.REHEARSAL))
                    continue
                }
                // unbekannter Zusatz: wenigstens den Akkord davor, wenn das Bild den Buchstaben bestätigt
                val chord = chordOf(w) ?: (if (w in row && w.look != null && w.look.sure >= 0.95f && w.look.root == txt[0]) ChordText.start(txt) else null) ?: continue
                // Akkordsymbole stehen dicht über dem System
                if (zone == 0 && s.top0 + s.shiftAt(w.cx) - w.b > s.ls * 6f) continue
                val a = nearest(si, if (centred) w.cx else w.l + s.ls * 0.5f) ?: continue
                // hinter dem Buchstaben steht eine Klammer oder „sus“: Darauf ist ChordEye nicht trainiert, ein ♭ braucht dann die Noten als Beleg
                val look = if ('(' in w.text || "sus" in chord) w.look?.let { it.copy(flat = minOf(it.flat, 0.89f), sharp = minOf(it.sharp, 0.89f)) } else w.look
                read.add(Triple(a, chord, look)); spots.add(si to w)
            }
        }

        // Zwei verschiedene Akkorde beim selben Anschlag: Der rechte gehört zum nächsten freien (in engen Zeilen rücken Symbole nach links)
        val taken = read.map { it.first }.toMutableSet()
        val moved = mutableListOf<Triple<Anchor, OcrText, Anchor>>()
        for (i in read.indices.sortedBy { spots[it].second.l }) {
            val (si, w) = spots[i]; val ls = systems[si].ls; val a = read[i].first
            if (read.indices.none { j -> j != i && read[j].first === a && spots[j].first == si && spots[j].second.r <= w.l + 0.3f * ls }) continue
            // dasselbe Symbol noch einmal gelesen: geht mit
            val twin = moved.firstOrNull { (from, o, _) -> from === a && w.cx > o.l && w.cx < o.r }
            if (twin != null) { read[i] = Triple(twin.third, read[i].second, read[i].third); continue }
            val next = bySystem[si]!!.filter { it.x > a.x && (it.measure > a.measure || it.tick > a.tick) }.minByOrNull { it.x } ?: continue
            if (next in taken || next.x - w.l > 6 * ls) continue
            taken.add(next); moved.add(Triple(a, w, next)); read[i] = Triple(next, read[i].second, read[i].third)
        }
        // jede Stelle einmal (manches Symbol ist mehrfach gelesen), dann an Bild und Noten prüfen
        val single = read.distinctBy { it.first.measure to it.first.tick }
        val parts = sectionLetters(single.map { Triple(it.first.measure, it.first.tick, it.second) }, words.filter { it.kind == WordKind.REHEARSAL }, score)
        parts?.forEach { (m, letter) -> words.add(WordMark(m, 0, 0, letter, WordKind.REHEARSAL)) }
        if (parts != null) stray(words.filter { it.kind == WordKind.REHEARSAL && it.text.length == 1 }.map { it.measure to it.text }.distinct(), score.ensemble?.lines?.size ?: 0)
            ?.let { (m, x) -> words.removeAll { it.kind == WordKind.REHEARSAL && it.measure == m && it.text == x } }
        val seen = if (parts == null) single else emptyList()
        val chords = seen.map { (a, chord, look) ->
            val m = score.measures[a.measure]
            val to = seen.filter { it.first.measure == a.measure && it.first.tick > a.tick }.minOfOrNull { it.first.tick } ?: m.length
            ChordSymbol(a.measure, a.tick, checked(chord, look, m, a.tick, to))
        }

        val hairpins = pins.mapNotNull { p ->
            val si = p.system.takeIf { it in systems.indices } ?: return@mapNotNull null
            val list = bySystem[si] ?: return@mapNotNull null
            // Trennstriche des Liedtexts sehen einer schmalen Gabel ähnlich
            val mid = p.y - systems[si].shiftAt((p.x0 + p.x1) / 2)
            if (sung.any { (i, rows) -> i == si && rows.any { abs(it.y - mid) < 1.2f * systems[si].ls } }) return@mapNotNull null
            val start = list.filter { it.x >= p.x0 - systems[si].ls * 1.5f }.minByOrNull { it.x } ?: return@mapNotNull null
            val endA = list.filter { it.x <= p.x1 + systems[si].ls * 0.5f }.maxByOrNull { it.x } ?: return@mapNotNull null
            // Ende: bis zur nächsten Note nach der letzten überspannten (bzw. Taktende)
            val m = score.measures[endA.measure]
            val next = m.chords.map { it.start }.filter { it > endA.tick }.minOrNull() ?: m.length
            if (endA.measure < start.measure || (endA.measure == start.measure && next <= start.tick)) return@mapNotNull null
            Hairpin(start.measure, start.tick, endA.measure, next, p.cresc)
        }

        // bei transponierenden Stimmen stehen die Köpfe woanders, als die klingende Tonhöhe sagt
        val fingered = if (score.written !== score) score else fingerings(score, texts, systems)

        for (w in lateSegnos) {
            val before = words.any { it.kind == WordKind.SEGNO && it.measure < w.measure }
            if (!before) { words.add(w.copy(text = "Segno", kind = WordKind.SEGNO)); continue }
            if (words.any { it.kind in setOf(WordKind.DS, WordKind.DS_AL_CODA) && it.measure in w.measure - 1..w.measure + 1 }) continue
            val coda = words.filter { it.kind == WordKind.CODA && it.measure > w.measure }.minByOrNull { it.measure }
            words.add(if (coda == null) w else w.copy(text = "D.S. al ${coda.text}", kind = WordKind.DS_AL_CODA))
        }
        // Absprung zur Coda: Das Zeichen steht am Taktstrich und gehört ans Ende des Takts davor, nicht über die erste Note dahinter
        for (i in words.indices) {
            val c = words[i]; val m = atBar[c] ?: continue
            if (words.any { it.kind in setOf(WordKind.DS_AL_CODA, WordKind.DC_AL_CODA) && it.measure > m } && words.none { it.kind in JUMPS && it.measure == m }) words[i] = c.copy(measure = m, tick = score.measures[m].length)
        }
        // Die Coda beginnt oft mitten in der Zeile hinter dem „D.S. al Coda“: Ihr Zeichen steht vor dem neuen Schlüssel und damit näher am Takt davor
        for (i in words.indices) {
            val c = words[i]
            if (c.kind != WordKind.CODA || c.measure + 1 >= score.measures.size) continue
            if (words.any { it.kind in setOf(WordKind.DS_AL_CODA, WordKind.DC_AL_CODA) && it.measure == c.measure && it.tick <= c.tick }) words[i] = c.copy(measure = c.measure + 1, tick = 0)
        }
        val dedupWords = merged(words.distinctBy { Triple(it.measure, it.kind, it.text.lowercase() + (it.bpm ?: "")) })
        val tempoWord = dedupWords.firstOrNull { it.kind == WordKind.TEMPO && it.measure == 0 }
        return fingered.copy(
            words = dedupWords.sortedWith(compareBy({ it.measure }, { it.tick })),
            chordSymbols = chords.sortedWith(compareBy({ it.measure }, { it.tick })),
            hairpins = hairpins.distinct(),
            // die von homr gelesene Fassung desselben Zeichens weicht
            dynamics = if (levels.isEmpty()) score.dynamics else (score.dynamics.filter { d -> levels.none { it.measure == d.measure && abs(it.tick - d.tick) <= TPQ && d.text.isNotEmpty() && d.text[0] in it.text } } + levels.distinct()).sortedWith(compareBy({ it.measure }, { it.tick })),
            lyrics = PhotoLyrics.place(score, texts, systems),
        ).let { repeats(it, texts, systems, bySystem.mapValues { (_, l) -> l.map { a -> a.measure to a.x } }) }.let { PartNames.place(it, texts, systems) }.let(::withoutVoltaDigits).let { sc -> if (tempoWord != null && !hasSheetTempo) (tempoWord.bpm?.takeIf { tempoWord.tick == 0 }?.let(Math::round) ?: WordKind.tempoOf(tempoWord.text))?.let { sc.copy(tempo = it) } ?: sc else sc }
    }

    /**
     * Die „1.“ und „2.“ der Wiederholungsklammern sind keine Fingersätze (Gideon 01.01.2027, Waldpolka: Ziffer stand doppelt da).
     * Gemeint ist die Ziffer der Klammer über ihrer ersten Note, mindestens zwei Linienabstände über dem System – so hoch stehen
     * Fingersätze nur über hohen Noten. Von Hand eingetragene haben keine Lage im Foto und bleiben.
     */
    fun withoutVoltaDigits(score: Score): Score {
        if (score.measures.none { it.volta != 0 }) return score
        val drop = HashSet<Pair<Long, Int>>()
        score.written.measures.forEachIndexed { i, m ->
            val prev = score.measures.getOrNull(i - 1)
            if (m.volta == 0 || prev != null && prev.volta == m.volta && !prev.voltaClosed) return@forEachIndexed
            for (c in m.chords) {
                if (c.start != m.chords.filter { it.staff == c.staff && !it.isRest }.minOfOrNull { it.start }) continue
                // Mitte des Kopfs in Linienabständen unter der obersten Linie
                fun under(n: Note) = (8 - (n.pitch.diatonic - 7 * c.ottava - m.clefAt(c.staff, c.start).bottom)) / 2f
                val top = minOf(0f, c.notes.minOfOrNull(::under) ?: 0f)
                c.notes.forEachIndexed { k, n ->
                    val dy = n.fingerDy ?: return@forEachIndexed
                    if (n.finger in m.voltas && n.finger2 == null && top - (under(n) + dy) >= 2f) drop.add(c.id to k)
                }
            }
        }
        return if (drop.isEmpty()) score else score.copy(measures = score.measures.map { m ->
            if (m.chords.none { c -> c.notes.indices.any { (c.id to it) in drop } }) m
            else m.copy(chords = m.chords.map { c -> c.copy(notes = c.notes.mapIndexed { k, n -> if ((c.id to k) in drop) n.copy(finger = null, fingerDx = null, fingerDy = null) else n }) })
        })
    }

    /**
     * Gedruckte Fingersätze (einzelne Ziffern 1–5) den Noten zuordnen: über/unter einem Akkord gestapelt
     * (oberste Ziffer = oberster Ton) oder direkt neben einem Notenkopf.
     */
    /**
     * Fingersatz [d] (Ziffer, Mitte x/y im Foto) an [n], samt Lage relativ zum Kopf in Linienabständen. Die Höhe des
     * Kopfs kommt aus der Tonhöhe (dort zeichnet ihn die App), nicht aus homrs Fotoposition – die liegt manchmal auf
     * einer Bleistiftmarke daneben (Harmony T. 4: Kreis um die 3).
     */
    private fun withFinger(n: Note, d: Triple<Int, Float, Float>, systems: List<SystemGeom>, m: Measure, c: Chord): Note {
        val x = n.imgX; val y = n.imgY
        val g = systemOf(n, systems)
        if (x == null || y == null || g == null || g.ls <= 0f) return n.copy(finger = d.first % 10, finger2 = (d.first / 10).takeIf { it > 0 })
        return n.copy(finger = d.first % 10, finger2 = (d.first / 10).takeIf { it > 0 }, fingerDx = (d.second - x) / g.ls, fingerDy = (d.third - headY(n, g, m, c)) / g.ls)
    }

    private fun systemOf(n: Note, systems: List<SystemGeom>): SystemGeom? {
        val y = n.imgY ?: return null
        return systems.minByOrNull { s -> if (y in s.top0 - 6 * s.ls..s.bot1 + 6 * s.ls) 0f else minOf(abs(y - s.top0), abs(y - s.bot1)) }
    }

    /** Höhe des Notenkopfs im Foto nach der Tonhöhe (dort zeichnet ihn die App). */
    private fun headY(n: Note, g: SystemGeom, m: Measure, c: Chord): Float {
        val bottomLine = m.clefAt(c.staff, c.start).bottom
        val pos = n.pitch.diatonic - 7 * c.ottava - bottomLine
        return (if (c.staff == 0) g.top0 else g.top1) + g.shiftAt(n.imgX ?: 0f) + (8 - pos) * g.ls / 2
    }

    /**
     * Stücke vom 18.11. (erste Fassung): Fingersatzlage war relativ zu homrs Fotoposition gespeichert statt zur
     * Kopfhöhe nach der Tonhöhe – umrechnen (die absolute Lage der Ziffer bleibt gleich).
     */
    fun rebaseFingers(score: Score, systems: List<SystemGeom>): Score = score.copy(measures = score.measures.map { m ->
        m.copy(chords = m.chords.map { c ->
            c.copy(notes = c.notes.map { n ->
                val g = systemOf(n, systems)
                if (n.fingerDy == null || n.imgY == null || g == null || g.ls <= 0f) n
                else n.copy(fingerDy = (n.imgY + n.fingerDy * g.ls - headY(n, g, m, c)) / g.ls)
            })
        })
    })

    fun fingerings(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): Score {
        class Head(val measure: Int, val chordId: Long, val index: Int, val staff: Int, val x: Float, val y: Float)
        val heads = score.measures.flatMapIndexed { mi, m ->
            m.chords.flatMap { c -> c.notes.mapIndexedNotNull { i, n -> if (n.imgX != null && n.imgY != null) Head(mi, c.id, i, c.staff, n.imgX, n.imgY) else null } }
        }
        if (heads.isEmpty() || systems.isEmpty()) return score
        // „1.“ und „2.“ der Wiederholungsklammern – auch wenn die Zeile darüber näher steht (Waldpolka: die „2.“ hing unter einer Note der vorigen Zeile)
        class Volta(val numbers: Collection<Int>, val x: Float, val top: Float, val geom: SystemGeom)
        val voltas = score.measures.mapIndexedNotNull { i, m ->
            val prev = score.measures.getOrNull(i - 1)
            val first = heads.filter { it.measure == i }.minByOrNull { it.x }
            if (m.volta == 0 || first == null || prev != null && prev.volta == m.volta && !prev.voltaClosed) return@mapIndexedNotNull null
            val s = systems.minByOrNull { s -> if (first.y in s.top0..s.bot1) 0f else minOf(abs(first.y - s.top0), abs(first.y - s.bot1)) }!!
            Volta(m.voltas, first.x, minOf(s.top0 + s.shiftAt(first.x), first.y), s)
        }
        fun isVolta(d: OcrText, n: Int) = voltas.any { n in it.numbers && d.cx in it.x - 4 * it.geom.ls..it.x + 3 * it.geom.ls && d.cy in it.top - 8 * it.geom.ls..it.top - 2 * it.geom.ls }
        // Gibt es die geprüfte Ziffernlesung, zählt nur sie (einzelne Ziffern der Seitenlesung sind zu oft Pedalzacken,
        // Taktzahlen oder Teile von Akkordsymbolen); ältere Stücke haben nur die Seitenlesung
        val pool = if (texts.any { it.checked }) texts.filter { it.checked } else texts
        val digits = pool.flatMap { it.words.ifEmpty { listOf(it) } }.filter { w ->
            val t = w.text.trim().trim('(', ')', '.')
            t.length == 1 && t[0] in '1'..'5' && !isVolta(w, t[0] - '0')
        }.let { all ->
            // dieselbe Ziffer aus mehreren Quellen (Seite, Streifen, Ziffernreihe) nur einmal
            val kept = ArrayList<OcrText>()
            for (d in all) if (kept.none { k ->
                    val w = minOf(k.r, d.r) - maxOf(k.l, d.l); val h = minOf(k.b, d.b) - maxOf(k.t, d.t)
                    w > 0 && h > 0 && w * h > 0.3f * minOf((k.r - k.l) * (k.b - k.t), (d.r - d.l) * (d.b - d.t))
                }) kept.add(d)
            kept
        }
        // Zuordnung: Ziffer → (Akkord, Ziffer, y). Gestapelte Ziffern gehören immer als Ganzes zu einem Akkord:
        // von oben nach unten = höchster bis tiefster Ton. Die Lage der einzelnen Notenköpfe im Foto ist dafür nicht
        // genau genug (homr legt in dichten Akkorden gern zwei Töne auf denselben Kopf).
        // je Eintrag: Ziffer, Mitte x, Mitte y (Foto)
        val byChord = HashMap<Long, MutableList<Triple<Int, Float, Float>>>()
        fun digitOf(d: OcrText) = d.text.trim().trim('(', ')', '.')[0] - '0'
        fun sysOf(y: Float) = systems.minByOrNull { s -> if (y in s.top0 - 6 * s.ls..s.bot1 + 6 * s.ls) 0f else minOf(abs(y - s.top0), abs(y - s.bot1)) }
        // unter einem System mit Liedtext stehen keine Fingersätze („1“ war sonst ein i oder l im Text)
        val sung = lyricRows(texts, systems).map { it.first }
        // im Chorsatz (Text zwischen den Systemen) gilt das für die Textzeilen selbst
        val sungRows = PhotoLyrics.lines(texts, systems).map { (i, rows) -> systems[i] to rows }
        fun inLyrics(d: OcrText) = sungRows.any { (g, rows) -> rows.any { abs(it.y - (d.cy - g.shiftAt(d.cx))) < 0.9f * g.ls } }
        val single = digits.indices.filter { !inLyrics(digits[it]) }.filter { k -> sysOf(digits[k].cy).let { g -> g == null || g !in sung || digits[k].cy - g.shiftAt(digits[k].cx) < g.bot1 } }.filter { k -> val g = sysOf(digits[k].cy); g != null && digits[k].b - digits[k].t <= 1.9f * g.ls } // große Ziffern sind Handschrift
        // Fingerwechsel („5 1“ dicht nebeneinander auf gleicher Höhe): Die zweite Ziffer gehört zur selben Note
        val second = HashMap<Int, Int>()
        run {
            val taken = HashSet<Int>()
            for (k in single.sortedBy { digits[it].cx }) {
                if (k in taken) continue
                val d = digits[k]; val g = sysOf(d.cy) ?: continue
                val near = single.filter { j -> j != k && j !in taken && abs(digits[j].cy - d.cy) < 0.4f * g.ls && digits[j].cx - d.cx in 0.5f * g.ls..1.5f * g.ls }
                val j = near.singleOrNull() ?: continue
                // zwei eng stehende Noten mit je eigenem Fingersatz sind kein Wechsel, ebenso wenig eine Ziffernreihe
                if (digitOf(digits[j]) == digitOf(d) || single.any { o -> o != k && o != j && abs(digits[o].cy - d.cy) < 0.4f * g.ls && minOf(abs(digits[o].cx - d.cx), abs(digits[o].cx - digits[j].cx)) < 1.5f * g.ls }) continue
                val mine = heads.filter { it.y in g.top0 - 3 * g.ls..g.bot1 + 3 * g.ls && abs(it.x - (d.cx + digits[j].cx) / 2) < 1.6f * g.ls }
                if (mine.isEmpty() || mine.maxOf { it.x } - mine.minOf { it.x } > 0.7f * g.ls) continue
                second[k] = j; taken.add(k); taken.add(j)
            }
        }
        val usable = single - second.values.toSet()
        val used = HashSet<Int>()
        val chordHeads = heads.groupBy { it.chordId }
        // 1. links neben einem Akkord (auf Höhe seiner Köpfe): zum Akkord gleich rechts daneben
        val leftOf = HashMap<Long, MutableList<Int>>()
        for (k in usable) {
            val d = digits[k]; val g = sysOf(d.cy) ?: continue
            val target = chordHeads.entries.filter { (_, hs) ->
                val cx = hs.minOf { it.x }
                cx - d.cx in 0.3f * g.ls..2.4f * g.ls && d.cy in hs.minOf { it.y } - 1.6f * g.ls..hs.maxOf { it.y } + 1.6f * g.ls
            }.minByOrNull { (_, hs) -> hs.minOf { it.x } - d.cx } ?: continue
            leftOf.getOrPut(target.key) { mutableListOf() }.add(k)
        }
        for ((cid, ks) in leftOf) {
            val hs = chordHeads[cid] ?: continue
            val notesInChord = hs.size
            if (ks.size >= notesInChord || ks.size >= 2) {
                // Stapel: der Reihe nach
                for (k in ks) byChord.getOrPut(cid) { mutableListOf() }.add(Triple(digitOf(digits[k]) + 10 * (second[k]?.let { digitOf(digits[it]) } ?: 0), digits[k].cx, digits[k].cy))
            } else for (k in ks) {
                // einzelne Ziffer: zum Kopf auf ihrer Höhe
                val h = hs.minByOrNull { abs(it.y - digits[k].cy) } ?: continue
                byChord.getOrPut(-(cid * 100 + h.index) - 1) { mutableListOf() }.add(Triple(digitOf(digits[k]) + 10 * (second[k]?.let { digitOf(digits[it]) } ?: 0), digits[k].cx, digits[k].cy))
            }
            used.addAll(ks)
        }
        // 2. über/unter einem Akkord: senkrechte Stapel bilden (gleiche Spalte, Lücke kleiner als eine Ziffer)
        val rest = usable.filter { it !in used }.sortedBy { digits[it].cy }
        val stacks = mutableListOf<MutableList<Int>>()
        for (k in rest) {
            val d = digits[k]; val g = sysOf(d.cy) ?: continue
            val st = stacks.lastOrNull { st ->
                val last = digits[st.last()]
                abs(last.cx - d.cx) < 0.9f * g.ls && d.t - last.b < 1.0f * (d.b - d.t) && d.t - last.b > -0.5f * (d.b - d.t)
            }
            if (st != null) st.add(k) else stacks.add(mutableListOf(k))
        }
        for (st in stacks) {
            val first = digits[st.first()]
            val g = sysOf(first.cy) ?: continue
            val cx = st.map { digits[it].cx }.average().toFloat()
            val inSys = heads.filter { it.y in g.top0 - 3 * g.ls..g.bot1 + 3 * g.ls && abs(it.x - cx) < 1.3f * g.ls }
            // der Stapel gehört zum Akkord, dem seine nächste Ziffer am nächsten steht
            var best: Head? = null; var bestD = Float.MAX_VALUE
            for (k in st) for (h in inSys) {
                val dd = abs(h.y - digits[k].cy) + abs(h.x - digits[k].cx) * 0.5f
                if (dd < bestD) { bestD = dd; best = h }
            }
            val chosen = best?.takeIf { st.minOf { k -> abs(it.y - digits[k].cy) } < 7 * g.ls } ?: continue
            for (k in st) byChord.getOrPut(chosen.chordId) { mutableListOf() }.add(Triple(digitOf(digits[k]) + 10 * (second[k]?.let { digitOf(digits[it]) } ?: 0), digits[k].cx, digits[k].cy))
        }
        // Wo gedruckte Fingersätze stehen (auch unlesbare „?“), können keine Verzierungen sein: homr liest einen
        // Ziffernstapel links neben einem Akkord gern als Arpeggio, darüber als Triller/Mordent
        val noArp = HashSet<Long>(); val noOrn = HashSet<Long>()
        val anyDigit = texts.flatMap { it.words.ifEmpty { listOf(it) } }.filter { w ->
            val t = w.text.trim().trim('(', ')', '.'); t == "?" || (t.length == 1 && t[0] in '0'..'9')
        }
        for (m in score.measures) for (c in m.chords) {
            val ns = c.notes.filter { it.imgX != null && it.imgY != null }
            if (ns.isEmpty()) continue
            val cx = ns.map { it.imgX!! }.average().toFloat()
            val y0 = ns.minOf { it.imgY!! }; val y1 = ns.maxOf { it.imgY!! }
            val g = systems.minByOrNull { s -> abs((s.top0 + s.bot1) / 2 - (y0 + y1) / 2) } ?: continue
            for (d in anyDigit) {
                if (cx - d.cx in 0.3f * g.ls..3f * g.ls && d.cy in y0 - g.ls..y1 + g.ls) noArp.add(c.id)
                if (abs(d.cx - cx) < 1.3f * g.ls && (d.cy < y0 - 0.5f * g.ls || d.cy > y1 + 0.5f * g.ls) &&
                    minOf(abs(d.cy - y0), abs(d.cy - y1)) < 7 * g.ls) noOrn.add(c.id)
            }
        }
        val ornaments = setOf(Orn.TRILL, Orn.PRALL, Orn.MORDENT, Orn.TURN, Orn.TURN_INV)
        val cleaned = if (noArp.isEmpty() && noOrn.isEmpty()) score else score.copy(measures = score.measures.map { m ->
            m.copy(chords = m.chords.map { c ->
                var o = c.orn
                if (c.id in noArp) o = o - Orn.ARPEGGIO
                if (c.id in noOrn) o = o - ornaments
                if (o == c.orn) c else c.copy(orn = o)
            })
        })
        if (byChord.isEmpty()) return cleaned
        return cleaned.copy(measures = cleaned.measures.map { m ->
            m.copy(chords = m.chords.map { c ->
                var notes = c.notes
                // gestapelt über/unter dem Akkord: von oben nach unten = höchster bis tiefster Ton
                byChord[c.id]?.let { list ->
                    val sorted = list.sortedBy { it.third }
                    val stack = sorted.indices.toList()
                    val order = notes.indices.sortedByDescending { notes[it].pitch.diatonic }
                    val assign = HashMap<Int, Int>()
                    if (stack.size >= order.size) order.forEachIndexed { k, ni -> assign[ni] = stack[k] }
                    else {
                        // weniger Ziffern als Töne: über dem System gehören sie zu den oberen, darunter zu den unteren
                        val headY = c.notes.mapNotNull { it.imgY }.average().toFloat()
                        val aboveChord = list.map { it.third }.average() < headY
                        val targets = if (aboveChord) order.take(stack.size) else order.takeLast(stack.size)
                        targets.forEachIndexed { k, ni -> assign[ni] = stack[k] }
                    }
                    notes = notes.mapIndexed { i, n -> assign[i]?.let { withFinger(n, sorted[it], systems, m, c) } ?: n }
                }
                notes = notes.mapIndexed { i, n -> byChord[-(c.id * 100 + i) - 1]?.firstOrNull()?.let { withFinger(n, it, systems, m, c) } ?: n }
                if (notes === c.notes) c else c.copy(notes = notes)
            })
        })
    }
}
