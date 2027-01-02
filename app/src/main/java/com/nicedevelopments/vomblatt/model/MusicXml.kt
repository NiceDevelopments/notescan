package com.nicedevelopments.vomblatt.model

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Liest MusicXML (partwise) in das App-Modell: Klavier mit ein oder zwei Systemen, dazu weitere Stimmen (Gesang …)
 * als eigene Systeme darüber, das Orgelpedal darunter. Versteht auch die `imgpos`-Kommentare von homr.
 */
object MusicXml {
    /** Anweisungen, hinter denen eine Strichelung stehen kann („rit. - - -“). */
    private val DASHED = setOf(WordKind.RIT, WordKind.ACCEL, WordKind.CRESC, WordKind.DIM, WordKind.EXPR, WordKind.TECHNIQUE)


    fun parse(input: InputStream, fallbackTitle: String = "Ohne Titel"): Score {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = false
        // Externe DTDs nicht laden (MusicXML-Dateien verweisen oft darauf); Android kennt die Option nicht immer.
        runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        val doc = f.newDocumentBuilder().parse(input)
        val root = doc.documentElement
        dropOssia(root)
        val title = root.child("work")?.child("work-title")?.text()?.takeIf { it.isNotBlank() }
            ?: root.child("movement-title")?.text()?.takeIf { it.isNotBlank() }
            ?: fallbackTitle

        val parts = root.children("part")
        if (parts.isEmpty()) return Score(title, 100, emptyList())
        val names = partNames(root)
        val sheets = parts.first().children("measure").map { it.getAttribute(Sheet.ATTRIBUTE) }
        return if (sheets.any { it.isNotEmpty() }) sheets(root, parts, sheets, names, title) else parse(root, parts, names, title)
    }

    /** Blätter mit eigener Beschreibung je Takt ([Sheet]); Takte anderer Seiten desselben Stücks bleiben, wie sie sind. */
    private fun sheets(root: Element, parts: List<Element>, sheets: List<String>, names: List<String>, title: String): Score {
        val rest = if (sheets.all { it.isNotEmpty() }) null else parse(root, parts, names, title)
        val pages = parts.first().children("measure").map { it.getAttribute(PAGE) }
        val order = pages.distinct()
        var id = (rest?.measures?.flatMap { it.chords }?.maxOfOrNull { it.id } ?: 0L) + 1
        val ms = sheets.mapIndexedNotNull { i, json ->
            if (json.isEmpty()) rest?.measures?.getOrNull(i)?.let { m -> m.copy(clefs = m.clefs + List((Sheet.COUNT - m.clefs.size).coerceAtLeast(0)) { Clef.TREBLE }) }
            else Sheet.parse(json, order.indexOf(pages[i]), id).also { m -> id += m.chords.size }
        }
        val pedals = sheets.flatMapIndexed { i, json -> if (json.isEmpty()) emptyList() else Sheet.pedals(json, i) }
        return (rest ?: Score(title, 100, emptyList())).let { it.copy(title = title, measures = ms, pedals = it.pedals + pedals) }
    }

    private fun parse(root: Element, parts: List<Element>, names: List<String>, title: String): Score {
        // Blatt aus mehreren Fotos: jede Seite für sich zuordnen (die Erkennung gruppiert die Systeme je Seite neu)
        val pages = parts.first().children("measure").map { it.getAttribute(PAGE) }
        val layouts = arrange(parts, pages.distinct(), pianoParts(root), names)
        val staffCount = layouts.values.maxOf { it.count }

        var nextId = 1L
        val asWritten = parts.mapIndexed { pi, part ->
            readPart(part, title, nextId, staffCount) { page, local -> layouts[page]?.map?.get(pi to local) }.also { r ->
                nextId = (r.measures.flatMap { it.chords }.maxOfOrNull { it.id } ?: (nextId - 1)) + 1
            }
        }
        val main = layouts.values.maxBy { it.count }
        val shifts = shifts(parts, asWritten, main)
        val ensemble = ensemble(main, shifts, names, groups(root))
        val perPart = asWritten.mapIndexed { pi, s -> shifts[pi]?.let { sounding(s, it) } ?: s }
        // Unter dem Klavier nur, wenn alle Seiten das gleich sehen
        val under = layouts.values.mapNotNull { it.under }.map { it.first }.distinct().singleOrNull()
            ?.takeIf { st -> layouts.values.all { a -> a.under?.first == st || st !in a.map.values } }
        val below = under?.let { st ->
            val part = layouts.values.firstNotNullOf { it.under }.second
            // Namen aus der Erkennung sagen nichts („Voice“); ein Basssystem unter zwei Klaviersystemen ist dort das Orgelpedal
            val name = names.getOrElse(part) { "" }
            Below(st, name.isBlank() || name == "Voice" || names.any { ORGAN.containsMatchIn(it) })
        }
        val score = if (perPart.size == 1) perPart[0].let { p ->
            // Akkordsymbole einer Einzelstimme stehen wie ihre Noten notiert da
            if (ensemble?.lines?.size == 1) p.copy(chordSymbols = Transpose.chords(p.chordSymbols, p.measures, ensemble.lines[0].shift, sounding = true)) else p
        } else join(perPart, main, staffCount)
        return Upbeat.mark(SameBars.fill(score.copy(below = below.takeIf { ensemble == null }, ensemble = ensemble)), implicitMeasures(parts[0]))
    }

    private fun sounding(s: Score, shift: Shift): Score = s.copy(measures = s.measures.map { m ->
        val concert = shift.concertKey(m.fifths)
        m.copy(fifths = concert, chords = m.chords.map { c ->
            c.copy(notes = c.notes.map { if (it.drum > 0) it else it.copy(pitch = shift.sounding(it.pitch, concert)) }, graces = c.graces.map { g -> g.map { shift.sounding(it, concert) } })
        })
    })

    /**
     * Transponierende Instrumente je Part: aus der Datei (`transpose`), vom Foto an den eigenen Vorzeichen der Stimmen. Zwei bzw. drei
     * Vorzeichen Unterschied sind B- und Es-Instrumente; ein einzelnes kann auch falsch gelesen sein – dafür braucht es den Namen ([PartNames]).
     */
    private fun shifts(parts: List<Element>, scores: List<Score>, arr: Arrangement): Map<Int, Shift> {
        val given = parts.mapIndexedNotNull { pi, p ->
            val t = p.descendant("transpose") ?: return@mapIndexedNotNull null
            val octaves = t.child("octave-change")?.text()?.trim()?.toIntOrNull() ?: 0
            val chromatic = t.child("chromatic")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
            val diatonic = t.child("diatonic")?.text()?.trim()?.toIntOrNull() ?: Math.round(chromatic * 7 / 12.0).toInt()
            Shift(chromatic + 12 * octaves, diatonic + 7 * octaves).takeIf { it.chromatic != 0 || it.diatonic != 0 }?.let { pi to it }
        }.toMap()
        if (given.isNotEmpty() || !arr.fromPhoto || arr.right != null || arr.systems.size < 2) return given
        // Schlagzeug steht immer ohne Vorzeichen da
        val used = arr.systems.map { it.first }.distinct().filter { scores[it].measures.firstOrNull()?.clefs?.contains(Clef.PERCUSSION) != true }
        if (used.size < 2) return given
        val rows = scores.first().measures.indices.map { i -> used.map { scores[it].measures.getOrNull(i)?.fifths ?: 0 } }
        return used.mapIndexedNotNull { k, pi ->
            val diffs = rows.map { it[k] - it.min() }
            val usual = diffs.groupingBy { it }.eachCount().maxBy { it.value }
            if (usual.value * 5 < diffs.size * 4 || usual.key < 2) null else PartNames.usual(usual.key)?.let { pi to it }
        }.toMap()
    }

