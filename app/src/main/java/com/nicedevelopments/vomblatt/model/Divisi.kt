package com.nicedevelopments.vomblatt.model

/**
 * Zwei Stimmen auf einer Notenzeile (Chorsatz auf zwei Systemen, Posaunenchor, „Trompete 1+2“; Gideon 31.12.2026): Welche Note gehört der
 * oberen, welche der unteren? Im Modell bleiben sie zusammen, wie sie gedruckt sind; hier werden sie zum Anhören und Ausgeben getrennt.
 *
 * Es gelten die Regeln des Notensatzes: Hals nach oben = obere Stimme (auch wenn sie tiefer liegt), ein Akkord ohne Gegenstimme = oberer Ton
 * oben, unterer unten, eine einzelne Note ohne Gegenstimme = beide zusammen. Steht über dem Akkord von „Trompete 1+2“ noch ein Solo, teilen sich beide den Akkord, und das Solo spielt die erste mit.
 */
object Divisi {
    const val UPPER = 1
    const val LOWER = 2

    /** Bei wie vielen Takten einer Zeile zwei Stimmen eigene Hälse haben müssen und wie viele Klänge höchstens zweistimmig sein. */
    private const val STEMS = 0.4f
    private const val AT_MOST_TWO = 0.95f
    private const val MIN_TWO = 0.6f

    /** Heißt die Zeile „Trompete 1+2“, genügt weniger: Dort teilen sich die beiden oft einen Hals oder spielen dasselbe. */
    private const val NAMED_AT_MOST_TWO = 0.6f
    private const val NAMED_MIN_TWO = 0.25f

    /** Schalter für „stumm“: über 200, damit er nie wie die Nummer eines Systems oder der Begleitung aussieht. */
    fun key(staff: Int, bit: Int): Int = 200 + 2 * staff + (if (bit == LOWER) 1 else 0)

    /** Systeme, auf denen durchgehend zwei Stimmen stehen. Beim Klavier zählt es nur, wenn beide Systeme so gesetzt sind (vierstimmiger Satz). */
    fun staves(s: Score): Set<Int> {
        if (s.grand) return emptySet()
        val two = s.staves.filter { !s.drumStaff(it) && shared(s, it, s.ensemble?.line(it)?.name.orEmpty().let(::pair) != null) }.toSet()
        val e = s.ensemble
        if (e != null) return two.filter { st -> e.voices.any { it.staff == st } }.toSet()
        return if (s.staves.size <= 2 && two.containsAll(s.staves)) two else emptySet()
    }

    private fun shared(s: Score, staff: Int, named: Boolean): Boolean {
        var bars = 0; var stems = 0; var slices = 0; var two = 0; var more = 0
        for (m in s.measures) {
            val cs = m.chords.filter { it.staff == staff && !it.isRest }
            if (cs.isEmpty()) continue
            bars++
            if (cs.map { it.voice }.distinct().size > 1) stems++
            for (t in cs.map { it.start }.distinct()) {
                val n = cs.filter { it.start <= t && it.end > t }.sumOf { it.notes.size }
                slices++
                if (n == 2) two++ else if (n > 2) more++
            }
        }
        if (named) return two >= NAMED_MIN_TWO * slices && slices - more >= NAMED_AT_MOST_TWO * slices
        return bars >= 4 && stems >= STEMS * bars && two >= MIN_TWO * slices && slices - more >= AT_MOST_TWO * slices
    }

    /** Zu jedem Akkord der geteilten Systeme: wem die einzelnen Töne gehören ([UPPER], [LOWER] oder beiden). Pausen haben einen Eintrag. */
    fun owners(s: Score, staves: Set<Int> = staves(s)): Map<Long, IntArray> {
        val out = HashMap<Long, IntArray>()
        val named = staves.filter { pair(s.ensemble?.line(it)?.name.orEmpty()) != null }
        for (m in s.measures) for (st in staves) {
            val cs = m.chords.filter { it.staff == st }
            for (c in cs) {
                val mine = if (c.voice % 2 == 1) UPPER else LOWER
                val over = cs.filter { it.voice % 2 != c.voice % 2 && it.start < c.end && it.end > c.start }
                val alone = over.isEmpty() || st in named && mine == LOWER && c.notes.size == 2 && over.all { it.notes.size < 2 }
                val top = c.notes.indices.maxByOrNull { c.notes[it].pitch.midi }
                out[c.id] = IntArray(maxOf(1, c.notes.size)) { i -> if (!alone) mine else if (c.notes.size < 2) UPPER or LOWER else if (i == top) UPPER else LOWER }
            }
        }
        return out
    }

