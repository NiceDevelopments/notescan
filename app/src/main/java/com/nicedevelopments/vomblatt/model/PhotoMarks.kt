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

    private val REHEARSAL = Regex("""^\d{0,3}\W?([A-Z])\W?$""")

    /**
     * Rahmen von Text, der gedruckt ist: Tempoangaben, bekannte Anweisungen, Akkordsymbole über dem System,
     * Formbuchstaben und kleine Ziffern (Fingersätze, Taktzahlen). Handschrift ist meist größer oder steht
     * dort, wo kein Druck dieser Art steht – sie bleibt. Ergebnis: [l, t, r, b] in Fotokoordinaten.
     */
    fun printBoxes(texts: List<OcrText>, systems: List<SystemGeom>): List<FloatArray> {
        val out = mutableListOf<FloatArray>()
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
            if (t.text.trim().length < 2 || t.b - t.t <= 2.4f * ls || t.b - t.t > 5 * ls) return add(t)
            var y = t.t
            while (y < t.b) { out.add(floatArrayOf(t.l, y, t.r, minOf(t.b, y + 1.5f * ls))); y += 1.5f * ls }
        }
        for (line in texts) {
            // „über einem System“: bis 7 Linienabstände über dessen oberster Notenlinie (örtliche Höhe)
            val over = systems.firstOrNull { g -> val d = g.top0 + g.shiftAt(line.cx) - line.cy; d > 0 && d < 7 * g.ls }
            val s = over ?: systems.minByOrNull { g -> kotlin.math.abs(line.cy - (g.top0 + g.bot1) / 2) } ?: continue
            val above = over != null
            if ('=' in line.text || WordKind.of(line.text) != null) { add(line); continue }
            for (w in line.words.ifEmpty { listOf(line) }) {
                val txt = w.text.trim()
                val h = w.b - w.t
                when {
                    txt.isEmpty() -> {}
                    txt.all { it.isDigit() || it in "()[].," } && h <= 1.9f * s.ls -> add(w)          // Fingersatz, Takt-, Seitenzahl
                    WordKind.of(txt) != null -> add(w)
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
                    if (w.text.count(Char::isLetter) < 2 || w.b - w.t > 2.5f * g.ls || WordKind.of(w.text) != null) continue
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

    private class Anchor(val measure: Int, val tick: Int, val x: Float, val y: Float)

    /** [hasSheetTempo]: Metronomzahl schon vom Blatt gelesen – dann gilt die, nicht das Tempowort. */
    fun place(score: Score, texts: List<OcrText>, pins: List<PhotoHairpin>, systems: List<SystemGeom>, hasSheetTempo: Boolean = false): Score {
        if (systems.isEmpty()) return score
        val anchors = score.measures.flatMapIndexed { mi, m ->
            // je Notenzeile für sich (beide Klavierhände gemeinsam): die mittlere Höhe mehrerer Stimmen läge in einer falschen Zeile
            m.chords.filter { c -> c.notes.any { it.imgX != null } }.groupBy { it.start to (if (it.staff > 1) it.staff else 0) }.map { (at, cs) ->
                val start = at.first
                val ns = cs.flatMap { it.notes }.filter { it.imgX != null && it.imgY != null }
                Anchor(mi, start, ns.minOf { it.imgX!! }, ns.map { it.imgY!! }.average().toFloat())
            }
        }
        if (anchors.isEmpty()) return score
        fun systemOfAnchor(a: Anchor) = systems.indices.minByOrNull { i -> val s = systems[i]; if (a.y in s.top0 - s.ls * 4..s.bot1 + s.ls * 4) 0f else minOf(abs(a.y - s.top0), abs(a.y - s.bot1)) }!!
        val bySystem = anchors.groupBy { systemOfAnchor(it) }

        fun nearest(si: Int, x: Float): Anchor? = bySystem[si]?.minByOrNull { abs(it.x - x) }

        val words = mutableListOf<WordMark>()
        val read = mutableListOf<Triple<Anchor, String, ChordLook?>>()
        val spots = mutableListOf<Pair<Int, OcrText>>() // zu [read]: System und Rahmen

        // Sätze ohne Klavier setzen die Akkorde gern unter das unterste System
        val rowSize = score.ensemble?.lines?.count { it.staff != 1 } ?: 0
        val lowest = if (rowSize > 0 && systems.size % rowSize == 0) systems.indices.sortedBy { systems[it].top0 }.filterIndexed { i, _ -> i % rowSize == rowSize - 1 }.toSet() else emptySet()

        // Zone eines Texts: 0 = über dem System, 1 = zwischen den Systemen, 2 = unter dem Bass-System
        fun locate(t: OcrText): Pair<Int, Int>? {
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
                val limit = if (zone == 0) s.ls * (if (i == 0) 5.5f else 7f) else if (zone == 2 && i in lowest) s.ls * 8f else s.ls * 5f
                if (zone >= 0 && d <= limit && d < bestD) { bestD = d; best = i to zone }
            }
            return best
        }

        fun addWord(t: OcrText, kind: WordKind, si: Int, zone: Int) {
            val s = systems[si]
            val a = nearest(si, t.l + s.ls * 0.4f) ?: return
            val staff = if (zone == 2) 1 else 0
            // „Fine“, „D.C.“ stehen am Taktende: der Takt, in dem der Text endet
            val anchor = when (kind) {
                WordKind.FINE, WordKind.DC, WordKind.DC_AL_CODA, WordKind.DS, WordKind.DS_AL_CODA, WordKind.TO_CODA ->
                    // letzte Note links von der Textmitte: „To Coda“ steht mittig über dem letzten Schlag und ragt oft
                    // über den Taktstrich (Prüfblatt Sprungzeichen, Mate 9)
                    bySystem[si]?.filter { it.x < t.cx }?.maxByOrNull { it.x } ?: a
                // Segno markiert den Anfang: die Note unter bzw. gleich rechts vom Zeichen (steht oft über dem Taktstrich)
                WordKind.SEGNO -> bySystem[si]?.filter { it.x >= t.cx - s.ls * 1.0f }?.minByOrNull { it.x } ?: a
                else -> a
            }
            words.add(WordMark(anchor.measure, anchor.tick, staff, t.text.trim(), kind))
        }

        // Wörter des Liedtexts sind keine Akkorde („A“ am Zeilenanfang) und keine Anweisungen
        val sung = PhotoLyrics.lines(texts, systems)
        val sungWords = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<OcrText, Boolean>())
        for ((_, rows) in sung) for (r in rows) sungWords.addAll(r.words)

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
        for (line in texts) {
            if (line in sungWords || (line.words.isNotEmpty() && line.words.all { it in sungWords })) continue
            if ('=' in line.text) continue // Tempoangabe „♩ = 120“ liest der Kopf
            val (si, zone) = locate(line) ?: continue
            val s = systems[si]
            val whole = WordKind.of(line.text)
            if (whole != null && !(whole == WordKind.TEMPO && zone != 0)) { addWord(line, whole, si, zone); continue }
            for (w in line.words.ifEmpty { listOf(line) }) {
                if (w in sungWords) continue
                val txt = w.text.trim().trim('[', ']', '|', '(', ')')
                if (txt.isEmpty() || txt.all { it.isDigit() || it in ".,()" }) continue // Fingersätze, Zahlen
                val kind = WordKind.of(txt)
                if (kind != null && kind != WordKind.TEMPO) { addWord(w, kind, si, zone); continue }
                if (zone != 0 && !(zone == 2 && si in lowest)) continue
                val firstX = bySystem[si]?.minOfOrNull { it.x } ?: continue
                // Formteil-Buchstabe, oft mit der Taktzahl davor zusammengelesen („9B“, „[A]“)
                val letter = REHEARSAL.matchEntire(txt)?.groupValues?.get(1)
                if (zone == 0 && letter != null && w.r < firstX - s.ls * 0.3f) {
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
        val seen = read.distinctBy { it.first.measure to it.first.tick }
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

        val dedupWords = words.distinctBy { Triple(it.measure, it.kind, it.text.lowercase()) }
        val tempoWord = dedupWords.firstOrNull { it.kind == WordKind.TEMPO && it.measure == 0 }
        return fingered.copy(
            words = dedupWords.sortedWith(compareBy({ it.measure }, { it.tick })),
            chordSymbols = chords.sortedWith(compareBy({ it.measure }, { it.tick })),
            hairpins = hairpins.distinct(),
            lyrics = PhotoLyrics.place(score, texts, systems),
        ).let { PartNames.place(it, texts, systems) }.let { sc -> if (tempoWord != null && !hasSheetTempo) WordKind.tempoOf(tempoWord.text)?.let { sc.copy(tempo = it) } ?: sc else sc }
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
        if (x == null || y == null || g == null || g.ls <= 0f) return n.copy(finger = d.first)
        return n.copy(finger = d.first, fingerDx = (d.second - x) / g.ls, fingerDy = (d.third - headY(n, g, m, c)) / g.ls)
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
        // Gibt es die geprüfte Ziffernlesung, zählt nur sie (einzelne Ziffern der Seitenlesung sind zu oft Pedalzacken,
        // Taktzahlen oder Teile von Akkordsymbolen); ältere Stücke haben nur die Seitenlesung
        val pool = if (texts.any { it.checked }) texts.filter { it.checked } else texts
        val digits = pool.flatMap { it.words.ifEmpty { listOf(it) } }.filter { w ->
            val t = w.text.trim().trim('(', ')', '.')
            t.length == 1 && t[0] in '1'..'5'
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
        val usable = digits.indices.filter { !inLyrics(digits[it]) }.filter { k -> sysOf(digits[k].cy).let { g -> g == null || g !in sung || digits[k].cy - g.shiftAt(digits[k].cx) < g.bot1 } }.filter { k -> val g = sysOf(digits[k].cy); g != null && digits[k].b - digits[k].t <= 1.9f * g.ls } // große Ziffern sind Handschrift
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
                for (k in ks) byChord.getOrPut(cid) { mutableListOf() }.add(Triple(digitOf(digits[k]), digits[k].cx, digits[k].cy))
            } else for (k in ks) {
                // einzelne Ziffer: zum Kopf auf ihrer Höhe
                val h = hs.minByOrNull { abs(it.y - digits[k].cy) } ?: continue
                byChord.getOrPut(-(cid * 100 + h.index) - 1) { mutableListOf() }.add(Triple(digitOf(digits[k]), digits[k].cx, digits[k].cy))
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
            for (k in st) byChord.getOrPut(chosen.chordId) { mutableListOf() }.add(Triple(digitOf(digits[k]), digits[k].cx, digits[k].cy))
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