    private class Group(val firstPart: Int, val lastPart: Int, val symbol: String, val bars: Boolean)

    /** Klammern aus der Stimmenliste einer Datei. */
    private fun groups(root: Element): List<Group> {
        val list = root.child("part-list") ?: return emptyList()
        val order = root.children("part").map { it.getAttribute("id") }
        val open = HashMap<String, Triple<Int, String, Boolean>>()
        val out = ArrayList<Group>()
        var next = 0
        for (e in list.childNodesList().filterIsInstance<Element>()) when (e.tagName) {
            "score-part" -> if (e.getAttribute("id") in order) next = order.indexOf(e.getAttribute("id")) + 1
            "part-group" -> {
                val key = e.getAttribute("number").ifEmpty { "1" }
                if (e.getAttribute("type") == "stop") open.remove(key)?.let { (from, symbol, bars) -> if (next - 1 >= from) out.add(Group(from, next - 1, symbol, bars)) }
                else open[key] = Triple(next, e.child("group-symbol")?.text()?.trim() ?: "none", e.child("group-barline")?.text()?.trim() == "yes")
            }
        }
        return out
    }

    /** Eigene Stimmen mit Namen und Klammern – null, wenn es Klavier (mit höchstens einer Stimme) oder eine einzelne Melodie ist. */
    private fun ensemble(arr: Arrangement, shifts: Map<Int, Shift>, names: List<String>, groups: List<Group>): Ensemble? {
        val n = arr.systems.size
        val piano = arr.right
        if (shifts.isEmpty() && !(arr.drums && n > 1) && (if (piano != null) n < 4 else n < 2)) return null
        val lines = arr.systems.mapIndexedNotNull { i, sys ->
            val staff = arr.map[sys] ?: return@mapIndexedNotNull null
            val name = names.getOrElse(sys.first) { "" }.takeUnless { arr.fromPhoto || GENERIC.matches(it) }.orEmpty()
            val pedal = arr.fromPhoto && piano != null && i == n - 1 && i == piano + 2 && arr.under != null
            PartLine(staff, if (staff == 1) "" else if (pedal) "Pedal" else name, shifts[sys.first])
        }
        val at = arr.systems.withIndex().filter { it.value in arr.map }.map { it.value }
        val marks = ArrayList<PartGroup>()
        if (arr.fromPhoto) {
            var from = 0
            for (i in 0 until at.size) if (i == at.size - 1 || arr.joined.getOrNull(i) != true) {
                if (i > from && !(piano != null && from <= piano + 1 && i >= piano)) marks.add(PartGroup(from, i, brace = false, bars = true))
                from = i + 1
            }
        } else {
            for (g in groups) {
                val a = at.indexOfFirst { it.first == g.firstPart }
                val b = at.indexOfLast { it.first == g.lastPart }
                if (a >= 0 && b > a && (g.symbol != "none" || g.bars)) marks.add(PartGroup(a, b, g.symbol == "brace", g.bars, sign = g.symbol != "none"))
            }
            // ein Part mit zwei Systemen (zweites Klavier, Harfe) gehört auch ohne Angabe zusammen
            at.indices.drop(1).filter { at[it].first == at[it - 1].first && it - 1 != piano }.forEach { marks.add(PartGroup(it - 1, it, brace = true, bars = true)) }
        }
        if (piano != null) marks.add(PartGroup(piano, piano + 1, brace = true, bars = true))
        return Ensemble(lines, marks)
    }

    /** Namen, die nichts sagen (Erkennung, Notenprogramme ohne Eintrag). */
    private val GENERIC = Regex("(voice|stimme|part|staff|instrument|musicxml part|music|piano or voice)?[ ._-]*\\d*", RegexOption.IGNORE_CASE)

    /** Attribut an Takten zusammengeführter Seiten ([com.nicedevelopments.vomblatt.data.PageMerge]). */
    const val PAGE = "notescan-page"

    private fun implicitMeasures(part: Element): Set<Int> =
        part.children("measure").mapIndexedNotNull { i, m -> i.takeIf { m.getAttribute("implicit") == "yes" } }.toSet()

    private val ORGAN = Regex("[oó]rg[aeu]|ped[aá]l|órgão|варган|орган|педал|オルガン|ペダル|오르간|페달|管风琴|踏板", RegexOption.IGNORE_CASE)

    private fun partNames(root: Element): List<String> {
        val byId = root.child("part-list")?.children("score-part")?.associate { it.getAttribute("id") to (it.child("part-name")?.text()?.trim() ?: "") } ?: emptyMap()
        return root.children("part").map { byId[it.getAttribute("id")] ?: "" }
    }