    /** Eine Stimme, wie sie in der Leiste steht: ein ganzes System ([bit] 0) oder die obere bzw. untere darauf. */
    data class Singer(val staff: Int, val bit: Int, /** Gedruckter Name, leer = keiner. */ val name: String, /** 0–3 = Sopran, Alt, Tenor, Bass, sonst −1. */ val role: Int = -1) {
        val key: Int get() = if (bit == 0) staff else key(staff, bit)
    }

    /** Alle Stimmen neben dem Klavier von oben nach unten; ein vierstimmiger Satz auf zwei Systemen besteht ganz aus Stimmen. */
    fun singers(s: Score, divided: Set<Int> = staves(s)): List<Singer> {
        val lines = s.ensemble?.voices ?: if (divided.isEmpty()) emptyList() else s.rows.map { PartLine(it) }
        // Zwei Systeme mit je zwei Stimmen, oben Violin-, unten Bassschlüssel: gemischter Chor
        val clefs = s.measures.firstOrNull()?.clefs.orEmpty()
        val choir = lines.size == 2 && lines.all { it.staff in divided && it.name.isEmpty() && it.shift == null } &&
            clefs.getOrNull(lines[0].staff)?.sign == Clef.TREBLE.sign && clefs.getOrNull(lines[1].staff)?.sign == Clef.BASS.sign
        return lines.flatMapIndexed { i, l ->
            if (l.staff !in divided) listOf(Singer(l.staff, 0, l.name))
            else names(l.name).let { (a, b) -> listOf(Singer(l.staff, UPPER, a, if (choir) 2 * i else -1), Singer(l.staff, LOWER, b, if (choir) 2 * i + 1 else -1)) }
        }
    }

    private const val JOIN = "(?:\\+|&|/|\\bu\\.|\\bund\\b|\\band\\b|\\be\\b|\\bet\\b|\\by\\b|\\boch\\b)"
    private val NUMBERS = Regex("(.*?)[ .]*\\b(1|I)(?:[ .]*(?:$JOIN|,|-|–)[ .]*|[ .]+)(2|II)[ .]*", RegexOption.IGNORE_CASE)
    private val WORDS = Regex("(\\p{L}[\\p{L}. ]*?)[ .]*$JOIN[ .]*(\\p{L}[\\p{L}. ]*)", RegexOption.IGNORE_CASE)

    /** „Trompete 1+2“ → „Trompete 1“, „Trompete 2“; „Sopran/Alt“ → beide; sonst durchgezählt. */
    fun names(name: String): Pair<String, String> {
        val n = name.trim()
        return if (n.isEmpty()) "" to "" else pair(n) ?: ("$n 1" to "$n 2")
    }

    /** Nennt der gedruckte Name zwei Stimmen? */
    private fun pair(name: String): Pair<String, String>? {
        val n = name.trim()
        // „Horn 1+2 (ad lib.)“: Der Zusatz gilt für beide
        Regex("(.+?) *(\\([^()]*\\))").matchEntire(n)?.let { r -> pair(r.groupValues[1])?.let { (a, b) -> return "$a ${r.groupValues[2]}" to "$b ${r.groupValues[2]}" } }
        NUMBERS.matchEntire(n)?.let { r -> val (word, a, b) = r.destructured; return "$word $a".trim() to "$word $b".trim() }
        WORDS.matchEntire(n)?.let { r -> return r.groupValues[1].trim() to r.groupValues[2].trim() }
        return null
    }

    /** Dasselbe Stück mit einer eigenen Notenzeile je Stimme, für MusicXML, MIDI und PDF. [label]: wie die Stimme heißt (Stelle in [singers]). */
    fun separated(s: Score, label: (Singer, Int) -> String): Score {
        val divided = staves(s)
        if (divided.isEmpty()) return s
        val who = owners(s, divided)
        val singers = singers(s, divided)
        val piano = s.ensemble != null && 1 in s.staves
        // Klavier behält 0 und 1; ohne Klavier ist die oberste Stimme 0, und 1 bleibt frei
        val target = singers.mapIndexed { i, g -> g to if (piano) i + 2 else if (i == 0) 0 else i + 1 }.toMap()
        fun to(staff: Int, bit: Int): Int = target.entries.firstOrNull { it.key.staff == staff && (it.key.bit == 0 || it.key.bit == bit) }?.value ?: staff
        fun both(staff: Int): List<Int> = listOf(to(staff, UPPER), to(staff, LOWER)).distinct()

        var next = with(ScoreEdit) { s.nextId() }
        val low = HashMap<Long, Long>()        // Kennung der Fassung für die untere Stimme, wenn beide denselben Akkord singen
        val sides = HashMap<Long, Int>()
        // Akkorde der unteren Stimme unter einem Solo: oben eine zweite Stimme
        val under = s.measures.flatMap { m -> m.chords.filter { c -> c.voice % 2 == 0 && m.chords.any { it.staff == c.staff && it.voice % 2 == 1 && it.start < c.end && it.end > c.start } } }.map { it.id }.toSet()
        fun split(c: Chord): List<Chord> {
            val w = who[c.id] ?: return listOf(c.copy(staff = to(c.staff, UPPER)))
            val all = w.fold(0) { a, b -> a or b }
            sides[c.id] = all
            return listOf(UPPER, LOWER).filter { all and it != 0 }.map { bit ->
                val id = if (bit == LOWER && all and UPPER != 0) low.getOrPut(c.id) { next++ } else c.id
                val notes = c.notes.filterIndexed { i, _ -> w[i] and bit != 0 }
                c.copy(id = id, staff = to(c.staff, bit), voice = (c.voice + 1) / 2 + (if (bit == UPPER && c.id in under) 1 else 0), notes = notes,
                    // ein Vorschlag vor einem geteilten Akkord gehört der Oberstimme
                    graces = if (bit == LOWER && c.notes.size > 1 && all == UPPER or LOWER) emptyList() else c.graces)
            }
        }
        val size = target.values.max() + 1
        val measures = s.measures.map { m ->
            val clefs = MutableList(maxOf(size, if (piano) 2 else 0)) { m.clefs.getOrElse(it) { Clef.TREBLE } }
            for ((g, st) in target) clefs[st] = m.clefs[g.staff]
            m.copy(
                clefs = clefs, chords = m.chords.flatMap(::split).sortedWith(compareBy({ it.staff }, { it.voice }, { it.start })),
                clefChanges = m.clefChanges.flatMap { c -> both(c.staff).map { c.copy(staff = it) } },
                same = m.same.flatMap { (st, n) -> both(st).map { it to n } }.toMap(),
            )
        }
        fun id(i: Long, bit: Int): Long = if (bit == LOWER) low[i] ?: i else i
        fun <T> ends(all: List<T>, from: (T) -> Long, to: (T) -> Long, make: (T, Long, Long) -> T): List<T> = all.flatMap { x ->
            val a = sides[from(x)]; val b = sides[to(x)]
            if (a == null || b == null) listOf(x)
            else listOf(UPPER, LOWER).filter { a and b and it != 0 }.map { make(x, id(from(x), it), id(to(x), it)) }
        }
        val old = s.ensemble
        val lines = (if (piano) old!!.lines.filter { it.staff < 2 } else emptyList()) +
            singers.mapIndexed { i, g -> PartLine(target.getValue(g), label(g, i), old?.line(g.staff)?.shift) }
        // Reihenfolge und Klammern wie gedruckt; das Klavier kann über oder unter den Stimmen stehen
        val order = if (old == null) lines else old.lines.flatMap { l -> if (l.staff < 2 && piano) lines.filter { it.staff == l.staff } else both(l.staff).mapNotNull { st -> lines.firstOrNull { it.staff == st } } }
        fun place(line: Int, bit: Int) = old!!.lines.getOrNull(line)?.let { l -> order.indexOfFirst { it.staff == if (l.staff < 2 && piano) l.staff else to(l.staff, bit) } } ?: -1
        val groups = old?.groups?.map { it.copy(first = place(it.first, UPPER), last = place(it.last, LOWER)) }?.filter { it.first >= 0 && it.last > it.first }
            ?: listOf(PartGroup(0, order.size - 1, brace = false, bars = false))
        return s.copy(
            measures = measures, ensemble = Ensemble(order, groups), below = null,
            slurs = ends(s.slurs, { it.from }, { it.to }) { _, a, b -> Slur(a, b) },
            spans = ends(s.spans, { it.from }, { it.to }) { x, a, b -> x.copy(from = a, to = b) },
            dynamics = s.dynamics.map { it.copy(staff = to(it.staff, UPPER)) },
            words = s.words.flatMap { w -> if (w.kind == WordKind.TECHNIQUE) both(w.staff).map { w.copy(staff = it) } else listOf(w.copy(staff = to(w.staff, UPPER))) },
            oneLine = s.oneLine.flatMap(::both).toSet(),
        )
    }
}