    /** Nummern der Parts, die laut Stimmenliste ein Tasteninstrument sind. */
    private fun pianoParts(root: Element): Set<Int> {
        val ids = root.child("part-list")?.children("score-part")?.filter { sp ->
            val text = (sp.child("part-name")?.text() ?: "") + " " + (sp.descendant("instrument-sound")?.text() ?: "")
            Regex("piano|klavier|keyboard|flügel|pianoforte|фортепиано|ピアノ|피아노|钢琴", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }?.map { it.getAttribute("id") }?.toSet() ?: emptySet()
        return root.children("part").mapIndexedNotNull { i, p -> i.takeIf { p.getAttribute("id") in ids } }.toSet()
    }

    /**
     * Zuordnung (Part, System darin) → System der App. [under]: (System, Part) des einen Basssystems unter dem Klavier. [systems] von oben nach
     * unten, [right]: Stelle der rechten Hand darin (null = kein Klavier), [joined]: Taktstriche laufen bis zum nächsten System durch (nur vom Foto).
     */
    private class Arrangement(
        val map: Map<Pair<Int, Int>, Int>, val count: Int, val under: Pair<Int, Int>? = null,
        val systems: List<Pair<Int, Int>> = emptyList(), val right: Int? = null, val joined: List<Boolean?> = emptyList(), val fromPhoto: Boolean = false,
        /** Eine Schlagzeugzeile ist dabei. */
        val drums: Boolean = false,
    )

    private class St(val part: Int, val local: Int, val bass: Boolean, val treble: Boolean, /** Takte mit / ohne Verbindung nach unten */ val yes: Int, val no: Int, val drums: Boolean = false)

    private fun systems(parts: List<Element>, page: String): List<St> {
        val all = ArrayList<St>()
        parts.forEachIndexed { pi, p ->
            val ms = p.children("measure").filter { it.getAttribute(PAGE) == page }
            val attrs = ms.flatMap { it.children("attributes") }
            val notes = ms.flatMap { m -> m.children("note") }
            if (notes.isEmpty()) return@forEachIndexed
            val n = maxOf(
                attrs.mapNotNull { it.child("staves")?.text()?.trim()?.toIntOrNull() }.maxOrNull() ?: 1,
                notes.mapNotNull { it.child("staff")?.text()?.trim()?.toIntOrNull() }.maxOrNull() ?: 1,
            ).coerceIn(1, 4)
            for (k in 0 until n) {
                val sign = attrs.flatMap { it.children("clef") }.firstOrNull { (it.getAttribute("number").toIntOrNull() ?: 1) - 1 == k }?.child("sign")?.text()?.trim()
                val joined = ms.map { it.getAttribute(if (k == n - 1) NEXT else INNER) }
                all.add(St(pi, k, sign == "F", sign == null || sign == "G", joined.count { it == "yes" }, joined.count { it == "no" }, sign == "percussion"))
            }
        }
        return all
    }

    /** Zuordnung je Seite. Seiten mit gleich vielen Systemen entscheiden gemeinsam, wo das Klavier ist. */
    private fun arrange(parts: List<Element>, pages: List<String>, piano: Set<Int>, names: List<String>): Map<String, Arrangement> {
        val systems = pages.associateWith { systems(parts, it) }
        val out = HashMap<String, Arrangement>()
        for ((n, same) in pages.groupBy { systems.getValue(it).size }) {
            if (n == 0) { for (p in same) out[p] = Arrangement(mapOf((0 to 0) to 0, (0 to 1) to 1), 2); continue }
            val all = same.map { systems.getValue(it) }
            val joined = (0 until n - 1).map { i ->
                val yes = all.sumOf { it[i].yes }; val no = all.sumOf { it[i].no }
                if (yes + no == 0) null else yes > no
            }
            val right = hands(all.first(), joined, piano, names)
            for (p in same) out[p] = arrange(systems.getValue(p), right, joined)
        }
        return out
    }

    /**
     * Welche beiden Systeme sind das Klavier (Stelle des oberen, null = keines)?
     * Datei: ein Part mit zwei Systemen, bevorzugt der als Klavier benannte; einzelne Parts ohne aussagekräftige Namen: die letzten beiden,
     * wenn unten Bassschlüssel steht. Foto: Die Taktstriche sagen es – das Klavier ist ein Paar, das nur untereinander verbunden ist; laufen
     * sie durch drei und mehr Systeme, ist es ein Bläser- oder Streichersatz.
     */
    private fun hands(all: List<St>, joined: List<Boolean?>, piano: Set<Int>, names: List<String>): Int? {
        val idx = all.indices
        val last = all.size - 2
        fun pair(i: Int) = i + 1 < all.size && all[i].part == all[i + 1].part
        fun low(i: Int) = i + 1 < all.size && all[i + 1].bass
        val lastTwo = last.takeIf { it >= 0 && low(it) && !all[it].bass }
        if (joined.any { it != null }) {
            if (all.size == 2) return if (joined[0] == false && all.all { it.treble }) null else 0
            fun tied(i: Int) = joined.getOrNull(i) == true
            // Orgel mit durchgehenden Taktstrichen bis zum Pedal
            if (all.size == 3 && tied(0) && tied(1)) return if (all[0].treble && all[1].bass && all[2].bass) 0 else null
            return idx.lastOrNull { tied(it) && !tied(it - 1) && !tied(it + 1) && low(it) }
                ?: idx.lastOrNull { tied(it) && !tied(it - 1) && !tied(it + 1) && pair(it) }
                ?: lastTwo?.takeIf { all.size == 3 && !tied(it - 1) }
        }
        idx.firstOrNull { pair(it) && low(it) && all[it].part in piano }?.let { return it }
        idx.firstOrNull { pair(it) && low(it) }?.let { return it }
        val named = all.map { it.part }.distinct().count { PartNames.known(names.getOrElse(it) { "" })?.let { k -> k.sound != Instrument.PIANO } == true }
        if (named < 2) lastTwo?.let { return it }
        return idx.firstOrNull { pair(it) && all[it].part in piano } ?: idx.firstOrNull { pair(it) }
    }

    /** Alles neben dem Klavier sind weitere Stimmen, von oben nach unten ab System 2; ohne Klavier ist die oberste Stimme System 0. */
    private fun arrange(all: List<St>, right: Int?, joined: List<Boolean?>): Arrangement {
        val map = HashMap<Pair<Int, Int>, Int>()
        val main = right ?: 0
        map[all[main].part to all[main].local] = 0
        if (right != null) map[all[right + 1].part to all[right + 1].local] = 1
        var extra = 2
        for (st in all) if ((st.part to st.local) !in map) { if (extra < MAX_STAVES) map[st.part to st.local] = extra; extra++ }
        val last = if (right != null) all.drop(right + 2).singleOrNull()?.takeIf { it.bass } else null
        return Arrangement(map, minOf(extra, MAX_STAVES), last?.let { l -> map[l.part to l.local]?.let { it to l.part } },
            all.map { it.part to it.local }, right, joined, joined.any { it != null }, all.any { it.drums })
    }

    /** Vom Foto (vomblatt_omr): Laufen die Taktstriche zwischen den beiden Systemen eines Parts bzw. bis zum nächsten Part durch? */
    private const val INNER = "notescan-inner"
    private const val NEXT = "notescan-next"
    private const val MAX_STAVES = 16

    /** Parts taktweise zusammenlegen; Anweisungen stehen oft in mehreren Stimmen und zählen nur einmal. */
    private fun join(all: List<Score>, arr: Arrangement, staffCount: Int): Score {
        val lead = all[arr.map.entries.first { it.value == 0 }.key.first]
        val n = all.maxOf { it.measures.size }
        val photo = arr.fromPhoto && arr.systems.size >= (if (arr.right == null) 3 else 4)
        val ms = (0 until n).map { i ->
            val here = all.mapNotNull { it.measures.getOrNull(i) }
            val base = lead.measures.getOrNull(i)?.takeIf { it.chords.isNotEmpty() } ?: here.firstOrNull { it.chords.isNotEmpty() } ?: here.first()
            base.copy(
                clefs = (0 until staffCount).map { st -> here.firstOrNull { m -> m.chords.any { it.staff == st } }?.clefs?.get(st) ?: if (st == 1) Clef.BASS else Clef.TREBLE },
                chords = here.flatMap { it.chords }.sortedWith(compareBy({ it.staff }, { it.voice }, { it.start })),
                clefChanges = here.flatMap { it.clefChanges },
                repeatStart = here.any { it.repeatStart }, repeatEnd = here.any { it.repeatEnd }, finalBar = here.any { it.finalBar },
                volta = here.maxOf { it.volta }, voltaClosed = here.any { it.voltaClosed },
                voltaMore = here.maxBy { it.volta }.voltaMore, times = here.maxOf { it.times },
                bar = here.map { it.bar }.filter { it != BarStyle.NORMAL }.let { b -> if (b.size * 2 >= here.size) b.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key else null } ?: BarStyle.NORMAL,
                timeSign = here.maxOf { it.timeSign }, barFermata = here.any { it.barFermata },
                same = here.flatMap { it.same.entries }.associate { it.key to it.value },
            ).let { m -> if (photo) agree(m, here.filter { it.chords.isNotEmpty() }) else m }
        }
        val order = listOf(lead) + all.filter { it !== lead }
        return lead.copy(
            tempo = order.firstOrNull { it.tempo != 100 }?.tempo ?: 100, measures = ms,
            pedals = order.firstOrNull { it.pedals.isNotEmpty() }?.pedals ?: emptyList(),
            dynamics = if (photo) confirmed(all, arr)
                else order.firstOrNull { it.dynamics.isNotEmpty() }?.dynamics ?: emptyList(),
            hairpins = order.firstOrNull { it.hairpins.isNotEmpty() }?.hairpins ?: emptyList(),
            slurs = all.flatMap { it.slurs },
            // der Text steht bei der Gesangsstimme, nicht beim Klavier; im Chorsatz oft bei jeder Stimme
            lyrics = order.maxBy { it.lyrics.size }.lyrics,
            words = order.flatMap { it.words }.distinctBy { listOf(it.measure, it.tick, it.kind, if (it.kind == WordKind.EXPR || it.kind == WordKind.TECHNIQUE) it.text else "", if (it.kind == WordKind.TECHNIQUE) it.staff else 0) }.map { if (it.staff > 1 && it.kind != WordKind.TECHNIQUE) it.copy(staff = 0) else it },
            chordSymbols = order.flatMap { it.chordSymbols }.distinctBy { it.measure to it.tick },
            figures = order.flatMap { it.figures }.distinctBy { it.measure to it.tick }.sortedWith(compareBy({ it.measure }, { it.tick })),
            oneLine = all.flatMap { it.oneLine }.toSet(),
        )
    }

    /**
     * Mehrstimmiger Satz vom Foto: Die Stimmen kontrollieren sich gegenseitig. Es gilt die Taktart der meisten; ist eine Stimme zu lang und
     * beginnt mit einer Pause, die genau dazu passt, war es keine („(f)“ unter der ersten Note wird als Pause gelesen) – sonst käme sie zu spät.
     */
    private fun agree(m: Measure, here: List<Measure>): Measure {
        val time = here.groupingBy { Triple(it.beats, it.beatType, it.groups) }.eachCount()
        val top = time.maxOfOrNull { it.value } ?: return m
        val (beats, type, groups) = Triple(m.beats, m.beatType, m.groups).takeIf { time[it] == top } ?: time.entries.first { it.value == top }.key
        val out = m.copy(beats = beats, beatType = type, groups = groups)
        val rows = out.chords.groupBy { it.staff }
        if (rows.values.count { r -> r.maxOf { it.end } == out.full } * 2 < rows.size) return out
        val drop = HashSet<Long>(); val shift = HashMap<Int, Int>()
        for ((staff, row) in rows) {
            var over = row.maxOf { it.end } - out.full
            if (over <= 0 || row.any { it.voice != row[0].voice }) continue
            var moved = 0
            for (c in row.sortedBy { it.start }.takeWhile { it.isRest && !it.wholeMeasureRest }) {
                if (c.duration > over) break
                drop.add(c.id); over -= c.duration; moved += c.duration
            }
            if (moved > 0) shift[staff] = moved
        }
        if (drop.isEmpty()) return out
        return out.copy(
            chords = out.chords.filter { it.id !in drop }.map { c -> shift[c.staff]?.let { c.copy(start = c.start - it) } ?: c },
            clefChanges = out.clefChanges.map { c -> shift[c.staff]?.let { c.copy(tick = maxOf(0, c.tick - it)) } ?: c },
        )
    }

    /**
     * Lautstärkezeichen in einem mehrstimmigen Satz vom Foto: Die Erkennung erfindet einzelne f und p. Gedruckt stehen sie unter (fast) jeder
     * Stimme – es gilt nur, was mindestens die Hälfte der Stimmen im selben Takt zeigt und keine andere widerlegt.
     * Partitur ab sechs Stimmen: Das Schlagzeug meldet gar nichts, „mf“ und „mp“ sieht homr oft nur in zwei oder drei Zeilen. Erfundenes stand immer
     * nur bei einer einzigen Stimme (Waldpolka 01.01.2027), deshalb genügen zwei, wenn keine andere Lesung ebenso oft vorkommt.
     */
    private fun confirmed(all: List<Score>, arr: Arrangement): List<DynamicMark> {
        val voices = arr.systems.map { it.first }.distinct().mapNotNull { all.getOrNull(it) }
        val out = ArrayList<DynamicMark>()
        for (m in voices.flatMap { v -> v.dynamics.map { it.measure } }.distinct().sorted()) {
            val here = voices.map { v -> v.dynamics.filter { it.measure == m } }.filter { it.isNotEmpty() }
            if (voices.size >= 6) {
                val votes = here.flatMap { v -> v.map { it.text }.distinct() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
                val top = votes.first()
                if (top.value >= 2 && top.value > (votes.getOrNull(1)?.value ?: 0)) { here.firstNotNullOf { v -> v.firstOrNull { it.text == top.key } }.let(out::add); continue }
            }
            if (here.size * 2 < voices.size) continue
            here.first().distinctBy { it.text }.filterTo(out) { d -> here.all { v -> v.any { it.text == d.text } } }
        }
        return out
    }

    /** Taktart aus der Datei: „5“/„8“, „3+2“/„8“, auch mehrere Brüche (2/4 + 3/8) – alles in Gruppen des kleinsten Nenners. */
    internal fun timeOf(tops: List<String>, unders: List<String>): Pair<List<Int>, Int>? {
        val parts = tops.zip(unders).map { (t, u) ->
            val g = t.split('+').map { it.trim().toIntOrNull() ?: return null }
            g to (u.trim().toIntOrNull() ?: return null)
        }
        val type = parts.maxOfOrNull { it.second } ?: return null
        if (parts.any { it.second <= 0 || type % it.second != 0 || it.first.any { n -> n !in 1..64 } }) return null
        return parts.flatMap { (g, u) -> g.map { it * (type / u) } } to type
    }

    private fun readPart(part: Element, title: String, firstId: Long, staffCount: Int, staffOf: (String, Int) -> Int?): Score {

        var divisions = 1
        var beats = 4
        var beatType = 4
        var groups = emptyList<Int>()
        var fifths = 0
        var timeSign = 0
        val clefs = Array(maxOf(2, staffCount)) { if (it == 1) Clef.BASS else Clef.TREBLE }
        var tempo = 0f
        var tempoAt = 0 to 0
        var nextId = firstId

        val measures = mutableListOf<Measure>()
        val pedals = mutableListOf<PedalMark>()
        val dynamics = mutableListOf<DynamicMark>()
        val slurs = mutableListOf<Slur>()
        val openSlurs = HashMap<String, Long>()
        val pendingGraces = HashMap<Int, MutableList<Grace>>()
        val spans = mutableListOf<Span>()
        val openSpans = HashMap<String, Long>()
        // Aus Fotos vor Stufe 3 (homr) ist nicht bekannt, ob ein Vorschlag durchgestrichen war
        val slashDefault = part.ownerDocument.documentElement.child("identification")?.child("encoding")?.child("software")?.text() == "homr"
        val ottava = IntArray(maxOf(2, staffCount))
        var volta = 0
        var voltaMore = emptyList<Int>()
        val same = HashMap<Int, Int>()   // Faulenzer: System → Länge des wiederholten Abschnitts in Takten
        val words = mutableListOf<WordMark>()
        val chordSymbols = mutableListOf<ChordSymbol>()
        val figures = mutableListOf<FiguredBass>()
        val oneLine = HashSet<Int>()
        val hairpins = mutableListOf<Hairpin>()
        val kit = Drums.table(part.ownerDocument.documentElement)
        val lyrics = mutableListOf<Lyric>()
        val openWedges = HashMap<String, Triple<Int, Int, Boolean>>()
        val openDashes = HashMap<String, Int>()
        for (mEl in part.children("measure")) {
            val page = mEl.getAttribute(PAGE)
            fun staffAt(text: String?): Int? = staffOf(page, (text?.trim()?.toIntOrNull() ?: 1) - 1)
            var cursor = 0
            var figured = 0   // mehrere Bezifferungen nacheinander über demselben Ton
            var lastStart = 0
            var repeatStart = false
            var repeatEnd = false
            var bar = BarStyle.NORMAL
            var barFermata = false
            var finalBar = false
            var clefsAtStart: List<Clef>? = null
            val clefChanges = ArrayList<ClefChange>()
            var measureVolta = volta
            var measureMore = voltaMore
            var times = 0
            var voltaClosed = false
            // Zwischenspeicher: (staff, voice, start) -> Akkord im Aufbau
            data class Building(
                val staff: Int, val voice: Int, val start: Int, val type: NoteType, val dots: Int,
                val duration: Int, val notes: MutableList<Note>, var accent: Boolean, var staccato: Boolean,
                val beam: Beam, val rest: Boolean, val measureRest: Boolean,
                val id: Long, val orn: MutableSet<Orn>, val tuplet: Int, var graces: List<Grace>, val ottava: Int,
                var signs: NoteSigns.Read,
            )
            val built = mutableListOf<Building>()
            var current: Building? = null

            for (n in mEl.childNodesList()) {
                if (n !is Element) continue
                when (n.tagName) {
                    "attributes" -> {
                        n.child("divisions")?.text()?.toIntOrNull()?.let { divisions = it }
                        n.child("key")?.child("fifths")?.text()?.toIntOrNull()?.let { fifths = it }
                        n.child("time")?.let { t ->
                            timeOf(t.children("beats").map { it.text() }, t.children("beat-type").map { it.text() })?.let { (g, type) ->
                                beats = g.sum(); beatType = type; groups = if (g.size > 1) g else emptyList()
                            }
                            timeSign = when (t.getAttribute("symbol")) { "common" -> if (beats == 4 && beatType == 4) 1 else 0; "cut" -> if (beats == beatType) 2 else 0; else -> 0 }
                        }
                        for (ms in n.children("measure-style")) ms.child("measure-repeat")?.let { r ->
                            val st = (ms.getAttribute("number").takeIf { it.isNotEmpty() }?.let { listOf(it) } ?: (1..4).map { it.toString() }).mapNotNull { staffAt(it) }
                            if (r.getAttribute("type") == "stop") same.keys.removeAll(st.toSet())
                            else st.forEach { same[it] = r.text().trim().toIntOrNull()?.coerceIn(1, 4) ?: 1 }
                        }
                        for (d in n.children("staff-details")) d.child("staff-lines")?.text()?.trim()?.toIntOrNull()?.let { k ->
                            staffAt(d.getAttribute("number"))?.let { if (k == 1) oneLine.add(it) else oneLine.remove(it) }
                        }
                        for (c in n.children("clef")) {
                            val num = staffAt(c.getAttribute("number")) ?: continue
                            val clef = Clef.of(c.child("sign")?.text(), c.child("line")?.text()?.trim()?.toIntOrNull(), c.child("clef-octave-change")?.text()?.trim()?.toIntOrNull() ?: 0)
                            if (cursor == 0) clefs[num] = clef
                            else {
                                // Schlüsselwechsel mitten im Takt: ab hier im Takt, danach als Schlüssel der Folgetakte
                                clefsAtStart = clefsAtStart ?: clefs.toList()
                                clefs[num] = clef
                                clefChanges.add(ClefChange(cursor, num, clef))
                            }
                        }
                    }
                    "direction" -> {
                        n.descendant("pedal")?.let { pd ->
                            val off = ticks(n.child("offset")?.text(), divisions)
                            val type = when (pd.getAttribute("type")) {
                                "start" -> PedalType.DOWN; "change" -> PedalType.CHANGE
                                "stop" -> PedalType.UP; else -> null
                            }
                            val line = pd.getAttribute("line"); val sign = pd.getAttribute("sign")
                            // „Ped. ____|“: Beginn als Zeichen, Ende als Linie
                            if (type != null) pedals.add(PedalMark(measures.size, (cursor + off).coerceAtLeast(0), type, sign = line == "no" || sign == "yes" && type == PedalType.DOWN))
                        }
                        val dirStaff = staffAt(n.child("staff")?.text()) ?: 0
                        val dirTick = (cursor + ticks(n.child("offset")?.text(), divisions)).coerceAtLeast(0)
                        // Worte und Metronomangabe einer Anweisung gehören zusammen („Allegro ♩ = 120“)
                        val place = when (n.getAttribute("placement")) { "above" -> 0; "below" -> if (dirStaff == 1 || staffCount == 1) 2 else 1; else -> -1 }
                        val soundBpm = n.descendant("sound")?.getAttribute("tempo")?.toFloatOrNull()?.takeIf { it > 0 }
                        var said: WordMark? = null
                        for (wEl in n.children("direction-type").flatMap { it.children("words") }) {
                            val text = wEl.text().replace(Regex("\\s+"), " ").trim().takeIf { it.any(Char::isLetter) && it.length <= 60 } ?: continue
                            val kind = WordKind.phrase(text) ?: WordKind.EXPR
                            val w = WordMark(measures.size, dirTick, dirStaff, text, kind, place = if (kind in PhotoMarks.FIXED) -1 else place)
                            // mehrere <words> hintereinander sind ein Text
                            said = said?.takeIf { it.kind == WordKind.EXPR && kind == WordKind.EXPR }?.let { words.removeAt(words.lastIndex); it.copy(text = it.text + " " + text) } ?: w
                            // die Metronomzahl kann als eigene Anweisung davor stehen
                            val bare = if (kind == WordKind.TEMPO) words.indexOfLast { it.measure == w.measure && it.tick == w.tick && it.text.isEmpty() && it.bpm != null } else -1
                            if (bare >= 0) { said = w.copy(bpm = words[bare].bpm, beat = words[bare].beat); words[bare] = said } else words.add(said)
                        }
                        val metro = n.children("direction-type").firstNotNullOfOrNull { it.child("metronome") }
                        val per = metro?.child("per-minute")?.text()?.let { Regex("[\\d.]+").find(it)?.value?.toFloatOrNull() }
                        val unit = metro?.let { mt -> BeatUnit.fromXml(mt.child("beat-unit")?.text()?.trim(), mt.children("beat-unit-dot").size) }
                        val bpm = if (per != null && unit != null) per * unit.quarters else soundBpm
                        // „♩. = ♩“: zwei Notenwerte statt einer Zahl
                        val units = metro?.childNodesList().orEmpty().filterIsInstance<Element>().fold(listOf<Pair<String, Int>>()) { l, e ->
                            when (e.tagName) { "beat-unit" -> l + (e.text().trim() to 0); "beat-unit-dot" -> l.dropLast(1) + l.takeLast(1).map { it.first to it.second + 1 }; else -> l }
                        }.map { BeatUnit.fromXml(it.first, it.second) }
                        if (per == null && units.size == 2) {
                            words.add(WordMark(measures.size, dirTick, dirStaff, "", WordKind.TEMPO, null, units[0], place, beatTo = units[1])); continue
                        }
                        // Swing als Zeichen („♫ = ♩³♪“) oder nur für die Wiedergabe
                        val swing = n.descendant("sound")?.child("swing")
                        val sign = metro != null && metro.children("metronome-note").isNotEmpty()
                        if (sign || swing != null) {
                            val at = words.indexOfLast { it.measure == measures.size && it.tick == dirTick && it.kind in setOf(WordKind.SWING, WordKind.STRAIGHT) }
                            val even = swing?.child("straight") != null
                            val sixteenth = swing?.child("swing-type")?.text()?.trim() == "16th"
                            if (at >= 0) { if (sign) words[at] = words[at].copy(beat = BeatUnit.EIGHTH) }
                            else words.add(WordMark(measures.size, dirTick, dirStaff, if (sign || !even) (if (sixteenth) "Swing 16" else "") else "", if (even) WordKind.STRAIGHT else WordKind.SWING, place = place, beat = if (sign) BeatUnit.EIGHTH else null))
                        }
                        if (bpm != null && bpm in 10f..500f) {
                            val at = measures.size to dirTick
                            if (tempo == 0f) { tempo = bpm; tempoAt = at }
                            val shown = unit.takeIf { per != null && metro?.getAttribute("print-object") != "no" }
                            val i = words.indexOfLast { it.measure == at.first && it.tick == at.second && it.kind in setOf(WordKind.TEMPO, WordKind.A_TEMPO, WordKind.SWING, WordKind.STRAIGHT) && it.bpm == null }
                            when {
                                i >= 0 -> words[i] = words[i].copy(bpm = bpm, beat = shown)
                                // Die Zwischenschritte eines rit. rechnet die App selbst
                                said?.kind == WordKind.RIT || said?.kind == WordKind.ACCEL -> {}
                                shown != null || tempoAt != at -> words.add(WordMark(at.first, at.second, dirStaff, "", WordKind.TEMPO, bpm, shown))
                            }
                        }
                        for (dt in n.children("direction-type")) {
                            dt.child("dynamics")?.let { dyn ->
                                for (d in dyn.childNodesList().filterIsInstance<Element>()) {
                                    val text = if (d.tagName == "other-dynamics") d.text().trim() else d.tagName
                                    if (text.isNotEmpty()) dynamics.add(DynamicMark(measures.size, dirTick, dirStaff, text))
                                }
                            }
                            dt.child("rehearsal")?.text()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                words.add(WordMark(measures.size, dirTick, 0, it, WordKind.REHEARSAL))
                            }
                            if (dt.child("segno") != null) words.add(WordMark(measures.size, dirTick, 0, "Segno", WordKind.SEGNO))
                            if (dt.child("coda") != null) words.add(WordMark(measures.size, dirTick, 0, "Coda", WordKind.CODA))
                            dt.child("dashes")?.let { ds ->
                                // „cresc. - - -“: gehört zum letzten Wort davor
                                val key = ds.getAttribute("number").ifEmpty { "1" }
                                if (ds.getAttribute("type") == "start") words.indexOfLast { it.kind in DASHED && it.untilMeasure < 0 }.let { if (it >= 0) openDashes[key] = it }
                                else if (ds.getAttribute("type") == "stop") openDashes.remove(key)?.let { i -> words[i] = words[i].copy(untilMeasure = measures.size, untilTick = dirTick) }
                            }
                            dt.child("wedge")?.let { wd ->
                                val key = wd.getAttribute("number").ifEmpty { "1" }
                                when (wd.getAttribute("type")) {
                                    "crescendo" -> openWedges[key] = Triple(measures.size, dirTick, true)
                                    "diminuendo" -> openWedges[key] = Triple(measures.size, dirTick, false)
                                    "stop" -> openWedges.remove(key)?.let { (m0, t0, cr) -> hairpins.add(Hairpin(m0, t0, measures.size, dirTick, cr)) }
                                }
                            }
                            dt.child("octave-shift")?.let { os ->
                                val st = staffAt(n.child("staff")?.text() ?: os.getAttribute("number")) ?: 0
                                val size = os.getAttribute("size").toIntOrNull() ?: 8
                                // MusicXML nennt die Richtung, in die notiert wird: „down“ = 8va
                                ottava[st] = when (os.getAttribute("type")) { "down" -> size / 7; "up" -> -(size / 7); else -> 0 }
                            }
                        }
                    }
                    "harmony" -> {
                        if (n.child("kind")?.text()?.trim() == "none") chordSymbols.add(ChordSymbol(measures.size, (cursor + ticks(n.child("offset")?.text(), divisions)).coerceAtLeast(0), ChordText.NO_CHORD))
                        val root = n.child("root")
                        val step = root?.child("root-step")?.text()?.trim()?.takeIf { n.child("kind")?.text()?.trim() != "none" }
                        if (step != null) {
                            val alter = root.child("root-alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                            val kindEl = n.child("kind")
                            val suffix = kindEl?.getAttribute("text")?.takeIf { kindEl.hasAttribute("text") } ?: when (kindEl?.text()?.trim()) {
                                "minor" -> "m"; "dominant" -> "7"; "major-seventh" -> "maj7"; "minor-seventh" -> "m7"
                                "diminished" -> "dim"; "augmented" -> "+"; "suspended-fourth" -> "sus4"; "suspended-second" -> "sus2"; "major-minor" -> "mmaj7"; else -> ""
                            }
                            val bass = n.child("bass")?.let { b ->
                                val bs = b.child("bass-step")?.text()?.trim() ?: return@let ""
                                val ba = b.child("bass-alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                                "/" + bs + accName(ba)
                            } ?: ""
                            val off = ticks(n.child("offset")?.text(), divisions)
                            chordSymbols.add(ChordSymbol(measures.size, (cursor + off).coerceAtLeast(0), step + accName(alter) + suffix + bass))
                        }
                    }
                    "sound" -> n.getAttribute("tempo").toFloatOrNull()?.takeIf { it in 10f..500f }?.let { b ->
                        val at = measures.size to cursor
                        if (tempo == 0f) { tempo = b; tempoAt = at }
                        else if (words.none { it.measure == at.first && it.tick == at.second && it.bpm != null }) words.add(WordMark(at.first, at.second, 0, "", WordKind.TEMPO, b))
                    }
                    "figured-bass" -> {
                        val rows = n.children("figure").map { f -> FiguredBass.row(f.child("prefix")?.text(), f.child("figure-number")?.text(), f.child("suffix")?.text()) }.filter { it.isNotEmpty() }
                        if (rows.isNotEmpty()) figures.add(FiguredBass(measures.size, cursor + figured, rows))
                        figured += ticks(n.child("duration")?.text(), divisions)
                    }
                    "backup" -> cursor = (cursor - ticks(n.child("duration")?.text(), divisions)).coerceAtLeast(0)
                    "forward" -> cursor += ticks(n.child("duration")?.text(), divisions)
                    "barline" -> {
                        val rep = n.child("repeat")?.getAttribute("direction")
                        if (rep == "forward") repeatStart = true
                        if (rep == "backward") { repeatEnd = true; times = n.child("repeat")?.getAttribute("times")?.toIntOrNull()?.takeIf { it in 3..12 } ?: 0 }
                        n.child("ending")?.let { e ->
                            val nums = voltaNumbers(e.getAttribute("number")).ifEmpty { voltaNumbers(e.text()) }.ifEmpty { listOf(1) }
                            when (e.getAttribute("type")) {
                                "start" -> { volta = nums[0]; voltaMore = nums.drop(1); measureVolta = volta; measureMore = voltaMore }
                                "stop" -> {
                                    // vom Foto geht der Anfang der Klammer manchmal verloren: Ende der „1.“ am Wiederholungsstrich = wenigstens dieser Takt
                                    if (measureVolta == 0 && nums[0] == 1 && repeatEnd) { measureVolta = 1; measureMore = nums.drop(1) }
                                    volta = 0; voltaClosed = true
                                }
                                "discontinue" -> volta = 0
                            }
                        }
                        val style = n.child("bar-style")?.text()
                        if (style == "light-heavy" || style == "heavy-heavy") finalBar = true
                        if (n.getAttribute("location") != "left") {
                            if (style != null) bar = BarStyle.of(style)
                            if (n.child("fermata") != null) barFermata = true
                        }
                    }
                    "note" -> {
                        figured = 0
                        if (n.child("cue") != null) continue
                        if (n.child("grace") != null) {
                            // Vorschlag: merken und dem nächsten Akkord derselben Hand mitgeben
                            val p = n.child("pitch") ?: continue
                            val st = staffAt(n.child("staff")?.text()) ?: continue
                            val step = Pitch.STEP_LETTERS.indexOf(p.child("step")?.text()?.trim()?.uppercase() ?: "C").coerceAtLeast(0)
                            val oct = p.child("octave")?.text()?.trim()?.toIntOrNull() ?: 4
                            val alter = p.child("alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                            val list = pendingGraces.getOrPut(st) { mutableListOf() }
                            val tone = Pitch(step, oct, alter)
                            if (n.child("chord") != null && list.isNotEmpty()) list[list.lastIndex] = list.last().let { it.copy(notes = (it.notes + tone).sortedBy { p2 -> p2.diatonic }) }
                            else list.add(Grace(listOf(tone), when (n.child("grace")!!.getAttribute("slash")) { "yes" -> true; "no" -> false; else -> slashDefault }, NoteType.fromXml(n.child("type")?.text()) ?: NoteType.EIGHTH))
                            continue
                        }
                        val isChord = n.child("chord") != null
                        val dur = ticks(n.child("duration")?.text(), divisions)
                        val voice = n.child("voice")?.text()?.toIntOrNull() ?: 1
                        val start = if (isChord) lastStart else cursor
                        if (!isChord) { lastStart = cursor; cursor += dur }
                        val staff = staffAt(n.child("staff")?.text()) ?: continue

                        for (ly in n.children("lyric")) {
                            // mehrere <text> (Elision „la‿alma“) gehören zu einer Silbe
                            val text = ly.children("text").joinToString(" ") { it.text().trim() }.trim()
                            val verse = Regex("\\d+").find(ly.getAttribute("number"))?.value?.toIntOrNull() ?: 1
                            if (text.isNotEmpty()) lyrics.add(Lyric(measures.size, start.coerceAtLeast(0), verse, text, ly.children("syllabic").lastOrNull()?.text()?.trim() in setOf("begin", "middle")))
                        }

                        val restEl = n.child("rest")
                        val dots = n.children("dot").size
                        val timeMod = n.child("time-modification")
                        val type = NoteType.fromXml(n.child("type")?.text()) ?: run {
                            // Ohne <type>: aus der Dauer schließen (bei Triolen auf den Notenwert hochrechnen)
                            val actual = timeMod?.child("actual-notes")?.text()?.toIntOrNull() ?: 1
                            val normal = timeMod?.child("normal-notes")?.text()?.toIntOrNull() ?: 1
                            NoteType.forTicks(dur * actual / normal).first
                        }
                        val notations = n.child("notations")
                        val art = notations?.child("articulations")
                        val accent = art?.child("accent") != null || art?.child("strong-accent") != null
                        val staccato = art?.child("staccato") != null || art?.child("staccatissimo") != null
                        val signs = NoteSigns.read(notations)
                        val orn = signs.orn.toMutableSet()
                        val ornEl = notations?.child("ornaments")
                        if (art?.child("tenuto") != null) orn.add(Orn.TENUTO)
                        if (art?.child("staccatissimo") != null) orn.add(Orn.STACCATISSIMO)
                        if (art?.child("strong-accent") != null) orn.add(Orn.MARCATO)
                        if (art?.child("breath-mark") != null) orn.add(Orn.BREATH)
                        if (notations?.child("fermata") != null) orn.add(Orn.FERMATA)
                        if (notations?.child("arpeggiate") != null) orn.add(Orn.ARPEGGIO)
                        if (ornEl?.child("trill-mark") != null) orn.add(Orn.TRILL)
                        // homr legt „mordent“ unter articulations ab – beide Orte gelten lassen
                        if (ornEl?.child("mordent") != null || art?.child("mordent") != null) orn.add(Orn.MORDENT)
                        if (ornEl?.child("inverted-mordent") != null) orn.add(Orn.PRALL)
                        if (ornEl?.child("turn") != null) orn.add(Orn.TURN)
                        if (ornEl?.child("inverted-turn") != null) orn.add(Orn.TURN_INV)
                        val actualNotes = timeMod?.child("actual-notes")?.text()?.trim()?.toIntOrNull()
                        val normalNotes = timeMod?.child("normal-notes")?.text()?.trim()?.toIntOrNull()
                        // Beim Tremolo zwischen zwei Noten trägt jede den ganzen Wert, klingt aber nur halb so lang – das ist keine Duole
                        val tuplet = if (actualNotes != null && actualNotes != normalNotes && !(actualNotes == 2 && normalNotes == 1)) actualNotes else 0
                        val beam = when (n.children("beam").firstOrNull { it.getAttribute("number").let { a -> a.isEmpty() || a == "1" } }?.text()) {
                            "begin" -> Beam.BEGIN; "continue" -> Beam.CONTINUE; "end" -> Beam.END; else -> Beam.NONE
                        }

                        var note: Note? = null
                        if (restEl == null) {
                            // Schlagzeug: Lage im System und Instrument statt Tonhöhe
                            val hit = n.child("unpitched")
                            val head = NoteSigns.head(n.child("notehead")?.text(), n.child("notehead")?.getAttribute("parentheses"))
                            val drumStaff = clefs[staff] == Clef.PERCUSSION
                            val p = n.child("pitch")
                            if (hit != null) {
                                val step = hit.child("display-step")?.text()?.trim()?.uppercase()?.let { Pitch.STEP_LETTERS.indexOf(it) }?.takeIf { it >= 0 } ?: 6
                                // auf einer einzigen Linie zählt die Datei sie als unterste (E4), im Modell ist es die mittlere
                                val at = Pitch(step, hit.child("display-octave")?.text()?.trim()?.toIntOrNull() ?: 4, 0).let { if (staff in oneLine) it.shiftDiatonic(4) else it }
                                val pos = imgPos(n)
                                note = Note(at, imgX = pos?.first, imgY = pos?.second, head = head, finger = signs.finger,
                                    drum = n.child("instrument")?.getAttribute("id")?.let { kit[it] } ?: if (staff in oneLine && head == Head.NORMAL) Drums.SNARE else Drums.at(at.diatonic, head))
                            } else if (p != null) {
                                val step = Pitch.STEP_LETTERS.indexOf(p.child("step")?.text()?.trim()?.uppercase() ?: "C").coerceAtLeast(0)
                                val oct = p.child("octave")?.text()?.trim()?.toIntOrNull() ?: 4
                                val quarters = p.child("alter")?.text()?.trim()?.toDoubleOrNull()?.let { Math.round(it * 2).toInt() } ?: 0
                                val ties = n.children("tie").map { it.getAttribute("type") } +
                                    (notations?.children("tied")?.map { it.getAttribute("type") } ?: emptyList())
                                val pos = imgPos(n)
                                note = Note(
                                    Pitch(step, oct, quarters / 2), micro = quarters % 2, drum = if (!drumStaff) 0 else if (staff in oneLine && head == Head.NORMAL) Drums.SNARE else Drums.at(oct * 7 + step, head),
                                    tieStart = "start" in ties, tieStop = "stop" in ties,
                                    imgX = pos?.first, imgY = pos?.second,
                                    finger = signs.finger, finger2 = signs.finger2, head = head,
                                )
                            }
                        }

                        val cur = current
                        val target: Building
                        if (isChord && cur != null && cur.staff == staff) {
                            note?.let { cur.notes.add(it) }
                            cur.accent = cur.accent || accent
                            cur.staccato = cur.staccato || staccato
                            cur.orn.addAll(orn)
                            cur.signs = cur.signs + signs
                            target = cur
                        } else {
                            val b = Building(
                                staff, voice, start, type, dots, dur, mutableListOf<Note>().also { l -> note?.let { l.add(it) } },
                                accent, staccato, beam, rest = restEl != null,
                                measureRest = restEl?.getAttribute("measure") == "yes",
                                id = nextId++, orn = orn, tuplet = tuplet,
                                graces = if (restEl == null) pendingGraces.remove(staff)?.toList() ?: emptyList() else emptyList(),
                                ottava = ottava[staff], signs = signs,
                            )
                            built.add(b); current = b; target = b
                        }
                        for ((kind, number, type) in signs.spans) {
                            val key = "$kind/$staff/$number"
                            if (type == "start") openSpans[key] = target.id
                            else openSpans.remove(key)?.let { from -> spans.add(Span(from, target.id, kind)) }
                        }
                        // Bindebögen: Anfang merken, beim Ende verbinden (Schlüssel: Hand + Bogennummer)
                        for (sl in notations?.children("slur") ?: emptyList()) {
                            val key = "$staff/" + sl.getAttribute("number").ifEmpty { "1" }
                            when (sl.getAttribute("type")) {
                                "start" -> openSlurs[key] = target.id
                                "stop" -> openSlurs.remove(key)?.let { from -> if (from != target.id) slurs.add(Slur(from, target.id)) }
                            }
                        }
                    }
                }
            }

            // Vorschläge, auf die im Takt nichts mehr folgt, sind Nachschläge der letzten Note
            for (st in pendingGraces.keys.toList()) built.lastOrNull { it.staff == st && !it.rest }?.let { b ->
                b.graces = b.graces + pendingGraces.remove(st)!!.map { it.copy(after = true) }
            }

            val m = Measure(
                beats = beats, beatType = beatType, fifths = fifths,
                clefs = clefsAtStart ?: clefs.toList(),
                clefChanges = clefChanges.filter { ch -> ch.tick > 0 }.groupBy { it.staff to it.tick }.map { it.value.last() },
                chords = emptyList(), repeatStart = repeatStart, repeatEnd = repeatEnd, finalBar = finalBar,
                volta = measureVolta, voltaClosed = voltaClosed && measureVolta != 0,
                voltaMore = if (measureVolta != 0) measureMore else emptyList(), times = times, same = same.toMap(),
                bar = bar, timeSign = timeSign, barFermata = barFermata, groups = groups,
            )
            val chords = built.map { b ->
                val wholeRest = b.rest && (b.measureRest || (b.type == NoteType.WHOLE && b.duration >= m.length) || b.duration == m.length && built.count { it.staff == b.staff } == 1)
                Chord(
                    id = b.id, staff = b.staff, voice = b.voice, start = b.start, type = b.type, dots = b.dots,
                    notes = b.notes.sortedBy { it.pitch.diatonic }, accent = b.accent, staccato = b.staccato,
                    beam = b.beam, duration = if (wholeRest) m.length else b.duration, wholeMeasureRest = wholeRest,
                    orn = b.orn.toSet(), tuplet = b.tuplet, graces = b.graces, ottava = b.ottava,
                    strokes = b.signs.strokes, ornAbove = b.signs.above, ornBelow = b.signs.below,
                )
            }.sortedWith(compareBy({ it.staff }, { it.voice }, { it.start }))
            measures.add(m.copy(chords = normalizeVoices(chords)))
        }
        // Ohne Metronomzahl: Tempowort („Andante“) als Anhalt nehmen
        if (tempo == 0f) words.firstOrNull { it.kind == WordKind.TEMPO && WordKind.tempoOf(it.text) != null }?.let { w -> tempo = WordKind.tempoOf(w.text)!!.toFloat() }
        return Score(
            title.trim(), Math.round(tempo).takeIf { it in 20..300 } ?: 100, measures, pedals, dynamics, slurs,
            words = words, chordSymbols = chordSymbols, hairpins = hairpins, lyrics = lyrics.distinctBy { Triple(it.measure, it.tick, it.verse) },
            spans = spans.distinct(), figures = figures, oneLine = oneLine,
        )
    }

    /** Nummern einer Volta-Klammer: „1, 2“, „1., 2.“, „1.–3.“ */
    internal fun voltaNumbers(text: String): List<Int> {
        val out = sortedSetOf<Int>()
        Regex("(\\d+)\\.?\\s*[-–—]\\s*(\\d+)").findAll(text).forEach { m -> val (a, b) = m.destructured; if (a.toInt() < b.toInt() && b.toInt() <= 12) out.addAll(a.toInt()..b.toInt()) }
        Regex("\\d+").findAll(text).forEach { m -> m.value.toIntOrNull()?.takeIf { it in 1..12 }?.let(out::add) }
        return out.toList()
    }

    /** Stimmen je System durchnummerieren (1, 2 …), damit Darstellung und Bearbeitung nicht von XML-Stimmnummern abhängen. */
    private fun normalizeVoices(chords: List<Chord>): List<Chord> {
        val result = mutableListOf<Chord>()
        for (staff in chords.map { it.staff }.distinct()) {
            val voices = chords.filter { it.staff == staff }.map { it.voice }.distinct().sorted()
            for (c in chords.filter { it.staff == staff }) result.add(c.copy(voice = voices.indexOf(c.voice) + 1))
        }
        return result
    }

    private fun accName(alter: Int) = when (alter) { -1 -> "b"; 1 -> "#"; -2 -> "bb"; 2 -> "##"; else -> "" }

    private fun ticks(text: String?, divisions: Int): Int {
        val d = text?.trim()?.toDoubleOrNull() ?: return 0
        return Math.round(d * TPQ / divisions).toInt()
    }

    private val IMGPOS = Regex("""imgpos:\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)""")

    private fun imgPos(n: Element): Pair<Float, Float>? {
        for (c in n.childNodesList()) {
            if (c.nodeType == Node.COMMENT_NODE) {
                IMGPOS.find(c.nodeValue)?.let { return it.groupValues[1].toFloat() to it.groupValues[2].toFloat() }
            }
        }
        return null
    }

    private fun Node.childNodesList(): List<Node> = (0 until childNodes.length).map { childNodes.item(it) }
    /**
     * Ossia-Systeme (kleine Alternativfassung über einer Stelle) stehen in Dateien als eigenes System. Sie sind nicht zusätzlich zu
     * spielen und fielen als weitere Stimme mitten ins Stück; gespielt und gezeigt wird die Hauptfassung.
     */
    private fun dropOssia(root: Element) {
        fun all(e: Element, tag: String): List<Element> = e.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as Element } }
        val parts = root.children("part")
        val gone = ArrayList<Element>()
        for (p in parts) {
            val count = all(p, "staves").mapNotNull { it.text().trim().toIntOrNull() }.maxOrNull() ?: 1
            val tab = all(p, "clef").filter { it.child("sign")?.text()?.trim()?.uppercase() == "TAB" }.map { it.getAttribute("number").toIntOrNull() ?: 1 }.toSet()
            // Tabulatur unter der Notenzeile ist dieselbe Musik noch einmal; steht sie allein, wird sie als Noten gelesen
            val ossia = all(p, "staff-details").filter { it.child("staff-type")?.text()?.trim() == "ossia" }.map { it.getAttribute("number").toIntOrNull() ?: 1 }.toSet() +
                (if (tab.size < count) tab else emptySet())
            if (ossia.isEmpty()) continue
            if (ossia.size >= count) { gone.add(p); continue }
            fun moved(n: Int) = n - ossia.count { it < n }
            for (m in p.children("measure")) {
                for (n in m.childNodesList().filterIsInstance<Element>()) {
                    val staff = n.child("staff")
                    val st = staff?.text()?.trim()?.toIntOrNull()
                    if (n.tagName == "attributes") for (a in n.childNodesList().filterIsInstance<Element>()) {
                        if (a.tagName == "staves") a.textContent = "${count - ossia.size}"
                        val k = a.getAttribute("number").toIntOrNull() ?: continue
                        if (k in ossia) n.removeChild(a) else a.setAttribute("number", "${moved(k)}")
                    } else if (st != null && st in ossia) {
                        // die Zeit läuft trotzdem weiter
                        val length = n.child("duration")?.takeIf { n.tagName == "note" && n.child("chord") == null }
                        if (length != null) n.ownerDocument.createElement("forward").let { f -> f.appendChild(length.cloneNode(true)); m.insertBefore(f, n) }
                        m.removeChild(n)
                    } else if (st != null) staff.textContent = "${moved(st)}"
                }
            }
        }
        if (gone.size < parts.size) for (p in gone) {
            root.child("part-list")?.let { l -> l.children("score-part").filter { it.getAttribute("id") == p.getAttribute("id") }.forEach { l.removeChild(it) } }
            root.removeChild(p)
        }
    }

    private fun Element.children(tag: String): List<Element> = childNodesList().filterIsInstance<Element>().filter { it.tagName == tag }
    private fun Element.child(tag: String): Element? = childNodesList().firstOrNull { it is Element && it.tagName == tag } as Element?
    private fun Element.descendant(tag: String): Element? = getElementsByTagName(tag).item(0) as Element?
    private fun Element.text(): String = textContent ?: ""
}
